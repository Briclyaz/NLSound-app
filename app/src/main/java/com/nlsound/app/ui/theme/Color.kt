package com.nlsound.app.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class ExtendedColors(
    val statusSuccess: Color,
    val statusSuccessContainer: Color,
    val statusWarning: Color,
    val statusWarningContainer: Color,
    val statusError: Color,
    val statusErrorContainer: Color,
    val statusInfo: Color,
    val statusInfoContainer: Color,
    val cardBorder: Color,
    val dividerSubtle: Color,
    val secondaryText: Color,
    val chartRightChannel: Color,
    val onChartRightChannel: Color,
)

@Immutable
data class StatusPalette(
    val ok: Color,
    val okContainer: Color,
    val warn: Color,
    val warnContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val info: Color,
    val infoContainer: Color,
)

@Immutable
data class ThemePreviewColors(
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val primary: Color,
    val primaryContainer: Color,
    val secondary: Color,
    val tertiary: Color,
    val onSurface: Color,
)

val LocalExtendedColors = staticCompositionLocalOf {
    ExtendedColors(
        statusSuccess = Color(0xFF4ADE80),
        statusSuccessContainer = Color(0xFF4ADE80).copy(alpha = 0.14f),
        statusWarning = Color(0xFFFBBF24),
        statusWarningContainer = Color(0xFFFBBF24).copy(alpha = 0.14f),
        statusError = Color(0xFFF87171),
        statusErrorContainer = Color(0xFF3B181C),
        statusInfo = Color(0xFF79B8FF),
        statusInfoContainer = Color(0xFF79B8FF).copy(alpha = 0.14f),
        cardBorder = Color.White.copy(alpha = 0.07f),
        dividerSubtle = Color.White.copy(alpha = 0.07f),
        secondaryText = Color(0xFFA6A6B4).copy(alpha = 0.72f),
        chartRightChannel = Color(0xFFFFB47A),
        onChartRightChannel = Color(0xFF201304),
    )
}

val LocalStatusPalette = staticCompositionLocalOf {
    StatusPalette(
        ok = Color(0xFF4ADE80),
        okContainer = Color(0xFF4ADE80).copy(alpha = 0.14f),
        warn = Color(0xFFFBBF24),
        warnContainer = Color(0xFFFBBF24).copy(alpha = 0.14f),
        error = Color(0xFFF87171),
        errorContainer = Color(0xFF3B181C),
        info = Color(0xFF79B8FF),
        infoContainer = Color(0xFF79B8FF).copy(alpha = 0.14f),
    )
}

val MaterialTheme.extendedColors: ExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendedColors.current

// --- 1. Signature Midnight Coral (Material Design 3 Expressive Dark/OLED Reference) ---
internal val MidnightCoralDarkScheme = darkColorScheme(
    primary = Color(0xFFFFB2B8),
    onPrimary = Color(0xFF3B0B14),
    primaryContainer = Color(0xFF4A232B),
    onPrimaryContainer = Color(0xFFFFD9DD),
    secondary = Color(0xFFC4B8F0),
    onSecondary = Color(0xFF261D46),
    secondaryContainer = Color(0xFF342E4C),
    onSecondaryContainer = Color(0xFFECE6FF),
    tertiary = Color(0xFF7ADCF0),
    onTertiary = Color(0xFF072D37),
    tertiaryContainer = Color(0xFF183A47),
    onTertiaryContainer = Color(0xFFC4F3FF),
    background = Color(0xFF0B0B0F),
    onBackground = Color(0xFFF2F2F7),
    surface = Color(0xFF0B0B0F),
    onSurface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFF202029),
    onSurfaceVariant = Color(0xFFB3B3C2),
    surfaceContainerLowest = Color(0xFF07070A),
    surfaceContainerLow = Color(0xFF141419),
    surfaceContainer = Color(0xFF1C1C23),
    surfaceContainerHigh = Color(0xFF262630),
    surfaceContainerHighest = Color(0xFF31313E),
    outline = Color(0xFF6B6B7E),
    outlineVariant = Color(0xFF272732),
    error = Color(0xFFF87171),
    onError = Color(0xFF3B0B14),
    errorContainer = Color(0xFF3B181C),
    onErrorContainer = Color(0xFFFFDAD8),
)

