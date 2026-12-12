package com.tabtab.deskreal.friend

import android.util.Log
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.tabtab.deskreal.auth.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** 기록 하나의 하트 상태 */
data class LikeState(
    val count: Int = 0,
    val likedByMe: Boolean = false
)

/** 하트 누른 사람 */
data class Liker(
    val uid: String,
    val nickname: String
)

/**
 * 친구 기록 하트. records/{recordId}/likes/{uid} 문서 (docs/DB_SCHEMA.md 참고).
 * 친구의 공개 기록에만 누를 수 있다. 내 기록이나 비공개 기록이면 규칙에서 거부된다.
 */
interface LikeRepository {
    /** 하트 개수와 내가 눌렀는지 */
    suspend fun getLikeState(recordId: String, uid: String): LikeState

    /** 여러 기록을 한 번에 (피드용). 실패한 기록은 결과에 없다. */
    suspend fun getLikeStates(recordIds: List<String>, uid: String): Map<String, LikeState>

    /** 하트 개수만 (내 기록 확인용) */
    suspend fun getLikeCount(recordId: String): Int

    /** 하트 누른 사람 목록 (먼저 누른 순). 기록 주인이 내 기록에서 확인할 때 쓴다. */
    suspend fun getLikers(recordId: String): List<Liker>

    /** liked가 true면 누르기, false면 취소. 두 번 불러도 결과는 같다. */
    suspend fun setLiked(recordId: String, uid: String, liked: Boolean)
}

class FirebaseLikeRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : LikeRepository {

    private fun likes(recordId: String): CollectionReference =
        db.collection(RECORDS).document(recordId).collection(LIKES)

    override suspend fun getLikeState(recordId: String, uid: String): LikeState = coroutineScope {
        val count = async { likes(recordId).count().get(AggregateSource.SERVER).await().count }
        val mine = async { likes(recordId).document(uid).get().await().exists() }
        LikeState(count = count.await().toInt(), likedByMe = mine.await())
    }

    override suspend fun getLikeStates(
        recordIds: List<String>,
        uid: String
    ): Map<String, LikeState> = coroutineScope {
        val semaphore = Semaphore(MAX_CONCURRENT)
        recordIds.distinct().map { id ->
            async {
                semaphore.withPermit {
                    try {
                        id to getLikeState(id, uid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "하트 조회 실패: $id", e)
                        null
                    }
                }
            }
        }.awaitAll().filterNotNull().toMap()
    }

    override suspend fun getLikeCount(recordId: String): Int =
        likes(recordId).count().get(AggregateSource.SERVER).await().count.toInt()

    override suspend fun getLikers(recordId: String): List<Liker> = coroutineScope {
        val uids = likes(recordId)
            .orderBy("createdAt")
            .get()
            .await()
            .documents
            .map { it.id }

        val semaphore = Semaphore(MAX_CONCURRENT)
        uids.map { likerUid ->
            async {
                semaphore.withPermit {
                    // 닉네임은 지금 닉네임으로. 탈퇴 등으로 못 읽으면 기본 문구
                    val nickname = try {
                        db.collection(USERS).document(likerUid).get().await().getString("nickname")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "하트 누른 사람 닉네임 조회 실패: $likerUid", e)
                        null
                    }
                    Liker(likerUid, nickname?.takeIf { it.isNotBlank() } ?: UNKNOWN_NICKNAME)
                }
            }
        }.awaitAll()
    }

    override suspend fun setLiked(recordId: String, uid: String, liked: Boolean) {
        val ref = likes(recordId).document(uid)
        if (liked) {
            ref.set(mapOf("createdAt" to System.currentTimeMillis())).await()
        } else {
            ref.delete().await()
        }
    }

    private companion object {
        const val RECORDS = "records"
        const val LIKES = "likes"
        const val USERS = "users"
        const val UNKNOWN_NICKNAME = "Unknown"
        const val MAX_CONCURRENT = 4
        const val TAG = "LikeRepository"
    }
}
