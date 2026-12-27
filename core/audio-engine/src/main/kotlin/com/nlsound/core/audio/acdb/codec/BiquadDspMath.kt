package com.nlsound.core.audio.acdb.codec

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Normalized digital biquad transfer function:
 *   H(z) = (b0 + b1 * z^-1 + b2 * z^-2) / (1 + a1 * z^-1 + a2 * z^-2)
 */
@Serializable
data class NormalizedBiquad(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    val isUnityBypass: Boolean
        get() = abs(b0 - 1.0) <= 1e-7 &&
            abs(b1) <= 1e-7 &&
            abs(b2) <= 1e-7 &&
            abs(a1) <= 1e-7 &&
            abs(a2) <= 1e-7

    /**
     * Raw maximum pole radius |p| of denominator `z^2 + a1*z + a2 = 0` (before pole-zero cancellation).
     */
    fun rawMaxPoleMagnitude(): Double {
        val disc = a1 * a1 - 4.0 * a2
        return if (disc >= 0.0) {
            val rootD = sqrt(disc)
            max(abs((-a1 + rootD) * 0.5), abs((-a1 - rootD) * 0.5))
        } else {
            // Complex conjugate poles: |p1| = |p2| = sqrt(a2)
            sqrt(max(0.0, a2))
        }
    }

    /**
     * Effective maximum pole radius |p| after accounting for exact pole-zero cancellation at
     * DC (`z = +1`) or Nyquist (`z = -1`) — e.g. Qualcomm Voice VCPM 1st-order DC blockers
     * encoded as `(0.993 * (1 - z^-1)^2) / ((1 - z^-1) * (1 - 0.986 * z^-1))`.
     */
    fun maxPoleMagnitude(): Double {
        val q30Eps = 4e-9
        // Pole at z = +1 cancelled by numerator zero at z = +1 -> remaining pole is p2 = a2
        if (abs(1.0 + a1 + a2) <= q30Eps && abs(b0 + b1 + b2) <= q30Eps) {
            return abs(a2)
        }
        // Pole at z = -1 cancelled by numerator zero at z = -1 -> remaining pole is p2 = -a2
        if (abs(1.0 - a1 + a2) <= q30Eps && abs(b0 - b1 + b2) <= q30Eps) {
            return abs(a2)
        }
        return rawMaxPoleMagnitude()
    }

    fun isStable(margin: Double = 1e-6): Boolean {
        if (!b0.isFinite() || !b1.isFinite() || !b2.isFinite() || !a1.isFinite() || !a2.isFinite()) {
            return false
        }
        return maxPoleMagnitude() < (1.0 - margin)
    }

    /**
     * Reflects any unstable pole `|p| >= maxRadius` inside the unit circle (`p' = maxRadius^2 / conj(p)`),
     * preserving the shape of the frequency response while guaranteeing strict causal stability.
     */
    fun stabilizeIfNeeded(maxRadius: Double = 0.99995): NormalizedBiquad {
        if (isStable(1.0 - maxRadius)) return this
        val disc = a1 * a1 - 4.0 * a2
        return if (disc < 0.0) {
            // Complex conjugate pair p = r * e^(+-j*theta), r = sqrt(a2) > maxRadius
            val r = sqrt(max(1e-12, a2))
            val scale = maxRadius / r
            copy(
                a1 = a1 * scale,
                a2 = a2 * scale * scale,
            )
        } else {
            val rootD = sqrt(disc)
            var p1 = (-a1 + rootD) * 0.5
            var p2 = (-a1 - rootD) * 0.5
            if (abs(p1) >= maxRadius) p1 = (maxRadius * maxRadius) / p1
            if (abs(p2) >= maxRadius) p2 = (maxRadius * maxRadius) / p2
            copy(
                a1 = -(p1 + p2),
                a2 = p1 * p2,
            )
        }
    }

    /** Evaluates complex frequency response `(re, im)` at `freqHz` for sampling rate `sampleRateHz`. */
    fun evaluateComplex(freqHz: Double, sampleRateHz: Int): Pair<Double, Double> {
        val fs = sampleRateHz.coerceAtLeast(1).toDouble()
        val omega = (2.0 * PI * freqHz.coerceIn(0.0, fs * 0.5)) / fs
        val c1 = cos(omega)
        val s1 = sin(omega)
        val c2 = cos(2.0 * omega)
        val s2 = sin(2.0 * omega)

        val numRe = b0 + b1 * c1 + b2 * c2
        val numIm = -(b1 * s1 + b2 * s2)
        val denRe = 1.0 + a1 * c1 + a2 * c2
        val denIm = -(a1 * s1 + a2 * s2)
        val denMagSq = denRe * denRe + denIm * denIm
        if (denMagSq <= 1e-30) return 0.0 to 0.0
        val re = (numRe * denRe + numIm * denIm) / denMagSq
        val im = (numIm * denRe - numRe * denIm) / denMagSq
        return re to im
    }

    fun magnitudeDbAt(freqHz: Double, sampleRateHz: Int): Double {
        val (re, im) = evaluateComplex(freqHz, sampleRateHz)
        return AcdbDspFixedPoint.linearToDb(sqrt(re * re + im * im))
    }

    companion object {
        val UNITY_BYPASS = NormalizedBiquad(1.0, 0.0, 0.0, 0.0, 0.0)
    }
}

