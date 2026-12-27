package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.AcdbVolumeCurveMath
import com.nlsound.core.audio.acdb.codec.ChMixerCoeffCodec
import com.nlsound.core.audio.acdb.codec.MfcResamplerConfig
import com.nlsound.core.audio.acdb.codec.ModuleEnableCodec
import com.nlsound.core.audio.acdb.codec.PoplessEqCodec
import com.nlsound.core.audio.acdb.codec.Q13GainCodec
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.codec.VolCtrlMultichannelGainCodec
import com.nlsound.core.audio.acdb.codec.VolCtrlRampParams
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.tuner.AcdbSharedStreamPpDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerCurveMath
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
import kotlin.math.abs

class AcdbStage52TunerEnhancementsTest {

    private val kalamaAcdb = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
    private val ishtarFile = File(
        "/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb",
    )
    private val lavenderSpeakerFile = File(
        "/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb",
    )
    private val lavenderHeadsetFile = File(
        "/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs/vendor/etc/acdbdata/MTP/MTP_Headset_cal.acdb",
    )

    @Test
    fun palKeyCatalog_resolvesOemRotationDolbyAndOffloadKeysAndProtectsRotationCkvOnKalama() {
        val dict = AcdbExternalDictionary()
        assertEquals("SpeakerRotation", dict.resolveKeyName(0xEF000000u))
        assertEquals("Rot_0", dict.resolveValueName(0xEF000000u, 0x0u))
        assertEquals("Rot_90", dict.resolveValueName(0xEF000000u, 0x1u))
        assertEquals("Rot_180", dict.resolveValueName(0xEF000000u, 0x2u))
        assertEquals("Rot_270", dict.resolveValueName(0xEF000000u, 0x3u))
        assertEquals("MSPP_Mode", dict.resolveKeyName(0xE2000000u))
        assertEquals("PoplessEQ_Switch", dict.resolveKeyName(0xB2000000u))
        assertEquals("PBE_Switch", dict.resolveKeyName(0xB6000000u))
        assertEquals("BassBoost_Switch", dict.resolveKeyName(0xB7000000u))
        assertEquals("Reverb_Switch", dict.resolveKeyName(0xB8000000u))
        assertEquals("Virtualizer_Switch", dict.resolveKeyName(0xB9000000u))
        assertEquals("DeviceMute", dict.resolveKeyName(0xA8000000u))
        assertEquals("Instance", dict.resolveKeyName(0xAB000000u))
        assertEquals("MSPP", AcdbKeyCatalog.resolveSpfModuleName(0x070010DEu))
        assertTrue(AcdbKeyCatalog.isOrientationOrRotationKey(0xEF000000u))
        assertTrue(AcdbKeyCatalog.isOrientationOrRotationKey(0xFA000099u, "Oem_Orientation_Key"))
        assertFalse(AcdbKeyCatalog.isOrientationOrRotationKey(0xE2000000u, "MSPP_Mode"))

        if (kalamaAcdb.isFile) {
            val ws = AcdbTunerInspector.inspectFiles(mapOf(kalamaAcdb.absolutePath to kalamaAcdb.readBytes()))
            val spk = ws.tracts.getValue(AcdbTractCategory.SPEAKER)
            assertTrue(spk.vendorModules.any { it.hasOrientationCalibrations })
            assertTrue("Rotation CKVs must never be offered as 1-tap profile clones", spk.oemCloneProfiles.isEmpty())
            assertEquals(false, spk.msppEnabled)
            assertEquals(false, ws.sharedStreamPp?.drcProcEnabled)
        }

        if (ishtarFile.isFile) {
            val ws = AcdbTunerInspector.inspectFiles(mapOf(ishtarFile.absolutePath to ishtarFile.readBytes()))
            val spk = ws.tracts.getValue(AcdbTractCategory.SPEAKER)
            assertTrue("Multi-subgraph SmartPA profiles on ishtar must remain available", spk.oemCloneProfiles.size >= 2)
            assertTrue(spk.gain?.supportsStereoBalance == true)
        }
    }

