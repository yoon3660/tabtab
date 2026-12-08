package com.tabtab.deskreal.auth

import android.util.Log
import android.util.Patterns
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 로그인·회원가입 실패. message는 화면에 그대로 보여 줄 문구. */
class AuthException(message: String) : Exception(message)

/** 로그인·회원가입 처리. 실패하면 AuthException을 던진다. */
interface AuthRepository {
    /** 로그인한 사용자의 uid. 로그인 안 했으면 null */
    val currentUid: String?

    /** 계정을 만들고 users/{uid} 문서를 저장한다. 성공하면 로그인된 상태가 되고 uid를 돌려준다. */
    suspend fun signUp(email: String, password: String, nickname: String): String

    /** 같은 닉네임(대소문자 무시)이 이미 예약돼 있는지. 로그인한 상태에서 호출해야 한다. */
    suspend fun isNicknameTaken(nickname: String): Boolean

    /**
     * users/{uid} 문서가 있는지 서버에 확인한다. 가입 도중 앱이 꺼지면 계정만 있고 문서가 없을 수 있다.
     * 오프라인이면 예외를 던진다 (캐시의 "없음"은 오래된 값일 수 있어서 믿지 않음).
     */
    suspend fun hasProfile(uid: String): Boolean

    /** 로그인한 계정에 프로필이 없을 때 닉네임을 받아서 가입을 마무리한다. uid를 돌려준다. */
    suspend fun completeProfile(nickname: String): String

    /** 성공하면 uid를 돌려준다. */
    suspend fun login(email: String, password: String): String

    fun logout()
}

class FirebaseAuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : AuthRepository {

    override val currentUid: String?
        get() = auth.currentUser?.uid

    /**
     * 닉네임 확인은 로그인한 상태에서만 가능해서 계정을 먼저 만든다.
     * 그다음 트랜잭션으로 닉네임 예약(nicknames)과 프로필 저장(users)을 한 번에 하고,
     * 닉네임이 이미 있거나 저장에 실패하면 만든 계정을 지운다.
     */
    override suspend fun signUp(email: String, password: String, nickname: String): String {
        val trimmedEmail = email.trim()
        val trimmedNickname = nickname.trim()
        checkEmail(trimmedEmail)
        if (password.length < 6) throw AuthException(MSG_SHORT_PASSWORD)
        if (trimmedNickname.isEmpty()) throw AuthException(MSG_EMPTY_NICKNAME)
        if (!NicknameRule.isValid(trimmedNickname)) throw AuthException(NicknameRule.MESSAGE)

        val user = try {
            auth.createUserWithEmailAndPassword(trimmedEmail, password).await().user
        } catch (e: Exception) {
            throw e.toAuthException(MSG_SIGN_UP_FAILED)
        } ?: throw AuthException(MSG_SIGN_UP_FAILED)

        try {
            if (!createProfile(user.uid, trimmedEmail, trimmedNickname)) {
                throw AuthException(MSG_NICKNAME_TAKEN)
            }
        } catch (e: Exception) {
            // 반쯤 만들어진 계정이 남지 않게 지운다
            withContext(NonCancellable) { runCatching { user.delete().await() } }
            auth.signOut()
            throw e.toAuthException(MSG_SIGN_UP_FAILED)
        }
        return user.uid
    }

    override suspend fun hasProfile(uid: String): Boolean =
        db.collection(USERS).document(uid).get(Source.SERVER).await().exists()

    override suspend fun completeProfile(nickname: String): String {
        val user = auth.currentUser ?: throw AuthException(MSG_SAVE_FAILED)
        val trimmedNickname = nickname.trim()
        if (trimmedNickname.isEmpty()) throw AuthException(MSG_EMPTY_NICKNAME)
        if (!NicknameRule.isValid(trimmedNickname)) throw AuthException(NicknameRule.MESSAGE)

        val saved = try {
            createProfile(user.uid, user.email.orEmpty(), trimmedNickname)
        } catch (e: Exception) {
            throw e.toAuthException(MSG_SAVE_FAILED)
        }
        if (!saved) throw AuthException(MSG_NICKNAME_TAKEN)
        return user.uid
    }

