package com.nlsound.app.core.rollback

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
enum class TransactionTrigger {
    MANUAL,
    PRESET,
    LEGACY_MIGRATION,
    PROFILE_IMPORT,
    ROLLBACK,
    FULL_STOCK_RESTORE,
    USB_MIC_TILE,
}

@Serializable
data class FileChangeRecord(
    val originalPath: String,
    val overlayPath: String,
    val isExtraPartition: Boolean,
    val action: String, // "PATCHED", "REMOVED_OVERLAY", "ZEROED_ACDB", "PREPATCHED_ACDB", "BINARY_TFA"
    val stockSha256: String,
    val newSha256: String,
    val unifiedDiff: String = "",
    val xmlValidated: Boolean = true,
    val warning: String? = null,
)

@Serializable
data class PropChangeRecord(
    val key: String,
    val beforeValue: String?, // null means unset
    val afterValue: String?,  // null means removed/reverted
    val isPersist: Boolean,
    val requiresReboot: Boolean,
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
)

@Entity(tableName = "audit_transactions")
data class AuditTransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMillis: Long,
    val trigger: String,
    val summary: String,
    val previousConfigJson: String,
    val appliedConfigJson: String,
    val requiresReboot: Boolean,
    val fileChangesJson: String,
    val propChangesJson: String,
    val alsaChangesJson: String,
    val sysfsChangesJson: String,
    val packageChangesJson: String,
    val warningsJson: String,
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
