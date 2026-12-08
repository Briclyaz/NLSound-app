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
    val tinymix: TinymixCheckReport = TinymixCheckReport("default", emptyList()),
    val usbMicFixActive: Boolean = false,
)
