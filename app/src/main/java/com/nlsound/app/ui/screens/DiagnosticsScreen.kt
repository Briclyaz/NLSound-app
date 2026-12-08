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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nlsound.app.R
import com.nlsound.app.core.diagnostics.TinymixCheckStatus
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.FactRow
import com.nlsound.app.ui.components.FlatSectionCard
import com.nlsound.app.ui.components.ScreenTitleHeader
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.theme.MonoTextStyle
import kotlinx.coroutines.delay

@Composable
fun DiagnosticsScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onToggleUsbMic: () -> Unit,
    onRestartAudio: () -> Unit,
    onBuildSupportPack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var autoPoll by rememberSaveable { mutableStateOf(true) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Polls strictly while this screen is active AND app is in STARTED state (0% background drain).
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitleHeader(
                title = stringResource(R.string.nav_diagnostics),
                subtitle = stringResource(
                    if (autoPoll) R.string.diag_polling_active else R.string.diag_polling_paused,
                ),
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalIconButton(
                            onClick = { autoPoll = !autoPoll },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        ) {
                            Icon(
                                imageVector = if (autoPoll) AppIcons.Pause else AppIcons.Play,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        FilledTonalIconButton(
                            onClick = onRefresh,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        ) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = stringResource(R.string.diag_refresh),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                },
            )
        }

        // 1. Active ALSA / USB / AudioFlinger output
        item {
            SectionHeader(title = stringResource(R.string.diag_bitperfect_title))
            FlatSectionCard {
                if (diag.streams.isEmpty()) {
                    Text(
                        text = stringResource(R.string.diag_bitperfect_idle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    Column {
                        diag.streams.forEachIndexed { idx, stream ->
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${stream.source} · ${stream.cardName}",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    StatusPill(stream.sampleRate, StatusTone.OK)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "${stream.format} · ch ${stream.channels}",
                                    style = MonoTextStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stream.path,
                                    style = MonoTextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (idx < diag.streams.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Bluetooth A2DP
        item {
            SectionHeader(title = stringResource(R.string.diag_bt_title))
            FlatSectionCard {
                if (!diag.bluetooth.isConnected) {
                    Text(
                        text = stringResource(R.string.diag_bt_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    Column {
                        FactRow("Codec", diag.bluetooth.codecName, monoValue = true)
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        FactRow("Sample rate", diag.bluetooth.sampleRate, monoValue = true)
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        FactRow("Bits / Channel", "${diag.bluetooth.bitsPerSample} · ${diag.bluetooth.channelMode}", monoValue = true)
                    }
                }
            }
        }

        // 3. AudioFlinger Effect Chains
        item {
            SectionHeader(title = stringResource(R.string.diag_effects_title))
            FlatSectionCard {
                if (diag.effects.activeLines.isEmpty()) {
                    Text(
                        text = stringResource(R.string.diag_effects_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    Text(
                        text = diag.effects.activeLines.joinToString("\n"),
                        style = MonoTextStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        // 4. Tinymix Verification Table
        item {
            SectionHeader(title = stringResource(R.string.diag_tinymix_title))
            FlatSectionCard {
                if (diag.tinymix.rows.isEmpty()) {
                    Text(
                        text = stringResource(R.string.diag_tinymix_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.diag_tinymix_summary,
                                    diag.tinymix.total,
                                    diag.tinymix.okCount,
                                    diag.tinymix.mismatchCount,
                                    diag.tinymix.absentCount,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Card ${diag.tinymix.cardId}",
                                style = MonoTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        diag.tinymix.rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = row.control,
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${row.expected}  |  ${row.actual}",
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
                                StatusPill(badge, tone)
                            }
                            if (idx < diag.tinymix.rows.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. System Actions
        item {
            SectionHeader(title = stringResource(R.string.diag_actions_title))
            FlatSectionCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onToggleUsbMic,
                        enabled = !state.isApplying,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(AppIcons.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(
                                if (diag.usbMicFixActive || state.appliedConfig.usbDacMicFix) {
                                    R.string.diag_usb_mic_on
                                } else {
                                    R.string.diag_usb_mic_off
                                },
                            )
                        )
                    }

                    FilledTonalButton(
                        onClick = onRestartAudio,
                        enabled = !state.isApplying,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.diag_restart_audio))
                    }
                    Text(
                        text = stringResource(R.string.diag_restart_audio_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    FilledTonalButton(
                        onClick = onBuildSupportPack,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(AppIcons.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.diag_support_pack))
                    }
                    Text(
                        text = stringResource(R.string.diag_support_pack_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
