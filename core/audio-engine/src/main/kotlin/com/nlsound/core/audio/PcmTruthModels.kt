package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class PcmOutputRoute {
    WIRED,
    SPEAKER,
    USB,
}

@Serializable
enum class PcmProofConfidence {
    /** Directly verified via kernel ALSA SNDRV_PCM_IOCTL_HW_REFINE on the mapped Back-End PCM device. */
    KERNEL_BE_PROVEN,
    /** Directly verified via USB Audio Class descriptor in /proc/asound/cardX/stream*. */
    USB_DESCRIPTOR_PROVEN,
    /** Verified via Back-End ALSA tinymix ENUM controls (legacy Q6ASM/Q6AFE DPCM). */
    ALSA_ENUM_PROVEN,
    /** Verified via playback HAL/policy XML definitions only (no kernel probe hit). */
    HAL_POLICY_PROVEN,
    /** Generic/dummy DAI or front-end only — cannot prove physical hardware ceiling. */
    FE_GENERIC_UNVERIFIED,
}

@Serializable
data class KernelPcmProbeEntry(
    val card: Int,
    val device: Int,
    val pcmName: String,
    val status: String,
    val rateMin: Int = 0,
    val rateMax: Int = 0,
    val bitsMin: Int = 0,
    val bitsMax: Int = 0,
    val channelsMax: Int = 0,
    val formats: List<String> = emptyList(),
    val discreteRates: List<Int> = emptyList(),
) {
    val pcmDeviceId: String get() = "pcmC${card}D${device}p"
    val isOk: Boolean get() = status == "OK"
    val isBusy: Boolean get() = status == "BUSY"
    val isDummyDai: Boolean get() = pcmName.contains("snd-soc-dummy-dai", ignoreCase = true)
}

@Serializable
data class UsbDacStreamDescriptor(
    val cardId: Int,
    val cardName: String,
    val formats: List<String> = emptyList(),
    val rates: List<Int> = emptyList(),
)

@Serializable
data class PcmRouteCapability(
    val route: PcmOutputRoute,
    val available: Boolean = true,
    val supportedBitDepths: List<BitDepthOption>,
    val supportedSampleRates: List<SampleRateOption>,
    val maxBitDepth: BitDepthOption,
    val maxSampleRate: SampleRateOption,
    val supportsNative441k: Boolean = true,
    val confidence: PcmProofConfidence,
    val evidenceSummary: String = "",
    val mappedBackendName: String = "",
    val mappedPcmDevice: String = "",
    val currentXmlBitDepth: Int? = null,
    val currentXmlSampleRate: Int? = null,
    val wireFormats: List<String> = emptyList(),
    val connectedDeviceName: String? = null,
    val connectedMaxBitDepth: BitDepthOption? = null,
    val connectedMaxSampleRate: SampleRateOption? = null,
)

