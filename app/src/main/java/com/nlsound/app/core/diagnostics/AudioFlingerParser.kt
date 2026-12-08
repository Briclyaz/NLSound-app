package com.nlsound.app.core.diagnostics

import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.engine.EffectsPolicyOption
import com.nlsound.app.core.engine.SampleRateOption
import com.nlsound.app.core.engine.TweakConfig

/**
 * Parses raw `dumpsys media.audio_flinger` output from Android 13–16 devices into a
 * structured, human-readable [AudioFlingerReport] while preserving the exact raw text.
 */
object AudioFlingerParser {

    fun parse(rawDump: String): AudioFlingerReport {
        val trimmed = rawDump.trim()
        if (trimmed.isEmpty()) {
            return AudioFlingerReport(rawDump = "", isAvailable = false)
        }

        val lines = trimmed.lines()
        val threads = mutableListOf<AudioFlingerThreadInfo>()
        val effects = mutableListOf<AudioFlingerEffectInfo>()

        // Split dump by Output thread headers
        val threadHeaderRegex = Regex(
            """^\s*Output thread\s+(0x[0-9a-fA-F]+),\s*name\s+([^,]+),\s*tid\s+(\d+),\s*type\s+\d+\s*\(([^)]+)\)""",
            RegexOption.IGNORE_CASE,
        )

        val threadStartIndices = mutableListOf<Int>()
        for (i in lines.indices) {
            if (threadHeaderRegex.containsMatchIn(lines[i])) {
                threadStartIndices += i
            }
        }

        for (idx in threadStartIndices.indices) {
            val start = threadStartIndices[idx]
            val end = if (idx + 1 < threadStartIndices.size) {
                threadStartIndices[idx + 1]
            } else {
                findSectionEnd(lines, start + 1)
            }
            val block = lines.subList(start, end)
            val parsedThread = parseThreadBlock(block, threadHeaderRegex)
            if (parsedThread != null) {
                threads += parsedThread
                effects += parsedThread.effects
            }
        }

        // Also scan top-level / global Effect Chains if any weren't inside Output threads
        val seenKeys = effects.mapTo(HashSet()) { effectDedupKey(it) }
        val globalEffects = parseEffectsInLines(lines)
        for (ef in globalEffects) {
            val k = effectDedupKey(ef)
            if (k !in seenKeys) {
                effects += ef
                seenKeys += k
            }
        }

        // Choose the most relevant thread for top-level verdict:
        // 1. Active non-standby DIRECT / OFFLOAD / MMAP thread
        // 2. Active non-standby MIXER thread
        // 3. Primary MIXER / first available output thread
        val primary = threads
            .filter { it.threadType != OutputThreadType.SPATIALIZER && it.threadType != OutputThreadType.DUPLICATING }
            .sortedWith(
                compareByDescending<AudioFlingerThreadInfo> { it.isActive }
                    .thenByDescending { it.tracks.any { t -> t.isActive } }
                    .thenByDescending {
                        it.threadType in setOf(
                            OutputThreadType.DIRECT,
                            OutputThreadType.OFFLOAD,
                            OutputThreadType.MMAP,
                        )
                    }
                    .thenByDescending { it.halSampleRateHz != null }
            )
            .firstOrNull()
            ?: threads.firstOrNull()

        val activeEffects = effects.filter { it.isEnabled }
        val coloringEffects = activeEffects.filter { it.category != EffectCategory.VOLUME && it.category != EffectCategory.VOICE_CALL }

        val activeTrack = primary?.tracks?.firstOrNull { it.isActive }
        val trackRate = activeTrack?.sampleRateHz
        val halRate = primary?.halSampleRateHz
        val isResampling = trackRate != null && halRate != null && trackRate != halRate

        return AudioFlingerReport(
            rawDump = trimmed,
            isAvailable = true,
            threads = threads,
            effects = effects,
            primaryThread = primary,
            isPlaybackActive = threads.any { it.isActive || it.tracks.any { t -> t.isActive } },
            isResampling = isResampling,
            resampledFromHz = if (isResampling) trackRate else null,
            resampledToHz = if (isResampling) halRate else null,
            coloringEffects = coloringEffects,
        )
    }

