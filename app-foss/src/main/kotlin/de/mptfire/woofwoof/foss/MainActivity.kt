package de.mptfire.woofwoof.foss

import android.app.KeyguardManager
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mptfire.woofwoof.core.ui.scaffold.WoofTab
import de.mptfire.woofwoof.core.work.RuntimeChangeMonitor
import de.mptfire.woofwoof.ui.AppNavHost
import de.mptfire.woofwoof.ui.components.TermButton
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors
import de.mptfire.woofwoof.ui.theme.WoofPrefsStore
import de.mptfire.woofwoof.ui.theme.WoofWoofTheme
import de.mptfire.woofwoof.ui.theme.isWoofDarkTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private var backgroundedAtMs: Long = 0L
    private val relockNonce = MutableStateFlow(0)

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            backgroundedAtMs = SystemClock.elapsedRealtime()
        }
    }

    override fun onStart() {
        super.onStart()
        val pausedAt = backgroundedAtMs
        if (pausedAt > 0L && SystemClock.elapsedRealtime() - pausedAt > LOCK_GRACE_MS) {
            relockNonce.value += 1
        }
        backgroundedAtMs = 0L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        WoofPrefsStore.init(this)
        val tabIcons = mapOf(
            WoofTab.APPS to R.drawable.ic_woof_apps,
            WoofTab.ANALYSIS to R.drawable.ic_woof_audit,
            WoofTab.CHANGES to R.drawable.ic_woof_diff,
            WoofTab.EXPORT to R.drawable.ic_woof_export,
            WoofTab.SETTINGS to R.drawable.ic_woof_config,
        )
        setContent {
            val prefs by WoofPrefsStore.state.collectAsStateWithLifecycle()
            val nonce by relockNonce.collectAsStateWithLifecycle()
            val isDark = isWoofDarkTheme(prefs.themeMode)
            var unlocked by rememberSaveable { mutableStateOf(!prefs.appLockEnabled) }

            LaunchedEffect(nonce, prefs.appLockEnabled) {
                if (nonce > 0 && prefs.appLockEnabled) {
                    unlocked = false
                }
            }

            val authLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { res ->
                if (res.resultCode == RESULT_OK) unlocked = true
            }

            LaunchedEffect(prefs.flagSecure) {
                if (prefs.flagSecure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            WoofWoofTheme(themeMode = prefs.themeMode) {
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val monitor = RuntimeChangeMonitor(context.applicationContext, lifecycleOwner)
                    lifecycleOwner.lifecycle.addObserver(monitor)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(monitor) }
                }

                if (prefs.appLockEnabled && !unlocked) {
                    val ext = LocalWoofSemanticColors.current
                    val triggerAuth = {
                        val km = context.getSystemService(KeyguardManager::class.java)
                        @Suppress("DEPRECATION")
                        val intent = km?.createConfirmDeviceCredentialIntent(
                            "Woof Woof Locked",
                            "Authenticate to inspect installed apps",
                        )
                        if (intent != null) authLauncher.launch(intent) else unlocked = true
                    }
                    LaunchedEffect(Unit) { triggerAuth() }
                    Column(
                        Modifier.fillMaxSize().background(ext.canvas).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "> WOOF WOOF LOCKED",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TermButton(text = "[ UNLOCK ]", onClick = triggerAuth)
                    }
                } else {
                    AppNavHost(
                        showVerifier = false, // offline build: zero Nostr UI
                        tabIcons = tabIcons,
                        isDarkTheme = isDark,
                    )
                }
            }
        }
    }

    companion object {
        private const val LOCK_GRACE_MS = 30_000L
    }
}
