package com.tabtab.deskreal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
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
import com.tabtab.deskreal.challenge.ChallengeTestScreen
import com.tabtab.deskreal.challenge.MissionNotifier
import com.tabtab.deskreal.challenge.MissionScheduler
import com.tabtab.deskreal.challenge.MissionScreen
import com.tabtab.deskreal.challenge.MissionStatus
import com.tabtab.deskreal.challenge.MissionViewModel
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
    private var showCalendar by mutableStateOf(false)

    // 임시 화면 전환. 팀에서 화면 이동 방식(Navigation)을 정하면 교체.
    private var showMission by mutableStateOf(false)
    private var showScoreTest by mutableStateOf(false)
    private var showProfile by mutableStateOf(false)
    private var showFriends by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        MissionNotifier.createChannel(this)
        MissionScheduler.ensureScheduled(this)
        handleIntent(intent)

        setContent {
            DeskRealTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    val authState by authViewModel.uiState.collectAsState()
                    when {
                        // 로그인 안 했으면 로그인·회원가입 화면만 보여 준다
                        !authState.isLoggedIn -> if (authState.isSignUpMode) {
                            SignUpScreen(authViewModel, Modifier.padding(innerPadding))
                        } else {
                            LoginScreen(authViewModel, Modifier.padding(innerPadding))
                        }

                        // 가입 도중 앱이 꺼져서 프로필이 없는 계정이면 가입 마무리부터
                        authState.needsProfile ->
                            CompleteProfileScreen(authViewModel, Modifier.padding(innerPadding))

                        showMission -> MissionScreen(
                            viewModel = missionViewModel,
                            onBack = { showMission = false },
                            modifier = Modifier.padding(innerPadding)
                        )

                        showCalendar -> CalendarScreen(
                            viewModel = calendarViewModel,
                            onBack = { showCalendar = false },
                            modifier = Modifier.padding(innerPadding)
                        )

                        showScoreTest -> ScoreTestScreen(
                            onBack = { showScoreTest = false },
                            modifier = Modifier.padding(innerPadding)
                        )

                        // 친구 화면은 프로필에서 들어가므로 뒤로 가면 프로필로 돌아간다
                        showFriends -> FriendScreen(
                            viewModel = friendViewModel,
                            onBack = { showFriends = false },
                            modifier = Modifier.padding(innerPadding)
                        )

                        showProfile -> ProfileScreen(
                            viewModel = profileViewModel,
                            onLogout = {
                                showProfile = false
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
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }

    // 앱으로 돌아올 때마다 저장된 미션 상태를 다시 읽는다
    override fun onResume() {
        super.onResume()
        missionViewModel.refresh()
        if (missionViewModel.uiState.value.status == MissionStatus.RUNNING) {
            showMission = true
        }
    }

    // 앱이 이미 켜져 있을 때 알림을 누르면 여기로 들어온다
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(MissionNotifier.EXTRA_OPEN_MISSION, false) == true) {
            showMission = true
        }
    }
}