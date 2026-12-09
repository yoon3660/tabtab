package com.tabtab.deskreal.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.layout.ContentScale
import coil3.compose.SubcomposeAsyncImage

/** 캘린더 화면: 월 달력에 인증한 날을 표시하고, 날짜를 누르면 그날의 사진·점수를 보여 준다. */
@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    // 들어올 때마다 새로 읽는다
    LaunchedEffect(Unit) { viewModel.refresh() }
    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        MonthHeader(
            month = state.month,
            canGoNext = state.canGoNext,
            onPrevious = viewModel::showPreviousMonth,
            onNext = viewModel::showNextMonth
        )
        Spacer(Modifier.height(8.dp))
        WeekdayRow()
        MonthGrid(
            month = state.month,
            recordDates = state.records.keys,
            selectedDate = state.selectedDate,
            onSelect = viewModel::selectDate
        )

        Spacer(Modifier.height(12.dp))
        MonthSummary(
            records = state.records.values,
            isLoading = state.isLoading,
            errorMessage = state.errorMessage
        )

        Spacer(Modifier.height(16.dp))
        DayDetail(
            date = state.selectedDate,
            record = state.selectedRecord,
            likeCount = state.selectedLikeCount
        )

        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) { Text("돌아가기") }
    }
}

@Composable
private fun MonthHeader(
    month: YearMonth,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onPrevious) { Text("‹ 이전") }
        Text(
            text = "${month.year}년 ${month.monthValue}월",
            style = MaterialTheme.typography.titleLarge
        )
        TextButton(onClick = onNext, enabled = canGoNext) { Text("다음 ›") }
    }
}

@Composable
private fun WeekdayRow() {
    Row(modifier = Modifier.fillMaxWidth()) {
        listOf("일", "월", "화", "수", "목", "금", "토").forEach { label ->
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    recordDates: Set<LocalDate>,
    selectedDate: LocalDate?,
    onSelect: (LocalDate) -> Unit
) {
    val today = LocalDate.now()

    // 1일 앞의 빈 칸 수 (일요일 시작): 일=0, 월=1, ... 토=6
    val leadingBlanks = month.atDay(1).dayOfWeek.value % 7
    val cells: List<LocalDate?> =
        List<LocalDate?>(leadingBlanks) { null } +
                (1..month.lengthOfMonth()).map { month.atDay(it) }

    Column {
        cells.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                    ) {
                        if (date != null) {
                            DayCell(
                                date = date,
                                hasRecord = date in recordDates,
                                isSelected = date == selectedDate,
                                isToday = date == today,
                                isFuture = date.isAfter(today),
                                onClick = { onSelect(date) }
                            )
                        }
                    }
                }
                // 마지막 주의 남는 칸 채우기
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    hasRecord: Boolean,
    isSelected: Boolean,
    isToday: Boolean,
    isFuture: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val textColor = when {
        isSelected -> colors.onPrimary
        isFuture -> colors.onSurface.copy(alpha = 0.38f)
        else -> colors.onSurface
    }
    val dotColor = when {
        !hasRecord -> Color.Transparent
        isSelected -> colors.onPrimary
        else -> colors.primary
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(2.dp)
            .clip(CircleShape)
            .background(if (isSelected) colors.primary else Color.Transparent)
            .then(
                if (isToday && !isSelected) {
                    Modifier.border(1.dp, colors.primary, CircleShape)
                } else {
                    Modifier
                }
            )
            .clickable(enabled = !isFuture, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = date.dayOfMonth.toString(),
                color = textColor,
                style = MaterialTheme.typography.bodyMedium
            )
            // 인증한 날은 숫자 아래에 점으로 표시
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun MonthSummary(
    records: Collection<CertificationRecord>,
    isLoading: Boolean,
    errorMessage: String?
) {
    val text = when {
        isLoading -> "불러오는 중..."
        errorMessage != null -> errorMessage
        records.isEmpty() -> "이번 달 인증 기록이 없어요"
        else -> {
            val scores = records.mapNotNull { it.score }
            val average = if (scores.isEmpty()) null else scores.average().toInt()
            buildString {
                append("인증 ${records.size}일")
                if (average != null) append(" · 평균 ${average}점")
            }
        }
    }
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun DayDetail(date: LocalDate?, record: CertificationRecord?, likeCount: Int?) {
    if (date == null) {
        Text(
            text = "날짜를 선택하면 인증 기록을 볼 수 있어요",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium
        )
        return
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = date.format(dayFormatter),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(12.dp))

            if (record == null) {
                Text("이 날은 인증 기록이 없어요", style = MaterialTheme.typography.bodyMedium)
                return@Column
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                SubcomposeAsyncImage(
                    model = record.photoUrl,
                    contentDescription = "선택한 날짜의 책상 인증 사진",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    loading = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    },
                    error = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (record.photoUrl.isNullOrBlank()) {
                                    "저장된 사진이 없어요"
                                } else {
                                    "사진을 불러오지 못했어요"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
                // 공개 기록이면 사진 오른쪽 아래에 받은 하트 수
                if (record.isPublic) {
                    LikeBadge(
                        count = likeCount,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            record.caption?.let { caption ->
                Text(caption, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
            }

            Text(
                text = "인증 시각  ${record.time.format(timeFormatter)}" +
                    if (record.isLate) " · 늦게 인증" else "",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = record.score?.let {
                    "사진 유사도  ${it}점 (실험)"
                } ?: "사진 유사도  점수 없음",
                style = MaterialTheme.typography.bodyLarge
            )
            if (!record.isPublic) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "나만 보기",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 사진 위에 얹는 하트 수. count가 null이면 아직 불러오는 중 */
@Composable
private fun LikeBadge(count: Int?, modifier: Modifier = Modifier) {
    Text(
        text = "♥ " + (count?.toString() ?: "-"),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = Color.White,
        style = MaterialTheme.typography.labelLarge
    )
}

private val dayFormatter = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)