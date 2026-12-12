package com.tabtab.deskreal.challenge

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tabtab.deskreal.ui.forest.ForestPalette
import java.time.DayOfWeek
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * 무작위 알림을 받을지, 어느 요일 몇 시~몇 시 사이에 받을지 정하는 카드.
 * 프로필 화면에서 기준 사진을 등록하기 전에도, 등록한 뒤에도 같은 카드로 바꾼다.
 *
 * 저장하면 이 기기의 계정별 설정에 기록하고 [onSaved]를 부른다.
 * 호출한 쪽은 [MissionAlarmGate.sync]를 다시 실행해 알림을 새로 예약한다.
 */
@Composable
fun AlarmSettingsCard(
    uid: String,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val initial = remember(uid) { MissionAlarmSettingsStore.load(context, uid) }

    // 마지막으로 저장한 값과 지금 고치는 값
    var saved by remember(uid) { mutableStateOf(initial) }
    var enabled by rememberSaveable(uid) { mutableStateOf(initial.enabled) }
    var daysMask by rememberSaveable(uid) { mutableStateOf(initial.daysMask) }
    // 휠은 10분 단위, 23:50까지 고른다.
    var startMinute by rememberSaveable(uid) { mutableStateOf(initial.startMinute / WHEEL_MINUTE_STEP * WHEEL_MINUTE_STEP) }
    var endMinute by rememberSaveable(uid) { mutableStateOf(initial.endMinute.coerceAtMost(MAX_WHEEL_MINUTE)) }
    var justSaved by remember(uid) { mutableStateOf(false) }

    val draft = MissionAlarmSettings(
        enabled = enabled,
        days = MissionAlarmSettings.daysFromMask(daysMask),
        startMinute = startMinute,
        endMinute = endMinute
    )
    val timeValid = endMinute - startMinute >= MissionAlarmSettings.MIN_WINDOW_MINUTES
    val changed = draft.sanitized() != saved
    // 켜져 있는데 요일을 하나도 안 골랐거나 끝이 시작보다 빠르면 저장할 수 없다.
    val canSave = changed && (!enabled || (draft.days.isNotEmpty() && timeValid))

    LaunchedEffect(changed) { if (changed) justSaved = false }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ForestPalette.Panel, RoundedCornerShape(20.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Random alerts", fontWeight = FontWeight.SemiBold)
                Text(
                    if (enabled) "You'll get one alert a day at a random time within your chosen days and window."
                    else "No alerts. You can still certify once a day, anytime.",
                    color = ForestPalette.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { enabled = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = ForestPalette.Green
                ),
                modifier = Modifier.semantics { contentDescription = "Receive random alerts" }
            )
        }

        if (enabled) {
            Text("Days", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.values().forEach { day ->
                    val bit = 1 shl (day.value - 1)
                    DayChip(
                        day = day,
                        isSelected = (daysMask and bit) != 0,
                        onClick = { daysMask = daysMask xor bit },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (draft.days.isEmpty()) {
                Text(
                    "Pick at least one day.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Text("Time window", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TimeColumn("Start", startMinute, { startMinute = it }, Modifier.weight(1f))
                TimeColumn("End", endMinute, { endMinute = it }, Modifier.weight(1f))
            }
            if (!timeValid) {
                Text(
                    "The end time must be later than the start.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (draft.days.isNotEmpty()) {
                Text(
                    "Alerts: " + draft.summary(),
                    color = ForestPalette.Green,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Button(
            onClick = {
                MissionAlarmSettingsStore.save(context, uid, draft)
                saved = draft.sanitized()
                justSaved = true
                onSaved()
            },
            enabled = canSave,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
        ) { Text("Save") }

        if (justSaved) {
            Text(
                if (saved.isActive) "Saved. Applies from the next alert." else "Saved. You won't get alerts.",
                color = ForestPalette.Muted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun DayChip(day: DayOfWeek, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (isSelected) ForestPalette.Green else ForestPalette.Background)
            .border(BorderStroke(1.dp, if (isSelected) ForestPalette.Green else ForestPalette.Line), shape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = day.name.lowercase().replaceFirstChar { it.uppercase() }
                selected = isSelected
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            day.koreanShort(),
            color = if (isSelected) Color.White else ForestPalette.Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private const val WHEEL_MINUTE_STEP = 10
private const val MAX_WHEEL_MINUTE = 23 * 60 + 50
private const val WHEEL_VISIBLE_ROWS = 5
private val WHEEL_ROW_HEIGHT = 40.dp
private val HOURS = List(24) { "%02d".format(it) }
private val MINUTES = List(60 / WHEEL_MINUTE_STEP) { "%02d".format(it * WHEEL_MINUTE_STEP) }

/** "시작" 또는 "끝" 하나. 시와 분(10분 단위)을 위아래로 돌려 고른다. */
@Composable
private fun TimeColumn(label: String, minute: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val hour = (minute / 60).coerceIn(0, 23)
    val minuteIndex = ((minute % 60) / WHEEL_MINUTE_STEP).coerceIn(0, MINUTES.lastIndex)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(label, color = ForestPalette.Muted, style = MaterialTheme.typography.bodyMedium)
        Box(
            Modifier.fillMaxWidth().height(WHEEL_ROW_HEIGHT * WHEEL_VISIBLE_ROWS),
            contentAlignment = Alignment.Center
        ) {
            // 가운데 선택 띠
            Box(
                Modifier.fillMaxWidth().height(WHEEL_ROW_HEIGHT)
                    .background(ForestPalette.Soft, RoundedCornerShape(12.dp))
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Wheel(
                    items = HOURS,
                    selectedIndex = hour,
                    onSelected = { onChange(it * 60 + minuteIndex * WHEEL_MINUTE_STEP) },
                    description = "$label hours",
                    modifier = Modifier.width(52.dp)
                )
                Text(":", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ForestPalette.Ink)
                Wheel(
                    items = MINUTES,
                    selectedIndex = minuteIndex,
                    onSelected = { onChange(hour * 60 + it * WHEEL_MINUTE_STEP) },
                    description = "$label minutes",
                    modifier = Modifier.width(52.dp)
                )
            }
        }
    }
}

/**
 * 위아래로 밀면 한 칸씩 맞춰 멈추는 선택 휠. 가운데 칸이 선택된 값이다.
 * 가운데에서 멀수록 흐리게 보인다. 칸을 누르면 그 칸으로 움직인다.
 */
@Composable
private fun Wheel(
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    description: String,
    modifier: Modifier = Modifier
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val scope = rememberCoroutineScope()
    val rowPx = with(LocalDensity.current) { WHEEL_ROW_HEIGHT.toPx() }
    val currentOnSelected by rememberUpdatedState(onSelected)

    // 지금 가운데에 있는 칸. 위쪽 여백 덕분에 "맨 위 칸"이 곧 가운데 칸이다.
    val center by remember {
        derivedStateOf {
            val half = if (state.firstVisibleItemScrollOffset > rowPx / 2) 1 else 0
            (state.firstVisibleItemIndex + half).coerceIn(0, items.lastIndex)
        }
    }

    // 멈추면 고른 값을 알린다.
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }
            .filter { !it }
            .collect { currentOnSelected(center) }
    }
    // 바깥에서 값이 바뀌면 휠도 따라간다.
    LaunchedEffect(selectedIndex) {
        if (!state.isScrollInProgress && selectedIndex != center) state.animateScrollToItem(selectedIndex)
    }

    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(vertical = WHEEL_ROW_HEIGHT * (WHEEL_VISIBLE_ROWS / 2)),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .height(WHEEL_ROW_HEIGHT * WHEEL_VISIBLE_ROWS)
            .semantics { contentDescription = description }
    ) {
        items(items.size) { index ->
            val distance = kotlin.math.abs(index - center)
            Box(
                Modifier.height(WHEEL_ROW_HEIGHT).fillMaxWidth()
                    .clickable { scope.launch { state.animateScrollToItem(index) } },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    items[index],
                    fontSize = if (distance == 0) 22.sp else 18.sp,
                    fontWeight = if (distance == 0) FontWeight.SemiBold else FontWeight.Normal,
                    color = ForestPalette.Ink.copy(alpha = when (distance) { 0 -> 1f; 1 -> 0.5f; else -> 0.22f })
                )
            }
        }
    }
}
