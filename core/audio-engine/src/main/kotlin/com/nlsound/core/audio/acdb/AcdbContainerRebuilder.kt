package com.nlsound.core.audio.acdb

import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Low-level Copy-on-Write pointer edit targeting a single 32-bit pool offset slot inside
 * an AudioReach (`CDDO`, `SCDO`, `MTDO`, `VCCD`, `CDLU`, `GKVL`, `MTKL`, `GALS`) or
 * Legacy AudioDB (`*CDOT`) offset table.
 */
data class AcdbRawDotEdit(
    val dotFileOffset: Int,
    val newPayload: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AcdbRawDotEdit) return false
        return dotFileOffset == other.dotFileOffset && newPayload.contentEquals(other.newPayload)
    }

    override fun hashCode(): Int = 31 * dotFileOffset + newPayload.contentHashCode()
}

/**
 * Two-Level Copy-on-Write (`LUT -> DOT -> POOL/DATAPOOL`) edit coordinate scoped to a specific
 * `CDLU` / `MTLU` / `SCLU` / `*LUT0` row (`lutPointerFileOffset`) and parameter slot (`slotIndexInBlock`),
 * so shared `CDDO` / `MTDO` / `SCDO` / `*CDOT` offset arrays are automatically cloned & unshared
 * whenever untargeted subgraphs, microphones, or telephony devices share the same `DOT` block.
 */
data class AcdbRowScopedEdit(
    val lutPointerFileOffset: Int,
    val dotChunkTag: String,
    val dotBlockRelOffset: Int,
    val slotIndexInBlock: Int,
    val directDotFileOffset: Int,
    val newPayload: ByteArray,
) {
    val rowSlotKey: Pair<Int, Int>
        get() = if (lutPointerFileOffset >= 0) lutPointerFileOffset to slotIndexInBlock else -1 to directDotFileOffset

    companion object {
        fun fromAudioReach(rec: AudioReachParamRecord, newPayload: ByteArray): AcdbRowScopedEdit =
            AcdbRowScopedEdit(
                lutPointerFileOffset = rec.lutPointerFileOffset,
                dotChunkTag = rec.dotChunkTag,
                dotBlockRelOffset = rec.dotBlockRelOffset,
                slotIndexInBlock = rec.slotIndexInBlock,
                directDotFileOffset = rec.dotFileOffset,
                newPayload = newPayload,
            )

        fun fromLegacy(rec: LegacyParamRecord, newPayload: ByteArray): AcdbRowScopedEdit =
            AcdbRowScopedEdit(
                lutPointerFileOffset = rec.lutPointerFileOffset,
                dotChunkTag = rec.table.cdotTag.trimEnd(),
                dotBlockRelOffset = rec.cdotBlockRelOffset,
                slotIndexInBlock = rec.slotIndexInBlock,
                directDotFileOffset = rec.cdotFileOffset,
                newPayload = newPayload,
            )
    }
}

/**
 * Semantic parameter patch for Tier 1 Qualcomm AudioReach (`.acdb`, `CLIVers_1+`).
 *
 * When [syncRuntimeModuleTags] is enabled (default) and the primary patch targets
 * [AudioReachCalDomain.SUBGRAPH_NON_PERSIST] (`CDLU`/`CDDO`), matching `(subgraphId, instanceId, paramId)`
 * records in [AudioReachCalDomain.MODULE_TAG_TKV] (`MTLU`/`MTDO`) are updated in lockstep so dynamic
 * runtime tag switches never revert the static calibration patch.
 */
data class AcdbAudioReachParamPatch(
    val subgraphId: UInt,
    val instanceId: UInt,
    val paramId: UInt,
    val newPayload: ByteArray,
    val targetDomain: AudioReachCalDomain? = AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
    val exactKeyVector: List<AcdbKeyVal>? = null,
    val requiredKeys: List<AcdbKeyVal> = emptyList(),
    val secondaryIdFilter: UInt? = null,
    val syncRuntimeModuleTags: Boolean = true,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AcdbAudioReachParamPatch) return false
        return subgraphId == other.subgraphId &&
            instanceId == other.instanceId &&
            paramId == other.paramId &&
            targetDomain == other.targetDomain &&
            exactKeyVector == other.exactKeyVector &&
            requiredKeys == other.requiredKeys &&
            secondaryIdFilter == other.secondaryIdFilter &&
            syncRuntimeModuleTags == other.syncRuntimeModuleTags &&
            newPayload.contentEquals(other.newPayload)
    }

    override fun hashCode(): Int {
        var result = subgraphId.hashCode()
        result = 31 * result + instanceId.hashCode()
        result = 31 * result + paramId.hashCode()
        result = 31 * result + (targetDomain?.hashCode() ?: 0)
        result = 31 * result + (exactKeyVector?.hashCode() ?: 0)
        result = 31 * result + requiredKeys.hashCode()
        result = 31 * result + (secondaryIdFilter?.hashCode() ?: 0)
        result = 31 * result + syncRuntimeModuleTags.hashCode()
        result = 31 * result + newPayload.contentHashCode()
        return result
    }
}

/**
 * Semantic parameter patch for Tier 2 Qualcomm Legacy AudioDB (`QCMSNDDB` `AVDB` / `GCDB`).
 */
data class AcdbLegacyParamPatch(
    val moduleId: UInt,
    val paramId: UInt,
    val newPayload: ByteArray,
    val tableFilter: LegacyCalTable? = null,
    val deviceIdFilter: Int? = null,
    val secondaryDeviceIdFilter: Int? = null,
    val sampleRateFilterHz: Int? = null,
    val appTypeFilter: Int? = null,
    val volumeStepFilter: Int? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AcdbLegacyParamPatch) return false
        return moduleId == other.moduleId &&
            paramId == other.paramId &&
            tableFilter == other.tableFilter &&
            deviceIdFilter == other.deviceIdFilter &&
            secondaryDeviceIdFilter == other.secondaryDeviceIdFilter &&
            sampleRateFilterHz == other.sampleRateFilterHz &&
            appTypeFilter == other.appTypeFilter &&
            volumeStepFilter == other.volumeStepFilter &&
            newPayload.contentEquals(other.newPayload)
    }

    override fun hashCode(): Int {
        var result = moduleId.hashCode()
        result = 31 * result + paramId.hashCode()
        result = 31 * result + (tableFilter?.hashCode() ?: 0)
        result = 31 * result + (deviceIdFilter ?: 0)
        result = 31 * result + (secondaryDeviceIdFilter ?: 0)
        result = 31 * result + (sampleRateFilterHz ?: 0)
        result = 31 * result + (appTypeFilter ?: 0)
        result = 31 * result + (volumeStepFilter ?: 0)
        result = 31 * result + newPayload.contentHashCode()
        return result
    }
}

@Serializable
data class AcdbRebuildStats(
    val generation: AcdbGeneration,
    val originalSizeBytes: Int,
    val rebuiltSizeBytes: Int,
    val requestedEditCount: Int,
    val appliedDotUpdateCount: Int,
    val noopIdenticalEditCount: Int,
    val appendedUniqueBlobs: Int,
    val appendedPoolBytes: Int,
    val synchronizedMtluDotCount: Int = 0,
    val unsharedDotBlockCount: Int = 0,
)

data class AcdbRebuildResult(
    val bytes: ByteArray,
    val stats: AcdbRebuildStats,
)

