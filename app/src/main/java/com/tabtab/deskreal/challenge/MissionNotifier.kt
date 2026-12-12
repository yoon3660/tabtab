package com.tabtab.deskreal.challenge

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tabtab.deskreal.MainActivity
import com.tabtab.deskreal.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** 정리 미션 알림을 만들고 보내는 곳. */
object MissionNotifier {

    /** 알림을 눌러서 앱이 열렸는지 MainActivity에서 확인할 때 쓰는 키 */
    const val EXTRA_OPEN_MISSION = "open_mission"

    private const val CHANNEL_ID = "mission"

    private const val QUIET_CHANNEL_ID = "mission_quiet"

    internal var isAppInForeground = false

    private val _missionStarted = MutableSharedFlow<Long>(extraBufferCapacity = 1)

    /**
     * 알림이 도착해 미션이 시작될 때마다 시작 시각을 내보낸다.
     * 앱이 켜져 있을 때 화면을 바로 갱신하고 팝업을 띄우는 데 쓴다.
     */
    val missionStarted: SharedFlow<Long> = _missionStarted.asSharedFlow()
    private const val NOTIFICATION_ID = 1001

    /** 앱 시작 시 한 번 호출. 여러 번 불러도 문제 없음. */
    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)

        val missionChannel = NotificationChannel(
            CHANNEL_ID,
            "Desk certification",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Desk photo alerts that arrive at random times"
        }

        val quietChannel = NotificationChannel(
            QUIET_CHANNEL_ID,
            "Desk certification while using the app",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Desk certification alerts left quietly in the shade while you use the app"
        }

        manager.createNotificationChannels(listOf(missionChannel, quietChannel))
    }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * 미션 알림을 보내고, 그 순간부터 5분 미션을 시작한다.
     * 알림을 누르면 미션 화면이 열리고 남은 시간이 이어서 표시된다.
     *
     * 알림을 보냈으면 true. 아래 경우에는 알림도 미션도 시작하지 않고 false를 돌려준다.
     * - 알림 권한이 없을 때
     * - 오늘 이미 인증했을 때 (알림 전에 미리 인증한 경우 포함)
     */
    fun showMissionNotification(context: Context): Boolean {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        if (MissionStore.load(context)?.status == MissionStatus.COMPLETED) {
            return false
        }

        val startedAt = System.currentTimeMillis()
        MissionStore.start(context, startedAt)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_MISSION, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = if (isAppInForeground) QUIET_CHANNEL_ID else CHANNEL_ID
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Now, DeskReal!")
            .setContentText("Capture your desk within 5 minutes.")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            // 알림에 남은 시간을 카운트다운으로 표시
            .setWhen(startedAt + MISSION_DURATION_MILLIS)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            // 제한 시간이 지나면 알림이 자동으로 사라짐
            .setTimeoutAfter(MISSION_DURATION_MILLIS)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        _missionStarted.tryEmit(startedAt)
        return true
    }

    /** 미션을 완료했을 때 남아 있는 알림을 지운다. */
    fun cancelMissionNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}