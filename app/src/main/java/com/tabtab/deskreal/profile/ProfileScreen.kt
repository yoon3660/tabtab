package com.tabtab.deskreal.profile

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.tabtab.deskreal.challenge.MissionScheduler
import com.tabtab.deskreal.challenge.MissionStatus
import com.tabtab.deskreal.challenge.MissionStore
import com.tabtab.deskreal.ui.forest.ForestAvatar
import com.tabtab.deskreal.ui.forest.ForestIcon
import com.tabtab.deskreal.ui.forest.ForestPalette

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
    friendCount: Int? = null
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var confirmLogout by remember { mutableStateOf(false) }
    val busy = state.isUploadingPhoto || state.isSaving

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let(viewModel::saveReferencePhoto)
    }

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    BackHandler {
        if (!busy) onBack()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ForestPalette.Background),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    enabled = !busy,
                    modifier = Modifier.semantics {
                        contentDescription = "뒤로 가기"
                    }
                ) {
                    ForestIcon("back")
                }

                Text(
                    text = "내 프로필",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }

        when {
            state.isLoading -> item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
            }

            state.profile != null -> {
                val profile = state.profile!!

                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ForestAvatar(profile.nickname, size = 76.dp)

                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = profile.nickname,
                                fontSize = 25.sp,
                                fontWeight = FontWeight.Bold
                            )

                            IconButton(
                                onClick = viewModel::startEditNickname,
                                enabled = !busy,
                                modifier = Modifier.semantics {
                                    contentDescription = "닉네임 수정"
                                }
                            ) {
                                ForestIcon("edit", Modifier.size(18.dp))
                            }
                        }

                        Text(
                            text = profile.email,
                            color = ForestPalette.Muted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                ForestPalette.Panel,
                                RoundedCornerShape(20.dp)
                            )
                            .padding(22.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ProfileStat(
                            monthlyRecordCount?.toString() ?: "—",
                            "이번 달 기록"
                        )
                        ProfileStat(
                            friendCount?.toString() ?: "—",
                            "친구"
                        )
                    }
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                ForestPalette.Panel,
                                RoundedCornerShape(20.dp)
                            )
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "미션 알림",
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.SemiBold
                            )

                            Text(
                                text = if (notificationsEnabled) {
                                    "켜짐"
                                } else {
                                    "꺼짐"
                                },
                                color = ForestPalette.Muted,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        onOpenNotificationSettings?.let { action ->
                            OutlinedButton(
                                onClick = action,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (notificationsEnabled) {
                                        "알림 설정"
                                    } else {
                                        "알림 켜기"
                                    }
                                )
                            }
                        }

                        // 테스트가 끝나면 이 버튼과 아래 안내를 삭제하세요.
                        OutlinedButton(
                            onClick = {
                                val mission = MissionStore.load(context)

                                if (
                                    mission?.status ==
                                    MissionStatus.COMPLETED
                                ) {
                                    Toast.makeText(
                                        context,
                                        "오늘 이미 인증했어요. 다른 테스트 계정을 사용해 주세요.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } else {
                                    MissionScheduler.scheduleTest(
                                        context,
                                        10_000L
                                    )

                                    Toast.makeText(
                                        context,
                                        "10초 뒤 테스트 알림이 와요.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            enabled = !busy &&
                                    notificationsEnabled &&
                                    !profile.referencePhotoUrl.isNullOrBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            Text("10초 뒤 테스트 알림")
                        }

                        Text(
                            text = "기준 사진과 알림 권한이 필요해요.",
                            color = ForestPalette.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "기준 사진",
                            style = MaterialTheme.typography.titleMedium
                        )

                        if (!profile.referencePhotoUrl.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = profile.referencePhotoUrl,
                                contentDescription = "내 기준 책상 사진",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(4f / 3f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(ForestPalette.Panel),
                                loading = {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            Modifier.size(25.dp)
                                        )
                                    }
                                },
                                error = {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "사진을 불러오지 못했어요.",
                                            color = ForestPalette.Muted
                                        )
                                    }
                                }
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        ForestPalette.Soft,
                                        RoundedCornerShape(20.dp)
                                    )
                                    .padding(24.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(10.dp)
                            ) {
                                ForestIcon(
                                    "camera",
                                    Modifier.size(30.dp)
                                )

                                Text(
                                    text = "평소의 책상을 한 장 등록해 주세요.",
                                    fontWeight = FontWeight.SemiBold
                                )

                                Text(
                                    text = "등록을 마치면 미션 알림이 시작돼요.",
                                    color = ForestPalette.Muted,
                                    style =
                                        MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts
                                            .PickVisualMedia.ImageOnly
                                    )
                                )
                            },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            if (state.isUploadingPhoto) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(19.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("저장 중…")
                            } else {
                                Text(
                                    if (
                                        profile.referencePhotoUrl
                                            .isNullOrBlank()
                                    ) {
                                        "기준 사진 등록"
                                    } else {
                                        "기준 사진 변경"
                                    }
                                )
                            }
                        }

                        state.photoError?.let { message ->
                            Text(
                                text = message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            else -> item {
                Text(
                    text = state.errorMessage
                        ?: "프로필을 확인해 주세요.",
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = viewModel::load) {
                    Text("다시 시도")
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onOpenFriends,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
            ) {
                ForestIcon("friends", Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("친구 관리")
            }

            TextButton(
                onClick = { confirmLogout = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("로그아웃", color = ForestPalette.Muted)
            }
        }
    }

    if (state.isEditingNickname && state.profile != null) {
        var nickname by rememberSaveable(state.profile!!.nickname) {
            mutableStateOf(state.profile!!.nickname)
        }

        AlertDialog(
            onDismissRequest = {
                if (!state.isSaving) {
                    viewModel.cancelEditNickname()
                }
            },
            title = { Text("닉네임 변경") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = { Text("닉네임 (2~12자)") },
                        singleLine = true,
                        enabled = !state.isSaving,
                        isError = state.nicknameError != null
                    )

                    state.nicknameError?.let { message ->
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.saveNickname(nickname) },
                    enabled = !state.isSaving
                ) {
                    Text(if (state.isSaving) "저장 중…" else "저장")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::cancelEditNickname,
                    enabled = !state.isSaving
                ) {
                    Text("취소")
                }
            }
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("로그아웃할까요?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLogout = false
                        onLogout()
                    }
                ) {
                    Text("로그아웃")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmLogout = false }
                ) {
                    Text("취소")
                }
            }
        )
    }
}

@Composable
private fun ProfileStat(value: String, label: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = value,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            text = label,
            color = ForestPalette.Muted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}