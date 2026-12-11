package com.tabtab.deskreal.challenge

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.auth.FirebaseAuth
import com.tabtab.deskreal.auth.await
import kotlinx.coroutines.CancellationException

/** 무작위 미션 알림이 지금 어떤 상태인지 */
enum class MissionAlarmStatus {
    /** 아직 확인하지 못함 (확인 중이거나 네트워크 문제) */
    UNKNOWN,

    /** 로그인하지 않음. 알림을 보내지 않는다 */
    LOGGED_OUT,

    /** 기준 사진을 아직 등록하지 않음. 등록하기 전에는 알림을 보내지 않는다 */
    NO_REFERENCE_PHOTO,

    /** 기준 사진은 있지만 알림 권한이 없음 */
    NEEDS_NOTIFICATION_PERMISSION,

    /** 사용자가 무작위 알림을 끔 (또는 요일을 하나도 고르지 않음). 인증은 알림 없이도 할 수 있다 */
    TURNED_OFF,

    /** 정한 요일·시간대에 하루 한 번 무작위 알림이 예약돼 있음 */
    ENABLED
}

/**
 * 무작위 미션 알림을 계정 상태에 맞춰 자동으로 켜고 끈다.
 *
 * - 로그인했고 기준 사진을 등록했고 알림 권한이 있고 사용자가 끄지 않았으면 켠다.
 *   알림이 오는 요일과 시간대는 [MissionAlarmSettingsStore]의 계정별 설정을 따른다.
 * - 로그아웃했거나 기준 사진이 없거나 사용자가 껐으면 끈다.
 * - 다른 계정으로 로그인하면 이전 계정의 예약과 미션 상태를 지운다.
 */
object MissionAlarmGate {

    private const val TAG = "MissionAlarmGate"
    private const val PREFS = "mission_alarm_gate"
    private const val KEY_OWNER_UID = "owner_uid"

    /**
     * 지금 계정 상태를 확인해서 알림을 켜거나 끄고, 결과 상태를 돌려준다.
     * 로그인·로그아웃할 때, 기준 사진을 등록했을 때, 앱으로 돌아올 때 호출한다.
     * 여러 번 불러도 이미 잡힌 알림 시각은 바뀌지 않는다.
     *
     * @param uid 로그인한 사용자. 로그아웃 상태면 null
     */
    suspend fun sync(context: Context, uid: String?): MissionAlarmStatus {
        val app = context.applicationContext

        if (uid == null) {
            MissionScheduler.disable(app)
            MissionNotifier.cancelMissionNotification(app)
            return MissionAlarmStatus.LOGGED_OUT
        }

        // 이 기기에서 마지막으로 쓰던 계정과 다르면 이전 계정의 흔적을 지운다.
        // 같은 계정이 다시 로그인한 경우에는 오늘의 미션 상태(인증 완료 등)를 그대로 둔다.
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_OWNER_UID, null) != uid) {
            // 예약뿐 아니라 "오늘 알림을 받았다"는 이전 계정의 이력도 함께 지운다.
            MissionScheduler.resetForNewAccount(app)
            MissionStore.clear(app)
            MissionNotifier.cancelMissionNotification(app)
            prefs.edit().putString(KEY_OWNER_UID, uid).apply()
        }

        // 사용자가 끈 경우에는 네트워크를 확인할 필요 없이 바로 끈다.
        val settings = MissionAlarmSettingsStore.load(app, uid)
        if (!settings.isActive) {
            MissionScheduler.disable(app)
            return MissionAlarmStatus.TURNED_OFF
        }

        val hasReferencePhoto = try {
            !FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .get()
                .await()
                .getString("referencePhotoUrl")
                .isNullOrBlank()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (FirebaseAuth.getInstance().currentUser?.uid != uid) return MissionAlarmStatus.UNKNOWN
            // 확인하지 못했으면 지금 상태를 바꾸지 않는다.
            Log.w(TAG, "기준 사진 등록 여부 확인 실패", e)
            return if (MissionScheduler.isEnabled(app)) {
                MissionScheduler.ensureScheduled(app)
                MissionAlarmStatus.ENABLED
            } else {
                MissionAlarmStatus.UNKNOWN
            }
        }

        if (FirebaseAuth.getInstance().currentUser?.uid != uid) return MissionAlarmStatus.UNKNOWN

        if (!hasReferencePhoto) {
            MissionScheduler.disable(app)
            return MissionAlarmStatus.NO_REFERENCE_PHOTO
        }

        if (!MissionNotifier.hasPermission(app)) {
            MissionScheduler.disable(app)
            return MissionAlarmStatus.NEEDS_NOTIFICATION_PERMISSION
        }

        MissionScheduler.applySettings(app, settings)
        return MissionAlarmStatus.ENABLED
    }
}