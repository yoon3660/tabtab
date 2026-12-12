package com.tabtab.deskreal.ui.forest

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.tabtab.deskreal.challenge.MissionStatus
import com.tabtab.deskreal.challenge.MissionUiState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(
    state:HomeUiState,mission:MissionUiState,notificationsEnabled:Boolean,alarmToday:Boolean=true,
    onCamera:()->Unit,onReference:()->Unit,onHistory:()->Unit,onOpenRecord:()->Unit,onFriends:()->Unit,
    onEnableNotifications:()->Unit,onRetry:()->Unit,modifier:Modifier=Modifier
) {
    val todayRecord=state.latest?.takeIf { it.date==LocalDate.now() }
    val hasReference=!state.profile?.referencePhotoUrl.isNullOrBlank()
    LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(24.dp,16.dp,24.dp,28.dp),
        verticalArrangement=Arrangement.spacedBy(22.dp)) {
        item {
            Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d",Locale.ENGLISH)).uppercase(),
                style=MaterialTheme.typography.labelMedium,color=ForestPalette.Muted,letterSpacing=1.sp)
            Spacer(Modifier.height(10.dp))
            Text("Your desk,\nright now.",style=MaterialTheme.typography.headlineLarge)
        }
        item {
            when {
                state.isProfileLoading -> LoadingHomeCard()
                state.profileError!=null -> HomeNotice(state.profileError,"Try again",onRetry)
                !hasReference -> ForestTaskCard(
                    title="Please add a\nreference photo first.",
                    message="Just one photo of your usual desk.\nMission alerts start once it's added.",
                    action="Add reference photo",icon="camera",onClick=onReference
                )
                todayRecord!=null || mission.status==MissionStatus.COMPLETED -> ForestTaskCard(
                    title="Today's record is done",message="Check out your friends' desks too.",
                    action="View friends' desks",icon="friends",onClick=onFriends
                )
                mission.status==MissionStatus.RUNNING -> ForestTaskCard(
                    title="Today's moment is open",message="Capture your desk as it is.",
                    action="Take photo now",icon="camera",onClick=onCamera,
                    countdown=formatMissionTime(mission.remainingMillis)
                )
                else -> ForestTaskCard(
                    title="Capture your desk right now.",
                    message=if(mission.status==MissionStatus.READY)
                        (if(alarmToday) "Today's alert arrives at a random time." else "No alert today. You can certify once a day, anytime.")
                    else null,
                    action="Certify now",icon="camera",onClick=onCamera
                )
            }
        }
        if(!notificationsEnabled && hasReference) item {
            HomeNotice("Notifications are off.","Turn on notifications",onEnableNotifications)
        }
        item {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("Recent records",style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
                TextButton(onClick=onHistory) { Text("View all"); Spacer(Modifier.width(4.dp)); ForestIcon("arrow",Modifier.size(16.dp)) }
            }
        }
        item {
            when {
                state.isRecordsLoading -> LoadingHomeCard()
                state.recordsError!=null -> HomeNotice(state.recordsError,"Try again",onRetry)
                state.latest==null -> Box(Modifier.fillMaxWidth().background(ForestPalette.Panel,RoundedCornerShape(20.dp))
                    .padding(30.dp),contentAlignment=Alignment.Center) {
                    Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        ForestIcon("camera",Modifier.size(32.dp),ForestPalette.Muted)
                        Text("No photos yet.",color=ForestPalette.Muted)
                    }
                }
                else -> {
                    val record=state.latest
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .border(1.dp,ForestPalette.Line,RoundedCornerShape(20.dp)).clickable(onClick=onOpenRecord)) {
                        SubcomposeAsyncImage(model=record.photoUrl,contentDescription="My recent desk photo",
                            modifier=Modifier.fillMaxWidth().aspectRatio(1.15f).background(ForestPalette.Panel),
                            contentScale=ContentScale.Crop,
                            loading={ Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) } },
                            error={ Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) { Text("Couldn't load the photo.",color=ForestPalette.Muted) } })
                        Row(Modifier.padding(16.dp).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Text(record.date.format(DateTimeFormatter.ofPattern("M.d"))+" · "+record.time.format(DateTimeFormatter.ofPattern("HH:mm")),
                                style=MaterialTheme.typography.bodySmall,color=ForestPalette.Muted,modifier=Modifier.weight(1f))
                            if(record.isLate) Text("Late",style=MaterialTheme.typography.labelMedium,color=ForestPalette.Muted)
                            if(!record.isPublic) ForestIcon("lock",Modifier.size(15.dp),ForestPalette.Muted)
                            record.score?.let { Text("${it} pts",fontWeight=FontWeight.Bold,color=ForestPalette.Green) }
                        }
                        if(!record.caption.isNullOrBlank()) Text(record.caption,
                            Modifier.padding(start=16.dp,end=16.dp,bottom=16.dp),style=MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ForestTaskCard(title:String,message:String?,action:String,icon:String,onClick:()->Unit,countdown:String?=null) {
    val active=countdown!=null
    val ink=ForestPalette.Ink
    Column(Modifier.fillMaxWidth().background(ForestPalette.Soft,RoundedCornerShape(20.dp))
        .padding(22.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(title,color=ink,style=if(active) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleLarge)
        message?.let { Text(it,color=ink.copy(alpha=.75f),style=if(active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium) }
        countdown?.let { Text(it,fontSize=49.sp,lineHeight=56.sp,fontWeight=FontWeight.Bold,color=ink,letterSpacing=(-2).sp) }
        Spacer(Modifier.height(2.dp))
        Button(onClick=onClick,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(12.dp),
            colors=ButtonDefaults.buttonColors(containerColor=ForestPalette.Green,
                contentColor=Color.White)) {
            ForestIcon(icon,Modifier.size(20.dp),Color.White)
            Spacer(Modifier.width(9.dp)); Text(action)
        }
    }
}

@Composable
private fun HomeNotice(message:String,action:String,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().background(ForestPalette.Panel,RoundedCornerShape(14.dp)).padding(start=16.dp,end=8.dp,top=8.dp,bottom=8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(message,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,color=ForestPalette.Muted)
        TextButton(onClick=onClick) { Text(action,style=MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun LoadingHomeCard() {
    Box(Modifier.fillMaxWidth().height(160.dp).background(ForestPalette.Panel,RoundedCornerShape(20.dp)),contentAlignment=Alignment.Center) {
        CircularProgressIndicator(Modifier.size(26.dp),strokeWidth=2.dp)
    }
}

fun formatMissionTime(millis:Long):String {
    val seconds=(millis.coerceAtLeast(0L)+999)/1000
    return "%02d:%02d".format(seconds/60,seconds%60)
}
