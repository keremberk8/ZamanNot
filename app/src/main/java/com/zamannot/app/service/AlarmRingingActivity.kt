package com.zamannot.app.service

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class RingingAlarmUiState(
    val alarmId: Long = -1L,
    val title: String = "Zaman Note Alarmı",
    val subtitle: String = "",
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    val sourceType: String = "MANUAL",
    val sourceId: String = "",
    val actionUrl: String = ""
)

class AlarmRingingActivity : ComponentActivity() {
    private var alarmUiState by mutableStateOf(RingingAlarmUiState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureLockScreenDisplay()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        alarmUiState = extractState(intent)

        setContent {
            val state = alarmUiState

            LaunchedEffect(Unit) {
                AlarmRingingService.alarmStoppedEvents.collect {
                    finish()
                }
            }

            BackHandler(enabled = true) {
                // Require an explicit Dismiss or Snooze tap so audio is never orphaned
            }

            AlarmRingingTheme {
                AlarmRingingScreen(
                    state = state,
                    onDismiss = {
                        AlarmRingingService.dismiss(this, state.alarmId)
                        finish()
                    },
                    onOpenLink = { url ->
                        AlarmRingingService.dismiss(this, state.alarmId)
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                        }
                        finish()
                    },
                    onSnooze = {
                        AlarmRingingService.snooze(
                            context = this,
                            alarmId = state.alarmId,
                            title = state.title,
                            subtitle = state.subtitle,
                            vibrate = state.vibrate,
                            snoozeMinutes = state.snoozeMinutes,
                            sourceType = state.sourceType,
                            sourceId = state.sourceId,
                            actionUrl = state.actionUrl
                        )
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        alarmUiState = extractState(intent)
    }

    private fun configureLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun extractState(intent: Intent?): RingingAlarmUiState {
        return RingingAlarmUiState(
            alarmId = intent?.getLongExtra(AlarmRingingService.EXTRA_ALARM_ID, -1L) ?: -1L,
            title = intent?.getStringExtra(AlarmRingingService.EXTRA_TITLE)
                ?.takeIf { it.isNotBlank() } ?: "Zaman Note Alarmı",
            subtitle = intent?.getStringExtra(AlarmRingingService.EXTRA_SUBTITLE).orEmpty(),
            vibrate = intent?.getBooleanExtra(AlarmRingingService.EXTRA_VIBRATE, true) ?: true,
            snoozeMinutes = (intent?.getIntExtra(AlarmRingingService.EXTRA_SNOOZE_MINUTES, 10) ?: 10)
                .coerceIn(1, 60),
            sourceType = intent?.getStringExtra(AlarmRingingService.EXTRA_SOURCE_TYPE) ?: "MANUAL",
            sourceId = intent?.getStringExtra(AlarmRingingService.EXTRA_SOURCE_ID).orEmpty(),
            actionUrl = intent?.getStringExtra(AlarmRingingService.EXTRA_ACTION_URL).orEmpty()
        )
    }

    companion object {
        fun createIntent(
            context: Context,
            alarmId: Long,
            title: String,
            subtitle: String,
            vibrate: Boolean,
            snoozeMinutes: Int,
            sourceType: String = "MANUAL",
            sourceId: String = "",
            actionUrl: String = ""
        ): Intent {
            return Intent(context, AlarmRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(AlarmRingingService.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmRingingService.EXTRA_TITLE, title)
                putExtra(AlarmRingingService.EXTRA_SUBTITLE, subtitle)
                putExtra(AlarmRingingService.EXTRA_VIBRATE, vibrate)
                putExtra(AlarmRingingService.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                putExtra(AlarmRingingService.EXTRA_SOURCE_TYPE, sourceType)
                putExtra(AlarmRingingService.EXTRA_SOURCE_ID, sourceId)
                putExtra(AlarmRingingService.EXTRA_ACTION_URL, actionUrl)
            }
        }
    }
}

private val AlarmDarkScheme = darkColorScheme(
    primary = Color(0xFF818CF8),
    onPrimary = Color(0xFF0F172A),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFFCBD5E1),
    error = Color(0xFFE11D48),
    onError = Color.White
)

@Composable
private fun AlarmRingingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AlarmDarkScheme,
        content = content
    )
}

@Composable
private fun AlarmRingingScreen(
    state: RingingAlarmUiState,
    onDismiss: () -> Unit,
    onOpenLink: (String) -> Unit,
    onSnooze: () -> Unit
) {
    val trLocale = remember { Locale.forLanguageTag("tr-TR") }
    val timeFmt = remember(trLocale) { DateTimeFormatter.ofPattern("HH:mm", trLocale) }
    val dateFmt = remember(trLocale) { DateTimeFormatter.ofPattern("d MMMM EEEE", trLocale) }

    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(1_000L)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "alarmPulse")
    val outerScale by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outerScale"
    )
    val outerAlpha by pulseTransition.animateFloat(
        initialValue = 0.36f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outerAlpha"
    )

    val sourceBadgeLabel = when (state.sourceType.uppercase(Locale.ROOT)) {
        "MEETING" -> "WhatsApp Toplantı Alarmı"
        "NOTION" -> "Notion Görev Alarmı"
        else -> "Zaman Note Alarmı"
    }
    val sourceBadgeColor = when (state.sourceType.uppercase(Locale.ROOT)) {
        "MEETING" -> Color(0xFF10B981)
        "NOTION" -> Color(0xFFF59E0B)
        else -> Color(0xFF818CF8)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF090F1E),
                        Color(0xFF0F172A),
                        Color(0xFF131D36)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top source badge & live clock
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = sourceBadgeColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, sourceBadgeColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = sourceBadgeLabel,
                        color = sourceBadgeColor,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                Text(
                    text = now.format(timeFmt),
                    color = Color(0xFFF8FAFC),
                    style = TextStyle(
                        fontSize = 76.sp,
                        lineHeight = 82.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.5).sp,
                        fontFeatureSettings = "tnum"
                    )
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = now.format(dateFmt),
                    color = Color(0xFF94A3B8),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
            }

            // Center pulsing emblem + alarm title & source info
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(116.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .scale(outerScale)
                            .background(
                                color = Color(0xFF818CF8).copy(alpha = outerAlpha),
                                shape = CircleShape
                            )
                    )
                    Surface(
                        modifier = Modifier.size(74.dp),
                        shape = CircleShape,
                        color = Color(0xFF1E293B),
                        border = BorderStroke(1.5.dp, Color(0xFF6366F1).copy(alpha = 0.65f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Alarm,
                                contentDescription = "Alarm çalıyor",
                                tint = Color(0xFFE0E7FF),
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = state.title,
                    color = Color(0xFFF8FAFC),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                if (state.subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1E293B).copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, Color(0xFF334155))
                    ) {
                        Text(
                            text = state.subtitle,
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                        )
                    }
                }
            }

            // Bottom action controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.actionUrl.isNotBlank()) {
                    val platform = com.zamannot.app.domain.TurkishTextUtils.detectMeetingPlatformLabel(state.actionUrl)
                    Button(
                        onClick = { onOpenLink(state.actionUrl) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF059669),
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = if (state.sourceType.equals("NOTION", ignoreCase = true)) {
                                "Notion'da Aç ve Kapat"
                            } else {
                                "Kapat ve $platform'e Katıl"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE11D48),
                        contentColor = Color.White
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AlarmOff,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Alarmı Kapat",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.25.dp, Color(0xFFF59E0B).copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color(0xFFFDE68A)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Snooze,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "${state.snoozeMinutes} dk Ertele",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
