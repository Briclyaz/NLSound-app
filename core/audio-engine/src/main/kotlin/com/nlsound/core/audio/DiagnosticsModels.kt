package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
data class ActiveAudioStream(
    val source: String, // "ALSA PCM", "USB DAC", "AudioFlinger"
    val cardName: String,
    val path: String,
    val format: String,
    val sampleRate: String,
    val channels: String,
    val rawDetails: String,
    val ownerPid: Int? = null,
    val ownerPackage: String = "",
    val ownerApp: String = "",
    val isDirectBypass: Boolean = false,
)

@Serializable
data class BluetoothAudioStatus(
    val isConnected: Boolean = false,
    val codecName: String = "",
    val sampleRate: String = "",
    val bitsPerSample: String = "",
    val channelMode: String = "",
    val rawExcerpt: String = "",
)

@Serializable
data class EffectChainStatus(
    val activeLines: List<String> = emptyList(),
    val hasActiveEffects: Boolean = false,
)

@Serializable
enum class OutputThreadType {
    DIRECT,
    OFFLOAD,
    MMAP,
    MIXER,
    DUPLICATING,
    SPATIALIZER,
    UNKNOWN,
}

@Serializable
enum class AudioOutputDeviceType {
    SPEAKER,
    WIRED_HEADPHONE,
    USB_DAC,
    BLUETOOTH_A2DP,
    BLUETOOTH_BLE,
    HDMI,
    EARPIECE,
    OTHER,
}

@Serializable
enum class EffectCategory {
    VENDOR_DSP,
    DRC_LIMITER,
    SPATIAL_VIRTUALIZER,
    EQ_ENHANCER,
    VOLUME,
    VOICE_CALL,
    OTHER,
}

@Serializable
data class AudioFlingerTrackInfo(
    val isActive: Boolean,
    val sampleRateHz: Int?,
    val formatLabel: String,
    val rawLine: String,
    val clientPid: Int? = null,
    val clientPackage: String = "",
    val clientAppLabel: String = "",
    val isFastTrack: Boolean = false,
    val hasExplicitFlags: Boolean = false,
)

@Serializable
data class AudioFlingerEffectInfo(
    val rawName: String,
    val brandLabel: String,
    val category: EffectCategory,
    val isEnabled: Boolean,
    val uuid: String = "",
) {
    val isDolby: Boolean
        get() {
            val lowName = rawName.lowercase()
            val lowBrand = brandLabel.lowercase()
            val lowUuid = uuid.lowercase()
            return lowBrand.contains("dolby") ||
                lowName.contains("dolby") ||
                lowName.contains("dax") ||
                DolbyEffectUuids.matchesDapUuid(lowUuid)
        }
}

@Serializable
data class AudioFlingerThreadInfo(
    val name: String,
    val threadType: OutputThreadType,
    val rawType: String,
    val isActive: Boolean,
    val outputDevice: AudioOutputDeviceType,
    val rawDeviceLabel: String,
    val halSampleRateHz: Int?,
    val halFormatRaw: String,
    val halBitDepthBits: Int?,
    val halFormatLabel: String,
    val channelCount: Int?,
    val latencyMs: Int?,
    val fastMixerActive: Boolean,
    val tracks: List<AudioFlingerTrackInfo> = emptyList(),
    val effects: List<AudioFlingerEffectInfo> = emptyList(),
    val isStandby: Boolean = false,
)

@Serializable
enum class AlignmentCheckKind {
    SAMPLE_RATE,
    BIT_DEPTH,
    EFFECTS,
    DIRECT_PCM,
}

@Serializable
data class ConfigAlignmentCheck(
    val kind: AlignmentCheckKind,
    val expected: String,
    val actual: String,
    val matched: Boolean,
)

@Serializable
data class AudioFlingerReport(
    val rawDump: String = "",
    val isAvailable: Boolean = false,
    val threads: List<AudioFlingerThreadInfo> = emptyList(),
    val effects: List<AudioFlingerEffectInfo> = emptyList(),
    val primaryThread: AudioFlingerThreadInfo? = null,
    val isPlaybackActive: Boolean = false,
    val isResampling: Boolean = false,
    val resampledFromHz: Int? = null,
    val resampledToHz: Int? = null,
    val coloringEffects: List<AudioFlingerEffectInfo> = emptyList(),
    val activeSourceApp: String = "",
    val activeSourcePackage: String = "",
    val activeSourcePid: Int? = null,
    val activeSourceSampleRateHz: Int? = null,
    val activeSourceFormat: String = "",
) {
    val hasDolbyEffect: Boolean
        get() = effects.any { it.isDolby }

    val hasActiveDolbyEffect: Boolean
        get() = effects.any { it.isDolby && it.isEnabled }
}

@Serializable
enum class TinymixCheckStatus {
    OK,
    MISMATCH,
    ABSENT,
    INVALID,
}

@Serializable
data class TinymixCheckRow(
    val control: String,
    val expected: String,
    val actual: String,
    val status: TinymixCheckStatus,
)

@Serializable
data class TinymixCheckReport(
    val cardId: String = "0",
    val rows: List<TinymixCheckRow> = emptyList(),
) {
    val total: Int get() = rows.size
    val okCount: Int get() = rows.count { it.status == TinymixCheckStatus.OK }
    val mismatchCount: Int get() = rows.count { it.status == TinymixCheckStatus.MISMATCH }
    val absentCount: Int get() = rows.count { it.status == TinymixCheckStatus.ABSENT }
    val invalidCount: Int get() = rows.count { it.status == TinymixCheckStatus.INVALID }
    val hasIssues: Boolean get() = mismatchCount > 0 || absentCount > 0 || invalidCount > 0
}

@Serializable
data class DiagnosticsSnapshot(
    val timestampMillis: Long = 0L,
    val streams: List<ActiveAudioStream> = emptyList(),
    val bluetooth: BluetoothAudioStatus = BluetoothAudioStatus(),
    val effects: EffectChainStatus = EffectChainStatus(),
    val audioFlinger: AudioFlingerReport = AudioFlingerReport(),
    val tinymix: TinymixCheckReport = TinymixCheckReport(),
    val alignmentChecks: List<ConfigAlignmentCheck> = emptyList(),
    val rawTinymixSnippet: String = "",
    val usbMicFixActive: Boolean = false,
)
