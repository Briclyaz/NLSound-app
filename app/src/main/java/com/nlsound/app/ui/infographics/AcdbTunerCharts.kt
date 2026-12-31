package com.nlsound.app.ui.infographics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nlsound.app.R
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.tuner.AcdbDynamicsChartModel
import com.nlsound.core.audio.acdb.tuner.AcdbEqChartModel
import com.nlsound.core.audio.acdb.tuner.AcdbMbdrcBandsChartModel
import com.nlsound.core.audio.acdb.tuner.AcdbSpeakerProtChartModel
import com.nlsound.core.audio.acdb.tuner.AcdbTunerCurveMath
import com.nlsound.core.audio.acdb.tuner.AcdbVolumeStepsChartModel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt

private const val DYN_MIN_DB = -90f
private const val DYN_MAX_DB = 0f
private const val MAKEUP_MIN_DB = -12f
private const val MAKEUP_MAX_DB = 12f
private const val EQ_GAIN_MIN_DB = -18f
private const val EQ_GAIN_MAX_DB = 18f

private val LOG_MIN_FREQ = ln(AcdbTunerCurveMath.MIN_FREQ_HZ)
private val LOG_MAX_FREQ = ln(AcdbTunerCurveMath.MAX_FREQ_HZ)
private val LOG_SPAN_FREQ = LOG_MAX_FREQ - LOG_MIN_FREQ

private fun freqHzToFrac(hz: Double): Float =
    ((ln(hz.coerceIn(AcdbTunerCurveMath.MIN_FREQ_HZ, AcdbTunerCurveMath.MAX_FREQ_HZ)) - LOG_MIN_FREQ) / LOG_SPAN_FREQ)
        .toFloat()
        .coerceIn(0f, 1f)

private fun fracToFreqHz(frac: Float): Double =
    exp(LOG_MIN_FREQ + frac.coerceIn(0f, 1f).toDouble() * LOG_SPAN_FREQ)

// ============================================================================
// Chart 1: Dynamics & Limiter Transfer Curve (Input dBFS -> Output dBFS)
// ============================================================================

