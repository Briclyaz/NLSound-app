package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveDropdownOption
import com.nlsound.app.ui.components.ExpressiveDropdownSelector
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.BitDepthDrcChart
import com.nlsound.app.ui.infographics.VolumeCurveChart
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.AudioCapabilities
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.GainScaleTruth
import com.nlsound.core.audio.InfographicMath
import com.nlsound.core.audio.PcmOutputRoute
import com.nlsound.core.audio.SampleRateOption
import com.nlsound.core.audio.TweakCheckId
import com.nlsound.core.audio.TweakComplianceItem
import com.nlsound.core.audio.TweakComplianceState
import com.nlsound.core.audio.TweakConfig
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun RxGainTuningCard(
    caps: AudioCapabilities,
    draft: TweakConfig,
    expert: Boolean,
    useTechnicalLabels: Boolean,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val palette = LocalStatusPalette.current
    val rxScale = caps.volumeTruth.rxScale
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
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(if (useTechnicalLabels) R.string.tweak_rx_gain_title else R.string.tweak_friendly_rx_gain_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (useTechnicalLabels) {
                        if (rxScale.isDbScaleKnown && rxScale.zeroDbRaw != null) {
                            stringResource(
                                R.string.tweak_gain_db_meta,
                                caps.stockRxVolume,
                                formatSignedDb(rxScale.rawToAbsoluteDb(caps.stockRxVolume) ?: 0f),
                                rxScale.zeroDbRaw!!,
                                formatStepDb(rxScale.stepDb!!),
                            )
                        } else {
                            stringResource(R.string.tweak_rx_gain_dynamic_meta, caps.stockRxVolume, caps.rxVolumeMin, rxMax)
                        }
                    } else {
                        stringResource(R.string.tweak_friendly_rx_gain_desc)
                    },
                    style = if (useTechnicalLabels) MaterialTheme.typography.labelSmall.tabularMono() else MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ExpressiveSwitch(
                checked = rxEnabled,
                onCheckedChange = { on ->
                    onUpdateDraft { it.copy(mediaVolumeGain = if (on) (caps.stockRxVolume + 6).coerceIn(caps.rxVolumeMin, rxMax) else null) }
                },
            )
        }
        if (rxEnabled) {
            Spacer(Modifier.height(12.dp))
            val displayRx = localRx.roundToInt()
            val aboveZeroWarn = rxScale.isAboveDigitalZero(displayRx) && displayRx > rxScale.stockRaw
            val labelText = formatGainValue(rxScale, displayRx, caps.stockRxVolume, useTechnicalLabels)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = stringResource(R.string.label_target_value),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelLarge.tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = if (displayRx > caps.rxSafeCap || aboveZeroWarn) palette.warn else MaterialTheme.colorScheme.primary,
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
            if (aboveZeroWarn) {
                Text(
                    text = stringResource(R.string.tweak_gain_above_zero_db_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.warn,
                )
            } else if (!expert && caps.rxVolumeMax > caps.rxSafeCap) {
                Text(
                    text = stringResource(R.string.tweak_friendly_safe_cap_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun MicGainTuningCard(
    caps: AudioCapabilities,
    draft: TweakConfig,
    expert: Boolean,
    useTechnicalLabels: Boolean,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val palette = LocalStatusPalette.current
    val micScale = caps.volumeTruth.micScale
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
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(if (useTechnicalLabels) R.string.tweak_mic_gain_title else R.string.tweak_friendly_mic_gain_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (useTechnicalLabels) {
                        if (micScale.isDbScaleKnown && micScale.zeroDbRaw != null) {
                            stringResource(
                                R.string.tweak_gain_db_meta,
                                caps.stockMicVolume,
                                formatSignedDb(micScale.rawToAbsoluteDb(caps.stockMicVolume) ?: 0f),
                                micScale.zeroDbRaw!!,
                                formatStepDb(micScale.stepDb!!),
                            )
                        } else {
                            stringResource(R.string.tweak_rx_gain_dynamic_meta, caps.stockMicVolume, caps.micVolumeMin, micMax)
                        }
                    } else {
                        stringResource(R.string.tweak_friendly_mic_gain_desc)
                    },
                    style = if (useTechnicalLabels) MaterialTheme.typography.labelSmall.tabularMono() else MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ExpressiveSwitch(
                checked = micEnabled,
                onCheckedChange = { on ->
                    onUpdateDraft { it.copy(micSensitivityGain = if (on) (caps.stockMicVolume + 4).coerceIn(caps.micVolumeMin, micMax) else null) }
                },
            )
        }
        if (micEnabled) {
            Spacer(Modifier.height(12.dp))
            val displayMic = localMic.roundToInt()
            val aboveZeroWarn = micScale.isAboveDigitalZero(displayMic) && displayMic > micScale.stockRaw
            val labelText = formatGainValue(micScale, displayMic, caps.stockMicVolume, useTechnicalLabels)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.label_target_value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelLarge.tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = if (displayMic > caps.micSafeCap || aboveZeroWarn) palette.warn else MaterialTheme.colorScheme.primary,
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
            if (aboveZeroWarn) {
                Text(
                    text = stringResource(R.string.tweak_gain_above_zero_db_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.warn,
                )
            }
        }
    }
}

@Composable
internal fun VolumeStepsTuningCard(
    caps: AudioCapabilities,
    draft: TweakConfig,
    expert: Boolean,
    useTechnicalLabels: Boolean,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val volEnabled = draft.volumeSteps != null
    val romCap = caps.volumeTruth.romMaxStepsCap
    val sliderMaxSteps = maxOf(
        caps.volumeTruth.effectiveMaxVolumeSteps,
        caps.stockVolumeSteps.coerceAtMost(TweakConfig.VOLUME_STEPS_MAX),
    ).coerceAtLeast(TweakConfig.VOLUME_STEPS_MIN)
    val defaultTargetSteps = 30.coerceIn(TweakConfig.VOLUME_STEPS_MIN, sliderMaxSteps)
    val stepPresets = when {
        sliderMaxSteps >= 60 -> listOf(25, 30, 45, 60)
        sliderMaxSteps >= 30 -> (
            listOf(20, 25, 30) +
                if (sliderMaxSteps >= 40) listOf(sliderMaxSteps) else emptyList()
            ).distinct()
        else -> listOf(
            TweakConfig.VOLUME_STEPS_MIN,
            (TweakConfig.VOLUME_STEPS_MIN + sliderMaxSteps) / 2,
            sliderMaxSteps,
        ).distinct()
    }
    val stepsVal = (draft.volumeSteps ?: defaultTargetSteps)
        .coerceIn(TweakConfig.VOLUME_STEPS_MIN, sliderMaxSteps)
    var localSteps by remember(stepsVal) { mutableFloatStateOf(stepsVal.toFloat()) }
    val patchedCurve = remember(caps.stockHeadsetCurve, caps.volumeCurveMaxIndex) {
        InfographicMath.computePatchedVolumeCurve(caps.stockHeadsetCurve, caps.volumeCurveMaxIndex, isSpeaker = false)
    }
    val subStepFactor = caps.volumeTruth.detectedSubStepFactor

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(if (useTechnicalLabels) R.string.tweak_volume_steps_title else R.string.tweak_friendly_vol_steps_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = when {
                        !useTechnicalLabels -> stringResource(R.string.tweak_friendly_vol_steps_desc, caps.stockVolumeSteps)
                        romCap != null -> stringResource(R.string.tweak_volume_steps_stock_cap_meta, caps.stockVolumeSteps, romCap)
                        else -> stringResource(R.string.tweak_volume_steps_stock_meta, caps.stockVolumeSteps)
                    },
                    style = if (useTechnicalLabels) MaterialTheme.typography.labelSmall.tabularMono() else MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ExpressiveSwitch(
                checked = volEnabled,
                onCheckedChange = { on ->
                    onUpdateDraft {
                        it.copy(volumeSteps = if (on) defaultTargetSteps else null)
                    }
                },
            )
        }
        if (volEnabled) {
            Spacer(Modifier.height(12.dp))
            val displaySteps = localSteps.roundToInt()
            ExpressiveConnectedToggleGroup(
                options = stepPresets.map { it.toString() },
                selectedIndex = stepPresets.indexOf(displaySteps),
                onSelected = { idx ->
                    val chosen = stepPresets[idx]
                    localSteps = chosen.toFloat()
                    onUpdateDraft { it.copy(volumeSteps = chosen) }
                },
                height = 40.dp,
            )
            Spacer(Modifier.height(6.dp))
            ExpressiveSlider(
                value = localSteps,
                onValueChange = { v -> localSteps = v },
                onValueChangeFinished = {
                    onUpdateDraft { it.copy(volumeSteps = localSteps.roundToInt()) }
                },
                valueRange = TweakConfig.VOLUME_STEPS_MIN.toFloat()..sliderMaxSteps.toFloat(),
            )
            Text(
                text = if (subStepFactor > 1) {
                    stringResource(
                        R.string.tweak_volume_steps_selected_with_fine,
                        displaySteps,
                        displaySteps * subStepFactor,
                    )
                } else {
                    stringResource(R.string.tweak_volume_steps_selected, displaySteps)
                },
                style = MaterialTheme.typography.labelMedium.tabularMono(),
                color = MaterialTheme.colorScheme.primary,
            )
            if (romCap != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.tweak_volume_steps_rom_cap_hint, romCap),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (caps.stockHeadsetCurve.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            VolumeCurveChart(
                stockPoints = caps.stockHeadsetCurve,
                patchedPoints = patchedCurve,
                maxIndex = caps.volumeCurveMaxIndex,
                isPatchedActive = volEnabled,
                stockSteps = caps.stockVolumeSteps,
                selectedSteps = if (volEnabled) localSteps.roundToInt() else caps.stockVolumeSteps,
            )
        }
    }
}

@Composable
internal fun PcmFormatTuningCard(
    caps: AudioCapabilities,
    draft: TweakConfig,
    complianceMap: Map<TweakCheckId, TweakComplianceItem>,
    useTechnicalLabels: Boolean,
    hasDolby: Boolean = false,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val palette = LocalStatusPalette.current
    val isDrcEffectivelyOff = draft.disableLimitersAndDrc ||
        complianceMap[TweakCheckId.DRC_LIMITERS]?.state == TweakComplianceState.ALREADY_DONE

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        var showPcmProofSheet by remember { mutableStateOf(false) }
        var showPerRouteEditor by rememberSaveable {
            mutableStateOf(draft.hasPerRoutePcmOverrides)
        }
        val pcmTruth = caps.pcmTruth

        if (showPcmProofSheet) {
            PcmResolutionProofSheet(
                pcmTruth = pcmTruth,
                onDismiss = { showPcmProofSheet = false },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(if (useTechnicalLabels) R.string.tweak_bit_depth_title else R.string.tweak_friendly_bit_depth_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (!useTechnicalLabels) {
                    Text(
                        text = stringResource(R.string.tweak_friendly_bit_depth_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val proofInteraction = remember { MutableInteractionSource() }
            val haptics = rememberAppHaptics()
            IconButton(
                onClick = {
                    haptics.click()
                    showPcmProofSheet = true
                },
                interactionSource = proofInteraction,
                modifier = Modifier.expressivePressScale(proofInteraction, pressedScale = ExpressivePressScale.COMPACT),
            ) {
                Icon(
                    imageVector = AppIcons.Info,
                    contentDescription = stringResource(R.string.pcm_proof_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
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
            onSelected = { idx ->
                onUpdateDraft {
                    it.copy(
                        bitDepth = bitsList[idx],
                        wiredBitDepth = null,
                        speakerBitDepth = null,
                        usbBitDepth = null,
                    )
                }
            },
            height = 40.dp,
        )

        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(if (useTechnicalLabels) R.string.tweak_sample_rate_title else R.string.tweak_friendly_sample_rate_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        val sampleRateOptions = caps.supportedSampleRates.map { rate ->
            val lbl = when (rate) {
                SampleRateOption.STOCK -> stringResource(R.string.option_stock)
                SampleRateOption.HZ_44100 -> "44.1 kHz"
                SampleRateOption.HZ_48000 -> "48 kHz"
                SampleRateOption.HZ_96000 -> "96 kHz"
                SampleRateOption.HZ_192000 -> "192 kHz"
                SampleRateOption.HZ_384000 -> "384 kHz"
            }
            val badge = when (rate) {
                SampleRateOption.HZ_96000,
                SampleRateOption.HZ_192000,
                SampleRateOption.HZ_384000,
                -> "Hi-Res"
                else -> null
            }
            ExpressiveDropdownOption(
                value = rate,
                label = lbl,
                badge = badge,
            )
        }
        ExpressiveDropdownSelector(
            options = sampleRateOptions,
            selectedValue = draft.sampleRate,
            onSelected = { rate ->
                onUpdateDraft {
                    it.copy(
                        sampleRate = rate,
                        wiredSampleRate = null,
                        speakerSampleRate = null,
                        usbSampleRate = null,
                    )
                }
            },
            leadingIcon = AppIcons.GraphicEq,
            monoValue = true,
        )

        val dolbyMaxHz = caps.halTruth.effectiveDolbySwMaxSampleRateHz
        val requestedMaxRateHz = listOfNotNull(
            draft.sampleRate.hz,
            draft.wiredSampleRate?.hz,
            draft.usbSampleRate?.hz,
            draft.speakerSampleRate?.hz,
        ).maxOrNull()
        val showDolbyRateCompatWarn = hasDolby &&
            dolbyMaxHz != null &&
            !draft.isDisableAllEffects &&
            requestedMaxRateHz != null &&
            requestedMaxRateHz > dolbyMaxHz

        if (showDolbyRateCompatWarn) {
            val dolbyMaxKhzLabel = if (dolbyMaxHz % 1000 == 0) {
                "${dolbyMaxHz / 1000}"
            } else {
                String.format(java.util.Locale.US, "%.1f", dolbyMaxHz / 1000f)
            }
            val isBypassed = draft.bypassDolbySampleRateGuard
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = if (isBypassed) {
                    palette.warn.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (isBypassed) R.string.pcm_dolby_compat_bypassed else R.string.pcm_dolby_compat_active,
                            dolbyMaxKhzLabel,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isBypassed) {
                            palette.warn
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            onUpdateDraft { it.copy(bypassDolbySampleRateGuard = !isBypassed) }
                        },
                    ) {
                        Text(
                            text = stringResource(
                                if (isBypassed) R.string.pcm_dolby_compat_restore else R.string.pcm_dolby_compat_disable,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }

        // Compact per-output summary ("How it will apply")
        if (pcmTruth.routes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.pcm_route_summary_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                listOf(PcmOutputRoute.WIRED, PcmOutputRoute.SPEAKER, PcmOutputRoute.USB).forEach { route ->
                    val rCap = pcmTruth.routes[route] ?: return@forEach
                    val requestedBit = when (route) {
                        PcmOutputRoute.WIRED -> draft.wiredBitDepth
                        PcmOutputRoute.SPEAKER -> draft.speakerBitDepth
                        PcmOutputRoute.USB -> draft.usbBitDepth
                    } ?: draft.bitDepth
                    val requestedRate = when (route) {
                        PcmOutputRoute.WIRED -> draft.wiredSampleRate
                        PcmOutputRoute.SPEAKER -> draft.speakerSampleRate
                        PcmOutputRoute.USB -> draft.usbSampleRate
                    } ?: draft.sampleRate
                    val effBit = draft.resolvedBitDepthFor(route, pcmTruth)
                    val effRate = draft.resolvedSampleRateFor(route, pcmTruth)
                    val clampedRate = pcmTruth.isClampedSampleRate(requestedRate, route) ||
                        (
                            route == PcmOutputRoute.USB &&
                                rCap.connectedDeviceName != null &&
                                requestedRate != SampleRateOption.STOCK &&
                                pcmTruth.runtimeSampleRateFor(requestedRate, route) != requestedRate
                            )
                    val clampedBit = pcmTruth.isClampedBitDepth(requestedBit, route) ||
                        (
                            route == PcmOutputRoute.USB &&
                                rCap.connectedDeviceName != null &&
                                requestedBit != BitDepthOption.STOCK &&
                                pcmTruth.runtimeBitDepthFor(requestedBit, route) != requestedBit
                            )
                    val routeLabel = when (route) {
                        PcmOutputRoute.WIRED -> stringResource(R.string.pcm_route_wired)
                        PcmOutputRoute.SPEAKER -> stringResource(R.string.pcm_route_speaker)
                        PcmOutputRoute.USB -> stringResource(R.string.pcm_route_usb)
                    }
                    val routeIcon = when (route) {
                        PcmOutputRoute.WIRED -> AppIcons.Headphones
                        PcmOutputRoute.SPEAKER -> AppIcons.Speaker
                        PcmOutputRoute.USB -> AppIcons.Memory
                    }
                    val effLabel = buildList {
                        if (effBit != BitDepthOption.STOCK) add("${effBit.bitWidth ?: "16"}-bit")
                        if (effRate != SampleRateOption.STOCK) {
                            add(
                                when (effRate) {
                                    SampleRateOption.HZ_44100 -> "44.1 kHz"
                                    SampleRateOption.HZ_48000 -> "48 kHz"
                                    SampleRateOption.HZ_96000 -> "96 kHz"
                                    SampleRateOption.HZ_192000 -> "192 kHz"
                                    SampleRateOption.HZ_384000 -> "384 kHz"
                                    SampleRateOption.STOCK -> ""
                                },
                            )
                        }
                    }.joinToString(" · ").ifBlank { stringResource(R.string.option_stock) }

                    val maxRateLabel = when (rCap.maxSampleRate) {
                        SampleRateOption.HZ_44100 -> "44.1 kHz"
                        SampleRateOption.HZ_48000 -> "48 kHz"
                        SampleRateOption.HZ_96000 -> "96 kHz"
                        SampleRateOption.HZ_192000 -> "192 kHz"
                        SampleRateOption.HZ_384000 -> "384 kHz"
                        SampleRateOption.STOCK -> "48 kHz"
                    }

                    val subtitleText = when {
                        route == PcmOutputRoute.USB && rCap.connectedDeviceName != null -> {
                            val dacRateStr = when (rCap.connectedMaxSampleRate) {
                                SampleRateOption.HZ_44100 -> "44.1 kHz"
                                SampleRateOption.HZ_48000 -> "48 kHz"
                                SampleRateOption.HZ_96000 -> "96 kHz"
                                SampleRateOption.HZ_192000 -> "192 kHz"
                                SampleRateOption.HZ_384000 -> "384 kHz"
                                else -> "48 kHz"
                            }
                            if (clampedRate || clampedBit) {
                                val limitStr = if (clampedBit) {
                                    "${rCap.connectedMaxBitDepth?.bitWidth ?: "16"}-bit · $dacRateStr"
                                } else {
                                    dacRateStr
                                }
                                stringResource(R.string.pcm_route_dac_limit, limitStr)
                            } else {
                                stringResource(R.string.pcm_route_up_to, dacRateStr)
                            }
                        }
                        route == PcmOutputRoute.USB -> {
                            stringResource(R.string.pcm_route_up_to, maxRateLabel)
                        }
                        clampedRate || clampedBit -> {
                            stringResource(R.string.pcm_route_driver_limit, maxRateLabel)
                        }
                        else -> {
                            stringResource(R.string.pcm_route_up_to, maxRateLabel)
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = routeIcon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = routeLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (clampedRate || clampedBit) {
                                        palette.warn
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            Text(
                                text = effLabel,
                                style = MaterialTheme.typography.labelMedium.tabularMono(),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            // Expandable per-output customization
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showPerRouteEditor = !showPerRouteEditor }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.pcm_route_customize),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                ExpressiveExpandChevron(
                    expanded = showPerRouteEditor,
                    tint = MaterialTheme.colorScheme.primary,
                    size = 18.dp,
                )
            }

            com.nlsound.app.ui.components.expressive.ExpressiveExpandable(visible = showPerRouteEditor) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(PcmOutputRoute.WIRED, PcmOutputRoute.SPEAKER, PcmOutputRoute.USB).forEach { route ->
                        val rCap = pcmTruth.routes[route] ?: return@forEach
                        val routeTitle = when (route) {
                            PcmOutputRoute.WIRED -> stringResource(R.string.pcm_route_wired)
                            PcmOutputRoute.SPEAKER -> stringResource(R.string.pcm_route_speaker)
                            PcmOutputRoute.USB -> stringResource(R.string.pcm_route_usb)
                        }
                        val curBit: BitDepthOption? = when (route) {
                            PcmOutputRoute.WIRED -> draft.wiredBitDepth
                            PcmOutputRoute.SPEAKER -> draft.speakerBitDepth
                            PcmOutputRoute.USB -> draft.usbBitDepth
                        }
                        val curRate: SampleRateOption? = when (route) {
                            PcmOutputRoute.WIRED -> draft.wiredSampleRate
                            PcmOutputRoute.SPEAKER -> draft.speakerSampleRate
                            PcmOutputRoute.USB -> draft.usbSampleRate
                        }
                        val autoLabel = stringResource(R.string.pcm_route_auto)
                        val bitChoices: List<BitDepthOption?> = listOf(null) + rCap.supportedBitDepths
                        val rateChoices: List<SampleRateOption?> = listOf(null) + rCap.supportedSampleRates

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = routeTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        ExpressiveDropdownSelector(
                                            options = bitChoices.map { opt ->
                                                ExpressiveDropdownOption(
                                                    value = opt,
                                                    label = when (opt) {
                                                        null -> autoLabel
                                                        BitDepthOption.STOCK -> stringResource(R.string.option_stock)
                                                        BitDepthOption.BIT_16 -> "16-bit"
                                                        BitDepthOption.BIT_24 -> "24-bit"
                                                        BitDepthOption.BIT_32 -> "32-bit"
                                                        BitDepthOption.FLOAT -> "Float"
                                                    },
                                                )
                                            },
                                            selectedValue = curBit,
                                            onSelected = { sel ->
                                                onUpdateDraft { c ->
                                                    when (route) {
                                                        PcmOutputRoute.WIRED -> c.copy(wiredBitDepth = sel)
                                                        PcmOutputRoute.SPEAKER -> c.copy(speakerBitDepth = sel)
                                                        PcmOutputRoute.USB -> c.copy(usbBitDepth = sel)
                                                    }
                                                }
                                            },
                                            monoValue = true,
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        ExpressiveDropdownSelector(
                                            options = rateChoices.map { opt ->
                                                ExpressiveDropdownOption(
                                                    value = opt,
                                                    label = when (opt) {
                                                        null -> autoLabel
                                                        SampleRateOption.STOCK -> stringResource(R.string.option_stock)
                                                        SampleRateOption.HZ_44100 -> "44.1 kHz"
                                                        SampleRateOption.HZ_48000 -> "48 kHz"
                                                        SampleRateOption.HZ_96000 -> "96 kHz"
                                                        SampleRateOption.HZ_192000 -> "192 kHz"
                                                        SampleRateOption.HZ_384000 -> "384 kHz"
                                                    },
                                                )
                                            },
                                            selectedValue = curRate,
                                            onSelected = { sel ->
                                                onUpdateDraft { c ->
                                                    when (route) {
                                                        PcmOutputRoute.WIRED -> c.copy(wiredSampleRate = sel)
                                                        PcmOutputRoute.SPEAKER -> c.copy(speakerSampleRate = sel)
                                                        PcmOutputRoute.USB -> c.copy(usbSampleRate = sel)
                                                    }
                                                }
                                            },
                                            monoValue = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (draft.hasPerRoutePcmOverrides) {
                        TextButton(
                            onClick = {
                                onUpdateDraft {
                                    it.copy(
                                        wiredBitDepth = null,
                                        wiredSampleRate = null,
                                        speakerBitDepth = null,
                                        speakerSampleRate = null,
                                        usbBitDepth = null,
                                        usbSampleRate = null,
                                    )
                                }
                            },
                        ) {
                            Text(text = stringResource(R.string.pcm_route_reset_auto))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        BitDepthDrcChart(
            selectedBitDepth = draft.bitDepth,
            drcDisabled = isDrcEffectivelyOff,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SmartPaTuningCard(
    hw: DeviceHardwareProfile,
    draft: TweakConfig,
    detailedMode: Boolean,
    onOpenAmpTuner: () -> Unit,
    onOpenAmpInspector: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.tweak_smartpa_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val tunerInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = { haptics.click(); onOpenAmpTuner() },
                    interactionSource = tunerInteraction,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .expressivePressScale(tunerInteraction, pressedScale = ExpressivePressScale.COMPACT),
                ) {
                    Text(stringResource(R.string.tweak_smartpa_open_tuner), style = MaterialTheme.typography.labelMedium)
                }
                if (detailedMode) {
                    val inspInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = { haptics.click(); onOpenAmpInspector() },
                        interactionSource = inspInteraction,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.expressivePressScale(inspInteraction, pressedScale = ExpressivePressScale.COMPACT),
                    ) {
                        Text(stringResource(R.string.tweak_smartpa_open_inspector), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AcdbTuningCard(
    hw: DeviceHardwareProfile,
    draft: TweakConfig,
    isCheckingRemoteAcdb: Boolean,
    expert: Boolean,
    onCheckRemoteAcdb: () -> Unit,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    detailedMode: Boolean = false,
    onOpenAcdbTuner: (() -> Unit)? = null,
    onOpenAcdbGraphInspector: (() -> Unit)? = null,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.tweak_acdb_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = stringResource(R.string.tweak_acdb_files_meta, hw.inventory.acdbFiles.size),
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                hw.capabilities.remoteAcdbArchiveName?.takeIf { it.isNotBlank() }?.let { archive ->
                    Text(
                        text = stringResource(R.string.tweak_acdb_github_found, archive),
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = palette.ok,
                    )
                }
            }
            if (isCheckingRemoteAcdb) {
                ExpressiveLoadingIndicator(size = 32.dp)
            } else {
                val acdbInteraction = remember { MutableInteractionSource() }
                OutlinedButton(
                    onClick = { haptics.click(); onCheckRemoteAcdb() },
                    interactionSource = acdbInteraction,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.expressivePressScale(
                        acdbInteraction,
                        pressedScale = ExpressivePressScale.COMPACT,
                    ),
                ) {
                    Text(stringResource(R.string.action_check_github_acdb), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val acdbDropdownOptions = buildList {
            add(
                ExpressiveDropdownOption(
                    value = AcdbModeOption.STOCK,
                    label = stringResource(R.string.option_stock),
                ),
            )
            if (hw.inventory.hasLegacyAcdbFiles) {
                add(
                    ExpressiveDropdownOption(
                        value = AcdbModeOption.ZERO_BASIC,
                        label = stringResource(R.string.acdb_zero_basic),
                    ),
                )
                add(
                    ExpressiveDropdownOption(
                        value = AcdbModeOption.ZERO_GENERAL,
                        label = stringResource(R.string.acdb_zero_general),
                    ),
                )
                if (expert) {
                    add(
                        ExpressiveDropdownOption(
                            value = AcdbModeOption.ZERO_SPEAKER,
                            label = stringResource(R.string.acdb_zero_speaker),
                        ),
                    )
                }
            }
            if (hw.supportsPrePatchedAcdb) {
                add(
                    ExpressiveDropdownOption(
                        value = AcdbModeOption.PREPATCHED_GITHUB,
                        label = stringResource(R.string.acdb_prepatched),
                        badge = "GitHub",
                    ),
                )
            }
            if ((hw.inventory.hasTunableAcdbFiles && onOpenAcdbTuner != null) ||
                draft.acdbRecipe?.hasActiveOperations == true ||
                draft.acdbMode == AcdbModeOption.DECLARATIVE_RECIPE
            ) {
                add(
                    ExpressiveDropdownOption(
                        value = AcdbModeOption.DECLARATIVE_RECIPE,
                        label = stringResource(R.string.acdb_declarative_recipe),
                        badge = "DSP",
                    ),
                )
            }
        }
        ExpressiveDropdownSelector(
            options = acdbDropdownOptions,
            selectedValue = draft.acdbMode,
            onSelected = { mode ->
                if (mode == AcdbModeOption.DECLARATIVE_RECIPE &&
                    draft.acdbRecipe?.hasActiveOperations != true &&
                    onOpenAcdbTuner != null
                ) {
                    onOpenAcdbTuner()
                } else {
                    onUpdateDraft { it.copy(acdbMode = mode) }
                }
            },
            leadingIcon = AppIcons.Layers,
        )
        if (hw.inventory.hasTunableAcdbFiles && onOpenAcdbTuner != null) {
            Spacer(Modifier.height(10.dp))
            val tunerInteraction = remember { MutableInteractionSource() }
            val opsCount = draft.acdbRecipe?.enabledOperations?.size ?: 0
            FilledTonalButton(
                onClick = {
                    haptics.click()
                    onOpenAcdbTuner()
                },
                interactionSource = tunerInteraction,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .expressivePressScale(
                        tunerInteraction,
                        pressedScale = ExpressivePressScale.COMPACT,
                    ),
            ) {
                Icon(AppIcons.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    text = if (opsCount > 0) {
                        stringResource(R.string.acdb_tuner_open_with_count, opsCount)
                    } else {
                        stringResource(R.string.acdb_tuner_open_action)
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        if (detailedMode && hw.inventory.hasTunableAcdbFiles && onOpenAcdbGraphInspector != null) {
            Spacer(Modifier.height(8.dp))
            val inspInteraction = remember { MutableInteractionSource() }
            OutlinedButton(
                onClick = {
                    haptics.click()
                    onOpenAcdbGraphInspector()
                },
                interactionSource = inspInteraction,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .expressivePressScale(
                        inspInteraction,
                        pressedScale = ExpressivePressScale.COMPACT,
                    ),
            ) {
                Icon(AppIcons.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    text = stringResource(R.string.acdb_insp_open_expert),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

internal fun formatSignedDb(db: Float): String {
    val formatted = String.format(Locale.US, "%.1f", db)
    return if (db > 0f) "+$formatted dB" else "$formatted dB"
}

internal fun formatStepDb(stepDb: Float): String =
    String.format(Locale.US, "%.1f", stepDb)

internal fun formatGainValue(
    scale: GainScaleTruth,
    raw: Int,
    stockRaw: Int,
    technical: Boolean,
): String {
    val delta = raw - stockRaw
    val signRaw = if (delta >= 0) "+$delta" else "$delta"
    if (!scale.isDbScaleKnown) {
        return if (technical) "$raw ($signRaw)" else signRaw
    }
    val deltaDbStr = formatSignedDb(scale.deltaDbFromStock(raw) ?: 0f)
    return if (technical) {
        val absDb = scale.rawToAbsoluteDb(raw)
        if (absDb != null) "$raw ($deltaDbStr · ${formatSignedDb(absDb)})" else "$raw ($deltaDbStr)"
    } else {
        deltaDbStr
    }
}
