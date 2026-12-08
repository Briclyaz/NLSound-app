package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.core.model.ComplexEqBaseMode
import com.daxtune.core.model.ComplexEqEditMode
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.ComplexEqPhaseMode
import com.daxtune.core.model.ComplexEqTuningState
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.PeqChannel
import com.daxtune.core.model.PeqFilter
import com.daxtune.core.model.PeqFilterType
import com.nlsound.app.R
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.ComplexEqEditorCanvas
import com.nlsound.app.ui.infographics.EqualizerCardHeader
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.tabularMono
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Full 77-band Hybrid-QMF Parametric (10-band+ PEQ) & Freehand Draw Complex Equalizer section,
 * integrated from DaxTune into NLSound 2.0.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DolbyComplexEqSection(
    dax: DaxTuneStateHolder,
    selectedTuning: DaxTuning,
    baseTuning: DaxTuning?,
) {
    val haptics = rememberAppHaptics()
    val context = LocalContext.current
    val tuningName = selectedTuning.name

    val storedState = dax.getComplexEqState(tuningName)
    var state by remember(tuningName) { mutableStateOf(storedState) }
    var lastLiveIpcMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(storedState) { state = storedState }

    val ceqEnabled = selectedTuning.getBool("complex-equalizer-enable")
    val oemLeftRaw = remember(baseTuning) { baseTuning?.getIntList("complex-equalizer-tuning-left").orEmpty() }
    val oemRightRaw = remember(baseTuning) { baseTuning?.getIntList("complex-equalizer-tuning-right").orEmpty() }
    val hasOemCurve = remember(oemLeftRaw, oemRightRaw) { ComplexEqEngine.hasNonFlatOemCurve(oemLeftRaw, oemRightRaw) }
    val oemLeftDb = remember(oemLeftRaw) { ComplexEqEngine.decodeChannel(oemLeftRaw).magnitudesDb }
    val compiled = remember(state, oemLeftRaw, oemRightRaw) { ComplexEqEngine.compile(state, oemLeftRaw, oemRightRaw) }

    var selectedFilterId by remember(tuningName) { mutableStateOf(state.filters.firstOrNull()?.id) }
    var isLocked by remember { mutableStateOf(false) }
    var showPhaseCurve by remember { mutableStateOf(false) }
    var drawChannelMode by remember { mutableStateOf(PeqChannel.BOTH) }
    var showAutoEqSheet by remember { mutableStateOf(false) }

    val hasAnyChanges = remember(state, selectedTuning, baseTuning, hasOemCurve) {
        val defaultBase = if (hasOemCurve) ComplexEqBaseMode.OVERLAY_OEM else ComplexEqBaseMode.FLAT
        val stateMod = state.baseMode != defaultBase ||
            state.phaseMode != ComplexEqPhaseMode.LINEAR ||
            abs(state.preampDb) > 0.01f ||
            abs(state.delayRightMs) > 0.01f ||
            state.filters != ComplexEqTuningState.defaultFilters() ||
            state.drawLeftDb.any { abs(it) > 0.01f } ||
            state.drawRightDb.any { abs(it) > 0.01f }
        val xmlMod = baseTuning != null && (
            selectedTuning.params["complex-equalizer-tuning-left"]?.value != baseTuning.params["complex-equalizer-tuning-left"]?.value ||
                selectedTuning.params["complex-equalizer-tuning-right"]?.value != baseTuning.params["complex-equalizer-tuning-right"]?.value
            )
        stateMod || xmlMod
    }

    LaunchedEffect(state.filters) {
        if (selectedFilterId == null || state.filters.none { it.id == selectedFilterId }) {
            selectedFilterId = state.filters.firstOrNull()?.id
        }
    }

    fun pushState(next: ComplexEqTuningState, persist: Boolean = true, sendLive: Boolean = true, autoEnable: Boolean = false) {
        state = next
        if (persist) {
            dax.updateComplexEqState(tuningName, next, persistStore = true, sendLiveNow = sendLive, autoEnable = autoEnable)
        } else if (sendLive) {
            val now = System.currentTimeMillis()
            if (now - lastLiveIpcMs >= 33L) {
                lastLiveIpcMs = now
                val fast = ComplexEqEngine.compile(next, oemLeftRaw, oemRightRaw)
                dax.sendComplexEqLiveFast(tuningName, fast.leftRaw, fast.rightRaw, forceEnable = autoEnable)
            }
        }
    }

    val minDb = remember(compiled) { minOf(compiled.leftDb.minOrNull() ?: 0f, compiled.rightDb.minOrNull() ?: 0f) }
    val maxDb = remember(compiled) { maxOf(compiled.leftDb.maxOrNull() ?: 0f, compiled.rightDb.maxOrNull() ?: 0f) }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        EqualizerCardHeader(
            title = "PEQ",
            checked = ceqEnabled,
            onCheckedChange = { dax.updateTuningParam(tuningName, "complex-equalizer-enable", it.toString()) },
            canReset = hasAnyChanges,
            onReset = { if (hasOemCurve) dax.resetComplexEqToOem(tuningName) else dax.resetComplexEqToFlat(tuningName) },
            isLocked = isLocked,
            onLockToggle = { isLocked = it },
        )
        Spacer(Modifier.height(10.dp))
        ExpressiveConnectedToggleGroup(
            options = listOf(stringResource(R.string.dax_ceq_mode_parametric), stringResource(R.string.dax_ceq_mode_draw)),
            selectedIndex = if (state.mode == ComplexEqEditMode.PARAMETRIC) 0 else 1,
            onSelected = { idx ->
                val newMode = if (idx == 0) ComplexEqEditMode.PARAMETRIC else ComplexEqEditMode.DRAW
                if (newMode != state.mode) pushState(state.copy(mode = newMode))
            },
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(8.dp)) {}
                    Text("L", style = MaterialTheme.typography.labelSmall.tabularMono(), fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(8.dp)) {}
                    Text("R", style = MaterialTheme.typography.labelSmall.tabularMono(), fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "${"%.1f".format(Locale.US, minDb)}..${"%+.1f".format(Locale.US, maxDb)} dB",
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilterChip(
                selected = showPhaseCurve,
                onClick = { haptics.click(); showPhaseCurve = !showPhaseCurve },
                shape = RoundedCornerShape(50),
                label = { Text(stringResource(R.string.dax_ceq_phase_chip), style = MaterialTheme.typography.labelSmall) },
            )
        }
        Spacer(Modifier.height(6.dp))
        ComplexEqEditorCanvas(
            leftDb = compiled.leftDb,
            rightDb = compiled.rightDb,
            leftPhaseDeg = compiled.leftPhaseDeg,
            rightPhaseDeg = compiled.rightPhaseDeg,
            oemLeftDb = if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) oemLeftDb else emptyList(),
            mode = state.mode,
            filters = state.filters,
            selectedFilterId = selectedFilterId,
            enabled = ceqEnabled,
            isLocked = isLocked,
            showPhase = showPhaseCurve,
            onSelectFilter = { selectedFilterId = it },
            onDragFilter = { id, newFreq, newGain, isFinal ->
                val updated = state.filters.map { f ->
                    if (f.id != id) f else f.copy(
                        freqHz = newFreq,
                        gainDb = if (f.type == PeqFilterType.HIGH_PASS || f.type == PeqFilterType.LOW_PASS) f.gainDb else newGain,
                    )
                }
                pushState(state.copy(filters = updated), persist = isFinal, sendLive = true, autoEnable = !ceqEnabled)
            },
            onDrawStroke = { indices, dbs, isFinal ->
                val linked = drawChannelMode == PeqChannel.BOTH
                val nextL = state.drawLeftDb.toMutableList()
                val nextR = if (linked) nextL else state.drawRightDb.toMutableList()
                for (i in indices.indices) {
                    val idx = indices[i]
                    if (idx in 0 until ComplexEqEngine.BIN_COUNT) {
                        if (drawChannelMode == PeqChannel.BOTH || drawChannelMode == PeqChannel.LEFT) nextL[idx] = dbs[i]
                        if (drawChannelMode == PeqChannel.RIGHT) nextR[idx] = dbs[i]
                    }
                }
                pushState(
                    next = state.copy(drawLeftDb = nextL.toList(), drawRightDb = if (linked) nextL.toList() else nextR.toList(), drawLinked = linked),
                    persist = isFinal,
                    sendLive = true,
                    autoEnable = !ceqEnabled,
                )
            },
        )
    }

    if (state.mode == ComplexEqEditMode.PARAMETRIC) {
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.filters.forEachIndexed { idx, f ->
                    val freqLbl = if (f.freqHz >= 1000f) "${"%.1f".format(Locale.US, f.freqHz / 1000f)}k" else "${f.freqHz.roundToInt()}"
                    val gainLbl = if (f.type == PeqFilterType.HIGH_PASS || f.type == PeqFilterType.LOW_PASS) f.type.shortCode
                    else "%+.1f".format(Locale.US, f.gainDb)
                    FilterChip(
                        selected = f.id == selectedFilterId,
                        onClick = { haptics.click(); selectedFilterId = f.id },
                        shape = RoundedCornerShape(50),
                        label = { Text("#${idx + 1} $freqLbl $gainLbl", style = MaterialTheme.typography.labelSmall.tabularMono()) },
                    )
                }
                if (state.filters.size < ComplexEqEngine.MAX_FILTERS) {
                    FilledTonalButton(
                        enabled = !isLocked,
                        onClick = {
                            haptics.click()
                            val nextId = (state.filters.maxOfOrNull { it.id } ?: 0L) + 1L
                            val added = PeqFilter(id = nextId, type = PeqFilterType.PEAK, freqHz = pickNextFilterFreqHz(state.filters), gainDb = 0f, q = 1.41f)
                            selectedFilterId = nextId
                            pushState(state.copy(filters = state.filters + added))
                        },
                        shape = RoundedCornerShape(50),
                    ) { Text("+") }
                }
                OutlinedButton(
                    enabled = !isLocked,
                    onClick = { haptics.click(); showAutoEqSheet = true },
                    shape = RoundedCornerShape(50),
                ) { Text("AutoEQ") }
            }

            val active = state.filters.firstOrNull { it.id == selectedFilterId }
            if (active != null) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))

                val types = PeqFilterType.entries
                ExpressiveConnectedToggleGroup(
                    options = types.map { it.shortCode },
                    selectedIndex = types.indexOf(active.type).coerceAtLeast(0),
                    onSelected = { idx ->
                        if (isLocked) return@ExpressiveConnectedToggleGroup
                        val updated = state.filters.map { if (it.id == active.id) it.copy(type = types[idx]) else it }
                        pushState(state.copy(filters = updated))
                    },
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PeqChannel.entries.forEach { ch ->
                            FilterChip(
                                selected = active.channel == ch,
                                enabled = !isLocked,
                                onClick = {
                                    haptics.click()
                                    val updated = state.filters.map { if (it.id == active.id) it.copy(channel = ch) else it }
                                    pushState(state.copy(filters = updated))
                                },
                                shape = RoundedCornerShape(50),
                                label = { Text(ch.code, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = active.enabled,
                        enabled = !isLocked,
                        onCheckedChange = { en ->
                            haptics.toggle(en)
                            pushState(state.copy(filters = state.filters.map { if (it.id == active.id) it.copy(enabled = en) else it }))
                        },
                    )
                    if (state.filters.size > 1) {
                        TextButton(
                            enabled = !isLocked,
                            onClick = {
                                haptics.click()
                                val rem = state.filters.filterNot { it.id == active.id }
                                selectedFilterId = rem.firstOrNull()?.id
                                pushState(state.copy(filters = rem))
                            },
                        ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
                    }
                }

                val minLogF = ln(ComplexEqEngine.MIN_FREQ_HZ.toDouble()).toFloat()
                val maxLogF = ln(ComplexEqEngine.MAX_FREQ_HZ.toDouble()).toFloat()
                val curLogF = ln(active.freqHz.coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ).toDouble()).toFloat()
                PeqSliderRow(
                    label = stringResource(R.string.dax_ceq_frequency),
                    valueText = if (active.freqHz >= 1000f) "${"%.2f".format(Locale.US, active.freqHz / 1000f)} kHz" else "${active.freqHz.roundToInt()} Hz",
                    value = curLogF,
                    valueRange = minLogF..maxLogF,
                    enabled = !isLocked,
                    onValueChange = { logV ->
                        val hz = exp(logV.toDouble()).toFloat()
                            .let { if (it < 200f) it.roundToInt().toFloat() else (it / 5f).roundToInt() * 5f }
                            .coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ)
                        pushState(state.copy(filters = state.filters.map { if (it.id == active.id) it.copy(freqHz = hz) else it }), persist = false, autoEnable = !ceqEnabled)
                    },
                    onValueChangeFinished = { pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled) },
                )

                if (active.type != PeqFilterType.HIGH_PASS && active.type != PeqFilterType.LOW_PASS) {
                    PeqSliderRow(
                        label = stringResource(R.string.dax_ceq_gain),
                        valueText = "${"%+.1f".format(Locale.US, active.gainDb)} dB",
                        value = active.gainDb,
                        valueRange = ComplexEqEngine.MIN_GAIN_DB..ComplexEqEngine.MAX_GAIN_DB,
                        enabled = !isLocked,
                        onValueChange = { db ->
                            val snapped = (db * 10f).roundToInt() / 10f
                            pushState(state.copy(filters = state.filters.map { if (it.id == active.id) it.copy(gainDb = snapped) else it }), persist = false, autoEnable = !ceqEnabled)
                        },
                        onValueChangeFinished = { pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled) },
                    )
                }

                val minLogQ = ln(ComplexEqEngine.MIN_Q.toDouble()).toFloat()
                val maxLogQ = ln(ComplexEqEngine.MAX_Q.toDouble()).toFloat()
                val curLogQ = ln(active.q.coerceIn(ComplexEqEngine.MIN_Q, ComplexEqEngine.MAX_Q).toDouble()).toFloat()
                PeqSliderRow(
                    label = stringResource(R.string.dax_ceq_q_factor),
                    valueText = "%.2f".format(Locale.US, active.q),
                    value = curLogQ,
                    valueRange = minLogQ..maxLogQ,
                    enabled = !isLocked,
                    onValueChange = { logQ ->
                        val q = ((exp(logQ.toDouble()).toFloat() * 100f).roundToInt() / 100f).coerceIn(ComplexEqEngine.MIN_Q, ComplexEqEngine.MAX_Q)
                        pushState(state.copy(filters = state.filters.map { if (it.id == active.id) it.copy(q = q) else it }), persist = false, autoEnable = !ceqEnabled)
                    },
                    onValueChangeFinished = { pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled) },
                )
            }
        }
    } else {
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            val drawChannels = PeqChannel.entries
            ExpressiveConnectedToggleGroup(
                options = drawChannels.map { it.code },
                selectedIndex = drawChannels.indexOf(drawChannelMode).coerceAtLeast(0),
                onSelected = { idx ->
                    drawChannelMode = drawChannels[idx]
                    val linked = drawChannelMode == PeqChannel.BOTH
                    if (linked != state.drawLinked) pushState(state.copy(drawLinked = linked, drawRightDb = state.drawLeftDb))
                },
            )
            Spacer(Modifier.height(10.dp))
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.dax_ceq_draw_smooth),
                        style = ExpressiveButtonStyle.TONAL,
                        enabled = !isLocked,
                        onClick = {
                            val smL = ComplexEqEngine.smoothDrawCurve(state.drawLeftDb)
                            val smR = if (state.drawLinked) smL else ComplexEqEngine.smoothDrawCurve(state.drawRightDb)
                            pushState(state.copy(drawLeftDb = smL, drawRightDb = smR))
                        },
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.dax_ceq_draw_clear),
                        style = ExpressiveButtonStyle.OUTLINED,
                        enabled = !isLocked,
                        onClick = {
                            val zero = List(ComplexEqEngine.BIN_COUNT) { 0f }
                            val nextL = if (drawChannelMode == PeqChannel.RIGHT) state.drawLeftDb else zero
                            val nextR = if (drawChannelMode == PeqChannel.LEFT) state.drawRightDb else zero
                            pushState(state.copy(drawLeftDb = nextL, drawRightDb = nextR))
                        },
                    ),
                ),
                height = 42.dp,
            )
        }
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.dax_ceq_dsp_phase_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        ExpressiveConnectedToggleGroup(
            options = listOf(stringResource(R.string.dax_ceq_phase_linear), stringResource(R.string.dax_ceq_phase_minimum)),
            selectedIndex = if (state.phaseMode == ComplexEqPhaseMode.LINEAR) 0 else 1,
            onSelected = { idx ->
                if (!isLocked) pushState(state.copy(phaseMode = if (idx == 0) ComplexEqPhaseMode.LINEAR else ComplexEqPhaseMode.MINIMUM))
            },
        )
        if (hasOemCurve || state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
            Spacer(Modifier.height(8.dp))
            ExpressiveConnectedToggleGroup(
                options = listOf(stringResource(R.string.dax_ceq_base_flat), stringResource(R.string.dax_ceq_base_oem)),
                selectedIndex = if (state.baseMode == ComplexEqBaseMode.FLAT) 0 else 1,
                onSelected = { idx ->
                    if (!isLocked) pushState(state.copy(baseMode = if (idx == 0) ComplexEqBaseMode.FLAT else ComplexEqBaseMode.OVERLAY_OEM))
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dax_ceq_preamp), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${"%+.1f".format(Locale.US, state.preampDb)} dB", style = MaterialTheme.typography.labelMedium.tabularMono())
                TextButton(
                    enabled = !isLocked,
                    onClick = {
                        haptics.click()
                        pushState(state.copy(preampDb = ComplexEqEngine.suggestAutoPreampDb(state, oemLeftRaw, oemRightRaw)))
                    },
                ) { Text(stringResource(R.string.dax_ceq_auto)) }
            }
        }
        ExpressiveSlider(
            value = state.preampDb,
            enabled = !isLocked,
            onValueChange = { pushState(state.copy(preampDb = (it * 10f).roundToInt() / 10f), persist = false) },
            valueRange = -18f..12f,
            onValueChangeFinished = { pushState(state, persist = true, sendLive = true) },
        )

        val delayLabel = when {
            state.delayRightMs > 0.01f -> "R +${"%.2f".format(Locale.US, state.delayRightMs)} ms"
            state.delayRightMs < -0.01f -> "L +${"%.2f".format(Locale.US, -state.delayRightMs)} ms"
            else -> "0.00 ms"
        }
        PeqSliderRow(
            label = stringResource(R.string.dax_ceq_delay_lr),
            valueText = delayLabel,
            value = state.delayRightMs,
            valueRange = ComplexEqEngine.MIN_DELAY_MS..ComplexEqEngine.MAX_DELAY_MS,
            enabled = !isLocked,
            onValueChange = { pushState(state.copy(delayRightMs = (it * 20f).roundToInt() / 20f), persist = false) },
            onValueChangeFinished = { pushState(state, persist = true, sendLive = true) },
        )
    }

    if (showAutoEqSheet) {
        AutoEqImportExportSheet(
            currentState = state,
            context = context,
            onDismiss = { showAutoEqSheet = false },
            onApply = { preamp, filters ->
                val next = state.copy(mode = ComplexEqEditMode.PARAMETRIC, preampDb = preamp ?: state.preampDb, filters = filters)
                selectedFilterId = filters.firstOrNull()?.id
                pushState(next, persist = true, sendLive = true, autoEnable = true)
                showAutoEqSheet = false
            },
        )
    }
}