internal val MidnightCoralLightScheme = lightColorScheme(
    primary = Color(0xFFB83B4E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9DD),
    onPrimaryContainer = Color(0xFF3F0815),
    secondary = Color(0xFF5D528F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9E2FF),
    onSecondaryContainer = Color(0xFF1D1545),
    tertiary = Color(0xFF00677D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBDEEFF),
    onTertiaryContainer = Color(0xFF001F27),
    background = Color(0xFFF7F6FA),
    onBackground = Color(0xFF16161D),
    surface = Color(0xFFF7F6FA),
    onSurface = Color(0xFF16161D),
    surfaceVariant = Color(0xFFE9E7F0),
    onSurfaceVariant = Color(0xFF515163),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0EFF6),
    surfaceContainer = Color(0xFFE9E7F1),
    surfaceContainerHigh = Color(0xFFE1DFEC),
    surfaceContainerHighest = Color(0xFFD8D6E6),
    outline = Color(0xFF7B7B8F),
    outlineVariant = Color(0xFFD2D0DE),
    error = Color(0xFFBA1A2B),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD8),
    onErrorContainer = Color(0xFF410008),
)

// --- 2. Warm Tube (Hi-Fi Analog Amber + Espresso Charcoal) ---
internal val WarmTubeDarkScheme = darkColorScheme(
    primary = Color(0xFFFFB76B),
    onPrimary = Color(0xFF381E00),
    primaryContainer = Color(0xFF4F3114),
    onPrimaryContainer = Color(0xFFFFE1C2),
    secondary = Color(0xFFE6AD90),
    onSecondary = Color(0xFF3A1E10),
    secondaryContainer = Color(0xFF4C3022),
    onSecondaryContainer = Color(0xFFFFE2D4),
    tertiary = Color(0xFFC8D68D),
    onTertiary = Color(0xFF283206),
    tertiaryContainer = Color(0xFF3B4716),
    onTertiaryContainer = Color(0xFFE6F3AF),
    background = Color(0xFF100E0C),
    onBackground = Color(0xFFF5ECE3),
    surface = Color(0xFF100E0C),
    onSurface = Color(0xFFF5ECE3),
    surfaceVariant = Color(0xFF26201B),
    onSurfaceVariant = Color(0xFFC1B2A4),
    surfaceContainerLowest = Color(0xFF0A0908),
    surfaceContainerLow = Color(0xFF181512),
    surfaceContainer = Color(0xFF211C18),
    surfaceContainerHigh = Color(0xFF2C251F),
    surfaceContainerHighest = Color(0xFF372F28),
    outline = Color(0xFF8B7B6D),
    outlineVariant = Color(0xFF332B24),
    error = Color(0xFFF87171),
    onError = Color(0xFF3B0B14),
    errorContainer = Color(0xFF3B181C),
    onErrorContainer = Color(0xFFFFDAD6),
)