/**
 * Append-only Copy-on-Write (CoW) container rebuilder for Qualcomm AudioReach (`ACDB`) and
 * Legacy AudioDB (`QCMSNDDB`) calibration databases.
 *
 * Key guarantees:
 * 1. **Byte-Exact Round-Trip**: when [edits] is empty (or all edits match existing payloads while
 *    `skipIdenticalPayloads == true`), returns an exact byte-for-byte copy (`SHA-256 == stock`),
 *    preserving factory chunk padding (`HEAD = 42B` vs `44B`), unaligned `QCMSNDDB` chunk addresses,
 *    and factory internal padding inside `POOL` / `DATAPOOL`.
 * 2. **100% Pool Unsharing**: existing bytes in `POOL` / `DATAPOOL` are never overwritten in-place.
 *    Modified payloads are deduplicated and appended strictly to the tail of `POOL` / `DATAPOOL`
 *    with 4-byte alignment, shifting subsequent chunks (`MODM..GALS` or `ACSWVER2`) intact and
 *    updating only the targeted `dotFileOffset` / `cdotFileOffset` pointers (including post-`POOL`
 *    `VCCD` voice offsets after accounting for the forward shift) plus file length fields.
 * 3. **CDLU + MTLU Lockstep Sync**: [resolveAudioReachParameterEdits] and [rebuildAudioReachParameters]
 *    optionally update matching `(subgraphId, instanceId, paramId)` records in `MTLU` (`MODULE_TAG_TKV`)
 *    alongside `CDLU` (`SUBGRAPH_NON_PERSIST`).
 */
object AcdbContainerRebuilder {

    private const val AUDIOREACH_FILE_HEADER_SIZE = 12
    private const val AUDIOREACH_CHUNK_HEADER_SIZE = 8
    private const val LEGACY_FILE_PREAMBLE_SIZE = 32
    private const val LEGACY_CHUNK_HEADER_SIZE = 12

    private val ALLOWED_AUDIOREACH_OFFSET_CHUNKS = setOf(
        "CDDO",
        "SCDO",
        "MTDO",
        "VCCD",
        "CDLU",
        "GKVL",
        "MTKL",
        "GALS",
    )

    private class PayloadKey(val bytes: ByteArray) {
        private val cachedHash: Int = bytes.contentHashCode()
        override fun equals(other: Any?): Boolean =
            this === other || (other is PayloadKey && bytes.contentEquals(other.bytes))
        override fun hashCode(): Int = cachedHash
    }

    fun rebuild(
        originalBytes: ByteArray,
        edits: List<AcdbRawDotEdit>,
        skipIdenticalPayloads: Boolean = true,
        synchronizedMtluDotCount: Int = 0,
    ): AcdbRebuildResult {
        return when (AcdbContainerParser.detectGeneration(originalBytes)) {
            AcdbGeneration.AUDIO_REACH -> rebuildAudioReach(
                originalBytes = originalBytes,
                edits = edits,
                skipIdenticalPayloads = skipIdenticalPayloads,
                synchronizedMtluDotCount = synchronizedMtluDotCount,
            )
            AcdbGeneration.LEGACY_QCMSNDDB -> rebuildLegacyQcmsnddb(
                originalBytes = originalBytes,
                edits = edits,
                skipIdenticalPayloads = skipIdenticalPayloads,
            )
            AcdbGeneration.UNKNOWN -> throw IllegalArgumentException(
                "Unsupported or unrecognized ACDB container header (size=${originalBytes.size})",
            )
        }
    }

    /**
     * Resolves high-level [AcdbAudioReachParamPatch] specifications against a parsed [AudioReachDatabase],
     * automatically pairing `CDLU` (`SUBGRAPH_NON_PERSIST`) edits with compatible `MTLU` (`MODULE_TAG_TKV`)
     * entries when [AcdbAudioReachParamPatch.syncRuntimeModuleTags] is enabled.
     *
     * @return Pair of `(resolvedRawEdits, synchronizedMtluSlotCount)`.
     */
    fun resolveAudioReachParameterEdits(
        db: AudioReachDatabase,
        patches: List<AcdbAudioReachParamPatch>,
    ): Pair<List<AcdbRawDotEdit>, Int> {
        if (patches.isEmpty()) return emptyList<AcdbRawDotEdit>() to 0

        val editsByDot = LinkedHashMap<Int, ByteArray>()
        val syncedMtluDots = LinkedHashSet<Int>()

        for (patch in patches) {
            val constrainedKeyMap = LinkedHashMap<UInt, UInt>()
            patch.exactKeyVector?.forEach { kv -> constrainedKeyMap[kv.keyId] = kv.valueId }
            patch.requiredKeys.forEach { kv -> constrainedKeyMap[kv.keyId] = kv.valueId }

            var matchedPrimaryNonPersist = false

            for (rec in db.parameters) {
                if (rec.subgraphId != patch.subgraphId) continue
                if (rec.instanceId != patch.instanceId) continue
                if (rec.paramId != patch.paramId) continue
                if (patch.targetDomain != null && rec.domain != patch.targetDomain) continue
                if (patch.secondaryIdFilter != null && rec.secondaryId != patch.secondaryIdFilter) continue
                if (patch.exactKeyVector != null && rec.keyVector != patch.exactKeyVector) continue
                if (patch.requiredKeys.isNotEmpty() && !patch.requiredKeys.all { req -> rec.keyVector.contains(req) }) {
                    continue
                }

                editsByDot[rec.dotFileOffset] = patch.newPayload
                if (rec.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST) {
                    matchedPrimaryNonPersist = true
                }
            }

            val shouldSyncMtlu = patch.syncRuntimeModuleTags &&
                (patch.targetDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST || matchedPrimaryNonPersist) &&
                patch.targetDomain != AudioReachCalDomain.MODULE_TAG_TKV

            if (shouldSyncMtlu) {
                for (tkvRec in db.parameters) {
                    if (tkvRec.domain != AudioReachCalDomain.MODULE_TAG_TKV) continue
                    if (tkvRec.subgraphId != patch.subgraphId) continue
                    if (tkvRec.instanceId != patch.instanceId) continue
                    if (tkvRec.paramId != patch.paramId) continue
                    // If the primary patch constrained specific keys (e.g. sampleRateHz = 48000),
                    // ensure any overlapping key present in TKV carries the same value while allowing
                    // pure runtime tag keys (orientation / speaker mode / device state) to sync cleanly.
                    val hasKeyConflict = tkvRec.keyVector.any { kv ->
                        val expected = constrainedKeyMap[kv.keyId]
                        expected != null && expected != kv.valueId
                    }
                    if (hasKeyConflict) continue

                    if (tkvRec.dotFileOffset !in editsByDot) {
                        syncedMtluDots += tkvRec.dotFileOffset
                    }
                    editsByDot[tkvRec.dotFileOffset] = patch.newPayload
                }
            }
        }

        val resolved = editsByDot.entries.map { (dotOff, payload) ->
            AcdbRawDotEdit(dotFileOffset = dotOff, newPayload = payload)
        }
        return resolved to syncedMtluDots.size
    }

