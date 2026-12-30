package com.nlsound.core.smartpa.codec.cirrus

import com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import com.nlsound.core.smartpa.verify.AmpVerificationReport
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

data class CirrusLabSuitePassport(
    val amplifierModel: String = "",
    val amplifierGainDb: Double? = null,
    val clientName: String = "",
    val clientVersion: String = "",
    val clientTuningName: String = "",
    val signalChain: String = "",
    val signalChainVersion: String = "",
    val featureBlocks: List<String> = emptyList(),
    val platform: String = "",
    val platformId: Int? = null,
    val sampleRateHz: Int? = null,
    val internalBufferSize: Int? = null,
    val mixType: String = "",
    val deployGroup: String = "",
    val projectId: String = "",
    val tuningId: String = "",
    val snapshotId: String = "",
    val checksum: String = "",
    // SoundClear Studio / VECO (CS35L54 / CS35L56 / CS35L63) fields
    val deviceName: String = "",
    val firmwareName: String = "",
    val bspVersion: String = "",
    val projectPath: String = "",
    val timestamp: String = "",
    val extraSettings: Map<String, String> = emptyMap(),
)

data class WmdrCsplHeader(
    val totalWords: Int,
    val platformId: Int,
    val sampleRateHz: Int,
    val bufferSize: Int,
)

data class WmdrMatchedControl(
    val itemIndex: Int,
    val control: WmfwControlDef,
    val algName: String,
    val isPackedHalo: Boolean,
    val relativeWordOffset: Int,
    val byteOffsetInItem: Int,
    val rawIntValue: Int?,
    val rawBytesHex: String,
)

data class WmdrBlockItem(
    val index: Int,
    val headerOffset: Int,
    val payloadOffset: Int,
    val rawType: Int,
    val effectiveMemType: Int,
    val effectiveOffset: Int,
    val isLongOffset: Boolean,
    val algId: Int,
    val algVerRaw: Int,
    val algVerText: String,
    val lengthBytes: Int,
    val textValue: String? = null,
    val csplHeader: WmdrCsplHeader? = null,
    val matchedControls: List<WmdrMatchedControl> = emptyList(),
    val headHex: String = "",
)

data class WmdrParsed(
    val sourcePath: String = "",
    val headerLen: Int = 0,
    val formatVersion: Int = 0,
    val fwRevisionRaw: Int = 0,
    val tuningVerText: String = "",
    val coreType: Int = 0,
    val coreName: String = "",
    val coreRev: Int = 0,
    val nameText: String = "",
    val infoTexts: List<String> = emptyList(),
    val passport: CirrusLabSuitePassport? = null,
    val blocks: List<WmdrBlockItem> = emptyList(),
    val valid: Boolean = false,
    val error: String = "",
)

/**
 * Lossless parser, validator, LabSuite & SoundClear Studio JSON passport decoder, and targeted patcher
 * for Cirrus Logic / Wolfson `WMDR` coefficient `.bin` containers.
 */
object CirrusWmdrCodec {
    const val MAGIC = "WMDR"

    const val TYPE_ABSOLUTE = 0xF000
    const val TYPE_METADATA = 0xFC00
    const val TYPE_NAME_TEXT = 0xFE00
    const val TYPE_INFO_TEXT = 0xFF00

    const val TYPE_ADSP2_XM_LONG = 0xF405
    const val TYPE_ADSP2_YM_LONG = 0xF406
    const val TYPE_HALO_XM_PACKED_LONG = 0xF411
    const val TYPE_HALO_YM_PACKED_LONG = 0xF412
    const val TYPE_HALO_XM_U32_LONG = 0xF421
    const val TYPE_HALO_YM_U32_LONG = 0xF422

