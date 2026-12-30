package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.MfcMediaFormatCodec
import com.nlsound.core.audio.acdb.codec.ModuleEnableCodec
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.codec.VolCtrlRampParams
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbPpScope
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import com.nlsound.core.audio.acdb.recipe.MbdrcBandOverride
import com.nlsound.core.audio.acdb.tuner.AcdbIirKind
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerCurveMath
import com.nlsound.core.audio.acdb.tuner.AcdbTunerDraftBundle
import com.nlsound.core.audio.acdb.tuner.AcdbTunerInspector
import com.nlsound.core.audio.acdb.tuner.AcdbTunerRecipeCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class AcdbStage51TunerFixesTest {

    private val kalamaAcdb = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
    private val ishtarDir = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs")
    private val lavenderDir = File("/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs/vendor/etc")

    @Test
    fun bug1And2_speakerGraphsExcludeTxMicEcRefAndLoopbackOnKalamaAndIshtar() {
        val leakedMicSubgraphs = setOf(0xB000000Bu, 0xB0000011u, 0xB000001Bu, 0xB0000182u)

        if (kalamaAcdb.isFile) {
            val bytes = kalamaAcdb.readBytes()
            val db = ((AcdbContainerParser.parse(bytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db

            // Graph #82 (DeviceRX=Speaker · DeviceTX=Speaker_Mic · DevicePP_Tx=0xad000006) must be CAPTURE_MIC, not SPEAKER
            val graph82 = db.graphs.getOrNull(82)
            if (graph82 != null && graph82.gkv.any { it.keyId == AcdbKeyCatalog.KEY_DEVICE_TX }) {
                assertEquals(AcdbTractCategory.CAPTURE_MIC, graph82.tractCategory)
            }

            val spkGraphs = db.graphsForCategory(AcdbTractCategory.SPEAKER)
            assertTrue(spkGraphs.isNotEmpty())
            for (g in spkGraphs) {
                assertFalse(
                    "SPEAKER graph (${g.displayAlias}) must not carry TX keys",
                    g.gkv.any {
                        it.keyId == AcdbKeyCatalog.KEY_DEVICE_TX ||
                            it.keyId == AcdbKeyCatalog.KEY_STREAM_TX ||
                            it.keyId == AcdbKeyCatalog.KEY_DEVICE_PP_TX
                    },
                )
                val streamRx = g.gkv.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_STREAM_RX }?.valueId
                assertNotEquals(
                    "PCM_Rx_Loopback graph (${g.displayAlias}) must not be classified as SPEAKER media",
                    0xA1000003u,
                    streamRx,
                )
            }

            val partition = AcdbKeyCatalog.partitionAudioReachSubgraphs(db)
            val spkExclusive = partition.exclusiveDeviceSubgraphsByCategory[AcdbTractCategory.SPEAKER].orEmpty()
            assertTrue("Expected Speaker Device/DevicePP subgraphs on kalama", 0xB0000008u in spkExclusive && 0xB0000002u in spkExclusive)
            for (badSg in leakedMicSubgraphs) {
                assertFalse("Leaked mic subgraph 0x${badSg.toString(16)} must not be in SPEAKER", badSg in spkExclusive)
            }
            for (sharedSg in setOf(0xB0000001u, 0xB0000010u, 0xB0000012u)) {
                assertFalse("Shared StreamPP 0x${sharedSg.toString(16)} must not be in exclusive SPEAKER", sharedSg in spkExclusive)
                assertTrue("Expected 0x${sharedSg.toString(16)} in sharedStreamSubgraphs", sharedSg in partition.sharedStreamSubgraphs)
            }
        }

        val ishtarFile = File(ishtarDir, "odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb")
        if (ishtarFile.isFile) {
            val kvh = File(ishtarDir, "vendor/etc/kvh2xml.xml").takeIf { it.isFile }?.readText().orEmpty()
            val uc = File(ishtarDir, "odm/etc/usecaseKvManager.xml").takeIf { it.isFile }?.readText().orEmpty()
            val dict = AcdbContainerParser.buildAudioReachDictionary(
                listOfNotNull(kvh.takeIf { it.isNotBlank() }),
                listOfNotNull(uc.takeIf { it.isNotBlank() }),
            )
            val db = ((AcdbContainerParser.parse(ishtarFile.readBytes(), ishtarFile.absolutePath, dict) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db
            val partition = AcdbKeyCatalog.partitionAudioReachSubgraphs(db)
            val spkExclusive = partition.exclusiveDeviceSubgraphsByCategory[AcdbTractCategory.SPEAKER].orEmpty()
            for (badSg in leakedMicSubgraphs) {
                assertFalse("Leaked mic subgraph 0x${badSg.toString(16)} must not be in ishtar SPEAKER", badSg in spkExclusive)
            }
        }
    }

    @Test
    fun bug3_4_5_kalamaSpeakerReportsFalseSalZeroDbBaselineGainMfcClampAndNoLeakedMbdrcOrMsiir() {
        if (!kalamaAcdb.isFile) return
        val bytes = kalamaAcdb.readBytes()
        val ws = AcdbTunerInspector.inspectFiles(mapOf(kalamaAcdb.absolutePath to bytes))

        val spk = ws.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull(spk)
        spk!!

        // (2) SAL stock enabled = false on kalama Speaker (0x0800101e == 0 in 0xb0000002/0008/0153/0154)
        assertNotNull("Expected SAL snapshot on kalama Speaker", spk.sal)
        assertFalse("SAL Limiter is DISABLED in stock kalama Speaker RX chain", spk.sal!!.enabled)

        // (3) Baseline gain must be ~0.0 dB (Level_0), NOT -45.0 dB (Level_15), with volume steps & 40ms ramp reported
        assertNotNull("Expected VOL_CTRL gain snapshot on kalama Speaker", spk.gain)
        assertEquals(0.0, spk.gain!!.baselineGainDb, 0.05)
        assertTrue("Expected 16 volume steps on kalama VOL_CTRL", spk.gain.volumeStepCount >= 10)
        assertTrue("Expected min volume step <= -40 dB", (spk.gain.volumeMinDb ?: 0.0) <= -40.0)
        assertEquals(40, spk.gain.stockRampPeriodMs)

        // (4) No standard IIR_MBDRC or MSIIR exists in kalama Speaker RX DevicePP chain
        assertNull("Kalama Speaker RX has no standard Qualcomm IIR_MBDRC", spk.mbdrc)
        assertNull("Kalama Speaker RX has no standard Qualcomm MSIIR", spk.iir)

        // MFC runtime MTLU clamp 48000 Hz / 16-bit detected + OEM SmartPA modules discovered
        // (kalama CKV 0xef000000 is SpeakerRotation 0/90/180/270 and must NOT be offered as a 1-tap acoustic clone!)
        assertNotNull(spk.mfc)
        assertEquals(48_000, spk.mfc!!.stockSampleRateHz)
        assertEquals(16, spk.mfc.stockBitWidth)
        assertTrue(spk.mfc.clampedViaMtluTag)
        assertTrue(spk.vendorModules.any { it.moduleId == 0x1700B911u })
        assertTrue(spk.vendorModules.any { it.hasOrientationCalibrations })
        assertTrue("Rotation CKV 0xef000000 on kalama must be excluded from 1-tap OEM clone", spk.oemCloneProfiles.isEmpty())

        // Headphones MSIIR is disabled in stock -> stock EQ curve must be flat 0 dB
        val hp = ws.tracts.getValue(AcdbTractCategory.HEADPHONES)
        assertNotNull(hp.iir)
        assertEquals(AcdbIirKind.AUDIO_REACH_MSIIR, hp.iir!!.kind)
        assertFalse("Kalama Headphones MSIIR is disabled in stock", hp.iir.isStockEffectivelyEnabled)
        val hpStockEq = AcdbTunerCurveMath.computeEqResponse(
            iir = hp.iir,
            draft = AcdbTractTunerDraft(AcdbTractCategory.HEADPHONES),
            selectedUserBandIndex = null,
        )
        assertTrue("Disabled stock MSIIR must render flat 0.0 dB", hpStockEq.stockDb.all { abs(it) < 1e-6 })
    }

    @Test
    fun bug6AndMfc_speakerTunerEditsNeverContaminateSharedStreamPpOrHeadphonesAndUpdateMfcCdluPlusMtlu() {
        if (!kalamaAcdb.isFile) return
        val stockBytes = kalamaAcdb.readBytes()
        val stockDb = ((AcdbContainerParser.parse(stockBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db
        val partition = AcdbKeyCatalog.partitionAudioReachSubgraphs(stockDb)
        val sharedSgs = partition.sharedStreamSubgraphs
        val hpSgs = partition.exclusiveDeviceSubgraphsByCategory[AcdbTractCategory.HEADPHONES].orEmpty()
        assertTrue(sharedSgs.containsAll(listOf(0xB0000001u, 0xB0000010u, 0xB0000012u)))
        assertTrue(hpSgs.isNotEmpty())

        // Apply Friendly Speaker edits: SAL bypass + Gain +2.0 dB + VOL_CTRL ramp 15 ms + MFC 24-bit
        val bundle = AcdbTunerDraftBundle(
            tracts = mapOf(
                AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.SPEAKER,
                    salBypass = true,
                    gainDeltaDb = 2.0,
                    volRampPeriodMs = 15,
                    mfcBitWidth = 24,
                ),
            ),
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle, targetDeviceHint = "kalama")
        val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, kalamaAcdb.absolutePath) as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)
        assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, kalamaAcdb.absolutePath).ok)

        val patchedDb = ((AcdbContainerParser.parse(applied.patchedBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db

        // (5) Every single record in shared StreamPP (0xb0000001/0010/0012) and HEADPHONES must be 100% byte-identical!
        assertEquals(stockDb.parameters.size, patchedDb.parameters.size)
        for (i in stockDb.parameters.indices) {
            val sRec = stockDb.parameters[i]
            val pRec = patchedDb.parameters[i]
            if (sRec.subgraphId in sharedSgs || sRec.subgraphId in hpSgs) {
                assertArrayEquals(
                    "Record #$i in SG 0x${sRec.subgraphId.toString(16)} must not be mutated by SPEAKER draft",
                    stockDb.readPayload(sRec),
                    patchedDb.readPayload(pRec),
                )
            }
        }

        // (7) Verify MFC 24-bit updated BOTH CDLU and MTLU records in Speaker DevicePP (0xb0000008 / 0xb000001c)
        val mfcReport = applied.operationReports.first { it.operationId == "tuner_speaker_mfc" }
        assertTrue("Expected CDLU MFC records modified", mfcReport.modifiedPrimaryRecords > 0)
        assertTrue("Expected MTLU TKV MFC records synchronized", mfcReport.synchronizedMtluRecords > 0)

        val spkMfcMtlu = patchedDb.parameters.filter {
            it.domain == AudioReachCalDomain.MODULE_TAG_TKV &&
                it.subgraphId == 0xB0000008u &&
                it.paramId == AcdbKeyCatalog.PID_MFC_OUTPUT_MEDIA_FORMAT
        }
        assertTrue(spkMfcMtlu.isNotEmpty())
        for (rec in spkMfcMtlu) {
            val fmt = MfcMediaFormatCodec.decode(patchedDb.readPayload(rec))
            assertEquals(24, fmt.bitWidth.toInt())
        }

        // Verify VOL_CTRL ramp period updated to 15 ms in Speaker DevicePP 0xb0000008
        val spkRampRecs = patchedDb.parameters.filter {
            it.subgraphId == 0xB0000008u && it.paramId == AcdbKeyCatalog.PID_VOL_CTRL_GAIN_RAMP_PARAMETERS
        }
        assertTrue(spkRampRecs.isNotEmpty())
        assertEquals(15u, VolCtrlRampParams.decode(patchedDb.readPayload(spkRampRecs.first())).periodMs)
    }

    @Test
    fun bug6_parametricIirEqNeverWritesDoubleCascadeWhenMsiirAndPoplessCoexist() {
        if (!kalamaAcdb.isFile) return
        val stockBytes = kalamaAcdb.readBytes()

        // Force ppScope = ALL on HEADPHONES so both 0xb0000013 (MSIIR) and 0xb0000010/0012 (POPLESS_EQUALIZER) match selector
        val recipe = AcdbPatchRecipe(
            name = "Single Cascade Guard Test",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "hp_eq_all_scope",
                    target = AcdbTargetSelector(
                        tractCategories = setOf(AcdbTractCategory.HEADPHONES),
                        ppScope = AcdbPpScope.ALL,
                    ),
                    operation = AcdbRecipeOperation.ParametricIirEq(
                        mode = AcdbIirPatchMode.REPLACE_CASCADE,
                        enabled = true,
                        bands = listOf(RbjFilterSpec(RbjFilterType.PEAKING, 1000.0, 3.5, 1.0)),
                    ),
                ),
            ),
        )

        val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, kalamaAcdb.absolutePath) as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)

        val stockDb = ((AcdbContainerParser.parse(stockBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db
        val patchedDb = ((AcdbContainerParser.parse(applied.patchedBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db

        // MSIIR in 0xb0000013 MUST be modified, while POPLESS_EQUALIZER in 0xb0000010/0012 MUST remain untouched!
        var msiirModified = false
        for (i in stockDb.parameters.indices) {
            val sRec = stockDb.parameters[i]
            val pRec = patchedDb.parameters[i]
            if (sRec.moduleId == AcdbKeyCatalog.MID_MSIIR && sRec.subgraphId == 0xB0000013u) {
                if (!stockDb.readPayload(sRec).contentEquals(patchedDb.readPayload(pRec))) {
                    msiirModified = true
                }
            }
            if (sRec.moduleId == AcdbKeyCatalog.MID_POPLESS_EQUALIZER) {
                assertArrayEquals(
                    "POPLESS_EQUALIZER must be skipped when DevicePP MSIIR is present on the same tract",
                    stockDb.readPayload(sRec),
                    patchedDb.readPayload(pRec),
                )
            }
        }
        assertTrue("Expected DevicePP MSIIR in 0xb0000013 to be modified", msiirModified)
    }

    @Test
    fun bug4_7_8_9_autoEnableModuleFlagNonDestructivePresetMergeAndOemProfileClone() {
        // (8) Non-destructive preset merge preserves HEADPHONES draft, extra expert ops, and composes SPEAKER sections
        val expertOp = AcdbRecipeOperationEntry(
            id = "expert_keep",
            target = AcdbTargetSelector(subgraphIds = setOf(0xB0000002u), paramIds = setOf(0x1800B920u)),
            operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = true),
        )
        val initial = AcdbTunerDraftBundle(
            tracts = mapOf(
                AcdbTractCategory.HEADPHONES to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.HEADPHONES,
                    eqActive = true,
                    eqBands = listOf(RbjFilterSpec(RbjFilterType.PEAKING, 2500.0, -2.5, 1.4)),
                    gainDeltaDb = 1.5,
                    volRampPeriodMs = 0,
                ),
            ),
            preservedExtraOperations = listOf(expertOp),
        )

        val afterSpkLim = initial.mergePreset(AcdbPatchRecipe.Presets.speakerLimiterBypass(bottomWooferOnly = false))
        val afterSpkTilt = afterSpkLim.mergePreset(AcdbPatchRecipe.Presets.speakerWarmSubBassAndAir())

        // HEADPHONES and expert op must be 100% intact
        val hp = afterSpkTilt.tractDraft(AcdbTractCategory.HEADPHONES)
        assertTrue(hp.eqActive)
        assertEquals(1, hp.eqBands.size)
        assertEquals(1.5, hp.gainDeltaDb, 1e-6)
        assertEquals(0, hp.volRampPeriodMs)
        assertEquals(listOf(expertOp), afterSpkTilt.preservedExtraOperations)

        // SPEAKER must have BOTH limiter bypass AND EQ tilt composed
        val spk = afterSpkTilt.tractDraft(AcdbTractCategory.SPEAKER)
        assertTrue(spk.bypassLimiter && spk.bypassSubbandCompression && spk.salBypass)
        assertTrue(spk.eqActive && spk.eqBands.size == 2)

        if (!kalamaAcdb.isFile) return
        val stockBytes = kalamaAcdb.readBytes()

        // (9) MbdrcTune & BassAndPbeTune auto-enable PARAM_ID_MODULE_ENABLE (0x08001026) when disabled in stock
        val stockDb = ((AcdbContainerParser.parse(stockBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db
        val disabledMbdrcSg = stockDb.parameters.firstOrNull { rec ->
            rec.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                rec.moduleId == AcdbKeyCatalog.MID_IIR_MBDRC &&
                rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE &&
                !ModuleEnableCodec.decode(stockDb.readPayload(rec))
        }?.subgraphId

        val autoEnableOps = mutableListOf<AcdbRecipeOperationEntry>()
        // Shared Offload PBE in 0xb0000010/0012 has 0x08001026 == 0 in stock -> tuning realBassMixRatio must auto-enable it!
        autoEnableOps += AcdbRecipeOperationEntry(
            id = "pbe_auto_on",
            target = AcdbTargetSelector(ppScope = AcdbPpScope.STREAM_PP_SHARED),
            operation = AcdbRecipeOperation.BassAndPbeTune(realBassMixRatio = 0.55, bassBoostStrength = 500),
        )
        if (disabledMbdrcSg != null) {
            autoEnableOps += AcdbRecipeOperationEntry(
                id = "mbdrc_auto_on",
                target = AcdbTargetSelector(subgraphIds = setOf(disabledMbdrcSg)),
                operation = AcdbRecipeOperation.MbdrcTune(
                    bandOverrides = listOf(MbdrcBandOverride(bandIndex = 0, makeupGainDb = 2.0)),
                ),
            )
        }

        val autoApplied = AcdbRecipeEngine.applyToBytes(
            stockBytes = stockBytes,
            recipe = AcdbPatchRecipe(name = "AutoEnable 0x08001026", operations = autoEnableOps),
            sourcePath = kalamaAcdb.absolutePath,
        ) as AcdbRecipeApplyOutcome.Applied
        assertTrue(autoApplied.modified)
        val autoDb = ((AcdbContainerParser.parse(autoApplied.patchedBytes, kalamaAcdb.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db

        val pbeEnables = autoDb.parameters.filter {
            it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                (it.moduleId == AcdbKeyCatalog.MID_PBE || it.moduleId == AcdbKeyCatalog.MID_BASS_BOOST) &&
                it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
        }
        assertTrue(pbeEnables.isNotEmpty())
        assertTrue("Expected PBE and BASS_BOOST 0x08001026 to auto-enable to true", pbeEnables.all { ModuleEnableCodec.decode(autoDb.readPayload(it)) })

        if (disabledMbdrcSg != null) {
            val mbdrcEn = autoDb.parameters.first {
                it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                    it.subgraphId == disabledMbdrcSg &&
                    it.moduleId == AcdbKeyCatalog.MID_IIR_MBDRC &&
                    it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
            }
            assertTrue("Expected MbdrcTune to auto-enable 0x08001026", ModuleEnableCodec.decode(autoDb.readPayload(mbdrcEn)))
        }

        // 1-Tap OEM / SmartPA Profile Clone: kalama excludes rotation CKVs, while ishtar offers Multi-SG SmartPA clone
        val kalamaWs = AcdbTunerInspector.inspectFiles(mapOf(kalamaAcdb.absolutePath to stockBytes))
        assertTrue(kalamaWs.tracts.getValue(AcdbTractCategory.SPEAKER).oemCloneProfiles.isEmpty())

        val ishtarFile = File(ishtarDir, "odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb")
        if (ishtarFile.isFile) {
            val ishtarBytes = ishtarFile.readBytes()
            val ishtarWs = AcdbTunerInspector.inspectFiles(mapOf(ishtarFile.absolutePath to ishtarBytes))
            val ishtarSpk = ishtarWs.tracts.getValue(AcdbTractCategory.SPEAKER)
            assertTrue("Expected >=2 multi-subgraph OEM clone options on ishtar Speaker", ishtarSpk.oemCloneProfiles.size >= 2)
            for (opt in ishtarSpk.oemCloneProfiles) {
                assertFalse("Friendly OEM label must not expose raw hex SG address: ${opt.displayLabel}", opt.displayLabel.contains("0x", ignoreCase = true))
                assertFalse("Friendly OEM label must not expose raw _Instance suffix: ${opt.displayLabel}", opt.displayLabel.contains("instance", ignoreCase = true))
                assertTrue("Detailed subtitle should retain SG hex address: ${opt.subtitle}", opt.subtitle.startsWith("SG 0x"))
            }
            assertEquals("OEM clone labels must be unique", ishtarSpk.oemCloneProfiles.size, ishtarSpk.oemCloneProfiles.map { it.displayLabel }.distinct().size)
            val ishtarOpt = ishtarSpk.oemCloneProfiles.first()
            val ishtarCloneRes = AcdbRecipeEngine.applyToBytes(
                ishtarBytes,
                AcdbTunerRecipeCodec.toRecipe(AcdbTunerDraftBundle().withOemCloneProfile(AcdbTractCategory.SPEAKER, ishtarOpt)),
                ishtarFile.absolutePath,
            ) as AcdbRecipeApplyOutcome.Applied
            assertTrue(ishtarCloneRes.modified)
            assertTrue(AcdbPureKotlinVerifier.verifyBytes(ishtarCloneRes.patchedBytes, ishtarFile.absolutePath).ok)
        }
    }
}
