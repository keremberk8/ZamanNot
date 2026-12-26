package com.zamannot.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmAdd
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zamannot.app.data.db.AlarmEntity
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.RepeatDays
import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.ui.theme.ZamanNotThemeTokens
import com.zamannot.app.ui.theme.tabular
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TR_ZONE: ZoneId get() = ZoneId.systemDefault()
private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM", TurkishTextUtils.TR_LOCALE)
private val MSG_TIME_FMT = DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE)

private data class NextUpSummary(
    val timeMillis: Long,
    val title: String,
    val sourceLabel: String,
    val countdownLabel: String,
    val accentColor: Color,
    val isAllDay: Boolean = false
)

@Composable
fun MeetingsScreen(
    meetings: List<MeetingNoteEntity>,
    alarms: List<AlarmEntity>,
    notionTasks: List<NotionTaskEntity>,
    settings: AppSettings,
    permissions: PermissionSnapshot,
    lastMessageMillis: Long,
    decodeCandidates: (String) -> List<String>,
    onSetAlarm: (MeetingNoteEntity, Int) -> Unit,
    onRemoveAlarm: (MeetingNoteEntity) -> Unit,
    onUpdateNote: (Long, String) -> Unit,
    onManualConfirm: (MeetingNoteEntity, String) -> Unit,
    onDeleteMeeting: (Long) -> Unit,
    onAddManualAlarm: (title: String, subtitle: String, triggerTimeMillis: Long, vibrate: Boolean, repeatDaysMask: Int) -> Unit,
    onToggleAlarm: (AlarmEntity, Boolean) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
    onSetNotionTaskAlarm: (NotionTaskEntity) -> Unit,
    onOpenSettingsTab: () -> Unit,
    onOpenCalendarTab: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val now = System.currentTimeMillis()
    val discussing = meetings.filter { it.status == MeetingStatus.DISCUSSING.name }
    val confirmedUpcoming = meetings.filter {
        it.status == MeetingStatus.CONFIRMED.name &&
            (it.meetingTimeMillis == null || it.meetingTimeMillis >= now - 15 * 60_000L)
    }
    val cancelledRecent = meetings.filter { it.status == MeetingStatus.CANCELLED.name }.take(3)
    val dueTodayNotionTasks = remember(notionTasks, now) {
        val windowEnd = now + 24 * 60 * 60_000L
        notionTasks
            .filter { !it.isCompleted && it.dueTimeMillis != null && it.dueTimeMillis in now..windowEnd }
            .sortedBy { it.dueTimeMillis }
    }

    // A plan's alarm is shown on the plan itself; this list holds only the other ones
    val otherAlarms = remember(alarms) { alarms.filter { it.sourceType != "MEETING" } }
    val sortedAlarms = remember(otherAlarms, now) {
        otherAlarms.sortedWith(
            compareByDescending<AlarmEntity> { it.isEnabled && it.triggerTimeMillis >= now }
                .thenBy { it.triggerTimeMillis }
        )
    }

    val nextUp = remember(confirmedUpcoming, otherAlarms, notionTasks, now, extended) {
        computeNextUpSummary(
            confirmedMeetings = confirmedUpcoming,
            alarms = otherAlarms,
            notionTasks = notionTasks,
            nowMillis = now,
            meetingColor = extended.meetingAccent,
            notionColor = extended.notionAccent,
            alarmColor = extended.personalAccent
        )
    }

    var editingMeeting by remember { mutableStateOf<MeetingNoteEntity?>(null) }
    var editingNoteText by remember { mutableStateOf("") }
    var showAddAlarmDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. At-a-glance Next-Up Summary Strip
        item(key = "next-up-strip") {
            NextUpSummaryCard(
                nextUp = nextUp,
                settings = settings,
                permissions = permissions,
                lastMessageMillis = lastMessageMillis,
                onOpenSettingsTab = onOpenSettingsTab,
                onOpenCalendarTab = onOpenCalendarTab
            )
        }

        // 2. Clean 2-step Android 13–15 Restricted Settings guide when Notification Access is off
        if (!permissions.notificationAccessGranted) {
            item(key = "notification-access-guide") {
                RestrictedSettingsTwoStepCard(
                    title = "WhatsApp Bildirim Erişimi Gerekli",
                    subtitle = "Bu izin olmadan ZamanNot hiçbir planı göremez. 2 kısa adım:"
                )
            }
        }

        if (permissions.notificationAccessGranted && !permissions.remindersReliable) {
            item(key = "reminder-risk") { ReminderRiskCard(permissions, onOpenSettingsTab) }
        }

        // 3. Upcoming plans
        item(key = "confirmed-header") {
            SectionHeader(
                icon = Icons.Filled.CheckCircle,
                title = "Yaklaşan Planların (${confirmedUpcoming.size})",
                subtitle = if (settings.autoReminderEnabled) {
                    "WhatsApp'ta kesinleşen planların alarmı kendiliğinden kurulur."
                } else {
                    "Otomatik alarm kapalı; istediğin planın alarmını karttan kur."
                },
                tint = extended.meetingAccent
            )
        }

        if (confirmedUpcoming.isEmpty()) {
            item(key = "empty-confirmed") {
                EmptyMeetingsCard(
                    notificationAccessGranted = permissions.notificationAccessGranted,
                    whatsAppTrackAll = settings.whatsAppTrackAll,
                    onOpenSettingsTab = onOpenSettingsTab,
                    onOpenAddAlarm = { showAddAlarmDialog = true }
                )
            }
        } else {
            items(confirmedUpcoming, key = { "conf-${it.id}" }) { meeting ->
                ConfirmedMeetingCard(
                    meeting = meeting,
                    defaultLeadMinutes = settings.defaultAlarmLeadMinutes,
                    onSetAlarm = { lead -> onSetAlarm(meeting, lead) },
                    onRemoveAlarm = { onRemoveAlarm(meeting) },
                    onEditNote = {
                        editingMeeting = meeting
                        editingNoteText = meeting.noteText
                    },
                    onDelete = { onDeleteMeeting(meeting.id) }
                )
            }
        }

        // 4. Plans whose time is not settled yet
        if (discussing.isNotEmpty()) {
            item(key = "discussing-header") {
                SectionHeader(
                    icon = Icons.Filled.Forum,
                    title = "Emin değilim, bakar mısın? (${discussing.size})",
                    subtitle = "Saati konuşulan ama kesinleşmeyen planlar. Doğru saate dokunursan alarm kurulur.",
                    tint = MaterialTheme.colorScheme.tertiary
                )
            }
            items(discussing, key = { "disc-${it.id}" }) { meeting ->
                DiscussingMeetingCard(
                    meeting = meeting,
                    candidates = decodeCandidates(meeting.candidateTimesJson),
                    onManualConfirm = { label -> onManualConfirm(meeting, label) },
                    onDelete = { onDeleteMeeting(meeting.id) }
                )
            }
        }

        // 5. Compact strip for Notion tasks ending within 24 hours
        if (dueTodayNotionTasks.isNotEmpty()) {
            item(key = "notion-due-today") {
                NotionDueTodayCard(
                    tasks = dueTodayNotionTasks,
                    nowMillis = now,
                    onSetAlarm = onSetNotionTaskAlarm
                )
            }
        }

        // 6. Built-in Alarms Section ("Alarmlarım")
        item(key = "alarms-header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Alarm,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Diğer Alarmlarım (${sortedAlarms.size})",
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Elle kurdukların ve Notion alarmları.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = { showAddAlarmDialog = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Filled.AlarmAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Alarm Ekle", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (sortedAlarms.isEmpty()) {
            item(key = "empty-alarms") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, extended.subtleBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(extended.surfaceInset),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.AlarmOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Kurulu alarm yok",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Planların dışında bir şey için Alarm Ekle ile kendin kurabilirsin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            items(sortedAlarms, key = { "alarm-${it.id}" }) { alarm ->
                BuiltInAlarmCard(
                    alarm = alarm,
                    nowMillis = now,
                    onToggle = { enabled -> onToggleAlarm(alarm, enabled) },
                    onDelete = { onDeleteAlarm(alarm.id) }
                )
            }
        }

        // 7. Recently cancelled
        if (cancelledRecent.isNotEmpty()) {
            item(key = "cancelled-header") {
                Text(
                    text = "İptal Edilenler",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(cancelledRecent, key = { "canc-${it.id}" }) { meeting ->
                CancelledMeetingCard(meeting = meeting, onDelete = { onDeleteMeeting(meeting.id) })
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }

    editingMeeting?.let { meeting ->
        AlertDialog(
            onDismissRequest = { editingMeeting = null },
            title = { Text("Notu Düzenle", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editingNoteText,
                    onValueChange = { editingNoteText = it },
                    label = { Text(meeting.title) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateNote(meeting.id, editingNoteText)
                    editingMeeting = null
                }) { Text("Kaydet") }
            },
            dismissButton = {
                TextButton(onClick = { editingMeeting = null }) { Text("İptal") }
            }
        )
    }

    if (showAddAlarmDialog) {
        AddManualAlarmDialog(
            onDismiss = { showAddAlarmDialog = false },
            onConfirm = { title, subtitle, triggerMillis, vibrate, repeatDaysMask ->
                onAddManualAlarm(title, subtitle, triggerMillis, vibrate, repeatDaysMask)
                showAddAlarmDialog = false
            }
        )
    }
}

/**
 * Shared compact 2-step Android 13–15 "Restricted Settings" helper used on both Bugün and Ayarlar.
 */
@Composable
internal fun RestrictedSettingsTwoStepCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val extended = ZamanNotThemeTokens.colors

    Card(
        colors = CardDefaults.cardColors(containerColor = extended.personalContainer.copy(alpha = 0.65f)),
        border = BorderStroke(1.dp, extended.personalAccent.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Filled.LockOpen,
                    contentDescription = null,
                    tint = extended.onPersonalContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = extended.onPersonalContainer
                )
            }

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = extended.onPersonalContainer
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { openAppDetailsSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, extended.personalAccent)
                    ) {
                        Text("1. Kısıtlı Ayarı Aç", fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        text = "Açılan ekranda sağ üst (⋮) → 'Kısıtlanmış ayarlara izin ver' seç (Xiaomi'de sayfanın en altında).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(color = extended.subtleBorder)

                    Button(
                        onClick = { openNotificationListenerSettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("2. Bildirim Erişimini Aç", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

internal fun openAppDetailsSettings(context: Context) {
    runCatching {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        context.startActivity(intent)
    }
}

internal fun openNotificationListenerSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
}

@Composable
private fun NextUpSummaryCard(
    nextUp: NextUpSummary?,
    settings: AppSettings,
    permissions: PermissionSnapshot,
    lastMessageMillis: Long,
    onOpenSettingsTab: () -> Unit,
    onOpenCalendarTab: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val aiActive = settings.isAiActive && permissions.isOnline
    val modeLabel = if (settings.whatsAppTrackAll) "Tüm WhatsApp" else "Seçili Sohbetler"

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, extended.subtleBorder),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = if (permissions.notificationAccessGranted) {
                            Icons.Filled.NotificationsActive
                        } else {
                            Icons.Filled.Schedule
                        },
                        contentDescription = null,
                        tint = if (permissions.notificationAccessGranted) extended.meetingAccent else extended.personalAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (permissions.notificationAccessGranted) {
                            "Takip Aktif · $modeLabel"
                        } else {
                            "WhatsApp takibi kapalı"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (permissions.notificationAccessGranted) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            extended.personalAccent
                        }
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (aiActive) extended.meetingContainer else extended.surfaceInset,
                    onClick = onOpenSettingsTab
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (aiActive) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = if (aiActive) extended.onMeetingContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (aiActive) "Gemini AI" else "Çevrimdışı",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (aiActive) extended.onMeetingContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (permissions.notificationAccessGranted) {
                // Proof that messages really arrive: the permission alone does not show that
                Text(
                    text = if (lastMessageMillis > 0L) {
                        "Son okunan WhatsApp mesajı: " + Instant.ofEpochMilli(lastMessageMillis).atZone(TR_ZONE).format(MSG_TIME_FMT)
                    } else {
                        "Henüz mesaj okunmadı. Birinden mesaj gelince burada görünür."
                    },
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = extended.subtleBorder)

            if (nextUp != null) {
                val zdt = Instant.ofEpochMilli(nextUp.timeMillis).atZone(TR_ZONE)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = nextUp.accentColor.copy(alpha = 0.12f)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (nextUp.isAllDay) "Gün boyu" else zdt.format(TIME_FMT),
                                style = if (nextUp.isAllDay) {
                                    MaterialTheme.typography.titleMedium
                                } else {
                                    MaterialTheme.typography.headlineSmall.tabular()
                                },
                                fontWeight = FontWeight.Bold,
                                color = nextUp.accentColor
                            )
                            Text(
                                text = formatRelativeDay(zdt.toLocalDate()),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = nextUp.accentColor
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Sıradaki · ${nextUp.sourceLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = nextUp.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = nextUp.countdownLabel,
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = nextUp.accentColor
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bugün sakin görünüyor",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Yaklaşan plan veya alarm yok.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onOpenCalendarTab) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Takvim")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color
) {
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.tabular(),
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscussingMeetingCard(
    meeting: MeetingNoteEntity,
    candidates: List<String>,
    onManualConfirm: (String) -> Unit,
    onDelete: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val msgTime = if (meeting.sourceMessageTimeMillis > 0L) {
        Instant.ofEpochMilli(meeting.sourceMessageTimeMillis).atZone(TR_ZONE).format(MSG_TIME_FMT)
    } else ""

    Card(
        colors = CardDefaults.cardColors(containerColor = extended.personalContainer.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, extended.personalAccent.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = extended.personalAccent
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.Forum,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Kesin değil",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Plan değil, sil",
                        tint = extended.onPersonalContainer
                    )
                }
            }

            Text(
                text = "${meeting.title} · ${meeting.groupDisplayName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = extended.onPersonalContainer
            )

            if (candidates.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    candidates.forEach { label ->
                        OutlinedButton(
                            onClick = { onManualConfirm(label) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, extended.personalAccent)
                        ) {
                            Text(
                                text = "$label kesin",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = extended.onPersonalContainer
                            )
                        }
                    }
                }
            }

            QuoteBox(
                sender = meeting.sourceSender,
                timeLabel = msgTime,
                text = meeting.sourceMessageText,
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConfirmedMeetingCard(
    meeting: MeetingNoteEntity,
    defaultLeadMinutes: Int,
    onSetAlarm: (Int) -> Unit,
    onRemoveAlarm: () -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val extended = ZamanNotThemeTokens.colors
    var expanded by rememberSaveable(meeting.id) { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val whenText = meeting.meetingTimeMillis
        ?.let { TurkishTextUtils.formatPlanWhen(it, meeting.isAllDay, now, TR_ZONE) }
        ?: "Saat belli değil"
    val countdown = meeting.meetingTimeMillis?.takeIf { !meeting.isAllDay }?.let { formatMeetingCountdown(it, now) }
    val srcTimeStr = if (meeting.sourceMessageTimeMillis > 0L) {
        Instant.ofEpochMilli(meeting.sourceMessageTimeMillis).atZone(TR_ZONE).format(MSG_TIME_FMT)
    } else ""

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, extended.meetingAccent.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = whenText,
                    style = MaterialTheme.typography.titleLarge.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = extended.meetingAccent
                )
                Text(
                    text = meeting.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = listOfNotNull(meeting.groupDisplayName, countdown).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // The WhatsApp message this plan was read from, so a mistake is easy to spot
            QuoteBox(
                sender = meeting.sourceSender,
                timeLabel = srcTimeStr,
                text = meeting.sourceMessageText,
                containerColor = extended.meetingContainer.copy(alpha = 0.32f)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (meeting.alarmSet) Icons.Filled.AlarmOn else Icons.Filled.AlarmOff,
                    contentDescription = null,
                    tint = if (meeting.alarmSet) extended.meetingAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (meeting.alarmSet && meeting.alarmTimeMillis != null) {
                        "Alarm: " + TurkishTextUtils.formatPlanWhen(meeting.alarmTimeMillis, false, now, TR_ZONE)
                    } else {
                        "Alarm kapalı"
                    },
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = meeting.alarmSet,
                    onCheckedChange = { on -> if (on) onSetAlarm(defaultLeadMinutes) else onRemoveAlarm() },
                    modifier = Modifier.semantics { contentDescription = "${meeting.title} alarmı" }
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
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.VideoCall,
                        contentDescription = null,
                        tint = extended.meetingAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = joinLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = extended.meetingAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Kapat" else "Düzenle")
                }
                TextButton(onClick = onDelete) { Text("Plan değil, sil") }
            }

            if (expanded) {
                if (!meeting.isAllDay) {
                    Text("Ne zaman çalsın?", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            0 to "Tam saatinde",
                            15 to "15 dk önce",
                            30 to "30 dk önce",
                            60 to "1 saat önce"
                        ).forEach { (mins, label) ->
                            FilterChip(
                                selected = meeting.alarmSet && meeting.alarmLeadMinutes == mins,
                                onClick = { onSetAlarm(mins) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = meeting.noteText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onEditNote) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = "Notu düzenle",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Shown when plans are caught but Android may keep their alarms from reaching the user. */
@Composable
private fun ReminderRiskCard(permissions: PermissionSnapshot, onOpenSettingsTab: () -> Unit) {
    val extended = ZamanNotThemeTokens.colors
    val problems = buildList {
        if (!permissions.postNotificationsGranted) add("bildirim izni kapalı")
        if (!permissions.exactAlarmGranted) add("tam zamanlı alarm izni kapalı")
        if (!permissions.fullScreenIntentGranted) add("kilit ekranı alarm izni kapalı")
        if (!permissions.ignoringBatteryOptimizations) add("pil tasarrufu uygulamayı durdurabilir")
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = extended.personalContainer.copy(alpha = 0.65f)),
        border = BorderStroke(1.dp, extended.personalAccent.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Alarmlar kaçabilir: " + problems.joinToString(", ") + ".",
                style = MaterialTheme.typography.bodySmall,
                color = extended.onPersonalContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onOpenSettingsTab) { Text("Düzelt") }
        }
    }
}

@Composable
private fun BuiltInAlarmCard(
    alarm: AlarmEntity,
    nowMillis: Long,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val zdt = Instant.ofEpochMilli(alarm.triggerTimeMillis).atZone(TR_ZONE)
    val timeStr = zdt.format(TIME_FMT)
    val dayLabel = formatRelativeDay(zdt.toLocalDate())
    val isPast = alarm.triggerTimeMillis < nowMillis

    val sourceTag = when (alarm.sourceType) {
        "MEETING" -> "Toplantı"
        "NOTION" -> "Notion"
        else -> "Kişisel"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (alarm.isEnabled && !isPast) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else extended.subtleBorder
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(horizontalAlignment = Alignment.Start) {
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = if (alarm.isEnabled && !isPast) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = dayLabel,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = alarm.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(shape = RoundedCornerShape(50), color = extended.surfaceInset) {
                        Text(
                            text = sourceTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Switch(
                checked = alarm.isEnabled,
                onCheckedChange = onToggle
            )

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
private fun CancelledMeetingCard(meeting: MeetingNoteEntity, onDelete: () -> Unit) {
    val extended = ZamanNotThemeTokens.colors
    Card(
        colors = CardDefaults.cardColors(containerColor = extended.urgentContainer.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "İptal: ${meeting.title} (${meeting.groupDisplayName})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = extended.onUrgentContainer
                )
                Text(
                    text = "${meeting.sourceSender}: \"${meeting.sourceMessageText}\"",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = extended.onUrgentContainer.copy(alpha = 0.85f)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "İptal kaydını sil",
                    tint = extended.onUrgentContainer
                )
            }
        }
    }
}

@Composable
private fun QuoteBox(
    sender: String,
    timeLabel: String,
    text: String,
    containerColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            Icons.Filled.FormatQuote,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = "$sender" + if (timeLabel.isNotBlank()) " ($timeLabel)" else "",
                style = MaterialTheme.typography.labelSmall.tabular(),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "\"$text\"",
                style = MaterialTheme.typography.bodySmall,
                fontStyle = FontStyle.Italic
            )
        }
    }
}

@Composable
private fun EmptyMeetingsCard(
    notificationAccessGranted: Boolean,
    whatsAppTrackAll: Boolean,
    onOpenSettingsTab: () -> Unit,
    onOpenAddAlarm: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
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
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "Henüz plan yok",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (whatsAppTrackAll) {
                    "Biri WhatsApp'ta \"yarın 8'de toplantı var\" gibi bir şey yazınca plan burada görünür ve alarmı kurulur."
                } else {
                    "Seçtiğin sohbetlerde bir plan konuşulunca burada görünür ve alarmı kurulur."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenSettingsTab) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (notificationAccessGranted) "Takip Ayarları" else "İzinleri Aç")
                }
                FilledTonalButton(onClick = onOpenAddAlarm) {
                    Icon(Icons.Filled.AlarmAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Alarm Kur")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddManualAlarmDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, subtitle: String, triggerTimeMillis: Long, vibrate: Boolean, repeatDaysMask: Int) -> Unit
) {
    val defaultTime = remember { LocalTime.now(TR_ZONE).plusMinutes(30) }
    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }
    var dayOffset by remember { mutableIntStateOf(0) } // 0 = Bugün, 1 = Yarın
    var repeatDaysMask by remember { mutableIntStateOf(0) }
    var vibrate by remember { mutableStateOf(true) }

    val timeState = rememberTimePickerState(
        initialHour = defaultTime.hour,
        initialMinute = defaultTime.minute,
        is24Hour = true
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yeni Alarm Kur", fontWeight = FontWeight.Bold) },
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
                    label = { Text("Alarm başlığı") },
                    placeholder = { Text("Örn: Ekip toplantısı, Ders, İlaç") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Kısa not (isteğe bağlı)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (repeatDaysMask == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = dayOffset == 0,
                            onClick = { dayOffset = 0 },
                            label = { Text("Bugün") }
                        )
                        FilterChip(
                            selected = dayOffset == 1,
                            onClick = { dayOffset = 1 },
                            label = { Text("Yarın") }
                        )
                    }
                }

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
                    Text("Titreşim açık", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = vibrate, onCheckedChange = { vibrate = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val nowZdt = Instant.now().atZone(TR_ZONE)
                    val targetDate = nowZdt.toLocalDate().plusDays(if (repeatDaysMask == 0) dayOffset.toLong() else 0L)
                    var candidate = targetDate
                        .atTime(LocalTime.of(timeState.hour, timeState.minute))
                        .atZone(TR_ZONE)
                    if (repeatDaysMask == 0 && dayOffset == 0 && !candidate.isAfter(nowZdt)) {
                        candidate = candidate.plusDays(1)
                    }
                    val finalTitle = title.trim().ifBlank { "ZamanNot Alarmı" }
                    onConfirm(finalTitle, subtitle.trim(), candidate.toInstant().toEpochMilli(), vibrate, repeatDaysMask)
                }
            ) {
                Text("Alarm Kur")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("İptal") }
        }
    )
}

private fun computeNextUpSummary(
    confirmedMeetings: List<MeetingNoteEntity>,
    alarms: List<AlarmEntity>,
    notionTasks: List<NotionTaskEntity>,
    nowMillis: Long,
    meetingColor: Color,
    notionColor: Color,
    alarmColor: Color
): NextUpSummary? {
    val candidates = mutableListOf<NextUpSummary>()

    confirmedMeetings
        .filter { it.meetingTimeMillis != null && it.meetingTimeMillis >= nowMillis }
        .minByOrNull { it.meetingTimeMillis!! }
        ?.let { m ->
            val t = m.meetingTimeMillis!!
            candidates += NextUpSummary(
                timeMillis = t,
                title = "${m.title} (${m.groupDisplayName})",
                sourceLabel = "WhatsApp planı",
                countdownLabel = if (m.isAllDay) "Saat belli değil" else formatMeetingCountdown(t, nowMillis),
                accentColor = meetingColor,
                isAllDay = m.isAllDay
            )
        }

    alarms
        .filter { it.isEnabled && it.triggerTimeMillis >= nowMillis }
        .minByOrNull { it.triggerTimeMillis }
        ?.let { a ->
            candidates += NextUpSummary(
                timeMillis = a.triggerTimeMillis,
                title = a.title,
                sourceLabel = "ZamanNot Alarmı",
                countdownLabel = formatMeetingCountdown(a.triggerTimeMillis, nowMillis),
                accentColor = alarmColor
            )
        }

    notionTasks
        .filter { !it.isCompleted && it.dueTimeMillis != null && it.dueTimeMillis >= nowMillis }
        .minByOrNull { it.dueTimeMillis!! }
        ?.let { t ->
            val due = t.dueTimeMillis!!
            val cd = TurkishTextUtils.formatDeadlineCountdown(due, nowMillis, TR_ZONE)
            candidates += NextUpSummary(
                timeMillis = due,
                title = t.title,
                sourceLabel = "Notion Bitiş",
                countdownLabel = cd.text,
                accentColor = notionColor
            )
        }

    return candidates.minByOrNull { it.timeMillis }
}

private fun formatRelativeDay(date: LocalDate): String {
    val today = LocalDate.now(TR_ZONE)
    return when (date) {
        today -> "Bugün"
        today.plusDays(1) -> "Yarın"
        else -> date.format(SHORT_DATE_FMT)
    }
}

private fun formatMeetingCountdown(targetMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    val diff = Duration.ofMillis(targetMillis - nowMillis)
    if (diff.isNegative) return "Şimdi"
    val totalMinutes = diff.toMinutes()
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes % (24 * 60)) / 60
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> "$days gün $hours saat sonra"
        hours > 0 -> "$hours saat $minutes dk sonra"
        else -> "$minutes dk sonra"
    }
}

@Composable
private fun NotionDueTodayCard(
    tasks: List<NotionTaskEntity>,
    nowMillis: Long,
    onSetAlarm: (NotionTaskEntity) -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    Card(
        colors = CardDefaults.cardColors(containerColor = extended.notionContainer.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, extended.notionAccent.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Assignment,
                    contentDescription = null,
                    tint = extended.notionAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Bugün Biten Notion Görevleri (${tasks.size})",
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = extended.onNotionContainer
                )
            }

            tasks.forEachIndexed { index, task ->
                if (index > 0) {
                    HorizontalDivider(color = extended.notionAccent.copy(alpha = 0.16f))
                }
                val due = task.dueTimeMillis ?: return@forEachIndexed
                val countdown = TurkishTextUtils.formatDeadlineCountdown(due, nowMillis, TR_ZONE)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = countdown.text,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            fontWeight = FontWeight.Medium,
                            color = if (countdown.isUrgent) extended.personalAccent else extended.notionAccent
                        )
                    }
                    FilledTonalButton(
                        onClick = { onSetAlarm(task) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = if (task.alarmSet) Icons.Filled.AlarmOn else Icons.Filled.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (task.alarmSet) "Kuruldu" else "Alarm",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}
