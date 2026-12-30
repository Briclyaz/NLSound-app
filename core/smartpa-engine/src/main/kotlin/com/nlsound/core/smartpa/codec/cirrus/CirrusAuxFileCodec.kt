package com.nlsound.core.smartpa.codec.cirrus

import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.verify.AmpVerificationReport

data class CirrusBincfgParsed(
    val sourcePath: String = "",
    val version: Int = 0,
    val headerSize: Int = 0,
    val entryCount: Int = 0,
    val sizeBytes: Int = 0,
    val valid: Boolean = false,
    val error: String = "",
)

data class CirrusDeltaEntry(
    val addressOrKey: String,
    val value: String,
    val rawLine: String,
)

data class CirrusDeltaTextParsed(
    val sourcePath: String = "",
    val entries: List<CirrusDeltaEntry> = emptyList(),
    val referencedBins: List<String> = emptyList(),
    val lineCount: Int = 0,
    val valid: Boolean = false,
    val error: String = "",
)

/**
 * Read-only parsers and validators for auxiliary Cirrus Logic configuration files:
 * - `.bincfg` (`CS35L41_TUNING_SIG = 0x109A4A35`, used on HDA platforms to cap PCM gain)
 * - Fast-Switch Delta `.txt` profiles (e.g. `B-music.txt`, `T-music.txt`, `cs35l41-delta-*.txt`)
 */
object CirrusAuxFileCodec {
    const val BINCFG_MAGIC = 0x109A_4A35
    private const val MAX_DELTA_TEXT_BYTES = 262_144

    private val OEM_DELTA_NAME_REGEX = Regex(
        """^(?:[btlr]|left|right|rcv|spk)[-_](?:music|video|handfree|handsfree|voice|ringtone|call|game|movie|default|receiver|speaker|bypass|protection|calib)\.txt$""",
        RegexOption.IGNORE_CASE,
    )
    private val HEX_PAIR_REGEX = Regex("""^(0[xX][0-9a-fA-F]+|[0-9a-fA-F]+)[\s,:]+(0[xX][0-9a-fA-F]+|[0-9a-fA-F]+)$""")
    private val KV_REGEX = Regex("""^([A-Za-z0-9_.\-/]+)\s*[=:]\s*(.+)$""")

    fun isBincfgMagic(bytes: ByteArray): Boolean =
        bytes.size >= 4 && CirrusWmfwCodec.readU32Le(bytes, 0) == BINCFG_MAGIC

    fun isCirrusDeltaTextPath(path: String): Boolean {
        val low = path.lowercase()
        if (!low.endsWith(".txt")) return false
        if (!low.contains("/firmware/")) return false
        val name = low.substringAfterLast('/')
        if (name.contains("cs35l") || name.contains("cs40l") || name.contains("cirrus")) return true
        return OEM_DELTA_NAME_REGEX.matches(name)
    }

    fun parseBincfg(bytes: ByteArray, sourcePath: String = ""): CirrusBincfgParsed {
        if (bytes.size < 16) {
            return CirrusBincfgParsed(
                sourcePath = sourcePath,
                sizeBytes = bytes.size,
                valid = false,
                error = "Cirrus bincfg too small (${bytes.size} B < 16 B)",
            )
        }
        val magic = CirrusWmfwCodec.readU32Le(bytes, 0)
        if (magic != BINCFG_MAGIC) {
            return CirrusBincfgParsed(
                sourcePath = sourcePath,
                sizeBytes = bytes.size,
                valid = false,
                error = "Invalid bincfg magic 0x${magic.toUInt().toString(16)} (expected 0x109a4a35)",
            )
        }
        val version = CirrusWmfwCodec.readU32Le(bytes, 4)
        val headerSize = CirrusWmfwCodec.readU32Le(bytes, 8)
        val entryCount = CirrusWmfwCodec.readU32Le(bytes, 12)
        val ok = headerSize in 16..bytes.size
        return CirrusBincfgParsed(
            sourcePath = sourcePath,
            version = version,
            headerSize = headerSize,
            entryCount = entryCount,
            sizeBytes = bytes.size,
            valid = ok,
            error = if (!ok) "bincfg header size out of bounds ($headerSize vs ${bytes.size})" else "",
        )
    }

    fun verifyBincfg(path: String, bytes: ByteArray): AmpVerificationReport {
        val parsed = parseBincfg(bytes, sourcePath = path)
        return AmpVerificationReport(
            ok = parsed.valid,
            family = AmpFamily.CIRRUS_CS35L,
            filePath = path,
            formatTag = if (parsed.valid) "BINCFG v${parsed.version}" else "BINCFG",
            sizeBytes = bytes.size,
            checksumValid = null,
            error = parsed.error,
        )
    }

    fun parseDeltaText(bytes: ByteArray, sourcePath: String = ""): CirrusDeltaTextParsed {
        if (bytes.isEmpty() || bytes.size > MAX_DELTA_TEXT_BYTES) {
            return CirrusDeltaTextParsed(
                sourcePath = sourcePath,
                valid = false,
                error = "Delta text size out of bounds (${bytes.size} B)",
            )
        }
        if (bytes.any { it == 0.toByte() }) {
            return CirrusDeltaTextParsed(
                sourcePath = sourcePath,
                valid = false,
                error = "Delta text contains binary NUL bytes",
            )
        }
        val text = bytes.toString(Charsets.UTF_8)
        val lines = text.lineSequence().toList()
        val entries = mutableListOf<CirrusDeltaEntry>()
        val bins = mutableListOf<String>()

        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith('#') || trimmed.startsWith("//")) continue
            if (trimmed.endsWith(".bin", ignoreCase = true) && !trimmed.contains('=')) {
                bins += trimmed
                continue
            }
            val hexMatch = HEX_PAIR_REGEX.matchEntire(trimmed)
            if (hexMatch != null) {
                entries += CirrusDeltaEntry(
                    addressOrKey = hexMatch.groupValues[1],
                    value = hexMatch.groupValues[2],
                    rawLine = trimmed,
                )
                continue
            }
            val kvMatch = KV_REGEX.matchEntire(trimmed)
            if (kvMatch != null) {
                entries += CirrusDeltaEntry(
                    addressOrKey = kvMatch.groupValues[1],
                    value = kvMatch.groupValues[2].trim(),
                    rawLine = trimmed,
                )
                continue
            }
            entries += CirrusDeltaEntry(
                addressOrKey = "",
                value = trimmed,
                rawLine = trimmed,
            )
        }

        return CirrusDeltaTextParsed(
            sourcePath = sourcePath,
            entries = entries,
            referencedBins = bins.distinct(),
            lineCount = lines.size,
            valid = true,
        )
    }

    fun verifyDeltaText(path: String, bytes: ByteArray): AmpVerificationReport {
        val parsed = parseDeltaText(bytes, sourcePath = path)
        return AmpVerificationReport(
            ok = parsed.valid,
            family = AmpFamily.CIRRUS_CS35L,
            filePath = path,
            formatTag = "DELTA_TXT",
            sizeBytes = bytes.size,
            checksumValid = null,
            error = parsed.error,
        )
    }
}
