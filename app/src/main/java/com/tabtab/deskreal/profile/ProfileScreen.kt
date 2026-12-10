package com.tabtab.deskreal.profile

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 내 프로필 화면. 로그아웃도 여기서 한다. */
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onLogout: () -> Unit,
    onOpenFriends: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(viewModel::saveReferencePhoto) }

    // 카메라 앱으로 찍기. 찍은 사진은 cameraUri 파일에 저장된다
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
            cameraError = "사진을 찍을 수 있는 카메라 앱이 없습니다."
        }
    }
    // 앱에 CAMERA 권한이 선언돼 있어서, 카메라 앱을 부르기 전에 권한을 받아야 함
    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera() else cameraError = "카메라 권한을 허용해야 사진을 찍을 수 있습니다."
    }

    // 들어올 때마다 새로 읽는다 (다른 계정으로 다시 로그인한 경우 등)
    LaunchedEffect(Unit) { viewModel.load() }
    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("내 프로필", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))

        val profile = state.profile
        when {
            state.isLoading -> CircularProgressIndicator()

            profile != null -> {
                if (state.isEditingNickname) {
                    NicknameEditor(
                        initial = profile.nickname,
                        isSaving = state.isSaving,
                        error = state.nicknameError,
                        onSave = viewModel::saveNickname,
                        onCancel = viewModel::cancelEditNickname
                    )
                } else {
                    InfoRow("닉네임", profile.nickname, onEdit = viewModel::startEditNickname)
                }
                InfoRow("이메일", profile.email)
                InfoRow("가입일", formatDate(profile.createdAt))
                InfoRow("기준 사진", if (profile.referencePhotoUrl == null) "등록 안 됨" else "등록됨")

                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        state.isUploadingPhoto -> "기준 사진 올리는 중..."
                        profile.referencePhotoUrl == null -> "기준 사진 등록"
                        else -> "기준 사진 변경"
                    },
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) launchCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
                        },
                        enabled = !state.isUploadingPhoto,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("사진 찍기")
                    }
                    OutlinedButton(
                        onClick = {
                            cameraError = null
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !state.isUploadingPhoto,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("갤러리에서 선택")
                    }
                }
                cameraError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                state.photoError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }

            else -> Text(
                state.errorMessage ?: "",
                color = MaterialTheme.colorScheme.error
            )
        }

        Spacer(Modifier.height(32.dp))
        OutlinedButton(onClick = onOpenFriends, modifier = Modifier.fillMaxWidth()) {
            Text("친구")
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
            Text("로그아웃")
        }
        TextButton(onClick = onBack) { Text("돌아가기") }
    }
}

@Composable
private fun InfoRow(label: String, value: String, onEdit: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(value, style = MaterialTheme.typography.bodyLarge)
            if (onEdit != null) {
                TextButton(onClick = onEdit) { Text("수정") }
            }
        }
    }
}

@Composable
private fun NicknameEditor(
    initial: String,
    isSaving: Boolean,
    error: String?,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    var text by rememberSaveable { mutableStateOf(initial) }

    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("닉네임 (2~12자)") },
            singleLine = true,
            enabled = !isSaving,
            isError = error != null,
            modifier = Modifier.fillMaxWidth()
        )
        if (error != null) {
            Text(
                error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onCancel, enabled = !isSaving) { Text("취소") }
            TextButton(onClick = { onSave(text) }, enabled = !isSaving) {
                Text(if (isSaving) "저장 중..." else "저장")
            }
        }
    }
}

private fun formatDate(millis: Long): String =
    Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))

/** 카메라 앱이 사진을 저장할 임시 파일 주소. 찍을 때마다 같은 파일을 덮어쓴다 (res/xml/file_paths.xml) */
private fun newCameraPhotoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "reference.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
