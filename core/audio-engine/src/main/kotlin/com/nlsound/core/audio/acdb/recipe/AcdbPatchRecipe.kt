package com.nlsound.core.audio.acdb.recipe

import com.nlsound.core.audio.acdb.AcdbKeyVal
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.AudioReachCalDomain
import com.nlsound.core.audio.acdb.LegacyCalTable
import com.nlsound.core.audio.acdb.codec.AcdbChannelMask
import com.nlsound.core.audio.acdb.codec.AcdbRawValueType
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Channel targeting scope inside multichannel Qualcomm SPF parameter payloads
 * (`IIR_MBDRC`, `MSIIR`, `VOL_CTRL` V1 64-bit & V2 128-bit/group masks).
 */
@Serializable
enum class AcdbChannelScope {
    /** Targets every channel bank in the parameter payload (and global module flags). */
    ALL_CHANNELS,

    /** Targets `PCM_CHANNEL_L` (`type = 1`, bit `0x2`, typically Left / Top Earpiece Speaker). */
    CHANNEL_L_PRIMARY,

    /** Targets `PCM_CHANNEL_R` (`type = 2`, bit `0x4`, typically Right / Bottom Woofer Speaker). */
    CHANNEL_R_SECONDARY,

    /** Targets `PCM_CHANNEL_C` (`type = 3`, bit `0x8`, typically 3rd / Auxiliary Microphone). */
    CHANNEL_C_TERTIARY,

    /** Targets `PCM_CHANNEL_LS` (`type = 4`, bit `0x10`, typically 4th Microphone). */
    CHANNEL_4_QUATERNARY,

    /** Targets channel masks matching [AcdbChannelSelector.channelTypes] (`1..127`). */
    CUSTOM_TYPES,

    /** Targets an exact raw `(lsb, msb)` channel mask word pair. */
    EXACT_RAW_MASK,
}

@Serializable
data class AcdbChannelSelector(
    val scope: AcdbChannelScope = AcdbChannelScope.ALL_CHANNELS,
    val channelTypes: Set<Int> = emptySet(),
    val exactMaskLsb: UInt? = null,
    val exactMaskMsb: UInt? = null,
    /**
     * When `false` (default), per-channel selectors (`CHANNEL_L_PRIMARY`, `CHANNEL_R_SECONDARY`,
     * `CUSTOM_TYPES`) do NOT mutate `ALL_CH` (`0xFFFFFFFE_FFFFFFFF`) wildcard banks so protecting
     * one speaker never accidentally alters a shared wildcard bank unless requested.
     */
    val includeWildcardAllCh: Boolean = false,
    /**
     * When `false` (default), per-channel selectors require the bank to cover ONLY the requested
     * channel(s) (e.g. `0x4` R-only, skipping a combined `0x6` L+R stereo bank). Set `true` to
     * also match shared multi-channel banks containing the target channel.
     */
    val includeSharedMultiChannelBank: Boolean = false,
) {
    val isAllChannels: Boolean
        get() = scope == AcdbChannelScope.ALL_CHANNELS

    fun matches(mask: AcdbChannelMask): Boolean = when (scope) {
        AcdbChannelScope.ALL_CHANNELS -> true

        AcdbChannelScope.CHANNEL_L_PRIMARY -> {
            if (mask.isAllChannelsWildcard) {
                includeWildcardAllCh
            } else if (includeSharedMultiChannelBank) {
                mask.matchesChannelType(1)
            } else {
                mask.matchesChannelType(1) && mask.activeChannelTypes() == listOf(1)
            }
        }

        AcdbChannelScope.CHANNEL_R_SECONDARY -> {
            if (mask.isAllChannelsWildcard) {
                includeWildcardAllCh
            } else if (includeSharedMultiChannelBank) {
                mask.matchesChannelType(2)
            } else {
                mask.matchesChannelType(2) && mask.activeChannelTypes() == listOf(2)
            }
        }

        AcdbChannelScope.CHANNEL_C_TERTIARY -> {
            if (mask.isAllChannelsWildcard) {
                includeWildcardAllCh
            } else if (includeSharedMultiChannelBank) {
                mask.matchesChannelType(3)
            } else {
                mask.matchesChannelType(3) && mask.activeChannelTypes() == listOf(3)
            }
        }

        AcdbChannelScope.CHANNEL_4_QUATERNARY -> {
            if (mask.isAllChannelsWildcard) {
                includeWildcardAllCh
            } else if (includeSharedMultiChannelBank) {
                mask.matchesChannelType(4)
            } else {
                mask.matchesChannelType(4) && mask.activeChannelTypes() == listOf(4)
            }
        }

        AcdbChannelScope.CUSTOM_TYPES -> {
            if (channelTypes.isEmpty()) {
                false
            } else if (mask.isAllChannelsWildcard) {
                includeWildcardAllCh
            } else if (includeSharedMultiChannelBank) {
                channelTypes.any { mask.matchesChannelType(it) }
            } else {
                val active = mask.activeChannelTypes()
                active.isNotEmpty() && active.all { it in channelTypes }
            }
        }

        AcdbChannelScope.EXACT_RAW_MASK -> {
            val wantLsb = exactMaskLsb ?: return false
            val wantMsb = exactMaskMsb ?: 0u
            mask.lsb == wantLsb && mask.msb == wantMsb
        }
    }

    companion object {
        val ALL = AcdbChannelSelector(AcdbChannelScope.ALL_CHANNELS)
        val LEFT_TOP_ONLY = AcdbChannelSelector(AcdbChannelScope.CHANNEL_L_PRIMARY)
        val RIGHT_BOTTOM_ONLY = AcdbChannelSelector(AcdbChannelScope.CHANNEL_R_SECONDARY)
        val CENTER_TERTIARY_ONLY = AcdbChannelSelector(AcdbChannelScope.CHANNEL_C_TERTIARY)
        val CHANNEL_4_ONLY = AcdbChannelSelector(AcdbChannelScope.CHANNEL_4_QUATERNARY)
    }
}

