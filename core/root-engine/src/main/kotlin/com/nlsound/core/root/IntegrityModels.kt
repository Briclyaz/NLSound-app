package com.nlsound.core.root

import com.nlsound.core.audio.sha256Hex
import kotlinx.serialization.Serializable

@Serializable
enum class IntegrityStatus {
    /** Active tweaks / Dolby overlay match the expected manifest completely. */
    HEALTHY,
    /** No active System Audio tweaks and no Dolby overlay (nothing to guard). */
    IDLE,
    /** Changes were applied in the current boot and are waiting for a reboot to take effect. */
    PENDING_REBOOT,
    /** External tampering, missing/modified module files, shadowed targets, or overridden props. */
    TAMPERED,
    /** Audio Modification Library (AML) placed skip_mount / merged overlays. */
    AML_MERGED,
    /** ROM fingerprint or underlying OEM stock configs changed after an OTA update. */
    OTA_DETECTED,
    /** Legacy NLSound or standalone DaxTune module is active alongside nlsound_engine. */
    LEGACY_CONFLICT,
    /** Companion module was disabled by NLSound's own Bootloop/Audio-HAL Watchdog (not tampering). */
    WATCHDOG_DISABLED,
}

@Serializable
enum class IntegrityIssueKind {
    MODULE_DISABLED_EXTERNALLY,
    MODULE_REMOVED,
    MODULE_SKIP_MOUNT,
    MODULE_FILE_MODIFIED,
    MODULE_FILE_MISSING,
    TARGET_FILE_SHADOWED,
    PROP_OVERRIDDEN,
    EXTERNAL_CONFLICTING_PROP,
    AML_ACTIVE,
    OTA_ROM_CHANGED,
    LEGACY_MODULE_ACTIVE,
}

@Serializable
data class IntegrityManifestFileEntry(
    val targetPath: String,
    val overlayRelPath: String,
    val expectedSha256: String,
    val stockSha256: String = "",
    val isDolby: Boolean = false,
    val isBinary: Boolean = false,
    val hotMountedInBoot: Boolean = false,
)

@Serializable
data class IntegrityManifest(
    val version: Int = 1,
    val updatedAtMillis: Long = 0L,
    val commitBootId: String = "",
    val romFingerprint: String = "",
    val hasActiveSystemTweaks: Boolean = false,
    val hasActiveDolbyOverlay: Boolean = false,
    /** Relative paths inside `/data/adb/modules/nlsound_engine` -> expected SHA-256. */
    val moduleFiles: Map<String, String> = emptyMap(),
    /** Managed live target paths (`/vendor/etc/...`, `/odm/etc/dolby/...`, etc.). */
    val managedTargets: List<IntegrityManifestFileEntry> = emptyList(),
    /** Merged system + Dolby props written to `system.prop`. */
    val managedProps: Map<String, String> = emptyMap(),
    /** Props applied live immediately (`persist.*` or live-set props). */
    val managedLiveProps: Set<String> = emptySet(),
)

@Serializable
data class IntegrityIssue(
    val kind: IntegrityIssueKind,
    val pathOrKey: String,
    val expectedValue: String = "",
    val actualValue: String = "",
    val culpritModuleId: String = "",
    val culpritModuleName: String = "",
    val sourceType: String = "",
    val unifiedDiff: String = "",
    val isDolby: Boolean = false,
    val fingerprint: String = "",
) {
    fun withComputedFingerprint(): IntegrityIssue {
        val raw = "${kind.name}|$pathOrKey|$actualValue|$culpritModuleId"
        return copy(fingerprint = raw.toByteArray(Charsets.UTF_8).sha256Hex().take(24))
    }
}

@Serializable
data class IgnoredIntegrityEntry(
    val fingerprint: String,
    val kind: IntegrityIssueKind,
    val pathOrKey: String,
    val culpritModuleId: String = "",
    val ignoredAtMillis: Long = 0L,
)

