package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.GroupDivider
import com.nlsound.app.ui.components.GroupedSection
import com.nlsound.app.ui.components.OptionSelectRow
import com.nlsound.app.ui.components.ScreenHeader
import com.nlsound.app.ui.components.SectionLabel
import com.nlsound.app.ui.components.SettingValueRow
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.theme.RefreshRateMode
import com.nlsound.app.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: AppUiState,
    historyCount: Int,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetRefreshRateMode: (RefreshRateMode) -> Unit,
    onSetLanguage: (String) -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onSyncProfiles: () -> Unit,
    onOpenHistory: () -> Unit,
    onFullStockRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showThemeSheet by remember { mutableStateOf(false) }
    var showRefreshSheet by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showStockConfirm by remember { mutableStateOf(false) }

    val themeLabel = when (state.themeMode) {
        ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
        ThemeMode.LIGHT -> stringResource(R.string.theme_light)
        ThemeMode.DARK -> stringResource(R.string.theme_dark)
        ThemeMode.OLED -> stringResource(R.string.theme_oled)
    }

    val refreshRateLabel = when (state.refreshRateMode) {
        RefreshRateMode.MAX_HIGH -> stringResource(R.string.refresh_rate_max, state.maxDisplayRefreshHz)
        RefreshRateMode.SYSTEM -> stringResource(R.string.refresh_rate_system)
    }

    val languageLabel = when (state.appLanguageTag) {
        "ru" -> stringResource(R.string.lang_ru)
        "en" -> stringResource(R.string.lang_en)
        else -> stringResource(R.string.lang_system)
    }

    val backupStatus = state.backupStatus
    val backupSub = if (backupStatus.stockFileCount == 0 && backupStatus.snapshotCount == 0) {
        "${stringResource(R.string.backup_status_empty)} · ${backupStatus.displayRootPath}"
    } else {
        "${stringResource(R.string.backup_status_summary, backupStatus.stockFileCount, backupStatus.snapshotCount)} · ${backupStatus.displayRootPath}"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(title = stringResource(R.string.nav_settings))
        }

        // Appearance, Refresh Rate & Language
        item {
            SectionLabel(title = stringResource(R.string.settings_appearance_lang))
            GroupedSection {
                SettingValueRow(
                    title = stringResource(R.string.settings_theme_mode),
                    value = themeLabel,
                    onClick = { showThemeSheet = true },
                )
                GroupDivider()
                SettingValueRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    subtitle = stringResource(R.string.settings_monet_sub),
                    value = stringResource(if (state.useDynamicColor) R.string.settings_on else R.string.settings_off),
                    valueTone = if (state.useDynamicColor) StatusTone.ACCENT else StatusTone.NEUTRAL,
                    showChevron = false,
                    onClick = { onSetDynamicColor(!state.useDynamicColor) },
                )
                GroupDivider()
                SettingValueRow(
                    title = stringResource(R.string.settings_refresh_rate),
                    value = refreshRateLabel,
                    valueTone = if (state.refreshRateMode == RefreshRateMode.MAX_HIGH) StatusTone.ACCENT else StatusTone.NEUTRAL,
                    onClick = { showRefreshSheet = true },
                )
                GroupDivider()
                SettingValueRow(
                    title = stringResource(R.string.settings_language),
                    value = languageLabel,
                    onClick = { showLanguageSheet = true },
                )
            }
        }

        // Profiles & GitHub Sync
        item {
            SectionLabel(title = stringResource(R.string.profiles_section))
            GroupedSection {
                SettingValueRow(
                    title = stringResource(R.string.profile_export),
                    leadingIcon = AppIcons.Upload,
                    onClick = onExportJson,
                )
                GroupDivider(insetStart = 48.dp)
                SettingValueRow(
                    title = stringResource(R.string.profile_import),
                    leadingIcon = AppIcons.Download,
                    onClick = onImportJson,
                )
                GroupDivider(insetStart = 48.dp)
                SettingValueRow(
                    title = stringResource(R.string.settings_sync_profiles),
                    subtitle = stringResource(R.string.settings_sync_sub),
                    leadingIcon = AppIcons.Refresh,
                    onClick = onSyncProfiles,
                )
            }
        }

        // Backups, History & Full Stock Recovery
        item {
            SectionLabel(title = stringResource(R.string.settings_system_section))
            GroupedSection {
                SettingValueRow(
                    title = stringResource(R.string.backup_status_row_title),
                    subtitle = backupSub,
                    leadingIcon = AppIcons.Shield,
                    value = if (backupStatus.stockFileCount > 0) backupStatus.stockFileCount.toString() else null,
                    valueTone = if (backupStatus.stockFileCount > 0) StatusTone.OK else StatusTone.NEUTRAL,
                    monoValue = true,
                    showChevron = false,
                )
                GroupDivider(insetStart = 48.dp)
                SettingValueRow(
                    title = stringResource(R.string.nav_history),
                    subtitle = if (historyCount > 0) {
                        stringResource(R.string.overview_history_count, historyCount)
                    } else {
                        stringResource(R.string.overview_history_empty)
                    },
                    leadingIcon = AppIcons.History,
                    value = if (historyCount > 0) historyCount.toString() else null,
                    monoValue = true,
                    onClick = onOpenHistory,
                )
                GroupDivider(insetStart = 48.dp)
                SettingValueRow(
                    title = stringResource(R.string.history_full_restore),
                    leadingIcon = AppIcons.Warning,
                    titleColor = MaterialTheme.colorScheme.error,
                    enabled = !state.isApplying && !state.rootEnv.isDemoMode,
                    showChevron = false,
                    onClick = { showStockConfirm = true },
                )
            }
        }
    }

    if (showThemeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val modes = listOf(
            ThemeMode.SYSTEM to stringResource(R.string.theme_system),
            ThemeMode.LIGHT to stringResource(R.string.theme_light),
            ThemeMode.DARK to stringResource(R.string.theme_dark),
            ThemeMode.OLED to stringResource(R.string.theme_oled),
        )
        ModalBottomSheet(
            onDismissRequest = { showThemeSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_theme_mode),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(14.dp))
                GroupedSection {
                    modes.forEachIndexed { idx, (mode, label) ->
                        OptionSelectRow(
                            label = label,
                            selected = state.themeMode == mode,
                            onClick = {
                                onSetThemeMode(mode)
                                showThemeSheet = false
                            },
                        )
                        if (idx < modes.lastIndex) GroupDivider()
                    }
                }
            }
        }
    }

    if (showRefreshSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showRefreshSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_refresh_rate),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(14.dp))
                GroupedSection {
                    OptionSelectRow(
                        label = stringResource(R.string.refresh_rate_max, state.maxDisplayRefreshHz),
                        subtitle = stringResource(R.string.refresh_rate_max_sub),
                        selected = state.refreshRateMode == RefreshRateMode.MAX_HIGH,
                        onClick = {
                            onSetRefreshRateMode(RefreshRateMode.MAX_HIGH)
                            showRefreshSheet = false
                        },
                    )
                    GroupDivider()
                    OptionSelectRow(
                        label = stringResource(R.string.refresh_rate_system),
                        subtitle = stringResource(R.string.refresh_rate_system_sub),
                        selected = state.refreshRateMode == RefreshRateMode.SYSTEM,
                        onClick = {
                            onSetRefreshRateMode(RefreshRateMode.SYSTEM)
                            showRefreshSheet = false
                        },
                    )
                }
            }
        }
    }

    if (showLanguageSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val langs = listOf(
            "" to stringResource(R.string.lang_system),
            "ru" to stringResource(R.string.lang_ru),
            "en" to stringResource(R.string.lang_en),
        )
        ModalBottomSheet(
            onDismissRequest = { showLanguageSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_language),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(14.dp))
                GroupedSection {
                    langs.forEachIndexed { idx, (tag, label) ->
                        OptionSelectRow(
                            label = label,
                            selected = state.appLanguageTag == tag,
                            onClick = {
                                onSetLanguage(tag)
                                showLanguageSheet = false
                            },
                        )
                        if (idx < langs.lastIndex) GroupDivider()
                    }
                }
            }
        }
    }

    if (showStockConfirm) {
        AlertDialog(
            onDismissRequest = { showStockConfirm = false },
            title = { Text(stringResource(R.string.history_full_restore_confirm_title)) },
            text = { Text(stringResource(R.string.history_full_restore_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStockConfirm = false
                        onFullStockRestore()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showStockConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
