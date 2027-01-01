package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.ModuleEnableCodec
import com.nlsound.core.audio.acdb.codec.SpV2AcmConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2ExcursionConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2HpfConfig
import com.nlsound.core.audio.acdb.codec.SpV2HpfConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2StaticConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2ThermalConfig
import com.nlsound.core.audio.acdb.codec.SpV2ThermalConfigCodec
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Stage 5.7 — Legacy QDSP6 Feedback Speaker Protection V2 (`AFE_FB_SPKR_PROT_RX`,
 * MID `0x0001025F`) friendly-tuner patching verified against the Joyeuse ROM ACDB pull:
 * lossless SP V2 codec round-trip, per-tract inspector snapshot discovery, thermal Tmax
 * patch with byte-level isolation, master-off patch, and negative guards proving that
 * AudioReach-only and HPF-only operations never touch unrelated legacy protection records.
 */
class AcdbStage57LegacySpeakerProtectionJoyeuseTest {

    private val joyeuseAcdbDir = File("C:/Users/User/Desktop/acdb_pull")

    /** First pulled Joyeuse legacy ACDB that carries SPEAKER-tract SP V2 records. */
    private fun findLegacySpeakerProtectionFixture(): Pair<File, ByteArray>? {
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
            val hasSpeakerSpRecs = db.parameters.any {
                it.tractCategory == AcdbTractCategory.SPEAKER &&
                    it.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX
            }
            if (hasSpeakerSpRecs) return f to bytes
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

    private fun featureKey(
        hpf: Boolean,
        thermal: Boolean,
        excursion: Boolean,
        acm: Boolean,
    ): String = "${if (hpf) 1 else 0}${if (thermal) 1 else 0}${if (excursion) 1 else 0}${if (acm) 1 else 0}"

    @Test
    fun joyeuseSpeakerAcdb_spV2CodecRoundTripAndInspectorSnapshot() {
        val fixture = findLegacySpeakerProtectionFixture() ?: return
        val (file, stockBytes) = fixture
        val name = file.name
        val baseline = identityRebuiltStock(stockBytes, name)
        val db = parseLegacyDb(baseline, name)

        val spRecs = db.parameters.filter { it.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX }
        val spkRecs = spRecs.filter { it.tractCategory == AcdbTractCategory.SPEAKER }
        val hvRecs = spRecs.filter { it.tractCategory == AcdbTractCategory.HANDSET_VOICE }
        assertTrue("Fixture must carry SPEAKER-tract SP V2 records", spkRecs.isNotEmpty())

        // 1) Lossless round-trip for every mapped SP V2 PID; unmapped OEM PIDs stay raw.
        var mappedCount = 0
        var rawCount = 0
        for (rec in spRecs) {
            val payload = db.readPayload(rec)
            when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_SP_ENABLE -> {
                    val enabled = ModuleEnableCodec.decode(payload)
                    assertArrayEquals(
                        payload,
                        ModuleEnableCodec.encode(enabled, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload)),
                    )
                    mappedCount++
                }

                AcdbKeyCatalog.LEGACY_PID_SP_STATIC_CFG -> {
                    val cfg = SpV2StaticConfigCodec.decode(payload)
                    assertArrayEquals(payload, cfg.encode())
                    mappedCount++
                }

                AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG -> {
                    assertEquals(SpV2HpfConfig.BYTE_SIZE, payload.size)
                    val cfg = SpV2HpfConfigCodec.decode(payload)
                    assertArrayEquals(payload, cfg.encode())
                    mappedCount++
                }

                AcdbKeyCatalog.LEGACY_PID_SP_EX_CFG -> {
                    val cfg = SpV2ExcursionConfigCodec.decode(payload)
                    assertArrayEquals(payload, cfg.encode())
                    mappedCount++
                }

                AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG -> {
                    val cfg = SpV2ThermalConfigCodec.decode(payload)
                    assertArrayEquals(payload, cfg.encode())
                    mappedCount++
                }

                AcdbKeyCatalog.LEGACY_PID_SP_ACM_CFG -> {
                    val cfg = SpV2AcmConfigCodec.decode(payload)
                    assertArrayEquals(payload, cfg.encode())
                    mappedCount++
                }

                else -> {
                    // 0x10262 pilot mode, 0x102b0/0x102b1/0x102b5/0x102b6 — intentionally unmapped OEM params.
                    rawCount++
                }
            }
        }
        assertEquals(spRecs.size, mappedCount + rawCount)
        assertTrue("At least one mapped SP V2 PID must exist in the fixture", mappedCount > 0)

