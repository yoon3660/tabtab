package com.tabtab.deskreal.feed

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.tabtab.deskreal.camera.CAPTION_MAX_LENGTH
import com.tabtab.deskreal.friend.FirebaseLikeRepository
import com.tabtab.deskreal.friend.LikeState
import com.tabtab.deskreal.friend.Liker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 내 기록의 하트 누른 친구 목록 창 */
data class LikersDialogState(
    val recordId: String,
    val isLoading: Boolean = true,
    val likers: List<Liker> = emptyList(),
    val errorMessage: String? = null
)

data class FriendFeedUiState(
    val userId: String? = null,
    val posts: List<FriendFeedPost> = emptyList(),
    val friendCount: Int = 0,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** 기록 ID별 하트 상태. 조회 전이거나 실패한 기록은 없음 */
    val likes: Map<String, LikeState> = emptyMap(),
    /** 하트 저장 중인 기록 ID (연타 방지) */
    val likingIds: Set<String> = emptySet(),
    val likeErrorMessage: String? = null,
    /** 글 수정·삭제를 저장 중인 내 기록 ID */
    val savingPostIds: Set<String> = emptySet(),
    val postErrorMessage: String? = null,
    val likersDialog: LikersDialogState? = null
)

class FriendFeedViewModel : ViewModel() {

    private val auth = FirebaseAuth.getInstance()
    private val repository = FriendFeedRepository()
    private val likeRepository = FirebaseLikeRepository()

    private val _uiState = MutableStateFlow(FriendFeedUiState())
    val uiState = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var likersJob: Job? = null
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
                errorMessage = "Please log in again, then open the friends feed."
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

                // 사진은 먼저 보여 주고 하트는 뒤이어 채운다. 실패한 기록은 하트 개수 없이 표시
                val likes = likeRepository.getLikeStates(result.posts.map { it.id }, uid)
                if (!isCurrentRequest(uid, requestGeneration)) return@launch
                _uiState.value = _uiState.value.copy(likes = likes)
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

    /** 하트 누르기/취소. 화면에 먼저 반영하고 저장에 실패하면 되돌린다. */
    fun toggleLike(recordId: String) {
        val state = _uiState.value
        val uid = state.userId ?: return
        if (state.likes[recordId] == null) return
        if (recordId in state.likingIds || !isCurrentRequest(uid, generation)) return
        // 내 기록에는 하트를 누를 수 없음 (규칙에서도 거부)
        if (state.posts.any { it.id == recordId && it.isMine }) return

        val requestGeneration = generation
        val known = state.likes[recordId]
        val before = known ?: LikeState()
        val liked = !before.likedByMe
        val after = LikeState(
            count = (before.count + if (liked) 1 else -1).coerceAtLeast(0),
            likedByMe = liked
        )
        _uiState.value = state.copy(
            likes = state.likes + (recordId to after),
            likingIds = state.likingIds + recordId,
            likeErrorMessage = null
        )

        viewModelScope.launch {
            try {
                likeRepository.setLiked(recordId, uid, liked)
                // 원래 개수를 몰랐으면 서버 값으로 다시 맞춘다
                val synced = if (known == null) {
                    likeRepository.getLikeStates(listOf(recordId), uid)[recordId]
                } else {
                    null
                }
                if (!isCurrentRequest(uid, requestGeneration)) return@launch
                val current = _uiState.value
                _uiState.value = current.copy(
                    likes = synced?.let { current.likes + (recordId to it) } ?: current.likes,
                    likingIds = current.likingIds - recordId
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (!isCurrentRequest(uid, requestGeneration)) return@launch
                Log.w(TAG, "하트 저장 실패", exception)
                val current = _uiState.value
                _uiState.value = current.copy(
                    likes = current.likes + (recordId to before),
                    likingIds = current.likingIds - recordId,
                    likeErrorMessage = likeMessageFor(exception)
                )
            }
        }
    }

    /** 내 기록의 글 수정. 사진·점수·시각은 바뀌지 않는다. */
    fun updateCaption(recordId: String, text: String) {
        val state = _uiState.value
        val uid = state.userId ?: return
        if (!isCurrentRequest(uid, generation) || recordId in state.savingPostIds) return
        if (state.posts.none { it.id == recordId && it.isMine }) return

        // 인증할 때와 같은 규칙: 줄바꿈 없이 30자까지, 비어 있으면 글 없음
        val caption = text.replace("\n", " ").replace("\r", " ").trim()
            .take(CAPTION_MAX_LENGTH).takeIf { it.isNotEmpty() }

        val requestGeneration = generation
        _uiState.value = state.copy(
            savingPostIds = state.savingPostIds + recordId,
            postErrorMessage = null
        )

        viewModelScope.launch {
            val error = try {
                repository.updateCaption(recordId, caption)
                null
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "글 수정 실패", exception)
                postMessageFor(exception, "Couldn't edit the post.")
            }
            if (!isCurrentRequest(uid, requestGeneration)) return@launch
            val current = _uiState.value
            _uiState.value = current.copy(
                posts = if (error != null) current.posts else current.posts.map {
                    if (it.id == recordId) it.copy(caption = caption) else it
                },
                savingPostIds = current.savingPostIds - recordId,
                postErrorMessage = error
            )
        }
    }

