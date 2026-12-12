package com.tabtab.deskreal.profile

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tabtab.deskreal.auth.AuthRepository
import com.tabtab.deskreal.auth.FirebaseAuthRepository
import com.tabtab.deskreal.auth.NicknameRule
import com.tabtab.deskreal.score.loadBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class ProfileUiState(
    val profile: UserProfile? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** 닉네임 수정 중인지 */
    val isEditingNickname: Boolean = false,
    val isSaving: Boolean = false,
    val nicknameError: String? = null,
    val isUploadingPhoto: Boolean = false,
    val photoError: String? = null
)

class ProfileViewModel(application: Application) : AndroidViewModel(application) {

    private val authRepository: AuthRepository = FirebaseAuthRepository()
    private val repository: ProfileRepository = FirestoreProfileRepository()

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /** 로그인한 사용자의 프로필을 다시 읽는다. 화면에 들어올 때마다 호출. */
    fun load() {
        loadJob?.cancel()
        val uid = authRepository.currentUid
        if (uid == null) {
            _uiState.value = ProfileUiState()
            return
        }
        _uiState.value = ProfileUiState(isLoading = true)
        loadJob = viewModelScope.launch {
            _uiState.value = try {
                val profile = repository.getProfile(uid)
                if (profile == null) {
                    ProfileUiState(errorMessage = "No profile information found.")
                } else {
                    ProfileUiState(profile = profile)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "프로필 불러오기 실패", e)
                ProfileUiState(errorMessage = "Couldn't load your profile.")
            }
        }
    }

    fun startEditNickname() {
        _uiState.update { it.copy(isEditingNickname = true, nicknameError = null) }
    }

    fun cancelEditNickname() {
        _uiState.update { it.copy(isEditingNickname = false, nicknameError = null) }
    }

    fun saveNickname(input: String) {
        val state = _uiState.value
        val current = state.profile ?: return
        val uid = authRepository.currentUid ?: return
        if (state.isSaving) return

        val nickname = input.trim()
        if (nickname.isEmpty()) {
            _uiState.update { it.copy(nicknameError = "Please enter a nickname.") }
            return
        }
        if (!NicknameRule.isValid(nickname)) {
            _uiState.update { it.copy(nicknameError = NicknameRule.MESSAGE) }
            return
        }
        if (nickname == current.nickname) {
            cancelEditNickname()
            return
        }

        _uiState.update { it.copy(isSaving = true, nicknameError = null) }
        viewModelScope.launch {
            try {
                if (!repository.updateNickname(uid, current.nicknameLower, nickname)) {
                    _uiState.update {
                        it.copy(isSaving = false, nicknameError = "This nickname is already taken.")
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        profile = current.copy(
                            nickname = nickname,
                            nicknameLower = nickname.lowercase()
                        ),
                        isEditingNickname = false,
                        isSaving = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "닉네임 변경 실패", e)
                _uiState.update {
                    it.copy(isSaving = false, nicknameError = "Couldn't change your nickname.")
                }
            }
        }
    }

    /** 갤러리에서 고른 사진을 줄여서 기준 사진으로 올린다. 이미 있으면 덮어쓴다. */
    fun saveReferencePhoto(uri: Uri) {
        val current = _uiState.value.profile ?: return
        val uid = authRepository.currentUid ?: return
        if (_uiState.value.isUploadingPhoto) return

        _uiState.update { it.copy(isUploadingPhoto = true, photoError = null) }
        viewModelScope.launch {
            try {
                val bitmap = loadBitmap(getApplication(), uri, maxSize = PHOTO_MAX_SIZE)
                val jpeg = withContext(Dispatchers.Default) {
                    ByteArrayOutputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                        out.toByteArray()
                    }
                }
                val url = repository.uploadReferencePhoto(uid, jpeg)
                _uiState.update {
                    it.copy(
                        profile = current.copy(referencePhotoUrl = url),
                        isUploadingPhoto = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "기준 사진 업로드 실패", e)
                _uiState.update {
                    it.copy(isUploadingPhoto = false, photoError = "Couldn't upload the reference photo.")
                }
            }
        }
    }

    private companion object {
        const val TAG = "ProfileViewModel"

        /** 긴 변 기준 최대 크기. 점수 계산은 더 작게 줄여서 쓰므로 이 정도면 충분하다. */
        const val PHOTO_MAX_SIZE = 1280
        const val JPEG_QUALITY = 85
    }
}
