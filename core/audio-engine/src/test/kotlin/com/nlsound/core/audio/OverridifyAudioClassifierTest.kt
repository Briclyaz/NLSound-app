package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverridifyAudioClassifierTest {

    @Test
    fun `isAudioProperty catches vendor keys and binary hits while filtering video noise`() {
        assertTrue(OverridifyAudioClassifier.isAudioProperty("persist.vendor.oplus.holoaudio.enable"))
        assertTrue(OverridifyAudioClassifier.isAudioProperty("af.resampler.quality"))
        assertTrue(OverridifyAudioClassifier.isAudioProperty("ro.bluetooth.a2dp_offload.supported"))
        assertFalse(OverridifyAudioClassifier.isAudioProperty("vendor.dolby_vision.enable"))
        assertFalse(OverridifyAudioClassifier.isAudioProperty("persist.camera.eis.enable"))
        assertFalse(OverridifyAudioClassifier.isAudioProperty("init.svc.audioserver"))

        val entry = PropTruthEntry(
            key = "persist.vendor.custom.flag",
            isAlive = true,
            hits = listOf(
                PropBinaryHit(
                    binaryPath = "/vendor/lib64/libar-pal.so",
                    binaryName = "libar-pal.so",
                    hookSource = PropHookSource.ELF_NATIVE,
                    verdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "false",
                ),
            ),
        )
        assertTrue(OverridifyAudioClassifier.isAudioProperty("persist.vendor.custom.flag", entry))
    }

    @Test
    fun `classifyAudioSubcategory prioritizes dolby, bluetooth, voice, vendor, then hal_dsp`() {
        assertEquals(
            AudioPropSubcategory.DOLBY,
            OverridifyAudioClassifier.classifyAudioSubcategory("ro.vendor.dolby.dax.version", null),
        )
        assertEquals(
            AudioPropSubcategory.DOLBY,
            OverridifyAudioClassifier.classifyAudioSubcategory("persist.vendor.audio.dap.enable", null),
        )
        val dolbyBinEntry = PropTruthEntry(
            key = "persist.vendor.audio.custom_tuning",
            isAlive = true,
            hits = listOf(
                PropBinaryHit(
                    binaryPath = "/vendor/lib64/soundfx/libswdap.so",
                    binaryName = "libswdap.so",
                    hookSource = PropHookSource.ELF_NATIVE,
                    verdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "true",
                ),
            ),
        )
        assertEquals(
            AudioPropSubcategory.DOLBY,
            OverridifyAudioClassifier.classifyAudioSubcategory("persist.vendor.audio.custom_tuning", dolbyBinEntry),
        )
        assertEquals(
            AudioPropSubcategory.HAL_DSP,
            OverridifyAudioClassifier.classifyAudioSubcategory("vendor.audio.adapter.mode", null),
        )
        assertEquals(
            AudioPropSubcategory.BLUETOOTH,
            OverridifyAudioClassifier.classifyAudioSubcategory("persist.bluetooth.a2dp_offload.disabled", null),
        )
        assertEquals(
            AudioPropSubcategory.VOICE_MIC,
            OverridifyAudioClassifier.classifyAudioSubcategory("persist.vendor.audio.fluence.voicecall", null),
        )
        assertEquals(
            AudioPropSubcategory.VENDOR_OEM,
            OverridifyAudioClassifier.classifyAudioSubcategory("persist.vendor.dirac.enable", null),
        )
        assertEquals(
            AudioPropSubcategory.HAL_DSP,
            OverridifyAudioClassifier.classifyAudioSubcategory("vendor.audio.offload.buffer.size.kb", null),
        )
    }

    @Test
    fun `parseBatchPropInput supports key-val, getprop, resetprop, bare keys, and comments`() {
        val raw = """
            # comment line
            persist.audio.foo=1
            [vendor.audio.bar]: [true]
            resetprop -n ro.config.media_vol_steps 30
            af.resampler.quality
            persist.audio.foo=2
        """.trimIndent()

        val parsed = OverridifyAudioClassifier.parseBatchPropInput(raw)
        assertEquals(4, parsed.size)
        val byKey = parsed.associateBy { it.key }
        assertEquals("2", byKey["persist.audio.foo"]?.proposedValue)
        assertEquals("true", byKey["vendor.audio.bar"]?.proposedValue)
        assertEquals("30", byKey["ro.config.media_vol_steps"]?.proposedValue)
        assertEquals(null, byKey["af.resampler.quality"]?.proposedValue)
    }

    @Test
    fun `SystemPropCatalog resolve includes customSystemProps as CUSTOM_OVERRIDES`() {
        val cfg = TweakConfig(customSystemProps = mapOf("vendor.audio.test_override" to "1"))
        val hw = DeviceHardwareProfile(model = "Test")
        val res = SystemPropCatalog.resolve(cfg, hw)
        assertEquals("1", res.propsToApply["vendor.audio.test_override"])
        val dec = res.decisions.firstOrNull { it.key == "vendor.audio.test_override" }
        assertEquals(PropTweakGroup.CUSTOM_OVERRIDES, dec?.group)
        assertEquals(PropResolutionStatus.APPLY, dec?.status)
    }
}
