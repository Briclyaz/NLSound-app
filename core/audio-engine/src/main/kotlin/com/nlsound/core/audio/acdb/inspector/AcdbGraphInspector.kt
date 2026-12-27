package com.nlsound.core.audio.acdb.inspector

import com.nlsound.core.audio.acdb.AcdbContainerParser
import com.nlsound.core.audio.acdb.AcdbExternalDictionary
import com.nlsound.core.audio.acdb.AcdbGeneration
import com.nlsound.core.audio.acdb.AcdbKeyCatalog
import com.nlsound.core.audio.acdb.AcdbKeyVal
import com.nlsound.core.audio.acdb.AcdbParseResult
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.AudioReachCalDomain
import com.nlsound.core.audio.acdb.AudioReachDatabase
import com.nlsound.core.audio.acdb.AudioReachParamRecord
import com.nlsound.core.audio.acdb.LegacyCalTable
import com.nlsound.core.audio.acdb.LegacyParamRecord
import com.nlsound.core.audio.acdb.LegacyPlatformDictionary
import com.nlsound.core.audio.acdb.LegacyQcmsnddbDatabase
import com.nlsound.core.audio.acdb.ParsedAcdbContainer
import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.DecodedAcdbParam
import com.nlsound.core.audio.acdb.codec.ModuleEnableCodec
import com.nlsound.core.audio.acdb.codec.MsiirEnableCodec
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector

// ============================================================================
// Stage 6: Full Expert ACDB Graph / Subgraph / Device Inspector Models
// ============================================================================

data class AcdbInspectorFileSummary(
    val sourcePath: String,
    val fileName: String,
    val generation: AcdbGeneration,
    val fileSizeBytes: Int,
    val versionLabel: String,
    val chunkCount: Int,
    val graphOrDeviceCount: Int,
    val subgraphCount: Int,
    val totalRecords: Int,
    val sharedPoolBlobCount: Int,
)

data class AcdbInspectorParamNode(
    val uid: String,
    val generation: AcdbGeneration,
    val sourcePath: String,
    val sourceFileName: String,
    val tractCategories: Set<AcdbTractCategory>,
    // AudioReach coordinates
    val calDomain: AudioReachCalDomain? = null,
    val subgraphId: UInt = 0u,
    val secondarySubgraphId: UInt = 0u,
    val instanceId: UInt = 0u,
    val keyVector: List<AcdbKeyVal> = emptyList(),
    val keyVectorFormatted: String = "",
    // Legacy QCMSNDDB coordinates
    val legacyTable: LegacyCalTable? = null,
    val legacyDeviceId: Int? = null,
    val legacyDeviceName: String = "",
    val legacySecondaryDeviceId: Int? = null,
    val legacyAppType: Int? = null,
    val legacyAppTypeName: String = "",
    val legacyVolumeStep: Int? = null,
    // Common DSP & Pool metadata
    val moduleId: UInt,
    val moduleName: String,
    val isVendorCustom: Boolean,
    val paramId: UInt,
    val paramName: String,
    val sampleRateHz: Int? = null,
    val poolOffset: Int,
    val poolRefCount: Int,
    val payloadSize: Int,
    val rawPayload: ByteArray,
    val decodedSummary: String,
    val isModuleEnableToggleable: Boolean,
    val stockModuleEnabled: Boolean? = null,
) {
    val isSharedPoolBlob: Boolean
        get() = poolRefCount > 1

    val domainShortBadge: String
        get() = when (calDomain) {
            AudioReachCalDomain.SUBGRAPH_NON_PERSIST -> "CDLU"
            AudioReachCalDomain.SUBGRAPH_CONNECTION -> "SCLU"
            AudioReachCalDomain.MODULE_TAG_TKV -> "MTLU"
            AudioReachCalDomain.VOICE_VCPM -> "VCLU"
            null -> legacyTable?.name?.substringBefore('_') ?: "CAL"
        }

    val subgraphHexId: String
        get() = "0x${subgraphId.toString(16)}"

    val instanceHexId: String
        get() = "0x${instanceId.toString(16)}"

    val moduleHexId: String
        get() = "0x${moduleId.toString(16).padStart(8, '0')}"

    val paramHexId: String
        get() = "0x${paramId.toString(16).padStart(8, '0')}"

    val hasKeyOrRateVariant: Boolean
        get() = if (generation == AcdbGeneration.AUDIO_REACH) {
            keyVector.isNotEmpty()
        } else {
            sampleRateHz != null || legacyAppType != null || legacyVolumeStep != null
        }
}

data class AcdbInspectorModuleNode(
    val key: String,
    val moduleId: UInt,
    val instanceId: UInt,
    val moduleName: String,
    val isVendorCustom: Boolean,
    val parameters: List<AcdbInspectorParamNode>,
) {
    val moduleHexId: String
        get() = "0x${moduleId.toString(16).padStart(8, '0')}"

    val instanceHexId: String
        get() = "0x${instanceId.toString(16)}"

    val primaryEnableParam: AcdbInspectorParamNode?
        get() = parameters.firstOrNull { p ->
            p.isModuleEnableToggleable &&
                (p.calDomain == null || p.calDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST) &&
                p.keyVector.isEmpty()
        } ?: parameters.firstOrNull { it.isModuleEnableToggleable }
}

data class AcdbInspectorSubgraphNode(
    val key: String,
    val sourcePath: String,
    val sourceFileName: String,
    val subgraphId: UInt,
    val procDomain: UInt,
    val propertyType: UInt,
    val tractCategories: Set<AcdbTractCategory>,
    val referencingGraphCount: Int,
    val sampleGraphAliases: List<String>,
    val modules: List<AcdbInspectorModuleNode>,
    val totalParamCount: Int,
    val vendorCustomModuleCount: Int,
    val availableDomains: Set<AudioReachCalDomain>,
    val searchTextLower: String,
) {
    val subgraphHexId: String
        get() = "0x${subgraphId.toString(16)}"
}

data class AcdbInspectorGraphNode(
    val key: String,
    val graphIndex: Int,
    val sourcePath: String,
    val sourceFileName: String,
    val displayAlias: String,
    val rawAlias: String,
    val aliasFromGals: Boolean,
    val tractCategory: AcdbTractCategory,
    val gkv: List<AcdbKeyVal>,
    val gkvFormatted: String,
    val subgraphIds: List<UInt>,
    val subgraphKeys: List<String>,
    val connectionsSummary: String,
    val totalModuleCount: Int,
    val totalParamCount: Int,
    val vendorCustomModuleCount: Int,
    val availableDomains: Set<AudioReachCalDomain>,
    val searchTextLower: String,
)

data class AcdbInspectorLegacyDeviceNode(
    val key: String,
    val sourcePath: String,
    val sourceFileName: String,
    val deviceId: Int,
    val deviceName: String,
    val tractCategory: AcdbTractCategory,
    val tables: Set<LegacyCalTable>,
    val sampleRatesHz: Set<Int>,
    val modules: List<AcdbInspectorModuleNode>,
    val totalParamCount: Int,
    val searchTextLower: String,
)

data class AcdbInspectorWorkspace(
    val generation: AcdbGeneration,
    val files: List<AcdbInspectorFileSummary>,
    val graphs: List<AcdbInspectorGraphNode>,
    val subgraphs: List<AcdbInspectorSubgraphNode>,
    val subgraphsByKey: Map<String, AcdbInspectorSubgraphNode>,
    val legacyDevices: List<AcdbInspectorLegacyDeviceNode>,
    val tractCounts: Map<AcdbTractCategory, Int>,
    val totalGraphsOrDevices: Int,
    val totalSubgraphs: Int,
    val totalParameterRecords: Int,
    val totalVendorCustomModules: Int,
    val warnings: List<String>,
) {
    val isEmpty: Boolean
        get() = files.isEmpty() || (graphs.isEmpty() && subgraphs.isEmpty() && legacyDevices.isEmpty())
}

