package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.DecodedAcdbParam
import com.nlsound.core.audio.acdb.codec.LegacyResamplerModeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * QACT 7.4 / Joyeuse-dump driven coverage for legacy blocks that were previously
 * mislabelled in [AcdbKeyCatalog]:
 *  - `0x00010719` "AUDIO HIGH THD RESAMPLER" + `0x00010911` mode-config
 *    (was mislabelled "AUDPROC_RX_CODEC_GAIN" and decoded as Q13 gain);
 *  - `0x00010C35/36` "AUDIO MIC GAIN" (was "PEAK_METER/PEAK_GAIN");
 *  - `0x00010C37/38` "AUDIO RX CODEC GAIN" (was "DEC_GAIN").
 *
 * All fixtures are verbatim payloads from `Joyeuse_xmlFullDump.xml` (device ground truth).
 * Note: VBAT monitor coverage (`0x000131D1..D3`) was dropped together with the
 * upstream removal of the typed VBAT codecs (AcdbVbatCodecs.kt).
 */
class AcdbLegacyResamplerVbatCodecTest {

    // Joyeuse fixture payloads (ACDB XML dump, table AudProc)
    private val joyeuseResamplerModeConfig = byteArrayOf(0x00, 0x00, 0x00, 0x00)
    private val q13UnityGain = byteArrayOf(0x00, 0x20, 0x00, 0x00) // 0x2000 = Q13 1.0 = 0 dB

    // ------------------------------------------------------------------
    // Catalog naming (QACT 7.4 definitions, cross-checked with the dump)
    // ------------------------------------------------------------------

    @Test
    fun catalogResolvesResamplerBlockNames() {
        assertEquals(0x00010719u, AcdbKeyCatalog.LEGACY_MID_RESAMPLER)
        assertEquals(0x00010911u, AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG)
        assertEquals("AUDIO_HIGH_THD_RESAMPLER", AcdbKeyCatalog.resolveLegacyModuleName(0x00010719u))
        assertEquals(
            "AUDPROC_PARAM_DYNAMIC_RESAMPLER_MODE_CONFIG",
            AcdbKeyCatalog.resolveLegacyParamName(0x00010911u),
        )
    }

    @Test
    fun catalogResolvesMicGainAndRxCodecGainNames() {
        assertEquals(0x00010C35u, AcdbKeyCatalog.LEGACY_MID_MIC_GAIN_CTRL)
        assertEquals(0x00010C36u, AcdbKeyCatalog.LEGACY_PID_TX_MIC_GAIN)
        assertEquals(0x00010C37u, AcdbKeyCatalog.LEGACY_MID_RX_CODEC_GAIN_CTRL)
        assertEquals(0x00010C38u, AcdbKeyCatalog.LEGACY_PID_RX_CODEC_GAIN)
        assertEquals("AUDIO_MIC_GAIN", AcdbKeyCatalog.resolveLegacyModuleName(0x00010C35u))
        assertEquals("AUDPROC_PARAM_TX_MIC_GAIN", AcdbKeyCatalog.resolveLegacyParamName(0x00010C36u))
        assertEquals("AUDIO_RX_CODEC_GAIN", AcdbKeyCatalog.resolveLegacyModuleName(0x00010C37u))
        assertEquals("AUDPROC_PARAM_RX_CODEC_GAIN", AcdbKeyCatalog.resolveLegacyParamName(0x00010C38u))
    }

    // ------------------------------------------------------------------
    // LegacyResamplerModeConfig (0x00010911, 4 bytes)
    // ------------------------------------------------------------------

    @Test
    fun resamplerModeDecodesJoyeuseFixtureAsGeneric() {
        val cfg = LegacyResamplerModeConfig.decode(joyeuseResamplerModeConfig)
        assertEquals(0, cfg.dynamicMode)
        assertEquals(0, cfg.delayType)
        assertEquals(0, cfg.reservedU16.toInt())
        assertFalse(cfg.isDynamic)
        assertEquals("Generic resampling", cfg.summaryLabel())
    }

