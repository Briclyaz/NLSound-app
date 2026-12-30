package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.nlsound.app.ui.components.DaxPredictiveModalSheet
import com.nlsound.app.ui.components.DaxSliderScaffold
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberDaxModalSheetState
import com.nlsound.app.ui.infographics.formatFixedDbValue
import com.nlsound.app.ui.infographics.formatFrequencyValue
import com.nlsound.app.ui.infographics.formatSignedDbValue
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BoolParamRow
import com.nlsound.app.ui.components.DaxSectionCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberTapScaleState
import com.nlsound.app.ui.infographics.ComplexEqEditorCanvas
import com.nlsound.app.ui.infographics.EqualizerCardHeader
import com.nlsound.app.ui.infographics.rememberComplexEqRightColor
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.tabularMono
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Parametric and freehand editing for the selected tuning's 77-band complex EQ. */
@Composable
fun DolbyComplexEqSection(
    dax: DaxTuneStateHolder,
    selectedTuning: DaxTuning,
    baseTuning: DaxTuning?,
) {
    val haptics = rememberAppHaptics()
    val tuningName = selectedTuning.name

    val storedState = dax.getComplexEqState(tuningName)
    var state by remember(tuningName) { mutableStateOf(storedState) }
    var lastLiveIpcMs by remember(tuningName) { mutableLongStateOf(0L) }
    LaunchedEffect(storedState) { state = storedState }

    val ceqEnabled = selectedTuning.getBool("complex-equalizer-enable")
    val oemLeftRaw = remember(baseTuning) { baseTuning?.getIntList("complex-equalizer-tuning-left").orEmpty() }
    val oemRightRaw = remember(baseTuning) { baseTuning?.getIntList("complex-equalizer-tuning-right").orEmpty() }
    val hasOemCurve = remember(oemLeftRaw, oemRightRaw) { ComplexEqEngine.hasNonFlatOemCurve(oemLeftRaw, oemRightRaw) }
    val oemLeftDb = remember(oemLeftRaw) { ComplexEqEngine.decodeChannel(oemLeftRaw).magnitudesDb }
    val oemRightDb = remember(oemRightRaw) { ComplexEqEngine.decodeChannel(oemRightRaw).magnitudesDb }
    val overlayOem = state.baseMode == ComplexEqBaseMode.OVERLAY_OEM
    val rightChannelColor = rememberComplexEqRightColor()
    val compiled = remember(state, oemLeftRaw, oemRightRaw) { ComplexEqEngine.compile(state, oemLeftRaw, oemRightRaw) }
    val minDb = remember(compiled) { minOf(compiled.leftDb.minOrNull() ?: 0f, compiled.rightDb.minOrNull() ?: 0f) }
    val maxDb = remember(compiled) { maxOf(compiled.leftDb.maxOrNull() ?: 0f, compiled.rightDb.maxOrNull() ?: 0f) }
    val showClippingWarning = maxDb >= ComplexEqEngine.MAX_GAIN_DB - 0.5f

    // Only UI choices belong in saved instance state. The PEQ store owns the tuning.
    var selectedFilterId by rememberSaveable(tuningName) { mutableStateOf(state.filters.firstOrNull()?.id) }
    val active = state.filters.firstOrNull { it.id == selectedFilterId } ?: state.filters.firstOrNull()
    var isLocked by rememberSaveable { mutableStateOf(false) }
    var showPhaseCurve by rememberSaveable { mutableStateOf(false) }
    var drawRight by rememberSaveable(tuningName) { mutableStateOf(false) }
    val drawChannelMode = when {
        state.drawLinked -> PeqChannel.BOTH
        drawRight -> PeqChannel.RIGHT
        else -> PeqChannel.LEFT
    }
    var showAutoEqSheet by rememberSaveable(tuningName) { mutableStateOf(false) }
    var showDspSettingsSheet by rememberSaveable(tuningName) { mutableStateOf(false) }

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

    // Drag locally at pointer speed, throttle the preview, then commit the exact final value.
    fun pushState(next: ComplexEqTuningState, persist: Boolean = true, autoEnable: Boolean = false) {
        if (isLocked) return
        state = next
        if (persist) {
            dax.updateComplexEqState(tuningName, next, persistStore = true, sendLiveNow = true, autoEnable = autoEnable)
        } else if (dax.livePreviewEnabled) {
            val now = System.currentTimeMillis()
            if (now - lastLiveIpcMs >= 33L) {
                lastLiveIpcMs = now
                val fast = ComplexEqEngine.compile(next, oemLeftRaw, oemRightRaw)
                dax.sendComplexEqLiveFast(tuningName, fast.leftRaw, fast.rightRaw, forceEnable = autoEnable)
            }
        }
    }

    fun applyAutoPreamp() {
        if (isLocked) return
        haptics.click()
        val suggested = ComplexEqEngine.suggestAutoPreampDb(state, oemLeftRaw, oemRightRaw)
        pushState(state.copy(preampDb = suggested))
    }

    fun updateFilter(filter: PeqFilter, persist: Boolean) {
        val filters = state.filters.map { if (it.id == filter.id) filter else it }
        pushState(state.copy(filters = filters), persist = persist, autoEnable = !persist && !ceqEnabled)
    }

    DaxSectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EqualizerCardHeader(
                title = stringResource(R.string.dsp_cat_peq),
                checked = ceqEnabled,
                onCheckedChange = { checked ->
                    dax.updateTuningParam(tuningName, "complex-equalizer-enable", checked.toString())
                },
                canReset = hasAnyChanges && !isLocked,
                onReset = {
                    if (!isLocked) {
                        if (hasOemCurve) dax.resetComplexEqToOem(tuningName)
                        else dax.resetComplexEqToFlat(tuningName)
                    }
                },
                isLocked = isLocked,
                onLockToggle = { isLocked = it },
            )

            ExpressiveConnectedToggleGroup(
                options = listOf(
                    stringResource(R.string.dolby_peq_mode_parametric),
                    stringResource(R.string.dolby_peq_mode_draw),
                ),
                selectedIndex = if (state.mode == ComplexEqEditMode.PARAMETRIC) 0 else 1,
                onSelected = { idx ->
                    if (isLocked) return@ExpressiveConnectedToggleGroup
                    val newMode = if (idx == 0) ComplexEqEditMode.PARAMETRIC else ComplexEqEditMode.DRAW
                    if (newMode != state.mode) pushState(state.copy(mode = newMode))
                },
                height = 40.dp,
                enabled = !isLocked,
            )

            ComplexEqEditorCanvas(
                leftDb = compiled.leftDb,
                rightDb = compiled.rightDb,
                leftPhaseDeg = compiled.leftPhaseDeg,
                rightPhaseDeg = compiled.rightPhaseDeg,
                oemLeftDb = if (overlayOem) oemLeftDb else emptyList(),
                oemRightDb = if (overlayOem) oemRightDb else emptyList(),
                showOemCurve = dax.showStockCurve,
                mode = state.mode,
                filters = state.filters,
                selectedFilterId = active?.id,
                enabled = ceqEnabled,
                isLocked = isLocked,
                rightChannelColor = rightChannelColor,
                legendRangeText = "${formatFixedDbValue(minDb)}..${signedDb(maxDb)}",
                isClipping = showClippingWarning,
                showPhase = showPhaseCurve,
                onSelectFilter = { selectedFilterId = it },
                onDragFilter = { id, newFreq, newGain, isFinal ->
                    if (isLocked) return@ComplexEqEditorCanvas
                    val updated = state.filters.map { filter ->
                        if (filter.id != id) filter else filter.copy(
                            freqHz = newFreq,
                            gainDb = if (filter.type.hasGain) newGain else filter.gainDb,
                        )
                    }
                    pushState(state.copy(filters = updated), persist = isFinal, autoEnable = !ceqEnabled)
                },
                onDrawStroke = { indices, dbs, isFinal ->
                    if (isLocked) return@ComplexEqEditorCanvas
                    val linked = drawChannelMode == PeqChannel.BOTH
                    val left = state.drawLeftDb.toMutableList()
                    val right = if (linked) left else state.drawRightDb.toMutableList()
                    val target = if (drawChannelMode == PeqChannel.RIGHT) right else left
                    for (i in indices.indices) {
                        val bin = indices[i]
                        if (bin in target.indices) target[bin] = dbs[i]
                    }
                    pushState(
                        next = state.copy(drawLeftDb = left, drawRightDb = right, drawLinked = linked),
                        persist = isFinal,
                        autoEnable = !ceqEnabled,
                    )
                },
            )
            PeqClippingBanner(visible = showClippingWarning, enabled = !isLocked, onAuto = ::applyAutoPreamp)
            PeqDivider()

            if (state.mode == ComplexEqEditMode.PARAMETRIC) {
                PeqFilterStrip(
                    filters = state.filters,
                    selectedFilterId = active?.id,
                    rightChannelColor = rightChannelColor,
                    enabled = !isLocked,
                    onSelect = { selectedFilterId = it },
                    onAdd = {
                        val id = (state.filters.maxOfOrNull { it.id } ?: 0L) + 1L
                        val added = PeqFilter(id = id, freqHz = pickNextFilterFreqHz(state.filters))
                        selectedFilterId = id
                        pushState(state.copy(filters = state.filters + added))
                    },
                )
                if (active != null) {
                    PeqFilterControls(
                        filter = active,
                        rightChannelColor = rightChannelColor,
                        enabled = !isLocked,
                        canDelete = state.filters.size > 1,
                        onChange = { updateFilter(it, persist = true) },
                        onDelete = {
                            val remaining = state.filters.filterNot { it.id == active.id }
                            selectedFilterId = remaining.firstOrNull()?.id
                            pushState(state.copy(filters = remaining))
                        },
                    )
                    PeqDivider()
                    PeqFilterSliders(
                        filter = active,
                        enabled = !isLocked,
                        onChange = { updateFilter(it, persist = false) },
                        onFinished = { pushState(state, autoEnable = !ceqEnabled) },
                    )
                }
            } else {
                PeqDrawControls(
                    channel = drawChannelMode,
                    enabled = !isLocked,
                    onSelect = { channel ->
                        drawRight = channel == PeqChannel.RIGHT
                        val linked = channel == PeqChannel.BOTH
                        if (linked != state.drawLinked) pushState(state.copy(drawLinked = linked, drawRightDb = state.drawLeftDb))
                    },
                    onSmooth = {
                        val left = ComplexEqEngine.smoothDrawCurve(state.drawLeftDb)
                        val right = if (state.drawLinked) left else ComplexEqEngine.smoothDrawCurve(state.drawRightDb)
                        pushState(state.copy(drawLeftDb = left, drawRightDb = right))
                    },
                    onClear = {
                        val zero = List(ComplexEqEngine.BIN_COUNT) { 0f }
                        val left = if (drawChannelMode == PeqChannel.RIGHT) state.drawLeftDb else zero
                        val right = if (drawChannelMode == PeqChannel.LEFT) state.drawRightDb else zero
                        pushState(state.copy(drawLeftDb = left, drawRightDb = right))
                    },
                )
            }
        }
    }

    PeqActions(
        state = state,
        isLocked = isLocked,
        isClipping = showClippingWarning,
        settingsExpanded = showDspSettingsSheet,
        onSettings = { showDspSettingsSheet = true },
        onAutoEq = { showAutoEqSheet = true },
    )
    if (showDspSettingsSheet) {
        DspSettingsSheet(
            state = state,
            hasOemCurve = hasOemCurve,
            isLocked = isLocked,
            showPhaseCurve = showPhaseCurve,
            onPhaseCurveChange = { showPhaseCurve = it },
            showClippingWarning = showClippingWarning,
            onAuto = ::applyAutoPreamp,
            onDismiss = { showDspSettingsSheet = false },
            onUpdate = { next, persist -> pushState(next, persist = persist) },
            onFinished = { pushState(state) },
        )
    }
    if (showAutoEqSheet && !isLocked) {
        AutoEqImportExportSheet(
            currentState = state,
            onDismiss = { showAutoEqSheet = false },
            onApply = { preamp, filters ->
                val next = state.copy(
                    mode = ComplexEqEditMode.PARAMETRIC,
                    preampDb = preamp ?: state.preampDb,
                    filters = filters,
                )
                selectedFilterId = filters.firstOrNull()?.id
                pushState(next, autoEnable = true)
                showAutoEqSheet = false
            },
        )
    }
}

