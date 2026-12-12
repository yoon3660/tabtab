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
    AuthLayout(modifier, subtitle = "Share your desk moments together.") {
        EmailField(email, { email = it }, !state.isLoading)
        Spacer(Modifier.height(14.dp))
        PasswordField(password, { password = it }, !state.isLoading, ImeAction.Next, "Password (6+ characters)")
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("Nickname") },
            placeholder = { Text("Name your friends will see") }, supportingText = { Text("2-12 chars · letters, numbers, _") },
            singleLine = true, enabled = !state.isLoading, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
        ErrorText(state.errorMessage)
        Spacer(Modifier.height(20.dp))
        SubmitButton("Sign up", state.isLoading) { viewModel.signUp(email, password, nickname) }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = viewModel::showLogin, enabled = !state.isLoading, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Already have an account? · Log in", color = ForestPalette.Muted)
        }
        Spacer(Modifier.height(12.dp))
        Text("After signing up, add a reference photo to start mission alerts.", style = MaterialTheme.typography.bodySmall, color = ForestPalette.Muted)
    }
}