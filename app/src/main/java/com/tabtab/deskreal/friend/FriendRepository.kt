package com.tabtab.deskreal.friend

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.tabtab.deskreal.auth.await

/** 친구 한 명. users/{uid}/friends/{friendUid} 문서. */
data class Friend(
    val friendUid: String,
    /** 친구가 된 시점의 닉네임 복사본 */
    val nickname: String,
    val since: Long
)

/** 친구 요청 한 건. friendRequests/{fromUid_toUid} 문서. */
data class FriendRequest(
    val fromUid: String,
    val toUid: String,
    val fromNickname: String,
    val status: String,
    val createdAt: Long
)

/** 닉네임 검색 결과 */
data class UserSummary(
    val uid: String,
    val nickname: String
)

/** 친구 요청 상태 값 */
object RequestStatus {
    const val PENDING = "pending"
    const val ACCEPTED = "accepted"
    const val REJECTED = "rejected"
}

/** 친구 요청 보내기를 할 수 없을 때. message는 화면에 그대로 보여 준다. */
class FriendException(message: String) : Exception(message)

interface FriendRepository {
    /** 닉네임 앞부분으로 검색 (대소문자 구분 X). 나 자신은 뺀다. */
    suspend fun searchUsers(myUid: String, keyword: String): List<UserSummary>

    suspend fun getFriends(myUid: String): List<Friend>

    /** 나에게 온 대기 중인 요청 */
    suspend fun getReceivedRequests(myUid: String): List<FriendRequest>

    /** 내가 보낸 대기 중인 요청 */
    suspend fun getSentRequests(myUid: String): List<FriendRequest>

    /** 이미 친구이거나 상대가 먼저 요청을 보냈으면 FriendException */
    suspend fun sendRequest(myUid: String, myNickname: String, targetUid: String)

    /** 양쪽 friends 문서 생성 + 요청 accepted를 한 번에 처리 */
    suspend fun acceptRequest(request: FriendRequest, myNickname: String)

    suspend fun rejectRequest(request: FriendRequest)

    /** 양쪽 friends 문서를 한 번에 삭제 */
    suspend fun removeFriend(myUid: String, friendUid: String)
}

class FirestoreFriendRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : FriendRepository {

    private fun friendsOf(uid: String) = db.collection(USERS).document(uid).collection(FRIENDS)

    private fun requestDoc(fromUid: String, toUid: String) =
        db.collection(REQUESTS).document("${fromUid}_$toUid")

    override suspend fun searchUsers(myUid: String, keyword: String): List<UserSummary> {
        val q = keyword.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return db.collection(USERS)
            .orderBy("nicknameLower")
            .startAt(q)
            .endAt(q + "\uf8ff")
            .limit(SEARCH_LIMIT)
            .get()
            .await()
            .documents
            .filter { it.id != myUid }
            .map { UserSummary(uid = it.id, nickname = it.getString("nickname").orEmpty()) }
    }

    override suspend fun getFriends(myUid: String): List<Friend> =
        friendsOf(myUid).get().await().documents
            .map { doc ->
                Friend(
                    friendUid = doc.id,
                    nickname = doc.getString("nickname").orEmpty(),
                    since = doc.getLong("since") ?: 0L
                )
            }
            .sortedBy { it.nickname.lowercase() }

    override suspend fun getReceivedRequests(myUid: String): List<FriendRequest> =
        pendingRequests("toUid", myUid)

    override suspend fun getSentRequests(myUid: String): List<FriendRequest> =
        pendingRequests("fromUid", myUid)

    private suspend fun pendingRequests(field: String, uid: String): List<FriendRequest> =
        db.collection(REQUESTS)
            .whereEqualTo(field, uid)
            .whereEqualTo("status", RequestStatus.PENDING)
            .get()
            .await()
            .documents
            .map { it.toRequest() }
            .sortedByDescending { it.createdAt }

    override suspend fun sendRequest(myUid: String, myNickname: String, targetUid: String) {
        if (friendsOf(myUid).document(targetUid).get().await().exists()) {
            throw FriendException("You're already friends.")
        }
        val reverse = requestDoc(targetUid, myUid).get().await()
        if (reverse.exists() && reverse.getString("status") == RequestStatus.PENDING) {
            throw FriendException("They already sent you a request. Accept it under Received.")
        }
        // 거절됐거나 친구 삭제 후 다시 보내는 경우도 같은 문서를 덮어쓴다
        requestDoc(myUid, targetUid).set(
            hashMapOf(
                "fromUid" to myUid,
                "toUid" to targetUid,
                "fromNickname" to myNickname,
                "status" to RequestStatus.PENDING,
                "createdAt" to System.currentTimeMillis()
            )
        ).await()
    }

    override suspend fun acceptRequest(request: FriendRequest, myNickname: String) {
        val now = System.currentTimeMillis()
        val me = request.toUid
        val other = request.fromUid
        db.batch()
            .set(
                friendsOf(me).document(other),
                hashMapOf("friendUid" to other, "nickname" to request.fromNickname, "since" to now)
            )
            .set(
                friendsOf(other).document(me),
                hashMapOf("friendUid" to me, "nickname" to myNickname, "since" to now)
            )
            .update(requestDoc(other, me), "status", RequestStatus.ACCEPTED)
            .commit()
            .await()
    }

    override suspend fun rejectRequest(request: FriendRequest) {
        requestDoc(request.fromUid, request.toUid)
            .update("status", RequestStatus.REJECTED)
            .await()
    }

    override suspend fun removeFriend(myUid: String, friendUid: String) {
        db.batch()
            .delete(friendsOf(myUid).document(friendUid))
            .delete(friendsOf(friendUid).document(myUid))
            .commit()
            .await()
    }

    private fun DocumentSnapshot.toRequest() = FriendRequest(
        fromUid = getString("fromUid").orEmpty(),
        toUid = getString("toUid").orEmpty(),
        fromNickname = getString("fromNickname").orEmpty(),
        status = getString("status").orEmpty(),
        createdAt = getLong("createdAt") ?: 0L
    )

    private companion object {
        const val USERS = "users"
        const val FRIENDS = "friends"
        const val REQUESTS = "friendRequests"
        const val SEARCH_LIMIT = 20L
    }
}
