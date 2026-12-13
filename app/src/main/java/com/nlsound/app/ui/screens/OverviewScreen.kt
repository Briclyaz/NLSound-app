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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveShapeBadge
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.RememberScreenFirstOpenEffect
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveEntrance
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.AudioPipelineDiagramCard
import com.nlsound.app.ui.infographics.ConfigDistributionBar
import com.nlsound.app.ui.infographics.localizedDolbyProfileName
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.IntegrityStatus
import com.nlsound.core.root.RootManagerType

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OverviewScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    pipelineSnapshot: AudioPipelineSnapshot,
    onOpenSystemTuning: () -> Unit,
    onOpenDolbyStudio: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenRecoveryCenter: () -> Unit,
    onToggleUsbMic: () -> Unit,
    onOpenIntegritySheet: () -> Unit,
    onRefreshScan: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val surfaceStyle = LocalSurfaceStyle.current
    val haptics = rememberAppHaptics()
    val hw = uiState.hardware
    val root = uiState.rootStatus
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val screenKey = "overview"

    RememberScreenFirstOpenEffect(screenKey)

    val dolbyHealth = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
    }

    val heroGradient = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = surfaceStyle.heroGradientTopAlpha),
            MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    )

    val rootLabel = when {
        root.isDemoMode -> stringResource(R.string.badge_demo)
        root.managerType == RootManagerType.KERNELSU -> "KernelSU"
        root.managerType == RootManagerType.APATCH -> "APatch"
        root.managerType == RootManagerType.MAGISK -> "Magisk"
        root.isRootGranted -> "Root"
        else -> "—"
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.app_name),
                subtitle = hw.displayName.ifBlank { stringResource(R.string.overview_scanning_device) },
                scrollBehavior = scrollBehavior,
                actions = {
                    if (uiState.isScanningHardware) {
                        ExpressiveLoadingIndicator(size = 32.dp, contained = false)
                        Spacer(Modifier.width(8.dp))
                    } else {
                        StatusPill(
                            text = rootLabel,
                            color = if (root.isDemoMode) palette.warn else palette.ok,
                            containerColor = if (root.isDemoMode) palette.warnContainer else palette.okContainer,
                            mono = true,
                        )
                        IconButton(
                            onClick = {
                                haptics.click()
                                onRefreshScan()
                            },
                        ) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = stringResource(R.string.action_rescan),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                var animIdx = 0

                // 1. Watchdog alert banner
                if (!root.watchdogTriggeredReason.isNullOrBlank()) {
                    val idx = animIdx++
                    item(key = "watchdog") {
                        BentoCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressiveEntrance(idx, screenKey),
                            containerColor = palette.errorContainer.copy(alpha = 0.85f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ExpressiveShapeBadge(
                                    icon = AppIcons.Warning,
                                    kind = ExpressiveShapeKind.SOFT_BURST,
                                    containerColor = palette.error.copy(alpha = 0.2f),
                                    contentColor = palette.error,
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.overview_watchdog_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.error)
                                    Text(root.watchdogTriggeredReason.orEmpty(), style = MaterialTheme.typography.bodySmall.tabularMono(), color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }

                // 2. Integrity Guard alert banner (shown ONLY on verified tampering, AML, OTA, or legacy conflict)
                val integrity = uiState.integrityReport
                if (integrity.hasAlert) {
                    val idx = animIdx++
                    val isOta = integrity.status == IntegrityStatus.OTA_DETECTED
                    val isAml = integrity.status == IntegrityStatus.AML_MERGED
                    val accent = when {
                        isOta -> palette.info
                        isAml || integrity.status == IntegrityStatus.LEGACY_CONFLICT -> palette.warn
                        else -> palette.error
                    }
                    val container = when {
                        isOta -> palette.infoContainer.copy(alpha = 0.78f)
                        isAml || integrity.status == IntegrityStatus.LEGACY_CONFLICT -> palette.warnContainer.copy(alpha = 0.78f)
                        else -> palette.errorContainer.copy(alpha = 0.80f)
                    }
                    val culpritLabel = integrity.culpritModules.firstOrNull()?.let { "${it.name} (${it.moduleId})" }
                        ?: integrity.legacyModules.firstOrNull()?.let { "${it.name} (${it.moduleId})" }
                    item(key = "integrity_alert") {
                        BentoCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressiveEntrance(idx, screenKey),
                            containerColor = container,
                            onClick = onOpenIntegritySheet,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ExpressiveShapeBadge(
                                    icon = if (isOta) AppIcons.Info else AppIcons.Warning,
                                    kind = ExpressiveShapeKind.SOFT_BURST,
                                    containerColor = accent.copy(alpha = 0.2f),
                                    contentColor = accent,
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = when {
                                            isOta -> stringResource(R.string.integrity_banner_title_ota)
                                            isAml -> stringResource(R.string.integrity_banner_title_aml)
                                            integrity.status == IntegrityStatus.LEGACY_CONFLICT ->
                                                stringResource(R.string.integrity_banner_title_legacy)
                                            else -> stringResource(R.string.integrity_banner_title_tampered)
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                    )
                                    val desc = when {
                                        isOta -> stringResource(R.string.integrity_banner_desc_ota)
                                        isAml -> stringResource(R.string.integrity_banner_desc_aml)
                                        culpritLabel != null -> stringResource(
                                            R.string.integrity_banner_desc_culprit,
                                            culpritLabel,
                                            integrity.totalActiveIssueCount,
                                        )
                                        else -> stringResource(
                                            R.string.integrity_banner_desc_generic,
                                            integrity.affectedFileCount,
                                            integrity.affectedPropCount,
                                        )
                                    }
                                    Text(
                                        text = desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            ExpressiveActionButtonGroup(
                                items = listOf(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.integrity_action_details),
                                        style = ExpressiveButtonStyle.OUTLINED,
                                        onClick = onOpenIntegritySheet,
                                    ),
                                    ExpressiveActionItem(
                                        label = stringResource(
                                            if (isOta) R.string.integrity_action_rebase_short else R.string.integrity_action_repair_short,
                                        ),
                                        style = ExpressiveButtonStyle.FILLED,
                                        enabled = !uiState.isRepairingIntegrity && !root.isDemoMode,
                                        onClick = onOpenIntegritySheet,
                                    ),
                                ),
                                height = 40.dp,
                            )
                        }
                    }
                }

                // 3. Expressive Hero Engine Card (clean marketing device name + tonal metric pills)
                val heroIdx = animIdx++
                item(key = "hero") {
                    BentoCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressiveEntrance(heroIdx, screenKey),
                        backgroundBrush = heroGradient,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpressiveShapeBadge(
                                icon = AppIcons.GraphicEq,
                                kind = ExpressiveShapeKind.COOKIE_7,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                size = 48.dp,
                                iconSize = 24.dp,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = hw.displayName.ifBlank { stringResource(R.string.overview_scanning_device) },
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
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
                        }

                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HeroMetricChip(
                                value = uiState.activeConfig.activeCount.toString(),
                                label = stringResource(R.string.overview_active_tweaks_label),
                                accent = true,
                                modifier = Modifier.weight(1f),
                            )
                            HeroMetricChip(
                                value = hw.inventory.totalDiscoveredFiles.toString(),
                                label = stringResource(R.string.overview_discovered_configs_label),
                                accent = false,
                                modifier = Modifier.weight(1f),
                            )
                            HeroMetricChip(
                                value = hw.alsaControls.size.toString(),
                                label = stringResource(R.string.overview_alsa_controls_label),
                                accent = false,
                                modifier = Modifier.weight(1f),
                            )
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
                val pipeIdx = animIdx++
                item(key = "pipeline") {
                    AudioPipelineDiagramCard(
                        snapshot = pipelineSnapshot,
                        compact = true,
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.expressiveEntrance(pipeIdx, screenKey),
                    )
                }

                // 5. Dolby Atmos Expressive Card
                val dolbyIdx = animIdx++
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

                    val cardBg = when {
                        isBroken -> palette.errorContainer.copy(alpha = 0.42f)
                        isDegraded -> palette.warnContainer.copy(alpha = 0.34f)
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    }

                    BentoCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressiveEntrance(dolbyIdx, screenKey),
                        containerColor = cardBg,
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
                                ExpressiveShapeBadge(
                                    icon = if (isBroken) AppIcons.Warning else AppIcons.SurroundSound,
                                    kind = ExpressiveShapeKind.CLOVER_4,
                                    containerColor = if (isBroken) palette.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = if (isBroken) palette.error else MaterialTheme.colorScheme.onSecondaryContainer,
                                    size = 44.dp,
                                    iconSize = 22.dp,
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
                                ExpressiveSwitch(
                                    checked = dax.dolbyProcessingEnabled,
                                    enabled = !dax.isTogglingDolby && !isBroken,
                                    onCheckedChange = { next -> dax.toggleDolbyProcessing(next) },
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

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
                                shapes = ButtonDefaults.shapes(),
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

                // 6. Adaptive Hardware Pair (Clean Codec + Clean SmartPA vendor & chip)
                val chipsIdx = animIdx++
                item(key = "hw_chips") {
                    AdaptiveBentoPair(
                        modifier = Modifier.expressiveEntrance(chipsIdx, screenKey),
                        first = { mod ->
                            BentoCard(modifier = mod) {
                                ExpressiveShapeBadge(
                                    icon = AppIcons.Memory,
                                    kind = ExpressiveShapeKind.COOKIE_7,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                )
                                Spacer(Modifier.height(10.dp))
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
                                    text = hw.codecChip?.vendorName?.ifBlank { hw.socPlatform.uppercase() }
                                        ?: hw.socPlatform.uppercase().ifBlank { "SoC" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        second = { mod ->
                            BentoCard(modifier = mod) {
                                ExpressiveShapeBadge(
                                    icon = AppIcons.Speaker,
                                    kind = ExpressiveShapeKind.SUNNY,
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                )
                                Spacer(Modifier.height(10.dp))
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
                                    text = hw.ampChip?.vendorName?.ifBlank { "SmartPA" } ?: "SmartPA",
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
                    val invIdx = animIdx++
                    item(key = "inventory") {
                        BentoCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressiveEntrance(invIdx, screenKey),
                        ) {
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

                // 8. Recovery Center & USB Mic Pair
                val bottomIdx = animIdx++
                item(key = "recovery_usb") {
                    AdaptiveBentoPair(
                        modifier = Modifier.expressiveEntrance(bottomIdx, screenKey),
                        first = { mod ->
                            BentoCard(modifier = mod, onClick = onOpenRecoveryCenter) {
                                ExpressiveShapeBadge(
                                    icon = AppIcons.Shield,
                                    kind = ExpressiveShapeKind.FLOWER,
                                    containerColor = palette.okContainer,
                                    contentColor = palette.ok,
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                )
                                Spacer(Modifier.height(10.dp))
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
                                    ExpressiveShapeBadge(
                                        icon = AppIcons.Mic,
                                        kind = ExpressiveShapeKind.OVAL,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        size = 40.dp,
                                        iconSize = 20.dp,
                                    )
                                    StatusPill(
                                        text = if (uiState.activeConfig.usbDacMicFix) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                                        color = if (uiState.activeConfig.usbDacMicFix) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                                        containerColor = if (uiState.activeConfig.usbDacMicFix) palette.okContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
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
            }
        }
    }
}

@Composable
private fun HeroMetricChip(
    value: String,
    label: String,
    accent: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.tabularMono(),
                fontWeight = FontWeight.ExtraBold,
                color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
