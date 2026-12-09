package com.nlsound.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.nlsound.app.R

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    OLED,
}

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

// Signature Midnight Coral + Indigo/Violet dark palette (matching the NLSound 2.0 visual language)
private val MidnightCoralDarkScheme = darkColorScheme(
    primary = Color(0xFFFF937A),
    onPrimary = Color(0xFF2D1215),
    primaryContainer = Color(0xFF3E2339),
    onPrimaryContainer = Color(0xFFFFDDD4),
    secondary = Color(0xFFB5A7F5),
    onSecondary = Color(0xFF221A44),
    secondaryContainer = Color(0xFF473E70),
    onSecondaryContainer = Color(0xFFEEEAFF),
    tertiary = Color(0xFF79DDF2),
    onTertiary = Color(0xFF072E38),
    tertiaryContainer = Color(0xFF193C4B),
    onTertiaryContainer = Color(0xFFC4F3FF),
    background = Color(0xFF121324),
    onBackground = Color(0xFFF1F1FA),
    surface = Color(0xFF121324),
    onSurface = Color(0xFFF1F1FA),
    surfaceVariant = Color(0xFF232540),
    onSurfaceVariant = Color(0xFFA0A4C8),
    surfaceContainerLowest = Color(0xFF0C0D1A),
    surfaceContainerLow = Color(0xFF1A1C32),
    surfaceContainer = Color(0xFF20223A),
    surfaceContainerHigh = Color(0xFF272946),
    surfaceContainerHighest = Color(0xFF323558),
    outline = Color(0xFF6A6E99),
    outlineVariant = Color(0xFF34375C),
    error = Color(0xFFF48EA3),
    onError = Color(0xFF4A1021),
    errorContainer = Color(0xFF3C1F34),
    onErrorContainer = Color(0xFFFFD8E0),
)

private val MidnightCoralLightScheme = lightColorScheme(
    primary = Color(0xFFD95B43),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDDD4),
    onPrimaryContainer = Color(0xFF3B1209),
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
    surfaceContainerLow = Color(0xFFF0EEF9),
    surfaceContainer = Color(0xFFE9E7F5),
    surfaceContainerHigh = Color(0xFFE2DFEF),
    surfaceContainerHighest = Color(0xFFDAD6E9),
    outline = Color(0xFF7B7D9E),
    outlineVariant = Color(0xFFCDCBE0),
    error = Color(0xFFBA1A3A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFD9DF),
    onErrorContainer = Color(0xFF41000F),
)

private val ExpressiveTypography = Typography(
    displayLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 50.sp, letterSpacing = (-0.5).sp),
    displayMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.4).sp),
    displaySmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.25).sp),
    headlineMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp),
    titleLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, lineHeight = 21.sp),
    titleSmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 14.sp),
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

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
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    useDynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.OLED -> true
    }
    val isOled = themeMode == AppThemeMode.OLED

    val baseScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> MidnightCoralDarkScheme
        else -> MidnightCoralLightScheme
    }

    val colorScheme = if (isOled) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0E0F1A),
            surfaceContainer = Color(0xFF151626),
            surfaceContainerHigh = Color(0xFF1E2034),
            surfaceContainerHighest = Color(0xFF282A42),
            outlineVariant = Color(0xFF2B2D4A),
        )
    } else {
        baseScheme
    }

    val statusPalette = if (isDark) {
        StatusPalette(
            ok = Color(0xFF5CE09B),
            okContainer = Color(0xFF153E35),
            warn = Color(0xFFF9C76B),
            warnContainer = Color(0xFF3E301B),
            error = Color(0xFFF48EA3),
            errorContainer = Color(0xFF3C1F34),
            info = Color(0xFF79B8FF),
            infoContainer = Color(0xFF192E4E),
        )
    } else {
        StatusPalette(
            ok = Color(0xFF1B7A46),
            okContainer = Color(0xFFD7F5E3),
            warn = Color(0xFFB76800),
            warnContainer = Color(0xFFFFECC8),
            error = Color(0xFFBA1A3A),
            errorContainer = Color(0xFFFFD9DF),
            info = Color(0xFF1360A8),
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

    CompositionLocalProvider(
        LocalStatusPalette provides statusPalette,
        LocalMonoFontFamily provides JetBrainsMonoFontFamily,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = ExpressiveTypography,
            shapes = ExpressiveShapes,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
