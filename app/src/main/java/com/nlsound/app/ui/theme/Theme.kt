package com.nlsound.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.nlsound.app.R
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

enum class AppUiStyle {
    MATERIAL_EXPRESSIVE,
    MIUIX,
}

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    OLED,
}

enum class AppThemePreset {
    MIDNIGHT_CORAL,
    DYNAMIC_MONET,
    WARM_TUBE,
    STUDIO_MONOCHROME,
    EMERALD_MATCHA,
    VELVET_ROSE,
}

@Immutable
data class AppSurfaceStyle(
    val cardCornerRadius: Dp = 26.dp,
    val groupOuterRadius: Dp = 24.dp,
    val groupInnerRadius: Dp = 6.dp,
    val groupItemSpacing: Dp = 2.dp,
    val pillCornerRadius: Dp = 32.dp,
    val subtleOutlineAlpha: Float = 0f,
    val heroGradientTopAlpha: Float = 0.85f,
    val isMiuiXStyle: Boolean = false,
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

val LocalStatusPalette = staticCompositionLocalOf {
    StatusPalette(
        ok = Color(0xFF2E7D32),
        okContainer = Color(0xFFD7F2D9),
        warn = Color(0xFFD97706),
        warnContainer = Color(0xFFFFECC7),
        error = Color(0xFFC62828),
        errorContainer = Color(0xFFFFDAD6),
        info = Color(0xFF0277BD),
        infoContainer = Color(0xFFD2EEFF),
    )
}

val LocalSurfaceStyle = staticCompositionLocalOf { AppSurfaceStyle() }
val LocalThemePreset = staticCompositionLocalOf { AppThemePreset.MIDNIGHT_CORAL }
val LocalUiStyle = staticCompositionLocalOf { AppUiStyle.MATERIAL_EXPRESSIVE }
val LocalMiuixBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }
val LocalMonoFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.Monospace }

/**
 * Bundled variable Cyrillic + Latin fonts (`Onest` for expressive UI, `JetBrains Mono` for telemetry/DSP).
 */