@Composable
fun AcdbDynamicsTransferChart(
    model: AcdbDynamicsChartModel,
    isLimiterBypassed: Boolean,
    hasBandControls: Boolean,
    onLimiterThresholdChange: (Double) -> Unit,
    onBandThresholdAndMakeupChange: (thresholdDbfs: Double, makeupDb: Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberDaxChartColors()
    val showStockCurve = LocalShowStockCurve.current
    val axisStyle = rememberChartAxisLabelStyle()
    val density = LocalDensity.current
    val insets = with(density) { daxPlotInsetsPx() }
    val textMeasurer = rememberTextMeasurer()
    val haptics = rememberAppHaptics()

    val latestModel by rememberUpdatedState(model)
    val latestLimBypass by rememberUpdatedState(isLimiterBypassed)
    val latestHasBand by rememberUpdatedState(hasBandControls)
    val latestOnLim by rememberUpdatedState(onLimiterThresholdChange)
    val latestOnBand by rememberUpdatedState(onBandThresholdAndMakeupChange)
    val latestHaptics by rememberUpdatedState(haptics)

    // 0 = none, 1 = limiter ceiling, 2 = band threshold/makeup knee
    var dragTarget by remember { mutableIntStateOf(0) }
    var hudOverride by remember { mutableStateOf<String?>(null) }

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val stockDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
    val limiterDash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f) }

    val ticks = remember { listOf(-90, -60, -30, 0) }
    val tickLayouts = remember(textMeasurer, axisStyle) {
        ticks.map { db -> db to textMeasurer.measure("$db", axisStyle) }
    }

    val stockPath = remember { Path() }
    val activePath = remember { Path() }
    val fillPath = remember { Path() }
    val hitRadiusPx = with(density) { 30.dp.toPx() }

    DaxChartSurface(
        isLocked = false,
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val plotLeft = insets.left
                            val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                            val plotTop = insets.top
                            val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                            val plotW = plotRight - plotLeft
                            val plotH = plotBottom - plotTop

                            fun dbToX(db: Float): Float =
                                plotLeft + ((db.coerceIn(DYN_MIN_DB, DYN_MAX_DB) - DYN_MIN_DB) / (DYN_MAX_DB - DYN_MIN_DB)) * plotW

                            fun dbToY(db: Float): Float =
                                plotBottom - ((db.coerceIn(DYN_MIN_DB, DYN_MAX_DB) - DYN_MIN_DB) / (DYN_MAX_DB - DYN_MIN_DB)) * plotH

                            fun xToDb(x: Float): Float =
                                DYN_MIN_DB + ((x - plotLeft) / plotW).coerceIn(0f, 1f) * (DYN_MAX_DB - DYN_MIN_DB)

                            fun yToDb(y: Float): Float =
                                DYN_MIN_DB + ((plotBottom - y) / plotH).coerceIn(0f, 1f) * (DYN_MAX_DB - DYN_MIN_DB)

                            val m = latestModel
                            val limY = dbToY(m.activeLimiterDbfs.toFloat())
                            val limHandle = Offset(plotRight - 14f, limY)
                            val bandX = dbToX(m.activeBandThresholdDbfs.toFloat())
                            val bandY = dbToY((m.activeBandThresholdDbfs + m.activeBandMakeupDb).toFloat())
                            val bandHandle = Offset(bandX, bandY)

                            val distLim = if (!latestLimBypass && m.activeLimiterEnabled) {
                                hypot(down.position.x - limHandle.x, down.position.y - limHandle.y)
                            } else {
                                Float.MAX_VALUE
                            }
                            val distBand = if (latestHasBand) {
                                hypot(down.position.x - bandHandle.x, down.position.y - bandHandle.y)
                            } else {
                                Float.MAX_VALUE
                            }

                            val chosen = when {
                                distLim <= hitRadiusPx && distLim <= distBand -> 1
                                distBand <= hitRadiusPx -> 2
                                !latestLimBypass && m.activeLimiterEnabled &&
                                    abs(down.position.y - limY) <= hitRadiusPx * 0.65f &&
                                    down.position.x in plotLeft..plotRight -> 1
                                else -> 0
                            }
                            if (chosen == 0) return@awaitEachGesture

                            down.consume()
                            dragTarget = chosen
                            latestHaptics.tick()
                            var lastEmittedLim = (m.activeLimiterDbfs * 2.0).roundToInt()
                            var lastEmittedThr = m.activeBandThresholdDbfs.roundToInt()
                            var lastEmittedMakeup = (m.activeBandMakeupDb * 2.0).roundToInt()

                            try {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (ch.changedToUpIgnoreConsumed()) {
                                        ch.consume()
                                        break
                                    }
                                    if (ch.position != ch.previousPosition) {
                                        ch.consume()
                                        if (chosen == 1) {
                                            val rawDb = yToDb(ch.position.y).coerceIn(-24f, 0f)
                                            val halfStep = (rawDb * 2f).roundToInt()
                                            val snapped = halfStep / 2.0
                                            hudOverride = "Lim ${formatDbValue(snapped.toFloat(), signed = false)} dBFS"
                                            if (halfStep != lastEmittedLim) {
                                                lastEmittedLim = halfStep
                                                latestHaptics.tick()
                                                latestOnLim(snapped)
                                            }
                                        } else {
                                            val thrDb = xToDb(ch.position.x).coerceIn(-60f, 0f).roundToInt().toDouble()
                                            val targetOutDb = yToDb(ch.position.y)
                                            val makeupRaw = (targetOutDb - thrDb.toFloat()).coerceIn(MAKEUP_MIN_DB, MAKEUP_MAX_DB)
                                            val makeupHalf = (makeupRaw * 2f).roundToInt()
                                            val makeupSnapped = makeupHalf / 2.0
                                            hudOverride = "Thr ${thrDb.toInt()} dBFS · ${formatSignedDbValue(makeupSnapped.toFloat())} dB"
                                            if (thrDb.toInt() != lastEmittedThr || makeupHalf != lastEmittedMakeup) {
                                                lastEmittedThr = thrDb.toInt()
                                                lastEmittedMakeup = makeupHalf
                                                latestHaptics.tick()
                                                latestOnBand(thrDb, makeupSnapped)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                dragTarget = 0
                                hudOverride = null
                            }
                        }
                    },
            ) {
                val plotLeft = insets.left
                val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                val plotTop = insets.top
                val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                val plotW = plotRight - plotLeft
                val plotH = plotBottom - plotTop

                fun dbToX(db: Float): Float =
                    plotLeft + ((db.coerceIn(DYN_MIN_DB, DYN_MAX_DB) - DYN_MIN_DB) / (DYN_MAX_DB - DYN_MIN_DB)) * plotW

                fun dbToY(db: Float): Float =
                    plotBottom - ((db.coerceIn(DYN_MIN_DB, DYN_MAX_DB) - DYN_MIN_DB) / (DYN_MAX_DB - DYN_MIN_DB)) * plotH

                clipRect(plotLeft, plotTop, plotRight, plotBottom) {
                    // Grid lines
                    for ((db, _) in tickLayouts) {
                        val x = dbToX(db.toFloat())
                        val y = dbToY(db.toFloat())
                        val isZero = db == 0
                        drawLine(
                            color = if (isZero) colors.zeroAxisColor else colors.outlineVariant.copy(alpha = 0.25f),
                            start = Offset(plotLeft, y),
                            end = Offset(plotRight, y),
                            strokeWidth = if (isZero) 1.2.dp.toPx() else 0.8.dp.toPx(),
                            pathEffect = if (isZero) null else gridDash,
                        )
                        drawLine(
                            color = colors.outlineVariant.copy(alpha = 0.25f),
                            start = Offset(x, plotTop),
                            end = Offset(x, plotBottom),
                            strokeWidth = 0.8.dp.toPx(),
                            pathEffect = gridDash,
                        )
                    }

                    // 1:1 unity reference diagonal
                    drawLine(
                        color = colors.onSurfaceVariant.copy(alpha = 0.34f),
                        start = Offset(dbToX(DYN_MIN_DB), dbToY(DYN_MIN_DB)),
                        end = Offset(dbToX(DYN_MAX_DB), dbToY(DYN_MAX_DB)),
                        strokeWidth = 1.1.dp.toPx(),
                        pathEffect = gridDash,
                    )

                    // Stock reference curve (dashed)
                    if (showStockCurve) {
                        stockPath.rewind()
                        model.stockCurve.forEachIndexed { idx, pt ->
                            val x = dbToX(pt.inputDbfs.toFloat())
                            val y = dbToY(pt.outputDbfs.toFloat())
                            if (idx == 0) stockPath.moveTo(x, y) else stockPath.lineTo(x, y)
                        }
                        drawPath(
                            path = stockPath,
                            color = colors.onSurfaceVariant.copy(alpha = 0.58f),
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = stockDash,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }

                    // Active curve + fill toward unity diagonal
                    activePath.rewind()
                    fillPath.rewind()
                    model.activeCurve.forEachIndexed { idx, pt ->
                        val x = dbToX(pt.inputDbfs.toFloat())
                        val y = dbToY(pt.outputDbfs.toFloat())
                        if (idx == 0) {
                            activePath.moveTo(x, y)
                            fillPath.moveTo(x, y)
                        } else {
                            activePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    if (model.activeCurve.size >= 2) {
                        for (i in model.activeCurve.lastIndex downTo 0) {
                            val pt = model.activeCurve[i]
                            fillPath.lineTo(dbToX(pt.inputDbfs.toFloat()), dbToY(pt.inputDbfs.toFloat()))
                        }
                        fillPath.close()
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    colors.primary.copy(alpha = 0.22f),
                                    colors.primary.copy(alpha = 0.04f),
                                ),
                                startY = plotTop,
                                endY = plotBottom,
                            ),
                        )
                    }
                    drawPath(
                        path = activePath,
                        color = colors.primary,
                        style = Stroke(
                            width = 2.4.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    // Limiter ceiling line
                    if (model.activeLimiterEnabled && !isLimiterBypassed) {
                        val limY = dbToY(model.activeLimiterDbfs.toFloat())
                        drawLine(
                            color = colors.tertiary,
                            start = Offset(plotLeft, limY),
                            end = Offset(plotRight, limY),
                            strokeWidth = 1.6.dp.toPx(),
                            pathEffect = limiterDash,
                        )
                    }
                }

                // Interactive nodes outside clipRect
                if (hasBandControls) {
                    val bx = dbToX(model.activeBandThresholdDbfs.toFloat())
                    val by = dbToY((model.activeBandThresholdDbfs + model.activeBandMakeupDb).toFloat())
                    drawDaxChartNode(
                        center = Offset(bx, by),
                        fillColor = colors.primary,
                        surfaceBg = colors.chartBackground,
                        contentColor = colors.onPrimary,
                        radiusPx = 6.5.dp.toPx(),
                        isSelected = dragTarget == 2,
                        isDragging = dragTarget == 2,
                    )
                }
                if (model.activeLimiterEnabled && !isLimiterBypassed) {
                    val limY = dbToY(model.activeLimiterDbfs.toFloat())
                    drawDaxChartNode(
                        center = Offset(plotRight - 14f, limY),
                        fillColor = colors.tertiary,
                        surfaceBg = colors.chartBackground,
                        contentColor = colors.onTertiary,
                        radiusPx = 6.5.dp.toPx(),
                        isSelected = dragTarget == 1,
                        isDragging = dragTarget == 1,
                    )
                }

                // Axis labels
                for ((db, layout) in tickLayouts) {
                    val y = dbToY(db.toFloat())
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            (plotLeft - layout.size.width - 6.dp.toPx()).coerceAtLeast(2f),
                            (y - layout.size.height / 2f).coerceIn(plotTop - 2f, plotBottom - layout.size.height + 2f),
                        ),
                    )
                    val x = dbToX(db.toFloat())
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            (x - layout.size.width / 2f).coerceIn(plotLeft, plotRight - layout.size.width),
                            plotBottom + 6.dp.toPx(),
                        ),
                    )
                }
            }

            // Top-right HUD pill
            DaxChartHud(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding),
            ) {
                val activeHud = hudOverride
                if (activeHud != null) {
                    DaxChartHudDot(if (dragTarget == 1) colors.tertiary else colors.primary)
                    DaxChartHudText(activeHud, color = colors.onSurface)
                } else {
                    DaxChartHudDot(colors.primary)
                    val limLabel = if (!model.activeLimiterEnabled || isLimiterBypassed) {
                        stringResource(R.string.acdb_tuner_hud_limiter_off)
                    } else {
                        "Lim ${formatDbValue(model.activeLimiterDbfs.toFloat(), signed = false)} dBFS"
                    }
                    DaxChartHudText(limLabel, color = colors.onSurface)
                    if (hasBandControls) {
                        DaxChartHudDot(colors.onSurfaceVariant.copy(alpha = 0.55f))
                        DaxChartHudText(
                            String.format(Locale.US, "B%d %.1f:1", model.activeBandIndex + 1, model.activeBandRatio),
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// Chart 2: Multi-band MBDRC Crossovers & Sub-band Makeup Map (20 Hz .. 20 kHz)
// ============================================================================

@Composable
fun AcdbMbdrcBandsChart(
    model: AcdbMbdrcBandsChartModel,
    selectedBandIndex: Int,
    onSelectBand: (Int) -> Unit,
    onBandMakeupChange: (bandIndex: Int, makeupDb: Double) -> Unit,
    onCrossoverFreqChange: (xoverIndex: Int, freqHz: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberDaxChartColors()
    val showStockCurve = LocalShowStockCurve.current
    val axisStyle = rememberChartAxisLabelStyle()
    val density = LocalDensity.current
    val insets = with(density) { daxPlotInsetsPx() }
    val textMeasurer = rememberTextMeasurer()
    val haptics = rememberAppHaptics()

    val latestModel by rememberUpdatedState(model)
    val latestOnSelect by rememberUpdatedState(onSelectBand)
    val latestOnMakeup by rememberUpdatedState(onBandMakeupChange)
    val latestOnXover by rememberUpdatedState(onCrossoverFreqChange)
    val latestHaptics by rememberUpdatedState(haptics)

    var draggingBandIdx by remember { mutableIntStateOf(-1) }
    var draggingXoverIdx by remember { mutableIntStateOf(-1) }
    var hudOverride by remember { mutableStateOf<String?>(null) }

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val freqTicks = remember { listOf(20.0, 100.0, 500.0, 1000.0, 5000.0, 20000.0) }
    val freqTickLayouts = remember(textMeasurer, axisStyle) {
        freqTicks.map { hz ->
            hz to textMeasurer.measure(
                formatFrequencyValue(hz.toFloat(), decimals = 0, compact = true, trimWholeKhz = true, hzSuffix = false),
                axisStyle,
            )
        }
    }
    val dbTickLayouts = remember(textMeasurer, axisStyle) {
        listOf(12f, 0f, -12f).map { db ->
            db to textMeasurer.measure(formatDbValue(db, signed = db != 0f, decimals = 0), axisStyle)
        }
    }
    val dotScaleState = rememberCouiFaderDotScaleState(draggingBandIdx >= 0)
    val hitRadiusPx = with(density) { 24.dp.toPx() }
    val faderRadiusPx = with(density) { CouiChartFaderTokens.TrackWidth.toPx() / 2f }

    DaxChartSurface(
        isLocked = false,
        modifier = modifier
            .fillMaxWidth()
            .height(172.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val m = latestModel
                            if (m.bands.isEmpty()) return@awaitEachGesture

                            val plotLeft = insets.left
                            val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                            val plotTop = insets.top
                            val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                            val plotW = plotRight - plotLeft

                            fun hzToX(hz: Double): Float = plotLeft + freqHzToFrac(hz) * plotW
                            fun xToHz(x: Float): Double = fracToFreqHz(((x - plotLeft) / plotW).coerceIn(0f, 1f))

                            // 1. Check if grabbing an editable crossover vertical divider
                            var hitXover = -1
                            if (m.hasEditableCrossovers && m.crossoverFreqsHz.isNotEmpty()) {
                                var bestDist = hitRadiusPx
                                m.crossoverFreqsHz.forEachIndexed { idx, freq ->
                                    val d = abs(down.position.x - hzToX(freq.toDouble()))
                                    if (d < bestDist) {
                                        bestDist = d
                                        hitXover = idx
                                    }
                                }
                            }

                            if (hitXover >= 0) {
                                down.consume()
                                draggingXoverIdx = hitXover
                                latestHaptics.tick()
                                val minBound = if (hitXover == 0) 60 else (m.crossoverFreqsHz[hitXover - 1] + 50)
                                val maxBound = if (hitXover == m.crossoverFreqsHz.lastIndex) 16_000 else (m.crossoverFreqsHz[hitXover + 1] - 50)
                                var lastHz = m.crossoverFreqsHz[hitXover]
                                try {
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (ch.changedToUpIgnoreConsumed()) {
                                            ch.consume()
                                            break
                                        }
                                        if (ch.position != ch.previousPosition) {
                                            ch.consume()
                                            val rawHz = xToHz(ch.position.x).roundToInt().coerceIn(minBound, maxBound)
                                            val step = if (rawHz >= 2000) 50 else if (rawHz >= 500) 20 else 10
                                            val snapped = ((rawHz / step.toFloat()).roundToInt() * step).coerceIn(minBound, maxBound)
                                            hudOverride = "Xover ${hitXover + 1}: ${formatFrequencyValue(snapped.toFloat(), decimals = 1, trimWholeKhz = true)}"
                                            if (snapped != lastHz) {
                                                lastHz = snapped
                                                latestHaptics.tick()
                                                latestOnXover(hitXover, snapped)
                                            }
                                        }
                                    }
                                } finally {
                                    draggingXoverIdx = -1
                                    hudOverride = null
                                }
                                return@awaitEachGesture
                            }

                            // 2. Otherwise identify which frequency band region was touched
                            val touchHz = xToHz(down.position.x)
                            val bandIdx = m.bands.indexOfFirst { touchHz in it.lowFreqHz..it.highFreqHz }
                                .takeIf { it >= 0 }
                                ?: m.bands.indices.minByOrNull { idx ->
                                    val b = m.bands[idx]
                                    val midX = (hzToX(b.lowFreqHz) + hzToX(b.highFreqHz)) * 0.5f
                                    abs(down.position.x - midX)
                                } ?: return@awaitEachGesture

                            val startBand = m.bands[bandIdx]
                            val handleY = valueToFaderY(
                                value = startBand.activeMakeupDb.toFloat(),
                                minVal = MAKEUP_MIN_DB,
                                maxVal = MAKEUP_MAX_DB,
                                plotTop = plotTop,
                                plotBottom = plotBottom,
                                r = faderRadiusPx,
                            )
                            val nearHandle = abs(down.position.y - handleY) <= hitRadiusPx * 1.4f
                            if (!nearHandle) {
                                // Allow LazyColumn vertical scroll; select band on clean tap only
                                var tapped = true
                                val slopPx = with(density) { 10.dp.toPx() }
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (ch.changedToUpIgnoreConsumed()) break
                                    if (hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > slopPx) {
                                        tapped = false
                                        break
                                    }
                                }
                                if (tapped) {
                                    latestOnSelect(bandIdx)
                                    latestHaptics.tick()
                                }
                                return@awaitEachGesture
                            }

                            latestOnSelect(bandIdx)
                            latestHaptics.tick()

                            val startY = down.position.y
                            var moved = false
                            var lastHalfDb = (startBand.activeMakeupDb * 2.0).roundToInt()
                            draggingBandIdx = bandIdx
                            down.consume()

                            try {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (ch.changedToUpIgnoreConsumed()) {
                                        ch.consume()
                                        break
                                    }
                                    if (abs(ch.position.y - startY) > with(density) { 4.dp.toPx() }) {
                                        moved = true
                                    }
                                    if (moved && ch.position != ch.previousPosition) {
                                        ch.consume()
                                        val db = faderYToValue(
                                            y = ch.position.y,
                                            minVal = MAKEUP_MIN_DB,
                                            maxVal = MAKEUP_MAX_DB,
                                            plotTop = plotTop,
                                            plotBottom = plotBottom,
                                            r = faderRadiusPx,
                                        )
                                        val halfStep = (db * 2f).roundToInt()
                                        val snapped = halfStep / 2.0
                                        hudOverride = "B${bandIdx + 1} Makeup ${formatSignedDbValue(snapped.toFloat())} dB"
                                        if (halfStep != lastHalfDb) {
                                            lastHalfDb = halfStep
                                            latestHaptics.tick()
                                            latestOnMakeup(bandIdx, snapped)
                                        }
                                    }
                                }
                            } finally {
                                draggingBandIdx = -1
                                hudOverride = null
                            }
                        }
                    },
            ) {
                val plotLeft = insets.left
                val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                val plotTop = insets.top
                val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                val plotW = plotRight - plotLeft
                val plotH = plotBottom - plotTop

                fun hzToX(hz: Double): Float = plotLeft + freqHzToFrac(hz) * plotW
                val zeroY = valueToFaderY(0f, MAKEUP_MIN_DB, MAKEUP_MAX_DB, plotTop, plotBottom, faderRadiusPx)

                clipRect(plotLeft, plotTop, plotRight, plotBottom) {
                    // Band regions
                    model.bands.forEach { band ->
                        val x0 = hzToX(band.lowFreqHz)
                        val x1 = hzToX(band.highFreqHz)
                        val isSelected = band.index == selectedBandIndex
                        if (isSelected) {
                            drawRect(
                                color = colors.primary.copy(alpha = 0.09f),
                                topLeft = Offset(x0, plotTop),
                                size = Size((x1 - x0).coerceAtLeast(1f), plotH),
                            )
                        }
                    }

                    // Horizontal 0 dB & ±12 dB lines
                    for ((db, _) in dbTickLayouts) {
                        val y = valueToFaderY(db, MAKEUP_MIN_DB, MAKEUP_MAX_DB, plotTop, plotBottom, faderRadiusPx)
                        val isZero = abs(db) < 0.01f
                        drawLine(
                            color = if (isZero) colors.zeroAxisColor else colors.outlineVariant.copy(alpha = 0.22f),
                            start = Offset(plotLeft, y),
                            end = Offset(plotRight, y),
                            strokeWidth = if (isZero) 1.3.dp.toPx() else 0.8.dp.toPx(),
                            pathEffect = if (isZero) null else gridDash,
                        )
                    }

                    // Band vertical faders + stock makeup ticks
                    model.bands.forEach { band ->
                        val x0 = hzToX(band.lowFreqHz)
                        val x1 = hzToX(band.highFreqHz)
                        val cx = (x0 + x1) * 0.5f
                        val selected = band.index == selectedBandIndex
                        val valY = valueToFaderY(
                            band.activeMakeupDb.toFloat().coerceIn(MAKEUP_MIN_DB, MAKEUP_MAX_DB),
                            MAKEUP_MIN_DB,
                            MAKEUP_MAX_DB,
                            plotTop,
                            plotBottom,
                            faderRadiusPx,
                        )
                        // Stock makeup tick
                        if (showStockCurve) {
                            val stockY = valueToFaderY(
                                band.stockMakeupDb.toFloat().coerceIn(MAKEUP_MIN_DB, MAKEUP_MAX_DB),
                                MAKEUP_MIN_DB,
                                MAKEUP_MAX_DB,
                                plotTop,
                                plotBottom,
                                faderRadiusPx,
                            )
                            drawLine(
                                color = colors.onSurfaceVariant.copy(alpha = 0.55f),
                                start = Offset(cx - 10.dp.toPx(), stockY),
                                end = Offset(cx + 10.dp.toPx(), stockY),
                                strokeWidth = 1.3.dp.toPx(),
                            )
                        }
                        val fillColor = when {
                            band.activeMuted -> colors.statusError
                            !band.activeDrcEnabled -> colors.secondary
                            else -> colors.primary
                        }
                        val dotColor = when {
                            band.activeMuted -> colors.onPrimary
                            !band.activeDrcEnabled -> colors.onSecondary
                            else -> colors.onPrimary
                        }
                        drawCouiVerticalFader(
                            centerX = cx,
                            plotTop = plotTop,
                            plotBottom = plotBottom,
                            zeroY = zeroY,
                            valueY = valY,
                            isUnipolarDown = false,
                            trackColor = colors.onSurface,
                            fillColor = fillColor,
                            dotColor = dotColor,
                            isSelected = selected,
                            isDragging = draggingBandIdx == band.index,
                            alpha = if (selected) 1f else 0.78f,
                            dotScale = if (draggingBandIdx == band.index) dotScaleState.value else 1f,
                        )
                    }

                    // Crossover vertical lines
                    model.crossoverFreqsHz.forEachIndexed { idx, freqHz ->
                        val x = hzToX(freqHz.toDouble())
                        val isDraggingThis = draggingXoverIdx == idx
                        drawLine(
                            color = if (isDraggingThis) colors.tertiary else colors.tertiary.copy(alpha = 0.65f),
                            start = Offset(x, plotTop),
                            end = Offset(x, plotBottom),
                            strokeWidth = if (isDraggingThis) 2.dp.toPx() else 1.2.dp.toPx(),
                            pathEffect = if (model.hasEditableCrossovers) null else gridDash,
                        )
                        if (model.hasEditableCrossovers) {
                            drawCouiVerticalHandle(
                                centerX = x,
                                centerY = plotTop + plotH * 0.5f,
                                fillColor = colors.tertiary,
                                dotColor = colors.onTertiary,
                                isDragging = isDraggingThis,
                                alpha = 1f,
                            )
                        }
                    }
                }

                // Y labels
                for ((db, layout) in dbTickLayouts) {
                    val y = valueToFaderY(db, MAKEUP_MIN_DB, MAKEUP_MAX_DB, plotTop, plotBottom, faderRadiusPx)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            (plotLeft - layout.size.width - 6.dp.toPx()).coerceAtLeast(2f),
                            (y - layout.size.height / 2f).coerceIn(plotTop - 2f, plotBottom - layout.size.height + 2f),
                        ),
                    )
                }

                // X frequency labels
                for ((hz, layout) in freqTickLayouts) {
                    val x = hzToX(hz)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            (x - layout.size.width / 2f).coerceIn(plotLeft, plotRight - layout.size.width),
                            plotBottom + 6.dp.toPx(),
                        ),
                    )
                }
            }

            // HUD pill
            DaxChartHud(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding),
            ) {
                val activeHud = hudOverride
                if (activeHud != null) {
                    DaxChartHudDot(if (draggingXoverIdx >= 0) colors.tertiary else colors.primary)
                    DaxChartHudText(activeHud, color = colors.onSurface)
                } else {
                    val sel = model.bands.getOrNull(selectedBandIndex)
                    DaxChartHudDot(colors.primary)
                    if (sel != null) {
                        val rangeText = "${formatFrequencyValue(sel.lowFreqHz.toFloat(), 0, compact = true, trimWholeKhz = true, hzSuffix = false)}–" +
                            formatFrequencyValue(sel.highFreqHz.toFloat(), 0, compact = true, trimWholeKhz = true, hzSuffix = false)
                        DaxChartHudText(
                            "B${sel.index + 1} ($rangeText) · ${formatSignedDbValue(sel.activeMakeupDb.toFloat())} dB",
                            color = colors.onSurface,
                        )
                    } else {
                        DaxChartHudText("MBDRC")
                    }
                }
            }
        }
    }
}

