package com.nlsound.core.audio

enum class WizardAudioStepId {
    VOLUME,
    PCM,
    EFFECTS_DOLBY,
    LIMITERS_HAL,
    ENGINE_BT,
    HARDWARE_ALSA,
}

enum class WizardItemId {
    VOLUME_STEPS,
    RX_GAIN,
    MIC_GAIN,
    PCM_RESOLUTION,
    EFFECTS_SCHEME,
    DRC_LIMITERS,
    SAFE_VOLUME_AAC_DRC,
    PAL_POWER_THROTTLING,
    HAL_HIFI_OFFLOAD,
    HPF_4HZ,
    HEADPHONE_ANALOG_HIFI,
    VENDOR_FEATURES,
    BUILDPROP_RESAMPLER,
    BLUETOOTH_OPTIMIZATION,
    DIRECT_PCM_ROUTING,
    AAUDIO_MMAP,
    HIFI_DIRECT_PATH,
    HARDWARE_TINYMIX,
    ACDB_MODE,
    USB_DAC_MIC_FIX,
}

enum class WizardSkipReason {
    ALREADY_ACTIVE_IN_ROM,
    UNSUPPORTED_BY_HARDWARE,
    PROTECTED_FOR_DOLBY,
}

enum class WizardEffectsScheme {
    STOCK,
    CLEAN_WITH_DOLBY,
    PURE_DIRECT,
}

data class WizardSkippedItem(
    val stepId: WizardAudioStepId,
    val itemId: WizardItemId,
    val reason: WizardSkipReason,
    val detail: String = "",
)

data class WizardSessionPlan(
    val visibleSteps: List<WizardAudioStepId>,
    val visibleItemsByStep: Map<WizardAudioStepId, List<WizardItemId>>,
    val skippedItems: List<WizardSkippedItem>,
    val dynamicAlsaRuleCount: Int,
    val smartHifiConfig: TweakConfig,
)

/**
 * Pure, hardware-grounded planner for Setup Wizard 2.0 (Phase B).
 *
 * Uses [DeviceHardwareProfile] (Audio Truth Engine Modules 1-4 + Overridify) to:
 * 1. Hide unsupported or already-satisfied tweaks from the step-by-step flow and report
 *    each skipped item with its exact proof reason on the final summary screen.
 * 2. Automatically gate Dolby-conflicting DSP bypass flags when Dolby Atmos is preserved.
 * 3. Synthesize a safe, proven 1-tap "Smart Hi-Fi" [TweakConfig] tailored to the device.
 */
object OnboardingWizardPlanner {

    fun isDisclaimerPhraseValid(input: String, expectedPhrase: String): Boolean {
        val normInput = input.trim().replace(Regex("\\s+"), " ")
        val normExpected = expectedPhrase.trim().replace(Regex("\\s+"), " ")
        if (normExpected.isEmpty()) return false
        return normInput.equals(normExpected, ignoreCase = true)
    }

    fun effectsSchemeOf(config: TweakConfig): WizardEffectsScheme = when {
        config.effectsPolicy == EffectsPolicyOption.DISABLE_ALL -> WizardEffectsScheme.PURE_DIRECT
        config.disableSpatializer || config.disableOemEffects || config.effectsPolicy != EffectsPolicyOption.STOCK ->
            WizardEffectsScheme.CLEAN_WITH_DOLBY
        else -> WizardEffectsScheme.STOCK
    }

    fun applyEffectsScheme(
        config: TweakConfig,
        scheme: WizardEffectsScheme,
        isDolbyDetected: Boolean,
    ): TweakConfig = when (scheme) {
        WizardEffectsScheme.STOCK -> config.copy(
            effectsPolicy = EffectsPolicyOption.STOCK,
            disableSpatializer = false,
            disableOemEffects = false,
        )
        WizardEffectsScheme.CLEAN_WITH_DOLBY -> config.copy(
            effectsPolicy = EffectsPolicyOption.STOCK,
            disableSpatializer = true,
            disableOemEffects = true,
            aaudioMmapLowLatency = if (isDolbyDetected) false else config.aaudioMmapLowLatency,
            hifiDirectPathProps = if (isDolbyDetected) false else config.hifiDirectPathProps,
        )
        WizardEffectsScheme.PURE_DIRECT -> config.copy(
            effectsPolicy = EffectsPolicyOption.DISABLE_ALL,
            disableSpatializer = false,
            disableOemEffects = false,
        )
    }

