package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.expressive.AudioPathStepper
import com.nlsound.app.ui.components.expressive.AudioPathVerdictBadge
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.KeyValueMonoRow
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.expressiveSubTabTransition
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.core.audio.AlignmentCheckKind
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.TinymixCheckStatus
import com.nlsound.core.root.ConfigSourceType

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiagnosticsScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    pipelineSnapshot: AudioPipelineSnapshot,
    onRefresh: () -> Unit,
    onToggleLivePoll: (Boolean) -> Unit,
    onRestartAudio: () -> Unit,
    onExportSupportPack: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors

    AdaptiveContentContainer {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top title row + Auto 3s live polling toggle pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 16.dp, top = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.nav_diagnostics),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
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
                    modifier = Modifier.expressivePressScale(pollInteraction, pressedScale = 0.95f),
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
            }

            // Segmented control: Обзор тракта | Сырой дамп
            SegmentedPillBar(
                options = listOf(
                    stringResource(R.string.diag_tab_overview),
                    stringResource(R.string.diag_tab_raw_dump),
                ),
                selectedIndex = selectedTab,
                onSelected = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp),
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

@Composable
private fun DiagnosticsOverviewTab(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    pipelineSnapshot: AudioPipelineSnapshot,
    onRefresh: () -> Unit,
    onRestartAudio: () -> Unit,
    onExportSupportPack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val surfaceStyle = LocalSurfaceStyle.current
    val haptics = rememberAppHaptics()
    val hw = uiState.hardware
    val diag = uiState.diagnostics
    val af = diag.audioFlinger
    var tinymixFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Mismatch, 2=OK, 3=Absent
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
                    onClick = onExportSupportPack,
                    modifier = Modifier.weight(1f),
                )
                DiagActionPill(
                    label = stringResource(R.string.diag_restart_audio),
                    icon = AppIcons.Restore,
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
                        text = stringResource(R.string.pipeline_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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

        // 3. Device & Hardware Identity Card
        item(key = "device_hw") {
            ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.diag_device_identity_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                KeyValueMonoRow(
                    label = stringResource(R.string.diag_device_name),
                    value = hw.displayName,
                )
                if (hw.model.isNotBlank() && !hw.model.equals(hw.displayName, ignoreCase = true)) {
                    KeyValueMonoRow(
                        label = stringResource(R.string.diag_device_sku),
                        value = hw.model,
                    )
                }
                KeyValueMonoRow(
                    label = stringResource(R.string.diag_device_platform),
                    value = listOf(hw.socPlatform.uppercase(), hw.deviceCodename, "Android ${hw.androidRelease}")
                        .filter { it.isNotBlank() && it != "Android " }
                        .joinToString(" · "),
                )
                KeyValueMonoRow(
                    label = stringResource(R.string.diag_device_audio_hw),
                    value = listOfNotNull(
                        hw.codecChip?.let { "${it.vendorName} ${it.chipModel}".trim() },
                        hw.ampChip?.let { "${it.vendorName} ${it.chipModel}".trim() },
                    ).joinToString(" · ").ifBlank { stringResource(R.string.overview_hw_integrated) },
                    maxValueLines = 2,
                )
            }
        }

        // 4. AudioFlinger & Alignment Card
        item(key = "audioflinger") {
            ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                val primary = af.primaryThread
                Text(
                    text = stringResource(R.string.diag_af_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = primary.name.ifBlank { primary.rawType },
                            style = AppMonoTypography.body,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(
                            text = primary.rawType.ifBlank { primary.threadType.name },
                            tone = if (primary.isActive) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                            showDot = primary.isActive,
                            mono = true,
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    KeyValueMonoRow(
                        label = stringResource(R.string.diag_af_hal_rate),
                        value = primary.halSampleRateHz?.let { "${it / 1000f} kHz ($it Hz)" } ?: "—",
                    )
                    KeyValueMonoRow(
                        label = stringResource(R.string.diag_af_hal_format),
                        value = primary.halFormatLabel.ifBlank { primary.halFormatRaw.ifBlank { "—" } },
                    )
                    KeyValueMonoRow(
                        label = stringResource(R.string.diag_af_device),
                        value = primary.rawDeviceLabel.ifBlank { primary.outputDevice.name },
                    )
                    KeyValueMonoRow(
                        label = stringResource(R.string.diag_af_latency),
                        value = buildString {
                            append(primary.latencyMs?.let { "$it ms" } ?: "—")
                            if (primary.fastMixerActive) append(" · FastMixer")
                        },
                    )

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
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = ext.dividerSubtle)
                        Spacer(Modifier.height(10.dp))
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
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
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

                    if (af.effects.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = ext.dividerSubtle)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(
                                R.string.diag_active_effects_title,
                                af.effects.count { it.isEnabled },
                                af.effects.size,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            af.effects.take(8).forEach { eff ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = eff.brandLabel.ifBlank { eff.rawName },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(
                                        text = if (eff.isEnabled) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                                        tone = if (eff.isEnabled) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                                        showDot = eff.isEnabled,
                                    )
                                }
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.GraphicEq,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.diag_streams_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (diag.streams.isEmpty()) {
                        Text(
                            text = stringResource(R.string.diag_streams_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.secondaryText,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            diag.streams.take(3).forEach { s ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = "${s.source} · ${s.cardName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = listOf(s.format, s.sampleRate, s.channels)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = AppMonoTypography.caption,
                                        color = cs.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = AppIcons.Bluetooth,
                                contentDescription = null,
                                tint = cs.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.pipeline_out_bt_a2dp),
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StatusBadge(
                            text = if (bt.isConnected) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                            tone = if (bt.isConnected) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (!bt.isConnected) {
                        Text(
                            text = stringResource(R.string.diag_bt_disconnected),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.secondaryText,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        KeyValueMonoRow(stringResource(R.string.diag_bt_codec), bt.codecName.ifBlank { "A2DP" })
                        KeyValueMonoRow(stringResource(R.string.diag_bt_rate), bt.sampleRate.ifBlank { "—" })
                        KeyValueMonoRow(stringResource(R.string.diag_bt_bits), bt.bitsPerSample.ifBlank { "—" })
                    }
                }
            }
        }

        // 6. Compact ALSA tinymix Card
        item(key = "tinymix") {
            val tm = diag.tinymix
            ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.diag_tinymix_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "card ${tm.cardId}",
                            style = AppMonoTypography.caption,
                            color = ext.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (tm.total > 0) {
                        val pct = ((tm.okCount * 100f) / tm.total).toInt()
                        StatusBadge(
                            text = "$pct% · ${tm.okCount}/${tm.total}",
                            tone = if (tm.mismatchCount == 0 && tm.absentCount == 0) BadgeTone.SUCCESS else BadgeTone.WARNING,
                            mono = true,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Compact single-row inline counters: ● OK, ● Расхождение, ● Нет
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TinymixInlineCounter(stringResource(R.string.diag_tinymix_ok), tm.okCount, ext.statusSuccess)
                    TinymixInlineCounter(stringResource(R.string.diag_tinymix_mismatch), tm.mismatchCount, ext.statusWarning)
                    TinymixInlineCounter(stringResource(R.string.diag_tinymix_absent), tm.absentCount, ext.statusError)
                }

                if (tm.total > 0) {
                    Spacer(Modifier.height(8.dp))
                    // Slim stacked verification bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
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
                        if (tm.absentCount > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(tm.absentCount.toFloat())
                                    .fillMaxHeight()
                                    .background(ext.statusError),
                            )
                        }
                    }
                }

                if (tm.rows.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val filterLabels = listOf(
                            stringResource(R.string.diag_filter_all, tm.total),
                            "${stringResource(R.string.diag_tinymix_mismatch)} (${tm.mismatchCount})",
                            "${stringResource(R.string.diag_tinymix_ok)} (${tm.okCount})",
                            "${stringResource(R.string.diag_tinymix_absent)} (${tm.absentCount})",
                        )
                        filterLabels.forEachIndexed { idx, lbl ->
                            val active = tinymixFilter == idx
                            Surface(
                                onClick = {
                                    haptics.tick()
                                    tinymixFilter = idx
                                },
                                shape = CircleShape,
                                color = if (active) cs.primaryContainer else cs.surfaceContainer,
                                border = BorderStroke(1.dp, if (active) cs.primary.copy(alpha = 0.4f) else ext.cardBorder),
                            ) {
                                Text(
                                    text = lbl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) cs.onPrimaryContainer else ext.secondaryText,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    val filteredRows = remember(tm.rows, tinymixFilter) {
                        when (tinymixFilter) {
                            1 -> tm.rows.filter { it.status == TinymixCheckStatus.MISMATCH }
                            2 -> tm.rows.filter { it.status == TinymixCheckStatus.OK }
                            3 -> tm.rows.filter { it.status == TinymixCheckStatus.ABSENT }
                            else -> tm.rows
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        filteredRows.take(30).forEach { row ->
                            val (tone, lbl) = when (row.status) {
                                TinymixCheckStatus.OK -> BadgeTone.SUCCESS to stringResource(R.string.diag_tinymix_ok)
                                TinymixCheckStatus.MISMATCH -> BadgeTone.WARNING to stringResource(R.string.diag_tinymix_mismatch)
                                TinymixCheckStatus.ABSENT -> BadgeTone.ERROR to stringResource(R.string.diag_tinymix_absent)
                                TinymixCheckStatus.INVALID -> BadgeTone.ERROR to "ERR"
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.surfaceContainer,
                                border = BorderStroke(1.dp, ext.cardBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = row.control,
                                            style = AppMonoTypography.small,
                                            fontWeight = FontWeight.Medium,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${row.expected} → ${row.actual.ifBlank { "—" }}",
                                            style = AppMonoTypography.caption,
                                            color = ext.secondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(text = lbl, tone = tone)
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

        // 7. Dolby Atmos Stack & param.tee Live Verification Card
        if (dax.isDolbyPresentOnDevice || af.hasDolbyEffect) {
            item(key = "dolby_stack") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val dolbyHealth = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
                        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
                    }
                    DolbyHealthDiagnosticCard(
                        health = dolbyHealth,
                        extraError = dax.errorMessage,
                        alwaysShowChecklist = true,
                        onRescan = { dax.refreshAll() },
                    )

                    if (dax.isDolbyDetected) {
                        val env = dax.env
                        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.diag_dolby_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(8.dp))
                            if (env != null) {
                                val sourceLabel = when (env.externalMod.sourceType) {
                                    ConfigSourceType.NLSOUND_OVERLAY -> stringResource(R.string.diag_source_nlsound_overlay)
                                    ConfigSourceType.OEM_STOCK -> stringResource(R.string.diag_source_oem_stock)
                                    ConfigSourceType.BIND_MOUNT -> stringResource(R.string.diag_source_bind_mount, env.externalMod.moduleId.ifBlank { "ext" })
                                    ConfigSourceType.OVERLAYFS -> stringResource(R.string.diag_source_overlayfs, env.externalMod.moduleId.ifBlank { "ext" })
                                    ConfigSourceType.NOMOUNT_OR_HIDDEN -> stringResource(R.string.diag_source_hidden_mount)
                                }
                                KeyValueMonoRow(stringResource(R.string.diag_dolby_version), env.daxVersion.ifBlank { "DAX3" })
                                KeyValueMonoRow(stringResource(R.string.diag_dolby_hal), env.halInfo.ifBlank { "—" })
                                KeyValueMonoRow(stringResource(R.string.diag_dolby_source), sourceLabel)
                                KeyValueMonoRow(stringResource(R.string.diag_dolby_xml), env.activeXmlPath.ifBlank { "—" }, maxValueLines = 2)
                                KeyValueMonoRow(stringResource(R.string.diag_dolby_selinux), env.selinuxContext)
                                if (env.sqliteDbPath.isNotBlank()) {
                                    KeyValueMonoRow(
                                        label = stringResource(R.string.diag_dolby_sqlite),
                                        value = "${env.sqliteDbSizeKb} KB · ${env.sqliteSignatureMd5.take(8)}",
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            val teeInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    haptics.click()
                                    dax.runTeeVerification()
                                },
                                enabled = !dax.isTeeRunning,
                                interactionSource = teeInteraction,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .expressivePressScale(teeInteraction, enabled = !dax.isTeeRunning),
                            ) {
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

                            val tee = dax.teeResult
                            if (tee != null) {
                                Spacer(Modifier.height(10.dp))
                                if (!tee.success) {
                                    Text(
                                        text = tee.error.ifBlank { stringResource(R.string.msg_action_failed) },
                                        style = AppMonoTypography.caption,
                                        color = ext.statusError,
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        StatusBadge(
                                            text = stringResource(R.string.diag_tee_params_found, tee.parsedParams.size),
                                            tone = BadgeTone.SUCCESS,
                                            showDot = true,
                                            mono = true,
                                        )
                                        Surface(
                                            onClick = {
                                                haptics.tick()
                                                showRawTee = !showRawTee
                                            },
                                            shape = CircleShape,
                                            color = cs.surfaceContainerHigh,
                                            border = BorderStroke(1.dp, ext.cardBorder),
                                        ) {
                                            Text(
                                                text = stringResource(if (showRawTee) R.string.action_collapse else R.string.diag_tee_show_raw),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurface,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    if (showRawTee) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = cs.surfaceContainerLowest,
                                            border = BorderStroke(1.dp, ext.cardBorder),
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
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            tee.parsedParams.entries.take(18).forEach { (k, v) ->
                                                KeyValueMonoRow(label = k, value = v)
                                            }
                                        }
                                    }
                                }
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
                    uiState.integrityReport.passiveAudioModules.forEach { mod ->
                        KeyValueMonoRow(label = mod.name, value = mod.moduleId)
                    }
                }
            }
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
            .expressivePressScale(interaction, enabled = enabled, pressedScale = 0.96f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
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
            Spacer(Modifier.width(5.dp))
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
private fun TinymixInlineCounter(
    label: String,
    count: Int,
    dotColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = "$label: $count",
            style = AppMonoTypography.caption,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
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
                        IconButton(onClick = { searchState.clearText() }) {
                            Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                shape = CircleShape,
            )
            Surface(
                onClick = {
                    haptics.click()
                    wrapLines = !wrapLines
                },
                shape = CircleShape,
                color = if (wrapLines) cs.primaryContainer else cs.surfaceContainer,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.WrapText,
                        contentDescription = stringResource(R.string.diag_toggle_wrap),
                        tint = if (wrapLines) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Surface(
                onClick = {
                    haptics.click()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("NLSound Raw Dump", filteredLines.joinToString("\n")))
                },
                shape = CircleShape,
                color = cs.surfaceContainer,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier.size(40.dp),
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
