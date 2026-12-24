package de.mptfire.woofwoof.ui.list

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import de.mptfire.woofwoof.core.db.AppSnapshotEntity
import de.mptfire.woofwoof.core.export.GroupPresetCodec
import de.mptfire.woofwoof.core.repo.ScanRepository
import de.mptfire.woofwoof.core.sysinfo.SystemPackageGuide
import de.mptfire.woofwoof.core.sysinfo.SystemPackageTier
import de.mptfire.woofwoof.ui.components.AppIcon
import de.mptfire.woofwoof.ui.components.ManageGroupsDialog
import de.mptfire.woofwoof.ui.components.MoveToGroupDialog
import de.mptfire.woofwoof.ui.components.TermTag
import de.mptfire.woofwoof.ui.components.TermTextField
import de.mptfire.woofwoof.ui.components.TermTonalButton
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors
import de.mptfire.woofwoof.ui.theme.WoofPrefsStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppListScreen(
    onOpenApp: (String) -> Unit,
    onExtractApk: (String) -> Unit = {},
    onSaveIcon: (String) -> Unit = {},
    onUninstall: (String) -> Unit = {},
    onNotify: (String) -> Unit = {},
    vm: AppListViewModel,
) {
    val context = LocalContext.current
    val ext = LocalWoofSemanticColors.current
    val apps by vm.apps.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val membership by vm.membership.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val scanProgress by vm.scanProgress.collectAsStateWithLifecycle()
    val scanError by vm.scanError.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val showSystem by vm.showSystem.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val groupFilter by vm.groupFilter.collectAsStateWithLifecycle()
    val scopeTotal by vm.scopeTotal.collectAsStateWithLifecycle()
    val prefs by WoofPrefsStore.state.collectAsStateWithLifecycle()

    var sortMenuOpen by remember { mutableStateOf(false) }
    var manageGroupsOpen by remember { mutableStateOf(false) }
    var moveTarget by remember { mutableStateOf<AppSnapshotEntity?>(null) }
    var batchMoveOpen by remember { mutableStateOf(false) }
    var selectedPkgs by remember { mutableStateOf<Set<String>>(emptySet()) }
    val multiSelectMode = selectedPkgs.isNotEmpty()
    val listState = rememberLazyListState()
    val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    val sysGuideMap by produceState(initialValue = emptyMap()) {
        value = withContext(Dispatchers.IO) { SystemPackageGuide.ensureLoaded(context) }
    }

    // Auto-scroll to index 0 when sort, filter, system toggle, or query changes!
    LaunchedEffect(sort, groupFilter, showSystem, query) {
        listState.scrollToItem(0)
    }

    val memberCounts = remember(membership) {
        membership.values.groupingBy { it }.eachCount()
    }
    val groupNamesById = remember(groups) { groups.associate { it.id to it.name } }

    // Group presets SAF export/import (NIP-82 App Stack kind:30267 compatible JSON)
    val exportPresetsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val byName = groups.associate { g ->
                g.name to membership.filterValues { it == g.id }.keys.toList()
            }
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(GroupPresetCodec.encode(byName).toByteArray(Charsets.UTF_8))
                }
            }.onSuccess { onNotify("Exported ${groups.size} app stack(s)") }
                .onFailure { onNotify("Export failed: ${it.message}") }
        }
    }
    val importPresetsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("empty file")
                GroupPresetCodec.decode(raw).getOrThrow()
            }.onSuccess { doc ->
                vm.importGroupStacks(doc.stacks.map { it.name to it.packages }) { count ->
                    onNotify("Imported $count app stack(s)")
                }
            }.onFailure { onNotify("Import failed: ${it.message}") }
        }
    }

    moveTarget?.let { target ->
        MoveToGroupDialog(
            appLabel = target.label,
            groups = groups,
            currentGroupId = membership[target.packageName],
            onSelectGroup = { gid -> vm.assignGroup(target.packageName, gid) },
            onCreateAndAssign = { name -> vm.createGroupAndAssign(name, target.packageName) },
            onDismiss = { moveTarget = null },
        )
    }
    if (batchMoveOpen) {
        MoveToGroupDialog(
            appLabel = "${selectedPkgs.size} selected apps",
            groups = groups,
            currentGroupId = null,
            onSelectGroup = { gid ->
                val count = selectedPkgs.size
                vm.batchAssignGroup(selectedPkgs, gid)
                onNotify("Moved $count app(s)")
                selectedPkgs = emptySet()
            },
            onCreateAndAssign = { name ->
                val count = selectedPkgs.size
                vm.batchAssignToNewGroup(name, selectedPkgs)
                onNotify("Moved $count app(s) -> $name")
                selectedPkgs = emptySet()
            },
            onDismiss = { batchMoveOpen = false },
        )
    }
    if (manageGroupsOpen) {
        ManageGroupsDialog(
            groups = groups,
            memberCounts = memberCounts,
            onCreate = vm::createGroup,
            onRename = vm::renameGroup,
            onDelete = vm::deleteGroup,
            onExportPresets = { exportPresetsLauncher.launch("woof-app-stacks.json") },
            onImportPresets = { importPresetsLauncher.launch(arrayOf("application/json", "*/*")) },
            onAutoGroupByCategory = {
                vm.autoGroupUngrouped { moved ->
                    onNotify(if (moved > 0) "Auto-grouped $moved ungrouped app(s)" else "All recognized apps already grouped")
                }
            },
            onDismiss = { manageGroupsOpen = false },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(ext.canvas),
    ) {
        // Compact brand banner: Dogtoshi sprite + WOOF WOOF █ / THE APP CHECKER
        Column(
            Modifier
                .fillMaxWidth()
                .background(ext.blockCard),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Image(
                    painter = painterResource(de.mptfire.woofwoof.core.R.drawable.woof_sprite),
                    contentDescription = "Woof Woof App Checker",
                    modifier = Modifier.size(40.dp),
                )
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "WOOF ",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "WOOF",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = ext.emberAccent,
                        )
                        Text(
                            " █",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        "THE APP CHECKER",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                val statusLabel = when (val sp = scanProgress) {
                    is ScanRepository.ScanProgress.Running -> "${sp.done}/${sp.total}"
                    else -> if (loading) "SCAN…" else "${apps.size}/$scopeTotal"
                }
                TermTag(
                    text = statusLabel,
                    containerColor = if (loading) ext.emberBlock else ext.blockSoft,
                    contentColor = if (loading) ext.emberText else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth().height(2.dp)) {
                Box(Modifier.weight(1f).height(2.dp).background(ext.emberAccent))
                Box(Modifier.weight(1f).height(2.dp).background(MaterialTheme.colorScheme.primary))
            }
        }

        // Batch multi-select bar (appears on long-press)
        if (multiSelectMode) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(ext.blockMid)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "${selectedPkgs.size} SELECTED",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TermTonalButton(
                    text = "[ MOVE ]",
                    selected = true,
                    onClick = { batchMoveOpen = true },
                )
                TermTonalButton(
                    text = "[ CLEAR ]",
                    onClick = { selectedPkgs = emptySet() },
                    containerColor = ext.blockCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Search + system toggle + sort row
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TermTextField(
                    value = query,
                    onValueChange = vm::setQuery,
                    placeholder = "grep app or package…",
                    modifier = Modifier.weight(1f),
                )
                TermTonalButton(
                    text = if (showSystem) "[ SYS:ON ]" else "[ SYS:OFF ]",
                    selected = showSystem,
                    onClick = vm::toggleSystem,
                )
                Box {
                    TermTonalButton(
                        text = "[ ${sort.label} ]",
                        onClick = { sortMenuOpen = true },
                        containerColor = ext.blockSoft,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                    DropdownMenu(
                        expanded = sortMenuOpen,
                        onDismissRequest = { sortMenuOpen = false },
                        containerColor = ext.blockCard,
                    ) {
                        SortMode.entries.forEach { m ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (m == sort) "> ${m.label}" else "  ${m.label}",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (m == sort) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = { vm.setSort(m); sortMenuOpen = false },
                            )
                        }
                    }
                }
            }

            // Single unified group filter strip: ALL | UNGROUPED | <groups> | [ + ]
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TermTonalButton(
                    text = "ALL",
                    selected = groupFilter == GroupFilter.ALL,
                    onClick = { vm.setGroupFilter(GroupFilter.ALL) },
                )
                TermTonalButton(
                    text = "UNGROUPED",
                    selected = groupFilter == GroupFilter.UNGROUPED,
                    onClick = { vm.setGroupFilter(GroupFilter.UNGROUPED) },
                )
                groups.forEach { g ->
                    val count = memberCounts[g.id] ?: 0
                    TermTonalButton(
                        text = if (count > 0) "${g.name.uppercase()} $count" else g.name.uppercase(),
                        selected = groupFilter == g.id,
                        onClick = { vm.setGroupFilter(g.id) },
                    )
                }
                TermTonalButton(
                    text = "[ + ]",
                    onClick = { manageGroupsOpen = true },
                    containerColor = ext.emberBlock,
                    contentColor = ext.emberText,
                )
            }

            if (scanError != null && apps.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("ERR: $scanError", color = ext.criticalText)
                }
            } else if (loading && apps.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (apps.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(ext.blockCard)
                        .padding(16.dp),
                ) {
                    Text(
                        "(no matching apps in this view)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        val gName = membership[app.packageName]?.let { groupNamesById[it] }
                        val isSelected = app.packageName in selectedPkgs
                        val sysTier = if (app.isSystemApp) sysGuideMap[app.packageName]?.tier() else null
                        val dateHint = when (sort) {
                            SortMode.NEWEST -> "inst ${dateFmt.format(Date(app.firstInstallTimeMs))}"
                            SortMode.UPDATED -> "upd ${dateFmt.format(Date(app.lastUpdateTimeMs))}"
                            else -> null
                        }
                        AppRow(
                            app = app,
                            groupName = gName,
                            sysTier = sysTier,
                            dateHint = dateHint,
                            showPackageName = prefs.showPackageNameInList,
                            selected = isSelected,
                            onClick = {
                                if (multiSelectMode) {
                                    selectedPkgs = if (isSelected) selectedPkgs - app.packageName
                                    else selectedPkgs + app.packageName
                                } else {
                                    onOpenApp(app.packageName)
                                }
                            },
                            onLongClick = {
                                selectedPkgs = if (isSelected) selectedPkgs - app.packageName
                                else selectedPkgs + app.packageName
                            },
                            onMoveGroup = { moveTarget = app },
                            onCopyPackage = {
                                copyPkg(context, app.packageName)
                                onNotify("Copied ${app.packageName}")
                            },
                            onExtractApk = {
                                onExtractApk(app.packageName)
                                onNotify("Extracting ${app.label} APK…")
                            },
                            onSaveIcon = {
                                onSaveIcon(app.packageName)
                                onNotify("Saving ${app.label} icon…")
                            },
                            onOpenAppInfo = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:${app.packageName}"),
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                            onUninstall = { onUninstall(app.packageName) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    app: AppSnapshotEntity,
    groupName: String?,
    sysTier: SystemPackageTier?,
    dateHint: String?,
    showPackageName: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoveGroup: () -> Unit,
    onCopyPackage: () -> Unit,
    onExtractApk: () -> Unit,
    onSaveIcon: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onUninstall: () -> Unit,
) {
    val ext = LocalWoofSemanticColors.current
    val trackerScanned = app.baseApkSha256 != null || app.trackerCount > 0
    val trackerLevel = AppListViewModel.trackerLevel(app.trackerCount)
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) ext.blockMid else ext.blockCard)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 10.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (selected) {
            TermTag(
                text = "X",
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        }
        AppIcon(packageName = app.packageName, label = app.label, size = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                app.label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showPackageName) {
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ver = app.versionName?.takeIf { it.isNotBlank() }?.let { "v$it" } ?: "c${app.versionCode}"
                Text(
                    dateHint ?: "$ver · ${if (app.isSystemApp) "sys" else "usr"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (dateHint != null) ext.emberText else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (groupName != null) {
                    TermTag(
                        text = groupName.uppercase(),
                        containerColor = ext.blockSoft,
                        contentColor = MaterialTheme.colorScheme.primary,
                    )
                }
                if (sysTier != null) {
                    val (uBg, uFg) = when (sysTier) {
                        SystemPackageTier.SAFE -> ext.verifiedBlock to ext.verifiedText
                        SystemPackageTier.ADVANCED -> ext.warnBlock to ext.warnText
                        SystemPackageTier.EXPERT -> ext.emberBlock to ext.emberText
                        SystemPackageTier.UNSAFE -> ext.criticalBlock to ext.criticalText
                    }
                    TermTag(text = sysTier.label, containerColor = uBg, contentColor = uFg)
                }
            }
        }

        val (tBg, tFg, tLabel) = when {
            !trackerScanned -> Triple(ext.blockSoft, MaterialTheme.colorScheme.onSurfaceVariant, "?")
            trackerLevel == TrackerLevel.CLEAN -> Triple(ext.verifiedBlock, ext.verifiedText, "0t")
            trackerLevel == TrackerLevel.SOME -> Triple(ext.warnBlock, ext.warnText, "${app.trackerCount}t")
            else -> Triple(ext.criticalBlock, ext.criticalText, "${app.trackerCount}t")
        }
        TermTag(text = tLabel, containerColor = tBg, contentColor = tFg)

        Box {
            Box(
                Modifier
                    .clickable { menuOpen = true }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(
                    "⋮",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = ext.blockCard,
            ) {
                DropdownMenuItem(
                    text = { Text("Move to group…", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                    onClick = { menuOpen = false; onMoveGroup() },
                )
                DropdownMenuItem(
                    text = { Text("Inspect detail", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                    onClick = { menuOpen = false; onClick() },
                )
                DropdownMenuItem(
                    text = { Text("Copy package", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                    onClick = { menuOpen = false; onCopyPackage() },
                )
                DropdownMenuItem(
                    text = { Text("Extract APK", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                    onClick = { menuOpen = false; onExtractApk() },
                )
                DropdownMenuItem(
                    text = { Text("Save icon", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                    onClick = { menuOpen = false; onSaveIcon() },
                )
                DropdownMenuItem(
                    text = { Text("Android App Info", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                    onClick = { menuOpen = false; onOpenAppInfo() },
                )
                if (!app.isSystemApp) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Uninstall",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = ext.criticalText,
                            )
                        },
                        onClick = { menuOpen = false; onUninstall() },
                    )
                }
            }
        }
    }
}

private fun copyPkg(context: Context, pkg: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Package", pkg))
}
