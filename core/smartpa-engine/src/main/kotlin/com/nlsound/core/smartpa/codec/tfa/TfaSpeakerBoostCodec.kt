package com.nlsound.core.smartpa.codec.tfa

import com.nlsound.core.smartpa.model.AmpBiquadBand
import com.nlsound.core.smartpa.model.AmpFilterType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class TfaBqfbSlot(
    val slotIndex: Int,
    val channelBank: Int,
    val shift: Int,
    val bypassed: Boolean,
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
    val band: AmpBiquadBand,
)

sealed class TfaDspPayload {
    data class Bqfb(
        val flags: Int,
        val slots: List<TfaBqfbSlot>,
        val channelSplitIndex: Int,
        val rawLength: Int,
    ) : TfaDspPayload()

    data class SbAlgoParams(
        val flags: Int,
        val algoVersion: Int,
        val enableFlags: List<Boolean>,
        val words: IntArray,
        val rawLength: Int,
    ) : TfaDspPayload() {
        val isMono: Boolean get() = (flags and 0x04) != 0 || words.size < 250

        fun channelCount(): Int = when {
            !isMono && words.size >= CH0_BASE + CH_STRIDE + 12 -> 2
            words.size >= CH0_BASE + 12 -> 1
            else -> 0
        }

        fun channelBase(ch: Int): Int = CH0_BASE + ch * CH_STRIDE

        fun lowBandFreqWordIndex(ch: Int): Int = channelBase(ch) + 3
        fun tmaxWordIndex(ch: Int): Int = channelBase(ch) + 8
        fun exGainLimitWordIndex(ch: Int): Int = channelBase(ch) + 10

        companion object {
            const val CH0_BASE = 22
            const val CH_STRIDE = 159
        }
    }

    data class SbLsModel(
        val flags: Int,
        val isMono: Boolean,
        val words: IntArray,
        val channelF0Hz: List<Int>,
        val channelXmaxMm: List<Double>,
        val channelQ: List<Double>,
        val channelTmaxC: List<Int?>,
        val rawLength: Int,
    ) : TfaDspPayload()

    data class SbMbDrc(
        val flags: Int,
        val version: Int,
        val rawLength: Int,
    ) : TfaDspPayload()

    data class SbExcursionFilters(
        val flags: Int,
        val rawLength: Int,
    ) : TfaDspPayload()
}

/**
 * Zero-hardcode protocol-invariant decoder & encoder for NXP TFA2 DSP RPC payloads
 * (`BQFB SetCoeffs`, `SB SetAlgoParams`, `MBDRC SetMBDrc`, `SetExcursionFilters`).
 * Works identically for blobs embedded inside `tfa98xx.cnt` (`MG3_*`) and Qualcomm ACDB pools.
 */
object TfaSpeakerBoostCodec {

    const val DEFAULT_SAMPLE_RATE_HZ = 48000

    fun detectAndParse(bytes: ByteArray, sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ): TfaDspPayload? {
        if (bytes.size < 24) return null
        val flags = bytes[0].toInt() and 0xFF
        val modId = bytes[1].toInt() and 0xFF
        val paramId = bytes[2].toInt() and 0xFF
        if (flags !in 0x00..0x0F) return null

        return when {
            modId == 0x82 && paramId == 0x00 -> parseBqfb(bytes, flags, sampleRateHz)
            modId == 0x81 && paramId == 0x00 -> parseSbAlgoParams(bytes, flags)
            modId == 0x81 && paramId == 0x06 -> parseSbLsModel(bytes, flags)
            modId == 0x81 && paramId == 0x07 -> parseSbMbDrc(bytes, flags)
            modId == 0x81 && paramId == 0x0A -> if (bytes.size >= 36) TfaDspPayload.SbExcursionFilters(flags, bytes.size) else null
            else -> null
        }
    }

