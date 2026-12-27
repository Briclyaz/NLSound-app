package com.nlsound.core.audio.acdb.codec

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Codecs for Qualcomm Legacy QDSP6 Feedback Speaker Protection V2 (`AFE_FB_SPKR_PROT_RX`,
 * `MID 0x0001025F`), verified against Hexagon ADSP `sp_v2_rx` (`capi_v2_sp_v2_rx_set_param` and
 * `sp_v2_rx` core binary layout).
 *
 * Every codec preserves unparsed OEM bytes verbatim so `decode(bytes).encode()` is 100% byte-for-byte
 * lossless while enabling full tuning of:
 * - `PID 0x00010203`: Master enable (`ModuleEnableCodec`)
 * - `PID 0x00010261`: Static config & `features_bitmask` (`HPF | Thermal | Excursion | ACM`)
 * - `PID 0x00010263`: 5-stage Q(31-shift) HPF biquad bank (`num_shift[5]` + `den_shift[5]`)
 * - `PID 0x00010264`: Excursion model (`ex_gain_limit` Q31, `Xmax` Q28 mm, 48-tap FIR `h_x(n)` @ 16 kHz)
 * - `PID 0x00010265`: Thermal model (`Tmax` Q6 °C, `Tmax_hard_cap` Q6 °C)
 * - `PID 0x00010266`: ACM / Thermal margin (`Tmargin` Q6 °C; active thermal throttle = `Tmax - Tmargin`)
 */

// ============================================================================
// 1. Static Config & Feature Bitmask (`PID 0x00010261`, >= 36 B)
// ============================================================================

@Serializable
data class SpV2StaticConfig(
    val version: Int,
    val featuresBitmask: Int,
    val numHpfStages: Int,
    val rawBytesHex: String,
) {
    val hpfEnabled: Boolean get() = (featuresBitmask and BIT_HPF) != 0
    val thermalEnabled: Boolean get() = (featuresBitmask and BIT_THERMAL) != 0
    val excursionEnabled: Boolean get() = (featuresBitmask and BIT_EXCURSION) != 0
    val acmEnabled: Boolean get() = (featuresBitmask and BIT_ACM) != 0

    fun withFeatures(
        hpf: Boolean? = null,
        thermal: Boolean? = null,
        excursion: Boolean? = null,
        acm: Boolean? = null,
    ): SpV2StaticConfig {
        var mask = featuresBitmask
        if (hpf != null) mask = if (hpf) (mask or BIT_HPF) else (mask and BIT_HPF.inv())
        if (thermal != null) mask = if (thermal) (mask or BIT_THERMAL) else (mask and BIT_THERMAL.inv())
        if (excursion != null) mask = if (excursion) (mask or BIT_EXCURSION) else (mask and BIT_EXCURSION.inv())
        if (acm != null) mask = if (acm) (mask or BIT_ACM) else (mask and BIT_ACM.inv())
        return copy(featuresBitmask = mask)
    }

    fun withNumHpfStages(stages: Int): SpV2StaticConfig = copy(
        numHpfStages = stages.coerceIn(0, 5),
    )

    fun encode(): ByteArray = SpV2StaticConfigCodec.encode(this)

    companion object {
        const val BIT_HPF: Int = 0x01
        const val BIT_THERMAL: Int = 0x02
        const val BIT_EXCURSION: Int = 0x04
        const val BIT_ACM: Int = 0x08
    }
}

object SpV2StaticConfigCodec {
    private const val MIN_BYTES = 20

    fun decode(bytes: ByteArray): SpV2StaticConfig {
        require(bytes.size >= MIN_BYTES) {
            "SP V2 static cfg (0x10261) requires >= $MIN_BYTES B, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.getInt(0)
        val features = buf.getInt(4)
        val numHpfStages = buf.getInt(16).coerceIn(0, 5)
        return SpV2StaticConfig(
            version = version,
            featuresBitmask = features,
            numHpfStages = numHpfStages,
            rawBytesHex = AcdbChannelMask.bytesToHex(bytes),
        )
    }

    fun encode(config: SpV2StaticConfig): ByteArray {
        val raw = AcdbChannelMask.hexToBytes(config.rawBytesHex)
        require(raw.size >= MIN_BYTES) { "SP V2 static cfg raw bytes too short: ${raw.size}" }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0, config.version)
        buf.putInt(4, config.featuresBitmask)
        buf.putInt(16, config.numHpfStages.coerceIn(0, 5))
        return raw
    }
}

// ============================================================================
// 2. High-Pass Filter Bank (`PID 0x00010263`, 124 B)
// ============================================================================

@Serializable
data class SpV2HpfStage(
    val b0: Int,
    val b1: Int,
    val b2: Int,
    val a1: Int,
    val a2: Int,
    val numShift: Int,
    val denShift: Int,
) {
    val isAllZero: Boolean
        get() = b0 == 0 && b1 == 0 && b2 == 0 && a1 == 0 && a2 == 0

    val numScale: Double
        get() = (1L shl (31 - numShift.coerceIn(0, 30))).toDouble()

    val denScale: Double
        get() = (1L shl (31 - denShift.coerceIn(0, 30))).toDouble()

    val b0Norm: Double get() = b0.toDouble() / numScale
    val b1Norm: Double get() = b1.toDouble() / numScale
    val b2Norm: Double get() = b2.toDouble() / numScale
    val a1Norm: Double get() = a1.toDouble() / denScale
    val a2Norm: Double get() = a2.toDouble() / denScale

    val isUnityBypass: Boolean
        get() = !isAllZero &&
            abs(b0Norm - 1.0) < 1e-4 &&
            abs(b1Norm) < 1e-4 &&
            abs(b2Norm) < 1e-4 &&
            abs(a1Norm) < 1e-4 &&
            abs(a2Norm) < 1e-4

    /** Evaluates `|H(e^(j 2 pi f / fs))|` linear magnitude for this stage. */
    fun magnitudeAt(freqHz: Double, sampleRateHz: Int): Double {
        if (isAllZero) return 1.0
        val w = 2.0 * PI * freqHz / sampleRateHz.coerceAtLeast(8_000).toDouble()
        val cos1 = cos(w)
        val sin1 = sin(w)
        val cos2 = cos(2.0 * w)
        val sin2 = sin(2.0 * w)
        val nr = b0Norm + b1Norm * cos1 + b2Norm * cos2
        val ni = -(b1Norm * sin1 + b2Norm * sin2)
        val dr = 1.0 + a1Norm * cos1 + a2Norm * cos2
        val di = -(a1Norm * sin1 + a2Norm * sin2)
        val den = hypot(dr, di)
        if (den < 1e-12) return 1.0
        return hypot(nr, ni) / den
    }

    companion object {
        private const val Q30_ONE_INT: Int = 1 shl 30
        private const val Q30_SCALE: Double = 1073741824.0

        val ZERO_UNUSED: SpV2HpfStage = SpV2HpfStage(0, 0, 0, 0, 0, 0, 0)

        val UNITY_BYPASS_Q30: SpV2HpfStage = SpV2HpfStage(
            b0 = Q30_ONE_INT,
            b1 = 0,
            b2 = 0,
            a1 = 0,
            a2 = 0,
            numShift = 1,
            denShift = 1,
        )

        /** Synthesizes one 2nd-order RBJ High-Pass biquad in Q30 (`numShift=1, denShift=1`). */
        fun butterworthSectionQ30(cutoffHz: Double, q: Double, sampleRateHz: Int): SpV2HpfStage {
            val fs = sampleRateHz.coerceAtLeast(8_000).toDouble()
            val fc = cutoffHz.coerceIn(10.0, fs * 0.42)
            val w0 = 2.0 * PI * fc / fs
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q.coerceAtLeast(0.1))
            val a0 = 1.0 + alpha
            val b0 = ((1.0 + cosW0) * 0.5) / a0
            val b1 = -(1.0 + cosW0) / a0
            val b2 = ((1.0 + cosW0) * 0.5) / a0
            val a1 = (-2.0 * cosW0) / a0
            val a2 = (1.0 - alpha) / a0

            fun toQ30(v: Double): Int =
                (v * Q30_SCALE).coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).roundToInt()

            return SpV2HpfStage(
                b0 = toQ30(b0),
                b1 = toQ30(b1),
                b2 = toQ30(b2),
                a1 = toQ30(a1),
                a2 = toQ30(a2),
                numShift = 1,
                denShift = 1,
            )
        }
    }
}

