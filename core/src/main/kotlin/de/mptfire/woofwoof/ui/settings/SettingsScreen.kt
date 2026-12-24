package de.mptfire.woofwoof.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mptfire.woofwoof.ui.components.TermButton
import de.mptfire.woofwoof.ui.components.TermCard
import de.mptfire.woofwoof.ui.components.TermTag
import de.mptfire.woofwoof.ui.components.TermTextField
import de.mptfire.woofwoof.ui.components.TermToggle
import de.mptfire.woofwoof.ui.components.TermTonalButton
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors
import de.mptfire.woofwoof.ui.theme.WoofPrefsStore
import de.mptfire.woofwoof.ui.theme.WoofThemeMode
import java.io.File

@Composable
fun SettingsScreen(
    showVerifier: Boolean,
    onNotify: (String) -> Unit = {},
    vm: SettingsViewModel,
) {
    val context = LocalContext.current
    val ext = LocalWoofSemanticColors.current
    val alerts by vm.alertsEnabled.collectAsStateWithLifecycle()
    val reminders by vm.remindersEnabled.collectAsStateWithLifecycle()
    val excluded by vm.excluded.collectAsStateWithLifecycle()
    val relayEntries by vm.relayEntries.collectAsStateWithLifecycle()
    val prefs by WoofPrefsStore.state.collectAsStateWithLifecycle()

    var pendingNotifTarget by remember { mutableStateOf<String?>(null) }
    val notifPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            when (pendingNotifTarget) {
                "alerts" -> vm.setAlerts(true)
                "reminders" -> vm.setAnalysisReminders(true)
            }
        }
        pendingNotifTarget = null
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(ext.canvas),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(ext.blockCard)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "> SETTINGS",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 1. Theme switcher (3-way: Light Purple default / OLED Dark / System)
            TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                Text("> THEME", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(
                    Modifier.padding(top = 8.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WoofThemeMode.entries.forEach { mode ->
                        val short = when (mode) {
                            WoofThemeMode.LIGHT -> "LIGHT"
                            WoofThemeMode.DARK -> "DARK"
                            WoofThemeMode.SYSTEM -> "AUTO"
                        }
                        TermTonalButton(
                            text = if (prefs.themeMode == mode) "[ $short ]" else short,
                            selected = prefs.themeMode == mode,
                            onClick = { WoofPrefsStore.setTheme(context, mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 2. Usability & Privacy
            TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                Text("> USABILITY & PRIVACY", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Column(
                    Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingToggleRow(
                        title = "Auto-copy on tap",
                        desc = "Tap any value in App Detail to copy immediately.",
                        checked = prefs.autoCopyOnTap,
                        onCheckedChange = { WoofPrefsStore.setAutoCopy(context, it) },
                    )
                    SettingToggleRow(
                        title = "Show package names",
                        desc = "Display com.example.app subtitle in Apps list.",
                        checked = prefs.showPackageNameInList,
                        onCheckedChange = { WoofPrefsStore.setShowPackageName(context, it) },
                    )
                    SettingToggleRow(
                        title = "Block screenshots",
                        desc = "Enable FLAG_SECURE to hide screen & Recents preview.",
                        checked = prefs.flagSecure,
                        onCheckedChange = { WoofPrefsStore.setFlagSecure(context, it) },
                    )
                    SettingToggleRow(
                        title = "App lock",
                        desc = "Require device PIN/biometric when opening Woof Woof.",
                        checked = prefs.appLockEnabled,
                        onCheckedChange = { WoofPrefsStore.setAppLock(context, it) },
                    )
                    SettingToggleRow(
                        title = "Change alerts",
                        desc = "Local notifications for HIGH/CRITICAL app changes.",
                        checked = alerts,
                        onCheckedChange = { want ->
                            if (want && Build.VERSION.SDK_INT >= 33) {
                                pendingNotifTarget = "alerts"
                                notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                vm.setAlerts(want)
                            }
                        },
                    )
                    SettingToggleRow(
                        title = "Analysis reminders",
                        desc = "Weekly local notification when a new audit is ready.",
                        checked = reminders,
                        onCheckedChange = { want ->
                            if (want && Build.VERSION.SDK_INT >= 33) {
                                pendingNotifTarget = "reminders"
                                notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                vm.setAnalysisReminders(want)
                            }
                        },
                    )
                }
            }

            // 3. Storage & Usage Access
            TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                Text("> STORAGE & INSIGHTS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(
                    "Grant Usage Access so Smart Analysis and Detail can read storage size and last-used time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TermButton(
                        text = "[ USAGE ACCESS ]",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }
                        },
                    )
                    TermTonalButton(
                        text = "[ CLEAR CACHE ]",
                        onClick = {
                            val removed = clearExportCache(context.cacheDir)
                            onNotify("Cleared $removed cached file(s)")
                        },
                        containerColor = ext.blockSoft,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // 4. Analysis exclusions
            TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                Text("> ANALYSIS EXCLUSIONS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (excluded.isEmpty()) {
                    Text(
                        "None — all apps are analyzed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else {
                    Column(
                        Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        excluded.forEach { pkg ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(ext.blockSoft)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    pkg,
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                TermTag(
                                    text = "[ RESTORE ]",
                                    containerColor = ext.blockMid,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                    onClick = { vm.removeExclusion(pkg) },
                                )
                            }
                        }
                    }
                }
            }

            // 5. Nostr rails (:app-nostr only)
            if (showVerifier) {
                TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("> NOSTR RAILS (OPT-IN)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Column(
                        Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        relayEntries.forEach { entry ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(ext.blockSoft)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    entry.url,
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                TermTag(
                                    text = if (entry.read) "R" else "r-",
                                    containerColor = if (entry.read) ext.verifiedBlock else ext.blockMid,
                                    contentColor = if (entry.read) ext.verifiedText else MaterialTheme.colorScheme.onSurfaceVariant,
                                    onClick = { vm.toggleRelayDirection(entry) },
                                )
                                TermTag(
                                    text = if (entry.write) "W" else "w-",
                                    containerColor = if (entry.write) ext.verifiedBlock else ext.blockMid,
                                    contentColor = if (entry.write) ext.verifiedText else MaterialTheme.colorScheme.onSurfaceVariant,
                                    onClick = { vm.toggleRelayDirection(entry) },
                                )
                                TermTag(
                                    text = "DEL",
                                    containerColor = ext.criticalBlock,
                                    contentColor = ext.criticalText,
                                    onClick = { vm.removeRelay(entry.url) },
                                )
                            }
                        }
                        AddRelayRow(vm)
                        Text(
                            "Opt-in relay publishing lands in the Nostr phase. Zero bytes published.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            // 6. About — Sharp 0dp Dogtoshi brand lockup (GPL-3.0-only)
            Column(Modifier.fillMaxWidth().background(ext.blockCard)) {
                Row(Modifier.fillMaxWidth().height(2.dp)) {
                    Box(Modifier.weight(1f).height(2.dp).background(ext.emberAccent))
                    Box(Modifier.weight(1f).height(2.dp).background(MaterialTheme.colorScheme.primary))
                }
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .background(ext.blockSoft)
                                .padding(4.dp),
                        ) {
                            Image(
                                painter = painterResource(de.mptfire.woofwoof.core.R.drawable.woof_sprite),
                                contentDescription = "Dogtoshi mascot",
                                modifier = Modifier.size(64.dp),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "WOOF ",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    "WOOF",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp,
                                    color = ext.emberAccent,
                                )
                                Text(
                                    " █",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                "THE APP CHECKER",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                "${versionLine(context)} · GPL-3.0-only",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.emberText,
                            )
                        }
                    }
                    Text(
                        "Local-first Android app checker: zero ads, zero Google SDKs, zero telemetry. Offline build carries zero INTERNET permission.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TermTonalButton(
                            text = "[ SOURCE ]",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/mptfire/woof-woof"))
                                    )
                                }
                            },
                            containerColor = ext.blockSoft,
                            contentColor = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TermToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun versionLine(context: android.content.Context): String =
    runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        "v${pi.versionName} (${pi.longVersionCode})"
    }.getOrDefault("")

private fun clearExportCache(cacheDir: File): Int {
    var deleted = 0
    listOf("extracted", "exports").forEach { name ->
        val dir = File(cacheDir, name)
        if (dir.exists()) {
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.delete()) deleted++
            }
        }
    }
    return deleted
}

@Composable
private fun AddRelayRow(vm: SettingsViewModel) {
    var url by remember { mutableStateOf("") }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TermTextField(
            value = url,
            onValueChange = { url = it },
            placeholder = "wss://relay.example",
            modifier = Modifier.weight(1f),
            containerColor = LocalWoofSemanticColors.current.blockSoft,
        )
        TermButton(
            text = "[ ADD ]",
            enabled = url.isNotBlank(),
            onClick = {
                vm.addRelay(url.trim())
                url = ""
            },
        )
    }
}
