package com.nlsound.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppAdaptiveDialog
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.ThemeStudioCard
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.SettingsActionRow
import com.nlsound.app.ui.components.expressive.SettingsGroupCard
import com.nlsound.app.ui.components.expressive.SettingsGroupDivider
import com.nlsound.app.ui.components.expressive.SettingsSwitchRow
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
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
    val subtitleRes: Int,
)

@Composable
fun SettingsScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePreset: (AppThemePreset) -> Unit,
    onSetHapticsEnabled: (Boolean) -> Unit,
    onSetExpertMode: (Boolean) -> Unit,
    onSetDetailedMode: (Boolean) -> Unit,
    onSetIntegrityNotifications: (Boolean) -> Unit,
    onSetTelemetryEnabled: (Boolean) -> Unit = {},
    onBuildTelemetryPreviewJson: () -> String = { "" },
    onSetLanguageTag: (String) -> Unit,
    onOpenAbout: () -> Unit,
    onOpenOnboarding: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val haptics = rememberAppHaptics()
    var showExpertConfirmDialog by remember { mutableStateOf(false) }
    var showLanguageMenu by remember { mutableStateOf(false) }
    var telemetryPreviewJson by remember { mutableStateOf<String?>(null) }

    val languageChoices = remember {
        listOf(
            LanguageChoice("ru", "Русский", R.string.lang_subtitle_ru),
            LanguageChoice("en", "English", R.string.lang_subtitle_en),
            LanguageChoice("zh-CN", "中文", R.string.lang_subtitle_zh),
        )
    }
    val selectedLanguage = languageChoices.firstOrNull {
        it.tag.equals(uiState.languageTag, ignoreCase = true)
    } ?: languageChoices[1]

    telemetryPreviewJson?.let { json ->
        com.nlsound.app.ui.components.TelemetryJsonPreviewSheet(
            jsonText = json,
            onDismiss = { telemetryPreviewJson = null },
        )
    }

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
    @OptIn(ExperimentalMaterial3Api::class)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    @OptIn(ExperimentalMaterial3Api::class)
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = cs.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.nav_settings),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {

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
                        // Interface language row with dropdown menu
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
                                        ExpressiveExpandChevron(
                                            expanded = showLanguageMenu,
                                            tint = ext.secondaryText,
                                            size = 18.dp,
                                        )
                                    }
                                },
                                onClick = { showLanguageMenu = true },
                            )
                            DropdownMenu(
                                expanded = showLanguageMenu,
                                onDismissRequest = { showLanguageMenu = false },
                                shape = MaterialTheme.shapes.large,
                                containerColor = cs.surfaceContainerHigh,
                            ) {
                                languageChoices.forEach { choice ->
                                    val isCurrent = choice.tag == selectedLanguage.tag
                                    DropdownMenuItem(
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(
                                                    text = choice.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (isCurrent) cs.primary else cs.onSurface,
                                                )
                                                Text(
                                                    text = stringResource(choice.subtitleRes),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ext.secondaryText,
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
                            title = stringResource(R.string.settings_predictive_back_full_screen_swipe),
                            subtitle = stringResource(R.string.settings_predictive_back_full_screen_swipe_desc),
                            checked = dax.predictiveBackFullScreenSwipe,
                            onCheckedChange = dax::updatePredictiveBackFullScreenSwipe,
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

            // 3. Safety & Advanced Features
            item(key = "safety") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSectionTitle(title = stringResource(R.string.settings_safety_title))
                    SettingsGroupCard {
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_detailed_mode_title),
                            subtitle = stringResource(R.string.settings_detailed_mode_desc),
                            checked = uiState.detailedMode,
                            onCheckedChange = onSetDetailedMode,
                        )
                        SettingsGroupDivider()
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
                        SettingsGroupDivider()
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_telemetry_title),
                            subtitle = stringResource(R.string.settings_telemetry_desc),
                            checked = uiState.telemetryEnabled,
                            onCheckedChange = onSetTelemetryEnabled,
                            onRowClick = { telemetryPreviewJson = onBuildTelemetryPreviewJson() },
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
                        }
                    }
                }
            }

            // 5. Setup Wizard & About
            item(key = "more") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSectionTitle(title = stringResource(R.string.settings_more_title))
                    SettingsGroupCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable {
                                    haptics.click()
                                    onOpenOnboarding()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(expressiveBrandMonogramShape())
                                    .background(cs.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Sparkle,
                                    contentDescription = null,
                                    tint = cs.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_onboarding_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(R.string.settings_onboarding_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.secondaryText,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = ext.secondaryText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        SettingsGroupDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable {
                                    haptics.click()
                                    onOpenAbout()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(expressiveBrandMonogramShape())
                                    .background(cs.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                NLMonogramLogo(
                                    size = 24.dp,
                                    showBadgeBackground = false,
                                    monogramColor = cs.onPrimaryContainer,
                                    accentColor = cs.primary,
                                )
                            }
                            Text(
                                text = stringResource(R.string.about_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = ext.secondaryText,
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