@Serializable
data class SpV2HpfConfig(
    val version: Int,
    val stages: List<SpV2HpfStage>,
) {
    val activeSlotCount: Int
        get() = stages.count { !it.isAllZero }

    /** Evaluates cascaded HPF magnitude response in dB at [freqHz]. */
    fun magnitudeDbAt(freqHz: Double, sampleRateHz: Int): Double {
        var mag = 1.0
        for (st in stages) {
            if (!st.isAllZero) {
                mag *= st.magnitudeAt(freqHz, sampleRateHz)
            }
        }
        return if (mag <= 1e-9) -180.0 else 20.0 * log10(mag)
    }

    /** Estimates the -3 dB high-pass corner frequency in Hz (or `null` if flat/bypass). */
    fun estimateCutoffHz(sampleRateHz: Int): Double? {
        val refDb = magnitudeDbAt(2_000.0, sampleRateHz)
        val at20Hz = magnitudeDbAt(20.0, sampleRateHz)
        if (at20Hz > refDb - 1.5) return null
        val target = refDb - 3.0103
        // Log-sweep 10..2000 Hz to bracket crossing, then binary refine
        var lo = 10.0
        var hi = 2_000.0
        if (magnitudeDbAt(lo, sampleRateHz) >= target) return lo
        if (magnitudeDbAt(hi, sampleRateHz) <= target) return hi
        repeat(28) {
            val mid = sqrt(lo * hi)
            if (magnitudeDbAt(mid, sampleRateHz) < target) {
                lo = mid
            } else {
                hi = mid
            }
        }
        return sqrt(lo * hi)
    }

    /** Estimates order (`0` = bypass, `2` = 12 dB/oct, `4` = 24 dB/oct). */
    fun estimateOrder(sampleRateHz: Int): Int {
        val fc = estimateCutoffHz(sampleRateHz) ?: return 0
        val f1 = (fc * 0.5).coerceAtLeast(10.0)
        val f2 = (fc * 0.25).coerceAtLeast(5.0)
        val slopeDbPerOct = (magnitudeDbAt(f1, sampleRateHz) - magnitudeDbAt(f2, sampleRateHz)) /
            (ln(f1 / f2) / ln(2.0)).coerceAtLeast(0.1)
        return when {
            slopeDbPerOct < 4.0 -> 0
            slopeDbPerOct < 16.5 -> 2
            else -> 4
        }
    }

    /**
     * Rebuilds the HPF stages as a Butterworth HPF (`order = 0` bypass, `2` = 12 dB/oct, `4` = 24 dB/oct)
     * tuned accurately for [sampleRateHz].
     */
    fun withButterworthHpf(
        cutoffHz: Double,
        order: Int,
        sampleRateHz: Int,
        minActiveSlots: Int = 2,
    ): SpV2HpfConfig {
        val slots = maxOf(minActiveSlots, activeSlotCount, if (order >= 4) 2 else 1).coerceIn(1, MAX_STAGES)
        val next = MutableList(MAX_STAGES) { idx ->
            if (idx < slots) SpV2HpfStage.UNITY_BYPASS_Q30 else SpV2HpfStage.ZERO_UNUSED
        }
        when {
            order <= 0 -> {
                // All active slots stay UNITY_BYPASS_Q30
            }
            order <= 2 -> {
                next[0] = SpV2HpfStage.butterworthSectionQ30(cutoffHz, Q_BUTTERWORTH_2ND, sampleRateHz)
            }
            else -> {
                next[0] = SpV2HpfStage.butterworthSectionQ30(cutoffHz, Q_BUTTERWORTH_4TH_S1, sampleRateHz)
                next[1] = SpV2HpfStage.butterworthSectionQ30(cutoffHz, Q_BUTTERWORTH_4TH_S2, sampleRateHz)
            }
        }
        return copy(stages = next)
    }

    fun encode(): ByteArray = SpV2HpfConfigCodec.encode(this)

    companion object {
        const val MAX_STAGES: Int = 5
        const val BYTE_SIZE: Int = 124
        private val Q_BUTTERWORTH_2ND: Double = 1.0 / sqrt(2.0)
        private val Q_BUTTERWORTH_4TH_S1: Double = 1.0 / (2.0 * cos(PI / 8.0))
        private val Q_BUTTERWORTH_4TH_S2: Double = 1.0 / (2.0 * cos(3.0 * PI / 8.0))
    }
}

