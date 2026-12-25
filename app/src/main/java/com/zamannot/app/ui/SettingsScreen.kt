package com.zamannot.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.NotionUserInfo

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    permissions: PermissionSnapshot,
    notionUsers: List<NotionUserInfo>,
    isSyncingNotion: Boolean,
    isTestingAi: Boolean,
    onRequestPostNotificationPermission: () -> Unit,
    onSaveNotionToken: (String) -> Unit,
    onTestNotionAndFetchUsers: (String) -> Unit,
    onSelectNotionUser: (String, String, String) -> Unit,
    onAddKeyword: (String) -> Unit,
    onRemoveKeyword: (String) -> Unit,
    onSetNotionNotifyAll: (Boolean) -> Unit,
    onSetNotionInterval: (Int) -> Unit,
    onSaveGemini: (String, String, Boolean) -> Unit,
    onTestGemini: (String, String) -> Unit,
    onSetDefaultLeadMinutes: (Int) -> Unit,
    onToggleForegroundMonitoring: (Boolean) -> Unit
) {
    val context = LocalContext.current

    var notionTokenInput by remember(settings.notionToken) { mutableStateOf(settings.notionToken) }
    var manualUserName by remember(settings.notionUserName) { mutableStateOf(settings.notionUserName) }
    var manualUserEmail by remember(settings.notionUserEmail) { mutableStateOf(settings.notionUserEmail) }
    var keywordInput by remember { mutableStateOf("") }
    var showNotionGuide by remember { mutableStateOf(false) }

    var geminiKeyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var selectedGeminiModel by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var aiEnabled by remember(settings.aiEnabled) { mutableStateOf(settings.aiEnabled) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Permissions Checklist
        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("İzinler ve Arka Plan Çalışması", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }

                    PermissionRow(
                        label = "WhatsApp Bildirim Erişimi",
                        granted = permissions.notificationAccessGranted,
                        onFix = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    )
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

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Canlı Arka Plan Takip Servisi", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Açıkken Notion'u ${settings.notionSyncIntervalMinutes} dk aralıkla kontrol eder (kapalıysa 15 dk).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.foregroundMonitoringEnabled,
                            onCheckedChange = onToggleForegroundMonitoring
                        )
                    }
                }
            }
        }

        // 2. Notion Configuration
        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Notion Bağlantısı ve Filtreler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }

                    TextButton(
                        onClick = { showNotionGuide = !showNotionGuide },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(if (showNotionGuide) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                        Text("Notion Token nasıl alınır? (4 adım)")
                    }
                    AnimatedVisibility(visible = showNotionGuide) {
                        Text(
                            text = "1. notion.so/my-integrations adresine git ve 'New integration' oluştur.\n" +
                                "2. 'Internal Integration Secret' anahtarını kopyalayıp aşağıya yapıştır.\n" +
                                "3. Bildirim almak istediğin tüm Notion veritabanlarını/sayfalarını aç -> sağ üst '...' -> Connections -> oluşturduğun entegrasyonu ekle.\n" +
                                "4. 'Kullanıcıları Getir'e basıp kendi hesabını seç ve 'bilgisayarcılar' gibi ilgi alanı kelimelerini ayarla.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedTextField(
                        value = notionTokenInput,
                        onValueChange = { notionTokenInput = it },
                        label = { Text("Notion Integration Token (ntn_... / secret_...)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onSaveNotionToken(notionTokenInput) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Token Kaydet") }
                        OutlinedButton(
                            onClick = { onTestNotionAndFetchUsers(notionTokenInput) },
                            enabled = !isSyncingNotion,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isSyncingNotion) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Kullanıcıları Getir")
                            }
                        }
                    }

                    if (notionUsers.isNotEmpty()) {
                        Text("Kendini seç (Sana atanan görevler için):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        Text("Ad / E-posta bilgisini kaydet")
                    }

                    Text("İlgi Alanı / Ekip Kelimeleri:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        settings.notionInterestKeywords.forEach { kw ->
                            InputChip(
                                selected = true,
                                onClick = { onRemoveKeyword(kw) },
                                label = { Text(kw) },
                                trailingIcon = {
                                    Icon(Icons.Default.Close, contentDescription = "Kaldır", modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = keywordInput,
                            onValueChange = { keywordInput = it },
                            label = { Text("Örn: bilgisayarcılar, backend") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            onAddKeyword(keywordInput)
                            keywordInput = ""
                        }) {
                            Icon(Icons.Default.Add, contentDescription = "Ekle")
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Tüm yeni görevleri bildir (filtre kapalı)", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = settings.notionNotifyAll, onCheckedChange = onSetNotionNotifyAll)
                    }

                    Text("Kontrol Aralığı (Canlı servis açıkken):", style = MaterialTheme.typography.labelMedium)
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
        }

        // 3. Hybrid AI Engine (Gemini + Offline Fallback)
        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Hibrit Analiz Motoru (Online AI + Offline)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "İnternet varsa ve API anahtarı giriliyse Gemini AI analiz eder; internet yoksa veya hata olursa otomatik olarak cihaz içi Türkçe kural motoru devreye girer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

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
                        onValueChange = { geminiKeyInput = it },
                        label = { Text("Gemini API Anahtarı (opsiyonel)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Model:", style = MaterialTheme.typography.labelMedium)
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
                        ) { Text("AI Ayarlarını Kaydet") }
                        OutlinedButton(
                            onClick = { onTestGemini(geminiKeyInput, selectedGeminiModel) },
                            enabled = !isTestingAi,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isTestingAi) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("API Test Et")
                            }
                        }
                    }
                }
            }
        }

        // 4. Default Alarm Lead Time
        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Varsayılan Alarm Önceliği", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Tam saatinde", 15 to "15 dk önce", 30 to "30 dk önce", 60 to "1 saat önce").forEach { (mins, label) ->
                            FilterChip(
                                selected = settings.defaultAlarmLeadMinutes == mins,
                                onClick = { onSetDefaultLeadMinutes(mins) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onFix: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
        if (!granted) {
            TextButton(onClick = onFix, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                Text("Aç", style = MaterialTheme.typography.labelMedium)
            }
        } else {
            Text("Açık", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
