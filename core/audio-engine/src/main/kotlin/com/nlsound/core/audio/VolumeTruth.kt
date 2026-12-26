package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class DbScaleProofSource {
    KERNEL_TLV_PROVEN,
    DRIVER_RANGE_PROVEN,
    RAW_STEPS_ONLY,
}

@Serializable
data class GainScaleTruth(
    val controlName: String = "",
    val compatibleControls: List<String> = emptyList(),
    val minRaw: Int = 0,
    val maxRaw: Int = 124,
    val stockRaw: Int = 84,
    val stepDb: Float? = null,
    val minDb: Float? = null,
    val zeroDbRaw: Int? = null,
    val proofSource: DbScaleProofSource = DbScaleProofSource.RAW_STEPS_ONLY,
    val proofDetail: String = "",
) {
    val isDbScaleKnown: Boolean get() = stepDb != null

    fun rawToAbsoluteDb(raw: Int): Float? =
        if (minDb != null && stepDb != null) minDb + (raw - minRaw) * stepDb else null

    fun deltaDbFromStock(raw: Int): Float? =
        stepDb?.let { (raw - stockRaw) * it }

    fun isAboveDigitalZero(raw: Int): Boolean =
        zeroDbRaw != null && raw > zeroDbRaw
}

@Serializable
enum class VolumeStepsSupportStatus {
    SUPPORTED,
    EXTENDED_OEM_MANAGED,
    UNAVAILABLE,
}

@Serializable
data class VolumeTruthReport(
    val rxScale: GainScaleTruth = GainScaleTruth(),
    val micScale: GainScaleTruth = GainScaleTruth(),
    val liveStreamMusicMaxSteps: Int? = null,
    val detectedSubStepFactor: Int = 1,
    val mediaVolStepsPropAlive: Boolean? = null,
    val steplessVolumeActive: Boolean = false,
    val romMaxStepsCap: Int? = null,
    val romMaxStepsProof: String = "",
    val stepsStatus: VolumeStepsSupportStatus = VolumeStepsSupportStatus.SUPPORTED,
    val stepsReason: String = "",
) {
    val hardwareKeySteps: Int?
        get() = liveStreamMusicMaxSteps?.let {
            if (detectedSubStepFactor > 1 && it % detectedSubStepFactor == 0) it / detectedSubStepFactor else null
        }

    val classicStockSteps: Int?
        get() = hardwareKeySteps ?: liveStreamMusicMaxSteps

    val effectiveMaxVolumeSteps: Int
        get() {
            // Probed ROM cap wins as-is; the constant is only a sanity envelope when nothing
            // was probed. Never truncate a proven cap (e.g. 160-step ROMs) to 100.
            val raw = romMaxStepsCap ?: TweakConfig.VOLUME_STEPS_MAX
            return raw.coerceAtLeast(TweakConfig.VOLUME_STEPS_MIN)
                .coerceAtMost(TweakConfig.VOLUME_STEPS_MAX)
        }
}

/**
 * Pure stateless analyzer for ALSA gain dB scales (with sanity validation against broken vendor
 * TLV declarations such as Qualcomm LPASS `SCALE:0:1:0` on `0..124` digital volumes) and
 * Overridify-proven `ro.config.media_vol_steps` / OEM extended volume scale truth.
 */
object VolumeTruthAnalyzer {

    private val QCOM_DIGITAL_VOL_REGEX = Regex(
        """^(?:RX_?RX[0-9]+|WSA_RX[0-9]+|RX[0-9]+|TX_DEC[0-9]+|DEC[0-9]+|VA_DEC[0-9]+)(?:\s+Mix)?\s+(?:Digital\s+)?Volume$""",
        RegexOption.IGNORE_CASE,
    )

