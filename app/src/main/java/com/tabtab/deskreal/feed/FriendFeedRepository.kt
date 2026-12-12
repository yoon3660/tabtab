package com.tabtab.deskreal.feed

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.storage.FirebaseStorage
import com.tabtab.deskreal.auth.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class FriendFeedPost(
    val id: String,
    val userId: String,
    val nickname: String,
    val takenAtMillis: Long,
    val photoUrl: String?,
    val score: Int?,
    val caption: String? = null,
    val isLate: Boolean = false,
    /** 내 기록이면 true (받은 하트 확인용) */
    val isMine: Boolean = false
)

data class FriendFeedResult(
    val friendCount: Int,
    val posts: List<FriendFeedPost>
)

class FriendFeedRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val storage: FirebaseStorage = FirebaseStorage.getInstance()
) {
    /** 내 기록의 글만 바꾼다. 빈 글이면 글 없음(null)으로 저장한다. */
    suspend fun updateCaption(recordId: String, caption: String?) {
        require(recordId.isNotBlank())
        db.collection("records").document(recordId)
            .update("caption", caption)
            .await()
    }

    /**
     * 내 인증 기록을 지운다. 기록 문서를 먼저 지우고, 사진 파일은 이어서 지운다.
     * 문서가 지워지면 피드·캘린더에서 사라지므로, 사진 파일 삭제 실패는 오류로 올리지 않는다.
     * (하트 문서는 누른 사람만 지울 수 있어서 남는다. 기록이 없으면 아무도 읽지 못한다.)
     */
    suspend fun deleteRecord(uid: String, recordId: String) {
        require(uid.isNotBlank() && recordId.isNotBlank())
        db.collection("records").document(recordId).delete().await()

        for (fileName in PHOTO_FILE_NAMES) {
            try {
                storage.reference.child("photos/$uid/$recordId/$fileName").delete().await()
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                // 파일이 없거나(before.jpg는 보통 없음) 네트워크 문제. 기록은 이미 지워졌다.
            }
        }
    }

    suspend fun getFeed(uid: String): FriendFeedResult = coroutineScope {
        require(uid.isNotBlank())

        val friends = db.collection("users")
            .document(uid)
            .collection("friends")
            .get()
            .await()
            .documents
            .filter { it.id != uid }
            .distinctBy { it.id }

        // 친구 기록 + 내 공개 기록 (내가 받은 하트를 피드에서 확인)
        val authors = friends.map { friend ->
            val nickname = friend.getString("nickname")
                ?.takeIf { it.isNotBlank() }
                ?: "Friend"
            friend.id to nickname
        } + (uid to MY_NICKNAME)

        val semaphore = Semaphore(4)
        val posts = authors.map { (authorUid, nickname) ->
            async {
                semaphore.withPermit {

                    // 작성자 UID로 범위를 좁혀 친구의 공개 기록만 조회한다.
                    // isPublic 조건은 꼭 필요하다. 규칙은 필터가 아니라서 조건이 없으면 쿼리 전체가 거부된다.
                    // 색인: userId 오름차순, isPublic 오름차순, takenAtMillis 내림차순 (firestore.indexes.json)
                    db.collection("records")
                        .whereEqualTo("userId", authorUid)
                        .whereEqualTo("isPublic", true)
                        .orderBy("takenAtMillis", Query.Direction.DESCENDING)
                        .limit(FEED_LIMIT.toLong())
                        .get()
                        .await()
                        .documents
                        .mapNotNull { record ->
                            val takenAt = record.getLong("takenAtMillis")
                                ?: return@mapNotNull null

                            FriendFeedPost(
                                id = record.id,
                                userId = authorUid,
                                nickname = nickname,
                                takenAtMillis = takenAt,
                                photoUrl = record.getString("photoUrl"),
                                score = record.getLong("score")?.toInt(),
                                caption = record.getString("caption")
                                    ?.takeIf { it.isNotBlank() },
                                isLate = record.getBoolean("isLate") == true,
                                isMine = authorUid == uid
                            )
                        }
                }
            }
        }.awaitAll().flatten()

        FriendFeedResult(
            friendCount = friends.size,
            posts = posts.sortedWith(
                compareByDescending<FriendFeedPost> { it.takenAtMillis }
                    .thenByDescending { it.id }
            ).take(FEED_LIMIT)
        )
    }

    private companion object {
        const val FEED_LIMIT = 20
        const val MY_NICKNAME = "Me"
        val PHOTO_FILE_NAMES = listOf("after.jpg", "before.jpg")
    }
}