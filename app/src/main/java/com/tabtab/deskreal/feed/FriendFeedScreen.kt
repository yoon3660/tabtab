package com.tabtab.deskreal.feed

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.tabtab.deskreal.camera.CAPTION_MAX_LENGTH
import com.tabtab.deskreal.friend.Friend
import com.tabtab.deskreal.friend.LikeState
import com.tabtab.deskreal.ui.forest.ForestIcon
import com.tabtab.deskreal.ui.forest.ForestPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun FriendFeedScreen(
    viewModel: FriendFeedViewModel,
    userId: String,
    onBack: () -> Unit,
    onOpenFriends: () -> Unit,
    modifier: Modifier = Modifier,
    friends: List<Friend> = emptyList(),
    embedded: Boolean = false,
    hasPendingRequests: Boolean = false,
    /** 내 인증 기록을 삭제했을 때 (오늘 기록이면 다시 인증해야 하므로 미션 상태를 되돌리는 데 쓴다) */
    onPostDeleted: (FriendFeedPost) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val currentOnPostDeleted by rememberUpdatedState(onPostDeleted)
    // 글 수정 창, 삭제 확인 창을 띄울 기록 ID
    var editingId by rememberSaveable(userId) { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable(userId) { mutableStateOf<String?>(null) }
    var selectedFriend by rememberSaveable(userId) { mutableStateOf<String?>(null) }
    DisposableEffect(viewModel, userId) { onDispose { viewModel.clear() } }
    LaunchedEffect(viewModel, userId) { viewModel.load(userId) }
    BackHandler(enabled = !embedded, onBack = onBack)

    val isCurrentUser = state.userId == userId
    val isLoading = !isCurrentUser || state.isLoading
    val errorMessage = state.errorMessage.takeIf { isCurrentUser }
    val posts = if (isCurrentUser) state.posts else emptyList()
    // 목록에는 사진이 없는 친구도 포함한다. 게시물에는 최신 닉네임을 우선 사용한다.
    val profiles = friends.map { friend -> friend.friendUid to
            (posts.firstOrNull { it.userId == friend.friendUid }?.nickname ?: friend.nickname) }
        .plus(posts.filterNot { it.isMine }.map { it.userId to it.nickname }).distinctBy { it.first }
    LaunchedEffect(profiles.map { it.first }, isLoading) {
        if (!isLoading && selectedFriend != null && profiles.none { it.first == selectedFriend }) {
            selectedFriend = null
        }
    }
    val visiblePosts = posts.filter { selectedFriend == null || it.userId == selectedFriend }

    Column(modifier.fillMaxSize().background(ForestPalette.Background)
        .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("Friends feed", Modifier.weight(1f), fontSize = 28.sp, fontWeight = FontWeight.Bold,
                color = ForestPalette.Ink, letterSpacing = (-1).sp)
            TextButton(onClick = onOpenFriends, contentPadding = PaddingValues(horizontal = 6.dp)) {
                ForestIcon("friends", Modifier.size(17.dp), ForestPalette.Green)
                Spacer(Modifier.width(5.dp))
                Box {
                    Text(
                        text = "Manage friends",
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp, end = 7.dp)
                    )

                    if (hasPendingRequests) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(5.dp)
                                .background(ForestPalette.Green, CircleShape)
                                .semantics { contentDescription = "New friend request" }
                        )
                    }
                }
            }
        }
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(horizontal = 3.dp, vertical = 4.dp)) {
            item { FriendFilter("All", selectedFriend == null, all = true) { selectedFriend = null } }
            items(profiles, key = { it.first }) { (uid, nickname) ->
                FriendFilter(nickname, selectedFriend == uid) { selectedFriend = uid }
            }
        }
        HorizontalDivider(color = ForestPalette.Line)
        when {
            isLoading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = ForestPalette.Green, strokeWidth = 2.dp)
            }
            errorMessage != null -> FeedMessage(errorMessage, Modifier.weight(1f), "Try again") {
                viewModel.load(userId)
            }
            visiblePosts.isEmpty() -> FeedMessage(
                text = if (selectedFriend != null) "No shared photos yet."
                else "Share today's desk with friends.",
                modifier = Modifier.weight(1f),
                actionLabel = if (selectedFriend == null) "Find friends" else null,
                onAction = if (selectedFriend == null) onOpenFriends else null)
            else -> LazyColumn(Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                state.postErrorMessage?.let { message -> item {
                    Text(message, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                } }
                state.likeErrorMessage?.let { message -> item {
                    Text(message, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                } }
                items(visiblePosts, key = { it.id }) { post ->
                    FeedPostCard(post, state.likes[post.id], post.id in state.likingIds,
                        onToggleLike = { viewModel.toggleLike(post.id) },
                        onOpenLikers = { viewModel.openLikers(post.id) },
                        isSaving = post.id in state.savingPostIds,
                        onEdit = { editingId = post.id },
                        onDelete = { deletingId = post.id })
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            if (!embedded) TextButton(onClick = onBack) { Text("Back") }
            TextButton(onClick = { viewModel.load(userId) }, enabled = !isLoading) { Text("Refresh") }
        }
    }
    state.likersDialog?.takeIf { isCurrentUser }?.let {
        LikersDialog(it, viewModel::closeLikers)
    }
    posts.firstOrNull { it.id == editingId && it.isMine }?.let { post ->
        CaptionEditDialog(post.caption.orEmpty(), onDismiss = { editingId = null }) { text ->
            editingId = null
            viewModel.updateCaption(post.id, text)
        }
    }
    posts.firstOrNull { it.id == deletingId && it.isMine }?.let { post ->
        DeleteRecordDialog(onDismiss = { deletingId = null }) {
            deletingId = null
            viewModel.deletePost(post.id) { deleted -> currentOnPostDeleted(deleted) }
        }
    }
}

@Composable
internal fun RecordActionsMenu(
    isSaving: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Box {
        var menuOpen by remember { mutableStateOf(false) }
        if (isSaving) CircularProgressIndicator(Modifier.padding(10.dp).size(18.dp),
            color = ForestPalette.Green, strokeWidth = 2.dp)
        else IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(38.dp)
            .semantics { contentDescription = "My post menu" }) {
            Text("⋮", fontSize = 20.sp, color = ForestPalette.Muted)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Edit post") }, onClick = { menuOpen = false; onEdit() })
            DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                onClick = { menuOpen = false; onDelete() })
        }
    }
}

