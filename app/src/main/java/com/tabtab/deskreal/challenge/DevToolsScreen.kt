package com.tabtab.deskreal.challenge

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tabtab.deskreal.ui.forest.ForestIcon
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 개발·시연용 메뉴. 홈 화면 위쪽의 "DeskReal" 글자를 길게 누르면 열린다.
 *
 * 무작위 알림은 시각을 정할 수 없으므로, 시연이나 테스트 때 알림을 원하는 순간에 보내는 데 쓴다.
 */
@Composable
fun DevToolsScreen(
    missionViewModel: MissionViewModel,
    onOpenScoreTest: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mission by missionViewModel.uiState.collectAsState()

    var message by remember { mutableStateOf<String?>(null) }
    // 버튼을 누른 뒤 예약 정보를 다시 읽기 위한 값
    var refreshTick by remember { mutableStateOf(0) }
    val nextAlarmAt = remember(refreshTick, mission.status) {
        MissionScheduler.nextTriggerAt(context)
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.semantics { contentDescription = "뒤로 가기" }
            ) { ForestIcon("back") }
            Text("테스트 메뉴", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = "개발과 시연에만 쓰는 화면이에요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Section("미션 알림")
        Button(
            onClick = {
                message = when {
                    !MissionNotifier.hasPermission(context) ->
                        "알림 권한이 꺼져 있어요. 프로필에서 알림을 켠 뒤 다시 시도해 주세요."

                    MissionNotifier.showMissionNotification(context) ->
                        "알림을 보냈어요. 지금부터 5분 타이머가 시작돼요."

                    else ->
                        "오늘은 이미 인증해서 알림이 오지 않아요. 아래 \"오늘 미션 초기화\"를 누른 뒤 다시 보내 주세요."
                }
                missionViewModel.refresh()
                refreshTick++
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("테스트 알림 바로 보내기") }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                message = if (MissionNotifier.hasPermission(context)) {
                    MissionScheduler.scheduleTest(context, 60_000L)
                    "1분 뒤 알림을 예약했어요. 앱을 닫고 기다려 보세요. (몇 분 늦을 수 있어요)"
                } else {
                    "알림 권한이 꺼져 있어요. 프로필에서 알림을 켠 뒤 다시 시도해 주세요."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("1분 뒤 알림 예약") }

        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        Section("오늘의 미션")
        Text(
            text = "상태: " + when (mission.status) {
                MissionStatus.READY -> "알림 전 (인증 가능)"
                MissionStatus.RUNNING -> "알림 후 5분 안"
                MissionStatus.TIMED_OUT -> "5분 경과 (늦게 인증 가능)"
                MissionStatus.COMPLETED ->
                    if (mission.completedLate) "인증 완료 (늦게 인증)" else "인증 완료"
            },
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "다음 무작위 알림: " +
                    (nextAlarmAt?.let { formatKoreaTime(it) } ?: "예약 없음"),
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                missionViewModel.reset()
                MissionNotifier.cancelMissionNotification(context)
                message = "이 기기의 오늘 미션 상태를 지웠어요. 서버에 저장된 인증 기록은 그대로예요."
                refreshTick++
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("오늘 미션 초기화") }

        Section("정리 점수")
        OutlinedButton(
            onClick = onOpenScoreTest,
            modifier = Modifier.fillMaxWidth()
        ) { Text("점수 테스트 열기") }
        Text(
            text = "사진 두 장을 골라 점수와 달라진 면적을 확인해요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
    Spacer(Modifier.height(8.dp))
}

private val koreaTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREAN)

private fun formatKoreaTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.of("Asia/Seoul")).format(koreaTimeFormatter)