    private fun parseBqfb(bytes: ByteArray, flags: Int, sampleRateHz: Int): TfaDspPayload.Bqfb? {
        if (bytes.size < 24) return null
        if (bytes[3].toInt() != 0 || bytes[4].toInt() != 0 || bytes[5].toInt() != 0) return null
        val bodyLen = bytes.size - 6
        if (bodyLen % 18 !in 0..3) return null
        val slotCount = bodyLen / 18
        if (slotCount < 1) return null

        val rawSlots = ArrayList<RawBqfbSlot>(slotCount)
        var pos = 6
        for (idx in 0 until slotCount) {
            val sh = readS24Be(bytes, pos)
            val w1 = readS24Be(bytes, pos + 3)
            val w2 = readS24Be(bytes, pos + 6)
            val w3 = readS24Be(bytes, pos + 9)
            val w4 = readS24Be(bytes, pos + 12)
            val w5 = readS24Be(bytes, pos + 15)
            pos += 18

            val isBypass = (w1 == 0 && w2 == 0 && w3 == 0 && w4 == 0 && w5 == 0) || (sh == -1 && w1 == 0 && w5 == 0)
            if (isBypass) {
                rawSlots += RawBqfbSlot(idx, sh, true, 1.0, 0.0, 0.0, 0.0, 0.0)
                continue
            }
            if (sh !in 0..8) return null
            val scale = (1 shl (23 - sh)).toDouble()
            val a2 = -w1 / scale
            val a1 = -w2 / scale
            val b2 = w3 / scale
            val b1 = w4 / scale
            val b0 = w5 / scale
            // Strict BIBO stability invariant prevents false positives on arbitrary binary data
            if (abs(a2) >= 1.0 || abs(a1) >= 1.0 + a2 + 1e-4) return null
            rawSlots += RawBqfbSlot(idx, sh, false, b0, b1, b2, a1, a2)
        }

        val activeIndices = rawSlots.filterNot { it.bypassed }.map { it.index }
        if (activeIndices.isEmpty()) return null
        val splitIndex = detectChannelSplit(slotCount, activeIndices)

        val slots = rawSlots.map { rs ->
            val bank = if (splitIndex in 1 until slotCount && rs.index >= splitIndex) 1 else 0
            val band = classifyBiquad(rs, bank, sampleRateHz)
            TfaBqfbSlot(
                slotIndex = rs.index,
                channelBank = bank,
                shift = rs.shift,
                bypassed = rs.bypassed,
                b0 = rs.b0,
                b1 = rs.b1,
                b2 = rs.b2,
                a1 = rs.a1,
                a2 = rs.a2,
                band = band,
            )
        }
        return TfaDspPayload.Bqfb(
            flags = flags,
            slots = slots,
            channelSplitIndex = splitIndex,
            rawLength = bytes.size,
        )
    }

    private fun detectChannelSplit(slotCount: Int, activeIndices: List<Int>): Int {
        if (slotCount >= 30) {
            val hasLow = activeIndices.any { it in 0..14 }
            val hasHigh = activeIndices.any { it in 15..29 }
            if (hasLow && hasHigh) return 15
        }
        val half = slotCount / 2
        if (half >= 5) {
            val hasLow = activeIndices.any { it < half }
            val hasHigh = activeIndices.any { it >= half }
            if (hasLow && hasHigh) return half
        }
        return slotCount
    }

    private fun classifyBiquad(rs: RawBqfbSlot, channelBank: Int, sampleRateHz: Int): AmpBiquadBand {
        if (rs.bypassed) {
            return AmpBiquadBand(
                slotIndex = rs.index,
                channelBank = channelBank,
                filterType = AmpFilterType.BYPASS,
                bypassed = true,
                frequencyHz = 1000.0,
                q = 0.707,
                gainDb = 0.0,
                passbandGainDb = 0.0,
                b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0,
            )
        }
        val dcDb = evalMagDb(rs.b0, rs.b1, rs.b2, rs.a1, rs.a2, 0.0)
        val nyqDb = evalMagDb(rs.b0, rs.b1, rs.b2, rs.a1, rs.a2, PI)
        val r = if (rs.a2 > 0.0) sqrt(rs.a2) else 0.0
        val omega = if (abs(1.0 + rs.a2) > 1e-6) {
            acos((-rs.a1 / (1.0 + rs.a2)).coerceIn(-1.0, 1.0))
        } else {
            PI * 0.25
        }
        val fc = (omega * sampleRateHz / (2.0 * PI)).coerceIn(10.0, sampleRateHz * 0.48)
        val fcDb = evalMagDb(rs.b0, rs.b1, rs.b2, rs.a1, rs.a2, omega)
        val qEst = if (r > 1e-6 && r < 1.0) {
            (omega / (-2.0 * kotlin.math.ln(r))).coerceIn(0.2, 16.0)
        } else {
            0.707
        }

        val (type, gainDb, pbDb) = when {
            nyqDb - dcDb >= 12.0 -> Triple(AmpFilterType.HPF, 0.0, nyqDb)
            dcDb - nyqDb >= 12.0 -> Triple(AmpFilterType.LPF, 0.0, dcDb)
            dcDb - nyqDb >= 1.5 -> Triple(AmpFilterType.LOW_SHELF, dcDb - nyqDb, nyqDb)
            nyqDb - dcDb >= 1.5 -> Triple(AmpFilterType.HIGH_SHELF, nyqDb - dcDb, dcDb)
            else -> Triple(AmpFilterType.PEAKING, fcDb - dcDb, 0.0)
        }
        return AmpBiquadBand(
            slotIndex = rs.index,
            channelBank = channelBank,
            filterType = type,
            bypassed = false,
            frequencyHz = fc,
            q = qEst,
            gainDb = gainDb,
            passbandGainDb = pbDb,
            b0 = rs.b0, b1 = rs.b1, b2 = rs.b2, a1 = rs.a1, a2 = rs.a2,
        )
    }

