package com.nlsound.app

import com.daxtune.core.model.ComplexEqEditMode
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.ComplexEqTuningState
import com.nlsound.app.ui.infographics.complexEqAxisTarget
import com.nlsound.app.ui.infographics.complexEqDragGainDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComplexEqSyncTest {
    @Test
    fun scaleExpandsWhileDraggingAndShrinksOnlyAfterRelease() {
        assertEquals(12f, complexEqAxisTarget(12f, 11.5f, true), 0f)
        assertEquals(18f, complexEqAxisTarget(12f, 11.6f, true), 0f)
        assertEquals(24f, complexEqAxisTarget(12f, 17.6f, true), 0f)
        assertEquals(24f, complexEqAxisTarget(24f, 0f, true), 0f)
        assertEquals(24f, complexEqAxisTarget(24f, 16f, false), 0f)
        assertEquals(18f, complexEqAxisTarget(24f, 15.9f, false), 0f)
        assertEquals(18f, complexEqAxisTarget(18f, 10f, false), 0f)
        assertEquals(12f, complexEqAxisTarget(24f, 9.9f, false), 0f)
    }

    @Test
    fun onlyPointerDisplacementChangesGainWhenScaleAnimates() {
        val first = complexEqDragGainDb(10f, -10f, 120f, 12f)
        assertEquals(12f, first, 0.001f)
        val held = complexEqDragGainDb(first, 0f, 120f, 16.5f)
        assertEquals(first, held, 0f)
        val moved = complexEqDragGainDb(held, -20f, 120f, 18f)
        assertEquals(18f, moved, 0.001f)
        assertEquals(24f, complexEqDragGainDb(moved, -20f, 120f, 24f), 0f)
        assertEquals(-24f, complexEqDragGainDb(moved, 120f, 120f, 24f), 0f)
    }

    @Test
    fun autoEqAndSavedProfileKeepFullGainAndPreamp() {
        val imported = ComplexEqEngine.parseAutoEqText(
            "Preamp: -24 dB\nFilter 1: ON PK Fc 1000 Hz Gain +24 dB Q 1.41"
        )
        val state = ComplexEqTuningState(preampDb = requireNotNull(imported.preampDb), filters = imported.filters)
        val stored = ComplexEqEngine.serializeStore(mapOf("speaker" to state))
        val restored = ComplexEqEngine.deserializeStore(stored).getValue("speaker")
        assertEquals(-24f, restored.preampDb, 0f)
        assertEquals(24f, restored.filters.single().gainDb, 0f)
        val exported = ComplexEqEngine.parseAutoEqText(ComplexEqEngine.toAutoEqText(restored))
        assertEquals(-24f, requireNotNull(exported.preampDb), 0f)
        assertEquals(24f, exported.filters.single().gainDb, 0f)
    }

    @Test
    fun autoPreampCompensatesFullScaleDrawOnBothChannels() {
        val state = ComplexEqTuningState(
            mode = ComplexEqEditMode.DRAW,
            drawLeftDb = List(ComplexEqEngine.BIN_COUNT) { 24f },
            drawLinked = true,
        )
        val preamp = ComplexEqEngine.suggestAutoPreampDb(state)
        assertEquals(-24f, preamp, 0f)
        val result = ComplexEqEngine.compile(state.copy(preampDb = preamp))
        assertEquals(ComplexEqEngine.BIN_COUNT, result.leftDb.size)
        assertEquals(result.leftDb, result.rightDb)
        assertTrue(result.leftDb.all { it in -0.01f..0.01f })
    }
}
