package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.OverviewCardId
import com.nlsound.app.ui.components.AdaptiveBentoPair
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AdaptiveKeyValueRow
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.AudioPipelineDiagramCard
import com.nlsound.app.ui.infographics.DolbySpatialIllustration
import com.nlsound.app.ui.infographics.SafetyShieldIllustration
import com.nlsound.app.ui.infographics.SoundWaveHeroIllustration
import com.nlsound.app.ui.infographics.TinymixVerificationGauge
import com.nlsound.app.ui.infographics.UsbMicIllustration
import com.nlsound.app.ui.infographics.localizedDolbyProfileName
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.SampleRateOption
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.IntegrityReport
import com.nlsound.core.root.IntegrityStatus
import com.nlsound.core.root.RootManagerType

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun OverviewScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    pipelineSnapshot: AudioPipelineSnapshot,
    onOpenSystemTuning: () -> Unit,
    onOpenDolbyStudio: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenRecoveryCenter: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleUsbMic: () -> Unit,
    onOpenIntegritySheet: () -> Unit,
    onRunIntegrityCheck: () -> Unit,
    onRestartAudio: () -> Unit,
    onRefreshScan: () -> Unit,
    onSetOverviewCards: (List<OverviewCardId>) -> Unit,
    onResetOverviewCards: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val surfaceStyle = LocalSurfaceStyle.current
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val hw = uiState.hardware
    val root = uiState.rootStatus
    val expert = uiState.expertMode
    val activeCount = uiState.activeConfig.activeCount
    val showDolbyCard = dax.isDolbyPresentOnDevice || uiState.diagnostics.audioFlinger.hasDolbyEffect

    var showQuickEditor by rememberSaveable { mutableStateOf(false) }
    var showCustomizeSheet by rememberSaveable { mutableStateOf(false) }
    var integrityPillDismissed by rememberSaveable { mutableStateOf(false) }

    val integrity = uiState.integrityReport
    LaunchedEffect(integrity.hasAlert, integrity.totalActiveIssueCount, integrity.status) {
        if (integrity.hasAlert) {
            integrityPillDismissed = false
        }
    }

    if (showQuickEditor) {
        DolbyQuickToggleSheet(dax, onDismiss = { showQuickEditor = false })
    }
    if (showCustomizeSheet) {
        OverviewCustomizeSheet(
            activeCards = uiState.overviewCards,
            dolbyAvailable = showDolbyCard,
            onUpdateCards = onSetOverviewCards,
            onResetDefaults = onResetOverviewCards,
            onDismiss = { showCustomizeSheet = false },
        )
    }

    val dolbyHealth = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
    }

    val rootLabel = when {
        root.managerType == RootManagerType.KERNELSU -> "KernelSU"
        root.managerType == RootManagerType.APATCH -> "APatch"
        root.managerType == RootManagerType.MAGISK -> "Magisk"
        root.isRootGranted -> "Root"
        else -> "—"
    }

    val listState = rememberLazyListState()
    val hasWatchdogAlert = !root.watchdogTriggeredReason.isNullOrBlank()
    val showFloatingIntegrityBar = integrity.hasAlert && !integrityPillDismissed

    val visibleCards = remember(uiState.overviewCards, showDolbyCard) {
        uiState.overviewCards.filter { it != OverviewCardId.DOLBY_STUDIO || showDolbyCard }
    }

    AdaptiveContentContainer {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (showFloatingIntegrityBar) 104.dp else 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. Watchdog boot-safety banner (only on rare watchdog recovery trigger)
                if (hasWatchdogAlert) {
                    item(key = "watchdog") {
                        BentoCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            containerColor = palette.errorContainer,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TonalIconContainer(
                                    icon = AppIcons.Warning,
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.overview_watchdog_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        text = root.watchdogTriggeredReason.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Expressive Acoustic Hero Card — always pinned at top
                item(key = "hero") {
                    BentoCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(topStart = surfaceStyle.cardCornerRadius, topEnd = surfaceStyle.cardCornerRadius)),
                        ) {
                            SoundWaveHeroIllustration(
                                isEnhanced = activeCount > 0,
                                isScanning = uiState.isScanningHardware,
                                modifier = Modifier.fillMaxSize(),
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(
                                    text = if (activeCount > 0) {
                                        stringResource(R.string.overview_status_enhanced_pill, activeCount)
                                    } else {
                                        stringResource(R.string.overview_status_stock_pill)
                                    },
                                    color = if (activeCount > 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    containerColor = if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(
                                        onClick = {
                                            haptics.click()
                                            showCustomizeSheet = true
                                        },
                                        colors = IconButtonDefaults.iconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Layers,
                                            contentDescription = stringResource(R.string.overview_customize_title),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }

                                    if (uiState.isScanningHardware) {
                                        ExpressiveLoadingIndicator(size = 32.dp, contained = false)
                                    } else {
                                        IconButton(
                                            onClick = {
                                                haptics.click()
                                                onRefreshScan()
                                            },
                                            colors = IconButtonDefaults.iconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                contentColor = MaterialTheme.colorScheme.onSurface,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Refresh,
                                                contentDescription = stringResource(R.string.action_rescan),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = hw.displayName.ifBlank { stringResource(R.string.overview_scanning_device) },
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Text(
                                text = if (activeCount > 0) {
                                    stringResource(R.string.overview_hero_subtitle_enhanced, activeCount)
                                } else {
                                    stringResource(R.string.overview_hero_subtitle_stock)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (expert) {
                                val expertMeta = listOf(
                                    rootLabel,
                                    hw.socPlatform.uppercase(),
                                    hw.codecChip?.chipModel.orEmpty(),
                                    "${hw.inventory.totalDiscoveredFiles} cfg",
                                ).filter { it.isNotBlank() && it != "—" && it != "UNKNOWN" }.joinToString(" · ")
                                if (expertMeta.isNotBlank()) {
                                    Surface(
                                        onClick = {
                                            haptics.click()
                                            onOpenDiagnostics()
                                        },
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = expertMeta,
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Icon(
                                                imageVector = AppIcons.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))

                            ExpressiveActionButtonGroup(
                                items = listOf(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.overview_btn_tune_system),
                                        style = ExpressiveButtonStyle.FILLED,
                                        onClick = onOpenSystemTuning,
                                    ),
                                ),
                                height = 48.dp,
                            )
                        }
                    }
                }

                // 3. Customizable Interactive & Live-Telemetry Overview Cards
                items(items = visibleCards, key = { it.name }) { cardId ->
                    val itemMod = Modifier.animateItem()
                    when (cardId) {
                        OverviewCardId.DOLBY_STUDIO -> {
                            OverviewDolbyCard(
                                dax = dax,
                                dolbyHealth = dolbyHealth,
                                onOpenDolbyStudio = onOpenDolbyStudio,
                                onOpenQuickEditor = { showQuickEditor = true },
                                modifier = itemMod,
                            )
                        }

                        OverviewCardId.SAFETY_AND_MIC -> {
                            OverviewSafetyAndMicPair(
                                uiState = uiState,
                                onOpenRecoveryCenter = onOpenRecoveryCenter,
                                onToggleUsbMic = onToggleUsbMic,
                                modifier = itemMod,
                            )
                        }

                        OverviewCardId.AUDIO_PIPELINE -> {
                            AudioPipelineDiagramCard(
                                snapshot = pipelineSnapshot,
                                compact = true,
                                onClick = onOpenDiagnostics,
                                modifier = itemMod,
                            )
                        }

                        OverviewCardId.ACTIVE_TWEAKS -> {
                            OverviewActiveTweaksCard(
                                uiState = uiState,
                                onOpenSystemTuning = onOpenSystemTuning,
                                modifier = itemMod,
                            )
                        }

                        OverviewCardId.AUDIOFLINGER_LIVE -> {
                            OverviewAudioFlingerCard(
                                uiState = uiState,
                                onOpenDiagnostics = onOpenDiagnostics,
                                modifier = itemMod,
                            )
                        }

                        OverviewCardId.HARDWARE_STACK -> {
                            OverviewHardwareStackCard(
                                uiState = uiState,
                                rootLabel = rootLabel,
                                onOpenDiagnostics = onOpenDiagnostics,
                                modifier = itemMod,
                            )
                        }

                        OverviewCardId.TINYMIX_GAUGE -> {
                            OverviewTinymixCard(
                                uiState = uiState,
                                onOpenDiagnostics = onOpenDiagnostics,
                                modifier = itemMod,
                            )
                        }

                        OverviewCardId.QUICK_ACTIONS -> {
                            OverviewQuickActionsCard(
                                uiState = uiState,
                                onRestartAudio = onRestartAudio,
                                onRunIntegrityCheck = onRunIntegrityCheck,
                                onOpenDiagnostics = onOpenDiagnostics,
                                onOpenSettings = onOpenSettings,
                                modifier = itemMod,
                            )
                        }
                    }
                }

                // 4. Subtle customize cards footer trigger
                item(key = "customize_footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        FilledTonalButton(
                            onClick = {
                                haptics.click()
                                showCustomizeSheet = true
                            },
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.overview_customize_action),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            // 5. Calm bottom-docked floating Integrity Alert bar (thumb-reachable, zero layout shift)
            AnimatedVisibility(
                visible = showFloatingIntegrityBar,
                enter = if (animationsEnabled) {
                    slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()) { it } +
                        fadeIn(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
                } else {
                    fadeIn(snap<Float>())
                },
                exit = if (animationsEnabled) {
                    slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()) { it } +
                        fadeOut(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
                } else {
                    fadeOut(snap<Float>())
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                FloatingIntegrityAlertBar(
                    integrity = integrity,
                    isRepairing = uiState.isRepairingIntegrity,
                    onOpenDetails = {
                        haptics.click()
                        onOpenIntegritySheet()
                    },
                    onDismiss = {
                        haptics.click()
                        integrityPillDismissed = true
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingIntegrityAlertBar(
    integrity: IntegrityReport,
    isRepairing: Boolean,
    onOpenDetails: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val isOta = integrity.status == IntegrityStatus.OTA_DETECTED
    val isAml = integrity.status == IntegrityStatus.AML_MERGED
    val isWarn = isAml || integrity.status == IntegrityStatus.LEGACY_CONFLICT

    val accent = when {
        isOta -> palette.info
        isWarn -> palette.warn
        else -> MaterialTheme.colorScheme.error
    }
    val container = when {
        isOta -> palette.infoContainer
        isWarn -> palette.warnContainer
        else -> palette.errorContainer
    }
    val contentColor = when {
        !isOta && !isWarn -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val culpritName = integrity.culpritModules.firstOrNull()?.name
        ?: integrity.legacyModules.firstOrNull()?.name
    val title = when {
        isOta -> stringResource(R.string.integrity_banner_title_ota)
        isAml -> stringResource(R.string.integrity_banner_title_aml)
        integrity.status == IntegrityStatus.LEGACY_CONFLICT -> stringResource(R.string.integrity_banner_title_legacy)
        else -> stringResource(R.string.integrity_banner_title_tampered)
    }
    val compactSummary = when {
        isOta -> stringResource(R.string.integrity_bar_compact_ota)
        culpritName != null -> stringResource(
            R.string.integrity_bar_compact_culprit,
            culpritName,
            integrity.totalActiveIssueCount,
        )
        else -> stringResource(
            R.string.integrity_bar_compact_counts,
            integrity.totalActiveIssueCount,
        )
    }

    Surface(
        onClick = onOpenDetails,
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        contentColor = contentColor,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = accent,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isOta) AppIcons.Info else AppIcons.Warning,
                        contentDescription = null,
                        tint = if (!isOta && !isWarn) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = compactSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = onOpenDetails,
                enabled = !isRepairing,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = if (!isOta && !isWarn) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.surface,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(36.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isOta) R.string.integrity_action_rebase_short else R.string.integrity_action_repair_short,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OverviewDolbyCard(
    dax: DaxTuneStateHolder,
    dolbyHealth: com.nlsound.core.root.DolbyHealthReport,
    onOpenDolbyStudio: () -> Unit,
    onOpenQuickEditor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val activeProfileName = dax.workingDocument?.profiles
        ?.firstOrNull { it.id == dax.selectedProfileId }?.name.orEmpty()
    val isBroken = dolbyHealth.severity == DolbyHealthSeverity.BROKEN
    val isDegraded = dolbyHealth.severity == DolbyHealthSeverity.DEGRADED
    val isAbsent = dolbyHealth.severity == DolbyHealthSeverity.ABSENT && !dax.isDolbyPresentOnDevice
    val isDolbyActive = dax.isDolbyDetected && dax.dolbyProcessingEnabled && !isBroken

    val cardBg = when {
        isBroken -> palette.errorContainer
        isDegraded -> palette.warnContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = cardBg,
        onClick = onOpenDolbyStudio,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DolbySpatialIllustration(
                isActive = isDolbyActive,
                isBroken = isBroken,
                modifier = Modifier.size(62.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = stringResource(R.string.dolby_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                val subtitle = when {
                    isBroken -> stringResource(R.string.dax_overview_broken_hint)
                    isAbsent -> stringResource(R.string.dax_overview_absent_hint)
                    !dax.dolbyProcessingEnabled -> stringResource(R.string.overview_dolby_paused_hint)
                    activeProfileName.isNotBlank() -> localizedDolbyProfileName(activeProfileName)
                    else -> stringResource(R.string.overview_dolby_ready_hint)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isBroken) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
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
            val (pillText, pillFg, pillBg) = when {
                isBroken -> Triple(stringResource(R.string.dax_health_broken), palette.error, palette.errorContainer)
                isDegraded -> Triple(stringResource(R.string.dax_health_degraded), palette.warn, palette.warnContainer)
                isAbsent -> Triple(stringResource(R.string.dax_health_absent), MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHigh)
                !dax.dolbyProcessingEnabled -> Triple(stringResource(R.string.dax_health_bypassed), palette.info, palette.infoContainer)
                dax.currentDiff.entries.isNotEmpty() -> Triple(stringResource(R.string.dax_pending_edits, dax.currentDiff.entries.size), palette.warn, palette.warnContainer)
                else -> Triple(stringResource(R.string.overview_dolby_active_pill), palette.ok, palette.okContainer)
            }
            StatusPill(text = pillText, color = pillFg, containerColor = pillBg)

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
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        if (dax.isDolbyDetected && !isBroken && !isAbsent && dax.workingDocument != null) {
            TextButton(
                onClick = { haptics.click(); onOpenQuickEditor() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(AppIcons.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.dax_quick_editor_open),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun OverviewSafetyAndMicPair(
    uiState: AppUiState,
    onOpenRecoveryCenter: () -> Unit,
    onToggleUsbMic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val backup = uiState.publicBackupStatus
    val integrity = uiState.integrityReport
    val isProtected = backup.stockFileCount > 0 && !integrity.hasAlert

    AdaptiveBentoPair(
        modifier = modifier,
        first = { mod ->
            BentoCard(
                modifier = mod,
                containerColor = if (isProtected) {
                    palette.okContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                onClick = onOpenRecoveryCenter,
            ) {
                SafetyShieldIllustration(
                    isProtected = isProtected,
                    hasAlert = integrity.hasAlert,
                    modifier = Modifier.size(54.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.overview_safety_title),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        integrity.hasAlert -> stringResource(R.string.overview_safety_needs_attention)
                        backup.stockFileCount > 0 -> stringResource(
                            R.string.overview_safety_protected_desc,
                            uiState.history.size,
                        )
                        else -> stringResource(R.string.overview_safety_ready_desc)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        second = { mod ->
            val usbOn = uiState.activeConfig.usbDacMicFix
            BentoCard(
                modifier = mod,
                containerColor = if (usbOn) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                onClick = onToggleUsbMic,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    UsbMicIllustration(
                        isActive = usbOn,
                        modifier = Modifier.size(54.dp),
                    )
                    StatusPill(
                        text = if (usbOn) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                        color = if (usbOn) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                        containerColor = if (usbOn) palette.okContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.overview_usb_mic_friendly_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (usbOn) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.overview_usb_mic_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (usbOn) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewActiveTweaksCard(
    uiState: AppUiState,
    onOpenSystemTuning: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val cfg = uiState.activeConfig
    val pending = uiState.pendingSystemChangeCount

    val volStepsTag = cfg.volumeSteps?.let { stringResource(R.string.overview_tag_vol_steps, it) }
    val activeTags = buildList {
        if (volStepsTag != null) add(volStepsTag)
        cfg.mediaVolumeGain?.let { g -> add("RX ${if (g > 0) "+$g" else "$g"}") }
        cfg.micSensitivityGain?.let { g -> add("MIC ${if (g > 0) "+$g" else "$g"}") }
        when (cfg.bitDepth) {
            BitDepthOption.BIT_16 -> add("16-bit")
            BitDepthOption.BIT_24 -> add("24-bit")
            BitDepthOption.BIT_32 -> add("32-bit")
            BitDepthOption.FLOAT -> add("Float32")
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
        if (cfg.disableLimitersAndDrc) add("DRC Off")
        if (cfg.headphoneHpf4Hz) add("HPF 4 Hz")
        if (cfg.headphoneAnalogHifi) add("Analog Hi-Fi")
        if (cfg.enableHalHifiAndOffload) add("HAL Hi-Fi")
        if (cfg.directPcmRouting) add("Direct PCM")
        if (cfg.usbDacMicFix) add("USB Mic")
        if (cfg.acdbMode != AcdbModeOption.STOCK) add("ACDB")
        if (cfg.hardwareTinymixTweaks) add("ALSA")
    }

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onOpenSystemTuning,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                TonalIconContainer(
                    icon = AppIcons.Tune,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = stringResource(R.string.overview_card_tweaks_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (pending > 0) {
                            stringResource(R.string.tuning_pending_title, pending)
                        } else {
                            stringResource(R.string.overview_card_tweaks_live_sub, cfg.activeCount)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (pending > 0) palette.warn else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

        if (activeTags.isEmpty()) {
            Text(
                text = stringResource(R.string.overview_card_tweaks_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                activeTags.forEach { tag ->
                    StatusPill(
                        text = tag,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        mono = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewAudioFlingerCard(
    uiState: AppUiState,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val af = uiState.diagnostics.audioFlinger
    val primary = af.primaryThread

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onOpenDiagnostics,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                TonalIconContainer(
                    icon = AppIcons.Diagnostics,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = stringResource(R.string.overview_card_af_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = primary?.rawDeviceLabel?.ifBlank { primary.outputDevice.name }
                            ?: stringResource(R.string.diag_af_unavailable),
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val (badgeText, badgeFg, badgeBg) = when {
                af.isResampling -> Triple(stringResource(R.string.pipeline_verdict_resampling), palette.warn, palette.warnContainer)
                primary?.isActive == true -> Triple(stringResource(R.string.pipeline_verdict_active), palette.ok, palette.okContainer)
                else -> Triple(stringResource(R.string.pipeline_verdict_idle), MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHighest)
            }
            StatusPill(text = badgeText, color = badgeFg, containerColor = badgeBg)
        }

        if (primary != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OverviewMetricTile(
                    value = primary.halSampleRateHz?.let { "${it / 1000f} kHz" } ?: "—",
                    label = stringResource(R.string.diag_af_hal_rate),
                    modifier = Modifier.weight(1f),
                )
                OverviewMetricTile(
                    value = primary.halFormatLabel.ifBlank { primary.halFormatRaw.ifBlank { "—" } },
                    label = stringResource(R.string.diag_af_hal_format),
                    modifier = Modifier.weight(1f),
                )
                OverviewMetricTile(
                    value = primary.latencyMs?.let { "$it ms" } ?: "—",
                    label = stringResource(R.string.diag_af_latency),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val effectsLabel = stringResource(
                    R.string.diag_active_effects_title,
                    af.effects.count { it.isEnabled },
                    af.effects.size,
                )
                Text(
                    text = if (primary.fastMixerActive) "$effectsLabel · FastMixer" else effectsLabel,
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun OverviewMetricTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.tabularMono(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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

@Composable
private fun OverviewHardwareStackCard(
    uiState: AppUiState,
    rootLabel: String,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hw = uiState.hardware
    val codecName = hw.codecChip?.let { "${it.vendorName} ${it.chipModel}".trim() }
        ?.ifBlank { null } ?: stringResource(R.string.overview_hw_integrated)
    val ampName = hw.ampChip?.let { "${it.vendorName} ${it.chipModel}".trim() }
        ?.ifBlank { null } ?: "—"

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onOpenDiagnostics,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                TonalIconContainer(
                    icon = AppIcons.Memory,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = stringResource(R.string.overview_card_hw_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = listOf(hw.socPlatform.uppercase(), hw.deviceCodename, "Android ${hw.androidRelease}")
                            .filter { it.isNotBlank() && it != "Android " && it != "UNKNOWN" }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            StatusPill(
                text = rootLabel,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                mono = true,
            )
        }

        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AdaptiveKeyValueRow(
                label = stringResource(R.string.overview_hw_codec_label),
                value = codecName,
                monoValue = true,
            )
            AdaptiveKeyValueRow(
                label = stringResource(R.string.overview_hw_amp_label),
                value = ampName,
                monoValue = true,
            )
            AdaptiveKeyValueRow(
                label = stringResource(R.string.overview_hw_configs_label),
                value = "${hw.inventory.totalDiscoveredFiles} (${hw.inventory.mixerPaths.size} mixer)",
                monoValue = true,
            )
        }
    }
}

@Composable
private fun OverviewTinymixCard(
    uiState: AppUiState,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val report = uiState.diagnostics.tinymix
    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onOpenDiagnostics,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.overview_card_tinymix_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        if (report.total > 0) {
            TinymixVerificationGauge(report = report)
        } else {
            Text(
                text = stringResource(R.string.diag_tinymix_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OverviewQuickActionsCard(
    uiState: AppUiState,
    onRestartAudio: () -> Unit,
    onRunIntegrityCheck: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Text(
            text = stringResource(R.string.overview_card_actions_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.diag_restart_audio),
                        style = ExpressiveButtonStyle.TONAL,
                        onClick = onRestartAudio,
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.integrity_action_check_now),
                        style = ExpressiveButtonStyle.TONAL,
                        enabled = !uiState.isCheckingIntegrity,
                        onClick = onRunIntegrityCheck,
                    ),
                ),
                height = 42.dp,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            )
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.nav_diagnostics),
                        style = ExpressiveButtonStyle.OUTLINED,
                        onClick = onOpenDiagnostics,
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.nav_settings),
                        style = ExpressiveButtonStyle.OUTLINED,
                        onClick = onOpenSettings,
                    ),
                ),
                height = 40.dp,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
