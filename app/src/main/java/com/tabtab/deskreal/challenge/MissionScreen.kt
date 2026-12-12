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
                MissionStatus.READY -> "Capture your desk right now"
                MissionStatus.RUNNING -> "Certify your desk photo"
                MissionStatus.COMPLETED -> "Certified for today!"
                MissionStatus.TIMED_OUT -> "The 5 minutes are up"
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
                        "You can certify even before the alert.\nWhen it arrives, a 5-minute timer starts."

                    MissionStatus.TIMED_OUT ->
                        "You can still certify as late until 23:59 today."

                    else ->
                        if (state.completedLate) "Recorded as a late certification."
                        else "Today's desk is recorded."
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
                Button(onClick = onOpenCamera) { Text("Certify now") }

            MissionStatus.RUNNING ->
                Button(onClick = onOpenCamera) { Text("Take certification photo") }

            MissionStatus.COMPLETED ->
                OutlinedButton(onClick = viewModel::reset) { Text("Reset (test)") }
        }

        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onBack) { Text("Back") }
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
        Text("Random-time alerts", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = when (alarmStatus) {
                MissionAlarmStatus.ENABLED -> "On · one alert a day at a random time."
                MissionAlarmStatus.NO_REFERENCE_PHOTO ->
                    "Mission alerts start once you add a reference photo."

                MissionAlarmStatus.NEEDS_NOTIFICATION_PERMISSION ->
                    "Mission alerts start once you allow notifications."

                MissionAlarmStatus.TURNED_OFF ->
                    "Off · you can turn it on again in your profile."

                MissionAlarmStatus.LOGGED_OUT -> "Off"
                MissionAlarmStatus.UNKNOWN -> "Checking…"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        when (alarmStatus) {
            MissionAlarmStatus.NO_REFERENCE_PHOTO -> {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenProfile) { Text("Go add a reference photo") }
            }

            MissionAlarmStatus.NEEDS_NOTIFICATION_PERMISSION -> {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onEnableNotifications) { Text("Turn on notifications") }
            }

            else -> Unit
        }

        Spacer(Modifier.height(32.dp))

        Button(onClick = {
            withNotificationPermission {
                val sent = MissionNotifier.showMissionNotification(context)
                testMessage = if (sent) null else
                    "You already certified today, so no alert will arrive. Tap \"Reset\" on the mission screen to test again."
            }
        }) { Text("Send test alert now") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = {
            withNotificationPermission {
                MissionScheduler.scheduleTest(context, 60_000L)
                testMessage = "Alert scheduled in 1 minute. Close the app and wait."
            }
        }) { Text("Schedule alert in 1 minute (test)") }

        testMessage?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(32.dp))
        OutlinedButton(onClick = onOpenMission) { Text("Open mission screen") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenCalendar) { Text("Open calendar") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenFriendFeed) { Text("Friends feed") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenScoreTest) { Text("Open score test") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenProfile) { Text("My profile") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenCamera) {  Text("Camera test") }
    }
}

/** 남은 시간을 mm:ss로 표시. 4.2초 남았으면 00:05로 올림해서 보여 줌. */
private fun formatTime(millis: Long): String {
    val totalSeconds = (millis + 999) / 1000
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}