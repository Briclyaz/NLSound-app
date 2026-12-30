package com.nlsound.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.graphics.drawable.toDrawable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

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
    val cardCornerRadius: Dp = 24.dp,
    val tileCornerRadius: Dp = 16.dp,
    val iconContainerRadius: Dp = 12.dp,
    val groupOuterRadius: Dp = 24.dp,
    val groupInnerRadius: Dp = 4.dp,
    val groupItemSpacing: Dp = 2.dp,
    val pillCornerRadius: Dp = 32.dp,
    val screenHorizontalPadding: Dp = 16.dp,
    val cardSpacing: Dp = 12.dp,
    val bentoSpacing: Dp = 10.dp,
    val subtleOutlineAlpha: Float = 0.07f,
)

val LocalSurfaceStyle = staticCompositionLocalOf { AppSurfaceStyle() }
val LocalThemePreset = staticCompositionLocalOf { AppThemePreset.MIDNIGHT_CORAL }

fun surfaceStyleFor(
    preset: AppThemePreset,
    isOled: Boolean,
): AppSurfaceStyle {
    return when (preset) {
        AppThemePreset.STUDIO_MONOCHROME -> AppSurfaceStyle(
            cardCornerRadius = 20.dp,
            tileCornerRadius = 14.dp,
            iconContainerRadius = 10.dp,
            groupOuterRadius = 20.dp,
            groupInnerRadius = 4.dp,
            groupItemSpacing = 2.dp,
            pillCornerRadius = 28.dp,
            subtleOutlineAlpha = if (isOled) 0.30f else 0.14f,
        )
        else -> AppSurfaceStyle(
            cardCornerRadius = 24.dp,
            tileCornerRadius = 16.dp,
            iconContainerRadius = 12.dp,
            groupOuterRadius = 24.dp,
            groupInnerRadius = 4.dp,
            groupItemSpacing = 2.dp,
            pillCornerRadius = 32.dp,
            subtleOutlineAlpha = if (isOled) 0.24f else 0.08f,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NLSoundTheme(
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

    val surfaceStyle = surfaceStyleFor(themePreset, isOled)
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )

    val colorScheme = resolveColorScheme(
        preset = themePreset,
        isDark = isDark,
        isOled = isOled,
        context = context,
    )

    val extendedColors = extendedColorsFor(
        colorScheme = colorScheme,
        isDark = isDark,
        isOled = isOled,
    )

    val statusPalette = StatusPalette(
        ok = extendedColors.statusSuccess,
        okContainer = extendedColors.statusSuccessContainer,
        warn = extendedColors.statusWarning,
        warnContainer = extendedColors.statusWarningContainer,
        error = extendedColors.statusError,
        errorContainer = extendedColors.statusErrorContainer,
        info = extendedColors.statusInfo,
        infoContainer = extendedColors.statusInfoContainer,
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        val bgArgb = colorScheme.background.toArgb()
        LaunchedEffect(isDark, bgArgb) {
            val window = context.findActivity()?.window ?: return@LaunchedEffect
            window.setBackgroundDrawable(bgArgb.toDrawable())
            window.decorView.setBackgroundColor(bgArgb)
            val insets = WindowCompat.getInsetsController(window, view)
            insets.isAppearanceLightStatusBars = !isDark
            insets.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(
        LocalExtendedColors provides extendedColors,
        LocalStatusPalette provides statusPalette,
        LocalSurfaceStyle provides surfaceStyle,
        LocalThemePreset provides themePreset,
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