private fun pickNextFilterFreqHz(existing: List<PeqFilter>): Float {
    if (existing.isEmpty()) return 1000f
    val minLog = ln(30.0)
    val maxLog = ln(16000.0)
    val sortedLogs = buildList {
        add(minLog)
        existing.map { ln(it.freqHz.coerceIn(30f, 16000f).toDouble()) }.sorted().forEach { add(it) }
        add(maxLog)
    }
    var bestGap = -1.0
    var bestMid = ln(1000.0)
    for (i in 0 until sortedLogs.lastIndex) {
        val gap = sortedLogs[i + 1] - sortedLogs[i]
        if (gap > bestGap) {
            bestGap = gap
            bestMid = (sortedLogs[i] + sortedLogs[i + 1]) * 0.5
        }
    }
    val hz = exp(bestMid).toFloat()
    return (if (hz < 200f) hz.roundToInt().toFloat() else (hz / 5f).roundToInt() * 5f)
        .coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ)
}

@Composable
private fun PeqSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(valueText, style = MaterialTheme.typography.labelMedium.tabularMono())
        }
        ExpressiveSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            enabled = enabled,
            onValueChange = onValueChange,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoEqImportExportSheet(
    currentState: ComplexEqTuningState,
    context: Context,
    onDismiss: () -> Unit,
    onApply: (preampDb: Float?, filters: List<PeqFilter>) -> Unit,
) {
    val haptics = rememberAppHaptics()
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val textFieldState = rememberTextFieldState(initialText = ComplexEqEngine.toAutoEqText(currentState))
    val currentText = textFieldState.text.toString()
    val parsed = remember(currentText) { ComplexEqEngine.parseAutoEqText(currentText) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.dax_ceq_autoeq_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                state = textFieldState,
                modifier = Modifier.fillMaxWidth().height(200.dp),
                textStyle = MaterialTheme.typography.bodySmall.tabularMono(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        haptics.click()
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clip.isNotBlank()) textFieldState.setTextAndPlaceCursorAtEnd(clip)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                ) { Text(stringResource(R.string.action_paste)) }
                OutlinedButton(
                    onClick = {
                        haptics.click()
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("AutoEQ", currentText))
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                ) { Text(stringResource(R.string.action_copy)) }
            }
            Button(
                onClick = {
                    haptics.click()
                    if (parsed.filters.isNotEmpty()) onApply(parsed.preampDb, parsed.filters)
                },
                enabled = parsed.filters.isNotEmpty(),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(stringResource(R.string.dax_ceq_autoeq_apply, parsed.filters.size), fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
