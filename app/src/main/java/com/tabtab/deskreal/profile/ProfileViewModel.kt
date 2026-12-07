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
import kotlinx.coroutines.launch

data class ProfileUiState(
    val profile: UserProfile? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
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

    private companion object {
        const val TAG = "ProfileViewModel"
    }
}
