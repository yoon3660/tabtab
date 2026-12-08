package com.tabtab.deskreal.friend

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/** 친구 화면: 닉네임 검색, 받은 요청, 친구 목록 */
@Composable
fun FriendScreen(
    viewModel: FriendViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    var keyword by rememberSaveable { mutableStateOf("") }
    var friendToRemove by remember { mutableStateOf<Friend?>(null) }

    LaunchedEffect(Unit) { viewModel.load() }
    DisposableEffect(viewModel) {
        onDispose { viewModel.clear() }
    }
    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Text("친구", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))

        // 검색
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                label = { Text("닉네임 검색") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.search(keyword) }),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { viewModel.search(keyword) },
                enabled = !state.isWorking && !state.isLoading
            ) {
                Text("검색")
            }
        }

        state.message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }

        if (state.hasSearched) {
            Spacer(Modifier.height(8.dp))
            if (state.searchResults.isEmpty()) {
                GrayText("검색 결과가 없습니다.")
            }
            state.searchResults.forEach { result ->
                PersonRow(result.user.nickname) {
                    when (result.relation) {
                        Relation.FRIEND -> GrayText("친구")
                        Relation.SENT -> GrayText("요청 보냄")
                        Relation.RECEIVED -> GrayText("요청 받음")
                        Relation.NONE -> OutlinedButton(
                            onClick = { viewModel.sendRequest(result.user) },
                            enabled = !state.isWorking
                        ) { Text("친구 요청") }
                    }
                }
            }
        }

        if (state.isLoading) {
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        } else {
            SectionTitle("받은 요청 ${state.receivedRequests.size}")
            if (state.receivedRequests.isEmpty()) GrayText("받은 요청이 없습니다.")
            state.receivedRequests.forEach { request ->
                PersonRow(request.fromNickname) {
                    TextButton(onClick = { viewModel.reject(request) }, enabled = !state.isWorking) {
                        Text("거절")
                    }
                    Button(onClick = { viewModel.accept(request) }, enabled = !state.isWorking) {
                        Text("수락")
                    }
                }
            }

            SectionTitle("친구 ${state.friends.size}")
            if (state.friends.isEmpty()) GrayText("아직 친구가 없습니다.")
            state.friends.forEach { friend ->
                PersonRow(friend.nickname) {
                    TextButton(onClick = { friendToRemove = friend }, enabled = !state.isWorking) {
                        Text("삭제")
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("돌아가기")
        }
    }

    friendToRemove?.let { friend ->
        AlertDialog(
            onDismissRequest = { friendToRemove = null },
            title = { Text("친구 삭제") },
            text = { Text("${friend.nickname}님을 친구에서 삭제할까요?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeFriend(friend)
                    friendToRemove = null
                }) { Text("삭제") }
            },
            dismissButton = {
                TextButton(onClick = { friendToRemove = null }) { Text("취소") }
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(24.dp))
    Text(text, style = MaterialTheme.typography.titleMedium)
    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun PersonRow(nickname: String, actions: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(nickname, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

/** 상태 표시나 빈 목록 안내용 회색 글씨 */
@Composable
private fun GrayText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
}
