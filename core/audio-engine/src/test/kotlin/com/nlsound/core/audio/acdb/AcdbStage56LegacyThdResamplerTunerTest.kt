package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.LegacyResamplerModeConfig
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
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

/**
 * Stage 5.6 — Legacy QDSP6 `AUDIO_HIGH_THD_RESAMPLER` (MID `0x00010719`) /
 * `AUDPROC_PARAM_ID_DYNAMIC_RESAMPLER_MODE_CONFIG` (PID `0x00010911`, 4 bytes)
 * friendly-tuner exposure: draft fields, recipe round-trip, inspector snapshot,
 * and engine legacy patching with byte-level isolation guards.
 */
class AcdbStage56LegacyThdResamplerTunerTest {

    private val joyeuseAcdbDir = File("C:/Users/User/Desktop/acdb_pull")

    /** First pulled Joyeuse legacy ACDB that carries SPEAKER-tract THD resampler records. */
    private fun findLegacyResamplerFixture(): Pair<File, ByteArray>? {
        if (!joyeuseAcdbDir.isDirectory) return null
        val candidates = joyeuseAcdbDir.listFiles()
            .orEmpty()
            .filter { it.name.endsWith(".acdb", ignoreCase = true) }
            .sortedBy { it.name }
        for (f in candidates) {
            val bytes = f.readBytes()
            val parsed = AcdbContainerParser.parse(bytes, f.name)
            val container = (parsed as? AcdbParseResult.Success)?.container
            val db = (container as? ParsedAcdbContainer.LegacyQcmsnddb)?.db ?: continue
            val hasSpeakerResamplerRecs = db.parameters.any {
                it.tractCategory == AcdbTractCategory.SPEAKER &&
                    it.moduleId == AcdbKeyCatalog.LEGACY_MID_RESAMPLER &&
                    it.paramId == AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG
            }
            if (hasSpeakerResamplerRecs) return f to bytes
        }
        return null
    }

    private fun parseLegacyDb(bytes: ByteArray, name: String): LegacyQcmsnddbDatabase {
        val parsed = AcdbContainerParser.parse(bytes, name)
        val container = parsed as AcdbParseResult.Success
        val legacy = container.container as ParsedAcdbContainer.LegacyQcmsnddb
        return legacy.db
    }

    /**
     * Identity-rebuilt (no edits) baseline of [stockBytes]. The legacy rebuilder re-serializes the
     * CDOT table, which can relocate payloads even with zero edits, so byte-level comparisons must
     * be done against this baseline rather than the stock file.
     */
    private fun identityRebuiltStock(stockBytes: ByteArray, name: String): ByteArray {
        val rebuilt = AcdbContainerRebuilder.rebuild(stockBytes, emptyList())
        return rebuilt.bytes
    }

    @Test
    fun draftRoundTripsLegacyResamplerFieldsThroughRecipe() {
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.SPEAKER,
            legacyResamplerMode = 1,
            legacyResamplerDelayType = 1,
        )
        assertTrue(draft.hasLegacyResamplerEdits)
        assertTrue(draft.hasAnyEdits)
        assertFalse("Legacy resampler edits must not leak into MFC edits", draft.hasMfcEdits)

