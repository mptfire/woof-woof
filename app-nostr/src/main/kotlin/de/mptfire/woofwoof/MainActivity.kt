package de.mptfire.woofwoof

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import de.mptfire.woofwoof.R
import de.mptfire.woofwoof.core.ui.scaffold.WoofTab
import de.mptfire.woofwoof.core.ui.scaffold.WoofTabItem
import de.mptfire.woofwoof.core.ui.theme.WoofThemeMode
import de.mptfire.woofwoof.core.ui.theme.WoofWoofTerminalTheme
import de.mptfire.woofwoof.ui.AppNavHost

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tabIcons = mapOf(
            WoofTab.APPS to R.drawable.ic_woof_apps,
            WoofTab.ANALYSIS to R.drawable.ic_woof_audit,
            WoofTab.CHANGES to R.drawable.ic_woof_diff,
            WoofTab.EXPORT to R.drawable.ic_woof_export,
            WoofTab.SETTINGS to R.drawable.ic_woof_config,
        )
        setContent {
            // D-1: LIGHT PURPLE pure default (picker ships in settings polish)
            WoofWoofTerminalTheme(themeMode = WoofThemeMode.LIGHT) {
                AppNavHost(showVerifier = true, tabIcons = tabIcons)
            }
        }
    }
}