@Serializable
enum class AcdbPpScope {
    /**
     * Targets only subgraphs exclusive to the selected output tract (`Device` & `DevicePP`),
     * preventing cross-output contamination through shared Offload `StreamPP` subgraphs.
     */
    DEVICE_PP_ONLY,

    /**
     * Targets only shared multi-output `Stream` / `StreamPP` subgraphs (e.g. Offload `POPLESS_EQ`,
     * `PBE_BASS`, `BASS_BOOST`, `VIRTUALIZER`).
     */
    STREAM_PP_SHARED,

    /** Targets both `DevicePP` and shared `StreamPP` subgraphs matching the tract filter. */
    ALL,
}

/**
 * Unified Zero-Hardcode target selector addressing both:
 * - **Tier 1 AudioReach** (`ACDB`, `CLIVers_1+`: graphs/tracts, subgraphs, module instances, `CKV`/`TKV`, `VCPM`)
 * - **Tier 2 Legacy AudioDB** (`QCMSNDDB`: `*LUT0 -> *CDFT -> *CDOT`, `deviceId`, `sampleRateHz`, `appType`, `volumeStep`)
 * - **Tier 3 Generic/OEM** (`0x1000xxxx`, `0x1700xxxx` SmartPA & spatializer modules).
 */
@Serializable
data class AcdbTargetSelector(
    /** Optional basename or path suffix filter (e.g. `"MTP_Speaker_cal.acdb"`). `null` = all active `.acdb` files. */
    val fileNameSuffix: String? = null,
    /** High-level tract filter (`SPEAKER`, `HEADPHONES`, `BLUETOOTH`, `USB`, etc.). Empty = not constrained by tract. */
    val tractCategories: Set<AcdbTractCategory> = emptySet(),
    /**
     * Protects mic capture (`CAPTURE_MIC`), SmartPA VI-sense feedback (`SPEAKER_FEEDBACK_VI`),
     * ultrasound (`ULTRASOUND`), and haptics (`HAPTICS`) from unrestricted wildcard rules unless
     * explicitly listed in [tractCategories] or targeted by explicit [subgraphIds] / [legacyDeviceIds].
     */
    val excludeFeedbackAndCaptureWhenUnspecified: Boolean = true,

    // --- Tier 1 AudioReach filters ---
    /** Controls whether tract-scoped rules hit only output-exclusive `DevicePP` subgraphs or shared `StreamPP`. */
    val ppScope: AcdbPpScope = AcdbPpScope.DEVICE_PP_ONLY,
    val subgraphIds: Set<UInt> = emptySet(),
    val instanceIds: Set<UInt> = emptySet(),
    val moduleIds: Set<UInt> = emptySet(),
    val paramIds: Set<UInt> = emptySet(),
    val calDomain: AudioReachCalDomain? = AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
    val secondarySubgraphId: UInt? = null,
    val exactKeyVector: List<AcdbKeyVal>? = null,
    val requiredKeys: List<AcdbKeyVal> = emptyList(),
    val sampleRatesHz: Set<Int> = emptySet(),
    /** Updates matching `MTLU` (`MODULE_TAG_TKV`) records in lockstep with `CDLU` (`SUBGRAPH_NON_PERSIST`). */
    val syncRuntimeModuleTags: Boolean = true,

    // --- Tier 2 Legacy QCMSNDDB filters ---
    val legacyTables: Set<LegacyCalTable> = emptySet(),
    val legacyDeviceIds: Set<Int> = emptySet(),
    val legacySecondaryDeviceId: Int? = null,
    val legacyAppTypes: Set<Int> = emptySet(),
    val legacyVolumeSteps: Set<Int> = emptySet(),

    // --- Multichannel SPF bank selector ---
    val channelSelector: AcdbChannelSelector = AcdbChannelSelector.ALL,
) {
    fun matchesFilePath(path: String): Boolean {
        val suffix = fileNameSuffix?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        val normalizedPath = path.replace('\\', '/')
        val normalizedSuffix = suffix.replace('\\', '/')
        return normalizedPath.equals(normalizedSuffix, ignoreCase = true) ||
            normalizedPath.endsWith("/${normalizedSuffix.trimStart('/')}", ignoreCase = true) ||
            normalizedPath.substringAfterLast('/').equals(normalizedSuffix, ignoreCase = true)
    }
}