    fun resolveAudioReachRowScopedEdits(
        db: AudioReachDatabase,
        patches: List<AcdbAudioReachParamPatch>,
    ): Pair<List<AcdbRowScopedEdit>, Int> {
        if (patches.isEmpty()) return emptyList<AcdbRowScopedEdit>() to 0

        val editsByRowSlot = LinkedHashMap<Pair<Int, Int>, AcdbRowScopedEdit>()
        val syncedMtluRows = LinkedHashSet<Pair<Int, Int>>()

        for (patch in patches) {
            val constrainedKeyMap = LinkedHashMap<UInt, UInt>()
            patch.exactKeyVector?.forEach { kv -> constrainedKeyMap[kv.keyId] = kv.valueId }
            patch.requiredKeys.forEach { kv -> constrainedKeyMap[kv.keyId] = kv.valueId }

            var matchedPrimaryNonPersist = false

            for (rec in db.parameters) {
                if (rec.subgraphId != patch.subgraphId) continue
                if (rec.instanceId != patch.instanceId) continue
                if (rec.paramId != patch.paramId) continue
                if (patch.targetDomain != null && rec.domain != patch.targetDomain) continue
                if (patch.secondaryIdFilter != null && rec.secondaryId != patch.secondaryIdFilter) continue
                if (patch.exactKeyVector != null && rec.keyVector != patch.exactKeyVector) continue
                if (patch.requiredKeys.isNotEmpty() && !patch.requiredKeys.all { req -> rec.keyVector.contains(req) }) {
                    continue
                }

                editsByRowSlot[rec.rowSlotKey] = AcdbRowScopedEdit.fromAudioReach(rec, patch.newPayload)
                if (rec.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST) {
                    matchedPrimaryNonPersist = true
                }
            }

            val shouldSyncMtlu = patch.syncRuntimeModuleTags &&
                (patch.targetDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST || matchedPrimaryNonPersist) &&
                patch.targetDomain != AudioReachCalDomain.MODULE_TAG_TKV

            if (shouldSyncMtlu) {
                for (tkvRec in db.parameters) {
                    if (tkvRec.domain != AudioReachCalDomain.MODULE_TAG_TKV) continue
                    if (tkvRec.subgraphId != patch.subgraphId) continue
                    if (tkvRec.instanceId != patch.instanceId) continue
                    if (tkvRec.paramId != patch.paramId) continue
                    val hasKeyConflict = tkvRec.keyVector.any { kv ->
                        val expected = constrainedKeyMap[kv.keyId]
                        expected != null && expected != kv.valueId
                    }
                    if (hasKeyConflict) continue

                    if (tkvRec.rowSlotKey !in editsByRowSlot) {
                        syncedMtluRows += tkvRec.rowSlotKey
                    }
                    editsByRowSlot[tkvRec.rowSlotKey] = AcdbRowScopedEdit.fromAudioReach(tkvRec, patch.newPayload)
                }
            }
        }
        return editsByRowSlot.values.toList() to syncedMtluRows.size
    }

    fun rebuildAudioReachParameters(
        db: AudioReachDatabase,
        patches: List<AcdbAudioReachParamPatch>,
        skipIdenticalPayloads: Boolean = true,
    ): AcdbRebuildResult {
        val (rowEdits, syncedMtluCount) = resolveAudioReachRowScopedEdits(db, patches)
        return rebuildAudioReachRowScoped(
            db = db,
            edits = rowEdits,
            skipIdenticalPayloads = skipIdenticalPayloads,
            synchronizedMtluDotCount = syncedMtluCount,
        )
    }

    fun resolveLegacyRowScopedEdits(
        db: LegacyQcmsnddbDatabase,
        patches: List<AcdbLegacyParamPatch>,
    ): List<AcdbRowScopedEdit> {
        if (patches.isEmpty()) return emptyList()
        val editsByRowSlot = LinkedHashMap<Pair<Int, Int>, AcdbRowScopedEdit>()
        for (patch in patches) {
            for (rec in db.parameters) {
                if (rec.moduleId != patch.moduleId) continue
                if (rec.paramId != patch.paramId) continue
                if (patch.tableFilter != null && rec.table != patch.tableFilter) continue
                if (patch.deviceIdFilter != null && rec.deviceId != patch.deviceIdFilter) continue
                if (patch.secondaryDeviceIdFilter != null && rec.secondaryDeviceId != patch.secondaryDeviceIdFilter) continue
                if (patch.sampleRateFilterHz != null && rec.sampleRateHz != patch.sampleRateFilterHz) continue
                if (patch.appTypeFilter != null && rec.appType != patch.appTypeFilter) continue
                if (patch.volumeStepFilter != null && rec.volumeStepIndex != patch.volumeStepFilter) continue
                editsByRowSlot[rec.rowSlotKey] = AcdbRowScopedEdit.fromLegacy(rec, patch.newPayload)
            }
        }
        return editsByRowSlot.values.toList()
    }

    fun resolveLegacyParameterEdits(
        db: LegacyQcmsnddbDatabase,
        patches: List<AcdbLegacyParamPatch>,
    ): List<AcdbRawDotEdit> {
        if (patches.isEmpty()) return emptyList()
        val editsByCdot = LinkedHashMap<Int, ByteArray>()
        for (patch in patches) {
            for (rec in db.parameters) {
                if (rec.moduleId != patch.moduleId) continue
                if (rec.paramId != patch.paramId) continue
                if (patch.tableFilter != null && rec.table != patch.tableFilter) continue
                if (patch.deviceIdFilter != null && rec.deviceId != patch.deviceIdFilter) continue
                if (patch.secondaryDeviceIdFilter != null && rec.secondaryDeviceId != patch.secondaryDeviceIdFilter) continue
                if (patch.sampleRateFilterHz != null && rec.sampleRateHz != patch.sampleRateFilterHz) continue
                if (patch.appTypeFilter != null && rec.appType != patch.appTypeFilter) continue
                if (patch.volumeStepFilter != null && rec.volumeStepIndex != patch.volumeStepFilter) continue
                editsByCdot[rec.cdotFileOffset] = patch.newPayload
            }
        }
        return editsByCdot.entries.map { (off, payload) ->
            AcdbRawDotEdit(dotFileOffset = off, newPayload = payload)
        }
    }

    fun rebuildLegacyParameters(
        db: LegacyQcmsnddbDatabase,
        patches: List<AcdbLegacyParamPatch>,
        skipIdenticalPayloads: Boolean = true,
    ): AcdbRebuildResult {
        val rowEdits = resolveLegacyRowScopedEdits(db, patches)
        return rebuildLegacyRowScoped(
            db = db,
            edits = rowEdits,
            skipIdenticalPayloads = skipIdenticalPayloads,
        )
    }

