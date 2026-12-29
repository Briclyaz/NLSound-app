package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.OverviewCardId
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.expressive.AcousticWaveCanvas
import com.nlsound.app.ui.components.expressive.AudioPathStepper
import com.nlsound.app.ui.components.expressive.AudioPathVerdictBadge
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.BentoInfoTile
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.ExpressiveMotionSpecs
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.DaxTextStyles
import com.nlsound.app.ui.infographics.DolbySpatialIllustration
import com.nlsound.app.ui.infographics.TinymixVerificationGauge
import com.nlsound.app.ui.infographics.localizedDolbyProfileName
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.SampleRateOption
import com.nlsound.core.root.DolbyHealthReport
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.IntegrityReport
import com.nlsound.core.root.IntegrityStatus
import com.nlsound.core.root.RootManagerType

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
    onSetOverviewCards: (List<OverviewCardId>) -> Unit,
    onResetOverviewCards: () -> Unit,
) {
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val hw = uiState.hardware
    val root = uiState.rootStatus
    val expert = uiState.expertMode
    val activeCount = uiState.activeConfig.activeCount
    val showDolbyCard = dax.isDolbyPresentOnDevice || uiState.diagnostics.audioFlinger.hasDolbyEffect

    var showCustomizeSheet by rememberSaveable { mutableStateOf(false) }
    var integrityBannerDismissed by rememberSaveable { mutableStateOf(false) }

    val integrity = uiState.integrityReport
    LaunchedEffect(integrity.hasAlert, integrity.totalActiveIssueCount, integrity.status) {
        if (integrity.hasAlert) {
            integrityBannerDismissed = false
        }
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

    val dolbyHealth = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig, uiState.hardware.propTruth) {
        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig, uiState.hardware.propTruth)
    }

    val rootBaseLabel = root.mountEnv.rootType.ifBlank {
        when {
            root.managerType == RootManagerType.KERNELSU -> "KernelSU"
            root.managerType == RootManagerType.APATCH -> "APatch"
            root.managerType == RootManagerType.MAGISK -> "Magisk"
            root.isRootGranted -> "Root"
            else -> "—"
        }
    }
    val mountSuffix = when (root.mountEnv.strategy) {
        com.nlsound.core.audio.MountStrategy.NOMOUNT_VFS -> "NoMount"
        com.nlsound.core.audio.MountStrategy.METAMODULE ->
            root.mountEnv.metamoduleName ?: root.mountEnv.metamoduleId ?: "Meta"
        com.nlsound.core.audio.MountStrategy.MAGISK_NATIVE -> null
        com.nlsound.core.audio.MountStrategy.BIND_FALLBACK ->
            if (root.isRootGranted) "Bind" else null
    }
    val rootLabel = if (mountSuffix != null && rootBaseLabel != "—") {
        "$rootBaseLabel · $mountSuffix"
    } else {
        rootBaseLabel
    }

    val listState = rememberLazyListState()
    val hasWatchdogAlert = !root.watchdogTriggeredReason.isNullOrBlank()
    val showDockedIntegrityBanner = integrity.hasAlert && !integrityBannerDismissed

    val visibleCards = remember(uiState.overviewCards, showDolbyCard) {
        uiState.overviewCards.filter { it != OverviewCardId.DOLBY_STUDIO || showDolbyCard }
    }

    AdaptiveContentContainer {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. Watchdog boot-safety banner (only on rare watchdog recovery trigger)
                if (hasWatchdogAlert) {
                    item(key = "watchdog") {
                        ExpressiveCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            containerColor = ext.statusErrorContainer,
                            borderColor = ext.statusError.copy(alpha = 0.32f),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ext.statusError.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Warning,
                                        contentDescription = null,
                                        tint = ext.statusError,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.overview_watchdog_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ext.statusError,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = root.watchdogTriggeredReason.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onErrorContainer,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Hero Device & Acoustic Wave Card
                item(key = "hero") {
                    OverviewHeroCard(
                        deviceName = hw.displayName.ifBlank { stringResource(R.string.overview_scanning_device) },
                        activeCount = activeCount,
                        isPlaying = pipelineSnapshot.isPlaying,
                        isScanning = uiState.isScanningHardware,
                        expertMeta = if (expert) {
                            listOf(
                                rootLabel,
                                hw.socPlatform.uppercase(),
                                hw.codecChip?.chipModel.orEmpty(),
                                "${hw.inventory.totalDiscoveredFiles} cfg",
                            ).filter { it.isNotBlank() && it != "—" && it != "UNKNOWN" }.joinToString(" · ")
                        } else {
                            ""
                        },
                        onOpenCustomize = { showCustomizeSheet = true },
                        onRefreshScan = onRefreshScan,
                        onOpenDiagnostics = onOpenDiagnostics,
                        onOpenSystemTuning = onOpenSystemTuning,
                        modifier = Modifier.animateItem(),
                    )
                }

                // 3. Customizable Interactive & Live-Telemetry Overview Cards
                items(items = visibleCards, key = { it.name }, contentType = { it.name }) { cardId ->
                    val itemMod = Modifier.animateItem()
                    when (cardId) {
                        OverviewCardId.DOLBY_STUDIO -> {
                            OverviewDolbyCard(
                                dax = dax,
                                dolbyHealth = dolbyHealth,
                                onOpenDolbyStudio = onOpenDolbyStudio,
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
                            OverviewAudioPathCard(
                                snapshot = pipelineSnapshot,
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
                    }
                }

                // 4. Customize cards footer pill
                item(key = "customize_footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        OverviewActionPillButton(
                            icon = AppIcons.Layers,
                            label = stringResource(R.string.overview_customize_action),
                            onClick = { showCustomizeSheet = true },
                            containerColor = cs.surfaceContainerHigh,
                        )
                    }
                }
            }

            // 5. Non-overlapping docked integrity banner above the bottom navigation bar
            AnimatedVisibility(
                visible = showDockedIntegrityBanner,
                enter = if (animationsEnabled) {
                    expandVertically(ExpressiveMotionSpecs.spatialSpring()) + fadeIn()
                } else {
                    fadeIn(snap<Float>())
                },
                exit = if (animationsEnabled) {
                    shrinkVertically(ExpressiveMotionSpecs.spatialSpring()) + fadeOut()
                } else {
                    fadeOut(snap<Float>())
                },
            ) {
                DockedIntegrityBanner(
                    integrity = integrity,
                    isRepairing = uiState.isRepairingIntegrity,
                    onOpenDetails = {
                        haptics.click()
                        onOpenIntegritySheet()
                    },
                    onDismiss = {
                        haptics.click()
                        integrityBannerDismissed = true
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun OverviewHeroCard(
    deviceName: String,
    activeCount: Int,
    isPlaying: Boolean,
    isScanning: Boolean,
    expertMeta: String,
    onOpenCustomize: () -> Unit,
    onRefreshScan: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSystemTuning: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val haptics = rememberAppHaptics()
    val ctaInteraction = remember { MutableInteractionSource() }

    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
    ) {
        // Top row: enhanced status badge + 2 circular icon buttons (36.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusBadge(
                text = if (activeCount > 0) {
                    stringResource(R.string.overview_status_enhanced_pill, activeCount)
                } else {
                    stringResource(R.string.overview_status_stock_pill)
                },
                tone = if (activeCount > 0) BadgeTone.PRIMARY else BadgeTone.NEUTRAL,
                showDot = activeCount > 0,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularIconChipButton(
                    icon = AppIcons.Layers,
                    contentDescription = stringResource(R.string.overview_customize_title),
                    onClick = onOpenCustomize,
                )
                if (isScanning) {
                    Box(
                        modifier = Modifier.size(36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveLoadingIndicator(size = 24.dp, contained = false)
                    }
                } else {
                    CircularIconChipButton(
                        icon = AppIcons.Refresh,
                        contentDescription = stringResource(R.string.action_rescan),
                        onClick = onRefreshScan,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Device Model Headline + Subtitle
        Text(
            text = deviceName,
            style = MaterialTheme.typography.headlineMedium,
            color = cs.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (activeCount == 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.overview_hero_subtitle_stock),
                style = MaterialTheme.typography.bodySmall,
                color = ext.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (expertMeta.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            val metaInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = {
                    haptics.click()
                    onOpenDiagnostics()
                },
                interactionSource = metaInteraction,
                shape = CircleShape,
                color = cs.surfaceContainer,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier.expressivePressScale(metaInteraction, pressedScale = ExpressivePressScale.COMPACT),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = expertMeta,
                        style = AppMonoTypography.caption,
                        color = ext.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = ext.secondaryText,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Center live acoustic wave
        AcousticWaveCanvas(
            isPlaying = isPlaying,
            height = 76.dp,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(14.dp))

        // Bottom primary pill CTA
        Button(
            onClick = {
                haptics.click()
                onOpenSystemTuning()
            },
            interactionSource = ctaInteraction,
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.buttonColors(
                containerColor = cs.primary,
                contentColor = cs.onPrimary,
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .expressivePressScale(ctaInteraction),
        ) {
            Icon(
                imageVector = AppIcons.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.overview_btn_tune_system),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CircularIconChipButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptics.click()
            onClick()
        },
        interactionSource = interaction,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
        modifier = Modifier
            .size(36.dp)
            .expressivePressScale(interaction, pressedScale = ExpressivePressScale.COMPACT),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewDolbyCard(
    dax: DaxTuneStateHolder,
    dolbyHealth: DolbyHealthReport,
    onOpenDolbyStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val activeProfileName = dax.workingDocument?.profiles
        ?.firstOrNull { it.id == dax.selectedProfileId }?.name.orEmpty()
    val activeTuning = dax.realActiveTuningName
    val isBroken = dolbyHealth.severity == DolbyHealthSeverity.BROKEN
    val isDegraded = dolbyHealth.severity == DolbyHealthSeverity.DEGRADED
    val isAbsent = dolbyHealth.severity == DolbyHealthSeverity.ABSENT && !dax.isDolbyPresentOnDevice
    val isDolbyActive = dax.isDolbyDetected && dax.dolbyProcessingEnabled && !isBroken

    val cardBg = when {
        isBroken -> ext.statusErrorContainer
        isDegraded -> ext.statusWarningContainer
        else -> cs.surfaceContainerLow
    }
    val cardBorder = when {
        isBroken -> ext.statusError.copy(alpha = 0.30f)
        isDegraded -> ext.statusWarning.copy(alpha = 0.28f)
        else -> ext.cardBorder
    }

    val (badgeText, badgeTone, badgeDot) = when {
        isBroken -> Triple(stringResource(R.string.dax_health_broken), BadgeTone.ERROR, true)
        isDegraded -> Triple(stringResource(R.string.dax_health_degraded), BadgeTone.WARNING, true)
        isAbsent -> Triple(stringResource(R.string.dax_health_absent), BadgeTone.NEUTRAL, false)
        !dax.dolbyProcessingEnabled -> Triple(stringResource(R.string.dax_health_bypassed), BadgeTone.INFO, false)
        dax.currentDiff.entries.isNotEmpty() -> Triple(stringResource(R.string.dax_pending_edits, dax.currentDiff.entries.size), BadgeTone.WARNING, true)
        else -> Triple(stringResource(R.string.overview_dolby_active_pill), BadgeTone.SUCCESS, true)
    }

    val subtitle = when {
        isBroken -> stringResource(R.string.dax_overview_broken_hint)
        isAbsent -> stringResource(R.string.dax_overview_absent_hint)
        !dax.dolbyProcessingEnabled -> stringResource(R.string.overview_dolby_paused_hint)
        activeProfileName.isNotBlank() -> listOf(localizedDolbyProfileName(activeProfileName), activeTuning)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        else -> stringResource(R.string.overview_dolby_ready_hint)
    }

    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = cardBg,
        borderColor = cardBorder,
        onClick = onOpenDolbyStudio,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DolbySpatialIllustration(
                isActive = isDolbyActive,
                isBroken = isBroken,
                modifier = Modifier.size(44.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.dolby_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    StatusBadge(
                        text = badgeText,
                        tone = badgeTone,
                        showDot = badgeDot,
                    )
                }

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isBroken) ext.statusError else ext.secondaryText,
                    maxLines = if (isBroken || isAbsent) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (dax.isDolbyDetected) {
                ExpressiveSwitch(
                    checked = dax.dolbyProcessingEnabled,
                    enabled = !dax.isTogglingDolby && !isBroken,
                    onCheckedChange = { next -> dax.toggleDolbyProcessing(next) },
                )
            } else {
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = if (isBroken) ext.statusError else ext.secondaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OverviewSafetyAndMicPair(
    uiState: AppUiState,
    onOpenRecoveryCenter: () -> Unit,
    onToggleUsbMic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val ext = MaterialTheme.extendedColors
    val surfaceStyle = LocalSurfaceStyle.current
    val backup = uiState.publicBackupStatus
    val integrity = uiState.integrityReport
    val isProtected = backup.stockFileCount > 0 && !integrity.hasAlert
    val usbOn = uiState.activeConfig.usbDacMicFix
    val isTogglingUsbMic = uiState.isTogglingUsbMic

    val shieldAccent = when {
        integrity.hasAlert -> ext.statusWarning
        isProtected -> ext.statusSuccess
        else -> cs.onSurfaceVariant
    }
    val shieldBg = when {
        integrity.hasAlert -> ext.statusWarningContainer
        isProtected -> ext.statusSuccessContainer
        else -> cs.surfaceContainer
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(surfaceStyle.bentoSpacing),
    ) {
        // Left Bento Tile: Protection & Backups
        ExpressiveCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(14.dp),
            onClick = onOpenRecoveryCenter,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(surfaceStyle.iconContainerRadius))
                        .background(shieldBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Shield,
                        contentDescription = null,
                        tint = shieldAccent,
                        modifier = Modifier.size(19.dp),
                    )
                }
                if (integrity.hasAlert) {
                    StatusBadge(
                        text = "${integrity.totalActiveIssueCount}",
                        tone = BadgeTone.WARNING,
                        showDot = true,
                        mono = true,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.overview_safety_title),
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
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
                color = if (integrity.hasAlert) ext.statusWarning else ext.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Right Bento Tile: USB-DAC Microphone
        ExpressiveCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            containerColor = if (usbOn) cs.surfaceContainer else cs.surfaceContainerLow,
            borderColor = if (usbOn) cs.primary.copy(alpha = 0.36f) else ext.cardBorder,
            contentPadding = PaddingValues(14.dp),
            onClick = { if (!isTogglingUsbMic) onToggleUsbMic() },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(surfaceStyle.iconContainerRadius))
                        .background(if (usbOn) cs.primaryContainer else cs.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Mic,
                        contentDescription = null,
                        tint = if (usbOn) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
                AnimatedContent(
                    targetState = isTogglingUsbMic,
                    transitionSpec = {
                        (
                            fadeIn(motion.fastEffectsSpec()) +
                                scaleIn(initialScale = 0.8f, animationSpec = motion.fastSpatialSpec())
                            ).togetherWith(
                            fadeOut(motion.fastEffectsSpec()) +
                                scaleOut(targetScale = 0.8f, animationSpec = motion.fastSpatialSpec()),
                        )
                    },
                    contentAlignment = Alignment.CenterEnd,
                    label = "usbMicStatusBadge",
                ) { applying ->
                    if (applying) {
                        ExpressiveLoadingIndicator(
                            size = 28.dp,
                            contained = true,
                            color = cs.primary,
                            containerColor = cs.primaryContainer,
                        )
                    } else {
                        StatusBadge(
                            text = if (usbOn) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                            tone = if (usbOn) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                            showDot = usbOn,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.overview_usb_mic_friendly_title),
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.overview_usb_mic_hint),
                style = MaterialTheme.typography.bodySmall,
                color = ext.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OverviewAudioPathCard(
    snapshot: AudioPipelineSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.pipeline_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            AudioPathVerdictBadge(snapshot = snapshot)
        }

        Spacer(Modifier.height(12.dp))

        AudioPathStepper(
            snapshot = snapshot,
            expandable = false,
        )
    }
}

@Composable
private fun OverviewActionPillButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptics.click()
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
        modifier = modifier
            .height(40.dp)
            .expressivePressScale(interaction, enabled = enabled, pressedScale = ExpressivePressScale.COMPACT),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DockedIntegrityBanner(
    integrity: IntegrityReport,
    isRepairing: Boolean,
    onOpenDetails: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
    val isOta = integrity.status == IntegrityStatus.OTA_DETECTED
    val isAml = integrity.status == IntegrityStatus.AML_MERGED
    val isWarn = isAml || integrity.status == IntegrityStatus.LEGACY_CONFLICT

    val accent = when {
        isOta -> ext.statusInfo
        isWarn -> ext.statusWarning
        else -> ext.statusError
    }
    val container = when {
        isOta -> ext.statusInfoContainer
        isWarn -> ext.statusWarningContainer
        else -> ext.statusErrorContainer
    }
    val title = when {
        isOta -> stringResource(R.string.integrity_banner_title_ota)
        isAml -> stringResource(R.string.integrity_banner_title_aml)
        integrity.status == IntegrityStatus.LEGACY_CONFLICT -> stringResource(R.string.integrity_banner_title_legacy)
        else -> stringResource(R.string.integrity_banner_title_tampered)
    }
    val culpritName = integrity.culpritModules.firstOrNull()?.name
        ?: integrity.legacyModules.firstOrNull()?.name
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

    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onOpenDetails,
        interactionSource = interaction,
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
        modifier = modifier
            .fillMaxWidth()
            .expressivePressScale(interaction, pressedScale = ExpressivePressScale.CARD),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isOta) AppIcons.Info else AppIcons.Warning,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = "$title · $compactSummary",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.18f),
            ) {
                Text(
                    text = stringResource(
                        if (isOta) R.string.integrity_action_rebase_short else R.string.dax_health_open_system_tweaks,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            val dismissInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = onDismiss,
                interactionSource = dismissInteraction,
                shape = CircleShape,
                color = Color.Transparent,
                modifier = Modifier
                    .size(26.dp)
                    .expressivePressScale(dismissInteraction, pressedScale = ExpressivePressScale.COMPACT),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewActiveTweaksCard(
    uiState: AppUiState,
    onOpenSystemTuning: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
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
        if (cfg.hasPerRoutePcmOverrides) add("Per-Output PCM")
        if (cfg.disableLimitersAndDrc) add("DRC Off")
        if (cfg.headphoneHpf4Hz) add("HPF 4 Hz")
        if (cfg.headphoneAnalogHifi) add("Analog Hi-Fi")
        if (cfg.enableHalHifiAndOffload) add("HAL Hi-Fi")
        if (cfg.directPcmRouting) add("Direct PCM")
        if (cfg.usbDacMicFix) add("USB Mic")
        if (cfg.acdbMode != AcdbModeOption.STOCK) add("ACDB")
        if (cfg.hardwareTinymixTweaks) add("ALSA")
    }

    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onOpenSystemTuning,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.overview_card_tweaks_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (pending > 0) {
                        stringResource(R.string.tuning_pending_title, pending)
                    } else {
                        stringResource(R.string.overview_card_tweaks_live_sub, cfg.activeCount)
                    },
                    style = MaterialTheme.typography.bodySmall.tabularMono(),
                    color = if (pending > 0) ext.statusWarning else ext.secondaryText,
                    maxLines = 1,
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

        Spacer(Modifier.height(10.dp))

        if (activeTags.isEmpty()) {
            Text(
                text = stringResource(R.string.overview_card_tweaks_empty),
                style = MaterialTheme.typography.bodySmall,
                color = ext.secondaryText,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                activeTags.forEach { tag ->
                    StatusBadge(
                        text = tag,
                        tone = BadgeTone.PRIMARY,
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
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val af = uiState.diagnostics.audioFlinger
    val primary = af.primaryThread

    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onOpenDiagnostics,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.overview_card_af_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = primary?.rawDeviceLabel?.ifBlank { primary.outputDevice.name }
                        ?: stringResource(R.string.diag_af_unavailable),
                    style = AppMonoTypography.caption,
                    color = ext.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            val (badgeText, badgeTone) = when {
                af.isResampling -> stringResource(R.string.pipeline_verdict_resampling) to BadgeTone.WARNING
                primary?.isActive == true -> stringResource(R.string.pipeline_verdict_active) to BadgeTone.SUCCESS
                else -> stringResource(R.string.pipeline_verdict_idle) to BadgeTone.NEUTRAL
            }
            StatusBadge(text = badgeText, tone = badgeTone, showDot = primary?.isActive == true)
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
                    style = AppMonoTypography.caption,
                    color = ext.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = ext.secondaryText,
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
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = AppMonoTypography.body,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.extendedColors.secondaryText,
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
    val cs = MaterialTheme.colorScheme
    val hw = uiState.hardware
    val platformPrimary = listOf(hw.socPlatform.uppercase(), hw.deviceCodename)
        .filter { it.isNotBlank() && !it.equals("UNKNOWN", ignoreCase = true) }
        .joinToString(" · ")
        .ifBlank { "—" }
    val platformSecondary = hw.androidRelease.takeIf { it.isNotBlank() }?.let { "Android $it" }
    val codecLabel = hw.codecChip?.let { "${it.vendorName} ${it.chipModel}".trim() }.orEmpty()
    val ampLabel = hw.ampChip?.let { "${it.vendorName} ${it.chipModel}".trim() }.orEmpty()
    val audioPrimary = codecLabel.ifBlank {
        ampLabel.ifBlank { stringResource(R.string.overview_hw_integrated) }
    }
    val audioSecondary = if (codecLabel.isNotBlank()) ampLabel.takeIf { it.isNotBlank() } else null

    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onOpenDiagnostics,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.overview_card_hw_title),
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            StatusBadge(
                text = rootLabel,
                tone = when (uiState.rootStatus.mountEnv.strategy) {
                    com.nlsound.core.audio.MountStrategy.NOMOUNT_VFS,
                    com.nlsound.core.audio.MountStrategy.METAMODULE,
                    -> BadgeTone.SUCCESS
                    com.nlsound.core.audio.MountStrategy.BIND_FALLBACK ->
                        if (uiState.rootStatus.isRootGranted) BadgeTone.WARNING else BadgeTone.PRIMARY
                    else -> BadgeTone.PRIMARY
                },
                mono = true,
            )
        }

        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BentoInfoTile(
                    label = stringResource(R.string.diag_device_name),
                    primary = hw.displayName.ifBlank { "—" },
                    modifier = Modifier.weight(1f),
                )
                BentoInfoTile(
                    label = stringResource(R.string.diag_device_sku),
                    primary = hw.model.ifBlank { hw.deviceCodename.ifBlank { "—" } },
                    primaryMono = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BentoInfoTile(
                    label = stringResource(R.string.diag_device_platform),
                    primary = platformPrimary,
                    secondary = platformSecondary,
                    modifier = Modifier.weight(1f),
                )
                BentoInfoTile(
                    label = stringResource(R.string.diag_device_audio_hw),
                    primary = audioPrimary,
                    secondary = audioSecondary,
                    modifier = Modifier.weight(1f),
                )
            }
            var showConfigGraph by remember { mutableStateOf(false) }
            if (showConfigGraph) {
                ActiveConfigGraphSheet(
                    graph = hw.capabilities.configGraph,
                    onDismiss = { showConfigGraph = false },
                )
            }
            val haptics = rememberAppHaptics()
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                onClick = {
                    haptics.click()
                    showConfigGraph = true
                },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.overview_hw_configs_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = hw.inventory.totalDiscoveredFiles.toString(),
                            style = AppMonoTypography.small.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = cs.surfaceContainerLowest.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                        ) {
                            Text(
                                text = "${hw.inventory.mixerPaths.size} mixer",
                                style = DaxTextStyles.monoLabelSmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Icon(
                            imageVector = AppIcons.ChevronRight,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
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
    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onOpenDiagnostics,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.overview_card_tinymix_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.extendedColors.secondaryText,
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
                color = MaterialTheme.extendedColors.secondaryText,
            )
        }
    }
}
