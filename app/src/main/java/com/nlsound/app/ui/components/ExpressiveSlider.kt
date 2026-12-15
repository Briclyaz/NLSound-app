package com.nlsound.app.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.theme.AppUiStyle
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.LocalUiStyle
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SliderDefaults as MiuixSliderDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private sealed interface SliderGestureMode {
    data class Tap(val x: Float) : SliderGestureMode
    data class Drag(val x: Float) : SliderGestureMode
    data object Cancelled : SliderGestureMode
}

/**
 * DaxTune's magnetic slider. Coarse steps latch until the finger moves 58% of a step.
 * Fine ranges follow the finger with optional zero attraction. [safeCapValue] marks the
 * hardware threshold. Dolby uses the same gesture handler in both themes.
 */
@Composable
fun ExpressiveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0,
    safeCapValue: Float? = null,
    bipolar: Boolean? = null,
    useNativeMiuix: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val statusPalette = LocalStatusPalette.current
    if (useNativeMiuix && LocalUiStyle.current == AppUiStyle.MIUIX) {
        val clampedMiuix = value.coerceIn(valueRange.start, valueRange.endInclusive)
        val isAboveCapMiuix = safeCapValue != null && clampedMiuix > safeCapValue + 0.01f
        val keyPts = remember(steps) {
            if (steps in 1..12) {
                val count = steps + 1
                List(count + 1) { idx -> idx.toFloat() / count.toFloat() }
            } else {
                null
            }
        }
        MiuixSlider(
            value = clampedMiuix,
            onValueChange = { raw ->
                val snapped = if (steps > 0) {
                    val stepSpan = (valueRange.endInclusive - valueRange.start) / (steps + 1)
                    if (stepSpan > 0f) {
                        val idx = ((raw - valueRange.start) / stepSpan).roundToInt().coerceIn(0, steps + 1)
                        (valueRange.start + idx * stepSpan).coerceIn(valueRange.start, valueRange.endInclusive)
                    } else raw
                } else raw
                onValueChange(snapped)
            },
            modifier = modifier.fillMaxWidth(),
            enabled = enabled,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished,
            colors = MiuixSliderDefaults.sliderColors(
                foregroundColor = if (isAboveCapMiuix) statusPalette.warn else MiuixTheme.colorScheme.primary,
            ),
            showKeyPoints = keyPts != null,
            keyPoints = keyPts,
        )
        return
    }
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val externalFrac = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
    val isBipolar = bipolar ?: (valueRange.start < 0f && valueRange.endInclusive > 0f)
    val zeroFrac = if (isBipolar) ((0f - valueRange.start) / span).coerceIn(0f, 1f) else 0f
    val safeCapFrac = safeCapValue?.let { ((it - valueRange.start) / span).coerceIn(0f, 1f) }
    val isDiscreteMagnetic = steps in 1..16

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentValueRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentIsBipolar by rememberUpdatedState(isBipolar)
    val currentZeroFrac by rememberUpdatedState(zeroFrac)
    val currentIsDiscrete by rememberUpdatedState(isDiscreteMagnetic)
    val currentHaptics by rememberUpdatedState(haptics)

    var isInteracting by remember { mutableStateOf(false) }
    var lastExternalChangeMs by remember { mutableLongStateOf(0L) }
    var lastNotifiedValue by remember(valueRange, steps) { mutableFloatStateOf(clamped) }

    var baseMag by remember { mutableFloatStateOf(externalFrac) }
    val hopOffset = remember { Animatable(0f) }
    val edgeStretch = remember { Animatable(0f) }

    val hapticBucketCount = when {
        steps > 0 -> (steps + 1).coerceAtMost(48)
        span <= 32f -> span.roundToInt().coerceAtLeast(1)
        else -> 24
    }
    var lastHapticBucket by remember(valueRange, steps) {
        mutableIntStateOf((externalFrac * hapticBucketCount).roundToInt())
    }
    val currentHapticBucketCount by rememberUpdatedState(hapticBucketCount)

    // Glide on reset or band changes. Follow a stream of updates without restarting a spring per frame.
    LaunchedEffect(externalFrac, isInteracting) {
        if (isInteracting) return@LaunchedEffect
        lastNotifiedValue = clamped
        lastHapticBucket = (externalFrac * hapticBucketCount).roundToInt()
        // A tap or release has already started its own spring toward this value.
        if (baseMag == externalFrac) return@LaunchedEffect
        val now = SystemClock.uptimeMillis()
        val isStreaming = now - lastExternalChangeMs < 60L
        lastExternalChangeMs = now
        val curVis = (baseMag + hopOffset.value).coerceIn(0f, 1f)
        baseMag = externalFrac
        if (isStreaming || abs(curVis - externalFrac) <= 0.0005f) {
            hopOffset.snapTo(0f)
        } else {
            hopOffset.snapTo(curVis - externalFrac)
            hopOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 750f),
            )
        }
    }

    val thumbWidth by animateDpAsState(
        targetValue = if (isInteracting) 2.5.dp else 4.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderThumbW",
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isInteracting) 44.dp else 36.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderThumbH",
    )
    val baseTrackHeight by animateDpAsState(
        targetValue = if (isInteracting) 21.dp else 18.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderTrackH",
    )

    val isAboveSafeCap = safeCapValue != null && clamped > safeCapValue + 0.01f
    val colors = SliderDefaults.colors()
    val activeTrackColor = when {
        !enabled -> colors.disabledActiveTrackColor
        isAboveSafeCap -> statusPalette.warn
        else -> colors.activeTrackColor
    }
    val inactiveTrackColor = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor
    val thumbColor = when {
        !enabled -> colors.disabledThumbColor
        isAboveSafeCap -> statusPalette.warn
        else -> colors.thumbColor
    }
    val activeTickColor = if (enabled) colors.activeTickColor else colors.disabledActiveTickColor
    val inactiveTickColor = if (enabled) colors.inactiveTickColor else colors.disabledInactiveTickColor

    val trackPadPx = with(density) { 10.dp.toPx() }
    val dragStartSlopPx = with(density) { 4.dp.toPx() }
    val maxStretchPx = with(density) { 8.dp.toPx() }
    val gapPx = with(density) { 6.dp.toPx() }
    val innerCornerPx = with(density) { 4.dp.toPx() }
    val tickRadiusPx = with(density) { 1.8.dp.toPx() }
    val zeroMarkerRadiusPx = with(density) { 2.dp.toPx() }
    val trackPath = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                if (!enabled) disabled()
                setProgress { target ->
                    if (!currentEnabled) return@setProgress false
                    val rangeSpan = (currentValueRange.endInclusive - currentValueRange.start).coerceAtLeast(0.0001f)
                    val targetFrac = ((target - currentValueRange.start) / rangeSpan).coerceIn(0f, 1f)
                    val snapped = snapFractionToValue(targetFrac, currentValueRange, currentSteps)
                    currentOnValueChange(snapped)
                    currentOnFinished?.invoke()
                    true
                }
            }
            .pointerInput(Unit) {
                var hopJob: Job? = null
                var releaseStretchJob: Job? = null

                fun xToRawFraction(x: Float): Float {
                    val usable = (size.width - trackPadPx * 2f).coerceAtLeast(1f)
                    return (x - trackPadPx) / usable
                }

                fun smoothTransitionTo(
                    newTarget: Float,
                    stiffness: Float,
                    dampingRatio: Float = Spring.DampingRatioNoBouncy,
                    initialVelocity: Float = 0f
                ) {
                    val oldVis = (baseMag + hopOffset.value).coerceIn(0f, 1f)
                    baseMag = newTarget
                    val delta = oldVis - newTarget
                    hopJob?.cancel()
                    if (abs(delta) < 0.0005f) {
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            hopOffset.snapTo(0f)
                        }
                        return
                    }
                    hopJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        hopOffset.snapTo(delta)
                        hopOffset.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = dampingRatio,
                                stiffness = stiffness
                            ),
                            initialVelocity = initialVelocity.coerceIn(-4f, 4f)
                        )
                    }
                }

                fun emitFromFraction(fraction: Float): Float {
                    val range = currentValueRange
                    val rangeSpan = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
                    val snappedVal = snapFractionToValue(fraction, range, currentSteps)
                    val snappedFrac = ((snappedVal - range.start) / rangeSpan).coerceIn(0f, 1f)
                    val bucket = (snappedFrac * currentHapticBucketCount).roundToInt()
                    if (bucket != lastHapticBucket) {
                        lastHapticBucket = bucket
                        currentHaptics.tick()
                    }
                    if (abs(snappedVal - lastNotifiedValue) > 0.0001f) {
                        lastNotifiedValue = snappedVal
                        currentOnValueChange(snappedVal)
                    }
                    return snappedFrac
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture

                    val downPos = down.position
                    val pointerId = down.id
                    val verticalSlop = viewConfiguration.touchSlop
                    var lastX = downPos.x

                    val mode: SliderGestureMode = withTimeoutOrNull(45L) {
                        var detected: SliderGestureMode? = null
                        while (detected == null) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                detected = SliderGestureMode.Cancelled
                                break
                            }
                            lastX = change.position.x
                            if (change.changedToUp()) {
                                detected = SliderGestureMode.Tap(downPos.x)
                                break
                            }
                            if (change.isConsumed) {
                                detected = SliderGestureMode.Cancelled
                                break
                            }
                            val dx = change.position.x - downPos.x
                            val dy = change.position.y - downPos.y
                            if (abs(dy) > verticalSlop && abs(dy) > abs(dx) * 1.15f) {
                                detected = SliderGestureMode.Cancelled
                                break
                            }
                            if (abs(dx) > dragStartSlopPx && abs(dx) >= abs(dy)) {
                                change.consume()
                                detected = SliderGestureMode.Drag(change.position.x)
                                break
                            }
                        }
                        detected
                    } ?: SliderGestureMode.Drag(lastX)

                    when (mode) {
                        SliderGestureMode.Cancelled -> return@awaitEachGesture

                        is SliderGestureMode.Tap -> {
                            val fraction = xToRawFraction(mode.x).coerceIn(0f, 1f)
                            val snappedFrac = emitFromFraction(
                                applyBipolarZeroMagnet(fraction, !currentIsDiscrete && currentIsBipolar, currentZeroFrac),
                            )
                            currentOnFinished?.invoke()
                            smoothTransitionTo(
                                newTarget = snappedFrac,
                                stiffness = 850f,
                                dampingRatio = if (currentIsDiscrete) 0.58f else Spring.DampingRatioNoBouncy,
                            )
                        }

                        is SliderGestureMode.Drag -> {
                            isInteracting = true
                            releaseStretchJob?.cancel()
                            var latchedStepIdx = -1
                            var finalSnappedFrac = (baseMag + hopOffset.value).coerceIn(0f, 1f)
                            var lastVelocityFrac = 0f
                            val usablePx = (size.width - trackPadPx * 2f).coerceAtLeast(1f)

                            fun processFingerX(x: Float, isFirst: Boolean) {
                                val rawFrac = xToRawFraction(x)
                                val over = when {
                                    rawFrac < 0f -> rawFrac
                                    rawFrac > 1f -> rawFrac - 1f
                                    else -> 0f
                                }
                                val targetStretch = if (over == 0f) 0f else {
                                    val mag = abs(over)
                                    sign(over) * (1f - 1f / (1f + mag * 2.4f))
                                }
                                if (over != 0f || edgeStretch.value != 0f) {
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) { edgeStretch.snapTo(targetStretch) }
                                }

                                val clampedFrac = rawFrac.coerceIn(0f, 1f)
                                if (currentIsDiscrete) {
                                    val segments = currentSteps + 1
                                    val previous = latchedStepIdx
                                    latchedStepIdx = magneticSliderStep(clampedFrac, segments, previous)
                                    finalSnappedFrac = emitFromFraction(latchedStepIdx.toFloat() / segments)
                                    val magTarget = magneticSliderPosition(clampedFrac, segments, latchedStepIdx)
                                    if (latchedStepIdx != previous) {
                                        smoothTransitionTo(
                                            newTarget = magTarget,
                                            stiffness = 1300f,
                                            dampingRatio = 0.62f,
                                            initialVelocity = lastVelocityFrac,
                                        )
                                    } else {
                                        baseMag = magTarget
                                    }
                                } else {
                                    val directFrac = applyBipolarZeroMagnet(clampedFrac, currentIsBipolar, currentZeroFrac)
                                    finalSnappedFrac = emitFromFraction(directFrac)
                                    val curVis = (baseMag + hopOffset.value).coerceIn(0f, 1f)
                                    if (isFirst && abs(curVis - directFrac) > 0.04f) {
                                        smoothTransitionTo(directFrac, stiffness = 1400f)
                                    } else {
                                        hopJob?.cancel()
                                        baseMag = directFrac
                                        if (hopOffset.value != 0f) {
                                            scope.launch(start = CoroutineStart.UNDISPATCHED) { hopOffset.snapTo(0f) }
                                        }
                                    }
                                }
                            }

                            processFingerX(mode.x, isFirst = true)
                            var lastMoveX = mode.x
                            var lastMoveTime = SystemClock.uptimeMillis()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (change.changedToUpIgnoreConsumed()) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                    lastVelocityFrac = sliderVelocityFraction(
                                        change.position.x - lastMoveX, change.uptimeMillis - lastMoveTime, usablePx,
                                    )
                                    lastMoveX = change.position.x
                                    lastMoveTime = change.uptimeMillis
                                    processFingerX(change.position.x, isFirst = false)
                                }
                            } finally {
                                isInteracting = false
                                currentOnFinished?.invoke()
                                releaseStretchJob?.cancel()
                                releaseStretchJob = scope.launch {
                                    edgeStretch.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 650f),
                                    )
                                }
                                smoothTransitionTo(
                                    newTarget = finalSnappedFrac,
                                    stiffness = 950f,
                                    dampingRatio = if (currentIsDiscrete) 0.5f else Spring.DampingRatioNoBouncy,
                                    initialVelocity = if (currentIsDiscrete) lastVelocityFrac else 0f,
                                )
                            }
                        }
                    }
                }
            },
    ) {
        val stretch = edgeStretch.value
        val leftStretch = (-stretch).coerceAtLeast(0f) * maxStretchPx
        val rightStretch = stretch.coerceAtLeast(0f) * maxStretchPx

        val leftEdge = (trackPadPx - leftStretch).coerceAtLeast(2f)
        val rightEdge = (size.width - trackPadPx + rightStretch).coerceAtMost(size.width - 2f)
        val trackSpan = (rightEdge - leftEdge).coerceAtLeast(1f)

        val thumbW = thumbWidth.toPx()
        val thumbH = thumbHeight.toPx()
        val trackH = (baseTrackHeight.toPx() - abs(stretch) * 2.5.dp.toPx()).coerceAtLeast(12.dp.toPx())
        val outerCorner = trackH / 2f
        val centerY = size.height / 2f
        val trackTop = centerY - trackH / 2f
        val trackBottom = centerY + trackH / 2f

        val frac = (baseMag + hopOffset.value).coerceIn(0f, 1f)
        val thumbCenterX = leftEdge + frac * trackSpan
        val halfGap = thumbW / 2f + gapPx
        val leftSegmentEnd = (thumbCenterX - halfGap).coerceIn(leftEdge, rightEdge)
        val rightSegmentStart = (thumbCenterX + halfGap).coerceIn(leftEdge, rightEdge)

        fun drawSegment(
            startX: Float,
            endX: Float,
            leftRadius: Float,
            rightRadius: Float,
            color: Color
        ) {
            if (endX - startX < 1.5f) return
            trackPath.rewind()
            trackPath.addRoundRect(
                RoundRect(
                    rect = Rect(startX, trackTop, endX, trackBottom),
                    topLeft = CornerRadius(leftRadius, leftRadius),
                    bottomLeft = CornerRadius(leftRadius, leftRadius),
                    topRight = CornerRadius(rightRadius, rightRadius),
                    bottomRight = CornerRadius(rightRadius, rightRadius)
                )
            )
            drawPath(path = trackPath, color = color)
        }

        if (isBipolar) {
            drawSegment(leftEdge, leftSegmentEnd, outerCorner, innerCornerPx, inactiveTrackColor)
            drawSegment(rightSegmentStart, rightEdge, innerCornerPx, outerCorner, inactiveTrackColor)

            val zeroX = leftEdge + zeroFrac * trackSpan
            if (frac > zeroFrac + 0.002f) {
                val fillEnd = leftSegmentEnd
                if (fillEnd > zeroX + 1f) {
                    val leftR = if (zeroX <= leftEdge + 2f) outerCorner else 2.dp.toPx()
                    drawSegment(zeroX, fillEnd, leftR, innerCornerPx, activeTrackColor)
                }
            } else if (frac < zeroFrac - 0.002f) {
                val fillStart = rightSegmentStart
                if (zeroX > fillStart + 1f) {
                    val rightR = if (zeroX >= rightEdge - 2f) outerCorner else 2.dp.toPx()
                    drawSegment(fillStart, zeroX, innerCornerPx, rightR, activeTrackColor)
                }
            }
            if (abs(thumbCenterX - zeroX) > halfGap + zeroMarkerRadiusPx * 2f) {
                drawCircle(color = inactiveTickColor.copy(alpha = 0.55f), radius = zeroMarkerRadiusPx, center = Offset(zeroX, centerY))
            }
        } else {
            drawSegment(leftEdge, leftSegmentEnd, outerCorner, innerCornerPx, activeTrackColor)
            drawSegment(rightSegmentStart, rightEdge, innerCornerPx, outerCorner, inactiveTrackColor)
        }

        // Optional Expert safety zone indicator notch
        if (safeCapFrac != null && safeCapFrac in 0.05f..0.95f) {
            val sx = leftEdge + safeCapFrac * trackSpan
            if (abs(thumbCenterX - sx) > halfGap + 4f) {
                drawLine(
                    color = statusPalette.warn.copy(alpha = 0.8f),
                    start = Offset(sx, trackTop - 3.dp.toPx()),
                    end = Offset(sx, trackBottom + 3.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                )
            }
        }

        if (isDiscreteMagnetic) {
            val segments = steps + 1
            for (i in 0..segments) {
                val tickFrac = i.toFloat() / segments.toFloat()
                val tx = (leftEdge + tickFrac * trackSpan).coerceIn(leftEdge + outerCorner * 0.65f, rightEdge - outerCorner * 0.65f)
                if (tx > leftSegmentEnd - tickRadiusPx && tx < rightSegmentStart + tickRadiusPx) continue
                val isActive = if (isBipolar) {
                    val lo = minOf(zeroFrac, frac)
                    val hi = maxOf(zeroFrac, frac)
                    tickFrac in lo..hi
                } else {
                    tickFrac < frac
                }
                drawCircle(
                    color = (if (isActive) activeTickColor else inactiveTickColor).copy(alpha = 0.62f),
                    radius = tickRadiusPx,
                    center = Offset(tx, centerY),
                )
            }
        }

        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(thumbCenterX - thumbW / 2f, centerY - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
        )
    }
}

