package de.mptfire.woofwoof.core.ui.scaffold

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class WoofTab(val route: String, val label: String) {
    APPS("apps", "Apps"),
    ANALYSIS("analysis", "Analysis"),
    CHANGES("changes", "Changes"),
    EXPORT("export", "Export"),
    SETTINGS("settings", "Settings"),
}

data class WoofTabItem(
    val tab: WoofTab,
    @DrawableRes val iconRes: Int,
    val badgeCount: Int = 0,
)

/**
 * Shared padding for scrollable tab bodies inside WoofMainScaffold.
 * Top padding is intentionally compact (12.dp) because status bar insets are
 * already applied ONCE by WoofMainScaffold.
 */
val WoofTabScrollPadding = PaddingValues(
    start = 16.dp,
    top = 12.dp,
    end = 16.dp,
    bottom = 24.dp,
)

/**
 * Drop-in root Scaffold (Android 16 / API 36 edge-to-edge safe).
 * Fixes: 3-button nav collision (navigationBarsPadding), WCAG AA+/AAA
 * tab contrast, double top padding (insets applied ONCE + consume).
 */
@Composable
fun WoofMainScaffold(
    tabs: List<WoofTabItem>,
    selectedTab: WoofTab,
    onSelectTab: (WoofTab) -> Unit,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    showBottomBar: Boolean = true,
    snackbarHostState: SnackbarHostState? = null,
    brandHeader: (@Composable () -> Unit)? = null,
    scanStatus: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    WoofSystemBarsEffect(isDarkTheme = isDarkTheme)
    val hostState = snackbarHostState ?: remember { SnackbarHostState() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            SnackbarHost(hostState = hostState) { data ->
                WoofTerminalSnackbar(data = data, isDarkTheme = isDarkTheme)
            }
        },
        bottomBar = {
            if (showBottomBar) {
                WoofTerminalBottomBar(
                    tabs = tabs,
                    selectedTab = selectedTab,
                    onSelectTab = onSelectTab,
                    isDarkTheme = isDarkTheme,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            brandHeader?.invoke()
            scanStatus?.invoke()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            ) {
                content()
            }
        }
    }
}

/**
 * Strictly 0dp sharp-square, zero-border bottom navigation bar.
 */
@Composable
fun WoofTerminalBottomBar(
    tabs: List<WoofTabItem>,
    selectedTab: WoofTab,
    onSelectTab: (WoofTab) -> Unit,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val barBg = if (isDarkTheme) Color(0xFF161622) else Color(0xFFFFFFFF)
    val activeTileBg = if (isDarkTheme) Color(0xFF231938) else Color(0xFFEDE5FF)
    val activeIndicator = if (isDarkTheme) Color(0xFFA855F7) else Color(0xFF7C3AED)
    val activeContent = if (isDarkTheme) Color(0xFFEDE5FF) else Color(0xFF5B21B6)
    val inactiveContent = if (isDarkTheme) Color(0xFF94A3B8) else Color(0xFF4C4369)
    val badgeBg = if (isDarkTheme) Color(0xFFFF6A3D) else Color(0xFFE8590C)
    val badgeFg = Color(0xFFFFFFFF)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = barBg,
        shape = RectangleShape,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(64.dp)
        ) {
            tabs.forEach { item ->
                val selected = item.tab == selectedTab
                val contentColor = if (selected) activeContent else inactiveContent

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (selected) activeTileBg else Color.Transparent)
                        .clickable { onSelectTab(item.tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(if (selected) activeIndicator else Color.Transparent)
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            painter = painterResource(id = item.iconRes),
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(22.dp),
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = item.tab.label,
                            color = contentColor,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WoofTerminalSnackbar(
    data: SnackbarData,
    isDarkTheme: Boolean,
) {
    val bg = if (isDarkTheme) Color(0xFF231938) else Color(0xFF18122B)
    val fg = Color(0xFFF8FAFC)
    val actionFg = if (isDarkTheme) Color(0xFFFF6A3D) else Color(0xFFC4B5FD)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = data.visuals.message,
            color = fg,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        data.visuals.actionLabel?.let { label ->
            Spacer(Modifier.size(12.dp))
            Text(
                text = "[ $label ]",
                color = actionFg,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                modifier = Modifier.clickable { data.performAction() },
            )
        }
    }
}

@Composable
private fun WoofSystemBarsEffect(isDarkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return

    // BISECT-1: body stubbed
    val _unused = view.isInEditMode
}

private fun Context.findComponentActivity(): ComponentActivity? {
    var ctx: Context = this
    var hops = 0
    while (hops < 8) {
        when (ctx) {
            is ComponentActivity -> return ctx
            is ContextWrapper -> ctx = ctx.baseContext
            else -> return null
        }
        hops++
    }
    return null
}
