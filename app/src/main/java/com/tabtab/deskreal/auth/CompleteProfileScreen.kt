package com.tabtab.deskreal.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.tabtab.deskreal.ui.forest.ForestPalette

@Composable
fun CompleteProfileScreen(viewModel: AuthViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    var nickname by rememberSaveable { mutableStateOf("") }
    AuthLayout(modifier, subtitle = "닉네임을 정하면 바로 시작할 수 있어요.") {
        OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("닉네임 (2~12자)") },
            singleLine = true, enabled = !state.isLoading, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
        ErrorText(state.errorMessage)
        Spacer(Modifier.height(24.dp))
        SubmitButton("가입 완료", state.isLoading) { viewModel.completeProfile(nickname) }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = viewModel::logout, enabled = !state.isLoading, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("다른 계정으로 로그인", color = ForestPalette.Muted)
        }
    }
}