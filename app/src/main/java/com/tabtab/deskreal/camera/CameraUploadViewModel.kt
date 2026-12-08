package com.tabtab.deskreal.camera

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tabtab.deskreal.challenge.MissionStatus
import com.tabtab.deskreal.challenge.MissionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.tabtab.deskreal.score.CertificationScoreService

data class SavedCertification(
    val photo: UploadedPhoto,
    val missionStartedAt: Long,
    val submittedAtMillis: Long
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

    fun upload(uri: Uri, takenAtMillis: Long) {
        if (_uiState.value.isUploading) return

        val uid = auth.currentUser?.uid

        if (uid == null) {
            _uiState.value = CameraUploadUiState(
                errorMessage = "로그인이 필요해요."
            )
            return
        }

        val mission = MissionStore.load(context)

        if (mission == null || mission.status != MissionStatus.RUNNING) {
            _uiState.value = CameraUploadUiState(
                errorMessage = "진행 중인 미션이 없어요. 테스트 알림을 먼저 보내 주세요."
            )
            return
        }

        if (
            takenAtMillis < mission.startedAt ||
            takenAtMillis >= mission.deadline
        ) {
            _uiState.value = CameraUploadUiState(
                errorMessage = "현재 미션 시간 안에 촬영한 사진이 필요해요. 다시 촬영해 주세요."
            )
            return
        }

        val previous = pendingUpload

        val request = if (
            previous != null &&
            previous.uid == uid &&
            previous.uri == uri &&
            previous.missionStartedAt == mission.startedAt
        ) {
            previous
        } else {
            PendingUpload(
                uid = uid,
                uri = uri,
                missionStartedAt = mission.startedAt,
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

                val score = scoreService.calculateOrNull(
                    context = context,
                    uid = uid,
                    photoUri = uri
                )

                check(auth.currentUser?.uid == uid) {
                    "로그인 계정이 변경됐어요."
                }

                val currentMission = MissionStore.load(context)
                val submittedAtMillis = System.currentTimeMillis()

                // 업로드가 끝난 뒤에도 같은 미션이고 시간이 남아 있어야 한다.
                check(
                    currentMission != null &&
                            currentMission.startedAt == mission.startedAt &&
                            currentMission.status == MissionStatus.RUNNING &&
                            submittedAtMillis < mission.deadline
                ) {
                    "인증 시간이 끝났거나 미션이 변경됐어요."
                }

                repository.saveRecord(
                    photo = photo,
                    takenAtMillis = takenAtMillis,
                    missionStartedAt = mission.startedAt,
                    score = score
                )

                // 저장 중 계정이 바뀌었으면 이전 계정 결과를 표시하지 않는다.
                _uiState.value = if (auth.currentUser?.uid == uid) {
                    CameraUploadUiState(
                        savedCertification = SavedCertification(
                            photo = photo,
                            missionStartedAt = mission.startedAt,
                            submittedAtMillis = submittedAtMillis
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
                    "인증 기록 저장 실패",
                    exception
                )

                _uiState.value = if (auth.currentUser?.uid == uid) {
                    CameraUploadUiState(
                        errorMessage =
                            "인증 저장 실패: ${exception.message ?: "다시 시도해 주세요."}"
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