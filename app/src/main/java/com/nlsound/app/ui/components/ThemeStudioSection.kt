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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.app.ui.theme.ThemePreviewColors
import com.nlsound.app.ui.theme.previewColorsFor

/**
 * Unified Material 3 Expressive Theme & Color Studio:
 * live miniature UI preview + 2x3 palette grid + Light/Dark/OLED/System mode bar.
 * Shared between Settings and First-Run Onboarding.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Live miniature UI preview reflecting exact palette + surface depth
            ThemeMiniPreview(
                preview = activePreview,
                presetTitle = stringResource(themePresetTitleRes(themePreset)),
                presetSubtitle = stringResource(themePresetSubtitleRes(themePreset)),
            )

            // 2. 2x3 Grid of all 6 palettes (full untruncated names, zero horizontal scroll)
            val rows = remember { AppThemePreset.entries.chunked(2) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowPresets.forEach { preset ->
                            PaletteGridTile(
                                preset = preset,
                                selected = preset == themePreset,
                                isDark = previewDark,
                                isOled = previewOled,
                                onSelect = {
                                    haptics.click()
                                    onSetThemePreset(preset)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowPresets.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // 3. Integrated theme mode switcher (System / Light / Dark / OLED)
            if (showModeSelector) {
                val themeModes = remember {
                    listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK, AppThemeMode.OLED)
                }
                ExpressiveConnectedToggleGroup(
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeMiniPreview(
    preview: ThemePreviewColors,
    presetTitle: String,
    presetSubtitle: String,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme

    val bg by animateColorAsState(
        targetValue = preview.background,
        animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
        label = "miniBg",
    )
    val surface by animateColorAsState(
        targetValue = preview.surface,
        animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
        label = "miniSurface",
    )
    val surfaceHigh by animateColorAsState(
        targetValue = preview.surfaceHigh,
        animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
        label = "miniSurfaceHigh",
    )
    val primary by animateColorAsState(
        targetValue = preview.primary,
        animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
        label = "miniPrimary",
    )
    val primaryContainer by animateColorAsState(
        targetValue = preview.primaryContainer,
        animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
        label = "miniPrimaryContainer",
    )
    val tertiary by animateColorAsState(
        targetValue = preview.tertiary,
        animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
        label = "miniTertiary",
    )
    val onSurface by animateColorAsState(
        targetValue = preview.onSurface,
        animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
        label = "miniOnSurface",
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bg,
        border = BorderStroke(1.dp, onSurface.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: active preset title + mini tonal surface mockup
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(primary),
                    )
                    Text(
                        text = presetTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = presetSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = onSurface.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Accent pill mockup
                    Box(
                        modifier = Modifier
                            .height(18.dp)
                            .width(56.dp)
                            .clip(CircleShape)
                            .background(primary),
                    )
                    // Secondary tonal chip mockup
                    Box(
                        modifier = Modifier
                            .height(18.dp)
                            .width(42.dp)
                            .clip(CircleShape)
                            .background(primaryContainer),
                    )
                    // Tertiary dot accent
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(tertiary.copy(alpha = 0.85f)),
                    )
                }
            }

            // Right: mini acoustic card mockup
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = surface,
                modifier = Modifier
                    .width(96.dp)
                    .height(66.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(34.dp)
                                .clip(CircleShape)
                                .background(onSurface.copy(alpha = 0.25f)),
                        )
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(primaryContainer),
                        )
                    }
                    // Static clean mini equalizer bars
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        val barHeights = remember { listOf(12.dp, 22.dp, 16.dp, 26.dp, 18.dp, 10.dp) }
                        barHeights.forEachIndexed { idx, h ->
                            Box(
                                modifier = Modifier
                                    .width(7.dp)
                                    .height(h)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            idx == 3 -> primary
                                            idx % 2 == 1 -> primaryContainer
                                            else -> surfaceHigh
                                        },
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PaletteGridTile(
    preset: AppThemePreset,
    selected: Boolean,
    isDark: Boolean,
    isOled: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val preview = remember(preset, isDark, isOled) {
        previewColorsFor(preset = preset, isDark = isDark, isOled = isOled, context = context)
    }

    val cardContainer by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap<Color>(),
        label = "paletteTileBg",
    )
    val cardBorder by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap<Color>(),
        label = "paletteTileBorder",
    )

    Card(
        onClick = onSelect,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardContainer),
        border = if (selected) BorderStroke(1.8.dp, cardBorder) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(38.dp),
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
                        scaleIn(initialScale = 0.55f, animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
                            fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec())
                    } else {
                        fadeIn(snap())
                    },
                    exit = if (animationsEnabled) {
                        scaleOut(targetScale = 0.55f, animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
                            fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec())
                    } else {
                        fadeOut(snap())
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .size(19.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = stringResource(themePresetTitleRes(preset)),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(themePresetSubtitleRes(preset)),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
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
