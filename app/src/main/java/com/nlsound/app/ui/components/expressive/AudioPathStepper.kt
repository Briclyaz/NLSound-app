package com.nlsound.app.ui.components.expressive

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.LocalTabActive
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.AppMonoTypography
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
 * Unified 5-node vertical real-time audio signal stepper (`Источник -> AudioFlinger -> DSP / Dolby -> HAL / ALSA -> Выход`).
 *
 * Designed with zero heavy background fills, crisp deduplicated tabular monospace telemetry,
 * pulsing active status dots, and a downward light pulse along the connecting spine during playback.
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
                hasDolbyStack = snapshot.hasDolbyStack,
                isDirectAlsaBypass = snapshot.isDirectAlsaBypass,
                outputDevice = snapshot.outputDevice,
                pulseProgressState = pulseProgressState,
                dotAlphaState = dotAlphaState,
                expandable = expandable,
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
    hasDolbyStack: Boolean,
    isDirectAlsaBypass: Boolean = false,
    outputDevice: AudioOutputDeviceType,
    pulseProgressState: State<Float>?,
    dotAlphaState: State<Float>?,
    expandable: Boolean,
) {
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()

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
        PipelineNodeStage.DSP_EFFECTS -> stringResource(
            if (hasDolbyStack) R.string.pipeline_stage_dsp else R.string.pipeline_stage_dsp_generic,
        )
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
    val summaryText = remember(summaryTokens) {
        if (summaryTokens.isEmpty()) "—" else summaryTokens.joinToString(" · ")
    }
    val extraDetailTags = remember(node.branchTags, summaryTokens) {
        node.branchTags.filter { it.isNotBlank() && it != "—" }.distinctBy { normalizeToken(it) }
    }
    val canExpand = expandable && extraDetailTags.isNotEmpty()
    var expanded by remember(node.stage) { mutableStateOf(false) }

    val spineColor = ext.cardBorder.copy(alpha = if (isPlaying) 0.22f else 0.14f)
    val pulseTint = cs.primary
    val pulseRef = rememberUpdatedState(pulseProgressState)
    val dotAlphaRef = rememberUpdatedState(dotAlphaState)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .then(
                if (canExpand) {
                    Modifier.clickable {
                        haptics.tick()
                        expanded = !expanded
                    }
                } else {
                    Modifier
                },
            )
            .animateContentSize(animationSpec = ExpressiveMotionSpecs.spatialSpring()),
        verticalAlignment = Alignment.Top,
    ) {
        // Left vertical spine + status dot
        Canvas(
            modifier = Modifier
                .width(20.dp)
                .fillMaxHeight(),
        ) {
            val cx = size.width * 0.5f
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

        Spacer(Modifier.width(8.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 4.dp, bottom = if (isLast) 4.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val line = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = cs.onSurface,
                            fontWeight = FontWeight.Medium,
                            fontSize = MaterialTheme.typography.bodySmall.fontSize,
                        ),
                    ) {
                        append(stageTitle)
                        append(": ")
                    }
                    withStyle(
                        SpanStyle(
                            color = if (node.health == PipelineNodeHealth.WARNING) {
                                ext.statusWarning
                            } else {
                                ext.secondaryText
                            },
                            fontFamily = AppMonoTypography.small.fontFamily,
                            fontSize = AppMonoTypography.small.fontSize,
                            fontFeatureSettings = "tnum",
                        ),
                    ) {
                        append(summaryText)
                    }
                }
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (canExpand) {
                    Icon(
                        imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                        contentDescription = null,
                        tint = ext.secondaryText,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded && extraDetailTags.isNotEmpty(),
                enter = expandVertically(ExpressiveMotionSpecs.spatialSpring()) + fadeIn(),
                exit = shrinkVertically(ExpressiveMotionSpecs.spatialSpring()) + fadeOut(),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    extraDetailTags.forEach { tag ->
                        Surface(
                            shape = CircleShape,
                            color = cs.surfaceContainer,
                        ) {
                            Text(
                                text = tag,
                                style = AppMonoTypography.caption,
                                color = ext.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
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
