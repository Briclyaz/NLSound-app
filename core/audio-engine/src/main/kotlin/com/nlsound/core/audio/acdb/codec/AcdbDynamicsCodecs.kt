package com.nlsound.core.audio.acdb.codec

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Qualcomm AudioReach SPF & Legacy QDSP6 fixed-point Q-format math helpers,
 * channel mask selectors (V1 64-bit & V2 128-bit / group-mask), and little-endian buffer utilities.
 */
object AcdbDspFixedPoint {
    const val Q27_ONE: Int = 1 shl 27              // 134_217_728 = 0.00 dBFS (AudioReach MBDRC & SAL limiters, MSIIR/PEQ pregain)
    const val Q28_ONE: Int = 1 shl 28              // 268_435_456 = 0.00 dB   (AudioReach VOL_CTRL multichannel gain, AIG initial gain)
    const val Q30_ONE: Int = 1 shl 30              // 1_073_741_824 = 1.0     (Biquad denominator a1/a2 & shift=2 b0/b1/b2)
    const val Q15_ONE: Int = 1 shl 15              // 32_768 = 1.0            (Comp slopes, PBE mix/color, limiter gc)
    const val Q14_ONE: Int = 1 shl 14              // 16_384 = 1.0            (Channel mixer coefficients)
    const val Q13_ONE: Int = 1 shl 13              // 8_192 = 0.00 dB         (GAIN module, VOL_CTRL master gain, Legacy IIR pregain)
    const val Q12_ONE: Int = 1 shl 12              // 4_096 = 0.00 dB         (MBDRC band makeup gain & Legacy MBDRC limiter threshold)
    const val Q8_ONE: Int = 1 shl 8                // 256 = 1.0               (Limiter makeup gain, down-expander slope, PEQ Q-factor)
    const val Q20_ONE: Int = 1 shl 20              // 1_048_576 = 1.0 dB      (MBDRC down_exp_min_gain_db)

    /**
     * In Qualcomm QDSP6 & AudioReach SPF `mbdrc_sub_config_t`, 16-bit Q7 dB thresholds
     * are referenced to 16-bit PCM 1-LSB (`-20 * log10(32768) = -90.3089987 dBFS`),
     * so `0x2D27` (`11559`) equals `0.00 dBFS` and `-728` (`0xFD28`) equals `-96.00 dBFS`.
     */
    val MBDRC_Q7_ZERO_DBFS_OFFSET_DB: Double = 20.0 * log10(32768.0) // 90.30899869919436

    const val MIN_FLOOR_DB: Double = -144.0

    fun linearToDb(linear: Double): Double =
        if (linear <= 1e-9) MIN_FLOOR_DB else 20.0 * log10(linear)

    fun dbToLinear(db: Double): Double =
        if (db <= MIN_FLOOR_DB) 0.0 else 10.0.pow(db / 20.0)

    fun qLinearToDb(raw: Int, oneScale: Int): Double =
        if (raw <= 0) MIN_FLOOR_DB else 20.0 * log10(raw.toDouble() / oneScale.toDouble())

    fun dbToQLinear(
        db: Double,
        oneScale: Int,
        minVal: Int = 0,
        maxVal: Int = Int.MAX_VALUE,
    ): Int {
        if (db <= MIN_FLOOR_DB) return minVal
        val scaled = dbToLinear(db) * oneScale.toDouble()
        return scaled.roundToInt().coerceIn(minVal, maxVal)
    }

    fun mbdrcQ7ToDbfs(rawQ7: Short): Double =
        rawQ7.toInt() / 128.0 - MBDRC_Q7_ZERO_DBFS_OFFSET_DB

    fun dbfsToMbdrcQ7(dbfs: Double): Short {
        val raw = ((dbfs + MBDRC_Q7_ZERO_DBFS_OFFSET_DB) * 128.0).roundToInt()
        return raw.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    /**
     * Qualcomm `up_comp_slope` and `down_comp_slope` are signed Q15 values in `[-1.0, 0.0]`
     * representing `(1.0 / ratio - 1.0)`:
     * - `0` (`0.0`) -> `1.0 : 1` (no compression)
     * - `-13108` (`-0.4`) -> `1.67 : 1`
     * - `-21846` (`-2/3`) -> `3.0 : 1`
     * - `-32768` (`-1.0`) -> `Inf : 1` (brickwall limiting).
     */
    fun q15CompSlopeToNormalized(rawQ15: Short): Double =
        rawQ15.toInt().toDouble() / Q15_ONE.toDouble()

    fun normalizedToQ15CompSlope(slope: Double): Short =
        (slope * Q15_ONE.toDouble()).roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()

    fun compSlopeToRatio(slope: Double): Double {
        val invRatio = (1.0 + slope).coerceIn(0.0, 10.0)
        return if (invRatio <= 1e-4) Double.POSITIVE_INFINITY else 1.0 / invRatio
    }

    fun ratioToCompSlope(ratio: Double): Double =
        when {
            !ratio.isFinite() || ratio >= 10_000.0 -> -1.0
            ratio <= 0.01 -> 0.0
            else -> (1.0 / ratio) - 1.0
        }

    fun q20ToDb(rawQ20: Int): Double = rawQ20.toDouble() / Q20_ONE.toDouble()

    fun dbToQ20(db: Double): Int =
        (db * Q20_ONE.toDouble()).roundToInt()
}

/**
 * Unified Qualcomm SPF channel-mask representation supporting both:
 * - **V1 (`8 bytes`)**: 64-bit `(lsb, msb)` bitmask covering `PCM_CHANNEL_*` IDs `1..63`.
 * - **V2 (`16 bytes` or group-word mask)**: 128-bit `(w0, w1, w2, w3)` or group-indexed bitmask
 *   used by `0x08001A86..0x08001A8C` on newer SPF firmwares (>63 channel IDs), preserving
 *   the exact raw header bytes for lossless binary round-trip.
 */
@Serializable
data class AcdbChannelMask(
    val lsb: UInt,
    val msb: UInt,
    val extWord2: UInt = 0u,
    val extWord3: UInt = 0u,
    val isV2Format: Boolean = false,
    val rawV2BytesHex: String = "",
    val isV2GroupMask: Boolean = false,
) {
    val byteSize: Int
        get() = when {
            !isV2Format -> 8
            rawV2BytesHex.isNotEmpty() -> rawV2BytesHex.length / 2
            else -> 16
        }

    fun withChannelBits(
        newLsb: UInt,
        newMsb: UInt = 0u,
        newExtWord2: UInt = 0u,
        newExtWord3: UInt = 0u,
    ): AcdbChannelMask {
        if (!isV2Format) {
            return AcdbChannelMask(
                lsb = newLsb,
                msb = newMsb,
                isV2Format = false,
            )
        }
        val useGroupMask = isV2GroupMask || (rawV2BytesHex.isNotEmpty() && rawV2BytesHex.length != 32)
        if (!useGroupMask) {
            val raw = ByteArray(16)
            ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(newLsb.toInt())
                putInt(newMsb.toInt())
                putInt(newExtWord2.toInt())
                putInt(newExtWord3.toInt())
            }
            return AcdbChannelMask(
                lsb = newLsb,
                msb = newMsb,
                extWord2 = newExtWord2,
                extWord3 = newExtWord3,
                isV2Format = true,
                rawV2BytesHex = bytesToHex(raw),
                isV2GroupMask = false,
            )
        }
        val words = listOf(newLsb, newMsb, newExtWord2, newExtWord3)
        var groupMask = 0u
        val activeWords = ArrayList<UInt>(4)
        for (g in 0 until 4) {
            if (words[g] != 0u) {
                groupMask = groupMask or (1u shl g)
                activeWords += words[g]
            }
        }
        val raw = ByteArray(4 + activeWords.size * 4)
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(groupMask.toInt())
        for (w in activeWords) {
            bb.putInt(w.toInt())
        }
        return AcdbChannelMask(
            lsb = newLsb,
            msb = newMsb,
            extWord2 = newExtWord2,
            extWord3 = newExtWord3,
            isV2Format = true,
            rawV2BytesHex = bytesToHex(raw),
            isV2GroupMask = true,
        )
    }