@Composable
private fun PeqFilterStrip(
    filters: List<PeqFilter>,
    selectedFilterId: Long?,
    rightChannelColor: Color,
    enabled: Boolean,
    onSelect: (Long) -> Unit,
    onAdd: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            filters.forEachIndexed { idx, filter ->
                val freq = formatFrequencyValue(filter.freqHz, decimals = 1)
                val textColor = if (filter.enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                FilterChip(
                    selected = filter.id == selectedFilterId,
                    onClick = {
                        haptics.click()
                        onSelect(filter.id)
                    },
                    shape = CircleShape,
                    label = {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (filter.channel != PeqChannel.BOTH) {
                                PeqChannelLabel(filter.channel, rightChannelColor, textColor)
                            }
                            Text("#${idx + 1} $freq", style = MaterialTheme.typography.labelSmall.tabularMono(), color = textColor)
                        }
                    },
                )
            }
        }
        if (filters.size < ComplexEqEngine.MAX_FILTERS) {
            PeqActionSurface(
                modifier = Modifier.size(36.dp),
                enabled = enabled,
                onClick = onAdd,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.primary,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Icon(AppIcons.Add, contentDescription = stringResource(R.string.dolby_peq_add_filter), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun PeqActionSurface(
    modifier: Modifier,
    enabled: Boolean,
    onClick: () -> Unit,
    color: Color,
    contentColor: Color,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val scale = rememberTapScaleState(interactionSource, pressedScale = 0.90f)
    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, interactionSource = interactionSource) {
                haptics.click()
                onClick()
            },
        shape = CircleShape,
        color = color,
        contentColor = contentColor,
        border = border,
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun PeqChannelLabel(channel: PeqChannel, rightChannelColor: Color, textColor: Color = Color.Unspecified) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (channel != PeqChannel.BOTH) {
            Surface(
                shape = CircleShape,
                color = if (channel == PeqChannel.LEFT) MaterialTheme.colorScheme.primary else rightChannelColor,
                modifier = Modifier.size(7.dp),
            ) {}
        }
        Text(channel.code, style = MaterialTheme.typography.labelSmall.tabularMono(), color = textColor)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeqFilterControls(
    filter: PeqFilter,
    rightChannelColor: Color,
    enabled: Boolean,
    canDelete: Boolean,
    onChange: (PeqFilter) -> Unit,
    onDelete: () -> Unit,
) {
    val types = PeqFilterType.entries
    ExpressiveConnectedToggleGroup(
        options = types.map { it.shortCode },
        selectedIndex = types.indexOf(filter.type),
        onSelected = { onChange(filter.copy(type = types[it])) },
        height = 34.dp,
        contentPadding = PaddingValues(4.dp),
        enabled = enabled,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val channelColor = when (filter.channel) {
            PeqChannel.BOTH -> null
            PeqChannel.LEFT -> MaterialTheme.colorScheme.primary
            PeqChannel.RIGHT -> rightChannelColor
        }
        val motion = MaterialTheme.motionScheme
        val border by animateColorAsState(
            targetValue = channelColor ?: MaterialTheme.colorScheme.outlineVariant,
            animationSpec = motion.fastEffectsSpec(),
            label = "channelBorderColor",
        )
        val background by animateColorAsState(
            targetValue = channelColor?.copy(alpha = 0.12f) ?: MaterialTheme.colorScheme.surfaceContainerLowest,
            animationSpec = motion.fastEffectsSpec(),
            label = "channelBackgroundColor",
        )
        PeqActionSurface(
            modifier = Modifier.height(34.dp),
            enabled = enabled,
            onClick = {
                val next = when (filter.channel) {
                    PeqChannel.BOTH -> PeqChannel.LEFT
                    PeqChannel.LEFT -> PeqChannel.RIGHT
                    PeqChannel.RIGHT -> PeqChannel.BOTH
                }
                onChange(filter.copy(channel = next))
            },
            color = background,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, border),
        ) {
            val peqAnimationsEnabled = com.nlsound.app.ui.components.rememberSystemAnimationsEnabled()
        AnimatedContent(
                targetState = filter.channel,
                transitionSpec = {
                    (fadeIn(motion.fastEffectsSpec()) + scaleIn(initialScale = 0.82f, animationSpec = motion.fastSpatialSpec()))
                        .togetherWith(fadeOut(motion.fastEffectsSpec()) + scaleOut(targetScale = 0.82f, animationSpec = motion.fastSpatialSpec()))
                },
                modifier = Modifier.padding(horizontal = 12.dp).animateContentSize(
                    animationSpec = if (peqAnimationsEnabled) motion.fastSpatialSpec() else androidx.compose.animation.core.snap(),
                ),
                label = "channelLabelTransition",
            ) { channel ->
                PeqChannelLabel(channel, rightChannelColor)
            }
        }
        Spacer(Modifier.weight(1f))
        val enableFilter = stringResource(R.string.dolby_peq_enable_filter)
        ExpressiveSwitch(
            checked = filter.enabled,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = enableFilter },
            onCheckedChange = { onChange(filter.copy(enabled = it)) },
        )
        if (canDelete) {
            PeqActionSurface(
                modifier = Modifier.size(36.dp),
                enabled = enabled,
                onClick = onDelete,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Icon(AppIcons.Delete, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp))
            }
        }
    }
}

