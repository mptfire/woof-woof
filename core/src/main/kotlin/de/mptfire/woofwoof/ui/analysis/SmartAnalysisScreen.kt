package de.mptfire.woofwoof.ui.analysis

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mptfire.woofwoof.core.analysis.AuditTier
import de.mptfire.woofwoof.core.analysis.SmartSection
import de.mptfire.woofwoof.core.analysis.SmartSectionResult
import de.mptfire.woofwoof.core.audit.AuditPillarScore
import de.mptfire.woofwoof.core.db.PostureHistoryEntity
import de.mptfire.woofwoof.core.repo.ScanRepository
import de.mptfire.woofwoof.core.work.AnalysisReminderWorker
import de.mptfire.woofwoof.ui.components.AppIcon
import de.mptfire.woofwoof.ui.components.TermButton
import de.mptfire.woofwoof.ui.components.TermCard
import de.mptfire.woofwoof.ui.components.TermTag
import de.mptfire.woofwoof.ui.components.TermTonalButton
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors
import de.mptfire.woofwoof.ui.theme.WoofPrefsStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd")

@Composable
fun SmartAnalysisScreen(
    onOpenApp: (String) -> Unit,
    onOpenChanges: () -> Unit = {},
    onNotify: (String) -> Unit = {},
    vm: SmartAnalysisViewModel,
) {
    val context = LocalContext.current
    val ext = LocalWoofSemanticColors.current
    val result by vm.result.collectAsStateWithLifecycle()
    val includeSystem by vm.includeSystem.collectAsStateWithLifecycle()
    val generatedAtMs by vm.generatedAtMs.collectAsStateWithLifecycle()
    val recentChanges by vm.recentChangeCount.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val scanProgress by vm.scanProgress.collectAsStateWithLifecycle()
    val scanMessage by vm.scanMessage.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val prefs by WoofPrefsStore.state.collectAsStateWithLifecycle()

    var showFormula by remember { mutableStateOf(false) }
    var explainSection by remember { mutableStateOf<SmartSection?>(null) }
    var remindersOn by remember {
        mutableStateOf(AnalysisReminderWorker.analysisRemindersEnabled(context))
    }

    LaunchedEffect(scanMessage) {
        scanMessage?.let { msg ->
            onNotify(msg)
            vm.clearScanMessage()
        }
    }

    val notifPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            AnalysisReminderWorker.setRemindersEnabled(context, true)
            remindersOn = true
        }
    }

    val openUsageSettings = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }

    if (showFormula) {
        Dialog(onDismissRequest = { showFormula = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(ext.blockCard)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "> WOOF AUDIT GRADE (100 PTS)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Unique 4-pillar deterministic posture score:\n\n" +
                        "1. HARDENING (30 pts)\n" +
                        "   Debuggable APKs, legacy v1 JAR sigs, outdated targetSdk < 33, light allowBackup weight.\n\n" +
                        "2. EXPOSURE (25 pts)\n" +
                        "   Active non-launcher unguarded exports (from inspected apps) + cleartext HTTP on INTERNET-enabled apps.\n\n" +
                        "3. PRIVACY (25 pts)\n" +
                        "   3+ granted sensitive perms + offline tracker density (only on deep-scanned apps — unscanned apps are never penalized).\n\n" +
                        "4. HYGIENE (20 pts)\n" +
                        "   Recent high/critical change-log alerts + stale apps (>90d unused).\n\n" +
                        "Grades: A+ (95+) · A (88+) · B (75+) · C (60+) · D (45+) · F (<45).\n" +
                        "100% offline, deterministic, zero opaque scoring.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TermButton(text = "[ CLOSE ]", onClick = { showFormula = false })
                }
            }
        }
    }

    explainSection?.let { sec ->
        Dialog(onDismissRequest = { explainSection = null }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(ext.blockCard)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "> [${sec.tier.label}] ${sec.title.uppercase()}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    sec.explainer,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TermButton(text = "[ GOT IT ]", onClick = { explainSection = null })
                }
            }
        }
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
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "> ANALYSIS",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )
            TermTonalButton(
                text = "[ ? FORMULA ]",
                onClick = { showFormula = true },
                containerColor = ext.blockSoft,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }

        val r = result
        if (r == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return
        }

        val usageOff = r.sections.any { it.usageGated }
        val showReminderCard = !remindersOn && !prefs.dismissedReminderBanner
        val posture = r.posture
        val genTime = remember(generatedAtMs) {
            Instant.ofEpochMilli(generatedAtMs).atZone(ZoneId.systemDefault()).format(TIME_FMT)
        }

        LazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 14.dp),
        ) {
            if (showReminderCard) {
                item(key = "reminder-banner") {
                    TermCard(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        containerColor = ext.blockSoft,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "> WEEKLY REPORT REMINDERS",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                "Opt-in local notification when a new audit is ready (off by default).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(
                            Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TermButton(
                                text = "[ ENABLE ]",
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= 33) {
                                        notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        AnalysisReminderWorker.setRemindersEnabled(context, true)
                                        remindersOn = true
                                    }
                                },
                            )
                            TermTonalButton(
                                text = "[ DISMISS ]",
                                onClick = { WoofPrefsStore.setDismissedReminderBanner(context, true) },
                                containerColor = ext.blockMid,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 1. Unique 4-Pillar WOOF AUDIT GRADE Hero Card + Single [ SCAN ] + Live Progress Bar
            item(key = "score") {
                val (scoreBg, scoreFg) = when {
                    posture.totalScore >= 80 -> ext.verifiedBlock to ext.verifiedText
                    posture.totalScore >= 60 -> ext.emberBlock to ext.emberText
                    else -> ext.criticalBlock to ext.criticalText
                }
                TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            Modifier
                                .background(scoreBg)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                posture.grade,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 24.sp,
                                color = scoreFg,
                            )
                            Text(
                                "${posture.totalScore}/100",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = scoreFg,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("WOOF AUDIT GRADE", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${posture.analyzedCount} ${if (includeSystem) "total" else "user"} apps · ${posture.deepScannedCount} deep-checked",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "Updated $genTime · ${posture.criticalCount} critical",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (posture.criticalCount > 0) ext.criticalText else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // 4 Pillar bars (0dp sharp flat tracks)
                    Column(
                        Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        posture.pillars.forEach { pillar ->
                            PillarBarRow(pillar)
                        }
                    }

                    // Live scan progress bar (visible only while scanning)
                    if (scanning) {
                        val sp = scanProgress
                        val (label, frac) = when (sp) {
                            is ScanRepository.ScanProgress.Running -> {
                                val f = if (sp.total > 0) (sp.done.toFloat() / sp.total).coerceIn(0f, 1f) else 0f
                                "SCANNING ${sp.done}/${sp.total} APPS…" to f
                            }
                            else -> "SCANNING INSTALLED APPS…" to 0.15f
                        }
                        Column(
                            Modifier
                                .padding(top = 10.dp)
                                .fillMaxWidth()
                                .background(ext.blockSoft)
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    label,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .background(ext.blockMid),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(frac.coerceAtLeast(0.05f))
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
                    }

                    // Controls: [ SYS: OFF ]  ...  [ SCAN ]
                    Row(
                        Modifier.padding(top = 12.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TermTonalButton(
                            text = if (includeSystem) "[ SYS: ON ]" else "[ SYS: OFF ]",
                            selected = includeSystem,
                            onClick = vm::toggleIncludeSystem,
                        )
                        TermButton(
                            text = if (scanning) "[ SCANNING… ]" else "[ SCAN ]",
                            enabled = !scanning,
                            onClick = vm::scan,
                        )
                    }
                }
            }

            // 1b. Weekly Posture Trend (0dp sharp flat monospace bars from Room posture_history)
            item(key = "trend") {
                PostureTrendCard(
                    history = history,
                    includeSystem = includeSystem,
                )
            }

            if (usageOff) {
                item(key = "usage-banner") {
                    TermCard(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        containerColor = ext.blockMid,
                        onClick = openUsageSettings,
                    ) {
                        Text(
                            "> UNLOCK STORAGE & USAGE INSIGHTS",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Tap to grant Usage Access, then tap [ SCAN ] to measure heavy & stale apps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }

            item(key = "recent-changes") {
                TermCard(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    onClick = onOpenChanges,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Recent app changes (7d)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Tap to open terminal change log",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TermTag(
                            text = "$recentChanges",
                            containerColor = if (recentChanges == 0) ext.blockSoft else ext.emberBlock,
                            contentColor = if (recentChanges == 0) MaterialTheme.colorScheme.onSurfaceVariant else ext.emberText,
                        )
                    }
                }
            }

            // 2. 4 Severity-Grouped Finding Blocks with Built-In Risk Explainers
            AuditTier.entries.forEach { tier ->
                val tierSections = r.sectionsForTier(tier)
                val tierHits = tierSections.sumOf { it.entries.size }
                item(key = "tier-hdr-${tier.name}") {
                    val (tBg, tFg) = tierColors(tier)
                    Row(
                        Modifier
                            .padding(top = 6.dp)
                            .fillMaxWidth()
                            .background(tBg)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "> ${tier.label} FINDINGS",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 11.sp,
                            color = tFg,
                        )
                        Text(
                            "$tierHits flagged",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = tFg,
                        )
                    }
                }
                items(tierSections, key = { it.section.name }) { section ->
                    AnalysisSectionBlock(
                        section = section,
                        onOpenApp = onOpenApp,
                        onExclude = vm::toggleExclusion,
                        onGrantUsage = openUsageSettings,
                        onExplain = { explainSection = section.section },
                    )
                }
            }

            item(key = "note") {
                Text(
                    "Fast scan covers all apps; open any individual app to deep-scan its APK, cert, exports, and trackers. Tap [ ? ] for risk explainers.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PillarBarRow(pillar: AuditPillarScore) {
    val ext = LocalWoofSemanticColors.current
    val frac = (pillar.earned.toFloat() / pillar.max.coerceAtLeast(1)).coerceIn(0f, 1f)
    val barColor = when {
        frac >= 0.8f -> ext.verifiedText
        frac >= 0.55f -> ext.emberAccent
        else -> ext.criticalText
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pillar.name,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "${pillar.earned}/${pillar.max} · ${pillar.summary}",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(ext.blockSoft),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .background(barColor),
            )
        }
    }
}

@Composable
private fun AnalysisSectionBlock(
    section: SmartSectionResult,
    onOpenApp: (String) -> Unit,
    onExclude: (String) -> Unit,
    onGrantUsage: () -> Unit,
    onExplain: () -> Unit,
) {
    val ext = LocalWoofSemanticColors.current
    var expanded by remember(section.section) { mutableStateOf(false) }
    val (tierBg, tierFg) = tierColors(section.section.tier)

    TermCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    if (section.usageGated) onGrantUsage() else expanded = !expanded
                }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(section.section.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    section.section.shortHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TermTag(
                text = "[ ? ]",
                containerColor = ext.blockSoft,
                contentColor = MaterialTheme.colorScheme.primary,
                onClick = onExplain,
            )
            when {
                section.usageGated -> {
                    TermTag(
                        text = "[ LOCKED ]",
                        containerColor = ext.blockSoft,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onGrantUsage,
                    )
                }
                section.pendingDeepAudit && section.entries.isEmpty() -> {
                    TermTag(
                        text = "per-app",
                        containerColor = ext.blockSoft,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    TermTag(
                        text = "${section.entries.size} ${if (expanded) "v" else ">"}",
                        containerColor = if (section.entries.isEmpty()) ext.blockSoft else tierBg,
                        contentColor = if (section.entries.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else tierFg,
                    )
                }
            }
        }
        AnimatedVisibility(visible = expanded && !section.usageGated) {
            Column(
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    section.section.explainer,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.blockSoft)
                        .padding(8.dp),
                )
                if (section.entries.isEmpty()) {
                    Text(
                        if (section.pendingDeepAudit) "Open any app in the Apps tab to deep-scan its APK, exports, and trackers."
                        else "(none flagged)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                } else {
                    section.entries.forEach { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(ext.blockSoft)
                                .clickable { onOpenApp(entry.packageName) }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AppIcon(entry.packageName, entry.label, size = 28.dp)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    entry.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TermTag(
                                text = "[ HIDE ]",
                                containerColor = ext.blockMid,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = { onExclude(entry.packageName) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostureTrendCard(
    history: List<PostureHistoryEntity>,
    includeSystem: Boolean,
) {
    val ext = LocalWoofSemanticColors.current
    val scopeLabel = if (includeSystem) "ALL" else "USER"
    TermCard(Modifier.fillMaxWidth().padding(12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "> POSTURE TREND [$scopeLabel]",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            val (badgeText, badgeBg, badgeFg) = when {
                history.size < 2 -> Triple(
                    if (history.isEmpty()) "[ NO DATA ]" else "[ BASELINE ]",
                    ext.blockSoft,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    val delta = history.last().totalScore - history.first().totalScore
                    when {
                        delta > 0 -> Triple("[ +$delta ]", ext.verifiedBlock, ext.verifiedText)
                        delta < 0 -> Triple("[ $delta ]", ext.criticalBlock, ext.criticalText)
                        else -> Triple("[ 0 ]", ext.blockSoft, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            TermTag(text = badgeText, containerColor = badgeBg, contentColor = badgeFg)
        }

        if (history.isEmpty()) {
            Text(
                "Run [ SCAN ] to log your first local posture snapshot.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else {
            val slots = 8
            Row(
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (slot in 0 until slots) {
                    val entry = history.getOrNull(slot)
                    val isLatest = entry != null && slot == history.lastIndex
                    if (entry != null) {
                        val frac = (entry.totalScore / 100f).coerceIn(0.08f, 1f)
                        val barColor = when {
                            isLatest -> MaterialTheme.colorScheme.primary
                            entry.totalScore >= 80 -> ext.verifiedText.copy(alpha = 0.72f)
                            entry.totalScore >= 60 -> ext.emberText.copy(alpha = 0.72f)
                            else -> ext.criticalText.copy(alpha = 0.72f)
                        }
                        val day = Instant.ofEpochMilli(entry.recordedAtMs)
                            .atZone(ZoneId.systemDefault())
                            .format(DAY_FMT)
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                entry.totalScore.toString(),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isLatest) FontWeight.ExtraBold else FontWeight.Medium,
                                fontSize = 10.sp,
                                color = if (isLatest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .background(ext.blockSoft),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(frac)
                                        .background(barColor),
                                )
                            }
                            Text(
                                day,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                " ",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                maxLines = 1,
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .background(ext.blockSoft.copy(alpha = 0.45f)),
                            )
                            Text(
                                "--",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            if (history.size == 1) {
                Text(
                    "First snapshot saved — future scans fill the next daily slots (up to 8).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun tierColors(tier: AuditTier): Pair<Color, Color> {
    val ext = LocalWoofSemanticColors.current
    return when (tier) {
        AuditTier.CRITICAL -> ext.criticalBlock to ext.criticalText
        AuditTier.HIGH -> ext.emberBlock to ext.emberText
        AuditTier.MEDIUM -> ext.warnBlock to ext.warnText
        AuditTier.INFO -> ext.blockSoft to MaterialTheme.colorScheme.onSurfaceVariant
    }
}
