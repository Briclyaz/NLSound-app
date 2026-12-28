package com.nlsound.core.root

import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.HalBinaryTruthReport
import com.nlsound.core.audio.KernelPcmProbeEntry
import com.nlsound.core.audio.MountEnvironment
import com.nlsound.core.audio.UsbDacStreamDescriptor
import kotlinx.serialization.Serializable

enum class RootManagerType {
    MAGISK,
    KERNELSU,
    APATCH,
    SU_GENERIC,
    NONE,
}

data class ConflictingModuleInfo(
    val moduleId: String,
    val name: String,
    val isLegacyNlsound: Boolean = false,
    val isStandaloneDaxTune: Boolean = false,
    val touchesAudioFiles: Boolean = false,
)

data class RootStatus(
    val isRootGranted: Boolean = false,
    val managerType: RootManagerType = RootManagerType.NONE,
    val managerVersion: String = "",
    val companionModuleInstalled: Boolean = false,
    val companionModuleDisabled: Boolean = false,
    val watchdogTriggeredReason: String? = null,
    val conflictingModules: List<ConflictingModuleInfo> = emptyList(),
    val mountEnv: MountEnvironment = MountEnvironment(),
)

data class ShellExecResult(
    val exitCode: Int,
    val stdout: List<String>,
    val stderr: List<String>,
) {
    val isSuccess: Boolean get() = exitCode == 0
    val outputText: String get() = stdout.joinToString("\n")
}

fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

// --- Dolby Atmos DAX Environment & Telemetry Models (from DaxTune) ---

enum class ConfigSourceType {
    OEM_STOCK,
    BIND_MOUNT,
    OVERLAYFS,
    NOMOUNT_OR_HIDDEN,
    NLSOUND_OVERLAY,
}

data class ExternalModInfo(
    val sourceType: ConfigSourceType = ConfigSourceType.OEM_STOCK,
    val moduleId: String = "",
    val sourcePath: String = "",
    val activeSha256: String = "",
    val oemStockSha256: String = "",
    val conflictWithOverlay: Boolean = false,
    val lastCommittedSha256: String = "",
) {
    val isExternalMod: Boolean
        get() = sourceType != ConfigSourceType.OEM_STOCK && sourceType != ConfigSourceType.NLSOUND_OVERLAY
}

@Serializable
enum class DolbyHealthSeverity {
    OK,
    BYPASSED,
    DEGRADED,
    BROKEN,
    ABSENT,
}

@Serializable
enum class DolbyIssueCode {
    NO_XML_AND_NO_LIBS,
    EFFECT_NOT_LOADED_IN_AUDIOFLINGER,
    HAL_SERVICE_NOT_RUNNING,
    BLOCKING_SYSTEM_PROPS,
    EFFECTS_XML_STRIPPED,
    DOLBY_PACKAGE_DISABLED,
    NLSOUND_DISABLE_ALL_EFFECTS,
    NLSOUND_BYPASS_PROPS_ACTIVE,
    DIRECT_PCM_BYPASS_WARNING,
    EXTERNAL_MOD_CONFLICT,
    DOLBY_BYPASSED_BY_USER,
}

@Serializable
data class DolbyHealthIssue(
    val code: DolbyIssueCode,
    val severity: DolbyHealthSeverity,
    val details: String = "",
)

@Serializable
data class DolbyHealthReport(
    val severity: DolbyHealthSeverity = DolbyHealthSeverity.OK,
    val xmlFound: Boolean = false,
    val libsFound: Boolean = false,
    val halRunning: Boolean = false,
    val audioEffectAttached: Boolean = false,
    val audioEffectError: String = "",
    val effectsXmlHasDap: Boolean = true,
    val blockingProps: List<String> = emptyList(),
    val bypassProps: List<String> = emptyList(),
    val disabledDolbyPackages: List<String> = emptyList(),
    val issues: List<DolbyHealthIssue> = emptyList(),
)

