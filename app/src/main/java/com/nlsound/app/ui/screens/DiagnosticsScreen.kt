package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.nativeClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.expressive.AdaptiveTokenFlowLayout
import com.nlsound.app.ui.components.expressive.AudioPathStepper
import com.nlsound.app.ui.components.expressive.AudioPathVerdictBadge
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.BentoInfoTile
import androidx.compose.animation.animateColorAsState
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.InfoTokenChip
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.expressiveSubTabTransition
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.DaxTextStyles
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AlignmentCheckKind
import com.nlsound.core.audio.AudioOutputDeviceType
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.TinymixCheckStatus
import com.nlsound.core.root.ConfigSourceType

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiagnosticsScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    pipelineSnapshot: AudioPipelineSnapshot,
    onRefresh: () -> Unit,
    onToggleLivePoll: (Boolean) -> Unit,
    onRestartAudio: () -> Unit,
    onExportSupportPack: () -> Unit,
    onOpenTinymixManager: () -> Unit = {},
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = cs.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            com.nlsound.app.ui.components.ExpressiveScreenTopBar(
                title = stringResource(R.string.nav_diagnostics),
                scrollBehavior = scrollBehavior,
                actions = {
                    val pollInteraction = remember { MutableInteractionSource() }
                    Surface(
                        onClick = {
                            haptics.toggle(!uiState.liveDiagnosticsPolling)
                            onToggleLivePoll(!uiState.liveDiagnosticsPolling)
                        },
                        interactionSource = pollInteraction,
                        shape = CircleShape,
                        color = if (uiState.liveDiagnosticsPolling) ext.statusSuccessContainer else cs.surfaceContainer,
                        border = BorderStroke(
                            1.dp,
                            if (uiState.liveDiagnosticsPolling) ext.statusSuccess.copy(alpha = 0.35f) else ext.cardBorder,
                        ),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .expressivePressScale(pollInteraction, pressedScale = ExpressivePressScale.COMPACT),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (uiState.liveDiagnosticsPolling) AppIcons.Pause else AppIcons.Play,
                                contentDescription = null,
                                tint = if (uiState.liveDiagnosticsPolling) ext.statusSuccess else ext.secondaryText,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = stringResource(R.string.diag_live_poll),
                                style = AppMonoTypography.caption,
                                fontWeight = FontWeight.SemiBold,
                                color = if (uiState.liveDiagnosticsPolling) ext.statusSuccess else ext.secondaryText,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Segmented control: Обзор тракта | Сырой дамп
                SegmentedPillBar(
                    options = listOf(
                        stringResource(R.string.diag_tab_overview),
                        stringResource(R.string.diag_tab_raw_dump),
                    ),
                    selectedIndex = selectedTab,
                    onSelected = { selectedTab = it },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
                )

            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    expressiveSubTabTransition(targetState - initialState, motion, animationsEnabled)
                },
                modifier = Modifier.weight(1f),
                label = "diagSubTabTransition",
            ) { tab ->
                if (tab == 0) {
                    DiagnosticsOverviewTab(
                        uiState = uiState,
                        dax = dax,
                        pipelineSnapshot = pipelineSnapshot,
                        onRefresh = onRefresh,
                        onRestartAudio = onRestartAudio,
                        onExportSupportPack = onExportSupportPack,
                        onOpenTinymixManager = onOpenTinymixManager,
                    )
                } else {
                    DiagnosticsRawDumpTab(
                        uiState = uiState,
                        dax = dax,
                    )
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiagnosticsOverviewTab(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    pipelineSnapshot: AudioPipelineSnapshot,
    onRefresh: () -> Unit,
    onRestartAudio: () -> Unit,
    onExportSupportPack: () -> Unit,
    onOpenTinymixManager: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    val surfaceStyle = LocalSurfaceStyle.current
    val haptics = rememberAppHaptics()
    val hw = uiState.hardware
    val diag = uiState.diagnostics
    val af = diag.audioFlinger
    var tinymixFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Mismatch, 2=OK, 3=Absent, 4=Invalid
    var showRawTee by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Row of 3 compact pill actions: Обновить, Архив логов, Перезапуск
        item(key = "quick_actions_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DiagActionPill(
                    label = stringResource(R.string.action_rescan),
                    icon = AppIcons.Refresh,
                    loading = uiState.isRefreshingDiagnostics,
                    enabled = !uiState.isRefreshingDiagnostics,
                    onClick = onRefresh,
                    modifier = Modifier.weight(1f),
                )
                DiagActionPill(
                    label = stringResource(R.string.diag_export_pack),
                    icon = AppIcons.Archive,
                    loading = uiState.isExportingSupportPack,
                    enabled = !uiState.isExportingSupportPack,
                    onClick = onExportSupportPack,
                    modifier = Modifier.weight(1f),
                )
                DiagActionPill(
                    label = stringResource(R.string.diag_restart_audio),
                    icon = AppIcons.Restore,
                    loading = uiState.isRestartingAudio,
                    enabled = !uiState.isRestartingAudio,
                    onClick = onRestartAudio,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 2. Live Audiotract Stepper Card (tap node to expand tags)
        item(key = "pipeline") {
            ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.diag_pipeline_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                        maxLines = 2,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    AudioPathVerdictBadge(snapshot = pipelineSnapshot)
                }
                Spacer(Modifier.height(12.dp))
                AudioPathStepper(
                    snapshot = pipelineSnapshot,
                    expandable = true,
                )
            }
        }

        // 3. Device & Hardware Identity Card — calm 2x2 Bento grid
        item(key = "device_hw") {
            ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.diag_device_identity_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                )
                Spacer(Modifier.height(10.dp))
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
                }
            }
        }

        // 4. AudioFlinger & Alignment Card
        item(key = "audioflinger") {
            ExpressiveCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = if (animationsEnabled) {
                            motion.defaultSpatialSpec()
                        } else {
                            snap()
                        },
                    ),
            ) {
                val primary = af.primaryThread
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.diag_af_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (af.isAvailable && primary != null) {
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(
                            text = primary.rawType.ifBlank { primary.threadType.name },
                            tone = if (primary.isActive) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                            showDot = primary.isActive,
                            mono = true,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (pipelineSnapshot.isDirectAlsaBypass) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.statusSuccessContainer,
                        border = BorderStroke(1.dp, ext.statusSuccess.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.diag_af_bypassed_direct_alsa),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                if (!af.isAvailable || primary == null) {
                    Text(
                        text = stringResource(R.string.diag_af_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.secondaryText,
                    )
                } else {
                    val rawRoute = primary.rawDeviceLabel.trim()
                    val hexCode = Regex("""\b(0x[0-9a-fA-F]+)\b""").find(rawRoute)?.groupValues?.get(1).orEmpty()
                    val humanRouteName = localizedDiagOutputDeviceName(primary.outputDevice)
                    val rawConstant = Regex("""\(([^)]+)\)""").find(rawRoute)?.groupValues?.get(1)?.trim().orEmpty()
                        .ifBlank {
                            rawRoute.replace(hexCode, "").trim()
                                .takeIf { it.isNotBlank() && !it.equals(humanRouteName, ignoreCase = true) }
                                .orEmpty()
                        }
                    val shortConstant = rawConstant.removePrefix("AUDIO_DEVICE_")

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Left Bento tile: Output stream
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.diag_af_output_stream),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = primary.name.ifBlank { primary.rawType },
                                    style = AppMonoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (primary.fastMixerActive) {
                                    Text(
                                        text = "FastMixer",
                                        style = DaxTextStyles.monoLabelSmall,
                                        color = ext.statusSuccess,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }

                        // Right Bento tile: Route
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.diag_af_route_short),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = humanRouteName,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (hexCode.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = cs.surfaceContainerLowest.copy(alpha = 0.72f),
                                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                                        ) {
                                            Text(
                                                text = hexCode,
                                                style = DaxTextStyles.monoLabelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                if (shortConstant.isNotBlank()) {
                                    Text(
                                        text = shortConstant,
                                        style = DaxTextStyles.monoLabelSmall,
                                        color = cs.onSurfaceVariant.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    if (af.isResampling) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.statusWarningContainer,
                            border = BorderStroke(1.dp, ext.statusWarning.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.diag_af_resampling_alert,
                                    af.resampledFromHz ?: 0,
                                    af.resampledToHz ?: 0,
                                ),
                                style = AppMonoTypography.caption,
                                color = ext.statusWarning,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    if (diag.alignmentChecks.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.diag_alignment_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            diag.alignmentChecks.forEach { check ->
                                val checkLabel = when (check.kind) {
                                    AlignmentCheckKind.SAMPLE_RATE -> stringResource(R.string.diag_align_rate)
                                    AlignmentCheckKind.BIT_DEPTH -> stringResource(R.string.diag_align_bits)
                                    AlignmentCheckKind.EFFECTS -> stringResource(R.string.diag_align_effects)
                                    AlignmentCheckKind.DIRECT_PCM -> stringResource(R.string.diag_align_direct)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = checkLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${check.expected} → ${check.actual}",
                                            style = AppMonoTypography.caption,
                                            color = ext.secondaryText,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(
                                        text = if (check.matched) {
                                            stringResource(R.string.diag_tinymix_ok)
                                        } else {
                                            stringResource(R.string.diag_tinymix_mismatch)
                                        },
                                        tone = if (check.matched) BadgeTone.SUCCESS else BadgeTone.WARNING,
                                        showDot = true,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.diag_af_effects_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurface,
                        )
                        Surface(
                            shape = CircleShape,
                            color = cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                        ) {
                            Text(
                                text = "${af.effects.count { it.isEnabled }}/${af.effects.size}",
                                style = DaxTextStyles.monoLabelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (af.effects.isEmpty()) {
                        Text(
                            text = stringResource(R.string.diag_af_effects_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.secondaryText,
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            af.effects.forEach { eff ->
                                AudioEffectPillChip(
                                    name = eff.brandLabel.ifBlank { eff.rawName },
                                    enabled = eff.isEnabled,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Compact ALSA / USB Streams & Bluetooth A2DP Bento Pair
        item(key = "streams_bt") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(surfaceStyle.bentoSpacing),
            ) {
                ExpressiveCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.GraphicEq,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        StatusBadge(
                            text = "${diag.streams.size}",
                            tone = if (diag.streams.isNotEmpty()) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                            mono = true,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.diag_streams_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 2,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (diag.streams.isEmpty()) {
                        Text(
                            text = stringResource(R.string.diag_streams_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.secondaryText,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            diag.streams.take(3).forEach { s ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (s.cardName.isNotBlank()) "${s.source} · ${s.cardName}" else s.source,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = cs.onSurface,
                                    )
                                    AdaptiveTokenFlowLayout(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalSpacing = 4.dp,
                                        verticalSpacing = 4.dp,
                                    ) {
                                        if (s.format.isNotBlank() && s.format != "-") {
                                            InfoTokenChip(value = s.format, tone = BadgeTone.PRIMARY, compact = true)
                                        }
                                        if (s.sampleRate.isNotBlank() && s.sampleRate != "-") {
                                            InfoTokenChip(value = s.sampleRate, compact = true)
                                        }
                                        if (s.channels.isNotBlank() && s.channels != "-") {
                                            InfoTokenChip(value = s.channels, compact = true)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val bt = diag.bluetooth
                ExpressiveCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Bluetooth,
                            contentDescription = null,
                            tint = cs.tertiary,
                            modifier = Modifier.size(18.dp),
                        )
                        StatusBadge(
                            text = if (bt.isConnected) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                            tone = if (bt.isConnected) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.diag_bt_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 2,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (!bt.isConnected) {
                        Text(
                            text = stringResource(R.string.diag_bt_disconnected),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.secondaryText,
                        )
                    } else {
                        AdaptiveTokenFlowLayout(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalSpacing = 4.dp,
                            verticalSpacing = 4.dp,
                        ) {
                            InfoTokenChip(
                                label = stringResource(R.string.diag_bt_codec),
                                value = bt.codecName.ifBlank { "A2DP" },
                                tone = BadgeTone.PRIMARY,
                                compact = true,
                            )
                            if (bt.sampleRate.isNotBlank() && bt.sampleRate != "-") {
                                InfoTokenChip(
                                    label = stringResource(R.string.diag_bt_rate),
                                    value = bt.sampleRate,
                                    compact = true,
                                )
                            }
                            if (bt.bitsPerSample.isNotBlank() && bt.bitsPerSample != "-") {
                                InfoTokenChip(
                                    label = stringResource(R.string.diag_bt_bits),
                                    value = bt.bitsPerSample,
                                    compact = true,
                                )
                            }
                            if (bt.channelMode.isNotBlank() && bt.channelMode != "-") {
                                InfoTokenChip(
                                    value = bt.channelMode,
                                    compact = true,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. ALSA tinymix Verification Card — Bento + MD3 Expressive (collapsible)
        item(key = "tinymix") {
            val tm = diag.tinymix
            var alsaExpanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            val effectiveFilter = when (tinymixFilter) {
                1 -> if (tm.mismatchCount > 0) 1 else 0
                2 -> if (tm.okCount > 0) 2 else 0
                3 -> if (tm.absentCount > 0) 3 else 0
                4 -> if (tm.invalidCount > 0) 4 else 0
                else -> 0
            }
            ExpressiveCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = if (animationsEnabled) {
                            motion.defaultSpatialSpec()
                        } else {
                            snap()
                        },
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            haptics.click()
                            alsaExpanded = !alsaExpanded
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.diag_tinymix_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        var showConfigGraph by remember { mutableStateOf(false) }
                        if (showConfigGraph) {
                            ActiveConfigGraphSheet(
                                graph = uiState.hardware.capabilities.configGraph,
                                onDismiss = { showConfigGraph = false },
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                            onClick = { showConfigGraph = true },
                        ) {
                            Text(
                                text = "card ${tm.cardId}",
                                style = DaxTextStyles.monoLabelSmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (tm.total > 0) {
                            Spacer(Modifier.width(4.dp))
                            val pct = ((tm.okCount * 100f) / tm.total).toInt()
                            val headerTone = when {
                                tm.absentCount > 0 || tm.invalidCount > 0 -> BadgeTone.ERROR
                                tm.mismatchCount > 0 -> BadgeTone.WARNING
                                else -> BadgeTone.SUCCESS
                            }
                            StatusBadge(
                                text = "$pct% · ${tm.okCount}/${tm.total}",
                                tone = headerTone,
                                showDot = true,
                                mono = true,
                            )
                        }
                        com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron(
                            expanded = alsaExpanded,
                            tint = cs.onSurfaceVariant,
                            size = 20.dp,
                        )
                    }
                }

                com.nlsound.app.ui.components.expressive.ExpressiveExpandable(visible = alsaExpanded) {
                    Column {
                        Spacer(Modifier.height(12.dp))

                // Interactive Bento KPI tiles (double as filters)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TinymixBentoStatTile(
                        label = stringResource(R.string.diag_tinymix_ok),
                        count = tm.okCount,
                        accent = ext.statusSuccess,
                        selected = effectiveFilter == 2,
                        animationsEnabled = animationsEnabled,
                        onClick = {
                            haptics.tick()
                            tinymixFilter = if (effectiveFilter == 2) 0 else 2
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TinymixBentoStatTile(
                        label = stringResource(R.string.diag_tinymix_mismatch),
                        count = tm.mismatchCount,
                        accent = ext.statusWarning,
                        selected = effectiveFilter == 1,
                        animationsEnabled = animationsEnabled,
                        onClick = {
                            haptics.tick()
                            tinymixFilter = if (effectiveFilter == 1) 0 else 1
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TinymixBentoStatTile(
                        label = stringResource(R.string.diag_tinymix_absent),
                        count = tm.absentCount,
                        accent = ext.statusError,
                        selected = effectiveFilter == 3,
                        animationsEnabled = animationsEnabled,
                        onClick = {
                            haptics.tick()
                            tinymixFilter = if (effectiveFilter == 3) 0 else 3
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (tm.invalidCount > 0) {
                        TinymixBentoStatTile(
                            label = stringResource(R.string.diag_status_err),
                            count = tm.invalidCount,
                            accent = ext.statusError,
                            selected = effectiveFilter == 4,
                            animationsEnabled = animationsEnabled,
                            onClick = {
                                haptics.tick()
                                tinymixFilter = if (effectiveFilter == 4) 0 else 4
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (tm.total > 0) {
                    Spacer(Modifier.height(10.dp))
                    val errorTotal = tm.absentCount + tm.invalidCount
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(cs.surfaceContainerHigh),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (tm.okCount > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(tm.okCount.toFloat())
                                    .fillMaxHeight()
                                    .background(ext.statusSuccess),
                            )
                        }
                        if (tm.mismatchCount > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(tm.mismatchCount.toFloat())
                                    .fillMaxHeight()
                                    .background(ext.statusWarning),
                            )
                        }
                        if (errorTotal > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(errorTotal.toFloat())
                                    .fillMaxHeight()
                                    .background(ext.statusError),
                            )
                        }
                    }
                }

                if (tm.rows.isNotEmpty()) {
                    if (effectiveFilter != 0) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            val resetInteraction = remember { MutableInteractionSource() }
                            Surface(
                                onClick = {
                                    haptics.tick()
                                    tinymixFilter = 0
                                },
                                interactionSource = resetInteraction,
                                shape = CircleShape,
                                color = cs.surfaceContainerHigh,
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                                modifier = Modifier.expressivePressScale(resetInteraction, pressedScale = ExpressivePressScale.COMPACT),
                            ) {
                                Text(
                                    text = stringResource(R.string.diag_filter_all, tm.total),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    val filteredRows = remember(tm.rows, effectiveFilter) {
                        when (effectiveFilter) {
                            1 -> tm.rows.filter { it.status == TinymixCheckStatus.MISMATCH }
                            2 -> tm.rows.filter { it.status == TinymixCheckStatus.OK }
                            3 -> tm.rows.filter { it.status == TinymixCheckStatus.ABSENT }
                            4 -> tm.rows.filter { it.status == TinymixCheckStatus.INVALID }
                            else -> tm.rows
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        filteredRows.take(30).forEach { row ->
                            val (tone, lbl) = when (row.status) {
                                TinymixCheckStatus.OK -> BadgeTone.SUCCESS to stringResource(R.string.diag_tinymix_ok)
                                TinymixCheckStatus.MISMATCH -> BadgeTone.WARNING to stringResource(R.string.diag_tinymix_mismatch)
                                TinymixCheckStatus.ABSENT -> BadgeTone.ERROR to stringResource(R.string.diag_tinymix_absent)
                                TinymixCheckStatus.INVALID -> BadgeTone.ERROR to stringResource(R.string.diag_status_err)
                            }
                            val (actualBg, actualFg) = when (row.status) {
                                TinymixCheckStatus.OK -> cs.surfaceContainerHighest.copy(alpha = 0.55f) to cs.onSurface
                                TinymixCheckStatus.MISMATCH -> ext.statusWarning.copy(alpha = 0.16f) to ext.statusWarning
                                TinymixCheckStatus.ABSENT, TinymixCheckStatus.INVALID -> ext.statusError.copy(alpha = 0.16f) to ext.statusError
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.surfaceContainerHigh.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = row.control,
                                            style = AppMonoTypography.small,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSurface,
                                            maxLines = 2,
                                            softWrap = true,
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            itemVerticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = cs.surfaceContainerHighest.copy(alpha = 0.55f),
                                            ) {
                                                Text(
                                                    text = row.expected,
                                                    style = DaxTextStyles.monoLabelSmall,
                                                    color = cs.onSurfaceVariant,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                            Text(
                                                text = "→",
                                                style = DaxTextStyles.monoLabelSmall,
                                                color = cs.onSurfaceVariant.copy(alpha = 0.7f),
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = actualBg,
                                            ) {
                                                Text(
                                                    text = row.actual.ifBlank { "—" },
                                                    style = DaxTextStyles.monoLabelSmall,
                                                    color = actualFg,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(
                                        text = lbl,
                                        tone = tone,
                                        showDot = row.status != TinymixCheckStatus.OK,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.diag_tinymix_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.secondaryText,
                    )
                }
                    }
                }
            }
        }

        // 7. Dolby Atmos Stack & param.tee Live Verification Card
        if (dax.isDolbyDetected) {
            item(key = "dolby_stack") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (dax.isDolbyDetected) {
                        val env = dax.env
                        val tee = dax.teeResult
                        ExpressiveCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(
                                    animationSpec = if (animationsEnabled) {
                                        motion.defaultSpatialSpec()
                                    } else {
                                        snap()
                                    },
                                ),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.diag_dolby_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (env != null) {
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(
                                        text = if (env.dapEnabled) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                                        tone = if (env.dapEnabled) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                                        showDot = env.dapEnabled,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))

                            if (env != null) {
                                val sourceLabel = when (env.externalMod.sourceType) {
                                    ConfigSourceType.NLSOUND_OVERLAY -> stringResource(R.string.diag_source_nlsound_overlay)
                                    ConfigSourceType.OEM_STOCK -> stringResource(R.string.diag_source_oem_stock)
                                    ConfigSourceType.BIND_MOUNT -> stringResource(R.string.diag_source_bind_mount, env.externalMod.moduleId.ifBlank { "ext" })
                                    ConfigSourceType.OVERLAYFS -> stringResource(R.string.diag_source_overlayfs, env.externalMod.moduleId.ifBlank { "ext" })
                                    ConfigSourceType.NOMOUNT_OR_HIDDEN -> stringResource(R.string.diag_source_hidden_mount)
                                }
                                val daxParts = env.daxVersion.ifBlank { "DAX3" }.split(" · ", limit = 2)
                                val halBadge = when {
                                    env.halInfo.startsWith("AIDL:", ignoreCase = true) -> "AIDL"
                                    env.halInfo.startsWith("HIDL:", ignoreCase = true) -> "HIDL"
                                    else -> null
                                }
                                val halValue = if (halBadge != null) env.halInfo.substringAfter(":").trim() else env.halInfo

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Max),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        BentoInfoTile(
                                            label = stringResource(R.string.diag_dolby_version),
                                            primary = daxParts[0],
                                            secondary = daxParts.getOrNull(1)?.takeIf { it.isNotBlank() },
                                            primaryMono = true,
                                            modifier = Modifier.weight(1f),
                                        )
                                        BentoInfoTile(
                                            label = stringResource(R.string.diag_dolby_source),
                                            primary = sourceLabel,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }

                                    if (env.selinuxContext.isNotBlank() || env.sqliteDbPath.isNotBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(IntrinsicSize.Max),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (env.selinuxContext.isNotBlank()) {
                                                BentoInfoTile(
                                                    label = stringResource(R.string.diag_dolby_selinux),
                                                    primary = env.selinuxContext,
                                                    primaryMono = true,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            if (env.sqliteDbPath.isNotBlank()) {
                                                BentoInfoTile(
                                                    label = stringResource(R.string.diag_dolby_sqlite),
                                                    primary = "${env.sqliteDbSizeKb} KB",
                                                    secondary = env.sqliteSignatureMd5.take(8).takeIf { it.isNotBlank() }?.let { "MD5 $it" },
                                                    primaryMono = true,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }

                                    if (halValue.isNotBlank()) {
                                        DolbyWideBentoTile(
                                            label = stringResource(R.string.diag_dolby_hal),
                                            value = halValue,
                                            badge = halBadge,
                                        )
                                    }
                                    if (env.activeXmlPath.isNotBlank()) {
                                        DolbyWideBentoTile(
                                            label = stringResource(R.string.diag_dolby_xml),
                                            value = env.activeXmlPath,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.diag_dolby_tee_header),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = cs.onSurface,
                                    )
                                    if (tee != null && tee.success) {
                                        StatusBadge(
                                            text = "${tee.parsedParams.size}",
                                            tone = BadgeTone.SUCCESS,
                                            showDot = true,
                                            mono = true,
                                        )
                                    }
                                }
                                if (tee != null && tee.success) {
                                    val rawTeeInteraction = remember { MutableInteractionSource() }
                                    val rawTeeBg by animateColorAsState(
                                        targetValue = if (showRawTee) cs.primaryContainer else cs.surfaceContainerHigh,
                                        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
                                        label = "rawTeeBg",
                                    )
                                    Surface(
                                        onClick = {
                                            haptics.tick()
                                            showRawTee = !showRawTee
                                        },
                                        interactionSource = rawTeeInteraction,
                                        shape = CircleShape,
                                        color = rawTeeBg,
                                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                                        modifier = Modifier.expressivePressScale(rawTeeInteraction, pressedScale = ExpressivePressScale.COMPACT),
                                    ) {
                                        Text(
                                            text = stringResource(if (showRawTee) R.string.action_collapse else R.string.diag_tee_show_raw),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurface,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            if (tee != null) {
                                Spacer(Modifier.height(8.dp))
                                if (!tee.success) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ext.statusErrorContainer,
                                        border = BorderStroke(1.dp, ext.statusError.copy(alpha = 0.28f)),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = tee.error.ifBlank { stringResource(R.string.msg_action_failed) },
                                            style = AppMonoTypography.caption,
                                            color = ext.statusError,
                                            modifier = Modifier.padding(10.dp),
                                        )
                                    }
                                } else if (showRawTee) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = cs.surfaceContainerLowest,
                                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = tee.lines.take(80).joinToString("\n"),
                                            style = AppMonoTypography.caption,
                                            color = cs.onSurface,
                                            modifier = Modifier
                                                .horizontalScroll(rememberScrollState())
                                                .padding(10.dp),
                                        )
                                    }
                                } else if (tee.parsedParams.isNotEmpty()) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        tee.parsedParams.entries.take(18).forEach { (k, v) ->
                                            TeeParamPillChip(key = k, value = v)
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            val teeInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    haptics.click()
                                    dax.runTeeVerification()
                                },
                                enabled = !dax.isTeeRunning,
                                interactionSource = teeInteraction,
                                shapes = ButtonDefaults.shapes(),
                                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .expressivePressScale(teeInteraction, enabled = !dax.isTeeRunning),
                            ) {
                                if (dax.isTeeRunning) {
                                    ExpressiveLoadingIndicator(size = 15.dp, contained = false)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    text = if (dax.isTeeRunning) {
                                        stringResource(R.string.diag_tee_running)
                                    } else {
                                        stringResource(R.string.diag_tee_run)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (uiState.integrityReport.passiveAudioModules.isNotEmpty()) {
            item(key = "passive_modules") {
                ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.diag_other_audio_mods_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    AdaptiveTokenFlowLayout(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalSpacing = 6.dp,
                        verticalSpacing = 6.dp,
                    ) {
                        uiState.integrityReport.passiveAudioModules.forEach { mod ->
                            InfoTokenChip(
                                label = mod.name.takeIf { it.isNotBlank() && !it.equals(mod.moduleId, ignoreCase = true) },
                                value = mod.moduleId,
                                mono = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun localizedDiagOutputDeviceName(device: AudioOutputDeviceType): String = when (device) {
    AudioOutputDeviceType.SPEAKER -> stringResource(R.string.pipeline_out_speaker)
    AudioOutputDeviceType.WIRED_HEADPHONE -> stringResource(R.string.pipeline_out_wired)
    AudioOutputDeviceType.USB_DAC -> stringResource(R.string.pipeline_out_usb_dac)
    AudioOutputDeviceType.BLUETOOTH_A2DP -> stringResource(R.string.pipeline_out_bt_a2dp)
    AudioOutputDeviceType.BLUETOOTH_BLE -> stringResource(R.string.pipeline_out_bt_ble)
    AudioOutputDeviceType.HDMI -> stringResource(R.string.pipeline_out_hdmi)
    AudioOutputDeviceType.EARPIECE -> stringResource(R.string.pipeline_out_earpiece)
    AudioOutputDeviceType.OTHER -> stringResource(R.string.pipeline_out_other)
}

@Composable
private fun DolbyWideBentoTile(
    label: String,
    value: String,
    badge: String? = null,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
                if (!badge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = cs.surfaceContainerLowest.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                    ) {
                        Text(
                            text = badge,
                            style = DaxTextStyles.monoLabelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = value,
                style = AppMonoTypography.small.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurface,
                softWrap = true,
            )
        }
    }
}

@Composable
private fun TeeParamPillChip(
    key: String,
    value: String,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = cs.surfaceContainerHigh.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = key,
                style = DaxTextStyles.monoLabelSmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = value,
                style = DaxTextStyles.monoLabelSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AudioEffectPillChip(
    name: String,
    enabled: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    Surface(
        shape = CircleShape,
        color = if (enabled) ext.statusSuccessContainer else cs.surfaceContainerHigh.copy(alpha = 0.55f),
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) ext.statusSuccess.copy(alpha = 0.30f) else cs.outlineVariant.copy(alpha = 0.28f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (enabled) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(ext.statusSuccess),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .border(1.2.dp, cs.onSurfaceVariant.copy(alpha = 0.55f), CircleShape),
                )
            }
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
                color = if (enabled) ext.statusSuccess else cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DiagActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    enabled: Boolean = true,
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
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
        modifier = modifier
            .height(38.dp)
            .expressivePressScale(interaction, enabled = enabled, pressedScale = ExpressivePressScale.COMPACT),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                ExpressiveLoadingIndicator(size = 15.dp, contained = false)
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TinymixBentoStatTile(
    label: String,
    count: Int,
    accent: Color,
    selected: Boolean,
    animationsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.14f) else cs.surfaceContainerHigh.copy(alpha = 0.55f),
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
        label = "tinymixStatBg_$label",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.45f) else cs.outlineVariant.copy(alpha = 0.25f),
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
        label = "tinymixStatBorder_$label",
    )
    Surface(
        onClick = onClick,
        enabled = count > 0 || selected,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxHeight()
            .expressivePressScale(interactionSource, pressedScale = ExpressivePressScale.COMPACT),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (count > 0) accent else cs.onSurfaceVariant.copy(alpha = 0.35f)),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium.tabularMono(),
                fontWeight = FontWeight.SemiBold,
                color = if (count > 0) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.55f),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun DiagnosticsRawDumpTab(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    var sourceIdx by remember { mutableIntStateOf(0) }
    val searchState = rememberTextFieldState()
    val searchQuery = searchState.text.toString()
    var wrapLines by remember { mutableStateOf(false) }

    val sources = buildList {
        add(stringResource(R.string.pipeline_stage_af))
        add(stringResource(R.string.diag_source_tinymix))
        if (uiState.expertMode && dax.activeXmlRaw != null) {
            add(stringResource(R.string.diag_source_dolby_xml))
        }
    }
    if (sourceIdx >= sources.size) sourceIdx = 0

    val rawText = when (sourceIdx) {
        0 -> uiState.diagnostics.audioFlinger.rawDump
        1 -> uiState.diagnostics.rawTinymixSnippet
        else -> dax.activeXmlRaw.orEmpty()
    }

    val filteredLines = remember(rawText, searchQuery) {
        val all = rawText.lines()
        val matching = if (searchQuery.isBlank()) all
        else all.filter { it.contains(searchQuery, ignoreCase = true) }
        matching.take(350)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SegmentedPillBar(
            options = sources,
            selectedIndex = sourceIdx,
            onSelected = { sourceIdx = it },
            height = 38.dp,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                state = searchState,
                modifier = Modifier.weight(1f),
                lineLimits = TextFieldLineLimits.SingleLine,
                placeholder = { Text(stringResource(R.string.diag_search_hint)) },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        val clearInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                haptics.click()
                                searchState.clearText()
                            },
                            interactionSource = clearInteraction,
                            modifier = Modifier.expressivePressScale(clearInteraction, pressedScale = ExpressivePressScale.COMPACT),
                        ) {
                            Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                shape = CircleShape,
            )
            val wrapInteraction = remember { MutableInteractionSource() }
            val animationsEnabled = rememberSystemAnimationsEnabled()
            val wrapBg by animateColorAsState(
                targetValue = if (wrapLines) cs.primaryContainer else cs.surfaceContainer,
                animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
                label = "rawWrapBg",
            )
            val wrapFg by animateColorAsState(
                targetValue = if (wrapLines) cs.primary else cs.onSurfaceVariant,
                animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
                label = "rawWrapFg",
            )
            Surface(
                onClick = {
                    haptics.click()
                    wrapLines = !wrapLines
                },
                interactionSource = wrapInteraction,
                shape = CircleShape,
                color = wrapBg,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .size(40.dp)
                    .expressivePressScale(wrapInteraction, pressedScale = ExpressivePressScale.COMPACT),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.WrapText,
                        contentDescription = stringResource(R.string.diag_toggle_wrap),
                        tint = wrapFg,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            val copyInteraction = remember { MutableInteractionSource() }
            val clipboard = androidx.compose.ui.platform.LocalClipboard.current
            Surface(
                onClick = {
                    haptics.click()
                    clipboard.nativeClipboardManager.setPrimaryClip(
                        ClipData.newPlainText(
                            context.getString(R.string.diag_raw_dump_clip_label),
                            filteredLines.joinToString("\n"),
                        ),
                    )
                },
                interactionSource = copyInteraction,
                shape = CircleShape,
                color = cs.surfaceContainer,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .size(40.dp)
                    .expressivePressScale(copyInteraction, pressedScale = ExpressivePressScale.COMPACT),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.Copy,
                        contentDescription = stringResource(R.string.action_copy),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainerLowest,
            border = BorderStroke(1.dp, ext.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()
            val contentModifier = if (wrapLines) {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
                    .padding(12.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
                    .horizontalScroll(hScroll)
                    .padding(12.dp)
            }
            Text(
                text = if (filteredLines.isEmpty()) stringResource(R.string.diag_raw_empty) else filteredLines.joinToString("\n"),
                style = AppMonoTypography.caption,
                color = cs.onSurface,
                modifier = contentModifier,
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}
