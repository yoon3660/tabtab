package com.tabtab.deskreal.feed

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FriendFeedUiState(
    val userId: String? = null,
    val posts: List<FriendFeedPost> = emptyList(),
    val friendCount: Int = 0,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class FriendFeedViewModel : ViewModel() {

    private val auth = FirebaseAuth.getInstance()
    private val repository = FriendFeedRepository()

    private val _uiState = MutableStateFlow(FriendFeedUiState())
    val uiState = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var generation = 0L

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        if (_uiState.value.userId != firebaseAuth.currentUser?.uid) {
            clear()
        }
    }

    init {
        auth.addAuthStateListener(authListener)
    }

    fun load(uid: String) {
        loadJob?.cancel()
        val requestGeneration = ++generation

        if (auth.currentUser?.uid != uid) {
            _uiState.value = FriendFeedUiState(
                userId = uid,
                errorMessage = "다시 로그인한 뒤 친구 피드를 열어 주세요."
            )
            return
        }

        // 계정을 바꾸거나 새로 고칠 때 이전 사진을 남기지 않는다.
        _uiState.value = FriendFeedUiState(userId = uid, isLoading = true)

        loadJob = viewModelScope.launch {
            try {
                val result = repository.getFeed(uid)
                if (!isCurrentRequest(uid, requestGeneration)) return@launch

                _uiState.value = FriendFeedUiState(
                    userId = uid,
                    posts = result.posts,
                    friendCount = result.friendCount
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (!isCurrentRequest(uid, requestGeneration)) return@launch

                // 색인이 필요한 경우 이 로그에 Firebase의 생성 링크가 포함된다.
                Log.w(TAG, "친구 피드 조회 실패", exception)
                _uiState.value = FriendFeedUiState(
                    userId = uid,
                    errorMessage = messageFor(exception)
                )
            }
        }
    }

    fun clear() {
        generation++
        loadJob?.cancel()
        loadJob = null
        _uiState.value = FriendFeedUiState()
    }

    private fun isCurrentRequest(uid: String, requestGeneration: Long): Boolean {
        return requestGeneration == generation && auth.currentUser?.uid == uid
    }

    private fun messageFor(exception: Exception): String {
        return when ((exception as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "친구의 인증 기록을 볼 권한이 없어요. 친구 연결 상태를 확인해 주세요."

            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "다시 로그인한 뒤 친구 피드를 열어 주세요."

            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "인터넷 연결을 확인하고 다시 시도해 주세요."

            else -> "친구 피드를 불러오지 못했어요. 잠시 후 다시 시도해 주세요."
        }
    }

    override fun onCleared() {
        auth.removeAuthStateListener(authListener)
        super.onCleared()
    }

    private companion object {
        const val TAG = "FriendFeedViewModel"
    }
}
