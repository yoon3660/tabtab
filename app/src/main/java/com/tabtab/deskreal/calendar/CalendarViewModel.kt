package com.tabtab.deskreal.calendar

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tabtab.deskreal.friend.FirebaseLikeRepository
import com.tabtab.deskreal.friend.LikeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class CalendarUiState(
    val month: YearMonth = YearMonth.now(),
    /** 날짜별 인증 기록 */
    val records: Map<LocalDate, CertificationRecord> = emptyMap(),
    val selectedDate: LocalDate? = null,
    val isLoading: Boolean = false,
    /** 기록을 불러오지 못했을 때 보여 줄 문구 */
    val errorMessage: String? = null,
    /** 선택한 기록이 받은 하트 수. 비공개 기록이거나 아직 못 불러왔으면 null */
    val selectedLikeCount: Int? = null
) {
    /** 이번 달보다 미래로는 넘어가지 않는다 */
    val canGoNext: Boolean get() = month.isBefore(YearMonth.now())

    val selectedRecord: CertificationRecord? get() = selectedDate?.let { records[it] }
}

class CalendarViewModel : ViewModel() {

    // 화면만 확인하고 싶을 때는 FakeCertificationRepository()로 바꾸면 가짜 데이터가 나온다
    private val repository: CertificationRepository = FirestoreCertificationRepository()

    private val _uiState = MutableStateFlow(CalendarUiState())
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    private val likeRepository: LikeRepository = FirebaseLikeRepository()

    private var loadJob: Job? = null
    private var likeJob: Job? = null

    /**
     * 지금 보고 있는 달을 다시 읽는다. 캘린더 화면에 들어올 때마다 호출.
     * (새 인증 기록이 생겼거나 다른 계정으로 로그인한 경우를 반영하기 위해)
     */
    fun refresh() = loadMonth(_uiState.value.month, keepSelection = true)

    fun showPreviousMonth() = loadMonth(_uiState.value.month.minusMonths(1))

    fun showNextMonth() {
        if (_uiState.value.canGoNext) loadMonth(_uiState.value.month.plusMonths(1))
    }

    fun selectDate(date: LocalDate) {
        _uiState.update { it.copy(selectedDate = date) }
        loadSelectedLikes()
    }

    /** 선택한 날짜 기록의 하트 수. 하트는 공개 기록에만 달리므로 공개 기록만 조회 */
    private fun loadSelectedLikes() {
        likeJob?.cancel()
        _uiState.update { it.copy(selectedLikeCount = null) }

        val record = _uiState.value.selectedRecord
        if (record == null || !record.isPublic) return

        likeJob = viewModelScope.launch {
            try {
                val count = likeRepository.getLikeCount(record.id)
                _uiState.update {
                    if (it.selectedRecord?.id == record.id) it.copy(selectedLikeCount = count) else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "하트 수 불러오기 실패", e)
            }
        }
    }

    private fun loadMonth(month: YearMonth, keepSelection: Boolean = false) {
        loadJob?.cancel()

        val previous = _uiState.value
        val selected = when {
            keepSelection && previous.selectedDate != null -> previous.selectedDate
            // 이번 달이면 오늘을 기본으로 선택
            month == YearMonth.now() -> LocalDate.now()
            else -> null
        }
        _uiState.value = CalendarUiState(
            month = month,
            // 같은 달을 새로 고칠 때는 기존 기록을 보여 주면서 불러온다
            records = if (keepSelection) previous.records else emptyMap(),
            selectedDate = selected,
            isLoading = true
        )

        loadJob = viewModelScope.launch {
            try {
                // 하루에 기록이 여러 건이면 가장 늦게 찍은 것을 보여 준다
                val records = repository.getRecords(month).associateBy { it.date }
                _uiState.update { it.copy(records = records, isLoading = false) }
                loadSelectedLikes()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 색인이 없어서 실패한 경우 이 로그에 색인 생성 링크가 들어 있다
                Log.w(TAG, "인증 기록 불러오기 실패", e)
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "인증 기록을 불러오지 못했어요")
                }
            }
        }
    }

    private companion object {
        const val TAG = "CalendarViewModel"
    }
}