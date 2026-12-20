package com.nlsound.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.ParamUnit
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.core.model.RegulatorBand
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.infographics.CurvePoint
import com.nlsound.app.ui.infographics.DspCurveCanvas
import com.nlsound.app.ui.infographics.EqualizerCardHeader
import com.nlsound.app.ui.infographics.RegulatorStressCanvas
import com.nlsound.app.ui.components.BoolParamRow
import com.nlsound.app.ui.components.DaxCollapsibleSectionCard
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveTunerCard
import com.nlsound.app.ui.components.TunerSliderParamRow

private const val REGULATOR_HIGH_MIN_RAW = -640
private const val REGULATOR_LOW_MIN_RAW = -960

/** Keep an independently tuned Low until High actually crosses it. */
internal fun RegulatorBand.withEditedThreshold(editHigh: Boolean, raw: Int): RegulatorBand {
    val maxRaw = ParameterRegistry.maxFor("regulator-tuning", fallback = 0)
    if (editHigh) {
        val high = raw.coerceIn(REGULATOR_HIGH_MIN_RAW, maxRaw)
        return copy(thresholdHighRaw = high, thresholdLowRaw = thresholdLowRaw.coerceAtMost(high))
    }
    // An imported High below the editable scale leaves no legal Low until High is raised.
    if (thresholdHighRaw < REGULATOR_LOW_MIN_RAW) return this
    return copy(thresholdLowRaw = raw.coerceIn(REGULATOR_LOW_MIN_RAW, thresholdHighRaw))
}

