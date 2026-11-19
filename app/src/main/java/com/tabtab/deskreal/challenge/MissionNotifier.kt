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

/** 정리 미션 알림을 만들고 보내는 곳. */
object MissionNotifier {

    /** 알림을 눌러서 앱이 열렸는지 MainActivity에서 확인할 때 쓰는 키 */
    const val EXTRA_OPEN_MISSION = "open_mission"

    private const val CHANNEL_ID = "mission"
    private const val NOTIFICATION_ID = 1001

    /** 앱 시작 시 한 번 호출. 여러 번 불러도 문제 없음. */
    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "정리 미션",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "무작위 시간에 도착하는 정리 미션 알림"
        }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

    /** 미션 알림 보내기. 알림을 누르면 미션 화면이 열린다. */
    fun showMissionNotification(context: Context) {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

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

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info) // TODO: 앱 전용 알림 아이콘으로 교체
            .setContentTitle("지금 책상을 정리할 시간!")
            .setContentText("5분 안에 정리하고 인증 사진을 찍어 주세요.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}