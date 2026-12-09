package com.tabtab.deskreal.challenge

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 미션 제한 시간. 테스트할 때는 10_000L(10초)로 바꿔서 확인하면 편함. */
const val MISSION_DURATION_MILLIS = 5 * 60 * 1000L

enum class MissionStatus {
    READY,      // 진행 중인 미션 없음
    RUNNING,    // 진행 중
    COMPLETED,  // 시간 안에 완료
    TIMED_OUT   // 시간 초과
}

data class MissionUiState(
    val status: MissionStatus = MissionStatus.READY,
    val remainingMillis: Long = MISSION_DURATION_MILLIS
)

/**
 * 미션 상태는 MissionStore(기기 저장)가 기준이고, 이 ViewModel은 그걸 읽어서 화면용으로 보여 준다.
 * 그래서 알림이 온 시각부터 5분을 세고, 앱을 껐다 켜도 남은 시간이 이어진다.
 */
class MissionViewModel(application: Application) : AndroidViewModel(application) {

    private val context get() = getApplication<Application>()

    private val _uiState = MutableStateFlow(MissionUiState())
    val uiState: StateFlow<MissionUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    init {
        refresh()
    }

    /** 저장된 미션 상태를 다시 읽는다. 화면에 들어올 때와 앱으로 돌아올 때 호출. */
    fun refresh() {
        timerJob?.cancel()

        val record = MissionStore.load(context)
        if (record == null) {
            _uiState.value = MissionUiState()
            return
        }

        when (record.status) {
            MissionStatus.RUNNING -> runTimer(record.deadline)

            MissionStatus.COMPLETED -> _uiState.value = MissionUiState(
                MissionStatus.COMPLETED,
                (record.deadline - record.finishedAt).coerceAtLeast(0L)
            )

            MissionStatus.TIMED_OUT ->
                _uiState.value = MissionUiState(MissionStatus.TIMED_OUT, 0L)

            MissionStatus.READY -> _uiState.value = MissionUiState()
        }
    }

    /** 알림 없이 직접 시작 (테스트용). 지금 시각부터 5분. */
    fun start() {
        if (_uiState.value.status == MissionStatus.RUNNING) return
        MissionStore.start(context)
        refresh()
    }

    /** 시간 안에 미션을 끝냈을 때 호출 (나중에 지윤의 인증 사진 확정과 연결) */
    fun complete(
        missionStartedAt: Long,
        submittedAtMillis: Long
    ) {
        val record = MissionStore.load(context) ?: return

        val canComplete =
            record.status == MissionStatus.RUNNING ||
                    record.status == MissionStatus.TIMED_OUT

        if (
            !canComplete ||
            record.startedAt != missionStartedAt ||
            submittedAtMillis < record.startedAt ||
            submittedAtMillis >= record.deadline
        ) {
            refresh()
            return
        }

        MissionStore.finish(
            context,
            MissionStatus.COMPLETED,
            submittedAtMillis
        )

        MissionNotifier.cancelMissionNotification(context)
        refresh()
    }

    /** 미션 기록을 지우고 처음 상태로 (테스트용) */
    fun reset() {
        MissionStore.clear(context)
        refresh()
    }

    private fun runTimer(deadline: Long) {
        _uiState.value = MissionUiState(
            MissionStatus.RUNNING,
            (deadline - System.currentTimeMillis()).coerceAtLeast(0L)
        )
        timerJob = viewModelScope.launch {
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) {
                    MissionStore.load(context) // 시간 초과로 저장
                    _uiState.value = MissionUiState(MissionStatus.TIMED_OUT, 0L)
                    break
                }
                _uiState.value = MissionUiState(MissionStatus.RUNNING, remaining)
                delay(200L)
            }
        }
    }
}