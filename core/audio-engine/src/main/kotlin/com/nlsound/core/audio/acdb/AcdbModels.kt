package com.nlsound.core.audio.acdb

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class AcdbGeneration {
    AUDIO_REACH,
    LEGACY_QCMSNDDB,
    UNKNOWN,
}

@Serializable
enum class AcdbTractCategory {
    SPEAKER,
    HEADPHONES,
    BLUETOOTH,
    USB,
    HDMI,
    HANDSET_VOICE,
    CAPTURE_MIC,
    SPEAKER_FEEDBACK_VI,
    ULTRASOUND,
    HAPTICS,
    GLOBAL_SYSTEM,
    OTHER,
}

@Serializable
data class AcdbChunkSlice(
    val tag: String,
    val headerOffset: Int,
    val payloadOffset: Int,
    val payloadSize: Int,
) {
    val endOffset: Int get() = payloadOffset + payloadSize
}

@Serializable
data class AcdbKeyVal(
    val keyId: UInt,
    val valueId: UInt,
) {
    fun formatHex(): String = "0x${keyId.toString(16)}=0x${valueId.toString(16)}"
}

// ============================================================================
// Tier 1: Qualcomm AudioReach / SPF / PAL ("ACDB" + CLIVers_1+)
// ============================================================================

@Serializable
data class AudioReachHeader(
    val fileMajor: UInt,
    val fileMinor: UInt,
    val swMajor: UInt,
    val swMinor: UInt,
    val reserved0: UInt,
    val reserved1: UInt,
    val timestampUnixSec: UInt,
    val cliVersion: String,
    val rawHeaderChunkSize: Int,
)

@Serializable
data class AudioReachGraphDef(
    val gkv: List<AcdbKeyVal>,
    val rawAlias: String,
    val displayAlias: String,
    val aliasFromGalsChunk: Boolean,
    val tractCategory: AcdbTractCategory,
    val subgraphIds: List<UInt>,
    val connections: Map<UInt, List<UInt>>,
    val sgListPoolOffset: Int,
    val dataPoolOffset: Int,
)

@Serializable
data class AudioReachModuleInstance(
    val moduleId: UInt,
    val instanceId: UInt,
    val moduleName: String,
    val isVendorCustom: Boolean,
)

@Serializable
data class AudioReachSubgraphInfo(
    val subgraphId: UInt,
    val procDomain: UInt,
    val propertyType: UInt,
    val modules: List<AudioReachModuleInstance>,
)

@Serializable
enum class AudioReachCalDomain {
    SUBGRAPH_NON_PERSIST,
    SUBGRAPH_CONNECTION,
    MODULE_TAG_TKV,
    VOICE_VCPM,
}

@Serializable
data class AudioReachParamRecord(
    val domain: AudioReachCalDomain,
    val subgraphId: UInt,
    val secondaryId: UInt = 0u,
    val keyVector: List<AcdbKeyVal> = emptyList(),
    val instanceId: UInt,
    val moduleId: UInt,
    val paramId: UInt,
    val dotFileOffset: Int,
    val poolOffset: Int,
    val payloadFileOffset: Int,
    val payloadSize: Int,
    val hwAccelPoolOffset: Int? = null,
    val lutPointerFileOffset: Int = -1,
    val dotChunkTag: String = "",
    val dotBlockRelOffset: Int = -1,
    val slotIndexInBlock: Int = 0,
) {
    val rowSlotKey: Pair<Int, Int>
        get() = if (lutPointerFileOffset >= 0) lutPointerFileOffset to slotIndexInBlock else -1 to dotFileOffset
    val sampleRateHz: Int?
        get() = keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_SAMPLING_RATE }?.valueId?.toInt()

    val bitWidth: Int?
        get() = keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_BIT_WIDTH }?.valueId?.toInt()

    val channels: Int?
        get() = keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_CHANNELS }?.valueId?.toInt()

    val volumeLevel: Int?
        get() = keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_VOLUME }?.valueId?.toInt()
}

