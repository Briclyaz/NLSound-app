package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.diagnostics.AlignmentCheckKind
import com.nlsound.app.core.diagnostics.AudioFlingerParser
import com.nlsound.app.core.diagnostics.AudioFlingerReport
import com.nlsound.app.core.diagnostics.AudioFlingerThreadInfo
import com.nlsound.app.core.diagnostics.AudioOutputDeviceType
import com.nlsound.app.core.diagnostics.OutputThreadType
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.GroupDivider
import com.nlsound.app.ui.components.GroupedSection
import com.nlsound.app.ui.components.MotionSpecs
import com.nlsound.app.ui.components.SectionLabel
import com.nlsound.app.ui.components.SlidingSegmentedControl
import com.nlsound.app.ui.components.SpecRow
import com.nlsound.app.ui.components.StatusBadge
import com.nlsound.app.ui.components.StatusDot
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.MonoDiffStyle
import com.nlsound.app.ui.theme.MonoTextStyle
import com.nlsound.app.ui.theme.MonoValueStyle

@Composable
fun AudioFlingerInspectorScreen(
    report: AudioFlingerReport,
    appliedConfig: TweakConfig,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Decoded, 1 = Raw dump
    var softWrap by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val copiedToast = stringResource(R.string.af_raw_copied)

    val alignmentChecks = remember(report, appliedConfig) {
        AudioFlingerParser.evaluateAlignment(report, appliedConfig)
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = stringResource(R.string.af_inspector_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "dumpsys media.audio_flinger",
                        style = MonoTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selectedTab == 1 && report.rawDump.isNotBlank()) {
                    IconButton(onClick = { softWrap = !softWrap }) {
                        Icon(
                            imageVector = AppIcons.WrapText,
                            contentDescription = stringResource(
                                if (softWrap) R.string.diff_wrap_lines else R.string.diff_scroll_lines,
                            ),
                            tint = if (softWrap) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("audio_flinger", report.rawDump))
                            Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Icon(
                            imageVector = AppIcons.Copy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = stringResource(R.string.diag_refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Smooth sliding segmented switch: [Расшифровка | Сырой дамп]
            SlidingSegmentedControl(
                items = listOf(
                    stringResource(R.string.af_tab_decoded),
                    stringResource(R.string.af_tab_raw),
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { MotionSpecs.directionalTabTransition(forward = targetState > initialState) },
                label = "afTabContent",
                modifier = Modifier.weight(1f),
            ) { tab ->
                if (tab == 0) {
                    DecodedAudioFlingerBody(
                        report = report,
                        appliedConfig = appliedConfig,
                        alignmentChecks = alignmentChecks,
                    )
                } else {
                    RawAudioFlingerBody(
                        rawDump = report.rawDump,
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        softWrap = softWrap,
                    )
                }
            }
        }
    }
}

@Composable
private fun DecodedAudioFlingerBody(
    report: AudioFlingerReport,
    appliedConfig: TweakConfig,
    alignmentChecks: List<com.nlsound.app.core.diagnostics.ConfigAlignmentCheck>,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!report.isAvailable) {
            item {
                GroupedSection {
                    Text(
                        text = stringResource(R.string.af_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            return@LazyColumn
        }

        // 1. Plain-language Verdict Card
        item {
            AudioFlingerVerdictSection(
                report = report,
                appliedConfig = appliedConfig,
                alignmentChecks = alignmentChecks,
                onOpenInspector = null,
            )
        }

        // 2. Comparison with active NLSound settings
        if (alignmentChecks.isNotEmpty()) {
            item {
                SectionLabel(title = stringResource(R.string.af_alignment_section))
                GroupedSection {
                    alignmentChecks.forEachIndexed { idx, check ->
                        val label = when (check.kind) {
                            AlignmentCheckKind.SAMPLE_RATE -> stringResource(R.string.af_align_sample_rate)
                            AlignmentCheckKind.BIT_DEPTH -> stringResource(R.string.af_align_bit_depth)
                            AlignmentCheckKind.EFFECTS -> stringResource(R.string.af_align_effects)
                            AlignmentCheckKind.DIRECT_PCM -> stringResource(R.string.af_align_direct)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${stringResource(R.string.diag_tinymix_expected)}: ${check.expected} · ${stringResource(R.string.diag_tinymix_actual)}: ${check.actual}",
                                    style = MonoTextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            StatusBadge(
                                text = stringResource(if (check.matched) R.string.af_align_ok else R.string.af_align_diff),
                                tone = if (check.matched) StatusTone.OK else StatusTone.WARN,
                            )
                        }
                        if (idx < alignmentChecks.lastIndex) GroupDivider()
                    }
                }
            }
        }

        // 3. Decoded Output Threads
        if (report.threads.isNotEmpty()) {
            item {
                SectionLabel(title = stringResource(R.string.af_threads_section, report.threads.size))
            }
            items(report.threads, key = { "${it.name}_${it.rawType}" }) { thread ->
                DecodedThreadCard(thread = thread)
            }
        }

        // 4. Decoded Effects & Processing
        item {
            SectionLabel(title = stringResource(R.string.af_effects_section, report.effects.size))
            GroupedSection {
                if (report.effects.isEmpty()) {
                    Text(
                        text = stringResource(R.string.af_processing_clean),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalStatusPalette.current.okText,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    report.effects.forEachIndexed { idx, ef ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = ef.friendlyName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (ef.rawName != ef.friendlyName) {
                                    Text(
                                        text = ef.rawName,
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            StatusBadge(
                                text = stringResource(if (ef.isEnabled) R.string.af_effect_active else R.string.af_effect_inactive),
                                tone = when {
                                    !ef.isEnabled -> StatusTone.NEUTRAL
                                    ef in report.coloringEffects -> StatusTone.WARN
                                    else -> StatusTone.OK
                                },
                            )
                        }
                        if (idx < report.effects.lastIndex) GroupDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun DecodedThreadCard(thread: AudioFlingerThreadInfo) {
    val deviceName = deviceTypeLabel(thread.outputDevice)
    val pathMode = threadTypeLabel(thread.threadType)
    val rateStr = thread.halSampleRateHz?.let { AudioFlingerParser.formatHz(it) } ?: "—"
    val chStr = channelLabel(thread.channelCount)
    val activeTracks = thread.tracks.filter { it.isActive }

    GroupedSection {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            ) {
                StatusDot(
                    tone = if (thread.isActive) StatusTone.OK else StatusTone.NEUTRAL,
                    size = 8.dp,
                )
                Column {
                    Text(
                        text = deviceName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${thread.name} · ${thread.rawType}",
                        style = MonoTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            StatusBadge(
                text = stringResource(if (thread.isActive) R.string.af_state_playing else R.string.af_state_standby),
                tone = if (thread.isActive) StatusTone.OK else StatusTone.NEUTRAL,
            )
        }
        GroupDivider()
        SpecRow(
            label = stringResource(R.string.af_row_quality),
            value = "${thread.halFormatLabel} · $rateStr · $chStr",
            monoValue = true,
        )
        GroupDivider()
        SpecRow(
            label = stringResource(R.string.af_row_path_mode),
            value = pathMode,
        )
        if (thread.latencyMs != null || thread.fastMixerActive || activeTracks.isNotEmpty()) {
            GroupDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                thread.latencyMs?.let { ms ->
                    StatusBadge(stringResource(R.string.af_thread_latency, ms), StatusTone.NEUTRAL)
                }
                if (thread.fastMixerActive) {
                    StatusBadge(stringResource(R.string.af_thread_fastmixer), StatusTone.OK)
                }
                if (activeTracks.isNotEmpty()) {
                    StatusBadge(
                        stringResource(R.string.af_thread_tracks_active, activeTracks.size),
                        StatusTone.ACCENT,
                    )
                }
            }
        }
    }
}

@Composable
private fun RawAudioFlingerBody(
    rawDump: String,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    softWrap: Boolean,
) {
    val lines = remember(rawDump) { rawDump.lines() }
    val trimmedQuery = searchQuery.trim()
    val displayedLines = remember(lines, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            lines
        } else {
            lines.filter { it.contains(trimmedQuery, ignoreCase = true) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            singleLine = true,
            placeholder = {
                Text(
                    text = stringResource(R.string.af_raw_search_hint),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = AppIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        if (trimmedQuery.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.af_raw_matches, displayedLines.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

        if (rawDump.isBlank()) {
            GroupedSection {
                Text(
                    text = stringResource(R.string.af_raw_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            val hScroll = rememberScrollState()
            val highlightBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            GroupedSection(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (!softWrap) Modifier.horizontalScroll(hScroll) else Modifier),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    items(displayedLines) { line ->
                        val isMatch = trimmedQuery.isNotEmpty() && line.contains(trimmedQuery, ignoreCase = true)
                        Text(
                            text = line.ifEmpty { " " },
                            style = MonoDiffStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            softWrap = softWrap,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isMatch) highlightBg else Color.Transparent)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable plain-language AudioFlinger status card used on DiagnosticsScreen and top of AudioFlingerInspectorScreen.
 */
@Composable
internal fun AudioFlingerVerdictSection(
    report: AudioFlingerReport,
    appliedConfig: TweakConfig,
    alignmentChecks: List<com.nlsound.app.core.diagnostics.ConfigAlignmentCheck>,
    onOpenInspector: (() -> Unit)?,
) {
    val primary = report.primaryThread
    if (!report.isAvailable || primary == null) {
        GroupedSection {
            Text(
                text = stringResource(R.string.af_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        return
    }

    val deviceLabel = deviceTypeLabel(primary.outputDevice)
    val rateStr = primary.halSampleRateHz?.let { AudioFlingerParser.formatHz(it) } ?: "—"
    val chStr = channelLabel(primary.channelCount)
    val pathMode = threadTypeLabel(primary.threadType)

    val resamplingNote = if (report.isResampling && report.resampledFromHz != null && report.resampledToHz != null) {
        stringResource(
            R.string.af_resampling_active,
            AudioFlingerParser.formatHz(report.resampledFromHz),
            AudioFlingerParser.formatHz(report.resampledToHz),
        )
    } else {
        stringResource(R.string.af_resampling_none)
    }

    val processingText = if (report.coloringEffects.isEmpty()) {
        stringResource(R.string.af_processing_clean)
    } else {
        stringResource(
            R.string.af_processing_active,
            report.coloringEffects.joinToString(", ") { it.friendlyName },
        )
    }

    val matchText: String
    val matchTone: StatusTone
    when {
        appliedConfig.isAllStock || alignmentChecks.isEmpty() -> {
            matchText = stringResource(R.string.af_match_stock)
            matchTone = StatusTone.NEUTRAL
        }
        alignmentChecks.all { it.matched } -> {
            matchText = stringResource(R.string.af_match_all_ok)
            matchTone = StatusTone.OK
        }
        else -> {
            matchText = stringResource(
                R.string.af_match_partial,
                alignmentChecks.count { it.matched },
                alignmentChecks.size,
            )
            matchTone = StatusTone.WARN
        }
    }

    GroupedSection {
        // Headline: Device + live playing/standby badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            ) {
                StatusDot(
                    tone = if (report.isPlaybackActive) StatusTone.OK else StatusTone.NEUTRAL,
                    size = 9.dp,
                )
                Column {
                    Text(
                        text = deviceLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            if (report.isPlaybackActive) R.string.af_state_playing else R.string.af_state_standby,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            StatusBadge(
                text = "${primary.halFormatLabel} · $rateStr",
                tone = if (report.isPlaybackActive) StatusTone.OK else StatusTone.NEUTRAL,
            )
        }

        GroupDivider()

        // Quality + resampling
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.af_row_quality),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${primary.halFormatLabel} · $rateStr · $chStr",
                    style = MonoValueStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = resamplingNote,
                style = MaterialTheme.typography.bodySmall,
                color = if (report.isResampling) {
                    LocalStatusPalette.current.warnText
                } else {
                    LocalStatusPalette.current.okText
                },
            )
        }

        GroupDivider()
        SpecRow(
            label = stringResource(R.string.af_row_path_mode),
            value = pathMode,
            valueTone = if (primary.threadType in setOf(
                    OutputThreadType.DIRECT,
                    OutputThreadType.OFFLOAD,
                    OutputThreadType.MMAP,
                )
            ) StatusTone.OK else null,
        )

        GroupDivider()
        SpecRow(
            label = stringResource(R.string.af_row_processing),
            value = processingText,
            valueTone = if (report.coloringEffects.isEmpty()) StatusTone.OK else StatusTone.WARN,
        )

        GroupDivider()
        SpecRow(
            label = stringResource(R.string.af_row_config_match),
            value = matchText,
            valueTone = matchTone,
        )

        if (onOpenInspector != null) {
            GroupDivider()
            com.nlsound.app.ui.components.SettingValueRow(
                title = stringResource(R.string.af_open_inspector),
                leadingIcon = AppIcons.FileCode,
                titleColor = MaterialTheme.colorScheme.primary,
                onClick = onOpenInspector,
            )
        }
    }
}

@Composable
private fun deviceTypeLabel(type: AudioOutputDeviceType): String = when (type) {
    AudioOutputDeviceType.SPEAKER -> stringResource(R.string.af_device_speaker)
    AudioOutputDeviceType.WIRED_HEADPHONE -> stringResource(R.string.af_device_wired)
    AudioOutputDeviceType.USB_DAC -> stringResource(R.string.af_device_usb)
    AudioOutputDeviceType.BLUETOOTH_A2DP -> stringResource(R.string.af_device_bt_a2dp)
    AudioOutputDeviceType.BLUETOOTH_BLE -> stringResource(R.string.af_device_bt_ble)
    AudioOutputDeviceType.HDMI -> stringResource(R.string.af_device_hdmi)
    AudioOutputDeviceType.EARPIECE -> stringResource(R.string.af_device_earpiece)
    AudioOutputDeviceType.OTHER -> stringResource(R.string.af_device_other)
}

@Composable
private fun threadTypeLabel(type: OutputThreadType): String = when (type) {
    OutputThreadType.DIRECT -> stringResource(R.string.af_mode_direct)
    OutputThreadType.OFFLOAD -> stringResource(R.string.af_mode_offload)
    OutputThreadType.MMAP -> stringResource(R.string.af_mode_mmap)
    OutputThreadType.MIXER -> stringResource(R.string.af_mode_mixer)
    OutputThreadType.SPATIALIZER -> stringResource(R.string.af_mode_spatial)
    OutputThreadType.DUPLICATING -> stringResource(R.string.af_mode_duplicating)
    OutputThreadType.UNKNOWN -> stringResource(R.string.af_mode_unknown)
}

@Composable
private fun channelLabel(channels: Int?): String = when (channels) {
    1 -> stringResource(R.string.af_channels_mono)
    2 -> stringResource(R.string.af_channels_stereo)
    null -> "—"
    else -> stringResource(R.string.af_channels_multi, channels)
}
