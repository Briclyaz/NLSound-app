package com.nlsound.app.core.patcher

import com.nlsound.app.core.diagnostics.DiagnosticsCollector
import com.nlsound.app.core.diagnostics.TinymixCheckStatus
import com.nlsound.app.core.hardware.TinymixRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.CRC32

class TfaAndValidationTest {

    @Test
    fun `TfaCntPatcher replaces patterns and writes valid little-endian CRC32 at offset 10`() {
        // 14-byte PM3 header + payload containing both 07 00 63 5F and 07 00 63 61
        val original = byteArrayOf(
            'P'.code.toByte(), 'M'.code.toByte(), '3'.code.toByte(),
            0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
            0x00, 0x00, 0x00, 0x00, // CRC32 placeholder at 10..13
            0x11, 0x22,
            0x07, 0x00, 0x63, 0x5F,
            0x33,
            0x07, 0x00, 0x63, 0x61,
            0x44,
        )

        val res = TfaCntPatcher.patch(original, anaVolume = 3)

        assertTrue(res.modified)
        assertEquals(2, res.replacements)
        assertEquals(0x03.toByte(), res.patchedBytes[16])
        assertEquals(0x03.toByte(), res.patchedBytes[21])

        // Recompute CRC32 independently over bytes [14..end]
        val expectedCrc = CRC32().apply { update(res.patchedBytes, 14, res.patchedBytes.size - 14) }.value
        val actualLe = (res.patchedBytes[10].toLong() and 0xFF) or
            ((res.patchedBytes[11].toLong() and 0xFF) shl 8) or
            ((res.patchedBytes[12].toLong() and 0xFF) shl 16) or
            ((res.patchedBytes[13].toLong() and 0xFF) shl 24)
        assertEquals(expectedCrc, actualLe)
    }

    @Test
    fun `TfaCntPatcher ignores files without PM3 magic header`() {
        val bad = "NOT_PM3_1234567890".toByteArray()
        val res = TfaCntPatcher.patch(bad, anaVolume = 3)
        assertFalse(res.modified)
    }

    @Test
    fun `XmlBalanceValidator detects unbalanced tags and accepts valid comments`() {
        val valid = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!-- vendor comment with <unclosed> fake tag -->
            <mixer>
                <ctl name="A" value="1" />
                <path name="p"><ctl name="B" value="2"/></path>
            </mixer>
        """.trimIndent()
        assertTrue(XmlBalanceValidator.validate(valid).isValid)

        val broken = "<mixer><path name=\"p\"><ctl name=\"A\" value=\"1\"/></mixer>"
        assertFalse(XmlBalanceValidator.validate(broken).isValid)
    }

    @Test
    fun `UnifiedDiffGenerator creates readable diff with hunks`() {
        val a = "line1\nline2\nvalue=84\nline4"
        val b = "line1\nline2\nvalue=96\nline4"
        val diff = UnifiedDiffGenerator.generate(a, b, "/vendor/etc/mixer_paths.xml")
        assertTrue(diff.contains("--- a/vendor/etc/mixer_paths.xml"))
        assertTrue(diff.contains("-value=84"))
        assertTrue(diff.contains("+value=96"))
    }

    @Test
    fun `compareTinymixDump handles BOOL, ENUM, multi-INT, MISMATCH and ABSENT`() {
        val dump = listOf(
            "0\tBOOL\t1\tRX_Softclip Enable\tOff",
            "1\tENUM\t1\tDEC0 MODE\tADC_DEFAULT, >ADC_HIGH_PERF",
            "2\tINT\t2\tCompress Playback 11 Volume\t0, 0 (range 0->100)",
            "3\tINT\t1\tRX_RX0 Digital Volume\t84 (range 0->124)",
        )
        val expected = listOf(
            TinymixRule("RX_Softclip Enable", "0"),
            TinymixRule("DEC0 MODE", "ADC_HIGH_PERF"),
            TinymixRule("Compress Playback 11 Volume", "0 0"),
            TinymixRule("RX_RX0 Digital Volume", "96"),
            TinymixRule("Missing Control", "1"),
        )

        val report = DiagnosticsCollector.compareTinymixDump("0", dump, expected)

        assertEquals(5, report.total)
        assertEquals(3, report.okCount)
        assertEquals(1, report.mismatchCount)
        assertEquals(1, report.absentCount)
        assertEquals(TinymixCheckStatus.OK, report.rows[0].status)
        assertEquals(TinymixCheckStatus.OK, report.rows[1].status)
        assertEquals(TinymixCheckStatus.OK, report.rows[2].status)
        assertEquals(TinymixCheckStatus.MISMATCH, report.rows[3].status)
        assertEquals(TinymixCheckStatus.ABSENT, report.rows[4].status)
    }
}
