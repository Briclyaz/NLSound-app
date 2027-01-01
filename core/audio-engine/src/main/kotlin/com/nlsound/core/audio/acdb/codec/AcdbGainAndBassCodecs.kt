package com.nlsound.core.audio.acdb.codec

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// ============================================================================
// 1. Q13 Gain & Master Volume Codecs
//    - AudioReach GAIN (MID 0x07001002: PID 0x08001006, 0x08001175)
//    - AudioReach VOL_CTRL Master Gain (MID 0x0700101B: PID 0x08001035)
//    - Legacy QDSP6 Gain / Soft-Vol (PIDs 0x00010C36 TX_MIC_GAIN, 0x00010C38 RX_CODEC_GAIN,
//      0x000111D5 MASTER, stereo 0x000111D4; 0x00010911 is RESAMPLER mode-config, NOT a gain)
// ============================================================================

@Serializable
data class Q13GainConfig(
    val gainQ13: Int,
    val reservedU16: UShort = 0u,
) {
    val linearGain: Double
        get() = gainQ13.toDouble() / AcdbDspFixedPoint.Q13_ONE.toDouble()

    val gainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(gainQ13, AcdbDspFixedPoint.Q13_ONE)

    fun withGainDb(db: Double): Q13GainConfig = copy(
        gainQ13 = AcdbDspFixedPoint.dbToQLinear(db, AcdbDspFixedPoint.Q13_ONE, minVal = 0, maxVal = 65535),
    )

    fun encode(): ByteArray = Q13GainCodec.encode(this)
}

object Q13GainCodec {
    fun decode(bytes: ByteArray): Q13GainConfig {
        require(bytes.size == 4) { "Q13 gain payload requires 4 bytes, got ${bytes.size}" }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val gain = bb.short.toUShort().toInt()
        val rsv = bb.short.toUShort()
        return Q13GainConfig(gainQ13 = gain, reservedU16 = rsv)
    }

    fun encode(config: Q13GainConfig): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(config.gainQ13.coerceIn(0, 65535).toShort())
            .putShort(config.reservedU16.toShort())
            .array()
}

@Serializable
data class Q13StereoGainConfig(
    val left: Q13GainConfig,
    val right: Q13GainConfig,
) {
    fun withStereoGainDb(leftDb: Double, rightDb: Double = leftDb): Q13StereoGainConfig = copy(
        left = left.withGainDb(leftDb),
        right = right.withGainDb(rightDb),
    )

    fun encode(): ByteArray = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        .put(left.encode())
        .put(right.encode())
        .array()

    companion object {
        fun decode(bytes: ByteArray): Q13StereoGainConfig {
            require(bytes.size == 8) { "Q13 stereo gain payload requires 8 bytes, got ${bytes.size}" }
            return Q13StereoGainConfig(
                left = Q13GainCodec.decode(bytes.copyOfRange(0, 4)),
                right = Q13GainCodec.decode(bytes.copyOfRange(4, 8)),
            )
        }
    }
}

// ============================================================================
// 2. AudioReach & Legacy VOL_CTRL (Multichannel Q28 Gain, Mute, Soft-Stepping Ramp)
// ============================================================================

@Serializable
data class VolCtrlChannelGainEntry(
    val channelMask: AcdbChannelMask,
    val gainQ28: UInt,
) {
    val gainDb: Double
        get() = if (gainQ28 == 0u) {
            AcdbDspFixedPoint.MIN_FLOOR_DB
        } else {
            AcdbDspFixedPoint.linearToDb(gainQ28.toLong().toDouble() / AcdbDspFixedPoint.Q28_ONE.toDouble())
        }

    fun withGainDb(db: Double): VolCtrlChannelGainEntry {
        val raw = if (db <= AcdbDspFixedPoint.MIN_FLOOR_DB) {
            0u
        } else {
            val scaled = (AcdbDspFixedPoint.dbToLinear(db) * AcdbDspFixedPoint.Q28_ONE.toDouble()).roundToLong()
            scaled.coerceIn(0L, 0xFFFF_FFFFL).toUInt()
        }
        return copy(gainQ28 = raw)
    }
}