internal val WarmTubeLightScheme = lightColorScheme(
    primary = Color(0xFF9C5400),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE0BE),
    onPrimaryContainer = Color(0xFF341A00),
    secondary = Color(0xFF7B5038),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDFCE),
    onSecondaryContainer = Color(0xFF2E1508),
    tertiary = Color(0xFF566524),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCEB9F),
    onTertiaryContainer = Color(0xFF182000),
    background = Color(0xFFFAF6F0),
    onBackground = Color(0xFF201A15),
    surface = Color(0xFFFAF6F0),
    onSurface = Color(0xFF201A15),
    surfaceVariant = Color(0xFFECE3D8),
    onSurfaceVariant = Color(0xFF5D5045),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4EFE7),
    surfaceContainer = Color(0xFFEDE6DC),
    surfaceContainerHigh = Color(0xFFE6DDD1),
    surfaceContainerHighest = Color(0xFFDFD5C7),
    outline = Color(0xFF8A7C6F),
    outlineVariant = Color(0xFFD7C9BA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

// --- 4. Studio Monochrome (Pro Mastering Console Graphite/Silver) ---
internal val StudioMonochromeDarkScheme = darkColorScheme(
    primary = Color(0xFFE4E7ED),
    onPrimary = Color(0xFF15171B),
    primaryContainer = Color(0xFF2E323B),
    onPrimaryContainer = Color(0xFFF2F4F8),
    secondary = Color(0xFFB3BAC6),
    onSecondary = Color(0xFF1C2026),
    secondaryContainer = Color(0xFF282C34),
    onSecondaryContainer = Color(0xFFE3E7EE),
    tertiary = Color(0xFF7CE0C3),
    onTertiary = Color(0xFF003326),
    tertiaryContainer = Color(0xFF164236),
    onTertiaryContainer = Color(0xFFC1F8E7),
    background = Color(0xFF0C0D10),
    onBackground = Color(0xFFF0F1F4),
    surface = Color(0xFF0C0D10),
    onSurface = Color(0xFFF0F1F4),
    surfaceVariant = Color(0xFF1F2127),
    onSurfaceVariant = Color(0xFFA2A7B2),
    surfaceContainerLowest = Color(0xFF08090B),
    surfaceContainerLow = Color(0xFF14161A),
    surfaceContainer = Color(0xFF1C1E24),
    surfaceContainerHigh = Color(0xFF252830),
    surfaceContainerHighest = Color(0xFF2F333C),
    outline = Color(0xFF6B707C),
    outlineVariant = Color(0xFF2A2D35),
    error = Color(0xFFF87171),
    onError = Color(0xFF3B0B14),
    errorContainer = Color(0xFF3B181C),
    onErrorContainer = Color(0xFFFFDADA),
)

internal val StudioMonochromeLightScheme = lightColorScheme(
    primary = Color(0xFF1E2229),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDEE2EA),
    onPrimaryContainer = Color(0xFF111418),
    secondary = Color(0xFF4C5360),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E8EE),
    onSecondaryContainer = Color(0xFF1B1F27),
    tertiary = Color(0xFF006C54),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFB9F2E0),
    onTertiaryContainer = Color(0xFF002118),
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF17191D),
    surface = Color(0xFFF5F6F8),
    onSurface = Color(0xFF17191D),
    surfaceVariant = Color(0xFFE5E7EC),
    onSurfaceVariant = Color(0xFF535863),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEEFF3),
    surfaceContainer = Color(0xFFE7E9EE),
    surfaceContainerHigh = Color(0xFFDFE2E8),
    surfaceContainerHighest = Color(0xFFD7DBE2),
    outline = Color(0xFF7B808C),
    outlineVariant = Color(0xFFCDD1DA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

// --- 5. Emerald Matcha (Botanical MD3 Expressive Sage/Emerald) ---
internal val EmeraldMatchaDarkScheme = darkColorScheme(
    primary = Color(0xFF6BE0A8),
    onPrimary = Color(0xFF003821),
    primaryContainer = Color(0xFF164A33),
    onPrimaryContainer = Color(0xFFC4F9DC),
    secondary = Color(0xFFA7D3BD),
    onSecondary = Color(0xFF153627),
    secondaryContainer = Color(0xFF244335),
    onSecondaryContainer = Color(0xFFD5F2E2),
    tertiary = Color(0xFFE5CE7A),
    onTertiary = Color(0xFF392E00),
    tertiaryContainer = Color(0xFF4E4212),
    onTertiaryContainer = Color(0xFFFFEBA8),
    background = Color(0xFF0B110E),
    onBackground = Color(0xFFEBF4EE),
    surface = Color(0xFF0B110E),
    onSurface = Color(0xFFEBF4EE),
    surfaceVariant = Color(0xFF1C2722),
    onSurfaceVariant = Color(0xFFA2B8AC),
    surfaceContainerLowest = Color(0xFF070C09),
    surfaceContainerLow = Color(0xFF121B17),
    surfaceContainer = Color(0xFF19241F),
    surfaceContainerHigh = Color(0xFF222F29),
    surfaceContainerHighest = Color(0xFF2C3B34),
    outline = Color(0xFF6B8175),
    outlineVariant = Color(0xFF26342D),
    error = Color(0xFFF87171),
    onError = Color(0xFF3B0B14),
    errorContainer = Color(0xFF3B181C),
    onErrorContainer = Color(0xFFFFD9DE),
)

internal val EmeraldMatchaLightScheme = lightColorScheme(
    primary = Color(0xFF0E6E46),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBDF5D6),
    onPrimaryContainer = Color(0xFF002112),
    secondary = Color(0xFF3D6652),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD4EFE0),
    onSecondaryContainer = Color(0xFF0D291C),
    tertiary = Color(0xFF745D0A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE79C),
    onTertiaryContainer = Color(0xFF241B00),
    background = Color(0xFFF3F8F5),
    onBackground = Color(0xFF151E19),
    surface = Color(0xFFF3F8F5),
    onSurface = Color(0xFF151E19),
    surfaceVariant = Color(0xFFDFEBE4),
    onSurfaceVariant = Color(0xFF485A50),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFECF3EE),
    surfaceContainer = Color(0xFFE5EEE8),
    surfaceContainerHigh = Color(0xFFDDE8E1),
    surfaceContainerHighest = Color(0xFFD5E1D9),
    outline = Color(0xFF728479),
    outlineVariant = Color(0xFFC4D4CA),
    error = Color(0xFFBA1A2D),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFD9DC),
    onErrorContainer = Color(0xFF410009),
)