    fun analyze(
        hw: DeviceHardwareProfile,
        isDolbyDetected: Boolean,
        currentDraft: TweakConfig = TweakConfig(),
    ): WizardSessionPlan {
        val caps = hw.capabilities
        val compliance = caps.compliance
        val propSupport = caps.propGroupSupport
        val visibleByStep = LinkedHashMap<WizardAudioStepId, MutableList<WizardItemId>>()
        val skipped = mutableListOf<WizardSkippedItem>()

        fun addVisible(step: WizardAudioStepId, item: WizardItemId) {
            visibleByStep.getOrPut(step) { mutableListOf() }.add(item)
        }

        fun addSkip(step: WizardAudioStepId, item: WizardItemId, reason: WizardSkipReason, detail: String = "") {
            skipped += WizardSkippedItem(step, item, reason, detail)
        }

        fun checkCompliance(
            step: WizardAudioStepId,
            item: WizardItemId,
            checkId: TweakCheckId,
            propGroup: PropTweakGroup? = null,
            extraSupported: Boolean = true,
        ): Boolean {
            if (!extraSupported) {
                addSkip(step, item, WizardSkipReason.UNSUPPORTED_BY_HARDWARE)
                return false
            }
            if (propGroup != null) {
                val summary = propSupport[propGroup]
                if (summary != null && summary.totalRules > 0 && summary.aliveCount == 0) {
                    addSkip(step, item, WizardSkipReason.UNSUPPORTED_BY_HARDWARE, "0/${summary.totalRules} alive props")
                    return false
                }
            }
            val c = compliance[checkId]
            return when (c?.state) {
                TweakComplianceState.ALREADY_DONE -> {
                    addSkip(step, item, WizardSkipReason.ALREADY_ACTIVE_IN_ROM, c.evidence)
                    false
                }
                TweakComplianceState.UNAVAILABLE -> {
                    addSkip(step, item, WizardSkipReason.UNSUPPORTED_BY_HARDWARE, c.evidence)
                    false
                }
                else -> {
                    addVisible(step, item)
                    true
                }
            }
        }

        // 1. VOLUME
        val volTruth = caps.volumeTruth
        if (volTruth.stepsStatus == VolumeStepsSupportStatus.SUPPORTED) {
            addVisible(WizardAudioStepId.VOLUME, WizardItemId.VOLUME_STEPS)
        } else {
            addSkip(
                WizardAudioStepId.VOLUME,
                WizardItemId.VOLUME_STEPS,
                WizardSkipReason.UNSUPPORTED_BY_HARDWARE,
                volTruth.stepsReason,
            )
        }
        if (caps.hasRxVolumeControl) {
            addVisible(WizardAudioStepId.VOLUME, WizardItemId.RX_GAIN)
        } else {
            addSkip(WizardAudioStepId.VOLUME, WizardItemId.RX_GAIN, WizardSkipReason.UNSUPPORTED_BY_HARDWARE)
        }
        if (caps.hasMicVolumeControl) {
            addVisible(WizardAudioStepId.VOLUME, WizardItemId.MIC_GAIN)
        } else {
            addSkip(WizardAudioStepId.VOLUME, WizardItemId.MIC_GAIN, WizardSkipReason.UNSUPPORTED_BY_HARDWARE)
        }

        // 2. PCM
        val hasPcmChoices = caps.supportedBitDepths.size > 1 || caps.supportedSampleRates.size > 1
        if (hasPcmChoices) {
            addVisible(WizardAudioStepId.PCM, WizardItemId.PCM_RESOLUTION)
        } else {
            addSkip(WizardAudioStepId.PCM, WizardItemId.PCM_RESOLUTION, WizardSkipReason.UNSUPPORTED_BY_HARDWARE)
        }

        // 3. EFFECTS & DOLBY
        val canTuneEffects =
            compliance[TweakCheckId.DISABLE_SPATIALIZER]?.state != TweakComplianceState.UNAVAILABLE ||
                compliance[TweakCheckId.DISABLE_OEM_EFFECTS]?.state != TweakComplianceState.UNAVAILABLE ||
                compliance[TweakCheckId.DISABLE_ALL_EFFECTS]?.state != TweakComplianceState.UNAVAILABLE ||
                hw.inventory.audioEffectsXml.isNotEmpty() ||
                isDolbyDetected
        if (canTuneEffects) {
            addVisible(WizardAudioStepId.EFFECTS_DOLBY, WizardItemId.EFFECTS_SCHEME)
        } else {
            addSkip(WizardAudioStepId.EFFECTS_DOLBY, WizardItemId.EFFECTS_SCHEME, WizardSkipReason.UNSUPPORTED_BY_HARDWARE)
        }

        // 4. LIMITERS & HAL HI-FI
        val canDrc = checkCompliance(WizardAudioStepId.LIMITERS_HAL, WizardItemId.DRC_LIMITERS, TweakCheckId.DRC_LIMITERS)
        val canSafeVol = checkCompliance(
            WizardAudioStepId.LIMITERS_HAL,
            WizardItemId.SAFE_VOLUME_AAC_DRC,
            TweakCheckId.SAFE_VOLUME_AAC_DRC,
            PropTweakGroup.SAFE_VOLUME_AAC_DRC,
        )
        val canPalThrottle = checkCompliance(
            WizardAudioStepId.LIMITERS_HAL,
            WizardItemId.PAL_POWER_THROTTLING,
            TweakCheckId.PAL_POWER_THROTTLING,
            extraSupported = hw.inventory.resourceManagers.isNotEmpty() || compliance[TweakCheckId.PAL_POWER_THROTTLING] != null,
        )
        val canHalHifi = checkCompliance(
            WizardAudioStepId.LIMITERS_HAL,
            WizardItemId.HAL_HIFI_OFFLOAD,
            TweakCheckId.HAL_HIFI_OFFLOAD,
        )
        val canHpf = checkCompliance(
            WizardAudioStepId.LIMITERS_HAL,
            WizardItemId.HPF_4HZ,
            TweakCheckId.HPF_4HZ,
            extraSupported = caps.hasHpfSupport,
        )
        val canAnalogHifi = checkCompliance(
            WizardAudioStepId.LIMITERS_HAL,
            WizardItemId.HEADPHONE_ANALOG_HIFI,
            TweakCheckId.HEADPHONE_ANALOG_HIFI,
            extraSupported = caps.hasAnalogHifiSupport,
        )
        checkCompliance(
            WizardAudioStepId.LIMITERS_HAL,
            WizardItemId.VENDOR_FEATURES,
            TweakCheckId.VENDOR_FEATURES,
            extraSupported = hw.inventory.deviceFeatures.isNotEmpty() || hw.inventory.deviceFeaturesNew.isNotEmpty(),
        )

        // 5. ENGINE, BLUETOOTH & DIRECT PCM
        val preserveDolby = isDolbyDetected && effectsSchemeOf(currentDraft) != WizardEffectsScheme.PURE_DIRECT
        val canResampler = checkCompliance(
            WizardAudioStepId.ENGINE_BT,
            WizardItemId.BUILDPROP_RESAMPLER,
            TweakCheckId.BUILDPROP_RESAMPLER,
            PropTweakGroup.RESAMPLER_ENGINE,
        )
        val canBluetooth = checkCompliance(
            WizardAudioStepId.ENGINE_BT,
            WizardItemId.BLUETOOTH_OPTIMIZATION,
            TweakCheckId.BLUETOOTH_OPTIMIZATION,
            PropTweakGroup.BLUETOOTH,
        )
        checkCompliance(
            WizardAudioStepId.ENGINE_BT,
            WizardItemId.DIRECT_PCM_ROUTING,
            TweakCheckId.DIRECT_PCM_ROUTING,
        )
        if (preserveDolby) {
            addSkip(WizardAudioStepId.ENGINE_BT, WizardItemId.AAUDIO_MMAP, WizardSkipReason.PROTECTED_FOR_DOLBY)
            addSkip(WizardAudioStepId.ENGINE_BT, WizardItemId.HIFI_DIRECT_PATH, WizardSkipReason.PROTECTED_FOR_DOLBY)
        } else {
            checkCompliance(
                WizardAudioStepId.ENGINE_BT,
                WizardItemId.AAUDIO_MMAP,
                TweakCheckId.AAUDIO_MMAP,
                PropTweakGroup.AAUDIO_MMAP,
            )
            checkCompliance(
                WizardAudioStepId.ENGINE_BT,
                WizardItemId.HIFI_DIRECT_PATH,
                TweakCheckId.HIFI_DIRECT_PATH,
                PropTweakGroup.HIFI_DIRECT_PATH,
            )
        }

        // 6. HARDWARE LEVEL (ALSA / ACDB / USB MIC)
        val probeAlsaRules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            config = currentDraft.copy(hardwareTinymixTweaks = true),
            hw = hw,
        )
        val canTinymix = checkCompliance(
            WizardAudioStepId.HARDWARE_ALSA,
            WizardItemId.HARDWARE_TINYMIX,
            TweakCheckId.HARDWARE_TINYMIX,
            extraSupported = probeAlsaRules.isNotEmpty() || hw.alsaControls.isNotEmpty(),
        )
        if (hw.inventory.hasLegacyAcdbFiles || hw.supportsPrePatchedAcdb) {
            addVisible(WizardAudioStepId.HARDWARE_ALSA, WizardItemId.ACDB_MODE)
        } else {
            addSkip(WizardAudioStepId.HARDWARE_ALSA, WizardItemId.ACDB_MODE, WizardSkipReason.UNSUPPORTED_BY_HARDWARE)
        }
        checkCompliance(
            WizardAudioStepId.HARDWARE_ALSA,
            WizardItemId.USB_DAC_MIC_FIX,
            TweakCheckId.USB_DAC_MIC_FIX,
        )

