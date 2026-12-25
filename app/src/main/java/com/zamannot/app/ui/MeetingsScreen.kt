package com.zamannot.app.ui

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.TurkishTextUtils
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TR_ZONE = ZoneId.of("Europe/Istanbul")
private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
private val DATE_FMT = DateTimeFormatter.ofPattern("d MMMM EEEE", TurkishTextUtils.TR_LOCALE)
private val MSG_TIME_FMT = DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE)

@Composable
fun MeetingsScreen(
    meetings: List<MeetingNoteEntity>,
    settings: AppSettings,
    permissions: PermissionSnapshot,
    decodeCandidates: (String) -> List<String>,
    onSetAlarm: (MeetingNoteEntity, Int) -> Unit,
    onUpdateNote: (Long, String) -> Unit,
    onManualConfirm: (MeetingNoteEntity, String) -> Unit,
    onDeleteMeeting: (Long) -> Unit,
    onOpenGroupsTab: () -> Unit
) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val discussing = meetings.filter { it.status == MeetingStatus.DISCUSSING.name }
    val confirmedUpcoming = meetings.filter {
        it.status == MeetingStatus.CONFIRMED.name && (it.meetingTimeMillis == null || it.meetingTimeMillis >= now - 15 * 60_000L)
    }
    val cancelledRecent = meetings.filter { it.status == MeetingStatus.CANCELLED.name }.take(3)

    var editingMeeting by remember { mutableStateOf<MeetingNoteEntity?>(null) }
    var editingNoteText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LiveStatusBanner(
                settings = settings,
                permissions = permissions,
                onOpenListenerSettings = {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            )
        }

        if (discussing.isNotEmpty()) {
            item {
                SectionHeader(
                    icon = Icons.Default.Forum,
                    title = "Şu Saatler Tartışılıyor (${discussing.size})",
                    subtitle = "Saat kesinleşene kadar not defterine ve alarma alınmaz.",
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

        item {
            SectionHeader(
                icon = Icons.Default.CheckCircle,
                title = "Kesinleşen Toplantı Notları (${confirmedUpcoming.size})",
                subtitle = "Onayın olmadan otomatik alarm kurulmaz. Kaynak mesaj aşağıda görünür.",
                tint = MaterialTheme.colorScheme.secondary
            )
        }

        if (confirmedUpcoming.isEmpty()) {
            item {
                EmptyMeetingsCard(onOpenGroupsTab = onOpenGroupsTab)
            }
        } else {
            items(confirmedUpcoming, key = { "conf-${it.id}" }) { meeting ->
                ConfirmedMeetingCard(
                    meeting = meeting,
                    defaultLeadMinutes = settings.defaultAlarmLeadMinutes,
                    onSetAlarm = { lead -> onSetAlarm(meeting, lead) },
                    onEditNote = {
                        editingMeeting = meeting
                        editingNoteText = meeting.noteText
                    },
                    onDelete = { onDeleteMeeting(meeting.id) }
                )
            }
        }

        if (cancelledRecent.isNotEmpty()) {
            item {
                Text(
                    text = "İptal Edilenler",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(cancelledRecent, key = { "canc-${it.id}" }) { meeting ->
                CancelledMeetingCard(meeting = meeting, onDelete = { onDeleteMeeting(meeting.id) })
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    editingMeeting?.let { meeting ->
        AlertDialog(
            onDismissRequest = { editingMeeting = null },
            title = { Text("Toplantı Notunu Düzenle") },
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
}

@Composable
private fun LiveStatusBanner(
    settings: AppSettings,
    permissions: PermissionSnapshot,
    onOpenListenerSettings: () -> Unit
) {
    val aiActive = settings.aiEnabled && settings.hasGeminiKey && permissions.isOnline
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (permissions.notificationAccessGranted) Icons.Default.NotificationsActive else Icons.Default.Schedule,
                        contentDescription = null,
                        tint = if (permissions.notificationAccessGranted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (permissions.notificationAccessGranted) "WhatsApp Takibi Aktif" else "Bildirim İzni Gerekli",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (aiActive) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (aiActive) Icons.Default.Wifi else Icons.Default.WifiOff,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = if (aiActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (aiActive) "Gemini AI" else "Çevrimdışı Motor",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (!permissions.notificationAccessGranted) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "WhatsApp grup mesajlarını okuyabilmek için Bildirim Erişimi aç.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onOpenListenerSettings,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("İzin Ver", style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: androidx.compose.ui.graphics.Color
) {
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
    val msgTime = if (meeting.sourceMessageTimeMillis > 0L) {
        Instant.ofEpochMilli(meeting.sourceMessageTimeMillis).atZone(TR_ZONE).format(MSG_TIME_FMT)
    } else ""

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.tertiary
                ) {
                    Text(
                        text = "Şu saatler tartışılıyor",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Sil", tint = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }

            Text(
                text = "${meeting.title} · ${meeting.groupDisplayName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )

            if (candidates.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    candidates.forEach { label ->
                        OutlinedButton(
                            onClick = { onManualConfirm(label) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
                        ) {
                            Text(
                                text = "$label (Kesinleştir)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            QuoteBox(
                sender = meeting.sourceSender,
                timeLabel = msgTime,
                text = meeting.sourceMessageText,
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
            )
            Text(
                text = "Saat henüz kesinleşmediği için alarm önerisi gönderilmedi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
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
    onEditNote: () -> Unit,
    onDelete: () -> Unit
) {
    var selectedLead by remember(meeting.id, meeting.alarmLeadMinutes) {
        mutableIntStateOf(if (meeting.alarmLeadMinutes >= 0) meeting.alarmLeadMinutes else defaultLeadMinutes)
    }

    val meetingZdt = meeting.meetingTimeMillis?.let { Instant.ofEpochMilli(it).atZone(TR_ZONE) }
    val timeStr = meetingZdt?.format(TIME_FMT) ?: "--:--"
    val dateStr = meetingZdt?.format(DATE_FMT) ?: ""
    val countdown = meeting.meetingTimeMillis?.let { formatCountdown(it) }.orEmpty()
    val srcTimeStr = if (meeting.sourceMessageTimeMillis > 0L) {
        Instant.ofEpochMilli(meeting.sourceMessageTimeMillis).atZone(TR_ZONE).format(MSG_TIME_FMT)
    } else ""

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "✓ Bu saat kesinleşti / kararlaştırıldı",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        text = if (meeting.engineUsed == "GEMINI_AI") "Gemini AI" else "Çevrimdışı",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = dateStr.replaceFirstChar { it.titlecase(TurkishTextUtils.TR_LOCALE) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (countdown.isNotBlank()) {
                        Text(
                            text = countdown,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = meeting.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = meeting.groupDisplayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Note section
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = meeting.noteText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onEditNote, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Notu düzenle", modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Exact source message quote box
            QuoteBox(
                sender = "${meeting.groupDisplayName} · ${meeting.sourceSender}",
                timeLabel = srcTimeStr,
                text = meeting.sourceMessageText,
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
            )

            // Lead time selection chips
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Tam saatinde", 15 to "15 dk önce", 30 to "30 dk önce", 60 to "1 saat önce").forEach { (mins, label) ->
                    FilterChip(
                        selected = selectedLead == mins,
                        onClick = { selectedLead = mins },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { onSetAlarm(selectedLead) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (meeting.alarmSet) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (meeting.alarmSet) Icons.Default.AlarmOn else Icons.Default.Alarm,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    val alarmText = if (meeting.alarmSet && meeting.alarmTimeMillis != null) {
                        val aTime = Instant.ofEpochMilli(meeting.alarmTimeMillis).atZone(TR_ZONE).format(TIME_FMT)
                        "✓ Alarm Kuruldu ($aTime)"
                    } else {
                        "Tek Tuşla Alarm Kur"
                    }
                    Text(alarmText, fontWeight = FontWeight.SemiBold)
                }

                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Sil", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun CancelledMeetingCard(meeting: MeetingNoteEntity, onDelete: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)),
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
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    text = "${meeting.sourceSender}: \"${meeting.sourceMessageText}\"",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Sil")
            }
        }
    }
}

@Composable
private fun QuoteBox(
    sender: String,
    timeLabel: String,
    text: String,
    containerColor: androidx.compose.ui.graphics.Color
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
            Icons.Default.FormatQuote,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = "Saati bildiren mesaj · $sender" + if (timeLabel.isNotBlank()) " ($timeLabel)" else "",
                style = MaterialTheme.typography.labelSmall,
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
private fun EmptyMeetingsCard(onOpenGroupsTab: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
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
                Icon(Icons.Default.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Text("Henüz kesinleşen toplantı yok", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                text = "Seçtiğin WhatsApp gruplarından yeni mesaj geldiğinde eski toplantıları atlar, tartışılan saatleri ayrı gösterir ve kesinleşince not edip sana alarm önerir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onOpenGroupsTab) {
                Text("Grupları Seç / Test Simülatörünü Aç")
            }
        }
    }
}

private fun formatCountdown(targetMillis: Long): String {
    val diff = Duration.ofMillis(targetMillis - System.currentTimeMillis())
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
