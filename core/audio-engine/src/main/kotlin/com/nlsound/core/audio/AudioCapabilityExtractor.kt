package com.nlsound.core.audio

/**
 * Dynamically extracts real device audio capabilities (RX/DEC stock values & bounds,
 * volume curves, supported sample rates/bit depths, HPF enum tokens, and device-matched ALSA rules)
 * strictly from live ALSA controls and stock XML configs — zero hardcoded device codenames.
 */
object AudioCapabilityExtractor {

    /**
     * Named gain policy envelope (dB) applied around the stock baseline when building the
     * RX/MIC slider bounds. These are tuning-policy constants, not hardware values: the real
     * hardware bounds always come from the control's own min/max.
     */
    internal const val VOLUME_POLICY_MIN_DB = -18f
    internal const val VOLUME_POLICY_MAX_DB = 24f
    internal const val VOLUME_POLICY_SAFE_DB = 12f

    private val EXCLUDED_CTRL_TOKENS = listOf(
        "voice", "handset", "earpiece", "rcv", "incall", "call", "sidetone", "bt", "sco",
    )

    internal val PRIMARY_RX_VOL_REGEX = Regex(
        """^(RX_?RX[0-9]+|WSA_RX[0-9]+|RX[0-9]+)(?:\s+Mix)?\s+(?:Digital\s+)?Volume$""",
        RegexOption.IGNORE_CASE,
    )
    internal val PRIMARY_MIC_VOL_REGEX = Regex(
        """^(?:TX_)?DEC[0-9]+\s+(?:Digital\s+)?Volume$""",
        RegexOption.IGNORE_CASE,
    )
    internal val RX_VOL_REGEX = Regex(
        """^(RX_?RX[0-9]+|WSA_RX[0-9]+|RX[0-9]+|DAC[0-9]*|Master|Headphone|Speaker)(?:\s+Mix)?\s+(?:Digital\s+)?Volume$""",
        RegexOption.IGNORE_CASE,
    )
    internal val MIC_VOL_REGEX = Regex(
        """^((?:TX_)?DEC[0-9]+|ADC[0-9]*|Mic[0-9]*)\s+(?:Digital\s+)?Volume$""",
        RegexOption.IGNORE_CASE,
    )
    internal val HPF_CTRL_REGEX = Regex("""^(?:RX|DAC)[0-9]+\s+HPF\s+cut\s*off$""", RegexOption.IGNORE_CASE)

    private fun isRxVolumeControl(name: String): Boolean {
        val low = name.lowercase()
        if (EXCLUDED_CTRL_TOKENS.any { low.contains(it) }) return false
        if (low.contains("mic") || low.contains("tx") || low.contains("ul")) return false
        return RX_VOL_REGEX.matches(name)
    }

    private fun isMicVolumeControl(name: String): Boolean {
        val low = name.lowercase()
        if (low.contains("voice") || low.contains("call") || low.contains("sidetone")) return false
        return MIC_VOL_REGEX.matches(name)
    }

