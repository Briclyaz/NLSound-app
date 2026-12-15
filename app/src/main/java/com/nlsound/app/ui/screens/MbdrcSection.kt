package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.HorizontalDivider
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
import com.daxtune.core.model.BassMbdrcBand
import com.daxtune.core.model.DaxScale
import com.daxtune.core.model.DaxTuning
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.infographics.MBDRC_MAX_GAIN_RAW
import com.nlsound.app.ui.infographics.MBDRC_MAX_THRESHOLD_RAW
import com.nlsound.app.ui.infographics.MBDRC_MIN_GAIN_RAW
import com.nlsound.app.ui.infographics.MBDRC_MIN_THRESHOLD_RAW
import com.nlsound.app.ui.infographics.MBDRC_STEP_RAW
import com.nlsound.app.ui.infographics.MbdrcOverviewCanvas
import com.nlsound.app.ui.infographics.MbdrcTransferCanvas
import com.nlsound.app.ui.infographics.editThreshold
import com.nlsound.app.ui.components.BoolParamRow
import com.nlsound.app.ui.components.DaxCollapsibleSectionCard
import com.nlsound.app.ui.components.DaxFineValuesSection
import com.nlsound.app.ui.components.DaxSliderRow
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle

private val MbdrcBandFrequencies = intArrayOf(47, 141, 234, 328, 469, 656, 844, 1031)

