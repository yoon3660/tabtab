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

    /**
     * 닉네임 변경. 트랜잭션 하나로 새 닉네임 예약 + 이전 예약 해제 + users 수정을 한다.
     * 다른 사람이 이미 쓰는 닉네임이면 false.
     */
    suspend fun updateNickname(uid: String, oldNicknameLower: String, nickname: String): Boolean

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

    override suspend fun updateNickname(uid: String, oldNicknameLower: String, nickname: String): Boolean {
        val newLower = nickname.lowercase()
        val userRef = db.collection("users").document(uid)
        val newRef = db.collection(NICKNAMES).document(newLower)
        val oldRef = db.collection(NICKNAMES).document(oldNicknameLower)
        return db.runTransaction { tx ->
            // 대소문자만 바꾸는 경우는 예약 그대로
            if (newLower != oldNicknameLower) {
                val taken = tx.get(newRef)
                if (taken.exists() && taken.getString("uid") != uid) return@runTransaction false
                // 예약 문서가 없는 예전 계정도 있어서, 내 예약이 있을 때만 해제
                val old = tx.get(oldRef)
                tx.set(newRef, hashMapOf("uid" to uid))
                if (old.exists() && old.getString("uid") == uid) tx.delete(oldRef)
            }
            tx.update(userRef, mapOf("nickname" to nickname, "nicknameLower" to newLower))
            true
        }.await()
    }

    override suspend fun uploadReferencePhoto(uid: String, jpeg: ByteArray): String {
        val ref = storage.reference.child("photos/$uid/reference.jpg")
        val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
        ref.putBytes(jpeg, metadata).await()
        val url = ref.downloadUrl.await().toString()
        db.collection("users").document(uid).update("referencePhotoUrl", url).await()
        return url
    }

    private companion object {
        const val NICKNAMES = "nicknames"
    }
}
