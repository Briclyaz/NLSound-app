package com.nlsound.app.ui.infographics

import com.daxtune.core.model.ComplexEqEngine

internal val complexEqAxisStepsDb = listOf(12f, 18f, ComplexEqEngine.MAX_GAIN_DB)

/** Discrete hysteresis, kept independent of animation and geometry for deterministic boundaries. */
internal fun adaptiveAxisTarget(
    previousBound: Float,
    peakValue: Float,
    steps: List<Float>,
    isGestureActive: Boolean,
    expandMargin: Float,
    shrinkMargin: Float
): Float {
    val peak = if (peakValue.isNaN()) 0f else peakValue.coerceAtLeast(0f)
    var index = steps.indexOfFirst { it >= previousBound }.let {
        if (it < 0) steps.lastIndex else it
    }
    while (index < steps.lastIndex && peak > steps[index] - expandMargin) index++
    if (!isGestureActive) {
        while (index > 0 && peak < steps[index - 1] - shrinkMargin) index--
    }
    return steps[index]
}

// Leave extra room before shrinking so a peak near a boundary cannot toggle the scale.
internal fun complexEqAxisTarget(previousDb: Float, peakDb: Float, gestureActive: Boolean): Float =
    adaptiveAxisTarget(previousDb, peakDb, complexEqAxisStepsDb, gestureActive, expandMargin = 0.5f, shrinkMargin = 2f)

// Use only pointer displacement. An animating scale must not move a stationary finger's gain.
internal fun complexEqDragGainDb(gainDb: Float, dyPx: Float, plotHeightPx: Float, axisDb: Float): Float =
    (gainDb - dyPx / plotHeightPx * (2f * axisDb))
        .coerceIn(ComplexEqEngine.MIN_GAIN_DB, ComplexEqEngine.MAX_GAIN_DB)
