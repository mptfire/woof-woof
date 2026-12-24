package de.mptfire.woofwoof.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import de.mptfire.woofwoof.core.ui.scaffold.WoofMainScaffold
import de.mptfire.woofwoof.core.ui.scaffold.WoofTab
import de.mptfire.woofwoof.core.ui.scaffold.WoofTabItem
import de.mptfire.woofwoof.ui.analysis.SmartAnalysisScreen
import de.mptfire.woofwoof.ui.changes.ChangeLogScreen
import de.mptfire.woofwoof.ui.detail.AppDetailScreen
import de.mptfire.woofwoof.ui.detail.ComponentsViewerScreen
import de.mptfire.woofwoof.ui.detail.PermissionsScreen
import de.mptfire.woofwoof.ui.export.ExportScreen
import de.mptfire.woofwoof.ui.export.ExportViewModel
import de.mptfire.woofwoof.ui.list.AppListScreen
import de.mptfire.woofwoof.ui.list.AppListViewModel
import de.mptfire.woofwoof.ui.settings.SettingsScreen
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun AppNavHost(
    showVerifier: Boolean,
    tabIcons: Map<WoofTab, Int>,
    isDarkTheme: Boolean = false,
) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val tabs = remember(tabIcons) { WoofTab.entries.map { WoofTabItem(it, tabIcons.getValue(it)) } }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { WoofTab.entries.size })
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val onMain = currentRoute == "main" || currentRoute == null

    val exportVm: ExportViewModel = koinViewModel()
    val listVm: AppListViewModel = koinViewModel()
    val exportMessage by exportVm.exportState.collectAsStateWithLifecycle()

    LaunchedEffect(exportMessage) {
        exportMessage?.let { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
            exportVm.clearState()
        }
    }

    WoofMainScaffold(
        tabs = tabs,
        selectedTab = WoofTab.entries[pagerState.currentPage],
        onSelectTab = { tab ->
            scope.launch { pagerState.animateScrollToPage(tab.ordinal) }
        },
        isDarkTheme = isDarkTheme,
        showBottomBar = onMain,
        snackbarHostState = snackbarHostState,
    ) {
        NavHost(navController = nav, startDestination = "main") {
            composable("main") {
                val ctx = LocalContext.current
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (WoofTab.entries[page]) {
                        WoofTab.APPS -> AppListScreen(
                            onOpenApp = { pkg -> nav.navigate("detail/$pkg") },
                            onExtractApk = { pkg -> exportVm.extractApk(pkg) },
                            onSaveIcon = { pkg -> exportVm.saveIcon(pkg) },
                            onUninstall = { pkg ->
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                            onNotify = { msg ->
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(msg)
                                }
                            },
                            vm = listVm,
                        )
                        WoofTab.ANALYSIS -> SmartAnalysisScreen(
                            onOpenApp = { pkg -> nav.navigate("detail/$pkg") },
                            onOpenChanges = {
                                scope.launch { pagerState.animateScrollToPage(WoofTab.CHANGES.ordinal) }
                            },
                            onNotify = { msg ->
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(msg)
                                }
                            },
                            vm = koinViewModel(),
                        )
                        WoofTab.CHANGES -> ChangeLogScreen(
                            onOpenApp = { pkg -> nav.navigate("detail/$pkg") },
                            vm = koinViewModel(),
                        )
                        WoofTab.EXPORT -> ExportScreen(
                            vm = exportVm,
                            onOpenApp = { pkg -> nav.navigate("detail/$pkg") },
                        )
                        WoofTab.SETTINGS -> SettingsScreen(
                            showVerifier = showVerifier,
                            onNotify = { msg ->
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(msg)
                                }
                            },
                            vm = koinViewModel(),
                        )
                    }
                }
            }
            composable("detail/{pkg}") { entry ->
                val pkg = entry.arguments?.getString("pkg") ?: return@composable
                val ctx = LocalContext.current
                val groups by listVm.groups.collectAsStateWithLifecycle()
                val membership by listVm.membership.collectAsStateWithLifecycle()
                AppDetailScreen(
                    packageName = pkg,
                    groups = groups,
                    currentGroupId = membership[pkg],
                    onSelectGroup = { gid -> listVm.assignGroup(pkg, gid) },
                    onCreateGroupAndAssign = { name -> listVm.createGroupAndAssign(name, pkg) },
                    onNotify = { msg ->
                        scope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(msg)
                        }
                    },
                    onBack = { nav.popBackStack() },
                    onOpenComponents = { nav.navigate("detail/$pkg/components") },
                    onOpenPermissions = { nav.navigate("detail/$pkg/permissions") },
                    onExtractApk = { exportVm.extractApk(pkg) },
                    onSaveIcon = { exportVm.saveIcon(pkg) },
                    onUninstall = {
                        runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    vm = koinViewModel(key = "detail-$pkg", parameters = { parametersOf(pkg) }),
                )
            }
            composable("detail/{pkg}/components") { entry ->
                val pkg = entry.arguments?.getString("pkg") ?: return@composable
                ComponentsViewerScreen(
                    packageName = pkg,
                    onBack = { nav.popBackStack() },
                    vm = koinViewModel(key = "comp-$pkg", parameters = { parametersOf(pkg) }),
                )
            }
            composable("detail/{pkg}/permissions") { entry ->
                val pkg = entry.arguments?.getString("pkg") ?: return@composable
                PermissionsScreen(
                    packageName = pkg,
                    onBack = { nav.popBackStack() },
                    vm = koinViewModel(key = "perm-$pkg", parameters = { parametersOf(pkg) }),
                )
            }
        }
    }
}
