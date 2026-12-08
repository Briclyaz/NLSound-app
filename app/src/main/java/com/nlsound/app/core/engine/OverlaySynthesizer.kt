package com.nlsound.app.core.engine

import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.core.hardware.DeviceProfilesCatalog
import com.nlsound.app.core.hardware.TinymixRule
import com.nlsound.app.core.patcher.AudioPatchFunctions
import com.nlsound.app.core.patcher.TfaCntPatcher
import com.nlsound.app.core.patcher.XmlBalanceValidator
import com.nlsound.app.core.patcher.sha256Hex

data class SynthesizedFile(
    val originalPath: String,
    val overlayRelPath: String,
    val isExtraPartition: Boolean,
    val originalBytes: ByteArray,
    val patchedBytes: ByteArray,
    val isBinary: Boolean,
    val action: String, // "PATCHED", "ZEROED_ACDB", "PREPATCHED_ACDB", "BINARY_TFA"
    val xmlValidated: Boolean = true,
    val warning: String? = null,
) {
    val stockSha256: String by lazy { originalBytes.sha256Hex() }
    val newSha256: String by lazy { patchedBytes.sha256Hex() }
}

data class SynthesizedState(
    val config: TweakConfig,
    val files: Map<String, SynthesizedFile>, // keyed by originalPath
    val systemProps: LinkedHashMap<String, String>,
    val tinymixRules: List<TinymixRule>,
    val sysfsWrites: LinkedHashMap<String, String>,
    val packagesToDisable: Set<String>,
    val warnings: List<String>,
)

/**
 * Pure declarative synthesizer: given pristine stock original files and a target [TweakConfig],
 * produces the exact resulting overlay files, properties, ALSA controls, sysfs writes, and
 * package disable set. Eliminates stacked-sed drift and race conditions completely.
 */
class OverlaySynthesizer {

