package com.nlsound.core.audio.acdb.codec

import com.nlsound.core.audio.acdb.AcdbKeyCatalog
import com.nlsound.core.audio.acdb.AudioReachParamRecord
import com.nlsound.core.audio.acdb.LegacyParamRecord
import kotlinx.serialization.Serializable
import java.util.Locale

/**
 * Unified typed representation of any decoded AudioReach SPF (Tier 1), Legacy QDSP6 (Tier 2),
 * or OEM / SmartAmp (Tier 3) ACDB parameter payload, supporting lossless `.encode(): ByteArray`.
 */
sealed interface DecodedAcdbParam {
    fun encode(): ByteArray
    fun summaryText(): String

    @Serializable
    data class ModuleEnable(
        val enabled: Boolean,
        val byteWidth: Int = 4,
        val versionPrefix: Int = 0,
    ) : DecodedAcdbParam {
        override fun encode(): ByteArray = ModuleEnableCodec.encode(enabled, byteWidth, versionPrefix)
        override fun summaryText(): String = if (enabled) "ENABLED (1)" else "DISABLED (0)"
    }

    @Serializable
    data class AudioReachMbdrc(val config: AudioReachMbdrcConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = buildString {
            append("${config.numBands}b, ${config.channelConfigs.size}ch, lim=${if (config.isLimiterEnabled) "ON" else "OFF"}")
            config.channelConfigs.firstOrNull()?.let { ch ->
                append(String.format(Locale.US, " (thr=%+.2f dBFS)", ch.limiter.thresholdDbfs))
            }
        }
    }

    @Serializable
    data class AudioReachMbdrcCrossovers(val crossovers: AudioReachMbdrcCrossoverFreqs) : DecodedAcdbParam {
        override fun encode(): ByteArray = crossovers.encode()
        override fun summaryText(): String {
            val freqs = crossovers.entries.flatMap { it.activeFreqsHz }.distinct()
            return if (freqs.isEmpty()) "1-band (no xover)" else "Xover: ${freqs.joinToString("/")} Hz"
        }
    }

    @Serializable
    data class LegacyMbdrc(val config: LegacyMbdrcConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(
            Locale.US,
            "%db Legacy MBDRC%s, limThr=%+.2f dBFS, firTaps=%d",
            config.header.numBands,
            if (config.header.isV2) " V2" else "",
            config.header.limiterThresholdDbfs,
            if (config.header.isV2) config.header.subbandFirLen else config.firTapCount,
        )
    }

    @Serializable
    data class LegacyMbdrcXover(val crossovers: LegacyMbdrcCrossovers) : DecodedAcdbParam {
        override fun encode(): ByteArray = crossovers.encode()
        override fun summaryText(): String =
            if (crossovers.freqsHz.isEmpty()) "No xover"
            else "Xover: ${crossovers.freqsHz.joinToString("/")} Hz"
    }

    @Serializable
    data class SpV2Static(val config: SpV2StaticConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            "SP V2 mask=0x${config.featuresBitmask.toString(16)} " +
                "(HPF=${if (config.hpfEnabled) "ON" else "OFF"}, TH=${if (config.thermalEnabled) "ON" else "OFF"}, " +
                "EX=${if (config.excursionEnabled) "ON" else "OFF"}, ACM=${if (config.acmEnabled) "ON" else "OFF"})"
    }

    @Serializable
    data class SpV2Hpf(val config: SpV2HpfConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String {
            val fc = config.estimateCutoffHz(48_000)
            val ord = config.estimateOrder(48_000)
            return if (fc == null || ord == 0) "SP V2 HPF: Bypass"
            else String.format(Locale.US, "SP V2 HPF: %.0f Hz (%d dB/oct)", fc, ord * 6)
        }
    }