@Serializable
data class PassiveAudioModuleInfo(
    val moduleId: String,
    val name: String,
    val isAml: Boolean = false,
)

@Serializable
data class IntegrityModuleSummary(
    val moduleId: String,
    val name: String,
    val isLegacyNlsound: Boolean = false,
    val isStandaloneDaxTune: Boolean = false,
    val isAml: Boolean = false,
    val touchesAudioFiles: Boolean = false,
    val overriddenPropKeys: Map<String, String> = emptyMap(),
)

@Serializable
data class TargetAttributionInfo(
    val targetPath: String,
    val liveSha256: String = "",
    val oemStockSha256: String = "",
    val sourceType: String = "",
    val culpritModuleId: String = "",
    val culpritModuleName: String = "",
)

/**
 * Snapshot collected in a single UID-0 pass from [PureKotlinRootOps] and passed into
 * [IntegrityGuardEngine.verify].
 */
@Serializable
data class IntegrityProbeSnapshot(
    val currentBootId: String = "",
    val currentRomFingerprint: String = "",
    val activeModules: List<IntegrityModuleSummary> = emptyList(),
    val targetAttributions: Map<String, TargetAttributionInfo> = emptyMap(),
    val liveProps: Map<String, String> = emptyMap(),
    val bootAlertSummary: String = "",
)

@Serializable
data class IntegrityReport(
    val status: IntegrityStatus = IntegrityStatus.IDLE,
    val checkedAtMillis: Long = 0L,
    val currentBootId: String = "",
    val currentRomFingerprint: String = "",
    val manifestRomFingerprint: String = "",
    val activeIssues: List<IntegrityIssue> = emptyList(),
    val ignoredIssues: List<IntegrityIssue> = emptyList(),
    val ignoredEntries: List<IgnoredIntegrityEntry> = emptyList(),
    val culpritModules: List<IntegrityModuleSummary> = emptyList(),
    val legacyModules: List<IntegrityModuleSummary> = emptyList(),
    val passiveAudioModules: List<PassiveAudioModuleInfo> = emptyList(),
    val forcePriorityOnBoot: Boolean = false,
    val bootAlertPending: Boolean = false,
    val amlDetected: Boolean = false,
    val pendingRebootCount: Int = 0,
) {
    val hasAlert: Boolean
        get() = status == IntegrityStatus.TAMPERED ||
            status == IntegrityStatus.AML_MERGED ||
            status == IntegrityStatus.OTA_DETECTED ||
            status == IntegrityStatus.LEGACY_CONFLICT

    val totalActiveIssueCount: Int
        get() = activeIssues.size

    val affectedFileCount: Int
        get() = activeIssues.count {
            it.kind == IntegrityIssueKind.TARGET_FILE_SHADOWED ||
                it.kind == IntegrityIssueKind.MODULE_FILE_MODIFIED ||
                it.kind == IntegrityIssueKind.MODULE_FILE_MISSING
        }

    val affectedPropCount: Int
        get() = activeIssues.count {
            it.kind == IntegrityIssueKind.PROP_OVERRIDDEN ||
                it.kind == IntegrityIssueKind.EXTERNAL_CONFLICTING_PROP
        }
}

@Serializable
enum class RepairCulpritStrategy {
    /** Disable the specific colliding module(s) so NLSound mounts cleanly without conflict. */
    DISABLE_CULPRITS,
    /** Keep the third-party module enabled, but enforce NLSound priority on boot via bind-mount + resetprop. */
    KEEP_AND_FORCE_PRIORITY,
}

data class IntegrityRepairResult(
    val success: Boolean,
    val repairedFiles: Int = 0,
    val repairedProps: Int = 0,
    val disabledModules: List<String> = emptyList(),
    val forcedPriorityEnabled: Boolean = false,
    val requiresReboot: Boolean = false,
    val errorMessage: String? = null,
)