@Serializable
data class MbdrcBandOverride(
    /** `0..9` for a specific sub-band, or `-1` to apply to every sub-band in the targeted channel(s). */
    val bandIndex: Int = -1,
    val drcEnabled: Boolean? = null,
    val muted: Boolean? = null,
    val makeupGainDb: Double? = null,
    val makeupGainDeltaDb: Double? = null,
    val downCompThresholdDbfs: Double? = null,
    val downCompRatio: Double? = null,
    val upCompThresholdDbfs: Double? = null,
    val upCompSlope: Double? = null,
    val downExpThresholdDbfs: Double? = null,
    val downExpSlope: Double? = null,
    val downExpMinGainDb: Double? = null,
)

@Serializable
enum class AcdbIirPatchMode {
    /** Replaces factory biquad stages with unity 0 dB passthrough stages (`b0 = 1.0`). */
    FLATTEN_BYPASS,

    /** Replaces factory biquad stages with rate-aware RBJ biquads synthesized for each record's `sampleRateHz`. */
    REPLACE_CASCADE,

    /** Preserves factory acoustic-compensation biquad stages and appends rate-aware RBJ biquads after them. */
    APPEND_CASCADE,
}

@Serializable
data class AcdbTypedCellEdit(
    val byteOffset: Int,
    val newValue: Double,
    val valueType: AcdbRawValueType? = null,
    val customQByteWidth: Int? = null,
    val customQFractionalBits: Int? = null,
)

/**
 * Declarative DSP & Tier 3 operations evaluated purely over clean factory `.acdb` bytes from `originals/`.
 * No binary offsets or pre-patched blobs are needed: every operation decodes the live factory struct,
 * applies exact fixed-point DSP math (re-synthesizing biquads per `CKV` `sampleRateHz`), and re-encodes
 * via Copy-on-Write pool unsharing.
 */
@Serializable
sealed interface AcdbRecipeOperation {

    /**
     * Bypasses `IIR_MBDRC` (V1 `0x08001028` / V2 `0x08001A86`), single-band `DRC` (`0x0800113E`),
     * and Legacy QDSP6 `MBDRC` (`0x00010C08`) limiters and/or multi-band compressors.
     * Supports per-channel speaker targeting (e.g. bottom woofer `0x4` only while keeping top `0x2` intact).
     */
    @Serializable
    @SerialName("mbdrc_bypass")
    data class MbdrcBypass(
        val bypassLimiter: Boolean = true,
        val bypassSubbandCompression: Boolean = true,
        val resetSubbandMakeupToZeroDb: Boolean = false,
        val disableModuleEnableFlag: Boolean = false,
    ) : AcdbRecipeOperation