// ============================================================================
// Chart 3: Parametric IIR / MSIIR / Legacy IIR Frequency Response (20 Hz .. 20 kHz)
// ============================================================================

@Composable
fun AcdbIirResponseChart(
    model: AcdbEqChartModel,
    userBands: List<RbjFilterSpec>,
    selectedBandIndex: Int?,
    isEditable: Boolean,
    onSelectBand: (Int) -> Unit,
    onDragBand: (index: Int, frequencyHz: Double, gainDb: Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberDaxChartColors()
    val showStockCurve = LocalShowStockCurve.current
    val axisStyle = rememberChartAxisLabelStyle()
    val nodeLabelStyle = remember(axisStyle) {
        axisStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
    val density = LocalDensity.current
    val insets = with(density) { daxPlotInsetsPx() }
    val textMeasurer = rememberTextMeasurer()
    val haptics = rememberAppHaptics()

    var draggingIndex by remember { mutableIntStateOf(-1) }
    var hudOverride by remember { mutableStateOf<String?>(null) }

    val peakAbsDb = remember(model, showStockCurve) {
        val stockMax = model.stockDb.maxOfOrNull { abs(it) } ?: 0.0
        val activeMax = model.activeTotalDb.maxOfOrNull { abs(it) } ?: 0.0
        val maxPeak = if (showStockCurve) maxOf(stockMax, activeMax) else activeMax
        maxPeak.toFloat().coerceAtLeast(3f)
    }
    val axisState = rememberAdaptiveAxisBound(
        peakValue = peakAbsDb,
        steps = listOf(6f, 12f, 18f, 24f),
        isGestureActive = draggingIndex >= 0,
        label = "acdbEqAxis",
    )

    val latestBands by rememberUpdatedState(userBands)
    val latestEditable by rememberUpdatedState(isEditable)
    val latestOnSelect by rememberUpdatedState(onSelectBand)
    val latestOnDrag by rememberUpdatedState(onDragBand)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestAxisState by rememberUpdatedState(axisState.animatedBoundState)

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val stockDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

    val freqTicks = remember { listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0) }
    val freqTickLayouts = remember(textMeasurer, axisStyle) {
        freqTicks.map { hz ->
            hz to textMeasurer.measure(
                formatFrequencyValue(hz.toFloat(), decimals = 0, compact = true, trimWholeKhz = true, hzSuffix = false),
                axisStyle,
            )
        }
    }
    val dbTicks = remember(axisState.targetBound) {
        val b = axisState.targetBound
        listOf(b, b / 2f, 0f, -b / 2f, -b)
    }
    val dbTickLayouts = remember(textMeasurer, axisStyle, dbTicks) {
        dbTicks.map { db ->
            db to textMeasurer.measure(formatDbValue(db, signed = db != 0f, decimals = 0), axisStyle)
        }
    }
    val bandNumberLayouts = remember(textMeasurer, nodeLabelStyle, userBands.size) {
        List(userBands.size.coerceAtLeast(1)) { idx ->
            textMeasurer.measure("${idx + 1}", nodeLabelStyle)
        }
    }

    val stockPath = remember { Path() }
    val activePath = remember { Path() }
    val fillPath = remember { Path() }
    val selectedBandPath = remember { Path() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }

    DaxChartSurface(
        isLocked = false,
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!latestEditable || latestBands.isEmpty()) return@awaitEachGesture

                            val plotLeft = insets.left
                            val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                            val plotTop = insets.top
                            val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                            val plotW = plotRight - plotLeft
                            val plotH = plotBottom - plotTop
                            val axis = latestAxisState.value.coerceAtLeast(6f)

                            fun hzToX(hz: Double): Float = plotLeft + freqHzToFrac(hz) * plotW
                            fun dbToY(db: Float): Float = plotTop + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH
                            fun xToHz(x: Float): Double = fracToFreqHz(((x - plotLeft) / plotW).coerceIn(0f, 1f))
                            fun yToDb(y: Float): Float = (axis - ((y - plotTop) / plotH).coerceIn(0f, 1f) * (2f * axis))

                            var hitIdx = -1
                            var bestDist = hitRadiusPx
                            latestBands.forEachIndexed { idx, spec ->
                                if (spec.type == RbjFilterType.BYPASS) return@forEachIndexed
                                val nx = hzToX(spec.frequencyHz)
                                val ny = dbToY(spec.gainDb.toFloat())
                                val d = hypot(down.position.x - nx, down.position.y - ny)
                                if (d < bestDist) {
                                    bestDist = d
                                    hitIdx = idx
                                }
                            }
                            if (hitIdx < 0) return@awaitEachGesture

                            down.consume()
                            draggingIndex = hitIdx
                            latestOnSelect(hitIdx)
                            latestHaptics.tick()
                            val startSpec = latestBands[hitIdx]
                            var lastFreqInt = startSpec.frequencyHz.roundToInt()
                            var lastGainTenth = (startSpec.gainDb * 10.0).roundToInt()

                            try {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (ch.changedToUpIgnoreConsumed()) {
                                        ch.consume()
                                        break
                                    }
                                    if (ch.position != ch.previousPosition) {
                                        ch.consume()
                                        val freq = xToHz(ch.position.x).coerceIn(20.0, 20_000.0)
                                        val freqSnapped = when {
                                            freq >= 2000.0 -> (freq / 50.0).roundToInt() * 50.0
                                            freq >= 500.0 -> (freq / 10.0).roundToInt() * 10.0
                                            else -> freq.roundToInt().toDouble()
                                        }.coerceIn(20.0, 20_000.0)

                                        val canAdjustGain = startSpec.type in setOf(
                                            RbjFilterType.PEAKING,
                                            RbjFilterType.LOW_SHELF,
                                            RbjFilterType.HIGH_SHELF,
                                        )
                                        val rawGain = if (canAdjustGain) {
                                            yToDb(ch.position.y).coerceIn(EQ_GAIN_MIN_DB, EQ_GAIN_MAX_DB)
                                        } else {
                                            0f
                                        }
                                        val gainTenth = (rawGain * 10f).roundToInt()
                                        val gainSnapped = gainTenth / 10.0
                                        hudOverride = "${formatFrequencyValue(freqSnapped.toFloat(), 1, trimWholeKhz = true)} · " +
                                            "${formatSignedDbValue(gainSnapped.toFloat())} dB"
                                        if (freqSnapped.roundToInt() != lastFreqInt || gainTenth != lastGainTenth) {
                                            lastFreqInt = freqSnapped.roundToInt()
                                            lastGainTenth = gainTenth
                                            latestHaptics.tick()
                                            latestOnDrag(hitIdx, freqSnapped, gainSnapped)
                                        }
                                    }
                                }
                            } finally {
                                draggingIndex = -1
                                hudOverride = null
                            }
                        }
                    },
            ) {
                val plotLeft = insets.left
                val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                val plotTop = insets.top
                val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                val plotW = plotRight - plotLeft
                val plotH = plotBottom - plotTop
                val axis = axisState.animatedBound.coerceAtLeast(6f)

                fun hzToX(hz: Double): Float = plotLeft + freqHzToFrac(hz) * plotW
                fun dbToY(db: Float): Float = plotTop + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH
                val zeroY = dbToY(0f)

                clipRect(plotLeft, plotTop, plotRight, plotBottom) {
                    // Horizontal dB grid
                    for ((db, _) in dbTickLayouts) {
                        val y = dbToY(db)
                        val isZero = abs(db) < 0.01f
                        drawLine(
                            color = if (isZero) colors.zeroAxisColor else colors.outlineVariant.copy(alpha = 0.24f),
                            start = Offset(plotLeft, y),
                            end = Offset(plotRight, y),
                            strokeWidth = if (isZero) 1.4.dp.toPx() else 0.8.dp.toPx(),
                            pathEffect = if (isZero) null else gridDash,
                        )
                    }

                    // Vertical log frequency grid
                    for ((hz, _) in freqTickLayouts) {
                        val x = hzToX(hz)
                        drawLine(
                            color = colors.outlineVariant.copy(alpha = 0.22f),
                            start = Offset(x, plotTop),
                            end = Offset(x, plotBottom),
                            strokeWidth = 0.8.dp.toPx(),
                        )
                    }

                    // 1. Factory stock response (dashed)
                    if (showStockCurve && model.frequenciesHz.size == model.stockDb.size && model.frequenciesHz.size >= 2) {
                        stockPath.rewind()
                        model.frequenciesHz.forEachIndexed { i, hz ->
                            val x = hzToX(hz)
                            val y = dbToY(model.stockDb[i].toFloat())
                            if (i == 0) stockPath.moveTo(x, y) else stockPath.lineTo(x, y)
                        }
                        drawPath(
                            path = stockPath,
                            color = colors.onSurfaceVariant.copy(alpha = 0.58f),
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = stockDash,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }

                    // 2. Selected filter bell highlight
                    if (model.selectedBandDb.size == model.frequenciesHz.size && model.frequenciesHz.size >= 2) {
                        selectedBandPath.rewind()
                        model.frequenciesHz.forEachIndexed { i, hz ->
                            val x = hzToX(hz)
                            val y = dbToY(model.selectedBandDb[i].toFloat())
                            if (i == 0) selectedBandPath.moveTo(x, y) else selectedBandPath.lineTo(x, y)
                        }
                        drawPath(
                            path = selectedBandPath,
                            color = colors.secondary.copy(alpha = 0.72f),
                            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }

                    // 3. Resulting active response + gradient fill toward 0 dB
                    if (model.frequenciesHz.size == model.activeTotalDb.size && model.frequenciesHz.size >= 2) {
                        activePath.rewind()
                        fillPath.rewind()
                        model.frequenciesHz.forEachIndexed { i, hz ->
                            val x = hzToX(hz)
                            val y = dbToY(model.activeTotalDb[i].toFloat())
                            if (i == 0) {
                                activePath.moveTo(x, y)
                                fillPath.moveTo(x, zeroY)
                                fillPath.lineTo(x, y)
                            } else {
                                activePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        fillPath.lineTo(hzToX(model.frequenciesHz.last()), zeroY)
                        fillPath.close()
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    colors.primary.copy(alpha = 0.22f),
                                    colors.primary.copy(alpha = 0.03f),
                                ),
                                startY = plotTop,
                                endY = plotBottom,
                            ),
                        )
                        drawPath(
                            path = activePath,
                            color = colors.primary,
                            style = Stroke(
                                width = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }

                // Interactive user filter nodes
                if (isEditable) {
                    userBands.forEachIndexed { idx, spec ->
                        if (spec.type == RbjFilterType.BYPASS) return@forEachIndexed
                        val nx = hzToX(spec.frequencyHz)
                        val ny = dbToY(spec.gainDb.toFloat())
                        val isSelected = idx == selectedBandIndex
                        drawDaxChartNode(
                            center = Offset(nx, ny),
                            fillColor = if (isSelected) colors.primary else colors.secondary,
                            surfaceBg = colors.chartBackground,
                            contentColor = if (isSelected) colors.onPrimary else colors.onSecondary,
                            radiusPx = (if (isSelected) 8.5.dp else 7.dp).toPx(),
                            isSelected = isSelected,
                            isDragging = draggingIndex == idx,
                            labelLayout = bandNumberLayouts.getOrNull(idx),
                        )
                    }
                }

                // Y dB labels
                for ((db, layout) in dbTickLayouts) {
                    val y = dbToY(db)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            (plotLeft - layout.size.width - 6.dp.toPx()).coerceAtLeast(2f),
                            (y - layout.size.height / 2f).coerceIn(plotTop - 2f, plotBottom - layout.size.height + 2f),
                        ),
                    )
                }

                // X frequency labels (skip dense neighbors if narrow)
                var lastRight = Float.NEGATIVE_INFINITY
                for ((hz, layout) in freqTickLayouts) {
                    val x = hzToX(hz)
                    val left = (x - layout.size.width / 2f).coerceIn(plotLeft, plotRight - layout.size.width)
                    if (left > lastRight + 4.dp.toPx()) {
                        drawText(
                            textLayoutResult = layout,
                            topLeft = Offset(left, plotBottom + 6.dp.toPx()),
                        )
                        lastRight = left + layout.size.width
                    }
                }
            }

            // Top-right HUD pill (shown while dragging a node)
            hudOverride?.let { activeHud ->
                DaxChartHud(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding),
                ) {
                    DaxChartHudDot(colors.primary)
                    DaxChartHudText(activeHud, color = colors.onSurface)
                }
            }
        }
    }
}

