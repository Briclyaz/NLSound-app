package com.daxtune.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull

/** Regression coverage for the pre-3.3 DAX3 layout where the IEQ selection is a
 *  single profile-level <include preset="ieq_x"/> sibling of <data>, and
 *  ieq-enable / ieq-amount are profile-level parameters rather than endpoint ones. */
class ProfileIeqReferenceTest {
    private val adapter = LosslessDax3XmlAdapter()

    private val legacy = """<device_data>
  <format_version major="3" minor="2" maintenance="1"/>
  <profile id="0" name="Dynamic"><data>
    <ieq-enable value="true"/><ieq-amount value="6"/>
    <endpoint_type id="speaker"><virtualizer value="1"/></endpoint_type>
  </data><include preset="ieq_balanced"/></profile>
  <preset type="ieq" id="ieq_detailed"><data><ieq-bands><band_ieq frequency="47" target="150"/></ieq-bands></data></preset>
  <preset type="ieq" id="ieq_balanced"><data><ieq-bands><band_ieq frequency="47" target="125"/></ieq-bands></data></preset>
  <preset type="ieq" id="ieq_warm"><data><ieq-bands><band_ieq frequency="47" target="100"/></ieq-bands></data></preset>
</device_data>""".trimIndent()

    private val modern = """<device_data>
  <format_version major="3" minor="5" maintenance="0"/>
  <profile id="0" name="Dynamic"><data>
    <endpoint_type id="speaker"><include ieq_preset="2"/><ieq-enable value="true"/></endpoint_type>
  </data></profile>
  <preset type="ieq" id="1"><data><ieq-bands><band_ieq frequency="47" target="150"/></ieq-bands></data></preset>
  <preset type="ieq" id="2"><data><ieq-bands><band_ieq frequency="47" target="125"/></ieq-bands></data></preset>
</device_data>""".trimIndent()

    @Test
    fun `profile-level IEQ include resolves selection and profile enable params`() {
        val doc = adapter.parse(legacy)
        assertEquals(setOf(1, 2, 3), doc.ieqPresets.map { it.id }.toSet())
        val p = doc.profiles.single()
        assertEquals(2, p.selectedIeqPresetId)
        assertNull(p.endpoints.getValue("speaker").selectedIeqPresetId)
        assertEquals(true, p.getBool("ieq-enable"))
        assertEquals(6, p.getInt("ieq-amount"))
    }

    @Test
    fun `band edit plus profile IEQ switch round-trips with exactly two entries`() {
        val before = adapter.parse(legacy)
        val patch = SemanticPatch(name = "t", entries = listOf(
            PatchEntry(PatchTargetType.IEQ_BAND, "2", "0", "target", "96", "125"),
            PatchEntry(PatchTargetType.PROFILE_IEQ_REF, "0", "", "ieq_preset", "3", "2")
        ))
        val out = adapter.applyPatchLossless(legacy, patch)
        assertTrue(out.contains("<band_ieq frequency=\"47\" target=\"96\""))
        assertTrue(out.contains("preset=\"ieq_warm\""))
        assertTrue(!out.contains("preset=\"ieq_balanced\""))
        val after = adapter.parse(out)
        assertEquals(3, after.profiles.single().selectedIeqPresetId)
        assertEquals(96, after.ieqPresets.single { it.id == 2 }.bands.single().gainRaw)
        assertEquals(patch.entries, SemanticPatch.diff(before, after).entries)
        val restored = adapter.parse(adapter.applyPatchLossless(out, SemanticPatch.diff(after, before)))
        assertEquals(before, restored)
    }

    @Test
    fun `modern endpoint-level XML has no profile-level selection`() {
        val doc = adapter.parse(modern)
        assertNull(doc.profiles.single().selectedIeqPresetId)
        assertEquals(2, doc.profiles.single().endpoints.getValue("speaker").selectedIeqPresetId)
    }
}
