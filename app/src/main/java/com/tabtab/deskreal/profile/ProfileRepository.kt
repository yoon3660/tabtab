package com.tabtab.deskreal.profile

import com.google.firebase.firestore.FirebaseFirestore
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
}

class FirestoreProfileRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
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
}