data class DolbyDeviceEnvironment(
    val rootUid: Int = -1,
    val rootPid: Int = -1,
    val selinuxContext: String = "unknown",
    val daxVersion: String = "",
    val halInfo: String = "",
    val activeXmlPath: String = "",
    val spatializerXmlPath: String = "",
    val sqliteDbPath: String = "",
    val sqliteDbSizeKb: Long = 0L,
    val sqliteSignatureMd5: String = "",
    val activeProfileId: Int = -1,
    val dapEnabled: Boolean = false,
    val externalMod: ExternalModInfo = ExternalModInfo(),
    val goldenBackupExists: Boolean = false,
    val dolbyOverlayInstalled: Boolean = false,
    val dapCoreVersion: String = "",
    val xmlFormatVersion: String = "",
    val xmlToolVersion: String = "",
    val oemPropVersion: String = "",
    val customBinaryModId: String = "",
    val activeTuningsByPort: Map<String, String> = emptyMap(),
    val health: DolbyHealthReport = DolbyHealthReport(),
) {
    val isDolbyDetected: Boolean
        get() = activeXmlPath.isNotBlank() || daxVersion.isNotBlank()
}

data class LiveSqliteState(
    val profileId: Int = -1,
    val dapEnabled: Boolean = false,
    val activeTuningsByPort: Map<String, String> = emptyMap(),
)

data class XmlLayersResult(
    val activeXml: String,
    val oemStockXml: String?,
)

data class LiveApplyResult(
    val success: Boolean,
    val statusCode: Int,
    val message: String,
)

data class TeeVerificationResult(
    val success: Boolean,
    val lines: List<String>,
    val parsedParams: Map<String, String>,
    val error: String = "",
)

enum class PropVerificationStatus {
    VERIFIED_CODE_REF,
    VERIFIED_BINARY_STR,
    UNVERIFIED_PLACEBO,
}

enum class PropSubsystem {
    AUDIO_DAP,
    SYSTEM_ID,
    UNKNOWN,
}

enum class PropValueKind {
    BOOL_ZERO_ONE,
    BOOL_TRUE_FALSE,
    INT_RANGE,
    STRING,
}

data class DolbySystemProperty(
    val name: String,
    val currentValue: String,
    val persistedValue: String,
    val status: PropVerificationStatus,
    val subsystem: PropSubsystem,
    val valueKind: PropValueKind = PropValueKind.STRING,
    val rangeHint: String = "",
    val defaultValue: String = "",
    val verifiedBinaries: List<String> = emptyList(),
    val isReadOnly: Boolean = name.startsWith("ro."),
    val note: String = "",
)

@Serializable
data class PureRootHardwareScanPayload(
    val discoveredPaths: List<String> = emptyList(),
    val substreamsSysfs: List<String> = emptyList(),
    val highPerfSysfs: List<String> = emptyList(),
    val detectedCodecs: List<String> = emptyList(),
    val detectedSmartPas: List<String> = emptyList(),
    val soundCards: List<String> = emptyList(),
    val kernelPcmProbes: List<KernelPcmProbeEntry> = emptyList(),
    val usbDacDescriptors: List<UsbDacStreamDescriptor> = emptyList(),
    val halSupportsPlaybackFloat: Boolean? = null,
    val palReadsOdmEtc: Boolean? = null,
    val halBinaryTruth: HalBinaryTruthReport = HalBinaryTruthReport(),
    val audioPolicyConfigSource: String? = null,
    val soundCardLongName: String = "",
    val kernelAlsaControls: List<AlsaControlInfo> = emptyList(),
    val isAidlEffectHal: Boolean? = null,
    val effectsConfigSearchDirs: List<String> = emptyList(),
    val audioEffectsCanonicalPaths: Map<String, String> = emptyMap(),
    val liveHalOpenAcdbPaths: List<String> = emptyList(),
    val hwPlatform: String = "",
)

@Serializable
data class PureRootAlsaStreamEntry(
    val source: String,
    val cardName: String,
    val format: String,
    val sampleRate: String,
    val channels: String,
    val ownerPid: Int? = null,
    val ownerProcess: String = "",
    val isDirectBypass: Boolean = false,
)

@Serializable
data class PureRootAlsaStreamsPayload(
    val streams: List<PureRootAlsaStreamEntry> = emptyList(),
)

@Serializable
data class AlsaCardInfo(
    val cardId: Int,
    val shortName: String,
    val longName: String = "",
    val isUsb: Boolean = false,
)

@Serializable
data class AlsaControlWriteResult(
    val ok: Boolean,
    val verifiedValue: String = "",
    val errorMessage: String = "",
)