class AudioReachDatabase(
    val sourcePath: String,
    val rawBytes: ByteArray,
    val declaredDataLength: Int,
    val header: AudioReachHeader,
    val chunks: List<AcdbChunkSlice>,
    val graphs: List<AudioReachGraphDef>,
    val subgraphs: Map<UInt, AudioReachSubgraphInfo>,
    val instanceToModuleId: Map<UInt, UInt>,
    val tagKeyDefinitions: Map<UInt, List<UInt>>,
    val parameters: List<AudioReachParamRecord>,
    val poolChunkPayloadOffset: Int,
    val poolChunkPayloadSize: Int,
    val poolRefCounts: Map<Int, Int>,
) {
    private val chunkMap: Map<String, AcdbChunkSlice> = chunks.associateBy { it.tag }

    val hasGalsChunk: Boolean get() = "GALS" in chunkMap

    fun chunk(tag: String): AcdbChunkSlice? = chunkMap[tag]

    fun readPayload(record: AudioReachParamRecord): ByteArray {
        val start = record.payloadFileOffset
        val end = start + record.payloadSize
        if (start < 0 || record.payloadSize < 0 || end > rawBytes.size) return ByteArray(0)
        return rawBytes.copyOfRange(start, end)
    }

    fun isPoolEntryShared(poolOffset: Int): Boolean = (poolRefCounts[poolOffset] ?: 0) > 1

    fun graphsForCategory(category: AcdbTractCategory): List<AudioReachGraphDef> =
        graphs.filter { it.tractCategory == category }

    fun parametersForSubgraph(
        subgraphId: UInt,
        domain: AudioReachCalDomain? = null,
    ): List<AudioReachParamRecord> =
        parameters.filter { it.subgraphId == subgraphId && (domain == null || it.domain == domain) }

    fun parametersForModule(moduleId: UInt): List<AudioReachParamRecord> =
        parameters.filter { it.moduleId == moduleId }
}

// ============================================================================
// Tier 2: Qualcomm Legacy AudioDB ("QCMSNDDB" + AVDB / GCDB)
// ============================================================================

@Serializable
enum class LegacyCalTable(
    val lutTag: String,
    val cdftTag: String,
    val cdotTag: String,
    val hasInstanceId: Boolean = false,
) {
    ACGI_COPP_GAIN_INDEP("ACGILUT0", "ACGICDFT", "ACGICDOT"),
    ACGD_COPP_GAIN_DEP("ACGDLUT0", "ACGDCDFT", "ACGDCDOT"),
    AVOL_VOLUME_STEP("AVOLLUT0", "AVOLCDFT", "AVOLCDOT"),
    AFEC_COMMON("AFECLUT0", "AFECCDFT", "AFECCDOT"),
    AFE_PAIR("AFE LUT0", "AFE CDFT", "AFE CDOT"),
    ASTM_GLOBAL("ASTMLUT0", "ASTMCDFT", "ASTMCDOT"),
    VST2_GLOBAL("VST2LUT0", "VST2CDFT", "VST2CDOT"),
    AGII_COPP_GAIN_INDEP_IID("AGIILUT0", "AGIICDFT", "AGIICDOT", hasInstanceId = true),
    AVII_COPP_GAIN_DEP_IID("AVIILUT0", "AVIICDFT", "AVIICDOT", hasInstanceId = true),
    AFEI_COMMON_IID("AFEILUT0", "AFEICDFT", "AFEICDOT", hasInstanceId = true),
    ASTI_GLOBAL_IID("ASTILUT0", "ASTICDFT", "ASTICDOT", hasInstanceId = true),
    VS2I_GLOBAL_IID("VS2ILUT0", "VS2ICDFT", "VS2ICDOT", hasInstanceId = true),
}

@Serializable
data class LegacyQcmsnddbMetadata(
    val dbType: String,
    val headerDataLength1: Int,
    val headerDataLength2: Int,
    val modifiedTimestamp: String,
    val swpName: String,
    val swpVersion: String,
    val oemInfo: String,
    val deviceCategory: String,
    val adspVersion: String,
    val codecName: String,
)

@Serializable
data class LegacyParamRecord(
    val table: LegacyCalTable,
    val deviceId: Int,
    val deviceName: String,
    val tractCategory: AcdbTractCategory,
    val secondaryDeviceId: Int? = null,
    val sampleRateHz: Int? = null,
    val appType: Int? = null,
    val appTypeName: String = "",
    val volumeStepIndex: Int? = null,
    val moduleId: UInt,
    val moduleName: String,
    val paramId: UInt,
    val paramName: String,
    val cdotFileOffset: Int,
    val dataPoolOffset: Int,
    val payloadFileOffset: Int,
    val payloadSize: Int,
    val lutPointerFileOffset: Int = -1,
    val cdotBlockRelOffset: Int = -1,
    val slotIndexInBlock: Int = 0,
    val instanceId: UInt = 0u,
) {
    val rowSlotKey: Pair<Int, Int>
        get() = if (lutPointerFileOffset >= 0) lutPointerFileOffset to slotIndexInBlock else -1 to cdotFileOffset
}