/**
 * Qualcomm Hexagon DSP fixed-point biquad representation used identically across:
 * - AudioReach SPF `MSIIR` (`MID 0x07001014`, `PID 0x08001022` V1 & `PID 0x08001A8C` V2)
 * - Legacy QDSP6 `IIR_TUNING_FILTER` (`MID 0x00010C02`, `0x00010C3D`, `0x00010C41`)
 *
 * Proven Hexagon scaling law (verified to 6+ decimal places across `kalama`, `ishtar`, and `lavender`):
 * - Numerator `(b0, b1, b2)` is stored in `Q(32 - shiftFactor)`:
 *   - `shiftFactor = 1` -> `Q31` (range `[-1.0, +1.0)`, used for attenuating/cut filters)
 *   - `shiftFactor = 2` -> `Q30` (range `[-2.0, +2.0)`, standard unity/moderate filters)
 *   - `shiftFactor = 3` -> `Q29` (range `[-4.0, +4.0)`, boost filters where `|b1| >= 2.0`)
 *   - `shiftFactor = 4..6` -> `Q28..Q26` (high-boost `+12..+24 dB` filters)
 * - Denominator `(a1, a2)` is always stored in `Q30` (`1_073_741_824 = 1.0`), as any stable
 *   2nd-order filter satisfies `|a1| < 2.0` and `|a2| < 1.0`.
 */
@Serializable
data class QualcommFixedPointBiquad(
    val b0Raw: Int,
    val b1Raw: Int,
    val b2Raw: Int,
    val a1Raw: Int,
    val a2Raw: Int,
    val shiftFactor: Short = 2,
    val legacyPanFlag: UShort = 1u,
) {
    val numeratorQBits: Int
        get() = (32 - shiftFactor.toInt()).coerceIn(16, 31)

    fun toNormalized(): NormalizedBiquad {
        val scaleB = (1L shl numeratorQBits).toDouble()
        val scaleA = AcdbDspFixedPoint.Q30_ONE.toDouble()
        return NormalizedBiquad(
            b0 = b0Raw.toDouble() / scaleB,
            b1 = b1Raw.toDouble() / scaleB,
            b2 = b2Raw.toDouble() / scaleB,
            a1 = a1Raw.toDouble() / scaleA,
            a2 = a2Raw.toDouble() / scaleA,
        )
    }

    companion object {
        val UNITY_BYPASS_STAGE = QualcommFixedPointBiquad(
            b0Raw = AcdbDspFixedPoint.Q30_ONE,
            b1Raw = 0,
            b2Raw = 0,
            a1Raw = 0,
            a2Raw = 0,
            shiftFactor = 2,
            legacyPanFlag = 1u,
        )

        fun fromNormalized(
            biquad: NormalizedBiquad,
            preferredShiftFactor: Short? = null,
            legacyPanFlag: UShort = 1u,
            enforceStability: Boolean = true,
        ): QualcommFixedPointBiquad {
            val clean = if (enforceStability) biquad.stabilizeIfNeeded() else biquad
            if (clean.isUnityBypass && (preferredShiftFactor == null || preferredShiftFactor.toInt() == 2)) {
                return UNITY_BYPASS_STAGE.copy(legacyPanFlag = legacyPanFlag)
            }

            val maxAbsB = maxOf(abs(clean.b0), abs(clean.b1), abs(clean.b2))
            val chosenShift: Int = run {
                val pref = preferredShiftFactor?.toInt()
                if (pref != null && pref in 1..15) {
                    val prefScale = (1L shl (32 - pref)).toDouble()
                    if (maxAbsB * prefScale <= Int.MAX_VALUE.toDouble() - 1.0) {
                        return@run pref
                    }
                }
                // Match Qualcomm QACT precision policy: smallest shiftFactor in 1..15 that fits signed Int32
                var s = 1
                while (s < 15) {
                    val scale = (1L shl (32 - s)).toDouble()
                    if (maxAbsB * scale <= Int.MAX_VALUE.toDouble() - 2.0) break
                    s++
                }
                s
            }

            val scaleB = (1L shl (32 - chosenShift)).toDouble()
            val scaleA = AcdbDspFixedPoint.Q30_ONE.toDouble()

            fun quantizeI32(value: Double, scale: Double): Int =
                (value * scale).roundToLong()
                    .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                    .toInt()

            return QualcommFixedPointBiquad(
                b0Raw = quantizeI32(clean.b0, scaleB),
                b1Raw = quantizeI32(clean.b1, scaleB),
                b2Raw = quantizeI32(clean.b2, scaleB),
                a1Raw = quantizeI32(clean.a1, scaleA),
                a2Raw = quantizeI32(clean.a2, scaleA),
                shiftFactor = chosenShift.toShort(),
                legacyPanFlag = legacyPanFlag,
            )
        }
    }
}

