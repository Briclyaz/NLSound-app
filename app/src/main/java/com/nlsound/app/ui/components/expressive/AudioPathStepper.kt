package com.nlsound.app.ui.components.expressive

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.LocalTabActive
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.DaxTextStyles
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.core.audio.AudioOutputDeviceType
import com.nlsound.core.audio.AudioPipelineNode
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.PipelineNodeHealth
import com.nlsound.core.audio.PipelineNodeStage

/**
 * Shared verdict badge for the real-time audio path header on Overview and Diagnostics.
 */
@Composable
fun AudioPathVerdictBadge(
    snapshot: AudioPipelineSnapshot,
    modifier: Modifier = Modifier,
) {
    val (label, tone) = when {
        snapshot.isDirectAlsaBypass -> stringResource(R.string.pipeline_verdict_direct_alsa) to BadgeTone.SUCCESS
        snapshot.isResampling -> stringResource(R.string.pipeline_verdict_resampling) to BadgeTone.WARNING
        snapshot.isBitPerfectClean -> stringResource(R.string.pipeline_verdict_clean) to BadgeTone.SUCCESS
        snapshot.isPlaying -> stringResource(R.string.pipeline_verdict_active) to BadgeTone.SUCCESS
        else -> stringResource(R.string.pipeline_verdict_idle) to BadgeTone.NEUTRAL
    }
    StatusBadge(
        text = label,
        tone = tone,
        showDot = snapshot.isPlaying,
        modifier = modifier,
    )
}

/**
 * Unified 5-node vertical real-time audio signal stepper (`Источник -> AudioFlinger -> DSP / Effects -> HAL / ALSA -> Выход`).
 *
 * Renders each stage as a compact modular audio-rack row beside the animated left timeline spine.
 * Expand chevron appears only when tokens genuinely overflow a single line, and expanded state
 * reveals only the disjoint overflow chips with smooth staggered motion.
 */
