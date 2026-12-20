package com.nlsound.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.daxtune.core.model.DaxScale
import com.daxtune.core.model.ParamUnit
import com.nlsound.app.ui.infographics.DaxLockIconButton
import com.nlsound.app.ui.infographics.DaxResetIconButton
import com.nlsound.app.ui.infographics.formatFrequencyValue
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.tabularMono
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A scroll container can deliver Press and Release in the same frame. Finish the dip on taps only. */
@Composable
internal fun rememberTapScaleState(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f
): State<Float> {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource, pressedScale) {
        var pressJob: Job? = null
        var releaseJob: Job? = null
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    releaseJob?.cancel()
                    pressJob?.cancel()
                    pressJob = launch(start = CoroutineStart.UNDISPATCHED) {
                        scale.animateTo(pressedScale, tween(durationMillis = 55, easing = FastOutSlowInEasing))
                    }
                }
                is PressInteraction.Release -> {
                    releaseJob?.cancel()
                    releaseJob = launch {
                        pressJob?.join()
                        scale.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 900f))
                    }
                }
                is PressInteraction.Cancel -> {
                    pressJob?.cancel()
                    releaseJob?.cancel()
                    releaseJob = launch {
                        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1600f))
                    }
                }
            }
        }
    }
    return scale.asState()
}

@Composable
internal fun DaxSectionCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    BentoCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = LocalSurfaceStyle.current.cardCornerRadius,
        borderColor = MaterialTheme.colorScheme.outlineVariant,
        contentPadding = contentPadding,
        content = content
    )
}

/** Shared label/value header + slider body used by integer and float slider rows. */
@Composable
internal fun DaxSliderScaffold(
    label: String,
    valueText: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    slider: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.tabularMono(),
                maxLines = 1,
                softWrap = false,
            )
            if (trailing != null) trailing()
        }
        slider()
    }
}

/** Shared integer parameter row; ExpressiveSlider owns gesture feedback and magnetic physics. */
@Composable
fun DaxSliderRow(
    label: String,
    valueText: String,
    value: Int,
    minRaw: Int,
    maxRaw: Int,
    stepRaw: Int = 1,
    enabled: Boolean = true,
    bipolar: Boolean? = null,
    onChanged: (Int) -> Unit
) {
    val step = stepRaw.coerceAtLeast(1)
    val stepCount = (maxRaw - minRaw) / step
    val steps = if (stepCount in 2..16) stepCount - 1 else 0

    DaxSliderScaffold(label = label, valueText = valueText) {
        ExpressiveSlider(
            value = value.coerceIn(minRaw, maxRaw).toFloat(),
            onValueChange = { raw ->
                if (enabled) {
                    val bounded = raw.coerceIn(minRaw.toFloat(), maxRaw.toFloat())
                    val snapped = when {
                        bounded <= minRaw -> minRaw
                        bounded >= maxRaw -> maxRaw
                        else -> (minRaw + ((bounded - minRaw) / step).roundToInt() * step)
                            .coerceIn(minRaw, maxRaw)
                    }
                    if (snapped != value) onChanged(snapped)
                }
            },
            valueRange = minRaw.toFloat()..maxRaw.toFloat(),
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            steps = steps,
            bipolar = bipolar
        )
    }
}

