package de.mptfire.woofwoof.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WoofThemeMode(val label: String) {
    LIGHT("Light Purple"),
    DARK("OLED Dark"),
    SYSTEM("System"),
}

data class WoofPrefsState(
    val themeMode: WoofThemeMode = WoofThemeMode.LIGHT,
    val autoCopyOnTap: Boolean = true,
    val showPackageNameInList: Boolean = true,
    val flagSecure: Boolean = false,
    val dismissedReminderBanner: Boolean = false,
    val appLockEnabled: Boolean = false,
    val autoGroupVersion: Int = 0,
)

object WoofPrefsStore {
    private const val PREFS = "woof_prefs"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_AUTO_COPY = "auto_copy_on_tap"
    private const val KEY_SHOW_PKG = "show_package_name"
    private const val KEY_FLAG_SECURE = "flag_secure"
    private const val KEY_DISMISSED_REMINDER = "dismissed_reminder_banner"
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEY_AUTO_GROUP_VER = "auto_group_version"

    private val _state = MutableStateFlow(WoofPrefsState())
    val state: StateFlow<WoofPrefsState> = _state.asStateFlow()

    fun init(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rawTheme = sp.getString(KEY_THEME, WoofThemeMode.LIGHT.name)
        val mode = WoofThemeMode.entries.firstOrNull { it.name == rawTheme } ?: WoofThemeMode.LIGHT
        _state.value = WoofPrefsState(
            themeMode = mode,
            autoCopyOnTap = sp.getBoolean(KEY_AUTO_COPY, true),
            showPackageNameInList = sp.getBoolean(KEY_SHOW_PKG, true),
            flagSecure = sp.getBoolean(KEY_FLAG_SECURE, false),
            dismissedReminderBanner = sp.getBoolean(KEY_DISMISSED_REMINDER, false),
            appLockEnabled = sp.getBoolean(KEY_APP_LOCK, false),
            autoGroupVersion = sp.getInt(KEY_AUTO_GROUP_VER, 0),
        )
    }

    fun setTheme(context: Context, mode: WoofThemeMode) {
        _state.value = _state.value.copy(themeMode = mode)
        prefs(context).edit().putString(KEY_THEME, mode.name).apply()
    }

    fun setAutoCopy(context: Context, enabled: Boolean) {
        _state.value = _state.value.copy(autoCopyOnTap = enabled)
        prefs(context).edit().putBoolean(KEY_AUTO_COPY, enabled).apply()
    }

    fun setShowPackageName(context: Context, enabled: Boolean) {
        _state.value = _state.value.copy(showPackageNameInList = enabled)
        prefs(context).edit().putBoolean(KEY_SHOW_PKG, enabled).apply()
    }

    fun setFlagSecure(context: Context, enabled: Boolean) {
        _state.value = _state.value.copy(flagSecure = enabled)
        prefs(context).edit().putBoolean(KEY_FLAG_SECURE, enabled).apply()
    }

    fun setDismissedReminderBanner(context: Context, dismissed: Boolean) {
        _state.value = _state.value.copy(dismissedReminderBanner = dismissed)
        prefs(context).edit().putBoolean(KEY_DISMISSED_REMINDER, dismissed).apply()
    }

    fun setAppLock(context: Context, enabled: Boolean) {
        _state.value = _state.value.copy(appLockEnabled = enabled)
        prefs(context).edit().putBoolean(KEY_APP_LOCK, enabled).apply()
    }

    fun setAutoGroupVersion(context: Context, version: Int) {
        _state.value = _state.value.copy(autoGroupVersion = version)
        prefs(context).edit().putInt(KEY_AUTO_GROUP_VER, version).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

private val SquareShape = RoundedCornerShape(0.dp)

/** Strict 0dp sharp rectangular shapes — zero pills, zero rounded corners EVER. */
val WoofZeroRadiusShapes = Shapes(
    extraSmall = SquareShape,
    small = SquareShape,
    medium = SquareShape,
    large = SquareShape,
    extraLarge = SquareShape,
)

/** Global terminal monospace typography. */
val WoofTerminalTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, lineHeight = 23.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 15.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 15.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 14.sp),
)

@Immutable
data class WoofTerminalColors(
    val canvas: Color,
    val blockCard: Color,
    val blockSoft: Color,
    val blockMid: Color,
    val emberAccent: Color,
    val emberText: Color,
    val emberBlock: Color,
    val bitcoinGold: Color,
    val verifiedText: Color,
    val verifiedBlock: Color,
    val warnText: Color,
    val warnBlock: Color,
    val criticalText: Color,
    val criticalBlock: Color,
    val severityInfo: Color,
    val severityMedium: Color,
    val severityHigh: Color,
    val severityCritical: Color,
)