    fun resolveGainScale(
        primary: AlsaControlInfo?,
        compatibleNames: List<String>,
        stockRaw: Int,
    ): GainScaleTruth {
        val minRaw = primary?.minInt ?: 0
        val maxRaw = primary?.maxInt ?: 124
        val span = (maxRaw - minRaw).coerceAtLeast(1)
        val name = primary?.name.orEmpty()

        // 1. Validated Kernel TLV (reject broken vendor TLVs like stepCb=1, minCb=0)
        val tlvStep = primary?.tlvStepCentibel
        val tlvMin = primary?.tlvMinCentibel
        val tlvMax = primary?.tlvMaxCentibel

        if (tlvStep != null && tlvMin != null && tlvStep >= 25 && (tlvMin < 0 || tlvStep * span >= 600)) {
            val stepDb = tlvStep / 100f
            val minDb = tlvMin / 100f
            val zeroDbRaw = if (tlvMin <= 0 && tlvMin + span * tlvStep >= 0) {
                minRaw + (-tlvMin / tlvStep)
            } else {
                null
            }
            return GainScaleTruth(
                controlName = name,
                compatibleControls = compatibleNames,
                minRaw = minRaw,
                maxRaw = maxRaw,
                stockRaw = stockRaw,
                stepDb = stepDb,
                minDb = minDb,
                zeroDbRaw = zeroDbRaw,
                proofSource = DbScaleProofSource.KERNEL_TLV_PROVEN,
                proofDetail = "TLV SCALE ${minDb} dB, ${stepDb} dB/step",
            )
        }

        if (tlvMin != null && tlvMax != null && tlvMax > tlvMin && (tlvMax - tlvMin) >= 600) {
            val stepDb = (tlvMax - tlvMin) / (100f * span)
            val minDb = tlvMin / 100f
            val zeroDbRaw = if (tlvMin <= 0 && tlvMax >= 0) {
                minRaw + (((-tlvMin).toFloat() / (tlvMax - tlvMin)) * span).toInt()
            } else {
                null
            }
            return GainScaleTruth(
                controlName = name,
                compatibleControls = compatibleNames,
                minRaw = minRaw,
                maxRaw = maxRaw,
                stockRaw = stockRaw,
                stepDb = stepDb,
                minDb = minDb,
                zeroDbRaw = zeroDbRaw,
                proofSource = DbScaleProofSource.KERNEL_TLV_PROVEN,
                proofDetail = "TLV MINMAX ${minDb}..${tlvMax / 100f} dB",
            )
        }

        // 2. Verified Qualcomm LPASS/WCD digital volume range (1.0 dB/step, 0 dB = 84)
        if (primary != null && QCOM_DIGITAL_VOL_REGEX.matches(primary.name) && minRaw == 0 && (maxRaw == 124 || maxRaw == 112)) {
            return GainScaleTruth(
                controlName = name,
                compatibleControls = compatibleNames,
                minRaw = minRaw,
                maxRaw = maxRaw,
                stockRaw = stockRaw,
                stepDb = 1.0f,
                minDb = -84.0f,
                zeroDbRaw = 84,
                proofSource = DbScaleProofSource.DRIVER_RANGE_PROVEN,
                proofDetail = "LPASS/WCD 0..$maxRaw (1.0 dB/step, 0 dB = 84)",
            )
        }

        // 3. Honest fallback: raw steps only (never fabricate dB units)
        return GainScaleTruth(
            controlName = name,
            compatibleControls = compatibleNames,
            minRaw = minRaw,
            maxRaw = maxRaw,
            stockRaw = stockRaw,
            stepDb = null,
            minDb = null,
            zeroDbRaw = null,
            proofSource = DbScaleProofSource.RAW_STEPS_ONLY,
            proofDetail = "Raw steps ($minRaw..$maxRaw)",
        )
    }

    fun detectSubStepFactor(
        streamMusicMax: Int?,
        referenceStreamMaxes: List<Int>,
        steplessVolumeActive: Boolean,
        currentMediaVolStepsProp: Int? = null,
    ): Int {
        if (streamMusicMax == null || streamMusicMax <= 0) return 1
        if (streamMusicMax >= 60 && streamMusicMax % 10 == 0 &&
            (referenceStreamMaxes.any { it > 0 && it * 10 == streamMusicMax } ||
                steplessVolumeActive ||
                (currentMediaVolStepsProp != null && currentMediaVolStepsProp > 0 && currentMediaVolStepsProp * 10 == streamMusicMax))
        ) {
            return 10
        }
        return 1
    }

    fun resolveVolumeStepsTruth(
        hasVolumeTables: Boolean,
        liveStreamMusicMaxSteps: Int?,
        volumeCurveMaxIndex: Int,
        propTruth: PropTruthReport?,
        steplessVolumeActive: Boolean,
        isMtk: Boolean,
        isXiaomi: Boolean,
        romMaxStepsCap: Int? = null,
    ): Triple<VolumeStepsSupportStatus, Boolean?, String> {
        if (!hasVolumeTables) {
            return Triple(VolumeStepsSupportStatus.UNAVAILABLE, null, "No volume tables XML")
        }
        val propAlive = propTruth?.takeIf { it.isComplete }?.lookup("ro.config.media_vol_steps")?.isAlive
        val capSuffix = romMaxStepsCap?.let { ", cap=$it" }.orEmpty()
        if (propAlive == true) {
            val detail = if (steplessVolumeActive || (liveStreamMusicMaxSteps ?: 0) > 100 || volumeCurveMaxIndex > 100) {
                "Verified ro.config.media_vol_steps (live max=${liveStreamMusicMaxSteps ?: volumeCurveMaxIndex}$capSuffix)"
            } else {
                "Verified ro.config.media_vol_steps in services.jar$capSuffix"
            }
            return Triple(VolumeStepsSupportStatus.SUPPORTED, true, detail)
        }
        if (propAlive == false) {
            return Triple(
                VolumeStepsSupportStatus.UNAVAILABLE,
                false,
                "ro.config.media_vol_steps not read by ROM",
            )
        }
        return if (isMtk || isXiaomi) {
            Triple(VolumeStepsSupportStatus.UNAVAILABLE, null, "Protected platform (unscanned)")
        } else {
            Triple(VolumeStepsSupportStatus.SUPPORTED, null, "AOSP default$capSuffix")
        }
    }
}
