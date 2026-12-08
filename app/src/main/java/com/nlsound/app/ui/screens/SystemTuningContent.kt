package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
 * Dynamic System Audio Tuning screen with inline M3 Expressive controls (zero forced bottom sheets),
 * live hardware-bounded sliders, expandable DSP infographics (Volume Curve, HPF 4Hz vs 25Hz,
 * Bit-Depth/DRC), and live XML diff preview.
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

    var showVolumeChart by remember { mutableStateOf(false) }
    var showHpfChart by remember { mutableStateOf(false) }
    var showBitDepthChart by remember { mutableStateOf(false) }
    var showInlineDiff by remember { mutableStateOf(false) }
    var showUnavailable by remember { mutableStateOf(false) }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Pending diff summary strip
        if (uiState.pendingSystemChangeCount > 0) {
            BentoCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.tuning_pending_title, uiState.pendingSystemChangeCount),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        val plan = uiState.pendingPlan
                        if (plan != null) {
                            Text(
                                text = stringResource(R.string.tuning_pending_plan_meta, plan.fileChanges.size, plan.propChanges.size, plan.alsaChanges.size),
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (uiState.isBuildingPlan) {
                        ExpressiveLoadingIndicator(size = 32.dp)
                    } else {
                        TextButton(onClick = { haptics.click(); showInlineDiff = !showInlineDiff }) {
                            Text(if (showInlineDiff) stringResource(R.string.action_hide_diff) else stringResource(R.string.action_live_diff))
                        }
                    }
                }

                AnimatedVisibility(visible = showInlineDiff && uiState.pendingPlan != null) {
                    val firstDiff = uiState.pendingPlan?.fileChanges?.firstOrNull { it.unifiedDiff.isNotBlank() }
                    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (firstDiff != null) {
                            Text(firstDiff.originalPath, style = MaterialTheme.typography.labelSmall.tabularMono(), color = MaterialTheme.colorScheme.primary)
                            ReadableDiffView(unifiedDiff = firstDiff.unifiedDiff, maxLines = 28)
                        } else {
                            Text(stringResource(R.string.tuning_diff_props_alsa_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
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
                            onClick = onDiscardDraft,
                        ),
                    ),
                    height = 42.dp,
                )
            }
        }

        // Quick preset chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.tuning_quick_presets), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { haptics.reset(); onApplyPreset(PresetId.STOCK) }) {
                Text(stringResource(R.string.preset_stock))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

        // === SECTION 1: Volume & Hardware Gain (Dynamic ALSA / XML Ranges) ===
        SectionHeader(
            title = stringResource(R.string.tuning_section_gain),
            subtitle = stringResource(R.string.tuning_section_gain_sub),
        )

        // 1A. Dynamic RX Media Volume Gain
        if (caps.hasRxVolumeControl || hw.inventory.mixerPaths.isNotEmpty()) {
            val rxMax = if (expert) caps.rxVolumeMax else caps.rxSafeCap.coerceAtMost(caps.rxVolumeMax)
            val rxEnabled = draft.mediaVolumeGain != null
            val rxVal = (draft.mediaVolumeGain ?: caps.stockRxVolume).coerceIn(caps.rxVolumeMin, rxMax)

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
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.label_target_value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val delta = rxVal - caps.stockRxVolume
                        val signStr = if (delta >= 0) "+$delta" else "$delta"
                        Text(
                            text = "$rxVal ($signStr)",
                            style = MaterialTheme.typography.labelLarge.tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = if (rxVal > caps.rxSafeCap) palette.warn else MaterialTheme.colorScheme.primary,
                        )
                    }
                    ExpressiveSlider(
                        value = rxVal.toFloat(),
                        onValueChange = { v -> onUpdateDraft { it.copy(mediaVolumeGain = v.roundToInt()) } },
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

        // 1B. Dynamic DEC Microphone Sensitivity Gain
        if (caps.hasMicVolumeControl || hw.inventory.mixerPaths.isNotEmpty()) {
            val micMax = if (expert) caps.micVolumeMax else caps.micSafeCap.coerceAtMost(caps.micVolumeMax)
            val micEnabled = draft.micSensitivityGain != null
            val micVal = (draft.micSensitivityGain ?: caps.stockMicVolume).coerceIn(caps.micVolumeMin, micMax)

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
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.label_target_value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = micVal.toString(),
                            style = MaterialTheme.typography.labelLarge.tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = if (micVal > caps.micSafeCap) palette.warn else MaterialTheme.colorScheme.primary,
                        )
                    }
                    ExpressiveSlider(
                        value = micVal.toFloat(),
                        onValueChange = { v -> onUpdateDraft { it.copy(micSensitivityGain = v.roundToInt()) } },
                        valueRange = caps.micVolumeMin.toFloat()..micMax.toFloat(),
                        safeCapValue = if (expert) caps.micSafeCap.toFloat() else null,
                    )
                }
            }
        }

        // 1C. Volume Steps + Live Volume Curve Infographic
        if (!hw.isVolumeStepsProtected) {
            val volEnabled = draft.volumeSteps != null
            val stepsVal = (draft.volumeSteps ?: 30).coerceIn(15, 100)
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
                    ExpressiveConnectedToggleGroup(
                        options = listOf("25", "30", "45", "60"),
                        selectedIndex = listOf(25, 30, 45, 60).indexOf(stepsVal),
                        onSelected = { idx -> onUpdateDraft { it.copy(volumeSteps = listOf(25, 30, 45, 60)[idx]) } },
                        height = 38.dp,
                    )
                    Spacer(Modifier.height(4.dp))
                    ExpressiveSlider(
                        value = stepsVal.toFloat(),
                        onValueChange = { v -> onUpdateDraft { it.copy(volumeSteps = v.roundToInt()) } },
                        valueRange = 15f..100f,
                    )
                    Text(
                        text = stringResource(R.string.tweak_volume_steps_selected, stepsVal),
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
                AnimatedVisibility(visible = showVolumeChart) {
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

        // === SECTION 2: Format, Sample Rate & Dynamic Range ===
        SectionHeader(
            title = stringResource(R.string.tuning_section_format),
            subtitle = stringResource(R.string.tuning_section_format_sub),
        )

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
            AnimatedVisibility(visible = showBitDepthChart) {
                BitDepthDrcChart(
                    selectedBitDepth = draft.bitDepth,
                    drcDisabled = draft.disableLimitersAndDrc,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        // === SECTION 3: Analog Path, HPF 4 Hz & Hardware Engine ===
        SectionHeader(
            title = stringResource(R.string.tuning_section_hardware),
            subtitle = stringResource(R.string.tuning_section_hardware_sub),
        )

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
                AnimatedVisibility(visible = showHpfChart) {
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
            Spacer(Modifier.height(8.dp))
            InlineSwitchRow(
                title = stringResource(R.string.tweak_buildprop_title),
                subtitle = stringResource(R.string.tweak_buildprop_desc),
                checked = draft.buildPropEngineTweaks,
                onChecked = { on -> onUpdateDraft { it.copy(buildPropEngineTweaks = on) } },
            )
            Spacer(Modifier.height(8.dp))
            InlineSwitchRow(
                title = stringResource(R.string.tweak_bluetooth_title),
                subtitle = stringResource(R.string.tweak_bluetooth_desc),
                checked = draft.bluetoothOptimization,
                onChecked = { on -> onUpdateDraft { it.copy(bluetoothOptimization = on) } },
            )
            if (hw.inventory.hasDirectPcmPolicies) {
                Spacer(Modifier.height(8.dp))
                InlineSwitchRow(
                    title = stringResource(R.string.tweak_direct_pcm_title),
                    subtitle = stringResource(R.string.tweak_direct_pcm_desc),
                    checked = draft.directPcmRouting,
                    onChecked = { on -> onUpdateDraft { it.copy(directPcmRouting = on) } },
                )
            }
            if (hw.inventory.hasVendorFeatures) {
                Spacer(Modifier.height(8.dp))
                InlineSwitchRow(
                    title = stringResource(R.string.tweak_vendor_features_title),
                    subtitle = stringResource(R.string.tweak_vendor_features_desc),
                    checked = draft.unlockVendorFeatures,
                    onChecked = { on -> onUpdateDraft { it.copy(unlockVendorFeatures = on) } },
                )
            }
            Spacer(Modifier.height(8.dp))
            InlineSwitchRow(
                title = stringResource(R.string.tweak_usb_mic_title),
                subtitle = stringResource(R.string.tweak_usb_mic_desc),
                checked = draft.usbDacMicFix,
                onChecked = { on -> onUpdateDraft { it.copy(usbDacMicFix = on) } },
            )
        }

        // === SECTION 4: System Effects Policy & ACDB ===
        SectionHeader(title = stringResource(R.string.tuning_section_dsp_acdb))

        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.tweak_effects_policy_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.tweak_effects_policy_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            ExpressiveConnectedToggleGroup(
                options = listOf(
                    stringResource(R.string.option_stock),
                    stringResource(R.string.effects_partial),
                    stringResource(R.string.effects_disable_all),
                ),
                selectedIndex = draft.effectsPolicy.ordinal,
                onSelected = { idx -> onUpdateDraft { it.copy(effectsPolicy = EffectsPolicyOption.entries[idx]) } },
                height = 38.dp,
            )
            if (draft.effectsPolicy == EffectsPolicyOption.DISABLE_ALL) {
                Spacer(Modifier.height(8.dp))
                StatusPill(
                    text = stringResource(R.string.effects_disable_dolby_note),
                    color = palette.warn,
                    containerColor = palette.warnContainer,
                )
            }

            if (hw.inventory.acdbFiles.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(Modifier.height(12.dp))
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

        // Collapsed Unavailable Tweaks explanation card
        if (unavailableItems.isNotEmpty()) {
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
                AnimatedVisibility(visible = showUnavailable) {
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

        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun InlineSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    val haptics = rememberAppHaptics()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = { next ->
                haptics.toggle(next)
                onChecked(next)
            },
        )
    }
}