    /**
     * Granular tuning of `IIR_MBDRC` V1/V2, `DRC`, and Legacy `MBDRC` limiter thresholds,
     * sub-band compression/expansion knees & makeup gains, and AudioReach crossover frequencies (`0x08001029`/`1A87`).
     */
    @Serializable
    @SerialName("mbdrc_tune")
    data class MbdrcTune(
        val moduleEnabled: Boolean? = null,
        val limiterEnabled: Boolean? = null,
        val limiterThresholdDbfs: Double? = null,
        val limiterHardThresholdDbfs: Double? = null,
        val limiterMakeupGainDb: Double? = null,
        val bandOverrides: List<MbdrcBandOverride> = emptyList(),
        val crossoverFreqsHz: List<Int>? = null,
    ) : AcdbRecipeOperation

    /**
     * Tunes or bypasses AudioReach `SAL` Limiter (`MID 0x07001010`: `0x08001016`, `101E`, `1047`, `1050`).
     */
    @Serializable
    @SerialName("sal_limiter")
    data class SalLimiterTune(
        val enabled: Boolean? = null,
        val bypassToZeroDbfs: Boolean = false,
        val thresholdDbfs: Double? = null,
        val hardThresholdDbfs: Double? = null,
        val makeupGainDb: Double? = null,
        val outputBitWidth: Int? = null,
    ) : AcdbRecipeOperation

    /**
     * Tunes or disables `AIG` Automatic Input Gain / Limiter (AudioReach `0x07001068/0x08001151`, Legacy `0x00010716`).
     */
    @Serializable
    @SerialName("aig_tune")
    data class AigTune(
        val enabled: Boolean? = null,
        val initialGainDb: Double? = null,
    ) : AcdbRecipeOperation

    /**
     * Rate-aware Parametric EQ / Biquad synthesis across AudioReach `MSIIR` V1/V2 (`0x08001020..1022` / `1A8A..1A8C`),
     * AudioReach & Legacy `POPLESS_EQUALIZER` (`0x0800110C` / `0x000108BC`), and all 3 Legacy QDSP6
     * `IIR_TUNING_FILTER` modules (`0x00010C02`, `0x00010C3D`, `0x00010C41`).
     *
     * Automatically reads each record's true `sampleRateHz` from `CKV` / Legacy LUT (`8..384 kHz`,
     * falling back to [fallbackSampleRateHz]) so filter corner frequencies never warp at `44.1 / 96 / 192 kHz`.
     */
    @Serializable
    @SerialName("parametric_iir_eq")
    data class ParametricIirEq(
        val mode: AcdbIirPatchMode = AcdbIirPatchMode.APPEND_CASCADE,
        val enabled: Boolean? = null,
        val pregainDb: Double? = null,
        val pregainDeltaDb: Double? = null,
        val bands: List<RbjFilterSpec> = emptyList(),
        val preserveFactoryStageCount: Boolean = false,
        val fallbackSampleRateHz: Int = 48_000,
        val maxStagesCap: Int = 16,
    ) : AcdbRecipeOperation

    /**
     * Tunes Q13 linear gains (`GAIN` `0x08001006`/`0x08001175`, `VOL_CTRL` master `0x08001035`,
     * Legacy Q13 mono & stereo `10C36`/`10C38`/`111D4`/`111D5`), multichannel Q28 `VOL_CTRL`
     * (`0x08001038`/`0x08001A88`), mute flags, and soft-stepping ramp curves (`0x08001037`/`103D`/`0x00010C29`).
     */
    @Serializable
    @SerialName("gain_vol_ctrl")
    data class GainAndVolCtrlTune(
        val gainDb: Double? = null,
        val gainDeltaDb: Double? = null,
        val stereoLeftGainDb: Double? = null,
        val stereoRightGainDb: Double? = null,
        /** Bell-curve mid-scale lift/cut (`-12..+12 dB`) across `KEY_VOLUME` / Legacy `AVOL` volume steps. */
        val volumeCurveMidLiftDb: Double? = null,
        /** Clip-free L/R (Top/Bottom speaker) balance shift (`-12..+12 dB`: `<0` shifts L, `>0` shifts R). */
        val stereoBalanceDb: Double? = null,
        val muted: Boolean? = null,
        val rampPeriodMs: UInt? = null,
        val rampStepMicros: UInt? = null,
        val rampingCurve: UInt? = null,
        val softPauseRampUpMs: UInt? = null,
        val softPauseRampDownMs: UInt? = null,
        val softPauseRampCurve: UInt? = null,
    ) : AcdbRecipeOperation