    @Serializable
    data class SpV2Excursion(val config: SpV2ExcursionConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(
            Locale.US,
            "SP V2 Excursion: Xmax=%.2f mm, gainLim=%+.2f dB, FIR=%d taps",
            config.xmaxMm,
            config.exGainLimitDb,
            config.numTapsCh0,
        )
    }

    @Serializable
    data class SpV2Thermal(val config: SpV2ThermalConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(
            Locale.US,
            "SP V2 Thermal: Tmax=%.1f°C (cap=%.0f°C)",
            config.tMaxCelsius,
            config.tMaxHardCapCelsius,
        )
    }

    @Serializable
    data class SpV2Acm(val config: SpV2AcmConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(
            Locale.US,
            "SP V2 ACM: Tmargin=%.1f°C",
            config.tMarginCelsius,
        )
    }

    @Serializable
    data class AudioReachSpStatic(val config: AudioReachSpStaticConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = buildString {
            append(if (config.isV7) "SP V7" else "SP")
            append(" ${config.numSpeakers}ch @${config.samplingRateHz / 1000}kHz mask=0x${config.featuresBitmask.toString(16)}")
            append(" (HPF=${if (config.hpfEnabled) "ON" else "OFF"}, TH=${if (config.thermalEnabled) "ON" else "OFF"}, EX=${if (config.excursionEnabled) "ON" else "OFF"})")
        }
    }

    @Serializable
    data class AudioReachSpDynamic(val config: AudioReachSpDynamicConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String {
            val ver = when (config.layout) {
                AudioReachSpLayout.V4_SOA -> "SP V4"
                AudioReachSpLayout.V5_AOS -> "SP V5"
                AudioReachSpLayout.V7_AOS -> "SP V7"
            }
            val parts = mutableListOf<String>()
            config.hpfConfig.estimateCutoffHz(48_000)?.let { fc ->
                parts += String.format(Locale.US, "HPF=%.0fHz", fc)
            }
            config.xmaxMm?.let { parts += String.format(Locale.US, "Xmax=%.2fmm", it) }
            parts += String.format(Locale.US, "Ttgt=%.0f°C", config.tempTargetCelsius)
            config.maxPowerWatts?.let { parts += String.format(Locale.US, "Pmax=%.1fW", it) }
            config.fresHz?.let { parts += String.format(Locale.US, "f0=%.0fHz", it) }
            return "$ver (${config.numChannels}ch): ${parts.joinToString(", ")}"
        }
    }

    @Serializable
    data class SalLimiterStatic(val config: SalLimiterStaticConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = "mode=${config.limiterMode}, delay=${config.delaySamples} smp"
    }

    @Serializable
    data class SalLimiterCfg(val config: AcdbLimiterConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = SalLimiterCodec.encodeLimiterCfg(config)
        override fun summaryText(): String = String.format(
            Locale.US,
            "thr=%+.2f dBFS, hard=%+.2f dBFS, makeup=%+.2f dB",
            config.thresholdDbfs,
            config.hardThresholdDbfs,
            config.makeupGainDb,
        )
    }

    @Serializable
    data class SalOutputBitWidth(val bitWidth: Int) : DecodedAcdbParam {
        override fun encode(): ByteArray = SalLimiterCodec.encodeOutputBitWidth(bitWidth)
        override fun summaryText(): String = if (bitWidth < 0) "Native (-1)" else "${bitWidth}-bit"
    }

    @Serializable
    data class AigAutoGain(val config: AcdbAigConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(Locale.US, "initGain=%+.2f dB", config.initialGainDb)
    }

    @Serializable
    data class AudioReachDrc(val config: AudioReachDrcConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = when (config) {
            is AudioReachDrcConfig.SingleSubband ->
                String.format(Locale.US, "DRC thr=%+.1f dBFS, ratio=%.2f:1", config.subband.downCompThresholdDbfs, config.subband.downCompRatio)
            is AudioReachDrcConfig.WrappedMbdrc ->
                "DRC (${config.mbdrc.numBands}b)"
        }
    }

