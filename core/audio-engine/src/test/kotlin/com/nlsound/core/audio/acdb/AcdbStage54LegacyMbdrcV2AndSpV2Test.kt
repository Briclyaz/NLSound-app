package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.DecodedAcdbParam
import com.nlsound.core.audio.acdb.codec.LegacyMbdrcCodec
import com.nlsound.core.audio.acdb.codec.LegacyMbdrcXoverCodec
import com.nlsound.core.audio.acdb.codec.SpV2AcmConfig
import com.nlsound.core.audio.acdb.codec.SpV2AcmConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2ExcursionConfig
import com.nlsound.core.audio.acdb.codec.SpV2ExcursionConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2HpfConfig
import com.nlsound.core.audio.acdb.codec.SpV2HpfConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2HpfStage
import com.nlsound.core.audio.acdb.codec.SpV2StaticConfig
import com.nlsound.core.audio.acdb.codec.SpV2StaticConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2ThermalConfig
import com.nlsound.core.audio.acdb.codec.SpV2ThermalConfigCodec
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.tuner.AcdbMbdrcBandDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerCurveMath
import com.nlsound.core.audio.acdb.tuner.AcdbTunerDraftBundle
import com.nlsound.core.audio.acdb.tuner.AcdbTunerInspector
import com.nlsound.core.audio.acdb.tuner.AcdbTunerRecipeCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class AcdbStage54LegacyMbdrcV2AndSpV2Test {

    private val lavenderSpeakerFile = File(
        "/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/adsp_and_acdb/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb",
    )

    @Test
    fun syntheticSpV2Hpf_butterworthSynthesisAndRoundTripAt48kAnd96k() {
        val empty = SpV2HpfConfig(
            version = 1,
            stages = List(SpV2HpfConfig.MAX_STAGES) { SpV2HpfStage.ZERO_UNUSED },
        )

        // 1) 4th-order Butterworth @ 100 Hz / 48 kHz
        val hpf24 = empty.withButterworthHpf(cutoffHz = 100.0, order = 4, sampleRateHz = 48_000)
        val encoded24 = hpf24.encode()
        assertEquals(SpV2HpfConfig.BYTE_SIZE, encoded24.size)
        val decoded24 = SpV2HpfConfigCodec.decode(encoded24)
        assertArrayEquals(encoded24, decoded24.encode())
        assertEquals(100.0, decoded24.estimateCutoffHz(48_000)!!, 1.5)
        assertEquals(4, decoded24.estimateOrder(48_000))
        assertEquals(-3.01, decoded24.magnitudeDbAt(100.0, 48_000), 0.15)
        assertTrue("20 Hz should be heavily attenuated at 24 dB/oct", decoded24.magnitudeDbAt(20.0, 48_000) < -50.0)
        assertEquals(0.0, decoded24.magnitudeDbAt(1_000.0, 48_000), 0.05)

        // 2) 2nd-order Butterworth @ 60 Hz / 96 kHz
        val hpf12 = empty.withButterworthHpf(cutoffHz = 60.0, order = 2, sampleRateHz = 96_000)
        val decoded12 = SpV2HpfConfigCodec.decode(hpf12.encode())
        assertEquals(60.0, decoded12.estimateCutoffHz(96_000)!!, 1.5)
        assertEquals(2, decoded12.estimateOrder(96_000))
        assertEquals(-3.01, decoded12.magnitudeDbAt(60.0, 96_000), 0.15)

        // 3) Bypass (order = 0)
        val bypass = hpf24.withButterworthHpf(cutoffHz = 100.0, order = 0, sampleRateHz = 48_000)
        val decodedBypass = SpV2HpfConfigCodec.decode(bypass.encode())
        assertNull(decodedBypass.estimateCutoffHz(48_000))
        assertEquals(0, decodedBypass.estimateOrder(48_000))
        assertEquals(0.0, decodedBypass.magnitudeDbAt(20.0, 48_000), 0.01)
    }

    @Test
    fun syntheticSpV2ThermalAndAcm_roundTripAndHardCapAutoBump() {
        val thRaw = ByteBuffer.allocate(SpV2ThermalConfig.BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0, 1)
            putInt(4, 2)
            putInt(8, 25 * 64)
            putInt(12, -30 * 64)
            putInt(SpV2ThermalConfig.OFF_TMAX_HARD_CAP, 200 * 64)
            putInt(SpV2ThermalConfig.OFF_TMAX_CH0, 110 * 64)
            putInt(SpV2ThermalConfig.OFF_TMAX_CH1, 110 * 64)
        }.array()

        val th = SpV2ThermalConfigCodec.decode(thRaw)
        assertArrayEquals(thRaw, th.encode())
        assertEquals(110.0, th.tMaxCelsius, 0.01)
        assertEquals(200.0, th.tMaxHardCapCelsius, 0.01)

        val bumped = SpV2ThermalConfigCodec.decode(th.withTmaxCelsius(220.0).encode())
        assertEquals(220.0, bumped.tMaxCelsius, 0.1)
        assertEquals(240.0, bumped.tMaxHardCapCelsius, 0.1)

        val acmRaw = ByteBuffer.allocate(SpV2AcmConfig.BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0, 1)
            putInt(SpV2AcmConfig.OFF_TMARGIN, 10 * 64)
        }.array()
        val acm = SpV2AcmConfigCodec.decode(acmRaw)
        assertArrayEquals(acmRaw, acm.encode())
        assertEquals(10.0, acm.tMarginCelsius, 0.01)
        assertEquals(4.0, SpV2AcmConfigCodec.decode(acm.withTmarginCelsius(4.0).encode()).tMarginCelsius, 0.05)
    }

    @Test
    fun tunerRecipeCodec_roundTripsSpeakerProtectionTuneDraftFields() {
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.SPEAKER,
            spMasterEnabledOverride = true,
            spHpfEnabledOverride = true,
            spThermalEnabledOverride = true,
            spExcursionEnabledOverride = false,
            spAcmEnabledOverride = true,
            spHpfOrder = 2,
            spHpfCutoffHz = 55.0,
            spXmaxMm = 0.85,
            spExcursionModelScaleDb = -6.0,
            spExcursionGainLimitDb = 0.0,
            spTmaxCelsius = 135.0,
            spTmarginCelsius = 5.0,
        )
        assertTrue(draft.hasSpeakerProtEdits)
        assertTrue(draft.hasAnyEdits)

        val bundle = AcdbTunerDraftBundle(
            recipeName = "SP V2 RoundTrip",
            tracts = mapOf(AcdbTractCategory.SPEAKER to draft),
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle)
        assertEquals(1, recipe.operations.size)

        val decoded = AcdbTunerRecipeCodec.fromRecipe(recipe)
        assertTrue("SP V2 op should not spill into preservedExtraOperations", decoded.preservedExtraOperations.isEmpty())
        val spk = decoded.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull(spk)
        assertEquals(true, spk!!.spMasterEnabledOverride)
        assertEquals(true, spk.spHpfEnabledOverride)
        assertEquals(true, spk.spThermalEnabledOverride)
        assertEquals(false, spk.spExcursionEnabledOverride)
        assertEquals(true, spk.spAcmEnabledOverride)
        assertEquals(2, spk.spHpfOrder)
        assertEquals(55.0, spk.spHpfCutoffHz!!, 0.01)
        assertEquals(0.85, spk.spXmaxMm!!, 0.001)
        assertEquals(-6.0, spk.spExcursionModelScaleDb!!, 0.01)
        assertEquals(0.0, spk.spExcursionGainLimitDb!!, 0.01)
        assertEquals(135.0, spk.spTmaxCelsius!!, 0.01)
        assertEquals(5.0, spk.spTmarginCelsius!!, 0.01)
    }

    @Test
    fun lavenderSpeakerAcdb_decodesAndPatches5BandMbdrcV2AndSpV2Losslessly() {
        if (!lavenderSpeakerFile.exists()) return

        val stockBytes = lavenderSpeakerFile.readBytes()
        val parsed = AcdbContainerParser.parse(stockBytes, lavenderSpeakerFile.name)
        assertTrue(parsed is AcdbParseResult.Success)
        val db = ((parsed as AcdbParseResult.Success).container as ParsedAcdbContainer.LegacyQcmsnddb).db

        // 1) Lossless round-trip check across ALL MBDRC V2 and SP V2 records in the real ROM file
        var checkedMbdrcV2 = 0
        var checkedSpV2 = 0
        for (rec in db.parameters) {
            val payload = db.readPayload(rec)
            when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG -> {
                    val decoded = LegacyMbdrcCodec.decode(payload, isV2 = true)
                    assertTrue(decoded.header.isV2)
                    assertArrayEquals("Lossless MBDRC V2 round-trip", payload, decoded.encode())
                    checkedMbdrcV2++
                }
                AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_XOVER -> {
                    val xov = LegacyMbdrcXoverCodec.decode(payload)
                    assertArrayEquals("Lossless MBDRC V2 xover round-trip", payload, xov.encode())
                }
                AcdbKeyCatalog.LEGACY_PID_SP_STATIC_CFG -> {
                    assertArrayEquals(payload, SpV2StaticConfigCodec.decode(payload).encode())
                    checkedSpV2++
                }
                AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG -> {
                    assertArrayEquals(payload, SpV2HpfConfigCodec.decode(payload).encode())
                    checkedSpV2++
                }
                AcdbKeyCatalog.LEGACY_PID_SP_EX_CFG -> {
                    assertArrayEquals(payload, SpV2ExcursionConfigCodec.decode(payload).encode())
                    checkedSpV2++
                }
                AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG -> {
                    assertArrayEquals(payload, SpV2ThermalConfigCodec.decode(payload).encode())
                    checkedSpV2++
                }
                AcdbKeyCatalog.LEGACY_PID_SP_ACM_CFG -> {
                    assertArrayEquals(payload, SpV2AcmConfigCodec.decode(payload).encode())
                    checkedSpV2++
                }
            }
            // Ensure AcdbCodecRegistry doesn't fallback to GenericRaw on known SP V2 / MBDRC V2 PIDs
            if (rec.paramId in setOf(
                    AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG,
                    AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_XOVER,
                    AcdbKeyCatalog.LEGACY_PID_SP_STATIC_CFG,
                    AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG,
                    AcdbKeyCatalog.LEGACY_PID_SP_EX_CFG,
                    AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG,
                    AcdbKeyCatalog.LEGACY_PID_SP_ACM_CFG,
                )
            ) {
                val dec = AcdbCodecRegistry.decodeLegacy(rec, payload)
                assertFalse("Expected typed decode for PID 0x${rec.paramId.toString(16)}", dec is DecodedAcdbParam.GenericRaw)
            }
        }
        assertTrue("Expected MBDRC V2 records in lavender Speaker ACDB", checkedMbdrcV2 > 0)
        assertTrue("Expected SP V2 records in lavender Speaker ACDB", checkedSpV2 >= 5)

        // 2) Inspector check: 5-band MBDRC V2 with exact crossovers + full SP V2 snapshot
        val ws = AcdbTunerInspector.inspectFiles(mapOf(lavenderSpeakerFile.name to stockBytes))
        val spk = ws.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull("SPEAKER tract must be discovered", spk)
        assertEquals(
            "Mono lavender speaker must not inherit L/R scopes from disabled loser dev=46 MSIIR",
            listOf(com.nlsound.core.audio.acdb.recipe.AcdbChannelScope.ALL_CHANNELS),
            spk!!.availableChannelScopes,
        )

        val mbdrc = spk.mbdrc
        assertNotNull("5-band MBDRC V2 must be discovered", mbdrc)
        assertEquals(5, mbdrc!!.numBands)
        assertEquals(listOf(600, 1200, 2400, 4000), mbdrc.channels.first().crossoverFreqsHz)

        val sp = spk.speakerProtection
        assertNotNull("SP V2 snapshot must be discovered", sp)
        assertTrue(sp!!.masterEnabled)
        assertTrue(sp.hpfFeatureEnabled)
        assertTrue(sp.thermalFeatureEnabled)
        assertTrue(sp.excursionFeatureEnabled)
        assertFalse(sp.acmFeatureEnabled)
        assertEquals(48_000, sp.sampleRateHz)
        assertEquals(100.0, sp.stockHpfCutoffHz!!, 3.0)
        assertEquals(4, sp.stockHpfOrder)
        assertEquals(0.479, sp.stockXmaxMm!!, 0.01)
        assertNotNull(sp.resonancePeakHz)
        assertTrue("Expected speaker resonance peak around 760 Hz, got ${sp.resonancePeakHz}", sp.resonancePeakHz!! in 650.0..900.0)
        assertEquals(110.0, sp.stockTmaxCelsius!!, 0.5)
        assertEquals(10.0, sp.stockTmarginCelsius!!, 0.5)
        assertEquals(100.0, sp.activeThermalThrottleCelsius!!, 0.5)

        // 3) End-to-end patch of 5-band MBDRC V2 + SP V2 via AcdbTunerRecipeCodec & AcdbRecipeEngine
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.SPEAKER,
            limiterThresholdDbfs = -0.5,
            bandOverrides = mapOf(0 to AcdbMbdrcBandDraft(makeupGainDb = 2.0)),
            spHpfOrder = 2,
            spHpfCutoffHz = 50.0,
            spXmaxMm = 0.85,
            spExcursionModelScaleDb = -6.0,
            spExcursionGainLimitDb = 0.0,
            spTmaxCelsius = 130.0,
            spTmarginCelsius = 5.0,
            spAcmEnabledOverride = true,
        )
        val chart = AcdbTunerCurveMath.computeSpeakerProtectionChart(sp, draft)
        assertEquals(96, chart.freqsHz.size)
        assertEquals(50.0, chart.activeCutoffHz!!, 0.01)
        assertEquals(2, chart.activeOrder)
        assertTrue("Active excursion peak should drop below stock 0 dB after -6 dB scale & higher Xmax", chart.activeExcursionDb.max() < -10.0)

        val recipe = AcdbTunerRecipeCodec.toRecipe(
            AcdbTunerDraftBundle(
                recipeName = "Lavender SP V2 + MBDRC V2 Test",
                tracts = mapOf(AcdbTractCategory.SPEAKER to draft),
            ),
        )
        val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, lavenderSpeakerFile.name)
        assertTrue("Expected Applied outcome, got $applied", applied is AcdbRecipeApplyOutcome.Applied)
        val patchedBytes = (applied as AcdbRecipeApplyOutcome.Applied).patchedBytes

        val verify = AcdbPureKotlinVerifier.verifyBytes(patchedBytes, lavenderSpeakerFile.name)
        assertTrue("Patched Legacy ACDB must pass pure-Kotlin verifier: $verify", verify.ok)

        // 4) Re-inspect patched file and confirm every edited parameter persisted accurately
        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(lavenderSpeakerFile.name to patchedBytes))
        val spkAfter = wsAfter.tracts[AcdbTractCategory.SPEAKER]!!
        assertEquals(-0.5, spkAfter.mbdrc!!.channels.first().limiterThresholdDbfs, 0.08)
        assertEquals(2.0, spkAfter.mbdrc.channels.first().bands[0].makeupGainDb, 0.15)

        val spAfter = spkAfter.speakerProtection!!
        assertTrue(spAfter.acmFeatureEnabled)
        assertEquals(2, spAfter.stockHpfOrder)
        assertEquals(50.0, spAfter.stockHpfCutoffHz!!, 2.0)
        assertEquals(0.85, spAfter.stockXmaxMm!!, 0.01)
        assertEquals(0.0, spAfter.stockExGainLimitDb!!, 0.05)
        assertEquals(130.0, spAfter.stockTmaxCelsius!!, 0.5)
        assertEquals(5.0, spAfter.stockTmarginCelsius!!, 0.5)
        assertTrue("FIR taps should be scaled ~0.5x (-6 dB)", abs(spAfter.excursionConfig!!.firTapsCh0[10]) < abs(sp.excursionConfig!!.firTapsCh0[10]))
    }
}
