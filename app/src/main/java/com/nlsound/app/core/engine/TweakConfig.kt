package com.nlsound.app.core.engine

import com.nlsound.app.core.hardware.DeviceHardwareProfile
import kotlinx.serialization.Serializable

@Serializable
enum class VolumeStepsOption(val steps: Int?, val legacyValue: String) {
    STOCK(null, "false"),
    STEPS_30(30, "30"),
    STEPS_50(50, "50"),
    STEPS_100(100, "100"),
}

@Serializable
enum class MixerGainOption(val level: Int?, val legacyValue: String) {
    STOCK(null, "false"),
    GAIN_78(78, "78"),
    GAIN_84(84, "84"),
    GAIN_90(90, "90"),
    GAIN_96(96, "96"),
    GAIN_102(102, "102"),
    GAIN_108(108, "108"),
}

@Serializable
enum class BitDepthOption(
    val legacyValue: String,
    val bitWidth: String?,
    val maxBitWidth24: String?,
    val alsaFormat: String?,
    val maxAlsaFormat24: String?,
    val apcFormat: String?,
    val palFormat: String?,
) {
    STOCK("false", null, null, null, null, null, null),
    BIT_16("16", "16", "16", "S16_LE", "S16_LE", "AUDIO_FORMAT_PCM_16_BIT", "PAL_AUDIO_FMT_PCM_S16_LE"),
    BIT_24("24", "24", "24", "S24_LE", "S24_LE", "AUDIO_FORMAT_PCM_24_BIT_PACKED", "PAL_AUDIO_FMT_PCM_S24_LE"),
    BIT_32("32", "32", "24", "S32_LE", "S24_LE", "AUDIO_FORMAT_PCM_32_BIT", "PAL_AUDIO_FMT_PCM_S32_LE"),
    FLOAT("float", "32", "24", "S32_LE", "S24_LE", "AUDIO_FORMAT_PCM_FLOAT", "PAL_AUDIO_FMT_PCM_S32_LE"),
}

@Serializable
enum class SampleRateOption(
    val hz: Int?,
    val legacyValue: String,
    val alsaRate: String,
    val maxRate192: String,
    val maxRate96: String,
    val mtkRate: String,
    val cutoffPercent: String,
) {
    STOCK(null, "false", "KHZ_48", "KHZ_48", "KHZ_48", "8", "90"),
    HZ_44100(44100, "44100", "KHZ_44P1", "KHZ_44P1", "KHZ_44P1", "7", "90"),
    HZ_48000(48000, "48000", "KHZ_48", "KHZ_48", "KHZ_48", "8", "90"),
    HZ_96000(96000, "96000", "KHZ_96", "KHZ_96", "KHZ_96", "10", "93"),
    HZ_192000(192000, "192000", "KHZ_192", "KHZ_192", "KHZ_96", "12", "93"),
    HZ_384000(384000, "384000", "KHZ_384", "KHZ_192", "KHZ_96", "12", "93"),
}

@Serializable
enum class EffectsPolicyOption(val legacyValue: String) {
    STOCK("false"),
    PARTIAL("part"),
    DISABLE_ALL("full"),
}

@Serializable
enum class AcdbModeOption(val legacyValue: String) {
    STOCK("false"),
    ZERO_BASIC("Basic"),
    ZERO_GENERAL("General"),
    ZERO_SPEAKER("Speaker"),
    PREPATCHED_GITHUB("patch"),
}

