package de.mptfire.woofwoof.core.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Foreground install/update/remove listener.
 * Always enqueues a fast LIGHT reconcile (zero APK file I/O) so opening
 * App Detail never competes with a 502-app heavy scan.
 */
class RuntimeChangeMonitor(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
) : DefaultLifecycleObserver {

    private var lastResumeReconcileMs = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart ?: return
            if (pkg == ctx.packageName) return
            ChangeWorker.enqueueNow(ctx, lightOnly = true)
        }
    }

    override fun onResume(owner: LifecycleOwner) {
        val now = System.currentTimeMillis()
        if (now - lastResumeReconcileMs > 60_000L) {
            lastResumeReconcileMs = now
            ChangeWorker.enqueueNow(context, delaySeconds = 4L, lightOnly = true)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        context.registerReceiver(receiver, filter)
    }

    override fun onPause(owner: LifecycleOwner) {
        runCatching { context.unregisterReceiver(receiver) }
    }
}