// ============================================================================
// Cross-Graph / Cross-Device Clone Candidates
// ============================================================================

data class AudioReachCloneModulePair(
    val moduleId: UInt,
    val moduleName: String,
    val isVendorCustom: Boolean,
    val sourceInstanceId: UInt,
    val targetInstanceId: UInt,
    val sharedParamIds: Set<UInt>,
)

data class AudioReachCloneCandidate(
    val targetSubgraph: AcdbInspectorSubgraphNode,
    val modulePairs: List<AudioReachCloneModulePair>,
    val totalSharedParams: Int,
)

data class LegacyCloneCandidate(
    val targetDevice: AcdbInspectorLegacyDeviceNode,
    val sharedModules: List<Pair<UInt, String>>,
    val sharedParamIds: Set<UInt>,
    val totalSharedParams: Int,
)

data class AcdbParamLiveOverlay(
    val effectiveBytes: ByteArray,
    val effectiveSummary: String,
    val isPatchedByTypedBlob: Boolean,
    val typedPatchOpEntry: AcdbRecipeOperationEntry?,
    val effectiveModuleEnabled: Boolean?,
    val isModuleEnableOverridden: Boolean,
    val moduleEnableOpId: String?,
)

// ============================================================================
// Full Zero-QWSP Graph Inspector & Recipe Mutator Engine
// ============================================================================

object AcdbGraphInspector {

    private val PROTECTED_NON_PLAYBACK_TRACTS: Set<AcdbTractCategory> = setOf(
        AcdbTractCategory.CAPTURE_MIC,
        AcdbTractCategory.SPEAKER_FEEDBACK_VI,
        AcdbTractCategory.ULTRASOUND,
        AcdbTractCategory.HAPTICS,
    )

    fun subgraphKey(fileName: String, subgraphId: UInt): String =
        "$fileName:0x${subgraphId.toString(16)}"

    fun operationEntryKey(entry: AcdbRecipeOperationEntry, index: Int): String =
        entry.id.ifBlank { "op_$index" }

    /**
     * Builds the complete multi-tier [AcdbInspectorWorkspace] from clean stock `.acdb` byte buffers,
     * covering 100% of AudioReach graphs (`700+`), subgraphs (`CDLU`/`SCLU`/`MTLU`/`VCLU`),
     * vendor/SmartPA custom modules (`0x1000xxxx`/`0x1700xxxx`), and Legacy `QCMSNDDB` tables.
     */
    fun inspectFiles(
        stockFiles: Map<String, ByteArray>,
        audioReachDictionary: AcdbExternalDictionary = AcdbExternalDictionary(),
        legacyDictionary: LegacyPlatformDictionary = LegacyPlatformDictionary(),
    ): AcdbInspectorWorkspace {
        val fileSummaries = ArrayList<AcdbInspectorFileSummary>()
        val allGraphs = ArrayList<AcdbInspectorGraphNode>()
        val allSubgraphs = ArrayList<AcdbInspectorSubgraphNode>()
        val subgraphsByKey = LinkedHashMap<String, AcdbInspectorSubgraphNode>()
        val allLegacyDevices = ArrayList<AcdbInspectorLegacyDeviceNode>()
        val warnings = ArrayList<String>()
        var detectedGen = AcdbGeneration.UNKNOWN

        for ((path, bytes) in stockFiles) {
            val fileName = path.substringAfterLast('/')
            when (
                val parsed = AcdbContainerParser.parse(
                    bytes = bytes,
                    sourcePath = path,
                    audioReachDictionary = audioReachDictionary,
                    legacyDictionary = legacyDictionary,
                )
            ) {
                is AcdbParseResult.Success -> when (val container = parsed.container) {
                    is ParsedAcdbContainer.AudioReach -> {
                        if (detectedGen == AcdbGeneration.UNKNOWN) {
                            detectedGen = AcdbGeneration.AUDIO_REACH
                        }
                        val sum = container.summarize()
                        fileSummaries += AcdbInspectorFileSummary(
                            sourcePath = path,
                            fileName = fileName,
                            generation = AcdbGeneration.AUDIO_REACH,
                            fileSizeBytes = sum.fileSizeBytes,
                            versionLabel = sum.versionLabel,
                            chunkCount = sum.chunkCount,
                            graphOrDeviceCount = sum.graphOrDeviceCount,
                            subgraphCount = sum.subgraphCount,
                            totalRecords = sum.totalParameterRecords,
                            sharedPoolBlobCount = sum.sharedPoolBlobCount,
                        )
                        inspectAudioReachContainer(
                            db = container.db,
                            sourcePath = path,
                            fileName = fileName,
                            dict = audioReachDictionary,
                            outGraphs = allGraphs,
                            outSubgraphs = allSubgraphs,
                            outSubgraphsByKey = subgraphsByKey,
                        )
                    }

                    is ParsedAcdbContainer.LegacyQcmsnddb -> {
                        if (detectedGen == AcdbGeneration.UNKNOWN) {
                            detectedGen = AcdbGeneration.LEGACY_QCMSNDDB
                        }
                        val sum = container.summarize()
                        fileSummaries += AcdbInspectorFileSummary(
                            sourcePath = path,
                            fileName = fileName,
                            generation = AcdbGeneration.LEGACY_QCMSNDDB,
                            fileSizeBytes = sum.fileSizeBytes,
                            versionLabel = sum.versionLabel,
                            chunkCount = sum.chunkCount,
                            graphOrDeviceCount = sum.graphOrDeviceCount,
                            subgraphCount = 0,
                            totalRecords = sum.totalParameterRecords,
                            sharedPoolBlobCount = sum.sharedPoolBlobCount,
                        )
                        inspectLegacyContainer(
                            db = container.db,
                            sourcePath = path,
                            fileName = fileName,
                            outDevices = allLegacyDevices,
                        )
                    }
                }

                is AcdbParseResult.UnsupportedFormat -> Unit
                is AcdbParseResult.ZeroedEmptyFile ->
                    warnings += "$fileName: zeroed/empty placeholder skipped"
                is AcdbParseResult.CorruptedContainer ->
                    warnings += "$fileName: ${parsed.reason}"
            }
        }

        val tractCounts = LinkedHashMap<AcdbTractCategory, Int>()
        if (allGraphs.isNotEmpty()) {
            for (g in allGraphs) {
                tractCounts[g.tractCategory] = (tractCounts[g.tractCategory] ?: 0) + 1
            }
        } else {
            for (d in allLegacyDevices) {
                tractCounts[d.tractCategory] = (tractCounts[d.tractCategory] ?: 0) + 1
            }
        }

        val totalRecords = fileSummaries.sumOf { it.totalRecords }
        val totalVendorMods = if (allSubgraphs.isNotEmpty()) {
            allSubgraphs.flatMap { it.modules }
                .filter { it.isVendorCustom }
                .map { it.moduleId }
                .toSet()
                .size
        } else {
            allLegacyDevices.flatMap { it.modules }
                .filter { it.isVendorCustom }
                .map { it.moduleId }
                .toSet()
                .size
        }

        return AcdbInspectorWorkspace(
            generation = detectedGen,
            files = fileSummaries,
            graphs = allGraphs,
            subgraphs = allSubgraphs,
            subgraphsByKey = subgraphsByKey,
            legacyDevices = allLegacyDevices,
            tractCounts = tractCounts,
            totalGraphsOrDevices = if (allGraphs.isNotEmpty()) allGraphs.size else allLegacyDevices.size,
            totalSubgraphs = allSubgraphs.size,
            totalParameterRecords = totalRecords,
            totalVendorCustomModules = totalVendorMods,
            warnings = warnings,
        )
    }

