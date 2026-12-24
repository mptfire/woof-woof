package de.mptfire.woofwoof.privileged

import android.content.pm.PackageManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import de.mptfire.woofwoof.core.privileged.PrivilegeTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import rikka.sui.Sui

/**
 * Lifecycle-aware Shizuku controller (senior patch 4.5):
 * registers binder/permission listeners so Settings updates live
 * without reopening; start/stop from a lifecycle owner.
 */
class ShizukuLifecycleController(private val packageName: String) :
    DefaultLifecycleObserver {

    private val _tier = MutableStateFlow(PrivilegeTier.STANDARD)
    val tier: StateFlow<PrivilegeTier> = _tier.asStateFlow()

    private val _authorized = MutableStateFlow(false)
    val authorized: StateFlow<Boolean> = _authorized.asStateFlow()

    private val binderReceived = Shizuku.OnBinderReceivedListener { refreshState() }
    private val binderDead = Shizuku.OnBinderDeadListener {
        _tier.value = PrivilegeTier.STANDARD
        _authorized.value = false
    }
    private val permResult =
        Shizuku.OnRequestPermissionResultListener { reqCode, grantResult ->
            if (reqCode == REQ_CODE) {
                _authorized.value =
                    grantResult == PackageManager.PERMISSION_GRANTED
                refreshState()
            }
        }

    fun start(owner: LifecycleOwner) {
        runCatching { Sui.init(packageName) }
        runCatching { Shizuku.addBinderReceivedListenerSticky(binderReceived) }
        runCatching { Shizuku.addBinderDeadListener(binderDead) }
        runCatching { Shizuku.addRequestPermissionResultListener(permResult) }
        refreshState()
        owner.lifecycle.addObserver(this)
    }

    fun stop(owner: LifecycleOwner) {
        runCatching { Shizuku.removeBinderReceivedListener(binderReceived) }
        runCatching { Shizuku.removeBinderDeadListener(binderDead) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permResult) }
        owner.lifecycle.removeObserver(this)
    }

    fun requestPermission() {
        if (Shizuku.pingBinder() && !Shizuku.isPreV11()) {
            Shizuku.requestPermission(REQ_CODE)
        }
    }

    fun refreshState() {
        if (!Shizuku.pingBinder()) {
            _tier.value = PrivilegeTier.STANDARD
            _authorized.value = false
            return
        }
        val uid = runCatching { Shizuku.getUid() }.getOrNull()
        _tier.value = when (uid) {
            0 -> PrivilegeTier.SHIZUKU_ROOT
            2000 -> PrivilegeTier.SHIZUKU_SHELL
            else -> PrivilegeTier.STANDARD
        }
        _authorized.value = runCatching {
            !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    companion object {
        private const val REQ_CODE = 4201
    }
}
