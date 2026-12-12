package com.tabtab.deskreal.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.tabtab.deskreal.feed.CaptionEditDialog
import com.tabtab.deskreal.feed.DeleteRecordDialog
import com.tabtab.deskreal.feed.LikersDialog
import com.tabtab.deskreal.feed.RecordActionsMenu
import com.tabtab.deskreal.ui.forest.ForestIcon
import com.tabtab.deskreal.ui.forest.ForestPalette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 실제 인증 기록으로 구성한 화이트 포레스트 달력. */
@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
    onRecordDeleted: (Long) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var visibilityChoice by remember { mutableStateOf<CertificationRecord?>(null) }
    val selectedId = state.selectedRecord?.id
    val currentOnRecordDeleted by rememberUpdatedState(onRecordDeleted)
    var editingId by remember(selectedId) { mutableStateOf<String?>(null) }
    var deletingId by remember(selectedId) { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedId) { visibilityChoice = null }
    LaunchedEffect(viewModel) { viewModel.refresh() }
    BackHandler(enabled = !embedded, onBack = onBack)
    Column(modifier.fillMaxSize().background(ForestPalette.Background)
        .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("My history", fontSize = 28.sp, fontWeight = FontWeight.Bold,
                color = ForestPalette.Ink, letterSpacing = (-1).sp)
            if (!state.isLoading && state.errorMessage == null) {
                Text("${state.month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)} · ${state.records.size} days logged",
                    style = MaterialTheme.typography.bodySmall, color = ForestPalette.Muted)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MonthHeader(state.month, state.canGoNext, viewModel::showPreviousMonth, viewModel::showNextMonth)
            WeekdayRow()
            MonthGrid(state.month, state.records.keys, state.selectedDate, viewModel::selectDate)
        }
        when {
            state.isLoading -> Box(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), color = ForestPalette.Green, strokeWidth = 2.dp)
            }
            state.errorMessage != null -> Column(Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.errorMessage.orEmpty(), color = ForestPalette.Muted, textAlign = TextAlign.Center)
                TextButton(onClick = viewModel::refresh) { Text("Try again") }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DayDetail(
                    date = state.selectedDate,
                    record = state.selectedRecord,
                    likeCount = state.selectedLikeCount,
                    isSavingRecord = state.isSavingRecord,
                    onOpenLikers = viewModel::openLikers,
                    onVisibility = { visibilityChoice = state.selectedRecord },
                    onEdit = { editingId = selectedId },
                    onDelete = { deletingId = selectedId }
                )
                (state.postError ?: state.visibilityError)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!embedded) {
            TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Back")
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.closeLikers() }
    }
    state.likersDialog?.let { dialog ->
        LikersDialog(dialog, onDismiss = viewModel::closeLikers)
    }
    state.selectedRecord?.let { record ->
        if (editingId == record.id) {
            CaptionEditDialog(record.caption.orEmpty(), onDismiss = { editingId = null }) { text ->
                editingId = null
                viewModel.updateCaption(record.id, text)
            }
        }
        if (deletingId == record.id) {
            DeleteRecordDialog(onDismiss = { deletingId = null }) {
                deletingId = null
                viewModel.deleteRecord(record.id) { currentOnRecordDeleted(it) }
            }
        }
    }
    visibilityChoice?.let { record ->
        AlertDialog(onDismissRequest = { visibilityChoice = null },
            containerColor = ForestPalette.Background,
            title = { Text(if (record.isPublic) "Make it private?" else "Share with friends?") },
            text = { Text(if (record.isPublic) "This record will be hidden from the friends feed."
            else "Friends will be able to see the photo and caption.") },
            confirmButton = { TextButton(onClick = {
                if (state.selectedRecord?.id == record.id) viewModel.updateVisibility(!record.isPublic)
                visibilityChoice = null
            }) { Text(if (record.isPublic) "Only me" else "Friends") } },
            dismissButton = { TextButton(onClick = { visibilityChoice = null }) { Text("Cancel") } })
    }
}

@Composable
private fun MonthHeader(month: YearMonth, canGoNext: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Text("${month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)} ${month.year}", style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold, color = ForestPalette.Ink)
        Row {
            IconButton(onClick = onPrevious, modifier = Modifier.semantics { contentDescription = "Previous month" }) {
                ForestIcon("back", Modifier.size(20.dp))
            }
            IconButton(onClick = onNext, enabled = canGoNext,
                modifier = Modifier.semantics { contentDescription = "Next month" }) {
                ForestIcon("arrow", Modifier.size(20.dp),
                    tint = if (canGoNext) ForestPalette.Ink else ForestPalette.Line)
            }
        }
    }
}

