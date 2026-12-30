package com.nlsound.core.smartpa

import com.nlsound.core.smartpa.adapter.AmpEngineRegistry
import com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot
import com.nlsound.core.smartpa.model.AmpBusType
import com.nlsound.core.smartpa.model.AmpCapabilityCategory
import com.nlsound.core.smartpa.model.AmpChannelRole
import com.nlsound.core.smartpa.model.AmpChipProbeRecord
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpProbeInput
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import com.nlsound.core.smartpa.recipe.AmpLiveControlOverride
import com.nlsound.core.smartpa.recipe.AmpPatchRecipe
import com.nlsound.core.smartpa.recipe.AmpSysfsOverride
import com.nlsound.core.smartpa.verify.AmpPureKotlinVerifier
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.CRC32

class SmartPaEngineFoundationTest {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @Test
    fun recipeJsonRoundTripAndNormalization() {
        val raw = AmpPatchRecipe(
            family = AmpFamily.TFA98XX,
            name = "  Find X6 Pro  ",
            binaryOps = listOf(
                AmpBinaryOperation(
                    id = "op1",
                    targetPath = "/odm/firmware/tfa98xx.cnt",
                    family = AmpFamily.TFA98XX,
                    kind = AmpBinaryOpKind.SET_REGISTER,
                    key = "0x63",
                    intValue = 12,
                ),
            ),
            liveControls = listOf(
                AmpLiveControlOverride(" TFA98XX ANA Volume ", 0, " 7 "),
                AmpLiveControlOverride("TFA98XX ANA Volume", 0, " 12 "),
            ),
            sysfsOverrides = listOf(
                AmpSysfsOverride(" /sys/foo/bar ", " 1 "),
            ),
        )
        val norm = raw.normalized()
        assertEquals("Find X6 Pro", norm.name)
        assertEquals(1, norm.liveControls.size)
        assertEquals("12", norm.liveControls.first().value)
        assertTrue(norm.hasBinaryOperations)
        assertTrue(norm.hasLiveOperations)
        assertTrue(norm.hasActiveOperations)

        val encoded = json.encodeToString(AmpPatchRecipe.serializer(), norm)
        val decoded = json.decodeFromString(AmpPatchRecipe.serializer(), encoded)
        assertEquals(norm, decoded)
    }

    @Test
    fun verifierAcceptsValidAndRejectsCorruptTfaCnt() {
        val payload = ByteArray(64)
        payload[0] = 'P'.code.toByte()
        payload[1] = 'M'.code.toByte()
        payload[2] = '3'.code.toByte()
        payload[3] = '_'.code.toByte()
        payload[4] = '0'.code.toByte()
        payload[5] = '1'.code.toByte()
        writeU32Le(payload, 6, payload.size)
        val crc = CRC32().apply { update(payload, 14, payload.size - 14) }.value.toInt()
        writeU32Le(payload, 10, crc)

        val okReport = AmpPureKotlinVerifier.verifyBytes("/odm/firmware/tfa98xx.cnt", payload)
        assertTrue(okReport.ok)
        assertEquals(AmpFamily.TFA98XX, okReport.family)
        assertEquals(true, okReport.checksumValid)

        val corrupt = payload.copyOf().also { it[30] = (it[30].toInt() xor 0xFF).toByte() }
        val badReport = AmpPureKotlinVerifier.verifyBytes("/odm/firmware/tfa98xx.cnt", corrupt)
        assertFalse(badReport.ok)
        assertEquals(false, badReport.checksumValid)
    }

    @Test
    fun verifierValidatesAwinicAndCirrusHeaders() {
        val acf = ByteArray(80 + 64 + 8)
        writeU32Le(acf, 0, 0x0A15F908)
        writeU32Le(acf, 52, 64) // ddt_size (1 entry * 64 B)
        writeU32Le(acf, 56, 1)  // ddt_num
        writeU32Le(acf, 60, 80) // hdr_offset
        writeU32Le(acf, 64, 0x00000001) // ACF v1
        writeU32Le(acf, 80 + 32, 8)     // data_size
        writeU32Le(acf, 80 + 36, 144)   // data_offset
        val crc = com.nlsound.core.smartpa.codec.awinic.AwinicAcfCodec.crc8Maxim(acf, 144, 8)
        writeU32Le(acf, 80 + 40, crc)
        assertTrue(AmpPureKotlinVerifier.verifyBytes("/vendor/firmware/aw882xx_acf.bin", acf).ok)

        val wmdr = ByteArray(16 + 20 + 8)
        "WMDR".toByteArray(Charsets.US_ASCII).copyInto(wmdr, 0)
        writeU32Le(wmdr, 4, 16)
        wmdr[11] = 1 // format v1
        wmdr[15] = 4 // HALO core
        wmdr[18] = 0x00 // NAME_TEXT type LE16 = 0xFE00
        wmdr[19] = 0xFE.toByte()
        writeU32Le(wmdr, 32, 8)
        "test.bin".toByteArray(Charsets.US_ASCII).copyInto(wmdr, 36)
        assertTrue(AmpPureKotlinVerifier.verifyBytes("/odm/firmware/B-cs35l41-dsp1-spk-prot.bin", wmdr).ok)

        val wmfw = ByteArray(40 + 8 + 4)
        "WMFW".toByteArray(Charsets.US_ASCII).copyInto(wmfw, 0)
        writeU32Le(wmfw, 4, 40)
        wmfw[10] = 4 // HALO core
        wmfw[11] = 3 // format v3
        writeU32Le(wmfw, 40, (0xFF shl 24)) // INFO_TEXT region
        writeU32Le(wmfw, 44, 4)
        "test".toByteArray(Charsets.US_ASCII).copyInto(wmfw, 48)
        assertTrue(AmpPureKotlinVerifier.verifyBytes("/odm/firmware/cs35l41-dsp1-spk-prot.wmfw", wmfw).ok)
    }

