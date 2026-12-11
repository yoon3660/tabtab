package com.tabtab.deskreal.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.tabtab.deskreal.ui.forest.ForestPalette
import com.tabtab.deskreal.ui.forest.ForestIcon
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tabtab.deskreal.score.DeskVisibilityScoreCalculator
import com.tabtab.deskreal.score.loadBitmap
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.tabtab.deskreal.auth.await
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    onBack: () -> Unit,
    onSubmit: (CertificationSubmission) -> Unit,
    isUploading: Boolean,
    uploadError: String?,
    modifier: Modifier = Modifier,
    remainingMillis: Long? = null,
    isLate: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val (referenceGuide, retryReferenceGuide) = rememberReferencePhotoGuide()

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

    // 촬영 후 단계: 비교(기준 사진·오늘 사진·점수) → 캡션 입력
    var showCaptionStep by rememberSaveable { mutableStateOf(false) }
    var caption by rememberSaveable { mutableStateOf("") }
    var isPublic by rememberSaveable { mutableStateOf(false) }

    // 비교 화면에 보여 줄 점수. 보여 준 값을 그대로 저장한다.
    var shownScore by remember(photoPath) { mutableStateOf<Int?>(null) }
    var isScoring by remember(photoPath) { mutableStateOf(false) }
    val scoreCalculator = remember { DeskVisibilityScoreCalculator() }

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

    // 기준 사진과 촬영한 사진이 모두 준비되면 점수를 계산한다.
    val referenceBitmap = referenceGuide.bitmap
    LaunchedEffect(previewBitmap, referenceBitmap) {
        val captured = previewBitmap
        if (captured == null || referenceBitmap == null) {
            shownScore = null
            isScoring = false
            return@LaunchedEffect
        }

        isScoring = true
        try {
            shownScore = scoreCalculator.calculate(
                reference = referenceBitmap,
                mission = captured
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            shownScore = null
        } finally {
            isScoring = false
        }
    }

    val retake: () -> Unit = {
        if (!isUploading) {
            photoPath?.let { File(it).delete() }
            photoPath = null
            photoTakenAtMillis = 0L
            showCaptionStep = false
            caption = ""
            isPublic = false
        }
    }

    val discardAndBack: () -> Unit = {
        if (!isUploading) {
            photoPath?.let { File(it).delete() }
            onBack()
        }
    }

    // 캡션 단계에서 뒤로 가면 비교 화면으로, 그 외에는 촬영을 취소하고 나간다.
    BackHandler {
        if (showCaptionStep && !isUploading) showCaptionStep = false
        else discardAndBack()
    }

    val isCaptureView = photoPath == null && hasPermission
    val foreground = if (isCaptureView) Color.White else ForestPalette.Ink
    Column(
        modifier = modifier.fillMaxSize()
            .background(if (isCaptureView) Color(0xFF101F1A) else ForestPalette.Background)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(modifier = Modifier.semantics { contentDescription = "뒤로 가기" }, onClick = {
                if (showCaptionStep && !isUploading) showCaptionStep = false else discardAndBack()
            }, enabled = !isUploading) {
                ForestIcon("back", Modifier.size(22.dp), foreground)
            }
            Text(
                text = when {
                    photoPath == null -> "지금의 책상 담기"
                    showCaptionStep -> "오늘의 기록 남기기"
                    else -> "이 사진으로 남길까요?"
                },
                color = foreground,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // 촬영 전까지만 실시간 타이머를 표시한다. 촬영한 시각으로 판정하므로
            // 사진 확인 중 제한 시간이 지나도 뒤늦게 '늦게 인증'으로 바꾸지 않는다.
            if (photoPath == null && remainingMillis != null) {
                val seconds = (remainingMillis.coerceAtLeast(0L) + 999L) / 1000L
                Text("%02d:%02d".format(seconds / 60L, seconds % 60L),
                    color = foreground, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp))
            } else if (photoPath == null && isLate) {
                Text("늦게 인증", color = foreground.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 8.dp))
            }
        }

        val capturedPath = photoPath
        when {
            capturedPath != null && showCaptionStep -> CaptionStep(
                capturedBitmap = previewBitmap,
                caption = caption,
                onCaptionChange = { caption = it },
                isPublic = isPublic,
                onPublicChange = { isPublic = it },
                isUploading = isUploading,
                onBackToCompare = { showCaptionStep = false },
                onSubmit = {
                    onSubmit(
                        CertificationSubmission(
                            uri = Uri.fromFile(File(capturedPath)),
                            takenAtMillis = photoTakenAtMillis,
                            score = shownScore,
                            caption = caption,
                            isPublic = isPublic
                        )
                    )
                },
                score = shownScore,
                modifier = Modifier.weight(1f)
            )
            capturedPath != null -> PhotoCompareStep(
                referenceBitmap = referenceBitmap,
                isReferenceLoading = referenceGuide.isLoading,
                capturedBitmap = previewBitmap,
                capturedError = previewError,
                isScoring = isScoring || (referenceGuide.isLoading && previewError == null),
                score = shownScore,
                onRetake = retake,
                onContinue = { showCaptionStep = true },
                modifier = Modifier.weight(1f)
            )
            hasPermission -> {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    CameraCapture(
                        onPhotoCaptured = { file, takenAtMillis ->
                            photoPath = file.absolutePath
                            photoTakenAtMillis = takenAtMillis
                        },
                        referenceGuide = referenceGuide,
                        onRetryGuide = retryReferenceGuide,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            else -> Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
            ) {
                ForestIcon("camera", Modifier.size(48.dp), ForestPalette.Green)
                Text("카메라 권한이 필요해요.", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge)
                Text("책상 사진을 찍으려면 카메라 사용을 허용해 주세요.",
                    color = ForestPalette.Muted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    shape = RoundedCornerShape(14.dp)) { Text("권한 허용하기") }
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")))
                }) { Text("앱 설정에서 권한 변경") }
            }
        }
        uploadError?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
    }

}