    @Test
    fun tunerRecipeCodec_roundTripsAllStage52FieldsLosslesslyThroughJson() {
        val original = AcdbTunerDraftBundle(
            recipeName = "Stage 5.2 Full RoundTrip",
            tracts = mapOf(
                AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.SPEAKER,
                    salBypass = false,
                    salEnabledOverride = true,
                    salThresholdDbfs = -1.5,
                    gainDeltaDb = 1.5,
                    volCurveMidLiftDb = 4.0,
                    stereoBalanceDb = 3.0,
                    volRampPeriodMs = 15,
                    volRampCurve = 1,
                    bassBoostEnabledOverride = true,
                    bassBoostStrength = 420,
                    virtualizerEnabledOverride = false,
                    mfcSampleRateHz = 96_000,
                    mfcBitWidth = 24,
                    mfcDynamicResampler = 1,
                    mfcResamplerQuality = 2,
                    msppEnabledOverride = true,
                ),
            ),
            sharedStreamDraft = AcdbSharedStreamPpDraft(
                eqActive = true,
                eqMode = AcdbIirPatchMode.REPLACE_CASCADE,
                eqPregainDeltaDb = -1.5,
                eqBands = listOf(
                    RbjFilterSpec(RbjFilterType.LOW_SHELF, 90.0, 3.5, 0.707),
                    RbjFilterSpec(RbjFilterType.HIGH_SHELF, 10_000.0, 2.0, 0.707),
                ),
                pbeEnabledOverride = true,
                pbeRealBassMixRatio = 0.55,
                bassBoostEnabledOverride = true,
                bassBoostStrength = 650,
                virtualizerEnabledOverride = false,
                reverbEnabledOverride = true,
            ),
        )

        val json = AcdbTunerRecipeCodec.toRecipe(original, targetDeviceHint = "kalama").toCompactJson()
        val reparsed = AcdbPatchRecipe.fromJson(json)
        val hydrated = AcdbTunerRecipeCodec.fromRecipe(reparsed)

        val spk = hydrated.tractDraft(AcdbTractCategory.SPEAKER)
        assertEquals(true, spk.salEnabledOverride)
        assertFalse(spk.salBypass)
        assertEquals(-1.5, spk.salThresholdDbfs!!, 1e-6)
        assertEquals(1.5, spk.gainDeltaDb, 1e-6)
        assertEquals(4.0, spk.volCurveMidLiftDb, 1e-6)
        assertEquals(3.0, spk.stereoBalanceDb, 1e-6)
        assertEquals(15, spk.volRampPeriodMs)
        assertEquals(1, spk.volRampCurve)
        assertEquals(true, spk.bassBoostEnabledOverride)
        assertEquals(420, spk.bassBoostStrength)
        assertEquals(false, spk.virtualizerEnabledOverride)
        assertEquals(96_000, spk.mfcSampleRateHz)
        assertEquals(24, spk.mfcBitWidth)
        assertEquals(1, spk.mfcDynamicResampler)
        assertEquals(2, spk.mfcResamplerQuality)
        assertEquals(true, spk.msppEnabledOverride)

