package com.nlsound.core.root

import com.nlsound.core.audio.PropBinaryHit
import com.nlsound.core.audio.PropHookSource
import com.nlsound.core.audio.PropTruthEntry
import com.nlsound.core.audio.PropTruthReport
import com.nlsound.core.audio.PropValueOrigin
import com.nlsound.core.audio.PropVerdictKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class PropPrivacyFilterTest {

    @Test
    fun `isSensitivePropKey strips identifiers telephony network and secrets`() {
        val sensitive = listOf(
            "ro.serialno",
            "ro.boot.serialno",
            "ro.ril.oem.sno",
            "ril.imei.0",
            "persist.radio.imei",
            "gsm.operator.alpha",
            "gsm.sim.operator.numeric",
            "ro.boot.wifimacaddr",
            "persist.vendor.bt.addr",
            "persist.sys.timezone",
            "persist.sys.device_name",
            "persist.bluetooth.name",
            "net.hostname",
            "net.dns1",
            "dhcp.wlan0.ipaddress",
            "ro.boot.pcba_number",
            "vendor.drm.widevine.keybox",
            "ro.vendor.factory.sn",
            "persist.sys.auth.token",
        )
        for (key in sensitive) {
            assertTrue("Expected sensitive key to be filtered: $key", PropPrivacyFilter.isSensitivePropKey(key))
        }
    }

    @Test
    fun `isSensitivePropKey preserves audio and system tuning properties`() {
        val safe = listOf(
            "persist.vendor.audio.ras.enabled",
            "ro.config.media_vol_steps",
            "vendor.audio.feature.hifi_audio.enable",
            "persist.audio.fluence.speaker",
            "ro.vendor.audio.sdk.fluencetype",
            "vendor.dolby.dap.param.tee",
            "af.resampler.quality",
            "ro.build.fingerprint",
            "ro.soc.model",
        )
        for (key in safe) {
            assertFalse("Expected audio/system key to be kept: $key", PropPrivacyFilter.isSensitivePropKey(key))
        }
    }

    @Test
    fun `filterGetpropOutput excludes sensitive lines and counts redactions`() {
        val raw = """
            [ro.serialno]: [ABC123456789]
            [gsm.operator.alpha]: [MyCarrier]
            [persist.vendor.audio.ras.enabled]: [true]
            [ro.config.media_vol_steps]: [30]
            [persist.sys.device_name]: [Alex Phone]
        """.trimIndent()

        val sanitized = PropPrivacyFilter.filterGetpropOutput(raw)
        assertTrue(sanitized.contains("excluded 3 sensitive properties"))
        assertTrue(sanitized.contains("[persist.vendor.audio.ras.enabled]: [true]"))
        assertTrue(sanitized.contains("[ro.config.media_vol_steps]: [30]"))
        assertFalse(sanitized.contains("ABC123456789"))
        assertFalse(sanitized.contains("MyCarrier"))
        assertFalse(sanitized.contains("Alex Phone"))
    }

    @Test
    fun `formatOverridifyTsv omits sensitive keys and exports audio truth rows`() {
        val safeEntry = PropTruthEntry(
            key = "persist.vendor.audio.ras.enabled",
            isAlive = true,
            primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
            compiledDefault = "false",
            liveValue = "true",
            valueOrigin = PropValueOrigin.BUILD_PROP,
            originDetail = "/vendor/build.prop",
            hits = listOf(
                PropBinaryHit(
                    binaryPath = "/vendor/lib64/libaudiohal.so",
                    binaryName = "libaudiohal.so",
                    hookSource = PropHookSource.ELF_NATIVE,
                    verdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "false",
                ),
            ),
        )
        val secretEntry = PropTruthEntry(
            key = "ro.serialno",
            isAlive = true,
            primaryVerdict = PropVerdictKind.DEFAULT_STR,
            compiledDefault = "",
            liveValue = "SECRET_SN_999",
            valueOrigin = PropValueOrigin.INIT_RC,
            originDetail = "androidboot.serialno",
            hits = emptyList(),
        )
        val report = PropTruthReport(
            isComplete = true,
            scannerVersion = "1.9",
            scannedElfCount = 12,
            scannedDexCount = 4,
            scannedRcCount = 3,
            scanDurationMs = 250L,
            allAlivePropKeysCount = 2,
            entries = mapOf(
                safeEntry.key to safeEntry,
                secretEntry.key to secretEntry,
            ),
        )

        val tsv = PropPrivacyFilter.formatOverridifyTsv(report)
        assertTrue(tsv.contains("exported=1 excluded_sensitive=1"))
        assertTrue(tsv.contains("persist.vendor.audio.ras.enabled\t1\tDEFAULT_BOOL\tfalse\ttrue\ttrue\tBUILD_PROP"))
        assertFalse(tsv.contains("ro.serialno"))
        assertFalse(tsv.contains("SECRET_SN_999"))
    }

    @Test
    fun `writeUltraCompressedZip writes DEFLATED archive with high compression ratio`() {
        val tmp = File.createTempFile("nlsound_support_pack_", ".zip")
        try {
            val payload = (1..2000).joinToString("\n") { i ->
                "persist.vendor.audio.prop_$i\t1\tDEFAULT_BOOL\tfalse\ttrue\ttrue\tBUILD_PROP\t/vendor/build.prop"
            }
            SupportPackBuilder.writeUltraCompressedZip(
                tmp,
                linkedMapOf("overridify_props.tsv" to payload, "summary.txt" to "NLSound OK\n"),
            )
            val rawBytes = payload.toByteArray(Charsets.UTF_8).size
            assertTrue("Expected >10x compression on repetitive TSV logs, got ${tmp.length()} vs $rawBytes", tmp.length() < rawBytes / 10)
            ZipFile(tmp).use { zf ->
                val entry = zf.getEntry("overridify_props.tsv")
                assertEquals(ZipEntry.DEFLATED, entry.method)
                assertEquals(payload, zf.getInputStream(entry).bufferedReader().readText())
            }
        } finally {
            tmp.delete()
        }
    }
}