    @Test
    fun verifierChecksRealDumpFilesWhenPresent() {
        val samples = listOf(
            "/data/data/com.termux/files/home/device_dumps/oneplus_7_pro_sm8150/NLSound_ACDB_Dump_OnePlus7Pro_SM8150_20261215_074509/fs/odm/firmware/tfa98xx.cnt",
            "/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs/odm/firmware/B-cs35l41-dsp1-spk-prot.bin",
            "/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs/odm/firmware/cs35l41-dsp1-spk-prot.wmfw",
            "/data/data/com.termux/files/home/device_dumps/xiaomi_13t_aristotle_mt6896/fs/vendor/firmware/aw882xx_acf.bin",
        )
        for (path in samples) {
            val file = File(path)
            if (file.isFile) {
                val report = AmpPureKotlinVerifier.verifyBytes(path, file.readBytes())
                assertTrue("Expected OK for $path, got: ${report.error}", report.ok)
            }
        }
    }

    @Test
    fun inspectWorkspaceParsesFindX6ProTfaAndLavenderTas() {
        val tfaInput = AmpProbeInput(
            cardId = 0,
            detectedChips = listOf(
                AmpChipProbeRecord(
                    busType = AmpBusType.I2C,
                    busAddress = "0x34",
                    driverName = "tfa98xx",
                    procEntries = mapOf(
                        "version" to "v6.5.3",
                        "fw-state" to "Ok",
                        "dsp-state" to "Stopped",
                        "r_impedance" to "Prim:8264 mOhms, Sec:0 mOhms",
                        "range" to "Min:7000 mOhms, Max:10000 mOhms",
                    ),
                ),
                AmpChipProbeRecord(
                    busType = AmpBusType.I2C,
                    busAddress = "0x35",
                    driverName = "tfa98xx",
                    procEntries = mapOf(
                        "r_impedance" to "Prim:6192 mOhms, Sec:0 mOhms",
                        "range" to "Min:5000 mOhms, Max:8000 mOhms",
                    ),
                ),
                AmpChipProbeRecord(
                    busType = AmpBusType.I2C,
                    busAddress = "0x36",
                    driverName = "tfa98xx",
                    procEntries = mapOf(
                        "r_impedance" to "Prim:8103 mOhms, Sec:0 mOhms",
                        "range" to "Min:7000 mOhms, Max:10000 mOhms",
                    ),
                ),
            ),
            firmwarePaths = listOf("/odm/firmware/tfa98xx.cnt"),
            alsaControls = listOf(
                AmpAlsaControlSnapshot(237, "TFA98XX ANA Volume", "INT", value = "7", min = 0, max = 255),
                AmpAlsaControlSnapshot(242, "TFA Profile", "ENUM", value = "speaker", enumItems = listOf("speaker", "receiver")),
            ),
        )
        val tfaWs = AmpEngineRegistry.inspectWorkspace(tfaInput)
        assertEquals(AmpFamily.TFA98XX, tfaWs.family)
        assertEquals(3, tfaWs.chips.size)
        assertEquals(AmpChannelRole.AUX_THIRD, tfaWs.chips[2].channelRole)
        assertEquals(8264, tfaWs.telemetry[0].re0MilliOhm)
        assertEquals(6192, tfaWs.telemetry[1].re0MilliOhm)
        assertEquals(8103, tfaWs.telemetry[2].re0MilliOhm)
        assertEquals(2, tfaWs.liveParams.size)
        assertEquals(AmpCapabilityCategory.GAIN_AND_POWER, tfaWs.liveParams[0].category)

        val tasInput = AmpProbeInput(
            cardId = 0,
            alsaControls = listOf(
                AmpAlsaControlSnapshot(4128, "Speaker Volume", "INT", value = "5", min = 0, max = 7, tlv = "SCALE:300:300:0"),
                AmpAlsaControlSnapshot(4131, "Digital Gain", "INT", value = "56", min = 0, max = 127, tlv = "SCALE:-1600:25:0"),
                AmpAlsaControlSnapshot(4148, "Boost Output Voltage", "ENUM", value = "10V", enumItems = listOf("6.5V", "10V")),
                AmpAlsaControlSnapshot(4138, "DRE EN", "BOOL", value = "1"),
            ),
        )
        val tasWs = AmpEngineRegistry.inspectWorkspace(tasInput)
        assertEquals(4, tasWs.liveParams.size)
    }

    private fun writeU32Le(buf: ByteArray, off: Int, value: Int) {
        buf[off] = (value and 0xFF).toByte()
        buf[off + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[off + 2] = ((value ushr 16) and 0xFF).toByte()
        buf[off + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
