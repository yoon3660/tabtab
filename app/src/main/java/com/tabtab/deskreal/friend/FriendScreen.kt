package com.tabtab.deskreal.friend

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tabtab.deskreal.ui.forest.ForestAvatar
import com.tabtab.deskreal.ui.forest.ForestIcon
import com.tabtab.deskreal.ui.forest.ForestPalette

@Composable
fun FriendScreen(viewModel: FriendViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    var keyword by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(0) }
    var friendToRemove by remember { mutableStateOf<Friend?>(null) }
    val enabled = !state.isLoading && !state.isWorking
    LaunchedEffect(Unit) { viewModel.load() }
    DisposableEffect(viewModel) { onDispose { viewModel.clear() } }
    BackHandler(onBack = onBack)
    Column(modifier.fillMaxSize().background(ForestPalette.Background).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "Back" }) { ForestIcon("back") }
            Text("Manage friends", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = viewModel::load, enabled = enabled) { Text("Refresh", fontSize = 12.sp) }
        }
        Row(Modifier.fillMaxWidth().background(ForestPalette.Panel, RoundedCornerShape(14.dp)).padding(4.dp)) {
            listOf("My friends", "Find friends", "Received").forEachIndexed { index, title ->
                Row(Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(11.dp))
                    .background(if (tab == index) ForestPalette.Soft else ForestPalette.Panel)
                    .clickable { tab = index }, horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 12.sp, fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Medium,
                        color = if (tab == index) ForestPalette.Green else ForestPalette.Muted)
                    if (index == 2 && state.receivedRequests.isNotEmpty()) {
                        Spacer(Modifier.width(4.dp))
                        Text(state.receivedRequests.size.toString(), fontSize = 11.sp, color = ForestPalette.Green)
                    }
                }
            }
        }
        state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ForestPalette.Green) }
        if (state.isWorking) LinearProgressIndicator(Modifier.fillMaxWidth())
        when {
            state.isLoading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp))
            }
            else -> LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)) {
                when (tab) {
                    0 -> {
                        item { Text("Friends ${state.friends.size}", style = MaterialTheme.typography.titleMedium) }
                        if (state.friends.isEmpty()) item {
                            FriendEmpty("No friends yet.")
                            Button(onClick = { tab = 1 }, modifier = Modifier.fillMaxWidth()) { Text("Find friends") }
                        }
                        items(state.friends, key = { it.friendUid }) { friend ->
                            FriendPerson(friend.nickname) {
                                TextButton(onClick = { friendToRemove = friend }, enabled = enabled) {
                                    Text("Delete", color = ForestPalette.Muted, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    1 -> {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(keyword, { keyword = it }, label = { Text("Search nickname") }, singleLine = true,
                                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), enabled = enabled,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { if (enabled) viewModel.search(keyword) }))
                                Button(onClick = { viewModel.search(keyword) }, enabled = enabled) { Text("Search") }
                            }
                        }
                        if (state.hasSearched && state.searchResults.isEmpty()) item { FriendEmpty("No results.") }
                        if (!state.hasSearched) item { FriendEmpty("Search for a friend's nickname.") }
                        items(state.searchResults, key = { it.user.uid }) { result ->
                            FriendPerson(result.user.nickname) {
                                when (result.relation) {
                                    Relation.FRIEND -> FriendStatus("Friend")
                                    Relation.SENT -> FriendStatus("Request sent")
                                    Relation.RECEIVED -> TextButton(onClick = { tab = 2 }) { Text("View request", fontSize = 12.sp) }
                                    Relation.NONE -> OutlinedButton(onClick = { viewModel.sendRequest(result.user) }, enabled = enabled,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) { Text("Add friend", fontSize = 12.sp) }
                                }
                            }
                        }
                        if (state.sentRequests.isNotEmpty()) item {
                            Text("Sent requests: ${state.sentRequests.size}", color = ForestPalette.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    2 -> {
                        item { Text("Received ${state.receivedRequests.size}", style = MaterialTheme.typography.titleMedium) }
                        if (state.receivedRequests.isEmpty()) item { FriendEmpty("No requests yet.") }
                        items(state.receivedRequests, key = { it.fromUid }) { request ->
                            FriendPerson(request.fromNickname) {
                                TextButton(onClick = { viewModel.reject(request) }, enabled = enabled,
                                    contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Decline", fontSize = 12.sp) }
                                Button(onClick = { viewModel.accept(request) }, enabled = enabled,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) { Text("Accept", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
    friendToRemove?.let { friend ->
        AlertDialog(onDismissRequest = { friendToRemove = null }, title = { Text("Remove friend") },
            text = { Text("Remove ${friend.nickname} from your friends?") },
            confirmButton = { TextButton(onClick = { viewModel.removeFriend(friend); friendToRemove = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { friendToRemove = null }) { Text("Cancel") } })
    }
}

@Composable
private fun FriendPerson(nickname: String, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().background(ForestPalette.Panel, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ForestAvatar(nickname, size = 36.dp)
        Text(nickname, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
private fun FriendStatus(text: String) { Text(text, color = ForestPalette.Muted, style = MaterialTheme.typography.bodySmall) }

@Composable
private fun FriendEmpty(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
        Text(text, color = ForestPalette.Muted, style = MaterialTheme.typography.bodyMedium)
    }
}