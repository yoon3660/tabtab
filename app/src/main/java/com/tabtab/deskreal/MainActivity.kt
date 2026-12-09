package com.tabtab.deskreal

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.tabtab.deskreal.auth.AuthViewModel
import com.tabtab.deskreal.auth.CompleteProfileScreen
import com.tabtab.deskreal.auth.LoginScreen
import com.tabtab.deskreal.auth.SignUpScreen
import com.tabtab.deskreal.calendar.CalendarScreen
import com.tabtab.deskreal.calendar.CalendarViewModel
import com.tabtab.deskreal.camera.CameraScreen
import com.tabtab.deskreal.camera.CameraUploadViewModel
import com.tabtab.deskreal.challenge.ChallengeTestScreen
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
                            modifier = Modifier.padding(innerPadding)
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