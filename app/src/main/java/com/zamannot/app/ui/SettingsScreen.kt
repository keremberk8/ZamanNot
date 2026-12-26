package com.zamannot.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zamannot.app.data.db.TrackedGroupEntity
import com.zamannot.app.data.notion.NotionConnectionReport
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.NotionUserInfo
import com.zamannot.app.service.BridgeStatusReport
import com.zamannot.app.ui.theme.ZamanNotThemeTokens
import com.zamannot.app.ui.theme.tabular
import androidx.compose.ui.text.style.TextAlign
import com.zamannot.app.BuildConfig

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    permissions: PermissionSnapshot,
    groups: List<TrackedGroupEntity>,
    notionUsers: List<NotionUserInfo>,
    notionConnectionReport: NotionConnectionReport?,
    bridgeStatusReport: BridgeStatusReport?,
    bridgePairingCode: String?,
    isSyncingNotion: Boolean,
    isSyncingBridge: Boolean,
    isCheckingAi: Boolean,
    onRequestPostNotificationPermission: () -> Unit,
    onSetWhatsAppTrackAll: (Boolean) -> Unit,
    onToggleGroupTracking: (TrackedGroupEntity, Boolean) -> Unit,
    onToggleGroupMuted: (TrackedGroupEntity, Boolean) -> Unit,
    onAddChatManually: (displayName: String, isGroup: Boolean) -> Unit,
    onDeleteGroup: (TrackedGroupEntity) -> Unit,
    onAddWhatsAppKeyword: (String) -> Unit,
    onRemoveWhatsAppKeyword: (String) -> Unit,
    onResetWhatsAppKeywords: () -> Unit,
    onSaveBridgeConfig: (url: String, token: String, enabled: Boolean) -> Unit,
    onTestBridgeConnection: (url: String, token: String) -> Unit,
    onRequestBridgePairingCode: (url: String, token: String, phoneNumber: String) -> Unit,
    onSyncBridgeNow: () -> Unit,
    onSaveNotionToken: (String) -> Unit,
    onFetchNotionUsers: (String) -> Unit,
    onSelectNotionUser: (String, String, String) -> Unit,
    onAddNotionKeyword: (String) -> Unit,
    onRemoveNotionKeyword: (String) -> Unit,
    onSetNotionNotifyAll: (Boolean) -> Unit,
    onSetNotionDeadlineReminderMinutes: (Int) -> Unit,
    onSetNotionInterval: (Int) -> Unit,
    onSaveGemini: (String, String, Boolean) -> Unit,
    onVerifyGeminiConnection: (String, String) -> Unit,
    onSetDefaultLeadMinutes: (Int) -> Unit,
    onSetAutoReminder: (Boolean) -> Unit,
    onSetDailyBriefing: (enabled: Boolean, hour: Int, minute: Int) -> Unit,
    onToggleForegroundMonitoring: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val extended = ZamanNotThemeTokens.colors

    var waKeywordInput by remember { mutableStateOf("") }
    var showAddChatDialog by remember { mutableStateOf(false) }

    var showBridgeSection by remember { mutableStateOf(settings.whatsAppBridgeEnabled) }
    var bridgeUrlInput by remember(settings.whatsAppBridgeUrl) {
        mutableStateOf(settings.whatsAppBridgeUrl.ifBlank { "http://127.0.0.1:8787" })
    }
    var bridgeTokenInput by remember(settings.whatsAppBridgeToken) { mutableStateOf(settings.whatsAppBridgeToken) }
    var bridgeEnabledInput by remember(settings.whatsAppBridgeEnabled) { mutableStateOf(settings.whatsAppBridgeEnabled) }
    var bridgePhoneInput by remember { mutableStateOf("") }

    var notionTokenInput by remember(settings.notionToken) { mutableStateOf(settings.notionToken) }
    var manualUserName by remember(settings.notionUserName) { mutableStateOf(settings.notionUserName) }
    var manualUserEmail by remember(settings.notionUserEmail) { mutableStateOf(settings.notionUserEmail) }
    var notionKeywordInput by remember { mutableStateOf("") }
    var showNotionGuide by remember { mutableStateOf(false) }

    var showAdvancedAi by remember { mutableStateOf(false) }
    var geminiKeyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var selectedGeminiModel by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var aiEnabled by remember(settings.aiEnabled) { mutableStateOf(settings.aiEnabled) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ============================================================
        // 1. WHATSAPP TAKİBİ (Offline-first, Groups + Contacts + Keywords)
        // ============================================================
        item(key = "section-whatsapp") {
            SettingsCardShell {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Forum, contentDescription = null, tint = extended.meetingAccent)
                    Column {
                        Text(
                            text = "WhatsApp Takibi",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "API anahtarı gerekmeden tamamen çevrimdışı çalışır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Master Mode Selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrackingModeOption(
                        title = "Tüm WhatsApp'ı Takip Et (Grup + Kişi)",
                        subtitle = "Gelen tüm grup ve kişi mesajları izlenir; istemediklerini sessize alabilirsin.",
                        selected = settings.whatsAppTrackAll,
                        onClick = { onSetWhatsAppTrackAll(true) }
                    )
                    TrackingModeOption(
                        title = "Sadece Seçtiğim Grup/Kişiler",
                        subtitle = "Yalnızca aşağıda takibe aldığın grup ve kişiler izlenir.",
                        selected = !settings.whatsAppTrackAll,
                        onClick = { onSetWhatsAppTrackAll(false) }
                    )
                }

                HorizontalDivider(color = extended.subtleBorder)

                // Discovered & Added Groups / Contacts
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Gruplar ve Kişiler (${groups.size})",
                        style = MaterialTheme.typography.titleSmall.tabular(),
                        fontWeight = FontWeight.SemiBold
                    )
                    FilledTonalButton(
                        onClick = { showAddChatDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Grup / Kişi Ekle", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (groups.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extended.surfaceInset,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "WhatsApp'tan yeni bildirim geldikçe grup ve kişiler burada otomatik listelenir. İstersen yukarıdan hemen elle ekleyebilirsin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        groups.forEach { chat ->
                            WhatsAppChatRow(
                                chat = chat,
                                trackAllMode = settings.whatsAppTrackAll,
                                onToggleTracked = { enabled -> onToggleGroupTracking(chat, enabled) },
                                onToggleMuted = { muted -> onToggleGroupMuted(chat, muted) },
                                onDelete = { onDeleteGroup(chat) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = extended.subtleBorder)

                // Offline Meeting Keywords Editor
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Toplantı Anahtar Kelimeleri",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Bu kelimeler geçen mesajlarda saat otomatik yakalanır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = onResetWhatsAppKeywords,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sıfırla", style = MaterialTheme.typography.labelMedium)
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    settings.whatsAppKeywords.sorted().forEach { kw ->
                        InputChip(
                            selected = true,
                            onClick = { onRemoveWhatsAppKeyword(kw) },
                            label = { Text(kw) },
                            trailingIcon = {
                                Icon(Icons.Filled.Close, contentDescription = "Kelimeyi kaldır", modifier = Modifier.size(15.dp))
                            }
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = waKeywordInput,
                        onValueChange = { waKeywordInput = it },
                        label = { Text("Örn: halı saha, staj, ödev") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (waKeywordInput.isNotBlank()) {
                                onAddWhatsAppKeyword(waKeywordInput)
                                waKeywordInput = ""
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Anahtar kelime ekle")
                    }
                }

                HorizontalDivider(color = extended.subtleBorder)

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extended.surfaceInset,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Sessiz ve arşivli sohbet ipucu: Sunucusuz kullanım için WhatsApp'ta Özel Bildirimler → Ton: Yok, Titreşim: Kapalı, Açılır pencere: Kapalı yapabilir veya arşivli sohbeti Paylaş / Sohbeti Dışa Aktar → Zaman Note ile son 48 saati taratabilirsin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                // Collapsible Read-Only Linked-Device Bridge for Archived & Muted Chats
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showBridgeSection = !showBridgeSection }
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            tint = if (settings.whatsAppBridgeEnabled) extended.meetingAccent else MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Arşivli & Sessiz Sohbetler (Bağlı Cihaz Köprüsü)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (settings.whatsAppBridgeEnabled && settings.isBridgeConfigured) {
                                    settings.whatsAppBridgeLastStatus.ifBlank { "Köprü aktif" }
                                } else {
                                    "Opsiyonel: Termux/Docker salt-okunur Baileys köprüsü"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (settings.whatsAppBridgeEnabled) extended.meetingAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showBridgeSection) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (showBridgeSection) "Daralt" else "Genişlet"
                    )
                }

                AnimatedVisibility(visible = showBridgeSection) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Bu köprü yalnızca okuma yapar (mesaj göndermez, değiştirmez). Kurulum adımları repo içindeki whatsapp-bridge/README.md dosyasındadır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Bağlı cihaz köprüsünü aktif et",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Switch(
                                checked = bridgeEnabledInput,
                                onCheckedChange = { bridgeEnabledInput = it }
                            )
                        }

                        OutlinedTextField(
                            value = bridgeUrlInput,
                            onValueChange = { bridgeUrlInput = it },
                            label = { Text("Köprü URL") },
                            placeholder = { Text("http://127.0.0.1:8787") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = bridgeTokenInput,
                            onValueChange = { bridgeTokenInput = it },
                            label = { Text("BRIDGE_TOKEN (Bearer)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    onSaveBridgeConfig(bridgeUrlInput, bridgeTokenInput, bridgeEnabledInput)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Kaydet")
                            }
                            OutlinedButton(
                                onClick = { onTestBridgeConnection(bridgeUrlInput, bridgeTokenInput) },
                                enabled = !isSyncingBridge,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isSyncingBridge) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Bağlantıyı Test Et")
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onSyncBridgeNow,
                            enabled = !isSyncingBridge && settings.isBridgeConfigured,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Şimdi Eşitle")
                        }

                        if (bridgeStatusReport != null || settings.whatsAppBridgeLastStatus.isNotBlank()) {
                            val isGood = bridgeStatusReport?.connected == true
                            val statusText = bridgeStatusReport?.message ?: settings.whatsAppBridgeLastStatus
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isGood) extended.meetingContainer.copy(alpha = 0.65f) else extended.surfaceInset,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isGood) extended.onMeetingContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = extended.subtleBorder)

                        Text(
                            text = "WhatsApp Eşleştirme (8 Haneli Kod)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = bridgePhoneInput,
                                onValueChange = { bridgePhoneInput = it },
                                label = { Text("Ülke kodlu no (90555...)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = {
                                    onRequestBridgePairingCode(bridgeUrlInput, bridgeTokenInput, bridgePhoneInput)
                                },
                                enabled = !isSyncingBridge && bridgePhoneInput.filter { it.isDigit() }.length >= 10
                            ) {
                                Text("Kod Al")
                            }
                        }

                        if (!bridgePairingCode.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = extended.personalContainer.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, extended.personalAccent.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = "WhatsApp → Bağlı cihazlar → Telefon numarasıyla bağla",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extended.onPersonalContainer
                                        )
                                        Text(
                                            text = bridgePairingCode,
                                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace),
                                            fontWeight = FontWeight.Bold,
                                            color = extended.onPersonalContainer
                                        )
                                    }
                                    IconButton(
                                        onClick = { clipboard.setText(AnnotatedString(bridgePairingCode)) }
                                    ) {
                                        Icon(
                                            Icons.Filled.ContentCopy,
                                            contentDescription = "Kodu kopyala",
                                            tint = extended.onPersonalContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ============================================================
        // 2. NOTION BAĞLANTISI
        // ============================================================
        item(key = "section-notion") {
            SettingsCardShell {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Notifications, contentDescription = null, tint = extended.notionAccent)
                    Column {
                        Text(
                            text = "Notion Bağlantısı",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Görev takibi, genel çalışma alanı bildirimleri ve bitiş hatırlatıcıları.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                TextButton(
                    onClick = { showNotionGuide = !showNotionGuide },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Icon(
                        if (showNotionGuide) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Notion Token nasıl alınır? (4 adım)")
                }

                AnimatedVisibility(visible = showNotionGuide) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extended.surfaceInset,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "1. notion.so/my-integrations adresinde 'New integration' oluştur.\n" +
                                "2. 'Internal Integration Secret' anahtarını kopyalayıp aşağıya yapıştır.\n" +
                                "3. Bildirim almak istediğin Notion sayfalarında sağ üst (⋯) → Connections → entegrasyonunu ekle.\n" +
                                "4. 'Bağlantıyı Test Et & Kullanıcıları Getir'e dokunup bağlı veritabanlarını gör ve kendi hesabını seç.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = notionTokenInput,
                    onValueChange = { notionTokenInput = it },
                    label = { Text("Notion Integration Token (ntn_... / secret_...)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSaveNotionToken(notionTokenInput) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Token Kaydet") }
                    OutlinedButton(
                        onClick = { onFetchNotionUsers(notionTokenInput) },
                        enabled = !isSyncingNotion,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSyncingNotion) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Bağlantıyı Test Et & Kullanıcıları Getir")
                        }
                    }
                }

                if (notionConnectionReport != null) {
                    val hasDatabases = notionConnectionReport.databaseNames.isNotEmpty()
                    val reportBg = when {
                        !notionConnectionReport.success -> extended.urgentContainer.copy(alpha = 0.7f)
                        !hasDatabases -> extended.personalContainer.copy(alpha = 0.7f)
                        else -> extended.meetingContainer.copy(alpha = 0.65f)
                    }
                    val reportFg = when {
                        !notionConnectionReport.success -> extended.onUrgentContainer
                        !hasDatabases -> extended.onPersonalContainer
                        else -> extended.onMeetingContainer
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = reportBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = notionConnectionReport.message,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = reportFg
                            )
                            if (hasDatabases) {
                                Text(
                                    text = "Bağlı veritabanları: ${notionConnectionReport.databaseNames.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = reportFg
                                )
                            } else if (notionConnectionReport.success) {
                                Text(
                                    text = "Notion'da her veritabanının sağ üst (⋯) → Connections menüsünden entegrasyonunu ekle.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = reportFg
                                )
                            }
                        }
                    }
                }

                if (notionUsers.isNotEmpty()) {
                    Text(
                        text = "Kendini seç (Sana atanan görevler öncelikli işaretlenir):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        notionUsers.forEach { user ->
                            FilterChip(
                                selected = settings.notionUserId == user.id,
                                onClick = {
                                    onSelectNotionUser(user.id, user.name, user.email)
                                    manualUserName = user.name
                                    manualUserEmail = user.email
                                },
                                label = { Text(user.name) }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualUserName,
                        onValueChange = { manualUserName = it },
                        label = { Text("Adın (Notion'da)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = manualUserEmail,
                        onValueChange = { manualUserEmail = it },
                        label = { Text("E-posta") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                TextButton(
                    onClick = { onSelectNotionUser(settings.notionUserId, manualUserName, manualUserEmail) },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text("Kullanıcı bilgisini kaydet")
                }

                HorizontalDivider(color = extended.subtleBorder)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Genel Notion Bildirimleri",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Çalışma alanındaki tüm yeni görevleri bildir; sana atananlar öncelikli rozetle ayrılır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = settings.notionNotifyAll, onCheckedChange = onSetNotionNotifyAll)
                }

                Text(
                    text = "İlgi Alanı / Ekip Kelimeleri",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    settings.notionInterestKeywords.sorted().forEach { kw ->
                        InputChip(
                            selected = true,
                            onClick = { onRemoveNotionKeyword(kw) },
                            label = { Text(kw) },
                            trailingIcon = {
                                Icon(Icons.Filled.Close, contentDescription = "Kaldır", modifier = Modifier.size(15.dp))
                            }
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = notionKeywordInput,
                        onValueChange = { notionKeywordInput = it },
                        label = { Text("Örn: bilgisayarcılar, backend") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (notionKeywordInput.isNotBlank()) {
                                onAddNotionKeyword(notionKeywordInput)
                                notionKeywordInput = ""
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "İlgi alanı ekle")
                    }
                }

                Text(
                    text = "Bitiş Hatırlatma Süresi",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        30 to "30 dk önce",
                        120 to "2 saat önce",
                        1440 to "1 gün önce"
                    ).forEach { (mins, label) ->
                        FilterChip(
                            selected = settings.notionDeadlineReminderMinutes == mins,
                            onClick = { onSetNotionDeadlineReminderMinutes(mins) },
                            label = { Text(label) }
                        )
                    }
                }

                Text(
                    text = "Senkron Aralığı (Canlı takip açıkken)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "1 dk", 5 to "5 dk", 15 to "15 dk").forEach { (mins, label) ->
                        FilterChip(
                            selected = settings.notionSyncIntervalMinutes == mins,
                            onClick = { onSetNotionInterval(mins) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        // ============================================================
        // 3. İZİNLER & SİSTEM
        // ============================================================
        item(key = "section-permissions") {
            SettingsCardShell {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "İzinler & Sistem",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                PermissionRow(
                    label = "WhatsApp Bildirim Erişimi",
                    granted = permissions.notificationAccessGranted,
                    onFix = { openNotificationListenerSettings(context) }
                )

                if (!permissions.notificationAccessGranted) {
                    RestrictedSettingsTwoStepCard(
                        title = "Android 13–15 Kısıtlı Ayar Rehberi",
                        subtitle = "Bildirim erişimi kilitliyse önce uygulama bilgisinden kısıtlı ayarı aç:"
                    )
                }

                PermissionRow(
                    label = "Bildirim Gönderme İzni",
                    granted = permissions.postNotificationsGranted,
                    onFix = onRequestPostNotificationPermission
                )
                PermissionRow(
                    label = "Tam Zamanlı Alarm İzni",
                    granted = permissions.exactAlarmGranted,
                    onFix = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                            }
                        }
                    }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    PermissionRow(
                        label = "Tam Ekran Alarm İzni",
                        granted = permissions.fullScreenIntentGranted,
                        onFix = {
                            runCatching {
                                val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            }
                        }
                    )
                }
                PermissionRow(
                    label = "Pil Kısıtlaması Kaldırma (Önerilir)",
                    granted = permissions.ignoringBatteryOptimizations,
                    onFix = {
                        runCatching {
                            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            context.startActivity(intent)
                        }
                    }
                )

                HorizontalDivider(color = extended.subtleBorder)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Canlı Takip Servisi",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Açıkken Notion'u ${settings.notionSyncIntervalMinutes} dk aralıkla kontrol eder (kapalıysa 15 dk).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = settings.foregroundMonitoringEnabled,
                        onCheckedChange = onToggleForegroundMonitoring
                    )
                }

                HorizontalDivider(color = extended.subtleBorder)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Planların alarmını kendiliğinden kur",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Kesinleşen her plan için çalar. Saat değişirse alarm da taşınır, iptal olursa kalkar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = settings.autoReminderEnabled, onCheckedChange = onSetAutoReminder)
                }

                Text(
                    text = "Alarm ne kadar önce çalsın?",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0 to "Tam saatinde",
                        15 to "15 dk önce",
                        30 to "30 dk önce",
                        60 to "1 saat önce"
                    ).forEach { (mins, label) ->
                        FilterChip(
                            selected = settings.defaultAlarmLeadMinutes == mins,
                            onClick = { onSetDefaultLeadMinutes(mins) },
                            label = { Text(label) }
                        )
                    }
                }

                HorizontalDivider(color = extended.subtleBorder)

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
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = extended.personalAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Sabah Özeti Bildirimi",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Her sabah bugünkü toplantıları ve yaklaşan Notion bitişlerini tek bildirimde özetler.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = settings.dailyBriefingEnabled,
                        onCheckedChange = { enabled ->
                            onSetDailyBriefing(enabled, settings.dailyBriefingHour, settings.dailyBriefingMinute)
                        }
                    )
                }

                if (settings.dailyBriefingEnabled) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            7 to 30,
                            8 to 0,
                            8 to 30,
                            9 to 0
                        ).forEach { (h, m) ->
                            val label = "%02d:%02d".format(h, m)
                            FilterChip(
                                selected = settings.dailyBriefingHour == h && settings.dailyBriefingMinute == m,
                                onClick = { onSetDailyBriefing(true, h, m) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        // ============================================================
        // 4. GELİŞMİŞ — OPSİYONEL GEMİNİ AI (Collapsed by default)
        // ============================================================
        item(key = "section-advanced-ai") {
            SettingsCardShell {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvancedAi = !showAdvancedAi }
                        .padding(vertical = 2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Gelişmiş — Opsiyonel Gemini AI",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (settings.isAiActive) {
                                    "Gemini AI + Çevrimdışı Yedek Aktif"
                                } else {
                                    "Çevrimdışı Anahtar Kelime Motoru Aktif (API anahtarı isteğe bağlı)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (settings.isAiActive) extended.meetingAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showAdvancedAi) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (showAdvancedAi) "Daralt" else "Genişlet"
                    )
                }

                AnimatedVisibility(visible = showAdvancedAi) {
                    Column(
                        modifier = Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(color = extended.subtleBorder)

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (settings.isAiActive) extended.meetingContainer.copy(alpha = 0.65f) else extended.surfaceInset,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (settings.isAiActive) {
                                    "Aktif motor: Gemini AI + Çevrimdışı Yedek Aktif"
                                } else {
                                    "Aktif motor: Çevrimdışı Anahtar Kelime Motoru Aktif"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (settings.isAiActive) extended.onMeetingContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("İnternette Gemini AI kullan", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = aiEnabled, onCheckedChange = { aiEnabled = it })
                        }

                        OutlinedTextField(
                            value = geminiKeyInput,
                            onValueChange = {
                                val wasBlank = geminiKeyInput.isBlank()
                                geminiKeyInput = it
                                if (wasBlank && it.isNotBlank()) {
                                    aiEnabled = true
                                } else if (it.isBlank()) {
                                    aiEnabled = false
                                }
                            },
                            label = { Text("Gemini API Anahtarı (isteğe bağlı)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("Model", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppSettings.SUPPORTED_GEMINI_MODELS.forEach { model ->
                                FilterChip(
                                    selected = selectedGeminiModel == model,
                                    onClick = { selectedGeminiModel = model },
                                    label = { Text(model) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onSaveGemini(geminiKeyInput, selectedGeminiModel, aiEnabled) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Kaydet") }
                            OutlinedButton(
                                onClick = { onVerifyGeminiConnection(geminiKeyInput, selectedGeminiModel) },
                                enabled = !isCheckingAi,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isCheckingAi) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Bağlantıyı Doğrula")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Shows which build is installed
        item {
            Text(
                text = "Zaman Note ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
            )
        }
    }

    if (showAddChatDialog) {
        AddWhatsAppChatDialog(
            onDismiss = { showAddChatDialog = false },
            onConfirm = { name, isGroup ->
                onAddChatManually(name, isGroup)
                showAddChatDialog = false
            }
        )
    }
}

@Composable
private fun SettingsCardShell(content: @Composable () -> Unit) {
    val extended = ZamanNotThemeTokens.colors
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, extended.subtleBorder),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun TrackingModeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else extended.surfaceInset,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else extended.subtleBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WhatsAppChatRow(
    chat: TrackedGroupEntity,
    trackAllMode: Boolean,
    onToggleTracked: (Boolean) -> Unit,
    onToggleMuted: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val isActiveInCurrentMode = if (trackAllMode) !chat.isMuted else (chat.isTracked && !chat.isMuted)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = extended.surfaceInset,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (chat.isGroup) extended.meetingContainer else extended.notionContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = if (chat.isGroup) Icons.Filled.Group else Icons.Filled.Person,
                        contentDescription = null,
                        tint = if (chat.isGroup) extended.onMeetingContainer else extended.onNotionContainer,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (chat.isGroup) "Grup" else "Kişi",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (chat.isGroup) extended.onMeetingContainer else extended.onNotionContainer
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chat.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusHint = when {
                    trackAllMode && chat.isMuted -> "Takip kapalı"
                    trackAllMode -> "İzleniyor"
                    chat.isTracked && !chat.isMuted -> "Seçili · İzleniyor"
                    else -> "Takipte değil"
                }
                Text(
                    text = statusHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActiveInCurrentMode) extended.meetingAccent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Switch(
                checked = isActiveInCurrentMode,
                onCheckedChange = { active ->
                    if (trackAllMode) {
                        onToggleMuted(!active)
                    } else {
                        if (active && chat.isMuted) {
                            onToggleMuted(false)
                        }
                        onToggleTracked(active)
                    }
                }
            )

            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Sohbeti sil",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun AddWhatsAppChatDialog(
    onDismiss: () -> Unit,
    onConfirm: (displayName: String, isGroup: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var isGroup by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Grup veya Kişi Ekle", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("WhatsApp adı") },
                    placeholder = { Text("Örn: Bilgisayarcılar veya Ahmet") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isGroup,
                        onClick = { isGroup = true },
                        leadingIcon = { Icon(Icons.Filled.Group, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Grup") }
                    )
                    FilterChip(
                        selected = !isGroup,
                        onClick = { isGroup = false },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Kişi") }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.trim().isNotEmpty()) {
                        onConfirm(name.trim(), isGroup)
                    }
                },
                enabled = name.trim().isNotEmpty()
            ) { Text("Ekle") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("İptal") }
        }
    )
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onFix: () -> Unit) {
    val extended = ZamanNotThemeTokens.colors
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
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (granted) extended.meetingAccent else extended.personalAccent,
                modifier = Modifier.size(19.dp)
            )
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
        if (!granted) {
            TextButton(onClick = onFix) {
                Text("Aç", fontWeight = FontWeight.SemiBold)
            }
        } else {
            Surface(shape = RoundedCornerShape(50), color = extended.meetingContainer) {
                Text(
                    text = "Açık",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.onMeetingContainer,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }
    }
}
