package com.nlsound.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.engine.AcdbModeOption
import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.engine.EffectsPolicyOption
import com.nlsound.app.core.engine.SampleRateOption
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.hardware.AudioFileInventory
import com.nlsound.app.core.hardware.RomFamily
import com.nlsound.app.core.rollback.AuditTransactionDetail
import com.nlsound.app.core.root.CompanionModuleStatus
import com.nlsound.app.core.root.RootManagerType
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AlertStrip
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.GroupDivider
import com.nlsound.app.ui.components.GroupedSection
import com.nlsound.app.ui.components.ScreenHeader
import com.nlsound.app.ui.components.SectionLabel
import com.nlsound.app.ui.components.SettingValueRow
import com.nlsound.app.ui.components.SpecRow
import com.nlsound.app.ui.components.StatusBadge
import com.nlsound.app.ui.components.StatusDot
import com.nlsound.app.ui.components.StatusTone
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
    onOpenTweaks: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showRebootConfirm by remember { mutableStateOf(false) }
    var showConfigsSheet by remember { mutableStateOf(false) }

    val hw = state.hardware
    val env = state.rootEnv

    val deviceModelLabel = buildString {
        if (hw.manufacturer.isNotBlank()) append("${hw.manufacturer} ")
        if (hw.model.isNotBlank()) append(hw.model) else append(hw.deviceCodename)
    }.trim()

    val rootLabel = when (env.managerType) {
        RootManagerType.MAGISK -> "Magisk ${env.managerVersion}"
        RootManagerType.KERNELSU -> "KernelSU ${env.managerVersion}"
        RootManagerType.KERNELSU_NEXT -> "KernelSU-Next ${env.managerVersion}"
        RootManagerType.APATCH -> "APatch ${env.managerVersion}"
        RootManagerType.UNKNOWN_SU -> env.managerVersion.ifBlank { "su" }
        RootManagerType.NONE -> "Preview"
    }.trim()

    val (moduleStatusText, moduleStatusTone) = when (env.companionStatus) {
        CompanionModuleStatus.ACTIVE -> stringResource(R.string.overview_module_active) to StatusTone.OK
        CompanionModuleStatus.DISABLED -> stringResource(R.string.overview_module_disabled) to StatusTone.WARN
        CompanionModuleStatus.WATCHDOG_DISABLED -> stringResource(R.string.watchdog_title) to StatusTone.ERROR
        CompanionModuleStatus.NOT_INSTALLED -> stringResource(R.string.overview_module_not_installed) to StatusTone.NEUTRAL
    }

    val activeSummary = buildActiveTweaksSummary(state.appliedConfig)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                title = stringResource(R.string.nav_overview),
                subtitle = deviceModelLabel,
                trailing = {
                    IconButton(onClick = onRescan, enabled = !state.isScanning) {
                        if (state.isScanning) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = stringResource(R.string.overview_rescan),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                },
            )
        }

        // System alerts (only when active)
        if (env.isDemoMode) {
            item {
                AlertStrip(
                    title = "Preview",
                    body = stringResource(R.string.demo_mode_banner),
                    tone = StatusTone.WARN,
                )
            }
        }

        if (env.watchdogReport != null) {
            item {
                AlertStrip(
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
                AlertStrip(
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
                AlertStrip(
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

        // 1. Engine & Active Audio Status Summary
        item {
            GroupedSection {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                    ) {
                        StatusDot(tone = moduleStatusTone, size = 9.dp)
                        Column {
                            Text(
                                text = moduleStatusText,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "$rootLabel · nlsound_engine",
                                style = MonoTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    StatusBadge(
                        text = if (state.appliedConfig.activeCount > 0) {
                            stringResource(R.string.tweaks_subtitle_active, state.appliedConfig.activeCount)
                        } else {
                            stringResource(R.string.option_stock)
                        },
                        tone = if (state.appliedConfig.activeCount > 0) StatusTone.ACCENT else StatusTone.NEUTRAL,
                    )
                }

                GroupDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenTweaks)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = activeSummary.ifBlank { stringResource(R.string.overview_all_stock) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.pendingChangesCount > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.overview_pending_draft, state.pendingChangesCount),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.overview_configure_audio),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            imageVector = AppIcons.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // 2. Full Device & Audio Hardware Specifications
        item {
            SectionLabel(title = stringResource(R.string.overview_device_section))
            val romLabel = when (hw.romFamily) {
                RomFamily.OPLUS_BBK -> "OPLUS / BBK"
                RomFamily.XIAOMI_HYPEROS -> "HyperOS / MIUI"
                RomFamily.SAMSUNG_ONEUI -> "One UI"
                RomFamily.GOOGLE_PIXEL -> "Pixel"
                RomFamily.AOSP_GENERIC -> "AOSP"
            }
            val systemStr = buildString {
                if (hw.androidRelease.isNotBlank()) append("Android ${hw.androidRelease} · ")
                append(romLabel)
            }
            val platformStr = buildString {
                append(hw.socPlatform.ifBlank { "-" })
                if (hw.hardware.isNotBlank() && hw.hardware != hw.socPlatform) {
                    append(" (${hw.hardware})")
                }
            }
            val codecStr = hw.codecChip?.let { "${it.vendorName} ${it.chipModel}" }
                ?: stringResource(R.string.overview_codec_soc)
            val ampStr = hw.ampChip?.let { "${it.vendorName} ${it.chipModel}" }
                ?: stringResource(R.string.overview_amp_none)
            val acdbStr = when {
                hw.supportsPrePatchedAcdb -> stringResource(R.string.overview_acdb_github)
                hw.inventory.acdbFiles.isNotEmpty() -> stringResource(
                    R.string.overview_acdb_zero_only,
                    hw.inventory.acdbFiles.size,
                )
                else -> stringResource(R.string.overview_acdb_none)
            }

            GroupedSection {
                SpecRow(label = stringResource(R.string.overview_device_model), value = deviceModelLabel)
                GroupDivider()
                SpecRow(label = stringResource(R.string.overview_codename), value = hw.deviceCodename, monoValue = true)
                GroupDivider()
                SpecRow(label = stringResource(R.string.overview_rom), value = systemStr)
                GroupDivider()
                SpecRow(label = stringResource(R.string.overview_soc), value = platformStr, monoValue = true)
                GroupDivider()
                SpecRow(label = stringResource(R.string.overview_codec), value = codecStr)
                GroupDivider()
                SpecRow(label = stringResource(R.string.overview_amp), value = ampStr)
                GroupDivider()
                SpecRow(
                    label = stringResource(R.string.overview_tinymix_profile),
                    value = hw.matchedTinymixProfileId ?: stringResource(R.string.overview_tinymix_generic),
                    monoValue = hw.matchedTinymixProfileId != null,
                )
                GroupDivider()
                SpecRow(label = stringResource(R.string.overview_acdb_support), value = acdbStr)
            }
        }

        // 3. Discovered Configs & Audit History
        item {
            SectionLabel(title = stringResource(R.string.overview_system_section))
            val lastTx = history.firstOrNull()
            GroupedSection {
                SettingValueRow(
                    title = stringResource(R.string.overview_discovered_configs),
                    leadingIcon = AppIcons.FileCode,
                    value = stringResource(
                        R.string.overview_discovered_configs_value,
                        hw.inventory.totalDiscoveredFiles,
                    ),
                    monoValue = false,
                    onClick = { showConfigsSheet = true },
                )
                GroupDivider(insetStart = 48.dp)
                SettingValueRow(
                    title = stringResource(R.string.overview_history_title),
                    subtitle = lastTx?.summary ?: stringResource(R.string.overview_history_empty),
                    leadingIcon = AppIcons.History,
                    value = if (history.isNotEmpty()) history.size.toString() else null,
                    monoValue = true,
                    onClick = onOpenHistory,
                )
            }
        }
    }

    if (showConfigsSheet) {
        DiscoveredConfigsSheet(
            inventory = hw.inventory,
            onDismiss = { showConfigsSheet = false },
        )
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

@Composable
private fun buildActiveTweaksSummary(cfg: TweakConfig): String {
    if (cfg.isAllStock) return ""
    val parts = buildList {
        when (cfg.bitDepth) {
            BitDepthOption.BIT_16 -> add("16 bit")
            BitDepthOption.BIT_24 -> add("24 bit")
            BitDepthOption.BIT_32 -> add("32 bit")
            BitDepthOption.FLOAT -> add("Float")
            BitDepthOption.STOCK -> Unit
        }
        when (cfg.sampleRate) {
            SampleRateOption.HZ_44100 -> add("44.1 kHz")
            SampleRateOption.HZ_48000 -> add("48 kHz")
            SampleRateOption.HZ_96000 -> add("96 kHz")
            SampleRateOption.HZ_192000 -> add("192 kHz")
            SampleRateOption.HZ_384000 -> add("384 kHz")
            SampleRateOption.STOCK -> Unit
        }
        cfg.mediaVolumeGain.level?.let { add("RX $it") }
        cfg.micSensitivityGain.level?.let { add("MIC $it") }
        cfg.volumeSteps.steps?.let { add("${it} steps") }
        if (cfg.disableLimitersAndDrc) add("DRC off")
        if (cfg.headphoneHpf4Hz) add("HPF 4 Hz")
        if (cfg.directPcmRouting) add("Direct PCM")
        if (cfg.buildPropEngineTweaks) add("AAudio")
        if (cfg.bluetoothOptimization) add("Bluetooth")
        when (cfg.effectsPolicy) {
            EffectsPolicyOption.PARTIAL -> add("Effects: part")
            EffectsPolicyOption.DISABLE_ALL -> add("Effects: off")
            EffectsPolicyOption.STOCK -> Unit
        }
        if (cfg.dolbyAtmosTuning && cfg.effectsPolicy != EffectsPolicyOption.DISABLE_ALL) add("Dolby")
        if (cfg.unlockVendorFeatures) add("Vendor flags")
        if (cfg.hardwareTinymixTweaks) add("ALSA")
        if (cfg.acdbMode != AcdbModeOption.STOCK) add("ACDB")
        if (cfg.usbDacMicFix) add("USB mic fix")
    }
    return parts.joinToString(" · ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoveredConfigsSheet(
    inventory: AudioFileInventory,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val groups = remember(inventory) {
        listOf(
            "Mixer Paths" to inventory.mixerPaths,
            "Audio Policy" to inventory.audioPolicies,
            "Volume Tables" to inventory.volumeTables,
            "Resource Manager" to inventory.resourceManagers,
            "Platform Info" to inventory.platformInfos,
            "Audio Configs" to inventory.audioConfigs,
            "IO / Output Policy" to (inventory.ioPolicies + inventory.outputPolicies).distinct(),
            "Backend Conf" to inventory.backendConfs,
            "Audio Effects" to (inventory.audioEffectsXml + inventory.audioEffectsConf).distinct(),
            "Dolby Atmos" to (inventory.dolbyDax + inventory.dolbyCodecs).distinct(),
            "Media Codecs" to inventory.mediaCodecs,
            "Vendor Features" to (inventory.deviceFeatures + inventory.deviceFeaturesNew).distinct(),
            "Mic & Devices" to (inventory.micCharacteristics + inventory.audioDevices + inventory.aurisysConfigs + inventory.audioParamOptions).distinct(),
            "ACDB Calibration" to inventory.acdbFiles,
            "TFA98xx Firmware" to inventory.tfaContainers,
            "Kernel Sysfs" to (inventory.substreamsSysfs + inventory.highPerfSysfs).distinct(),
        ).filter { it.second.isNotEmpty() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.overview_discovered_configs),
                    style = MaterialTheme.typography.titleLarge,
                )
                StatusBadge(
                    text = inventory.totalDiscoveredFiles.toString(),
                    tone = StatusTone.NEUTRAL,
                )
            }
            Spacer(Modifier.height(12.dp))

            if (groups.isEmpty()) {
                Text(
                    text = stringResource(R.string.overview_discovered_configs_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(groups, key = { it.first }) { (groupTitle, paths) ->
                        Column {
                            SectionLabel(
                                title = groupTitle,
                                trailing = {
                                    Text(
                                        text = paths.size.toString(),
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                            )
                            GroupedSection {
                                paths.forEachIndexed { idx, path ->
                                    Text(
                                        text = path,
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                    )
                                    if (idx < paths.lastIndex) GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
