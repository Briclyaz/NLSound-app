package com.nlsound.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.nlsound.app.ui.components.ExpressiveShapeBadge
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.RememberScreenFirstOpenEffect
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveEntrance
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.DolbySpatialIllustration
import com.nlsound.app.ui.infographics.SafetyShieldIllustration
import com.nlsound.app.ui.infographics.SoundWaveHeroIllustration
import com.nlsound.app.ui.infographics.UsbMicIllustration
import com.nlsound.app.ui.infographics.localizedDolbyProfileName
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.IntegrityStatus
import com.nlsound.core.root.RootManagerType

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OverviewScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    @Suppress("UNUSED_PARAMETER") pipelineSnapshot: AudioPipelineSnapshot,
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
    val expert = uiState.expertMode
    val activeCount = uiState.activeConfig.activeCount
    val screenKey = "overview"
    var showQuickEditor by rememberSaveable { mutableStateOf(false) }
    if (showQuickEditor) {
        DolbyQuickToggleSheet(dax, onDismiss = { showQuickEditor = false })
    }

    RememberScreenFirstOpenEffect(screenKey)

    val dolbyHealth = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
    }

    val heroGradient = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = surfaceStyle.heroGradientTopAlpha * 0.9f),
            MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    )

    val rootLabel = when {
        root.managerType == RootManagerType.KERNELSU -> "KernelSU"
        root.managerType == RootManagerType.APATCH -> "APatch"
        root.managerType == RootManagerType.MAGISK -> "Magisk"
        root.isRootGranted -> "Root"
        else -> "—"
    }

    val listState = rememberLazyListState()
    val hasWatchdogAlert = !root.watchdogTriggeredReason.isNullOrBlank()
    val hasIntegrityAlert = uiState.integrityReport.hasAlert
    val topBannerCount = (if (hasWatchdogAlert) 1 else 0) + (if (hasIntegrityAlert) 1 else 0)
    var previousTopBannerCount by remember { mutableIntStateOf(topBannerCount) }

    // When an async alert banner (Integrity Guard / Watchdog) inserts above the Hero card after startup,
    // LazyColumn's key-anchored scroll keeps Hero at index 1 and pushes the banner off-screen above.
    // Smoothly scroll back to index 0 whenever the user was at the top of the feed.
    LaunchedEffect(topBannerCount) {
        if (topBannerCount > previousTopBannerCount) {
            // Wait for LazyColumn layout pass so the newly inserted banner has shifted the Hero anchor.
            withFrameNanos { }
            if (listState.firstVisibleItemIndex <= topBannerCount && listState.firstVisibleItemScrollOffset < 120) {
                listState.animateScrollToItem(0)
            }
        }
        previousTopBannerCount = topBannerCount
    }

    AdaptiveContentContainer {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            var animIdx = 0

            // 1. Watchdog alert banner (only on safety trigger)
            if (hasWatchdogAlert) {
                val idx = animIdx++
                item(key = "watchdog") {
                    BentoCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .expressiveEntrance(idx, screenKey),
                        containerColor = palette.errorContainer.copy(alpha = 0.85f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ExpressiveShapeBadge(
                                icon = AppIcons.Warning,
                                kind = ExpressiveShapeKind.SOFT_BURST,
                                containerColor = palette.error.copy(alpha = 0.2f),
                                contentColor = palette.error,
                                size = 42.dp,
                                iconSize = 20.dp,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.overview_watchdog_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.error,
                                )
                                Text(
                                    text = root.watchdogTriggeredReason.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Integrity Guard alert banner (only on verified alert)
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
                    isOta -> palette.infoContainer.copy(alpha = 0.82f)
                    isAml || integrity.status == IntegrityStatus.LEGACY_CONFLICT -> palette.warnContainer.copy(alpha = 0.82f)
                    else -> palette.errorContainer.copy(alpha = 0.84f)
                }
                val culpritLabel = integrity.culpritModules.firstOrNull()?.let { "${it.name} (${it.moduleId})" }
                    ?: integrity.legacyModules.firstOrNull()?.let { "${it.name} (${it.moduleId})" }
                item(key = "integrity_alert") {
                    BentoCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .expressiveEntrance(idx, screenKey),
                        containerColor = container,
                        onClick = onOpenIntegritySheet,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SafetyShieldIllustration(
                                isProtected = false,
                                hasAlert = !isOta && !isAml && integrity.status != IntegrityStatus.LEGACY_CONFLICT,
                                isWarning = isOta || isAml || integrity.status == IntegrityStatus.LEGACY_CONFLICT,
                                modifier = Modifier.size(48.dp),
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
                                    enabled = !uiState.isRepairingIntegrity,
                                    onClick = onOpenIntegritySheet,
                                ),
                            ),
                            height = 42.dp,
                        )
                    }
                }
            }

            // 3. Expressive Acoustic Hero Card — clean, visual, human-friendly
            val heroIdx = animIdx++
            item(key = "hero") {
                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .expressiveEntrance(heroIdx, screenKey),
                    backgroundBrush = heroGradient,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    // Animated acoustic wave stage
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

                        // Top-left status pill & top-right refresh action
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                                containerColor = if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                            )

                            if (uiState.isScanningHardware) {
                                ExpressiveLoadingIndicator(size = 32.dp, contained = false)
                            } else {
                                IconButton(
                                    onClick = {
                                        haptics.click()
                                        onRefreshScan()
                                    },
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Refresh,
                                        contentDescription = stringResource(R.string.action_rescan),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Hero text & primary CTA
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = hw.displayName.ifBlank { stringResource(R.string.overview_scanning_device) },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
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

                        // Expert Mode only: subtle technical strip linking to Diagnostics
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
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.65f),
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

            // 4. Dolby Atmos Visual Card (only shown when Dolby stack is present on device or in AudioFlinger)
            val showDolbyCard = dax.isDolbyPresentOnDevice || uiState.diagnostics.audioFlinger.hasDolbyEffect
            if (showDolbyCard) {
            val dolbyIdx = animIdx++
            item(key = "dolby_card") {
                val activeProfileName = dax.workingDocument?.profiles
                    ?.firstOrNull { it.id == dax.selectedProfileId }?.name.orEmpty()
                val isBroken = dolbyHealth.severity == DolbyHealthSeverity.BROKEN
                val isDegraded = dolbyHealth.severity == DolbyHealthSeverity.DEGRADED
                val isAbsent = dolbyHealth.severity == DolbyHealthSeverity.ABSENT && !dax.isDolbyPresentOnDevice
                val isDolbyActive = dax.isDolbyDetected && dax.dolbyProcessingEnabled && !isBroken

                val cardBg = when {
                    isBroken -> palette.errorContainer.copy(alpha = 0.45f)
                    isDegraded -> palette.warnContainer.copy(alpha = 0.36f)
                    else -> MaterialTheme.colorScheme.surfaceContainer
                }

                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .expressiveEntrance(dolbyIdx, screenKey),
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
                                fontWeight = FontWeight.Bold,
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
                                color = if (isBroken) palette.error else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    if (dax.isDolbyDetected && !isBroken && !isAbsent && dax.workingDocument != null) {
                        TextButton(
                            onClick = { haptics.click(); showQuickEditor = true },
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
            }

            // 5. Visual Quick Cards Pair: Safety & Backups + USB Microphone
            val pairIdx = animIdx++
            item(key = "quick_pair") {
                val backup = uiState.publicBackupStatus
                val isProtected = backup.stockFileCount > 0 && !integrity.hasAlert
                AdaptiveBentoPair(
                    modifier = Modifier
                        .animateItem()
                        .expressiveEntrance(pairIdx, screenKey),
                    first = { mod ->
                        BentoCard(
                            modifier = mod,
                            containerColor = if (isProtected) {
                                palette.okContainer.copy(alpha = 0.34f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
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
                                fontWeight = FontWeight.Bold,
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
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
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
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.overview_usb_mic_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                )
            }
        }
    }
}