    /**
     * Tunes `PBE` Psychoacoustic Bass Enhancement (`176 B` AudioReach `0x08001150` & Legacy `0x00010C49`),
     * `BASS_BOOST` (`0x0800112C` mode, `0x0800112D` strength `0..1000`), `VIRTUALIZER` (`0x08001136`),
     * `REVERB` (`0x07001059`: `0x080010FE` preset, `0x080010FF` wet mix `0..1000`), and
     * `AUDIOSPHERE` (`0x07001063`: `0x0800112E` strength `0..1000`).
     */
    @Serializable
    @SerialName("bass_pbe")
    data class BassAndPbeTune(
        val pbeEnabled: Boolean? = null,
        val realBassMixRatio: Double? = null,
        val bassColorRatio: Double? = null,
        val pbeMakeupGainDb: Double? = null,
        val pbeCompThresholdDbfs: Double? = null,
        val bassBoostEnabled: Boolean? = null,
        val bassBoostMode: Int? = null,
        val bassBoostStrength: Int? = null,
        val virtualizerEnabled: Boolean? = null,
        val virtualizerStrength: Int? = null,
        val reverbEnabled: Boolean? = null,
        val reverbPreset: Int? = null,
        val reverbWetMix: Int? = null,
        val audioSphereEnabled: Boolean? = null,
        val audioSphereStrength: Int? = null,
    ) : AcdbRecipeOperation

    /**
     * Tunes AudioReach `MFC` (`0x08001024` output media format, `0x0800104D` resampler config),
     * `DYNAMIC_RESAMPLER` (`0x08001025` / `0x08001034`), `IIR_RESAMPLER` (`0x08001033`), and the
     * Legacy QDSP6 `AUDIO_HIGH_THD_RESAMPLER` (`0x00010719`) mode config
     * (`0x00010911`, 4 bytes: `dynamic_mode` u8 + `delay_type` u8 + reserved u16).
     */
    @Serializable
    @SerialName("mfc_resampler")
    data class MfcAndResamplerTune(
        val sampleRateHz: Int? = null,
        val bitWidth: Int? = null,
        val numChannels: Int? = null,
        val dynamicResamplerEnable: Int? = null,
        val resamplerQuality: Int? = null,
        val iirResamplerOutRateHz: Int? = null,
        val useHwResampler: Int? = null,
        val delayType: Int? = null,
        /** Legacy THD resampler `dynamic_mode`: `0` = Generic, `1` = Dynamic (MID `0x10719` / PID `0x10911`). */
        val legacyResamplerMode: Int? = null,
        /** Legacy THD resampler `delay_type`: `0` = High delay smooth, `1` = Low delay (only meaningful when mode = 1). */
        val legacyResamplerDelayType: Int? = null,
    ) : AcdbRecipeOperation

    /**
     * Tunes Qualcomm Feedback Speaker Protection across both Legacy QDSP6 V2 (`AFE_FB_SPKR_PROT_RX`,
     * `MID 0x0001025F`) and modern AudioReach SPF V4/V5/V7 (`MID 0x0700109D` / `0x070010E2` / `0x0701000F`):
     * master enable, subsystem feature bitmask (HPF / Thermal / Excursion / ACM or DC Excursion / DC Feedback /
     * Linearization), rate-aware Butterworth HPF, excursion model (`Xmax` mm, FIR/tuning scale dB, min gain dB),
     * thermal ceiling/target (`Tmax` / `Ttgt` °C), ACM thermal margin (`Tmargin` °C), and AudioReach power limiter
     * (`maxPowerWatts`, `powerLimiterMode`).
     */
    @Serializable
    @SerialName("spkr_prot_tune")
    data class SpeakerProtectionTune(
        val masterEnabled: Boolean? = null,
        val hpfFeatureEnabled: Boolean? = null,
        val thermalFeatureEnabled: Boolean? = null,
        val excursionFeatureEnabled: Boolean? = null,
        val acmFeatureEnabled: Boolean? = null,
        val dcExcursionFeatureEnabled: Boolean? = null,
        val dcFeedbackFeatureEnabled: Boolean? = null,
        val linearizationFeatureEnabled: Boolean? = null,
        /** `0` = Bypass (unity), `2` = 12 dB/oct (2nd-order Butterworth), `4` = 24 dB/oct (4th-order). */
        val hpfOrder: Int? = null,
        val hpfCutoffHz: Double? = null,
        val xmaxMm: Double? = null,
        val excursionModelScaleDb: Double? = null,
        val excursionGainLimitDb: Double? = null,
        val tmaxCelsius: Double? = null,
        val tmarginCelsius: Double? = null,
        val maxPowerWatts: Double? = null,
        val powerLimiterMode: Int? = null,
        val fallbackSampleRateHz: Int = 48_000,
    ) : AcdbRecipeOperation

