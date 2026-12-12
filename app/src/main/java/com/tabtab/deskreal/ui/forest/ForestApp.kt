package com.tabtab.deskreal.ui.forest

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tabtab.deskreal.auth.*
import com.tabtab.deskreal.calendar.*
import com.tabtab.deskreal.camera.*
import com.tabtab.deskreal.challenge.*
import com.tabtab.deskreal.feed.*
import com.tabtab.deskreal.friend.*
import com.tabtab.deskreal.profile.*
import com.tabtab.deskreal.score.ScoreTestScreen


@Composable
fun ForestApp(
    authViewModel:AuthViewModel,missionViewModel:MissionViewModel,
    calendarViewModel:CalendarViewModel,profileViewModel:ProfileViewModel,
    friendViewModel:FriendViewModel,friendFeedViewModel:FriendFeedViewModel,
    cameraUploadViewModel:CameraUploadViewModel,homeViewModel:HomeViewModel,
    notificationOpen:Int
) {
    val auth by authViewModel.uiState.collectAsState()
    val context=LocalContext.current
    LaunchedEffect(auth.currentUid) {
        if(auth.currentUid==null) {
            MissionAlarmGate.sync(context,null)
            homeViewModel.bind(null)
        }
    }
    when {
        !auth.isLoggedIn -> Scaffold { padding ->
            if(auth.isSignUpMode) SignUpScreen(authViewModel,Modifier.padding(padding))
            else LoginScreen(authViewModel,Modifier.padding(padding))
        }
        auth.needsProfile -> Scaffold { padding -> CompleteProfileScreen(authViewModel,Modifier.padding(padding)) }
        else -> key(auth.currentUid) {
            ForestSignedIn(
                uid=auth.currentUid!!,authViewModel=authViewModel,missionViewModel=missionViewModel,
                calendarViewModel=calendarViewModel,profileViewModel=profileViewModel,
                friendViewModel=friendViewModel,friendFeedViewModel=friendFeedViewModel,
                cameraUploadViewModel=cameraUploadViewModel,homeViewModel=homeViewModel,
                notificationOpen=notificationOpen
            )
        }
    }
}