@Composable
internal fun MbdrcSection(controller: DaxTuneStateHolder, selectedTuning: DaxTuning, baseTuning: DaxTuning?) {
    val enableTag = "bass-mbdrc-enable"
    val bands = remember(selectedTuning) { selectedTuning.getBassMbdrcBands() }
    if (enableTag !in selectedTuning.params && bands.isEmpty()) return
    val baseBands = remember(baseTuning) { baseTuning?.getBassMbdrcBands().orEmpty() }
    var selectedBandIndex by rememberSaveable { mutableIntStateOf(0) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var fineExpanded by rememberSaveable { mutableStateOf(false) }
    val enabled = selectedTuning.getBool(enableTag)
    val diff = DaxBaseDiff(controller, selectedTuning, baseTuning)
    val reset = DaxBaseReset(
        BaseParam(baseBands.size == BassMbdrcBand.BAND_COUNT && bands != baseBands) {
            controller.resetBassMbdrcBands(selectedTuning.name)
        },
        enable = diff.tuningParam(enableTag, "false")
    )

    DaxCollapsibleSectionCard(
        title = stringResource(R.string.dsp_tuner_section_mbdrc),
        checked = enabled,
        onCheckedChange = { controller.updateTuningParam(selectedTuning.name, enableTag, it.toString()) },
        canReset = reset.changed && !locked,
        onReset = reset::restore,
        isLocked = locked,
        onLockToggle = { locked = it }
    ) {
        if (bands.isEmpty()) {
            Text(
                text = stringResource(R.string.dsp_mbdrc_no_bands),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            return@DaxCollapsibleSectionCard
        }
        val index = selectedBandIndex.coerceIn(bands.indices)
        val band = bands[index]
        val baseBand = baseBands.getOrNull(index)
        val onSelect: (Int) -> Unit = { selectedBandIndex = it }
        val onEdit: (Int, BassMbdrcBand) -> Unit = { i, updated ->
            controller.updateBassMbdrcBand(selectedTuning.name, i, updated)
        }
        MbdrcOverviewCanvas(bands, index, enabled, locked, onSelect, onEdit)
        MbdrcTransferCanvas(bands, index, enabled, locked, onSelect, onEdit)

        val bandLabel = stringResource(R.string.dsp_mbdrc_band_name, index + 1)
        val activeLabel = stringResource(if (band.enabled) R.string.dsp_mbdrc_active else R.string.dsp_mbdrc_inactive)
        BoolParamRow(
            label = stringResource(R.string.dsp_mbdrc_band_status, bandLabel, MbdrcBandFrequencies[index], activeLabel),
            checked = band.enabled,
            enabled = !locked,
            onChecked = { onEdit(index, band.copy(enabled = it)) }
        )
        ExpressiveActionButtonGroup(
            items = listOf(
                ExpressiveActionItem(
                    label = stringResource(R.string.dsp_mbdrc_copy_all),
                    style = ExpressiveButtonStyle.OUTLINED,
                    enabled = !locked,
                    onClick = { controller.updateAllBassMbdrcBands(selectedTuning.name, List(BassMbdrcBand.BAND_COUNT) { band }) }
                ),
                ExpressiveActionItem(
                    label = stringResource(R.string.dsp_mbdrc_reset_band),
                    style = ExpressiveButtonStyle.OUTLINED,
                    enabled = !locked && baseBand != null && band != baseBand,
                    isDestructive = true,
                    onClick = { if (baseBand != null) onEdit(index, baseBand) }
                )
            ),
            height = 38.dp,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
        )
        DaxSliderRow(
            label = stringResource(R.string.dsp_mbdrc_post_gain),
            valueText = DaxScale.formatDb(band.postGainRaw),
            value = band.postGainRaw,
            minRaw = MBDRC_MIN_GAIN_RAW,
            maxRaw = MBDRC_MAX_GAIN_RAW,
            stepRaw = MBDRC_STEP_RAW,
            enabled = !locked,
            bipolar = true,
            onChanged = { onEdit(index, band.copy(postGainRaw = it)) }
        )
        DaxSliderRow(
            label = stringResource(R.string.dsp_mbdrc_attack),
            valueText = stringResource(R.string.dsp_mbdrc_ms_value, band.attackMs),
            value = band.attackMs,
            minRaw = 1,
            maxRaw = 1000,
            stepRaw = 1,
            enabled = !locked,
            bipolar = false,
            onChanged = { onEdit(index, band.copy(attackMs = it)) }
        )
        DaxSliderRow(
            label = stringResource(R.string.dsp_mbdrc_release),
            valueText = stringResource(R.string.dsp_mbdrc_ms_value, band.releaseMs),
            value = band.releaseMs,
            minRaw = 1,
            maxRaw = 1000,
            stepRaw = 1,
            enabled = !locked,
            bipolar = false,
            onChanged = { onEdit(index, band.copy(releaseMs = it)) }
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        DaxFineValuesSection(
            title = stringResource(R.string.dsp_mbdrc_fine_values),
            showLabel = stringResource(R.string.dsp_mbdrc_show_fine),
            hideLabel = stringResource(R.string.dsp_mbdrc_hide_fine),
            expanded = fineExpanded,
            onToggle = { fineExpanded = !fineExpanded }
        ) {
            listOf(band.thresh1Raw, band.thresh2Raw, band.thresh3Raw, band.thresh4Raw).forEachIndexed { knee, raw ->
                DaxSliderRow(
                    label = stringResource(R.string.dsp_mbdrc_knee, knee + 1),
                    valueText = DaxScale.formatDb(raw).replace(" dB", " dBFS"),
                    value = raw,
                    minRaw = MBDRC_MIN_THRESHOLD_RAW,
                    maxRaw = MBDRC_MAX_THRESHOLD_RAW,
                    stepRaw = 1,
                    enabled = !locked,
                    bipolar = null,
                    onChanged = { onEdit(index, editThreshold(band, knee, it)) }
                )
            }
            DaxSliderRow(
                label = stringResource(R.string.dsp_mbdrc_low_gain),
                valueText = DaxScale.formatDb(band.gainLowRaw),
                value = band.gainLowRaw,
                minRaw = MBDRC_MIN_GAIN_RAW,
                maxRaw = MBDRC_MAX_GAIN_RAW,
                stepRaw = 1,
                enabled = !locked,
                bipolar = null,
                onChanged = { onEdit(index, band.copy(gainLowRaw = it)) }
            )
            DaxSliderRow(
                label = stringResource(R.string.dsp_mbdrc_high_gain),
                valueText = DaxScale.formatDb(band.gainHighRaw),
                value = band.gainHighRaw,
                minRaw = MBDRC_MIN_GAIN_RAW,
                maxRaw = MBDRC_MAX_GAIN_RAW,
                stepRaw = 1,
                enabled = !locked,
                bipolar = null,
                onChanged = { onEdit(index, band.copy(gainHighRaw = it)) }
            )
        }
    }
}