    const val CSPL_ALG_ID = 0x0000CD

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }
    private val U32_KEY_REGEX = Regex("""^@(\d+):u32:(\d+)$""")
    private val H24_KEY_REGEX = Regex("""^@(\d+):h24:(\d+)$""")
    private val BYTES_KEY_REGEX = Regex("""^@(\d+):bytes:(\d+)$""")
    private val MODEL_TOKEN_REGEX = Regex("""\b(CS(?:35|40)L\d+[A-Z0-9]*)\b""", RegexOption.IGNORE_CASE)

    private val XM_TYPES = setOf(
        CirrusWmfwCodec.REGION_ADSP2_XM,
        CirrusWmfwCodec.REGION_HALO_XM_PACKED,
        CirrusWmfwCodec.REGION_HALO_XM_U32,
    )
    private val YM_TYPES = setOf(
        CirrusWmfwCodec.REGION_ADSP2_YM,
        CirrusWmfwCodec.REGION_HALO_YM_PACKED,
        CirrusWmfwCodec.REGION_HALO_YM_U32,
    )

    private val SOUND_CLEAR_SETTING_KEYS = listOf(
        "Headroom dB",
        "Vmon scaling",
        "Imon scaling",
        "deployMode",
        "Ultrasonic mode",
        "Voltage 0DB",
        "Input Conditioning enable",
        "posture switching time constant",
    )

    fun isWmdrMagic(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 'W'.code.toByte() &&
            bytes[1] == 'M'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'R'.code.toByte()

    fun itemTypeName(rawType: Int): String = when (rawType) {
        TYPE_NAME_TEXT -> "NAME_TEXT"
        TYPE_INFO_TEXT -> "INFO_TEXT"
        TYPE_METADATA -> "METADATA"
        TYPE_ABSOLUTE -> "ABSOLUTE"
        TYPE_ADSP2_XM_LONG -> "XM_LONG"
        TYPE_ADSP2_YM_LONG -> "YM_LONG"
        TYPE_HALO_XM_PACKED_LONG -> "HALO_XM_PACKED_LONG"
        TYPE_HALO_YM_PACKED_LONG -> "HALO_YM_PACKED_LONG"
        TYPE_HALO_XM_U32_LONG -> "HALO_XM_U32_LONG"
        TYPE_HALO_YM_U32_LONG -> "HALO_YM_U32_LONG"
        else -> CirrusWmfwCodec.regionTypeName(rawType)
    }

    fun parse(
        bytes: ByteArray,
        sourcePath: String = "",
        wmfwControlsByAlgId: Map<Int, WmfwAlgControlBlock> = emptyMap(),
        algRegionsByAlgId: Map<Int, WmfwAlgRegion> = emptyMap(),
    ): WmdrParsed {
        if (bytes.size < 16) {
            return WmdrParsed(
                sourcePath = sourcePath,
                valid = false,
                error = "WMDR too small (${bytes.size} B < 16 B)",
            )
        }
        if (!isWmdrMagic(bytes)) {
            return WmdrParsed(
                sourcePath = sourcePath,
                valid = false,
                error = "Invalid WMDR magic",
            )
        }

        val headerLen = CirrusWmfwCodec.readU32Le(bytes, 4)
        if (headerLen < 16 || headerLen > bytes.size) {
            return WmdrParsed(
                sourcePath = sourcePath,
                headerLen = headerLen,
                valid = false,
                error = "WMDR header length out of bounds ($headerLen vs ${bytes.size})",
            )
        }

        val verWord = CirrusWmfwCodec.readU32Le(bytes, 8)
        val formatVer = bytes[11].toInt() and 0xFF
        val fwRevisionRaw = verWord and 0x00FF_FFFF
        val tuningVerText = CirrusWmfwCodec.formatVersionTriplet(fwRevisionRaw)
        val coreRev = bytes[14].toInt() and 0xFF
        val coreType = bytes[15].toInt() and 0xFF
        val coreName = CirrusWmfwCodec.coreTypeName(coreType)

        if (formatVer !in 1..3) {
            return WmdrParsed(
                sourcePath = sourcePath,
                headerLen = headerLen,
                formatVersion = formatVer,
                fwRevisionRaw = fwRevisionRaw,
                tuningVerText = tuningVerText,
                coreType = coreType,
                coreName = coreName,
                coreRev = coreRev,
                valid = false,
                error = "Unsupported WMDR format version: $formatVer",
            )
        }

        var nameText = ""
        val infoTexts = mutableListOf<String>()
        var passport: CirrusLabSuitePassport? = null
        val blocks = mutableListOf<WmdrBlockItem>()

        var pos = headerLen
        var itemIdx = 0
        while (pos < bytes.size) {
            if (bytes.size - pos < 20) {
                return WmdrParsed(
                    sourcePath = sourcePath,
                    headerLen = headerLen,
                    formatVersion = formatVer,
                    fwRevisionRaw = fwRevisionRaw,
                    tuningVerText = tuningVerText,
                    coreType = coreType,
                    coreName = coreName,
                    coreRev = coreRev,
                    nameText = nameText,
                    infoTexts = infoTexts,
                    passport = passport,
                    blocks = blocks,
                    valid = false,
                    error = "Truncated WMDR item header at offset $pos",
                )
            }

            val off16 = CirrusWmfwCodec.readU16Le(bytes, pos)
            val rawType = CirrusWmfwCodec.readU16Le(bytes, pos + 2)
            val algId = CirrusWmfwCodec.readU32Le(bytes, pos + 4)
            val algVerRaw = CirrusWmfwCodec.readU32Le(bytes, pos + 8)
            val off32 = CirrusWmfwCodec.readU32Le(bytes, pos + 12)
            val len = CirrusWmfwCodec.readU32Le(bytes, pos + 16)
            val payloadOff = pos + 20

            if (len < 0 || len > bytes.size - payloadOff) {
                return WmdrParsed(
                    sourcePath = sourcePath,
                    headerLen = headerLen,
                    formatVersion = formatVer,
                    fwRevisionRaw = fwRevisionRaw,
                    tuningVerText = tuningVerText,
                    coreType = coreType,
                    coreName = coreName,
                    coreRev = coreRev,
                    nameText = nameText,
                    infoTexts = infoTexts,
                    passport = passport,
                    blocks = blocks,
                    valid = false,
                    error = "WMDR block[$itemIdx] length out of bounds (len=$len, avail=${bytes.size - payloadOff})",
                )
            }

            val isLong = rawType == TYPE_ADSP2_XM_LONG ||
                rawType == TYPE_ADSP2_YM_LONG ||
                rawType == TYPE_HALO_XM_PACKED_LONG ||
                rawType == TYPE_HALO_YM_PACKED_LONG ||
                rawType == TYPE_HALO_XM_U32_LONG ||
                rawType == TYPE_HALO_YM_U32_LONG
            val effectiveMemType = if (isLong) (rawType and 0xFF) else rawType
            val effectiveOffset = if (isLong) off32 else off16
            val algVerText = CirrusWmfwCodec.formatVersionTriplet(algVerRaw ushr 8)

            var textValue: String? = null
            var csplHeader: WmdrCsplHeader? = null
            val matchedControls = mutableListOf<WmdrMatchedControl>()

            when (rawType) {
                TYPE_NAME_TEXT -> {
                    val txt = CirrusWmfwCodec.decodeNullTrimmedUtf8(bytes, payloadOff, len)
                    textValue = txt
                    if (nameText.isEmpty() && txt.isNotEmpty()) nameText = txt
                }
                TYPE_INFO_TEXT -> {
                    val txt = CirrusWmfwCodec.decodeNullTrimmedUtf8(bytes, payloadOff, len)
                    textValue = txt
                    if (txt.isNotEmpty()) infoTexts += txt
                }
                TYPE_METADATA -> {
                    val txt = CirrusWmfwCodec.decodeNullTrimmedUtf8(bytes, payloadOff, len)
                    textValue = txt
                    if (passport == null) {
                        passport = parseLabSuitePassport(txt)
                    }
                }
                else -> {
                    if (algId == CSPL_ALG_ID &&
                        effectiveMemType == CirrusWmfwCodec.REGION_HALO_YM_PACKED &&
                        effectiveOffset == 0x0134 &&
                        len >= 48
                    ) {
                        val words = CirrusWmfwCodec.unpackHalo24(bytes, payloadOff, 48)
                        if (words.size >= 11 && words[9] in 8000..192000 && words[10] in 1..1024) {
                            csplHeader = WmdrCsplHeader(
                                totalWords = words[0],
                                platformId = words[3],
                                sampleRateHz = words[9],
                                bufferSize = words[10],
                            )
                        }
                    }

                    val algBlock = wmfwControlsByAlgId[algId]
                    if (algBlock != null && isMatchableMemoryType(effectiveMemType)) {
                        matchControlsInBlock(
                            bytes = bytes,
                            payloadOff = payloadOff,
                            len = len,
                            itemIdx = itemIdx,
                            coreType = coreType,
                            effectiveMemType = effectiveMemType,
                            effectiveOffset = effectiveOffset,
                            algId = algId,
                            algBlock = algBlock,
                            algRegion = algRegionsByAlgId[algId],
                            out = matchedControls,
                        )
                    }
                }
            }

            blocks += WmdrBlockItem(
                index = itemIdx,
                headerOffset = pos,
                payloadOffset = payloadOff,
                rawType = rawType,
                effectiveMemType = effectiveMemType,
                effectiveOffset = effectiveOffset,
                isLongOffset = isLong,
                algId = algId,
                algVerRaw = algVerRaw,
                algVerText = algVerText,
                lengthBytes = len,
                textValue = textValue,
                csplHeader = csplHeader,
                matchedControls = matchedControls,
                headHex = if (textValue == null) formatHex(bytes, payloadOff, minOf(len, 16)) else "",
            )

            val paddedLen = (len + 3) and 3.inv()
            val nextPos = payloadOff + paddedLen
            if (nextPos <= pos) {
                return WmdrParsed(
                    sourcePath = sourcePath,
                    headerLen = headerLen,
                    formatVersion = formatVer,
                    fwRevisionRaw = fwRevisionRaw,
                    tuningVerText = tuningVerText,
                    coreType = coreType,
                    coreName = coreName,
                    coreRev = coreRev,
                    nameText = nameText,
                    infoTexts = infoTexts,
                    passport = passport,
                    blocks = blocks,
                    valid = false,
                    error = "WMDR block[$itemIdx] offset overflow",
                )
            }
            pos = nextPos
            itemIdx++
        }

        return WmdrParsed(
            sourcePath = sourcePath,
            headerLen = headerLen,
            formatVersion = formatVer,
            fwRevisionRaw = fwRevisionRaw,
            tuningVerText = tuningVerText,
            coreType = coreType,
            coreName = coreName,
            coreRev = coreRev,
            nameText = nameText,
            infoTexts = infoTexts,
            passport = passport,
            blocks = blocks,
            valid = true,
        )
    }

    private fun isMatchableMemoryType(memType: Int): Boolean =
        memType in XM_TYPES ||
            memType in YM_TYPES ||
            memType == CirrusWmfwCodec.REGION_ADSP1_DM ||
            memType == CirrusWmfwCodec.REGION_ADSP1_ZM

    /**
     * Exact kernel `cs_dsp.c` `region_to_reg()` offset matching:
     * - Halo packed (0x11 / 0x12): `reg = ((algBase + word) * 3) & ~3`
     * - Halo unpacked (0x05 / 0x06 / 0x21 / 0x22): `byteOff = ctl.offset * 4 - effectiveOffset`
     * - ADSP1/ADSP2 (0x03..0x06): `reg = base + word * 2`, so `relWord = ctl.offset - effectiveOffset / 2`
     */
    private fun matchControlsInBlock(
        bytes: ByteArray,
        payloadOff: Int,
        len: Int,
        itemIdx: Int,
        coreType: Int,
        effectiveMemType: Int,
        effectiveOffset: Int,
        algId: Int,
        algBlock: WmfwAlgControlBlock,
        algRegion: WmfwAlgRegion?,
        out: MutableList<WmdrMatchedControl>,
    ) {
        val isPacked = effectiveMemType == CirrusWmfwCodec.REGION_HALO_XM_PACKED ||
            effectiveMemType == CirrusWmfwCodec.REGION_HALO_YM_PACKED

        if (isPacked) {
            val isXm = effectiveMemType == CirrusWmfwCodec.REGION_HALO_XM_PACKED
            val algMemBase = algRegion?.let { if (isXm) it.xmBase else it.ymBase } ?: 0
            val algRegBase = (algMemBase * 3) and 3.inv()
            val blkReg = algRegBase + effectiveOffset
            val wApprox = (blkReg / 3) - algMemBase
            var startWord: Int? = null
            for (cand in (wApprox - 4).coerceAtLeast(0)..(wApprox + 4)) {
                if ((((algMemBase + cand) * 3) and 3.inv()) == blkReg) {
                    if (((algMemBase + cand) and 3) == 0 || startWord == null) {
                        startWord = cand
                        if (((algMemBase + cand) and 3) == 0) break
                    }
                }
            }
            val baseWord = startWord ?: return
            val unpacked = CirrusWmfwCodec.unpackHalo24(bytes, payloadOff, len)
            for (ctl in algBlock.controls) {
                if (!memTypesCompatible(effectiveMemType, ctl.memType)) continue
                val relWord = ctl.offset - baseWord
                val wordLen = ((ctl.lengthBytes + 3) / 4).coerceAtLeast(1)
                if (relWord >= 0 && relWord + wordLen <= unpacked.size) {
                    val scalar = if (ctl.lengthBytes == 4) unpacked[relWord] else null
                    val hex = if (ctl.lengthBytes == 4) {
                        "0x" + unpacked[relWord].toString(16).padStart(6, '0')
                    } else {
                        unpacked.sliceArray(relWord until (relWord + minOf(wordLen, 4)))
                            .joinToString(" ") { it.toString(16).padStart(6, '0') }
                    }
                    out += WmdrMatchedControl(
                        itemIndex = itemIdx,
                        control = ctl,
                        algName = algBlock.algName,
                        isPackedHalo = true,
                        relativeWordOffset = relWord,
                        byteOffsetInItem = (relWord / 4) * 12,
                        rawIntValue = scalar,
                        rawBytesHex = hex,
                    )
                }
            }
            return
        }

        if (coreType == CirrusWmfwCodec.CORE_HALO) {
            for (ctl in algBlock.controls) {
                if (!memTypesCompatible(effectiveMemType, ctl.memType)) continue
                val byteOff = ctl.offset * 4 - effectiveOffset
                if (byteOff >= 0 && ctl.lengthBytes > 0 && byteOff + ctl.lengthBytes <= len) {
                    val absOff = payloadOff + byteOff
                    val scalar = if (ctl.lengthBytes == 4) CirrusWmfwCodec.readU32Be(bytes, absOff) else null
                    val hex = formatHex(bytes, absOff, minOf(ctl.lengthBytes, 16))
                    out += WmdrMatchedControl(
                        itemIndex = itemIdx,
                        control = ctl,
                        algName = algBlock.algName,
                        isPackedHalo = false,
                        relativeWordOffset = byteOff / 4,
                        byteOffsetInItem = byteOff,
                        rawIntValue = scalar,
                        rawBytesHex = hex,
                    )
                }
            }
        } else {
            if ((effectiveOffset and 1) != 0) return
            val baseWord = effectiveOffset / 2
            for (ctl in algBlock.controls) {
                if (!memTypesCompatible(effectiveMemType, ctl.memType)) continue
                val relWord = ctl.offset - baseWord
                val byteOff = relWord * 4
                if (relWord >= 0 && ctl.lengthBytes > 0 && byteOff + ctl.lengthBytes <= len) {
                    val absOff = payloadOff + byteOff
                    val scalar = if (ctl.lengthBytes == 4) CirrusWmfwCodec.readU32Be(bytes, absOff) else null
                    val hex = formatHex(bytes, absOff, minOf(ctl.lengthBytes, 16))
                    out += WmdrMatchedControl(
                        itemIndex = itemIdx,
                        control = ctl,
                        algName = algBlock.algName,
                        isPackedHalo = false,
                        relativeWordOffset = relWord,
                        byteOffsetInItem = byteOff,
                        rawIntValue = scalar,
                        rawBytesHex = hex,
                    )
                }
            }
        }
    }

    fun verify(path: String, bytes: ByteArray): AmpVerificationReport {
        val parsed = parse(bytes, sourcePath = path)
        return AmpVerificationReport(
            ok = parsed.valid,
            family = AmpFamily.CIRRUS_CS35L,
            filePath = path,
            formatTag = if (parsed.formatVersion > 0) "WMDR v${parsed.formatVersion}" else "WMDR",
            sizeBytes = bytes.size,
            checksumValid = null,
            error = parsed.error,
        )
    }

    fun applyOperations(
        targetPath: String,
        stockBytes: ByteArray,
        ops: List<AmpBinaryOperation>,
    ): AmpBinaryApplyOutcome {
        val parsed = parse(stockBytes, sourcePath = targetPath)
        if (!parsed.valid) {
            return AmpBinaryApplyOutcome.Failed(parsed.error.ifBlank { "Invalid WMDR container" })
        }

        val patched = stockBytes.copyOf()
        val warnings = mutableListOf<String>()
        val diffParts = mutableListOf<String>()
        var modified = false

        val highLevelDspOps = ops.filter {
            it.enabled && (
                it.key.startsWith("bqfb:") ||
                    it.key.startsWith("sb:") ||
                    it.key.startsWith("ls:") ||
                    it.key.startsWith("fir:") ||
                    it.key.startsWith("pe_u32:") ||
                    it.key.startsWith("pe_f32:")
                )
        }
        if (highLevelDspOps.isNotEmpty()) {
            val (dspApplied, dspNotes) = CirrusCsplDspCodec.applyDspOperationsInPlace(
                wmdr = parsed,
                workingBytes = patched,
                ops = highLevelDspOps,
                sourcePath = targetPath,
            )
            if (dspApplied > 0 && !patched.contentEquals(stockBytes)) {
                modified = true
                diffParts += dspNotes
            }
        }

        for (op in ops) {
            if (!op.enabled) continue
            if (op.key.startsWith("bqfb:") ||
                op.key.startsWith("sb:") ||
                op.key.startsWith("ls:") ||
                op.key.startsWith("fir:") ||
                op.key.startsWith("pe_u32:") ||
                op.key.startsWith("pe_f32:")
            ) {
                continue
            }
            if (op.kind != AmpBinaryOpKind.SET_DSP_PARAM &&
                op.kind != AmpBinaryOpKind.SET_REGISTER &&
                op.kind != AmpBinaryOpKind.SET_BITFIELD &&
                op.kind != AmpBinaryOpKind.SET_COEFF_BLOCK
            ) {
                warnings += "Unsupported op kind ${op.kind} for ${op.key}"
                continue
            }

            U32_KEY_REGEX.matchEntire(op.key)?.let { m ->
                val itemIdx = m.groupValues[1].toIntOrNull()
                val byteOff = m.groupValues[2].toIntOrNull()
                val intVal = op.intValue?.toInt()
                val blk = itemIdx?.let { parsed.blocks.getOrNull(it) }
                if (blk == null || byteOff == null || intVal == null || byteOff < 0 || byteOff + 4 > blk.lengthBytes) {
                    warnings += "Out-of-bounds u32 op ${op.key}"
                    return@let
                }
                val absOff = blk.payloadOffset + byteOff
                val prev = CirrusWmfwCodec.readU32Be(patched, absOff)
                if (prev != intVal) {
                    CirrusWmfwCodec.writeU32Be(patched, absOff, intVal)
                    modified = true
                    diffParts += "${op.key}: 0x${prev.toUInt().toString(16)} -> 0x${intVal.toUInt().toString(16)}"
                }
                continue
            }

            H24_KEY_REGEX.matchEntire(op.key)?.let { m ->
                val itemIdx = m.groupValues[1].toIntOrNull()
                val wordIdx = m.groupValues[2].toIntOrNull()
                val intVal = op.intValue?.toInt()
                val blk = itemIdx?.let { parsed.blocks.getOrNull(it) }
                if (blk == null || wordIdx == null || intVal == null || wordIdx < 0) {
                    warnings += "Invalid h24 op ${op.key}"
                    return@let
                }
                val quadOff = blk.payloadOffset + (wordIdx / 4) * 12
                if (quadOff + 12 > blk.payloadOffset + blk.lengthBytes) {
                    warnings += "Out-of-bounds h24 op ${op.key}"
                    return@let
                }
                val quadWords = CirrusWmfwCodec.unpackHalo24(patched, quadOff, 12)
                val lane = wordIdx % 4
                val prev = quadWords[lane]
                val next = intVal and 0xFF_FFFF
                if (prev != next) {
                    quadWords[lane] = next
                    CirrusWmfwCodec.packHalo24Quad(
                        quadWords[0],
                        quadWords[1],
                        quadWords[2],
                        quadWords[3],
                        patched,
                        quadOff,
                    )
                    modified = true
                    diffParts += "${op.key}: 0x${prev.toString(16)} -> 0x${next.toString(16)}"
                }
                continue
            }

            BYTES_KEY_REGEX.matchEntire(op.key)?.let { m ->
                val itemIdx = m.groupValues[1].toIntOrNull()
                val byteOff = m.groupValues[2].toIntOrNull()
                val rawBytes = parseHexBytes(op.bytesHex.orEmpty())
                val blk = itemIdx?.let { parsed.blocks.getOrNull(it) }
                if (blk == null || byteOff == null || rawBytes == null || rawBytes.isEmpty() ||
                    byteOff < 0 || byteOff + rawBytes.size > blk.lengthBytes
                ) {
                    warnings += "Invalid bytes op ${op.key}"
                    return@let
                }
                val absOff = blk.payloadOffset + byteOff
                var changed = false
                for (i in rawBytes.indices) {
                    if (patched[absOff + i] != rawBytes[i]) {
                        patched[absOff + i] = rawBytes[i]
                        changed = true
                    }
                }
                if (changed) {
                    modified = true
                    diffParts += "${op.key}: ${rawBytes.size}B"
                }
                continue
            }

            warnings += "Unrecognized WMDR op key: ${op.key}"
        }

        val postVerify = verify(targetPath, patched)
        if (!postVerify.ok) {
            return AmpBinaryApplyOutcome.Failed("Post-patch WMDR verification failed: ${postVerify.error}")
        }

        return AmpBinaryApplyOutcome.Applied(
            patchedBytes = patched,
            modified = modified,
            summaryDiff = diffParts.joinToString("; "),
            warnings = warnings,
        )
    }

    private fun memTypesCompatible(blockMemType: Int, controlMemType: Int): Boolean {
        if (blockMemType == controlMemType) return true
        if (blockMemType in XM_TYPES && controlMemType in XM_TYPES) return true
        if (blockMemType in YM_TYPES && controlMemType in YM_TYPES) return true
        return false
    }

    private fun parseLabSuitePassport(raw: String): CirrusLabSuitePassport? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith('{') || !trimmed.endsWith('}')) return null
        val obj = runCatching { jsonParser.parseToJsonElement(trimmed) as? JsonObject }.getOrNull() ?: return null
        fun str(key: String): String = (obj[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        fun intVal(key: String): Int? = (obj[key] as? JsonPrimitive)?.intOrNull
        fun dblVal(key: String): Double? = (obj[key] as? JsonPrimitive)?.doubleOrNull

        val modelRaw = str("amplifier_model")
        val client = str("client_name")
        val chain = str("signal_chain")
        val device = str("device")
        val firmware = str("firmware")
        if (modelRaw.isEmpty() && client.isEmpty() && chain.isEmpty() && device.isEmpty() && firmware.isEmpty()) {
            return null
        }

        val model = modelRaw.ifBlank {
            MODEL_TOKEN_REGEX.find(firmware)?.groupValues?.get(1)
                ?: MODEL_TOKEN_REGEX.find(device)?.groupValues?.get(1)
                ?: ""
        }

        val featuresRaw = str("feature_blocks")
        val features = if (featuresRaw.isBlank()) {
            emptyList()
        } else {
            featuresRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        }

        val extraSettings = LinkedHashMap<String, String>()
        val projSettings = obj["project_settings"] as? JsonObject
        if (projSettings != null) {
            for (k in SOUND_CLEAR_SETTING_KEYS) {
                val v = (projSettings[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                extraSettings[k] = v
            }
        }

        return CirrusLabSuitePassport(
            amplifierModel = model,
            amplifierGainDb = dblVal("amplifier_gain"),
            clientName = client,
            clientVersion = str("client_version"),
            clientTuningName = str("client_tuning_name"),
            signalChain = chain,
            signalChainVersion = str("signal_chain_version"),
            featureBlocks = features,
            platform = str("platform"),
            platformId = intVal("platform_id"),
            sampleRateHz = intVal("sample_rate"),
            internalBufferSize = intVal("internal_buffer_size"),
            mixType = str("mix_type"),
            deployGroup = str("deploy_group"),
            projectId = str("project_id"),
            tuningId = str("tuning_id"),
            snapshotId = str("snapshot_id"),
            checksum = str("checksum"),
            deviceName = device,
            firmwareName = firmware,
            bspVersion = str("bsp_version"),
            projectPath = str("project"),
            timestamp = str("timestamp"),
            extraSettings = extraSettings,
        )
    }

    private fun formatHex(bytes: ByteArray, offset: Int, length: Int): String {
        val safeLen = length.coerceAtLeast(0).coerceAtMost((bytes.size - offset).coerceAtLeast(0))
        if (safeLen == 0) return ""
        val sb = StringBuilder(safeLen * 3)
        for (i in 0 until safeLen) {
            if (i > 0) sb.append(' ')
            val b = bytes[offset + i].toInt() and 0xFF
            if (b < 0x10) sb.append('0')
            sb.append(b.toString(16))
        }
        return sb.toString()
    }

    private fun parseHexBytes(raw: String): ByteArray? {
        val clean = raw.replace(" ", "").replace(",", "").replace("0x", "").replace("0X", "")
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            val b = clean.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            out[i] = b.toByte()
        }
        return out
    }
}
