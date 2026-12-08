package com.nlsound.app.ui.infographics

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
 * Infographic Suite #1: Real-time 5-stage Audio Signal Pipeline Diagram
 * (`Source -> AudioFlinger -> DSP / Dolby -> HAL / ALSA -> Output`)
 * with animated signal pulse when audio is actively streaming.
 */
@Composable
fun AudioPipelineDiagramCard(
    snapshot: AudioPipelineSnapshot,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val pulseTransition = rememberInfiniteTransition(label = "pipelinePulse")
    val pulseProgress by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulsePos",
    )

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

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            snapshot.nodes.forEachIndexed { idx, node ->
                PipelineStageTile(
                    node = node,
                    compact = compact,
                )
                if (idx < snapshot.nodes.lastIndex) {
                    PipelineArrowConnector(
                        isPlaying = snapshot.isPlaying,
                        progress = pulseProgress,
                        activeColor = if (snapshot.isResampling && idx == 0) palette.warn else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PipelineStageTile(
    node: AudioPipelineNode,
    compact: Boolean,
) {
    val palette = LocalStatusPalette.current
    val (accent, container) = when (node.health) {
        PipelineNodeHealth.OPTIMAL -> palette.ok to palette.okContainer.copy(alpha = 0.45f)
        PipelineNodeHealth.ACTIVE -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        PipelineNodeHealth.WARNING -> palette.warn to palette.warnContainer.copy(alpha = 0.55f)
        PipelineNodeHealth.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val stageTitle = when (node.stage) {
        PipelineNodeStage.SOURCE -> stringResource(R.string.pipeline_stage_source)
        PipelineNodeStage.AUDIO_FLINGER -> stringResource(R.string.pipeline_stage_af)
        PipelineNodeStage.DSP_EFFECTS -> stringResource(R.string.pipeline_stage_dsp)
        PipelineNodeStage.HAL_ALSA -> stringResource(R.string.pipeline_stage_hal)
        PipelineNodeStage.OUTPUT -> stringResource(R.string.pipeline_stage_output)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = container,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = Modifier.widthIn(min = if (compact) 98.dp else 114.dp, max = 148.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (compact) 9.dp else 11.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stageTitle,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = node.primaryMetric,
                style = MaterialTheme.typography.bodyMedium.tabularMono(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = node.secondaryMetric,
                style = MaterialTheme.typography.labelSmall.tabularMono(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PipelineArrowConnector(
    isPlaying: Boolean,
    progress: Float,
    activeColor: Color,
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    Canvas(
        modifier = Modifier
            .width(24.dp)
            .height(20.dp),
    ) {
        val cy = size.height / 2f
        val startX = 2.dp.toPx()
        val endX = size.width - 3.dp.toPx()
        drawLine(
            color = if (isPlaying) activeColor.copy(alpha = 0.45f) else trackColor,
            start = Offset(startX, cy),
            end = Offset(endX, cy),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        // Arrow head
        val head = 4.dp.toPx()
        drawLine(
            color = if (isPlaying) activeColor else trackColor,
            start = Offset(endX - head, cy - head * 0.75f),
            end = Offset(endX, cy),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = if (isPlaying) activeColor else trackColor,
            start = Offset(endX - head, cy + head * 0.75f),
            end = Offset(endX, cy),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        if (isPlaying) {
            val px = startX + (endX - startX) * progress
            drawCircle(color = activeColor, radius = 3.2.dp.toPx(), center = Offset(px, cy))
        }
    }
}
