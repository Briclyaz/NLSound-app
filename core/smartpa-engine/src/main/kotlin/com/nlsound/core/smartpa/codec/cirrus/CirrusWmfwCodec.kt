package com.nlsound.core.smartpa.codec.cirrus

import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.verify.AmpVerificationReport

data class WmfwControlDef(
    val offset: Int,
    val memType: Int,
    val shortName: String,
    val fullName: String,
    val description: String,
    val ctlType: Int,
    val flags: Int,
    val lengthBytes: Int,
) {
    val isReadable: Boolean get() = (flags and CirrusWmfwCodec.CTL_FLAG_READABLE) != 0
    val isWritable: Boolean get() = (flags and CirrusWmfwCodec.CTL_FLAG_WRITEABLE) != 0
    val isVolatile: Boolean get() = (flags and CirrusWmfwCodec.CTL_FLAG_VOLATILE) != 0
    val isSys: Boolean get() = (flags and CirrusWmfwCodec.CTL_FLAG_SYS) != 0

    fun flagsLabel(): String = buildString {
        if (isReadable) append('R')
        if (isWritable) append('W')
        if (isVolatile) append('V')
        if (isSys) append(" SYS")
        if (isEmpty()) append("NONE")
    }.trim()
}

data class WmfwAlgControlBlock(
    val algId: Int,
    val algName: String,
    val description: String,
    val controls: List<WmfwControlDef>,
)

data class WmfwAlgRegion(
    val algId: Int,
    val versionRaw: Int,
    val versionText: String,
    val xmBase: Int,
    val xmSize: Int,
    val ymBase: Int,
    val ymSize: Int,
)

data class WmfwHaloIdHeader(
    val coreId: Int,
    val blockRev: Int,
    val vendorId: Int,
    val fwId: Int,
    val fwVerRaw: Int,
    val fwVerText: String,
    val xmBase: Int,
    val xmSize: Int,
    val ymBase: Int,
    val ymSize: Int,
    val algorithms: List<WmfwAlgRegion>,
)

data class WmfwAdspIdHeader(
    val coreId: Int,
    val coreRev: Int,
    val fwId: Int,
    val fwVerRaw: Int,
    val fwVerText: String,
    val zmBase: Int,
    val xmOrDmBase: Int,
    val ymBase: Int,
    val algorithms: List<WmfwAlgRegion>,
)

data class WmfwRegionSummary(
    val index: Int,
    val type: Int,
    val offset: Int,
    val payloadOffset: Int,
    val lengthBytes: Int,
)

data class WmfwParsed(
    val sourcePath: String = "",
    val formatVersion: Int = 0,
    val coreType: Int = 0,
    val coreName: String = "",
    val revRaw: Int = 0,
    val xmSize: Int = 0,
    val ymSize: Int = 0,
    val pmSize: Int = 0,
    val zmSize: Int = 0,
    val timestampSec: Long = 0L,
    val checksum: Int = 0,
    val infoTexts: List<String> = emptyList(),
    val metadataTexts: List<String> = emptyList(),
    val haloIdHeader: WmfwHaloIdHeader? = null,
    val adspIdHeader: WmfwAdspIdHeader? = null,
    val algorithmControls: List<WmfwAlgControlBlock> = emptyList(),
    val regions: List<WmfwRegionSummary> = emptyList(),
    val valid: Boolean = false,
    val error: String = "",
) {
    fun allAlgRegions(): List<WmfwAlgRegion> =
        haloIdHeader?.algorithms ?: adspIdHeader?.algorithms ?: emptyList()

    fun firmwareVersionRaw(): Int? =
        haloIdHeader?.fwVerRaw ?: adspIdHeader?.fwVerRaw
}

/**
 * Read-only parser and strict validator for Cirrus Logic / Wolfson `.wmfw` DSP firmware containers,
 * matching Linux kernel `include/linux/firmware/cirrus/wmfw.h`, `drivers/firmware/cirrus/cs_dsp.c`,
 * and official `CirrusLogic/mcu-drivers/tools/firmware_converter/wmfw_parser.py`.
 */