val OnestFontFamily: FontFamily = FontFamily(
    Font(R.font.onest_variable, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.onest_variable, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.onest_variable, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.onest_variable, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.onest_variable, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
)

val JetBrainsMonoFontFamily: FontFamily = FontFamily(
    Font(R.font.jetbrains_mono_variable, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.jetbrains_mono_variable, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.jetbrains_mono_variable, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.jetbrains_mono_variable, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

// --- 1. Signature Midnight Coral + Indigo/Violet ---
private val MidnightCoralDarkScheme = darkColorScheme(
    primary = Color(0xFFFF937A),
    onPrimary = Color(0xFF2D1215),
    primaryContainer = Color(0xFF47253B),
    onPrimaryContainer = Color(0xFFFFDDD4),
    secondary = Color(0xFFB5A7F5),
    onSecondary = Color(0xFF221A44),
    secondaryContainer = Color(0xFF3E3566),
    onSecondaryContainer = Color(0xFFEEEAFF),
    tertiary = Color(0xFF79DDF2),
    onTertiary = Color(0xFF072E38),
    tertiaryContainer = Color(0xFF193C4B),
    onTertiaryContainer = Color(0xFFC4F3FF),
    background = Color(0xFF111221),
    onBackground = Color(0xFFF1F1FA),
    surface = Color(0xFF111221),
    onSurface = Color(0xFFF1F1FA),
    surfaceVariant = Color(0xFF232540),
    onSurfaceVariant = Color(0xFFA8ACCF),
    surfaceContainerLowest = Color(0xFF0B0C18),
    surfaceContainerLow = Color(0xFF191B30),
    surfaceContainer = Color(0xFF21233B),
    surfaceContainerHigh = Color(0xFF2A2C49),
    surfaceContainerHighest = Color(0xFF34375A),
    outline = Color(0xFF6A6E99),
    outlineVariant = Color(0xFF34375C),
    error = Color(0xFFF48EA3),
    onError = Color(0xFF4A1021),
    errorContainer = Color(0xFF3C1F34),
    onErrorContainer = Color(0xFFFFD8E0),
)

private val MidnightCoralLightScheme = lightColorScheme(
    primary = Color(0xFFD6533B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCD3),
    onPrimaryContainer = Color(0xFF3E1007),
    secondary = Color(0xFF5A4E94),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7E2FF),
    onSecondaryContainer = Color(0xFF1F164A),
    tertiary = Color(0xFF00677D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBDEEFF),
    onTertiaryContainer = Color(0xFF001F27),
    background = Color(0xFFF6F5FC),
    onBackground = Color(0xFF191A2B),
    surface = Color(0xFFF6F5FC),
    onSurface = Color(0xFF191A2B),
    surfaceVariant = Color(0xFFE7E5F5),
    onSurfaceVariant = Color(0xFF4F5170),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFEDF9),
    surfaceContainer = Color(0xFFE8E5F4),
    surfaceContainerHigh = Color(0xFFE0DCEE),
    surfaceContainerHighest = Color(0xFFD8D3E8),
    outline = Color(0xFF7B7D9E),
    outlineVariant = Color(0xFFCDCBE0),
    error = Color(0xFFBA1A3A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFD9DF),
    onErrorContainer = Color(0xFF41000F),
)

// --- 2. MIUIX / HyperOS Signature Cobalt Blue + Crisp Neutral Surfaces ---
private val MiuiXDarkScheme = darkColorScheme(
    primary = Color(0xFF4CA3FF),
    onPrimary = Color(0xFF002145),
    primaryContainer = Color(0xFF13335A),
    onPrimaryContainer = Color(0xFFD7E9FF),
    secondary = Color(0xFF8CC4FF),
    onSecondary = Color(0xFF0E2942),
    secondaryContainer = Color(0xFF1E3247),
    onSecondaryContainer = Color(0xFFDCEEFF),
    tertiary = Color(0xFF52D8C4),
    onTertiary = Color(0xFF00322B),
    tertiaryContainer = Color(0xFF113F39),
    onTertiaryContainer = Color(0xFFC3F7EE),
    background = Color(0xFF0A0B0E),
    onBackground = Color(0xFFF2F4F8),
    surface = Color(0xFF0A0B0E),
    onSurface = Color(0xFFF2F4F8),
    surfaceVariant = Color(0xFF20232A),
    onSurfaceVariant = Color(0xFF9EA5B4),
    surfaceContainerLowest = Color(0xFF050608),
    surfaceContainerLow = Color(0xFF14161B),
    surfaceContainer = Color(0xFF1B1E24),
    surfaceContainerHigh = Color(0xFF232730),
    surfaceContainerHighest = Color(0xFF2C313C),
    outline = Color(0xFF636B7C),
    outlineVariant = Color(0xFF2B303B),
    error = Color(0xFFFF8282),
    onError = Color(0xFF4D0B0B),
    errorContainer = Color(0xFF45191B),
    onErrorContainer = Color(0xFFFFDADA),
)

private val MiuiXLightScheme = lightColorScheme(
    primary = Color(0xFF0D84FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF002452),
    secondary = Color(0xFF3E6899),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5EFFA),
    onSecondaryContainer = Color(0xFF122C4A),
    tertiary = Color(0xFF00897B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC6F4EC),
    onTertiaryContainer = Color(0xFF002923),
    background = Color(0xFFF3F4F7),
    onBackground = Color(0xFF14171D),
    surface = Color(0xFFF3F4F7),
    onSurface = Color(0xFF14171D),
    surfaceVariant = Color(0xFFE5E8EF),
    onSurfaceVariant = Color(0xFF545B6B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFECEEF3),
    surfaceContainerHigh = Color(0xFFE4E7EE),
    surfaceContainerHighest = Color(0xFFDBDFF0),
    outline = Color(0xFF81899B),
    outlineVariant = Color(0xFFD5DAE5),
    error = Color(0xFFE53935),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE0DF),
    onErrorContainer = Color(0xFF4A0707),
)

