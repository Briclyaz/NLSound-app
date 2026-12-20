package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class BitDepthOption(
    val bitWidth: String?,
    val maxBitWidth24: String?,
    val alsaFormat: String?,
    val maxAlsaFormat24: String?,
    val apcFormat: String?,
    val palFormat: String?,
) {
    STOCK(null, null, null, null, null, null),
    BIT_16("16", "16", "S16_LE", "S16_LE", "AUDIO_FORMAT_PCM_16_BIT", "PAL_AUDIO_FMT_PCM_S16_LE"),
    BIT_24("24", "24", "S24_LE", "S24_LE", "AUDIO_FORMAT_PCM_24_BIT_PACKED", "PAL_AUDIO_FMT_PCM_S24_LE"),
    BIT_32("32", "24", "S32_LE", "S24_LE", "AUDIO_FORMAT_PCM_32_BIT", "PAL_AUDIO_FMT_PCM_S32_LE"),
    FLOAT("32", "24", "S32_LE", "S24_LE", "AUDIO_FORMAT_PCM_FLOAT", "PAL_AUDIO_FMT_PCM_S32_LE"),
}

@Serializable
enum class SampleRateOption(
    val hz: Int?,
    val alsaRate: String,
    val maxRate192: String,
    val maxRate96: String,
    val mtkRate: String,
    val cutoffPercent: String,
) {
    STOCK(null, "KHZ_48", "KHZ_48", "KHZ_48", "8", "90"),
    HZ_44100(44100, "KHZ_44P1", "KHZ_44P1", "KHZ_44P1", "7", "90"),
    HZ_48000(48000, "KHZ_48", "KHZ_48", "KHZ_48", "8", "90"),
    HZ_96000(96000, "KHZ_96", "KHZ_96", "KHZ_96", "10", "93"),
    HZ_192000(192000, "KHZ_192", "KHZ_192", "KHZ_96", "12", "93"),
    HZ_384000(384000, "KHZ_384", "KHZ_192", "KHZ_96", "12", "93"),
}

@Serializable
enum class EffectsPolicyOption {
    STOCK,
    PARTIAL,
    DISABLE_ALL,
}

@Serializable
enum class AcdbModeOption {
    STOCK,
    ZERO_BASIC,
    ZERO_GENERAL,
    ZERO_SPEAKER,
    PREPATCHED_GITHUB,
}

/**
 * Dynamic system audio tweak configuration.
 * Numeric controls (volumeSteps, mediaVolumeGain, micSensitivityGain) use nullable Ints
 * where `null` means untouched stock default and non-null values are dynamically bounded
 * by the device's real ALSA/XML ranges and Standard/Expert safety caps.
 *
 * Dolby Atmos DAX tuning is handled separately by the full lossless DaxTune engine.
 */
