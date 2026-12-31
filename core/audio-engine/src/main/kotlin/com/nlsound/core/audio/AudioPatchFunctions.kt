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

        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<reference name="DEFAULT_(SYSTEM|DEVICE_CATEGORY_EXT_MEDIA|NON_MUTABLE_EXT)_VOLUME_CURVE[^"]*""""),
            Regex("""</reference>"""),
        ) { block ->
            val maxIdx = maxCurvePointIndex(block) ?: return@transformLineRangeBlocks block
            block.replace(Regex("""<point>\s*$maxIdx\s*,\s*-[0-9]+\s*</point>"""), "<point>$maxIdx,0</point>")
        }

        out = rewriteCurveBlock(
            out,
            Regex("""<reference name="DEFAULT_(DEVICE_CATEGORY_HEADSET|NON_MUTABLE_HEADSET)_VOLUME_CURVE[^"]*""""),
            listOf(0.0 to -6400, 0.33 to -3800, 0.66 to -1800, 1.0 to 0),
        )
        out = rewriteCurveBlock(
            out,
            Regex("""<reference name="DEFAULT_(MEDIA|NON_MUTABLE)_VOLUME_CURVE[^"]*""""),
            listOf(0.0 to -6000, 0.20 to -4200, 0.60 to -1800, 1.0 to 0),
        )
        out = rewriteCurveBlock(
            out,
            Regex("""<reference name="DEFAULT_(DEVICE_CATEGORY_SPEAKER|NON_MUTABLE_SPEAKER)_VOLUME_CURVE[^"]*""""),
            listOf(0.0 to -5800, 0.20 to -4000, 0.60 to -1700, 1.0 to 0),
        )
        return out
    }

    private fun maxCurvePointIndex(block: String): Int? =
        Regex("""<point>\s*([0-9]+)\s*,\s*-?[0-9]+\s*</point>""")
            .findAll(stripXmlComments(block))
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull()

    private fun interpolateCurveMillibels(t: Double, anchors: List<Pair<Double, Int>>): Int {
        val clamped = t.coerceIn(0.0, 1.0)
        for (i in 0 until anchors.lastIndex) {
            val (t0, y0) = anchors[i]
            val (t1, y1) = anchors[i + 1]
            if (clamped <= t1) {
                val span = (t1 - t0).takeIf { it > 0.0 } ?: return y1
                val ratio = (clamped - t0) / span
                return (y0 + (y1 - y0) * ratio).toInt()
            }
        }
        return anchors.last().second
    }

    private fun rewriteCurveBlock(
        xml: String,
        refRegex: Regex,
        anchors: List<Pair<Double, Int>>,
    ): String {
        val pointRegex = Regex("""<point>\s*([0-9]+)\s*,\s*(-?[0-9]+)\s*</point>""")
        return BlockTextTransformer.transformLineRangeBlocks(
            xml,
            refRegex,
            Regex("""</reference>"""),
        ) { block ->
            val uncommented = stripXmlComments(block)
            val indices = pointRegex.findAll(uncommented).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
            if (indices.isEmpty()) return@transformLineRangeBlocks block
            val minIdx = indices.minOrNull() ?: return@transformLineRangeBlocks block
            val maxIdx = indices.maxOrNull() ?: return@transformLineRangeBlocks block
            var inComment = false
            block.lines().joinToString("\n") { line ->
                val trimmed = line.trim()
                if (inComment) {
                    if (trimmed.contains("-->")) inComment = false
                    return@joinToString line
                }
                if (trimmed.startsWith("<!--")) {
                    if (!trimmed.contains("-->")) inComment = true
                    return@joinToString line
                }
                if (maxIdx > 100) {
                    // Extended OEM scale (e.g., 0..160): keep monotonic step grid and lift top point to 0 mB.
                    line.replace(Regex("""<point>\s*$maxIdx\s*,\s*-[0-9]+\s*</point>"""), "<point>$maxIdx,0</point>")
                } else if (maxIdx > minIdx) {
                    pointRegex.replace(line) { m ->
                        val idx = m.groupValues[1].toIntOrNull() ?: return@replace m.value
                        val t = (idx - minIdx).toDouble() / (maxIdx - minIdx).toDouble()
                        val mb = when {
                            idx == minIdx -> anchors.first().second
                            idx == maxIdx -> anchors.last().second
                            else -> {
                                // Snap exact anchor points if index matches closely to avoid ±10 mB rounding drift.
                                val exact = anchors.firstOrNull { kotlin.math.abs(t - it.first) < 0.015 }
                                exact?.second ?: interpolateCurveMillibels(t, anchors)
                            }
                        }
                        "<point>$idx,$mb</point>"
                    }
                } else {
                    line
                }
            }
        }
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
        """handset|ear|rcv|receiver|voice|call|incall|hearing|tty|ultrasound|upd|camera|camcorder|video-rec|(?<!and-)haptic|vibrat|sound-trigger|vi-feedback|echo-reference|sidetone""",
        RegexOption.IGNORE_CASE,
    )
    private val FACTORY_TEST_MIXER_PATH_REGEX = Regex(
        """(?:^|[-_])(mmi|engineer|ftm|cit|diag|loopback)(?:[-_]|$)|-test$""",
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

    fun patchMixerMediaVolume(
        xml: String,
        level: Int,
        targetControlNames: Collection<String> = emptyList(),
    ): String {
        // Preserve root <mixer> RX defaults and protected (voice/earpiece/UPD/camera/haptics) paths:
        // overwriting global RX defaults breaks handset/UPD/CamX audio init on HyperOS 3+ / Android 16.
        val allowed = if (targetControlNames.isNotEmpty()) {
            targetControlNames.mapTo(HashSet()) { it.lowercase() }
        } else {
            emptySet()
        }
        val ctlAttrRegex = Regex("""(name="([^"]+)"\s+value=")[^"]*"""")
        val rxVolAttrRegex = Regex("""(name="(?:RX_?RX[0-9]+|WSA_RX[0-9]+|RX[0-9]+)(?:\s+Mix)?\s+Digital Volume" value=")[^"]*"""")
        return transformNonVoiceMixerLines(xml, skipRoot = true) { raw ->
            if (allowed.isNotEmpty()) {
                ctlAttrRegex.replace(raw) { m ->
                    if (m.groupValues[2].lowercase() in allowed) "${m.groupValues[1]}$level\"" else m.value
                }
            } else {
                rxVolAttrRegex.replace(raw) { "${it.groupValues[1]}$level\"" }
            }
        }
    }

    fun patchMixerMicVolume(
        xml: String,
        level: Int,
        targetControlNames: Collection<String> = emptyList(),
    ): String {
        // Preserve root <mixer> defaults and protected (voice/earpiece/UPD/camera/sidetone) paths.
        val allowed = if (targetControlNames.isNotEmpty()) {
            targetControlNames.mapTo(HashSet()) { it.lowercase() }
        } else {
            emptySet()
        }
        val ctlAttrRegex = Regex("""(name="([^"]+)"\s+value=")[^"]*"""")
        val micVolAttrRegex = Regex("""(name="(?:TX_)?DEC[0-9]+\s+(?:Digital\s+)?Volume"\s+value=")[^"]*"""")
        return transformNonVoiceMixerLines(xml, skipRoot = true) { raw ->
            if (allowed.isNotEmpty()) {
                ctlAttrRegex.replace(raw) { m ->
                    if (m.groupValues[2].lowercase() in allowed) "${m.groupValues[1]}$level\"" else m.value
                }
            } else {
                micVolAttrRegex.replace(raw) { "${it.groupValues[1]}$level\"" }
            }
        }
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
     * Applies [transform] only to top-level `<out-device>` XML lines, leaving all nested
     * `<usecase>...</usecase>` blocks (such as `PAL_STREAM_ULTRASOUND`, `PAL_STREAM_VOICE_CALL`,
     * `PAL_STREAM_VOIP_RX`, `PAL_STREAM_HAPTICS`) completely untouched.
     */
    private fun transformOutDeviceHeaderOnly(block: String, transform: (String) -> String): String {
        val out = mutableListOf<String>()
        var usecaseDepth = 0
        for (line in block.lines()) {
            val trimmed = line.trim()
            if (Regex("""<usecase(?:\s|>)""").containsMatchIn(trimmed) && !trimmed.contains("</usecase>")) {
                usecaseDepth++
                out.add(line)
                continue
            }
            if (usecaseDepth > 0) {
                out.add(line)
                if (trimmed.contains("</usecase>")) {
                    usecaseDepth = (usecaseDepth - 1).coerceAtLeast(0)
                }
                continue
            }
            out.add(transform(line))
        }
        return out.joinToString("\n")
    }

    /**
     * Dynamically patches PAL out-device bit depth based purely on XML nodes present in resourcemanager*.xml
     * (no hardcoded device codenames).
     * Never patches `PAL_DEVICE_NONE`, `PAL_DEVICE_OUT_PROXY`, `<upd_rx_*>`, or nested `<usecase>` blocks.
     */
    fun patchResourceManagerBitDepth(xml: String, bit: BitDepthOption): String =
        patchResourceManagerBitDepth(xml, wiredBit = bit, speakerBit = bit, usbBit = bit)

    fun patchResourceManagerBitDepth(
        xml: String,
        wiredBit: BitDepthOption,
        speakerBit: BitDepthOption,
        usbBit: BitDepthOption,
    ): String {
        return BlockTextTransformer.transformLineRangeBlocks(
            xml,
            Regex("""<out-device>"""),
            Regex("""</out-device>"""),
        ) { block ->
            val isWired = Regex("""<id>(PAL_DEVICE_OUT_WIRED_HEADSET|PAL_DEVICE_OUT_WIRED_HEADPHONE)</id>""")
                .containsMatchIn(block)
            val isUsb = Regex("""<id>(PAL_DEVICE_OUT_USB_DEVICE|PAL_DEVICE_OUT_USB_HEADSET)</id>""")
                .containsMatchIn(block)
            val isSpeakerWithBitFmt = block.contains("<id>PAL_DEVICE_OUT_SPEAKER</id>") &&
                block.contains("<supported_bit_format>")
            when {
                isWired && wiredBit != BitDepthOption.STOCK -> {
                    val bw = wiredBit.bitWidth ?: return@transformLineRangeBlocks block
                    transformOutDeviceHeaderOnly(block) { line ->
                        line.replace(Regex("""<bit_width>(16|24|32)</bit_width>"""), "<bit_width>$bw</bit_width>")
                    }
                }
                isUsb && usbBit != BitDepthOption.STOCK -> {
                    val bw = usbBit.bitWidth ?: return@transformLineRangeBlocks block
                    transformOutDeviceHeaderOnly(block) { line ->
                        line.replace(Regex("""<bit_width>(16|24|32)</bit_width>"""), "<bit_width>$bw</bit_width>")
                    }
                }
                isSpeakerWithBitFmt && speakerBit != BitDepthOption.STOCK -> {
                    val bw = speakerBit.bitWidth ?: return@transformLineRangeBlocks block
                    val fmt = speakerBit.palFormat ?: return@transformLineRangeBlocks block
                    transformOutDeviceHeaderOnly(block) { line ->
                        line
                            .replace(Regex("""<bit_width>(16|24|32)</bit_width>"""), "<bit_width>$bw</bit_width>")
                            .replace(Regex("""<supported_bit_format>[^<]*"""), "<supported_bit_format>$fmt")
                    }
                }
                else -> block
            }
        }
        // Never touch <upd_rx_handset>/<upd_rx_speaker>: those are Ultrasonic Proximity Detection (UPD) paths
        // used during phone calls; altering their bit depth causes earpiece distortion and harsh call-end tones.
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
                val isSelfClosing = Regex("""/>\s*$""").containsMatchIn(line)
                // Preserve self-closing dynamic `<mixPort name="hifi_playback" role="source" />` untouched:
                // Android dynamically populates its profiles from attached USB DAC descriptors; adding bare
                // AUDIO_OUTPUT_FLAG_DIRECT on an empty dynamic port breaks USB/AudioFlinger initialization.
                if (isSelfClosing) {
                    outLines.add(line)
                    patched = true
                    continue
                }
                var modified = line
                if (!modified.contains("AUDIO_OUTPUT_FLAG_DIRECT")) {
                    modified = when {
                        modified.contains("flags=\"") ->
                            modified.replaceFirst("flags=\"", "flags=\"AUDIO_OUTPUT_FLAG_DIRECT ")
                        else ->
                            modified.replace(Regex("""\s*>\s*$"""), """ flags="AUDIO_OUTPUT_FLAG_DIRECT">""")
                    }
                }
                outLines.add(modified)
                patched = true
            } else {
                outLines.add(line)
            }
        }

        if (!patched) return xml
        val candidate = outLines.joinToString("\n")
        return if (XmlBalanceValidator.validate(candidate).isValid) candidate else xml
    }

    fun patchAudioPolicyBitDepth(xml: String, bit: BitDepthOption, hw: DeviceHardwareProfile): String =
        patchAudioPolicyBitDepth(
            xml = xml,
            wiredBit = bit,
            speakerBit = bit,
            usbBit = bit,
            wiredMaxHz = 192000,
            speakerMaxHz = 48000,
            usbMaxHz = 192000,
            hw = hw,
        )

    /**
     * Detects the schema-mandated list delimiter for `audio_policy_configuration.xml`.
     * - Schema `version="7.0"`+ (Android 12+ V7 XSD): space (`" "`) — commas make `libaudiopolicyconfig`
     *   reject the token, leaving `samplingRates` empty and crashing `audioserver` with
     *   `AudioFlinger: Error frame size was 0`.
     * - Schema `version="1.0"` (legacy): comma (`","`).
     * - For synthetic XML fragments without `version`, infers from existing multi-value attributes.
     */
    /**
     * Detects Android 14+ AIDL Audio HAL module XML schema (`audio_module_config_*.xml`),
     * which uses `formatType="PCM"`, `pcmType="INT_*_BIT"`, and `channelLayouts="LAYOUT_*"`
     * instead of legacy `format="AUDIO_FORMAT_PCM_*"` / `channelMasks="AUDIO_CHANNEL_*"`.
     */
    fun isAidlAudioModuleConfig(xml: String): Boolean =
        xml.contains("""formatType="PCM"""") ||
            xml.contains("""pcmType="""") ||
            xml.contains("""channelLayouts="""")

    internal fun audioPolicyListDelimiter(xml: String): String {
        if (isAidlAudioModuleConfig(xml)) return " "
        val verMatch = Regex("""<audioPolicyConfiguration\b[^>]*\bversion="([0-9]+)(?:\.[0-9]+)?"""").find(xml)
        val major = verMatch?.groupValues?.get(1)?.toIntOrNull()
        if (major != null) {
            return if (major >= 7) " " else ","
        }
        val hasSpaceList = Regex("""(?:samplingRates|channelMasks|channelLayouts)="[^"]+\s+[^"]+"""").containsMatchIn(xml)
        val hasCommaList = Regex("""(?:samplingRates|channelMasks|channelLayouts)="[^"]+,[^"]+"""").containsMatchIn(xml)
        return if (hasSpaceList && !hasCommaList) " " else ","
    }

    private fun aidlDeviceRoute(openTagText: String): PcmOutputRoute? {
        val devType = Regex("""\bdeviceType="([^"]*)"""").find(openTagText)?.groupValues?.get(1).orEmpty()
        if (devType.isEmpty()) return null
        val conn = Regex("""\bconnection="([^"]*)"""").find(openTagText)?.groupValues?.get(1).orEmpty()
        val isSink = !openTagText.contains("""role="source"""")
        if (!isSink) return null
        return when {
            conn.equals("usb", ignoreCase = true) &&
                (devType == "OUT_DEVICE" || devType == "OUT_HEADSET") -> PcmOutputRoute.USB
            devType == "OUT_SPEAKER" && !conn.startsWith("bt-", ignoreCase = true) -> PcmOutputRoute.SPEAKER
            (devType == "OUT_HEADPHONE" || devType == "OUT_HEADSET") &&
                (conn.isEmpty() || conn.equals("analog", ignoreCase = true)) -> PcmOutputRoute.WIRED
            else -> null
        }
    }

    fun patchAudioPolicyBitDepth(
        xml: String,
        wiredBit: BitDepthOption,
        speakerBit: BitDepthOption,
        usbBit: BitDepthOption,
        wiredMaxHz: Int,
        speakerMaxHz: Int,
        usbMaxHz: Int,
        hw: DeviceHardwareProfile,
    ): String {
        val primaryBit = listOf(wiredBit, usbBit, speakerBit).firstOrNull { it != BitDepthOption.STOCK } ?: return xml
        val isAidl = isAidlAudioModuleConfig(xml)
        val out = if (isAidl) xml else patchHifiPlaybackPolicy(xml, primaryBit)
        val listSep = audioPolicyListDelimiter(out)

        // Always list 48000 first so AudioPolicyManager's default initial rate matches Android/HAL 48 kHz baseline.
        fun ratesForMax(maxHz: Int): String {
            val std = listOf(48000, 44100, 88200, 96000, 176400, 192000)
            return std.filter { it <= maxHz.coerceAtLeast(48000) }.joinToString(listSep)
        }

        fun profilesFor(bit: BitDepthOption, maxHz: Int): List<String> {
            val rates = ratesForMax(maxHz)
            if (isAidl) {
                return when (bit) {
                    BitDepthOption.BIT_24 -> listOf(
                        """            <profile samplingRates="$rates" channelLayouts="LAYOUT_STEREO" formatType="PCM" pcmType="INT_24_BIT" />""",
                        """            <profile samplingRates="$rates" channelLayouts="LAYOUT_STEREO" formatType="PCM" pcmType="FIXED_Q_8_24" />""",
                    )
                    BitDepthOption.BIT_32 -> listOf(
                        """            <profile samplingRates="$rates" channelLayouts="LAYOUT_STEREO" formatType="PCM" pcmType="INT_32_BIT" />""",
                    )
                    BitDepthOption.FLOAT -> listOf(
                        """            <profile samplingRates="$rates" channelLayouts="LAYOUT_STEREO" formatType="PCM" pcmType="FLOAT_32_BIT" />""",
                    )
                    else -> emptyList()
                }
            }
            return when (bit) {
                BitDepthOption.BIT_24 -> listOf(
                    """                    <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="$rates" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>""",
                    """                    <profile name="" format="AUDIO_FORMAT_PCM_8_24_BIT" samplingRates="$rates" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>""",
                )
                BitDepthOption.BIT_32, BitDepthOption.FLOAT -> {
                    val fmt = bit.apcFormat ?: return emptyList()
                    listOf(
                        """                    <profile name="" format="$fmt" samplingRates="$rates" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>""",
                    )
                }
                else -> emptyList()
            }
        }

        val targetMixPorts = listOf(
            "primary output",
            "deep_buffer",
            "direct_pcm",
            "virtual output.*",
        )
        val aidlTargetMixPorts = listOf(
            "low_latency_out",
            "deep_buffer_out",
            "direct_pcm_out",
            "mmap_no_irq_out",
        )
        val lines = out.lines()
        val result = mutableListOf<String>()
        var inComment = false
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            // Track multiline XML comments so commented-out <mixPort>/<devicePort>/<profile> are never matched
            if (inComment) {
                result.add(line)
                if (trimmed.contains("-->")) inComment = false
                i++
                continue
            }
            if (trimmed.startsWith("<!--")) {
                result.add(line)
                if (!trimmed.contains("-->")) inComment = true
                i++
                continue
            }

            val isMixOpen = Regex("""<mixPort(?:\s|$)""").containsMatchIn(line)
            val isDevOpen = !isMixOpen && Regex("""<devicePort(?:\s|$)""").containsMatchIn(line)
            if (!isMixOpen && !isDevOpen) {
                result.add(line)
                i++
                continue
            }

            // Collect full opening tag (supports multiline <mixPort ... \n flags="...">)
            var tagEndIdx = i
            val tagBuilder = StringBuilder(line)
            while (!lines[tagEndIdx].contains(">") && tagEndIdx < lines.lastIndex) {
                tagEndIdx++
                tagBuilder.append(' ').append(lines[tagEndIdx].trim())
            }
            val openTagText = tagBuilder.toString()
            val isSelfClosing = openTagText.trimEnd().endsWith("/>")
            if (isSelfClosing) {
                for (k in i..tagEndIdx) result.add(lines[k])
                i = tagEndIdx + 1
                continue
            }

            val mixName = if (isMixOpen) {
                Regex("""\bname="([^"]*)"""").find(openTagText)?.groupValues?.get(1).orEmpty()
            } else {
                ""
            }
            val mixFlags = if (isMixOpen) {
                Regex("""\bflags="([^"]*)"""").find(openTagText)?.groupValues?.get(1).orEmpty()
            } else {
                ""
            }
            val isTargetMix = isMixOpen &&
                !openTagText.contains("""role="sink"""") &&
                !EXCLUDED_POLICY_RATE_PORT_REGEX.containsMatchIn(mixName) &&
                if (isAidl) {
                    aidlTargetMixPorts.any { mixName.equals(it, ignoreCase = true) } ||
                        (mixFlags.contains("DEEP_BUFFER") || (mixFlags.contains("DIRECT") && !mixFlags.contains("COMPRESS_OFFLOAD")))
                } else {
                    targetMixPorts.any { mport ->
                        Regex("""\bname="$mport"""").containsMatchIn(openTagText)
                    }
                }

            val isPrimaryFastMix = isTargetMix && if (isAidl) {
                mixFlags.split(' ').any { it == "PRIMARY" || it == "FAST" }
            } else {
                Regex("""\bname="primary output"""").containsMatchIn(openTagText) &&
                    (openTagText.contains("AUDIO_OUTPUT_FLAG_PRIMARY") || openTagText.contains("AUDIO_OUTPUT_FLAG_FAST"))
            }

            val devRoute: PcmOutputRoute? = when {
                isTargetMix || !isDevOpen -> null
                isAidl -> aidlDeviceRoute(openTagText)
                Regex("""\btype="AUDIO_DEVICE_OUT_SPEAKER"""").containsMatchIn(openTagText) -> PcmOutputRoute.SPEAKER
                Regex("""\btype="AUDIO_DEVICE_OUT_WIRED_(HEADSET|HEADPHONE)"""").containsMatchIn(openTagText) -> PcmOutputRoute.WIRED
                Regex("""\btype="AUDIO_DEVICE_OUT_USB_(DEVICE|HEADSET)"""").containsMatchIn(openTagText) -> PcmOutputRoute.USB
                else -> null
            }

            if (isTargetMix || devRoute != null) {
                val (bit, maxHz) = when (devRoute) {
                    PcmOutputRoute.SPEAKER -> speakerBit to speakerMaxHz
                    PcmOutputRoute.WIRED -> wiredBit to wiredMaxHz
                    PcmOutputRoute.USB -> usbBit to usbMaxHz
                    null -> primaryBit to maxOf(wiredMaxHz, usbMaxHz)
                }
                val closeTag = if (isTargetMix) "</mixPort>" else "</devicePort>"
                val blockEnd = ((tagEndIdx + 1)..lines.lastIndex).firstOrNull { lines[it].contains(closeTag) }
                if (blockEnd != null) {
                    // Emit opening tag + full existing body FIRST so the stock OEM default profile ALWAYS
                    // remains profile #1 (AudioPolicyManager opens primary/deep_buffer with profile #1 at boot;
                    // prepending PCM_32_BIT before stock causes QTI PAL HAL mHalFrameSize==0 SIGABRT bootloops).
                    for (k in i until blockEnd) result.add(lines[k])

                    val skipPrimaryFast32 = isPrimaryFastMix &&
                        (bit == BitDepthOption.BIT_32 || bit == BitDepthOption.FLOAT)
                    if (!skipPrimaryFast32 && bit != BitDepthOption.STOCK) {
                        val effectiveMaxHz = if (isPrimaryFastMix) speakerMaxHz else maxHz
                        val profilesToInsert = profilesFor(bit, effectiveMaxHz)
                        if (profilesToInsert.isNotEmpty()) {
                            val checkToken = if (isAidl) {
                                when (bit) {
                                    BitDepthOption.BIT_24 -> """pcmType="INT_24_BIT""""
                                    BitDepthOption.BIT_32 -> """pcmType="INT_32_BIT""""
                                    BitDepthOption.FLOAT -> """pcmType="FLOAT_32_BIT""""
                                    else -> ""
                                }
                            } else {
                                if (bit == BitDepthOption.BIT_24) "AUDIO_FORMAT_PCM_24_BIT_PACKED" else bit.apcFormat.orEmpty()
                            }
                            val activeBlockLines = mutableListOf<String>()
                            var bComment = false
                            for (bIdx in (tagEndIdx + 1) until blockEnd) {
                                val bl = lines[bIdx]
                                val bt = bl.trim()
                                if (bComment) {
                                    if (bt.contains("-->")) bComment = false
                                    continue
                                }
                                if (bt.startsWith("<!--")) {
                                    if (!bt.contains("-->")) bComment = true
                                    continue
                                }
                                activeBlockLines.add(bl)
                            }
                            val hasExplicitPcmProfile = if (isAidl) {
                                activeBlockLines.any { it.contains("<profile") && it.contains("""formatType="PCM"""") }
                            } else {
                                activeBlockLines.any {
                                    (it.contains("<profile") || it.contains("format=")) && it.contains("AUDIO_FORMAT_PCM_")
                                }
                            }
                            val alreadyHasFormat = checkToken.isNotEmpty() && activeBlockLines.any { it.contains(checkToken) }
                            if (hasExplicitPcmProfile && !alreadyHasFormat) {
                                result.addAll(profilesToInsert)
                            }
                        }
                    }
                    result.add(lines[blockEnd])
                    i = blockEnd + 1
                    continue
                }
            }
            for (k in i..tagEndIdx) result.add(lines[k])
            i = tagEndIdx + 1
        }
        val candidate = result.joinToString("\n")
        return if (XmlBalanceValidator.validate(candidate).isValid) candidate else out
    }

    fun patchBackendConfBitDepth(xml: String, bitWidth: String): String {
        return xml.lines().joinToString("\n") { line ->
            if (line.contains("<device")) line.replace(Regex("""bits="[0-9]*""""), """bits="$bitWidth"""")
            else line
        }
    }

    fun patchBackendConfBitDepth(
        xml: String,
        wiredBit: BitDepthOption,
        speakerBit: BitDepthOption,
        usbBit: BitDepthOption,
        hw: DeviceHardwareProfile,
    ): String {
        val devNameRegex = Regex("""\bname="([^"]+)"""")
        val pcmTruth = hw.capabilities.pcmTruth
        return xml.lines().joinToString("\n") { line ->
            if (!line.contains("<device")) return@joinToString line
            val beName = devNameRegex.find(line)?.groupValues?.get(1)?.trim().orEmpty()
            if (beName.isEmpty()) return@joinToString line

            val routeEntry = pcmTruth.routes.values.firstOrNull {
                it.mappedBackendName.equals(beName, ignoreCase = true)
            }
            val probe = pcmTruth.rawProbes.firstOrNull { p ->
                p.isOk && (
                    p.pcmName.startsWith(beName, ignoreCase = true) ||
                        p.pcmName.contains(beName, ignoreCase = true)
                    )
            }
            val chosenBit = when (routeEntry?.route) {
                PcmOutputRoute.SPEAKER -> speakerBit
                PcmOutputRoute.WIRED -> wiredBit
                PcmOutputRoute.USB -> usbBit
                null -> if (probe != null) listOf(wiredBit, usbBit, speakerBit).firstOrNull { it != BitDepthOption.STOCK } else null
            } ?: return@joinToString line
            if (chosenBit == BitDepthOption.STOCK) return@joinToString line

            var targetBits = chosenBit.bitWidth?.toIntOrNull() ?: return@joinToString line
            if (probe != null && probe.bitsMax in 16..32) {
                targetBits = targetBits.coerceAtMost(probe.bitsMax)
            }
            routeEntry?.maxBitDepth?.bitWidth?.toIntOrNull()?.let { routeMax ->
                targetBits = targetBits.coerceAtMost(routeMax)
            }
            line.replace(Regex("""bits="[0-9]*""""), """bits="$targetBits"""")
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

    fun patchResourceManagerSampleRate(xml: String, rateHz: Int): String =
        patchResourceManagerSampleRate(xml, wiredHz = rateHz, speakerHz = null, usbHz = null)

    fun patchResourceManagerSampleRate(
        xml: String,
        wiredHz: Int?,
        speakerHz: Int?,
        usbHz: Int?,
    ): String {
        return BlockTextTransformer.transformLineRangeBlocks(
            xml,
            Regex("""<out-device>"""),
            Regex("""</out-device>"""),
        ) { block ->
            val targetHz = when {
                Regex("""<id>(PAL_DEVICE_OUT_WIRED_HEADSET|PAL_DEVICE_OUT_WIRED_HEADPHONE)</id>""")
                    .containsMatchIn(block) -> wiredHz
                block.contains("<id>PAL_DEVICE_OUT_SPEAKER</id>") -> speakerHz
                Regex("""<id>(PAL_DEVICE_OUT_USB_DEVICE|PAL_DEVICE_OUT_USB_HEADSET)</id>""")
                    .containsMatchIn(block) -> usbHz
                else -> null
            }
            if (targetHz == null) {
                block
            } else {
                transformOutDeviceHeaderOnly(block) { line ->
                    line.replace(
                        Regex("""<samplerate>(44100|48000|96000|192000|384000)</samplerate>"""),
                        "<samplerate>$targetHz</samplerate>",
                    )
                }
            }
        }
    }

    private val EXCLUDED_POLICY_RATE_PORT_REGEX = Regex(
        """voice|voip|incall|haptic|spatial|bt_sco|telephony|compressed_offload""",
        RegexOption.IGNORE_CASE,
    )

    fun patchAudioPolicySampleRate(xml: String, rateHz: Int): String =
        patchAudioPolicySampleRate(
            xml = xml,
            wiredHz = rateHz,
            speakerHz = null,
            usbHz = rateHz,
            mixerHz = rateHz,
        )

    fun patchAudioPolicySampleRate(
        xml: String,
        wiredHz: Int?,
        speakerHz: Int?,
        usbHz: Int?,
        mixerHz: Int?,
    ): String {
        val isAidl = isAidlAudioModuleConfig(xml)
        val docSep = audioPolicyListDelimiter(xml)
        val samplingAttrRegex = Regex("""samplingRates="([^"]*)"""")
        val formatAttrRegex = Regex("""\bformat="([^"]*)"""")
        val formatTypeAttrRegex = Regex("""\bformatType="([^"]*)"""")
        fun appendRate(line: String, hz: Int?, ensure48kBaseline: Boolean): String {
            if (!line.contains("samplingRates=\"")) return line
            val wantAppend = hz != null && hz > 48000
            if (!wantAppend && !ensure48kBaseline) return line
            val rateStr = hz?.toString()
            return samplingAttrRegex.replace(line) { m ->
                val current = m.groupValues[1]
                if (current.isBlank()) m.value
                else {
                    val tokens = current.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                    var changed = (docSep == " " && current.contains(','))
                    if (ensure48kBaseline && "48000" !in tokens) {
                        tokens.add(0, "48000")
                        changed = true
                    }
                    if (wantAppend && rateStr != null && rateStr !in tokens) {
                        tokens.add(rateStr)
                        changed = true
                    }
                    if (!changed) m.value else """samplingRates="${tokens.joinToString(docSep)}""""
                }
            }
        }

        val directMaxHz = listOfNotNull(wiredHz, usbHz).maxOrNull()
        val lines = xml.lines()
        val out = ArrayList<String>(lines.size)
        var activeBlockEndTag: String? = null
        var activeTargetHz: Int? = null
        var activeNeeds48kBaseline = false
        var inProfileTag = false
        var profileIsPcm = true
        var inComment = false
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (inComment) {
                out.add(line)
                if (trimmed.contains("-->")) inComment = false
                i++
                continue
            }
            if (trimmed.startsWith("<!--")) {
                out.add(line)
                if (!trimmed.contains("-->")) inComment = true
                i++
                continue
            }

            if (activeBlockEndTag != null) {
                if (Regex("""<profile(?:\s|$)""").containsMatchIn(line)) {
                    inProfileTag = true
                    val fmtType = formatTypeAttrRegex.find(line)?.groupValues?.get(1)
                    val fmt = formatAttrRegex.find(line)?.groupValues?.get(1)
                    profileIsPcm = when {
                        fmtType != null -> fmtType.equals("PCM", ignoreCase = true)
                        fmt != null -> fmt.startsWith("AUDIO_FORMAT_PCM_")
                        else -> true
                    }
                } else if (inProfileTag) {
                    val fmtType = formatTypeAttrRegex.find(line)?.groupValues?.get(1)
                    val fmt = formatAttrRegex.find(line)?.groupValues?.get(1)
                    if (fmtType != null) {
                        profileIsPcm = fmtType.equals("PCM", ignoreCase = true)
                    } else if (fmt != null) {
                        profileIsPcm = fmt.startsWith("AUDIO_FORMAT_PCM_")
                    }
                }
                out.add(
                    if (inProfileTag && profileIsPcm) {
                        appendRate(line, activeTargetHz, activeNeeds48kBaseline)
                    } else {
                        line
                    },
                )
                if (inProfileTag && (line.contains("/>") || line.contains("</profile>"))) {
                    inProfileTag = false
                    profileIsPcm = true
                }
                if (line.contains(activeBlockEndTag)) {
                    activeBlockEndTag = null
                    activeTargetHz = null
                    activeNeeds48kBaseline = false
                    inProfileTag = false
                    profileIsPcm = true
                }
                i++
                continue
            }

            if (Regex("""<mixPort(?:\s|$)""").containsMatchIn(line)) {
                var tagEndIdx = i
                val tagBuilder = StringBuilder(line)
                while (!lines[tagEndIdx].contains(">") && tagEndIdx < lines.lastIndex) {
                    tagEndIdx++
                    tagBuilder.append(' ').append(lines[tagEndIdx].trim())
                }
                val openTagText = tagBuilder.toString()
                val isSelfClosing = openTagText.trimEnd().endsWith("/>")
                val isSink = openTagText.contains("""role="sink"""")
                val name = Regex("""\bname="([^"]*)"""").find(openTagText)?.groupValues?.get(1).orEmpty()
                val flags = Regex("""\bflags="([^"]*)"""").find(openTagText)?.groupValues?.get(1).orEmpty()
                val excluded = isSink || EXCLUDED_POLICY_RATE_PORT_REGEX.containsMatchIn(name)
                val isPrimaryFast = if (isAidl) {
                    flags.split(' ').contains("PRIMARY")
                } else {
                    name.equals("primary output", true) &&
                        (openTagText.contains("AUDIO_OUTPUT_FLAG_PRIMARY") || openTagText.contains("AUDIO_OUTPUT_FLAG_FAST"))
                }
                val isDeepBuffer = name.equals("deep_buffer", true) ||
                    name.equals("deep_buffer_out", true) ||
                    (isAidl && flags.split(' ').contains("DEEP_BUFFER"))
                val isDirectOrRaw = name.equals("direct_pcm", true) ||
                    name.equals("direct_pcm_out", true) ||
                    name.equals("hifi_playback", true) ||
                    name.equals("raw", true) ||
                    name.equals("raw_out", true) ||
                    (isAidl && name.equals("mmap_no_irq_out", true))
                val targetHz = when {
                    excluded -> null
                    isPrimaryFast -> speakerHz
                    isDirectOrRaw -> directMaxHz
                    name.equals("primary output", true) || isDeepBuffer -> mixerHz
                    else -> null
                }
                val needs48k = !excluded && (name.equals("primary output", true) || isPrimaryFast || isDeepBuffer)
                if (!isSelfClosing) {
                    activeBlockEndTag = "</mixPort>"
                    activeTargetHz = targetHz
                    activeNeeds48kBaseline = needs48k
                    inProfileTag = false
                    profileIsPcm = true
                }
                for (k in i..tagEndIdx) out.add(lines[k])
                i = tagEndIdx + 1
                continue
            }

            if (Regex("""<devicePort(?:\s|$)""").containsMatchIn(line)) {
                var tagEndIdx = i
                val tagBuilder = StringBuilder(line)
                while (!lines[tagEndIdx].contains(">") && tagEndIdx < lines.lastIndex) {
                    tagEndIdx++
                    tagBuilder.append(' ').append(lines[tagEndIdx].trim())
                }
                val openTagText = tagBuilder.toString()
                val isSelfClosing = openTagText.trimEnd().endsWith("/>")
                val type = Regex("""\btype="([^"]*)"""").find(openTagText)?.groupValues?.get(1).orEmpty()
                val aidlRoute = if (isAidl) aidlDeviceRoute(openTagText) else null
                val targetHz = when {
                    aidlRoute == PcmOutputRoute.SPEAKER -> speakerHz
                    aidlRoute == PcmOutputRoute.WIRED -> wiredHz
                    aidlRoute == PcmOutputRoute.USB -> usbHz
                    type == "AUDIO_DEVICE_OUT_SPEAKER" -> speakerHz
                    type == "AUDIO_DEVICE_OUT_WIRED_HEADPHONE" || type == "AUDIO_DEVICE_OUT_WIRED_HEADSET" -> wiredHz
                    type == "AUDIO_DEVICE_OUT_USB_DEVICE" || type == "AUDIO_DEVICE_OUT_USB_HEADSET" -> usbHz
                    else -> null
                }
                if (!isSelfClosing) {
                    activeBlockEndTag = "</devicePort>"
                    activeTargetHz = targetHz
                    activeNeeds48kBaseline = type == "AUDIO_DEVICE_OUT_SPEAKER" || aidlRoute == PcmOutputRoute.SPEAKER
                    inProfileTag = false
                    profileIsPcm = true
                }
                for (k in i..tagEndIdx) out.add(lines[k])
                i = tagEndIdx + 1
                continue
            }

            out.add(line)
            i++
        }
        val candidate = out.joinToString("\n")
        return if (XmlBalanceValidator.validate(candidate).isValid) candidate else xml
    }

    fun patchBackendConfSampleRate(xml: String, rateHz: Int): String {
        return xml.lines().joinToString("\n") { line ->
            if (line.contains("<device")) line.replace(Regex("""rate="[0-9]*""""), """rate="$rateHz"""")
            else line
        }
    }

    /**
     * Hardware-grounded `backend_conf.xml` rate patcher:
     * - Resolves each `<device name="...">` against [PcmTruthReport] routes and `kernelPcmProbes`.
     * - Strictly clamps to hardware `rateMax` (e.g. `TDM-LPAIF-RX-SECONDARY` stays `48000`, never `384000`).
     * - Unrecognized backends without kernel proof are left untouched (fail-closed).
     */
    fun patchBackendConfSampleRate(
        xml: String,
        wiredHz: Int?,
        speakerHz: Int?,
        usbHz: Int?,
        hw: DeviceHardwareProfile,
    ): String {
        val devNameRegex = Regex("""\bname="([^"]+)"""")
        val pcmTruth = hw.capabilities.pcmTruth
        return xml.lines().joinToString("\n") { line ->
            if (!line.contains("<device")) return@joinToString line
            val beName = devNameRegex.find(line)?.groupValues?.get(1)?.trim().orEmpty()
            if (beName.isEmpty()) return@joinToString line

            val routeEntry = pcmTruth.routes.values.firstOrNull {
                it.mappedBackendName.equals(beName, ignoreCase = true)
            }
            val probe = pcmTruth.rawProbes.firstOrNull { p ->
                p.isOk && (
                    p.pcmName.startsWith(beName, ignoreCase = true) ||
                        p.pcmName.contains(beName, ignoreCase = true)
                    )
            }
            var targetHz = when (routeEntry?.route) {
                PcmOutputRoute.SPEAKER -> speakerHz
                PcmOutputRoute.WIRED -> wiredHz
                PcmOutputRoute.USB -> usbHz
                null -> if (probe != null) listOfNotNull(wiredHz, usbHz, speakerHz).maxOrNull() else null
            } ?: return@joinToString line

            if (probe != null && probe.rateMax >= 8000) {
                targetHz = targetHz.coerceAtMost(probe.rateMax)
            }
            routeEntry?.maxSampleRate?.hz?.let { routeMax ->
                targetHz = targetHz.coerceAtMost(routeMax)
            }
            line.replace(Regex("""rate="[0-9]*""""), """rate="$targetHz"""")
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
    fun patchPlatformInfoHifi(
        xml: String,
        config: TweakConfig,
        halTruth: HalBinaryTruthReport? = null,
    ): String {
        val (true32, dspBits) = resolveDspBitTarget(config)
        var out = xml
        for ((k, want) in PLATFORM_INFO_HIFI_KEYS) {
            if (halTruth != null && !halTruth.isKeyAlive(k)) continue
            out = out.replace(
                Regex("""param key="${Regex.escape(k)}" value="[^"]*""""),
                """param key="$k" value="$want"""",
            )
        }
        if (dspBits != null && true32 != null) {
            if (halTruth == null || halTruth.isKeyAlive("true_32_bit")) {
                out = out.replace(Regex("""param key="true_32_bit" value="[^"]*""""), """param key="true_32_bit" value="$true32"""")
            }
            if (halTruth == null || halTruth.isKeyAlive("dsp_bit_width")) {
                out = out.replace(Regex("""param key="dsp_bit_width" value="[^"]*""""), """param key="dsp_bit_width" value="$dspBits"""")
            }
        }
        return out
    }

    private val HIFI_FILTER_COMMENT_BLOCK_REGEX = Regex("""<!--([\s\S]*?)-->""")

    internal fun hasCommentedHifiFilterHeadphoneSection(xml: String): Boolean {
        return HIFI_FILTER_COMMENT_BLOCK_REGEX.findAll(xml).any { m ->
            val body = m.groupValues[1]
            body.contains("headphones-hifi-filter") &&
                body.contains("<usecase") &&
                body.contains("</usecase>")
        }
    }

    internal fun uncommentHifiFilterHeadphoneSections(xml: String): String {
        return HIFI_FILTER_COMMENT_BLOCK_REGEX.replace(xml) { m ->
            val body = m.groupValues[1]
            if (body.contains("headphones-hifi-filter") &&
                body.contains("<usecase") &&
                body.contains("</usecase>")
            ) {
                val firstUsecase = body.indexOf("<usecase")
                val lastClose = body.lastIndexOf("</usecase>")
                if (firstUsecase >= 0 && lastClose > firstUsecase) {
                    body.substring(firstUsecase, lastClose + "</usecase>".length)
                } else {
                    m.value
                }
            } else {
                m.value
            }
        }
    }

    /**
     * Pure PAL / SmartPA battery & power throttling bypass in resourcemanager*.xml
     * (belongs strictly to disablePalPowerThrottling).
     */
    fun patchResourceManagerPowerThrottling(
        xml: String,
        halTruth: HalBinaryTruthReport? = null,
    ): String {
        var out = xml
        for (key in PAL_THROTTLING_FALSE_KEYS) {
            if (halTruth != null && !halTruth.isKeyAlive(key)) continue
            out = out.replace(
                Regex("""param\s+key\s*=\s*"${Regex.escape(key)}"\s+value\s*=\s*"true""""),
                """param key="$key" value="false"""",
            )
        }
        if (halTruth == null || halTruth.isKeyAlive("logging_level")) {
            out = out.replace(
                Regex("""param\s+key\s*=\s*"logging_level"\s+value\s*=\s*"[0-9]+""""),
                """param key="logging_level" value="0"""",
            )
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<[^>]*(smartpa|bat|battery|vbat)[^>]*gain[^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""</[^>]*gain[^>]*>""", RegexOption.IGNORE_CASE),
        ) { block ->
            block
                .replace(Regex("""gain\s*=\s*"-[0-9.]+""""), """gain="0"""")
                .replace(Regex("""value\s*=\s*"-[0-9.]+""""), """value="0"""")
                .replace(
                    Regex("""(<bat_to_dblvl_map\b[^>]*\blevel\s*=\s*")([1-9][0-9]*)(")""", RegexOption.IGNORE_CASE),
                ) { m ->
                    "${m.groupValues[1]}0${m.groupValues[3]}"
                }
        }
        return out
    }

    /**
     * Pure HAL Hi-Fi, native_audio_mode, max_nonTunnel_sessions (only-up to 8), fractional_sr
     * (wired headphones only) & HAL-verified native offload flags in resourcemanager*.xml
     * (belongs strictly to enableHalHifiAndOffload).
     */
    fun patchResourceManagerHifiAndOffload(
        xml: String,
        config: TweakConfig,
        halTruth: HalBinaryTruthReport? = null,
    ): String {
        val (_, targetDsp) = resolveDspBitTarget(config)
        val dspBits = targetDsp ?: "32"
        val true32 = if (dspBits == "32") "true" else "false"

        var out = xml
        if (halTruth == null || halTruth.isKeyAlive("hifi_filter")) {
            out = out.replace(
                Regex("""param\s+key\s*=\s*"hifi_filter"\s+value\s*=\s*"false""""),
                """param key="hifi_filter" value="true"""",
            )
            out = uncommentHifiFilterHeadphoneSections(out)
        }
        if (halTruth == null || halTruth.isKeyAlive("native_audio_mode")) {
            out = out.replace(
                Regex("""param\s+key\s*=\s*"native_audio_mode"\s+value\s*=\s*"false""""),
                """param key="native_audio_mode" value="true"""",
            )
        }
        if (halTruth == null || halTruth.isKeyAlive("max_nonTunnel_sessions")) {
            out = out.replace(
                Regex("""(param\s+key\s*=\s*"max_nonTunnel_sessions"\s+value\s*=\s*")([0-9]+)""""),
            ) { m ->
                val cur = m.groupValues[2].toIntOrNull() ?: return@replace m.value
                if (cur < 8) """${m.groupValues[1]}8"""" else m.value
            }
        }

        // Never touch <upd_rx_handset>/<upd_rx_speaker> (Ultrasonic Proximity Detection) or PAL_DEVICE_OUT_HANDSET
        // fractional_sr: changing those breaks earpiece voice-call clock sync and call-end tones on Qualcomm PAL/CS35L41.
        if (halTruth == null || halTruth.isKeyAlive("fractional_sr")) {
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<id>PAL_DEVICE_OUT_WIRED_(HEADPHONE|HEADSET)</id>"""),
                Regex("""</out-device>"""),
            ) { block ->
                block.replace("<fractional_sr>0</fractional_sr>", "<fractional_sr>1</fractional_sr>")
            }
        }

        val allInjectEntries = listOf(
            "native_audio_44.1k_support" to "true",
            "bit_perfect_supported" to "true",
            "usb_output_direct_pcm" to "true",
            "usb_offload_burst_mode" to "true",
            "true_32_bit" to true32,
            "dsp_bit_width" to dspBits,
        )
        val injectEntries = if (halTruth != null && halTruth.isComplete) {
            allInjectEntries.filter { (key, _) -> halTruth.isKeyAlive(key) }
        } else {
            allInjectEntries
        }

        if (injectEntries.isNotEmpty() && out.contains("</config_params>")) {
            val keysPattern = injectEntries.joinToString("|") { Regex.escape(it.first) }
            val duplicateParamRegex = Regex("""param key="($keysPattern)"""")
            out = out.lines().filterNot { duplicateParamRegex.containsMatchIn(it) }.joinToString("\n")
            val injected = buildString {
                for ((k, v) in injectEntries) {
                    append("""    <param key="$k" value="$v"/>""")
                    append('\n')
                }
                append("    </config_params>")
            }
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
        val halTruth = hw.capabilities.halTruth
        if (halTruth.isComplete && !halTruth.readsAudioConfigsXml) return xml
        val pairs = listOf(
            "audio.offload.min.duration.secs" to "10",
            "audio.offload.video" to "false",
            "vendor.audio.av.streaming.offload.enable" to "true",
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
        ).distinct()
        var out = xml
        for ((k, v) in pairs) {
            if (!halTruth.isKeyAlive(k)) continue
            out = out.replace(Regex(""""${Regex.escape(k)}" value="[^"]*""""), """"$k" value="$v"""")
        }
        if (hw.hasTfa) {
            if (halTruth.isKeyAlive("ext_spkr_enabled")) {
                out = out.replace(Regex(""""ext_spkr_enabled" value="[^"]*""""), """"ext_spkr_enabled" value="true"""")
            }
            if (halTruth.isKeyAlive("ext_spkr_tfa_enabled")) {
                out = out.replace(Regex(""""ext_spkr_tfa_enabled" value="[^"]*""""), """"ext_spkr_tfa_enabled" value="true"""")
            }
        } else if (halTruth.isKeyAlive("ext_spkr_tfa_enabled")) {
            out = out.replace(Regex(""""ext_spkr_tfa_enabled" value="[^"]*""""), """"ext_spkr_tfa_enabled" value="false"""")
        }
        return out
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

    fun resolveAllowedVendorFeatures(hw: DeviceHardwareProfile?): List<String> {
        if (hw == null) return VENDOR_AUDIO_FEATURE_NAMES
        val provenRoutes = hw.capabilities.pcmTruth.routes.values.filter {
            it.confidence == PcmProofConfidence.KERNEL_BE_PROVEN ||
                it.confidence == PcmProofConfidence.USB_DESCRIPTOR_PROVEN
        }
        val maxProvenHz = provenRoutes.mapNotNull { it.maxSampleRate.hz }.maxOrNull()
        val hasDolby = hw.capabilities.halTruth.hasDolbyStack
        return VENDOR_AUDIO_FEATURE_NAMES.filter { feat ->
            when {
                feat.startsWith("support_samplerate_") -> {
                    val hz = feat.removePrefix("support_samplerate_").toIntOrNull()
                    hz == null || maxProvenHz == null || hz <= maxProvenHz
                }
                feat == "support_dolby" -> hasDolby != false
                else -> true
            }
        }
    }

    fun patchVendorDeviceFeatures(xml: String, hw: DeviceHardwareProfile? = null): String {
        var out = xml
        for (feat in resolveAllowedVendorFeatures(hw)) {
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

        // Strict kernel ALSA gate: when real controlC<N> ioctl data is available, drop any
        // target whose control does not exist, is read-only/locked/inactive, or fails ENUM/INT/BOOL bounds.
        if (hw.alsaControls.any { it.fromKernelIoctl }) {
            val alsaByName = hw.alsaControls.associateBy { it.name.lowercase() }
            val validated = LinkedHashMap<String, String>()
            for ((key, desired) in targets) {
                val ctrl = alsaByName[key.lowercase()] ?: continue
                if (!ctrl.isMutableByUserspace) continue
                when (ctrl.type) {
                    AlsaControlType.ENUM -> {
                        val exact = ctrl.enumOptions.firstOrNull { it.equals(desired, ignoreCase = true) }
                        if (exact != null) validated[key] = exact
                    }
                    AlsaControlType.INT -> {
                        val v = desired.toIntOrNull() ?: continue
                        val min = ctrl.minInt
                        val max = ctrl.maxInt
                        if ((min == null || v >= min) && (max == null || v <= max)) {
                            validated[key] = desired
                        }
                    }
                    AlsaControlType.BOOL -> {
                        if (TinymixParser.parseBool(desired) != -1) {
                            validated[key] = desired
                        }
                    }
                    else -> validated[key] = desired
                }
            }
            return validated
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

    /**
     * Quality rank for analog Hi-Fi enum controls so patching is strictly upgrade-only
     * and never downgrades an already higher mode (e.g. `HIFI -> LOHIFI`, `CLS_AB_HIFI -> CLS_H_HIFI`,
     * `CLS_H_HIFI -> CLS_H_LOHIFI` / `HD2`, `PURE_HIFI -> HIFI`).
     */
    internal fun analogHifiEnumRank(controlName: String, value: String): Int? {
        val norm = value.trim().uppercase()
        return when (controlName.trim().lowercase()) {
            "rx_hph_pwr_mode" -> when (norm) {
                "ULP" -> 1
                "LP", "LOW_POWER", "LPM" -> 2
                "NORMAL", "DEFAULT" -> 3
                "LOHIFI" -> 4
                "HIFI" -> 5
                else -> null
            }
            "rx hph mode" -> when (norm) {
                "CLS_H_INVALID" -> 0
                "CLS_H_ULP" -> 1
                "CLS_H_LP", "CLS_AB_LP" -> 2
                "CLS_H_NORMAL", "CLS_AB", "NORMAL" -> 3
                "CLS_H_LOHIFI", "CLS_AB_LOHIFI" -> 4
                "HD2" -> 5
                "CLS_H_HIFI" -> 6
                "CLS_AB_HIFI" -> 7
                else -> null
            }
            "hph interpolator mode" -> when (norm) {
                "NORMAL", "DEFAULT" -> 1
                "HIFI" -> 2
                "PURE_HIFI" -> 3
                else -> null
            }
            "hph type" -> when (norm) {
                "STD", "NORMAL" -> 1
                "HQ", "HIFI" -> 2
                else -> null
            }
            else -> null
        }
    }

    /** Returns true when [currentValue] is already equal to or higher quality than [desiredValue]. */
    fun isAnalogHifiAtOrAbove(controlName: String, currentValue: String, desiredValue: String): Boolean {
        if (currentValue.equals(desiredValue, ignoreCase = true)) return true
        val curRank = analogHifiEnumRank(controlName, currentValue) ?: return false
        val desRank = analogHifiEnumRank(controlName, desiredValue) ?: return false
        return curRank >= desRank
    }

    /** Patches ONLY Codec Hi-Fi analog power/mode & SmartPA controls on non-voice mixer paths (belongs to headphoneAnalogHifi). */
    fun patchMixerPathsAnalogHifi(xml: String, hw: DeviceHardwareProfile): String {
        val targets = resolveAnalogHifiTargets(xml, hw)
        val ctlRegex = Regex("""(name="([^"]+)"\s+value=")([^"]*)"""")
        return transformNonVoiceMixerLines(xml) { rawLine ->
            ctlRegex.replace(rawLine) { m ->
                val name = m.groupValues[2]
                val current = m.groupValues[3]
                val desired = targets[name]
                if (desired != null && !isAnalogHifiAtOrAbove(name, current, desired)) {
                    "${m.groupValues[1]}$desired\""
                } else {
                    m.value
                }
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

    fun applyTinymixToMixerPaths(
        xml: String,
        rules: List<TinymixRule>,
        allowDowngradeControls: Set<String> = emptySet(),
    ): String {
        if (rules.isEmpty()) return xml
        val valMap = LinkedHashMap<String, String>()
        for (r in rules) valMap[r.control] = r.value

        val ctlNameRegex = Regex("""<ctl\s+name=["']([^"']+)["']""")
        val valueAttrRegex = Regex("""value=["']([^"']*)["']""")
        val tfaProfileRegex = Regex("""^[ \t]*<ctl\s+name=["']TFA Profile["']""")
        val firstPathOrEndRegex = Regex("""^[ \t]*(<path[\s>]|</mixer>)""")

        fun replaceValueIfAllowed(srcLine: String, ctlName: String, targetVal: String): String {
            val curVal = valueAttrRegex.find(srcLine)?.groupValues?.get(1)
            if (curVal != null &&
                ctlName !in allowDowngradeControls &&
                isAnalogHifiAtOrAbove(ctlName, curVal, targetVal)
            ) {
                return srcLine
            }
            return valueAttrRegex.replaceFirst(srcLine, """value="$targetVal"""")
        }

        val lines = xml.lines()
        val out = mutableListOf<String>()
        val inRoot = HashSet<String>()
        var firstPathSeen = false
        var voicePathDepth = 0
        var inComment = false
        var idx = 0

        while (idx < lines.size) {
            var line = lines[idx]
            val trimmed = line.trim()

            // Skip XML comments so commented-out <ctl>/<path> tags are never edited or counted as present in root
            if (inComment) {
                out.add(line)
                if (trimmed.contains("-->")) inComment = false
                idx++
                continue
            }
            if (trimmed.startsWith("<!--")) {
                out.add(line)
                if (!trimmed.contains("-->")) inComment = true
                idx++
                continue
            }

            if (!firstPathSeen && firstPathOrEndRegex.containsMatchIn(line)) {
                firstPathSeen = true
                for ((k, v) in valMap) {
                    if (k !in inRoot && !ROOT_UNSAFE_MIXER_CTL_REGEX.matches(k)) {
                        out.add("""    <ctl name="$k" value="$v" />""")
                    }
                }
            }

            // Track protected (voice/handset/earpiece/receiver/UPD/camera/haptics) and factory/MMI/loopback <path> blocks
            val pathOpen = PATH_OPEN_REGEX.find(line)
            val isSelfClosingPath = pathOpen != null && line.contains("/>")
            if (pathOpen != null && !isSelfClosingPath) {
                val pathName = pathOpen.groupValues[1]
                if (voicePathDepth > 0 ||
                    PROTECTED_MIXER_PATH_REGEX.containsMatchIn(pathName) ||
                    FACTORY_TEST_MIXER_PATH_REGEX.containsMatchIn(pathName)
                ) {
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

            val isReceiverTfaProfile = Regex("""value=["']receiver["']""", RegexOption.IGNORE_CASE).containsMatchIn(line)
            if (firstPathSeen && tfaProfileRegex.containsMatchIn(line) && !isReceiverTfaProfile && valMap.containsKey("TFA98XX ANA Volume")) {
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
                            val subName = subMatch.groupValues[1]
                            val subVal = valMap.getValue(subName)
                            out.add(replaceValueIfAllowed(nextLine, subName, subVal))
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
                            line = replaceValueIfAllowed(line, ctlName, targetVal)
                        }
                    } else {
                        val targetVal = valMap.getValue(ctlName)
                        line = replaceValueIfAllowed(line, ctlName, targetVal)
                    }
                }
            }
            out.add(line)
            idx++
        }
        return out.joinToString("\n")
    }

    // --- USB DAC Mic Fix ---

    internal val AIDL_USB_HEADSET_MIC_TAG_REGEX = Regex(
        """<devicePort\b(?=[^>]*\bdeviceType="IN_HEADSET")(?=[^>]*\bconnection="usb")[^>]*>""",
    )

    internal val AIDL_USB_LINE_MIC_TAG_REGEX = Regex(
        """<devicePort\b(?=[^>]*\btagName="[^"]*usb[^"]*")(?=[^>]*\bdeviceType="IN_DEVICE")(?=[^>]*\bconnection="analog")[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Remaps USB headset mic input to analog line-in so Android keeps using the phone's built-in
     * microphone when a USB DAC without a mic is attached:
     * - Legacy HIDL `audio_policy_configuration.xml`: `type="AUDIO_DEVICE_IN_USB_HEADSET"` -> `type="AUDIO_DEVICE_IN_LINE"`.
     * - AIDL `audio_module_config_primary.xml`: `deviceType="IN_HEADSET"` + `connection="usb"`
     *   -> `deviceType="IN_DEVICE"` + `connection="analog"` (exact AOSP AIDL mapping of `AUDIO_DEVICE_IN_LINE`).
     */
    fun patchUsbMicFix(xml: String): String {
        val legacyPatched = xml.replace("""type="AUDIO_DEVICE_IN_USB_HEADSET"""", """type="AUDIO_DEVICE_IN_LINE"""")
        return AIDL_USB_HEADSET_MIC_TAG_REGEX.replace(legacyPatched) { match ->
            match.value
                .replace("""deviceType="IN_HEADSET"""", """deviceType="IN_DEVICE"""")
                .replace("""connection="usb"""", """connection="analog"""")
        }
    }

    // --- System Properties Synthesis ---

    fun resolveSystemProps(
        config: TweakConfig,
        hw: DeviceHardwareProfile,
        liveProps: Map<String, String> = emptyMap(),
    ): PropResolutionResult = SystemPropCatalog.resolve(config, hw, liveProps)

    fun synthesizeSystemProps(config: TweakConfig, hw: DeviceHardwareProfile): LinkedHashMap<String, String> =
        SystemPropCatalog.resolve(config, hw).propsToApply

    /**
     * Maps EVERY absolute system path into `extra_partitions/...` for surgical file-level
     * `mount -o bind` in `post-fs-data.sh`.
     *
     * Never places files under `$MODDIR/system/...`, so KernelSU / Magisk / APatch mounts ZERO
     * directory OverlayFS/HybridMount layers on `/system/etc`, `/system/bin`, `/vendor/etc`, or
     * `/odm/etc` — protecting `/system/etc/permissions/privapp-permissions-*.xml` (e.g. HyperOS
     * ScreenRecorder `INTERNAL_SYSTEM_WINDOW` / `STATUS_BAR`) and vendor CamX/Camera HALs.
     */
    private val SYSTEM_INTERNAL_DIRS = setOf(
        "etc", "bin", "xbin", "lib", "lib64", "framework", "app", "priv-app",
        "fonts", "media", "usr", "apex", "data-app",
    )

    private val STANDARD_ANDROID_PARTITIONS = setOf(
        "system", "vendor", "product", "system_ext", "odm", "oem",
    )

    /**
     * Returns true when [partition] is a standalone OEM partition outside standard Android
     * partitions (e.g. `my_product`, `my_stock`, `my_heytap`, `mi_ext`, `prism`, `optics`)
     * that is not symlinked under `/system/<partition>`.
     */
    fun isStandaloneOemPartition(partition: String, mountEnv: MountEnvironment): Boolean {
        val clean = partition.trim().trim('/')
        if (clean.isEmpty()) return false
        return clean !in STANDARD_ANDROID_PARTITIONS && clean !in mountEnv.systemSymlinkedPartitions
    }

    /**
     * Resolves an absolute Android path into a canonical partition + relative subpath pair:
     * - `/system/vendor/etc/a.xml` -> `"vendor"` to `"etc/a.xml"`
     * - `/system/etc/a.xml` -> `"system"` to `"etc/a.xml"`
     * - `/my_product/etc/a.xml` -> `"my_product"` to `"etc/a.xml"`
     */
    fun splitPartitionPath(originalPath: String): Pair<String, String> {
        val clean = originalPath.replace(Regex("/+"), "/").trimStart('/')
        if (clean.startsWith("system/")) {
            val afterSystem = clean.removePrefix("system/")
            val secondSeg = afterSystem.substringBefore('/', "")
            if (secondSeg.isNotEmpty() && secondSeg !in SYSTEM_INTERNAL_DIRS && afterSystem.contains('/')) {
                return secondSeg to afterSystem.substringAfter('/')
            }
            return "system" to afterSystem
        }
        val firstSeg = clean.substringBefore('/', "")
        val rest = clean.substringAfter('/', "")
        return firstSeg to rest
    }

    /**
     * Returns the canonical target path on the live root filesystem (collapsing `/system/<part>/...`
     * into `/<part>/...` for non-internal partitions).
     */
    fun canonicalTargetPath(originalPath: String): String {
        val (part, rest) = splitPartitionPath(originalPath)
        if (part.isEmpty()) return originalPath
        return if (rest.isEmpty()) "/$part" else "/$part/$rest"
    }

    /**
     * Legacy 1-arg overload preserved for backwards compatibility with existing callers/tests
     * (defaults to [MountStrategy.BIND_FALLBACK] -> `/extra_partitions/...`).
     */
    fun normalizeOverlayPath(originalPath: String): Pair<String, Boolean> =
        normalizeOverlayPath(originalPath, MountEnvironment(strategy = MountStrategy.BIND_FALLBACK))

    /**
     * Maps an absolute system path into a module-relative overlay path according to the active
     * 4-tier [MountEnvironment.strategy] and dynamically discovered `/system/<part>` symlinks:
     * - [MountStrategy.NOMOUNT_VFS]: `/system/<rest>` or `/system/<part>/<rest>` (isExtra = false, 0% bind mount)
     * - [MountStrategy.METAMODULE]: `/system/<rest>` or `/system/<part>/<rest>` (isExtra = false, 0% bind mount)
     * - [MountStrategy.MAGISK_NATIVE]: `/system/...` for `/system` and symlinked partitions (`/vendor`,
     *   `/product`, `/system_ext`, `/odm`, or `/vendor/odm` when symlinked); `/extra_partitions/<part>/<rest>`
     *   ONLY for standalone OEM partitions outside `/system` (`/my_product`, `/my_stock`, `/mi_ext`)
     * - [MountStrategy.BIND_FALLBACK]: `/extra_partitions/<part>/<rest>` (isExtra = true)
     */
    fun normalizeOverlayPath(
        originalPath: String,
        mountEnv: MountEnvironment,
    ): Pair<String, Boolean> {
        val (part, rest) = splitPartitionPath(originalPath)
        if (part.isEmpty()) {
            val clean = originalPath.replace(Regex("/+"), "/").trimStart('/')
            return when (mountEnv.strategy) {
                MountStrategy.NOMOUNT_VFS, MountStrategy.METAMODULE -> "/system/$clean" to false
                MountStrategy.MAGISK_NATIVE, MountStrategy.BIND_FALLBACK -> "/extra_partitions/$clean" to true
            }
        }
        val canonicalRel = if (rest.isEmpty()) part else "$part/$rest"

        return when (mountEnv.strategy) {
            MountStrategy.NOMOUNT_VFS, MountStrategy.METAMODULE -> {
                if (part == "system") {
                    "/system/$rest" to false
                } else {
                    "/system/$canonicalRel" to false
                }
            }

            MountStrategy.MAGISK_NATIVE -> {
                when {
                    part == "system" ->
                        "/system/$rest" to false
                    part in mountEnv.systemSymlinkedPartitions ->
                        "/system/$canonicalRel" to false
                    part == "odm" && mountEnv.vendorOdmSymlink && "vendor" in mountEnv.systemSymlinkedPartitions ->
                        "/system/vendor/odm/$rest" to false
                    else ->
                        "/extra_partitions/$canonicalRel" to true
                }
            }

            MountStrategy.BIND_FALLBACK ->
                "/extra_partitions/$canonicalRel" to true
        }
    }
}