/** Fine values remain inspectable while the contained parameter controls are locked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DaxFineValuesSection(
    title: String,
    showLabel: String,
    hideLabel: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val haptics = rememberAppHaptics()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) {
                    haptics.click()
                    onToggle()
                }
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (expanded) hideLabel else showLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = spatialSpec) + fadeIn(animationSpec = effectsSpec),
            exit = shrinkVertically(animationSpec = spatialSpec) + fadeOut(animationSpec = effectsSpec)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DaxCollapsibleSectionCard(
    title: String,
    initiallyExpanded: Boolean = false,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    canReset: Boolean = false,
    onReset: (() -> Unit)? = null,
    isLocked: Boolean? = null,
    onLockToggle: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val haptics = rememberAppHaptics()
    val motion = MaterialTheme.motionScheme
    val spatial = motion.defaultSpatialSpec<IntSize>()
    val effects = motion.fastEffectsSpec<Float>()
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "sectionChevron"
    )
    val chevronColor = MaterialTheme.colorScheme.onSurfaceVariant
    val chevron = remember { Path() }
    DaxSectionCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand)
                    ) {
                        haptics.click()
                        expanded = !expanded
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Canvas(Modifier.size(18.dp).graphicsLayer { rotationZ = rotation }) {
                    chevron.reset()
                    chevron.moveTo(size.width * 0.18f, size.height * 0.36f)
                    chevron.lineTo(size.width * 0.5f, size.height * 0.68f)
                    chevron.lineTo(size.width * 0.82f, size.height * 0.36f)
                    drawPath(chevron, chevronColor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.padding(end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onReset != null || (isLocked != null && onLockToggle != null)) {
                    AnimatedVisibility(
                        visible = expanded,
                        enter = fadeIn(effects) + expandHorizontally(spatial),
                        exit = fadeOut(effects) + shrinkHorizontally(spatial)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (onReset != null) DaxResetIconButton(canReset, onReset)
                            if (isLocked != null && onLockToggle != null) DaxLockIconButton(isLocked, onLockToggle)
                        }
                    }
                }
                if (checked != null && onCheckedChange != null) {
                    ExpressiveSwitch(checked = checked, onCheckedChange = onCheckedChange)
                }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(spatial) + fadeIn(effects),
            exit = shrinkVertically(spatial) + fadeOut(effects)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun ExpressiveTunerCard(content: @Composable ColumnScope.() -> Unit) {
    DaxSectionCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/**
 * Shared NLSound switch row: title, optional subtitle and the expressive switch.
 * The whole row toggles the value as well as the switch itself.
 */
@Composable
internal fun DaxSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    toggleRowOnClick: Boolean = false,
) {
    val haptics = rememberAppHaptics()
    val titleColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val rowModifier = if (toggleRowOnClick) {
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Switch) {
                haptics.toggle(!checked)
                onCheckedChange(!checked)
            }
    } else {
        modifier.fillMaxWidth()
    }
    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ExpressiveSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
internal fun BoolParamRow(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    DaxSwitchRow(
        title = label,
        checked = checked,
        onCheckedChange = onChecked,
        enabled = enabled,
        toggleRowOnClick = true,
    )
}

/**
 * Thin unit-aware wrapper over the shared [DaxSliderRow]: formats the raw
 * value once here (dB/dBFS/Hz/kHz/ms/oct/dB/oct) and forwards the raw range,
 * step, bipolar flag and enabled state. Values advance by one raw tick
 * (1/16 dB for dB units); the shared row selects discrete or continuous motion.
 * [ParamUnit.DB_PER_OCTAVE] is plain integer dB/oct (registry range
 * [-3, 0] dB/oct, no 1/16 scaling).
 *
 * dBFS is a UI-only display variant of [ParamUnit.SIXTEENTH_DB]: pass
 * [dbFs] = true to swap the " dB" suffix for " dBFS" (leveler targets).
 * No core-model enum entry is needed.
 */
@Composable
internal fun TunerSliderParamRow(
    label: String,
    rawValue: Int,
    minRaw: Int,
    maxRaw: Int,
    unit: ParamUnit,
    onChanged: (Int) -> Unit,
    enabled: Boolean = true,
    dbFs: Boolean = false
) {
    val formatted = when (unit) {
        ParamUnit.SIXTEENTH_DB -> if (dbFs) {
            DaxScale.formatDbfs(rawValue)
        } else {
            DaxScale.formatDb(rawValue)
        }
        ParamUnit.HERTZ -> formatFrequencyValue(
            hz = rawValue.toFloat(),
            decimals = 1,
            trimWholeKhz = true,
        )
        ParamUnit.SIXTEENTH_OCTAVE -> "${"%.2f".format(java.util.Locale.US, DaxScale.rawToOctaves(rawValue))} oct"
        ParamUnit.DB_PER_OCTAVE -> "$rawValue dB/oct"
        ParamUnit.MILLISECONDS -> "$rawValue ms"
        ParamUnit.DEGREES -> "$rawValue°"
        else -> rawValue.toString()
    }
    DaxSliderRow(
        label = label,
        valueText = formatted,
        value = rawValue,
        minRaw = minRaw,
        maxRaw = maxRaw,
        stepRaw = 1,
        enabled = enabled,
        bipolar = (minRaw < 0 && maxRaw > 0),
        onChanged = onChanged
    )
}
