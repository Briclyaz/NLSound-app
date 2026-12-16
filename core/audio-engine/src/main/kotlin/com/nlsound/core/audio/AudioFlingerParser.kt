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
        val pidToPackage = parseNotificationClients(lines)
        val threads = mutableListOf<AudioFlingerThreadInfo>()
        val effects = mutableListOf<AudioFlingerEffectInfo>()

        val threadHeaderRegex = Regex(
            """^\s*(?:Output|Mmap)\s+thread\s+(0x[0-9a-fA-F]+),\s*name\s+([^,]+),\s*tid\s+(\d+),\s*type\s+\d+\s*\(([^)]+)\)""",
            RegexOption.IGNORE_CASE,
        )

        val threadStartIndices = lines.indices.filter { threadHeaderRegex.containsMatchIn(lines[it]) }
        for (idx in threadStartIndices.indices) {
            val start = threadStartIndices[idx]
            val end = if (idx + 1 < threadStartIndices.size) threadStartIndices[idx + 1] else findSectionEnd(lines, start + 1)
            val parsedThread = parseThreadBlock(lines.subList(start, end), threadHeaderRegex, pidToPackage)
            if (parsedThread != null) {
                threads += parsedThread
                effects += parsedThread.effects
            }
        }

        // Also parse Device Effects attached directly to audio devices on Android 12-16
        effects += parseDeviceEffectsSection(lines)

        val dedupedEffects = mutableListOf<AudioFlingerEffectInfo>()
        val seenKeys = HashSet<String>()
        for (ef in effects) {
            val k = effectDedupKey(ef)
            if (seenKeys.add(k)) {
                dedupedEffects += ef
            }
        }

        val primary = threads
            .filter { it.threadType != OutputThreadType.SPATIALIZER && it.threadType != OutputThreadType.DUPLICATING }
            .sortedWith(
                compareByDescending<AudioFlingerThreadInfo> { !it.isStandby && it.tracks.any { t -> t.isActive } }
                    .thenByDescending { !it.isStandby }
                    .thenByDescending { it.tracks.any { t -> t.isActive } }
                    .thenByDescending { it.isActive }
                    .thenByDescending {
                        it.threadType in setOf(OutputThreadType.DIRECT, OutputThreadType.OFFLOAD, OutputThreadType.MMAP)
                    }
                    .thenByDescending { it.halSampleRateHz != null }
            )
            .firstOrNull()
            ?: threads.firstOrNull()

        val activeEffects = dedupedEffects.filter { it.isEnabled }
        val coloringEffects = activeEffects.filter { it.category != EffectCategory.VOLUME && it.category != EffectCategory.VOICE_CALL }

        val activeTrackEntry = primary?.tracks?.firstOrNull { it.isActive }?.let { primary to it }
            ?: threads.asSequence()
                .mapNotNull { th -> th.tracks.firstOrNull { it.isActive }?.let { th to it } }
                .firstOrNull()
        val activeTrackThread = activeTrackEntry?.first
        val activeTrack = activeTrackEntry?.second
        val trackRate = activeTrack?.sampleRateHz
        val halRate = activeTrackThread?.halSampleRateHz
        val isResampling = activeTrackThread != null &&
            activeTrackThread.threadType != OutputThreadType.OFFLOAD &&
            trackRate != null &&
            halRate != null &&
            trackRate != halRate

        return AudioFlingerReport(
            rawDump = trimmed,
            isAvailable = true,
            threads = threads,
            effects = dedupedEffects,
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
            val l = lines[i].trim()
            if (l.startsWith("Input thread ") ||
                l.startsWith("Orphan Effect Chains") ||
                l.startsWith("Device Effects:") ||
                l.startsWith("## BEGIN ") ||
                l.startsWith("Global session refs:") ||
                l.startsWith("Hardware status:") ||
                l.startsWith("Notification Clients:") ||
                l.startsWith("Audio patch")
            ) return i
        }
        return lines.size
    }

    private fun parseNotificationClients(lines: List<String>): Map<Int, String> {
        val map = LinkedHashMap<Int, String>()
        var inClients = false
        val rowRegex = Regex("""^\s*(\d+)\s+(\d+)\s+(\S+)\s*$""")
        for (line in lines) {
            val t = line.trim()
            if (t.startsWith("Notification Clients:", ignoreCase = true)) {
                inClients = true
                continue
            }
            if (!inClients) continue
            if (t.isEmpty() ||
                t.startsWith("Global session refs:", ignoreCase = true) ||
                t.startsWith("Hardware status:", ignoreCase = true) ||
                t.startsWith("## BEGIN", ignoreCase = true) ||
                t.startsWith("Output thread", ignoreCase = true)
            ) {
                break
            }
            if (t.startsWith("pid", ignoreCase = true)) continue
            val m = rowRegex.matchEntire(line) ?: continue
            val pid = m.groupValues[1].toIntOrNull() ?: continue
            val pkg = m.groupValues[3].trim()
            if (pkg.isNotEmpty() && '.' in pkg) {
                map[pid] = pkg
            }
        }
        return map
    }

    private fun parseDeviceEffectsSection(lines: List<String>): List<AudioFlingerEffectInfo> {
        val start = lines.indexOfFirst { it.trim().equals("Device Effects:", ignoreCase = true) }
        if (start < 0 || start + 1 >= lines.size) return emptyList()
        var end = lines.size
        for (i in (start + 1) until lines.size) {
            val t = lines[i].trim()
            if (t.startsWith("Sound Dose:", ignoreCase = true) ||
                t.startsWith("## BEGIN", ignoreCase = true) ||
                t.startsWith("Power Tokens:", ignoreCase = true) ||
                t.startsWith("Patches:", ignoreCase = true)
            ) {
                end = i
                break
            }
        }
        return parseEffectsInLines(lines.subList(start + 1, end))
    }

    private fun parseThreadBlock(
        block: List<String>,
        headerRegex: Regex,
        pidToPackage: Map<Int, String>,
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

        // Exclude trailing `Local log:` history so past standby/device/FastMixer/effect events
        // never pollute live thread state.
        val localLogIdx = block.indexOfFirst { it.trim().startsWith("Local log", ignoreCase = true) }
        val liveBlock = if (localLogIdx > 0) block.subList(0, localLogIdx) else block

        val joined = liveBlock.joinToString("\n")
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

        val latencyMs = Regex("""(?:Total\s+|HAL\s+|AudioStreamOut\s+)?Latency\s*\(ms\):\s*([0-9]+)""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("""(?:Total\s+|HAL\s+)?Latency:\s*([0-9]+)\s*ms\b""", RegexOption.IGNORE_CASE)
                .find(joined)?.groupValues?.get(1)?.toIntOrNull()

        val rawDevice = Regex("""Output devices?:\s*([^\n]+)""", RegexOption.IGNORE_CASE)
            .find(joined)?.groupValues?.get(1)?.trim()
            ?: Regex("""Devices?:\s*([^\n]+)""", RegexOption.IGNORE_CASE)
                .find(joined)?.groupValues?.get(1)?.trim().orEmpty()

        val outputDevice = classifyDevice(rawDevice)
        val tracks = parseTracksInThread(liveBlock, pidToPackage)
        val effects = parseEffectsInThread(liveBlock)
        val active = !isStandby || tracks.any { it.isActive }
        val fastMixerActive = resolveFastMixerActive(
            threadType = threadType,
            isThreadActive = active,
            liveBlock = liveBlock,
            tracks = tracks,
        )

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
            isStandby = isStandby,
        )
    }

    private fun parseTracksInThread(
        block: List<String>,
        pidToPackage: Map<Int, String>,
    ): List<AudioFlingerTrackInfo> {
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
        // Android 12-16 dumpsys prints 8-digit hex audio_format_t (e.g. 00000001, 00000005, 04000000) before Chn mask,
        // preceded by 0xNNN track Flags where bit 0x4 = AUDIO_OUTPUT_FLAG_FAST, followed directly by SRate.
        val flagsAndHex8FormatRegex = Regex("""\b0x([0-9a-fA-F]{1,4})\s+([0-9a-fA-F]{8})\s+[0-9a-fA-F]{8}\s+(\d{4,6})\b""")
        val hex8FormatRegex = Regex("""\b([0-9a-fA-F]{8})\s+[0-9a-fA-F]{8}\s+(\d{4,6})\b""")
        val leadingFastTypeRegex = Regex("""^(?:F|FAST)\b""", RegexOption.IGNORE_CASE)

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
                val flagsAndFmt = flagsAndHex8FormatRegex.find(t)
                val hex8Only = if (flagsAndFmt == null) hex8FormatRegex.find(t) else null
                val rateMatch = flagsAndFmt?.groupValues?.get(3)?.toIntOrNull()
                    ?: hex8Only?.groupValues?.get(2)?.toIntOrNull()
                    ?: rateRegex.findAll(t).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
                if (activeMatch != null || rateMatch != null) {
                    val isAct = activeMatch?.groupValues?.get(1).equals("yes", ignoreCase = true)
                    // Right after "yes"/"no" is the Client PID column (Android 10-14: "14231", Android 15-16: "16004/  10175")
                    val clientPid = if (activeMatch != null) {
                        val afterActive = t.substring(activeMatch.range.last + 1).trim()
                        Regex("""^(\d+)""").find(afterActive)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
                    } else null
                    val clientPkg = clientPid?.let { pidToPackage[it] }.orEmpty()

                    val flagsInt = flagsAndFmt?.groupValues?.get(1)?.toIntOrNull(16)
                    val hex8Match = flagsAndFmt?.groupValues?.get(2) ?: hex8Only?.groupValues?.get(1)
                    val isFast = leadingFastTypeRegex.containsMatchIn(t) ||
                        (flagsInt != null && (flagsInt and 0x4) != 0)
                    val formatRaw = hex8Match ?: explicitFormatRegex.find(t)?.value.orEmpty()
                    val (_, fmtLabel) = parseBitDepth(formatRaw)
                    tracks += AudioFlingerTrackInfo(
                        isActive = isAct,
                        sampleRateHz = rateMatch,
                        formatLabel = fmtLabel,
                        rawLine = t,
                        clientPid = clientPid,
                        clientPackage = clientPkg,
                        isFastTrack = isFast,
                        hasExplicitFlags = flagsInt != null || leadingFastTypeRegex.containsMatchIn(t),
                    )
                }
            }
        }
        return tracks
    }

    /**
     * Determines whether `FastMixer` is genuinely servicing active low-latency (`AUDIO_OUTPUT_FLAG_FAST`)
     * audio on a [OutputThreadType.MIXER] thread.
     *
     * Prevents false positives from:
     * - Non-MIXER threads (`DIRECT`, `OFFLOAD`, `MMAP`, `SPATIALIZER`, `DUPLICATING`)
     * - Idle FastMixer dump lines (`COLD_IDLE`, `HOT_IDLE`, `IDLE`, `INIT`, `EXIT`, `none`, `disabled`)
     * - NormalMixer playback where all active tracks have explicit flags without `AUDIO_OUTPUT_FLAG_FAST` (`0x4`)
     */
    private fun resolveFastMixerActive(
        threadType: OutputThreadType,
        isThreadActive: Boolean,
        liveBlock: List<String>,
        tracks: List<AudioFlingerTrackInfo>,
    ): Boolean {
        if (threadType != OutputThreadType.MIXER || !isThreadActive) return false

        val activeTracks = tracks.filter { it.isActive }
        if (activeTracks.any { it.isFastTrack }) return true

        // If active tracks are present and every active track carries explicit flags/type without FAST (0x4),
        // audio is running through NormalMixer (even if FastMixer's pipe thread reports MIX_WRITE).
        if (activeTracks.isNotEmpty() && activeTracks.all { it.hasExplicitFlags }) return false

        val fastLines = liveBlock.filter { it.contains("FastMixer", ignoreCase = true) }
        if (fastLines.isEmpty()) return false

        val idleRegex = Regex(
            """\b(?:COLD_IDLE|HOT_IDLE|IDLE|INIT|EXIT|NONE|DISABLED|INACTIVE)\b|not\s+running""",
            RegexOption.IGNORE_CASE,
        )
        val activeRegex = Regex(
            """FastMixer\s*:\s*active\b|\bstate\s*[:=]\s*ACTIVE\b|\bcommand\s*=\s*MIX_WRITE(?:_POST)?\b""",
            RegexOption.IGNORE_CASE,
        )
        val zeroFastTracksRegex = Regex("""(?:activeFastTracks|fastTracks)\s*[:=]\s*0\b""", RegexOption.IGNORE_CASE)

        return fastLines.any { line ->
            activeRegex.containsMatchIn(line) &&
                !idleRegex.containsMatchIn(line) &&
                !zeroFastTracksRegex.containsMatchIn(line)
        }
    }

    private fun parseEffectsInThread(liveBlock: List<String>): List<AudioFlingerEffectInfo> {
        val effectsStart = liveBlock.indexOfFirst {
            val t = it.trim()
            t.startsWith("Effect Chains", ignoreCase = true) ||
                Regex("""^\d+\s+Effect\s+Chains\b""", RegexOption.IGNORE_CASE).containsMatchIn(t)
        }
        if (effectsStart < 0) return emptyList()
        val header = liveBlock[effectsStart].trim()
        if (Regex("""^0\s+Effect\s+Chains\b""", RegexOption.IGNORE_CASE).containsMatchIn(header)) {
            return emptyList()
        }
        return parseEffectsInLines(liveBlock.subList(effectsStart, liveBlock.size))
    }

    private fun parseEffectsInLines(lines: List<String>): List<AudioFlingerEffectInfo> {
        val result = mutableListOf<AudioFlingerEffectInfo>()
        val seen = HashSet<String>()
        val nameRegex = Regex(
            """name\s*[:=]\s*["']?([^,"'()\n]+?)(?=\s+[a-zA-Z_]+\s*[:=]|[,"'()\n]|$)""",
            RegexOption.IGNORE_CASE,
        )
        val descriptorNameRegex = Regex("""^-\s*name\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)
        val descriptorImplRegex = Regex("""^-\s*implementor\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)
        val effectIdHeaderRegex = Regex("""^Effect\s+ID\s+\d+\s*:\s*$""", RegexOption.IGNORE_CASE)
        // Android 12-16 AudioFlinger EffectModule table row under "Session State Registered Internal Enabled Suspended:"
        val stateTableRowRegex = Regex("""^\d+\s+\d+\s+([yn])\s+([yn])\s+([yn])\s+([yn])\b""", RegexOption.IGNORE_CASE)
        val uuidRegex = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty() || line.contains("0 effects", ignoreCase = true)) {
                i++
                continue
            }

            // Modern Android 12-16 multi-line "Effect ID <N>:" block
            if (effectIdHeaderRegex.matches(line)) {
                var end = i + 1
                while (end < lines.size) {
                    val next = lines[end].trim()
                    if (effectIdHeaderRegex.matches(next) ||
                        next.startsWith("Output thread", ignoreCase = true) ||
                        next.startsWith("Input thread", ignoreCase = true) ||
                        next.startsWith("Orphan Effect Chains", ignoreCase = true) ||
                        next.startsWith("Local log", ignoreCase = true) ||
                        next.startsWith("## BEGIN", ignoreCase = true) ||
                        Regex("""^Effect\s+ID\s+\d+\s+HAL\s+dump""", RegexOption.IGNORE_CASE).containsMatchIn(next)
                    ) break
                    end++
                }
                val block = lines.subList(i + 1, end).map { it.trim() }
                var name = ""
                var implementor = ""
                var uuid = ""
                var typeUuid = ""
                var enabledFromTable: Boolean? = null

                for (bl in block) {
                    if (enabledFromTable == null) {
                        val row = stateTableRowRegex.find(bl)
                        if (row != null) {
                            val enabledFlag = row.groupValues[3].equals("y", ignoreCase = true)
                            val suspendedFlag = row.groupValues[4].equals("y", ignoreCase = true)
                            enabledFromTable = enabledFlag && !suspendedFlag
                        }
                    }
                    if (uuid.isEmpty() && bl.startsWith("- UUID:", ignoreCase = true)) {
                        uuid = uuidRegex.find(bl)?.value.orEmpty()
                    } else if (typeUuid.isEmpty() && bl.startsWith("- TYPE:", ignoreCase = true)) {
                        typeUuid = uuidRegex.find(bl)?.value.orEmpty()
                    } else if (name.isEmpty()) {
                        descriptorNameRegex.matchEntire(bl)?.groupValues?.get(1)?.trim()?.let { name = it }
                    } else if (implementor.isEmpty()) {
                        descriptorImplRegex.matchEntire(bl)?.groupValues?.get(1)?.trim()?.let { implementor = it }
                    }
                }
                val resolvedUuid = uuid.ifBlank { typeUuid }
                val joinedBlock = block.joinToString(" ")
                val resolvedName = name.ifBlank { extractKnownEffectToken(joinedBlock).orEmpty() }
                if (resolvedName.length >= 2 && !resolvedName.equals("none", ignoreCase = true)) {
                    val isEnabled = enabledFromTable ?: parseLegacyEffectEnabled(joinedBlock)
                    val (brandLabel, category) = classifyEffect(resolvedName, implementor, resolvedUuid)
                    val info = AudioFlingerEffectInfo(
                        rawName = resolvedName,
                        brandLabel = brandLabel,
                        category = category,
                        isEnabled = isEnabled,
                        uuid = resolvedUuid,
                    )
                    val dedupKey = effectDedupKey(info)
                    if (seen.add(dedupKey)) {
                        result += info
                    }
                }
                i = end
                continue
            }

            // Legacy / compact single-line format: "Effect 0x... name=... state=ACTIVE uuid=..."
            val looksLikeEffect = (line.contains("Effect ", ignoreCase = true) &&
                !line.startsWith("Effect Chains", ignoreCase = true) &&
                !line.contains("HAL dump", ignoreCase = true)) ||
                line.contains("uuid", ignoreCase = true) ||
                uuidRegex.containsMatchIn(line)
            if (!looksLikeEffect) {
                i++
                continue
            }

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
                ?: run { i++; continue }
            if (name.length < 2 || name.equals("none", ignoreCase = true)) {
                i++
                continue
            }

            val uuid = uuidRegex.find(contextSlice)?.value.orEmpty()
            val isEnabled = parseLegacyEffectEnabled(contextSlice)

            val (brandLabel, category) = classifyEffect(name, "", uuid)
            val info = AudioFlingerEffectInfo(
                rawName = name,
                brandLabel = brandLabel,
                category = category,
                isEnabled = isEnabled,
                uuid = uuid,
            )
            val dedupKey = effectDedupKey(info)
            if (seen.add(dedupKey)) {
                result += info
            }
            i++
        }
        return result
    }

    private fun parseLegacyEffectEnabled(contextSlice: String): Boolean = when {
        contextSlice.contains("DISABLED", ignoreCase = true) -> false
        contextSlice.contains("BYPASSED", ignoreCase = true) -> false
        contextSlice.contains("SUSPENDED", ignoreCase = true) -> false
        contextSlice.contains("INITIALIZED", ignoreCase = true) -> false
        contextSlice.contains("STOPPED", ignoreCase = true) -> false
        contextSlice.contains("STOPPING", ignoreCase = true) -> false
        contextSlice.contains("DESTROYED", ignoreCase = true) -> false
        contextSlice.contains("state=0", ignoreCase = true) -> false
        contextSlice.contains("ENABLED", ignoreCase = true) -> true
        contextSlice.contains("ACTIVE", ignoreCase = true) -> true
        contextSlice.contains("STARTING", ignoreCase = true) -> true
        contextSlice.contains("state=1", ignoreCase = true) -> true
        else -> false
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

    private fun classifyEffect(rawName: String, implementor: String = "", uuid: String = ""): Pair<String, EffectCategory> {
        val low = "$rawName $implementor".lowercase()
        val lowUuid = uuid.lowercase()
        return when {
            low.contains("dolby") || low.contains("dax") || low.contains("dap") ||
                lowUuid.startsWith("9d4921da") || lowUuid.startsWith("46d279d9") -> "Dolby Atmos" to EffectCategory.VENDOR_DSP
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
        val hexMask = Regex("""0x([0-9a-f]+)""").find(low)?.groupValues?.get(1)?.toLongOrNull(16)
        return when {
            low.contains("usb") -> AudioOutputDeviceType.USB_DAC
            low.contains("a2dp") -> AudioOutputDeviceType.BLUETOOTH_A2DP
            low.contains("ble") || low.contains("bt") || low.contains("bluetooth") -> AudioOutputDeviceType.BLUETOOTH_BLE
            low.contains("wired_headphone") || low.contains("wired_headset") || low.contains("line") -> AudioOutputDeviceType.WIRED_HEADPHONE
            low.contains("hdmi") || low.contains("aux_digital") -> AudioOutputDeviceType.HDMI
            low.contains("earpiece") -> AudioOutputDeviceType.EARPIECE
            low.contains("speaker") -> AudioOutputDeviceType.SPEAKER
            hexMask != null && (hexMask and 0x04004000L) != 0L -> AudioOutputDeviceType.USB_DAC
            hexMask != null && (hexMask and 0x20000000L) != 0L -> AudioOutputDeviceType.BLUETOOTH_BLE
            hexMask != null && (hexMask and 0x00000380L) != 0L -> AudioOutputDeviceType.BLUETOOTH_A2DP
            hexMask != null && (hexMask and 0x0000000CL) != 0L -> AudioOutputDeviceType.WIRED_HEADPHONE
            hexMask != null && (hexMask and 0x00000400L) != 0L -> AudioOutputDeviceType.HDMI
            hexMask != null && (hexMask and 0x00000002L) != 0L -> AudioOutputDeviceType.SPEAKER
            hexMask != null && (hexMask and 0x00000001L) != 0L -> AudioOutputDeviceType.EARPIECE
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
