package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class TweakComplianceState {
    /** All applicable parameters for this tweak are already satisfied in the live system. */
    ALREADY_DONE,
    /** Some parameters are already satisfied in the ROM/system, while others still need patching. */
    PARTIAL,
    /** None (or virtually none) of the target parameters are satisfied yet; recommended to apply. */
    RECOMMENDED,
    /** No applicable controls, properties, or config files exist on this device. */
    UNAVAILABLE,
}

@Serializable
enum class TweakCheckId {
    DRC_LIMITERS,
    SAFE_VOLUME_AAC_DRC,
    PAL_POWER_THROTTLING,
    HAL_HIFI_OFFLOAD,
    HPF_4HZ,
    HEADPHONE_ANALOG_HIFI,
    HARDWARE_TINYMIX,
    BUILDPROP_RESAMPLER,
    BLUETOOTH_OPTIMIZATION,
    VENDOR_FEATURES,
    USB_DAC_MIC_FIX,
    DISABLE_SPATIALIZER,
    DISABLE_OEM_EFFECTS,
    AAUDIO_MMAP,
    HIFI_DIRECT_PATH,
    DIRECT_PCM_ROUTING,
    DISABLE_ALL_EFFECTS,
}

@Serializable
data class TweakComplianceItem(
    val id: TweakCheckId,
    val state: TweakComplianceState,
    val satisfiedCount: Int = 0,
    val totalCount: Int = 0,
    val evidence: String = "",
) {
    val isMultiParam: Boolean get() = totalCount > 1

    val progressFraction: Float
        get() = when {
            state == TweakComplianceState.ALREADY_DONE -> 1f
            totalCount <= 0 -> 0f
            else -> (satisfiedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        }

    val percent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

/**
 * Pure, stateless auditor that inspects real live device state (system properties, ALSA tinymix
 * controls, sysfs nodes, and ALL active XML/conf configs with comments & protected voice paths
 * filtered identically to [AudioPatchFunctions]) so every single installer tweak has an exact 1:1
 * compliance verdict across Xiaomi, Realme, OnePlus, Oppo, Vivo, Samsung, Google Pixel, and AOSP.
 */
object TweakComplianceAuditor {

    data class AuditInputs(
        val hw: DeviceHardwareProfile,
        val liveProps: Map<String, String> = emptyMap(),
        val mixerXmlSamples: List<String> = emptyList(),
        val audioPolicyXmlSamples: List<String> = emptyList(),
        val platformInfoXmlSamples: List<String> = emptyList(),
        val resourceManagerXmlSamples: List<String> = emptyList(),
        val audioConfigsXmlSamples: List<String> = emptyList(),
        val audioEffectsXmlSamples: List<String> = emptyList(),
        val audioEffectsConfSamples: List<String> = emptyList(),
        val ioPolicyConfSamples: List<String> = emptyList(),
        val deviceFeaturesXmlSamples: List<String> = emptyList(),
        val deviceFeaturesNewXmlSamples: List<String> = emptyList(),
        val audioParamOptionsXmlSamples: List<String> = emptyList(),
        val aurisysConfigXmlSamples: List<String> = emptyList(),
        val audioDeviceXmlSamples: List<String> = emptyList(),
        val liveSysfsValues: Map<String, String> = emptyMap(),
        val activeConfig: TweakConfig = TweakConfig(),
    )

    fun audit(inputs: AuditInputs): Map<TweakCheckId, TweakComplianceItem> {
        val out = LinkedHashMap<TweakCheckId, TweakComplianceItem>()
        out[TweakCheckId.DRC_LIMITERS] = auditDrcAndLimiters(inputs)
        out[TweakCheckId.SAFE_VOLUME_AAC_DRC] = auditSafeVolumeAndAacDrc(inputs)
        out[TweakCheckId.PAL_POWER_THROTTLING] = auditPalPowerThrottling(inputs)
        out[TweakCheckId.HAL_HIFI_OFFLOAD] = auditHalHifiAndOffload(inputs)
        out[TweakCheckId.HPF_4HZ] = auditHpf4Hz(inputs)
        out[TweakCheckId.HEADPHONE_ANALOG_HIFI] = auditHeadphoneAnalogHifi(inputs)
        out[TweakCheckId.HARDWARE_TINYMIX] = auditTinymix(inputs)
        out[TweakCheckId.BUILDPROP_RESAMPLER] = auditPropsGroup(
            id = TweakCheckId.BUILDPROP_RESAMPLER,
            resolution = AudioPatchFunctions.resolveSystemProps(
                TweakConfig(
                    buildPropEngineTweaks = true,
                    bitDepth = inputs.activeConfig.bitDepth,
                    sampleRate = inputs.activeConfig.sampleRate,
                    wiredSampleRate = inputs.activeConfig.wiredSampleRate,
                    speakerSampleRate = inputs.activeConfig.speakerSampleRate,
                    usbSampleRate = inputs.activeConfig.usbSampleRate,
                ),
                inputs.hw,
                inputs.liveProps,
            ),
            liveProps = inputs.liveProps,
        )
        out[TweakCheckId.BLUETOOTH_OPTIMIZATION] = auditPropsGroup(
            id = TweakCheckId.BLUETOOTH_OPTIMIZATION,
            resolution = AudioPatchFunctions.resolveSystemProps(
                TweakConfig(bluetoothOptimization = true),
                inputs.hw,
                inputs.liveProps,
            ),
            liveProps = inputs.liveProps,
        )
        out[TweakCheckId.VENDOR_FEATURES] = auditVendorFeatures(inputs)
        out[TweakCheckId.USB_DAC_MIC_FIX] = auditUsbMicFix(inputs)
        out[TweakCheckId.DISABLE_SPATIALIZER] = auditSpatializer(inputs)
        out[TweakCheckId.DISABLE_OEM_EFFECTS] = auditOemEffects(inputs)
        out[TweakCheckId.AAUDIO_MMAP] = auditAaudioMmap(inputs)
        out[TweakCheckId.HIFI_DIRECT_PATH] = auditHifiDirectPath(inputs)
        out[TweakCheckId.DIRECT_PCM_ROUTING] = auditDirectPcm(inputs)
        out[TweakCheckId.DISABLE_ALL_EFFECTS] = auditDisableAllEffects(inputs)
        return out
    }

    /**
     * 1. Pure DRC, Companders & Hardware Limiters:
     * - `speaker_drc_enabled` in audio_policy*.xml (comments stripped)
     * - Non-voice mixer_paths COMP/Compander/MBDRC/DRC/Softclip/bool Noise Gate (same filter as patchMixerPathsDrc)
     * - MTK BesLoudness in AudioParamOptions*.xml + besloudness_state prop (MTK only)
     */
    private fun auditDrcAndLimiters(inputs: AuditInputs): TweakComplianceItem {
        var satisfied = 0
        var total = 0
        val notes = mutableListOf<String>()

        // 1. speaker_drc_enabled in audio_policy*.xml (strip XML comments)
        val policyClean = inputs.audioPolicyXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        val drcAttrRegex = Regex("""speaker_drc_enabled="(true|false)"""", RegexOption.IGNORE_CASE)
        val drcMatches = drcAttrRegex.findAll(policyClean).toList()
        if (drcMatches.isNotEmpty()) {
            total++
            val anyDrcTrue = drcMatches.any { it.groupValues[1].equals("true", ignoreCase = true) }
            if (!anyDrcTrue) {
                satisfied++
                notes += "speaker_drc=off"
            } else {
                notes += "speaker_drc=on"
            }
        }

        // 2. Non-voice hardware mixer compander / MBDRC / DRC / Softclip / boolean Noise Gate switches
        val nonVoiceLines = inputs.mixerXmlSamples.flatMap { AudioPatchFunctions.extractNonVoiceMixerLines(it) }
        val mixerDrcActiveByName = LinkedHashMap<String, Boolean>()
        for (line in nonVoiceLines) {
            if (!AudioPatchFunctions.VOICE_LINE_REGEX.containsMatchIn(line)) {
                for (m in AudioPatchFunctions.MIXER_DRC_CTL_REGEX.findAll(line)) {
                    val ctlName = m.groupValues[1]
                    val enabled = AudioPatchFunctions.isMixerToggleEnabledValue(m.groupValues[2])
                    mixerDrcActiveByName[ctlName] = (mixerDrcActiveByName[ctlName] == true) || enabled
                }
            }
            for (m in AudioPatchFunctions.MIXER_NOISE_GATE_BOOL_REGEX.findAll(line)) {
                val ctlName = m.groupValues[1]
                val rawVal = m.groupValues[2]
                if (AudioPatchFunctions.isBooleanNoiseGateValue(rawVal)) {
                    val enabled = AudioPatchFunctions.isMixerToggleEnabledValue(rawVal)
                    mixerDrcActiveByName[ctlName] = (mixerDrcActiveByName[ctlName] == true) || enabled
                }
            }
        }
        if (mixerDrcActiveByName.isNotEmpty()) {
            val mixerTot = mixerDrcActiveByName.size
            val mixerOff = mixerDrcActiveByName.values.count { !it }
            satisfied += mixerOff
            total += mixerTot
            notes += if (mixerOff == mixerTot) "mixer DRC=off" else "mixer DRC $mixerOff/$mixerTot"
        }

        // 3. MTK BesLoudness & Android AAC Decoder DRC props (PropTweakGroup.LIMITERS_DRC)
        val paramOptClean = inputs.audioParamOptionsXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        var mtkSat = 0
        var mtkTot = 0
        for ((k, want) in AudioPatchFunctions.MTK_BESLOUDNESS_PARAMS) {
            val matches = Regex("""Param\s+name="${Regex.escape(k)}"\s+value="([^"]*)"""").findAll(paramOptClean).toList()
            if (matches.isNotEmpty()) {
                mtkTot++
                if (matches.all { it.groupValues[1].equals(want, ignoreCase = true) }) mtkSat++
            }
        }
        val truth = inputs.hw.propTruth
        if (truth != null && truth.isComplete) {
            val resolution = AudioPatchFunctions.resolveSystemProps(
                TweakConfig(disableLimitersAndDrc = true),
                inputs.hw,
                inputs.liveProps,
            )
            val drcPropsAudit = auditPropsGroup(TweakCheckId.DRC_LIMITERS, resolution, inputs.liveProps)
            if (drcPropsAudit.state != TweakComplianceState.UNAVAILABLE && drcPropsAudit.totalCount > 0) {
                satisfied += drcPropsAudit.satisfiedCount
                total += drcPropsAudit.totalCount
                notes += "AAC/DRC props ${drcPropsAudit.satisfiedCount}/${drcPropsAudit.totalCount}"
            }
        } else {
            if (inputs.hw.isMtk) {
                mtkTot++
                if (inputs.liveProps["persist.vendor.audiohal.besloudness_state"]?.trim() == "0") mtkSat++
            }
            val aacExpected = listOf(
                "ro.aac_drc_effect_type" to "-1",
                "aac_drc_heavy" to "0",
                "aac_drc_cut" to "0",
                "aac_drc_boost" to "0",
                "aac_drc_enc_target_level" to "0",
                "aac_drc_reference_level" to "-1",
            )
            val anyAacPropPresent = aacExpected.any { (k, _) -> !inputs.liveProps[k].isNullOrBlank() }
            if (anyAacPropPresent) {
                var aacSat = 0
                for ((k, want) in aacExpected) {
                    if (inputs.liveProps[k]?.trim().equals(want, ignoreCase = true)) aacSat++
                }
                satisfied += aacSat
                total += aacExpected.size
                notes += "AAC DRC $aacSat/${aacExpected.size}"
            }
        }
        if (mtkTot > 0) {
            satisfied += mtkSat
            total += mtkTot
            notes += "BesLoudness $mtkSat/$mtkTot"
        }

        if (total == 0) {
            return TweakComplianceItem(TweakCheckId.DRC_LIMITERS, TweakComplianceState.UNAVAILABLE)
        }
        return buildItem(TweakCheckId.DRC_LIMITERS, satisfied, total, notes.joinToString(" · "))
    }

    /**
     * 2. Android Safe Headphone Volume Bypass Props (`audio.safemedia.*`).
     */
    private fun auditSafeVolumeAndAacDrc(inputs: AuditInputs): TweakComplianceItem {
        val truth = inputs.hw.propTruth
        if (truth != null && truth.isComplete) {
            val resolution = AudioPatchFunctions.resolveSystemProps(
                TweakConfig(bypassSafeVolumeAndAacDrc = true),
                inputs.hw,
                inputs.liveProps,
            )
            return auditPropsGroup(TweakCheckId.SAFE_VOLUME_AAC_DRC, resolution, inputs.liveProps)
        }

        var safeSat = 0
        var safeTot = 1
        if (inputs.liveProps["audio.safemedia.bypass"]?.trim().equals("true", ignoreCase = true)) {
            safeSat++
        }
        for (forceKey in listOf("audio.safemedia.force", "audio.safemedia.csd.force")) {
            val raw = inputs.liveProps[forceKey]?.trim().orEmpty()
            if (raw.isNotEmpty()) {
                safeTot++
                if (SystemPropCatalog.isPropValueEquivalent(raw, "false")) safeSat++
            }
        }

        return buildItem(TweakCheckId.SAFE_VOLUME_AAC_DRC, safeSat, safeTot, "SafeVol $safeSat/$safeTot")
    }

    /**
     * 3. Qualcomm PAL / SmartPA Battery & Thermal Power Throttling (strictly resourcemanager*.xml).
     */
    private fun auditPalPowerThrottling(inputs: AuditInputs): TweakComplianceItem {
        if (inputs.resourceManagerXmlSamples.isEmpty()) {
            return TweakComplianceItem(TweakCheckId.PAL_POWER_THROTTLING, TweakComplianceState.UNAVAILABLE)
        }
        val rmClean = inputs.resourceManagerXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        val halTruth = inputs.hw.capabilities.halTruth
        var sat = 0
        var tot = 0
        val notes = mutableListOf<String>()

        for (key in AudioPatchFunctions.PAL_THROTTLING_FALSE_KEYS) {
            if (!halTruth.isKeyAlive(key)) continue
            val matches = Regex("""param\s+key\s*=\s*"${Regex.escape(key)}"\s+value\s*=\s*"([^"]*)"""").findAll(rmClean).toList()
            if (matches.isNotEmpty()) {
                tot++
                if (matches.all { it.groupValues[1].equals("false", ignoreCase = true) }) sat++
            }
        }
        if (halTruth.isKeyAlive("logging_level")) {
            val logMatches = Regex("""param\s+key\s*=\s*"logging_level"\s+value\s*=\s*"([^"]*)"""").findAll(rmClean).toList()
            if (logMatches.isNotEmpty()) {
                tot++
                if (logMatches.all { it.groupValues[1].trim() == "0" }) sat++
            }
        }

        val batGainBlocks = extractLineRangeBlocks(
            rmClean,
            Regex("""<[^>]*(smartpa|bat|battery|vbat)[^>]*gain[^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""</[^>]*gain[^>]*>""", RegexOption.IGNORE_CASE),
        )
        if (batGainBlocks.isNotEmpty()) {
            tot++
            val anyThrottled = batGainBlocks.any { block ->
                Regex("""(?:gain|value)\s*=\s*"-[0-9.]+"""").containsMatchIn(block) ||
                    Regex("""<bat_to_dblvl_map\b[^>]*\blevel\s*=\s*"[1-9][0-9]*"""", RegexOption.IGNORE_CASE).containsMatchIn(block)
            }
            if (!anyThrottled) {
                sat++
                notes += "vbat gain=0"
            } else {
                notes += "vbat throttled"
            }
        }

        if (tot == 0) {
            return TweakComplianceItem(TweakCheckId.PAL_POWER_THROTTLING, TweakComplianceState.UNAVAILABLE)
        }
        val summary = (listOf("PAL PM $sat/$tot") + notes).joinToString(" · ")
        return buildItem(TweakCheckId.PAL_POWER_THROTTLING, sat, tot, summary)
    }

    /**
     * 4. HAL Hi-Fi, Native 44.1 kHz, Fractional SR, Hardware Offload Flags & Kernel Audio Sysfs.
     */
    private fun auditHalHifiAndOffload(inputs: AuditInputs): TweakComplianceItem {
        var sat = 0
        var tot = 0
        val notes = mutableListOf<String>()

        val halTruth = inputs.hw.capabilities.halTruth
        // A. audio_platform_info*.xml
        val piClean = inputs.platformInfoXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        var piSat = 0
        var piTot = 0
        for ((k, want) in AudioPatchFunctions.PLATFORM_INFO_HIFI_KEYS) {
            if (!halTruth.isKeyAlive(k)) continue
            val matches = Regex("""param\s+key\s*=\s*"${Regex.escape(k)}"\s+value\s*=\s*"([^"]*)"""").findAll(piClean).toList()
            if (matches.isNotEmpty()) {
                piTot++
                if (matches.all { it.groupValues[1].equals(want, ignoreCase = true) }) piSat++
            }
        }
        if (piTot > 0) {
            sat += piSat
            tot += piTot
            notes += "Platform $piSat/$piTot"
        }

        // B. resourcemanager*.xml Hi-Fi & native offload params + wired fractional_sr
        val rmClean = inputs.resourceManagerXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        var rmSat = 0
        var rmTot = 0
        if (halTruth.isKeyAlive("hifi_filter")) {
            val hifiMatches = Regex("""param\s+key\s*=\s*"hifi_filter"\s+value\s*=\s*"([^"]*)"""").findAll(rmClean).toList()
            if (hifiMatches.isNotEmpty()) {
                rmTot++
                if (hifiMatches.all { it.groupValues[1].equals("true", ignoreCase = true) }) rmSat++
            }
            val hasCommentedHifiFilter = inputs.resourceManagerXmlSamples.any {
                AudioPatchFunctions.hasCommentedHifiFilterHeadphoneSection(it)
            }
            val hasActiveHifiFilterSection = rmClean.contains("headphones-hifi-filter")
            if (hasCommentedHifiFilter || hasActiveHifiFilterSection) {
                rmTot++
                if (!hasCommentedHifiFilter && hasActiveHifiFilterSection) rmSat++
            }
        }
        if (halTruth.isKeyAlive("native_audio_mode")) {
            val naMatches = Regex("""param\s+key\s*=\s*"native_audio_mode"\s+value\s*=\s*"([^"]*)"""").findAll(rmClean).toList()
            if (naMatches.isNotEmpty()) {
                rmTot++
                if (naMatches.all { it.groupValues[1].lowercase() in HalBinaryTruthCatalog.NATIVE_AUDIO_MODE_ENABLED_VALUES }) rmSat++
            }
        }
        if (halTruth.isKeyAlive("max_nonTunnel_sessions")) {
            val ntMatches = Regex("""param\s+key\s*=\s*"max_nonTunnel_sessions"\s+value\s*=\s*"([^"]*)"""").findAll(rmClean).toList()
            if (ntMatches.isNotEmpty()) {
                rmTot++
                if (ntMatches.all { (it.groupValues[1].toIntOrNull() ?: 0) >= 8 }) rmSat++
            }
        }
        if (halTruth.isKeyAlive("fractional_sr")) {
            val wiredBlocks = extractLineRangeBlocks(
                rmClean,
                Regex("""<id>PAL_DEVICE_OUT_WIRED_(HEADPHONE|HEADSET)</id>"""),
                Regex("""</out-device>"""),
            ).filter { it.contains("<fractional_sr>") }
            if (wiredBlocks.isNotEmpty()) {
                rmTot++
                if (wiredBlocks.all { !it.contains("<fractional_sr>0</fractional_sr>") }) rmSat++
            }
        }
        if (rmClean.contains("</config_params>")) {
            val injectedKeys = listOf(
                "native_audio_44.1k_support",
                "bit_perfect_supported",
                "usb_output_direct_pcm",
                "usb_offload_burst_mode",
            ).filter { !halTruth.isComplete || halTruth.isKeyAlive(it) }
            for (key in injectedKeys) {
                rmTot++
                val m = Regex("""param\s+key="${Regex.escape(key)}"\s+value="([^"]*)"""").findAll(rmClean).toList()
                if (m.isNotEmpty() && m.all { it.groupValues[1].equals("true", ignoreCase = true) }) rmSat++
            }
        }
        if (rmTot > 0) {
            sat += rmSat
            tot += rmTot
            notes += "PAL Hi-Fi $rmSat/$rmTot"
        }

        // C. audio_configs*.xml
        if (!halTruth.isComplete || halTruth.readsAudioConfigsXml) {
            val cfgClean = inputs.audioConfigsXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
            var cfgSat = 0
            var cfgTot = 0
            for ((k, want) in AudioPatchFunctions.AUDIO_CONFIGS_HIFI_CHECK_KEYS) {
                if (!halTruth.isKeyAlive(k)) continue
                val matches = Regex(""""${Regex.escape(k)}"\s+value="([^"]*)"""").findAll(cfgClean).toList()
                if (matches.isNotEmpty()) {
                    cfgTot++
                    if (matches.all { it.groupValues[1].equals(want, ignoreCase = true) }) cfgSat++
                }
            }
            if (cfgTot > 0) {
                sat += cfgSat
                tot += cfgTot
                notes += "Offload $cfgSat/$cfgTot"
            }
        }

        // D. MTK Hi-Fi XMLs (AudioParamOptions, audio_device, aurisys_config)
        val paramOptClean = inputs.audioParamOptionsXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        var mtkSat = 0
        var mtkTot = 0
        for ((k, want) in AudioPatchFunctions.MTK_HIFI_PARAMS) {
            val matches = Regex("""Param\s+name="${Regex.escape(k)}"\s+value="([^"]*)"""").findAll(paramOptClean).toList()
            if (matches.isNotEmpty()) {
                mtkTot++
                if (matches.all { it.groupValues[1].equals(want, ignoreCase = true) }) mtkSat++
            }
        }
        val audioDevClean = inputs.audioDeviceXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        val spkClassMatches = Regex("""name="Audio_Speaker_class_Switch"\s+value="([^"]*)"""").findAll(audioDevClean).toList()
        if (spkClassMatches.isNotEmpty()) {
            mtkTot++
            if (spkClassMatches.all { it.groupValues[1].equals("CLASSH", ignoreCase = true) }) mtkSat++
        }
        if (mtkTot > 0) {
            sat += mtkSat
            tot += mtkTot
            notes += "MTK Hi-Fi $mtkSat/$mtkTot"
        }

        // E. Kernel sysfs (maximum_substreams / high_perf_mode / impedance_detect_en)
        var sysSat = 0
        var sysTot = 0
        for (p in inputs.hw.inventory.substreamsSysfs) {
            sysTot++
            val cur = inputs.liveSysfsValues[p]?.trim()?.toIntOrNull()
            if (cur != null && cur >= 4096) sysSat++
        }
        for (p in inputs.hw.inventory.highPerfSysfs) {
            sysTot++
            val cur = inputs.liveSysfsValues[p]?.trim()
            if (cur == "1" || cur.equals("Y", ignoreCase = true) || cur.equals("true", ignoreCase = true)) sysSat++
        }
        if (sysTot > 0) {
            sat += sysSat
            tot += sysTot
            notes += "sysfs $sysSat/$sysTot"
        }

        if (tot == 0) {
            return TweakComplianceItem(TweakCheckId.HAL_HIFI_OFFLOAD, TweakComplianceState.UNAVAILABLE)
        }
        return buildItem(TweakCheckId.HAL_HIFI_OFFLOAD, sat, tot, notes.joinToString(" · "))
    }

    /**
     * 5. Strictly 4 Hz High-Pass Filter (`RX[0-9] HPF cut off`).
     * Never falls back to `RX_HPH_PWR_MODE` / `RX HPH Mode` — codecs without HPF cut-off report UNAVAILABLE.
     */
    private fun auditHpf4Hz(inputs: AuditInputs): TweakComplianceItem {
        val hpfAlsa = inputs.hw.alsaControls.filter {
            Regex("""^RX[0-9]\s+HPF\s+cut\s+off$""", RegexOption.IGNORE_CASE).matches(it.name)
        }
        val nonVoiceLines = inputs.mixerXmlSamples.flatMap { AudioPatchFunctions.extractNonVoiceMixerLines(it) }
        val hpfXmlByName = LinkedHashMap<String, MutableList<String>>()
        val xmlHpfRegex = Regex("""name="(RX[0-9]\s+HPF\s+cut\s+off)"\s+value="([^"]*)"""", RegexOption.IGNORE_CASE)
        for (line in nonVoiceLines) {
            for (m in xmlHpfRegex.findAll(line)) {
                hpfXmlByName.getOrPut(m.groupValues[1]) { mutableListOf() }.add(m.groupValues[2])
            }
        }

        if (hpfAlsa.isEmpty() && hpfXmlByName.isEmpty()) {
            return TweakComplianceItem(TweakCheckId.HPF_4HZ, TweakComplianceState.UNAVAILABLE)
        }

        var sat = 0
        var tot = 0
        val sampleLabels = mutableListOf<String>()

        if (hpfXmlByName.isNotEmpty()) {
            for ((_, vals) in hpfXmlByName) {
                tot++
                if (vals.all { it.contains("4HZ", ignoreCase = true) }) sat++
            }
            val firstVal = hpfXmlByName.values.first().firstOrNull().orEmpty().ifBlank { "—" }
            sampleLabels += "XML: $firstVal"
        }
        if (hpfAlsa.isNotEmpty()) {
            for (ctrl in hpfAlsa) {
                tot++
                if (ctrl.currentValue.contains("4HZ", ignoreCase = true)) sat++
            }
            val firstAlsa = hpfAlsa.first().currentValue.ifBlank { "—" }
            sampleLabels += "ALSA: $firstAlsa"
        }

        return buildItem(
            id = TweakCheckId.HPF_4HZ,
            satisfied = sat,
            total = tot,
            evidence = "${sampleLabels.joinToString(" · ")} ($sat/$tot)",
        )
    }

    /**
     * 6. Codec Hi-Fi Analog Mode & SmartPA Mixer Tuning (non-voice `mixer_paths*.xml`, 1:1 with patchMixerPathsAnalogHifi).
     */
    private fun auditHeadphoneAnalogHifi(inputs: AuditInputs): TweakComplianceItem {
        val nonVoiceLines = inputs.mixerXmlSamples.flatMap { AudioPatchFunctions.extractNonVoiceMixerLines(it) }
        if (nonVoiceLines.isEmpty()) {
            return TweakComplianceItem(TweakCheckId.HEADPHONE_ANALOG_HIFI, TweakComplianceState.UNAVAILABLE)
        }
        val nonVoiceJoined = nonVoiceLines.joinToString("\n")
        val targets = AudioPatchFunctions.resolveAnalogHifiTargets(nonVoiceJoined, inputs.hw)
        val alsaByName = inputs.hw.alsaControls.associateBy { it.name.lowercase() }

        val ctlRegex = Regex("""name="([^"]+)"\s+value="([^"]*)"""")
        val valuesByCtl = LinkedHashMap<String, MutableList<String>>()
        for (line in nonVoiceLines) {
            for (m in ctlRegex.findAll(line)) {
                val name = m.groupValues[1]
                if (targets.containsKey(name)) {
                    valuesByCtl.getOrPut(name) { mutableListOf() }.add(m.groupValues[2])
                }
            }
        }
        if (valuesByCtl.isEmpty()) {
            return TweakComplianceItem(TweakCheckId.HEADPHONE_ANALOG_HIFI, TweakComplianceState.UNAVAILABLE)
        }

        var sat = 0
        val pending = mutableListOf<String>()
        for ((name, vals) in valuesByCtl) {
            val expected = targets.getValue(name)
            val type = alsaByName[name.lowercase()]?.type ?: AlsaControlType.UNKNOWN
            val allMatch = vals.all {
                alsaValuesMatch(it, expected, type) || AudioPatchFunctions.isAnalogHifiAtOrAbove(name, it, expected)
            }
            if (allMatch) {
                sat++
            } else if (pending.size < 3) {
                val firstMismatch = vals.firstOrNull {
                    !alsaValuesMatch(it, expected, type) && !AudioPatchFunctions.isAnalogHifiAtOrAbove(name, it, expected)
                }.orEmpty()
                pending += "$name=$firstMismatch→$expected"
            }
        }
        val total = valuesByCtl.size
        val evidence = if (sat == total) {
            "mixer Hi-Fi $sat/$total"
        } else {
            "mixer Hi-Fi $sat/$total" + if (pending.isNotEmpty()) " · ${pending.joinToString(", ")}" else ""
        }
        return buildItem(TweakCheckId.HEADPHONE_ANALOG_HIFI, sat, total, evidence)
    }

    /**
     * 7. Live ALSA tinymix Tuning (excludes passthrough TFA98XX ANA Volume from inflating compliance).
     */
    private fun auditTinymix(inputs: AuditInputs): TweakComplianceItem {
        val hw = inputs.hw
        if (hw.alsaControls.isEmpty()) {
            return TweakComplianceItem(TweakCheckId.HARDWARE_TINYMIX, TweakComplianceState.UNAVAILABLE)
        }
        val targetRules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            config = TweakConfig(hardwareTinymixTweaks = true),
            hw = hw,
        ).filterNot { it.control == "TFA98XX ANA Volume" }

        if (targetRules.isEmpty()) {
            return TweakComplianceItem(TweakCheckId.HARDWARE_TINYMIX, TweakComplianceState.UNAVAILABLE)
        }
        val byName = hw.alsaControls.associateBy { it.name }
        var sat = 0
        val pendingNames = mutableListOf<String>()
        for (rule in targetRules) {
            val ctrl = byName[rule.control] ?: continue
            if (alsaValuesMatch(ctrl.currentValue, rule.value, ctrl.type)) {
                sat++
            } else if (pendingNames.size < 3) {
                pendingNames += rule.control
            }
        }
        val total = targetRules.size
        val evidence = if (sat == total) {
            "ALSA $sat/$total"
        } else {
            "ALSA $sat/$total" + if (pendingNames.isNotEmpty()) " · ${pendingNames.joinToString(", ")}" else ""
        }
        return buildItem(TweakCheckId.HARDWARE_TINYMIX, sat, total, evidence)
    }

    /**
     * 10. Hidden Vendor Firmware Flags (`<codename>.xml`, OPLUS feature XMLs & `DeviceFeatures.xml`).
     */
    private fun auditVendorFeatures(inputs: AuditInputs): TweakComplianceItem {
        if (!inputs.hw.inventory.hasVendorFeatures) {
            return TweakComplianceItem(TweakCheckId.VENDOR_FEATURES, TweakComplianceState.UNAVAILABLE)
        }
        val featClean = inputs.deviceFeaturesXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        val featNewClean = inputs.deviceFeaturesNewXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }

        var sat = 0
        var total = 0
        val notes = mutableListOf<String>()

        if (featClean.isNotBlank()) {
            var fSat = 0
            var fTot = 0
            for (feat in AudioPatchFunctions.resolveAllowedVendorFeatures(inputs.hw)) {
                val esc = Regex.escape(feat)
                val regex = Regex(
                    """name="$esc"[^>]*>\s*(true|false)\s*</|name="$esc"[^>]*\bvalue=["']?(true|false)["']?""",
                    RegexOption.IGNORE_CASE,
                )
                val matches = regex.findAll(featClean).toList()
                if (matches.isNotEmpty()) {
                    fTot++
                    val allTrue = matches.all { m ->
                        val v = m.groupValues[1].ifEmpty { m.groupValues[2] }
                        v.equals("true", ignoreCase = true)
                    }
                    if (allTrue) fSat++
                }
            }
            if (fTot > 0) {
                sat += fSat
                total += fTot
                notes += "features $fSat/$fTot"
            }
        }

        val sysAudioPro = inputs.hw.capabilities.halTruth.hasFeatureAudioPro == true
        if (featNewClean.isNotBlank() || sysAudioPro) {
            total++
            val hasPro = sysAudioPro || featNewClean.contains("""name="android.hardware.audio.pro"""")
            if (hasPro) sat++
            notes += "audio.pro=${if (hasPro) "on" else "off"}"
        }

        if (total == 0) {
            return TweakComplianceItem(TweakCheckId.VENDOR_FEATURES, TweakComplianceState.UNAVAILABLE)
        }
        return buildItem(TweakCheckId.VENDOR_FEATURES, sat, total, notes.joinToString(" · "))
    }

    /**
     * 11. USB DAC Microphone Fix across ALL audio_policy*.xml (including usb_audio_policy_configuration.xml).
     */
    private fun auditUsbMicFix(inputs: AuditInputs): TweakComplianceItem {
        val policyClean = inputs.audioPolicyXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        if (policyClean.isBlank()) {
            return TweakComplianceItem(TweakCheckId.USB_DAC_MIC_FIX, TweakComplianceState.UNAVAILABLE)
        }
        val legacyOccurrences = Regex("""type="AUDIO_DEVICE_IN_USB_HEADSET"""").findAll(policyClean).count()
        val aidlOccurrences = AudioPatchFunctions.AIDL_USB_HEADSET_MIC_TAG_REGEX.findAll(policyClean).count()
        val occurrences = legacyOccurrences + aidlOccurrences
        if (occurrences > 0) {
            return TweakComplianceItem(
                id = TweakCheckId.USB_DAC_MIC_FIX,
                state = TweakComplianceState.RECOMMENDED,
                satisfiedCount = 0,
                totalCount = occurrences,
                evidence = "USB_HEADSET entries: $occurrences",
            )
        }
        val hasUsbLine = (policyClean.contains("""type="AUDIO_DEVICE_IN_LINE"""") &&
            policyClean.contains("usb", ignoreCase = true)) ||
            AudioPatchFunctions.AIDL_USB_LINE_MIC_TAG_REGEX.containsMatchIn(policyClean)
        return if (inputs.activeConfig.usbDacMicFix || hasUsbLine) {
            TweakComplianceItem(
                id = TweakCheckId.USB_DAC_MIC_FIX,
                state = TweakComplianceState.ALREADY_DONE,
                satisfiedCount = 1,
                totalCount = 1,
                evidence = "USB_HEADSET: 0 (LINE active)",
            )
        } else {
            TweakComplianceItem(TweakCheckId.USB_DAC_MIC_FIX, TweakComplianceState.UNAVAILABLE)
        }
    }

    /**
     * 12. Disable Android Spatializer (checks BOTH audio_effects*.xml AND system properties).
     */
    private fun auditSpatializer(inputs: AuditInputs): TweakComplianceItem {
        val fxClean = inputs.audioEffectsXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        val hasXmlSpatializer = AudioPatchFunctions.SPATIALIZER_EFFECT_TAG_REGEX.containsMatchIn(fxClean)

        val truth = inputs.hw.propTruth
        if (truth != null && truth.isComplete) {
            val resolution = AudioPatchFunctions.resolveSystemProps(
                TweakConfig(disableSpatializer = true),
                inputs.hw,
                inputs.liveProps,
            )
            val aliveDecisions = resolution.decisions.filter { it.status != PropResolutionStatus.SKIP_DEAD_PLACEBO }
            if (!hasXmlSpatializer && aliveDecisions.isEmpty()) {
                return if (inputs.activeConfig.effectiveDisableSpatializer) {
                    TweakComplianceItem(
                        id = TweakCheckId.DISABLE_SPATIALIZER,
                        state = TweakComplianceState.ALREADY_DONE,
                        satisfiedCount = 1,
                        totalCount = 1,
                        evidence = "spatializer: disabled",
                    )
                } else {
                    TweakComplianceItem(TweakCheckId.DISABLE_SPATIALIZER, TweakComplianceState.UNAVAILABLE)
                }
            }

            var sat = 0
            var tot = 0
            val notes = mutableListOf<String>()
            val activeNotes = mutableListOf<String>()
            if (hasXmlSpatializer) {
                tot++
                notes += "XML spatializer=on"
            }
            for (dec in aliveDecisions) {
                tot++
                val isSat = dec.status == PropResolutionStatus.SKIP_ALREADY_DEFAULT ||
                    inputs.liveProps[dec.key]?.let { SystemPropCatalog.isPropValueEquivalent(it, dec.desiredValue) } == true
                if (isSat) {
                    sat++
                } else {
                    activeNotes += "${dec.key.substringAfterLast('.')}=${dec.currentValue ?: "active"}"
                }
            }
            if (activeNotes.isNotEmpty()) {
                notes += activeNotes.take(2).joinToString(", ")
            } else if (aliveDecisions.isNotEmpty() && !hasXmlSpatializer) {
                notes += "spatializer=false"
            }
            return buildItem(TweakCheckId.DISABLE_SPATIALIZER, sat, tot, notes.joinToString(" · "))
        }

        val keys = listOf(
            "ro.audio.spatializer_enabled",
            "ro.audio.spatializer_binaural_enabled",
            "ro.audio.spatializer_transaural_enabled",
            "persist.vendor.audio.spatializer.enabled",
        )
        val presentKeys = keys.filter { inputs.liveProps[it]?.isNotBlank() == true }
        val activeTrue = presentKeys.filter { inputs.liveProps[it]?.trim().equals("true", ignoreCase = true) }

        if (!hasXmlSpatializer && presentKeys.isEmpty()) {
            return if (inputs.activeConfig.effectiveDisableSpatializer) {
                TweakComplianceItem(
                    id = TweakCheckId.DISABLE_SPATIALIZER,
                    state = TweakComplianceState.ALREADY_DONE,
                    satisfiedCount = 1,
                    totalCount = 1,
                    evidence = "spatializer: disabled",
                )
            } else {
                TweakComplianceItem(TweakCheckId.DISABLE_SPATIALIZER, TweakComplianceState.UNAVAILABLE)
            }
        }

        var sat = 0
        var tot = 0
        val notes = mutableListOf<String>()

        if (hasXmlSpatializer) {
            tot++
            notes += "XML spatializer=on"
        }
        for (key in presentKeys) {
            tot++
            if (inputs.liveProps[key]?.trim().equals("false", ignoreCase = true)) {
                sat++
            }
        }
        if (hasXmlSpatializer && "ro.audio.spatializer_enabled" !in presentKeys) {
            tot++
        }
        if (activeTrue.isNotEmpty()) {
            notes += activeTrue.take(2).joinToString(", ") { "${it.substringAfterLast('.')}=true" }
        } else if (presentKeys.isNotEmpty() && !hasXmlSpatializer) {
            notes += "spatializer=false"
        }

        return buildItem(TweakCheckId.DISABLE_SPATIALIZER, sat, tot, notes.joinToString(" · "))
    }

    /**
     * 13. Disable Third-Party OEM Effects (attribute-order independent XML + present props; preserves Dolby).
     */
    private fun auditOemEffects(inputs: AuditInputs): TweakComplianceItem {
        val truth = inputs.hw.propTruth
        val useTruth = truth != null && truth.isComplete
        val propTotalCount: Int
        val propUnsatCount: Int
        val propUnsatNames: List<String>

        if (useTruth) {
            val resolution = AudioPatchFunctions.resolveSystemProps(
                TweakConfig(disableOemEffects = true),
                inputs.hw,
                inputs.liveProps,
            )
            val aliveDecisions = resolution.decisions.filter { it.status != PropResolutionStatus.SKIP_DEAD_PLACEBO }
            val unsatisfiedProps = aliveDecisions.filterNot { dec ->
                dec.status == PropResolutionStatus.SKIP_ALREADY_DEFAULT ||
                    inputs.liveProps[dec.key]?.let { SystemPropCatalog.isPropValueEquivalent(it, dec.desiredValue) } == true
            }
            propTotalCount = aliveDecisions.size
            propUnsatCount = unsatisfiedProps.size
            propUnsatNames = unsatisfiedProps.map { it.key.substringAfterLast('.') }
        } else {
            val oemPropKeys = AudioPatchFunctions.synthesizeSystemProps(
                TweakConfig(disableOemEffects = true),
                inputs.hw,
            ).keys
            val presentProps = oemPropKeys.filter { inputs.liveProps[it]?.isNotBlank() == true }
            val activeProps = presentProps.filter { key ->
                val v = inputs.liveProps[key].orEmpty().trim()
                v.equals("true", ignoreCase = true) || v == "1"
            }
            propTotalCount = presentProps.size
            propUnsatCount = activeProps.size
            propUnsatNames = activeProps.map { it.substringAfterLast('.') }
        }

        val fxClean = inputs.audioEffectsXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        val activeXmlEffects = AudioPatchFunctions.RIVAL_OEM_EFFECT_TAG_REGEX.findAll(fxClean)
            .map { it.groupValues[1].lowercase() }
            .distinct()
            .toList()
        val activeXmlLibs = AudioPatchFunctions.RIVAL_OEM_LIBRARY_TAG_REGEX.findAll(fxClean)
            .map { it.groupValues[1].lowercase() }
            .distinct()
            .toList()
        val hasNonFloatFormat = fxClean.contains("""processing format="16bit"""") ||
            fxClean.contains("""processing format="24bit"""")

        val xmlIssueCount = activeXmlEffects.size + activeXmlLibs.size + if (hasNonFloatFormat) 1 else 0
        val totalChecks = propTotalCount + xmlIssueCount
        val activeCount = propUnsatCount + xmlIssueCount

        if (totalChecks == 0) {
            return if (inputs.activeConfig.effectiveDisableOemEffects) {
                TweakComplianceItem(
                    id = TweakCheckId.DISABLE_OEM_EFFECTS,
                    state = TweakComplianceState.ALREADY_DONE,
                    satisfiedCount = 1,
                    totalCount = 1,
                    evidence = "OEM DSP: stripped",
                )
            } else {
                TweakComplianceItem(TweakCheckId.DISABLE_OEM_EFFECTS, TweakComplianceState.UNAVAILABLE)
            }
        }
        if (activeCount == 0) {
            return TweakComplianceItem(
                id = TweakCheckId.DISABLE_OEM_EFFECTS,
                state = TweakComplianceState.ALREADY_DONE,
                satisfiedCount = totalChecks,
                totalCount = totalChecks,
                evidence = "OEM DSP: none active",
            )
        }
        val sat = (totalChecks - activeCount).coerceAtLeast(0)
        val activeNames = (activeXmlEffects + activeXmlLibs + propUnsatNames)
            .distinct()
            .take(3)
        val evidence = buildList {
            if (activeNames.isNotEmpty()) add(activeNames.joinToString(", "))
            if (hasNonFloatFormat) add("format!=float")
        }.joinToString(" · ")
        return buildItem(TweakCheckId.DISABLE_OEM_EFFECTS, sat, totalChecks, evidence)
    }

    /**
     * 14. AAudio MMAP & Low Latency (numeric threshold semantics — better ROM defaults count as satisfied).
     */
    private fun auditAaudioMmap(inputs: AuditInputs): TweakComplianceItem {
        val truth = inputs.hw.propTruth
        val useTruth = truth != null && truth.isComplete
        var sat = 0
        var tot = 0

        fun checkInt(key: String, predicate: (Int) -> Boolean) {
            val entry = if (useTruth) truth.lookup(key) else null
            if (useTruth && (entry == null || !entry.isAlive)) return
            tot++
            val raw = inputs.liveProps[key]?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (useTruth) entry?.compiledDefault?.trim() else null
            val v = raw?.toIntOrNull()
            if (v != null && predicate(v)) sat++
        }

        checkInt("aaudio.mmap_policy") { it >= 2 }
        checkInt("aaudio.mmap_exclusive_policy") { it >= 2 }
        checkInt("aaudio.hw_burst_min_usec") { it in 1..4000 }
        checkInt("aaudio.mixer_bursts") { it in 1..2 }
        checkInt("audio.sys.routing.latency") { it == 0 }
        if (useTruth || inputs.hw.isQualcomm) {
            checkInt("vendor.audio.adm.buffering.ms") { it in 1..2 }
        }
        if (tot == 0) {
            return TweakComplianceItem(TweakCheckId.AAUDIO_MMAP, TweakComplianceState.UNAVAILABLE)
        }
        return buildItem(TweakCheckId.AAUDIO_MMAP, sat, tot, "AAudio $sat/$tot")
    }

    /**
     * 15. Hi-Fi Direct Codec Path Props (verified via Overridify propTruth when available; legacy fallback otherwise).
     */
    private fun auditHifiDirectPath(inputs: AuditInputs): TweakComplianceItem {
        val truth = inputs.hw.propTruth
        val resolution = AudioPatchFunctions.resolveSystemProps(
            TweakConfig(hifiDirectPathProps = true),
            inputs.hw,
            inputs.liveProps,
        )
        if (truth == null || !truth.isComplete) {
            val anyPresent = resolution.decisions.any { inputs.liveProps[it.key]?.isNotBlank() == true }
            if (!inputs.hw.isQualcomm && !anyPresent && !inputs.activeConfig.hifiDirectPathProps) {
                return TweakComplianceItem(TweakCheckId.HIFI_DIRECT_PATH, TweakComplianceState.UNAVAILABLE)
            }
        }
        return auditPropsGroup(TweakCheckId.HIFI_DIRECT_PATH, resolution, inputs.liveProps)
    }

    /**
     * 16. Direct PCM Routing (`direct_pcm_24` / `direct_pcm_32` sections in audio_io_policy / audio_output_policy).
     * Reports UNAVAILABLE when no patchable `direct_pcm_24/32` section exists (never false ALREADY_DONE).
     */
    private fun auditDirectPcm(inputs: AuditInputs): TweakComplianceItem {
        if (!inputs.hw.inventory.hasDirectPcmPolicies) {
            return TweakComplianceItem(TweakCheckId.DIRECT_PCM_ROUTING, TweakComplianceState.UNAVAILABLE)
        }
        if (inputs.hw.capabilities.halTruth.isComplete && !inputs.hw.capabilities.halTruth.readsIoPolicyConf) {
            return TweakComplianceItem(TweakCheckId.DIRECT_PCM_ROUTING, TweakComplianceState.UNAVAILABLE)
        }
        val joined = inputs.ioPolicyConfSamples.joinToString("\n") { AudioPatchFunctions.stripConfComments(it) }
        if (joined.isBlank()) {
            return TweakComplianceItem(TweakCheckId.DIRECT_PCM_ROUTING, TweakComplianceState.UNAVAILABLE)
        }
        var sat = 0
        var total = 0
        val lines = joined.lines()
        var i = 0
        while (i < lines.size) {
            if (Regex("""^[ \t]*(direct_pcm_24|direct_pcm_32)[ \t]*\{""").containsMatchIn(lines[i])) {
                var braceDepth = 1
                var hasDirectFlag = false
                var hasDirectPcm = false
                var j = i + 1
                while (j < lines.size && braceDepth > 0) {
                    val l = lines[j]
                    if (l.contains("flags") && l.contains("AUDIO_OUTPUT_FLAG_DIRECT")) hasDirectFlag = true
                    if (l.contains("AUDIO_OUTPUT_FLAG_DIRECT_PCM")) hasDirectPcm = true
                    braceDepth += l.count { it == '{' } - l.count { it == '}' }
                    j++
                }
                if (hasDirectFlag || hasDirectPcm) {
                    total++
                    if (hasDirectPcm) sat++
                }
                i = j
            } else {
                i++
            }
        }
        if (total == 0) {
            return TweakComplianceItem(TweakCheckId.DIRECT_PCM_ROUTING, TweakComplianceState.UNAVAILABLE)
        }
        return buildItem(TweakCheckId.DIRECT_PCM_ROUTING, sat, total, "DIRECT_PCM $sat/$total")
    }

    /**
     * 17. Bypass ALL Audio Effects (checks BOTH audio_effects*.xml AND audio_effects*.conf, comments stripped).
     */
    private fun auditDisableAllEffects(inputs: AuditInputs): TweakComplianceItem {
        val fxClean = inputs.audioEffectsXmlSamples.joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
        val confClean = inputs.audioEffectsConfSamples.joinToString("\n") { AudioPatchFunctions.stripConfComments(it) }
        val hasXmlOrConf = fxClean.isNotBlank() || confClean.isNotBlank()
        val xmlNonEssential = fxClean.lines().count { line ->
            Regex("""<effect\b""").containsMatchIn(line) &&
                !AudioPatchFunctions.ESSENTIAL_EFFECT_NAME_REGEX.containsMatchIn(line)
        }
        val confNonEssential = AudioPatchFunctions.AUDIO_EFFECTS_CONF_NON_ESSENTIAL_REGEX.findAll(confClean).count()
        val nonEssentialCount = xmlNonEssential + confNonEssential

        val truth = inputs.hw.propTruth
        if (truth != null && truth.isComplete) {
            val resolution = AudioPatchFunctions.resolveSystemProps(
                TweakConfig(effectsPolicy = EffectsPolicyOption.DISABLE_ALL),
                inputs.hw,
                inputs.liveProps,
            )
            val aliveDecisions = resolution.decisions.filter { it.status != PropResolutionStatus.SKIP_DEAD_PLACEBO }
            if (!hasXmlOrConf && aliveDecisions.isEmpty()) {
                return TweakComplianceItem(TweakCheckId.DISABLE_ALL_EFFECTS, TweakComplianceState.UNAVAILABLE)
            }
            val satProps = aliveDecisions.count { dec ->
                dec.status == PropResolutionStatus.SKIP_ALREADY_DEFAULT ||
                    inputs.liveProps[dec.key]?.let { SystemPropCatalog.isPropValueEquivalent(it, dec.desiredValue) } == true
            }
            val unsatProps = aliveDecisions.size - satProps
            var sat = satProps
            var tot = aliveDecisions.size
            if (hasXmlOrConf) {
                if (nonEssentialCount == 0) {
                    sat += 1
                    tot += 1
                } else {
                    tot += nonEssentialCount
                }
            }
            if (nonEssentialCount == 0 && unsatProps == 0) {
                return TweakComplianceItem(
                    id = TweakCheckId.DISABLE_ALL_EFFECTS,
                    state = TweakComplianceState.ALREADY_DONE,
                    satisfiedCount = sat,
                    totalCount = tot.coerceAtLeast(1),
                    evidence = "audio_effects: stripped",
                )
            }
            val evidence = buildList {
                if (nonEssentialCount > 0) add("effects: $nonEssentialCount")
                if (unsatProps > 0) add("props $satProps/${aliveDecisions.size}")
            }.joinToString(" · ")
            return buildItem(TweakCheckId.DISABLE_ALL_EFFECTS, sat, tot, evidence)
        }

        if (!hasXmlOrConf) {
            return TweakComplianceItem(TweakCheckId.DISABLE_ALL_EFFECTS, TweakComplianceState.UNAVAILABLE)
        }

        return if (nonEssentialCount == 0) {
            TweakComplianceItem(
                id = TweakCheckId.DISABLE_ALL_EFFECTS,
                state = TweakComplianceState.ALREADY_DONE,
                satisfiedCount = 1,
                totalCount = 1,
                evidence = "audio_effects: stripped",
            )
        } else {
            TweakComplianceItem(
                id = TweakCheckId.DISABLE_ALL_EFFECTS,
                state = TweakComplianceState.RECOMMENDED,
                satisfiedCount = 0,
                totalCount = nonEssentialCount,
                evidence = "effects: $nonEssentialCount",
            )
        }
    }

    private fun auditPropsGroup(
        id: TweakCheckId,
        resolution: PropResolutionResult,
        liveProps: Map<String, String>,
    ): TweakComplianceItem {
        val active = resolution.decisions.filter { it.status != PropResolutionStatus.SKIP_DEAD_PLACEBO }
        if (active.isEmpty()) {
            return TweakComplianceItem(id, TweakComplianceState.UNAVAILABLE)
        }
        val sat = active.count { dec ->
            dec.status == PropResolutionStatus.SKIP_ALREADY_DEFAULT ||
                liveProps[dec.key]?.let { SystemPropCatalog.isPropValueEquivalent(it, dec.desiredValue) } == true
        }
        return buildItem(id, sat, active.size, "props $sat/${active.size}")
    }

    private fun buildItem(
        id: TweakCheckId,
        satisfied: Int,
        total: Int,
        evidence: String,
    ): TweakComplianceItem {
        val safeTotal = total.coerceAtLeast(1)
        val safeSat = satisfied.coerceIn(0, safeTotal)
        val state = when {
            safeSat >= safeTotal -> TweakComplianceState.ALREADY_DONE
            safeSat > 0 -> TweakComplianceState.PARTIAL
            else -> TweakComplianceState.RECOMMENDED
        }
        return TweakComplianceItem(
            id = id,
            state = state,
            satisfiedCount = safeSat,
            totalCount = safeTotal,
            evidence = evidence,
        )
    }

    private fun extractLineRangeBlocks(text: String, startRegex: Regex, endRegex: Regex): List<String> {
        val out = mutableListOf<String>()
        var current: StringBuilder? = null
        for (line in text.lines()) {
            if (current == null && startRegex.containsMatchIn(line)) {
                current = StringBuilder(line).append('\n')
                if (endRegex.containsMatchIn(line)) {
                    out += current.toString()
                    current = null
                }
            } else if (current != null) {
                current.append(line).append('\n')
                if (endRegex.containsMatchIn(line)) {
                    out += current.toString()
                    current = null
                }
            }
        }
        return out
    }

    private fun alsaValuesMatch(current: String, target: String, type: AlsaControlType): Boolean {
        val c = current.trim()
        val t = target.trim()
        if (c.equals(t, ignoreCase = true)) return true

        // Multi-channel ALSA values (e.g. "Off, Off" or "0 0" matching single scalar target "0")
        val tokens = c.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.size > 1 && tokens.all { singleValueMatches(it, t, type) }) return true

        return singleValueMatches(c, t, type)
    }

    private fun singleValueMatches(current: String, target: String, type: AlsaControlType): Boolean {
        if (current.equals(target, ignoreCase = true)) return true
        val cb = TinymixParser.parseBool(current)
        val tb = TinymixParser.parseBool(target)
        if (cb != -1 && tb != -1 && (type == AlsaControlType.BOOL || type == AlsaControlType.UNKNOWN)) {
            return cb == tb
        }
        return false
    }
}