object CirrusWmfwCodec {
    const val MAGIC = "WMFW"

    const val CORE_ADSP1 = 1
    const val CORE_ADSP2 = 2
    const val CORE_HALO = 4

    const val REGION_ADSP1_PM = 0x02
    const val REGION_ADSP1_DM = 0x03
    const val REGION_ADSP1_ZM = 0x04

    const val REGION_ADSP2_XM = 0x05
    const val REGION_ADSP2_YM = 0x06

    const val REGION_HALO_PM_PACKED = 0x10
    const val REGION_HALO_XM_PACKED = 0x11
    const val REGION_HALO_YM_PACKED = 0x12

    const val REGION_HALO_XM_U32 = 0x21
    const val REGION_HALO_YM_U32 = 0x22

    const val REGION_ABSOLUTE = 0xF0
    const val REGION_ALGORITHM_DATA = 0xF2
    const val REGION_METADATA = 0xFC
    const val REGION_NAME_TEXT = 0xFE
    const val REGION_INFO_TEXT = 0xFF

    const val CTL_FLAG_READABLE = 0x0001
    const val CTL_FLAG_WRITEABLE = 0x0002
    const val CTL_FLAG_VOLATILE = 0x0004
    const val CTL_FLAG_SYS = 0x8000

    const val CTL_TYPE_BYTES = 0x0004
    const val ALG_LIST_TERMINATOR = 0x00BE_DEAD

    fun coreTypeName(coreType: Int): String = when (coreType) {
        CORE_ADSP1 -> "ADSP1"
        CORE_ADSP2 -> "ADSP2"
        CORE_HALO -> "HALO"
        else -> "CORE_$coreType"
    }

    fun regionTypeName(type: Int): String = when (type) {
        REGION_ADSP1_PM -> "PM"
        REGION_ADSP1_DM -> "DM"
        REGION_ADSP1_ZM -> "ZM"
        REGION_ADSP2_XM -> "XM"
        REGION_ADSP2_YM -> "YM"
        REGION_HALO_PM_PACKED -> "HALO_PM_PACKED"
        REGION_HALO_XM_PACKED -> "HALO_XM_PACKED"
        REGION_HALO_YM_PACKED -> "HALO_YM_PACKED"
        REGION_HALO_XM_U32 -> "HALO_XM_U32"
        REGION_HALO_YM_U32 -> "HALO_YM_U32"
        REGION_ABSOLUTE -> "ABSOLUTE"
        REGION_ALGORITHM_DATA -> "ALGORITHM_DATA"
        REGION_METADATA -> "METADATA"
        REGION_NAME_TEXT -> "NAME_TEXT"
        REGION_INFO_TEXT -> "INFO_TEXT"
        else -> "TYPE_0x${type.toString(16).uppercase()}"
    }

    fun formatVersionTriplet(v: Int): String =
        "${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"

