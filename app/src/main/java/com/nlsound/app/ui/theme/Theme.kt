package com.nlsound.app.ui.theme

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

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    OLED,
}

@Immutable
data class StatusPalette(
    val okText: Color,
    val okContainer: Color,
    val warnText: Color,
    val warnContainer: Color,
    val errorText: Color,
    val errorContainer: Color,
    val diffAddBg: Color,
    val diffDelBg: Color,
    val diffAddText: Color,
    val diffDelText: Color,
    val brandOrange: Color,
)

private val LightStatusPalette = StatusPalette(
    okText = Color(0xFF19683E),
    okContainer = Color(0xFFDFF3E7),
    warnText = Color(0xFF944C0A),
    warnContainer = Color(0xFFFCECD9),
    errorText = Color(0xFFA62A24),
    errorContainer = Color(0xFFFCE4E2),
    diffAddBg = Color(0xFFE4F4E9),
    diffDelBg = Color(0xFFFCE6E4),
    diffAddText = Color(0xFF135C32),
    diffDelText = Color(0xFF9B221E),
    brandOrange = Color(0xFFD84A1B),
)

private val DarkStatusPalette = StatusPalette(
    okText = Color(0xFF70D89C),
    okContainer = Color(0xFF163022),
    warnText = Color(0xFFF2B660),
    warnContainer = Color(0xFF342412),
    errorText = Color(0xFFF28880),
    errorContainer = Color(0xFF3A1B19),
    diffAddBg = Color(0xFF132A1D),
    diffDelBg = Color(0xFF321818),
    diffAddText = Color(0xFF7CE0A6),
    diffDelText = Color(0xFFF3938D),
    brandOrange = Color(0xFFFF6B35),
)

val LocalStatusPalette = staticCompositionLocalOf { DarkStatusPalette }

// Warm Stone Light + Signal Orange (Braun / hardware instrument spirit)
private val ExpressiveLightScheme = lightColorScheme(
    primary = Color(0xFFD84A1B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFCE2D7),
    onPrimaryContainer = Color(0xFF4A1504),
    secondary = Color(0xFF565B63),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7E6E0),
    onSecondaryContainer = Color(0xFF1C1E22),
    tertiary = Color(0xFF2B6A4A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD7F0E2),
    onTertiaryContainer = Color(0xFF0A2B1B),
    background = Color(0xFFF3F2EE),
    onBackground = Color(0xFF141619),
    surface = Color(0xFFF3F2EE),
    onSurface = Color(0xFF141619),
    surfaceVariant = Color(0xFFE7E5DF),
    onSurfaceVariant = Color(0xFF555961),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF9F6),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEBE9E3),
    surfaceContainerHighest = Color(0xFFE1DFD8),
    outline = Color(0xFFBDBBB4),
    outlineVariant = Color(0xFFDAD7D0),
    error = Color(0xFFB3322B),
    onError = Color(0xFFFFFFFF),
)

// Deep Matte Graphite Dark + Signal Orange
private val ExpressiveDarkScheme = darkColorScheme(
    primary = Color(0xFFFF7242),
    onPrimary = Color(0xFF230A02),
    primaryContainer = Color(0xFF3D2117),
    onPrimaryContainer = Color(0xFFFFC9B5),
    secondary = Color(0xFFAEB4BE),
    onSecondary = Color(0xFF191B1F),
    secondaryContainer = Color(0xFF262A31),
    onSecondaryContainer = Color(0xFFE1E4EA),
    tertiary = Color(0xFF6DD49B),
    onTertiary = Color(0xFF092416),
    tertiaryContainer = Color(0xFF183425),
    onTertiaryContainer = Color(0xFFC5F2D9),
    background = Color(0xFF101114),
    onBackground = Color(0xFFEEECE8),
    surface = Color(0xFF101114),
    onSurface = Color(0xFFEEECE8),
    surfaceVariant = Color(0xFF22252C),
    onSurfaceVariant = Color(0xFF9BA1AC),
    surfaceContainerLowest = Color(0xFF0B0C0E),
    surfaceContainerLow = Color(0xFF16181C),
    surfaceContainer = Color(0xFF1B1E24),
    surfaceContainerHigh = Color(0xFF242830),
    surfaceContainerHighest = Color(0xFF2E333D),
    outline = Color(0xFF474D58),
    outlineVariant = Color(0xFF2B3039),
    error = Color(0xFFEF8279),
    onError = Color(0xFF300B08),
)

private val ExpressiveOledScheme = ExpressiveDarkScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0C0F),
    surfaceContainer = Color(0xFF121418),
    surfaceContainerHigh = Color(0xFF1A1D23),
    surfaceContainerHighest = Color(0xFF23272F),
    outlineVariant = Color(0xFF23272F),
)

val MonoTextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    lineHeight = 17.sp,
    fontFeatureSettings = "tnum",
)

val MonoValueStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    fontFeatureSettings = "tnum",
)

val BentoNumberStyle = TextStyle(
    fontWeight = FontWeight.Bold,
    fontSize = 26.sp,
    lineHeight = 30.sp,
    letterSpacing = (-0.5).sp,
    fontFeatureSettings = "tnum",
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun NLSoundTheme(
    themeMode: ThemeMode,
    useDynamicColor: Boolean,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.OLED -> true
    }

    val context = LocalContext.current
    val colorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamic = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (themeMode == ThemeMode.OLED) {
                dynamic.copy(
                    background = Color.Black,
                    surface = Color.Black,
                    surfaceContainerLow = Color(0xFF0B0C0F),
                    surfaceContainer = Color(0xFF121418),
                    surfaceContainerHigh = Color(0xFF1A1D23),
                )
            } else {
                dynamic
            }
        }
        themeMode == ThemeMode.OLED -> ExpressiveOledScheme
        isDark -> ExpressiveDarkScheme
        else -> ExpressiveLightScheme
    }

    val statusPalette = if (isDark) DarkStatusPalette else LightStatusPalette

    CompositionLocalProvider(LocalStatusPalette provides statusPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content,
        )
    }
}
