package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class TransactionTrigger {
    MANUAL,
    PRESET,
    PROFILE_IMPORT,
    ROLLBACK,
    FULL_STOCK_RESTORE,
    USB_MIC_TILE,
    DOLBY_COMMIT,
    INTEGRITY_REPAIR,
    OTA_REBASE,
    CLEAN_REAPPLY,
}

object FilePatchAction {
    const val PATCHED = "PATCHED"
    const val REMOVED_OVERLAY = "REMOVED_OVERLAY"
    const val ZEROED_ACDB = "ZEROED_ACDB"
    const val PREPATCHED_ACDB = "PREPATCHED_ACDB"
    const val DECLARATIVE_ACDB = "DECLARATIVE_ACDB"
    const val DECLARATIVE_SMARTPA = "DECLARATIVE_SMARTPA"
    const val BINARY_TFA = "BINARY_TFA"
    const val DOLBY_XML = "DOLBY_XML"
}

@Serializable
data class FileChangeRecord(
    val originalPath: String,
    val overlayPath: String,
    val isExtraPartition: Boolean,
    val action: String, // "PATCHED", "REMOVED_OVERLAY", "ZEROED_ACDB", "PREPATCHED_ACDB", "BINARY_TFA", "DOLBY_XML"
    val stockSha256: String,
    val newSha256: String,
    val unifiedDiff: String = "",
    val xmlValidated: Boolean = true,
    val warning: String? = null,
)

@Serializable
data class PropChangeRecord(
    val key: String,
    val beforeValue: String?,
    val afterValue: String?,
    val isPersist: Boolean,
    val requiresReboot: Boolean,
    val group: PropTweakGroup? = null,
    val beforeIsDefault: Boolean = false,
    val verifiedBinaries: List<String> = emptyList(),
    val compiledDefault: String? = null,
    val valueOrigin: PropValueOrigin = PropValueOrigin.UNKNOWN,
    val originDetail: String = "",
)

@Serializable
data class AlsaChangeRecord(
    val control: String,
    val beforeValue: String?,
    val afterValue: String?,
)

@Serializable
data class SysfsChangeRecord(
    val path: String,
    val beforeValue: String?,
    val afterValue: String?,
)

@Serializable
data class PackageChangeRecord(
    val packageName: String,
    val wasEnabledBefore: Boolean,
    val disabledAfter: Boolean,
)

@Serializable
data class BaselineSnapshotMeta(
    val fileSha256: MutableMap<String, String> = mutableMapOf(),
    val originalProps: MutableMap<String, String?> = mutableMapOf(),
    val originalAlsa: MutableMap<String, String?> = mutableMapOf(),
    val originalSysfs: MutableMap<String, String?> = mutableMapOf(),
    val originallyEnabledPackages: MutableSet<String> = mutableSetOf(),
    val disabledByUsPackages: MutableSet<String> = mutableSetOf(),
    var romFingerprint: String = "",
)

@Serializable
data class AuditTransactionDetail(
    val id: Long,
    val timestampMillis: Long,
    val trigger: TransactionTrigger,
    val summary: String,
    val previousConfigJson: String,
    val appliedConfigJson: String,
    val requiresReboot: Boolean,
    val fileChanges: List<FileChangeRecord>,
    val propChanges: List<PropChangeRecord>,
    val alsaChanges: List<AlsaChangeRecord>,
    val sysfsChanges: List<SysfsChangeRecord>,
    val packageChanges: List<PackageChangeRecord>,
    val warnings: List<String>,
) {
    val totalOperations: Int
        get() = fileChanges.size + propChanges.size + alsaChanges.size + sysfsChanges.size + packageChanges.size
}
