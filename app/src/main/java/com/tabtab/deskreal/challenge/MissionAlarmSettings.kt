package com.tabtab.deskreal.challenge

import android.content.Context
import java.time.DayOfWeek
import java.time.ZonedDateTime
import kotlin.random.Random

/**
 * 무작위 미션 알림을 언제 받을지에 대한 사용자 설정.
 *
 * - [enabled]가 false면 알림을 보내지 않는다. 인증은 알림 없이도 하루 한 번, 언제든 할 수 있다.
 * - 알림은 [days]에 속한 요일의 [startMinute]~[endMinute] 사이 무작위 시각에 하루 한 번 온다.
 * - 시각은 하루 0시부터 지난 분(0~1440). 24:00은 1440이다.
 *
 * 기본값은 예전 동작(매일 09:00~21:00)과 같다.
 */
data class MissionAlarmSettings(
    val enabled: Boolean = true,
    val days: Set<DayOfWeek> = ALL_DAYS,
    val startMinute: Int = DEFAULT_START_MINUTE,
    val endMinute: Int = DEFAULT_END_MINUTE
) {
    /** 알림을 실제로 보낼 설정인지 (켜져 있고 요일이 하나 이상) */
    val isActive: Boolean get() = enabled && days.isNotEmpty()

    /** 요일을 비트로 저장한 값. 월요일이 가장 낮은 비트 */
    val daysMask: Int get() = days.fold(0) { mask, day -> mask or (1 shl (day.value - 1)) }

    /** 범위를 벗어난 값을 고친다. 시간대는 최소 10분. */
    fun sanitized(): MissionAlarmSettings {
        val start = startMinute.coerceIn(0, MINUTES_PER_DAY - MIN_WINDOW_MINUTES)
        val end = endMinute.coerceIn(start + MIN_WINDOW_MINUTES, MINUTES_PER_DAY)
        return copy(startMinute = start, endMinute = end)
    }

    /** "매일", "평일", "주말", "월·수·금" 같은 요일 표시 */
    fun daysLabel(): String = when {
        days.size == 7 -> "Every day"
        days == WEEKDAYS -> "Weekdays"
        days == WEEKEND -> "Weekends"
        days.isEmpty() -> "No days"
        else -> DayOfWeek.values().filter { it in days }.joinToString(", ") { it.koreanShort() }
    }

    /** "매일 09:00~21:00" */
    fun summary(): String = "${daysLabel()} ${formatMinute(startMinute)}–${formatMinute(endMinute)}"

    /**
     * 다음 알림 시각(epoch millis)을 무작위로 고른다.
     * 오늘 시간대가 아직 남아 있고 오늘이 선택한 요일이면 오늘 남은 시간 중에서,
     * 아니면(또는 [skipToday]가 true면) 선택한 요일 중 가장 가까운 날의 시간대에서 고른다.
     *
     * @param random from 이상 until 미만의 값을 돌려주는 함수 (테스트에서 바꿔 끼운다)
     */
    fun pickNextTime(
        now: ZonedDateTime,
        skipToday: Boolean,
        random: (from: Long, until: Long) -> Long = { from, until -> Random.nextLong(from, until) }
    ): Long {
        val window = sanitized()
        val zone = now.zone
        val today = now.toLocalDate()

        if (window.days.isNotEmpty()) {
            // 오늘부터 7일 뒤까지 보면 선택한 요일이 하루뿐이어도 반드시 한 번은 걸린다.
            for (offset in 0..7) {
                if (offset == 0 && skipToday) continue
                val date = today.plusDays(offset.toLong())
                if (date.dayOfWeek !in window.days) continue

                val dayStart = date.atStartOfDay(zone)
                val start = dayStart.plusMinutes(window.startMinute.toLong())
                val end = dayStart.plusMinutes(window.endMinute.toLong())
                val earliest = if (offset == 0) now.plusMinutes(1) else start
                val from = if (earliest.isAfter(start)) earliest else start
                if (from.isBefore(end)) {
                    return random(from.toInstant().toEpochMilli(), end.toInstant().toEpochMilli())
                }
            }
        }
        // 요일이 하나도 없는 경우. 호출하는 쪽에서 막지만 알람이 아예 안 잡히는 일은 없게 한다.
        return now.plusDays(1).toInstant().toEpochMilli()
    }

    companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val MIN_WINDOW_MINUTES = 10
        const val DEFAULT_START_MINUTE = 9 * 60
        const val DEFAULT_END_MINUTE = 21 * 60

        val ALL_DAYS: Set<DayOfWeek> = DayOfWeek.values().toSet()
        val WEEKDAYS: Set<DayOfWeek> = setOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
        )
        val WEEKEND: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        fun daysFromMask(mask: Int): Set<DayOfWeek> =
            DayOfWeek.values().filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()
    }
}

fun DayOfWeek.koreanShort(): String = when (this) {
    DayOfWeek.MONDAY -> "Mon"
    DayOfWeek.TUESDAY -> "Tue"
    DayOfWeek.WEDNESDAY -> "Wed"
    DayOfWeek.THURSDAY -> "Thu"
    DayOfWeek.FRIDAY -> "Fri"
    DayOfWeek.SATURDAY -> "Sat"
    DayOfWeek.SUNDAY -> "Sun"
}

/** 0~1440분을 "09:00"처럼. 1440은 "24:00" */
fun formatMinute(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

/**
 * 계정별 알림 설정을 기기에 저장한다.
 *
 * 서버(Firestore)에 두지 않는 이유: users 문서는 규칙상 닉네임·사진 주소만 바꿀 수 있고,
 * 알람 자체가 이 기기에서 울리기 때문이다. 다른 기기에서 로그인하면 기본값으로 시작한다.
 * 아직 저장한 적이 없는 계정은 기본값(매일 09:00~21:00, 켜짐)이다.
 */
object MissionAlarmSettingsStore {

    private const val PREFS = "mission_alarm_settings"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context, uid: String): MissionAlarmSettings {
        val p = prefs(context)
        val default = MissionAlarmSettings()
        return MissionAlarmSettings(
            enabled = p.getBoolean("${uid}_enabled", default.enabled),
            days = MissionAlarmSettings.daysFromMask(p.getInt("${uid}_days", default.daysMask)),
            startMinute = p.getInt("${uid}_start", default.startMinute),
            endMinute = p.getInt("${uid}_end", default.endMinute)
        ).sanitized()
    }

    fun save(context: Context, uid: String, settings: MissionAlarmSettings) {
        val s = settings.sanitized()
        prefs(context).edit()
            .putBoolean("${uid}_enabled", s.enabled)
            .putInt("${uid}_days", s.daysMask)
            .putInt("${uid}_start", s.startMinute)
            .putInt("${uid}_end", s.endMinute)
            .apply()
    }
}
