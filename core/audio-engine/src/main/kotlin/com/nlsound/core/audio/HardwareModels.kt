package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class AmpVendor {
    CIRRUS,
    TFA,
    WSA,
    TAS,
    AWINIC,
    MAXIM,
    FOURSEMI,
    SILLUMIN,
    NONE,
}

@Serializable
enum class CodecVendor {
    QUALCOMM_WCD,
    ESS_SABRE,
    AKM,
    CIRRUS_CODEC,
    REALTEK,
    MEDIATEK,
    MAXIM,
    SAMSUNG,
    INTEGRATED_SOC,
}

@Serializable
enum class RomFamily {
    OPLUS_BBK,
    XIAOMI_HYPEROS,
    SAMSUNG_ONEUI,
    GOOGLE_PIXEL,
    AOSP_GENERIC,
}

@Serializable
data class ChipInfo(
    val vendorName: String,
    val chipModel: String,
    val busSource: String = "",
)

@Serializable
enum class AlsaControlType {
    INT,
    BOOL,
    ENUM,
    BYTE,
    UNKNOWN,
}

@Serializable
data class AlsaControlInfo(
    val id: Int = -1,
    val name: String,
    val type: AlsaControlType,
    val currentValue: String = "",
    val minInt: Int? = null,
    val maxInt: Int? = null,
    val enumOptions: List<String> = emptyList(),
    val isWritable: Boolean = true,
    val isVolatile: Boolean = false,
    val isInactive: Boolean = false,
    val isLocked: Boolean = false,
    val accessFlags: Int = 0,
    val valueCount: Int = 1,
    val fromKernelIoctl: Boolean = false,
    val tlvMinCentibel: Int? = null,
    val tlvStepCentibel: Int? = null,
    val tlvMaxCentibel: Int? = null,
    val tlvMuteAtMin: Boolean = false,
) {
    val isMutableByUserspace: Boolean
        get() = isWritable && !isInactive && !isLocked
}

@Serializable
data class TinymixRule(
    val control: String,
    val value: String,
    val cardId: Int = 0,
)

@Serializable
data class VolumeCurvePoint(
    val stepIndex: Int,
    val attenuationMillibels: Int,
) {
    val attenuationDb: Float get() = attenuationMillibels / 100f
}

/**
 * 100% dynamic hardware & audio capability descriptor computed from live ALSA controls,
 * real system XMLs, and installed packages — zero hardcoded device codenames.
 */
@Serializable
data class AudioCapabilities(
    val hasRxVolumeControl: Boolean = false,
    val rxVolumeControlNames: List<String> = emptyList(),
    val stockRxVolume: Int = 84,
    val rxVolumeMin: Int = 60,
    val rxVolumeMax: Int = 112,
    val rxSafeCap: Int = 96,
    val hasMicVolumeControl: Boolean = false,
    val micVolumeControlNames: List<String> = emptyList(),
    val stockMicVolume: Int = 84,
    val micVolumeMin: Int = 60,
    val micVolumeMax: Int = 112,
    val micSafeCap: Int = 96,
    val stockVolumeSteps: Int = 15,
    val volumeCurveMaxIndex: Int = 100,
    val stockHeadsetCurve: List<VolumeCurvePoint> = emptyList(),
    val stockSpeakerCurve: List<VolumeCurvePoint> = emptyList(),
    val supportedBitDepths: List<BitDepthOption> = listOf(
        BitDepthOption.STOCK,
        BitDepthOption.BIT_16,
        BitDepthOption.BIT_24,
        BitDepthOption.BIT_32,
        BitDepthOption.FLOAT,
    ),
    val supportedSampleRates: List<SampleRateOption> = listOf(
        SampleRateOption.STOCK,
        SampleRateOption.HZ_44100,
        SampleRateOption.HZ_48000,
        SampleRateOption.HZ_96000,
        SampleRateOption.HZ_192000,
        SampleRateOption.HZ_384000,
    ),
    val hpfControlNames: List<String> = emptyList(),
    val hpfTarget4HzEnum: String? = null,
    val hpfCurrentEnum: String? = null,
    val hasHpfSupport: Boolean = false,
    val hasAnalogHifiSupport: Boolean = false,
    val installedEffectPackages: List<String> = emptyList(),
    val supportsPrePatchedAcdb: Boolean = false,
    val remoteAcdbArchiveName: String? = null,
    val compliance: Map<TweakCheckId, TweakComplianceItem> = emptyMap(),
    val propGroupSupport: Map<PropTweakGroup, PropGroupSupportSummary> = emptyMap(),
    val pcmTruth: PcmTruthReport = PcmTruthReport(),
    val configGraph: ActiveConfigGraph = ActiveConfigGraph(),
    val volumeTruth: VolumeTruthReport = VolumeTruthReport(),
    val halTruth: HalBinaryTruthReport = HalBinaryTruthReport(),
)

