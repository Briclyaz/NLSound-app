package com.nlsound.core.audio

/**
 * Dynamically extracts real device audio capabilities (RX/DEC stock values & bounds,
 * volume curves, supported sample rates/bit depths, HPF enum tokens, and device-matched ALSA rules)
 * strictly from live ALSA controls and stock XML configs — zero hardcoded device codenames.
 */
object AudioCapabilityExtractor {

    private val EXCLUDED_CTRL_TOKENS = listOf(
        "voice", "handset", "earpiece", "rcv", "incall", "call", "sidetone", "bt", "sco",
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
    ): AudioCapabilities {
        val combinedMixer = mixerXmlSamples.joinToString("\n")
        val combinedPolicy = (audioPolicyXmlSamples + resourceManagerXmlSamples).joinToString("\n")
        val nonVoiceMixer = mixerXmlSamples
            .flatMap { AudioPatchFunctions.extractNonVoiceMixerLines(it) }
            .joinToString("\n")

        val ctlNameValRegex = Regex("""name="([^"]+)"\s+value="([0-9]+)"""")

        // 1. Dynamic RX digital volume bounds & stock baseline (no hardcoded RX_RX0/RX_RX1)
        val rxControls = alsaControls.filter { isRxVolumeControl(it.name) }
        val rxControl = rxControls.firstOrNull()
        val xmlRxMatches = ctlNameValRegex.findAll(nonVoiceMixer.ifBlank { combinedMixer })
            .filter { isRxVolumeControl(it.groupValues[1]) }
            .toList()
        val xmlRxStock = xmlRxMatches.firstOrNull()?.groupValues?.get(2)?.toIntOrNull()
        val discoveredRxNames = (rxControls.map { it.name } + xmlRxMatches.map { it.groupValues[1] }).distinct()
        val hasRx = discoveredRxNames.isNotEmpty()
        val rxMinRaw = rxControl?.minInt ?: 0
        val rxMaxRaw = rxControl?.maxInt ?: 124
        val stockRx = (xmlRxStock ?: rxControl?.currentValue?.toIntOrNull() ?: 84).coerceIn(rxMinRaw, rxMaxRaw)
        val rxSliderMin = (stockRx - 18).coerceAtLeast(rxMinRaw)
        val rxSliderMax = (stockRx + 24).coerceAtMost(rxMaxRaw)
        val rxSafeCap = (stockRx + 12).coerceIn(rxSliderMin, rxSliderMax)

        // 2. Dynamic MIC (DEC/ADC/Mic) gain bounds & stock baseline
        val micControls = alsaControls.filter { isMicVolumeControl(it.name) }
        val micControl = micControls.firstOrNull()
        val xmlMicMatches = ctlNameValRegex.findAll(combinedMixer)
            .filter { isMicVolumeControl(it.groupValues[1]) }
            .toList()
        val xmlMicStock = xmlMicMatches.firstOrNull()?.groupValues?.get(2)?.toIntOrNull()
        val discoveredMicNames = (micControls.map { it.name } + xmlMicMatches.map { it.groupValues[1] }).distinct()
        val hasMic = discoveredMicNames.isNotEmpty()
        val micMinRaw = micControl?.minInt ?: 0
        val micMaxRaw = micControl?.maxInt ?: 124
        val stockMic = (xmlMicStock ?: micControl?.currentValue?.toIntOrNull() ?: 84).coerceIn(micMinRaw, micMaxRaw)
        val micSliderMin = (stockMic - 18).coerceAtLeast(micMinRaw)
        val micSliderMax = (stockMic + 24).coerceAtMost(micMaxRaw)
        val micSafeCap = (stockMic + 12).coerceIn(micSliderMin, micSliderMax)

        // 3. Volume curve inspection from volume_tables.xml / audio_policy_volumes.xml
        val combinedVolXml = volumeTableXmlSamples.joinToString("\n")
        val maxCurveIndex = Regex("""<point>\s*([0-9]+)\s*,""")
            .findAll(combinedVolXml)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull()
            ?.takeIf { it > 0 }
            ?: 100
        val headsetCurve = extractCurvePoints(
            combinedVolXml,
            Regex("""<reference name="DEFAULT_(?:DEVICE_CATEGORY_HEADSET|NON_MUTABLE_HEADSET|MEDIA)_VOLUME_CURVE[^"]*""""),
        ).ifEmpty { defaultFallbackCurve(maxCurveIndex, isSpeaker = false) }
        val speakerCurve = extractCurvePoints(
            combinedVolXml,
            Regex("""<reference name="DEFAULT_(?:DEVICE_CATEGORY_SPEAKER|NON_MUTABLE_SPEAKER)_VOLUME_CURVE[^"]*""""),
        ).ifEmpty { defaultFallbackCurve(maxCurveIndex, isSpeaker = true) }

        // 4. Dynamic HPF 4Hz enum detection (STRICTLY RX/DAC* HPF cut off) & separate Analog Hi-Fi detection
        val hpfAlsaControls = alsaControls.filter { HPF_CTRL_REGEX.matches(it.name) }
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

        // 5. Supported Bit Depths & Sample Rates discovered from XML + ALSA format/rate ENUMs
        val allEnumStrings = alsaControls.flatMap { it.enumOptions }.joinToString(" ")
        val supportedBits = buildList {
            add(BitDepthOption.STOCK)
            add(BitDepthOption.BIT_16)
            add(BitDepthOption.BIT_24)
            val has32 = combinedPolicy.contains("32") || allEnumStrings.contains("S32_LE", ignoreCase = true)
            if (has32 || combinedPolicy.isBlank()) add(BitDepthOption.BIT_32)
            val hasFloat = combinedPolicy.contains("PCM_FLOAT", ignoreCase = true) || has32
            if (hasFloat || combinedPolicy.isBlank()) add(BitDepthOption.FLOAT)
        }

        val supportedRates = buildList {
            add(SampleRateOption.STOCK)
            add(SampleRateOption.HZ_44100)
            add(SampleRateOption.HZ_48000)
            add(SampleRateOption.HZ_96000)
            val supports192 = combinedPolicy.contains("192000") || allEnumStrings.contains("KHZ_192", ignoreCase = true) || combinedPolicy.isBlank()
            if (supports192) add(SampleRateOption.HZ_192000)
            val supports384 = combinedPolicy.contains("384000") || allEnumStrings.contains("KHZ_384", ignoreCase = true) || combinedPolicy.isBlank()
            if (supports384) add(SampleRateOption.HZ_384000)
        }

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
            stockVolumeSteps = (currentMediaVolStepsProp ?: TweakConfig.VOLUME_STEPS_MIN)
                .coerceIn(TweakConfig.VOLUME_STEPS_MIN, TweakConfig.VOLUME_STEPS_MAX),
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
        val ordered = LinkedHashMap<String, String>()
        val controlsByName = hw.alsaControls.associateBy { it.name }

        fun pickEnum(ctrl: AlsaControlInfo, vararg preferred: String): String? {
            if (ctrl.type != AlsaControlType.ENUM) return null
            if (ctrl.enumOptions.isEmpty()) return preferred.firstOrNull()
            for (cand in preferred) {
                ctrl.enumOptions.firstOrNull { it.equals(cand, ignoreCase = true) }?.let { return it }
            }
            return null
        }

        fun setIfValid(ctrl: AlsaControlInfo, value: String) {
            when (ctrl.type) {
                AlsaControlType.ENUM -> {
                    val match = pickEnum(ctrl, value) ?: return
                    ordered[ctrl.name] = match
                }
                AlsaControlType.INT -> {
                    val v = value.toIntOrNull()
                    if (v != null && ctrl.minInt != null && ctrl.maxInt != null) {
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

        if (!config.hardwareTinymixTweaks) {
            return emptyList()
        }

        // 1. Dynamic Media Volume Gain (strictly from discovered ALSA or XML controls)
        config.mediaVolumeGain?.let { vol ->
            val existingRx = hw.alsaControls.filter { isRxVolumeControl(it.name) }
            if (existingRx.isNotEmpty()) {
                existingRx.forEach { setIfValid(it, vol.toString()) }
            } else {
                hw.capabilities.rxVolumeControlNames.forEach { name ->
                    ordered[name] = vol.toString()
                }
            }
        }

        // 2. Dynamic Mic Sensitivity Gain (only on MIC controls that exist)
        config.micSensitivityGain?.let { mic ->
            val existingMic = hw.alsaControls.filter { isMicVolumeControl(it.name) }
            if (existingMic.isNotEmpty()) {
                existingMic.forEach { setIfValid(it, mic.toString()) }
            } else {
                hw.capabilities.micVolumeControlNames.forEach { name ->
                    ordered[name] = mic.toString()
                }
            }
        }

        val targetAlsaFormat = config.bitDepth.alsaFormat
        val targetMax24Format = config.bitDepth.maxAlsaFormat24
        val targetMax24Bits = config.bitDepth.maxBitWidth24
        val targetRate = config.sampleRate.alsaRate
        val targetMax192 = config.sampleRate.maxRate192
        val targetMtkRate = config.sampleRate.mtkRate

        // 3. Dynamically inspect every real ALSA control on the device
        for (ctrl in hw.alsaControls) {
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
                low.contains("compander") && !low.contains("rcv") -> setIfValid(ctrl, "0")

                // HiFi filter & headphone power/interpolator modes
                low == "hifi filter" -> setIfValid(ctrl, "1")
                low == "hifi function" -> pickEnum(ctrl, "On", "ON", "1")?.let { ordered[name] = it }
                low == "rx_hph_pwr_mode" -> pickEnum(ctrl, "HIFI", "LOHIFI")?.let { ordered[name] = it }
                low == "rx hph mode" -> pickEnum(ctrl, "CLS_H_HIFI", "CLS_H_LOHIFI", "HD2")?.let { ordered[name] = it }
                low == "rx_hph hd2 mode" || low == "rx hph hd2 mode" -> pickEnum(ctrl, "ON", "On", "1")?.let { ordered[name] = it }
                low == "hph interpolator mode" -> pickEnum(ctrl, "PURE_HIFI", "HIFI")?.let { ordered[name] = it }
                low == "hph type" -> pickEnum(ctrl, "HQ", "HIFI")?.let { ordered[name] = it }
                low == "boost class-h tracking enable" -> setIfValid(ctrl, "1")
                low == "dre dre switch" -> setIfValid(ctrl, "1")

                // High-performance ADC microphone recording mode
                Regex("""^(va_)?dec[0-7]\s+mode$""", RegexOption.IGNORE_CASE).matches(name) ->
                    pickEnum(ctrl, "ADC_HIGH_PERF")?.let { ordered[name] = it }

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

                // Dynamic Bit-Depth ALSA controls (only when user changed bitDepth != STOCK)
                targetAlsaFormat != null && (
                    low == "afe input bit format" ||
                        Regex("""^(rx_cdc_dma_rx|usb_audio_rx|usb_audio_tx|tx_cdc_dma_tx)[_0-9]*\s+format$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, targetAlsaFormat, targetMax24Format ?: targetAlsaFormat)?.let { ordered[name] = it }
                }

                targetMax24Format != null && (
                    Regex("""^(wsa_cdc_dma_rx|tert_tdm_rx|tert_mi2s|slim_|va_cdc_dma_tx|display port|ec reference)[_0-9a-z ]*(bit )?format$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, targetMax24Format)?.let { ordered[name] = it }
                }

                targetMax24Bits != null && low == "asm bit width" -> {
                    pickEnum(ctrl, targetMax24Bits)?.let { ordered[name] = it }
                }

                // Dynamic Sample-Rate ALSA controls (only when user changed sampleRate != STOCK)
                config.sampleRate != SampleRateOption.STOCK && (
                    Regex("""^(rx_cdc_dma_rx|usb_audio_rx|usb_audio_tx|tx_cdc_dma_tx)[_0-9]*\s+samplerate$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, targetRate, targetMax192)?.let { ordered[name] = it }
                }

                config.sampleRate != SampleRateOption.STOCK && (
                    Regex("""^(wsa_cdc_dma_rx|tert_mi2s|va_cdc_dma_tx)[_0-9]*\s+samplerate$""", RegexOption.IGNORE_CASE).matches(name)
                    ) -> {
                    pickEnum(ctrl, targetMax192)?.let { ordered[name] = it }
                }

                config.sampleRate != SampleRateOption.STOCK &&
                    low.contains("samplerate") && ctrl.type == AlsaControlType.INT -> {
                    setIfValid(ctrl, targetMtkRate)
                }
            }
        }

        // Preserve any TFA98XX ANA Volume if present on device and user enabled hardware tweaks
        controlsByName["TFA98XX ANA Volume"]?.let { tfaCtrl ->
            if (tfaCtrl.type == AlsaControlType.INT) {
                val safeAna = (tfaCtrl.currentValue.toIntOrNull() ?: 7).coerceIn(tfaCtrl.minInt ?: 0, tfaCtrl.maxInt ?: 15)
                ordered[tfaCtrl.name] = safeAna.toString()
            }
        }

        return ordered.entries.map { TinymixRule(it.key, it.value) }
    }

    fun extractCurvePoints(xml: String, refStartRegex: Regex): List<VolumeCurvePoint> {
        val m = refStartRegex.find(xml) ?: return emptyList()
        val endIdx = xml.indexOf("</reference>", m.range.last)
        if (endIdx < 0) return emptyList()
        val block = xml.substring(m.range.first, endIdx)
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
        return if (maxIndex == 160) {
            listOf(
                VolumeCurvePoint(0, -6400),
                VolumeCurvePoint(40, -3800),
                VolumeCurvePoint(100, -1600),
                VolumeCurvePoint(160, -200),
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