object SpV2HpfConfigCodec {
    fun decode(bytes: ByteArray): SpV2HpfConfig {
        require(bytes.size == SpV2HpfConfig.BYTE_SIZE) {
            "SP V2 HPF cfg (0x10263) requires ${SpV2HpfConfig.BYTE_SIZE} B, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.getInt(0)
        val stages = List(SpV2HpfConfig.MAX_STAGES) { i ->
            val bOff = 4 + i * 12
            val aOff = 64 + i * 8
            val nsOff = 104 + i * 2
            val dsOff = 114 + i * 2
            SpV2HpfStage(
                b0 = buf.getInt(bOff),
                b1 = buf.getInt(bOff + 4),
                b2 = buf.getInt(bOff + 8),
                a1 = buf.getInt(aOff),
                a2 = buf.getInt(aOff + 4),
                numShift = buf.getShort(nsOff).toUShort().toInt(),
                denShift = buf.getShort(dsOff).toUShort().toInt(),
            )
        }
        return SpV2HpfConfig(version = version, stages = stages)
    }

    fun encode(config: SpV2HpfConfig): ByteArray {
        require(config.stages.size == SpV2HpfConfig.MAX_STAGES) {
            "SP V2 HPF cfg requires ${SpV2HpfConfig.MAX_STAGES} stages, got ${config.stages.size}"
        }
        val buf = ByteBuffer.allocate(SpV2HpfConfig.BYTE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0, config.version)
        for (i in 0 until SpV2HpfConfig.MAX_STAGES) {
            val st = config.stages[i]
            val bOff = 4 + i * 12
            val aOff = 64 + i * 8
            val nsOff = 104 + i * 2
            val dsOff = 114 + i * 2
            buf.putInt(bOff, st.b0)
            buf.putInt(bOff + 4, st.b1)
            buf.putInt(bOff + 8, st.b2)
            buf.putInt(aOff, st.a1)
            buf.putInt(aOff + 4, st.a2)
            buf.putShort(nsOff, st.numShift.toShort())
            buf.putShort(dsOff, st.denShift.toShort())
        }
        return buf.array()
    }
}

// ============================================================================
// 3. Excursion Model (`PID 0x00010264`, 940 B = 0x3AC)
// ============================================================================

@Serializable
data class SpV2ExcursionConfig(
    val version: Int,
    val exGainLimitQ31Ch0: Int,
    val exGainLimitQ31Ch1: Int,
    val xmaxQ28Ch0: Int,
    val xmaxQ28Ch1: Int,
    val numTapsCh0: Int,
    val numTapsCh1: Int,
    val firTapsCh0: List<Int>,
    val firTapsCh1: List<Int>,
    val rawBytesHex: String,
) {
    val xmaxMm: Double
        get() = xmaxQ28Ch0.toDouble() / Q28_ONE

    val exGainLimitDb: Double
        get() = if (exGainLimitQ31Ch0 <= 0) -96.0 else 20.0 * log10(exGainLimitQ31Ch0.toDouble() / Q31_MAX)

    fun withXmaxMm(mm: Double): SpV2ExcursionConfig {
        val clamped = mm.coerceIn(0.05, 5.0)
        val q28 = (clamped * Q28_ONE).coerceIn(1.0, Int.MAX_VALUE.toDouble()).roundToInt()
        return copy(xmaxQ28Ch0 = q28, xmaxQ28Ch1 = q28)
    }

    fun withExcursionGainLimitDb(db: Double): SpV2ExcursionConfig {
        val linear = 10.0.pow(db.coerceIn(-24.0, 0.0) / 20.0)
        val q31 = (linear * Q31_MAX).coerceIn(1.0, Int.MAX_VALUE.toDouble()).roundToInt()
        return copy(exGainLimitQ31Ch0 = q31, exGainLimitQ31Ch1 = q31)
    }

    /**
     * Scales the 48-tap excursion FIR impulse response `h_x(n)` by [scaleDb] (`-18..+18 dB`) with
     * 32-bit signed saturation. Negative dB lowers predicted displacement (raising excursion headroom)
     * while preserving resonance frequency shaping and feedback loop stability.
     */
    fun withModelScaleDb(scaleDb: Double): SpV2ExcursionConfig {
        if (abs(scaleDb) < 1e-4) return this
        val factor = 10.0.pow(scaleDb.coerceIn(-24.0, 24.0) / 20.0)
        fun scaleTaps(taps: List<Int>): List<Int> = taps.map { t ->
            (t.toDouble() * factor)
                .coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble())
                .roundToInt()
        }
        return copy(
            firTapsCh0 = scaleTaps(firTapsCh0),
            firTapsCh1 = scaleTaps(firTapsCh1),
        )
    }

    /**
     * Evaluates normalized DTFT magnitude spectrum (peak = `0.0 dB`) of Ch0 `h_x(n)` at [freqsHz]
     * assuming FIR rate [firSampleRateHz] (default `16_000 Hz` = `48 kHz / 3` decimation).
     * Returns `(normalizedDbPerFreq, estimatedPeakResonanceHz)`.
     *
     * Peak frequency `f₀` is refined via fine 2 Hz sweep + parabolic interpolation so it never snaps
     * to coarse log-chart grid bins (e.g. `750.6 Hz` on a 96-point grid).
     */
    fun evaluateResonanceSpectrumDb(
        freqsHz: List<Double>,
        firSampleRateHz: Double = DEFAULT_FIR_SAMPLE_RATE_HZ,
    ): Pair<List<Double>, Double?> {
        if (firTapsCh0.isEmpty() || freqsHz.isEmpty()) return emptyList<Double>() to null
        fun dtftMag(freqHz: Double): Double {
            val w = 2.0 * PI * freqHz / firSampleRateHz
            var re = 0.0
            var im = 0.0
            for (n in firTapsCh0.indices) {
                val h = firTapsCh0[n].toDouble()
                val angle = w * n
                re += h * cos(angle)
                im -= h * sin(angle)
            }
            return hypot(re, im)
        }

        val mags = DoubleArray(freqsHz.size)
        var maxMag = 0.0
        var coarsePeakHz: Double? = null
        for (i in freqsHz.indices) {
            val m = dtftMag(freqsHz[i])
            mags[i] = m
            if (m > maxMag && freqsHz[i] in 80.0..4_000.0) {
                maxMag = m
                coarsePeakHz = freqsHz[i]
            }
        }
        if (maxMag <= 1e-9) return List(freqsHz.size) { -60.0 } to null

        // Refine peak frequency with fine sweep + 3-point parabolic interpolation (~1 Hz precision)
        val refinedPeakHz = coarsePeakHz?.let { seedHz ->
            val lo = (seedHz * 0.85).coerceAtLeast(80.0)
            val hi = (seedHz * 1.15).coerceAtMost(4_000.0)
            val step = ((hi - lo) / 64.0).coerceAtLeast(1.0)
            var bestF = seedHz
            var bestM = maxMag
            var f = lo
            while (f <= hi) {
                val m = dtftMag(f)
                if (m > bestM) {
                    bestM = m
                    bestF = f
                }
                f += step
            }
            val mLeft = dtftMag((bestF - step).coerceAtLeast(80.0))
            val mRight = dtftMag((bestF + step).coerceAtMost(4_000.0))
            val denom = mLeft - 2.0 * bestM + mRight
            if (abs(denom) > 1e-12) {
                val delta = (0.5 * (mLeft - mRight) / denom).coerceIn(-0.5, 0.5)
                (bestF + delta * step).coerceIn(80.0, 4_000.0)
            } else {
                bestF
            }
        }

        val normPeak = refinedPeakHz?.let { max(maxMag, dtftMag(it)) } ?: maxMag
        val dbList = mags.map { m ->
            if (m <= 1e-9) -60.0 else (20.0 * log10(m / normPeak)).coerceAtLeast(-60.0)
        }
        return dbList to refinedPeakHz
    }

