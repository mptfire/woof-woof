package de.mptfire.woofwoof.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mptfire.woofwoof.core.db.AppGroupEntity
import de.mptfire.woofwoof.core.sysinfo.SystemPackageGuide
import de.mptfire.woofwoof.core.sysinfo.SystemPackageTier
import de.mptfire.woofwoof.core.verify.ApkVerifier
import de.mptfire.woofwoof.core.verify.OfflineVerifyResult
import de.mptfire.woofwoof.core.verify.OfflineVerifyStatus
import de.mptfire.woofwoof.ui.components.AppIcon
import de.mptfire.woofwoof.ui.components.MoveToGroupDialog
import de.mptfire.woofwoof.ui.components.TermButton
import de.mptfire.woofwoof.ui.components.TermCard
import de.mptfire.woofwoof.ui.components.TermTag
import de.mptfire.woofwoof.ui.components.TermTextField
import de.mptfire.woofwoof.ui.components.TermTonalButton
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors
import de.mptfire.woofwoof.ui.theme.WoofPrefsStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PERM_ENTRY_REGEX = Regex("\"n\"\\s*:")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    packageName: String,
    groups: List<AppGroupEntity> = emptyList(),
    currentGroupId: Long? = null,
    onSelectGroup: (Long?) -> Unit = {},
    onCreateGroupAndAssign: (String) -> Unit = {},
    onNotify: (String) -> Unit = {},
    onBack: () -> Unit,
    onOpenComponents: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onExtractApk: () -> Unit = {},
    onSaveIcon: () -> Unit = {},
    onUninstall: () -> Unit = {},
    vm: AppDetailViewModel,
) {
    val ctx = LocalContext.current
    val ext = LocalWoofSemanticColors.current
    val app by vm.app.collectAsStateWithLifecycle()
    val hashing by vm.hashing.collectAsStateWithLifecycle()
    val deepProgress by vm.deepProgress.collectAsStateWithLifecycle()
    val apkSizeBytes by vm.apkSizeBytes.collectAsStateWithLifecycle()
    val hashSkippedForSize by vm.hashSkippedForSize.collectAsStateWithLifecycle()
    val prefs by WoofPrefsStore.state.collectAsStateWithLifecycle()
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    var showGroupDialog by remember { mutableStateOf(false) }
    var showVerifyDialog by remember { mutableStateOf(false) }
    var pathsExpanded by remember { mutableStateOf(false) }

    val sysEntry = remember(packageName) { SystemPackageGuide.lookup(ctx, packageName) }

    val liveInfo = remember(packageName, app?.lastUpdateTimeMs) {
        runCatching {
            val pi = ctx.packageManager.getPackageInfo(packageName, 0)
            val uid = pi.applicationInfo?.uid
            val splitCount = pi.applicationInfo?.splitSourceDirs?.size ?: 0
            uid to splitCount
        }.getOrNull()
    }
    val uid = liveInfo?.first
    val splitCount = liveInfo?.second ?: 0

    val openUsageSettings = {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }
    val openAppInfo = {
        runCatching {
            ctx.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }

    fun copyValue(label: String, value: String) {
        if (value.isBlank()) return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        onNotify("Copied $label")
    }

    val currentGroupName = groups.firstOrNull { it.id == currentGroupId }?.name

    if (showGroupDialog) {
        MoveToGroupDialog(
            appLabel = app?.label ?: packageName,
            groups = groups,
            currentGroupId = currentGroupId,
            onSelectGroup = onSelectGroup,
            onCreateAndAssign = onCreateGroupAndAssign,
            onDismiss = { showGroupDialog = false },
        )
    }

    if (showVerifyDialog) {
        val cur = app
        VerifyHashDialog(
            appLabel = cur?.label ?: packageName,
            baseHash = cur?.baseApkSha256,
            certHash = cur?.signingCertSha256,
            splitHash = cur?.splitApksSha256,
            onDismiss = { showVerifyDialog = false },
        )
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
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TermTonalButton(
                text = "<-",
                onClick = onBack,
                containerColor = ext.blockSoft,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                app?.label ?: packageName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        // Top slim 0dp per-app deep-scan progress bar (auto-hides when done)
        AnimatedVisibility(visible = hashing || deepProgress != null) {
            val p = deepProgress
            val pct = ((p?.fraction ?: 0.05f) * 100f).toInt().coerceIn(0, 100)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(ext.blockMid),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        p?.label ?: "Deep scanning APK…",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$pct%",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(ext.blockSoft),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((p?.fraction ?: 0.05f).coerceIn(0.04f, 1f))
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }

        val current = app ?: return
        val permCount = remember(current.permissionsJson) {
            PERM_ENTRY_REGEX.findAll(current.permissionsJson).count()
        }
        val trackerScanned = current.baseApkSha256 != null || current.trackerCount > 0

        val postureFlags = remember(current) {
            buildList {
                if (current.isDebuggable) add(Triple("DEBUGGABLE", "android:debuggable=true allows runtime injection", true))
                if (current.signingSchemeVersion in 1..1) add(Triple("LEGACY v1 SIG", "Missing v2/v3 APK signature block", true))
                if (current.usesCleartextTraffic) add(Triple("CLEARTEXT HTTP", "Unencrypted network traffic permitted", true))
                if (current.unguardedExportedCount > 0) add(
                    Triple(
                        "${current.unguardedExportedCount} UNGUARDED EXPORTS",
                        "Exported components without permission guard",
                        current.unguardedExportedCount >= 3,
                    )
                )
                if (current.trackerCount > 0) add(
                    Triple(
                        "${current.trackerCount} TRACKER SDK${if (current.trackerCount == 1) "" else "S"}",
                        "Matched during offline DEX signature scan",
                        current.trackerCount >= 3,
                    )
                )
                if (current.allowBackup) add(Triple("ALLOW_BACKUP", "Data may be exposed via ADB/cloud backup", false))
                if (current.targetSdk in 1..32) add(Triple("OLD TARGET SDK ${current.targetSdk}", "Below recommended API 33 baseline", false))
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 1. Hero block
            TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppIcon(packageName = current.packageName, label = current.label, size = 56.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            current.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            current.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(enabled = prefs.autoCopyOnTap) {
                                copyValue("package", current.packageName)
                            },
                        )
                    }
                    TermTag(
                        text = "[ CP ]",
                        containerColor = ext.blockSoft,
                        contentColor = MaterialTheme.colorScheme.primary,
                        onClick = { copyValue("package", current.packageName) },
                    )
                }
            }

            // 2. Borderless square action buttons (FlowRow wraps cleanly)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TermTonalButton(
                    text = "[ COMP ${current.activitiesCount + current.servicesCount + current.receiversCount + current.providersCount} ]",
                    onClick = onOpenComponents,
                    containerColor = ext.blockCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                TermTonalButton(
                    text = "[ PERM $permCount ]",
                    onClick = onOpenPermissions,
                    containerColor = ext.blockCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                TermTonalButton(
                    text = if (currentGroupName != null) "[ GRP: ${currentGroupName.uppercase()} ]" else "[ + GROUP ]",
                    onClick = { showGroupDialog = true },
                    containerColor = if (currentGroupName != null) ext.blockMid else ext.blockCard,
                    contentColor = MaterialTheme.colorScheme.primary,
                )
                TermTonalButton(
                    text = when {
                        hashing -> "[ SCANNING… ]"
                        current.baseApkSha256 == null -> "[ HASH & DEX ]"
                        else -> "[ RE-SCAN DEX ]"
                    },
                    selected = current.baseApkSha256 == null && !hashing,
                    onClick = { if (!hashing) vm.runHeavyScan() },
                )
                TermTonalButton(
                    text = "[ VERIFY HASH ]",
                    onClick = { showVerifyDialog = true },
                    containerColor = ext.blockMid,
                    contentColor = MaterialTheme.colorScheme.primary,
                )
                TermTonalButton(
                    text = "[ EXTRACT APK ]",
                    onClick = onExtractApk,
                    containerColor = ext.blockCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                TermTonalButton(
                    text = "[ SAVE ICON ]",
                    onClick = onSaveIcon,
                    containerColor = ext.blockCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                TermTonalButton(
                    text = "[ APP INFO ]",
                    onClick = openAppInfo,
                    containerColor = ext.blockCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                if (!current.isSystemApp) {
                    TermTonalButton(
                        text = "[ UNINSTALL ]",
                        onClick = onUninstall,
                        containerColor = ext.criticalBlock,
                        contentColor = ext.criticalText,
                    )
                }
            }

            // 3. Offline System-App Reference Guide (read-only)
            if (sysEntry != null) {
                val (uBg, uFg) = when (sysEntry.tier()) {
                    SystemPackageTier.SAFE -> ext.verifiedBlock to ext.verifiedText
                    SystemPackageTier.ADVANCED -> ext.warnBlock to ext.warnText
                    SystemPackageTier.EXPERT -> ext.emberBlock to ext.emberText
                    SystemPackageTier.UNSAFE -> ext.criticalBlock to ext.criticalText
                }
                TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "> SYSTEM PACKAGE INFO",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TermTag(text = sysEntry.tier().label, containerColor = uBg, contentColor = uFg)
                    }
                    Text(
                        sysEntry.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(
                        "Offline system package reference (${sysEntry.list}) · informational only",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            // 4. Deterministic Security Posture
            TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(
                    "> SECURITY POSTURE",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                if (postureFlags.isEmpty()) {
                    TermTag(
                        text = "[ OK ] no deterministic risk flags triggered",
                        containerColor = ext.verifiedBlock,
                        contentColor = ext.verifiedText,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        postureFlags.forEach { (title, desc, critical) ->
                            val bg = if (critical) ext.criticalBlock else ext.warnBlock
                            val fg = if (critical) ext.criticalText else ext.warnText
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .background(bg)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    title,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = fg,
                                )
                                Text(
                                    desc,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = fg,
                                )
                            }
                        }
                    }
                }
            }

            // 5. Core Package Facts
            TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(
                    "> PACKAGE FACTS",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FactRow("Version", "${current.versionName ?: "—"} (${current.versionCode})", prefs.autoCopyOnTap, ::copyValue)
                    FactRow("SDK", "min ${current.minSdk} · target ${current.targetSdk}", prefs.autoCopyOnTap, ::copyValue)
                    FactRow("UID", uid?.toString() ?: "—", prefs.autoCopyOnTap, ::copyValue)
                    FactRow(
                        "Type",
                        "${if (current.isSystemApp) "System" else "User"}${if (!current.isEnabled) " · disabled" else ""}",
                        prefs.autoCopyOnTap,
                        ::copyValue,
                    )
                    FactRow("Install source", humanInstaller(current.installerPackage), prefs.autoCopyOnTap, ::copyValue)
                    FactRow("Split APKs", if (splitCount == 0) "No" else "Yes ($splitCount splits)", prefs.autoCopyOnTap, ::copyValue)
                    FactRow("Installed", fmt.format(Date(current.firstInstallTimeMs)), prefs.autoCopyOnTap, ::copyValue)
                    FactRow("Last updated", fmt.format(Date(current.lastUpdateTimeMs)), prefs.autoCopyOnTap, ::copyValue)
                    FactRow(
                        "Storage",
                        if (current.storageBytes >= 0) formatBytes(current.storageBytes) else "[ tap to grant Usage Access ]",
                        prefs.autoCopyOnTap,
                        ::copyValue,
                        onRowClick = if (current.storageBytes < 0) openUsageSettings else null,
                    )
                    FactRow(
                        "Last used",
                        if (current.lastUsedAtMs > 0) fmt.format(Date(current.lastUsedAtMs)) else "[ tap to grant Usage Access ]",
                        prefs.autoCopyOnTap,
                        ::copyValue,
                        onRowClick = if (current.lastUsedAtMs <= 0) openUsageSettings else null,
                    )
                    FactRow(
                        "Battery optimization",
                        if (current.batteryOptimizationExempt) "Exempt (unrestricted)" else "Optimized",
                        prefs.autoCopyOnTap,
                        ::copyValue,
                    )
                    FactRow(
                        "Trackers",
                        when {
                            !trackerScanned -> if (hashing) "scanning DEX…" else "not yet scanned"
                            current.trackerCount == 0 -> "0 detected"
                            else -> "${current.trackerCount} detected"
                        },
                        prefs.autoCopyOnTap,
                        ::copyValue,
                    )
                }
            }

            // 6. Signing & APK Hashes (non-blocking — giant APKs >80 MB are tap-to-run)
            TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(
                    "> SIGNING & HASHES",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FactRow(
                        "Cert SHA-256",
                        current.signingCertSha256.ifEmpty { "unavailable" },
                        prefs.autoCopyOnTap,
                        ::copyValue,
                    )
                    FactRow(
                        "Signature scheme",
                        if (current.signingSchemeVersion > 0) "v${current.signingSchemeVersion}" else "—",
                        prefs.autoCopyOnTap,
                        ::copyValue,
                    )

                    if (hashing) {
                        Text(
                            deepProgress?.label ?: "computing APK SHA-256 & DEX trackers…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else if (current.baseApkSha256 == null) {
                        val sizeText = if (apkSizeBytes > 0) " (${formatBytes(apkSizeBytes)})" else ""
                        Text(
                            if (hashSkippedForSize) "Large APK$sizeText — tap [ HASH & DEX ] at top to run on demand."
                            else "Not yet hashed — tap [ HASH & DEX ] at top to compute SHA-256 & scan DEX.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FactRow(
                            "Base APK SHA-256",
                            current.baseApkSha256 ?: "unavailable",
                            prefs.autoCopyOnTap,
                            ::copyValue,
                        )
                        current.splitApksSha256?.let {
                            FactRow("Split APKs SHA-256", it, prefs.autoCopyOnTap, ::copyValue)
                        }
                    }
                }
            }

            // 7. Collapsible APK & Data Paths
            TermCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { pathsExpanded = !pathsExpanded }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "> APK & DATA PATHS",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        if (pathsExpanded) "[ - ]" else "[ + ]",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = pathsExpanded) {
                    Column(
                        Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FactRow("Base APK path", current.apkPath ?: "unavailable", prefs.autoCopyOnTap, ::copyValue)
                        FactRow("Data directory", current.dataDir ?: "unavailable", prefs.autoCopyOnTap, ::copyValue)
                    }
                }
            }

            Text(
                if (prefs.autoCopyOnTap) "tap any value row to copy (configurable in Settings)"
                else "use [ CP ] buttons to copy values",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun VerifyHashDialog(
    appLabel: String,
    baseHash: String?,
    certHash: String?,
    splitHash: String?,
    onDismiss: () -> Unit,
) {
    val ext = LocalWoofSemanticColors.current
    var input by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<OfflineVerifyResult?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(ext.blockCard)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "> OFFLINE HASH VERIFY",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "Paste SHA-256 or signing cert fingerprint for $appLabel (from GitHub, ngit, F-Droid, or release checksums):",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TermTextField(
                value = input,
                onValueChange = { input = it; result = null },
                placeholder = "sha256:… or AA:BB:…",
                prefix = "#",
                containerColor = ext.blockSoft,
                modifier = Modifier.fillMaxWidth(),
            )
            result?.let { r ->
                val (bg, fg) = when (r.status) {
                    OfflineVerifyStatus.MATCH_APK,
                    OfflineVerifyStatus.MATCH_CERT,
                    OfflineVerifyStatus.MATCH_BOTH -> ext.verifiedBlock to ext.verifiedText
                    OfflineVerifyStatus.HASH_MISMATCH,
                    OfflineVerifyStatus.CERT_MISMATCH -> ext.criticalBlock to ext.criticalText
                    OfflineVerifyStatus.INVALID_INPUT -> ext.warnBlock to ext.warnText
                }
                Text(
                    r.summary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = fg,
                    modifier = Modifier.fillMaxWidth().background(bg).padding(10.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            ) {
                TermTonalButton(text = "[ CLOSE ]", onClick = onDismiss)
                TermButton(
                    text = "[ CHECK ]",
                    enabled = input.isNotBlank(),
                    onClick = {
                        result = ApkVerifier.verifySingle(input, baseHash, certHash, splitHash)
                    },
                )
            }
        }
    }
}

@Composable
private fun FactRow(
    label: String,
    value: String,
    autoCopy: Boolean,
    onCopy: (String, String) -> Unit,
    onRowClick: (() -> Unit)? = null,
) {
    val ext = LocalWoofSemanticColors.current
    val clickableMod = when {
        onRowClick != null -> Modifier.clickable(onClick = onRowClick)
        autoCopy -> Modifier.clickable { onCopy(label, value) }
        else -> Modifier
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(clickableMod),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = ext.emberText)
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = if (onRowClick != null) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (onRowClick == null) {
            TermTag(
                text = "CP",
                containerColor = ext.blockSoft,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { onCopy(label, value) },
            )
        }
    }
}

private fun humanInstaller(pkg: String?): String = when (pkg) {
    null, "" -> "Unknown / sideloaded"
    "com.android.vending" -> "Google Play (com.android.vending)"
    "org.fdroid.fdroid" -> "F-Droid (org.fdroid.fdroid)"
    else -> pkg
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}
