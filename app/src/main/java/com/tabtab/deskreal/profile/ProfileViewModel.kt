package com.tabtab.deskreal.profile

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tabtab.deskreal.auth.AuthRepository
import com.tabtab.deskreal.auth.FirebaseAuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val profile: UserProfile? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** 닉네임 수정 중인지 */
    val isEditingNickname: Boolean = false,
    val isSaving: Boolean = false,
    val nicknameError: String? = null
)

class ProfileViewModel : ViewModel() {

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
                    ProfileUiState(errorMessage = "프로필 정보가 없습니다.")
                } else {
                    ProfileUiState(profile = profile)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "프로필 불러오기 실패", e)
                ProfileUiState(errorMessage = "프로필을 불러오지 못했습니다.")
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
            _uiState.update { it.copy(nicknameError = "닉네임을 입력해 주세요.") }
            return
        }
        if (nickname == current.nickname) {
            cancelEditNickname()
            return
        }

        _uiState.update { it.copy(isSaving = true, nicknameError = null) }
        viewModelScope.launch {
            try {
                // 내 닉네임의 대소문자만 바꾸는 경우는 중복이 아니다
                val changedLower = nickname.lowercase() != current.nicknameLower
                if (changedLower && authRepository.isNicknameTaken(nickname)) {
                    _uiState.update {
                        it.copy(isSaving = false, nicknameError = "이미 사용 중인 닉네임입니다.")
                    }
                    return@launch
                }
                repository.updateNickname(uid, nickname)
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
                    it.copy(isSaving = false, nicknameError = "닉네임을 바꾸지 못했습니다.")
                }
            }
        }
    }

    private companion object {
        const val TAG = "ProfileViewModel"
    }
}
