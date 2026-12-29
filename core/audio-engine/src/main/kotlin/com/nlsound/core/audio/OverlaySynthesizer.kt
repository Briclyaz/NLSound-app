package com.nlsound.core.audio

import com.nlsound.core.audio.acdb.AcdbContainerParser
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.awinic.AcdbAwinicSktuneBridge
import com.nlsound.core.audio.acdb.tfa.AcdbTfaSpeakerBoostBridge
import com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome
import com.nlsound.core.smartpa.adapter.AmpEngineRegistry

data class SynthesizedFile(
    val originalPath: String,
    val overlayRelPath: String,
    val isExtraPartition: Boolean,
    val originalBytes: ByteArray,
    val patchedBytes: ByteArray,
    val isBinary: Boolean,
    val action: String, // "PATCHED", "ZEROED_ACDB", "PREPATCHED_ACDB", "DECLARATIVE_ACDB", "BINARY_TFA"
    val xmlValidated: Boolean = true,
    val warning: String? = null,
    val binarySummaryDiff: String = "",
) {
    val stockSha256: String by lazy { originalBytes.sha256Hex() }
    val newSha256: String by lazy { patchedBytes.sha256Hex() }
}

data class SynthesizedState(
    val config: TweakConfig,
    val files: Map<String, SynthesizedFile>,
    val systemProps: LinkedHashMap<String, String>,
    val propDecisions: List<PropDecisionRecord> = emptyList(),
    val tinymixRules: List<TinymixRule>,
    val sysfsWrites: LinkedHashMap<String, String>,
    val packagesToDisable: Set<String>,
    val warnings: List<String>,
)

/**
 * Pure declarative synthesizer: given pristine stock original files, live hardware capabilities,
 * and target [TweakConfig], deterministically synthesizes overlay files, props, dynamic ALSA rules,
 * sysfs writes, and effect packages to disable.
 */
class OverlaySynthesizer {

    suspend fun synthesize(
        rawConfig: TweakConfig,
        hw: DeviceHardwareProfile,
        expertMode: Boolean = true,
        readStockBytes: suspend (String) -> ByteArray?,
        prePatchedAcdbFiles: Map<String, ByteArray> = emptyMap(),
        readSysfsValue: suspend (String) -> String? = { null },
        mountEnv: MountEnvironment = MountEnvironment(),
    ): SynthesizedState {
        val config = rawConfig.sanitizedForHardware(hw, expertMode)
        val inv = hw.inventory
        val warnings = mutableListOf<String>()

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
            workingText[path] = transform(current)
        }

        // Volume curves
        if (config.volumeSteps != null && !hw.isVolumeStepsProtected) {
            for (f in (inv.volumeTables + inv.audioPolicies).distinct()) {
                editText(f) { AudioPatchFunctions.patchVolumeTables(it, hw) }
            }
        }

        // Hardware mixer volume (RX)
        config.mediaVolumeGain?.let { level ->
            for (f in inv.mixerPaths) {
                editText(f) { AudioPatchFunctions.patchMixerMediaVolume(it, level, hw.capabilities.rxVolumeControlNames) }
            }
        }

        // Mic sensitivity (DEC)
        config.micSensitivityGain?.let { level ->
            for (f in inv.mixerPaths) {
                editText(f) { AudioPatchFunctions.patchMixerMicVolume(it, level, hw.capabilities.micVolumeControlNames) }
            }
        }

        // Bit depth (per-route ground-truth aware)
        val pcmTruth = hw.capabilities.pcmTruth
        val wiredBit = config.resolvedBitDepthFor(PcmOutputRoute.WIRED, pcmTruth)
        val speakerBit = config.resolvedBitDepthFor(PcmOutputRoute.SPEAKER, pcmTruth)
        val usbBit = config.resolvedBitDepthFor(PcmOutputRoute.USB, pcmTruth)
        val hasAnyBitChange = wiredBit != BitDepthOption.STOCK ||
            speakerBit != BitDepthOption.STOCK ||
            usbBit != BitDepthOption.STOCK

