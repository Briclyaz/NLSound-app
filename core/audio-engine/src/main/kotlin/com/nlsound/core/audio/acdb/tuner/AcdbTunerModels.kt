package com.nlsound.core.audio.acdb.tuner

import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot
import com.nlsound.core.audio.PropTruthReport
import com.nlsound.core.audio.acdb.AcdbGeneration
import com.nlsound.core.audio.acdb.AcdbKeyCatalog
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.LegacyPlatformDictionary
import com.nlsound.core.audio.acdb.codec.AcdbChannelMask
import com.nlsound.core.audio.acdb.codec.AcdbDynamicsCurveMath
import com.nlsound.core.audio.acdb.codec.AcdbLimiterConfig
import com.nlsound.core.audio.acdb.codec.AcdbPbeConfig
import com.nlsound.core.audio.acdb.codec.AcdbVolumeCurveMath
import com.nlsound.core.audio.acdb.codec.AudioReachSpDynamicConfig
import com.nlsound.core.audio.acdb.codec.AudioReachSpStaticConfig
import com.nlsound.core.audio.acdb.codec.BiquadDspMath
import com.nlsound.core.audio.acdb.codec.DynamicsTransferPoint
import com.nlsound.core.audio.acdb.codec.MbdrcSubbandConfig
import com.nlsound.core.audio.acdb.codec.NormalizedBiquad
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.codec.SpV2AcmConfig
import com.nlsound.core.audio.acdb.codec.SpV2ExcursionConfig
import com.nlsound.core.audio.acdb.codec.SpV2HpfConfig
import com.nlsound.core.audio.acdb.codec.SpV2ThermalConfig
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbChannelSelector
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbPpScope
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import com.nlsound.core.audio.acdb.recipe.MbdrcBandOverride
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.roundToInt

/** Ordered user-facing media playback output tracts. */
val FRIENDLY_PLAYBACK_TRACTS: List<AcdbTractCategory> = listOf(
    AcdbTractCategory.SPEAKER,
    AcdbTractCategory.HEADPHONES,
    AcdbTractCategory.BLUETOOTH,
    AcdbTractCategory.USB,
)

/** Ordered user-facing tracts shown in the Stage 5 Friendly ACDB Tuner (playback + mic + voice). */
val FRIENDLY_ACDB_TRACTS: List<AcdbTractCategory> = listOf(
    AcdbTractCategory.SPEAKER,
    AcdbTractCategory.HEADPHONES,
    AcdbTractCategory.BLUETOOTH,
    AcdbTractCategory.USB,
    AcdbTractCategory.CAPTURE_MIC,
    AcdbTractCategory.HANDSET_VOICE,
)

enum class AcdbSpecialModuleGroup {
    NOISE_REDUCTION,
    VOICE_ENHANCEMENT,
    SPEAKER_FX,
}