    fun matchesChannelType(channelType: Int): Boolean {
        if (channelType !in 1..127) return false
        return when {
            channelType < 32 -> ((lsb shr channelType) and 1u) != 0u
            channelType < 64 -> ((msb shr (channelType - 32)) and 1u) != 0u
            channelType < 96 -> ((extWord2 shr (channelType - 64)) and 1u) != 0u
            else -> ((extWord3 shr (channelType - 96)) and 1u) != 0u
        }
    }

    val isAllChannelsWildcard: Boolean
        get() = (lsb == 0u && msb == 0u && extWord2 == 0u && extWord3 == 0u) ||
            (lsb == 0xFFFFFFFEu && (msb == 0xFFFFFFFFu || (msb and 0xFFFF0000u) == 0xFFFF0000u))

    fun activeChannelTypes(): List<Int> {
        val out = ArrayList<Int>(8)
        for (ch in 1..127) {
            if (matchesChannelType(ch)) out += ch
        }
        return out
    }

    fun humanLabel(): String {
        if (isAllChannelsWildcard) return "ALL_CH"
        val chs = activeChannelTypes()
        if (chs.isEmpty()) return "NONE (0x${lsb.toString(16)})"
        if (chs.size <= 6) {
            return chs.joinToString("+") { channelTypeName(it) }
        }
        return "MASK_0x${msb.toString(16)}_${lsb.toString(16)} (${chs.size}ch)"
    }

    fun writeTo(buf: ByteBuffer) {
        if (!isV2Format) {
            buf.putInt(lsb.toInt())
            buf.putInt(msb.toInt())
        } else if (rawV2BytesHex.isNotEmpty()) {
            buf.put(hexToBytes(rawV2BytesHex))
        } else {
            buf.putInt(lsb.toInt())
            buf.putInt(msb.toInt())
            buf.putInt(extWord2.toInt())
            buf.putInt(extWord3.toInt())
        }
    }

    companion object {
        val ALL_CHANNELS_V1 = AcdbChannelMask(lsb = 0xFFFFFFFEu, msb = 0xFFFFFFFFu)
        val LEFT_ONLY_V1 = AcdbChannelMask(lsb = 1u shl 1, msb = 0u)   // 0x2 = PCM_CHANNEL_L (Top/Left)
        val RIGHT_ONLY_V1 = AcdbChannelMask(lsb = 1u shl 2, msb = 0u)  // 0x4 = PCM_CHANNEL_R (Bottom/Right)
        val STEREO_LR_V1 = AcdbChannelMask(lsb = (1u shl 1) or (1u shl 2), msb = 0u) // 0x6

        fun channelTypeName(type: Int): String = when (type) {
            1 -> "L"
            2 -> "R"
            3 -> "C"
            4 -> "LFE"
            5 -> "LS"
            6 -> "RS"
            7 -> "LB"
            8 -> "RB"
            9 -> "TS"
            10 -> "CVH"
            11 -> "MS"
            12 -> "FLC"
            13 -> "FRC"
            14 -> "RLC"
            15 -> "RRC"
            else -> "CH$type"
        }

        fun readV1(buf: ByteBuffer): AcdbChannelMask {
            val lsb = buf.int.toUInt()
            val msb = buf.int.toUInt()
            return AcdbChannelMask(lsb = lsb, msb = msb, isV2Format = false)
        }

        /**
         * Reads a V2 channel mask (`0x08001A86..0x08001A8C`).
         * Supports both 128-bit 4-word fixed masks (`maskByteLen = 16`) and
         * group-mask variable-word headers (`u32 groupMask` + `popcount(groupMask) * u32`).
         */
        fun readV2(buf: ByteBuffer, fixedMaskBytes: Int? = 16): AcdbChannelMask {
            val start = buf.position()
            if (fixedMaskBytes == 16) {
                require(buf.remaining() >= 16) { "Truncated V2 128-bit channel mask" }
                val raw = ByteArray(16)
                buf.get(raw)
                val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                return AcdbChannelMask(
                    lsb = bb.int.toUInt(),
                    msb = bb.int.toUInt(),
                    extWord2 = bb.int.toUInt(),
                    extWord3 = bb.int.toUInt(),
                    isV2Format = true,
                    rawV2BytesHex = bytesToHex(raw),
                )
            }
            require(buf.remaining() >= 4) { "Truncated V2 group channel mask" }
            val groupMask = buf.int.toUInt()
            val wordCount = groupMask.countOneBits().coerceIn(0, 16)
            require(buf.remaining() >= wordCount * 4) {
                "Truncated V2 group mask words: groupMask=0x${groupMask.toString(16)}, rem=${buf.remaining()}"
            }
            val words = IntArray(4)
            var bitIdx = 0
            for (g in 0 until 32) {
                if (((groupMask shr g) and 1u) != 0u) {
                    val w = buf.int
                    if (g < 4) words[g] = w
                    bitIdx++
                    if (bitIdx >= wordCount) break
                }
            }
            val end = buf.position()
            val raw = ByteArray(end - start)
            buf.position(start)
            buf.get(raw)
            return AcdbChannelMask(
                lsb = words[0].toUInt(),
                msb = words[1].toUInt(),
                extWord2 = words[2].toUInt(),
                extWord3 = words[3].toUInt(),
                isV2Format = true,
                rawV2BytesHex = bytesToHex(raw),
                isV2GroupMask = true,
            )
        }

        internal fun bytesToHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                append("0123456789abcdef"[v ushr 4])
                append("0123456789abcdef"[v and 0x0F])
            }
        }

        internal fun hexToBytes(hex: String): ByteArray {
            val clean = hex.trim()
            val out = ByteArray(clean.length / 2)
            for (i in out.indices) {
                out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return out
        }
    }
}

// ============================================================================
// 1. Shared 36-byte Limiter Struct (AudioReach IIR_MBDRC & SAL 0x08001050)
// ============================================================================