        val wiredRate = config.resolvedSampleRateFor(PcmOutputRoute.WIRED, pcmTruth)
        val speakerRate = config.resolvedSampleRateFor(PcmOutputRoute.SPEAKER, pcmTruth)
        val usbRate = config.resolvedSampleRateFor(PcmOutputRoute.USB, pcmTruth)
        val hasAnyRateChange = wiredRate != SampleRateOption.STOCK ||
            speakerRate != SampleRateOption.STOCK ||
            usbRate != SampleRateOption.STOCK

        if (hasAnyBitChange) {
            val primaryBit = listOf(wiredBit, usbBit, speakerBit).firstOrNull { it != BitDepthOption.STOCK }!!
            val bitWidth = primaryBit.bitWidth!!
            val wiredMaxHz = pcmTruth.route(PcmOutputRoute.WIRED)?.maxSampleRate?.hz ?: 192000
            val speakerMaxHz = pcmTruth.route(PcmOutputRoute.SPEAKER)?.maxSampleRate?.hz ?: 48000
            val usbMaxHz = pcmTruth.route(PcmOutputRoute.USB)?.maxSampleRate?.hz ?: 192000
            for (f in inv.platformInfos) editText(f) { AudioPatchFunctions.patchPlatformInfoBitDepth(it, bitWidth) }
            for (f in inv.resourceManagers) editText(f) {
                AudioPatchFunctions.patchResourceManagerBitDepth(it, wiredBit = wiredBit, speakerBit = speakerBit, usbBit = usbBit)
            }
            for (f in inv.audioPolicies) editText(f) {
                AudioPatchFunctions.patchAudioPolicyBitDepth(
                    xml = it,
                    wiredBit = wiredBit,
                    speakerBit = speakerBit,
                    usbBit = usbBit,
                    wiredMaxHz = wiredMaxHz,
                    speakerMaxHz = speakerMaxHz,
                    usbMaxHz = usbMaxHz,
                    hw = hw,
                )
            }
            for (f in inv.backendConfs) editText(f) {
                AudioPatchFunctions.patchBackendConfBitDepth(
                    xml = it,
                    wiredBit = wiredBit,
                    speakerBit = speakerBit,
                    usbBit = usbBit,
                    hw = hw,
                )
            }
            for (f in inv.audioConfigs) editText(f) { AudioPatchFunctions.patchAudioConfigsBitDepth(it, bitWidth) }
            for (f in (inv.ioPolicies + inv.outputPolicies).distinct()) {
                editText(f) { AudioPatchFunctions.patchIoPolicyBitDepth(it, primaryBit) }
            }
        }

        // Sample rate (per-route ground-truth aware)
        if (hasAnyRateChange) {
            val wiredHz = wiredRate.hz
            val speakerHz = speakerRate.hz
            val usbHz = usbRate.hz
            val rawMixerHz = listOfNotNull(wiredHz, usbHz, speakerHz).maxOrNull()
            val dolbyMaxHz = hw.capabilities.halTruth.effectiveDolbySwMaxSampleRateHz
            val dolbyGuardActive = dolbyMaxHz != null &&
                !config.isDisableAllEffects &&
                !config.bypassDolbySampleRateGuard
            val mixerHz = if (dolbyGuardActive && rawMixerHz != null) {
                rawMixerHz.coerceAtMost(dolbyMaxHz)
            } else {
                rawMixerHz
            }
            val primaryHz = rawMixerHz ?: wiredHz ?: usbHz ?: speakerHz
            if (primaryHz != null) {
                for (f in inv.platformInfos) editText(f) { AudioPatchFunctions.patchPlatformInfoSampleRate(it, primaryHz) }
                for (f in (inv.ioPolicies + inv.outputPolicies).distinct()) {
                    editText(f) { AudioPatchFunctions.patchIoPolicySampleRate(it, primaryHz) }
                }
            }
            for (f in inv.backendConfs) editText(f) {
                AudioPatchFunctions.patchBackendConfSampleRate(
                    xml = it,
                    wiredHz = wiredHz,
                    speakerHz = speakerHz,
                    usbHz = usbHz,
                    hw = hw,
                )
            }
            for (f in inv.resourceManagers) editText(f) {
                AudioPatchFunctions.patchResourceManagerSampleRate(it, wiredHz = wiredHz, speakerHz = speakerHz, usbHz = usbHz)
            }
            for (f in inv.audioPolicies) editText(f) {
                AudioPatchFunctions.patchAudioPolicySampleRate(
                    xml = it,
                    wiredHz = wiredHz,
                    speakerHz = speakerHz,
                    usbHz = usbHz,
                    mixerHz = mixerHz,
                )
            }
        }