@Serializable
data class VolCtrlMultichannelGainConfig(
    val entries: List<VolCtrlChannelGainEntry>,
    val isV2Param: Boolean = false,
) {
    fun withAllGainDb(db: Double): VolCtrlMultichannelGainConfig =
        copy(entries = entries.map { it.withGainDb(db) })

    /**
     * Applies per-channel L/R (`PCM_CHANNEL_L = 1`, `PCM_CHANNEL_R = 2`) gain offsets in dB,
     * splitting combined `ALL_CH` / `L+R+...` masks into disjoint `(L, R, remainder)` masks so
     * Qualcomm `VOL_CTRL` applies stereo balance without mask overlap or clipping.
     */
    fun withStereoBalanceOffsetsDb(
        leftOffsetDb: Double,
        rightOffsetDb: Double,
    ): VolCtrlMultichannelGainConfig {
        if (abs(leftOffsetDb) < 1e-4 && abs(rightOffsetDb) < 1e-4) return this
        val out = ArrayList<VolCtrlChannelGainEntry>(entries.size + 2)
        for (entry in entries) {
            if (entry.gainQ28 == 0u) {
                out += entry
                continue
            }
            val mask = entry.channelMask
            val hasL = mask.matchesChannelType(1)
            val hasR = mask.matchesChannelType(2)
            when {
                hasL && !hasR -> out += entry.withGainDb(entry.gainDb + leftOffsetDb)
                hasR && !hasL -> out += entry.withGainDb(entry.gainDb + rightOffsetDb)
                hasL && hasR -> {
                    val leftMask = mask.withChannelBits(newLsb = 0x2u)
                    val rightMask = mask.withChannelBits(newLsb = 0x4u)
                    out += entry.copy(channelMask = leftMask).withGainDb(entry.gainDb + leftOffsetDb)
                    out += entry.copy(channelMask = rightMask).withGainDb(entry.gainDb + rightOffsetDb)
                    val remLsb = mask.lsb and 0x6u.inv()
                    val hasRem = remLsb != 0u || mask.msb != 0u || mask.extWord2 != 0u || mask.extWord3 != 0u
                    if (hasRem) {
                        out += entry.copy(
                            channelMask = mask.withChannelBits(
                                newLsb = remLsb,
                                newMsb = mask.msb,
                                newExtWord2 = mask.extWord2,
                                newExtWord3 = mask.extWord3,
                            ),
                        )
                    }
                }
                else -> out += entry
            }
        }
        return copy(entries = out)
    }

    fun encode(): ByteArray = VolCtrlMultichannelGainCodec.encode(this)
}

/**
 * Shared monotonic bell-curve volume step reshaper used identically by [AcdbRecipeEngine]
 * and Friendly UI chart previews (`AcdbTunerCurveMath`).
 */
object AcdbVolumeCurveMath {
    /**
     * Given [ascendingStockDb] ordered from quietest step (`k = 0`, e.g. `-45 dB`) to loudest
     * step (`k = N - 1`, e.g. `0 dB`), applies a smooth quadratic bell `midLiftDb * 4 * t * (1 - t)`
     * preserving both endpoints (`k = 0` and `k = N - 1`) and enforcing strict non-decreasing
     * monotonicity so higher Android volume indices never invert below lower ones.
     */
    fun reshapeAscendingSteps(
        ascendingStockDb: List<Double>,
        midLiftDb: Double,
    ): List<Double> {
        val n = ascendingStockDb.size
        if (n <= 2 || abs(midLiftDb) < 1e-4) return ascendingStockDb
        val floorDb = ascendingStockDb.first()
        val ceilDb = ascendingStockDb.last()
        if (ceilDb - floorDb < 1.0) return ascendingStockDb

        val out = DoubleArray(n)
        out[0] = floorDb
        out[n - 1] = ceilDb
        val denom = (n - 1).toDouble()
        for (k in 1 until n - 1) {
            val t = k.toDouble() / denom
            val bell = midLiftDb * 4.0 * t * (1.0 - t)
            out[k] = (ascendingStockDb[k] + bell).coerceIn(floorDb, ceilDb)
        }
        if (midLiftDb >= 0.0) {
            for (k in n - 2 downTo 1) {
                out[k] = min(out[k], out[k + 1])
            }
            for (k in 1 until n - 1) {
                out[k] = max(out[k], out[k - 1])
            }
        } else {
            for (k in 1 until n - 1) {
                out[k] = max(out[k], out[k - 1])
            }
            for (k in n - 2 downTo 1) {
                out[k] = min(out[k], out[k + 1])
            }
        }
        return out.toList()
    }
}

