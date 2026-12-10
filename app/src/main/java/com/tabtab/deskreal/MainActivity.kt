package com.tabtab.deskreal

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import com.tabtab.deskreal.auth.AuthViewModel
import com.tabtab.deskreal.auth.CompleteProfileScreen
import com.tabtab.deskreal.auth.LoginScreen
import com.tabtab.deskreal.auth.SignUpScreen
import com.tabtab.deskreal.calendar.CalendarScreen
import com.tabtab.deskreal.calendar.CalendarViewModel
import com.tabtab.deskreal.camera.CameraScreen
import com.tabtab.deskreal.camera.CameraUploadViewModel
import com.tabtab.deskreal.challenge.ChallengeTestScreen
import com.tabtab.deskreal.challenge.MissionAlarmGate
import com.tabtab.deskreal.challenge.MissionAlarmStatus
import com.tabtab.deskreal.challenge.MissionArrivedDialog
import com.tabtab.deskreal.challenge.MissionNotifier
import com.tabtab.deskreal.challenge.MissionScheduler
import com.tabtab.deskreal.challenge.MissionScreen
import com.tabtab.deskreal.challenge.MissionStatus
import com.tabtab.deskreal.challenge.MissionViewModel
import com.tabtab.deskreal.feed.FriendFeedScreen
import com.tabtab.deskreal.feed.FriendFeedViewModel
import com.tabtab.deskreal.friend.FriendScreen
import com.tabtab.deskreal.friend.FriendViewModel
import com.tabtab.deskreal.profile.ProfileScreen
import com.tabtab.deskreal.profile.ProfileViewModel
import com.tabtab.deskreal.score.ScoreTestScreen
import com.tabtab.deskreal.ui.theme.DeskRealTheme

class MainActivity : ComponentActivity() {

    private val missionViewModel: MissionViewModel by viewModels()
    private val calendarViewModel: CalendarViewModel by viewModels()
    private val authViewModel: AuthViewModel by viewModels()
    private val profileViewModel: ProfileViewModel by viewModels()
    private val friendViewModel: FriendViewModel by viewModels()
    private val friendFeedViewModel: FriendFeedViewModel by viewModels()
    private val cameraUploadViewModel: CameraUploadViewModel by viewModels()

    // 임시 화면 전환. Navigation 도입 시 교체.
    private var showCalendar by mutableStateOf(false)
    private var showMission by mutableStateOf(false)
    private var showScoreTest by mutableStateOf(false)
    private var showProfile by mutableStateOf(false)
    private var showFriends by mutableStateOf(false)
    private var showCamera by mutableStateOf(false)
    private var showFriendFeed by mutableStateOf(false)

    // 무작위 알림 상태 (기준 사진 등록 여부와 로그인 상태에 따라 자동으로 켜고 끈다)
    private var alarmStatus by mutableStateOf(MissionAlarmStatus.UNKNOWN)

    // 앱을 쓰는 중에 알림이 도착했을 때 띄우는 팝업
    private var showMissionPopup by mutableStateOf(false)

    // 앱으로 돌아올 때마다 알림 상태를 다시 확인하기 위한 값
    private var resumeTick by mutableIntStateOf(0)

    // 알림 권한은 앱을 켠 동안 한 번만 자동으로 묻는다
    private var askedNotificationPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        MissionNotifier.createChannel(this)
        MissionScheduler.ensureScheduled(this)
        handleIntent(intent)

        setContent {
            DeskRealTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    val authState by authViewModel.uiState.collectAsState()
                    val uploadState by cameraUploadViewModel.uiState.collectAsState()
                    val profileState by profileViewModel.uiState.collectAsState()
                    val missionState by missionViewModel.uiState.collectAsState()

                    // 결과는 앱으로 돌아올 때(onResume) 다시 확인한다.
                    val notificationPermissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { }

                    // 로그인했고 기준 사진이 있으면 무작위 알림을 켜고, 로그아웃하면 끈다.
                    // 로그인·로그아웃, 기준 사진 등록, 앱 복귀 때마다 다시 확인한다.
                    val alarmUid = authState.currentUid.takeUnless { authState.needsProfile }
                    LaunchedEffect(
                        alarmUid,
                        profileState.profile?.referencePhotoUrl,
                        resumeTick
                    ) {
                        alarmStatus = MissionAlarmGate.sync(this@MainActivity, alarmUid)
                        missionViewModel.refresh()

                        if (
                            alarmStatus == MissionAlarmStatus.NEEDS_NOTIFICATION_PERMISSION &&
                            !askedNotificationPermission
                        ) {
                            askedNotificationPermission = true
                            notificationPermissionLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                            )
                        }
                    }

                    // 앱을 보고 있는 중에 알림이 도착하면 팝업을 띄우고 타이머를 바로 시작한다.
                    LaunchedEffect(Unit) {
                        MissionNotifier.missionStarted.collect {
                            missionViewModel.refresh()

                            val isForeground =
                                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                            if (
                                isForeground &&
                                authViewModel.uiState.value.isLoggedIn &&
                                !showCamera
                            ) {
                                showMissionPopup = true
                            }
                        }
                    }

