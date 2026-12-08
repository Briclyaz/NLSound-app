package com.nlsound.app

import com.nlsound.app.core.rollback.AuditMapper
import com.nlsound.core.audio.AlsaChangeRecord
import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.FileChangeRecord
import com.nlsound.core.audio.PropChangeRecord
import com.nlsound.core.audio.TransactionTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditMapperTest {

    @Test
    fun roundTripsAuditTransactionDetailThroughRoomEntity() {
        val original = AuditTransactionDetail(
            id = 7L,
            timestampMillis = 1710000000000L,
            trigger = TransactionTrigger.MANUAL,
            summary = "Test apply",
            previousConfigJson = "{}",
            appliedConfigJson = "{\"directPcmRouting\":true}",
            requiresReboot = true,
            fileChanges = listOf(
                FileChangeRecord(
                    originalPath = "/vendor/etc/mixer_paths.xml",
                    overlayPath = "system/vendor/etc/mixer_paths.xml",
                    isExtraPartition = false,
                    action = "PATCHED",
                    stockSha256 = "aaa",
                    newSha256 = "bbb",
                    unifiedDiff = "-84\n+92",
                ),
            ),
            propChanges = listOf(
                PropChangeRecord("persist.audio.fluence.speaker", "true", "false", isPersist = true, requiresReboot = false),
            ),
            alsaChanges = listOf(
                AlsaChangeRecord("RX_RX0 Digital Volume", "84", "92"),
            ),
            sysfsChanges = emptyList(),
            packageChanges = emptyList(),
            warnings = listOf("Reboot recommended"),
        )

        val entity = AuditMapper.toEntity(original)
        val restored = AuditMapper.toDetail(entity)

        assertEquals(original.id, restored.id)
        assertEquals(original.trigger, restored.trigger)
        assertEquals(original.summary, restored.summary)
        assertEquals(1, restored.fileChanges.size)
        assertEquals(1, restored.propChanges.size)
        assertEquals(1, restored.alsaChanges.size)
        assertTrue(restored.requiresReboot)
        assertEquals(original.warnings, restored.warnings)
    }
}