object VolCtrlMultichannelGainCodec {
    fun decode(bytes: ByteArray, isV2Param: Boolean = false): VolCtrlMultichannelGainConfig {
        require(bytes.size >= 4) { "VOL_CTRL_MULTICHANNEL_GAIN too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nc = buf.int
        require(nc in 0..32) { "Invalid VOL_CTRL_MULTICHANNEL_GAIN count=$nc" }
        val fixedMaskBytes: Int? = if (!isV2Param) {
            8
        } else if (nc > 0 && buf.remaining() == nc * 20) {
            16
        } else {
            null
        }
        val list = ArrayList<VolCtrlChannelGainEntry>(nc)
        for (i in 0 until nc) {
            val mask = if (!isV2Param) AcdbChannelMask.readV1(buf) else AcdbChannelMask.readV2(buf, fixedMaskBytes)
            require(buf.remaining() >= 4) { "Truncated VOL_CTRL_MULTICHANNEL_GAIN value" }
            val g = buf.int.toUInt()
            list += VolCtrlChannelGainEntry(mask, g)
        }
        require(!buf.hasRemaining()) { "Trailing bytes in VOL_CTRL_MULTICHANNEL_GAIN: ${buf.remaining()}" }
        return VolCtrlMultichannelGainConfig(list, isV2Param)
    }

    fun encode(config: VolCtrlMultichannelGainConfig): ByteArray {
        val total = 4 + config.entries.sumOf { it.channelMask.byteSize + 4 }
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.entries.size)
        for (e in config.entries) {
            e.channelMask.writeTo(buf)
            buf.putInt(e.gainQ28.toInt())
        }
        return buf.array()
    }
}

@Serializable
data class VolCtrlChannelMuteEntry(
    val channelMask: AcdbChannelMask,
    val muted: Boolean,
)

@Serializable
data class VolCtrlMultichannelMuteConfig(
    val entries: List<VolCtrlChannelMuteEntry>,
    val isV2Param: Boolean = false,
) {
    fun withAllMuted(muted: Boolean): VolCtrlMultichannelMuteConfig =
        copy(entries = entries.map { it.copy(muted = muted) })

    fun encode(): ByteArray = VolCtrlMultichannelMuteCodec.encode(this)
}

object VolCtrlMultichannelMuteCodec {
    fun decode(bytes: ByteArray, isV2Param: Boolean = false): VolCtrlMultichannelMuteConfig {
        require(bytes.size >= 4) { "VOL_CTRL_MULTICHANNEL_MUTE too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nc = buf.int
        require(nc in 0..32) { "Invalid VOL_CTRL_MULTICHANNEL_MUTE count=$nc" }
        val fixedMaskBytes: Int? = if (!isV2Param) {
            8
        } else if (nc > 0 && buf.remaining() == nc * 20) {
            16
        } else {
            null
        }
        val list = ArrayList<VolCtrlChannelMuteEntry>(nc)
        for (i in 0 until nc) {
            val mask = if (!isV2Param) AcdbChannelMask.readV1(buf) else AcdbChannelMask.readV2(buf, fixedMaskBytes)
            require(buf.remaining() >= 4) { "Truncated VOL_CTRL_MULTICHANNEL_MUTE flag" }
            val m = buf.int != 0
            list += VolCtrlChannelMuteEntry(mask, m)
        }
        require(!buf.hasRemaining()) { "Trailing bytes in VOL_CTRL_MULTICHANNEL_MUTE: ${buf.remaining()}" }
        return VolCtrlMultichannelMuteConfig(list, isV2Param)
    }

    fun encode(config: VolCtrlMultichannelMuteConfig): ByteArray {
        val total = 4 + config.entries.sumOf { it.channelMask.byteSize + 4 }
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.entries.size)
        for (e in config.entries) {
            e.channelMask.writeTo(buf)
            buf.putInt(if (e.muted) 1 else 0)
        }
        return buf.array()
    }
}

