package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.DecodedAcdbParam
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind
import com.nlsound.core.audio.acdb.tuner.AcdbTunerInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Stage 5.8 — Xiaomi legacy `MMISOUND_SPK_FX` (MID `0x1000A100`) speaker-FX wrapper:
 * enable-parameter codec discovery with known OEM names, LUT-safe disable recipe (zeroing
 * the enable payloads through the shared CoW path without touching SP V2 speaker-protection
 * records), and friendly-tuner card visibility scoped to tracts that actually carry the
 * module (the card must not render on tracts without `0x1000A100` records).
 */
class AcdbStage58MmisoundDisableJoyeuseTest {

    private val joyeuseAcdbDir = File("C:/Users/User/Desktop/acdb_pull")

    /** Stock Joyeuse `Speaker_cal.acdb` pull that carries MMISOUND enable records. */
    private fun findMmisoundFixture(): Pair<File, ByteArray>? {
        val f = File(joyeuseAcdbDir, "IDP_WCD937X_Speaker_cal.acdb")
        if (!f.isFile) return null
        val bytes = f.readBytes()
        val db = parseLegacyDb(bytes, f.name)
        val has = db.parameters.any {
            it.moduleId == AcdbKeyCatalog.LEGACY_MID_MMISOUND_SPK_FX &&
                (it.paramId == AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_MAIN_ENABLE ||
                    it.paramId == AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_CFG1_ENABLE)
        }
        return if (has) f to bytes else null
    }

    private fun parseLegacyDb(bytes: ByteArray, name: String): LegacyQcmsnddbDatabase {
        val parsed = AcdbContainerParser.parse(bytes, name)
        val container = parsed as AcdbParseResult.Success
        val legacy = container.container as ParsedAcdbContainer.LegacyQcmsnddb
        return legacy.db
    }

    private fun mmisoundEnableRecords(db: LegacyQcmsnddbDatabase) = db.parameters.filter {
        it.moduleId == AcdbKeyCatalog.LEGACY_MID_MMISOUND_SPK_FX &&
            (it.paramId == AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_MAIN_ENABLE ||
                it.paramId == AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_CFG1_ENABLE)
    }

    private fun spEnablePayloads(db: LegacyQcmsnddbDatabase): List<List<Byte>> = db.parameters
        .filter {
            it.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX &&
                it.paramId == AcdbKeyCatalog.LEGACY_PID_SP_ENABLE
        }
        .sortedBy { it.deviceId }
        .map { db.readPayload(it).toList() }

    @Test
    fun joyeuseSpeakerStockCarriesEnabledMmisoundEnablesWithKnownNames() {
        val fixture = findMmisoundFixture() ?: return
        val db = parseLegacyDb(fixture.second, fixture.first.name)
        val recs = mmisoundEnableRecords(db)
        assertTrue("Fixture must carry MMISOUND enable records", recs.isNotEmpty())
        assertEquals(
            "XIAOMI_MISOUND",
            AcdbKeyCatalog.resolveLegacyModuleName(AcdbKeyCatalog.LEGACY_MID_MMISOUND_SPK_FX),
        )
        assertEquals(
            "MMISOUND_PARAM_SPK_MAIN_ENABLE",
            AcdbKeyCatalog.resolveLegacyParamName(AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_MAIN_ENABLE),
        )
        assertEquals(
            "MMISOUND_PARAM_SPK_CFG1_ENABLE",
            AcdbKeyCatalog.resolveLegacyParamName(AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_CFG1_ENABLE),
        )
        var enabledCount = 0
        for (rec in recs) {
            val decoded = AcdbCodecRegistry.decodeLegacy(rec, db.readPayload(rec))
            assertTrue("MMISOUND enables must decode as ModuleEnable", decoded is DecodedAcdbParam.ModuleEnable)
            if ((decoded as DecodedAcdbParam.ModuleEnable).enabled) enabledCount++
        }
        assertTrue("Joyeuse stock must ship MMISOUND enabled on the music path", enabledCount > 0)
    }

    @Test
    fun disableRecipeZeroesMmisoundEnablesWithoutTouchingSpeakerProtection() {
        val fixture = findMmisoundFixture() ?: return
        val (file, stockBytes) = fixture
        val baseline = AcdbContainerRebuilder.rebuild(stockBytes, emptyList()).bytes
        val db = parseLegacyDb(baseline, file.name)
        val spBefore = spEnablePayloads(db)
        assertTrue("Fixture must carry SP V2 enables for the isolation guard", spBefore.isNotEmpty())

        val recipe = AcdbPatchRecipe(
            name = "MMISOUND SPK FX Disable",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "mmisound_off",
                    label = "Speaker: MMISOUND SPK FX (OFF)",
                    enabled = true,
                    target = AcdbTargetSelector(
                        tractCategories = setOf(AcdbTractCategory.SPEAKER),
                        moduleIds = setOf(AcdbKeyCatalog.LEGACY_MID_MMISOUND_SPK_FX),
                    ),
                    operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = false),
                ),
            ),
        )
        val applied = AcdbRecipeEngine.applyToBytes(
            stockBytes = baseline,
            recipe = recipe,
            sourcePath = file.absolutePath,
        ) as AcdbRecipeApplyOutcome.Applied
        assertTrue(applied.modified)

        val patchedDb = parseLegacyDb(applied.patchedBytes, file.name)
        val patchedRecs = mmisoundEnableRecords(patchedDb)
        assertEquals(mmisoundEnableRecords(db).size, patchedRecs.size)
        for (rec in patchedRecs) {
            val decoded = AcdbCodecRegistry.decodeLegacy(rec, patchedDb.readPayload(rec))
            assertTrue(decoded is DecodedAcdbParam.ModuleEnable)
            assertFalse(
                "MMISOUND enable must be zeroed on dev=${rec.deviceId}",
                (decoded as DecodedAcdbParam.ModuleEnable).enabled,
            )
        }
        assertEquals(
            "SP V2 protection enables must stay byte-identical",
            spBefore,
            spEnablePayloads(patchedDb),
        )
    }

    @Test
    fun tunerCardVisibleOnlyForTractsCarryingTheModule() {
        val fixture = findMmisoundFixture() ?: return
        val workspace = AcdbTunerInspector.inspectFiles(
            stockFiles = mapOf("IDP_WCD937X_Speaker_cal.acdb" to fixture.second),
        )
        val speaker = requireNotNull(workspace.tracts[AcdbTractCategory.SPEAKER]) {
            "Expected Legacy SPEAKER tract snapshot"
        }
        val mmis = speaker.speakerFxModules
            .firstOrNull { it.moduleId == AcdbKeyCatalog.LEGACY_MID_MMISOUND_SPK_FX }
        assertNotNull("SPEAKER tract must expose the MMISOUND card on stock Joyeuse", mmis)
        assertEquals(AcdbSpecialModuleKind.MMISOUND_SPK_FX, mmis!!.kind)
        assertTrue("Stock Joyeuse MMISOUND starts enabled", mmis.enabled)
        val headphones = workspace.tracts[AcdbTractCategory.HEADPHONES]
        assertTrue(
            "HEADPHONES tract must not render the MMISOUND card",
            headphones?.speakerFxModules?.none { it.moduleId == AcdbKeyCatalog.LEGACY_MID_MMISOUND_SPK_FX } ?: true,
        )
    }
}