        // Stock master enable must be on everywhere so the snapshot reports masterEnabled = true.
        val enableRecs = spRecs.filter { it.paramId == AcdbKeyCatalog.LEGACY_PID_SP_ENABLE }
        assertTrue(enableRecs.isNotEmpty())
        for (rec in enableRecs) {
            assertTrue("Joyeuse stock SP master enable must be on", ModuleEnableCodec.decode(db.readPayload(rec)))
        }

        // 2) Inspector must discover the stock SP V2 snapshot on the SPEAKER tract.
        val ws = AcdbTunerInspector.inspectFiles(mapOf(name to baseline))
        val spk = ws.tracts[AcdbTractCategory.SPEAKER]
        assertNotNull("SPEAKER tract must be discovered", spk)
        val sp = spk!!.speakerProtection
        assertNotNull("SP V2 snapshot must be discovered on the SPEAKER tract", sp)
        assertFalse("Joyeuse ROM uses legacy QDSP6 SP V2, not AudioReach SPF", sp!!.isAudioReach)
        assertEquals("SP V2", sp.spVersionLabel)
        assertEquals("0x1025F", sp.moduleHexId)
        assertEquals("Snapshot must count exactly the SPEAKER-tract SP V2 records", spkRecs.size, sp.matchedRecordCount)
        assertTrue(sp.masterEnabled)
        assertTrue(sp.sampleRateHz in 8_000..384_000)

        // Feature flags and thermal values must originate from a real stock record in this tract.
        val featureKeys = spkRecs
            .filter { it.paramId == AcdbKeyCatalog.LEGACY_PID_SP_STATIC_CFG }
            .map {
                val cfg = SpV2StaticConfigCodec.decode(db.readPayload(it))
                featureKey(cfg.hpfEnabled, cfg.thermalEnabled, cfg.excursionEnabled, cfg.acmEnabled)
            }
            .toSet()
        assertTrue(featureKeys.isNotEmpty())
        val snapFeatureKey = featureKey(
            sp.hpfFeatureEnabled,
            sp.thermalFeatureEnabled,
            sp.excursionFeatureEnabled,
            sp.acmFeatureEnabled,
        )
        assertTrue(
            "Snapshot feature flags must match a stock static-cfg record, got $snapFeatureKey in $featureKeys",
            snapFeatureKey in featureKeys,
        )

        val thRecsSpk = spkRecs.filter { it.paramId == AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG }
        assertTrue(thRecsSpk.isNotEmpty())
        val stockTmaxSet = thRecsSpk.map { SpV2ThermalConfigCodec.decode(db.readPayload(it)).tMaxCelsius }.toSet()
        val stockCapSet = thRecsSpk.map { SpV2ThermalConfigCodec.decode(db.readPayload(it)).tMaxHardCapCelsius }.toSet()
        assertNotNull("Thermal model must be discovered", sp.stockTmaxCelsius)
        assertTrue(
            "Snapshot Tmax must match a stock thermal record: ${sp.stockTmaxCelsius} in $stockTmaxSet",
            stockTmaxSet.any { abs(it - sp.stockTmaxCelsius!!) < 1e-6 },
        )
        assertNotNull(sp.stockTmaxHardCapCelsius)
        assertTrue(
            "Snapshot hard cap must match a stock thermal record: ${sp.stockTmaxHardCapCelsius} in $stockCapSet",
            stockCapSet.any { abs(it - sp.stockTmaxHardCapCelsius!!) < 1e-6 },
        )

        val srSet = spkRecs.map { it.sampleRateHz.takeIf { sr -> sr in 8_000..384_000 } ?: 48_000 }.toSet()
        assertTrue("Snapshot sample rate ${sp.sampleRateHz} must exist in the tract: $srSet", sp.sampleRateHz in srSet)

