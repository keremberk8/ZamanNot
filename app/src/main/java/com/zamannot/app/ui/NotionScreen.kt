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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.NotionPlanning
import com.zamannot.app.domain.NotionRelevanceMatcher
import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.ui.theme.ZamanNotThemeTokens
import com.zamannot.app.ui.theme.tabular
import java.time.ZoneId

private val TR_ZONE_NOTION: ZoneId get() = ZoneId.systemDefault()

private enum class NotionFilter(val label: String) {
    ASSIGNED("Bana Atanan"),
    SHARED("Olduğum Yerler"),
    UPCOMING("Yaklaşanlar"),
    COMPLETED("Tamamlanan")
}

@Composable
fun NotionScreen(
    tasks: List<NotionTaskEntity>,
    settings: AppSettings,
    isSyncing: Boolean,
    unreadCount: Int,
    onSyncNow: () -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onToggleCompleted: (String, Boolean) -> Unit,
    onSetTaskAlarm: (NotionTaskEntity) -> Unit,
    onOpenSettingsTab: () -> Unit
) {
    val context = LocalContext.current
    val extended = ZamanNotThemeTokens.colors
    val nowMillis = System.currentTimeMillis()

    var activeFilter by rememberSaveable { mutableStateOf(NotionFilter.ASSIGNED) }

    val filteredTasks = remember(tasks, activeFilter, settings.notionUserName) {
        when (activeFilter) {
            NotionFilter.ASSIGNED -> tasks.filter {
                !it.isCompleted && NotionPlanning.isMine(it.matchType, it.assigneesText, settings.notionUserName)
            }
            NotionFilter.SHARED -> tasks.filter {
                !it.isCompleted && !NotionPlanning.isMine(it.matchType, it.assigneesText, settings.notionUserName)
            }
            NotionFilter.UPCOMING -> tasks
                .filter { !it.isCompleted && it.dueTimeMillis != null }
                .sortedBy { it.dueTimeMillis }
            NotionFilter.COMPLETED -> tasks.filter { it.isCompleted }
        }
    }

    val assignedCount = remember(tasks, settings.notionUserName) {
        tasks.count { !it.isCompleted && NotionPlanning.isMine(it.matchType, it.assigneesText, settings.notionUserName) }
    }
    val sharedCount = remember(tasks, assignedCount) { tasks.count { !it.isCompleted } - assignedCount }
    val upcomingCount = remember(tasks) { tasks.count { !it.isCompleted && it.dueTimeMillis != null } }
    val completedCount = remember(tasks) { tasks.count { it.isCompleted } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header & Sync Status Card
        item(key = "notion-header") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, extended.subtleBorder),
                shape = RoundedCornerShape(18.dp),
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
                                text = "Notion",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val lastSyncLabel = if (settings.notionLastSyncMillis > 0L) {
                                "Son kontrol: ${TurkishTextUtils.formatDateTimeShort(settings.notionLastSyncMillis, TR_ZONE_NOTION)}"
                            } else {
                                "Henüz senkronize edilmedi"
                            }
                            Text(
                                text = lastSyncLabel,
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Button(
                            onClick = if (settings.hasNotionToken) onSyncNow else onOpenSettingsTab,
                            enabled = !isSyncing,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (settings.hasNotionToken) "Yenile" else "Bağla")
                        }
                    }

                    val summaryText = buildString {
                        if (settings.notionUserName.isNotBlank()) append("Kişi: ${settings.notionUserName}")
                        if (settings.notionInterestKeywords.isNotEmpty()) {
                            if (isNotEmpty()) append(" · ")
                            append("İlgi: ${settings.notionInterestKeywords.take(3).joinToString(", ")}")
                        }
                        if (settings.notionNotifyAll) {
                            if (isNotEmpty()) append(" · ")
                            append("Genel bildirim açık")
                        }
                    }.ifBlank { "Ayarlardan Notion token eklediğinde tüm veritabanların taranır." }

                    Text(
                        text = summaryText,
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
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Tümünü okundu işaretle ($unreadCount yeni)")
                        }
                    }
                }
            }
        }

        // 2. Filter Chips Row
        item(key = "notion-filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val filterItems = listOf(
                    NotionFilter.ASSIGNED to assignedCount,
                    NotionFilter.SHARED to sharedCount,
                    NotionFilter.UPCOMING to upcomingCount,
                    NotionFilter.COMPLETED to completedCount
                )
                items(filterItems, key = { it.first.name }) { (filter, count) ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = {
                            Text(
                                text = if (count > 0) "${filter.label} ($count)" else filter.label,
                                style = MaterialTheme.typography.labelMedium.tabular()
                            )
                        }
                    )
                }
            }
        }

        // 3. Task List or Clean Empty State
        if (filteredTasks.isEmpty()) {
            item(key = "notion-empty") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, extended.subtleBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Assignment,
                            contentDescription = null,
                            modifier = Modifier.size(38.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = when {
                                !settings.hasNotionToken -> "Notion bağlantısı henüz yapılmadı"
                                tasks.isEmpty() -> "Henüz Notion görevi yok"
                                activeFilter == NotionFilter.ASSIGNED && settings.notionUserName.isBlank() ->
                                    "Ayarlardan Notion'da kim olduğunu seç"
                                activeFilter == NotionFilter.ASSIGNED -> "Sana atanan aktif görev yok"
                                activeFilter == NotionFilter.SHARED -> "Olduğun yerlerde yeni görev yok"
                                activeFilter == NotionFilter.UPCOMING -> "Bitiş tarihi olan yaklaşan görev yok"
                                activeFilter == NotionFilter.COMPLETED -> "Tamamlanan görev bulunmuyor"
                                else -> "Gösterilecek görev yok"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (!settings.hasNotionToken) {
                                "Notion entegrasyon anahtarını eklediğinde hem sana atanan görevler hem genel çalışma alanı güncellemeleri ve bitiş hatırlatıcıları burada toplanır."
                            } else {
                                "Yeni görev eklendiğinde veya bitiş tarihi yaklaştığında otomatik bildirim alırsın."
                            },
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
            items(filteredTasks, key = { it.pageId }) { task ->
                NotionTaskCard(
                    task = task,
                    nowMillis = nowMillis,
                    onToggleCompleted = { checked -> onToggleCompleted(task.pageId, checked) },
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
    nowMillis: Long,
    onToggleCompleted: (Boolean) -> Unit,
    onOpenInNotion: () -> Unit,
    onSetAlarm: () -> Unit,
    onMarkRead: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val isPriority = NotionRelevanceMatcher.isPriorityMatchType(task.matchType)
    val badgeBg = when {
        task.matchType == "ASSIGNED" || task.matchType == "MENTIONED" -> extended.meetingContainer
        isPriority -> extended.notionContainer
        else -> extended.surfaceInset
    }
    val badgeFg = when {
        task.matchType == "ASSIGNED" || task.matchType == "MENTIONED" -> extended.onMeetingContainer
        isPriority -> extended.onNotionContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeLabel = task.matchReason.ifBlank {
        if (isPriority) "Öncelikli Görev" else "Genel Notion Bildirimi"
    }

    val dueMillis = task.dueTimeMillis
    val hasFutureDue = dueMillis != null && dueMillis > nowMillis
    val deadlineInfo = dueMillis?.let { TurkishTextUtils.formatDeadlineCountdown(it, nowMillis, TR_ZONE_NOTION) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (!task.isRead && !task.isCompleted) 1.3.dp else 1.dp,
            color = when {
                task.isCompleted -> extended.subtleBorder
                !task.isRead && isPriority -> MaterialTheme.colorScheme.primary
                !task.isRead -> MaterialTheme.colorScheme.outline
                else -> extended.subtleBorder
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Top badge row + local Tamamlandı checkbox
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
                    Surface(shape = RoundedCornerShape(50), color = badgeBg) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isPriority) Icons.Filled.Flag else Icons.Filled.Notifications,
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (task.databaseTitle.isNotBlank()) {
                        Text(
                            text = task.databaseTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Checkbox(
                    checked = task.isCompleted,
                    onCheckedChange = onToggleCompleted
                )
            }

            // Title
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (!task.isRead && !task.isCompleted) FontWeight.Bold else FontWeight.SemiBold,
                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )

            // Prominent "şu zaman bitiyor" countdown pill
            if (dueMillis != null && deadlineInfo != null) {
                val pillBg = when {
                    task.isCompleted -> extended.surfaceInset
                    deadlineInfo.isOverdue -> extended.urgentContainer
                    deadlineInfo.isUrgent -> extended.personalContainer
                    else -> extended.notionContainer
                }
                val pillFg = when {
                    task.isCompleted -> MaterialTheme.colorScheme.onSurfaceVariant
                    deadlineInfo.isOverdue -> extended.onUrgentContainer
                    deadlineInfo.isUrgent -> extended.onPersonalContainer
                    else -> extended.onNotionContainer
                }
                val dueDateLabel = TurkishTextUtils.formatDateTimeShort(dueMillis, TR_ZONE_NOTION)

                Surface(shape = RoundedCornerShape(10.dp), color = pillBg) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = pillFg,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (task.isCompleted) {
                                "Tamamlandı · Bitiş: $dueDateLabel"
                            } else {
                                "${deadlineInfo.text} · $dueDateLabel"
                            },
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            fontWeight = FontWeight.SemiBold,
                            color = pillFg
                        )
                    }
                }
            }

            if (task.descriptionSnippet.isNotBlank()) {
                Text(
                    text = task.descriptionSnippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Metadata pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (task.statusText.isNotBlank()) {
                    InfoPill("Durum: ${task.statusText}")
                }
                if (task.assigneesText.isNotBlank()) {
                    InfoPill("Atanan: ${task.assigneesText}")
                }
                if (task.tagsText.isNotBlank()) {
                    InfoPill(task.tagsText)
                }
            }

            // Actions row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (task.notionUrl.isNotBlank()) {
                    OutlinedButton(onClick = onOpenInNotion, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Notion'da Aç")
                    }
                }
                if (!task.isCompleted && hasFutureDue) {
                    Button(
                        onClick = onSetAlarm,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (task.alarmSet) extended.meetingAccent else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            if (task.alarmSet) Icons.Filled.AlarmOn else Icons.Filled.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (task.alarmSet) "Alarm Kurulu" else "Alarm Kur")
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
        color = ZamanNotThemeTokens.colors.surfaceInset
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