    fun extract(
        alsaControls: List<AlsaControlInfo>,
        mixerXmlSamples: List<String>,
        volumeTableXmlSamples: List<String>,
        audioPolicyXmlSamples: List<String>,
        resourceManagerXmlSamples: List<String>,
        currentMediaVolStepsProp: Int?,
        installedEffectPackages: List<String>,
        remoteAcdbArchiveName: String? = null,
        backendConfXmlSamples: List<String> = emptyList(),
        platformInfoXmlSamples: List<String> = emptyList(),
        kernelPcmProbes: List<KernelPcmProbeEntry> = emptyList(),
        usbDacDescriptors: List<UsbDacStreamDescriptor> = emptyList(),
        halSupportsPlaybackFloat: Boolean? = null,
        configGraph: ActiveConfigGraph = ActiveConfigGraph(),
        liveStreamMusicMaxSteps: Int? = null,
        steplessVolumeActive: Boolean = false,
        detectedSubStepFactor: Int = 1,
        romMaxStepsCap: Int? = null,
        romMaxStepsProof: String = "",
        halTruth: HalBinaryTruthReport = HalBinaryTruthReport(),
    ): AudioCapabilities {
        val combinedMixer = mixerXmlSamples.joinToString("\n")
        val nonVoiceMixer = mixerXmlSamples
            .flatMap { AudioPatchFunctions.extractNonVoiceMixerLines(it) }
            .joinToString("\n")

        val ctlNameValRegex = Regex("""name="([^"]+)"\s+value="([0-9]+)"""")
        val hasKernelCtl = alsaControls.any { it.fromKernelIoctl }
        val usableAlsaControls = if (hasKernelCtl) {
            alsaControls.filter { it.isMutableByUserspace }
        } else {
            alsaControls
        }

        // 1. Dynamic RX digital volume bounds & stock baseline (compatible-scale grouping)
        val allRxControls = usableAlsaControls.filter { isRxVolumeControl(it.name) }
        val rxControl = allRxControls.firstOrNull { PRIMARY_RX_VOL_REGEX.matches(it.name) }
            ?: allRxControls.firstOrNull()
        val rxControls = if (rxControl != null && rxControl.minInt != null && rxControl.maxInt != null) {
            allRxControls.filter { it.minInt == rxControl.minInt && it.maxInt == rxControl.maxInt }
        } else {
            allRxControls
        }
        val compatibleRxSet = rxControls.mapTo(HashSet()) { it.name.lowercase() }
        val xmlRxMatches = ctlNameValRegex.findAll(nonVoiceMixer.ifBlank { combinedMixer })
            .filter {
                val n = it.groupValues[1]
                isRxVolumeControl(n) && (compatibleRxSet.isEmpty() || n.lowercase() in compatibleRxSet)
            }
            .toList()
        val xmlRxStock = xmlRxMatches.firstOrNull()?.groupValues?.get(2)?.toIntOrNull()
        val discoveredRxNames = (rxControls.map { it.name } + xmlRxMatches.map { it.groupValues[1] }).distinct()
        val hasRx = discoveredRxNames.isNotEmpty()
        // Never invent hardware bounds: when the control does not report min/max, the scale is
        // unknown. A synthetic LPASS-shaped range (0..124, 0 dB = 84) would fabricate a hardware
        // ceiling that the patcher then trusts. minInt defaults to the observed XML/live value.
        val rxMinRaw = rxControl?.minInt ?: minOf(
            xmlRxStock ?: Int.MAX_VALUE,
            rxControl?.currentValue?.toIntOrNull() ?: Int.MAX_VALUE,
        ).takeIf { it != Int.MAX_VALUE } ?: 0
        val rxMaxRaw = rxControl?.maxInt ?: maxOf(
            rxMinRaw,
            xmlRxStock ?: 0,
            rxControl?.currentValue?.toIntOrNull() ?: 0,
        )
        val stockRx = (xmlRxStock ?: rxControl?.currentValue?.toIntOrNull() ?: rxMinRaw).coerceIn(rxMinRaw, rxMaxRaw)
        val rxScale = VolumeTruthAnalyzer.resolveGainScale(rxControl, discoveredRxNames, stockRx)
        // dB policy deltas are named tuning constants, not hardware values. When the control
        // does not prove a dB step, fall back to 1 raw step == 1 policy dB so a slider delta
        // is still expressed consistently (the scale stays honestly RAW_STEPS_ONLY).
        val rxPolicyDelta = rxScale.stepDb ?: 1f
        val rxMinDelta = (VOLUME_POLICY_MIN_DB / rxPolicyDelta).toInt()
        val rxMaxDelta = (VOLUME_POLICY_MAX_DB / rxPolicyDelta).toInt()
        val rxSafeDelta = (VOLUME_POLICY_SAFE_DB / rxPolicyDelta).toInt()
        val rxSliderMin = (stockRx + rxMinDelta).coerceAtLeast(rxMinRaw)
        val rxSliderMax = (stockRx + rxMaxDelta).coerceAtMost(rxMaxRaw)
        val rxSafeCap = (stockRx + rxSafeDelta).coerceIn(rxSliderMin, rxSliderMax)

        // 2. Dynamic MIC (DEC/ADC/Mic) gain bounds & stock baseline (compatible-scale grouping)
        val allMicControls = usableAlsaControls.filter { isMicVolumeControl(it.name) }
        val micControl = allMicControls.firstOrNull { PRIMARY_MIC_VOL_REGEX.matches(it.name) }
            ?: allMicControls.firstOrNull()
        val micControls = if (micControl != null && micControl.minInt != null && micControl.maxInt != null) {
            allMicControls.filter { it.minInt == micControl.minInt && it.maxInt == micControl.maxInt }
        } else {
            allMicControls
        }
        val compatibleMicSet = micControls.mapTo(HashSet()) { it.name.lowercase() }
        val xmlMicMatches = ctlNameValRegex.findAll(combinedMixer)
            .filter {
                val n = it.groupValues[1]
                isMicVolumeControl(n) && (compatibleMicSet.isEmpty() || n.lowercase() in compatibleMicSet)
            }
            .toList()
        val xmlMicStock = xmlMicMatches.firstOrNull()?.groupValues?.get(2)?.toIntOrNull()
        val discoveredMicNames = (micControls.map { it.name } + xmlMicMatches.map { it.groupValues[1] }).distinct()
        val hasMic = discoveredMicNames.isNotEmpty()
        // Same unknown-scale policy as RX: never fabricate a 0..124 LPASS-shaped range.
        val micMinRaw = micControl?.minInt ?: minOf(
            xmlMicStock ?: Int.MAX_VALUE,
            micControl?.currentValue?.toIntOrNull() ?: Int.MAX_VALUE,
        ).takeIf { it != Int.MAX_VALUE } ?: 0
        val micMaxRaw = micControl?.maxInt ?: maxOf(
            micMinRaw,
            xmlMicStock ?: 0,
            micControl?.currentValue?.toIntOrNull() ?: 0,
        )
        val stockMic = (xmlMicStock ?: micControl?.currentValue?.toIntOrNull() ?: micMinRaw).coerceIn(micMinRaw, micMaxRaw)
        val micScale = VolumeTruthAnalyzer.resolveGainScale(micControl, discoveredMicNames, stockMic)
        val micPolicyDelta = micScale.stepDb ?: 1f
        val micMinDelta = (VOLUME_POLICY_MIN_DB / micPolicyDelta).toInt()
        val micMaxDelta = (VOLUME_POLICY_MAX_DB / micPolicyDelta).toInt()
        val micSafeDelta = (VOLUME_POLICY_SAFE_DB / micPolicyDelta).toInt()
        val micSliderMin = (stockMic + micMinDelta).coerceAtLeast(micMinRaw)
        val micSliderMax = (stockMic + micMaxDelta).coerceAtMost(micMaxRaw)
        val micSafeCap = (stockMic + micSafeDelta).coerceIn(micSliderMin, micSliderMax)

        // 3. Volume curve inspection from volume_tables.xml / audio_policy_volumes.xml (comments stripped!)
        val combinedVolXml = volumeTableXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        val maxCurveIndex = Regex("""<point>\s*([0-9]+)\s*,""")
            .findAll(combinedVolXml)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull()
            ?.takeIf { it > 0 }
            ?: 100
        val headsetCurve = extractCurvePoints(
            combinedVolXml,
            Regex("""<reference name="DEFAULT_(?:DEVICE_CATEGORY_HEADSET|NON_MUTABLE_HEADSET)_VOLUME_CURVE[^"]*""""),
        ).ifEmpty {
            extractCurvePoints(
                combinedVolXml,
                Regex("""<reference name="DEFAULT_MEDIA_VOLUME_CURVE[^"]*""""),
            )
        }.ifEmpty { defaultFallbackCurve(maxCurveIndex, isSpeaker = false) }
        val speakerCurve = extractCurvePoints(
            combinedVolXml,
            Regex("""<reference name="DEFAULT_(?:DEVICE_CATEGORY_SPEAKER|NON_MUTABLE_SPEAKER)_VOLUME_CURVE[^"]*""""),
        ).ifEmpty { defaultFallbackCurve(maxCurveIndex, isSpeaker = true) }

        // 4. Dynamic HPF 4Hz enum detection (STRICTLY RX/DAC* HPF cut off) & separate Analog Hi-Fi detection
        val hpfAlsaControls = usableAlsaControls.filter { HPF_CTRL_REGEX.matches(it.name) }
        val hpfXmlMatch = Regex("""name="(?:RX|DAC)[0-9]+\s+HPF\s+cut\s*off"\s+value="([^"]*)"""", RegexOption.IGNORE_CASE)
            .find(nonVoiceMixer)
        val hpfTargetEnum = hpfAlsaControls.firstNotNullOfOrNull { ctrl ->
            ctrl.enumOptions.firstOrNull { it.equals("CF_NEG_3DB_4HZ", ignoreCase = true) }
                ?: ctrl.enumOptions.firstOrNull { it.equals("MIN_3DB_4Hz", ignoreCase = true) }
                ?: ctrl.enumOptions.firstOrNull { it.contains("4HZ", ignoreCase = true) }
        } ?: when {
            hpfXmlMatch != null && hpfXmlMatch.groupValues[1].contains("MIN_3DB_", ignoreCase = true) -> "MIN_3DB_4Hz"
            hpfXmlMatch != null -> "CF_NEG_3DB_4HZ"
            else -> null
        }
        val hpfCurrentEnum = hpfAlsaControls.firstOrNull()?.currentValue ?: hpfXmlMatch?.groupValues?.get(1)
        val hasHpf = hpfAlsaControls.isNotEmpty() || hpfXmlMatch != null
        val hasAnalogHifi = AudioPatchFunctions.hasAnalogHifiControls(nonVoiceMixer, alsaControls)

        // 5. Ground-truth Supported Bit Depths & Sample Rates (Kernel HW_REFINE + USB descriptors + ALSA ENUM + playback-only XML)
        val pcmTruth = PcmTruthAnalyzer.analyze(
            kernelPcmProbes = kernelPcmProbes,
            usbDacDescriptors = usbDacDescriptors,
            alsaControls = alsaControls,
            resourceManagerXmlSamples = resourceManagerXmlSamples,
            audioPolicyXmlSamples = audioPolicyXmlSamples,
            backendConfXmlSamples = backendConfXmlSamples,
            platformInfoXmlSamples = platformInfoXmlSamples,
            halSupportsPlaybackFloat = halSupportsPlaybackFloat,
        )
        val supportedBits = pcmTruth.overallSupportedBitDepths()
        val supportedRates = pcmTruth.overallSupportedSampleRates()

        val classicLiveSteps = liveStreamMusicMaxSteps?.takeIf { it > 0 }?.let { live ->
            if (detectedSubStepFactor > 1 && live % detectedSubStepFactor == 0) {
                live / detectedSubStepFactor
            } else {
                live
            }
        }
        val initialStockSteps = (classicLiveSteps
            ?: currentMediaVolStepsProp?.takeIf { it > 0 }
            ?: TweakConfig.VOLUME_STEPS_MIN).coerceAtLeast(TweakConfig.VOLUME_STEPS_MIN)
        val (initialStepsStatus, _, initialStepsReason) = VolumeTruthAnalyzer.resolveVolumeStepsTruth(
            hasVolumeTables = volumeTableXmlSamples.isNotEmpty() || audioPolicyXmlSamples.isNotEmpty(),
            liveStreamMusicMaxSteps = liveStreamMusicMaxSteps,
            volumeCurveMaxIndex = maxCurveIndex,
            propTruth = null,
            steplessVolumeActive = steplessVolumeActive,
            isMtk = false,
            isXiaomi = false,
            romMaxStepsCap = romMaxStepsCap,
        )

        return AudioCapabilities(
            hasRxVolumeControl = hasRx,
            rxVolumeControlNames = discoveredRxNames,
            stockRxVolume = stockRx,
            rxVolumeMin = rxSliderMin,
            rxVolumeMax = rxSliderMax,
            rxSafeCap = rxSafeCap,
            hasMicVolumeControl = hasMic,
            micVolumeControlNames = discoveredMicNames,
            stockMicVolume = stockMic,
            micVolumeMin = micSliderMin,
            micVolumeMax = micSliderMax,
            micSafeCap = micSafeCap,
            stockVolumeSteps = initialStockSteps,
            volumeCurveMaxIndex = maxCurveIndex,
            stockHeadsetCurve = headsetCurve,
            stockSpeakerCurve = speakerCurve,
            supportedBitDepths = supportedBits,
            supportedSampleRates = supportedRates,
            hpfControlNames = hpfAlsaControls.map { it.name },
            hpfTarget4HzEnum = hpfTargetEnum,
            hpfCurrentEnum = hpfCurrentEnum,
            hasHpfSupport = hasHpf,
            hasAnalogHifiSupport = hasAnalogHifi,
            installedEffectPackages = installedEffectPackages,
            supportsPrePatchedAcdb = !remoteAcdbArchiveName.isNullOrBlank(),
            remoteAcdbArchiveName = remoteAcdbArchiveName,
            pcmTruth = pcmTruth,
            configGraph = configGraph,
            volumeTruth = VolumeTruthReport(
                rxScale = rxScale,
                micScale = micScale,
                liveStreamMusicMaxSteps = liveStreamMusicMaxSteps,
                detectedSubStepFactor = detectedSubStepFactor,
                steplessVolumeActive = steplessVolumeActive,
                romMaxStepsCap = romMaxStepsCap,
                romMaxStepsProof = romMaxStepsProof,
                stepsStatus = initialStepsStatus,
                stepsReason = initialStepsReason,
            ),
            halTruth = halTruth,
        )
    }

    /**
     * Synthesizes ALSA tinymix optimization rules DYNAMICALLY strictly from the controls
     * that actually exist on this device (`hw.alsaControls`), validating every target value
     * against the control's real ENUM options or INT min..max bounds.
     * Replaces static 1,300-line `device_profiles.json` completely.
     */
    fun synthesizeDynamicAlsaRules(
        config: TweakConfig,
        hw: DeviceHardwareProfile,
    ): List<TinymixRule> {
        val primaryCardId = hw.activeAlsaCardId.toIntOrNull() ?: 0
        val ordered = LinkedHashMap<String, String>()
        val controlsByName = hw.alsaControls.associateBy { it.name }

        fun pickEnum(ctrl: AlsaControlInfo, vararg preferred: String): String? {
            if (ctrl.type != AlsaControlType.ENUM) return null
            if (ctrl.enumOptions.isEmpty()) return if (ctrl.fromKernelIoctl) null else preferred.firstOrNull()
            for (cand in preferred) {
                ctrl.enumOptions.firstOrNull { it.equals(cand, ignoreCase = true) }?.let { return it }
            }
            return null
        }

        fun setIfValid(ctrl: AlsaControlInfo, value: String) {
            if (!ctrl.isMutableByUserspace) return
            when (ctrl.type) {
                AlsaControlType.ENUM -> {
                    val match = pickEnum(ctrl, value) ?: return
                    ordered[ctrl.name] = match
                }
                AlsaControlType.INT -> {
                    val v = value.toIntOrNull()
                    if (v != null && ctrl.minInt != null && ctrl.maxInt != null && ctrl.maxInt >= ctrl.minInt) {
                        ordered[ctrl.name] = v.coerceIn(ctrl.minInt, ctrl.maxInt).toString()
                    } else {
                        ordered[ctrl.name] = value
                    }
                }
                AlsaControlType.BOOL -> {
                    if (TinymixParser.parseBool(value) != -1) {
                        ordered[ctrl.name] = value
                    }
                }
                else -> ordered[ctrl.name] = value
            }
        }

        if (config.hardwareTinymixTweaks) {

        // 1. Dynamic Media Volume Gain (strictly compatible-scale writable controls)
        config.mediaVolumeGain?.let { vol ->
            val allowedRx = hw.capabilities.rxVolumeControlNames.mapTo(HashSet()) { it.lowercase() }
            val existingRx = hw.alsaControls.filter {
                it.isMutableByUserspace && isRxVolumeControl(it.name) &&
                    (allowedRx.isEmpty() || it.name.lowercase() in allowedRx)
            }
            if (existingRx.isNotEmpty()) {
                existingRx.forEach { setIfValid(it, vol.toString()) }
            } else {
                hw.capabilities.rxVolumeControlNames.forEach { name ->
                    ordered[name] = vol.toString()
                }
            }
        }

        // 2. Dynamic Mic Sensitivity Gain (strictly compatible-scale writable controls — never mix TX_DEC with ADC)
        config.micSensitivityGain?.let { mic ->
            val allowedMic = hw.capabilities.micVolumeControlNames.mapTo(HashSet()) { it.lowercase() }
            val existingMic = hw.alsaControls.filter {
                it.isMutableByUserspace && isMicVolumeControl(it.name) &&
                    (allowedMic.isEmpty() || it.name.lowercase() in allowedMic)
            }
            if (existingMic.isNotEmpty()) {
                existingMic.forEach { setIfValid(it, mic.toString()) }
            } else {
                hw.capabilities.micVolumeControlNames.forEach { name ->
                    ordered[name] = mic.toString()
                }
            }
        }

        val pcmTruth = hw.capabilities.pcmTruth
        val wiredBit = config.resolvedBitDepthFor(PcmOutputRoute.WIRED, pcmTruth)
        val speakerBit = config.resolvedBitDepthFor(PcmOutputRoute.SPEAKER, pcmTruth)
        val usbBit = config.resolvedBitDepthFor(PcmOutputRoute.USB, pcmTruth)
        val wiredRate = config.resolvedSampleRateFor(PcmOutputRoute.WIRED, pcmTruth)
        val speakerRate = config.resolvedSampleRateFor(PcmOutputRoute.SPEAKER, pcmTruth)
        val usbRate = config.resolvedSampleRateFor(PcmOutputRoute.USB, pcmTruth)

        // 3. Dynamically inspect every real writable ALSA control on the device
        for (ctrl in hw.alsaControls) {
            if (!ctrl.isMutableByUserspace) continue
            val name = ctrl.name
            val low = name.lowercase()

            // Skip voice/earpiece/handset paths to avoid breaking telephony
            if (low.contains("voice") || low.contains("handset") || low.contains("earpiece")) continue

            when {
                // Disable softclip / compander / LPI / Compress playback DSP
                // (Never disable AUX_HPF Enable or force RX INT0/1 DEM MUX globally — EAR_RDAC voice calls depend on them)
                low.contains("softclip") && low.contains("enable") -> setIfValid(ctrl, "0")
                low == "lpi enable" -> setIfValid(ctrl, "0")
                Regex("""^playback\s+[0-9]+\s+compress$""", RegexOption.IGNORE_CASE).matches(name) -> setIfValid(ctrl, "0")
                low == "compress gapless playback" -> setIfValid(ctrl, "0")
                (low.contains("compander") ||
                    Regex("""^(?:rx_|hph[lr]_|wsa_|spkr[a-z0-9_]*\s+)?comp[0-9]*\s+switch$""").matches(low)
                    ) && !low.contains("rcv") -> setIfValid(ctrl, "0")

                // HiFi filter & headphone power/interpolator modes (upgrade-only for ranked analog enums)
                low == "hifi filter" -> setIfValid(ctrl, "1")
                low == "hifi function" -> pickEnum(ctrl, "On", "ON", "1")?.let { ordered[name] = it }
                low == "rx_fir filter" -> pickEnum(ctrl, "ON", "On", "1")?.let { ordered[name] = it }
                low == "rx_hph_pwr_mode" -> pickEnum(ctrl, "HIFI", "LOHIFI")?.let { target ->
                    ordered[name] = if (AudioPatchFunctions.isAnalogHifiAtOrAbove(name, ctrl.currentValue, target) &&
                        !ctrl.currentValue.equals(target, ignoreCase = true)
                    ) ctrl.currentValue else target
                }
                low == "rx hph mode" -> pickEnum(ctrl, "CLS_H_HIFI", "CLS_H_LOHIFI", "HD2")?.let { target ->
                    ordered[name] = if (AudioPatchFunctions.isAnalogHifiAtOrAbove(name, ctrl.currentValue, target) &&
                        !ctrl.currentValue.equals(target, ignoreCase = true)
                    ) ctrl.currentValue else target
                }
                low == "rx_hph hd2 mode" || low == "rx hph hd2 mode" -> pickEnum(ctrl, "ON", "On", "1")?.let { ordered[name] = it }
                low == "hph idle detect" -> pickEnum(ctrl, "ON", "On", "1")?.let { ordered[name] = it }
                low == "hph interpolator mode" -> pickEnum(ctrl, "PURE_HIFI", "HIFI")?.let { target ->
                    ordered[name] = if (AudioPatchFunctions.isAnalogHifiAtOrAbove(name, ctrl.currentValue, target) &&
                        !ctrl.currentValue.equals(target, ignoreCase = true)
                    ) ctrl.currentValue else target
                }
                low == "hph type" -> pickEnum(ctrl, "HQ", "HIFI")?.let { target ->
                    ordered[name] = if (AudioPatchFunctions.isAnalogHifiAtOrAbove(name, ctrl.currentValue, target) &&
                        !ctrl.currentValue.equals(target, ignoreCase = true)
                    ) ctrl.currentValue else target
                }
                low == "boost class-h tracking enable" -> setIfValid(ctrl, "1")
                low == "dre dre switch" -> setIfValid(ctrl, "1")

                // High-performance ADC microphone recording mode
                Regex("""^(va_)?dec[0-7]\s+mode$""", RegexOption.IGNORE_CASE).matches(name) ->
                    pickEnum(ctrl, "ADC_HIGH_PERF")?.let { ordered[name] = it }
                Regex("""^tx[0-7]\s+mode$""", RegexOption.IGNORE_CASE).matches(name) ->
                    pickEnum(ctrl, "ADC_HIFI", "ADC_LO_HIF", "ADC_HIGH_PERF")?.let { ordered[name] = it }

                // Headphone HPF 4Hz
                HPF_CTRL_REGEX.matches(name) && config.headphoneHpf4Hz -> {
                    pickEnum(ctrl, "CF_NEG_3DB_4HZ", "MIN_3DB_4Hz")?.let { ordered[name] = it }
                }

                // SmartPA amplifier tuning (dynamically matched by actual present controls)
                low == "tfa enable" -> setIfValid(ctrl, "1")
                low == "tfa987x_algo_status" || low == "tfa987x_tx_enable" ->
                    pickEnum(ctrl, "ENABLE", "Enable", "1")?.let { ordered[name] = it }
                low == "cirrus sp load config" -> pickEnum(ctrl, "Load")?.let { ordered[name] = it }
                low == "tas25xx_smartpa_enable" -> pickEnum(ctrl, "ENABLE", "Enable")?.let { ordered[name] = it }
                low == "tas25xx_algo_profile" -> pickEnum(ctrl, "MUSIC", "Music")?.let { ordered[name] = it }
                low == "tas256x profile id" -> setIfValid(ctrl, "1")
                low.startsWith("aw882_") && low.endsWith("_switch") ->
                    pickEnum(ctrl, "Enable", "ENABLE", "On")?.let { ordered[name] = it }
                low == "max98373 dsp enable" -> setIfValid(ctrl, "1")

                // Dynamic per-route Bit-Depth ALSA controls (grounded in Module 1 pcmTruth)
                wiredBit.alsaFormat != null && (
                    low == "afe input bit format" ||
                        Regex("""^rx_cdc_dma_rx[_0-9]*\s+format$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, wiredBit.alsaFormat, wiredBit.maxAlsaFormat24 ?: wiredBit.alsaFormat)?.let { ordered[name] = it }
                }

                usbBit.alsaFormat != null && (
                    Regex("""^usb_audio_(rx|tx)[_0-9]*\s+format$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, usbBit.alsaFormat, usbBit.maxAlsaFormat24 ?: usbBit.alsaFormat)?.let { ordered[name] = it }
                }

                wiredBit.maxAlsaFormat24 != null && (
                    Regex("""^(tx_cdc_dma_tx|va_cdc_dma_tx|display port|ec reference)[_0-9a-z ]*(bit )?format$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, wiredBit.maxAlsaFormat24)?.let { ordered[name] = it }
                }

                speakerBit.maxAlsaFormat24 != null && (
                    Regex("""^(wsa_cdc_dma_rx|tert_tdm_rx|tert_mi2s|slim_)[_0-9a-z ]*(bit )?format$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, speakerBit.maxAlsaFormat24)?.let { ordered[name] = it }
                }

                wiredBit.maxBitWidth24 != null && low == "asm bit width" -> {
                    pickEnum(ctrl, wiredBit.maxBitWidth24)?.let { ordered[name] = it }
                }

                // Dynamic per-route Sample-Rate ALSA controls (grounded in Module 1 pcmTruth)
                wiredRate != SampleRateOption.STOCK && (
                    Regex("""^rx_cdc_dma_rx[_0-9]*\s+samplerate$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, wiredRate.alsaRate, wiredRate.maxRate192)?.let { ordered[name] = it }
                }

                usbRate != SampleRateOption.STOCK && (
                    Regex("""^usb_audio_(rx|tx)[_0-9]*\s+samplerate$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, usbRate.alsaRate, usbRate.maxRate192)?.let { ordered[name] = it }
                }

                speakerRate != SampleRateOption.STOCK && (
                    Regex("""^(wsa_cdc_dma_rx|tert_mi2s(?:_rx)?)[_0-9]*\s+samplerate$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, speakerRate.maxRate192, speakerRate.maxRate96)?.let { ordered[name] = it }
                }

                wiredRate != SampleRateOption.STOCK && (
                    Regex("""^(tx_cdc_dma_tx|va_cdc_dma_tx)[_0-9]*\s+samplerate$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, wiredRate.maxRate192)?.let { ordered[name] = it }
                }

                wiredRate != SampleRateOption.STOCK &&
                    low.contains("samplerate") && ctrl.type == AlsaControlType.INT -> {
                    setIfValid(ctrl, wiredRate.mtkRate)
                }
            }
        }

        }

        val combined = LinkedHashMap<Pair<Int, String>, String>()
        for ((name, value) in ordered) {
            combined[primaryCardId to name] = value
        }

        // User-pinned ALSA / tinymix manager rules override auto-synthesized rules (multi-card aware)
        for (rule in config.customTinymixRules) {
            val ctrlName = rule.control.trim()
            val ctrlVal = rule.value.trim()
            if (ctrlName.isEmpty() || ctrlVal.isEmpty()) continue
            if (rule.cardId == primaryCardId) {
                val ctrl = controlsByName[ctrlName]
                if (ctrl != null && ctrl.fromKernelIoctl && !ctrl.isMutableByUserspace) continue
            }
            combined[rule.cardId to ctrlName] = ctrlVal
        }

        return combined.entries.map { TinymixRule(control = it.key.second, value = it.value, cardId = it.key.first) }
    }

    fun extractCurvePoints(xml: String, refStartRegex: Regex): List<VolumeCurvePoint> {
        val cleaned = AudioPatchFunctions.stripXmlComments(xml)
        val m = refStartRegex.find(cleaned) ?: return emptyList()
        val endIdx = cleaned.indexOf("</reference>", m.range.last)
        if (endIdx < 0) return emptyList()
        val block = cleaned.substring(m.range.first, endIdx)
        val pointRegex = Regex("""<point>\s*([0-9]+)\s*,\s*(-?[0-9]+)\s*</point>""")
        return pointRegex.findAll(block)
            .mapNotNull { pm ->
                val step = pm.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val mb = pm.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                VolumeCurvePoint(step, mb)
            }
            .sortedBy { it.stepIndex }
            .toList()
    }

    fun defaultFallbackCurve(maxIndex: Int, isSpeaker: Boolean): List<VolumeCurvePoint> {
        return if (maxIndex > 100) {
            listOf(
                VolumeCurvePoint(0, -6400),
                VolumeCurvePoint((maxIndex * 0.25).toInt(), -3800),
                VolumeCurvePoint((maxIndex * 0.625).toInt(), -1600),
                VolumeCurvePoint(maxIndex, -200),
            )
        } else if (isSpeaker) {
            listOf(
                VolumeCurvePoint(1, -5800),
                VolumeCurvePoint(20, -4000),
                VolumeCurvePoint(60, -1700),
                VolumeCurvePoint(100, 0),
            )
        } else {
            listOf(
                VolumeCurvePoint(1, -6400),
                VolumeCurvePoint(33, -3800),
                VolumeCurvePoint(66, -1800),
                VolumeCurvePoint(100, 0),
            )
        }
    }
}