        // HANDSET_VOICE tract carries its own SP V2 group (device 101) and must snapshot separately.
        if (hvRecs.isNotEmpty()) {
            val hv = ws.tracts[AcdbTractCategory.HANDSET_VOICE]?.speakerProtection
            assertNotNull("HANDSET_VOICE tract must discover its own SP V2 snapshot", hv)
            assertEquals(hvRecs.size, hv!!.matchedRecordCount)
        }
    }

    @Test
    fun joyeuseSpeakerAcdb_spTmaxPatchEndToEnd() {
        val fixture = findLegacySpeakerProtectionFixture() ?: return
        val (file, stockBytes) = fixture
        val name = file.name
        val baseline = identityRebuiltStock(stockBytes, name)
        val db = parseLegacyDb(baseline, name)
        val thRecsSpk = db.parameters.count {
            it.tractCategory == AcdbTractCategory.SPEAKER &&
                it.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX &&
                it.paramId == AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG
        }
        assertTrue("Fixture must carry SPEAKER-tract thermal cfg records", thRecsSpk > 0)

        // Joyeuse stock Tmax is 120 °C on every record, so pick a target that differs from all of them.
        val stockTmaxValues = db.parameters
            .filter {
                it.tractCategory == AcdbTractCategory.SPEAKER &&
                    it.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX &&
                    it.paramId == AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG
            }
            .map { SpV2ThermalConfigCodec.decode(db.readPayload(it)).tMaxCelsius }
            .toSet()
        assertTrue(stockTmaxValues.isNotEmpty())
        val targetTmaxC = (stockTmaxValues.max() + 10.0).coerceIn(40.0, 260.0)
        assertFalse("Target must differ from every stock Tmax value", targetTmaxC in stockTmaxValues)
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.SPEAKER,
            spTmaxCelsius = targetTmaxC,
        )
        assertTrue(draft.hasSpeakerProtEdits)
        val recipe = AcdbTunerRecipeCodec.toRecipe(
            AcdbTunerDraftBundle(
                recipeName = "Joyeuse SP Tmax",
                tracts = mapOf(AcdbTractCategory.SPEAKER to draft),
            ),
        )
        assertEquals("SP draft must emit exactly one recipe op", 1, recipe.operations.size)
        assertEquals(setOf(AcdbTractCategory.SPEAKER), recipe.operations.single().target.tractCategories)

        val applied = AcdbRecipeEngine.applyToBytes(baseline, recipe, name)
        assertTrue("Expected Applied outcome, got $applied", applied is AcdbRecipeApplyOutcome.Applied)
        val patchedBytes = (applied as AcdbRecipeApplyOutcome.Applied).patchedBytes
        assertFalse("Patched bytes must differ from baseline", patchedBytes.contentEquals(baseline))
        val verify = AcdbPureKotlinVerifier.verifyBytes(patchedBytes, name)
        assertTrue("Patched Legacy ACDB must pass pure-Kotlin verifier: $verify", verify.ok)

        val dbAfter = parseLegacyDb(patchedBytes, name)
        // Payload reads are offset-based, and the rebuilder may relocate rows after edits, so pair
        // records by logical order (with identity guards) instead of reading cross-database.
        assertEquals("Patched file must preserve record count/order", db.parameters.size, dbAfter.parameters.size)
        var changed = 0
        for ((idx, rec) in dbAfter.parameters.withIndex()) {
            val stockRec = db.parameters[idx]
            assertEquals(stockRec.deviceId, rec.deviceId)
            assertEquals(stockRec.moduleId, rec.moduleId)
            assertEquals(stockRec.paramId, rec.paramId)
            assertEquals(stockRec.tractCategory, rec.tractCategory)
            val afterPayload = dbAfter.readPayload(rec)
            val stockPayload = db.readPayload(stockRec)
            if (stockPayload.contentEquals(afterPayload)) continue
            assertEquals(
                "Only SPEAKER-tract thermal cfg may change, got MID=0x${rec.moduleId.toString(16)} PID=0x${rec.paramId.toString(16)}",
                AcdbTractCategory.SPEAKER,
                rec.tractCategory,
            )
            assertEquals(AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG, rec.paramId)
            // Expected bytes: Q6(target) at OFF_TMAX_CH0/OFF_TMAX_CH1; hard cap bumps only when below target.
            val stockCfg = SpV2ThermalConfigCodec.decode(stockPayload)
            val expected = stockPayload.clone()
            val buf = ByteBuffer.wrap(expected).order(ByteOrder.LITTLE_ENDIAN)
            val q6Target = (targetTmaxC * 64.0).roundToInt()
            buf.putInt(SpV2ThermalConfig.OFF_TMAX_CH0, q6Target)
            buf.putInt(SpV2ThermalConfig.OFF_TMAX_CH1, q6Target)
            if (targetTmaxC > stockCfg.tMaxHardCapCelsius) {
                buf.putInt(SpV2ThermalConfig.OFF_TMAX_HARD_CAP, (min(300.0, targetTmaxC + 20.0) * 64.0).roundToInt())
            }
            assertArrayEquals(expected, afterPayload)
            changed++
        }
        assertEquals("Every SPEAKER-tract thermal record must be patched", thRecsSpk, changed)

        // Re-inspect the patched file: snapshot must report the new Tmax ceiling.
        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(name to patchedBytes))
        val spAfter = wsAfter.tracts[AcdbTractCategory.SPEAKER]!!.speakerProtection
        assertNotNull(spAfter)
        assertEquals(targetTmaxC, spAfter!!.stockTmaxCelsius!!, 0.01)
    }

    @Test
    fun joyeuseSpeakerAcdb_spMasterOffPatchAndNegativeGuards() {
        val fixture = findLegacySpeakerProtectionFixture() ?: return
        val (file, stockBytes) = fixture
        val name = file.name
        val baseline = identityRebuiltStock(stockBytes, name)
        val db = parseLegacyDb(baseline, name)
        val enableRecsSpk = db.parameters.filter {
            it.tractCategory == AcdbTractCategory.SPEAKER &&
                it.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX &&
                it.paramId == AcdbKeyCatalog.LEGACY_PID_SP_ENABLE
        }
        assertTrue("Fixture must carry SPEAKER-tract SP enable records", enableRecsSpk.isNotEmpty())

        // 1) Master-off patch: every SPEAKER-tract enable record becomes 00 00 00 00.
        val draft = AcdbTractTunerDraft(
            tract = AcdbTractCategory.SPEAKER,
            spMasterEnabledOverride = false,
        )
        val recipe = AcdbTunerRecipeCodec.toRecipe(
            AcdbTunerDraftBundle(
                recipeName = "Joyeuse SP Master Off",
                tracts = mapOf(AcdbTractCategory.SPEAKER to draft),
            ),
        )
        val applied = AcdbRecipeEngine.applyToBytes(baseline, recipe, name)
        assertTrue("Expected Applied outcome, got $applied", applied is AcdbRecipeApplyOutcome.Applied)
        val patchedBytes = (applied as AcdbRecipeApplyOutcome.Applied).patchedBytes
        val verify = AcdbPureKotlinVerifier.verifyBytes(patchedBytes, name)
        assertTrue("Patched Legacy ACDB must pass pure-Kotlin verifier: $verify", verify.ok)

        val dbAfter = parseLegacyDb(patchedBytes, name)
        assertEquals("Patched file must preserve record count/order", db.parameters.size, dbAfter.parameters.size)
        var offChanged = 0
        for ((idx, rec) in dbAfter.parameters.withIndex()) {
            val stockRec = db.parameters[idx]
            assertEquals(stockRec.deviceId, rec.deviceId)
            assertEquals(stockRec.moduleId, rec.moduleId)
            assertEquals(stockRec.paramId, rec.paramId)
            assertEquals(stockRec.tractCategory, rec.tractCategory)
            val afterPayload = dbAfter.readPayload(rec)
            val stockPayload = db.readPayload(stockRec)
            if (stockPayload.contentEquals(afterPayload)) continue
            assertEquals(
                "Only SPEAKER-tract SP enable records may change, got MID=0x${rec.moduleId.toString(16)} PID=0x${rec.paramId.toString(16)}",
                AcdbTractCategory.SPEAKER,
                rec.tractCategory,
            )
            assertEquals(AcdbKeyCatalog.LEGACY_PID_SP_ENABLE, rec.paramId)
            assertEquals("Joyeuse stock SP enable payload is 4 bytes", 4, afterPayload.size)
            assertArrayEquals(byteArrayOf(0, 0, 0, 0), afterPayload)
            offChanged++
        }
        assertEquals("Every SPEAKER-tract SP enable record must be disabled", enableRecsSpk.size, offChanged)

        val wsAfter = AcdbTunerInspector.inspectFiles(mapOf(name to patchedBytes))
        val spAfter = wsAfter.tracts[AcdbTractCategory.SPEAKER]!!.speakerProtection
        assertNotNull(spAfter)
        assertFalse("Re-inspected snapshot must report master protection disabled", spAfter!!.masterEnabled)

        // 2) Negative guard: AudioReach-only fields must not touch any legacy SP record.
        val arOnlyRecipe = AcdbPatchRecipe(
            name = "AudioReach-only SP op",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "ar_sp_only",
                    label = "Speaker power ceiling",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.SpeakerProtectionTune(maxPowerWatts = 5.0),
                ),
            ),
        )
        val appliedArOnly = AcdbRecipeEngine.applyToBytes(baseline, arOnlyRecipe, name)
        if (appliedArOnly is AcdbRecipeApplyOutcome.Applied) {
            val dbArOnly = parseLegacyDb(appliedArOnly.patchedBytes, name)
            assertEquals(db.parameters.size, dbArOnly.parameters.size)
            for ((idx, rec) in dbArOnly.parameters.withIndex()) {
                if (rec.moduleId != AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX) continue
                assertArrayEquals(
                    "AR-only SP op must not patch legacy SP records",
                    db.readPayload(db.parameters[idx]),
                    dbArOnly.readPayload(rec),
                )
            }
        }

        // 3) Negative guard: an HPF-only op must not touch thermal or enable records anywhere.
        val hpfRecipe = AcdbPatchRecipe(
            name = "HPF-only SP op",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "sp_hpf_only",
                    label = "Speaker protection HPF",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.SpeakerProtectionTune(hpfOrder = 2, hpfCutoffHz = 100.0),
                ),
            ),
        )
        val appliedHpf = AcdbRecipeEngine.applyToBytes(baseline, hpfRecipe, name)
        if (appliedHpf is AcdbRecipeApplyOutcome.Applied) {
            val dbHpf = parseLegacyDb(appliedHpf.patchedBytes, name)
            val hpfRecsSpk = db.parameters.count {
                it.tractCategory == AcdbTractCategory.SPEAKER &&
                    it.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX &&
                    it.paramId == AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG
            }
            var hpfChanged = 0
            assertEquals(db.parameters.size, dbHpf.parameters.size)
            for ((idx, rec) in dbHpf.parameters.withIndex()) {
                val afterPayload = dbHpf.readPayload(rec)
                val stockPayload = db.readPayload(db.parameters[idx])
                if (stockPayload.contentEquals(afterPayload)) continue
                assertEquals(
                    "HPF-only op may only touch SPEAKER-tract HPF/static-cfg records",
                    AcdbTractCategory.SPEAKER,
                    rec.tractCategory,
                )
                assertTrue(
                    "HPF-only op leaked into PID=0x${rec.paramId.toString(16)}",
                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG ||
                        rec.paramId == AcdbKeyCatalog.LEGACY_PID_SP_STATIC_CFG,
                )
                if (rec.paramId == AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG) {
                    assertEquals(SpV2HpfConfig.BYTE_SIZE, afterPayload.size)
                    hpfChanged++
                }
            }
            assertEquals("Every SPEAKER-tract HPF record must be rewritten", hpfRecsSpk, hpfChanged)
            // Thermal and enable records must be byte-identical everywhere.
            for ((idx, rec) in dbHpf.parameters.withIndex()) {
                if (rec.paramId != AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG &&
                    rec.paramId != AcdbKeyCatalog.LEGACY_PID_SP_ENABLE
                ) {
                    continue
                }
                assertArrayEquals(
                    "HPF-only op must not patch thermal/enable records",
                    db.readPayload(db.parameters[idx]),
                    dbHpf.readPayload(rec),
                )
            }
        }
    }
}