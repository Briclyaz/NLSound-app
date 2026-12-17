package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.BuildConfig
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppAdaptiveDialog
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveDropdownOption
import com.nlsound.app.ui.components.ExpressiveDropdownSelector
import com.nlsound.app.ui.components.ExpressiveSegmentedColumn
import com.nlsound.app.ui.components.ExpressiveSegmentedItem
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.SegmentedPosition
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveBrandMonogramShape
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.PredictiveBackStyle
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.previewColorsFor

@Composable
fun SettingsScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePreset: (AppThemePreset) -> Unit,
    onSetHapticsEnabled: (Boolean) -> Unit,
    onSetExpertMode: (Boolean) -> Unit,
    onSetIntegrityNotifications: (Boolean) -> Unit,
    onSetLanguageTag: (String) -> Unit,
    onExportSystemProfile: () -> Unit,
    onImportSystemProfile: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    var showExpertConfirmDialog by remember { mutableStateOf(false) }

    val previewDark = when (uiState.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.OLED -> true
    }
    val previewOled = uiState.themeMode == AppThemeMode.OLED

    if (showExpertConfirmDialog) {
        AppAdaptiveDialog(
            title = stringResource(R.string.settings_expert_dialog_title),
            text = stringResource(R.string.settings_expert_dialog_body),
            confirmLabel = stringResource(R.string.settings_expert_enable),
            onConfirm = {
                haptics.toggle(true)
                showExpertConfirmDialog = false
                onSetExpertMode(true)
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { showExpertConfirmDialog = false },
            icon = AppIcons.Warning,
            isDestructive = true,
        )
    }

    AdaptiveContentContainer {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 1. Material 3 Color Palette Picker (Android 16 3-tone swatch discs)
            item(key = "theme_studio") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = stringResource(R.string.settings_theme_studio_title),
                        subtitle = stringResource(R.string.settings_theme_studio_subtitle),
                    )

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(AppThemePreset.entries, key = { it.name }) { preset ->
                            PaletteSwatchCard(
                                preset = preset,
                                selected = preset == uiState.themePreset,
                                isDark = previewDark,
                                isOled = previewOled,
                                onSelect = {
                                    haptics.click()
                                    onSetThemePreset(preset)
                                },
                            )
                        }
                    }
                }
            }

            // 2. Display, Language & Haptics
            item(key = "appearance") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader(title = stringResource(R.string.settings_appearance_title))
                    ExpressiveSegmentedColumn {
                        ExpressiveSegmentedItem(position = SegmentedPosition.FIRST) {
                            Text(
                                text = stringResource(R.string.settings_theme_label),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(Modifier.height(10.dp))
                            val themeModes = listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK, AppThemeMode.OLED)
                            ExpressiveConnectedToggleGroup(
                                options = listOf(
                                    stringResource(R.string.settings_theme_system),
                                    stringResource(R.string.settings_theme_light),
                                    stringResource(R.string.settings_theme_dark),
                                    stringResource(R.string.settings_theme_oled),
                                ),
                                selectedIndex = themeModes.indexOf(uiState.themeMode).coerceAtLeast(0),
                                onSelected = { idx -> onSetThemeMode(themeModes[idx]) },
                                height = 40.dp,
                            )
                        }

                        ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                            Text(
                                text = stringResource(R.string.settings_language_label),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(Modifier.height(10.dp))
                            val languageOptions = listOf(
                                ExpressiveDropdownOption(
                                    value = "",
                                    label = stringResource(R.string.settings_lang_system),
                                    subtitle = stringResource(R.string.settings_lang_system_desc),
                                    badge = "AUTO",
                                ),
                                ExpressiveDropdownOption(
                                    value = "ru",
                                    label = "Русский",
                                    subtitle = "Russian",
                                    badge = "RU",
                                ),
                                ExpressiveDropdownOption(
                                    value = "en",
                                    label = "English",
                                    subtitle = "English",
                                    badge = "EN",
                                ),
                                ExpressiveDropdownOption(
                                    value = "zh-CN",
                                    label = "中文",
                                    subtitle = "简体中文",
                                    badge = "ZH",
                                ),
                            )
                            val normalizedLang = languageOptions.firstOrNull {
                                it.value.equals(uiState.languageTag, ignoreCase = true)
                            }?.value ?: ""
                            ExpressiveDropdownSelector(
                                options = languageOptions,
                                selectedValue = normalizedLang,
                                onSelected = onSetLanguageTag,
                                leadingIcon = AppIcons.Language,
                            )
                        }

                        ExpressiveSegmentedItem(position = SegmentedPosition.LAST) {
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_haptics_title),
                                subtitle = stringResource(R.string.settings_haptics_desc),
                                checked = uiState.hapticsEnabled,
                                onCheckedChange = onSetHapticsEnabled,
                            )
                        }
                    }
                }
            }

            // 3. Safety & Expert Mode
            val showDolbySettings = dax.isDolbyPresentOnDevice || uiState.diagnostics.audioFlinger.hasDolbyEffect
            item(key = "safety") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader(
                        title = stringResource(R.string.settings_safety_title),
                        subtitle = stringResource(
                            if (showDolbySettings) R.string.settings_safety_subtitle else R.string.settings_safety_subtitle_no_dolby,
                        ),
                    )
                    ExpressiveSegmentedColumn {
                        ExpressiveSegmentedItem(
                            position = SegmentedPosition.FIRST,
                            containerColor = if (uiState.expertMode) palette.warnContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_expert_title),
                                subtitle = stringResource(
                                    if (showDolbySettings) R.string.settings_expert_desc else R.string.settings_expert_desc_no_dolby,
                                ),
                                checked = uiState.expertMode,
                                onCheckedChange = { next ->
                                    if (next) {
                                        showExpertConfirmDialog = true
                                    } else {
                                        onSetExpertMode(false)
                                    }
                                },
                            )
                        }
                        ExpressiveSegmentedItem(position = SegmentedPosition.LAST) {
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_integrity_notif_title),
                                subtitle = stringResource(R.string.settings_integrity_notif_desc),
                                checked = uiState.integrityNotificationsEnabled,
                                onCheckedChange = onSetIntegrityNotifications,
                            )
                        }
                    }
                }
            }

            // 4. Dolby Atmos Engine Behavior (only when Dolby stack is present on device)
            if (showDolbySettings) {
                item(key = "dolby_engine") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.settings_dolby_title),
                            subtitle = stringResource(R.string.settings_dolby_subtitle),
                        )
                        ExpressiveSegmentedColumn {
                            ExpressiveSegmentedItem(position = SegmentedPosition.FIRST) {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.settings_dax_live_preview),
                                    subtitle = stringResource(R.string.settings_dax_live_preview_desc),
                                    checked = dax.livePreviewEnabled,
                                    onCheckedChange = { dax.updateLivePreview(it) },
                                )
                            }
                            ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.settings_dax_auto_persist),
                                    subtitle = stringResource(R.string.settings_dax_auto_persist_desc),
                                    checked = dax.autoPersistEnabled,
                                    onCheckedChange = { dax.updateAutoPersist(it) },
                                )
                            }
                            ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.settings_dax_autofollow),
                                    subtitle = stringResource(R.string.settings_dax_autofollow_desc),
                                    checked = dax.autoFollowRoute,
                                    onCheckedChange = { dax.updateAutoFollowRoute(it) },
                                )
                            }
                            ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.settings_dax_sync_profile),
                                    subtitle = stringResource(R.string.settings_dax_sync_profile_desc),
                                    checked = dax.syncSystemProfile,
                                    onCheckedChange = { dax.updateSyncSystemProfile(it) },
                                )
                            }
                            ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.settings_dax_unused_profiles),
                                    subtitle = stringResource(R.string.settings_dax_unused_profiles_desc),
                                    checked = dax.showUnusedProfiles,
                                    onCheckedChange = { dax.updateShowUnusedProfiles(it) },
                                )
                            }
                            ExpressiveSegmentedItem(position = SegmentedPosition.LAST) {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.dsp_settings_show_stock_curve),
                                    subtitle = stringResource(R.string.dsp_settings_show_stock_curve_desc),
                                    checked = dax.showStockCurve,
                                    onCheckedChange = { dax.updateShowStockCurve(it) },
                                )
                            }
                        }
                    }
                }
            }

            // 5. System Profile JSON Backup / Portability
            item(key = "profile_io") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader(
                        title = stringResource(R.string.settings_profiles_title),
                        subtitle = stringResource(R.string.settings_profiles_subtitle),
                    )
                    ExpressiveSegmentedColumn {
                        ExpressiveSegmentedItem(position = SegmentedPosition.SINGLE) {
                            ExpressiveActionButtonGroup(
                                items = listOf(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.action_export),
                                        style = ExpressiveButtonStyle.TONAL,
                                        onClick = onExportSystemProfile,
                                    ),
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.action_import),
                                        style = ExpressiveButtonStyle.OUTLINED,
                                        onClick = onImportSystemProfile,
                                    ),
                                ),
                                height = 44.dp,
                            )
                        }
                    }
                }
            }

            // 5b. Predictive Back gestures
            item(key = "predictive_back") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader(title = stringResource(R.string.settings_predictive_back))
                    ExpressiveSegmentedColumn {
                        ExpressiveSegmentedItem(position = SegmentedPosition.FIRST) {
                            Text(
                                text = stringResource(R.string.settings_predictive_back_style),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(Modifier.height(10.dp))
                            ExpressiveConnectedToggleGroup(
                                options = listOf(
                                    stringResource(R.string.predictive_back_style_coloros),
                                    stringResource(R.string.predictive_back_style_material3),
                                ),
                                selectedIndex = if (dax.predictiveBackStyle == PredictiveBackStyle.MATERIAL_3) 1 else 0,
                                onSelected = { idx ->
                                    haptics.click()
                                    dax.updatePredictiveBackStyle(
                                        if (idx == 1) PredictiveBackStyle.MATERIAL_3 else PredictiveBackStyle.COLOR_OS,
                                    )
                                },
                                height = 40.dp,
                            )
                        }
                        ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_predictive_back_scrim),
                                subtitle = stringResource(R.string.settings_predictive_back_scrim_desc),
                                checked = dax.predictiveBackScrim,
                                onCheckedChange = dax::updatePredictiveBackScrim,
                            )
                        }
                        ExpressiveSegmentedItem(position = SegmentedPosition.LAST) {
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_predictive_back_full_screen_swipe),
                                subtitle = stringResource(R.string.settings_predictive_back_full_screen_swipe_desc),
                                checked = dax.predictiveBackFullScreenSwipe,
                                onCheckedChange = dax::updatePredictiveBackFullScreenSwipe,
                            )
                        }
                    }
                }
            }

            // 6. About
            item(key = "more") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader(title = stringResource(R.string.settings_more_title))
                    ExpressiveSegmentedColumn {
                        ExpressiveSegmentedItem(
                            position = SegmentedPosition.SINGLE,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            onClick = onOpenAbout,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(expressiveBrandMonogramShape())
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    NLMonogramLogo(
                                        size = 38.dp,
                                        showBadgeBackground = false,
                                        monogramColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        accentColor = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.about_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        StatusPill(
                                            text = "v${BuildConfig.VERSION_NAME}",
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            mono = true,
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.settings_about_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = AppIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Android 16 Material You palette swatch card: crisp 3-segment circular tonal disc
 * (`primaryContainer` top, `primary` bottom-left, `tertiary` bottom-right) with clean selection chrome.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PaletteSwatchCard(
    preset: AppThemePreset,
    selected: Boolean,
    isDark: Boolean,
    isOled: Boolean,
    onSelect: () -> Unit,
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
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
        label = "swatchContainer",
    )
    val cardBorder by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
        label = "swatchBorder",
    )

    val titleRes = when (preset) {
        AppThemePreset.MIDNIGHT_CORAL -> R.string.theme_preset_midnight_coral
        AppThemePreset.DYNAMIC_MONET -> R.string.theme_preset_monet
        AppThemePreset.WARM_TUBE -> R.string.theme_preset_warm_tube
        AppThemePreset.STUDIO_MONOCHROME -> R.string.theme_preset_studio_mono
        AppThemePreset.EMERALD_MATCHA -> R.string.theme_preset_emerald_matcha
        AppThemePreset.VELVET_ROSE -> R.string.theme_preset_velvet_rose
    }
    val subtitleRes = when (preset) {
        AppThemePreset.MIDNIGHT_CORAL -> R.string.theme_preset_midnight_coral_sub
        AppThemePreset.DYNAMIC_MONET -> R.string.theme_preset_monet_sub
        AppThemePreset.WARM_TUBE -> R.string.theme_preset_warm_tube_sub
        AppThemePreset.STUDIO_MONOCHROME -> R.string.theme_preset_studio_mono_sub
        AppThemePreset.EMERALD_MATCHA -> R.string.theme_preset_emerald_matcha_sub
        AppThemePreset.VELVET_ROSE -> R.string.theme_preset_velvet_rose_sub
    }

    Card(
        onClick = onSelect,
        modifier = Modifier.width(128.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = cardContainer,
        ),
        border = if (selected) BorderStroke(2.dp, cardBorder) else null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(48.dp),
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
                AnimatedVisibility(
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
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(subtitleRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        ExpressiveSwitch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}