        val smartHifi = buildSmartHifiConfig(
            hw = hw,
            canDrc = canDrc,
            canSafeVol = canSafeVol,
            canPalThrottle = canPalThrottle,
            canHalHifi = canHalHifi,
            canHpf = canHpf,
            canAnalogHifi = canAnalogHifi,
            canResampler = canResampler,
            canBluetooth = canBluetooth,
            canTinymix = canTinymix,
        )

        return WizardSessionPlan(
            visibleSteps = visibleByStep.keys.toList(),
            visibleItemsByStep = visibleByStep.mapValues { it.value.toList() },
            skippedItems = skipped,
            dynamicAlsaRuleCount = probeAlsaRules.size,
            smartHifiConfig = smartHifi,
        )
    }

    private fun buildSmartHifiConfig(
        hw: DeviceHardwareProfile,
        canDrc: Boolean,
        canSafeVol: Boolean,
        canPalThrottle: Boolean,
        canHalHifi: Boolean,
        canHpf: Boolean,
        canAnalogHifi: Boolean,
        canResampler: Boolean,
        canBluetooth: Boolean,
        canTinymix: Boolean,
    ): TweakConfig {
        val caps = hw.capabilities
        val volTruth = caps.volumeTruth
        val stockSteps = volTruth.classicStockSteps ?: caps.stockVolumeSteps
        val targetSteps = if (volTruth.stepsStatus == VolumeStepsSupportStatus.SUPPORTED && stockSteps < 30) {
            30.coerceAtMost(volTruth.effectiveMaxVolumeSteps).takeIf { it > stockSteps }
        } else {
            null
        }

        val wiredCap = caps.pcmTruth.route(PcmOutputRoute.WIRED)
        val targetBitDepth = when {
            wiredCap != null -> caps.pcmTruth.effectiveBitDepth(BitDepthOption.BIT_24, PcmOutputRoute.WIRED)
            BitDepthOption.BIT_24 in caps.supportedBitDepths -> BitDepthOption.BIT_24
            else -> BitDepthOption.STOCK
        }
        val targetSampleRate = when {
            wiredCap != null -> caps.pcmTruth.effectiveSampleRate(SampleRateOption.HZ_96000, PcmOutputRoute.WIRED)
            SampleRateOption.HZ_96000 in caps.supportedSampleRates -> SampleRateOption.HZ_96000
            else -> SampleRateOption.STOCK
        }

        val spatActionable = caps.compliance[TweakCheckId.DISABLE_SPATIALIZER]?.state
            .let { it != TweakComplianceState.ALREADY_DONE && it != TweakComplianceState.UNAVAILABLE }
        val oemFxActionable = caps.compliance[TweakCheckId.DISABLE_OEM_EFFECTS]?.state
            .let { it != TweakComplianceState.ALREADY_DONE && it != TweakComplianceState.UNAVAILABLE }

        return TweakConfig(
            volumeSteps = targetSteps,
            mediaVolumeGain = null,
            micSensitivityGain = null,
            bitDepth = targetBitDepth,
            sampleRate = targetSampleRate,
            disableLimitersAndDrc = canDrc,
            bypassSafeVolumeAndAacDrc = canSafeVol,
            disablePalPowerThrottling = canPalThrottle,
            enableHalHifiAndOffload = canHalHifi,
            headphoneHpf4Hz = canHpf,
            headphoneAnalogHifi = canAnalogHifi,
            buildPropEngineTweaks = canResampler,
            bluetoothOptimization = canBluetooth,
            disableSpatializer = spatActionable,
            disableOemEffects = oemFxActionable,
            effectsPolicy = EffectsPolicyOption.STOCK,
            aaudioMmapLowLatency = false,
            hifiDirectPathProps = false,
            hardwareTinymixTweaks = canTinymix,
        )
    }

    fun summarizeChangedItems(base: TweakConfig, target: TweakConfig): List<WizardItemId> = buildList {
        if (target.volumeSteps != base.volumeSteps) add(WizardItemId.VOLUME_STEPS)
        if (target.mediaVolumeGain != base.mediaVolumeGain) add(WizardItemId.RX_GAIN)
        if (target.micSensitivityGain != base.micSensitivityGain) add(WizardItemId.MIC_GAIN)
        if (
            target.bitDepth != base.bitDepth ||
            target.sampleRate != base.sampleRate ||
            target.speakerBitDepth != base.speakerBitDepth ||
            target.speakerSampleRate != base.speakerSampleRate ||
            target.wiredBitDepth != base.wiredBitDepth ||
            target.wiredSampleRate != base.wiredSampleRate ||
            target.usbBitDepth != base.usbBitDepth ||
            target.usbSampleRate != base.usbSampleRate
        ) {
            add(WizardItemId.PCM_RESOLUTION)
        }
        if (
            target.effectsPolicy != base.effectsPolicy ||
            target.disableSpatializer != base.disableSpatializer ||
            target.disableOemEffects != base.disableOemEffects
        ) {
            add(WizardItemId.EFFECTS_SCHEME)
        }
        if (target.disableLimitersAndDrc != base.disableLimitersAndDrc) add(WizardItemId.DRC_LIMITERS)
        if (target.bypassSafeVolumeAndAacDrc != base.bypassSafeVolumeAndAacDrc) add(WizardItemId.SAFE_VOLUME_AAC_DRC)
        if (target.disablePalPowerThrottling != base.disablePalPowerThrottling) add(WizardItemId.PAL_POWER_THROTTLING)
        if (target.enableHalHifiAndOffload != base.enableHalHifiAndOffload) add(WizardItemId.HAL_HIFI_OFFLOAD)
        if (target.headphoneHpf4Hz != base.headphoneHpf4Hz) add(WizardItemId.HPF_4HZ)
        if (target.headphoneAnalogHifi != base.headphoneAnalogHifi) add(WizardItemId.HEADPHONE_ANALOG_HIFI)
        if (target.unlockVendorFeatures != base.unlockVendorFeatures) add(WizardItemId.VENDOR_FEATURES)
        if (target.buildPropEngineTweaks != base.buildPropEngineTweaks) add(WizardItemId.BUILDPROP_RESAMPLER)
        if (target.bluetoothOptimization != base.bluetoothOptimization) add(WizardItemId.BLUETOOTH_OPTIMIZATION)
        if (target.directPcmRouting != base.directPcmRouting) add(WizardItemId.DIRECT_PCM_ROUTING)
        if (target.aaudioMmapLowLatency != base.aaudioMmapLowLatency) add(WizardItemId.AAUDIO_MMAP)
        if (target.hifiDirectPathProps != base.hifiDirectPathProps) add(WizardItemId.HIFI_DIRECT_PATH)
        if (target.hardwareTinymixTweaks != base.hardwareTinymixTweaks) add(WizardItemId.HARDWARE_TINYMIX)
        if (target.acdbMode != base.acdbMode ||
            (target.acdbMode == AcdbModeOption.DECLARATIVE_RECIPE && target.acdbRecipe != base.acdbRecipe)
        ) {
            add(WizardItemId.ACDB_MODE)
        }
        if (target.usbDacMicFix != base.usbDacMicFix) add(WizardItemId.USB_DAC_MIC_FIX)
    }
}
