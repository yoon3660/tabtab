package com.tabtab.deskreal.camera

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CameraUploadUiState(
    val isUploading: Boolean = false,
    val errorMessage: String? = null,
    val uploadedPhoto: UploadedPhoto? = null
)

class CameraUploadViewModel : ViewModel() {

    private val auth = FirebaseAuth.getInstance()
    private val repository = CameraUploadRepository()

    private val _uiState = MutableStateFlow(CameraUploadUiState())
    val uiState = _uiState.asStateFlow()

    private var pendingUid: String? = null
    private var pendingUri: Uri? = null
    private var pendingRecordId: String? = null

    fun upload(uri: Uri) {
        // 버튼을 여러 번 눌러도 한 번만 업로드한다.
        if (_uiState.value.isUploading) return

        val uid = auth.currentUser?.uid

        if (uid == null) {
            _uiState.value = CameraUploadUiState(
                errorMessage = "로그인이 필요해요."
            )
            return
        }

        // 같은 사진을 재시도할 때는 기존 경로를 사용한다.
        if (pendingUid != uid || pendingUri != uri) {
            pendingUid = uid
            pendingUri = uri
            pendingRecordId = repository.createRecordId()
        }

        val recordId = checkNotNull(pendingRecordId)

        _uiState.value = CameraUploadUiState(isUploading = true)

        viewModelScope.launch {
            try {
                val photo = repository.upload(uid, recordId, uri)

                _uiState.value = if (auth.currentUser?.uid == uid) {
                    CameraUploadUiState(uploadedPhoto = photo)
                } else {
                    CameraUploadUiState()
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w("CameraUploadViewModel", "사진 업로드 실패", exception)

                _uiState.value = if (auth.currentUser?.uid == uid) {
                    CameraUploadUiState(
                        errorMessage =
                            "사진 업로드 실패: ${exception.message ?: "다시 시도해 주세요."}"
                    )
                } else {
                    CameraUploadUiState()
                }
            }
        }
    }

    fun reset() {
        if (_uiState.value.isUploading) return

        pendingUid = null
        pendingUri = null
        pendingRecordId = null
        _uiState.value = CameraUploadUiState()
    }
}