    suspend fun synthesize(
        rawConfig: TweakConfig,
        hw: DeviceHardwareProfile,
        catalog: DeviceProfilesCatalog,
        readStockBytes: suspend (String) -> ByteArray?,
        prePatchedAcdbFiles: Map<String, ByteArray> = emptyMap(),
    ): SynthesizedState {
        val config = rawConfig.sanitizedForHardware(hw)
        val inv = hw.inventory
        val warnings = mutableListOf<String>()

        // Mutable working map of text files that get touched by one or more steps
        val originalTextCache = LinkedHashMap<String, String>()
        val workingText = LinkedHashMap<String, String>()

        suspend fun loadText(path: String): String? {
            workingText[path]?.let { return it }
            val bytes = readStockBytes(path) ?: return null
            val text = bytes.toString(Charsets.UTF_8)
            originalTextCache[path] = text
            workingText[path] = text
            return text
        }

        suspend fun editText(path: String, transform: (String) -> String) {
            val current = loadText(path) ?: return
            val updated = transform(current)
            workingText[path] = updated
        }

        // Step 01: Volume curves
        if (config.volumeSteps != VolumeStepsOption.STOCK && !hw.isVolumeStepsProtected) {
            for (f in (inv.volumeTables + inv.audioPolicies).distinct()) {
                editText(f) { AudioPatchFunctions.patchVolumeTables(it, hw) }
            }
        }

        // Step 02: Hardware mixer volume (RX)
        config.mediaVolumeGain.level?.let { level ->
            for (f in inv.mixerPaths) {
                editText(f) { AudioPatchFunctions.patchMixerMediaVolume(it, level) }
            }
        }

        // Step 03: Mic sensitivity (DEC)
        config.micSensitivityGain.level?.let { level ->
            for (f in inv.mixerPaths) {
                editText(f) { AudioPatchFunctions.patchMixerMicVolume(it, level) }
            }
        }

        // Step 04: Bit depth
        if (config.bitDepth != BitDepthOption.STOCK) {
            val bitWidth = config.bitDepth.bitWidth!!
            for (f in inv.platformInfos) {
                editText(f) { AudioPatchFunctions.patchPlatformInfoBitDepth(it, bitWidth) }
            }
            for (f in inv.resourceManagers) {
                editText(f) { AudioPatchFunctions.patchResourceManagerBitDepth(it, config.bitDepth, hw) }
            }
            for (f in inv.audioPolicies) {
                editText(f) { AudioPatchFunctions.patchAudioPolicyBitDepth(it, config.bitDepth, hw) }
            }
            for (f in inv.backendConfs) {
                editText(f) { AudioPatchFunctions.patchBackendConfBitDepth(it, bitWidth) }
            }
            for (f in inv.audioConfigs) {
                editText(f) { AudioPatchFunctions.patchAudioConfigsBitDepth(it, bitWidth) }
            }
            for (f in (inv.ioPolicies + inv.outputPolicies).distinct()) {
                editText(f) { AudioPatchFunctions.patchIoPolicyBitDepth(it, config.bitDepth) }
            }
        }

        // Step 05: Sample rate
        config.sampleRate.hz?.let { hz ->
            for (f in inv.platformInfos) {
                editText(f) { AudioPatchFunctions.patchPlatformInfoSampleRate(it, hz) }
            }
            for (f in inv.resourceManagers) {
                editText(f) { AudioPatchFunctions.patchResourceManagerSampleRate(it, hz, hw) }
            }
            for (f in inv.audioPolicies) {
                editText(f) { AudioPatchFunctions.patchAudioPolicySampleRate(it, hz) }
            }
            for (f in inv.backendConfs) {
                editText(f) { AudioPatchFunctions.patchBackendConfSampleRate(it, hz) }
            }
            for (f in (inv.ioPolicies + inv.outputPolicies).distinct()) {
                editText(f) { AudioPatchFunctions.patchIoPolicySampleRate(it, hz) }
            }
        }

        // Step 06: Disable DRC & Limiters
        val sysfsWrites = LinkedHashMap<String, String>()
        if (config.disableLimitersAndDrc) {
            for (f in inv.platformInfos) {
                editText(f) { AudioPatchFunctions.patchPlatformInfoDrc(it, config) }
            }
            for (f in inv.resourceManagers) {
                editText(f) { AudioPatchFunctions.patchResourceManagerDrc(it, config, hw) }
            }
            for (f in inv.audioPolicies) {
                editText(f) { AudioPatchFunctions.patchAudioPolicyDrc(it) }
            }
            for (f in inv.audioConfigs) {
                editText(f) { AudioPatchFunctions.patchAudioConfigsDrc(it, hw) }
            }
            for (f in inv.mediaCodecs) {
                editText(f) { AudioPatchFunctions.patchMediaCodecsDrc(it) }
            }
            for (f in inv.micCharacteristics) {
                editText(f) { AudioPatchFunctions.patchMicCharacteristicsDrc(it) }
            }
            for (f in inv.aurisysConfigs) {
                editText(f) { AudioPatchFunctions.patchAurisysConfigDrc(it) }
            }
            for (f in inv.audioDevices) {
                editText(f) { AudioPatchFunctions.patchAudioDeviceDrc(it) }
            }
            for (f in inv.audioParamOptions) {
                editText(f) { AudioPatchFunctions.patchAudioParamOptionsDrc(it) }
            }
            for (f in inv.mixerPaths) {
                editText(f) { AudioPatchFunctions.patchMixerPathsDrc(it) }
            }
            for (p in inv.substreamsSysfs) {
                sysfsWrites[p] = "4096"
            }
            for (p in inv.highPerfSysfs) {
                sysfsWrites[p] = "1"
            }
        }

        // Step 07: Vendor Hi-Fi features (ordered cleanly BEFORE Step 12 to avoid shell race bug)
        if (config.unlockVendorFeatures) {
            for (f in inv.deviceFeatures) {
                editText(f) { AudioPatchFunctions.patchVendorDeviceFeatures(it) }
            }
            for (f in inv.deviceFeaturesNew) {
                editText(f) { AudioPatchFunctions.patchProAudioFeature(it) }
            }
        }

        // Step 08: Headphone HPF 4Hz & Analog
        if (config.headphoneHpf4Hz) {
            for (f in inv.mixerPaths) {
                editText(f) { AudioPatchFunctions.patchMixerPathsHpfAndAnalog(it, hw) }
            }
        }

        // Step 11: Direct PCM routing
        if (config.directPcmRouting) {
            for (f in (inv.ioPolicies + inv.outputPolicies).distinct()) {
                editText(f) { AudioPatchFunctions.patchIoPolicyDirectPcm(it) }
            }
        }

        // Step 12: System Audio Effects Policy
        val packagesToDisable = LinkedHashSet<String>()
        if (config.effectsPolicy != EffectsPolicyOption.STOCK) {
            for (f in inv.deviceFeatures) {
                editText(f) { AudioPatchFunctions.patchDeviceFeaturesDisableDolby(it) }
            }
            when (config.effectsPolicy) {
                EffectsPolicyOption.PARTIAL -> {
                    for (f in inv.audioEffectsXml) {
                        editText(f) { AudioPatchFunctions.patchAudioEffectsXmlPartial(it) }
                    }
                }

                EffectsPolicyOption.DISABLE_ALL -> {
                    packagesToDisable.addAll(AudioPatchFunctions.DISABLE_ALL_EFFECT_PACKAGES)
                    for (f in inv.audioEffectsXml) {
                        editText(f) { AudioPatchFunctions.patchAudioEffectsXmlFull(it) }
                    }
                    for (f in inv.audioEffectsConf) {
                        editText(f) { AudioPatchFunctions.patchAudioEffectsConfFull(it) }
                    }
                }

                EffectsPolicyOption.STOCK -> Unit
            }
        }

        // Step 13: Hardware tinymix rules + sync into mixer_paths
        val tinymixRules: List<TinymixRule> = AudioPatchFunctions.resolveTinymixRules(config, hw, catalog)
        if (tinymixRules.isNotEmpty()) {
            for (f in inv.mixerPaths) {
                editText(f) { AudioPatchFunctions.applyTinymixToMixerPaths(it, tinymixRules) }
            }
        }

        // Step 14: Dolby Atmos Tuning
        if (config.dolbyAtmosTuning && config.effectsPolicy != EffectsPolicyOption.DISABLE_ALL) {
            for (f in inv.dolbyCodecs) {
                editText(f) { AudioPatchFunctions.patchDolbyCodecs(it) }
            }
            for (f in inv.dolbyDax) {
                editText(f) { AudioPatchFunctions.patchDolbyDax(it, hw) }
            }
        }

        // USB DAC Mic Fix
        if (config.usbDacMicFix) {
            for (f in inv.audioPolicies) {
                editText(f) { AudioPatchFunctions.patchUsbMicFix(it) }
            }
        }

        // Validate and collect changed text files
        val synthesizedFiles = LinkedHashMap<String, SynthesizedFile>()
        for ((path, patchedText) in workingText) {
            val origText = originalTextCache[path] ?: continue
            if (patchedText == origText) continue

            val isXml = path.endsWith(".xml", ignoreCase = true)
            val validation = if (isXml) XmlBalanceValidator.validate(patchedText) else null
            if (validation != null && !validation.isValid) {
                warnings += "$path: skipped due to XML validation error (${validation.errorMessage})"
                continue
            }

            val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(path)
            synthesizedFiles[path] = SynthesizedFile(
                originalPath = path,
                overlayRelPath = relOverlay,
                isExtraPartition = isExtra,
                originalBytes = origText.toByteArray(Charsets.UTF_8),
                patchedBytes = patchedText.toByteArray(Charsets.UTF_8),
                isBinary = false,
                action = "PATCHED",
                xmlValidated = validation?.isValid ?: true,
            )
        }

        // Binary TFA98xx container patching (triggered when TFA98XX ANA Volume is in tinymix rules)
        val tfaAnaVal = tinymixRules.firstOrNull { it.control == "TFA98XX ANA Volume" }?.value?.toIntOrNull()
        if (tfaAnaVal != null) {
            for (cntPath in inv.tfaContainers) {
                val origBytes = readStockBytes(cntPath) ?: continue
                val res = TfaCntPatcher.patch(origBytes, tfaAnaVal)
                if (res.modified) {
                    val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(cntPath)
                    synthesizedFiles[cntPath] = SynthesizedFile(
                        originalPath = cntPath,
                        overlayRelPath = relOverlay,
                        isExtraPartition = isExtra,
                        originalBytes = origBytes,
                        patchedBytes = res.patchedBytes,
                        isBinary = true,
                        action = "BINARY_TFA",
                        xmlValidated = true,
                    )
                }
            }
        }

        // Step 15: ACDB files (zeroing or pre-patched archive entries)
        when (config.acdbMode) {
            AcdbModeOption.ZERO_BASIC, AcdbModeOption.ZERO_GENERAL, AcdbModeOption.ZERO_SPEAKER -> {
                val filterRegex = when (config.acdbMode) {
                    AcdbModeOption.ZERO_BASIC -> Regex("""(Headset_cal|Hdmi_cal|Bluetooth_cal)\.acdb$""")
                    AcdbModeOption.ZERO_GENERAL -> Regex("""(Headset_cal|Hdmi_cal|Bluetooth_cal|General_cal|Global_cal)\.acdb$""")
                    AcdbModeOption.ZERO_SPEAKER -> Regex("""(Headset_cal|Hdmi_cal|Bluetooth_cal|General_cal|Speaker_cal|Global_cal)\.acdb$""")
                }
                for (acdbPath in inv.acdbFiles.filter { filterRegex.containsMatchIn(it) }) {
                    val origBytes = readStockBytes(acdbPath) ?: ByteArray(0)
                    val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(acdbPath)
                    synthesizedFiles[acdbPath] = SynthesizedFile(
                        originalPath = acdbPath,
                        overlayRelPath = relOverlay,
                        isExtraPartition = isExtra,
                        originalBytes = origBytes,
                        patchedBytes = ByteArray(0),
                        isBinary = true,
                        action = "ZEROED_ACDB",
                    )
                }
            }

            AcdbModeOption.PREPATCHED_GITHUB -> {
                for ((entryName, bytes) in prePatchedAcdbFiles) {
                    val cleanName = entryName.trimStart('/')
                    val targetPath = "/vendor/etc/acdbdata/$cleanName"
                    val origBytes = readStockBytes(targetPath) ?: ByteArray(0)
                    val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(targetPath)
                    synthesizedFiles[targetPath] = SynthesizedFile(
                        originalPath = targetPath,
                        overlayRelPath = relOverlay,
                        isExtraPartition = isExtra,
                        originalBytes = origBytes,
                        patchedBytes = bytes,
                        isBinary = true,
                        action = "PREPATCHED_ACDB",
                    )
                }
            }

            AcdbModeOption.STOCK -> Unit
        }

        val systemProps = AudioPatchFunctions.synthesizeSystemProps(config, hw)

        return SynthesizedState(
            config = config,
            files = synthesizedFiles,
            systemProps = systemProps,
            tinymixRules = tinymixRules,
            sysfsWrites = sysfsWrites,
            packagesToDisable = packagesToDisable,
            warnings = warnings,
        )
    }
}