    fun encode(): ByteArray = SpV2ExcursionConfigCodec.encode(this)

    companion object {
        const val BYTE_SIZE: Int = 940 // 0x3AC
        const val CH0_BASE: Int = 0x0C
        const val CH1_BASE: Int = 0x1DC
        const val MAX_FIR_TAPS: Int = 48
        const val DEFAULT_FIR_SAMPLE_RATE_HZ: Double = 16_000.0
        private const val Q28_ONE: Double = 268435456.0 // 2^28
        private const val Q31_MAX: Double = 2147483647.0 // 2^31 - 1
    }
}

object SpV2ExcursionConfigCodec {
    fun decode(bytes: ByteArray): SpV2ExcursionConfig {
        require(bytes.size >= SpV2ExcursionConfig.BYTE_SIZE) {
            "SP V2 excursion cfg (0x10264) requires >= ${SpV2ExcursionConfig.BYTE_SIZE} B, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.getInt(0)
        val exGainCh0 = buf.getInt(4)
        val exGainCh1 = buf.getInt(8)
        val xmaxCh0 = buf.getInt(SpV2ExcursionConfig.CH0_BASE)
        val xmaxCh1 = buf.getInt(SpV2ExcursionConfig.CH1_BASE)
        val n0 = buf.getShort(SpV2ExcursionConfig.CH0_BASE + 0x0C).toUShort().toInt()
            .coerceIn(0, SpV2ExcursionConfig.MAX_FIR_TAPS)
        val n1 = buf.getShort(SpV2ExcursionConfig.CH1_BASE + 0x0C).toUShort().toInt()
            .coerceIn(0, SpV2ExcursionConfig.MAX_FIR_TAPS)
        val taps0 = List(n0) { idx -> buf.getInt(SpV2ExcursionConfig.CH0_BASE + 0x10 + idx * 4) }
        val taps1 = List(n1) { idx -> buf.getInt(SpV2ExcursionConfig.CH1_BASE + 0x10 + idx * 4) }
        return SpV2ExcursionConfig(
            version = version,
            exGainLimitQ31Ch0 = exGainCh0,
            exGainLimitQ31Ch1 = exGainCh1,
            xmaxQ28Ch0 = xmaxCh0,
            xmaxQ28Ch1 = xmaxCh1,
            numTapsCh0 = n0,
            numTapsCh1 = n1,
            firTapsCh0 = taps0,
            firTapsCh1 = taps1,
            rawBytesHex = AcdbChannelMask.bytesToHex(bytes),
        )
    }

    fun encode(config: SpV2ExcursionConfig): ByteArray {
        val raw = AcdbChannelMask.hexToBytes(config.rawBytesHex)
        require(raw.size >= SpV2ExcursionConfig.BYTE_SIZE) {
            "SP V2 excursion cfg raw bytes too short: ${raw.size}"
        }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0, config.version)
        buf.putInt(4, config.exGainLimitQ31Ch0)
        buf.putInt(8, config.exGainLimitQ31Ch1)
        buf.putInt(SpV2ExcursionConfig.CH0_BASE, config.xmaxQ28Ch0)
        buf.putInt(SpV2ExcursionConfig.CH1_BASE, config.xmaxQ28Ch1)
        for (i in config.firTapsCh0.indices.take(SpV2ExcursionConfig.MAX_FIR_TAPS)) {
            buf.putInt(SpV2ExcursionConfig.CH0_BASE + 0x10 + i * 4, config.firTapsCh0[i])
        }
        for (i in config.firTapsCh1.indices.take(SpV2ExcursionConfig.MAX_FIR_TAPS)) {
            buf.putInt(SpV2ExcursionConfig.CH1_BASE + 0x10 + i * 4, config.firTapsCh1[i])
        }
        return raw
    }
}

// ============================================================================
// 4. Thermal Model & Thresholds (`PID 0x00010265`, 120 B)
// ============================================================================

@Serializable
data class SpV2ThermalConfig(
    val version: Int,
    val numChannels: Int,
    val t0NominalQ6: Int,
    val tMinQ6: Int,
    val tMaxHardCapQ6: Int,
    val tMaxCh0Q6: Int,
    val tMaxCh1Q6: Int,
    val rawBytesHex: String,
) {
    val tMaxCelsius: Double get() = tMaxCh0Q6.toDouble() / Q6_ONE
    val tMaxHardCapCelsius: Double get() = tMaxHardCapQ6.toDouble() / Q6_ONE

    fun withTmaxCelsius(celsius: Double): SpV2ThermalConfig {
        val clamped = celsius.coerceIn(40.0, 260.0)
        val q6 = (clamped * Q6_ONE).roundToInt()
        val nextHardCap = if (clamped > tMaxHardCapCelsius) {
            (min(300.0, clamped + 20.0) * Q6_ONE).roundToInt()
        } else {
            tMaxHardCapQ6
        }
        return copy(
            tMaxCh0Q6 = q6,
            tMaxCh1Q6 = q6,
            tMaxHardCapQ6 = nextHardCap,
        )
    }

    fun encode(): ByteArray = SpV2ThermalConfigCodec.encode(this)

    companion object {
        const val BYTE_SIZE: Int = 120
        const val OFF_TMAX_HARD_CAP: Int = 16
        const val OFF_TMAX_CH0: Int = 76 // 0x4C
        const val OFF_TMAX_CH1: Int = 108 // 0x6C
        private const val Q6_ONE: Double = 64.0
    }
}

object SpV2ThermalConfigCodec {
    fun decode(bytes: ByteArray): SpV2ThermalConfig {
        require(bytes.size >= SpV2ThermalConfig.BYTE_SIZE) {
            "SP V2 thermal cfg (0x10265) requires >= ${SpV2ThermalConfig.BYTE_SIZE} B, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return SpV2ThermalConfig(
            version = buf.getInt(0),
            numChannels = buf.getInt(4),
            t0NominalQ6 = buf.getInt(8),
            tMinQ6 = buf.getInt(12),
            tMaxHardCapQ6 = buf.getInt(SpV2ThermalConfig.OFF_TMAX_HARD_CAP),
            tMaxCh0Q6 = buf.getInt(SpV2ThermalConfig.OFF_TMAX_CH0),
            tMaxCh1Q6 = buf.getInt(SpV2ThermalConfig.OFF_TMAX_CH1),
            rawBytesHex = AcdbChannelMask.bytesToHex(bytes),
        )
    }