@Serializable
data class PcmTruthReport(
    val routes: Map<PcmOutputRoute, PcmRouteCapability> = emptyMap(),
    val playbackFloatSupported: Boolean = false,
    val probedPcmCount: Int = 0,
    val busyFallbackCount: Int = 0,
    val rawProbes: List<KernelPcmProbeEntry> = emptyList(),
) {
    fun route(route: PcmOutputRoute): PcmRouteCapability? = routes[route]

    fun effectiveBitDepth(requested: BitDepthOption, route: PcmOutputRoute): BitDepthOption {
        if (requested == BitDepthOption.STOCK) return BitDepthOption.STOCK
        val cap = routes[route]
        if (cap == null) {
            return if (requested == BitDepthOption.FLOAT && !playbackFloatSupported) {
                BitDepthOption.BIT_32
            } else {
                requested
            }
        }
        val allowed = cap.supportedBitDepths.filter { it != BitDepthOption.STOCK }
        if (requested in allowed) return requested
        val targetRank = bitDepthRank(requested)
        return allowed
            .filter { bitDepthRank(it) <= targetRank }
            .maxByOrNull { bitDepthRank(it) }
            ?: BitDepthOption.STOCK
    }

    fun effectiveSampleRate(requested: SampleRateOption, route: PcmOutputRoute): SampleRateOption {
        if (requested == SampleRateOption.STOCK) return SampleRateOption.STOCK
        val targetHz = requested.hz ?: return SampleRateOption.STOCK
        val cap = routes[route] ?: return requested
        val allowed = cap.supportedSampleRates.filter { it != SampleRateOption.STOCK && it.hz != null }
        if (requested in allowed) return requested
        return allowed
            .filter { (it.hz ?: 0) < targetHz }
            .maxByOrNull { it.hz ?: 0 }
            ?: SampleRateOption.STOCK
    }

    fun isClampedBitDepth(requested: BitDepthOption, route: PcmOutputRoute): Boolean {
        if (requested == BitDepthOption.STOCK) return false
        return effectiveBitDepth(requested, route) != requested
    }

    fun isClampedSampleRate(requested: SampleRateOption, route: PcmOutputRoute): Boolean {
        if (requested == SampleRateOption.STOCK) return false
        return effectiveSampleRate(requested, route) != requested
    }

    /** Runtime effective bit depth accounting for a currently plugged-in USB DAC (never overwrites user config). */
    fun runtimeBitDepthFor(requested: BitDepthOption, route: PcmOutputRoute): BitDepthOption {
        val base = effectiveBitDepth(requested, route)
        if (base == BitDepthOption.STOCK) return BitDepthOption.STOCK
        val connMax = routes[route]?.connectedMaxBitDepth ?: return base
        return if (bitDepthRank(base) > bitDepthRank(connMax)) connMax else base
    }

    /** Runtime effective sample rate accounting for a currently plugged-in USB DAC (never overwrites user config). */
    fun runtimeSampleRateFor(requested: SampleRateOption, route: PcmOutputRoute): SampleRateOption {
        val base = effectiveSampleRate(requested, route)
        if (base == SampleRateOption.STOCK) return SampleRateOption.STOCK
        val connMax = routes[route]?.connectedMaxSampleRate ?: return base
        val baseHz = base.hz ?: return base
        val connHz = connMax.hz ?: return base
        return if (baseHz > connHz) connMax else base
    }

    fun overallSupportedBitDepths(): List<BitDepthOption> {
        val available = routes.values.filter { it.available }
        if (available.isEmpty()) {
            return buildList {
                add(BitDepthOption.STOCK)
                add(BitDepthOption.BIT_16)
                add(BitDepthOption.BIT_24)
                add(BitDepthOption.BIT_32)
                if (playbackFloatSupported) add(BitDepthOption.FLOAT)
            }
        }
        val union = available.flatMap { it.supportedBitDepths }.toSet()
        return CANONICAL_BIT_DEPTHS.filter { it == BitDepthOption.STOCK || it in union }
    }

    fun overallSupportedSampleRates(): List<SampleRateOption> {
        val available = routes.values.filter { it.available }
        if (available.isEmpty()) {
            return CANONICAL_SAMPLE_RATES
        }
        val union = available.flatMap { it.supportedSampleRates }.toSet()
        return CANONICAL_SAMPLE_RATES.filter { it == SampleRateOption.STOCK || it in union }
    }

    companion object {
        private val CANONICAL_BIT_DEPTHS = listOf(
            BitDepthOption.STOCK,
            BitDepthOption.BIT_16,
            BitDepthOption.BIT_24,
            BitDepthOption.BIT_32,
            BitDepthOption.FLOAT,
        )
        private val CANONICAL_SAMPLE_RATES = listOf(
            SampleRateOption.STOCK,
            SampleRateOption.HZ_44100,
            SampleRateOption.HZ_48000,
            SampleRateOption.HZ_96000,
            SampleRateOption.HZ_192000,
            SampleRateOption.HZ_384000,
        )

        private fun bitDepthRank(opt: BitDepthOption): Int = when (opt) {
            BitDepthOption.STOCK -> 0
            BitDepthOption.BIT_16 -> 16
            BitDepthOption.BIT_24 -> 24
            BitDepthOption.BIT_32 -> 32
            BitDepthOption.FLOAT -> 33
        }
    }
}