                    // 5분이 지나거나 인증을 마치면 팝업을 닫는다.
                    LaunchedEffect(missionState.status, authState.isLoggedIn) {
                        if (
                            missionState.status != MissionStatus.RUNNING ||
                            !authState.isLoggedIn
                        ) {
                            showMissionPopup = false
                        }
                    }

                    // 인증 기록이 저장되면 기존 미션을 완료 처리한다.
                    LaunchedEffect(uploadState.savedCertification) {
                        val saved = uploadState.savedCertification
                            ?: return@LaunchedEffect

                        missionViewModel.complete(
                            missionStartedAt = saved.missionStartedAt,
                            submittedAtMillis = saved.submittedAtMillis,
                            isLate = saved.isLate
                        )

                        showCamera = false
                        showMission = true
                        cameraUploadViewModel.reset()

                        Toast.makeText(
                            this@MainActivity,
                            "인증 기록 저장 완료",
                            Toast.LENGTH_SHORT
                        ).show()
                    }

                    when {
                        // 로그인이 먼저 필요하다.
                        !authState.isLoggedIn -> {
                            if (authState.isSignUpMode) {
                                SignUpScreen(
                                    authViewModel,
                                    Modifier.padding(innerPadding)
                                )
                            } else {
                                LoginScreen(
                                    authViewModel,
                                    Modifier.padding(innerPadding)
                                )
                            }
                        }

                        // 계정은 있지만 프로필이 없으면 가입을 마무리한다.
                        authState.needsProfile -> CompleteProfileScreen(
                            authViewModel,
                            Modifier.padding(innerPadding)
                        )

                        showCamera -> CameraScreen(
                            onBack = {
                                cameraUploadViewModel.reset()
                                showCamera = false
                            },
                            onSubmit = { submission ->
                                cameraUploadViewModel.upload(
                                    uri = submission.uri,
                                    takenAtMillis = submission.takenAtMillis,
                                    shownScore = submission.score,
                                    caption = submission.caption,
                                    isPublic = submission.isPublic
                                )
                            },
                            isUploading = uploadState.isUploading,
                            uploadError = uploadState.errorMessage,
                            modifier = Modifier.padding(innerPadding)
                        )

                        showMission -> MissionScreen(
                            viewModel = missionViewModel,
                            onBack = { showMission = false },
                            onOpenCamera = {
                                cameraUploadViewModel.reset()
                                showCamera = true
                            },
                            modifier = Modifier.padding(innerPadding)
                        )

                        // 프로필 또는 친구 피드에서 친구 관리로 진입한다.
                        showFriends -> FriendScreen(
                            viewModel = friendViewModel,
                            onBack = { showFriends = false },
                            modifier = Modifier.padding(innerPadding)
                        )

                        showFriendFeed -> {
                            val uid = authState.currentUid

                            if (uid != null) {
                                FriendFeedScreen(
                                    viewModel = friendFeedViewModel,
                                    userId = uid,
                                    onBack = { showFriendFeed = false },
                                    onOpenFriends = { showFriends = true },
                                    modifier = Modifier.padding(innerPadding)
                                )
                            }
                        }

                        showCalendar -> CalendarScreen(
                            viewModel = calendarViewModel,
                            onBack = { showCalendar = false },
                            modifier = Modifier.padding(innerPadding)
                        )

                        showScoreTest -> ScoreTestScreen(
                            onBack = { showScoreTest = false },
                            modifier = Modifier.padding(innerPadding)
                        )

                        showProfile -> ProfileScreen(
                            viewModel = profileViewModel,
                            onLogout = {
                                showProfile = false
                                showFriendFeed = false
                                showFriends = false

                                friendFeedViewModel.clear()
                                friendViewModel.clear()

                                authViewModel.logout()
                            },
                            onOpenFriends = { showFriends = true },
                            onBack = { showProfile = false },
                            modifier = Modifier.padding(innerPadding)
                        )

                        else -> ChallengeTestScreen(
                            onOpenMission = { showMission = true },
                            onOpenCalendar = { showCalendar = true },
                            onOpenScoreTest = { showScoreTest = true },
                            onOpenProfile = { showProfile = true },
                            onOpenCamera = {
                                cameraUploadViewModel.reset()
                                showCamera = true
                            },
                            onOpenFriendFeed = { showFriendFeed = true },
                            modifier = Modifier.padding(innerPadding),
                            alarmStatus = alarmStatus,
                            onEnableNotifications = {
                                notificationPermissionLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            }
                        )
                    }

                    if (showMissionPopup) {
                        MissionArrivedDialog(
                            state = missionState,
                            onShoot = {
                                showMissionPopup = false
                                cameraUploadViewModel.reset()
                                showCamera = true
                            },
                            onLater = { showMissionPopup = false }
                        )
                    }
                }
            }
        }
    }

    // 앱으로 돌아올 때 저장된 미션 상태를 다시 읽는다.
    override fun onResume() {
        super.onResume()
        missionViewModel.refresh()
        resumeTick++

        if (missionViewModel.uiState.value.status == MissionStatus.RUNNING) {
            showMission = true
        }
    }

    // 앱이 켜진 상태에서 알림을 누르면 호출된다.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (
            intent?.getBooleanExtra(
                MissionNotifier.EXTRA_OPEN_MISSION,
                false
            ) == true
        ) {
            showMission = true
        }
    }
}