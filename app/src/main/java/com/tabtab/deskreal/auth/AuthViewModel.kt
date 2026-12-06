package com.tabtab.deskreal.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    val errorMessage: String? = null
) {
    val isLoggedIn: Boolean get() = currentUid != null
}

class AuthViewModel : ViewModel() {

    private val repository: AuthRepository = FirebaseAuthRepository()

    // 앱을 다시 켜도 Firebase가 로그인 상태를 기억하므로 시작할 때 바로 확인한다
    private val _uiState = MutableStateFlow(AuthUiState(currentUid = repository.currentUid))
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun login(email: String, password: String) {
        submit { repository.login(email, password) }
    }

    fun signUp(email: String, password: String, nickname: String) {
        submit { repository.signUp(email, password, nickname) }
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

    /** 로그인·회원가입 공통 처리. 성공하면 uid를 저장하고, 실패하면 에러 문구를 보여 준다. */
    private fun submit(action: suspend () -> String) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val uid = action()
                _uiState.update { AuthUiState(currentUid = uid) }
            } catch (e: AuthException) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.message) }
            }
        }
    }
}
