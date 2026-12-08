package com.nlsound.app.core.patcher

import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.engine.EffectsPolicyOption
import com.nlsound.app.core.engine.SampleRateOption
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.core.hardware.DeviceProfilesCatalog
import com.nlsound.app.core.hardware.TinymixRule

/**
 * Pure stateless functions implementing all 15 NLSound module steps + USB DAC mic fix +
 * tinymix-to-mixer_paths synchronization.
 * Every function transforms stock input cleanly without side effects so tests and diff
 * previews are 100% deterministic.
 */
object AudioPatchFunctions {

    val DISABLE_ALL_EFFECT_PACKAGES = listOf(
        "com.android.musicfx",
        "com.google.android.musicfx",
        "com.miui.audioeffect",
        "com.dolby.daxappui",
        "com.qualcomm.qti.audiofx",
        "com.samsung.android.dap",
    )

    // --- Step 01: Volume Curves ---

    fun patchVolumeTables(xml: String, hw: DeviceHardwareProfile): String {
        if (hw.isVolumeStepsProtected) return xml
        var out = xml
        val isOplusCurve = hw.isOplus || out.contains("<point>160,")

        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<reference name="DEFAULT_(SYSTEM|DEVICE_CATEGORY_EXT_MEDIA|NON_MUTABLE_EXT)_VOLUME_CURVE""""),
            Regex("""</reference>"""),
        ) { block ->
            block.replace(Regex("""<point>100,-[0-9]+</point>"""), "<point>100,0</point>")
        }

        if (isOplusCurve) {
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

    // --- Step 02 & 03: Mixer RX & DEC Volumes ---

    fun patchMixerMediaVolume(xml: String, level: Int): String {
        var out = xml
        for (idx in 0..2) {
            out = out
                .replace(Regex("""(name="RX$idx Digital Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
                .replace(Regex("""(name="WSA_RX$idx Digital Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
                .replace(Regex("""(name="RX_RX$idx Digital Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
                .replace(Regex("""(name="RX_RX$idx Mix Digital Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
        }
        return out
    }

    fun patchMixerMicVolume(xml: String, level: Int): String {
        return xml
            .replace(Regex("""(name="DEC[0-2] Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
            .replace(Regex("""(name="TX_DEC[0-2] Volume" value=")[^"]*"""")) { "${it.groupValues[1]}$level\"" }
    }

    // --- Step 04: Bit Depth ---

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

    fun patchResourceManagerBitDepth(xml: String, bit: BitDepthOption, hw: DeviceHardwareProfile): String {
        val bitWidth = bit.bitWidth ?: return xml
        val resFormat = bit.palFormat ?: return xml
        var out = xml

        val spkDevices = listOf("RE5C82L1", "RE5C3B", "OP5D55L1")
        if (spkDevices.any { hw.deviceCodename.startsWith(it) }) {
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<out-device>"""),
                Regex("""</out-device>"""),
            ) { block ->
                if (!block.contains("<id>PAL_DEVICE_OUT_SPEAKER</id>")) {
                    block
                } else {
                    block
                        .replace(Regex("""<bit_width>(16|24|32)</bit_width>"""), "<bit_width>$bitWidth</bit_width>")
                        .replace(
                            Regex("""<supported_bit_format>[^<]*"""),
                            "<supported_bit_format>$resFormat",
                        )
                }
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<upd_rx_(handset|speaker)>"""),
                Regex("""</upd_rx_(handset|speaker)>"""),
            ) { block ->
                block
                    .replace(Regex("""bit_width="(16|24|32)""""), """bit_width="$bitWidth"""")
                    .replace(Regex("""bit_fmt="[^"]*""""), """bit_fmt="$resFormat"""")
            }
        }

        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<out-device>"""),
            Regex("""</out-device>"""),
        ) { block ->
            if (!Regex("""<id>(PAL_DEVICE_NONE|PAL_DEVICE_OUT_PROXY|PAL_DEVICE_OUT_WIRED_HEADSET|PAL_DEVICE_OUT_WIRED_HEADPHONE)</id>""")
                    .containsMatchIn(block)
            ) {
                block
            } else {
                block.replace(Regex("""<bit_width>(16|24|32)</bit_width>"""), "<bit_width>$bitWidth</bit_width>")
            }
        }
        return out
    }

    /**
     * Safely patches hifi_playback port in audio_policy_configuration*.xml, expanding MTK's
     * self-closing <mixPort name="hifi_playback" role="source"/> atomically and rejecting
     * any malformed output.
     */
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
        var out = patchHifiPlaybackPolicy(xml, bit)

        // MTK primary/deep-buffer ports are fixed to internal HAL formats.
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
                if (!alreadyHasFormat) {
                    result.addAll(profilesToInsert)
                }
            }
        }
        return result.joinToString("\n")
    }

    fun patchBackendConfBitDepth(xml: String, bitWidth: String): String {
        return xml.lines().joinToString("\n") { line ->
            if (line.contains("<device")) {
                line.replace(Regex("""bits="[0-9]*""""), """bits="$bitWidth"""")
            } else {
                line
            }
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

    // --- Step 05: Sample Rate ---

    fun patchPlatformInfoSampleRate(xml: String, rateHz: Int): String {
        return xml.replace(
            Regex("""(app uc_type="[^"]*" mode="default" bit_width="[^"]*" id="[^"]*" max_rate=")[^"]*""""),
        ) { "${it.groupValues[1]}$rateHz\"" }
    }

    fun patchResourceManagerSampleRate(xml: String, rateHz: Int, hw: DeviceHardwareProfile): String {
        var out = xml
        val spkDevices = listOf("RE5C82L1", "RE5C3B")
        if (spkDevices.any { hw.deviceCodename.startsWith(it) } && rateHz != 44100 && rateHz != 384000) {
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<out-device>"""),
                Regex("""</out-device>"""),
            ) { block ->
                if (!block.contains("<id>PAL_DEVICE_OUT_SPEAKER</id>")) {
                    block
                } else {
                    block.replace(
                        Regex("""<samplerate>(44100|48000|96000|192000|384000)</samplerate>"""),
                        "<samplerate>$rateHz</samplerate>",
                    )
                }
            }
        }

        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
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
        return out
    }

    fun patchAudioPolicySampleRate(xml: String, rateHz: Int): String {
        if (rateHz == 44100 || rateHz == 48000) return xml
        val rateStr = rateHz.toString()
        val samplingAttrRegex = Regex("""samplingRates="([^"]*)"""")
        return xml.lines().joinToString("\n") { line ->
            if (!line.contains("<profile ")) {
                line
            } else {
                samplingAttrRegex.replace(line) { m ->
                    val current = m.groupValues[1]
                    if (current.isBlank()) {
                        m.value
                    } else {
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
            if (line.contains("<device")) {
                line.replace(Regex("""rate="[0-9]*""""), """rate="$rateHz"""")
            } else {
                line
            }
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
                } else {
                    line
                }
            }
        }
    }

    // --- Step 06: Disable Limiters & DRC ---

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

    fun patchPlatformInfoDrc(xml: String, config: TweakConfig): String {
        val (true32, dspBits) = resolveDspBitTarget(config)
        var out = xml
            .replace("""param key="native_audio_mode" value="false"""", """param key="native_audio_mode" value="true"""")
            .replace("""param key="native_audio_44.1k_support" value="false"""", """param key="native_audio_44.1k_support" value="true"""")
            .replace("""param key="hifi_filter" value="false"""", """param key="hifi_filter" value="true"""")
            .replace("""param key="bit_perfect_supported" value="false"""", """param key="bit_perfect_supported" value="true"""")
            .replace("""param key="usb_output_direct_pcm" value="false"""", """param key="usb_output_direct_pcm" value="true"""")
            .replace("""param key="usb_offload_burst_mode" value="false"""", """param key="usb_offload_burst_mode" value="true"""")
        if (dspBits != null && true32 != null) {
            out = out
                .replace(Regex("""param key="true_32_bit" value="[^"]*""""), """param key="true_32_bit" value="$true32"""")
                .replace(Regex("""param key="dsp_bit_width" value="[^"]*""""), """param key="dsp_bit_width" value="$dspBits"""")
        }
        return out
    }

    fun patchResourceManagerDrc(xml: String, config: TweakConfig, hw: DeviceHardwareProfile): String {
        val (_, targetDsp) = resolveDspBitTarget(config)
        val dspBits = targetDsp ?: "32"
        val true32 = if (dspBits == "32") "true" else "false"

        var out = xml
            .replace("""param key="lowbattery_speaker_profile_support" value="true"""", """param key="lowbattery_speaker_profile_support" value="false"""")
            .replace("""param key="speaker_battery_monitor" value="true"""", """param key="speaker_battery_monitor" value="false"""")

        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<[^>]*(smartpa|bat|battery|vbat)[^>]*gain[^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""</[^>]*gain[^>]*>""", RegexOption.IGNORE_CASE),
        ) { block ->
            block
                .replace(Regex("""gain="-[0-9.]+""""), """gain="0"""")
                .replace(Regex("""value="-[0-9.]+""""), """value="0"""")
        }

        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<upd_rx_(speaker|handset)>"""),
            Regex("""</upd_rx_(speaker|handset)>"""),
        ) { block ->
            block
                .replace("""bit_width="16"""", """bit_width="32"""")
                .replace("""bit_fmt="PAL_AUDIO_FMT_PCM_S16_LE"""", """bit_fmt="PAL_AUDIO_FMT_PCM_S32_LE"""")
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

        if (hw.deviceCodename == "ishtar" || hw.deviceCodename == "aurora") {
            out = out
                .replace("""<param key="hifi_filter" value="false"""", """<param key="hifi_filter" value="true"""")
                .replace(Regex("""param key="logging_level" value="[0-9]+""""), """param key="logging_level" value="0"""")
                .replace(Regex("""param key="max_nonTunnel_sessions" value="[0-9]+""""), """param key="max_nonTunnel_sessions" value="8"""")

            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<id>PAL_DEVICE_OUT_SPEAKER</id>"""),
                Regex("""</out-device>"""),
            ) { block ->
                block
                    .replace("<supported_bit_format>PAL_AUDIO_FMT_PCM_S24_LE</supported_bit_format>", "<supported_bit_format>PAL_AUDIO_FMT_PCM_S32_LE</supported_bit_format>")
                    .replace("<fractional_sr>0</fractional_sr>", "<fractional_sr>1</fractional_sr>")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<id>PAL_DEVICE_OUT_HANDSET</id>"""),
                Regex("""</out-device>"""),
            ) { block ->
                block.replace("<fractional_sr>0</fractional_sr>", "<fractional_sr>1</fractional_sr>")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<id>PAL_DEVICE_OUT_WIRED_HEAD(PHONE|SET)</id>"""),
                Regex("""</out-device>"""),
            ) { block ->
                block.replace(Regex("""<bit_width>[0-9]+</bit_width>"""), "<bit_width>32</bit_width>")
            }
        } else if (hw.isOplus) {
            out = out
                .replace(Regex("""param key="logging_level" value="[0-9]+""""), """param key="logging_level" value="0"""")
                .replace(Regex("""param key="max_nonTunnel_sessions" value="[0-9]+""""), """param key="max_nonTunnel_sessions" value="8"""")
                .replace(
                    Regex("""param key="(mute_speaker_enable|support_smartpa_pm|power_analysis_enable)" value="true""""),
                ) { """param key="${it.groupValues[1]}" value="false"""" }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<id>PAL_DEVICE_OUT_(SPEAKER|HANDSET)</id>"""),
                Regex("""</out-device>"""),
            ) { block ->
                block.replace("<fractional_sr>0</fractional_sr>", "<fractional_sr>1</fractional_sr>")
            }
        }

        return out
    }

    fun patchAudioPolicyDrc(xml: String): String =
        xml.replace("""speaker_drc_enabled="true"""", """speaker_drc_enabled="false"""")

    fun patchAudioConfigsDrc(xml: String, hw: DeviceHardwareProfile): String {
        val pairs = listOf(
            "audio.offload.disable" to "false",
            "audio.offload.min.duration.secs" to "10",
            "audio.offload.video" to "false",
            "vendor.audio.av.streaming.offload.enable" to "true",
            "vendor.audio.offload.track.enable" to "true",
            "vendor.audio.offload.multiple.enabled" to "true",
            "vendor.audio.offload.gapless.enabled" to "true",
            "vendor.audio.offload.passthrough" to "true",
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
            "vendor.audio.hw.aac.encoder" to "true",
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
            out,
            Regex("""<MediaCodec\s[^>]*flac"""),
            Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="sample-rate" ranges="[^"]*""""), """name="sample-rate" ranges="8000-192000"""")
                .replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="1-21000000"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<MediaCodec\s[^>]*aac\.decoder"""),
            Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="sample-rate" ranges="[^"]*""""), """name="sample-rate" ranges="7350-96000"""")
                .replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="8000-640000"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<MediaCodec\s[^>]*aac\.encoder"""),
            Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="6"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="8000-512000"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<MediaCodec\s[^>]*opus"""),
            Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
                .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="6000-510000"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<MediaCodec\s[^>]*vorbis"""),
            Regex("""</MediaCodec>"""),
        ) { b ->
            b.replace(Regex("""name="sample-rate" ranges="[^"]*""""), """name="sample-rate" ranges="8000-192000"""")
                .replace(Regex("""name="channel-count" max="[0-9]*""""), """name="channel-count" max="8"""")
        }
        out = BlockTextTransformer.transformLineRangeBlocks(
            out,
            Regex("""<MediaCodec\s[^>]*(eac3|ac4|ac3)"""),
            Regex("""</MediaCodec>"""),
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

    fun patchAurisysConfigDrc(xml: String): String {
        val rates = "8000,11025,12000,16000,22050,24000,32000,44100,48000,64000,88200,96000,128000,176400,192000,384000"
        return BlockTextTransformer.transformLineRangeBlocks(
            xml,
            Regex("""library.*name="(mtk_bessound|mtk_iir)""""),
            Regex("""/library"""),
        ) { block ->
            block
                .replace(Regex("""sample_rate="[^"]*""""), """sample_rate="$rates"""")
                .replace(Regex("""audio_format="[^"]*""""), """audio_format="AUDIO_FORMAT_PCM_32_BIT"""")
        }
    }

    fun patchAudioDeviceDrc(xml: String): String =
        xml.replace(
            Regex("""name="Audio_Speaker_class_Switch" value="[^"]*""""),
            """name="Audio_Speaker_class_Switch" value="CLASSH"""",
        )

    fun patchAudioParamOptionsDrc(xml: String): String {
        val params = listOf(
            "MTK_AURISYS_FRAMEWORK_SUPPORT" to "yes",
            "MTK_AUDIO" to "yes",
            "MTK_HIFIAUDIO_SUPPORT" to "yes",
            "MTK_BESLOUDNESS_SUPPORT" to "no",
            "MTK_BESLOUDNESS_RUN_WITH_HAL" to "no",
            "VIR_AUDIO_BLOUD_CUSTOMPARAMETER_V5" to "no",
            "MTK_AUDIO_HIERARCHICAL_PARAM_SUPPORT" to "yes",
            "SPK_PATH_NO_ANA" to "yes",
            "RCV_PATH_INT" to "yes",
            "VIR_SCENE_CUSTOMIZATION_SUPPORT" to "no",
            "MTK_A2DP_OFFLOAD_SUPPORT" to "no",
        )
        var out = xml
        for ((k, v) in params) {
            out = out.replace(Regex("""Param name="$k" value="[^"]*""""), """Param name="$k" value="$v"""")
        }
        return out
    }

    fun patchMixerPathsDrc(xml: String): String {
        val voiceLineRegex = Regex("""EAR|RCV|Handset|voice|ear|rcv|handset""")
        return xml.lines().joinToString("\n") { rawLine ->
            var line = rawLine
            if (!voiceLineRegex.containsMatchIn(line)) {
                line = line
                    .replace(Regex("""name="([^"]*COMP[^"]*|[^"]*[Cc]ompander[^"]*)" value="[^"]*"""")) { """name="${it.groupValues[1]}" value="0"""" }
                    .replace(Regex("""name="([^"]*MBDRC[^"]*|[^"]*DRC[^"]*)" value="[^"]*"""")) { """name="${it.groupValues[1]}" value="0"""" }
                    .replace(Regex("""name="([^"]*[Ss]oftclip[^"]*)" value="[^"]*"""")) { """name="${it.groupValues[1]}" value="0"""" }
            }
            line
                .replace(Regex("""name="([^"]*Noise Gate[^"]*)" value="[^"]*"""")) { """name="${it.groupValues[1]}" value="0"""" }
                .replace("""name="Boost Class-H Tracking Enable" value="0"""", """name="Boost Class-H Tracking Enable" value="1"""")
                .replace("""name="DRE DRE Switch" value="0"""", """name="DRE DRE Switch" value="1"""")
                .replace(Regex("""name="(RX INT[0-9] DEM MUX)" value="NORMAL_DSM_OUT"""")) { """name="${it.groupValues[1]}" value="CLSH_DSM_OUT"""" }
        }
    }

    // --- Step 07: Vendor Hi-Fi Features ---

    fun patchVendorDeviceFeatures(xml: String): String {
        val patterns = listOf(
            """(name="support_samplerate_(48000|96000|192000|352000|384000)"[^>]*>|\bvalue=)false""",
            """(name="support_(low|mid|high)_latency"[^>]*>|\bvalue=)false""",
            """(name="support_dolby"[^>]*>|\bvalue=)false""",
            """(name="support_lhdc_offload"[^>]*>|\bvalue=)false""",
            """(name="support_audio_share"[^>]*>|\bvalue=)false""",
            """(name="support_a2dp_latency"[^>]*>|\bvalue=)false""",
            """(name="support_24bit_record"[^>]*>|\bvalue=)false""",
            """(name="support_hd_record_param"[^>]*>|\bvalue=)false""",
            """(name="support_stereo_record"[^>]*>|\bvalue=)false""",
            """(name="support_interview_record_param"[^>]*>|\bvalue=)false""",
            """(name="support_camera_audio_focus"[^>]*>|\bvalue=)false""",
            """(name="support_earback"[^>]*>|\bvalue=)false""",
        )
        var out = xml
        for (p in patterns) {
            out = out.replace(Regex(p)) { "${it.groupValues[1]}true" }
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

    // --- Step 08: Headphone HPF 4Hz & Analog Path ---

    fun patchMixerPathsHpfAndAnalog(xml: String, hw: DeviceHardwareProfile): String {
        var out = xml
        val legacySocs = setOf("pitti", "sdm660", "msm8937", "msm8953")
        if (hw.socPlatform in legacySocs) {
            out = out
                .replace(Regex("""(name="RX[0-9] HPF cut off" value=")[^"]*"""")) { "${it.groupValues[1]}MIN_3DB_4Hz\"" }
                .replace(Regex("""name="RX HPH Mode" value="[^"]*""""), """name="RX HPH Mode" value="HD2"""")
                .replace(Regex("""name="RX HPH HD2 Mode" value="[^"]*""""), """name="RX HPH HD2 Mode" value="On"""")
        } else {
            out = out
                .replace(Regex("""(name="RX[0-9] HPF cut off" value=")[^"]*"""")) { "${it.groupValues[1]}CF_NEG_3DB_4HZ\"" }
                .replace(Regex("""name="RX_HPH_PWR_MODE" value="[^"]*""""), """name="RX_HPH_PWR_MODE" value="HIFI"""")
                .replace(Regex("""name="RX HPH Mode" value="[^"]*""""), """name="RX HPH Mode" value="CLS_H_HIFI"""")
                .replace(Regex("""name="HPH Interpolator Mode" value="[^"]*""""), """name="HPH Interpolator Mode" value="PURE_HIFI"""")
                .replace(Regex("""name="HPH Type" value="[^"]*""""), """name="HPH Type" value="HQ"""")
        }

        val tas2557Devices = listOf("whyred", "cepheus", "dipper", "equuleus", "crux", "jasmine")
        if (tas2557Devices.any { hw.deviceCodename.startsWith(it) }) {
            out = out
                .replace(Regex("""name="TAS2557 ClassD Edge" value="[^"]*""""), """name="TAS2557 ClassD Edge" value="7"""")
                .replace(Regex("""name="TAS2557 Volume" value="[^"]*""""), """name="TAS2557 Volume" value="30"""")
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
            "RX INT1 DEM MUX" to "CLSH_DSM_OUT",
            "RX INT0 DEM MUX" to "CLSH_DSM_OUT",
            "LPI Enable" to "0",
            "HDR34 MUX" to "HDR34",
            "HDR12 MUX" to "HDR12",
            "DS2 OnOff" to "0",
        )
        for ((k, v) in commonControls) {
            out = out.replace(Regex("""name="${Regex.escape(k)}" value="[^"]*""""), """name="$k" value="$v"""")
        }

        if (hw.hasTfa || Regex("""name="TFA|name="Tfa Enable""", RegexOption.IGNORE_CASE).containsMatchIn(out)) {
            out = out
                .replace(Regex("""name="Tfa Enable" value="[^"]*""""), """name="Tfa Enable" value="1"""")
                .replace(Regex("""name="TFA987X_ALGO_STATUS" value="[^"]*""""), """name="TFA987X_ALGO_STATUS" value="ENABLE"""")
                .replace(Regex("""name="TFA987X_TX_ENABLE" value="[^"]*""""), """name="TFA987X_TX_ENABLE" value="ENABLE"""")
        }
        if (hw.hasCirrus || out.contains("name=\"Cirrus SP", ignoreCase = true)) {
            out = out
                .replace(Regex("""name="Cirrus SP Load Config" value="[^"]*""""), """name="Cirrus SP Load Config" value="Load"""")
                .replace(Regex("""name="Cirrus SP Channel Swap Duration" value="[^"]*""""), """name="Cirrus SP Channel Swap Duration" value="9600"""")
        }
        if (hw.hasTas || out.contains("name=\"TAS25", ignoreCase = true)) {
            out = out
                .replace(Regex("""name="TAS25XX_SMARTPA_ENABLE" value="[^"]*""""), """name="TAS25XX_SMARTPA_ENABLE" value="ENABLE"""")
                .replace(Regex("""name="TAS25XX_ALGO_PROFILE" value="[^"]*""""), """name="TAS25XX_ALGO_PROFILE" value="MUSIC"""")
                .replace(Regex("""name="TAS256x Profile id" value="[^"]*""""), """name="TAS256x Profile id" value="1"""")
        }
        if (hw.hasAwinic || out.contains("name=\"aw882", ignoreCase = true)) {
            out = out
                .replace(Regex("""name="aw882_xx_rx_switch" value="[^"]*""""), """name="aw882_xx_rx_switch" value="Enable"""")
                .replace(Regex("""name="aw882_xx_tx_switch" value="[^"]*""""), """name="aw882_xx_tx_switch" value="Enable"""")
                .replace(Regex("""name="aw882_copp_switch" value="[^"]*""""), """name="aw882_copp_switch" value="Enable"""")
        }
        if (hw.hasMaxim || out.contains("name=\"MAX98", ignoreCase = true)) {
            out = out.replace(Regex("""name="MAX98373 DSP Enable" value="[^"]*""""), """name="MAX98373 DSP Enable" value="1"""")
        }
        if (hw.hasWsa || out.contains("name=\"WSA_RX", ignoreCase = true)) {
            out = out
                .replace(Regex("""name="WSA_Softclip0 Enable" value="[^"]*""""), """name="WSA_Softclip0 Enable" value="0"""")
                .replace(Regex("""name="WSA_Softclip1 Enable" value="[^"]*""""), """name="WSA_Softclip1 Enable" value="0"""")
        }

        val pixel67 = listOf("bluejay", "oriole", "raven", "cheetah", "panther")
        if (pixel67.any { hw.deviceCodename.startsWith(it) }) {
            out = out
                .replace(Regex("""name="AMP PCM Gain" value="[^"]*""""), """name="AMP PCM Gain" value="14"""")
                .replace(Regex("""name="Digital PCM Volume" value="[^"]*""""), """name="Digital PCM Volume" value="830"""")
                .replace(Regex("""name="Boost Peak Current Limit" value="[^"]*""""), """name="Boost Peak Current Limit" value="3.50A"""")
        }
        val pixel8 = listOf("shiba", "husky")
        if (pixel8.any { hw.deviceCodename.startsWith(it) }) {
            out = out
                .replace(Regex("""name="AMP PCM Gain" value="[^"]*""""), """name="AMP PCM Gain" value="14"""")
                .replace(Regex("""name="R AMP PCM Gain" value="[^"]*""""), """name="R AMP PCM Gain" value="14"""")
                .replace(Regex("""name="Digital PCM Volume" value="[^"]*""""), """name="Digital PCM Volume" value="830"""")
                .replace(Regex("""name="R Digital PCM Volume" value="[^"]*""""), """name="R Digital PCM Volume" value="830"""")
                .replace(Regex("""name="Boost Peak Current Limit" value="[^"]*""""), """name="Boost Peak Current Limit" value="3.50A"""")
                .replace(Regex("""name="R Boost Peak Current Limit" value="[^"]*""""), """name="R Boost Peak Current Limit" value="3.50A"""")
        }
        return out
    }

    // --- Step 11: Direct PCM ---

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
                    line.replace(
                        Regex("""(flags[ \t]+.*AUDIO_OUTPUT_FLAG_DIRECT)"""),
                    ) { "${it.groupValues[1]}|AUDIO_OUTPUT_FLAG_DIRECT_PCM" }
                } else {
                    line
                }
            }
        }
    }

    // --- Step 12: System Audio Effects ---

    fun patchDeviceFeaturesDisableDolby(xml: String): String {
        return xml
            .replace("""name="support_dolby" value=true""", """name="support_dolby" value=false""")
            .replace("""<bool name="support_dolby">true""", """<bool name="support_dolby">false""")
    }

    fun patchAudioEffectsXmlPartial(xml: String): String {
        val removeSubstrings = listOf(
            """<effect name="reverb"""",
            """<effect name="preset_reverb"""",
            """<effect name="environmental_reverb"""",
            """<effect name="loudness_enhancer"""",
            """<effect name="dynamics_processing"""",
            """<effect name="dirac"""",
            """<effect name="misound"""",
            """<effect name="sa3d"""",
            """<effect name="dts"""",
            """<effect name="waves"""",
            """<library name="dirac"""",
            """<library name="misound"""",
            """<library name="dts"""",
            """<library name="waves"""",
        )
        return xml.lines()
            .filterNot { line -> removeSubstrings.any { line.contains(it) } }
            .joinToString("\n") { line ->
                line.replace("""processing format="16bit"""", """processing format="float"""")
                    .replace("""processing format="24bit"""", """processing format="float"""")
            }
    }

    fun patchAudioEffectsXmlFull(xml: String): String {
        val essentialRegex = Regex(
            """name="(volume|volumesw|acoustic_echo_canceler|aec|noise_suppression|ns|automatic_gain_control[^"]*)""""
        )
        val out = mutableListOf<String>()
        var inPost = false
        var inProxy = false
        var skipEffect = false

        for (line in xml.lines()) {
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
                if (!line.contains("/>") && !line.contains("</effectProxy>")) {
                    inProxy = true
                }
                continue
            }
            if (inProxy) {
                if (line.contains("</effectProxy>")) inProxy = false
                continue
            }
            if (Regex("""<effect\s+""").containsMatchIn(line)) {
                val isEssential = essentialRegex.containsMatchIn(line)
                if (!isEssential) {
                    if (!line.contains("/>") && !line.contains("</effect>")) {
                        skipEffect = true
                    }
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
            conf,
            Regex("""^[ \t]*post_processing[ \t]*\{"""),
        ) {
            "post_processing {\n}"
        }
        out = BlockTextTransformer.transformBraceSections(
            out,
            Regex("""^[ \t]*[-a-zA-Z0-9_]*(reverb|equalizer|bassboost|virtualizer|downmix|loudness_enhancer|dynamics_processing|dirac|misound|dts|waves|sa3d)[-a-zA-Z0-9_]*[ \t]*\{"""),
        ) { "" }
        return out
    }

    // --- Step 13: Tinymix Profile Resolution & Mixer Paths Sync ---

    fun resolveTinymixRules(
        config: TweakConfig,
        hw: DeviceHardwareProfile,
        catalog: DeviceProfilesCatalog,
    ): List<TinymixRule> {
        val ordered = LinkedHashMap<String, String>()

        // Step 02 RX/VA_DEC runtime controls
        config.mediaVolumeGain.level?.let { vol ->
            val v = vol.toString()
            for (c in listOf(
                "RX_RX0 Digital Volume",
                "RX_RX1 Digital Volume",
                "RX_RX2 Digital Volume",
                "RX_RX0 Mix Digital Volume",
                "RX_RX1 Mix Digital Volume",
                "RX_RX2 Mix Digital Volume",
                "VA_DEC0 Volume",
                "VA_DEC1 Volume",
                "VA_DEC2 Volume",
                "VA_DEC3 Volume",
            )) {
                ordered[c] = v
            }
        }

        if (!config.hardwareTinymixTweaks) {
            return ordered.entries.map { TinymixRule(it.key, it.value) }
        }

        val vars = buildMap {
            config.mediaVolumeGain.level?.let { put("\$VOLMEDIA", it.toString()) }
            config.bitDepth.alsaFormat?.let { put("\$FORMAT", it) }
            config.bitDepth.maxAlsaFormat24?.let { put("\$MAX_FORMAT_24", it) }
            config.bitDepth.maxBitWidth24?.let { put("\$MAX_BIT_WIDTH_24", it) }
            put("\$RATE", config.sampleRate.alsaRate)
            put("\$MAX_RATE_192", config.sampleRate.maxRate192)
            put("\$MTK_RATE", config.sampleRate.mtkRate)
            config.sampleRate.hz?.let { put("\$SAMPLERATE", it.toString()) }
        }

        fun addRule(rule: TinymixRule) {
            var resolved = rule.value
            for ((k, v) in vars) {
                resolved = resolved.replace(k, v)
            }
            // Skip unresolved placeholder rules (e.g. $VOLMEDIA when VOLMEDIA is Stock)
            if (resolved.contains('$')) return
            ordered[rule.control] = resolved
        }

        val matched = catalog.profiles.firstOrNull { profile ->
            profile.prefixes.any { hw.deviceCodename.startsWith(it) }
        }

        if (matched != null) {
            matched.base.forEach(::addRule)
            if (config.bitDepth != BitDepthOption.STOCK) {
                matched.bitDepthControls.forEach(::addRule)
            }
            if (config.sampleRate != SampleRateOption.STOCK) {
                matched.sampleRateControls.forEach(::addRule)
            }
        } else if (hw.isMtk) {
            catalog.mtkFallback.base.forEach(::addRule)
            if (config.sampleRate != SampleRateOption.STOCK) {
                catalog.mtkFallback.sampleRateControls.forEach(::addRule)
            }
        } else {
            catalog.qcomFallback.base.forEach(::addRule)
            if (config.bitDepth != BitDepthOption.STOCK) {
                catalog.qcomFallback.bitDepthControls.forEach(::addRule)
                if (hw.hasWsa) {
                    catalog.chipExtras["WSA_BITDEPTH"].orEmpty().forEach(::addRule)
                }
            }
            if (config.sampleRate != SampleRateOption.STOCK) {
                catalog.qcomFallback.sampleRateControls.forEach(::addRule)
                if (hw.hasWsa) {
                    catalog.chipExtras["WSA_SAMPLERATE"].orEmpty().forEach(::addRule)
                }
            }
            if (hw.hasWcd) catalog.chipExtras["WCD"].orEmpty().forEach(::addRule)
            if (hw.hasTas) catalog.chipExtras["TAS"].orEmpty().forEach(::addRule)
            if (hw.hasAwinic) catalog.chipExtras["AWINIC"].orEmpty().forEach(::addRule)
        }

        return ordered.entries.map { TinymixRule(it.key, it.value) }
    }

    /**
     * Exact Kotlin equivalent of `apply_tinymix_to_mixer_paths()` from customize.sh lines 3505-3574.
     * - Replaces matching `<ctl name="..." value="..." />` everywhere.
     * - Inserts missing tinymix controls into root `<mixer>` just before the first `<path>` or `</mixer>`.
     * - When `TFA98XX ANA Volume` is present, ensures it is set right after `<ctl name="TFA Profile" .../>`.
     */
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
        var idx = 0

        while (idx < lines.size) {
            var line = lines[idx]

            if (!firstPathSeen && firstPathOrEndRegex.containsMatchIn(line)) {
                firstPathSeen = true
                for ((k, v) in valMap) {
                    if (k !in inRoot) {
                        out.add("""    <ctl name="$k" value="$v" />""")
                    }
                }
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
                    if (!firstPathSeen) inRoot.add(ctlName)
                    val targetVal = valMap.getValue(ctlName)
                    line = valueAttrRegex.replaceFirst(line, """value="$targetVal"""")
                }
            }
            out.add(line)
            idx++
        }

        return out.joinToString("\n")
    }

    // --- Step 14: Dolby Atmos ---

    fun patchDolbyCodecs(xml: String): String {
        return xml
            .replace(Regex("""<Limit name="channel-count" max="[0-9]*""""), """<Limit name="channel-count" max="8"""")
            .replace(Regex("""name="bitrate" ranges?="[^"]*""""), """name="bitrate" range="32000-6144000"""")
            .replace(Regex("""name="sample-rate" ranges="[^"]*""""), """name="sample-rate" ranges="32000-48000"""")
    }

    fun patchDolbyDax(xml: String, hw: DeviceHardwareProfile): String {
        var out = xml
        if (hw.deviceCodename.startsWith("ishtar") || hw.deviceCodename.startsWith("aurora")) {
            out = out
                .replace("""graphic-equalizer-enable value="false"""", """graphic-equalizer-enable value="true"""")
                .replace("""reverb-suppression-enable value="true"""", """reverb-suppression-enable value="false"""")
                .replace("""ieq-enable value="false"""", """ieq-enable value="true"""")
                .replace(Regex("""ieq-amount value="[0-9]*""""), """ieq-amount value="8"""")
                .replace("""dialog-enhancer-enable value="false"""", """dialog-enhancer-enable value="true"""")
                .replace(Regex("""dialog-enhancer-amount value="[0-9]*""""), """dialog-enhancer-amount value="4"""")

            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<endpoint_type id="headphone">"""),
                Regex("""</endpoint_type>"""),
            ) { b ->
                b.replace("""volume-leveler-enable value="true"""", """volume-leveler-enable value="false"""")
                    .replace("""volume-leveler-compressor-enable value="true"""", """volume-leveler-compressor-enable value="false"""")
                    .replace("""virtualizer-enable value="true"""", """virtualizer-enable value="false"""")
                    .replace("""surround-decoder-enable value="true"""", """surround-decoder-enable value="false"""")
                    .replace("""dialog-enhancer-enable value="true"""", """dialog-enhancer-enable value="false"""")
                    .replace(Regex("""volmax-boost value="[0-9]*""""), """volmax-boost value="0"""")
                    .replace("""bass-enhancer-enable value="false"""", """bass-enhancer-enable value="true"""")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<tuning name="headphone""""),
                Regex("""</tuning>"""),
            ) { b ->
                b.replace(Regex("""bass-enhancer-boost value="[0-9]*""""), """bass-enhancer-boost value="144"""")
                    .replace(Regex("""bass-enhancer-cutoff-frequency value="[0-9]*""""), """bass-enhancer-cutoff-frequency value="95"""")
                    .replace("""audio-optimizer-enable value="true"""", """audio-optimizer-enable value="false"""")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<endpoint_type id="speaker">"""),
                Regex("""</endpoint_type>"""),
            ) { b ->
                b.replace("""bass-enhancer-enable value="false"""", """bass-enhancer-enable value="true"""")
                    .replace("""virtual-bass-process-enable value="false"""", """virtual-bass-process-enable value="true"""")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<profile id="2" name="Music""""),
                Regex("""</profile>"""),
            ) { b ->
                b.replace(Regex("""surround-boost value="[0-9]*""""), """surround-boost value="104"""")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<tuning name="speaker_landscape""""),
                Regex("""</tuning>"""),
            ) { b ->
                b.replace(Regex("""bass-enhancer-boost value="[0-9]*""""), """bass-enhancer-boost value="192"""")
                    .replace(Regex("""bass-enhancer-cutoff-frequency value="[0-9]*""""), """bass-enhancer-cutoff-frequency value="95"""")
                    .replace(Regex("""harmonic_2="[0-9\-]*""""), """harmonic_2="0"""")
                    .replace(Regex("""harmonic_3="[0-9\-]*""""), """harmonic_3="-28"""")
                    .replace(Regex("""frequency_low="[0-9]*" frequency_high="[0-9]*""""), """frequency_low="26" frequency_high="115"""")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<tuning name="speaker_portrait""""),
                Regex("""</tuning>"""),
            ) { b ->
                b.replace(Regex("""bass-enhancer-boost value="[0-9]*""""), """bass-enhancer-boost value="176"""")
                    .replace(Regex("""bass-enhancer-cutoff-frequency value="[0-9]*""""), """bass-enhancer-cutoff-frequency value="100"""")
                    .replace(Regex("""harmonic_2="[0-9\-]*""""), """harmonic_2="0"""")
                    .replace(Regex("""harmonic_3="[0-9\-]*""""), """harmonic_3="-28"""")
                    .replace(Regex("""frequency_low="[0-9]*" frequency_high="[0-9]*""""), """frequency_low="26" frequency_high="115"""")
            }
            val geq = listOf(
                "47" to "128", "94" to "80", "141" to "32", "234" to "16", "328" to "16",
                "469" to "32", "703" to "32", "1055" to "48", "1758" to "32", "2812" to "32",
                "7125" to "32", "9000" to "48",
            )
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<preset id="0" type="geq">"""),
                Regex("""</preset>"""),
            ) { b ->
                var gb = b
                for ((f, g) in geq) {
                    gb = gb.replace(Regex("""frequency="$f" gain="[0-9\-]*""""), """frequency="$f" gain="$g"""")
                }
                gb.replace(Regex("""frequency="(14000|15000)" gain="[0-9\-]*"""")) { """frequency="${it.groupValues[1]}" gain="48"""" }
                    .replace(Regex("""frequency="(16000|18000)" gain="[0-9\-]*"""")) { """frequency="${it.groupValues[1]}" gain="64"""" }
            }
        } else {
            out = out
                .replace("""graphic-equalizer-enable value="false"""", """graphic-equalizer-enable value="true"""")
                .replace("""reverb-suppression-enable value="true"""", """reverb-suppression-enable value="false"""")
                .replace("""bass-enhancer-enable value="false"""", """bass-enhancer-enable value="true"""")
                .replace("""virtual-bass-process-enable value="false"""", """virtual-bass-process-enable value="true"""")
                .replace(Regex("""bass-enhancer-cutoff-frequency value="[0-9]*""""), """bass-enhancer-cutoff-frequency value="105"""")
                .replace(Regex("""harmonic_2="[0-9\-]*""""), """harmonic_2="-6"""")
                .replace(Regex("""harmonic_3="[0-9\-]*""""), """harmonic_3="-30"""")
                .replace(Regex("""frequency_low="[0-9]*""""), """frequency_low="40"""")
                .replace("""ieq-enable value="false"""", """ieq-enable value="true"""")
                .replace(Regex("""ieq-amount value="[0-9]*""""), """ieq-amount value="5"""")
                .replace("""dialog-enhancer-enable value="false"""", """dialog-enhancer-enable value="true"""")
                .replace(Regex("""dialog-enhancer-amount value="[0-9]*""""), """dialog-enhancer-amount value="4"""")

            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<profile id="2" name="Music""""),
                Regex("""</profile>"""),
            ) { b ->
                b.replace(Regex("""surround-boost value="[0-9]*""""), """surround-boost value="80"""")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<tuning name="speaker[^"]*""""),
                Regex("""</tuning>"""),
            ) { b ->
                b.replace(Regex("""bass-enhancer-boost value="[0-9]*""""), """bass-enhancer-boost value="112"""")
            }
            out = BlockTextTransformer.transformLineRangeBlocks(
                out,
                Regex("""<tuning name="headphone[^"]*""""),
                Regex("""</tuning>"""),
            ) { b ->
                b.replace(Regex("""bass-enhancer-boost value="[0-9]*""""), """bass-enhancer-boost value="64"""")
            }

            val bands = listOf(
                "(31|32)" to "80", "(62|64)" to "64", "125" to "16", "250" to "0", "500" to "16",
                "(1000|1024)" to "32", "(2000|2048)" to "32", "(4000|4096)" to "16", "(8000|8192)" to "32",
                "47" to "80", "94" to "64", "141" to "16", "234" to "0", "328" to "16", "469" to "16",
                "703" to "24", "1055" to "32", "1758" to "32", "2812" to "24", "4500" to "16",
                "7125" to "32", "9000" to "40", "(14000|15000)" to "48", "(16000|18000)" to "64",
            )
            for ((freqPattern, gain) in bands) {
                out = if (freqPattern.startsWith("(")) {
                    out.replace(Regex("""frequency="$freqPattern" gain="[0-9\-]*"""")) {
                        """frequency="${it.groupValues[1]}" gain="$gain""""
                    }
                } else {
                    out.replace(Regex("""frequency="$freqPattern" gain="[0-9\-]*""""), """frequency="$freqPattern" gain="$gain"""")
                }
            }
        }
        return out
    }

    // --- USB DAC Mic Fix ---

    fun patchUsbMicFix(xml: String): String =
        xml.replace("""type="AUDIO_DEVICE_IN_USB_HEADSET"""", """type="AUDIO_DEVICE_IN_LINE"""")

    // --- System Properties Synthesis ---

    fun synthesizeSystemProps(config: TweakConfig, hw: DeviceHardwareProfile): LinkedHashMap<String, String> {
        val props = LinkedHashMap<String, String>()

        // Step 01
        if (!hw.isVolumeStepsProtected) {
            config.volumeSteps.steps?.let { props["ro.config.media_vol_steps"] = it.toString() }
        }

        // Step 04
        config.bitDepth.bitWidth?.let { bw ->
            props["persist.audio.format.${bw}bit"] = "true"
            props["persist.vendor.audio.format.${bw}bit"] = "true"
        }

        // Step 08 (TAS2557 legacy)
        if (config.headphoneHpf4Hz) {
            val tas2557Devices = listOf("whyred", "cepheus", "dipper", "equuleus", "crux", "jasmine")
            if (tas2557Devices.any { hw.deviceCodename.startsWith(it) }) {
                props["ro.sound.alsa"] = "TAS2557"
            }
        }

        // Step 09
        if (config.buildPropEngineTweaks) {
            val stopband = if (config.bitDepth == BitDepthOption.BIT_16) "100" else "144"
            val cutoff = config.sampleRate.cutoffPercent
            props["ro.audio.resampler.psd.enable_at_samplerate"] = "0"
            props["ro.audio.resampler.psd.stopband"] = stopband
            props["ro.audio.resampler.psd.cutoff_percent"] = cutoff
            props["ro.audio.resampler.psd.tbwcheat"] = "0"
            props["ro.audio.flinger_standbytime_ms"] = "3000"
            props["audio.safemedia.csd.force"] = "false"
            props["audio.safemedia.bypass"] = "true"
            props["audio.sys.routing.latency"] = "0"
            props["media.stagefright.audio.cbk"] = "true"
            props["ro.aac_drc_effect_type"] = "-1"
            props["aac_drc_heavy"] = "0"
            props["aac_drc_cut"] = "0"
            props["aac_drc_boost"] = "0"
            props["aac_drc_enc_target_level"] = "0"
            props["aac_drc_reference_level"] = "-1"
            props["aaudio.mmap_policy"] = "2"
            props["aaudio.mmap_exclusive_policy"] = "2"
            props["aaudio.hw_burst_min_usec"] = "4000"
            props["aaudio.mixer_bursts"] = "2"
            props["persist.audio.hifi.int_codec"] = "true"
            props["persist.vendor.audio.hifi.int_codec"] = "true"
            props["vendor.audio.feature.hifi_audio.enable"] = "true"
            props["vendor.audio.feature.extn_formats.enable"] = "true"
            props["vendor.audio.feature.extn_flac_decoder.enable"] = "true"
            props["vendor.audio.feature.extn_resampler.enable"] = "true"
            props["vendor.qc2audio.per_frame.flac.dec.enabled"] = "true"
            props["vendor.audio.usb.disable.sidetone"] = "true"
            props["vendor.audio.tunnel.encode"] = "false"
            props["vendor.audio.playback.dsp.pathdelay"] = "false"
            props["vendor.audio.adm.buffering.ms"] = "2"

            if (hw.isMtk) {
                props["ro.vendor.mtk_hifiaudio_support"] = "1"
                props["ro.vendor.mtk_audio_alac_support"] = "1"
                props["ro.vendor.mtk_audio_ape_support"] = "1"
                props["ro.vendor.mtk_audio_flac_support"] = "1"
                props["persist.vendor.audiohal.besloudness_state"] = "0"
            }
        }

        // Step 10
        if (config.bluetoothOptimization) {
            props["persist.bluetooth.disableabsvol"] = "true"
            props["persist.bluetooth.a2dp_aac.vbr_supported"] = "true"
            props["persist.bluetooth.sbc_hd_higher_bitrate"] = "1"
            props["persist.vendor.qcom.bluetooth.aac_vbr_ctl.enabled"] = "true"
            props["vendor.btstack.absolute_volume"] = "false"
            props["persist.vendor.btstack.absolute_volume"] = "false"
            props["persist.vendor.btstack.absvolfeature"] = "false"
        }

        // Step 12
        when (config.effectsPolicy) {
            EffectsPolicyOption.PARTIAL -> {
                props["ro.audio.spatializer_enabled"] = "false"
                props["ro.audio.spatializer_binaural_enabled"] = "false"
                props["ro.audio.spatializer_transaural_enabled"] = "false"
                props["persist.vendor.audio.spatializer.enabled"] = "false"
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

            EffectsPolicyOption.DISABLE_ALL -> {
                props["vendor.audio.hph_mbdrc.enabled"] = "false"
                props["vendor.audio.vol_based_mbdrc.enabled"] = "false"
                props["vendor.audio.feature.matrix.limiter.enable"] = "false"
                props["persist.vendor.audio.playback.mch.downsample"] = "false"
                props["vendor.audio.playback.mch.downsample"] = "false"
                props["ro.audio.spatializer_enabled"] = "false"
                props["ro.audio.spatializer_binaural_enabled"] = "false"
                props["ro.audio.spatializer_transaural_enabled"] = "false"
                props["ro.audio.spatializer.headtracking_enabled"] = "false"
                props["persist.vendor.audio.spatializer.enabled"] = "false"
                props["persist.vendor.audio.spatializer.speaker_enabled"] = "false"
                props["ro.vendor.audio.dolby.dax.support"] = "false"
                props["ro.vendor.dolby.dax.version"] = "none"
                props["ro.vendor.audio.dolby.surround.enable"] = "false"
                props["ro.vendor.audio.nosupport_bt_dolby"] = "true"
                props["vendor.audio.dolby.ds2.enabled"] = "false"
                props["persist.vendor.audio.dolby.disable"] = "true"
                props["ro.vendor.audio.sfx.dirac"] = "false"
                props["persist.vendor.audio.dirac.enable"] = "false"
                props["vendor.audio.dirac.enable"] = "false"
                props["ro.dirac.acs.controller"] = "none"
                props["persist.dirac.acs.ignore"] = "true"
                props["ro.vendor.audio.sfx.harmankardon"] = "false"
                props["ro.vendor.audio.misound.bluetooth.enable"] = "false"
                props["persist.vendor.audio.misoundasc"] = "false"
                props["ro.vendor.audio.sfx.audiovisual"] = "false"
                props["ro.vendor.audio.sfx.oreality"] = "false"
                props["persist.vendor.audio.oreality.enable"] = "false"
                props["ro.vendor.audio.dts.sfx"] = "false"
                props["vendor.audio.dts.sfx"] = "false"
                props["persist.audio.dts_effects"] = "false"
                props["vendor.audio.use.dts_eagle"] = "false"
                props["ro.vendor.audio.sfx.waves"] = "false"
                props["persist.vendor.audio.waves.enable"] = "false"
                props["ro.vendor.audio.sfx.holosound"] = "false"
                props["persist.vendor.audio.holosound.enable"] = "false"
                props["audio.safx.pbe.enabled"] = "false"
                props["audio.pp.asphere.enabled"] = "false"
            }

            EffectsPolicyOption.STOCK -> Unit
        }

        // Step 14: Dolby Atmos
        if (config.dolbyAtmosTuning && config.effectsPolicy != EffectsPolicyOption.DISABLE_ALL) {
            props["ro.vendor.platform.support.dolby"] = "true"
            props["ro.vendor.audio.dolby.dax.support"] = "true"
            props["vendor.audio.dolby.control.support"] = "true"
            props["ro.vendor.audio.dolby.fade_switch"] = "true"
            props["ro.vendor.audio.dolby.profile.default"] = "2"
            props["audio.offload.pcm.24bit.enable"] = "true"
            props["vendor.audio.offload.gapless.enabled"] = "true"

            val dev = hw.deviceCodename
            when {
                dev.startsWith("ishtar") || dev.startsWith("aurora") -> {
                    props["vendor.audio.dolby.dax.version"] = "DAX3"
                    props["audio.offload.pcm.32bit.enable"] = "true"
                }

                dev.startsWith("PGEM10") || dev.contains("findx6pro") ||
                    dev.startsWith("OP595D") || dev.startsWith("OP528BL1") -> {
                    props["vendor.audio.dolby.dax.version"] = "DAX3"
                    props["audio.offload.pcm.32bit.enable"] = "true"
                    props["vendor.audio.offload.multiple.enabled"] = "true"
                    props["vendor.audio.offload.passthrough"] = "false"
                }
            }
        }

        return props
    }

    /**
     * Maps an absolute system path into the companion module relative destination path,
     * matching `normalize_path()` from customize.sh lines 82-105.
     */
    fun normalizeOverlayPath(originalPath: String): Pair<String, Boolean> {
        val clean = originalPath.replace("//", "/")
        return when {
            clean.startsWith("/system/odm/") || clean.startsWith("/system/mi_ext/") || clean.startsWith("/system/my_product/") ->
                "/extra_partitions${clean.removePrefix("/system")}" to true
            clean.startsWith("/odm/") || clean.startsWith("/mi_ext/") || clean.startsWith("/my_product/") ->
                "/extra_partitions$clean" to true
            clean.startsWith("/system/vendor/") || clean.startsWith("/system/product/") || clean.startsWith("/system/system_ext/") ->
                clean to false
            clean.startsWith("/vendor/") || clean.startsWith("/product/") || clean.startsWith("/system_ext/") ->
                "/system$clean" to false
            clean.startsWith("/system/") ->
                clean to false
            else ->
                "/system/$clean" to false
        }
    }
}
