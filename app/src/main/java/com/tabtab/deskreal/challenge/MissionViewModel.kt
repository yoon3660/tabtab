package com.tabtab.deskreal.challenge

import android.os.SystemClock
import androidx.lifecycle.ViewModel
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
    READY,      // 시작 전
    RUNNING,    // 진행 중
    COMPLETED,  // 시간 안에 완료
    TIMED_OUT   // 시간 초과
}

data class MissionUiState(
    val status: MissionStatus = MissionStatus.READY,
    val remainingMillis: Long = MISSION_DURATION_MILLIS
)

class MissionViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(MissionUiState())
    val uiState: StateFlow<MissionUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    fun start() {
        if (_uiState.value.status == MissionStatus.RUNNING) return

        // 종료 시각을 기준으로 남은 시간을 계산해서, 화면이 잠깐 멈춰도 시간이 밀리지 않게 함
        val endAt = SystemClock.elapsedRealtime() + MISSION_DURATION_MILLIS
        _uiState.value = MissionUiState(MissionStatus.RUNNING, MISSION_DURATION_MILLIS)

        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                val remaining = endAt - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    _uiState.value = MissionUiState(MissionStatus.TIMED_OUT, 0L)
                    break
                }
                _uiState.value = MissionUiState(MissionStatus.RUNNING, remaining)
                delay(200L)
            }
        }
    }

    /** 시간 안에 미션을 끝냈을 때 호출 (나중에 지윤의 인증 사진 확정과 연결) */
    fun complete() {
        if (_uiState.value.status != MissionStatus.RUNNING) return
        timerJob?.cancel()
        _uiState.value = _uiState.value.copy(status = MissionStatus.COMPLETED)
    }

    fun reset() {
        timerJob?.cancel()
        _uiState.value = MissionUiState()
    }
}