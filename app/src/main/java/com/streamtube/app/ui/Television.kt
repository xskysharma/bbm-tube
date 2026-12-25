package com.streamtube.app.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlin.math.roundToInt

internal val LocalTelevision = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Whether the app runs on a television, whichever of its two APKs is installed. */
fun Context.isTelevision(): Boolean = com.streamtube.app.BuildConfig.TELEVISION ||
    (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
    packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)

// Keep the viewing distance comfortable as TVs report different logical resolutions.
internal fun tvScale(width: Int, height: Int): Float =
    minOf(width / 900f, height / 506f).coerceIn(0.85f, 3f)

/** Draws [content] larger or smaller. The page sizes it reads shrink or grow with it, so layouts adapt. */
@Composable
internal fun Scaled(scale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    if (scale == 1f) return content()
    val scaled = remember(config, scale) {
        Configuration(config).apply {
            screenWidthDp = (config.screenWidthDp / scale).roundToInt()
            screenHeightDp = (config.screenHeightDp / scale).roundToInt()
            smallestScreenWidthDp = (config.smallestScreenWidthDp / scale).roundToInt()
        }
    }
    CompositionLocalProvider(LocalConfiguration provides scaled, LocalDensity provides Density(density.density * scale, density.fontScale), content = content)
}