    /**
     * 닉네임 예약과 프로필 저장을 한 트랜잭션으로 처리한다.
     * 동시에 같은 닉네임으로 가입해도 한 명만 성공한다. 닉네임이 이미 있으면 false.
     */
    private suspend fun createProfile(uid: String, email: String, nickname: String): Boolean {
        val lower = nickname.lowercase()
        val nicknameRef = db.collection(NICKNAMES).document(lower)
        val userRef = db.collection(USERS).document(uid)
        return db.runTransaction { tx ->
            if (tx.get(nicknameRef).exists()) return@runTransaction false
            tx.set(nicknameRef, hashMapOf("uid" to uid))
            tx.set(
                userRef,
                hashMapOf(
                    "email" to email,
                    "nickname" to nickname,
                    "nicknameLower" to lower,
                    "profileImageUrl" to null,
                    "referencePhotoUrl" to null,
                    "createdAt" to System.currentTimeMillis()
                )
            )
            true
        }.await()
    }

    override suspend fun isNicknameTaken(nickname: String): Boolean {
        val trimmed = nickname.trim()
        // 규칙에 안 맞는 닉네임은 예약될 수 없으니 확인할 필요 없음 (문서 ID로도 못 씀)
        if (!NicknameRule.isValid(trimmed)) return false
        return db.collection(NICKNAMES).document(trimmed.lowercase()).get().await().exists()
    }

    override suspend fun login(email: String, password: String): String {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || password.isEmpty()) throw AuthException(MSG_EMPTY_LOGIN)
        checkEmail(trimmedEmail)

        val user = try {
            auth.signInWithEmailAndPassword(trimmedEmail, password).await().user
        } catch (e: Exception) {
            throw e.toAuthException(MSG_LOGIN_FAILED)
        } ?: throw AuthException(MSG_LOGIN_FAILED)
        return user.uid
    }

    override fun logout() {
        auth.signOut()
    }

    private fun checkEmail(email: String) {
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            throw AuthException(MSG_INVALID_EMAIL)
        }
    }

    /** Firebase 예외를 화면용 문구로 바꾼다. 취소는 그대로 둔다. 원래 예외는 로그로 남긴다. */
    private fun Exception.toAuthException(fallback: String): Exception {
        if (this is AuthException || this is CancellationException) return this
        Log.w(TAG, "인증 처리 실패", this)
        return toMessage(fallback)
    }

    private fun Exception.toMessage(fallback: String): AuthException = when (this) {
        is FirebaseAuthUserCollisionException -> AuthException(MSG_EMAIL_IN_USE)
        is FirebaseAuthWeakPasswordException -> AuthException(MSG_SHORT_PASSWORD)
        // 로그인에서는 이메일·비밀번호가 틀린 경우, 가입에서는 이메일 형식이 틀린 경우
        is FirebaseAuthInvalidCredentialsException ->
            AuthException(if (fallback == MSG_LOGIN_FAILED) MSG_LOGIN_FAILED else MSG_INVALID_EMAIL)
        is FirebaseAuthInvalidUserException -> AuthException(MSG_LOGIN_FAILED)
        is FirebaseNetworkException -> AuthException(MSG_NETWORK)
        is FirebaseTooManyRequestsException -> AuthException(MSG_TOO_MANY)
        else -> AuthException(fallback)
    }

    private companion object {
        const val TAG = "AuthRepository"
        const val USERS = "users"
        const val NICKNAMES = "nicknames"

        const val MSG_INVALID_EMAIL = "이메일 형식이 올바르지 않습니다."
        const val MSG_SHORT_PASSWORD = "비밀번호는 6자 이상이어야 합니다."
        const val MSG_EMAIL_IN_USE = "이미 가입된 이메일입니다."
        const val MSG_EMPTY_NICKNAME = "닉네임을 입력해 주세요."
        const val MSG_NICKNAME_TAKEN = "이미 사용 중인 닉네임입니다."
        const val MSG_EMPTY_LOGIN = "이메일과 비밀번호를 입력해 주세요."
        const val MSG_LOGIN_FAILED = "이메일 또는 비밀번호가 맞지 않습니다."
        const val MSG_NETWORK = "인터넷 연결을 확인해 주세요."
        const val MSG_TOO_MANY = "시도가 너무 많습니다. 잠시 후 다시 시도해 주세요."
        const val MSG_SIGN_UP_FAILED = "회원가입에 실패했습니다. 잠시 후 다시 시도해 주세요."
        const val MSG_SAVE_FAILED = "프로필을 저장하지 못했습니다. 잠시 후 다시 시도해 주세요."
    }
}

/** Firebase Task를 코루틴에서 기다린다. */
private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        val error = task.exception
        when {
            error != null -> cont.resumeWithException(error)
            task.isCanceled -> cont.cancel()
            else -> cont.resume(task.result)
        }
    }
}