@Serializable
data class TweakConfig(
    val volumeSteps: Int? = null,
    val mediaVolumeGain: Int? = null,
    val micSensitivityGain: Int? = null,
    val bitDepth: BitDepthOption = BitDepthOption.STOCK,
    val sampleRate: SampleRateOption = SampleRateOption.STOCK,
    /** Pure DRC / Compander / Hardware Limiter bypass (audio_policy speaker_drc, non-voice mixer DRC/Softclip, MTK BesLoudness). */
    val disableLimitersAndDrc: Boolean = false,
    /** Separate toggle: Android Safe Media Volume (CSD) & AAC decoder DRC system properties. */
    val bypassSafeVolumeAndAacDrc: Boolean = false,
    /** Separate toggle: Qualcomm PAL / SmartPA battery & thermal volume throttling in resourcemanager*.xml. */
    val disablePalPowerThrottling: Boolean = false,
    /** Separate toggle: HAL Hi-Fi, native 44.1 kHz, fractional SR, hardware offload flags & audio sysfs. */
    val enableHalHifiAndOffload: Boolean = false,
    val unlockVendorFeatures: Boolean = false,
    /** Strictly 4 Hz High-Pass Filter (RX* HPF cut off) on codecs that expose HPF controls. */
    val headphoneHpf4Hz: Boolean = false,
    /** Separate toggle: Codec Hi-Fi analog power/interpolator modes & SmartPA mixer tuning in mixer_paths.xml. */
    val headphoneAnalogHifi: Boolean = false,
    /** Dolby-safe AudioFlinger PSD resampler precision & lossless decoder flags. */
    val buildPropEngineTweaks: Boolean = false,
    /** Separate toggle: AAudio MMAP exclusive & low-latency flags (can bypass AudioFlinger/Dolby for AAudio apps). */
    val aaudioMmapLowLatency: Boolean = false,
    /** Separate toggle: Qualcomm/ROM Hi-Fi direct codec path props (can bypass or break Dolby DAP on some ROMs). */
    val hifiDirectPathProps: Boolean = false,
    val bluetoothOptimization: Boolean = false,
    val directPcmRouting: Boolean = false,
    /** Granular: disable Android Spatializer without touching Dolby Atmos. */
    val disableSpatializer: Boolean = false,
    /** Granular: disable third-party OEM DSP (Dirac, MiSound, DTS, Waves, OReality, Reverb) while preserving Dolby Atmos. */
    val disableOemEffects: Boolean = false,
    /** Legacy & full-bypass policy: DISABLE_ALL strips all system effects including Dolby Atmos. */
    val effectsPolicy: EffectsPolicyOption = EffectsPolicyOption.STOCK,
    val hardwareTinymixTweaks: Boolean = false,
    val acdbMode: AcdbModeOption = AcdbModeOption.STOCK,
    val usbDacMicFix: Boolean = false,
) {
    val effectiveDisableSpatializer: Boolean
        get() = disableSpatializer || effectsPolicy != EffectsPolicyOption.STOCK

    val effectiveDisableOemEffects: Boolean
        get() = disableOemEffects || effectsPolicy != EffectsPolicyOption.STOCK

    val isDisableAllEffects: Boolean
        get() = effectsPolicy == EffectsPolicyOption.DISABLE_ALL

    val activeCount: Int
        get() = listOf(
            volumeSteps != null,
            mediaVolumeGain != null,
            micSensitivityGain != null,
            bitDepth != BitDepthOption.STOCK,
            sampleRate != SampleRateOption.STOCK,
            disableLimitersAndDrc,
            bypassSafeVolumeAndAacDrc,
            disablePalPowerThrottling,
            enableHalHifiAndOffload,
            unlockVendorFeatures,
            headphoneHpf4Hz,
            headphoneAnalogHifi,
            buildPropEngineTweaks,
            aaudioMmapLowLatency,
            hifiDirectPathProps,
            bluetoothOptimization,
            directPcmRouting,
            disableSpatializer,
            disableOemEffects,
            effectsPolicy != EffectsPolicyOption.STOCK,
            hardwareTinymixTweaks,
            acdbMode != AcdbModeOption.STOCK,
            usbDacMicFix,
        ).count { it }

    val isAllStock: Boolean get() = activeCount == 0

    fun sanitizedForHardware(
        hw: DeviceHardwareProfile,
        expertMode: Boolean = true,
    ): TweakConfig {
        val cap = hw.capabilities
        val rxMaxAllowed = if (expertMode) cap.rxVolumeMax else cap.rxSafeCap.coerceAtMost(cap.rxVolumeMax)
        val micMaxAllowed = if (expertMode) cap.micVolumeMax else cap.micSafeCap.coerceAtMost(cap.micVolumeMax)

        val safeRx = mediaVolumeGain?.let { v ->
            if (!cap.hasRxVolumeControl && hw.inventory.mixerPaths.isEmpty()) null
            else v.coerceIn(cap.rxVolumeMin, rxMaxAllowed)
        }
        val safeMic = micSensitivityGain?.let { v ->
            if (!cap.hasMicVolumeControl && hw.inventory.mixerPaths.isEmpty()) null
            else v.coerceIn(cap.micVolumeMin, micMaxAllowed)
        }
        val safeSteps = volumeSteps?.let { s ->
            if (hw.isVolumeStepsProtected) null else s.coerceIn(VOLUME_STEPS_MIN, VOLUME_STEPS_MAX)
        }
        val safeAcdb = when (acdbMode) {
            AcdbModeOption.PREPATCHED_GITHUB ->
                if (hw.supportsPrePatchedAcdb) acdbMode else AcdbModeOption.STOCK
            AcdbModeOption.ZERO_SPEAKER ->
                if (hw.inventory.hasLegacyAcdbFiles && expertMode) acdbMode
                else if (hw.inventory.hasLegacyAcdbFiles) AcdbModeOption.ZERO_GENERAL
                else AcdbModeOption.STOCK
            AcdbModeOption.ZERO_BASIC,
            AcdbModeOption.ZERO_GENERAL,
            -> if (hw.inventory.hasLegacyAcdbFiles) acdbMode else AcdbModeOption.STOCK
            AcdbModeOption.STOCK -> AcdbModeOption.STOCK
        }

        fun isAvailable(id: TweakCheckId): Boolean {
            val item = cap.compliance[id]
            return item == null || item.state != TweakComplianceState.UNAVAILABLE
        }

        return copy(
            volumeSteps = safeSteps,
            mediaVolumeGain = safeRx,
            micSensitivityGain = safeMic,
            disableLimitersAndDrc = disableLimitersAndDrc && isAvailable(TweakCheckId.DRC_LIMITERS),
            disablePalPowerThrottling = disablePalPowerThrottling &&
                hw.inventory.resourceManagers.isNotEmpty() &&
                isAvailable(TweakCheckId.PAL_POWER_THROTTLING),
            enableHalHifiAndOffload = enableHalHifiAndOffload && isAvailable(TweakCheckId.HAL_HIFI_OFFLOAD),
            unlockVendorFeatures = unlockVendorFeatures &&
                hw.inventory.hasVendorFeatures &&
                isAvailable(TweakCheckId.VENDOR_FEATURES),
            headphoneHpf4Hz = headphoneHpf4Hz && cap.hasHpfSupport && isAvailable(TweakCheckId.HPF_4HZ),
            headphoneAnalogHifi = headphoneAnalogHifi &&
                (cap.hasAnalogHifiSupport || hw.inventory.mixerPaths.isNotEmpty()) &&
                isAvailable(TweakCheckId.HEADPHONE_ANALOG_HIFI),
            hifiDirectPathProps = hifiDirectPathProps && isAvailable(TweakCheckId.HIFI_DIRECT_PATH),
            directPcmRouting = directPcmRouting &&
                hw.inventory.hasDirectPcmPolicies &&
                isAvailable(TweakCheckId.DIRECT_PCM_ROUTING),
            usbDacMicFix = usbDacMicFix && isAvailable(TweakCheckId.USB_DAC_MIC_FIX),
            acdbMode = safeAcdb,
        )
    }

    fun diffCountFrom(other: TweakConfig): Int {
        var count = 0
        if (volumeSteps != other.volumeSteps) count++
        if (mediaVolumeGain != other.mediaVolumeGain) count++
        if (micSensitivityGain != other.micSensitivityGain) count++
        if (bitDepth != other.bitDepth) count++
        if (sampleRate != other.sampleRate) count++
        if (disableLimitersAndDrc != other.disableLimitersAndDrc) count++
        if (bypassSafeVolumeAndAacDrc != other.bypassSafeVolumeAndAacDrc) count++
        if (disablePalPowerThrottling != other.disablePalPowerThrottling) count++
        if (enableHalHifiAndOffload != other.enableHalHifiAndOffload) count++
        if (unlockVendorFeatures != other.unlockVendorFeatures) count++
        if (headphoneHpf4Hz != other.headphoneHpf4Hz) count++
        if (headphoneAnalogHifi != other.headphoneAnalogHifi) count++
        if (buildPropEngineTweaks != other.buildPropEngineTweaks) count++
        if (aaudioMmapLowLatency != other.aaudioMmapLowLatency) count++
        if (hifiDirectPathProps != other.hifiDirectPathProps) count++
        if (bluetoothOptimization != other.bluetoothOptimization) count++
        if (directPcmRouting != other.directPcmRouting) count++
        if (disableSpatializer != other.disableSpatializer) count++
        if (disableOemEffects != other.disableOemEffects) count++
        if (effectsPolicy != other.effectsPolicy) count++
        if (hardwareTinymixTweaks != other.hardwareTinymixTweaks) count++
        if (acdbMode != other.acdbMode) count++
        if (usbDacMicFix != other.usbDacMicFix) count++
        return count
    }

    companion object {
        const val VOLUME_STEPS_MIN = 15
        const val VOLUME_STEPS_MAX = 100
    }
}
