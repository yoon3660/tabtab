package com.tabtab.deskreal.score

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 임시 테스트 화면: 갤러리에서 사진 두 장을 골라 정리 점수를 확인한다. 카메라가 연결되면 삭제. */
@Composable
fun ScoreTestScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val calculator = remember { SimpleScoreCalculator() }
    // 비교용 새 방식. 실제 인증 점수에는 아직 쓰지 않는다
    val visibilityCalculator = remember { DeskVisibilityScoreCalculator() }

    var reference by remember { mutableStateOf<Bitmap?>(null) }
    var mission by remember { mutableStateOf<Bitmap?>(null) }
    var score by remember { mutableStateOf<ScoreDetail?>(null) }
    var visibility by remember { mutableStateOf<DeskVisibilityMeter.Result?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val imageOnly = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    val pickReference = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching { loadBitmap(context, uri) }
                .onSuccess { reference = it; score = null; visibility = null; error = null }
                .onFailure { error = "Couldn't load the photo" }
        }
    }
    val pickMission = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching { loadBitmap(context, uri) }
                .onSuccess { mission = it; score = null; visibility = null; error = null }
                .onFailure { error = "Couldn't load the photo" }
        }
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Tidiness score test", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PhotoSlot(
                label = "Reference photo",
                bitmap = reference,
                onPick = { pickReference.launch(imageOnly) },
                modifier = Modifier.weight(1f)
            )
            PhotoSlot(
                label = "Certification photo",
                bitmap = mission,
                onPick = { pickMission.launch(imageOnly) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(24.dp))
        Button(
            enabled = reference != null && mission != null,
            onClick = {
                val a = reference
                val b = mission
                if (a != null && b != null) scope.launch {
                    score = calculator.measure(a, b)
                    visibility = visibilityCalculator.measure(a, b)
                }
            }
        ) { Text("Calculate score") }

        Spacer(Modifier.height(16.dp))
        score?.let {
            Text("Previous method", style = MaterialTheme.typography.titleSmall)
            Text("${it.score} pts", style = MaterialTheme.typography.displayMedium)
            // 점수 구간을 맞출 때 참고하는 값
            Text(
                text = "Changed area %.1f%%".format(it.changedPercent),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))
            Text("New method (visible desk, for comparison)", style = MaterialTheme.typography.titleSmall)
            val v = visibility
            if (v == null) {
                Text("Couldn't compare the desk surfaces in these photos.", color = MaterialTheme.colorScheme.error)
            } else {
                Text("${v.score} pts", style = MaterialTheme.typography.displayMedium)
                Text(
                    text = "Newly covered desk %.1f%% · added edges %.1f%%p".format(v.coveredPercent, v.addedEdgePercent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Desk visible: reference %.0f%% → today %.0f%%".format(v.reference.visible * 100, v.mission.visible * 100),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun PhotoSlot(
    label: String,
    bitmap: Bitmap?,
    onPick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = label,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onPick) { Text("Choose $label") }
    }
}