    fun rebuildAudioReachRowScoped(
        db: AudioReachDatabase,
        edits: List<AcdbRowScopedEdit>,
        skipIdenticalPayloads: Boolean = true,
        synchronizedMtluDotCount: Int = 0,
    ): AcdbRebuildResult {
        val originalBytes = db.rawBytes
        require(AudioReachAcdbParser.isAudioReachMagic(originalBytes)) { "Missing AudioReach ACDB magic header" }
        val declaredLength = originalBytes.readI32LE(8)
        val containerEnd = if (declaredLength > 0) {
            AUDIOREACH_FILE_HEADER_SIZE.toLong() + declaredLength.toLong()
        } else {
            originalBytes.size.toLong()
        }
        require(
            declaredLength >= 0 && containerEnd <= originalBytes.size.toLong() && containerEnd >= AUDIOREACH_FILE_HEADER_SIZE.toLong(),
        ) {
            "Invalid AudioReach declared length $declaredLength for file size ${originalBytes.size}"
        }
        val chunks = scanAudioReachChunks(originalBytes, containerEnd.toInt())
        val poolIdx = chunks.indexOfFirst { it.tag == "POOL" }
        require(poolIdx >= 0) { "Missing required AudioReach POOL chunk" }
        val pool = chunks[poolIdx]

        if (edits.isEmpty()) {
            return rebuildAudioReach(originalBytes, emptyList(), skipIdenticalPayloads, 0)
        }

        val deduped = LinkedHashMap<Pair<Int, Int>, AcdbRowScopedEdit>(edits.size)
        for (edit in edits) {
            validateAudioReachDotOffset(originalBytes, chunks, pool, edit.directDotFileOffset)
            deduped[edit.rowSlotKey] = edit
        }

        val effective = ArrayList<AcdbRowScopedEdit>(deduped.size)
        var noopCount = 0
        for (edit in deduped.values) {
            if (skipIdenticalPayloads &&
                isExistingPoolPayloadIdentical(originalBytes, pool, edit.directDotFileOffset, edit.newPayload)
            ) {
                noopCount++
            } else {
                effective += edit
            }
        }
        if (effective.isEmpty()) {
            return AcdbRebuildResult(
                bytes = originalBytes.copyOf(),
                stats = AcdbRebuildStats(
                    generation = AcdbGeneration.AUDIO_REACH,
                    originalSizeBytes = originalBytes.size,
                    rebuiltSizeBytes = originalBytes.size,
                    requestedEditCount = edits.size,
                    appliedDotUpdateCount = 0,
                    noopIdenticalEditCount = noopCount,
                    appendedUniqueBlobs = 0,
                    appendedPoolBytes = 0,
                    synchronizedMtluDotCount = 0,
                ),
            )
        }

        val allRefLuts = HashMap<Pair<String, Int>, LinkedHashSet<Int>>()
        for (rec in db.parameters) {
            if (rec.lutPointerFileOffset >= 0 && rec.dotChunkTag.isNotEmpty() && rec.dotBlockRelOffset >= 0) {
                allRefLuts.getOrPut(rec.dotChunkTag to rec.dotBlockRelOffset) { LinkedHashSet() }
                    .add(rec.lutPointerFileOffset)
            }
        }

        return assembleTwoLevelCowContainer(
            generation = AcdbGeneration.AUDIO_REACH,
            originalBytes = originalBytes,
            preambleSize = AUDIOREACH_FILE_HEADER_SIZE,
            chunkHeaderSize = AUDIOREACH_CHUNK_HEADER_SIZE,
            chunks = chunks,
            poolChunkIdx = poolIdx,
            requestedCount = edits.size,
            noopCount = noopCount,
            effectiveEdits = effective,
            allRefLutsByBlock = allRefLuts,
            synchronizedMtluDotCount = synchronizedMtluDotCount,
        ) { outBytes, totalAddedBytes ->
            if (declaredLength > 0) {
                outBytes.writeI32LE(8, declaredLength + totalAddedBytes)
            }
        }
    }

    fun rebuildLegacyRowScoped(
        db: LegacyQcmsnddbDatabase,
        edits: List<AcdbRowScopedEdit>,
        skipIdenticalPayloads: Boolean = true,
    ): AcdbRebuildResult {
        val originalBytes = db.rawBytes
        require(LegacyQcmsnddbParser.isLegacyQcmsnddbMagic(originalBytes)) { "Missing Legacy QCMSNDDB magic header" }
        val oldDataLen1 = originalBytes.readI32LE(24)
        val oldDataLen2 = originalBytes.readI32LE(28)
        require(oldDataLen1 > 0 && oldDataLen2 > 0) {
            "Invalid Legacy QCMSNDDB preamble lengths ($oldDataLen1, $oldDataLen2)"
        }
        val chunks = scanLegacyChunks(originalBytes)
        val poolIdx = chunks.indexOfFirst { it.tag.trimEnd() == "DATAPOOL" }
        require(poolIdx >= 0) { "Missing required Legacy QCMSNDDB DATAPOOL chunk" }
        val dataPool = chunks[poolIdx]

        if (edits.isEmpty()) {
            return rebuildLegacyQcmsnddb(originalBytes, emptyList(), skipIdenticalPayloads)
        }

        val deduped = LinkedHashMap<Pair<Int, Int>, AcdbRowScopedEdit>(edits.size)
        for (edit in edits) {
            validateLegacyCdotOffset(originalBytes, chunks, dataPool, edit.directDotFileOffset)
            deduped[edit.rowSlotKey] = edit
        }

        val effective = ArrayList<AcdbRowScopedEdit>(deduped.size)
        var noopCount = 0
        for (edit in deduped.values) {
            if (skipIdenticalPayloads &&
                isExistingPoolPayloadIdentical(originalBytes, dataPool, edit.directDotFileOffset, edit.newPayload)
            ) {
                noopCount++
            } else {
                effective += edit
            }
        }
        if (effective.isEmpty()) {
            return AcdbRebuildResult(
                bytes = originalBytes.copyOf(),
                stats = AcdbRebuildStats(
                    generation = AcdbGeneration.LEGACY_QCMSNDDB,
                    originalSizeBytes = originalBytes.size,
                    rebuiltSizeBytes = originalBytes.size,
                    requestedEditCount = edits.size,
                    appliedDotUpdateCount = 0,
                    noopIdenticalEditCount = noopCount,
                    appendedUniqueBlobs = 0,
                    appendedPoolBytes = 0,
                ),
            )
        }

        val allRefLuts = HashMap<Pair<String, Int>, LinkedHashSet<Int>>()
        val chunksByTrimmed = chunks.associateBy { it.tag.trimEnd() }
        for (table in LegacyCalTable.entries) {
            val lut = chunksByTrimmed[table.lutTag.trimEnd()] ?: continue
            val cdotTag = table.cdotTag.trimEnd()
            if (lut.payloadSize <= 4) continue
            val entryCount = originalBytes.readI32LE(lut.payloadOffset)
            if (entryCount <= 0) continue
            val rem = lut.payloadSize - 4
            if (rem % entryCount != 0) continue
            val stride = rem / entryCount
            if (stride < 12 || stride % 4 != 0) continue
            for (r in 0 until entryCount) {
                val ptrOff = lut.payloadOffset + 4 + r * stride + (stride - 4)
                if (ptrOff + 4 <= lut.endOffset) {
                    val blkOff = originalBytes.readI32LE(ptrOff)
                    allRefLuts.getOrPut(cdotTag to blkOff) { LinkedHashSet() }.add(ptrOff)
                }
            }
        }
        for (rec in db.parameters) {
            if (rec.lutPointerFileOffset >= 0 && rec.cdotBlockRelOffset >= 0) {
                allRefLuts.getOrPut(rec.table.cdotTag.trimEnd() to rec.cdotBlockRelOffset) { LinkedHashSet() }
                    .add(rec.lutPointerFileOffset)
            }
        }

        return assembleTwoLevelCowContainer(
            generation = AcdbGeneration.LEGACY_QCMSNDDB,
            originalBytes = originalBytes,
            preambleSize = LEGACY_FILE_PREAMBLE_SIZE,
            chunkHeaderSize = LEGACY_CHUNK_HEADER_SIZE,
            chunks = chunks,
            poolChunkIdx = poolIdx,
            requestedCount = edits.size,
            noopCount = noopCount,
            effectiveEdits = effective,
            allRefLutsByBlock = allRefLuts,
            synchronizedMtluDotCount = 0,
        ) { outBytes, totalAddedBytes ->
            outBytes.writeI32LE(24, oldDataLen1 + totalAddedBytes)
            outBytes.writeI32LE(28, oldDataLen2 + totalAddedBytes)
        }
    }

