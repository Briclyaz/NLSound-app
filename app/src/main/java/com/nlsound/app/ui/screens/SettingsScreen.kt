package com.nlsound.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.ThemeStudioCard
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.SettingsActionRow
import com.nlsound.app.ui.components.expressive.SettingsGroupCard
import com.nlsound.app.ui.components.expressive.SettingsGroupDivider
import com.nlsound.app.ui.components.expressive.SettingsSwitchRow
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.expressiveBrandMonogramShape
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.PredictiveBackStyle
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.app.ui.theme.extendedColors

private data class LanguageChoice(
    val tag: String,
    val label: String,
    val badge: String,
)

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
    onOpenOnboarding: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val haptics = rememberAppHaptics()
    var showExpertConfirmDialog by remember { mutableStateOf(false) }
    var showLanguageMenu by remember { mutableStateOf(false) }

    val languageChoices = remember {
        listOf(
            LanguageChoice("ru", "Русский", "RU"),
            LanguageChoice("en", "English", "EN"),
            LanguageChoice("zh-CN", "中文", "ZH"),
        )
    }
    val selectedLanguage = languageChoices.firstOrNull {
        it.tag.equals(uiState.languageTag, ignoreCase = true)
    } ?: languageChoices[1]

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

    val showDolbySettings = dax.isDolbyPresentOnDevice || uiState.diagnostics.audioFlinger.hasDolbyEffect

    AdaptiveContentContainer {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            item(key = "settings_header") {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }

            // 1. Theme Studio Section
            item(key = "theme_studio") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSectionTitle(title = stringResource(R.string.settings_theme_studio_title))
                    ThemeStudioCard(
                        themeMode = uiState.themeMode,
                        themePreset = uiState.themePreset,
                        onSetThemeMode = onSetThemeMode,
                        onSetThemePreset = onSetThemePreset,
                    )
                }
            }

            // 2. Display, Language, Haptics & Motion Group
            item(key = "display_and_feedback") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSectionTitle(title = stringResource(R.string.settings_appearance_title))
                    SettingsGroupCard {
                        // Interface language row with compact RU/EN/ZH badge & dropdown menu
                        Box(modifier = Modifier.fillMaxWidth()) {
                            SettingsActionRow(
                                title = stringResource(R.string.settings_language_label),
                                leadingIcon = AppIcons.Language,
                                trailing = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = selectedLanguage.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.secondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        StatusBadge(
                                            text = selectedLanguage.badge,
                                            tone = BadgeTone.PRIMARY,
                                            mono = true,
                                        )
                                    }
                                },
                                onClick = { showLanguageMenu = true },
                            )
                            DropdownMenu(
                                expanded = showLanguageMenu,
                                onDismissRequest = { showLanguageMenu = false },
                                shape = RoundedCornerShape(18.dp),
                                containerColor = cs.surfaceContainerHigh,
                            ) {
                                languageChoices.forEach { choice ->
                                    val isCurrent = choice.tag == selectedLanguage.tag
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    text = choice.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (isCurrent) cs.primary else cs.onSurface,
                                                )
                                                StatusBadge(
                                                    text = choice.badge,
                                                    tone = if (isCurrent) BadgeTone.PRIMARY else BadgeTone.NEUTRAL,
                                                    mono = true,
                                                )
                                            }
                                        },
                                        trailingIcon = if (isCurrent) {
                                            {
                                                Icon(
                                                    imageVector = AppIcons.Check,
                                                    contentDescription = null,
                                                    tint = cs.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            showLanguageMenu = false
                                            if (!isCurrent) {
                                                haptics.click()
                                                onSetLanguageTag(choice.tag)
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        SettingsGroupDivider()

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_haptics_title),
                            subtitle = stringResource(R.string.settings_haptics_desc),
                            checked = uiState.hapticsEnabled,
                            onCheckedChange = onSetHapticsEnabled,
                        )

                        SettingsGroupDivider()

                        // Animation style (ColorOS | Material 3)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_predictive_back_style),
                                style = MaterialTheme.typography.bodyLarge,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            SegmentedPillBar(
                                options = listOf(
                                    stringResource(R.string.predictive_back_style_coloros),
                                    stringResource(R.string.predictive_back_style_material3),
                                ),
                                selectedIndex = if (dax.predictiveBackStyle == PredictiveBackStyle.MATERIAL_3) 1 else 0,
                                onSelected = { idx ->
                                    dax.updatePredictiveBackStyle(
                                        if (idx == 1) PredictiveBackStyle.MATERIAL_3 else PredictiveBackStyle.COLOR_OS,
                                    )
                                },
                                height = 38.dp,
                            )
                        }

                        SettingsGroupDivider()

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_predictive_back_scrim),
                            subtitle = stringResource(R.string.settings_predictive_back_scrim_desc),
                            checked = dax.predictiveBackScrim,
                            onCheckedChange = dax::updatePredictiveBackScrim,
                        )

                        SettingsGroupDivider()

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_predictive_back_full_screen_swipe),
                            subtitle = stringResource(R.string.settings_predictive_back_full_screen_swipe_desc),
                            checked = dax.predictiveBackFullScreenSwipe,
                            onCheckedChange = dax::updatePredictiveBackFullScreenSwipe,
                        )
                    }
                }
            }

            // 3. Safety & Advanced Features
            item(key = "safety") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSectionTitle(title = stringResource(R.string.settings_safety_title))
                    SettingsGroupCard {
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
                        SettingsGroupDivider()
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_integrity_notif_title),
                            subtitle = stringResource(R.string.settings_integrity_notif_desc),
                            checked = uiState.integrityNotificationsEnabled,
                            onCheckedChange = onSetIntegrityNotifications,
                        )
                    }
                }
            }

            // 4. Dolby Atmos Engine Switches (6 toggles)
            if (showDolbySettings) {
                item(key = "dolby_engine") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsSectionTitle(title = stringResource(R.string.settings_dolby_title))
                        SettingsGroupCard {
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_dax_live_preview),
                                subtitle = stringResource(R.string.settings_dax_live_preview_desc),
                                checked = dax.livePreviewEnabled,
                                onCheckedChange = { dax.updateLivePreview(it) },
                            )
                            SettingsGroupDivider()
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_dax_auto_persist),
                                subtitle = stringResource(R.string.settings_dax_auto_persist_desc),
                                checked = dax.autoPersistEnabled,
                                onCheckedChange = { dax.updateAutoPersist(it) },
                            )
                            SettingsGroupDivider()
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_dax_autofollow),
                                subtitle = stringResource(R.string.settings_dax_autofollow_desc),
                                checked = dax.autoFollowRoute,
                                onCheckedChange = { dax.updateAutoFollowRoute(it) },
                            )
                            SettingsGroupDivider()
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_dax_sync_profile),
                                subtitle = stringResource(R.string.settings_dax_sync_profile_desc),
                                checked = dax.syncSystemProfile,
                                onCheckedChange = { dax.updateSyncSystemProfile(it) },
                            )
                            SettingsGroupDivider()
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_dax_unused_profiles),
                                subtitle = stringResource(R.string.settings_dax_unused_profiles_desc),
                                checked = dax.showUnusedProfiles,
                                onCheckedChange = { dax.updateShowUnusedProfiles(it) },
                            )
                            SettingsGroupDivider()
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

            // 5. System Profile Portability (JSON Export / Import)
            item(key = "profile_io") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSectionTitle(title = stringResource(R.string.settings_profiles_title))
                    ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.settings_profiles_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.secondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val exportInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    haptics.click()
                                    onExportSystemProfile()
                                },
                                interactionSource = exportInteraction,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, ext.cardBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = cs.surfaceContainer,
                                    contentColor = cs.onSurface,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .expressivePressScale(exportInteraction),
                            ) {
                                Icon(AppIcons.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_export),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val importInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    haptics.click()
                                    onImportSystemProfile()
                                },
                                interactionSource = importInteraction,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, ext.cardBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = cs.surfaceContainer,
                                    contentColor = cs.onSurface,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .expressivePressScale(importInteraction),
                            ) {
                                Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_import),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 6. Setup Wizard & About
            item(key = "more") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSectionTitle(title = stringResource(R.string.settings_more_title))
                    SettingsGroupCard {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_onboarding_title),
                            subtitle = stringResource(R.string.settings_onboarding_subtitle),
                            leadingIcon = AppIcons.Sparkle,
                            showChevron = true,
                            onClick = onOpenOnboarding,
                        )
                        SettingsGroupDivider()
                        SettingsActionRow(
                            title = stringResource(R.string.about_title),
                            subtitle = stringResource(R.string.settings_about_subtitle),
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusBadge(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        tone = BadgeTone.PRIMARY,
                                        mono = true,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(expressiveBrandMonogramShape())
                                            .background(cs.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        NLMonogramLogo(
                                            size = 20.dp,
                                            showBadgeBackground = false,
                                            monogramColor = cs.onPrimaryContainer,
                                            accentColor = cs.primary,
                                        )
                                    }
                                }
                            },
                            showChevron = true,
                            onClick = onOpenAbout,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.extendedColors.secondaryText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}
