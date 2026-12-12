package com.tabtab.deskreal.friend

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tabtab.deskreal.auth.AuthRepository
import com.tabtab.deskreal.auth.FirebaseAuthRepository
import com.tabtab.deskreal.profile.FirestoreProfileRepository
import com.tabtab.deskreal.profile.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 검색 결과에서 나와 그 사람의 관계 */
enum class Relation { NONE, FRIEND, SENT, RECEIVED }

data class SearchResult(val user: UserSummary, val relation: Relation)

data class FriendUiState(
    val friends: List<Friend> = emptyList(),
    val receivedRequests: List<FriendRequest> = emptyList(),
    val sentRequests: List<FriendRequest> = emptyList(),
    val searchResults: List<SearchResult> = emptyList(),
    /** 검색을 한 번이라도 했는지 (결과 없음 문구 표시용) */
    val hasSearched: Boolean = false,
    val isLoading: Boolean = false,
    /** 버튼을 눌러서 처리 중일 때 */
    val isWorking: Boolean = false,
    val message: String? = null
)

class FriendViewModel : ViewModel() {

    private val authRepository: AuthRepository = FirebaseAuthRepository()
    private val profileRepository: ProfileRepository = FirestoreProfileRepository()
    private val repository: FriendRepository = FirestoreFriendRepository()

    private val _uiState = MutableStateFlow(FriendUiState())
    val uiState: StateFlow<FriendUiState> = _uiState.asStateFlow()

    /** 요청·수락할 때 상대에게 저장할 내 닉네임 */
    private var myNickname: String = ""
    private var ownerUid: String? = null
    private var generation = 0L
    private var loadJob: Job? = null
    private var workJob: Job? = null

    /** 친구 목록과 요청 목록을 다시 읽는다. 화면에 들어올 때 호출. */
    fun load() {
        clear()
        val uid = authRepository.currentUid ?: return
        ownerUid = uid
        val requestGeneration = generation
        _uiState.value = FriendUiState(isLoading = true)
        loadJob = viewModelScope.launch {
            try {
                val nickname = profileRepository.getProfile(uid)?.nickname.orEmpty()
                if (!isCurrent(uid, requestGeneration)) return@launch
                myNickname = nickname
                refreshLists(uid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isCurrent(uid, requestGeneration)) return@launch
                Log.w(TAG, "친구 목록 불러오기 실패", e)
                _uiState.update { it.copy(message = "Couldn't load your friends.") }
            } finally {
                if (isCurrent(uid, requestGeneration)) {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun search(keyword: String) {
        val uid = authRepository.currentUid ?: return
        if (keyword.isBlank()) {
            _uiState.update { it.copy(message = "Enter a nickname to search.") }
            return
        }
        work("Search failed.") {
            val users = repository.searchUsers(uid, keyword)
            _uiState.update {
                it.copy(
                    searchResults = users.map { user -> SearchResult(user, relationOf(user.uid, it)) },
                    hasSearched = true
                )
            }
        }
    }

    fun sendRequest(target: UserSummary) {
        val uid = authRepository.currentUid ?: return
        work("Couldn't send the request.") {
            repository.sendRequest(uid, myNickname, target.uid)
            refreshLists(uid)
            _uiState.update { it.copy(message = "Friend request sent to ${target.nickname}.") }
        }
    }

    fun accept(request: FriendRequest) {
        val uid = authRepository.currentUid ?: return
        work("Couldn't accept the request.") {
            repository.acceptRequest(request, myNickname)
            refreshLists(uid)
            _uiState.update { it.copy(message = "You and ${request.fromNickname} are now friends.") }
        }
    }

    fun reject(request: FriendRequest) {
        val uid = authRepository.currentUid ?: return
        work("Couldn't decline the request.") {
            repository.rejectRequest(request)
            refreshLists(uid)
        }
    }

    fun removeFriend(friend: Friend) {
        val uid = authRepository.currentUid ?: return
        work("Couldn't remove the friend.") {
            repository.removeFriend(uid, friend.friendUid)
            refreshLists(uid)
            _uiState.update { it.copy(message = "Removed ${friend.nickname} from your friends.") }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun clear() {
        generation++
        loadJob?.cancel()
        workJob?.cancel()
        loadJob = null
        workJob = null
        ownerUid = null
        myNickname = ""
        _uiState.value = FriendUiState()
    }

    private fun isCurrent(uid: String, requestGeneration: Long): Boolean {
        return ownerUid == uid && authRepository.currentUid == uid &&
            generation == requestGeneration
    }

    /** 친구·요청 목록을 새로 읽고, 검색 결과의 관계 표시도 다시 맞춘다. */
    private suspend fun refreshLists(uid: String) = coroutineScope {
        val requestGeneration = generation
        val friends = async { repository.getFriends(uid) }
        val received = async { repository.getReceivedRequests(uid) }
        val sent = async { repository.getSentRequests(uid) }
        val loadedFriends = friends.await()
        val loadedReceived = received.await()
        val loadedSent = sent.await()
        if (!isCurrent(uid, requestGeneration)) return@coroutineScope

        // 기다리는 동안 바뀐 검색 결과와 버튼 상태를 보존한다.
        _uiState.update { current ->
            val updated = current.copy(
                friends = loadedFriends,
                receivedRequests = loadedReceived,
                sentRequests = loadedSent
            )
            updated.copy(
                searchResults = updated.searchResults.map { result ->
                    result.copy(relation = relationOf(result.user.uid, updated))
                }
            )
        }
    }

    private fun relationOf(otherUid: String, state: FriendUiState): Relation = when {
        state.friends.any { it.friendUid == otherUid } -> Relation.FRIEND
        state.sentRequests.any { it.toUid == otherUid } -> Relation.SENT
        state.receivedRequests.any { it.fromUid == otherUid } -> Relation.RECEIVED
        else -> Relation.NONE
    }

    /** 버튼 동작 공통 처리: 중복 실행 막기, 실패 문구 표시 */
    private fun work(failMessage: String, action: suspend () -> Unit) {
        val uid = ownerUid ?: return
        val requestGeneration = generation
        if (!isCurrent(uid, requestGeneration)) return
        if (_uiState.value.isWorking || _uiState.value.isLoading) return
        _uiState.update { it.copy(isWorking = true, message = null) }
        workJob = viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FriendException) {
                if (isCurrent(uid, requestGeneration)) {
                    _uiState.update { it.copy(message = e.message) }
                }
            } catch (e: Exception) {
                if (!isCurrent(uid, requestGeneration)) return@launch
                Log.w(TAG, failMessage, e)
                _uiState.update { it.copy(message = failMessage) }
            } finally {
                if (isCurrent(uid, requestGeneration)) {
                    _uiState.update { it.copy(isWorking = false) }
                }
            }
        }
    }

    private companion object {
        const val TAG = "FriendViewModel"
    }
}
