package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveBentoPair
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AdaptiveKeyValueRow
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveSegmentedColumn
import com.nlsound.app.ui.components.ExpressiveSegmentedItem
import com.nlsound.app.ui.components.RememberScreenFirstOpenEffect
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.SegmentedPosition
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveEntrance
import com.nlsound.app.ui.components.expressiveSubTabTransition
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.AudioPipelineDiagramCard
import com.nlsound.app.ui.infographics.TinymixVerificationGauge
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AlignmentCheckKind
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
) {
    val haptics = rememberAppHaptics()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var selectedTab by remember { mutableIntStateOf(0) }
    val screenKey = "diagnostics"

    RememberScreenFirstOpenEffect(screenKey)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.nav_diagnostics),
                subtitle = stringResource(R.string.diag_live_telemetry),
                scrollBehavior = scrollBehavior,
                actions = {
                    if (uiState.isRefreshingDiagnostics) {
                        ExpressiveLoadingIndicator(size = 28.dp, contained = false)
                        Spacer(Modifier.width(8.dp))
                    } else {
                        IconButton(
                            onClick = {
                                haptics.click()
                                onRefresh()
                            },
                        ) {
                            Icon(AppIcons.Refresh, contentDescription = stringResource(R.string.action_rescan))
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
                ExpressiveConnectedToggleGroup(
                    options = listOf(
                        stringResource(R.string.diag_tab_overview),
                        stringResource(R.string.diag_tab_raw_dump),
                    ),
                    selectedIndex = selectedTab,
                    onSelected = { selectedTab = it },
                    height = 42.dp,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .expressiveEntrance(0, screenKey),
                )

                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { expressiveSubTabTransition(targetState - initialState, motion) },
                    label = "diagSubTabTransition",
                ) { tab ->
                    if (tab == 0) {
                        DiagnosticsOverviewTab(
                            uiState = uiState,
                            dax = dax,
                            pipelineSnapshot = pipelineSnapshot,
                            screenKey = screenKey,
                            onRefresh = onRefresh,
                            onToggleLivePoll = onToggleLivePoll,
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiagnosticsOverviewTab(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    pipelineSnapshot: AudioPipelineSnapshot,
    screenKey: String,
    onRefresh: () -> Unit,
    onToggleLivePoll: (Boolean) -> Unit,
    onRestartAudio: () -> Unit,
    onExportSupportPack: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val hw = uiState.hardware
    val diag = uiState.diagnostics
    val af = diag.audioFlinger
    var tinymixFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Mismatch, 2=OK, 3=Absent
    var showRawTee by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Quick Controls Bar
        BentoCard(
            modifier = Modifier
                .fillMaxWidth()
                .expressiveEntrance(1, screenKey),
            contentPadding = PaddingValues(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (uiState.isRefreshingDiagnostics) {
                        ExpressiveLoadingIndicator(size = 26.dp, contained = false)
                    } else {
                        Icon(AppIcons.Diagnostics, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    }
                    Text(
                        text = stringResource(R.string.diag_live_telemetry),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilterChip(
                    selected = uiState.liveDiagnosticsPolling,
                    onClick = {
                        haptics.toggle(!uiState.liveDiagnosticsPolling)
                        onToggleLivePoll(!uiState.liveDiagnosticsPolling)
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.diag_live_poll),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (uiState.liveDiagnosticsPolling) AppIcons.Pause else AppIcons.Play,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_rescan),
                        style = ExpressiveButtonStyle.TONAL,
                        enabled = !uiState.isRefreshingDiagnostics,
                        onClick = onRefresh,
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.diag_export_pack),
                        style = ExpressiveButtonStyle.OUTLINED,
                        onClick = onExportSupportPack,
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.diag_restart_audio),
                        style = ExpressiveButtonStyle.OUTLINED,
                        enabled = !uiState.rootStatus.isDemoMode,
                        onClick = onRestartAudio,
                    ),
                ),
                height = 40.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        // Infographic Suite #1: Full 5-Stage Live Audio Signal Pipeline
        AudioPipelineDiagramCard(
            snapshot = pipelineSnapshot,
            compact = false,
            modifier = Modifier.expressiveEntrance(2, screenKey),
        )

        // Device & Hardware Identity (Marketing Name, Technical SKU, SoC, Codec & SmartPA)
        SectionHeader(
            title = stringResource(R.string.diag_device_identity_title),
            subtitle = stringResource(R.string.diag_device_identity_subtitle),
            modifier = Modifier.expressiveEntrance(3, screenKey),
        )
        ExpressiveSegmentedColumn(
            modifier = Modifier.expressiveEntrance(4, screenKey),
        ) {
            ExpressiveSegmentedItem(position = SegmentedPosition.FIRST) {
                AdaptiveKeyValueRow(
                    label = stringResource(R.string.diag_device_name),
                    value = hw.displayName,
                )
            }
            if (hw.model.isNotBlank() && !hw.model.equals(hw.displayName, ignoreCase = true)) {
                ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                    AdaptiveKeyValueRow(
                        label = stringResource(R.string.diag_device_sku),
                        value = hw.model,
                        monoValue = true,
                    )
                }
            }
            ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                AdaptiveKeyValueRow(
                    label = stringResource(R.string.diag_device_platform),
                    value = listOf(hw.socPlatform.uppercase(), hw.deviceCodename, "Android ${hw.androidRelease}")
                        .filter { it.isNotBlank() && it != "Android " }
                        .joinToString(" · "),
                    monoValue = true,
                )
            }
            ExpressiveSegmentedItem(position = SegmentedPosition.LAST) {
                AdaptiveKeyValueRow(
                    label = stringResource(R.string.diag_device_audio_hw),
                    value = listOfNotNull(
                        hw.codecChip?.let { "${it.vendorName} ${it.chipModel}".trim() },
                        hw.ampChip?.let { "${it.vendorName} ${it.chipModel}".trim() },
                    ).joinToString(" · ").ifBlank { stringResource(R.string.overview_hw_integrated) },
                    monoValue = true,
                )
            }
        }

        // AudioFlinger Alignment & Active Output Thread
        SectionHeader(
            title = stringResource(R.string.diag_af_title),
            subtitle = stringResource(R.string.diag_af_subtitle),
            modifier = Modifier.expressiveEntrance(5, screenKey),
        )
        BentoCard(
            modifier = Modifier
                .fillMaxWidth()
                .expressiveEntrance(6, screenKey),
        ) {
            val primary = af.primaryThread
            if (!af.isAvailable || primary == null) {
                Text(
                    text = stringResource(R.string.diag_af_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = primary.name.ifBlank { primary.rawType },
                        style = MaterialTheme.typography.titleSmall.tabularMono(),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusPill(
                        text = primary.rawType.ifBlank { primary.threadType.name },
                        color = if (primary.isActive) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                        containerColor = if (primary.isActive) palette.okContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        mono = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdaptiveKeyValueRow(
                        label = stringResource(R.string.diag_af_hal_rate),
                        value = primary.halSampleRateHz?.let { "${it / 1000f} kHz ($it Hz)" } ?: "—",
                        monoValue = true,
                    )
                    AdaptiveKeyValueRow(
                        label = stringResource(R.string.diag_af_hal_format),
                        value = primary.halFormatLabel.ifBlank { primary.halFormatRaw.ifBlank { "—" } },
                        monoValue = true,
                    )
                    AdaptiveKeyValueRow(
                        label = stringResource(R.string.diag_af_device),
                        value = primary.rawDeviceLabel.ifBlank { primary.outputDevice.name },
                        monoValue = true,
                    )
                    AdaptiveKeyValueRow(
                        label = stringResource(R.string.diag_af_latency),
                        value = buildString {
                            append(primary.latencyMs?.let { "$it ms" } ?: "—")
                            if (primary.fastMixerActive) append(" · FastMixer")
                        },
                        monoValue = true,
                    )
                }

                if (af.isResampling) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.warnContainer.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.diag_af_resampling_alert,
                                af.resampledFromHz ?: 0,
                                af.resampledToHz ?: 0,
                            ),
                            style = MaterialTheme.typography.bodySmall.tabularMono(),
                            color = palette.warn,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                if (diag.alignmentChecks.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.diag_alignment_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                    Text(checkLabel, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${check.expected} → ${check.actual}",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusPill(
                                    text = if (check.matched) stringResource(R.string.diag_tinymix_ok) else stringResource(R.string.diag_tinymix_mismatch),
                                    color = if (check.matched) palette.ok else palette.warn,
                                    containerColor = if (check.matched) palette.okContainer else palette.warnContainer,
                                )
                            }
                        }
                    }
                }

                if (af.effects.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.diag_active_effects_title, af.effects.count { it.isEnabled }, af.effects.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    af.effects.take(8).forEach { eff ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = eff.brandLabel.ifBlank { eff.rawName },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(8.dp))
                            StatusPill(
                                text = if (eff.isEnabled) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                                color = if (eff.isEnabled) palette.info else MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = if (eff.isEnabled) palette.infoContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                        }
                    }
                }
            }
        }

        // Active PCM Streams & Bluetooth A2DP Bento Pair
        AdaptiveBentoPair(
            first = { mod ->
                BentoCard(modifier = mod) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(AppIcons.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(
                            text = stringResource(R.string.diag_streams_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (diag.streams.isEmpty()) {
                        Text(
                            text = stringResource(R.string.diag_streams_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            diag.streams.take(4).forEach { s ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = "${s.source} · ${s.cardName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = listOf(s.format, s.sampleRate, s.channels).filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            second = { mod ->
                val bt = diag.bluetooth
                BentoCard(modifier = mod) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(AppIcons.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(R.string.diag_bt_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        StatusPill(
                            text = if (bt.isConnected) stringResource(R.string.state_on) else stringResource(R.string.state_off),
                            color = if (bt.isConnected) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = if (bt.isConnected) palette.okContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (!bt.isConnected) {
                        Text(
                            text = stringResource(R.string.diag_bt_disconnected),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AdaptiveKeyValueRow(stringResource(R.string.diag_bt_codec), bt.codecName.ifBlank { "A2DP" }, monoValue = true)
                            AdaptiveKeyValueRow(stringResource(R.string.diag_bt_rate), bt.sampleRate.ifBlank { "—" }, monoValue = true)
                            AdaptiveKeyValueRow(stringResource(R.string.diag_bt_bits), bt.bitsPerSample.ifBlank { "—" }, monoValue = true)
                        }
                    }
                }
            },
        )

        // Infographic Suite #5: ALSA tinymix Verification Gauge + Filterable Table
        SectionHeader(
            title = stringResource(R.string.diag_tinymix_title),
            subtitle = stringResource(R.string.diag_tinymix_subtitle, diag.tinymix.cardId),
        )
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            TinymixVerificationGauge(report = diag.tinymix)
            if (diag.tinymix.rows.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val filterLabels = listOf(
                        stringResource(R.string.diag_filter_all, diag.tinymix.total),
                        stringResource(R.string.diag_tinymix_mismatch) + " (${diag.tinymix.mismatchCount})",
                        stringResource(R.string.diag_tinymix_ok) + " (${diag.tinymix.okCount})",
                        stringResource(R.string.diag_tinymix_absent) + " (${diag.tinymix.absentCount})",
                    )
                    filterLabels.forEachIndexed { idx, lbl ->
                        FilterChip(
                            selected = tinymixFilter == idx,
                            onClick = { tinymixFilter = idx },
                            label = { Text(lbl, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val filteredRows = remember(diag.tinymix.rows, tinymixFilter) {
                    when (tinymixFilter) {
                        1 -> diag.tinymix.rows.filter { it.status == TinymixCheckStatus.MISMATCH }
                        2 -> diag.tinymix.rows.filter { it.status == TinymixCheckStatus.OK }
                        3 -> diag.tinymix.rows.filter { it.status == TinymixCheckStatus.ABSENT }
                        else -> diag.tinymix.rows
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredRows.take(30).forEach { row ->
                        val (fg, bg, lbl) = when (row.status) {
                            TinymixCheckStatus.OK -> Triple(palette.ok, palette.okContainer, stringResource(R.string.diag_tinymix_ok))
                            TinymixCheckStatus.MISMATCH -> Triple(palette.warn, palette.warnContainer, stringResource(R.string.diag_tinymix_mismatch))
                            TinymixCheckStatus.ABSENT -> Triple(palette.error, palette.errorContainer, stringResource(R.string.diag_tinymix_absent))
                            TinymixCheckStatus.INVALID -> Triple(palette.error, palette.errorContainer, "ERR")
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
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
                                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${row.expected} → ${row.actual.ifBlank { "—" }}",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                StatusPill(text = lbl, color = fg, containerColor = bg)
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.diag_tinymix_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Dolby Atmos Stack Telemetry, Health Check & param.tee Live Verification
        val dolbyHealth = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
            dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
        }
        SectionHeader(
            title = stringResource(R.string.diag_dolby_title),
            subtitle = stringResource(R.string.diag_dolby_subtitle),
        )
        DolbyHealthDiagnosticCard(
            health = dolbyHealth,
            extraError = dax.errorMessage,
            alwaysShowChecklist = true,
            onRescan = { dax.refreshAll() },
        )

        if (dax.isDolbyDetected) {
            val env = dax.env
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                if (env != null) {
                    val sourceLabel = when (env.externalMod.sourceType) {
                        ConfigSourceType.NLSOUND_OVERLAY -> "NLSound Unified Module"
                        ConfigSourceType.OEM_STOCK -> "OEM Stock"
                        ConfigSourceType.BIND_MOUNT -> "Bind Mount (${env.externalMod.moduleId.ifBlank { "ext" }})"
                        ConfigSourceType.OVERLAYFS -> "OverlayFS (${env.externalMod.moduleId.ifBlank { "ext" }})"
                        ConfigSourceType.NOMOUNT_OR_HIDDEN -> "Hidden Mount"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AdaptiveKeyValueRow(stringResource(R.string.diag_dolby_version), env.daxVersion.ifBlank { "DAX3" }, monoValue = true)
                        AdaptiveKeyValueRow(stringResource(R.string.diag_dolby_hal), env.halInfo.ifBlank { "—" }, monoValue = true)
                        AdaptiveKeyValueRow(stringResource(R.string.diag_dolby_source), sourceLabel, monoValue = true)
                        AdaptiveKeyValueRow(stringResource(R.string.diag_dolby_xml), env.activeXmlPath.ifBlank { "—" }, monoValue = true)
                        AdaptiveKeyValueRow(stringResource(R.string.diag_dolby_selinux), env.selinuxContext, monoValue = true)
                        if (env.sqliteDbPath.isNotBlank()) {
                            AdaptiveKeyValueRow(
                                label = stringResource(R.string.diag_dolby_sqlite),
                                value = "${env.sqliteDbSizeKb} KB · ${env.sqliteSignatureMd5.take(8)}",
                                monoValue = true,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                ExpressiveActionButtonGroup(
                    items = listOf(
                        ExpressiveActionItem(
                            label = if (dax.isTeeRunning) stringResource(R.string.diag_tee_running) else stringResource(R.string.diag_tee_run),
                            style = ExpressiveButtonStyle.FILLED,
                            enabled = !dax.isTeeRunning,
                            onClick = { dax.runTeeVerification() },
                        ),
                    ),
                    height = 42.dp,
                )

                val tee = dax.teeResult
                if (tee != null) {
                    Spacer(Modifier.height(10.dp))
                    if (!tee.success) {
                        Text(
                            text = tee.error.ifBlank { stringResource(R.string.msg_action_failed) },
                            style = MaterialTheme.typography.bodySmall.tabularMono(),
                            color = palette.error,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(
                                text = stringResource(R.string.diag_tee_params_found, tee.parsedParams.size),
                                color = palette.ok,
                                containerColor = palette.okContainer,
                                mono = true,
                            )
                            OutlinedButton(
                                onClick = { showRawTee = !showRawTee },
                                shapes = ButtonDefaults.shapes(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(if (showRawTee) R.string.action_collapse else R.string.diag_tee_show_raw),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (showRawTee) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = tee.lines.take(80).joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall.tabularMono().copy(fontSize = 11.sp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp),
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                tee.parsedParams.entries.take(18).forEach { (k, v) ->
                                    AdaptiveKeyValueRow(label = k, value = v, monoValue = true)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (uiState.integrityReport.passiveAudioModules.isNotEmpty()) {
            SectionHeader(
                title = stringResource(R.string.diag_other_audio_mods_title),
                subtitle = stringResource(R.string.diag_other_audio_mods_subtitle),
            )
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    uiState.integrityReport.passiveAudioModules.forEach { mod ->
                        AdaptiveKeyValueRow(
                            label = mod.name,
                            value = mod.moduleId,
                            monoValue = true,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DiagnosticsRawDumpTab(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    var sourceIdx by remember { mutableIntStateOf(0) }
    val searchState = rememberTextFieldState()
    val searchQuery = searchState.text.toString()
    var wrapLines by remember { mutableStateOf(false) }

    val sources = buildList {
        add(stringResource(R.string.diag_source_af))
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
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ExpressiveConnectedToggleGroup(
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
                shape = RoundedCornerShape(18.dp),
            )
            IconButton(
                onClick = {
                    haptics.click()
                    wrapLines = !wrapLines
                },
            ) {
                Icon(
                    imageVector = AppIcons.WrapText,
                    contentDescription = stringResource(R.string.diag_toggle_wrap),
                    tint = if (wrapLines) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = {
                    haptics.click()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("NLSound Raw Dump", filteredLines.joinToString("\n")))
                },
            ) {
                Icon(AppIcons.Copy, contentDescription = stringResource(R.string.action_copy))
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()
            val contentModifier = if (wrapLines) {
                Modifier.fillMaxSize().verticalScroll(vScroll).padding(12.dp)
            } else {
                Modifier.fillMaxSize().verticalScroll(vScroll).horizontalScroll(hScroll).padding(12.dp)
            }
            Text(
                text = if (filteredLines.isEmpty()) stringResource(R.string.diag_raw_empty) else filteredLines.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall.tabularMono().copy(fontSize = 11.5.sp, lineHeight = 16.sp),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = contentModifier,
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}
