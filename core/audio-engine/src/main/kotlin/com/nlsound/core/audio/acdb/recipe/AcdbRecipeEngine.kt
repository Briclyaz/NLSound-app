package com.nlsound.core.audio.acdb.recipe

import com.nlsound.core.audio.acdb.AcdbContainerParser
import com.nlsound.core.audio.acdb.AcdbContainerRebuilder
import com.nlsound.core.audio.acdb.AcdbExternalDictionary
import com.nlsound.core.audio.acdb.AcdbGeneration
import com.nlsound.core.audio.acdb.AcdbKeyCatalog
import com.nlsound.core.audio.acdb.AcdbKeyVal
import com.nlsound.core.audio.acdb.AcdbParseResult
import com.nlsound.core.audio.acdb.AcdbPureKotlinVerifier
import com.nlsound.core.audio.acdb.AcdbRebuildStats
import com.nlsound.core.audio.acdb.AcdbRowScopedEdit
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.AudioReachCalDomain
import com.nlsound.core.audio.acdb.AudioReachDatabase
import com.nlsound.core.audio.acdb.AudioReachParamRecord
import com.nlsound.core.audio.acdb.LegacyPlatformDictionary
import com.nlsound.core.audio.acdb.LegacyParamRecord
import com.nlsound.core.audio.acdb.LegacyQcmsnddbDatabase
import com.nlsound.core.audio.acdb.ParsedAcdbContainer
import com.nlsound.core.audio.acdb.codec.AcdbAigConfig
import com.nlsound.core.audio.acdb.codec.AcdbChannelMask
import com.nlsound.core.audio.acdb.codec.AcdbCrossGraphCloner
import com.nlsound.core.audio.acdb.codec.AcdbDspFixedPoint
import com.nlsound.core.audio.acdb.codec.AcdbLimiterConfig
import com.nlsound.core.audio.acdb.codec.AcdbPbeCodec
import com.nlsound.core.audio.acdb.codec.AcdbTypedBlobCodec
import com.nlsound.core.audio.acdb.codec.AcdbVolumeCurveMath
import com.nlsound.core.audio.acdb.codec.AudioReachDrcConfig
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCodec
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcConfig
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCrossoverCodec
import com.nlsound.core.audio.acdb.codec.AudioReachSpDynamicConfigCodec
import com.nlsound.core.audio.acdb.codec.AudioReachSpLayout
import com.nlsound.core.audio.acdb.codec.AudioReachSpStaticConfigCodec
import com.nlsound.core.audio.acdb.codec.BassBoostCodec
import com.nlsound.core.audio.acdb.codec.BiquadDspMath
import com.nlsound.core.audio.acdb.codec.ChMixerCoeffCodec
import com.nlsound.core.audio.acdb.codec.IirResamplerOutCfgCodec
import com.nlsound.core.audio.acdb.codec.LegacyIirBiquadCodec
import com.nlsound.core.audio.acdb.codec.LegacyMbdrcCodec
import com.nlsound.core.audio.acdb.codec.LegacyMbdrcConfig
import com.nlsound.core.audio.acdb.codec.LegacyMsiirBiquadCodec
import com.nlsound.core.audio.acdb.codec.LegacyMsiirEnableCodec
import com.nlsound.core.audio.acdb.codec.LegacyMsiirPregainCodec
import com.nlsound.core.audio.acdb.codec.LegacyResamplerModeConfig
import com.nlsound.core.audio.acdb.codec.SoftPauseRampParams
import com.nlsound.core.audio.acdb.codec.MbdrcSubbandConfig
import com.nlsound.core.audio.acdb.codec.MfcMediaFormatCodec
import com.nlsound.core.audio.acdb.codec.MfcResamplerConfig
import com.nlsound.core.audio.acdb.codec.ModuleEnableCodec
import com.nlsound.core.audio.acdb.codec.MsiirBiquadCodec
import com.nlsound.core.audio.acdb.codec.MsiirEnableCodec
import com.nlsound.core.audio.acdb.codec.MsiirPregainCodec
import com.nlsound.core.audio.acdb.codec.PoplessEqBand
import com.nlsound.core.audio.acdb.codec.PoplessEqCodec
import com.nlsound.core.audio.acdb.codec.PoplessEqConfig
import com.nlsound.core.audio.acdb.codec.Q13GainCodec
import com.nlsound.core.audio.acdb.codec.Q13StereoGainConfig
import com.nlsound.core.audio.acdb.codec.QualcommFixedPointBiquad
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.codec.SalLimiterCodec
import com.nlsound.core.audio.acdb.codec.SpV2AcmConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2ExcursionConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2HpfConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2StaticConfigCodec
import com.nlsound.core.audio.acdb.codec.SpV2ThermalConfigCodec
import com.nlsound.core.audio.acdb.codec.SalLimiterStaticConfig
import com.nlsound.core.audio.acdb.codec.VolCtrlMultichannelGainCodec
import com.nlsound.core.audio.acdb.codec.VolCtrlMultichannelMuteCodec
import com.nlsound.core.audio.acdb.codec.VolCtrlRampParams
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
data class AcdbOperationExecutionReport(
    val operationIndex: Int,
    val operationId: String,
    val matchedPrimaryRecords: Int,
    val modifiedPrimaryRecords: Int,
    val synchronizedMtluRecords: Int,
    val notes: List<String> = emptyList(),
)

sealed interface AcdbRecipeApplyOutcome {
    data class Applied(
        val sourcePath: String,
        val generation: AcdbGeneration,
        val patchedBytes: ByteArray,
        val modified: Boolean,
        val rebuildStats: AcdbRebuildStats,
        val operationReports: List<AcdbOperationExecutionReport>,
        val warnings: List<String>,
    ) : AcdbRecipeApplyOutcome

    /** Non-calibration `.acdb` sidecars (e.g. Legacy `adsp_avs_config.acdb` topology table or `.qwsp`). */
    data class SkippedUnsupportedSidecar(
        val sourcePath: String,
        val reason: String,
    ) : AcdbRecipeApplyOutcome

    data class Failed(
        val sourcePath: String,
        val error: String,
    ) : AcdbRecipeApplyOutcome
}

/**
 * Stateless, deterministic compiler & executor that evaluates an [AcdbPatchRecipe] against clean
 * factory `.acdb` bytes (Tier 1 AudioReach `ACDB` or Tier 2 Legacy `QCMSNDDB`), composing
 * multi-step DSP edits in memory per calibration pointer before emitting a single Copy-on-Write
 * container via [AcdbContainerRebuilder] and verifying structural integrity with [AcdbPureKotlinVerifier].
 */
object AcdbRecipeEngine {

    private val PROTECTED_NON_PLAYBACK_TRACTS: Set<AcdbTractCategory> = setOf(
        AcdbTractCategory.CAPTURE_MIC,
        AcdbTractCategory.SPEAKER_FEEDBACK_VI,
        AcdbTractCategory.ULTRASOUND,
        AcdbTractCategory.HAPTICS,
    )

    private val GRAPH_ROUTING_KEYS: Set<UInt> = setOf(
        AcdbKeyCatalog.KEY_STREAM_RX,
        AcdbKeyCatalog.KEY_DEVICE_RX,
        AcdbKeyCatalog.KEY_DEVICE_TX,
        AcdbKeyCatalog.KEY_DEVICE_PP_RX,
        AcdbKeyCatalog.KEY_DEVICE_PP_TX,
        AcdbKeyCatalog.KEY_STREAM_PP_RX,
        AcdbKeyCatalog.KEY_STREAM_TX,
    )

    private val KNOWN_AUDIO_REACH_ENABLE_PIDS: Set<UInt> = setOf(
        AcdbKeyCatalog.PID_MODULE_ENABLE,
        AcdbKeyCatalog.PID_SAL_LIMITER_ENABLE,
        0x10013D11u, // Awinic SKTune RX Enable
        0x10013D14u, // Awinic SKTune Sub-Enable
    )

    private val KNOWN_LEGACY_ENABLE_PIDS: Set<UInt> = setOf(
        AcdbKeyCatalog.LEGACY_PID_SP_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_AIG_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_BASS_BOOST_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_VIRTUALIZER_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_REVERB_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_MBDRC_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_PBE_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_IIR_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_IIR_AUX_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_VOICE_MOD_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_MAIN_ENABLE,
        AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_CFG1_ENABLE,
    )

    fun applyToBytes(
        stockBytes: ByteArray,
        recipe: AcdbPatchRecipe,
        sourcePath: String = "",
        audioReachDictionary: AcdbExternalDictionary = AcdbExternalDictionary(),
        legacyDictionary: LegacyPlatformDictionary = LegacyPlatformDictionary(),
    ): AcdbRecipeApplyOutcome {
        val activeOps = recipe.enabledOperations.filter { it.target.matchesFilePath(sourcePath) }
        val explicitlyTargetedFile = recipe.enabledOperations.any {
            !it.target.fileNameSuffix.isNullOrBlank() && it.target.matchesFilePath(sourcePath)
        }

        val parsed = AcdbContainerParser.parse(
            bytes = stockBytes,
            sourcePath = sourcePath,
            audioReachDictionary = audioReachDictionary,
            legacyDictionary = legacyDictionary,
        )
        val container = when (parsed) {
            is AcdbParseResult.Success -> parsed.container
            is AcdbParseResult.UnsupportedFormat -> {
                return if (explicitlyTargetedFile) {
                    AcdbRecipeApplyOutcome.Failed(sourcePath, parsed.reason)
                } else {
                    AcdbRecipeApplyOutcome.SkippedUnsupportedSidecar(sourcePath, parsed.reason)
                }
            }
            is AcdbParseResult.ZeroedEmptyFile -> {
                return AcdbRecipeApplyOutcome.Failed(
                    sourcePath,
                    "Stock baseline ACDB file is empty/zeroed; cannot synthesize declarative DSP calibration",
                )
            }
            is AcdbParseResult.CorruptedContainer -> {
                return AcdbRecipeApplyOutcome.Failed(sourcePath, parsed.reason)
            }
        }

        if (activeOps.isEmpty()) {
            val noop = AcdbContainerRebuilder.rebuild(stockBytes, emptyList())
            return AcdbRecipeApplyOutcome.Applied(
                sourcePath = sourcePath,
                generation = container.generation,
                patchedBytes = noop.bytes,
                modified = false,
                rebuildStats = noop.stats,
                operationReports = emptyList(),
                warnings = emptyList(),
            )
        }

        val warnings = mutableListOf<String>()
        val reports = mutableListOf<AcdbOperationExecutionReport>()

        val rebuildResult = when (container) {
            is ParsedAcdbContainer.AudioReach ->
                executeOnAudioReach(container.db, activeOps, reports, warnings)
            is ParsedAcdbContainer.LegacyQcmsnddb ->
                executeOnLegacy(container.db, activeOps, reports, warnings)
        }

        val modified = rebuildResult.stats.appliedDotUpdateCount > 0 &&
            !rebuildResult.bytes.contentEquals(stockBytes)

        if (modified) {
            val verify = AcdbPureKotlinVerifier.verifyBytes(rebuildResult.bytes, sourcePath)
            if (!verify.ok) {
                return AcdbRecipeApplyOutcome.Failed(
                    sourcePath = sourcePath,
                    error = "Post-rebuild ACDB structural verification failed: ${verify.error}",
                )
            }
        }

        return AcdbRecipeApplyOutcome.Applied(
            sourcePath = sourcePath,
            generation = container.generation,
            patchedBytes = rebuildResult.bytes,
            modified = modified,
            rebuildStats = rebuildResult.stats,
            operationReports = reports,
            warnings = warnings,
        )
    }

    // ========================================================================
    // Tier 1: AudioReach Execution
    // ========================================================================

    private class AudioReachGraphIndex(val db: AudioReachDatabase) {
        val partition: AcdbKeyCatalog.AudioReachSubgraphPartition = AcdbKeyCatalog.partitionAudioReachSubgraphs(db)
        val subgraphsByCategory: Map<AcdbTractCategory, Set<UInt>> = partition.allSubgraphsByCategory
        val allowedGkvValuesByCategory: Map<AcdbTractCategory, Map<UInt, Set<UInt>>>
        val allKnownGkvValuesByKey: Map<UInt, Set<UInt>>

        init {
            val kvByCat = HashMap<AcdbTractCategory, HashMap<UInt, LinkedHashSet<UInt>>>()
            val globalKv = HashMap<UInt, LinkedHashSet<UInt>>()

            for (g in db.graphs) {
                val catMap = kvByCat.getOrPut(g.tractCategory) { HashMap() }
                for (kv in g.gkv) {
                    if (kv.keyId in GRAPH_ROUTING_KEYS) {
                        catMap.getOrPut(kv.keyId) { LinkedHashSet() }.add(kv.valueId)
                        globalKv.getOrPut(kv.keyId) { LinkedHashSet() }.add(kv.valueId)
                    }
                }
            }
            allowedGkvValuesByCategory = kvByCat
            allKnownGkvValuesByKey = globalKv
        }

        fun allowedSubgraphsFor(target: AcdbTargetSelector): Set<UInt> {
            val allowed = LinkedHashSet<UInt>()
            when (target.ppScope) {
                AcdbPpScope.DEVICE_PP_ONLY -> {
                    for (cat in target.tractCategories) {
                        partition.exclusiveDeviceSubgraphsByCategory[cat]?.let { allowed.addAll(it) }
                    }
                }

                AcdbPpScope.STREAM_PP_SHARED -> {
                    for (cat in target.tractCategories) {
                        val catSgs = partition.cleanRxSubgraphsByCategory[cat]
                            ?: partition.allSubgraphsByCategory[cat]
                            ?: emptySet()
                        for (sg in catSgs) {
                            if (sg in partition.sharedStreamSubgraphs) allowed += sg
                        }
                    }
                    if (target.tractCategories.isEmpty()) {
                        allowed.addAll(partition.sharedStreamSubgraphs)
                    }
                }

                AcdbPpScope.ALL -> {
                    for (cat in target.tractCategories) {
                        val catSgs = if (cat in AcdbKeyCatalog.PLAYBACK_OUTPUT_TRACTS) {
                            partition.cleanRxSubgraphsByCategory[cat].orEmpty()
                        } else {
                            partition.allSubgraphsByCategory[cat].orEmpty()
                        }
                        allowed.addAll(catSgs)
                    }
                }
            }
            return allowed
        }

