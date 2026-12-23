package page.nostos.app.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import page.nostos.app.R
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * CameraX preview with pure ZXing EAN/ISBN barcode analysis. It uses no
 * Google Play Services and falls back to manual entry when permission or the
 * camera is unavailable.
 */
@Composable
fun BarcodeScannerView(
    onBarcode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = NostosTheme.colors
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            granted = allowed
        }
    DisposableEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
        onDispose {}
    }
    if (!granted) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
            Text(
                text = stringResource(R.string.capture_scan_permission_body),
                color = colors.muted,
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            )
            NostosButton(
                text = stringResource(R.string.capture_scan_permission_action),
                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                style = NostosButtonStyle.Outline,
            )
        }
        return
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val stopped = remember { AtomicBoolean(false) }
    DisposableEffect(lifecycleOwner, granted) {
        var provider: ProcessCameraProvider? = null
        val executor = Executors.newSingleThreadExecutor()
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                runCatching {
                    provider = future.get()
                    val preview = Preview.Builder().build()
                    preview.setSurfaceProvider(previewView.surfaceProvider)
                    val analyzer =
                        BarcodeAnalyzer(stopped) { value ->
                            mainExecutor.execute {
                                if (stopped.compareAndSet(false, true)) onBarcode(value)
                            }
                        }
                    val analysis =
                        ImageAnalysis
                            .Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                    analysis.setAnalyzer(executor, analyzer)
                    provider?.unbindAll()
                    provider?.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                }
                // Camera is optional: on failure the manual ISBN field stays usable.
            },
            mainExecutor,
        )
        onDispose {
            runCatching { provider?.unbindAll() }
            executor.shutdownNow()
        }
    }
    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

private class BarcodeAnalyzer(
    private val stopped: AtomicBoolean,
    private val onFound: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val reader =
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to
                        listOf(
                            BarcodeFormat.EAN_13,
                            BarcodeFormat.EAN_8,
                            BarcodeFormat.UPC_A,
                            BarcodeFormat.UPC_E,
                        ),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
    private var lastAttemptAt = 0L

    override fun analyze(image: ImageProxy) {
        try {
            if (stopped.get()) return
            val now = System.currentTimeMillis()
            if (now - lastAttemptAt < THROTTLE_MILLIS) return
            lastAttemptAt = now
            val width = image.width
            val height = image.height
            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val luminance = ByteArray(width * height)
            for (row in 0 until height) {
                val rowStart = row * rowStride
                for (column in 0 until width) {
                    val index = rowStart + column * pixelStride
                    if (index < buffer.limit()) luminance[row * width + column] = buffer.get(index)
                }
            }
            val text = decode(luminance, width, height) ?: decodeRotated(luminance, width, height)
            if (text != null) onFound(text)
        } finally {
            image.close()
        }
    }

    private fun decode(
        luminance: ByteArray,
        width: Int,
        height: Int,
    ): String? {
        val source = PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        return runCatching {
            if (bitmap.width > 0 && bitmap.height > 0) reader.decodeWithState(bitmap).text else null
        }.getOrNull().also { reader.reset() }
    }

    private fun decodeRotated(
        luminance: ByteArray,
        width: Int,
        height: Int,
    ): String? {
        val rotated = ByteArray(luminance.size)
        for (row in 0 until height) {
            for (column in 0 until width) {
                rotated[column * height + (height - 1 - row)] = luminance[row * width + column]
            }
        }
        val source = PlanarYUVLuminanceSource(rotated, height, width, 0, 0, height, width, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        return runCatching {
            if (bitmap.width > 0 && bitmap.height > 0) reader.decodeWithState(bitmap).text else null
        }.getOrNull().also { reader.reset() }
    }

    companion object {
        private const val THROTTLE_MILLIS = 250L
    }
}
