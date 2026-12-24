package de.mptfire.woofwoof.core.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.mptfire.woofwoof.core.db.AppChangeDao
import de.mptfire.woofwoof.core.db.ChangeSeverity

/**
 * LOCAL change alerts only (opt-in, default OFF per FOSS plan).
 * Nostr-rails alerts (NIP-17 gift wrap) are the N3 layer.
 */
object ChangeAlertNotifier {

    private const val CHANNEL_ID = "change_alerts"
    private const val PREFS = "settings"
    private const val KEY_ENABLED = "change_alerts_enabled"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, value).apply()
    }

    suspend fun notifyPending(context: Context, changeDao: AppChangeDao) {
        if (!enabled(context)) return
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return

        val nm = NotificationManagerCompat.from(context)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, "App change alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )

        val pending = changeDao.getPendingAlerts()
            .filter { it.severity != ChangeSeverity.INFO }
        if (pending.isEmpty()) return

        val critical = pending.count { it.severity == ChangeSeverity.CRITICAL }
        val high = pending.count { it.severity == ChangeSeverity.HIGH }
        val medium = pending.count { it.severity == ChangeSeverity.MEDIUM }
        val summary = buildString {
            if (critical > 0) append("$critical critical · ")
            if (high > 0) append("$high high · ")
            if (medium > 0) append("$medium medium")
        }.trimEnd(' ', '·')

        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Woof Woof: app changes detected")
            .setContentText(summary.ifEmpty { "${pending.size} changes" })
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(4202, n) } // baseline's worker id, homage
        changeDao.markAlerted(pending.map { it.id }, System.currentTimeMillis())
    }
}