// --- 6. Velvet Rose (Playful MD3 Expressive Berry & Plum) ---
internal val VelvetRoseDarkScheme = darkColorScheme(
    primary = Color(0xFFFF92C2),
    onPrimary = Color(0xFF480929),
    primaryContainer = Color(0xFF541D3B),
    onPrimaryContainer = Color(0xFFFFD8E8),
    secondary = Color(0xFFD7B5F8),
    onSecondary = Color(0xFF32184C),
    secondaryContainer = Color(0xFF42295C),
    onSecondaryContainer = Color(0xFFF0E0FF),
    tertiary = Color(0xFFFFC19A),
    onTertiary = Color(0xFF42200A),
    tertiaryContainer = Color(0xFF593118),
    onTertiaryContainer = Color(0xFFFFE1CE),
    background = Color(0xFF100C12),
    onBackground = Color(0xFFF6ECF4),
    surface = Color(0xFF100C12),
    onSurface = Color(0xFFF6ECF4),
    surfaceVariant = Color(0xFF251C29),
    onSurfaceVariant = Color(0xFFC3AFC2),
    surfaceContainerLowest = Color(0xFF0A070C),
    surfaceContainerLow = Color(0xFF19131C),
    surfaceContainer = Color(0xFF221A26),
    surfaceContainerHigh = Color(0xFF2D2232),
    surfaceContainerHighest = Color(0xFF382B3E),
    outline = Color(0xFF8B768B),
    outlineVariant = Color(0xFF342838),
    error = Color(0xFFF87171),
    onError = Color(0xFF3B0B14),
    errorContainer = Color(0xFF3B181C),
    onErrorContainer = Color(0xFFFFD9DD),
)

internal val VelvetRoseLightScheme = lightColorScheme(
    primary = Color(0xFFB3256B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD8E7),
    onPrimaryContainer = Color(0xFF3D0020),
    secondary = Color(0xFF6B4894),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEFDFFF),
    onSecondaryContainer = Color(0xFF250B43),
    tertiary = Color(0xFF9C4F21),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEC8),
    onTertiaryContainer = Color(0xFF351400),
    background = Color(0xFFFBF4F8),
    onBackground = Color(0xFF211720),
    surface = Color(0xFFFBF4F8),
    onSurface = Color(0xFF211720),
    surfaceVariant = Color(0xFFEEE0EA),
    onSurfaceVariant = Color(0xFF5E4C5C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5ECF2),
    surfaceContainer = Color(0xFFEEE3EB),
    surfaceContainerHigh = Color(0xFFE7DAE4),
    surfaceContainerHighest = Color(0xFFDFD0DC),
    outline = Color(0xFF8B7788),
    outlineVariant = Color(0xFFD9C7D6),
    error = Color(0xFFBA1A2D),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFD9DC),
    onErrorContainer = Color(0xFF410009),
)

private data class OledSurfaceTints(
    val low: Color,
    val med: Color,
    val high: Color,
    val highest: Color,
)

private fun oledSurfaceTints(preset: AppThemePreset): OledSurfaceTints = when (preset) {
    AppThemePreset.WARM_TUBE -> OledSurfaceTints(
        low = Color(0xFF100D0A),
        med = Color(0xFF191410),
        high = Color(0xFF231D17),
        highest = Color(0xFF2D261F),
    )
    AppThemePreset.STUDIO_MONOCHROME -> OledSurfaceTints(
        low = Color(0xFF0D0E11),
        med = Color(0xFF15171C),
        high = Color(0xFF1F2229),
        highest = Color(0xFF282C35),
    )
    AppThemePreset.EMERALD_MATCHA -> OledSurfaceTints(
        low = Color(0xFF0A100D),
        med = Color(0xFF111A16),
        high = Color(0xFF192620),
        highest = Color(0xFF22332B),
    )
    AppThemePreset.VELVET_ROSE -> OledSurfaceTints(
        low = Color(0xFF100B12),
        med = Color(0xFF18111B),
        high = Color(0xFF231928),
        highest = Color(0xFF2E2235),
    )
    else -> OledSurfaceTints(
        low = Color(0xFF0D0D12),
        med = Color(0xFF16161C),
        high = Color(0xFF202029),
        highest = Color(0xFF2A2A35),
    )
}

