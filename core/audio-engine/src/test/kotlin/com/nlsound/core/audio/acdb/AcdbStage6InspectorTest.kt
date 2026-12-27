package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.AcdbRawValueType
import com.nlsound.core.audio.acdb.codec.AcdbTypedBlobCodec
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.inspector.AcdbGraphInspector
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTypedCellEdit
import com.nlsound.core.audio.acdb.tuner.AcdbTunerRecipeCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AcdbStage6InspectorTest {

    private val kalamaAcdb = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
    private val ishtarDir = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs")
    private val lavenderDir = File("/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs/vendor/etc")

    @Test
    fun kalamaFullGraphInspectorCovers700PlusGraphsOemModulesCloneAndStage5Interop() {
        if (!kalamaAcdb.isFile) return
        val bytes = kalamaAcdb.readBytes()
        val ws = AcdbGraphInspector.inspectFiles(mapOf(kalamaAcdb.absolutePath to bytes))

        assertEquals(AcdbGeneration.AUDIO_REACH, ws.generation)
        assertTrue("Expected 700+ AudioReach graphs on kalama, got ${ws.graphs.size}", ws.graphs.size >= 700)
        assertTrue("Expected 300+ subgraphs on kalama, got ${ws.subgraphs.size}", ws.subgraphs.size >= 300)
        assertTrue("Expected vendor/OEM custom modules on kalama", ws.totalVendorCustomModules > 0)

        // Verify non-playback tracts (Voice, Mic, VI-feedback) are discoverable in expert Graph Inspector
        val voiceGraphs = AcdbGraphInspector.filterAudioReachGraphs(ws, tractFilter = AcdbTractCategory.HANDSET_VOICE)
        val micGraphs = AcdbGraphInspector.filterAudioReachGraphs(ws, tractFilter = AcdbTractCategory.CAPTURE_MIC)
        assertTrue("Expected HANDSET_VOICE graphs", voiceGraphs.isNotEmpty())
        assertTrue("Expected CAPTURE_MIC graphs", micGraphs.isNotEmpty())

        val oemSubgraphs = AcdbGraphInspector.filterAudioReachSubgraphs(ws, vendorOnly = true)
        assertTrue("Expected vendorOnly filter to find OEM/SmartPA subgraphs", oemSubgraphs.isNotEmpty())

        // 1. MODULE_ENABLE toggle + auto-prune on revert to stock
        val enableParam = ws.subgraphs
            .flatMap { it.modules }
            .flatMap { it.parameters }
            .firstOrNull {
                it.isModuleEnableToggleable &&
                    it.calDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                    it.stockModuleEnabled != null
            }
        assertNotNull("Expected at least one toggleable MODULE_ENABLE parameter", enableParam)
        val stockEnable = enableParam!!.stockModuleEnabled!!
        var recipe = AcdbGraphInspector.toggleModuleEnableInRecipe(null, enableParam, !stockEnable)
        assertEquals(1, recipe.operations.size)
        val toggledOverlay = AcdbGraphInspector.inspectParamLiveOverlay(enableParam, recipe)
        assertEquals(!stockEnable, toggledOverlay.effectiveModuleEnabled)
        assertTrue(toggledOverlay.isModuleEnableOverridden)

        // Reverting back to stock prunes the redundant override
        val revertedRecipe = AcdbGraphInspector.toggleModuleEnableInRecipe(recipe, enableParam, stockEnable)
        assertTrue(revertedRecipe.operations.isEmpty())

        // 2. TypedBlobPatch (Custom Q27 cell edit) on an OEM / arbitrary >=4-byte parameter
        val blobTarget = oemSubgraphs
            .flatMap { it.modules }
            .filter { it.isVendorCustom }
            .flatMap { it.parameters }
            .firstOrNull { it.calDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST && it.payloadSize >= 4 }
            ?: ws.subgraphs.flatMap { it.modules }.flatMap { it.parameters }.first { it.payloadSize >= 4 }

        val origQ27 = AcdbTypedBlobCodec.decodeCustomQ(blobTarget.rawPayload, 0, 4, 27)
        val nextQ27 = if (origQ27 > 0.5) 0.25 else 0.75
        val typedPatch = AcdbRecipeOperation.TypedBlobPatch(
            cellEdits = listOf(
                AcdbTypedCellEdit(
                    byteOffset = 0,
                    newValue = nextQ27,
                    customQByteWidth = 4,
                    customQFractionalBits = 27,
                ),
            ),
        )
        recipe = AcdbGraphInspector.upsertTypedBlobPatchInRecipe(recipe, blobTarget, typedPatch)
        val blobOverlay = AcdbGraphInspector.inspectParamLiveOverlay(blobTarget, recipe)
        assertTrue(blobOverlay.isPatchedByTypedBlob)
        assertFalse(blobOverlay.effectiveBytes.contentEquals(blobTarget.rawPayload))

        // 3. Cross-Graph Clone discovery & builder
        val clonePair = ws.subgraphs.firstNotNullOfOrNull { srcSg ->
            val cands = AcdbGraphInspector.findAudioReachCloneCandidates(ws, srcSg)
            cands.firstOrNull()?.let { srcSg to it }
        }
        assertNotNull("Expected compatible Cross-Graph Clone candidates on kalama", clonePair)
        recipe = AcdbGraphInspector.appendAudioReachCloneToRecipe(
            recipe = recipe,
            sourceSubgraph = clonePair!!.first,
            candidate = clonePair.second,
        )
        assertTrue(recipe.operations.any { it.operation is AcdbRecipeOperation.CrossGraphClone })

        // 4. Bidirectional interop with Stage 5 Friendly Visual Tuner
        val stage5Plus6 = AcdbPatchRecipe.Presets.speakerLimiterBypass(false).let { friendly ->
            friendly.copy(operations = friendly.operations + recipe.operations)
        }
        val expectedExpertOpsCount = recipe.operations.size
        val hydratedBundle = AcdbTunerRecipeCodec.fromRecipe(stage5Plus6)
        assertEquals(expectedExpertOpsCount, hydratedBundle.preservedExtraOperations.size)

        val editedBundle = hydratedBundle.withTract(AcdbTractCategory.SPEAKER) { cur ->
            cur.copy(
                eqActive = true,
                eqMode = AcdbIirPatchMode.APPEND_CASCADE,
                eqBands = listOf(RbjFilterSpec(RbjFilterType.LOW_SHELF, frequencyHz = 80.0, gainDb = 2.5, q = 0.707)),
            )
        }
        val roundTripped = AcdbTunerRecipeCodec.toRecipe(editedBundle, targetDeviceHint = "kalama")
        assertTrue(roundTripped.operations.containsAll(recipe.operations))

        // 5. End-to-end CoW compile & container structural verification
        val outcome = AcdbRecipeEngine.applyToBytes(bytes, roundTripped, kalamaAcdb.absolutePath)
        assertTrue("Expected Applied outcome, got $outcome", outcome is AcdbRecipeApplyOutcome.Applied)
        val applied = outcome as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)
        val verify = AcdbPureKotlinVerifier.verifyBytes(applied.patchedBytes, kalamaAcdb.absolutePath)
        assertTrue("Expected structural CoW verification OK: ${verify.error}", verify.ok)
    }

    @Test
    fun ishtarFullGraphInspectorResolvesExternalKvXmlAndCompilesExpertOps() {
        val acdbFile = File(ishtarDir, "odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb")
        if (!acdbFile.isFile) return

        val kvhText = File(ishtarDir, "vendor/etc/kvh2xml.xml").takeIf { it.isFile }?.readText().orEmpty()
        val usecaseText = File(ishtarDir, "odm/etc/usecaseKvManager.xml").takeIf { it.isFile }?.readText().orEmpty()
        val arDict = AcdbContainerParser.buildAudioReachDictionary(
            kvh2XmlTexts = listOfNotNull(kvhText.takeIf { it.isNotBlank() }),
            usecaseKvXmlTexts = listOfNotNull(usecaseText.takeIf { it.isNotBlank() }),
        )
        val stockBytes = acdbFile.readBytes()
        val ws = AcdbGraphInspector.inspectFiles(
            stockFiles = mapOf(acdbFile.absolutePath to stockBytes),
            audioReachDictionary = arDict,
        )

        assertEquals(AcdbGeneration.AUDIO_REACH, ws.generation)
        assertTrue("Expected hundreds of AudioReach graphs on ishtar, got ${ws.graphs.size}", ws.graphs.size >= 400)
        assertTrue(ws.graphs.any { it.gkvFormatted.isNotBlank() })

        val searchHits = AcdbGraphInspector.filterAudioReachGraphs(ws, query = "0x08001026")
        assertTrue("Expected search by PID hex 0x08001026 to match graphs", searchHits.isNotEmpty())

        val targetParam = ws.subgraphs
            .flatMap { it.modules }
            .flatMap { it.parameters }
            .first { it.isModuleEnableToggleable && it.stockModuleEnabled != null }

        val recipe = AcdbGraphInspector.toggleModuleEnableInRecipe(
            recipe = null,
            param = targetParam,
            enabled = !targetParam.stockModuleEnabled!!,
        )
        val outcome = AcdbRecipeEngine.applyToBytes(stockBytes, recipe, acdbFile.absolutePath, arDict)
        assertTrue(outcome is AcdbRecipeApplyOutcome.Applied && outcome.modified)
        val verify = AcdbPureKotlinVerifier.verifyBytes((outcome as AcdbRecipeApplyOutcome.Applied).patchedBytes)
        assertTrue(verify.ok)
    }

    @Test
    fun lavenderLegacyInspectorCoversDevicesCloningAndPreservesSmartPaViFeedback() {
        val acdbDir = File(lavenderDir, "acdbdata/MTP")
        val platformInfo = File(lavenderDir, "audio_platform_info.xml")
        if (!acdbDir.isDirectory) return

        val files = acdbDir.listFiles()?.filter { it.isFile && it.name.endsWith(".acdb", ignoreCase = true) }.orEmpty()
        if (files.isEmpty()) return

        val legDict = AcdbContainerParser.buildLegacyDictionary(
            platformInfoXmlTexts = listOfNotNull(platformInfo.takeIf { it.isFile }?.readText()),
        )
        val stockMap = files.associate { it.absolutePath to it.readBytes() }
        val ws = AcdbGraphInspector.inspectFiles(stockMap, legacyDictionary = legDict)

        assertEquals(AcdbGeneration.LEGACY_QCMSNDDB, ws.generation)
        assertTrue(ws.legacyDevices.isNotEmpty())
        assertTrue(
            "Expected SPEAKER_FEEDBACK_VI device (e.g. 102) in expert Legacy tree",
            AcdbGraphInspector.filterLegacyDevices(ws, tractFilter = AcdbTractCategory.SPEAKER_FEEDBACK_VI).isNotEmpty(),
        )
        assertTrue(
            "Expected HANDSET_VOICE devices in expert Legacy tree",
            AcdbGraphInspector.filterLegacyDevices(ws, tractFilter = AcdbTractCategory.HANDSET_VOICE).isNotEmpty(),
        )

        val spkDevices = AcdbGraphInspector.filterLegacyDevices(ws, tractFilter = AcdbTractCategory.SPEAKER)
        assertTrue(spkDevices.isNotEmpty())
        val srcDev = spkDevices.first()

        // Toggle Legacy enable param + Typed Int32 patch + Cross-Device Clone
        var recipe = AcdbPatchRecipe(name = "Lavender Stage 6 Expert")
        val legEnable = srcDev.modules.flatMap { it.parameters }.firstOrNull {
            it.isModuleEnableToggleable && it.stockModuleEnabled != null
        }
        assertNotNull("Expected toggleable Legacy *_ENABLE param", legEnable)
        recipe = AcdbGraphInspector.toggleModuleEnableInRecipe(recipe, legEnable!!, !legEnable.stockModuleEnabled!!)

        val cloneCandidates = AcdbGraphInspector.findLegacyCloneCandidates(ws, srcDev)
        val nonViCandidate = cloneCandidates.firstOrNull {
            it.targetDevice.tractCategory != AcdbTractCategory.SPEAKER_FEEDBACK_VI
        }
        if (nonViCandidate != null) {
            recipe = AcdbGraphInspector.appendLegacyCloneToRecipe(recipe, srcDev, nonViCandidate)
        }

        val int32Param = srcDev.modules.flatMap { it.parameters }.first { it.payloadSize >= 4 }
        val origCell = AcdbTypedBlobCodec.inspectCells(int32Param.rawPayload, AcdbRawValueType.INT32_LE).first()
        recipe = AcdbGraphInspector.upsertTypedBlobPatchInRecipe(
            recipe = recipe,
            param = int32Param,
            patch = AcdbRecipeOperation.TypedBlobPatch(
                cellEdits = listOf(
                    AcdbTypedCellEdit(
                        byteOffset = 0,
                        newValue = (origCell.rawInteger xor 1L).toDouble(),
                        valueType = AcdbRawValueType.INT32_LE,
                    ),
                ),
            ),
        )

        // Apply to MTP_Speaker_cal.acdb and verify SmartPA VI-feedback (dev 102) stays 100% untouched
        val spkFile = files.first { it.name.equals(srcDev.sourceFileName, ignoreCase = true) }
        val stockSpkBytes = stockMap.getValue(spkFile.absolutePath)
        val outcome = AcdbRecipeEngine.applyToBytes(
            stockBytes = stockSpkBytes,
            recipe = recipe,
            sourcePath = spkFile.absolutePath,
            legacyDictionary = legDict,
        )
        assertTrue(outcome is AcdbRecipeApplyOutcome.Applied && outcome.modified)
        val patchedSpkBytes = (outcome as AcdbRecipeApplyOutcome.Applied).patchedBytes
        assertTrue(AcdbPureKotlinVerifier.verifyBytes(patchedSpkBytes, spkFile.absolutePath).ok)

        val stockParsed = ((AcdbContainerParser.parse(stockSpkBytes, spkFile.absolutePath, legacyDictionary = legDict)
            as AcdbParseResult.Success).container as ParsedAcdbContainer.LegacyQcmsnddb).db
        val patchedParsed = ((AcdbContainerParser.parse(patchedSpkBytes, spkFile.absolutePath, legacyDictionary = legDict)
            as AcdbParseResult.Success).container as ParsedAcdbContainer.LegacyQcmsnddb).db

        val stockVi = stockParsed.parameters.filter { it.tractCategory == AcdbTractCategory.SPEAKER_FEEDBACK_VI }
        val patchedVi = patchedParsed.parameters.filter { it.tractCategory == AcdbTractCategory.SPEAKER_FEEDBACK_VI }
        assertEquals(stockVi.size, patchedVi.size)
        for (i in stockVi.indices) {
            assertArrayEquals(
                "VI-feedback record #$i must remain byte-exact",
                stockParsed.readPayload(stockVi[i]),
                patchedParsed.readPayload(patchedVi[i]),
            )
        }
    }

    @Test
    fun operationEntryKeyToggleAndRemoveSupportUnnamedImportedEntries() {
        val imported = AcdbPatchRecipe(
            name = "Imported External",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "",
                    label = "Unnamed imported op",
                    enabled = true,
                    operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = false),
                ),
                AcdbRecipeOperationEntry(
                    id = "explicit_op",
                    label = "Named op",
                    enabled = true,
                    operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = true),
                ),
            ),
        )
        val key0 = AcdbGraphInspector.operationEntryKey(imported.operations[0], 0)
        assertEquals("op_0", key0)

        val disabled = AcdbGraphInspector.setOperationEnabled(imported, key0, false)
        assertFalse(disabled.operations[0].enabled)
        assertTrue(disabled.operations[1].enabled)

        val removed = AcdbGraphInspector.removeOperation(disabled, key0)
        assertEquals(1, removed.operations.size)
        assertEquals("explicit_op", removed.operations[0].id)
    }
}