// ============================================================================
// Chart 4: DSP Stepped Volume Curve (Step 1..N -> Gain dB, draggable mid-lift)
// ============================================================================

@Composable
fun AcdbVolumeStepsChart(
    model: AcdbVolumeStepsChartModel,
    onMidLiftChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stepCount = model.stockStepsDb.size
    if (stepCount < 2) return

    val colors = rememberDaxChartColors()
    val showStockCurve = LocalShowStockCurve.current
    val axisStyle = rememberChartAxisLabelStyle()
    val density = LocalDensity.current
    val insets = with(density) { daxPlotInsetsPx() }
    val textMeasurer = rememberTextMeasurer()
    val haptics = rememberAppHaptics()
    val unitDb = stringResource(R.string.acdb_unit_db)

    var isDragging by remember { mutableStateOf(false) }
    var hudOverride by remember { mutableStateOf<String?>(null) }

    val minAxisDb = remember(model.stockStepsDb, model.activeStepsDb) {
        val rawMin = minOf(
            model.stockStepsDb.minOrNull() ?: -48.0,
            model.activeStepsDb.minOrNull() ?: -48.0,
            -48.0,
        ).toFloat()
        (floor(rawMin / 6f) * 6f).coerceAtMost(-36f)
    }
    val maxAxisDb = remember(model.stockStepsDb, model.activeStepsDb) {
        val rawMax = maxOf(
            model.stockStepsDb.maxOrNull() ?: 0.0,
            model.activeStepsDb.maxOrNull() ?: 0.0,
            6.0,
        ).toFloat()
        (ceil(rawMax / 6f) * 6f).coerceAtLeast(6f)
    }

    val latestModel by rememberUpdatedState(model)
    val latestMinDb by rememberUpdatedState(minAxisDb)
    val latestMaxDb by rememberUpdatedState(maxAxisDb)
    val latestOnMidLift by rememberUpdatedState(onMidLiftChange)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestUnitDb by rememberUpdatedState(unitDb)

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val stockDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

    val dbTicks = remember(minAxisDb, maxAxisDb) {
        buildList {
            add(maxAxisDb.roundToInt())
            add(0)
            add((minAxisDb / 3f).roundToInt())
            add((minAxisDb * 2f / 3f).roundToInt())
            add(minAxisDb.roundToInt())
        }.distinct().sortedDescending()
    }
    val dbTickLayouts = remember(textMeasurer, axisStyle, dbTicks) {
        dbTicks.map { db ->
            db.toFloat() to textMeasurer.measure(formatDbValue(db.toFloat(), signed = db > 0, decimals = 0), axisStyle)
        }
    }

    val stepTicks = remember(stepCount) {
        listOf(0, stepCount / 4, stepCount / 2, (stepCount * 3) / 4, stepCount - 1)
            .filter { it in 0 until stepCount }
            .distinct()
    }
    val stepTickLayouts = remember(textMeasurer, axisStyle, stepTicks) {
        stepTicks.map { idx -> idx to textMeasurer.measure("${idx + 1}", axisStyle) }
    }

    val stockPath = remember { Path() }
    val activePath = remember { Path() }
    val fillPath = remember { Path() }
    val hitRadiusPx = with(density) { 34.dp.toPx() }

    DaxChartSurface(
        isLocked = false,
        modifier = modifier
            .fillMaxWidth()
            .height(198.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(stepCount) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val m = latestModel
                            val n = m.stockStepsDb.size
                            if (n < 3) return@awaitEachGesture

                            val plotLeft = insets.left
                            val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                            val plotTop = insets.top
                            val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                            val plotW = plotRight - plotLeft
                            val plotH = plotBottom - plotTop
                            val loDb = latestMinDb
                            val hiDb = latestMaxDb
                            val spanDb = (hiDb - loDb).coerceAtLeast(12f)

                            fun idxToX(idx: Int): Float =
                                plotLeft + (idx.toFloat() / (n - 1).toFloat()) * plotW

                            fun dbToY(db: Float): Float =
                                plotBottom - ((db.coerceIn(loDb, hiDb) - loDb) / spanDb) * plotH

                            fun yToDb(y: Float): Double =
                                (loDb + ((plotBottom - y) / plotH).coerceIn(0f, 1f) * spanDb).toDouble()

                            val midIdx = n / 2
                            val handlePos = Offset(idxToX(midIdx), dbToY(m.activeStepsDb[midIdx].toFloat()))
                            val distHandle = hypot(down.position.x - handlePos.x, down.position.y - handlePos.y)
                            if (distHandle > hitRadiusPx * 1.4f) return@awaitEachGesture

                            down.consume()
                            isDragging = true
                            latestHaptics.tick()
                            val tMid = midIdx.toDouble() / (n - 1).toDouble()
                            val bellScale = (4.0 * tMid * (1.0 - tMid)).coerceAtLeast(0.5)
                            val stockMidDb = m.stockStepsDb[midIdx]
                            var lastHalfStep = (m.midLiftDb * 2.0).roundToInt()

                            fun updateFromY(y: Float) {
                                val targetDb = yToDb(y)
                                val rawLift = ((targetDb - (stockMidDb + latestModel.gainDeltaDb)) / bellScale)
                                    .coerceIn(-12.0, 12.0)
                                val halfStep = (rawLift * 2.0).roundToInt()
                                val snapped = halfStep / 2.0
                                hudOverride = "${formatSignedDbValue(snapped.toFloat())}\u00A0$latestUnitDb"
                                if (halfStep != lastHalfStep) {
                                    lastHalfStep = halfStep
                                    latestHaptics.tick()
                                    latestOnMidLift(snapped)
                                }
                            }

                            try {
                                updateFromY(down.position.y)
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (ch.changedToUpIgnoreConsumed()) {
                                        ch.consume()
                                        break
                                    }
                                    if (ch.position != ch.previousPosition) {
                                        ch.consume()
                                        updateFromY(ch.position.y)
                                    }
                                }
                            } finally {
                                isDragging = false
                                hudOverride = null
                            }
                        }
                    },
            ) {
                val plotLeft = insets.left
                val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                val plotTop = insets.top
                val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                val plotW = plotRight - plotLeft
                val plotH = plotBottom - plotTop
                val spanDb = (maxAxisDb - minAxisDb).coerceAtLeast(12f)

                fun idxToX(idx: Int): Float =
                    plotLeft + (idx.toFloat() / (stepCount - 1).toFloat()) * plotW

                fun dbToY(db: Float): Float =
                    plotBottom - ((db.coerceIn(minAxisDb, maxAxisDb) - minAxisDb) / spanDb) * plotH

                // Horizontal dB grid lines
                for ((db, _) in dbTickLayouts) {
                    val y = dbToY(db)
                    val isZero = abs(db) < 0.01f
                    drawLine(
                        color = if (isZero) colors.zeroAxisColor else colors.outlineVariant.copy(alpha = 0.24f),
                        start = Offset(plotLeft, y),
                        end = Offset(plotRight, y),
                        strokeWidth = if (isZero) 1.4.dp.toPx() else 0.8.dp.toPx(),
                        pathEffect = if (isZero) null else gridDash,
                    )
                }

                // Vertical step grid lines
                for ((idx, _) in stepTickLayouts) {
                    val x = idxToX(idx)
                    drawLine(
                        color = colors.outlineVariant.copy(alpha = 0.22f),
                        start = Offset(x, plotTop),
                        end = Offset(x, plotBottom),
                        strokeWidth = 0.8.dp.toPx(),
                        pathEffect = gridDash,
                    )
                }

                clipRect(plotLeft, plotTop, plotRight, plotBottom) {
                    if (showStockCurve) {
                        stockPath.reset()
                        model.stockStepsDb.forEachIndexed { idx, db ->
                            val p = Offset(idxToX(idx), dbToY(db.toFloat()))
                            if (idx == 0) stockPath.moveTo(p.x, p.y) else stockPath.lineTo(p.x, p.y)
                        }
                        drawPath(
                            path = stockPath,
                            color = colors.onSurfaceVariant.copy(alpha = 0.50f),
                            style = Stroke(width = 1.6.dp.toPx(), pathEffect = stockDash, cap = StrokeCap.Round),
                        )
                    }

                    activePath.reset()
                    fillPath.reset()
                    model.activeStepsDb.forEachIndexed { idx, db ->
                        val p = Offset(idxToX(idx), dbToY(db.toFloat()))
                        if (idx == 0) {
                            activePath.moveTo(p.x, p.y)
                            fillPath.moveTo(p.x, plotBottom)
                            fillPath.lineTo(p.x, p.y)
                        } else {
                            activePath.lineTo(p.x, p.y)
                            fillPath.lineTo(p.x, p.y)
                        }
                    }
                    fillPath.lineTo(idxToX(stepCount - 1), plotBottom)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                colors.primary.copy(alpha = 0.22f),
                                colors.primary.copy(alpha = 0.03f),
                            ),
                            startY = plotTop,
                            endY = plotBottom,
                        ),
                    )
                    drawPath(
                        path = activePath,
                        color = colors.primary,
                        style = Stroke(
                            width = 2.3.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    model.activeStepsDb.forEachIndexed { idx, db ->
                        drawCircle(
                            color = colors.primary,
                            radius = 2.4.dp.toPx(),
                            center = Offset(idxToX(idx), dbToY(db.toFloat())),
                        )
                    }
                }

                // Draggable midpoint handle
                val midIdx = stepCount / 2
                if (midIdx in model.activeStepsDb.indices) {
                    drawDaxChartNode(
                        center = Offset(idxToX(midIdx), dbToY(model.activeStepsDb[midIdx].toFloat())),
                        fillColor = colors.primary,
                        surfaceBg = colors.chartBackground,
                        contentColor = colors.onPrimary,
                        radiusPx = 7.5.dp.toPx(),
                        isSelected = true,
                        isDragging = isDragging,
                        labelLayout = null,
                    )
                }

                // Y dB labels
                for ((db, layout) in dbTickLayouts) {
                    val y = dbToY(db)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            (plotLeft - layout.size.width - 6.dp.toPx()).coerceAtLeast(2f),
                            (y - layout.size.height / 2f).coerceIn(plotTop - 2f, plotBottom - layout.size.height + 2f),
                        ),
                    )
                }

                // X step index labels
                for ((idx, layout) in stepTickLayouts) {
                    val x = idxToX(idx)
                    val left = (x - layout.size.width / 2f).coerceIn(plotLeft, plotRight - layout.size.width)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(left, plotBottom + 6.dp.toPx()),
                    )
                }
            }

            DaxChartHud(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding),
            ) {
                val activeHud = hudOverride
                if (activeHud != null) {
                    DaxChartHudDot(colors.primary)
                    DaxChartHudText(activeHud, color = colors.onSurface)
                } else {
                    DaxChartHudDot(colors.primary)
                    DaxChartHudText(
                        stringResource(R.string.acdb_tuner_vol_curve_hud_steps, stepCount),
                        color = colors.onSurface,
                    )
                }
            }
        }
    }
}

