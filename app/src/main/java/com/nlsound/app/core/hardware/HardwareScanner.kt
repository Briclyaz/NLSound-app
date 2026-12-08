package com.nlsound.app.core.hardware

import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.shellQuote

class HardwareScanner(
    private val profileRepository: DeviceProfileRepository,
) {
    suspend fun scan(shell: RootShell): DeviceHardwareProfile {
        var device = shell.getProp("ro.product.device")
        if (device.isBlank() || device == "mivendor") {
            device = shell.getProp("ro.product.odm.device")
            if (device.isBlank()) {
                device = shell.getProp("ro.product.vendor.device")
            }
        }
        if (device.isBlank()) device = "unknown"

        val manufacturer = shell.getProp("ro.product.manufacturer")
        val brand = shell.getProp("ro.product.brand")
        val vendorManufacturer = shell.getProp("ro.product.vendor.manufacturer")
        val model = shell.getProp("ro.product.model")
        val androidRelease = shell.getProp("ro.build.version.release")
        val socPlatform = shell.getProp("ro.board.platform")
        val hardware = shell.getProp("ro.hardware")

        val isOplus = shell.getProp("ro.build.version.oplusrom").isNotBlank() ||
            shell.getProp("ro.build.version.opporom").isNotBlank() ||
            shell.getProp("ro.separate.soft").isNotBlank() ||
            Regex("^(OP|PGEM|RE|OnePlus|RMX)", RegexOption.IGNORE_CASE).containsMatchIn(device)

        val isMtk = hardware.startsWith("mt", ignoreCase = true) ||
            socPlatform.startsWith("mt", ignoreCase = true)

        val isXiaomi = shell.getProp("ro.miui.ui.version.name").isNotBlank() ||
            shell.getProp("ro.mi.os.version.name").isNotBlank() ||
            Regex("(xiaomi|redmi|poco)", RegexOption.IGNORE_CASE)
                .containsMatchIn("$manufacturer $brand $vendorManufacturer")

        val isSamsung = manufacturer.contains("samsung", ignoreCase = true) ||
            brand.contains("samsung", ignoreCase = true)
        val isPixel = manufacturer.equals("Google", ignoreCase = true) &&
            brand.equals("google", ignoreCase = true)

        val romFamily = when {
            isOplus -> RomFamily.OPLUS_BBK
            isXiaomi -> RomFamily.XIAOMI_HYPEROS
            isSamsung -> RomFamily.SAMSUNG_ONEUI
            isPixel -> RomFamily.GOOGLE_PIXEL
            else -> RomFamily.AOSP_GENERIC
        }

        // Probe active physical hardware buses (I2C, SoundWire, ALSA)
        val activeI2c = shell.exec(
            "(cat /sys/bus/i2c/devices/*/name 2>/dev/null; ls -d /sys/bus/i2c/drivers/*/[0-9]*-* 2>/dev/null)"
        ).outputText

        val activeSdw = shell.exec(
            "(ls -d /sys/bus/soundwire/drivers/*/*sdw* 2>/dev/null; cat /sys/bus/soundwire/devices/*/modalias 2>/dev/null)"
        ).outputText

        val tm = shellQuote(shell.tinymixPath)
        val activeAlsa = shell.exec(
            "($tm -D 0 2>/dev/null; $tm 2>/dev/null) | grep -iE '(cs35l|tfa98|tas25|aw88|wsa88|wcd93|ess|ak4)'"
        ).outputText

        val i2cAlsa = "$activeI2c\n$activeAlsa"

        val (ampVendor, ampChip) = detectAmplifier(activeI2c, activeSdw, i2cAlsa)
        val (codecVendor, codecChip) = detectCodec(activeSdw, i2cAlsa, device, isOplus)

        val inventory = scanAudioFiles(shell, device)
        val matchedProfile = profileRepository.findProfileForDevice(device)
        val supportsPrePatchedAcdb = profileRepository.isPrePatchedAcdbSupported(device)

        return DeviceHardwareProfile(
            deviceCodename = device,
            manufacturer = manufacturer,
            model = model,
            androidRelease = androidRelease,
            socPlatform = socPlatform,
            hardware = hardware,
            romFamily = romFamily,
            isMtk = isMtk,
            isXiaomi = isXiaomi,
            isOplus = isOplus,
            ampVendor = ampVendor,
            ampChip = ampChip,
            codecVendor = codecVendor,
            codecChip = codecChip,
            inventory = inventory,
            matchedTinymixProfileId = matchedProfile?.id,
            supportsPrePatchedAcdb = supportsPrePatchedAcdb,
        )
    }

    private fun detectAmplifier(
        activeI2c: String,
        activeSdw: String,
        i2cAlsa: String,
    ): Pair<AmpVendor, ChipInfo?> {
        return when {
            i2cAlsa.contains("cs35l", ignoreCase = true) -> {
                val chip = Regex("cs35l[0-9]{2}", RegexOption.IGNORE_CASE)
                    .find(i2cAlsa)?.value?.uppercase() ?: "CS35L41"
                AmpVendor.CIRRUS to ChipInfo("Cirrus Logic", chip)
            }

            Regex("tfa9|tfa98", RegexOption.IGNORE_CASE).containsMatchIn(i2cAlsa) -> {
                val chip = Regex("tfa9[0-9]{3}", RegexOption.IGNORE_CASE)
                    .find(i2cAlsa)?.value?.uppercase() ?: "TFA9873"
                AmpVendor.TFA to ChipInfo("NXP / Goodix", chip)
            }

            activeSdw.contains("wsa88", ignoreCase = true) -> {
                val chip = Regex("wsa88[0-9a-z]{2}", RegexOption.IGNORE_CASE)
                    .find(activeSdw)?.value?.uppercase() ?: "WSA8835"
                AmpVendor.WSA to ChipInfo("Qualcomm SmartPA", chip)
            }

            i2cAlsa.contains("tas25", ignoreCase = true) -> {
                val chip = Regex("tas25[0-9]{2}", RegexOption.IGNORE_CASE)
                    .find(i2cAlsa)?.value?.uppercase() ?: "TAS25xx"
                AmpVendor.TAS to ChipInfo("Texas Instruments", chip)
            }

            activeI2c.contains("aw88", ignoreCase = true) -> {
                val chip = Regex("aw88[0-9]{3}", RegexOption.IGNORE_CASE)
                    .find(activeI2c)?.value?.uppercase() ?: "AW88xx"
                AmpVendor.AWINIC to ChipInfo("Awinic", chip)
            }

            i2cAlsa.contains("max98", ignoreCase = true) -> {
                val chip = Regex("max98[0-9]{3}", RegexOption.IGNORE_CASE)
                    .find(i2cAlsa)?.value?.uppercase() ?: "MAX98xxx"
                AmpVendor.MAXIM to ChipInfo("Maxim Integrated", chip)
            }

            else -> AmpVendor.NONE to null
        }
    }

    private fun detectCodec(
        activeSdw: String,
        i2cAlsa: String,
        device: String,
        isOplus: Boolean,
    ): Pair<CodecVendor, ChipInfo?> {
        if (Regex("wcd9|0201", RegexOption.IGNORE_CASE).containsMatchIn(activeSdw) ||
            device == "ishtar" || device == "aurora" || isOplus
        ) {
            var chip = Regex("wcd93[0-9a-z]{2}", RegexOption.IGNORE_CASE)
                .find(activeSdw)?.value?.uppercase().orEmpty()
            if (chip.isBlank() || chip == "WCD938X") chip = "WCD9385"
            return CodecVendor.QUALCOMM_WCD to ChipInfo("Qualcomm", chip)
        }
        if (Regex("es92|sabre", RegexOption.IGNORE_CASE).containsMatchIn(i2cAlsa)) {
            return CodecVendor.ESS_SABRE to ChipInfo("ESS", "Sabre DAC")
        }
        if (Regex("ak437|ak449", RegexOption.IGNORE_CASE).containsMatchIn(i2cAlsa)) {
            return CodecVendor.AKM to ChipInfo("AKM", "Velvet Sound DAC")
        }
        return CodecVendor.INTEGRATED_SOC to null
    }

    private suspend fun scanAudioFiles(shell: RootShell, device: String): AudioFileInventory {
        val findCmd = """
            SEARCH_DIRS=""
            for d in /system /vendor /system_ext /mi_ext /product /odm /my_product; do
              [ -d "${'$'}d" ] && SEARCH_DIRS="${'$'}SEARCH_DIRS ${'$'}d/"
            done
            find -H ${'$'}SEARCH_DIRS \
              \( -path "*/lib" -o -path "*/lib64" -o -path "*/framework" -o -path "*/fonts" -o -path "*/bin" \) -prune -o \
              \( -type f -o -type l \) \( -name "*.xml" -o -name "*.conf" -o -name "*.acdb" \) -print 2>/dev/null
            if [ -d /sys/module ]; then
              find /sys/module -maxdepth 3 -type f \( -name "maximum_substreams" -o -name "high_perf_mode" -o -name "impedance_detect_en" \) -print 2>/dev/null
            fi
            for c_p in /odm/firmware/tfa*.cnt /vendor/firmware/tfa*.cnt /vendor/firmware/tfa/tfa*.cnt; do
              [ -f "${'$'}c_p" ] && echo "${'$'}c_p"
            done
        """.trimIndent()

        val rawLines = shell.exec(findCmd).stdout
            .map { it.trim().replace("//", "/") }
            .filter { it.startsWith("/") }
            .distinct()
            .sorted()

        return categorizeDiscoveredPaths(rawLines, device)
    }

    companion object {
        private val OPLUS_FEATURE_REGEX = Regex(
            ".*/(oplus\\.product\\.features?.*|realme_product_rom_(oplus_)?feature.*|oplus_feature_config|com\\.(oplus|oppo|realme)\\.features.*|com\\.oplus\\.(app-features|oplus-feature))\\.xml$"
        )
        private val GENERIC_FEATURES_REGEX = Regex(
            ".*/(DeviceFeatures|handheld_core_hardware|platform|android\\.hardware\\.audio\\.pro)\\.xml$"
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

        fun categorizeDiscoveredPaths(paths: List<String>, device: String): AudioFileInventory {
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

            for (file in paths) {
                val name = file.substringAfterLast('/')
                when {
                    name.startsWith("audio_configs") && name.endsWith(".xml") -> audioConfigs += file
                    name == "$device.xml" || OPLUS_FEATURE_REGEX.matches(file) -> deviceFeatures += file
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
                audioConfigs = audioConfigs,
                deviceFeatures = deviceFeatures,
                deviceFeaturesNew = deviceFeaturesNew,
                volumeTables = volumeTables,
                audioPolicies = audioPolicies,
                mediaCodecs = mediaCodecs,
                dolbyCodecs = dolbyCodecs,
                ioPolicies = ioPolicies,
                outputPolicies = outputPolicies,
                resourceManagers = resourceManagers,
                dolbyDax = dolbyDax,
                mixerPaths = mixerPaths,
                platformInfos = platformInfos,
                audioEffectsConf = audioEffectsConf,
                audioEffectsXml = audioEffectsXml,
                micCharacteristics = micCharacteristics,
                audioDevices = audioDevices,
                aurisysConfigs = aurisysConfigs,
                audioParamOptions = audioParamOptions,
                backendConfs = backendConfs,
                acdbFiles = acdbFiles,
                tfaContainers = tfaContainers,
                substreamsSysfs = substreamsSysfs,
                highPerfSysfs = highPerfSysfs,
            )
        }
    }
}