    /**
     * 내 인증 기록 삭제. 사진과 기록이 지워져 캘린더에서도 사라진다.
     * onDeleted는 삭제가 끝나면 화면을 떠난 뒤에도 꼭 호출된다 (오늘 미션을 되돌리는 데 쓴다).
     */
    fun deletePost(recordId: String, onDeleted: (FriendFeedPost) -> Unit) {
        val state = _uiState.value
        val uid = state.userId ?: return
        if (!isCurrentRequest(uid, generation) || recordId in state.savingPostIds) return
        val post = state.posts.firstOrNull { it.id == recordId && it.isMine } ?: return

        val requestGeneration = generation
        _uiState.value = state.copy(
            savingPostIds = state.savingPostIds + recordId,
            postErrorMessage = null
        )

        viewModelScope.launch {
            val error = try {
                repository.deleteRecord(uid, recordId)
                null
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "인증 기록 삭제 실패", exception)
                postMessageFor(exception, "Couldn't delete it.")
            }
            if (error == null) onDeleted(post)

            if (!isCurrentRequest(uid, requestGeneration)) return@launch
            val current = _uiState.value
            _uiState.value = current.copy(
                posts = if (error != null) current.posts else current.posts.filterNot { it.id == recordId },
                likes = if (error != null) current.likes else current.likes - recordId,
                savingPostIds = current.savingPostIds - recordId,
                postErrorMessage = error,
                likersDialog = current.likersDialog?.takeIf { error != null || it.recordId != recordId }
            )
        }
    }

    /** 내 기록에 하트 누른 친구 목록 열기 */
    fun openLikers(recordId: String) {
        val uid = _uiState.value.userId ?: return
        if (!isCurrentRequest(uid, generation)) return
        val requestGeneration = generation

        likersJob?.cancel()
        _uiState.value = _uiState.value.copy(likersDialog = LikersDialogState(recordId))

        likersJob = viewModelScope.launch {
            val result = try {
                LikersDialogState(recordId, isLoading = false, likers = likeRepository.getLikers(recordId))
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "하트 누른 친구 조회 실패", exception)
                LikersDialogState(
                    recordId,
                    isLoading = false,
                    errorMessage = "Couldn't load who sent hearts."
                )
            }
            if (!isCurrentRequest(uid, requestGeneration)) return@launch
            if (_uiState.value.likersDialog?.recordId != recordId) return@launch
            _uiState.value = _uiState.value.copy(likersDialog = result)
        }
    }

    fun closeLikers() {
        likersJob?.cancel()
        likersJob = null
        _uiState.value = _uiState.value.copy(likersDialog = null)
    }

    fun clear() {
        generation++
        loadJob?.cancel()
        loadJob = null
        likersJob?.cancel()
        likersJob = null
        _uiState.value = FriendFeedUiState()
    }

    private fun isCurrentRequest(uid: String, requestGeneration: Long): Boolean {
        return requestGeneration == generation && auth.currentUser?.uid == uid
    }

    private fun messageFor(exception: Exception): String {
        return when ((exception as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "You don't have permission to view this friend's records. Please check your friend connection."

            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Please log in again, then open the friends feed."

            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Please check your internet connection and try again."

            else -> "Couldn't load the friends feed. Please try again later."
        }
    }

    private fun postMessageFor(exception: Exception, fallback: String): String {
        return when ((exception as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "$fallback You can only change your own records."

            FirebaseFirestoreException.Code.NOT_FOUND ->
                "This record was already deleted. Please refresh."

            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "$fallback Please check your internet connection and try again."

            else -> "$fallback Please try again later."
        }
    }

    private fun likeMessageFor(exception: Exception): String {
        return when ((exception as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "You can't send a heart to this record. Please refresh."

            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Please check your internet connection and try again."

            else -> "Couldn't save the heart. Please try again later."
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
