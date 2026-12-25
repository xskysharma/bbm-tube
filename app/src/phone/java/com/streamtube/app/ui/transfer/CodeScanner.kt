package com.streamtube.app.ui.transfer

import android.content.Context
import android.content.pm.PackageManager
import android.util.Size
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.PlanarYUVLuminanceSource
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Whether this device has a camera to read a code with. */
fun canScan(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

/** The camera's picture, read on the device itself. No picture is kept or sent. */
@Composable
fun CodeScanner(modifier: Modifier, light: Boolean, onLight: (Boolean) -> Unit, onFailed: () -> Unit, onCode: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val found by rememberUpdatedState(onCode)
    var request by remember { mutableStateOf<SurfaceRequest?>(null) }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    val thread = remember { Executors.newSingleThreadExecutor() }
    val gone = remember { AtomicBoolean(false) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val preview = remember { Preview.Builder().build() }
    val reader = remember {
        ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build()
    }
    LaunchedEffect(owner) {
        try {
            val p = ProcessCameraProvider.awaitInstance(context)
            preview.setSurfaceProvider { request = it }
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            reader.setAnalyzer(thread) { image ->
                val text = image.use(::read)
                if (text != null) main.post { if (!gone.get()) found(text) }
            }
            val lens = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
            camera = p.bindToLifecycle(owner, lens, preview, reader)
            provider = p
            onLight(camera?.cameraInfo?.hasFlashUnit() == true)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { onFailed() }
    }
    LaunchedEffect(light, camera) { camera?.takeIf { it.cameraInfo.hasFlashUnit() }?.cameraControl?.enableTorch(light) }
    DisposableEffect(Unit) { onDispose { gone.set(true); reader.clearAnalyzer(); provider?.unbind(preview, reader); thread.shutdown() } }
    // Part of the panel itself, so it keeps the round corners and moves with the panel.
    request?.let { CameraXViewfinder(it, modifier, ImplementationMode.EMBEDDED) }
}

private fun read(image: ImageProxy): String? {
    val plane = image.planes[0]
    val bytes = ByteArray(plane.buffer.remaining()).also { plane.buffer.get(it) }
    val stride = plane.rowStride
    // The last row can end before its padding does.
    val rows = minOf(image.height, (bytes.size + stride - image.width) / stride)
    return readCode(PlanarYUVLuminanceSource(bytes, stride, rows, 0, 0, image.width, rows, false))
}