    fun encode(config: SpV2ThermalConfig): ByteArray {
        val raw = AcdbChannelMask.hexToBytes(config.rawBytesHex)
        require(raw.size >= SpV2ThermalConfig.BYTE_SIZE) {
            "SP V2 thermal cfg raw bytes too short: ${raw.size}"
        }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(SpV2ThermalConfig.OFF_TMAX_HARD_CAP, config.tMaxHardCapQ6)
        buf.putInt(SpV2ThermalConfig.OFF_TMAX_CH0, config.tMaxCh0Q6)
        buf.putInt(SpV2ThermalConfig.OFF_TMAX_CH1, config.tMaxCh1Q6)
        return raw
    }
}

// ============================================================================
// 5. ACM / Thermal Margin (`PID 0x00010266`, 40 B)
// ============================================================================

@Serializable
data class SpV2AcmConfig(
    val version: Int,
    val tMarginQ6: Int,
    val rawBytesHex: String,
) {
    val tMarginCelsius: Double get() = tMarginQ6.toDouble() / Q6_ONE

    fun withTmarginCelsius(celsius: Double): SpV2AcmConfig {
        val clamped = celsius.coerceIn(0.0, 60.0)
        return copy(tMarginQ6 = (clamped * Q6_ONE).roundToInt())
    }

    fun encode(): ByteArray = SpV2AcmConfigCodec.encode(this)

    companion object {
        const val BYTE_SIZE: Int = 40
        const val OFF_TMARGIN: Int = 36 // 0x24
        private const val Q6_ONE: Double = 64.0
    }
}

object SpV2AcmConfigCodec {
    fun decode(bytes: ByteArray): SpV2AcmConfig {
        require(bytes.size >= SpV2AcmConfig.BYTE_SIZE) {
            "SP V2 ACM cfg (0x10266) requires >= ${SpV2AcmConfig.BYTE_SIZE} B, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return SpV2AcmConfig(
            version = buf.getInt(0),
            tMarginQ6 = buf.getInt(SpV2AcmConfig.OFF_TMARGIN),
            rawBytesHex = AcdbChannelMask.bytesToHex(bytes),
        )
    }

    fun encode(config: SpV2AcmConfig): ByteArray {
        val raw = AcdbChannelMask.hexToBytes(config.rawBytesHex)
        require(raw.size >= SpV2AcmConfig.BYTE_SIZE) {
            "SP V2 ACM cfg raw bytes too short: ${raw.size}"
        }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(SpV2AcmConfig.OFF_TMARGIN, config.tMarginQ6)
        return raw
    }
}

// ============================================================================
// 6. AudioReach SPF Speaker Protection Static Config (`0x080011E8` V4/V5, `0x08001B3C` V7, 68 B)
// ============================================================================

@Serializable
data class AudioReachSpStaticConfig(
    val samplingRateHz: Int,
    val bitsPerSample: Int,
    val numSpeakers: Int,
    val featuresBitmask: Int,
    val numNotchFilterStages: Int,
    val rxStaticGainQ27: Int,
    val isV7: Boolean,
    val rawBytesHex: String,
) {
    val hpfEnabled: Boolean get() = (featuresBitmask and BIT_HPF) != 0
    val thermalEnabled: Boolean get() = (featuresBitmask and BIT_THERMAL) != 0
    val excursionEnabled: Boolean get() = (featuresBitmask and BIT_EXCURSION) != 0
    val dcExcursionEnabled: Boolean get() = (featuresBitmask and BIT_DC_EXCURSION) != 0
    val dcFeedbackEnabled: Boolean get() = (featuresBitmask and BIT_DC_FEEDBACK) != 0
    val linearizationEnabled: Boolean get() = (featuresBitmask and BIT_LINEARIZATION) != 0

    val rxStaticGainDb: Double
        get() = if (rxStaticGainQ27 <= 0) -96.0 else 20.0 * log10(rxStaticGainQ27.toDouble() / Q27_ONE)

    fun withFeatures(
        hpf: Boolean? = null,
        thermal: Boolean? = null,
        excursion: Boolean? = null,
        dcExcursion: Boolean? = null,
        dcFeedback: Boolean? = null,
        linearization: Boolean? = null,
    ): AudioReachSpStaticConfig {
        var mask = featuresBitmask
        if (hpf != null) mask = if (hpf) (mask or BIT_HPF) else (mask and BIT_HPF.inv())
        if (thermal != null) mask = if (thermal) (mask or BIT_THERMAL) else (mask and BIT_THERMAL.inv())
        if (excursion != null) mask = if (excursion) (mask or BIT_EXCURSION) else (mask and BIT_EXCURSION.inv())
        if (dcExcursion != null) mask = if (dcExcursion) (mask or BIT_DC_EXCURSION) else (mask and BIT_DC_EXCURSION.inv())
        if (dcFeedback != null) mask = if (dcFeedback) (mask or BIT_DC_FEEDBACK) else (mask and BIT_DC_FEEDBACK.inv())
        if (linearization != null && isV7) {
            mask = if (linearization) (mask or BIT_LINEARIZATION) else (mask and BIT_LINEARIZATION.inv())
        }
        return copy(featuresBitmask = mask)
    }

    fun withNumNotchFilterStages(stages: Int): AudioReachSpStaticConfig = copy(
        numNotchFilterStages = stages.coerceIn(0, SpV2HpfConfig.MAX_STAGES),
    )

    fun withRxStaticGainDb(db: Double): AudioReachSpStaticConfig {
        val linear = 10.0.pow(db.coerceIn(-24.0, 12.0) / 20.0)
        val q27 = (linear * Q27_ONE).coerceIn(1.0, Int.MAX_VALUE.toDouble()).roundToInt()
        return copy(rxStaticGainQ27 = q27)
    }

    fun encode(): ByteArray = AudioReachSpStaticConfigCodec.encode(this)

    companion object {
        const val MIN_BYTES: Int = 52
        const val BIT_HPF: Int = 0x01
        const val BIT_THERMAL: Int = 0x02
        const val BIT_EXCURSION: Int = 0x04
        const val BIT_DC_EXCURSION: Int = 0x08
        const val BIT_DC_FEEDBACK: Int = 0x10
        const val BIT_LINEARIZATION: Int = 0x20
        private const val Q27_ONE: Double = 134217728.0 // 2^27
    }
}