@Serializable
data class AcdbLimiterConfig(
    val thresholdQ27: Int,
    val makeupGainQ8: Int,
    val recoveryConstQ15: Int,
    val maxWaitSamples: Int,
    val gainAttackCoeff: Int,
    val gainReleaseCoeff: Int,
    val thresholdAttackCoeff: Int,
    val thresholdReleaseCoeff: Int,
    val hardThresholdQ27: Int,
) {
    val thresholdDbfs: Double
        get() = AcdbDspFixedPoint.qLinearToDb(thresholdQ27, AcdbDspFixedPoint.Q27_ONE)

    val hardThresholdDbfs: Double
        get() = AcdbDspFixedPoint.qLinearToDb(hardThresholdQ27, AcdbDspFixedPoint.Q27_ONE)

    val makeupGainLinear: Double
        get() = makeupGainQ8.toDouble() / AcdbDspFixedPoint.Q8_ONE.toDouble()

    val makeupGainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(makeupGainQ8, AcdbDspFixedPoint.Q8_ONE)

    val recoveryConstant: Double
        get() = recoveryConstQ15.toDouble() / AcdbDspFixedPoint.Q15_ONE.toDouble()

    fun withThresholdsDbfs(
        thresholdDbfs: Double,
        hardThresholdDbfs: Double = thresholdDbfs,
        makeupGainDb: Double = this.makeupGainDb,
    ): AcdbLimiterConfig = copy(
        thresholdQ27 = AcdbDspFixedPoint.dbToQLinear(thresholdDbfs, AcdbDspFixedPoint.Q27_ONE),
        hardThresholdQ27 = AcdbDspFixedPoint.dbToQLinear(hardThresholdDbfs, AcdbDspFixedPoint.Q27_ONE),
        makeupGainQ8 = AcdbDspFixedPoint.dbToQLinear(makeupGainDb, AcdbDspFixedPoint.Q8_ONE, minVal = 1),
    )

    fun withZeroDbfsBypass(): AcdbLimiterConfig = copy(
        thresholdQ27 = AcdbDspFixedPoint.Q27_ONE,
        hardThresholdQ27 = AcdbDspFixedPoint.Q27_ONE,
    )

    fun writeTo(buf: ByteBuffer) {
        buf.putInt(thresholdQ27)
        buf.putInt(makeupGainQ8)
        buf.putInt(recoveryConstQ15)
        buf.putInt(maxWaitSamples)
        buf.putInt(gainAttackCoeff)
        buf.putInt(gainReleaseCoeff)
        buf.putInt(thresholdAttackCoeff)
        buf.putInt(thresholdReleaseCoeff)
        buf.putInt(hardThresholdQ27)
    }

    companion object {
        const val BYTE_SIZE: Int = 36

        fun readFrom(buf: ByteBuffer): AcdbLimiterConfig {
            require(buf.remaining() >= BYTE_SIZE) { "Limiter struct requires 36 bytes, got ${buf.remaining()}" }
            return AcdbLimiterConfig(
                thresholdQ27 = buf.int,
                makeupGainQ8 = buf.int,
                recoveryConstQ15 = buf.int,
                maxWaitSamples = buf.int,
                gainAttackCoeff = buf.int,
                gainReleaseCoeff = buf.int,
                thresholdAttackCoeff = buf.int,
                thresholdReleaseCoeff = buf.int,
                hardThresholdQ27 = buf.int,
            )
        }
    }
}

// ============================================================================
// 2. MBDRC Sub-Band Dynamics Config (AudioReach 56B & Legacy QDSP6 64B)
// ============================================================================