private val PeqFilterType.hasGain: Boolean
    get() = this != PeqFilterType.HIGH_PASS && this != PeqFilterType.LOW_PASS

@Composable
private fun PeqFilterSliders(
    filter: PeqFilter,
    enabled: Boolean,
    onChange: (PeqFilter) -> Unit,
    onFinished: () -> Unit,
) {
    val frequencyRange = ComplexEqEngine.MIN_FREQ_HZ..ComplexEqEngine.MAX_FREQ_HZ
    PeqSliderRow(
        label = stringResource(R.string.dsp_bass_enhancer_frequency),
        valueText = formatFrequencyValue(filter.freqHz, decimals = 2),
        value = ln(filter.freqHz.coerceIn(frequencyRange)),
        valueRange = ln(frequencyRange.start)..ln(frequencyRange.endInclusive),
        bipolar = false,
        enabled = enabled,
        onValueChange = { onChange(filter.copy(freqHz = snapFrequency(exp(it)))) },
        onValueChangeFinished = onFinished,
    )
    if (filter.type.hasGain) {
        PeqSliderRow(
            label = stringResource(R.string.dax_ceq_gain),
            valueText = signedDb(filter.gainDb),
            value = filter.gainDb,
            valueRange = ComplexEqEngine.MIN_GAIN_DB..ComplexEqEngine.MAX_GAIN_DB,
            enabled = enabled,
            onValueChange = { db -> onChange(filter.copy(gainDb = (db * 10f).roundToInt() / 10f)) },
            onValueChangeFinished = onFinished,
        )
    }
    val qRange = ComplexEqEngine.MIN_Q..ComplexEqEngine.MAX_Q
    PeqSliderRow(
        label = stringResource(R.string.dax_ceq_q_factor),
        valueText = "%.2f".format(Locale.US, filter.q),
        value = ln(filter.q.coerceIn(qRange)),
        valueRange = ln(qRange.start)..ln(qRange.endInclusive),
        bipolar = false,
        enabled = enabled,
        onValueChange = { logQ ->
            val q = (exp(logQ) * 100f).roundToInt() / 100f
            onChange(filter.copy(q = q.coerceIn(qRange)))
        },
        onValueChangeFinished = onFinished,
    )
}