@Composable
private fun WeekdayRow() {
    Row(Modifier.fillMaxWidth()) {
        listOf("M", "T", "W", "T", "F", "S", "S").forEach {
            Text(it, Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium, color = ForestPalette.Muted)
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, recordDates: Set<LocalDate>, selectedDate: LocalDate?,
                      onSelect: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    val cells = List<LocalDate?>(month.atDay(1).dayOfWeek.value - 1) { null } +
            (1..month.lengthOfMonth()).map { month.atDay(it) }
    Column {
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (date != null) DayCell(date, date in recordDates, date == selectedDate,
                            date == today, date.isAfter(today)) { onSelect(date) }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, hasRecord: Boolean, isSelected: Boolean, isToday: Boolean,
                    isFuture: Boolean, onClick: () -> Unit) {
    val foreground = when {
        isSelected -> Color.White
        isFuture -> ForestPalette.Muted.copy(alpha = .32f)
        else -> ForestPalette.Ink
    }
    Box(Modifier.fillMaxSize().padding(3.dp).clip(CircleShape)
        .background(if (isSelected) ForestPalette.Green else Color.Transparent)
        .then(if (isToday && !isSelected) Modifier.border(1.dp, ForestPalette.Line, CircleShape) else Modifier)
        .clickable(enabled = !isFuture, onClick = onClick)
        .semantics {
            contentDescription = "${date.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)} ${date.dayOfMonth}" +
                    if (hasRecord) ", certification recorded" else ", no certification"
            selected = isSelected
        }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.dayOfMonth.toString(), color = foreground,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(3.dp))
            Box(Modifier.size(4.dp).clip(CircleShape).background(
                if (!hasRecord) Color.Transparent else if (isSelected) Color.White else ForestPalette.Green))
        }
    }
}

@Composable
private fun DayDetail(
    date: LocalDate?,
    record: CertificationRecord?,
    likeCount: Int?,
    isSavingRecord: Boolean,
    onOpenLikers: () -> Unit,
    onVisibility: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .border(1.dp, ForestPalette.Line, RoundedCornerShape(20.dp))) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 18.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                date?.format(dayFormatter) ?: "Select a date",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = ForestPalette.Ink
            )
            if (record != null) RecordActionsMenu(isSavingRecord, onEdit, onDelete)
        }
        if (record == null) {
            Column(Modifier.fillMaxWidth().height(155.dp).background(ForestPalette.Panel),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                ForestIcon("camera", Modifier.size(28.dp), ForestPalette.Muted)
                Text(if (date == null) "Dates with a dot have a record." else "No photo record on this date.",
                    style = MaterialTheme.typography.bodyMedium, color = ForestPalette.Muted)
            }
        } else {
            SubcomposeAsyncImage(model = record.photoUrl,
                contentDescription = "Desk photo for ${date?.format(dayFormatter)}", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(ForestPalette.Panel),
                loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = ForestPalette.Green, strokeWidth = 2.dp)
                } },
                error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (record.photoUrl.isNullOrBlank()) "No saved photo" else "Couldn't load the photo",
                        style = MaterialTheme.typography.bodySmall, color = ForestPalette.Muted)
                } })
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(record.time.format(timeFormatter), color = ForestPalette.Muted,
                            style = MaterialTheme.typography.bodySmall)
                        if (record.isLate) Text("Late", Modifier.clip(RoundedCornerShape(6.dp))
                            .background(ForestPalette.Soft).padding(horizontal = 7.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall, color = ForestPalette.Muted)
                    }
                    record.score?.let { Text("${it} pts", color = ForestPalette.Green,
                        fontWeight = FontWeight.Bold, fontSize = 20.sp) }
                }
                record.caption?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = ForestPalette.Ink)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    if (record.isPublic) {
                        val hasLikes = (likeCount ?: 0) > 0
                        TextButton(
                            onClick = onOpenLikers,
                            enabled = !isSavingRecord,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.semantics {
                                contentDescription = "View who sent hearts"
                            }
                        ) {
                            ForestIcon(
                                name = if (hasLikes) "heartFilled" else "heart",
                                modifier = Modifier.size(16.dp),
                                tint = if (hasLikes) ForestPalette.Green else ForestPalette.Muted
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(likeCount?.toString() ?: "…")
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ForestIcon("lock", Modifier.size(16.dp), ForestPalette.Muted)
                            Text("Only me", style = MaterialTheme.typography.labelSmall,
                                color = ForestPalette.Muted)
                        }
                    }
                    TextButton(onClick = onVisibility, enabled = !isSavingRecord,
                        contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("Visibility",
                            style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.width(4.dp))
                        ForestIcon("edit", Modifier.size(14.dp), ForestPalette.Green)
                    }
                }
            }
        }
    }
}

private val dayFormatter = DateTimeFormatter.ofPattern("MMM d (E)", Locale.ENGLISH)
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
