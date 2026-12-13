package com.nlsound.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.nlsound.app.ui.components.ExpressiveSegmentedColumn
import com.nlsound.app.ui.components.ExpressiveSegmentedItem
import com.nlsound.app.ui.components.ExpressiveShapeBadge
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.RememberScreenFirstOpenEffect
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.SegmentedPosition
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveEntrance
import com.nlsound.app.ui.components.expressivePolygonShape
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.app.ui.theme.AppUiStyle
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.RefreshRateMode
import com.nlsound.app.ui.theme.previewColorsFor
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.PersistenceStrategy

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    maxRefreshRateHz: Int,
    onSetUiStyle: (AppUiStyle) -> Unit,
    onSetMiuixUseMonet: (Boolean) -> Unit,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePreset: (AppThemePreset) -> Unit,
    onSetRefreshRateMode: (RefreshRateMode) -> Unit,
    onSetHapticsEnabled: (Boolean) -> Unit,
    onSetExpertMode: (Boolean) -> Unit,
    onSetIntegrityNotifications: (Boolean) -> Unit,
    onSetLanguageTag: (String) -> Unit,
    onExportSystemProfile: () -> Unit,
    onImportSystemProfile: () -> Unit,
    onOpenRecoveryCenter: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    var showExpertConfirmDialog by remember { mutableStateOf(false) }
    val screenKey = "settings"

    RememberScreenFirstOpenEffect(screenKey)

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 0. UI Design System Engine (Material 3 Expressive vs Native MIUIX / HyperOS)
            item(key = "ui_style") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_ui_style_title),
                    subtitle = stringResource(R.string.settings_ui_style_subtitle),
                    modifier = Modifier.expressiveEntrance(0, screenKey),
                )
                ExpressiveSegmentedColumn(
                    modifier = Modifier.expressiveEntrance(1, screenKey),
                ) {
                    val isMiuix = uiState.uiStyle == AppUiStyle.MIUIX
                    ExpressiveSegmentedItem(
                        position = if (isMiuix) SegmentedPosition.FIRST else SegmentedPosition.SINGLE,
                    ) {
                        val styles = listOf(AppUiStyle.MATERIAL_EXPRESSIVE, AppUiStyle.MIUIX)
                        ExpressiveConnectedToggleGroup(
                            options = listOf(
                                stringResource(R.string.settings_ui_style_material),
                                stringResource(R.string.settings_ui_style_miuix),
                            ),
                            selectedIndex = styles.indexOf(uiState.uiStyle).coerceAtLeast(0),
                            onSelected = { idx -> onSetUiStyle(styles[idx]) },
                            height = 42.dp,
                        )
                    }
                    if (isMiuix) {
                        ExpressiveSegmentedItem(position = SegmentedPosition.LAST) {
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_miuix_monet_title),
                                subtitle = stringResource(R.string.settings_miuix_monet_subtitle),
                                checked = uiState.miuixUseMonet,
                                enabled = uiState.themeMode != AppThemeMode.OLED,
                                onCheckedChange = onSetMiuixUseMonet,
                            )
                        }
                    }
                }
                }
            }

            // 1. Visual Theme Studio (Material 3 Expressive Color Presets)
            if (uiState.uiStyle == AppUiStyle.MATERIAL_EXPRESSIVE) {
                item(key = "theme_studio") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.settings_theme_studio_title),
                            subtitle = stringResource(R.string.settings_theme_studio_subtitle),
                            modifier = Modifier.expressiveEntrance(2, screenKey),
                        )

                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressiveEntrance(3, screenKey),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp),
                        ) {
                            items(AppThemePreset.entries, key = { it.name }) { preset ->
                                ThemePresetPreviewCard(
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
            }

            // 2. Display, Brightness, Refresh Rate, Language & Haptics (Android 16 Segmented List)
            item(key = "appearance") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_appearance_title),
                    modifier = Modifier.expressiveEntrance(2, screenKey),
                )
                ExpressiveSegmentedColumn(
                    modifier = Modifier.expressiveEntrance(3, screenKey),
                ) {
                    ExpressiveSegmentedItem(position = SegmentedPosition.FIRST) {
                        Text(
                            text = stringResource(R.string.settings_theme_label),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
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
                            text = stringResource(R.string.settings_refresh_rate_label),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                        ExpressiveConnectedToggleGroup(
                            options = listOf(
                                stringResource(R.string.settings_rr_max, maxRefreshRateHz),
                                stringResource(R.string.settings_rr_system),
                            ),
                            selectedIndex = if (uiState.refreshRateMode == RefreshRateMode.MAX_HIGH) 0 else 1,
                            onSelected = { idx ->
                                onSetRefreshRateMode(if (idx == 0) RefreshRateMode.MAX_HIGH else RefreshRateMode.SYSTEM)
                            },
                            height = 40.dp,
                        )
                    }

                    ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                        Text(
                            text = stringResource(R.string.settings_language_label),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                        val langTags = listOf("", "ru", "en")
                        val langIdx = langTags.indexOf(uiState.languageTag.lowercase()).coerceAtLeast(0)
                        ExpressiveConnectedToggleGroup(
                            options = listOf(
                                stringResource(R.string.settings_lang_system),
                                "Русский",
                                "English",
                            ),
                            selectedIndex = langIdx,
                            onSelected = { idx -> onSetLanguageTag(langTags[idx]) },
                            height = 40.dp,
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
            item(key = "safety") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_safety_title),
                    subtitle = stringResource(R.string.settings_safety_subtitle),
                    modifier = Modifier.expressiveEntrance(4, screenKey),
                )
                ExpressiveSegmentedColumn(
                    modifier = Modifier.expressiveEntrance(5, screenKey),
                ) {
                    ExpressiveSegmentedItem(
                        position = SegmentedPosition.FIRST,
                        containerColor = if (uiState.expertMode) palette.warnContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_expert_title),
                            subtitle = stringResource(R.string.settings_expert_desc),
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

            // 4. Dolby Atmos Engine Behavior (Segmented List)
            item(key = "dolby_engine") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_dolby_title),
                    subtitle = stringResource(R.string.settings_dolby_subtitle),
                    modifier = Modifier.expressiveEntrance(6, screenKey),
                )
                ExpressiveSegmentedColumn(
                    modifier = Modifier.expressiveEntrance(7, screenKey),
                ) {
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
                        Text(
                            text = stringResource(R.string.settings_dax_strategy_label),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                        ExpressiveConnectedToggleGroup(
                            options = listOf(
                                stringResource(R.string.settings_dax_strategy_systemless),
                                stringResource(R.string.settings_dax_strategy_sqlite),
                            ),
                            selectedIndex = if (dax.persistenceStrategy == PersistenceStrategy.SYSTEMLESS_MODULE) 0 else 1,
                            onSelected = { idx ->
                                dax.updatePersistenceStrategy(
                                    if (idx == 0) PersistenceStrategy.SYSTEMLESS_MODULE else PersistenceStrategy.DIRECT_SQLITE_SYNC,
                                )
                            },
                            height = 40.dp,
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
                    ExpressiveSegmentedItem(position = SegmentedPosition.LAST) {
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_dax_unused_profiles),
                            subtitle = stringResource(R.string.settings_dax_unused_profiles_desc),
                            checked = dax.showUnusedProfiles,
                            onCheckedChange = { dax.updateShowUnusedProfiles(it) },
                        )
                    }
                }
                }
            }

            // 5. System Profile JSON Backup / Portability
            item(key = "profile_io") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

            // 6. Recovery Center & About (Segmented Group)
            item(key = "more") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(title = stringResource(R.string.settings_more_title))
                ExpressiveSegmentedColumn {
                    ExpressiveSegmentedItem(position = SegmentedPosition.FIRST, onClick = onOpenRecoveryCenter) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                ExpressiveShapeBadge(
                                    icon = AppIcons.Shield,
                                    kind = ExpressiveShapeKind.FLOWER,
                                    containerColor = palette.okContainer,
                                    contentColor = palette.ok,
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.recovery_center_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.overview_backup_summary,
                                            uiState.publicBackupStatus.stockFileCount,
                                            uiState.history.size,
                                        ),
                                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    ExpressiveSegmentedItem(position = SegmentedPosition.LAST, onClick = onOpenAbout) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                ExpressiveShapeBadge(
                                    icon = AppIcons.Info,
                                    kind = ExpressiveShapeKind.COOKIE_7,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.about_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "NLSound ${BuildConfig.VERSION_NAME} · DaxTune GPL-3.0",
                                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            StatusPill(
                                text = "v${BuildConfig.VERSION_NAME}",
                                color = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                mono = true,
                            )
                        }
                    }
                }

                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemePresetPreviewCard(
    preset: AppThemePreset,
    selected: Boolean,
    isDark: Boolean,
    isOled: Boolean,
    onSelect: () -> Unit,
) {
    val context = LocalContext.current
    val preview = remember(preset, isDark, isOled) {
        previewColorsFor(preset = preset, isDark = isDark, isOled = isOled, context = context)
    }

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

    val borderColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "themeCardBorder",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.5.dp else 0.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "themeCardBorderW",
    )
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.0f else 0.97f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "themeCardScale",
    )

    Card(
        onClick = onSelect,
        modifier = Modifier
            .width(142.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f) else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = if (borderWidth > 0.dp) BorderStroke(borderWidth, borderColor) else null,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Live Mini-UI Mockup
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(preview.background)
                    .padding(8.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Mini Top Bar + Title
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(preview.onSurface.copy(alpha = 0.78f)),
                        )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(preview.primary),
                        )
                    }

                    // Mini Hero Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(preview.primaryContainer)
                            .padding(horizontal = 7.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(36.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(preview.primary),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(preview.onSurface.copy(alpha = 0.45f)),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .height(10.dp)
                                    .clip(CircleShape)
                                    .background(preview.primary),
                            )
                        }
                    }

                    // Mini Bento / Segmented Pair
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(20.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(preview.surface),
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 5.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(preview.secondary),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(20.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(preview.surface),
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 5.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(preview.tertiary),
                            )
                        }
                    }

                    // Mini Floating Pill Nav Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(CircleShape)
                            .background(preview.surfaceHigh)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(26.dp)
                                    .height(8.dp)
                                    .clip(CircleShape)
                                    .background(preview.primary),
                            )
                            repeat(4) {
                                Box(
                                    modifier = Modifier
                                        .size(4.5.dp)
                                        .clip(CircleShape)
                                        .background(preview.onSurface.copy(alpha = 0.35f)),
                                )
                            }
                        }
                    }
                }

                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(22.dp)
                            .clip(expressivePolygonShape(ExpressiveShapeKind.COOKIE_7))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(subtitleRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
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
                fontWeight = FontWeight.SemiBold,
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