@Composable
private fun ForestSignedIn(
    uid:String,authViewModel:AuthViewModel,missionViewModel:MissionViewModel,
    calendarViewModel:CalendarViewModel,profileViewModel:ProfileViewModel,
    friendViewModel:FriendViewModel,friendFeedViewModel:FriendFeedViewModel,
    cameraUploadViewModel:CameraUploadViewModel,homeViewModel:HomeViewModel,
    notificationOpen:Int
) {
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    val liveHome by homeViewModel.uiState.collectAsState()
    val home=if(liveHome.userId==uid) liveHome else HomeUiState(userId=uid)
    val mission by missionViewModel.uiState.collectAsState()
    val upload by cameraUploadViewModel.uiState.collectAsState()
    var tab by rememberSaveable(uid) { mutableStateOf("home") }
    var page by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    var popup by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var askedAutoPermission by rememberSaveable(uid) { mutableStateOf(false) }
    var friendsReturnTo by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    fun notificationsAllowed():Boolean {
        val manager=context.getSystemService(NotificationManager::class.java)
        val channel=manager.getNotificationChannel("mission")
        return MissionNotifier.hasPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                (channel==null || channel.importance!=NotificationManager.IMPORTANCE_NONE)
    }
    var notificationsEnabled by remember { mutableStateOf(notificationsAllowed()) }
    val permissionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsEnabled=notificationsAllowed()
    }
    val openNotifications:()->Unit={
        val preferences=context.getSharedPreferences("forest_notification_ui",0)
        if(!MissionNotifier.hasPermission(context) && !preferences.getBoolean("asked_$uid",false)) {
            preferences.edit().putBoolean("asked_$uid",true).apply()
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
        }
    }
    val openCamera:()->Unit={
        if(!home.isProfileLoading && !home.profile?.referencePhotoUrl.isNullOrBlank()) {
            cameraUploadViewModel.reset(); page="camera"; popup=false
        } else page="profile"
    }
    LaunchedEffect(uid) {
        homeViewModel.bind(uid)
        missionViewModel.refresh()
    }
    DisposableEffect(uid) {
        onDispose {
            homeViewModel.bind(null)
            friendFeedViewModel.clear(); friendViewModel.clear(); calendarViewModel.clear()
        }
    }
    DisposableEffect(owner,uid) {
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_RESUME) {
                resumeTick++
                notificationsEnabled=notificationsAllowed()
                homeViewModel.bind(uid)
                missionViewModel.refresh()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // PR #24 owns scheduling and account changes; the Forest shell owns presentation.
    LaunchedEffect(uid,home.profile?.referencePhotoUrl,notificationsEnabled,resumeTick) {
        val status=MissionAlarmGate.sync(context,uid)
        missionViewModel.refresh()
        if(status==MissionAlarmStatus.NEEDS_NOTIFICATION_PERMISSION && !askedAutoPermission) {
            askedAutoPermission=true
            context.getSharedPreferences("forest_notification_ui",0).edit().putBoolean("asked_$uid",true).apply()
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if(!notificationsEnabled) MissionScheduler.disable(context)
    }
    LaunchedEffect(notificationOpen) {
        if(notificationOpen>0) { page=null; tab="home"; popup=false; missionViewModel.refresh() }
    }
    val currentPage by rememberUpdatedState(page)
    val currentTab by rememberUpdatedState(tab)
    LaunchedEffect(uid,owner) {
        MissionNotifier.missionStarted.collect {
            missionViewModel.refresh()
            if(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                currentPage!="camera" && (currentPage!=null || currentTab!="home")) popup=true
        }
    }
    LaunchedEffect(mission.status) {
        if(mission.status!=MissionStatus.RUNNING) popup=false
    }
    LaunchedEffect(upload.savedCertification) {
        val saved=upload.savedCertification?:return@LaunchedEffect
        missionViewModel.complete(saved.missionStartedAt,saved.submittedAtMillis,saved.isLate)
        cameraUploadViewModel.reset()
        page=null; tab="home"; popup=false
        Toast.makeText(context,"Today's desk is recorded.",Toast.LENGTH_SHORT).show()
    }
    BackHandler(enabled=page==null && tab!="home") { tab="home" }
    BackHandler(enabled=page!=null) {
        if(!upload.isUploading) {
            if(page=="camera") cameraUploadViewModel.reset()
            page=if(page=="friends") friendsReturnTo else null
        }
    }
    val root=page==null
    // 오늘 무작위 알림이 오는 날인지 (홈 문구용). 설정을 저장하면 resumeTick이 바뀌어 다시 계산한다.
    val alarmToday=remember(uid,resumeTick) {
        MissionAlarmSettingsStore.load(context,uid).let { it.isActive && java.time.LocalDate.now().dayOfWeek in it.days }
    }
    Scaffold(
        containerColor=if(page=="camera") Color.Black else ForestPalette.Background,
        topBar={ if(root) ForestTopBar(home.profile?.nickname.orEmpty(),onProfile={page="profile"},
            onLogoLongPress={page="scoretest"}) },
        bottomBar={ if(root) ForestBottomBar(tab,home.pendingRequests>0) { tab=it; popup=false } }
    ) { padding ->
        val modifier=Modifier.padding(padding)
        when(page) {
            "camera" -> CameraScreen(
                onBack={ if(!upload.isUploading) { cameraUploadViewModel.reset();page=null } },
                onSubmit={ value -> cameraUploadViewModel.upload(value.uri,value.takenAtMillis,value.score,value.caption,value.isPublic) },
                isUploading=upload.isUploading,uploadError=upload.errorMessage,modifier=modifier,
                remainingMillis=mission.remainingMillis.takeIf {mission.status==MissionStatus.RUNNING},
                isLate=mission.status==MissionStatus.TIMED_OUT
            )
            "profile" -> ProfileScreen(
                viewModel=profileViewModel,onLogout={
                    MissionScheduler.disable(context); MissionNotifier.cancelMissionNotification(context)
                    cameraUploadViewModel.reset(); authViewModel.logout(); profileViewModel.load()
                },onOpenFriends={ friendsReturnTo="profile";page="friends" },onBack={page=null},modifier=modifier,
                onOpenNotificationSettings=openNotifications,notificationsEnabled=notificationsEnabled,
                monthlyRecordCount=home.monthlyRecordCount,friendCount=home.friends.size,
                // 요일·시간대를 저장하면 알림을 새 설정으로 다시 예약한다.
                onAlarmSettingsChanged={ resumeTick++ }
            )
            "friends" -> FriendScreen(friendViewModel,onBack={page=friendsReturnTo},modifier=modifier)
            // 개발·시연용 메뉴: 홈 위쪽의 "DeskReal" 글자를 길게 누르면 열린다.
            "scoretest" -> ScoreTestScreen(onBack={page=null},modifier=modifier)
            else -> when(tab) {
                "history" -> CalendarScreen(
                    viewModel = calendarViewModel,
                    onBack = { tab = "home" },
                    modifier = modifier,
                    embedded = true,
                    onRecordDeleted = missionViewModel::onRecordDeleted
                )
                "friends" -> FriendFeedScreen(
                    viewModel = friendFeedViewModel,
                    userId = uid,
                    onBack = { tab = "home" },
                    onOpenFriends = {
                        friendsReturnTo = null
                        page = "friends"
                    },
                    modifier = modifier,
                    friends = home.friends,
                    embedded = true,
                    hasPendingRequests = home.pendingRequests > 0,
                    // 오늘 인증을 삭제하면 다시 인증해야 하는 상태로 되돌린다.
                    onPostDeleted = { deleted -> missionViewModel.onRecordDeleted(deleted.takenAtMillis) }
                )
                else -> HomeScreen(
                    state=home,mission=mission,notificationsEnabled=notificationsEnabled,alarmToday=alarmToday,onCamera=openCamera,
                    onReference={page="profile"},onHistory={tab="history"},
                    onOpenRecord={home.latest?.let {calendarViewModel.openDate(it.date)};tab="history"},onFriends={tab="friends"},
                    onEnableNotifications=openNotifications,onRetry={homeViewModel.bind(uid,force=true)},modifier=modifier
                )
            }
        }
    }
    if(popup && mission.status==MissionStatus.RUNNING && page!="camera" && !home.profile?.referencePhotoUrl.isNullOrBlank()) {
        androidx.compose.ui.window.Popup(alignment=Alignment.TopCenter,
            onDismissRequest={popup=false},properties=androidx.compose.ui.window.PopupProperties(focusable=false)) {
            Surface(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp),
                shape=androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                color=ForestPalette.Background,shadowElevation=12.dp,
                border=androidx.compose.foundation.BorderStroke(1.dp,ForestPalette.Line)) {
                Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        ForestIcon("camera",Modifier.size(20.dp),ForestPalette.Green)
                        Spacer(Modifier.width(8.dp))
                        Text("Now, DeskReal!",fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                        IconButton(onClick={popup=false},modifier=Modifier.size(32.dp)
                            .semantics {contentDescription="Close mission alert"}) {ForestIcon("close",Modifier.size(17.dp))}
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Capture your desk as it is.",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                        Text(formatMissionTime(mission.remainingMillis),fontSize=24.sp,fontWeight=FontWeight.Bold,color=ForestPalette.Green)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                        TextButton(onClick={popup=false}) {Text("Later")}
                        Button(onClick=openCamera) {Text("Take photo now")}
                    }
                }
            }
        }
    }
}

