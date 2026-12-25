package com.streamtube.app.ui

internal val LocalTelevision = androidx.compose.runtime.staticCompositionLocalOf { false }

// Keep the viewing distance comfortable as TVs report different logical resolutions.
internal fun tvScale(width: Int, height: Int): Float =
    minOf(width / 900f, height / 506f).coerceIn(0.85f, 3f)