@Serializable
data class AudioFileInventory(
    val audioConfigs: List<String> = emptyList(),
    val deviceFeatures: List<String> = emptyList(),
    val deviceFeaturesNew: List<String> = emptyList(),
    val volumeTables: List<String> = emptyList(),
    val audioPolicies: List<String> = emptyList(),
    val mediaCodecs: List<String> = emptyList(),
    val dolbyCodecs: List<String> = emptyList(),
    val ioPolicies: List<String> = emptyList(),
    val outputPolicies: List<String> = emptyList(),
    val resourceManagers: List<String> = emptyList(),
    val dolbyDax: List<String> = emptyList(),
    val mixerPaths: List<String> = emptyList(),
    val platformInfos: List<String> = emptyList(),
    val audioEffectsConf: List<String> = emptyList(),
    val audioEffectsXml: List<String> = emptyList(),
    val micCharacteristics: List<String> = emptyList(),
    val audioDevices: List<String> = emptyList(),
    val aurisysConfigs: List<String> = emptyList(),
    val audioParamOptions: List<String> = emptyList(),
    val backendConfs: List<String> = emptyList(),
    val acdbFiles: List<String> = emptyList(),
    val kvManagerXmls: List<String> = emptyList(),
    val tfaContainers: List<String> = emptyList(),
    val smartPaFirmwares: List<String> = emptyList(),
    val substreamsSysfs: List<String> = emptyList(),
    val highPerfSysfs: List<String> = emptyList(),
) {
    val totalDiscoveredFiles: Int
        get() = (
            audioConfigs + deviceFeatures + deviceFeaturesNew + volumeTables + audioPolicies +
                mediaCodecs + dolbyCodecs + ioPolicies + outputPolicies + resourceManagers +
                dolbyDax + mixerPaths + platformInfos + audioEffectsConf + audioEffectsXml +
                micCharacteristics + audioDevices + aurisysConfigs + audioParamOptions +
                backendConfs + acdbFiles + kvManagerXmls + tfaContainers + smartPaFirmwares
            ).toSet().size

    val allSmartPaFirmwares: List<String>
        get() = (tfaContainers + smartPaFirmwares).distinct().sorted()

    val hasSmartPaFirmwares: Boolean
        get() = tfaContainers.isNotEmpty() || smartPaFirmwares.isNotEmpty()

    val hasVendorFeatures: Boolean
        get() = deviceFeatures.isNotEmpty() || deviceFeaturesNew.isNotEmpty()

    val hasDirectPcmPolicies: Boolean
        get() = ioPolicies.isNotEmpty() || outputPolicies.isNotEmpty()

    val hasDolbyFiles: Boolean
        get() = dolbyDax.isNotEmpty() || dolbyCodecs.isNotEmpty()

    val hasAudioEffectsFiles: Boolean
        get() = audioEffectsXml.isNotEmpty() || audioEffectsConf.isNotEmpty()

    val hasVolumeTables: Boolean
        get() = volumeTables.isNotEmpty() || audioPolicies.isNotEmpty()

    val hasLegacyAcdbFiles: Boolean
        get() = acdbFiles.any { AudioPathCategorizer.LEGACY_ACDB_REGEX.matches(it) }

    val hasTunableAcdbFiles: Boolean
        get() = acdbFiles.any { it.endsWith(".acdb", ignoreCase = true) }
}

@Serializable
data class DeviceHardwareProfile(
    val deviceCodename: String = "unknown",
    val codenameAliases: List<String> = emptyList(),
    val manufacturer: String = "",
    val model: String = "",
    val marketName: String = "",
    val androidRelease: String = "",
    val socPlatform: String = "",
    val hardware: String = "",
    val romFamily: RomFamily = RomFamily.AOSP_GENERIC,
    val isMtk: Boolean = false,
    val isQualcomm: Boolean = false,
    val isXiaomi: Boolean = false,
    val isOplus: Boolean = false,
    val hasBtstackProps: Boolean = false,
    val ampVendor: AmpVendor = AmpVendor.NONE,
    val ampChip: ChipInfo? = null,
    val codecVendor: CodecVendor = CodecVendor.INTEGRATED_SOC,
    val codecChip: ChipInfo? = null,
    val activeAlsaCardId: String = "0",
    val alsaControls: List<AlsaControlInfo> = emptyList(),
    val inventory: AudioFileInventory = AudioFileInventory(),
    val capabilities: AudioCapabilities = AudioCapabilities(),
    val propTruth: PropTruthReport? = null,
) {
    val allCodenameCandidates: List<String>
        get() = (listOf(deviceCodename) + codenameAliases)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
            .distinct()

    val displayName: String
        get() = marketName.ifBlank { model.ifBlank { deviceCodename } }

    val isVolumeStepsProtected: Boolean
        get() = if (propTruth != null && propTruth.isComplete) {
            !inventory.hasVolumeTables || capabilities.volumeTruth.stepsStatus == VolumeStepsSupportStatus.UNAVAILABLE
        } else {
            isMtk || isXiaomi || !inventory.hasVolumeTables
        }
    val hasInternalSubSteps: Boolean
        get() = capabilities.volumeTruth.detectedSubStepFactor > 1
    val hasTfa: Boolean get() = ampVendor == AmpVendor.TFA
    val hasCirrus: Boolean get() = ampVendor == AmpVendor.CIRRUS
    val hasTas: Boolean get() = ampVendor == AmpVendor.TAS
    val hasAwinic: Boolean get() = ampVendor == AmpVendor.AWINIC
    val hasMaxim: Boolean get() = ampVendor == AmpVendor.MAXIM
    val hasWsa: Boolean get() = ampVendor == AmpVendor.WSA
    val hasWcd: Boolean get() = codecVendor == CodecVendor.QUALCOMM_WCD
    val supportsPrePatchedAcdb: Boolean get() = capabilities.supportsPrePatchedAcdb
}
