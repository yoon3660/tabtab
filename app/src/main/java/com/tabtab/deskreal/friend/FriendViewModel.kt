package com.tabtab.deskreal.friend

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tabtab.deskreal.auth.AuthRepository
import com.tabtab.deskreal.auth.FirebaseAuthRepository
import com.tabtab.deskreal.profile.FirestoreProfileRepository
import com.tabtab.deskreal.profile.ProfileRepository
import kotlinx.coroutines.CancellationException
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

    /** 친구 목록과 요청 목록을 다시 읽는다. 화면에 들어올 때 호출. */
    fun load() {
        val uid = authRepository.currentUid ?: return
        _uiState.value = FriendUiState(isLoading = true)
        viewModelScope.launch {
            try {
                myNickname = profileRepository.getProfile(uid)?.nickname.orEmpty()
                refreshLists(uid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "친구 목록 불러오기 실패", e)
                _uiState.update { it.copy(message = "친구 목록을 불러오지 못했습니다.") }
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun search(keyword: String) {
        val uid = authRepository.currentUid ?: return
        if (keyword.isBlank()) {
            _uiState.update { it.copy(message = "검색할 닉네임을 입력해 주세요.") }
            return
        }
        work("검색에 실패했습니다.") {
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
        work("요청을 보내지 못했습니다.") {
            repository.sendRequest(uid, myNickname, target.uid)
            refreshLists(uid)
            _uiState.update { it.copy(message = "${target.nickname}님에게 친구 요청을 보냈어요.") }
        }
    }

    fun accept(request: FriendRequest) {
        val uid = authRepository.currentUid ?: return
        work("요청을 수락하지 못했습니다.") {
            repository.acceptRequest(request, myNickname)
            refreshLists(uid)
            _uiState.update { it.copy(message = "${request.fromNickname}님과 친구가 됐어요.") }
        }
    }

    fun reject(request: FriendRequest) {
        val uid = authRepository.currentUid ?: return
        work("요청을 거절하지 못했습니다.") {
            repository.rejectRequest(request)
            refreshLists(uid)
        }
    }

    fun removeFriend(friend: Friend) {
        val uid = authRepository.currentUid ?: return
        work("친구를 삭제하지 못했습니다.") {
            repository.removeFriend(uid, friend.friendUid)
            refreshLists(uid)
            _uiState.update { it.copy(message = "${friend.nickname}님을 친구에서 삭제했어요.") }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    /** 친구·요청 목록을 새로 읽고, 검색 결과의 관계 표시도 다시 맞춘다. */
    private suspend fun refreshLists(uid: String) = coroutineScope {
        val friends = async { repository.getFriends(uid) }
        val received = async { repository.getReceivedRequests(uid) }
        val sent = async { repository.getSentRequests(uid) }
        val newState = _uiState.value.copy(
            friends = friends.await(),
            receivedRequests = received.await(),
            sentRequests = sent.await()
        )
        _uiState.value = newState.copy(
            searchResults = newState.searchResults.map {
                it.copy(relation = relationOf(it.user.uid, newState))
            }
        )
    }

    private fun relationOf(otherUid: String, state: FriendUiState): Relation = when {
        state.friends.any { it.friendUid == otherUid } -> Relation.FRIEND
        state.sentRequests.any { it.toUid == otherUid } -> Relation.SENT
        state.receivedRequests.any { it.fromUid == otherUid } -> Relation.RECEIVED
        else -> Relation.NONE
    }

    /** 버튼 동작 공통 처리: 중복 실행 막기, 실패 문구 표시 */
    private fun work(failMessage: String, action: suspend () -> Unit) {
        if (_uiState.value.isWorking) return
        _uiState.update { it.copy(isWorking = true, message = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FriendException) {
                _uiState.update { it.copy(message = e.message) }
            } catch (e: Exception) {
                Log.w(TAG, failMessage, e)
                _uiState.update { it.copy(message = failMessage) }
            } finally {
                _uiState.update { it.copy(isWorking = false) }
            }
        }
    }

    private companion object {
        const val TAG = "FriendViewModel"
    }
}
