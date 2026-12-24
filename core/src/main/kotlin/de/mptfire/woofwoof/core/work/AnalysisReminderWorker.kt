package de.mptfire.woofwoof.core.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.mptfire.woofwoof.core.repo.ScanRepository
import java.util.concurrent.TimeUnit
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Baseline parity: weekly "new report is ready" reminder (opt-in). */
class AnalysisReminderWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params), KoinComponent {

    private val repo by inject<ScanRepository>()

    override suspend fun doWork(): Result {
        if (!analysisRemindersEnabled(applicationContext)) return Result.success()
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        val nm = NotificationManagerCompat.from(applicationContext)
        nm.createNotificationChannel(
            NotificationChannel(
                "analysis_reminders", "Analysis reminders",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        val last = repo.lastScanResult
        val n = NotificationCompat.Builder(applicationContext, "analysis_reminders")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Woof Woof: new analysis is ready")
            .setContentText(
                last?.let { "Last report: ${it.scanned} apps reviewed. Tap to open." }
                    ?: "Tap to run your first app check."
            )
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(4301, n) }
        return Result.success()
    }

    companion object {
        fun setRemindersEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences("woof_settings", Context.MODE_PRIVATE)
                .edit().putBoolean("analysis_reminders", enabled).apply()
            val wm = WorkManager.getInstance(context)
            if (enabled) {
                wm.enqueueUniquePeriodicWork(
                    "woof-analysis-reminder",
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<AnalysisReminderWorker>(7, TimeUnit.DAYS).build(),
                )
            } else {
                wm.cancelUniqueWork("woof-analysis-reminder")
            }
        }

        fun analysisRemindersEnabled(context: Context): Boolean =
            context.getSharedPreferences("woof_settings", Context.MODE_PRIVATE)
                .getBoolean("analysis_reminders", false)
    }
}