@Composable
private fun ForestTopBar(nickname:String,onProfile:()->Unit,onLogoLongPress:()->Unit={}) {
    val currentLongPress by rememberUpdatedState(onLogoLongPress)
    Surface(color=ForestPalette.Background) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal=24.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            ForestIcon("scan",Modifier.size(23.dp),ForestPalette.Green)
            Text("DeskReal",fontSize=22.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.8).sp,
                modifier=Modifier.weight(1f).pointerInput(Unit) { detectTapGestures(onLongPress={ currentLongPress() }) })
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick=onProfile)
                .semantics { contentDescription="My profile" },contentAlignment=Alignment.Center) {
                ForestAvatar(nickname,size=36.dp)
            }
        }
    }
}

@Composable
private fun ForestBottomBar(selected:String,hasRequests:Boolean,onSelect:(String)->Unit) {
    Surface(color=ForestPalette.Background,tonalElevation=0.dp,shadowElevation=0.dp) {
        Column {
            HorizontalDivider(color=ForestPalette.Line)
            Row(Modifier.fillMaxWidth().navigationBarsPadding().height(68.dp).padding(horizontal=17.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceEvenly) {
                listOf(Triple("home","Home","home"),Triple("history","History","calendar"),Triple("friends","Friends","friends")).forEach { (id,label,icon) ->
                    val color=if(selected==id) ForestPalette.Green else ForestPalette.Muted
                    Row(Modifier.weight(1f).padding(horizontal=4.dp).height(46.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        .background(if(selected==id) ForestPalette.Soft else Color.Transparent)
                        .clickable {onSelect(id)},verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.Center) {
                        ForestIcon(icon,Modifier.size(19.dp),color)
                        Spacer(Modifier.width(7.dp))
                        Box {
                            Text(label,color=color,style=MaterialTheme.typography.labelMedium,
                                fontWeight=if(selected==id) FontWeight.Bold else FontWeight.Medium)
                            if(id=="friends" && hasRequests) Box(Modifier.align(Alignment.TopEnd).offset(x=7.dp,y=(-1).dp)
                                .size(5.dp).background(ForestPalette.Green,CircleShape)
                                .semantics {contentDescription="New friend request"})
                        }
                    }
                }
            }
        }
    }
}