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
    HPF_4HZ,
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
 * controls, and active XML/conf configs) to determine whether each installer tweak is already
 * satisfied in the stock ROM, partially satisfied (with exact parameter counts), or recommended.
 */
object TweakComplianceAuditor {

    data class AuditInputs(
        val hw: DeviceHardwareProfile,
        val liveProps: Map<String, String> = emptyMap(),
        val mixerXmlSamples: List<String> = emptyList(),
        val audioPolicyXmlSamples: List<String> = emptyList(),
        val resourceManagerXmlSamples: List<String> = emptyList(),
        val audioConfigsXmlSamples: List<String> = emptyList(),
        val audioEffectsXmlSamples: List<String> = emptyList(),
        val ioPolicyConfSamples: List<String> = emptyList(),
        val deviceFeaturesXmlSamples: List<String> = emptyList(),
    )

    fun audit(inputs: AuditInputs): Map<TweakCheckId, TweakComplianceItem> {
        val out = LinkedHashMap<TweakCheckId, TweakComplianceItem>()
        out[TweakCheckId.DRC_LIMITERS] = auditDrcAndLimiters(inputs)
        out[TweakCheckId.HPF_4HZ] = auditHpf4Hz(inputs)
        out[TweakCheckId.HARDWARE_TINYMIX] = auditTinymix(inputs)
        out[TweakCheckId.BUILDPROP_RESAMPLER] = auditPropsGroup(
            id = TweakCheckId.BUILDPROP_RESAMPLER,
            expected = AudioPatchFunctions.synthesizeSystemProps(
                TweakConfig(buildPropEngineTweaks = true),
                inputs.hw,
            ),
            liveProps = inputs.liveProps,
        )
        out[TweakCheckId.BLUETOOTH_OPTIMIZATION] = auditPropsGroup(
            id = TweakCheckId.BLUETOOTH_OPTIMIZATION,
            expected = AudioPatchFunctions.synthesizeSystemProps(
                TweakConfig(bluetoothOptimization = true),
                inputs.hw,
            ),
            liveProps = inputs.liveProps,
        )
        out[TweakCheckId.VENDOR_FEATURES] = auditVendorFeatures(inputs)
        out[TweakCheckId.USB_DAC_MIC_FIX] = auditUsbMicFix(inputs)
        out[TweakCheckId.DISABLE_SPATIALIZER] = auditSpatializer(inputs)
        out[TweakCheckId.DISABLE_OEM_EFFECTS] = auditOemEffects(inputs)
        out[TweakCheckId.AAUDIO_MMAP] = auditPropsGroup(
            id = TweakCheckId.AAUDIO_MMAP,
            expected = AudioPatchFunctions.synthesizeSystemProps(
                TweakConfig(aaudioMmapLowLatency = true),
                inputs.hw,
            ),
            liveProps = inputs.liveProps,
        )
        out[TweakCheckId.HIFI_DIRECT_PATH] = auditPropsGroup(
            id = TweakCheckId.HIFI_DIRECT_PATH,
            expected = AudioPatchFunctions.synthesizeSystemProps(
                TweakConfig(hifiDirectPathProps = true),
                inputs.hw,
            ),
            liveProps = inputs.liveProps,
        )
        out[TweakCheckId.DIRECT_PCM_ROUTING] = auditDirectPcm(inputs)
        out[TweakCheckId.DISABLE_ALL_EFFECTS] = auditDisableAllEffects(inputs)
        return out
    }