@Composable
private fun PeqDrawControls(
    channel: PeqChannel,
    enabled: Boolean,
    onSelect: (PeqChannel) -> Unit,
    onSmooth: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val channels = PeqChannel.entries
        ExpressiveConnectedToggleGroup(
            options = channels.map { it.code },
            selectedIndex = channels.indexOf(channel),
            onSelected = { onSelect(channels[it]) },
            modifier = Modifier.weight(0.44f),
            height = 34.dp,
            contentPadding = PaddingValues(4.dp),
            enabled = enabled,
        )
        ExpressiveActionButtonGroup(
            items = listOf(
                ExpressiveActionItem(
                    label = stringResource(R.string.dax_ceq_draw_smooth),
                    style = ExpressiveButtonStyle.TONAL,
                    enabled = enabled,
                    onClick = onSmooth,
                ),
                ExpressiveActionItem(
                    label = stringResource(R.string.dolby_peq_draw_clear),
                    style = ExpressiveButtonStyle.OUTLINED,
                    enabled = enabled,
                    onClick = onClear,
                ),
            ),
            modifier = Modifier.weight(0.56f),
            height = 36.dp,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        )
    }
}

@Composable
private fun PeqActions(
    state: ComplexEqTuningState,
    isLocked: Boolean,
    isClipping: Boolean,
    settingsExpanded: Boolean,
    onSettings: () -> Unit,
    onAutoEq: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val phaseLabel = stringResource(
            if (state.phaseMode == ComplexEqPhaseMode.LINEAR) R.string.dolby_peq_phase_linear else R.string.dolby_peq_phase_minimum,
        )
        val baseLabel = if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
            stringResource(R.string.dolby_peq_summary_oem)
        } else {
            stringResource(R.string.dolby_peq_summary_flat)
        }
        val delaySuffix = if (abs(state.delayRightMs) > 0.01f) {
            " · ${stringResource(R.string.dolby_peq_summary_delay_lr)}"
        } else {
            ""
        }
        val summary = "$phaseLabel · $baseLabel · ${signedDb(state.preampDb)}$delaySuffix"
        val summaryColor = if (isClipping) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        val settingsInteraction = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .weight(1f)
                .expressivePressScale(settingsInteraction, pressedScale = ExpressivePressScale.COMPACT)
                .clip(CircleShape)
                .clickable(
                    interactionSource = settingsInteraction,
                    indication = null,
                    role = Role.Button,
                ) {
                    haptics.click()
                    onSettings()
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = summaryColor,
            border = BorderStroke(
                1.dp,
                if (isClipping) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.outlineVariant,
            ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = summary,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = summaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ExpressiveExpandChevron(expanded = settingsExpanded, tint = summaryColor, size = 18.dp)
            }
        }
        val autoEqInteraction = remember { MutableInteractionSource() }
        OutlinedButton(
            onClick = {
                haptics.click()
                onAutoEq()
            },
            enabled = !isLocked,
            interactionSource = autoEqInteraction,
            shapes = ButtonDefaults.shapes(),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.expressivePressScale(
                autoEqInteraction,
                enabled = !isLocked,
                pressedScale = ExpressivePressScale.COMPACT,
            ),
        ) {
            Text(stringResource(R.string.dolby_peq_autoeq_short))
        }
    }
}

