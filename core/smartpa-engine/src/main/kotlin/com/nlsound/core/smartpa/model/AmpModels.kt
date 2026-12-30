package com.nlsound.core.smartpa.model

import kotlinx.serialization.Serializable

@Serializable
enum class AmpFamily {
    TFA98XX,
    CIRRUS_CS35L,
    AWINIC_AW88X,
    TI_TAS25X_27X,
    SIPA,
    FOURSEMI,
    MAXIM,
    WSA,
    UNKNOWN,
}

@Serializable
enum class AmpChannelRole {
    ALL,
    MAIN_BOTTOM,
    EARPIECE_TOP,
    AUX_THIRD,
    QUAD_FOURTH,
    LEFT,
    RIGHT,
}

@Serializable
enum class AmpBusType {
    I2C,
    SOUNDWIRE,
    SPI,
    PLATFORM,
    UNKNOWN,
}

@Serializable
enum class AmpFirmwareRole {
    CONTAINER,
    DSP_FIRMWARE,
    DSP_COEFFS,
    CALIBRATION,
    REG_CONFIG,
    AUDIO_PARAM_XML,
}

@Serializable
enum class AmpApplyMode {
    LIVE_AND_PERSIST,
    FIRMWARE_REBOOT,
}

@Serializable
enum class AmpControlValueType {
    INT,
    FLOAT,
    BOOL,
    ENUM,
    BYTES_HEX,
}

@Serializable
enum class AmpCapabilityCategory {
    GAIN_AND_POWER,
    EQ_AND_FILTERS,
    DYNAMICS_AND_PROTECTION,
    DRIVER_LIVE,
    CALIBRATION_AND_TELEMETRY,
    RAW_REGISTER,
}

@Serializable
data class AmpChipNode(
    val chipIndex: Int,
    val family: AmpFamily,
    val modelName: String,
    val busType: AmpBusType = AmpBusType.UNKNOWN,
    val busAddress: String = "",
    val channelRole: AmpChannelRole = AmpChannelRole.ALL,
    val hasOnboardDsp: Boolean = false,
    val driverVersion: String = "",
    val fwState: String = "",
    val dspState: String = "",
)

@Serializable
data class AmpLiveTelemetry(
    val chipIndex: Int = 0,
    val busAddress: String = "",
    val re0MilliOhm: Int? = null,
    val reMinMilliOhm: Int? = null,
    val reMaxMilliOhm: Int? = null,
    val f0Hz: Float? = null,
    val qFactor: Float? = null,
    val tempCelsius: Float? = null,
    val maxExcursionMm: Float? = null,
    val vbatMilliVolt: Int? = null,
    val calibrated: Boolean? = null,
    val bypassed: Boolean? = null,
    val source: String = "",
)

@Serializable
data class AmpFirmwareFileInfo(
    val path: String,
    val family: AmpFamily,
    val role: AmpFirmwareRole,
    val sizeBytes: Long = 0L,
    val validHeader: Boolean = false,
    val formatTag: String = "",
    val summary: String = "",
)

@Serializable
data class AmpTunableParam(
    val id: String,
    val category: AmpCapabilityCategory,
    val title: String,
    val rawName: String,
    val semanticKey: String = "",
    val applyMode: AmpApplyMode,
    val valueType: AmpControlValueType,
    val currentValue: String,
    val stockValue: String = currentValue,
    val minValue: Double? = null,
    val maxValue: Double? = null,
    val step: Double? = null,
    val unit: String = "",
    val enumOptions: List<String> = emptyList(),
    val chipIndex: Int? = null,
    val profileName: String = "",
    val detailOnly: Boolean = false,
    val isServiceOrUnknown: Boolean = false,
    val sourceFilePath: String? = null,
    val alsaControlName: String? = null,
    val sysfsPath: String? = null,
    val tlvHint: String = "",
)

@Serializable
data class AmpProfileSnapshot(
    val name: String,
    val displayLabel: String,
    val params: List<AmpTunableParam> = emptyList(),
    val isServiceOrTest: Boolean = false,
)

@Serializable
data class AmpRawInspectorNode(
    val id: String,
    val label: String,
    val subtitle: String = "",
    val kind: String = "GROUP",
    val hexPreview: String = "",
    val children: List<AmpRawInspectorNode> = emptyList(),
)

@Serializable
enum class AmpFilterType {
    HPF,
    LPF,
    PEAKING,
    LOW_SHELF,
    HIGH_SHELF,
    BYPASS,
}

@Serializable
data class AmpBiquadBand(
    val slotIndex: Int,
    val channelBank: Int,
    val filterType: AmpFilterType,
    val bypassed: Boolean,
    val frequencyHz: Double,
    val q: Double,
    val gainDb: Double,
    val passbandGainDb: Double,
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
)

@Serializable
data class AmpDspEqBank(
    val sourceId: String,
    val sourcePath: String,
    val label: String,
    val sampleRateHz: Int = 48000,
    val channelCount: Int = 2,
    val totalSlotsPerChannel: Int = 15,
    val channelSplitIndex: Int = 15,
    val bands: List<AmpBiquadBand> = emptyList(),
    val profileGroupKey: String = "",
    val isMono: Boolean = false,
    val scenarioTag: String = "",
    val isServiceOrTest: Boolean = false,
)