        // 1. Pure DRC, Companders & Hardware Limiters
        if (config.disableLimitersAndDrc) {
            for (f in inv.audioPolicies) editText(f) { AudioPatchFunctions.patchAudioPolicyDrc(it) }
            for (f in inv.mixerPaths) editText(f) { AudioPatchFunctions.patchMixerPathsDrc(it) }
            for (f in inv.audioParamOptions) editText(f) { AudioPatchFunctions.patchAudioParamOptionsDrc(it) }
        }

        // 2. Separate Toggle: PAL / SmartPA Battery & Thermal Power Throttling
        val halTruth = hw.capabilities.halTruth
        if (config.disablePalPowerThrottling) {
            for (f in inv.resourceManagers) editText(f) { AudioPatchFunctions.patchResourceManagerPowerThrottling(it, halTruth) }
        }

        // 3. Separate Toggle: HAL Hi-Fi, Native 44.1 kHz, Hardware Offload & Kernel Audio Sysfs
        val sysfsWrites = LinkedHashMap<String, String>()
        if (config.enableHalHifiAndOffload) {
            for (f in inv.platformInfos) editText(f) { AudioPatchFunctions.patchPlatformInfoHifi(it, config, halTruth) }
            for (f in inv.resourceManagers) editText(f) { AudioPatchFunctions.patchResourceManagerHifiAndOffload(it, config, halTruth) }
            for (f in inv.audioConfigs) editText(f) { AudioPatchFunctions.patchAudioConfigsHifi(it, hw) }
            // Never overlay media_codecs_*audio.xml or microphone_characteristics*.xml:
            // modifying MediaCodec limits or microphone array metadata breaks stock Camera / MediaRecorder.
            for (f in inv.aurisysConfigs) editText(f) { AudioPatchFunctions.patchAurisysConfigHifi(it) }
            for (f in inv.audioDevices) editText(f) { AudioPatchFunctions.patchAudioDeviceHifi(it) }
            for (f in inv.audioParamOptions) editText(f) { AudioPatchFunctions.patchAudioParamOptionsHifi(it) }
            // Never write blind: only bump maximum_substreams above the node's CURRENT value,
            // so an already-higher bound (or a node whose semantics differ per kernel) is kept.
            val maxSubstreamsTarget = 4096
            for (p in inv.substreamsSysfs) {
                val current = readSysfsValue(p)?.trim()?.toIntOrNull()
                if (current == null || current < maxSubstreamsTarget) sysfsWrites[p] = maxSubstreamsTarget.toString()
            }
            for (p in inv.highPerfSysfs) sysfsWrites[p] = "1"
        }

        // Vendor Hi-Fi features
        if (config.unlockVendorFeatures) {
            for (f in inv.deviceFeatures) editText(f) { AudioPatchFunctions.patchVendorDeviceFeatures(it, hw) }
            if (halTruth.hasFeatureAudioPro != true) {
                for (f in inv.deviceFeaturesNew) editText(f) { AudioPatchFunctions.patchProAudioFeature(it) }
            }
        }

        // Strictly Headphone HPF 4Hz (RX* HPF cut off)
        if (config.headphoneHpf4Hz) {
            for (f in inv.mixerPaths) editText(f) { AudioPatchFunctions.patchMixerPathsHpf4Hz(it, hw) }
        }