        val bundle = AcdbTunerDraftBundle(
            recipeName = "Legacy Resampler RoundTrip",
            tracts = mapOf(AcdbTractCategory.SPEAKER to draft),
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(bundle)
        assertEquals(1, recipe.operations.size)
        val entry = recipe.operations.single()
        assertEquals("tuner_speaker_legacy_resampler", entry.id)
        assertEquals(setOf(AcdbTractCategory.SPEAKER), entry.target.tractCategories)
        assertTrue(
            "Legacy op must stay in friendly scope (no expert moduleIds/paramIds) so round-trip hydrates",
            entry.target.moduleIds.isEmpty() && entry.target.paramIds.isEmpty(),
        )

        val op = entry.operation as? AcdbRecipeOperation.MfcAndResamplerTune
        assertNotNull("Legacy resampler op must be MfcAndResamplerTune", op)
        assertEquals(1, op!!.legacyResamplerMode)
        assertEquals(1, op.legacyResamplerDelayType)
        // AudioReach resampler/MFC fields must remain untouched.
        assertNull(op.sampleRateHz)
        assertNull(op.bitWidth)
        assertNull(op.numChannels)
        assertNull(op.dynamicResamplerEnable)
        assertNull(op.resamplerQuality)
        assertNull(op.iirResamplerOutRateHz)
        assertNull(op.useHwResampler)
        assertNull(op.delayType)

        val decoded = AcdbTunerRecipeCodec.fromRecipe(recipe)
        assertTrue(
            "Legacy resampler op must hydrate, not spill into extras: ${decoded.preservedExtraOperations}",
            decoded.preservedExtraOperations.isEmpty(),
        )
        val spk = decoded.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull(spk)
        assertEquals(1, spk!!.legacyResamplerMode)
        assertEquals(1, spk.legacyResamplerDelayType)

        // Rebuild from the hydrated draft: operations must be stable.
        val rebuilt = AcdbTunerRecipeCodec.toRecipe(decoded)
        assertEquals(recipe.operations, rebuilt.operations)
    }
    @Test
    fun mergePresetCarriesLegacyResamplerFieldsWithoutClobberingMfcEdits() {
        val presetRecipe = AcdbPatchRecipe(
            name = "Legacy Resampler Preset",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "preset_legacy_resampler",
                    label = "SPEAKER: THD Resampler (Dynamic)",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.MfcAndResamplerTune(
                        legacyResamplerMode = 1,
                        legacyResamplerDelayType = 0,
                    ),
                ),
            ),
        )
        val bundle = AcdbTunerDraftBundle(
            recipeName = "Merge Preset",
            tracts = mapOf(
                AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                    tract = AcdbTractCategory.SPEAKER,
                    mfcBitWidth = 32,
                ),
            ),
        )
        val merged = bundle.mergePreset(presetRecipe)
        val spk = merged.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull(spk)
        assertEquals(1, spk!!.legacyResamplerMode)
        assertEquals(0, spk.legacyResamplerDelayType)
        assertEquals("Existing MFC edit must survive preset merge", 32, spk.mfcBitWidth)
    }

    @Test
    fun joyeuseSpeakerAcdb_legacyResamplerEndToEndInspectPatchVerify() {
        val fixture = findLegacyResamplerFixture() ?: return
        val (file, stockBytes) = fixture
        val name = file.name
        val baselineBytes = identityRebuiltStock(stockBytes, name)
        val dbBaseline = parseLegacyDb(baselineBytes, name)
        val db = dbBaseline
        val expectedChanged = db.parameters.count {
            it.tractCategory == AcdbTractCategory.SPEAKER &&
                it.moduleId == AcdbKeyCatalog.LEGACY_MID_RESAMPLER &&
                it.paramId == AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG
        }
        assertTrue("Fixture must carry SPEAKER-tract resampler records", expectedChanged > 0)

        // 1) Lossless codec round-trip for every 0x10719/0x10911 record in the file.
        var resamplerRecCount = 0
        for (rec in db.parameters) {
            if (rec.moduleId != AcdbKeyCatalog.LEGACY_MID_RESAMPLER ||
                rec.paramId != AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG
            ) {
                continue
            }
            val payload = db.readPayload(rec)
            assertEquals("Legacy resampler payload size", LegacyResamplerModeConfig.BYTE_SIZE, payload.size)
            val cfg = LegacyResamplerModeConfig.decode(payload)
            assertArrayEquals("Lossless 4-byte round-trip", payload, cfg.encode())
            if (rec.tractCategory == AcdbTractCategory.SPEAKER) {
                assertTrue(
                    "Joyeuse ROM stock must be Generic+HighDelay (all-zero), got mode=${cfg.dynamicMode} delay=${cfg.delayType}",
                    cfg.dynamicMode == 0 && cfg.delayType == 0,
                )
            }
            resamplerRecCount++
        }
        val allResamplerRecs = db.parameters.count {
            it.moduleId == AcdbKeyCatalog.LEGACY_MID_RESAMPLER &&
                it.paramId == AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG
        }
        assertEquals(allResamplerRecs, resamplerRecCount)

        // 2) Inspector must discover the stock THD resampler snapshot on the SPEAKER tract.
        val ws = AcdbTunerInspector.inspectFiles(mapOf(name to baselineBytes))
        val spk = ws.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull("SPEAKER tract must be discovered", spk)
        val lr = spk!!.legacyResampler
        assertNotNull("Legacy THD resampler snapshot must be discovered", lr)
        assertEquals(0, lr!!.stockDynamicMode)
        assertEquals(0, lr.stockDelayType)
        assertEquals("Snapshot must count exactly the SPEAKER-tract resampler records", expectedChanged, lr.matchedRecordCount)
        assertTrue(
            "Pipeline blocks must include the THD resampler",
            spk.devicePipelineBlocks.any { it.moduleId == AcdbKeyCatalog.LEGACY_MID_RESAMPLER },
        )
        // 3) Patch to Dynamic + LowDelay; verify byte-level isolation and structural integrity.
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.SPEAKER,
            legacyResamplerMode = 1,
            legacyResamplerDelayType = 1,
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(
            AcdbTunerDraftBundle(
                recipeName = "Joyeuse THD Resampler",
                tracts = mapOf(AcdbTractCategory.SPEAKER to draft),
            ),
        )
        val applied = AcdbRecipeEngine.applyToBytes(baselineBytes, recipe, name)
        assertTrue("Expected Applied outcome, got $applied", applied is AcdbRecipeApplyOutcome.Applied)
        val patchedBytes = (applied as AcdbRecipeApplyOutcome.Applied).patchedBytes
        assertFalse("Patched bytes must differ from baseline", patchedBytes.contentEquals(baselineBytes))
        val verify = AcdbPureKotlinVerifier.verifyBytes(patchedBytes, name)
        assertTrue("Patched Legacy ACDB must pass pure-Kotlin verifier: $verify", verify.ok)

        val dbAfter = parseLegacyDb(patchedBytes, name)
        var resamplerChanged = 0
        for (rec in dbAfter.parameters) {
            val afterPayload = dbAfter.readPayload(rec)
            val stockPayload = dbBaseline.readPayload(rec)
            if (stockPayload.contentEquals(afterPayload)) continue
            assertTrue(
                "Only THD resampler mode-config may change, got MID=0x${rec.moduleId.toString(16)} PID=0x${rec.paramId.toString(16)}",
                rec.moduleId == AcdbKeyCatalog.LEGACY_MID_RESAMPLER &&
                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG,
            )
            assertEquals(
                "Non-SPEAKER-tract resampler records must not be touched",
                AcdbTractCategory.SPEAKER,
                rec.tractCategory,
            )
            assertArrayEquals("dynamic_mode=1, delay_type=1, reserved=0", byteArrayOf(1, 1, 0, 0), afterPayload)
            resamplerChanged++
        }
        assertEquals("Every SPEAKER-tract resampler record must be patched", expectedChanged, resamplerChanged)

        // 4) Re-inspect the patched file: snapshot must report Dynamic + Low delay.
        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(name to patchedBytes))
        val lrAfter = wsAfter.tracts[AcdbTractCategory.SPEAKER]!!.legacyResampler
        assertNotNull(lrAfter)
        assertEquals(1, lrAfter!!.stockDynamicMode)
        assertEquals(1, lrAfter.stockDelayType)
        assertTrue(lrAfter.isStockDynamic)
        // 5) Mode-only patch keeps the stock delay byte (0): payload must be 01 00 00 00.
        val modeOnlyRecipe = AcdbTunerRecipeCodec.toRecipe(
            AcdbTunerDraftBundle(
                recipeName = "Joyeuse THD Resampler Mode Only",
                tracts = mapOf(
                    AcdbTractCategory.SPEAKER to AcdbTractTunerDraft(
                        tract = AcdbTractCategory.SPEAKER,
                        legacyResamplerMode = 1,
                    ),
                ),
            ),
        )
        val appliedModeOnly = AcdbRecipeEngine.applyToBytes(baselineBytes, modeOnlyRecipe, name)
        assertTrue(appliedModeOnly is AcdbRecipeApplyOutcome.Applied)
        val dbModeOnly = parseLegacyDb((appliedModeOnly as AcdbRecipeApplyOutcome.Applied).patchedBytes, name)
        var modeOnlyChecked = 0
        for (rec in dbModeOnly.parameters) {
            if (rec.tractCategory != AcdbTractCategory.SPEAKER ||
                rec.moduleId != AcdbKeyCatalog.LEGACY_MID_RESAMPLER ||
                rec.paramId != AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG
            ) {
                continue
            }
            assertArrayEquals("dynamic_mode=1, stock delay_type=0", byteArrayOf(1, 0, 0, 0), dbModeOnly.readPayload(rec))
            modeOnlyChecked++
        }
        assertEquals(expectedChanged, modeOnlyChecked)

        // 6) Negative guard: an AudioReach-only MFC op must not touch legacy resampler records.
        val arOnlyRecipe = AcdbPatchRecipe(
            name = "AudioReach-only MFC op",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "ar_mfc_only",
                    label = "MFC output rate",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.MfcAndResamplerTune(sampleRateHz = 48_000),
                ),
            ),
        )
        val appliedArOnly = AcdbRecipeEngine.applyToBytes(baselineBytes, arOnlyRecipe, name)
        if (appliedArOnly is AcdbRecipeApplyOutcome.Applied) {
            val dbArOnly = parseLegacyDb(appliedArOnly.patchedBytes, name)
            for (rec in dbArOnly.parameters) {
                if (rec.moduleId != AcdbKeyCatalog.LEGACY_MID_RESAMPLER ||
                    rec.paramId != AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG
                ) {
                    continue
                }
                val stockPayload = dbBaseline.readPayload(rec)
                assertArrayEquals("AR-only MFC op must not patch legacy resampler", stockPayload, dbArOnly.readPayload(rec))
            }
        }
    }
}