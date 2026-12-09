package com.nlsound.core.audio

/**
 * Pure-Kotlin audio config path categorizer (zero shell pipelines).
 */
object AudioPathCategorizer {

    private val OPLUS_FEATURE_REGEX = Regex(
        ".*/(oplus\\.product\\.features?.*|realme_product_rom_(oplus_)?feature.*|oplus_feature_config|com\\.(oplus|oppo|realme)\\.features.*|com\\.oplus\\.(app-features|oplus-feature))\\.xml$"
    )
    // Strictly never touch /etc/permissions/* (platform.xml, handheld_core_hardware.xml, privapp-permissions-*.xml):
    // overlaying /system/etc/permissions on Pixel / Android 14-17 breaks system_server privileged permission allowlists.
    private val GENERIC_FEATURES_REGEX = Regex(
        ".*/DeviceFeatures\\.xml$"
    )
    private val VOLUME_TABLE_REGEX = Regex(
        ".*/(.*audio_policy_volumes.*|.*default_volume_tables.*|.*volume_tables.*)\\.xml$"
    )
    private val AUDIO_POLICY_REGEX = Regex(
        ".*/(.*audio_policy_configuration.*|primary_audio_policy.*)\\.xml$"
    )
    private val MEDIA_CODECS_REGEX = Regex(
        ".*/(media_codecs_c2_audio|media_codecs_google_audio|media_codecs_google_c2_audio)\\.xml$"
    )
    private val DOLBY_DAX_REGEX = Regex(".*/(dap-.*|dax-.*|.*dolby_dax.*)\\.xml$")
    private val ACDB_REGEX = Regex(
        ".*/.*(Headset_cal|Hdmi_cal|Bluetooth_cal|Speaker_cal|General_cal|Global_cal)\\.acdb$"
    )

    fun isAudioCandidateName(nameLower: String, pathLower: String): Boolean {
        if (pathLower.contains("/etc/permissions/")) return false
        return nameLower.contains("audio") ||
            nameLower.contains("mixer_paths") ||
            nameLower.contains("volume_tables") ||
            nameLower.contains("resourcemanager") ||
            nameLower.contains("backend_conf") ||
            nameLower.contains("aurisys_config") ||
            nameLower.contains("microphone_characteristics") ||
            nameLower.contains("media_codecs") ||
            nameLower.contains("dax") ||
            nameLower.contains("dap-") ||
            nameLower.contains("dolby") ||
            nameLower.contains("devicefeatures") ||
            nameLower.contains("oplus") ||
            nameLower.contains("realme_product_rom") ||
            nameLower.endsWith(".acdb") ||
            (nameLower.startsWith("tfa") && nameLower.endsWith(".cnt")) ||
            pathLower.contains("/device_features/")
    }

    fun categorize(
        paths: List<String>,
        deviceCodename: String = "",
        substreamsSysfs: List<String> = emptyList(),
        highPerfSysfs: List<String> = emptyList(),
    ): AudioFileInventory {
        val base = categorizeDiscoveredPaths(paths, deviceCodename)
        return base.copy(
            substreamsSysfs = (base.substreamsSysfs + substreamsSysfs).distinct().sorted(),
            highPerfSysfs = (base.highPerfSysfs + highPerfSysfs).distinct().sorted(),
        )
    }

