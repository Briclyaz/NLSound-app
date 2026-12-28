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
data class AmpWorkspaceSnapshot(
    val family: AmpFamily,
    val chips: List<AmpChipNode> = emptyList(),
    val telemetry: List<AmpLiveTelemetry> = emptyList(),
    val firmwareFiles: List<AmpFirmwareFileInfo> = emptyList(),
    val profiles: List<AmpProfileSnapshot> = emptyList(),
    val liveParams: List<AmpTunableParam> = emptyList(),
    val dspEqBanks: List<AmpDspEqBank> = emptyList(),
    val speakerProtBlocks: List<AmpSpeakerProtSummary> = emptyList(),
    val inspectorTree: List<AmpRawInspectorNode> = emptyList(),
    val warnings: List<String> = emptyList(),
)