@Serializable
data class MbdrcSubbandConfig(
    val drcMode: Short,
    val linkedOrUnmutedFlag: Short,
    val downSampleLevel: Short,
    val compRmsTavU16: UShort,
    val legacySubDelaySamples: UShort = 0u,
    val makeupGainQ12: UShort,
    val downExpThresholdQ7: Short,
    val downExpSlopeQ8: Short,
    val downExpHysteresisQ14: UShort,
    val downExpAttack: UInt,
    val downExpRelease: UInt,
    val downExpMinGainQ20Db: Int,
    val upCompThresholdQ7: Short,
    val upCompSlopeQ15: Short,
    val upCompAttack: UInt,
    val upCompRelease: UInt,
    val upCompHysteresisQ14: UShort,
    val downCompThresholdQ7: Short,
    val downCompSlopeQ15: Short,
    val downCompHysteresisQ14: UShort,
    val downCompAttack: UInt,
    val downCompRelease: UInt,
    val legacyPad0: UShort = 0u,
    val legacyPad1: UShort = 0u,
    val legacyPad2: UShort = 0u,
) {
    val isDrcEnabled: Boolean get() = drcMode.toInt() != 0

    val makeupGainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(makeupGainQ12.toInt(), AcdbDspFixedPoint.Q12_ONE)

    val downExpThresholdDbfs: Double
        get() = AcdbDspFixedPoint.mbdrcQ7ToDbfs(downExpThresholdQ7)

    val downExpSlope: Double
        get() = downExpSlopeQ8.toInt().toDouble() / AcdbDspFixedPoint.Q8_ONE.toDouble()

    val downExpMinGainDb: Double
        get() = AcdbDspFixedPoint.q20ToDb(downExpMinGainQ20Db)

    val upCompThresholdDbfs: Double
        get() = AcdbDspFixedPoint.mbdrcQ7ToDbfs(upCompThresholdQ7)

    val upCompSlope: Double
        get() = AcdbDspFixedPoint.q15CompSlopeToNormalized(upCompSlopeQ15)

    val downCompThresholdDbfs: Double
        get() = AcdbDspFixedPoint.mbdrcQ7ToDbfs(downCompThresholdQ7)

    val downCompSlope: Double
        get() = AcdbDspFixedPoint.q15CompSlopeToNormalized(downCompSlopeQ15)

    val downCompRatio: Double
        get() = AcdbDspFixedPoint.compSlopeToRatio(downCompSlope)

    fun withTuning(
        drcEnabled: Boolean = isDrcEnabled,
        makeupGainDb: Double = this.makeupGainDb,
        downCompThresholdDbfs: Double = this.downCompThresholdDbfs,
        downCompRatio: Double = this.downCompRatio,
        upCompThresholdDbfs: Double = this.upCompThresholdDbfs,
        upCompSlope: Double = this.upCompSlope,
        downExpThresholdDbfs: Double = this.downExpThresholdDbfs,
        downExpSlope: Double = this.downExpSlope,
        downExpMinGainDb: Double = this.downExpMinGainDb,
    ): MbdrcSubbandConfig = copy(
        drcMode = if (drcEnabled) (if (drcMode.toInt() == 0) 1 else drcMode) else 0,
        makeupGainQ12 = AcdbDspFixedPoint.dbToQLinear(
            makeupGainDb,
            AcdbDspFixedPoint.Q12_ONE,
            minVal = 0,
            maxVal = 65535,
        ).toUShort(),
        downCompThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(downCompThresholdDbfs),
        downCompSlopeQ15 = AcdbDspFixedPoint.normalizedToQ15CompSlope(
            AcdbDspFixedPoint.ratioToCompSlope(downCompRatio),
        ),
        upCompThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(upCompThresholdDbfs),
        upCompSlopeQ15 = AcdbDspFixedPoint.normalizedToQ15CompSlope(upCompSlope),
        downExpThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(downExpThresholdDbfs),
        downExpSlopeQ8 = (downExpSlope * AcdbDspFixedPoint.Q8_ONE.toDouble()).roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort(),
        downExpMinGainQ20Db = AcdbDspFixedPoint.dbToQ20(downExpMinGainDb),
    )

    fun withCompressionBypassed(resetMakeupToZeroDb: Boolean = false): MbdrcSubbandConfig = copy(
        drcMode = 0,
        makeupGainQ12 = if (resetMakeupToZeroDb) AcdbDspFixedPoint.Q12_ONE.toUShort() else makeupGainQ12,
    )

    /** Packed 56-byte AudioReach SPF `mbdrc_sub_config_t` (`<hhhHHhhHIIihHIIHhHHII`). */
    fun writeAudioReach56(buf: ByteBuffer) {
        buf.putShort(drcMode)
        buf.putShort(linkedOrUnmutedFlag)
        buf.putShort(downSampleLevel)
        buf.putShort(compRmsTavU16.toShort())
        buf.putShort(makeupGainQ12.toShort())
        buf.putShort(downExpThresholdQ7)
        buf.putShort(downExpSlopeQ8)
        buf.putShort(downExpHysteresisQ14.toShort())
        buf.putInt(downExpAttack.toInt())
        buf.putInt(downExpRelease.toInt())
        buf.putInt(downExpMinGainQ20Db)
        buf.putShort(upCompThresholdQ7)
        buf.putShort(upCompSlopeQ15)
        buf.putInt(upCompAttack.toInt())
        buf.putInt(upCompRelease.toInt())
        buf.putShort(upCompHysteresisQ14.toShort())
        buf.putShort(downCompThresholdQ7)
        buf.putShort(downCompSlopeQ15)
        buf.putShort(downCompHysteresisQ14.toShort())
        buf.putInt(downCompAttack.toInt())
        buf.putInt(downCompRelease.toInt())
    }

    /** 4-byte-aligned 64-byte Legacy QDSP6 `audproc_mbdrc_sub_config_t`. */
    fun writeLegacy64(buf: ByteBuffer) {
        buf.putShort(drcMode)
        buf.putShort(linkedOrUnmutedFlag)
        buf.putShort(downSampleLevel)
        buf.putShort(compRmsTavU16.toShort())
        buf.putShort(legacySubDelaySamples.toShort())
        buf.putShort(makeupGainQ12.toShort())
        buf.putShort(downExpThresholdQ7)
        buf.putShort(downExpSlopeQ8)
        buf.putInt(downExpAttack.toInt())
        buf.putInt(downExpRelease.toInt())
        buf.putShort(downExpHysteresisQ14.toShort())
        buf.putShort(legacyPad0.toShort())
        buf.putInt(downExpMinGainQ20Db)
        buf.putShort(upCompThresholdQ7)
        buf.putShort(upCompSlopeQ15)
        buf.putInt(upCompAttack.toInt())
        buf.putInt(upCompRelease.toInt())
        buf.putShort(upCompHysteresisQ14.toShort())
        buf.putShort(downCompThresholdQ7)
        buf.putShort(downCompSlopeQ15)
        buf.putShort(legacyPad1.toShort())
        buf.putInt(downCompAttack.toInt())
        buf.putInt(downCompRelease.toInt())
        buf.putShort(downCompHysteresisQ14.toShort())
        buf.putShort(legacyPad2.toShort())
    }

    companion object {
        const val AUDIO_REACH_BYTE_SIZE: Int = 56
        const val LEGACY_BYTE_SIZE: Int = 64

        fun readAudioReach56(buf: ByteBuffer): MbdrcSubbandConfig {
            require(buf.remaining() >= AUDIO_REACH_BYTE_SIZE) {
                "AudioReach MBDRC sub-config requires 56 bytes, got ${buf.remaining()}"
            }
            val drcMode = buf.short
            val linked = buf.short
            val ds = buf.short
            val rms = buf.short.toUShort()
            val makeup = buf.short.toUShort()
            val deThr = buf.short
            val deSlope = buf.short
            val deHyst = buf.short.toUShort()
            val deAtt = buf.int.toUInt()
            val deRel = buf.int.toUInt()
            val deMin = buf.int
            val ucThr = buf.short
            val ucSlope = buf.short
            val ucAtt = buf.int.toUInt()
            val ucRel = buf.int.toUInt()
            val ucHyst = buf.short.toUShort()
            val dcThr = buf.short
            val dcSlope = buf.short
            val dcHyst = buf.short.toUShort()
            val dcAtt = buf.int.toUInt()
            val dcRel = buf.int.toUInt()
            return MbdrcSubbandConfig(
                drcMode = drcMode,
                linkedOrUnmutedFlag = linked,
                downSampleLevel = ds,
                compRmsTavU16 = rms,
                makeupGainQ12 = makeup,
                downExpThresholdQ7 = deThr,
                downExpSlopeQ8 = deSlope,
                downExpHysteresisQ14 = deHyst,
                downExpAttack = deAtt,
                downExpRelease = deRel,
                downExpMinGainQ20Db = deMin,
                upCompThresholdQ7 = ucThr,
                upCompSlopeQ15 = ucSlope,
                upCompAttack = ucAtt,
                upCompRelease = ucRel,
                upCompHysteresisQ14 = ucHyst,
                downCompThresholdQ7 = dcThr,
                downCompSlopeQ15 = dcSlope,
                downCompHysteresisQ14 = dcHyst,
                downCompAttack = dcAtt,
                downCompRelease = dcRel,
            )
        }

        fun readLegacy64(buf: ByteBuffer): MbdrcSubbandConfig {
            require(buf.remaining() >= LEGACY_BYTE_SIZE) {
                "Legacy MBDRC sub-config requires 64 bytes, got ${buf.remaining()}"
            }
            val drcMode = buf.short
            val subUnmuted = buf.short
            val ds = buf.short
            val rms = buf.short.toUShort()
            val subDelay = buf.short.toUShort()
            val makeup = buf.short.toUShort()
            val deThr = buf.short
            val deSlope = buf.short
            val deAtt = buf.int.toUInt()
            val deRel = buf.int.toUInt()
            val deHyst = buf.short.toUShort()
            val pad0 = buf.short.toUShort()
            val deMin = buf.int
            val ucThr = buf.short
            val ucSlope = buf.short
            val ucAtt = buf.int.toUInt()
            val ucRel = buf.int.toUInt()
            val ucHyst = buf.short.toUShort()
            val dcThr = buf.short
            val dcSlope = buf.short
            val pad1 = buf.short.toUShort()
            val dcAtt = buf.int.toUInt()
            val dcRel = buf.int.toUInt()
            val dcHyst = buf.short.toUShort()
            val pad2 = buf.short.toUShort()
            return MbdrcSubbandConfig(
                drcMode = drcMode,
                linkedOrUnmutedFlag = subUnmuted,
                downSampleLevel = ds,
                compRmsTavU16 = rms,
                legacySubDelaySamples = subDelay,
                makeupGainQ12 = makeup,
                downExpThresholdQ7 = deThr,
                downExpSlopeQ8 = deSlope,
                downExpHysteresisQ14 = deHyst,
                downExpAttack = deAtt,
                downExpRelease = deRel,
                downExpMinGainQ20Db = deMin,
                upCompThresholdQ7 = ucThr,
                upCompSlopeQ15 = ucSlope,
                upCompAttack = ucAtt,
                upCompRelease = ucRel,
                upCompHysteresisQ14 = ucHyst,
                downCompThresholdQ7 = dcThr,
                downCompSlopeQ15 = dcSlope,
                downCompHysteresisQ14 = dcHyst,
                downCompAttack = dcAtt,
                downCompRelease = dcRel,
                legacyPad0 = pad0,
                legacyPad1 = pad1,
                legacyPad2 = pad2,
            )
        }
    }
}

