package com.zamannot.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zamannot.app.data.db.AlarmEntity
import com.zamannot.app.data.db.CalendarEventEntity
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.RepeatDays
import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.ui.theme.ZamanNotThemeTokens
import com.zamannot.app.ui.theme.tabular
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TR_ZONE_CAL: ZoneId get() = ZoneId.systemDefault()
private val MONTH_YEAR_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", TurkishTextUtils.TR_LOCALE)
private val SELECTED_DAY_FMT = DateTimeFormatter.ofPattern("d MMMM EEEE", TurkishTextUtils.TR_LOCALE)
private val WEEKDAY_HEADERS = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")

private data class DayDotIndicators(
    val hasMeeting: Boolean = false,
    val hasNotion: Boolean = false,
    val hasPersonal: Boolean = false
)

private sealed interface AgendaEntry {
    val sortMillis: Long
    val stableKey: String

    data class MeetingItem(val meeting: MeetingNoteEntity, override val sortMillis: Long) : AgendaEntry {
        override val stableKey: String = "agenda-meeting-${meeting.id}"
    }

    data class NotionDeadlineItem(val task: NotionTaskEntity, override val sortMillis: Long) : AgendaEntry {
        override val stableKey: String = "agenda-notion-${task.pageId}"
    }

    data class PersonalEventItem(val event: CalendarEventEntity, override val sortMillis: Long) : AgendaEntry {
        override val stableKey: String = "agenda-event-${event.id}"
    }

    data class StandaloneAlarmItem(val alarm: AlarmEntity, override val sortMillis: Long) : AgendaEntry {
        override val stableKey: String = "agenda-alarm-${alarm.id}"
    }
}

