package com.tabtab.deskreal.camera

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tabtab.deskreal.challenge.MissionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.tabtab.deskreal.score.CertificationScoreService

data class SavedCertification(
    val photo: UploadedPhoto,
    val missionStartedAt: Long,
    val submittedAtMillis: Long,
    // 미션 시작 5분 뒤 이후에 찍은 사진인지 (늦게 인증)
    val isLate: Boolean = false
)

data class CameraUploadUiState(
    val isUploading: Boolean = false,
    val errorMessage: String? = null,
    val savedCertification: SavedCertification? = null
)

class CameraUploadViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val context get() = getApplication<Application>()

    private val auth = FirebaseAuth.getInstance()
    private val repository = CameraUploadRepository()
    private val scoreService = CertificationScoreService()

    private val _uiState = MutableStateFlow(CameraUploadUiState())
    val uiState = _uiState.asStateFlow()

    private data class PendingUpload(
        val uid: String,
        val uri: Uri,
        val missionStartedAt: Long,
        val recordId: String
    )

    private var pendingUpload: PendingUpload? = null

    /**
     * 인증 사진을 올리고 기록을 저장한다.
     *
     * @param shownScore 제출 전 비교 화면에서 사용자에게 보여 준 점수. 그대로 저장한다.
     *                   null이면(비교 화면에서 계산하지 못했으면) 여기서 다시 계산해 본다.
     * @param caption 피드 캡션. 비어 있으면 저장하지 않는다.
     * @param isPublic 친구 피드에 올릴지. false여도 기록은 저장되고 캘린더에 나온다.
     */
    fun upload(
        uri: Uri,
        takenAtMillis: Long,
        shownScore: Int? = null,
        caption: String? = null,
        isPublic: Boolean = false
    ) {
        if (_uiState.value.isUploading) return

        val cleanCaption = caption
            ?.replace("\n", " ")
            ?.trim()
            ?.take(CAPTION_MAX_LENGTH)
            ?.takeIf { it.isNotEmpty() }

        val uid = auth.currentUser?.uid

        if (uid == null) {
            _uiState.value = CameraUploadUiState(
                errorMessage = "Please log in."
            )
            return
        }

        // 알림 전(평소), 알림 후 5분 안, 5분이 지난 뒤(늦게 인증) 모두 낼 수 있다.
        // 오늘 이미 인증했거나 날짜가 바뀐 사진만 막는다.
        val certification = MissionStore.checkCertification(context, takenAtMillis)
        val missionStartedAt = certification.missionStartedAt

        if (missionStartedAt == null) {
            _uiState.value = CameraUploadUiState(
                errorMessage = certification.errorMessage
            )
            return
        }

        val previous = pendingUpload

        val request = if (
            previous != null &&
            previous.uid == uid &&
            previous.uri == uri &&
            previous.missionStartedAt == missionStartedAt
        ) {
            previous
        } else {
            PendingUpload(
                uid = uid,
                uri = uri,
                missionStartedAt = missionStartedAt,
                recordId = repository.createRecordId()
            ).also {
                pendingUpload = it
            }
        }

        _uiState.value = CameraUploadUiState(isUploading = true)

        viewModelScope.launch {
            try {
                val photo = repository.upload(
                    uid = uid,
                    recordId = request.recordId,
                    uri = uri
                )

                val score = shownScore ?: scoreService.calculateOrNull(
                    context = context,
                    uid = uid,
                    photoUri = uri
                )

                check(auth.currentUser?.uid == uid) {
                    "The logged-in account has changed."
                }

                val submittedAtMillis = System.currentTimeMillis()

                // 업로드하는 사이에 날짜가 바뀌었거나 이미 인증을 마쳤으면 저장하지 않는다.
                val recheck = MissionStore.checkCertification(
                    context,
                    takenAtMillis,
                    submittedAtMillis
                )
                check(recheck.missionStartedAt == missionStartedAt) {
                    recheck.errorMessage ?: "The mission changed. Please retake the photo."
                }

                repository.saveRecord(
                    photo = photo,
                    takenAtMillis = takenAtMillis,
                    missionStartedAt = missionStartedAt,
                    score = score,
                    isPublic = isPublic,
                    isLate = recheck.isLate,
                    caption = cleanCaption
                )

                // 저장 중 계정이 바뀌었으면 이전 계정 결과를 표시하지 않는다.
                _uiState.value = if (auth.currentUser?.uid == uid) {
                    CameraUploadUiState(
                        savedCertification = SavedCertification(
                            photo = photo,
                            missionStartedAt = missionStartedAt,
                            submittedAtMillis = submittedAtMillis,
                            isLate = recheck.isLate
                        )
                    )
                } else {
                    CameraUploadUiState()
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(
                    "CameraUploadViewModel",
                    "Failed to save certification record",
                    exception
                )

                _uiState.value = if (auth.currentUser?.uid == uid) {
                    CameraUploadUiState(
                        errorMessage =
                            "Couldn't save: ${exception.message ?: "Please try again."}"
                    )
                } else {
                    CameraUploadUiState()
                }
            }
        }
    }

    fun reset() {
        if (_uiState.value.isUploading) return

        pendingUpload = null
        _uiState.value = CameraUploadUiState()
    }
}