package de.mptfire.woofwoof.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mptfire.woofwoof.core.db.AppSnapshotDao
import de.mptfire.woofwoof.core.db.AppSnapshotEntity
import de.mptfire.woofwoof.core.repo.ScanRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppDetailViewModel(
    private val snapshotDao: AppSnapshotDao,
    private val repo: ScanRepository,
    private val packageName: String,
) : ViewModel() {

    val app: StateFlow<AppSnapshotEntity?> = snapshotDao.observeOne(packageName)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _hashing = MutableStateFlow(false)
    val hashing: StateFlow<Boolean> = _hashing

    private val _deepProgress = MutableStateFlow<ScanRepository.DeepScanProgress?>(null)
    val deepProgress: StateFlow<ScanRepository.DeepScanProgress?> = _deepProgress

    private val _apkSizeBytes = MutableStateFlow(0L)
    val apkSizeBytes: StateFlow<Long> = _apkSizeBytes

    private val _hashSkippedForSize = MutableStateFlow(false)
    val hashSkippedForSize: StateFlow<Boolean> = _hashSkippedForSize

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // Phase 1 (<15 ms, NO global mutex, zero APK hashing):
            // Instant Components, Unguarded exports, Cert SHA-256, TLV sig scheme.
            val fast = try {
                repo.scanOneFast(packageName)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                android.util.Log.e("WoofScan", "scanOneFast($packageName) failed", t)
                runCatching { snapshotDao.getNow(packageName) }.getOrNull()
            } ?: return@launch

            val size = repo.apkSizeBytes(fast.apkPath)
            _apkSizeBytes.value = size

            // Phase 2 (background per-package, NO global mutex):
            // Auto-hash only APKs <= 80 MB; larger APKs stay tap-to-run to avoid slow spins.
            if (fast.baseApkSha256 == null) {
                if (size in 1L..ScanRepository.AUTO_HASH_MAX_BYTES) {
                    runHeavyScan()
                } else if (size > ScanRepository.AUTO_HASH_MAX_BYTES) {
                    _hashSkippedForSize.value = true
                }
            }
        }
    }

    fun runHeavyScan() {
        if (_hashing.value) return
        _hashSkippedForSize.value = false
        _hashing.value = true
        _deepProgress.value = ScanRepository.DeepScanProgress(1, 3, "1/3 Starting deep scan…", 0.04f)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repo.scanOneHeavy(packageName) { p ->
                    _deepProgress.value = p
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                android.util.Log.e("WoofScan", "scanOneHeavy($packageName) failed", t)
            } finally {
                _hashing.value = false
                _deepProgress.value = null
            }
        }
    }
}