    @Serializable
    data class MsiirEnable(val config: MsiirEnableConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            config.entries.joinToString(", ") { "${it.channelMask.humanLabel()}=${if (it.enabled) "ON" else "OFF"}" }
    }

    @Serializable
    data class MsiirPregain(val config: MsiirPregainConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            config.entries.joinToString(", ") {
                String.format(Locale.US, "%s=%+.2f dB", it.channelMask.humanLabel(), it.pregainDb)
            }
    }

    @Serializable
    data class MsiirBiquads(val config: MsiirBiquadConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            config.channelBanks.joinToString(", ") { "${it.channelMask.humanLabel()}: ${it.stages.size} stg" }
    }

    @Serializable
    data class LegacyIirBiquads(val config: LegacyIirBiquadConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = "${config.stages.size} biquad stages"
    }

    @Serializable
    data class LegacyMsiirEnable(val config: LegacyMsiirEnableConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            config.entries.joinToString(", ") { "${it.channelMask.humanLabel()}=${if (it.enabled) "ON" else "OFF"}" }
    }

    @Serializable
    data class LegacyMsiirPregain(val config: LegacyMsiirPregainConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            config.entries.joinToString(", ") {
                String.format(Locale.US, "%s=%+.2f dB", it.channelMask.humanLabel(), it.pregainDb)
            }
    }

    @Serializable
    data class LegacyMsiirBiquads(val config: LegacyMsiirBiquadConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            config.channelBanks.joinToString(", ") { "${it.channelMask.humanLabel()}: ${it.stages.size} stg" }
    }

    @Serializable
    data class PoplessEq(val config: PoplessEqConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(
            Locale.US,
            "%d bands, pregain=%+.2f dB, preset=%d",
            config.bands.size,
            config.pregainDb,
            config.presetId,
        )
    }

    @Serializable
    data class GainQ13(val config: Q13GainConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(Locale.US, "%+.2f dB (Q13=%d)", config.gainDb, config.gainQ13)
    }

    @Serializable
    data class StereoGainQ13(val config: Q13StereoGainConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(
            Locale.US,
            "L=%+.2f dB, R=%+.2f dB",
            config.left.gainDb,
            config.right.gainDb,
        )
    }

    @Serializable
    data class VolCtrlMultichannelGain(val config: VolCtrlMultichannelGainConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            config.entries.joinToString(", ") {
                String.format(Locale.US, "%s=%+.2f dB", it.channelMask.humanLabel(), it.gainDb)
            }
    }

    @Serializable
    data class VolCtrlMultichannelMute(val config: VolCtrlMultichannelMuteConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            config.entries.joinToString(", ") { "${it.channelMask.humanLabel()}=${if (it.muted) "MUTE" else "UNMUTE"}" }
    }

