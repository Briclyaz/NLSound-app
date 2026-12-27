package com.nlsound.core.audio

import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

enum class PipelineNodeStage {
    SOURCE,
    AUDIO_FLINGER,
    DSP_EFFECTS,
    HAL_ALSA,
    OUTPUT,
}

enum class PipelineNodeHealth {
    OPTIMAL,
    ACTIVE,
    WARNING,
    IDLE,
}

data class AudioPipelineNode(
    val stage: PipelineNodeStage,
    val primaryMetric: String,
    val secondaryMetric: String,
    val health: PipelineNodeHealth,
    val branchTags: List<String> = emptyList(),
)

data class AudioPipelineSnapshot(
    val nodes: List<AudioPipelineNode>,
    val isPlaying: Boolean,
    val isBitPerfectClean: Boolean,
    val isResampling: Boolean,
    val outputDevice: AudioOutputDeviceType,
    val hasDolbyStack: Boolean = false,
    val isDirectAlsaBypass: Boolean = false,
)

/**
 * Pure DSP math & telemetry builders powering live infographics across Overview, Tuning, and Diagnostics.
 */
object InfographicMath {

    /**
     * 2nd-order Butterworth High-Pass Filter magnitude response (dB) at [freqHz] for cutoff [cutoffHz].
     * Used to render real mathematical HPF 25 Hz (stock) vs 4 Hz (patched) response curves.
     */
    fun butterworthHpfDb(freqHz: Float, cutoffHz: Float): Float {
        if (freqHz <= 0f || cutoffHz <= 0f) return -36f
        val ratio = cutoffHz / freqHz
        val mag = 1.0 / sqrt(1.0 + ratio.toDouble().pow(4.0))
        return (20.0 * log10(mag.coerceAtLeast(1e-4))).toFloat().coerceAtLeast(-24f)
    }

    /**
     * Generates logarithmic frequency sample points (2 Hz .. 200 Hz) for HPF response visualization.
     */
    fun generateHpfCurve(cutoffHz: Float, samples: Int = 48): List<Pair<Float, Float>> {
        val fMin = 2f
        val fMax = 200f
        val lnMin = ln(fMin)
        val lnMax = ln(fMax)
        return List(samples) { i ->
            val t = i.toFloat() / (samples - 1).toFloat()
            val f = kotlin.math.exp(lnMin + t * (lnMax - lnMin))
            f to butterworthHpfDb(f, cutoffHz)
        }
    }

    /**
     * Computes simulated patched volume curve from stock points when Volume Steps tweak is active.
     *
     * Uses the curve's own max index (not the global media table's max index) so a 1..100 headset
     * curve on a 160-step OPLUS ROM still receives its real 1..100 patch overrides instead of
     * silently returning an identical copy of stock.
     */
    fun computePatchedVolumeCurve(
        stockPoints: List<VolumeCurvePoint>,
        maxIndex: Int,
        isSpeaker: Boolean,
    ): List<VolumeCurvePoint> {
        if (stockPoints.isEmpty()) return emptyList()
        val curveMax = stockPoints.maxOf { it.stepIndex }.coerceAtLeast(1)
        return if (curveMax > 100) {
            stockPoints.map { pt ->
                if (pt.stepIndex == curveMax && pt.attenuationMillibels < 0) pt.copy(attenuationMillibels = 0)
                else pt
            }
        } else {
            val overrides = if (isSpeaker) {
                mapOf(1 to -5800, 20 to -4000, 60 to -1700, 100 to 0)
            } else {
                mapOf(1 to -6400, 33 to -3800, 66 to -1800, 100 to 0)
            }
            stockPoints.map { pt ->
                overrides[pt.stepIndex]?.let { pt.copy(attenuationMillibels = it) } ?: pt
            }
        }
    }

