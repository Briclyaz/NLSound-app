package com.nlsound.core.audio

/**
 * Parses raw `dumpsys media.audio_flinger` output from Android 12–16 devices into a
 * structured [AudioFlingerReport] with zero hardcoded UI locale strings.
 */
object AudioFlingerParser {

    fun parse(rawDump: String): AudioFlingerReport {
        val trimmed = rawDump.trim()
        if (trimmed.isEmpty()) return AudioFlingerReport(rawDump = "", isAvailable = false)

        val lines = trimmed.lines()
        val threads = mutableListOf<AudioFlingerThreadInfo>()
        val effects = mutableListOf<AudioFlingerEffectInfo>()

        val threadHeaderRegex = Regex(
            """^\s*Output thread\s+(0x[0-9a-fA-F]+),\s*name\s+([^,]+),\s*tid\s+(\d+),\s*type\s+\d+\s*\(([^)]+)\)""",
            RegexOption.IGNORE_CASE,
        )

        val threadStartIndices = lines.indices.filter { threadHeaderRegex.containsMatchIn(lines[it]) }
        for (idx in threadStartIndices.indices) {
            val start = threadStartIndices[idx]
            val end = if (idx + 1 < threadStartIndices.size) threadStartIndices[idx + 1] else findSectionEnd(lines, start + 1)
            val parsedThread = parseThreadBlock(lines.subList(start, end), threadHeaderRegex)
            if (parsedThread != null) {
                threads += parsedThread
                effects += parsedThread.effects
            }
        }

        val seenKeys = effects.mapTo(HashSet()) { effectDedupKey(it) }
        for (ef in parseEffectsInLines(lines)) {
            val k = effectDedupKey(ef)
            if (k !in seenKeys) {
                effects += ef
                seenKeys += k
            }
        }

        val primary = threads
            .filter { it.threadType != OutputThreadType.SPATIALIZER && it.threadType != OutputThreadType.DUPLICATING }
            .sortedWith(
                compareByDescending<AudioFlingerThreadInfo> { it.tracks.any { t -> t.isActive } }
                    .thenByDescending { it.isActive }
                    .thenByDescending {
                        it.threadType in setOf(OutputThreadType.DIRECT, OutputThreadType.OFFLOAD, OutputThreadType.MMAP)
                    }
                    .thenByDescending { it.halSampleRateHz != null }
            )
            .firstOrNull()
            ?: threads.firstOrNull()

        val activeEffects = effects.filter { it.isEnabled }
        val coloringEffects = activeEffects.filter { it.category != EffectCategory.VOLUME && it.category != EffectCategory.VOICE_CALL }

        val activeTrack = primary?.tracks?.firstOrNull { it.isActive }
            ?: threads.asSequence().flatMap { it.tracks.asSequence() }.firstOrNull { it.isActive }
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
            activeSourceApp = activeTrack?.clientAppLabel.orEmpty(),
            activeSourcePackage = activeTrack?.clientPackage.orEmpty(),
            activeSourcePid = activeTrack?.clientPid,
            activeSourceSampleRateHz = trackRate,
            activeSourceFormat = activeTrack?.formatLabel?.takeIf { it != "—" }.orEmpty(),
        )
    }

    private fun effectDedupKey(ef: AudioFlingerEffectInfo): String {
        val normUuid = ef.uuid.trim().lowercase()
        return if (normUuid.isNotEmpty()) "${ef.brandLabel.lowercase()}|$normUuid"
        else "${ef.brandLabel.lowercase()}|${ef.rawName.lowercase()}"
    }

    private fun findSectionEnd(lines: List<String>, fromIndex: Int): Int {
        for (i in fromIndex until lines.size) {
            val l = lines[i]
            if (l.startsWith("Input thread ") ||
                l.startsWith("Global session refs:") ||
                l.startsWith("Hardware status:") ||
                l.startsWith("Notification Clients:") ||
                l.startsWith("Audio patch")
            ) return i
        }
        return lines.size
    }

    private fun parseThreadBlock(block: List<String>, headerRegex: Regex): AudioFlingerThreadInfo? {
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
        val tracksHeaderRegex = Regex("""(?:\d+\s+)?Tracks\s+of\s+which\s+\d+\s+are\s+active""", RegexOption.IGNORE_CASE)
        val colHeaderRegex = Regex("""^(?:Type\s+)?(?:Id|Name)\s+Active\s+Client""", RegexOption.IGNORE_CASE)
        val activeTokenRegex = Regex("""\b(yes|no)\b""", RegexOption.IGNORE_CASE)
        val rateRegex = Regex("""\b(8000|11025|12000|16000|22050|24000|32000|44100|48000|88200|96000|176400|192000|352800|384000)\b""")
        val explicitFormatRegex = Regex(
            """(?:0x[0-9a-fA-F]+|AUDIO_FORMAT_[0-9A-Z_]+|PCM_[0-9A-Z_]+|\b(?:FLOAT|MP3|AAC|FLAC|OPUS|VORBIS|ALAC|EAC3|AC3)\b)""",
            RegexOption.IGNORE_CASE,
        )
        // Android 12-16 dumpsys prints 8-digit hex audio_format_t (e.g. 00000001, 00000005, 04000000) before Chn mask
        val hex8FormatRegex = Regex("""\b([0-9a-fA-F]{8})\s+[0-9a-fA-F]{8}\s+\d{4,6}\b""")

        for (line in block) {
            val t = line.trim()
            if (tracksHeaderRegex.containsMatchIn(t) ||
                colHeaderRegex.containsMatchIn(t) ||
                t.startsWith("Active Tracks:", ignoreCase = true)
            ) {
                inTracksSection = true
                continue
            }
            if (inTracksSection) {
                if (t.isEmpty() ||
                    t.startsWith("Effect Chains", ignoreCase = true) ||
                    t.startsWith("Local log", ignoreCase = true) ||
                    t.startsWith("FastMixer", ignoreCase = true) ||
                    t.startsWith("NBAIO", ignoreCase = true) ||
                    t.startsWith("Standby", ignoreCase = true)
                ) {
                    inTracksSection = false
                    continue
                }
                if (colHeaderRegex.containsMatchIn(t) || t.startsWith("Id ") || t.startsWith("Name ") || t.startsWith("Type ") || t.startsWith("---")) {
                    continue
                }

                val activeMatch = activeTokenRegex.find(t)
                val rateMatch = rateRegex.find(t)?.groupValues?.get(1)?.toIntOrNull()
                if (activeMatch != null || rateMatch != null) {
                    val isAct = activeMatch?.groupValues?.get(1).equals("yes", ignoreCase = true)
                    // Right after "yes"/"no" is the Client PID column on Android 10–16
                    val clientPid = if (activeMatch != null) {
                        val afterActive = t.substring(activeMatch.range.last + 1).trim()
                        val tokens = afterActive.split(Regex("""\s+"""))
                        tokens.firstOrNull()?.toIntOrNull()?.takeIf { it > 0 }
                    } else null

                    val hex8Match = hex8FormatRegex.find(t)?.groupValues?.get(1)
                    val formatRaw = hex8Match ?: explicitFormatRegex.find(t)?.value.orEmpty()
                    val (_, fmtLabel) = parseBitDepth(formatRaw)
                    tracks += AudioFlingerTrackInfo(
                        isActive = isAct,
                        sampleRateHz = rateMatch,
                        formatLabel = fmtLabel,
                        rawLine = t,
                        clientPid = clientPid,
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

            val sliceLines = mutableListOf(line)
            for (j in (i + 1) until minOf(i + 4, lines.size)) {
                val next = lines[j].trim()
                if (next.isEmpty() || next.startsWith("Effect ", ignoreCase = true) ||
                    next.startsWith("Output thread", ignoreCase = true) || next.startsWith("Input thread", ignoreCase = true)
                ) break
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

            val (brandLabel, category) = classifyEffect(name)
            val info = AudioFlingerEffectInfo(
                rawName = name,
                brandLabel = brandLabel,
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
            low.contains("dolby") || low.contains("dax") || low.contains("dap") -> "Dolby Atmos" to EffectCategory.VENDOR_DSP
            low.contains("dirac") -> "Dirac Audio" to EffectCategory.VENDOR_DSP
            low.contains("misound") -> "MiSound" to EffectCategory.VENDOR_DSP
            low.contains("dts") -> "DTS" to EffectCategory.VENDOR_DSP
            low.contains("waves") || low.contains("maxx") -> "Waves MaxxAudio" to EffectCategory.VENDOR_DSP
            low.contains("oplus") || low.contains("oreality") -> "OPLUS DSP" to EffectCategory.VENDOR_DSP
            low.contains("viper") -> "ViPER4Android" to EffectCategory.EQ_ENHANCER
            low.contains("jamesdsp") -> "JamesDSP" to EffectCategory.EQ_ENHANCER
            low.contains("dynamics") || low.contains("drc") || low.contains("limiter") || low.contains("loudness") ->
                rawName to EffectCategory.DRC_LIMITER
            low.contains("spatial") || low.contains("virtual") || low.contains("reverb") ->
                rawName to EffectCategory.SPATIAL_VIRTUALIZER
            low.contains("equalizer") || low.contains("bass") ->
                rawName to EffectCategory.EQ_ENHANCER
            low.contains("volume") || low.contains("downmix") -> rawName to EffectCategory.VOLUME
            low.contains("echo") || low.contains("noise") || low.contains("agc") || low.contains("gain control") ->
                rawName to EffectCategory.VOICE_CALL
            else -> rawName to EffectCategory.OTHER
        }
    }

    data class ActivePlaybackClient(
        val pid: Int? = null,
        val uid: Int? = null,
        val packageName: String = "",
        val usage: String = "",
    )

    /**
     * Parses `dumpsys audio` `AudioPlaybackConfiguration` lines to discover active playing apps
     * (e.g. Spotify, YouTube Music, Poweramp) even on Offload, Spatializer, or Bluetooth paths.
     */
    fun parseActivePlaybackClients(dumpsysAudio: String): List<ActivePlaybackClient> {
        if (dumpsysAudio.isBlank()) return emptyList()
        val result = mutableListOf<ActivePlaybackClient>()
        val seen = HashSet<String>()
        val uPidRegex = Regex("""u/pid:(\d+)/(\d+)""")
        val pkgRegex = Regex("""pkgName=([a-zA-Z0-9._]+)""")
        val usageRegex = Regex("""usage=([A-Z0-9_]+)""")

        for (rawLine in dumpsysAudio.lines()) {
            val line = rawLine.trim()
            if (!line.contains("AudioPlaybackConfiguration", ignoreCase = true)) continue
            if (!line.contains("state:started", ignoreCase = true)) continue

            val uPid = uPidRegex.find(line)
            val uid = uPid?.groupValues?.get(1)?.toIntOrNull()
            val pid = uPid?.groupValues?.get(2)?.toIntOrNull()
            val pkg = pkgRegex.find(line)?.groupValues?.get(1).orEmpty()
            val usage = usageRegex.find(line)?.groupValues?.get(1).orEmpty()

            // Skip system UI touch sounds if a real media player exists; prioritize later via sorting
            val key = "${pid ?: 0}|$pkg"
            if (seen.add(key)) {
                result += ActivePlaybackClient(pid = pid, uid = uid, packageName = pkg, usage = usage)
            }
        }
        return result.sortedWith(
            compareByDescending<ActivePlaybackClient> {
                it.usage.contains("MEDIA", ignoreCase = true) || it.usage.contains("GAME", ignoreCase = true)
            }.thenByDescending { it.packageName.isNotBlank() && it.packageName != "android" && it.packageName != "com.android.systemui" },
        )
    }

    fun parseBitDepth(raw: String): Pair<Int?, String> {
        val low = raw.trim().lowercase()
        val hexVal = when {
            low.startsWith("0x") -> low.removePrefix("0x").substringBefore(' ').toLongOrNull(16)
            low.length == 8 && low.all { it in '0'..'9' || it in 'a'..'f' } -> low.toLongOrNull(16)
            else -> null
        }
        if (hexVal != null) {
            val mainFmt = hexVal and 0xFF000000L
            if (mainFmt == 0L) {
                return when (hexVal) {
                    0x1L -> 16 to "16-bit"
                    0x2L -> 8 to "8-bit"
                    0x3L -> 32 to "32-bit"
                    0x4L -> 24 to "24-bit"
                    0x5L -> 32 to "32-bit Float"
                    0x6L -> 24 to "24-bit"
                    else -> null to raw.take(28)
                }
            }
            return when (mainFmt) {
                0x01000000L -> null to "MP3"
                0x04000000L -> null to "AAC"
                0x06000000L -> null to "FLAC"
                0x08000000L -> null to "Opus"
                0x09000000L -> null to "AC-3"
                0x0A000000L -> null to "E-AC-3"
                0x0B000000L -> null to "Vorbis"
                0x1B000000L -> null to "FLAC"
                0x1C000000L -> null to "ALAC"
                0x25000000L -> null to "Opus"
                else -> null to "Offload"
            }
        }
        return when {
            low.contains("float") || low.contains("0x5") -> 32 to "32-bit Float"
            low.contains("pcm32") || low.contains("pcm_32") || low.contains("s32") || low.contains("0x3") -> 32 to "32-bit"
            low.contains("8_24") || low.contains("pcm24") || low.contains("pcm_24") || low.contains("s24") ||
                low.contains("0x4") || low.contains("0x6") -> 24 to "24-bit"
            low.contains("pcm16") || low.contains("pcm_16") || low.contains("s16") || low.contains("0x1") -> 16 to "16-bit"
            low.contains("flac") -> null to "FLAC"
            low.contains("vorbis") -> null to "Vorbis"
            low.contains("opus") -> null to "Opus"
            low.contains("aac") -> null to "AAC"
            low.contains("mp3") -> null to "MP3"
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
            low.contains("wired_headphone") || low.contains("wired_headset") || low.contains("line") -> AudioOutputDeviceType.WIRED_HEADPHONE
            low.contains("hdmi") || low.contains("aux_digital") -> AudioOutputDeviceType.HDMI
            low.contains("earpiece") -> AudioOutputDeviceType.EARPIECE
            low.contains("speaker") -> AudioOutputDeviceType.SPEAKER
            else -> AudioOutputDeviceType.OTHER
        }
    }

    fun evaluateAlignment(
        report: AudioFlingerReport,
        config: TweakConfig,
    ): List<ConfigAlignmentCheck> {
        if (!report.isAvailable) return emptyList()
        val checks = mutableListOf<ConfigAlignmentCheck>()
        val primary = report.primaryThread

        val targetHz = config.sampleRate.hz
        if (targetHz != null && primary?.halSampleRateHz != null) {
            checks += ConfigAlignmentCheck(
                kind = AlignmentCheckKind.SAMPLE_RATE,
                expected = formatHz(targetHz),
                actual = formatHz(primary.halSampleRateHz),
                matched = primary.halSampleRateHz >= targetHz,
            )
        }

        if (config.bitDepth != BitDepthOption.STOCK && primary?.halBitDepthBits != null) {
            val targetBits = when (config.bitDepth) {
                BitDepthOption.BIT_16 -> 16
                BitDepthOption.BIT_24 -> 24
                BitDepthOption.BIT_32, BitDepthOption.FLOAT -> 32
                BitDepthOption.STOCK -> null
            }
            if (targetBits != null) {
                val expectedLabel = when (config.bitDepth) {
                    BitDepthOption.BIT_16 -> "16-bit"
                    BitDepthOption.BIT_24 -> "24-bit"
                    BitDepthOption.BIT_32 -> "32-bit"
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

        if (config.effectsPolicy != EffectsPolicyOption.STOCK) {
            val noColoring = report.coloringEffects.isEmpty()
            checks += ConfigAlignmentCheck(
                kind = AlignmentCheckKind.EFFECTS,
                expected = if (config.effectsPolicy == EffectsPolicyOption.DISABLE_ALL) "0" else "min",
                actual = if (noColoring) "0" else report.coloringEffects.joinToString(", ") { it.brandLabel },
                matched = noColoring,
            )
        }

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
