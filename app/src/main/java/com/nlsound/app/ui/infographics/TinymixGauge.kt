package com.nlsound.app.ui.infographics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.TinymixCheckReport

/**
 * Infographic Suite #5: Segmented radial arc gauge displaying live ALSA `tinymix` verification
 * breakdown (OK / Mismatch / Absent) with JetBrains Mono tabular telemetry.
 */
@Composable
fun TinymixVerificationGauge(
    report: TinymixCheckReport,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val total = report.total
    val ok = report.okCount
    val mismatch = report.mismatchCount
    val absent = report.absentCount
    val invalid = report.invalidCount
    val pct = if (total > 0) ((ok * 100f) / total).toInt() else 0
    val trackBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val animEnabled = rememberSystemAnimationsEnabled()
    val revealProgress = remember { Animatable(if (animEnabled) 0f else 1f) }
    LaunchedEffect(total, ok, mismatch, absent, invalid, animEnabled) {
        if (!animEnabled) {
            revealProgress.snapTo(1f)
        } else {
            revealProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow),
            )
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(96.dp)) {
                val strokeW = 10.dp.toPx()
                val inset = strokeW / 2f
                val arcSize = Size(size.width - strokeW, size.height - strokeW)
                val topLeft = Offset(inset, inset)
                val stroke = Stroke(width = strokeW, cap = StrokeCap.Round)

                // Background ring
                drawArc(
                    color = trackBg,
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke,
                )

                if (total > 0) {
                    val sweepTotal = 270f * revealProgress.value
                    var cursor = 135f
                    val parts = listOf(
                        ok to palette.ok,
                        mismatch to palette.warn,
                        (absent + invalid) to palette.error,
                    )
                    for ((count, color) in parts) {
                        if (count <= 0) continue
                        val sweep = (count.toFloat() / total.toFloat()) * sweepTotal
                        drawArc(
                            color = color,
                            startAngle = cursor,
                            sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke,
                        )
                        cursor += sweep
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (total > 0) "$pct%" else "—",
                    style = MaterialTheme.typography.titleLarge.tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "$ok/$total",
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GaugeLegendRow(stringResource(R.string.diag_tinymix_ok), ok, palette.ok)
            GaugeLegendRow(stringResource(R.string.diag_tinymix_mismatch), mismatch, palette.warn)
            GaugeLegendRow(stringResource(R.string.diag_tinymix_absent), absent, palette.error)
            if (invalid > 0) {
                GaugeLegendRow(stringResource(R.string.diag_status_err), invalid, palette.error)
            }
        }
    }
}

@Composable
private fun GaugeLegendRow(label: String, count: Int, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodyMedium.tabularMono(),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
