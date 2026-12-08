package com.nlsound.app.core.diagnostics

data class ActiveAudioStream(
    val source: String, // "ALSA PCM", "USB DAC", "AudioFlinger HAL"
    val cardName: String,
    val path: String,
    val format: String,
    val sampleRate: String,
    val channels: String,
    val rawDetails: String,
)

data class BluetoothAudioStatus(
    val isConnected: Boolean,
    val codecName: String,
    val sampleRate: String,
    val bitsPerSample: String,
    val channelMode: String,
    val rawExcerpt: String,
)

data class EffectChainStatus(
    val activeLines: List<String>,
    val hasActiveEffects: Boolean,
)

enum class OutputThreadType {
    DIRECT,
    OFFLOAD,
    MMAP,
    MIXER,
    DUPLICATING,
    SPATIALIZER,
    UNKNOWN,
}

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

enum class EffectCategory {
    VENDOR_DSP,
    DRC_LIMITER,
    SPATIAL_VIRTUALIZER,
    EQ_ENHANCER,
    VOLUME,
    VOICE_CALL,
    OTHER,
}

data class AudioFlingerTrackInfo(
    val isActive: Boolean,
    val sampleRateHz: Int?,
    val formatLabel: String,
    val rawLine: String,
)

data class AudioFlingerEffectInfo(
    val rawName: String,
    val friendlyName: String,
    val category: EffectCategory,
    val isEnabled: Boolean,
    val uuid: String = "",
)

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
)

enum class AlignmentCheckKind {
    SAMPLE_RATE,
    BIT_DEPTH,
    EFFECTS,
    DIRECT_PCM,
}

data class ConfigAlignmentCheck(
    val kind: AlignmentCheckKind,
    val expected: String,
    val actual: String,
    val matched: Boolean,
)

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
)

enum class TinymixCheckStatus {
    OK,
    MISMATCH,
    ABSENT,
    INVALID,
}

data class TinymixCheckRow(
    val control: String,
    val expected: String,
    val actual: String,
    val status: TinymixCheckStatus,
)

data class TinymixCheckReport(
    val cardId: String,
    val rows: List<TinymixCheckRow>,
) {
    val total: Int get() = rows.size
    val okCount: Int get() = rows.count { it.status == TinymixCheckStatus.OK }
    val mismatchCount: Int get() = rows.count { it.status == TinymixCheckStatus.MISMATCH }
    val absentCount: Int get() = rows.count { it.status == TinymixCheckStatus.ABSENT }
}

data class DiagnosticsSnapshot(
    val timestampMillis: Long = 0L,
    val streams: List<ActiveAudioStream> = emptyList(),
    val bluetooth: BluetoothAudioStatus = BluetoothAudioStatus(false, "", "", "", "", ""),
    val effects: EffectChainStatus = EffectChainStatus(emptyList(), false),
    val audioFlinger: AudioFlingerReport = AudioFlingerReport(),
    val tinymix: TinymixCheckReport = TinymixCheckReport("default", emptyList()),
    val usbMicFixActive: Boolean = false,
)