// --- 3. Warm Tube (Hi-Fi Analog Amber + Espresso Charcoal) ---
private val WarmTubeDarkScheme = darkColorScheme(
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
    background = Color(0xFF15120F),
    onBackground = Color(0xFFF5ECE3),
    surface = Color(0xFF15120F),
    onSurface = Color(0xFFF5ECE3),
    surfaceVariant = Color(0xFF2B241E),
    onSurfaceVariant = Color(0xFFC1B2A4),
    surfaceContainerLowest = Color(0xFF0E0C0A),
    surfaceContainerLow = Color(0xFF1E1A16),
    surfaceContainer = Color(0xFF26201B),
    surfaceContainerHigh = Color(0xFF302822),
    surfaceContainerHighest = Color(0xFF3B322B),
    outline = Color(0xFF8B7B6D),
    outlineVariant = Color(0xFF423830),
    error = Color(0xFFFF8F85),
    onError = Color(0xFF4D100C),
    errorContainer = Color(0xFF4A1F1B),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val WarmTubeLightScheme = lightColorScheme(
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
private val StudioMonochromeDarkScheme = darkColorScheme(
    primary = Color(0xFFE4E7ED),
    onPrimary = Color(0xFF15171B),
    primaryContainer = Color(0xFF333740),
    onPrimaryContainer = Color(0xFFF2F4F8),
    secondary = Color(0xFFB3BAC6),
    onSecondary = Color(0xFF1C2026),
    secondaryContainer = Color(0xFF2D3139),
    onSecondaryContainer = Color(0xFFE3E7EE),
    tertiary = Color(0xFF7CE0C3),
    onTertiary = Color(0xFF003326),
    tertiaryContainer = Color(0xFF164236),
    onTertiaryContainer = Color(0xFFC1F8E7),
    background = Color(0xFF101114),
    onBackground = Color(0xFFF0F1F4),
    surface = Color(0xFF101114),
    onSurface = Color(0xFFF0F1F4),
    surfaceVariant = Color(0xFF23252A),
    onSurfaceVariant = Color(0xFFA2A7B2),
    surfaceContainerLowest = Color(0xFF0A0B0D),
    surfaceContainerLow = Color(0xFF181A1E),
    surfaceContainer = Color(0xFF1F2127),
    surfaceContainerHigh = Color(0xFF282B32),
    surfaceContainerHighest = Color(0xFF32363F),
    outline = Color(0xFF6B707C),
    outlineVariant = Color(0xFF31343D),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF4A0E0E),
    errorContainer = Color(0xFF431C1E),
    onErrorContainer = Color(0xFFFFDADA),
)

private val StudioMonochromeLightScheme = lightColorScheme(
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
private val EmeraldMatchaDarkScheme = darkColorScheme(
    primary = Color(0xFF6BE0A8),
    onPrimary = Color(0xFF003821),
    primaryContainer = Color(0xFF164A33),
    onPrimaryContainer = Color(0xFFC4F9DC),
    secondary = Color(0xFFA7D3BD),
    onSecondary = Color(0xFF153627),
    secondaryContainer = Color(0xFF284A3A),
    onSecondaryContainer = Color(0xFFD5F2E2),
    tertiary = Color(0xFFE5CE7A),
    onTertiary = Color(0xFF392E00),
    tertiaryContainer = Color(0xFF4E4212),
    onTertiaryContainer = Color(0xFFFFEBA8),
    background = Color(0xFF0E1512),
    onBackground = Color(0xFFEBF4EE),
    surface = Color(0xFF0E1512),
    onSurface = Color(0xFFEBF4EE),
    surfaceVariant = Color(0xFF1F2B25),
    onSurfaceVariant = Color(0xFFA2B8AC),
    surfaceContainerLowest = Color(0xFF090E0C),
    surfaceContainerLow = Color(0xFF151F1B),
    surfaceContainer = Color(0xFF1C2722),
    surfaceContainerHigh = Color(0xFF24322B),
    surfaceContainerHighest = Color(0xFF2E3D35),
    outline = Color(0xFF6B8175),
    outlineVariant = Color(0xFF2D3C34),
    error = Color(0xFFF58E9A),
    onError = Color(0xFF4A101B),
    errorContainer = Color(0xFF421D27),
    onErrorContainer = Color(0xFFFFD9DE),
)

private val EmeraldMatchaLightScheme = lightColorScheme(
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
private val VelvetRoseDarkScheme = darkColorScheme(
    primary = Color(0xFFFF92C2),
    onPrimary = Color(0xFF480929),
    primaryContainer = Color(0xFF5D1D40),
    onPrimaryContainer = Color(0xFFFFD8E8),
    secondary = Color(0xFFD7B5F8),
    onSecondary = Color(0xFF32184C),
    secondaryContainer = Color(0xFF472C63),
    onSecondaryContainer = Color(0xFFF0E0FF),
    tertiary = Color(0xFFFFC19A),
    onTertiary = Color(0xFF42200A),
    tertiaryContainer = Color(0xFF593118),
    onTertiaryContainer = Color(0xFFFFE1CE),
    background = Color(0xFF161018),
    onBackground = Color(0xFFF6ECF4),
    surface = Color(0xFF161018),
    onSurface = Color(0xFFF6ECF4),
    surfaceVariant = Color(0xFF2B202E),
    onSurfaceVariant = Color(0xFFC3AFC2),
    surfaceContainerLowest = Color(0xFF0F0B11),
    surfaceContainerLow = Color(0xFF201823),
    surfaceContainer = Color(0xFF281F2B),
    surfaceContainerHigh = Color(0xFF332737),
    surfaceContainerHighest = Color(0xFF3E3043),
    outline = Color(0xFF8B768B),
    outlineVariant = Color(0xFF413345),
    error = Color(0xFFFF8F9B),
    onError = Color(0xFF4D0E19),
    errorContainer = Color(0xFF4A1C27),
    onErrorContainer = Color(0xFFFFD9DD),
)

private val VelvetRoseLightScheme = lightColorScheme(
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

private val ExpressiveTypography = Typography(
    displayLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 46.sp, lineHeight = 52.sp, letterSpacing = (-0.7).sp),
    displayMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.5).sp),
    displaySmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 29.sp, lineHeight = 35.sp, letterSpacing = (-0.35).sp),
    headlineLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 29.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.5.sp, lineHeight = 25.sp),
    titleLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.5.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, lineHeight = 21.sp),
    titleSmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 14.sp),
)