@Serializable
data class AmpSpeakerProtFlag(
    val id: String,
    val sourcePath: String,
    val wordIndex: Int,
    val labelKey: String,
    val enabled: Boolean,
    val stockEnabled: Boolean,
)

@Serializable
data class AmpSpeakerProtChannel(
    val channelIndex: Int,
    val f0Hz: Int? = null,
    val qResonance: Double? = null,
    val xmaxMm: Double? = null,
    val xmaxWordIndex: Int? = null,
    val tmaxC: Int? = null,
    val tmaxWordIndex: Int? = null,
    val exGainLimitDb: Double? = null,
    val exGainLimitWordIndex: Int? = null,
    val lowBandFreqHz: Int? = null,
    val lowBandFreqWordIndex: Int? = null,
)

@Serializable
data class AmpSpeakerProtSummary(
    val sourceId: String,
    val sourcePath: String,
    val algoVersionHex: String,
    val isMono: Boolean,
    val flags: List<AmpSpeakerProtFlag> = emptyList(),
    val estimatedF0Hz: Int? = null,
    val estimatedTmaxC: Int? = null,
    val wordCount: Int = 0,
    val label: String = "",
    val profileGroupKey: String = "",
    val scenarioTag: String = "",
    val lsModelSourceId: String? = null,
    val lsModelSourcePath: String? = null,
    val channels: List<AmpSpeakerProtChannel> = emptyList(),
    val isServiceOrTest: Boolean = false,
)

@Serializable
data class AmpMonitorZone(
    val index: Int,
    val minVal: Int,
    val maxVal: Int,
    val ipeakRaw: Int,
    val gainRaw: Int,
    val vmaxRaw: Int,
    val gainDb: Double,
    val vmaxDb: Double,
)

@Serializable
data class AmpMonitorProfile(
    val id: String,
    val sourcePath: String,
    val sectionIndex: Int,
    val chipIndex: Int,
    val chipType: String = "",
    val monitorTimeMs: Int = 5000,
    val monitorEnabled: Boolean,
    val logicOr: Boolean,
    val ipeakEnabled: Boolean,
    val gainEnabled: Boolean,
    val vmaxEnabled: Boolean,
    val tempEnabled: Boolean,
    val volEnabled: Boolean,
    val enableFlagRaw: Int,
    val gainStepDb: Double = 0.125,
    val ipeakShift: Int = 12,
    val tempZones: List<AmpMonitorZone> = emptyList(),
    val volZones: List<AmpMonitorZone> = emptyList(),
)

@Serializable
data class AmpDspModuleToggle(
    val id: String,
    val sourcePath: String,
    val subgraphHex: String,
    val instanceHex: String,
    val moduleHex: String,
    val paramHex: String,
    val labelKey: String = "post_effect",
    val enabled: Boolean,
    val stockEnabled: Boolean,
    val activeScenarioCount: Int = 0,
    val totalScenarioCount: Int = 0,
)

@Serializable
data class AmpPostEffectMbdrcBand(
    val index: Int,
    val bandEnOff: Int,
    val bandEnOffR: Int,
    val enabled: Boolean,
    val attackOff: Int,
    val attackOffR: Int,
    val attackMs: Double,
    val releaseOff: Int,
    val releaseOffR: Int,
    val releaseMs: Double,
    val inDbOffsetsL: List<Int>,
    val outDbOffsetsL: List<Int>,
    val inDbOffsetsR: List<Int>,
    val outDbOffsetsR: List<Int>,
    val inDb: List<Double>,
    val outDb: List<Double>,
)

@Serializable
data class AmpPostEffectMbdrc(
    val modId: Int,
    val enableOff: Int,
    val enabled: Boolean,
    val bandCountOffL: Int,
    val bandCountOffR: Int,
    val bandCount: Int,
    val xoverOffsetsL: List<Int>,
    val xoverOffsetsR: List<Int>,
    val xoverFreqsHz: List<Double>,
    val bands: List<AmpPostEffectMbdrcBand>,
)

@Serializable
data class AmpPostEffectLimiter(
    val modId: Int,
    val enableOff: Int,
    val enabled: Boolean,
    val thrOffL: Int,
    val thrOffR: Int,
    val thresholdDb: Double,
    val attackOffL: Int,
    val attackOffR: Int,
    val attackMs: Double,
    val releaseOffL: Int,
    val releaseOffR: Int,
    val releaseMs: Double,
)

@Serializable
data class AmpPostEffectDrc(
    val modId: Int,
    val enableOff: Int,
    val enabled: Boolean,
    val makeupOffL: Int,
    val makeupOffR: Int,
    val makeupDb: Double,
    val ratioOffsetsL: List<Int>,
    val ratioOffsetsR: List<Int>,
    val ratio: Double,
    val thrOffsetsL: List<Int>,
    val thrOffsetsR: List<Int>,
    val thresholdDb: Double,
    val attackOffL: Int,
    val attackOffR: Int,
    val attackMs: Double,
    val releaseOffL: Int,
    val releaseOffR: Int,
    val releaseMs: Double,
)

