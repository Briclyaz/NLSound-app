package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.BuildConfig
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.RefreshRateMode
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.PersistenceStrategy

@Composable
fun SettingsScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    maxRefreshRateHz: Int,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetRefreshRateMode: (RefreshRateMode) -> Unit,
    onSetHapticsEnabled: (Boolean) -> Unit,
    onSetExpertMode: (Boolean) -> Unit,
    onSetLanguageTag: (String) -> Unit,
    onExportSystemProfile: () -> Unit,
    onImportSystemProfile: () -> Unit,
    onOpenRecoveryCenter: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    var showExpertConfirmDialog by remember { mutableStateOf(false) }

    if (showExpertConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showExpertConfirmDialog = false },
            icon = { Icon(AppIcons.Warning, contentDescription = null, tint = palette.warn) },
            title = { Text(stringResource(R.string.settings_expert_dialog_title)) },
            text = { Text(stringResource(R.string.settings_expert_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.toggle(true)
                        showExpertConfirmDialog = false
                        onSetExpertMode(true)
                    },
                ) {
                    Text(stringResource(R.string.settings_expert_enable), color = palette.warn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExpertConfirmDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    AdaptiveContentContainer {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Appearance & Display
            SectionHeader(
                title = stringResource(R.string.settings_appearance_title),
                subtitle = stringResource(R.string.settings_appearance_subtitle),
            )
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.settings_theme_label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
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

                Spacer(Modifier.height(14.dp))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_monet_title),
                    subtitle = stringResource(R.string.settings_monet_desc),
                    checked = uiState.useDynamicColor,
                    onCheckedChange = {
                        haptics.toggle(it)
                        onSetDynamicColor(it)
                    },
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text(
                    text = stringResource(R.string.settings_refresh_rate_label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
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

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text(
                    text = stringResource(R.string.settings_language_label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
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

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_haptics_title),
                    subtitle = stringResource(R.string.settings_haptics_desc),
                    checked = uiState.hapticsEnabled,
                    onCheckedChange = {
                        if (it) haptics.toggle(true)
                        onSetHapticsEnabled(it)
                    },
                )
            }

            // 2. Unified Safety & Expert Mode
            SectionHeader(
                title = stringResource(R.string.settings_safety_title),
                subtitle = stringResource(R.string.settings_safety_subtitle),
            )
            BentoCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = if (uiState.expertMode) palette.warnContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerLow,
                borderColor = if (uiState.expertMode) palette.warn.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_expert_title),
                    subtitle = stringResource(R.string.settings_expert_desc),
                    checked = uiState.expertMode,
                    onCheckedChange = { next ->
                        if (next) {
                            showExpertConfirmDialog = true
                        } else {
                            haptics.toggle(false)
                            onSetExpertMode(false)
                        }
                    },
                )
            }

            // 3. Dolby Atmos Engine Behavior
            SectionHeader(
                title = stringResource(R.string.settings_dolby_title),
                subtitle = stringResource(R.string.settings_dolby_subtitle),
            )
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_dax_live_preview),
                    subtitle = stringResource(R.string.settings_dax_live_preview_desc),
                    checked = dax.livePreviewEnabled,
                    onCheckedChange = {
                        haptics.toggle(it)
                        dax.updateLivePreview(it)
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_dax_auto_persist),
                    subtitle = stringResource(R.string.settings_dax_auto_persist_desc),
                    checked = dax.autoPersistEnabled,
                    onCheckedChange = {
                        haptics.toggle(it)
                        dax.updateAutoPersist(it)
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Text(
                    text = stringResource(R.string.settings_dax_strategy_label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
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
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_dax_autofollow),
                    subtitle = stringResource(R.string.settings_dax_autofollow_desc),
                    checked = dax.autoFollowRoute,
                    onCheckedChange = {
                        haptics.toggle(it)
                        dax.updateAutoFollowRoute(it)
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_dax_sync_profile),
                    subtitle = stringResource(R.string.settings_dax_sync_profile_desc),
                    checked = dax.syncSystemProfile,
                    onCheckedChange = {
                        haptics.toggle(it)
                        dax.updateSyncSystemProfile(it)
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_dax_unused_profiles),
                    subtitle = stringResource(R.string.settings_dax_unused_profiles_desc),
                    checked = dax.showUnusedProfiles,
                    onCheckedChange = {
                        haptics.toggle(it)
                        dax.updateShowUnusedProfiles(it)
                    },
                )
            }

            // 4. System Profile JSON Backup / Portability
            SectionHeader(
                title = stringResource(R.string.settings_profiles_title),
                subtitle = stringResource(R.string.settings_profiles_subtitle),
            )
            BentoCard(modifier = Modifier.fillMaxWidth()) {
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

            // 5. Recovery Center & About Navigation Cards
            SectionHeader(title = stringResource(R.string.settings_more_title))
            BentoCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenRecoveryCenter) {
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
                        Icon(AppIcons.Shield, contentDescription = null, tint = palette.ok, modifier = Modifier.size(24.dp))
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

            BentoCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenAbout) {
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
                        Icon(AppIcons.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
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

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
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
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