@Serializable
enum class RbjFilterType {
    BYPASS,
    PEAKING,
    LOW_SHELF,
    HIGH_SHELF,
    HIGH_PASS,
    LOW_PASS,
    BAND_PASS,
    NOTCH,
    ALL_PASS,
    FIRST_ORDER_HIGH_PASS,
    FIRST_ORDER_LOW_PASS,
}

@Serializable
data class RbjFilterSpec(
    val type: RbjFilterType,
    val frequencyHz: Double,
    val gainDb: Double = 0.0,
    val q: Double = 0.7071067811865476,
)

@Serializable
data class FrequencyResponsePoint(
    val frequencyHz: Double,
    val magnitudeDb: Double,
    val phaseDeg: Double,
)

object BiquadDspMath {

    /**
     * Generates a logarithmically spaced frequency grid tailored to the actual `sampleRateHz`
     * of the target ACDB `CKV` (`8000 / 16000 / 44100 / 48000 / 96000 / 192000 Hz`).
     */
    fun generateLogFrequencyGrid(
        sampleRateHz: Int,
        pointCount: Int = 256,
        minFreqHz: Double = 20.0,
        maxFreqCapHz: Double? = null,
    ): DoubleArray {
        val fs = sampleRateHz.coerceAtLeast(1000).toDouble()
        val nyquistSafe = fs * 0.495
        val hi = (maxFreqCapHz?.let { minOf(it, nyquistSafe) } ?: nyquistSafe).coerceAtLeast(minFreqHz * 1.5)
        val lo = minFreqHz.coerceAtMost(hi * 0.5)
        val n = pointCount.coerceIn(8, 4096)
        val lnLo = ln(lo)
        val lnSpan = ln(hi) - lnLo
        return DoubleArray(n) { i ->
            exp(lnLo + (i.toDouble() / (n - 1).toDouble()) * lnSpan)
        }
    }

    /**
     * Evaluates the complex cascade frequency response H(e^{jw}) of [stages] + [pregainDb]
     * at the true sampling rate [sampleRateHz].
     */
    fun evaluateCascadeResponse(
        stages: List<NormalizedBiquad>,
        sampleRateHz: Int,
        pregainDb: Double = 0.0,
        frequenciesHz: DoubleArray = generateLogFrequencyGrid(sampleRateHz),
    ): List<FrequencyResponsePoint> {
        val pregainLin = AcdbDspFixedPoint.dbToLinear(pregainDb)
        return frequenciesHz.map { f ->
            var accRe = pregainLin
            var accIm = 0.0
            for (stage in stages) {
                if (stage.isUnityBypass) continue
                val (sRe, sIm) = stage.evaluateComplex(f, sampleRateHz)
                val nextRe = accRe * sRe - accIm * sIm
                val nextIm = accRe * sIm + accIm * sRe
                accRe = nextRe
                accIm = nextIm
            }
            val mag = sqrt(accRe * accRe + accIm * accIm)
            val magDb = AcdbDspFixedPoint.linearToDb(mag)
            val phaseDeg = atan2(accIm, accRe) * (180.0 / PI)
            FrequencyResponsePoint(
                frequencyHz = f,
                magnitudeDb = magDb,
                phaseDeg = phaseDeg,
            )
        }
    }

