package com.tabtab.deskreal.calendar

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.tabtab.deskreal.auth.await
import com.tabtab.deskreal.camera.CAPTION_MAX_LENGTH
import com.tabtab.deskreal.feed.FriendFeedRepository
import com.tabtab.deskreal.feed.LikersDialogState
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
    val records: Map<LocalDate, CertificationRecord> = emptyMap(),
    val selectedDate: LocalDate? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val selectedLikeCount: Int? = null,
    val isSavingVisibility: Boolean = false,
    val visibilityError: String? = null,
    val likersDialog: LikersDialogState? = null,
    val isSavingPost: Boolean = false,
    val postError: String? = null
) {
    val isSavingRecord: Boolean get() = isSavingVisibility || isSavingPost
    val canGoNext: Boolean get() = month.isBefore(YearMonth.now())
    val selectedRecord: CertificationRecord? get() = selectedDate?.let { records[it] }
}

class CalendarViewModel : ViewModel() {
    private val repository: CertificationRepository = FirestoreCertificationRepository()
    private val likeRepository: LikeRepository = FirebaseLikeRepository()
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val postRepository = FriendFeedRepository(db = db)
    private val _uiState = MutableStateFlow(CalendarUiState())
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private var likeJob: Job? = null
    private var visibilityJob: Job? = null
    private var postJob: Job? = null
    private var ownerUid: String? = null
    private var generation = 0L
    private var loadGeneration = 0L
    private val authListener = FirebaseAuth.AuthStateListener {
        if (ownerUid != null && ownerUid != it.currentUser?.uid) clear()
    }

    private var likersJob: Job? = null

    init { auth.addAuthStateListener(authListener) }

    fun refresh() = loadMonth(_uiState.value.month, keepSelection = true)

    /** 홈의 최근 기록 등에서 지정한 날짜의 달과 기록을 바로 연다. */
    fun openDate(date: LocalDate) {
        if (!date.isAfter(LocalDate.now())) loadMonth(YearMonth.from(date), selectedDate = date)
    }

    /** 이전 계정의 데이터와 진행 중인 화면 작업을 지운다. */
    fun clear() {
        closeLikers()
        generation++
        loadGeneration++
        ownerUid = null
        loadJob?.cancel()
        likeJob?.cancel()
        visibilityJob?.cancel()
        postJob?.cancel()
        _uiState.value = CalendarUiState()
    }

    fun showPreviousMonth() = loadMonth(_uiState.value.month.minusMonths(1))
    fun showNextMonth() {
        if (_uiState.value.canGoNext) loadMonth(_uiState.value.month.plusMonths(1))
    }

    fun selectDate(date: LocalDate) {
        if (date.isAfter(LocalDate.now()) || _uiState.value.isSavingRecord) return
        _uiState.update { it.copy(selectedDate = date, visibilityError = null, postError = null) }
        loadSelectedLikes()
    }

