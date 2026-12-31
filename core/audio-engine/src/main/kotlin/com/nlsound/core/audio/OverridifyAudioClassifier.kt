package com.nlsound.core.audio

/**
 * High-level audio subcategory used by the Overridify Center UI to group verified
 * and live system properties without device-specific hardcoding.
 */
enum class AudioPropSubcategory {
    DOLBY,
    HAL_DSP,
    VENDOR_OEM,
    BLUETOOTH,
    VOICE_MIC,
}

data class BatchPropInputLine(
    val rawLine: String,
    val key: String,
    val proposedValue: String?,
)

/**
 * Zero-hardcode classifier for Android audio system properties.
 * Matches both broad vendor/OEM property naming conventions and properties whose
 * binary hits come from live audio/DSP/Bluetooth ELF or DEX components.
 */
object OverridifyAudioClassifier {

    private val VALID_KEY_REGEX = Regex("""^[a-zA-Z0-9_.-]{2,128}$""")

    private val EXCLUDED_PREFIXES = listOf(
        "init.svc.",
        "init.svc_debug_pid.",
        "ro.boottime.",
        "cache_key.",
    )

    private val NOISE_MARKERS = listOf(
        "dolby_vision",
        "dolbyvision",
        "dolbyv.",
        "dumpyuv",
        "downscale",
        "overlayts",
        "c2fence",
        "swidk",
        "sync.output",
        "decoder.dump",
        "encoder.dump",
        "colormanager.dolby",
        "camera.",
        "vendor.camera",
        "persist.camera",
        "display.hdr",
        "vendor.display",
        "surfaceflinger",
    )

    private val AUDIO_KEY_REGEX = Regex(
        """audio|sound|media_vol|vol_steps|safemedia|aaudio|oboe|spatial|resampler|offload|flac|alac|dsd|pcm|aac_drc|drc|limiter|compander|soundtrigger|ultrasound|usnd|musicfx|voip|voice|fluence|mic|speaker|headphone|headset|earpiece|hifi|bitperfect|bit_perfect|direct_pcm|(?<=^|\.)af\.|qahw|acdb|wcd|wsa|lpass|smartpa|tfa98|tas25|tas27|aw88|awinic|cs35|cs43|cirrus|es9|ak43|sia81|besloudness|aurisys|abox|dolby|dax|dap|dlb|dirac|misound|mi_sound|harman|dts|waves|maxxaudio|oreality|holosound|holoaudio|soundalive|uhq|adaptsound|dsee|histen|deepfield|bluetooth|btstack|btaudio|a2dp|leaudio|le_audio|ldac|lhdc|aptx|lc3|ble_audio|hfp|sco|tws|binaural|vbat|equalizer|reverb|bass|agm|ar_spf|pal\.|tinyalsa|tinymix""",
        RegexOption.IGNORE_CASE,
    )

    private val AUDIO_BINARY_REGEX = Regex(
        """audio|soundfx|libar-pal|libagm|libacdb|libtinyalsa|libqcompostproc|libvolumelistener|libqc2audio|libswdap|libhwdap|libdlb|dolby|dirac|misound|oreality|holoaudio|bluetooth|btaudio|a2dp|libaaudio|libaurisys|besloudness|abox|soundtrigger|smartpa|aw88|tfa98|cs35|tas25|musicfx|mediaserver|audioserver|audiopolicy|audioflinger""",
        RegexOption.IGNORE_CASE,
    )

    private val BLUETOOTH_REGEX = Regex(
        """bluetooth|btstack|btaudio|a2dp|leaudio|le_audio|ldac|lhdc|aptx|lc3|ble_audio|hfp|sco|tws|binaural""",
        RegexOption.IGNORE_CASE,
    )

    private val VOICE_MIC_REGEX = Regex(
        """fluence|voip|voice|mic|soundtrigger|ultrasound|usnd|capture|ecns|dmic|amic|aec|ns\.""",
        RegexOption.IGNORE_CASE,
    )

    private val DOLBY_KEY_REGEX = Regex(
        """dolby|dax|(?:^|[._-])(?:dap|dlb)(?:[._-]|$)""",
        RegexOption.IGNORE_CASE,
    )

    private val DOLBY_BINARY_REGEX = Regex(
        """dolby|dax|libswdap|libhwdap|libdlb""",
        RegexOption.IGNORE_CASE,
    )

    private val VENDOR_OEM_REGEX = Regex(
        """dirac|misound|mi_sound|harman|dts|waves|maxxaudio|oreality|holosound|holoaudio|oplus|oppo|oneplus|xiaomi|miui|soundalive|uhq|adaptsound|dsee|histen|deepfield|vivo|huawei|honor|moto|asus|rog|sony|samsung|nothing|nubia|meizu""",
        RegexOption.IGNORE_CASE,
    )

