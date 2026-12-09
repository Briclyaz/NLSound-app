package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.BitDepthDrcChart
import com.nlsound.app.ui.infographics.HpfResponseChart
import com.nlsound.app.ui.infographics.VolumeCurveChart
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.EffectsPolicyOption
import com.nlsound.core.audio.InfographicMath
import com.nlsound.core.audio.PresetId
import com.nlsound.core.audio.SampleRateOption
import com.nlsound.core.audio.TweakConfig
import kotlin.math.roundToInt

/**
 * Dynamic System Audio Tuning screen built on LazyColumn with stable keys and a docked bottom
 * pending-changes bar so toggling any switch NEVER jumps the scroll position or stalls the UI thread.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SystemTuningContent(
    uiState: AppUiState,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    onApplyPreset: (PresetId) -> Unit,
    onDiscardDraft: () -> Unit,
    onOpenPlanReview: () -> Unit,
    onCheckRemoteAcdb: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    val hw = uiState.hardware
    val caps = hw.capabilities
    val draft = uiState.draftConfig
    val expert = uiState.expertMode
    val pendingCount = uiState.pendingSystemChangeCount

    var showVolumeChart by remember { mutableStateOf(false) }
    var showHpfChart by remember { mutableStateOf(false) }
    var showBitDepthChart by remember { mutableStateOf(false) }
    var showInlineDiff by remember { mutableStateOf(false) }
    var showUnavailable by remember { mutableStateOf(false) }

    LaunchedEffect(pendingCount) {
        if (pendingCount == 0) showInlineDiff = false
    }

    val unavailableItems = remember(hw) {
        buildList {
            if (hw.isVolumeStepsProtected) add(R.string.tweak_volume_steps_title)
            if (!caps.hasRxVolumeControl && hw.inventory.mixerPaths.isEmpty()) add(R.string.tweak_rx_gain_title)
            if (!caps.hasMicVolumeControl && hw.inventory.mixerPaths.isEmpty()) add(R.string.tweak_mic_gain_title)
            if (!hw.inventory.hasVendorFeatures) add(R.string.tweak_vendor_features_title)
            if (!caps.hasHpfSupport && hw.inventory.mixerPaths.isEmpty()) add(R.string.tweak_hpf_title)
            if (!hw.inventory.hasDirectPcmPolicies) add(R.string.tweak_direct_pcm_title)
            if (hw.inventory.acdbFiles.isEmpty()) add(R.string.tweak_acdb_title)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = if (pendingCount > 0) 136.dp else 18.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Quick presets
            item(key = "presets") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.tuning_quick_presets),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { haptics.reset(); onApplyPreset(PresetId.STOCK) }) {
                            Text(stringResource(R.string.preset_stock))
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            PresetId.BASIC to R.string.preset_basic,
                            PresetId.NO_DSP to R.string.preset_no_dsp,
                            PresetId.HIGHER_VOLUME to R.string.preset_higher_vol,
                            PresetId.BT_AND_DIRECT to R.string.preset_bt_direct,
                        ).forEach { (preset, labelRes) ->
                            FilterChip(
                                selected = false,
                                onClick = { haptics.click(); onApplyPreset(preset) },
                                shape = RoundedCornerShape(50),
                                label = { Text(stringResource(labelRes)) },
                            )
                        }
                    }
                }
            }

            // === SECTION 1: Volume & Hardware Gain ===
            item(key = "gain_header") {
                SectionHeader(
                    title = stringResource(R.string.tuning_section_gain),
                    subtitle = stringResource(R.string.tuning_section_gain_sub),
                )
            }

            if (caps.hasRxVolumeControl || hw.inventory.mixerPaths.isNotEmpty()) {
                item(key = "rx_gain") {
                    val rxMax = if (expert) caps.rxVolumeMax else caps.rxSafeCap.coerceAtMost(caps.rxVolumeMax)
                    val rxEnabled = draft.mediaVolumeGain != null
                    val rxVal = (draft.mediaVolumeGain ?: caps.stockRxVolume).coerceIn(caps.rxVolumeMin, rxMax)
                    var localRx by remember(rxVal) { mutableFloatStateOf(rxVal.toFloat()) }

                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.tweak_rx_gain_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = stringResource(R.string.tweak_rx_gain_dynamic_meta, caps.stockRxVolume, caps.rxVolumeMin, rxMax),
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = rxEnabled,
                                onCheckedChange = { on ->
                                    haptics.toggle(on)
                                    onUpdateDraft { it.copy(mediaVolumeGain = if (on) (caps.stockRxVolume + 6).coerceIn(caps.rxVolumeMin, rxMax) else null) }
                                },
                            )
                        }
                        if (rxEnabled) {
                            Spacer(Modifier.height(8.dp))
                            val displayRx = localRx.roundToInt()
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.label_target_value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val delta = displayRx - caps.stockRxVolume
                                val signStr = if (delta >= 0) "+$delta" else "$delta"
                                Text(
                                    text = "$displayRx ($signStr)",
                                    style = MaterialTheme.typography.labelLarge.tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = if (displayRx > caps.rxSafeCap) palette.warn else MaterialTheme.colorScheme.primary,
                                )
                            }
                            ExpressiveSlider(
                                value = localRx,
                                onValueChange = { v -> localRx = v },
                                onValueChangeFinished = {
                                    onUpdateDraft { it.copy(mediaVolumeGain = localRx.roundToInt()) }
                                },
                                valueRange = caps.rxVolumeMin.toFloat()..rxMax.toFloat(),
                                safeCapValue = if (expert) caps.rxSafeCap.toFloat() else null,
                            )
                            if (!expert && caps.rxVolumeMax > caps.rxSafeCap) {
                                Text(
                                    text = stringResource(R.string.tweak_safe_cap_hint, caps.rxSafeCap),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (caps.hasMicVolumeControl || hw.inventory.mixerPaths.isNotEmpty()) {
                item(key = "mic_gain") {
                    val micMax = if (expert) caps.micVolumeMax else caps.micSafeCap.coerceAtMost(caps.micVolumeMax)
                    val micEnabled = draft.micSensitivityGain != null
                    val micVal = (draft.micSensitivityGain ?: caps.stockMicVolume).coerceIn(caps.micVolumeMin, micMax)
                    var localMic by remember(micVal) { mutableFloatStateOf(micVal.toFloat()) }

                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.tweak_mic_gain_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = stringResource(R.string.tweak_mic_gain_dynamic_meta, caps.stockMicVolume, caps.micVolumeMin, micMax),
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = micEnabled,
                                onCheckedChange = { on ->
                                    haptics.toggle(on)
                                    onUpdateDraft { it.copy(micSensitivityGain = if (on) (caps.stockMicVolume + 4).coerceIn(caps.micVolumeMin, micMax) else null) }
                                },
                            )
                        }
                        if (micEnabled) {
                            Spacer(Modifier.height(8.dp))
                            val displayMic = localMic.roundToInt()
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.label_target_value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = displayMic.toString(),
                                    style = MaterialTheme.typography.labelLarge.tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = if (displayMic > caps.micSafeCap) palette.warn else MaterialTheme.colorScheme.primary,
                                )
                            }
                            ExpressiveSlider(
                                value = localMic,
                                onValueChange = { v -> localMic = v },
                                onValueChangeFinished = {
                                    onUpdateDraft { it.copy(micSensitivityGain = localMic.roundToInt()) }
                                },
                                valueRange = caps.micVolumeMin.toFloat()..micMax.toFloat(),
                                safeCapValue = if (expert) caps.micSafeCap.toFloat() else null,
                            )
                        }
                    }
                }
            }

            if (!hw.isVolumeStepsProtected) {
                item(key = "vol_steps") {
                    val volEnabled = draft.volumeSteps != null
                    val stepsVal = (draft.volumeSteps ?: 30).coerceIn(15, 100)
                    var localSteps by remember(stepsVal) { mutableFloatStateOf(stepsVal.toFloat()) }
                    val patchedCurve = remember(caps.stockHeadsetCurve, caps.volumeCurveMaxIndex) {
                        InfographicMath.computePatchedVolumeCurve(caps.stockHeadsetCurve, caps.volumeCurveMaxIndex, isSpeaker = false)
                    }
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.tweak_volume_steps_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = stringResource(R.string.tweak_volume_steps_stock_meta, caps.stockVolumeSteps),
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = volEnabled,
                                onCheckedChange = { on ->
                                    haptics.toggle(on)
                                    onUpdateDraft { it.copy(volumeSteps = if (on) 30 else null) }
                                },
                            )
                        }
                        if (volEnabled) {
                            Spacer(Modifier.height(8.dp))
                            val displaySteps = localSteps.roundToInt()
                            ExpressiveConnectedToggleGroup(
                                options = listOf("25", "30", "45", "60"),
                                selectedIndex = listOf(25, 30, 45, 60).indexOf(displaySteps),
                                onSelected = { idx ->
                                    val chosen = listOf(25, 30, 45, 60)[idx]
                                    localSteps = chosen.toFloat()
                                    onUpdateDraft { it.copy(volumeSteps = chosen) }
                                },
                                height = 38.dp,
                            )
                            Spacer(Modifier.height(4.dp))
                            ExpressiveSlider(
                                value = localSteps,
                                onValueChange = { v -> localSteps = v },
                                onValueChangeFinished = {
                                    onUpdateDraft { it.copy(volumeSteps = localSteps.roundToInt()) }
                                },
                                valueRange = 15f..100f,
                            )
                            Text(
                                text = stringResource(R.string.tweak_volume_steps_selected, displaySteps),
                                style = MaterialTheme.typography.labelMedium.tabularMono(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        TextButton(
                            onClick = { haptics.click(); showVolumeChart = !showVolumeChart },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(if (showVolumeChart) stringResource(R.string.action_hide_graph) else stringResource(R.string.action_show_volume_curve))
                        }
                        if (showVolumeChart) {
                            VolumeCurveChart(
                                stockPoints = caps.stockHeadsetCurve,
                                patchedPoints = patchedCurve,
                                maxIndex = caps.volumeCurveMaxIndex,
                                isPatchedActive = volEnabled,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }

            // === SECTION 2: Format, Sample Rate & Dynamic Range ===
            item(key = "format_header") {
                SectionHeader(
                    title = stringResource(R.string.tuning_section_format),
                    subtitle = stringResource(R.string.tuning_section_format_sub),
                )
            }

            item(key = "format_card") {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.tweak_bit_depth_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    val bitsList = caps.supportedBitDepths
                    ExpressiveConnectedToggleGroup(
                        options = bitsList.map { opt ->
                            when (opt) {
                                BitDepthOption.STOCK -> stringResource(R.string.option_stock)
                                BitDepthOption.BIT_16 -> "16"
                                BitDepthOption.BIT_24 -> "24"
                                BitDepthOption.BIT_32 -> "32"
                                BitDepthOption.FLOAT -> "Float"
                            }
                        },
                        selectedIndex = bitsList.indexOf(draft.bitDepth).coerceAtLeast(0),
                        onSelected = { idx -> onUpdateDraft { it.copy(bitDepth = bitsList[idx]) } },
                        height = 38.dp,
                    )

                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.tweak_sample_rate_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        caps.supportedSampleRates.forEach { rate ->
                            val lbl = when (rate) {
                                SampleRateOption.STOCK -> stringResource(R.string.option_stock)
                                SampleRateOption.HZ_44100 -> "44.1 kHz"
                                SampleRateOption.HZ_48000 -> "48 kHz"
                                SampleRateOption.HZ_96000 -> "96 kHz"
                                SampleRateOption.HZ_192000 -> "192 kHz"
                                SampleRateOption.HZ_384000 -> "384 kHz"
                            }
                            FilterChip(
                                selected = draft.sampleRate == rate,
                                onClick = { haptics.click(); onUpdateDraft { it.copy(sampleRate = rate) } },
                                shape = RoundedCornerShape(50),
                                label = { Text(lbl, style = MaterialTheme.typography.labelMedium.tabularMono()) },
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Spacer(Modifier.height(8.dp))
                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_drc_title),
                        subtitle = stringResource(R.string.tweak_drc_desc),
                        checked = draft.disableLimitersAndDrc,
                        onChecked = { on -> onUpdateDraft { it.copy(disableLimitersAndDrc = on) } },
                    )

                    TextButton(
                        onClick = { haptics.click(); showBitDepthChart = !showBitDepthChart },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(if (showBitDepthChart) stringResource(R.string.action_hide_graph) else stringResource(R.string.action_show_dr_graph))
                    }
                    if (showBitDepthChart) {
                        BitDepthDrcChart(
                            selectedBitDepth = draft.bitDepth,
                            drcDisabled = draft.disableLimitersAndDrc,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            // === SECTION 3: Hardware, Codec, Resampler & Bluetooth (100% Dolby-Safe) ===
            item(key = "hw_header") {
                SectionHeader(
                    title = stringResource(R.string.tuning_section_hardware),
                    subtitle = stringResource(R.string.tuning_section_hardware_sub),
                )
            }

            item(key = "hw_card") {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    if (caps.hasHpfSupport || hw.inventory.mixerPaths.isNotEmpty()) {
                        InlineSwitchRow(
                            title = stringResource(R.string.tweak_hpf_title),
                            subtitle = stringResource(R.string.tweak_hpf_desc),
                            checked = draft.headphoneHpf4Hz,
                            onChecked = { on -> onUpdateDraft { it.copy(headphoneHpf4Hz = on) } },
                        )
                        TextButton(
                            onClick = { haptics.click(); showHpfChart = !showHpfChart },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(if (showHpfChart) stringResource(R.string.action_hide_graph) else stringResource(R.string.action_show_hpf_graph))
                        }
                        if (showHpfChart) {
                            HpfResponseChart(
                                is4HzActive = draft.headphoneHpf4Hz,
                                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Spacer(Modifier.height(8.dp))
                    }

                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_tinymix_title),
                        subtitle = stringResource(R.string.tweak_tinymix_desc),
                        checked = draft.hardwareTinymixTweaks,
                        onChecked = { on -> onUpdateDraft { it.copy(hardwareTinymixTweaks = on) } },
                    )
                    Spacer(Modifier.height(10.dp))
                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_buildprop_title),
                        subtitle = stringResource(R.string.tweak_buildprop_desc),
                        checked = draft.buildPropEngineTweaks,
                        onChecked = { on -> onUpdateDraft { it.copy(buildPropEngineTweaks = on) } },
                    )
                    Spacer(Modifier.height(10.dp))
                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_bluetooth_title),
                        subtitle = stringResource(R.string.tweak_bluetooth_desc),
                        checked = draft.bluetoothOptimization,
                        onChecked = { on -> onUpdateDraft { it.copy(bluetoothOptimization = on) } },
                    )
                    if (hw.inventory.hasVendorFeatures) {
                        Spacer(Modifier.height(10.dp))
                        InlineSwitchRow(
                            title = stringResource(R.string.tweak_vendor_features_title),
                            subtitle = stringResource(R.string.tweak_vendor_features_desc),
                            checked = draft.unlockVendorFeatures,
                            onChecked = { on -> onUpdateDraft { it.copy(unlockVendorFeatures = on) } },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_usb_mic_title),
                        subtitle = stringResource(R.string.tweak_usb_mic_desc),
                        checked = draft.usbDacMicFix,
                        onChecked = { on -> onUpdateDraft { it.copy(usbDacMicFix = on) } },
                    )
                }
            }

            // === SECTION 4: Granular Audio Effects & Direct Bypass (Clear Dolby Compatibility) ===
            item(key = "effects_header") {
                SectionHeader(
                    title = stringResource(R.string.tuning_section_dsp_acdb),
                    subtitle = stringResource(R.string.tuning_section_dsp_acdb_sub),
                )
            }

            item(key = "effects_card") {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_disable_spatializer_title),
                        subtitle = stringResource(R.string.tweak_disable_spatializer_desc),
                        checked = draft.effectiveDisableSpatializer,
                        enabled = !draft.isDisableAllEffects,
                        onChecked = { on ->
                            onUpdateDraft {
                                it.copy(
                                    disableSpatializer = on,
                                    effectsPolicy = if (!on && it.effectsPolicy == EffectsPolicyOption.PARTIAL) EffectsPolicyOption.STOCK else it.effectsPolicy,
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_disable_oem_fx_title),
                        subtitle = stringResource(R.string.tweak_disable_oem_fx_desc),
                        checked = draft.effectiveDisableOemEffects,
                        enabled = !draft.isDisableAllEffects,
                        onChecked = { on ->
                            onUpdateDraft {
                                it.copy(
                                    disableOemEffects = on,
                                    effectsPolicy = if (!on && it.effectsPolicy == EffectsPolicyOption.PARTIAL) EffectsPolicyOption.STOCK else it.effectsPolicy,
                                )
                            }
                        },
                    )

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Spacer(Modifier.height(12.dp))

                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_aaudio_mmap_title),
                        subtitle = stringResource(R.string.tweak_aaudio_mmap_desc),
                        checked = draft.aaudioMmapLowLatency,
                        onChecked = { on -> onUpdateDraft { it.copy(aaudioMmapLowLatency = on) } },
                        warningBadge = if (draft.aaudioMmapLowLatency) stringResource(R.string.tweak_dolby_bypass_badge) else null,
                    )
                    Spacer(Modifier.height(10.dp))
                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_hifi_direct_path_title),
                        subtitle = stringResource(R.string.tweak_hifi_direct_path_desc),
                        checked = draft.hifiDirectPathProps,
                        onChecked = { on -> onUpdateDraft { it.copy(hifiDirectPathProps = on) } },
                        warningBadge = if (draft.hifiDirectPathProps) stringResource(R.string.tweak_dolby_risk_badge) else null,
                    )
                    if (hw.inventory.hasDirectPcmPolicies) {
                        Spacer(Modifier.height(10.dp))
                        InlineSwitchRow(
                            title = stringResource(R.string.tweak_direct_pcm_title),
                            subtitle = stringResource(R.string.tweak_direct_pcm_desc),
                            checked = draft.directPcmRouting,
                            onChecked = { on -> onUpdateDraft { it.copy(directPcmRouting = on) } },
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Spacer(Modifier.height(12.dp))

                    InlineSwitchRow(
                        title = stringResource(R.string.tweak_disable_all_fx_title),
                        subtitle = stringResource(R.string.tweak_disable_all_fx_desc),
                        checked = draft.isDisableAllEffects,
                        onChecked = { on ->
                            onUpdateDraft {
                                it.copy(
                                    effectsPolicy = if (on) EffectsPolicyOption.DISABLE_ALL else EffectsPolicyOption.STOCK,
                                )
                            }
                        },
                        warningBadge = if (draft.isDisableAllEffects) stringResource(R.string.effects_disable_dolby_note) else null,
                    )
                }
            }

            // === SECTION 5: ACDB Calibration ===
            if (hw.inventory.acdbFiles.isNotEmpty()) {
                item(key = "acdb_card") {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.tweak_acdb_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = stringResource(R.string.tweak_acdb_files_meta, hw.inventory.acdbFiles.size),
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (uiState.isCheckingRemoteAcdb) {
                                ExpressiveLoadingIndicator(size = 32.dp)
                            } else {
                                OutlinedButton(
                                    onClick = { haptics.click(); onCheckRemoteAcdb() },
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Text(stringResource(R.string.action_check_github_acdb), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        val acdbOptions = buildList {
                            add(AcdbModeOption.STOCK to R.string.option_stock)
                            add(AcdbModeOption.ZERO_BASIC to R.string.acdb_zero_basic)
                            add(AcdbModeOption.ZERO_GENERAL to R.string.acdb_zero_general)
                            if (expert) add(AcdbModeOption.ZERO_SPEAKER to R.string.acdb_zero_speaker)
                            if (hw.supportsPrePatchedAcdb) add(AcdbModeOption.PREPATCHED_GITHUB to R.string.acdb_prepatched)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            acdbOptions.forEach { (mode, lblRes) ->
                                FilterChip(
                                    selected = draft.acdbMode == mode,
                                    onClick = { haptics.click(); onUpdateDraft { it.copy(acdbMode = mode) } },
                                    shape = RoundedCornerShape(50),
                                    label = { Text(stringResource(lblRes)) },
                                )
                            }
                        }
                    }
                }
            }

            // Collapsed Unavailable Tweaks explanation card
            if (unavailableItems.isNotEmpty()) {
                item(key = "unavailable_card") {
                    BentoCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showUnavailable = !showUnavailable },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.tuning_unavailable_count, unavailableItems.size),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                imageVector = if (showUnavailable) AppIcons.ChevronUp else AppIcons.ChevronDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (showUnavailable) {
                            Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.tuning_unavailable_reason),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                unavailableItems.forEach { resId ->
                                    Text("• ${stringResource(resId)}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Docked Pending Changes Action Bar — pinned cleanly at the bottom so toggling NEVER shifts scroll position!
        AnimatedVisibility(
            visible = pendingCount > 0,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.tuning_pending_title, pendingCount),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val plan = uiState.pendingPlan
                            val metaText = when {
                                uiState.isBuildingPlan -> stringResource(R.string.tuning_plan_calculating)
                                plan != null -> stringResource(R.string.tuning_pending_plan_meta, plan.fileChanges.size, plan.propChanges.size, plan.alsaChanges.size)
                                else -> "—"
                            }
                            Text(
                                text = metaText,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            enabled = !uiState.isBuildingPlan && uiState.pendingPlan != null,
                            onClick = { haptics.click(); showInlineDiff = !showInlineDiff },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(if (showInlineDiff) stringResource(R.string.action_hide_diff) else stringResource(R.string.action_live_diff))
                        }
                    }

                    if (showInlineDiff && uiState.pendingPlan != null) {
                        val firstDiff = uiState.pendingPlan.fileChanges.firstOrNull { it.unifiedDiff.isNotBlank() }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (firstDiff != null) {
                                Text(firstDiff.originalPath, style = MaterialTheme.typography.labelSmall.tabularMono(), color = MaterialTheme.colorScheme.primary)
                                ReadableDiffView(unifiedDiff = firstDiff.unifiedDiff, maxLines = 18)
                            } else {
                                Text(stringResource(R.string.tuning_diff_props_alsa_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.action_review_apply),
                                style = ExpressiveButtonStyle.FILLED,
                                onClick = onOpenPlanReview,
                            ),
                            ExpressiveActionItem(
                                label = stringResource(R.string.action_discard),
                                style = ExpressiveButtonStyle.OUTLINED,
                                isDestructive = true,
                                weight = 0.58f,
                                onClick = onDiscardDraft,
                            ),
                        ),
                        height = 42.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    enabled: Boolean = true,
    warningBadge: String? = null,
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = { next ->
                    haptics.toggle(next)
                    onChecked(next)
                },
            )
        }
        if (!warningBadge.isNullOrBlank()) {
            StatusPill(
                text = warningBadge,
                color = palette.warn,
                containerColor = palette.warnContainer,
            )
        }
    }
}