class LegacyQcmsnddbDatabase(
    val sourcePath: String,
    val rawBytes: ByteArray,
    val metadata: LegacyQcmsnddbMetadata,
    val chunks: List<AcdbChunkSlice>,
    val parameters: List<LegacyParamRecord>,
    val dataPoolPayloadOffset: Int,
    val dataPoolPayloadSize: Int,
    val dataPoolRefCounts: Map<Int, Int>,
) {
    private val chunkMap: Map<String, AcdbChunkSlice> = chunks.associateBy { it.tag.trimEnd() }

    fun chunk(tag: String): AcdbChunkSlice? = chunkMap[tag.trimEnd()]

    fun readPayload(record: LegacyParamRecord): ByteArray {
        val start = record.payloadFileOffset
        val end = start + record.payloadSize
        if (start < 0 || record.payloadSize < 0 || end > rawBytes.size) return ByteArray(0)
        return rawBytes.copyOfRange(start, end)
    }

    fun isDataPoolEntryShared(dataPoolOffset: Int): Boolean =
        (dataPoolRefCounts[dataPoolOffset] ?: 0) > 1
}

// ============================================================================
// Unified Facade & Inspection Summary
// ============================================================================

@Serializable
data class AcdbInspectionSummary(
    val sourcePath: String,
    val generation: AcdbGeneration,
    val fileSizeBytes: Int,
    val versionLabel: String,
    val chunkCount: Int,
    val graphOrDeviceCount: Int,
    val subgraphCount: Int,
    val totalParameterRecords: Int,
    val uniqueModuleCount: Int,
    val uniqueParamCount: Int,
    val hasEmbeddedGraphAliases: Boolean,
    val sharedPoolBlobCount: Int,
    val tractCounts: Map<AcdbTractCategory, Int>,
)

sealed interface ParsedAcdbContainer {
    val sourcePath: String
    val generation: AcdbGeneration
    fun summarize(): AcdbInspectionSummary

    data class AudioReach(val db: AudioReachDatabase) : ParsedAcdbContainer {
        override val sourcePath: String get() = db.sourcePath
        override val generation: AcdbGeneration get() = AcdbGeneration.AUDIO_REACH

        override fun summarize(): AcdbInspectionSummary {
            val tractCounts = db.graphs.groupingBy { it.tractCategory }.eachCount()
            val uniqueMids = (db.subgraphs.values.flatMap { sg -> sg.modules.map { it.moduleId } } +
                db.parameters.map { it.moduleId }).filter { it != 0u }.toSet().size
            val uniquePids = db.parameters.map { it.paramId }.toSet().size
            val sharedBlobs = db.poolRefCounts.count { it.value > 1 }
            return AcdbInspectionSummary(
                sourcePath = db.sourcePath,
                generation = AcdbGeneration.AUDIO_REACH,
                fileSizeBytes = db.rawBytes.size,
                versionLabel = "${db.header.cliVersion} (v${db.header.fileMajor}.${db.header.fileMinor})",
                chunkCount = db.chunks.size,
                graphOrDeviceCount = db.graphs.size,
                subgraphCount = db.subgraphs.size,
                totalParameterRecords = db.parameters.size,
                uniqueModuleCount = uniqueMids,
                uniqueParamCount = uniquePids,
                hasEmbeddedGraphAliases = db.hasGalsChunk && db.graphs.any { it.aliasFromGalsChunk },
                sharedPoolBlobCount = sharedBlobs,
                tractCounts = tractCounts,
            )
        }
    }

    data class LegacyQcmsnddb(val db: LegacyQcmsnddbDatabase) : ParsedAcdbContainer {
        override val sourcePath: String get() = db.sourcePath
        override val generation: AcdbGeneration get() = AcdbGeneration.LEGACY_QCMSNDDB

        override fun summarize(): AcdbInspectionSummary {
            val uniqueDevices = db.parameters.map { it.deviceId }.toSet()
            val tractCounts = db.parameters
                .distinctBy { it.deviceId }
                .groupingBy { it.tractCategory }
                .eachCount()
            val uniqueMids = db.parameters.map { it.moduleId }.toSet().size
            val uniquePids = db.parameters.map { it.paramId }.toSet().size
            val sharedBlobs = db.dataPoolRefCounts.count { it.value > 1 }
            val ver = listOf(db.metadata.dbType, db.metadata.swpName, "v${db.metadata.swpVersion}")
                .filter { it.isNotBlank() }
                .joinToString(" ")
            return AcdbInspectionSummary(
                sourcePath = db.sourcePath,
                generation = AcdbGeneration.LEGACY_QCMSNDDB,
                fileSizeBytes = db.rawBytes.size,
                versionLabel = ver,
                chunkCount = db.chunks.size,
                graphOrDeviceCount = uniqueDevices.size,
                subgraphCount = 0,
                totalParameterRecords = db.parameters.size,
                uniqueModuleCount = uniqueMids,
                uniqueParamCount = uniquePids,
                hasEmbeddedGraphAliases = db.metadata.deviceCategory.isNotBlank(),
                sharedPoolBlobCount = sharedBlobs,
                tractCounts = tractCounts,
            )
        }
    }
}

