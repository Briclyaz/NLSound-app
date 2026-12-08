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

// Signal Orange fallback brand palette (used when Dynamic Color / Monet is toggled off)
private val SignalOrangeDarkScheme = darkColorScheme(
    primary = Color(0xFFFF7242),
    onPrimary = Color(0xFF3E1000),
    primaryContainer = Color(0xFF6B2308),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = Color(0xFFE7BDB0),
    onSecondary = Color(0xFF442A21),
    secondaryContainer = Color(0xFF5D4036),
    onSecondaryContainer = Color(0xFFFFDBD0),
    tertiary = Color(0xFF7FD4C6),
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF135048),
    onTertiaryContainer = Color(0xFF9DF2E3),
    background = Color(0xFF0F1014),
    onBackground = Color(0xFFEAE7E5),
    surface = Color(0xFF0F1014),
    onSurface = Color(0xFFEAE7E5),
    surfaceVariant = Color(0xFF282423),
    onSurfaceVariant = Color(0xFFCEC2BD),
    surfaceContainerLowest = Color(0xFF0A0B0E),
    surfaceContainerLow = Color(0xFF17181D),
    surfaceContainer = Color(0xFF1D1F25),
    surfaceContainerHigh = Color(0xFF262830),
    surfaceContainerHighest = Color(0xFF30333D),
    outline = Color(0xFF998C87),
    outlineVariant = Color(0xFF4D4441),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val SignalOrangeLightScheme = lightColorScheme(
    primary = Color(0xFFD84A1B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBD0),
    onPrimaryContainer = Color(0xFF3A0C00),
    secondary = Color(0xFF77574D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBD0),
    onSecondaryContainer = Color(0xFF2C160E),
    tertiary = Color(0xFF006A60),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF9DF2E3),
    onTertiaryContainer = Color(0xFF00201C),
    background = Color(0xFFF9F8F6),
    onBackground = Color(0xFF1D1B1A),
    surface = Color(0xFFF9F8F6),
    onSurface = Color(0xFF1D1B1A),
    surfaceVariant = Color(0xFFF1E4DF),
    onSurfaceVariant = Color(0xFF53433E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F1EE),
    surfaceContainer = Color(0xFFEDE9E5),
    surfaceContainerHigh = Color(0xFFE7E2DD),
    surfaceContainerHighest = Color(0xFFE0DAD5),
    outline = Color(0xFF85736D),
    outlineVariant = Color(0xFFD8C2BA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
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
        isDark -> SignalOrangeDarkScheme
        else -> SignalOrangeLightScheme
    }

    val colorScheme = if (isOled) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0C0C0E),
            surfaceContainer = Color(0xFF131317),
            surfaceContainerHigh = Color(0xFF1C1C22),
            surfaceContainerHighest = Color(0xFF26262E),
        )
    } else {
        baseScheme
    }

    val statusPalette = if (isDark) {
        StatusPalette(
            ok = Color(0xFF69DA8B),
            okContainer = Color(0xFF103820),
            warn = Color(0xFFFFC15E),
            warnContainer = Color(0xFF3D2905),
            error = Color(0xFFFF897D),
            errorContainer = Color(0xFF4A1210),
            info = Color(0xFF7AD0FF),
            infoContainer = Color(0xFF0A3248),
        )
    } else {
        StatusPalette(
            ok = Color(0xFF1B7A3A),
            okContainer = Color(0xFFD7F5DF),
            warn = Color(0xFFB76800),
            warnContainer = Color(0xFFFFECC8),
            error = Color(0xFFBA1A1A),
            errorContainer = Color(0xFFFFDAD6),
            info = Color(0xFF006494),
            infoContainer = Color(0xFFD3EEFF),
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
