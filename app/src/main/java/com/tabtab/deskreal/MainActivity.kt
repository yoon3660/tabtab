package com.tabtab.deskreal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.tabtab.deskreal.auth.AuthViewModel
import com.tabtab.deskreal.calendar.CalendarViewModel
import com.tabtab.deskreal.camera.CameraUploadViewModel
import com.tabtab.deskreal.challenge.MissionNotifier
import com.tabtab.deskreal.challenge.MissionViewModel
import com.tabtab.deskreal.feed.FriendFeedViewModel
import com.tabtab.deskreal.friend.FriendViewModel
import com.tabtab.deskreal.profile.ProfileViewModel
import com.tabtab.deskreal.ui.forest.ForestApp
import com.tabtab.deskreal.ui.forest.HomeViewModel
import com.tabtab.deskreal.ui.theme.DeskRealTheme

class MainActivity:ComponentActivity() {
    private val auth:AuthViewModel by viewModels()
    private val mission:MissionViewModel by viewModels()
    private val calendar:CalendarViewModel by viewModels()
    private val profile:ProfileViewModel by viewModels()
    private val friends:FriendViewModel by viewModels()
    private val feed:FriendFeedViewModel by viewModels()
    private val camera:CameraUploadViewModel by viewModels()
    private val home:HomeViewModel by viewModels()
    private var notificationOpen by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MissionNotifier.createChannel(this)
        consumeNotification(intent)
        setContent {
            DeskRealTheme {
                ForestApp(auth, mission, calendar, profile, friends, feed, camera, home, notificationOpen)
            }
        }
    }
    override fun onResume() {
        super.onResume()
        MissionNotifier.isAppInForeground = true
        mission.refresh()
    }

    override fun onPause() {
        MissionNotifier.isAppInForeground = false
        super.onPause()
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeNotification(intent)
    }
    private fun consumeNotification(intent:Intent?) {
        if(intent?.getBooleanExtra(MissionNotifier.EXTRA_OPEN_MISSION,false)==true) {
            notificationOpen++
            intent.removeExtra(MissionNotifier.EXTRA_OPEN_MISSION)
        }
    }
}
