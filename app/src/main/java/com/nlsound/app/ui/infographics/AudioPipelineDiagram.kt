package com.nlsound.app.ui.infographics

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.LocalTabActive
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AudioOutputDeviceType
import com.nlsound.core.audio.AudioPipelineNode
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.PipelineNodeHealth
import com.nlsound.core.audio.PipelineNodeStage

/**
 * Infographic Suite #1: Material 3 Expressive Real-time Vertical Tree Audio Signal Pipeline Diagram
 * (`Source -> AudioFlinger -> [DSP / Dolby] -> HAL / ALSA -> Output`)
 * Uses borderless tonal containers, spring color transitions, and zero idle animation overhead.
 */
@Composable
fun AudioPipelineDiagramCard(
    snapshot: AudioPipelineSnapshot,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current

    val tabActive = LocalTabActive.current
    val animationsEnabled = rememberSystemAnimationsEnabled()

    // Only run the infinite pulse when visible and actively streaming; read inside Canvas draw scope for 0 recompositions.
    val pulseState: State<Float>? = if (snapshot.isPlaying && tabActive && animationsEnabled) {
        val transition = rememberInfiniteTransition(label = "pipelineTreePulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "pulsePos",
        )
    } else {
        null
    }

    val (verdictText, verdictFg, verdictBg) = when {
        snapshot.isDirectAlsaBypass -> Triple(
            stringResource(R.string.pipeline_verdict_direct_alsa),
            palette.ok,
            palette.okContainer,
        )
        snapshot.isResampling -> Triple(
            stringResource(R.string.pipeline_verdict_resampling),
            palette.warn,
            palette.warnContainer,
        )
        snapshot.isBitPerfectClean -> Triple(
            stringResource(R.string.pipeline_verdict_clean),
            palette.ok,
            palette.okContainer,
        )
        snapshot.isPlaying -> Triple(
            stringResource(R.string.pipeline_verdict_active),
            palette.info,
            palette.infoContainer,
        )
        else -> Triple(
            stringResource(R.string.pipeline_verdict_idle),
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.pipeline_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            StatusPill(text = verdictText, color = verdictFg, containerColor = verdictBg)
        }

        Spacer(Modifier.height(12.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
            snapshot.nodes.forEachIndexed { idx, node ->
                val isFirst = idx == 0
                val isLast = idx == snapshot.nodes.lastIndex
                val isNestedDsp = node.stage == PipelineNodeStage.DSP_EFFECTS
                PipelineTreeRow(
                    node = node,
                    isFirst = isFirst,
                    isLast = isLast,
                    isNestedBranch = isNestedDsp,
                    isPlaying = snapshot.isPlaying,
                    hasDolbyStack = snapshot.hasDolbyStack,
                    isDirectAlsaBypass = snapshot.isDirectAlsaBypass,
                    outputDevice = snapshot.outputDevice,
                    pulseState = pulseState,
                    compact = compact,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PipelineTreeRow(
    node: AudioPipelineNode,
    isFirst: Boolean,
    isLast: Boolean,
    isNestedBranch: Boolean,
    isPlaying: Boolean,
    hasDolbyStack: Boolean,
    isDirectAlsaBypass: Boolean = false,
    outputDevice: AudioOutputDeviceType,
    pulseState: State<Float>?,
    compact: Boolean,
) {
    val palette = LocalStatusPalette.current
    val (targetAccent, targetContainer, targetOnContainer) = when {
        node.stage == PipelineNodeStage.DSP_EFFECTS && node.health == PipelineNodeHealth.ACTIVE ->
            Triple(
                MaterialTheme.colorScheme.secondary,
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
            )
        node.health == PipelineNodeHealth.OPTIMAL ->
            Triple(palette.ok, palette.okContainer, MaterialTheme.colorScheme.onSurface)
        node.health == PipelineNodeHealth.ACTIVE ->
            Triple(
                MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
            )
        node.health == PipelineNodeHealth.WARNING ->
            Triple(palette.warn, palette.warnContainer, MaterialTheme.colorScheme.onSurface)
        else ->
            Triple(
                MaterialTheme.colorScheme.onSurfaceVariant,
                MaterialTheme.colorScheme.surfaceContainer,
                MaterialTheme.colorScheme.onSurface,
            )
    }

    val accent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "nodeAccent",
    )
    val container by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "nodeContainer",
    )
    val onContainer by animateColorAsState(
        targetValue = targetOnContainer,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "nodeOnContainer",
    )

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

    val resolvedPrimaryMetric = if (node.stage == PipelineNodeStage.OUTPUT && node.primaryMetric == outputDevice.name) {
        localizedOutputDeviceName(outputDevice)
    } else {
        node.primaryMetric
    }

    val trunkColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val activeLineColor = if (isPlaying) accent.copy(alpha = 0.78f) else trunkColor
    val pulseAccent = MaterialTheme.colorScheme.primary
    val pulseStateRef = rememberUpdatedState(pulseState)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left Vertical Tree Spine & Branch Gutter
        Canvas(
            modifier = Modifier
                .width(if (isNestedBranch) 44.dp else 26.dp)
                .fillMaxHeight(),
        ) {
            val strokeW = 2.2.dp.toPx()
            val trunkX = 11.dp.toPx()
            val cy = size.height / 2f

            val lineTop = if (isFirst) cy else 0f
            val lineBottom = if (isLast) cy else size.height
            if (lineBottom > lineTop) {
                drawLine(
                    color = if (isPlaying) activeLineColor.copy(alpha = 0.6f) else trunkColor,
                    start = Offset(trunkX, lineTop),
                    end = Offset(trunkX, lineBottom),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }

            if (isNestedBranch) {
                val branchEndX = size.width - 7.dp.toPx()
                drawLine(
                    color = activeLineColor,
                    start = Offset(trunkX, cy),
                    end = Offset(branchEndX, cy),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = accent.copy(alpha = 0.24f),
                    radius = 7.dp.toPx(),
                    center = Offset(branchEndX, cy),
                )
                drawCircle(
                    color = accent,
                    radius = 3.8.dp.toPx(),
                    center = Offset(branchEndX, cy),
                )
            } else {
                val dotRadius = if (isFirst || isLast) 4.8.dp.toPx() else 4.dp.toPx()
                drawCircle(
                    color = accent.copy(alpha = 0.24f),
                    radius = dotRadius + 3.4.dp.toPx(),
                    center = Offset(trunkX, cy),
                )
                drawCircle(
                    color = accent,
                    radius = dotRadius,
                    center = Offset(trunkX, cy),
                )
            }

            val pVal = pulseStateRef.value?.value
            if (pVal != null && !isLast) {
                val py = cy + (size.height - cy) * pVal
                drawCircle(
                    color = pulseAccent,
                    radius = 3.dp.toPx(),
                    center = Offset(trunkX, py),
                )
            }
        }

        // Right Tonal Node Surface (borderless MD3 Expressive)
        Surface(
            shape = MaterialTheme.shapes.large,
            color = container,
            contentColor = onContainer,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = if (compact) 3.dp else 4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = if (compact) 8.5.dp else 10.5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stageTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = node.secondaryMetric,
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = resolvedPrimaryMetric,
                        style = MaterialTheme.typography.titleSmall.tabularMono(),
                        fontWeight = FontWeight.Bold,
                        color = onContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (compact && node.branchTags.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = node.branchTags.first(),
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = accent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!compact && node.branchTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        node.branchTags.forEach { tag ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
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