@Composable
private fun CameraCapture(
    onPhotoCaptured: (File, Long) -> Unit,
    referenceGuide: ReferencePhotoGuideState,
    onRetryGuide: () -> Unit,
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
    var guideEnabled by rememberSaveable(referenceGuide.ownerUid) {
        mutableStateOf(true)
    }
    var guideAlpha by rememberSaveable(referenceGuide.ownerUid) {
        mutableStateOf(0.35f)
    }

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
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val referenceBitmap = referenceGuide.bitmap
            val referenceRatio = referenceBitmap?.let {
                it.width.toFloat() / it.height.toFloat()
            }

            // 기준 사진 전체가 보이는 비율로 프레임을 맞춘다.
            // 가이드를 꺼도 프레임 비율은 유지해 촬영 구도가 바뀌지 않게 한다.
            val frameModifier = when {
                referenceRatio == null || maxHeight.value <= 0f ->
                    Modifier.fillMaxSize()

                maxWidth.value / maxHeight.value > referenceRatio ->
                    Modifier.fillMaxHeight().aspectRatio(referenceRatio)

                else -> Modifier.fillMaxWidth().aspectRatio(referenceRatio)
            }

            Box(modifier = frameModifier.clipToBounds()) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                // 화면 위에만 겹친다. takePicture()로 저장하는 JPEG에는 포함되지 않는다.
                if (guideEnabled && referenceBitmap != null) {
                    Image(
                        bitmap = referenceBitmap.asImageBitmap(),
                        contentDescription = "구도를 맞추기 위한 기준 사진 가이드",
                        contentScale = ContentScale.Fit,
                        alpha = guideAlpha,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        when {
            referenceGuide.isLoading -> Text(
                "기준 사진을 불러오는 중이에요.",
                style = MaterialTheme.typography.bodySmall
            )

            referenceGuide.bitmap != null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("기준 사진 가이드", style = MaterialTheme.typography.labelLarge)
                    Switch(
                        checked = guideEnabled,
                        onCheckedChange = { guideEnabled = it },
                        enabled = !isCapturing
                    )
                }

                // 스위치를 꺼도 이 줄은 유지해 카메라 영역 높이가 바뀌지 않게 한다.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "진하기 ${(guideAlpha * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = guideAlpha,
                        onValueChange = { guideAlpha = it },
                        valueRange = 0.1f..0.7f,
                        enabled = guideEnabled && !isCapturing,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            referenceGuide.errorMessage != null -> Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = referenceGuide.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onRetryGuide, enabled = !isCapturing) {
                    Text("다시 불러오기", color = Color.White)
                }
            }

            else -> Text(
                "기준 사진을 등록하면 구도 가이드를 볼 수 있어요.",
                style = MaterialTheme.typography.bodySmall
            )
        }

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
            // 기준 사진 로딩 직후 프레임 비율이 바뀔 수 있으므로 로딩 중 촬영은 잠시 막는다.
            enabled = cameraReady && !isCapturing && !referenceGuide.isLoading,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = ForestPalette.Green,
                disabledContainerColor = Color.White.copy(alpha = 0.35f),
                disabledContentColor = ForestPalette.Green.copy(alpha = 0.6f)
            ),
            contentPadding = PaddingValues(0.dp),
            border = BorderStroke(3.dp, Color.White.copy(alpha = 0.6f)),
            modifier = Modifier.size(78.dp).align(Alignment.CenterHorizontally)
                .semantics { contentDescription = "사진 촬영" }
        ) {
            if (isCapturing) CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp,
                color = ForestPalette.Green)
            else ForestIcon("camera", Modifier.size(30.dp), ForestPalette.Green)
        }
        Text(
            when {
                isCapturing -> "촬영 중…"
                referenceGuide.isLoading -> "기준 사진을 불러오는 중…"
                !cameraReady -> "카메라 준비 중…"
                else -> "정돈된 모습도, 어질러진 모습도 그대로."
            },
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.65f),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

