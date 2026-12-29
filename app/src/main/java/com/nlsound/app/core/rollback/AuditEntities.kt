package com.nlsound.app.core.rollback

import androidx.room3.Entity
import androidx.room3.PrimaryKey

/**
 * Room persistence entity matching schema v1 (`app/schemas/com.nlsound.app.core.rollback.AuditDatabase/1.json`).
 * Domain audit types live in `:core:audio-engine` (`com.nlsound.core.audio.*`).
 */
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