    private fun assembleTwoLevelCowContainer(
        generation: AcdbGeneration,
        originalBytes: ByteArray,
        preambleSize: Int,
        chunkHeaderSize: Int,
        chunks: List<AcdbChunkSlice>,
        poolChunkIdx: Int,
        requestedCount: Int,
        noopCount: Int,
        effectiveEdits: List<AcdbRowScopedEdit>,
        allRefLutsByBlock: Map<Pair<String, Int>, Set<Int>>,
        synchronizedMtluDotCount: Int,
        patchPreambleLengths: (ByteArray, Int) -> Unit,
    ): AcdbRebuildResult {
        val pool = chunks[poolChunkIdx]
        val uniqueBlobRelOffsets = LinkedHashMap<PayloadKey, Int>()
        var poolCursor = align4(pool.payloadSize)
        val assignedRelOffByEdit = IntArray(effectiveEdits.size)

        for ((idx, edit) in effectiveEdits.withIndex()) {
            val key = PayloadKey(edit.newPayload)
            val assignedRelOff = uniqueBlobRelOffsets.getOrPut(key) {
                val rel = poolCursor
                val entryBytes = align4(4 + edit.newPayload.size)
                require(rel.toLong() + entryBytes.toLong() <= Int.MAX_VALUE.toLong()) { "ACDB POOL size overflow" }
                poolCursor = rel + entryBytes
                rel
            }
            assignedRelOffByEdit[idx] = assignedRelOff
        }

        val appendedPoolBytes = poolCursor - pool.payloadSize
        val workingChunkPayloads = HashMap<Int, ByteArray>()
        val chunkAppendedTails = HashMap<Int, ByteArrayOutputStream>()

        fun findChunkIdx(fileOff: Int): Int {
            val idx = chunks.indexOfFirst { c -> fileOff >= c.payloadOffset && fileOff + 4 <= c.endOffset }
            require(idx >= 0) { "Pointer offset 0x${fileOff.toString(16)} outside all ACDB chunks" }
            return idx
        }

        fun patchWordInChunk(chunkIdx: Int, relOffsetInPayload: Int, value: Int) {
            val c = chunks[chunkIdx]
            val buf = workingChunkPayloads.getOrPut(chunkIdx) {
                originalBytes.copyOfRange(c.payloadOffset, c.endOffset)
            }
            buf.writeI32LE(relOffsetInPayload, value)
        }

        // Build appended POOL / DATAPOOL tail bytes
        val poolTail = ByteArrayOutputStream(appendedPoolBytes)
        val preAlignPad = align4(pool.payloadSize) - pool.payloadSize
        repeat(preAlignPad) { poolTail.write(0) }
        val le4 = ByteArray(4)
        for ((key, _) in uniqueBlobRelOffsets) {
            le4.writeI32LE(0, key.bytes.size)
            poolTail.write(le4)
            if (key.bytes.isNotEmpty()) poolTail.write(key.bytes)
            val postPad = align4(4 + key.bytes.size) - (4 + key.bytes.size)
            repeat(postPad) { poolTail.write(0) }
        }
        check(poolTail.size() == appendedPoolBytes) {
            "Internal POOL tail alignment mismatch (${poolTail.size()} != $appendedPoolBytes)"
        }
        chunkAppendedTails[poolChunkIdx] = poolTail

        // 1. Direct inline edits (e.g. AudioReach VCCD voice where lutPointerFileOffset < 0)
        var appliedUpdateCount = 0
        for ((idx, edit) in effectiveEdits.withIndex()) {
            if (edit.lutPointerFileOffset < 0) {
                val cIdx = findChunkIdx(edit.directDotFileOffset)
                patchWordInChunk(cIdx, edit.directDotFileOffset - chunks[cIdx].payloadOffset, assignedRelOffByEdit[idx])
                appliedUpdateCount++
            }
        }

        // 2. Indirect LUT -> DOT -> POOL edits with automatic shared DOT block unsharing
        val indirectGroups = LinkedHashMap<Pair<String, Int>, MutableList<Pair<AcdbRowScopedEdit, Int>>>()
        for ((idx, edit) in effectiveEdits.withIndex()) {
            if (edit.lutPointerFileOffset >= 0) {
                indirectGroups.getOrPut(edit.dotChunkTag.trimEnd() to edit.dotBlockRelOffset) { ArrayList() }
                    .add(edit to assignedRelOffByEdit[idx])
            }
        }

        var unsharedDotBlocks = 0
        for ((blockKey, editPairs) in indirectGroups) {
            val (dotTagTrimmed, blockRelOff) = blockKey
            val dotChunkIdx = chunks.indexOfFirst { it.tag.trimEnd() == dotTagTrimmed }
            require(dotChunkIdx >= 0) { "Missing DOT chunk '$dotTagTrimmed'" }
            val dotChunk = chunks[dotChunkIdx]
            val blockAbsPos = dotChunk.payloadOffset + blockRelOff
            require(blockRelOff >= 0 && blockAbsPos + 4 <= dotChunk.endOffset) {
                "Invalid DOT block offset $blockRelOff in '$dotTagTrimmed'"
            }
            val nDot = originalBytes.readI32LE(blockAbsPos)
            require(nDot > 0 && blockAbsPos + 4L + nDot.toLong() * 4L <= dotChunk.endOffset.toLong()) {
                "Invalid DOT slot count $nDot at $blockRelOff in '$dotTagTrimmed'"
            }
            val origVec = List(nDot) { s -> originalBytes.readI32LE(blockAbsPos + 4 + s * 4) }

            val allLuts = LinkedHashSet<Int>()
            allRefLutsByBlock[blockKey]?.let { allLuts.addAll(it) }
            for ((ed, _) in editPairs) allLuts.add(ed.lutPointerFileOffset)

            val slotOverridesByLut = LinkedHashMap<Int, MutableMap<Int, Int>>()
            for ((ed, newPoolRel) in editPairs) {
                require(ed.slotIndexInBlock in 0 until nDot) {
                    "Slot index ${ed.slotIndexInBlock} out of bounds for nDot=$nDot"
                }
                slotOverridesByLut.getOrPut(ed.lutPointerFileOffset) { LinkedHashMap() }[ed.slotIndexInBlock] = newPoolRel
            }

            val lutsByDesiredVec = LinkedHashMap<List<Int>, MutableList<Int>>()
            for (lutOff in allLuts) {
                val overrides = slotOverridesByLut[lutOff]
                val desired = if (overrides == null) {
                    origVec
                } else {
                    List(nDot) { s -> overrides[s] ?: origVec[s] }
                }
                lutsByDesiredVec.getOrPut(desired) { ArrayList() }.add(lutOff)
            }

            if (lutsByDesiredVec.size == 1) {
                // Every LUT row referencing this DOT block wants the exact same vector -> zero-overhead in-place update!
                val targetVec = lutsByDesiredVec.keys.single()
                for (s in 0 until nDot) {
                    if (targetVec[s] != origVec[s]) {
                        patchWordInChunk(dotChunkIdx, blockRelOff + 4 + s * 4, targetVec[s])
                        appliedUpdateCount++
                    }
                }
            } else {
                // Shared DOT block with divergent rows -> keep origVec untouched for unpatched rows,
                // and append new unshared DOT block(s) for modified row group(s)!
                val dotTail = chunkAppendedTails.getOrPut(dotChunkIdx) { ByteArrayOutputStream() }
                for ((vec, lutList) in lutsByDesiredVec) {
                    if (vec == origVec) continue
                    val newBlockRelOff = dotChunk.payloadSize + dotTail.size()
                    val dotBuf = ByteArray(4 + nDot * 4)
                    dotBuf.writeI32LE(0, nDot)
                    for ((idxWord, v) in vec.withIndex()) dotBuf.writeI32LE(4 + idxWord * 4, v)
                    dotTail.write(dotBuf)
                    unsharedDotBlocks++

                    for (lutFileOff in lutList) {
                        val lutChunkIdx = findChunkIdx(lutFileOff)
                        patchWordInChunk(lutChunkIdx, lutFileOff - chunks[lutChunkIdx].payloadOffset, newBlockRelOff)
                    }
                    appliedUpdateCount += vec.indices.count { s -> vec[s] != origVec[s] } * lutList.size
                }
            }
        }

        val totalAddedBytes = chunkAppendedTails.values.sumOf { it.size() }
        val lastChunkEnd = chunks.lastOrNull()?.endOffset ?: preambleSize
        val trailingFileBytes = (originalBytes.size - lastChunkEnd).coerceAtLeast(0)
        val newTotalSizeLong = originalBytes.size.toLong() + totalAddedBytes.toLong()
        require(newTotalSizeLong <= Int.MAX_VALUE.toLong()) { "Rebuilt ACDB file exceeds 2 GiB" }

        val outStream = ByteArrayOutputStream(newTotalSizeLong.toInt())
        outStream.write(originalBytes, 0, preambleSize)
        val sizeFieldRelInHeader = chunkHeaderSize - 4
        for ((cIdx, c) in chunks.withIndex()) {
            val tailBytes = chunkAppendedTails[cIdx]?.toByteArray()
            val addedForChunk = tailBytes?.size ?: 0
            val hdr = originalBytes.copyOfRange(c.headerOffset, c.payloadOffset)
            hdr.writeI32LE(sizeFieldRelInHeader, c.payloadSize + addedForChunk)
            outStream.write(hdr)

            val modPayload = workingChunkPayloads[cIdx]
            if (modPayload != null) {
                outStream.write(modPayload)
            } else {
                outStream.write(originalBytes, c.payloadOffset, c.payloadSize)
            }
            if (tailBytes != null && tailBytes.isNotEmpty()) {
                outStream.write(tailBytes)
            }
        }
        if (trailingFileBytes > 0) {
            outStream.write(originalBytes, lastChunkEnd, trailingFileBytes)
        }

        val outBytes = outStream.toByteArray()
        patchPreambleLengths(outBytes, totalAddedBytes)

        return AcdbRebuildResult(
            bytes = outBytes,
            stats = AcdbRebuildStats(
                generation = generation,
                originalSizeBytes = originalBytes.size,
                rebuiltSizeBytes = outBytes.size,
                requestedEditCount = requestedCount,
                appliedDotUpdateCount = appliedUpdateCount,
                noopIdenticalEditCount = noopCount,
                appendedUniqueBlobs = uniqueBlobRelOffsets.size,
                appendedPoolBytes = appendedPoolBytes,
                synchronizedMtluDotCount = synchronizedMtluDotCount,
                unsharedDotBlockCount = unsharedDotBlocks,
            ),
        )
    }

