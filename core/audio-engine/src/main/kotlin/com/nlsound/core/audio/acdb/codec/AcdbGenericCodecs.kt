package com.nlsound.core.audio.acdb.codec

import com.nlsound.core.audio.acdb.AcdbAudioReachParamPatch
import com.nlsound.core.audio.acdb.AcdbKeyVal
import com.nlsound.core.audio.acdb.AcdbLegacyParamPatch
import com.nlsound.core.audio.acdb.AudioReachCalDomain
import com.nlsound.core.audio.acdb.AudioReachDatabase
import com.nlsound.core.audio.acdb.LegacyCalTable
import com.nlsound.core.audio.acdb.LegacyQcmsnddbDatabase
import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// ============================================================================
// 1. Tier 3 Universal MODULE_ENABLE Codec (`0x08001026`, OEM SKTune, Legacy `*_ENABLE`)
// ============================================================================

object ModuleEnableCodec {
    fun decode(bytes: ByteArray): Boolean {
        require(bytes.size == 4 || bytes.size == 2 || bytes.size == 8) {
            "MODULE_ENABLE requires 2, 4, or 8 bytes, got ${bytes.size}"
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return when (bytes.size) {
            8 -> bb.getInt(4) != 0
            4 -> bb.int != 0
            else -> bb.short.toInt() != 0
        }
    }

    fun decodeVersionPrefix(bytes: ByteArray): Int =
        if (bytes.size == 8) ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(0) else 0

    fun encode(enabled: Boolean, byteWidth: Int = 4, versionPrefix: Int = 0): ByteArray = when (byteWidth) {
        2 -> ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(if (enabled) 1 else 0).array()
        8 -> ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(versionPrefix)
            .putInt(if (enabled) 1 else 0).array()
        else -> ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(if (enabled) 1 else 0).array()
    }
}

// ============================================================================
// 2. Tier 3 Cross-Graph / Cross-Subgraph Blob Cloner
// ============================================================================

object AcdbCrossGraphCloner {

    /**
     * Generates Copy-on-Write [AcdbAudioReachParamPatch] records that clone every matching parameter
     * from `(sourceSubgraphId, sourceInstanceId)` onto `(targetSubgraphId, targetInstanceId)`.
     *
     * When [matchSampleRateFromCkv] is `true`, rate-dependent payloads (such as 48 kHz vs 96 kHz
     * `MSIIR` biquad filter banks or OEM SmartAmp tuning blobs) are matched by `CKV` `sampleRateHz`
     * with automatic fallback to the primary source record.
     */
    fun cloneAudioReachInstanceParams(
        db: AudioReachDatabase,
        sourceSubgraphId: UInt,
        sourceInstanceId: UInt,
        targetSubgraphId: UInt,
        targetInstanceId: UInt,
        paramIdsFilter: Set<UInt>? = null,
        domain: AudioReachCalDomain = AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
        matchSampleRateFromCkv: Boolean = true,
        syncRuntimeModuleTags: Boolean = true,
        sourceExactKeyVector: List<AcdbKeyVal>? = null,
    ): List<AcdbAudioReachParamPatch> {
        val sourceRecords = db.parameters.filter { rec ->
            rec.domain == domain &&
                rec.subgraphId == sourceSubgraphId &&
                rec.instanceId == sourceInstanceId &&
                (paramIdsFilter == null || rec.paramId in paramIdsFilter) &&
                (sourceExactKeyVector == null || rec.keyVector == sourceExactKeyVector)
        }
        if (sourceRecords.isEmpty()) return emptyList()

        val sameInstanceCkvClone = sourceSubgraphId == targetSubgraphId &&
            sourceInstanceId == targetInstanceId &&
            sourceExactKeyVector != null

        val targetRecords = db.parameters.filter { rec ->
            rec.domain == domain &&
                rec.subgraphId == targetSubgraphId &&
                rec.instanceId == targetInstanceId &&
                (paramIdsFilter == null || rec.paramId in paramIdsFilter) &&
                (!sameInstanceCkvClone || rec.keyVector != sourceExactKeyVector)
        }
        if (targetRecords.isEmpty()) return emptyList()

        val sourceByPid = sourceRecords.groupBy { it.paramId }
        val patches = ArrayList<AcdbAudioReachParamPatch>()

        for ((pid, srcList) in sourceByPid) {
            val tgtList = targetRecords.filter { it.paramId == pid }
            if (tgtList.isEmpty()) continue

            if (sameInstanceCkvClone) {
                val srcRec = srcList.first()
                val chosenPayload = db.readPayload(srcRec)
                val srcRate = srcRec.sampleRateHz
                val srcHasRotationKey = srcRec.keyVector.any { it.keyId == 0xEF000000u }
                for (tgt in tgtList) {
                    if (matchSampleRateFromCkv && srcRate != null && tgt.sampleRateHz != null && tgt.sampleRateHz != srcRate) {
                        continue
                    }
                    if (!srcHasRotationKey && tgt.keyVector.any { it.keyId == 0xEF000000u }) {
                        continue
                    }
                    patches += AcdbAudioReachParamPatch(
                        subgraphId = targetSubgraphId,
                        instanceId = targetInstanceId,
                        paramId = pid,
                        newPayload = chosenPayload,
                        targetDomain = domain,
                        exactKeyVector = tgt.keyVector,
                        syncRuntimeModuleTags = syncRuntimeModuleTags,
                    )
                }
                continue
            }

            val distinctSrcPayloadsByRate = srcList
                .filter { it.sampleRateHz != null }
                .associateBy { it.sampleRateHz!! }

            if (!matchSampleRateFromCkv || distinctSrcPayloadsByRate.size <= 1) {
                val chosenPayload = db.readPayload(srcList.first())
                patches += AcdbAudioReachParamPatch(
                    subgraphId = targetSubgraphId,
                    instanceId = targetInstanceId,
                    paramId = pid,
                    newPayload = chosenPayload,
                    targetDomain = domain,
                    syncRuntimeModuleTags = syncRuntimeModuleTags,
                )
            } else {
                for (tgt in tgtList) {
                    val matchedSrc = tgt.sampleRateHz?.let { distinctSrcPayloadsByRate[it] } ?: srcList.first()
                    patches += AcdbAudioReachParamPatch(
                        subgraphId = targetSubgraphId,
                        instanceId = targetInstanceId,
                        paramId = pid,
                        newPayload = db.readPayload(matchedSrc),
                        targetDomain = domain,
                        exactKeyVector = tgt.keyVector,
                        syncRuntimeModuleTags = syncRuntimeModuleTags,
                    )
                }
            }
        }
        return patches
    }

