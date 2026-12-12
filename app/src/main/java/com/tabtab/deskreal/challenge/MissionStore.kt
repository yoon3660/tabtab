package com.tabtab.deskreal.challenge

import android.content.Context
import java.time.Instant
import java.time.ZoneId

/** 저장된 오늘의 미션 한 건. 시각은 모두 epoch millis. */
data class MissionRecord(
    /** 알림이 온 시각. 알림 전에 미리 인증했으면 그 사진을 찍은 시각. */
    val startedAt: Long,
    val status: MissionStatus,
    /** 인증을 마친 시각 또는 5분이 지난 시각. 진행 중이면 0. */
    val finishedAt: Long,
    /** 5분이 지난 뒤에 인증했는지 (status가 COMPLETED일 때만 의미 있음) */
    val completedLate: Boolean = false
) {
    val deadline: Long get() = startedAt + MISSION_DURATION_MILLIS
}

/** 지금 찍은 사진을 오늘의 인증으로 낼 수 있는지 확인한 결과. */
data class CertificationCheck(
    /** 낼 수 있으면 인증 기록(missionStartedAt)에 넣을 값, 낼 수 없으면 null */
    val missionStartedAt: Long?,
    /** 미션 시작 5분 뒤 이후에 찍었는지 (DB 문서의 isLate와 같은 계산) */
    val isLate: Boolean,
    /** 낼 수 없을 때 사용자에게 보여 줄 문구 */
    val errorMessage: String?
)

/**
 * 오늘의 미션 상태를 기기에 저장한다. 앱이 완전히 꺼졌다 켜져도 상태가 이어진다.
 *
 * 하루의 기준은 한국 시간이다. 날짜가 바뀌면 어제의 미션은 사라지고 "알림 전" 상태로 돌아간다.
 *
 * 인증할 수 있는 때:
 * - 알림 전(저장된 미션 없음): 언제든 가능. 사진을 찍은 시각을 미션 시작 시각으로 기록한다.
 * - 알림 후 5분 안(RUNNING): 제시간 인증.
 * - 5분이 지난 뒤(TIMED_OUT): 오늘 안에는 늦게 인증으로 가능.
 * - 오늘 이미 인증함(COMPLETED): 불가.
 */
object MissionStore {

    private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

    private const val PREFS = "mission_state"
    private const val KEY_STARTED_AT = "started_at"
    private const val KEY_STATUS = "status"
    private const val KEY_FINISHED_AT = "finished_at"
    private const val KEY_COMPLETED_LATE = "completed_late"
    /** 오늘 알림이 실제로 왔는지. 알림 전에 미리 인증한 경우는 false */
    private const val KEY_ALERTED = "alerted"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun dayOf(millis: Long): Long =
        Instant.ofEpochMilli(millis).atZone(KOREA).toLocalDate().toEpochDay()

    /** millis가 한국 시간으로 오늘인지 */
    fun isToday(millis: Long, now: Long = System.currentTimeMillis()): Boolean =
        dayOf(millis) == dayOf(now)

    /** 한국 시간으로 다음 날 0시까지 남은 시간 */
    fun millisUntilNextDay(now: Long = System.currentTimeMillis()): Long {
        val nextDayStart = Instant.ofEpochMilli(now).atZone(KOREA).toLocalDate()
            .plusDays(1).atStartOfDay(KOREA).toInstant().toEpochMilli()
        return (nextDayStart - now).coerceAtLeast(0L)
    }

    /** 알림이 와서 새 미션 시작. 이전 미션 기록은 덮어쓴다. */
    fun start(context: Context, startedAt: Long = System.currentTimeMillis()) {
        prefs(context).edit()
            .putLong(KEY_STARTED_AT, startedAt)
            .putString(KEY_STATUS, MissionStatus.RUNNING.name)
            .putLong(KEY_FINISHED_AT, 0L)
            .putBoolean(KEY_COMPLETED_LATE, false)
            .putBoolean(KEY_ALERTED, true)
            .apply()
    }

