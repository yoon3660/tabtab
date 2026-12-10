package com.tabtab.deskreal.calendar

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.suspendCancellableCoroutine
import java.time.YearMonth
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Firestore의 records 컬렉션에서 내 인증 기록을 읽는다. 구조는 docs/DB_SCHEMA.md 기준.
 *
 * 복합 색인이 필요하다: records - userId 오름차순, takenAtMillis 오름차순.
 * 색인이 없으면 조회가 실패하고, Logcat에 색인을 만드는 링크가 찍힌다.
 */
class FirestoreCertificationRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : CertificationRepository {

    override suspend fun getRecords(month: YearMonth): List<CertificationRecord> {
        // 로그인하지 않았으면 보여 줄 기록이 없다
        val uid = auth.currentUser?.uid ?: return emptyList()

        val zone = ZoneId.systemDefault()
        val monthStart = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val nextMonthStart =
            month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

        return db.collection("records")
            .whereEqualTo("userId", uid)
            .whereGreaterThanOrEqualTo("takenAtMillis", monthStart)
            .whereLessThan("takenAtMillis", nextMonthStart)
            .orderBy("takenAtMillis")
            .get()
            .awaitResult()
            .documents
            .mapNotNull { doc ->
                // 촬영 시각이 없는 문서는 달력에 놓을 수 없으므로 건너뛴다
                val takenAt = doc.getLong("takenAtMillis") ?: return@mapNotNull null
                CertificationRecord(
                    id = doc.id,
                    takenAtMillis = takenAt,
                    photoUrl = doc.getString("photoUrl"),
                    score = doc.getLong("score")?.toInt(),
                    caption = doc.getString("caption")?.takeIf { it.isNotBlank() },
                    isPublic = doc.getBoolean("isPublic") == true,
                    isLate = doc.getBoolean("isLate") == true
                )
            }
    }
}

/**
 * Firebase Task를 코루틴에서 기다린다.
 * auth 패키지에 같은 역할의 await()가 병합되면 그걸로 바꿔도 된다.
 */
private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        val error = task.exception
        when {
            error != null -> cont.resumeWithException(error)
            task.isCanceled -> cont.cancel()
            else -> cont.resume(task.result)
        }
    }
}