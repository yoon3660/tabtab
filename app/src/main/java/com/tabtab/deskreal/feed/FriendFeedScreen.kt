package com.tabtab.deskreal.feed

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.tabtab.deskreal.friend.LikeState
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
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()

    DisposableEffect(viewModel, userId) {
        onDispose { viewModel.clear() }
    }
    LaunchedEffect(viewModel, userId) { viewModel.load(userId) }
    BackHandler(onBack = onBack)

    val isCurrentUser = state.userId == userId
    val isLoading = !isCurrentUser || state.isLoading
    val errorMessage = state.errorMessage.takeIf { isCurrentUser }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("친구 피드", style = MaterialTheme.typography.headlineSmall)
            Row {
                TextButton(onClick = onOpenFriends) { Text("친구 관리") }
                TextButton(
                    onClick = { viewModel.load(userId) },
                    enabled = !isLoading
                ) {
                    Text("새로고침")
                }
            }
        }

        when {
            isLoading -> Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }

            errorMessage != null -> FeedMessage(
                text = errorMessage,
                modifier = Modifier.weight(1f),
                actionLabel = "다시 시도",
                onAction = { viewModel.load(userId) }
            )

            state.friendCount == 0 -> FeedMessage(
                text = "친구를 추가하면 인증 사진을 볼 수 있어요.",
                modifier = Modifier.weight(1f),
                actionLabel = "친구 추가",
                onAction = onOpenFriends
            )

            state.posts.isEmpty() -> FeedMessage(
                text = "친구가 아직 인증 사진을 올리지 않았어요.",
                modifier = Modifier.weight(1f)
            )

            else -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Text(
                        "친구들의 최근 인증 사진 ${state.posts.size}개",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    state.likeErrorMessage?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                items(state.posts, key = { it.id }) { post ->
                    FeedPostCard(
                        post = post,
                        like = state.likes[post.id],
                        isLiking = post.id in state.likingIds,
                        onToggleLike = { viewModel.toggleLike(post.id) },
                        onOpenLikers = { viewModel.openLikers(post.id) }
                    )
                }
            }
        }

        TextButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("돌아가기")
        }
    }

    state.likersDialog?.takeIf { isCurrentUser }?.let { dialog ->
        LikersDialog(dialog = dialog, onDismiss = viewModel::closeLikers)
    }
}

@Composable
private fun LikersDialog(dialog: LikersDialogState, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        title = { Text("하트 누른 친구") },
        text = {
            when {
                dialog.isLoading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }

                dialog.errorMessage != null -> Text(dialog.errorMessage)

                dialog.likers.isEmpty() -> Text("아직 하트를 누른 친구가 없어요.")

                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    dialog.likers.forEach { liker ->
                        Text("♥ ${liker.nickname}", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    )
}

@Composable
private fun FeedMessage(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Text(text, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun FeedPostCard(
    post: FriendFeedPost,
    like: LikeState?,
    isLiking: Boolean,
    onToggleLike: () -> Unit,
    onOpenLikers: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(post.nickname, style = MaterialTheme.typography.titleMedium)
            Text(
                Instant.ofEpochMilli(post.takenAtMillis)
                    .atZone(ZoneId.systemDefault())
                    .format(feedTimeFormatter) + if (post.isLate) " · 늦게 인증" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val imageModifier = Modifier.fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)

            if (post.photoUrl.isNullOrBlank()) {
                Box(imageModifier, contentAlignment = Alignment.Center) {
                    Text("저장된 사진이 없어요")
                }
            } else {
                SubcomposeAsyncImage(
                    model = post.photoUrl,
                    contentDescription = "${post.nickname}님의 책상 인증 사진",
                    contentScale = ContentScale.Fit,
                    modifier = imageModifier,
                    loading = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp))
                        }
                    },
                    error = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("사진을 불러오지 못했어요")
                        }
                    }
                )
            }

            post.caption?.let { caption ->
                Text(caption, style = MaterialTheme.typography.bodyLarge)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = post.score?.let { "사진 유사도 ${it}점 (실험)" }
                        ?: "사진 유사도 점수 없음",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (post.isMine) {
                    MyLikeCount(like = like, onClick = onOpenLikers)
                } else {
                    LikeButton(
                        like = like,
                        enabled = like != null && !isLiking,
                        onClick = onToggleLike
                    )
                }
            }
        }
    }
}

/** 내 기록이 받은 하트 수. 누르면 누른 친구 목록 */
@Composable
private fun MyLikeCount(like: LikeState?, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(
            text = "♥" + (like?.let { " ${it.count}" } ?: ""),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error
        )
    }
}

/** 하트 버튼. like가 null이면 아직 개수를 모르는 상태 */
@Composable
private fun LikeButton(like: LikeState?, enabled: Boolean, onClick: () -> Unit) {
    val liked = like?.likedByMe == true
    TextButton(onClick = onClick, enabled = enabled) {
        Text(
            text = (if (liked) "♥" else "♡") + (like?.let { " ${it.count}" } ?: ""),
            style = MaterialTheme.typography.titleMedium,
            color = if (liked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private val feedTimeFormatter = DateTimeFormatter.ofPattern(
    "M월 d일 HH:mm",
    Locale.KOREAN
)