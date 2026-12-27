package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.ActiveConfigGraphResolver
import com.nlsound.core.audio.AudioFileInventory
import com.nlsound.core.audio.acdb.codec.AcdbChannelMask
import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.AcdbDspFixedPoint
import com.nlsound.core.audio.acdb.codec.BiquadDspMath
import com.nlsound.core.audio.acdb.codec.DecodedAcdbParam
import com.nlsound.core.audio.acdb.codec.DynamicResamplerConfig
import com.nlsound.core.audio.acdb.codec.MfcResamplerConfig
import com.nlsound.core.audio.acdb.codec.NormalizedBiquad
import com.nlsound.core.audio.acdb.codec.PoplessEqBand
import com.nlsound.core.audio.acdb.codec.PoplessEqConfig
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.codec.SpV2StaticConfig
import com.nlsound.core.audio.acdb.codec.SpV2StaticConfigCodec
import com.nlsound.core.audio.acdb.codec.VolCtrlChannelGainEntry
import com.nlsound.core.audio.acdb.codec.VolCtrlMultichannelGainCodec
import com.nlsound.core.audio.acdb.codec.VolCtrlMultichannelGainConfig
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbChannelSelector
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import com.nlsound.core.audio.acdb.tuner.AcdbGlobalResamplerPreset
import com.nlsound.core.audio.acdb.tuner.AcdbSharedStreamPpDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerDraftBundle
import com.nlsound.core.audio.acdb.tuner.AcdbMicHardwareTruth
import com.nlsound.core.audio.acdb.tuner.AcdbTunerInspector
import com.nlsound.core.audio.acdb.tuner.AcdbTunerRecipeCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AcdbAuditRegressionTest {

    @Test
    fun `V2 multichannel gain splits fixed 16B and group-mask channels for stereo balance`() {
        // 16-byte fixed V2 mask with populated rawV2BytesHex (as produced by AcdbChannelMask.readV2)
        val raw16 = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x6) // L + R
            .putInt(0)
            .putInt(0)
            .putInt(0)
            .array()
        val fixedMask = AcdbChannelMask.readV2(ByteBuffer.wrap(raw16).order(ByteOrder.LITTLE_ENDIAN), fixedMaskBytes = 16)
        assertTrue(fixedMask.rawV2BytesHex.isNotEmpty())

        val cfgFixed = VolCtrlMultichannelGainConfig(
            isV2Param = true,
            entries = listOf(VolCtrlChannelGainEntry(fixedMask, AcdbDspFixedPoint.Q28_ONE.toUInt())),
        )
        val balancedFixed = cfgFixed.withStereoBalanceOffsetsDb(leftOffsetDb = -3.0, rightOffsetDb = 0.0)
        assertEquals(2, balancedFixed.entries.size)
        val decodedFixed = VolCtrlMultichannelGainCodec.decode(balancedFixed.encode(), isV2Param = true)
        assertEquals(2, decodedFixed.entries.size)
        assertEquals(listOf(1), decodedFixed.entries[0].channelMask.activeChannelTypes())
        assertEquals(-3.0, decodedFixed.entries[0].gainDb, 0.1)
        assertEquals(listOf(2), decodedFixed.entries[1].channelMask.activeChannelTypes())
        assertEquals(0.0, decodedFixed.entries[1].gainDb, 0.1)

        // Variable group-mask V2 (u32 groupMask=0x1 + u32 word0=0x6)
        val rawGroup = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x1)
            .putInt(0x6)
            .array()
        val groupMask = AcdbChannelMask.readV2(ByteBuffer.wrap(rawGroup).order(ByteOrder.LITTLE_ENDIAN), fixedMaskBytes = null)
        assertTrue(groupMask.isV2GroupMask)
        val cfgGroup = VolCtrlMultichannelGainConfig(
            isV2Param = true,
            entries = listOf(VolCtrlChannelGainEntry(groupMask, AcdbDspFixedPoint.Q28_ONE.toUInt())),
        )
        val balancedGroup = cfgGroup.withStereoBalanceOffsetsDb(leftOffsetDb = 0.0, rightOffsetDb = -4.5)
        assertEquals(2, balancedGroup.entries.size)
        assertTrue(balancedGroup.entries.all { it.channelMask.isV2GroupMask && it.channelMask.byteSize == 8 })
        assertEquals(-4.5, balancedGroup.entries[1].gainDb, 0.1)
    }

    @Test
    fun `PoplessEq withFlatZeroGain disables HPF LPF and Notch filter types`() {
        val cfg = PoplessEqConfig(
            pregainQ27 = AcdbDspFixedPoint.Q27_ONE,
            presetId = PoplessEqConfig.CUSTOM_PRESET_ID,
            bands = listOf(
                PoplessEqBand(PoplessEqBand.TYPE_BASS_CUT_HPF, 120_000, 0, 181, 0),
                PoplessEqBand(PoplessEqBand.TYPE_TREBLE_CUT_LPF, 12_000_000, 0, 181, 1),
                PoplessEqBand(PoplessEqBand.TYPE_BAND_PEAKING, 3_000_000, -600, 512, 2),
            ),
        )
        val flat = cfg.withFlatZeroGain()
        assertTrue(flat.bands.all { it.filterType == PoplessEqBand.TYPE_NONE && it.gainMillibels == 0 })
    }

    @Test
    fun `SharedStreamPpDraft hasEqEdits treats REPLACE_CASCADE as active and empty APPEND_CASCADE as inactive`() {
        val emptyAppend = AcdbSharedStreamPpDraft(
            eqActive = true,
            eqMode = AcdbIirPatchMode.APPEND_CASCADE,
            eqBands = emptyList(),
        )
        assertFalse(emptyAppend.hasEqEdits)

        val emptyReplace = AcdbSharedStreamPpDraft(
            eqActive = true,
            eqMode = AcdbIirPatchMode.REPLACE_CASCADE,
            eqBands = emptyList(),
        )
        assertTrue(emptyReplace.hasEqEdits)
    }

    @Test
    fun `TunerRecipeCodec preserves mixed channelScope operations losslessly`() {
        val recipe = AcdbPatchRecipe(
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "mbdrc_r_only",
                    target = AcdbTargetSelector(
                        tractCategories = setOf(AcdbTractCategory.SPEAKER),
                        channelSelector = AcdbChannelSelector(scope = AcdbChannelScope.CHANNEL_R_SECONDARY),
                    ),
                    operation = AcdbRecipeOperation.MbdrcBypass(bypassLimiter = true),
                ),
                AcdbRecipeOperationEntry(
                    id = "eq_all_ch",
                    target = AcdbTargetSelector(
                        tractCategories = setOf(AcdbTractCategory.SPEAKER),
                        channelSelector = AcdbChannelSelector(scope = AcdbChannelScope.ALL_CHANNELS),
                    ),
                    operation = AcdbRecipeOperation.ParametricIirEq(
                        mode = AcdbIirPatchMode.APPEND_CASCADE,
                        bands = listOf(RbjFilterSpec(RbjFilterType.PEAKING, 100.0, 2.0, 1.0)),
                    ),
                ),
            ),
        )
        val bundle = AcdbTunerRecipeCodec.fromRecipe(recipe)
        val spk = bundle.tracts[AcdbTractCategory.SPEAKER]!!
        assertEquals(AcdbChannelScope.CHANNEL_R_SECONDARY, spk.channelScope)
        assertTrue(spk.bypassLimiter)
        // The conflicting ALL_CHANNELS EQ op must be preserved in preservedExtraOperations
        assertEquals(1, bundle.preservedExtraOperations.size)
        assertEquals("eq_all_ch", bundle.preservedExtraOperations.first().id)

        val roundTripped = AcdbTunerRecipeCodec.toRecipe(bundle)
        assertEquals(2, roundTripped.operations.size)
    }

    @Test
    fun `ActiveConfigGraphResolver prefers hwPlatform board over alphabetical tie`() {
        val inv = AudioFileInventory(
            acdbFiles = listOf(
                "/vendor/etc/acdbdata/IDP/IDP_Speaker_cal.acdb",
                "/vendor/etc/acdbdata/IDP/IDP_Global_cal.acdb",
                "/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb",
                "/vendor/etc/acdbdata/MTP/MTP_Global_cal.acdb",
                "/vendor/etc/acdbdata/QRD/QRD_Speaker_cal.acdb",
                "/vendor/etc/acdbdata/QRD/QRD_Global_cal.acdb",
            ),
        )
        val resolved = ActiveConfigGraphResolver.resolve(
            rawInventory = inv,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = inv.acdbFiles.toSet(),
            soundCardName = "sm7125-wcd937x-snd-card",
            boardPlatform = "atoll",
            hardwareSku = "",
            hwPlatform = "MTP",
        )
        assertTrue(
            "Expected MTP directory to be selected via hwPlatform, got: ${resolved.activeInventory.acdbFiles}",
            resolved.activeInventory.acdbFiles.all { it.contains("/MTP/") },
        )
    }

    @Test
    fun `synthesizeRbj guards against NaN and SpV2StaticConfigCodec persists numHpfStages`() {
        val nanBq = BiquadDspMath.synthesizeRbj(
            RbjFilterSpec(RbjFilterType.PEAKING, Double.NaN, 3.0, 1.0),
            48_000,
        )
        assertEquals(NormalizedBiquad.UNITY_BYPASS, nanBq)

        val raw = ByteArray(20)
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0, 1)
            putInt(4, SpV2StaticConfig.BIT_HPF or SpV2StaticConfig.BIT_EXCURSION)
            putInt(16, 2)
        }
        val decoded = SpV2StaticConfigCodec.decode(raw)
        val updated = SpV2StaticConfigCodec.decode(decoded.withNumHpfStages(1).encode())
        assertEquals(1, updated.numHpfStages)
    }

    @Test
    fun `safeRelOffset rejects Int overflow wrap-around`() {
        assertEquals(-1, safeRelOffset(base = 100, rel = Int.MAX_VALUE, needBytes = 4, limit = 1000))
        assertEquals(-1, safeRelOffset(base = 100, rel = -1, needBytes = 4, limit = 1000))
        assertEquals(120, safeRelOffset(base = 100, rel = 20, needBytes = 4, limit = 1000))
    }

    @Test
    fun `Stage A official AudioReach SPF metadata catalog and resampler wire layouts match mfc_api_h`() {
        // Official + QACT 8.x Definitions.xml catalog coverage (loaded lazily from spf_metadata_catalog.json)
        assertTrue(AcdbSpfMetadataCatalog.PAL_KEY_NAMES.size >= 60)
        assertTrue(AcdbSpfMetadataCatalog.SPF_MODULE_NAMES.size >= 180)
        assertTrue(AcdbSpfMetadataCatalog.SPF_PARAM_NAMES.size >= 700)
        assertTrue(AcdbSpfMetadataCatalog.SPF_PARAM_SCHEMAS.size >= 600)
        assertEquals("PCM_ENC", AcdbKeyCatalog.resolveSpfModuleName(0x07001004u))
        assertEquals("PCM_DEC", AcdbKeyCatalog.resolveSpfModuleName(0x07001005u))
        assertEquals("FIR_FILTER", AcdbKeyCatalog.resolveSpfModuleName(0x07001022u))
        assertEquals("DYNAMIC_RESAMPLER", AcdbKeyCatalog.resolveSpfModuleName(0x07001016u))
        assertEquals("SPEAKER_PROTECTION_V5", AcdbKeyCatalog.resolveSpfModuleName(0x070010E2u))
        assertNotNull(AcdbSpfMetadataCatalog.SPF_PARAM_SCHEMAS[0x080011E8u]) // PARAM_ID_SP_STATIC_CFG
        assertNotNull(AcdbSpfMetadataCatalog.SPF_PARAM_SCHEMAS[0x08001532u]) // PARAM_ID_SPv5_SP_DYNAMIC_CFG
        assertNotNull(AcdbSpfMetadataCatalog.SPF_PARAM_SCHEMAS[0x0800104Du]) // PARAM_ID_MFC_RESAMPLER_CFG

        // PARAM_ID_MFC_RESAMPLER_CFG (0x0800104D): packed LE u32 resampler_type + u32 use_hw_rs + u16 dynamic_mode + u16 delay_type
        val mfcCfg = MfcResamplerConfig(
            resamplerType = MfcResamplerConfig.TYPE_FIR,
            useHwResampler = 0,
            dynamicMode = 1,
            delayType = 0,
        )
        val wire = mfcCfg.encode()
        assertEquals(12, wire.size)
        val bb = ByteBuffer.wrap(wire).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, bb.getInt(0))
        assertEquals(0, bb.getInt(4))
        assertEquals(1, bb.getShort(8).toInt() and 0xFFFF)
        assertEquals(0, bb.getShort(10).toInt() and 0xFFFF)
        assertEquals(mfcCfg, MfcResamplerConfig.decode(wire))
        assertEquals("FIR · SW · Dynamic", mfcCfg.summaryLabel())

        // PARAM_ID_DYNAMIC_RESAMPLER_CONFIG (0x08001025): packed LE 8B
        val dynCfg = DynamicResamplerConfig(useHwResampler = 0, dynamicMode = 1, delayType = 1)
        val dynWire = dynCfg.encode()
        assertEquals(8, dynWire.size)
        assertEquals(dynCfg, DynamicResamplerConfig.decode(dynWire))

        // H2XML schema-driven summary fallback for official SPF param without bespoke codec (e.g. PARAM_ID_REVERB_MODE 0x080010FD)
        val reverbModeBytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(1).array()
        val decoded = AcdbCodecRegistry.decodeAudioReachByIds(
            moduleId = 0x07001059u,
            paramId = 0x080010FDu,
            payload = reverbModeBytes,
            includeRawHex = false,
        )
        assertTrue("Expected SchemaSummary for official SPF param, got $decoded", decoded is DecodedAcdbParam.SchemaSummary)
        assertTrue(decoded.summaryText().contains("reverb_mode"))
    }

    @Test
    fun `Stage C global playback resampler round-trips and patches only clean RX graphs on real AudioReach dumps`() {
        val original = AcdbTunerDraftBundle(
            globalResamplerPreset = AcdbGlobalResamplerPreset.DYNAMIC_FIR_SMOOTH,
        )
        assertTrue(original.hasAnyEdits)
        val recipe = AcdbTunerRecipeCodec.toRecipe(original)
        assertEquals(1, recipe.operations.size)
        val hydrated = AcdbTunerRecipeCodec.fromRecipe(recipe)
        assertEquals(AcdbGlobalResamplerPreset.DYNAMIC_FIR_SMOOTH, hydrated.globalResamplerPreset)
        assertTrue(hydrated.preservedExtraOperations.isEmpty())

        val realDumps = listOf(
            File("/data/data/com.termux/files/home/device_dumps/unknown_acdb_zip/MTP_coast_wcd9378_acdb_cal.acdb"),
            File("/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb"),
        ).filter { it.isFile }

        for (acdbFile in realDumps) {
            val stockBytes = acdbFile.readBytes()
            val ws = AcdbTunerInspector.inspectFiles(mapOf(acdbFile.absolutePath to stockBytes))
            val resamp = ws.globalResampler
            assertNotNull("Expected globalResampler snapshot on ${acdbFile.name}", resamp)
            assertTrue("Expected >10 playback resampler records on ${acdbFile.name}", resamp!!.totalPlaybackRecords > 10)
            assertEquals(AcdbGlobalResamplerPreset.GENERIC_FIR, resamp.dominantPreset)

            val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, acdbFile.absolutePath) as AcdbRecipeApplyOutcome.Applied
            assertTrue(applied.modified)
            assertTrue(
                "Verifier must accept patched ${acdbFile.name}",
                AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, acdbFile.absolutePath).ok,
            )

            val stockDb = ((AcdbContainerParser.parse(stockBytes, acdbFile.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db
            val patchedDb = ((AcdbContainerParser.parse(applied.patchedBytes, acdbFile.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db
            val partition = AcdbKeyCatalog.partitionAudioReachSubgraphs(stockDb)
            val cleanPlaybackSgs = AcdbKeyCatalog.PLAYBACK_OUTPUT_TRACTS
                .flatMap { partition.cleanRxSubgraphsByCategory[it].orEmpty() }
                .toSet()

            var patchedPlaybackCount = 0
            for (i in stockDb.parameters.indices) {
                val sRec = stockDb.parameters[i]
                val pRec = patchedDb.parameters[i]
                if (sRec.subgraphId !in cleanPlaybackSgs) {
                    assertArrayEquals(
                        "Capture/VI/non-playback record #$i in SG 0x${sRec.subgraphId.toString(16)} (${acdbFile.name}) must stay untouched",
                        stockDb.readPayload(sRec),
                        patchedDb.readPayload(pRec),
                    )
                } else if (sRec.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                    sRec.paramId == AcdbKeyCatalog.PID_MFC_RESAMPLER_CFG
                ) {
                    val cfg = MfcResamplerConfig.decode(patchedDb.readPayload(pRec))
                    assertEquals(0, cfg.resamplerType)
                    assertEquals(0, cfg.useHwResampler)
                    assertEquals(1, cfg.dynamicMode)
                    assertEquals(0, cfg.delayType)
                    patchedPlaybackCount++
                }
            }
            assertTrue("Expected >10 playback MFC resamplers upgraded to Dynamic FIR on ${acdbFile.name}", patchedPlaybackCount > 10)
        }
    }

    @Test
    fun `AudioReach Speaker Protection V5 and V7 inspect, chart, round-trip and patch cleanly while preserving Disable_SP`() {
        val coastFile = File("/data/data/com.termux/files/home/device_dumps/unknown_acdb_zip/MTP_coast_wcd9378_acdb_cal.acdb")
        if (!coastFile.isFile) return

        val stockBytes = coastFile.readBytes()
        val ws = AcdbTunerInspector.inspectFiles(mapOf(coastFile.absolutePath to stockBytes))
        val sp = ws.tracts[AcdbTractCategory.SPEAKER]?.speakerProtection
        assertNotNull("Expected AudioReach Speaker Protection on coast SPEAKER tract", sp)
        assertTrue(sp!!.isAudioReach)
        assertEquals("SP V7", sp.spVersionLabel)
        assertTrue(sp.masterEnabled)
        assertTrue(sp.hpfFeatureEnabled)
        assertTrue(sp.thermalFeatureEnabled)
        assertTrue(sp.excursionFeatureEnabled)
        assertNotNull(sp.stockXmaxMm)
        assertNotNull(sp.stockTmaxCelsius)
        assertNotNull(sp.stockMaxPowerWatts)
        assertNotNull(sp.resonancePeakHz)
        assertTrue("Expected physical f0 in 500..900 Hz, got ${sp.resonancePeakHz}", sp.resonancePeakHz!! in 500.0..900.0)

        // Analytical resonance chart populates non-empty curve + f0
        val chart = com.nlsound.core.audio.acdb.tuner.AcdbTunerCurveMath.computeSpeakerProtectionChart(
            sp = sp,
            draft = AcdbTractTunerDraft(tract = AcdbTractCategory.SPEAKER),
        )
        assertEquals(chart.freqsHz.size, chart.activeExcursionDb.size)
        assertEquals(sp.resonancePeakHz, chart.resonancePeakHz!!, 1.0)

        // Recipe draft round-trip including AudioReach-specific power & DC fields
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.SPEAKER,
            spHpfOrder = 2,
            spHpfCutoffHz = 75.0,
            spXmaxMm = 0.80,
            spExcursionModelScaleDb = -3.0,
            spTmaxCelsius = 125.0,
            spMaxPowerWatts = 10.0,
            spPowerLimiterMode = 1,
            spDcExcursionEnabledOverride = false,
            spLinearizationEnabledOverride = true,
        )
        val bundle = AcdbTunerDraftBundle(tracts = mapOf(AcdbTractCategory.SPEAKER to draft))
        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle)
        val hydrated = AcdbTunerRecipeCodec.fromRecipe(recipe)
        val hd = hydrated.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull(hd)
        assertEquals(2, hd!!.spHpfOrder)
        assertEquals(75.0, hd.spHpfCutoffHz!!, 0.01)
        assertEquals(0.80, hd.spXmaxMm!!, 0.001)
        assertEquals(10.0, hd.spMaxPowerWatts!!, 0.01)
        assertEquals(1, hd.spPowerLimiterMode)
        assertEquals(false, hd.spDcExcursionEnabledOverride)
        assertEquals(true, hd.spLinearizationEnabledOverride)
        assertTrue(hydrated.preservedExtraOperations.isEmpty())

        // Apply recipe to coast ACDB and verify re-parse + Disable_SP preservation + verifier OK
        val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, coastFile.absolutePath) as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)
        assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, coastFile.absolutePath).ok)

        val stockDb = ((AcdbContainerParser.parse(stockBytes, coastFile.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db
        val patchedDb = ((AcdbContainerParser.parse(applied.patchedBytes, coastFile.absolutePath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db

        var disableSpChecked = 0
        for (i in stockDb.parameters.indices) {
            val sRec = stockDb.parameters[i]
            val pRec = patchedDb.parameters[i]
            val isDisableSp = sRec.keyVector.any {
                it.keyId == AcdbKeyCatalog.KEY_SP_DEV_MAP && it.valueId == AcdbKeyCatalog.VAL_SP_DEV_MAP_DISABLE
            }
            if (isDisableSp) {
                assertArrayEquals(
                    "SP_Dev_Map:Disable_SP record #$i must stay untouched",
                    stockDb.readPayload(sRec),
                    patchedDb.readPayload(pRec),
                )
                disableSpChecked++
            }
        }
        assertTrue("Expected Disable_SP records verified", disableSpChecked > 0)

        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(coastFile.absolutePath to applied.patchedBytes))
        val spAfter = wsAfter.tracts[AcdbTractCategory.SPEAKER]?.speakerProtection
        assertNotNull(spAfter)
        assertEquals(2, spAfter!!.stockHpfOrder)
        assertEquals(75.0, spAfter.stockHpfCutoffHz!!, 4.0)
        assertEquals(0.80, spAfter.stockXmaxMm!!, 0.01)
        assertEquals(125.0, spAfter.stockTmaxCelsius!!, 0.5)
        assertEquals(10.0, spAfter.stockMaxPowerWatts!!, 0.05)
        assertEquals(1, spAfter.stockPowerLimiterMode)
        assertEquals(false, spAfter.dcExcursionFeatureEnabled)
        assertEquals(true, spAfter.linearizationFeatureEnabled)
    }

    @Test
    fun `Legacy SP V2 resonance peak refinement resolves true f0 without 751 Hz coarse-grid snapping`() {
        val op7File = File(
            "/data/data/com.termux/files/home/device_dumps/oneplus_7_pro_sm8150/" +
                "NLSound_ACDB_Dump_OnePlus7Pro_SM8150_20261215_074509/fs/odm/etc/acdbdata/Speaker_cal.acdb",
        )
        if (!op7File.isFile) return
        val ws = AcdbTunerInspector.inspectFiles(mapOf(op7File.absolutePath to op7File.readBytes()))
        val sp = ws.tracts[AcdbTractCategory.SPEAKER]?.speakerProtection
        assertNotNull("Expected Legacy SP V2 on OnePlus 7 Pro Speaker_cal.acdb", sp)
        val f0 = sp!!.resonancePeakHz
        assertNotNull(f0)
        // Exact DTFT peak of OnePlus 7 Pro 48-tap FIR @ 16 kHz is ~758 Hz (not snapped to 750.6/751 Hz bin)
        assertTrue("Expected refined f0 around 758 Hz, got $f0", f0!! in 755.0..762.0)
    }

    @Test
    fun `MBDRC and EQ module enable overrides round-trip and toggle Legacy miatoll Bluetooth cleanly`() {
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.BLUETOOTH,
            mbdrcEnabledOverride = true,
            eqEnabledOverride = false,
        )
        val bundle = AcdbTunerDraftBundle(tracts = mapOf(AcdbTractCategory.BLUETOOTH to draft))
        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle)
        val hydrated = AcdbTunerRecipeCodec.fromRecipe(recipe)
        val hd = hydrated.tracts[AcdbTractCategory.BLUETOOTH]
        assertNotNull(hd)
        assertEquals(true, hd!!.mbdrcEnabledOverride)
        assertEquals(false, hd.eqEnabledOverride)
        assertTrue(hydrated.preservedExtraOperations.isEmpty())

        val btFile = File(
            "/data/data/com.termux/files/home/device_dumps/redmi_note_9_pro_joyeuse/" +
                "NLSound_ACDB_Dump_joyeuse_web_20261227_120607/fs/vendor/etc/acdbdata/IDP/" +
                "atoll-wcd937x-snd-card/IDP_WCD937X_Bluetooth_cal.acdb",
        )
        if (!btFile.isFile) return
        val stockBytes = btFile.readBytes()
        val wsBefore = AcdbTunerInspector.inspectFiles(mapOf(btFile.absolutePath to stockBytes))
        assertEquals(false, wsBefore.tracts[AcdbTractCategory.BLUETOOTH]?.mbdrc?.moduleEnabled)

        val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, btFile.absolutePath) as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)
        assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, btFile.absolutePath).ok)

        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(btFile.absolutePath to applied.patchedBytes))
        assertEquals(true, wsAfter.tracts[AcdbTractCategory.BLUETOOTH]?.mbdrc?.moduleEnabled)
    }

    @Test
    fun `AudioSphere, Shared Deep Buffer VolCtrl, SoftPause and Reverb inspect, round-trip and patch cleanly on Find X6 Pro ACDB`() {
        val bundle = AcdbTunerDraftBundle(
            tracts = mapOf(
                AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.SPEAKER,
                    audioSphereEnabledOverride = true,
                    audioSphereStrength = 750,
                ),
            ),
            sharedStreamDraft = AcdbSharedStreamPpDraft(
                gainDeltaDb = 1.5,
                volCurveMidLiftDb = 3.0,
                stereoBalanceDb = 2.0,
                volRampPeriodMs = 15,
                volRampCurve = 1,
                softPauseRampMs = 0,
                softPauseRampCurve = 1,
                reverbEnabledOverride = true,
                reverbPreset = 16,
                reverbWetMix = 400,
            ),
        )

        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle, targetDeviceHint = "kalama")
        val reparsed = AcdbPatchRecipe.fromJson(recipe.toCompactJson())
        val hydrated = AcdbTunerRecipeCodec.fromRecipe(reparsed)
        assertTrue(hydrated.preservedExtraOperations.isEmpty())

        val hSpk = hydrated.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull(hSpk)
        assertEquals(true, hSpk!!.audioSphereEnabledOverride)
        assertEquals(750, hSpk.audioSphereStrength)

        val hShared = hydrated.sharedStreamDraft
        assertEquals(1.5, hShared.gainDeltaDb, 1e-4)
        assertEquals(3.0, hShared.volCurveMidLiftDb, 1e-4)
        assertEquals(2.0, hShared.stereoBalanceDb, 1e-4)
        assertEquals(15, hShared.volRampPeriodMs)
        assertEquals(1, hShared.volRampCurve)
        assertEquals(0, hShared.softPauseRampMs)
        assertEquals(1, hShared.softPauseRampCurve)
        assertEquals(true, hShared.reverbEnabledOverride)
        assertEquals(16, hShared.reverbPreset)
        assertEquals(400, hShared.reverbWetMix)

        val kalamaFile = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
        if (!kalamaFile.isFile) return
        val stockBytes = kalamaFile.readBytes()
        val wsBefore = AcdbTunerInspector.inspectFiles(mapOf(kalamaFile.name to stockBytes))

        val spkAsBefore = wsBefore.tracts[AcdbTractCategory.SPEAKER]?.audioSphere
        assertNotNull("Expected AudioSphere on Find X6 Pro SPEAKER", spkAsBefore)
        assertEquals(false, spkAsBefore!!.enabled)
        assertEquals(1000, spkAsBefore.strength)

        val sharedBefore = wsBefore.sharedStreamPp
        assertNotNull(sharedBefore)
        assertTrue(sharedBefore!!.hasDeepBufferControls)
        assertTrue(sharedBefore.hasOffloadEffects)
        val gainBefore = sharedBefore.sharedGain
        assertNotNull("Expected Shared Deep Buffer VOL_CTRL", gainBefore)
        assertTrue(gainBefore!!.volumeStepCount >= 16)
        assertEquals(40, gainBefore.stockRampPeriodMs)
        val spBefore = sharedBefore.softPause
        assertNotNull("Expected Shared SOFT_PAUSE", spBefore)
        assertEquals(40, spBefore!!.rampUpMs)
        assertEquals(40, spBefore.rampDownMs)
        val revBefore = sharedBefore.reverb
        assertNotNull("Expected Offload Reverb (0x07001059)", revBefore)
        assertEquals(false, revBefore!!.enabled)
        assertEquals(0, revBefore.preset)
        assertEquals(618, revBefore.wetMix)

        val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, kalamaFile.name) as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)
        assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, kalamaFile.name).ok)

        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(kalamaFile.name to applied.patchedBytes))
        val spkAsAfter = wsAfter.tracts[AcdbTractCategory.SPEAKER]?.audioSphere
        assertNotNull(spkAsAfter)
        assertEquals(true, spkAsAfter!!.enabled)
        assertEquals(750, spkAsAfter.strength)

        val sharedAfter = wsAfter.sharedStreamPp!!
        val gainAfter = sharedAfter.sharedGain!!
        assertEquals(15, gainAfter.stockRampPeriodMs)
        assertEquals(1, gainAfter.stockRampCurve)
        val spAfter = sharedAfter.softPause!!
        assertEquals(0, spAfter.rampUpMs)
        assertEquals(0, spAfter.rampDownMs)
        assertEquals(1, spAfter.rampDownCurve)
        val revAfter = sharedAfter.reverb!!
        assertEquals(true, revAfter.enabled)
        assertEquals(16, revAfter.preset)
        assertEquals(400, revAfter.wetMix)
    }

    @Test
    fun micVoiceAigAndAudioReachNoiseReductionRoundTripAndApply() {
        val bundle = AcdbTunerDraftBundle(
            tracts = mapOf(
                AcdbTractCategory.CAPTURE_MIC to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.CAPTURE_MIC,
                    aigEnabledOverride = false,
                    moduleEnableOverrides = mapOf(
                        AcdbKeyCatalog.MID_FFECNS to false,
                        AcdbKeyCatalog.MID_FLUENCE_NN to false,
                    ),
                ),
                AcdbTractCategory.HANDSET_VOICE to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.HANDSET_VOICE,
                    moduleEnableOverrides = mapOf(
                        AcdbKeyCatalog.MID_WIDE_VOICE to true,
                        AcdbKeyCatalog.MID_AVC_RX to true,
                    ),
                ),
            ),
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle, targetDeviceHint = "kalama")
        val hydrated = AcdbTunerRecipeCodec.fromRecipe(AcdbPatchRecipe.fromJson(recipe.toCompactJson()))
        assertTrue(hydrated.preservedExtraOperations.isEmpty())
        val hMic = hydrated.tractDraft(AcdbTractCategory.CAPTURE_MIC)
        assertEquals(false, hMic.aigEnabledOverride)
        assertEquals(false, hMic.moduleEnableOverrides[AcdbKeyCatalog.MID_FFECNS])
        assertEquals(false, hMic.moduleEnableOverrides[AcdbKeyCatalog.MID_FLUENCE_NN])
        val hVoice = hydrated.tractDraft(AcdbTractCategory.HANDSET_VOICE)
        assertEquals(true, hVoice.moduleEnableOverrides[AcdbKeyCatalog.MID_WIDE_VOICE])
        assertEquals(true, hVoice.moduleEnableOverrides[AcdbKeyCatalog.MID_AVC_RX])

        val kalamaFile = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
        if (!kalamaFile.isFile) return
        val stockBytes = kalamaFile.readBytes()
        val wsBefore = AcdbTunerInspector.inspectFiles(mapOf(kalamaFile.name to stockBytes))

        val micBefore = requireNotNull(wsBefore.tracts[AcdbTractCategory.CAPTURE_MIC]) { "Expected CAPTURE_MIC tract" }
        assertTrue("Expected FFECNS on CAPTURE_MIC", micBefore.noiseReductionModules.any { it.moduleId == AcdbKeyCatalog.MID_FFECNS })
        assertTrue("Expected FLUENCE_NN on CAPTURE_MIC", micBefore.noiseReductionModules.any { it.moduleId == AcdbKeyCatalog.MID_FLUENCE_NN })
        assertNotNull("Expected AIG on CAPTURE_MIC", micBefore.aig)
        assertTrue("Expected real per-mic channel banks on CAPTURE_MIC", micBefore.hasSplitStereoChannels)
        assertTrue(
            "Expected all 3 mic channels (L, R, C) on Find X6 Pro CAPTURE_MIC, got ${micBefore.availableChannelScopes}",
            AcdbChannelScope.CHANNEL_L_PRIMARY in micBefore.availableChannelScopes &&
                AcdbChannelScope.CHANNEL_R_SECONDARY in micBefore.availableChannelScopes &&
                AcdbChannelScope.CHANNEL_C_TERTIARY in micBefore.availableChannelScopes,
        )
        assertEquals(listOf(3), micBefore.iir?.channelFor(AcdbChannelScope.CHANNEL_C_TERTIARY)?.channelMask?.activeChannelTypes())

        // Verify CHANNEL_C_TERTIARY recipe round-trip
        val auxMicBundle = AcdbTunerDraftBundle(
            tracts = mapOf(
                AcdbTractCategory.CAPTURE_MIC to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.CAPTURE_MIC,
                    channelScope = AcdbChannelScope.CHANNEL_C_TERTIARY,
                    eqEnabledOverride = true,
                    eqPregainDeltaDb = 2.0,
                ),
            ),
        )
        val auxHydrated = AcdbTunerRecipeCodec.fromRecipe(AcdbTunerRecipeCodec.toRecipe(auxMicBundle))
        assertTrue(auxHydrated.preservedExtraOperations.isEmpty())
        assertEquals(AcdbChannelScope.CHANNEL_C_TERTIARY, auxHydrated.tractDraft(AcdbTractCategory.CAPTURE_MIC).channelScope)

        val voiceBefore = requireNotNull(wsBefore.tracts[AcdbTractCategory.HANDSET_VOICE]) { "Expected HANDSET_VOICE tract" }
        assertTrue("Expected WIDE_VOICE on HANDSET_VOICE", voiceBefore.voiceEnhancementModules.any { it.moduleId == AcdbKeyCatalog.MID_WIDE_VOICE })
        assertTrue("Expected AVC_RX on HANDSET_VOICE", voiceBefore.voiceEnhancementModules.any { it.moduleId == AcdbKeyCatalog.MID_AVC_RX })
        assertEquals(
            "HANDSET_VOICE MBDRC/IIR have no split single-channel banks on Find X6 Pro",
            listOf(AcdbChannelScope.ALL_CHANNELS),
            voiceBefore.availableChannelScopes,
        )
        assertTrue(
            "Expected no noise-reduction modules on playback SPEAKER",
            wsBefore.tracts[AcdbTractCategory.SPEAKER]?.noiseReductionModules.isNullOrEmpty(),
        )

        val applied = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, kalamaFile.name) as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)
        assertTrue(AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, kalamaFile.name).ok)

        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(kalamaFile.name to applied.patchedBytes))
        val micAfter = requireNotNull(wsAfter.tracts[AcdbTractCategory.CAPTURE_MIC])
        assertEquals(false, micAfter.noiseReductionModules.first { it.moduleId == AcdbKeyCatalog.MID_FFECNS }.enabled)
        assertEquals(false, micAfter.noiseReductionModules.first { it.moduleId == AcdbKeyCatalog.MID_FLUENCE_NN }.enabled)
        assertEquals(false, micAfter.aig?.enabled)

        val voiceAfter = requireNotNull(wsAfter.tracts[AcdbTractCategory.HANDSET_VOICE])
        assertEquals(true, voiceAfter.voiceEnhancementModules.first { it.moduleId == AcdbKeyCatalog.MID_WIDE_VOICE }.enabled)
        assertEquals(true, voiceAfter.voiceEnhancementModules.first { it.moduleId == AcdbKeyCatalog.MID_AVC_RX }.enabled)
    }

    @Test
    fun legacyGlobalTabUsbAliasAndMicVoicePatchOnOnePlus7Pro() {
        val opBase = File("/data/data/com.termux/files/home/device_dumps/oneplus_7_pro_sm8150/NLSound_ACDB_Dump_OnePlus7Pro_SM8150_20261215_074509/fs/odm/etc")
        val platXmlFile = File(opBase, "audio_platform_info.xml")
        val acdbDir = File(opBase, "acdbdata")
        if (!platXmlFile.isFile || !acdbDir.isDirectory) return

        val legDict = AcdbContainerParser.buildLegacyDictionary(listOf(platXmlFile.readText()))
        assertEquals(3, legDict.maxInputMicCount)
        val stockFiles = acdbDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".acdb", ignoreCase = true) }
            ?.sortedBy { it.name }
            ?.associate { it.name to it.readBytes() }
            ?: return

        // Simulate Overridify Ground-Truth props from real OnePlus 7 Pro device_info.txt
        val overridifyTruth = com.nlsound.core.audio.PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "ro.vendor.audio.sdk.fluencetype" to com.nlsound.core.audio.PropTruthEntry(
                    key = "ro.vendor.audio.sdk.fluencetype",
                    isAlive = true,
                    primaryVerdict = com.nlsound.core.audio.PropVerdictKind.DEFAULT_STR,
                    liveValue = "none",
                ),
                "persist.vendor.audio.fluence.tmic.enabled" to com.nlsound.core.audio.PropTruthEntry(
                    key = "persist.vendor.audio.fluence.tmic.enabled",
                    isAlive = true,
                    primaryVerdict = com.nlsound.core.audio.PropVerdictKind.DEFAULT_BOOL,
                    liveValue = "false",
                ),
                "vendor.audio.feature.fluence.enable" to com.nlsound.core.audio.PropTruthEntry(
                    key = "vendor.audio.feature.fluence.enable",
                    isAlive = true,
                    primaryVerdict = com.nlsound.core.audio.PropVerdictKind.DEFAULT_BOOL,
                    liveValue = "true",
                ),
                "vendor.audio.feature.dynamic_ecns.enable" to com.nlsound.core.audio.PropTruthEntry(
                    key = "vendor.audio.feature.dynamic_ecns.enable",
                    isAlive = true,
                    primaryVerdict = com.nlsound.core.audio.PropVerdictKind.DEFAULT_BOOL,
                    liveValue = "true",
                ),
            ),
        )
        val micTruth = AcdbMicHardwareTruth.fromOverridify(
            propTruth = overridifyTruth,
            legacyDictionary = legDict,
        )
        val wsBefore = AcdbTunerInspector.inspectFiles(
            stockFiles = stockFiles,
            legacyDictionary = legDict,
            micHardwareTruth = micTruth,
        )

        // 1. USB alias detected under HEADPHONES (acdb_id=10)
        assertTrue(
            "Expected USB aliased into HEADPHONES on OnePlus 7 Pro",
            AcdbTractCategory.USB in wsBefore.tractAliases[AcdbTractCategory.HEADPHONES].orEmpty(),
        )
        assertTrue(wsBefore.isAliasedIntoAnotherTract(AcdbTractCategory.USB))

        // 2. Global tab populated from Global_cal.acdb
        val globalBefore = requireNotNull(wsBefore.sharedStreamPp) { "Expected Legacy Global tab from Global_cal.acdb" }
        assertTrue(globalBefore.hasDeepBufferControls)
        assertTrue(globalBefore.hasOffloadEffects)
        val gGain = requireNotNull(globalBefore.sharedGain)
        assertEquals(false, gGain.supportsGainOffset)
        assertEquals(40, gGain.stockRampPeriodMs)
        val gSoftPause = requireNotNull(globalBefore.softPause)
        assertEquals(40, gSoftPause.rampUpMs)
        assertNotNull(globalBefore.iir)
        assertNotNull(globalBefore.pbe)
        assertEquals(false, globalBefore.pbe?.bassBoostEnabled)
        assertEquals(false, globalBefore.reverb?.enabled)

        // 3. Mic & Voice tracts populated with real 1/2-mic Fluence + AIG; dead 3-Mic/4-Mic templates filtered out
        val micBefore = requireNotNull(wsBefore.tracts[AcdbTractCategory.CAPTURE_MIC]) { "Expected Legacy CAPTURE_MIC" }
        assertTrue(micBefore.noiseReductionModules.any { it.moduleId == AcdbKeyCatalog.LEGACY_MID_FLUENCE_EF })
        assertTrue(
            "4-Mic Fluence template must be filtered out when maxInputMicCount < 4 / fluencetype=none",
            micBefore.noiseReductionModules.none { it.moduleId == AcdbKeyCatalog.LEGACY_MID_FLUENCE_QMIC },
        )
        assertTrue(
            "3-Mic Fluence template must be filtered out when persist.vendor.audio.fluence.tmic.enabled=false",
            micBefore.noiseReductionModules.none { it.moduleId == AcdbKeyCatalog.LEGACY_MID_FLUENCE_TMIC },
        )
        assertNotNull(micBefore.aig)
        val voiceBefore = requireNotNull(wsBefore.tracts[AcdbTractCategory.HANDSET_VOICE]) { "Expected Legacy HANDSET_VOICE" }
        assertTrue(voiceBefore.noiseReductionModules.isNotEmpty())
        assertTrue(voiceBefore.noiseReductionModules.none { it.moduleId == AcdbKeyCatalog.LEGACY_MID_FLUENCE_QMIC })
        assertTrue(voiceBefore.noiseReductionModules.none { it.moduleId == AcdbKeyCatalog.LEGACY_MID_FLUENCE_TMIC })
        assertTrue(wsBefore.tracts[AcdbTractCategory.SPEAKER]?.noiseReductionModules.isNullOrEmpty())
        assertNotNull("Expected Legacy AIG on HEADPHONES", wsBefore.tracts[AcdbTractCategory.HEADPHONES]?.aig)

        // 4. Patch Global_cal.acdb + Speaker_cal.acdb + Headset_cal.acdb and verify round-trip
        val bundle = AcdbTunerDraftBundle(
            tracts = mapOf(
                AcdbTractCategory.CAPTURE_MIC to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.CAPTURE_MIC,
                    moduleEnableOverrides = mapOf(AcdbKeyCatalog.LEGACY_MID_FLUENCE_EF to false),
                ),
                AcdbTractCategory.HEADPHONES to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.HEADPHONES,
                    aigEnabledOverride = true,
                ),
            ),
            sharedStreamDraft = AcdbSharedStreamPpDraft(
                volRampPeriodMs = 15,
                softPauseRampMs = 0,
                bassBoostEnabledOverride = true,
                reverbEnabledOverride = true,
            ),
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle, targetDeviceHint = "guacamole")
        val hydrated = AcdbTunerRecipeCodec.fromRecipe(AcdbPatchRecipe.fromJson(recipe.toCompactJson()))
        assertTrue(hydrated.preservedExtraOperations.isEmpty())

        val patchedMap = LinkedHashMap<String, ByteArray>()
        for ((name, bytes) in stockFiles) {
            val out = AcdbRecipeEngine.applyToBytes(bytes, recipe, name, legacyDictionary = legDict)
            if (out is AcdbRecipeApplyOutcome.Applied && out.modified) {
                assertTrue("Verifier failed for $name", AcdbPureKotlinVerifier.verifyBytes(out.patchedBytes, name).ok)
                patchedMap[name] = out.patchedBytes
            } else {
                patchedMap[name] = bytes
            }
        }
        val wsAfter = AcdbTunerInspector.inspectFiles(
            stockFiles = patchedMap,
            legacyDictionary = legDict,
            micHardwareTruth = micTruth,
        )
        val globalAfter = requireNotNull(wsAfter.sharedStreamPp)
        assertEquals(15, globalAfter.sharedGain?.stockRampPeriodMs)
        assertEquals(0, globalAfter.softPause?.rampUpMs)
        assertEquals(true, globalAfter.pbe?.bassBoostEnabled)
        assertEquals(true, globalAfter.reverb?.enabled)
        assertEquals(
            false,
            wsAfter.tracts[AcdbTractCategory.CAPTURE_MIC]?.noiseReductionModules
                ?.first { it.moduleId == AcdbKeyCatalog.LEGACY_MID_FLUENCE_EF }?.enabled,
        )
        assertEquals(true, wsAfter.tracts[AcdbTractCategory.HEADPHONES]?.aig?.enabled)
    }
}