    // ========================================================================
    // Search & Filtering (optimized for 700+ graphs at 120 FPS)
    // ========================================================================

    fun filterAudioReachGraphs(
        workspace: AcdbInspectorWorkspace,
        tractFilter: AcdbTractCategory? = null,
        domainFilter: AudioReachCalDomain? = null,
        vendorOnly: Boolean = false,
        query: String = "",
    ): List<AcdbInspectorGraphNode> {
        val tokens = tokenizeSearch(query)
        return workspace.graphs.filter { g ->
            (tractFilter == null || g.tractCategory == tractFilter) &&
                (domainFilter == null || domainFilter in g.availableDomains) &&
                (!vendorOnly || g.vendorCustomModuleCount > 0) &&
                (
                    tokens.isEmpty() || tokens.all { tok ->
                        g.searchTextLower.contains(tok) ||
                            g.subgraphKeys.any { sgKey ->
                                workspace.subgraphsByKey[sgKey]?.searchTextLower?.contains(tok) == true
                            }
                    }
                )
        }
    }

    fun filterAudioReachSubgraphs(
        workspace: AcdbInspectorWorkspace,
        tractFilter: AcdbTractCategory? = null,
        domainFilter: AudioReachCalDomain? = null,
        vendorOnly: Boolean = false,
        query: String = "",
    ): List<AcdbInspectorSubgraphNode> {
        val tokens = tokenizeSearch(query)
        return workspace.subgraphs.filter { sg ->
            (tractFilter == null || tractFilter in sg.tractCategories) &&
                (domainFilter == null || domainFilter in sg.availableDomains) &&
                (!vendorOnly || sg.vendorCustomModuleCount > 0) &&
                (tokens.isEmpty() || tokens.all { sg.searchTextLower.contains(it) })
        }
    }

    fun filterLegacyDevices(
        workspace: AcdbInspectorWorkspace,
        tractFilter: AcdbTractCategory? = null,
        tableFilter: LegacyCalTable? = null,
        query: String = "",
    ): List<AcdbInspectorLegacyDeviceNode> {
        val tokens = tokenizeSearch(query)
        return workspace.legacyDevices.filter { dev ->
            (tractFilter == null || dev.tractCategory == tractFilter) &&
                (tableFilter == null || tableFilter in dev.tables) &&
                (tokens.isEmpty() || tokens.all { dev.searchTextLower.contains(it) })
        }
    }

