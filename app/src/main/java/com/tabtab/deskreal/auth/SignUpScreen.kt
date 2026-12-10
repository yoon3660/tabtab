package com.tabtab.deskreal.auth

import androidx.activity.compose.BackHandler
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
fun SignUpScreen(viewModel: AuthViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = !state.isLoading, onBack = viewModel::showLogin)
    AuthLayout(modifier, subtitle = "책상의 순간을 함께 남겨요.") {
        EmailField(email, { email = it }, !state.isLoading)
        Spacer(Modifier.height(14.dp))
        PasswordField(password, { password = it }, !state.isLoading, ImeAction.Next, "비밀번호 (6자 이상)")
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("닉네임") },
            placeholder = { Text("친구에게 보여질 이름") }, supportingText = { Text("2~12자 · 한글, 영문, 숫자, _") },
            singleLine = true, enabled = !state.isLoading, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
        ErrorText(state.errorMessage)
        Spacer(Modifier.height(20.dp))
        SubmitButton("회원가입", state.isLoading) { viewModel.signUp(email, password, nickname) }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = viewModel::showLogin, enabled = !state.isLoading, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("이미 계정이 있어요 · 로그인", color = ForestPalette.Muted)
        }
        Spacer(Modifier.height(12.dp))
        Text("가입 후 기준 사진을 등록하면 미션 알림이 시작돼요.", style = MaterialTheme.typography.bodySmall, color = ForestPalette.Muted)
    }
}