    private val GETPROP_LINE_REGEX = Regex("""^\[([^\]]+)\]:\s*\[(.*)\]$""")
    private val RESETPROP_LINE_REGEX = Regex("""^(?:resetprop|setprop)(?:\s+-[a-zA-Z]+)*\s+(\S+)(?:\s+(.*))?$""")

    fun isValidPropertyKey(key: String): Boolean {
        val k = key.trim()
        if (!VALID_KEY_REGEX.matches(k)) return false
        if (k.startsWith('.') || k.endsWith('.') || k.contains("..")) return false
        return true
    }

    fun isNoiseProperty(key: String): Boolean {
        val low = key.lowercase()
        if (EXCLUDED_PREFIXES.any { low.startsWith(it) }) return true
        return NOISE_MARKERS.any { low.contains(it) }
    }

    fun isAudioBinaryHit(hit: PropBinaryHit): Boolean =
        AUDIO_BINARY_REGEX.containsMatchIn(hit.binaryPath)

    fun isAudioProperty(key: String, entry: PropTruthEntry? = null): Boolean {
        if (key.isBlank() || isNoiseProperty(key)) return false
        if (key in SystemPropCatalog.allCandidateKeys()) return true
        if (AUDIO_KEY_REGEX.containsMatchIn(key)) return true
        return entry?.hits?.any(::isAudioBinaryHit) == true
    }

    fun isDolbyProperty(key: String, entry: PropTruthEntry? = null): Boolean {
        if (key.isBlank() || isNoiseProperty(key)) return false
        if (DOLBY_KEY_REGEX.containsMatchIn(key)) return true
        return entry?.hits?.any { DOLBY_BINARY_REGEX.containsMatchIn(it.binaryPath) } == true
    }

    fun classifyAudioSubcategory(
        key: String,
        entry: PropTruthEntry? = null,
    ): AudioPropSubcategory {
        if (isDolbyProperty(key, entry)) {
            return AudioPropSubcategory.DOLBY
        }
        if (BLUETOOTH_REGEX.containsMatchIn(key) ||
            entry?.hits?.any { BLUETOOTH_REGEX.containsMatchIn(it.binaryPath) } == true
        ) {
            return AudioPropSubcategory.BLUETOOTH
        }
        if (VOICE_MIC_REGEX.containsMatchIn(key)) {
            return AudioPropSubcategory.VOICE_MIC
        }
        if (VENDOR_OEM_REGEX.containsMatchIn(key) ||
            entry?.hits?.any { p ->
                val path = p.binaryPath
                path.startsWith("/odm/") || path.startsWith("/my_") || path.startsWith("/product/")
            } == true
        ) {
            return AudioPropSubcategory.VENDOR_OEM
        }
        return AudioPropSubcategory.HAL_DSP
    }

    /**
     * Parses pasted property lists (`key=value`, `getprop` output `[key]: [value]`,
     * `resetprop`/`setprop` shell lines, or bare property names). Duplicate keys keep the last entry.
     */
    fun parseBatchPropInput(rawText: String): List<BatchPropInputLine> {
        val byKey = LinkedHashMap<String, BatchPropInputLine>()
        for (rawLine in rawText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            val getpropMatch = GETPROP_LINE_REGEX.matchEntire(line)
            if (getpropMatch != null) {
                val key = getpropMatch.groupValues[1].trim()
                val value = getpropMatch.groupValues[2].trim()
                if (isValidPropertyKey(key)) {
                    byKey[key] = BatchPropInputLine(rawLine = line, key = key, proposedValue = value)
                }
                continue
            }

            val cmdMatch = RESETPROP_LINE_REGEX.matchEntire(line)
            if (cmdMatch != null) {
                val key = cmdMatch.groupValues[1].trim().trim('"', '\'')
                val valueRaw = cmdMatch.groupValues[2].trim().trim('"', '\'')
                if (isValidPropertyKey(key)) {
                    byKey[key] = BatchPropInputLine(
                        rawLine = line,
                        key = key,
                        proposedValue = valueRaw.takeIf { it.isNotEmpty() },
                    )
                }
                continue
            }

            val eqIdx = line.indexOf('=')
            if (eqIdx > 0) {
                val key = line.substring(0, eqIdx).trim()
                val value = line.substring(eqIdx + 1).trim()
                if (isValidPropertyKey(key)) {
                    byKey[key] = BatchPropInputLine(rawLine = line, key = key, proposedValue = value)
                }
                continue
            }

            val bareKey = line.substringBefore(' ').trim()
            if (isValidPropertyKey(bareKey)) {
                byKey[bareKey] = BatchPropInputLine(rawLine = line, key = bareKey, proposedValue = null)
            }
        }
        return byKey.values.toList()
    }
}
