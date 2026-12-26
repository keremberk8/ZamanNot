package com.zamannot.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.service.NotificationHelper
import com.zamannot.app.service.WhatsAppNotificationListenerService
import com.zamannot.app.ui.CalendarScreen
import com.zamannot.app.ui.MainViewModel
import com.zamannot.app.ui.MeetingsScreen
import com.zamannot.app.ui.NotionScreen
import com.zamannot.app.ui.SettingsScreen
import com.zamannot.app.ui.theme.ZamanNotTheme
import com.zamannot.app.ui.theme.ZamanNotThemeTokens
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HEADER_DATE_FMT = DateTimeFormatter.ofPattern("d MMMM EEEE", TurkishTextUtils.TR_LOCALE)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var requestedTabFromIntent by mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureTabFromIntent(intent)

        setContent {
            ZamanNotTheme {
                ZamanNotAppScaffold(
                    viewModel = viewModel,
                    externalTabRequest = requestedTabFromIntent,
                    onConsumeTabRequest = { requestedTabFromIntent = -1 }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
        if (WhatsAppNotificationListenerService.isNotificationAccessEnabled(this)) {
            WhatsAppNotificationListenerService.requestRebindSafe(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        captureTabFromIntent(intent)
    }

    private fun captureTabFromIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            requestedTabFromIntent = NotificationHelper.TAB_MEETINGS
            viewModel.handleSharedIntent(intent)
            intent.action = null
            return
        }
        val tab = intent?.getIntExtra(NotificationHelper.EXTRA_OPEN_TAB, -1) ?: -1
        if (tab in 0..3) {
            requestedTabFromIntent = tab
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZamanNotAppScaffold(
    viewModel: MainViewModel,
    externalTabRequest: Int,
    onConsumeTabRequest: () -> Unit
) {
    val extended = ZamanNotThemeTokens.colors
    val settings by viewModel.settings.collectAsState()
    val meetings by viewModel.meetings.collectAsState()
    val notionTasks by viewModel.notionTasks.collectAsState()
    val unreadNotionCount by viewModel.unreadNotionCount.collectAsState()
    val groups by viewModel.groups.collectAsState()
    val alarms by viewModel.alarms.collectAsState()
    val calendarEvents by viewModel.calendarEvents.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val isSyncingNotion by viewModel.isSyncingNotion.collectAsState()
    val isCheckingAi by viewModel.isCheckingAi.collectAsState()
    val isSyncingBridge by viewModel.isSyncingBridge.collectAsState()
    val bridgeStatusReport by viewModel.bridgeStatusReport.collectAsState()
    val bridgePairingCode by viewModel.bridgePairingCode.collectAsState()
    val notionUsers by viewModel.notionUsers.collectAsState()
    val notionConnectionReport by viewModel.notionConnectionReport.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(NotificationHelper.TAB_MEETINGS) }
    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        viewModel.emitMessage(
            if (granted) "Bildirim izni verildi." else "Bildirim izni verilmedi."
        )
    }

    LaunchedEffect(externalTabRequest) {
        if (externalTabRequest in 0..3) {
            selectedTab = externalTabRequest
            onConsumeTabRequest()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val todayFormatted = remember {
        LocalDate.now(ZoneId.systemDefault())
            .format(HEADER_DATE_FMT)
            .replaceFirstChar { it.titlecase(TurkishTextUtils.TR_LOCALE) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        when (selectedTab) {
                            NotificationHelper.TAB_MEETINGS -> Column {
                                Text(
                                    text = "ZamanNot",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = todayFormatted,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            NotificationHelper.TAB_CALENDAR -> Text(
                                text = "Takvim",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            NotificationHelper.TAB_NOTION -> Text(
                                text = "Notion",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            else -> Text(
                                text = "Ayarlar",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
                HorizontalDivider(color = extended.subtleBorder)
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                HorizontalDivider(color = extended.subtleBorder)
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == NotificationHelper.TAB_MEETINGS,
                        onClick = { selectedTab = NotificationHelper.TAB_MEETINGS },
                        icon = { Icon(Icons.Filled.Today, contentDescription = null) },
                        label = { Text("Bugün") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == NotificationHelper.TAB_CALENDAR,
                        onClick = { selectedTab = NotificationHelper.TAB_CALENDAR },
                        icon = { Icon(Icons.Filled.CalendarMonth, contentDescription = null) },
                        label = { Text("Takvim") }
                    )
                    // Notion is optional; it only takes a tab once it is connected
                    if (settings.hasNotionToken || notionTasks.isNotEmpty()) {
                        NavigationBarItem(
                            selected = selectedTab == NotificationHelper.TAB_NOTION,
                            onClick = { selectedTab = NotificationHelper.TAB_NOTION },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (unreadNotionCount > 0) {
                                            Badge { Text(unreadNotionCount.coerceAtMost(99).toString()) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = null)
                                }
                            },
                            label = { Text("Notion") }
                        )
                    }
                    NavigationBarItem(
                        selected = selectedTab == NotificationHelper.TAB_SETTINGS,
                        onClick = { selectedTab = NotificationHelper.TAB_SETTINGS },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        label = { Text("Ayarlar") }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                NotificationHelper.TAB_MEETINGS -> MeetingsScreen(
                    meetings = meetings,
                    alarms = alarms,
                    notionTasks = notionTasks,
                    settings = settings,
                    permissions = permissions,
                    lastMessageMillis = groups.maxOfOrNull { it.lastMessageTimeMillis } ?: 0L,
                    decodeCandidates = viewModel::decodeStringList,
                    onSetAlarm = viewModel::setMeetingAlarm,
                    onRemoveAlarm = viewModel::removeMeetingAlarm,
                    onUpdateNote = viewModel::updateMeetingNoteText,
                    onManualConfirm = viewModel::manuallyConfirmDiscussingMeeting,
                    onDeleteMeeting = viewModel::deleteMeeting,
                    onAddManualAlarm = viewModel::addManualAlarm,
                    onToggleAlarm = viewModel::toggleAlarm,
                    onDeleteAlarm = viewModel::deleteAlarm,
                    onSetNotionTaskAlarm = viewModel::setNotionTaskAlarm,
                    onOpenSettingsTab = { selectedTab = NotificationHelper.TAB_SETTINGS },
                    onOpenCalendarTab = { selectedTab = NotificationHelper.TAB_CALENDAR }
                )

                NotificationHelper.TAB_CALENDAR -> CalendarScreen(
                    meetings = meetings,
                    notionTasks = notionTasks,
                    calendarEvents = calendarEvents,
                    alarms = alarms,
                    defaultLeadMinutes = settings.defaultAlarmLeadMinutes,
                    onAddPersonalEvent = viewModel::addPersonalCalendarEvent,
                    onDeletePersonalEvent = viewModel::deletePersonalCalendarEvent,
                    onSetMeetingAlarm = viewModel::setMeetingAlarm,
                    onRemoveMeetingAlarm = viewModel::removeMeetingAlarm,
                    onSetNotionAlarm = viewModel::setNotionTaskAlarm,
                    onToggleNotionCompleted = viewModel::toggleNotionTaskCompleted,
                    onToggleAlarmEnabled = viewModel::toggleAlarm,
                    onDeleteAlarm = viewModel::deleteAlarm
                )

                NotificationHelper.TAB_NOTION -> NotionScreen(
                    tasks = notionTasks,
                    settings = settings,
                    isSyncing = isSyncingNotion,
                    unreadCount = unreadNotionCount,
                    onSyncNow = viewModel::syncNotionNow,
                    onMarkRead = viewModel::markNotionTaskRead,
                    onMarkAllRead = viewModel::markAllNotionRead,
                    onToggleCompleted = viewModel::toggleNotionTaskCompleted,
                    onSetTaskAlarm = viewModel::setNotionTaskAlarm,
                    onOpenSettingsTab = { selectedTab = NotificationHelper.TAB_SETTINGS }
                )

                else -> SettingsScreen(
                    settings = settings,
                    permissions = permissions,
                    groups = groups,
                    notionUsers = notionUsers,
                    notionConnectionReport = notionConnectionReport,
                    bridgeStatusReport = bridgeStatusReport,
                    bridgePairingCode = bridgePairingCode,
                    isSyncingNotion = isSyncingNotion,
                    isSyncingBridge = isSyncingBridge,
                    isCheckingAi = isCheckingAi,
                    onRequestPostNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onSetWhatsAppTrackAll = viewModel::setWhatsAppTrackAll,
                    onToggleGroupTracking = viewModel::toggleGroupTracking,
                    onToggleGroupMuted = viewModel::toggleGroupMuted,
                    onAddChatManually = viewModel::addChatManually,
                    onDeleteGroup = viewModel::deleteGroup,
                    onAddWhatsAppKeyword = viewModel::addWhatsAppKeyword,
                    onRemoveWhatsAppKeyword = viewModel::removeWhatsAppKeyword,
                    onResetWhatsAppKeywords = viewModel::resetWhatsAppKeywords,
                    onSaveBridgeConfig = viewModel::saveBridgeConfig,
                    onTestBridgeConnection = viewModel::testBridgeConnection,
                    onRequestBridgePairingCode = viewModel::requestBridgePairingCode,
                    onSyncBridgeNow = viewModel::syncBridgeNow,
                    onSaveNotionToken = viewModel::saveNotionToken,
                    onFetchNotionUsers = viewModel::fetchNotionUsers,
                    onSelectNotionUser = viewModel::selectNotionUser,
                    onAddNotionKeyword = viewModel::addInterestKeyword,
                    onRemoveNotionKeyword = viewModel::removeInterestKeyword,
                    onSetNotionNotifyAll = viewModel::setNotionNotifyAll,
                    onSetNotionDeadlineReminderMinutes = viewModel::setNotionDeadlineReminderMinutes,
                    onSetNotionInterval = viewModel::setNotionSyncInterval,
                    onSaveGemini = viewModel::saveGeminiSettings,
                    onVerifyGeminiConnection = viewModel::verifyGeminiConnection,
                    onSetDefaultLeadMinutes = viewModel::setDefaultAlarmLeadMinutes,
                    onSetAutoReminder = viewModel::setAutoReminderEnabled,
                    onSetDailyBriefing = viewModel::setDailyBriefing,
                    onToggleForegroundMonitoring = viewModel::toggleForegroundMonitoring
                )
            }
        }
    }
}
