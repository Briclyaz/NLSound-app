package com.nlsound.app.ui.infographics

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daxtune.core.model.ComplexEqEditMode
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.PeqFilter
import com.daxtune.core.model.PeqFilterType
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.theme.tabularMono
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Infographic Suite #4B: Interactive 77-bin Hybrid-QMF Complex Equalizer / 10-band PEQ canvas.
 * Supports draggable numbered PEQ nodes, freehand 77-bin sculpting, phase overlay, and OEM curve.
 */
@Composable
fun ComplexEqEditorCanvas(
    leftDb: List<Float>,
    rightDb: List<Float>,
    leftPhaseDeg: List<Float>,
    rightPhaseDeg: List<Float>,
    oemLeftDb: List<Float>,
    mode: ComplexEqEditMode,
    filters: List<PeqFilter>,
    selectedFilterId: Long?,
    enabled: Boolean,
    isLocked: Boolean = false,
    showPhase: Boolean,
    onSelectFilter: (Long) -> Unit,
    onDragFilter: (id: Long, freqHz: Float, gainDb: Float, isFinal: Boolean) -> Unit,
    onDrawStroke: (binIndices: IntArray, targetDbs: FloatArray, isFinal: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    val density = LocalDensity.current

    val minFreq = 20.0
    val maxFreq = 20000.0
    val minLog = ln(minFreq)
    val maxLog = ln(maxFreq)
    val logSpan = maxLog - minLog

    val maxAbsCurve = remember(leftDb, rightDb, filters, mode) {
        var m = 6f
        for (v in leftDb) m = maxOf(m, abs(v))
        for (v in rightDb) m = maxOf(m, abs(v))
        if (mode == ComplexEqEditMode.PARAMETRIC) {
            for (f in filters) if (f.enabled) m = maxOf(m, abs(f.gainDb))
        }
        when {
            m <= 11.5f -> 12f
            m <= 17.5f -> 18f
            else -> 24f
        }
    }

    val activeAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.42f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f),
        label = "ceqEditorAlpha",
    )

    val currentMode by rememberUpdatedState(mode)
    val currentFilters by rememberUpdatedState(filters)
    val currentSelectedId by rememberUpdatedState(selectedFilterId)
    val currentLocked by rememberUpdatedState(isLocked)
    val currentAxisBound by rememberUpdatedState(maxAbsCurve)
    val currentOnSelect by rememberUpdatedState(onSelectFilter)
    val currentOnDragFilter by rememberUpdatedState(onDragFilter)
    val currentOnDrawStroke by rememberUpdatedState(onDrawStroke)

    var touchHudText by remember { mutableStateOf<String?>(null) }
    var cursorXFrac by remember { mutableStateOf<Float?>(null) }

    val leftColor = MaterialTheme.colorScheme.primary
    val rightColor = MaterialTheme.colorScheme.tertiary
    val filterPreviewColor = MaterialTheme.colorScheme.secondary
    val phaseColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f * activeAlpha)
    val oemColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.48f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
    val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh

    val padTopPx = with(density) { 14.dp.toPx() }
    val padBottomPx = with(density) { 20.dp.toPx() }
    val nodeHitRadiusPx = with(density) { 28.dp.toPx() }
    val labelTextPx = with(density) { 9.5.sp.toPx() }
    val nodeTextPx = with(density) { 10.sp.toPx() }

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) }
    val oemDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) }
    val phaseDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 5f)) }
    val freqTicks = remember {
        listOf(50f to "50", 100f to "100", 200f to "200", 500f to "500", 1000f to "1k", 2000f to "2k", 5000f to "5k", 10000f to "10k")
    }

    val labelPaint = remember(onSurface, labelTextPx) {
        Paint().apply {
            isAntiAlias = true
            color = onSurface.copy(alpha = 0.62f).toArgb()
            textSize = labelTextPx
            typeface = Typeface.MONOSPACE
        }
    }
    val nodePaint = remember(onPrimary, nodeTextPx) {
        Paint().apply {
            isAntiAlias = true
            color = onPrimary.toArgb()
            textSize = nodeTextPx
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
    }

    val channelsDiffer = remember(leftDb, rightDb) {
        leftDb.size == rightDb.size && leftDb.indices.any { abs(leftDb[it] - rightDb[it]) > 0.15f }
    }

    val selectedFilter = remember(filters, selectedFilterId) { filters.firstOrNull { it.id == selectedFilterId } }
    val selectedFilterCurve = remember(selectedFilter, mode) {
        if (mode != ComplexEqEditMode.PARAMETRIC || selectedFilter == null || !selectedFilter.enabled) {
            emptyList()
        } else {
            val samples = 72
            List(samples) { i ->
                val frac = i.toDouble() / (samples - 1)
                val fHz = exp(minLog + frac * logSpan)
                frac.toFloat() to ComplexEqEngine.evalFilterMagnitudeDb(selectedFilter, fHz)
            }
        }
    }

    fun freqToFrac(freqHz: Float): Float =
        ((ln(freqHz.toDouble().coerceIn(minFreq, maxFreq)) - minLog) / logSpan).toFloat().coerceIn(0f, 1f)

    fun fracToFreq(frac: Float): Float =
        exp(minLog + frac.coerceIn(0f, 1f) * logSpan).toFloat().coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ)

    fun formatFreqShort(hz: Float): String = if (hz >= 1000f) {
        "${"%.1f".format(Locale.US, hz / 1000f)} kHz"
    } else {
        "${hz.roundToInt()} Hz"
    }

    val binXFracs = remember { FloatArray(ComplexEqEngine.BIN_COUNT) { idx -> freqToFrac(ComplexEqEngine.QMF_FREQS_HZ[idx]) } }

    Surface(
        modifier = modifier.fillMaxWidth().height(220.dp),
        shape = RoundedCornerShape(22.dp),
        color = surfaceBg,
        border = BorderStroke(1.5.dp, leftColor.copy(alpha = if (isLocked) 0.25f else 0.55f)),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val reusableLinePath = remember { Path() }
        val reusableFilterPath = remember { Path() }
        val reusableFillPath = remember { Path() }
        val reusableLeftPath = remember { Path() }
        val reusableLeftFillPath = remember { Path() }

        Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val plotW = size.width.toFloat().coerceAtLeast(1f)
                            val plotH = (size.height.toFloat() - padTopPx - padBottomPx).coerceAtLeast(1f)
                            val axis = currentAxisBound

                            fun xToFrac(px: Float): Float = (px / plotW).coerceIn(0f, 1f)
                            fun yToDb(py: Float): Float {
                                val norm = ((py - padTopPx) / plotH).coerceIn(0f, 1f)
                                return ((1f - 2f * norm) * axis).coerceIn(ComplexEqEngine.MIN_GAIN_DB, ComplexEqEngine.MAX_GAIN_DB)
                            }
                            fun fracToX(f: Float): Float = f * plotW
                            fun dbToY(db: Float): Float = padTopPx + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH

                            if (currentMode == ComplexEqEditMode.PARAMETRIC) {
                                var hitFilter: PeqFilter? = null
                                var bestDist = nodeHitRadiusPx
                                for (f in currentFilters) {
                                    val nx = fracToX(freqToFrac(f.freqHz))
                                    val ny = dbToY(if (f.type == PeqFilterType.HIGH_PASS || f.type == PeqFilterType.LOW_PASS) 0f else f.gainDb)
                                    val d = hypot(down.position.x - nx, down.position.y - ny)
                                    if (d < bestDist) {
                                        bestDist = d
                                        hitFilter = f
                                    }
                                }
                                if (hitFilter != null) {
                                    val dragId = hitFilter.id
                                    if (currentSelectedId != dragId) currentOnSelect(dragId)
                                    if (currentLocked) return@awaitEachGesture
                                    down.consume()
                                    haptics.tick()
                                    var lastFreq = hitFilter.freqHz
                                    var lastGain = hitFilter.gainDb

                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        val xFrac = xToFrac(ch.position.x)
                                        val newFreq = fracToFreq(xFrac)
                                        val rawDb = yToDb(ch.position.y)
                                        val snappedDb = if (abs(rawDb) < 0.35f) 0f else (rawDb * 10f).roundToInt() / 10f
                                        lastFreq = newFreq
                                        lastGain = snappedDb
                                        cursorXFrac = xFrac
                                        touchHudText = "${formatFreqShort(newFreq)} · ${"%+.1f".format(Locale.US, snappedDb)} dB"
                                        if (ch.changedToUpIgnoreConsumed()) {
                                            ch.consume()
                                            currentOnDragFilter(dragId, lastFreq, lastGain, true)
                                            break
                                        }
                                        if (ch.position != ch.previousPosition) {
                                            ch.consume()
                                            currentOnDragFilter(dragId, lastFreq, lastGain, false)
                                        }
                                    }
                                    touchHudText = null
                                    cursorXFrac = null
                                }
                            } else {
                                if (currentLocked) return@awaitEachGesture
                                down.consume()
                                haptics.tick()

                                fun xFracToNearestBin(xf: Float): Int {
                                    var bestIdx = 0
                                    var bestDiff = Float.MAX_VALUE
                                    for (i in 0 until ComplexEqEngine.BIN_COUNT) {
                                        val d = abs(binXFracs[i] - xf)
                                        if (d < bestDiff) {
                                            bestDiff = d
                                            bestIdx = i
                                        }
                                    }
                                    return bestIdx
                                }

                                fun emitRange(f0: Float, d0: Float, f1: Float, d1: Float, isFinal: Boolean) {
                                    val minXf = minOf(f0, f1)
                                    val maxXf = maxOf(f0, f1)
                                    val idxs = ArrayList<Int>(16)
                                    val dbs = ArrayList<Float>(16)
                                    val spanXf = maxXf - minXf
                                    for (i in 0 until ComplexEqEngine.BIN_COUNT) {
                                        val bx = binXFracs[i]
                                        if (bx in minXf..maxXf) {
                                            val t = if (spanXf < 1e-4f) 1f else ((bx - f0) / (f1 - f0)).coerceIn(0f, 1f)
                                            idxs.add(i)
                                            dbs.add(((d0 + (d1 - d0) * t) * 10f).roundToInt() / 10f)
                                        }
                                    }
                                    if (minXf <= binXFracs[0]) {
                                        val dEdge = (d1 * 10f).roundToInt() / 10f
                                        if (!idxs.contains(0)) { idxs.add(0); dbs.add(dEdge) }
                                        if (!idxs.contains(1)) { idxs.add(1); dbs.add(dEdge) }
                                    }
                                    if (idxs.isEmpty()) {
                                        idxs.add(xFracToNearestBin(f1))
                                        dbs.add((d1 * 10f).roundToInt() / 10f)
                                    }
                                    currentOnDrawStroke(idxs.toIntArray(), dbs.toFloatArray(), isFinal)
                                }

                                var prevXf = xToFrac(down.position.x)
                                var prevDb = yToDb(down.position.y)
                                cursorXFrac = prevXf
                                touchHudText = "${formatFreqShort(fracToFreq(prevXf))} · ${"%+.1f".format(Locale.US, prevDb)} dB"
                                emitRange(prevXf, prevDb, prevXf, prevDb, false)

                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    val curXf = xToFrac(ch.position.x)
                                    val rawDb = yToDb(ch.position.y)
                                    val curDb = if (abs(rawDb) < 0.3f) 0f else rawDb
                                    cursorXFrac = curXf
                                    touchHudText = "${formatFreqShort(fracToFreq(curXf))} · ${"%+.1f".format(Locale.US, curDb)} dB"
                                    if (ch.changedToUpIgnoreConsumed()) {
                                        ch.consume()
                                        emitRange(prevXf, prevDb, curXf, curDb, true)
                                        break
                                    }
                                    if (ch.position != ch.previousPosition) {
                                        ch.consume()
                                        emitRange(prevXf, prevDb, curXf, curDb, false)
                                        prevXf = curXf
                                        prevDb = curDb
                                    }
                                }
                                touchHudText = null
                                cursorXFrac = null
                            }
                        }
                    },
            ) {
                val plotW = size.width.coerceAtLeast(1f)
                val plotH = (size.height - padTopPx - padBottomPx).coerceAtLeast(1f)
                val axis = maxAbsCurve

                fun fracToX(f: Float): Float = f * plotW
                fun dbToY(db: Float): Float = padTopPx + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH
                fun phaseToY(deg: Float): Float = padTopPx + ((180f - deg.coerceIn(-180f, 180f)) / 360f) * plotH
                val zeroY = dbToY(0f)

                for (db in listOf(axis, axis / 2f, 0f, -axis / 2f, -axis)) {
                    val y = dbToY(db)
                    val isZero = abs(db) < 0.01f
                    drawLine(
                        color = if (isZero) zeroColor else gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = if (isZero) 1.5.dp.toPx() else 0.8.dp.toPx(),
                        pathEffect = if (isZero) null else gridDash,
                    )
                    val lbl = when {
                        isZero -> "0"
                        db > 0 -> "+${db.roundToInt()}"
                        else -> "${db.roundToInt()}"
                    }
                    drawContext.canvas.nativeCanvas.drawText(lbl, 6.dp.toPx(), y - 3.dp.toPx(), labelPaint)
                }

                for ((hz, lbl) in freqTicks) {
                    val x = fracToX(freqToFrac(hz))
                    drawLine(gridColor, Offset(x, padTopPx), Offset(x, padTopPx + plotH), strokeWidth = 0.8.dp.toPx())
                    drawContext.canvas.nativeCanvas.drawText(
                        lbl,
                        (x - labelPaint.measureText(lbl) * 0.5f).coerceIn(4.dp.toPx(), size.width - 20.dp.toPx()),
                        size.height - 5.dp.toPx(),
                        labelPaint,
                    )
                }

                fun build77PathInto(target: Path, values: List<Float>, mapY: (Float) -> Float): Path {
                    target.reset()
                    if (values.isEmpty()) return target
                    target.moveTo(0f, mapY(values[0]))
                    for (i in values.indices) target.lineTo(fracToX(binXFracs[i]), mapY(values[i]))
                    target.lineTo(size.width, mapY(values.last()))
                    return target
                }

                if (oemLeftDb.size == ComplexEqEngine.BIN_COUNT && oemLeftDb.any { abs(it) > 0.15f }) {
                    drawPath(
                        path = build77PathInto(reusableLinePath, oemLeftDb, ::dbToY),
                        color = oemColor,
                        style = Stroke(width = 1.4.dp.toPx(), pathEffect = oemDash, cap = StrokeCap.Round),
                    )
                }

                if (selectedFilterCurve.size >= 2) {
                    reusableFilterPath.reset()
                    reusableFillPath.reset()
                    selectedFilterCurve.forEachIndexed { idx, (xf, db) ->
                        val x = fracToX(xf)
                        val y = dbToY(db)
                        if (idx == 0) {
                            reusableFilterPath.moveTo(x, y)
                            reusableFillPath.moveTo(x, zeroY)
                            reusableFillPath.lineTo(x, y)
                        } else {
                            reusableFilterPath.lineTo(x, y)
                            reusableFillPath.lineTo(x, y)
                        }
                    }
                    reusableFillPath.lineTo(fracToX(selectedFilterCurve.last().first), zeroY)
                    reusableFillPath.close()
                    drawPath(reusableFillPath, color = filterPreviewColor.copy(alpha = 0.14f * activeAlpha))
                    drawPath(reusableFilterPath, color = filterPreviewColor.copy(alpha = 0.65f * activeAlpha), style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round))
                }

                if (showPhase && leftPhaseDeg.size == ComplexEqEngine.BIN_COUNT) {
                    drawPath(build77PathInto(reusableLinePath, leftPhaseDeg, ::phaseToY), color = phaseColor, style = Stroke(width = 1.3.dp.toPx(), pathEffect = phaseDash, cap = StrokeCap.Round))
                    if (rightPhaseDeg.size == ComplexEqEngine.BIN_COUNT && leftPhaseDeg.indices.any { abs(leftPhaseDeg[it] - rightPhaseDeg[it]) > 1.5f }) {
                        drawPath(build77PathInto(reusableLinePath, rightPhaseDeg, ::phaseToY), color = rightColor.copy(alpha = 0.55f * activeAlpha), style = Stroke(width = 1.2.dp.toPx(), pathEffect = phaseDash, cap = StrokeCap.Round))
                    }
                }

                if (leftDb.size >= 2) {
                    val pathL = build77PathInto(reusableLeftPath, leftDb, ::dbToY)
                    reusableLeftFillPath.reset()
                    reusableLeftFillPath.addPath(pathL)
                    reusableLeftFillPath.lineTo(size.width, zeroY)
                    reusableLeftFillPath.lineTo(0f, zeroY)
                    reusableLeftFillPath.close()
                    drawPath(
                        path = reusableLeftFillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(leftColor.copy(alpha = 0.22f * activeAlpha), leftColor.copy(alpha = 0.03f * activeAlpha)),
                            startY = padTopPx,
                            endY = padTopPx + plotH,
                        ),
                    )
                    drawPath(pathL, color = leftColor.copy(alpha = activeAlpha), style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }

                if (channelsDiffer && rightDb.size >= 2) {
                    drawPath(build77PathInto(reusableLinePath, rightDb, ::dbToY), color = rightColor.copy(alpha = activeAlpha), style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }

                cursorXFrac?.let { cx ->
                    val x = fracToX(cx)
                    drawLine(leftColor.copy(alpha = 0.45f), Offset(x, padTopPx), Offset(x, padTopPx + plotH), strokeWidth = 1.dp.toPx())
                }

                if (mode == ComplexEqEditMode.PARAMETRIC) {
                    filters.forEachIndexed { idx, f ->
                        val isSel = f.id == selectedFilterId
                        val radius = (if (isSel) 11.5.dp else 9.dp).toPx()
                        val nx = fracToX(freqToFrac(f.freqHz)).coerceIn(radius + 2f, size.width - radius - 2f)
                        val ny = dbToY(if (f.type == PeqFilterType.HIGH_PASS || f.type == PeqFilterType.LOW_PASS) 0f else f.gainDb)
                            .coerceIn(padTopPx + radius, padTopPx + plotH - radius)
                        val nodeColor = when {
                            !f.enabled -> onSurface.copy(alpha = 0.32f)
                            isSel -> leftColor
                            else -> leftColor.copy(alpha = 0.78f * activeAlpha)
                        }
                        if (isSel) drawCircle(leftColor.copy(alpha = 0.24f), radius = radius + 5.dp.toPx(), center = Offset(nx, ny))
                        drawCircle(nodeColor, radius = radius, center = Offset(nx, ny))
                        drawCircle(surfaceBg, radius = radius, center = Offset(nx, ny), style = Stroke(width = 1.5.dp.toPx()))
                        drawContext.canvas.nativeCanvas.drawText("${idx + 1}", nx, ny + nodeTextPx * 0.36f, nodePaint)
                    }
                }
            }

            touchHudText?.let { hud ->
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 10.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = surfaceContainerHigh.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, leftColor.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = hud,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface,
                    )
                }
            }
        }
    }
}