    @Test
    fun resamplerModeLabelsDynamicDelayTypes() {
        val lowDelay = LegacyResamplerModeConfig.decode(byteArrayOf(0x01, 0x01, 0x00, 0x00))
        assertTrue(lowDelay.isDynamic)
        assertEquals("Dynamic resampling · LowDelay", lowDelay.summaryLabel())
        val highDelay = LegacyResamplerModeConfig.decode(byteArrayOf(0x01, 0x00, 0x00, 0x00))
        assertEquals("Dynamic resampling · HighDelay", highDelay.summaryLabel())
    }

    @Test
    fun resamplerModeRoundTrip() {
        val src = LegacyResamplerModeConfig(
            dynamicMode = LegacyResamplerModeConfig.MODE_DYNAMIC,
            delayType = LegacyResamplerModeConfig.DELAY_LOW_DISTORTION,
            reservedU16 = 0u,
        )
        val bytes = src.encode()
        assertEquals(LegacyResamplerModeConfig.BYTE_SIZE, bytes.size)
        assertEquals(src, LegacyResamplerModeConfig.decode(bytes))
    }

    @Test
    fun resamplerModeRejectsWrongSize() {
        try {
            LegacyResamplerModeConfig.decode(byteArrayOf(0x00, 0x00, 0x00))
            fail("Expected IllegalArgumentException for 3-byte payload")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("4 bytes"))
        }
    }

    // ------------------------------------------------------------------
    // Registry routing
    // ------------------------------------------------------------------

    @Test
    fun registryRoutesResamplerModeConfigNotGain() {
        val decoded = AcdbCodecRegistry.decodeLegacyByIds(
            AcdbKeyCatalog.LEGACY_MID_RESAMPLER,
            AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG,
            byteArrayOf(0x01, 0x01, 0x00, 0x00),
        )
        assertTrue("Expected LegacyResamplerMode, got $decoded", decoded is DecodedAcdbParam.LegacyResamplerMode)
        assertFalse("Resampler mode-config must not decode as Q13 gain", decoded is DecodedAcdbParam.GainQ13)
        val mode = (decoded as DecodedAcdbParam.LegacyResamplerMode).config
        assertTrue(mode.isDynamic)
        assertEquals(4, decoded.encode().size)
    }

    @Test
    fun registryRoutesRxCodecGainAndTxMicGainAsQ13() {
        val rx = AcdbCodecRegistry.decodeLegacyByIds(
            AcdbKeyCatalog.LEGACY_MID_RX_CODEC_GAIN_CTRL,
            AcdbKeyCatalog.LEGACY_PID_RX_CODEC_GAIN,
            q13UnityGain,
        )
        assertTrue("Expected GainQ13 for RX_CODEC_GAIN, got $rx", rx is DecodedAcdbParam.GainQ13)
        assertEquals(0.0, (rx as DecodedAcdbParam.GainQ13).config.gainDb, 0.01)
        val tx = AcdbCodecRegistry.decodeLegacyByIds(
            AcdbKeyCatalog.LEGACY_MID_MIC_GAIN_CTRL,
            AcdbKeyCatalog.LEGACY_PID_TX_MIC_GAIN,
            q13UnityGain,
        )
        assertTrue("Expected GainQ13 for TX_MIC_GAIN, got $tx", tx is DecodedAcdbParam.GainQ13)
    }

    @Test
    fun registryFallsBackToRawOnSizeMismatch() {
        val decoded = AcdbCodecRegistry.decodeLegacyByIds(
            AcdbKeyCatalog.LEGACY_MID_RESAMPLER,
            AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG,
            byteArrayOf(0x00, 0x00, 0x00),
        )
        assertTrue("Expected GenericRaw fallback, got $decoded", decoded is DecodedAcdbParam.GenericRaw)
        assertTrue((decoded as DecodedAcdbParam.GenericRaw).decodeNote.isNotEmpty())
    }
}