    private fun auditDrcAndLimiters(inputs: AuditInputs): TweakComplianceItem {
        var satisfied = 0
        var total = 0
        val notes = mutableListOf<String>()

        // 1. speaker_drc_enabled in audio_policy*.xml
        val policyJoined = inputs.audioPolicyXmlSamples.joinToString("\n")
        val hasDrcAttr = policyJoined.contains("speaker_drc_enabled=")
        if (hasDrcAttr) {
            total++
            val anyDrcTrue = policyJoined.contains("""speaker_drc_enabled="true"""")
            if (!anyDrcTrue) {
                satisfied++
                notes += "speaker_drc=off"
            } else {
                notes += "speaker_drc=on"
            }
        }

        // 2. resourcemanager PAL throttling & hi-fi flags
        val rmJoined = inputs.resourceManagerXmlSamples.joinToString("\n")
        val rmChecks = listOf(
            "lowbattery_speaker_profile_support" to "false",
            "speaker_battery_monitor" to "false",
            "mute_speaker_enable" to "false",
            "support_smartpa_pm" to "false",
            "power_analysis_enable" to "false",
            "hifi_filter" to "true",
            "native_audio_44.1k_support" to "true",
            "bit_perfect_supported" to "true",
        )
        var rmSat = 0
        var rmTot = 0
        for ((key, want) in rmChecks) {
            val regex = Regex("""param\s+key="${Regex.escape(key)}"\s+value="([^"]*)"""")
            val match = regex.find(rmJoined)
            if (match != null) {
                rmTot++
                if (match.groupValues[1].equals(want, ignoreCase = true)) rmSat++
            }
        }
        if (rmTot > 0) {
            satisfied += rmSat
            total += rmTot
            notes += "PAL $rmSat/$rmTot"
        }

        // 3. audio_configs hi-fi & offload flags (only count keys present in stock XML)
        val cfgJoined = inputs.audioConfigsXmlSamples.joinToString("\n")
        val cfgChecks = listOf(
            "hifi_audio_enabled" to "true",
            "extn_resampler" to "true",
            "extn_flac_decoder" to "true",
            "pcm_offload_enabled_24" to "true",
            "flac_offload_enabled" to "true",
            "usb_offload_burst_mode" to "true",
        )
        var cfgSat = 0
        var cfgTot = 0
        for ((key, want) in cfgChecks) {
            val regex = Regex(""""${Regex.escape(key)}"\s+value="([^"]*)"""")
            val match = regex.find(cfgJoined)
            if (match != null) {
                cfgTot++
                if (match.groupValues[1].equals(want, ignoreCase = true)) cfgSat++
            }
        }
        if (cfgTot > 0) {
            satisfied += cfgSat
            total += cfgTot
            notes += "XML $cfgSat/$cfgTot"
        }

        // 4. Live system props for SafeMedia + AAC DRC
        val drcProps = AudioPatchFunctions.synthesizeSystemProps(
            TweakConfig(disableLimitersAndDrc = true),
            inputs.hw,
        )
        var propSat = 0
        for ((k, expectedVal) in drcProps) {
            val cur = inputs.liveProps[k].orEmpty().trim()
            if (cur.equals(expectedVal, ignoreCase = true)) propSat++
        }
        satisfied += propSat
        total += drcProps.size
        notes += "DRC props $propSat/${drcProps.size}"

        // 5. Hardware mixer compander/softclip switches
        val mixerJoined = inputs.mixerXmlSamples.joinToString("\n")
        val hasActiveCompOrSoftclip = Regex(
            """name="[^"]*(?:COMP|Compander|MBDRC|Softclip)[^"]*"\s+value="(1|On|on|ON|true)"""",
        ).containsMatchIn(mixerJoined)
        if (mixerJoined.isNotBlank()) {
            total++
            if (!hasActiveCompOrSoftclip) {
                satisfied++
                notes += "mixer DRC=off"
            } else {
                notes += "mixer DRC=on"
            }
        }

        return buildItem(TweakCheckId.DRC_LIMITERS, satisfied, total, notes.joinToString(" · "))
    }

    private fun auditHpf4Hz(inputs: AuditInputs): TweakComplianceItem {
        val hw = inputs.hw
        val caps = hw.capabilities
        if (!caps.hasHpfSupport && hw.inventory.mixerPaths.isEmpty()) {
            return TweakComplianceItem(TweakCheckId.HPF_4HZ, TweakComplianceState.UNAVAILABLE)
        }

        val hpfControls = hw.alsaControls.filter {
            Regex("""^RX[0-9]\s+HPF\s+cut\s+off$""", RegexOption.IGNORE_CASE).matches(it.name)
        }
        if (hpfControls.isNotEmpty()) {
            val sat = hpfControls.count { it.currentValue.contains("4HZ", ignoreCase = true) }
            val curLabel = hpfControls.first().currentValue.ifBlank { "—" }
            return buildItem(
                id = TweakCheckId.HPF_4HZ,
                satisfied = sat,
                total = hpfControls.size,
                evidence = "HPF: $curLabel ($sat/${hpfControls.size})",
            )
        }

        val mixerJoined = inputs.mixerXmlSamples.joinToString("\n")
        val matches = Regex("""name="RX[0-9]\s+HPF\s+cut\s+off"\s+value="([^"]*)"""").findAll(mixerJoined).toList()
        if (matches.isNotEmpty()) {
            val sat = matches.count { it.groupValues[1].contains("4HZ", ignoreCase = true) }
            return buildItem(
                id = TweakCheckId.HPF_4HZ,
                satisfied = sat,
                total = matches.size,
                evidence = "XML HPF: ${matches.first().groupValues[1]} ($sat/${matches.size})",
            )
        }

        // Check HPH power/mode controls when RX* HPF cut off isn't exposed separately
        val hphCtrls = hw.alsaControls.filter {
            val low = it.name.lowercase()
            low == "rx_hph_pwr_mode" || low == "rx hph mode" || low == "hifi filter"
        }
        if (hphCtrls.isNotEmpty()) {
            val sat = hphCtrls.count { ctrl ->
                val v = ctrl.currentValue.lowercase()
                v.contains("hifi") || v == "1" || v == "on" || v == "hd2"
            }
            return buildItem(
                id = TweakCheckId.HPF_4HZ,
                satisfied = sat,
                total = hphCtrls.size,
                evidence = hphCtrls.joinToString(" · ") { "${it.name}=${it.currentValue.ifBlank { "?" }}" },
            )
        }

        return TweakComplianceItem(
            id = TweakCheckId.HPF_4HZ,
            state = TweakComplianceState.RECOMMENDED,
            satisfiedCount = 0,
            totalCount = 1,
            evidence = "mixer_paths",
        )
    }

    private fun auditTinymix(inputs: AuditInputs): TweakComplianceItem {
        val hw = inputs.hw
        if (hw.alsaControls.isEmpty()) {
            return TweakComplianceItem(
                id = TweakCheckId.HARDWARE_TINYMIX,
                state = TweakComplianceState.RECOMMENDED,
                satisfiedCount = 0,
                totalCount = 1,
                evidence = "ALSA dump N/A",
            )
        }
        val targetRules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            config = TweakConfig(hardwareTinymixTweaks = true),
            hw = hw,
        )
        if (targetRules.isEmpty()) {
            return TweakComplianceItem(
                id = TweakCheckId.HARDWARE_TINYMIX,
                state = TweakComplianceState.ALREADY_DONE,
                satisfiedCount = 0,
                totalCount = 0,
                evidence = "ALSA: 0 rules needed",
            )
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

    private fun auditVendorFeatures(inputs: AuditInputs): TweakComplianceItem {
        if (!inputs.hw.inventory.hasVendorFeatures) {
            return TweakComplianceItem(TweakCheckId.VENDOR_FEATURES, TweakComplianceState.UNAVAILABLE)
        }
        val joined = inputs.deviceFeaturesXmlSamples.joinToString("\n")
        if (joined.isBlank()) {
            return TweakComplianceItem(TweakCheckId.VENDOR_FEATURES, TweakComplianceState.RECOMMENDED, 0, 1)
        }
        val featureNames = listOf(
            "support_samplerate_48000",
            "support_samplerate_96000",
            "support_samplerate_192000",
            "support_samplerate_384000",
            "support_low_latency",
            "support_dolby",
            "support_lhdc_offload",
            "support_audio_share",
            "support_a2dp_latency",
            "support_24bit_record",
            "support_hd_record_param",
            "support_stereo_record",
            "support_earback",
        )
        var sat = 0
        var total = 0
        for (feat in featureNames) {
            val m = Regex("""name="${Regex.escape(feat)}"[^>]*>(true|false)|name="${Regex.escape(feat)}"[^>]*value=(true|false)""").find(joined)
            if (m != null) {
                total++
                val v = (m.groupValues[1].ifEmpty { m.groupValues[2] })
                if (v.equals("true", ignoreCase = true)) sat++
            }
        }
        if (total == 0) {
            // Check android.hardware.audio.pro presence
            val hasPro = joined.contains("android.hardware.audio.pro")
            return buildItem(TweakCheckId.VENDOR_FEATURES, if (hasPro) 1 else 0, 1, "audio.pro=${if (hasPro) "on" else "off"}")
        }
        return buildItem(TweakCheckId.VENDOR_FEATURES, sat, total, "features $sat/$total")
    }

    private fun auditUsbMicFix(inputs: AuditInputs): TweakComplianceItem {
        val joined = inputs.audioPolicyXmlSamples.joinToString("\n")
        if (joined.isBlank()) {
            return TweakComplianceItem(TweakCheckId.USB_DAC_MIC_FIX, TweakComplianceState.RECOMMENDED, 0, 1)
        }
        val occurrences = Regex("""type="AUDIO_DEVICE_IN_USB_HEADSET"""").findAll(joined).count()
        return if (occurrences == 0) {
            TweakComplianceItem(
                id = TweakCheckId.USB_DAC_MIC_FIX,
                state = TweakComplianceState.ALREADY_DONE,
                satisfiedCount = 1,
                totalCount = 1,
                evidence = "AUDIO_DEVICE_IN_USB_HEADSET: 0",
            )
        } else {
            TweakComplianceItem(
                id = TweakCheckId.USB_DAC_MIC_FIX,
                state = TweakComplianceState.RECOMMENDED,
                satisfiedCount = 0,
                totalCount = occurrences,
                evidence = "USB_HEADSET entries: $occurrences",
            )
        }
    }

    private fun auditSpatializer(inputs: AuditInputs): TweakComplianceItem {
        val keys = listOf(
            "ro.audio.spatializer_enabled",
            "ro.audio.spatializer_binaural_enabled",
            "ro.audio.spatializer_transaural_enabled",
            "persist.vendor.audio.spatializer.enabled",
        )
        val activeTrue = keys.filter { inputs.liveProps[it].equals("true", ignoreCase = true) }
        val explicitFalse = keys.count { inputs.liveProps[it].equals("false", ignoreCase = true) }
        if (activeTrue.isEmpty()) {
            return TweakComplianceItem(
                id = TweakCheckId.DISABLE_SPATIALIZER,
                state = TweakComplianceState.ALREADY_DONE,
                satisfiedCount = keys.size,
                totalCount = keys.size,
                evidence = if (explicitFalse > 0) "spatializer=false" else "spatializer: inactive",
            )
        }
        val sat = keys.size - activeTrue.size
        return buildItem(
            id = TweakCheckId.DISABLE_SPATIALIZER,
            satisfied = sat,
            total = keys.size,
            evidence = activeTrue.joinToString(", ") { "${it.substringAfterLast('.')}=true" },
        )
    }

    private fun auditOemEffects(inputs: AuditInputs): TweakComplianceItem {
        val oemPropKeys = AudioPatchFunctions.synthesizeSystemProps(
            TweakConfig(disableOemEffects = true),
            inputs.hw,
        ).keys

        val activeProps = oemPropKeys.filter { key ->
            val v = inputs.liveProps[key].orEmpty().trim()
            v.equals("true", ignoreCase = true) || v == "1"
        }
        val presentProps = oemPropKeys.filter { inputs.liveProps.containsKey(it) && inputs.liveProps[it].orEmpty().isNotBlank() }

        val fxJoined = inputs.audioEffectsXmlSamples.joinToString("\n")
        val rivalXmlSignatures = listOf(
            "dirac" to """<effect name="dirac"""",
            "misound" to """<effect name="misound"""",
            "dts" to """<effect name="dts"""",
            "waves" to """<effect name="waves"""",
            "sa3d" to """<effect name="sa3d"""",
            "loudness" to """<effect name="loudness_enhancer"""",
            "dynamics" to """<effect name="dynamics_processing"""",
        )
        val activeXml = rivalXmlSignatures.filter { (_, needle) -> fxJoined.contains(needle, ignoreCase = true) }

        val totalChecks = (presentProps.size + activeXml.size).coerceAtLeast(1)
        val activeCount = activeProps.size + activeXml.size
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
        val activeNames = (activeXml.map { it.first } + activeProps.map { it.substringAfterLast('.') }).distinct().take(3)
        return buildItem(
            id = TweakCheckId.DISABLE_OEM_EFFECTS,
            satisfied = sat,
            total = totalChecks,
            evidence = activeNames.joinToString(", "),
        )
    }

    private fun auditDirectPcm(inputs: AuditInputs): TweakComplianceItem {
        if (!inputs.hw.inventory.hasDirectPcmPolicies) {
            return TweakComplianceItem(TweakCheckId.DIRECT_PCM_ROUTING, TweakComplianceState.UNAVAILABLE)
        }
        val joined = inputs.ioPolicyConfSamples.joinToString("\n")
        if (joined.isBlank()) {
            return TweakComplianceItem(TweakCheckId.DIRECT_PCM_ROUTING, TweakComplianceState.RECOMMENDED, 0, 1)
        }
        val sectionRegex = Regex("""^[ \t]*(direct_pcm_24|direct_pcm_32)[ \t]*\{""", RegexOption.MULTILINE)
        val matches = sectionRegex.findAll(joined).toList()
        if (matches.isEmpty()) {
            return TweakComplianceItem(
                id = TweakCheckId.DIRECT_PCM_ROUTING,
                state = TweakComplianceState.ALREADY_DONE,
                satisfiedCount = 1,
                totalCount = 1,
                evidence = "direct_pcm_24/32: N/A",
            )
        }
        var sat = 0
        var total = 0
        val lines = joined.lines()
        var i = 0
        while (i < lines.size) {
            if (Regex("""^[ \t]*(direct_pcm_24|direct_pcm_32)[ \t]*\{""").containsMatchIn(lines[i])) {
                total++
                var braceDepth = 1
                var hasDirectPcm = false
                var j = i + 1
                while (j < lines.size && braceDepth > 0) {
                    val l = lines[j]
                    if (l.contains("AUDIO_OUTPUT_FLAG_DIRECT_PCM")) hasDirectPcm = true
                    braceDepth += l.count { it == '{' } - l.count { it == '}' }
                    j++
                }
                if (hasDirectPcm) sat++
                i = j
            } else {
                i++
            }
        }
        return buildItem(TweakCheckId.DIRECT_PCM_ROUTING, sat, total, "DIRECT_PCM $sat/$total")
    }

    private fun auditDisableAllEffects(inputs: AuditInputs): TweakComplianceItem {
        val fxJoined = inputs.audioEffectsXmlSamples.joinToString("\n")
        if (fxJoined.isBlank()) {
            return TweakComplianceItem(TweakCheckId.DISABLE_ALL_EFFECTS, TweakComplianceState.RECOMMENDED, 0, 1)
        }
        val essentialRegex = Regex(
            """name="(volume|volumesw|acoustic_echo_canceler|aec|noise_suppression|ns|automatic_gain_control[^"]*)"""",
        )
        val nonEssentialCount = fxJoined.lines().count { line ->
            Regex("""<effect\s+""").containsMatchIn(line) && !essentialRegex.containsMatchIn(line)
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
        expected: Map<String, String>,
        liveProps: Map<String, String>,
    ): TweakComplianceItem {
        if (expected.isEmpty()) {
            return TweakComplianceItem(id, TweakComplianceState.UNAVAILABLE)
        }
        var sat = 0
        for ((k, want) in expected) {
            val cur = liveProps[k].orEmpty().trim()
            if (cur.equals(want, ignoreCase = true)) {
                sat++
            }
        }
        return buildItem(id, sat, expected.size, "props $sat/${expected.size}")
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

    private fun alsaValuesMatch(current: String, target: String, type: AlsaControlType): Boolean {
        val c = current.trim()
        val t = target.trim()
        if (c.equals(t, ignoreCase = true)) return true
        if (type == AlsaControlType.BOOL) {
            val cb = TinymixParser.parseBool(c)
            val tb = TinymixParser.parseBool(t)
            if (cb != -1 && tb != -1) return cb == tb
        }
        return false
    }
}
