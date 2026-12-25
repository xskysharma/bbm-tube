package com.streamtube.app.ui.transfer

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** A TV has no camera: it shows the code, and the phone reads it. */
@Suppress("UNUSED_PARAMETER")
fun canScan(context: Context): Boolean = false

@Suppress("UNUSED_PARAMETER")
@Composable
fun CodeScanner(modifier: Modifier, light: Boolean, onLight: (Boolean) -> Unit, onFailed: () -> Unit, onCode: (String) -> Unit) = Unit
