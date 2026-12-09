package com.tabtab.deskreal.feed

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.tabtab.deskreal.auth.await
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
    val score: Int?
)

data class FriendFeedResult(
    val friendCount: Int,
    val posts: List<FriendFeedPost>
)

class FriendFeedRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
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

        val semaphore = Semaphore(4)
        val posts = friends.map { friend ->
            async {
                semaphore.withPermit {
                    val nickname = friend.getString("nickname")
                        ?.takeIf { it.isNotBlank() }
                        ?: "친구"

                    // 작성자 UID로 범위를 좁혀 친구의 기록만 조회한다.
                    db.collection("records")
                        .whereEqualTo("userId", friend.id)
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
                                userId = friend.id,
                                nickname = nickname,
                                takenAtMillis = takenAt,
                                photoUrl = record.getString("photoUrl"),
                                score = record.getLong("score")?.toInt()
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
    }
}