    /**
     * Piecewise-linear interpolation of attenuation in dB at normalized position [fraction] in `[0, 1]`
     * along a sorted [VolumeCurvePoint] curve (normalized by the curve's own max step index).
     */
    fun interpolateVolumeDb(
        points: List<VolumeCurvePoint>,
        fraction: Float,
    ): Float {
        if (points.isEmpty()) return 0f
        val sorted = points.sortedBy { it.stepIndex }
        if (sorted.size == 1) return sorted.first().attenuationDb
        val maxIdx = sorted.last().stepIndex.coerceAtLeast(1).toFloat()
        val x = fraction.coerceIn(0f, 1f) * maxIdx
        if (x <= sorted.first().stepIndex) return sorted.first().attenuationDb
        if (x >= sorted.last().stepIndex) return sorted.last().attenuationDb
        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (x <= b.stepIndex) {
                val span = (b.stepIndex - a.stepIndex).coerceAtLeast(1).toFloat()
                val t = ((x - a.stepIndex) / span).coerceIn(0f, 1f)
                return a.attenuationDb + (b.attenuationDb - a.attenuationDb) * t
            }
        }
        return sorted.last().attenuationDb
    }

    fun buildAudioPipeline(
        diag: DiagnosticsSnapshot,
        dolbyDetected: Boolean,
        dolbyEnabled: Boolean,
        dolbyProfileLabel: String,
        dolbyBroken: Boolean = false,
        dolbyDegraded: Boolean = false,
        codecLabel: String = "",
        ampLabel: String = "",
        dolbyPresentOnDevice: Boolean = dolbyDetected,
    ): AudioPipelineSnapshot {
        val af = diag.audioFlinger
        val primary = af.primaryThread
        val activeTrack = primary?.tracks?.firstOrNull { it.isActive }
            ?: af.threads.asSequence().flatMap { it.tracks.asSequence() }.firstOrNull { it.isActive }
        val hwStream = diag.streams.firstOrNull { it.isDirectBypass && it.source != "AudioFlinger" }
            ?: diag.streams.firstOrNull { it.source == "USB DAC" }
            ?: diag.streams.firstOrNull { it.source != "AudioFlinger" }

        val afStreaming = af.isPlaybackActive || activeTrack != null
        val isDirectAlsaBypass = hwStream != null && (hwStream.isDirectBypass || !afStreaming)
        val hasDolbyStack = dolbyPresentOnDevice || dolbyDetected || af.hasDolbyEffect

        if (hwStream != null && (hwStream.isDirectBypass || !afStreaming)) {
            val halRate = hwStream.sampleRate.takeIf { it != "-" }?.let { formatRateString(it) } ?: "—"
            val halFmt = hwStream.format.takeIf { it != "-" } ?: "—"
            val directApp = hwStream.ownerApp.ifBlank {
                HardwareNameFormatter.humanizePackageName(hwStream.ownerPackage)
            }
            val srcPrimary = directApp.ifBlank { halRate }
            val srcSecondary = if (directApp.isNotBlank()) {
                listOf(halRate, halFmt).filter { it.isNotBlank() && it != "—" }.joinToString(" · ").ifBlank { "Direct ALSA" }
            } else {
                halFmt
            }
            val srcTags = buildList {
                if (directApp.isNotBlank() && halRate != "—") add(halRate)
                if (halFmt != "—") add(halFmt)
                add(hwStream.source)
            }
            val cleanCodec = HardwareNameFormatter.normalizeChipToken(codecLabel).ifBlank { codecLabel }
            val halTags = buildList {
                if (cleanCodec.isNotBlank() && hwStream.source != "USB DAC") add(cleanCodec)
                add(hwStream.source)
            }
            val outDevice = when {
                hwStream.source == "USB DAC" -> AudioOutputDeviceType.USB_DAC
                diag.bluetooth.isConnected -> AudioOutputDeviceType.BLUETOOTH_A2DP
                else -> primary?.outputDevice ?: AudioOutputDeviceType.SPEAKER
            }
            val outPrimary = when {
                diag.bluetooth.isConnected -> diag.bluetooth.codecName.ifBlank { "A2DP" }
                else -> outDevice.name
            }
            val outSecondary = hwStream.channels.takeIf { it.isNotBlank() && it != "-" } ?: "—"
            val cleanAmp = HardwareNameFormatter.normalizeChipToken(ampLabel).ifBlank { ampLabel }
            val outTags = buildList {
                if (cleanAmp.isNotBlank() && outDevice == AudioOutputDeviceType.SPEAKER) add(cleanAmp)
                if (!diag.bluetooth.isConnected && hwStream.cardName.isNotBlank()) add(hwStream.cardName)
            }
            return AudioPipelineSnapshot(
                nodes = listOf(
                    AudioPipelineNode(PipelineNodeStage.SOURCE, srcPrimary, srcSecondary, PipelineNodeHealth.OPTIMAL, srcTags),
                    AudioPipelineNode(PipelineNodeStage.HAL_ALSA, halRate, halFmt, PipelineNodeHealth.OPTIMAL, halTags),
                    AudioPipelineNode(PipelineNodeStage.OUTPUT, outPrimary, outSecondary, PipelineNodeHealth.ACTIVE, outTags),
                ),
                isPlaying = true,
                isBitPerfectClean = true,
                isResampling = false,
                outputDevice = outDevice,
                hasDolbyStack = hasDolbyStack,
                isDirectAlsaBypass = true,
            )
        }

        val isPlaying = af.isPlaybackActive ||
            af.activeSourceApp.isNotBlank() ||
            af.activeSourcePackage.isNotBlank() ||
            hwStream != null

        val sourceApp = af.activeSourceApp.ifBlank {
            activeTrack?.clientAppLabel.orEmpty()
        }.ifBlank {
            HardwareNameFormatter.humanizePackageName(
                af.activeSourcePackage.ifBlank { activeTrack?.clientPackage.orEmpty() },
            )
        }
        val resolvedSrcRateHz = activeTrack?.sampleRateHz
            ?: af.activeSourceSampleRateHz
            ?: primary?.halSampleRateHz?.takeIf { isPlaying }
        val srcRate = resolvedSrcRateHz?.let { AudioFlingerParser.formatHz(it) }
            ?: hwStream?.sampleRate?.takeIf { it != "-" }?.let { formatRateString(it) }
            ?: "—"
        val srcFmt = activeTrack?.formatLabel?.takeIf { it != "—" && it.isNotBlank() }
            ?: af.activeSourceFormat.takeIf { it.isNotBlank() }
            ?: primary?.halFormatLabel?.takeIf { isPlaying && it != "—" }
            ?: if (isPlaying) "PCM" else "—"

        val srcPrimary = when {
            sourceApp.isNotBlank() -> sourceApp
            isPlaying -> srcRate
            else -> "—"
        }
        val srcSecondary = when {
            sourceApp.isNotBlank() -> listOf(srcRate, srcFmt).filter { it.isNotBlank() && it != "—" }.joinToString(" · ").ifBlank { "Active" }
            isPlaying -> srcFmt
            else -> "—"
        }
        val srcTags = buildList {
            if (sourceApp.isNotBlank() && srcRate != "—") add(srcRate)
            if (srcFmt != "—" && srcFmt.isNotBlank()) add(srcFmt)
            if (primary?.threadType == OutputThreadType.OFFLOAD && isPlaying) add("Offload")
        }
        val srcHealth = if (isPlaying) PipelineNodeHealth.OPTIMAL else PipelineNodeHealth.IDLE

        val afMode = primary?.rawType?.ifBlank { "MIXER" } ?: "—"
        val afHealth = when {
            !af.isAvailable || !isPlaying -> PipelineNodeHealth.IDLE
            af.isResampling -> PipelineNodeHealth.WARNING
            primary?.threadType in setOf(OutputThreadType.DIRECT, OutputThreadType.OFFLOAD, OutputThreadType.MMAP) ->
                PipelineNodeHealth.OPTIMAL
            else -> PipelineNodeHealth.ACTIVE
        }
        val afFastActive = isPlaying && primary?.fastMixerActive == true
        val afSecondary = when {
            !af.isAvailable -> "—"
            !isPlaying -> primary?.latencyMs?.let { "$it ms · Standby" } ?: "Standby"
            af.isResampling && af.resampledFromHz != null && af.resampledToHz != null ->
                "${AudioFlingerParser.formatHz(af.resampledFromHz)} → ${AudioFlingerParser.formatHz(af.resampledToHz)}"
            primary?.latencyMs != null -> buildString {
                append("${primary.latencyMs} ms")
                if (afFastActive) append(" · FastMixer")
            }
            afFastActive -> "FastMixer"
            primary?.threadType == OutputThreadType.MIXER -> "NormalMixer"
            else -> "Active"
        }
        val afTags = buildList {
            if (afFastActive) add("FastMixer")
            if (af.isResampling) add("Resample")
            val activeCount = primary?.tracks?.count { it.isActive } ?: 0
            if (activeCount > 0) add("$activeCount track${if (activeCount > 1) "s" else ""}")
        }

        val afDolbyActive = af.hasActiveDolbyEffect
        val effectiveDolbyBroken = hasDolbyStack && dolbyBroken
        val effectiveDolbyDegraded = hasDolbyStack && dolbyDegraded
        val effectiveDolbyActive = afDolbyActive || (dolbyDetected && dolbyEnabled)
        val activeAfEffects = af.effects.filter { it.isEnabled }
        val nonDolbyColoring = af.coloringEffects.filterNot { it.isDolby }

        val dspPrimary = when {
            effectiveDolbyBroken -> "Dolby Atmos"
            effectiveDolbyActive -> "Dolby Atmos"
            af.coloringEffects.isNotEmpty() -> af.coloringEffects.first().brandLabel.ifBlank { af.coloringEffects.first().rawName }
            activeAfEffects.isNotEmpty() -> activeAfEffects.first().brandLabel.ifBlank { activeAfEffects.first().rawName }
            dolbyDetected && !dolbyEnabled -> "Dolby Atmos"
            else -> "Direct / Flat"
        }
        val dspSecondary = when {
            effectiveDolbyBroken -> "Error / Blocked"
            effectiveDolbyActive -> buildString {
                append(dolbyProfileLabel.ifBlank { if (dolbyDetected) "DAX3" else "Active" })
                if (effectiveDolbyDegraded) append(" · Warn")
                if (nonDolbyColoring.isNotEmpty()) append(" · +${nonDolbyColoring.size}")
            }
            af.coloringEffects.size > 1 -> "+${af.coloringEffects.size - 1}"
            af.coloringEffects.size == 1 -> "1 DSP"
            activeAfEffects.isNotEmpty() -> "${activeAfEffects.size} FX"
            dolbyDetected && !dolbyEnabled -> "Bypass"
            else -> "0 DSP"
        }
        val dspHealth = when {
            effectiveDolbyBroken || effectiveDolbyDegraded -> PipelineNodeHealth.WARNING
            af.coloringEffects.isEmpty() && !effectiveDolbyActive -> PipelineNodeHealth.OPTIMAL
            effectiveDolbyActive -> PipelineNodeHealth.ACTIVE
            else -> PipelineNodeHealth.WARNING
        }
        val dspTags = activeAfEffects
            .map { it.brandLabel.ifBlank { it.rawName } }
            .distinct()
            .let { list ->
                if (list.size == 1 && list.first().equals(dspPrimary, ignoreCase = true)) emptyList()
                else list.take(3)
            }

        val halRate = hwStream?.sampleRate?.takeIf { it != "-" }?.let { formatRateString(it) }
            ?: primary?.halSampleRateHz?.let { AudioFlingerParser.formatHz(it) }
            ?: "—"
        val halFmt = hwStream?.format?.takeIf { it != "-" }
            ?: primary?.halFormatLabel
            ?: "—"
        val halHealth = if (hwStream != null || primary?.halSampleRateHz != null) {
            PipelineNodeHealth.OPTIMAL
        } else {
            PipelineNodeHealth.IDLE
        }
        val cleanCodec = HardwareNameFormatter.normalizeChipToken(codecLabel).ifBlank { codecLabel }
        val halTags = buildList {
            if (cleanCodec.isNotBlank()) add(cleanCodec)
            if (hwStream != null) add(hwStream.source)
        }

        val outDevice = when {
            diag.bluetooth.isConnected -> AudioOutputDeviceType.BLUETOOTH_A2DP
            hwStream?.source == "USB DAC" -> AudioOutputDeviceType.USB_DAC
            else -> primary?.outputDevice ?: AudioOutputDeviceType.SPEAKER
        }
        val outPrimary = when {
            diag.bluetooth.isConnected -> diag.bluetooth.codecName.ifBlank { "A2DP" }
            else -> outDevice.name
        }
        val outSecondary = when {
            diag.bluetooth.isConnected -> listOf(diag.bluetooth.sampleRate, diag.bluetooth.bitsPerSample)
                .filter { it.isNotBlank() && it != "-" }.joinToString(" · ").ifBlank { "BT" }
            primary?.channelCount != null -> "${primary.channelCount} ch"
            else -> "—"
        }
        val cleanAmp = HardwareNameFormatter.normalizeChipToken(ampLabel).ifBlank { ampLabel }
        val outTags = buildList {
            if (cleanAmp.isNotBlank() && outDevice == AudioOutputDeviceType.SPEAKER) add(cleanAmp)
            if (diag.bluetooth.isConnected && diag.bluetooth.channelMode.isNotBlank()) add(diag.bluetooth.channelMode)
            if (!diag.bluetooth.isConnected && hwStream != null && hwStream.cardName.isNotBlank()) {
                add(hwStream.cardName)
            }
        }

        val isClean = isPlaying && af.isAvailable && !af.isResampling && af.coloringEffects.isEmpty() && !effectiveDolbyActive

        return AudioPipelineSnapshot(
            nodes = listOf(
                AudioPipelineNode(PipelineNodeStage.SOURCE, srcPrimary, srcSecondary, srcHealth, srcTags),
                AudioPipelineNode(PipelineNodeStage.AUDIO_FLINGER, afMode, afSecondary, afHealth, afTags),
                AudioPipelineNode(PipelineNodeStage.DSP_EFFECTS, dspPrimary, dspSecondary, dspHealth, dspTags),
                AudioPipelineNode(PipelineNodeStage.HAL_ALSA, halRate, halFmt, halHealth, halTags),
                AudioPipelineNode(PipelineNodeStage.OUTPUT, outPrimary, outSecondary, if (isPlaying) PipelineNodeHealth.ACTIVE else PipelineNodeHealth.IDLE, outTags),
            ),
            isPlaying = isPlaying,
            isBitPerfectClean = isClean,
            isResampling = af.isResampling,
            outputDevice = outDevice,
            hasDolbyStack = hasDolbyStack,
        )
    }

    private fun formatRateString(raw: String): String {
        val hz = Regex("""(\d{4,6})""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
        return if (hz != null) AudioFlingerParser.formatHz(hz) else raw
    }
}