    /**
     * Generates Copy-on-Write [AcdbLegacyParamPatch] records cloning calibration blobs
     * from [sourceDeviceId] onto [targetDeviceId] across matching `(table, moduleId, paramId, sampleRateHz)`.
     */
    fun cloneLegacyDeviceParams(
        db: LegacyQcmsnddbDatabase,
        sourceDeviceId: Int,
        targetDeviceId: Int,
        moduleIdsFilter: Set<UInt>? = null,
        paramIdsFilter: Set<UInt>? = null,
        tableFilter: LegacyCalTable? = null,
    ): List<AcdbLegacyParamPatch> {
        val srcRecords = db.parameters.filter { rec ->
            rec.deviceId == sourceDeviceId &&
                (tableFilter == null || rec.table == tableFilter) &&
                (moduleIdsFilter == null || rec.moduleId in moduleIdsFilter) &&
                (paramIdsFilter == null || rec.paramId in paramIdsFilter)
        }
        if (srcRecords.isEmpty()) return emptyList()

        val tgtRecords = db.parameters.filter { rec ->
            rec.deviceId == targetDeviceId &&
                (tableFilter == null || rec.table == tableFilter) &&
                (moduleIdsFilter == null || rec.moduleId in moduleIdsFilter) &&
                (paramIdsFilter == null || rec.paramId in paramIdsFilter)
        }
        if (tgtRecords.isEmpty()) return emptyList()

        val patches = ArrayList<AcdbLegacyParamPatch>()
        val groupedTargets = tgtRecords.groupBy {
            listOf(it.table, it.moduleId, it.paramId, it.sampleRateHz, it.appType, it.volumeStepIndex)
        }
        for ((_, group) in groupedTargets) {
            val probe = group.first()
            val matchedSrc = srcRecords.firstOrNull {
                it.table == probe.table &&
                    it.moduleId == probe.moduleId &&
                    it.paramId == probe.paramId &&
                    it.sampleRateHz == probe.sampleRateHz &&
                    it.appType == probe.appType &&
                    it.volumeStepIndex == probe.volumeStepIndex
            } ?: srcRecords.firstOrNull {
                it.table == probe.table &&
                    it.moduleId == probe.moduleId &&
                    it.paramId == probe.paramId &&
                    it.sampleRateHz == probe.sampleRateHz
            } ?: srcRecords.firstOrNull {
                it.moduleId == probe.moduleId && it.paramId == probe.paramId
            } ?: continue

            patches += AcdbLegacyParamPatch(
                moduleId = probe.moduleId,
                paramId = probe.paramId,
                newPayload = db.readPayload(matchedSrc),
                tableFilter = probe.table,
                deviceIdFilter = targetDeviceId,
                sampleRateFilterHz = probe.sampleRateHz,
                appTypeFilter = probe.appType,
                volumeStepFilter = probe.volumeStepIndex,
            )
        }
        return patches
    }
}

// ============================================================================
// 3. Tier 3 Typed Inspector & Patcher (`Int32 / Int16 / Float32 / Q7..Q31 / Hex`)
//    for arbitrary proprietary OEM / SmartAmp blobs (`0x1000xxxx`, `0x1700xxxx`)
// ============================================================================

@Serializable
enum class AcdbRawValueType(val byteWidth: Int, val fractionalBits: Int = 0, val isDbLinear: Boolean = false) {
    INT32_LE(4),
    UINT32_LE(4),
    INT16_LE(2),
    UINT16_LE(2),
    FLOAT32_LE(4),
    Q7_SIGNED_16(2, fractionalBits = 7),
    Q8_SIGNED_16(2, fractionalBits = 8),
    Q12_GAIN_DB_16(2, fractionalBits = 12, isDbLinear = true),
    Q13_GAIN_DB_16(2, fractionalBits = 13, isDbLinear = true),
    Q14_SIGNED_16(2, fractionalBits = 14),
    Q15_SIGNED_16(2, fractionalBits = 15),
    Q16_SIGNED_32(4, fractionalBits = 16),
    Q20_SIGNED_32(4, fractionalBits = 20),
    Q27_GAIN_DB_32(4, fractionalBits = 27, isDbLinear = true),
    Q27_SIGNED_32(4, fractionalBits = 27),
    Q28_GAIN_DB_32(4, fractionalBits = 28, isDbLinear = true),
    Q30_SIGNED_32(4, fractionalBits = 30),
    Q31_SIGNED_32(4, fractionalBits = 31),
}

@Serializable
data class AcdbTypedCell(
    val byteOffset: Int,
    val byteWidth: Int,
    val rawInteger: Long,
    val numericValue: Double,
    val formattedText: String,
)

object AcdbTypedBlobCodec {

