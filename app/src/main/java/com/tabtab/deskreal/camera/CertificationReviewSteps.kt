package com.tabtab.deskreal.camera

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** 피드 캡션 최대 길이 (docs/DB_SCHEMA.md의 caption과 같음) */
const val CAPTION_MAX_LENGTH = 30

/** 촬영 후 두 단계를 거쳐 제출하는 인증 한 건. */
data class CertificationSubmission(
    val uri: Uri,
    val takenAtMillis: Long,
    /** 비교 화면에서 보여 준 점수. 계산하지 못했으면 null */
    val score: Int?,
    val caption: String,
    /** 친구 피드에 올릴지 */
    val isPublic: Boolean
)

/**
 * 촬영 직후 1단계: 기준 사진(왼쪽)과 방금 찍은 사진(오른쪽), 점수를 한 화면에서 보여 주고
 * 이대로 제출할지 묻는다.
 */
@Composable
fun PhotoCompareStep(
    referenceBitmap: Bitmap?,
    isReferenceLoading: Boolean,
    capturedBitmap: Bitmap?,
    capturedError: String?,
    isScoring: Boolean,
    score: Int?,
    onRetake: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LabeledPhoto(
                label = "기준 사진",
                bitmap = referenceBitmap,
                placeholder = if (isReferenceLoading) null else "등록된 기준 사진이 없어요",
                modifier = Modifier.weight(1f)
            )
            LabeledPhoto(
                label = "오늘 사진",
                bitmap = capturedBitmap,
                placeholder = capturedError,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                isScoring -> {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(8.dp))
                    Text("점수를 계산하는 중이에요.", style = MaterialTheme.typography.bodyMedium)
                }

                score != null -> {
                    Text("정리 점수", style = MaterialTheme.typography.labelLarge)
                    Text("${score}점", style = MaterialTheme.typography.displayMedium)
                }

                else -> Text(
                    text = "점수를 계산하지 못했어요.\n점수 없이도 제출할 수 있어요.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        }

        Text(
            text = "이대로 제출할까요?",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(
                onClick = onRetake,
                modifier = Modifier.weight(1f)
            ) {
                Text("다시 촬영")
            }

            Button(
                onClick = onContinue,
                enabled = capturedBitmap != null && !isScoring,
                modifier = Modifier.weight(1f)
            ) {
                Text("이대로 제출")
            }
        }
    }
}

/**
 * 2단계: 찍은 사진 아래에 한 줄(캡션)을 적고 저장한다.
 */
@Composable
fun CaptionStep(
    capturedBitmap: Bitmap?,
    caption: String,
    onCaptionChange: (String) -> Unit,
    isPublic: Boolean,
    onPublicChange: (Boolean) -> Unit,
    isUploading: Boolean,
    onBackToCompare: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (capturedBitmap != null) {
                Image(
                    bitmap = capturedBitmap.asImageBitmap(),
                    contentDescription = "촬영한 책상 사진",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        OutlinedTextField(
            value = caption,
            onValueChange = { text ->
                // 줄바꿈 없이 최대 길이까지만 받는다
                onCaptionChange(text.replace("\n", " ").take(CAPTION_MAX_LENGTH))
            },
            label = { Text("오늘의 한 줄 (선택)") },
            placeholder = { Text("오늘의 책상에 한 줄을 더해 보세요") },
            supportingText = { Text("${caption.length}/$CAPTION_MAX_LENGTH") },
            singleLine = true,
            enabled = !isUploading,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("친구 피드에 올리기")
                Text(
                    text = if (isPublic) "친구들이 사진과 한 줄을 볼 수 있어요."
                    else "나의 기록에만 저장돼요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = isPublic,
                onCheckedChange = onPublicChange,
                enabled = !isUploading
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(
                onClick = onBackToCompare,
                enabled = !isUploading,
                modifier = Modifier.weight(1f)
            ) {
                Text("이전")
            }

            Button(
                onClick = onSubmit,
                enabled = capturedBitmap != null && !isUploading,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (isUploading) "저장 중…" else "제출")
            }
        }
    }
}

@Composable
private fun LabeledPhoto(
    label: String,
    bitmap: Bitmap?,
    placeholder: String?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            when {
                bitmap != null -> Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                placeholder != null -> Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(12.dp)
                )

                else -> CircularProgressIndicator()
            }
        }
    }
}