    @Serializable
    data class VolCtrlRamp(val config: VolCtrlRampParams) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            "period=${config.periodMs}ms, step=${config.stepMicros}us, curve=${config.rampingCurve}"
    }

    @Serializable
    data class SoftPauseRamp(val config: SoftPauseRampParams) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            "up=${config.periodMsRampUp}ms (c${config.rampingCurveRampUp}), down=${config.periodMsRampDown}ms (c${config.rampingCurveRampDown})"
    }

    @Serializable
    data class Int32Scalar(val value: Int, val unitSuffix: String = "") : DecodedAcdbParam {
        override fun encode(): ByteArray = BassBoostCodec.encodeInt32Param(value)
        override fun summaryText(): String = if (unitSuffix.isEmpty()) "$value" else "$value $unitSuffix"
    }

    @Serializable
    data class PbeBass(val config: AcdbPbeConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = String.format(
            Locale.US,
            "mix=%.0f%%, color=%.0f%%, makeup=%+.2f dB",
            config.realBassMixRatio * 100.0,
            config.bassColorRatio * 100.0,
            config.makeupGainDb,
        )
    }

    @Serializable
    data class MfcMediaFormat(val format: MfcOutputMediaFormat) : DecodedAcdbParam {
        override fun encode(): ByteArray = format.encode()
        override fun summaryText(): String {
            val sr = if (format.sampleRateHz < 0) "auto" else "${format.sampleRateHz}Hz"
            val bw = if (format.bitWidth < 0) "auto" else "${format.bitWidth}b"
            val ch = if (format.numChannels < 0) "auto" else "${format.numChannels}ch"
            return "$sr / $bw / $ch"
        }
    }

    @Serializable
    data class MfcResampler(val config: MfcResamplerConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = config.summaryLabel()
    }

    @Serializable
    data class DynamicResampler(val config: DynamicResamplerConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = config.summaryLabel()
    }

    @Serializable
    data class LegacyResamplerMode(val config: LegacyResamplerModeConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String = config.summaryLabel()
    }

    @Serializable
    data class SchemaSummary(
        val summary: String,
        val rawHex: String,
        val byteSize: Int,
    ) : DecodedAcdbParam {
        override fun encode(): ByteArray = AcdbTypedBlobCodec.parseHex(rawHex)
        override fun summaryText(): String = summary
    }

    @Serializable
    data class ChMixerMatrix(val config: ChMixerConfig) : DecodedAcdbParam {
        override fun encode(): ByteArray = config.encode()
        override fun summaryText(): String =
            if (config.tables.isEmpty()) "0 tables (passthrough)"
            else config.tables.joinToString(", ") { "${it.numInputChannels}->${it.numOutputChannels}ch" }
    }

    @Serializable
    data class GenericRaw(
        val rawHex: String,
        val byteSize: Int,
        val decodeNote: String = "",
    ) : DecodedAcdbParam {
        override fun encode(): ByteArray = AcdbTypedBlobCodec.parseHex(rawHex)
        override fun summaryText(): String =
            if (decodeNote.isNotEmpty()) "RAW ($byteSize B — $decodeNote)" else "RAW ($byteSize B)"
    }
}

object AcdbCodecRegistry {

    private val KNOWN_OEM_ENABLE_PIDS: Set<UInt> = setOf(
        AcdbKeyCatalog.PID_MODULE_ENABLE,
        AcdbKeyCatalog.PID_SAL_LIMITER_ENABLE,
        0x10013D11u, // Awinic SKTune RX Enable
        0x10013D14u, // Awinic SKTune Sub-Enable
    )

    fun decodeAudioReach(
        record: AudioReachParamRecord,
        payload: ByteArray,
        includeRawHex: Boolean = true,
    ): DecodedAcdbParam =
        decodeAudioReachByIds(record.moduleId, record.paramId, payload, includeRawHex = includeRawHex)

