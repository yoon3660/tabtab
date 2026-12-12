package com.tabtab.deskreal.profile

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil3.compose.SubcomposeAsyncImage
import com.google.firebase.auth.FirebaseAuth
import com.tabtab.deskreal.challenge.AlarmSettingsCard
import com.tabtab.deskreal.challenge.MissionScheduler
import com.tabtab.deskreal.challenge.MissionStatus
import com.tabtab.deskreal.challenge.MissionStore
import com.tabtab.deskreal.ui.forest.ForestAvatar
import com.tabtab.deskreal.ui.forest.ForestIcon
import com.tabtab.deskreal.ui.forest.ForestPalette
import java.io.File

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onLogout: () -> Unit,
    onOpenFriends: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenNotificationSettings: (() -> Unit)? = null,
    notificationsEnabled: Boolean = true,
    monthlyRecordCount: Int? = null,
    friendCount: Int? = null,
    /** 무작위 알림 요일·시간대를 저장했을 때 (알림을 새 설정으로 다시 예약하는 데 쓴다) */
    onAlarmSettingsChanged: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    var confirmLogout by remember { mutableStateOf(false) }
    val busy = state.isUploadingPhoto || state.isSaving
    val context = LocalContext.current

    val scheduleNotificationTest by rememberUpdatedState<() -> Unit> {
        val message = when {
            busy -> "Please try again after saving finishes."
            state.profile?.referencePhotoUrl.isNullOrBlank() ->
                "Please add a reference photo first."
            !notificationsEnabled -> "Please turn on notifications first."
            MissionStore.load(context)?.status == MissionStatus.COMPLETED ->
                "You already certified today. Please use another test account."
            else -> {
                MissionScheduler.scheduleTest(context, 10_000L)
                "Test alert scheduled in 10 seconds."
            }
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let(viewModel::saveReferencePhoto)
    }

    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var cameraError by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { saved ->
        val uri = cameraUri
        if (saved && uri != null) viewModel.saveReferencePhoto(uri)
    }

    val launchCamera = {
        cameraError = null
        try {
            val uri = newCameraPhotoUri(context)
            cameraUri = uri
            cameraLauncher.launch(uri)
        } catch (e: ActivityNotFoundException) {
            Log.w("ProfileScreen", "카메라 앱 없음", e)
            cameraError = "No camera app available to take a photo."
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            cameraError = "Allow camera permission to take photos."
        }
    }

    LaunchedEffect(Unit) { viewModel.load() }
    BackHandler { if (!busy) onBack() }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(ForestPalette.Background),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = "Back" }
                ) {
                    ForestIcon("back")
                }
                Text("My profile", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                // 시스템 알림 설정(권한). 무작위 알림 요일·시간대와는 별개다.
                // 길게 누르면 10초 뒤 테스트 알림 (개발용)
                onOpenNotificationSettings?.let { action ->
                    NotificationBell(
                        notificationsEnabled = notificationsEnabled,
                        onClick = action,
                        onLongPress = { scheduleNotificationTest() }
                    )
                }
            }
        }

        when {
            state.isLoading -> item {
                Box(
                    Modifier.fillMaxWidth().height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
            }

            state.profile != null -> {
                val profile = state.profile!!

                item {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ForestAvatar(profile.nickname, size = 76.dp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(profile.nickname, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                            IconButton(
                                onClick = viewModel::startEditNickname,
                                enabled = !busy,
                                modifier = Modifier.semantics { contentDescription = "Edit nickname" }
                            ) {
                                ForestIcon("edit", Modifier.size(18.dp))
                            }
                        }
                        Text(
                            profile.email,
                            color = ForestPalette.Muted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                item {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(ForestPalette.Panel, RoundedCornerShape(20.dp))
                            .padding(22.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ProfileStat(monthlyRecordCount?.toString() ?: "—", "This month")
                        ProfileStat(friendCount?.toString() ?: "—", "Friends")
                    }
                }

                item {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Reference photo", style = MaterialTheme.typography.titleMedium)

                        if (!profile.referencePhotoUrl.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = profile.referencePhotoUrl,
                                contentDescription = "My reference desk photo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth()
                                    .aspectRatio(4f / 3f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(ForestPalette.Panel),
                                loading = {
                                    Box(
                                        Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(Modifier.size(25.dp))
                                    }
                                },
                                error = {
                                    Box(
                                        Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("Couldn't load the photo.", color = ForestPalette.Muted)
                                    }
                                }
                            )
                        } else {
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(ForestPalette.Soft, RoundedCornerShape(20.dp))
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ForestIcon("camera", Modifier.size(30.dp))
                                Text(
                                    "Add one photo of your usual desk.",
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Mission alerts start once it's added.",
                                    color = ForestPalette.Muted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        if (state.isUploadingPhoto) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Saving…")
                            }
                        } else {
                            // 등록/변경: 카메라로 찍기 또는 갤러리에서 고르기
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                        PackageManager.PERMISSION_GRANTED
                                    if (granted) launchCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
                                }, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) {
                                    ForestIcon("camera", Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Take photo")
                                }

                                OutlinedButton(
                                    onClick = {
                                        cameraError = null
                                        photoPicker.launch(
                                            PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.ImageOnly
                                            )
                                        )
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp)
                                ) {
                                    Text("Choose from gallery")
                                }
                            }
                        }

                        cameraError?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        state.photoError?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                // 기준 사진을 등록하기 전에도 미리 정할 수 있고, 등록한 뒤에도 같은 카드에서 바꾼다.
                item {
                    FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
                        AlarmSettingsCard(uid = uid, onSaved = onAlarmSettingsChanged)
                    }
                }
            }

            else -> item {
                Text(
                    state.errorMessage ?: "Please check your profile.",
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = viewModel::load) { Text("Try again") }
            }
        }

        item {
            OutlinedButton(
                onClick = onOpenFriends,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
            ) {
                ForestIcon("friends", Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("Manage friends")
            }
            TextButton(
                onClick = { confirmLogout = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Log out", color = ForestPalette.Muted)
            }
        }
    }

    if (state.isEditingNickname && state.profile != null) {
        var nickname by rememberSaveable(state.profile!!.nickname) {
            mutableStateOf(state.profile!!.nickname)
        }

        AlertDialog(
            onDismissRequest = { if (!state.isSaving) viewModel.cancelEditNickname() },
            title = { Text("Change nickname") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        nickname,
                        { nickname = it },
                        label = { Text("Nickname (2-12 chars)") },
                        singleLine = true,
                        enabled = !state.isSaving,
                        isError = state.nicknameError != null
                    )
                    state.nicknameError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.saveNickname(nickname) },
                    enabled = !state.isSaving
                ) {
                    Text(if (state.isSaving) "Saving…" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelEditNickname, enabled = !state.isSaving) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Log out?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    onLogout()
                }) {
                    Text("Log out")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("Cancel") }
            }
        )
    }
}

/** 프로필 오른쪽 위의 작은 종 버튼. 알림이 꺼져 있으면 빨간 점이 붙는다. */
@Composable
private fun NotificationBell(
    notificationsEnabled: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val description = if (notificationsEnabled) "Notification settings" else "Notifications are off. Turn on"
    Box(
        Modifier.size(44.dp)
            .clip(CircleShape)
            .pointerInput(onClick, onLongPress) {
                detectTapGestures(onTap = { onClick() }, onLongPress = { onLongPress() })
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        ForestIcon(
            "bell",
            Modifier.size(25.dp),
            tint = if (notificationsEnabled) ForestPalette.Ink else ForestPalette.Muted
        )
        if (!notificationsEnabled) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp)
                    .size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape)
            )
        }
    }
}

@Composable
private fun ProfileStat(value: String, label: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(value, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text(label, color = ForestPalette.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** 카메라 앱이 기준 사진을 저장할 임시 파일 주소. */
private fun newCameraPhotoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "reference.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}