@Composable
internal fun RegulatorSection(controller: DaxTuneStateHolder, selectedTuning: DaxTuning, baseTuning: DaxTuning?) {
    var regulatorLocked by rememberSaveable(selectedTuning.name) { mutableStateOf(false) }
    var editHigh by rememberSaveable(selectedTuning.name) { mutableStateOf(true) }
    val bands = selectedTuning.regulatorBands
    var selectedRegBandIdx by remember(bands.size) { mutableIntStateOf(0) }
    val regEnableTag = "regulator-enable"
    val regDistTag = "regulator-speaker-dist-enable"
    val regOverdriveTag = "regulator-overdrive"
    val regSlopeTag = "regulator-distortion-slope"
    val regTimbreTag = "regulator-timbre-preservation"
    val regStressTag = "regulator-stress-amount"
    val regulatorEnabled = selectedTuning.getBool(regEnableTag)
    val highPoints = remember(bands) { bands.map { CurvePoint(it.frequencyHz, it.thresholdHighRaw) } }
    val lowPoints = remember(bands) { bands.map { CurvePoint(it.frequencyHz, it.thresholdLowRaw) } }
    val regBasePoints = remember(baseTuning?.regulatorBands, editHigh) {
        baseTuning?.regulatorBands?.map {
            CurvePoint(it.frequencyHz, if (editHigh) it.thresholdHighRaw else it.thresholdLowRaw)
        }.orEmpty()
    }
    val stress = remember(selectedTuning.params) { selectedTuning.getIntList(regStressTag) }
    val diff = DaxBaseDiff(controller, selectedTuning, baseTuning)
    val regulatorReset = DaxBaseReset(
        diff.tuningParam(regDistTag, "false"),
        diff.tuningParam(regOverdriveTag, "0"),
        diff.tuningParam(regSlopeTag, "16"),
        diff.tuningParam(regTimbreTag, "12"),
        BaseParam(baseTuning != null && bands != baseTuning.regulatorBands) {
            controller.resetRegulatorBands(selectedTuning.name)
        },
        enable = diff.tuningParam(regEnableTag, "false")
    )

    fun currentTuning() = controller.workingDocument?.tunings?.firstOrNull { it.name == selectedTuning.name }

    ExpressiveTunerCard {
        EqualizerCardHeader(
            title = stringResource(R.string.dsp_tuner_audio_regulator),
            checked = regulatorEnabled,
            onCheckedChange = { controller.updateTuningParam(selectedTuning.name, regEnableTag, it.toString()) },
            canReset = regulatorReset.changed && !regulatorLocked,
            onReset = regulatorReset::restore,
            isLocked = regulatorLocked,
            onLockToggle = { regulatorLocked = it }
        )
        BoolParamRow(
            label = stringResource(R.string.dsp_tuner_speaker_distortion_protection),
            checked = selectedTuning.getBool(regDistTag),
            onChecked = { controller.updateTuningParam(selectedTuning.name, regDistTag, it.toString()) },
            enabled = !regulatorLocked
        )
        TunerSliderParamRow(
            label = stringResource(R.string.dsp_tuner_overdrive),
            rawValue = selectedTuning.getInt(regOverdriveTag),
            minRaw = ParameterRegistry.minFor(regOverdriveTag, fallback = 0),
            maxRaw = ParameterRegistry.maxFor(regOverdriveTag, fallback = 192),
            unit = ParamUnit.SIXTEENTH_DB,
            onChanged = { controller.updateTuningParam(selectedTuning.name, regOverdriveTag, it.toString()) },
            enabled = !regulatorLocked
        )
        TunerSliderParamRow(
            label = stringResource(R.string.dsp_tuner_distortion_slope),
            rawValue = selectedTuning.getInt(regSlopeTag, 16),
            minRaw = ParameterRegistry.minFor(regSlopeTag, fallback = 0),
            maxRaw = ParameterRegistry.maxFor(regSlopeTag, fallback = 16),
            unit = ParamUnit.INTEGER,
            onChanged = { controller.updateTuningParam(selectedTuning.name, regSlopeTag, it.toString()) },
            enabled = !regulatorLocked
        )
        TunerSliderParamRow(
            label = stringResource(R.string.dsp_tuner_timbre_preservation),
            rawValue = selectedTuning.getInt(regTimbreTag, 12),
            minRaw = ParameterRegistry.minFor(regTimbreTag, fallback = 0),
            maxRaw = ParameterRegistry.maxFor(regTimbreTag, fallback = 16),
            unit = ParamUnit.INTEGER,
            onChanged = { controller.updateTuningParam(selectedTuning.name, regTimbreTag, it.toString()) },
            enabled = !regulatorLocked
        )
        if (bands.isNotEmpty()) {
            Text(stringResource(R.string.dsp_regulator_thresholds), style = MaterialTheme.typography.titleSmall)
            ExpressiveConnectedToggleGroup(
                options = listOf(stringResource(R.string.dsp_regulator_threshold_high), stringResource(R.string.dsp_regulator_threshold_low)),
                selectedIndex = if (editHigh) 0 else 1,
                onSelected = { editHigh = it == 0 },
                height = 38.dp
            )
            DspCurveCanvas(
                workingPoints = if (editHigh) highPoints else lowPoints,
                companionPoints = if (editHigh) lowPoints else highPoints,
                fillCorridorToCompanion = true,
                basePoints = regBasePoints,
                showBaseCurve = controller.showStockCurve,
                minRaw = -960,
                maxRaw = 0,
                dbFs = true,
                accentColor = MaterialTheme.colorScheme.error,
                enabled = regulatorEnabled,
                showHeader = false,
                externalLocked = regulatorLocked,
                onSelectedBandChanged = { selectedRegBandIdx = it },
                onPointChanged = { idx, newRaw ->
                    if (regulatorLocked) return@DspCurveCanvas
                    val cur = currentTuning()?.regulatorBands?.getOrNull(idx) ?: return@DspCurveCanvas
                    val updated = cur.withEditedThreshold(editHigh, newRaw)
                    if (updated != cur) {
                        controller.updateRegulatorBand(
                            selectedTuning.name, idx, updated.thresholdLowRaw, updated.thresholdHighRaw, updated.isolatedBand
                        )
                    }
                }
            )
            bands.getOrNull(selectedRegBandIdx)?.let { band ->
                BoolParamRow(
                    label = stringResource(R.string.dsp_regulator_isolated),
                    checked = band.isolatedBand,
                    enabled = !regulatorLocked,
                    onChecked = { isolated ->
                        val idx = selectedRegBandIdx
                        val cur = currentTuning()?.regulatorBands?.getOrNull(idx) ?: return@BoolParamRow
                        controller.updateRegulatorBand(selectedTuning.name, idx, cur.thresholdLowRaw, cur.thresholdHighRaw, isolated)
                    }
                )
            }
        }
    }

    if (stress.size == 4) {
        var stressLocked by rememberSaveable(selectedTuning.name) { mutableStateOf(false) }
        val stressReset = DaxBaseReset(diff.tuningArray(regStressTag, 4))
        DaxCollapsibleSectionCard(
            title = stringResource(R.string.dsp_tuner_section_stress_only),
            canReset = stressReset.changed && !stressLocked,
            onReset = stressReset::restore,
            isLocked = stressLocked,
            onLockToggle = { stressLocked = it }
        ) {
            RegulatorStressCanvas(
                amountsRaw = stress,
                enabled = regulatorEnabled,
                isLocked = stressLocked,
                onAmountChanged = { idx, raw ->
                    if (stressLocked) return@RegulatorStressCanvas
                    val current = currentTuning()?.getIntList(regStressTag) ?: return@RegulatorStressCanvas
                    if (current.size == 4 && idx in current.indices && current[idx] != raw) {
                        val next = current.toMutableList().apply { this[idx] = raw }
                        controller.updateTuningIntArrayParam(selectedTuning.name, regStressTag, next)
                    }
                }
            )
        }
    }
}