    private fun parseSbAlgoParams(bytes: ByteArray, flags: Int): TfaDspPayload.SbAlgoParams? {
        if (bytes.size < 120) return null
        val wordCount = (bytes.size - 3) / 3
        if (wordCount < 40) return null
        val words = IntArray(wordCount) { i -> readS24Be(bytes, 3 + i * 3) }
        val w0 = words[0] and 0xFFFFFF
        if (((w0 ushr 16) and 0xFF) != 0x81) return null
        if (words[1] !in 0..1 || words[2] !in 0..1 || words[3] !in 0..1) return null
        return TfaDspPayload.SbAlgoParams(
            flags = flags,
            algoVersion = w0,
            enableFlags = listOf(words[1] != 0, words[2] != 0, words[3] != 0),
            words = words,
            rawLength = bytes.size,
        )
    }

    private fun parseSbLsModel(bytes: ByteArray, flags: Int): TfaDspPayload.SbLsModel? {
        if (bytes.size < 99) return null
        val wordCount = (bytes.size - 3) / 3
        val isMono = (flags and 0x04) != 0 || wordCount < 64
        val chCount = if (isMono) 1 else 2
        if (wordCount < chCount * 32 || wordCount > chCount * 32 + 4) return null
        val words = IntArray(wordCount) { i -> readS24Be(bytes, 3 + i * 3) }
        val f0List = ArrayList<Int>(chCount)
        val xmaxList = ArrayList<Double>(chCount)
        val qList = ArrayList<Double>(chCount)
        val tmaxList = ArrayList<Int?>(chCount)
        for (ch in 0 until chCount) {
            val base = ch * 32
            val f0 = words[base + 0]
            if (f0 !in 150..2500) return null
            val xmaxMm = words[base + 1] / 1_048_576.0
            if (xmaxMm !in 0.05..3.0) return null
            val qEst = (words[base + 6] / 65_536.0).takeIf { it in 0.4..12.0 } ?: 2.5
            val tmaxC = (words[base + 25] / 32_768.0).roundToInt().takeIf { it in 50..180 }
            f0List += f0
            xmaxList += xmaxMm
            qList += qEst
            tmaxList += tmaxC
        }
        return TfaDspPayload.SbLsModel(
            flags = flags,
            isMono = isMono,
            words = words,
            channelF0Hz = f0List,
            channelXmaxMm = xmaxList,
            channelQ = qList,
            channelTmaxC = tmaxList,
            rawLength = bytes.size,
        )
    }

    private fun parseSbMbDrc(bytes: ByteArray, flags: Int): TfaDspPayload.SbMbDrc? {
        if (bytes.size < 64) return null
        val w0 = readS24Be(bytes, 3) and 0xFFFFFF
        if (((w0 ushr 16) and 0xFF) != 0x81) return null
        return TfaDspPayload.SbMbDrc(flags = flags, version = w0, rawLength = bytes.size)
    }

