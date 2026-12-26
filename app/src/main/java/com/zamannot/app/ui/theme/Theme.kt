package com.zamannot.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// One blue accent; amber only for "not sure yet", red only for cancellations and errors
val IndigoPrimary = Color(0xFF3451D1)
val IndigoContainerLight = Color(0xFFE7EBFB)
val IndigoLight = IndigoContainerLight
val IndigoOnContainerLight = Color(0xFF17235C)

val EmeraldConfirmed = Color(0xFF047857)
val EmeraldContainerLight = Color(0xFFD1FAE5)
val EmeraldContainerDark = Color(0xFF064E3B)

val AmberDiscussing = Color(0xFF8F5300)
val AmberContainerLight = Color(0xFFFBEFD8)
val AmberContainerDark = Color(0xFF4A3000)

val CoralAlert = Color(0xFFB3261E)
val CoralContainerLight = Color(0xFFFCE4E2)
val CoralContainerDark = Color(0xFF5F1612)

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
    meetingAccent = IndigoPrimary,
    meetingContainer = IndigoContainerLight,
    onMeetingContainer = IndigoOnContainerLight,
    notionAccent = Color(0xFF4A5064),
    notionContainer = Color(0xFFECEEF2),
    onNotionContainer = Color(0xFF1D2030),
    personalAccent = AmberDiscussing,
    personalContainer = AmberContainerLight,
    onPersonalContainer = Color(0xFF5C3600),
    subtleBorder = Color(0xFFE8EAEF),
    surfaceInset = Color(0xFFF0F1F5),
    urgentAccent = CoralAlert,
    urgentContainer = CoralContainerLight,
    onUrgentContainer = Color(0xFF7A1A14)
)

private val DarkExtendedColors = ZamanNotExtendedColors(
    meetingAccent = Color(0xFFA5B4FF),
    meetingContainer = Color(0xFF252C55),
    onMeetingContainer = Color(0xFFDEE3FF),
    notionAccent = Color(0xFFBFC4D6),
    notionContainer = Color(0xFF272A33),
    onNotionContainer = Color(0xFFE6E8F0),
    personalAccent = Color(0xFFF2B94B),
    personalContainer = AmberContainerDark,
    onPersonalContainer = Color(0xFFFCEBC8),
    subtleBorder = Color(0xFF282B33),
    surfaceInset = Color(0xFF22252D),
    urgentAccent = Color(0xFFFF9C92),
    urgentContainer = CoralContainerDark,
    onUrgentContainer = Color(0xFFFFE4E1)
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
    secondary = IndigoPrimary,
    onSecondary = Color.White,
    secondaryContainer = IndigoContainerLight,
    onSecondaryContainer = IndigoOnContainerLight,
    tertiary = AmberDiscussing,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = Color(0xFF5C3600),
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF15171C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF15171C),
    surfaceVariant = Color(0xFFECEEF2),
    onSurfaceVariant = Color(0xFF565C6B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFC),
    surfaceContainer = Color(0xFFF0F1F5),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE6E8EE),
    outline = Color(0xFF8A90A0),
    outlineVariant = Color(0xFFE2E4EA),
    error = CoralAlert,
    onError = Color.White,
    errorContainer = CoralContainerLight,
    onErrorContainer = Color(0xFF7A1A14)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFA5B4FF),
    onPrimary = Color(0xFF131C4D),
    primaryContainer = Color(0xFF252C55),
    onPrimaryContainer = Color(0xFFDEE3FF),
    secondary = Color(0xFFA5B4FF),
    onSecondary = Color(0xFF131C4D),
    secondaryContainer = Color(0xFF252C55),
    onSecondaryContainer = Color(0xFFDEE3FF),
    tertiary = Color(0xFFF2B94B),
    onTertiary = Color(0xFF3F2700),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = Color(0xFFFCEBC8),
    background = Color(0xFF0F1013),
    onBackground = Color(0xFFECEDF2),
    surface = Color(0xFF191B20),
    onSurface = Color(0xFFECEDF2),
    surfaceVariant = Color(0xFF262930),
    onSurfaceVariant = Color(0xFFA2A7B5),
    surfaceContainerLowest = Color(0xFF0F1013),
    surfaceContainerLow = Color(0xFF16181C),
    surfaceContainer = Color(0xFF1D2026),
    surfaceContainerHigh = Color(0xFF23262E),
    surfaceContainerHighest = Color(0xFF2C303A),
    outline = Color(0xFF6B7180),
    outlineVariant = Color(0xFF2E313A),
    error = Color(0xFFFF9C92),
    onError = Color(0xFF5F1612),
    errorContainer = CoralContainerDark,
    onErrorContainer = Color(0xFFFFE4E1)
)

private val ZamanNotShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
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
            shapes = ZamanNotShapes,
            content = content
        )
    }
}