    private fun effectDedupKey(ef: AudioFlingerEffectInfo): String {
        val normUuid = ef.uuid.trim().lowercase()
        return if (normUuid.isNotEmpty()) {
            "${ef.friendlyName.lowercase()}|$normUuid"
        } else {
            "${ef.friendlyName.lowercase()}|${ef.rawName.lowercase()}"
        }
    }

    private fun findSectionEnd(lines: List<String>, fromIndex: Int): Int {
        for (i in fromIndex until lines.size) {
            val l = lines[i]
            if (l.startsWith("Input thread ") ||
                l.startsWith("Global session refs:") ||
                l.startsWith("Hardware status:") ||
                l.startsWith("Notification Clients:") ||
                l.startsWith("Audio patch")
            ) {
                return i
            }
        }
        return lines.size
    }

    private fun parseThreadBlock(
        block: List<String>,
        headerRegex: Regex,
    ): AudioFlingerThreadInfo? {
        val m = headerRegex.find(block.firstOrNull() ?: return null) ?: return null
        val name = m.groupValues[2].trim()
        val rawType = m.groupValues[4].trim().uppercase()

        val threadType = when {
            rawType.contains("DIRECT") -> OutputThreadType.DIRECT
            rawType.contains("OFFLOAD") -> OutputThreadType.OFFLOAD
            rawType.contains("MMAP") -> OutputThreadType.MMAP
            rawType.contains("SPATIALIZER") -> OutputThreadType.SPATIALIZER
            rawType.contains("DUPLICATING") -> OutputThreadType.DUPLICATING
            rawType.contains("MIXER") -> OutputThreadType.MIXER
            else -> OutputThreadType.UNKNOWN
        }

        val joined = block.joinToString("\n")

        val standby = Regex("""Standby:\s*(yes|no|true|false)""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.lowercase()
        val isStandby = standby == "yes" || standby == "true"

        val sampleRateHz = Regex("""(?:^|\n)\s*Sample rate:\s*([0-9]+)\s*(?:Hz)?""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.toIntOrNull()

        val halFormatRaw = Regex("""(?:HAL format|Stream format|Format):\s*([^\n]+)""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.trim().orEmpty()

        val (bitDepthBits, bitDepthLabel) = parseBitDepth(halFormatRaw)

        val channelCount = Regex("""HAL channel count:\s*([0-9]+)""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("""Channel count:\s*([0-9]+)""", RegexOption.IGNORE_CASE)
                .find(joined)?.groupValues?.get(1)?.toIntOrNull()
            ?: parseChannelsFromMask(joined)

        val latencyMs = Regex("""Latency\s*\(ms\):\s*([0-9]+)""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("""HAL latency\s*\(ms\):\s*([0-9]+)""", RegexOption.IGNORE_CASE)
                .find(joined)?.groupValues?.get(1)?.toIntOrNull()

        val rawDevice = Regex("""Output device:\s*([^\n]+)""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.trim()
            ?: Regex("""Devices?:\s*([^\n]+)""", RegexOption.IGNORE_CASE)
                .find(joined)?.groupValues?.get(1)?.trim().orEmpty()

        val outputDevice = classifyDevice(rawDevice)
        val fastMixerActive = joined.contains("FastMixer", ignoreCase = true) &&
            !joined.contains("FastMixer: none", ignoreCase = true)

        val tracks = parseTracksInThread(block)
        val effects = parseEffectsInLines(block)

        val active = !isStandby || tracks.any { it.isActive }

        return AudioFlingerThreadInfo(
            name = name,
            threadType = threadType,
            rawType = rawType,
            isActive = active,
            outputDevice = outputDevice,
            rawDeviceLabel = rawDevice,
            halSampleRateHz = sampleRateHz,
            halFormatRaw = halFormatRaw,
            halBitDepthBits = bitDepthBits,
            halFormatLabel = bitDepthLabel,
            channelCount = channelCount,
            latencyMs = latencyMs,
            fastMixerActive = fastMixerActive,
            tracks = tracks,
            effects = effects,
        )
    }

    private fun parseTracksInThread(block: List<String>): List<AudioFlingerTrackInfo> {
        val tracks = mutableListOf<AudioFlingerTrackInfo>()
        var inTracksSection = false
        for (line in block) {
            val t = line.trim()
            if (t.startsWith("Tracks of which", ignoreCase = true) || t.startsWith("Id Active Client", ignoreCase = true)) {
                inTracksSection = true
                continue
            }
            if (inTracksSection) {
                if (t.isEmpty() || t.startsWith("Effect Chains", ignoreCase = true) || t.startsWith("Local log", ignoreCase = true)) {
                    inTracksSection = false
                    continue
                }
                if (t.startsWith("Id ") || t.startsWith("Name ") || t.startsWith("---")) continue

                // Typical Android 13-16 track row:
                // 42 yes 12345 00000001 00000003 48000 ... or contains "yes"/"no" + sample rate 44100/48000/96000/192000
                val activeToken = Regex("""\b(yes|no)\b""", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)
                val rateMatch = Regex("""\b(8000|16000|22050|24000|32000|44100|48000|88200|96000|176400|192000|352800|384000)\b""")
                    .find(t)?.groupValues?.get(1)?.toIntOrNull()
                if (activeToken != null || rateMatch != null) {
                    val isAct = activeToken.equals("yes", ignoreCase = true)
                    val formatMatch = Regex("""0x[0-9a-fA-F]+|PCM_[0-9A-Z_]+|FLOAT""", RegexOption.IGNORE_CASE)
                        .find(t)?.value.orEmpty()
                    val (_, fmtLabel) = parseBitDepth(formatMatch)
                    tracks += AudioFlingerTrackInfo(
                        isActive = isAct,
                        sampleRateHz = rateMatch,
                        formatLabel = fmtLabel,
                        rawLine = t,
                    )
                }
            }
        }
        return tracks
    }

    private fun parseEffectsInLines(lines: List<String>): List<AudioFlingerEffectInfo> {
        val result = mutableListOf<AudioFlingerEffectInfo>()
        val seen = HashSet<String>()

        val nameRegex = Regex(
            """name\s*[:=]\s*["']?([^,"'()\n]+?)(?=\s+[a-zA-Z_]+\s*[:=]|[,"'()\n]|$)""",
            RegexOption.IGNORE_CASE,
        )
        val uuidRegex = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line.isEmpty() || line.contains("0 effects", ignoreCase = true)) continue

            val looksLikeEffect = (line.contains("Effect ", ignoreCase = true) && !line.startsWith("Effect Chains", ignoreCase = true)) ||
                line.contains("uuid", ignoreCase = true) ||
                uuidRegex.containsMatchIn(line)

            if (!looksLikeEffect) continue

            // Collect only continuation lines belonging to this effect (stop at blank line, next Effect, or next thread)
            val sliceLines = mutableListOf(line)
            for (j in (i + 1) until minOf(i + 4, lines.size)) {
                val next = lines[j].trim()
                if (next.isEmpty() ||
                    next.startsWith("Effect ", ignoreCase = true) ||
                    next.startsWith("Output thread", ignoreCase = true) ||
                    next.startsWith("Input thread", ignoreCase = true)
                ) {
                    break
                }
                sliceLines += next
            }
            val contextSlice = sliceLines.joinToString(" ")

            val name = nameRegex.find(line)?.groupValues?.get(1)?.trim()
                ?: nameRegex.find(contextSlice)?.groupValues?.get(1)?.trim()
                ?: extractKnownEffectToken(contextSlice)
                ?: continue

            if (name.length < 2 || name.equals("none", ignoreCase = true)) continue

            val uuid = uuidRegex.find(contextSlice)?.value.orEmpty()
            val isEnabled = when {
                contextSlice.contains("DISABLED", ignoreCase = true) -> false
                contextSlice.contains("BYPASSED", ignoreCase = true) -> false
                contextSlice.contains("SUSPENDED", ignoreCase = true) -> false
                contextSlice.contains("ENABLED", ignoreCase = true) -> true
                contextSlice.contains("ACTIVE", ignoreCase = true) -> true
                contextSlice.contains("state=1", ignoreCase = true) -> true
                else -> !contextSlice.contains("off", ignoreCase = true)
            }

            val (friendly, category) = classifyEffect(name)
            val info = AudioFlingerEffectInfo(
                rawName = name,
                friendlyName = friendly,
                category = category,
                isEnabled = isEnabled,
                uuid = uuid,
            )
            val dedupKey = effectDedupKey(info)
            if (dedupKey in seen) continue
            seen += dedupKey
            result += info
        }
        return result
    }

    private fun extractKnownEffectToken(text: String): String? {
        val known = listOf(
            "Dolby Atmos", "Dolby", "Dirac", "MiSound", "DTS", "Waves", "OPlus",
            "DynamicsProcessing", "Spatializer", "Virtualizer", "Equalizer",
            "Loudness Enhancer", "Bass Boost", "BassBoost", "Reverb",
            "Downmix", "Volume", "Acoustic Echo Canceler", "Noise Suppression",
            "Automatic Gain Control", "Viper4Android", "JamesDSP",
        )
        return known.firstOrNull { text.contains(it, ignoreCase = true) }
    }

    private fun classifyEffect(rawName: String): Pair<String, EffectCategory> {
        val low = rawName.lowercase()
        return when {
            low.contains("dolby") || low.contains("dax") || low.contains("dap") ->
                "Dolby Atmos" to EffectCategory.VENDOR_DSP
            low.contains("dirac") -> "Dirac Audio" to EffectCategory.VENDOR_DSP
            low.contains("misound") -> "Xiaomi MiSound" to EffectCategory.VENDOR_DSP
            low.contains("dts") -> "DTS Sound" to EffectCategory.VENDOR_DSP
            low.contains("waves") || low.contains("maxx") -> "Waves MaxxAudio" to EffectCategory.VENDOR_DSP
            low.contains("oplus") || low.contains("oreality") -> "OPLUS Audio DSP" to EffectCategory.VENDOR_DSP
            low.contains("viper") -> "ViPER4Android" to EffectCategory.EQ_ENHANCER
            low.contains("jamesdsp") -> "JamesDSP" to EffectCategory.EQ_ENHANCER
            low.contains("dynamics") || low.contains("drc") || low.contains("limiter") || low.contains("loudness") ->
                "Компрессор / DRC ($rawName)" to EffectCategory.DRC_LIMITER
            low.contains("spatial") || low.contains("virtual") || low.contains("reverb") ->
                "Пространственный звук ($rawName)" to EffectCategory.SPATIAL_VIRTUALIZER
            low.contains("equalizer") || low.contains("bass") ->
                "Эквалайзер ($rawName)" to EffectCategory.EQ_ENHANCER
            low.contains("volume") || low.contains("downmix") ->
                rawName to EffectCategory.VOLUME
            low.contains("echo") || low.contains("noise") || low.contains("agc") || low.contains("gain control") ->
                rawName to EffectCategory.VOICE_CALL
            else -> rawName to EffectCategory.OTHER
        }
    }

    internal fun parseBitDepth(raw: String): Pair<Int?, String> {
        val low = raw.lowercase()
        return when {
            low.contains("float") || low.contains("0x5") -> 32 to "32-bit Float"
            low.contains("pcm32") || low.contains("pcm_32") || low.contains("s32") || low.contains("0x3") -> 32 to "32 bit"
            low.contains("8_24") || low.contains("pcm24") || low.contains("pcm_24") || low.contains("s24") ||
                low.contains("0x4") || low.contains("0x6") -> 24 to "24 bit"
            low.contains("pcm16") || low.contains("pcm_16") || low.contains("s16") || low.contains("0x1") -> 16 to "16 bit"
            raw.isBlank() -> null to "—"
            else -> null to raw.take(28)
        }
    }

    private fun parseChannelsFromMask(joined: String): Int? {
        val maskLine = Regex("""Channel mask:\s*([^\n]+)""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.lowercase() ?: return null
        return when {
            maskLine.contains("5point1") || maskLine.contains("0x3f") -> 6
            maskLine.contains("quad") || maskLine.contains("0xf") -> 4
            maskLine.contains("stereo") || maskLine.contains("0x3") -> 2
            maskLine.contains("mono") || maskLine.contains("0x1") -> 1
            else -> null
        }
    }

    private fun classifyDevice(raw: String): AudioOutputDeviceType {
        val low = raw.lowercase()
        return when {
            low.contains("usb") -> AudioOutputDeviceType.USB_DAC
            low.contains("a2dp") -> AudioOutputDeviceType.BLUETOOTH_A2DP
            low.contains("ble") || low.contains("bt") || low.contains("bluetooth") -> AudioOutputDeviceType.BLUETOOTH_BLE
            low.contains("wired_headphone") || low.contains("wired_headset") || low.contains("line") ->
                AudioOutputDeviceType.WIRED_HEADPHONE
            low.contains("hdmi") || low.contains("aux_digital") -> AudioOutputDeviceType.HDMI
            low.contains("earpiece") -> AudioOutputDeviceType.EARPIECE
            low.contains("speaker") -> AudioOutputDeviceType.SPEAKER
            else -> AudioOutputDeviceType.OTHER
        }
    }

    /**
     * Evaluates how well the live AudioFlinger state aligns with the user's applied [TweakConfig].
     */
    fun evaluateAlignment(
        report: AudioFlingerReport,
        config: TweakConfig,
    ): List<ConfigAlignmentCheck> {
        if (!report.isAvailable) return emptyList()
        val checks = mutableListOf<ConfigAlignmentCheck>()
        val primary = report.primaryThread

        // 1. Sample rate check
        val targetHz = config.sampleRate.hz
        if (targetHz != null && primary?.halSampleRateHz != null) {
            val matched = primary.halSampleRateHz >= targetHz
            checks += ConfigAlignmentCheck(
                kind = AlignmentCheckKind.SAMPLE_RATE,
                expected = formatHz(targetHz),
                actual = formatHz(primary.halSampleRateHz),
                matched = matched,
            )
        }

        // 2. Bit depth check
        if (config.bitDepth != BitDepthOption.STOCK && primary?.halBitDepthBits != null) {
            val targetBits = when (config.bitDepth) {
                BitDepthOption.BIT_16 -> 16
                BitDepthOption.BIT_24 -> 24
                BitDepthOption.BIT_32, BitDepthOption.FLOAT -> 32
                BitDepthOption.STOCK -> null
            }
            if (targetBits != null) {
                val expectedLabel = when (config.bitDepth) {
                    BitDepthOption.BIT_16 -> "16 bit"
                    BitDepthOption.BIT_24 -> "24 bit"
                    BitDepthOption.BIT_32 -> "32 bit"
                    BitDepthOption.FLOAT -> "32-bit Float"
                    BitDepthOption.STOCK -> ""
                }
                val matched = if (config.bitDepth == BitDepthOption.FLOAT) {
                    primary.halFormatLabel.contains("Float", ignoreCase = true) || primary.halBitDepthBits >= 32
                } else {
                    primary.halBitDepthBits >= targetBits
                }
                checks += ConfigAlignmentCheck(
                    kind = AlignmentCheckKind.BIT_DEPTH,
                    expected = expectedLabel,
                    actual = primary.halFormatLabel,
                    matched = matched,
                )
            }
        }

        // 3. System effects policy check
        if (config.effectsPolicy != EffectsPolicyOption.STOCK) {
            val noColoring = report.coloringEffects.isEmpty()
            checks += ConfigAlignmentCheck(
                kind = AlignmentCheckKind.EFFECTS,
                expected = if (config.effectsPolicy == EffectsPolicyOption.DISABLE_ALL) "0" else "min",
                actual = if (noColoring) "0" else report.coloringEffects.joinToString(", ") { it.friendlyName },
                matched = noColoring,
            )
        }

        // 4. Direct PCM check
        if (config.directPcmRouting) {
            val hasDirect = report.threads.any {
                it.threadType == OutputThreadType.DIRECT || it.threadType == OutputThreadType.OFFLOAD
            }
            checks += ConfigAlignmentCheck(
                kind = AlignmentCheckKind.DIRECT_PCM,
                expected = "DIRECT",
                actual = primary?.rawType ?: "—",
                matched = hasDirect,
            )
        }

        return checks
    }

    fun formatHz(hz: Int): String = when {
        hz % 1000 == 0 -> "${hz / 1000} kHz"
        hz == 44100 -> "44.1 kHz"
        hz == 88200 -> "88.2 kHz"
        hz == 176400 -> "176.4 kHz"
        hz == 352800 -> "352.8 kHz"
        else -> "$hz Hz"
    }
}
