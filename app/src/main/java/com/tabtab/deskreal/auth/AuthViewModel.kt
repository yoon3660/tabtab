package com.tabtab.deskreal.auth

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    /** 로그인한 사용자 uid. 로그인 안 했으면 null */
    val currentUid: String? = null,
    /** true면 회원가입 화면, false면 로그인 화면 */
    val isSignUpMode: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** 로그인은 됐는데 프로필(users 문서)이 없어서 가입 마무리가 필요한지 */
    val needsProfile: Boolean = false
) {
    val isLoggedIn: Boolean get() = currentUid != null
}

class AuthViewModel : ViewModel() {

    private val repository: AuthRepository = FirebaseAuthRepository()

    // 앱을 다시 켜도 Firebase가 로그인 상태를 기억하므로 시작할 때 바로 확인한다
    private val _uiState = MutableStateFlow(AuthUiState(currentUid = repository.currentUid))
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        // 이전에 가입하다 만 계정으로 로그인돼 있을 수 있어서 확인한다
        repository.currentUid?.let { uid ->
            viewModelScope.launch {
                if (isProfileMissing(uid)) _uiState.update { it.copy(needsProfile = true) }
            }
        }
    }

    fun login(email: String, password: String) {
        submit(checkProfile = true) { repository.login(email, password) }
    }

    fun signUp(email: String, password: String, nickname: String) {
        submit { repository.signUp(email, password, nickname) }
    }

    /** 프로필 없는 계정의 가입 마무리 */
    fun completeProfile(nickname: String) {
        submit { repository.completeProfile(nickname) }
    }

    fun logout() {
        repository.logout()
        _uiState.value = AuthUiState()
    }

    fun showSignUp() {
        _uiState.update { it.copy(isSignUpMode = true, errorMessage = null) }
    }

    fun showLogin() {
        _uiState.update { it.copy(isSignUpMode = false, errorMessage = null) }
    }

    /**
     * 프로필이 없는 게 확실할 때만 true.
     * 인터넷이 안 되는 등 확인을 못 하면 일단 통과시킨다 (다음에 앱 켤 때 다시 확인).
     */
    private suspend fun isProfileMissing(uid: String): Boolean = try {
        !repository.hasProfile(uid)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "프로필 확인 실패", e)
        false
    }

    /** 로그인·회원가입 공통 처리. 성공하면 uid를 저장하고, 실패하면 에러 문구를 보여 준다. */
    private fun submit(checkProfile: Boolean = false, action: suspend () -> String) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val uid = action()
                val needsProfile = checkProfile && isProfileMissing(uid)
                _uiState.update { AuthUiState(currentUid = uid, needsProfile = needsProfile) }
            } catch (e: AuthException) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.message) }
            }
        }
    }

    private companion object {
        const val TAG = "AuthViewModel"
    }
}
