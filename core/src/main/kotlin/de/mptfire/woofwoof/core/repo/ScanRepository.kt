package de.mptfire.woofwoof.core.repo

import android.os.SystemClock
import android.util.Log
import androidx.room.withTransaction
import de.mptfire.woofwoof.core.audit.AppAuditSnapshot
import de.mptfire.woofwoof.core.audit.AuditChangeEvent
import de.mptfire.woofwoof.core.audit.AuditChangeKind
import de.mptfire.woofwoof.core.audit.AuditSeverity
import de.mptfire.woofwoof.core.audit.SnapshotDiffEngine
import de.mptfire.woofwoof.core.db.AppChangeDao
import de.mptfire.woofwoof.core.db.AppChangeEntity
import de.mptfire.woofwoof.core.db.AppSnapshotDao
import de.mptfire.woofwoof.core.db.AppSnapshotEntity
import de.mptfire.woofwoof.core.db.ChangeSeverity
import de.mptfire.woofwoof.core.db.ChangeType
import de.mptfire.woofwoof.core.model.PermissionEntry
import de.mptfire.woofwoof.core.scanner.AppScanner
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Scan → diff via pure-JVM SnapshotDiffEngine → security-graded change log → snapshot upsert.
 *
 * IMPORTANT: Single-package detail inspection (scanOneFast / scanOneHeavy) and user-triggered
 * deepAuditApps() do NOT acquire [scanMutex], so background scans can never starve App Detail.
 */