@Composable
internal fun DeleteRecordDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ForestPalette.Background,
        title = { Text("Delete this certification?", color = ForestPalette.Ink) },
        text = {
            Text("The photo and record will be removed, including from your calendar. This can't be undone.\n" +
                "If it's today's, you'll need to certify again.", color = ForestPalette.Muted)
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun CaptionEditDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = ForestPalette.Background,
        title = { Text("Edit post", color = ForestPalette.Ink) },
        text = {
            OutlinedTextField(value = text,
                onValueChange = { text = it.replace("\n", " ").replace("\r", " ").take(CAPTION_MAX_LENGTH) },
                singleLine = true, placeholder = { Text("Say something about today's desk") },
                supportingText = { Text("${text.length}/$CAPTION_MAX_LENGTH") },
                modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onSave(text) },
            enabled = text.trim() != initial.trim()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun FriendFilter(nickname: String, isSelected: Boolean, all: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.width(56.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
        .padding(vertical = 3.dp).semantics {
            contentDescription = if (all) "All feed" else "${nickname}'s feed"
            selected = isSelected
        }, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(48.dp).border(if (isSelected) 2.dp else 1.dp,
            if (isSelected) ForestPalette.Green else ForestPalette.Line, CircleShape)
            .padding(4.dp).clip(CircleShape).background(ForestPalette.Soft), contentAlignment = Alignment.Center) {
            if (all) ForestIcon("friends", Modifier.size(21.dp), ForestPalette.Green)
            else Text(nickname.take(1).ifEmpty { "F" }, fontWeight = FontWeight.SemiBold,
                color = ForestPalette.Green, fontSize = 17.sp)
        }
        Text(nickname, style = MaterialTheme.typography.labelSmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = if (isSelected) ForestPalette.Green else ForestPalette.Muted,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun FeedPostCard(post: FriendFeedPost, like: LikeState?, isLiking: Boolean,
                         onToggleLike: () -> Unit, onOpenLikers: () -> Unit,
                         isSaving: Boolean = false, onEdit: () -> Unit = {}, onDelete: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .border(1.dp, ForestPalette.Line, RoundedCornerShape(20.dp))) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(35.dp).clip(CircleShape).background(ForestPalette.Soft),
                contentAlignment = Alignment.Center) {
                Text(post.nickname.take(1).ifEmpty { "F" }, color = ForestPalette.Green,
                    fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(post.nickname, style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold, color = ForestPalette.Ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (post.isMine) Text("Me", style = MaterialTheme.typography.labelSmall,
                        color = ForestPalette.Muted)
                }
                Text(Instant.ofEpochMilli(post.takenAtMillis).atZone(ZoneId.systemDefault())
                    .format(feedTimeFormatter), style = MaterialTheme.typography.labelSmall,
                    color = ForestPalette.Muted)
            }
            // 내 글만: 글 수정, 삭제
            if (post.isMine) {
                RecordActionsMenu(isSaving, onEdit, onDelete)
            }
        }
        SubcomposeAsyncImage(model = post.photoUrl,
            contentDescription = "${post.nickname}'s desk certification photo", contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(ForestPalette.Panel),
            loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(25.dp), color = ForestPalette.Green, strokeWidth = 2.dp)
            } },
            error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (post.photoUrl.isNullOrBlank()) "No saved photo" else "Couldn't load the photo",
                    color = ForestPalette.Muted, style = MaterialTheme.typography.bodySmall)
            } })
        post.caption?.takeIf { it.isNotBlank() }?.let {
            Text(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                style = MaterialTheme.typography.bodyMedium, color = ForestPalette.Ink)
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 3.dp, bottom = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            // 조회 중에는 버튼을 잠가 늦게 도착한 조회가 클릭 결과를 덮지 않도록 한다.
            val liked = like?.likedByMe == true
            TextButton(onClick = if (post.isMine) onOpenLikers else onToggleLike,
                enabled = if (post.isMine) like != null else like != null && !isLiking,
                modifier = Modifier.semantics {
                    contentDescription = if (post.isMine) "View who sent hearts"
                    else if (liked) "Remove heart" else "Send heart"
                }) {
                val showFilledHeart = if (post.isMine) {
                    (like?.count ?: 0) > 0
                } else {
                    liked
                }

                ForestIcon(
                    name = if (showFilledHeart) "heartFilled" else "heart",
                    modifier = Modifier.size(22.dp),
                    tint = when {
                        !showFilledHeart -> ForestPalette.Muted
                        post.isMine -> ForestPalette.Green
                        else -> Color(0xFFFF2638)
                    }
                )
                Spacer(Modifier.width(5.dp))
                Text(like?.count?.toString() ?: "…", fontSize = 13.sp, color = ForestPalette.Muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (post.isLate) Text("Late", Modifier.clip(RoundedCornerShape(6.dp))
                    .background(ForestPalette.Soft).padding(horizontal = 7.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall, color = ForestPalette.Muted)
                post.score?.let { Text("${it} pts", color = ForestPalette.Green,
                    fontWeight = FontWeight.Bold, fontSize = 19.sp) }
            }
        }
    }
}