        // Separate Toggle: Codec Hi-Fi Analog Mode & SmartPA Mixer Tuning
        if (config.headphoneAnalogHifi) {
            for (f in inv.mixerPaths) editText(f) { AudioPatchFunctions.patchMixerPathsAnalogHifi(it, hw) }
        }

        // Direct PCM routing
        if (config.directPcmRouting && halTruth.readsIoPolicyConf) {
            for (f in (inv.ioPolicies + inv.outputPolicies).distinct()) {
                editText(f) { AudioPatchFunctions.patchIoPolicyDirectPcm(it) }
            }
        }

        // System Audio Effects Policy (granular Spatializer & OEM DSP removal preserve Dolby; DISABLE_ALL disables everything incl. Dolby)
        val packagesToDisable = LinkedHashSet<String>()
        if (config.isDisableAllEffects) {
            for (f in inv.deviceFeatures) editText(f) { AudioPatchFunctions.patchDeviceFeaturesDisableDolby(it) }
            for (f in inv.mixerPaths) editText(f) { AudioPatchFunctions.patchMixerPathsDisableDolbyDs2(it) }
            packagesToDisable.addAll(hw.capabilities.installedEffectPackages)
            for (f in inv.audioEffectsXml) editText(f) { AudioPatchFunctions.patchAudioEffectsXmlFull(it) }
            for (f in inv.audioEffectsConf) editText(f) { AudioPatchFunctions.patchAudioEffectsConfFull(it) }
        } else {
            if (config.effectiveDisableSpatializer) {
                for (f in inv.audioEffectsXml) editText(f) { AudioPatchFunctions.patchAudioEffectsXmlSpatializer(it) }
            }
            if (config.effectiveDisableOemEffects) {
                for (f in inv.audioEffectsXml) editText(f) { AudioPatchFunctions.patchAudioEffectsXmlPartial(it) }
            }
        }

        // Dynamic ALSA tinymix rules + sync primary card rules into mixer_paths
        val tinymixRules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(config, hw)
        val primaryCardId = hw.activeAlsaCardId.toIntOrNull() ?: 0
        val primaryMixerRules = tinymixRules.filter { it.cardId == primaryCardId }
        val customPrimaryControls = config.customTinymixRules
            .filter { it.cardId == primaryCardId }
            .mapTo(HashSet()) { it.control }
        if (primaryMixerRules.isNotEmpty()) {
            for (f in inv.mixerPaths) {
                editText(f) {
                    AudioPatchFunctions.applyTinymixToMixerPaths(
                        xml = it,
                        rules = primaryMixerRules,
                        allowDowngradeControls = customPrimaryControls,
                    )
                }
            }
        }

        // USB DAC Mic Fix
        if (config.usbDacMicFix) {
            for (f in inv.audioPolicies) editText(f) { AudioPatchFunctions.patchUsbMicFix(it) }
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

            val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(path, mountEnv)
            synthesizedFiles[path] = SynthesizedFile(
                originalPath = path,
                overlayRelPath = relOverlay,
                isExtraPartition = isExtra,
                originalBytes = origText.toByteArray(Charsets.UTF_8),
                patchedBytes = patchedText.toByteArray(Charsets.UTF_8),
                isBinary = false,
                action = FilePatchAction.PATCHED,
                xmlValidated = validation?.isValid ?: true,
            )
        }