class ScanRepository(
    private val scanner: AppScanner,
    private val snapshotDao: AppSnapshotDao,
    private val changeDao: AppChangeDao,
    private val db: de.mptfire.woofwoof.core.db.WoofDatabase,
) {
    private val scanMutex = Mutex()
    private val heavyInFlight = ConcurrentHashMap.newKeySet<String>()
    private val json = Json { ignoreUnknownKeys = true }

    data class ScanResult(
        val scanned: Int,
        val installed: Int,
        val updated: Int,
        val removed: Int,
        val securityEvents: Int,
    )

    sealed class ScanProgress {
        data object Idle : ScanProgress()
        data class Running(val done: Int, val total: Int) : ScanProgress()
        data class Failed(val message: String) : ScanProgress()
        data object Done : ScanProgress()
    }

    data class DeepScanProgress(
        val step: Int,
        val totalSteps: Int,
        val label: String,
        val fraction: Float,
    )

    private val _scanProgress =
        kotlinx.coroutines.flow.MutableStateFlow<ScanProgress>(ScanProgress.Idle)
    val scanProgress: kotlinx.coroutines.flow.StateFlow<ScanProgress> = _scanProgress

    var lastScanResult: ScanResult? = null
        private set

    /** Fast inventory scan — list usable in seconds with live progress & progressive writes. */
    suspend fun fastScan(): ScanResult = scanMutex.withLock { runScan(light = true) }

    /** Heavy scan: fills hashes, cert, tracker dex-scan, components. Worker path. */
    suspend fun fullScan(): ScanResult = scanMutex.withLock { runScan(light = false) }

    /**
     * Phase 1 (<15 ms, NO global mutex, zero APK hashing):
     * Immediately populates components, unguarded exports, signing cert SHA-256,
     * TLV signature scheme, installer, storage, and battery state.
     */
    suspend fun scanOneFast(packageName: String): AppSnapshotEntity? {
        val prev = snapshotDao.getNow(packageName)
        val cur = scanner.scanOneFast(packageName, prev) ?: return null
        val changes = if (prev != null) {
            diffPairToEntities(prev, cur, includeHeavy = true, now = System.currentTimeMillis())
        } else {
            emptyList()
        }
        db.withTransaction {
            if (changes.isNotEmpty()) changeDao.insertAll(changes)
            snapshotDao.upsertAll(listOf(cur))
        }
        return cur
    }

    /**
     * Phase 2 (non-blocking, per-package guard, NO global mutex):
     * Computes base/split APK SHA-256 and runs offline DEX TrackerScanner with live progress.
     */
    suspend fun scanOneHeavy(
        packageName: String,
        onProgress: ((DeepScanProgress) -> Unit)? = null,
    ): AppSnapshotEntity? {
        if (!heavyInFlight.add(packageName)) return snapshotDao.getNow(packageName)
        return try {
            val prev = snapshotDao.getNow(packageName)
            val cur = scanner.scanOne(packageName, prev) { step, total, label, frac ->
                onProgress?.invoke(DeepScanProgress(step, total, label, frac))
            } ?: return null
            val changes = if (prev != null) {
                diffPairToEntities(prev, cur, includeHeavy = true, now = System.currentTimeMillis())
            } else {
                emptyList()
            }
            db.withTransaction {
                if (changes.isNotEmpty()) changeDao.insertAll(changes)
                snapshotDao.upsertAll(listOf(cur))
            }
            cur
        } finally {
            heavyInFlight.remove(packageName)
        }
    }

    /** Returns APK file size in bytes (for guarding giant APKs >80 MB from auto-hash). */
    fun apkSizeBytes(apkPath: String?): Long =
        apkPath?.let { runCatching { File(it).length() }.getOrDefault(0L) } ?: 0L

    private suspend fun runScan(light: Boolean): ScanResult {
        val t0 = SystemClock.elapsedRealtime()
        return try {
            val previousList = snapshotDao.getAllNow()
            val previous = previousList.associateBy { it.packageName }
            val isBaseline = previous.isEmpty()

            // One-time cleanup for fake baseline floods created by older builds.
            if (!isBaseline && changeDao.countAll() > 25 &&
                changeDao.countNonInstalled() == 0 &&
                changeDao.countDistinctTimestamps() == 1
            ) {
                changeDao.clearAll()
                Log.i("WoofScan", "Pruned fake initial baseline INSTALLED flood from app_changes")
            }

            _scanProgress.value = ScanProgress.Running(0, previous.size.coerceAtLeast(1))

            val progressiveUpsert = light
            val current = scanner.scan(
                previous = previous,
                light = light,
                batchSize = 50,
                onBatch = if (progressiveUpsert) { chunk -> snapshotDao.upsertAll(chunk) } else null,
                onProgress = { done, total ->
                    _scanProgress.value = ScanProgress.Running(done, total)
                },
            )
            val currentPkgs = current.map { it.packageName }.toSet()
            val now = System.currentTimeMillis()

            val diffEvents = if (isBaseline) {
                emptyList()
            } else {
                SnapshotDiffEngine.diff(
                    previous = previousList.map { it.toAuditSnapshot() },
                    current = current.map { it.toAuditSnapshot() },
                    includeHeavy = !light,
                )
            }
            val changes = diffEvents.map { it.toEntity(now) }
            val installed = diffEvents.count { it.kind == AuditChangeKind.INSTALLED }
            val updated = diffEvents.count {
                it.kind == AuditChangeKind.UPDATED || it.kind == AuditChangeKind.VERSION_DOWNGRADE
            }
            val removedPkgs = previous.keys - currentPkgs
            val security = diffEvents.count { it.severity != AuditSeverity.INFO }

            db.withTransaction {
                if (changes.isNotEmpty()) changeDao.insertAll(changes)
                if (!progressiveUpsert) snapshotDao.upsertAll(current)
                if (removedPkgs.isNotEmpty()) snapshotDao.deleteRemoved(removedPkgs.toList())
            }

            val ms = SystemClock.elapsedRealtime() - t0
            Log.i(
                "WoofScan",
                "ScanRepository(light=$light): scanned=${current.size} installed=$installed " +
                    "updated=$updated removed=${removedPkgs.size} security=$security ms=$ms",
            )
            val result = ScanResult(current.size, installed, updated, removedPkgs.size, security)
            lastScanResult = result
            _scanProgress.value = ScanProgress.Done
            result
        } catch (ce: CancellationException) {
            _scanProgress.value = ScanProgress.Idle
            throw ce
        } catch (t: Throwable) {
            _scanProgress.value = ScanProgress.Failed(t.message ?: t::class.java.simpleName)
            throw t
        }
    }

    private fun diffPairToEntities(
        prev: AppSnapshotEntity,
        cur: AppSnapshotEntity,
        includeHeavy: Boolean,
        now: Long,
    ): List<AppChangeEntity> =
        SnapshotDiffEngine.diffPair(prev.toAuditSnapshot(), cur.toAuditSnapshot(), includeHeavy)
            .map { it.toEntity(now) }

    private fun AppSnapshotEntity.toAuditSnapshot(): AppAuditSnapshot {
        val perms = runCatching {
            json.decodeFromString<List<PermissionEntry>>(permissionsJson)
        }.getOrDefault(emptyList())
        val grantedDangerous = perms.filter { it.g && it.n in DANGEROUS }.map { it.n }.toSet()
        val hasInternet = perms.any { it.n == "android.permission.INTERNET" }
        val trackerIds = extractTrackerIds(trackersJson)
        return AppAuditSnapshot(
            packageName = packageName,
            label = label,
            versionName = versionName,
            versionCode = versionCode,
            targetSdk = targetSdk,
            isSystemApp = isSystemApp,
            isDebuggable = isDebuggable,
            usesCleartextTraffic = usesCleartextTraffic,
            hasInternetPermission = hasInternet,
            allowBackup = allowBackup,
            signingCertSha256 = signingCertSha256,
            signingSchemeVersion = signingSchemeVersion,
            baseApkSha256 = baseApkSha256,
            installerPackage = installerPackage,
            totalSizeBytes = storageBytes,
            unguardedExportedCount = unguardedExportedCount,
            grantedDangerousPermissions = grantedDangerous,
            trackerIds = trackerIds,
            trackerScanned = baseApkSha256 != null || trackersJson != "[]",
            batteryExempt = batteryOptimizationExempt,
            lastUsedAtMs = lastUsedAtMs,
            lastUpdateTimeMs = lastUpdateTimeMs,
        )
    }

    private fun extractTrackerIds(trackersJson: String): Set<String> {
        if (trackersJson.isBlank() || trackersJson == "[]") return emptySet()
        return runCatching {
            val arr = json.parseToJsonElement(trackersJson) as? JsonArray ?: return emptySet()
            arr.mapNotNullTo(HashSet()) { el ->
                (el as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull
            }
        }.getOrDefault(emptySet())
    }

    private fun AuditChangeEvent.toEntity(now: Long): AppChangeEntity {
        val type = when (kind) {
            AuditChangeKind.INSTALLED -> ChangeType.INSTALLED
            AuditChangeKind.UPDATED -> ChangeType.UPDATED
            AuditChangeKind.VERSION_DOWNGRADE -> ChangeType.VERSION_DOWNGRADE
            AuditChangeKind.REMOVED -> ChangeType.REMOVED
            AuditChangeKind.CERT_CHANGED -> ChangeType.CERT_CHANGED
            AuditChangeKind.APK_HASH_CHANGED -> ChangeType.APK_HASH_CHANGED
            AuditChangeKind.TARGET_SDK_DOWNGRADE -> ChangeType.TARGET_SDK_DOWNGRADE
            AuditChangeKind.NEW_DANGEROUS_PERMISSION -> ChangeType.NEW_DANGEROUS_PERMISSION
            AuditChangeKind.TRACKER_ADDED -> ChangeType.TRACKER_ADDED
            AuditChangeKind.INSTALLER_CHANGED -> ChangeType.INSTALLER_CHANGED
            AuditChangeKind.APP_SIZE_CHANGED -> ChangeType.APP_SIZE_CHANGED
        }
        val sev = when (severity) {
            AuditSeverity.INFO -> ChangeSeverity.INFO
            AuditSeverity.MEDIUM -> ChangeSeverity.MEDIUM
            AuditSeverity.HIGH -> ChangeSeverity.HIGH
            AuditSeverity.CRITICAL -> ChangeSeverity.CRITICAL
        }
        val formattedNew = if (kind == AuditChangeKind.INSTALLED && newValue != null) {
            jsonObj("version" to newValue)
        } else {
            newValue
        }
        return AppChangeEntity(
            packageName = packageName,
            changeType = type,
            severity = sev,
            oldValueJson = oldValue,
            newValueJson = formattedNew,
            detectedAtMs = now,
        )
    }

    private fun jsonObj(vararg pairs: Pair<String, String>): String =
        buildJsonObject { pairs.forEach { put(it.first, JsonPrimitive(it.second)) } }.toString()

    companion object {
        const val AUTO_HASH_MAX_BYTES = 80L * 1024 * 1024 // 80 MB guard

        private val DANGEROUS = setOf(
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.READ_SMS",
            "android.permission.SEND_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_CONTACTS",
            "android.permission.WRITE_CONTACTS",
            "android.permission.READ_CALL_LOG",
            "android.permission.WRITE_CALL_LOG",
            "android.permission.CALL_PHONE",
            "android.permission.BODY_SENSORS",
            "android.permission.READ_PHONE_STATE",
        )
    }
}