// Keep the current tick through the midpoint to prevent chatter on tiny reversals.
internal fun magneticSliderStep(fraction: Float, segments: Int, previous: Int): Int {
    val nearest = (fraction * segments).roundToInt().coerceIn(0, segments)
    if (previous !in 0..segments || nearest == previous) return nearest
    val stepWidth = 1f / segments
    return if (abs(fraction - previous.toFloat() / segments) > 0.58f * stepWidth) nearest else previous
}

// The thumb can move 17% of a step without changing the value sent to the DSP.
internal fun magneticSliderPosition(fraction: Float, segments: Int, step: Int): Float {
    val tick = step.toFloat() / segments
    val halfStep = 0.5f / segments
    val u = ((fraction - tick) / halfStep).coerceIn(-1f, 1f)
    return (tick + halfStep * 0.34f * u * u * u).coerceIn(0f, 1f)
}

internal fun sliderVelocityFraction(dx: Float, elapsedMs: Long, trackWidthPx: Float): Float =
    (dx / elapsedMs.coerceAtLeast(1L) * 1000f / trackWidthPx.coerceAtLeast(1f)).coerceIn(-4f, 4f)

internal fun snapFractionToValue(
    clampedFrac: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
): Float {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val raw = valueRange.start + clampedFrac * span
    return if (steps > 0) {
        val segments = steps + 1
        val idx = (clampedFrac * segments).roundToInt().coerceIn(0, segments)
        (valueRange.start + (idx.toFloat() / segments.toFloat()) * span)
            .coerceIn(valueRange.start, valueRange.endInclusive)
    } else {
        raw.coerceIn(valueRange.start, valueRange.endInclusive)
    }
}

internal fun applyBipolarZeroMagnet(
    frac: Float,
    isBipolar: Boolean,
    zeroFrac: Float,
): Float {
    if (!isBipolar) return frac
    val dist = frac - zeroFrac
    val snapDeadzone = 0.012f
    if (abs(dist) <= snapDeadzone) return zeroFrac
    val pullZone = 0.036f
    if (abs(dist) < pullZone) {
        val u = ((abs(dist) - snapDeadzone) / (pullZone - snapDeadzone)).coerceIn(0f, 1f)
        return (zeroFrac + sign(dist) * u * u * pullZone).coerceIn(0f, 1f)
    }
    return frac
}