// ============================================================================
// Chart 5: Speaker Protection V2 (HPF Cutoff + Excursion Resonance X(f))
// ============================================================================

private const val SP_MIN_FREQ_HZ = 20.0
private const val SP_MAX_FREQ_HZ = 4_000.0
private val SP_LOG_MIN_FREQ = ln(SP_MIN_FREQ_HZ)
private val SP_LOG_MAX_FREQ = ln(SP_MAX_FREQ_HZ)
private val SP_LOG_SPAN_FREQ = SP_LOG_MAX_FREQ - SP_LOG_MIN_FREQ
private const val SP_MIN_DB = -36f
private const val SP_MAX_DB = 6f

private fun spFreqToFrac(hz: Double): Float =
    ((ln(hz.coerceIn(SP_MIN_FREQ_HZ, SP_MAX_FREQ_HZ)) - SP_LOG_MIN_FREQ) / SP_LOG_SPAN_FREQ)
        .toFloat()
        .coerceIn(0f, 1f)

private fun spFracToFreq(frac: Float): Double =
    exp(SP_LOG_MIN_FREQ + frac.coerceIn(0f, 1f).toDouble() * SP_LOG_SPAN_FREQ)

@Composable
fun AcdbSpeakerProtectionChart(
    model: AcdbSpeakerProtChartModel,
    isEditable: Boolean,
    onCutoffFreqChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberDaxChartColors()
    val showStockCurve = LocalShowStockCurve.current
    val axisStyle = rememberChartAxisLabelStyle()
    val density = LocalDensity.current
    val insets = with(density) { daxPlotInsetsPx() }
    val textMeasurer = rememberTextMeasurer()
    val haptics = rememberAppHaptics()

    var isDragging by remember { mutableStateOf(false) }
    var hudOverride by remember { mutableStateOf<String?>(null) }

    val latestModel by rememberUpdatedState(model)
    val latestEditable by rememberUpdatedState(isEditable)
    val latestOnCutoff by rememberUpdatedState(onCutoffFreqChange)
    val latestHaptics by rememberUpdatedState(haptics)

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val stockDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
    val resonanceDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f) }

    val freqTicks = remember { listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 4000.0) }
    val freqTickLayouts = remember(textMeasurer, axisStyle) {
        freqTicks.map { hz ->
            hz to textMeasurer.measure(
                formatFrequencyValue(hz.toFloat(), decimals = 0, compact = true, trimWholeKhz = true, hzSuffix = false),
                axisStyle,
            )
        }
    }
    val dbTicks = remember { listOf(6f, 0f, -12f, -24f, -36f) }
    val dbTickLayouts = remember(textMeasurer, axisStyle) {
        dbTicks.map { db ->
            db to textMeasurer.measure(formatDbValue(db, signed = db != 0f, decimals = 0), axisStyle)
        }
    }

    val stockHpfPath = remember { Path() }
    val activeHpfPath = remember { Path() }
    val activeHpfFill = remember { Path() }
    val excursionPath = remember { Path() }
    val excursionFill = remember { Path() }
    val hitRadiusPx = with(density) { 30.dp.toPx() }

    DaxChartSurface(
        isLocked = false,
        modifier = modifier
            .fillMaxWidth()
            .height(198.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val cur = latestModel
                            val cutoff = cur.activeCutoffHz
                            if (!latestEditable || !cur.hpfActiveInChain || cur.activeOrder <= 0 || cutoff == null) {
                                return@awaitEachGesture
                            }
                            val plotLeft = insets.left
                            val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                            val plotTop = insets.top
                            val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                            val plotW = plotRight - plotLeft
                            val plotH = plotBottom - plotTop

                            val nodeX = plotLeft + spFreqToFrac(cutoff) * plotW
                            val nodeY = plotTop + ((SP_MAX_DB - (-3f)) / (SP_MAX_DB - SP_MIN_DB)) * plotH
                            if (hypot(down.position.x - nodeX, down.position.y - nodeY) > hitRadiusPx) {
                                return@awaitEachGesture
                            }
                            down.consume()
                            isDragging = true
                            latestHaptics.tick()

                            fun dispatch(px: Float) {
                                val frac = ((px - plotLeft) / plotW).coerceIn(0f, 1f)
                                val rawHz = spFracToFreq(frac).coerceIn(20.0, 300.0)
                                val snapped = ((rawHz / 5.0).roundToInt() * 5.0).coerceIn(20.0, 300.0)
                                latestOnCutoff(snapped)
                                hudOverride = String.format(
                                    Locale.US,
                                    "HPF %.0f Hz · %d dB/oct",
                                    snapped,
                                    cur.activeOrder * 6,
                                )
                            }

                            var activeId = down.id
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val ch = event.changes.firstOrNull { it.id == activeId } ?: break
                                    if (ch.changedToUpIgnoreConsumed()) {
                                        ch.consume()
                                        break
                                    }
                                    ch.consume()
                                    dispatch(ch.position.x)
                                }
                            } finally {
                                isDragging = false
                                hudOverride = null
                            }
                        }
                    },
            ) {
                val plotLeft = insets.left
                val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                val plotTop = insets.top
                val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                val plotW = plotRight - plotLeft
                val plotH = plotBottom - plotTop

                fun freqToX(hz: Double): Float = plotLeft + spFreqToFrac(hz) * plotW
                fun dbToY(db: Float): Float =
                    plotTop + ((SP_MAX_DB - db.coerceIn(SP_MIN_DB, SP_MAX_DB)) / (SP_MAX_DB - SP_MIN_DB)) * plotH

                // Grid lines
                for ((db, _) in dbTickLayouts) {
                    val y = dbToY(db)
                    val isZero = db == 0f
                    drawLine(
                        color = if (isZero) colors.zeroAxisColor else colors.outlineVariant.copy(alpha = 0.24f),
                        start = Offset(plotLeft, y),
                        end = Offset(plotRight, y),
                        strokeWidth = if (isZero) 1.3.dp.toPx() else 0.8.dp.toPx(),
                        pathEffect = if (isZero) null else gridDash,
                    )
                }
                for ((hz, _) in freqTickLayouts) {
                    val x = freqToX(hz)
                    drawLine(
                        color = colors.outlineVariant.copy(alpha = 0.22f),
                        start = Offset(x, plotTop),
                        end = Offset(x, plotBottom),
                        strokeWidth = 0.8.dp.toPx(),
                        pathEffect = gridDash,
                    )
                }

                clipRect(left = plotLeft, top = plotTop, right = plotRight, bottom = plotBottom) {
                    val freqs = model.freqsHz

                    // 1. Excursion resonance spectrum X(f) from 48-tap FIR @ 16 kHz
                    if (freqs.size >= 2 && model.activeExcursionDb.size == freqs.size) {
                        excursionPath.reset()
                        excursionFill.reset()
                        val exColor = colors.tertiary
                        for (i in freqs.indices) {
                            val x = freqToX(freqs[i])
                            val y = dbToY(model.activeExcursionDb[i].toFloat())
                            if (i == 0) {
                                excursionPath.moveTo(x, y)
                                excursionFill.moveTo(x, plotBottom)
                                excursionFill.lineTo(x, y)
                            } else {
                                excursionPath.lineTo(x, y)
                                excursionFill.lineTo(x, y)
                            }
                        }
                        excursionFill.lineTo(freqToX(freqs.last()), plotBottom)
                        excursionFill.close()

                        if (model.excursionActiveInChain) {
                            drawPath(
                                path = excursionFill,
                                brush = Brush.verticalGradient(
                                    colors = listOf(exColor.copy(alpha = 0.22f), exColor.copy(alpha = 0.02f)),
                                    startY = plotTop,
                                    endY = plotBottom,
                                ),
                            )
                        }
                        drawPath(
                            path = excursionPath,
                            color = exColor.copy(alpha = if (model.excursionActiveInChain) 0.85f else 0.35f),
                            style = Stroke(
                                width = 1.6.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = if (model.excursionActiveInChain) null else stockDash,
                            ),
                        )
                    }

                    // Resonance peak f0 vertical guide
                    model.resonancePeakHz?.let { f0 ->
                        if (f0 in SP_MIN_FREQ_HZ..SP_MAX_FREQ_HZ) {
                            val x0 = freqToX(f0)
                            drawLine(
                                color = colors.tertiary.copy(alpha = 0.55f),
                                start = Offset(x0, plotTop),
                                end = Offset(x0, plotBottom),
                                strokeWidth = 1.1.dp.toPx(),
                                pathEffect = resonanceDash,
                            )
                        }
                    }

                    // 2. Stock HPF dashed reference
                    if (showStockCurve && freqs.size >= 2 && model.stockHpfDb.size == freqs.size) {
                        stockHpfPath.reset()
                        for (i in freqs.indices) {
                            val x = freqToX(freqs[i])
                            val y = dbToY(model.stockHpfDb[i].toFloat())
                            if (i == 0) stockHpfPath.moveTo(x, y) else stockHpfPath.lineTo(x, y)
                        }
                        drawPath(
                            path = stockHpfPath,
                            color = colors.onSurfaceVariant.copy(alpha = 0.55f),
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = stockDash,
                            ),
                        )
                    }

                    // 3. Active HPF response curve
                    if (freqs.size >= 2 && model.activeHpfDb.size == freqs.size) {
                        activeHpfPath.reset()
                        activeHpfFill.reset()
                        for (i in freqs.indices) {
                            val x = freqToX(freqs[i])
                            val y = dbToY(model.activeHpfDb[i].toFloat())
                            if (i == 0) {
                                activeHpfPath.moveTo(x, y)
                                activeHpfFill.moveTo(x, plotBottom)
                                activeHpfFill.lineTo(x, y)
                            } else {
                                activeHpfPath.lineTo(x, y)
                                activeHpfFill.lineTo(x, y)
                            }
                        }
                        activeHpfFill.lineTo(freqToX(freqs.last()), plotBottom)
                        activeHpfFill.close()

                        drawPath(
                            path = activeHpfFill,
                            brush = Brush.verticalGradient(
                                colors = listOf(colors.primary.copy(alpha = 0.18f), colors.primary.copy(alpha = 0.0f)),
                                startY = dbToY(0f),
                                endY = plotBottom,
                            ),
                        )
                        drawPath(
                            path = activeHpfPath,
                            color = colors.primary,
                            style = Stroke(
                                width = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }

                // Draggable HPF -3 dB cutoff node
                val activeCutoff = model.activeCutoffHz
                if (isEditable && model.hpfActiveInChain && model.activeOrder > 0 && activeCutoff != null) {
                    drawDaxChartNode(
                        center = Offset(freqToX(activeCutoff), dbToY(-3f)),
                        fillColor = colors.primary,
                        surfaceBg = colors.chartBackground,
                        contentColor = colors.onPrimary,
                        radiusPx = 7.5.dp.toPx(),
                        isSelected = true,
                        isDragging = isDragging,
                        labelLayout = null,
                    )
                }

                // Y dB labels
                for ((db, layout) in dbTickLayouts) {
                    val y = dbToY(db)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            (plotLeft - layout.size.width - 6.dp.toPx()).coerceAtLeast(2f),
                            (y - layout.size.height / 2f).coerceIn(plotTop - 2f, plotBottom - layout.size.height + 2f),
                        ),
                    )
                }

                // X frequency labels
                for ((hz, layout) in freqTickLayouts) {
                    val x = freqToX(hz)
                    val left = (x - layout.size.width / 2f).coerceIn(plotLeft, plotRight - layout.size.width)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(left, plotBottom + 6.dp.toPx()),
                    )
                }
            }

            val showHpfHud = model.stockHpfDb.isNotEmpty() || model.activeHpfDb.isNotEmpty() || model.hpfActiveInChain
            val activeHud = hudOverride
            if (activeHud != null || showHpfHud || model.resonancePeakHz != null) {
                DaxChartHud(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding),
                ) {
                    if (activeHud != null) {
                        DaxChartHudDot(colors.primary)
                        DaxChartHudText(activeHud, color = colors.onSurface)
                    } else {
                        if (showHpfHud) {
                            DaxChartHudDot(colors.primary)
                            val hudCutoff = model.activeCutoffHz
                            val hpfText = if (model.hpfActiveInChain && model.activeOrder > 0 && hudCutoff != null) {
                                stringResource(R.string.acdb_tuner_sp_hud_hpf, hudCutoff.roundToInt())
                            } else {
                                stringResource(R.string.acdb_tuner_sp_hud_bypass)
                            }
                            DaxChartHudText(hpfText, color = colors.onSurface)
                        }
                        model.resonancePeakHz?.let { f0 ->
                            DaxChartHudDot(colors.tertiary)
                            DaxChartHudText(
                                stringResource(R.string.acdb_tuner_sp_hud_f0, f0.roundToInt()),
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// Chart 7: Linear-Phase FIR Response (20 Hz .. 20 kHz, 6 draggable band nodes)
// ============================================================================

@Composable
fun AcdbLinearPhaseFirChart(
    freqsHz: List<Double>,
    stockDb: List<Double>,
    activeDb: List<Double>,
    bandFreqsHz: List<Double>,
    baseBandDb: List<Double>,
    activeBandDb: List<Double>,
    bandDeltasDb: List<Double>,
    selectedBandIndex: Int,
    tapCount: Int,
    groupDelayMs: Double,
    hpfHz: Double,
    flatBase: Boolean,
    isEditable: Boolean,
    onSelectBand: (Int) -> Unit,
    onDragBandDelta: (index: Int, deltaDb: Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberDaxChartColors()
    val showStockCurve = LocalShowStockCurve.current
    val axisStyle = rememberChartAxisLabelStyle()
    val nodeLabelStyle = remember(axisStyle) {
        axisStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
    val density = LocalDensity.current
    val insets = with(density) { daxPlotInsetsPx() }
    val textMeasurer = rememberTextMeasurer()
    val haptics = rememberAppHaptics()

    var draggingIndex by remember { mutableIntStateOf(-1) }
    var hudOverride by remember { mutableStateOf<String?>(null) }

    val peakAbsDb = remember(stockDb, activeDb, showStockCurve) {
        val stockMax = stockDb.maxOfOrNull { abs(it) } ?: 0.0
        val activeMax = activeDb.maxOfOrNull { abs(it) } ?: 0.0
        val maxPeak = if (showStockCurve) maxOf(stockMax, activeMax) else activeMax
        maxPeak.toFloat().coerceAtLeast(3f)
    }
    val axisState = rememberAdaptiveAxisBound(
        peakValue = peakAbsDb,
        steps = listOf(6f, 12f, 18f),
        isGestureActive = draggingIndex >= 0,
        label = "firAxis",
    )

    val latestBandFreqs by rememberUpdatedState(bandFreqsHz)
    val latestBaseBandDb by rememberUpdatedState(baseBandDb)
    val latestBandDeltas by rememberUpdatedState(bandDeltasDb)
    val latestEditable by rememberUpdatedState(isEditable)
    val latestOnSelect by rememberUpdatedState(onSelectBand)
    val latestOnDrag by rememberUpdatedState(onDragBandDelta)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestAxisState by rememberUpdatedState(axisState.animatedBoundState)

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val stockDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

    val freqTicks = remember { listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0) }
    val freqTickLayouts = remember(textMeasurer, axisStyle) {
        freqTicks.map { hz ->
            hz to textMeasurer.measure(
                formatFrequencyValue(hz.toFloat(), decimals = 0, compact = true, trimWholeKhz = true, hzSuffix = false),
                axisStyle,
            )
        }
    }
    val dbTicks = remember(axisState.targetBound) {
        val b = axisState.targetBound
        listOf(b, b / 2f, 0f, -b / 2f, -b)
    }
    val dbTickLayouts = remember(textMeasurer, axisStyle, dbTicks) {
        dbTicks.map { db ->
            db to textMeasurer.measure(formatDbValue(db, signed = db != 0f, decimals = 0), axisStyle)
        }
    }
    val bandNumberLayouts = remember(textMeasurer, nodeLabelStyle, bandFreqsHz.size) {
        List(bandFreqsHz.size.coerceAtLeast(1)) { idx ->
            textMeasurer.measure("${idx + 1}", nodeLabelStyle)
        }
    }

    val stockPath = remember { Path() }
    val activePath = remember { Path() }
    val fillPath = remember { Path() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }

    DaxChartSurface(
        isLocked = false,
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!latestEditable || latestBandFreqs.isEmpty()) return@awaitEachGesture

                            val plotLeft = insets.left
                            val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                            val plotTop = insets.top
                            val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                            val plotW = plotRight - plotLeft
                            val plotH = plotBottom - plotTop
                            val axis = latestAxisState.value.coerceAtLeast(6f)

                            fun hzToX(hz: Double): Float = plotLeft + freqHzToFrac(hz) * plotW
                            fun dbToY(db: Float): Float = plotTop + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH
                            fun yToDb(y: Float): Float = (axis - ((y - plotTop) / plotH).coerceIn(0f, 1f) * (2f * axis))

                            var hitIdx = -1
                            var bestDist = hitRadiusPx
                            latestBandFreqs.forEachIndexed { idx, hz ->
                                val nx = hzToX(hz)
                                val nodeDb = latestBaseBandDb.getOrElse(idx) { 0.0 } + latestBandDeltas.getOrElse(idx) { 0.0 }
                                val ny = dbToY(nodeDb.toFloat())
                                val d = hypot(down.position.x - nx, down.position.y - ny)
                                if (d < bestDist) {
                                    bestDist = d
                                    hitIdx = idx
                                }
                            }
                            if (hitIdx < 0) return@awaitEachGesture

                            down.consume()
                            draggingIndex = hitIdx
                            latestOnSelect(hitIdx)
                            latestHaptics.tick()
                            val freqHz = latestBandFreqs[hitIdx]
                            val baseDb = latestBaseBandDb.getOrElse(hitIdx) { 0.0 }
                            var lastHalfDb = (latestBandDeltas.getOrElse(hitIdx) { 0.0 } * 2.0).roundToInt()

                            try {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (ch.changedToUpIgnoreConsumed()) {
                                        ch.consume()
                                        break
                                    }
                                    if (ch.position != ch.previousPosition) {
                                        ch.consume()
                                        val targetDb = yToDb(ch.position.y).toDouble()
                                        val rawDelta = (targetDb - baseDb).coerceIn(-12.0, 12.0)
                                        val halfStep = (rawDelta * 2.0).roundToInt()
                                        val snappedDelta = halfStep / 2.0
                                        hudOverride = "${formatFrequencyValue(freqHz.toFloat(), 1, trimWholeKhz = true)} · " +
                                            "${formatSignedDbValue(snappedDelta.toFloat())} dB"
                                        if (halfStep != lastHalfDb) {
                                            lastHalfDb = halfStep
                                            latestHaptics.tick()
                                            latestOnDrag(hitIdx, snappedDelta)
                                        }
                                    }
                                }
                            } finally {
                                draggingIndex = -1
                                hudOverride = null
                            }
                        }
                    },
            ) {
                val plotLeft = insets.left
                val plotRight = (size.width - insets.right).coerceAtLeast(plotLeft + 1f)
                val plotTop = insets.top
                val plotBottom = (size.height - insets.bottom).coerceAtLeast(plotTop + 1f)
                val plotW = plotRight - plotLeft
                val plotH = plotBottom - plotTop
                val axis = axisState.animatedBoundState.value.coerceAtLeast(6f)

                fun hzToX(hz: Double): Float = plotLeft + freqHzToFrac(hz) * plotW
                fun dbToY(db: Float): Float = plotTop + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH
                val zeroY = dbToY(0f)

                // Horizontal dB grid lines
                for ((db, _) in dbTickLayouts) {
                    val y = dbToY(db)
                    val isZero = abs(db) < 0.01f
                    drawLine(
                        color = if (isZero) colors.zeroAxisColor else colors.outlineVariant.copy(alpha = 0.24f),
                        start = Offset(plotLeft, y),
                        end = Offset(plotRight, y),
                        strokeWidth = if (isZero) 1.4.dp.toPx() else 0.8.dp.toPx(),
                        pathEffect = if (isZero) null else gridDash,
                    )
                }

                // Vertical log-frequency grid lines
                for ((hz, _) in freqTickLayouts) {
                    val x = hzToX(hz)
                    drawLine(
                        color = colors.outlineVariant.copy(alpha = 0.22f),
                        start = Offset(x, plotTop),
                        end = Offset(x, plotBottom),
                        strokeWidth = 0.8.dp.toPx(),
                    )
                }

                // Optional linear-phase HPF vertical reference line
                if (hpfHz >= 35.0) {
                    val hx = hzToX(hpfHz)
                    drawLine(
                        color = colors.tertiary.copy(alpha = 0.6f),
                        start = Offset(hx, plotTop),
                        end = Offset(hx, plotBottom),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = gridDash,
                    )
                }

                clipRect(plotLeft, plotTop, plotRight, plotBottom) {
                    // 1. Stock dashed FIR curve
                    if (showStockCurve && freqsHz.size == stockDb.size && freqsHz.size >= 2) {
                        stockPath.rewind()
                        freqsHz.forEachIndexed { i, hz ->
                            val x = hzToX(hz)
                            val y = dbToY(stockDb[i].toFloat())
                            if (i == 0) stockPath.moveTo(x, y) else stockPath.lineTo(x, y)
                        }
                        drawPath(
                            path = stockPath,
                            color = colors.onSurfaceVariant.copy(alpha = 0.58f),
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = stockDash,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }

                    // 2. Active FIR curve + vertical gradient fill
                    if (freqsHz.size == activeDb.size && freqsHz.size >= 2) {
                        activePath.rewind()
                        fillPath.rewind()
                        freqsHz.forEachIndexed { i, hz ->
                            val x = hzToX(hz)
                            val y = dbToY(activeDb[i].toFloat())
                            if (i == 0) {
                                activePath.moveTo(x, y)
                                fillPath.moveTo(x, zeroY)
                                fillPath.lineTo(x, y)
                            } else {
                                activePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        fillPath.lineTo(hzToX(freqsHz.last()), zeroY)
                        fillPath.close()
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    colors.primary.copy(alpha = 0.22f),
                                    colors.primary.copy(alpha = 0.03f),
                                ),
                                startY = plotTop,
                                endY = plotBottom,
                            ),
                        )
                        drawPath(
                            path = activePath,
                            color = colors.primary,
                            style = Stroke(
                                width = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }

                // 3. Interactive draggable band nodes (anchored at each band's own target gain, matching AcdbIirResponseChart)
                if (isEditable) {
                    bandFreqsHz.forEachIndexed { idx, hz ->
                        val nx = hzToX(hz)
                        val nodeDb = baseBandDb.getOrElse(idx) { 0.0 } + bandDeltasDb.getOrElse(idx) { 0.0 }
                        val ny = dbToY(nodeDb.toFloat())
                        val isSelected = idx == selectedBandIndex
                        drawDaxChartNode(
                            center = Offset(nx, ny),
                            fillColor = if (isSelected) colors.primary else colors.secondary,
                            surfaceBg = colors.chartBackground,
                            contentColor = if (isSelected) colors.onPrimary else colors.onSecondary,
                            radiusPx = (if (isSelected) 8.5.dp else 7.dp).toPx(),
                            isSelected = isSelected,
                            isDragging = draggingIndex == idx,
                            labelLayout = bandNumberLayouts.getOrNull(idx),
                        )
                    }
                }

                // Y dB labels
                for ((db, layout) in dbTickLayouts) {
                    val y = dbToY(db)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            (plotLeft - layout.size.width - 6.dp.toPx()).coerceAtLeast(2f),
                            (y - layout.size.height / 2f).coerceIn(plotTop - 2f, plotBottom - layout.size.height + 2f),
                        ),
                    )
                }

                // X frequency labels
                var lastRight = Float.NEGATIVE_INFINITY
                for ((hz, layout) in freqTickLayouts) {
                    val x = hzToX(hz)
                    val left = (x - layout.size.width / 2f).coerceIn(plotLeft, plotRight - layout.size.width)
                    if (left > lastRight + 4.dp.toPx()) {
                        drawText(
                            textLayoutResult = layout,
                            topLeft = Offset(left, plotBottom + 6.dp.toPx()),
                        )
                        lastRight = left + layout.size.width
                    }
                }
            }

            // Always-visible native HUD pill header (matches AcdbSpeakerProtectionChart)
            DaxChartHud(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding),
            ) {
                val activeHud = hudOverride
                if (activeHud != null) {
                    DaxChartHudDot(colors.primary)
                    DaxChartHudText(activeHud, color = colors.onSurface)
                } else {
                    DaxChartHudDot(colors.primary)
                    DaxChartHudText(
                        String.format(Locale.US, "%d taps · %.2f ms", tapCount, groupDelayMs),
                        color = colors.onSurface,
                    )
                    if (hpfHz >= 35.0) {
                        DaxChartHudDot(colors.tertiary)
                        DaxChartHudText(
                            String.format(Locale.US, "HPF %.0f Hz", hpfHz),
                            color = colors.onSurfaceVariant,
                        )
                    } else if (flatBase) {
                        DaxChartHudDot(colors.secondary)
                        DaxChartHudText("0 dB", color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
