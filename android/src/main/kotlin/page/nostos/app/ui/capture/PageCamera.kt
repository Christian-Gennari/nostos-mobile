package page.nostos.app.ui.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import page.nostos.app.R
import page.nostos.app.data.ImageDecode
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

/** The camera for one page: aim, focus with a tap, take it. */
@Stable
internal class PageCamera(
    private val context: Context,
) {
    private val main = ContextCompat.getMainExecutor(context)

    val controller =
        LifecycleCameraController(context).apply {
            setEnabledUseCases(LifecycleCameraController.IMAGE_CAPTURE)
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        }

    var granted by mutableStateOf(
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
    )
    var ready by mutableStateOf(false)
        private set

    /** This phone has no camera the app can use. */
    var broken by mutableStateOf(false)
        private set
    var hasLight by mutableStateOf(false)
        private set
    var lightOn by mutableStateOf(false)
        private set
    var taking by mutableStateOf(false)
        private set

    fun toggleLight() {
        lightOn = !lightOn
        controller.enableTorch(lightOn)
    }

    fun take(
        onPhoto: (Bitmap) -> Unit,
        onFailed: () -> Unit,
    ) {
        if (taking || !ready) return
        taking = true
        controller.takePicture(
            Dispatchers.Default.asExecutor(),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) =
                    finish(image.use { runCatching { ImageDecode.fromCamera(it) }.getOrNull() })

                override fun onError(exception: ImageCaptureException) = finish(null)

                private fun finish(photo: Bitmap?) =
                    main.execute {
                        taking = false
                        lightOn = false
                        if (photo == null) onFailed() else onPhoto(photo)
                    }
            },
        )
    }

    fun bind(owner: LifecycleOwner) {
        controller.initializationFuture.addListener(
            {
                runCatching {
                    controller.bindToLifecycle(owner)
                    hasLight = controller.cameraInfo?.hasFlashUnit() == true
                    ready = true
                }.onFailure { broken = true }
            },
            main,
        )
    }

    fun unbind() {
        ready = false
        runCatching { controller.unbind() }
    }
}

@Composable
internal fun rememberPageCamera(): PageCamera {
    val context = LocalContext.current
    return remember(context) { PageCamera(context) }
}

/** What the camera sees, or how to allow it. */
@Composable
internal fun PageCameraView(
    camera: PageCamera,
    modifier: Modifier = Modifier,
) {
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camera.granted = it }
    LaunchedEffect(camera) {
        if (!camera.granted) runCatching { permission.launch(Manifest.permission.CAMERA) }
    }
    if (!camera.granted || camera.broken) {
        Column(
            modifier = modifier.padding(NostosSpacing.xScreen),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.large, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text =
                    stringResource(
                        if (camera.broken) R.string.page_capture_camera_broken else R.string.page_capture_camera_permission,
                    ),
                style = MaterialTheme.typography.bodyLarge,
                color = NostosTheme.colors.muted,
                textAlign = TextAlign.Center,
            )
            if (!camera.granted) {
                NostosCompactButton(
                    text = stringResource(R.string.capture_scan_permission_action),
                    onClick = { permission.launch(Manifest.permission.CAMERA) },
                    style = NostosButtonStyle.Outline,
                )
            }
        }
        return
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(camera, owner) {
        camera.bind(owner)
        onDispose { camera.unbind() }
    }
    AndroidView(
        factory = { context ->
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                controller = camera.controller
            }
        },
        modifier = modifier.fillMaxSize(),
    )
}