    /**
     * Tier 3 universal module enable/disable (`0x08001026`, OEM SmartPA / SKTune `0x10013D11`/`14`,
     * Legacy `*_ENABLE`) for disabling or enabling arbitrary standard or proprietary DSP blocks.
     */
    @Serializable
    @SerialName("module_enable")
    data class ModuleEnableOverride(
        val enabled: Boolean,
    ) : AcdbRecipeOperation

    /**
     * Tier 3 Cross-Graph / Cross-Device acoustic calibration cloner (e.g. cloning Music/Game SmartPA
     * or `MSIIR` profile onto General/Ringtone/Notification graphs with automatic `CKV` sample-rate matching).
     */
    @Serializable
    @SerialName("cross_graph_clone")
    data class CrossGraphClone(
        val sourceSubgraphId: UInt = 0u,
        val sourceInstanceId: UInt = 0u,
        val targetSubgraphId: UInt = 0u,
        val targetInstanceId: UInt = 0u,
        val paramIdsFilter: Set<UInt> = emptySet(),
        val matchSampleRateFromCkv: Boolean = true,
        /** Optional exact `CKV` slice selector for cloning one OEM mode `CKV` across all `CKV` slices of the module. */
        val sourceExactKeyVector: List<AcdbKeyVal>? = null,
        val legacySourceDeviceId: Int? = null,
        val legacyTargetDeviceId: Int? = null,
        val legacyModuleIdsFilter: Set<UInt> = emptySet(),
    ) : AcdbRecipeOperation

    /**
     * Tier 3 typed cell / custom `Q1..Q31` / raw hex patcher for proprietary vendor blobs
     * (`0x1000xxxx`, `0x1700xxxx` — Cirrus Logic, NXP TFA98xx, Awinic, FourSemi, Dirac, OPlus, MiSound).
     */
    @Serializable
    @SerialName("typed_blob_patch")
    data class TypedBlobPatch(
        val cellEdits: List<AcdbTypedCellEdit> = emptyList(),
        val replaceRawHex: String? = null,
    ) : AcdbRecipeOperation
}

@Serializable
data class AcdbRecipeOperationEntry(
    val id: String = "",
    val label: String = "",
    val enabled: Boolean = true,
    val target: AcdbTargetSelector = AcdbTargetSelector(),
    val operation: AcdbRecipeOperation,
)

/**
 * Compact, self-contained, human-readable JSON recipe (`~0.5–3 KB`) describing semantic ACDB
 * modifications to synthesize deterministically over clean stock `.acdb` files from `originals/`.
 */