        // Declarative SmartPA recipe (live ALSA/sysfs overrides + binary firmware ops)
        val smartPaRecipe = config.smartPaRecipe?.normalized()?.takeIf { it.hasActiveOperations }
        val effectiveTinymixRules = if (smartPaRecipe != null && smartPaRecipe.liveControls.isNotEmpty()) {
            val merged = LinkedHashMap<String, TinymixRule>()
            for (rule in tinymixRules) merged[rule.control] = rule
            for (lc in smartPaRecipe.liveControls) {
                merged[lc.controlName] = TinymixRule(
                    control = lc.controlName,
                    value = lc.value,
                    cardId = lc.cardId,
                )
            }
            merged.values.toList()
        } else {
            tinymixRules
        }
        val effectiveSysfsWrites = if (smartPaRecipe != null && smartPaRecipe.sysfsOverrides.isNotEmpty()) {
            LinkedHashMap(sysfsWrites).also { map ->
                for (so in smartPaRecipe.sysfsOverrides) {
                    map[so.path] = so.value
                }
            }
        } else {
            sysfsWrites
        }
        val smartPaSynthesizedPaths = HashSet<String>()
        if (smartPaRecipe != null && smartPaRecipe.hasBinaryOperations) {
            val targetPaths = smartPaRecipe.binaryOps
                .filter { it.enabled && it.targetPath.isNotBlank() && !it.targetPath.endsWith(".acdb", ignoreCase = true) }
                .map { it.targetPath }
                .distinct()
            for (targetPath in targetPaths) {
                val origBytes = readStockBytes(targetPath)
                if (origBytes == null) {
                    warnings += "$targetPath: skipped declarative SmartPA synthesis (stock baseline unavailable)"
                    continue
                }
                when (val outcome = AmpEngineRegistry.applyRecipeToFile(targetPath, origBytes, smartPaRecipe)) {
                    is AmpBinaryApplyOutcome.Applied -> {
                        outcome.warnings.forEach { w -> warnings += "$targetPath: $w" }
                        if (outcome.modified) {
                            val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(targetPath, mountEnv)
                            synthesizedFiles[targetPath] = SynthesizedFile(
                                originalPath = targetPath,
                                overlayRelPath = relOverlay,
                                isExtraPartition = isExtra,
                                originalBytes = origBytes,
                                patchedBytes = outcome.patchedBytes,
                                isBinary = true,
                                action = FilePatchAction.DECLARATIVE_SMARTPA,
                                binarySummaryDiff = outcome.summaryDiff,
                            )
                            smartPaSynthesizedPaths += targetPath
                        }
                    }
                    is AmpBinaryApplyOutcome.SkippedUnsupported -> {
                        warnings += "$targetPath: skipped declarative SmartPA patch (${outcome.reason})"
                    }
                    is AmpBinaryApplyOutcome.Failed -> {
                        warnings += "$targetPath: declarative SmartPA patch failed (${outcome.error})"
                    }
                }
            }
        }

