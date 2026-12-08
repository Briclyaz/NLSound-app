package com.nlsound.app.core.hardware

import kotlinx.serialization.Serializable

@Serializable
enum class AmpVendor {
    CIRRUS,
    TFA,
    WSA,
    TAS,
    AWINIC,
    MAXIM,
    NONE,
}

@Serializable
enum class CodecVendor {
    QUALCOMM_WCD,
    ESS_SABRE,
    AKM,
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
    val tfaContainers: List<String> = emptyList(),
    val substreamsSysfs: List<String> = emptyList(),
    val highPerfSysfs: List<String> = emptyList(),
) {
    val totalDiscoveredFiles: Int
        get() = (
            audioConfigs + deviceFeatures + deviceFeaturesNew + volumeTables + audioPolicies +
                mediaCodecs + dolbyCodecs + ioPolicies + outputPolicies + resourceManagers +
                dolbyDax + mixerPaths + platformInfos + audioEffectsConf + audioEffectsXml +
                micCharacteristics + audioDevices + aurisysConfigs + audioParamOptions +
                backendConfs + acdbFiles + tfaContainers
            ).toSet().size

    val hasVendorFeatures: Boolean
        get() = deviceFeatures.isNotEmpty() || deviceFeaturesNew.isNotEmpty()

    val hasDirectPcmPolicies: Boolean
        get() = ioPolicies.isNotEmpty() || outputPolicies.isNotEmpty()

    val hasDolbyFiles: Boolean
        get() = dolbyDax.isNotEmpty() || dolbyCodecs.isNotEmpty()
}

@Serializable
data class DeviceHardwareProfile(
    val deviceCodename: String = "unknown",
    val manufacturer: String = "",
    val model: String = "",
    val androidRelease: String = "",
    val socPlatform: String = "",
    val hardware: String = "",
    val romFamily: RomFamily = RomFamily.AOSP_GENERIC,
    val isMtk: Boolean = false,
    val isXiaomi: Boolean = false,
    val isOplus: Boolean = false,
    val ampVendor: AmpVendor = AmpVendor.NONE,
    val ampChip: ChipInfo? = null,
    val codecVendor: CodecVendor = CodecVendor.INTEGRATED_SOC,
    val codecChip: ChipInfo? = null,
    val inventory: AudioFileInventory = AudioFileInventory(),
    val matchedTinymixProfileId: String? = null,
    val supportsPrePatchedAcdb: Boolean = false,
) {
    val isVolumeStepsProtected: Boolean get() = isMtk || isXiaomi
    val hasTfa: Boolean get() = ampVendor == AmpVendor.TFA
    val hasCirrus: Boolean get() = ampVendor == AmpVendor.CIRRUS
    val hasTas: Boolean get() = ampVendor == AmpVendor.TAS
    val hasAwinic: Boolean get() = ampVendor == AmpVendor.AWINIC
    val hasMaxim: Boolean get() = ampVendor == AmpVendor.MAXIM
    val hasWsa: Boolean get() = ampVendor == AmpVendor.WSA
    val hasWcd: Boolean get() = codecVendor == CodecVendor.QUALCOMM_WCD
}
