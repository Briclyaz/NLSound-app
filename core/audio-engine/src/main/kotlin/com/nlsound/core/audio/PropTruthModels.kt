package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class PropHookSource {
    ELF_NATIVE,
    DEX_BYTECODE,
    INIT_RC,
}

@Serializable
enum class PropVerdictKind {
    DEFAULT_BOOL,
    DEFAULT_INT,
    DEFAULT_FLOAT,
    DEFAULT_STR,
    DYNAMIC_DEFAULT,
    DYNAMIC_SETTER,
    INIT_RC_TRIGGER,
    NOT_FOUND_IN_BINARY,
}

@Serializable
enum class PropValueOrigin {
    ROM_BINARY_DEFAULT,
    BUILD_PROP,
    INIT_RC,
    PERSIST_DATA,
    EXTERNAL_MODULE,
    NLSOUND_MODULE,
    UNKNOWN,
}

@Serializable
enum class PropTweakGroup {
    VOLUME_STEPS,
    BIT_DEPTH,
    LIMITERS_DRC,
    SAFE_VOLUME_AAC_DRC,
    RESAMPLER_ENGINE,
    AAUDIO_MMAP,
    HIFI_DIRECT_PATH,
    BLUETOOTH,
    SPATIALIZER,
    OEM_DSP_BYPASS,
    DISABLE_ALL_EFFECTS,
    CUSTOM_OVERRIDES,
}

@Serializable
enum class PropResolutionStatus {
    APPLY,
    SKIP_ALREADY_DEFAULT,
    SKIP_DEAD_PLACEBO,
    FALLBACK_UNSCANNED,
}

@Serializable
data class PropBinaryHit(
    val binaryPath: String,
    val binaryName: String,
    val hookSource: PropHookSource,
    val verdict: PropVerdictKind,
    val compiledDefault: String? = null,
)

@Serializable
data class PropTruthEntry(
    val key: String,
    val isAlive: Boolean,
    val hits: List<PropBinaryHit> = emptyList(),
    val primaryVerdict: PropVerdictKind = PropVerdictKind.NOT_FOUND_IN_BINARY,
    val compiledDefault: String? = null,
    val liveValue: String? = null,
    val valueOrigin: PropValueOrigin = PropValueOrigin.UNKNOWN,
    val originDetail: String = "",
) {
    /**
     * Effective current value visible to Android (strict Overridify Ground-Truth rules):
     * 1) live `getprop` value if present;
     * 2) compiled ROM default (`DEFAULT_BOOL` / `DEFAULT_INT` / `DEFAULT_FLOAT` / `DEFAULT_STR`, with empty string rendered as `""`);
     * 3) `null` for `DYNAMIC_DEFAULT` / `DYNAMIC_SETTER` / `INIT_RC_TRIGGER` (never guessing `false`).
     */
    fun effectiveCurrentValue(): String? {
        val live = liveValue?.trim()?.takeIf { it.isNotEmpty() }
        if (live != null) return live

        return when (primaryVerdict) {
            PropVerdictKind.DEFAULT_BOOL -> compiledDefault?.trim()?.takeIf { it.isNotEmpty() }
            PropVerdictKind.DEFAULT_INT -> compiledDefault?.trim()?.takeIf { it.isNotEmpty() }
            PropVerdictKind.DEFAULT_FLOAT -> compiledDefault?.trim()?.takeIf { it.isNotEmpty() }
            PropVerdictKind.DEFAULT_STR -> {
                val s = compiledDefault?.trim().orEmpty()
                if (s.isNotEmpty()) s else "\"\""
            }
            PropVerdictKind.DYNAMIC_DEFAULT,
            PropVerdictKind.DYNAMIC_SETTER,
            PropVerdictKind.INIT_RC_TRIGGER,
            PropVerdictKind.NOT_FOUND_IN_BINARY,
            -> null
        }
    }
}

@Serializable
enum class PropScanStage {
    COLLECT,
    INDEXING,
    SCANNING_ELF,
    SCANNING_DEX,
    FINALIZING,
}

@Serializable
data class PropScanProgress(
    val stage: PropScanStage = PropScanStage.COLLECT,
    val fraction: Float = 0f,
    val done: Int = 0,
    val total: Int = 0,
)

@Serializable
data class PropTruthReport(
    val scannerVersion: String = "",
    val buildFingerprint: String = "",
    val isComplete: Boolean = false,
    val errorMessage: String? = null,
    val scannedElfCount: Int = 0,
    val scannedDexCount: Int = 0,
    val scannedRcCount: Int = 0,
    val scanDurationMs: Long = 0L,
    val entries: Map<String, PropTruthEntry> = emptyMap(),
    val allAlivePropKeysCount: Int = 0,
) {
    fun lookup(key: String): PropTruthEntry? = entries[key]
}

@Serializable
data class PropDecisionRecord(
    val key: String,
    val group: PropTweakGroup,
    val desiredValue: String,
    val currentValue: String? = null,
    val compiledDefault: String? = null,
    val status: PropResolutionStatus,
    val hits: List<PropBinaryHit> = emptyList(),
    val valueOrigin: PropValueOrigin = PropValueOrigin.UNKNOWN,
    val originDetail: String = "",
    val requiresReboot: Boolean = false,
)

@Serializable
data class PropGroupSupportSummary(
    val group: PropTweakGroup,
    val totalRules: Int = 0,
    val aliveCount: Int = 0,
    val deadCount: Int = 0,
    val alreadySatisfiedCount: Int = 0,
    val actionableCount: Int = 0,
) {
    val isSupportedOnDevice: Boolean get() = aliveCount > 0
}

@Serializable
data class PropResolutionResult(
    val propsToApply: LinkedHashMap<String, String>,
    val decisions: List<PropDecisionRecord>,
)

@Serializable
data class AudioPropRadarEntry(
    val key: String,
    val currentValue: String,
    val truth: PropTruthEntry,
    val managedGroup: PropTweakGroup? = null,
)

@Serializable
data class AudioPropRadarReport(
    val scannerVersion: String = "",
    val isComplete: Boolean = false,
    val errorMessage: String? = null,
    val scannedElfCount: Int = 0,
    val scannedDexCount: Int = 0,
    val scanDurationMs: Long = 0L,
    val managedProps: List<AudioPropRadarEntry> = emptyList(),
    val liveAudioSystemProps: List<AudioPropRadarEntry> = emptyList(),
    val placeboOrOrphanProps: List<AudioPropRadarEntry> = emptyList(),
)