private data class ReferencePhotoGuideState(
    val ownerUid: String? = null,
    val bitmap: Bitmap? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

/**
 * 카메라 화면에 들어올 때 현재 계정의 기준 사진을 새로 읽는다.
 * 화면 종료·계정 변경 시 진행 중인 로딩을 취소하고 이전 계정 사진을 숨긴다.
 */
@Composable
private fun rememberReferencePhotoGuide(): Pair<ReferencePhotoGuideState, () -> Unit> {
    val auth = remember { FirebaseAuth.getInstance() }
    var uid by remember(auth) { mutableStateOf(auth.currentUser?.uid) }
    var retryCount by remember { mutableStateOf(0) }
    var state by remember { mutableStateOf(ReferencePhotoGuideState()) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            uid = firebaseAuth.currentUser?.uid
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(uid, retryCount) {
        val requestUid = uid
        if (requestUid == null) {
            state = ReferencePhotoGuideState(errorMessage = "기준 사진을 보려면 로그인해 주세요.")
            return@LaunchedEffect
        }
        state = ReferencePhotoGuideState(ownerUid = requestUid, isLoading = true)

        try {
            val bitmap = withTimeout(8_000L) {
                val url = FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(requestUid)
                    .get()
                    .await()
                    .getString("referencePhotoUrl")
                    ?.takeIf { it.isNotBlank() }
                    ?: return@withTimeout null

                // 기준 사진도 점수 계산에서 사용하는 최대 5MB 범위로 읽는다.
                val bytes = FirebaseStorage.getInstance()
                    .getReferenceFromUrl(url)
                    .getBytes(5L * 1024L * 1024L)
                    .await()

                withContext(Dispatchers.Default) {
                    val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val longSide = max(info.size.width, info.size.height)
                        decoder.setTargetSampleSize(max(1, longSide / 1024))
                    }
                }
            }

            currentCoroutineContext().ensureActive()
            if (auth.currentUser?.uid == requestUid) {
                state = ReferencePhotoGuideState(ownerUid = requestUid, bitmap = bitmap)
            }
        } catch (exception: TimeoutCancellationException) {
            if (auth.currentUser?.uid == requestUid) {
                state = ReferencePhotoGuideState(
                    ownerUid = requestUid,
                    errorMessage = "기준 사진 로딩이 지연되고 있어요. 가이드 없이도 촬영할 수 있어요."
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            if (auth.currentUser?.uid == requestUid) {
                state = ReferencePhotoGuideState(
                    ownerUid = requestUid,
                    errorMessage = "기준 사진을 불러오지 못했어요. 가이드 없이도 촬영할 수 있어요."
                )
            }
        }
    }

    // 계정 변경 직후 새 로딩이 시작되기 전에도 이전 계정 사진은 표시하지 않는다.
    val visibleState = if (state.ownerUid == uid) state else {
        ReferencePhotoGuideState(ownerUid = uid, isLoading = uid != null)
    }
    return visibleState to { retryCount++ }
}