        fun matchesTractFilter(rec: AudioReachParamRecord, target: AcdbTargetSelector): Boolean {
            val hasExplicitSubgraph = target.subgraphIds.isNotEmpty()
            if (hasExplicitSubgraph) {
                return true
            }
            if (target.tractCategories.isEmpty()) {
                if (target.ppScope == AcdbPpScope.STREAM_PP_SHARED && rec.subgraphId !in partition.sharedStreamSubgraphs) {
                    return false
                }
                if (!target.excludeFeedbackAndCaptureWhenUnspecified) {
                    return true
                }
                // Exclude subgraphs belonging exclusively to mic capture / SmartPA VI feedback / ultrasound
                val inProtected = PROTECTED_NON_PLAYBACK_TRACTS.any { cat ->
                    subgraphsByCategory[cat]?.contains(rec.subgraphId) == true
                }
                if (!inProtected) return true
                val alsoInCleanPlayback = AcdbKeyCatalog.PLAYBACK_OUTPUT_TRACTS.any { cat ->
                    partition.cleanRxSubgraphsByCategory[cat]?.contains(rec.subgraphId) == true
                }
                return alsoInCleanPlayback
            }

            val allowedSubgraphs = allowedSubgraphsFor(target)
            val sgMatches = rec.subgraphId in allowedSubgraphs ||
                (rec.domain == AudioReachCalDomain.SUBGRAPH_CONNECTION && rec.secondaryId in allowedSubgraphs)
            if (!sgMatches) return false

            // If subgraph is shared across multiple tracts and CKV specifies a routing key (e.g. DeviceRX / DevicePP_RX),
            // skip slices whose routing value belongs strictly to another tract.
            for (kv in rec.keyVector) {
                if (kv.keyId !in GRAPH_ROUTING_KEYS) continue
                val knownAnywhere = allKnownGkvValuesByKey[kv.keyId] ?: continue
                if (kv.valueId !in knownAnywhere) continue
                val allowedForTargets = target.tractCategories.any { cat ->
                    allowedGkvValuesByCategory[cat]?.get(kv.keyId)?.contains(kv.valueId) == true
                }
                val anyCatDefinesKey = target.tractCategories.any { cat ->
                    !allowedGkvValuesByCategory[cat]?.get(kv.keyId).isNullOrEmpty()
                }
                if (anyCatDefinesKey && !allowedForTargets) return false
            }
            return true
        }
    }

    private fun executeOnAudioReach(
        db: AudioReachDatabase,
        entries: List<AcdbRecipeOperationEntry>,
        reports: MutableList<AcdbOperationExecutionReport>,
        warnings: MutableList<String>,
    ) = run {
        val index = AudioReachGraphIndex(db)
        val workingByRowSlot = LinkedHashMap<Pair<Int, Int>, AcdbRowScopedEdit>()
        val totalSyncedMtluRows = LinkedHashSet<Pair<Int, Int>>()
        var clonedMtluSyncCount = 0

        fun currentPayload(rec: AudioReachParamRecord): ByteArray =
            workingByRowSlot[rec.rowSlotKey]?.newPayload ?: db.readPayload(rec)

        val mtluBySubgraphInstancePid: Map<Triple<UInt, UInt, UInt>, List<AudioReachParamRecord>> =
            db.parameters
                .filter { it.domain == AudioReachCalDomain.MODULE_TAG_TKV }
                .groupBy { Triple(it.subgraphId, it.instanceId, it.paramId) }

        entries.forEachIndexed { idx, entry ->
            val target = entry.target
            val op = entry.operation
            val notes = mutableListOf<String>()
            var matchedCount = 0
            var modifiedCount = 0
            val opSyncedMtlu = LinkedHashSet<Pair<Int, Int>>()
            val opVisitedRowSlots = HashSet<Pair<Int, Int>>()

            if (op is AcdbRecipeOperation.CrossGraphClone) {
                var opClonedMtlu = 0
                if (op.sourceSubgraphId != 0u && op.targetSubgraphId != 0u) {
                    val patches = AcdbCrossGraphCloner.cloneAudioReachInstanceParams(
                        db = db,
                        sourceSubgraphId = op.sourceSubgraphId,
                        sourceInstanceId = op.sourceInstanceId,
                        targetSubgraphId = op.targetSubgraphId,
                        targetInstanceId = op.targetInstanceId,
                        paramIdsFilter = op.paramIdsFilter.takeIf { it.isNotEmpty() },
                        domain = target.calDomain ?: AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
                        matchSampleRateFromCkv = op.matchSampleRateFromCkv,
                        syncRuntimeModuleTags = target.syncRuntimeModuleTags,
                        sourceExactKeyVector = op.sourceExactKeyVector,
                    )
                    val (rowEdits, mtluCount) = AcdbContainerRebuilder.resolveAudioReachRowScopedEdits(db, patches)
                    matchedCount = patches.size
                    opClonedMtlu = mtluCount
                    clonedMtluSyncCount += mtluCount
                    for (edit in rowEdits) {
                        workingByRowSlot[edit.rowSlotKey] = edit
                        modifiedCount++
                    }
                    notes += "Cloned ${patches.size} PID group(s), synced $mtluCount MTLU slot(s)"
                }
                reports += AcdbOperationExecutionReport(
                    operationIndex = idx,
                    operationId = entry.id.ifBlank { "op_$idx" },
                    matchedPrimaryRecords = matchedCount,
                    modifiedPrimaryRecords = modifiedCount,
                    synchronizedMtluRecords = opClonedMtlu,
                    notes = notes,
                )
                return@forEachIndexed
            }

            // Single-cascade EQ guard: when no explicit moduleIds/paramIds filter is set and matched subgraphs
            // already contain DevicePP MSIIR, skip StreamPP POPLESS_EQUALIZER on graphs that pass through MSIIR
            // so the biquad response is never applied twice in series.
            val skipPoplessSubgraphsForEq: Set<UInt> = if (
                op is AcdbRecipeOperation.ParametricIirEq &&
                target.moduleIds.isEmpty() &&
                target.paramIds.isEmpty()
            ) {
                val msiirSubgraphs = db.parameters.asSequence()
                    .filter { rec ->
                        rec.moduleId == AcdbKeyCatalog.MID_MSIIR &&
                            matchesAudioReachSelector(rec, target, index)
                    }
                    .map { it.subgraphId }
                    .toSet()
                if (msiirSubgraphs.isEmpty()) {
                    emptySet()
                } else {
                    val poplessSubgraphs = db.parameters.asSequence()
                        .filter { rec ->
                            rec.moduleId == AcdbKeyCatalog.MID_POPLESS_EQUALIZER &&
                                matchesAudioReachSelector(rec, target, index)
                        }
                        .map { it.subgraphId }
                        .toSet()
                    // Skip any POPLESS subgraph that co-occurs in a graph with a matched MSIIR subgraph (or all POPLESS if same tract)
                    poplessSubgraphs.filterTo(HashSet()) { popSg ->
                        popSg in msiirSubgraphs ||
                            db.graphs.any { g -> popSg in g.subgraphIds && g.subgraphIds.any { it in msiirSubgraphs } } ||
                            target.tractCategories.isNotEmpty()
                    }
                }
            } else {
                emptySet()
            }

            // Pre-index volume curve mid-lift deltas and subgraphs having VOL_CTRL_MULTICHANNEL_GAIN
            // (so stereoBalanceDb never double-attenuates both VOL_CTRL and CHMIXER in the same subgraph).
            val volMidLiftDeltaBySlot: Map<Pair<Int, Int>, Double> =
                if (op is AcdbRecipeOperation.GainAndVolCtrlTune &&
                    op.volumeCurveMidLiftDb != null &&
                    abs(op.volumeCurveMidLiftDb) >= 0.05
                ) {
                    buildAudioReachVolumeMidLiftMap(
                        db = db,
                        target = target,
                        index = index,
                        midLiftDb = op.volumeCurveMidLiftDb,
                        readCurrentPayload = ::currentPayload,
                    )
                } else {
                    emptyMap()
                }

            val volMultichannelSubgraphs: Set<UInt> =
                if (op is AcdbRecipeOperation.GainAndVolCtrlTune &&
                    op.stereoBalanceDb != null &&
                    abs(op.stereoBalanceDb) >= 0.05
                ) {
                    db.parameters.asSequence()
                        .filter { rec ->
                            (rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN ||
                                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2) &&
                                matchesAudioReachSelector(rec, target, index)
                        }
                        .map { it.subgraphId }
                        .toSet()
                } else {
                    emptySet()
                }

            val preferredGainPidBySubgraph: Map<UInt, UInt> =
                if (op is AcdbRecipeOperation.GainAndVolCtrlTune &&
                    (op.gainDb != null || op.gainDeltaDb != null) &&
                    target.moduleIds.isEmpty() &&
                    target.paramIds.isEmpty()
                ) {
                    val priority = listOf(
                        AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2,
                        AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN,
                        AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN,
                        AcdbKeyCatalog.PID_GAIN_MODULE_GAIN,
                        AcdbKeyCatalog.PID_GAIN,
                    )
                    val gainPids = priority.toSet()
                    db.parameters.asSequence()
                        .filter { rec ->
                            rec.paramId in gainPids &&
                                matchesAudioReachSelector(rec, target, index)
                        }
                        .groupBy { it.subgraphId }
                        .mapValues { (_, recs) ->
                            val pids = recs.map { it.paramId }.toSet()
                            priority.firstOrNull { it in pids } ?: recs.first().paramId
                        }
                } else {
                    emptyMap()
                }

            val allowMultiChannelMfcBus = target.subgraphIds.isNotEmpty() || target.instanceIds.isNotEmpty()

            for (rec in db.parameters) {
                if (!matchesAudioReachSelector(rec, target, index)) continue
                if (!isOperationCandidateForAudioReach(op, rec, target)) continue
                if (rec.moduleId == AcdbKeyCatalog.MID_POPLESS_EQUALIZER && rec.subgraphId in skipPoplessSubgraphsForEq) {
                    continue
                }
                if (rec.paramId == AcdbKeyCatalog.PID_CHMIXER_COEFF && rec.subgraphId in volMultichannelSubgraphs) {
                    continue
                }
                val prefGainPid = preferredGainPidBySubgraph[rec.subgraphId]
                if (prefGainPid != null &&
                    rec.paramId != prefGainPid &&
                    rec.paramId in AUDIO_REACH_GAIN_VALUE_PIDS
                ) {
                    continue
                }
                matchedCount++

                val alreadyVisitedPrimary = !opVisitedRowSlots.add(rec.rowSlotKey)
                val prevBytes = currentPayload(rec)
                val nextBytes = if (alreadyVisitedPrimary) {
                    prevBytes
                } else {
                    transformAudioReachPayload(
                        op = op,
                        rec = rec,
                        payload = prevBytes,
                        channelSelector = target.channelSelector,
                        warnings = warnings,
                        extraStepLiftDb = volMidLiftDeltaBySlot[rec.rowSlotKey] ?: 0.0,
                        allowMultiChannelMfcBus = allowMultiChannelMfcBus,
                    )
                }
                if (!alreadyVisitedPrimary && nextBytes != null && !nextBytes.contentEquals(prevBytes)) {
                    workingByRowSlot[rec.rowSlotKey] = AcdbRowScopedEdit.fromAudioReach(rec, nextBytes)
                    modifiedCount++
                }

                // Lockstep MTLU (MODULE_TAG_TKV) transform so runtime orientation/speaker-mode tags stay consistent
                // (guarded by opVisitedRowSlots so multi-rate CKV rows never double-apply delta/append transforms!)
                val shouldSyncMtlu = target.syncRuntimeModuleTags &&
                    rec.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                    target.calDomain != AudioReachCalDomain.MODULE_TAG_TKV
                if (shouldSyncMtlu) {
                    val constrainedKeys = buildConstrainedKeyMap(rec, target)
                    val candidates = mtluBySubgraphInstancePid[Triple(rec.subgraphId, rec.instanceId, rec.paramId)].orEmpty()
                    for (tkvRec in candidates) {
                        val conflict = tkvRec.keyVector.any { kv ->
                            val expected = constrainedKeys[kv.keyId]
                            expected != null && expected != kv.valueId
                        }
                        if (conflict) continue
                        if (!opVisitedRowSlots.add(tkvRec.rowSlotKey)) continue
                        val tkvPrev = currentPayload(tkvRec)
                        val tkvNext = transformAudioReachPayload(
                            op = op,
                            rec = tkvRec,
                            payload = tkvPrev,
                            channelSelector = target.channelSelector,
                            warnings = warnings,
                            extraStepLiftDb = volMidLiftDeltaBySlot[tkvRec.rowSlotKey] ?: 0.0,
                            allowMultiChannelMfcBus = allowMultiChannelMfcBus,
                        )
                        if (tkvNext != null && !tkvNext.contentEquals(tkvPrev)) {
                            workingByRowSlot[tkvRec.rowSlotKey] = AcdbRowScopedEdit.fromAudioReach(tkvRec, tkvNext)
                            opSyncedMtlu += tkvRec.rowSlotKey
                            totalSyncedMtluRows += tkvRec.rowSlotKey
                        }
                    }
                }
            }

            // Also cover standalone MTLU-only records (no CDLU counterpart, e.g. runtime-only TKV MFC/effect tags)
            if (target.syncRuntimeModuleTags && target.calDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST) {
                val mtluTarget = target.copy(calDomain = AudioReachCalDomain.MODULE_TAG_TKV)
                for (tkvRec in db.parameters) {
                    if (tkvRec.domain != AudioReachCalDomain.MODULE_TAG_TKV) continue
                    if (tkvRec.rowSlotKey in opVisitedRowSlots) continue
                    if (!matchesAudioReachSelector(tkvRec, mtluTarget, index)) continue
                    if (!isOperationCandidateForAudioReach(op, tkvRec, mtluTarget)) continue
                    if (tkvRec.moduleId == AcdbKeyCatalog.MID_POPLESS_EQUALIZER && tkvRec.subgraphId in skipPoplessSubgraphsForEq) {
                        continue
                    }
                    if (tkvRec.paramId == AcdbKeyCatalog.PID_CHMIXER_COEFF && tkvRec.subgraphId in volMultichannelSubgraphs) {
                        continue
                    }
                    val tkvPrefGainPid = preferredGainPidBySubgraph[tkvRec.subgraphId]
                    if (tkvPrefGainPid != null &&
                        tkvRec.paramId != tkvPrefGainPid &&
                        tkvRec.paramId in AUDIO_REACH_GAIN_VALUE_PIDS
                    ) {
                        continue
                    }
                    opVisitedRowSlots.add(tkvRec.rowSlotKey)
                    val tkvPrev = currentPayload(tkvRec)
                    val tkvNext = transformAudioReachPayload(
                        op = op,
                        rec = tkvRec,
                        payload = tkvPrev,
                        channelSelector = target.channelSelector,
                        warnings = warnings,
                        extraStepLiftDb = volMidLiftDeltaBySlot[tkvRec.rowSlotKey] ?: 0.0,
                        allowMultiChannelMfcBus = allowMultiChannelMfcBus,
                    )
                    if (tkvNext != null && !tkvNext.contentEquals(tkvPrev)) {
                        workingByRowSlot[tkvRec.rowSlotKey] = AcdbRowScopedEdit.fromAudioReach(tkvRec, tkvNext)
                        opSyncedMtlu += tkvRec.rowSlotKey
                        totalSyncedMtluRows += tkvRec.rowSlotKey
                    }
                }
            }

            reports += AcdbOperationExecutionReport(
                operationIndex = idx,
                operationId = entry.id.ifBlank { "op_$idx" },
                matchedPrimaryRecords = matchedCount,
                modifiedPrimaryRecords = modifiedCount,
                synchronizedMtluRecords = opSyncedMtlu.size,
                notes = notes,
            )
        }

        AcdbContainerRebuilder.rebuildAudioReachRowScoped(
            db = db,
            edits = workingByRowSlot.values.toList(),
            skipIdenticalPayloads = true,
            synchronizedMtluDotCount = totalSyncedMtluRows.size + clonedMtluSyncCount,
        )
    }

