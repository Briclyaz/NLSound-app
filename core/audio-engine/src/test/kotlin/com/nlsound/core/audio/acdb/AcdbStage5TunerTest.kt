package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import com.nlsound.core.audio.acdb.tuner.AcdbMbdrcBandDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerCurveMath
import com.nlsound.core.audio.acdb.tuner.AcdbTunerDraftBundle
import com.nlsound.core.audio.acdb.tuner.AcdbTunerInspector
import com.nlsound.core.audio.acdb.tuner.AcdbTunerRecipeCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class AcdbStage5TunerTest {

    private val kalamaAcdb = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
    private val ishtarDir = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs")
    private val lavenderDir = File("/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs/vendor/etc")

    @Test
    fun recipeCodecRoundTripsFriendlyDraftAndPreservesExpertOperations() {
        val expertOp = AcdbRecipeOperationEntry(
            id = "stage6_custom_enable",
            label = "Disable vendor OEM module",
            target = AcdbTargetSelector(
                subgraphIds = setOf(0x41001234u),
                moduleIds = setOf(0x10013D00u),
            ),
            operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = false),
        )

        val bundle = AcdbTunerDraftBundle(
            recipeName = "Stage 5 RoundTrip",
            tracts = mapOf(
                AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.SPEAKER,
                    channelScope = AcdbChannelScope.CHANNEL_R_SECONDARY,
                    bypassLimiter = true,
                    bypassSubbandCompression = false,
                    bandOverrides = mapOf(
                        0 to AcdbMbdrcBandDraft(makeupGainDb = 2.5, downCompThresholdDbfs = -14.0, downCompRatio = 2.5),
                    ),
                    crossoverFreqsHz = listOf(450, 2800),
                    salBypass = true,
                    eqActive = true,
                    eqMode = AcdbIirPatchMode.APPEND_CASCADE,
                    eqPregainDeltaDb = -1.5,
                    eqBands = listOf(
                        RbjFilterSpec(RbjFilterType.LOW_SHELF, frequencyHz = 85.0, gainDb = 3.0, q = 0.707),
                        RbjFilterSpec(RbjFilterType.HIGH_SHELF, frequencyHz = 11_000.0, gainDb = 2.0, q = 0.707),
                    ),
                    gainDeltaDb = 1.5,
                    volRampPeriodMs = 15,
                    pbeEnabledOverride = true,
                    pbeRealBassMixRatio = 0.65,
                    mfcSampleRateHz = 96_000,
                    mfcBitWidth = 24,
                ),
            ),
            sharedStreamDraft = com.nlsound.core.audio.acdb.tuner.AcdbSharedStreamPpDraft(
                pbeEnabledOverride = true,
                bassBoostStrength = 450,
                virtualizerStrength = 300,
            ),
            preservedExtraOperations = listOf(expertOp),
        )

        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle, targetDeviceHint = "kalama")
        assertTrue(recipe.hasActiveOperations)
        assertTrue(recipe.operations.any { it.id == "stage6_custom_enable" })

        val hydrated = AcdbTunerRecipeCodec.fromRecipe(recipe)
        assertEquals(1, hydrated.preservedExtraOperations.size)
        assertEquals("stage6_custom_enable", hydrated.preservedExtraOperations.first().id)

        val spk = hydrated.tractDraft(AcdbTractCategory.SPEAKER)
        assertEquals(AcdbChannelScope.CHANNEL_R_SECONDARY, spk.channelScope)
        assertTrue(spk.bypassLimiter)
        assertFalse(spk.bypassSubbandCompression)
        assertTrue(spk.salBypass)
        assertEquals(listOf(450, 2800), spk.crossoverFreqsHz)
        assertEquals(2.5, spk.bandOverrides[0]?.makeupGainDb ?: 0.0, 1e-6)
        assertEquals(-14.0, spk.bandOverrides[0]?.downCompThresholdDbfs ?: 0.0, 1e-6)
        assertEquals(2.5, spk.bandOverrides[0]?.downCompRatio ?: 0.0, 1e-6)
        assertTrue(spk.eqActive)
        assertEquals(AcdbIirPatchMode.APPEND_CASCADE, spk.eqMode)
        assertEquals(-1.5, spk.eqPregainDeltaDb, 1e-6)
        assertEquals(2, spk.eqBands.size)
        assertEquals(1.5, spk.gainDeltaDb, 1e-6)
        assertEquals(15, spk.volRampPeriodMs)
        assertEquals(true, spk.pbeEnabledOverride)
        assertEquals(0.65, spk.pbeRealBassMixRatio ?: 0.0, 1e-6)
        assertEquals(96_000, spk.mfcSampleRateHz)
        assertEquals(24, spk.mfcBitWidth)
        assertEquals(true, hydrated.sharedStreamDraft.pbeEnabledOverride)
        assertEquals(450, hydrated.sharedStreamDraft.bassBoostStrength)
        assertEquals(300, hydrated.sharedStreamDraft.virtualizerStrength)
    }

    @Test
    fun presetsHydrateCleanlyIntoFriendlyTunerDrafts() {
        val spkLim = AcdbTunerRecipeCodec.fromRecipe(AcdbPatchRecipe.Presets.speakerLimiterBypass(false))
        assertTrue(spkLim.tractDraft(AcdbTractCategory.SPEAKER).bypassLimiter)
        assertTrue(spkLim.tractDraft(AcdbTractCategory.SPEAKER).bypassSubbandCompression)
        assertTrue(spkLim.tractDraft(AcdbTractCategory.SPEAKER).salBypass)

        val bottomOnly = AcdbTunerRecipeCodec.fromRecipe(AcdbPatchRecipe.Presets.speakerLimiterBypass(true))
        assertEquals(AcdbChannelScope.CHANNEL_R_SECONDARY, bottomOnly.tractDraft(AcdbTractCategory.SPEAKER).channelScope)
        assertTrue(bottomOnly.tractDraft(AcdbTractCategory.SPEAKER).bypassLimiter)
        assertFalse(bottomOnly.tractDraft(AcdbTractCategory.SPEAKER).bypassSubbandCompression)

        val unleashed = AcdbTunerRecipeCodec.fromRecipe(AcdbPatchRecipe.Presets.playbackDynamicsUnleashed())
        assertTrue(unleashed.tractDraft(AcdbTractCategory.SPEAKER).bypassLimiter)
        assertTrue(unleashed.tractDraft(AcdbTractCategory.HEADPHONES).bypassLimiter)
        assertTrue(unleashed.tractDraft(AcdbTractCategory.BLUETOOTH).bypassLimiter)
        assertTrue(unleashed.tractDraft(AcdbTractCategory.USB).bypassLimiter)

        val warm = AcdbTunerRecipeCodec.fromRecipe(AcdbPatchRecipe.Presets.speakerWarmSubBassAndAir())
        val warmSpk = warm.tractDraft(AcdbTractCategory.SPEAKER)
        assertTrue(warmSpk.eqActive)
        assertEquals(AcdbIirPatchMode.APPEND_CASCADE, warmSpk.eqMode)
        assertEquals(2, warmSpk.eqBands.size)
    }

    @Test
    fun inspectRealKalamaAudioReachDumpAndEvaluateAllThreeCharts() {
        if (!kalamaAcdb.isFile) return
        val bytes = kalamaAcdb.readBytes()
        val ws = AcdbTunerInspector.inspectFiles(mapOf(kalamaAcdb.absolutePath to bytes))

        assertEquals(AcdbGeneration.AUDIO_REACH, ws.generation)
        assertEquals(1, ws.parsedFileCount)
        val spk = ws.tracts[AcdbTractCategory.SPEAKER]
        val hp = ws.tracts[AcdbTractCategory.HEADPHONES]
        assertNotNull("Expected SPEAKER tract on kalama", spk)
        assertNotNull("Expected HEADPHONES tract on kalama", hp)
        // On kalama, Speaker RX uses SAL + VOL_CTRL + MFC + OEM SmartPA (no standard IIR_MBDRC/MSIIR),
        // while Headphones RX has MSIIR in DevicePP and Offload StreamPP is isolated in sharedStreamPp.
        assertNotNull("Expected SAL Limiter on kalama speaker", spk!!.sal)
        assertNotNull("Expected MFC format converter on kalama speaker", spk.mfc)
        assertTrue("Expected OEM/SmartPA modules on kalama speaker", spk.vendorModules.isNotEmpty())
        assertNotNull("Expected MSIIR on kalama headphones", hp!!.iir)
        assertNotNull("Expected isolated shared Offload StreamPP snapshot on kalama", ws.sharedStreamPp)

        // Chart 1: Dynamics transfer (Speaker SAL active threshold vs SAL bypass)
        val stockDraft = AcdbTractTunerDraft(tract = AcdbTractCategory.SPEAKER)
        val activeLimDraft = stockDraft.copy(salBypass = false, salThresholdDbfs = -6.0)
        val bypassDraft = stockDraft.copy(salBypass = true)
        val dynActiveLim = AcdbTunerCurveMath.computeDynamicsTransfer(spk.mbdrc, spk.sal, activeLimDraft, 0)
        val dynBypass = AcdbTunerCurveMath.computeDynamicsTransfer(spk.mbdrc, spk.sal, bypassDraft, 0)
        assertTrue(dynBypass.stockCurve.size >= 40)
        assertTrue(dynBypass.activeCurve.all { it.inputDbfs.isFinite() && it.outputDbfs.isFinite() })
        val activeAt0 = dynBypass.activeCurve.last().outputDbfs
        val limitedAt0 = dynActiveLim.activeCurve.last().outputDbfs
        assertTrue(
            "Expected bypassed dynamics at 0 dBFS ($activeAt0) > -6 dBFS limited ($limitedAt0)",
            activeAt0 > limitedAt0 + 1.0,
        )

        // Chart 3: EQ frequency response on Headphones MSIIR (APPEND vs FLATTEN)
        val hpDraft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.HEADPHONES,
            eqActive = true,
            eqMode = AcdbIirPatchMode.APPEND_CASCADE,
            eqPregainDeltaDb = -1.0,
            eqBands = listOf(RbjFilterSpec(RbjFilterType.PEAKING, frequencyHz = 100.0, gainDb = 4.0, q = 1.0)),
        )
        val eqAppend = AcdbTunerCurveMath.computeEqResponse(hp.iir, hpDraft, selectedUserBandIndex = 0)
        assertEquals(AcdbTunerCurveMath.DEFAULT_EQ_POINTS, eqAppend.frequenciesHz.size)
        assertEquals(eqAppend.frequenciesHz.size, eqAppend.selectedBandDb.size)
        for (i in eqAppend.frequenciesHz.indices) {
            assertEquals(
                eqAppend.stockDb[i] + eqAppend.userDeltaDb[i] - 1.0,
                eqAppend.activeTotalDb[i],
                1e-6,
            )
        }

        val eqFlattenDraft = hpDraft.copy(eqMode = AcdbIirPatchMode.FLATTEN_BYPASS)
        val eqFlatten = AcdbTunerCurveMath.computeEqResponse(hp.iir, eqFlattenDraft, selectedUserBandIndex = null)
        val basePregain = hp.iir!!.channelFor(AcdbChannelScope.ALL_CHANNELS)?.pregainDb ?: 0.0
        assertTrue(eqFlatten.activeTotalDb.all { abs(it - (basePregain - 1.0)) < 1e-6 })

        // End-to-end compile through Stage 4 AcdbRecipeEngine
        val recipe = AcdbTunerRecipeCodec.toRecipe(
            AcdbTunerDraftBundle(
                tracts = mapOf(
                    AcdbTractCategory.SPEAKER to stockDraft.copy(salBypass = true, mfcBitWidth = 24),
                    AcdbTractCategory.HEADPHONES to hpDraft,
                ),
            ),
        )
        val outcome = AcdbRecipeEngine.applyToBytes(bytes, recipe, kalamaAcdb.absolutePath)
        assertTrue(outcome is AcdbRecipeApplyOutcome.Applied && outcome.modified)
    }

    @Test
    fun inspectRealIshtarAudioReachDumpWithKvDictionaries() {
        val acdbFile = File(ishtarDir, "odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb")
        if (!acdbFile.isFile) return

        val kvhText = File(ishtarDir, "vendor/etc/kvh2xml.xml").takeIf { it.isFile }?.readText().orEmpty()
        val usecaseText = File(ishtarDir, "odm/etc/usecaseKvManager.xml").takeIf { it.isFile }?.readText().orEmpty()
        val arDict = AcdbContainerParser.buildAudioReachDictionary(
            kvh2XmlTexts = listOfNotNull(kvhText.takeIf { it.isNotBlank() }),
            usecaseKvXmlTexts = listOfNotNull(usecaseText.takeIf { it.isNotBlank() }),
        )

        val ws = AcdbTunerInspector.inspectFiles(
            stockFiles = mapOf(acdbFile.absolutePath to acdbFile.readBytes()),
            audioReachDictionary = arDict,
        )
        assertEquals(AcdbGeneration.AUDIO_REACH, ws.generation)
        assertTrue("Expected at least SPEAKER tract on ishtar", ws.tracts.containsKey(AcdbTractCategory.SPEAKER))
        val spk = ws.tracts.getValue(AcdbTractCategory.SPEAKER)
        assertTrue(spk.hasAnyDsp)
    }

    @Test
    fun inspectRealLavenderLegacyDumpSkipsTopologySidecarAndComputesCharts() {
        val acdbDir = File(lavenderDir, "acdbdata/MTP")
        val platformInfo = File(lavenderDir, "audio_platform_info.xml")
        if (!acdbDir.isDirectory) return

        val files = acdbDir.listFiles()?.filter { it.isFile && it.name.endsWith(".acdb", ignoreCase = true) }.orEmpty()
        if (files.isEmpty()) return

        val legDict = AcdbContainerParser.buildLegacyDictionary(
            platformInfoXmlTexts = listOfNotNull(platformInfo.takeIf { it.isFile }?.readText()),
        )
        val stockMap = files.associate { it.absolutePath to it.readBytes() }
        val ws = AcdbTunerInspector.inspectFiles(stockMap, legacyDictionary = legDict)

        assertEquals(AcdbGeneration.LEGACY_QCMSNDDB, ws.generation)
        assertTrue("Expected parsed legacy calibration files", ws.parsedFileCount >= 1)
        if (files.any { it.name.equals("adsp_avs_config.acdb", ignoreCase = true) }) {
            assertTrue("Expected adsp_avs_config.acdb sidecar to be skipped", ws.skippedSidecarCount >= 1)
        }

        val spk = ws.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull("Expected SPEAKER tract on lavender", spk)
        assertTrue(spk!!.mbdrc != null)
        assertTrue(spk.mbdrc!!.isLegacy)
        assertFalse("Legacy FIR crossovers must be flagged non-editable", spk.mbdrc.hasEditableCrossovers)

        val bands = AcdbTunerCurveMath.computeMbdrcBands(spk.mbdrc, AcdbTractTunerDraft(AcdbTractCategory.SPEAKER))
        assertEquals(spk.mbdrc.numBands, bands.bands.size)

        val eq = AcdbTunerCurveMath.computeEqResponse(
            spk.iir,
            AcdbTractTunerDraft(
                tract = AcdbTractCategory.SPEAKER,
                eqActive = true,
                eqMode = AcdbIirPatchMode.APPEND_CASCADE,
                eqBands = listOf(RbjFilterSpec(RbjFilterType.LOW_SHELF, frequencyHz = 90.0, gainDb = 3.0, q = 0.707)),
            ),
            selectedUserBandIndex = 0,
        )
        assertEquals(AcdbTunerCurveMath.DEFAULT_EQ_POINTS, eq.activeTotalDb.size)
        assertTrue(eq.activeTotalDb.all { it.isFinite() })
    }
}
