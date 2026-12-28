package com.nlsound.app.ui.infographics

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AudioFileInventory
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.InfographicMath
import com.nlsound.core.audio.VolumeCurvePoint
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Infographic Suite #3A: Live Volume Curve Chart plotting actual `volume_tables.xml` attenuation
 * points (Stock dashed vs Patched solid curve) plus live step-quantization staircase reacting to
 * the user's selected volume step count.
 */
@Composable
fun VolumeCurveChart(
    stockPoints: List<VolumeCurvePoint>,
    patchedPoints: List<VolumeCurvePoint>,
    maxIndex: Int,
    isPatchedActive: Boolean,
    stockSteps: Int = 15,
    selectedSteps: Int = stockSteps,
    modifier: Modifier = Modifier,
) {
    if (stockPoints.isEmpty()) return
    val accent = MaterialTheme.colorScheme.primary
    val stockColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)

    val sortedStock = remember(stockPoints) { stockPoints.sortedBy { it.stepIndex } }
    val sortedPatched = remember(patchedPoints) { patchedPoints.sortedBy { it.stepIndex } }
    val effectiveCurveMax = remember(sortedStock, sortedPatched, maxIndex) {
        val stockMax = sortedStock.maxOfOrNull { it.stepIndex } ?: maxIndex
        val patchMax = sortedPatched.maxOfOrNull { it.stepIndex } ?: stockMax
        maxOf(stockMax, patchMax, 1)
    }
    val activeCurve = if (isPatchedActive && sortedPatched.size >= 2) sortedPatched else sortedStock
    val activeSteps = (if (isPatchedActive) selectedSteps else stockSteps).coerceAtLeast(1)
    val animatedSteps by animateFloatAsState(
        targetValue = activeSteps.toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "volStepCount",
    )

    val minCurveDb = activeCurve.minOf { it.attenuationDb }
    val maxCurveDb = activeCurve.maxOf { it.attenuationDb }
    val avgDbPerStep = abs(maxCurveDb - minCurveDb) / activeSteps.coerceAtLeast(1)

    fun formatDbShort(v: Float): String {
        val rounded = (v * 10f).roundToInt() / 10f
        return if (abs(rounded - rounded.roundToInt()) < 0.05f) {
            "${rounded.roundToInt()}"
        } else {
            String.format(Locale.US, "%.1f", rounded)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.chart_volume_curve_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (isPatchedActive) stringResource(R.string.chart_legend_stock_vs_patched)
                    else stringResource(R.string.chart_legend_stock_only),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            val stockPath = remember { Path() }
            val pPath = remember { Path() }
            val stepPath = remember { Path() }
            val fillPath = remember { Path() }
            val stockDash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 7f)) }
            val patchFillBrush = remember(accent) {
                Brush.verticalGradient(listOf(accent.copy(alpha = 0.22f), Color.Transparent))
            }
            val showStockCurve = LocalShowStockCurve.current
            val patchReveal by animateFloatAsState(
                targetValue = if (isPatchedActive) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                label = "volPatchReveal",
            )

            Canvas(modifier = Modifier.fillMaxWidth().height(116.dp)) {
                val padX = 10.dp.toPx()
                val padY = 10.dp.toPx()
                val plotW = (size.width - padX * 2).coerceAtLeast(1f)
                val plotH = (size.height - padY * 2).coerceAtLeast(1f)
                val lowestDb = minOf(
                    sortedStock.minOf { it.attenuationDb },
                    sortedPatched.minOfOrNull { it.attenuationDb } ?: 0f,
                    -60f,
                )
                val minDb = (lowestDb - 6f).coerceAtMost(-64f)
                val maxDb = 0f

                fun mapFractionDb(xf: Float, db: Float): Offset {
                    val yf = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
                    return Offset(padX + xf.coerceIn(0f, 1f) * plotW, padY + (1f - yf) * plotH)
                }

                fun mapPt(pt: VolumeCurvePoint): Offset {
                    val xf = (pt.stepIndex.toFloat() / effectiveCurveMax.toFloat()).coerceIn(0f, 1f)
                    return mapFractionDb(xf, pt.attenuationDb)
                }

                // Grid lines (-60, -40, -20, 0 dB)
                listOf(-60f, -40f, -20f, 0f).forEach { db ->
                    val y = padY + (1f - ((db - minDb) / (maxDb - minDb))) * plotH
                    drawLine(gridColor, Offset(padX, y), Offset(padX + plotW, y), strokeWidth = 1.dp.toPx())
                }

                // Live discrete step-quantization staircase along the active curve
                val stepCount = animatedSteps.roundToInt().coerceIn(5, 80)
                val stepLineColor = if (isPatchedActive) accent.copy(alpha = 0.42f) else stockColor.copy(alpha = 0.45f)
                val stepTickColor = if (isPatchedActive) accent.copy(alpha = 0.85f) else stockColor.copy(alpha = 0.75f)
                stepPath.reset()
                var prevOffset: Offset? = null
                for (k in 0..stepCount) {
                    val xf = k.toFloat() / stepCount.toFloat()
                    val db = InfographicMath.interpolateVolumeDb(activeCurve, xf)
                    val cur = mapFractionDb(xf, db)
                    if (prevOffset == null) {
                        stepPath.moveTo(cur.x, cur.y)
                    } else {
                        // Horizontal hold then vertical step up (shows real discrete volume detents)
                        stepPath.lineTo(cur.x, prevOffset.y)
                        stepPath.lineTo(cur.x, cur.y)
                    }
                    prevOffset = cur
                }
                drawPath(
                    path = stepPath,
                    color = stepLineColor,
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                )

                // Stock curve (dashed)
                if (!isPatchedActive || showStockCurve) {
                    stockPath.reset()
                    sortedStock.forEachIndexed { i, pt ->
                        val p = mapPt(pt)
                        if (i == 0) stockPath.moveTo(p.x, p.y) else stockPath.lineTo(p.x, p.y)
                    }
                    drawPath(
                        path = stockPath,
                        color = stockColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = stockDash,
                            cap = StrokeCap.Round,
                        ),
                    )
                }

                // Patched curve (solid + soft gradient with spring reveal)
                if (patchReveal > 0.02f && sortedPatched.size >= 2) {
                    pPath.reset()
                    fillPath.reset()
                    sortedPatched.forEachIndexed { i, pt ->
                        val p = mapPt(pt)
                        if (i == 0) {
                            pPath.moveTo(p.x, p.y)
                            fillPath.moveTo(p.x, padY + plotH)
                            fillPath.lineTo(p.x, p.y)
                        } else {
                            pPath.lineTo(p.x, p.y)
                            fillPath.lineTo(p.x, p.y)
                        }
                        if (i == sortedPatched.lastIndex) {
                            fillPath.lineTo(p.x, padY + plotH)
                            fillPath.close()
                        }
                    }
                    drawPath(path = fillPath, brush = patchFillBrush, alpha = patchReveal)
                    drawPath(
                        path = pPath,
                        color = accent.copy(alpha = patchReveal),
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // Discrete step dots along the active curve so dragging the slider visibly updates density
                val dotRadius = if (stepCount > 40) 1.7.dp.toPx() else 2.2.dp.toPx()
                for (k in 0..stepCount) {
                    val xf = k.toFloat() / stepCount.toFloat()
                    val db = InfographicMath.interpolateVolumeDb(activeCurve, xf)
                    drawCircle(
                        color = stepTickColor,
                        radius = dotRadius,
                        center = mapFractionDb(xf, db),
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("0", style = MaterialTheme.typography.labelSmall.tabularMono(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = stringResource(
                        R.string.chart_volume_db_per_step,
                        formatDbShort(minCurveDb),
                        formatDbShort(maxCurveDb),
                        String.format(Locale.US, "%.1f", avgDbPerStep),
                    ),
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = if (isPatchedActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = activeSteps.toString(),
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Infographic Suite #3B: Real 2nd-order Butterworth High-Pass Filter log-Hz frequency response
 * comparing Stock 25 Hz cutoff vs Patched 4 Hz sub-bass extension.
 */
@Composable
fun HpfResponseChart(
    is4HzActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val curve25 = remember { InfographicMath.generateHpfCurve(cutoffHz = 25f, samples = 48) }
    val curve4 = remember { InfographicMath.generateHpfCurve(cutoffHz = 4f, samples = 48) }

    val accent = MaterialTheme.colorScheme.primary
    val warnColor = LocalStatusPalette.current.warn
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.chart_hpf_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (is4HzActive) "4 Hz (-3 dB)" else "25 Hz (-3 dB)",
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = if (is4HzActive) accent else warnColor,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            val path25 = remember { Path() }
            val path4 = remember { Path() }
            val fill4 = remember { Path() }
            val hpfDash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 7f)) }
            val hpfFillBrush = remember(accent) {
                Brush.verticalGradient(listOf(accent.copy(alpha = 0.25f), Color.Transparent))
            }
            val showStockCurve = LocalShowStockCurve.current
            val activeMorph by animateFloatAsState(
                targetValue = if (is4HzActive) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                label = "hpfMorph",
            )

            Canvas(modifier = Modifier.fillMaxWidth().height(112.dp)) {
                val padX = 10.dp.toPx()
                val padY = 10.dp.toPx()
                val plotW = (size.width - padX * 2).coerceAtLeast(1f)
                val plotH = (size.height - padY * 2).coerceAtLeast(1f)
                val lnMin = ln(2f)
                val lnMax = ln(200f)

                fun mapPoint(freqHz: Float, db: Float): Offset {
                    val xf = ((ln(freqHz) - lnMin) / (lnMax - lnMin)).coerceIn(0f, 1f)
                    val yf = ((db + 24f) / 24f).coerceIn(0f, 1f)
                    return Offset(padX + xf * plotW, padY + (1f - yf) * plotH)
                }

                // Grid lines: 0, -3, -12, -24 dB
                listOf(0f, -3f, -12f, -24f).forEach { db ->
                    val y = padY + (1f - ((db + 24f) / 24f)) * plotH
                    drawLine(
                        color = if (db == -3f) accent.copy(alpha = 0.35f) else gridColor,
                        start = Offset(padX, y),
                        end = Offset(padX + plotW, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                // Stock 25 Hz curve
                if (!is4HzActive || showStockCurve) {
                    path25.reset()
                    curve25.forEachIndexed { idx, (f, db) ->
                        val p = mapPoint(f, db)
                        if (idx == 0) path25.moveTo(p.x, p.y) else path25.lineTo(p.x, p.y)
                    }
                    drawPath(
                        path = path25,
                        color = warnColor.copy(alpha = 1f - 0.45f * activeMorph),
                        style = Stroke(
                            width = (2.6f - 0.6f * activeMorph).dp.toPx(),
                            pathEffect = if (is4HzActive) hpfDash else null,
                            cap = StrokeCap.Round,
                        ),
                    )
                }

                // Patched 4 Hz curve
                path4.reset()
                fill4.reset()
                curve4.forEachIndexed { idx, (f, db) ->
                    val p = mapPoint(f, db)
                    if (idx == 0) {
                        path4.moveTo(p.x, p.y)
                        fill4.moveTo(p.x, padY + plotH)
                        fill4.lineTo(p.x, p.y)
                    } else {
                        path4.lineTo(p.x, p.y)
                        fill4.lineTo(p.x, p.y)
                    }
                    if (idx == curve4.lastIndex) {
                        fill4.lineTo(p.x, padY + plotH)
                        fill4.close()
                    }
                }
                if (activeMorph > 0.02f) {
                    drawPath(path = fill4, brush = hpfFillBrush, alpha = activeMorph)
                }
                drawPath(
                    path = path4,
                    color = accent.copy(alpha = 0.45f + 0.55f * activeMorph),
                    style = Stroke(width = (1.8f + 1.0f * activeMorph).dp.toPx(), cap = StrokeCap.Round),
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("2 Hz", "4 Hz", "25 Hz", "100 Hz", "200 Hz").forEach { lbl ->
                    Text(lbl, style = MaterialTheme.typography.labelSmall.tabularMono(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Infographic Suite #3C: Bit-Depth Theoretical Dynamic Range & DRC Headroom meter.
 */
@Composable
fun BitDepthDrcChart(
    selectedBitDepth: BitDepthOption,
    drcDisabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val (bitsLabel, drDb, fillFrac) = when (selectedBitDepth) {
        BitDepthOption.BIT_16 -> Triple("16-bit PCM", 96, 0.50f)
        BitDepthOption.BIT_24 -> Triple("24-bit PCM", 144, 0.78f)
        BitDepthOption.BIT_32 -> Triple("32-bit PCM", 192, 0.94f)
        BitDepthOption.FLOAT -> Triple("32-bit Float", 192, 1.0f)
        BitDepthOption.STOCK -> Triple(stringResource(R.string.option_stock), 96, 0.50f)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.chart_dynamic_range_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$bitsLabel · ~$drDb dB",
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            val animatedFill by animateFloatAsState(
                targetValue = fillFrac,
                animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
                label = "bitDepthFill",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFill.coerceIn(0.05f, 1f))
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(MaterialTheme.colorScheme.primary, palette.ok),
                            ),
                        ),
                )
            }
            Text(
                text = if (drcDisabled) stringResource(R.string.chart_drc_bypassed_hint)
                else stringResource(R.string.chart_drc_stock_hint),
                style = MaterialTheme.typography.bodySmall,
                color = if (drcDisabled) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
