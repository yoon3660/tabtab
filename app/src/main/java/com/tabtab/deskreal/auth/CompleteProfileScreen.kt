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
    AuthLayout(modifier, subtitle = "Choose a nickname and you're ready to go.") {
        OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("Nickname (2-12 chars)") },
            singleLine = true, enabled = !state.isLoading, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
        ErrorText(state.errorMessage)
        Spacer(Modifier.height(24.dp))
        SubmitButton("Finish sign-up", state.isLoading) { viewModel.completeProfile(nickname) }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = viewModel::logout, enabled = !state.isLoading, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Log in with another account", color = ForestPalette.Muted)
        }
    }
}