package com.tabtab.deskreal.challenge

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale

/** 미션 화면: 오늘의 인증 상태 표시. 평소에는 "지금 인증하기", 알림이 온 뒤 5분 동안은 타이머. */
@Composable
fun MissionScreen(
    viewModel: MissionViewModel,
    onBack: () -> Unit,
    onOpenCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.refresh() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = when (state.status) {
                MissionStatus.READY -> "지금의 책상을 남겨보세요"
                MissionStatus.RUNNING -> "책상 사진을 인증해 주세요"
                MissionStatus.COMPLETED -> "오늘 인증 완료!"
                MissionStatus.TIMED_OUT -> "5분이 지났어요"
            },
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(Modifier.height(16.dp))

        if (state.status == MissionStatus.RUNNING) {
            // 타이머는 알림이 온 뒤 5분 동안만 보여 준다
            Text(
                text = formatTime(state.remainingMillis),
                style = MaterialTheme.typography.displayLarge
            )
        } else {
            Text(
                text = when (state.status) {
                    MissionStatus.READY ->
                        "알림이 오기 전에도 인증할 수 있어요.\n알림이 오면 5분 타이머가 시작돼요."

                    MissionStatus.TIMED_OUT ->
                        "오늘 23:59까지는 늦게 인증으로 남길 수 있어요."

                    else ->
                        if (state.completedLate) "늦게 인증으로 기록했어요."
                        else "오늘의 책상을 남겼어요."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(32.dp))

        when (state.status) {
            // 알림 전(평소)과 5분이 지난 뒤에도 인증할 수 있다
            MissionStatus.READY, MissionStatus.TIMED_OUT ->
                Button(onClick = onOpenCamera) { Text("지금 인증하기") }

            MissionStatus.RUNNING ->
                Button(onClick = onOpenCamera) { Text("인증 사진 촬영") }

            MissionStatus.COMPLETED ->
                OutlinedButton(onClick = viewModel::reset) { Text("다시 하기 (테스트)") }
        }

        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onBack) { Text("돌아가기") }
    }
}

/** 임시 테스트 화면: 무작위 알림 상태 / 알림 테스트 / 각 화면 열기. 홈 화면이 생기면 삭제. */
@Composable
fun ChallengeTestScreen(
    onOpenMission: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenScoreTest: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenFriendFeed: () -> Unit,
    modifier: Modifier = Modifier,
    alarmStatus: MissionAlarmStatus = MissionAlarmStatus.UNKNOWN,
    onEnableNotifications: () -> Unit = {}
) {
    val context = LocalContext.current

    var testMessage by remember { mutableStateOf<String?>(null) }

    // 알림 권한을 받은 뒤 이어서 실행할 동작
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) afterPermission?.invoke()
        afterPermission = null
    }

    fun withNotificationPermission(action: () -> Unit) {
        if (MissionNotifier.hasPermission(context)) {
            action()
        } else {
            afterPermission = action
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 무작위 알림은 기준 사진을 등록하면 자동으로 켜지고, 로그아웃하면 꺼진다.
        Text("무작위 시간 알림", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = when (alarmStatus) {
                MissionAlarmStatus.ENABLED -> "켜짐 · 하루 한 번 무작위 시간에 알려 드려요."
                MissionAlarmStatus.NO_REFERENCE_PHOTO ->
                    "기준 사진을 등록하면 미션 알림이 시작돼요."

                MissionAlarmStatus.NEEDS_NOTIFICATION_PERMISSION ->
                    "알림 권한을 허용하면 미션 알림이 시작돼요."

                MissionAlarmStatus.TURNED_OFF ->
                    "꺼짐 · 프로필에서 다시 켤 수 있어요."

                MissionAlarmStatus.LOGGED_OUT -> "꺼짐"
                MissionAlarmStatus.UNKNOWN -> "확인하는 중이에요."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        when (alarmStatus) {
            MissionAlarmStatus.NO_REFERENCE_PHOTO -> {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenProfile) { Text("기준 사진 등록하러 가기") }
            }

            MissionAlarmStatus.NEEDS_NOTIFICATION_PERMISSION -> {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onEnableNotifications) { Text("알림 켜기") }
            }

            else -> Unit
        }

        Spacer(Modifier.height(32.dp))

        Button(onClick = {
            withNotificationPermission {
                val sent = MissionNotifier.showMissionNotification(context)
                testMessage = if (sent) null else
                    "오늘은 이미 인증해서 알림이 오지 않아요. 미션 화면의 \"다시 하기\"를 누르면 다시 테스트할 수 있어요."
            }
        }) { Text("테스트 알림 바로 보내기") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = {
            withNotificationPermission {
                MissionScheduler.scheduleTest(context, 60_000L)
                testMessage = "1분 뒤 알림을 예약했어요. 앱을 닫고 기다려 보세요."
            }
        }) { Text("1분 뒤 알림 예약 (테스트)") }

        testMessage?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(32.dp))
        OutlinedButton(onClick = onOpenMission) { Text("미션 화면 열기") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenCalendar) { Text("캘린더 열기") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenFriendFeed) { Text("친구 피드") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenScoreTest) { Text("점수 테스트 열기") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenProfile) { Text("내 프로필") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenCamera) {  Text("카메라 테스트") }
    }
}

/** 남은 시간을 mm:ss로 표시. 4.2초 남았으면 00:05로 올림해서 보여 줌. */
private fun formatTime(millis: Long): String {
    val totalSeconds = (millis + 999) / 1000
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}