// ============================================================================
// 3. AudioReach IIR_MBDRC (0x08001028 V1 / 0x08001A86 V2 & XOVER 0x08001029 / 1A87)
// ============================================================================

/**
 * 48-byte Linkwitz-Riley / Butterworth IIR crossover stage inside AudioReach `IIR_MBDRC`
 * (`(numBands - 1)` entries per channel config, coefficients scaled in Q27 where `134_217_728 = 1.0`).
 */
@Serializable
data class MbdrcIirCrossoverStage(
    val lowpassStages: UInt,
    val highpassStages: UInt,
    val coeffsQ27: List<Int>,
) {
    init {
        require(coeffsQ27.size == 10) { "MBDRC IIR crossover stage requires 10 Q27 int32 coefficients" }
    }

    fun writeTo(buf: ByteBuffer) {
        buf.putInt(lowpassStages.toInt())
        buf.putInt(highpassStages.toInt())
        for (c in coeffsQ27) buf.putInt(c)
    }

    companion object {
        const val BYTE_SIZE: Int = 48

        fun readFrom(buf: ByteBuffer): MbdrcIirCrossoverStage {
            require(buf.remaining() >= BYTE_SIZE) { "MBDRC IIR crossover requires 48 bytes" }
            val lp = buf.int.toUInt()
            val hp = buf.int.toUInt()
            val coeffs = List(10) { buf.int }
            return MbdrcIirCrossoverStage(lp, hp, coeffs)
        }
    }
}

@Serializable
data class AudioReachMbdrcChannelConfig(
    val channelMask: AcdbChannelMask,
    val limiter: AcdbLimiterConfig,
    val bands: List<MbdrcSubbandConfig>,
    val crossoverFilters: List<MbdrcIirCrossoverStage>,
    val bandMutes: List<Int>,
)

@Serializable
data class AudioReachMbdrcConfig(
    val numBands: Int,
    val limiterMode: Int,
    val limiterDelaySamples: Int,
    val limiterHistoryWinLen: Int,
    val subbandDelays: List<UInt>,
    val channelConfigs: List<AudioReachMbdrcChannelConfig>,
    val isV2Param: Boolean = false,
    val legacyVersionPrefix: Int? = null,
) {
    val isLimiterEnabled: Boolean get() = limiterMode != 0

    fun withGlobalLimiterEnabled(enabled: Boolean): AudioReachMbdrcConfig =
        copy(limiterMode = if (enabled) 1 else 0)

    /**
     * Per-channel or global 0 dBFS limiter bypass: keeps `limiterMode` as requested,
     * and sets `threshold` + `hardThreshold` to `0 dBFS` (`1 << 27`) on matching channel masks
     * (e.g., disabling limiter on bottom woofer `0x4` while keeping top earpiece `0x2` protected, or all channels).
     */
    fun withChannelLimitersBypassed(
        targetChannelMaskPredicate: ((AcdbChannelMask) -> Boolean)? = null,
        disableGlobalLimiterWhenAllTargeted: Boolean = true,
    ): AudioReachMbdrcConfig {
        val updated = channelConfigs.map { cfg ->
            if (targetChannelMaskPredicate == null || targetChannelMaskPredicate(cfg.channelMask)) {
                cfg.copy(limiter = cfg.limiter.withZeroDbfsBypass())
            } else {
                cfg
            }
        }
        val newMode = if (targetChannelMaskPredicate == null && disableGlobalLimiterWhenAllTargeted) 0 else limiterMode
        return copy(limiterMode = newMode, channelConfigs = updated)
    }

    fun withAllDynamicsBypassed(resetMakeupToZeroDb: Boolean = false): AudioReachMbdrcConfig = copy(
        limiterMode = 0,
        channelConfigs = channelConfigs.map { ch ->
            ch.copy(
                limiter = ch.limiter.withZeroDbfsBypass(),
                bands = ch.bands.map { it.withCompressionBypassed(resetMakeupToZeroDb) },
                bandMutes = List(ch.bandMutes.size) { 0 },
            )
        },
    )

    fun encode(): ByteArray = AudioReachMbdrcCodec.encode(this)
}

object AudioReachMbdrcCodec {

