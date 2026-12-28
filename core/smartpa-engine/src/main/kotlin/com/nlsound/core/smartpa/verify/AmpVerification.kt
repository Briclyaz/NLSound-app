package com.nlsound.core.smartpa.verify

import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpFirmwareRole
import kotlinx.serialization.Serializable
import java.util.zip.CRC32

@Serializable
data class AmpVerificationReport(
    val ok: Boolean,
    val family: AmpFamily,
    val filePath: String = "",
    val formatTag: String = "",
    val sizeBytes: Int = 0,
    val checksumValid: Boolean? = null,
    val error: String = "",
    val warnings: List<String> = emptyList(),
)

object AmpPureKotlinVerifier {

    private const val AWINIC_ACF_MAGIC = 0x0A15F908

    fun detectFamilyByPath(path: String): AmpFamily {
        val name = path.substringAfterLast('/').lowercase()
        val low = path.lowercase()
        return when {
            name.startsWith("tfa") && name.endsWith(".cnt") -> AmpFamily.TFA98XX
            name.contains("cs35l") || name.contains("cs40l") || name.endsWith(".wmfw") -> AmpFamily.CIRRUS_CS35L
            name.contains("aw88") || name.contains("aw87") || name.startsWith("aw_dsp") ||
                name.contains("awinic") || low.contains("/smartpa_param/") -> AmpFamily.AWINIC_AW88X
            name.contains("tas25") || name.contains("tas27") || name.contains("ti_smartpa") -> AmpFamily.TI_TAS25X_27X
            name.contains("sipa") || name.contains("sia81") || name.contains("sia91") -> AmpFamily.SIPA
            name.contains("fs16") || name.contains("fs18") || name.contains("fs19") -> AmpFamily.FOURSEMI
            name.contains("max983") -> AmpFamily.MAXIM
            name.contains("wsa88") -> AmpFamily.WSA
            else -> AmpFamily.UNKNOWN
        }
    }

    fun detectRoleByPath(path: String): AmpFirmwareRole {
        val name = path.substringAfterLast('/').lowercase()
        return when {
            name.endsWith(".xml") -> AmpFirmwareRole.AUDIO_PARAM_XML
            name.endsWith(".cnt") -> AmpFirmwareRole.CONTAINER
            name.endsWith(".wmfw") -> AmpFirmwareRole.DSP_FIRMWARE
            name.contains("calib") || name.contains("cali") -> AmpFirmwareRole.CALIBRATION
            name.contains("acf") || name.contains("reg") -> AmpFirmwareRole.REG_CONFIG
            else -> AmpFirmwareRole.DSP_COEFFS
        }
    }

    fun verifyBytes(path: String, bytes: ByteArray): AmpVerificationReport {
        val family = detectFamilyByPath(path)
        if (bytes.isEmpty()) {
            return AmpVerificationReport(
                ok = false,
                family = family,
                filePath = path,
                sizeBytes = 0,
                error = "Empty firmware payload",
            )
        }
        return when (family) {
            AmpFamily.TFA98XX -> verifyTfaCnt(path, bytes)
            AmpFamily.AWINIC_AW88X -> verifyAwinicAcf(path, bytes)
            AmpFamily.CIRRUS_CS35L -> verifyCirrusBinary(path, bytes)
            AmpFamily.TI_TAS25X_27X -> verifyTasBinary(path, bytes)
            else -> AmpVerificationReport(
                ok = true,
                family = family,
                filePath = path,
                formatTag = "GENERIC",
                sizeBytes = bytes.size,
                checksumValid = null,
            )
        }
    }

