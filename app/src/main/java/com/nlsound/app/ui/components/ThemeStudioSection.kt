package com.nlsound.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nlsound.app.R
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.ExpressiveMotionSpecs
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.app.ui.theme.ThemePreviewColors
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.app.ui.theme.previewColorsFor

/**
 * Unified Material Design 3 Expressive Theme & Color Studio:
 * compact palette token preview + horizontal row of circular multi-color swatches + System/Light/Dark/OLED pill bar.
 * Shared between Settings and First-Run Onboarding.
 */
@Composable
fun ThemeStudioCard(
    themeMode: AppThemeMode,
    themePreset: AppThemePreset,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePreset: (AppThemePreset) -> Unit,
    modifier: Modifier = Modifier,
    showModeSelector: Boolean = true,
) {
    val haptics = rememberAppHaptics()
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val previewDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.OLED -> true
    }
    val previewOled = themeMode == AppThemeMode.OLED
    val activePreview = remember(themePreset, previewDark, previewOled) {
        previewColorsFor(preset = themePreset, isDark = previewDark, isOled = previewOled, context = context)
    }

    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Compact live palette token strip preview
            ThemeCompactPalettePreview(
                preview = activePreview,
                presetTitle = stringResource(themePresetTitleRes(themePreset)),
                presetSubtitle = stringResource(themePresetSubtitleRes(themePreset)),
            )

            // 2. Horizontal row of circular multi-color swatches with selection ring + check
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                AppThemePreset.entries.forEach { preset ->
                    PaletteCircularSwatch(
                        preset = preset,
                        selected = preset == themePreset,
                        isDark = previewDark,
                        isOled = previewOled,
                        onSelect = {
                            haptics.tick()
                            onSetThemePreset(preset)
                        },
                    )
                }
            }

            // 3. Sliding SegmentedPillBar for theme mode (Система | Светлая | Тёмная | OLED)
            if (showModeSelector) {
                val themeModes = remember {
                    listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK, AppThemeMode.OLED)
                }
                SegmentedPillBar(
                    options = listOf(
                        stringResource(R.string.settings_theme_system),
                        stringResource(R.string.settings_theme_light),
                        stringResource(R.string.settings_theme_dark),
                        stringResource(R.string.settings_theme_oled),
                    ),
                    selectedIndex = themeModes.indexOf(themeMode).coerceAtLeast(0),
                    onSelected = { idx -> onSetThemeMode(themeModes[idx]) },
                    height = 40.dp,
                )
            }
        }
    }
}

@Composable
private fun ThemeCompactPalettePreview(
    preview: ThemePreviewColors,
    presetTitle: String,
    presetSubtitle: String,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val spec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>()

    val bg by animateColorAsState(preview.background, spec, label = "prevBg")
    val surface by animateColorAsState(preview.surface, spec, label = "prevSurface")
    val surfaceHigh by animateColorAsState(preview.surfaceHigh, spec, label = "prevSurfaceHigh")
    val primary by animateColorAsState(preview.primary, spec, label = "prevPrimary")
    val primaryContainer by animateColorAsState(preview.primaryContainer, spec, label = "prevPrimaryCont")
    val secondary by animateColorAsState(preview.secondary, spec, label = "prevSecondary")
    val tertiary by animateColorAsState(preview.tertiary, spec, label = "prevTertiary")

    val swatches = listOf(bg, surface, surfaceHigh, primaryContainer, primary, secondary, tertiary)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = presetTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = presetSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.extendedColors.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Palette token bar preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                swatches.forEach { color ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(color)
                            .border(0.5.dp, MaterialTheme.extendedColors.cardBorder, RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun PaletteCircularSwatch(
    preset: AppThemePreset,
    selected: Boolean,
    isDark: Boolean,
    isOled: Boolean,
    onSelect: () -> Unit,
) {
    val context = LocalContext.current
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val interaction = remember { MutableInteractionSource() }
    val preview = remember(preset, isDark, isOled) {
        previewColorsFor(preset = preset, isDark = isDark, isOled = isOled, context = context)
    }

    val ringColor by animateColorAsState(
        targetValue = if (selected) cs.primary else Color.Transparent,
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
        label = "swatchRing",
    )

    Column(
        modifier = Modifier
            .width(58.dp)
            .expressivePressScale(interaction, pressedScale = 0.94f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onSelect,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .border(2.dp, ringColor, CircleShape)
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
            ) {
                val w = size.width
                val h = size.height
                drawArc(
                    color = preview.primaryContainer,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                )
                drawArc(
                    color = preview.primary,
                    startAngle = 90f,
                    sweepAngle = 90f,
                    useCenter = true,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                )
                drawArc(
                    color = preview.tertiary,
                    startAngle = 0f,
                    sweepAngle = 90f,
                    useCenter = true,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = if (animationsEnabled) {
                    scaleIn(initialScale = 0.55f, animationSpec = ExpressiveMotionSpecs.fastSpring<Float>()) + fadeIn()
                } else {
                    fadeIn(snap<Float>())
                },
                exit = if (animationsEnabled) {
                    scaleOut(targetScale = 0.55f, animationSpec = ExpressiveMotionSpecs.fastSpring<Float>()) + fadeOut()
                } else {
                    fadeOut(snap<Float>())
                },
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(cs.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        tint = cs.onPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }

        Text(
            text = stringResource(themePresetTitleRes(preset)),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, lineHeight = 13.sp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) cs.onSurface else ext.secondaryText,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

fun themePresetTitleRes(preset: AppThemePreset): Int = when (preset) {
    AppThemePreset.MIDNIGHT_CORAL -> R.string.theme_preset_midnight_coral
    AppThemePreset.DYNAMIC_MONET -> R.string.theme_preset_monet
    AppThemePreset.WARM_TUBE -> R.string.theme_preset_warm_tube
    AppThemePreset.STUDIO_MONOCHROME -> R.string.theme_preset_studio_mono
    AppThemePreset.EMERALD_MATCHA -> R.string.theme_preset_emerald_matcha
    AppThemePreset.VELVET_ROSE -> R.string.theme_preset_velvet_rose
}

fun themePresetSubtitleRes(preset: AppThemePreset): Int = when (preset) {
    AppThemePreset.MIDNIGHT_CORAL -> R.string.theme_preset_midnight_coral_sub
    AppThemePreset.DYNAMIC_MONET -> R.string.theme_preset_monet_sub
    AppThemePreset.WARM_TUBE -> R.string.theme_preset_warm_tube_sub
    AppThemePreset.STUDIO_MONOCHROME -> R.string.theme_preset_studio_mono_sub
    AppThemePreset.EMERALD_MATCHA -> R.string.theme_preset_emerald_matcha_sub
    AppThemePreset.VELVET_ROSE -> R.string.theme_preset_velvet_rose_sub
}
