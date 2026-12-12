package com.tabtab.deskreal.challenge

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * 앱을 쓰는 중에 무작위 알림이 도착했을 때 띄우는 팝업.
 * 남은 시간을 보여 주고 바로 촬영하러 갈 수 있다.
 */
@Composable
fun MissionArrivedDialog(
    state: MissionUiState,
    onShoot: () -> Unit,
    onLater: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onLater,
        title = {
            Text(
                text = "Now, DeskReal!",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Capture your desk within 5 minutes.",
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = formatRemaining(state.remainingMillis),
                    style = MaterialTheme.typography.displayMedium
                )
            }
        },
        confirmButton = {
            Button(onClick = onShoot) { Text("Take photo now") }
        },
        dismissButton = {
            TextButton(onClick = onLater) { Text("Later") }
        }
    )
}

private fun formatRemaining(millis: Long): String {
    val totalSeconds = (millis.coerceAtLeast(0L) + 999) / 1000
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}