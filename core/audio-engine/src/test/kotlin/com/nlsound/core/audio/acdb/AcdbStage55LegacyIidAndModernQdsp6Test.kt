package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCodec
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCrossoverCodec
import com.nlsound.core.audio.acdb.codec.DecodedAcdbParam
import com.nlsound.core.audio.acdb.codec.LegacyMsiirBiquadCodec
import com.nlsound.core.audio.acdb.codec.LegacyMsiirEnableCodec
import com.nlsound.core.audio.acdb.codec.LegacyMsiirPregainCodec
import com.nlsound.core.audio.acdb.codec.ModuleEnableCodec
import com.nlsound.core.audio.acdb.codec.SpV2AcmConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2ExcursionConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2HpfConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2StaticConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2ThermalConfigCodec
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.tuner.AcdbMbdrcBandDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerDraftBundle
import com.nlsound.core.audio.acdb.tuner.AcdbTunerInspector
import com.nlsound.core.audio.acdb.tuner.AcdbTunerRecipeCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AcdbStage55LegacyIidAndModernQdsp6Test {

    private val joyeuseDir = File(
        "/data/data/com.termux/files/home/device_dumps/redmi_note_9_pro_joyeuse/NLSound_ACDB_Dump_joyeuse_web_20261227_120607/fs/vendor/etc/acdbdata/IDP/atoll-wcd937x-snd-card",
    )
    private val joyeuseSpeaker = File(joyeuseDir, "IDP_WCD937X_Speaker_cal.acdb")
    private val joyeuseHeadset = File(joyeuseDir, "IDP_WCD937X_Headset_cal.acdb")
    private val joyeuseGlobal = File(joyeuseDir, "IDP_WCD937X_Global_cal.acdb")

    @Test
    fun joyeuseIidAcdb_parsesAllIidTablesAndRoundTripsAllMsiirIirMbdrcAndSpV2Losslessly() {
        if (!joyeuseSpeaker.exists() || !joyeuseHeadset.exists()) return

        var agiiCount = 0
        var aviiCount = 0
        var afeiCount = 0
        var astiCount = 0
        var nonZeroIidCount = 0
        var checkedMsiir = 0
        var checkedIirMbdrc = 0
        var checkedSpV2 = 0

        for (file in listOf(joyeuseSpeaker, joyeuseHeadset, joyeuseGlobal).filter { it.exists() }) {
            val bytes = file.readBytes()
            val parsed = AcdbContainerParser.parse(bytes, file.name)
            assertTrue("Expected Success parsing ${file.name}, got $parsed", parsed is AcdbParseResult.Success)
            val db = ((parsed as AcdbParseResult.Success).container as ParsedAcdbContainer.LegacyQcmsnddb).db

            for (rec in db.parameters) {
                when (rec.table) {
                    LegacyCalTable.AGII_COPP_GAIN_INDEP_IID -> agiiCount++
                    LegacyCalTable.AVII_COPP_GAIN_DEP_IID -> aviiCount++
                    LegacyCalTable.AFEI_COMMON_IID -> afeiCount++
                    LegacyCalTable.ASTI_GLOBAL_IID -> astiCount++
                    else -> Unit
                }
                if (rec.instanceId != 0u) nonZeroIidCount++

                val payload = db.readPayload(rec)
                when (rec.paramId) {
                    AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE -> {
                        assertArrayEquals(payload, LegacyMsiirEnableCodec.decode(payload).encode())
                        checkedMsiir++
                    }
                    AcdbKeyCatalog.LEGACY_PID_MSIIR_PREGAIN -> {
                        assertArrayEquals(payload, LegacyMsiirPregainCodec.decode(payload).encode())
                        checkedMsiir++
                    }
                    AcdbKeyCatalog.LEGACY_PID_MSIIR_CONFIG -> {
                        assertArrayEquals(payload, LegacyMsiirBiquadCodec.decode(payload).encode())
                        checkedMsiir++
                    }
                    AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE -> {
                        val en = ModuleEnableCodec.decode(payload)
                        val ver = ModuleEnableCodec.decodeVersionPrefix(payload)
                        assertArrayEquals(payload, ModuleEnableCodec.encode(en, payload.size, ver))
                        checkedIirMbdrc++
                    }
                    AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_CONFIG -> {
                        val cfg = AudioReachMbdrcCodec.decode(payload, isV2Param = false, hasLegacyVersionPrefix = true)
                        assertArrayEquals(payload, cfg.encode())
                        checkedIirMbdrc++
                    }
                    AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_XOVER -> {
                        val xov = AudioReachMbdrcCrossoverCodec.decode(payload, isV2Param = false, hasLegacyVersionPrefix = true)
                        assertArrayEquals(payload, xov.encode())
                        checkedIirMbdrc++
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

                if (rec.paramId in setOf(
                        AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE,
                        AcdbKeyCatalog.LEGACY_PID_MSIIR_PREGAIN,
                        AcdbKeyCatalog.LEGACY_PID_MSIIR_CONFIG,
                        AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE,
                        AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_CONFIG,
                        AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_XOVER,
                    )
                ) {
                    val dec = AcdbCodecRegistry.decodeLegacy(rec, payload)
                    assertFalse("Expected typed decode for PID 0x${rec.paramId.toString(16)}", dec is DecodedAcdbParam.GenericRaw)
                }
            }
        }

        assertTrue("Expected AGII records > 1000, got $agiiCount", agiiCount > 1000)
        assertTrue("Expected AVII records > 500, got $aviiCount", aviiCount > 500)
        assertTrue("Expected AFEI records > 50, got $afeiCount", afeiCount > 50)
        assertTrue("Expected ASTI records > 10, got $astiCount", astiCount > 10)
        assertTrue("Expected non-zero instance IDs (e.g. 0x8000)", nonZeroIidCount > 0)
        assertTrue("Expected Legacy MSIIR records, got $checkedMsiir", checkedMsiir > 100)
        assertTrue("Expected Legacy IIR-MBDRC records, got $checkedIirMbdrc", checkedIirMbdrc > 100)
        assertTrue("Expected AFEI SP V2 records, got $checkedSpV2", checkedSpV2 > 20)
    }

    @Test
    fun joyeuseSpeakerAndHeadset_inspectsAndPatchesPostDatapoolIidTablesCleanly() {
        if (!joyeuseSpeaker.exists() || !joyeuseHeadset.exists()) return

        val spkBytes = joyeuseSpeaker.readBytes()
        val hsBytes = joyeuseHeadset.readBytes()
        val files = mapOf(
            joyeuseSpeaker.name to spkBytes,
            joyeuseHeadset.name to hsBytes,
        )

        val ws = AcdbTunerInspector.inspectFiles(files)
        val spk = ws.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull("SPEAKER tract must be discovered on joyeuse", spk)

        // Split L/R channels discovered from Legacy MSIIR (0x0001031F)
        assertTrue(
            "Expected split L/R scopes from Legacy MSIIR, got ${spk!!.availableChannelScopes}",
            AcdbChannelScope.CHANNEL_L_PRIMARY in spk.availableChannelScopes &&
                AcdbChannelScope.CHANNEL_R_SECONDARY in spk.availableChannelScopes,
        )

        // Legacy IIR-MBDRC (0x00010943) with 5 bands and editable crossovers
        val mbdrc = spk.mbdrc
        assertNotNull("Legacy IIR-MBDRC must be discovered on joyeuse SPEAKER", mbdrc)
        assertTrue("Expected multi-band IIR-MBDRC (>= 5 bands), got ${mbdrc!!.numBands}", mbdrc.numBands >= 5)
        assertTrue("Legacy IIR-MBDRC (0x10946) must have editable crossovers", mbdrc.hasEditableCrossovers)

        // Legacy MSIIR (0x0001031F) with active factory calibration stages
        val iir = spk.iir
        assertNotNull("Legacy MSIIR must be discovered on joyeuse SPEAKER", iir)
        assertTrue("Expected >= 2 channels in Legacy MSIIR", iir!!.channels.size >= 2)
        assertTrue("Expected active factory EQ stages", iir.activeStockStageCount >= 3)

        // AFEI Speaker Protection V2 (0x0001025F)
        val sp = spk.speakerProtection
        assertNotNull("AFEI SP V2 must be discovered on joyeuse SPEAKER", sp)
        assertNotNull(sp!!.hpfConfig)
        assertNotNull(sp.excursionConfig)
        assertNotNull(sp.thermalConfig)

        // Headset tract also discovers Legacy IIR-MBDRC and MSIIR
        val hs = ws.tracts[AcdbTractCategory.HEADPHONES]
        assertNotNull("HEADPHONES tract must be discovered on joyeuse", hs)
        assertNotNull(hs!!.mbdrc)
        assertNotNull(hs.iir)

        // End-to-end post-DATAPOOL Cow rebuild: tune IIR-MBDRC + crossovers + flatten MSIIR + tune SP V2
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.SPEAKER,
            limiterThresholdDbfs = -0.5,
            bandOverrides = mapOf(0 to AcdbMbdrcBandDraft(makeupGainDb = 2.5)),
            crossoverFreqsHz = listOf(450, 1100, 2500, 5000),
            eqActive = true,
            eqMode = AcdbIirPatchMode.FLATTEN_BYPASS,
            eqPregainDeltaDb = -1.0,
            spHpfOrder = 2,
            spHpfCutoffHz = 45.0,
            spXmaxMm = 0.80,
            spTmaxCelsius = 125.0,
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(
            AcdbTunerDraftBundle(
                recipeName = "Joyeuse IID Full Patch Test",
                tracts = mapOf(AcdbTractCategory.SPEAKER to draft),
            ),
        )
        val applied = AcdbRecipeEngine.applyToBytes(spkBytes, recipe, joyeuseSpeaker.name)
        assertTrue("Expected Applied outcome, got $applied", applied is AcdbRecipeApplyOutcome.Applied)
        val patchedBytes = (applied as AcdbRecipeApplyOutcome.Applied).patchedBytes

        val verify = AcdbPureKotlinVerifier.verifyBytes(patchedBytes, joyeuseSpeaker.name)
        assertTrue("Patched joyeuse IID ACDB must pass pure-Kotlin verifier: $verify", verify.ok)

        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(joyeuseSpeaker.name to patchedBytes))
        val spkAfter = wsAfter.tracts[AcdbTractCategory.SPEAKER]!!
        assertEquals(-0.5, spkAfter.mbdrc!!.channels.first().limiterThresholdDbfs, 0.1)
        assertEquals(2.5, spkAfter.mbdrc.channels.first().bands[0].makeupGainDb, 0.15)
        assertEquals(listOf(450, 1100, 2500, 5000), spkAfter.mbdrc.channels.first().crossoverFreqsHz)
        assertEquals(0, spkAfter.iir!!.activeStockStageCount)
        assertEquals(2, spkAfter.speakerProtection!!.stockHpfOrder)
        assertEquals(45.0, spkAfter.speakerProtection.stockHpfCutoffHz!!, 2.0)
        assertEquals(0.80, spkAfter.speakerProtection.stockXmaxMm!!, 0.01)
        assertEquals(125.0, spkAfter.speakerProtection.stockTmaxCelsius!!, 0.5)
    }
}