    /** 선택한 내 기록의 공개 여부만 변경한다. 소유자는 트랜잭션과 보안 규칙에서 확인한다. */
    fun updateVisibility(isPublic: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        val state = _uiState.value
        val record = state.selectedRecord ?: return
        if (ownerUid != uid || state.isSavingRecord || state.isLoading || record.isPublic == isPublic) return
        val token = generation
        _uiState.update { it.copy(isSavingVisibility = true, visibilityError = null) }
        visibilityJob = viewModelScope.launch {
            try {
                val reference = db.collection("records").document(record.id)
                db.runTransaction { transaction ->
                    check(auth.currentUser?.uid == uid) { "The logged-in account has changed." }
                    val snapshot = transaction.get(reference)
                    check(snapshot.exists() && snapshot.getString("userId") == uid) { "You can only change your own records." }
                    transaction.update(reference, "isPublic", isPublic)
                }.await()
                if (!isCurrent(uid, token)) return@launch
                _uiState.update { current -> current.copy(
                    records = current.records.mapValues { (_, value) ->
                        if (value.id == record.id) value.copy(isPublic = isPublic) else value
                    },
                    isSavingVisibility = false,
                    visibilityError = null
                ) }
                loadSelectedLikes()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isCurrent(uid, token)) return@launch
                Log.w(TAG, "기록 공개 여부 변경 실패", e)
                _uiState.update { it.copy(isSavingVisibility = false,
                    visibilityError = if (it.selectedRecord?.id == record.id)
                        "Couldn't change visibility. Please try again." else null) }
            }
        }
    }

    fun updateCaption(recordId: String, text: String) {
        val caption = text.replace('\n', ' ').replace('\r', ' ').trim()
            .take(CAPTION_MAX_LENGTH).takeIf { it.isNotEmpty() }

        savePost(recordId, "Couldn't edit the post.") { _, record ->
            postRepository.updateCaption(record.id, caption)
            val current = _uiState.value
            current.copy(records = current.records + (record.date to record.copy(caption = caption)))
        }
    }

    fun deleteRecord(recordId: String, onDeleted: (Long) -> Unit) {
        savePost(recordId, "Couldn't delete the certification.", onSaved = {
            onDeleted(it.takenAtMillis)
            refresh()
        }) { uid, record ->
            postRepository.deleteRecord(uid, record.id)
            val current = _uiState.value
            current.copy(records = current.records - record.date, selectedLikeCount = null)
        }
    }

    private fun savePost(
        recordId: String,
        errorMessage: String,
        onSaved: (CertificationRecord) -> Unit = {},
        save: suspend (String, CertificationRecord) -> CalendarUiState
    ) {
        val uid = ownerUid ?: return
        val token = generation
        val state = _uiState.value
        val record = state.selectedRecord ?: return
        if (!isCurrent(uid, token) || record.id != recordId || state.isLoading || state.isSavingRecord) return

        _uiState.update { it.copy(isSavingPost = true, postError = null) }
        postJob = viewModelScope.launch {
            val result = try {
                save(uid, record)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isCurrent(uid, token)) return@launch
                Log.w(TAG, errorMessage, e)
                _uiState.update { it.copy(isSavingPost = false, postError = errorMessage) }
                return@launch
            }

            if (!isCurrent(uid, token)) return@launch
            _uiState.value = result.copy(isSavingPost = false)
            onSaved(record)
        }
    }

    private fun loadSelectedLikes() {
        closeLikers()
        likeJob?.cancel()
        _uiState.update { it.copy(selectedLikeCount = null) }
        val uid = ownerUid ?: return
        val token = generation
        val record = _uiState.value.selectedRecord ?: return
        if (!record.isPublic) return
        likeJob = viewModelScope.launch {
            try {
                val count = likeRepository.getLikeCount(record.id)
                if (!isCurrent(uid, token)) return@launch
                _uiState.update {
                    if (it.selectedRecord?.id == record.id && it.selectedRecord?.isPublic == true)
                        it.copy(selectedLikeCount = count) else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "하트 수 불러오기 실패", e)
            }
        }
    }

    private fun loadMonth(month: YearMonth, keepSelection: Boolean = false, selectedDate: LocalDate? = null) {
        // 저장 중 시작한 이전 값의 조회가 방금 바꾼 공개 상태를 덮지 않도록 한다.
        if (_uiState.value.isSavingRecord) return
        closeLikers()
        val uid = auth.currentUser?.uid ?: run { clear(); return }
        if (ownerUid != uid) { clear(); ownerUid = uid }
        loadJob?.cancel()
        likeJob?.cancel()
        val token = generation
        val request = ++loadGeneration
        val previous = _uiState.value
        val selected = when {
            selectedDate != null -> selectedDate
            keepSelection && previous.selectedDate != null -> previous.selectedDate
            month == YearMonth.now() -> LocalDate.now()
            else -> null
        }
        _uiState.value = CalendarUiState(month = month,
            records = if (keepSelection && previous.month == month) previous.records else emptyMap(),
            selectedDate = selected, isLoading = true, isSavingVisibility = previous.isSavingVisibility)
        loadJob = viewModelScope.launch {
            try {
                val records = repository.getRecords(month).associateBy { it.date }
                if (!isCurrent(uid, token) || request != loadGeneration) return@launch
                _uiState.update { it.copy(records = records, isLoading = false) }
                loadSelectedLikes()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isCurrent(uid, token) || request != loadGeneration) return@launch
                Log.w(TAG, "인증 기록 불러오기 실패", e)
                _uiState.update { it.copy(isLoading = false, errorMessage = "Couldn't load certification records") }
            }
        }
    }

    private fun isCurrent(uid: String, token: Long) =
        token == generation && ownerUid == uid && auth.currentUser?.uid == uid

    override fun onCleared() {
        auth.removeAuthStateListener(authListener)
        clear()
        super.onCleared()
    }
    private companion object { const val TAG = "CalendarViewModel" }

    fun openLikers() {
        val uid = ownerUid ?: return
        val token = generation
        val state = _uiState.value
        val record = state.selectedRecord ?: return
        if (!isCurrent(uid, token) || !record.isPublic ||
            state.isLoading || state.isSavingRecord
        ) return

        closeLikers()
        _uiState.update { it.copy(likersDialog = LikersDialogState(record.id)) }

        likersJob = viewModelScope.launch {
            val result = try {
                LikersDialogState(
                    recordId = record.id,
                    isLoading = false,
                    likers = likeRepository.getLikers(record.id)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "하트 누른 친구 조회 실패", e)
                LikersDialogState(
                    recordId = record.id,
                    isLoading = false,
                    errorMessage = "Couldn't load who sent hearts."
                )
            }

            if (!isCurrent(uid, token)) return@launch
            _uiState.update { current ->
                if (current.likersDialog?.recordId == record.id &&
                    current.selectedRecord?.id == record.id &&
                    current.selectedRecord?.isPublic == true
                ) current.copy(likersDialog = result) else current
            }
        }
    }

    fun closeLikers() {
        likersJob?.cancel()
        likersJob = null
        _uiState.update { it.copy(likersDialog = null) }
    }
}
