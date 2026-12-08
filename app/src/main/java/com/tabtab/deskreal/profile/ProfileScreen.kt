package com.tabtab.deskreal.profile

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
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(viewModel::saveReferencePhoto) }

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
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !state.isUploadingPhoto,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        when {
                            state.isUploadingPhoto -> "올리는 중..."
                            profile.referencePhotoUrl == null -> "기준 사진 등록 (갤러리)"
                            else -> "기준 사진 변경 (갤러리)"
                        }
                    )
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
