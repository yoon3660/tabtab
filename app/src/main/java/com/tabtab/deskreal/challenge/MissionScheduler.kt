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

/**
 * 하루에 한 번, 사용자가 정한 요일과 시간대 안의 무작위 시각에 미션 알림을 예약한다.
 * 요일과 시간대는 [MissionAlarmSettings]이고, 설정이 없으면 매일 09:00~21:00이다.
 *
 * - 알림이 울리면 다음 알림일의 무작위 시각으로 다시 예약한다.
 * - 기기를 재부팅하면 예약이 사라지므로 BootReceiver에서 다시 예약한다.
 * - 정확한 시각 알람이 아니라서 몇 분 정도 늦게 울릴 수 있다 (별도 권한이 필요 없는 방식).
 */
object MissionScheduler {

    private const val PREFS = "mission_schedule"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_NEXT_AT = "next_at"
    private const val KEY_LAST_FIRED_DAY = "last_fired_day"

    // 지금 예약에 쓰는 요일·시간대. 계정을 몰라도 알람을 다시 잡을 수 있도록 여기에도 복사해 둔다.
    private const val KEY_DAYS = "window_days"
    private const val KEY_START = "window_start"
    private const val KEY_END = "window_end"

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

    /**
     * 사용자 설정대로 알림을 켜거나 끈다. 여러 번 불러도 알림이 중복되지 않는다.
     * - 꺼져 있거나 요일이 없으면 예약을 지운다.
     * - 요일·시간대가 바뀌었으면 새 설정으로 다음 알림 시각을 다시 고른다.
     * - 그대로면 이미 잡힌 시각을 유지한다.
     */
    fun applySettings(context: Context, settings: MissionAlarmSettings) {
        val wanted = settings.sanitized()
        if (!wanted.isActive) {
            disable(context)
            return
        }
        val changed = readWindow(context) != wanted
        writeWindow(context, wanted)
        if (isEnabled(context) && !changed) ensureScheduled(context) else enable(context)
    }

    private fun readWindow(context: Context): MissionAlarmSettings {
        val p = prefs(context)
        val default = MissionAlarmSettings()
        return MissionAlarmSettings(
            enabled = true,
            days = MissionAlarmSettings.daysFromMask(p.getInt(KEY_DAYS, default.daysMask)),
            startMinute = p.getInt(KEY_START, default.startMinute),
            endMinute = p.getInt(KEY_END, default.endMinute)
        ).sanitized()
    }

    private fun writeWindow(context: Context, window: MissionAlarmSettings) {
        prefs(context).edit()
            .putInt(KEY_DAYS, window.daysMask)
            .putInt(KEY_START, window.startMinute)
            .putInt(KEY_END, window.endMinute)
            .apply()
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
        val next = readWindow(context).pickNextTime(now, skipToday = firedToday)
        android.util.Log.d("MissionScheduler", "다음 알림 예정: ${java.time.Instant.ofEpochMilli(next).atZone(now.zone)}")

        prefs(context).edit().putLong(KEY_NEXT_AT, next).apply()
        setAlarm(context, next, REQUEST_DAILY, isTest = false)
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