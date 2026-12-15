package com.nlsound.app

import com.daxtune.core.model.BassMbdrcBand
import com.daxtune.core.model.RegulatorBand
import com.nlsound.app.ui.infographics.adaptiveAxisTarget
import com.nlsound.app.ui.infographics.editThreshold
import com.nlsound.app.ui.screens.withEditedThreshold
import org.junit.Assert.assertEquals
import org.junit.Test

class DspChartSyncTest {
    private val regulator = RegulatorBand(1000, thresholdLowRaw = -488, thresholdHighRaw = -144, isolatedBand = true)
    private val band = BassMbdrcBand(
        enabled = true, thresh1Raw = -1200, gainLowRaw = 64, thresh2Raw = -960,
        thresh3Raw = -480, thresh4Raw = -160, gainHighRaw = -128,
        attackMs = 5, releaseMs = 120, postGainRaw = 32
    )

    @Test
    fun highDragPreservesIndependentLowAndIsolationUntilCrossing() {
        assertEquals(regulator.copy(thresholdHighRaw = -64), regulator.withEditedThreshold(true, -64))
        assertEquals(regulator.copy(thresholdHighRaw = 0), regulator.withEditedThreshold(true, 32))
        assertEquals(
            regulator.copy(thresholdLowRaw = -640, thresholdHighRaw = -640),
            regulator.withEditedThreshold(true, -800)
        )
    }

    @Test
    fun lowDragStopsAtHighAndPreservesImportedBandsOutsideTheScale() {
        assertEquals(regulator.copy(thresholdLowRaw = -144), regulator.withEditedThreshold(false, -48))
        assertEquals(regulator.copy(thresholdLowRaw = -960), regulator.withEditedThreshold(false, -1200))
        val imported = regulator.copy(thresholdLowRaw = -1600, thresholdHighRaw = -1120)
        assertEquals(imported, imported.withEditedThreshold(false, -640))
        assertEquals(imported.copy(thresholdHighRaw = -512), imported.withEditedThreshold(true, -512))
    }

    @Test
    fun mbdrcMovingAnInnerKneeOnlyPushesCrossedNeighbors() {
        assertEquals(band.copy(thresh2Raw = -320, thresh3Raw = -320), editThreshold(band, 1, -320))
        assertEquals(band.copy(thresh2Raw = -1040, thresh3Raw = -1040), editThreshold(band, 2, -1040))
        assertEquals(band.copy(thresh3Raw = -400), editThreshold(band, 2, -400))
    }

    @Test
    fun mbdrcEdgeDragsClampAndKeepKneesOrderedWithoutChangingGainOrTime() {
        assertEquals(
            band.copy(thresh1Raw = 0, thresh2Raw = 0, thresh3Raw = 0, thresh4Raw = 0),
            editThreshold(band, 0, 180)
        )
        assertEquals(
            band.copy(thresh1Raw = -1600, thresh2Raw = -1600, thresh3Raw = -1600, thresh4Raw = -1600),
            editThreshold(band, 3, -2200)
        )
    }

    @Test
    fun mbdrcScaleExpandsToThirtyAndWaitsForReleaseToShrink() {
        fun axis(previous: Float, peak: Float, dragging: Boolean) =
            adaptiveAxisTarget(previous, peak, listOf(12f, 18f, 30f), dragging, 0.5f, 2f)
        assertEquals(30f, axis(12f, 26f, true), 0f)
        assertEquals(30f, axis(30f, 8f, true), 0f)
        assertEquals(18f, axis(30f, 15f, false), 0f)
        assertEquals(12f, axis(30f, 8f, false), 0f)
    }
}