@Composable
private fun PeqSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onAuto: (() -> Unit)? = null,
    bipolar: Boolean? = null,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val trailingAction: (@Composable () -> Unit)? = if (onAuto != null) {
        {
            val autoInteraction = remember { MutableInteractionSource() }
            TextButton(
                enabled = enabled,
                onClick = onAuto,
                interactionSource = autoInteraction,
                modifier = Modifier.expressivePressScale(
                    autoInteraction,
                    enabled = enabled,
                    pressedScale = ExpressivePressScale.COMPACT,
                ),
            ) {
                Text(stringResource(R.string.dax_ceq_auto))
            }
        }
    } else {
        null
    }
    DaxSliderScaffold(
        label = label,
        valueText = valueText,
        trailing = trailingAction,
    ) {
        ExpressiveSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            enabled = enabled,
            onValueChange = onValueChange,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished,
            bipolar = bipolar,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeqClippingBanner(
    visible: Boolean,
    enabled: Boolean,
    onAuto: () -> Unit,
) {
    ExpressiveExpandable(visible = visible) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dolby_peq_clipping_warning),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                )
                val autoPreampInteraction = remember { MutableInteractionSource() }
                FilledTonalButton(
                    onClick = onAuto,
                    enabled = enabled,
                    interactionSource = autoPreampInteraction,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .expressivePressScale(
                            autoPreampInteraction,
                            enabled = enabled,
                            pressedScale = ExpressivePressScale.COMPACT,
                        ),
                ) {
                    Text(stringResource(R.string.dax_ceq_auto), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeqSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable (SheetState) -> Unit,
) {
    val sheetState = rememberDaxModalSheetState()
    DaxPredictiveModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            content(sheetState)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DspSettingsSheet(
    state: ComplexEqTuningState,
    hasOemCurve: Boolean,
    isLocked: Boolean,
    showPhaseCurve: Boolean,
    onPhaseCurveChange: (Boolean) -> Unit,
    showClippingWarning: Boolean,
    onAuto: () -> Unit,
    onDismiss: () -> Unit,
    onUpdate: (ComplexEqTuningState, persist: Boolean) -> Unit,
    onFinished: () -> Unit,
) {
    PeqSheet(title = stringResource(R.string.dolby_peq_dsp_title), onDismiss = onDismiss) {
        ExpressiveConnectedToggleGroup(
            options = listOf(stringResource(R.string.dolby_peq_phase_linear), stringResource(R.string.dolby_peq_phase_minimum)),
            selectedIndex = if (state.phaseMode == ComplexEqPhaseMode.LINEAR) 0 else 1,
            onSelected = { index ->
                val mode = if (index == 0) ComplexEqPhaseMode.LINEAR else ComplexEqPhaseMode.MINIMUM
                onUpdate(state.copy(phaseMode = mode), true)
            },
            height = 40.dp,
            enabled = !isLocked,
        )
        if (hasOemCurve || state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
            BoolParamRow(
                label = stringResource(R.string.dolby_peq_base_oem),
                checked = state.baseMode == ComplexEqBaseMode.OVERLAY_OEM,
                enabled = !isLocked,
                onChecked = { checked ->
                    val mode = if (checked) ComplexEqBaseMode.OVERLAY_OEM else ComplexEqBaseMode.FLAT
                    onUpdate(state.copy(baseMode = mode), true)
                },
            )
            PeqDivider()
        }
        BoolParamRow(
            label = stringResource(R.string.dolby_peq_phase_overlay),
            checked = showPhaseCurve,
            onChecked = onPhaseCurveChange,
        )
        PeqDivider()
        PeqSliderRow(
            label = stringResource(R.string.dax_ceq_preamp),
            valueText = signedDb(state.preampDb),
            value = state.preampDb,
            valueRange = ComplexEqEngine.MIN_PREAMP_DB..ComplexEqEngine.MAX_PREAMP_DB,
            enabled = !isLocked,
            onAuto = onAuto,
            onValueChange = { value -> onUpdate(state.copy(preampDb = (value * 10f).roundToInt() / 10f), false) },
            onValueChangeFinished = onFinished,
        )
        PeqClippingBanner(visible = showClippingWarning, enabled = !isLocked, onAuto = onAuto)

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
            onValueChange = { value -> onUpdate(state.copy(delayRightMs = (value * 20f).roundToInt() / 20f), false) },
            onValueChangeFinished = onFinished,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoEqImportExportSheet(
    currentState: ComplexEqTuningState,
    onDismiss: () -> Unit,
    onApply: (preampDb: Float?, filters: List<PeqFilter>) -> Unit,
) {
    val haptics = rememberAppHaptics()
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val clipboardLabel = stringResource(R.string.dolby_peq_autoeq_short)
    val scope = rememberCoroutineScope()
    var applying by remember { mutableStateOf(false) }
    val initialText = remember { ComplexEqEngine.toAutoEqText(currentState) }
    val textFieldState = rememberTextFieldState(initialText = initialText)
    val currentText = textFieldState.text.toString()
    val parsed = remember(currentText) { ComplexEqEngine.parseAutoEqText(currentText) }

    PeqSheet(title = stringResource(R.string.dolby_peq_autoeq_title), onDismiss = onDismiss) { sheetState ->
        OutlinedTextField(
            state = textFieldState,
            modifier = Modifier.fillMaxWidth().height(210.dp),
            textStyle = MaterialTheme.typography.bodySmall.tabularMono(),
            placeholder = {
                Text(stringResource(R.string.dolby_peq_autoeq_example), style = MaterialTheme.typography.bodySmall.tabularMono())
            },
            shape = RoundedCornerShape(18.dp),
        )
        val detected = stringResource(R.string.dolby_peq_autoeq_found, parsed.filters.size)
        val preamp = parsed.preampDb
        Text(
            text = if (preamp == null) detected else "$detected · ${stringResource(R.string.dax_ceq_preamp)} ${signedDb(preamp)}",
            style = MaterialTheme.typography.labelMedium,
            color = if (parsed.filters.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val pasteInteraction = remember { MutableInteractionSource() }
            OutlinedButton(
                onClick = {
                    haptics.click()
                    scope.launch {
                        val clip = clipboard.getClipEntry()?.readPlainText()
                        if (!clip.isNullOrBlank()) textFieldState.setTextAndPlaceCursorAtEnd(clip)
                    }
                },
                interactionSource = pasteInteraction,
                modifier = Modifier
                    .weight(1f)
                    .expressivePressScale(pasteInteraction, pressedScale = ExpressivePressScale.COMPACT),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.action_paste)) }
            val copyInteraction = remember { MutableInteractionSource() }
            OutlinedButton(
                onClick = {
                    haptics.click()
                    scope.launch {
                        clipboard.setClipEntry(
                            androidx.compose.ui.platform.ClipEntry(ClipData.newPlainText(clipboardLabel, currentText)),
                        )
                    }
                },
                interactionSource = copyInteraction,
                modifier = Modifier
                    .weight(1f)
                    .expressivePressScale(copyInteraction, pressedScale = ExpressivePressScale.COMPACT),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.action_copy)) }
        }
        val applyInteraction = remember { MutableInteractionSource() }
        Button(
            onClick = {
                haptics.click()
                applying = true
                scope.launch {
                    try {
                        sheetState.hide()
                        if (!sheetState.isVisible) onApply(parsed.preampDb, parsed.filters)
                    } finally {
                        applying = false
                    }
                }
            },
            enabled = parsed.filters.isNotEmpty() && !applying,
            interactionSource = applyInteraction,
            modifier = Modifier
                .fillMaxWidth()
                .expressivePressScale(applyInteraction, enabled = parsed.filters.isNotEmpty() && !applying),
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.action_apply)) }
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
    return snapFrequency(exp(bestMid).toFloat())
}

private fun snapFrequency(hz: Float): Float =
    (if (hz < 200f) hz.roundToInt().toFloat() else (hz / 5f).roundToInt() * 5f)
        .coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ)

private fun signedDb(value: Float): String = "${formatSignedDbValue(value)} dB"

@Composable
private fun PeqDivider() {
    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
}
