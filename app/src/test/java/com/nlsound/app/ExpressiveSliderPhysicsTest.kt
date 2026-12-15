package com.nlsound.app

import com.nlsound.app.ui.components.applyBipolarZeroMagnet
import com.nlsound.app.ui.components.magneticSliderPosition
import com.nlsound.app.ui.components.magneticSliderStep
import com.nlsound.app.ui.components.sliderVelocityFraction
import com.nlsound.app.ui.components.snapFractionToValue
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpressiveSliderPhysicsTest {
    @Test
    fun detentHoldsAcrossMidpointInBothDirections() {
        // Four intervals. From the second tick (0.25), switch above 0.395 and back below 0.355.
        var step = magneticSliderStep(0.25f, 4, -1)
        assertEquals(1, step)
        for ((finger, expected) in listOf(0.39f to 1, 0.40f to 2, 0.36f to 2, 0.35f to 1)) {
            step = magneticSliderStep(finger, 4, step)
            assertEquals(expected, step)
            assertEquals(expected * 3f, snapFractionToValue(step / 4f, 0f..12f, 3), 0.0001f)
        }
    }

    @Test
    fun fastSwipesCanSkipTicksAndReachBothEnds() {
        for (segments in 2..17) {
            assertEquals(segments, magneticSliderStep(1f, segments, 0))
            assertEquals(0, magneticSliderStep(0f, segments, segments))
            for (tick in 0..segments) {
                val fraction = tick.toFloat() / segments
                assertEquals(tick, magneticSliderStep(fraction, segments, -1))
                assertEquals(fraction, magneticSliderPosition(fraction, segments, tick), 0.0001f)
            }
        }
    }

    @Test
    fun visualDeflectionIsCubicAndLimitedToSeventeenPercentOfOneStep() {
        val step = 0.25f
        val limit = 0.17f * step
        assertEquals(0.5f + limit / 8f, magneticSliderPosition(0.5f + step / 4f, 4, 2), 0.0001f)
        assertEquals(0.5f + limit, magneticSliderPosition(0.64f, 4, 2), 0.0001f)
        assertEquals(0.5f - limit, magneticSliderPosition(0.36f, 4, 2), 0.0001f)
    }

    @Test
    fun velocityPreservesDirectionAndLimitsOvershootOnShortFrames() {
        assertEquals(1f, sliderVelocityFraction(10f, 20L, 500f), 0.0001f)
        assertEquals(-1f, sliderVelocityFraction(-10f, 20L, 500f), 0.0001f)
        assertEquals(4f, sliderVelocityFraction(50f, 0L, 500f), 0.0001f)
        assertEquals(-4f, sliderVelocityFraction(-50f, 1L, 500f), 0.0001f)
    }

    @Test
    fun preampAttractsNearItsAsymmetricZeroWhileLogFrequencyStaysLinear() {
        val zero = 24f / 36f
        for (finger in listOf(zero - 0.01f, zero + 0.01f)) {
            val snapped = applyBipolarZeroMagnet(finger, true, zero)
            assertEquals(0f, snapFractionToValue(snapped, -24f..12f, 0), 0.0001f)
            assertEquals(finger, applyBipolarZeroMagnet(finger, false, zero), 0.0001f)
        }
        assertEquals(zero + 0.009f, applyBipolarZeroMagnet(zero + 0.024f, true, zero), 0.0001f)
        assertEquals(0.8f, applyBipolarZeroMagnet(0.8f, true, zero), 0.0001f)
    }

    @Test
    fun fineEqualizerRangeKeepsItsHalfDecibelStepsAndLimits() {
        val range = -12f..12f
        assertEquals(-12f, snapFractionToValue(0f, range, 47), 0.0001f)
        assertEquals(-0.5f, snapFractionToValue(0.48f, range, 47), 0.0001f)
        assertEquals(0.5f, snapFractionToValue(0.52f, range, 47), 0.0001f)
        assertEquals(12f, snapFractionToValue(1f, range, 47), 0.0001f)
    }
}
