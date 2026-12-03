package com.tabtab.deskreal.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    val isLoading: Boolean = false
) {
    /** 이번 달보다 미래로는 넘어가지 않는다 */
    val canGoNext: Boolean get() = month.isBefore(YearMonth.now())

    val selectedRecord: CertificationRecord? get() = selectedDate?.let { records[it] }
}

class CalendarViewModel : ViewModel() {

    // TODO: 인증 기록 저장이 구현되면 Firestore에서 읽는 구현으로 교체
    private val repository: CertificationRepository = FakeCertificationRepository()

    private val _uiState = MutableStateFlow(CalendarUiState())
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        loadMonth(YearMonth.now())
    }

    fun showPreviousMonth() = loadMonth(_uiState.value.month.minusMonths(1))

    fun showNextMonth() {
        if (_uiState.value.canGoNext) loadMonth(_uiState.value.month.plusMonths(1))
    }

    fun selectDate(date: LocalDate) {
        _uiState.update { it.copy(selectedDate = date) }
    }

    private fun loadMonth(month: YearMonth) {
        loadJob?.cancel()
        _uiState.value = CalendarUiState(
            month = month,
            // 이번 달이면 오늘을 기본으로 선택
            selectedDate = if (month == YearMonth.now()) LocalDate.now() else null,
            isLoading = true
        )
        loadJob = viewModelScope.launch {
            val records = repository.getRecords(month).associateBy { it.date }
            _uiState.update { it.copy(records = records, isLoading = false) }
        }
    }
}