@Serializable
data class VolCtrlRampParams(
    val periodMs: UInt,
    val stepMicros: UInt,
    val rampingCurve: UInt,
) {
    fun encode(): ByteArray = ByteBuffer.allocate(BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(periodMs.toInt())
        .putInt(stepMicros.toInt())
        .putInt(rampingCurve.toInt())
        .array()

    companion object {
        const val BYTE_SIZE = 12
        const val CURVE_LINEAR = 0u
        const val CURVE_EXPONENTIAL_DB = 1u

        fun decode(bytes: ByteArray): VolCtrlRampParams {
            require(bytes.size == BYTE_SIZE) { "VOL_CTRL ramp params require 12 bytes, got ${bytes.size}" }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return VolCtrlRampParams(
                periodMs = bb.int.toUInt(),
                stepMicros = bb.int.toUInt(),
                rampingCurve = bb.int.toUInt(),
            )
        }
    }
}

/**
 * Lossless 24-byte `PARAM_ID_SOFT_PAUSE_RAMP_PARAMETERS` (`0x0800102D`) on `MODULE_ID_SOFT_PAUSE` (`0x07001019`).
 */
@Serializable
data class SoftPauseRampParams(
    val periodMsRampUp: UInt,
    val stepMicrosRampUp: UInt,
    val rampingCurveRampUp: UInt,
    val periodMsRampDown: UInt,
    val stepMicrosRampDown: UInt,
    val rampingCurveRampDown: UInt,
    val trailingBytesHex: String = "",
) {
    fun encode(): ByteArray {
        val tail = if (trailingBytesHex.isEmpty()) ByteArray(0) else AcdbTypedBlobCodec.parseHex(trailingBytesHex)
        val buf = ByteBuffer.allocate(MIN_BYTE_SIZE + tail.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(periodMsRampUp.toInt())
        buf.putInt(stepMicrosRampUp.toInt())
        buf.putInt(rampingCurveRampUp.toInt())
        buf.putInt(periodMsRampDown.toInt())
        buf.putInt(stepMicrosRampDown.toInt())
        buf.putInt(rampingCurveRampDown.toInt())
        if (tail.isNotEmpty()) buf.put(tail)
        return buf.array()
    }

    companion object {
        const val MIN_BYTE_SIZE = 24
        const val CURVE_LINEAR = 0u
        const val CURVE_EXP = 1u
        const val CURVE_LOG = 2u
        const val CURVE_FRAC_EXP = 3u

        fun decode(bytes: ByteArray): SoftPauseRampParams {
            require(bytes.size >= MIN_BYTE_SIZE) { "SOFT_PAUSE ramp params require >=24 bytes, got ${bytes.size}" }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val upMs = bb.int.toUInt()
            val upStep = bb.int.toUInt()
            val upCurve = bb.int.toUInt()
            val downMs = bb.int.toUInt()
            val downStep = bb.int.toUInt()
            val downCurve = bb.int.toUInt()
            val tailHex = if (bytes.size > MIN_BYTE_SIZE) {
                AcdbTypedBlobCodec.formatHex(bytes.copyOfRange(MIN_BYTE_SIZE, bytes.size))
            } else {
                ""
            }
            return SoftPauseRampParams(
                periodMsRampUp = upMs,
                stepMicrosRampUp = upStep,
                rampingCurveRampUp = upCurve,
                periodMsRampDown = downMs,
                stepMicrosRampDown = downStep,
                rampingCurveRampDown = downCurve,
                trailingBytesHex = tailHex,
            )
        }
    }
}

// ============================================================================
// 3. BASS_BOOST (MID 0x07001062: 0x0800112C mode, 0x0800112D strength) &
//    PBE Psychoacoustic Bass Enhancement (AudioReach 0x07001067/0x08001150 &
//    Legacy QDSP6 0x00010C2A/0x00010C49 — identical 176-byte C struct)
// ============================================================================

object BassBoostCodec {
    fun decodeInt32Param(bytes: ByteArray): Int {
        require(bytes.size == 4) { "BASS_BOOST int32 parameter requires 4 bytes, got ${bytes.size}" }
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int
    }

    fun encodeInt32Param(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
}

@Serializable
data class AcdbPbeConfig(
    val realBassMixQ15: Short,
    val bassColorControlQ15: Short,
    val mainChainDelaySamples: Short,
    val xoverFilterOrder: Short,
    val bandpassFilterOrder: Short,
    val adrcDelaySamples: Short,
    val downsampleLevel: Short,
    val expThresholdQ7: Short,
    val expSlopeQ8: Short,
    val compThresholdQ7: Short,
    val compSlopeQ15: Short,
    val makeupGainQ12: UShort,
    val compAttack: UInt,
    val compRelease: UInt,
    val expAttack: UInt,
    val expRelease: UInt,
    val limiterBassHigh: Short,
    val limiterBassLow: Short,
    val limiterConst1Q15: Short,
    val limiterConst2Q15: Short,
    val limiterGc1Q15: Short,
    val limiterGc2Q15: Short,
    val limiterDelaySamples: Short,
    val reservedShort: Short,
    val filterStagesQ30: List<QualcommFixedPointBiquad>,
) {
    val realBassMixRatio: Double
        get() = realBassMixQ15.toInt().toDouble() / AcdbDspFixedPoint.Q15_ONE.toDouble()

    val bassColorRatio: Double
        get() = bassColorControlQ15.toInt().toDouble() / AcdbDspFixedPoint.Q15_ONE.toDouble()

    val expThresholdDbfs: Double
        get() = AcdbDspFixedPoint.mbdrcQ7ToDbfs(expThresholdQ7)

    val compThresholdDbfs: Double
        get() = AcdbDspFixedPoint.mbdrcQ7ToDbfs(compThresholdQ7)

    val compSlope: Double
        get() = AcdbDspFixedPoint.q15CompSlopeToNormalized(compSlopeQ15)

    val makeupGainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(makeupGainQ12.toInt(), AcdbDspFixedPoint.Q12_ONE)

    fun withTuning(
        realBassMixRatio: Double = this.realBassMixRatio,
        bassColorRatio: Double = this.bassColorRatio,
        makeupGainDb: Double = this.makeupGainDb,
        compThresholdDbfs: Double = this.compThresholdDbfs,
    ): AcdbPbeConfig = copy(
        realBassMixQ15 = (realBassMixRatio * AcdbDspFixedPoint.Q15_ONE).roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort(),
        bassColorControlQ15 = (bassColorRatio * AcdbDspFixedPoint.Q15_ONE).roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort(),
        makeupGainQ12 = AcdbDspFixedPoint.dbToQLinear(
            makeupGainDb,
            AcdbDspFixedPoint.Q12_ONE,
            minVal = 0,
            maxVal = 65535,
        ).toUShort(),
        compThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(compThresholdDbfs),
    )

    fun encode(): ByteArray = AcdbPbeCodec.encode(this)
}

object AcdbPbeCodec {
    const val BYTE_SIZE: Int = 176
    private const val FILTER_STAGE_COUNT: Int = 6

    fun decode(bytes: ByteArray): AcdbPbeConfig {
        require(bytes.size == BYTE_SIZE) { "PBE config requires 176 bytes, got ${bytes.size}" }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val realBassMix = bb.short
        val bassColor = bb.short
        val mainDelay = bb.short
        val xoverOrder = bb.short
        val bpOrder = bb.short
        val adrcDelay = bb.short
        val dsLevel = bb.short
        val expThr = bb.short
        val expSlope = bb.short
        val compThr = bb.short
        val compSlope = bb.short
        val makeup = bb.short.toUShort()
        val compAtt = bb.int.toUInt()
        val compRel = bb.int.toUInt()
        val expAtt = bb.int.toUInt()
        val expRel = bb.int.toUInt()
        val limHigh = bb.short
        val limLow = bb.short
        val limC1 = bb.short
        val limC2 = bb.short
        val limGc1 = bb.short
        val limGc2 = bb.short
        val limDelay = bb.short
        val rsv = bb.short
        val stages = List(FILTER_STAGE_COUNT) {
            QualcommFixedPointBiquad(
                b0Raw = bb.int,
                b1Raw = bb.int,
                b2Raw = bb.int,
                a1Raw = bb.int,
                a2Raw = bb.int,
                shiftFactor = 2,
            )
        }
        return AcdbPbeConfig(
            realBassMixQ15 = realBassMix,
            bassColorControlQ15 = bassColor,
            mainChainDelaySamples = mainDelay,
            xoverFilterOrder = xoverOrder,
            bandpassFilterOrder = bpOrder,
            adrcDelaySamples = adrcDelay,
            downsampleLevel = dsLevel,
            expThresholdQ7 = expThr,
            expSlopeQ8 = expSlope,
            compThresholdQ7 = compThr,
            compSlopeQ15 = compSlope,
            makeupGainQ12 = makeup,
            compAttack = compAtt,
            compRelease = compRel,
            expAttack = expAtt,
            expRelease = expRel,
            limiterBassHigh = limHigh,
            limiterBassLow = limLow,
            limiterConst1Q15 = limC1,
            limiterConst2Q15 = limC2,
            limiterGc1Q15 = limGc1,
            limiterGc2Q15 = limGc2,
            limiterDelaySamples = limDelay,
            reservedShort = rsv,
            filterStagesQ30 = stages,
        )
    }

    fun encode(config: AcdbPbeConfig): ByteArray {
        require(config.filterStagesQ30.size == FILTER_STAGE_COUNT) {
            "PBE config requires 6 Q30 filter stages, got ${config.filterStagesQ30.size}"
        }
        val bb = ByteBuffer.allocate(BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        bb.putShort(config.realBassMixQ15)
        bb.putShort(config.bassColorControlQ15)
        bb.putShort(config.mainChainDelaySamples)
        bb.putShort(config.xoverFilterOrder)
        bb.putShort(config.bandpassFilterOrder)
        bb.putShort(config.adrcDelaySamples)
        bb.putShort(config.downsampleLevel)
        bb.putShort(config.expThresholdQ7)
        bb.putShort(config.expSlopeQ8)
        bb.putShort(config.compThresholdQ7)
        bb.putShort(config.compSlopeQ15)
        bb.putShort(config.makeupGainQ12.toShort())
        bb.putInt(config.compAttack.toInt())
        bb.putInt(config.compRelease.toInt())
        bb.putInt(config.expAttack.toInt())
        bb.putInt(config.expRelease.toInt())
        bb.putShort(config.limiterBassHigh)
        bb.putShort(config.limiterBassLow)
        bb.putShort(config.limiterConst1Q15)
        bb.putShort(config.limiterConst2Q15)
        bb.putShort(config.limiterGc1Q15)
        bb.putShort(config.limiterGc2Q15)
        bb.putShort(config.limiterDelaySamples)
        bb.putShort(config.reservedShort)
        for (s in config.filterStagesQ30) {
            bb.putInt(s.b0Raw)
            bb.putInt(s.b1Raw)
            bb.putInt(s.b2Raw)
            bb.putInt(s.a1Raw)
            bb.putInt(s.a2Raw)
        }
        return bb.array()
    }
}

// ============================================================================
// 4. MFC Media Format Converter & IIR_RESAMPLER
//    - MID 0x07001015: PID 0x08001024 (Media Format), 0x0800104D (Resampler Cfg), 0x0800101F (Channel Mixer)
//    - MID 0x07001018: PID 0x08001033 (IIR Resampler Out Sample Rate)
// ============================================================================

@Serializable
data class MfcOutputMediaFormat(
    val sampleRateHz: Int,       // -1 = native passthrough
    val bitWidth: Short,         // -1 = native passthrough, or 16 / 24 / 32
    val numChannels: Short,      // -1 = native passthrough, or 1..16
    val channelMapping: List<Short>,
) {
    fun encode(): ByteArray = MfcMediaFormatCodec.encode(this)
}

object MfcMediaFormatCodec {
    fun decode(bytes: ByteArray): MfcOutputMediaFormat {
        require(bytes.size >= 8 && bytes.size % 2 == 0) {
            "MFC_OUTPUT_MEDIA_FORMAT requires >=8 even bytes, got ${bytes.size}"
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val sr = bb.int
        val bw = bb.short
        val nch = bb.short
        val mapCount = bb.remaining() / 2
        val map = List(mapCount) { bb.short }
        return MfcOutputMediaFormat(
            sampleRateHz = sr,
            bitWidth = bw,
            numChannels = nch,
            channelMapping = map,
        )
    }

    fun encode(fmt: MfcOutputMediaFormat): ByteArray {
        val bb = ByteBuffer.allocate(8 + fmt.channelMapping.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(fmt.sampleRateHz)
        bb.putShort(fmt.bitWidth)
        bb.putShort(fmt.numChannels)
        for (ch in fmt.channelMapping) bb.putShort(ch)
        return bb.array()
    }
}

/**
 * Official Qualcomm AudioReach SPF `param_id_mfc_resampler_cfg_t` (`0x0800104D`, 12 bytes, `mfc_api.h`).
 *
 * Layout (packed LE):
 *  - `+0  u32 resampler_type`: 0 = FIR resampler (default), 1 = IIR resampler, 2 = IIR preferred
 *  - `+4  u32 use_hw_rs`:      0 = Software resampler (default), 1 = Hardware resampler
 *  - `+8  u16 dynamic_mode`:   0 = Generic resampling (default), 1 = Dynamic resampling (FIR + SW only)
 *  - `+10 u16 delay_type`:     0 = High delay smooth transition (default), 1 = Low delay
 */
@Serializable
data class MfcResamplerConfig(
    val resamplerType: Int = TYPE_FIR,
    val useHwResampler: Int = 0,
    val dynamicMode: Int = 0,
    val delayType: Int = 0,
) {
    fun encode(): ByteArray = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(resamplerType)
        .putInt(useHwResampler)
        .putShort(dynamicMode.toShort())
        .putShort(delayType.toShort())
        .array()

    fun summaryLabel(): String {
        val typeStr = when (resamplerType) {
            TYPE_FIR -> "FIR"
            TYPE_IIR -> "IIR"
            TYPE_IIR_PREFERRED -> "IIR-pref"
            else -> "type=$resamplerType"
        }
        if (resamplerType == TYPE_IIR) return typeStr
        val engineStr = if (useHwResampler != 0) "HW" else "SW"
        if (useHwResampler != 0) return "$typeStr · $engineStr"
        val modeStr = if (dynamicMode != 0) "Dynamic" else "Generic"
        val delayStr = if (dynamicMode != 0 && delayType != 0) " · LowDelay" else ""
        return "$typeStr · $engineStr · $modeStr$delayStr"
    }

    companion object {
        const val TYPE_FIR = 0
        const val TYPE_IIR = 1
        const val TYPE_IIR_PREFERRED = 2

        fun decode(bytes: ByteArray): MfcResamplerConfig {
            require(bytes.size == 12) { "MFC_RESAMPLER_CFG requires 12 bytes, got ${bytes.size}" }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return MfcResamplerConfig(
                resamplerType = bb.int,
                useHwResampler = bb.int,
                dynamicMode = bb.short.toInt() and 0xFFFF,
                delayType = bb.short.toInt() and 0xFFFF,
            )
        }
    }
}

/**
 * Official Qualcomm AudioReach SPF `param_id_dynamic_resampler_config_t`
 * (`0x08001025`, 8 bytes, `dynamic_resampler_api.h`).
 */
@Serializable
data class DynamicResamplerConfig(
    val useHwResampler: Int = 0,
    val dynamicMode: Int = 0,
    val delayType: Int = 0,
) {
    fun encode(): ByteArray = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(useHwResampler)
        .putShort(dynamicMode.toShort())
        .putShort(delayType.toShort())
        .array()

    fun summaryLabel(): String {
        if (useHwResampler != 0) return "FIR · HW"
        val modeStr = if (dynamicMode != 0) "Dynamic" else "Generic"
        val delayStr = if (dynamicMode != 0 && delayType != 0) " · LowDelay" else ""
        return "FIR · SW · $modeStr$delayStr"
    }

    companion object {
        fun decode(bytes: ByteArray): DynamicResamplerConfig {
            require(bytes.size == 8) { "DYNAMIC_RESAMPLER_CONFIG requires 8 bytes, got ${bytes.size}" }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return DynamicResamplerConfig(
                useHwResampler = bb.int,
                dynamicMode = bb.short.toInt() and 0xFFFF,
                delayType = bb.short.toInt() and 0xFFFF,
            )
        }
    }
}

/**
 * Legacy QDSP6 `AUDPROC_PARAM_ID_DYNAMIC_RESAMPLER_MODE_CONFIG` (`0x00010911`, 4 bytes) on
 * `AUDPROC_MODULE_ID_RESAMPLER` (`0x00010719`, "AUDIO HIGH THD RESAMPLER").
 *
 * Layout per QACT 7.4 definitions (CONFIG_ELEMENT):
 *  - `+0 u8 dynamic_mode`: 0 = Generic resampling (default), 1 = Dynamic resampling
 *  - `+1 u8 delay_type`: 0 = High delay with smooth transition (default),
 *    1 = Low delay with visible transitional phase distortion (only meaningful when mode = 1)
 *  - `+2 u16 reserved`: clients must set to 0 (HIDE)
 *
 * Joyeuse device fixture (ACDB XML dump): `AUDIO_DYNAMIC_RESAMPLER_MODE_CONFIG_0`
 * payload `00 00 00 00` (Generic mode, 4792 references).
 */
@Serializable
data class LegacyResamplerModeConfig(
    val dynamicMode: Int = MODE_GENERIC,
    val delayType: Int = DELAY_HIGH_SMOOTH,
    val reservedU16: UShort = 0u,
) {
    val isDynamic: Boolean
        get() = dynamicMode != MODE_GENERIC

    fun summaryLabel(): String {
        if (!isDynamic) return "Generic resampling"
        val delayStr = if (delayType != DELAY_HIGH_SMOOTH) " · LowDelay" else " · HighDelay"
        return "Dynamic resampling$delayStr"
    }

    fun encode(): ByteArray = ByteBuffer.allocate(BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        .put((dynamicMode and 0xFF).toByte())
        .put((delayType and 0xFF).toByte())
        .putShort(reservedU16.toShort())
        .array()

    companion object {
        const val BYTE_SIZE = 4
        const val MODE_GENERIC = 0
        const val MODE_DYNAMIC = 1
        const val DELAY_HIGH_SMOOTH = 0
        const val DELAY_LOW_DISTORTION = 1

        fun decode(bytes: ByteArray): LegacyResamplerModeConfig {
            require(bytes.size == BYTE_SIZE) {
                "DYNAMIC_RESAMPLER_MODE_CONFIG requires 4 bytes, got ${bytes.size}"
            }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return LegacyResamplerModeConfig(
                dynamicMode = bb.get().toInt() and 0xFF,
                delayType = bb.get().toInt() and 0xFF,
                reservedU16 = bb.short.toUShort(),
            )
        }
    }
}

@Serializable
data class ChMixerTable(
    val numInputChannels: Int,
    val numOutputChannels: Int,
    val inputChannelMap: List<Short>,
    val outputChannelMap: List<Short>,
    val matrixCoeffsQ14: List<Short>, // row-major [outIdx * numInputChannels + inIdx], 16384 = 1.0 (0 dB)
) {
    val isStereoLrTwoByTwo: Boolean
        get() = numInputChannels == 2 &&
            numOutputChannels == 2 &&
            outputChannelMap.contains(1.toShort()) &&
            outputChannelMap.contains(2.toShort())

    fun coeffLinearAt(outIdx: Int, inIdx: Int): Double =
        matrixCoeffsQ14[outIdx * numInputChannels + inIdx].toInt().toDouble() / AcdbDspFixedPoint.Q14_ONE.toDouble()

    fun withStereoBalanceOffsetsDb(leftOffsetDb: Double, rightOffsetDb: Double): ChMixerTable {
        if (!isStereoLrTwoByTwo || (abs(leftOffsetDb) < 1e-4 && abs(rightOffsetDb) < 1e-4)) return this
        val leftScale = AcdbDspFixedPoint.dbToLinear(leftOffsetDb)
        val rightScale = AcdbDspFixedPoint.dbToLinear(rightOffsetDb)
        val updated = matrixCoeffsQ14.toMutableList()
        for (outIdx in 0 until numOutputChannels) {
            val scale = when (outputChannelMap[outIdx].toInt()) {
                1 -> leftScale
                2 -> rightScale
                else -> 1.0
            }
            for (inIdx in 0 until numInputChannels) {
                val cell = outIdx * numInputChannels + inIdx
                val scaled = (updated[cell].toInt().toDouble() * scale).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                updated[cell] = scaled.toShort()
            }
        }
        return copy(matrixCoeffsQ14 = updated)
    }
}

@Serializable
data class ChMixerConfig(
    val tables: List<ChMixerTable>,
) {
    val hasStereoLrTable: Boolean
        get() = tables.any { it.isStereoLrTwoByTwo }

    fun withStereoBalanceOffsetsDb(leftOffsetDb: Double, rightOffsetDb: Double): ChMixerConfig =
        copy(tables = tables.map { it.withStereoBalanceOffsetsDb(leftOffsetDb, rightOffsetDb) })

    fun encode(): ByteArray = ChMixerCoeffCodec.encode(this)
}

object ChMixerCoeffCodec {

    fun decode(bytes: ByteArray): ChMixerConfig {
        require(bytes.size >= 4) { "CHMIXER_COEFF requires >=4 bytes, got ${bytes.size}" }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val numTables = bb.int
        require(numTables in 0..32) { "Invalid CHMIXER_COEFF numTables=$numTables" }
        val tables = ArrayList<ChMixerTable>(numTables)
        for (t in 0 until numTables) {
            require(bb.remaining() >= 4) { "Truncated CHMIXER_COEFF table header" }
            val nIn = bb.short.toUShort().toInt()
            val nOut = bb.short.toUShort().toInt()
            require(nIn in 1..32 && nOut in 1..32) { "Invalid CHMIXER dimensions ${nIn}x$nOut" }
            val shortCount = nIn + nOut + nIn * nOut
            val padShorts = shortCount % 2 // each table is padded to a 4-byte boundary
            val neededBytes = (shortCount + padShorts) * 2
            require(bb.remaining() >= neededBytes) {
                "Truncated CHMIXER table body: needed $neededBytes B, rem=${bb.remaining()}"
            }
            val inMap = List(nIn) { bb.short }
            val outMap = List(nOut) { bb.short }
            val coeffs = List(nIn * nOut) { bb.short }
            if (padShorts > 0) bb.short // consume 2-byte alignment pad
            tables += ChMixerTable(
                numInputChannels = nIn,
                numOutputChannels = nOut,
                inputChannelMap = inMap,
                outputChannelMap = outMap,
                matrixCoeffsQ14 = coeffs,
            )
        }
        require(!bb.hasRemaining()) { "Trailing bytes in CHMIXER_COEFF: ${bb.remaining()}" }
        return ChMixerConfig(tables)
    }

    fun encode(config: ChMixerConfig): ByteArray {
        val total = 4 + config.tables.sumOf { t ->
            val sc = t.numInputChannels + t.numOutputChannels + t.numInputChannels * t.numOutputChannels
            4 + (sc + (sc % 2)) * 2
        }
        val bb = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(config.tables.size)
        for (t in config.tables) {
            require(t.inputChannelMap.size == t.numInputChannels)
            require(t.outputChannelMap.size == t.numOutputChannels)
            require(t.matrixCoeffsQ14.size == t.numInputChannels * t.numOutputChannels)
            bb.putShort(t.numInputChannels.toShort())
            bb.putShort(t.numOutputChannels.toShort())
            for (v in t.inputChannelMap) bb.putShort(v)
            for (v in t.outputChannelMap) bb.putShort(v)
            for (v in t.matrixCoeffsQ14) bb.putShort(v)
            val sc = t.numInputChannels + t.numOutputChannels + t.numInputChannels * t.numOutputChannels
            if (sc % 2 != 0) bb.putShort(0)
        }
        return bb.array()
    }
}

object IirResamplerOutCfgCodec {
    fun decodeSampleRateHz(bytes: ByteArray): Int {
        require(bytes.size == 4) { "IIR_RESAMPLER_OUT_CFG requires 4 bytes, got ${bytes.size}" }
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int
    }

    fun encodeSampleRateHz(sampleRateHz: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(sampleRateHz).array()
}