    private fun tokenizeSearch(raw: String): List<String> =
        raw.trim()
            .lowercase()
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }

    // ========================================================================
    // Live Recipe State Overlay & Mutators
    // ========================================================================

    fun buildParamTargetSelector(
        param: AcdbInspectorParamNode,
        exactKeyOrRateScope: Boolean = true,
    ): AcdbTargetSelector {
        return if (param.generation == AcdbGeneration.AUDIO_REACH) {
            val domain = param.calDomain ?: AudioReachCalDomain.SUBGRAPH_NON_PERSIST
            AcdbTargetSelector(
                fileNameSuffix = param.sourceFileName,
                excludeFeedbackAndCaptureWhenUnspecified = false,
                subgraphIds = setOf(param.subgraphId),
                instanceIds = setOf(param.instanceId),
                moduleIds = if (param.moduleId != 0u) setOf(param.moduleId) else emptySet(),
                paramIds = setOf(param.paramId),
                calDomain = domain,
                secondarySubgraphId = param.secondarySubgraphId.takeIf {
                    domain == AudioReachCalDomain.SUBGRAPH_CONNECTION && it != 0u
                },
                exactKeyVector = if (exactKeyOrRateScope) param.keyVector else null,
                syncRuntimeModuleTags = domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
            )
        } else {
            AcdbTargetSelector(
                fileNameSuffix = param.sourceFileName,
                excludeFeedbackAndCaptureWhenUnspecified = false,
                instanceIds = if (param.legacyTable?.hasInstanceId == true || param.instanceId != 0u) {
                    setOf(param.instanceId)
                } else {
                    emptySet()
                },
                moduleIds = setOf(param.moduleId),
                paramIds = setOf(param.paramId),
                legacyTables = setOfNotNull(param.legacyTable),
                legacyDeviceIds = setOfNotNull(param.legacyDeviceId),
                legacySecondaryDeviceId = param.legacySecondaryDeviceId,
                sampleRatesHz = if (exactKeyOrRateScope) setOfNotNull(param.sampleRateHz) else emptySet(),
                legacyAppTypes = if (exactKeyOrRateScope) setOfNotNull(param.legacyAppType) else emptySet(),
                legacyVolumeSteps = if (exactKeyOrRateScope) setOfNotNull(param.legacyVolumeStep) else emptySet(),
            )
        }
    }

    fun inspectParamLiveOverlay(
        param: AcdbInspectorParamNode,
        recipe: AcdbPatchRecipe?,
    ): AcdbParamLiveOverlay {
        if (recipe == null || recipe.operations.isEmpty()) {
            return AcdbParamLiveOverlay(
                effectiveBytes = param.rawPayload,
                effectiveSummary = param.decodedSummary,
                isPatchedByTypedBlob = false,
                typedPatchOpEntry = null,
                effectiveModuleEnabled = param.stockModuleEnabled,
                isModuleEnableOverridden = false,
                moduleEnableOpId = null,
            )
        }

        var workingBytes = param.rawPayload
        var byteModified = false
        var lastTypedEntry: AcdbRecipeOperationEntry? = null
        var effectiveEnable = param.stockModuleEnabled
        var enableOverridden = false
        var enableOpId: String? = null

        recipe.operations.forEachIndexed { idx, entry ->
            if (!entry.enabled) return@forEachIndexed
            if (!matchesParamNode(entry.target, param)) return@forEachIndexed
            when (val op = entry.operation) {
                is AcdbRecipeOperation.ModuleEnableOverride -> {
                    if (param.isModuleEnableToggleable) {
                        effectiveEnable = op.enabled
                        enableOverridden = op.enabled != param.stockModuleEnabled
                        enableOpId = operationEntryKey(entry, idx)
                        val transformed = runCatching {
                            when (param.paramId) {
                                AcdbKeyCatalog.PID_MSIIR_ENABLE,
                                AcdbKeyCatalog.PID_MSIIR_ENABLE_V2 -> {
                                    val isV2 = param.paramId == AcdbKeyCatalog.PID_MSIIR_ENABLE_V2
                                    val cfg = MsiirEnableCodec.decode(workingBytes, isV2Param = isV2)
                                    cfg.copy(
                                        entries = cfg.entries.map { e ->
                                            if (entry.target.channelSelector.matches(e.channelMask)) {
                                                e.copy(enabled = op.enabled)
                                            } else {
                                                e
                                            }
                                        },
                                    ).encode()
                                }
                                AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE -> {
                                    val cfg = com.nlsound.core.audio.acdb.codec.LegacyMsiirEnableCodec.decode(workingBytes)
                                    cfg.copy(
                                        entries = cfg.entries.map { e ->
                                            if (entry.target.channelSelector.matches(e.channelMask)) {
                                                e.copy(enabled = op.enabled)
                                            } else {
                                                e
                                            }
                                        },
                                    ).encode()
                                }
                                else -> ModuleEnableCodec.encode(
                                    enabled = op.enabled,
                                    byteWidth = workingBytes.size,
                                    versionPrefix = ModuleEnableCodec.decodeVersionPrefix(workingBytes),
                                )
                            }
                        }.getOrNull()
                        if (transformed != null) {
                            workingBytes = transformed
                            byteModified = !workingBytes.contentEquals(param.rawPayload)
                        }
                    }
                }

                is AcdbRecipeOperation.TypedBlobPatch -> {
                    val patched = runCatching {
                        AcdbRecipeEngine.previewTypedBlobPatch(workingBytes, op)
                    }.getOrNull()
                    if (patched != null) {
                        workingBytes = patched
                        byteModified = !workingBytes.contentEquals(param.rawPayload)
                        lastTypedEntry = entry
                    }
                }

                else -> Unit
            }
        }

        val summary = if (byteModified) {
            decodeSummaryForBytes(param, workingBytes)
        } else {
            param.decodedSummary
        }

        return AcdbParamLiveOverlay(
            effectiveBytes = workingBytes,
            effectiveSummary = summary,
            isPatchedByTypedBlob = lastTypedEntry != null,
            typedPatchOpEntry = lastTypedEntry,
            effectiveModuleEnabled = effectiveEnable,
            isModuleEnableOverridden = enableOverridden,
            moduleEnableOpId = enableOpId,
        )
    }

    fun toggleModuleEnableInRecipe(
        recipe: AcdbPatchRecipe?,
        param: AcdbInspectorParamNode,
        enabled: Boolean,
        exactKeyOrRateScope: Boolean = true,
        targetDeviceHint: String = "",
    ): AcdbPatchRecipe {
        val base = recipe ?: AcdbPatchRecipe(targetDeviceHint = targetDeviceHint)
        val opId = deterministicOpId("mod_en", param, exactKeyOrRateScope)
        val existingIdx = base.operations.indexOfFirst { it.id == opId }

        // If reverting back to clean factory state and we own this exact op, remove the redundant override
        if (param.stockModuleEnabled != null && param.stockModuleEnabled == enabled && existingIdx >= 0) {
            val pruned = base.operations.toMutableList().also { it.removeAt(existingIdx) }
            return base.copy(operations = pruned)
        }

        val target = buildParamTargetSelector(param, exactKeyOrRateScope)
        val locLabel = if (param.generation == AcdbGeneration.AUDIO_REACH) {
            "SG ${param.subgraphHexId} · IID ${param.instanceHexId}"
        } else {
            "${param.legacyDeviceName.ifBlank { "dev ${param.legacyDeviceId}" }}"
        }
        val entry = AcdbRecipeOperationEntry(
            id = opId,
            label = "${if (enabled) "Enable" else "Disable"} ${param.moduleName} ($locLabel)",
            enabled = true,
            target = target,
            operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = enabled),
        )

        val nextOps = base.operations.toMutableList()
        if (existingIdx >= 0) {
            nextOps[existingIdx] = entry
        } else {
            nextOps += entry
        }
        return base.copy(
            targetDeviceHint = base.targetDeviceHint.ifBlank { targetDeviceHint },
            operations = nextOps,
        )
    }

    fun upsertTypedBlobPatchInRecipe(
        recipe: AcdbPatchRecipe?,
        param: AcdbInspectorParamNode,
        patch: AcdbRecipeOperation.TypedBlobPatch,
        exactKeyOrRateScope: Boolean = true,
        targetDeviceHint: String = "",
    ): AcdbPatchRecipe {
        val base = recipe ?: AcdbPatchRecipe(targetDeviceHint = targetDeviceHint)
        val opId = deterministicOpId("blob_patch", param, exactKeyOrRateScope)
        val existingIdx = base.operations.indexOfFirst { it.id == opId }

        val isEmptyPatch = patch.cellEdits.isEmpty() && patch.replaceRawHex.isNullOrBlank()
        if (isEmptyPatch) {
            if (existingIdx < 0) return base
            val pruned = base.operations.toMutableList().also { it.removeAt(existingIdx) }
            return base.copy(operations = pruned)
        }

        val target = buildParamTargetSelector(param, exactKeyOrRateScope)
        val locLabel = if (param.generation == AcdbGeneration.AUDIO_REACH) {
            "SG ${param.subgraphHexId}"
        } else {
            "dev ${param.legacyDeviceId}"
        }
        val entry = AcdbRecipeOperationEntry(
            id = opId,
            label = "Patch ${param.moduleName} · ${param.paramName} ($locLabel)",
            enabled = true,
            target = target,
            operation = patch,
        )

        val nextOps = base.operations.toMutableList()
        if (existingIdx >= 0) {
            nextOps[existingIdx] = entry
        } else {
            nextOps += entry
        }
        return base.copy(
            targetDeviceHint = base.targetDeviceHint.ifBlank { targetDeviceHint },
            operations = nextOps,
        )
    }

    fun removeTypedBlobPatchForParam(
        recipe: AcdbPatchRecipe?,
        param: AcdbInspectorParamNode,
    ): AcdbPatchRecipe {
        val base = recipe ?: return AcdbPatchRecipe()
        val exactId = deterministicOpId("blob_patch", param, exactKeyOrRateScope = true)
        val wideId = deterministicOpId("blob_patch", param, exactKeyOrRateScope = false)
        return base.copy(
            operations = base.operations.filterNot { it.id == exactId || it.id == wideId },
        )
    }

    // ========================================================================
    // Cross-Graph / Cross-Device Clone Discovery & Builders
    // ========================================================================

    fun findAudioReachCloneCandidates(
        workspace: AcdbInspectorWorkspace,
        sourceSubgraph: AcdbInspectorSubgraphNode,
        sourceInstanceIdFilter: UInt? = null,
        domain: AudioReachCalDomain = AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
    ): List<AudioReachCloneCandidate> {
        val srcModules = sourceSubgraph.modules.filter { mod ->
            (sourceInstanceIdFilter == null || mod.instanceId == sourceInstanceIdFilter) &&
                mod.parameters.any { it.calDomain == domain }
        }
        if (srcModules.isEmpty()) return emptyList()

        val candidates = ArrayList<AudioReachCloneCandidate>()
        for (dstSg in workspace.subgraphs) {
            if (dstSg.sourceFileName != sourceSubgraph.sourceFileName) continue
            if (dstSg.subgraphId == sourceSubgraph.subgraphId && sourceInstanceIdFilter == null) continue

            val usedTargetInstances = HashSet<UInt>()
            val pairs = ArrayList<AudioReachCloneModulePair>()

            for (srcMod in srcModules) {
                val srcPids = srcMod.parameters
                    .filter { it.calDomain == domain }
                    .map { it.paramId }
                    .toSet()
                if (srcPids.isEmpty()) continue

                val matchingDstMod = dstSg.modules.firstOrNull { dstMod ->
                    dstMod.moduleId == srcMod.moduleId &&
                        dstMod.instanceId !in usedTargetInstances &&
                        !(dstSg.subgraphId == sourceSubgraph.subgraphId && dstMod.instanceId == srcMod.instanceId) &&
                        dstMod.parameters.any { it.calDomain == domain && it.paramId in srcPids }
                } ?: continue

                usedTargetInstances += matchingDstMod.instanceId
                val dstPids = matchingDstMod.parameters
                    .filter { it.calDomain == domain }
                    .map { it.paramId }
                    .toSet()
                val shared = srcPids intersect dstPids
                if (shared.isNotEmpty()) {
                    pairs += AudioReachCloneModulePair(
                        moduleId = srcMod.moduleId,
                        moduleName = srcMod.moduleName,
                        isVendorCustom = srcMod.isVendorCustom,
                        sourceInstanceId = srcMod.instanceId,
                        targetInstanceId = matchingDstMod.instanceId,
                        sharedParamIds = shared,
                    )
                }
            }

            if (pairs.isNotEmpty()) {
                candidates += AudioReachCloneCandidate(
                    targetSubgraph = dstSg,
                    modulePairs = pairs,
                    totalSharedParams = pairs.sumOf { it.sharedParamIds.size },
                )
            }
        }

        return candidates.sortedWith(
            compareByDescending<AudioReachCloneCandidate> { it.totalSharedParams }
                .thenByDescending { it.modulePairs.size }
                .thenBy { it.targetSubgraph.subgraphId },
        )
    }

    fun appendAudioReachCloneToRecipe(
        recipe: AcdbPatchRecipe?,
        sourceSubgraph: AcdbInspectorSubgraphNode,
        candidate: AudioReachCloneCandidate,
        selectedParamIdsFilter: Set<UInt> = emptySet(),
        domain: AudioReachCalDomain = AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
        matchSampleRateFromCkv: Boolean = true,
        syncRuntimeModuleTags: Boolean = true,
        targetDeviceHint: String = "",
    ): AcdbPatchRecipe {
        val base = recipe ?: AcdbPatchRecipe(targetDeviceHint = targetDeviceHint)
        val nextOps = base.operations.toMutableList()

        for (pair in candidate.modulePairs) {
            val effectiveFilter = if (selectedParamIdsFilter.isEmpty()) {
                emptySet()
            } else {
                pair.sharedParamIds intersect selectedParamIdsFilter
            }
            if (selectedParamIdsFilter.isNotEmpty() && effectiveFilter.isEmpty()) continue

            val opId = "clone_ar_${sourceSubgraph.sourceFileName}_" +
                "${sourceSubgraph.subgraphId.toString(16)}_${pair.sourceInstanceId.toString(16)}_to_" +
                "${candidate.targetSubgraph.subgraphId.toString(16)}_${pair.targetInstanceId.toString(16)}"

            val entry = AcdbRecipeOperationEntry(
                id = opId,
                label = "Clone ${pair.moduleName}: SG ${sourceSubgraph.subgraphHexId} -> SG ${candidate.targetSubgraph.subgraphHexId}",
                enabled = true,
                target = AcdbTargetSelector(
                    fileNameSuffix = sourceSubgraph.sourceFileName,
                    excludeFeedbackAndCaptureWhenUnspecified = false,
                    calDomain = domain,
                    syncRuntimeModuleTags = syncRuntimeModuleTags,
                ),
                operation = AcdbRecipeOperation.CrossGraphClone(
                    sourceSubgraphId = sourceSubgraph.subgraphId,
                    sourceInstanceId = pair.sourceInstanceId,
                    targetSubgraphId = candidate.targetSubgraph.subgraphId,
                    targetInstanceId = pair.targetInstanceId,
                    paramIdsFilter = effectiveFilter,
                    matchSampleRateFromCkv = matchSampleRateFromCkv,
                ),
            )

            val existingIdx = nextOps.indexOfFirst { it.id == opId }
            if (existingIdx >= 0) {
                nextOps[existingIdx] = entry
            } else {
                nextOps += entry
            }
        }

        return base.copy(
            targetDeviceHint = base.targetDeviceHint.ifBlank { targetDeviceHint },
            operations = nextOps,
        )
    }

    fun findLegacyCloneCandidates(
        workspace: AcdbInspectorWorkspace,
        sourceDevice: AcdbInspectorLegacyDeviceNode,
        tableFilter: LegacyCalTable? = null,
    ): List<LegacyCloneCandidate> {
        val srcModPids = sourceDevice.modules.flatMap { mod ->
            mod.parameters
                .filter { tableFilter == null || it.legacyTable == tableFilter }
                .map { Triple(mod.moduleId, mod.moduleName, it.paramId) }
        }.toSet()
        if (srcModPids.isEmpty()) return emptyList()

        val candidates = ArrayList<LegacyCloneCandidate>()
        for (dstDev in workspace.legacyDevices) {
            if (dstDev.sourceFileName != sourceDevice.sourceFileName) continue
            if (dstDev.deviceId == sourceDevice.deviceId) continue

            val dstModPids = dstDev.modules.flatMap { mod ->
                mod.parameters
                    .filter { tableFilter == null || it.legacyTable == tableFilter }
                    .map { Triple(mod.moduleId, mod.moduleName, it.paramId) }
            }.toSet()

            val shared = srcModPids intersect dstModPids
            if (shared.isNotEmpty()) {
                val sharedMods = shared
                    .map { it.first to it.second }
                    .distinctBy { it.first }
                candidates += LegacyCloneCandidate(
                    targetDevice = dstDev,
                    sharedModules = sharedMods,
                    sharedParamIds = shared.map { it.third }.toSet(),
                    totalSharedParams = shared.size,
                )
            }
        }

        return candidates.sortedWith(
            compareByDescending<LegacyCloneCandidate> { it.totalSharedParams }
                .thenBy { it.targetDevice.deviceId },
        )
    }

    fun appendLegacyCloneToRecipe(
        recipe: AcdbPatchRecipe?,
        sourceDevice: AcdbInspectorLegacyDeviceNode,
        candidate: LegacyCloneCandidate,
        selectedModuleIdsFilter: Set<UInt> = emptySet(),
        tableFilter: LegacyCalTable? = null,
        targetDeviceHint: String = "",
    ): AcdbPatchRecipe {
        val base = recipe ?: AcdbPatchRecipe(targetDeviceHint = targetDeviceHint)
        val nextOps = base.operations.toMutableList()
        val tblSuffix = tableFilter?.name?.lowercase() ?: "all"
        val opId = "clone_leg_${sourceDevice.sourceFileName}_${sourceDevice.deviceId}_to_${candidate.targetDevice.deviceId}_$tblSuffix"

        val entry = AcdbRecipeOperationEntry(
            id = opId,
            label = "Clone ${sourceDevice.deviceName} (${sourceDevice.deviceId}) -> ${candidate.targetDevice.deviceName} (${candidate.targetDevice.deviceId})",
            enabled = true,
            target = AcdbTargetSelector(
                fileNameSuffix = sourceDevice.sourceFileName,
                excludeFeedbackAndCaptureWhenUnspecified = false,
                legacyTables = setOfNotNull(tableFilter),
            ),
            operation = AcdbRecipeOperation.CrossGraphClone(
                legacySourceDeviceId = sourceDevice.deviceId,
                legacyTargetDeviceId = candidate.targetDevice.deviceId,
                legacyModuleIdsFilter = selectedModuleIdsFilter,
            ),
        )

        val existingIdx = nextOps.indexOfFirst { it.id == opId }
        if (existingIdx >= 0) {
            nextOps[existingIdx] = entry
        } else {
            nextOps += entry
        }

        return base.copy(
            targetDeviceHint = base.targetDeviceHint.ifBlank { targetDeviceHint },
            operations = nextOps,
        )
    }

    fun setOperationEnabled(
        recipe: AcdbPatchRecipe,
        opEntryKey: String,
        enabled: Boolean,
    ): AcdbPatchRecipe = recipe.copy(
        operations = recipe.operations.mapIndexed { idx, entry ->
            if (operationEntryKey(entry, idx) == opEntryKey) entry.copy(enabled = enabled) else entry
        },
    )

    fun removeOperation(
        recipe: AcdbPatchRecipe,
        opEntryKey: String,
    ): AcdbPatchRecipe = recipe.copy(
        operations = recipe.operations.filterIndexed { idx, entry ->
            operationEntryKey(entry, idx) != opEntryKey
        },
    )

    // ========================================================================
    // Internal Container Builders
    // ========================================================================

    private fun inspectAudioReachContainer(
        db: AudioReachDatabase,
        sourcePath: String,
        fileName: String,
        dict: AcdbExternalDictionary,
        outGraphs: MutableList<AcdbInspectorGraphNode>,
        outSubgraphs: MutableList<AcdbInspectorSubgraphNode>,
        outSubgraphsByKey: MutableMap<String, AcdbInspectorSubgraphNode>,
    ) {
        val subgraphTracts = HashMap<UInt, LinkedHashSet<AcdbTractCategory>>()
        val subgraphRefCounts = HashMap<UInt, Int>()
        val subgraphSampleAliases = HashMap<UInt, ArrayList<String>>()

        for (g in db.graphs) {
            for (sgId in g.subgraphIds) {
                subgraphTracts.getOrPut(sgId) { LinkedHashSet() }.add(g.tractCategory)
                subgraphRefCounts[sgId] = (subgraphRefCounts[sgId] ?: 0) + 1
                val aliases = subgraphSampleAliases.getOrPut(sgId) { ArrayList(3) }
                if (aliases.size < 3 && g.displayAlias.isNotBlank() && g.displayAlias !in aliases) {
                    aliases += g.displayAlias
                }
            }
        }

        val paramsBySubgraph = db.parameters.groupBy { it.subgraphId }
        val allSubgraphIds = LinkedHashSet<UInt>()
        db.subgraphs.keys.sorted().forEach { if (it != 0u) allSubgraphIds += it }
        db.graphs.forEach { g -> g.subgraphIds.forEach { if (it != 0u) allSubgraphIds += it } }
        paramsBySubgraph.keys.sorted().forEach { if (it != 0u) allSubgraphIds += it }

        for (sgId in allSubgraphIds) {
            val sgInfo = db.subgraphs[sgId]
            val sgParams = paramsBySubgraph[sgId].orEmpty()
            val domains = sgParams.mapTo(LinkedHashSet()) { it.domain }
            val tracts = subgraphTracts[sgId]?.toSet()
                ?: if (AudioReachCalDomain.VOICE_VCPM in domains) {
                    setOf(AcdbTractCategory.HANDSET_VOICE)
                } else {
                    setOf(AcdbTractCategory.OTHER)
                }

            val paramsByInstance = sgParams.groupBy { it.instanceId }
            val declaredInstances = sgInfo?.modules.orEmpty().associateBy { it.instanceId }
            val orderedInstanceIds = LinkedHashSet<UInt>()
            sgInfo?.modules?.forEach { orderedInstanceIds += it.instanceId }
            paramsByInstance.keys.sorted().forEach { orderedInstanceIds += it }

            val moduleNodes = ArrayList<AcdbInspectorModuleNode>(orderedInstanceIds.size)
            for (iid in orderedInstanceIds) {
                val decl = declaredInstances[iid]
                val recs = paramsByInstance[iid].orEmpty()
                val mid = decl?.moduleId
                    ?: recs.firstOrNull { it.moduleId != 0u }?.moduleId
                    ?: db.instanceToModuleId[iid]
                    ?: 0u
                val modName = decl?.moduleName ?: AcdbKeyCatalog.resolveSpfModuleName(mid)
                val isVendor = decl?.isVendorCustom ?: AcdbKeyCatalog.isVendorCustomModule(mid)

                val paramNodes = recs.mapIndexed { recIdx, rec ->
                    buildAudioReachParamNode(
                        db = db,
                        rec = rec,
                        recIdx = recIdx,
                        sourcePath = sourcePath,
                        fileName = fileName,
                        tracts = tracts,
                        moduleId = mid,
                        moduleName = modName,
                        isVendorCustom = isVendor,
                        dict = dict,
                    )
                }

                moduleNodes += AcdbInspectorModuleNode(
                    key = "$fileName:0x${sgId.toString(16)}:0x${iid.toString(16)}:0x${mid.toString(16)}",
                    moduleId = mid,
                    instanceId = iid,
                    moduleName = modName,
                    isVendorCustom = isVendor,
                    parameters = paramNodes,
                )
            }

            val sgKey = subgraphKey(fileName, sgId)
            val vendorCount = moduleNodes.count { it.isVendorCustom }
            val sgSearch = buildString {
                append("0x").append(sgId.toString(16)).append(' ')
                append(sgId).append(' ')
                append(fileName).append(' ')
                subgraphSampleAliases[sgId]?.forEach { append(it).append(' ') }
                for (m in moduleNodes) {
                    append(m.moduleName).append(' ')
                    append(m.moduleHexId).append(' ')
                    append("0x").append(m.moduleId.toString(16)).append(' ')
                    append("0x").append(m.instanceId.toString(16)).append(' ')
                    for (p in m.parameters) {
                        append(p.paramName).append(' ')
                        append(p.paramHexId).append(' ')
                        append("0x").append(p.paramId.toString(16)).append(' ')
                        if (p.keyVectorFormatted.isNotEmpty()) append(p.keyVectorFormatted).append(' ')
                    }
                }
            }.lowercase()

            val sgNode = AcdbInspectorSubgraphNode(
                key = sgKey,
                sourcePath = sourcePath,
                sourceFileName = fileName,
                subgraphId = sgId,
                procDomain = sgInfo?.procDomain ?: 0u,
                propertyType = sgInfo?.propertyType ?: 0u,
                tractCategories = tracts,
                referencingGraphCount = subgraphRefCounts[sgId] ?: 0,
                sampleGraphAliases = subgraphSampleAliases[sgId].orEmpty(),
                modules = moduleNodes,
                totalParamCount = moduleNodes.sumOf { it.parameters.size },
                vendorCustomModuleCount = vendorCount,
                availableDomains = domains,
                searchTextLower = sgSearch,
            )
            outSubgraphs += sgNode
            outSubgraphsByKey[sgKey] = sgNode
        }

        db.graphs.forEachIndexed { gIdx, g ->
            val gkvFormatted = g.gkv.joinToString(" · ") { kv ->
                "${dict.resolveKeyName(kv.keyId)}=${dict.resolveValueName(kv.keyId, kv.valueId)}"
            }
            val sgKeys = g.subgraphIds.map { subgraphKey(fileName, it) }
            val resolvedSgs = sgKeys.mapNotNull { outSubgraphsByKey[it] }
            val connectionsText = if (g.connections.isEmpty()) {
                g.subgraphIds.joinToString(" → ") { "0x${it.toString(16)}" }
            } else {
                g.connections.entries.joinToString(" · ") { (src, dsts) ->
                    "0x${src.toString(16)} → ${dsts.joinToString(",") { "0x${it.toString(16)}" }}"
                }
            }
            val domains = LinkedHashSet<AudioReachCalDomain>()
            var modCount = 0
            var paramCount = 0
            var vendorMods = 0
            for (sg in resolvedSgs) {
                domains.addAll(sg.availableDomains)
                modCount += sg.modules.size
                paramCount += sg.totalParamCount
                vendorMods += sg.vendorCustomModuleCount
            }

            val graphSearch = buildString {
                append(g.displayAlias).append(' ')
                if (g.rawAlias != g.displayAlias) append(g.rawAlias).append(' ')
                append(gkvFormatted).append(' ')
                g.gkv.forEach { append(it.formatHex()).append(' ') }
            }.lowercase()

            outGraphs += AcdbInspectorGraphNode(
                key = "$fileName:graph:$gIdx",
                graphIndex = gIdx,
                sourcePath = sourcePath,
                sourceFileName = fileName,
                displayAlias = g.displayAlias,
                rawAlias = g.rawAlias,
                aliasFromGals = g.aliasFromGalsChunk,
                tractCategory = g.tractCategory,
                gkv = g.gkv,
                gkvFormatted = gkvFormatted,
                subgraphIds = g.subgraphIds,
                subgraphKeys = sgKeys,
                connectionsSummary = connectionsText,
                totalModuleCount = modCount,
                totalParamCount = paramCount,
                vendorCustomModuleCount = vendorMods,
                availableDomains = domains,
                searchTextLower = graphSearch,
            )
        }
    }

    private fun buildAudioReachParamNode(
        db: AudioReachDatabase,
        rec: AudioReachParamRecord,
        recIdx: Int,
        sourcePath: String,
        fileName: String,
        tracts: Set<AcdbTractCategory>,
        moduleId: UInt,
        moduleName: String,
        isVendorCustom: Boolean,
        dict: AcdbExternalDictionary,
    ): AcdbInspectorParamNode {
        val bytes = db.readPayload(rec)
        val effectiveRec = if (rec.moduleId == 0u && moduleId != 0u) rec.copy(moduleId = moduleId) else rec
        val decoded = AcdbCodecRegistry.decodeAudioReach(effectiveRec, bytes, includeRawHex = false)
        val paramName = AcdbKeyCatalog.resolveSpfParamName(rec.paramId)

        val (toggleable, stockEnabled) = detectAudioReachEnableState(rec.paramId, paramName, bytes, decoded)
        val kvText = if (rec.keyVector.isEmpty()) {
            if (rec.domain == AudioReachCalDomain.SUBGRAPH_CONNECTION && rec.secondaryId != 0u) {
                "Dst SG 0x${rec.secondaryId.toString(16)}"
            } else {
                ""
            }
        } else {
            val prefix = if (rec.domain == AudioReachCalDomain.MODULE_TAG_TKV) "TKV: " else "CKV: "
            prefix + rec.keyVector.joinToString(" · ") { kv ->
                "${dict.resolveKeyName(kv.keyId)}=${dict.resolveValueName(kv.keyId, kv.valueId)}"
            }
        }

        val uid = "$fileName:${rec.domain.name}:0x${rec.subgraphId.toString(16)}:" +
            "0x${rec.secondaryId.toString(16)}:0x${rec.instanceId.toString(16)}:" +
            "0x${rec.paramId.toString(16)}:${rec.lutPointerFileOffset}:${rec.slotIndexInBlock}:$recIdx"

        return AcdbInspectorParamNode(
            uid = uid,
            generation = AcdbGeneration.AUDIO_REACH,
            sourcePath = sourcePath,
            sourceFileName = fileName,
            tractCategories = tracts,
            calDomain = rec.domain,
            subgraphId = rec.subgraphId,
            secondarySubgraphId = rec.secondaryId,
            instanceId = rec.instanceId,
            keyVector = rec.keyVector,
            keyVectorFormatted = kvText,
            moduleId = moduleId,
            moduleName = moduleName,
            isVendorCustom = isVendorCustom,
            paramId = rec.paramId,
            paramName = paramName,
            sampleRateHz = rec.sampleRateHz,
            poolOffset = rec.poolOffset,
            poolRefCount = db.poolRefCounts[rec.poolOffset] ?: 1,
            payloadSize = rec.payloadSize,
            rawPayload = bytes,
            decodedSummary = decoded.summaryText(),
            isModuleEnableToggleable = toggleable,
            stockModuleEnabled = stockEnabled,
        )
    }

    private fun inspectLegacyContainer(
        db: LegacyQcmsnddbDatabase,
        sourcePath: String,
        fileName: String,
        outDevices: MutableList<AcdbInspectorLegacyDeviceNode>,
    ) {
        val byDevice = db.parameters.groupBy { it.deviceId }
        for ((devId, devRecs) in byDevice.entries.sortedBy { it.key }) {
            val first = devRecs.first()
            val tables = devRecs.mapTo(LinkedHashSet()) { it.table }
            val rates = devRecs.mapNotNullTo(LinkedHashSet()) { it.sampleRateHz }
            val byMod = devRecs.groupBy { it.moduleId }

            val moduleNodes = byMod.entries.map { (mid, modRecs) ->
                val modName = modRecs.first().moduleName
                val isVendor = (mid shr 16) > 0x0001u
                val paramNodes = modRecs.mapIndexed { idx, rec ->
                    val bytes = db.readPayload(rec)
                    val decoded = AcdbCodecRegistry.decodeLegacy(rec, bytes, includeRawHex = false)
                    val (toggleable, stockEn) = detectLegacyEnableState(rec.paramName, bytes, decoded)
                    val kvParts = buildList {
                        if (rec.table.hasInstanceId || rec.instanceId != 0u) {
                            add("IID 0x${rec.instanceId.toString(16)}")
                        }
                        rec.sampleRateHz?.let { add("${it}Hz") }
                        if (rec.appTypeName.isNotBlank()) add(rec.appTypeName)
                        rec.volumeStepIndex?.let { add("VolStep $it") }
                        rec.secondaryDeviceId?.let { add("PairDev $it") }
                    }
                    val uid = "$fileName:${rec.table.name}:$devId:0x${mid.toString(16)}:0x${rec.instanceId.toString(16)}:" +
                        "0x${rec.paramId.toString(16)}:${rec.lutPointerFileOffset}:${rec.slotIndexInBlock}:$idx"

                    AcdbInspectorParamNode(
                        uid = uid,
                        generation = AcdbGeneration.LEGACY_QCMSNDDB,
                        sourcePath = sourcePath,
                        sourceFileName = fileName,
                        tractCategories = setOf(first.tractCategory),
                        instanceId = rec.instanceId,
                        legacyTable = rec.table,
                        legacyDeviceId = devId,
                        legacyDeviceName = first.deviceName,
                        legacySecondaryDeviceId = rec.secondaryDeviceId,
                        legacyAppType = rec.appType,
                        legacyAppTypeName = rec.appTypeName,
                        legacyVolumeStep = rec.volumeStepIndex,
                        keyVectorFormatted = kvParts.joinToString(" · "),
                        moduleId = mid,
                        moduleName = modName,
                        isVendorCustom = isVendor,
                        paramId = rec.paramId,
                        paramName = rec.paramName,
                        sampleRateHz = rec.sampleRateHz,
                        poolOffset = rec.dataPoolOffset,
                        poolRefCount = db.dataPoolRefCounts[rec.dataPoolOffset] ?: 1,
                        payloadSize = rec.payloadSize,
                        rawPayload = bytes,
                        decodedSummary = decoded.summaryText(),
                        isModuleEnableToggleable = toggleable,
                        stockModuleEnabled = stockEn,
                    )
                }

                AcdbInspectorModuleNode(
                    key = "$fileName:dev:$devId:0x${mid.toString(16)}",
                    moduleId = mid,
                    instanceId = 0u,
                    moduleName = modName,
                    isVendorCustom = isVendor,
                    parameters = paramNodes,
                )
            }

            val devSearch = buildString {
                append(first.deviceName).append(' ')
                append(devId).append(' ')
                append(fileName).append(' ')
                tables.forEach { append(it.name).append(' ') }
                for (m in moduleNodes) {
                    append(m.moduleName).append(' ')
                    append(m.moduleHexId).append(' ')
                    append("0x").append(m.moduleId.toString(16)).append(' ')
                    for (p in m.parameters) {
                        append(p.paramName).append(' ')
                        append(p.paramHexId).append(' ')
                        append("0x").append(p.paramId.toString(16)).append(' ')
                        if (p.keyVectorFormatted.isNotEmpty()) append(p.keyVectorFormatted).append(' ')
                    }
                }
            }.lowercase()

            outDevices += AcdbInspectorLegacyDeviceNode(
                key = "$fileName:dev:$devId",
                sourcePath = sourcePath,
                sourceFileName = fileName,
                deviceId = devId,
                deviceName = first.deviceName,
                tractCategory = first.tractCategory,
                tables = tables,
                sampleRatesHz = rates,
                modules = moduleNodes,
                totalParamCount = moduleNodes.sumOf { it.parameters.size },
                searchTextLower = devSearch,
            )
        }
    }

    private fun detectAudioReachEnableState(
        paramId: UInt,
        paramName: String,
        bytes: ByteArray,
        decoded: DecodedAcdbParam,
    ): Pair<Boolean, Boolean?> {
        if (paramId == AcdbKeyCatalog.PID_VOL_CTRL_MASTER_MUTE) {
            return false to null
        }
        return when (decoded) {
            is DecodedAcdbParam.ModuleEnable -> true to decoded.enabled
            is DecodedAcdbParam.MsiirEnable -> true to decoded.config.entries.any { it.enabled }
            else -> {
                if ((bytes.size == 2 || bytes.size == 4) && paramName.contains("ENABLE", ignoreCase = true)) {
                    val en = runCatching { ModuleEnableCodec.decode(bytes) }.getOrNull()
                    if (en != null) true to en else false to null
                } else {
                    false to null
                }
            }
        }
    }

    private fun detectLegacyEnableState(
        paramName: String,
        bytes: ByteArray,
        decoded: DecodedAcdbParam,
    ): Pair<Boolean, Boolean?> = when (decoded) {
        is DecodedAcdbParam.ModuleEnable -> true to decoded.enabled
        else -> {
            if ((bytes.size == 2 || bytes.size == 4) && paramName.contains("ENABLE", ignoreCase = true)) {
                val en = runCatching { ModuleEnableCodec.decode(bytes) }.getOrNull()
                if (en != null) true to en else false to null
            } else {
                false to null
            }
        }
    }

    private fun decodeSummaryForBytes(param: AcdbInspectorParamNode, bytes: ByteArray): String =
        if (param.generation == AcdbGeneration.AUDIO_REACH) {
            AcdbCodecRegistry.decodeAudioReachByIds(param.moduleId, param.paramId, bytes, includeRawHex = false).summaryText()
        } else {
            AcdbCodecRegistry.decodeLegacyByIds(param.moduleId, param.paramId, bytes, includeRawHex = false).summaryText()
        }

    private fun matchesParamNode(
        target: AcdbTargetSelector,
        param: AcdbInspectorParamNode,
    ): Boolean {
        if (!target.matchesFilePath(param.sourcePath) && !target.matchesFilePath(param.sourceFileName)) {
            return false
        }
        return if (param.generation == AcdbGeneration.AUDIO_REACH) {
            val isMtluSyncedPreview = target.syncRuntimeModuleTags &&
                target.calDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                param.calDomain == AudioReachCalDomain.MODULE_TAG_TKV
            if (target.calDomain != null && param.calDomain != target.calDomain && !isMtluSyncedPreview) return false
            if (target.subgraphIds.isNotEmpty() && param.subgraphId !in target.subgraphIds) return false
            if (target.secondarySubgraphId != null && param.secondarySubgraphId != target.secondarySubgraphId) {
                return false
            }
            if (target.instanceIds.isNotEmpty() && param.instanceId !in target.instanceIds) return false
            if (target.moduleIds.isNotEmpty() && param.moduleId !in target.moduleIds) return false
            if (target.paramIds.isNotEmpty() && param.paramId !in target.paramIds) return false
            if (isMtluSyncedPreview) {
                val constrained = LinkedHashMap<UInt, UInt>()
                target.exactKeyVector?.forEach { constrained[it.keyId] = it.valueId }
                target.requiredKeys.forEach { constrained[it.keyId] = it.valueId }
                if (param.keyVector.any { kv -> constrained[kv.keyId]?.let { it != kv.valueId } == true }) {
                    return false
                }
            } else {
                if (target.exactKeyVector != null && param.keyVector != target.exactKeyVector) return false
                if (target.requiredKeys.isNotEmpty() && !target.requiredKeys.all { it in param.keyVector }) {
                    return false
                }
            }
            if (target.sampleRatesHz.isNotEmpty()) {
                val sr = param.sampleRateHz
                if (sr == null || sr !in target.sampleRatesHz) return false
            }
            if (target.tractCategories.isNotEmpty()) {
                param.tractCategories.any { it in target.tractCategories }
            } else if (target.subgraphIds.isEmpty() && target.excludeFeedbackAndCaptureWhenUnspecified) {
                param.tractCategories.isEmpty() || !param.tractCategories.all { it in PROTECTED_NON_PLAYBACK_TRACTS }
            } else {
                true
            }
        } else {
            if (target.legacyTables.isNotEmpty() && param.legacyTable !in target.legacyTables) return false
            if (target.legacyDeviceIds.isNotEmpty() && param.legacyDeviceId !in target.legacyDeviceIds) return false
            if (target.legacySecondaryDeviceId != null && param.legacySecondaryDeviceId != target.legacySecondaryDeviceId) {
                return false
            }
            if (target.instanceIds.isNotEmpty() && param.instanceId !in target.instanceIds) return false
            if (target.moduleIds.isNotEmpty() && param.moduleId !in target.moduleIds) return false
            if (target.paramIds.isNotEmpty() && param.paramId !in target.paramIds) return false
            if (target.sampleRatesHz.isNotEmpty()) {
                val sr = param.sampleRateHz
                if (sr == null || sr !in target.sampleRatesHz) return false
            }
            if (target.legacyAppTypes.isNotEmpty()) {
                val app = param.legacyAppType
                if (app == null || app !in target.legacyAppTypes) return false
            }
            if (target.legacyVolumeSteps.isNotEmpty()) {
                val vs = param.legacyVolumeStep
                if (vs == null || vs !in target.legacyVolumeSteps) return false
            }
            if (target.tractCategories.isNotEmpty()) {
                param.tractCategories.any { it in target.tractCategories }
            } else if (target.legacyDeviceIds.isEmpty() && target.excludeFeedbackAndCaptureWhenUnspecified) {
                param.tractCategories.isEmpty() || !param.tractCategories.all { it in PROTECTED_NON_PLAYBACK_TRACTS }
            } else {
                true
            }
        }
    }

    private fun deterministicOpId(
        prefix: String,
        param: AcdbInspectorParamNode,
        exactKeyOrRateScope: Boolean,
    ): String {
        val fileSlug = param.sourceFileName
            .removeSuffix(".acdb")
            .lowercase()
            .replace(Regex("""[^a-z0-9]+"""), "_")
            .trim('_')
        return if (param.generation == AcdbGeneration.AUDIO_REACH) {
            val dom = param.domainShortBadge.lowercase()
            val kvPart = if (exactKeyOrRateScope && param.keyVector.isNotEmpty()) {
                "_" + param.keyVector.joinToString("_") { "${it.keyId.toString(16)}_${it.valueId.toString(16)}" }
            } else if (exactKeyOrRateScope) {
                "_def"
            } else {
                "_allckv"
            }
            val secPart = if (param.calDomain == AudioReachCalDomain.SUBGRAPH_CONNECTION && param.secondarySubgraphId != 0u) {
                "_s${param.secondarySubgraphId.toString(16)}"
            } else {
                ""
            }
            "${prefix}_${fileSlug}_${dom}_sg${param.subgraphId.toString(16)}${secPart}_i${param.instanceId.toString(16)}_p${param.paramId.toString(16)}$kvPart"
        } else {
            val tbl = param.legacyTable?.name?.substringBefore('_')?.lowercase() ?: "cal"
            val scopePart = if (exactKeyOrRateScope) {
                buildString {
                    param.sampleRateHz?.let { append("_r$it") }
                    param.legacyAppType?.let { append("_a$it") }
                    param.legacyVolumeStep?.let { append("_v$it") }
                    param.legacySecondaryDeviceId?.let { append("_d2_$it") }
                    if (isEmpty()) append("_def")
                }
            } else {
                "_all"
            }
            val iidPart = if (param.legacyTable?.hasInstanceId == true || param.instanceId != 0u) {
                "_i${param.instanceId.toString(16)}"
            } else {
                ""
            }
            "${prefix}_${fileSlug}_${tbl}_dev${param.legacyDeviceId}_m${param.moduleId.toString(16)}${iidPart}_p${param.paramId.toString(16)}$scopePart"
        }
    }
}
