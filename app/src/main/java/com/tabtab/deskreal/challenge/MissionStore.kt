package com.tabtab.deskreal.challenge

import android.content.Context

/** 저장된 미션 한 건. 시각은 모두 epoch millis. */
data class MissionRecord(
    val startedAt: Long,
    val status: MissionStatus,
    /** 완료 또는 시간 초과된 시각. 진행 중이면 0. */
    val finishedAt: Long
) {
    val deadline: Long get() = startedAt + MISSION_DURATION_MILLIS
}

/**
 * 현재 미션 상태를 기기에 저장한다. 앱이 완전히 꺼졌다 켜져도 미션이 이어지게 하기 위한 것.
 *
 * TODO: 공통 DB 구조가 정해지면 완료된 미션은 Firestore 인증 기록으로도 저장.
 */
object MissionStore {

    private const val PREFS = "mission_state"
    private const val KEY_STARTED_AT = "started_at"
    private const val KEY_STATUS = "status"
    private const val KEY_FINISHED_AT = "finished_at"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 새 미션 시작. 이전 미션 기록은 덮어쓴다. */
    fun start(context: Context, startedAt: Long = System.currentTimeMillis()) {
        prefs(context).edit()
            .putLong(KEY_STARTED_AT, startedAt)
            .putString(KEY_STATUS, MissionStatus.RUNNING.name)
            .putLong(KEY_FINISHED_AT, 0L)
            .apply()
    }

    /**
     * 현재 미션을 읽는다. 없으면 null.
     * 진행 중인데 이미 제한 시간이 지났으면 시간 초과로 바꿔서 저장하고 돌려준다.
     */
    fun load(context: Context): MissionRecord? {
        val p = prefs(context)
        val startedAt = p.getLong(KEY_STARTED_AT, 0L)
        if (startedAt == 0L) return null

        val status = runCatching {
            MissionStatus.valueOf(p.getString(KEY_STATUS, null) ?: "")
        }.getOrNull() ?: return null

        val record = MissionRecord(startedAt, status, p.getLong(KEY_FINISHED_AT, 0L))

        if (record.status == MissionStatus.RUNNING &&
            System.currentTimeMillis() >= record.deadline
        ) {
            finish(context, MissionStatus.TIMED_OUT, record.deadline)
            return record.copy(status = MissionStatus.TIMED_OUT, finishedAt = record.deadline)
        }
        return record
    }

    /** 진행 중인 미션을 완료 또는 시간 초과로 끝낸다. */
    fun finish(context: Context, status: MissionStatus, finishedAt: Long) {
        prefs(context).edit()
            .putString(KEY_STATUS, status.name)
            .putLong(KEY_FINISHED_AT, finishedAt)
            .apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }
}