@Serializable
data class TweakConfig(
    val volumeSteps: VolumeStepsOption = VolumeStepsOption.STOCK,
    val mediaVolumeGain: MixerGainOption = MixerGainOption.STOCK,
    val micSensitivityGain: MixerGainOption = MixerGainOption.STOCK,
    val bitDepth: BitDepthOption = BitDepthOption.STOCK,
    val sampleRate: SampleRateOption = SampleRateOption.STOCK,
    val disableLimitersAndDrc: Boolean = false,
    val unlockVendorFeatures: Boolean = false,
    val headphoneHpf4Hz: Boolean = false,
    val buildPropEngineTweaks: Boolean = false,
    val bluetoothOptimization: Boolean = false,
    val directPcmRouting: Boolean = false,
    val effectsPolicy: EffectsPolicyOption = EffectsPolicyOption.STOCK,
    val hardwareTinymixTweaks: Boolean = false,
    val dolbyAtmosTuning: Boolean = false,
    val acdbMode: AcdbModeOption = AcdbModeOption.STOCK,
    val usbDacMicFix: Boolean = false,
) {
    val activeCount: Int
        get() = listOf(
            volumeSteps != VolumeStepsOption.STOCK,
            mediaVolumeGain != MixerGainOption.STOCK,
            micSensitivityGain != MixerGainOption.STOCK,
            bitDepth != BitDepthOption.STOCK,
            sampleRate != SampleRateOption.STOCK,
            disableLimitersAndDrc,
            unlockVendorFeatures,
            headphoneHpf4Hz,
            buildPropEngineTweaks,
            bluetoothOptimization,
            directPcmRouting,
            effectsPolicy != EffectsPolicyOption.STOCK,
            hardwareTinymixTweaks,
            dolbyAtmosTuning && effectsPolicy != EffectsPolicyOption.DISABLE_ALL,
            acdbMode != AcdbModeOption.STOCK,
            usbDacMicFix,
        ).count { it }

    val isAllStock: Boolean get() = activeCount == 0

    fun sanitizedForHardware(hw: DeviceHardwareProfile): TweakConfig {
        return copy(
            volumeSteps = if (hw.isVolumeStepsProtected) VolumeStepsOption.STOCK else volumeSteps,
            unlockVendorFeatures = unlockVendorFeatures && hw.inventory.hasVendorFeatures,
            directPcmRouting = directPcmRouting && hw.inventory.hasDirectPcmPolicies,
            dolbyAtmosTuning = dolbyAtmosTuning &&
                effectsPolicy != EffectsPolicyOption.DISABLE_ALL &&
                hw.inventory.hasDolbyFiles,
            acdbMode = when (acdbMode) {
                AcdbModeOption.PREPATCHED_GITHUB ->
                    if (hw.supportsPrePatchedAcdb) acdbMode else AcdbModeOption.STOCK
                AcdbModeOption.ZERO_BASIC,
                AcdbModeOption.ZERO_GENERAL,
                AcdbModeOption.ZERO_SPEAKER,
                -> if (hw.inventory.acdbFiles.isNotEmpty()) acdbMode else AcdbModeOption.STOCK
                AcdbModeOption.STOCK -> AcdbModeOption.STOCK
            },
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
        if (unlockVendorFeatures != other.unlockVendorFeatures) count++
        if (headphoneHpf4Hz != other.headphoneHpf4Hz) count++
        if (buildPropEngineTweaks != other.buildPropEngineTweaks) count++
        if (bluetoothOptimization != other.bluetoothOptimization) count++
        if (directPcmRouting != other.directPcmRouting) count++
        if (effectsPolicy != other.effectsPolicy) count++
        if (hardwareTinymixTweaks != other.hardwareTinymixTweaks) count++
        if (dolbyAtmosTuning != other.dolbyAtmosTuning) count++
        if (acdbMode != other.acdbMode) count++
        if (usbDacMicFix != other.usbDacMicFix) count++
        return count
    }
}

enum class PresetId {
    BASIC,
    NO_DSP,
    HIGHER_VOLUME,
    BT_AND_DIRECT,
    STOCK,
}

object CuratedPresets {
    fun configFor(preset: PresetId, hw: DeviceHardwareProfile): TweakConfig {
        val raw = when (preset) {
            PresetId.BASIC -> TweakConfig(
                volumeSteps = VolumeStepsOption.STEPS_30,
                bitDepth = BitDepthOption.BIT_24,
                sampleRate = SampleRateOption.HZ_96000,
                disableLimitersAndDrc = true,
                unlockVendorFeatures = true,
                headphoneHpf4Hz = true,
                buildPropEngineTweaks = true,
                bluetoothOptimization = true,
                directPcmRouting = true,
                effectsPolicy = EffectsPolicyOption.PARTIAL,
                hardwareTinymixTweaks = true,
            )

            PresetId.NO_DSP -> TweakConfig(
                bitDepth = BitDepthOption.BIT_24,
                sampleRate = SampleRateOption.HZ_96000,
                disableLimitersAndDrc = true,
                headphoneHpf4Hz = true,
                buildPropEngineTweaks = true,
                directPcmRouting = true,
                effectsPolicy = EffectsPolicyOption.DISABLE_ALL,
                hardwareTinymixTweaks = true,
            )

            PresetId.HIGHER_VOLUME -> TweakConfig(
                volumeSteps = VolumeStepsOption.STEPS_30,
                mediaVolumeGain = MixerGainOption.GAIN_96,
                disableLimitersAndDrc = true,
                headphoneHpf4Hz = true,
                hardwareTinymixTweaks = true,
            )

            PresetId.BT_AND_DIRECT -> TweakConfig(
                bitDepth = BitDepthOption.BIT_24,
                sampleRate = SampleRateOption.HZ_96000,
                buildPropEngineTweaks = true,
                bluetoothOptimization = true,
                directPcmRouting = true,
            )

            PresetId.STOCK -> TweakConfig()
        }
        return raw.sanitizedForHardware(hw)
    }
}
