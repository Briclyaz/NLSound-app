package com.nlsound.app.ui.infographics

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AudioPipelineNode
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.PipelineNodeHealth
import com.nlsound.core.audio.PipelineNodeStage

/**
 * Infographic Suite #1: Real-time Vertical Tree Audio Signal Pipeline Diagram
 * (`Source -> AudioFlinger -> [DSP / Dolby] -> HAL / ALSA -> Output`)
 * Zero horizontal scrolling, intuitive vertical tree hierarchy, and zero idle animation overhead.
 */
@Composable
fun AudioPipelineDiagramCard(
    snapshot: AudioPipelineSnapshot,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current

    // Only run the infinite pulse when audio is actively streaming; read inside Canvas draw scope for 0 recompositions.
    val pulseState: State<Float>? = if (snapshot.isPlaying) {
        val transition = rememberInfiniteTransition(label = "pipelineTreePulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "pulsePos",
        )
    } else {
        null
    }

    val (verdictText, verdictFg, verdictBg) = when {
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
                    pulseState = pulseState,
                    compact = compact,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PipelineTreeRow(
    node: AudioPipelineNode,
    isFirst: Boolean,
    isLast: Boolean,
    isNestedBranch: Boolean,
    isPlaying: Boolean,
    pulseState: State<Float>?,
    compact: Boolean,
) {
    val palette = LocalStatusPalette.current
    val (accent, container) = when {
        node.stage == PipelineNodeStage.DSP_EFFECTS && node.health == PipelineNodeHealth.ACTIVE ->
            MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
        node.health == PipelineNodeHealth.OPTIMAL ->
            palette.ok to palette.okContainer.copy(alpha = 0.52f)
        node.health == PipelineNodeHealth.ACTIVE ->
            MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f)
        node.health == PipelineNodeHealth.WARNING ->
            palette.warn to palette.warnContainer.copy(alpha = 0.52f)
        else ->
            MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f)
    }

    val stageTitle = when (node.stage) {
        PipelineNodeStage.SOURCE -> stringResource(R.string.pipeline_stage_source)
        PipelineNodeStage.AUDIO_FLINGER -> stringResource(R.string.pipeline_stage_af)
        PipelineNodeStage.DSP_EFFECTS -> stringResource(R.string.pipeline_stage_dsp)
        PipelineNodeStage.HAL_ALSA -> stringResource(R.string.pipeline_stage_hal)
        PipelineNodeStage.OUTPUT -> stringResource(R.string.pipeline_stage_output)
    }

    val trunkColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    val activeLineColor = if (isPlaying) accent.copy(alpha = 0.75f) else trunkColor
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
            val strokeW = 2.dp.toPx()
            val trunkX = 11.dp.toPx()
            val cy = size.height / 2f

            // Main vertical trunk line
            val lineTop = if (isFirst) cy else 0f
            val lineBottom = if (isLast) cy else size.height
            if (lineBottom > lineTop) {
                drawLine(
                    color = if (isPlaying) activeLineColor.copy(alpha = 0.55f) else trunkColor,
                    start = Offset(trunkX, lineTop),
                    end = Offset(trunkX, lineBottom),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }

            if (isNestedBranch) {
                // Indented child branch connector (├─▶ DSP / Dolby)
                val branchEndX = size.width - 7.dp.toPx()
                drawLine(
                    color = activeLineColor,
                    start = Offset(trunkX, cy),
                    end = Offset(branchEndX, cy),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = accent.copy(alpha = 0.25f),
                    radius = 7.dp.toPx(),
                    center = Offset(branchEndX, cy),
                )
                drawCircle(
                    color = accent,
                    radius = 3.8.dp.toPx(),
                    center = Offset(branchEndX, cy),
                )
            } else {
                // Trunk node dot with soft glow halo
                val dotRadius = if (isFirst || isLast) 4.6.dp.toPx() else 4.dp.toPx()
                drawCircle(
                    color = accent.copy(alpha = 0.24f),
                    radius = dotRadius + 3.2.dp.toPx(),
                    center = Offset(trunkX, cy),
                )
                drawCircle(
                    color = accent,
                    radius = dotRadius,
                    center = Offset(trunkX, cy),
                )
            }

            // Animated flowing signal packet along vertical trunk when playing
            val pVal = pulseStateRef.value?.value
            if (pVal != null && !isLast) {
                val py = cy + (size.height - cy) * pVal
                drawCircle(
                    color = pulseAccent,
                    radius = 2.8.dp.toPx(),
                    center = Offset(trunkX, py),
                )
            }
        }

        // Right Node Card
        Surface(
            shape = RoundedCornerShape(if (compact) 16.dp else 18.dp),
            color = container,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = if (compact) 3.5.dp else 4.5.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 10.dp),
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
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = node.secondaryMetric,
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = node.primaryMetric,
                        style = MaterialTheme.typography.titleSmall.tabularMono(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (compact && node.branchTags.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = node.branchTags.first(),
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = accent.copy(alpha = 0.92f),
                            maxLines = 1,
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
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f),
                                border = BorderStroke(0.75.dp, accent.copy(alpha = 0.35f)),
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
