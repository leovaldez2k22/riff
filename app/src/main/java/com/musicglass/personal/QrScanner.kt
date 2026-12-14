package com.musicglass.personal

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.ChecksumException
import com.google.zxing.DecodeHintType
import com.google.zxing.FormatException
import com.google.zxing.LuminanceSource
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors

/*
 * The QR scanner, in both editions since 10 December 2026 (owner: Riff pairs with a PC by its QR code too). It began as
 * Riff+'s blend scanner (feature 24), which now uses this one.
 */

/**
 * The back camera, read for QR codes while this is on screen (bound to the screen's lifecycle, so it stops in the
 * background and is released on close). Frames are read for a code and dropped; none is kept. The camera permission is
 * asked for only when [onText] is wanted, on the button here.
 */
@Composable internal fun QrScan(modifier: Modifier, noCamera: String = string(R.string.qr_no_camera), onText: (String) -> Unit) {
    val context = LocalContext.current
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    when {
        !hasCamera -> Text(noCamera, color = Muted, modifier = Modifier.testTag("qr_no_camera"))
        !granted -> Column {
            Text(string(if (asked) R.string.qr_camera_denied else R.string.qr_camera_why), color = Muted, modifier = Modifier.testTag("qr_camera_permission"))
            if (!asked) TextButton({ uiHaptic(); ask.launch(Manifest.permission.CAMERA) }) { Text(string(R.string.qr_allow_camera)) }
        }
        else -> QrCamera(modifier, onText)
    }
}

@Composable private fun QrCamera(modifier: Modifier, onText: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val deliver by rememberUpdatedState(onText)
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(lifecycle) {
        val analysis = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        var bound: ProcessCameraProvider? = null
        var disposed = false
        var last: String? = null
        future.addListener({
            if (disposed || analysis.isShutdown) return@addListener
            val cameras = runCatching { future.get() }.getOrNull() ?: return@addListener
            if (disposed || analysis.isShutdown) return@addListener
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
            // 1080p: a blend code of 100 songs has about 120 squares a side, too fine for the default 640×480.
            val frames = ImageAnalysis.Builder()
                .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                    ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            frames.setAnalyzer(analysis) { image ->
                val text = image.use(::qrInFrame)
                if (text != null && text != last) { last = text; main.execute { deliver(text) } }
            }
            runCatching { cameras.unbindAll(); cameras.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, frames); bound = cameras }
        }, main)
        onDispose { disposed = true; runCatching { bound?.unbindAll() }; analysis.shutdown() }
    }
    AndroidView({ view }, modifier)
}

/** The brightness plane of a camera frame, read for a QR code; the frame itself is not kept. */
private fun qrInFrame(image: ImageProxy): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val width = image.width; val height = image.height
    val buffer = plane.buffer; val stride = plane.rowStride
    val luma = ByteArray(width * height)
    for (row in 0 until height) { buffer.position(row * stride); buffer.get(luma, row * width, width) }
    return readQr(PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false))
}

/** A QR code's text in [source], or null when there is none (or it cannot be read). */
internal fun readQr(source: LuminanceSource): String? = try {
    QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)),
        mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))).text
} catch (_: NotFoundException) { null } catch (_: ChecksumException) { null } catch (_: FormatException) { null }