    fun categorizeDiscoveredPaths(paths: List<String>, deviceCodename: String): AudioFileInventory {
        val audioConfigs = mutableListOf<String>()
        val deviceFeatures = mutableListOf<String>()
        val deviceFeaturesNew = mutableListOf<String>()
        val volumeTables = mutableListOf<String>()
        val audioPolicies = mutableListOf<String>()
        val mediaCodecs = mutableListOf<String>()
        val dolbyCodecs = mutableListOf<String>()
        val ioPolicies = mutableListOf<String>()
        val outputPolicies = mutableListOf<String>()
        val resourceManagers = mutableListOf<String>()
        val dolbyDax = mutableListOf<String>()
        val mixerPaths = mutableListOf<String>()
        val platformInfos = mutableListOf<String>()
        val audioEffectsConf = mutableListOf<String>()
        val audioEffectsXml = mutableListOf<String>()
        val micCharacteristics = mutableListOf<String>()
        val audioDevices = mutableListOf<String>()
        val aurisysConfigs = mutableListOf<String>()
        val audioParamOptions = mutableListOf<String>()
        val backendConfs = mutableListOf<String>()
        val acdbFiles = mutableListOf<String>()
        val tfaContainers = mutableListOf<String>()
        val substreamsSysfs = mutableListOf<String>()
        val highPerfSysfs = mutableListOf<String>()

        for (raw in paths) {
            val file = raw.trim().replace("//", "/")
            if (!file.startsWith("/")) continue
            // Never categorize or overlay any /etc/permissions/* XML (protects Pixel/AOSP system_server allowlists)
            if (file.lowercase().contains("/etc/permissions/")) continue
            val name = file.substringAfterLast('/')
            when {
                name.startsWith("audio_configs") && name.endsWith(".xml") -> audioConfigs += file
                name == "$deviceCodename.xml" || OPLUS_FEATURE_REGEX.matches(file) -> deviceFeatures += file
                GENERIC_FEATURES_REGEX.matches(file) -> deviceFeaturesNew += file
                VOLUME_TABLE_REGEX.matches(file) -> volumeTables += file
                AUDIO_POLICY_REGEX.matches(file) -> audioPolicies += file
                MEDIA_CODECS_REGEX.matches(file) -> mediaCodecs += file
                name == "media_codecs_dolby_audio.xml" -> dolbyCodecs += file
                name == "audio_io_policy.conf" -> ioPolicies += file
                name == "audio_output_policy.conf" -> outputPolicies += file
                name.contains("resourcemanager") && name.endsWith(".xml") -> resourceManagers += file
                DOLBY_DAX_REGEX.matches(file) -> dolbyDax += file
                name.contains("mixer_paths") && name.endsWith(".xml") -> mixerPaths += file
                name.startsWith("audio_platform_info") && name.endsWith(".xml") -> platformInfos += file
                name.startsWith("audio_effects") && name.endsWith(".conf") -> audioEffectsConf += file
                name.startsWith("audio_effects") && name.endsWith(".xml") -> audioEffectsXml += file
                name.startsWith("microphone_characteristics") && name.endsWith(".xml") -> micCharacteristics += file
                name.contains("audio_device") && name.endsWith(".xml") -> audioDevices += file
                name.contains("aurisys_config") && name.endsWith(".xml") -> aurisysConfigs += file
                name.contains("AudioParamOptions") && name.endsWith(".xml") -> audioParamOptions += file
                name.contains("backend_conf") && name.endsWith(".xml") -> backendConfs += file
                ACDB_REGEX.matches(file) -> acdbFiles += file
                name.startsWith("tfa") && name.endsWith(".cnt") -> tfaContainers += file
                name == "maximum_substreams" -> substreamsSysfs += file
                name == "high_perf_mode" || name == "impedance_detect_en" -> highPerfSysfs += file
            }
        }

        return AudioFileInventory(
            audioConfigs = audioConfigs.distinct().sorted(),
            deviceFeatures = deviceFeatures.distinct().sorted(),
            deviceFeaturesNew = deviceFeaturesNew.distinct().sorted(),
            volumeTables = volumeTables.distinct().sorted(),
            audioPolicies = audioPolicies.distinct().sorted(),
            mediaCodecs = mediaCodecs.distinct().sorted(),
            dolbyCodecs = dolbyCodecs.distinct().sorted(),
            ioPolicies = ioPolicies.distinct().sorted(),
            outputPolicies = outputPolicies.distinct().sorted(),
            resourceManagers = resourceManagers.distinct().sorted(),
            dolbyDax = dolbyDax.distinct().sorted(),
            mixerPaths = mixerPaths.distinct().sorted(),
            platformInfos = platformInfos.distinct().sorted(),
            audioEffectsConf = audioEffectsConf.distinct().sorted(),
            audioEffectsXml = audioEffectsXml.distinct().sorted(),
            micCharacteristics = micCharacteristics.distinct().sorted(),
            audioDevices = audioDevices.distinct().sorted(),
            aurisysConfigs = aurisysConfigs.distinct().sorted(),
            audioParamOptions = audioParamOptions.distinct().sorted(),
            backendConfs = backendConfs.distinct().sorted(),
            acdbFiles = acdbFiles.distinct().sorted(),
            tfaContainers = tfaContainers.distinct().sorted(),
            substreamsSysfs = substreamsSysfs.distinct().sorted(),
            highPerfSysfs = highPerfSysfs.distinct().sorted(),
        )
    }
}
