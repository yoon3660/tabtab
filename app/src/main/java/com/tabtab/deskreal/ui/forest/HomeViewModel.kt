package com.tabtab.deskreal.ui.forest

import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.tabtab.deskreal.calendar.CertificationRecord
import com.tabtab.deskreal.friend.Friend
import com.tabtab.deskreal.profile.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class HomeUiState(
    val userId:String?=null,
    val profile:UserProfile?=null,
    val isProfileLoading:Boolean=true,
    val profileError:String?=null,
    val latest:CertificationRecord?=null,
    val isRecordsLoading:Boolean=true,
    val recordsError:String?=null,
    val friends:List<Friend> = emptyList(),
    val pendingRequests:Int=0,
    val monthlyRecordCount:Int?=null
)

/** Only the home-specific live reads; existing feature repositories keep their write behavior. */
class HomeViewModel:ViewModel() {
    private val db=FirebaseFirestore.getInstance()
    private val auth=FirebaseAuth.getInstance()
    private val listeners=mutableListOf<ListenerRegistration>()
    private val _uiState=MutableStateFlow(HomeUiState())
    val uiState=_uiState.asStateFlow()
    private var generation=0L
    private var boundDate:LocalDate?=null

    fun bind(uid:String?,force:Boolean=false) {
        if (!force && uid==_uiState.value.userId && boundDate==LocalDate.now() && listeners.isNotEmpty()) return
        listeners.forEach { it.remove() }; listeners.clear()
        val token=++generation
        boundDate=LocalDate.now()
        _uiState.value=HomeUiState(userId=uid,isProfileLoading=uid!=null,isRecordsLoading=uid!=null)
        if(uid==null) return
        fun current() = token==generation && auth.currentUser?.uid==uid
        listeners+=db.collection("users").document(uid).addSnapshotListener { doc,error ->
            if(!current()) return@addSnapshotListener
            if(error!=null) {
                _uiState.update { it.copy(isProfileLoading=false,profileError="Couldn't load your profile.") }
            } else if(doc!=null && (doc.exists() || !doc.metadata.isFromCache)) {
                _uiState.update { it.copy(profile=doc.toObject(UserProfile::class.java),
                    isProfileLoading=false,profileError=if(doc.exists()) null else "Please check your profile.") }
            }
        }
        listeners+=db.collection("records").whereEqualTo("userId",uid)
            .orderBy("takenAtMillis",Query.Direction.DESCENDING).limit(1)
            .addSnapshotListener { result,error ->
                if(!current()) return@addSnapshotListener
                if(error!=null) {
                    _uiState.update { it.copy(isRecordsLoading=false,recordsError="Couldn't load recent records.") }
                } else {
                    val d=result?.documents?.firstOrNull()
                    val record=d?.let { CertificationRecord(
                        id=it.id,takenAtMillis=it.getLong("takenAtMillis")?:0L,
                        photoUrl=it.getString("photoUrl"),score=it.getLong("score")?.toInt(),
                        caption=it.getString("caption"),isPublic=it.getBoolean("isPublic")?:false,
                        isLate=it.getBoolean("isLate")?:false
                    ) }
                    _uiState.update { it.copy(latest=record,isRecordsLoading=false,recordsError=null) }
                }
            }
        listeners+=db.collection("users").document(uid).collection("friends")
            .addSnapshotListener { result,error ->
                if(!current() || error!=null) return@addSnapshotListener
                val friends=result?.documents.orEmpty().map { Friend(
                    friendUid=it.id,nickname=it.getString("nickname").orEmpty(),since=it.getLong("since")?:0L
                ) }.sortedBy { it.nickname }
                _uiState.update { it.copy(friends=friends) }
            }
        // Query by recipient only; pending is filtered locally, so no extra composite index is needed.
        listeners+=db.collection("friendRequests").whereEqualTo("toUid",uid)
            .addSnapshotListener { result,error ->
                if(!current() || error!=null) return@addSnapshotListener
                _uiState.update { it.copy(pendingRequests=result?.documents.orEmpty()
                    .count { d -> d.getString("status")=="pending" }) }
            }
        val month=YearMonth.now()
        val zone=ZoneId.systemDefault()
        listeners+=db.collection("records").whereEqualTo("userId",uid)
            .whereGreaterThanOrEqualTo("takenAtMillis",month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli())
            .whereLessThan("takenAtMillis",month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli())
            .addSnapshotListener { result,error ->
                if(!current()) return@addSnapshotListener
                _uiState.update { it.copy(monthlyRecordCount=if(error==null) result?.size() else null) }
            }
    }

    override fun onCleared() {
        listeners.forEach { it.remove() }
        listeners.clear()
        super.onCleared()
    }
}
