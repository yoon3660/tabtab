package com.tabtab.deskreal.challenge

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.firebase.auth.FirebaseAuth
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

/**
 * 하루에 한 번, 정해진 시간대 안의 무작위 시각에 미션 알림을 예약한다.
 *
 * - 알림이 울리면 다음 날의 무작위 시각으로 다시 예약한다.
 * - 기기를 재부팅하면 예약이 사라지므로 BootReceiver에서 다시 예약한다.
 * - 정확한 시각 알람이 아니라서 몇 분 정도 늦게 울릴 수 있다 (별도 권한이 필요 없는 방식).
 */
object MissionScheduler {

    /** 알림이 올 수 있는 시간대: 09:00 ~ 21:00 */
    private const val START_HOUR = 9
    private const val END_HOUR = 21

    private const val PREFS = "mission_schedule"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_NEXT_AT = "next_at"
    private const val KEY_LAST_FIRED_DAY = "last_fired_day"

    private const val REQUEST_DAILY = 1
    private const val REQUEST_TEST = 2
    internal const val EXTRA_TEST = "is_test"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    /** 다음 알림 예정 시각(epoch millis). 예약이 없으면 null. */
    fun nextTriggerAt(context: Context): Long? {
        val next = prefs(context).getLong(KEY_NEXT_AT, 0L)
        return if (isEnabled(context) && next > 0L) next else null
    }

    fun enable(context: Context) {
        prefs(context).edit().putBoolean(KEY_ENABLED, true).apply()
        scheduleNext(context)
    }

    fun disable(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, false)
            .remove(KEY_NEXT_AT)
            .apply()
        alarmManager(context).cancel(alarmIntent(context, REQUEST_DAILY, isTest = false))
    }

    /**
     * 다른 계정으로 바뀌었을 때 호출한다.
     * 예약을 끄고, 이전 계정이 오늘 알림을 받았다는 이력도 지운다.
     * 이력이 남아 있으면 새 계정의 첫 알림이 내일로 밀린다.
     * (같은 계정이 다시 로그인한 경우에는 부르지 않는다)
     */
    fun resetForNewAccount(context: Context) {
        disable(context)
        prefs(context).edit().remove(KEY_LAST_FIRED_DAY).apply()
    }

    /**
     * 앱 시작 시와 재부팅 후에 호출. 켜져 있는데 예약이 없거나 지나갔으면 다시 잡는다.
     * 여러 번 불러도 알림이 중복되지 않는다.
     */
    fun ensureScheduled(context: Context) {
        if (!isEnabled(context)) return
        val next = prefs(context).getLong(KEY_NEXT_AT, 0L)
        if (next > System.currentTimeMillis()) {
            setAlarm(context, next, REQUEST_DAILY, isTest = false)
        } else {
            scheduleNext(context)
        }
    }

    /** 테스트용: delayMillis 뒤에 알림을 한 번 보낸다. 하루 한 번 예약에는 영향을 주지 않는다. */
    fun scheduleTest(context: Context, delayMillis: Long) {
        setAlarm(context, System.currentTimeMillis() + delayMillis, REQUEST_TEST, isTest = true)
    }

    /** 알람이 울렸을 때 MissionAlarmReceiver가 호출 */
    internal fun onDailyAlarmFired(context: Context) {
        prefs(context).edit()
            .putLong(KEY_LAST_FIRED_DAY, LocalDate.now().toEpochDay())
            .apply()
        if (isEnabled(context)) scheduleNext(context)
    }

    private fun scheduleNext(context: Context) {
        val now = ZonedDateTime.now(ZoneId.systemDefault())
        val firedToday =
            prefs(context).getLong(KEY_LAST_FIRED_DAY, -1L) == now.toLocalDate().toEpochDay()
        val next = pickNextTime(now, skipToday = firedToday)
        android.util.Log.d("MissionScheduler", "다음 알림 예정: ${java.time.Instant.ofEpochMilli(next).atZone(now.zone)}")

        prefs(context).edit().putLong(KEY_NEXT_AT, next).apply()
        setAlarm(context, next, REQUEST_DAILY, isTest = false)
    }

    /**
     * 오늘 시간대가 아직 남아 있으면 오늘 남은 시간 중에서,
     * 아니면(또는 오늘 이미 울렸으면) 내일 시간대에서 무작위 시각을 고른다.
     */
    private fun pickNextTime(now: ZonedDateTime, skipToday: Boolean): Long {
        val zone = now.zone
        val today = now.toLocalDate()

        if (!skipToday) {
            val windowStart = today.atTime(START_HOUR, 0).atZone(zone)
            val windowEnd = today.atTime(END_HOUR, 0).atZone(zone)
            val earliest = now.plusMinutes(1)
            val from = if (earliest.isAfter(windowStart)) earliest else windowStart
            if (from.isBefore(windowEnd)) {
                return Random.nextLong(
                    from.toInstant().toEpochMilli(),
                    windowEnd.toInstant().toEpochMilli()
                )
            }
        }

        val tomorrow = today.plusDays(1)
        return Random.nextLong(
            tomorrow.atTime(START_HOUR, 0).atZone(zone).toInstant().toEpochMilli(),
            tomorrow.atTime(END_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        )
    }

    private fun setAlarm(context: Context, triggerAt: Long, requestCode: Int, isTest: Boolean) {
        alarmManager(context).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            alarmIntent(context, requestCode, isTest)
        )
    }

    private fun alarmManager(context: Context) =
        context.getSystemService(AlarmManager::class.java)

    private fun alarmIntent(context: Context, requestCode: Int, isTest: Boolean): PendingIntent {
        val intent = Intent(context, MissionAlarmReceiver::class.java)
            .putExtra(EXTRA_TEST, isTest)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/** 예약한 시각이 되면 호출되어 미션 알림을 띄운다. */
class MissionAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // 로그아웃한 상태면 알림을 보내지 않고 예약도 끈다.
        if (FirebaseAuth.getInstance().currentUser == null) {
            MissionScheduler.disable(context)
            return
        }

        MissionNotifier.createChannel(context)
        MissionNotifier.showMissionNotification(context)

        if (!intent.getBooleanExtra(MissionScheduler.EXTRA_TEST, false)) {
            MissionScheduler.onDailyAlarmFired(context)
        }
    }
}

/** 재부팅하면 알람 예약이 지워지므로 다시 예약한다. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            MissionScheduler.ensureScheduled(context)
        }
    }
}