    fun decode(
        bytes: ByteArray,
        isV2Param: Boolean = false,
        hasLegacyVersionPrefix: Boolean = false,
    ): AudioReachMbdrcConfig {
        val minBytes = if (hasLegacyVersionPrefix) 28 else 24
        require(bytes.size >= minBytes) { "AudioReach MBDRC payload too short: ${bytes.size} B" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val verPrefix = if (hasLegacyVersionPrefix) buf.int else null
        val nb = buf.int
        val limiterMode = buf.int
        val limiterDelay = buf.int
        val winLen = buf.int
        val nc = buf.int
        require(nb in 1..10) { "Invalid AudioReach MBDRC numBands=$nb" }
        require(nc in 1..32) { "Invalid AudioReach MBDRC numChannelConfigs=$nc" }
        require(buf.remaining() >= nb * 4) { "Truncated MBDRC delay array" }
        val delays = List(nb) { buf.int.toUInt() }

        val perCfgBodyBytes = AcdbLimiterConfig.BYTE_SIZE +
            nb * MbdrcSubbandConfig.AUDIO_REACH_BYTE_SIZE +
            (nb - 1) * MbdrcIirCrossoverStage.BYTE_SIZE +
            nb * 4
        val fixedMaskBytes: Int? = if (!isV2Param) {
            8
        } else if (buf.remaining() == nc * (16 + perCfgBodyBytes)) {
            16
        } else {
            null
        }

        val configs = ArrayList<AudioReachMbdrcChannelConfig>(nc)
        for (c in 0 until nc) {
            val mask = if (!isV2Param) {
                AcdbChannelMask.readV1(buf)
            } else {
                AcdbChannelMask.readV2(buf, fixedMaskBytes)
            }
            val lim = AcdbLimiterConfig.readFrom(buf)
            val subs = List(nb) { MbdrcSubbandConfig.readAudioReach56(buf) }
            val iirs = List(nb - 1) { MbdrcIirCrossoverStage.readFrom(buf) }
            require(buf.remaining() >= nb * 4) { "Truncated MBDRC band mute array" }
            val mutes = List(nb) { buf.int }
            configs += AudioReachMbdrcChannelConfig(
                channelMask = mask,
                limiter = lim,
                bands = subs,
                crossoverFilters = iirs,
                bandMutes = mutes,
            )
        }
        require(!buf.hasRemaining()) {
            "AudioReach MBDRC trailing bytes left unparsed: ${buf.remaining()} of ${bytes.size}"
        }
        return AudioReachMbdrcConfig(
            numBands = nb,
            limiterMode = limiterMode,
            limiterDelaySamples = limiterDelay,
            limiterHistoryWinLen = winLen,
            subbandDelays = delays,
            channelConfigs = configs,
            isV2Param = isV2Param,
            legacyVersionPrefix = verPrefix,
        )
    }

    fun encode(config: AudioReachMbdrcConfig): ByteArray {
        val nb = config.numBands
        require(nb in 1..10) { "MBDRC numBands must be 1..10, got $nb" }
        require(config.subbandDelays.size == nb) { "subbandDelays size (${config.subbandDelays.size}) != numBands ($nb)" }
        val perBody = AcdbLimiterConfig.BYTE_SIZE +
            nb * MbdrcSubbandConfig.AUDIO_REACH_BYTE_SIZE +
            (nb - 1) * MbdrcIirCrossoverStage.BYTE_SIZE +
            nb * 4
        val prefixBytes = if (config.legacyVersionPrefix != null) 4 else 0
        val totalBytes = prefixBytes + 20 + nb * 4 + config.channelConfigs.sumOf { it.channelMask.byteSize + perBody }
        val buf = ByteBuffer.allocate(totalBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (config.legacyVersionPrefix != null) buf.putInt(config.legacyVersionPrefix)
        buf.putInt(nb)
        buf.putInt(config.limiterMode)
        buf.putInt(config.limiterDelaySamples)
        buf.putInt(config.limiterHistoryWinLen)
        buf.putInt(config.channelConfigs.size)
        for (d in config.subbandDelays) buf.putInt(d.toInt())
        for (cfg in config.channelConfigs) {
            require(cfg.bands.size == nb) { "Channel band count (${cfg.bands.size}) != $nb" }
            require(cfg.crossoverFilters.size == nb - 1) { "Crossover count (${cfg.crossoverFilters.size}) != ${nb - 1}" }
            require(cfg.bandMutes.size == nb) { "Band mute count (${cfg.bandMutes.size}) != $nb" }
            cfg.channelMask.writeTo(buf)
            cfg.limiter.writeTo(buf)
            for (b in cfg.bands) b.writeAudioReach56(buf)
            for (x in cfg.crossoverFilters) x.writeTo(buf)
            for (m in cfg.bandMutes) buf.putInt(m)
        }
        return buf.array()
    }
}

@Serializable
data class MbdrcChannelCrossoverFreqs(
    val channelMask: AcdbChannelMask,
    val crossoverFreqsHz: List<UInt>,
) {
    val activeFreqsHz: List<Int>
        get() = crossoverFreqsHz.map { it.toInt() }.filter { it > 0 }
}

@Serializable
data class AudioReachMbdrcCrossoverFreqs(
    val entries: List<MbdrcChannelCrossoverFreqs>,
    val isV2Param: Boolean = false,
    val legacyVersionPrefix: Int? = null,
) {
    fun encode(): ByteArray = AudioReachMbdrcCrossoverCodec.encode(this)
}

object AudioReachMbdrcCrossoverCodec {
    private const val MAX_XOVER_SLOTS: Int = 9 // max 10 bands -> 9 crossover frequencies (36 bytes)

    fun decode(
        bytes: ByteArray,
        isV2Param: Boolean = false,
        hasLegacyVersionPrefix: Boolean = false,
    ): AudioReachMbdrcCrossoverFreqs {
        val minBytes = if (hasLegacyVersionPrefix) 8 else 4
        require(bytes.size >= minBytes) { "MBDRC XOVER_FREQS payload too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val verPrefix = if (hasLegacyVersionPrefix) buf.int else null
        val nc = buf.int
        require(nc in 0..32) { "Invalid MBDRC XOVER_FREQS count=$nc" }
        val fixedMaskBytes: Int? = if (!isV2Param) {
            8
        } else if (nc > 0 && buf.remaining() == nc * (16 + MAX_XOVER_SLOTS * 4)) {
            16
        } else {
            null
        }
        val list = ArrayList<MbdrcChannelCrossoverFreqs>(nc)
        for (i in 0 until nc) {
            val mask = if (!isV2Param) AcdbChannelMask.readV1(buf) else AcdbChannelMask.readV2(buf, fixedMaskBytes)
            require(buf.remaining() >= MAX_XOVER_SLOTS * 4) { "Truncated XOVER_FREQS array" }
            val freqs = List(MAX_XOVER_SLOTS) { buf.int.toUInt() }
            list += MbdrcChannelCrossoverFreqs(mask, freqs)
        }
        require(!buf.hasRemaining()) { "Trailing bytes in MBDRC XOVER_FREQS: ${buf.remaining()}" }
        return AudioReachMbdrcCrossoverFreqs(list, isV2Param, verPrefix)
    }

    fun encode(model: AudioReachMbdrcCrossoverFreqs): ByteArray {
        val prefixBytes = if (model.legacyVersionPrefix != null) 4 else 0
        val total = prefixBytes + 4 + model.entries.sumOf { it.channelMask.byteSize + MAX_XOVER_SLOTS * 4 }
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        if (model.legacyVersionPrefix != null) buf.putInt(model.legacyVersionPrefix)
        buf.putInt(model.entries.size)
        for (e in model.entries) {
            e.channelMask.writeTo(buf)
            for (slot in 0 until MAX_XOVER_SLOTS) {
                val f = e.crossoverFreqsHz.getOrElse(slot) { 0u }
                buf.putInt(f.toInt())
            }
        }
        return buf.array()
    }
}

// ============================================================================
// 4. AudioReach SAL Limiter (MID 0x07001010: 0x08001016, 101E, 1047, 1050)
// ============================================================================

@Serializable
data class SalLimiterStaticConfig(
    val limiterMode: Int,
    val delaySamples: Int,
) {
    fun encode(): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        .putShort(limiterMode.coerceIn(0, 65535).toShort())
        .putShort(delaySamples.coerceIn(0, 65535).toShort())
        .array()

    companion object {
        fun decode(bytes: ByteArray): SalLimiterStaticConfig {
            require(bytes.size == 4) { "SAL_LIMITER_STATIC_CFG requires 4 bytes, got ${bytes.size}" }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return SalLimiterStaticConfig(
                limiterMode = bb.short.toUShort().toInt(),
                delaySamples = bb.short.toUShort().toInt(),
            )
        }
    }
}

object SalLimiterCodec {
    fun decodeEnable(bytes: ByteArray): Boolean {
        require(bytes.size == 4) { "SAL_LIMITER_ENABLE requires 4 bytes, got ${bytes.size}" }
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int != 0
    }

    fun encodeEnable(enabled: Boolean): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(if (enabled) 1 else 0).array()

    fun decodeOutputBitWidth(bytes: ByteArray): Int {
        require(bytes.size == 4) { "SAL_OUTPUT_CFG requires 4 bytes, got ${bytes.size}" }
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int
    }

    fun encodeOutputBitWidth(bitWidth: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(bitWidth).array()

    fun decodeLimiterCfg(bytes: ByteArray): AcdbLimiterConfig {
        require(bytes.size == AcdbLimiterConfig.BYTE_SIZE) {
            "SAL_LIMITER_CFG requires 36 bytes, got ${bytes.size}"
        }
        return AcdbLimiterConfig.readFrom(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN))
    }

    fun encodeLimiterCfg(cfg: AcdbLimiterConfig): ByteArray {
        val buf = ByteBuffer.allocate(AcdbLimiterConfig.BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        cfg.writeTo(buf)
        return buf.array()
    }
}

// ============================================================================
// 5. AudioReach DRC (0x0800113E) & AIG Auto-Gain/Limiter (0x08001151 / Legacy 0x00010718)
// ============================================================================

@Serializable
data class AcdbAigConfig(
    val initialGainQ28: Int,
    val targetLevelQ16: Int,
    val modeFlags: Int,
    val minGainQ15: Int,
    val maxGainQ15: Int,
    val attackCoeff: Int,
    val releaseCoeff: Int,
    val holdTime: Int,
    val noiseGateHoldSamples: Int,
) {
    val initialGainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(initialGainQ28, AcdbDspFixedPoint.Q28_ONE)

    fun withInitialGainDb(gainDb: Double): AcdbAigConfig = copy(
        initialGainQ28 = AcdbDspFixedPoint.dbToQLinear(gainDb, AcdbDspFixedPoint.Q28_ONE),
    )

    fun encode(): ByteArray = ByteBuffer.allocate(BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(initialGainQ28)
        .putInt(targetLevelQ16)
        .putInt(modeFlags)
        .putInt(minGainQ15)
        .putInt(maxGainQ15)
        .putInt(attackCoeff)
        .putInt(releaseCoeff)
        .putInt(holdTime)
        .putInt(noiseGateHoldSamples)
        .array()

    companion object {
        const val BYTE_SIZE: Int = 36

        fun decode(bytes: ByteArray): AcdbAigConfig {
            require(bytes.size == BYTE_SIZE) { "AIG config requires 36 bytes, got ${bytes.size}" }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return AcdbAigConfig(
                initialGainQ28 = bb.int,
                targetLevelQ16 = bb.int,
                modeFlags = bb.int,
                minGainQ15 = bb.int,
                maxGainQ15 = bb.int,
                attackCoeff = bb.int,
                releaseCoeff = bb.int,
                holdTime = bb.int,
                noiseGateHoldSamples = bb.int,
            )
        }
    }
}

/**
 * Single-band DRC (`MID 0x07001066` / `PID 0x0800113E`) decoder/encoder:
 * supports both standalone 56-byte `MbdrcSubbandConfig` payloads and 1-band wrapped `AudioReachMbdrcConfig`.
 */
sealed interface AudioReachDrcConfig {
    fun encode(): ByteArray

    @Serializable
    data class SingleSubband(val subband: MbdrcSubbandConfig) : AudioReachDrcConfig {
        override fun encode(): ByteArray {
            val bb = ByteBuffer.allocate(MbdrcSubbandConfig.AUDIO_REACH_BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
            subband.writeAudioReach56(bb)
            return bb.array()
        }
    }

    @Serializable
    data class WrappedMbdrc(val mbdrc: AudioReachMbdrcConfig) : AudioReachDrcConfig {
        override fun encode(): ByteArray = mbdrc.encode()
    }

    companion object {
        fun decode(bytes: ByteArray): AudioReachDrcConfig =
            if (bytes.size == MbdrcSubbandConfig.AUDIO_REACH_BYTE_SIZE) {
                SingleSubband(MbdrcSubbandConfig.readAudioReach56(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)))
            } else {
                WrappedMbdrc(AudioReachMbdrcCodec.decode(bytes))
            }
    }
}

// ============================================================================
// 6. Legacy QDSP6 MBDRC (MID 0x00010C06: PID 0x00010C07 enable, 0x00010C08 config)
// ============================================================================

@Serializable
data class LegacyMbdrcLimiterHeader(
    val numBands: Int,
    val limiterThresholdQ12: Short,
    val limiterMakeupGainQ8: Short,
    val limiterRecoveryConstQ15: Short,
    val limiterDelayQ15: Short,
    val limiterMaxWaitQ15: Short,
    val isV2: Boolean = false,
    val subbandFirLen: Int = 0,
    val v2ReservedPad: Int = 0,
) {
    val limiterThresholdDbfs: Double
        get() = AcdbDspFixedPoint.qLinearToDb(limiterThresholdQ12.toInt(), AcdbDspFixedPoint.Q12_ONE)

    val limiterMakeupGainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(limiterMakeupGainQ8.toInt(), AcdbDspFixedPoint.Q8_ONE)

    val limiterRecoveryConst: Double
        get() = limiterRecoveryConstQ15.toInt().toDouble() / AcdbDspFixedPoint.Q15_ONE.toDouble()

    fun withThresholdDbfs(thresholdDbfs: Double, makeupGainDb: Double = limiterMakeupGainDb): LegacyMbdrcLimiterHeader =
        copy(
            limiterThresholdQ12 = AcdbDspFixedPoint.dbToQLinear(
                thresholdDbfs,
                AcdbDspFixedPoint.Q12_ONE,
                minVal = 1,
                maxVal = Short.MAX_VALUE.toInt(),
            ).toShort(),
            limiterMakeupGainQ8 = AcdbDspFixedPoint.dbToQLinear(
                makeupGainDb,
                AcdbDspFixedPoint.Q8_ONE,
                minVal = 1,
                maxVal = Short.MAX_VALUE.toInt(),
            ).toShort(),
        )

    fun withZeroDbfsBypass(): LegacyMbdrcLimiterHeader = copy(
        limiterThresholdQ12 = AcdbDspFixedPoint.Q12_ONE.toShort(),
    )
}

@Serializable
data class LegacyMbdrcConfig(
    val header: LegacyMbdrcLimiterHeader,
    val bands: List<MbdrcSubbandConfig>,
    val firCrossoverTailBytesHex: String,
) {
    val firTapCount: Int get() = (firCrossoverTailBytesHex.length / 2) / 2

    fun withAllDynamicsBypassed(resetMakeupToZeroDb: Boolean = false): LegacyMbdrcConfig = copy(
        header = header.withZeroDbfsBypass(),
        bands = bands.map { it.withCompressionBypassed(resetMakeupToZeroDb) },
    )

    fun encode(): ByteArray = LegacyMbdrcCodec.encode(this)
}

object LegacyMbdrcCodec {
    private const val HEADER_BYTES_V1: Int = 12
    private const val HEADER_BYTES_V2: Int = 16

    fun decodeEnable(bytes: ByteArray): Boolean {
        require(bytes.size == 4) { "Legacy MBDRC enable requires 4 bytes, got ${bytes.size}" }
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int != 0
    }

    fun encodeEnable(enabled: Boolean): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(if (enabled) 1 else 0).array()

    fun decode(bytes: ByteArray, isV2: Boolean = false): LegacyMbdrcConfig {
        val headerBytes = if (isV2) HEADER_BYTES_V2 else HEADER_BYTES_V1
        require(bytes.size >= headerBytes + MbdrcSubbandConfig.LEGACY_BYTE_SIZE) {
            "Legacy MBDRC${if (isV2) " V2" else ""} payload too short: ${bytes.size} B"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nb = buf.short.toUShort().toInt()
        require(nb in 1..5) { "Invalid Legacy QDSP6 MBDRC numBands=$nb" }
        val limThr = buf.short
        val limMakeup = buf.short
        val limGc = buf.short
        val limDelay = buf.short
        val limMaxWait = buf.short
        val firLen = if (isV2) buf.short.toUShort().toInt() else 0
        val pad = if (isV2) buf.short.toUShort().toInt() else 0
        require(buf.remaining() >= nb * MbdrcSubbandConfig.LEGACY_BYTE_SIZE) {
            "Truncated Legacy MBDRC subband array for nb=$nb"
        }
        val bands = List(nb) { MbdrcSubbandConfig.readLegacy64(buf) }
        val tail = ByteArray(buf.remaining())
        buf.get(tail)
        return LegacyMbdrcConfig(
            header = LegacyMbdrcLimiterHeader(
                numBands = nb,
                limiterThresholdQ12 = limThr,
                limiterMakeupGainQ8 = limMakeup,
                limiterRecoveryConstQ15 = limGc,
                limiterDelayQ15 = limDelay,
                limiterMaxWaitQ15 = limMaxWait,
                isV2 = isV2,
                subbandFirLen = firLen,
                v2ReservedPad = pad,
            ),
            bands = bands,
            firCrossoverTailBytesHex = AcdbChannelMask.bytesToHex(tail),
        )
    }

    fun encode(config: LegacyMbdrcConfig): ByteArray {
        val nb = config.header.numBands
        require(nb == config.bands.size) { "Legacy MBDRC header.numBands ($nb) != bands.size (${config.bands.size})" }
        val tail = AcdbChannelMask.hexToBytes(config.firCrossoverTailBytesHex)
        val headerBytes = if (config.header.isV2) HEADER_BYTES_V2 else HEADER_BYTES_V1
        val total = headerBytes + nb * MbdrcSubbandConfig.LEGACY_BYTE_SIZE + tail.size
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(nb.toShort())
        buf.putShort(config.header.limiterThresholdQ12)
        buf.putShort(config.header.limiterMakeupGainQ8)
        buf.putShort(config.header.limiterRecoveryConstQ15)
        buf.putShort(config.header.limiterDelayQ15)
        buf.putShort(config.header.limiterMaxWaitQ15)
        if (config.header.isV2) {
            buf.putShort(config.header.subbandFirLen.toShort())
            buf.putShort(config.header.v2ReservedPad.toShort())
        }
        for (b in config.bands) b.writeLegacy64(buf)
        buf.put(tail)
        return buf.array()
    }
}

/**
 * Legacy QDSP6 `AUDPROC_MBDRC_V2` (`MID 0x0001090B`) crossover frequency metadata (`PID 0x0001090D`,
 * 4 × `u32` Hz on 5-band devices). Read-only metadata in Hexagon ADSP (real band splitting uses the
 * FIR tail in `0x0001090C`), providing exact band boundaries for UI visualization.
 */
@Serializable
data class LegacyMbdrcCrossovers(
    val freqsHz: List<Int>,
) {
    fun activeFreqsForBands(numBands: Int): List<Int> =
        freqsHz.take((numBands - 1).coerceAtLeast(0)).filter { it in 20..24_000 }

    fun encode(): ByteArray = LegacyMbdrcXoverCodec.encode(this)
}

object LegacyMbdrcXoverCodec {
    fun decode(bytes: ByteArray): LegacyMbdrcCrossovers {
        require(bytes.size >= 4 && bytes.size % 4 == 0) {
            "Legacy MBDRC V2 xover (0x1090D) requires 4*N bytes, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val freqs = List(bytes.size / 4) { buf.int }
        return LegacyMbdrcCrossovers(freqsHz = freqs)
    }

    fun encode(xover: LegacyMbdrcCrossovers): ByteArray {
        val buf = ByteBuffer.allocate(xover.freqsHz.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in xover.freqsHz) buf.putInt(f)
        return buf.array()
    }
}

// ============================================================================
// 7. Static Transfer Curve Math (`Input dBFS -> Output dBFS`) for Stage 5 UI
// ============================================================================

@Serializable
data class DynamicsTransferPoint(
    val inputDbfs: Double,
    val outputDbfs: Double,
    val netGainDb: Double,
)

object AcdbDynamicsCurveMath {

    /**
     * Evaluates the static input-to-output transfer characteristic (`Input dBFS -> Output dBFS`)
     * of a single Qualcomm MBDRC sub-band + post-band brickwall limiter across `[minInputDbfs..maxInputDbfs]`.
     */
    fun evaluateSubbandAndLimiterCurve(
        subband: MbdrcSubbandConfig?,
        limiterEnabled: Boolean,
        limiterThresholdDbfs: Double,
        limiterMakeupDb: Double = 0.0,
        minInputDbfs: Double = -90.0,
        maxInputDbfs: Double = 0.0,
        stepDb: Double = 1.0,
    ): List<DynamicsTransferPoint> {
        require(stepDb > 0.0) { "stepDb must be positive" }
        val count = (((maxInputDbfs - minInputDbfs) / stepDb).roundToInt() + 1).coerceIn(2, 2048)
        return List(count) { idx ->
            val x = (minInputDbfs + idx * stepDb).coerceAtMost(maxInputDbfs)
            val y = evaluatePoint(
                inputDbfs = x,
                subband = subband,
                limiterEnabled = limiterEnabled,
                limiterThresholdDbfs = limiterThresholdDbfs,
                limiterMakeupDb = limiterMakeupDb,
            )
            DynamicsTransferPoint(
                inputDbfs = x,
                outputDbfs = y,
                netGainDb = y - x,
            )
        }
    }

    fun evaluatePoint(
        inputDbfs: Double,
        subband: MbdrcSubbandConfig?,
        limiterEnabled: Boolean,
        limiterThresholdDbfs: Double,
        limiterMakeupDb: Double = 0.0,
    ): Double {
        var gainDb = 0.0
        if (subband != null) {
            if (subband.isDrcEnabled) {
                val deThr = subband.downExpThresholdDbfs
                val ucThr = subband.upCompThresholdDbfs
                val dcThr = subband.downCompThresholdDbfs
                when {
                    inputDbfs < deThr && subband.downExpSlope != 0.0 -> {
                        // Downward expander attenuates signals below deThr, clamped by downExpMinGainDb
                        val delta = abs(subband.downExpSlope) * (inputDbfs - deThr)
                        gainDb += max(delta, subband.downExpMinGainDb)
                    }
                    inputDbfs < ucThr && subband.upCompSlope != 0.0 -> {
                        // Upward compressor boosts quiet signals below ucThr (upCompSlope is negative in Q15)
                        gainDb += subband.upCompSlope * (inputDbfs - ucThr)
                    }
                    inputDbfs > dcThr && subband.downCompSlope != 0.0 -> {
                        // Downward compressor attenuates signals above dcThr: y = dcThr + (1 + slope)*(x - dcThr)
                        gainDb += subband.downCompSlope * (inputDbfs - dcThr)
                    }
                }
            }
            // Note: Qualcomm MBDRC applies band makeup gain when subband is active; when drc_mode == 0,
            // sub-band DRC is bypassed (0 dB gain change) unless explicitly active.
            if (subband.isDrcEnabled) {
                gainDb += subband.makeupGainDb
            }
        }

        var outDbfs = inputDbfs + gainDb + if (limiterEnabled) limiterMakeupDb else 0.0
        if (limiterEnabled) {
            outDbfs = min(outDbfs, limiterThresholdDbfs)
        }
        return outDbfs
    }
}