    private fun rebuildAudioReach(
        originalBytes: ByteArray,
        edits: List<AcdbRawDotEdit>,
        skipIdenticalPayloads: Boolean,
        synchronizedMtluDotCount: Int,
    ): AcdbRebuildResult {
        require(AudioReachAcdbParser.isAudioReachMagic(originalBytes)) {
            "Missing AudioReach ACDB magic header"
        }
        val declaredLength = originalBytes.readI32LE(8)
        val containerEnd = if (declaredLength > 0) {
            AUDIOREACH_FILE_HEADER_SIZE.toLong() + declaredLength.toLong()
        } else {
            originalBytes.size.toLong()
        }
        require(
            declaredLength >= 0 && containerEnd <= originalBytes.size.toLong() && containerEnd >= AUDIOREACH_FILE_HEADER_SIZE.toLong(),
        ) {
            "Invalid AudioReach declared length $declaredLength for file size ${originalBytes.size}"
        }

        val chunks = scanAudioReachChunks(originalBytes, containerEnd.toInt())
        val byTag = chunks.associateBy { it.tag }
        require("HEAD" in byTag) { "Missing required AudioReach HEAD chunk" }
        val pool = byTag["POOL"] ?: throw IllegalArgumentException("Missing required AudioReach POOL chunk")

        if (edits.isEmpty()) {
            return AcdbRebuildResult(
                bytes = originalBytes.copyOf(),
                stats = AcdbRebuildStats(
                    generation = AcdbGeneration.AUDIO_REACH,
                    originalSizeBytes = originalBytes.size,
                    rebuiltSizeBytes = originalBytes.size,
                    requestedEditCount = 0,
                    appliedDotUpdateCount = 0,
                    noopIdenticalEditCount = 0,
                    appendedUniqueBlobs = 0,
                    appendedPoolBytes = 0,
                    synchronizedMtluDotCount = 0,
                ),
            )
        }

        // Last-write-wins per exact dotFileOffset slot.
        val dedupedByDot = LinkedHashMap<Int, ByteArray>(edits.size)
        for (edit in edits) {
            validateAudioReachDotOffset(originalBytes, chunks, pool, edit.dotFileOffset)
            dedupedByDot[edit.dotFileOffset] = edit.newPayload
        }

        val effectiveEdits = LinkedHashMap<Int, ByteArray>(dedupedByDot.size)
        var noopCount = 0
        for ((dotOff, newPayload) in dedupedByDot) {
            if (skipIdenticalPayloads && isExistingPoolPayloadIdentical(originalBytes, pool, dotOff, newPayload)) {
                noopCount++
            } else {
                effectiveEdits[dotOff] = newPayload
            }
        }

        if (effectiveEdits.isEmpty()) {
            return AcdbRebuildResult(
                bytes = originalBytes.copyOf(),
                stats = AcdbRebuildStats(
                    generation = AcdbGeneration.AUDIO_REACH,
                    originalSizeBytes = originalBytes.size,
                    rebuiltSizeBytes = originalBytes.size,
                    requestedEditCount = edits.size,
                    appliedDotUpdateCount = 0,
                    noopIdenticalEditCount = noopCount,
                    appendedUniqueBlobs = 0,
                    appendedPoolBytes = 0,
                    synchronizedMtluDotCount = 0,
                ),
            )
        }

        val uniqueBlobRelOffsets = LinkedHashMap<PayloadKey, Int>()
        var poolCursor = align4(pool.payloadSize)
        val dotNewRelOffsets = LinkedHashMap<Int, Int>(effectiveEdits.size)

        for ((dotOff, payload) in effectiveEdits) {
            val key = PayloadKey(payload)
            val assignedRelOff = uniqueBlobRelOffsets.getOrPut(key) {
                val rel = poolCursor
                val entryBytes = align4(4 + payload.size)
                require(rel.toLong() + entryBytes.toLong() <= Int.MAX_VALUE.toLong()) {
                    "AudioReach POOL size overflow"
                }
                poolCursor = rel + entryBytes
                rel
            }
            dotNewRelOffsets[dotOff] = assignedRelOff
        }

        val appendedPoolBytes = poolCursor - pool.payloadSize
        val newTotalSizeLong = originalBytes.size.toLong() + appendedPoolBytes.toLong()
        require(newTotalSizeLong <= Int.MAX_VALUE.toLong()) { "Rebuilt AudioReach file exceeds 2 GiB" }
        val newTotalSize = newTotalSizeLong.toInt()

        val out = ByteArray(newTotalSize)
        // 1. Copy file header + pre-POOL chunks + POOL header + intact original POOL payload 1:1.
        System.arraycopy(originalBytes, 0, out, 0, pool.endOffset)

        // 2. Append deduplicated CoW blobs (u32 size + payload + 4B zero-padding) to tail of POOL.
        for ((key, relOff) in uniqueBlobRelOffsets) {
            val writePos = pool.payloadOffset + relOff
            out.writeI32LE(writePos, key.bytes.size)
            if (key.bytes.isNotEmpty()) {
                System.arraycopy(key.bytes, 0, out, writePos + 4, key.bytes.size)
            }
        }

        // 3. Update POOL chunk payloadSize and file header declaredDataLength.
        out.writeI32LE(pool.headerOffset + 4, pool.payloadSize + appendedPoolBytes)
        if (declaredLength > 0) {
            out.writeI32LE(8, declaredLength + appendedPoolBytes)
        }

        // 4. Copy post-POOL chunks (MODM..GALS, including VCCD, MTKL, GALS) shifted forward intact.
        val tailBytes = originalBytes.size - pool.endOffset
        if (tailBytes > 0) {
            System.arraycopy(originalBytes, pool.endOffset, out, pool.endOffset + appendedPoolBytes, tailBytes)
        }

        // 5. Patch targeted DOT/VCCD pointers (adjusting file offset when chunk lies after POOL).
        for ((origDotOff, newRelOff) in dotNewRelOffsets) {
            val outDotOff = if (origDotOff >= pool.endOffset) origDotOff + appendedPoolBytes else origDotOff
            out.writeI32LE(outDotOff, newRelOff)
        }

        return AcdbRebuildResult(
            bytes = out,
            stats = AcdbRebuildStats(
                generation = AcdbGeneration.AUDIO_REACH,
                originalSizeBytes = originalBytes.size,
                rebuiltSizeBytes = out.size,
                requestedEditCount = edits.size,
                appliedDotUpdateCount = dotNewRelOffsets.size,
                noopIdenticalEditCount = noopCount,
                appendedUniqueBlobs = uniqueBlobRelOffsets.size,
                appendedPoolBytes = appendedPoolBytes,
                synchronizedMtluDotCount = synchronizedMtluDotCount,
            ),
        )
    }