private val MiuixTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 50.sp, letterSpacing = (-0.5).sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.3).sp),
    displaySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 15.5.sp, lineHeight = 21.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 14.sp),
)

fun surfaceStyleFor(
    uiStyle: AppUiStyle,
    preset: AppThemePreset,
    isDark: Boolean,
    isOled: Boolean,
): AppSurfaceStyle {
    if (uiStyle == AppUiStyle.MIUIX) {
        return AppSurfaceStyle(
            cardCornerRadius = 16.dp,
            groupOuterRadius = 16.dp,
            groupInnerRadius = 0.dp,
            groupItemSpacing = 0.dp,
            pillCornerRadius = 24.dp,
            subtleOutlineAlpha = if (isOled) 0.18f else 0f,
            heroGradientTopAlpha = 0.22f,
            isMiuiXStyle = true,
        )
    }
    return when (preset) {
        AppThemePreset.STUDIO_MONOCHROME -> AppSurfaceStyle(
            cardCornerRadius = 20.dp,
            groupOuterRadius = 18.dp,
            groupInnerRadius = 5.dp,
            groupItemSpacing = 2.dp,
            pillCornerRadius = 26.dp,
            subtleOutlineAlpha = if (isOled) 0.30f else 0.14f,
            heroGradientTopAlpha = 0.65f,
        )
        else -> AppSurfaceStyle(
            cardCornerRadius = 26.dp,
            groupOuterRadius = 24.dp,
            groupInnerRadius = 6.dp,
            groupItemSpacing = 2.dp,
            pillCornerRadius = 32.dp,
            subtleOutlineAlpha = if (isOled) 0.24f else 0f,
            heroGradientTopAlpha = 0.86f,
        )
    }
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

    val lowTint = when (preset) {
        AppThemePreset.WARM_TUBE -> Color(0xFF120F0C)
        AppThemePreset.STUDIO_MONOCHROME -> Color(0xFF0E0F12)
        AppThemePreset.EMERALD_MATCHA -> Color(0xFF0B120E)
        AppThemePreset.VELVET_ROSE -> Color(0xFF120C14)
        else -> Color(0xFF0E0F1A)
    }
    val medTint = when (preset) {
        AppThemePreset.WARM_TUBE -> Color(0xFF1A1511)
        AppThemePreset.STUDIO_MONOCHROME -> Color(0xFF16181D)
        AppThemePreset.EMERALD_MATCHA -> Color(0xFF121C17)
        AppThemePreset.VELVET_ROSE -> Color(0xFF1A121D)
        else -> Color(0xFF151626)
    }
    val highTint = when (preset) {
        AppThemePreset.WARM_TUBE -> Color(0xFF231D17)
        AppThemePreset.STUDIO_MONOCHROME -> Color(0xFF1F2229)
        AppThemePreset.EMERALD_MATCHA -> Color(0xFF1A2721)
        AppThemePreset.VELVET_ROSE -> Color(0xFF241A29)
        else -> Color(0xFF1E2034)
    }
    return base.copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = lowTint,
        surfaceContainer = medTint,
        surfaceContainerHigh = highTint,
        surfaceContainerHighest = highTint.copy(alpha = 1f),
    )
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

