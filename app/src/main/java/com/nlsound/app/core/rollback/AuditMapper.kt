package com.nlsound.app.core.rollback

import com.nlsound.core.audio.AlsaChangeRecord
import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.FileChangeRecord
import com.nlsound.core.audio.PackageChangeRecord
import com.nlsound.core.audio.PropChangeRecord
import com.nlsound.core.audio.SysfsChangeRecord
import com.nlsound.core.audio.TransactionTrigger
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

object AuditMapper {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun toDetail(entity: AuditTransactionEntity): AuditTransactionDetail {
        val trigger = runCatching { TransactionTrigger.valueOf(entity.trigger) }
            .getOrDefault(TransactionTrigger.MANUAL)
        return AuditTransactionDetail(
            id = entity.id,
            timestampMillis = entity.timestampMillis,
            trigger = trigger,
            summary = entity.summary,
            previousConfigJson = entity.previousConfigJson,
            appliedConfigJson = entity.appliedConfigJson,
            requiresReboot = entity.requiresReboot,
            fileChanges = decodeList(entity.fileChangesJson, FileChangeRecord.serializer()),
            propChanges = decodeList(entity.propChangesJson, PropChangeRecord.serializer()),
            alsaChanges = decodeList(entity.alsaChangesJson, AlsaChangeRecord.serializer()),
            sysfsChanges = decodeList(entity.sysfsChangesJson, SysfsChangeRecord.serializer()),
            packageChanges = decodeList(entity.packageChangesJson, PackageChangeRecord.serializer()),
            warnings = decodeList(entity.warningsJson, String.serializer()),
        )
    }

    fun toEntity(detail: AuditTransactionDetail): AuditTransactionEntity = AuditTransactionEntity(
        id = detail.id,
        timestampMillis = detail.timestampMillis,
        trigger = detail.trigger.name,
        summary = detail.summary,
        previousConfigJson = detail.previousConfigJson,
        appliedConfigJson = detail.appliedConfigJson,
        requiresReboot = detail.requiresReboot,
        fileChangesJson = json.encodeToString(ListSerializer(FileChangeRecord.serializer()), detail.fileChanges),
        propChangesJson = json.encodeToString(ListSerializer(PropChangeRecord.serializer()), detail.propChanges),
        alsaChangesJson = json.encodeToString(ListSerializer(AlsaChangeRecord.serializer()), detail.alsaChanges),
        sysfsChangesJson = json.encodeToString(ListSerializer(SysfsChangeRecord.serializer()), detail.sysfsChanges),
        packageChangesJson = json.encodeToString(ListSerializer(PackageChangeRecord.serializer()), detail.packageChanges),
        warningsJson = json.encodeToString(ListSerializer(String.serializer()), detail.warnings),
    )

    private fun <T> decodeList(raw: String, serializer: KSerializer<T>): List<T> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(serializer), raw)
        }.getOrDefault(emptyList())
    }
}
