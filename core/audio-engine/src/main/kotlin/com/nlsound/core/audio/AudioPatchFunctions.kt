package com.nlsound.core.audio

/**
 * Pure stateless, capability-driven XML/conf/prop patchers.
 *
 * ZERO hardcoded device codenames, ZERO hardcoded legacy SoC lists, ZERO hardcoded Dolby DAX regexes
 * (Dolby DAX3 tuning is handled exclusively by `:core:dax-model`'s lossless XML AST + live AudioEffect).
 * Every transformation reacts strictly to the real XML structure and dynamic hardware capabilities.
 */
object AudioPatchFunctions {

    // Known audio-effect package patterns discovered dynamically via `pm list packages`
    val KNOWN_EFFECT_PACKAGE_SIGNATURES = listOf(
        "musicfx",
        "audioeffect",
        "daxappui",
        "audiofx",
        "samsung.android.dap",
        "dirac",
        "misound",
        "dts.dtsxultra",
        "waves.maxx",
    )

    // --- Volume Curves ---

    fun patchVolumeTables(xml: String, hw: DeviceHardwareProfile): String {
        if (hw.isVolumeStepsProtected) return xml
        var out = xml
        val is160Scale = out.contains("<point>160,")

        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<reference name="DEFAULT_(SYSTEM|DEVICE_CATEGORY_EXT_MEDIA|NON_MUTABLE_EXT)_VOLUME_CURVE""""),
            Regex("""</reference>"""),
        ) { block ->
            block.replace(Regex("""<point>100,-[0-9]+</point>"""), "<point>100,0</point>")
        }

        if (is160Scale) {
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<reference name="DEFAULT_MEDIA_VOLUME_CURVE[^"]*""""),
                Regex("""</reference>"""),
            ) { block ->
                block.replace(Regex("""<point>160,-[0-9]+</point>"""), "<point>160,0</point>")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<reference name="DEFAULT_(DEVICE_CATEGORY_SPEAKER|NON_MUTABLE_SPEAKER)_VOLUME_CURVE""""),
                Regex("""</reference>"""),
            ) { block ->
                block.replace(Regex("""<point>160,-[0-9]+</point>"""), "<point>160,0</point>")
            }
        } else {
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<reference name="DEFAULT_(DEVICE_CATEGORY_HEADSET|NON_MUTABLE_HEADSET)_VOLUME_CURVE""""),
                Regex("""</reference>"""),
            ) { block ->
                block
                    .replace(Regex("""<point>1,-[0-9]+</point>"""), "<point>1,-6400</point>")
                    .replace(Regex("""<point>33,-[0-9]+</point>"""), "<point>33,-3800</point>")
                    .replace(Regex("""<point>66,-[0-9]+</point>"""), "<point>66,-1800</point>")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<reference name="DEFAULT_(MEDIA|NON_MUTABLE)_VOLUME_CURVE""""),
                Regex("""</reference>"""),
            ) { block ->
                block
                    .replace(Regex("""<point>1,-[0-9]+</point>"""), "<point>1,-6000</point>")
                    .replace(Regex("""<point>20,-[0-9]+</point>"""), "<point>20,-4200</point>")
                    .replace(Regex("""<point>60,-[0-9]+</point>"""), "<point>60,-1800</point>")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<reference name="DEFAULT_(DEVICE_CATEGORY_SPEAKER|NON_MUTABLE_SPEAKER)_VOLUME_CURVE""""),
                Regex("""</reference>"""),
            ) { block ->
                block
                    .replace(Regex("""<point>1,-[0-9]+</point>"""), "<point>1,-5800</point>")
                    .replace(Regex("""<point>20,-[0-9]+</point>"""), "<point>20,-4000</point>")
                    .replace(Regex("""<point>60,-[0-9]+</point>"""), "<point>60,-1700</point>")
            }
        }
        return out
    }

    // --- Shared Comment-Stripping & Protected-Path Helpers (1:1 Parity Between Patcher & Compliance Auditor) ---

    private val XML_COMMENT_REGEX = Regex("""<!--.*?-->""", setOf(RegexOption.DOT_MATCHES_ALL))

    fun stripXmlComments(xml: String): String = XML_COMMENT_REGEX.replace(xml, "")

    fun stripConfComments(conf: String): String =
        conf.lines().joinToString("\n") { line ->
            val hashIdx = line.indexOf('#')
            if (hashIdx >= 0) line.substring(0, hashIdx) else line
        }

    // --- Mixer RX & DEC Volumes ---

    private val PROTECTED_MIXER_PATH_REGEX = Regex(
        """handset|ear|rcv|voice|call|incall|hearing|tty|ultrasound|upd|camera|camcorder|video-rec|haptic|vibrat|sound-trigger|vi-feedback|echo-reference|sidetone""",
        RegexOption.IGNORE_CASE,
    )
    private val PATH_OPEN_REGEX = Regex("""<path\s+[^>]*name="([^"]+)"""")
    internal val VOICE_LINE_REGEX = Regex("""EAR|RCV|Handset|voice|ear|rcv|handset""")

    /**
     * Returns only non-commented lines of a mixer_paths XML that lie OUTSIDE protected
     * voice/handset/earpiece/UPD/camera/haptics `<path>` blocks — identical scope to [transformNonVoiceMixerLines].
     */
    fun extractNonVoiceMixerLines(xml: String, skipRoot: Boolean = false): List<String> {
        val cleaned = stripXmlComments(xml)
        val out = ArrayList<String>()
        var protectedPathDepth = 0
        var pathDepth = 0
        for (line in cleaned.lines()) {
            val openMatch = PATH_OPEN_REGEX.find(line)
            val isSelfClosingPath = openMatch != null && line.contains("/>")
            if (openMatch != null && !isSelfClosingPath) {
                pathDepth++
                if (protectedPathDepth > 0 || PROTECTED_MIXER_PATH_REGEX.containsMatchIn(openMatch.groupValues[1])) {
                    protectedPathDepth++
                }
                continue
            }
            if (line.contains("</path>")) {
                if (protectedPathDepth > 0) protectedPathDepth--
                if (pathDepth > 0) pathDepth--
                continue
            }
            if (protectedPathDepth == 0 && !(skipRoot && pathDepth == 0)) {
                out.add(line)
            }
        }
        return out
    }

    /**
     * Transforms lines of a mixer_paths XML while skipping `<path name="...">` blocks
     * belonging to earpiece/handset/voice/call/ultrasonic-proximity/camera/haptics routes so telephony
     * audio, call-end tones, and Camera/CamX audio graphs are never overdriven or broken.
     * When [skipRoot] is true, root `<mixer>` default `<ctl>` entries outside any `<path>` are also preserved.
     */
    private fun transformNonVoiceMixerLines(
        xml: String,
        skipRoot: Boolean = false,
        transformLine: (String) -> String,
    ): String {
        val out = ArrayList<String>()
        var protectedPathDepth = 0
        var pathDepth = 0
        var inComment = false
        for (line in xml.lines()) {
            val trimmed = line.trim()
            if (inComment) {
                out.add(line)
                if (trimmed.contains("-->")) inComment = false
                continue
            }
            if (trimmed.startsWith("<!--")) {
                out.add(line)
                if (!trimmed.contains("-->")) inComment = true
                continue
            }
            val openMatch = PATH_OPEN_REGEX.find(line)
            val isSelfClosingPath = openMatch != null && line.contains("/>")
            if (openMatch != null && !isSelfClosingPath) {
                pathDepth++
                if (protectedPathDepth > 0 || PROTECTED_MIXER_PATH_REGEX.containsMatchIn(openMatch.groupValues[1])) {
                    protectedPathDepth++
                }
                out.add(line)
                continue
            }
            if (line.contains("</path>")) {
                if (protectedPathDepth > 0) protectedPathDepth--
                if (pathDepth > 0) pathDepth--
                out.add(line)
                continue
            }
            if (protectedPathDepth > 0 || (skipRoot && pathDepth == 0)) {
                out.add(line)
            } else {
                out.add(transformLine(line))
            }
        }
        return out.joinToString("\n")
    }

    fun patchMixerMediaVolume(xml: String, level: Int): String {
        // Preserve root <mixer> RX defaults and protected (voice/earpiece/UPD/camera/haptics) paths:
        // overwriting global RX defaults breaks handset/UPD/CamX audio init on HyperOS 3+ / Android 16.
        return transformNonVoiceMixerLines(xml, skipRoot = true) { raw ->
            var line = raw
            for (idx in 0..2) {
                line = line
                    .replace(Regex("""(name="RX$idx Digital Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
                    .replace(Regex("""(name="WSA_RX$idx Digital Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
                    .replace(Regex("""(name="RX_RX$idx Digital Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
                    .replace(Regex("""(name="RX_RX$idx Mix Digital Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
            }
            line
        }
    }

    fun patchMixerMicVolume(xml: String, level: Int): String {
        return xml
            .replace(Regex("""(name="DEC[0-2] Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
            .replace(Regex("""(name="TX_DEC[0-2] Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
    }

    // --- Bit Depth ---

    fun patchPlatformInfoBitDepth(xml: String, bitWidth: String): String {
        val devices = listOf(
            "SND_DEVICE_OUT_SPEAKER",
            "SND_DEVICE_OUT_HEADPHONES",
            "SND_DEVICE_OUT_SPEAKER_REVERSE",
            "SND_DEVICE_OUT_SPEAKER_PROTECTED",
            "SND_DEVICE_OUT_HEADPHONES_44_1",
            "SND_DEVICE_OUT_GAME_SPEAKER",
            "SND_DEVICE_OUT_GAME_HEADPHONES",
            "SND_DEVICE_OUT_BT_A2DP",
        )
        var out = xml
        for (dev in devices) {
            out = out.replace(
                Regex("""device name="$dev" bit_width="[^"]*""""),
                """device name="$dev" bit_width="$bitWidth"""",
            )
        }
        out = out.replace(
            Regex("""(app uc_type="[^"]*" mode="default" bit_width=")[^"]*""""),
        ) { "${it.groupValues[1]}$bitWidth\"" }
        return out
    }

    /**
     * Dynamically patches PAL out-device bit depth based purely on XML nodes present in resourcemanager*.xml
     * (no hardcoded device codenames).
     */
    fun patchResourceManagerBitDepth(xml: String, bit: BitDepthOption): String {
        val bitWidth = bit.bitWidth ?: return xml
        val resFormat = bit.palFormat ?: return xml
        var out = xml

        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<out-device>"""),
            Regex("""</out-device>"""),
        ) { block ->
            val isWiredOrProxy = Regex("""<id>(PAL_DEVICE_NONE|PAL_DEVICE_OUT_PROXY|PAL_DEVICE_OUT_WIRED_HEADSET|PAL_DEVICE_OUT_WIRED_HEADPHONE)</id>""")
                .containsMatchIn(block)
            val isSpeakerWithBitFmt = block.contains("<id>PAL_DEVICE_OUT_SPEAKER</id>") &&
                block.contains("<supported_bit_format>")
            when {
                isWiredOrProxy -> block.replace(Regex("""<bit_width>(16|24|32)</bit_width>"""), "<bit_width>$bitWidth</bit_width>")
                isSpeakerWithBitFmt -> block
                    .replace(Regex("""<bit_width>(16|24|32)</bit_width>"""), "<bit_width>$bitWidth</bit_width>")
                    .replace(Regex("""<supported_bit_format>[^<]*"""), "<supported_bit_format>$resFormat")
                else -> block
            }
        }
        // Never touch <upd_rx_handset>/<upd_rx_speaker>: those are Ultrasonic Proximity Detection (UPD) paths
        // used during phone calls; altering their bit depth causes earpiece distortion and harsh call-end tones.
        return out
    }

    fun patchHifiPlaybackPolicy(xml: String, bit: BitDepthOption): String {
        if (!xml.contains("<audioPolicyConfiguration")) return xml
        val hifiRegex = Regex("""<mixPort\s[^>]*name="hifi_playback"[^>]*role="source"[^>]*>""")
        if (!hifiRegex.containsMatchIn(xml)) return xml

        val lines = xml.lines()
        val outLines = mutableListOf<String>()
        var patched = false

        for (line in lines) {
            if (!patched && hifiRegex.containsMatchIn(line)) {
                val indent = line.takeWhile { it == ' ' || it == '\t' }
                var modified = line
                if (!modified.contains("AUDIO_OUTPUT_FLAG_DIRECT")) {
                    modified = when {
                        modified.contains("flags=\"") ->
                            modified.replaceFirst("flags=\"", "flags=\"AUDIO_OUTPUT_FLAG_DIRECT ")
                        Regex("""/>\s*$""").containsMatchIn(modified) ->
                            modified.replace(Regex("""\s*/>\s*$"""), """ flags="AUDIO_OUTPUT_FLAG_DIRECT"/>""")
                        else ->
                            modified.replace(Regex("""\s*>\s*$"""), """ flags="AUDIO_OUTPUT_FLAG_DIRECT">""")
                    }
                }
                if (bit == BitDepthOption.BIT_24 && Regex("""/>\s*$""").containsMatchIn(modified)) {
                    val opened = modified.replace(Regex("""\s*/>\s*$"""), ">")
                    outLines.add(opened)
                    outLines.add("""$indent    <profile name="" format="AUDIO_FORMAT_DEFAULT" samplingRates="" channelMasks=""/>""")
                    outLines.add("""$indent    <profile name="" format="AUDIO_FORMAT_PCM_8_24_BIT" samplingRates="44100 48000 88200 96000 176400 192000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>""")
                    outLines.add("$indent</mixPort>")
                } else {
                    outLines.add(modified)
                }
                patched = true
            } else {
                outLines.add(line)
            }
        }

        if (!patched) return xml
        val candidate = outLines.joinToString("\n")
        return if (XmlBalanceValidator.validate(candidate).isValid) candidate else xml
    }

    fun patchAudioPolicyBitDepth(xml: String, bit: BitDepthOption, hw: DeviceHardwareProfile): String {
        val apcFormat = bit.apcFormat ?: return xml
        val out = patchHifiPlaybackPolicy(xml, bit)

        if (hw.isMtk) return out

        val profilesToInsert = when (bit) {
            BitDepthOption.BIT_24 -> listOf(
                """                    <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="44100,48000,88200,96000,176400,192000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>""",
                """                    <profile name="" format="AUDIO_FORMAT_PCM_8_24_BIT" samplingRates="44100,48000,88200,96000,176400,192000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>""",
            )
            BitDepthOption.BIT_32, BitDepthOption.FLOAT -> listOf(
                """                    <profile name="" format="$apcFormat" samplingRates="44100,48000,88200,96000,176400,192000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>""",
            )
            else -> return out
        }

        val targetMixPorts = listOf(
            "primary output",
            "deep_buffer",
            "direct_pcm",
            "virtual output.*",
            "usb_accessory output",
            "usb_surround_sound",
        )
        val targetDevicePorts = listOf(
            "AUDIO_DEVICE_OUT_SPEAKER",
            "AUDIO_DEVICE_OUT_WIRED_HEADSET",
            "AUDIO_DEVICE_OUT_WIRED_HEADPHONE",
            "AUDIO_DEVICE_OUT_USB_DEVICE",
            "AUDIO_DEVICE_OUT_USB_HEADSET",
        )

        val checkFormat = if (bit == BitDepthOption.BIT_24) "AUDIO_FORMAT_PCM_24_BIT_PACKED" else apcFormat
        val lines = out.lines()
        val result = mutableListOf<String>()

        for (i in lines.indices) {
            val line = lines[i]
            result.add(line)

            val isTargetMix = targetMixPorts.any { mport ->
                Regex("""<mixPort\s[^>]*name="$mport"[^>]*[^/]>\s*$""").containsMatchIn(line)
            }
            val isTargetDev = !isTargetMix && targetDevicePorts.any { dev ->
                Regex("""<devicePort\s[^>]*type="$dev"[^>]*[^/]>\s*$""").containsMatchIn(line)
            }

            if (isTargetMix || isTargetDev) {
                val lookAheadEnd = minOf(lines.lastIndex, i + 10)
                val alreadyHasFormat = (i + 1..lookAheadEnd).any { lines[it].contains(checkFormat) }
                if (!alreadyHasFormat) result.addAll(profilesToInsert)
            }
        }
        return result.joinToString("\n")
    }

    fun patchBackendConfBitDepth(xml: String, bitWidth: String): String {
        return xml.lines().joinToString("\n") { line ->
            if (line.contains("<device")) line.replace(Regex("""bits="[0-9]*""""), """bits="$bitWidth"""")
            else line
        }
    }

    fun patchAudioConfigsBitDepth(xml: String, bitWidth: String): String {
        return xml.replace(
            """"vendor.audio.flac.sw.decoder.${bitWidth}bit" value="false"""",
            """"vendor.audio.flac.sw.decoder.${bitWidth}bit" value="true"""",
        )
    }

    fun patchIoPolicyBitDepth(conf: String, bit: BitDepthOption): String {
        val bitWidth = bit.bitWidth ?: return conf
        val apcFormat = bit.apcFormat ?: return conf
        return BlockTextTransformer.transformBraceSections(
            conf,
            Regex("""^[ \t]*(direct_pcm_16|direct_pcm_24|direct_pcm_32|mmap_no_irq|hifi)[ \t]*\{"""),
        ) { section ->
            section
                .replace(Regex("""(bit_width[ \t]+)[0-9]+""")) { "${it.groupValues[1]}$bitWidth" }
                .replace(Regex("""(formats[ \t]+)[^\s]+""")) { "${it.groupValues[1]}$apcFormat" }
        }
    }

    // --- Sample Rate ---

    fun patchPlatformInfoSampleRate(xml: String, rateHz: Int): String {
        return xml.replace(
            Regex("""(app uc_type="[^"]*" mode="default" bit_width="[^"]*" id="[^"]*" max_rate=")[^"]*""""),
        ) { "${it.groupValues[1]}$rateHz\"" }
    }

    fun patchResourceManagerSampleRate(xml: String, rateHz: Int): String {
        return BlockTextTransformer.transformLineRangeBlocks(
            xml,
            Regex("""<out-device>"""),
            Regex("""</out-device>"""),
        ) { block ->
            if (!Regex("""<id>(PAL_DEVICE_NONE|PAL_DEVICE_OUT_PROXY|PAL_DEVICE_OUT_WIRED_HEADSET|PAL_DEVICE_OUT_WIRED_HEADPHONE)</id>""")
                    .containsMatchIn(block)
            ) {
                block
            } else {
                block.replace(
                    Regex("""<samplerate>(44100|48000|96000|192000|384000)</samplerate>"""),
                    "<samplerate>$rateHz</samplerate>",
                )
            }
        }
    }

    fun patchAudioPolicySampleRate(xml: String, rateHz: Int): String {
        if (rateHz == 44100 || rateHz == 48000) return xml
        val rateStr = rateHz.toString()
        val samplingAttrRegex = Regex("""samplingRates="([^"]*)"""")
        return xml.lines().joinToString("\n") { line ->
            if (!line.contains("<profile ")) line
            else {
                samplingAttrRegex.replace(line) { m ->
                    val current = m.groupValues[1]
                    if (current.isBlank()) m.value
                    else {
                        val sep = if (current.contains(',')) "," else if (current.contains(' ')) " " else ","
                        val tokens = current.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
                        if (rateStr in tokens) m.value else """samplingRates="$current$sep$rateStr""""
                    }
                }
            }
        }
    }

    fun patchBackendConfSampleRate(xml: String, rateHz: Int): String {
        return xml.lines().joinToString("\n") { line ->
            if (line.contains("<device")) line.replace(Regex("""rate="[0-9]*""""), """rate="$rateHz"""")
            else line
        }
    }

    fun patchIoPolicySampleRate(conf: String, rateHz: Int): String {
        val rateStr = rateHz.toString()
        return BlockTextTransformer.transformBraceSections(
            conf,
            Regex("""^[ \t]*(direct_pcm_24|direct_pcm_32|hifi)[ \t]*\{"""),
        ) { section ->
            section.lines().joinToString("\n") { line ->
                if (line.contains("sampling_rates") && !line.contains(rateStr)) {
                    line.replace(Regex("""(sampling_rates[ \t]+)(.+)""")) {
                        "${it.groupValues[1]}${it.groupValues[2]}|$rateStr"
                    }
                } else line
            }
        }
    }

    // --- Atomic HAL Hi-Fi / Offload, PAL Power Throttling & Pure DRC / Limiters ---

    val PAL_THROTTLING_FALSE_KEYS = listOf(
        "lowbattery_speaker_profile_support",
        "speaker_battery_monitor",
        "mute_speaker_enable",
        "support_smartpa_pm",
        "power_analysis_enable",
    )

    val PLATFORM_INFO_HIFI_KEYS = listOf(
        "native_audio_mode" to "true",
        "native_audio_44.1k_support" to "true",
        "hifi_filter" to "true",
        "bit_perfect_supported" to "true",
        "usb_output_direct_pcm" to "true",
        "usb_offload_burst_mode" to "true",
    )

    val AUDIO_CONFIGS_HIFI_CHECK_KEYS = listOf(
        "hifi_audio_enabled" to "true",
        "extn_resampler" to "true",
        "extn_flac_decoder" to "true",
        "pcm_offload_enabled_24" to "true",
        "flac_offload_enabled" to "true",
        "usb_offload_burst_mode" to "true",
    )

    val MTK_BESLOUDNESS_PARAMS = listOf(
        "MTK_BESLOUDNESS_SUPPORT" to "no",
        "MTK_BESLOUDNESS_RUN_WITH_HAL" to "no",
        "VIR_AUDIO_BLOUD_CUSTOMPARAMETER_V5" to "no",
    )

    val MTK_HIFI_PARAMS = listOf(
        "MTK_AURISYS_FRAMEWORK_SUPPORT" to "yes",
        "MTK_AUDIO" to "yes",
        "MTK_HIFIAUDIO_SUPPORT" to "yes",
        "MTK_AUDIO_HIERARCHICAL_PARAM_SUPPORT" to "yes",
        "SPK_PATH_NO_ANA" to "yes",
        "RCV_PATH_INT" to "yes",
        "VIR_SCENE_CUSTOMIZATION_SUPPORT" to "no",
        "MTK_A2DP_OFFLOAD_SUPPORT" to "no",
    )

    val MIXER_DRC_CTL_REGEX = Regex(
        """name="([^"]*(?:(?:^|[^A-Za-z])(?:COMP[0-9]*|A?DRC|MBDRC)(?![A-Za-z])|[Cc]ompander|[Ss]oftclip)[^"]*)"\s+value="([^"]*)"""",
    )
    val MIXER_NOISE_GATE_BOOL_REGEX = Regex(
        """name="([^"]*Noise Gate[^"]*)"\s+value="([^"]*)"""",
    )

    fun isMixerToggleEnabledValue(value: String): Boolean {
        val v = value.trim()
        if (v.isEmpty()) return false
        if (v.equals("0", ignoreCase = true) ||
            v.equals("off", ignoreCase = true) ||
            v.equals("false", ignoreCase = true) ||
            v.equals("disable", ignoreCase = true) ||
            v.equals("disabled", ignoreCase = true)
        ) {
            return false
        }
        val num = v.toIntOrNull()
        if (num != null) return num > 0
        return v.equals("on", ignoreCase = true) ||
            v.equals("true", ignoreCase = true) ||
            v.equals("enable", ignoreCase = true) ||
            v.equals("enabled", ignoreCase = true)
    }

    fun isBooleanNoiseGateValue(value: String): Boolean {
        val v = value.trim()
        return v == "0" || v == "1" ||
            v.equals("on", ignoreCase = true) ||
            v.equals("off", ignoreCase = true) ||
            v.equals("true", ignoreCase = true) ||
            v.equals("false", ignoreCase = true)
    }

    fun resolveDspBitTarget(config: TweakConfig): Pair<String?, String?> {
        return when (config.bitDepth) {
            BitDepthOption.BIT_32, BitDepthOption.FLOAT -> "true" to "32"
            BitDepthOption.BIT_24 -> "false" to "24"
            BitDepthOption.BIT_16 -> "false" to "16"
            BitDepthOption.STOCK -> when (config.sampleRate) {
                SampleRateOption.HZ_384000 -> "true" to "32"
                SampleRateOption.HZ_96000, SampleRateOption.HZ_192000 -> "false" to "24"
                else -> null to null
            }
        }
    }

    /** HAL Hi-Fi & Native Audio flags in audio_platform_info*.xml (belongs to enableHalHifiAndOffload). */
    fun patchPlatformInfoHifi(xml: String, config: TweakConfig): String {
        val (true32, dspBits) = resolveDspBitTarget(config)
        var out = xml
        for ((k, want) in PLATFORM_INFO_HIFI_KEYS) {
            out = out.replace(
                Regex("""param key="${Regex.escape(k)}" value="[^"]*""""),
                """param key="$k" value="$want"""",
            )
        }
        if (dspBits != null && true32 != null) {
            out = out
                .replace(Regex("""param key="true_32_bit" value="[^"]*""""), """param key="true_32_bit" value="$true32"""")
                .replace(Regex("""param key="dsp_bit_width" value="[^"]*""""), """param key="dsp_bit_width" value="$dspBits"""")
        }
        return out
    }

    /**
     * Pure PAL / SmartPA battery & power throttling bypass in resourcemanager*.xml
     * (belongs strictly to disablePalPowerThrottling).
     */
    fun patchResourceManagerPowerThrottling(xml: String): String {
        var out = xml
        for (key in PAL_THROTTLING_FALSE_KEYS) {
            out = out.replace(
                Regex("""param key="${Regex.escape(key)}" value="true""""),
                """param key="$key" value="false"""",
            )
        }
        out = out.replace(Regex("""param key="logging_level" value="[0-9]+""""), """param key="logging_level" value="0"""")
        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<[^>]*(smartpa|bat|battery|vbat)[^>]*gain[^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""</[^>]*gain[^>]*>""", RegexOption.IGNORE_CASE),
        ) { block ->
            block
                .replace(Regex("""gain="-[0-9.]+""""), """gain="0"""")
                .replace(Regex("""value="-[0-9.]+""""), """value="0"""")
        }
        return out
    }

    /**
     * Pure HAL Hi-Fi, fractional_sr (wired headphones only) & native offload flags in resourcemanager*.xml
     * (belongs strictly to enableHalHifiAndOffload).
     */
    fun patchResourceManagerHifiAndOffload(xml: String, config: TweakConfig): String {
        val (_, targetDsp) = resolveDspBitTarget(config)
        val dspBits = targetDsp ?: "32"
        val true32 = if (dspBits == "32") "true" else "false"

        var out = xml.replace("""param key="hifi_filter" value="false"""", """param key="hifi_filter" value="true"""")

        // Never touch <upd_rx_handset>/<upd_rx_speaker> (Ultrasonic Proximity Detection) or PAL_DEVICE_OUT_HANDSET
        // fractional_sr: changing those breaks earpiece voice-call clock sync and call-end tones on Qualcomm PAL/CS35L41.
        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<id>PAL_DEVICE_OUT_WIRED_(HEADPHONE|HEADSET)</id>"""),
            Regex("""</out-device>"""),
        ) { block ->
            block.replace("<fractional_sr>0</fractional_sr>", "<fractional_sr>1</fractional_sr>")
        }

        val duplicateParamRegex = Regex(
            """param key="(native_audio_44\.1k_support|bit_perfect_supported|usb_output_direct_pcm|usb_offload_burst_mode|true_32_bit|dsp_bit_width)""""
        )
        out = out.lines().filterNot { duplicateParamRegex.containsMatchIn(it) }.joinToString("\n")

        val injected = """
            |    <param key="native_audio_44.1k_support" value="true"/>
            |    <param key="bit_perfect_supported" value="true"/>
            |    <param key="usb_output_direct_pcm" value="true"/>
            |    <param key="usb_offload_burst_mode" value="true"/>
            |    <param key="true_32_bit" value="$true32"/>
            |    <param key="dsp_bit_width" value="$dspBits"/>
            |    </config_params>
        """.trimMargin()

        if (out.contains("</config_params>")) {
            out = out.replaceFirst("</config_params>", injected)
        }
        return out
    }

    /** Backwards-compatible wrapper used by existing callers/tests. */
    fun patchResourceManagerDrc(xml: String, config: TweakConfig): String =
        patchResourceManagerHifiAndOffload(patchResourceManagerPowerThrottling(xml), config)

    fun patchAudioPolicyDrc(xml: String): String =
        xml.replace("""speaker_drc_enabled="true"""", """speaker_drc_enabled="false"""")

    /** HAL Hi-Fi & hardware offload flags in audio_configs*.xml (belongs to enableHalHifiAndOffload). */
    fun patchAudioConfigsHifi(xml: String, hw: DeviceHardwareProfile): String {
        val pairs = listOf(
            "audio.offload.min.duration.secs" to "10",
            "audio.offload.video" to "false",
            "vendor.audio.av.streaming.offload.enable" to "true",
            "vendor.audio.offload.track.enable" to "true",
            "vendor.audio.offload.multiple.enabled" to "true",
            "vendor.audio.offload.gapless.enabled" to "true",
            "audio_extn_formats_enabled" to "true",
            "hifi_audio_enabled" to "true",
            "keep_alive_enabled" to "true",
            "custom_stereo_enabled" to "true",
            "extn_resampler" to "true",
            "extn_flac_decoder" to "true",
            "extn_compress_format" to "true",
            "pcm_offload_enabled_16" to "true",
            "pcm_offload_enabled_24" to "true",
            "pcm_offload_enabled_32" to "true",
            "a2dp_offload_enabled" to "true",
            "flac_offload_enabled" to "true",
            "alac_offload_enabled" to "true",
            "ape_offload_enabled" to "true",
            "vorbis_offload_enabled" to "true",
            "aac_adts_offload_enabled" to "true",
            "qti_flac_decoder" to "true",
            "vendor.audio.use.sw.alac.decoder" to "true",
            "vendor.audio.use.sw.ape.decoder" to "true",
            "vendor.audio.parser.ip.buffer.size" to "262144",
            "usb_offload_burst_mode" to "true",
        )
        var out = xml
        for ((k, v) in pairs) {
            out = out.replace(Regex(""""${Regex.escape(k)}" value="[^"]*""""), """"$k" value="$v"""")
        }
        if (hw.hasTfa) {
            out = out
                .replace(Regex(""""ext_spkr_enabled" value="[^"]*""""), """"ext_spkr_enabled" value="true"""")
                .replace(Regex(""""ext_spkr_tfa_enabled" value="[^"]*""""), """"ext_spkr_tfa_enabled" value="true"""")
        } else {
            out = out.replace(Regex(""""ext_spkr_tfa_enabled" value="[^"]*""""), """"ext_spkr_tfa_enabled" value="false"""")
        }
        return out
    }

    fun patchMediaCodecsDrc(xml: String): String {
        var out = xml
        out = BlockTextTransformer.transformLineRangeBlocks(
            out, Regex("""<MediaCodec\s[^>]*flac"""), Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="sample-rate" ranges="[^"]*""""), """name="sample-rate" ranges="8000-192000"""")
                .replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="1-21000000"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out, Regex("""<MediaCodec\s[^>]*aac\.decoder"""), Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="sample-rate" ranges="[^"]*""""), """name="sample-rate" ranges="7350-96000"""")
                .replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="8000-640000"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out, Regex("""<MediaCodec\s[^>]*aac\.encoder"""), Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="6"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="8000-512000"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out, Regex("""<MediaCodec\s[^>]*opus"""), Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="6000-510000"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out, Regex("""<MediaCodec\s[^>]*vorbis"""), Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="sample-rate" ranges="[^"]*""""), """name="sample-rate" ranges="8000-192000"""")
                .replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out, Regex("""<MediaCodec\s[^>]*(eac3|ac4|ac3)"""), Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="sample-rate" ranges="[^"]*""""), """name="sample-rate" ranges="32000-48000"""")
                .replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="32000-6144000"""")
        }
        return out
    }

    fun patchMicCharacteristicsDrc(xml: String): String {
        return xml
            .replace("AUDIO_MICROPHONE_CHANNEL_MAPPING_PROCESSED", "AUDIO_MICROPHONE_CHANNEL_MAPPING_DIRECT")
            .replace(Regex("""max_spl="[0-9.]+""""), """max_spl="140.0"""")
            .replace(Regex("""min_spl="[0-9.]+""""), """min_spl="25.0"""")
            .replace(Regex("""sensitivity="-[0-9.]+""""), """sensitivity="-38.0"""")
    }

    fun patchAurisysConfigHifi(xml: String): String {
        val rates = "8000,11025,12000,16000,22050,24000,32000,44100,48000,64000,88200,96000,128000,176400,192000,384000"
        return BlockTextTransformer.transformLineRangeBlocks(
            xml, Regex("""library.*name="(mtk_bessound|mtk_iir)""""), Regex("""/library"""),
        ) { block ->
            block
                .replace(Regex("""sample_rate="[^"]*""""), """sample_rate="$rates"""")
                .replace(Regex("""audio_format="[^"]*""""), """audio_format="AUDIO_FORMAT_PCM_32_BIT"""")
        }
    }

    fun patchAudioDeviceHifi(xml: String): String =
        xml.replace(
            Regex("""name="Audio_Speaker_class_Switch" value="[^"]*""""),
            """name="Audio_Speaker_class_Switch" value="CLASSH"""",
        )

    /** Pure MTK BesLoudness DRC/limiter disable in AudioParamOptions*.xml (belongs to disableLimitersAndDrc). */
    fun patchAudioParamOptionsDrc(xml: String): String {
        var out = xml
        for ((k, v) in MTK_BESLOUDNESS_PARAMS) {
            out = out.replace(Regex("""Param name="$k" value="[^"]*""""), """Param name="$k" value="$v"""")
        }
        return out
    }

    /** MTK Hi-Fi & Aurisys flags in AudioParamOptions*.xml (belongs to enableHalHifiAndOffload). */
    fun patchAudioParamOptionsHifi(xml: String): String {
        var out = xml
        for ((k, v) in MTK_HIFI_PARAMS) {
            out = out.replace(Regex("""Param name="$k" value="[^"]*""""), """Param name="$k" value="$v"""")
        }
        return out
    }

    /**
     * Pure hardware mixer DRC / Compander / MBDRC / Softclip / boolean Noise Gate bypass.
     * Strictly skips XML comments and protected voice/handset/earpiece/UPD/camera/haptics paths.
     */
    fun patchMixerPathsDrc(xml: String): String {
        return transformNonVoiceMixerLines(xml) { rawLine ->
            var line = rawLine
            if (!VOICE_LINE_REGEX.containsMatchIn(line)) {
                line = MIXER_DRC_CTL_REGEX.replace(line) { m ->
                    """name="${m.groupValues[1]}" value="0""""
                }
            }
            // Only zero boolean 0/1/On/Off Noise Gate switches — NEVER overwrite Cirrus CS35L41 multi-bit register values (e.g. 51, 16245)!
            line = MIXER_NOISE_GATE_BOOL_REGEX.replace(line) { m ->
                if (isBooleanNoiseGateValue(m.groupValues[2]) && isMixerToggleEnabledValue(m.groupValues[2])) {
                    """name="${m.groupValues[1]}" value="0""""
                } else {
                    m.value
                }
            }
            line
        }
    }

    // --- Vendor Hi-Fi Features ---

    val VENDOR_AUDIO_FEATURE_NAMES = listOf(
        "support_samplerate_48000",
        "support_samplerate_96000",
        "support_samplerate_192000",
        "support_samplerate_352000",
        "support_samplerate_384000",
        "support_low_latency",
        "support_mid_latency",
        "support_high_latency",
        "support_dolby",
        "support_lhdc_offload",
        "support_audio_share",
        "support_a2dp_latency",
        "support_24bit_record",
        "support_hd_record_param",
        "support_stereo_record",
        "support_interview_record_param",
        "support_camera_audio_focus",
        "support_earback",
    )

    fun patchVendorDeviceFeatures(xml: String): String {
        var out = xml
        for (feat in VENDOR_AUDIO_FEATURE_NAMES) {
            val esc = Regex.escape(feat)
            out = out
                .replace(Regex("""(name="$esc"[^>]*>\s*)false(\s*</)""", RegexOption.IGNORE_CASE)) {
                    "${it.groupValues[1]}true${it.groupValues[2]}"
                }
                .replace(Regex("""(name="$esc"[^>]*\bvalue=)(["']?)false(\2)""", RegexOption.IGNORE_CASE)) {
                    "${it.groupValues[1]}${it.groupValues[2]}true${it.groupValues[3]}"
                }
        }
        return out
    }

    fun patchProAudioFeature(xml: String): String {
        val filtered = xml.lines().filterNot {
            it.contains("""name="android.hardware.audio.pro"""") ||
                it.contains("""name="android.hardware.broadcastradio"""")
        }
        val out = mutableListOf<String>()
        for (line in filtered) {
            out.add(line)
            if (line.contains("<permissions>") || line.contains("<config>")) {
                out.add("""    <feature name="android.hardware.audio.pro"/>""")
            }
        }
        return out.joinToString("\n")
    }

    // --- Headphone HPF 4Hz (Strict) & Codec Hi-Fi Analog / SmartPA Tuning (100% Dynamic — ZERO codename hardcodes) ---

    fun resolveHpf4HzToken(xml: String, hw: DeviceHardwareProfile): String =
        hw.capabilities.hpfTarget4HzEnum
            ?: if (xml.contains("MIN_3DB_", ignoreCase = true)) "MIN_3DB_4Hz" else "CF_NEG_3DB_4HZ"

    /** Strictly shifts `RX[0-9] HPF cut off` to 4 Hz on non-voice mixer paths (does NOT touch analog power or SmartPA). */
    fun patchMixerPathsHpf4Hz(xml: String, hw: DeviceHardwareProfile): String {
        val hpfToken = resolveHpf4HzToken(xml, hw)
        return transformNonVoiceMixerLines(xml) { rawLine ->
            rawLine.replace(Regex("""(name="RX[0-9]\s+HPF\s+cut\s+off"\s+value=")[^"]*"""", RegexOption.IGNORE_CASE)) {
                "${it.groupValues[1]}$hpfToken\""
            }
        }
    }

    /**
     * Dynamically resolves exact target values for Codec Hi-Fi analog modes & SmartPA controls,
     * validating ENUM options against live ALSA capabilities so both patcher and compliance auditor agree 1:1.
     */
    fun resolveAnalogHifiTargets(xml: String, hw: DeviceHardwareProfile): LinkedHashMap<String, String> {
        val hpfToken = resolveHpf4HzToken(xml, hw)
        val targets = LinkedHashMap<String, String>()

        fun pickValidAlsaEnum(ctrlName: String, vararg preferred: String): String {
            val ctrl = hw.alsaControls.firstOrNull { it.name.equals(ctrlName, ignoreCase = true) }
            if (ctrl != null && ctrl.enumOptions.isNotEmpty()) {
                for (cand in preferred) {
                    ctrl.enumOptions.firstOrNull { it.equals(cand, ignoreCase = true) }?.let { return it }
                }
            }
            return preferred.first()
        }

        val pwrModeTarget = pickValidAlsaEnum("RX_HPH_PWR_MODE", "HIFI", "LOHIFI")
        val hphModeTarget = if (hpfToken.equals("MIN_3DB_4Hz", ignoreCase = true)) {
            pickValidAlsaEnum("RX HPH Mode", "HD2", "CLS_H_HIFI", "CLS_H_LOHIFI")
        } else {
            pickValidAlsaEnum("RX HPH Mode", "CLS_H_HIFI", "CLS_H_LOHIFI", "HD2")
        }
        val hphHd2Target = pickValidAlsaEnum("RX_HPH HD2 Mode", "ON", "On")

        if (hpfToken.equals("MIN_3DB_4Hz", ignoreCase = true)) {
            targets["RX HPH Mode"] = hphModeTarget
            targets["RX_HPH HD2 Mode"] = hphHd2Target
            targets["RX HPH HD2 Mode"] = hphHd2Target
        } else {
            targets["RX_HPH_PWR_MODE"] = pwrModeTarget
            targets["RX HPH Mode"] = hphModeTarget
            targets["HPH Interpolator Mode"] = "PURE_HIFI"
            // Only target HPH Type as ENUM string if ALSA didn't report it as INT
            val hphTypeCtrl = hw.alsaControls.firstOrNull { it.name.equals("HPH Type", ignoreCase = true) }
            if (hphTypeCtrl == null || hphTypeCtrl.type == AlsaControlType.ENUM) {
                targets["HPH Type"] = pickValidAlsaEnum("HPH Type", "HQ", "HIFI")
            }
        }

        val commonControls = listOf(
            "PowerCtrl" to "0",
            "DSD_L Switch" to "1",
            "DSD_R Switch" to "1",
            "Amp DSP Enable" to "1",
            "BDE AMP Enable" to "0",
            "Amp Volume Location" to "1",
            "Adsp Working Mode" to "full",
            "RX_Native" to "ON",
            "HiFi Function" to "On",
            "HiFi Filter" to "1",
            "Audiosphere Enable" to "Off",
            "MSM ASphere Set Param" to "0",
            "LPI Enable" to "0",
            "Boost Class-H Tracking Enable" to "1",
            "DRE DRE Switch" to "1",
        )
        for ((k, v) in commonControls) targets[k] = v

        val hasTfaXml = hw.hasTfa || Regex("""name="TFA|name="Tfa Enable""", RegexOption.IGNORE_CASE).containsMatchIn(xml)
        val hasCirrusXml = hw.hasCirrus || xml.contains("name=\"Cirrus SP", ignoreCase = true)
        val hasTasXml = hw.hasTas || xml.contains("name=\"TAS25", ignoreCase = true)
        val hasAwinicXml = hw.hasAwinic || xml.contains("name=\"aw882", ignoreCase = true)
        val hasMaximXml = hw.hasMaxim || xml.contains("name=\"MAX98", ignoreCase = true)

        if (hasTfaXml) {
            targets["Tfa Enable"] = "1"
            targets["TFA987X_ALGO_STATUS"] = "ENABLE"
            targets["TFA987X_TX_ENABLE"] = "ENABLE"
        }
        if (hasCirrusXml) {
            targets["Cirrus SP Load Config"] = "Load"
            targets["Cirrus SP Channel Swap Duration"] = "9600"
        }
        if (hasTasXml) {
            targets["TAS25XX_SMARTPA_ENABLE"] = "ENABLE"
            targets["TAS25XX_ALGO_PROFILE"] = "MUSIC"
            targets["TAS256x Profile id"] = "1"
            targets["TAS2557 ClassD Edge"] = "7"
            targets["TAS2557 Volume"] = "30"
        }
        if (hasAwinicXml) {
            targets["aw882_xx_rx_switch"] = "Enable"
            targets["aw882_xx_tx_switch"] = "Enable"
            targets["aw882_copp_switch"] = "Enable"
        }
        if (hasMaximXml) {
            targets["MAX98373 DSP Enable"] = "1"
        }
        return targets
    }

    fun hasAnalogHifiControls(nonVoiceMixerXml: String, alsaControls: List<AlsaControlInfo>): Boolean {
        val sampleHw = DeviceHardwareProfile(alsaControls = alsaControls)
        val targets = resolveAnalogHifiTargets(nonVoiceMixerXml, sampleHw)
        val ctlNameRegex = Regex("""name="([^"]+)"""")
        return ctlNameRegex.findAll(nonVoiceMixerXml).any { m ->
            targets.containsKey(m.groupValues[1])
        }
    }

    /** Patches ONLY Codec Hi-Fi analog power/mode & SmartPA controls on non-voice mixer paths (belongs to headphoneAnalogHifi). */
    fun patchMixerPathsAnalogHifi(xml: String, hw: DeviceHardwareProfile): String {
        val targets = resolveAnalogHifiTargets(xml, hw)
        val ctlRegex = Regex("""(name="([^"]+)"\s+value=")[^"]*"""")
        return transformNonVoiceMixerLines(xml) { rawLine ->
            ctlRegex.replace(rawLine) { m ->
                val name = m.groupValues[2]
                val desired = targets[name]
                if (desired != null) "${m.groupValues[1]}$desired\"" else m.value
            }
        }
    }

    /** Backwards-compatible combined helper (HPF 4Hz + Analog Hi-Fi). */
    fun patchMixerPathsHpfAndAnalog(xml: String, hw: DeviceHardwareProfile): String =
        patchMixerPathsAnalogHifi(patchMixerPathsHpf4Hz(xml, hw), hw)

    // --- Direct PCM ---

    fun patchIoPolicyDirectPcm(conf: String): String {
        return BlockTextTransformer.transformBraceSections(
            conf,
            Regex("""^[ \t]*(direct_pcm_24|direct_pcm_32)[ \t]*\{"""),
        ) { section ->
            section.lines().joinToString("\n") { line ->
                if (!line.contains("AUDIO_OUTPUT_FLAG_DIRECT_PCM") &&
                    line.contains("flags") &&
                    line.contains("AUDIO_OUTPUT_FLAG_DIRECT")
                ) {
                    line.replace(Regex("""(flags[ \t]+.*AUDIO_OUTPUT_FLAG_DIRECT)""")) {
                        "${it.groupValues[1]}|AUDIO_OUTPUT_FLAG_DIRECT_PCM"
                    }
                } else line
            }
        }
    }

    // --- System Audio Effects ---

    fun patchMixerPathsDisableDolbyDs2(xml: String): String =
        xml.replace(Regex("""name="DS2 OnOff" value="[^"]*""""), """name="DS2 OnOff" value="0"""")

    fun patchDeviceFeaturesDisableDolby(xml: String): String {
        return xml
            .replace("""name="support_dolby" value=true""", """name="support_dolby" value=false""")
            .replace("""<bool name="support_dolby">true""", """<bool name="support_dolby">false""")
    }

    val ESSENTIAL_EFFECT_NAME_REGEX = Regex(
        """\bname="(volume|volumesw|acoustic_echo_canceler|aec|noise_suppression|ns|automatic_gain_control[^"]*)"""",
        RegexOption.IGNORE_CASE,
    )

    val SPATIALIZER_EFFECT_TAG_REGEX = Regex(
        """<effect\b[^>]*\bname="spatializer"[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    val RIVAL_OEM_EFFECT_TAG_REGEX = Regex(
        """<effect\b[^>]*\bname="(reverb|preset_reverb|environmental_reverb|loudness_enhancer|dynamics_processing|dirac[^"]*|misound[^"]*|sa3d[^"]*|dts[^"]*|waves[^"]*|oreality[^"]*|holosound[^"]*|harman[^"]*)"[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    val RIVAL_OEM_LIBRARY_TAG_REGEX = Regex(
        """<library\b[^>]*\bname="(dirac[^"]*|misound[^"]*|dts[^"]*|waves[^"]*|oreality[^"]*|holosound[^"]*)"[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    val AUDIO_EFFECTS_CONF_NON_ESSENTIAL_REGEX = Regex(
        """^[ \t]*[-a-zA-Z0-9_]*(reverb|equalizer|bassboost|virtualizer|downmix|loudness_enhancer|dynamics_processing|dirac|misound|dts|waves|sa3d|oreality|holosound|dap|dolby)[-a-zA-Z0-9_]*[ \t]*\{""",
        RegexOption.MULTILINE,
    )

    /** Removes ONLY Android Spatializer `<effect name="spatializer">` entries (strictly Dolby-safe). */
    fun patchAudioEffectsXmlSpatializer(xml: String): String {
        val out = mutableListOf<String>()
        var skipEffect = false
        var inComment = false
        for (line in xml.lines()) {
            val trimmed = line.trim()
            if (inComment) {
                out.add(line)
                if (trimmed.contains("-->")) inComment = false
                continue
            }
            if (trimmed.startsWith("<!--")) {
                out.add(line)
                if (!trimmed.contains("-->")) inComment = true
                continue
            }
            if (skipEffect) {
                if (line.contains("</effect>")) skipEffect = false
                continue
            }
            if (SPATIALIZER_EFFECT_TAG_REGEX.containsMatchIn(line)) {
                if (!line.contains("/>") && !line.contains("</effect>")) skipEffect = true
                continue
            }
            out.add(line)
        }
        return out.joinToString("\n")
    }

    /** Removes third-party OEM DSP & reverb/dynamics effects (attribute-order independent, strictly preserving Dolby Atmos). */
    fun patchAudioEffectsXmlPartial(xml: String): String {
        val out = mutableListOf<String>()
        var skipEffect = false
        var inComment = false
        for (line in xml.lines()) {
            val trimmed = line.trim()
            if (inComment) {
                out.add(line)
                if (trimmed.contains("-->")) inComment = false
                continue
            }
            if (trimmed.startsWith("<!--")) {
                out.add(line)
                if (!trimmed.contains("-->")) inComment = true
                continue
            }
            if (skipEffect) {
                if (line.contains("</effect>")) skipEffect = false
                continue
            }
            if (RIVAL_OEM_EFFECT_TAG_REGEX.containsMatchIn(line)) {
                if (!line.contains("/>") && !line.contains("</effect>")) skipEffect = true
                continue
            }
            if (RIVAL_OEM_LIBRARY_TAG_REGEX.containsMatchIn(line)) {
                continue
            }
            out.add(
                line.replace("""processing format="16bit"""", """processing format="float"""")
                    .replace("""processing format="24bit"""", """processing format="float""""),
            )
        }
        return out.joinToString("\n")
    }

    fun patchAudioEffectsXmlFull(xml: String): String {
        val out = mutableListOf<String>()
        var inPost = false
        var inProxy = false
        var skipEffect = false
        var inComment = false

        for (line in xml.lines()) {
            val trimmed = line.trim()
            if (inComment) {
                out.add(line)
                if (trimmed.contains("-->")) inComment = false
                continue
            }
            if (trimmed.startsWith("<!--")) {
                out.add(line)
                if (!trimmed.contains("-->")) inComment = true
                continue
            }
            if (line.contains("<postprocess>")) {
                inPost = true
                out.add("    <postprocess>")
                out.add("    </postprocess>")
                if (line.contains("</postprocess>")) inPost = false
                continue
            }
            if (inPost) {
                if (line.contains("</postprocess>")) inPost = false
                continue
            }
            if (line.contains("<effectProxy")) {
                if (!line.contains("/>") && !line.contains("</effectProxy>")) inProxy = true
                continue
            }
            if (inProxy) {
                if (line.contains("</effectProxy>")) inProxy = false
                continue
            }
            if (Regex("""<effect\b""").containsMatchIn(line)) {
                val isEssential = ESSENTIAL_EFFECT_NAME_REGEX.containsMatchIn(line)
                if (!isEssential) {
                    if (!line.contains("/>") && !line.contains("</effect>")) skipEffect = true
                    continue
                }
            }
            if (skipEffect) {
                if (line.contains("</effect>")) skipEffect = false
                continue
            }
            out.add(line)
        }
        return out.joinToString("\n")
    }

    fun patchAudioEffectsConfFull(conf: String): String {
        var out = BlockTextTransformer.transformBraceSections(
            conf, Regex("""^[ \t]*post_processing[ \t]*\{"""),
        ) { "post_processing {\n}" }
        out = BlockTextTransformer.transformBraceSections(
            out,
            Regex("""^[ \t]*[-a-zA-Z0-9_]*(reverb|equalizer|bassboost|virtualizer|downmix|loudness_enhancer|dynamics_processing|dirac|misound|dts|waves|sa3d|oreality|holosound|dap|dolby)[-a-zA-Z0-9_]*[ \t]*\{"""),
        ) { "" }
        return out
    }

    // --- Mixer Paths ALSA Sync ---

    // Controls that must NEVER be injected into root <mixer> defaults because earpiece/handset paths
    // rely on stock root defaults (e.g. RX_RX0 Digital Volume=84, RX INT0 DEM MUX=NORMAL_DSM_OUT).
    private val ROOT_UNSAFE_MIXER_CTL_REGEX = Regex(
        """^(RX_?RX[0-2]|WSA_RX[0-2]|RX[0-2])(?:\s+Mix)?\s+Digital Volume$|^RX INT[0-9] DEM MUX$|^EAR.*|^AUX_HPF.*""",
        RegexOption.IGNORE_CASE,
    )

    fun applyTinymixToMixerPaths(xml: String, rules: List<TinymixRule>): String {
        if (rules.isEmpty()) return xml
        val valMap = LinkedHashMap<String, String>()
        for (r in rules) valMap[r.control] = r.value

        val ctlNameRegex = Regex("""<ctl\s+name=["']([^"']+)["']""")
        val valueAttrRegex = Regex("""value=["'][^"']*["']""")
        val tfaProfileRegex = Regex("""^[ \t]*<ctl\s+name=["']TFA Profile["']""")
        val firstPathOrEndRegex = Regex("""^[ \t]*(<path[\s>]|</mixer>)""")

        val lines = xml.lines()
        val out = mutableListOf<String>()
        val inRoot = HashSet<String>()
        var firstPathSeen = false
        var voicePathDepth = 0
        var idx = 0

        while (idx < lines.size) {
            var line = lines[idx]

            if (!firstPathSeen && firstPathOrEndRegex.containsMatchIn(line)) {
                firstPathSeen = true
                for ((k, v) in valMap) {
                    if (k !in inRoot && !ROOT_UNSAFE_MIXER_CTL_REGEX.matches(k)) {
                        out.add("""    <ctl name="$k" value="$v" />""")
                    }
                }
            }

            // Track protected (voice/handset/earpiece/UPD/camera/haptics) <path> blocks so they are never overdriven
            val pathOpen = PATH_OPEN_REGEX.find(line)
            val isSelfClosingPath = pathOpen != null && line.contains("/>")
            if (pathOpen != null && !isSelfClosingPath) {
                if (voicePathDepth > 0 || PROTECTED_MIXER_PATH_REGEX.containsMatchIn(pathOpen.groupValues[1])) {
                    voicePathDepth++
                }
                out.add(line)
                idx++
                continue
            }
            if (line.contains("</path>")) {
                if (voicePathDepth > 0) voicePathDepth--
                out.add(line)
                idx++
                continue
            }
            if (voicePathDepth > 0) {
                out.add(line)
                idx++
                continue
            }

            if (firstPathSeen && tfaProfileRegex.containsMatchIn(line) && valMap.containsKey("TFA98XX ANA Volume")) {
                out.add(line)
                val anaVal = valMap.getValue("TFA98XX ANA Volume")
                if (idx + 1 < lines.size) {
                    idx++
                    val nextLine = lines[idx]
                    if (Regex("""name=["']TFA98XX ANA Volume["']""").containsMatchIn(nextLine)) {
                        out.add(valueAttrRegex.replaceFirst(nextLine, """value="$anaVal""""))
                    } else {
                        val indent = line.takeWhile { it == ' ' || it == '\t' }
                        out.add("""$indent<ctl name="TFA98XX ANA Volume" value="$anaVal" />""")
                        val subMatch = ctlNameRegex.find(nextLine)
                        if (subMatch != null && valMap.containsKey(subMatch.groupValues[1])) {
                            val subVal = valMap.getValue(subMatch.groupValues[1])
                            out.add(valueAttrRegex.replaceFirst(nextLine, """value="$subVal""""))
                        } else {
                            out.add(nextLine)
                        }
                    }
                }
                idx++
                continue
            }

            val ctlMatch = ctlNameRegex.find(line)
            if (ctlMatch != null) {
                val ctlName = ctlMatch.groupValues[1]
                if (valMap.containsKey(ctlName)) {
                    if (!firstPathSeen) {
                        inRoot.add(ctlName)
                        if (!ROOT_UNSAFE_MIXER_CTL_REGEX.matches(ctlName)) {
                            val targetVal = valMap.getValue(ctlName)
                            line = valueAttrRegex.replaceFirst(line, """value="$targetVal"""")
                        }
                    } else {
                        val targetVal = valMap.getValue(ctlName)
                        line = valueAttrRegex.replaceFirst(line, """value="$targetVal"""")
                    }
                }
            }
            out.add(line)
            idx++
        }
        return out.joinToString("\n")
    }

    // --- USB DAC Mic Fix ---

    fun patchUsbMicFix(xml: String): String =
        xml.replace("""type="AUDIO_DEVICE_IN_USB_HEADSET"""", """type="AUDIO_DEVICE_IN_LINE"""")

    // --- System Properties Synthesis ---

    fun synthesizeSystemProps(config: TweakConfig, hw: DeviceHardwareProfile): LinkedHashMap<String, String> {
        val props = LinkedHashMap<String, String>()

        if (!hw.isVolumeStepsProtected) {
            config.volumeSteps?.let { props["ro.config.media_vol_steps"] = it.toString() }
        }

        config.bitDepth.bitWidth?.let { bw ->
            props["persist.audio.format.${bw}bit"] = "true"
            props["persist.vendor.audio.format.${bw}bit"] = "true"
        }

        // Pure DRC / Limiter props (MTK BesLoudness only; SafeMedia & AAC DRC have their own dedicated toggle)
        if (config.disableLimitersAndDrc && hw.isMtk) {
            props["persist.vendor.audiohal.besloudness_state"] = "0"
        }

        // Separate Toggle: Android Safe Media Volume (CSD) & AAC Decoder DRC Bypass (100% Dolby-safe)
        if (config.bypassSafeVolumeAndAacDrc) {
            props["audio.safemedia.csd.force"] = "false"
            props["audio.safemedia.bypass"] = "true"
            props["ro.aac_drc_effect_type"] = "-1"
            props["aac_drc_heavy"] = "0"
            props["aac_drc_cut"] = "0"
            props["aac_drc_boost"] = "0"
            props["aac_drc_enc_target_level"] = "0"
            props["aac_drc_reference_level"] = "-1"
        }

        // Clean AudioFlinger Resampler Quality & Lossless Decoder Props (100% Dolby-safe, platform-adaptive)
        if (config.buildPropEngineTweaks) {
            val stopband = if (config.bitDepth == BitDepthOption.BIT_16) "100" else "144"
            val cutoff = config.sampleRate.cutoffPercent
            props["ro.audio.resampler.psd.enable_at_samplerate"] = "0"
            props["ro.audio.resampler.psd.stopband"] = stopband
            props["ro.audio.resampler.psd.cutoff_percent"] = cutoff
            props["ro.audio.resampler.psd.tbwcheat"] = "0"
            props["ro.audio.flinger_standbytime_ms"] = "3000"
            props["media.stagefright.audio.cbk"] = "true"

            if (hw.isQualcomm) {
                props["vendor.audio.feature.extn_formats.enable"] = "true"
                props["vendor.audio.feature.extn_flac_decoder.enable"] = "true"
                props["vendor.audio.feature.extn_resampler.enable"] = "true"
                props["vendor.qc2audio.per_frame.flac.dec.enabled"] = "true"
                props["vendor.audio.usb.disable.sidetone"] = "true"
            }

            if (hw.isMtk) {
                props["ro.vendor.mtk_hifiaudio_support"] = "1"
                props["ro.vendor.mtk_audio_alac_support"] = "1"
                props["ro.vendor.mtk_audio_ape_support"] = "1"
                props["ro.vendor.mtk_audio_flac_support"] = "1"
            }
        }

        // Separate Toggle: AAudio MMAP Exclusive & Low Latency (can bypass AudioFlinger / Dolby for AAudio streams)
        if (config.aaudioMmapLowLatency) {
            props["aaudio.mmap_policy"] = "2"
            props["aaudio.mmap_exclusive_policy"] = "2"
            props["aaudio.hw_burst_min_usec"] = "4000"
            props["aaudio.mixer_bursts"] = "2"
            props["audio.sys.routing.latency"] = "0"
            if (hw.isQualcomm) {
                props["vendor.audio.adm.buffering.ms"] = "2"
            }
        }

        // Separate Toggle: Hi-Fi Direct Codec Path Props (can bypass or interfere with Dolby DAP on Qualcomm/Xiaomi/OPLUS)
        if (config.hifiDirectPathProps) {
            props["persist.audio.hifi.int_codec"] = "true"
            props["persist.vendor.audio.hifi.int_codec"] = "true"
            props["vendor.audio.feature.hifi_audio.enable"] = "true"
            props["vendor.audio.tunnel.encode"] = "false"
            props["vendor.audio.playback.dsp.pathdelay"] = "false"
        }

        if (config.bluetoothOptimization) {
            props["persist.bluetooth.disableabsvol"] = "true"
            props["persist.bluetooth.a2dp_aac.vbr_supported"] = "true"
            props["persist.bluetooth.sbc_hd_higher_bitrate"] = "1"
            if (hw.isQualcomm) {
                props["persist.vendor.qcom.bluetooth.aac_vbr_ctl.enabled"] = "true"
            }
            if (hw.hasBtstackProps) {
                props["vendor.btstack.absolute_volume"] = "false"
                props["persist.vendor.btstack.absolute_volume"] = "false"
                props["persist.vendor.btstack.absvolfeature"] = "false"
            }
        }

        // Granular Effect Bypass #1: Android Spatializer (Dolby-safe)
        if (config.effectiveDisableSpatializer) {
            props["ro.audio.spatializer_enabled"] = "false"
            props["ro.audio.spatializer_binaural_enabled"] = "false"
            props["ro.audio.spatializer_transaural_enabled"] = "false"
            props["persist.vendor.audio.spatializer.enabled"] = "false"
            if (config.isDisableAllEffects) {
                props["ro.audio.spatializer.headtracking_enabled"] = "false"
                props["persist.vendor.audio.spatializer.speaker_enabled"] = "false"
            }
        }

        // Granular Effect Bypass #2: Rival OEM DSP (Dirac / MiSound / DTS / Waves / OReality — Dolby-safe)
        if (config.effectiveDisableOemEffects) {
            props["ro.vendor.audio.sfx.dirac"] = "false"
            props["persist.vendor.audio.dirac.enable"] = "false"
            props["vendor.audio.dirac.enable"] = "false"
            props["ro.vendor.audio.sfx.harmankardon"] = "false"
            props["ro.vendor.audio.misound.bluetooth.enable"] = "false"
            props["persist.vendor.audio.misoundasc"] = "false"
            props["ro.vendor.audio.sfx.audiovisual"] = "false"
            props["ro.vendor.audio.sfx.oreality"] = "false"
            props["persist.vendor.audio.oreality.enable"] = "false"
            props["ro.vendor.audio.dts.sfx"] = "false"
            props["vendor.audio.dts.sfx"] = "false"
            props["persist.audio.dts_effects"] = "false"
            props["ro.vendor.audio.sfx.waves"] = "false"
            props["persist.vendor.audio.waves.enable"] = "false"
            props["ro.vendor.audio.sfx.holosound"] = "false"
            props["persist.vendor.audio.holosound.enable"] = "false"
        }

        // Granular Effect Bypass #3: Full Bypass of ALL Effects (explicitly disables Dolby Atmos too)
        if (config.isDisableAllEffects) {
            props["vendor.audio.hph_mbdrc.enabled"] = "false"
            props["vendor.audio.vol_based_mbdrc.enabled"] = "false"
            props["vendor.audio.feature.matrix.limiter.enable"] = "false"
            props["persist.vendor.audio.playback.mch.downsample"] = "false"
            props["vendor.audio.playback.mch.downsample"] = "false"
            props["ro.vendor.audio.dolby.dax.support"] = "false"
            props["ro.vendor.dolby.dax.version"] = "none"
            props["ro.vendor.audio.dolby.surround.enable"] = "false"
            props["ro.vendor.audio.nosupport_bt_dolby"] = "true"
            props["vendor.audio.dolby.ds2.enabled"] = "false"
            props["persist.vendor.audio.dolby.disable"] = "true"
            props["ro.dirac.acs.controller"] = "none"
            props["persist.dirac.acs.ignore"] = "true"
            props["vendor.audio.use.dts_eagle"] = "false"
            props["audio.safx.pbe.enabled"] = "false"
            props["audio.pp.asphere.enabled"] = "false"
        }

        return props
    }

    /**
     * Maps EVERY absolute system path into `extra_partitions/...` for surgical file-level
     * `mount -o bind` in `post-fs-data.sh`.
     *
     * Never places files under `$MODDIR/system/...`, so KernelSU / Magisk / APatch mounts ZERO
     * directory OverlayFS/HybridMount layers on `/system/etc`, `/system/bin`, `/vendor/etc`, or
     * `/odm/etc` — protecting `/system/etc/permissions/privapp-permissions-*.xml` (e.g. HyperOS
     * ScreenRecorder `INTERNAL_SYSTEM_WINDOW` / `STATUS_BAR`) and vendor CamX/Camera HALs.
     */
    fun normalizeOverlayPath(originalPath: String): Pair<String, Boolean> {
        val clean = originalPath.replace(Regex("/+"), "/")
        return when {
            clean.startsWith("/system/odm/") || clean.startsWith("/system/mi_ext/") ||
                clean.startsWith("/system/my_product/") || clean.startsWith("/system/vendor/") ||
                clean.startsWith("/system/product/") || clean.startsWith("/system/system_ext/") ->
                "/extra_partitions${clean.removePrefix("/system")}" to true
            clean.startsWith("/") ->
                "/extra_partitions$clean" to true
            else ->
                "/extra_partitions/$clean" to true
        }
    }
}