    fun formatHex(bytes: ByteArray, groupBytes: Int = 0): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder(bytes.size * 2 + if (groupBytes > 0) bytes.size / groupBytes else 0)
        for (i in bytes.indices) {
            if (groupBytes > 0 && i > 0 && i % groupBytes == 0) sb.append(' ')
            val v = bytes[i].toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4])
            sb.append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    fun parseHex(hexString: String): ByteArray {
        val cleaned = buildString(hexString.length) {
            var i = 0
            while (i < hexString.length) {
                val c = hexString[i]
                if (c == '0' && i + 1 < hexString.length && (hexString[i + 1] == 'x' || hexString[i + 1] == 'X')) {
                    i += 2
                    continue
                }
                if (c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F') append(c)
                else require(c.isWhitespace() || c == ',' || c == ':' || c == '_' || c == '-') {
                    "Invalid hex character '$c' at index $i"
                }
                i++
            }
        }
        require(cleaned.length % 2 == 0) { "Hex payload must have an even number of hex digits (${cleaned.length})" }
        val out = ByteArray(cleaned.length / 2)
        for (i in out.indices) {
            out[i] = cleaned.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    /**
     * Arbitrary 16-bit or 32-bit signed Q-format conversion (`Q1..Q31`).
     */
    fun decodeCustomQ(bytes: ByteArray, byteOffset: Int, byteWidth: Int, fractionalBits: Int): Double {
        require(byteWidth == 2 || byteWidth == 4) { "Q-format byteWidth must be 2 or 4" }
        require(fractionalBits in 1..31) { "fractionalBits must be 1..31" }
        require(byteOffset >= 0 && byteOffset + byteWidth <= bytes.size) { "Offset out of bounds" }
        val bb = ByteBuffer.wrap(bytes, byteOffset, byteWidth).order(ByteOrder.LITTLE_ENDIAN)
        val raw = if (byteWidth == 2) bb.short.toLong() else bb.int.toLong()
        return raw.toDouble() / (1L shl fractionalBits).toDouble()
    }

    fun patchCustomQ(
        bytes: ByteArray,
        byteOffset: Int,
        byteWidth: Int,
        fractionalBits: Int,
        newValue: Double,
    ): ByteArray {
        require(byteWidth == 2 || byteWidth == 4) { "Q-format byteWidth must be 2 or 4" }
        require(fractionalBits in 1..31) { "fractionalBits must be 1..31" }
        require(byteOffset >= 0 && byteOffset + byteWidth <= bytes.size) { "Offset out of bounds" }
        val out = bytes.copyOf()
        val bb = ByteBuffer.wrap(out, byteOffset, byteWidth).order(ByteOrder.LITTLE_ENDIAN)
        val scale = (1L shl fractionalBits).toDouble()
        if (byteWidth == 2) {
            val q = (newValue * scale).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            bb.putShort(q)
        } else {
            val q = (newValue * scale).roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
            bb.putInt(q)
        }
        return out
    }

    fun inspectCells(bytes: ByteArray, valueType: AcdbRawValueType): List<AcdbTypedCell> {
        val step = valueType.byteWidth
        val cellCount = bytes.size / step
        if (cellCount <= 0) return emptyList()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = ArrayList<AcdbTypedCell>(cellCount)
        for (idx in 0 until cellCount) {
            val off = idx * step
            bb.position(off)
            val cell = decodeCellAt(bb, off, valueType)
            out += cell
        }
        return out
    }

    fun patchCell(
        bytes: ByteArray,
        byteOffset: Int,
        valueType: AcdbRawValueType,
        newNumericValue: Double,
    ): ByteArray {
        val width = valueType.byteWidth
        require(byteOffset >= 0 && byteOffset + width <= bytes.size) {
            "Cell offset $byteOffset..${byteOffset + width} exceeds blob size ${bytes.size}"
        }
        val out = bytes.copyOf()
        val bb = ByteBuffer.wrap(out, byteOffset, width).order(ByteOrder.LITTLE_ENDIAN)
        when (valueType) {
            AcdbRawValueType.INT32_LE ->
                bb.putInt(newNumericValue.roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt())
            AcdbRawValueType.UINT32_LE ->
                bb.putInt(newNumericValue.roundToLong().coerceIn(0L, 0xFFFF_FFFFL).toUInt().toInt())
            AcdbRawValueType.INT16_LE ->
                bb.putShort(newNumericValue.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            AcdbRawValueType.UINT16_LE ->
                bb.putShort(newNumericValue.roundToInt().coerceIn(0, 65535).toShort())
            AcdbRawValueType.FLOAT32_LE ->
                bb.putFloat(newNumericValue.toFloat())
            else -> {
                val scale = (1L shl valueType.fractionalBits).toDouble()
                if (valueType.isDbLinear) {
                    val lin = AcdbDspFixedPoint.dbToLinear(newNumericValue) * scale
                    if (width == 2) {
                        bb.putShort(lin.roundToInt().coerceIn(0, 65535).toShort())
                    } else {
                        bb.putInt(lin.roundToLong().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
                    }
                } else {
                    val q = newNumericValue * scale
                    if (width == 2) {
                        bb.putShort(q.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                    } else {
                        bb.putInt(q.roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt())
                    }
                }
            }
        }
        return out
    }

    private fun decodeCellAt(bb: ByteBuffer, offset: Int, type: AcdbRawValueType): AcdbTypedCell {
        return when (type) {
            AcdbRawValueType.INT32_LE -> {
                val v = bb.int
                AcdbTypedCell(offset, 4, v.toLong(), v.toDouble(), v.toString())
            }
            AcdbRawValueType.UINT32_LE -> {
                val v = bb.int.toUInt().toLong()
                AcdbTypedCell(offset, 4, v, v.toDouble(), "0x${v.toString(16)} ($v)")
            }
            AcdbRawValueType.INT16_LE -> {
                val v = bb.short.toInt()
                AcdbTypedCell(offset, 2, v.toLong(), v.toDouble(), v.toString())
            }
            AcdbRawValueType.UINT16_LE -> {
                val v = bb.short.toUShort().toInt()
                AcdbTypedCell(offset, 2, v.toLong(), v.toDouble(), "0x${v.toString(16)} ($v)")
            }
            AcdbRawValueType.FLOAT32_LE -> {
                val raw = bb.int
                val f = Float.fromBits(raw).toDouble()
                AcdbTypedCell(offset, 4, raw.toUInt().toLong(), f, String.format(Locale.US, "%.6f", f))
            }
            else -> {
                val scale = (1L shl type.fractionalBits).toDouble()
                if (type.byteWidth == 2) {
                    val raw = if (type.isDbLinear) bb.short.toUShort().toInt() else bb.short.toInt()
                    val num = if (type.isDbLinear) {
                        AcdbDspFixedPoint.qLinearToDb(raw, 1 shl type.fractionalBits)
                    } else {
                        raw.toDouble() / scale
                    }
                    val txt = if (type.isDbLinear) {
                        String.format(Locale.US, "%+.2f dB", num)
                    } else {
                        String.format(Locale.US, "%.5f", num)
                    }
                    AcdbTypedCell(offset, 2, raw.toLong(), num, txt)
                } else {
                    val raw = bb.int
                    val num = if (type.isDbLinear) {
                        AcdbDspFixedPoint.qLinearToDb(raw, 1 shl type.fractionalBits)
                    } else {
                        raw.toDouble() / scale
                    }
                    val txt = if (type.isDbLinear) {
                        String.format(Locale.US, "%+.2f dB", num)
                    } else {
                        String.format(Locale.US, "%.6f", num)
                    }
                    AcdbTypedCell(offset, 4, raw.toLong(), num, txt)
                }
            }
        }
    }
}