@Serializable
data class AcdbPatchRecipe(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val name: String = "",
    val description: String = "",
    /** Informational device/SOC tag only — never blocks cross-device or post-OTA application. */
    val targetDeviceHint: String = "",
    val createdAtEpochMs: Long = 0L,
    val operations: List<AcdbRecipeOperationEntry> = emptyList(),
) {
    val enabledOperations: List<AcdbRecipeOperationEntry>
        get() = operations.filter { it.enabled }

    val hasActiveOperations: Boolean
        get() = operations.any { it.enabled }

    fun toCompactJson(): String = COMPACT_JSON.encodeToString(serializer(), this)

    fun toPrettyJson(): String = PRETTY_JSON.encodeToString(serializer(), this)

    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1

        private val COMPACT_JSON = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
            explicitNulls = false
            classDiscriminator = "op"
        }

        private val PRETTY_JSON = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
            explicitNulls = false
            prettyPrint = true
            classDiscriminator = "op"
        }

        fun fromJson(jsonText: String): AcdbPatchRecipe {
            val trimmed = jsonText.trim()
            require(trimmed.isNotEmpty()) { "ACDB recipe JSON is empty" }
            val parsed = COMPACT_JSON.decodeFromString(serializer(), trimmed)
            require(parsed.schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
                "Unsupported ACDB recipe schemaVersion=${parsed.schemaVersion} (max supported=$CURRENT_SCHEMA_VERSION)"
            }
            return parsed
        }
    }

    /**
     * Ready-to-use Zero-Hardcode recipe templates for 1-tap quick actions (Stage 5 UI) and tests.
     */
    object Presets {
        fun speakerLimiterBypass(bottomWooferOnly: Boolean = false): AcdbPatchRecipe = AcdbPatchRecipe(
            name = if (bottomWooferOnly) "Speaker Bottom Woofer Limiter Bypass" else "Speaker Full Limiter & DRC Bypass",
            operations = buildList {
                add(
                    AcdbRecipeOperationEntry(
                        id = "spk_mbdrc_bypass",
                        label = "Bypass Speaker MBDRC",
                        target = AcdbTargetSelector(
                            tractCategories = setOf(AcdbTractCategory.SPEAKER),
                            channelSelector = if (bottomWooferOnly) {
                                AcdbChannelSelector.RIGHT_BOTTOM_ONLY
                            } else {
                                AcdbChannelSelector.ALL
                            },
                        ),
                        operation = AcdbRecipeOperation.MbdrcBypass(
                            bypassLimiter = true,
                            bypassSubbandCompression = !bottomWooferOnly,
                        ),
                    ),
                )
                if (!bottomWooferOnly) {
                    add(
                        AcdbRecipeOperationEntry(
                            id = "spk_sal_bypass",
                            label = "Bypass Speaker SAL Limiter",
                            target = AcdbTargetSelector(
                                tractCategories = setOf(AcdbTractCategory.SPEAKER),
                            ),
                            operation = AcdbRecipeOperation.SalLimiterTune(
                                enabled = false,
                                bypassToZeroDbfs = true,
                            ),
                        ),
                    )
                }
            },
        )

        fun playbackDynamicsUnleashed(
            tracts: Set<AcdbTractCategory> = setOf(
                AcdbTractCategory.SPEAKER,
                AcdbTractCategory.HEADPHONES,
                AcdbTractCategory.BLUETOOTH,
                AcdbTractCategory.USB,
            ),
        ): AcdbPatchRecipe = AcdbPatchRecipe(
            name = "Playback Dynamics Unleashed",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "playback_mbdrc_bypass",
                    label = "Bypass Playback MBDRC & DRC",
                    target = AcdbTargetSelector(tractCategories = tracts),
                    operation = AcdbRecipeOperation.MbdrcBypass(
                        bypassLimiter = true,
                        bypassSubbandCompression = true,
                    ),
                ),
                AcdbRecipeOperationEntry(
                    id = "playback_sal_bypass",
                    label = "Bypass Playback SAL Limiter",
                    target = AcdbTargetSelector(tractCategories = tracts),
                    operation = AcdbRecipeOperation.SalLimiterTune(
                        enabled = false,
                        bypassToZeroDbfs = true,
                    ),
                ),
            ),
        )

        fun speakerWarmSubBassAndAir(
            lowShelfHz: Double = 80.0,
            lowShelfGainDb: Double = 3.0,
            highShelfHz: Double = 11_000.0,
            highShelfGainDb: Double = 1.5,
            appendToFactory: Boolean = true,
        ): AcdbPatchRecipe = AcdbPatchRecipe(
            name = "Speaker Sub-Bass & Air Tilt",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "spk_eq_tilt",
                    label = "Rate-Aware Speaker Low/High Shelf",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.ParametricIirEq(
                        mode = if (appendToFactory) {
                            AcdbIirPatchMode.APPEND_CASCADE
                        } else {
                            AcdbIirPatchMode.REPLACE_CASCADE
                        },
                        enabled = true,
                        bands = listOf(
                            RbjFilterSpec(RbjFilterType.LOW_SHELF, frequencyHz = lowShelfHz, gainDb = lowShelfGainDb, q = 0.707),
                            RbjFilterSpec(RbjFilterType.HIGH_SHELF, frequencyHz = highShelfHz, gainDb = highShelfGainDb, q = 0.707),
                        ),
                    ),
                ),
            ),
        )
    }
}