    private fun verifyTfaCnt(path: String, bytes: ByteArray): AmpVerificationReport {
        if (bytes.size < 44) {
            return AmpVerificationReport(
                ok = false,
                family = AmpFamily.TFA98XX,
                filePath = path,
                sizeBytes = bytes.size,
                error = "TFA container too small (${bytes.size} B < 44 B)",
            )
        }
        val isPm = bytes[0] == 'P'.code.toByte() && bytes[1] == 'M'.code.toByte()
        if (!isPm) {
            return AmpVerificationReport(
                ok = false,
                family = AmpFamily.TFA98XX,
                filePath = path,
                sizeBytes = bytes.size,
                error = "Invalid TFA container magic (expected PM)",
            )
        }
        val tag = String(bytes, 0, 6, Charsets.US_ASCII)
        val declaredSize = readU32Le(bytes, 6).toLong()
        val storedCrc = readU32Le(bytes, 10)
        val crc = CRC32()
        crc.update(bytes, 14, bytes.size - 14)
        val computedCrc = crc.value.toInt()
        val sizeOk = declaredSize == bytes.size.toLong()
        val crcOk = storedCrc == computedCrc
        val warnings = mutableListOf<String>()
        if (!sizeOk) {
            warnings += "Header declared size=$declaredSize != actual=${bytes.size}"
        }
        return AmpVerificationReport(
            ok = sizeOk && crcOk,
            family = AmpFamily.TFA98XX,
            filePath = path,
            formatTag = tag,
            sizeBytes = bytes.size,
            checksumValid = crcOk,
            error = when {
                !sizeOk -> "TFA declared size mismatch ($declaredSize != ${bytes.size})"
                !crcOk -> "TFA CRC32 mismatch (stored=0x${storedCrc.toUInt().toString(16)}, computed=0x${computedCrc.toUInt().toString(16)})"
                else -> ""
            },
            warnings = warnings,
        )
    }

    private fun verifyAwinicAcf(path: String, bytes: ByteArray): AmpVerificationReport {
        if (bytes.size < 80) {
            return AmpVerificationReport(
                ok = false,
                family = AmpFamily.AWINIC_AW88X,
                filePath = path,
                sizeBytes = bytes.size,
                error = "Awinic ACF too small (${bytes.size} B < 80 B)",
            )
        }
        val magic = readU32Le(bytes, 0)
        if (magic != AWINIC_ACF_MAGIC) {
            return AmpVerificationReport(
                ok = false,
                family = AmpFamily.AWINIC_AW88X,
                filePath = path,
                sizeBytes = bytes.size,
                error = "Invalid Awinic ACF magic: 0x${magic.toUInt().toString(16)}",
            )
        }
        val ddtSize = readU32Le(bytes, 52).toLong() and 0xFFFF_FFFFL
        val hdrOffset = readU32Le(bytes, 60).toLong() and 0xFFFF_FFFFL
        val boundsOk = hdrOffset <= bytes.size && ddtSize <= bytes.size && (hdrOffset + ddtSize) <= bytes.size
        return AmpVerificationReport(
            ok = boundsOk,
            family = AmpFamily.AWINIC_AW88X,
            filePath = path,
            formatTag = "ACF",
            sizeBytes = bytes.size,
            checksumValid = null,
            error = if (!boundsOk) "Awinic ACF table bounds exceed file size (hdr=$hdrOffset, ddt=$ddtSize, size=${bytes.size})" else "",
        )
    }

    private fun verifyCirrusBinary(path: String, bytes: ByteArray): AmpVerificationReport {
        if (bytes.size < 16) {
            return AmpVerificationReport(
                ok = false,
                family = AmpFamily.CIRRUS_CS35L,
                filePath = path,
                sizeBytes = bytes.size,
                error = "Cirrus binary too small (${bytes.size} B < 16 B)",
            )
        }
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        if (magic != "WMDR" && magic != "WMFW") {
            return AmpVerificationReport(
                ok = false,
                family = AmpFamily.CIRRUS_CS35L,
                filePath = path,
                sizeBytes = bytes.size,
                error = "Invalid Cirrus magic: $magic (expected WMDR or WMFW)",
            )
        }
        val hdrLen = readU32Le(bytes, 4).toLong() and 0xFFFF_FFFFL
        val ok = hdrLen in 16..bytes.size.toLong()
        return AmpVerificationReport(
            ok = ok,
            family = AmpFamily.CIRRUS_CS35L,
            filePath = path,
            formatTag = magic,
            sizeBytes = bytes.size,
            checksumValid = null,
            error = if (!ok) "Cirrus $magic header length out of bounds ($hdrLen vs ${bytes.size})" else "",
        )
    }

    private fun verifyTasBinary(path: String, bytes: ByteArray): AmpVerificationReport {
        return AmpVerificationReport(
            ok = bytes.size >= 4,
            family = AmpFamily.TI_TAS25X_27X,
            filePath = path,
            formatTag = if (path.lowercase().contains("calib")) "TAS_CALIB" else "TAS_BIN",
            sizeBytes = bytes.size,
            checksumValid = null,
            error = if (bytes.size < 4) "TAS binary too small (${bytes.size} B)" else "",
        )
    }

    internal fun readU32Le(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }
}