object AudioReachSpStaticConfigCodec {
    fun decode(bytes: ByteArray, isV7: Boolean = false): AudioReachSpStaticConfig {
        require(bytes.size >= AudioReachSpStaticConfig.MIN_BYTES) {
            "AudioReach SP static cfg requires >= ${AudioReachSpStaticConfig.MIN_BYTES} B, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return AudioReachSpStaticConfig(
            samplingRateHz = buf.getInt(0).coerceIn(8_000, 384_000),
            bitsPerSample = buf.getInt(4),
            numSpeakers = buf.getInt(8).coerceIn(1, 8),
            featuresBitmask = buf.getInt(16),
            numNotchFilterStages = buf.getInt(28).coerceIn(0, SpV2HpfConfig.MAX_STAGES),
            rxStaticGainQ27 = buf.getInt(48),
            isV7 = isV7,
            rawBytesHex = AcdbChannelMask.bytesToHex(bytes),
        )
    }

    fun encode(config: AudioReachSpStaticConfig): ByteArray {
        val raw = AcdbChannelMask.hexToBytes(config.rawBytesHex)
        require(raw.size >= AudioReachSpStaticConfig.MIN_BYTES) {
            "AudioReach SP static cfg raw bytes too short: ${raw.size}"
        }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(16, config.featuresBitmask)
        buf.putInt(28, config.numNotchFilterStages.coerceIn(0, SpV2HpfConfig.MAX_STAGES))
        buf.putInt(48, config.rxStaticGainQ27)
        return raw
    }
}

// ============================================================================
// 7. AudioReach SPF Speaker Protection Dynamic Config
//    - V4 (`0x080011EC`): 284 B header + SoA tail (`num_ch` channels)
//    - V5 (`0x08001532`): 284 B header + AoS tail (`40 B th + 312 B ex` per ch)
//    - V7 (`0x08001B43`): 292 B header + AoS tail (`40 B th + 1856 B ex` per ch)
// ============================================================================

@Serializable
enum class AudioReachSpLayout {
    V4_SOA,
    V5_AOS,
    V7_AOS,
}

@Serializable
data class AudioReachSpChannelModel(
    val tempTargetQ6: Int,
    val maxExcursionMmQ27: Int,
    val maxPowerWQ27: Int,
    val excModelTuningFactorQ27: Int,
    val reOhmQ24: Int,
    val blQ24: Int,
    val mmsGramQ24: Int,
    val qmsQ24: Int,
    val fresHzQ20: Int,
) {
    val tempTargetCelsius: Double get() = tempTargetQ6.toDouble() / Q6_ONE
    val xmaxMm: Double get() = maxExcursionMmQ27.toDouble() / Q27_ONE
    val maxPowerWatts: Double get() = maxPowerWQ27.toDouble() / Q27_ONE
    val excModelScaleLinear: Double get() = excModelTuningFactorQ27.toDouble() / Q27_ONE
    val reOhm: Double get() = reOhmQ24.toDouble() / Q24_ONE
    val blTm: Double get() = blQ24.toDouble() / Q24_ONE
    val mmsGram: Double get() = mmsGramQ24.toDouble() / Q24_ONE
    val qms: Double get() = qmsQ24.toDouble() / Q24_ONE
    val fresHz: Double get() = fresHzQ20.toDouble() / Q20_ONE

    /** Computes effective total Q factor (`Qts` from Thiele-Small `Re, Bl, Mms, Qms`, falling back to `Qms`). */
    val effectiveQts: Double
        get() {
            val qm = qms.coerceIn(0.4, 20.0)
            val f0 = fresHz
            val re = reOhm
            val bl = blTm
            val mmsKg = mmsGram * 1e-3
            if (f0 > 20.0 && re > 0.5 && bl > 0.05 && mmsKg > 1e-6) {
                val qes = (2.0 * PI * f0 * mmsKg * re) / (bl * bl)
                if (qes > 0.2 && qes.isFinite()) {
                    val qts = 1.0 / ((1.0 / qm) + (1.0 / qes))
                    if (qts.isFinite() && qts in 0.25..15.0) return qts
                }
            }
            return qm
        }

    companion object {
        const val Q6_ONE: Double = 64.0
        const val Q20_ONE: Double = 1048576.0
        const val Q24_ONE: Double = 16777216.0
        const val Q27_ONE: Double = 134217728.0
    }
}

