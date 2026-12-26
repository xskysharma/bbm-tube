package com.streamtube.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.streamtube.app.data.prefs.AppSettings
import com.streamtube.app.ui.rememberFocusRingIndication

/** Colors outside Material's scheme that the YouTube-style UI needs. */
@Immutable
data class ExtraColors(
    val isDark: Boolean,
    val textSecondary: Color,
    val chip: Color,
    val chipSelected: Color,
    val onChipSelected: Color,
    val divider: Color,
    val skeleton: Color,
    val badge: Color,
    val live: Color,
    val subscribe: Color,
    val onSubscribe: Color,
    /** From the accent to its companion: progress, chosen things and graphs. */
    val glow: List<Color> = listOf(Color.Red, Color.Magenta),
)

val LocalExtraColors = staticCompositionLocalOf {
    ExtraColors(true, Color.Gray, Color.DarkGray, Color.White, Color.Black, Color.DarkGray, Color.DarkGray, Color.Black, Color.Red, Color.White, Color.Black)
}

object StreamTubeTheme {
    val extra: ExtraColors @Composable get() = LocalExtraColors.current
}

internal fun contrast(a: Color, b: Color): Float {
    val (x, y) = a.luminance() to b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

private val Ink = Color(0xFF0A0E19)

/** White on the accent where that reads well enough, else dark. */
internal fun onColorFor(c: Color) = if (contrast(Color.White, c) >= 3f) Color.White else Ink

/** The accent, moved towards white or black just until text in it is easy to read on [bg]. */
internal fun readable(accent: Color, bg: Color): Color {
    val towards = if (bg.luminance() < 0.5f) Color.White else Color.Black
    var c = accent
    var step = 0
    while (contrast(c, bg) < 4.5f && step++ < 20) c = androidx.compose.ui.graphics.lerp(c, towards, 0.06f)
    return c
}

/** The colour that goes with the accent in gradients: the same strength, a little further round the wheel. */
internal fun companion(accent: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(android.graphics.Color.rgb((accent.red * 255).toInt(), (accent.green * 255).toInt(), (accent.blue * 255).toInt()), hsv)
    // Reds go towards rose and the others to their cooler neighbour; both keep their glow.
    // White or grey has no neighbour on the wheel: it goes with a quieter grey.
    if (hsv[1] < 0.08f) return androidx.compose.ui.graphics.lerp(accent, if (accent.luminance() > 0.5f) Color.Black else Color.White, 0.16f)
    hsv[0] = (hsv[0] + (if (hsv[0] < 70f || hsv[0] > 330f) -22f else 28f) + 360f) % 360f
    hsv[1] = (hsv[1] * 0.80f).coerceAtLeast(0.40f)
    var c = Color(android.graphics.Color.HSVToColor(hsv))
    // What is written on the accent is written on its companion too.
    val ink = onColorFor(accent)
    var step = 0
    while (contrast(ink, c) < 3f && step++ < 20) c = androidx.compose.ui.graphics.lerp(c, if (ink == Color.White) Color.Black else Color.White, 0.06f)
    return c
}

private fun darkScheme(accent: Color, amoled: Boolean): ColorScheme {
    val bg = if (amoled) Color.Black else accent.copy(alpha = 0.03f).compositeOver(Color(0xFF0C0C10))
    // Raised surfaces carry a breath of the accent, so the whole app belongs to one colour.
    fun raised(plain: Long) = accent.copy(alpha = 0.055f).compositeOver(Color(plain))
    val accent = readable(accent, bg)
    return darkColorScheme(
        primary = accent,
        onPrimary = onColorFor(accent),
        primaryContainer = accent.copy(alpha = 0.22f).compositeOver(bg),
        onPrimaryContainer = Color.White,
        secondary = companion(accent),
        onSecondary = onColorFor(accent),
        secondaryContainer = (if (amoled) Color(0xFF232327) else raised(0xFF27272D)),
        onSecondaryContainer = Color(0xFFF6F6F8),
        tertiary = accent,
        background = bg,
        onBackground = Color(0xFFF6F6F8),
        surface = bg,
        onSurface = Color(0xFFF6F6F8),
        surfaceVariant = (if (amoled) Color(0xFF232327) else raised(0xFF27272D)),
        onSurfaceVariant = Color(0xFFC6C6CE),
        surfaceContainerLowest = bg,
        surfaceContainerLow = if (amoled) Color(0xFF0C0C0F) else raised(0xFF131317),
        surfaceContainer = if (amoled) Color(0xFF141417) else raised(0xFF1A1A1F),
        surfaceContainerHigh = if (amoled) Color(0xFF1D1D22) else raised(0xFF24242A),
        surfaceContainerHighest = if (amoled) Color(0xFF27272E) else raised(0xFF2F2F36),
        inverseSurface = Color(0xFFF6F6F8),
        inverseOnSurface = Color(0xFF0A0E19),
        outline = accent.copy(alpha = 0.20f).compositeOver(Color(0xFF55555E)),
        outlineVariant = accent.copy(alpha = 0.12f).compositeOver(Color(0xFF33333A)),
        error = Color(0xFFFF6B6B),
        scrim = Color.Black,
    )
}

/** A neutral with a breath of the accent, so that the page belongs to the chosen colour. */
private fun tinted(accent: Color, plain: Long, much: Float) = accent.copy(alpha = much).compositeOver(Color(plain))

private fun lightScheme(plain: Color, accent: Color = readable(plain, tinted(plain, 0xFFFAFAFC, 0.022f))): ColorScheme = lightColorScheme(
    primary = accent,
    onPrimary = onColorFor(accent),
    primaryContainer = accent.copy(alpha = 0.14f).compositeOver(Color.White),
    onPrimaryContainer = Color(0xFF0A0E19),
    secondary = companion(accent),
    onSecondary = Color.White,
    secondaryContainer = tinted(plain, 0xFFF2F2F5, 0.04f),
    onSecondaryContainer = Color(0xFF0A0E19),
    tertiary = accent,
    background = tinted(plain, 0xFFFAFAFC, 0.022f),
    onBackground = Color(0xFF0A0E19),
    surface = tinted(plain, 0xFFFAFAFC, 0.022f),
    onSurface = Color(0xFF0A0E19),
    surfaceVariant = tinted(plain, 0xFFF2F2F5, 0.04f),
    onSurfaceVariant = Color(0xFF5B5B66),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = tinted(plain, 0xFFF7F7F9, 0.03f),
    surfaceContainer = tinted(plain, 0xFFF2F2F5, 0.04f),
    surfaceContainerHigh = tinted(plain, 0xFFEBEBEF, 0.05f),
    surfaceContainerHighest = tinted(plain, 0xFFE3E3E8, 0.06f),
    inverseSurface = Color(0xFF0A0E19),
    inverseOnSurface = Color.White,
    outline = Color(0xFFCCCCCC),
    outlineVariant = tinted(plain, 0xFFE3E3E8, 0.06f),
    error = Color(0xFFCC0000),
)

private fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}

val AppTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun isAppDark(settings: AppSettings): Boolean = when (settings.theme) {
    "dark" -> true
    "light" -> false
    else -> isSystemInDarkTheme()
}

// The platform's scrims behind the 3-button navigation bar. `enableEdgeToEdge()`
// picks them from the system theme; the app theme can differ.
private val NavBarLightScrim = 0xe6FFFFFF.toInt()
private val NavBarDarkScrim = 0x801B1B1B.toInt()

// Material's focused state layer is only 10% opaque: too faint to follow with a D-pad,
// especially on the light theme (#547). Stock Material controls only get this stronger layer,
// because they draw their own ripple; the app's clickables also draw a focus ring.
private val TvRippleConfiguration = RippleConfiguration(
    rippleAlpha = RippleAlpha(
        draggedAlpha = RippleDefaults.RippleAlpha.draggedAlpha,
        focusedAlpha = 0.3f,
        hoveredAlpha = RippleDefaults.RippleAlpha.hoveredAlpha,
        pressedAlpha = RippleDefaults.RippleAlpha.pressedAlpha,
    ),
)

@Composable
@Suppress("DEPRECATION")
fun StreamTubeTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = isAppDark(settings)
    // The app theme can differ from the system one (for example Dark in a light
    // system), so the status and navigation bar icons and the navigation bar scrim
    // have to follow the app.
    val view = LocalView.current
    if (!view.isInEditMode) {
        // Only when the theme changes: StatusBarOverVideo has the say after that.
        LaunchedEffect(view, dark) {
            val window = view.context.findActivity()?.window ?: return@LaunchedEffect
            // `enableEdgeToEdge()` in onCreate() follows the system theme. Follow the
            // app theme instead, so a dark app on a light system doesn't get a light
            // navigation bar scrim behind its light icons (and the reverse). The
            // gesture navigation bar ignores this colour and stays transparent.
            window.navigationBarColor = if (dark) NavBarDarkScrim else NavBarLightScrim
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    AppColors(settings, dark, content)
}

/** Dark colours whatever the app's theme is, for controls over a video. */
@Composable
fun OverVideoTheme(settings: AppSettings, active: Boolean = true, content: @Composable () -> Unit) {
    if (active) AppColors(settings, dark = true, content) else content()
}

/** Light status bar icons while something black is behind them: Shorts, or the open player. */
@Composable
fun StatusBarOverVideo(settings: AppSettings, overVideo: Boolean, navBarToo: Boolean) {
    val dark = isAppDark(settings)
    val view = LocalView.current
    if (view.isInEditMode) return
    LaunchedEffect(view, overVideo, navBarToo, dark) {
        val window = view.context.findActivity()?.window ?: return@LaunchedEffect
        @Suppress("DEPRECATION")
        window.navigationBarColor = if (dark || navBarToo) NavBarDarkScrim else NavBarLightScrim
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark && !overVideo
        controller.isAppearanceLightNavigationBars = !dark && !navBarToo
    }
}

@Composable
private fun AppColors(settings: AppSettings, dark: Boolean, content: @Composable () -> Unit) {
    val accent = Color(settings.accent)
    val context = LocalContext.current
    var scheme = if (dark) darkScheme(accent, settings.amoled) else lightScheme(accent)
    if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        scheme = scheme.copy(
            primary = dyn.primary, onPrimary = dyn.onPrimary,
            primaryContainer = dyn.primaryContainer, onPrimaryContainer = dyn.onPrimaryContainer,
            secondaryContainer = dyn.secondaryContainer, onSecondaryContainer = dyn.onSecondaryContainer,
            tertiary = dyn.tertiary,
        )
        if (!settings.amoled) scheme = scheme.copy(
            background = dyn.surface, surface = dyn.surface,
            surfaceContainer = dyn.surfaceContainer, surfaceContainerHigh = dyn.surfaceContainerHigh,
            surfaceContainerLow = dyn.surfaceContainerLow, surfaceContainerHighest = dyn.surfaceContainerHighest,
            surfaceVariant = dyn.surfaceVariant,
        )
    }
    val extra = ExtraColors(
        isDark = dark,
        textSecondary = scheme.onSurfaceVariant,
        chip = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerHigh,
        chipSelected = if (dark) Color(0xFFF3F6FF) else Color(0xFF0A0E19),
        onChipSelected = if (dark) Color(0xFF0A0E19) else Color.White,
        divider = if (dark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.1f),
        skeleton = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f),
        badge = Color.Black.copy(alpha = 0.8f),
        live = Color(0xFFCC0000),
        subscribe = if (dark) Color(0xFFF3F6FF) else Color(0xFF0A0E19),
        onSubscribe = if (dark) Color(0xFF0A0E19) else Color.White,
        glow = scheme.primary.let { listOf(it, companion(it)) },
    )
    CompositionLocalProvider(LocalExtraColors provides extra) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, motionScheme = androidx.compose.material3.MotionScheme.expressive()) {
            // Screens draw straight onto the window background, so plain text also needs the
            // theme's on-surface colour instead of Compose's black default.
            CompositionLocalProvider(
                LocalIndication provides rememberFocusRingIndication(),
                LocalRippleConfiguration provides TvRippleConfiguration,
                androidx.compose.material3.LocalContentColor provides scheme.onSurface,
                content = content,
            )
        }
    }
}

/** Compose wraps the activity in a theme context, so unwrap it for the window. */
private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