    private fun buildConstrainedKeyMap(
        rec: AudioReachParamRecord,
        target: AcdbTargetSelector,
    ): Map<UInt, UInt> {
        val map = LinkedHashMap<UInt, UInt>()
        target.exactKeyVector?.forEach { map[it.keyId] = it.valueId }
        target.requiredKeys.forEach { map[it.keyId] = it.valueId }
        rec.keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_SAMPLING_RATE }?.let {
            map[it.keyId] = it.valueId
        }
        return map
    }

    private fun matchesAudioReachSelector(
        rec: AudioReachParamRecord,
        target: AcdbTargetSelector,
        index: AudioReachGraphIndex,
    ): Boolean {
        if (target.calDomain != null && rec.domain != target.calDomain) {
            val allowVoiceVcpm = target.calDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                rec.domain == AudioReachCalDomain.VOICE_VCPM &&
                (AcdbTractCategory.HANDSET_VOICE in target.tractCategories ||
                    AcdbTractCategory.CAPTURE_MIC in target.tractCategories)
            if (!allowVoiceVcpm) return false
        }
        if (target.subgraphIds.isNotEmpty() && rec.subgraphId !in target.subgraphIds) return false
        if (target.secondarySubgraphId != null && rec.secondaryId != target.secondarySubgraphId) return false
        if (target.instanceIds.isNotEmpty() && rec.instanceId !in target.instanceIds) return false
        if (target.moduleIds.isNotEmpty() && rec.moduleId !in target.moduleIds) return false
        if (target.paramIds.isNotEmpty() && rec.paramId !in target.paramIds) return false
        if (target.exactKeyVector != null && rec.keyVector != target.exactKeyVector) return false
        if (target.requiredKeys.isNotEmpty() && !target.requiredKeys.all { it in rec.keyVector }) return false
        if (target.sampleRatesHz.isNotEmpty()) {
            val sr = rec.sampleRateHz
            if (sr == null || sr !in target.sampleRatesHz) return false
        }
        return index.matchesTractFilter(rec, target)
    }

    private fun isOperationCandidateForAudioReach(
        op: AcdbRecipeOperation,
        rec: AudioReachParamRecord,
        target: AcdbTargetSelector,
    ): Boolean = when (op) {
        is AcdbRecipeOperation.MbdrcBypass ->
            rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS ||
                rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS_V2 ||
                rec.paramId == AcdbKeyCatalog.PID_DRC_CONFIG ||
                (op.disableModuleEnableFlag &&
                    rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE &&
                    (rec.moduleId == AcdbKeyCatalog.MID_IIR_MBDRC || rec.moduleId == AcdbKeyCatalog.MID_DRC))

        is AcdbRecipeOperation.MbdrcTune ->
            rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS ||
                rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS_V2 ||
                rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS ||
                rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS_V2 ||
                rec.paramId == AcdbKeyCatalog.PID_DRC_CONFIG ||
                (rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE &&
                    (rec.moduleId == AcdbKeyCatalog.MID_IIR_MBDRC || rec.moduleId == AcdbKeyCatalog.MID_DRC))

        is AcdbRecipeOperation.SalLimiterTune ->
            rec.paramId == AcdbKeyCatalog.PID_SAL_LIMITER_ENABLE ||
                rec.paramId == AcdbKeyCatalog.PID_SAL_LIMITER_STATIC_CFG ||
                rec.paramId == AcdbKeyCatalog.PID_SAL_LIMITER_CFG ||
                rec.paramId == AcdbKeyCatalog.PID_SAL_OUTPUT_CFG ||
                (rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE && rec.moduleId == AcdbKeyCatalog.MID_SAL)

        is AcdbRecipeOperation.AigTune ->
            rec.paramId == AcdbKeyCatalog.PID_AIG_CONFIG ||
                (op.enabled != null && rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE && rec.moduleId == AcdbKeyCatalog.MID_AIG)

        is AcdbRecipeOperation.ParametricIirEq ->
            rec.paramId == AcdbKeyCatalog.PID_MSIIR_ENABLE ||
                rec.paramId == AcdbKeyCatalog.PID_MSIIR_ENABLE_V2 ||
                rec.paramId == AcdbKeyCatalog.PID_MSIIR_PREGAIN ||
                rec.paramId == AcdbKeyCatalog.PID_MSIIR_PREGAIN_V2 ||
                rec.paramId == AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS ||
                rec.paramId == AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS_V2 ||
                rec.paramId == AcdbKeyCatalog.PID_EQ_CONFIG ||
                (op.enabled != null && rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE &&
                    (rec.moduleId == AcdbKeyCatalog.MID_MSIIR || rec.moduleId == AcdbKeyCatalog.MID_POPLESS_EQUALIZER))

        is AcdbRecipeOperation.GainAndVolCtrlTune ->
            rec.paramId == AcdbKeyCatalog.PID_GAIN ||
                rec.paramId == AcdbKeyCatalog.PID_GAIN_MODULE_GAIN ||
                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN ||
                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MASTER_MUTE ||
                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN ||
                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2 ||
                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_MUTE ||
                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_MUTE_V2 ||
                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_GAIN_RAMP_PARAMETERS ||
                rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MUTE_RAMP_PARAMETERS ||
                ((op.softPauseRampUpMs != null || op.softPauseRampDownMs != null || op.softPauseRampCurve != null) &&
                    rec.paramId == AcdbKeyCatalog.PID_SOFT_PAUSE_RAMP_PARAMETERS) ||
                (op.stereoBalanceDb != null && abs(op.stereoBalanceDb) >= 0.05 &&
                    rec.paramId == AcdbKeyCatalog.PID_CHMIXER_COEFF) ||
                (op.muted != true &&
                    (op.gainDb != null || op.gainDeltaDb != null || op.volumeCurveMidLiftDb != null ||
                        op.stereoBalanceDb != null || op.rampPeriodMs != null ||
                        op.rampStepMicros != null || op.rampingCurve != null) &&
                    rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE &&
                    (rec.moduleId == AcdbKeyCatalog.MID_GAIN || rec.moduleId == AcdbKeyCatalog.MID_VOL_CTRL))

        is AcdbRecipeOperation.BassAndPbeTune ->
            rec.paramId == AcdbKeyCatalog.PID_PBE_CONFIG ||
                rec.paramId == AcdbKeyCatalog.PID_BASS_BOOST_MODE ||
                rec.paramId == AcdbKeyCatalog.PID_BASS_BOOST_STRENGTH ||
                rec.paramId == AcdbKeyCatalog.PID_VIRTUALIZER_STRENGTH ||
                rec.paramId == AcdbKeyCatalog.PID_REVERB_PRESET ||
                rec.paramId == AcdbKeyCatalog.PID_REVERB_WET_MIX ||
                rec.paramId == AcdbKeyCatalog.PID_AUDIOSPHERE_STRENGTH ||
                (rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE && (
                    (rec.moduleId == AcdbKeyCatalog.MID_PBE &&
                        (op.pbeEnabled != null || op.realBassMixRatio != null || op.bassColorRatio != null ||
                            op.pbeMakeupGainDb != null || op.pbeCompThresholdDbfs != null)) ||
                        (rec.moduleId == AcdbKeyCatalog.MID_BASS_BOOST &&
                            (op.bassBoostEnabled != null || op.bassBoostStrength != null || op.bassBoostMode != null)) ||
                        (rec.moduleId == AcdbKeyCatalog.MID_VIRTUALIZER &&
                            (op.virtualizerEnabled != null || op.virtualizerStrength != null)) ||
                        (rec.moduleId == AcdbKeyCatalog.MID_REVERB &&
                            (op.reverbEnabled != null || op.reverbPreset != null || op.reverbWetMix != null)) ||
                        (rec.moduleId == AcdbKeyCatalog.MID_AUDIOSPHERE &&
                            (op.audioSphereEnabled != null || op.audioSphereStrength != null))
                    ))

        is AcdbRecipeOperation.MfcAndResamplerTune ->
            rec.paramId == AcdbKeyCatalog.PID_MFC_OUTPUT_MEDIA_FORMAT ||
                rec.paramId == AcdbKeyCatalog.PID_MFC_RESAMPLER_CFG ||
                rec.paramId == AcdbKeyCatalog.PID_DYNAMIC_RESAMPLER_CONFIG ||
                rec.paramId == AcdbKeyCatalog.PID_IIR_RESAMPLER_OUT_CFG ||
                rec.paramId == AcdbKeyCatalog.PID_DYNAMIC_RESAMPLER_OUT_CFG

        is AcdbRecipeOperation.SpeakerProtectionTune ->
            rec.moduleId in AcdbKeyCatalog.AUDIO_REACH_SP_MIDS &&
                rec.keyVector.none {
                    it.keyId == AcdbKeyCatalog.KEY_SP_DEV_MAP &&
                        it.valueId == AcdbKeyCatalog.VAL_SP_DEV_MAP_DISABLE
                } &&
                (
                    rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE ||
                        rec.paramId == AcdbKeyCatalog.PID_SP_STATIC_CFG ||
                        rec.paramId == AcdbKeyCatalog.PID_SP_V7_STATIC_CFG ||
                        rec.paramId == AcdbKeyCatalog.PID_SP_DYNAMIC_CFG ||
                        rec.paramId == AcdbKeyCatalog.PID_SP_V5_DYNAMIC_CFG ||
                        rec.paramId == AcdbKeyCatalog.PID_SP_V7_DYNAMIC_CFG
                    )

        is AcdbRecipeOperation.ModuleEnableOverride ->
            rec.paramId in KNOWN_AUDIO_REACH_ENABLE_PIDS ||
                (rec.paramId in setOf(AcdbKeyCatalog.PID_MSIIR_ENABLE, AcdbKeyCatalog.PID_MSIIR_ENABLE_V2)) ||
                (rec.paramId in target.paramIds && (rec.payloadSize == 2 || rec.payloadSize == 4))

        is AcdbRecipeOperation.TypedBlobPatch -> true
        is AcdbRecipeOperation.CrossGraphClone -> false
    }

    private fun transformAudioReachPayload(
        op: AcdbRecipeOperation,
        rec: AudioReachParamRecord,
        payload: ByteArray,
        channelSelector: AcdbChannelSelector,
        warnings: MutableList<String>,
        extraStepLiftDb: Double = 0.0,
        allowMultiChannelMfcBus: Boolean = false,
    ): ByteArray? = runCatching {
        when (op) {
            is AcdbRecipeOperation.MbdrcBypass -> when (rec.paramId) {
                AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS,
                AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS_V2 -> {
                    val isV2 = rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS_V2
                    val cfg = AudioReachMbdrcCodec.decode(payload, isV2Param = isV2)
                    applyMbdrcBypassAudioReach(cfg, op, channelSelector).encode()
                }
                AcdbKeyCatalog.PID_DRC_CONFIG -> {
                    when (val drc = AudioReachDrcConfig.decode(payload)) {
                        is AudioReachDrcConfig.SingleSubband ->
                            if (op.bypassSubbandCompression) {
                                AudioReachDrcConfig.SingleSubband(
                                    drc.subband.withCompressionBypassed(op.resetSubbandMakeupToZeroDb),
                                ).encode()
                            } else {
                                null
                            }
                        is AudioReachDrcConfig.WrappedMbdrc ->
                            AudioReachDrcConfig.WrappedMbdrc(
                                applyMbdrcBypassAudioReach(drc.mbdrc, op, channelSelector),
                            ).encode()
                    }
                }
                AcdbKeyCatalog.PID_MODULE_ENABLE ->
                    if (op.disableModuleEnableFlag && channelSelector.isAllChannels) {
                        ModuleEnableCodec.encode(false, payload.size)
                    } else {
                        null
                    }
                else -> null
            }

            is AcdbRecipeOperation.MbdrcTune -> {
                val hasParamEdits = op.limiterEnabled != null ||
                    op.limiterThresholdDbfs != null ||
                    op.limiterHardThresholdDbfs != null ||
                    op.limiterMakeupGainDb != null ||
                    op.bandOverrides.isNotEmpty() ||
                    op.crossoverFreqsHz != null
                when (rec.paramId) {
                    AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS,
                    AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS_V2 -> {
                        if (!hasParamEdits) return@runCatching null
                        val isV2 = rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS_V2
                        val cfg = AudioReachMbdrcCodec.decode(payload, isV2Param = isV2)
                        applyMbdrcTuneAudioReach(cfg, op, channelSelector).encode()
                    }
                    AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS,
                    AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS_V2 -> {
                        val freqs = op.crossoverFreqsHz ?: return@runCatching null
                        val isV2 = rec.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS_V2
                        val decoded = AudioReachMbdrcCrossoverCodec.decode(payload, isV2Param = isV2)
                        val padded = List(9) { slot -> freqs.getOrElse(slot) { 0 }.coerceAtLeast(0).toUInt() }
                        decoded.copy(
                            entries = decoded.entries.map { e ->
                                if (channelSelector.matches(e.channelMask)) e.copy(crossoverFreqsHz = padded) else e
                            },
                        ).encode()
                    }
                    AcdbKeyCatalog.PID_DRC_CONFIG -> {
                        if (!hasParamEdits) return@runCatching null
                        when (val drc = AudioReachDrcConfig.decode(payload)) {
                            is AudioReachDrcConfig.SingleSubband -> {
                                val tuned = applyBandOverridesToSubband(drc.subband, bandIndex = 0, overrides = op.bandOverrides)
                                AudioReachDrcConfig.SingleSubband(tuned).encode()
                            }
                            is AudioReachDrcConfig.WrappedMbdrc ->
                                AudioReachDrcConfig.WrappedMbdrc(
                                    applyMbdrcTuneAudioReach(drc.mbdrc, op, channelSelector),
                                ).encode()
                        }
                    }
                    AcdbKeyCatalog.PID_MODULE_ENABLE -> {
                        if (op.moduleEnabled != null && channelSelector.isAllChannels) {
                            ModuleEnableCodec.encode(op.moduleEnabled, payload.size)
                        } else {
                            val hasActiveTune = op.limiterEnabled == true ||
                                op.limiterThresholdDbfs != null ||
                                op.limiterHardThresholdDbfs != null ||
                                op.limiterMakeupGainDb != null ||
                                op.bandOverrides.isNotEmpty() ||
                                op.crossoverFreqsHz != null
                            if (hasActiveTune && !ModuleEnableCodec.decode(payload)) {
                                ModuleEnableCodec.encode(true, payload.size)
                            } else {
                                null
                            }
                        }
                    }
                    else -> null
                }
            }

            is AcdbRecipeOperation.SalLimiterTune -> {
                val effectiveEnable = op.enabled
                    ?: if (op.bypassToZeroDbfs) {
                        false
                    } else if (op.thresholdDbfs != null || op.hardThresholdDbfs != null || op.makeupGainDb != null) {
                        true
                    } else {
                        null
                    }
                when (rec.paramId) {
                    AcdbKeyCatalog.PID_SAL_LIMITER_ENABLE ->
                        effectiveEnable?.let { SalLimiterCodec.encodeEnable(it) }
                    AcdbKeyCatalog.PID_MODULE_ENABLE ->
                        effectiveEnable?.let { ModuleEnableCodec.encode(it, payload.size) }
                    AcdbKeyCatalog.PID_SAL_LIMITER_STATIC_CFG -> {
                        val st = SalLimiterStaticConfig.decode(payload)
                        effectiveEnable?.let { en ->
                            st.copy(limiterMode = if (en) (if (st.limiterMode == 0) 1 else st.limiterMode) else 0).encode()
                        }
                    }
                    AcdbKeyCatalog.PID_SAL_LIMITER_CFG -> {
                        var lim = SalLimiterCodec.decodeLimiterCfg(payload)
                        if (op.bypassToZeroDbfs) {
                            lim = lim.withZeroDbfsBypass()
                        }
                        if (op.thresholdDbfs != null || op.hardThresholdDbfs != null || op.makeupGainDb != null) {
                            val thr = op.thresholdDbfs ?: lim.thresholdDbfs
                            val hard = op.hardThresholdDbfs ?: op.thresholdDbfs ?: lim.hardThresholdDbfs
                            val mk = op.makeupGainDb ?: lim.makeupGainDb
                            lim = lim.withThresholdsDbfs(thr, hard, mk)
                        }
                        SalLimiterCodec.encodeLimiterCfg(lim)
                    }
                    AcdbKeyCatalog.PID_SAL_OUTPUT_CFG ->
                        op.outputBitWidth?.let { SalLimiterCodec.encodeOutputBitWidth(it) }
                    else -> null
                }
            }

            is AcdbRecipeOperation.AigTune -> when (rec.paramId) {
                AcdbKeyCatalog.PID_AIG_CONFIG -> {
                    val cfg = AcdbAigConfig.decode(payload)
                    op.initialGainDb?.let { cfg.withInitialGainDb(it).encode() }
                }
                AcdbKeyCatalog.PID_MODULE_ENABLE ->
                    op.enabled?.let { ModuleEnableCodec.encode(it, payload.size) }
                else -> null
            }

            is AcdbRecipeOperation.ParametricIirEq -> when (rec.paramId) {
                AcdbKeyCatalog.PID_MSIIR_ENABLE,
                AcdbKeyCatalog.PID_MSIIR_ENABLE_V2 -> {
                    val wantEn = op.enabled ?: return@runCatching null
                    val isV2 = rec.paramId == AcdbKeyCatalog.PID_MSIIR_ENABLE_V2
                    val cfg = MsiirEnableCodec.decode(payload, isV2Param = isV2)
                    cfg.copy(
                        entries = cfg.entries.map { e ->
                            if (channelSelector.matches(e.channelMask)) e.copy(enabled = wantEn) else e
                        },
                    ).encode()
                }
                AcdbKeyCatalog.PID_MODULE_ENABLE ->
                    op.enabled?.let { ModuleEnableCodec.encode(it, payload.size) }

                AcdbKeyCatalog.PID_MSIIR_PREGAIN,
                AcdbKeyCatalog.PID_MSIIR_PREGAIN_V2 -> {
                    if (op.pregainDb == null && op.pregainDeltaDb == null) return@runCatching null
                    val isV2 = rec.paramId == AcdbKeyCatalog.PID_MSIIR_PREGAIN_V2
                    val cfg = MsiirPregainCodec.decode(payload, isV2Param = isV2)
                    cfg.copy(
                        entries = cfg.entries.map { e ->
                            if (!channelSelector.matches(e.channelMask)) {
                                e
                            } else {
                                val targetDb = resolveTargetDb(e.pregainDb, op.pregainDb, op.pregainDeltaDb)
                                e.withPregainDb(targetDb)
                            }
                        },
                    ).encode()
                }

                AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS,
                AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS_V2 -> {
                    if (op.enabled == false && op.bands.isEmpty() && op.mode != AcdbIirPatchMode.FLATTEN_BYPASS) {
                        return@runCatching null
                    }
                    val isV2 = rec.paramId == AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS_V2
                    val fs = (rec.sampleRateHz ?: op.fallbackSampleRateHz).coerceIn(4_000, 384_000)
                    val cfg = MsiirBiquadCodec.decode(payload, isV2Param = isV2)
                    cfg.copy(
                        channelBanks = cfg.channelBanks.map { bank ->
                            if (!channelSelector.matches(bank.channelMask)) {
                                bank
                            } else {
                                applyIirModeToMsiirBank(
                                    bankStages = bank.stages,
                                    op = op,
                                    sampleRateHz = fs,
                                ).let { bank.copy(stages = it) }
                            }
                        },
                    ).encode()
                }

                AcdbKeyCatalog.PID_EQ_CONFIG -> {
                    if (op.enabled == false && op.bands.isEmpty() && op.mode != AcdbIirPatchMode.FLATTEN_BYPASS) {
                        return@runCatching null
                    }
                    applyIirToPoplessEq(PoplessEqCodec.decode(payload), op).encode()
                }

                else -> null
            }

            is AcdbRecipeOperation.GainAndVolCtrlTune -> {
                val combinedDeltaDb: Double? = if (op.gainDeltaDb != null || abs(extraStepLiftDb) >= 1e-4) {
                    (op.gainDeltaDb ?: 0.0) + extraStepLiftDb
                } else {
                    null
                }
                val bal = op.stereoBalanceDb?.takeIf { abs(it) >= 0.05 }
                val balLeftDb = if (bal != null && bal > 0.0) -bal else 0.0
                val balRightDb = if (bal != null && bal < 0.0) bal else 0.0

                when (rec.paramId) {
                    AcdbKeyCatalog.PID_GAIN,
                    AcdbKeyCatalog.PID_GAIN_MODULE_GAIN,
                    AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN -> {
                        if (op.gainDb == null && combinedDeltaDb == null) return@runCatching null
                        val cfg = Q13GainCodec.decode(payload)
                        if (op.gainDb == null && cfg.gainQ13 == 0) return@runCatching null
                        cfg.withGainDb(resolveTargetDb(cfg.gainDb, op.gainDb, combinedDeltaDb)).encode()
                    }
                    AcdbKeyCatalog.PID_VOL_CTRL_MASTER_MUTE ->
                        op.muted?.let { ModuleEnableCodec.encode(it, payload.size) }

                    AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN,
                    AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2 -> {
                        if (op.gainDb == null && combinedDeltaDb == null && bal == null) return@runCatching null
                        val isV2 = rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2
                        var cfg = VolCtrlMultichannelGainCodec.decode(payload, isV2Param = isV2)
                        if (op.gainDb != null || combinedDeltaDb != null) {
                            cfg = cfg.copy(
                                entries = cfg.entries.map { e ->
                                    if (!channelSelector.matches(e.channelMask) || (op.gainDb == null && e.gainQ28 == 0u)) {
                                        e
                                    } else {
                                        e.withGainDb(resolveTargetDb(e.gainDb, op.gainDb, combinedDeltaDb))
                                    }
                                },
                            )
                        }
                        if (bal != null && channelSelector.isAllChannels) {
                            cfg = cfg.withStereoBalanceOffsetsDb(balLeftDb, balRightDb)
                        }
                        cfg.encode()
                    }

                    AcdbKeyCatalog.PID_CHMIXER_COEFF -> {
                        if (bal == null) return@runCatching null
                        val cm = ChMixerCoeffCodec.decode(payload)
                        if (!cm.hasStereoLrTable) return@runCatching null
                        cm.withStereoBalanceOffsetsDb(balLeftDb, balRightDb).encode()
                    }

                    AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_MUTE,
                    AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_MUTE_V2 -> {
                        val wantMute = op.muted ?: return@runCatching null
                        val isV2 = rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_MUTE_V2
                        val cfg = VolCtrlMultichannelMuteCodec.decode(payload, isV2Param = isV2)
                        cfg.copy(
                            entries = cfg.entries.map { e ->
                                if (channelSelector.matches(e.channelMask)) e.copy(muted = wantMute) else e
                            },
                        ).encode()
                    }

                    AcdbKeyCatalog.PID_VOL_CTRL_GAIN_RAMP_PARAMETERS,
                    AcdbKeyCatalog.PID_VOL_CTRL_MUTE_RAMP_PARAMETERS -> {
                        if (op.rampPeriodMs == null && op.rampStepMicros == null && op.rampingCurve == null) {
                            return@runCatching null
                        }
                        val ramp = VolCtrlRampParams.decode(payload)
                        ramp.copy(
                            periodMs = op.rampPeriodMs ?: ramp.periodMs,
                            stepMicros = op.rampStepMicros ?: ramp.stepMicros,
                            rampingCurve = op.rampingCurve ?: ramp.rampingCurve,
                        ).encode()
                    }
                    AcdbKeyCatalog.PID_SOFT_PAUSE_RAMP_PARAMETERS -> {
                        if (op.softPauseRampUpMs == null && op.softPauseRampDownMs == null && op.softPauseRampCurve == null) {
                            return@runCatching null
                        }
                        val spRamp = SoftPauseRampParams.decode(payload)
                        spRamp.copy(
                            periodMsRampUp = op.softPauseRampUpMs ?: spRamp.periodMsRampUp,
                            periodMsRampDown = op.softPauseRampDownMs ?: spRamp.periodMsRampDown,
                            rampingCurveRampUp = op.softPauseRampCurve ?: spRamp.rampingCurveRampUp,
                            rampingCurveRampDown = op.softPauseRampCurve ?: spRamp.rampingCurveRampDown,
                        ).encode()
                    }
                    AcdbKeyCatalog.PID_MODULE_ENABLE ->
                        if (!ModuleEnableCodec.decode(payload)) ModuleEnableCodec.encode(true, payload.size) else null
                    else -> null
                }
            }

            is AcdbRecipeOperation.BassAndPbeTune -> when (rec.paramId) {
                AcdbKeyCatalog.PID_MODULE_ENABLE -> {
                    val wantEnable = when (rec.moduleId) {
                        AcdbKeyCatalog.MID_PBE ->
                            op.pbeEnabled
                                ?: if (op.realBassMixRatio != null || op.bassColorRatio != null ||
                                    op.pbeMakeupGainDb != null || op.pbeCompThresholdDbfs != null
                                ) {
                                    true
                                } else {
                                    null
                                }
                        AcdbKeyCatalog.MID_BASS_BOOST ->
                            op.bassBoostEnabled ?: op.bassBoostStrength?.let { it > 0 }
                        AcdbKeyCatalog.MID_VIRTUALIZER ->
                            op.virtualizerEnabled ?: op.virtualizerStrength?.let { it > 0 }
                        AcdbKeyCatalog.MID_REVERB ->
                            op.reverbEnabled
                                ?: if (op.reverbPreset != null || op.reverbWetMix != null) true else null
                        AcdbKeyCatalog.MID_AUDIOSPHERE ->
                            op.audioSphereEnabled ?: op.audioSphereStrength?.let { it > 0 }
                        else -> null
                    }
                    wantEnable?.let { ModuleEnableCodec.encode(it, payload.size) }
                }
                AcdbKeyCatalog.PID_PBE_CONFIG -> {
                    if (op.pbeEnabled == false && op.realBassMixRatio == null && op.bassColorRatio == null &&
                        op.pbeMakeupGainDb == null && op.pbeCompThresholdDbfs == null
                    ) {
                        return@runCatching null
                    }
                    val pbe = AcdbPbeCodec.decode(payload)
                    pbe.withTuning(
                        realBassMixRatio = op.realBassMixRatio ?: pbe.realBassMixRatio,
                        bassColorRatio = op.bassColorRatio ?: pbe.bassColorRatio,
                        makeupGainDb = op.pbeMakeupGainDb ?: pbe.makeupGainDb,
                        compThresholdDbfs = op.pbeCompThresholdDbfs ?: pbe.compThresholdDbfs,
                    ).encode()
                }
                AcdbKeyCatalog.PID_BASS_BOOST_MODE ->
                    op.bassBoostMode?.let { BassBoostCodec.encodeInt32Param(it) }
                AcdbKeyCatalog.PID_BASS_BOOST_STRENGTH ->
                    op.bassBoostStrength?.let { BassBoostCodec.encodeInt32Param(it) }
                AcdbKeyCatalog.PID_VIRTUALIZER_STRENGTH ->
                    op.virtualizerStrength?.let { BassBoostCodec.encodeInt32Param(it) }
                AcdbKeyCatalog.PID_REVERB_PRESET ->
                    op.reverbPreset?.let { BassBoostCodec.encodeInt32Param(it.coerceIn(0, 32)) }
                AcdbKeyCatalog.PID_REVERB_WET_MIX ->
                    op.reverbWetMix?.let { BassBoostCodec.encodeInt32Param(it.coerceIn(0, 1000)) }
                AcdbKeyCatalog.PID_AUDIOSPHERE_STRENGTH ->
                    op.audioSphereStrength?.let { BassBoostCodec.encodeInt32Param(it.coerceIn(0, 1000)) }
                else -> null
            }

            is AcdbRecipeOperation.MfcAndResamplerTune -> when (rec.paramId) {
                AcdbKeyCatalog.PID_MFC_OUTPUT_MEDIA_FORMAT -> {
                    if (op.sampleRateHz == null && op.bitWidth == null && op.numChannels == null) {
                        return@runCatching null
                    }
                    val fmt = MfcMediaFormatCodec.decode(payload)
                    // Never rewrite sampleRateHz on >=4ch TDM/I2S hardware bus endpoint MFCs unless explicitly targeted,
                    // while still allowing bit-width upgrades on multi-channel DevicePP MFC nodes.
                    val isMultiChBus = !allowMultiChannelMfcBus && fmt.numChannels >= 4
                    val nextRate = if (isMultiChBus) fmt.sampleRateHz else (op.sampleRateHz ?: fmt.sampleRateHz)
                    val nextBits = op.bitWidth?.toShort() ?: fmt.bitWidth
                    val nextCh = if (isMultiChBus) fmt.numChannels else (op.numChannels?.toShort() ?: fmt.numChannels)
                    if (nextRate == fmt.sampleRateHz && nextBits == fmt.bitWidth && nextCh == fmt.numChannels) {
                        return@runCatching null
                    }
                    fmt.copy(
                        sampleRateHz = nextRate,
                        bitWidth = nextBits,
                        numChannels = nextCh,
                    ).encode()
                }
                AcdbKeyCatalog.PID_MFC_RESAMPLER_CFG -> {
                    if (op.dynamicResamplerEnable == null &&
                        op.resamplerQuality == null &&
                        op.useHwResampler == null &&
                        op.delayType == null
                    ) {
                        return@runCatching null
                    }
                    val r = MfcResamplerConfig.decode(payload)
                    val nextDyn = op.dynamicResamplerEnable ?: r.dynamicMode
                    val nextType = op.resamplerQuality ?: if (nextDyn != 0) MfcResamplerConfig.TYPE_FIR else r.resamplerType
                    val nextHw = op.useHwResampler ?: if (nextDyn != 0) 0 else r.useHwResampler
                    val nextDelay = op.delayType ?: r.delayType
                    r.copy(
                        resamplerType = nextType,
                        useHwResampler = nextHw,
                        dynamicMode = nextDyn,
                        delayType = nextDelay,
                    ).encode()
                }
                AcdbKeyCatalog.PID_DYNAMIC_RESAMPLER_CONFIG -> {
                    if (op.dynamicResamplerEnable == null &&
                        op.useHwResampler == null &&
                        op.delayType == null
                    ) {
                        return@runCatching null
                    }
                    val r = com.nlsound.core.audio.acdb.codec.DynamicResamplerConfig.decode(payload)
                    val nextDyn = op.dynamicResamplerEnable ?: r.dynamicMode
                    val nextHw = op.useHwResampler ?: if (nextDyn != 0) 0 else r.useHwResampler
                    val nextDelay = op.delayType ?: r.delayType
                    r.copy(
                        useHwResampler = nextHw,
                        dynamicMode = nextDyn,
                        delayType = nextDelay,
                    ).encode()
                }
                AcdbKeyCatalog.PID_IIR_RESAMPLER_OUT_CFG,
                AcdbKeyCatalog.PID_DYNAMIC_RESAMPLER_OUT_CFG ->
                    op.iirResamplerOutRateHz?.let { IirResamplerOutCfgCodec.encodeSampleRateHz(it) }
                else -> null
            }

            is AcdbRecipeOperation.ModuleEnableOverride -> when (rec.paramId) {
                AcdbKeyCatalog.PID_MSIIR_ENABLE,
                AcdbKeyCatalog.PID_MSIIR_ENABLE_V2 -> {
                    val isV2 = rec.paramId == AcdbKeyCatalog.PID_MSIIR_ENABLE_V2
                    val cfg = MsiirEnableCodec.decode(payload, isV2Param = isV2)
                    cfg.copy(
                        entries = cfg.entries.map { e ->
                            if (channelSelector.matches(e.channelMask)) e.copy(enabled = op.enabled) else e
                        },
                    ).encode()
                }
                else -> ModuleEnableCodec.encode(op.enabled, if (payload.size == 2) 2 else 4)
            }

            is AcdbRecipeOperation.TypedBlobPatch ->
                applyTypedBlobPatch(payload, op)

            is AcdbRecipeOperation.SpeakerProtectionTune -> when (rec.paramId) {
                AcdbKeyCatalog.PID_MODULE_ENABLE ->
                    op.masterEnabled?.let {
                        ModuleEnableCodec.encode(it, if (payload.size == 2) 2 else 4)
                    }

                AcdbKeyCatalog.PID_SP_STATIC_CFG,
                AcdbKeyCatalog.PID_SP_V7_STATIC_CFG,
                -> {
                    val hasStaticEdit = op.hpfFeatureEnabled != null ||
                        op.thermalFeatureEnabled != null ||
                        op.excursionFeatureEnabled != null ||
                        op.dcExcursionFeatureEnabled != null ||
                        op.dcFeedbackFeatureEnabled != null ||
                        op.linearizationFeatureEnabled != null ||
                        op.hpfOrder != null
                    if (!hasStaticEdit) {
                        null
                    } else {
                        val isV7 = rec.paramId == AcdbKeyCatalog.PID_SP_V7_STATIC_CFG
                        var cfg = AudioReachSpStaticConfigCodec.decode(payload, isV7 = isV7).withFeatures(
                            hpf = op.hpfFeatureEnabled,
                            thermal = op.thermalFeatureEnabled,
                            excursion = op.excursionFeatureEnabled,
                            dcExcursion = op.dcExcursionFeatureEnabled,
                            dcFeedback = op.dcFeedbackFeatureEnabled,
                            linearization = op.linearizationFeatureEnabled,
                        )
                        op.hpfOrder?.let { order ->
                            val stages = when {
                                order <= 0 -> 0
                                order <= 2 -> 1
                                order <= 4 -> 2
                                else -> ((order + 1) / 2).coerceIn(1, 5)
                            }
                            cfg = cfg.withNumNotchFilterStages(stages)
                        }
                        cfg.encode()
                    }
                }

                AcdbKeyCatalog.PID_SP_DYNAMIC_CFG,
                AcdbKeyCatalog.PID_SP_V5_DYNAMIC_CFG,
                AcdbKeyCatalog.PID_SP_V7_DYNAMIC_CFG,
                -> {
                    val hasDynEdit = op.hpfOrder != null ||
                        op.hpfCutoffHz != null ||
                        op.xmaxMm != null ||
                        op.excursionModelScaleDb != null ||
                        op.excursionGainLimitDb != null ||
                        op.tmaxCelsius != null ||
                        op.maxPowerWatts != null ||
                        op.powerLimiterMode != null
                    if (!hasDynEdit) {
                        null
                    } else {
                        val layout = when (rec.paramId) {
                            AcdbKeyCatalog.PID_SP_V7_DYNAMIC_CFG -> AudioReachSpLayout.V7_AOS
                            AcdbKeyCatalog.PID_SP_V5_DYNAMIC_CFG -> AudioReachSpLayout.V5_AOS
                            else -> AudioReachSpLayout.V4_SOA
                        }
                        val fs = (rec.sampleRateHz ?: op.fallbackSampleRateHz).coerceIn(8_000, 384_000)
                        var cfg = AudioReachSpDynamicConfigCodec.decode(payload, layout)
                        if (op.hpfOrder != null || op.hpfCutoffHz != null) {
                            val targetOrder = op.hpfOrder ?: cfg.hpfConfig.estimateOrder(fs).takeIf { it > 0 } ?: 4
                            val targetCutoff = op.hpfCutoffHz ?: cfg.hpfConfig.estimateCutoffHz(fs) ?: 100.0
                            cfg = cfg.withHpfConfig(
                                cfg.hpfConfig.withButterworthHpf(
                                    cutoffHz = targetCutoff,
                                    order = targetOrder,
                                    sampleRateHz = fs,
                                ),
                            )
                        }
                        op.xmaxMm?.let { cfg = cfg.withXmaxMm(it) }
                        op.excursionModelScaleDb?.let { cfg = cfg.withModelScaleDb(it) }
                        op.excursionGainLimitDb?.let { cfg = cfg.withExcursionMinGainDb(it) }
                        op.tmaxCelsius?.let { cfg = cfg.withTempTargetCelsius(it) }
                        op.maxPowerWatts?.let { cfg = cfg.withMaxPowerWatts(it) }
                        op.powerLimiterMode?.let { cfg = cfg.withPowerLimiterMode(it) }
                        cfg.encode()
                    }
                }

                else -> null
            }

            is AcdbRecipeOperation.CrossGraphClone -> null
        }
    }.getOrElse { err ->
        warnings += "SG 0x${rec.subgraphId.toString(16)} IID 0x${rec.instanceId.toString(16)} PID 0x${rec.paramId.toString(16)}: ${err.message}"
        null
    }

    // ========================================================================
    // Tier 2: Legacy QCMSNDDB Execution
    // ========================================================================

    private fun executeOnLegacy(
        db: LegacyQcmsnddbDatabase,
        entries: List<AcdbRecipeOperationEntry>,
        reports: MutableList<AcdbOperationExecutionReport>,
        warnings: MutableList<String>,
    ) = run {
        val workingByRowSlot = LinkedHashMap<Pair<Int, Int>, AcdbRowScopedEdit>()

        fun currentPayload(rec: LegacyParamRecord): ByteArray =
            workingByRowSlot[rec.rowSlotKey]?.newPayload ?: db.readPayload(rec)

        entries.forEachIndexed { idx, entry ->
            val target = entry.target
            val op = entry.operation
            val notes = mutableListOf<String>()
            var matchedCount = 0
            var modifiedCount = 0
            val opVisitedRowSlots = HashSet<Pair<Int, Int>>()

            if (op is AcdbRecipeOperation.CrossGraphClone) {
                val srcDev = op.legacySourceDeviceId
                val dstDev = op.legacyTargetDeviceId
                if (srcDev != null && dstDev != null) {
                    val patches = AcdbCrossGraphCloner.cloneLegacyDeviceParams(
                        db = db,
                        sourceDeviceId = srcDev,
                        targetDeviceId = dstDev,
                        moduleIdsFilter = op.legacyModuleIdsFilter.takeIf { it.isNotEmpty() },
                        paramIdsFilter = op.paramIdsFilter.takeIf { it.isNotEmpty() },
                        tableFilter = target.legacyTables.singleOrNull(),
                    )
                    val rowEdits = AcdbContainerRebuilder.resolveLegacyRowScopedEdits(db, patches)
                    matchedCount = patches.size
                    for (edit in rowEdits) {
                        workingByRowSlot[edit.rowSlotKey] = edit
                        modifiedCount++
                    }
                    notes += "Cloned ${patches.size} Legacy device parameter slice(s) ($srcDev -> $dstDev)"
                }
                reports += AcdbOperationExecutionReport(
                    operationIndex = idx,
                    operationId = entry.id.ifBlank { "op_$idx" },
                    matchedPrimaryRecords = matchedCount,
                    modifiedPrimaryRecords = modifiedCount,
                    synchronizedMtluRecords = 0,
                    notes = notes,
                )
                return@forEachIndexed
            }

            // Single-cascade EQ guard for Legacy: pick one primary IIR module per deviceId
            // using the same active/non-flat preference as AcdbTunerInspector.
            val preferredLegacyEqMidByDev: Map<Int, UInt> = if (
                op is AcdbRecipeOperation.ParametricIirEq &&
                target.moduleIds.isEmpty() &&
                target.paramIds.isEmpty()
            ) {
                db.parameters
                    .filter { matchesLegacySelector(it, target) && isOperationCandidateForLegacy(op, it, target) }
                    .groupBy { it.deviceId }
                    .mapValues { (_, recs) ->
                        val byMid = recs.groupBy { it.moduleId }
                        byMid.entries.maxByOrNull { (mid, mRecs) ->
                            val baseBonus = when (mid) {
                                AcdbKeyCatalog.LEGACY_MID_MSIIR -> 40
                                AcdbKeyCatalog.LEGACY_MID_IIR_TUNING_FILTER -> 30
                                AcdbKeyCatalog.LEGACY_MID_IIR_MBDRC_PRE -> 15
                                AcdbKeyCatalog.LEGACY_MID_IIR_AUX -> 10
                                else -> 0
                            }
                            var isOn = false
                            var nonFlat = 0
                            for (r in mRecs) {
                                val bytes = currentPayload(r)
                                when (r.paramId) {
                                    AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE -> {
                                        val en = runCatching { LegacyMsiirEnableCodec.decode(bytes) }.getOrNull()
                                        if (en?.entries?.any { it.enabled } == true) isOn = true
                                    }
                                    AcdbKeyCatalog.LEGACY_PID_IIR_ENABLE,
                                    AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_ENABLE,
                                    AcdbKeyCatalog.LEGACY_PID_IIR_AUX_ENABLE,
                                    AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_ENABLE -> {
                                        if (runCatching { ModuleEnableCodec.decode(bytes) }.getOrDefault(false)) {
                                            isOn = true
                                        }
                                    }
                                    AcdbKeyCatalog.LEGACY_PID_MSIIR_CONFIG -> {
                                        val cfg = runCatching { LegacyMsiirBiquadCodec.decode(bytes) }.getOrNull()
                                        val nf = cfg?.channelBanks?.maxOfOrNull { b ->
                                            b.normalizedStages().count { !it.isUnityBypass }
                                        } ?: 0
                                        if (nf > nonFlat) nonFlat = nf
                                    }
                                    AcdbKeyCatalog.LEGACY_PID_IIR_CONFIG_PARAMS,
                                    AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_CONFIG,
                                    AcdbKeyCatalog.LEGACY_PID_IIR_AUX_CONFIG -> {
                                        val cfg = runCatching { LegacyIirBiquadCodec.decode(bytes) }.getOrNull()
                                        val nf = cfg?.normalizedStages()?.count { !it.isUnityBypass } ?: 0
                                        if (nf > nonFlat) nonFlat = nf
                                    }
                                }
                            }
                            baseBonus + nonFlat * 12 + if (isOn) 20 else 0
                        }?.key ?: recs.first().moduleId
                    }
            } else {
                emptyMap()
            }

            // Single-gain guard for Legacy: prevent multiplicative +XdB stacking across RX_CODEC/TX_MIC/MASTER/STEREO gain
            val preferredLegacyGainPidByDev: Map<Int, UInt> = if (
                op is AcdbRecipeOperation.GainAndVolCtrlTune &&
                (op.gainDb != null || op.gainDeltaDb != null) &&
                target.moduleIds.isEmpty() &&
                target.paramIds.isEmpty()
            ) {
                val priority = listOf(
                    AcdbKeyCatalog.LEGACY_PID_STEREO_GAIN,
                    AcdbKeyCatalog.LEGACY_PID_MASTER_GAIN,
                    AcdbKeyCatalog.LEGACY_PID_RX_CODEC_GAIN,
                    AcdbKeyCatalog.LEGACY_PID_TX_MIC_GAIN,
                )
                val gainPids = priority.toSet()
                db.parameters
                    .filter { it.paramId in gainPids && matchesLegacySelector(it, target) }
                    .groupBy { it.deviceId }
                    .mapValues { (_, recs) ->
                        val pids = recs.map { it.paramId }.toSet()
                        priority.firstOrNull { it in pids } ?: recs.first().paramId
                    }
            } else {
                emptyMap()
            }

            val legacyVolMidLiftBySlot: Map<Pair<Int, Int>, Double> =
                if (op is AcdbRecipeOperation.GainAndVolCtrlTune &&
                    op.volumeCurveMidLiftDb != null &&
                    abs(op.volumeCurveMidLiftDb) >= 0.05
                ) {
                    buildLegacyVolumeMidLiftMap(
                        db = db,
                        target = target,
                        midLiftDb = op.volumeCurveMidLiftDb,
                        readCurrentPayload = ::currentPayload,
                    )
                } else {
                    emptyMap()
                }

            for (rec in db.parameters) {
                if (!matchesLegacySelector(rec, target)) continue
                if (!isOperationCandidateForLegacy(op, rec, target)) continue
                val preferredEqMid = preferredLegacyEqMidByDev[rec.deviceId]
                if (preferredEqMid != null && rec.moduleId != preferredEqMid) continue
                val preferredGainPid = preferredLegacyGainPidByDev[rec.deviceId]
                if (preferredGainPid != null &&
                    rec.paramId != preferredGainPid &&
                    rec.paramId in LEGACY_GAIN_VALUE_PIDS
                ) {
                    continue
                }
                matchedCount++
                if (!opVisitedRowSlots.add(rec.rowSlotKey)) continue

                val prevBytes = currentPayload(rec)
                val nextBytes = transformLegacyPayload(
                    op = op,
                    rec = rec,
                    payload = prevBytes,
                    channelSelector = target.channelSelector,
                    warnings = warnings,
                    extraStepLiftDb = legacyVolMidLiftBySlot[rec.rowSlotKey] ?: 0.0,
                )
                if (nextBytes != null && !nextBytes.contentEquals(prevBytes)) {
                    workingByRowSlot[rec.rowSlotKey] = AcdbRowScopedEdit.fromLegacy(rec, nextBytes)
                    modifiedCount++
                }
            }

            reports += AcdbOperationExecutionReport(
                operationIndex = idx,
                operationId = entry.id.ifBlank { "op_$idx" },
                matchedPrimaryRecords = matchedCount,
                modifiedPrimaryRecords = modifiedCount,
                synchronizedMtluRecords = 0,
                notes = notes,
            )
        }

        AcdbContainerRebuilder.rebuildLegacyRowScoped(
            db = db,
            edits = workingByRowSlot.values.toList(),
            skipIdenticalPayloads = true,
        )
    }

    private fun matchesLegacySelector(
        rec: LegacyParamRecord,
        target: AcdbTargetSelector,
    ): Boolean {
        if (target.legacyTables.isNotEmpty() && rec.table !in target.legacyTables) return false
        if (target.legacyDeviceIds.isNotEmpty() && rec.deviceId !in target.legacyDeviceIds) return false
        if (target.legacySecondaryDeviceId != null && rec.secondaryDeviceId != target.legacySecondaryDeviceId) {
            return false
        }
        if (target.instanceIds.isNotEmpty() && rec.instanceId !in target.instanceIds) return false
        if (target.moduleIds.isNotEmpty() && rec.moduleId !in target.moduleIds) return false
        if (target.paramIds.isNotEmpty() && rec.paramId !in target.paramIds) return false
        if (target.sampleRatesHz.isNotEmpty()) {
            val sr = rec.sampleRateHz
            if (sr == null || sr !in target.sampleRatesHz) return false
        }
        if (target.legacyAppTypes.isNotEmpty()) {
            val app = rec.appType
            if (app == null || app !in target.legacyAppTypes) return false
        }
        if (target.legacyVolumeSteps.isNotEmpty()) {
            val vs = rec.volumeStepIndex
            if (vs == null || vs !in target.legacyVolumeSteps) return false
        }
        if (target.ppScope == AcdbPpScope.STREAM_PP_SHARED) {
            if (rec.tractCategory != AcdbTractCategory.GLOBAL_SYSTEM) return false
        } else if (target.tractCategories.isNotEmpty()) {
            if (rec.tractCategory !in target.tractCategories) return false
        } else if (target.legacyDeviceIds.isEmpty() && target.excludeFeedbackAndCaptureWhenUnspecified) {
            if (rec.tractCategory in PROTECTED_NON_PLAYBACK_TRACTS) return false
        }
        return true
    }

    private fun isOperationCandidateForLegacy(
        op: AcdbRecipeOperation,
        rec: LegacyParamRecord,
        target: AcdbTargetSelector,
    ): Boolean = when (op) {
        is AcdbRecipeOperation.MbdrcBypass ->
            rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_CONFIG ||
                (op.disableModuleEnableFlag && (
                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_ENABLE ||
                        rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE
                    ))

        is AcdbRecipeOperation.MbdrcTune ->
            rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_ENABLE ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_XOVER ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE

        is AcdbRecipeOperation.SalLimiterTune -> false

        is AcdbRecipeOperation.AigTune ->
            rec.paramId == AcdbKeyCatalog.LEGACY_PID_AIG_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_VOICE_AIG_CONFIG ||
                (op.enabled != null && (
                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_AIG_ENABLE ||
                        (rec.moduleId == AcdbKeyCatalog.LEGACY_MID_VOICE_AIG &&
                            rec.paramId == AcdbKeyCatalog.LEGACY_PID_VOICE_MOD_ENABLE)
                    ))

        is AcdbRecipeOperation.ParametricIirEq ->
            rec.paramId == AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_MSIIR_PREGAIN ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_MSIIR_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_ENABLE ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_ENABLE ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_AUX_ENABLE ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_ENABLE ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_PREGAIN ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_PREGAIN ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_AUX_PREGAIN ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_CONFIG_PARAMS ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_AUX_CONFIG ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_CONFIG

        is AcdbRecipeOperation.GainAndVolCtrlTune ->
            rec.paramId == AcdbKeyCatalog.LEGACY_PID_RX_CODEC_GAIN ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_TX_MIC_GAIN ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_MASTER_GAIN ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_STEREO_GAIN ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_VOL_CTRL_SOFT_STEPPING

        is AcdbRecipeOperation.BassAndPbeTune ->
            rec.paramId == AcdbKeyCatalog.LEGACY_PID_PBE_CONFIG ||
                (rec.paramId == AcdbKeyCatalog.LEGACY_PID_PBE_ENABLE &&
                    (op.pbeEnabled != null || op.realBassMixRatio != null || op.bassColorRatio != null ||
                        op.pbeMakeupGainDb != null || op.pbeCompThresholdDbfs != null)) ||
                (rec.paramId == AcdbKeyCatalog.LEGACY_PID_BASS_BOOST_ENABLE && op.bassBoostEnabled != null) ||
                (rec.paramId == AcdbKeyCatalog.LEGACY_PID_VIRTUALIZER_ENABLE && op.virtualizerEnabled != null) ||
                (rec.paramId == AcdbKeyCatalog.LEGACY_PID_REVERB_ENABLE && op.reverbEnabled != null)

        is AcdbRecipeOperation.MfcAndResamplerTune ->
            rec.moduleId == AcdbKeyCatalog.LEGACY_MID_RESAMPLER &&
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG &&
                (op.legacyResamplerMode != null || op.legacyResamplerDelayType != null)

        is AcdbRecipeOperation.SpeakerProtectionTune ->
            rec.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX && when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_SP_ENABLE -> op.masterEnabled != null
                AcdbKeyCatalog.LEGACY_PID_SP_STATIC_CFG ->
                    op.hpfFeatureEnabled != null || op.thermalFeatureEnabled != null ||
                        op.excursionFeatureEnabled != null || op.acmFeatureEnabled != null ||
                        op.hpfOrder != null
                AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG ->
                    op.hpfOrder != null || op.hpfCutoffHz != null
                AcdbKeyCatalog.LEGACY_PID_SP_EX_CFG ->
                    op.xmaxMm != null || op.excursionModelScaleDb != null || op.excursionGainLimitDb != null
                AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG -> op.tmaxCelsius != null
                AcdbKeyCatalog.LEGACY_PID_SP_ACM_CFG -> op.tmarginCelsius != null
                else -> false
            }

        is AcdbRecipeOperation.ModuleEnableOverride ->
            rec.paramId in KNOWN_LEGACY_ENABLE_PIDS ||
                rec.paramId == AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE ||
                ((rec.payloadSize == 4 || rec.payloadSize == 8) && rec.paramName.contains("ENABLE", ignoreCase = true)) ||
                (rec.paramId in target.paramIds && (rec.payloadSize == 2 || rec.payloadSize == 4 || rec.payloadSize == 8))

        is AcdbRecipeOperation.TypedBlobPatch -> true
        is AcdbRecipeOperation.CrossGraphClone -> false
    }

    private fun transformLegacyPayload(
        op: AcdbRecipeOperation,
        rec: LegacyParamRecord,
        payload: ByteArray,
        channelSelector: AcdbChannelSelector,
        warnings: MutableList<String>,
        extraStepLiftDb: Double = 0.0,
    ): ByteArray? = runCatching {
        when (op) {
            is AcdbRecipeOperation.MbdrcBypass -> when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_MBDRC_CONFIG,
                AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG -> {
                    val isV2 = rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG
                    val cfg = LegacyMbdrcCodec.decode(payload, isV2 = isV2)
                    applyMbdrcBypassLegacy(cfg, op).encode()
                }
                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_CONFIG -> {
                    val cfg = AudioReachMbdrcCodec.decode(payload, isV2Param = false, hasLegacyVersionPrefix = true)
                    applyMbdrcBypassAudioReach(cfg, op, channelSelector).encode()
                }
                AcdbKeyCatalog.LEGACY_PID_MBDRC_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE ->
                    if (op.disableModuleEnableFlag && channelSelector.isAllChannels) {
                        ModuleEnableCodec.encode(false, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload))
                    } else {
                        null
                    }
                else -> null
            }

            is AcdbRecipeOperation.MbdrcTune -> {
                val hasParamEdits = op.limiterEnabled != null ||
                    op.limiterThresholdDbfs != null ||
                    op.limiterHardThresholdDbfs != null ||
                    op.limiterMakeupGainDb != null ||
                    op.bandOverrides.isNotEmpty() ||
                    op.crossoverFreqsHz != null
                when (rec.paramId) {
                    AcdbKeyCatalog.LEGACY_PID_MBDRC_CONFIG,
                    AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG -> {
                        if (!hasParamEdits) return@runCatching null
                        val isV2 = rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_CONFIG
                        val cfg = LegacyMbdrcCodec.decode(payload, isV2 = isV2)
                        var hdr = cfg.header
                        if (op.limiterThresholdDbfs != null || op.limiterMakeupGainDb != null) {
                            hdr = hdr.withThresholdDbfs(
                                thresholdDbfs = op.limiterThresholdDbfs ?: hdr.limiterThresholdDbfs,
                                makeupGainDb = op.limiterMakeupGainDb ?: hdr.limiterMakeupGainDb,
                            )
                        } else if (op.limiterEnabled == false) {
                            hdr = hdr.withZeroDbfsBypass()
                        }
                        val bands = cfg.bands.mapIndexed { bIdx, b ->
                            applyBandOverridesToSubband(b, bIdx, op.bandOverrides)
                        }
                        cfg.copy(header = hdr, bands = bands).encode()
                    }
                    AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_CONFIG -> {
                        if (!hasParamEdits) return@runCatching null
                        val cfg = AudioReachMbdrcCodec.decode(payload, isV2Param = false, hasLegacyVersionPrefix = true)
                        applyMbdrcTuneAudioReach(cfg, op, channelSelector).encode()
                    }
                    AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_XOVER -> {
                        val freqs = op.crossoverFreqsHz ?: return@runCatching null
                        val decoded = AudioReachMbdrcCrossoverCodec.decode(payload, isV2Param = false, hasLegacyVersionPrefix = true)
                        val padded = List(9) { slot -> freqs.getOrElse(slot) { 0 }.coerceAtLeast(0).toUInt() }
                        decoded.copy(
                            entries = decoded.entries.map { e ->
                                if (channelSelector.matches(e.channelMask)) e.copy(crossoverFreqsHz = padded) else e
                            },
                        ).encode()
                    }
                    AcdbKeyCatalog.LEGACY_PID_MBDRC_ENABLE,
                    AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE -> {
                        if (op.moduleEnabled != null && channelSelector.isAllChannels) {
                            ModuleEnableCodec.encode(
                                op.moduleEnabled,
                                payload.size,
                                ModuleEnableCodec.decodeVersionPrefix(payload),
                            )
                        } else {
                            val hasActiveTune = op.limiterEnabled == true ||
                                op.limiterThresholdDbfs != null ||
                                op.limiterHardThresholdDbfs != null ||
                                op.limiterMakeupGainDb != null ||
                                op.bandOverrides.isNotEmpty() ||
                                op.crossoverFreqsHz != null
                            if (hasActiveTune && !ModuleEnableCodec.decode(payload)) {
                                ModuleEnableCodec.encode(true, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload))
                            } else {
                                null
                            }
                        }
                    }
                    else -> null
                }
            }

            is AcdbRecipeOperation.AigTune -> when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_AIG_CONFIG,
                AcdbKeyCatalog.LEGACY_PID_VOICE_AIG_CONFIG -> {
                    val cfg = AcdbAigConfig.decode(payload)
                    op.initialGainDb?.let { cfg.withInitialGainDb(it).encode() }
                }
                AcdbKeyCatalog.LEGACY_PID_AIG_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_VOICE_MOD_ENABLE ->
                    op.enabled?.let {
                        ModuleEnableCodec.encode(it, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload))
                    }
                else -> null
            }

            is AcdbRecipeOperation.ParametricIirEq -> when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE -> {
                    val en = op.enabled ?: return@runCatching null
                    val cfg = LegacyMsiirEnableCodec.decode(payload)
                    cfg.copy(
                        entries = cfg.entries.map { e ->
                            if (channelSelector.matches(e.channelMask)) e.copy(enabled = en) else e
                        },
                    ).encode()
                }

                AcdbKeyCatalog.LEGACY_PID_MSIIR_PREGAIN -> {
                    if (op.pregainDb == null && op.pregainDeltaDb == null) return@runCatching null
                    val cfg = LegacyMsiirPregainCodec.decode(payload)
                    cfg.copy(
                        entries = cfg.entries.map { e ->
                            if (channelSelector.matches(e.channelMask)) {
                                e.withPregainDb(resolveTargetDb(e.pregainDb, op.pregainDb, op.pregainDeltaDb))
                            } else {
                                e
                            }
                        },
                    ).encode()
                }

                AcdbKeyCatalog.LEGACY_PID_MSIIR_CONFIG -> {
                    if (op.enabled == false && op.bands.isEmpty() && op.mode != AcdbIirPatchMode.FLATTEN_BYPASS) {
                        return@runCatching null
                    }
                    val fs = (rec.sampleRateHz ?: op.fallbackSampleRateHz).coerceIn(4_000, 384_000)
                    val cfg = LegacyMsiirBiquadCodec.decode(payload)
                    cfg.copy(
                        channelBanks = cfg.channelBanks.map { bank ->
                            if (channelSelector.matches(bank.channelMask)) {
                                bank.copy(
                                    stages = applyIirModeToLegacyBank(
                                        bankStages = bank.stages,
                                        op = op,
                                        sampleRateHz = fs,
                                        defaultPanFlag = 1u,
                                    ),
                                )
                            } else {
                                bank
                            }
                        },
                    ).encode()
                }

                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_IIR_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_IIR_AUX_ENABLE,
                AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_ENABLE ->
                    op.enabled?.let { LegacyIirBiquadCodec.encodeEnable(it) }

                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_PREGAIN,
                AcdbKeyCatalog.LEGACY_PID_IIR_PREGAIN,
                AcdbKeyCatalog.LEGACY_PID_IIR_AUX_PREGAIN -> {
                    if (op.pregainDb == null && op.pregainDeltaDb == null) return@runCatching null
                    val curDb = LegacyIirBiquadCodec.decodePregainDb(payload)
                    LegacyIirBiquadCodec.encodePregainDb(resolveTargetDb(curDb, op.pregainDb, op.pregainDeltaDb))
                }

                AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_CONFIG,
                AcdbKeyCatalog.LEGACY_PID_IIR_CONFIG_PARAMS,
                AcdbKeyCatalog.LEGACY_PID_IIR_AUX_CONFIG -> {
                    if (op.enabled == false && op.bands.isEmpty() && op.mode != AcdbIirPatchMode.FLATTEN_BYPASS) {
                        return@runCatching null
                    }
                    val fs = (rec.sampleRateHz ?: op.fallbackSampleRateHz).coerceIn(4_000, 384_000)
                    val cfg = LegacyIirBiquadCodec.decode(payload)
                    val defaultPan = cfg.stages.firstOrNull()?.legacyPanFlag ?: 1u
                    val newStages = applyIirModeToLegacyBank(
                        bankStages = cfg.stages,
                        op = op,
                        sampleRateHz = fs,
                        defaultPanFlag = defaultPan,
                    )
                    cfg.copy(stages = newStages).encode()
                }

                AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_CONFIG -> {
                    if (op.enabled == false && op.bands.isEmpty() && op.mode != AcdbIirPatchMode.FLATTEN_BYPASS) {
                        return@runCatching null
                    }
                    applyIirToPoplessEq(PoplessEqCodec.decode(payload), op).encode()
                }

                else -> null
            }

            is AcdbRecipeOperation.GainAndVolCtrlTune -> {
                val combinedDeltaDb: Double? = if (op.gainDeltaDb != null || abs(extraStepLiftDb) >= 1e-4) {
                    (op.gainDeltaDb ?: 0.0) + extraStepLiftDb
                } else {
                    null
                }
                val bal = op.stereoBalanceDb?.takeIf { abs(it) >= 0.05 }
                val balLeftDb = if (bal != null && bal > 0.0) -bal else 0.0
                val balRightDb = if (bal != null && bal < 0.0) bal else 0.0

                when (rec.paramId) {
                    AcdbKeyCatalog.LEGACY_PID_RX_CODEC_GAIN,
                    AcdbKeyCatalog.LEGACY_PID_TX_MIC_GAIN,
                    AcdbKeyCatalog.LEGACY_PID_MASTER_GAIN -> {
                        if (op.gainDb == null && combinedDeltaDb == null) return@runCatching null
                        val cfg = Q13GainCodec.decode(payload)
                        if (op.gainDb == null && cfg.gainQ13 == 0) return@runCatching null
                        cfg.withGainDb(resolveTargetDb(cfg.gainDb, op.gainDb, combinedDeltaDb)).encode()
                    }

                    AcdbKeyCatalog.LEGACY_PID_STEREO_GAIN -> {
                        val st = Q13StereoGainConfig.decode(payload)
                        val hasAny = op.stereoLeftGainDb != null ||
                            op.stereoRightGainDb != null ||
                            op.gainDb != null ||
                            combinedDeltaDb != null ||
                            bal != null
                        if (!hasAny) return@runCatching null
                        val leftDb = op.stereoLeftGainDb ?: (resolveTargetDb(st.left.gainDb, op.gainDb, combinedDeltaDb) + balLeftDb)
                        val rightDb = op.stereoRightGainDb ?: (resolveTargetDb(st.right.gainDb, op.gainDb, combinedDeltaDb) + balRightDb)
                        st.withStereoGainDb(leftDb, rightDb).encode()
                    }

                    AcdbKeyCatalog.LEGACY_PID_VOL_CTRL_SOFT_STEPPING -> {
                        val isSoftPause = rec.moduleId == AcdbKeyCatalog.LEGACY_MID_SOFT_PAUSE
                        val targetPeriod = if (isSoftPause) {
                            op.softPauseRampUpMs ?: op.softPauseRampDownMs
                        } else {
                            op.rampPeriodMs
                        }
                        val targetCurve = if (isSoftPause) op.softPauseRampCurve else op.rampingCurve
                        val targetStep = if (isSoftPause) null else op.rampStepMicros
                        if (targetPeriod == null && targetStep == null && targetCurve == null) {
                            return@runCatching null
                        }
                        val ramp = VolCtrlRampParams.decode(payload)
                        ramp.copy(
                            periodMs = targetPeriod ?: ramp.periodMs,
                            stepMicros = targetStep ?: ramp.stepMicros,
                            rampingCurve = targetCurve ?: ramp.rampingCurve,
                        ).encode()
                    }
                    else -> null
                }
            }

            is AcdbRecipeOperation.BassAndPbeTune -> when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_PBE_ENABLE -> {
                    val wantEnable = op.pbeEnabled
                        ?: if (op.realBassMixRatio != null || op.bassColorRatio != null ||
                            op.pbeMakeupGainDb != null || op.pbeCompThresholdDbfs != null
                        ) {
                            true
                        } else {
                            null
                        }
                    wantEnable?.let {
                        ModuleEnableCodec.encode(it, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload))
                    }
                }
                AcdbKeyCatalog.LEGACY_PID_PBE_CONFIG -> {
                    val pbe = AcdbPbeCodec.decode(payload)
                    pbe.withTuning(
                        realBassMixRatio = op.realBassMixRatio ?: pbe.realBassMixRatio,
                        bassColorRatio = op.bassColorRatio ?: pbe.bassColorRatio,
                        makeupGainDb = op.pbeMakeupGainDb ?: pbe.makeupGainDb,
                        compThresholdDbfs = op.pbeCompThresholdDbfs ?: pbe.compThresholdDbfs,
                    ).encode()
                }
                AcdbKeyCatalog.LEGACY_PID_BASS_BOOST_ENABLE ->
                    op.bassBoostEnabled?.let {
                        ModuleEnableCodec.encode(it, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload))
                    }
                AcdbKeyCatalog.LEGACY_PID_VIRTUALIZER_ENABLE ->
                    op.virtualizerEnabled?.let {
                        ModuleEnableCodec.encode(it, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload))
                    }
                AcdbKeyCatalog.LEGACY_PID_REVERB_ENABLE ->
                    op.reverbEnabled?.let {
                        ModuleEnableCodec.encode(it, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload))
                    }
                else -> null
            }

            is AcdbRecipeOperation.SpeakerProtectionTune -> when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_SP_ENABLE ->
                    op.masterEnabled?.let {
                        ModuleEnableCodec.encode(it, payload.size, ModuleEnableCodec.decodeVersionPrefix(payload))
                    }

                AcdbKeyCatalog.LEGACY_PID_SP_STATIC_CFG -> {
                    var cfg = SpV2StaticConfigCodec.decode(payload).withFeatures(
                        hpf = op.hpfFeatureEnabled,
                        thermal = op.thermalFeatureEnabled,
                        excursion = op.excursionFeatureEnabled,
                        acm = op.acmFeatureEnabled,
                    )
                    op.hpfOrder?.let { order ->
                        val stages = when {
                            order <= 0 -> 0
                            order <= 2 -> 1
                            order <= 4 -> 2
                            else -> ((order + 1) / 2).coerceIn(1, 5)
                        }
                        cfg = cfg.withNumHpfStages(stages)
                    }
                    cfg.encode()
                }

                AcdbKeyCatalog.LEGACY_PID_SP_HPF_CFG -> {
                    val fs = (rec.sampleRateHz ?: op.fallbackSampleRateHz).coerceIn(8_000, 384_000)
                    val cfg = SpV2HpfConfigCodec.decode(payload)
                    val targetOrder = op.hpfOrder ?: cfg.estimateOrder(fs).takeIf { it > 0 } ?: 4
                    val targetCutoff = op.hpfCutoffHz ?: cfg.estimateCutoffHz(fs) ?: 100.0
                    cfg.withButterworthHpf(
                        cutoffHz = targetCutoff,
                        order = targetOrder,
                        sampleRateHz = fs,
                    ).encode()
                }

                AcdbKeyCatalog.LEGACY_PID_SP_EX_CFG -> {
                    var cfg = SpV2ExcursionConfigCodec.decode(payload)
                    op.xmaxMm?.let { cfg = cfg.withXmaxMm(it) }
                    op.excursionModelScaleDb?.let { cfg = cfg.withModelScaleDb(it) }
                    op.excursionGainLimitDb?.let { cfg = cfg.withExcursionGainLimitDb(it) }
                    cfg.encode()
                }

                AcdbKeyCatalog.LEGACY_PID_SP_TH_CFG ->
                    op.tmaxCelsius?.let { SpV2ThermalConfigCodec.decode(payload).withTmaxCelsius(it).encode() }

                AcdbKeyCatalog.LEGACY_PID_SP_ACM_CFG ->
                    op.tmarginCelsius?.let { SpV2AcmConfigCodec.decode(payload).withTmarginCelsius(it).encode() }

                else -> null
            }

            is AcdbRecipeOperation.ModuleEnableOverride -> when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE -> {
                    val cfg = LegacyMsiirEnableCodec.decode(payload)
                    cfg.copy(
                        entries = cfg.entries.map { e ->
                            if (channelSelector.matches(e.channelMask)) e.copy(enabled = op.enabled) else e
                        },
                    ).encode()
                }
                else -> ModuleEnableCodec.encode(
                    enabled = op.enabled,
                    byteWidth = if (payload.size == 2 || payload.size == 8) payload.size else 4,
                    versionPrefix = ModuleEnableCodec.decodeVersionPrefix(payload),
                )
            }

            is AcdbRecipeOperation.TypedBlobPatch ->
                applyTypedBlobPatch(payload, op)

            is AcdbRecipeOperation.MfcAndResamplerTune -> when (rec.paramId) {
                AcdbKeyCatalog.LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG -> {
                    if (op.legacyResamplerMode == null && op.legacyResamplerDelayType == null) {
                        return@runCatching null
                    }
                    if (payload.size != LegacyResamplerModeConfig.BYTE_SIZE) {
                        warnings += "Legacy dev=${rec.deviceId} THD resampler mode-config: unexpected ${payload.size} B payload (expected ${LegacyResamplerModeConfig.BYTE_SIZE}), skipped"
                        null
                    } else {
                        val cfg = LegacyResamplerModeConfig.decode(payload)
                        cfg.copy(
                            dynamicMode = op.legacyResamplerMode?.coerceIn(0, 1) ?: cfg.dynamicMode,
                            delayType = op.legacyResamplerDelayType?.coerceIn(0, 1) ?: cfg.delayType,
                        ).encode()
                    }
                }
                else -> null
            }

            is AcdbRecipeOperation.SalLimiterTune,
            is AcdbRecipeOperation.CrossGraphClone -> null
        }
    }.getOrElse { err ->
        warnings += "Legacy dev=${rec.deviceId} MID=0x${rec.moduleId.toString(16)} PID=0x${rec.paramId.toString(16)}: ${err.message}"
        null
    }

    // ========================================================================
    // Shared Fixed-Point Transform Helpers
    // ========================================================================

    private fun resolveTargetDb(
        currentDb: Double,
        explicitDb: Double?,
        deltaDb: Double?,
    ): Double {
        val base = explicitDb ?: currentDb
        return if (deltaDb != null) base + deltaDb else base
    }

    private data class SteppedGainRow(
        val rowSlotKey: Pair<Int, Int>,
        val stepOrderHint: Long,
        val currentDb: Double,
    )

    private fun buildAudioReachVolumeMidLiftMap(
        db: AudioReachDatabase,
        target: AcdbTargetSelector,
        index: AudioReachGraphIndex,
        midLiftDb: Double,
        readCurrentPayload: (AudioReachParamRecord) -> ByteArray,
    ): Map<Pair<Int, Int>, Double> {
        val steppedPids = setOf(
            AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN,
            AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN,
            AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2,
        )
        data class GroupKey(
            val domain: AudioReachCalDomain,
            val subgraphId: UInt,
            val instanceId: UInt,
            val paramId: UInt,
            val nonVolCkv: List<AcdbKeyVal>,
        )

        val targetsToScan = buildList {
            add(target)
            if (target.syncRuntimeModuleTags && target.calDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST) {
                add(target.copy(calDomain = AudioReachCalDomain.MODULE_TAG_TKV))
            }
        }

        val groups = LinkedHashMap<GroupKey, MutableMap<Pair<Int, Int>, SteppedGainRow>>()
        for (scanTarget in targetsToScan) {
            for (rec in db.parameters) {
                if (rec.paramId !in steppedPids) continue
                val volKv = rec.keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_VOLUME } ?: continue
                if (!matchesAudioReachSelector(rec, scanTarget, index)) continue
                val payload = readCurrentPayload(rec)
                val curDb = runCatching {
                    when (rec.paramId) {
                        AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN -> Q13GainCodec.decode(payload).gainDb
                        else -> {
                            val isV2 = rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2
                            val cfg = VolCtrlMultichannelGainCodec.decode(payload, isV2Param = isV2)
                            cfg.entries.filter { target.channelSelector.matches(it.channelMask) }
                                .maxOfOrNull { it.gainDb }
                        }
                    }
                }.getOrNull() ?: continue
                val gk = GroupKey(
                    domain = rec.domain,
                    subgraphId = rec.subgraphId,
                    instanceId = rec.instanceId,
                    paramId = rec.paramId,
                    nonVolCkv = rec.keyVector.filter { it.keyId != AcdbKeyCatalog.KEY_VOLUME },
                )
                groups.getOrPut(gk) { LinkedHashMap() }[rec.rowSlotKey] = SteppedGainRow(
                    rowSlotKey = rec.rowSlotKey,
                    stepOrderHint = -(volKv.valueId.toLong()),
                    currentDb = curDb,
                )
            }
        }

        // Filter to real attenuating tables (>=3 steps & >=1 dB span); if both MASTER_GAIN and MULTICHANNEL_GAIN
        // vary on the same instance, prefer MULTICHANNEL_GAIN so mid-lift is never applied twice in series.
        val validGroups = groups.filterValues { rows ->
            rows.size >= 3 && (rows.values.maxOf { it.currentDb } - rows.values.minOf { it.currentDb }) >= 1.0
        }
        val deltaBySlot = HashMap<Pair<Int, Int>, Double>()
        for ((gk, rowsMap) in validGroups) {
            if (gk.paramId == AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN) {
                val hasMcSibling = validGroups.keys.any {
                    it.domain == gk.domain &&
                        it.subgraphId == gk.subgraphId &&
                        it.instanceId == gk.instanceId &&
                        it.nonVolCkv == gk.nonVolCkv &&
                        it.paramId != AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN
                }
                if (hasMcSibling) continue
            }
            val ascending = rowsMap.values.sortedWith(
                compareBy<SteppedGainRow> { it.currentDb }.thenBy { it.stepOrderHint },
            )
            val reshaped = AcdbVolumeCurveMath.reshapeAscendingSteps(
                ascendingStockDb = ascending.map { it.currentDb },
                midLiftDb = midLiftDb,
            )
            for (i in ascending.indices) {
                val diff = reshaped[i] - ascending[i].currentDb
                if (abs(diff) >= 1e-4) {
                    deltaBySlot[ascending[i].rowSlotKey] = diff
                }
            }
        }
        return deltaBySlot
    }

    private fun buildLegacyVolumeMidLiftMap(
        db: LegacyQcmsnddbDatabase,
        target: AcdbTargetSelector,
        midLiftDb: Double,
        readCurrentPayload: (LegacyParamRecord) -> ByteArray,
    ): Map<Pair<Int, Int>, Double> {
        val steppedPids = setOf(
            AcdbKeyCatalog.LEGACY_PID_MASTER_GAIN,
            AcdbKeyCatalog.LEGACY_PID_STEREO_GAIN,
            AcdbKeyCatalog.LEGACY_PID_RX_CODEC_GAIN,
        )
        data class LegacyGroupKey(
            val table: com.nlsound.core.audio.acdb.LegacyCalTable,
            val deviceId: Int,
            val appType: Int?,
            val moduleId: UInt,
            val paramId: UInt,
        )

        val groups = LinkedHashMap<LegacyGroupKey, MutableMap<Pair<Int, Int>, SteppedGainRow>>()
        for (rec in db.parameters) {
            if (rec.paramId !in steppedPids) continue
            if (rec.table != com.nlsound.core.audio.acdb.LegacyCalTable.AVOL_VOLUME_STEP && rec.volumeStepIndex == null) {
                continue
            }
            if (!matchesLegacySelector(rec, target)) continue
            val payload = readCurrentPayload(rec)
            val curDb = runCatching {
                if (rec.paramId == AcdbKeyCatalog.LEGACY_PID_STEREO_GAIN) {
                    val st = Q13StereoGainConfig.decode(payload)
                    (st.left.gainDb + st.right.gainDb) * 0.5
                } else {
                    val q13 = Q13GainCodec.decode(payload)
                    if (q13.gainQ13 == 0) return@runCatching null
                    q13.gainDb
                }
            }.getOrNull() ?: continue
            val gk = LegacyGroupKey(rec.table, rec.deviceId, rec.appType, rec.moduleId, rec.paramId)
            groups.getOrPut(gk) { LinkedHashMap() }[rec.rowSlotKey] = SteppedGainRow(
                rowSlotKey = rec.rowSlotKey,
                stepOrderHint = -(rec.volumeStepIndex?.toLong() ?: 0L),
                currentDb = curDb,
            )
        }

        val deltaBySlot = HashMap<Pair<Int, Int>, Double>()
        for ((_, rowsMap) in groups) {
            if (rowsMap.size < 3) continue
            val span = rowsMap.values.maxOf { it.currentDb } - rowsMap.values.minOf { it.currentDb }
            if (span < 1.0) continue
            val ascending = rowsMap.values.sortedWith(
                compareBy<SteppedGainRow> { it.currentDb }.thenBy { it.stepOrderHint },
            )
            val reshaped = AcdbVolumeCurveMath.reshapeAscendingSteps(
                ascendingStockDb = ascending.map { it.currentDb },
                midLiftDb = midLiftDb,
            )
            for (i in ascending.indices) {
                val diff = reshaped[i] - ascending[i].currentDb
                if (abs(diff) >= 1e-4) {
                    deltaBySlot[ascending[i].rowSlotKey] = diff
                }
            }
        }
        return deltaBySlot
    }

    private fun applyMbdrcBypassAudioReach(
        cfg: AudioReachMbdrcConfig,
        op: AcdbRecipeOperation.MbdrcBypass,
        channelSelector: AcdbChannelSelector,
    ): AudioReachMbdrcConfig {
        if (channelSelector.isAllChannels && op.bypassLimiter && op.bypassSubbandCompression) {
            return cfg.withAllDynamicsBypassed(op.resetSubbandMakeupToZeroDb)
        }
        val newLimiterMode = if (channelSelector.isAllChannels && op.bypassLimiter) 0 else cfg.limiterMode
        val updatedChannels = cfg.channelConfigs.map { ch ->
            if (!channelSelector.matches(ch.channelMask)) {
                ch
            } else {
                val lim = if (op.bypassLimiter) ch.limiter.withZeroDbfsBypass() else ch.limiter
                val bands = if (op.bypassSubbandCompression) {
                    ch.bands.map { it.withCompressionBypassed(op.resetSubbandMakeupToZeroDb) }
                } else {
                    ch.bands
                }
                val mutes = if (op.bypassSubbandCompression) List(ch.bandMutes.size) { 0 } else ch.bandMutes
                ch.copy(limiter = lim, bands = bands, bandMutes = mutes)
            }
        }
        return cfg.copy(limiterMode = newLimiterMode, channelConfigs = updatedChannels)
    }

    private fun applyMbdrcBypassLegacy(
        cfg: LegacyMbdrcConfig,
        op: AcdbRecipeOperation.MbdrcBypass,
    ): LegacyMbdrcConfig {
        if (op.bypassLimiter && op.bypassSubbandCompression) {
            return cfg.withAllDynamicsBypassed(op.resetSubbandMakeupToZeroDb)
        }
        val hdr = if (op.bypassLimiter) cfg.header.withZeroDbfsBypass() else cfg.header
        val bands = if (op.bypassSubbandCompression) {
            cfg.bands.map { it.withCompressionBypassed(op.resetSubbandMakeupToZeroDb) }
        } else {
            cfg.bands
        }
        return cfg.copy(header = hdr, bands = bands)
    }

    private fun applyMbdrcTuneAudioReach(
        cfg: AudioReachMbdrcConfig,
        op: AcdbRecipeOperation.MbdrcTune,
        channelSelector: AcdbChannelSelector,
    ): AudioReachMbdrcConfig {
        val newMode = when {
            !channelSelector.isAllChannels -> cfg.limiterMode
            op.limiterEnabled == true -> if (cfg.limiterMode == 0) 1 else cfg.limiterMode
            op.limiterEnabled == false -> 0
            else -> cfg.limiterMode
        }
        val updatedChannels = cfg.channelConfigs.map { ch ->
            if (!channelSelector.matches(ch.channelMask)) {
                ch
            } else {
                var lim: AcdbLimiterConfig = ch.limiter
                if (op.limiterThresholdDbfs != null || op.limiterHardThresholdDbfs != null || op.limiterMakeupGainDb != null) {
                    val thr = op.limiterThresholdDbfs ?: lim.thresholdDbfs
                    val hard = op.limiterHardThresholdDbfs ?: op.limiterThresholdDbfs ?: lim.hardThresholdDbfs
                    val mk = op.limiterMakeupGainDb ?: lim.makeupGainDb
                    lim = lim.withThresholdsDbfs(thr, hard, mk)
                } else if (op.limiterEnabled == false) {
                    lim = lim.withZeroDbfsBypass()
                }
                val newBands = ch.bands.mapIndexed { bIdx, b ->
                    applyBandOverridesToSubband(b, bIdx, op.bandOverrides)
                }
                val newMutes = ch.bandMutes.mapIndexed { bIdx, curMute ->
                    val muteOverride = op.bandOverrides
                        .lastOrNull { (it.bandIndex == -1 || it.bandIndex == bIdx) && it.muted != null }
                        ?.muted
                    if (muteOverride != null) (if (muteOverride) 1 else 0) else curMute
                }
                ch.copy(limiter = lim, bands = newBands, bandMutes = newMutes)
            }
        }
        return cfg.copy(limiterMode = newMode, channelConfigs = updatedChannels)
    }

    private fun applyBandOverridesToSubband(
        band: MbdrcSubbandConfig,
        bandIndex: Int,
        overrides: List<MbdrcBandOverride>,
    ): MbdrcSubbandConfig {
        var cur = band
        for (ov in overrides) {
            if (ov.bandIndex != -1 && ov.bandIndex != bandIndex) continue
            val mk = resolveTargetDb(cur.makeupGainDb, ov.makeupGainDb, ov.makeupGainDeltaDb)
            cur = cur.withTuning(
                drcEnabled = ov.drcEnabled ?: cur.isDrcEnabled,
                makeupGainDb = mk,
                downCompThresholdDbfs = ov.downCompThresholdDbfs ?: cur.downCompThresholdDbfs,
                downCompRatio = ov.downCompRatio ?: cur.downCompRatio,
                upCompThresholdDbfs = ov.upCompThresholdDbfs ?: cur.upCompThresholdDbfs,
                upCompSlope = ov.upCompSlope ?: cur.upCompSlope,
                downExpThresholdDbfs = ov.downExpThresholdDbfs ?: cur.downExpThresholdDbfs,
                downExpSlope = ov.downExpSlope ?: cur.downExpSlope,
                downExpMinGainDb = ov.downExpMinGainDb ?: cur.downExpMinGainDb,
            )
        }
        return cur
    }

    private fun applyIirModeToMsiirBank(
        bankStages: List<QualcommFixedPointBiquad>,
        op: AcdbRecipeOperation.ParametricIirEq,
        sampleRateHz: Int,
    ): List<QualcommFixedPointBiquad> {
        val cap = op.maxStagesCap.coerceIn(1, 32)
        val synthesized = op.bands.map { spec ->
            QualcommFixedPointBiquad.fromNormalized(BiquadDspMath.synthesizeRbj(spec, sampleRateHz))
        }
        return when (op.mode) {
            AcdbIirPatchMode.FLATTEN_BYPASS -> {
                val n = if (op.preserveFactoryStageCount) bankStages.size.coerceAtLeast(1) else 1
                List(n.coerceAtMost(cap)) { QualcommFixedPointBiquad.UNITY_BYPASS_STAGE }
            }
            AcdbIirPatchMode.REPLACE_CASCADE -> {
                if (op.preserveFactoryStageCount && bankStages.isNotEmpty()) {
                    List(bankStages.size.coerceAtMost(cap)) { idx ->
                        synthesized.getOrElse(idx) { QualcommFixedPointBiquad.UNITY_BYPASS_STAGE }
                    }
                } else {
                    synthesized.ifEmpty { listOf(QualcommFixedPointBiquad.UNITY_BYPASS_STAGE) }.take(cap)
                }
            }
            AcdbIirPatchMode.APPEND_CASCADE -> {
                val activeFactory = bankStages.filterNot { it.toNormalized().isUnityBypass }
                val combined = (activeFactory + synthesized)
                    .ifEmpty { listOf(QualcommFixedPointBiquad.UNITY_BYPASS_STAGE) }
                    .take(cap)
                if (op.preserveFactoryStageCount && combined.size < bankStages.size) {
                    combined + List(bankStages.size - combined.size) { QualcommFixedPointBiquad.UNITY_BYPASS_STAGE }
                } else {
                    combined
                }
            }
        }
    }

    private fun applyIirModeToLegacyBank(
        bankStages: List<QualcommFixedPointBiquad>,
        op: AcdbRecipeOperation.ParametricIirEq,
        sampleRateHz: Int,
        defaultPanFlag: UShort,
    ): List<QualcommFixedPointBiquad> {
        val cap = op.maxStagesCap.coerceIn(1, 20)
        val synthesized = op.bands.mapIndexed { idx, spec ->
            val pan = bankStages.getOrNull(idx)?.legacyPanFlag ?: defaultPanFlag
            QualcommFixedPointBiquad.fromNormalized(
                biquad = BiquadDspMath.synthesizeRbj(spec, sampleRateHz),
                legacyPanFlag = pan,
            )
        }
        return when (op.mode) {
            AcdbIirPatchMode.FLATTEN_BYPASS -> {
                val n = if (op.preserveFactoryStageCount) bankStages.size.coerceAtLeast(1) else 1
                List(n.coerceAtMost(cap)) { idx ->
                    val pan = bankStages.getOrNull(idx)?.legacyPanFlag ?: defaultPanFlag
                    QualcommFixedPointBiquad.UNITY_BYPASS_STAGE.copy(legacyPanFlag = pan)
                }
            }
            AcdbIirPatchMode.REPLACE_CASCADE -> {
                if (op.preserveFactoryStageCount && bankStages.isNotEmpty()) {
                    List(bankStages.size.coerceAtMost(cap)) { idx ->
                        val pan = bankStages.getOrNull(idx)?.legacyPanFlag ?: defaultPanFlag
                        synthesized.getOrElse(idx) {
                            QualcommFixedPointBiquad.UNITY_BYPASS_STAGE.copy(legacyPanFlag = pan)
                        }
                    }
                } else {
                    synthesized.ifEmpty {
                        listOf(QualcommFixedPointBiquad.UNITY_BYPASS_STAGE.copy(legacyPanFlag = defaultPanFlag))
                    }.take(cap)
                }
            }
            AcdbIirPatchMode.APPEND_CASCADE -> {
                val activeFactory = bankStages.filterNot { it.toNormalized().isUnityBypass }
                val combined = (activeFactory + synthesized.map { it.copy(legacyPanFlag = defaultPanFlag) })
                    .ifEmpty { listOf(QualcommFixedPointBiquad.UNITY_BYPASS_STAGE.copy(legacyPanFlag = defaultPanFlag)) }
                    .take(cap)
                if (op.preserveFactoryStageCount && combined.size < bankStages.size) {
                    combined + List(bankStages.size - combined.size) {
                        QualcommFixedPointBiquad.UNITY_BYPASS_STAGE.copy(legacyPanFlag = defaultPanFlag)
                    }
                } else {
                    combined
                }
            }
        }
    }

    private fun applyIirToPoplessEq(
        cfg: PoplessEqConfig,
        op: AcdbRecipeOperation.ParametricIirEq,
    ): PoplessEqConfig {
        val nextPregainQ27 = if (op.pregainDb != null || op.pregainDeltaDb != null) {
            val db = resolveTargetDb(cfg.pregainDb, op.pregainDb, op.pregainDeltaDb)
            AcdbDspFixedPoint.dbToQLinear(db, AcdbDspFixedPoint.Q27_ONE)
        } else if (op.mode == AcdbIirPatchMode.FLATTEN_BYPASS) {
            AcdbDspFixedPoint.Q27_ONE
        } else {
            cfg.pregainQ27
        }

        return when (op.mode) {
            AcdbIirPatchMode.FLATTEN_BYPASS -> cfg.withFlatZeroGain().copy(pregainQ27 = nextPregainQ27)
            AcdbIirPatchMode.REPLACE_CASCADE -> {
                val newBands = op.bands.mapIndexed { idx, spec -> rbjToPoplessBand(spec, idx) }
                cfg.copy(
                    pregainQ27 = nextPregainQ27,
                    presetId = PoplessEqConfig.CUSTOM_PRESET_ID,
                    bands = newBands,
                )
            }
            AcdbIirPatchMode.APPEND_CASCADE -> {
                val baseIdx = cfg.bands.size
                val appended = op.bands.mapIndexed { idx, spec -> rbjToPoplessBand(spec, baseIdx + idx) }
                cfg.copy(
                    pregainQ27 = nextPregainQ27,
                    presetId = PoplessEqConfig.CUSTOM_PRESET_ID,
                    bands = (cfg.bands + appended).take(op.maxStagesCap.coerceIn(1, 32)),
                )
            }
        }
    }

    private fun rbjToPoplessBand(spec: RbjFilterSpec, index: Int): PoplessEqBand {
        val pType = when (spec.type) {
            RbjFilterType.BYPASS -> PoplessEqBand.TYPE_NONE
            RbjFilterType.LOW_SHELF -> PoplessEqBand.TYPE_BASS_BOOST_SHELF
            RbjFilterType.HIGH_PASS, RbjFilterType.FIRST_ORDER_HIGH_PASS -> PoplessEqBand.TYPE_BASS_CUT_HPF
            RbjFilterType.HIGH_SHELF -> PoplessEqBand.TYPE_TREBLE_BOOST_SHELF
            RbjFilterType.LOW_PASS, RbjFilterType.FIRST_ORDER_LOW_PASS -> PoplessEqBand.TYPE_TREBLE_CUT_LPF
            RbjFilterType.NOTCH -> 6
            else -> PoplessEqBand.TYPE_BAND_PEAKING
        }
        return PoplessEqBand(
            filterType = pType,
            centerFreqMillihertz = (spec.frequencyHz * 1000.0).roundToInt().coerceAtLeast(1_000),
            gainMillibels = (spec.gainDb * 100.0).roundToInt(),
            qualityFactorQ8 = (spec.q.coerceIn(0.1, 32.0) * AcdbDspFixedPoint.Q8_ONE.toDouble()).roundToInt().coerceAtLeast(1),
            bandIndex = index,
        )
    }

    fun previewTypedBlobPatch(
        payload: ByteArray,
        op: AcdbRecipeOperation.TypedBlobPatch,
    ): ByteArray = applyTypedBlobPatch(payload, op)

    private fun applyTypedBlobPatch(
        payload: ByteArray,
        op: AcdbRecipeOperation.TypedBlobPatch,
    ): ByteArray {
        var bytes = op.replaceRawHex?.takeIf { it.isNotBlank() }?.let { AcdbTypedBlobCodec.parseHex(it) }
            ?: payload.copyOf()
        for (edit in op.cellEdits) {
            bytes = when {
                edit.valueType != null ->
                    AcdbTypedBlobCodec.patchCell(
                        bytes = bytes,
                        byteOffset = edit.byteOffset,
                        valueType = edit.valueType,
                        newNumericValue = edit.newValue,
                    )
                edit.customQByteWidth != null && edit.customQFractionalBits != null ->
                    AcdbTypedBlobCodec.patchCustomQ(
                        bytes = bytes,
                        byteOffset = edit.byteOffset,
                        byteWidth = edit.customQByteWidth,
                        fractionalBits = edit.customQFractionalBits,
                        newValue = edit.newValue,
                    )
                else -> bytes
            }
        }
        return bytes
    }

    private val AUDIO_REACH_GAIN_VALUE_PIDS: Set<UInt> = setOf(
        AcdbKeyCatalog.PID_GAIN,
        AcdbKeyCatalog.PID_GAIN_MODULE_GAIN,
        AcdbKeyCatalog.PID_VOL_CTRL_MASTER_GAIN,
        AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN,
        AcdbKeyCatalog.PID_VOL_CTRL_MULTICHANNEL_GAIN_V2,
    )

    private val LEGACY_GAIN_VALUE_PIDS: Set<UInt> = setOf(
        AcdbKeyCatalog.LEGACY_PID_RX_CODEC_GAIN,
        AcdbKeyCatalog.LEGACY_PID_TX_MIC_GAIN,
        AcdbKeyCatalog.LEGACY_PID_MASTER_GAIN,
        AcdbKeyCatalog.LEGACY_PID_STEREO_GAIN,
    )
}
