package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.AudioCapabilities
import com.nlsound.core.audio.AudioFileInventory
import com.nlsound.core.audio.BaselineSnapshotMeta
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.FilePatchAction
import com.nlsound.core.audio.OverlaySynthesizer
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.audio.acdb.codec.AcdbChannelMask
import com.nlsound.core.audio.acdb.codec.AcdbDspFixedPoint
import com.nlsound.core.audio.acdb.codec.AcdbLimiterConfig
import com.nlsound.core.audio.acdb.codec.AcdbRawValueType
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcChannelConfig
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCodec
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcConfig
import com.nlsound.core.audio.acdb.codec.LegacyIirBiquadCodec
import com.nlsound.core.audio.acdb.codec.LegacyMbdrcCodec
import com.nlsound.core.audio.acdb.codec.MbdrcSubbandConfig
import com.nlsound.core.audio.acdb.codec.MsiirBiquadCodec
import com.nlsound.core.audio.acdb.codec.MsiirBiquadConfig
import com.nlsound.core.audio.acdb.codec.MsiirChannelFilterBank
import com.nlsound.core.audio.acdb.codec.Q13GainCodec
import com.nlsound.core.audio.acdb.codec.Q13GainConfig
import com.nlsound.core.audio.acdb.codec.QualcommFixedPointBiquad
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbChannelSelector
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import com.nlsound.core.audio.acdb.recipe.AcdbTypedCellEdit
import com.nlsound.core.audio.acdb.recipe.MbdrcBandOverride
import com.nlsound.core.audio.sha256Hex
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class AcdbStage4RecipeTest {

    @Test
    fun `recipe JSON serialization stays compact under 3 KB and round-trips all 11 operation types plus TweakConfig`() {
        val comprehensiveRecipe = AcdbPatchRecipe(
            name = "Stage 4 Full Coverage Recipe",
            description = "Covers Tier 1 AudioReach, Tier 2 Legacy AudioDB, and Tier 3 OEM operations",
            targetDeviceHint = "SM8550",
            createdAtEpochMs = 1_798_315_000_000L,
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "op1_mbdrc_bypass",
                    target = AcdbTargetSelector(
                        tractCategories = setOf(AcdbTractCategory.SPEAKER),
                        channelSelector = AcdbChannelSelector.RIGHT_BOTTOM_ONLY,
                    ),
                    operation = AcdbRecipeOperation.MbdrcBypass(bypassLimiter = true, bypassSubbandCompression = false),
                ),
                AcdbRecipeOperationEntry(
                    id = "op2_mbdrc_tune",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.MbdrcTune(
                        limiterThresholdDbfs = -0.5,
                        bandOverrides = listOf(MbdrcBandOverride(bandIndex = 0, makeupGainDeltaDb = 2.0, downCompRatio = 1.5)),
                        crossoverFreqsHz = listOf(450, 2800),
                    ),
                ),
                AcdbRecipeOperationEntry(
                    id = "op3_sal",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.SalLimiterTune(enabled = false, bypassToZeroDbfs = true),
                ),
                AcdbRecipeOperationEntry(
                    id = "op4_aig",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.AigTune(enabled = false, initialGainDb = 0.0),
                ),
                AcdbRecipeOperationEntry(
                    id = "op5_eq",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER, AcdbTractCategory.HEADPHONES)),
                    operation = AcdbRecipeOperation.ParametricIirEq(
                        mode = AcdbIirPatchMode.APPEND_CASCADE,
                        enabled = true,
                        pregainDeltaDb = -1.5,
                        bands = listOf(
                            RbjFilterSpec(RbjFilterType.LOW_SHELF, frequencyHz = 75.0, gainDb = 3.0, q = 0.707),
                            RbjFilterSpec(RbjFilterType.PEAKING, frequencyHz = 3200.0, gainDb = -1.8, q = 2.2),
                            RbjFilterSpec(RbjFilterType.HIGH_SHELF, frequencyHz = 12000.0, gainDb = 1.5, q = 0.707),
                        ),
                    ),
                ),
                AcdbRecipeOperationEntry(
                    id = "op6_gain",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.HEADPHONES)),
                    operation = AcdbRecipeOperation.GainAndVolCtrlTune(gainDeltaDb = 1.5, muted = false),
                ),
                AcdbRecipeOperationEntry(
                    id = "op7_pbe",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.BassAndPbeTune(realBassMixRatio = 0.55, bassBoostStrength = 400),
                ),
                AcdbRecipeOperationEntry(
                    id = "op8_mfc",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.HEADPHONES)),
                    operation = AcdbRecipeOperation.MfcAndResamplerTune(bitWidth = 32, resamplerQuality = 3),
                ),
                AcdbRecipeOperationEntry(
                    id = "op9_mod_en",
                    target = AcdbTargetSelector(moduleIds = setOf(0x10013D00u)),
                    operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = false),
                ),
                AcdbRecipeOperationEntry(
                    id = "op10_clone",
                    operation = AcdbRecipeOperation.CrossGraphClone(
                        sourceSubgraphId = 0xB0000010u,
                        sourceInstanceId = 0x8001u,
                        targetSubgraphId = 0xB0000020u,
                        targetInstanceId = 0x8002u,
                    ),
                ),
                AcdbRecipeOperationEntry(
                    id = "op11_typed",
                    target = AcdbTargetSelector(subgraphIds = setOf(0xB0000010u), paramIds = setOf(0x1000ABCDu)),
                    operation = AcdbRecipeOperation.TypedBlobPatch(
                        cellEdits = listOf(
                            AcdbTypedCellEdit(byteOffset = 0, valueType = AcdbRawValueType.Q27_GAIN_DB_32, newValue = 2.5),
                            AcdbTypedCellEdit(byteOffset = 4, customQByteWidth = 2, customQFractionalBits = 14, newValue = 0.75),
                        ),
                    ),
                ),
            ),
        )

        val compactJson = comprehensiveRecipe.toCompactJson()
        val prettyJson = comprehensiveRecipe.toPrettyJson()
        val compactBytes = compactJson.toByteArray(Charsets.UTF_8).size
        assertTrue("Expected compact recipe JSON <= 3072 B, got $compactBytes B", compactBytes <= 3072)

        assertEquals(comprehensiveRecipe, AcdbPatchRecipe.fromJson(compactJson))
        assertEquals(comprehensiveRecipe, AcdbPatchRecipe.fromJson(prettyJson))

        val jsonCodec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val cfg = TweakConfig(
            acdbMode = AcdbModeOption.DECLARATIVE_RECIPE,
            acdbRecipe = comprehensiveRecipe,
        )
        val encodedCfg = jsonCodec.encodeToString(TweakConfig.serializer(), cfg)
        val decodedCfg = jsonCodec.decodeFromString(TweakConfig.serializer(), encodedCfg)
        assertEquals(cfg, decodedCfg)
        assertEquals(1, decodedCfg.activeCount)
    }

    @Test
    fun `multi-operation composition, per-channel woofer bypass, and CKV rate-aware 48k vs 96k RBJ synthesis are deterministic`() = runBlocking {
        val stockAcdb = buildSyntheticDualRateDualSpeakerAudioReach()
        val acdbPath = "/odm/etc/acdbdata/acdb_cal.acdb"

        // Compose 3 operations hitting the SAME speaker subgraph:
        // 1. Bypass limiter ONLY on bottom woofer (0x4 = R), preserving top speaker (0x2 = L) -6.0 dBFS ceiling!
        // 2. Boost band 0 makeup gain by +2.5 dB on bottom woofer (0x4 = R) — must compose on top of op 1!
        // 3. Append a +4.0 dB @ 120 Hz Low-Shelf across 48 kHz & 96 kHz CKV slices (plus MTLU runtime tags!)
        val recipe = AcdbPatchRecipe(
            name = "Dual-Speaker Rate-Aware Composition",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "woofer_lim_bypass",
                    target = AcdbTargetSelector(
                        tractCategories = setOf(AcdbTractCategory.SPEAKER),
                        channelSelector = AcdbChannelSelector(AcdbChannelScope.CHANNEL_R_SECONDARY),
                    ),
                    operation = AcdbRecipeOperation.MbdrcBypass(
                        bypassLimiter = true,
                        bypassSubbandCompression = false,
                    ),
                ),
                AcdbRecipeOperationEntry(
                    id = "woofer_band0_boost",
                    target = AcdbTargetSelector(
                        tractCategories = setOf(AcdbTractCategory.SPEAKER),
                        channelSelector = AcdbChannelSelector(AcdbChannelScope.CHANNEL_R_SECONDARY),
                    ),
                    operation = AcdbRecipeOperation.MbdrcTune(
                        bandOverrides = listOf(MbdrcBandOverride(bandIndex = 0, makeupGainDeltaDb = 2.5)),
                    ),
                ),
                AcdbRecipeOperationEntry(
                    id = "speaker_rate_aware_eq",
                    target = AcdbTargetSelector(
                        tractCategories = setOf(AcdbTractCategory.SPEAKER),
                    ),
                    operation = AcdbRecipeOperation.ParametricIirEq(
                        mode = AcdbIirPatchMode.APPEND_CASCADE,
                        enabled = true,
                        bands = listOf(
                            RbjFilterSpec(RbjFilterType.LOW_SHELF, frequencyHz = 120.0, gainDb = 4.0, q = 0.707),
                        ),
                    ),
                ),
            ),
        )

        val run1 = AcdbRecipeEngine.applyToBytes(stockAcdb, recipe, acdbPath) as AcdbRecipeApplyOutcome.Applied
        val run2 = AcdbRecipeEngine.applyToBytes(stockAcdb, recipe, acdbPath) as AcdbRecipeApplyOutcome.Applied
        assertTrue(run1.modified)
        // Strict byte-for-byte determinism / idempotency over clean stock
        assertArrayEquals(run1.patchedBytes, run2.patchedBytes)
        assertEquals(run1.patchedBytes.sha256Hex(), run2.patchedBytes.sha256Hex())
        assertTrue("Expected MTLU tag sync > 0", run1.rebuildStats.synchronizedMtluDotCount > 0)

        val patchedDb = ((AcdbContainerParser.parse(run1.patchedBytes, acdbPath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db

        // Verify per-channel composition on MBDRC: top (L = 0x2) kept -6.0 dBFS limiter & 0 dB makeup;
        // bottom (R = 0x4) has 0.0 dBFS limiter AND +2.5 dB band-0 makeup!
        val mbdrcRec = patchedDb.parameters.first {
            it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                it.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS
        }
        val mbdrc = AudioReachMbdrcCodec.decode(patchedDb.readPayload(mbdrcRec))
        assertEquals("Global limiterMode must stay ON (1) when only R channel is bypassed", 1, mbdrc.limiterMode)
        val topCh = mbdrc.channelConfigs.first { it.channelMask.matchesChannelType(1) }
        val botCh = mbdrc.channelConfigs.first { it.channelMask.matchesChannelType(2) }
        assertEquals(-6.0, topCh.limiter.thresholdDbfs, 0.05)
        assertEquals(0.0, topCh.bands[0].makeupGainDb, 0.05)
        assertEquals(0.0, botCh.limiter.thresholdDbfs, 0.01)
        assertEquals(2.5, botCh.bands[0].makeupGainDb, 0.05)

        // Verify MTLU runtime tag MBDRC record was transformed in lockstep!
        val mtluMbdrcRec = patchedDb.parameters.first {
            it.domain == AudioReachCalDomain.MODULE_TAG_TKV &&
                it.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS
        }
        val mtluMbdrc = AudioReachMbdrcCodec.decode(patchedDb.readPayload(mtluMbdrcRec))
        assertEquals(0.0, mtluMbdrc.channelConfigs.first { it.channelMask.matchesChannelType(2) }.limiter.thresholdDbfs, 0.01)
        assertEquals(2.5, mtluMbdrc.channelConfigs.first { it.channelMask.matchesChannelType(2) }.bands[0].makeupGainDb, 0.05)

        // Verify rate-aware RBJ synthesis: 48 kHz and 96 kHz CKV MSIIR records have distinct fixed-point coeffs
        // that both evaluate to identical +4.0 dB low-shelf boost at DC/30 Hz and ~+2.0 dB at 120 Hz!
        val msiir48Rec = patchedDb.parameters.first {
            it.paramId == AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS && it.sampleRateHz == 48000
        }
        val msiir96Rec = patchedDb.parameters.first {
            it.paramId == AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS && it.sampleRateHz == 96000
        }
        assertFalse(
            "48 kHz and 96 kHz MSIIR biquad blobs must differ to prevent corner-frequency warping",
            patchedDb.readPayload(msiir48Rec).contentEquals(patchedDb.readPayload(msiir96Rec)),
        )
        val bank48 = MsiirBiquadCodec.decode(patchedDb.readPayload(msiir48Rec)).channelBanks.first()
        val bank96 = MsiirBiquadCodec.decode(patchedDb.readPayload(msiir96Rec)).channelBanks.first()
        // APPEND_CASCADE preserved the 1 non-bypass factory HPF stage + appended 1 low-shelf stage = 2 stages
        assertEquals(2, bank48.stages.size)
        assertEquals(2, bank96.stages.size)
        assertTrue(bank48.areAllStagesStable())
        assertTrue(bank96.areAllStagesStable())

        val appendedStage48 = bank48.stages.last().toNormalized()
        val appendedStage96 = bank96.stages.last().toNormalized()
        assertEquals(4.0, appendedStage48.magnitudeDbAt(25.0, 48000), 0.12)
        assertEquals(4.0, appendedStage96.magnitudeDbAt(25.0, 96000), 0.12)
        assertEquals(
            appendedStage48.magnitudeDbAt(120.0, 48000),
            appendedStage96.magnitudeDbAt(120.0, 96000),
            0.08,
        )

        // Verify Capture/VI-Feedback subgraph (0xB0000099) GAIN was NOT touched by speaker rule
        val viGainRec = patchedDb.parameters.first { it.subgraphId == 0xB0000099u }
        assertEquals(0.0, Q13GainCodec.decode(patchedDb.readPayload(viGainRec)).gainDb, 0.01)

        // Verify OverlaySynthesizer + PatchPlanner lifecycle (STOCK -> DECLARATIVE_RECIPE -> STOCK)
        val hw = DeviceHardwareProfile(
            inventory = AudioFileInventory(acdbFiles = listOf(acdbPath)),
            capabilities = AudioCapabilities(),
        )
        val planner = PatchPlanner(OverlaySynthesizer())
        val targetCfg = TweakConfig(acdbMode = AcdbModeOption.DECLARATIVE_RECIPE, acdbRecipe = recipe)
        val applyPlan = planner.buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = targetCfg,
            baselineMeta = BaselineSnapshotMeta(),
            stockReader = { if (it == acdbPath) stockAcdb else null },
        )
        assertTrue(applyPlan.requiresReboot)
        assertEquals(1, applyPlan.fileChanges.size)
        val fc = applyPlan.fileChanges.single()
        assertEquals(FilePatchAction.DECLARATIVE_ACDB, fc.action)
        assertArrayEquals(run1.patchedBytes, applyPlan.targetState.files.getValue(acdbPath).patchedBytes)
        assertTrue(fc.unifiedDiff.contains("@@ ACDB AUDIO_REACH Copy-on-Write Synthesis @@"))

        val revertPlan = planner.buildPlan(
            hw = hw,
            previousConfig = targetCfg,
            targetConfig = TweakConfig(),
            baselineMeta = BaselineSnapshotMeta(),
            stockReader = { if (it == acdbPath) stockAcdb else null },
        )
        assertEquals(listOf(acdbPath), revertPlan.removedOverlayPaths)
        assertEquals(FilePatchAction.REMOVED_OVERLAY, revertPlan.fileChanges.single().action)
    }

    @Test
    fun `live OPPO kalama, Xiaomi ishtar, and Redmi lavender dumps synthesize via OverlaySynthesizer and pass native libacdb_probe`() = runBlocking {
        val nativeProbe = findNativeAcdbProbeForArm64Host()
        val liveVendorLib = if (nativeProbe != null) {
            listOf(File("/vendor/lib64/libar-acdb.so"), File("/odm/lib64/libar-acdb.so")).firstOrNull { it.isFile }
        } else {
            null
        }

        val recipe = AcdbPatchRecipe(
            name = "Live Multi-Generation Speaker Unleashed + Tilt",
            operations = AcdbPatchRecipe.Presets.speakerLimiterBypass(bottomWooferOnly = false).operations +
                AcdbPatchRecipe.Presets.speakerWarmSubBassAndAir(
                    lowShelfHz = 85.0,
                    lowShelfGainDb = 2.5,
                    highShelfHz = 11_500.0,
                    highShelfGainDb = 1.5,
                    appendToFactory = true,
                ).operations +
                AcdbRecipeOperationEntry(
                    id = "spk_gain_nudge",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.GainAndVolCtrlTune(gainDeltaDb = 1.0),
                ),
        )

        val synthesizer = OverlaySynthesizer()

        // 1. OPPO Find X6 Pro (kalama) & Xiaomi 13 Ultra (ishtar) AudioReach dumps
        val kalamaFile = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
        val ishtarDir = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550")
        val ishtarFile = File(ishtarDir, "fs/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb")
        val ishtarKvh = File(ishtarDir, "fs/vendor/etc/kvh2xml.xml")
        val ishtarUsecase = File(ishtarDir, "fs/odm/etc/usecaseKvManager.xml")

        val arCases = buildList {
            if (kalamaFile.isFile) add(Triple("kalama", kalamaFile, emptyList<File>()))
            if (ishtarFile.isFile) add(Triple("ishtar", ishtarFile, listOf(ishtarKvh, ishtarUsecase).filter { it.isFile }))
        }

        for ((tag, acdbFile, kvFiles) in arCases) {
            val vPath = "/odm/etc/acdbdata/${acdbFile.name}"
            val stockMap = HashMap<String, ByteArray>()
            stockMap[vPath] = acdbFile.readBytes()
            val kvPaths = kvFiles.map { f ->
                val p = "/vendor/etc/${f.name}"
                stockMap[p] = f.readBytes()
                p
            }
            val hw = DeviceHardwareProfile(
                deviceCodename = tag,
                inventory = AudioFileInventory(
                    acdbFiles = listOf(vPath),
                    kvManagerXmls = kvPaths,
                ),
            )
            val state = synthesizer.synthesize(
                rawConfig = TweakConfig(acdbMode = AcdbModeOption.DECLARATIVE_RECIPE, acdbRecipe = recipe),
                hw = hw,
                readStockBytes = { stockMap[it] },
            )
            assertTrue("$tag synthesis produced unexpected warnings: ${state.warnings}", state.warnings.isEmpty())
            val sf = state.files[vPath]
            assertNotNull("Expected $tag ACDB to be modified by speaker recipe", sf)
            sf!!
            assertEquals(FilePatchAction.DECLARATIVE_ACDB, sf.action)
            assertNotEquals(sf.stockSha256, sf.newSha256)

            val kotlinVerify = AcdbPureKotlinVerifier.verifyBytes(sf.patchedBytes, vPath)
            assertTrue("$tag PureKotlinVerifier failed: $kotlinVerify", kotlinVerify.ok && kotlinVerify.structuralOk)

            if (nativeProbe != null) {
                val nativeReport = runNativeVerify(
                    probeBin = nativeProbe,
                    acdbBytes = sf.patchedBytes,
                    requireVendorLib = liveVendorLib != null,
                )
                assertTrue("$tag native acdb_probe failed: $nativeReport", nativeReport.ok && nativeReport.structuralOk)
                if (liveVendorLib != null) {
                    assertTrue("$tag expected vendorLibVerified=true: $nativeReport", nativeReport.vendorLibVerified)
                    assertEquals(0, nativeReport.acdbInitRc)
                    assertEquals(nativeReport.ioctlGraphsQueried, nativeReport.ioctlGraphsSucceeded)
                    assertTrue(nativeReport.ioctlCalSucceeded > 0)
                }
            }
        }

        // 2. Redmi Note 7 (`lavender`, SDM660) Legacy QCMSNDDB multi-file directory including `adsp_avs_config.acdb`
        val lavConfigsDir = File("/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs")
        val lavMtpDir = File(lavConfigsDir, "vendor/etc/acdbdata/MTP")
        val lavAvsSidecar = File(lavConfigsDir, "vendor/etc/acdbdata/adsp_avs_config.acdb")
        val lavPlatInfo = File(lavConfigsDir, "vendor/etc/audio_platform_info.xml")
        if (lavMtpDir.isDirectory) {
            val stockMap = LinkedHashMap<String, ByteArray>()
            val acdbPaths = mutableListOf<String>()
            for (f in lavMtpDir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".acdb") }.sortedBy { it.name }) {
                val p = "/vendor/etc/acdbdata/MTP/${f.name}"
                stockMap[p] = f.readBytes()
                acdbPaths += p
            }
            if (lavAvsSidecar.isFile) {
                val p = "/vendor/etc/acdbdata/adsp_avs_config.acdb"
                stockMap[p] = lavAvsSidecar.readBytes()
                acdbPaths += p
            }
            val platPaths = mutableListOf<String>()
            if (lavPlatInfo.isFile) {
                val p = "/vendor/etc/audio_platform_info.xml"
                stockMap[p] = lavPlatInfo.readBytes()
                platPaths += p
            }

            val hw = DeviceHardwareProfile(
                deviceCodename = "lavender",
                inventory = AudioFileInventory(
                    acdbFiles = acdbPaths,
                    platformInfos = platPaths,
                ),
            )
            val state = synthesizer.synthesize(
                rawConfig = TweakConfig(acdbMode = AcdbModeOption.DECLARATIVE_RECIPE, acdbRecipe = recipe),
                hw = hw,
                readStockBytes = { stockMap[it] },
            )
            // Sidecar `adsp_avs_config.acdb` must be skipped cleanly without warnings!
            assertTrue("lavender warnings should be empty, got: ${state.warnings}", state.warnings.isEmpty())
            assertFalse(state.files.containsKey("/vendor/etc/acdbdata/adsp_avs_config.acdb"))
            assertFalse("Bluetooth cal must stay untouched on Speaker-only recipe", state.files.containsKey("/vendor/etc/acdbdata/MTP/MTP_Bluetooth_cal.acdb"))

            val spkSf = state.files["/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb"]
            assertNotNull("Expected MTP_Speaker_cal.acdb to be synthesized on lavender", spkSf)
            spkSf!!
            assertEquals(FilePatchAction.DECLARATIVE_ACDB, spkSf.action)

            // Verify SPEAKER (dev 14/15/124/135 in ACGD) MBDRC limiters were bypassed to 0 dBFS,
            // while 5-band SPEAKER_FEEDBACK_VI (dev 102/151/152) and HANDSET_VOICE (VOICE_SPEAKER dev 34/101)
            // inside the SAME MTP_Speaker_cal.acdb remained 100% protected!
            val legDict = AcdbContainerParser.buildLegacyDictionary(
                platPaths.mapNotNull { stockMap[it]?.toString(Charsets.UTF_8) },
            )
            val parsedSpk = ((AcdbContainerParser.parse(spkSf.patchedBytes, spkSf.originalPath, legacyDictionary = legDict) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.LegacyQcmsnddb).db
            val speakerMbdrc = parsedSpk.parameters
                .filter { it.tractCategory == AcdbTractCategory.SPEAKER && it.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_CONFIG }
                .map { LegacyMbdrcCodec.decode(parsedSpk.readPayload(it)) }
            assertTrue("Expected >=1 SPEAKER MBDRC record in MTP_Speaker_cal.acdb", speakerMbdrc.isNotEmpty())
            for (cfg in speakerMbdrc) {
                assertEquals(0.0, cfg.header.limiterThresholdDbfs, 0.02)
            }
            val viFeedbackMbdrc5b = parsedSpk.parameters
                .filter { it.tractCategory == AcdbTractCategory.SPEAKER_FEEDBACK_VI && it.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_CONFIG }
                .map { LegacyMbdrcCodec.decode(parsedSpk.readPayload(it)) }
                .filter { it.header.numBands == 5 }
            assertTrue("Expected 5-band VI-feedback MBDRC in MTP_Speaker_cal.acdb", viFeedbackMbdrc5b.isNotEmpty())
            for (viCfg in viFeedbackMbdrc5b) {
                assertEquals(-3.00, viCfg.header.limiterThresholdDbfs, 0.05)
                assertEquals(202, viCfg.firTapCount)
            }
            val stockSpkDb = ((AcdbContainerParser.parse(spkSf.originalBytes, spkSf.originalPath, legacyDictionary = legDict) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.LegacyQcmsnddb).db
            val stockVoicePayloads = stockSpkDb.parameters
                .filter { it.tractCategory == AcdbTractCategory.HANDSET_VOICE }
                .map { stockSpkDb.readPayload(it) }
            val patchedVoicePayloads = parsedSpk.parameters
                .filter { it.tractCategory == AcdbTractCategory.HANDSET_VOICE }
                .map { parsedSpk.readPayload(it) }
            assertTrue(patchedVoicePayloads.isNotEmpty())
            assertEquals(stockVoicePayloads.size, patchedVoicePayloads.size)
            for (i in stockVoicePayloads.indices) {
                assertArrayEquals(
                    "VOICE_SPEAKER telephony record #$i inside MTP_Speaker_cal.acdb must remain 100% byte-identical to stock",
                    stockVoicePayloads[i],
                    patchedVoicePayloads[i],
                )
            }

            // Verify Legacy IIR stages (IIR_MBDRC_PRE 0x10C05 & IIR_TUNING_FILTER 0x10C40) remain BIBO-stable after APPEND_CASCADE
            val iirConfigs = parsedSpk.parameters
                .filter {
                    it.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_CONFIG ||
                        it.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_CONFIG_PARAMS
                }
                .map { LegacyIirBiquadCodec.decode(parsedSpk.readPayload(it)) }
            assertTrue(iirConfigs.isNotEmpty())
            assertTrue(iirConfigs.all { it.areAllStagesStable() })

            if (nativeProbe != null) {
                for (sf in state.files.values) {
                    val rep = runNativeVerify(nativeProbe, sf.patchedBytes, requireVendorLib = false)
                    assertTrue("lavender native structural check failed for ${sf.originalPath}: $rep", rep.ok && rep.structuralOk)
                }
            }
        }
    }

    // ========================================================================
    // Synthetic Dual-Rate (48k & 96k) + Dual-Channel (L=0x2, R=0x4) + MTLU Builder
    // ========================================================================

    private fun buildSyntheticDualRateDualSpeakerAudioReach(): ByteArray {
        fun chunk(tag: String, payload: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag.toByteArray(Charsets.US_ASCII))
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.size).array())
            out.write(payload)
            return out.toByteArray()
        }

        val limMinus6 = AcdbLimiterConfig(
            thresholdQ27 = AcdbDspFixedPoint.dbToQLinear(-6.0, AcdbDspFixedPoint.Q27_ONE),
            makeupGainQ8 = AcdbDspFixedPoint.Q8_ONE,
            recoveryConstQ15 = 16384,
            maxWaitSamples = 48,
            gainAttackCoeff = 1000,
            gainReleaseCoeff = 2000,
            thresholdAttackCoeff = 1000,
            thresholdReleaseCoeff = 2000,
            hardThresholdQ27 = AcdbDspFixedPoint.dbToQLinear(-6.0, AcdbDspFixedPoint.Q27_ONE),
        )
        val bandStock = MbdrcSubbandConfig(
            drcMode = 1,
            linkedOrUnmutedFlag = 1,
            downSampleLevel = 1,
            compRmsTavU16 = 100u,
            makeupGainQ12 = AcdbDspFixedPoint.Q12_ONE.toUShort(),
            downExpThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(-75.0),
            downExpSlopeQ8 = (-256).toShort(),
            downExpHysteresisQ14 = 16384u,
            downExpAttack = 1000u,
            downExpRelease = 2000u,
            downExpMinGainQ20Db = -12 * AcdbDspFixedPoint.Q20_ONE,
            upCompThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(-45.0),
            upCompSlopeQ15 = (-3277).toShort(),
            upCompAttack = 1000u,
            upCompRelease = 2000u,
            upCompHysteresisQ14 = 16384u,
            downCompThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(-12.0),
            downCompSlopeQ15 = (-21846).toShort(),
            downCompHysteresisQ14 = 16384u,
            downCompAttack = 1000u,
            downCompRelease = 2000u,
        )
        val mbdrcPayload = AudioReachMbdrcConfig(
            numBands = 1,
            limiterMode = 1,
            limiterDelaySamples = 24,
            limiterHistoryWinLen = 96,
            subbandDelays = listOf(0u),
            channelConfigs = listOf(
                AudioReachMbdrcChannelConfig(
                    channelMask = AcdbChannelMask.LEFT_ONLY_V1,
                    limiter = limMinus6,
                    bands = listOf(bandStock),
                    crossoverFilters = emptyList(),
                    bandMutes = listOf(0),
                ),
                AudioReachMbdrcChannelConfig(
                    channelMask = AcdbChannelMask.RIGHT_ONLY_V1,
                    limiter = limMinus6,
                    bands = listOf(bandStock),
                    crossoverFilters = emptyList(),
                    bandMutes = listOf(0),
                ),
            ),
        ).encode()

        val factoryHpf48 = QualcommFixedPointBiquad.fromNormalized(
            com.nlsound.core.audio.acdb.codec.BiquadDspMath.synthesizeRbj(
                RbjFilterSpec(RbjFilterType.HIGH_PASS, frequencyHz = 100.0, q = 0.707),
                48000,
            ),
        )
        val factoryHpf96 = QualcommFixedPointBiquad.fromNormalized(
            com.nlsound.core.audio.acdb.codec.BiquadDspMath.synthesizeRbj(
                RbjFilterSpec(RbjFilterType.HIGH_PASS, frequencyHz = 100.0, q = 0.707),
                96000,
            ),
        )
        val msiir48Payload = MsiirBiquadConfig(
            channelBanks = listOf(
                MsiirChannelFilterBank(AcdbChannelMask.LEFT_ONLY_V1, stages = listOf(factoryHpf48)),
                MsiirChannelFilterBank(AcdbChannelMask.RIGHT_ONLY_V1, stages = listOf(factoryHpf48)),
            ),
        ).encode()
        val msiir96Payload = MsiirBiquadConfig(
            channelBanks = listOf(
                MsiirChannelFilterBank(AcdbChannelMask.LEFT_ONLY_V1, stages = listOf(factoryHpf96)),
                MsiirChannelFilterBank(AcdbChannelMask.RIGHT_ONLY_V1, stages = listOf(factoryHpf96)),
            ),
        ).encode()
        val gain0Payload = Q13GainConfig(gainQ13 = AcdbDspFixedPoint.Q13_ONE).encode()

        val poolStream = ByteArrayOutputStream()
        fun addBlob(data: ByteArray): Int {
            while (poolStream.size() % 4 != 0) poolStream.write(0)
            val off = poolStream.size()
            poolStream.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.size).array())
            poolStream.write(data)
            while (poolStream.size() % 4 != 0) poolStream.write(0)
            return off
        }

        // Graph 1 (Speaker): SG 0xB0000008 (nsg=1, sgId=0xB0000008, nDst=0)
        val sgListSpkOff = addBlob(
            ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putInt(0xB0000008.toInt()).putInt(0).array(),
        )
        // Graph 2 (VI Feedback): SG 0xB0000099 (nsg=1, sgId=0xB0000099, nDst=0)
        val sgListViOff = addBlob(
            ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putInt(0xB0000099.toInt()).putInt(0).array(),
        )
        val emptyConnOff = addBlob(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(0).array())
        val aliasSpkOff = addBlob("Speaker_Media".toByteArray(Charsets.US_ASCII))
        val aliasViOff = addBlob("Speaker_VI_Feedback_TX".toByteArray(Charsets.US_ASCII))
        val mtklKeyOff = addBlob(
            ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putInt(0xD0000001.toInt()).array(),
        )
        val mbdrcPoolOff = addBlob(mbdrcPayload)
        val msiir48PoolOff = addBlob(msiir48Payload)
        val msiir96PoolOff = addBlob(msiir96Payload)
        val gain0PoolOff = addBlob(gain0Payload)
        val poolBytes = poolStream.toByteArray()

        val verStr = "CLIVers_1\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)
        val headBuf = ByteBuffer.allocate(32 + verStr.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(1).putInt(1).putInt(0).putInt(0).putInt(1700000000).putInt(verStr.size)
            .put(verStr).array()

        // GKVT: 1 table, nk=1, ne=1 (KEY_DEVICE_RX = 0xA2000000 -> lutOff=0), with 2 rows in GKVL
        val gkvtBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(1).putInt(0xA2000000.toInt()).putInt(0).array()
        val gkvlBuf = ByteBuffer.allocate(8 + 2 * 12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(2)
            .putInt(0xA2000001.toInt()).putInt(sgListSpkOff).putInt(emptyConnOff)
            .putInt(0xA2000099.toInt()).putInt(sgListViOff).putInt(emptyConnOff)
            .array()

        val galsBuf = ByteBuffer.allocate(12 + 2 * 12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(2)
            .putInt(0xA2000000.toInt()).putInt(0xA2000001.toInt()).putInt(aliasSpkOff)
            .putInt(0xA2000000.toInt()).putInt(0xA2000099.toInt()).putInt(aliasViOff)
            .array()

        // SGIT: SG 0xB0000008 has MBDRC (0x4017) + MSIIR (0x4014); SG 0xB0000099 has GAIN (0x9901)
        val sgitBuf = ByteBuffer.allocate(4 + (12 + 24) + (12 + 16)).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2)
            .putInt(0xB0000008.toInt()).putInt(1).putInt(24).putInt(2).putInt(2)
            .putInt(0x07001017).putInt(0x4017)
            .putInt(0x07001014).putInt(0x4014)
            .putInt(0xB0000099.toInt()).putInt(1).putInt(16).putInt(2).putInt(1)
            .putInt(0x07001002).putInt(0x9901)
            .array()

        // CAKT: table 0 = 1 key (SamplingRate 0xA5000000); table 1 = 0 keys
        val caktBuf = ByteBuffer.allocate(8 + 4).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xA5000000.toInt())
            .putInt(0)
            .array()

        // CDDE: def 0 (at off 0): 2 pairs (MBDRC + MSIIR); def 1 (at off 20): 1 pair (VI GAIN)
        val cddeBuf = ByteBuffer.allocate(20 + 12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2)
            .putInt(0x4017).putInt(0x08001028)
            .putInt(0x4014).putInt(0x08001022)
            .putInt(1)
            .putInt(0x9901).putInt(0x08001006)
            .array()

        // CDDO: slot0 at off 0 (48k: mbdrc, msiir48), slot1 at off 12 (96k: mbdrc, msiir96), slot2 at off 24 (VI gain)
        val cddoBuf = ByteBuffer.allocate(12 + 12 + 8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2).putInt(mbdrcPoolOff).putInt(msiir48PoolOff)
            .putInt(2).putInt(mbdrcPoolOff).putInt(msiir96PoolOff)
            .putInt(1).putInt(gain0PoolOff)
            .array()

        // CDLU: table 0 at off 0 (lk=1, ln=2 -> 8 + 2*16 = 40B); table 1 at off 40 (lk=0, ln=1 -> 8 + 12 = 20B)
        val cdluBuf = ByteBuffer.allocate(40 + 20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(2)
            .putInt(48000).putInt(0).putInt(0).putInt(0)
            .putInt(96000).putInt(0).putInt(12).putInt(0)
            .putInt(0).putInt(1)
            .putInt(20).putInt(24).putInt(0)
            .array()

        // CSLU: 2 subgraphs (0xB0000008 -> cakt 0, cdlu 0; 0xB0000099 -> cakt 8, cdlu 40)
        val csluBuf = ByteBuffer.allocate(4 + 2 * 16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2)
            .putInt(0xB0000008.toInt()).putInt(1).putInt(0).putInt(0)
            .putInt(0xB0000099.toInt()).putInt(1).putInt(8).putInt(40)
            .array()

        // MTLU / MTDO runtime tag entry for SG 0xB0000008 MBDRC (0x4017, 0x08001028)
        val mtklBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xC0000004.toInt()).putInt(mtklKeyOff).array()
        val mtktBuf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xB0000008.toInt()).putInt(0xC0000004.toInt()).putInt(0).array()
        val mtluBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(3).putInt(0).putInt(0).array()
        val mtdeBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0x4017).putInt(0x08001028).array()
        val mtdoBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(mbdrcPoolOff).array()

        val body = ByteArrayOutputStream()
        body.write(chunk("HEAD", headBuf))
        body.write(chunk("GKVT", gkvtBuf))
        body.write(chunk("GKVL", gkvlBuf))
        body.write(chunk("CSLU", csluBuf))
        body.write(chunk("CAKT", caktBuf))
        body.write(chunk("CDLU", cdluBuf))
        body.write(chunk("CDDE", cddeBuf))
        body.write(chunk("CDDO", cddoBuf))
        body.write(chunk("MTKT", mtktBuf))
        body.write(chunk("MTLU", mtluBuf))
        body.write(chunk("MTDE", mtdeBuf))
        body.write(chunk("MTDO", mtdoBuf))
        body.write(chunk("SGIT", sgitBuf))
        body.write(chunk("POOL", poolBytes))
        body.write(chunk("MTKL", mtklBuf))
        body.write(chunk("GALS", galsBuf))
        val bodyBytes = body.toByteArray()

        return ByteBuffer.allocate(12 + bodyBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("ACDB".toByteArray(Charsets.US_ASCII))
            .putInt(0)
            .putInt(bodyBytes.size)
            .put(bodyBytes)
            .array()
    }

    private fun findNativeAcdbProbeForArm64Host(): File? {
        val arch = System.getProperty("os.arch").orEmpty().lowercase()
        if (!arch.contains("aarch64") && !arch.contains("arm64")) return null
        val candidates = listOf(
            File("../../app/src/main/jniLibs/arm64-v8a/libacdb_probe.so"),
            File("app/src/main/jniLibs/arm64-v8a/libacdb_probe.so"),
            File("/data/data/com.termux/files/home/nlsound-app/app/src/main/jniLibs/arm64-v8a/libacdb_probe.so"),
        )
        return candidates.firstOrNull { it.isFile && it.canExecute() }
    }

    private fun runNativeVerify(
        probeBin: File,
        acdbBytes: ByteArray,
        requireVendorLib: Boolean,
    ): AcdbVerificationReport {
        val tmp = File.createTempFile("nls_stage4_test_", ".acdb")
        try {
            tmp.writeBytes(acdbBytes)
            val cmd = mutableListOf(probeBin.absolutePath)
            if (requireVendorLib) cmd += "--require-vendor" else cmd += "--structural-only"
            cmd += "--verify"
            cmd += tmp.absolutePath
            val proc = ProcessBuilder(cmd).redirectErrorStream(false).start()
            val stdout = proc.inputStream.bufferedReader().readText()
            proc.waitFor(15, TimeUnit.SECONDS)
            val parsed = AcdbPureKotlinVerifier.parseNativeProbeJson(stdout)
            assertNotNull("Failed to parse acdb_probe JSON from: $stdout", parsed)
            return parsed!!
        } finally {
            tmp.delete()
        }
    }
}
