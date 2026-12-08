package com.nlsound.app.core.diagnostics

import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.engine.EffectsPolicyOption
import com.nlsound.app.core.engine.SampleRateOption
import com.nlsound.app.core.engine.TweakConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFlingerParserTest {

    @Test
    fun parsesMultiThreadDumpWithResamplingAndEffects() {
        val raw = """
            Output thread 0x7b20, name AudioOut_D, tid 1821, type 0 (MIXER):
              Standby: no
              Output device: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              Sample rate: 96000 Hz
              HAL format: 0x6 (AUDIO_FORMAT_PCM_24_BIT_PACKED)
              HAL channel count: 2
              Latency (ms): 24
              FastMixer: active
              Tracks of which 1 are active
                Id Active Client Session Format SRate
                42 yes 10412 18 0x6 48000
              Effect Chains:
                2 effects for session 0
                Effect 0xb4007200 name=Dolby Atmos state=ACTIVE uuid=9d4921da-8225-4f29-aefa-39537a04bcaa
                Effect 0xb4007290 name=Volume state=ACTIVE uuid=119341a0-8469-11df-81f9-0002a5d5c51b

            Output thread 0x7c80, name AudioOut_15, tid 1844, type 1 (DIRECT):
              Standby: yes
              Output device: 0x4000 (AUDIO_DEVICE_OUT_USB_DEVICE)
              Sample rate: 192000 Hz
              HAL format: 0x3 (AUDIO_FORMAT_PCM_32_BIT)
              HAL channel count: 2
              Latency (ms): 12
              Effect Chains:
                0 effects for session 0
        """.trimIndent()

        val report = AudioFlingerParser.parse(raw)
        assertTrue(report.isAvailable)
        assertEquals(2, report.threads.size)
        assertTrue(report.isPlaybackActive)

        // Active MIXER thread should be primary because DIRECT thread is in standby
        val primary = report.primaryThread
        assertNotNull(primary)
        assertEquals("AudioOut_D", primary!!.name)
        assertEquals(OutputThreadType.MIXER, primary.threadType)
        assertEquals(AudioOutputDeviceType.SPEAKER, primary.outputDevice)
        assertEquals(96000, primary.halSampleRateHz)
        assertEquals(24, primary.halBitDepthBits)
        assertEquals("24 bit", primary.halFormatLabel)
        assertEquals(2, primary.channelCount)
        assertEquals(24, primary.latencyMs)
        assertTrue(primary.fastMixerActive)

        // Track 48kHz vs HAL 96kHz => resampling detected
        assertTrue(report.isResampling)
        assertEquals(48000, report.resampledFromHz)
        assertEquals(96000, report.resampledToHz)

        // Coloring effects should include Dolby Atmos, NOT plain system Volume
        assertEquals(1, report.coloringEffects.size)
        assertEquals("Dolby Atmos", report.coloringEffects.first().friendlyName)

        // Alignment check against user config
        val cfg = TweakConfig(
            bitDepth = BitDepthOption.BIT_24,
            sampleRate = SampleRateOption.HZ_96000,
            effectsPolicy = EffectsPolicyOption.DISABLE_ALL,
            directPcmRouting = true,
        )
        val checks = AudioFlingerParser.evaluateAlignment(report, cfg)
        assertEquals(4, checks.size)
        assertTrue(checks.first { it.kind == AlignmentCheckKind.SAMPLE_RATE }.matched)
        assertTrue(checks.first { it.kind == AlignmentCheckKind.BIT_DEPTH }.matched)
        assertFalse(checks.first { it.kind == AlignmentCheckKind.EFFECTS }.matched)
        assertTrue(checks.first { it.kind == AlignmentCheckKind.DIRECT_PCM }.matched)
    }

    @Test
    fun parsesCleanDirectUsbPlaybackWithoutResampling() {
        val raw = """
            Output thread 0x7c80, name AudioOut_1D, tid 2100, type 1 (DIRECT):
              Standby: no
              Output device: 0x4000 (AUDIO_DEVICE_OUT_USB_DEVICE)
              Sample rate: 192000 Hz
              HAL format: 0x5 (AUDIO_FORMAT_PCM_FLOAT)
              HAL channel count: 2
              Latency (ms): 10
              Tracks of which 1 are active
                Id Active Client Session Format SRate
                7 yes 9001 5 0x5 192000
              Effect Chains:
                0 effects for session 0
        """.trimIndent()

        val report = AudioFlingerParser.parse(raw)
        assertTrue(report.isAvailable)
        assertTrue(report.isPlaybackActive)
        assertFalse(report.isResampling)
        assertTrue(report.coloringEffects.isEmpty())
        assertEquals(AudioOutputDeviceType.USB_DAC, report.primaryThread?.outputDevice)
        assertEquals("32-bit Float", report.primaryThread?.halFormatLabel)
    }

    @Test
    fun emptyDumpReturnsUnavailable() {
        val report = AudioFlingerParser.parse("   \n  ")
        assertFalse(report.isAvailable)
        assertTrue(report.threads.isEmpty())
        assertTrue(AudioFlingerParser.evaluateAlignment(report, TweakConfig()).isEmpty())
    }
}