@Serializable
data class AmpPostEffectBass(
    val vbModId: Int? = null,
    val vbEnableOff: Int? = null,
    val vbEnabled: Boolean = false,
    val vbCutoffOff: Int? = null,
    val vbCutoffHz: Double = 100.0,
    val vbSubCutoffOffsets: List<Int> = emptyList(),
    val vbSubCutoffHz: Double = 65.0,
    val vbBoost1FreqOff: Int? = null,
    val vbBoost1GainOff: Int? = null,
    val vbBoost1FreqHz: Double = 180.0,
    val vbBoost1GainDb: Double = 0.0,
    val vbBoost2FreqOff: Int? = null,
    val vbBoost2GainOff: Int? = null,
    val vbBoost2FreqHz: Double = 400.0,
    val vbBoost2GainDb: Double = 0.0,
    val subModId: Int? = null,
    val subEnableOff: Int? = null,
    val subEnabled: Boolean = false,
    val subGainOffL: Int? = null,
    val subGainOffR: Int? = null,
    val subGainDb: Double = 0.0,
    val subCutoffOff: Int? = null,
    val subCutoffHz: Double = 100.0,
)

@Serializable
data class AmpPostEffectEqSlot(
    val slotIndex: Int,
    val channelBank: Int,
    val entryOff: Int,
    val enabled: Boolean,
    val filterType: AmpFilterType,
    val frequencyHz: Double,
    val gainDb: Double,
    val q: Double,
    val order: Int,
)

@Serializable
data class AmpPostEffectEq(
    val modId: Int,
    val labelKey: String,
    val enableOff: Int,
    val enabled: Boolean,
    val slots: List<AmpPostEffectEqSlot>,
)

@Serializable
data class AmpPostEffectPhaseSlot(
    val slotIndex: Int,
    val channelBank: Int,
    val entryOff: Int,
    val enabled: Boolean,
    val frequencyHz: Double,
    val q: Double,
    val order: Int,
)

@Serializable
data class AmpPostEffectPhase(
    val modId: Int,
    val enableOff: Int,
    val enabled: Boolean,
    val slots: List<AmpPostEffectPhaseSlot>,
)

@Serializable
data class AmpPostEffectSubToggle(
    val modId: Int,
    val labelKey: String,
    val enableOff: Int,
    val enabled: Boolean,
    val bodySize: Int,
)

@Serializable
data class AmpPostEffectProfile(
    val sourceId: String,
    val sourcePath: String,
    val poolKey: String,
    val scenarioTag: String = "default",
    val isServiceOrTest: Boolean = false,
    val moduleToggleId: String? = null,
    val sampleRateHz: Int = 48000,
    val mbdrc: AmpPostEffectMbdrc? = null,
    val limiter: AmpPostEffectLimiter? = null,
    val drc: AmpPostEffectDrc? = null,
    val bass: AmpPostEffectBass? = null,
    val eqBlocks: List<AmpPostEffectEq> = emptyList(),
    val phase: AmpPostEffectPhase? = null,
    val extraSubToggles: List<AmpPostEffectSubToggle> = emptyList(),
)

@Serializable
data class AmpDspFirBlock(
    val sourceId: String,
    val sourcePath: String,
    val label: String,
    val sampleRateHz: Int = 48000,
    val tapCount: Int,
    val qShift: Int = 19,
    val isMono: Boolean = true,
    val scenarioTag: String = "default",
    val profileGroupKey: String = "",
    val stockTaps: List<Double> = emptyList(),
    val stockBypassed: Boolean = false,
    val stockLowDb: Double = 0.0,
    val stockMidDb: Double = 0.0,
    val stockHighDb: Double = 0.0,
    val groupDelayMs: Double = 0.0,
)

@Serializable
data class AmpWorkspaceSnapshot(
    val family: AmpFamily,
    val chips: List<AmpChipNode> = emptyList(),
    val telemetry: List<AmpLiveTelemetry> = emptyList(),
    val firmwareFiles: List<AmpFirmwareFileInfo> = emptyList(),
    val profiles: List<AmpProfileSnapshot> = emptyList(),
    val liveParams: List<AmpTunableParam> = emptyList(),
    val dspEqBanks: List<AmpDspEqBank> = emptyList(),
    val dspFirBlocks: List<AmpDspFirBlock> = emptyList(),
    val speakerProtBlocks: List<AmpSpeakerProtSummary> = emptyList(),
    val dspModuleToggles: List<AmpDspModuleToggle> = emptyList(),
    val postEffectProfiles: List<AmpPostEffectProfile> = emptyList(),
    val monitorProfiles: List<AmpMonitorProfile> = emptyList(),
    val inspectorTree: List<AmpRawInspectorNode> = emptyList(),
    val warnings: List<String> = emptyList(),
)