    fun isWmfwMagic(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 'W'.code.toByte() &&
            bytes[1] == 'M'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'W'.code.toByte()

    fun parse(bytes: ByteArray, sourcePath: String = ""): WmfwParsed {
        if (bytes.size < 36) {
            return WmfwParsed(
                sourcePath = sourcePath,
                valid = false,
                error = "WMFW too small (${bytes.size} B < 36 B)",
            )
        }
        if (!isWmfwMagic(bytes)) {
            return WmfwParsed(
                sourcePath = sourcePath,
                valid = false,
                error = "Invalid WMFW magic",
            )
        }

        val headerLen = readU32Le(bytes, 4)
        val revRaw = readU16Le(bytes, 8)
        val coreType = bytes[10].toInt() and 0xFF
        val formatVer = bytes[11].toInt() and 0xFF

        if (coreType != CORE_ADSP1 && coreType != CORE_ADSP2 && coreType != CORE_HALO) {
            return WmfwParsed(
                sourcePath = sourcePath,
                formatVersion = formatVer,
                coreType = coreType,
                coreName = coreTypeName(coreType),
                revRaw = revRaw,
                valid = false,
                error = "Unsupported WMFW core type: $coreType",
            )
        }
        val versionValid = if (coreType == CORE_HALO) formatVer == 3 else formatVer in 0..3
        if (!versionValid) {
            return WmfwParsed(
                sourcePath = sourcePath,
                formatVersion = formatVer,
                coreType = coreType,
                coreName = coreTypeName(coreType),
                revRaw = revRaw,
                valid = false,
                error = "Unsupported WMFW format version $formatVer for core ${coreTypeName(coreType)}",
            )
        }

        val sizesLen = if (coreType == CORE_ADSP1) 12 else 16
        val expectedHeaderLen = 12 + sizesLen + 12
        if (headerLen != expectedHeaderLen || headerLen > bytes.size) {
            return WmfwParsed(
                sourcePath = sourcePath,
                formatVersion = formatVer,
                coreType = coreType,
                coreName = coreTypeName(coreType),
                revRaw = revRaw,
                valid = false,
                error = "WMFW header length mismatch ($headerLen != $expectedHeaderLen, file=${bytes.size})",
            )
        }

        val xmSize: Int
        val ymSize: Int
        val pmSize: Int
        val zmSize: Int
        if (coreType == CORE_ADSP1) {
            xmSize = readU32Le(bytes, 12) // DM
            pmSize = readU32Le(bytes, 16)
            zmSize = readU32Le(bytes, 20)
            ymSize = 0
        } else {
            xmSize = readU32Le(bytes, 12)
            ymSize = readU32Le(bytes, 16)
            pmSize = readU32Le(bytes, 20)
            zmSize = readU32Le(bytes, 24)
        }

        val footerOff = 12 + sizesLen
        val timestampSec = readU64Le(bytes, footerOff)
        val checksum = readU32Le(bytes, footerOff + 8)

        val infoTexts = mutableListOf<String>()
        val metadataTexts = mutableListOf<String>()
        val algorithmControls = mutableListOf<WmfwAlgControlBlock>()
        val regions = mutableListOf<WmfwRegionSummary>()

        var pos = headerLen
        var regIdx = 0
        while (pos < bytes.size) {
            if (bytes.size - pos < 8) {
                return WmfwParsed(
                    sourcePath = sourcePath,
                    formatVersion = formatVer,
                    coreType = coreType,
                    coreName = coreTypeName(coreType),
                    revRaw = revRaw,
                    xmSize = xmSize,
                    ymSize = ymSize,
                    pmSize = pmSize,
                    zmSize = zmSize,
                    timestampSec = timestampSec,
                    checksum = checksum,
                    infoTexts = infoTexts,
                    metadataTexts = metadataTexts,
                    algorithmControls = algorithmControls,
                    regions = regions,
                    valid = false,
                    error = "Truncated WMFW region header at offset $pos",
                )
            }
            val w0 = readU32Le(bytes, pos)
            val regionOff = w0 and 0x00FF_FFFF
            val regionType = (w0 ushr 24) and 0xFF
            val regionLen = readU32Le(bytes, pos + 4)
            val payloadOff = pos + 8
            if (regionLen < 0 || regionLen > bytes.size - payloadOff) {
                return WmfwParsed(
                    sourcePath = sourcePath,
                    formatVersion = formatVer,
                    coreType = coreType,
                    coreName = coreTypeName(coreType),
                    revRaw = revRaw,
                    xmSize = xmSize,
                    ymSize = ymSize,
                    pmSize = pmSize,
                    zmSize = zmSize,
                    timestampSec = timestampSec,
                    checksum = checksum,
                    infoTexts = infoTexts,
                    metadataTexts = metadataTexts,
                    algorithmControls = algorithmControls,
                    regions = regions,
                    valid = false,
                    error = "WMFW region[$regIdx] length out of bounds (len=$regionLen, avail=${bytes.size - payloadOff})",
                )
            }

            regions += WmfwRegionSummary(
                index = regIdx,
                type = regionType,
                offset = regionOff,
                payloadOffset = payloadOff,
                lengthBytes = regionLen,
            )

            when (regionType) {
                REGION_INFO_TEXT, REGION_NAME_TEXT -> {
                    val txt = decodeNullTrimmedUtf8(bytes, payloadOff, regionLen)
                    if (txt.isNotEmpty()) infoTexts += txt
                }
                REGION_METADATA -> {
                    val txt = decodeNullTrimmedUtf8(bytes, payloadOff, regionLen)
                    if (txt.isNotEmpty()) metadataTexts += txt
                }
                REGION_ALGORITHM_DATA -> {
                    val algBlock = parseAlgorithmData(bytes, payloadOff, regionLen, formatVer)
                    if (algBlock != null) {
                        algorithmControls += algBlock
                    }
                }
            }

            pos = payloadOff + regionLen
            regIdx++
        }

        var haloIdHeader: WmfwHaloIdHeader? = null
        var adspIdHeader: WmfwAdspIdHeader? = null
        if (coreType == CORE_HALO) {
            val idIdx = regions.indexOfFirst { it.type == REGION_HALO_XM_PACKED && it.offset == 0 && it.lengthBytes >= 48 }
            if (idIdx >= 0) {
                val idReg = regions[idIdx]
                val nextReg = regions.getOrNull(idIdx + 1)
                haloIdHeader = parseHaloIdHeader(bytes, idReg.payloadOffset, idReg.lengthBytes, nextReg)
            }
        } else if (coreType == CORE_ADSP2) {
            val idReg = regions.firstOrNull { it.type == REGION_ADSP2_XM && it.offset == 0 && it.lengthBytes >= 32 }
            if (idReg != null) {
                adspIdHeader = parseAdsp2IdHeader(bytes, idReg.payloadOffset, idReg.lengthBytes)
            }
        } else if (coreType == CORE_ADSP1) {
            val idReg = regions.firstOrNull { it.type == REGION_ADSP1_DM && it.offset == 0 && it.lengthBytes >= 28 }
            if (idReg != null) {
                adspIdHeader = parseAdsp1IdHeader(bytes, idReg.payloadOffset, idReg.lengthBytes)
            }
        }

        return WmfwParsed(
            sourcePath = sourcePath,
            formatVersion = formatVer,
            coreType = coreType,
            coreName = coreTypeName(coreType),
            revRaw = revRaw,
            xmSize = xmSize,
            ymSize = ymSize,
            pmSize = pmSize,
            zmSize = zmSize,
            timestampSec = timestampSec,
            checksum = checksum,
            infoTexts = infoTexts,
            metadataTexts = metadataTexts,
            haloIdHeader = haloIdHeader,
            adspIdHeader = adspIdHeader,
            algorithmControls = algorithmControls,
            regions = regions,
            valid = true,
        )
    }

    fun verify(path: String, bytes: ByteArray): AmpVerificationReport {
        val parsed = parse(bytes, sourcePath = path)
        return AmpVerificationReport(
            ok = parsed.valid,
            family = AmpFamily.CIRRUS_CS35L,
            filePath = path,
            formatTag = if (parsed.formatVersion > 0 || parsed.valid) "WMFW v${parsed.formatVersion}" else "WMFW",
            sizeBytes = bytes.size,
            checksumValid = null,
            error = parsed.error,
        )
    }

    /**
     * Unpacks Halo Core packed 24-bit words:
     * every 12 bytes = 3 x big-endian 32-bit registers -> 4 x 24-bit DSP words.
     */
    fun unpackHalo24(bytes: ByteArray, offset: Int, length: Int): IntArray {
        val safeLen = length.coerceAtLeast(0).coerceAtMost((bytes.size - offset).coerceAtLeast(0))
        val quads = safeLen / 12
        val out = IntArray(quads * 4)
        var inOff = offset
        var outIdx = 0
        for (q in 0 until quads) {
            val r0 = readU32Be(bytes, inOff)
            val r1 = readU32Be(bytes, inOff + 4)
            val r2 = readU32Be(bytes, inOff + 8)
            out[outIdx++] = r0 and 0xFF_FFFF
            out[outIdx++] = ((r0 ushr 24) and 0xFF) or ((r1 and 0xFFFF) shl 8)
            out[outIdx++] = ((r1 ushr 16) and 0xFFFF) or ((r2 and 0xFF) shl 16)
            out[outIdx++] = (r2 ushr 8) and 0xFF_FFFF
            inOff += 12
        }
        return out
    }

    /**
     * Packs 4 x 24-bit Halo DSP words back into 12 bytes (3 x big-endian 32-bit registers).
     */
    fun packHalo24Quad(w0: Int, w1: Int, w2: Int, w3: Int, dst: ByteArray, dstOffset: Int) {
        val r0 = (w0 and 0xFF_FFFF) or ((w1 and 0xFF) shl 24)
        val r1 = ((w1 ushr 8) and 0xFFFF) or ((w2 and 0xFFFF) shl 16)
        val r2 = ((w2 ushr 16) and 0xFF) or ((w3 and 0xFF_FFFF) shl 8)
        writeU32Be(dst, dstOffset, r0)
        writeU32Be(dst, dstOffset + 4, r1)
        writeU32Be(dst, dstOffset + 8, r2)
    }

    private fun parseHaloIdHeader(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        nextRegion: WmfwRegionSummary?,
    ): WmfwHaloIdHeader? {
        var words = unpackHalo24(bytes, offset, length)
        if (words.size < 10) return null
        val nAlgs = words[9]
        if (nAlgs in 0..512) {
            val expectedPackedBytes = (11 + nAlgs * 6) * 3
            if (expectedPackedBytes > length && nextRegion != null &&
                nextRegion.type == REGION_ADSP2_XM && nextRegion.lengthBytes >= 4
            ) {
                // Handle --nopad split HALO_ID_HDR (even nAlgs moves last ym_base/ym_size + 0xBEDEAD to XM block).
                val tailCount = nextRegion.lengthBytes / 4
                val tail = IntArray(tailCount) { i ->
                    readU32Be(bytes, nextRegion.payloadOffset + i * 4) and 0xFF_FFFF
                }
                val merged = IntArray(words.size + tail.size)
                words.copyInto(merged, 0)
                tail.copyInto(merged, words.size)
                words = merged
            }
        }
        val algs = mutableListOf<WmfwAlgRegion>()
        if (nAlgs in 0..512) {
            for (i in 0 until nAlgs) {
                val base = 10 + i * 6
                if (base + 6 > words.size) break
                if (words[base] == ALG_LIST_TERMINATOR) break
                val verRaw = words[base + 1]
                algs += WmfwAlgRegion(
                    algId = words[base],
                    versionRaw = verRaw,
                    versionText = formatVersionTriplet(verRaw),
                    xmBase = words[base + 2],
                    xmSize = words[base + 3],
                    ymBase = words[base + 4],
                    ymSize = words[base + 5],
                )
            }
        }
        val fwVer = words[4]
        return WmfwHaloIdHeader(
            coreId = words[0],
            blockRev = words[1],
            vendorId = words[2],
            fwId = words[3],
            fwVerRaw = fwVer,
            fwVerText = formatVersionTriplet(fwVer),
            xmBase = words[5],
            xmSize = words[6],
            ymBase = words[7],
            ymSize = words[8],
            algorithms = algs,
        )
    }

    private fun parseAdsp2IdHeader(bytes: ByteArray, offset: Int, length: Int): WmfwAdspIdHeader? {
        val nWords = length / 4
        if (nWords < 8) return null
        val words = IntArray(nWords) { i -> readU32Be(bytes, offset + i * 4) }
        val nAlgs = words[7]
        val algs = mutableListOf<WmfwAlgRegion>()
        if (nAlgs in 0..512) {
            for (i in 0 until nAlgs) {
                val base = 8 + i * 5
                if (base + 5 > words.size) break
                if (words[base] == ALG_LIST_TERMINATOR) break
                val verRaw = words[base + 1]
                algs += WmfwAlgRegion(
                    algId = words[base],
                    versionRaw = verRaw,
                    versionText = formatVersionTriplet(verRaw),
                    xmBase = words[base + 3],
                    xmSize = 0,
                    ymBase = words[base + 4],
                    ymSize = 0,
                )
            }
        }
        val fwVer = words[3]
        return WmfwAdspIdHeader(
            coreId = words[0],
            coreRev = words[1],
            fwId = words[2],
            fwVerRaw = fwVer,
            fwVerText = formatVersionTriplet(fwVer),
            zmBase = words[4],
            xmOrDmBase = words[5],
            ymBase = words[6],
            algorithms = algs,
        )
    }

    private fun parseAdsp1IdHeader(bytes: ByteArray, offset: Int, length: Int): WmfwAdspIdHeader? {
        val nWords = length / 4
        if (nWords < 7) return null
        val words = IntArray(nWords) { i -> readU32Be(bytes, offset + i * 4) }
        val nAlgs = words[6]
        val algs = mutableListOf<WmfwAlgRegion>()
        if (nAlgs in 0..512) {
            for (i in 0 until nAlgs) {
                val base = 7 + i * 4
                if (base + 4 > words.size) break
                if (words[base] == ALG_LIST_TERMINATOR) break
                val verRaw = words[base + 1]
                algs += WmfwAlgRegion(
                    algId = words[base],
                    versionRaw = verRaw,
                    versionText = formatVersionTriplet(verRaw),
                    xmBase = words[base + 3],
                    xmSize = 0,
                    ymBase = 0,
                    ymSize = 0,
                )
            }
        }
        val fwVer = words[3]
        return WmfwAdspIdHeader(
            coreId = words[0],
            coreRev = words[1],
            fwId = words[2],
            fwVerRaw = fwVer,
            fwVerText = formatVersionTriplet(fwVer),
            zmBase = words[4],
            xmOrDmBase = words[5],
            ymBase = 0,
            algorithms = algs,
        )
    }

    private fun parseAlgorithmData(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        formatVer: Int,
    ): WmfwAlgControlBlock? {
        val end = offset + length
        var cur = offset
        if (end - cur < 8) return null

        val algId = readU32Le(bytes, cur)
        cur += 4

        val algName: String
        val algDescr: String
        val nCoeff: Int

        if (formatVer <= 1) {
            if (end - cur < 256 + 256 + 4) return null
            algName = decodeNullTrimmedUtf8(bytes, cur, 256)
            cur += 256
            algDescr = decodeNullTrimmedUtf8(bytes, cur, 256)
            cur += 256
            nCoeff = readU32Le(bytes, cur)
            cur += 4
        } else {
            val nameRes = readAlignedString(bytes, cur, end, prefixBytes = 1) ?: return null
            algName = nameRes.first
            cur = nameRes.second
            val descRes = readAlignedString(bytes, cur, end, prefixBytes = 2) ?: return null
            algDescr = descRes.first
            cur = descRes.second
            if (end - cur < 4) return null
            nCoeff = readU32Le(bytes, cur)
            cur += 4
        }

        if (nCoeff < 0 || nCoeff > 4096) return null
        val controls = mutableListOf<WmfwControlDef>()
        for (i in 0 until nCoeff) {
            if (end - cur < 8) break
            val ctlOff = readU16Le(bytes, cur)
            val memType = readU16Le(bytes, cur + 2)
            val blkSize = readU32Le(bytes, cur + 4)
            cur += 8
            if (blkSize < 0 || blkSize > end - cur) break
            val nextCur = cur + blkSize

            val shortName: String
            val fullName: String
            val descr: String
            var p = cur
            if (formatVer <= 1) {
                if (nextCur - p < 256 + 256 + 8) break
                shortName = decodeNullTrimmedUtf8(bytes, p, 256)
                fullName = shortName
                p += 256
                descr = decodeNullTrimmedUtf8(bytes, p, 256)
                p += 256
            } else {
                val sRes = readAlignedString(bytes, p, nextCur, prefixBytes = 1) ?: break
                shortName = sRes.first
                p = sRes.second
                val fRes = readAlignedString(bytes, p, nextCur, prefixBytes = 1) ?: break
                fullName = fRes.first
                p = fRes.second
                val dRes = readAlignedString(bytes, p, nextCur, prefixBytes = 2) ?: break
                descr = dRes.first
                p = dRes.second
            }

            if (nextCur - p < 8) break
            val ctlType = readU16Le(bytes, p)
            val flags = readU16Le(bytes, p + 2)
            val dataLen = readU32Le(bytes, p + 4)

            controls += WmfwControlDef(
                offset = ctlOff,
                memType = memType,
                shortName = shortName,
                fullName = fullName.ifBlank { shortName },
                description = descr,
                ctlType = ctlType,
                flags = flags,
                lengthBytes = dataLen,
            )
            cur = nextCur
        }

        return WmfwAlgControlBlock(
            algId = algId,
            algName = algName,
            description = algDescr,
            controls = controls,
        )
    }

    private fun readAlignedString(
        bytes: ByteArray,
        start: Int,
        end: Int,
        prefixBytes: Int,
    ): Pair<String, Int>? {
        if (end - start < prefixBytes) return null
        val strLen = if (prefixBytes == 1) {
            bytes[start].toInt() and 0xFF
        } else {
            readU16Le(bytes, start)
        }
        val total = (prefixBytes + strLen + 3) and 3.inv()
        if (total < prefixBytes + strLen || end - start < total) return null
        val value = if (strLen == 0) "" else decodeNullTrimmedUtf8(bytes, start + prefixBytes, strLen)
        return value to (start + total)
    }

    internal fun decodeNullTrimmedUtf8(bytes: ByteArray, offset: Int, length: Int): String {
        val safeLen = length.coerceAtLeast(0).coerceAtMost((bytes.size - offset).coerceAtLeast(0))
        var actualEnd = offset + safeLen
        while (actualEnd > offset && bytes[actualEnd - 1] == 0.toByte()) {
            actualEnd--
        }
        if (actualEnd <= offset) return ""
        return String(bytes, offset, actualEnd - offset, Charsets.UTF_8).trim()
    }

    internal fun readU16Le(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)

    internal fun readU32Le(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

    internal fun readU64Le(bytes: ByteArray, off: Int): Long {
        val lo = readU32Le(bytes, off).toLong() and 0xFFFF_FFFFL
        val hi = readU32Le(bytes, off + 4).toLong() and 0xFFFF_FFFFL
        return lo or (hi shl 32)
    }

    internal fun readU32Be(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0xFF) shl 24) or
            ((bytes[off + 1].toInt() and 0xFF) shl 16) or
            ((bytes[off + 2].toInt() and 0xFF) shl 8) or
            (bytes[off + 3].toInt() and 0xFF)

    internal fun writeU32Be(bytes: ByteArray, off: Int, value: Int) {
        bytes[off] = ((value ushr 24) and 0xFF).toByte()
        bytes[off + 1] = ((value ushr 16) and 0xFF).toByte()
        bytes[off + 2] = ((value ushr 8) and 0xFF).toByte()
        bytes[off + 3] = (value and 0xFF).toByte()
    }
}