val WoofLightPurpleTerminalScheme = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4D9FF),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFFE8590C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFEDD5),
    onSecondaryContainer = Color(0xFFC2410C),
    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF18122B),
    background = Color(0xFFF7F4FF),
    onBackground = Color(0xFF18122B),
    surface = Color(0xFFF7F4FF),
    onSurface = Color(0xFF18122B),
    surfaceVariant = Color(0xFFEFE9FF),
    onSurfaceVariant = Color(0xFF4C4369),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F4FF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEFE9FF),
    surfaceContainerHighest = Color(0xFFE4D9FF),
    outline = Color.Transparent,
    outlineVariant = Color.Transparent,
    error = Color(0xFFB91C1C),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFFB91C1C),
)

val WoofOledDarkTerminalScheme = darkColorScheme(
    primary = Color(0xFFA855F7),
    onPrimary = Color(0xFF0D0D12),
    primaryContainer = Color(0xFF27273D),
    onPrimaryContainer = Color(0xFFEDE5FF),
    secondary = Color(0xFFFF6A3D),
    onSecondary = Color(0xFF0D0D12),
    secondaryContainer = Color(0xFF33180C),
    onSecondaryContainer = Color(0xFFFFB296),
    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF0D0D12),
    background = Color(0xFF0D0D12),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0D0D12),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1D1D2D),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF09090D),
    surfaceContainerLow = Color(0xFF0D0D12),
    surfaceContainer = Color(0xFF161622),
    surfaceContainerHigh = Color(0xFF1D1D2D),
    surfaceContainerHighest = Color(0xFF27273D),
    outline = Color.Transparent,
    outlineVariant = Color.Transparent,
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF3B1219),
    onErrorContainer = Color(0xFFFCA5A5),
)

private val LightTerminalExt = WoofTerminalColors(
    canvas = Color(0xFFF7F4FF),
    blockCard = Color(0xFFFFFFFF),
    blockSoft = Color(0xFFEFE9FF),
    blockMid = Color(0xFFE4D9FF),
    emberAccent = Color(0xFFE8590C),
    emberText = Color(0xFFC2410C),
    emberBlock = Color(0xFFFFEDD5),
    bitcoinGold = Color(0xFFF59E0B),
    verifiedText = Color(0xFF15803D),
    verifiedBlock = Color(0xFFDCFCE7),
    warnText = Color(0xFF92400E),
    warnBlock = Color(0xFFFEF3C7),
    criticalText = Color(0xFFB91C1C),
    criticalBlock = Color(0xFFFEE2E2),
    severityInfo = Color(0xFF4C4369),
    severityMedium = Color(0xFFB45309),
    severityHigh = Color(0xFFC2410C),
    severityCritical = Color(0xFFB91C1C),
)

private val DarkTerminalExt = WoofTerminalColors(
    canvas = Color(0xFF0D0D12),
    blockCard = Color(0xFF161622),
    blockSoft = Color(0xFF1D1D2D),
    blockMid = Color(0xFF27273D),
    emberAccent = Color(0xFFFF6A3D),
    emberText = Color(0xFFFF8A65),
    emberBlock = Color(0xFF33180C),
    bitcoinGold = Color(0xFFF59E0B),
    verifiedText = Color(0xFF4ADE80),
    verifiedBlock = Color(0xFF0B2B18),
    warnText = Color(0xFFFCD34D),
    warnBlock = Color(0xFF302309),
    criticalText = Color(0xFFF87171),
    criticalBlock = Color(0xFF3B1219),
    severityInfo = Color(0xFF94A3B8),
    severityMedium = Color(0xFFF59E0B),
    severityHigh = Color(0xFFFF6A3D),
    severityCritical = Color(0xFFEF4444),
)

val LocalWoofSemanticColors = staticCompositionLocalOf { LightTerminalExt }

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun isWoofDarkTheme(themeMode: WoofThemeMode): Boolean = when (themeMode) {
    WoofThemeMode.LIGHT -> false
    WoofThemeMode.DARK -> true
    WoofThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun WoofWoofTheme(
    themeMode: WoofThemeMode = WoofThemeMode.LIGHT,
    content: @Composable () -> Unit,
) {
    val useDark = isWoofDarkTheme(themeMode)
    val colorScheme = if (useDark) WoofOledDarkTerminalScheme else WoofLightPurpleTerminalScheme
    val ext = if (useDark) DarkTerminalExt else LightTerminalExt
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = ext.canvas.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = ext.blockCard.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalWoofSemanticColors provides ext) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = WoofZeroRadiusShapes,
            typography = WoofTerminalTypography,
            content = content,
        )
    }
}
