package com.tabtab.deskreal.camera

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tabtab.deskreal.ui.forest.ForestIcon
import com.tabtab.deskreal.ui.forest.ForestPalette

/** Firestore 규칙과 동일한 캡션 최대 길이. */
const val CAPTION_MAX_LENGTH = 30

data class CertificationSubmission(
    val uri: Uri,
    val takenAtMillis: Long,
    val score: Int?,
    val caption: String,
    val isPublic: Boolean
)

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
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(ForestPalette.Panel),
            contentAlignment = Alignment.Center
        ) {
            when {
                capturedBitmap != null -> Image(
                    capturedBitmap.asImageBitmap(), "Captured desk photo",
                    Modifier.fillMaxSize(), contentScale = ContentScale.Fit
                )
                capturedError != null -> Text(capturedError, Modifier.padding(24.dp),
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
                else -> CircularProgressIndicator(Modifier.size(28.dp), color = ForestPalette.Green)
            }
            if (referenceBitmap != null) {
                Column(
                    Modifier.align(Alignment.TopEnd).padding(12.dp).width(88.dp)
                        .clip(RoundedCornerShape(12.dp)).background(ForestPalette.Background)
                        .padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(referenceBitmap.asImageBitmap(), "Registered reference photo",
                        Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(9.dp)),
                        contentScale = ContentScale.Crop)
                    Text("Reference photo", style = MaterialTheme.typography.labelSmall,
                        color = ForestPalette.Muted, modifier = Modifier.padding(vertical = 3.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Today's desk", color = ForestPalette.Muted,
                style = MaterialTheme.typography.bodyMedium)
            when {
                isScoring -> Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                        color = ForestPalette.Green)
                    Text("Checking score", style = MaterialTheme.typography.bodySmall,
                        color = ForestPalette.Muted)
                }
                score != null -> Text("$score pts", color = ForestPalette.Green,
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                else -> Text("No score", color = ForestPalette.Muted,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!isScoring && score == null && capturedBitmap != null) {
            Text(if (isReferenceLoading) "Loading the reference photo." else "You can save it even without a score.",
                color = ForestPalette.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onRetake, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, ForestPalette.Line)) {
                Text("Retake", color = ForestPalette.Ink)
            }
            Button(onClick = onContinue, enabled = capturedBitmap != null && !isScoring,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)) {
                Text("Use this photo")
            }
        }
    }
}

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
    modifier: Modifier = Modifier,
    score: Int? = null
) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(20.dp))
            .background(ForestPalette.Panel), contentAlignment = Alignment.Center) {
            capturedBitmap?.let { bitmap ->
                Image(bitmap.asImageBitmap(), "Desk photo to save", Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit)
            }
            score?.let {
                Surface(Modifier.align(Alignment.BottomEnd).padding(12.dp),
                    shape = RoundedCornerShape(12.dp), color = ForestPalette.Background) {
                    Text("${it} pts", Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        color = ForestPalette.Green, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("Who can see it?", style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, color = ForestPalette.Ink)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrivacyOption("Friends", "friends", selected = isPublic, enabled = !isUploading,
                onClick = { onPublicChange(true) }, modifier = Modifier.weight(1f))
            PrivacyOption("Only me", "lock", selected = !isPublic, enabled = !isUploading,
                onClick = { onPublicChange(false) }, modifier = Modifier.weight(1f))
        }
        Text(if (isPublic) "Friends can see your photo and note, and leave a heart." else "Saved only to your history.",
            style = MaterialTheme.typography.bodySmall, color = ForestPalette.Muted)
        OutlinedTextField(
            value = caption,
            onValueChange = { onCaptionChange(it.replace("\n", " ").replace("\r", " ").take(CAPTION_MAX_LENGTH)) },
            label = { Text("Today's note (optional)") },
            placeholder = { Text("Add a line about today's desk.") },
            supportingText = { Text("${caption.length}/$CAPTION_MAX_LENGTH") },
            singleLine = true, enabled = !isUploading,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = ForestPalette.Panel,
                focusedContainerColor = ForestPalette.Panel,
                unfocusedBorderColor = ForestPalette.Line
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = onSubmit, enabled = capturedBitmap != null && !isUploading,
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
            if (isUploading) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
            } else {
                ForestIcon("check", Modifier.size(18.dp), MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
            }
            Text(if (isUploading) "Saving…" else "Save record")
        }
        TextButton(onClick = onBackToCompare, enabled = !isUploading,
            modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Review photo again") }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun PrivacyOption(
    label: String, icon: String, selected: Boolean, enabled: Boolean,
    onClick: () -> Unit, modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.clip(shape).background(if (selected) ForestPalette.Soft else ForestPalette.Background)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) ForestPalette.Green else ForestPalette.Line, shape)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 17.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        ForestIcon(icon, Modifier.size(19.dp), if (selected) ForestPalette.Green else ForestPalette.Muted)
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (selected) ForestPalette.Green else ForestPalette.Muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            style = MaterialTheme.typography.labelLarge)
    }
}
