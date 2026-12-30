package com.nlsound.core.root

import com.nlsound.core.audio.PropBinaryHit
import com.nlsound.core.audio.PropHookSource
import com.nlsound.core.audio.PropTruthEntry
import com.nlsound.core.audio.PropTruthReport
import com.nlsound.core.audio.PropVerdictKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OverridifyPropEngineTest {

    @Test
    fun `parseTsvOutput parses ELF and DEX 5-column records`() {
        val lines = sequenceOf(
            "ELF\tvendor.dolby.dap.param.tee\tDEFAULT_INT\t0\t/odm/lib64/soundfx/libswdap.so",
            "DEX\tro.audio.spatializer_enabled\tDEFAULT_BOOL\tfalse\t/system/framework/services.jar",
            "ELF\tro.oplus.audio.effect.type\tDEFAULT_STR\tnone\t/system/lib64/libaudioflinger.so",
            "ELF\tsys.oplus.mm.voice.record\tDYNAMIC_SETTER\t\t/system/lib64/libaudioflinger.so",
            "MALFORMED_LINE",
        )
        val parsed = OverridifyPropEngine.parseTsvOutput(lines)
        assertEquals(4, parsed.size)
        val tee = parsed.getValue("vendor.dolby.dap.param.tee").single()
        assertEquals(PropHookSource.ELF_NATIVE, tee.hookSource)
        assertEquals(PropVerdictKind.DEFAULT_INT, tee.verdict)
        assertEquals("0", tee.compiledDefault)
        assertEquals("libswdap.so", tee.binaryName)

        val spat = parsed.getValue("ro.audio.spatializer_enabled").single()
        assertEquals(PropHookSource.DEX_BYTECODE, spat.hookSource)
        assertEquals(PropVerdictKind.DEFAULT_BOOL, spat.verdict)
        assertEquals("false", spat.compiledDefault)
        assertTrue(spat.binaryPath.endsWith("services.jar"))
    }

    @Test
    fun `parseTsvOutput preserves empty string DEFAULT_STR`() {
        val lines = sequenceOf(
            "ELF\tpersist.bluetooth.disableabsvol\tDEFAULT_STR\t\t/system/lib64/libbluetooth_jni.so",
        )
        val parsed = OverridifyPropEngine.parseTsvOutput(lines)
        val hit = parsed.getValue("persist.bluetooth.disableabsvol").single()
        assertEquals(PropVerdictKind.DEFAULT_STR, hit.verdict)
        assertEquals("", hit.compiledDefault)
    }

    @Test
    fun `parseTsvOutput and effectiveCurrentValue support DEFAULT_FLOAT`() {
        val lines = sequenceOf(
            "DEX\tpersist.audio.spatializer.gain\tDEFAULT_FLOAT\t0.75\t/system/framework/services.jar",
        )
        val parsed = OverridifyPropEngine.parseTsvOutput(lines)
        val hit = parsed.getValue("persist.audio.spatializer.gain").single()
        assertEquals(PropHookSource.DEX_BYTECODE, hit.hookSource)
        assertEquals(PropVerdictKind.DEFAULT_FLOAT, hit.verdict)
        assertEquals("0.75", hit.compiledDefault)

        val entry = PropTruthEntry(
            key = "persist.audio.spatializer.gain",
            isAlive = true,
            hits = listOf(hit),
            primaryVerdict = PropVerdictKind.DEFAULT_FLOAT,
            compiledDefault = "0.75",
        )
        assertEquals("0.75", entry.effectiveCurrentValue())
    }

    @Test
    fun `parseProgressLine parses native PROG lines and ignores malformed`() {
        val xso = OverridifyPropEngine.parseProgressLine("PROG\tXSO\t120\t4000")
        assertEquals("XSO", xso?.phase)
        assertEquals(120, xso?.done)
        assertEquals(4000, xso?.total)

        val elf = OverridifyPropEngine.parseProgressLine("PROG\tELF\t4500\t4000")
        assertEquals("ELF", elf?.phase)
        assertEquals(4000, elf?.done)
        assertEquals(4000, elf?.total)

        val dex = OverridifyPropEngine.parseProgressLine("PROG\tDEX\t50\t280")
        assertEquals("DEX", dex?.phase)
        assertEquals(50, dex?.done)

        assertEquals(null, OverridifyPropEngine.parseProgressLine("NOT_PROG\tELF\t1\t2"))
        assertEquals(null, OverridifyPropEngine.parseProgressLine("PROG\tELF\t1\t0"))
        assertEquals(null, OverridifyPropEngine.parseProgressLine("PROG\tELF\tbad\t10"))
    }

    @Test
    fun `parseRcFiles extracts triggers and setprop sources`() {
        val tmp = File.createTempFile("test_init", ".rc")
        try {
            tmp.writeText(
                """
                # comment
                on property:vendor.audio.test=1
                    setprop persist.vendor.audio.flag true
                on boot
                    wait_for_prop ro.vendor.dolby.ready 1
                    start svc_${'$'}{ro.vendor.audio.sku}
                """.trimIndent(),
            )
            val res = PropOriginResolver.parseRcFiles(listOf(tmp.absolutePath))
            assertTrue(res.aliveTriggers.containsKey("vendor.audio.test"))
            assertTrue(res.aliveTriggers.containsKey("ro.vendor.dolby.ready"))
            assertTrue(res.aliveTriggers.containsKey("ro.vendor.audio.sku"))
            assertEquals(tmp.absolutePath, res.setpropSources["persist.vendor.audio.flag"])
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `projectDolbyProperties filters video props and preserves compiled default`() {
        val truth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "vendor.dolby.dap.param.tee" to PropTruthEntry(
                    key = "vendor.dolby.dap.param.tee",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_INT,
                    compiledDefault = "0",
                    hits = listOf(
                        PropBinaryHit("/odm/lib64/soundfx/libswdap.so", "libswdap.so", PropHookSource.ELF_NATIVE, PropVerdictKind.DEFAULT_INT, "0"),
                    ),
                ),
                "vendor.dolby_vision.enable" to PropTruthEntry(
                    key = "vendor.dolby_vision.enable",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "true",
                ),
            ),
        )
        val live = mapOf(
            "vendor.dolby.dap.param.tee" to "0",
            "ro.vendor.dolby.dax.support" to "1",
            "vendor.dolby_vision.enable" to "true",
        )
        val projected = OverridifyPropEngine.projectDolbyProperties(truth, live, emptyMap())
        val byName = projected.associateBy { it.name }

        assertFalse(byName.containsKey("vendor.dolby_vision.enable"))
        assertEquals(PropVerificationStatus.VERIFIED_CODE_REF, byName.getValue("vendor.dolby.dap.param.tee").status)
        assertEquals("0", byName.getValue("vendor.dolby.dap.param.tee").defaultValue)
        assertEquals(listOf("libswdap.so"), byName.getValue("vendor.dolby.dap.param.tee").verifiedBinaries)
        assertEquals(PropVerificationStatus.UNVERIFIED_PLACEBO, byName.getValue("ro.vendor.dolby.dax.support").status)
    }

    @Test
    fun `computeCacheKey invalidates on apex and external module changes but ignores nlsound_engine`() {
        val tmpRoot = File.createTempFile("overridify_cache_test", "").apply {
            delete()
            mkdirs()
        }
        try {
            val servicesJar = File(tmpRoot, "services.jar").apply { writeText("jar") }
            val apexRoot = File(tmpRoot, "apex").apply { mkdirs() }
            val modulesRoot = File(tmpRoot, "modules").apply { mkdirs() }

            val keyBase = OverridifyPropEngine.computeCacheKey("fp", "v1", servicesJar, apexRoot, modulesRoot)

            // Updating nlsound_engine must NOT invalidate cache
            val selfMod = File(modulesRoot, RootPaths.COMPANION_MODULE_ID).apply {
                mkdirs()
                File(this, "module.prop").writeText("id=nlsound_engine")
                File(this, "vendor/lib64").mkdirs()
            }
            assertTrue(selfMod.isDirectory)
            val keyAfterSelf = OverridifyPropEngine.computeCacheKey("fp", "v1", servicesJar, apexRoot, modulesRoot)
            assertEquals(keyBase, keyAfterSelf)

            // Adding a versioned APEX dir MUST invalidate cache
            File(apexRoot, "com.android.btservices@350090000").mkdirs()
            val keyAfterApex = OverridifyPropEngine.computeCacheKey("fp", "v1", servicesJar, apexRoot, modulesRoot)
            assertFalse(keyBase == keyAfterApex)

            // Adding an external module with vendor/lib64 MUST invalidate cache
            File(modulesRoot, "third_party_audio").apply {
                mkdirs()
                File(this, "module.prop").writeText("id=third_party_audio")
                File(this, "vendor/lib64").mkdirs()
            }
            val keyAfterExtMod = OverridifyPropEngine.computeCacheKey("fp", "v1", servicesJar, apexRoot, modulesRoot)
            assertFalse(keyAfterApex == keyAfterExtMod)
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
