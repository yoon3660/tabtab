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
    READY,      // 오늘 알림이 아직 안 옴. 이때도 인증할 수 있다
    RUNNING,    // 알림이 온 뒤 5분 안
    COMPLETED,  // 오늘 인증을 마침
    TIMED_OUT   // 5분이 지남. 오늘 안에는 늦게 인증할 수 있다
}

data class MissionUiState(
    val status: MissionStatus = MissionStatus.READY,
    /** RUNNING일 때 남은 시간 */
    val remainingMillis: Long = MISSION_DURATION_MILLIS,
    /** COMPLETED일 때, 5분이 지난 뒤에 인증했는지 */
    val completedLate: Boolean = false
)

/**
 * 미션 상태는 MissionStore(기기 저장)가 기준이고, 이 ViewModel은 그걸 읽어서 화면용으로 보여 준다.
 * 그래서 알림이 온 시각부터 5분을 세고, 앱을 껐다 켜도 남은 시간이 이어진다.
 */
class MissionViewModel(application: Application) : AndroidViewModel(application) {

    private val context get() = getApplication<Application>()

    private val _uiState = MutableStateFlow(MissionUiState())
    val uiState: StateFlow<MissionUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    init {
        refresh()
    }

    /** 저장된 미션 상태를 다시 읽는다. 화면에 들어올 때와 앱으로 돌아올 때 호출. */
    fun refresh() {
        watchJob?.cancel()

        val record = MissionStore.load(context)
        show(record)

        // 상태가 저절로 바뀌는 시점(5분 경과, 날짜 변경)에 맞춰 화면을 갱신한다
        watchJob = viewModelScope.launch {
            var current = record
            while (true) {
                val running = current
                if (running != null && running.status == MissionStatus.RUNNING) {
                    while (true) {
                        val remaining = running.deadline - System.currentTimeMillis()
                        if (remaining <= 0L) break
                        _uiState.value = MissionUiState(MissionStatus.RUNNING, remaining)
                        delay(200L)
                    }
                } else {
                    delay(MissionStore.millisUntilNextDay() + 500L)
                }
                current = MissionStore.load(context)
                show(current)
            }
        }
    }

    /** 알림 없이 타이머를 직접 시작 (테스트용). 지금 시각부터 5분. */
    fun start() {
        if (_uiState.value.status == MissionStatus.RUNNING) return
        MissionStore.start(context)
        refresh()
    }

    /**
     * 인증 기록이 저장됐을 때 호출해서 오늘 인증을 마친 상태로 바꾼다.
     * 알림 전에 미리 인증한 경우, 제시간 인증, 늦게 인증 모두 여기로 온다.
     */
    fun complete(
        missionStartedAt: Long,
        submittedAtMillis: Long,
        isLate: Boolean = false
    ) {
        // 날짜가 바뀐 뒤에 도착한 결과는 오늘의 인증이 아니다
        if (!MissionStore.isToday(submittedAtMillis)) {
            refresh()
            return
        }

        MissionStore.complete(context, missionStartedAt, submittedAtMillis, isLate)
        MissionNotifier.cancelMissionNotification(context)
        refresh()
    }

    /**
     * 인증 기록을 삭제했을 때 호출한다. 오늘(한국 시간) 찍은 기록이면 다시 인증해야 하는 상태로 되돌린다.
     * 지난 날짜의 기록이면 오늘 미션에는 영향이 없다.
     */
    fun onRecordDeleted(takenAtMillis: Long) {
        if (MissionStore.isToday(takenAtMillis)) MissionStore.reopen(context)
        refresh()
    }

    /** 미션 기록을 지우고 "알림 전" 상태로 (테스트용) */
    fun reset() {
        MissionStore.clear(context)
        refresh()
    }

    private fun show(record: MissionRecord?) {
        if (record == null) {
            _uiState.value = MissionUiState()
            return
        }
        _uiState.value = when (record.status) {
            MissionStatus.READY -> MissionUiState()

            MissionStatus.RUNNING -> MissionUiState(
                MissionStatus.RUNNING,
                (record.deadline - System.currentTimeMillis()).coerceAtLeast(0L)
            )

            MissionStatus.COMPLETED -> MissionUiState(
                status = MissionStatus.COMPLETED,
                remainingMillis = 0L,
                completedLate = record.completedLate
            )

            MissionStatus.TIMED_OUT -> MissionUiState(MissionStatus.TIMED_OUT, 0L)
        }
    }
}