    private fun rebuildLegacyQcmsnddb(
        originalBytes: ByteArray,
        edits: List<AcdbRawDotEdit>,
        skipIdenticalPayloads: Boolean,
    ): AcdbRebuildResult {
        require(LegacyQcmsnddbParser.isLegacyQcmsnddbMagic(originalBytes)) {
            "Missing Legacy QCMSNDDB magic header"
        }
        val oldDataLen1 = originalBytes.readI32LE(24)
        val oldDataLen2 = originalBytes.readI32LE(28)
        require(oldDataLen1 > 0 && oldDataLen2 > 0) {
            "Invalid Legacy QCMSNDDB preamble lengths ($oldDataLen1, $oldDataLen2)"
        }

        val chunks = scanLegacyChunks(originalBytes)
        val dataPool = chunks.firstOrNull { it.tag.trimEnd() == "DATAPOOL" }
            ?: throw IllegalArgumentException("Missing required Legacy QCMSNDDB DATAPOOL chunk")

        if (edits.isEmpty()) {
            return AcdbRebuildResult(
                bytes = originalBytes.copyOf(),
                stats = AcdbRebuildStats(
                    generation = AcdbGeneration.LEGACY_QCMSNDDB,
                    originalSizeBytes = originalBytes.size,
                    rebuiltSizeBytes = originalBytes.size,
                    requestedEditCount = 0,
                    appliedDotUpdateCount = 0,
                    noopIdenticalEditCount = 0,
                    appendedUniqueBlobs = 0,
                    appendedPoolBytes = 0,
                ),
            )
        }

        val dedupedByCdot = LinkedHashMap<Int, ByteArray>(edits.size)
        for (edit in edits) {
            validateLegacyCdotOffset(originalBytes, chunks, dataPool, edit.dotFileOffset)
            dedupedByCdot[edit.dotFileOffset] = edit.newPayload
        }

        val effectiveEdits = LinkedHashMap<Int, ByteArray>(dedupedByCdot.size)
        var noopCount = 0
        for ((cdotOff, newPayload) in dedupedByCdot) {
            if (skipIdenticalPayloads && isExistingPoolPayloadIdentical(originalBytes, dataPool, cdotOff, newPayload)) {
                noopCount++
            } else {
                effectiveEdits[cdotOff] = newPayload
            }
        }

        if (effectiveEdits.isEmpty()) {
            return AcdbRebuildResult(
                bytes = originalBytes.copyOf(),
                stats = AcdbRebuildStats(
                    generation = AcdbGeneration.LEGACY_QCMSNDDB,
                    originalSizeBytes = originalBytes.size,
                    rebuiltSizeBytes = originalBytes.size,
                    requestedEditCount = edits.size,
                    appliedDotUpdateCount = 0,
                    noopIdenticalEditCount = noopCount,
                    appendedUniqueBlobs = 0,
                    appendedPoolBytes = 0,
                ),
            )
        }

        val uniqueBlobRelOffsets = LinkedHashMap<PayloadKey, Int>()
        var poolCursor = align4(dataPool.payloadSize)
        val cdotNewRelOffsets = LinkedHashMap<Int, Int>(effectiveEdits.size)

        for ((cdotOff, payload) in effectiveEdits) {
            val key = PayloadKey(payload)
            val assignedRelOff = uniqueBlobRelOffsets.getOrPut(key) {
                val rel = poolCursor
                val entryBytes = align4(4 + payload.size)
                require(rel.toLong() + entryBytes.toLong() <= Int.MAX_VALUE.toLong()) {
                    "Legacy DATAPOOL size overflow"
                }
                poolCursor = rel + entryBytes
                rel
            }
            cdotNewRelOffsets[cdotOff] = assignedRelOff
        }

        val appendedPoolBytes = poolCursor - dataPool.payloadSize
        val newTotalSizeLong = originalBytes.size.toLong() + appendedPoolBytes.toLong()
        require(newTotalSizeLong <= Int.MAX_VALUE.toLong()) { "Rebuilt QCMSNDDB file exceeds 2 GiB" }
        val newTotalSize = newTotalSizeLong.toInt()

        val out = ByteArray(newTotalSize)
        // 1. Copy 32B preamble + pre-DATAPOOL chunks + DATAPOOL header + intact original DATAPOOL payload 1:1.
        System.arraycopy(originalBytes, 0, out, 0, dataPool.endOffset)

        // 2. Append deduplicated CoW blobs (u32 size + payload + 4B zero-padding) to tail of DATAPOOL.
        for ((key, relOff) in uniqueBlobRelOffsets) {
            val writePos = dataPool.payloadOffset + relOff
            out.writeI32LE(writePos, key.bytes.size)
            if (key.bytes.isNotEmpty()) {
                System.arraycopy(key.bytes, 0, out, writePos + 4, key.bytes.size)
            }
        }

        // 3. Update DATAPOOL chunk payloadSize (offset +8 after 8B ASCII tag) and preamble lengths (+24, +28).
        out.writeI32LE(dataPool.headerOffset + 8, dataPool.payloadSize + appendedPoolBytes)
        out.writeI32LE(24, oldDataLen1 + appendedPoolBytes)
        out.writeI32LE(28, oldDataLen2 + appendedPoolBytes)

        // 4. Copy post-DATAPOOL chunks (e.g. ACSWVER2) shifted forward intact.
        val tailBytes = originalBytes.size - dataPool.endOffset
        if (tailBytes > 0) {
            System.arraycopy(originalBytes, dataPool.endOffset, out, dataPool.endOffset + appendedPoolBytes, tailBytes)
        }

        // 5. Patch targeted *CDOT pointers.
        for ((origCdotOff, newRelOff) in cdotNewRelOffsets) {
            val outCdotOff = if (origCdotOff >= dataPool.endOffset) origCdotOff + appendedPoolBytes else origCdotOff
            out.writeI32LE(outCdotOff, newRelOff)
        }

        return AcdbRebuildResult(
            bytes = out,
            stats = AcdbRebuildStats(
                generation = AcdbGeneration.LEGACY_QCMSNDDB,
                originalSizeBytes = originalBytes.size,
                rebuiltSizeBytes = out.size,
                requestedEditCount = edits.size,
                appliedDotUpdateCount = cdotNewRelOffsets.size,
                noopIdenticalEditCount = noopCount,
                appendedUniqueBlobs = uniqueBlobRelOffsets.size,
                appendedPoolBytes = appendedPoolBytes,
            ),
        )
    }

