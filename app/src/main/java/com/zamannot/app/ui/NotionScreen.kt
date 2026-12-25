package com.zamannot.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.TurkishTextUtils
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val NOTION_DATE_FMT = DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE)
private val TR_ZONE_NOTION = ZoneId.of("Europe/Istanbul")

@Composable
fun NotionScreen(
    tasks: List<NotionTaskEntity>,
    settings: AppSettings,
    isSyncing: Boolean,
    unreadCount: Int,
    onSyncNow: () -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onSetTaskAlarm: (NotionTaskEntity) -> Unit,
    onOpenSettingsTab: () -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Notion Görev Takibi",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val lastSyncLabel = if (settings.notionLastSyncMillis > 0L) {
                                "Son kontrol: ${Instant.ofEpochMilli(settings.notionLastSyncMillis).atZone(TR_ZONE_NOTION).format(NOTION_DATE_FMT)}"
                            } else {
                                "Henüz senkronize edilmedi"
                            }
                            Text(
                                text = lastSyncLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = if (settings.hasNotionToken) onSyncNow else onOpenSettingsTab,
                            enabled = !isSyncing,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (settings.hasNotionToken) "Kontrol Et" else "Kurulum")
                        }
                    }

                    val filterText = buildString {
                        if (settings.notionUserName.isNotBlank()) append("Kişi: ${settings.notionUserName}")
                        if (settings.notionInterestKeywords.isNotEmpty()) {
                            if (isNotEmpty()) append(" · ")
                            append("İlgi: ${settings.notionInterestKeywords.joinToString(", ")}")
                        }
                        if (settings.notionNotifyAll) {
                            if (isNotEmpty()) append(" · ")
                            append("Tümü açık")
                        }
                    }.ifBlank { "Ayarlardan Notion token ve ilgi alanlarını seç." }

                    Text(
                        text = filterText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (settings.notionLastSyncStatus.isNotBlank()) {
                        Text(
                            text = settings.notionLastSyncStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (unreadCount > 0) {
                        TextButton(
                            onClick = onMarkAllRead,
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tümünü okundu işaretle ($unreadCount yeni)")
                        }
                    }
                }
            }
        }

        if (tasks.isEmpty()) {
            item {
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
                        Icon(
                            Icons.AutoMirrored.Filled.Assignment,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (settings.hasNotionToken) "Henüz eşleşen yeni görev yok" else "Notion bağlantısı henüz yapılmadı",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Bütün Notion grupların/veritabanların taranır; sana atanan veya 'bilgisayarcılar' gibi ilgi alanlarınla eşleşen görev gelince hemen bildirim atar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!settings.hasNotionToken) {
                            OutlinedButton(onClick = onOpenSettingsTab) {
                                Text("Ayarlardan Notion Bağla")
                            }
                        }
                    }
                }
            }
        } else {
            items(tasks, key = { it.pageId }) { task ->
                NotionTaskCard(
                    task = task,
                    onOpenInNotion = {
                        onMarkRead(task.pageId)
                        if (task.notionUrl.isNotBlank()) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(task.notionUrl)))
                            }
                        }
                    },
                    onSetAlarm = {
                        onMarkRead(task.pageId)
                        onSetTaskAlarm(task)
                    },
                    onMarkRead = { onMarkRead(task.pageId) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotionTaskCard(
    task: NotionTaskEntity,
    onOpenInNotion: () -> Unit,
    onSetAlarm: () -> Unit,
    onMarkRead: () -> Unit
) {
    val badgeColor = when (task.matchType) {
        "ASSIGNED", "MENTIONED" -> MaterialTheme.colorScheme.secondaryContainer
        "AI_SEMANTIC" -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val hasFutureDue = task.dueTimeMillis != null && task.dueTimeMillis > System.currentTimeMillis()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (!task.isRead) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary) else null,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(shape = RoundedCornerShape(50), color = badgeColor) {
                    Text(
                        text = task.matchReason,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = task.databaseTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = task.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (!task.isRead) FontWeight.Bold else FontWeight.SemiBold
            )

            if (task.descriptionSnippet.isNotBlank()) {
                Text(
                    text = task.descriptionSnippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (task.statusText.isNotBlank()) {
                    InfoPill("Durum: ${task.statusText}")
                }
                if (task.assigneesText.isNotBlank()) {
                    InfoPill("Atanan: ${task.assigneesText}")
                }
                if (task.tagsText.isNotBlank()) {
                    InfoPill(task.tagsText)
                }
                if (task.dueTimeMillis != null) {
                    val dStr = Instant.ofEpochMilli(task.dueTimeMillis).atZone(TR_ZONE_NOTION).format(NOTION_DATE_FMT)
                    InfoPill("Tarih: $dStr")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (task.notionUrl.isNotBlank()) {
                    OutlinedButton(onClick = onOpenInNotion, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Notion'da Aç")
                    }
                }
                if (hasFutureDue) {
                    Button(onClick = onSetAlarm, modifier = Modifier.weight(1f)) {
                        Icon(
                            if (task.alarmSet) Icons.Default.AlarmOn else Icons.Default.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (task.alarmSet) "Kuruldu" else "Alarm Kur")
                    }
                } else if (!task.isRead) {
                    TextButton(onClick = onMarkRead) {
                        Text("Okundu")
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