        // Binary TFA98xx container patching
        val tfaAnaVal = effectiveTinymixRules.firstOrNull { it.control == "TFA98XX ANA Volume" }?.value?.toIntOrNull()
        if (tfaAnaVal != null) {
            for (cntPath in inv.tfaContainers) {
                if (cntPath in smartPaSynthesizedPaths) continue
                val origBytes = readStockBytes(cntPath) ?: continue
                val res = TfaCntPatcher.patch(origBytes, tfaAnaVal)
                if (res.modified) {
                    val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(cntPath, mountEnv)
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

        // ACDB files
        when (config.acdbMode) {
            AcdbModeOption.ZERO_BASIC, AcdbModeOption.ZERO_GENERAL, AcdbModeOption.ZERO_SPEAKER -> {
                val filterRegex = when (config.acdbMode) {
                    AcdbModeOption.ZERO_BASIC -> Regex("""(Headset_cal|Hdmi_cal|Bluetooth_cal)\.acdb$""")
                    AcdbModeOption.ZERO_GENERAL -> Regex("""(Headset_cal|Hdmi_cal|Bluetooth_cal|General_cal|Global_cal)\.acdb$""")
                    AcdbModeOption.ZERO_SPEAKER -> Regex("""(Headset_cal|Hdmi_cal|Bluetooth_cal|General_cal|Speaker_cal|Global_cal)\.acdb$""")
                }
                for (acdbPath in inv.acdbFiles.filter { filterRegex.containsMatchIn(it) }) {
                    val origBytes = readStockBytes(acdbPath) ?: ByteArray(0)
                    val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(acdbPath, mountEnv)
                    synthesizedFiles[acdbPath] = SynthesizedFile(
                        originalPath = acdbPath,
                        overlayRelPath = relOverlay,
                        isExtraPartition = isExtra,
                        originalBytes = origBytes,
                        patchedBytes = ByteArray(0),
                        isBinary = true,
                        action = FilePatchAction.ZEROED_ACDB,
                    )
                }
            }

            AcdbModeOption.PREPATCHED_GITHUB -> {
                for ((entryName, bytes) in prePatchedAcdbFiles) {
                    val targetPaths = resolvePrePatchedAcdbTargets(entryName, inv.acdbFiles)
                    for (targetPath in targetPaths) {
                        val origBytes = readStockBytes(targetPath) ?: ByteArray(0)
                        val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(targetPath, mountEnv)
                        synthesizedFiles[targetPath] = SynthesizedFile(
                            originalPath = targetPath,
                            overlayRelPath = relOverlay,
                            isExtraPartition = isExtra,
                            originalBytes = origBytes,
                            patchedBytes = bytes,
                            isBinary = true,
                            action = FilePatchAction.PREPATCHED_ACDB,
                        )
                    }
                }
            }

            AcdbModeOption.DECLARATIVE_RECIPE -> {
                val recipe = config.acdbRecipe
                val tunableAcdbPaths = inv.acdbFiles.filter { it.endsWith(".acdb", ignoreCase = true) }
                if (recipe != null && recipe.hasActiveOperations && tunableAcdbPaths.isNotEmpty()) {
                    val kvhTexts = mutableListOf<String>()
                    val usecaseKvTexts = mutableListOf<String>()
                    for (kvPath in inv.kvManagerXmls) {
                        val txt = readStockBytes(kvPath)?.toString(Charsets.UTF_8) ?: continue
                        if (kvPath.contains("usecase", ignoreCase = true)) {
                            usecaseKvTexts += txt
                        } else {
                            kvhTexts += txt
                        }
                    }
                    val platformTexts = inv.platformInfos.mapNotNull { p ->
                        originalTextCache[p] ?: readStockBytes(p)?.toString(Charsets.UTF_8)
                    }
                    val arDict = AcdbContainerParser.buildAudioReachDictionary(
                        kvh2XmlTexts = kvhTexts,
                        usecaseKvXmlTexts = usecaseKvTexts,
                    )
                    val legDict = AcdbContainerParser.buildLegacyDictionary(platformTexts)

                    for (acdbPath in tunableAcdbPaths) {
                        val origBytes = readStockBytes(acdbPath)
                        if (origBytes == null) {
                            warnings += "$acdbPath: skipped declarative ACDB synthesis (stock baseline unavailable)"
                            continue
                        }
                        when (
                            val outcome = AcdbRecipeEngine.applyToBytes(
                                stockBytes = origBytes,
                                recipe = recipe,
                                sourcePath = acdbPath,
                                audioReachDictionary = arDict,
                                legacyDictionary = legDict,
                            )
                        ) {
                            is AcdbRecipeApplyOutcome.Applied -> {
                                outcome.warnings.forEach { w -> warnings += "$acdbPath: $w" }
                                if (outcome.modified) {
                                    val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(acdbPath, mountEnv)
                                    val st = outcome.rebuildStats
                                    val summaryDiff = buildString {
                                        appendLine("@@ ACDB ${outcome.generation.name} Copy-on-Write Synthesis @@")
                                        if (recipe.name.isNotBlank()) {
                                            appendLine(" recipe: ${recipe.name}")
                                        }
                                        appendLine("- stockSize: ${st.originalSizeBytes} B")
                                        appendLine(
                                            "+ rebuiltSize: ${st.rebuiltSizeBytes} B (+${st.appendedPoolBytes} B pool, " +
                                                "${st.appliedDotUpdateCount} ptr updates, ${st.synchronizedMtluDotCount} MTLU synced)",
                                        )
                                        for (rep in outcome.operationReports) {
                                            if (rep.modifiedPrimaryRecords > 0 || rep.synchronizedMtluRecords > 0) {
                                                appendLine(
                                                    "+ op[${rep.operationId}]: ${rep.modifiedPrimaryRecords}/${rep.matchedPrimaryRecords} modified" +
                                                        if (rep.synchronizedMtluRecords > 0) " (+${rep.synchronizedMtluRecords} MTLU)" else "",
                                                )
                                            }
                                        }
                                    }.trimEnd()
                                    synthesizedFiles[acdbPath] = SynthesizedFile(
                                        originalPath = acdbPath,
                                        overlayRelPath = relOverlay,
                                        isExtraPartition = isExtra,
                                        originalBytes = origBytes,
                                        patchedBytes = outcome.patchedBytes,
                                        isBinary = true,
                                        action = FilePatchAction.DECLARATIVE_ACDB,
                                        binarySummaryDiff = summaryDiff,
                                    )
                                }
                            }
                            is AcdbRecipeApplyOutcome.SkippedUnsupportedSidecar -> Unit
                            is AcdbRecipeApplyOutcome.Failed -> {
                                warnings += "$acdbPath: declarative ACDB patch skipped (${outcome.error})"
                            }
                        }
                    }
                }
            }

            AcdbModeOption.STOCK -> Unit
        }

        // Stack SmartPA TFA2 SpeakerBoost ops targeting ACDB containers cleanly on top of any ACDB edits
        if (smartPaRecipe != null && smartPaRecipe.hasBinaryOperations) {
            val acdbTargets = smartPaRecipe.binaryOps
                .filter { it.enabled && it.targetPath.endsWith(".acdb", ignoreCase = true) }
                .map { it.targetPath }
                .distinct()
            for (acdbPath in acdbTargets) {
                val existing = synthesizedFiles[acdbPath]
                val origStockBytes = existing?.originalBytes ?: readStockBytes(acdbPath)
                if (origStockBytes == null) {
                    warnings += "$acdbPath: skipped SmartPA SpeakerBoost ACDB patch (stock baseline unavailable)"
                    continue
                }
                val baseBytes = existing?.patchedBytes ?: origStockBytes
                val tfaRebuild = AcdbTfaSpeakerBoostBridge.applySmartPaAcdbOperations(
                    baseAcdbBytes = baseBytes,
                    sourcePath = acdbPath,
                    ops = smartPaRecipe.binaryOps,
                )
                val afterTfaBytes = tfaRebuild?.bytes ?: baseBytes
                val awRebuild = AcdbAwinicSktuneBridge.applySmartPaAcdbOperations(
                    baseAcdbBytes = afterTfaBytes,
                    sourcePath = acdbPath,
                    ops = smartPaRecipe.binaryOps,
                )
                val finalRebuild = awRebuild ?: tfaRebuild ?: continue
                val (relOverlay, isExtra) = AudioPatchFunctions.normalizeOverlayPath(acdbPath, mountEnv)
                val diffAppend = buildString {
                    if (existing?.binarySummaryDiff?.isNotBlank() == true) {
                        appendLine(existing.binarySummaryDiff)
                    }
                    if (tfaRebuild != null) {
                        appendLine("@@ SmartPA TFA2 SpeakerBoost (ACDB CoW) @@")
                        appendLine("+ rebuiltSize: ${tfaRebuild.stats.rebuiltSizeBytes} B (+${tfaRebuild.stats.appendedPoolBytes} B pool, ${tfaRebuild.stats.appliedDotUpdateCount} ptr updates)")
                    }
                    if (awRebuild != null) {
                        appendLine("@@ SmartPA Awinic SKTune v6/v7 (ACDB CoW) @@")
                        appendLine("+ rebuiltSize: ${awRebuild.stats.rebuiltSizeBytes} B (+${awRebuild.stats.appendedPoolBytes} B pool, ${awRebuild.stats.appliedDotUpdateCount} ptr updates)")
                    }
                }.trimEnd()
                synthesizedFiles[acdbPath] = SynthesizedFile(
                    originalPath = acdbPath,
                    overlayRelPath = relOverlay,
                    isExtraPartition = isExtra,
                    originalBytes = origStockBytes,
                    patchedBytes = finalRebuild.bytes,
                    isBinary = true,
                    action = FilePatchAction.DECLARATIVE_ACDB,
                    binarySummaryDiff = diffAppend,
                )
            }
        }

        val propResolution = AudioPatchFunctions.resolveSystemProps(config, hw)

        return SynthesizedState(
            config = config,
            files = synthesizedFiles,
            systemProps = propResolution.propsToApply,
            propDecisions = propResolution.decisions,
            tinymixRules = effectiveTinymixRules,
            sysfsWrites = effectiveSysfsWrites,
            packagesToDisable = packagesToDisable,
            warnings = warnings,
        )
    }

    companion object {
        private val DEFAULT_PARTITION_PREFIXES = setOf(
            "vendor/", "odm/", "product/", "system/", "system_ext/",
        )

        private fun derivePartitionPrefixes(stockAcdbFiles: List<String>): Set<String> {
            val out = LinkedHashSet<String>()
            out.addAll(DEFAULT_PARTITION_PREFIXES)
            for (path in stockAcdbFiles) {
                val seg = path.trimStart('/').substringBefore('/', "")
                if (seg.isNotEmpty()) out += "$seg/"
            }
            return out
        }

        /**
         * Maps an `.acdb` entry from a GitHub ZIP (whether flat like `IDP_UPD_acdb_cal.acdb` or
         * nested like `vendor/etc/acdbdata/IDP_UPD/IDP_UPD_acdb_cal.acdb` or `IDP_UPD/IDP_UPD_acdb_cal.acdb`)
         * to the real stock `.acdb` path(s) discovered on the device.
         */
        fun resolvePrePatchedAcdbTargets(entryName: String, stockAcdbFiles: List<String>): List<String> {
            val rawClean = entryName.replace('\\', '/').trimStart('/')
            if (rawClean.isEmpty()) return emptyList()
            val partitionPrefixes = derivePartitionPrefixes(stockAcdbFiles)
            val normalized = if (rawClean.startsWith("system/", ignoreCase = true)) {
                val afterSystem = rawClean.substring("system/".length)
                val secondSeg = afterSystem.substringBefore('/', "")
                if (secondSeg.isNotEmpty() && secondSeg != "system" &&
                    partitionPrefixes.any { it.equals("$secondSeg/", ignoreCase = true) }
                ) {
                    afterSystem
                } else {
                    rawClean
                }
            } else {
                rawClean
            }
            val baseName = normalized.substringAfterLast('/')

            // 1. Exact or relative-suffix match against real discovered stock ACDB paths
            val suffixMatches = stockAcdbFiles.filter { stockPath ->
                stockPath.equals("/$normalized", ignoreCase = true) ||
                    stockPath.endsWith("/$normalized", ignoreCase = true)
            }
            if (suffixMatches.isNotEmpty()) return suffixMatches

            // 2. Basename match against real discovered stock ACDB paths (works for flat & nested ZIPs)
            val basenameMatches = stockAcdbFiles.filter { stockPath ->
                stockPath.substringAfterLast('/').equals(baseName, ignoreCase = true)
            }
            if (basenameMatches.isNotEmpty()) return basenameMatches

            // 3. Fallback when stock inventory didn't list a matching filename
            if (partitionPrefixes.any { normalized.startsWith(it, ignoreCase = true) }) {
                return listOf("/$normalized")
            }
            val stockDir = stockAcdbFiles.firstOrNull()?.substringBeforeLast('/')?.takeIf { it.startsWith("/") }
            if (stockDir != null && !normalized.contains('/')) {
                return listOf("$stockDir/$baseName")
            }
            return listOf("/vendor/etc/acdbdata/$normalized")
        }
    }
}