enum class AcdbSpecialModuleKind(
    val moduleId: UInt,
    val group: AcdbSpecialModuleGroup,
    val shortCode: String,
) {
    // AudioReach SPF noise reduction & echo cancellation
    FFECNS(AcdbKeyCatalog.MID_FFECNS, AcdbSpecialModuleGroup.NOISE_REDUCTION, "FFECNS"),
    FFNS(AcdbKeyCatalog.MID_FFNS, AcdbSpecialModuleGroup.NOISE_REDUCTION, "FFNS"),
    FLUENCE_NN(AcdbKeyCatalog.MID_FLUENCE_NN, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence NN"),
    FLUENCE_NN_NS(AcdbKeyCatalog.MID_FLUENCE_NN_NS, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence NN NS"),
    FLUENCE_EF(AcdbKeyCatalog.MID_FLUENCE_EF, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence EF"),
    FLUENCE_SM_V2(AcdbKeyCatalog.MID_FLUENCE_SM_V2, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence SM"),
    EANS(AcdbKeyCatalog.MID_EANS, AcdbSpecialModuleGroup.NOISE_REDUCTION, "EANS"),

    // Legacy QDSP6 Fluence / ECNS
    LEGACY_FLUENCE_QMIC(AcdbKeyCatalog.LEGACY_MID_FLUENCE_QMIC, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence 4-Mic"),
    LEGACY_FLUENCE_TMIC(AcdbKeyCatalog.LEGACY_MID_FLUENCE_TMIC, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence 3-Mic"),
    LEGACY_FLUENCE_BROADSIDE(AcdbKeyCatalog.LEGACY_MID_FLUENCE_BROADSIDE, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence Broadside"),
    LEGACY_FLUENCE_EF(AcdbKeyCatalog.LEGACY_MID_FLUENCE_EF, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence EF"),
    LEGACY_FLUENCE_DM(AcdbKeyCatalog.LEGACY_MID_FLUENCE_DM, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence 2-Mic"),
    LEGACY_FLUENCE_SM(AcdbKeyCatalog.LEGACY_MID_FLUENCE_SM, AcdbSpecialModuleGroup.NOISE_REDUCTION, "Fluence 1-Mic"),

    // AudioReach SPF voice call enhancements
    WIDE_VOICE(AcdbKeyCatalog.MID_WIDE_VOICE, AcdbSpecialModuleGroup.VOICE_ENHANCEMENT, "Wide Voice"),
    POP_SUPPRESSOR(AcdbKeyCatalog.MID_POP_SUPPRESSOR, AcdbSpecialModuleGroup.VOICE_ENHANCEMENT, "Pop Suppressor"),
    AVC_RX(AcdbKeyCatalog.MID_AVC_RX, AcdbSpecialModuleGroup.VOICE_ENHANCEMENT, "AVC"),

    // Xiaomi legacy speaker-FX wrapper (bass attenuation when its config banks are empty)
    MMISOUND_SPK_FX(AcdbKeyCatalog.LEGACY_MID_MMISOUND_SPK_FX, AcdbSpecialModuleGroup.SPEAKER_FX, "MMISOUND SPK FX"),
}

val FRIENDLY_SPECIAL_MODULE_BY_MID: Map<UInt, AcdbSpecialModuleKind> =
    AcdbSpecialModuleKind.entries.associateBy { it.moduleId }

data class AcdbAigSnapshot(
    val enabled: Boolean,
    val matchedRecordCount: Int = 0,
)

data class AcdbToggleModuleSnapshot(
    val moduleId: UInt,
    val kind: AcdbSpecialModuleKind,
    val enabled: Boolean,
    val matchedRecordCount: Int = 0,
)

/**
 * Ground-truth hardware/HAL microphone & Fluence capability snapshot resolved from Overridify
 * ([PropTruthReport] compiled defaults + live `getprop`) and `audio_platform_info.xml`.
 *
 * Used to filter out dead Qualcomm reference templates (e.g. 3-Mic / 4-Mic Fluence calibrations
 * shipped inside stock `Speaker_cal.acdb` on 2-mic phones where HAL disables TMIC/QMIC).
 */
data class AcdbMicHardwareTruth(
    val maxInputMicCount: Int? = null,
    /** Normalized lowercase value of `ro.vendor.audio.sdk.fluencetype` / `ro.qc.sdk.audio.fluencetype`. */
    val fluenceType: String? = null,
    val tmicEnabled: Boolean? = null,
    val fluenceFeatureEnabled: Boolean? = null,
    val dynamicEcnsEnabled: Boolean? = null,
    val fluenceVoiceCallEnabled: Boolean? = null,
    val fluenceVoiceCommEnabled: Boolean? = null,
    val fluenceVoiceRecEnabled: Boolean? = null,
    val fluenceSpeakerEnabled: Boolean? = null,
) {
    fun isNoiseReductionModuleSupported(
        kind: AcdbSpecialModuleKind,
        tract: AcdbTractCategory,
    ): Boolean {
        if (kind.group != AcdbSpecialModuleGroup.NOISE_REDUCTION) return true

        val isLegacyFluence = kind == AcdbSpecialModuleKind.LEGACY_FLUENCE_SM ||
            kind == AcdbSpecialModuleKind.LEGACY_FLUENCE_DM ||
            kind == AcdbSpecialModuleKind.LEGACY_FLUENCE_EF ||
            kind == AcdbSpecialModuleKind.LEGACY_FLUENCE_BROADSIDE ||
            kind == AcdbSpecialModuleKind.LEGACY_FLUENCE_TMIC ||
            kind == AcdbSpecialModuleKind.LEGACY_FLUENCE_QMIC

        if (!isLegacyFluence) return true

        if (fluenceFeatureEnabled == false && dynamicEcnsEnabled != true) {
            return false
        }
        if (tract == AcdbTractCategory.CAPTURE_MIC &&
            fluenceVoiceRecEnabled == false &&
            fluenceSpeakerEnabled == false &&
            fluenceVoiceCommEnabled == false &&
            dynamicEcnsEnabled != true
        ) {
            return false
        }

        val ft = fluenceType?.lowercase()?.trim()?.takeIf { it.isNotEmpty() }
        val allowsProMultiMic = ft == null || ft.contains("pro") || ft.contains("tmic") || ft.contains("qmic") || ft.contains("quad")

        return when (kind) {
            AcdbSpecialModuleKind.LEGACY_FLUENCE_QMIC -> {
                if (maxInputMicCount != null && maxInputMicCount < 4) return false
                if (!allowsProMultiMic) return false
                true
            }
            AcdbSpecialModuleKind.LEGACY_FLUENCE_TMIC -> {
                if (maxInputMicCount != null && maxInputMicCount < 3) return false
                if (tmicEnabled == false) return false
                if (!allowsProMultiMic) return false
                true
            }
            AcdbSpecialModuleKind.LEGACY_FLUENCE_BROADSIDE -> {
                if (maxInputMicCount != null && maxInputMicCount < 2) return false
                if (ft == "endfire") return false
                true
            }
            AcdbSpecialModuleKind.LEGACY_FLUENCE_EF -> {
                if (maxInputMicCount != null && maxInputMicCount < 2) return false
                if (ft == "broadside") return false
                true
            }
            AcdbSpecialModuleKind.LEGACY_FLUENCE_DM -> {
                if (maxInputMicCount != null && maxInputMicCount < 2) return false
                true
            }
            AcdbSpecialModuleKind.LEGACY_FLUENCE_SM -> true
        }
    }

    companion object {
        val TRACKED_PROP_KEYS: List<String> = listOf(
            "ro.vendor.audio.sdk.fluencetype",
            "ro.qc.sdk.audio.fluencetype",
            "persist.vendor.audio.fluence.tmic.enabled",
            "persist.audio.fluence.tmic.enabled",
            "persist.vendor.audio.fluence.voicecall",
            "persist.audio.fluence.voicecall",
            "persist.vendor.audio.fluence.voicecomm",
            "persist.vendor.audio.fluence.voicerec",
            "persist.vendor.audio.fluence.audiorec",
            "persist.audio.fluence.voicerec",
            "persist.vendor.audio.fluence.speaker",
            "persist.audio.fluence.speaker",
            "vendor.audio.feature.fluence.enable",
            "vendor.audio.feature.dynamic_ecns.enable",
        )

        fun fromLegacyDictionary(dict: LegacyPlatformDictionary): AcdbMicHardwareTruth =
            AcdbMicHardwareTruth(maxInputMicCount = dict.maxInputMicCount)

        fun fromOverridify(
            propTruth: PropTruthReport? = null,
            liveProps: Map<String, String> = emptyMap(),
            legacyDictionary: LegacyPlatformDictionary = LegacyPlatformDictionary(),
        ): AcdbMicHardwareTruth {
            fun resolveFirst(vararg keys: String): String? {
                for (key in keys) {
                    val truthEntry = propTruth?.takeIf { it.isComplete }?.lookup(key)
                    val fromTruth = truthEntry?.takeIf { it.isAlive }?.effectiveCurrentValue()
                        ?.trim()?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() }
                    if (fromTruth != null) return fromTruth
                    val fromLive = liveProps[key]?.trim()?.takeIf { it.isNotEmpty() }
                    if (fromLive != null) return fromLive
                }
                return null
            }

            fun parseBool(raw: String?): Boolean? = when (raw?.lowercase()?.trim()) {
                "true", "1", "yes", "on", "enable", "enabled" -> true
                "false", "0", "no", "off", "disable", "disabled" -> false
                else -> null
            }

            return AcdbMicHardwareTruth(
                maxInputMicCount = legacyDictionary.maxInputMicCount,
                fluenceType = resolveFirst("ro.vendor.audio.sdk.fluencetype", "ro.qc.sdk.audio.fluencetype")?.lowercase(),
                tmicEnabled = parseBool(resolveFirst("persist.vendor.audio.fluence.tmic.enabled", "persist.audio.fluence.tmic.enabled")),
                fluenceFeatureEnabled = parseBool(resolveFirst("vendor.audio.feature.fluence.enable")),
                dynamicEcnsEnabled = parseBool(resolveFirst("vendor.audio.feature.dynamic_ecns.enable")),
                fluenceVoiceCallEnabled = parseBool(resolveFirst("persist.vendor.audio.fluence.voicecall", "persist.audio.fluence.voicecall")),
                fluenceVoiceCommEnabled = parseBool(resolveFirst("persist.vendor.audio.fluence.voicecomm")),
                fluenceVoiceRecEnabled = parseBool(
                    resolveFirst(
                        "persist.vendor.audio.fluence.voicerec",
                        "persist.vendor.audio.fluence.audiorec",
                        "persist.audio.fluence.voicerec",
                    ),
                ),
                fluenceSpeakerEnabled = parseBool(resolveFirst("persist.vendor.audio.fluence.speaker", "persist.audio.fluence.speaker")),
            )
        }
    }
}

data class AcdbMbdrcChannelSnapshot(
    val channelMask: AcdbChannelMask,
    val limiterThresholdDbfs: Double,
    val limiterHardThresholdDbfs: Double,
    val limiterMakeupGainDb: Double,
    val bands: List<MbdrcSubbandConfig>,
    val bandMutes: List<Boolean>,
    val crossoverFreqsHz: List<Int>,
)

data class AcdbMbdrcSnapshot(
    val isLegacy: Boolean,
    val moduleEnabled: Boolean = true,
    val numBands: Int,
    val limiterEnabled: Boolean,
    val hasEditableCrossovers: Boolean,
    val sourceFileName: String,
    val sampleRateHz: Int,
    val matchedRecordCount: Int,
    val channels: List<AcdbMbdrcChannelSnapshot>,
) {
    fun channelFor(scope: AcdbChannelScope): AcdbMbdrcChannelSnapshot? {
        if (channels.isEmpty()) return null
        val selector = channelSelectorForScope(scope)
        if (scope == AcdbChannelScope.ALL_CHANNELS) {
            return channels.firstOrNull { it.channelMask.isAllChannelsWildcard } ?: channels.first()
        }
        return channels.firstOrNull { selector.matches(it.channelMask) }
            ?: channels.firstOrNull { ch ->
                when (scope) {
                    AcdbChannelScope.CHANNEL_L_PRIMARY -> ch.channelMask.matchesChannelType(1)
                    AcdbChannelScope.CHANNEL_R_SECONDARY -> ch.channelMask.matchesChannelType(2)
                    AcdbChannelScope.CHANNEL_C_TERTIARY -> ch.channelMask.matchesChannelType(3)
                    AcdbChannelScope.CHANNEL_4_QUATERNARY -> ch.channelMask.matchesChannelType(4)
                    else -> true
                }
            }
            ?: channels.first()
    }
}

data class AcdbSalSnapshot(
    val enabled: Boolean,
    val limiter: AcdbLimiterConfig?,
    val outputBitWidth: Int?,
    val matchedRecordCount: Int,
)

enum class AcdbIirKind {
    AUDIO_REACH_MSIIR,
    POPLESS_EQ,
    LEGACY_IIR,
}

data class AcdbIirChannelSnapshot(
    val channelMask: AcdbChannelMask,
    val enabled: Boolean,
    val pregainDb: Double,
    val stages: List<NormalizedBiquad>,
)

data class AcdbIirSnapshot(
    val kind: AcdbIirKind,
    val moduleEnabled: Boolean = true,
    val sourceFileName: String,
    val sampleRateHz: Int,
    val matchedRecordCount: Int,
    val channels: List<AcdbIirChannelSnapshot>,
) {
    val isStockEffectivelyEnabled: Boolean
        get() = moduleEnabled && channels.any { it.enabled }

    val activeStockStageCount: Int
        get() = if (!isStockEffectivelyEnabled) {
            0
        } else {
            channels.maxOfOrNull { ch ->
                if (!ch.enabled) 0 else ch.stages.count { !it.isUnityBypass }
            } ?: 0
        }

    fun channelFor(scope: AcdbChannelScope): AcdbIirChannelSnapshot? {
        if (channels.isEmpty()) return null
        val selector = channelSelectorForScope(scope)
        if (scope == AcdbChannelScope.ALL_CHANNELS) {
            return channels.firstOrNull { it.channelMask.isAllChannelsWildcard } ?: channels.first()
        }
        return channels.firstOrNull { selector.matches(it.channelMask) }
            ?: channels.firstOrNull { ch ->
                when (scope) {
                    AcdbChannelScope.CHANNEL_L_PRIMARY -> ch.channelMask.matchesChannelType(1)
                    AcdbChannelScope.CHANNEL_R_SECONDARY -> ch.channelMask.matchesChannelType(2)
                    AcdbChannelScope.CHANNEL_C_TERTIARY -> ch.channelMask.matchesChannelType(3)
                    AcdbChannelScope.CHANNEL_4_QUATERNARY -> ch.channelMask.matchesChannelType(4)
                    else -> true
                }
            }
            ?: channels.first()
    }
}

data class AcdbGainSnapshot(
    val moduleEnabled: Boolean = true,
    val baselineGainDb: Double,
    val supportsGainOffset: Boolean = true,
    val supportsPerChannelStereo: Boolean,
    val supportsStereoBalance: Boolean = supportsPerChannelStereo,
    val volumeStepCount: Int = 0,
    val volumeMinDb: Double? = null,
    val volumeMaxDb: Double? = null,
    val volumeStepsDb: List<Double> = emptyList(),
    val stockRampPeriodMs: Int? = null,
    val stockRampCurve: Int? = null,
    val matchedRecordCount: Int,
)

data class AcdbPbeSnapshot(
    val pbeEnabled: Boolean?,
    val pbeConfig: AcdbPbeConfig?,
    val bassBoostEnabled: Boolean? = null,
    val bassBoostStrength: Int?,
    val virtualizerEnabled: Boolean? = null,
    val virtualizerStrength: Int?,
    val matchedRecordCount: Int,
)

data class AcdbMfcSnapshot(
    val stockSampleRateHz: Int,
    val stockBitWidth: Int,
    val stockNumChannels: Int = -1,
    val clampedViaMtluTag: Boolean = false,
    val stockDynamicResampler: Int? = null,
    val stockResamplerQuality: Int? = null,
    val matchedRecordCount: Int = 0,
)

/**
 * Legacy QDSP6 `AUDIO_HIGH_THD_RESAMPLER` (MID `0x00010719`) stock inventory —
 * `AUDPROC_PARAM_ID_DYNAMIC_RESAMPLER_MODE_CONFIG` (PID `0x00010911`, 4 bytes):
 * `dynamic_mode` (0 = Generic, 1 = Dynamic) + `delay_type` (0 = High smooth, 1 = Low) + reserved u16.
 */
data class AcdbLegacyResamplerSnapshot(
    val stockDynamicMode: Int,
    val stockDelayType: Int,
    val sourceFileName: String,
    val matchedRecordCount: Int,
) {
    val isStockDynamic: Boolean
        get() = stockDynamicMode != 0
}

data class AcdbPipelineBlockSummary(
    val moduleId: UInt,
    val shortName: String,
    val isVendorCustom: Boolean = false,
    val stockEnabled: Boolean? = null,
    val detailBadge: String = "",
    val stepCount: Int? = null,
    val stageCount: Int? = null,
    val paramCount: Int? = null,
)

data class AcdbVendorModuleSummary(
    val moduleId: UInt,
    val moduleHexId: String,
    val moduleName: String,
    val subgraphHexIds: List<String>,
    val totalParamCount: Int,
    val distinctCkvCount: Int,
    val hasOrientationCalibrations: Boolean = false,
)

data class AcdbOemCloneProfileOption(
    val profileId: String,
    val displayLabel: String,
    val subtitle: String,
    val operations: List<AcdbRecipeOperationEntry>,
)

data class AcdbAudioSphereSnapshot(
    val enabled: Boolean,
    val strength: Int = 1000,
    val matchedRecordCount: Int = 0,
)

data class AcdbSoftPauseSnapshot(
    val rampUpMs: Int,
    val rampDownMs: Int,
    val rampUpCurve: Int,
    val rampDownCurve: Int,
    val matchedRecordCount: Int = 0,
)

data class AcdbReverbSnapshot(
    val enabled: Boolean,
    val preset: Int? = null,
    val wetMix: Int? = null,
    val matchedRecordCount: Int = 0,
)

data class AcdbSharedStreamPpSnapshot(
    val subgraphHexIds: List<String>,
    val blocks: List<AcdbPipelineBlockSummary>,
    val iir: AcdbIirSnapshot? = null,
    val pbe: AcdbPbeSnapshot? = null,
    val reverb: AcdbReverbSnapshot? = null,
    val sharedGain: AcdbGainSnapshot? = null,
    val softPause: AcdbSoftPauseSnapshot? = null,
    val totalMatchedRecords: Int = 0,
) {
    /** Backward-compatible accessor for the `0x07001059` (`MODULE_ID_REVERB`) enable flag. */
    val drcProcEnabled: Boolean?
        get() = reverb?.enabled

    val hasDeepBufferControls: Boolean
        get() = sharedGain != null || softPause != null

    val hasOffloadEffects: Boolean
        get() = iir != null || pbe != null || reverb != null
}

data class AcdbSpeakerProtectionSnapshot(
    val masterEnabled: Boolean,
    val hpfFeatureEnabled: Boolean,
    val thermalFeatureEnabled: Boolean,
    val excursionFeatureEnabled: Boolean,
    val acmFeatureEnabled: Boolean,
    val sampleRateHz: Int,
    val hpfConfig: SpV2HpfConfig?,
    val stockHpfCutoffHz: Double?,
    val stockHpfOrder: Int,
    val excursionConfig: SpV2ExcursionConfig?,
    val stockXmaxMm: Double?,
    val stockExGainLimitDb: Double?,
    val resonancePeakHz: Double?,
    val thermalConfig: SpV2ThermalConfig?,
    val stockTmaxCelsius: Double?,
    val stockTmaxHardCapCelsius: Double?,
    val acmConfig: SpV2AcmConfig?,
    val stockTmarginCelsius: Double?,
    val sourceFileName: String,
    val matchedRecordCount: Int,
    val isAudioReach: Boolean = false,
    val spVersionLabel: String = "SP V2",
    val moduleHexId: String = "0x1025F",
    val audioReachStaticConfig: AudioReachSpStaticConfig? = null,
    val audioReachDynamicConfig: AudioReachSpDynamicConfig? = null,
    val dcExcursionFeatureEnabled: Boolean? = null,
    val dcFeedbackFeatureEnabled: Boolean? = null,
    val linearizationFeatureEnabled: Boolean? = null,
    val stockMaxPowerWatts: Double? = null,
    val stockPowerLimiterMode: Int? = null,
    val supportsExcursionModelScale: Boolean = true,
) {
    val activeThermalThrottleCelsius: Double?
        get() = stockTmaxCelsius?.let { it - (stockTmarginCelsius ?: 0.0) }

    val hasExcursionModel: Boolean
        get() = excursionConfig != null || stockXmaxMm != null

    val hasThermalModel: Boolean
        get() = thermalConfig != null || stockTmaxCelsius != null
}

data class AcdbTractSnapshot(
    val category: AcdbTractCategory,
    val availableChannelScopes: List<AcdbChannelScope>,
    val mbdrc: AcdbMbdrcSnapshot? = null,
    val sal: AcdbSalSnapshot? = null,
    val iir: AcdbIirSnapshot? = null,
    val gain: AcdbGainSnapshot? = null,
    val pbe: AcdbPbeSnapshot? = null,
    val mfc: AcdbMfcSnapshot? = null,
    val legacyResampler: AcdbLegacyResamplerSnapshot? = null,
    val speakerProtection: AcdbSpeakerProtectionSnapshot? = null,
    val audioSphere: AcdbAudioSphereSnapshot? = null,
    val aig: AcdbAigSnapshot? = null,
    val msppEnabled: Boolean? = null,
    val noiseReductionModules: List<AcdbToggleModuleSnapshot> = emptyList(),
    val voiceEnhancementModules: List<AcdbToggleModuleSnapshot> = emptyList(),
    val speakerFxModules: List<AcdbToggleModuleSnapshot> = emptyList(),
    val devicePipelineBlocks: List<AcdbPipelineBlockSummary> = emptyList(),
    val vendorModules: List<AcdbVendorModuleSummary> = emptyList(),
    val oemCloneProfiles: List<AcdbOemCloneProfileOption> = emptyList(),
    val vendorSmartPaDsp: AmpWorkspaceSnapshot? = null,
    val totalMatchedRecords: Int = 0,
) {
    val hasAnyDsp: Boolean
        get() = mbdrc != null || sal != null || iir != null || gain != null ||
            pbe != null || mfc != null || legacyResampler != null || speakerProtection != null ||
            audioSphere != null || aig != null || msppEnabled != null ||
            noiseReductionModules.isNotEmpty() || voiceEnhancementModules.isNotEmpty() ||
            vendorModules.isNotEmpty() || vendorSmartPaDsp != null

    val hasSplitStereoChannels: Boolean
        get() = AcdbChannelScope.CHANNEL_L_PRIMARY in availableChannelScopes ||
            AcdbChannelScope.CHANNEL_R_SECONDARY in availableChannelScopes ||
            AcdbChannelScope.CHANNEL_C_TERTIARY in availableChannelScopes ||
            AcdbChannelScope.CHANNEL_4_QUATERNARY in availableChannelScopes
}

/**
 * Graph-wide playback resampler inventory across clean RX subgraphs (`StreamPP + Shared StreamPP + DevicePP`),
 * excluding mic capture / SmartPA VI feedback / EC reference subgraphs.
 */
data class AcdbGlobalResamplerSnapshot(
    val totalPlaybackRecords: Int,
    val totalPlaybackSubgraphs: Int,
    val stockGenericFirCount: Int,
    val stockDynamicFirCount: Int,
    val stockHwFirCount: Int,
    val stockIirCount: Int,
    val dominantPreset: AcdbGlobalResamplerPreset,
)

/**
 * High-level presets mapping 1:1 to Qualcomm SPF `param_id_mfc_resampler_cfg_t` (`0x0800104D`)
 * and `param_id_dynamic_resampler_config_t` (`0x08001025`).
 */
enum class AcdbGlobalResamplerPreset(
    val resamplerType: Int,
    val useHwResampler: Int,
    val dynamicMode: Int,
    val delayType: Int,
) {
    /** Software FIR · Dynamic mode · High delay smooth transition (Hi-Fi, highest SNR). */
    DYNAMIC_FIR_SMOOTH(resamplerType = 0, useHwResampler = 0, dynamicMode = 1, delayType = 0),
    /** Software FIR · Dynamic mode · Low delay (lower latency, slight phase trade-off). */
    DYNAMIC_FIR_LOW_DELAY(resamplerType = 0, useHwResampler = 0, dynamicMode = 1, delayType = 1),
    /** Hardware FIR resampler (chip-accelerated, falls back to SW if unavailable). */
    HW_FIR(resamplerType = 0, useHwResampler = 1, dynamicMode = 0, delayType = 0),
    /** Software FIR · Generic static resampling (typical Qualcomm factory default). */
    GENERIC_FIR(resamplerType = 0, useHwResampler = 0, dynamicMode = 0, delayType = 0),
    /** IIR resampler (lowest CPU/power, 8..48 kHz integer ratios only). */
    IIR_LOW_POWER(resamplerType = 1, useHwResampler = 0, dynamicMode = 0, delayType = 0),
    ;

    companion object {
        fun fromConfig(
            resamplerType: Int,
            useHwResampler: Int,
            dynamicMode: Int,
            delayType: Int,
        ): AcdbGlobalResamplerPreset = when {
            resamplerType == 1 -> IIR_LOW_POWER
            useHwResampler != 0 -> HW_FIR
            dynamicMode != 0 && delayType != 0 -> DYNAMIC_FIR_LOW_DELAY
            dynamicMode != 0 -> DYNAMIC_FIR_SMOOTH
            else -> GENERIC_FIR
        }
    }
}

data class AcdbTunerWorkspaceSnapshot(
    val generation: AcdbGeneration,
    val parsedFileCount: Int,
    val skippedSidecarCount: Int,
    val parsedFileNames: List<String>,
    val tracts: Map<AcdbTractCategory, AcdbTractSnapshot>,
    val sharedStreamPp: AcdbSharedStreamPpSnapshot? = null,
    val globalResampler: AcdbGlobalResamplerSnapshot? = null,
    /**
     * Detected firmware aliases where one output shares another output's calibration ID
     * (e.g. Legacy `audio_platform_info.xml` mapping `SND_DEVICE_OUT_USB_HEADSET` to `HEADPHONES`).
     */
    val tractAliases: Map<AcdbTractCategory, Set<AcdbTractCategory>> = emptyMap(),
    val warnings: List<String> = emptyList(),
) {
    val defaultTract: AcdbTractCategory
        get() = FRIENDLY_PLAYBACK_TRACTS.firstOrNull { tracts[it]?.hasAnyDsp == true }
            ?: FRIENDLY_ACDB_TRACTS.firstOrNull { tracts[it]?.hasAnyDsp == true }
            ?: AcdbTractCategory.SPEAKER

    fun isAliasedIntoAnotherTract(category: AcdbTractCategory): Boolean =
        tractAliases.any { (owner, aliases) -> owner != category && category in aliases }
}

// ============================================================================
// Editable Friendly Tuner Draft State (per tract, mapped 1:1 to AcdbPatchRecipe)
// ============================================================================

data class AcdbMbdrcBandDraft(
    val drcEnabled: Boolean? = null,
    val muted: Boolean? = null,
    val makeupGainDb: Double? = null,
    val downCompThresholdDbfs: Double? = null,
    val downCompRatio: Double? = null,
) {
    val isModified: Boolean
        get() = drcEnabled != null || muted != null || makeupGainDb != null ||
            downCompThresholdDbfs != null || downCompRatio != null
}

data class AcdbTractTunerDraft(
    val tract: AcdbTractCategory,
    val channelScope: AcdbChannelScope = AcdbChannelScope.ALL_CHANNELS,
    // Dynamics: MBDRC
    val mbdrcEnabledOverride: Boolean? = null,
    val bypassLimiter: Boolean = false,
    val bypassSubbandCompression: Boolean = false,
    val limiterThresholdDbfs: Double? = null,
    val limiterMakeupGainDb: Double? = null,
    val bandOverrides: Map<Int, AcdbMbdrcBandDraft> = emptyMap(),
    val crossoverFreqsHz: List<Int>? = null,
    // Dynamics: SAL Limiter
    val salBypass: Boolean = false,
    val salEnabledOverride: Boolean? = null,
    val salThresholdDbfs: Double? = null,
    val salMakeupGainDb: Double? = null,
    // Parametric EQ / MSIIR / Legacy IIR
    val eqEnabledOverride: Boolean? = null,
    val eqActive: Boolean = false,
    val eqMode: AcdbIirPatchMode = AcdbIirPatchMode.APPEND_CASCADE,
    val eqPregainDeltaDb: Double = 0.0,
    val eqBands: List<RbjFilterSpec> = emptyList(),
    // Gain / VolCtrl / Volume Steps / Stereo Balance
    val gainDeltaDb: Double = 0.0,
    val volCurveMidLiftDb: Double = 0.0,
    val stereoBalanceDb: Double = 0.0,
    val volRampPeriodMs: Int? = null,
    val volRampCurve: Int? = null,
    // Bass & PBE
    val pbeEnabledOverride: Boolean? = null,
    val pbeRealBassMixRatio: Double? = null,
    val pbeBassColorRatio: Double? = null,
    val pbeMakeupGainDb: Double? = null,
    val bassBoostEnabledOverride: Boolean? = null,
    val bassBoostStrength: Int? = null,
    val virtualizerEnabledOverride: Boolean? = null,
    val virtualizerStrength: Int? = null,
    // DSP Media Format Converter (MFC & Resampler)
    val mfcSampleRateHz: Int? = null,
    val mfcBitWidth: Int? = null,
    val mfcDynamicResampler: Int? = null,
    val mfcResamplerQuality: Int? = null,
    // Legacy QDSP6 THD Resampler (0x10719 / 0x10911 DYNAMIC_RESAMPLER_MODE_CONFIG)
    val legacyResamplerMode: Int? = null,
    val legacyResamplerDelayType: Int? = null,
    // Hardware ADSP Multi-Speaker Post-Processing (MSPP, 0x070010de) override
    val msppEnabledOverride: Boolean? = null,
    // Qualcomm AudioSphere speaker spatializer (0x07001063)
    val audioSphereEnabledOverride: Boolean? = null,
    val audioSphereStrength: Int? = null,
    // Automatic Input/Output Gain Control (AIG / AGC: 0x07001068 AudioReach, 0x10716 / 0x10F00 Legacy)
    val aigEnabledOverride: Boolean? = null,
    // Per-module enable overrides for noise reduction (Fluence/ECNS/NS/EANS) and voice enhancements
    val moduleEnableOverrides: Map<UInt, Boolean> = emptyMap(),
    // Qualcomm Feedback Speaker Protection (Legacy V2 0x0001025F & AudioReach V4/V5/V7)
    val spMasterEnabledOverride: Boolean? = null,
    val spHpfEnabledOverride: Boolean? = null,
    val spThermalEnabledOverride: Boolean? = null,
    val spExcursionEnabledOverride: Boolean? = null,
    val spAcmEnabledOverride: Boolean? = null,
    val spDcExcursionEnabledOverride: Boolean? = null,
    val spDcFeedbackEnabledOverride: Boolean? = null,
    val spLinearizationEnabledOverride: Boolean? = null,
    val spHpfOrder: Int? = null,
    val spHpfCutoffHz: Double? = null,
    val spXmaxMm: Double? = null,
    val spExcursionModelScaleDb: Double? = null,
    val spExcursionGainLimitDb: Double? = null,
    val spTmaxCelsius: Double? = null,
    val spTmarginCelsius: Double? = null,
    val spMaxPowerWatts: Double? = null,
    val spPowerLimiterMode: Int? = null,
) {
    fun effectiveMbdrcEnabled(stockMbdrc: AcdbMbdrcSnapshot?): Boolean =
        mbdrcEnabledOverride ?: (stockMbdrc?.moduleEnabled == true)

    fun effectiveEqEnabled(stockIir: AcdbIirSnapshot?): Boolean = when {
        eqEnabledOverride != null -> eqEnabledOverride
        eqActive -> true
        else -> stockIir?.isStockEffectivelyEnabled == true
    }

    fun effectiveSalEnabled(stockSal: AcdbSalSnapshot?): Boolean = when {
        salBypass -> false
        salEnabledOverride != null -> salEnabledOverride
        salThresholdDbfs != null || salMakeupGainDb != null -> true
        else -> stockSal?.enabled == true
    }

    val hasDynamicsEdits: Boolean
        get() = mbdrcEnabledOverride != null || bypassLimiter || bypassSubbandCompression ||
            limiterThresholdDbfs != null || limiterMakeupGainDb != null ||
            bandOverrides.values.any { it.isModified } || crossoverFreqsHz != null

    val hasSalEdits: Boolean
        get() = salBypass || salEnabledOverride != null || salThresholdDbfs != null || salMakeupGainDb != null

    val hasEqEdits: Boolean
        get() = eqEnabledOverride != null || (
            eqActive && (
                eqMode == AcdbIirPatchMode.FLATTEN_BYPASS ||
                    eqMode == AcdbIirPatchMode.REPLACE_CASCADE ||
                    eqBands.isNotEmpty() ||
                    abs(eqPregainDeltaDb) >= 0.05
                )
            )

    val hasGainEdits: Boolean
        get() = abs(gainDeltaDb) >= 0.05 ||
            abs(volCurveMidLiftDb) >= 0.05 ||
            abs(stereoBalanceDb) >= 0.05 ||
            volRampPeriodMs != null ||
            volRampCurve != null

    val hasBassEdits: Boolean
        get() = pbeEnabledOverride != null || pbeRealBassMixRatio != null ||
            pbeBassColorRatio != null || pbeMakeupGainDb != null ||
            bassBoostEnabledOverride != null || bassBoostStrength != null ||
            virtualizerEnabledOverride != null || virtualizerStrength != null

    val hasMfcEdits: Boolean
        get() = mfcSampleRateHz != null || mfcBitWidth != null ||
            mfcDynamicResampler != null || mfcResamplerQuality != null

    val hasLegacyResamplerEdits: Boolean
        get() = legacyResamplerMode != null || legacyResamplerDelayType != null

    val hasMsppEdits: Boolean
        get() = msppEnabledOverride != null

    val hasAudioSphereEdits: Boolean
        get() = audioSphereEnabledOverride != null || audioSphereStrength != null

    val hasAigEdits: Boolean
        get() = aigEnabledOverride != null

    val hasSpecialModuleEdits: Boolean
        get() = moduleEnableOverrides.isNotEmpty()

    val hasSpeakerProtEdits: Boolean
        get() = spMasterEnabledOverride != null ||
            spHpfEnabledOverride != null ||
            spThermalEnabledOverride != null ||
            spExcursionEnabledOverride != null ||
            spAcmEnabledOverride != null ||
            spDcExcursionEnabledOverride != null ||
            spDcFeedbackEnabledOverride != null ||
            spLinearizationEnabledOverride != null ||
            spHpfOrder != null ||
            spHpfCutoffHz != null ||
            spXmaxMm != null ||
            (spExcursionModelScaleDb != null && abs(spExcursionModelScaleDb) >= 0.05) ||
            spExcursionGainLimitDb != null ||
            spTmaxCelsius != null ||
            spTmarginCelsius != null ||
            spMaxPowerWatts != null ||
            spPowerLimiterMode != null

    val hasAnyEdits: Boolean
        get() = hasDynamicsEdits || hasSalEdits || hasEqEdits || hasGainEdits ||
            hasBassEdits || hasMfcEdits || hasLegacyResamplerEdits || hasMsppEdits || hasAudioSphereEdits ||
            hasAigEdits || hasSpecialModuleEdits || hasSpeakerProtEdits
}

data class AcdbSharedStreamPpDraft(
    // Shared Deep Buffer / PCM StreamPP VOL_CTRL (0x0700101B) & SOFT_PAUSE (0x07001019)
    val gainDeltaDb: Double = 0.0,
    val volCurveMidLiftDb: Double = 0.0,
    val stereoBalanceDb: Double = 0.0,
    val volRampPeriodMs: Int? = null,
    val volRampCurve: Int? = null,
    val softPauseRampMs: Int? = null,
    val softPauseRampCurve: Int? = null,
    // Offload Popless EQ (StreamPP)
    val eqEnabledOverride: Boolean? = null,
    val eqActive: Boolean = false,
    val eqMode: AcdbIirPatchMode = AcdbIirPatchMode.REPLACE_CASCADE,
    val eqPregainDeltaDb: Double = 0.0,
    val eqBands: List<RbjFilterSpec> = emptyList(),
    // Offload PBE / Bass Boost / Virtualizer
    val pbeEnabledOverride: Boolean? = null,
    val pbeRealBassMixRatio: Double? = null,
    val pbeBassColorRatio: Double? = null,
    val pbeMakeupGainDb: Double? = null,
    val bassBoostEnabledOverride: Boolean? = null,
    val bassBoostStrength: Int? = null,
    val virtualizerEnabledOverride: Boolean? = null,
    val virtualizerStrength: Int? = null,
    // Offload Hardware Reverb (0x07001059)
    val reverbEnabledOverride: Boolean? = null,
    val reverbPreset: Int? = null,
    val reverbWetMix: Int? = null,
) {
    fun effectiveEqEnabled(stockIir: AcdbIirSnapshot?): Boolean = when {
        eqEnabledOverride != null -> eqEnabledOverride
        eqActive -> true
        else -> stockIir?.isStockEffectivelyEnabled == true
    }

    val hasDeepBufferGainEdits: Boolean
        get() = abs(gainDeltaDb) >= 0.05 ||
            abs(volCurveMidLiftDb) >= 0.05 ||
            abs(stereoBalanceDb) >= 0.05 ||
            volRampPeriodMs != null ||
            volRampCurve != null

    val hasSoftPauseEdits: Boolean
        get() = softPauseRampMs != null || softPauseRampCurve != null

    val hasDeepBufferEdits: Boolean
        get() = hasDeepBufferGainEdits || hasSoftPauseEdits

    val hasEqEdits: Boolean
        get() = eqEnabledOverride != null || (
            eqActive && (
                eqMode == AcdbIirPatchMode.FLATTEN_BYPASS ||
                    eqMode == AcdbIirPatchMode.REPLACE_CASCADE ||
                    eqBands.isNotEmpty() ||
                    abs(eqPregainDeltaDb) >= 0.05
                )
            )

    val hasBassEdits: Boolean
        get() = pbeEnabledOverride != null || pbeRealBassMixRatio != null ||
            pbeBassColorRatio != null || pbeMakeupGainDb != null ||
            bassBoostEnabledOverride != null || bassBoostStrength != null ||
            virtualizerEnabledOverride != null || virtualizerStrength != null

    val hasReverbEdits: Boolean
        get() = reverbEnabledOverride != null || reverbPreset != null || reverbWetMix != null

    val hasOffloadEdits: Boolean
        get() = hasEqEdits || hasBassEdits || hasReverbEdits

    val hasAnyEdits: Boolean
        get() = hasDeepBufferEdits || hasOffloadEdits
}

data class AcdbTunerDraftBundle(
    val recipeName: String = "",
    val tracts: Map<AcdbTractCategory, AcdbTractTunerDraft> = emptyMap(),
    val sharedStreamDraft: AcdbSharedStreamPpDraft = AcdbSharedStreamPpDraft(),
    /** Optional graph-wide playback resampler override (`StreamPP + Shared StreamPP + DevicePP`). */
    val globalResamplerPreset: AcdbGlobalResamplerPreset? = null,
    /** Non-friendly / Stage 6 expert operations (and 1-tap OEM profile clones) preserved verbatim on round-trip. */
    val preservedExtraOperations: List<AcdbRecipeOperationEntry> = emptyList(),
) {
    fun tractDraft(tract: AcdbTractCategory): AcdbTractTunerDraft =
        tracts[tract] ?: AcdbTractTunerDraft(tract = tract)

    fun withTract(tract: AcdbTractCategory, update: (AcdbTractTunerDraft) -> AcdbTractTunerDraft): AcdbTunerDraftBundle {
        val next = update(tractDraft(tract))
        val mutable = tracts.toMutableMap()
        if (next.hasAnyEdits || next.eqActive || next.channelScope != AcdbChannelScope.ALL_CHANNELS) {
            mutable[tract] = next
        } else {
            mutable.remove(tract)
        }
        return copy(tracts = mutable)
    }

    fun withSharedStreamDraft(update: (AcdbSharedStreamPpDraft) -> AcdbSharedStreamPpDraft): AcdbTunerDraftBundle =
        copy(sharedStreamDraft = update(sharedStreamDraft))

    fun withGlobalResamplerPreset(preset: AcdbGlobalResamplerPreset?): AcdbTunerDraftBundle =
        copy(globalResamplerPreset = preset)

    fun withOemCloneProfile(
        tract: AcdbTractCategory,
        option: AcdbOemCloneProfileOption?,
    ): AcdbTunerDraftBundle {
        val prefix = "${AcdbTunerRecipeCodec.OEM_CLONE_ID_PREFIX}${tract.name.lowercase()}_"
        val cleaned = preservedExtraOperations.filterNot { it.id.startsWith(prefix) }
        val nextExtra = if (option != null) cleaned + option.operations else cleaned
        return copy(preservedExtraOperations = nextExtra)
    }

    fun activeOemCloneProfileId(
        tract: AcdbTractCategory,
        options: List<AcdbOemCloneProfileOption>,
    ): String? {
        if (options.isEmpty() || preservedExtraOperations.isEmpty()) return null
        return options.firstOrNull { opt ->
            opt.operations.isNotEmpty() && opt.operations.all { targetOp ->
                preservedExtraOperations.any { existing ->
                    existing.enabled && existing.id == targetOp.id && existing.operation == targetOp.operation
                }
            }
        }?.profileId
    }

    /**
     * Merges a 1-tap preset recipe into this bundle without wiping unrelated output tracts,
     * unrelated DSP sections on the same tract, shared StreamPP tweaks, or Stage 6 expert operations.
     */
    fun mergePreset(presetRecipe: AcdbPatchRecipe): AcdbTunerDraftBundle {
        val hydrated = AcdbTunerRecipeCodec.fromRecipe(presetRecipe)
        var result = this
        for ((tract, pDraft) in hydrated.tracts) {
            result = result.withTract(tract) { cur ->
                var next = cur
                if (pDraft.hasDynamicsEdits || pDraft.channelScope != AcdbChannelScope.ALL_CHANNELS) {
                    next = next.copy(
                        channelScope = pDraft.channelScope,
                        mbdrcEnabledOverride = pDraft.mbdrcEnabledOverride ?: next.mbdrcEnabledOverride,
                        bypassLimiter = pDraft.bypassLimiter,
                        bypassSubbandCompression = pDraft.bypassSubbandCompression,
                        limiterThresholdDbfs = pDraft.limiterThresholdDbfs,
                        limiterMakeupGainDb = pDraft.limiterMakeupGainDb,
                        bandOverrides = if (pDraft.bandOverrides.isNotEmpty()) pDraft.bandOverrides else next.bandOverrides,
                        crossoverFreqsHz = pDraft.crossoverFreqsHz ?: next.crossoverFreqsHz,
                    )
                    // Reset salBypass when switching specifically to per-channel bottom-woofer bypass
                    if (pDraft.channelScope == AcdbChannelScope.CHANNEL_R_SECONDARY && !pDraft.hasSalEdits) {
                        next = next.copy(salBypass = false, salEnabledOverride = null)
                    }
                }
                if (pDraft.hasSalEdits) {
                    next = next.copy(
                        salBypass = pDraft.salBypass,
                        salEnabledOverride = pDraft.salEnabledOverride,
                        salThresholdDbfs = pDraft.salThresholdDbfs,
                        salMakeupGainDb = pDraft.salMakeupGainDb,
                    )
                }
                if (pDraft.hasEqEdits) {
                    next = next.copy(
                        eqEnabledOverride = pDraft.eqEnabledOverride ?: next.eqEnabledOverride,
                        eqActive = pDraft.eqActive,
                        eqMode = pDraft.eqMode,
                        eqPregainDeltaDb = pDraft.eqPregainDeltaDb,
                        eqBands = pDraft.eqBands,
                    )
                }
                if (pDraft.hasGainEdits) {
                    next = next.copy(
                        gainDeltaDb = if (abs(pDraft.gainDeltaDb) >= 0.05) pDraft.gainDeltaDb else next.gainDeltaDb,
                        volCurveMidLiftDb = if (abs(pDraft.volCurveMidLiftDb) >= 0.05) pDraft.volCurveMidLiftDb else next.volCurveMidLiftDb,
                        stereoBalanceDb = if (abs(pDraft.stereoBalanceDb) >= 0.05) pDraft.stereoBalanceDb else next.stereoBalanceDb,
                        volRampPeriodMs = pDraft.volRampPeriodMs ?: next.volRampPeriodMs,
                        volRampCurve = pDraft.volRampCurve ?: next.volRampCurve,
                    )
                }
                if (pDraft.hasBassEdits) {
                    next = next.copy(
                        pbeEnabledOverride = pDraft.pbeEnabledOverride ?: next.pbeEnabledOverride,
                        pbeRealBassMixRatio = pDraft.pbeRealBassMixRatio ?: next.pbeRealBassMixRatio,
                        pbeBassColorRatio = pDraft.pbeBassColorRatio ?: next.pbeBassColorRatio,
                        pbeMakeupGainDb = pDraft.pbeMakeupGainDb ?: next.pbeMakeupGainDb,
                        bassBoostEnabledOverride = pDraft.bassBoostEnabledOverride ?: next.bassBoostEnabledOverride,
                        bassBoostStrength = pDraft.bassBoostStrength ?: next.bassBoostStrength,
                        virtualizerEnabledOverride = pDraft.virtualizerEnabledOverride ?: next.virtualizerEnabledOverride,
                        virtualizerStrength = pDraft.virtualizerStrength ?: next.virtualizerStrength,
                    )
                }
                if (pDraft.hasMfcEdits) {
                    next = next.copy(
                        mfcSampleRateHz = pDraft.mfcSampleRateHz ?: next.mfcSampleRateHz,
                        mfcBitWidth = pDraft.mfcBitWidth ?: next.mfcBitWidth,
                        mfcDynamicResampler = pDraft.mfcDynamicResampler ?: next.mfcDynamicResampler,
                        mfcResamplerQuality = pDraft.mfcResamplerQuality ?: next.mfcResamplerQuality,
                    )
                }
                if (pDraft.hasLegacyResamplerEdits) {
                    next = next.copy(
                        legacyResamplerMode = pDraft.legacyResamplerMode ?: next.legacyResamplerMode,
                        legacyResamplerDelayType = pDraft.legacyResamplerDelayType ?: next.legacyResamplerDelayType,
                    )
                }
                if (pDraft.hasMsppEdits) {
                    next = next.copy(
                        msppEnabledOverride = pDraft.msppEnabledOverride ?: next.msppEnabledOverride,
                    )
                }
                if (pDraft.hasSpeakerProtEdits) {
                    next = next.copy(
                        spMasterEnabledOverride = pDraft.spMasterEnabledOverride ?: next.spMasterEnabledOverride,
                        spHpfEnabledOverride = pDraft.spHpfEnabledOverride ?: next.spHpfEnabledOverride,
                        spThermalEnabledOverride = pDraft.spThermalEnabledOverride ?: next.spThermalEnabledOverride,
                        spExcursionEnabledOverride = pDraft.spExcursionEnabledOverride ?: next.spExcursionEnabledOverride,
                        spAcmEnabledOverride = pDraft.spAcmEnabledOverride ?: next.spAcmEnabledOverride,
                        spDcExcursionEnabledOverride = pDraft.spDcExcursionEnabledOverride ?: next.spDcExcursionEnabledOverride,
                        spDcFeedbackEnabledOverride = pDraft.spDcFeedbackEnabledOverride ?: next.spDcFeedbackEnabledOverride,
                        spLinearizationEnabledOverride = pDraft.spLinearizationEnabledOverride ?: next.spLinearizationEnabledOverride,
                        spHpfOrder = pDraft.spHpfOrder ?: next.spHpfOrder,
                        spHpfCutoffHz = pDraft.spHpfCutoffHz ?: next.spHpfCutoffHz,
                        spXmaxMm = pDraft.spXmaxMm ?: next.spXmaxMm,
                        spExcursionModelScaleDb = pDraft.spExcursionModelScaleDb ?: next.spExcursionModelScaleDb,
                        spExcursionGainLimitDb = pDraft.spExcursionGainLimitDb ?: next.spExcursionGainLimitDb,
                        spTmaxCelsius = pDraft.spTmaxCelsius ?: next.spTmaxCelsius,
                        spTmarginCelsius = pDraft.spTmarginCelsius ?: next.spTmarginCelsius,
                        spMaxPowerWatts = pDraft.spMaxPowerWatts ?: next.spMaxPowerWatts,
                        spPowerLimiterMode = pDraft.spPowerLimiterMode ?: next.spPowerLimiterMode,
                    )
                }
                next
            }
        }
        if (hydrated.globalResamplerPreset != null) {
            result = result.copy(globalResamplerPreset = hydrated.globalResamplerPreset)
        }
        return result
    }

    val hasAnyEdits: Boolean
        get() = tracts.values.any { it.hasAnyEdits } ||
            sharedStreamDraft.hasAnyEdits ||
            globalResamplerPreset != null ||
            preservedExtraOperations.any { it.enabled }
}

fun channelSelectorForScope(scope: AcdbChannelScope): AcdbChannelSelector = when (scope) {
    AcdbChannelScope.ALL_CHANNELS -> AcdbChannelSelector.ALL
    AcdbChannelScope.CHANNEL_L_PRIMARY -> AcdbChannelSelector.LEFT_TOP_ONLY
    AcdbChannelScope.CHANNEL_R_SECONDARY -> AcdbChannelSelector.RIGHT_BOTTOM_ONLY
    AcdbChannelScope.CHANNEL_C_TERTIARY -> AcdbChannelSelector.CENTER_TERTIARY_ONLY
    AcdbChannelScope.CHANNEL_4_QUATERNARY -> AcdbChannelSelector.CHANNEL_4_ONLY
    else -> AcdbChannelSelector(scope = scope)
}

// ============================================================================
// Pure Math Engine for the 3 Stage 5 Interactive Charts
// ============================================================================

data class AcdbDynamicsChartModel(
    val stockCurve: List<DynamicsTransferPoint>,
    val activeCurve: List<DynamicsTransferPoint>,
    val stockLimiterDbfs: Double,
    val activeLimiterDbfs: Double,
    val activeLimiterEnabled: Boolean,
    val activeBandIndex: Int,
    val activeBandThresholdDbfs: Double,
    val activeBandRatio: Double,
    val activeBandMakeupDb: Double,
    val activeBandDrcEnabled: Boolean,
)

data class AcdbMbdrcBandVisual(
    val index: Int,
    val lowFreqHz: Double,
    val highFreqHz: Double,
    val stockMakeupDb: Double,
    val activeMakeupDb: Double,
    val stockThresholdDbfs: Double,
    val activeThresholdDbfs: Double,
    val activeRatio: Double,
    val activeDrcEnabled: Boolean,
    val activeMuted: Boolean,
)

data class AcdbMbdrcBandsChartModel(
    val bands: List<AcdbMbdrcBandVisual>,
    val crossoverFreqsHz: List<Int>,
    val hasEditableCrossovers: Boolean,
)

data class AcdbEqChartModel(
    val frequenciesHz: List<Double>,
    val stockDb: List<Double>,
    val userDeltaDb: List<Double>,
    val activeTotalDb: List<Double>,
    val selectedBandDb: List<Double>,
    val sampleRateHz: Int,
)

data class AcdbVolumeStepsChartModel(
    val stockStepsDb: List<Double>,
    val activeStepsDb: List<Double>,
    val midLiftDb: Double,
    val gainDeltaDb: Double,
)

data class AcdbSpeakerProtChartModel(
    val freqsHz: List<Double>,
    val stockHpfDb: List<Double>,
    val activeHpfDb: List<Double>,
    val stockExcursionDb: List<Double>,
    val activeExcursionDb: List<Double>,
    val stockCutoffHz: Double?,
    val activeCutoffHz: Double?,
    val activeOrder: Int,
    val resonancePeakHz: Double?,
    val hpfActiveInChain: Boolean,
    val excursionActiveInChain: Boolean,
)

object AcdbTunerCurveMath {

    const val MIN_FREQ_HZ: Double = 20.0
    const val MAX_FREQ_HZ: Double = 20_000.0
    const val DEFAULT_EQ_POINTS: Int = 96

    /**
     * Computes Graph 1 (`Input dBFS -> Output dBFS` from `-90..0 dBFS`) comparing stock vs draft.
     */
    fun computeDynamicsTransfer(
        mbdrc: AcdbMbdrcSnapshot?,
        sal: AcdbSalSnapshot?,
        draft: AcdbTractTunerDraft,
        selectedBandIndex: Int,
    ): AcdbDynamicsChartModel {
        val ch = mbdrc?.channelFor(draft.channelScope)
        val bandCount = ch?.bands?.size ?: 0
        val safeBandIdx = if (bandCount > 0) selectedBandIndex.coerceIn(0, bandCount - 1) else 0
        val stockBand = ch?.bands?.getOrNull(safeBandIdx)

        val stockMbdrcModOn = mbdrc?.moduleEnabled != false
        val stockBandForStock = if (stockMbdrcModOn) stockBand else null
        val stockMbdrcLimOn = stockMbdrcModOn && mbdrc?.limiterEnabled == true
        val stockMbdrcLimThr = ch?.limiterThresholdDbfs ?: 0.0
        val stockMbdrcLimMakeup = ch?.limiterMakeupGainDb ?: 0.0
        val stockSalOn = sal?.enabled == true && sal.limiter != null
        val stockSalThr = sal?.limiter?.thresholdDbfs ?: 0.0

        val effectiveStockLimOn = stockMbdrcLimOn || stockSalOn
        val effectiveStockLimThr = when {
            stockMbdrcLimOn && stockSalOn -> min(stockMbdrcLimThr, stockSalThr)
            stockMbdrcLimOn -> stockMbdrcLimThr
            stockSalOn -> stockSalThr
            else -> 0.0
        }

        val stockCurve = AcdbDynamicsCurveMath.evaluateSubbandAndLimiterCurve(
            subband = stockBandForStock,
            limiterEnabled = effectiveStockLimOn,
            limiterThresholdDbfs = effectiveStockLimThr,
            limiterMakeupDb = if (stockMbdrcLimOn) stockMbdrcLimMakeup else 0.0,
            minInputDbfs = -90.0,
            maxInputDbfs = 0.0,
            stepDb = 2.0,
        )

        val bandOverride = draft.bandOverrides[safeBandIdx]
        val hasBandOrLimTune = (bandOverride != null && bandOverride.isModified) ||
            draft.limiterThresholdDbfs != null || draft.limiterMakeupGainDb != null
        val activeMbdrcModOn = stockMbdrcModOn || hasBandOrLimTune
        val activeBand = if (!activeMbdrcModOn) {
            null
        } else {
            stockBand?.let { base ->
                var cur = if (draft.bypassSubbandCompression) base.withCompressionBypassed(resetMakeupToZeroDb = false) else base
                if (bandOverride != null && bandOverride.isModified) {
                    cur = cur.withTuning(
                        drcEnabled = bandOverride.drcEnabled ?: cur.isDrcEnabled,
                        makeupGainDb = bandOverride.makeupGainDb ?: cur.makeupGainDb,
                        downCompThresholdDbfs = bandOverride.downCompThresholdDbfs ?: cur.downCompThresholdDbfs,
                        downCompRatio = bandOverride.downCompRatio ?: cur.downCompRatio,
                    )
                }
                cur
            }
        }

        val activeMbdrcLimOn = when {
            draft.bypassLimiter -> false
            draft.limiterThresholdDbfs != null -> true
            else -> stockMbdrcLimOn
        }
        val activeMbdrcLimThr = when {
            draft.bypassLimiter -> 0.0
            draft.limiterThresholdDbfs != null -> draft.limiterThresholdDbfs
            else -> stockMbdrcLimThr
        }
        val activeMbdrcLimMakeup = draft.limiterMakeupGainDb ?: stockMbdrcLimMakeup

        val activeSalOn = draft.effectiveSalEnabled(sal) && (sal?.limiter != null || draft.salThresholdDbfs != null)
        val activeSalThr = if (!activeSalOn) {
            0.0
        } else {
            draft.salThresholdDbfs ?: stockSalThr
        }

        val effectiveActiveLimOn = activeMbdrcLimOn || activeSalOn
        val effectiveActiveLimThr = when {
            activeMbdrcLimOn && activeSalOn -> min(activeMbdrcLimThr, activeSalThr)
            activeMbdrcLimOn -> activeMbdrcLimThr
            activeSalOn -> activeSalThr
            else -> 0.0
        }

        val activeCurve = AcdbDynamicsCurveMath.evaluateSubbandAndLimiterCurve(
            subband = activeBand,
            limiterEnabled = effectiveActiveLimOn,
            limiterThresholdDbfs = effectiveActiveLimThr,
            limiterMakeupDb = if (activeMbdrcLimOn) activeMbdrcLimMakeup else 0.0,
            minInputDbfs = -90.0,
            maxInputDbfs = 0.0,
            stepDb = 2.0,
        )

        return AcdbDynamicsChartModel(
            stockCurve = stockCurve,
            activeCurve = activeCurve,
            stockLimiterDbfs = effectiveStockLimThr,
            activeLimiterDbfs = effectiveActiveLimThr,
            activeLimiterEnabled = effectiveActiveLimOn,
            activeBandIndex = safeBandIdx,
            activeBandThresholdDbfs = activeBand?.downCompThresholdDbfs ?: -18.0,
            activeBandRatio = activeBand?.downCompRatio ?: 1.0,
            activeBandMakeupDb = activeBand?.makeupGainDb ?: 0.0,
            activeBandDrcEnabled = activeBand?.isDrcEnabled == true,
        )
    }

    /**
     * Computes Graph 2 (Multi-band MBDRC crossover regions and per-band makeup / DRC state).
     */
    fun computeMbdrcBands(
        mbdrc: AcdbMbdrcSnapshot?,
        draft: AcdbTractTunerDraft,
    ): AcdbMbdrcBandsChartModel {
        val ch = mbdrc?.channelFor(draft.channelScope)
            ?: return AcdbMbdrcBandsChartModel(emptyList(), emptyList(), false)
        val n = ch.bands.size.coerceAtLeast(1)
        val rawXovers = (draft.crossoverFreqsHz ?: ch.crossoverFreqsHz)
            .filter { it in 40..18_000 }
            .sorted()
            .take((n - 1).coerceAtLeast(0))

        val effectiveXovers: List<Int> = if (rawXovers.size == n - 1) {
            rawXovers
        } else {
            estimateLogCrossovers(n)
        }

        val edges = buildList {
            add(MIN_FREQ_HZ)
            effectiveXovers.forEach { add(it.toDouble()) }
            add(MAX_FREQ_HZ)
        }

        val visuals = ch.bands.mapIndexed { idx, stockBand ->
            val ov = draft.bandOverrides[idx]
            val baseDrcOn = if (draft.bypassSubbandCompression) false else stockBand.isDrcEnabled
            val activeDrcOn = ov?.drcEnabled ?: baseDrcOn
            val stockMuted = ch.bandMutes.getOrElse(idx) { false }
            val activeMuted = ov?.muted ?: stockMuted
            AcdbMbdrcBandVisual(
                index = idx,
                lowFreqHz = edges[idx],
                highFreqHz = edges[idx + 1],
                stockMakeupDb = stockBand.makeupGainDb,
                activeMakeupDb = ov?.makeupGainDb ?: stockBand.makeupGainDb,
                stockThresholdDbfs = stockBand.downCompThresholdDbfs,
                activeThresholdDbfs = ov?.downCompThresholdDbfs ?: stockBand.downCompThresholdDbfs,
                activeRatio = ov?.downCompRatio ?: if (draft.bypassSubbandCompression) 1.0 else stockBand.downCompRatio,
                activeDrcEnabled = activeDrcOn,
                activeMuted = activeMuted,
            )
        }

        return AcdbMbdrcBandsChartModel(
            bands = visuals,
            crossoverFreqsHz = effectiveXovers,
            hasEditableCrossovers = mbdrc.hasEditableCrossovers && n > 1,
        )
    }

    /**
     * Computes Graph 3 (Frequency response of stock factory IIR + user RBJ bands in `20 Hz .. 20 kHz`).
     */
    fun computeEqResponse(
        iir: AcdbIirSnapshot?,
        draft: AcdbTractTunerDraft,
        selectedUserBandIndex: Int?,
        pointCount: Int = DEFAULT_EQ_POINTS,
    ): AcdbEqChartModel = computeEqResponseCore(
        iir = iir,
        channelScope = draft.channelScope,
        eqActive = draft.eqActive,
        eqMode = draft.eqMode,
        eqPregainDeltaDb = draft.eqPregainDeltaDb,
        eqBands = draft.eqBands,
        selectedUserBandIndex = selectedUserBandIndex,
        pointCount = pointCount,
    )

    fun computeSharedEqResponse(
        iir: AcdbIirSnapshot?,
        draft: AcdbSharedStreamPpDraft,
        selectedUserBandIndex: Int?,
        pointCount: Int = DEFAULT_EQ_POINTS,
    ): AcdbEqChartModel = computeEqResponseCore(
        iir = iir,
        channelScope = AcdbChannelScope.ALL_CHANNELS,
        eqActive = draft.eqActive,
        eqMode = draft.eqMode,
        eqPregainDeltaDb = draft.eqPregainDeltaDb,
        eqBands = draft.eqBands,
        selectedUserBandIndex = selectedUserBandIndex,
        pointCount = pointCount,
    )

    private fun computeEqResponseCore(
        iir: AcdbIirSnapshot?,
        channelScope: AcdbChannelScope,
        eqActive: Boolean,
        eqMode: AcdbIirPatchMode,
        eqPregainDeltaDb: Double,
        eqBands: List<RbjFilterSpec>,
        selectedUserBandIndex: Int?,
        pointCount: Int,
    ): AcdbEqChartModel {
        val sampleRateHz = (iir?.sampleRateHz ?: 48_000).coerceIn(8_000, 384_000)
        val nyquistCap = sampleRateHz * 0.49
        val freqs = if (nyquistCap < 20_000.0) {
            BiquadDspMath.generateLogFrequencyGrid(
                sampleRateHz = sampleRateHz,
                pointCount = pointCount,
                minFreqHz = 20.0,
                maxFreqCapHz = nyquistCap.coerceAtLeast(100.0),
            ).toList()
        } else {
            generateUiLogFreqGrid(pointCount)
        }
        val freqsArray = freqs.toDoubleArray()
        val ch = iir?.channelFor(channelScope)

        val rawStagesCurve = if (ch != null && ch.stages.isNotEmpty()) {
            BiquadDspMath.evaluateCascadeResponse(
                stages = ch.stages,
                sampleRateHz = sampleRateHz,
                pregainDb = ch.pregainDb,
                frequenciesHz = freqsArray,
            ).map { it.magnitudeDb }
        } else {
            val basePregain = ch?.pregainDb ?: 0.0
            List(freqs.size) { basePregain }
        }

        val stockEffectiveOn = iir?.moduleEnabled == true && ch?.enabled == true
        val stockCurve = if (stockEffectiveOn) {
            rawStagesCurve
        } else {
            List(freqs.size) { 0.0 }
        }

        val userBiquads = eqBands.map { spec ->
            BiquadDspMath.synthesizeRbj(spec, sampleRateHz)
        }
        val userCurve = if (userBiquads.isNotEmpty()) {
            BiquadDspMath.evaluateCascadeResponse(
                stages = userBiquads,
                sampleRateHz = sampleRateHz,
                pregainDb = 0.0,
                frequenciesHz = freqsArray,
            ).map { it.magnitudeDb }
        } else {
            List(freqs.size) { 0.0 }
        }

        val activeTotal = if (!eqActive) {
            stockCurve
        } else {
            when (eqMode) {
                AcdbIirPatchMode.FLATTEN_BYPASS -> {
                    val baseGain = (ch?.pregainDb ?: 0.0) + eqPregainDeltaDb
                    List(freqs.size) { baseGain }
                }

                AcdbIirPatchMode.REPLACE_CASCADE -> {
                    val baseGain = (ch?.pregainDb ?: 0.0) + eqPregainDeltaDb
                    userCurve.map { it + baseGain }
                }

                AcdbIirPatchMode.APPEND_CASCADE -> {
                    List(freqs.size) { i ->
                        rawStagesCurve[i] + userCurve[i] + eqPregainDeltaDb
                    }
                }
            }
        }

        val selectedBandCurve = if (
            eqActive &&
            eqMode != AcdbIirPatchMode.FLATTEN_BYPASS &&
            selectedUserBandIndex != null &&
            selectedUserBandIndex in userBiquads.indices
        ) {
            BiquadDspMath.evaluateCascadeResponse(
                stages = listOf(userBiquads[selectedUserBandIndex]),
                sampleRateHz = sampleRateHz,
                pregainDb = 0.0,
                frequenciesHz = freqsArray,
            ).map { it.magnitudeDb }
        } else {
            emptyList()
        }

        return AcdbEqChartModel(
            frequenciesHz = freqs,
            stockDb = stockCurve,
            userDeltaDb = userCurve,
            activeTotalDb = activeTotal,
            selectedBandDb = selectedBandCurve,
            sampleRateHz = sampleRateHz,
        )
    }

    /**
     * Computes Graph 4 (Stepped DSP volume curve `Step 1..N` comparing factory vs reshaped + offset).
     */
    fun computeVolumeStepsCurve(
        gain: AcdbGainSnapshot?,
        draft: AcdbTractTunerDraft,
    ): AcdbVolumeStepsChartModel = computeVolumeStepsCurve(
        gain = gain,
        gainDeltaDb = draft.gainDeltaDb,
        volCurveMidLiftDb = draft.volCurveMidLiftDb,
    )

    fun computeVolumeStepsCurve(
        gain: AcdbGainSnapshot?,
        gainDeltaDb: Double,
        volCurveMidLiftDb: Double,
    ): AcdbVolumeStepsChartModel {
        val stock = gain?.volumeStepsDb.orEmpty()
        if (stock.isEmpty()) {
            return AcdbVolumeStepsChartModel(
                stockStepsDb = emptyList(),
                activeStepsDb = emptyList(),
                midLiftDb = volCurveMidLiftDb,
                gainDeltaDb = gainDeltaDb,
            )
        }
        val reshaped = AcdbVolumeCurveMath.reshapeAscendingSteps(stock, volCurveMidLiftDb)
        val active = if (abs(gainDeltaDb) >= 1e-4) {
            reshaped.map { it + gainDeltaDb }
        } else {
            reshaped
        }
        return AcdbVolumeStepsChartModel(
            stockStepsDb = stock,
            activeStepsDb = active,
            midLiftDb = volCurveMidLiftDb,
            gainDeltaDb = gainDeltaDb,
        )
    }

    fun generateUiLogFreqGrid(pointCount: Int = DEFAULT_EQ_POINTS): List<Double> =
        generateLogFreqGrid(MIN_FREQ_HZ, MAX_FREQ_HZ, pointCount)

    fun generateLogFreqGrid(minHz: Double, maxHz: Double, pointCount: Int = DEFAULT_EQ_POINTS): List<Double> {
        val n = pointCount.coerceIn(16, 512)
        val logMin = ln(minHz.coerceAtLeast(5.0))
        val logMax = ln(maxHz.coerceAtLeast(minHz + 1.0))
        return List(n) { i ->
            val t = i.toDouble() / (n - 1).toDouble()
            exp(logMin + (logMax - logMin) * t)
        }
    }

    /**
     * Evaluates the Speaker Protection V2 HPF frequency response (20 Hz .. 4 kHz) and overlays
     * the normalized 48-tap FIR excursion resonance spectrum `X(f)` shifted by Xmax / model scale.
     */
    fun computeSpeakerProtectionChart(
        sp: AcdbSpeakerProtectionSnapshot,
        draft: AcdbTractTunerDraft,
        pointCount: Int = DEFAULT_EQ_POINTS,
    ): AcdbSpeakerProtChartModel {
        val freqs = generateLogFreqGrid(20.0, 4_000.0, pointCount)
        val masterOn = draft.spMasterEnabledOverride ?: sp.masterEnabled
        val hpfOn = masterOn && (draft.spHpfEnabledOverride ?: sp.hpfFeatureEnabled)
        val exOn = masterOn && (draft.spExcursionEnabledOverride ?: sp.excursionFeatureEnabled)

        val stockHpfDb = if (sp.masterEnabled && sp.hpfFeatureEnabled && sp.hpfConfig != null) {
            freqs.map { f -> sp.hpfConfig.magnitudeDbAt(f, sp.sampleRateHz).coerceIn(-48.0, 6.0) }
        } else {
            List(freqs.size) { 0.0 }
        }

        val activeOrder = draft.spHpfOrder ?: sp.stockHpfOrder
        val activeCutoff = draft.spHpfCutoffHz ?: sp.stockHpfCutoffHz
        val activeHpfDb = when {
            !hpfOn || activeOrder <= 0 -> List(freqs.size) { 0.0 }
            draft.spHpfOrder == null && draft.spHpfCutoffHz == null && sp.hpfConfig != null ->
                freqs.map { f -> sp.hpfConfig.magnitudeDbAt(f, sp.sampleRateHz).coerceIn(-48.0, 6.0) }
            else -> {
                val base = sp.hpfConfig ?: SpV2HpfConfig(
                    version = 1,
                    stages = List(SpV2HpfConfig.MAX_STAGES) { com.nlsound.core.audio.acdb.codec.SpV2HpfStage.ZERO_UNUSED },
                )
                val synth = base.withButterworthHpf(
                    cutoffHz = activeCutoff ?: 100.0,
                    order = activeOrder,
                    sampleRateHz = sp.sampleRateHz,
                )
                freqs.map { f -> synth.magnitudeDbAt(f, sp.sampleRateHz).coerceIn(-48.0, 6.0) }
            }
        }

        val (stockExDb, peakHz) = sp.excursionConfig?.evaluateResonanceSpectrumDb(freqs)
            ?: sp.audioReachDynamicConfig?.evaluateResonanceSpectrumDb(freqs)
            ?: (emptyList<Double>() to sp.resonancePeakHz)

        val scaleDb = draft.spExcursionModelScaleDb ?: 0.0
        val xmaxShiftDb = if (
            sp.stockXmaxMm != null && sp.stockXmaxMm > 0.0 &&
            draft.spXmaxMm != null && draft.spXmaxMm > 0.0
        ) {
            20.0 * log10(sp.stockXmaxMm / draft.spXmaxMm)
        } else {
            0.0
        }
        val activeExDb = stockExDb.map { db -> (db + scaleDb + xmaxShiftDb).coerceIn(-48.0, 12.0) }

        return AcdbSpeakerProtChartModel(
            freqsHz = freqs,
            stockHpfDb = stockHpfDb,
            activeHpfDb = activeHpfDb,
            stockExcursionDb = stockExDb,
            activeExcursionDb = activeExDb,
            stockCutoffHz = sp.stockHpfCutoffHz,
            activeCutoffHz = if (hpfOn && activeOrder > 0) (activeCutoff ?: 100.0) else null,
            activeOrder = if (hpfOn) activeOrder else 0,
            resonancePeakHz = peakHz ?: sp.resonancePeakHz,
            hpfActiveInChain = hpfOn,
            excursionActiveInChain = exOn,
        )
    }

    private fun estimateLogCrossovers(numBands: Int): List<Int> {
        if (numBands <= 1) return emptyList()
        val logMin = ln(80.0)
        val logMax = ln(10_000.0)
        return List(numBands - 1) { idx ->
            val t = (idx + 1).toDouble() / numBands.toDouble()
            val hz = exp(logMin + (logMax - logMin) * t)
            ((hz / 10.0).roundToInt() * 10).coerceIn(50, 16_000)
        }
    }
}

// ============================================================================
// Bidirectional Codec: Friendly Tuner Draft Bundle <-> Declarative AcdbPatchRecipe
// ============================================================================

object AcdbTunerRecipeCodec {

    private const val ID_PREFIX = "tuner_"
    const val OEM_CLONE_ID_PREFIX = "tuner_oem_clone_"

    fun toRecipe(
        bundle: AcdbTunerDraftBundle,
        targetDeviceHint: String = "",
        nowEpochMs: Long = System.currentTimeMillis(),
    ): AcdbPatchRecipe {
        val ops = mutableListOf<AcdbRecipeOperationEntry>()

        for (tract in FRIENDLY_ACDB_TRACTS) {
            val d = bundle.tracts[tract] ?: continue
            if (!d.hasAnyEdits) continue
            val tag = tract.name.lowercase()
            val chSel = channelSelectorForScope(d.channelScope)
            val tractTarget = AcdbTargetSelector(
                tractCategories = setOf(tract),
                ppScope = AcdbPpScope.DEVICE_PP_ONLY,
                channelSelector = chSel,
            )
            val globalTractTarget = AcdbTargetSelector(
                tractCategories = setOf(tract),
                ppScope = AcdbPpScope.DEVICE_PP_ONLY,
            )

            // 1. MBDRC bypass (if requested and module isn't explicitly turned off)
            if (d.mbdrcEnabledOverride != false && (d.bypassLimiter || d.bypassSubbandCompression)) {
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_mbdrc_bypass",
                    label = "${tract.name}: MBDRC Bypass",
                    target = tractTarget,
                    operation = AcdbRecipeOperation.MbdrcBypass(
                        bypassLimiter = d.bypassLimiter,
                        bypassSubbandCompression = d.bypassSubbandCompression,
                    ),
                )
            }

            // 2. MBDRC module enable & fine tuning (limiter threshold/makeup, per-band overrides, crossovers)
            val bandOverrides = if (d.mbdrcEnabledOverride == false) {
                emptyList()
            } else {
                d.bandOverrides.entries
                    .sortedBy { it.key }
                    .filter { it.value.isModified }
                    .map { (idx, ov) ->
                        MbdrcBandOverride(
                            bandIndex = idx,
                            drcEnabled = ov.drcEnabled,
                            muted = ov.muted,
                            makeupGainDb = ov.makeupGainDb,
                            downCompThresholdDbfs = ov.downCompThresholdDbfs,
                            downCompRatio = ov.downCompRatio,
                        )
                    }
            }
            if (
                d.mbdrcEnabledOverride != null ||
                (!d.bypassLimiter && (d.limiterThresholdDbfs != null || d.limiterMakeupGainDb != null)) ||
                bandOverrides.isNotEmpty() ||
                d.crossoverFreqsHz != null
            ) {
                val isDisableOnly = d.mbdrcEnabledOverride == false
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_mbdrc_tune",
                    label = if (isDisableOnly) "${tract.name}: MBDRC OFF" else "${tract.name}: MBDRC Tune",
                    target = if (isDisableOnly) globalTractTarget else tractTarget,
                    operation = AcdbRecipeOperation.MbdrcTune(
                        moduleEnabled = d.mbdrcEnabledOverride,
                        limiterEnabled = if (isDisableOnly || d.bypassLimiter) null else if (d.limiterThresholdDbfs != null) true else null,
                        limiterThresholdDbfs = if (isDisableOnly || d.bypassLimiter) null else d.limiterThresholdDbfs,
                        limiterMakeupGainDb = if (isDisableOnly || d.bypassLimiter) null else d.limiterMakeupGainDb,
                        bandOverrides = bandOverrides,
                        crossoverFreqsHz = if (isDisableOnly) null else d.crossoverFreqsHz,
                    ),
                )
            }

            // 3. SAL Limiter
            if (d.hasSalEdits) {
                val resolvedSalEn = when {
                    d.salBypass -> false
                    d.salEnabledOverride != null -> d.salEnabledOverride
                    d.salThresholdDbfs != null || d.salMakeupGainDb != null -> true
                    else -> null
                }
                val resolvedSalBypass = d.salBypass || d.salEnabledOverride == false
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_sal",
                    label = "${tract.name}: SAL Limiter",
                    target = globalTractTarget,
                    operation = AcdbRecipeOperation.SalLimiterTune(
                        enabled = resolvedSalEn,
                        bypassToZeroDbfs = resolvedSalBypass,
                        thresholdDbfs = if (resolvedSalBypass) null else d.salThresholdDbfs,
                        makeupGainDb = if (resolvedSalBypass) null else d.salMakeupGainDb,
                    ),
                )
            }

            // 4. Parametric EQ / MSIIR / Legacy IIR
            if (d.hasEqEdits) {
                val eqDisableOnly = d.eqEnabledOverride == false
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_eq",
                    label = if (eqDisableOnly) "${tract.name}: Parametric EQ OFF" else "${tract.name}: Parametric EQ (${d.eqMode.name})",
                    target = tractTarget,
                    operation = AcdbRecipeOperation.ParametricIirEq(
                        mode = if (eqDisableOnly) AcdbIirPatchMode.APPEND_CASCADE else d.eqMode,
                        enabled = if (eqDisableOnly) false else true,
                        pregainDeltaDb = if (eqDisableOnly) null else d.eqPregainDeltaDb.takeIf { abs(it) >= 0.05 },
                        bands = if (eqDisableOnly || d.eqMode == AcdbIirPatchMode.FLATTEN_BYPASS) emptyList() else d.eqBands,
                    ),
                )
            }

            // 5. Gain, Volume Curve Mid-Lift, Stereo Balance & VOL_CTRL Soft-Stepping Ramp
            if (d.hasGainEdits) {
                val gainDelta = d.gainDeltaDb.takeIf { abs(it) >= 0.05 }
                val midLift = d.volCurveMidLiftDb.takeIf { abs(it) >= 0.05 }
                val balance = d.stereoBalanceDb.takeIf { abs(it) >= 0.05 }
                val rampMs = d.volRampPeriodMs?.coerceAtLeast(0)?.toUInt()
                val rampCurve = d.volRampCurve?.coerceAtLeast(0)?.toUInt()
                val labelParts = buildList {
                    if (gainDelta != null) add("Gain ${String.format(java.util.Locale.US, "%+.1f", gainDelta)} dB")
                    if (midLift != null) add("VolCurve ${String.format(java.util.Locale.US, "%+.1f", midLift)} dB")
                    if (balance != null) add("Bal ${String.format(java.util.Locale.US, "%+.1f", balance)} dB")
                    if (rampMs != null) add("Ramp ${rampMs}ms")
                    if (rampCurve != null) add("Curve $rampCurve")
                }
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_gain",
                    label = "${tract.name}: ${labelParts.joinToString(" · ").ifEmpty { "Gain & VolCtrl" }}",
                    target = tractTarget,
                    operation = AcdbRecipeOperation.GainAndVolCtrlTune(
                        gainDeltaDb = gainDelta,
                        volumeCurveMidLiftDb = midLift,
                        stereoBalanceDb = balance,
                        rampPeriodMs = rampMs,
                        rampingCurve = rampCurve,
                    ),
                )
            }

            // 6. Bass & PBE (DevicePP / Legacy per-device)
            if (d.hasBassEdits) {
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_bass",
                    label = "${tract.name}: Bass & PBE",
                    target = globalTractTarget,
                    operation = AcdbRecipeOperation.BassAndPbeTune(
                        pbeEnabled = d.pbeEnabledOverride,
                        realBassMixRatio = d.pbeRealBassMixRatio,
                        bassColorRatio = d.pbeBassColorRatio,
                        pbeMakeupGainDb = d.pbeMakeupGainDb,
                        bassBoostEnabled = d.bassBoostEnabledOverride,
                        bassBoostStrength = d.bassBoostStrength,
                        virtualizerEnabled = d.virtualizerEnabledOverride,
                        virtualizerStrength = d.virtualizerStrength,
                    ),
                )
            }

            // 7. DSP Media Format Converter (MFC & Resampler)
            if (d.hasMfcEdits) {
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_mfc",
                    label = "${tract.name}: DSP Format (${d.mfcSampleRateHz ?: "stock"} Hz / ${d.mfcBitWidth ?: "stock"} bit)",
                    target = globalTractTarget,
                    operation = AcdbRecipeOperation.MfcAndResamplerTune(
                        sampleRateHz = d.mfcSampleRateHz,
                        bitWidth = d.mfcBitWidth,
                        dynamicResamplerEnable = d.mfcDynamicResampler,
                        resamplerQuality = d.mfcResamplerQuality,
                    ),
                )
            }

            // 7B. Legacy QDSP6 THD Resampler mode (0x10719 / 0x10911 DYNAMIC_RESAMPLER_MODE_CONFIG)
            if (d.hasLegacyResamplerEdits) {
                val lrLabel = when {
                    d.legacyResamplerMode == 1 && d.legacyResamplerDelayType == 1 -> " (Dynamic · LowDelay)"
                    d.legacyResamplerMode == 1 -> " (Dynamic)"
                    d.legacyResamplerMode == 0 -> " (Generic)"
                    else -> ""
                }
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_legacy_resampler",
                    label = "${tract.name}: THD Resampler$lrLabel",
                    target = globalTractTarget,
                    operation = AcdbRecipeOperation.MfcAndResamplerTune(
                        legacyResamplerMode = d.legacyResamplerMode,
                        legacyResamplerDelayType = d.legacyResamplerDelayType,
                    ),
                )
            }

            // 8. Hardware ADSP Multi-Speaker Post-Processing (MSPP, 0x070010de) override in DevicePP
            if (d.msppEnabledOverride != null) {
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_mspp",
                    label = "${tract.name}: ADSP MSPP (${if (d.msppEnabledOverride) "ON" else "OFF"})",
                    target = globalTractTarget.copy(moduleIds = setOf(AcdbKeyCatalog.MID_MSPP)),
                    operation = AcdbRecipeOperation.ModuleEnableOverride(
                        enabled = d.msppEnabledOverride,
                    ),
                )
            }

            // 8B. Qualcomm AudioSphere speaker spatializer (0x07001063) in DevicePP
            if (d.hasAudioSphereEdits) {
                val asDisableOnly = d.audioSphereEnabledOverride == false
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_audiosphere",
                    label = "${tract.name}: AudioSphere (${if (asDisableOnly) "OFF" else "ON"})",
                    target = globalTractTarget.copy(moduleIds = setOf(AcdbKeyCatalog.MID_AUDIOSPHERE)),
                    operation = AcdbRecipeOperation.BassAndPbeTune(
                        audioSphereEnabled = d.audioSphereEnabledOverride,
                        audioSphereStrength = if (asDisableOnly) null else d.audioSphereStrength,
                    ),
                )
            }

            // 9. Qualcomm Feedback Speaker Protection (Legacy V2 & AudioReach V4/V5/V7)
            if (d.hasSpeakerProtEdits) {
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_spkr_prot",
                    label = "${tract.name}: Speaker Protection",
                    target = globalTractTarget.copy(
                        moduleIds = setOf(AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX) + AcdbKeyCatalog.AUDIO_REACH_SP_MIDS,
                    ),
                    operation = AcdbRecipeOperation.SpeakerProtectionTune(
                        masterEnabled = d.spMasterEnabledOverride,
                        hpfFeatureEnabled = d.spHpfEnabledOverride,
                        thermalFeatureEnabled = d.spThermalEnabledOverride,
                        excursionFeatureEnabled = d.spExcursionEnabledOverride,
                        acmFeatureEnabled = d.spAcmEnabledOverride,
                        dcExcursionFeatureEnabled = d.spDcExcursionEnabledOverride,
                        dcFeedbackFeatureEnabled = d.spDcFeedbackEnabledOverride,
                        linearizationFeatureEnabled = d.spLinearizationEnabledOverride,
                        hpfOrder = d.spHpfOrder,
                        hpfCutoffHz = d.spHpfCutoffHz,
                        xmaxMm = d.spXmaxMm,
                        excursionModelScaleDb = d.spExcursionModelScaleDb?.takeIf { abs(it) >= 0.05 },
                        excursionGainLimitDb = d.spExcursionGainLimitDb,
                        tmaxCelsius = d.spTmaxCelsius,
                        tmarginCelsius = d.spTmarginCelsius,
                        maxPowerWatts = d.spMaxPowerWatts,
                        powerLimiterMode = d.spPowerLimiterMode,
                    ),
                )
            }

            // 9. AIG / AGC auto gain enable override
            d.aigEnabledOverride?.let { enabled ->
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_aig",
                    label = "${tract.name}: AIG Auto-Gain (${if (enabled) "ON" else "OFF"})",
                    target = globalTractTarget,
                    operation = AcdbRecipeOperation.AigTune(enabled = enabled),
                )
            }

            // 10. Noise reduction (Fluence/ECNS/NS/EANS) and voice enhancement module toggles
            for ((mid, enabled) in d.moduleEnableOverrides.entries.sortedBy { it.key }) {
                val kind = FRIENDLY_SPECIAL_MODULE_BY_MID[mid]
                val labelName = kind?.shortCode ?: "0x${mid.toString(16)}"
                ops += AcdbRecipeOperationEntry(
                    id = "${ID_PREFIX}${tag}_mod_${mid.toString(16)}",
                    label = "${tract.name}: $labelName (${if (enabled) "ON" else "OFF"})",
                    target = globalTractTarget.copy(moduleIds = setOf(mid)),
                    operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = enabled),
                )
            }
        }

        // Shared StreamPP (Deep Buffer / PCM VolCtrl + Soft Pause, and Offload Effects)
        val sd = bundle.sharedStreamDraft
        val sharedBaseTarget = AcdbTargetSelector(
            tractCategories = FRIENDLY_PLAYBACK_TRACTS.toSet(),
            ppScope = AcdbPpScope.STREAM_PP_SHARED,
        )
        if (sd.hasDeepBufferEdits) {
            ops += AcdbRecipeOperationEntry(
                id = "${ID_PREFIX}shared_stream_vol_softpause",
                label = "Shared StreamPP: Volume / Balance / Soft Pause",
                target = sharedBaseTarget,
                operation = AcdbRecipeOperation.GainAndVolCtrlTune(
                    gainDeltaDb = sd.gainDeltaDb.takeIf { abs(it) >= 0.05 },
                    volumeCurveMidLiftDb = sd.volCurveMidLiftDb.takeIf { abs(it) >= 0.05 },
                    stereoBalanceDb = sd.stereoBalanceDb.takeIf { abs(it) >= 0.05 },
                    rampPeriodMs = sd.volRampPeriodMs?.coerceAtLeast(0)?.toUInt(),
                    rampingCurve = sd.volRampCurve?.coerceAtLeast(0)?.toUInt(),
                    softPauseRampUpMs = sd.softPauseRampMs?.coerceAtLeast(0)?.toUInt(),
                    softPauseRampDownMs = sd.softPauseRampMs?.coerceAtLeast(0)?.toUInt(),
                    softPauseRampCurve = sd.softPauseRampCurve?.coerceAtLeast(0)?.toUInt(),
                ),
            )
        }
        if (sd.hasEqEdits) {
            val eqDisableOnly = sd.eqEnabledOverride == false
            ops += AcdbRecipeOperationEntry(
                id = "${ID_PREFIX}shared_stream_eq",
                label = if (eqDisableOnly) "Shared Offload StreamPP: Popless EQ OFF" else "Shared Offload StreamPP: Popless EQ (${sd.eqMode.name})",
                target = sharedBaseTarget.copy(
                    moduleIds = setOf(AcdbKeyCatalog.MID_POPLESS_EQUALIZER, AcdbKeyCatalog.LEGACY_MID_POPLESS_EQ),
                ),
                operation = AcdbRecipeOperation.ParametricIirEq(
                    mode = if (eqDisableOnly) AcdbIirPatchMode.APPEND_CASCADE else sd.eqMode,
                    enabled = if (eqDisableOnly) false else true,
                    pregainDeltaDb = if (eqDisableOnly) null else sd.eqPregainDeltaDb.takeIf { abs(it) >= 0.05 },
                    bands = if (eqDisableOnly || sd.eqMode == AcdbIirPatchMode.FLATTEN_BYPASS) emptyList() else sd.eqBands,
                ),
            )
        }
        if (sd.hasBassEdits) {
            ops += AcdbRecipeOperationEntry(
                id = "${ID_PREFIX}shared_stream_bass",
                label = "Shared Offload StreamPP: PBE / Bass / Virtualizer",
                target = sharedBaseTarget,
                operation = AcdbRecipeOperation.BassAndPbeTune(
                    pbeEnabled = sd.pbeEnabledOverride,
                    realBassMixRatio = sd.pbeRealBassMixRatio,
                    bassColorRatio = sd.pbeBassColorRatio,
                    pbeMakeupGainDb = sd.pbeMakeupGainDb,
                    bassBoostEnabled = sd.bassBoostEnabledOverride,
                    bassBoostStrength = sd.bassBoostStrength,
                    virtualizerEnabled = sd.virtualizerEnabledOverride,
                    virtualizerStrength = sd.virtualizerStrength,
                ),
            )
        }
        if (sd.hasReverbEdits) {
            val revDisableOnly = sd.reverbEnabledOverride == false
            ops += AcdbRecipeOperationEntry(
                id = "${ID_PREFIX}shared_stream_reverb",
                label = "Shared Offload StreamPP: Reverb (${if (revDisableOnly) "OFF" else "ON"})",
                target = sharedBaseTarget.copy(
                    moduleIds = setOf(AcdbKeyCatalog.MID_REVERB, AcdbKeyCatalog.LEGACY_MID_REVERB),
                ),
                operation = AcdbRecipeOperation.BassAndPbeTune(
                    reverbEnabled = sd.reverbEnabledOverride,
                    reverbPreset = if (revDisableOnly) null else sd.reverbPreset,
                    reverbWetMix = if (revDisableOnly) null else sd.reverbWetMix,
                ),
            )
        }

        // Graph-wide playback resampler override across all clean RX subgraphs (StreamPP + DevicePP)
        bundle.globalResamplerPreset?.let { preset ->
            ops += AcdbRecipeOperationEntry(
                id = "${ID_PREFIX}global_playback_resampler",
                label = "Playback Graph Resampler: ${preset.name}",
                target = AcdbTargetSelector(
                    tractCategories = AcdbKeyCatalog.PLAYBACK_OUTPUT_TRACTS,
                    ppScope = AcdbPpScope.ALL,
                    excludeFeedbackAndCaptureWhenUnspecified = true,
                ),
                operation = AcdbRecipeOperation.MfcAndResamplerTune(
                    resamplerQuality = preset.resamplerType,
                    useHwResampler = preset.useHwResampler,
                    dynamicResamplerEnable = preset.dynamicMode,
                    delayType = preset.delayType,
                ),
            )
        }

        ops += bundle.preservedExtraOperations

        val autoName = bundle.recipeName.ifBlank {
            val activeTags = buildList {
                addAll(bundle.tracts.values.filter { it.hasAnyEdits }.map { it.tract.name })
                if (sd.hasAnyEdits) add("STREAM_PP")
                if (bundle.globalResamplerPreset != null) add("RESAMPLER")
                if (bundle.preservedExtraOperations.any { it.enabled }) add("EXPERT")
            }
            if (activeTags.isEmpty()) "" else "ACDB Custom (${activeTags.joinToString("+")})"
        }

        return AcdbPatchRecipe(
            name = autoName,
            targetDeviceHint = targetDeviceHint,
            createdAtEpochMs = nowEpochMs,
            operations = ops,
        )
    }

    /**
     * Hydrates a Friendly UI draft bundle from an existing [AcdbPatchRecipe] (including
     * both tuner-generated recipes and [AcdbPatchRecipe.Presets]). Any advanced Stage 6
     * operations (e.g. `ModuleEnableOverride`, `CrossGraphClone`, `TypedBlobPatch`) are
     * preserved untouched in [AcdbTunerDraftBundle.preservedExtraOperations].
     */
    fun fromRecipe(recipe: AcdbPatchRecipe?): AcdbTunerDraftBundle {
        if (recipe == null || recipe.operations.isEmpty()) {
            return AcdbTunerDraftBundle()
        }
        val tracts = LinkedHashMap<AcdbTractCategory, AcdbTractTunerDraft>()
        var sharedDraft = AcdbSharedStreamPpDraft()
        var globalResamplerPreset: AcdbGlobalResamplerPreset? = null
        val extra = mutableListOf<AcdbRecipeOperationEntry>()

        fun updateTract(tract: AcdbTractCategory, fn: (AcdbTractTunerDraft) -> AcdbTractTunerDraft) {
            val cur = tracts[tract] ?: AcdbTractTunerDraft(tract = tract)
            tracts[tract] = fn(cur)
        }

        for (entry in recipe.operations) {
            if (!entry.enabled) {
                extra += entry
                continue
            }
            val tgt = entry.target
            val hasGranularCoords = tgt.subgraphIds.isNotEmpty() ||
                tgt.instanceIds.isNotEmpty() ||
                tgt.paramIds.isNotEmpty() ||
                tgt.legacyDeviceIds.isNotEmpty() ||
                tgt.fileNameSuffix != null ||
                tgt.exactKeyVector != null ||
                tgt.requiredKeys.isNotEmpty() ||
                tgt.channelSelector.scope !in setOf(
                    AcdbChannelScope.ALL_CHANNELS,
                    AcdbChannelScope.CHANNEL_L_PRIMARY,
                    AcdbChannelScope.CHANNEL_R_SECONDARY,
                    AcdbChannelScope.CHANNEL_C_TERTIARY,
                    AcdbChannelScope.CHANNEL_4_QUATERNARY,
                )

            // Hydrate Friendly Global Playback Resampler (StreamPP + DevicePP across PLAYBACK_OUTPUT_TRACTS)
            if (!hasGranularCoords &&
                tgt.ppScope == AcdbPpScope.ALL &&
                tgt.moduleIds.isEmpty() &&
                tgt.tractCategories == AcdbKeyCatalog.PLAYBACK_OUTPUT_TRACTS &&
                entry.operation is AcdbRecipeOperation.MfcAndResamplerTune
            ) {
                val op = entry.operation
                if (op.sampleRateHz == null &&
                    op.bitWidth == null &&
                    op.numChannels == null &&
                    op.iirResamplerOutRateHz == null &&
                    (op.resamplerQuality != null || op.useHwResampler != null || op.dynamicResamplerEnable != null || op.delayType != null)
                ) {
                    globalResamplerPreset = AcdbGlobalResamplerPreset.fromConfig(
                        resamplerType = op.resamplerQuality ?: 0,
                        useHwResampler = op.useHwResampler ?: 0,
                        dynamicMode = op.dynamicResamplerEnable ?: 0,
                        delayType = op.delayType ?: 0,
                    )
                    continue
                }
            }

            // Hydrate Friendly Shared StreamPP operations (VolCtrl + Soft Pause, Popless EQ, PBE/Bass/Virtualizer, Reverb)
            if (!hasGranularCoords && tgt.ppScope == AcdbPpScope.STREAM_PP_SHARED) {
                when (val op = entry.operation) {
                    is AcdbRecipeOperation.GainAndVolCtrlTune -> {
                        val isFriendlySharedGain = (op.gainDeltaDb != null ||
                            op.volumeCurveMidLiftDb != null ||
                            op.stereoBalanceDb != null ||
                            op.rampPeriodMs != null ||
                            op.rampingCurve != null ||
                            op.softPauseRampUpMs != null ||
                            op.softPauseRampDownMs != null ||
                            op.softPauseRampCurve != null) &&
                            op.gainDb == null &&
                            op.stereoLeftGainDb == null &&
                            op.stereoRightGainDb == null &&
                            op.muted == null &&
                            op.rampStepMicros == null
                        if (isFriendlySharedGain) {
                            sharedDraft = sharedDraft.copy(
                                gainDeltaDb = op.gainDeltaDb ?: sharedDraft.gainDeltaDb,
                                volCurveMidLiftDb = op.volumeCurveMidLiftDb ?: sharedDraft.volCurveMidLiftDb,
                                stereoBalanceDb = op.stereoBalanceDb ?: sharedDraft.stereoBalanceDb,
                                volRampPeriodMs = op.rampPeriodMs?.toInt() ?: sharedDraft.volRampPeriodMs,
                                volRampCurve = op.rampingCurve?.toInt() ?: sharedDraft.volRampCurve,
                                softPauseRampMs = (op.softPauseRampUpMs ?: op.softPauseRampDownMs)?.toInt()
                                    ?: sharedDraft.softPauseRampMs,
                                softPauseRampCurve = op.softPauseRampCurve?.toInt()
                                    ?: sharedDraft.softPauseRampCurve,
                            )
                            continue
                        }
                    }

                    is AcdbRecipeOperation.BassAndPbeTune -> {
                        val reverbMids = setOf(AcdbKeyCatalog.MID_REVERB, AcdbKeyCatalog.LEGACY_MID_REVERB)
                        if (tgt.moduleIds.isEmpty() || tgt.moduleIds.all { it in reverbMids }) {
                            sharedDraft = sharedDraft.copy(
                                pbeEnabledOverride = op.pbeEnabled ?: sharedDraft.pbeEnabledOverride,
                                pbeRealBassMixRatio = op.realBassMixRatio ?: sharedDraft.pbeRealBassMixRatio,
                                pbeBassColorRatio = op.bassColorRatio ?: sharedDraft.pbeBassColorRatio,
                                pbeMakeupGainDb = op.pbeMakeupGainDb ?: sharedDraft.pbeMakeupGainDb,
                                bassBoostEnabledOverride = op.bassBoostEnabled ?: sharedDraft.bassBoostEnabledOverride,
                                bassBoostStrength = op.bassBoostStrength ?: sharedDraft.bassBoostStrength,
                                virtualizerEnabledOverride = op.virtualizerEnabled ?: sharedDraft.virtualizerEnabledOverride,
                                virtualizerStrength = op.virtualizerStrength ?: sharedDraft.virtualizerStrength,
                                reverbEnabledOverride = op.reverbEnabled ?: sharedDraft.reverbEnabledOverride,
                                reverbPreset = op.reverbPreset ?: sharedDraft.reverbPreset,
                                reverbWetMix = op.reverbWetMix ?: sharedDraft.reverbWetMix,
                            )
                            continue
                        }
                    }

                    is AcdbRecipeOperation.ParametricIirEq -> {
                        val poplessMids = setOf(AcdbKeyCatalog.MID_POPLESS_EQUALIZER, AcdbKeyCatalog.LEGACY_MID_POPLESS_EQ)
                        if (tgt.moduleIds.isEmpty() || tgt.moduleIds.all { it in poplessMids }) {
                            sharedDraft = if (op.enabled == false && op.bands.isEmpty()) {
                                sharedDraft.copy(
                                    eqEnabledOverride = false,
                                    eqActive = false,
                                )
                            } else {
                                sharedDraft.copy(
                                    eqEnabledOverride = if (op.enabled == true && op.bands.isEmpty() && op.pregainDeltaDb == null && op.mode != AcdbIirPatchMode.FLATTEN_BYPASS) true else sharedDraft.eqEnabledOverride,
                                    eqActive = true,
                                    eqMode = op.mode,
                                    eqPregainDeltaDb = op.pregainDeltaDb ?: sharedDraft.eqPregainDeltaDb,
                                    eqBands = op.bands,
                                )
                            }
                            continue
                        }
                    }

                    is AcdbRecipeOperation.ModuleEnableOverride -> {
                        val reverbMids = setOf(AcdbKeyCatalog.MID_REVERB, AcdbKeyCatalog.LEGACY_MID_REVERB)
                        if (tgt.moduleIds.isNotEmpty() && tgt.moduleIds.all { it in reverbMids }) {
                            sharedDraft = sharedDraft.copy(reverbEnabledOverride = op.enabled)
                            continue
                        }
                    }

                    else -> Unit
                }
            }

            val friendlyTargets = tgt.tractCategories.filter { it in FRIENDLY_ACDB_TRACTS }
            if (!hasGranularCoords &&
                tgt.ppScope == AcdbPpScope.DEVICE_PP_ONLY &&
                tgt.moduleIds == setOf(AcdbKeyCatalog.MID_MSPP) &&
                friendlyTargets.isNotEmpty() &&
                friendlyTargets.size == tgt.tractCategories.size &&
                entry.operation is AcdbRecipeOperation.ModuleEnableOverride
            ) {
                val en = entry.operation.enabled
                for (t in friendlyTargets) {
                    updateTract(t) { it.copy(msppEnabledOverride = en) }
                }
                continue
            }

            if (!hasGranularCoords &&
                tgt.ppScope == AcdbPpScope.DEVICE_PP_ONLY &&
                tgt.moduleIds.size == 1 &&
                tgt.moduleIds.first() in FRIENDLY_SPECIAL_MODULE_BY_MID &&
                friendlyTargets.isNotEmpty() &&
                friendlyTargets.size == tgt.tractCategories.size &&
                entry.operation is AcdbRecipeOperation.ModuleEnableOverride
            ) {
                val mid = tgt.moduleIds.first()
                val en = entry.operation.enabled
                for (t in friendlyTargets) {
                    updateTract(t) { cur ->
                        cur.copy(moduleEnableOverrides = cur.moduleEnableOverrides + (mid to en))
                    }
                }
                continue
            }

            if (!hasGranularCoords &&
                tgt.ppScope == AcdbPpScope.DEVICE_PP_ONLY &&
                tgt.moduleIds == setOf(AcdbKeyCatalog.MID_AUDIOSPHERE) &&
                friendlyTargets.isNotEmpty() &&
                friendlyTargets.size == tgt.tractCategories.size &&
                entry.operation is AcdbRecipeOperation.BassAndPbeTune
            ) {
                val op = entry.operation
                for (t in friendlyTargets) {
                    updateTract(t) { cur ->
                        cur.copy(
                            audioSphereEnabledOverride = op.audioSphereEnabled ?: cur.audioSphereEnabledOverride,
                            audioSphereStrength = op.audioSphereStrength ?: cur.audioSphereStrength,
                        )
                    }
                }
                continue
            }

            val spAllMids = setOf(AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX) + AcdbKeyCatalog.AUDIO_REACH_SP_MIDS
            if (!hasGranularCoords &&
                tgt.ppScope == AcdbPpScope.DEVICE_PP_ONLY &&
                (tgt.moduleIds.isEmpty() || tgt.moduleIds.all { it in spAllMids }) &&
                friendlyTargets.isNotEmpty() &&
                friendlyTargets.size == tgt.tractCategories.size &&
                entry.operation is AcdbRecipeOperation.SpeakerProtectionTune
            ) {
                val op = entry.operation
                for (t in friendlyTargets) {
                    updateTract(t) { cur ->
                        cur.copy(
                            spMasterEnabledOverride = op.masterEnabled ?: cur.spMasterEnabledOverride,
                            spHpfEnabledOverride = op.hpfFeatureEnabled ?: cur.spHpfEnabledOverride,
                            spThermalEnabledOverride = op.thermalFeatureEnabled ?: cur.spThermalEnabledOverride,
                            spExcursionEnabledOverride = op.excursionFeatureEnabled ?: cur.spExcursionEnabledOverride,
                            spAcmEnabledOverride = op.acmFeatureEnabled ?: cur.spAcmEnabledOverride,
                            spDcExcursionEnabledOverride = op.dcExcursionFeatureEnabled ?: cur.spDcExcursionEnabledOverride,
                            spDcFeedbackEnabledOverride = op.dcFeedbackFeatureEnabled ?: cur.spDcFeedbackEnabledOverride,
                            spLinearizationEnabledOverride = op.linearizationFeatureEnabled ?: cur.spLinearizationEnabledOverride,
                            spHpfOrder = op.hpfOrder ?: cur.spHpfOrder,
                            spHpfCutoffHz = op.hpfCutoffHz ?: cur.spHpfCutoffHz,
                            spXmaxMm = op.xmaxMm ?: cur.spXmaxMm,
                            spExcursionModelScaleDb = op.excursionModelScaleDb ?: cur.spExcursionModelScaleDb,
                            spExcursionGainLimitDb = op.excursionGainLimitDb ?: cur.spExcursionGainLimitDb,
                            spTmaxCelsius = op.tmaxCelsius ?: cur.spTmaxCelsius,
                            spTmarginCelsius = op.tmarginCelsius ?: cur.spTmarginCelsius,
                            spMaxPowerWatts = op.maxPowerWatts ?: cur.spMaxPowerWatts,
                            spPowerLimiterMode = op.powerLimiterMode ?: cur.spPowerLimiterMode,
                        )
                    }
                }
                continue
            }

            val isExpertScoped = hasGranularCoords || tgt.moduleIds.isNotEmpty()
            if (isExpertScoped ||
                tgt.ppScope != AcdbPpScope.DEVICE_PP_ONLY ||
                friendlyTargets.isEmpty() ||
                friendlyTargets.size != tgt.tractCategories.size
            ) {
                extra += entry
                continue
            }

            // Preserve mixed-channelScope operations as expert extras so round-trip never
            // overwrites another section's channelScope (e.g. R-only MBDRC + ALL_CH EQ).
            fun hasChannelScopeConflict(opScope: AcdbChannelScope): Boolean =
                friendlyTargets.any { t ->
                    val existing = tracts[t]
                    existing != null &&
                        (existing.hasDynamicsEdits || existing.hasEqEdits || existing.hasGainEdits) &&
                        existing.channelScope != opScope
                }

            when (val op = entry.operation) {
                is AcdbRecipeOperation.MbdrcBypass -> {
                    if (hasChannelScopeConflict(tgt.channelSelector.scope)) {
                        extra += entry
                        continue
                    }
                    for (t in friendlyTargets) {
                        updateTract(t) { cur ->
                            cur.copy(
                                channelScope = tgt.channelSelector.scope,
                                bypassLimiter = cur.bypassLimiter || op.bypassLimiter,
                                bypassSubbandCompression = cur.bypassSubbandCompression || op.bypassSubbandCompression,
                            )
                        }
                    }
                }

                is AcdbRecipeOperation.MbdrcTune -> {
                    if (hasChannelScopeConflict(tgt.channelSelector.scope)) {
                        extra += entry
                        continue
                    }
                    for (t in friendlyTargets) {
                        updateTract(t) { cur ->
                            val nextBands = cur.bandOverrides.toMutableMap()
                            for (b in op.bandOverrides) {
                                if (b.bandIndex >= 0) {
                                    val prev = nextBands[b.bandIndex] ?: AcdbMbdrcBandDraft()
                                    nextBands[b.bandIndex] = prev.copy(
                                        drcEnabled = b.drcEnabled ?: prev.drcEnabled,
                                        muted = b.muted ?: prev.muted,
                                        makeupGainDb = b.makeupGainDb ?: prev.makeupGainDb,
                                        downCompThresholdDbfs = b.downCompThresholdDbfs ?: prev.downCompThresholdDbfs,
                                        downCompRatio = b.downCompRatio ?: prev.downCompRatio,
                                    )
                                }
                            }
                            cur.copy(
                                channelScope = tgt.channelSelector.scope,
                                mbdrcEnabledOverride = op.moduleEnabled ?: cur.mbdrcEnabledOverride,
                                limiterThresholdDbfs = op.limiterThresholdDbfs ?: cur.limiterThresholdDbfs,
                                limiterMakeupGainDb = op.limiterMakeupGainDb ?: cur.limiterMakeupGainDb,
                                bandOverrides = nextBands,
                                crossoverFreqsHz = op.crossoverFreqsHz ?: cur.crossoverFreqsHz,
                            )
                        }
                    }
                }

                is AcdbRecipeOperation.SalLimiterTune -> {
                    for (t in friendlyTargets) {
                        updateTract(t) { cur ->
                            val isBypass = cur.salBypass || op.bypassToZeroDbfs || op.enabled == false
                            cur.copy(
                                salBypass = isBypass,
                                salEnabledOverride = if (isBypass) null else (op.enabled ?: cur.salEnabledOverride),
                                salThresholdDbfs = op.thresholdDbfs ?: cur.salThresholdDbfs,
                                salMakeupGainDb = op.makeupGainDb ?: cur.salMakeupGainDb,
                            )
                        }
                    }
                }

                is AcdbRecipeOperation.ParametricIirEq -> {
                    if (hasChannelScopeConflict(tgt.channelSelector.scope)) {
                        extra += entry
                        continue
                    }
                    for (t in friendlyTargets) {
                        updateTract(t) { cur ->
                            if (op.enabled == false && op.bands.isEmpty()) {
                                cur.copy(
                                    channelScope = tgt.channelSelector.scope,
                                    eqEnabledOverride = false,
                                    eqActive = false,
                                )
                            } else {
                                cur.copy(
                                    channelScope = tgt.channelSelector.scope,
                                    eqEnabledOverride = if (op.enabled == true && op.bands.isEmpty() && op.pregainDeltaDb == null && op.mode != AcdbIirPatchMode.FLATTEN_BYPASS) true else cur.eqEnabledOverride,
                                    eqActive = true,
                                    eqMode = op.mode,
                                    eqPregainDeltaDb = op.pregainDeltaDb ?: cur.eqPregainDeltaDb,
                                    eqBands = op.bands,
                                )
                            }
                        }
                    }
                }

                is AcdbRecipeOperation.GainAndVolCtrlTune -> {
                    val isFriendlyGain = (op.gainDeltaDb != null ||
                        op.volumeCurveMidLiftDb != null ||
                        op.stereoBalanceDb != null ||
                        op.rampPeriodMs != null ||
                        op.rampingCurve != null) &&
                        op.gainDb == null &&
                        op.stereoLeftGainDb == null &&
                        op.stereoRightGainDb == null &&
                        op.muted == null &&
                        op.rampStepMicros == null
                    if (isFriendlyGain) {
                        if (hasChannelScopeConflict(tgt.channelSelector.scope)) {
                            extra += entry
                            continue
                        }
                        for (t in friendlyTargets) {
                            updateTract(t) { cur ->
                                cur.copy(
                                    channelScope = tgt.channelSelector.scope,
                                    gainDeltaDb = op.gainDeltaDb ?: cur.gainDeltaDb,
                                    volCurveMidLiftDb = op.volumeCurveMidLiftDb ?: cur.volCurveMidLiftDb,
                                    stereoBalanceDb = op.stereoBalanceDb ?: cur.stereoBalanceDb,
                                    volRampPeriodMs = op.rampPeriodMs?.toInt() ?: cur.volRampPeriodMs,
                                    volRampCurve = op.rampingCurve?.toInt() ?: cur.volRampCurve,
                                )
                            }
                        }
                    } else {
                        extra += entry
                    }
                }

                is AcdbRecipeOperation.BassAndPbeTune -> {
                    for (t in friendlyTargets) {
                        updateTract(t) { cur ->
                            cur.copy(
                                pbeEnabledOverride = op.pbeEnabled ?: cur.pbeEnabledOverride,
                                pbeRealBassMixRatio = op.realBassMixRatio ?: cur.pbeRealBassMixRatio,
                                pbeBassColorRatio = op.bassColorRatio ?: cur.pbeBassColorRatio,
                                pbeMakeupGainDb = op.pbeMakeupGainDb ?: cur.pbeMakeupGainDb,
                                bassBoostEnabledOverride = op.bassBoostEnabled ?: cur.bassBoostEnabledOverride,
                                bassBoostStrength = op.bassBoostStrength ?: cur.bassBoostStrength,
                                virtualizerEnabledOverride = op.virtualizerEnabled ?: cur.virtualizerEnabledOverride,
                                virtualizerStrength = op.virtualizerStrength ?: cur.virtualizerStrength,
                                audioSphereEnabledOverride = op.audioSphereEnabled ?: cur.audioSphereEnabledOverride,
                                audioSphereStrength = op.audioSphereStrength ?: cur.audioSphereStrength,
                            )
                        }
                    }
                }

                is AcdbRecipeOperation.MfcAndResamplerTune -> {
                    if (op.numChannels == null && op.iirResamplerOutRateHz == null) {
                        for (t in friendlyTargets) {
                            updateTract(t) { cur ->
                                cur.copy(
                                    mfcSampleRateHz = op.sampleRateHz ?: cur.mfcSampleRateHz,
                                    mfcBitWidth = op.bitWidth ?: cur.mfcBitWidth,
                                    mfcDynamicResampler = op.dynamicResamplerEnable ?: cur.mfcDynamicResampler,
                                    mfcResamplerQuality = op.resamplerQuality ?: cur.mfcResamplerQuality,
                                    legacyResamplerMode = op.legacyResamplerMode ?: cur.legacyResamplerMode,
                                    legacyResamplerDelayType = op.legacyResamplerDelayType ?: cur.legacyResamplerDelayType,
                                )
                            }
                        }
                    } else {
                        extra += entry
                    }
                }

                is AcdbRecipeOperation.AigTune -> {
                    if (op.enabled != null && op.initialGainDb == null) {
                        for (t in friendlyTargets) {
                            updateTract(t) { cur ->
                                cur.copy(aigEnabledOverride = op.enabled)
                            }
                        }
                    } else {
                        extra += entry
                    }
                }

                else -> {
                    extra += entry
                }
            }
        }

        return AcdbTunerDraftBundle(
            recipeName = recipe.name,
            tracts = tracts,
            sharedStreamDraft = sharedDraft,
            globalResamplerPreset = globalResamplerPreset,
            preservedExtraOperations = extra,
        )
    }
}
