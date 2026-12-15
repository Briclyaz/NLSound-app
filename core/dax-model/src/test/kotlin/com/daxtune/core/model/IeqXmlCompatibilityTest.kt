package com.daxtune.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IeqXmlCompatibilityTest {
    private val adapter = LosslessDax3XmlAdapter()

    private fun preset(id: String, target: Int, name: String = ""): String = """
        <preset type="ieq" id="$id"${if (name.isEmpty()) "" else " name=\"$name\""}>
          <data><ieq-bands><band_ieq frequency="47" target="$target"/></ieq-bands></data>
        </preset>
    """.trimIndent()

    private fun xml(presets: String, ref: String, version: String = "3"): String = """
        <device_data>
          <format_version major="3" minor="$version" maintenance="0"/>
          <profile id="2" name="Music"><data>
            <endpoint_type id="speaker">
              <include preset="vendor_before"/>
              <include $ref vendor="keep"/>
              <include preset="vendor_after"/>
              <ieq-enable value="false"/><ieq-amount value="5"/>
            </endpoint_type>
            <endpoint_type id="other"><include preset="vendor_other"/></endpoint_type>
          </data></profile>
          $presets
          <preset type="geq" id="2"><data><graphic-equalizer-bands>
            <band_geq frequency="47" gain="80"/>
          </graphic-equalizer-bands></data></preset>
        </device_data>
    """.trimIndent()

    private val named = xml(
        preset("ieq_balanced", 125) + preset("ieq_detailed", 150) + preset("ieq_warm", 100),
        "preset=\"ieq_balanced\""
    )
    private val numeric = xml(
        preset("1", 150, "detailed") + preset("2", 125, "balanced") + preset("3", 100, "warm"),
        "ieq_preset=\"2\"", version = "5"
    )

    @Test
    fun `named and numeric presets match by identity even before declarations and with IEQ off`() {
        val old = adapter.parse(named)
        val modern = adapter.parse(numeric)
        assertEquals(listOf(2, 1, 3), old.ieqPresets.map { it.id })
        assertEquals(modern.ieqPresets, old.ieqPresets.sortedBy { it.id })
        assertEquals(modern.profiles, old.profiles)
        val endpoints = old.profiles.single().endpoints
        assertEquals(2, endpoints.getValue("speaker").selectedIeqPresetId)
        assertEquals(5, endpoints.getValue("speaker").getInt("ieq-amount"))
        assertEquals(null, endpoints.getValue("other").selectedIeqPresetId)
        assertTrue(SemanticPatch.diff(old, modern).entries.isEmpty())
    }

    @Test
    fun `edits transfer in both directions using the destination IDs and reference attribute`() {
        for (raw in listOf(named, numeric)) {
            val before = adapter.parse(raw)
            val changedXml = raw.replace("target=\"125\"", "target=\"96\"")
                .replace("preset=\"ieq_balanced\"", "preset=\"ieq_warm\"")
                .replace("ieq_preset=\"2\"", "ieq_preset=\"3\"")
            val patch = SemanticPatch.diff(before, adapter.parse(changedXml))
            assertEquals(2, patch.entries.size)
            for (destination in listOf(named, numeric)) {
                val result = adapter.applyPatchLossless(destination, SemanticPatch.fromJson(patch.toJson()))
                val after = adapter.parse(result)
                assertEquals(96, after.ieqPresets.single { it.id == 2 }.bands.single().gainRaw)
                assertEquals(3, after.profiles.single().endpoints.getValue("speaker").selectedIeqPresetId)
                assertEquals(80, after.geqPresets.single().bands.single().gainRaw)
                assertEquals(patch.entries, SemanticPatch.diff(adapter.parse(destination), after).entries)
                assertTrue(result.contains("preset=\"vendor_before\""))
                assertTrue(result.contains("preset=\"vendor_after\""))
                assertTrue(result.contains("vendor=\"keep\""))
                if (destination == named) {
                    assertTrue(result.contains("id=\"ieq_balanced\""))
                    assertTrue(result.contains("preset=\"ieq_warm\""))
                    assertTrue(!result.contains("ieq_preset="))
                } else {
                    assertTrue(result.contains("ieq_preset=\"3\""))
                    assertTrue(!result.contains("ieq_warm"))
                }
            }
        }
    }

    @Test
    fun `mixed XML keeps explicit numeric IDs and stable distinct OEM IDs`() {
        val presets = listOf(preset("2", 50, "custom"), preset("ieq_balanced", 125), preset("ieq_studio", 60))
        val raw = xml(presets.joinToString(""), "preset=\"ieq_studio\"", version = "5")
        val doc = adapter.parse(raw)
        val ids = doc.ieqPresets.associate { it.name to it.id }
        assertEquals(2, ids["custom"])
        assertEquals(3, ids.values.distinct().size)
        assertEquals(ids.getValue("studio"), doc.profiles.single().endpoints.getValue("speaker").selectedIeqPresetId)
        val reordered = xml(presets.reversed().joinToString(""), "preset=\"ieq_balanced\"")
        assertEquals(ids, adapter.parse(reordered).ieqPresets.associate { it.name to it.id })
        val patch = SemanticPatch.diff(doc, adapter.parse(reordered))
        assertTrue(adapter.applyPatchLossless(raw, patch).contains("preset=\"ieq_balanced\""))
    }

    @Test
    fun `unrelated includes and nonexistent patch targets stay untouched`() {
        val patch = SemanticPatch(name = "Unresolved", entries = listOf(
            PatchEntry(PatchTargetType.PROFILE_ENDPOINT_IEQ_REF, "2", "speaker", "ieq_preset", "99"),
            PatchEntry(PatchTargetType.PROFILE_ENDPOINT_IEQ_REF, "2", "other", "ieq_preset", "1")
        ))
        val result = adapter.applyPatchLossless(named, patch)
        assertEquals(adapter.parse(named), adapter.parse(result))
        assertTrue(result.contains("preset=\"vendor_other\""))
        assertTrue(!result.contains("ieq_preset="))
    }
}