@Composable
fun AudioPathStepper(
    snapshot: AudioPipelineSnapshot,
    modifier: Modifier = Modifier,
    expandable: Boolean = false,
) {
    val tabActive = LocalTabActive.current
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val animateLive = snapshot.isPlaying && tabActive && animationsEnabled

    val pulseProgressState: State<Float>? = if (animateLive) {
        val transition = rememberInfiniteTransition(label = "audioStepperPulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spinePulse",
        )
    } else {
        null
    }

    val dotAlphaState: State<Float>? = if (animateLive) {
        val transition = rememberInfiniteTransition(label = "audioStepperDotAlpha")
        transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dotPulse",
        )
    } else {
        null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        snapshot.nodes.forEachIndexed { index, node ->
            AudioPathStepRow(
                node = node,
                isFirst = index == 0,
                isLast = index == snapshot.nodes.lastIndex,
                isPlaying = snapshot.isPlaying,
                isDirectAlsaBypass = snapshot.isDirectAlsaBypass,
                outputDevice = snapshot.outputDevice,
                pulseProgressState = pulseProgressState,
                dotAlphaState = dotAlphaState,
                expandable = expandable,
                animationsEnabled = animationsEnabled,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioPathStepRow(
    node: AudioPipelineNode,
    isFirst: Boolean,
    isLast: Boolean,
    isPlaying: Boolean,
    isDirectAlsaBypass: Boolean = false,
    outputDevice: AudioOutputDeviceType,
    pulseProgressState: State<Float>?,
    dotAlphaState: State<Float>?,
    expandable: Boolean,
    animationsEnabled: Boolean,
) {
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val textMeasurer = rememberTextMeasurer()

    val dotColor = when (node.health) {
        PipelineNodeHealth.OPTIMAL -> ext.statusSuccess
        PipelineNodeHealth.ACTIVE -> cs.primary
        PipelineNodeHealth.WARNING -> ext.statusWarning
        PipelineNodeHealth.IDLE -> cs.onSurfaceVariant.copy(alpha = 0.42f)
    }
    val isNodeActive = isPlaying && node.health != PipelineNodeHealth.IDLE

    val stageTitle = when (node.stage) {
        PipelineNodeStage.SOURCE -> stringResource(R.string.pipeline_stage_source)
        PipelineNodeStage.AUDIO_FLINGER -> stringResource(R.string.pipeline_stage_af)
        PipelineNodeStage.DSP_EFFECTS -> stringResource(R.string.pipeline_stage_dsp_generic)
        PipelineNodeStage.HAL_ALSA -> stringResource(
            if (isDirectAlsaBypass) R.string.pipeline_stage_direct_alsa else R.string.pipeline_stage_hal,
        )
        PipelineNodeStage.OUTPUT -> stringResource(R.string.pipeline_stage_output)
    }

    val resolvedPrimary = if (node.stage == PipelineNodeStage.OUTPUT && node.primaryMetric == outputDevice.name) {
        localizedOutputDeviceName(outputDevice)
    } else {
        node.primaryMetric
    }

    val summaryTokens = remember(resolvedPrimary, node.secondaryMetric, node.branchTags) {
        deduplicateAudioTokens(
            primary = resolvedPrimary,
            secondary = node.secondaryMetric,
            tags = node.branchTags,
        )
    }

    val titleStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    var contentWidthPx by remember { mutableIntStateOf(0) }
    val effectiveWidthPx = if (contentWidthPx > 0) {
        contentWidthPx
    } else {
        with(density) { (configuration.screenWidthDp.dp - 116.dp).roundToPx().coerceAtLeast(120) }
    }

    val (firstLineTokens, overflowTokens) = remember(stageTitle, summaryTokens, effectiveWidthPx, expandable, titleStyle) {
        if (!expandable || summaryTokens.isEmpty()) {
            summaryTokens to emptyList()
        } else {
            val hGapPx = with(density) { 6.dp.roundToPx() }
            val chipPadHPx = with(density) { 14.dp.roundToPx() } + 2
            val chevronSlotPx = with(density) { (6.dp + 16.dp).roundToPx() }
            val titleWidthPx = textMeasurer.measure(
                text = stageTitle,
                style = titleStyle,
                maxLines = 1,
                softWrap = false,
            ).size.width + with(density) { 2.dp.roundToPx() }
            val tokenWidths = summaryTokens.map { token ->
                textMeasurer.measure(
                    text = token,
                    style = DaxTextStyles.monoLabelSmall,
                    maxLines = 1,
                    softWrap = false,
                ).size.width + chipPadHPx
            }
            val totalNoChevron = titleWidthPx + tokenWidths.sumOf { hGapPx + it }
            if (totalNoChevron <= effectiveWidthPx) {
                summaryTokens to emptyList()
            } else {
                val availW = (effectiveWidthPx - chevronSlotPx).coerceAtLeast(0)
                var usedW = titleWidthPx
                var fitCount = 0
                for (w in tokenWidths) {
                    if (usedW + hGapPx + w <= availW) {
                        usedW += hGapPx + w
                        fitCount++
                    } else {
                        break
                    }
                }
                summaryTokens.take(fitCount) to summaryTokens.drop(fitCount)
            }
        }
    }

    val canExpand = expandable && overflowTokens.isNotEmpty()
    var expanded by remember(node.stage) { mutableStateOf(false) }
    val isExpanded = expanded && canExpand

    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring() else snap(),
        label = "rackChevron",
    )

    val spineColor = ext.cardBorder.copy(alpha = if (isPlaying) 0.22f else 0.14f)
    val pulseTint = cs.primary
    val pulseRef = rememberUpdatedState(pulseProgressState)
    val dotAlphaRef = rememberUpdatedState(dotAlphaState)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val cx = 10.dp.toPx()
                val dotY = 12.dp.toPx()
                val strokeW = 1.5.dp.toPx()

                val lineTop = if (isFirst) dotY else 0f
                val lineBottom = if (isLast) dotY else size.height
                if (lineBottom > lineTop) {
                    drawLine(
                        color = spineColor,
                        start = Offset(cx, lineTop),
                        end = Offset(cx, lineBottom),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }

                // Downward light pulse along spine during active playback
                val pVal = pulseRef.value?.value
                if (pVal != null && !isLast && size.height > dotY) {
                    val segmentLen = (size.height - dotY) * 0.45f
                    val pulseStart = dotY + (size.height - dotY) * pVal
                    val pulseEnd = (pulseStart + segmentLen).coerceAtMost(size.height)
                    if (pulseEnd > pulseStart) {
                        drawLine(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    pulseTint.copy(alpha = 0f),
                                    pulseTint.copy(alpha = 0.78f),
                                    pulseTint.copy(alpha = 0f),
                                ),
                                startY = pulseStart,
                                endY = pulseEnd,
                            ),
                            start = Offset(cx, pulseStart),
                            end = Offset(cx, pulseEnd),
                            strokeWidth = strokeW * 1.4f,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                val dotAlpha = if (isNodeActive) (dotAlphaRef.value?.value ?: 1f) else 1f
                if (isNodeActive) {
                    drawCircle(
                        color = dotColor.copy(alpha = 0.24f * dotAlpha),
                        radius = 6.5.dp.toPx(),
                        center = Offset(cx, dotY),
                    )
                }
                drawCircle(
                    color = dotColor.copy(alpha = if (isNodeActive) dotAlpha else 1f),
                    radius = 3.2.dp.toPx(),
                    center = Offset(cx, dotY),
                )
            }
            .padding(start = 28.dp, bottom = if (isLast) 0.dp else 7.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .then(
                    if (canExpand) {
                        Modifier.clickable {
                            haptics.tick()
                            expanded = !expanded
                        }
                    } else {
                        Modifier
                    },
                ),
            shape = RoundedCornerShape(12.dp),
            color = cs.surfaceContainerHigh.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .onSizeChanged { size ->
                        if (size.width > 0 && size.width != contentWidthPx) {
                            contentWidthPx = size.width
                        }
                    },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stageTitle,
                            style = titleStyle,
                            color = cs.onSurface,
                            modifier = Modifier.padding(end = 2.dp),
                        )
                        if (summaryTokens.isEmpty()) {
                            Text(
                                text = "—",
                                style = DaxTextStyles.monoLabelSmall,
                                color = ext.secondaryText,
                            )
                        } else {
                            firstLineTokens.forEach { token ->
                                AudioRackTokenChip(
                                    token = token,
                                    nodeHealth = node.health,
                                )
                            }
                        }
                    }
                    if (canExpand) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = AppIcons.ChevronDown,
                            contentDescription = null,
                            tint = ext.secondaryText,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = chevronRotation },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically(
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring() else snap(),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(
                        animationSpec = if (animationsEnabled) tween(durationMillis = 180) else snap(),
                    ),
                    exit = shrinkVertically(
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring() else snap(),
                        shrinkTowards = Alignment.Top,
                    ) + fadeOut(
                        animationSpec = if (animationsEnabled) tween(durationMillis = 120) else snap(),
                    ),
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        val risePx = with(density) { 4.dp.toPx() }
                        overflowTokens.forEachIndexed { idx, token ->
                            val chipProgress by transition.animateFloat(
                                transitionSpec = {
                                    if (!animationsEnabled) {
                                        snap()
                                    } else if (targetState == EnterExitState.Visible) {
                                        tween(
                                            durationMillis = 200,
                                            delayMillis = (idx * 30).coerceAtMost(120),
                                        )
                                    } else {
                                        tween(durationMillis = 100)
                                    }
                                },
                                label = "overflowChip_$idx",
                            ) { state ->
                                if (state == EnterExitState.Visible) 1f else 0f
                            }
                            AudioRackTokenChip(
                                token = token,
                                nodeHealth = node.health,
                                modifier = Modifier.graphicsLayer {
                                    alpha = chipProgress
                                    val scale = 0.90f + 0.10f * chipProgress
                                    scaleX = scale
                                    scaleY = scale
                                    translationY = (1f - chipProgress) * risePx
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioRackTokenChip(
    token: String,
    nodeHealth: PipelineNodeHealth,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val isWarningToken = token.equals("Warn", ignoreCase = true) ||
        token.contains("Warn", ignoreCase = true) ||
        token.contains("Resample", ignoreCase = true) ||
        token.contains("Error", ignoreCase = true) ||
        token.contains("Blocked", ignoreCase = true) ||
        (nodeHealth == PipelineNodeHealth.WARNING && token.contains("→"))
    val chipBg = if (isWarningToken) {
        ext.statusWarning.copy(alpha = 0.16f)
    } else {
        cs.surfaceContainerHighest.copy(alpha = 0.55f)
    }
    val chipFg = if (isWarningToken) ext.statusWarning else cs.onSurface
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = chipBg,
    ) {
        Text(
            text = token,
            style = DaxTextStyles.monoLabelSmall,
            color = chipFg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

private fun normalizeToken(raw: String): String = raw.trim().lowercase().replace(Regex("\\s+"), " ")

/**
 * Merges primary, secondary, and tag tokens into a single clean ordered list with zero duplicate values
 * (e.g., prevents "24-bit" or "48 kHz" from repeating inside the same pipeline stage).
 */
private fun deduplicateAudioTokens(
    primary: String,
    secondary: String,
    tags: List<String>,
): List<String> {
    val result = mutableListOf<String>()
    val seen = mutableSetOf<String>()

    fun addParts(raw: String) {
        if (raw.isBlank() || raw.trim() == "—") return
        raw.split("·").forEach { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty() || trimmed == "—") return@forEach
            val key = normalizeToken(trimmed)
            if (seen.add(key)) {
                result.add(trimmed)
            }
        }
    }

    addParts(primary)
    addParts(secondary)
    tags.forEach { addParts(it) }
    return result
}

@Composable
private fun localizedOutputDeviceName(device: AudioOutputDeviceType): String = when (device) {
    AudioOutputDeviceType.SPEAKER -> stringResource(R.string.pipeline_out_speaker)
    AudioOutputDeviceType.WIRED_HEADPHONE -> stringResource(R.string.pipeline_out_wired)
    AudioOutputDeviceType.USB_DAC -> stringResource(R.string.pipeline_out_usb_dac)
    AudioOutputDeviceType.BLUETOOTH_A2DP -> stringResource(R.string.pipeline_out_bt_a2dp)
    AudioOutputDeviceType.BLUETOOTH_BLE -> stringResource(R.string.pipeline_out_bt_ble)
    AudioOutputDeviceType.HDMI -> stringResource(R.string.pipeline_out_hdmi)
    AudioOutputDeviceType.EARPIECE -> stringResource(R.string.pipeline_out_earpiece)
    AudioOutputDeviceType.OTHER -> stringResource(R.string.pipeline_out_other)
}
