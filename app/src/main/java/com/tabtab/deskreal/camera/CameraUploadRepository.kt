package com.tabtab.deskreal.camera

import android.net.Uri
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.tabtab.deskreal.auth.await
import kotlinx.coroutines.CancellationException

data class UploadedPhoto(
    val userId: String,
    val recordId: String,
    val photoUrl: String,
    val localUri: Uri
)

class CameraUploadRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val storage: FirebaseStorage = FirebaseStorage.getInstance()
) {
    // ID만 미리 만든다. Firestore 문서는 아직 저장하지 않는다.
    fun createRecordId(): String {
        return db.collection("records").document().id
    }

    suspend fun upload(
        uid: String,
        recordId: String,
        uri: Uri
    ): UploadedPhoto {
        val reference = storage.reference
            .child("photos/$uid/$recordId/after.jpg")

        val metadata = StorageMetadata.Builder()
            .setContentType("image/jpeg")
            .build()

        val uploadTask = reference.putFile(uri, metadata)

        try {
            uploadTask.await()
            val url = reference.downloadUrl.await().toString()

            return UploadedPhoto(
                userId = uid,
                recordId = recordId,
                photoUrl = url,
                localUri = uri
            )
        } catch (exception: CancellationException) {
            uploadTask.cancel()
            throw exception
        }
    }

    suspend fun saveRecord(
        photo: UploadedPhoto,
        takenAtMillis: Long,
        missionStartedAt: Long,
        score: Int? = null,
        isPublic: Boolean = false,
        isLate: Boolean = false,
        caption: String? = null
    ) {
        // 필드는 docs/DB_SCHEMA.md 기준. isPublic·isLate·caption은 #19의 규칙이 배포돼 있어야 저장된다.
        val data = mapOf<String, Any?>(
            "userId" to photo.userId,
            "takenAtMillis" to takenAtMillis,
            "photoUrl" to photo.photoUrl,
            "beforePhotoUrl" to null,
            "score" to score,
            "missionStartedAt" to missionStartedAt,
            "isPublic" to isPublic,
            "isLate" to isLate,
            "caption" to caption
        )

        db.collection("records")
            .document(photo.recordId)
            .set(data)
            .await()
    }
}