@Composable
private fun FeedMessage(text: String, modifier: Modifier = Modifier,
                        actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        ForestIcon("friends", Modifier.size(32.dp), ForestPalette.Muted)
        Text(text, color = ForestPalette.Muted, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium)
        if (actionLabel != null && onAction != null) Button(onClick = onAction,
            shape = RoundedCornerShape(12.dp)) { Text(actionLabel) }
    }
}

@Composable
internal fun LikersDialog(dialog: LikersDialogState, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = ForestPalette.Background,
        title = { Text("Friends who sent hearts", color = ForestPalette.Ink) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        text = {
            when {
                dialog.isLoading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = ForestPalette.Green, strokeWidth = 2.dp)
                }
                dialog.errorMessage != null -> Text(dialog.errorMessage, color = ForestPalette.Muted)
                dialog.likers.isEmpty() -> Text("No one has sent a heart yet.", color = ForestPalette.Muted)
                else -> Column(Modifier.fillMaxWidth().heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    dialog.likers.forEach { liker ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(ForestPalette.Soft),
                                contentAlignment = Alignment.Center) {
                                Text(liker.nickname.take(1).ifEmpty { "F" }, color = ForestPalette.Green)
                            }
                            Text(liker.nickname, color = ForestPalette.Ink)
                        }
                    }
                }
            }
        })
}

private val feedTimeFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH)
