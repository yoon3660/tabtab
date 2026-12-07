package com.tabtab.deskreal.profile

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.tabtab.deskreal.auth.await

/** users/{uid} 문서 한 건. 필드는 docs/DB_SCHEMA.md 기준. */
data class UserProfile(
    val email: String = "",
    val nickname: String = "",
    val nicknameLower: String = "",
    val profileImageUrl: String? = null,
    val referencePhotoUrl: String? = null,
    val createdAt: Long = 0L
)

interface ProfileRepository {
    /** 사용자 프로필. 문서가 없으면 null */
    suspend fun getProfile(uid: String): UserProfile?

    /** 닉네임 변경. nicknameLower도 같이 바꾼다. 중복 확인은 호출하는 쪽에서 한다. */
    suspend fun updateNickname(uid: String, nickname: String)

    /** 기준 사진을 photos/{uid}/reference.jpg에 올리고 referencePhotoUrl을 갱신한다. 새 주소를 돌려준다. */
    suspend fun uploadReferencePhoto(uid: String, jpeg: ByteArray): String
}

class FirestoreProfileRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val storage: FirebaseStorage = FirebaseStorage.getInstance()
) : ProfileRepository {

    override suspend fun getProfile(uid: String): UserProfile? {
        val doc = db.collection("users").document(uid).get().await()
        if (!doc.exists()) return null
        return UserProfile(
            email = doc.getString("email").orEmpty(),
            nickname = doc.getString("nickname").orEmpty(),
            nicknameLower = doc.getString("nicknameLower").orEmpty(),
            profileImageUrl = doc.getString("profileImageUrl"),
            referencePhotoUrl = doc.getString("referencePhotoUrl"),
            createdAt = doc.getLong("createdAt") ?: 0L
        )
    }

    override suspend fun updateNickname(uid: String, nickname: String) {
        db.collection("users").document(uid)
            .update(
                mapOf(
                    "nickname" to nickname,
                    "nicknameLower" to nickname.lowercase()
                )
            )
            .await()
    }

    override suspend fun uploadReferencePhoto(uid: String, jpeg: ByteArray): String {
        val ref = storage.reference.child("photos/$uid/reference.jpg")
        val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
        ref.putBytes(jpeg, metadata).await()
        val url = ref.downloadUrl.await().toString()
        db.collection("users").document(uid).update("referencePhotoUrl", url).await()
        return url
    }
}
