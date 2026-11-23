package com.tabtab.deskreal.challenge

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale

/** 미션 화면: 5분 타이머와 미션 상태 표시 */
@Composable
fun MissionScreen(
    viewModel: MissionViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = when (state.status) {
                MissionStatus.READY -> "미션을 시작해 주세요"
                MissionStatus.RUNNING -> "정리 중..."
                MissionStatus.COMPLETED -> "미션 완료!"
                MissionStatus.TIMED_OUT -> "시간 초과"
            },
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = formatTime(state.remainingMillis),
            style = MaterialTheme.typography.displayLarge
        )
        Spacer(Modifier.height(32.dp))

        when (state.status) {
            MissionStatus.READY ->
                Button(onClick = viewModel::start) { Text("미션 시작") }

            MissionStatus.RUNNING ->
                Button(onClick = viewModel::complete) { Text("정리 완료") }

            MissionStatus.COMPLETED, MissionStatus.TIMED_OUT ->
                OutlinedButton(onClick = viewModel::reset) { Text("다시 하기") }
        }

        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onBack) { Text("돌아가기") }
    }
}

/** 임시 테스트 화면: 테스트 알림 보내기 / 미션 화면 열기. 홈 화면이 생기면 삭제. */
@Composable
fun ChallengeTestScreen(
    onOpenMission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) MissionNotifier.showMissionNotification(context)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Button(onClick = {
            if (MissionNotifier.hasPermission(context)) {
                MissionNotifier.showMissionNotification(context)
            } else {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }) { Text("테스트 알림 보내기") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenMission) { Text("미션 화면 열기") }
    }
}

/** 남은 시간을 mm:ss로 표시. 4.2초 남았으면 00:05로 올림해서 보여 줌. */
private fun formatTime(millis: Long): String {
    val totalSeconds = (millis + 999) / 1000
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}