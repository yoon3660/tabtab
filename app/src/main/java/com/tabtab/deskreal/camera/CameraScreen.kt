package com.tabtab.deskreal.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tabtab.deskreal.score.loadBitmap
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException

@Composable
fun CameraScreen(
    onBack: () -> Unit,
    onPhotoConfirmed: (Uri, Long) -> Unit,
    isUploading: Boolean,
    uploadError: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var photoPath by rememberSaveable {
        mutableStateOf<String?>(null)
    }

    var photoTakenAtMillis by rememberSaveable {
        mutableStateOf(0L)
    }

    var previewBitmap by remember(photoPath) {
        mutableStateOf<Bitmap?>(null)
    }

    var previewError by remember(photoPath) {
        mutableStateOf<String?>(null)
    }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 촬영한 사진을 화면에 표시할 크기로 읽는다.
    LaunchedEffect(photoPath) {
        val path = photoPath ?: return@LaunchedEffect

        try {
            previewBitmap = loadBitmap(
                context = context,
                uri = Uri.fromFile(File(path)),
                maxSize = 1280
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            previewError = "사진을 불러오지 못했어요. 다시 촬영해 주세요."
        }
    }

    val discardAndBack: () -> Unit = {
        if (!isUploading) {
            photoPath?.let { File(it).delete() }
            onBack()
        }
    }

    BackHandler(onBack = discardAndBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (photoPath == null) "책상 사진 촬영" else "촬영한 사진 확인",
            style = MaterialTheme.typography.headlineSmall
        )

        val capturedPath = photoPath

        when {
            capturedPath != null -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val bitmap = previewBitmap
                    val error = previewError

                    when {
                        bitmap != null -> Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "촬영한 책상 사진",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        error != null -> Text(
                            text = error,
                            color = MaterialTheme.colorScheme.error
                        )

                        else -> CircularProgressIndicator()
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        onClick = {
                            File(capturedPath).delete()
                            photoPath = null
                            photoTakenAtMillis = 0L
                        },
                        enabled = !isUploading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("다시 촬영")
                    }

                    Button(
                        onClick = {
                            onPhotoConfirmed(
                                Uri.fromFile(File(capturedPath)),
                                photoTakenAtMillis
                            )
                        },
                        enabled = previewBitmap != null && !isUploading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isUploading) "인증 저장 중…" else "인증 제출")
                    }
                }
            }

            hasPermission -> {
                CameraCapture(
                    onPhotoCaptured = { file, takenAtMillis ->
                        photoPath = file.absolutePath
                        photoTakenAtMillis = takenAtMillis
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            else -> {
                Text("책상 사진을 촬영하려면 카메라 권한이 필요해요.")

                Button(
                    onClick = {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                ) {
                    Text("카메라 권한 허용")
                }

                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                ) {
                    Text("앱 설정에서 권한 변경")
                }
            }
        }

        uploadError?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error
            )
        }

        TextButton(
            onClick = discardAndBack,
            enabled = !isUploading
        ) {
            Text("돌아가기")
        }
    }
}

@Composable
private fun CameraCapture(
    onPhotoCaptured: (File, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val executor = remember(context) {
        ContextCompat.getMainExecutor(context)
    }

    val controller = remember(context) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        }
    }

    val previewView = remember(context, controller) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            this.controller = controller
        }
    }

    val active = remember(controller, lifecycleOwner) {
        AtomicBoolean(true)
    }

    var cameraReady by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(controller, lifecycleOwner, previewView) {
        active.set(true)
        var disposed = false

        val streamObserver = Observer<PreviewView.StreamState> { state ->
            if (!disposed) {
                cameraReady = state == PreviewView.StreamState.STREAMING
            }
        }

        previewView.previewStreamState.observe(
            lifecycleOwner,
            streamObserver
        )

        val initialization = controller.initializationFuture

        initialization.addListener(
            {
                if (!disposed) {
                    try {
                        initialization.get()
                        controller.bindToLifecycle(lifecycleOwner)
                    } catch (exception: Exception) {
                        errorMessage = "카메라를 열지 못했어요."
                    }
                }
            },
            executor
        )

        onDispose {
            disposed = true
            active.set(false)
            cameraReady = false
            previewView.previewStreamState.removeObserver(streamObserver)
            previewView.controller = null
            controller.unbind()
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )

        errorMessage?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error
            )
        }

        Button(
            onClick = {
                val takenAtMillis = System.currentTimeMillis()
                isCapturing = true
                errorMessage = null

                var outputFile: File? = null

                try {
                    val file = File.createTempFile(
                        "deskreal_",
                        ".jpg",
                        context.cacheDir
                    )
                    outputFile = file

                    val options = ImageCapture.OutputFileOptions
                        .Builder(file)
                        .build()

                    controller.takePicture(
                        options,
                        executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(
                                outputFileResults: ImageCapture.OutputFileResults
                            ) {
                                if (active.get()) {
                                    isCapturing = false
                                    onPhotoCaptured(file, takenAtMillis)
                                } else {
                                    file.delete()
                                }
                            }

                            override fun onError(
                                exception: ImageCaptureException
                            ) {
                                file.delete()

                                if (active.get()) {
                                    isCapturing = false
                                    errorMessage = "촬영에 실패했어요. 다시 시도해 주세요."
                                }
                            }
                        }
                    )
                } catch (exception: Exception) {
                    outputFile?.delete()
                    isCapturing = false
                    errorMessage = "사진을 저장하지 못했어요. 다시 시도해 주세요."
                }
            },
            enabled = cameraReady && !isCapturing,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isCapturing) "촬영 중…" else "사진 촬영")
        }
    }
}