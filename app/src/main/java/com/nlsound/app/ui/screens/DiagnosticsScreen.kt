package com.nlsound.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nlsound.app.R
import com.nlsound.app.core.diagnostics.AudioFlingerParser
import com.nlsound.app.core.diagnostics.TinymixCheckReport
import com.nlsound.app.core.diagnostics.TinymixCheckStatus
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.GroupDivider
import com.nlsound.app.ui.components.GroupedSection
import com.nlsound.app.ui.components.ScreenHeader
import com.nlsound.app.ui.components.SectionLabel
import com.nlsound.app.ui.components.SettingValueRow
import com.nlsound.app.ui.components.SlidingSegmentedControl
import com.nlsound.app.ui.components.SpecRow
import com.nlsound.app.ui.components.StatusBadge
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.theme.MonoTextStyle
import com.nlsound.app.ui.theme.MonoValueStyle
import kotlinx.coroutines.delay

@Composable
fun DiagnosticsScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onToggleUsbMic: () -> Unit,
    onRestartAudio: () -> Unit,
    onBuildSupportPack: () -> Unit,
    onOpenAudioFlinger: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var autoPoll by rememberSaveable { mutableStateOf(true) }
    var showTinymixSheet by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner, autoPoll) {
        if (!autoPoll) {
            onRefresh()
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                onRefresh()
                delay(1500L)
            }
        }
    }

    val diag = state.diagnostics
    val usbMicOn = diag.usbMicFixActive || state.appliedConfig.usbDacMicFix
    val alignmentChecks = remember(diag.audioFlinger, state.appliedConfig) {
        AudioFlingerParser.evaluateAlignment(diag.audioFlinger, state.appliedConfig)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                title = stringResource(R.string.nav_diagnostics),
                subtitle = stringResource(
                    if (autoPoll) R.string.diag_polling_active else R.string.diag_polling_paused,
                ),
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = { autoPoll = !autoPoll }) {
                            Icon(
                                imageVector = if (autoPoll) AppIcons.Pause else AppIcons.Play,
                                contentDescription = null,
                                tint = if (autoPoll) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = stringResource(R.string.diag_refresh),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                },
            )
        }

        // 1. Human-Readable AudioFlinger Path Verdict (+ 1-tap Full Decoded & Raw Dump Viewer)
        item {
            SectionLabel(title = stringResource(R.string.af_section_title))
            AudioFlingerVerdictSection(
                report = diag.audioFlinger,
                appliedConfig = state.appliedConfig,
                alignmentChecks = alignmentChecks,
                onOpenInspector = onOpenAudioFlinger,
            )
        }

        // 2. Active Hardware ALSA / USB PCM output (when direct /proc/asound stream is open)
        if (diag.streams.any { it.source != "AudioFlinger" }) {
            item {
                SectionLabel(title = stringResource(R.string.diag_bitperfect_title))
                val hwStreams = diag.streams.filter { it.source != "AudioFlinger" }
                GroupedSection {
                    hwStreams.forEachIndexed { idx, stream ->
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${stream.source} · ${stream.cardName}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                StatusBadge(stream.sampleRate, StatusTone.OK)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "${stream.format} · ch ${stream.channels}",
                                style = MonoValueStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (stream.path.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stream.path,
                                    style = MonoTextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (idx < hwStreams.lastIndex) GroupDivider()
                    }
                }
            }
        }

        // 3. Bluetooth A2DP
        item {
            SectionLabel(title = stringResource(R.string.diag_bt_title))
            GroupedSection {
                if (!diag.bluetooth.isConnected) {
                    Text(
                        text = stringResource(R.string.diag_bt_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    SpecRow("Codec", diag.bluetooth.codecName, monoValue = true)
                    GroupDivider()
                    SpecRow("Sample rate", diag.bluetooth.sampleRate, monoValue = true)
                    GroupDivider()
                    SpecRow(
                        "Bits / Channel",
                        "${diag.bluetooth.bitsPerSample} · ${diag.bluetooth.channelMode}",
                        monoValue = true,
                    )
                }
            }
        }

        // 4. System Actions
        item {
            SectionLabel(title = stringResource(R.string.diag_actions_title))
            GroupedSection {
                SettingValueRow(
                    title = stringResource(R.string.diag_usb_mic_row_title),
                    leadingIcon = AppIcons.Mic,
                    value = stringResource(
                        if (usbMicOn) R.string.diag_usb_mic_value_on else R.string.diag_usb_mic_value_off,
                    ),
                    valueTone = if (usbMicOn) StatusTone.ACCENT else StatusTone.NEUTRAL,
                    enabled = !state.isApplying,
                    showChevron = false,
                    onClick = onToggleUsbMic,
                )
                GroupDivider(insetStart = 48.dp)
                SettingValueRow(
                    title = stringResource(R.string.diag_restart_audio),
                    subtitle = stringResource(R.string.diag_restart_audio_desc),
                    leadingIcon = AppIcons.Refresh,
                    enabled = !state.isApplying,
                    onClick = onRestartAudio,
                )
                GroupDivider(insetStart = 48.dp)
                SettingValueRow(
                    title = stringResource(R.string.diag_support_pack),
                    subtitle = stringResource(R.string.diag_support_pack_desc),
                    leadingIcon = AppIcons.Archive,
                    onClick = onBuildSupportPack,
                )
            }
        }

        // 5. Tinymix Verification Summary
        item {
            SectionLabel(title = stringResource(R.string.diag_stack_section))
            val tm = diag.tinymix
            val tinymixSub = if (tm.rows.isEmpty()) {
                stringResource(R.string.diag_tinymix_empty)
            } else {
                stringResource(
                    R.string.diag_tinymix_summary,
                    tm.total,
                    tm.okCount,
                    tm.mismatchCount,
                    tm.absentCount,
                )
            }
            val tinymixTone = when {
                tm.rows.isEmpty() -> StatusTone.NEUTRAL
                tm.mismatchCount > 0 -> StatusTone.WARN
                else -> StatusTone.OK
            }

            GroupedSection {
                SettingValueRow(
                    title = stringResource(R.string.diag_tinymix_title),
                    subtitle = tinymixSub,
                    value = if (tm.rows.isNotEmpty()) "${tm.okCount}/${tm.total}" else null,
                    valueTone = tinymixTone,
                    monoValue = true,
                    onClick = if (tm.rows.isNotEmpty()) ({ showTinymixSheet = true }) else null,
                    showChevron = tm.rows.isNotEmpty(),
                )
            }
        }
    }

    if (showTinymixSheet) {
        TinymixVerificationSheet(
            report = diag.tinymix,
            onDismiss = { showTinymixSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TinymixVerificationSheet(
    report: TinymixCheckReport,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filterIdx by remember { mutableIntStateOf(0) } // 0=All, 1=Diff, 2=OK, 3=Missing

    val filtered = remember(report, filterIdx) {
        when (filterIdx) {
            1 -> report.rows.filter { it.status == TinymixCheckStatus.MISMATCH || it.status == TinymixCheckStatus.INVALID }
            2 -> report.rows.filter { it.status == TinymixCheckStatus.OK }
            3 -> report.rows.filter { it.status == TinymixCheckStatus.ABSENT }
            else -> report.rows
        }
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
                    text = stringResource(R.string.diag_tinymix_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusBadge("Card ${report.cardId}", StatusTone.NEUTRAL)
            }
            Spacer(Modifier.height(12.dp))

            SlidingSegmentedControl(
                items = listOf(
                    "${stringResource(R.string.diag_tinymix_filter_all)} (${report.total})",
                    "${stringResource(R.string.diag_tinymix_filter_diff)} (${report.mismatchCount})",
                    "${stringResource(R.string.diag_tinymix_filter_ok)} (${report.okCount})",
                    "${stringResource(R.string.diag_tinymix_filter_na)} (${report.absentCount})",
                ),
                selectedIndex = filterIdx,
                onSelect = { filterIdx = it },
            )

            Spacer(Modifier.height(12.dp))

            GroupedSection(modifier = Modifier.weight(1f, fill = false)) {
                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(R.string.diff_tab_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn {
                        itemsIndexed(filtered) { idx, row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(
                                        text = row.control,
                                        style = MonoValueStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "${stringResource(R.string.diag_tinymix_expected)}: ${row.expected}  ·  ${stringResource(R.string.diag_tinymix_actual)}: ${row.actual}",
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                val (badge, tone) = when (row.status) {
                                    TinymixCheckStatus.OK -> "OK" to StatusTone.OK
                                    TinymixCheckStatus.MISMATCH -> "DIFF" to StatusTone.WARN
                                    TinymixCheckStatus.ABSENT -> "N/A" to StatusTone.NEUTRAL
                                    TinymixCheckStatus.INVALID -> "ERR" to StatusTone.ERROR
                                }
                                StatusBadge(badge, tone)
                            }
                            if (idx < filtered.lastIndex) GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
                        }
                    }
                }
            }
        }
    }
}