    fun decodeAudioReachByIds(
        moduleId: UInt,
        paramId: UInt,
        payload: ByteArray,
        includeRawHex: Boolean = true,
    ): DecodedAcdbParam {
        return runCatching {
            when (paramId) {
                in KNOWN_OEM_ENABLE_PIDS,
                AcdbKeyCatalog.PID_VOL_CTRL_MASTER_MUTE ->
                    DecodedAcdbParam.ModuleEnable(ModuleEnableCodec.decode(payload), payload.size)

                AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS ->
                    DecodedAcdbParam.AudioReachMbdrc(AudioReachMbdrcCodec.decode(payload, isV2Param = false))

                AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS_V2 ->
                    DecodedAcdbParam.AudioReachMbdrc(AudioReachMbdrcCodec.decode(payload, isV2Param = true))

                AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS ->
                    DecodedAcdbParam.AudioReachMbdrcCrossovers(
                        AudioReachMbdrcCrossoverCodec.decode(payload, isV2Param = false),
                    )

                AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS_V2 ->
                    DecodedAcdbParam.AudioReachMbdrcCrossovers(
                        AudioReachMbdrcCrossoverCodec.decode(payload, isV2Param = true),
                    )

                AcdbKeyCatalog.PID_SAL_OUTPUT_CFG ->
                    DecodedAcdbParam.SalOutputBitWidth(SalLimiterCodec.decodeOutputBitWidth(payload))

                AcdbKeyCatalog.PID_SAL_LIMITER_STATIC_CFG ->
                    DecodedAcdbParam.SalLimiterStatic(SalLimiterStaticConfig.decode(payload))

                AcdbKeyCatalog.PID_SAL_LIMITER_CFG ->
                    DecodedAcdbParam.SalLimiterCfg(SalLimiterCodec.decodeLimiterCfg(payload))

                AcdbKeyCatalog.PID_AIG_CONFIG ->
                    DecodedAcdbParam.AigAutoGain(AcdbAigConfig.decode(payload))

                AcdbKeyCatalog.PID_DRC_CONFIG ->
                    DecodedAcdbParam.AudioReachDrc(AudioReachDrcConfig.decode(payload))

                AcdbKeyCatalog.PID_MSIIR_ENABLE ->
                    DecodedAcdbParam.MsiirEnable(MsiirEnableCodec.decode(payload, isV2Param = false))

                AcdbKeyCatalog.PID_MSIIR_ENABLE_V2 ->
                    DecodedAcdbParam.MsiirEnable(MsiirEnableCodec.decode(payload, isV2Param = true))

                AcdbKeyCatalog.PID_MSIIR_PREGAIN ->
                    DecodedAcdbParam.MsiirPregain(MsiirPregainCodec.decode(payload, isV2Param = false))

                AcdbKeyCatalog.PID_MSIIR_PREGAIN_V2 ->
                    DecodedAcdbParam.MsiirPregain(MsiirPregainCodec.decode(payload, isV2Param = true))

                AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS ->
                    DecodedAcdbParam.MsiirBiquads(MsiirBiquadCodec.decode(payload, isV2Param = false))

                AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS_V2 ->
                    DecodedAcdbParam.MsiirBiquads(MsiirBiquadCodec.decode(payload, isV2Param = true))

                AcdbKeyCatalog.PID_EQ_CONFIG ->
                    DecodedAcdbParam.PoplessEq(PoplessEqCodec.decode(payload))

                AcdbKeyCatalog.PID_GAIN,
                AcdbKeyCatalog.PID_GAIN_MODULE_GAIN,
                AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN ->
                    DecodedAcdbParam.GainQ13(Q13GainCodec.decode(payload))

                AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN ->
                    DecodedAcdbParam.VolCtrlMultichannelGain(
                        VolCtrlMultichannelGainCodec.decode(payload, isV2Param = false),
                    )

                AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2 ->
                    DecodedAcdbParam.VolCtrlMultichannelGain(
                        VolCtrlMultichannelGainCodec.decode(payload, isV2Param = true),
                    )

                AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_MUTE ->
                    DecodedAcdbParam.VolCtrlMultichannelMute(
                        VolCtrlMultichannelMuteCodec.decode(payload, isV2Param = false),
                    )

                AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_MUTE_V2 ->
                    DecodedAcdbParam.VolCtrlMultichannelMute(
                        VolCtrlMultichannelMuteCodec.decode(payload, isV2Param = true),
                    )

                AcdbKeyCatalog.PID_VOL_CTRL_GAIN_RAMP_PARAMETERS,
                AcdbKeyCatalog.PID_VOL_CTRL_MUTE_RAMP_PARAMETERS ->
                    DecodedAcdbParam.VolCtrlRamp(VolCtrlRampParams.decode(payload))

                AcdbKeyCatalog.PID_SOFT_PAUSE_RAMP_PARAMETERS ->
                    DecodedAcdbParam.SoftPauseRamp(SoftPauseRampParams.decode(payload))

                AcdbKeyCatalog.PID_BASS_BOOST_MODE ->
                    DecodedAcdbParam.Int32Scalar(BassBoostCodec.decodeInt32Param(payload), "mode")

                AcdbKeyCatalog.PID_REVERB_PRESET ->
                    DecodedAcdbParam.Int32Scalar(BassBoostCodec.decodeInt32Param(payload), "preset")

                AcdbKeyCatalog.PID_BASS_BOOST_STRENGTH,
                AcdbKeyCatalog.PID_VIRTUALIZER_STRENGTH,
                AcdbKeyCatalog.PID_REVERB_WET_MIX,
                AcdbKeyCatalog.PID_AUDIOSPHERE_STRENGTH ->
                    DecodedAcdbParam.Int32Scalar(BassBoostCodec.decodeInt32Param(payload), "/1000")

                AcdbKeyCatalog.PID_PBE_CONFIG ->
                    DecodedAcdbParam.PbeBass(AcdbPbeCodec.decode(payload))

                AcdbKeyCatalog.PID_MFC_OUTPUT_MEDIA_FORMAT ->
                    DecodedAcdbParam.MfcMediaFormat(MfcMediaFormatCodec.decode(payload))

                AcdbKeyCatalog.PID_MFC_RESAMPLER_CFG ->
                    DecodedAcdbParam.MfcResampler(MfcResamplerConfig.decode(payload))

                AcdbKeyCatalog.PID_DYNAMIC_RESAMPLER_CONFIG ->
                    DecodedAcdbParam.DynamicResampler(DynamicResamplerConfig.decode(payload))

                AcdbKeyCatalog.PID_SP_STATIC_CFG ->
                    DecodedAcdbParam.AudioReachSpStatic(AudioReachSpStaticConfigCodec.decode(payload, isV7 = false))

                AcdbKeyCatalog.PID_SP_V7_STATIC_CFG ->
                    DecodedAcdbParam.AudioReachSpStatic(AudioReachSpStaticConfigCodec.decode(payload, isV7 = true))

                AcdbKeyCatalog.PID_SP_DYNAMIC_CFG ->
                    DecodedAcdbParam.AudioReachSpDynamic(
                        AudioReachSpDynamicConfigCodec.decode(payload, AudioReachSpLayout.V4_SOA),
                    )

                AcdbKeyCatalog.PID_SP_V5_DYNAMIC_CFG ->
                    DecodedAcdbParam.AudioReachSpDynamic(
                        AudioReachSpDynamicConfigCodec.decode(payload, AudioReachSpLayout.V5_AOS),
                    )

                AcdbKeyCatalog.PID_SP_V7_DYNAMIC_CFG ->
                    DecodedAcdbParam.AudioReachSpDynamic(
                        AudioReachSpDynamicConfigCodec.decode(payload, AudioReachSpLayout.V7_AOS),
                    )

                AcdbKeyCatalog.PID_CHMIXER_COEFF ->
                    DecodedAcdbParam.ChMixerMatrix(ChMixerCoeffCodec.decode(payload))

                AcdbKeyCatalog.PID_IIR_RESAMPLER_OUT_CFG,
                AcdbKeyCatalog.PID_DYNAMIC_RESAMPLER_OUT_CFG ->
                    DecodedAcdbParam.Int32Scalar(IirResamplerOutCfgCodec.decodeSampleRateHz(payload), "Hz")

                else -> {
                    val schema = com.nlsound.core.audio.acdb.AcdbSpfMetadataCatalog.SPF_PARAM_SCHEMAS[paramId]
                    val schemaSummary = if (schema != null && payload.size >= schema.fixedByteSize && schema.fields.isNotEmpty()) {
                        formatSchemaSummary(schema, payload)
                    } else {
                        null
                    }
                    if (schemaSummary != null) {
                        DecodedAcdbParam.SchemaSummary(
                            summary = schemaSummary,
                            rawHex = if (includeRawHex) AcdbTypedBlobCodec.formatHex(payload) else "",
                            byteSize = payload.size,
                        )
                    } else {
                        DecodedAcdbParam.GenericRaw(
                            rawHex = if (includeRawHex) AcdbTypedBlobCodec.formatHex(payload) else "",
                            byteSize = payload.size,
                        )
                    }
                }
            }
        }.getOrElse { err ->
            DecodedAcdbParam.GenericRaw(
                rawHex = if (includeRawHex) AcdbTypedBlobCodec.formatHex(payload) else "",
                byteSize = payload.size,
                decodeNote = err.message ?: "fallback-raw",
            )
        }
    }