    fun patchBqfbSlot(
        stockPayload: ByteArray,
        slotIndex: Int,
        filterType: AmpFilterType,
        frequencyHz: Double,
        q: Double,
        gainDb: Double,
        passbandGainDb: Double,
        bypassed: Boolean,
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
    ): ByteArray? {
        val offset = 6 + slotIndex * 18
        if (offset + 18 > stockPayload.size) return null
        val out = stockPayload.copyOf()
        val encoded = encodeBiquadSlot(
            filterType = if (bypassed) AmpFilterType.BYPASS else filterType,
            frequencyHz = frequencyHz,
            q = q,
            gainDb = gainDb,
            passbandGainDb = passbandGainDb,
            sampleRateHz = sampleRateHz,
        ) ?: return null
        for (i in 0 until 6) {
            writeS24Be(out, offset + i * 3, encoded[i])
        }
        return out
    }

    fun encodeBiquadSlot(
        filterType: AmpFilterType,
        frequencyHz: Double,
        q: Double,
        gainDb: Double,
        passbandGainDb: Double,
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
    ): IntArray? {
        if (filterType == AmpFilterType.BYPASS) {
            return if (abs(passbandGainDb) < 0.2) {
                intArrayOf(-1, 0, 0, 0, 0, 0)
            } else {
                val g = 10.0.pow(passbandGainDb / 20.0)
                quantizeTfaBiquad(g, 0.0, 0.0, 0.0, 0.0)
            }
        }
        val fc = frequencyHz.coerceIn(15.0, sampleRateHz * 0.48)
        val safeQ = q.coerceIn(0.2, 16.0)
        val w0 = 2.0 * PI * fc / sampleRateHz
        val cosW = cos(w0)
        val sinW = sin(w0)
        val alpha = sinW / (2.0 * safeQ)
        val aLin = 10.0.pow(gainDb.coerceIn(-24.0, 24.0) / 40.0)
        val pbLin = 10.0.pow(passbandGainDb / 20.0)

        var b0: Double
        var b1: Double
        var b2: Double
        var a0: Double
        var a1: Double
        var a2: Double

        when (filterType) {
            AmpFilterType.HPF -> {
                b0 = ((1.0 + cosW) / 2.0) * pbLin
                b1 = -(1.0 + cosW) * pbLin
                b2 = ((1.0 + cosW) / 2.0) * pbLin
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW
                a2 = 1.0 - alpha
            }
            AmpFilterType.LPF -> {
                b0 = ((1.0 - cosW) / 2.0) * pbLin
                b1 = (1.0 - cosW) * pbLin
                b2 = ((1.0 - cosW) / 2.0) * pbLin
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW
                a2 = 1.0 - alpha
            }
            AmpFilterType.PEAKING -> {
                b0 = 1.0 + alpha * aLin
                b1 = -2.0 * cosW
                b2 = 1.0 - alpha * aLin
                a0 = 1.0 + alpha / aLin
                a1 = -2.0 * cosW
                a2 = 1.0 - alpha / aLin
            }
            AmpFilterType.LOW_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(aLin) * alpha
                b0 = aLin * ((aLin + 1.0) - (aLin - 1.0) * cosW + twoSqrtAAlpha) * pbLin
                b1 = 2.0 * aLin * ((aLin - 1.0) - (aLin + 1.0) * cosW) * pbLin
                b2 = aLin * ((aLin + 1.0) - (aLin - 1.0) * cosW - twoSqrtAAlpha) * pbLin
                a0 = (aLin + 1.0) + (aLin - 1.0) * cosW + twoSqrtAAlpha
                a1 = -2.0 * ((aLin - 1.0) + (aLin + 1.0) * cosW)
                a2 = (aLin + 1.0) + (aLin - 1.0) * cosW - twoSqrtAAlpha
            }
            AmpFilterType.HIGH_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(aLin) * alpha
                b0 = aLin * ((aLin + 1.0) + (aLin - 1.0) * cosW + twoSqrtAAlpha) * pbLin
                b1 = -2.0 * aLin * ((aLin - 1.0) + (aLin + 1.0) * cosW) * pbLin
                b2 = aLin * ((aLin + 1.0) + (aLin - 1.0) * cosW - twoSqrtAAlpha) * pbLin
                a0 = (aLin + 1.0) - (aLin - 1.0) * cosW + twoSqrtAAlpha
                a1 = 2.0 * ((aLin - 1.0) - (aLin + 1.0) * cosW)
                a2 = (aLin + 1.0) - (aLin - 1.0) * cosW - twoSqrtAAlpha
            }
            AmpFilterType.BYPASS -> return intArrayOf(-1, 0, 0, 0, 0, 0)
        }
        val nb0 = b0 / a0
        val nb1 = b1 / a0
        val nb2 = b2 / a0
        val na1 = a1 / a0
        val na2 = a2 / a0
        if (abs(na2) >= 1.0 || abs(na1) >= 1.0 + na2) return null
        return quantizeTfaBiquad(nb0, nb1, nb2, na1, na2)
    }

    private fun quantizeTfaBiquad(b0: Double, b1: Double, b2: Double, a1: Double, a2: Double): IntArray? {
        val raw = doubleArrayOf(-a2, -a1, b2, b1, b0)
        val maxAbs = raw.maxOf { abs(it) }
        for (shift in 0..8) {
            val scale = (1 shl (23 - shift)).toDouble()
            if (maxAbs * scale <= 8388607.0) {
                return intArrayOf(
                    shift,
                    (raw[0] * scale).toInt(),
                    (raw[1] * scale).toInt(),
                    (raw[2] * scale).toInt(),
                    (raw[3] * scale).toInt(),
                    (raw[4] * scale).toInt(),
                )
            }
        }
        return null
    }

    fun patchSbAlgoWord(stockPayload: ByteArray, wordIndex: Int, newValue: Int): ByteArray? {
        val off = 3 + wordIndex * 3
        if (wordIndex < 0 || off + 3 > stockPayload.size) return null
        val out = stockPayload.copyOf()
        writeS24Be(out, off, newValue)
        return out
    }

    fun evaluateBankResponseDb(
        bands: List<AmpBiquadBand>,
        frequenciesHz: DoubleArray,
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
    ): DoubleArray {
        val out = DoubleArray(frequenciesHz.size)
        for (i in frequenciesHz.indices) {
            val omega = 2.0 * PI * frequenciesHz[i] / sampleRateHz
            var sumDb = 0.0
            for (b in bands) {
                if (b.bypassed || b.filterType == AmpFilterType.BYPASS) {
                    if (abs(b.passbandGainDb) >= 0.2) sumDb += b.passbandGainDb
                } else {
                    sumDb += evalMagDb(b.b0, b.b1, b.b2, b.a1, b.a2, omega)
                }
            }
            out[i] = sumDb.coerceIn(-48.0, 24.0)
        }
        return out
    }

    fun evaluateExcursionModelDb(
        f0Hz: Double,
        qRes: Double,
        xmaxShiftDb: Double,
        frequenciesHz: DoubleArray,
    ): DoubleArray {
        val safeF0 = f0Hz.coerceIn(100.0, 4000.0)
        val safeQ = qRes.coerceIn(0.4, 12.0)
        return DoubleArray(frequenciesHz.size) { i ->
            val ratio = frequenciesHz[i] / safeF0
            val denom = sqrt((1.0 - ratio * ratio).pow(2) + (ratio / safeQ).pow(2))
            (20.0 * log10(1.0 / max(1e-6, denom)) + xmaxShiftDb).coerceIn(-48.0, 12.0)
        }
    }

    private fun evalMagDb(b0: Double, b1: Double, b2: Double, a1: Double, a2: Double, omega: Double): Double {
        val c1 = cos(omega)
        val s1 = -sin(omega)
        val c2 = cos(2.0 * omega)
        val s2 = -sin(2.0 * omega)
        val nr = b0 + b1 * c1 + b2 * c2
        val ni = b1 * s1 + b2 * s2
        val dr = 1.0 + a1 * c1 + a2 * c2
        val di = a1 * s1 + a2 * s2
        val num = sqrt(nr * nr + ni * ni)
        val den = max(1e-9, sqrt(dr * dr + di * di))
        return 20.0 * log10(max(1e-6, num / den))
    }

    internal fun readS24Be(bytes: ByteArray, off: Int): Int {
        val v = ((bytes[off].toInt() and 0xFF) shl 16) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            (bytes[off + 2].toInt() and 0xFF)
        return if ((v and 0x800000) != 0) v - 0x1000000 else v
    }

    internal fun writeS24Be(bytes: ByteArray, off: Int, value: Int) {
        val v = value and 0xFFFFFF
        bytes[off] = ((v ushr 16) and 0xFF).toByte()
        bytes[off + 1] = ((v ushr 8) and 0xFF).toByte()
        bytes[off + 2] = (v and 0xFF).toByte()
    }

    private data class RawBqfbSlot(
        val index: Int,
        val shift: Int,
        val bypassed: Boolean,
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double,
    )
}
