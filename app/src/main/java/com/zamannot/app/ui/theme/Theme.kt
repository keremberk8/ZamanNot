package com.zamannot.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Core brand & semantic colors (WCAG AA/AAA verified on light and dark surfaces)
val IndigoPrimary = Color(0xFF2E3A8C)
val IndigoContainerLight = Color(0xFFE8ECFF)
val IndigoLight = IndigoContainerLight
val IndigoOnContainerLight = Color(0xFF192059)

val EmeraldConfirmed = Color(0xFF047857)
val EmeraldContainerLight = Color(0xFFD1FAE5)
val EmeraldContainerDark = Color(0xFF064E3B)

val AmberDiscussing = Color(0xFFB45309)
val AmberContainerLight = Color(0xFFFEF3C7)
val AmberContainerDark = Color(0xFF5C2D0C)

val CoralAlert = Color(0xFFBE123C)
val CoralContainerLight = Color(0xFFFFE4E6)
val CoralContainerDark = Color(0xFF6D1029)

@Immutable
data class ZamanNotExtendedColors(
    val meetingAccent: Color,
    val meetingContainer: Color,
    val onMeetingContainer: Color,
    val notionAccent: Color,
    val notionContainer: Color,
    val onNotionContainer: Color,
    val personalAccent: Color,
    val personalContainer: Color,
    val onPersonalContainer: Color,
    val subtleBorder: Color,
    val surfaceInset: Color,
    val urgentAccent: Color,
    val urgentContainer: Color,
    val onUrgentContainer: Color
)

private val LightExtendedColors = ZamanNotExtendedColors(
    meetingAccent = Color(0xFF047857),
    meetingContainer = Color(0xFFD1FAE5),
    onMeetingContainer = Color(0xFF064E3B),
    notionAccent = Color(0xFF2E3A8C),
    notionContainer = Color(0xFFE8ECFF),
    onNotionContainer = Color(0xFF192059),
    personalAccent = Color(0xFFB45309),
    personalContainer = Color(0xFFFEF3C7),
    onPersonalContainer = Color(0xFF78350F),
    subtleBorder = Color(0xFFE2E8F0),
    surfaceInset = Color(0xFFF1F3F7),
    urgentAccent = Color(0xFFBE123C),
    urgentContainer = Color(0xFFFFE4E6),
    onUrgentContainer = Color(0xFF881337)
)

private val DarkExtendedColors = ZamanNotExtendedColors(
    meetingAccent = Color(0xFF34D399),
    meetingContainer = Color(0xFF064E3B),
    onMeetingContainer = Color(0xFFA7F3D0),
    notionAccent = Color(0xFF93A8FF),
    notionContainer = Color(0xFF222F6E),
    onNotionContainer = Color(0xFFE0E7FF),
    personalAccent = Color(0xFFFBBF24),
    personalContainer = Color(0xFF5C2D0C),
    onPersonalContainer = Color(0xFFFEF3C7),
    subtleBorder = Color(0xFF27344F),
    surfaceInset = Color(0xFF1B2640),
    urgentAccent = Color(0xFFFB7185),
    urgentContainer = Color(0xFF6D1029),
    onUrgentContainer = Color(0xFFFFE4E6)
)

val LocalZamanNotColors = staticCompositionLocalOf { LightExtendedColors }

object ZamanNotThemeTokens {
    val colors: ZamanNotExtendedColors
        @Composable get() = LocalZamanNotColors.current
}

private val LightColorScheme = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = Color.White,
    primaryContainer = IndigoContainerLight,
    onPrimaryContainer = IndigoOnContainerLight,
    secondary = EmeraldConfirmed,
    onSecondary = Color.White,
    secondaryContainer = EmeraldContainerLight,
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = AmberDiscussing,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = Color(0xFF78350F),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEEF1F6),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F3F7),
    surfaceContainer = Color(0xFFECEFF4),
    surfaceContainerHigh = Color(0xFFE4E8F0),
    surfaceContainerHighest = Color(0xFFDCE1EC),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = CoralAlert,
    onError = Color.White,
    errorContainer = CoralContainerLight,
    onErrorContainer = Color(0xFF881337)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF93A8FF),
    onPrimary = Color(0xFF101A4B),
    primaryContainer = Color(0xFF222F6E),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF022C22),
    secondaryContainer = EmeraldContainerDark,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131C31),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1D2942),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF0E1629),
    surfaceContainerLow = Color(0xFF17223B),
    surfaceContainer = Color(0xFF1B2640),
    surfaceContainerHigh = Color(0xFF222F4D),
    surfaceContainerHighest = Color(0xFF2A395B),
    outline = Color(0xFF3D4E70),
    outlineVariant = Color(0xFF27344F),
    error = Color(0xFFFB7185),
    onError = Color(0xFF4C0519),
    errorContainer = CoralContainerDark,
    onErrorContainer = Color(0xFFFFE4E6)
)

private val ZamanNotTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.15).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
)

/**
 * Helper style modifier for tabular numerals (clocks, countdowns, calendar dates).
 */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
fun ZamanNotTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalZamanNotColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ZamanNotTypography,
            content = content
        )
    }
}