@Serializable
data class AudioReachSpDynamicConfig(
    val layout: AudioReachSpLayout,
    val hpfConfig: SpV2HpfConfig,
    val linkAllChannelsGain: Boolean,
    val tempControlMethod: Int,
    val tempMaxQ6: Int,
    val maxAttenuationDbQ7: Int,
    val linkAllChannelsExGain: Boolean,
    val dynProcType: Int,
    val lfsnType: Int,
    val excCtrlMinGainQ27: Int,
    val powLimEnableFlag: Int,
    val numChannels: Int,
    val channels: List<AudioReachSpChannelModel>,
    val rawBytesHex: String,
) {
    val primaryChannel: AudioReachSpChannelModel? get() = channels.firstOrNull()

    val tempMaxHardCapCelsius: Double get() = tempMaxQ6.toDouble() / AudioReachSpChannelModel.Q6_ONE

    val tempTargetCelsius: Double
        get() = primaryChannel?.tempTargetCelsius ?: tempMaxHardCapCelsius

    val xmaxMm: Double?
        get() = primaryChannel?.xmaxMm?.takeIf { it > 0.0 }

    val maxPowerWatts: Double?
        get() = primaryChannel?.maxPowerWatts?.takeIf { it > 0.0 }

    val excMinGainDb: Double
        get() = if (excCtrlMinGainQ27 <= 0) -96.0 else 20.0 * log10(excCtrlMinGainQ27.toDouble() / AudioReachSpChannelModel.Q27_ONE)

    val fresHz: Double?
        get() = primaryChannel?.fresHz?.takeIf { it in 50.0..4_000.0 }

    val supportsTuningFactor: Boolean
        get() = layout != AudioReachSpLayout.V4_SOA

    fun withHpfConfig(nextHpf: SpV2HpfConfig): AudioReachSpDynamicConfig = copy(hpfConfig = nextHpf)

    fun withXmaxMm(mm: Double): AudioReachSpDynamicConfig {
        val clamped = mm.coerceIn(0.05, 5.0)
        val q27 = (clamped * AudioReachSpChannelModel.Q27_ONE)
            .coerceIn(1.0, Int.MAX_VALUE.toDouble())
            .roundToInt()
        return copy(channels = channels.map { it.copy(maxExcursionMmQ27 = q27) })
    }

    fun withModelScaleDb(scaleDb: Double): AudioReachSpDynamicConfig {
        if (!supportsTuningFactor || abs(scaleDb) < 1e-4) return this
        val factor = 10.0.pow(scaleDb.coerceIn(-24.0, 24.0) / 20.0)
        return copy(
            channels = channels.map { ch ->
                val base = if (ch.excModelTuningFactorQ27 > 0) ch.excModelTuningFactorQ27.toDouble() else AudioReachSpChannelModel.Q27_ONE
                val scaled = (base * factor)
                    .coerceIn(1.0, Int.MAX_VALUE.toDouble())
                    .roundToInt()
                ch.copy(excModelTuningFactorQ27 = scaled)
            },
        )
    }

    fun withExcursionMinGainDb(db: Double): AudioReachSpDynamicConfig {
        val linear = 10.0.pow(db.coerceIn(-36.0, 0.0) / 20.0)
        val q27 = (linear * AudioReachSpChannelModel.Q27_ONE)
            .coerceIn(1.0, Int.MAX_VALUE.toDouble())
            .roundToInt()
        return copy(excCtrlMinGainQ27 = q27)
    }

    fun withTempTargetCelsius(celsius: Double): AudioReachSpDynamicConfig {
        val clamped = celsius.coerceIn(40.0, 260.0)
        val q6 = (clamped * AudioReachSpChannelModel.Q6_ONE).roundToInt()
        val nextHardCap = if (clamped > tempMaxHardCapCelsius) {
            (min(300.0, clamped + 20.0) * AudioReachSpChannelModel.Q6_ONE).roundToInt()
        } else {
            tempMaxQ6
        }
        return copy(
            tempMaxQ6 = nextHardCap,
            channels = channels.map { it.copy(tempTargetQ6 = q6) },
        )
    }

    fun withMaxPowerWatts(watts: Double): AudioReachSpDynamicConfig {
        val clamped = watts.coerceIn(0.25, 25.0)
        val q27 = (clamped * AudioReachSpChannelModel.Q27_ONE)
            .coerceIn(1.0, Int.MAX_VALUE.toDouble())
            .roundToInt()
        return copy(channels = channels.map { it.copy(maxPowerWQ27 = q27) })
    }

    fun withPowerLimiterMode(mode: Int): AudioReachSpDynamicConfig =
        copy(powLimEnableFlag = mode.coerceIn(0, 3))

    /**
     * Evaluates normalized analytical 2nd-order mechanical displacement transfer function
     * `|X(f) / X_peak|` (peak = `0.0 dB`) from the primary speaker's Thiele-Small `(Fres, Qts)`.
     */
    fun evaluateResonanceSpectrumDb(freqsHz: List<Double>): Pair<List<Double>, Double?> {
        val ch = primaryChannel ?: return emptyList<Double>() to null
        val f0 = ch.fresHz
        if (f0 !in 50.0..4_000.0 || freqsHz.isEmpty()) return emptyList<Double>() to null
        val q = ch.effectiveQts.coerceIn(0.35, 12.0)

        fun mechMag(f: Double): Double {
            val r = f / f0
            val re = 1.0 - r * r
            val im = r / q
            return 1.0 / hypot(re, im).coerceAtLeast(1e-9)
        }

        val mags = DoubleArray(freqsHz.size) { i -> mechMag(freqsHz[i]) }
        val peakMag = max(mags.maxOrNull() ?: 1.0, mechMag(f0))
        val dbList = mags.map { m ->
            if (m <= 1e-9) -60.0 else (20.0 * log10(m / peakMag)).coerceAtLeast(-60.0)
        }
        return dbList to f0
    }

    fun encode(): ByteArray = AudioReachSpDynamicConfigCodec.encode(this)

    companion object {
        const val HPF_BYTE_SIZE: Int = 120
        const val OFF_LINK_GAIN: Int = 120
        const val OFF_TEMP_CTRL_MTHD: Int = 124
        const val OFF_TEMP_MAX_Q6: Int = 136
        const val OFF_MAX_ATTEN_Q7: Int = 148
        const val OFF_LINK_EX_GAIN: Int = 176
        const val OFF_DYN_PROC_TYPE: Int = 184
        const val OFF_LFSN_TYPE: Int = 220
        const val OFF_EXC_MIN_GAIN_Q27: Int = 260
        const val OFF_POW_LIM_FLAG: Int = 264
        const val OFF_NUM_CH_V4_V5: Int = 280
        const val OFF_NUM_CH_V7: Int = 288
        const val TH_STRUCT_BYTES: Int = 40
        const val EX_STRUCT_V5_BYTES: Int = 312
        const val EX_STRUCT_V7_BYTES: Int = 1856
    }
}

