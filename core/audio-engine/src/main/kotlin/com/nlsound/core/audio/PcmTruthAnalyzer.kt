package com.nlsound.core.audio

/**
 * Ground-truth PCM resolution analyzer.
 * Correlates ResourceManager `<out-device>` `<back_end_name>` mappings with real kernel
 * `SNDRV_PCM_IOCTL_HW_REFINE` probes, USB Audio Class stream descriptors, legacy ALSA ENUMs,
 * and strictly playback-only (`role="source"` / `AUDIO_DEVICE_OUT_*`) policy profiles.
 */
object PcmTruthAnalyzer {

    private val STANDARD_RATES = listOf(44100, 48000, 96000, 192000, 384000)
    private val EXCLUDED_MIXPORT_NAME_REGEX = Regex(
        """voice|voip|incall|haptic|spatial|sco|telephony""",
        RegexOption.IGNORE_CASE,
    )
    private val PLAYBACK_FLOAT_REGEX = Regex("""\bAUDIO_FORMAT_PCM_FLOAT\b""")
    private val EXACT_32BIT_TOKEN_REGEX = Regex(
        """\bAUDIO_FORMAT_PCM_32_BIT\b|\bPAL_AUDIO_FMT_PCM_S32_LE\b|\bS32_LE\b|<bit_width>\s*32\s*</bit_width>""",
        RegexOption.IGNORE_CASE,
    )
    private val EXACT_24BIT_TOKEN_REGEX = Regex(
        """\bAUDIO_FORMAT_PCM_24_BIT_PACKED\b|\bAUDIO_FORMAT_PCM_8_24_BIT\b|\bPAL_AUDIO_FMT_PCM_S24(?:_3)?LE\b|\bS24(?:_3)?LE\b|<bit_width>\s*24\s*</bit_width>""",
        RegexOption.IGNORE_CASE,
    )
    private val SAMPLING_RATES_ATTR_REGEX = Regex("""samplingRates="([^"]*)"""")
    private val RATE_NUM_REGEX = Regex("""\b([0-9]{4,6})\b""")

    private data class PalDeviceMapping(
        val route: PcmOutputRoute,
        val backEndName: String,
        val xmlBitDepth: Int?,
        val xmlSampleRate: Int?,
    )

    fun parseProbeTsv(lines: Iterable<String>): List<KernelPcmProbeEntry> {
        val out = mutableListOf<KernelPcmProbeEntry>()
        for (raw in lines) {
            val line = raw.trimEnd('\r', '\n')
            if (line.isBlank()) continue
            val cols = line.split('\t')
            if (cols.size < 4) continue
            val card = cols[0].trim().toIntOrNull() ?: continue
            val device = cols[1].trim().toIntOrNull() ?: continue
            val pcmName = cols[2].trim()
            val status = cols[3].trim()
            val rateMin = cols.getOrNull(4)?.trim()?.toIntOrNull() ?: 0
            val rateMax = cols.getOrNull(5)?.trim()?.toIntOrNull() ?: 0
            val bitsMin = cols.getOrNull(6)?.trim()?.toIntOrNull() ?: 0
            val bitsMax = cols.getOrNull(7)?.trim()?.toIntOrNull() ?: 0
            val channelsMax = cols.getOrNull(8)?.trim()?.toIntOrNull() ?: 0
            val formats = cols.getOrNull(9)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val discreteRates = cols.getOrNull(10)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.split(',')
                ?.mapNotNull { it.trim().toIntOrNull() }
                .orEmpty()
            out += KernelPcmProbeEntry(
                card = card,
                device = device,
                pcmName = pcmName,
                status = status,
                rateMin = rateMin,
                rateMax = rateMax,
                bitsMin = bitsMin,
                bitsMax = bitsMax,
                channelsMax = channelsMax,
                formats = formats,
                discreteRates = discreteRates,
            )
        }
        return out
    }

    fun parseTinypcminfoFallback(
        card: Int,
        device: Int,
        pcmName: String,
        lines: List<String>,
    ): KernelPcmProbeEntry {
        var inPlayback = false
        var formats = emptyList<String>()
        var rateMin = 0
        var rateMax = 0
        var bitsMin = 0
        var bitsMax = 0
        var chMax = 0
        for (raw in lines) {
            val l = raw.trim()
            if (l.startsWith("PCM out:")) {
                inPlayback = true
                continue
            }
            if (l.startsWith("PCM in:")) {
                inPlayback = false
                continue
            }
            if (!inPlayback) continue
            when {
                l.startsWith("Format Name:") -> {
                    formats = l.substringAfter("Format Name:")
                        .split(',')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                }
                l.startsWith("Rate:") -> {
                    rateMin = Regex("""min=([0-9]+)""").find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    rateMax = Regex("""max=([0-9]+)""").find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                }
                l.startsWith("Sample bits:") -> {
                    bitsMin = Regex("""min=([0-9]+)""").find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    bitsMax = Regex("""max=([0-9]+)""").find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                }
                l.startsWith("Channels:") -> {
                    chMax = Regex("""max=([0-9]+)""").find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                }
            }
        }
        val status = if (rateMax > 0 || formats.isNotEmpty()) "OK" else "ERR:UNKNOWN"
        return KernelPcmProbeEntry(
            card = card,
            device = device,
            pcmName = pcmName,
            status = status,
            rateMin = rateMin,
            rateMax = rateMax,
            bitsMin = bitsMin,
            bitsMax = bitsMax,
            channelsMax = chMax,
            formats = formats,
        )
    }

    fun parseUsbStreamDescriptors(
        cardId: Int,
        cardName: String,
        streamText: String,
    ): UsbDacStreamDescriptor? {
        var inPlayback = false
        val formats = LinkedHashSet<String>()
        val rates = LinkedHashSet<Int>()
        for (raw in streamText.lines()) {
            val line = raw.trim()
            if (line.equals("Playback:", ignoreCase = true)) {
                inPlayback = true
                continue
            }
            if (line.equals("Capture:", ignoreCase = true)) {
                inPlayback = false
                continue
            }
            if (!inPlayback) continue
            if (line.startsWith("Format:", ignoreCase = true)) {
                val fmt = line.substringAfter(':').trim()
                if (fmt.isNotEmpty()) formats += fmt
            } else if (line.startsWith("Rates:", ignoreCase = true)) {
                RATE_NUM_REGEX.findAll(line.substringAfter(':')).forEach { m ->
                    m.groupValues[1].toIntOrNull()?.let { rates += it }
                }
            }
        }
        if (formats.isEmpty() && rates.isEmpty()) return null
        return UsbDacStreamDescriptor(
            cardId = cardId,
            cardName = cardName,
            formats = formats.toList(),
            rates = rates.sorted(),
        )
    }

    fun analyze(
        kernelPcmProbes: List<KernelPcmProbeEntry> = emptyList(),
        usbDacDescriptors: List<UsbDacStreamDescriptor> = emptyList(),
        alsaControls: List<AlsaControlInfo> = emptyList(),
        resourceManagerXmlSamples: List<String> = emptyList(),
        audioPolicyXmlSamples: List<String> = emptyList(),
        backendConfXmlSamples: List<String> = emptyList(),
        platformInfoXmlSamples: List<String> = emptyList(),
        halSupportsPlaybackFloat: Boolean? = null,
    ): PcmTruthReport {
        val playbackXmlBlocks = extractPlaybackPolicyBlocks(audioPolicyXmlSamples)
        val playbackPolicyHasFloat = playbackXmlBlocks.any { PLAYBACK_FLOAT_REGEX.containsMatchIn(it) }
        val playbackFloatSupported = playbackPolicyHasFloat && (halSupportsPlaybackFloat != false)

        val palMappings = extractPalMappings(resourceManagerXmlSamples)
        val okProbes = kernelPcmProbes.filter { it.isOk }
        val busyCount = kernelPcmProbes.count { it.isBusy }

        val allAlsaEnums = alsaControls.flatMap { it.enumOptions }
        val routes = LinkedHashMap<PcmOutputRoute, PcmRouteCapability>()

        for (route in PcmOutputRoute.entries) {
            val mapping = palMappings[route]
            val cap = when {
                route == PcmOutputRoute.USB && usbDacDescriptors.isNotEmpty() -> {
                    val hostProbe = findProbeByBackend(okProbes, mapping?.backEndName ?: "USB_AUDIO-RX")
                    buildFromUsbDescriptors(usbDacDescriptors, mapping, hostProbe, playbackFloatSupported)
                }
                mapping != null && okProbes.isNotEmpty() -> {
                    val matched = findProbeByBackend(okProbes, mapping.backEndName)
                    if (matched != null && !matched.isDummyDai) {
                        buildFromKernelProbe(route, matched, mapping, playbackFloatSupported)
                    } else if (matched != null && route == PcmOutputRoute.USB) {
                        buildFromKernelProbe(
                            route = route,
                            probe = matched,
                            mapping = mapping,
                            playbackFloatSupported = playbackFloatSupported,
                            overrideConfidence = PcmProofConfidence.FE_GENERIC_UNVERIFIED,
                        )
                    } else {
                        buildFromLegacyOrPolicy(
                            route = route,
                            mapping = mapping,
                            alsaEnums = allAlsaEnums,
                            playbackXmlBlocks = playbackXmlBlocks,
                            resourceManagerXmlSamples = resourceManagerXmlSamples,
                            backendConfXmlSamples = backendConfXmlSamples,
                            platformInfoXmlSamples = platformInfoXmlSamples,
                            playbackFloatSupported = playbackFloatSupported,
                        )
                    }
                }
                else -> {
                    buildFromLegacyOrPolicy(
                        route = route,
                        mapping = mapping,
                        alsaEnums = allAlsaEnums,
                        playbackXmlBlocks = playbackXmlBlocks,
                        resourceManagerXmlSamples = resourceManagerXmlSamples,
                        backendConfXmlSamples = backendConfXmlSamples,
                        platformInfoXmlSamples = platformInfoXmlSamples,
                        playbackFloatSupported = playbackFloatSupported,
                    )
                }
            }
            if (cap != null) {
                routes[route] = cap
            }
        }

        return PcmTruthReport(
            routes = routes,
            playbackFloatSupported = playbackFloatSupported,
            probedPcmCount = kernelPcmProbes.size,
            busyFallbackCount = busyCount,
            rawProbes = kernelPcmProbes,
        )
    }

    private fun extractPlaybackPolicyBlocks(audioPolicyXmlSamples: List<String>): List<String> {
        val blocks = mutableListOf<String>()
        val mixOpen = Regex("""<mixPort\b([^>]*)>""")
        val devOpen = Regex("""<devicePort\b([^>]*)>""")
        for (xml in audioPolicyXmlSamples) {
            val lines = xml.lines()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                val mixMatch = mixOpen.find(line)
                if (mixMatch != null) {
                    val attrs = mixMatch.groupValues[1]
                    val isSelfClosing = line.contains("/>")
                    val isSource = attrs.contains("""role="source"""")
                    val name = Regex("""name="([^"]*)"""").find(attrs)?.groupValues?.get(1).orEmpty()
                    val isExcluded = EXCLUDED_MIXPORT_NAME_REGEX.containsMatchIn(name)
                    if (isSelfClosing) {
                        if (isSource && !isExcluded) blocks += line
                        i++
                        continue
                    }
                    val end = ((i + 1)..lines.lastIndex).firstOrNull { lines[it].contains("</mixPort>") } ?: i
                    if (isSource && !isExcluded) {
                        blocks += lines.subList(i, end + 1).joinToString("\n")
                    }
                    i = end + 1
                    continue
                }
                val devMatch = devOpen.find(line)
                if (devMatch != null) {
                    val attrs = devMatch.groupValues[1]
                    val isSelfClosing = line.contains("/>")
                    val isOut = attrs.contains("""type="AUDIO_DEVICE_OUT_""")
                    if (isSelfClosing) {
                        if (isOut) blocks += line
                        i++
                        continue
                    }
                    val end = ((i + 1)..lines.lastIndex).firstOrNull { lines[it].contains("</devicePort>") } ?: i
                    if (isOut) {
                        blocks += lines.subList(i, end + 1).joinToString("\n")
                    }
                    i = end + 1
                    continue
                }
                i++
            }
        }
        return blocks
    }

    private fun extractPalMappings(resourceManagerXmlSamples: List<String>): Map<PcmOutputRoute, PalDeviceMapping> {
        val result = LinkedHashMap<PcmOutputRoute, PalDeviceMapping>()
        val idRegex = Regex("""<id>([^<]+)</id>""")
        val beRegex = Regex("""<back_end_name>([^<]+)</back_end_name>""")
        val bitRegex = Regex("""<bit_width>\s*([0-9]+)\s*</bit_width>""")
        val rateRegex = Regex("""<samplerate>\s*([0-9]+)\s*</samplerate>""")

        for (xml in resourceManagerXmlSamples) {
            val lines = xml.lines()
            var i = 0
            while (i < lines.size) {
                if (!lines[i].contains("<out-device>")) {
                    i++
                    continue
                }
                val end = ((i + 1)..lines.lastIndex).firstOrNull { lines[it].contains("</out-device>") } ?: i
                val block = lines.subList(i, end + 1).joinToString("\n")
                val id = idRegex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
                val be = beRegex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
                val xmlBit = bitRegex.find(block)?.groupValues?.get(1)?.toIntOrNull()
                val xmlRate = rateRegex.find(block)?.groupValues?.get(1)?.toIntOrNull()
                val route = when (id) {
                    "PAL_DEVICE_OUT_SPEAKER" -> PcmOutputRoute.SPEAKER
                    "PAL_DEVICE_OUT_WIRED_HEADPHONE", "PAL_DEVICE_OUT_WIRED_HEADSET" -> PcmOutputRoute.WIRED
                    "PAL_DEVICE_OUT_USB_DEVICE", "PAL_DEVICE_OUT_USB_HEADSET" -> PcmOutputRoute.USB
                    else -> null
                }
                if (route != null && be.isNotEmpty() && route !in result) {
                    result[route] = PalDeviceMapping(route, be, xmlBit, xmlRate)
                }
                i = end + 1
            }
        }
        return result
    }

    private fun findProbeByBackend(
        probes: List<KernelPcmProbeEntry>,
        backEndName: String,
    ): KernelPcmProbeEntry? {
        return probes.firstOrNull { probe ->
            probe.pcmName.startsWith(backEndName, ignoreCase = true)
        }
    }

    private fun buildFromKernelProbe(
        route: PcmOutputRoute,
        probe: KernelPcmProbeEntry,
        mapping: PalDeviceMapping,
        playbackFloatSupported: Boolean,
        overrideConfidence: PcmProofConfidence = PcmProofConfidence.KERNEL_BE_PROVEN,
    ): PcmRouteCapability {
        val bits = buildList {
            add(BitDepthOption.STOCK)
            val fmts = probe.formats.map { it.uppercase() }.toSet()
            if ("S16_LE" in fmts || probe.bitsMax >= 16) add(BitDepthOption.BIT_16)
            if ("S24_LE" in fmts || "S24_3LE" in fmts || probe.bitsMax >= 24) add(BitDepthOption.BIT_24)
            if ("S32_LE" in fmts || probe.bitsMax >= 32) add(BitDepthOption.BIT_32)
            if (playbackFloatSupported) add(BitDepthOption.FLOAT)
        }
        val discreteSet = probe.discreteRates.toSet()
        val ratesHz = if (discreteSet.isNotEmpty()) {
            STANDARD_RATES.filter { it in discreteSet }
        } else {
            STANDARD_RATES.filter { it in probe.rateMin..probe.rateMax }
        }
        val rates = buildList {
            add(SampleRateOption.STOCK)
            for (hz in ratesHz) {
                SampleRateOption.entries.firstOrNull { it.hz == hz }?.let(::add)
            }
        }
        val maxBit = bits.filter { it != BitDepthOption.STOCK }.lastOrNull() ?: BitDepthOption.BIT_16
        val maxRate = rates.filter { it != SampleRateOption.STOCK }.lastOrNull() ?: SampleRateOption.HZ_48000
        return PcmRouteCapability(
            route = route,
            available = true,
            supportedBitDepths = bits,
            supportedSampleRates = rates,
            maxBitDepth = maxBit,
            maxSampleRate = maxRate,
            supportsNative441k = 44100 in ratesHz,
            confidence = overrideConfidence,
            evidenceSummary = "${probe.pcmDeviceId} (${mapping.backEndName}) max ${maxRate.hz ?: 48000} Hz",
            mappedBackendName = mapping.backEndName,
            mappedPcmDevice = probe.pcmDeviceId,
            currentXmlBitDepth = mapping.xmlBitDepth,
            currentXmlSampleRate = mapping.xmlSampleRate,
            wireFormats = probe.formats,
        )
    }

    private fun buildFromUsbDescriptors(
        descriptors: List<UsbDacStreamDescriptor>,
        mapping: PalDeviceMapping?,
        hostProbe: KernelPcmProbeEntry?,
        playbackFloatSupported: Boolean,
    ): PcmRouteCapability {
        // Host ceiling keeps saved Hi-Res USB preferences intact even when a 16/48 dongle is plugged in.
        val hostBits = buildList {
            add(BitDepthOption.STOCK)
            add(BitDepthOption.BIT_16)
            if (hostProbe == null || hostProbe.bitsMax >= 24) add(BitDepthOption.BIT_24)
            if (hostProbe == null || hostProbe.bitsMax >= 32) add(BitDepthOption.BIT_32)
            if (playbackFloatSupported) add(BitDepthOption.FLOAT)
        }
        val hostRatesHz = if (hostProbe != null && hostProbe.discreteRates.isNotEmpty()) {
            STANDARD_RATES.filter { it in hostProbe.discreteRates }
        } else if (hostProbe != null && hostProbe.rateMax > 0) {
            STANDARD_RATES.filter { it in hostProbe.rateMin..hostProbe.rateMax }
        } else {
            STANDARD_RATES
        }
        val hostRates = buildList {
            add(SampleRateOption.STOCK)
            for (hz in hostRatesHz) {
                SampleRateOption.entries.firstOrNull { it.hz == hz }?.let(::add)
            }
        }
        val hostMaxBit = hostBits.filter { it != BitDepthOption.STOCK }.lastOrNull() ?: BitDepthOption.BIT_32
        val hostMaxRate = hostRates.filter { it != SampleRateOption.STOCK }.lastOrNull() ?: SampleRateOption.HZ_384000

        // Connected DAC actual descriptor limits (runtime display only)
        val allFormats = descriptors.flatMap { it.formats }.distinct()
        val allRates = descriptors.flatMap { it.rates }.distinct().sorted()
        val fmtsUp = allFormats.map { it.uppercase() }
        val connMaxBit = when {
            fmtsUp.any { it.contains("S32") } -> BitDepthOption.BIT_32
            fmtsUp.any { it.contains("S24") } -> BitDepthOption.BIT_24
            else -> BitDepthOption.BIT_16
        }
        val connMaxRate = STANDARD_RATES
            .filter { it in allRates }
            .lastOrNull()
            ?.let { hz -> SampleRateOption.entries.firstOrNull { it.hz == hz } }
            ?: SampleRateOption.HZ_48000
        val cardLabel = descriptors.firstOrNull()?.cardName?.ifBlank { "USB DAC" } ?: "USB DAC"
        return PcmRouteCapability(
            route = PcmOutputRoute.USB,
            available = true,
            supportedBitDepths = hostBits,
            supportedSampleRates = hostRates,
            maxBitDepth = hostMaxBit,
            maxSampleRate = hostMaxRate,
            supportsNative441k = 44100 in allRates,
            confidence = PcmProofConfidence.USB_DESCRIPTOR_PROVEN,
            evidenceSummary = "$cardLabel (${connMaxBit.bitWidth ?: "16"}-bit / ${connMaxRate.hz ?: 48000} Hz) · host ${hostMaxRate.hz ?: 384000} Hz",
            mappedBackendName = mapping?.backEndName ?: "USB_AUDIO-RX",
            mappedPcmDevice = descriptors.firstOrNull()?.let { "card${it.cardId}" }.orEmpty(),
            currentXmlBitDepth = mapping?.xmlBitDepth,
            currentXmlSampleRate = mapping?.xmlSampleRate,
            wireFormats = allFormats,
            connectedDeviceName = cardLabel,
            connectedMaxBitDepth = connMaxBit,
            connectedMaxSampleRate = connMaxRate,
        )
    }

    private fun buildFromLegacyOrPolicy(
        route: PcmOutputRoute,
        mapping: PalDeviceMapping?,
        alsaEnums: List<String>,
        playbackXmlBlocks: List<String>,
        resourceManagerXmlSamples: List<String>,
        backendConfXmlSamples: List<String>,
        platformInfoXmlSamples: List<String>,
        playbackFloatSupported: Boolean,
    ): PcmRouteCapability? {
        val hasAnySource = alsaEnums.isNotEmpty() ||
            playbackXmlBlocks.isNotEmpty() ||
            resourceManagerXmlSamples.isNotEmpty() ||
            backendConfXmlSamples.isNotEmpty() ||
            platformInfoXmlSamples.isNotEmpty()

        val hasEnumProof = alsaEnums.any {
            it.equals("S32_LE", ignoreCase = true) ||
                it.equals("S24_LE", ignoreCase = true) ||
                it.startsWith("KHZ_", ignoreCase = true)
        }
        val combinedXml = (playbackXmlBlocks + resourceManagerXmlSamples + backendConfXmlSamples + platformInfoXmlSamples)
            .joinToString("\n")
        val enumText = alsaEnums.joinToString(" ")

        val has32 = if (!hasAnySource) {
            true
        } else {
            EXACT_32BIT_TOKEN_REGEX.containsMatchIn(combinedXml) ||
                EXACT_32BIT_TOKEN_REGEX.containsMatchIn(enumText)
        }
        val has24 = if (!hasAnySource) {
            true
        } else {
            EXACT_24BIT_TOKEN_REGEX.containsMatchIn(combinedXml) ||
                EXACT_24BIT_TOKEN_REGEX.containsMatchIn(enumText) ||
                has32
        }

        val xmlRates = LinkedHashSet<Int>()
        for (block in playbackXmlBlocks) {
            SAMPLING_RATES_ATTR_REGEX.findAll(block).forEach { m ->
                RATE_NUM_REGEX.findAll(m.groupValues[1]).forEach { rm ->
                    rm.groupValues[1].toIntOrNull()?.let { xmlRates += it }
                }
            }
        }
        val enumRates = LinkedHashSet<Int>()
        for (e in alsaEnums) {
            when {
                e.equals("KHZ_44P1", ignoreCase = true) -> enumRates += 44100
                e.equals("KHZ_48", ignoreCase = true) -> enumRates += 48000
                e.equals("KHZ_96", ignoreCase = true) -> enumRates += 96000
                e.equals("KHZ_192", ignoreCase = true) -> enumRates += 192000
                e.equals("KHZ_384", ignoreCase = true) -> enumRates += 384000
            }
        }
        val detectedRates = xmlRates + enumRates
        val supports192 = !hasAnySource || 192000 in detectedRates
        val supports384 = !hasAnySource || 384000 in detectedRates

        val bits = buildList {
            add(BitDepthOption.STOCK)
            add(BitDepthOption.BIT_16)
            if (has24) add(BitDepthOption.BIT_24)
            if (has32) add(BitDepthOption.BIT_32)
            if (playbackFloatSupported) add(BitDepthOption.FLOAT)
        }
        val rates = buildList {
            add(SampleRateOption.STOCK)
            add(SampleRateOption.HZ_44100)
            add(SampleRateOption.HZ_48000)
            add(SampleRateOption.HZ_96000)
            if (supports192) add(SampleRateOption.HZ_192000)
            if (supports384) add(SampleRateOption.HZ_384000)
        }
        val confidence = when {
            hasEnumProof -> PcmProofConfidence.ALSA_ENUM_PROVEN
            hasAnySource -> PcmProofConfidence.HAL_POLICY_PROVEN
            else -> PcmProofConfidence.FE_GENERIC_UNVERIFIED
        }
        val maxBit = bits.filter { it != BitDepthOption.STOCK }.lastOrNull() ?: BitDepthOption.BIT_16
        val maxRate = rates.filter { it != SampleRateOption.STOCK }.lastOrNull() ?: SampleRateOption.HZ_48000
        return PcmRouteCapability(
            route = route,
            available = true,
            supportedBitDepths = bits,
            supportedSampleRates = rates,
            maxBitDepth = maxBit,
            maxSampleRate = maxRate,
            supportsNative441k = true,
            confidence = confidence,
            evidenceSummary = mapping?.backEndName.orEmpty().ifBlank { confidence.name },
            mappedBackendName = mapping?.backEndName.orEmpty(),
            mappedPcmDevice = "",
            currentXmlBitDepth = mapping?.xmlBitDepth,
            currentXmlSampleRate = mapping?.xmlSampleRate,
        )
    }
}
