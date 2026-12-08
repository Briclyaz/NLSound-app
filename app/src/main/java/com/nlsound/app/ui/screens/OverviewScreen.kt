package com.nlsound.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.engine.PresetId
import com.nlsound.app.core.hardware.RomFamily
import com.nlsound.app.core.rollback.AuditTransactionDetail
import com.nlsound.app.core.root.CompanionModuleStatus
import com.nlsound.app.core.root.RootManagerType
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoTile
import com.nlsound.app.ui.components.FlatSectionCard
import com.nlsound.app.ui.components.NoticeBannerCard
import com.nlsound.app.ui.components.ScreenTitleHeader
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.theme.BentoNumberStyle
import com.nlsound.app.ui.theme.MonoTextStyle

@Composable
fun OverviewScreen(
    state: AppUiState,
    history: List<AuditTransactionDetail>,
    onRescan: () -> Unit,
    onReboot: () -> Unit,
    onDismissWatchdog: () -> Unit,
    onImportLegacy: () -> Unit,
    onDisableLegacy: () -> Unit,
    onSelectPreset: (PresetId, String) -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showRebootConfirm by remember { mutableStateOf(false) }

    val hw = state.hardware
    val env = state.rootEnv

    val deviceSubtitle = buildString {
        if (hw.manufacturer.isNotBlank()) append("${hw.manufacturer} ")
        if (hw.model.isNotBlank()) append(hw.model) else append(hw.deviceCodename)
        append(" · ${hw.deviceCodename}")
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitleHeader(
                title = stringResource(R.string.nav_overview),
                subtitle = deviceSubtitle,
                trailing = {
                    FilledTonalIconButton(
                        onClick = onRescan,
                        enabled = !state.isScanning,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                    ) {
                        Icon(
                            imageVector = AppIcons.Refresh,
                            contentDescription = stringResource(R.string.overview_rescan),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )
        }

        if (env.isDemoMode) {
            item {
                NoticeBannerCard(
                    title = "Preview",
                    body = stringResource(R.string.demo_mode_banner),
                    tone = StatusTone.WARN,
                )
            }
        }

        if (env.watchdogReport != null) {
            item {
                NoticeBannerCard(
                    title = stringResource(R.string.watchdog_title),
                    body = stringResource(R.string.watchdog_body, env.watchdogReport),
                    tone = StatusTone.ERROR,
                    primaryLabel = stringResource(R.string.watchdog_dismiss),
                    onPrimaryClick = onDismissWatchdog,
                )
            }
        }

        if (state.needsRebootBanner) {
            item {
                NoticeBannerCard(
                    title = stringResource(R.string.reboot_required_title),
                    body = stringResource(R.string.reboot_required_body),
                    tone = StatusTone.WARN,
                    primaryLabel = stringResource(R.string.reboot_now),
                    onPrimaryClick = { showRebootConfirm = true },
                )
            }
        }

        if (env.legacyModuleEnabled) {
            item {
                NoticeBannerCard(
                    title = stringResource(R.string.legacy_module_title),
                    body = stringResource(R.string.legacy_module_body),
                    tone = StatusTone.WARN,
                    primaryLabel = if (env.legacySettingsPath != null) {
                        stringResource(R.string.legacy_import_and_disable)
                    } else {
                        stringResource(R.string.legacy_disable_only)
                    },
                    onPrimaryClick = {
                        if (env.legacySettingsPath != null) onImportLegacy() else onDisableLegacy()
                    },
                    secondaryLabel = if (env.legacySettingsPath != null) {
                        stringResource(R.string.legacy_disable_only)
                    } else null,
                    onSecondaryClick = if (env.legacySettingsPath != null) onDisableLegacy else null,
                )
            }
        }

        // Hero Module & Root Status Card
        item {
            val isEngineActive = env.companionStatus == CompanionModuleStatus.ACTIVE && state.appliedConfig.activeCount > 0
            val heroBg = if (isEngineActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val heroFg = if (isEngineActive) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }

            val rootLabel = when (env.managerType) {
                RootManagerType.MAGISK -> "Magisk ${env.managerVersion}"
                RootManagerType.KERNELSU -> "KernelSU ${env.managerVersion}"
                RootManagerType.KERNELSU_NEXT -> "KernelSU-Next ${env.managerVersion}"
                RootManagerType.APATCH -> "APatch ${env.managerVersion}"
                RootManagerType.UNKNOWN_SU -> env.managerVersion.ifBlank { "su" }
                RootManagerType.NONE -> "Preview (no root)"
            }.trim()

            val (statusText, statusTone) = when (env.companionStatus) {
                CompanionModuleStatus.ACTIVE -> stringResource(R.string.overview_module_active) to StatusTone.OK
                CompanionModuleStatus.DISABLED -> stringResource(R.string.overview_module_disabled) to StatusTone.WARN
                CompanionModuleStatus.WATCHDOG_DISABLED -> stringResource(R.string.watchdog_title) to StatusTone.ERROR
                CompanionModuleStatus.NOT_INSTALLED -> stringResource(R.string.overview_module_not_installed) to StatusTone.NEUTRAL
            }

            FlatSectionCard(containerColor = heroBg, cornerRadius = 26.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        StatusPill(statusText, statusTone)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = rootLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = heroFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "nlsound_engine",
                            style = MonoTextStyle,
                            color = heroFg.copy(alpha = 0.72f),
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = state.appliedConfig.activeCount.toString(),
                            style = BentoNumberStyle,
                            color = heroFg,
                        )
                        Text(
                            text = stringResource(R.string.overview_active_tile),
                            style = MaterialTheme.typography.labelSmall,
                            color = heroFg.copy(alpha = 0.78f),
                        )
                    }
                }
            }
        }

        // 2x2 Bento Hardware Grid
        item {
            SectionHeader(title = stringResource(R.string.overview_device_section))
            val codecLabel = hw.codecChip?.chipModel ?: stringResource(R.string.overview_codec_soc)
            val codecVendor = hw.codecChip?.vendorName ?: hw.socPlatform.ifBlank { "SoC" }

            val ampLabel = hw.ampChip?.chipModel ?: stringResource(R.string.overview_amp_none)
            val ampVendor = hw.ampChip?.vendorName ?: "Standard"

            val romLabel = when (hw.romFamily) {
                RomFamily.OPLUS_BBK -> "OPLUS / BBK"
                RomFamily.XIAOMI_HYPEROS -> "HyperOS / MIUI"
                RomFamily.SAMSUNG_ONEUI -> "One UI"
                RomFamily.GOOGLE_PIXEL -> "Pixel"
                RomFamily.AOSP_GENERIC -> "AOSP"
            }
            val socCaption = buildString {
                append(hw.socPlatform.ifBlank { hw.hardware.ifBlank { "-" } })
                if (hw.androidRelease.isNotBlank()) append(" · Android ${hw.androidRelease}")
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BentoTile(
                        label = stringResource(R.string.overview_codec),
                        value = codecLabel,
                        caption = codecVendor,
                        monoValue = hw.codecChip != null,
                        modifier = Modifier.weight(1f),
                    )
                    BentoTile(
                        label = stringResource(R.string.overview_amp),
                        value = ampLabel,
                        caption = ampVendor,
                        monoValue = hw.ampChip != null,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BentoTile(
                        label = stringResource(R.string.overview_rom),
                        value = romLabel,
                        caption = socCaption,
                        modifier = Modifier.weight(1.35f),
                    )
                    BentoTile(
                        label = stringResource(R.string.overview_configs_tile),
                        value = hw.inventory.totalDiscoveredFiles.toString(),
                        caption = hw.matchedTinymixProfileId ?: "generic",
                        largeValue = true,
                        modifier = Modifier.weight(0.95f),
                    )
                }
            }
        }

        // Direct History & Rollback Bento Card
        item {
            val lastTx = history.firstOrNull()
            FlatSectionCard(cornerRadius = 22.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenHistory)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.overview_history_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (lastTx != null) {
                                "${stringResource(R.string.overview_history_count, history.size)} · ${lastTx.summary}"
                            } else {
                                stringResource(R.string.overview_history_empty)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Curated Ready-Made Sets
        item {
            SectionHeader(title = stringResource(R.string.presets_section))
            FlatSectionCard(cornerRadius = 22.dp) {
                Column {
                    val presets = listOf(
                        Triple(PresetId.BASIC, stringResource(R.string.preset_basic_title), stringResource(R.string.preset_basic_desc)),
                        Triple(PresetId.NO_DSP, stringResource(R.string.preset_no_dsp_title), stringResource(R.string.preset_no_dsp_desc)),
                        Triple(PresetId.HIGHER_VOLUME, stringResource(R.string.preset_louder_title), stringResource(R.string.preset_louder_desc)),
                        Triple(PresetId.BT_AND_DIRECT, stringResource(R.string.preset_bt_direct_title), stringResource(R.string.preset_bt_direct_desc)),
                        Triple(PresetId.STOCK, stringResource(R.string.preset_stock_title), stringResource(R.string.preset_stock_desc)),
                    )
                    presets.forEachIndexed { idx, (id, title, desc) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectPreset(id, title) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (idx < presets.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRebootConfirm) {
        AlertDialog(
            onDismissRequest = { showRebootConfirm = false },
            title = { Text(stringResource(R.string.reboot_confirm_title)) },
            text = { Text(stringResource(R.string.reboot_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRebootConfirm = false
                        onReboot()
                    },
                ) {
                    Text(stringResource(R.string.reboot_now))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRebootConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