    private fun scanAudioReachChunks(bytes: ByteArray, containerEnd: Int): List<AcdbChunkSlice> {
        val chunks = ArrayList<AcdbChunkSlice>(36)
        var offset = AUDIOREACH_FILE_HEADER_SIZE
        while (offset < containerEnd) {
            require(offset + AUDIOREACH_CHUNK_HEADER_SIZE <= containerEnd) {
                "Truncated AudioReach chunk header at 0x${offset.toString(16)}"
            }
            for (i in 0 until 4) {
                val b = bytes[offset + i].toInt() and 0xFF
                require(b in 32..126) { "Invalid non-ASCII AudioReach chunk tag byte at 0x${offset.toString(16)}" }
            }
            val tag = String(bytes, offset, 4, Charsets.US_ASCII)
            val sz = bytes.readI32LE(offset + 4)
            val payloadOff = offset + AUDIOREACH_CHUNK_HEADER_SIZE
            require(sz >= 0 && payloadOff.toLong() + sz.toLong() <= containerEnd.toLong()) {
                "AudioReach chunk '$tag' at 0x${offset.toString(16)} overflows container (size=$sz)"
            }
            chunks += AcdbChunkSlice(tag = tag, headerOffset = offset, payloadOffset = payloadOff, payloadSize = sz)
            offset = payloadOff + sz
        }
        require(offset == containerEnd) {
            "AudioReach chunk stream ended at $offset instead of $containerEnd"
        }
        return chunks
    }

    private fun scanLegacyChunks(bytes: ByteArray): List<AcdbChunkSlice> {
        val chunks = ArrayList<AcdbChunkSlice>(64)
        var offset = LEGACY_FILE_PREAMBLE_SIZE
        while (offset < bytes.size) {
            if (offset + LEGACY_CHUNK_HEADER_SIZE > bytes.size) {
                val trailingAllZero = (offset until bytes.size).all { bytes[it] == 0.toByte() }
                require(trailingAllZero) { "Truncated Legacy QCMSNDDB chunk header at 0x${offset.toString(16)}" }
                break
            }
            val tagSlice = bytes.copyOfRange(offset, offset + 8)
            if (tagSlice.all { it == 0.toByte() }) break
            require(tagSlice.all { (it.toInt() and 0xFF) in 32..126 }) {
                "Invalid non-ASCII Legacy QCMSNDDB chunk tag at 0x${offset.toString(16)}"
            }
            val tag = String(tagSlice, Charsets.US_ASCII)
            val sz = bytes.readI32LE(offset + 8)
            val payloadOff = offset + LEGACY_CHUNK_HEADER_SIZE
            require(sz >= 0 && payloadOff.toLong() + sz.toLong() <= bytes.size.toLong()) {
                "Legacy chunk '$tag' at 0x${offset.toString(16)} overflows file (size=$sz, file=${bytes.size})"
            }
            chunks += AcdbChunkSlice(tag = tag, headerOffset = offset, payloadOffset = payloadOff, payloadSize = sz)
            offset = payloadOff + sz
        }
        return chunks
    }

    private fun validateAudioReachDotOffset(
        bytes: ByteArray,
        chunks: List<AcdbChunkSlice>,
        pool: AcdbChunkSlice,
        dotOff: Int,
    ) {
        val owningChunk = chunks.firstOrNull { c ->
            dotOff >= c.payloadOffset && dotOff + 4 <= c.endOffset
        } ?: throw IllegalArgumentException(
            "dotFileOffset 0x${dotOff.toString(16)} does not lie inside any AudioReach chunk payload",
        )
        require(owningChunk.tag in ALLOWED_AUDIOREACH_OFFSET_CHUNKS) {
            "dotFileOffset 0x${dotOff.toString(16)} lies inside non-pointer chunk '${owningChunk.tag}'"
        }
        val oldPoolOff = bytes.readI32LE(dotOff)
        val absPool = pool.payloadOffset.toLong() + oldPoolOff.toLong()
        require(oldPoolOff >= 0 && absPool + 4L <= pool.endOffset.toLong()) {
            "Existing POOL pointer $oldPoolOff at 0x${dotOff.toString(16)} is outside POOL (size=${pool.payloadSize})"
        }
        val oldBlobSize = bytes.readI32LE(absPool.toInt())
        require(oldBlobSize >= 0 && absPool + 4L + oldBlobSize.toLong() <= pool.endOffset.toLong()) {
            "Existing POOL entry at relOffset=$oldPoolOff has invalid size=$oldBlobSize"
        }
    }

    private fun validateLegacyCdotOffset(
        bytes: ByteArray,
        chunks: List<AcdbChunkSlice>,
        dataPool: AcdbChunkSlice,
        cdotOff: Int,
    ) {
        val owningChunk = chunks.firstOrNull { c ->
            cdotOff >= c.payloadOffset && cdotOff + 4 <= c.endOffset
        } ?: throw IllegalArgumentException(
            "cdotFileOffset 0x${cdotOff.toString(16)} does not lie inside any QCMSNDDB chunk payload",
        )
        require(owningChunk.tag.trimEnd().endsWith("CDOT")) {
            "cdotFileOffset 0x${cdotOff.toString(16)} lies inside non-CDOT chunk '${owningChunk.tag}'"
        }
        val oldDpOff = bytes.readI32LE(cdotOff)
        val absPool = dataPool.payloadOffset.toLong() + oldDpOff.toLong()
        require(oldDpOff >= 0 && absPool + 4L <= dataPool.endOffset.toLong()) {
            "Existing DATAPOOL pointer $oldDpOff at 0x${cdotOff.toString(16)} is outside DATAPOOL"
        }
        val oldBlobSize = bytes.readI32LE(absPool.toInt())
        require(oldBlobSize >= 0 && absPool + 4L + oldBlobSize.toLong() <= dataPool.endOffset.toLong()) {
            "Existing DATAPOOL entry at relOffset=$oldDpOff has invalid size=$oldBlobSize"
        }
    }

    private fun isExistingPoolPayloadIdentical(
        bytes: ByteArray,
        poolChunk: AcdbChunkSlice,
        dotOff: Int,
        newPayload: ByteArray,
    ): Boolean {
        val oldRelOff = bytes.readI32LE(dotOff)
        val abs = poolChunk.payloadOffset + oldRelOff
        if (oldRelOff < 0 || abs + 4 > poolChunk.endOffset) return false
        val oldSize = bytes.readI32LE(abs)
        if (oldSize != newPayload.size || abs + 4L + oldSize.toLong() > poolChunk.endOffset.toLong()) return false
        val start = abs + 4
        for (i in 0 until oldSize) {
            if (bytes[start + i] != newPayload[i]) return false
        }
        return true
    }

    private fun align4(size: Int): Int = (size + 3) and -4
}

internal fun ByteArray.writeI32LE(offset: Int, value: Int) {
    this[offset] = (value and 0xFF).toByte()
    this[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    this[offset + 2] = ((value ushr 16) and 0xFF).toByte()
    this[offset + 3] = ((value ushr 24) and 0xFF).toByte()
}

internal fun ByteArray.writeU32LE(offset: Int, value: UInt) = writeI32LE(offset, value.toInt())