fun resolveColorScheme(
    preset: AppThemePreset,
    isDark: Boolean,
    isOled: Boolean,
    context: Context,
): ColorScheme {
    val base = when (preset) {
        AppThemePreset.DYNAMIC_MONET -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            if (isDark) MidnightCoralDarkScheme else MidnightCoralLightScheme
        }
        AppThemePreset.MIDNIGHT_CORAL -> if (isDark) MidnightCoralDarkScheme else MidnightCoralLightScheme
        AppThemePreset.WARM_TUBE -> if (isDark) WarmTubeDarkScheme else WarmTubeLightScheme
        AppThemePreset.STUDIO_MONOCHROME -> if (isDark) StudioMonochromeDarkScheme else StudioMonochromeLightScheme
        AppThemePreset.EMERALD_MATCHA -> if (isDark) EmeraldMatchaDarkScheme else EmeraldMatchaLightScheme
        AppThemePreset.VELVET_ROSE -> if (isDark) VelvetRoseDarkScheme else VelvetRoseLightScheme
    }

    if (!isOled) return base

    val tints = oledSurfaceTints(preset)
    return base.copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = tints.low,
        surfaceContainer = tints.med,
        surfaceContainerHigh = tints.high,
        surfaceContainerHighest = tints.highest,
    )
}

fun extendedColorsFor(
    colorScheme: ColorScheme,
    isDark: Boolean,
    isOled: Boolean,
): ExtendedColors {
    return if (isDark) {
        val borderAlpha = if (isOled) 0.09f else 0.07f
        ExtendedColors(
            statusSuccess = Color(0xFF4ADE80),
            statusSuccessContainer = Color(0xFF4ADE80).copy(alpha = 0.14f),
            statusWarning = Color(0xFFFBBF24),
            statusWarningContainer = Color(0xFFFBBF24).copy(alpha = 0.14f),
            statusError = Color(0xFFF87171),
            statusErrorContainer = Color(0xFF3B181C),
            statusInfo = Color(0xFF79B8FF),
            statusInfoContainer = Color(0xFF79B8FF).copy(alpha = 0.14f),
            cardBorder = Color.White.copy(alpha = borderAlpha),
            dividerSubtle = Color.White.copy(alpha = borderAlpha),
            secondaryText = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            chartRightChannel = Color(0xFFFFB47A),
            onChartRightChannel = Color(0xFF201304),
        )
    } else {
        ExtendedColors(
            statusSuccess = Color(0xFF16803C),
            statusSuccessContainer = Color(0xFF16803C).copy(alpha = 0.12f),
            statusWarning = Color(0xFFB45309),
            statusWarningContainer = Color(0xFFB45309).copy(alpha = 0.12f),
            statusError = Color(0xFFDC2626),
            statusErrorContainer = Color(0xFFFEE2E2),
            statusInfo = Color(0xFF1360A8),
            statusInfoContainer = Color(0xFF1360A8).copy(alpha = 0.12f),
            cardBorder = colorScheme.outlineVariant.copy(alpha = 0.75f),
            dividerSubtle = colorScheme.outlineVariant.copy(alpha = 0.55f),
            secondaryText = colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            chartRightChannel = Color(0xFFD96B27),
            onChartRightChannel = Color.White,
        )
    }
}

fun previewColorsFor(
    preset: AppThemePreset,
    isDark: Boolean,
    isOled: Boolean,
    context: Context,
): ThemePreviewColors {
    val scheme = resolveColorScheme(preset, isDark, isOled, context)
    return ThemePreviewColors(
        background = scheme.background,
        surface = scheme.surfaceContainerLow,
        surfaceHigh = scheme.surfaceContainerHigh,
        primary = scheme.primary,
        primaryContainer = scheme.primaryContainer,
        secondary = scheme.secondary,
        tertiary = scheme.tertiary,
        onSurface = scheme.onSurface,
    )
}