fun TextStyle.tabularMono(): TextStyle = copy(
    fontFamily = JetBrainsMonoFontFamily,
    fontFeatureSettings = "tnum",
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NLSoundTheme(
    uiStyle: AppUiStyle = AppUiStyle.MATERIAL_EXPRESSIVE,
    miuixUseMonet: Boolean = false,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    themePreset: AppThemePreset = AppThemePreset.MIDNIGHT_CORAL,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.OLED -> true
    }
    val isOled = themeMode == AppThemeMode.OLED
    val isMiuix = uiStyle == AppUiStyle.MIUIX

    val surfaceStyle = surfaceStyleFor(uiStyle, themePreset, isDark, isOled)
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(if (isMiuix) 8.dp else 10.dp),
        small = RoundedCornerShape(if (isMiuix) 12.dp else 14.dp),
        medium = RoundedCornerShape(if (isMiuix) 16.dp else surfaceStyle.groupOuterRadius - 4.dp),
        large = RoundedCornerShape(surfaceStyle.cardCornerRadius),
        extraLarge = RoundedCornerShape(surfaceStyle.pillCornerRadius),
    )

    val statusPalette = if (isDark) {
        StatusPalette(
            ok = Color(0xFF5CE09B),
            okContainer = Color(0xFF143C31),
            warn = Color(0xFFF9C76B),
            warnContainer = Color(0xFF3E301B),
            error = Color(0xFFF48EA3),
            errorContainer = Color(0xFF3C1F34),
            info = if (isMiuix) Color(0xFF4CA3FF) else Color(0xFF79B8FF),
            infoContainer = Color(0xFF162E4E),
        )
    } else {
        StatusPalette(
            ok = Color(0xFF1B7A46),
            okContainer = Color(0xFFD7F5E3),
            warn = Color(0xFFB76800),
            warnContainer = Color(0xFFFFECC8),
            error = Color(0xFFBA1A3A),
            errorContainer = Color(0xFFFFD9DF),
            info = if (isMiuix) Color(0xFF0D84FF) else Color(0xFF1360A8),
            infoContainer = Color(0xFFD4EAFF),
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = context.findActivity()?.window ?: return@SideEffect
            val insets = WindowCompat.getInsetsController(window, view)
            insets.isAppearanceLightStatusBars = !isDark
            insets.isAppearanceLightNavigationBars = !isDark
        }
    }

    if (isMiuix) {
        val miuixSchemeMode = when {
            miuixUseMonet && !isOled -> if (isDark) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight
            isDark -> ColorSchemeMode.Dark
            else -> ColorSchemeMode.Light
        }
        val miuixDark = if (isOled) {
            if (miuixUseMonet && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dyn = dynamicDarkColorScheme(context)
                miuixDarkColorScheme(
                    primary = dyn.primary,
                    onPrimary = dyn.onPrimary,
                    primaryContainer = dyn.primaryContainer,
                    onPrimaryContainer = dyn.onPrimaryContainer,
                    secondary = dyn.secondary,
                    onSecondary = dyn.onSecondary,
                    secondaryContainer = dyn.secondaryContainer,
                    onSecondaryContainer = dyn.onSecondaryContainer,
                    surface = Color.Black,
                    background = Color.Black,
                    surfaceContainer = Color(0xFF141416),
                    surfaceContainerHigh = Color(0xFF1E1E22),
                    surfaceContainerHighest = Color(0xFF28282E),
                )
            } else {
                miuixDarkColorScheme(
                    surface = Color.Black,
                    background = Color.Black,
                    surfaceContainer = Color(0xFF141416),
                    surfaceContainerHigh = Color(0xFF1E1E22),
                    surfaceContainerHighest = Color(0xFF28282E),
                )
            }
        } else {
            miuixDarkColorScheme()
        }
        val controller = androidx.compose.runtime.remember(miuixSchemeMode, isOled, miuixUseMonet) {
            ThemeController(
                colorSchemeMode = miuixSchemeMode,
                lightColors = miuixLightColorScheme(),
                darkColors = miuixDark,
                isDark = isDark,
            )
        }
        MiuixTheme(controller = controller) {
            val mc = MiuixTheme.colorScheme
            val baseMat = if (isDark) MiuiXDarkScheme else MiuiXLightScheme
            val syncedMaterialScheme = baseMat.copy(
                primary = mc.primary,
                onPrimary = mc.onPrimary,
                primaryContainer = mc.primaryContainer,
                onPrimaryContainer = mc.onPrimaryContainer,
                secondary = mc.secondary,
                onSecondary = mc.onSecondary,
                secondaryContainer = mc.secondaryContainer,
                onSecondaryContainer = mc.onSecondaryContainer,
                background = mc.surface,
                onBackground = mc.onSurface,
                surface = mc.surface,
                onSurface = mc.onSurface,
                surfaceVariant = mc.surfaceVariant,
                onSurfaceVariant = mc.onSurfaceVariantSummary,
                surfaceContainerLowest = if (isOled) Color.Black else mc.surface,
                surfaceContainerLow = mc.surfaceContainer,
                surfaceContainer = mc.surfaceContainer,
                surfaceContainerHigh = mc.surfaceContainerHigh,
                surfaceContainerHighest = mc.surfaceContainerHighest,
                outline = mc.outline,
                outlineVariant = mc.dividerLine,
            )
            CompositionLocalProvider(
                LocalStatusPalette provides statusPalette,
                LocalSurfaceStyle provides surfaceStyle,
                LocalThemePreset provides themePreset,
                LocalUiStyle provides uiStyle,
                LocalMonoFontFamily provides JetBrainsMonoFontFamily,
            ) {
                MaterialExpressiveTheme(
                    colorScheme = syncedMaterialScheme,
                    typography = MiuixTypography,
                    shapes = shapes,
                    motionScheme = MotionScheme.expressive(),
                ) {
                    CompositionLocalProvider(
                        LocalContentColor provides syncedMaterialScheme.onBackground,
                        content = content,
                    )
                }
            }
        }
    } else {
        val colorScheme = resolveColorScheme(
            preset = themePreset,
            isDark = isDark,
            isOled = isOled,
            context = context,
        )
        CompositionLocalProvider(
            LocalStatusPalette provides statusPalette,
            LocalSurfaceStyle provides surfaceStyle,
            LocalThemePreset provides themePreset,
            LocalUiStyle provides uiStyle,
            LocalMonoFontFamily provides JetBrainsMonoFontFamily,
        ) {
            MaterialExpressiveTheme(
                colorScheme = colorScheme,
                typography = ExpressiveTypography,
                shapes = shapes,
                motionScheme = MotionScheme.expressive(),
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides colorScheme.onBackground,
                    content = content,
                )
            }
        }
    }
}