    /**
     * Synthesizes a guaranteed BIBO-stable (`|p| < 1`) digital biquad using
     * Robert Bristow-Johnson's Audio EQ Cookbook formulas at [sampleRateHz].
     */
    fun synthesizeRbj(spec: RbjFilterSpec, sampleRateHz: Int): NormalizedBiquad {
        if (spec.type == RbjFilterType.BYPASS) return NormalizedBiquad.UNITY_BYPASS
        if (!spec.frequencyHz.isFinite() || !spec.q.isFinite() || !spec.gainDb.isFinite()) {
            return NormalizedBiquad.UNITY_BYPASS
        }
        val fs = sampleRateHz.coerceAtLeast(1000).toDouble()
        val f0 = spec.frequencyHz.coerceIn(1.0, fs * 0.495)
        val qSafe = spec.q.coerceIn(0.05, 64.0)
        val gainSafe = spec.gainDb.coerceIn(-48.0, 48.0)
        val w0 = 2.0 * PI * f0 / fs
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * qSafe)
        val aAmp = 10.0.pow(gainSafe / 40.0) // sqrt(10^(dBgain/20))

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

        when (spec.type) {
            RbjFilterType.BYPASS -> return NormalizedBiquad.UNITY_BYPASS

            RbjFilterType.PEAKING -> {
                if (abs(spec.gainDb) < 1e-6) return NormalizedBiquad.UNITY_BYPASS
                b0 = 1.0 + alpha * aAmp
                b1 = -2.0 * cosW0
                b2 = 1.0 - alpha * aAmp
                a0 = 1.0 + alpha / aAmp
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha / aAmp
            }

            RbjFilterType.LOW_SHELF -> {
                if (abs(spec.gainDb) < 1e-6) return NormalizedBiquad.UNITY_BYPASS
                val twoSqrtAAlpha = 2.0 * sqrt(aAmp) * alpha
                b0 = aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = 2.0 * aAmp * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)
                b2 = aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = -2.0 * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)
                a2 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 - twoSqrtAAlpha
            }

            RbjFilterType.HIGH_SHELF -> {
                if (abs(spec.gainDb) < 1e-6) return NormalizedBiquad.UNITY_BYPASS
                val twoSqrtAAlpha = 2.0 * sqrt(aAmp) * alpha
                b0 = aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = -2.0 * aAmp * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)
                b2 = aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = 2.0 * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)
                a2 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 - twoSqrtAAlpha
            }

            RbjFilterType.HIGH_PASS -> {
                b0 = (1.0 + cosW0) * 0.5
                b1 = -(1.0 + cosW0)
                b2 = (1.0 + cosW0) * 0.5
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            RbjFilterType.LOW_PASS -> {
                b0 = (1.0 - cosW0) * 0.5
                b1 = 1.0 - cosW0
                b2 = (1.0 - cosW0) * 0.5
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            RbjFilterType.BAND_PASS -> {
                b0 = alpha
                b1 = 0.0
                b2 = -alpha
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            RbjFilterType.NOTCH -> {
                b0 = 1.0
                b1 = -2.0 * cosW0
                b2 = 1.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            RbjFilterType.ALL_PASS -> {
                b0 = 1.0 - alpha
                b1 = -2.0 * cosW0
                b2 = 1.0 + alpha
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            RbjFilterType.FIRST_ORDER_LOW_PASS -> {
                val k = sinW0 / (1.0 + cosW0) // tan(w0/2)
                a0 = 1.0 + k
                b0 = k
                b1 = k
                b2 = 0.0
                a1 = k - 1.0
                a2 = 0.0
            }

            RbjFilterType.FIRST_ORDER_HIGH_PASS -> {
                val k = sinW0 / (1.0 + cosW0) // tan(w0/2)
                a0 = 1.0 + k
                b0 = 1.0
                b1 = -1.0
                b2 = 0.0
                a1 = k - 1.0
                a2 = 0.0
            }
        }

        val norm = NormalizedBiquad(
            b0 = b0 / a0,
            b1 = b1 / a0,
            b2 = b2 / a0,
            a1 = a1 / a0,
            a2 = a2 / a0,
        )
        return norm.stabilizeIfNeeded()
    }
}