    /**
     * 오늘의 미션을 읽는다. 오늘 알림이 아직 안 왔고 인증도 안 했으면 null.
     * - 어제 미션은 지우고 null을 돌려준다.
     * - 진행 중인데 5분이 지났으면 TIMED_OUT으로 바꿔서 저장하고 돌려준다.
     */
    fun load(context: Context): MissionRecord? {
        val p = prefs(context)
        val startedAt = p.getLong(KEY_STARTED_AT, 0L)
        if (startedAt == 0L) return null

        if (!isToday(startedAt)) {
            clear(context)
            return null
        }

        val status = runCatching {
            MissionStatus.valueOf(p.getString(KEY_STATUS, null) ?: "")
        }.getOrNull() ?: return null

        val record = MissionRecord(
            startedAt = startedAt,
            status = status,
            finishedAt = p.getLong(KEY_FINISHED_AT, 0L),
            completedLate = p.getBoolean(KEY_COMPLETED_LATE, false)
        )

        if (record.status == MissionStatus.RUNNING &&
            System.currentTimeMillis() >= record.deadline
        ) {
            finish(context, MissionStatus.TIMED_OUT, record.deadline)
            return record.copy(status = MissionStatus.TIMED_OUT, finishedAt = record.deadline)
        }
        return record
    }

    /**
     * takenAtMillis에 찍은 사진을 지금 오늘의 인증으로 낼 수 있는지 확인한다.
     * 사진을 올리기 전과 기록을 저장하기 직전에 호출한다.
     */
    fun checkCertification(
        context: Context,
        takenAtMillis: Long,
        now: Long = System.currentTimeMillis()
    ): CertificationCheck {
        if (!isToday(takenAtMillis, now)) {
            return CertificationCheck(
                missionStartedAt = null,
                isLate = false,
                errorMessage = "The date has changed, so this photo can't be submitted. Please retake it."
            )
        }

        val mission = load(context)
        if (mission?.status == MissionStatus.COMPLETED) {
            return CertificationCheck(
                missionStartedAt = null,
                isLate = false,
                errorMessage = "You've already certified today."
            )
        }

        // 알림 전이거나 알림이 오기 전에 찍은 사진이면, 찍은 시각을 미션 시작 시각으로 쓴다.
        // (기록의 takenAtMillis는 missionStartedAt보다 빠를 수 없다)
        val missionStartedAt =
            if (mission == null || takenAtMillis < mission.startedAt) takenAtMillis
            else mission.startedAt

        return CertificationCheck(
            missionStartedAt = missionStartedAt,
            isLate = takenAtMillis - missionStartedAt >= MISSION_DURATION_MILLIS,
            errorMessage = null
        )
    }

    /** 오늘 인증을 마쳤다고 저장한다. 알림 전에 미리 인증한 경우에도 호출한다. */
    fun complete(context: Context, missionStartedAt: Long, finishedAt: Long, isLate: Boolean) {
        val startedAt = load(context)?.startedAt ?: missionStartedAt
        prefs(context).edit()
            .putLong(KEY_STARTED_AT, startedAt)
            .putString(KEY_STATUS, MissionStatus.COMPLETED.name)
            .putLong(KEY_FINISHED_AT, finishedAt)
            .putBoolean(KEY_COMPLETED_LATE, isLate)
            .apply()
    }

    /** 진행 중인 미션의 상태만 바꾼다 (5분이 지났을 때). */
    fun finish(context: Context, status: MissionStatus, finishedAt: Long) {
        prefs(context).edit()
            .putString(KEY_STATUS, status.name)
            .putLong(KEY_FINISHED_AT, finishedAt)
            .apply()
    }

    /**
     * 오늘의 인증 기록을 삭제했을 때 호출한다. 인증 전 상태로 되돌려 다시 인증할 수 있게 한다.
     * - 알림이 왔던 날: 알림 시각은 그대로 둔다. 5분 안이면 타이머가 이어지고, 지났으면 늦게 인증이 된다.
     * - 알림 전에 미리 인증했던 날: "알림 전" 상태로 돌아간다. 오늘 알림이 아직 안 왔으면 나중에 온다.
     */
    fun reopen(context: Context, now: Long = System.currentTimeMillis()) {
        val mission = load(context) ?: return
        if (mission.status != MissionStatus.COMPLETED) return

        if (!prefs(context).getBoolean(KEY_ALERTED, false)) {
            clear(context)
            return
        }

        val stillRunning = now < mission.deadline
        prefs(context).edit()
            .putString(
                KEY_STATUS,
                (if (stillRunning) MissionStatus.RUNNING else MissionStatus.TIMED_OUT).name
            )
            .putLong(KEY_FINISHED_AT, if (stillRunning) 0L else mission.deadline)
            .putBoolean(KEY_COMPLETED_LATE, false)
            .apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }
}