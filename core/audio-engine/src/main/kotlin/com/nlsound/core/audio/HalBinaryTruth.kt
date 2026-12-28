package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class HalArchitecture {
    PAL_ARSPF,
    LEGACY_TINYHAL,
    AIDL_CORE_HAL,
    MEDIATEK_AURISYS,
    EXYNOS_ABOX,
    UNKNOWN,
}

@Serializable
data class HalBinaryTruthReport(
    val isComplete: Boolean = false,
    val architecture: HalArchitecture = HalArchitecture.UNKNOWN,
    val scannedLibraries: List<String> = emptyList(),
    val aliveKeys: Set<String> = emptySet(),
    val halSupportsPlaybackFloat: Boolean? = null,
    val palReadsOdmEtc: Boolean? = null,
    val hasFeatureAudioPro: Boolean? = null,
    val hasDolbyStack: Boolean? = null,
    val dolbySwDapLibraryPath: String? = null,
    val dolbySwDapMaxSampleRateHz: Int? = null,
    val dolbyIsHardwareOnly: Boolean = false,
) {
    /** Fail-open when HAL scan has not completed so legacy/unscanned ROMs keep full behavior. */
    fun isKeyAlive(key: String): Boolean = !isComplete || key in aliveKeys

    val effectiveDolbySwMaxSampleRateHz: Int?
        get() = when {
            dolbyIsHardwareOnly -> null
            dolbySwDapMaxSampleRateHz != null -> dolbySwDapMaxSampleRateHz
            hasDolbyStack == true -> DolbySampleRateProbe.DEFAULT_SW_DAP_MAX_SAMPLE_RATE_HZ
            else -> null
        }

    val readsIoPolicyConf: Boolean
        get() = !isComplete || "audio_io_policy.conf" in aliveKeys || "audio_output_policy.conf" in aliveKeys

    val readsAudioConfigsXml: Boolean
        get() = !isComplete || "audio_configs.xml" in aliveKeys || "audio_configs" in aliveKeys
}

/**
 * Cross-vendor dictionary of XML/conf keys and parser tokens verified directly inside live
 * audio HAL shared libraries (Qualcomm PAL/AR-SPF, legacy 32/64-bit TinyHAL, AIDL Core HAL,
 * MediaTek Aurisys, and Exynos ABOX).
 */
object HalBinaryTruthCatalog {

    const val SCHEMA_VERSION = 1

    /**
     * Exact values accepted by `libar-pal.so` (`ResourceManager::setNativeAudioParams`).
     */
    val NATIVE_AUDIO_MODE_ENABLED_VALUES: Set<String> = setOf(
        "true",
        "src",
        "multiple_mix_codec",
        "multiple_mix_dsp",
    )

    val PROBE_KEYS: List<String> = listOf(
        // PAL / resourcemanager*.xml
        "hifi_filter",
        "native_audio_mode",
        "max_nonTunnel_sessions",
        "fractional_sr",
        "native_audio_44.1k_support",
        "bit_perfect_supported",
        "usb_output_direct_pcm",
        "usb_offload_burst_mode",
        "true_32_bit",
        "dsp_bit_width",
        "lowbattery_speaker_profile_support",
        "speaker_battery_monitor",
        "mute_speaker_enable",
        "support_smartpa_pm",
        "power_analysis_enable",
        "logging_level",
        "vbat_enabled",
        "bat_to_dblvl_map",
        // Legacy Qualcomm audio_configs.xml / audio_platform_info.xml / audio_io_policy.conf
        "audio_configs.xml",
        "audio_configs",
        "audio_io_policy.conf",
        "audio_output_policy.conf",
        "audio_platform_info",
        "hifi_audio_enabled",
        "extn_resampler",
        "extn_flac_decoder",
        "extn_compress_format",
        "pcm_offload_enabled_16",
        "pcm_offload_enabled_24",
        "pcm_offload_enabled_32",
        "a2dp_offload_enabled",
        "flac_offload_enabled",
        "alac_offload_enabled",
        "ape_offload_enabled",
        "vorbis_offload_enabled",
        "aac_adts_offload_enabled",
        "qti_flac_decoder",
        "keep_alive_enabled",
        "custom_stereo_enabled",
        "audio_extn_formats_enabled",
        "ext_spkr_enabled",
        "ext_spkr_tfa_enabled",
        "audio.offload.min.duration.secs",
        "audio.offload.video",
        "vendor.audio.av.streaming.offload.enable",
        "vendor.audio.offload.track.enable",
        "vendor.audio.offload.multiple.enabled",
        "vendor.audio.offload.gapless.enabled",
        "vendor.audio.use.sw.alac.decoder",
        "vendor.audio.use.sw.ape.decoder",
        "vendor.audio.parser.ip.buffer.size",
        // MediaTek Aurisys / AudioParamOptions
        "MTK_BESLOUDNESS_SUPPORT",
        "MTK_AURISYS_FRAMEWORK_SUPPORT",
        "MTK_HIFIAUDIO_SUPPORT",
        "MTK_A2DP_OFFLOAD_SUPPORT",
        "Audio_Speaker_class_Switch",
        "mtk_bessound",
        "mtk_iir",
        // General PCM / format tokens
        "AUDIO_FORMAT_PCM_FLOAT",
        "PAL_AUDIO_FMT_PCM_FLOAT",
        "/odm/etc",
    )

    private val probeKeyBytes: List<Pair<String, ByteArray>> by lazy {
        PROBE_KEYS.map { it to it.toByteArray(Charsets.US_ASCII) }
    }

    fun scanBytesForKeys(bytes: ByteArray, keys: Collection<String> = PROBE_KEYS): Set<String> {
        if (bytes.isEmpty() || keys.isEmpty()) return emptySet()
        val found = LinkedHashSet<String>()
        val targets = if (keys === PROBE_KEYS) {
            probeKeyBytes
        } else {
            keys.map { it to it.toByteArray(Charsets.US_ASCII) }
        }
        for ((key, needle) in targets) {
            if (indexOfBytes(bytes, needle) >= 0) {
                found += key
            }
        }
        return found
    }

    fun classifyArchitecture(scannedLibNames: List<String>): HalArchitecture {
        val lower = scannedLibNames.map { it.lowercase() }
        return when {
            lower.any { it.contains("libar-pal") } -> HalArchitecture.PAL_ARSPF
            lower.any { it.contains("libaudiocorehal") } -> HalArchitecture.AIDL_CORE_HAL
            lower.any { it.contains("mtk") || it.contains("aurisys") || it.startsWith("audio.primary.mt") } ->
                HalArchitecture.MEDIATEK_AURISYS
            lower.any { it.contains("abox") || it.contains("exynos") || it.contains("s5e") } ->
                HalArchitecture.EXYNOS_ABOX
            lower.any { it.startsWith("audio.primary.") } -> HalArchitecture.LEGACY_TINYHAL
            else -> HalArchitecture.UNKNOWN
        }
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        val first = needle[0]
        val limit = haystack.size - needle.size
        var i = 0
        while (i <= limit) {
            if (haystack[i] == first) {
                var j = 1
                while (j < needle.size && haystack[i + j] == needle[j]) j++
                if (j == needle.size) return i
            }
            i++
        }
        return -1
    }
}