sealed interface AcdbParseResult {
    data class Success(val container: ParsedAcdbContainer) : AcdbParseResult
    data class ZeroedEmptyFile(val sourcePath: String) : AcdbParseResult
    data class UnsupportedFormat(val sourcePath: String, val reason: String) : AcdbParseResult
    data class CorruptedContainer(val sourcePath: String, val reason: String) : AcdbParseResult
}

@Serializable
data class AcdbVerificationReport(
    val ok: Boolean = false,
    val generation: String = "UNKNOWN",
    val structuralOk: Boolean = false,
    val vendorLibAvailable: Boolean = false,
    val vendorLibVerified: Boolean = false,
    val engine: String = "",
    val fileSize: Long = 0L,
    val chunkCount: Int = 0,
    val graphCount: Int = 0,
    val subgraphCount: Int = 0,
    val checkedPoolRefs: Int = 0,
    val ioctlGraphsQueried: Int = 0,
    val ioctlGraphsSucceeded: Int = 0,
    val ioctlCalQueried: Int = 0,
    val ioctlCalSucceeded: Int = 0,
    val acdbInitRc: Int = -1,
    val vendorLoadNote: String = "",
    val error: String = "",
)

/**
 * Pure-Kotlin structural ACDB container verifier & JSON parser for native `libacdb_probe.so --verify`.
 * Used automatically on JVM unit test hosts (e.g. x86_64 CI) or when native binary execution is skipped.
 */
object AcdbPureKotlinVerifier {

    private val probeJson = Json { ignoreUnknownKeys = true }

    fun parseNativeProbeJson(rawOutput: String): AcdbVerificationReport? {
        val jsonLine = rawOutput.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("{") && it.endsWith("}") }
            ?: return null
        return runCatching {
            probeJson.decodeFromString(AcdbVerificationReport.serializer(), jsonLine)
        }.getOrNull()
    }

    fun verifyBytes(bytes: ByteArray, sourcePath: String = ""): AcdbVerificationReport {
        // First run strict round-trip chunk & header validation in AcdbContainerRebuilder
        val rebuildCheck = runCatching { AcdbContainerRebuilder.rebuild(bytes, emptyList()) }
        if (rebuildCheck.isFailure) {
            val gen = AcdbContainerParser.detectGeneration(bytes).name
            return AcdbVerificationReport(
                ok = false,
                generation = gen,
                structuralOk = false,
                engine = "kotlin-structural",
                fileSize = bytes.size.toLong(),
                error = rebuildCheck.exceptionOrNull()?.message ?: "Container header/chunk validation failed",
            )
        }

        return when (val parsed = AcdbContainerParser.parse(bytes, sourcePath)) {
            is AcdbParseResult.Success -> when (val c = parsed.container) {
                is ParsedAcdbContainer.AudioReach -> {
                    val db = c.db
                    val totalRefs = db.poolRefCounts.values.sum()
                    AcdbVerificationReport(
                        ok = true,
                        generation = AcdbGeneration.AUDIO_REACH.name,
                        structuralOk = true,
                        engine = "kotlin-structural",
                        fileSize = bytes.size.toLong(),
                        chunkCount = db.chunks.size,
                        graphCount = db.graphs.size,
                        subgraphCount = db.subgraphs.size,
                        checkedPoolRefs = totalRefs,
                    )
                }
                is ParsedAcdbContainer.LegacyQcmsnddb -> {
                    val db = c.db
                    val totalRefs = db.dataPoolRefCounts.values.sum()
                    AcdbVerificationReport(
                        ok = true,
                        generation = AcdbGeneration.LEGACY_QCMSNDDB.name,
                        structuralOk = true,
                        engine = "kotlin-structural",
                        fileSize = bytes.size.toLong(),
                        chunkCount = db.chunks.size,
                        graphCount = db.parameters.size,
                        subgraphCount = 0,
                        checkedPoolRefs = totalRefs,
                    )
                }
            }
            is AcdbParseResult.ZeroedEmptyFile -> AcdbVerificationReport(
                ok = false,
                generation = "ZEROED_EMPTY",
                structuralOk = false,
                engine = "kotlin-structural",
                fileSize = bytes.size.toLong(),
                error = "Zeroed or empty ACDB placeholder file",
            )
            is AcdbParseResult.UnsupportedFormat -> AcdbVerificationReport(
                ok = false,
                generation = "UNKNOWN",
                structuralOk = false,
                engine = "kotlin-structural",
                fileSize = bytes.size.toLong(),
                error = parsed.reason,
            )
            is AcdbParseResult.CorruptedContainer -> AcdbVerificationReport(
                ok = false,
                generation = AcdbContainerParser.detectGeneration(bytes).name,
                structuralOk = false,
                engine = "kotlin-structural",
                fileSize = bytes.size.toLong(),
                error = parsed.reason,
            )
        }
    }
}