object AudioReachSpDynamicConfigCodec {
    fun decode(bytes: ByteArray, layout: AudioReachSpLayout): AudioReachSpDynamicConfig {
        val numChOff = if (layout == AudioReachSpLayout.V7_AOS) {
            AudioReachSpDynamicConfig.OFF_NUM_CH_V7
        } else {
            AudioReachSpDynamicConfig.OFF_NUM_CH_V4_V5
        }
        val headerSize = numChOff + 4
        require(bytes.size >= headerSize) {
            "AudioReach SP $layout dynamic cfg requires >= $headerSize B, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        // Decode 120-byte `sp_rx_nch_filt_param_t` at +0 (identical to SpV2HpfConfig without 4B version)
        val stages = List(SpV2HpfConfig.MAX_STAGES) { i ->
            val bOff = i * 12
            val aOff = 60 + i * 8
            val nsOff = 100 + i * 2
            val dsOff = 110 + i * 2
            SpV2HpfStage(
                b0 = buf.getInt(bOff),
                b1 = buf.getInt(bOff + 4),
                b2 = buf.getInt(bOff + 8),
                a1 = buf.getInt(aOff),
                a2 = buf.getInt(aOff + 4),
                numShift = buf.getShort(nsOff).toUShort().toInt(),
                denShift = buf.getShort(dsOff).toUShort().toInt(),
            )
        }
        val hpf = SpV2HpfConfig(version = 0, stages = stages)
        val numCh = buf.getInt(numChOff).coerceIn(0, 8)
        val channels = mutableListOf<AudioReachSpChannelModel>()

        when (layout) {
            AudioReachSpLayout.V4_SOA -> {
                val needed = headerSize + 96 * numCh
                if (numCh > 0 && bytes.size >= needed) {
                    val thBase = headerSize
                    val exBase = thBase + 40 * numCh
                    for (c in 0 until numCh) {
                        channels += AudioReachSpChannelModel(
                            tempTargetQ6 = buf.getInt(thBase + (7 * numCh + c) * 4),
                            maxExcursionMmQ27 = buf.getInt(exBase + (3 * numCh + c) * 4),
                            maxPowerWQ27 = buf.getInt(exBase + (5 * numCh + c) * 4),
                            excModelTuningFactorQ27 = AudioReachSpChannelModel.Q27_ONE.toInt(),
                            reOhmQ24 = buf.getInt(exBase + (7 * numCh + c) * 4),
                            blQ24 = buf.getInt(exBase + (8 * numCh + c) * 4),
                            mmsGramQ24 = buf.getInt(exBase + (9 * numCh + c) * 4),
                            qmsQ24 = buf.getInt(exBase + (12 * numCh + c) * 4),
                            fresHzQ20 = buf.getInt(exBase + (13 * numCh + c) * 4),
                        )
                    }
                }
            }

            AudioReachSpLayout.V5_AOS,
            AudioReachSpLayout.V7_AOS,
            -> {
                val exStride = if (layout == AudioReachSpLayout.V7_AOS) {
                    AudioReachSpDynamicConfig.EX_STRUCT_V7_BYTES
                } else {
                    AudioReachSpDynamicConfig.EX_STRUCT_V5_BYTES
                }
                val thBase = headerSize
                val exBase = thBase + AudioReachSpDynamicConfig.TH_STRUCT_BYTES * numCh
                val needed = exBase + exStride * numCh
                if (numCh > 0 && bytes.size >= needed) {
                    for (c in 0 until numCh) {
                        val thOff = thBase + c * AudioReachSpDynamicConfig.TH_STRUCT_BYTES
                        val exOff = exBase + c * exStride
                        channels += AudioReachSpChannelModel(
                            tempTargetQ6 = buf.getInt(thOff + 28),
                            maxExcursionMmQ27 = buf.getInt(exOff + 12),
                            maxPowerWQ27 = buf.getInt(exOff + 20),
                            excModelTuningFactorQ27 = buf.getInt(exOff + 28),
                            reOhmQ24 = buf.getInt(exOff + 32),
                            blQ24 = buf.getInt(exOff + 36),
                            mmsGramQ24 = buf.getInt(exOff + 40),
                            qmsQ24 = buf.getInt(exOff + 52),
                            fresHzQ20 = buf.getInt(exOff + 56),
                        )
                    }
                }
            }
        }

        return AudioReachSpDynamicConfig(
            layout = layout,
            hpfConfig = hpf,
            linkAllChannelsGain = buf.getInt(AudioReachSpDynamicConfig.OFF_LINK_GAIN) != 0,
            tempControlMethod = buf.getInt(AudioReachSpDynamicConfig.OFF_TEMP_CTRL_MTHD),
            tempMaxQ6 = buf.getInt(AudioReachSpDynamicConfig.OFF_TEMP_MAX_Q6),
            maxAttenuationDbQ7 = buf.getInt(AudioReachSpDynamicConfig.OFF_MAX_ATTEN_Q7),
            linkAllChannelsExGain = buf.getInt(AudioReachSpDynamicConfig.OFF_LINK_EX_GAIN) != 0,
            dynProcType = buf.getInt(AudioReachSpDynamicConfig.OFF_DYN_PROC_TYPE),
            lfsnType = buf.getInt(AudioReachSpDynamicConfig.OFF_LFSN_TYPE),
            excCtrlMinGainQ27 = buf.getInt(AudioReachSpDynamicConfig.OFF_EXC_MIN_GAIN_Q27),
            powLimEnableFlag = buf.getInt(AudioReachSpDynamicConfig.OFF_POW_LIM_FLAG),
            numChannels = numCh,
            channels = channels,
            rawBytesHex = AcdbChannelMask.bytesToHex(bytes),
        )
    }

    fun encode(config: AudioReachSpDynamicConfig): ByteArray {
        val raw = AcdbChannelMask.hexToBytes(config.rawBytesHex)
        val numChOff = if (config.layout == AudioReachSpLayout.V7_AOS) {
            AudioReachSpDynamicConfig.OFF_NUM_CH_V7
        } else {
            AudioReachSpDynamicConfig.OFF_NUM_CH_V4_V5
        }
        val headerSize = numChOff + 4
        require(raw.size >= headerSize) {
            "AudioReach SP ${config.layout} raw bytes too short: ${raw.size}"
        }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)

        // Write 120-byte `sp_rx_nch_filt_param_t`
        for (i in 0 until SpV2HpfConfig.MAX_STAGES) {
            val st = config.hpfConfig.stages.getOrElse(i) { SpV2HpfStage.ZERO_UNUSED }
            val bOff = i * 12
            val aOff = 60 + i * 8
            val nsOff = 100 + i * 2
            val dsOff = 110 + i * 2
            buf.putInt(bOff, st.b0)
            buf.putInt(bOff + 4, st.b1)
            buf.putInt(bOff + 8, st.b2)
            buf.putInt(aOff, st.a1)
            buf.putInt(aOff + 4, st.a2)
            buf.putShort(nsOff, st.numShift.toShort())
            buf.putShort(dsOff, st.denShift.toShort())
        }

        buf.putInt(AudioReachSpDynamicConfig.OFF_TEMP_MAX_Q6, config.tempMaxQ6)
        buf.putInt(AudioReachSpDynamicConfig.OFF_EXC_MIN_GAIN_Q27, config.excCtrlMinGainQ27)
        buf.putInt(AudioReachSpDynamicConfig.OFF_POW_LIM_FLAG, config.powLimEnableFlag)

        val numCh = config.numChannels
        if (numCh > 0 && config.channels.size == numCh) {
            when (config.layout) {
                AudioReachSpLayout.V4_SOA -> {
                    if (raw.size >= headerSize + 96 * numCh) {
                        val thBase = headerSize
                        val exBase = thBase + 40 * numCh
                        for (c in 0 until numCh) {
                            val ch = config.channels[c]
                            buf.putInt(thBase + (7 * numCh + c) * 4, ch.tempTargetQ6)
                            buf.putInt(exBase + (3 * numCh + c) * 4, ch.maxExcursionMmQ27)
                            buf.putInt(exBase + (5 * numCh + c) * 4, ch.maxPowerWQ27)
                        }
                    }
                }

                AudioReachSpLayout.V5_AOS,
                AudioReachSpLayout.V7_AOS,
                -> {
                    val exStride = if (config.layout == AudioReachSpLayout.V7_AOS) {
                        AudioReachSpDynamicConfig.EX_STRUCT_V7_BYTES
                    } else {
                        AudioReachSpDynamicConfig.EX_STRUCT_V5_BYTES
                    }
                    val thBase = headerSize
                    val exBase = thBase + AudioReachSpDynamicConfig.TH_STRUCT_BYTES * numCh
                    if (raw.size >= exBase + exStride * numCh) {
                        for (c in 0 until numCh) {
                            val ch = config.channels[c]
                            val thOff = thBase + c * AudioReachSpDynamicConfig.TH_STRUCT_BYTES
                            val exOff = exBase + c * exStride
                            buf.putInt(thOff + 28, ch.tempTargetQ6)
                            buf.putInt(exOff + 12, ch.maxExcursionMmQ27)
                            buf.putInt(exOff + 20, ch.maxPowerWQ27)
                            buf.putInt(exOff + 28, ch.excModelTuningFactorQ27)
                        }
                    }
                }
            }
        }
        return raw
    }
}
