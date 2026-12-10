package com.tabtab.deskreal.calendar

import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.random.Random

/**
 * 인증 기록 한 건. 캘린더가 화면에 그릴 때 필요한 정보만 담았다.
 *
 * TODO: 공통 DB 필드가 합의되면 거기에 맞춰 수정 (지윤이 저장하는 인증 기록과 같은 데이터).
 */
data class CertificationRecord(
    val id: String,
    /** 인증 사진을 찍은 시각 (epoch millis) */
    val takenAtMillis: Long,
    /** Firebase Storage의 사진 주소. 아직 없으면 null */
    val photoUrl: String?,
    /** 정리 점수 0~100. 아직 계산 전이면 null */
    val score: Int?,
    /** 피드 캡션. 없으면 null */
    val caption: String? = null,
    /** 친구 피드 공개 여부 */
    val isPublic: Boolean = false,
    /** 미션 시작 5분 뒤에 찍은 기록 */
    val isLate: Boolean = false
) {
    val date: LocalDate
        get() = Instant.ofEpochMilli(takenAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()

    val time: LocalTime
        get() = Instant.ofEpochMilli(takenAtMillis).atZone(ZoneId.systemDefault()).toLocalTime()
}

/**
 * 캘린더가 인증 기록을 가져오는 통로.
 * 화면 코드는 이 인터페이스만 알고 있으므로, 나중에 Firestore 구현으로 바꿔 끼우면 된다.
 */
interface CertificationRepository {
    /** 해당 월의 내 인증 기록 목록 */
    suspend fun getRecords(month: YearMonth): List<CertificationRecord>
}

/** 화면 개발용 가짜 데이터. 같은 달은 항상 같은 결과가 나온다. */
class FakeCertificationRepository : CertificationRepository {

    override suspend fun getRecords(month: YearMonth): List<CertificationRecord> {
        delay(200L) // 네트워크에서 불러오는 것처럼 살짝 지연

        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val random = Random(month.year * 100 + month.monthValue)

        return (1..month.lengthOfMonth())
            .map { month.atDay(it) }
            .filter { !it.isAfter(today) && random.nextInt(100) < 65 }
            .map { date ->
                val time = LocalTime.of(random.nextInt(9, 21), random.nextInt(60))
                CertificationRecord(
                    id = "fake-$date",
                    takenAtMillis = date.atTime(time).atZone(zone).toInstant().toEpochMilli(),
                    photoUrl = null,
                    score = random.nextInt(40, 101)
                )
            }
    }
}