@Composable
fun CalendarScreen(
    meetings: List<MeetingNoteEntity>,
    notionTasks: List<NotionTaskEntity>,
    calendarEvents: List<CalendarEventEntity>,
    alarms: List<AlarmEntity>,
    defaultLeadMinutes: Int,
    onAddPersonalEvent: (title: String, notes: String, startTimeMillis: Long, createAlarm: Boolean, leadMinutes: Int, repeatDaysMask: Int) -> Unit,
    onDeletePersonalEvent: (CalendarEventEntity) -> Unit,
    onSetMeetingAlarm: (MeetingNoteEntity, Int) -> Unit,
    onRemoveMeetingAlarm: (MeetingNoteEntity) -> Unit,
    onSetNotionAlarm: (NotionTaskEntity) -> Unit,
    onToggleNotionCompleted: (String, Boolean) -> Unit,
    onToggleAlarmEnabled: (AlarmEntity, Boolean) -> Unit,
    onDeleteAlarm: (Long) -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val nowMillis = System.currentTimeMillis()
    val today = remember { LocalDate.now(TR_ZONE_CAL) }

    var selectedDateEpochDay by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var displayedYear by rememberSaveable { mutableIntStateOf(today.year) }
    var displayedMonthValue by rememberSaveable { mutableIntStateOf(today.monthValue) }
    var showAddEventDialog by remember { mutableStateOf(false) }

    val selectedDate = remember(selectedDateEpochDay) { LocalDate.ofEpochDay(selectedDateEpochDay) }
    val displayedMonth = remember(displayedYear, displayedMonthValue) {
        YearMonth.of(displayedYear, displayedMonthValue)
    }

    // Collect alarm IDs already linked to personal events so we do not duplicate them in the timeline.
    val linkedAlarmIds = remember(calendarEvents) {
        calendarEvents.mapNotNull { it.alarmId }.toSet()
    }

    val confirmedMeetings = remember(meetings) {
        meetings.filter { it.status == MeetingStatus.CONFIRMED.name && it.meetingTimeMillis != null }
    }
    val datedNotionTasks = remember(notionTasks) {
        notionTasks.filter { it.dueTimeMillis != null }
    }
    val standaloneManualAlarms = remember(alarms, linkedAlarmIds) {
        alarms.filter { it.sourceType == "MANUAL" && it.id !in linkedAlarmIds }
    }

    // Build per-day indicator map for all visible dates (including recurring events).
    val dayIndicators = remember(confirmedMeetings, datedNotionTasks, calendarEvents, standaloneManualAlarms, displayedMonth) {
        val map = mutableMapOf<LocalDate, DayDotIndicators>()
        confirmedMeetings.forEach { m ->
            val d = Instant.ofEpochMilli(m.meetingTimeMillis!!).atZone(TR_ZONE_CAL).toLocalDate()
            val cur = map[d] ?: DayDotIndicators()
            map[d] = cur.copy(hasMeeting = true)
        }
        datedNotionTasks.forEach { t ->
            val d = Instant.ofEpochMilli(t.dueTimeMillis!!).atZone(TR_ZONE_CAL).toLocalDate()
            val cur = map[d] ?: DayDotIndicators()
            map[d] = cur.copy(hasNotion = true)
        }
        val monthDays = (1..displayedMonth.lengthOfMonth()).map { displayedMonth.atDay(it) }
        calendarEvents.forEach { e ->
            val startDate = Instant.ofEpochMilli(e.startTimeMillis).atZone(TR_ZONE_CAL).toLocalDate()
            val cur = map[startDate] ?: DayDotIndicators()
            map[startDate] = cur.copy(hasPersonal = true)
            if (e.repeatDaysMask != 0) {
                monthDays.forEach { cellDate ->
                    if (!cellDate.isBefore(startDate) && RepeatDays.matchesDate(e.repeatDaysMask, cellDate)) {
                        val existing = map[cellDate] ?: DayDotIndicators()
                        map[cellDate] = existing.copy(hasPersonal = true)
                    }
                }
            }
        }
        standaloneManualAlarms.forEach { a ->
            val d = Instant.ofEpochMilli(a.triggerTimeMillis).atZone(TR_ZONE_CAL).toLocalDate()
            val cur = map[d] ?: DayDotIndicators()
            map[d] = cur.copy(hasPersonal = true)
        }
        map
    }

    // Build chronological agenda for selectedDate (including recurring events).
    val selectedDayAgenda = remember(selectedDate, confirmedMeetings, datedNotionTasks, calendarEvents, standaloneManualAlarms) {
        val items = mutableListOf<AgendaEntry>()
        confirmedMeetings.forEach { m ->
            val t = m.meetingTimeMillis ?: return@forEach
            if (Instant.ofEpochMilli(t).atZone(TR_ZONE_CAL).toLocalDate() == selectedDate) {
                items += AgendaEntry.MeetingItem(m, t)
            }
        }
        datedNotionTasks.forEach { task ->
            val due = task.dueTimeMillis ?: return@forEach
            if (Instant.ofEpochMilli(due).atZone(TR_ZONE_CAL).toLocalDate() == selectedDate) {
                items += AgendaEntry.NotionDeadlineItem(task, due)
            }
        }
        calendarEvents.forEach { event ->
            val startZdt = Instant.ofEpochMilli(event.startTimeMillis).atZone(TR_ZONE_CAL)
            val startDate = startZdt.toLocalDate()
            val matches = startDate == selectedDate || (
                event.repeatDaysMask != 0 &&
                    !selectedDate.isBefore(startDate) &&
                    RepeatDays.matchesDate(event.repeatDaysMask, selectedDate)
                )
            if (matches) {
                val displayMillis = selectedDate.atTime(startZdt.toLocalTime())
                    .atZone(TR_ZONE_CAL)
                    .toInstant()
                    .toEpochMilli()
                items += AgendaEntry.PersonalEventItem(event, displayMillis)
            }
        }
        standaloneManualAlarms.forEach { alarm ->
            if (Instant.ofEpochMilli(alarm.triggerTimeMillis).atZone(TR_ZONE_CAL).toLocalDate() == selectedDate) {
                items += AgendaEntry.StandaloneAlarmItem(alarm, alarm.triggerTimeMillis)
            }
        }
        items.sortedBy { it.sortMillis }
    }

    val alarmsById = remember(alarms) { alarms.associateBy { it.id } }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Month calendar card
            item(key = "month-calendar") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, extended.subtleBorder),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Month navigation header
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val prev = displayedMonth.minusMonths(1)
                                        displayedYear = prev.year
                                        displayedMonthValue = prev.monthValue
                                    }
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Önceki ay"
                                    )
                                }
                                Text(
                                    text = displayedMonth.atDay(1).format(MONTH_YEAR_FMT)
                                        .replaceFirstChar { it.titlecase(TurkishTextUtils.TR_LOCALE) },
                                    style = MaterialTheme.typography.titleMedium.tabular(),
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(
                                    onClick = {
                                        val next = displayedMonth.plusMonths(1)
                                        displayedYear = next.year
                                        displayedMonthValue = next.monthValue
                                    }
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Sonraki ay"
                                    )
                                }
                            }

                            TextButton(
                                onClick = {
                                    selectedDateEpochDay = today.toEpochDay()
                                    displayedYear = today.year
                                    displayedMonthValue = today.monthValue
                                }
                            ) {
                                Text("Bugün", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        // Weekday row (Monday-first Turkish)
                        Row(modifier = Modifier.fillMaxWidth()) {
                            WEEKDAY_HEADERS.forEach { dayLabel ->
                                Text(
                                    text = dayLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Month grid
                        val firstDay = displayedMonth.atDay(1)
                        val leadingEmpty = firstDay.dayOfWeek.value - 1 // Monday=1 -> 0
                        val daysInMonth = displayedMonth.lengthOfMonth()
                        val totalCells = ((leadingEmpty + daysInMonth + 6) / 7) * 7
                        val rows = totalCells / 7

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (rowIndex in 0 until rows) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    for (colIndex in 0 until 7) {
                                        val cellNumber = rowIndex * 7 + colIndex - leadingEmpty + 1
                                        if (cellNumber in 1..daysInMonth) {
                                            val cellDate = displayedMonth.atDay(cellNumber)
                                            val isSelected = cellDate == selectedDate
                                            val isToday = cellDate == today
                                            val dots = dayIndicators[cellDate]

                                            CalendarDayCell(
                                                dayOfMonth = cellNumber,
                                                isSelected = isSelected,
                                                isToday = isToday,
                                                dots = dots,
                                                onClick = { selectedDateEpochDay = cellDate.toEpochDay() },
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.weight(1f).height(48.dp))
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = extended.subtleBorder)

                        // Color legend
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                        ) {
                            LegendDotItem(color = extended.meetingAccent, label = "Plan")
                            LegendDotItem(color = extended.notionAccent, label = "Notion Bitiş")
                            LegendDotItem(color = extended.personalAccent, label = "Kişisel / Alarm")
                        }
                    }
                }
            }

            // 2. Selected Day Header
            item(key = "selected-day-header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Column {
                        val headerText = selectedDate.format(SELECTED_DAY_FMT)
                            .replaceFirstChar { it.titlecase(TurkishTextUtils.TR_LOCALE) }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            fontWeight = FontWeight.Bold
                        )
                        if (selectedDate == today) {
                            Text(
                                text = "Bugünkü programın",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = extended.surfaceInset
                    ) {
                        Text(
                            text = "${selectedDayAgenda.size} kayıt",
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 3. Selected Day Agenda Timeline
            if (selectedDayAgenda.isEmpty()) {
                item(key = "empty-day") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, extended.subtleBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Event,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = "Bu gün için kayıtlı plan yok",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "WhatsApp toplantıları, Notion bitiş tarihleri ve kişisel etkinliklerin burada toplanır.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            OutlinedButton(onClick = { showAddEventDialog = true }) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Bu Güne Etkinlik Ekle")
                            }
                        }
                    }
                }
            } else {
                items(selectedDayAgenda, key = { it.stableKey }) { entry ->
                    when (entry) {
                        is AgendaEntry.MeetingItem -> {
                            CalendarMeetingRow(
                                meeting = entry.meeting,
                                timeMillis = entry.sortMillis,
                                onToggleAlarm = {
                                    if (entry.meeting.alarmSet) {
                                        onRemoveMeetingAlarm(entry.meeting)
                                    } else {
                                        onSetMeetingAlarm(entry.meeting, defaultLeadMinutes)
                                    }
                                }
                            )
                        }

                        is AgendaEntry.NotionDeadlineItem -> {
                            CalendarNotionRow(
                                task = entry.task,
                                dueMillis = entry.sortMillis,
                                nowMillis = nowMillis,
                                onToggleCompleted = { checked -> onToggleNotionCompleted(entry.task.pageId, checked) },
                                onSetAlarm = { onSetNotionAlarm(entry.task) }
                            )
                        }

                        is AgendaEntry.PersonalEventItem -> {
                            val linkedAlarm = entry.event.alarmId?.let { alarmsById[it] }
                            CalendarPersonalEventRow(
                                event = entry.event,
                                linkedAlarm = linkedAlarm,
                                onToggleAlarm = { enabled ->
                                    linkedAlarm?.let { onToggleAlarmEnabled(it, enabled) }
                                },
                                onDelete = { onDeletePersonalEvent(entry.event) }
                            )
                        }

                        is AgendaEntry.StandaloneAlarmItem -> {
                            CalendarStandaloneAlarmRow(
                                alarm = entry.alarm,
                                onToggleEnabled = { enabled -> onToggleAlarmEnabled(entry.alarm, enabled) },
                                onDelete = { onDeleteAlarm(entry.alarm.id) }
                            )
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddEventDialog = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Ekle") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }

    if (showAddEventDialog) {
        AddCalendarEventDialog(
            selectedDate = selectedDate,
            defaultLeadMinutes = defaultLeadMinutes,
            onDismiss = { showAddEventDialog = false },
            onConfirm = { title, notes, startMillis, createAlarm, leadMinutes, repeatDaysMask ->
                onAddPersonalEvent(title, notes, startMillis, createAlarm, leadMinutes, repeatDaysMask)
                showAddEventDialog = false
            }
        )
    }
}

@Composable
private fun CalendarDayCell(
    dayOfMonth: Int,
    isSelected: Boolean,
    isToday: Boolean,
    dots: DayDotIndicators?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = ZamanNotThemeTokens.colors
    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        isToday -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderModifier = if (isToday && !isSelected) {
        Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(48.dp)
            .padding(2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .then(borderModifier)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Ayın $dayOfMonth. günü" }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium.tabular(),
                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                color = textColor
            )
            Spacer(Modifier.height(3.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.height(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (dots?.hasMeeting == true) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) MaterialTheme.colorScheme.onPrimary else extended.meetingAccent)
                    )
                }
                if (dots?.hasNotion == true) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else extended.notionAccent)
                    )
                }
                if (dots?.hasPersonal == true) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f) else extended.personalAccent)
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDotItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CalendarMeetingRow(
    meeting: MeetingNoteEntity,
    timeMillis: Long,
    onToggleAlarm: () -> Unit
) {
    val context = LocalContext.current
    val extended = ZamanNotThemeTokens.colors
    val timeLabel = if (meeting.isAllDay) "Gün boyu" else TurkishTextUtils.formatTimeShort(timeMillis, TR_ZONE_CAL)

    AgendaCardShell(accentColor = extended.meetingAccent) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = extended.meetingAccent
                )
                Surface(shape = RoundedCornerShape(50), color = extended.meetingContainer) {
                    Text(
                        text = "WhatsApp planı",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.onMeetingContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            TextButton(onClick = onToggleAlarm, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                Icon(
                    imageVector = if (meeting.alarmSet) Icons.Filled.AlarmOn else Icons.Filled.Alarm,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (meeting.alarmSet) "Alarm Açık" else "Alarm Kur", style = MaterialTheme.typography.labelMedium)
            }
        }
        Text(
            text = "${meeting.title} · ${meeting.groupDisplayName}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        if (meeting.sourceMessageText.isNotBlank()) {
            Text(
                text = "${meeting.sourceSender}: \"${meeting.sourceMessageText}\"",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (meeting.meetingUrl.isNotBlank()) {
            val platform = TurkishTextUtils.detectMeetingPlatformLabel(meeting.meetingUrl)
            val joinLabel = if (platform == "Toplantı Linki") "Toplantıya Katıl" else "$platform'e Katıl"
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(meeting.meetingUrl)))
                    }
                },
                border = BorderStroke(1.dp, extended.meetingAccent),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.VideoCall,
                    contentDescription = null,
                    tint = extended.meetingAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = joinLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = extended.meetingAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun CalendarNotionRow(
    task: NotionTaskEntity,
    dueMillis: Long,
    nowMillis: Long,
    onToggleCompleted: (Boolean) -> Unit,
    onSetAlarm: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val timeLabel = TurkishTextUtils.formatTimeShort(dueMillis, TR_ZONE_CAL)
    val countdown = TurkishTextUtils.formatDeadlineCountdown(dueMillis, nowMillis, TR_ZONE_CAL)

    val countdownBg = when {
        task.isCompleted -> extended.surfaceInset
        countdown.isOverdue -> extended.urgentContainer
        countdown.isUrgent -> extended.personalContainer
        else -> extended.notionContainer
    }
    val countdownFg = when {
        task.isCompleted -> MaterialTheme.colorScheme.onSurfaceVariant
        countdown.isOverdue -> extended.onUrgentContainer
        countdown.isUrgent -> extended.onPersonalContainer
        else -> extended.onNotionContainer
    }

    AgendaCardShell(accentColor = if (countdown.isOverdue && !task.isCompleted) extended.urgentAccent else extended.notionAccent) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.Assignment,
                    contentDescription = null,
                    tint = extended.notionAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = extended.notionAccent
                )
                Surface(shape = RoundedCornerShape(50), color = countdownBg) {
                    Text(
                        text = if (task.isCompleted) "Tamamlandı" else countdown.text,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        fontWeight = FontWeight.SemiBold,
                        color = countdownFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Checkbox(
                checked = task.isCompleted,
                onCheckedChange = onToggleCompleted
            )
        }

        Text(
            text = task.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
            color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = listOfNotNull(
                    task.databaseTitle.takeIf { it.isNotBlank() },
                    task.matchReason.takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!task.isCompleted && dueMillis > nowMillis) {
                TextButton(onClick = onSetAlarm, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Icon(
                        if (task.alarmSet) Icons.Filled.AlarmOn else Icons.Filled.Alarm,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (task.alarmSet) "Kuruldu" else "Alarm", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun CalendarPersonalEventRow(
    event: CalendarEventEntity,
    linkedAlarm: AlarmEntity?,
    onToggleAlarm: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val timeLabel = TurkishTextUtils.formatTimeShort(event.startTimeMillis, TR_ZONE_CAL)

    AgendaCardShell(accentColor = extended.personalAccent) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = extended.personalAccent
                )
                Surface(shape = RoundedCornerShape(50), color = extended.personalContainer) {
                    Text(
                        text = "Kişisel Etkinlik",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.onPersonalContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                if (event.repeatDaysMask != 0) {
                    Surface(shape = RoundedCornerShape(50), color = extended.surfaceInset) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Repeat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = RepeatDays.formatMaskTr(event.repeatDaysMask),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Etkinliği sil",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = event.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        if (event.notes.isNotBlank()) {
            Text(
                text = event.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (linkedAlarm != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = if (linkedAlarm.isEnabled) Icons.Filled.AlarmOn else Icons.Filled.Alarm,
                        contentDescription = null,
                        tint = if (linkedAlarm.isEnabled) extended.meetingAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Alarm: ${TurkishTextUtils.formatTimeShort(linkedAlarm.triggerTimeMillis, TR_ZONE_CAL)}",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = linkedAlarm.isEnabled,
                    onCheckedChange = onToggleAlarm
                )
            }
        }
    }
}

@Composable
private fun CalendarStandaloneAlarmRow(
    alarm: AlarmEntity,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val timeLabel = TurkishTextUtils.formatTimeShort(alarm.triggerTimeMillis, TR_ZONE_CAL)

    AgendaCardShell(accentColor = extended.personalAccent) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = extended.personalAccent,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "$timeLabel · ${alarm.title}",
                        style = MaterialTheme.typography.titleSmall.tabular(),
                        fontWeight = FontWeight.SemiBold
                    )
                    if (alarm.repeatDaysMask != 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Repeat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = RepeatDays.formatMaskTr(alarm.repeatDaysMask),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    if (alarm.subtitle.isNotBlank()) {
                        Text(
                            text = alarm.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Switch(checked = alarm.isEnabled, onCheckedChange = onToggleEnabled)
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Alarmı sil",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AgendaCardShell(
    accentColor: Color,
    content: @Composable () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, extended.subtleBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accentColor)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddCalendarEventDialog(
    selectedDate: LocalDate,
    defaultLeadMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (title: String, notes: String, startMillis: Long, createAlarm: Boolean, leadMinutes: Int, repeatDaysMask: Int) -> Unit
) {
    val defaultTime = remember {
        val nextHour = LocalTime.now(TR_ZONE_CAL).plusHours(1).withMinute(0)
        nextHour
    }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var createAlarm by remember { mutableStateOf(true) }
    var selectedLead by remember { mutableIntStateOf(defaultLeadMinutes) }
    var repeatDaysMask by remember { mutableIntStateOf(0) }

    val timeState = rememberTimePickerState(
        initialHour = defaultTime.hour,
        initialMinute = defaultTime.minute,
        is24Hour = true
    )

    val formattedDate = selectedDate.format(SELECTED_DAY_FMT)
        .replaceFirstChar { it.titlecase(TurkishTextUtils.TR_LOCALE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Yeni Etkinlik Ekle", fontWeight = FontWeight.Bold)
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Başlık") },
                    placeholder = { Text("Örn: Proje sunumu, Doktor") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Not (isteğe bağlı)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Saat", style = MaterialTheme.typography.labelLarge)
                TimeInput(state = timeState)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Tekrar (${RepeatDays.formatMaskTr(repeatDaysMask)})",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = repeatDaysMask == 0,
                            onClick = { repeatDaysMask = 0 },
                            label = { Text("Tek sefer") }
                        )
                        FilterChip(
                            selected = repeatDaysMask == RepeatDays.WEEKDAYS,
                            onClick = { repeatDaysMask = RepeatDays.WEEKDAYS },
                            label = { Text("Hafta içi") }
                        )
                        FilterChip(
                            selected = repeatDaysMask == RepeatDays.EVERY_DAY,
                            onClick = { repeatDaysMask = RepeatDays.EVERY_DAY },
                            label = { Text("Her gün") }
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        RepeatDays.ORDERED_DAYS.forEach { (bit, label) ->
                            FilterChip(
                                selected = (repeatDaysMask and bit) != 0,
                                onClick = { repeatDaysMask = RepeatDays.toggleBit(repeatDaysMask, bit) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Bu etkinlik için alarm kur", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = "Zaman Note'un kendi alarmı zamanı gelince çalar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = createAlarm, onCheckedChange = { createAlarm = it })
                }

                if (createAlarm) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Tam saatinde", 15 to "15 dk önce", 30 to "30 dk önce").forEach { (mins, label) ->
                            FilterChip(
                                selected = selectedLead == mins,
                                onClick = { selectedLead = mins },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = title.trim()
                    if (trimmed.isNotEmpty()) {
                        val zdt = selectedDate
                            .atTime(LocalTime.of(timeState.hour, timeState.minute))
                            .atZone(TR_ZONE_CAL)
                        onConfirm(trimmed, notes.trim(), zdt.toInstant().toEpochMilli(), createAlarm, selectedLead, repeatDaysMask)
                    }
                },
                enabled = title.trim().isNotEmpty()
            ) {
                Text("Kaydet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("İptal") }
        }
    )
}
