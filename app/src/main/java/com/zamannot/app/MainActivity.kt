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
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.zamannot.app.service.NotificationHelper
import com.zamannot.app.ui.GroupsScreen
import com.zamannot.app.ui.MainViewModel
import com.zamannot.app.ui.MeetingsScreen
import com.zamannot.app.ui.NotionScreen
import com.zamannot.app.ui.SettingsScreen
import com.zamannot.app.ui.theme.ZamanNotTheme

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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        captureTabFromIntent(intent)
    }

    private fun captureTabFromIntent(intent: Intent?) {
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
    val settings by viewModel.settings.collectAsState()
    val meetings by viewModel.meetings.collectAsState()
    val notionTasks by viewModel.notionTasks.collectAsState()
    val unreadNotionCount by viewModel.unreadNotionCount.collectAsState()
    val groups by viewModel.groups.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val isSyncingNotion by viewModel.isSyncingNotion.collectAsState()
    val isTestingAi by viewModel.isTestingAi.collectAsState()
    val notionUsers by viewModel.notionUsers.collectAsState()
    val simulatorLog by viewModel.simulatorLog.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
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

    val topTitle = when (selectedTab) {
        0 -> "ZamanNot · Toplantılar"
        1 -> "ZamanNot · Notion"
        2 -> "ZamanNot · Gruplar & Test"
        else -> "ZamanNot · Ayarlar"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(topTitle, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Schedule, contentDescription = null) },
                    label = { Text("Toplantılar") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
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
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Groups, contentDescription = null) },
                    label = { Text("Gruplar") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Ayarlar") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> MeetingsScreen(
                    meetings = meetings,
                    settings = settings,
                    permissions = permissions,
                    decodeCandidates = viewModel::decodeStringList,
                    onSetAlarm = viewModel::setMeetingAlarm,
                    onUpdateNote = viewModel::updateMeetingNoteText,
                    onManualConfirm = viewModel::manuallyConfirmDiscussingMeeting,
                    onDeleteMeeting = viewModel::deleteMeeting,
                    onOpenGroupsTab = { selectedTab = 2 }
                )
                1 -> NotionScreen(
                    tasks = notionTasks,
                    settings = settings,
                    isSyncing = isSyncingNotion,
                    unreadCount = unreadNotionCount,
                    onSyncNow = viewModel::syncNotionNow,
                    onMarkRead = viewModel::markNotionTaskRead,
                    onMarkAllRead = viewModel::markAllNotionRead,
                    onSetTaskAlarm = viewModel::setNotionTaskAlarm,
                    onOpenSettingsTab = { selectedTab = 3 }
                )
                2 -> GroupsScreen(
                    groups = groups,
                    simulatorLog = simulatorLog,
                    onToggleGroup = viewModel::toggleGroupTracking,
                    onAddGroup = viewModel::addGroupManually,
                    onDeleteGroup = viewModel::deleteGroup,
                    onSendSimulated = viewModel::sendSimulatedMessage,
                    onRunScenarioDiscussConfirm = viewModel::runScenarioDiscussionThenConfirm,
                    onRunScenarioPastRejected = viewModel::runScenarioPastMeetingRejected,
                    onRunScenarioReschedule = viewModel::runScenarioReschedule,
                    onRunScenarioCancel = viewModel::runScenarioCancel,
                    onClearSimulatorLog = viewModel::clearSimulatorLog
                )
                else -> SettingsScreen(
                    settings = settings,
                    permissions = permissions,
                    notionUsers = notionUsers,
                    isSyncingNotion = isSyncingNotion,
                    isTestingAi = isTestingAi,
                    onRequestPostNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onSaveNotionToken = viewModel::saveNotionToken,
                    onTestNotionAndFetchUsers = viewModel::testNotionAndFetchUsers,
                    onSelectNotionUser = viewModel::selectNotionUser,
                    onAddKeyword = viewModel::addInterestKeyword,
                    onRemoveKeyword = viewModel::removeInterestKeyword,
                    onSetNotionNotifyAll = viewModel::setNotionNotifyAll,
                    onSetNotionInterval = viewModel::setNotionSyncInterval,
                    onSaveGemini = viewModel::saveGeminiSettings,
                    onTestGemini = viewModel::testGeminiConnection,
                    onSetDefaultLeadMinutes = viewModel::setDefaultAlarmLeadMinutes,
                    onToggleForegroundMonitoring = viewModel::toggleForegroundMonitoring
                )
            }
        }
    }
}
