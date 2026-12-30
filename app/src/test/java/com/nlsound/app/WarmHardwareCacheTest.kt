package com.nlsound.app

import com.nlsound.app.core.WarmHardwareCache
import com.nlsound.core.audio.AmpVendor
import com.nlsound.core.audio.ChipInfo
import com.nlsound.core.audio.CodecVendor
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.PropTruthReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class WarmHardwareCacheTest {

    @Test
    fun `saveToFile and loadFromFile round-trip profile and strip propTruth`() {
        val tmp = File.createTempFile("warm_hw_cache_", ".json")
        try {
            val hw = DeviceHardwareProfile(
                deviceCodename = "ishtar",
                manufacturer = "Xiaomi",
                model = "2304FPN6DC",
                marketName = "Xiaomi 13 Ultra",
                androidRelease = "15",
                socPlatform = "kalama",
                ampVendor = AmpVendor.CIRRUS,
                ampChip = ChipInfo("Cirrus Logic", "CS35L45", "i2c"),
                codecVendor = CodecVendor.QUALCOMM_WCD,
                codecChip = ChipInfo("Qualcomm", "WCD9385", "soundwire"),
                propTruth = PropTruthReport(isComplete = true, scannerVersion = "1.9", allAlivePropKeysCount = 42),
            )
            WarmHardwareCache.saveToFile(tmp, hw, romFingerprint = "fp/v1", androidRelease = "15")

            val loaded = WarmHardwareCache.loadFromFile(tmp, romFingerprint = "fp/v1", androidRelease = "15")
            assertEquals("ishtar", loaded?.deviceCodename)
            assertEquals("Xiaomi 13 Ultra", loaded?.marketName)
            assertEquals("CS35L45", loaded?.ampChip?.chipModel)
            assertNull("propTruth should be stripped from warm cache", loaded?.propTruth)

            // OTA fingerprint mismatch invalidates warm cache
            assertNull(WarmHardwareCache.loadFromFile(tmp, romFingerprint = "fp/v2", androidRelease = "15"))
            assertNull(WarmHardwareCache.loadFromFile(tmp, romFingerprint = "fp/v1", androidRelease = "16"))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `resolveInstantColdName uses marketing name and suppresses raw SKU flash`() {
        assertEquals(
            "OPPO Find X6 Pro",
            WarmHardwareCache.resolveInstantColdName(
                marketNameCandidates = listOf("", "OPPO Find X6 Pro"),
                manufacturer = "OPPO",
                brand = "OPPO",
                model = "PGEM10",
            ),
        )
        assertEquals(
            "Pixel 9 Pro",
            WarmHardwareCache.resolveInstantColdName(
                marketNameCandidates = emptyList(),
                manufacturer = "Google",
                brand = "google",
                model = "Pixel 9 Pro",
            ),
        )
        assertEquals(
            "",
            WarmHardwareCache.resolveInstantColdName(
                marketNameCandidates = listOf("", "PGEM10"),
                manufacturer = "OPPO",
                brand = "OPPO",
                model = "PGEM10",
            ),
        )
    }
}
