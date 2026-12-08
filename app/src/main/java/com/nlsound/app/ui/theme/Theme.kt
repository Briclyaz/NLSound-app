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
    okText = Color(0xFF146338),
    okContainer = Color(0xFFE3F5EB),
    warnText = Color(0xFF944A07),
    warnContainer = Color(0xFFFEF0DF),
    errorText = Color(0xFFB42318),
    errorContainer = Color(0xFFFEECEB),
    diffAddBg = Color(0xFFE6F6EC),
    diffDelBg = Color(0xFFFCE8E6),
    diffAddText = Color(0xFF115E31),
    diffDelText = Color(0xFFA61D17),
    brandOrange = Color(0xFFD84A1B),
)

private val DarkStatusPalette = StatusPalette(
    okText = Color(0xFF5CE098),
    okContainer = Color(0xFF132D20),
    warnText = Color(0xFFF5B856),
    warnContainer = Color(0xFF33230F),
    errorText = Color(0xFFF9827A),
    errorContainer = Color(0xFF3A1816),
    diffAddBg = Color(0xFF10281B),
    diffDelBg = Color(0xFF311616),
    diffAddText = Color(0xFF7BE8AB),
    diffDelText = Color(0xFFFF9B94),
    brandOrange = Color(0xFFFF7242),
)

val LocalStatusPalette = staticCompositionLocalOf { DarkStatusPalette }

// Clean Engineering Minimalism — Light (High-contrast neutral stone + Signal Orange)
private val MinimalLightScheme = lightColorScheme(
    primary = Color(0xFFD84A1B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFDE6DC),
    onPrimaryContainer = Color(0xFF471403),
    secondary = Color(0xFF4B525E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8E9EC),
    onSecondaryContainer = Color(0xFF16191E),
    tertiary = Color(0xFF1E6E46),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDDF3E6),
    onTertiaryContainer = Color(0xFF0A2B1A),
    background = Color(0xFFF4F4F2),
    onBackground = Color(0xFF111317),
    surface = Color(0xFFF4F4F2),
    onSurface = Color(0xFF111317),
    surfaceVariant = Color(0xFFEAEAE6),
    onSurfaceVariant = Color(0xFF525864),
    surfaceContainerLowest = Color(0xFFFAFAFA),
    surfaceContainerLow = Color(0xFFFCFCFB),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFECECE8),
    surfaceContainerHighest = Color(0xFFE3E3DE),
    outline = Color(0xFFC2C4C8),
    outlineVariant = Color(0xFFDFDFDB),
    error = Color(0xFFC22B22),
    onError = Color(0xFFFFFFFF),
)

// Clean Engineering Minimalism — Dark (Deep carbon matte + crisp graphite lists + Signal Orange)
private val MinimalDarkScheme = darkColorScheme(
    primary = Color(0xFFFF7242),
    onPrimary = Color(0xFF210901),
    primaryContainer = Color(0xFF381E14),
    onPrimaryContainer = Color(0xFFFFCEBC),
    secondary = Color(0xFFB3B9C4),
    onSecondary = Color(0xFF16181D),
    secondaryContainer = Color(0xFF23272F),
    onSecondaryContainer = Color(0xFFE5E8EE),
    tertiary = Color(0xFF5CE098),
    onTertiary = Color(0xFF082415),
    tertiaryContainer = Color(0xFF142E20),
    onTertiaryContainer = Color(0xFFC6F4DB),
    background = Color(0xFF0E1013),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF0E1013),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF1F232A),
    onSurfaceVariant = Color(0xFF9AA1AE),
    surfaceContainerLowest = Color(0xFF0A0B0E),
    surfaceContainerLow = Color(0xFF13161B),
    surfaceContainer = Color(0xFF171A20),
    surfaceContainerHigh = Color(0xFF20242C),
    surfaceContainerHighest = Color(0xFF2A2F39),
    outline = Color(0xFF474E5B),
    outlineVariant = Color(0xFF282D37),
    error = Color(0xFFF9827A),
    onError = Color(0xFF300B08),
)

private val MinimalOledScheme = MinimalDarkScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0C0F),
    surfaceContainer = Color(0xFF111318),
    surfaceContainerHigh = Color(0xFF1A1E25),
    surfaceContainerHighest = Color(0xFF232831),
    outlineVariant = Color(0xFF222730),
)

val MonoTextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.5.sp,
    lineHeight = 18.sp,
    fontFeatureSettings = "tnum",
)

val MonoDiffStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 19.sp,
    fontFeatureSettings = "tnum",
)

val MonoValueStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium,
    fontSize = 13.5.sp,
    lineHeight = 19.sp,
    fontFeatureSettings = "tnum",
)

val SectionLabelStyle = TextStyle(
    fontWeight = FontWeight.SemiBold,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.6.sp,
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
        letterSpacing = (-0.6).sp,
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
        fontSize = 16.5.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.5.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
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
                    surfaceContainerLow = Color(0xFF0A0C0F),
                    surfaceContainer = Color(0xFF111318),
                    surfaceContainerHigh = Color(0xFF1A1E25),
                    outlineVariant = Color(0xFF222730),
                )
            } else {
                dynamic
            }
        }
        themeMode == ThemeMode.OLED -> MinimalOledScheme
        isDark -> MinimalDarkScheme
        else -> MinimalLightScheme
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
