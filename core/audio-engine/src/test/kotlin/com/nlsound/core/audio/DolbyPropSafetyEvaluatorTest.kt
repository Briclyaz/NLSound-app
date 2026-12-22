package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DolbyPropSafetyEvaluatorTest {

    private fun entry(
        key: String,
        isAlive: Boolean,
        liveValue: String?,
        origin: PropValueOrigin = PropValueOrigin.EXTERNAL_MODULE,
    ) = PropTruthEntry(
        key = key,
        isAlive = isAlive,
        liveValue = liveValue,
        valueOrigin = origin,
    )

    private fun report(
        isComplete: Boolean = true,
        vararg entries: PropTruthEntry,
    ) = PropTruthReport(
        isComplete = isComplete,
        entries = entries.associateBy { it.key },
    )

    @Test
    fun `returns empty when propTruth is null or incomplete`() {
        val incomplete = report(
            isComplete = false,
            entry(DolbyPropSafetyEvaluator.PROP_MMAP_EXCLUSIVE_POLICY, true, "3", PropValueOrigin.EXTERNAL_MODULE),
            entry(DolbyPropSafetyEvaluator.PROP_IGNORE_EFFECTS, true, "true", PropValueOrigin.EXTERNAL_MODULE),
        )
        assertEquals(DolbyPropSafetyVerdict(), DolbyPropSafetyEvaluator.evaluate(null, effectAttached = false, dolbyPresentOnDevice = true))
        assertEquals(DolbyPropSafetyVerdict(), DolbyPropSafetyEvaluator.evaluate(incomplete, effectAttached = false, dolbyPresentOnDevice = true))
    }

    @Test
    fun `legacy hifi and pathdelay props are never flagged`() {
        val r = report(
            isComplete = true,
            entry("persist.audio.hifi.int_codec", true, "true", PropValueOrigin.NLSOUND_MODULE),
            entry("persist.vendor.audio.hifi.int_codec", true, "true", PropValueOrigin.NLSOUND_MODULE),
            entry("vendor.audio.playback.dsp.pathdelay", true, "false", PropValueOrigin.NLSOUND_MODULE),
        )
        val verdict = DolbyPropSafetyEvaluator.evaluate(r, effectAttached = true, dolbyPresentOnDevice = true)
        assertTrue(verdict.bypassProps.isEmpty())
        assertTrue(verdict.blockingProps.isEmpty())
    }

    @Test
    fun `mmap policy 2 is ignored and 3 is flagged only for live non-stock overrides`() {
        val safeStock = report(
            isComplete = true,
            entry(DolbyPropSafetyEvaluator.PROP_MMAP_POLICY, true, "2", PropValueOrigin.EXTERNAL_MODULE),
            entry(DolbyPropSafetyEvaluator.PROP_MMAP_EXCLUSIVE_POLICY, true, "3", PropValueOrigin.BUILD_PROP),
        )
        assertTrue(DolbyPropSafetyEvaluator.evaluate(safeStock, true, true).bypassProps.isEmpty())

        val deadOverride = report(
            isComplete = true,
            entry(DolbyPropSafetyEvaluator.PROP_MMAP_EXCLUSIVE_POLICY, false, "3", PropValueOrigin.EXTERNAL_MODULE),
        )
        assertTrue(DolbyPropSafetyEvaluator.evaluate(deadOverride, true, true).bypassProps.isEmpty())

        val liveOverride = report(
            isComplete = true,
            entry(DolbyPropSafetyEvaluator.PROP_MMAP_EXCLUSIVE_POLICY, true, "3", PropValueOrigin.EXTERNAL_MODULE),
            entry(DolbyPropSafetyEvaluator.PROP_MMAP_POLICY, true, "3", PropValueOrigin.NLSOUND_MODULE),
        )
        assertEquals(
            listOf("aaudio.mmap_exclusive_policy=3", "aaudio.mmap_policy=3"),
            DolbyPropSafetyEvaluator.evaluate(liveOverride, true, true).bypassProps,
        )
    }

    @Test
    fun `blocking props check ignore_effects, oplus effect type, and vendor dax version`() {
        val r = report(
            isComplete = true,
            entry(DolbyPropSafetyEvaluator.PROP_IGNORE_EFFECTS, true, "true", PropValueOrigin.EXTERNAL_MODULE),
            entry(DolbyPropSafetyEvaluator.PROP_OPLUS_EFFECT_TYPE, true, "oreality", PropValueOrigin.BUILD_PROP),
            entry(DolbyPropSafetyEvaluator.PROP_VENDOR_DAX_VERSION, true, "none", PropValueOrigin.BUILD_PROP),
        )
        assertEquals(
            listOf("ro.audio.ignore_effects=true", "ro.oplus.audio.effect.type=oreality", "ro.vendor.dolby.dax.version=none"),
            DolbyPropSafetyEvaluator.evaluate(r, effectAttached = false, dolbyPresentOnDevice = true).blockingProps,
        )
        assertEquals(
            listOf("ro.audio.ignore_effects=true"),
            DolbyPropSafetyEvaluator.evaluate(r, effectAttached = true, dolbyPresentOnDevice = false).blockingProps,
        )
    }

    @Test
    fun `external module origin is annotated with moduleId in formatted detail and findings`() {
        val r = report(
            isComplete = true,
            PropTruthEntry(
                key = DolbyPropSafetyEvaluator.PROP_MMAP_EXCLUSIVE_POLICY,
                isAlive = true,
                liveValue = "3",
                valueOrigin = PropValueOrigin.EXTERNAL_MODULE,
                originDetail = "bad_audio_mod",
            ),
            PropTruthEntry(
                key = DolbyPropSafetyEvaluator.PROP_IGNORE_EFFECTS,
                isAlive = true,
                liveValue = "true",
                valueOrigin = PropValueOrigin.EXTERNAL_MODULE,
                originDetail = "bad_audio_mod",
            ),
        )
        val verdict = DolbyPropSafetyEvaluator.evaluate(r, effectAttached = true, dolbyPresentOnDevice = true)
        assertEquals(listOf("aaudio.mmap_exclusive_policy=3 [bad_audio_mod]"), verdict.bypassProps)
        assertEquals(listOf("ro.audio.ignore_effects=true [bad_audio_mod]"), verdict.blockingProps)
        assertEquals(2, verdict.findings.size)
        assertEquals(PropValueOrigin.EXTERNAL_MODULE, verdict.findings.first().valueOrigin)
        assertEquals("bad_audio_mod", verdict.findings.first().originDetail)
    }
}
