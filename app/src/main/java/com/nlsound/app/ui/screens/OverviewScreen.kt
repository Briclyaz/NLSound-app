package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveBentoPair
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.AudioPipelineDiagramCard
import com.nlsound.app.ui.infographics.ConfigDistributionBar
import com.nlsound.app.ui.infographics.localizedDolbyProfileName
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.PresetId
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.RootManagerType

@Composable
fun OverviewScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    pipelineSnapshot: AudioPipelineSnapshot,
    onOpenSystemTuning: () -> Unit,
    onOpenDolbyStudio: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenRecoveryCenter: () -> Unit,
    onApplyPreset: (PresetId) -> Unit,
    onToggleUsbMic: () -> Unit,
    onDisableConflict: (String) -> Unit,
    onRefreshScan: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val hw = uiState.hardware
    val root = uiState.rootStatus
    val dolbyHealth = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
    }

    val heroGradient = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
            MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    )

    AdaptiveContentContainer {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Watchdog alert banner
            if (!root.watchdogTriggeredReason.isNullOrBlank()) {
                item(key = "watchdog") {
                    BentoCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = palette.errorContainer.copy(alpha = 0.78f),
                        borderColor = palette.error.copy(alpha = 0.55f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(AppIcons.Warning, contentDescription = null, tint = palette.error, modifier = Modifier.size(22.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.overview_watchdog_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.error)
                                Text(root.watchdogTriggeredReason.orEmpty(), style = MaterialTheme.typography.bodySmall.tabularMono(), color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }

            // 2. Conflicting modules banner
            if (root.conflictingModules.isNotEmpty()) {
                item(key = "conflicts") {
                    BentoCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = palette.warnContainer.copy(alpha = 0.72f),
                        borderColor = palette.warn.copy(alpha = 0.5f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(AppIcons.Warning, contentDescription = null, tint = palette.warn, modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(R.string.overview_conflicts_title, root.conflictingModules.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.warn,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.overview_conflicts_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        root.conflictingModules.forEach { mod ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mod.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(mod.moduleId, style = MaterialTheme.typography.labelSmall.tabularMono(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        haptics.click()
                                        onDisableConflict(mod.moduleId)
                                    },
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Text(stringResource(R.string.action_disable_module), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            // 3. Hero Engine Bento Card (Midnight Plum Gradient + Coral Primary + Violet Tonal)
            item(key = "hero") {
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundBrush = heroGradient,
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.34f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = hw.model.ifBlank { stringResource(R.string.overview_scanning_device) },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOf(hw.socPlatform.uppercase(), "Android ${hw.androidRelease}", hw.deviceCodename)
                                    .filter { it.isNotBlank() && it != "Android " && it != "unknown" }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (uiState.isScanningHardware) {
                            ExpressiveLoadingIndicator(size = 36.dp)
                        } else {
                            val rootLabel = when {
                                root.isDemoMode -> stringResource(R.string.badge_demo)
                                root.managerType == RootManagerType.KERNELSU -> "KernelSU"
                                root.managerType == RootManagerType.APATCH -> "APatch"
                                root.managerType == RootManagerType.MAGISK -> "Magisk"
                                root.isRootGranted -> "Root"
                                else -> "—"
                            }
                            StatusPill(
                                text = rootLabel,
                                color = if (root.isDemoMode) palette.warn else palette.ok,
                                containerColor = if (root.isDemoMode) palette.warnContainer else palette.okContainer,
                                mono = true,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = uiState.activeConfig.activeCount.toString(),
                                style = MaterialTheme.typography.displaySmall.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.overview_active_tweaks_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = hw.inventory.totalDiscoveredFiles.toString(),
                                style = MaterialTheme.typography.displaySmall.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.overview_discovered_configs_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = hw.alsaControls.size.toString(),
                                style = MaterialTheme.typography.displaySmall.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.overview_alsa_controls_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.overview_btn_tune_system),
                                style = ExpressiveButtonStyle.FILLED,
                                onClick = onOpenSystemTuning,
                            ),
                            ExpressiveActionItem(
                                label = stringResource(R.string.action_rescan),
                                style = ExpressiveButtonStyle.TONAL,
                                enabled = !uiState.isScanningHardware,
                                onClick = onRefreshScan,
                            ),
                        ),
                        height = 46.dp,
                    )
                }
            }

            // 4. Vertical Tree Live Audio Signal Pipeline (tap -> Diagnostics)
            item(key = "pipeline") {
                AudioPipelineDiagramCard(
                    snapshot = pipelineSnapshot,
                    compact = true,
                    onClick = onOpenDiagnostics,
                )
            }

            // 5. Dolby Atmos Bento Tile (ALWAYS visible when present OR when Dolby is broken/degraded!)
            item(key = "dolby_card") {
                val activeProfileName = dax.workingDocument?.profiles
                    ?.firstOrNull { it.id == dax.selectedProfileId }?.name.orEmpty()
                val isBroken = dolbyHealth.severity == DolbyHealthSeverity.BROKEN
                val isDegraded = dolbyHealth.severity == DolbyHealthSeverity.DEGRADED
                val isAbsent = dolbyHealth.severity == DolbyHealthSeverity.ABSENT && !dax.isDolbyPresentOnDevice

                val (pillText, pillFg, pillBg) = when {
                    isBroken -> Triple(stringResource(R.string.dax_health_broken), palette.error, palette.errorContainer)
                    isDegraded -> Triple(stringResource(R.string.dax_health_degraded), palette.warn, palette.warnContainer)
                    isAbsent -> Triple(stringResource(R.string.dax_health_absent), MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHigh)
                    !dax.dolbyProcessingEnabled -> Triple(stringResource(R.string.dax_health_bypassed), palette.info, palette.infoContainer)
                    dax.currentDiff.entries.isNotEmpty() -> Triple(stringResource(R.string.dax_pending_edits, dax.currentDiff.entries.size), palette.warn, palette.warnContainer)
                    else -> Triple(stringResource(R.string.dax_status_synced), palette.ok, palette.okContainer)
                }

                val cardBorder = when {
                    isBroken -> palette.error.copy(alpha = 0.55f)
                    isDegraded -> palette.warn.copy(alpha = 0.48f)
                    else -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.34f)
                }
                val cardBg = when {
                    isBroken -> palette.errorContainer.copy(alpha = 0.35f)
                    else -> MaterialTheme.colorScheme.surfaceContainer
                }

                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = cardBg,
                    borderColor = cardBorder,
                    onClick = onOpenDolbyStudio,
                ) {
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
                            Icon(
                                imageVector = if (isBroken) AppIcons.Warning else AppIcons.SurroundSound,
                                contentDescription = null,
                                tint = if (isBroken) palette.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.dolby_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                val subtitle = when {
                                    isBroken -> stringResource(R.string.dax_overview_broken_hint)
                                    isAbsent -> stringResource(R.string.dax_overview_absent_hint)
                                    else -> listOf(
                                        if (activeProfileName.isNotBlank()) localizedDolbyProfileName(activeProfileName) else "",
                                        dax.env?.daxVersion.orEmpty(),
                                    ).filter { it.isNotBlank() }.joinToString(" · ")
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = if (isBroken) palette.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (dax.isDolbyDetected) {
                            Switch(
                                checked = dax.dolbyProcessingEnabled,
                                enabled = !dax.isTogglingDolby && !isBroken,
                                onCheckedChange = { next ->
                                    haptics.toggle(next)
                                    dax.toggleDolbyProcessing(next)
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(text = pillText, color = pillFg, containerColor = pillBg, mono = true)
                        FilledTonalButton(
                            onClick = {
                                haptics.click()
                                onOpenDolbyStudio()
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (isBroken || isAbsent) stringResource(R.string.dax_open_diagnostics)
                                else stringResource(R.string.overview_open_dolby_studio),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // 6. Adaptive Hardware Bento Pair (Codec / DAC + SmartPA Amp)
            item(key = "hw_chips") {
                AdaptiveBentoPair(
                    first = { mod ->
                        BentoCard(modifier = mod) {
                            Icon(AppIcons.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.overview_hw_codec_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = hw.codecChip?.chipModel ?: stringResource(R.string.overview_hw_integrated),
                                style = MaterialTheme.typography.titleMedium.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = hw.codecChip?.busSource?.ifBlank { hw.socPlatform } ?: hw.socPlatform.ifBlank { "ALSA" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    second = { mod ->
                        BentoCard(modifier = mod) {
                            Icon(AppIcons.Speaker, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.overview_hw_amp_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = hw.ampChip?.chipModel ?: stringResource(R.string.overview_hw_not_detected),
                                style = MaterialTheme.typography.titleMedium.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = hw.ampChip?.vendorName ?: "SmartPA",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                )
            }

            // 7. Discovered Audio Config Inventory
            if (hw.inventory.totalDiscoveredFiles > 0) {
                item(key = "inventory") {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.overview_config_distribution),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(10.dp))
                        ConfigDistributionBar(inventory = hw.inventory)
                    }
                }
            }

            // 8. Recovery Center & USB Mic Bento Pair
            item(key = "recovery_usb") {
                AdaptiveBentoPair(
                    first = { mod ->
                        BentoCard(modifier = mod, onClick = onOpenRecoveryCenter) {
                            Icon(AppIcons.Shield, contentDescription = null, tint = palette.ok, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.recovery_center_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val b = uiState.publicBackupStatus
                            Text(
                                text = stringResource(R.string.overview_backup_summary, b.stockFileCount, uiState.history.size),
                                style = MaterialTheme.typography.bodySmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    second = { mod ->
                        BentoCard(modifier = mod, onClick = onToggleUsbMic) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(AppIcons.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                                StatusPill(
                                    text = if (uiState.activeConfig.usbDacMicFix) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                                    color = if (uiState.activeConfig.usbDacMicFix) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                                    containerColor = if (uiState.activeConfig.usbDacMicFix) palette.okContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.tweak_usb_mic_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.overview_usb_mic_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                )
            }

            // 9. Quick System Presets
            item(key = "presets_hdr") {
                SectionHeader(
                    title = stringResource(R.string.overview_presets_title),
                    subtitle = stringResource(R.string.overview_presets_subtitle),
                )
            }
            item(key = "presets_card") {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.preset_basic),
                                    style = ExpressiveButtonStyle.TONAL,
                                    onClick = { onApplyPreset(PresetId.BASIC) },
                                ),
                                ExpressiveActionItem(
                                    label = stringResource(R.string.preset_no_dsp),
                                    style = ExpressiveButtonStyle.TONAL,
                                    onClick = { onApplyPreset(PresetId.NO_DSP) },
                                ),
                            ),
                            height = 42.dp,
                        )
                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.preset_higher_vol),
                                    style = ExpressiveButtonStyle.OUTLINED,
                                    onClick = { onApplyPreset(PresetId.HIGHER_VOLUME) },
                                ),
                                ExpressiveActionItem(
                                    label = stringResource(R.string.preset_bt_direct),
                                    style = ExpressiveButtonStyle.OUTLINED,
                                    onClick = { onApplyPreset(PresetId.BT_AND_DIRECT) },
                                ),
                            ),
                            height = 42.dp,
                        )
                    }
                }
            }
        }
    }
}
