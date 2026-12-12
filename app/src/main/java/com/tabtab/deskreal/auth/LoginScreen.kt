package com.tabtab.deskreal.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tabtab.deskreal.ui.forest.ForestIcon
import com.tabtab.deskreal.ui.forest.ForestPalette

@Composable
fun LoginScreen(viewModel: AuthViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    AuthLayout(modifier = modifier) {
        EmailField(email, { email = it }, !state.isLoading)
        Spacer(Modifier.height(14.dp))
        PasswordField(password, { password = it }, !state.isLoading, ImeAction.Done)
        ErrorText(state.errorMessage)
        Spacer(Modifier.height(24.dp))
        SubmitButton("Log in", state.isLoading) { viewModel.login(email, password) }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = viewModel::showSignUp, enabled = !state.isLoading, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("No account? · Sign up", color = ForestPalette.Muted)
        }
    }
}

@Composable
internal fun AuthLayout(modifier: Modifier = Modifier, subtitle: String = "Your desk, right now.", content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(ForestPalette.Background).imePadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.Start) {
            Box(Modifier.size(52.dp).background(ForestPalette.Soft, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                ForestIcon("scan", Modifier.size(28.dp), ForestPalette.Green)
            }
            Spacer(Modifier.height(20.dp))
            Text("DeskReal", fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = ForestPalette.Ink, letterSpacing = (-1.5).sp)
            Spacer(Modifier.height(8.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = ForestPalette.Muted)
            Spacer(Modifier.height(38.dp))
            content()
        }
    }
}

@Composable
internal fun EmailField(value: String, onValueChange: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(value = value, onValueChange = onValueChange, label = { Text("Email") },
        placeholder = { Text("name@example.com") }, singleLine = true, enabled = enabled, shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun PasswordField(value: String, onValueChange: (String) -> Unit, enabled: Boolean, imeAction: ImeAction, label: String = "Password") {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(value = value, onValueChange = onValueChange, label = { Text(label) }, singleLine = true,
        enabled = enabled, shape = RoundedCornerShape(14.dp),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { TextButton(onClick = { visible = !visible }, enabled = enabled) { Text(if (visible) "Hide" else "Show", fontSize = 12.sp) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction), modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun ErrorText(message: String?) {
    if (message == null) return
    Spacer(Modifier.height(12.dp))
    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun SubmitButton(text: String, isLoading: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = !isLoading, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
        if (isLoading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}