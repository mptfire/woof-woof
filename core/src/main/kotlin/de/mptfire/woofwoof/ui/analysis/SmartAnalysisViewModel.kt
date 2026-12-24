package de.mptfire.woofwoof.ui.analysis

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mptfire.woofwoof.core.analysis.AnalysisResult
import de.mptfire.woofwoof.core.analysis.ExclusionStore
import de.mptfire.woofwoof.core.analysis.SmartAnalysis
import de.mptfire.woofwoof.core.db.AppChangeDao
import de.mptfire.woofwoof.core.db.AppSnapshotDao
import de.mptfire.woofwoof.core.db.PostureHistoryDao
import de.mptfire.woofwoof.core.db.PostureHistoryEntity
import de.mptfire.woofwoof.core.repo.ScanRepository
import de.mptfire.woofwoof.core.security.ApkInspectHelpers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SmartAnalysisViewModel(
    private val appContext: Context,
    private val snapshotDao: AppSnapshotDao,
    changeDao: AppChangeDao,
    private val exclusions: ExclusionStore,
    private val repo: ScanRepository,
    private val postureHistoryDao: PostureHistoryDao,
) : ViewModel() {

    private val _includeSystem = MutableStateFlow(false) // Default: user apps
    private val _generatedAtMs = MutableStateFlow(System.currentTimeMillis())
    private val _refreshTick = MutableStateFlow(0)
    private val _scanning = MutableStateFlow(false)
    private val _scanMessage = MutableStateFlow<String?>(null)

    val includeSystem: StateFlow<Boolean> = _includeSystem
    val generatedAtMs: StateFlow<Long> = _generatedAtMs
    val scanning: StateFlow<Boolean> = _scanning
    val scanProgress: StateFlow<ScanRepository.ScanProgress> = repo.scanProgress
    val scanMessage: StateFlow<String?> = _scanMessage

    val recentChangeCount: StateFlow<Int> = changeDao.observeAll()
        .map { list ->
            val cutoff = System.currentTimeMillis() - 7L * 86_400_000L
            list.count { it.detectedAtMs >= cutoff }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Oldest → newest posture snapshots (up to 8 bars) for the active scope. */
    val history: StateFlow<List<PostureHistoryEntity>> = _includeSystem
        .flatMapLatest { incSys ->
            val scope = if (incSys) "all" else "user"
            postureHistoryDao.observeByScope(scope, limit = 8)
        }
        .map { it.asReversed() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val result: StateFlow<AnalysisResult?> = combine(
        snapshotDao.observeAll().debounce(120),
        changeDao.observeAll(),
        exclusions.excludedFlow,
        _includeSystem,
        _refreshTick,
    ) { apps, changes, excl, incSys, _ ->
        if (apps.isEmpty()) {
            null
        } else {
            val filtered = if (incSys) apps else apps.filter { !it.isSystemApp }
            val usageAccess = runCatching {
                ApkInspectHelpers.hasUsageStatsAccess(appContext)
            }.getOrDefault(false)
            SmartAnalysis.analyze(
                apps = filtered,
                excluded = excl,
                recentChanges = changes,
                hasUsageAccess = usageAccess,
            )
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggleExclusion(packageName: String) {
        exclusions.toggle(packageName)
    }

    fun toggleIncludeSystem() {
        _includeSystem.update { !it }
    }

    fun clearScanMessage() {
        _scanMessage.value = null
    }

    /** Fast local inventory + 4-pillar posture scan with live progress & completion feedback. */
    fun scan() {
        if (_scanning.value) return
        _scanning.value = true
        val incSys = _includeSystem.value
        viewModelScope.launch(Dispatchers.IO) {
            val t0 = SystemClock.elapsedRealtime()
            try {
                repo.fastScan()
                _generatedAtMs.value = System.currentTimeMillis()
                _refreshTick.update { it + 1 }

                val all = snapshotDao.getAllNow()
                val filtered = if (incSys) all else all.filter { !it.isSystemApp }
                val usageAccess = runCatching {
                    ApkInspectHelpers.hasUsageStatsAccess(appContext)
                }.getOrDefault(false)
                val posture = SmartAnalysis.analyze(
                    apps = filtered,
                    excluded = exclusions.excluded(),
                    hasUsageAccess = usageAccess,
                ).posture

                // Record/update today's posture snapshot for the active scope
                val nowMs = System.currentTimeMillis()
                val scope = if (incSys) "all" else "user"
                val zone = ZoneId.systemDefault()
                val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
                val latest = postureHistoryDao.getLatestByScope(scope)
                val sameDay = latest != null &&
                    Instant.ofEpochMilli(latest.recordedAtMs).atZone(zone).toLocalDate() == today
                val entry = PostureHistoryEntity(
                    id = if (sameDay) latest!!.id else 0L,
                    recordedAtMs = nowMs,
                    scope = scope,
                    totalScore = posture.totalScore,
                    grade = posture.grade,
                    hardening = posture.hardening.earned,
                    exposure = posture.exposure.earned,
                    privacy = posture.privacy.earned,
                    hygiene = posture.hygiene.earned,
                    analyzedCount = posture.analyzedCount,
                    criticalCount = posture.criticalCount,
                )
                if (sameDay) {
                    postureHistoryDao.update(entry)
                } else {
                    postureHistoryDao.insert(entry)
                }
                postureHistoryDao.pruneOlderThan(nowMs - 120L * 86_400_000L)

                val sec = (SystemClock.elapsedRealtime() - t0) / 1000.0
                _scanMessage.value =
                    "Scanned ${posture.analyzedCount} ${if (incSys) "total" else "user"} apps in %.1fs · Grade ${posture.grade} (${posture.totalScore}/100)"
                        .format(sec)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _scanMessage.value = "Scan failed: ${t.message ?: t::class.java.simpleName}"
            } finally {
                _scanning.value = false
            }
        }
    }
}