        val sd = hydrated.sharedStreamDraft
        assertTrue(sd.eqActive)
        assertEquals(AcdbIirPatchMode.REPLACE_CASCADE, sd.eqMode)
        assertEquals(-1.5, sd.eqPregainDeltaDb, 1e-6)
        assertEquals(2, sd.eqBands.size)
        assertEquals(true, sd.pbeEnabledOverride)
        assertEquals(0.55, sd.pbeRealBassMixRatio!!, 1e-6)
        assertEquals(true, sd.bassBoostEnabledOverride)
        assertEquals(650, sd.bassBoostStrength)
        assertEquals(false, sd.virtualizerEnabledOverride)
        assertEquals(true, sd.reverbEnabledOverride)
        assertTrue("Friendly Stage 5.2 ops must not leak into preservedExtraOperations", hydrated.preservedExtraOperations.isEmpty())
    }

    @Test
    fun volumeCurveMidLiftAndRampLaw_reshapesStepsMonotonicallyOnKalamaAndLavender() {
        // Pure math check: extreme +12 dB lift on dense 1 dB upper steps never inverts step monotonicity
        val denseSteps = listOf(-45.0, -36.0, -27.0, -18.0, -12.0, -6.0, -3.0, -2.0, -1.0, 0.0)
        val lifted = AcdbVolumeCurveMath.reshapeAscendingSteps(denseSteps, midLiftDb = 12.0)
        assertEquals(-45.0, lifted.first(), 1e-6)
        assertEquals(0.0, lifted.last(), 1e-6)
        for (i in 1 until lifted.size) {
            assertTrue("Volume steps must stay strictly non-decreasing at index $i: $lifted", lifted[i] >= lifted[i - 1] - 1e-9)
        }

        if (kalamaAcdb.isFile) {
            val stockBytes = kalamaAcdb.readBytes()
            val ws = AcdbTunerInspector.inspectFiles(mapOf(kalamaAcdb.absolutePath to stockBytes))
            val spkSnap = ws.tracts.getValue(AcdbTractCategory.SPEAKER)
            assertEquals(16, spkSnap.gain!!.volumeStepsDb.size)
            assertEquals(0, spkSnap.gain.stockRampCurve)

            val draft = AcdbTractTunerDraft(
                tract = AcdbTractCategory.SPEAKER,
                volCurveMidLiftDb = 4.0,
                volRampCurve = 1,
                mfcDynamicResampler = 1,
                mfcResamplerQuality = 2,
            )
            val chartModel = AcdbTunerCurveMath.computeVolumeStepsCurve(spkSnap.gain, draft)
            assertEquals(-45.0, chartModel.activeStepsDb.first(), 0.05)
            assertEquals(0.0, chartModel.activeStepsDb.last(), 0.05)
            assertEquals(chartModel.stockStepsDb[8] + 3.982, chartModel.activeStepsDb[8], 0.05)

            val recipe = AcdbTunerRecipeCodec.toRecipe(AcdbTunerDraftBundle(tracts = mapOf(AcdbTractCategory.SPEAKER to draft)))
            val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, kalamaAcdb.absolutePath) as AcdbRecipeApplyOutcome.Applied
            assertTrue(applied.modified)
            assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, kalamaAcdb.absolutePath).ok)

            val patchedDb = ((AcdbContainerParser.parse(applied.patchedBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db

            // SG 0xb00000ea Speaker VOL_CTRL: MULTICHANNEL_GAIN steps reshaped, while constant 0 dB MASTER_GAIN stays 0 dB!
            val masterRecs = patchedDb.parameters.filter {
                it.subgraphId == 0xB00000EAu && it.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN
            }
            assertTrue(masterRecs.isNotEmpty())
            assertTrue(
                "Constant 0 dB MASTER_GAIN must not double-apply mid-lift",
                masterRecs.all { abs(Q13GainCodec.decode(patchedDb.readPayload(it)).gainDb) < 0.05 },
            )

            val mcSteps = patchedDb.parameters
                .filter { it.subgraphId == 0xB00000EAu && it.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN }
                .map { VolCtrlMultichannelGainCodec.decode(patchedDb.readPayload(it)).entries.first().gainDb }
                .sorted()
            assertEquals(16, mcSteps.size)
            assertEquals(-45.0, mcSteps.first(), 0.05)
            assertEquals(0.0, mcSteps.last(), 0.05)
            assertEquals(-21.0 + 3.982, mcSteps[8], 0.08)

            // Ramp curve updated to 1 (Exponential dB) & MFC resampler updated to dyn=1, quality=2
            val rampRec = patchedDb.parameters.first {
                it.subgraphId == 0xB0000008u && it.paramId == AcdbKeyCatalog.PID_VOL_CTRL_GAIN_RAMP_PARAMETERS
            }
            assertEquals(1u, VolCtrlRampParams.decode(patchedDb.readPayload(rampRec)).rampingCurve)
            val mfcResampRec = patchedDb.parameters.first {
                it.subgraphId == 0xB0000008u && it.paramId == AcdbKeyCatalog.PID_MFC_RESAMPLER_CFG
            }
            val resampCfg = MfcResamplerConfig.decode(patchedDb.readPayload(mfcResampRec))
            assertEquals(1, resampCfg.dynamicMode)
            assertEquals(2, resampCfg.resamplerType)
            assertEquals(0, resampCfg.useHwResampler)
        }

        if (lavenderSpeakerFile.isFile && lavenderHeadsetFile.isFile) {
            val spkBytes = lavenderSpeakerFile.readBytes()
            val hsBytes = lavenderHeadsetFile.readBytes()
            val legWs = AcdbTunerInspector.inspectFiles(
                mapOf(
                    lavenderSpeakerFile.absolutePath to spkBytes,
                    lavenderHeadsetFile.absolutePath to hsBytes,
                ),
            )
            // Zeroed Q13=0 (-144 dB) RX_CODEC_GAIN must NOT pollute baselineGainDb!
            val legSpk = legWs.tracts.getValue(AcdbTractCategory.SPEAKER)
            assertTrue("Legacy Speaker baselineGainDb must be > -20 dB, got ${legSpk.gain?.baselineGainDb}", legSpk.gain!!.baselineGainDb > -20.0)
            assertTrue(legSpk.gain.volumeStepsDb.size >= 15)

            val legRecipe = AcdbTunerRecipeCodec.toRecipe(
                AcdbTunerDraftBundle(
                    tracts = mapOf(
                        AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                            tract = AcdbTractCategory.SPEAKER,
                            volCurveMidLiftDb = 4.5,
                        ),
                    ),
                ),
            )
            val legApplied = AcdbRecipeEngine.applyToBytes(spkBytes, legRecipe, lavenderSpeakerFile.absolutePath) as AcdbRecipeApplyOutcome.Applied
            assertTrue(legApplied.modified)
            assertTrue(AcdbPureKotlinVerifier.verifyBytes(legApplied.patchedBytes, lavenderSpeakerFile.absolutePath).ok)
        }
    }

    @Test
    fun stereoBalance_splitsVolCtrlAllChOnKalamaAndScalesChMixer2x2OnIshtarWithoutDoubleAttenuation() {
        val balanceDraft = AcdbTunerDraftBundle(
            tracts = mapOf(
                AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.SPEAKER,
                    stereoBalanceDb = 3.0, // Shift +3 dB toward Right/Bottom -> attenuate Left/Top by -3.0 dB, Right/Bottom stays 0.0 dB
                ),
            ),
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(balanceDraft)

        if (kalamaAcdb.isFile) {
            val stockBytes = kalamaAcdb.readBytes()
            val stockDb = ((AcdbContainerParser.parse(stockBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db
            val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, kalamaAcdb.absolutePath) as AcdbRecipeApplyOutcome.Applied
            assertTrue(applied.modified)
            assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, kalamaAcdb.absolutePath).ok)

            val patchedDb = ((AcdbContainerParser.parse(applied.patchedBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db

            // In SG 0xb0000008 (which has BOTH VOL_CTRL_MULTICHANNEL_GAIN and CHMIXER_COEFF):
            // VOL_CTRL_MULTICHANNEL_GAIN splits ALL_CH into L=-3.0 dB, R=0.0 dB, remainder=0.0 dB
            val mcRec = patchedDb.parameters.first {
                it.subgraphId == 0xB0000008u && it.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN
            }
            val mcCfg = VolCtrlMultichannelGainCodec.decode(patchedDb.readPayload(mcRec))
            val leftEntry = mcCfg.entries.first { it.channelMask.activeChannelTypes() == listOf(1) }
            val rightEntry = mcCfg.entries.first { it.channelMask.activeChannelTypes() == listOf(2) }
            assertEquals(-3.0, leftEntry.gainDb, 0.05)
            assertEquals(0.0, rightEntry.gainDb, 0.05)

            // And CHMIXER_COEFF in SG 0xb0000008 MUST remain untouched so L is NOT attenuated twice (-6 dB)!
            for (i in stockDb.parameters.indices) {
                val sRec = stockDb.parameters[i]
                if (sRec.subgraphId == 0xB0000008u && sRec.paramId == AcdbKeyCatalog.PID_CHMIXER_COEFF) {
                    assertArrayEquals(stockDb.readPayload(sRec), patchedDb.readPayload(patchedDb.parameters[i]))
                }
            }
        }

        if (ishtarFile.isFile) {
            val stockBytes = ishtarFile.readBytes()
            val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, ishtarFile.absolutePath) as AcdbRecipeApplyOutcome.Applied
            assertTrue(applied.modified)
            assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, ishtarFile.absolutePath).ok)

            val patchedDb = ((AcdbContainerParser.parse(applied.patchedBytes, ishtarFile.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db

            // On ishtar SG 0xb0000025 (no VOL_CTRL, has 2->2ch CHMIXER_COEFF): row L is scaled by -3 dB (~0.7079), row R stays 1.0!
            val chMixerRec = patchedDb.parameters.first {
                it.subgraphId == 0xB0000025u &&
                    it.paramId == AcdbKeyCatalog.PID_CHMIXER_COEFF &&
                    ChMixerCoeffCodec.decode(patchedDb.readPayload(it)).hasStereoLrTable
            }
            val table2x2 = ChMixerCoeffCodec.decode(patchedDb.readPayload(chMixerRec)).tables.first { it.isStereoLrTwoByTwo }
            assertEquals(0.7079, table2x2.coeffLinearAt(0, 0), 0.01)
            assertEquals(1.0, table2x2.coeffLinearAt(1, 1), 0.005)
        }
    }

    @Test
    fun offloadPoplessEqBassSwitchesDolbyMsppAndDrcProc_patchAndSyncMtluWithoutTouchingHeadphones() {
        if (!kalamaAcdb.isFile) return
        val stockBytes = kalamaAcdb.readBytes()
        val stockDb = ((AcdbContainerParser.parse(stockBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db
        val hpExclusive = AcdbKeyCatalog.partitionAudioReachSubgraphs(stockDb)
            .exclusiveDeviceSubgraphsByCategory[AcdbTractCategory.HEADPHONES].orEmpty()

        val bundle = AcdbTunerDraftBundle(
            tracts = mapOf(
                AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.SPEAKER,
                    msppEnabledOverride = true,
                ),
            ),
            sharedStreamDraft = AcdbSharedStreamPpDraft(
                eqActive = true,
                eqMode = AcdbIirPatchMode.REPLACE_CASCADE,
                eqBands = listOf(
                    RbjFilterSpec(RbjFilterType.LOW_SHELF, 85.0, 3.0, 0.707),
                    RbjFilterSpec(RbjFilterType.PEAKING, 3500.0, 1.5, 1.2),
                ),
                bassBoostEnabledOverride = true, // Enables stock 1000 strength without modifying PID_BASS_BOOST_STRENGTH
                virtualizerEnabledOverride = false,
                reverbEnabledOverride = true,
            ),
        )

        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle, targetDeviceHint = "kalama")
        val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, kalamaAcdb.absolutePath) as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)
        assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, kalamaAcdb.absolutePath).ok)

        val patchedDb = ((AcdbContainerParser.parse(applied.patchedBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db

        // 1. ADSP MSPP (0x070010de) in Speaker DevicePP 0xb0000153 is now ENABLED
        val msppEn = patchedDb.parameters.filter {
            it.subgraphId == 0xB0000153u &&
                it.moduleId == AcdbKeyCatalog.MID_MSPP &&
                it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
        }
        assertTrue(msppEn.isNotEmpty())
        assertTrue(msppEn.all { ModuleEnableCodec.decode(patchedDb.readPayload(it)) })

        // 2. Shared StreamPP Popless EQ (0xb0000010 / 0xb0000012) is ENABLED across CDLU & MTLU with 2 custom bands
        val poplessEn = patchedDb.parameters.filter {
            it.subgraphId in setOf(0xB0000010u, 0xB0000012u) &&
                it.moduleId == AcdbKeyCatalog.MID_POPLESS_EQUALIZER &&
                it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
        }
        assertTrue(poplessEn.isNotEmpty())
        assertTrue(poplessEn.all { ModuleEnableCodec.decode(patchedDb.readPayload(it)) })

        val poplessCfgs = patchedDb.parameters.filter {
            it.subgraphId in setOf(0xB0000010u, 0xB0000012u) &&
                it.paramId == AcdbKeyCatalog.PID_EQ_CONFIG
        }
        assertTrue(poplessCfgs.isNotEmpty())
        assertTrue(poplessCfgs.all { PoplessEqCodec.decode(patchedDb.readPayload(it)).bands.size == 2 })

        // 3. Bass Boost 0x08001026 is forced ON while Virtualizer 0x08001026 is forced OFF, and DRC Proc (0x07001059) is ON
        val bbEn = patchedDb.parameters.filter {
            it.subgraphId in setOf(0xB0000010u, 0xB0000012u) &&
                it.moduleId == AcdbKeyCatalog.MID_BASS_BOOST &&
                it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
        }
        assertTrue(bbEn.isNotEmpty() && bbEn.all { ModuleEnableCodec.decode(patchedDb.readPayload(it)) })

        val virtEn = patchedDb.parameters.filter {
            it.subgraphId in setOf(0xB0000010u, 0xB0000012u) &&
                it.moduleId == AcdbKeyCatalog.MID_VIRTUALIZER &&
                it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
        }
        assertTrue(virtEn.isNotEmpty() && virtEn.none { ModuleEnableCodec.decode(patchedDb.readPayload(it)) })

        val drcProcEn = patchedDb.parameters.filter {
            it.subgraphId in setOf(0xB0000010u, 0xB0000012u) &&
                it.moduleId == AcdbKeyCatalog.MID_DYNAMIC_RANGE_PROC &&
                it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
        }
        assertTrue(drcProcEn.isNotEmpty() && drcProcEn.all { ModuleEnableCodec.decode(patchedDb.readPayload(it)) })

        // 4. Exclusive HEADPHONES subgraphs remain 100% untouched
        for (i in stockDb.parameters.indices) {
            val sRec = stockDb.parameters[i]
            if (sRec.subgraphId in hpExclusive) {
                assertArrayEquals(stockDb.readPayload(sRec), patchedDb.readPayload(patchedDb.parameters[i]))
            }
        }
    }
}