    fun decodeLegacy(
        record: LegacyParamRecord,
        payload: ByteArray,
        includeRawHex: Boolean = true,
    ): DecodedAcdbParam =
        decodeLegacyByIds(record.moduleId, record.paramId, payload, includeRawHex = includeRawHex)

    fun decodeLegacyByIds(
        moduleId: UInt,
        paramId: UInt,
        payload: ByteArray,
        includeRawHex: Boolean = true,
    ): DecodedAcdbParam {
        return runCatching {
            when (paramId) {
                AcdbKeyCatalog.LEGACY_PID_SP_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_AIG_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_BASS_BOOST_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_VIRTUALIZER_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_REVERB_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_MBDRC_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_PBE_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_IIR_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_IIR_AUX_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_VOICE_MOD_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_MAIN_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_CFG1_ENABLE ->
                    DecodedAcdbParam.ModuleEnable(
                        enabled = ModuleEnableCodec.decode(payload),
                        byteWidth = payload.size,
                        versionPrefix = ModuleEnableCodec.decodeVersionPrefix(payload),
                    )

                AcdbKeyCatalog.LEGACY_PID_MBDRC_CONFIG ->
                    DecodedAcdbParam.LegacyMbdrc(LegacyMbdrcCodec.decode(payload, isV2 = false))

                AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG ->
                    DecodedAcdbParam.LegacyMbdrc(LegacyMbdrcCodec.decode(payload, isV2 = true))

                AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_XOVER ->
                    DecodedAcdbParam.LegacyMbdrcXover(LegacyMbdrcXoverCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_CONFIG ->
                    DecodedAcdbParam.AudioReachMbdrc(
                        AudioReachMbdrcCodec.decode(payload, isV2Param = false, hasLegacyVersionPrefix = true),
                    )

                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_XOVER ->
                    DecodedAcdbParam.AudioReachMbdrcCrossovers(
                        AudioReachMbdrcCrossoverCodec.decode(payload, isV2Param = false, hasLegacyVersionPrefix = true),
                    )

                AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE ->
                    DecodedAcdbParam.LegacyMsiirEnable(LegacyMsiirEnableCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_MSIIR_PREGAIN ->
                    DecodedAcdbParam.LegacyMsiirPregain(LegacyMsiirPregainCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_MSIIR_CONFIG ->
                    DecodedAcdbParam.LegacyMsiirBiquads(LegacyMsiirBiquadCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_SP_STATIC_CFG ->
                    DecodedAcdbParam.SpV2Static(SpV2StaticConfigCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG ->
                    DecodedAcdbParam.SpV2Hpf(SpV2HpfConfigCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_SP_EX_CFG ->
                    DecodedAcdbParam.SpV2Excursion(SpV2ExcursionConfigCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG ->
                    DecodedAcdbParam.SpV2Thermal(SpV2ThermalConfigCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_SP_ACM_CFG ->
                    DecodedAcdbParam.SpV2Acm(SpV2AcmConfigCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_CONFIG,
                AcdbKeyCatalog.LEGACY_PID_IIR_CONFIG_PARAMS,
                AcdbKeyCatalog.LEGACY_PID_IIR_AUX_CONFIG ->
                    DecodedAcdbParam.LegacyIirBiquads(LegacyIirBiquadCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_CONFIG ->
                    DecodedAcdbParam.PoplessEq(PoplessEqCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_AIG_CONFIG,
                AcdbKeyCatalog.LEGACY_PID_VOICE_AIG_CONFIG ->
                    DecodedAcdbParam.AigAutoGain(AcdbAigConfig.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_PBE_CONFIG ->
                    DecodedAcdbParam.PbeBass(AcdbPbeCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG ->
                    DecodedAcdbParam.LegacyResamplerMode(LegacyResamplerModeConfig.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_RX_CODEC_GAIN,
                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_PREGAIN,
                AcdbKeyCatalog.LEGACY_PID_IIR_PREGAIN,
                AcdbKeyCatalog.LEGACY_PID_IIR_AUX_PREGAIN,
                AcdbKeyCatalog.LEGACY_PID_TX_MIC_GAIN,
                AcdbKeyCatalog.LEGACY_PID_MASTER_GAIN ->
                    DecodedAcdbParam.GainQ13(Q13GainCodec.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_STEREO_GAIN ->
                    DecodedAcdbParam.StereoGainQ13(Q13StereoGainConfig.decode(payload))

                AcdbKeyCatalog.LEGACY_PID_VOL_CTRL_SOFT_STEPPING ->
                    DecodedAcdbParam.VolCtrlRamp(VolCtrlRampParams.decode(payload))

                else ->
                    DecodedAcdbParam.GenericRaw(
                        rawHex = if (includeRawHex) AcdbTypedBlobCodec.formatHex(payload) else "",
                        byteSize = payload.size,
                    )
            }
        }.getOrElse { err ->
            DecodedAcdbParam.GenericRaw(
                rawHex = if (includeRawHex) AcdbTypedBlobCodec.formatHex(payload) else "",
                byteSize = payload.size,
                decodeNote = err.message ?: "fallback-raw",
            )
        }
    }

    private fun formatSchemaSummary(
        schema: com.nlsound.core.audio.acdb.AcdbSpfParamSchema,
        payload: ByteArray,
    ): String {
        val bb = java.nio.ByteBuffer.wrap(payload).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val parts = ArrayList<String>(minOf(schema.fields.size, 4))
        for (f in schema.fields.take(4)) {
            if (f.byteOffset + f.type.byteSize > payload.size) break
            val label: String = when (f.type) {
                com.nlsound.core.audio.acdb.AcdbSpfFieldType.FLOAT32 ->
                    String.format(java.util.Locale.US, "%.3g", bb.getFloat(f.byteOffset))
                else -> {
                    val rawVal: Long = when (f.type) {
                        com.nlsound.core.audio.acdb.AcdbSpfFieldType.UINT32 -> bb.getInt(f.byteOffset).toUInt().toLong()
                        com.nlsound.core.audio.acdb.AcdbSpfFieldType.INT32 -> bb.getInt(f.byteOffset).toLong()
                        com.nlsound.core.audio.acdb.AcdbSpfFieldType.UINT16 -> (bb.getShort(f.byteOffset).toInt() and 0xFFFF).toLong()
                        com.nlsound.core.audio.acdb.AcdbSpfFieldType.INT16 -> bb.getShort(f.byteOffset).toLong()
                        com.nlsound.core.audio.acdb.AcdbSpfFieldType.UINT8 -> (payload[f.byteOffset].toInt() and 0xFF).toLong()
                        com.nlsound.core.audio.acdb.AcdbSpfFieldType.INT8 -> payload[f.byteOffset].toLong()
                        com.nlsound.core.audio.acdb.AcdbSpfFieldType.FLOAT32 -> 0L
                    }
                    f.enumValues[rawVal] ?: rawVal.toString()
                }
            }
            parts += "${f.name}=$label"
        }
        if (parts.isEmpty()) return "RAW (${payload.size} B)"
        val suffix = if (schema.fields.size > 4) " …" else ""
        return parts.joinToString(", ") + suffix
    }
}
