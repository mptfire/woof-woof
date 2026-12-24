package de.mptfire.woofwoof.core.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.mptfire.woofwoof.core.notify.ChangeAlertNotifier
import de.mptfire.woofwoof.core.repo.ScanRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Change monitor pipeline (M3):
 * receiver/resume → light or heavy scan → diff → change log → (opt-in) local alert.
 * No network, no remote triggers.
 *
 * IMPORTANT: Always rethrow CancellationException so WorkManager/MIUI suspensions
 * never turn into a 10-second retry storm starving foreground UI scans.
 */
class ChangeWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params), KoinComponent {

    private val repo by inject<ScanRepository>()
    private val changeDao by inject<de.mptfire.woofwoof.core.db.AppChangeDao>()

    override suspend fun doWork(): Result {
        val lightOnly = inputData.getBoolean(KEY_LIGHT_ONLY, true)
        val scanResult = try {
            if (lightOnly) repo.fastScan() else repo.fullScan()
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e("WoofScan", "ChangeWorker(light=$lightOnly) failed", t)
            false
        }

        if (scanResult && !lightOnly) {
            applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_FULL_SCAN_MS, System.currentTimeMillis())
                .apply()
        }

        try {
            val cutoff = System.currentTimeMillis() - RETENTION_MS
            changeDao.pruneOlderThan(cutoff)
            pruneCacheDir(java.io.File(applicationContext.cacheDir, "extracted"), cutoff)
            pruneCacheDir(java.io.File(applicationContext.cacheDir, "exports"), cutoff)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e("WoofScan", "ChangeWorker prune failed", t)
        }

        try {
            ChangeAlertNotifier.notifyPending(applicationContext, changeDao)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e("WoofScan", "ChangeWorker notify failed", t)
        }

        return if (scanResult || runAttemptCount >= 1) Result.success() else Result.retry()
    }

    private fun pruneCacheDir(dir: java.io.File, cutoffMs: Long) {
        if (!dir.exists() || !dir.isDirectory) return
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoffMs) {
                runCatching { f.delete() }
            }
        }
    }

    companion object {
        const val RETENTION_MS = 7L * 86_400_000L
        const val PREFS_NAME = "woof_scan_prefs"
        const val KEY_LAST_FULL_SCAN_MS = "last_full_scan_ms"
        const val KEY_LIGHT_ONLY = "light_only"
        const val RECONCILE_COOLDOWN_MS = 12L * 3_600_000L // 12 hours

        /** Enqueue light reconcile (fast, no APK hashing) or heavy diff scan. */
        fun enqueueNow(context: Context, delaySeconds: Long = 0L, lightOnly: Boolean = true) {
            val req = OneTimeWorkRequestBuilder<ChangeWorker>()
                .setInputData(Data.Builder().putBoolean(KEY_LIGHT_ONLY, lightOnly).build())
                .apply {
                    if (delaySeconds > 0L) setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                }
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                if (lightOnly) "woof-change-light" else "woof-change-scan",
                ExistingWorkPolicy.KEEP,
                req,
            )
        }

        /** Daily safety-net light reconcile (fast ~1s, zero bulk APK hashing or scanMutex stall). */
        fun scheduleDaily(context: Context) {
            val req = PeriodicWorkRequestBuilder<ChangeWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(6, TimeUnit.HOURS)
                .setInputData(Data.Builder().putBoolean(KEY_LIGHT_ONLY, true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "woof-change-daily",
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }
    }
}

/**
 * Exported receiver listening to PROTECTED system broadcasts only.
 * Runs light reconcile immediately (never stalls UI with 502-app hashing).
 */
class ChangeMonitorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACCEPTED_ACTIONS) return
        val pkg = intent.data?.schemeSpecificPart ?: return
        if (pkg == context.packageName) return
        ChangeWorker.enqueueNow(context, lightOnly = true)
    }

    companion object {
        private val ACCEPTED_ACTIONS = setOf(
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_REPLACED,
            Intent.ACTION_PACKAGE_FULLY_REMOVED,
            Intent.ACTION_PACKAGE_DATA_CLEARED,
        )
    }
}

fun scheduleChangeMonitor(context: Context) {
    ChangeWorker.scheduleDaily(context)
}
