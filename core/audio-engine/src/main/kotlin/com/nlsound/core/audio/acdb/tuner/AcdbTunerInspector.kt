package com.nlsound.core.audio.acdb.tuner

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
import com.nlsound.core.audio.acdb.LegacyPlatformDictionary
import com.nlsound.core.audio.acdb.LegacyQcmsnddbDatabase
import com.nlsound.core.audio.acdb.ParsedAcdbContainer
import com.nlsound.core.audio.acdb.codec.AcdbChannelMask
import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.AcdbLimiterConfig
import com.nlsound.core.audio.acdb.codec.AcdbPbeConfig
import com.nlsound.core.audio.acdb.codec.AudioReachDrcConfig
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcConfig
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCrossoverFreqs
import com.nlsound.core.audio.acdb.codec.AudioReachSpDynamicConfig
import com.nlsound.core.audio.acdb.codec.AudioReachSpLayout
import com.nlsound.core.audio.acdb.codec.AudioReachSpStaticConfig
import com.nlsound.core.audio.acdb.codec.BiquadDspMath
import com.nlsound.core.audio.acdb.codec.DecodedAcdbParam
import com.nlsound.core.audio.acdb.codec.LegacyIirBiquadConfig
import com.nlsound.core.audio.acdb.codec.LegacyMbdrcConfig
import com.nlsound.core.audio.acdb.codec.LegacyMsiirEnableConfig
import com.nlsound.core.audio.acdb.codec.LegacyMsiirPregainConfig
import com.nlsound.core.audio.acdb.codec.LegacyResamplerModeConfig
import com.nlsound.core.audio.acdb.codec.MsiirBiquadConfig
import com.nlsound.core.audio.acdb.codec.MsiirEnableConfig
import com.nlsound.core.audio.acdb.codec.MsiirPregainConfig
import com.nlsound.core.audio.acdb.codec.PoplessEqConfig
import com.nlsound.core.audio.acdb.codec.SoftPauseRampParams
import com.nlsound.core.audio.acdb.codec.SpV2AcmConfig
import com.nlsound.core.audio.acdb.codec.SpV2ExcursionConfig
import com.nlsound.core.audio.acdb.codec.SpV2HpfConfig
import com.nlsound.core.audio.acdb.codec.SpV2StaticConfig
import com.nlsound.core.audio.acdb.codec.SpV2ThermalConfig
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import java.util.Locale

/**
 * Zero-QWSP stock ACDB inspector feeding the Friendly Visual Tuner.
 *
 * Strictly isolates output-exclusive `Device` / `DevicePP` subgraphs per playback tract
 * (`SPEAKER`, `HEADPHONES`, `BLUETOOTH`, `USB`) from shared Offload `StreamPP` subgraphs
 * and from capture / EC-ref / VI-feedback graphs, while extracting true `MODULE_ENABLE`
 * (`0x08001026`), `SAL_LIMITER_ENABLE` (`0x0800101e`), baseline vs stepped `VOL_CTRL` gains
 * + ramp period, `MFC` runtime `CDLU`/`MTLU` format clamps, and OEM/SmartPA profile clone options.
 */
object AcdbTunerInspector {

    private data class PartitionedAudioReachDb(
        val fileName: String,
        val db: AudioReachDatabase,
        val partition: AcdbKeyCatalog.AudioReachSubgraphPartition,
    )

    fun inspectFiles(
        stockFiles: Map<String, ByteArray>,
        audioReachDictionary: AcdbExternalDictionary = AcdbExternalDictionary(),
        legacyDictionary: LegacyPlatformDictionary = LegacyPlatformDictionary(),
        micHardwareTruth: AcdbMicHardwareTruth = AcdbMicHardwareTruth.fromLegacyDictionary(legacyDictionary),
    ): AcdbTunerWorkspaceSnapshot {
        val warnings = mutableListOf<String>()
        val parsedFileNames = mutableListOf<String>()
        var skippedSidecars = 0
        var detectedGen = AcdbGeneration.UNKNOWN

        val arDbs = mutableListOf<PartitionedAudioReachDb>()
        val legDbs = mutableListOf<Pair<String, LegacyQcmsnddbDatabase>>()

        for ((path, bytes) in stockFiles) {
            val fileName = path.substringAfterLast('/')
            if (!fileName.endsWith(".acdb", ignoreCase = true)) {
                skippedSidecars++
                continue
            }
            when (
                val parsed = AcdbContainerParser.parse(
                    bytes = bytes,
                    sourcePath = path,
                    audioReachDictionary = audioReachDictionary,
                    legacyDictionary = legacyDictionary,
                )
            ) {
                is AcdbParseResult.Success -> {
                    when (val c = parsed.container) {
                        is ParsedAcdbContainer.AudioReach -> {
                            detectedGen = AcdbGeneration.AUDIO_REACH
                            parsedFileNames += fileName
                            arDbs += PartitionedAudioReachDb(
                                fileName = fileName,
                                db = c.db,
                                partition = AcdbKeyCatalog.partitionAudioReachSubgraphs(c.db),
                            )
                        }

                        is ParsedAcdbContainer.LegacyQcmsnddb -> {
                            if (detectedGen == AcdbGeneration.UNKNOWN) {
                                detectedGen = AcdbGeneration.LEGACY_QCMSNDDB
                            }
                            parsedFileNames += fileName
                            legDbs += fileName to c.db
                        }
                    }
                }

                is AcdbParseResult.ZeroedEmptyFile,
                is AcdbParseResult.UnsupportedFormat,
                -> {
                    skippedSidecars++
                }

                is AcdbParseResult.CorruptedContainer -> {
                    warnings += "$fileName: ${parsed.reason}"
                }
            }
        }

        val tracts = LinkedHashMap<AcdbTractCategory, AcdbTractSnapshot>()
        for (cat in FRIENDLY_ACDB_TRACTS) {
            val arSnap = if (arDbs.isNotEmpty()) inspectAudioReachTract(cat, arDbs, audioReachDictionary, micHardwareTruth) else null
            val legSnap = if (legDbs.isNotEmpty()) inspectLegacyTract(cat, legDbs, micHardwareTruth) else null
            val merged = mergeTractSnapshots(cat, arSnap, legSnap)
            if (merged != null) {
                tracts[cat] = merged
            }
        }

        val sharedStreamPp = (if (arDbs.isNotEmpty()) inspectSharedStreamPp(arDbs) else null)
            ?: (if (legDbs.isNotEmpty()) inspectLegacySharedStreamPp(legDbs) else null)
        val globalResampler = if (arDbs.isNotEmpty()) inspectGlobalPlaybackResamplers(arDbs) else null
        val tractAliases = detectLegacyTractAliases(tracts, legDbs, legacyDictionary)

        val acdbSmartPaBase = com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot(
            family = com.nlsound.core.smartpa.model.AmpFamily.UNKNOWN,
        )
        val withTfa = com.nlsound.core.audio.acdb.tfa.AcdbTfaSpeakerBoostBridge.enrichWorkspaceWithAcdbTfaDsp(
            workspace = acdbSmartPaBase,
            acdbFiles = stockFiles,
            audioReachDictionary = audioReachDictionary,
        )
        val withAwinic = com.nlsound.core.audio.acdb.awinic.AcdbAwinicSktuneBridge.enrichWorkspaceWithAcdbAwinicSktune(
            workspace = withTfa,
            acdbFiles = stockFiles,
            audioReachDictionary = audioReachDictionary,
        )
        val hasVendorSmartPa = withAwinic.dspEqBanks.isNotEmpty() ||
            withAwinic.speakerProtBlocks.isNotEmpty() ||
            withAwinic.dspModuleToggles.isNotEmpty() ||
            withAwinic.postEffectProfiles.isNotEmpty()
        if (hasVendorSmartPa) {
            val existingSpk = tracts[AcdbTractCategory.SPEAKER]
            tracts[AcdbTractCategory.SPEAKER] = existingSpk?.copy(vendorSmartPaDsp = withAwinic)
                ?: AcdbTractSnapshot(
                    category = AcdbTractCategory.SPEAKER,
                    availableChannelScopes = listOf(AcdbChannelScope.ALL_CHANNELS),
                    vendorSmartPaDsp = withAwinic,
                )
        }

        return AcdbTunerWorkspaceSnapshot(
            generation = detectedGen,
            parsedFileCount = parsedFileNames.size,
            skippedSidecarCount = skippedSidecars,
            parsedFileNames = parsedFileNames,
            tracts = tracts,
            sharedStreamPp = sharedStreamPp,
            globalResampler = globalResampler,
            tractAliases = tractAliases,
            warnings = warnings,
        )
    }

    private fun detectLegacyTractAliases(
        tracts: Map<AcdbTractCategory, AcdbTractSnapshot>,
        legDbs: List<Pair<String, LegacyQcmsnddbDatabase>>,
        legacyDictionary: LegacyPlatformDictionary,
    ): Map<AcdbTractCategory, Set<AcdbTractCategory>> {
        if (legDbs.isEmpty() || legacyDictionary.allDeviceMappings.isEmpty()) return emptyMap()
        val deviceIdsByCategory = HashMap<AcdbTractCategory, HashSet<Int>>()
        for ((_, db) in legDbs) {
            for (rec in db.parameters) {
                if (rec.deviceId >= 0) {
                    deviceIdsByCategory.getOrPut(rec.tractCategory) { HashSet() }.add(rec.deviceId)
                }
            }
        }
        val mappedIdsByPlaybackCat = HashMap<AcdbTractCategory, LinkedHashSet<Int>>()
        for ((devName, devId) in legacyDictionary.allDeviceMappings) {
            val low = devName.lowercase()
            if (low.contains("_in_") || low.contains("_mic") || low.contains("capture") || low.contains("voice_")) {
                continue
            }
            val aliasCat = AcdbKeyCatalog.classifyLegacyDevice(devName, "")
            if (aliasCat in FRIENDLY_PLAYBACK_TRACTS) {
                mappedIdsByPlaybackCat.getOrPut(aliasCat) { LinkedHashSet() }.add(devId)
            }
        }
        val aliases = LinkedHashMap<AcdbTractCategory, LinkedHashSet<AcdbTractCategory>>()
        for ((aliasCat, mappedIds) in mappedIdsByPlaybackCat) {
            val ownIds = deviceIdsByCategory[aliasCat].orEmpty()
            // Only treat aliasCat as redirected when none of its XML-mapped IDs exist under its own category.
            if (mappedIds.any { it in ownIds }) continue
            for (devId in mappedIds) {
                val ownerCat = FRIENDLY_PLAYBACK_TRACTS.firstOrNull { owner ->
                    owner != aliasCat &&
                        tracts[owner]?.hasAnyDsp == true &&
                        deviceIdsByCategory[owner]?.contains(devId) == true
                } ?: continue
                aliases.getOrPut(ownerCat) { LinkedHashSet() }.add(aliasCat)
            }
        }
        return aliases
    }

    // ========================================================================
    // Tier 1: AudioReach Output-Exclusive Device / DevicePP Inspection
    // ========================================================================

    private fun inspectAudioReachTract(
        category: AcdbTractCategory,
        dbs: List<PartitionedAudioReachDb>,
        dict: AcdbExternalDictionary,
        micHardwareTruth: AcdbMicHardwareTruth,
    ): AcdbTractSnapshot? {
        var totalMatched = 0

        var bestMbdrcScore = Int.MIN_VALUE
        var bestMbdrc: AcdbMbdrcSnapshot? = null
        var mbdrcRecordCount = 0

        var salRecordCount = 0
        var bestSalEnableScore = Int.MIN_VALUE
        var salEnabled: Boolean? = null
        var bestSalLimiterScore = Int.MIN_VALUE
        var salLimiter: AcdbLimiterConfig? = null
        var salOutBits: Int? = null

        var bestIirScore = Int.MIN_VALUE
        var bestIir: AcdbIirSnapshot? = null
        var iirRecordCount = 0

        var gainRecordCount = 0
        var bestDirectGainScore = Int.MIN_VALUE
        var directBaselineGainDb: Double? = null
        var gainModuleEnabled = true
        var gainPerChannel = false
        var hasStereoBalanceSupport = false
        var bestRampScore = Int.MIN_VALUE
        var stockRampPeriodMs: Int? = null
        var stockRampCurve: Int? = null
        val volumeStepsByInstPid = HashMap<String, LinkedHashMap<UInt, Double>>()

        var pbeRecordCount = 0
        var pbeEnabled: Boolean? = null
        var pbeConfig: AcdbPbeConfig? = null
        var bassBoostEnabled: Boolean? = null
        var bassBoostStrength: Int? = null
        var virtualizerEnabled: Boolean? = null
        var virtualizerStrength: Int? = null

        var mfcRecordCount = 0
        var bestMfcScore = Int.MIN_VALUE
        var bestMfcRateHz: Int? = null
        var bestMfcBitWidth: Int? = null
        var bestMfcChannels: Int = -1
        var bestMfcFromMtlu = false
        var bestMfcDynamicResampler: Int? = null
        var bestMfcResamplerQuality: Int? = null
        var msppEnabled: Boolean? = null
        var audioSphereEnabled: Boolean? = null
        var audioSphereStrength: Int? = null
        var audioSphereRecordCount = 0
        var aigEnabled: Boolean? = null
        var aigRecordCount = 0
        val specialModuleEnabled = LinkedHashMap<UInt, Boolean>()
        val specialModuleCounts = LinkedHashMap<UInt, Int>()
        val collectMicVoiceModules = category == AcdbTractCategory.CAPTURE_MIC ||
            category == AcdbTractCategory.HANDSET_VOICE

        class AudioReachSpAcc(
            val fileName: String,
            val subgraphId: UInt,
            val instanceId: UInt,
            val moduleId: UInt,
            val ckv: List<AcdbKeyVal>,
            val sgFrequency: Int,
            var masterEnabled: Boolean? = null,
            var staticCfg: AudioReachSpStaticConfig? = null,
            var dynamicCfg: AudioReachSpDynamicConfig? = null,
        )
        val arSpGroups = LinkedHashMap<String, AudioReachSpAcc>()
        var arSpRecordCount = 0

        fun isDisabledSpCkv(kv: List<AcdbKeyVal>): Boolean =
            kv.any { it.keyId == AcdbKeyCatalog.KEY_SP_DEV_MAP && it.valueId == AcdbKeyCatalog.VAL_SP_DEV_MAP_DISABLE }

        fun spGroupKey(fileName: String, rec: AudioReachParamRecord): String =
            "$fileName:${rec.subgraphId}:${rec.instanceId}:${rec.keyVector.joinToString(",") { "${it.keyId}=${it.valueId}" }}"

        val discoveredModuleEnable = LinkedHashMap<UInt, Boolean?>()
        val presentMidOrder = LinkedHashSet<UInt>()
        val vendorRecordsByMid = LinkedHashMap<UInt, MutableList<Pair<String, AudioReachParamRecord>>>()
        val oemCloneOptions = mutableListOf<AcdbOemCloneProfileOption>()

        for (entry in dbs) {
            val fileName = entry.fileName
            val db = entry.db
            val partition = entry.partition
            val exclusiveSubgraphs = partition.exclusiveDeviceSubgraphsByCategory[category].orEmpty()
            if (exclusiveSubgraphs.isEmpty()) continue

            fun sgFreq(sgId: UInt): Int =
                (partition.cleanGraphCountByCategoryAndSubgraph[category to sgId] ?: 1).coerceAtMost(50)

            // Record declared topology modules in exclusive Device/DevicePP subgraphs
            for (sgId in exclusiveSubgraphs) {
                db.subgraphs[sgId]?.modules?.forEach { inst ->
                    if (inst.moduleId != 0u) {
                        presentMidOrder += inst.moduleId
                    }
                }
            }

            val includeVoiceVcpm = category == AcdbTractCategory.HANDSET_VOICE ||
                category == AcdbTractCategory.CAPTURE_MIC
            val cdluParams = db.parameters.filter { rec ->
                (rec.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST ||
                    (includeVoiceVcpm && rec.domain == AudioReachCalDomain.VOICE_VCPM)) &&
                    rec.subgraphId in exclusiveSubgraphs
            }
            val mtluParams = db.parameters.filter { rec ->
                rec.domain == AudioReachCalDomain.MODULE_TAG_TKV &&
                    rec.subgraphId in exclusiveSubgraphs
            }
            if (cdluParams.isEmpty() && mtluParams.isEmpty()) continue

            val moduleEnableByInst = HashMap<Pair<UInt, UInt>, Boolean>()
            val xoversByKey = HashMap<Triple<UInt, UInt, Int>, AudioReachMbdrcCrossoverFreqs>()
            val msiirEnables = HashMap<Triple<UInt, UInt, Int>, MsiirEnableConfig>()
            val msiirPregains = HashMap<Triple<UInt, UInt, Int>, MsiirPregainConfig>()

            // Pass 1: Index true MODULE_ENABLE (0x08001026), SAL_LIMITER_ENABLE (0x0800101e), crossovers, MSIIR sidecars
            for (rec in cdluParams) {
                if (rec.moduleId != 0u) presentMidOrder += rec.moduleId
                if (AcdbKeyCatalog.isVendorCustomModule(rec.moduleId)) {
                    vendorRecordsByMid.getOrPut(rec.moduleId) { mutableListOf() } += fileName to rec
                }

                val sr = rec.sampleRateHz ?: 48_000
                val srScore = sampleRatePreferenceScore(sr)
                val freqWeight = sgFreq(rec.subgraphId) * 20 + srScore
                val k = Triple(rec.subgraphId, rec.instanceId, sr)

                when (rec.paramId) {
                    AcdbKeyCatalog.PID_MODULE_ENABLE,
                    AcdbKeyCatalog.PID_SAL_LIMITER_ENABLE,
                    -> {
                        val dec = AcdbCodecRegistry.decodeAudioReach(rec, db.readPayload(rec))
                        if (dec is DecodedAcdbParam.ModuleEnable) {
                            val instKey = rec.subgraphId to rec.instanceId
                            if (rec.keyVector.isEmpty() || instKey !in moduleEnableByInst) {
                                moduleEnableByInst[instKey] = dec.enabled
                            }
                            if (rec.moduleId !in discoveredModuleEnable || dec.enabled) {
                                discoveredModuleEnable[rec.moduleId] = dec.enabled
                            }
                            when (rec.moduleId) {
                                AcdbKeyCatalog.MID_SAL -> {
                                    salRecordCount++
                                    val salScore = freqWeight + if (rec.paramId == AcdbKeyCatalog.PID_SAL_LIMITER_ENABLE) 10 else 0
                                    if (salScore >= bestSalEnableScore) {
                                        bestSalEnableScore = salScore
                                        salEnabled = dec.enabled
                                    }
                                }
                                AcdbKeyCatalog.MID_PBE -> {
                                    pbeRecordCount++
                                    pbeEnabled = dec.enabled
                                }
                                AcdbKeyCatalog.MID_BASS_BOOST -> bassBoostEnabled = dec.enabled
                                AcdbKeyCatalog.MID_VIRTUALIZER -> virtualizerEnabled = dec.enabled
                                AcdbKeyCatalog.MID_MSPP -> {
                                    if (msppEnabled == null || dec.enabled) {
                                        msppEnabled = dec.enabled
                                    }
                                }
                                AcdbKeyCatalog.MID_AUDIOSPHERE -> {
                                    audioSphereRecordCount++
                                    if (audioSphereEnabled == null || dec.enabled) {
                                        audioSphereEnabled = dec.enabled
                                    }
                                }
                                AcdbKeyCatalog.MID_AIG -> {
                                    aigRecordCount++
                                    if (aigEnabled == null || dec.enabled) {
                                        aigEnabled = dec.enabled
                                    }
                                }
                                in FRIENDLY_SPECIAL_MODULE_BY_MID -> {
                                    if (collectMicVoiceModules) {
                                        specialModuleCounts[rec.moduleId] = (specialModuleCounts[rec.moduleId] ?: 0) + 1
                                        if (rec.moduleId !in specialModuleEnabled || dec.enabled) {
                                            specialModuleEnabled[rec.moduleId] = dec.enabled
                                        }
                                    }
                                }
                                in AcdbKeyCatalog.AUDIO_REACH_SP_MIDS -> {
                                    if (!isDisabledSpCkv(rec.keyVector)) {
                                        arSpRecordCount++
                                        val g = arSpGroups.getOrPut(spGroupKey(fileName, rec)) {
                                            AudioReachSpAcc(
                                                fileName = fileName,
                                                subgraphId = rec.subgraphId,
                                                instanceId = rec.instanceId,
                                                moduleId = rec.moduleId,
                                                ckv = rec.keyVector,
                                                sgFrequency = sgFreq(rec.subgraphId),
                                            )
                                        }
                                        g.masterEnabled = dec.enabled
                                    }
                                }
                            }
                        }
                    }

                    AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS,
                    AcdbKeyCatalog.PID_IIR_MBDRC_FILTER_XOVER_FREQS_V2,
                    -> {
                        val dec = AcdbCodecRegistry.decodeAudioReach(rec, db.readPayload(rec))
                        if (dec is DecodedAcdbParam.AudioReachMbdrcCrossovers) {
                            xoversByKey[k] = dec.crossovers
                        }
                    }

                    AcdbKeyCatalog.PID_MSIIR_ENABLE,
                    AcdbKeyCatalog.PID_MSIIR_ENABLE_V2,
                    -> {
                        val dec = AcdbCodecRegistry.decodeAudioReach(rec, db.readPayload(rec))
                        if (dec is DecodedAcdbParam.MsiirEnable) {
                            msiirEnables[k] = dec.config
                        }
                    }

                    AcdbKeyCatalog.PID_MSIIR_PREGAIN,
                    AcdbKeyCatalog.PID_MSIIR_PREGAIN_V2,
                    -> {
                        val dec = AcdbCodecRegistry.decodeAudioReach(rec, db.readPayload(rec))
                        if (dec is DecodedAcdbParam.MsiirPregain) {
                            msiirPregains[k] = dec.config
                        }
                    }
                }
            }

            // Pass 2: Decode DSP payloads in CDLU
            for (rec in cdluParams) {
                val sr = rec.sampleRateHz ?: 48_000
                val srScore = sampleRatePreferenceScore(sr)
                val graphFreqBonus = sgFreq(rec.subgraphId) * 15
                val k = Triple(rec.subgraphId, rec.instanceId, sr)
                val instModEnabled = moduleEnableByInst[rec.subgraphId to rec.instanceId] ?: true
                val payload = db.readPayload(rec)
                val decoded = AcdbCodecRegistry.decodeAudioReach(rec, payload)

                when (decoded) {
                    is DecodedAcdbParam.AudioReachMbdrc -> {
                        totalMatched++
                        mbdrcRecordCount++
                        val cfg = decoded.config
                        val xover = xoversByKey[k] ?: xoversByKey[Triple(rec.subgraphId, rec.instanceId, 48_000)]
                        val score = srScore * 100 + graphFreqBonus + cfg.numBands * 20 +
                            cfg.channelConfigs.size * 10 +
                            (if (instModEnabled) 25 else 0) +
                            (if (cfg.isLimiterEnabled) 15 else 0)
                        if (score > bestMbdrcScore) {
                            bestMbdrcScore = score
                            bestMbdrc = buildAudioReachMbdrcSnapshot(
                                cfg = cfg,
                                moduleEnabled = instModEnabled,
                                xover = xover,
                                fileName = fileName,
                                sampleRateHz = sr,
                                matchedCount = mbdrcRecordCount,
                            )
                        }
                    }

                    is DecodedAcdbParam.AudioReachDrc -> {
                        totalMatched++
                        mbdrcRecordCount++
                        val score = srScore * 100 + graphFreqBonus + 5 + if (instModEnabled) 20 else 0
                        if (score > bestMbdrcScore) {
                            when (val drc = decoded.config) {
                                is AudioReachDrcConfig.WrappedMbdrc -> {
                                    bestMbdrcScore = score + drc.mbdrc.numBands * 20
                                    bestMbdrc = buildAudioReachMbdrcSnapshot(
                                        cfg = drc.mbdrc,
                                        moduleEnabled = instModEnabled,
                                        xover = xoversByKey[k],
                                        fileName = fileName,
                                        sampleRateHz = sr,
                                        matchedCount = mbdrcRecordCount,
                                    )
                                }

                                is AudioReachDrcConfig.SingleSubband -> {
                                    bestMbdrcScore = score
                                    bestMbdrc = AcdbMbdrcSnapshot(
                                        isLegacy = false,
                                        moduleEnabled = instModEnabled,
                                        numBands = 1,
                                        limiterEnabled = false,
                                        hasEditableCrossovers = false,
                                        sourceFileName = fileName,
                                        sampleRateHz = sr,
                                        matchedRecordCount = mbdrcRecordCount,
                                        channels = listOf(
                                            AcdbMbdrcChannelSnapshot(
                                                channelMask = AcdbChannelMask.ALL_CHANNELS_V1,
                                                limiterThresholdDbfs = 0.0,
                                                limiterHardThresholdDbfs = 0.0,
                                                limiterMakeupGainDb = 0.0,
                                                bands = listOf(drc.subband),
                                                bandMutes = listOf(false),
                                                crossoverFreqsHz = emptyList(),
                                            ),
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    is DecodedAcdbParam.SalLimiterStatic -> {
                        // Do NOT infer salEnabled from static limiterMode (source of truth is 0x0800101e / 0x08001026)
                        totalMatched++
                        salRecordCount++
                    }

                    is DecodedAcdbParam.SalLimiterCfg -> {
                        totalMatched++
                        salRecordCount++
                        val limScore = graphFreqBonus + srScore * 10
                        if (limScore >= bestSalLimiterScore) {
                            bestSalLimiterScore = limScore
                            salLimiter = decoded.config
                        }
                    }

                    is DecodedAcdbParam.SalOutputBitWidth -> {
                        salOutBits = decoded.bitWidth
                    }

                    is DecodedAcdbParam.MsiirBiquads -> {
                        totalMatched++
                        iirRecordCount++
                        val cfg = decoded.config
                        val enables = msiirEnables[k]
                        val pregains = msiirPregains[k]
                        val nonFlatStages = cfg.channelBanks.sumOf { bank ->
                            bank.normalizedStages().count { !it.isUnityBypass }
                        }
                        val score = srScore * 120 + graphFreqBonus + nonFlatStages * 12 +
                            cfg.channelBanks.size * 10 + if (instModEnabled) 20 else 0
                        if (score > bestIirScore) {
                            bestIirScore = score
                            bestIir = buildMsiirSnapshot(
                                cfg = cfg,
                                moduleEnabled = instModEnabled,
                                enables = enables,
                                pregains = pregains,
                                fileName = fileName,
                                sampleRateHz = sr,
                                matchedCount = iirRecordCount,
                            )
                        }
                    }

                    is DecodedAcdbParam.PoplessEq -> {
                        totalMatched++
                        iirRecordCount++
                        val score = srScore * 60 + graphFreqBonus + decoded.config.bands.size * 5
                        if (score > bestIirScore) {
                            bestIirScore = score
                            bestIir = buildPoplessSnapshot(
                                cfg = decoded.config,
                                moduleEnabled = instModEnabled,
                                fileName = fileName,
                                sampleRateHz = sr,
                                matchedCount = iirRecordCount,
                            )
                        }
                    }

                    is DecodedAcdbParam.GainQ13 -> {
                        totalMatched++
                        gainRecordCount++
                        gainModuleEnabled = instModEnabled
                        val volKv = rec.keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_VOLUME }
                        if (volKv != null) {
                            if (decoded.config.gainQ13 > 0) {
                                val stepKey = "$fileName:${rec.subgraphId}:${rec.instanceId}:${rec.paramId}"
                                volumeStepsByInstPid.getOrPut(stepKey) { LinkedHashMap() }[volKv.valueId] =
                                    decoded.config.gainDb
                            }
                        } else if (decoded.config.gainQ13 > 0) {
                            val gScore = graphFreqBonus + srScore * 10
                            if (gScore >= bestDirectGainScore) {
                                bestDirectGainScore = gScore
                                directBaselineGainDb = decoded.config.gainDb
                            }
                        }
                    }

                    is DecodedAcdbParam.VolCtrlMultichannelGain -> {
                        totalMatched++
                        gainRecordCount++
                        gainModuleEnabled = instModEnabled
                        gainPerChannel = true
                        hasStereoBalanceSupport = true
                        val gVal = decoded.config.entries.firstOrNull { it.gainQ28 != 0u }?.gainDb
                            ?: decoded.config.entries.firstOrNull()?.gainDb
                            ?: 0.0
                        val volKv = rec.keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_VOLUME }
                        if (volKv != null) {
                            val stepKey = "$fileName:${rec.subgraphId}:${rec.instanceId}:${rec.paramId}"
                            volumeStepsByInstPid.getOrPut(stepKey) { LinkedHashMap() }[volKv.valueId] = gVal
                        } else {
                            val gScore = graphFreqBonus + srScore * 10
                            if (gScore >= bestDirectGainScore) {
                                bestDirectGainScore = gScore
                                directBaselineGainDb = gVal
                            }
                        }
                    }

                    is DecodedAcdbParam.ChMixerMatrix -> {
                        if (decoded.config.hasStereoLrTable) {
                            totalMatched++
                            gainRecordCount++
                            hasStereoBalanceSupport = true
                        }
                    }

                    is DecodedAcdbParam.VolCtrlRamp -> {
                        if (rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_GAIN_RAMP_PARAMETERS) {
                            totalMatched++
                            gainRecordCount++
                            val rScore = graphFreqBonus + srScore * 10
                            if (rScore >= bestRampScore) {
                                bestRampScore = rScore
                                stockRampPeriodMs = decoded.config.periodMs.toInt()
                                stockRampCurve = decoded.config.rampingCurve.toInt()
                            }
                        }
                    }

                    is DecodedAcdbParam.PbeBass -> {
                        totalMatched++
                        pbeRecordCount++
                        if (pbeConfig == null || sr == 48_000) {
                            pbeConfig = decoded.config
                        }
                    }

                    is DecodedAcdbParam.Int32Scalar -> {
                        when (rec.paramId) {
                            AcdbKeyCatalog.PID_BASS_BOOST_STRENGTH -> {
                                totalMatched++
                                pbeRecordCount++
                                bassBoostStrength = decoded.value
                            }

                            AcdbKeyCatalog.PID_VIRTUALIZER_STRENGTH -> {
                                totalMatched++
                                pbeRecordCount++
                                virtualizerStrength = decoded.value
                            }

                            AcdbKeyCatalog.PID_AUDIOSPHERE_STRENGTH -> {
                                totalMatched++
                                audioSphereRecordCount++
                                audioSphereStrength = decoded.value
                            }
                        }
                    }

                    is DecodedAcdbParam.MfcMediaFormat -> {
                        totalMatched++
                        mfcRecordCount++
                        val fmt = decoded.format
                        val nCh = fmt.numChannels.toInt()
                        // Prefer 1..2ch / auto DevicePP media converters over >=4ch TDM hardware bus endpoints
                        val chScore = if (nCh <= 2) 80 else 10
                        val concreteScore = (if (fmt.bitWidth.toInt() > 0) 20 else 0) + (if (fmt.sampleRateHz > 0) 15 else 0)
                        val score = chScore + concreteScore + graphFreqBonus
                        if (score > bestMfcScore) {
                            bestMfcScore = score
                            bestMfcRateHz = fmt.sampleRateHz
                            bestMfcBitWidth = fmt.bitWidth.toInt()
                            bestMfcChannels = nCh
                            bestMfcFromMtlu = false
                        }
                    }

                    is DecodedAcdbParam.MfcResampler -> {
                        mfcRecordCount++
                        if (bestMfcDynamicResampler == null) {
                            bestMfcDynamicResampler = decoded.config.dynamicMode
                        }
                        if (bestMfcResamplerQuality == null) {
                            bestMfcResamplerQuality = decoded.config.resamplerType
                        }
                    }

                    is DecodedAcdbParam.DynamicResampler -> {
                        mfcRecordCount++
                        if (bestMfcDynamicResampler == null) {
                            bestMfcDynamicResampler = decoded.config.dynamicMode
                        }
                    }

                    is DecodedAcdbParam.AudioReachSpStatic -> {
                        if (!isDisabledSpCkv(rec.keyVector)) {
                            totalMatched++
                            arSpRecordCount++
                            val g = arSpGroups.getOrPut(spGroupKey(fileName, rec)) {
                                AudioReachSpAcc(
                                    fileName = fileName,
                                    subgraphId = rec.subgraphId,
                                    instanceId = rec.instanceId,
                                    moduleId = rec.moduleId,
                                    ckv = rec.keyVector,
                                    sgFrequency = sgFreq(rec.subgraphId),
                                )
                            }
                            g.staticCfg = decoded.config
                        }
                    }

                    is DecodedAcdbParam.AudioReachSpDynamic -> {
                        if (!isDisabledSpCkv(rec.keyVector)) {
                            totalMatched++
                            arSpRecordCount++
                            val g = arSpGroups.getOrPut(spGroupKey(fileName, rec)) {
                                AudioReachSpAcc(
                                    fileName = fileName,
                                    subgraphId = rec.subgraphId,
                                    instanceId = rec.instanceId,
                                    moduleId = rec.moduleId,
                                    ckv = rec.keyVector,
                                    sgFrequency = sgFreq(rec.subgraphId),
                                )
                            }
                            g.dynamicCfg = decoded.config
                        }
                    }

                    else -> Unit
                }
            }

            // Pass 3: Check MTLU (MODULE_TAG_TKV) runtime MFC clamps (e.g. 48000 Hz / 16-bit TKV tags on kalama & ishtar)
            for (rec in mtluParams) {
                if (rec.paramId != AcdbKeyCatalog.PID_MFC_OUTPUT_MEDIA_FORMAT) continue
                val dec = AcdbCodecRegistry.decodeAudioReach(rec, db.readPayload(rec))
                if (dec is DecodedAcdbParam.MfcMediaFormat) {
                    mfcRecordCount++
                    val fmt = dec.format
                    val nCh = fmt.numChannels.toInt()
                    val stereoBonus = when (nCh) {
                        2 -> 160
                        1, -1 -> 130
                        else -> 110
                    }
                    val score = 200 + stereoBonus + sgFreq(rec.subgraphId) * 15
                    if (score > bestMfcScore) {
                        bestMfcScore = score
                        bestMfcRateHz = fmt.sampleRateHz
                        bestMfcBitWidth = fmt.bitWidth.toInt()
                        bestMfcChannels = nCh
                        bestMfcFromMtlu = true
                    }
                }
            }

            // Discover 1-tap OEM / SmartPA profile clone options within this file's exclusive subgraphs
            oemCloneOptions += discoverOemCloneOptionsForTract(
                category = category,
                fileName = fileName,
                db = db,
                exclusiveSubgraphs = exclusiveSubgraphs,
                cdluParams = cdluParams,
                dict = dict,
            )
        }

        val bestVolSteps = volumeStepsByInstPid.values
            .filter { steps -> steps.size >= 3 && (steps.values.max() - steps.values.min()) >= 1.0 }
            .maxByOrNull { it.size }
            .orEmpty()
        val sortedVolStepsDb = bestVolSteps.values.sorted()
        val volStepCount = sortedVolStepsDb.size
        val volMinDb = sortedVolStepsDb.firstOrNull()
        val volMaxDb = sortedVolStepsDb.lastOrNull()
        val resolvedBaselineGain = directBaselineGainDb ?: volMaxDb ?: 0.0

        val finalMbdrc = bestMbdrc?.copy(matchedRecordCount = mbdrcRecordCount)
        val finalIir = bestIir?.copy(matchedRecordCount = iirRecordCount)
        val finalSal = if (salRecordCount > 0) {
            AcdbSalSnapshot(
                enabled = salEnabled ?: false,
                limiter = salLimiter,
                outputBitWidth = salOutBits,
                matchedRecordCount = salRecordCount,
            )
        } else {
            null
        }
        val finalGain = if (gainRecordCount > 0) {
            AcdbGainSnapshot(
                moduleEnabled = gainModuleEnabled,
                baselineGainDb = resolvedBaselineGain,
                supportsPerChannelStereo = gainPerChannel,
                supportsStereoBalance = hasStereoBalanceSupport,
                volumeStepCount = volStepCount,
                volumeMinDb = volMinDb,
                volumeMaxDb = volMaxDb,
                volumeStepsDb = sortedVolStepsDb,
                stockRampPeriodMs = stockRampPeriodMs,
                stockRampCurve = stockRampCurve,
                matchedRecordCount = gainRecordCount,
            )
        } else {
            null
        }
        val finalPbe = if (pbeRecordCount > 0) {
            AcdbPbeSnapshot(
                pbeEnabled = pbeEnabled,
                pbeConfig = pbeConfig,
                bassBoostEnabled = bassBoostEnabled,
                bassBoostStrength = bassBoostStrength,
                virtualizerEnabled = virtualizerEnabled,
                virtualizerStrength = virtualizerStrength,
                matchedRecordCount = pbeRecordCount,
            )
        } else {
            null
        }
        val finalMfc = if (mfcRecordCount > 0 && (bestMfcRateHz != null || bestMfcBitWidth != null)) {
            AcdbMfcSnapshot(
                stockSampleRateHz = bestMfcRateHz ?: -1,
                stockBitWidth = bestMfcBitWidth ?: -1,
                stockNumChannels = bestMfcChannels,
                clampedViaMtluTag = bestMfcFromMtlu,
                stockDynamicResampler = bestMfcDynamicResampler,
                stockResamplerQuality = bestMfcResamplerQuality,
                matchedRecordCount = mfcRecordCount,
            )
        } else {
            null
        }

        val vendorSummaries = vendorRecordsByMid.entries.map { (mid, pairs) ->
            val hexId = "0x${mid.toString(16).padStart(8, '0')}"
            val sgs = pairs.map { "0x${it.second.subgraphId.toString(16)}" }.distinct()
            val distinctCkvs = pairs.map { it.second.keyVector }.distinct().size
            val hasOrient = pairs.any { (_, rec) ->
                rec.keyVector.any { kv ->
                    AcdbKeyCatalog.isOrientationOrRotationKey(kv.keyId, dict.resolveKeyName(kv.keyId))
                }
            }
            AcdbVendorModuleSummary(
                moduleId = mid,
                moduleHexId = hexId,
                moduleName = AcdbKeyCatalog.resolveSpfModuleName(mid),
                subgraphHexIds = sgs,
                totalParamCount = pairs.size,
                distinctCkvCount = distinctCkvs,
                hasOrientationCalibrations = hasOrient,
            )
        }

        val bestArSp = arSpGroups.values
            .filter { it.staticCfg != null || it.dynamicCfg != null }
            .maxByOrNull { g ->
                val isStereoMap = g.ckv.any {
                    it.keyId == AcdbKeyCatalog.KEY_SP_DEV_MAP &&
                        it.valueId == AcdbKeyCatalog.VAL_SP_DEV_MAP_LEFT_RIGHT
                }
                val verScore = when (g.moduleId) {
                    AcdbKeyCatalog.MID_SPEAKER_PROTECTION_V7 -> 60
                    AcdbKeyCatalog.MID_SPEAKER_PROTECTION_V5 -> 40
                    else -> 20
                }
                val chScore = (g.staticCfg?.numSpeakers ?: g.dynamicCfg?.numChannels ?: 1) * 20
                g.sgFrequency * 50 +
                    (if (isStereoMap) 120 else 0) +
                    verScore +
                    chScore +
                    (if (g.dynamicCfg != null) 40 else 0) +
                    (if (g.staticCfg != null) 25 else 0) +
                    (if (g.masterEnabled == true) 20 else 0)
            }

        val finalAudioReachSp = bestArSp?.let { g ->
            val st = g.staticCfg
            val dyn = g.dynamicCfg
            val fs = st?.samplingRateHz ?: 48_000
            val hpf = dyn?.hpfConfig
            val verLabel = when {
                g.moduleId == AcdbKeyCatalog.MID_SPEAKER_PROTECTION_V7 ||
                    dyn?.layout == AudioReachSpLayout.V7_AOS ||
                    st?.isV7 == true -> "SP V7"
                g.moduleId == AcdbKeyCatalog.MID_SPEAKER_PROTECTION_V5 ||
                    dyn?.layout == AudioReachSpLayout.V5_AOS -> "SP V5"
                else -> "SP V4"
            }
            val midHex = "0x${g.moduleId.toString(16).padStart(8, '0').uppercase(Locale.US)}"
            AcdbSpeakerProtectionSnapshot(
                masterEnabled = g.masterEnabled ?: true,
                hpfFeatureEnabled = st?.hpfEnabled ?: (hpf != null),
                thermalFeatureEnabled = st?.thermalEnabled ?: (dyn != null),
                excursionFeatureEnabled = st?.excursionEnabled ?: (dyn?.xmaxMm != null),
                acmFeatureEnabled = false,
                sampleRateHz = fs,
                hpfConfig = hpf,
                stockHpfCutoffHz = hpf?.estimateCutoffHz(fs),
                stockHpfOrder = hpf?.estimateOrder(fs) ?: 0,
                excursionConfig = null,
                stockXmaxMm = dyn?.xmaxMm,
                stockExGainLimitDb = dyn?.excMinGainDb,
                resonancePeakHz = dyn?.fresHz,
                thermalConfig = null,
                stockTmaxCelsius = dyn?.tempTargetCelsius,
                stockTmaxHardCapCelsius = dyn?.tempMaxHardCapCelsius,
                acmConfig = null,
                stockTmarginCelsius = null,
                sourceFileName = g.fileName,
                matchedRecordCount = arSpRecordCount,
                isAudioReach = true,
                spVersionLabel = verLabel,
                moduleHexId = midHex,
                audioReachStaticConfig = st,
                audioReachDynamicConfig = dyn,
                dcExcursionFeatureEnabled = st?.dcExcursionEnabled,
                dcFeedbackFeatureEnabled = st?.dcFeedbackEnabled,
                linearizationFeatureEnabled = if (st?.isV7 == true) st.linearizationEnabled else null,
                stockMaxPowerWatts = dyn?.maxPowerWatts,
                stockPowerLimiterMode = dyn?.powLimEnableFlag,
                supportsExcursionModelScale = dyn?.supportsTuningFactor == true,
            )
        }

        val finalAudioSphere = if (audioSphereRecordCount > 0 || audioSphereEnabled != null || audioSphereStrength != null) {
            AcdbAudioSphereSnapshot(
                enabled = audioSphereEnabled ?: false,
                strength = (audioSphereStrength ?: 1000).coerceIn(0, 1000),
                matchedRecordCount = audioSphereRecordCount,
            )
        } else {
            null
        }
        val finalAig = if (aigRecordCount > 0 || aigEnabled != null) {
            AcdbAigSnapshot(
                enabled = aigEnabled ?: false,
                matchedRecordCount = aigRecordCount,
            )
        } else {
            null
        }
        val finalNoiseReduction = AcdbSpecialModuleKind.entries
            .filter {
                it.group == AcdbSpecialModuleGroup.NOISE_REDUCTION &&
                    it.moduleId in specialModuleEnabled &&
                    micHardwareTruth.isNoiseReductionModuleSupported(it, category)
            }
            .map { kind ->
                AcdbToggleModuleSnapshot(
                    moduleId = kind.moduleId,
                    kind = kind,
                    enabled = specialModuleEnabled[kind.moduleId] == true,
                    matchedRecordCount = specialModuleCounts[kind.moduleId] ?: 1,
                )
            }
        val finalVoiceEnhancements = AcdbSpecialModuleKind.entries
            .filter { it.group == AcdbSpecialModuleGroup.VOICE_ENHANCEMENT && it.moduleId in specialModuleEnabled }
            .map { kind ->
                AcdbToggleModuleSnapshot(
                    moduleId = kind.moduleId,
                    kind = kind,
                    enabled = specialModuleEnabled[kind.moduleId] == true,
                    matchedRecordCount = specialModuleCounts[kind.moduleId] ?: 1,
                )
            }

        val pipelineBlocks = buildAudioReachPipelineBlocks(
            presentMids = presentMidOrder,
            mbdrc = finalMbdrc,
            sal = finalSal,
            iir = finalIir,
            gain = finalGain,
            pbe = finalPbe,
            mfc = finalMfc,
            speakerProtection = finalAudioReachSp,
            audioSphere = finalAudioSphere,
            moduleEnables = discoveredModuleEnable,
            vendorSummaries = vendorSummaries,
        )

        if (
            finalMbdrc == null &&
            finalSal == null &&
            finalIir == null &&
            finalGain == null &&
            finalPbe == null &&
            finalMfc == null &&
            finalAudioReachSp == null &&
            finalAudioSphere == null &&
            finalAig == null &&
            msppEnabled == null &&
            finalNoiseReduction.isEmpty() &&
            finalVoiceEnhancements.isEmpty() &&
            vendorSummaries.isEmpty()
        ) {
            return null
        }

        val discoveredScopes = LinkedHashSet<AcdbChannelScope>()
        discoveredScopes += AcdbChannelScope.ALL_CHANNELS
        finalMbdrc?.let { m -> collectScopes(m.channels.map { it.channelMask }, discoveredScopes) }
        finalIir?.let { eq -> collectScopes(eq.channels.map { it.channelMask }, discoveredScopes) }

        return AcdbTractSnapshot(
            category = category,
            availableChannelScopes = orderedChannelScopes(discoveredScopes),
            mbdrc = finalMbdrc,
            sal = finalSal,
            iir = finalIir,
            gain = finalGain,
            pbe = finalPbe,
            mfc = finalMfc,
            speakerProtection = finalAudioReachSp,
            audioSphere = finalAudioSphere,
            aig = finalAig,
            msppEnabled = msppEnabled,
            noiseReductionModules = finalNoiseReduction,
            voiceEnhancementModules = finalVoiceEnhancements,
            devicePipelineBlocks = pipelineBlocks,
            vendorModules = vendorSummaries,
            oemCloneProfiles = oemCloneOptions,
            totalMatchedRecords = totalMatched + vendorSummaries.sumOf { it.totalParamCount },
        )
    }

    // ========================================================================
    // Graph-Wide Playback Resampler Inspection (AudioReach)
    // ========================================================================

    private fun inspectGlobalPlaybackResamplers(
        dbs: List<PartitionedAudioReachDb>,
    ): AcdbGlobalResamplerSnapshot? {
        var totalRecords = 0
        val matchedSgs = LinkedHashSet<Pair<String, UInt>>()
        var genericFir = 0
        var dynamicFir = 0
        var hwFir = 0
        var iirCount = 0
        val presetCounts = LinkedHashMap<AcdbGlobalResamplerPreset, Int>()

        for (entry in dbs) {
            val db = entry.db
            val playbackSgs = LinkedHashSet<UInt>()
            for (cat in AcdbKeyCatalog.PLAYBACK_OUTPUT_TRACTS) {
                playbackSgs.addAll(entry.partition.cleanRxSubgraphsByCategory[cat].orEmpty())
            }
            if (playbackSgs.isEmpty()) continue

            for (rec in db.parameters) {
                if (rec.domain != AudioReachCalDomain.SUBGRAPH_NON_PERSIST) continue
                if (rec.subgraphId !in playbackSgs) continue
                if (rec.paramId != AcdbKeyCatalog.PID_MFC_RESAMPLER_CFG &&
                    rec.paramId != AcdbKeyCatalog.PID_DYNAMIC_RESAMPLER_CONFIG
                ) {
                    continue
                }
                val dec = AcdbCodecRegistry.decodeAudioReach(rec, db.readPayload(rec), includeRawHex = false)
                val preset = when (dec) {
                    is DecodedAcdbParam.MfcResampler -> {
                        val c = dec.config
                        AcdbGlobalResamplerPreset.fromConfig(
                            resamplerType = c.resamplerType,
                            useHwResampler = c.useHwResampler,
                            dynamicMode = c.dynamicMode,
                            delayType = c.delayType,
                        )
                    }
                    is DecodedAcdbParam.DynamicResampler -> {
                        val c = dec.config
                        AcdbGlobalResamplerPreset.fromConfig(
                            resamplerType = 0,
                            useHwResampler = c.useHwResampler,
                            dynamicMode = c.dynamicMode,
                            delayType = c.delayType,
                        )
                    }
                    else -> continue
                }
                totalRecords++
                matchedSgs += entry.fileName to rec.subgraphId
                presetCounts[preset] = (presetCounts[preset] ?: 0) + 1
                when (preset) {
                    AcdbGlobalResamplerPreset.GENERIC_FIR -> genericFir++
                    AcdbGlobalResamplerPreset.DYNAMIC_FIR_SMOOTH,
                    AcdbGlobalResamplerPreset.DYNAMIC_FIR_LOW_DELAY -> dynamicFir++
                    AcdbGlobalResamplerPreset.HW_FIR -> hwFir++
                    AcdbGlobalResamplerPreset.IIR_LOW_POWER -> iirCount++
                }
            }
        }

        if (totalRecords == 0) return null
        val dominant = presetCounts.entries.maxByOrNull { it.value }?.key
            ?: AcdbGlobalResamplerPreset.GENERIC_FIR
        return AcdbGlobalResamplerSnapshot(
            totalPlaybackRecords = totalRecords,
            totalPlaybackSubgraphs = matchedSgs.size,
            stockGenericFirCount = genericFir,
            stockDynamicFirCount = dynamicFir,
            stockHwFirCount = hwFir,
            stockIirCount = iirCount,
            dominantPreset = dominant,
        )
    }

    // ========================================================================
    // Shared Offload StreamPP Inspection (AudioReach)
    // ========================================================================

    private fun inspectSharedStreamPp(dbs: List<PartitionedAudioReachDb>): AcdbSharedStreamPpSnapshot? {
        val sharedSgHexIds = LinkedHashSet<String>()
        val presentMids = LinkedHashSet<UInt>()
        val moduleEnables = LinkedHashMap<UInt, Boolean?>()
        var totalRecords = 0

        var bestIirScore = Int.MIN_VALUE
        var bestIir: AcdbIirSnapshot? = null
        var iirCount = 0

        var pbeCount = 0
        var pbeEnabled: Boolean? = null
        var pbeConfig: AcdbPbeConfig? = null
        var bbEnabled: Boolean? = null
        var bbStrength: Int? = null
        var virtEnabled: Boolean? = null
        var virtStrength: Int? = null

        var reverbEnabled: Boolean? = null
        var reverbPreset: Int? = null
        var reverbWetMix: Int? = null
        var reverbCount = 0

        var gainCount = 0
        var gainModuleEnabled = true
        var gainPerChannel = false
        var hasStereoBalanceSupport = false
        var bestDirectGainScore = Int.MIN_VALUE
        var directBaselineGainDb: Double? = null
        var bestRampScore = Int.MIN_VALUE
        var stockRampPeriodMs: Int? = null
        var stockRampCurve: Int? = null
        val volumeStepsByInstPid = LinkedHashMap<String, MutableMap<UInt, Double>>()

        var softPauseCount = 0
        var bestSoftPauseScore = Int.MIN_VALUE
        var bestSoftPause: SoftPauseRampParams? = null

        for (entry in dbs) {
            val db = entry.db
            val playbackRxSgs = FRIENDLY_PLAYBACK_TRACTS.flatMapTo(LinkedHashSet()) { cat ->
                entry.partition.cleanRxSubgraphsByCategory[cat]
                    ?: entry.partition.allSubgraphsByCategory[cat]
                    ?: emptySet()
            }
            val sharedSgs = entry.partition.sharedStreamSubgraphs.intersect(playbackRxSgs)
            if (sharedSgs.isEmpty()) continue

            for (sgId in sharedSgs) {
                db.subgraphs[sgId]?.modules?.forEach { inst ->
                    if (inst.moduleId in INTERESTING_SHARED_STREAM_MIDS) {
                        presentMids += inst.moduleId
                        sharedSgHexIds += "0x${sgId.toString(16)}"
                    }
                }
            }

            val params = db.parameters.filter { rec ->
                rec.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                    rec.subgraphId in sharedSgs
            }
            if (params.isEmpty()) continue

            val instEnables = HashMap<Pair<UInt, UInt>, Boolean>()
            for (rec in params) {
                if (rec.moduleId in INTERESTING_SHARED_STREAM_MIDS) {
                    presentMids += rec.moduleId
                    sharedSgHexIds += "0x${rec.subgraphId.toString(16)}"
                }
                if (rec.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE) {
                    val dec = AcdbCodecRegistry.decodeAudioReach(rec, db.readPayload(rec))
                    if (dec is DecodedAcdbParam.ModuleEnable) {
                        instEnables[rec.subgraphId to rec.instanceId] = dec.enabled
                        if (rec.moduleId !in moduleEnables || dec.enabled) {
                            moduleEnables[rec.moduleId] = dec.enabled
                        }
                        when (rec.moduleId) {
                            AcdbKeyCatalog.MID_PBE -> pbeEnabled = dec.enabled
                            AcdbKeyCatalog.MID_BASS_BOOST -> bbEnabled = dec.enabled
                            AcdbKeyCatalog.MID_VIRTUALIZER -> virtEnabled = dec.enabled
                            AcdbKeyCatalog.MID_REVERB -> {
                                reverbCount++
                                if (reverbEnabled == null || dec.enabled) {
                                    reverbEnabled = dec.enabled
                                }
                            }
                        }
                    }
                }
            }

            for (rec in params) {
                val sr = rec.sampleRateHz ?: 48_000
                val srScore = sampleRatePreferenceScore(sr)
                val instOn = instEnables[rec.subgraphId to rec.instanceId] ?: true
                val dec = AcdbCodecRegistry.decodeAudioReach(rec, db.readPayload(rec))
                when (dec) {
                    is DecodedAcdbParam.PoplessEq -> {
                        totalRecords++
                        iirCount++
                        val score = srScore * 80 + dec.config.bands.size * 5
                        if (score > bestIirScore) {
                            bestIirScore = score
                            bestIir = buildPoplessSnapshot(
                                cfg = dec.config,
                                moduleEnabled = instOn,
                                fileName = entry.fileName,
                                sampleRateHz = sr,
                                matchedCount = iirCount,
                            )
                        }
                    }

                    is DecodedAcdbParam.PbeBass -> {
                        totalRecords++
                        pbeCount++
                        if (pbeConfig == null || sr == 48_000) pbeConfig = dec.config
                    }

                    is DecodedAcdbParam.Int32Scalar -> {
                        when (rec.paramId) {
                            AcdbKeyCatalog.PID_BASS_BOOST_STRENGTH -> {
                                totalRecords++
                                pbeCount++
                                bbStrength = dec.value
                            }

                            AcdbKeyCatalog.PID_VIRTUALIZER_STRENGTH -> {
                                totalRecords++
                                pbeCount++
                                virtStrength = dec.value
                            }

                            AcdbKeyCatalog.PID_REVERB_PRESET -> {
                                totalRecords++
                                reverbCount++
                                if (reverbPreset == null) reverbPreset = dec.value
                            }

                            AcdbKeyCatalog.PID_REVERB_WET_MIX -> {
                                totalRecords++
                                reverbCount++
                                if (reverbWetMix == null) reverbWetMix = dec.value
                            }
                        }
                    }

                    is DecodedAcdbParam.GainQ13 -> {
                        if (rec.moduleId == AcdbKeyCatalog.MID_VOL_CTRL) {
                            totalRecords++
                            gainCount++
                            gainModuleEnabled = instOn
                            val volKv = rec.keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_VOLUME }
                            if (volKv != null) {
                                if (dec.config.gainQ13 > 0) {
                                    val stepKey = "${entry.fileName}:${rec.subgraphId}:${rec.instanceId}:${rec.paramId}"
                                    volumeStepsByInstPid.getOrPut(stepKey) { LinkedHashMap() }[volKv.valueId] =
                                        dec.config.gainDb
                                }
                            } else if (dec.config.gainQ13 > 0) {
                                if (srScore >= bestDirectGainScore) {
                                    bestDirectGainScore = srScore
                                    directBaselineGainDb = dec.config.gainDb
                                }
                            }
                        }
                    }

                    is DecodedAcdbParam.VolCtrlMultichannelGain -> {
                        if (rec.moduleId == AcdbKeyCatalog.MID_VOL_CTRL) {
                            totalRecords++
                            gainCount++
                            gainModuleEnabled = instOn
                            gainPerChannel = true
                            hasStereoBalanceSupport = true
                            val gVal = dec.config.entries.firstOrNull { it.gainQ28 != 0u }?.gainDb
                                ?: dec.config.entries.firstOrNull()?.gainDb
                                ?: 0.0
                            val volKv = rec.keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_VOLUME }
                            if (volKv != null) {
                                val stepKey = "${entry.fileName}:${rec.subgraphId}:${rec.instanceId}:${rec.paramId}"
                                volumeStepsByInstPid.getOrPut(stepKey) { LinkedHashMap() }[volKv.valueId] = gVal
                            } else if (srScore >= bestDirectGainScore) {
                                bestDirectGainScore = srScore
                                directBaselineGainDb = gVal
                            }
                        }
                    }

                    is DecodedAcdbParam.VolCtrlRamp -> {
                        if (rec.moduleId == AcdbKeyCatalog.MID_VOL_CTRL &&
                            rec.paramId == AcdbKeyCatalog.PID_VOL_CTRL_GAIN_RAMP_PARAMETERS
                        ) {
                            totalRecords++
                            gainCount++
                            val rScore = srScore * 10 + if (dec.config.periodMs > 0u) 5 else 0
                            if (rScore >= bestRampScore) {
                                bestRampScore = rScore
                                stockRampPeriodMs = dec.config.periodMs.toInt()
                                stockRampCurve = dec.config.rampingCurve.toInt()
                            }
                        }
                    }

                    is DecodedAcdbParam.SoftPauseRamp -> {
                        totalRecords++
                        softPauseCount++
                        val spScore = srScore * 10 +
                            (if (dec.config.periodMsRampUp > 0u) 5 else 0) +
                            (if (dec.config.periodMsRampDown > 0u) 5 else 0) +
                            (if (dec.config.stepMicrosRampUp > 0u) 2 else 0)
                        if (spScore > bestSoftPauseScore) {
                            bestSoftPauseScore = spScore
                            bestSoftPause = dec.config
                        }
                    }

                    else -> Unit
                }
            }
        }

        if (presentMids.isEmpty()) return null

        val bestVolSteps = volumeStepsByInstPid.values
            .filter { steps -> steps.size >= 3 && (steps.values.max() - steps.values.min()) >= 1.0 }
            .maxByOrNull { it.size }
            .orEmpty()
        val sortedVolStepsDb = bestVolSteps.values.sorted()
        val volStepCount = sortedVolStepsDb.size
        val volMinDb = sortedVolStepsDb.firstOrNull()
        val volMaxDb = sortedVolStepsDb.lastOrNull()
        val resolvedBaselineGain = directBaselineGainDb ?: volMaxDb ?: 0.0

        val sharedGain = if (gainCount > 0) {
            AcdbGainSnapshot(
                moduleEnabled = gainModuleEnabled,
                baselineGainDb = resolvedBaselineGain,
                supportsPerChannelStereo = gainPerChannel,
                supportsStereoBalance = hasStereoBalanceSupport,
                volumeStepCount = volStepCount,
                volumeMinDb = volMinDb,
                volumeMaxDb = volMaxDb,
                volumeStepsDb = sortedVolStepsDb,
                stockRampPeriodMs = stockRampPeriodMs,
                stockRampCurve = stockRampCurve,
                matchedRecordCount = gainCount,
            )
        } else {
            null
        }

        val sharedSoftPause = bestSoftPause?.let { sp ->
            AcdbSoftPauseSnapshot(
                rampUpMs = sp.periodMsRampUp.toInt(),
                rampDownMs = sp.periodMsRampDown.toInt(),
                rampUpCurve = sp.rampingCurveRampUp.toInt(),
                rampDownCurve = sp.rampingCurveRampDown.toInt(),
                matchedRecordCount = softPauseCount,
            )
        }

        val sharedReverb = if (reverbEnabled != null || reverbPreset != null || reverbWetMix != null) {
            AcdbReverbSnapshot(
                enabled = reverbEnabled ?: false,
                preset = reverbPreset,
                wetMix = reverbWetMix,
                matchedRecordCount = reverbCount,
            )
        } else {
            null
        }

        val blocks = presentMids.mapNotNull { mid ->
            val shortName = when (mid) {
                AcdbKeyCatalog.MID_POPLESS_EQUALIZER -> "Popless EQ"
                AcdbKeyCatalog.MID_PBE -> "PBE Bass"
                AcdbKeyCatalog.MID_BASS_BOOST -> "Bass Boost"
                AcdbKeyCatalog.MID_VIRTUALIZER -> "Virtualizer"
                AcdbKeyCatalog.MID_REVERB -> "Reverb"
                AcdbKeyCatalog.MID_VOL_CTRL -> "Stream VolCtrl"
                AcdbKeyCatalog.MID_SOFT_PAUSE -> "Soft Pause"
                else -> return@mapNotNull null
            }
            AcdbPipelineBlockSummary(
                moduleId = mid,
                shortName = shortName,
                isVendorCustom = false,
                stockEnabled = moduleEnables[mid],
            )
        }
        if (blocks.isEmpty()) return null

        val sharedPbe = if (pbeCount > 0 || pbeEnabled != null || bbStrength != null || virtStrength != null) {
            AcdbPbeSnapshot(
                pbeEnabled = pbeEnabled,
                pbeConfig = pbeConfig,
                bassBoostEnabled = bbEnabled,
                bassBoostStrength = bbStrength,
                virtualizerEnabled = virtEnabled,
                virtualizerStrength = virtStrength,
                matchedRecordCount = pbeCount,
            )
        } else {
            null
        }

        return AcdbSharedStreamPpSnapshot(
            subgraphHexIds = sharedSgHexIds.sorted(),
            blocks = blocks,
            iir = bestIir?.copy(matchedRecordCount = iirCount),
            pbe = sharedPbe,
            reverb = sharedReverb,
            sharedGain = sharedGain,
            softPause = sharedSoftPause,
            totalMatchedRecords = totalRecords,
        )
    }

    // ========================================================================
    // 1-Tap OEM / SmartPA Profile Clone Discovery (Multi-Subgraph & Multi-CKV)
    // ========================================================================

    private fun discoverOemCloneOptionsForTract(
        category: AcdbTractCategory,
        fileName: String,
        db: AudioReachDatabase,
        exclusiveSubgraphs: Set<UInt>,
        cdluParams: List<AudioReachParamRecord>,
        dict: AcdbExternalDictionary,
    ): List<AcdbOemCloneProfileOption> {
        val vendorParams = cdluParams.filter { AcdbKeyCatalog.isVendorCustomModule(it.moduleId) }
        if (vendorParams.isEmpty()) return emptyList()

        val catTag = category.name.lowercase(Locale.US)
        val options = mutableListOf<AcdbOemCloneProfileOption>()

        // Strategy A: Multiple exclusive subgraphs of this tract sharing the same vendor module(s) with distinct payloads
        // (e.g. Xiaomi 13 Ultra `ishtar` Speaker DevicePP subgraphs 0xb0000008 / 0xb0000025 / 0xb00001d4 / 0xb00001e1)
        val vendorBySg = vendorParams.groupBy { it.subgraphId }
        if (vendorBySg.size >= 2) {
            val cleanGraphsOfCat = db.graphs.filter {
                it.tractCategory == category && AcdbKeyCatalog.isCleanPlaybackRxGraph(it)
            }
            val candidateSgs = vendorBySg.keys.sorted()

            for (srcSg in candidateSgs) {
                val srcRecs = vendorBySg[srcSg].orEmpty()
                val srcByInst = srcRecs.groupBy { it.instanceId }
                val cloneOps = mutableListOf<AcdbRecipeOperationEntry>()
                var targetSgHitCount = 0
                var hasAnyDiffPayload = false

                for (dstSg in candidateSgs) {
                    if (dstSg == srcSg) continue
                    val dstRecs = vendorBySg[dstSg].orEmpty()
                    val dstByInst = dstRecs.groupBy { it.instanceId }
                    val usedDstInst = HashSet<UInt>()
                    var sgMatched = false

                    for ((srcIid, sList) in srcByInst) {
                        val mid = sList.first().moduleId
                        val sPids = sList.map { it.paramId }.toSet()
                        val matchDst = dstByInst.entries.firstOrNull { (dIid, dList) ->
                            dIid !in usedDstInst &&
                                dList.first().moduleId == mid &&
                                dList.any { it.paramId in sPids }
                        } ?: continue
                        usedDstInst += matchDst.key
                        sgMatched = true

                        if (!hasAnyDiffPayload) {
                            val dByPid = matchDst.value.associateBy { it.paramId }
                            hasAnyDiffPayload = sList.any { sr ->
                                val dr = dByPid[sr.paramId]
                                dr != null && !db.readPayload(sr).contentEquals(db.readPayload(dr))
                            }
                        }

                        val opId = "${AcdbTunerRecipeCodec.OEM_CLONE_ID_PREFIX}${catTag}_sg_" +
                            "${srcSg.toString(16)}_${srcIid.toString(16)}_to_${dstSg.toString(16)}_${matchDst.key.toString(16)}"
                        cloneOps += AcdbRecipeOperationEntry(
                            id = opId,
                            label = "OEM Profile Clone: SG 0x${srcSg.toString(16)} -> SG 0x${dstSg.toString(16)}",
                            enabled = true,
                            target = AcdbTargetSelector(
                                fileNameSuffix = fileName,
                                excludeFeedbackAndCaptureWhenUnspecified = false,
                                calDomain = AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
                                syncRuntimeModuleTags = true,
                            ),
                            operation = AcdbRecipeOperation.CrossGraphClone(
                                sourceSubgraphId = srcSg,
                                sourceInstanceId = srcIid,
                                targetSubgraphId = dstSg,
                                targetInstanceId = matchDst.key,
                                matchSampleRateFromCkv = true,
                            ),
                        )
                    }
                    if (sgMatched) targetSgHitCount++
                }

                if (cloneOps.isNotEmpty() && hasAnyDiffPayload) {
                    val sampleAlias = cleanGraphsOfCat
                        .filter { srcSg in it.subgraphIds }
                        .mapNotNull { g -> summarizeGraphUsecaseHint(g.displayAlias).takeIf { it.isNotBlank() } }
                        .firstOrNull()
                    val sgHex = "0x${srcSg.toString(16)}"
                    val label = sampleAlias ?: "OEM Profile"
                    val midsHex = srcRecs.map { "0x${it.moduleId.toString(16)}" }.distinct().joinToString(", ")
                    options += AcdbOemCloneProfileOption(
                        profileId = "sg_${fileName}_${srcSg.toString(16)}",
                        displayLabel = label,
                        subtitle = "SG $sgHex · $midsHex → $targetSgHitCount SG",
                        operations = cloneOps,
                    )
                }
            }
            // Disambiguate duplicate human labels (e.g. two OEM variants mapped to Deep Buffer)
            val labelTotals = options.groupingBy { it.displayLabel }.eachCount()
            if (labelTotals.values.any { it > 1 }) {
                val seenCount = HashMap<String, Int>()
                for (i in options.indices) {
                    val opt = options[i]
                    if ((labelTotals[opt.displayLabel] ?: 0) > 1) {
                        val n = (seenCount[opt.displayLabel] ?: 0) + 1
                        seenCount[opt.displayLabel] = n
                        options[i] = opt.copy(displayLabel = "${opt.displayLabel} #$n")
                    }
                }
            }
        }

        if (options.size >= 2) return options

        // Strategy B: Same-subgraph multi-CKV OEM scene slices, explicitly EXCLUDING screen rotation /
        // speaker orientation keys (`0xef000000` `SpeakerRotation` `0°/90°/180°/270°` on OPlus/ColorOS)
        // so Friendly UI never offers overwriting landscape L/R swap calibrations with portrait matrices.
        fun isRotationKey(kv: AcdbKeyVal): Boolean =
            AcdbKeyCatalog.isOrientationOrRotationKey(kv.keyId, dict.resolveKeyName(kv.keyId))

        for ((sgId, sgRecs) in vendorBySg) {
            val multiCkvInstances = sgRecs.groupBy { it.instanceId }.filter { (_, instRecs) ->
                val nonRotationRecs = instRecs.filter { r -> r.keyVector.none(::isRotationKey) }
                val distinctSceneCkvs = nonRotationRecs
                    .map { it.keyVector }
                    .distinct()
                val hasNonRateSceneKey = distinctSceneCkvs.any { kv ->
                    kv.any { it.keyId != AcdbKeyCatalog.KEY_SAMPLING_RATE && !isRotationKey(it) }
                }
                if (!hasNonRateSceneKey || distinctSceneCkvs.size < 2) {
                    false
                } else {
                    nonRotationRecs.groupBy { it.paramId }.values.any { pidRecs ->
                        pidRecs.size >= 2 && pidRecs.map { db.readPayload(it).contentHashCode() }.distinct().size >= 2
                    }
                }
            }
            if (multiCkvInstances.isEmpty()) continue

            val allDistinctCkvs = multiCkvInstances.values
                .flatMap { recs -> recs.map { it.keyVector } }
                .filter { ckv -> ckv.none(::isRotationKey) }
                .distinct()
            if (allDistinctCkvs.size < 2) continue

            for ((ckvIdx, ckv) in allDistinctCkvs.withIndex()) {
                val cloneOps = mutableListOf<AcdbRecipeOperationEntry>()
                val activeMids = LinkedHashSet<UInt>()
                for ((iid, instRecs) in multiCkvInstances) {
                    if (instRecs.none { it.keyVector == ckv }) continue
                    val mid = instRecs.first().moduleId
                    activeMids += mid
                    val opId = "${AcdbTunerRecipeCodec.OEM_CLONE_ID_PREFIX}${catTag}_ckv_" +
                        "${sgId.toString(16)}_${iid.toString(16)}_$ckvIdx"
                    val ckvText = formatCkvShort(ckv, dict)
                    cloneOps += AcdbRecipeOperationEntry(
                        id = opId,
                        label = "OEM CKV Clone ($ckvText): SG 0x${sgId.toString(16)} · 0x${mid.toString(16)}",
                        enabled = true,
                        target = AcdbTargetSelector(
                            fileNameSuffix = fileName,
                            excludeFeedbackAndCaptureWhenUnspecified = false,
                            calDomain = AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
                            syncRuntimeModuleTags = true,
                        ),
                        operation = AcdbRecipeOperation.CrossGraphClone(
                            sourceSubgraphId = sgId,
                            sourceInstanceId = iid,
                            targetSubgraphId = sgId,
                            targetInstanceId = iid,
                            sourceExactKeyVector = ckv,
                        ),
                    )
                }
                if (cloneOps.isNotEmpty()) {
                    val midsHex = activeMids.joinToString(", ") { "0x${it.toString(16)}" }
                    options += AcdbOemCloneProfileOption(
                        profileId = "ckv_${fileName}_${sgId.toString(16)}_$ckvIdx",
                        displayLabel = formatCkvShort(ckv, dict),
                        subtitle = "SG 0x${sgId.toString(16)} · $midsHex → ${allDistinctCkvs.size - 1} CKV",
                        operations = cloneOps,
                    )
                }
            }
            if (options.size >= 2) break
        }

        return if (options.size >= 2) options else emptyList()
    }

    private fun summarizeGraphUsecaseHint(alias: String): String {
        if (alias.isBlank()) return ""
        val low = alias.lowercase(Locale.US)
        return when {
            low.contains("deep_buffer") || low.contains("deepbuffer") -> "Deep Buffer"
            low.contains("compress_offload") || low.contains("offload") -> "Offload"
            low.contains("ull_") || low.contains("_ull") || low.contains("ultra_low") -> "Ultra Low Latency"
            low.contains("ll_playback") || low.contains("low_latency") || low.contains("_ll_") -> "Low Latency"
            low.contains("voip") -> "VoIP"
            low.contains("hfp") -> "HFP"
            low.contains("spatial") -> "Spatial"
            low.contains("mmap") -> "MMAP"
            low.contains("hifi") -> "Hi-Fi"
            low.contains("loopback") -> "Loopback"
            low.contains("raw_playback") || low.contains("_raw_") -> "RAW"
            low.contains("voice") || low.contains("incall") -> "Voice"
            low.contains("video") || low.contains("movie") -> "Video"
            low.contains("game") -> "Game"
            low.contains("music") || low.contains("media") -> "Media"
            else -> {
                val cleaned = alias
                    .replace("StreamRX_", "", ignoreCase = true)
                    .replace("DeviceRX_", "", ignoreCase = true)
                    .replace("DevicePP_Rx_", "", ignoreCase = true)
                    .replace("StreamPP_Rx_", "", ignoreCase = true)
                val ignored = setOf(
                    "speaker", "headphones", "headset", "handset", "earpiece",
                    "audio", "pcm", "instance", "playback", "default", "rx", "tx",
                    "devicepp", "streampp", "sink", "gen", "dedicated", "usb", "hdmi", "proxy",
                )
                val tokens = cleaned.split('_')
                    .filter { tok ->
                        tok.isNotBlank() &&
                            tok.lowercase(Locale.US) !in ignored &&
                            !tok.all(Char::isDigit) &&
                            !tok.startsWith("0x", ignoreCase = true)
                    }
                    .distinctBy { it.lowercase(Locale.US) }
                tokens.take(2)
                    .joinToString(" ") { tok ->
                        tok.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase(Locale.US) else c.toString() }
                    }
                    .take(26)
            }
        }
    }

    private fun formatCkvShort(ckv: List<AcdbKeyVal>, dict: AcdbExternalDictionary): String {
        if (ckv.isEmpty()) return "Default (base CKV)"
        return ckv.joinToString(" · ") { kv ->
            val k = dict.resolveKeyName(kv.keyId).removePrefix("Key_")
            val v = dict.resolveValueName(kv.keyId, kv.valueId)
            "$k=$v"
        }
    }

    private fun buildAudioReachPipelineBlocks(
        presentMids: Set<UInt>,
        mbdrc: AcdbMbdrcSnapshot?,
        sal: AcdbSalSnapshot?,
        iir: AcdbIirSnapshot?,
        gain: AcdbGainSnapshot?,
        pbe: AcdbPbeSnapshot?,
        mfc: AcdbMfcSnapshot?,
        speakerProtection: AcdbSpeakerProtectionSnapshot?,
        audioSphere: AcdbAudioSphereSnapshot?,
        moduleEnables: Map<UInt, Boolean?>,
        vendorSummaries: List<AcdbVendorModuleSummary>,
    ): List<AcdbPipelineBlockSummary> {
        val blocks = mutableListOf<AcdbPipelineBlockSummary>()

        if (mbdrc != null) {
            blocks += AcdbPipelineBlockSummary(
                moduleId = AcdbKeyCatalog.MID_IIR_MBDRC,
                shortName = if (mbdrc.numBands > 1) "MBDRC (${mbdrc.numBands}b)" else "MBDRC (1b)",
                stockEnabled = mbdrc.moduleEnabled,
            )
        }
        if (speakerProtection != null) {
            blocks += AcdbPipelineBlockSummary(
                moduleId = when (speakerProtection.spVersionLabel) {
                    "SP V7" -> AcdbKeyCatalog.MID_SPEAKER_PROTECTION_V7
                    "SP V5" -> AcdbKeyCatalog.MID_SPEAKER_PROTECTION_V5
                    else -> AcdbKeyCatalog.MID_SPEAKER_PROTECTION
                },
                shortName = speakerProtection.spVersionLabel,
                stockEnabled = speakerProtection.masterEnabled,
            )
        }
        if (sal != null) {
            blocks += AcdbPipelineBlockSummary(
                moduleId = AcdbKeyCatalog.MID_SAL,
                shortName = "SAL Limiter",
                stockEnabled = sal.enabled,
            )
        }
        if (iir != null) {
            val name = when (iir.kind) {
                AcdbIirKind.AUDIO_REACH_MSIIR -> "MSIIR EQ"
                AcdbIirKind.POPLESS_EQ -> "Popless EQ"
                AcdbIirKind.LEGACY_IIR -> "QDSP6 IIR"
            }
            blocks += AcdbPipelineBlockSummary(
                moduleId = AcdbKeyCatalog.MID_MSIIR,
                shortName = name,
                stockEnabled = iir.isStockEffectivelyEnabled,
                stageCount = iir.activeStockStageCount.takeIf { it > 0 },
            )
        }
        if (gain != null) {
            val hasVolCtrl = AcdbKeyCatalog.MID_VOL_CTRL in presentMids || gain.volumeStepCount > 0 || gain.stockRampPeriodMs != null
            blocks += AcdbPipelineBlockSummary(
                moduleId = if (hasVolCtrl) AcdbKeyCatalog.MID_VOL_CTRL else AcdbKeyCatalog.MID_GAIN,
                shortName = if (hasVolCtrl) "VOL_CTRL" else "GAIN",
                stockEnabled = if (gain.moduleEnabled) null else false,
                stepCount = gain.volumeStepCount.takeIf { it > 1 },
            )
        }
        if (pbe != null) {
            blocks += AcdbPipelineBlockSummary(
                moduleId = AcdbKeyCatalog.MID_PBE,
                shortName = "PBE Bass",
                stockEnabled = pbe.pbeEnabled,
            )
        }
        if (mfc != null) {
            val srLabel = if (mfc.stockSampleRateHz <= 0) "Auto" else "${mfc.stockSampleRateHz / 1000}k"
            val bwLabel = if (mfc.stockBitWidth <= 0) "Auto" else "${mfc.stockBitWidth}b"
            blocks += AcdbPipelineBlockSummary(
                moduleId = AcdbKeyCatalog.MID_MFC,
                shortName = "MFC",
                stockEnabled = null,
                detailBadge = "$srLabel/$bwLabel",
            )
        }
        if (audioSphere != null) {
            blocks += AcdbPipelineBlockSummary(
                moduleId = AcdbKeyCatalog.MID_AUDIOSPHERE,
                shortName = "AudioSphere",
                stockEnabled = audioSphere.enabled,
            )
        }
        if (AcdbKeyCatalog.MID_MSPP in presentMids) {
            blocks += AcdbPipelineBlockSummary(
                moduleId = AcdbKeyCatalog.MID_MSPP,
                shortName = "MSPP",
                stockEnabled = moduleEnables[AcdbKeyCatalog.MID_MSPP],
                detailBadge = "0x070010de",
            )
        }
        for (vm in vendorSummaries) {
            blocks += AcdbPipelineBlockSummary(
                moduleId = vm.moduleId,
                shortName = "OEM ${vm.moduleHexId}",
                isVendorCustom = true,
                stockEnabled = moduleEnables[vm.moduleId],
                paramCount = vm.totalParamCount,
            )
        }
        return blocks
    }

    private fun buildAudioReachMbdrcSnapshot(
        cfg: AudioReachMbdrcConfig,
        moduleEnabled: Boolean,
        xover: AudioReachMbdrcCrossoverFreqs?,
        fileName: String,
        sampleRateHz: Int,
        matchedCount: Int,
    ): AcdbMbdrcSnapshot {
        val channels = cfg.channelConfigs.map { ch ->
            val xoverEntry = xover?.entries?.firstOrNull {
                it.channelMask.lsb == ch.channelMask.lsb && it.channelMask.msb == ch.channelMask.msb
            } ?: xover?.entries?.firstOrNull()
            AcdbMbdrcChannelSnapshot(
                channelMask = ch.channelMask,
                limiterThresholdDbfs = ch.limiter.thresholdDbfs,
                limiterHardThresholdDbfs = ch.limiter.hardThresholdDbfs,
                limiterMakeupGainDb = ch.limiter.makeupGainDb,
                bands = ch.bands,
                bandMutes = ch.bandMutes.map { it != 0 },
                crossoverFreqsHz = xoverEntry?.activeFreqsHz?.take((cfg.numBands - 1).coerceAtLeast(0)) ?: emptyList(),
            )
        }
        return AcdbMbdrcSnapshot(
            isLegacy = false,
            moduleEnabled = moduleEnabled,
            numBands = cfg.numBands,
            limiterEnabled = cfg.isLimiterEnabled,
            hasEditableCrossovers = cfg.numBands > 1,
            sourceFileName = fileName,
            sampleRateHz = sampleRateHz,
            matchedRecordCount = matchedCount,
            channels = channels,
        )
    }

    private fun buildMsiirSnapshot(
        cfg: MsiirBiquadConfig,
        moduleEnabled: Boolean,
        enables: MsiirEnableConfig?,
        pregains: MsiirPregainConfig?,
        fileName: String,
        sampleRateHz: Int,
        matchedCount: Int,
    ): AcdbIirSnapshot {
        val channels = cfg.channelBanks.map { bank ->
            val en = enables?.entries?.firstOrNull {
                it.channelMask.lsb == bank.channelMask.lsb && it.channelMask.msb == bank.channelMask.msb
            }?.enabled ?: true
            val pg = pregains?.entries?.firstOrNull {
                it.channelMask.lsb == bank.channelMask.lsb && it.channelMask.msb == bank.channelMask.msb
            }?.pregainDb ?: 0.0
            AcdbIirChannelSnapshot(
                channelMask = bank.channelMask,
                enabled = en,
                pregainDb = pg,
                stages = bank.normalizedStages(),
            )
        }
        return AcdbIirSnapshot(
            kind = AcdbIirKind.AUDIO_REACH_MSIIR,
            moduleEnabled = moduleEnabled,
            sourceFileName = fileName,
            sampleRateHz = sampleRateHz,
            matchedRecordCount = matchedCount,
            channels = channels,
        )
    }

    private fun buildPoplessSnapshot(
        cfg: PoplessEqConfig,
        moduleEnabled: Boolean,
        fileName: String,
        sampleRateHz: Int,
        matchedCount: Int,
    ): AcdbIirSnapshot {
        val stages = cfg.bands.map { BiquadDspMath.synthesizeRbj(it.toRbjSpec(), sampleRateHz) }
        return AcdbIirSnapshot(
            kind = AcdbIirKind.POPLESS_EQ,
            moduleEnabled = moduleEnabled,
            sourceFileName = fileName,
            sampleRateHz = sampleRateHz,
            matchedRecordCount = matchedCount,
            channels = listOf(
                AcdbIirChannelSnapshot(
                    channelMask = AcdbChannelMask.ALL_CHANNELS_V1,
                    enabled = moduleEnabled,
                    pregainDb = cfg.pregainDb,
                    stages = stages,
                ),
            ),
        )
    }

    // ========================================================================
    // Tier 2: Legacy QCMSNDDB Inspection
    // ========================================================================

    private fun inspectLegacySharedStreamPp(
        dbs: List<Pair<String, LegacyQcmsnddbDatabase>>,
    ): AcdbSharedStreamPpSnapshot? {
        var totalRecords = 0
        var bestIirScore = Int.MIN_VALUE
        var bestIir: AcdbIirSnapshot? = null
        var iirCount = 0
        var poplessEnabled: Boolean? = null

        var pbeCount = 0
        var pbeEnabled: Boolean? = null
        var pbeConfig: AcdbPbeConfig? = null
        var bbEnabled: Boolean? = null
        var virtEnabled: Boolean? = null

        var reverbEnabled: Boolean? = null
        var reverbCount = 0

        var volRampCount = 0
        var stockRampPeriodMs: Int? = null
        var stockRampCurve: Int? = null

        var softPauseCount = 0
        var softPauseRampMs: Int? = null
        var softPauseRampCurve: Int? = null

        val sourceFiles = LinkedHashSet<String>()

        for ((fileName, db) in dbs) {
            val globalRecs = db.parameters.filter { it.tractCategory == AcdbTractCategory.GLOBAL_SYSTEM }
            if (globalRecs.isEmpty()) continue
            sourceFiles += fileName

            for (rec in globalRecs) {
                val dec = AcdbCodecRegistry.decodeLegacy(rec, db.readPayload(rec))
                if (dec is DecodedAcdbParam.ModuleEnable) {
                    when (rec.paramId) {
                        AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_ENABLE -> {
                            totalRecords++
                            if (poplessEnabled == null || dec.enabled) poplessEnabled = dec.enabled
                        }
                        AcdbKeyCatalog.LEGACY_PID_PBE_ENABLE -> {
                            totalRecords++
                            pbeCount++
                            if (pbeEnabled == null || dec.enabled) pbeEnabled = dec.enabled
                        }
                        AcdbKeyCatalog.LEGACY_PID_BASS_BOOST_ENABLE -> {
                            totalRecords++
                            pbeCount++
                            if (bbEnabled == null || dec.enabled) bbEnabled = dec.enabled
                        }
                        AcdbKeyCatalog.LEGACY_PID_VIRTUALIZER_ENABLE -> {
                            totalRecords++
                            pbeCount++
                            if (virtEnabled == null || dec.enabled) virtEnabled = dec.enabled
                        }
                        AcdbKeyCatalog.LEGACY_PID_REVERB_ENABLE -> {
                            totalRecords++
                            reverbCount++
                            if (reverbEnabled == null || dec.enabled) reverbEnabled = dec.enabled
                        }
                    }
                }
            }

            for (rec in globalRecs) {
                val sr = rec.sampleRateHz?.takeIf { it in 8_000..384_000 } ?: 48_000
                val srScore = sampleRatePreferenceScore(sr)
                val dec = AcdbCodecRegistry.decodeLegacy(rec, db.readPayload(rec))
                when (dec) {
                    is DecodedAcdbParam.PoplessEq -> {
                        totalRecords++
                        iirCount++
                        val score = srScore * 80 + dec.config.bands.size * 5
                        if (score > bestIirScore) {
                            bestIirScore = score
                            bestIir = buildPoplessSnapshot(
                                cfg = dec.config,
                                moduleEnabled = poplessEnabled ?: false,
                                fileName = fileName,
                                sampleRateHz = sr,
                                matchedCount = iirCount,
                            )
                        }
                    }
                    is DecodedAcdbParam.PbeBass -> {
                        totalRecords++
                        pbeCount++
                        if (pbeConfig == null || sr == 48_000) pbeConfig = dec.config
                    }
                    is DecodedAcdbParam.VolCtrlRamp -> {
                        totalRecords++
                        if (rec.moduleId == AcdbKeyCatalog.LEGACY_MID_SOFT_PAUSE) {
                            softPauseCount++
                            if (softPauseRampMs == null || sr == 48_000) {
                                softPauseRampMs = dec.config.periodMs.toInt()
                                softPauseRampCurve = dec.config.rampingCurve.toInt()
                            }
                        } else if (rec.moduleId == AcdbKeyCatalog.LEGACY_MID_VOL_CTRL) {
                            volRampCount++
                            if (stockRampPeriodMs == null || sr == 48_000) {
                                stockRampPeriodMs = dec.config.periodMs.toInt()
                                stockRampCurve = dec.config.rampingCurve.toInt()
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }

        val finalIir = bestIir?.copy(matchedRecordCount = iirCount)
        val finalPbe = if (pbeCount > 0 || pbeConfig != null || bbEnabled != null || virtEnabled != null) {
            AcdbPbeSnapshot(
                pbeEnabled = pbeEnabled,
                pbeConfig = pbeConfig,
                bassBoostEnabled = bbEnabled,
                bassBoostStrength = null,
                virtualizerEnabled = virtEnabled,
                virtualizerStrength = null,
                matchedRecordCount = pbeCount,
            )
        } else {
            null
        }
        val finalReverb = if (reverbCount > 0 || reverbEnabled != null) {
            AcdbReverbSnapshot(
                enabled = reverbEnabled ?: false,
                preset = null,
                wetMix = null,
                matchedRecordCount = reverbCount,
            )
        } else {
            null
        }
        val finalSharedGain = if (volRampCount > 0 && stockRampPeriodMs != null) {
            AcdbGainSnapshot(
                moduleEnabled = true,
                baselineGainDb = 0.0,
                supportsGainOffset = false,
                supportsPerChannelStereo = false,
                supportsStereoBalance = false,
                volumeStepCount = 0,
                volumeMinDb = null,
                volumeMaxDb = null,
                stockRampPeriodMs = stockRampPeriodMs,
                stockRampCurve = stockRampCurve,
                matchedRecordCount = volRampCount,
            )
        } else {
            null
        }
        val finalSoftPause = if (softPauseCount > 0 && softPauseRampMs != null) {
            AcdbSoftPauseSnapshot(
                rampUpMs = softPauseRampMs,
                rampDownMs = softPauseRampMs,
                rampUpCurve = softPauseRampCurve ?: 0,
                rampDownCurve = softPauseRampCurve ?: 0,
                matchedRecordCount = softPauseCount,
            )
        } else {
            null
        }

        if (finalIir == null && finalPbe == null && finalReverb == null && finalSharedGain == null && finalSoftPause == null) {
            return null
        }

        val blocks = buildList {
            if (finalSharedGain != null) {
                add(AcdbPipelineBlockSummary(AcdbKeyCatalog.LEGACY_MID_VOL_CTRL, "VolCtrl", stockEnabled = null))
            }
            if (finalSoftPause != null) {
                add(AcdbPipelineBlockSummary(AcdbKeyCatalog.LEGACY_MID_SOFT_PAUSE, "Soft Pause", stockEnabled = null))
            }
            if (finalIir != null) {
                add(AcdbPipelineBlockSummary(AcdbKeyCatalog.LEGACY_MID_POPLESS_EQ, "Popless EQ", stockEnabled = finalIir.isStockEffectivelyEnabled))
            }
            if (finalPbe != null) {
                if (finalPbe.pbeConfig != null || finalPbe.pbeEnabled != null) {
                    add(AcdbPipelineBlockSummary(AcdbKeyCatalog.LEGACY_MID_PBE, "PBE", stockEnabled = finalPbe.pbeEnabled))
                }
                if (finalPbe.bassBoostEnabled != null) {
                    add(AcdbPipelineBlockSummary(AcdbKeyCatalog.LEGACY_MID_BASS_BOOST, "Bass Boost", stockEnabled = finalPbe.bassBoostEnabled))
                }
                if (finalPbe.virtualizerEnabled != null) {
                    add(AcdbPipelineBlockSummary(AcdbKeyCatalog.LEGACY_MID_VIRTUALIZER, "Virtualizer", stockEnabled = finalPbe.virtualizerEnabled))
                }
            }
            if (finalReverb != null) {
                add(AcdbPipelineBlockSummary(AcdbKeyCatalog.LEGACY_MID_REVERB, "Reverb", stockEnabled = finalReverb.enabled))
            }
        }

        return AcdbSharedStreamPpSnapshot(
            subgraphHexIds = sourceFiles.toList(),
            blocks = blocks,
            iir = finalIir,
            pbe = finalPbe,
            reverb = finalReverb,
            sharedGain = finalSharedGain,
            softPause = finalSoftPause,
            totalMatchedRecords = totalRecords,
        )
    }

    private fun inspectLegacyTract(
        category: AcdbTractCategory,
        dbs: List<Pair<String, LegacyQcmsnddbDatabase>>,
        micHardwareTruth: AcdbMicHardwareTruth,
    ): AcdbTractSnapshot? {
        var totalMatched = 0

        var bestMbdrcScore = Int.MIN_VALUE
        var bestMbdrc: AcdbMbdrcSnapshot? = null
        var bestMbdrcModuleId: UInt = AcdbKeyCatalog.LEGACY_MID_MBDRC
        var mbdrcRecordCount = 0
        val mbdrcEnableByDevAndMid = HashMap<Pair<Int, UInt>, Boolean>()
        val mbdrcEnableByDev = HashMap<Int, Boolean>()
        val mbdrcXoverByDevAndMid = HashMap<Pair<Int, UInt>, List<Int>>()
        val iirMbdrcXoverByDevAndMid = HashMap<Pair<Int, UInt>, AudioReachMbdrcCrossoverFreqs>()
        val msiirEnableByDev = HashMap<Int, LegacyMsiirEnableConfig>()
        val msiirPregainByDev = HashMap<Int, LegacyMsiirPregainConfig>()
        val availableScopes = LinkedHashSet<AcdbChannelScope>()
        var bestIirModuleId: UInt = AcdbKeyCatalog.LEGACY_MID_IIR_TUNING_FILTER

        data class SpV2GroupAcc(
            val fileName: String,
            val deviceId: Int,
            val sampleRateHz: Int,
            var masterEnabled: Boolean? = null,
            var staticCfg: SpV2StaticConfig? = null,
            var hpfCfg: SpV2HpfConfig? = null,
            var exCfg: SpV2ExcursionConfig? = null,
            var thCfg: SpV2ThermalConfig? = null,
            var acmCfg: SpV2AcmConfig? = null,
            var recordCount: Int = 0,
        )
        val spV2Groups = LinkedHashMap<Pair<Int, Int>, SpV2GroupAcc>()
        var spV2TotalRecords = 0

        var bestIirScore = Int.MIN_VALUE
        var bestIir: AcdbIirSnapshot? = null
        var iirRecordCount = 0
        val iirEnableByDevAndMid = HashMap<Pair<Int, UInt>, Boolean>()
        val iirEnableByExactKey = HashMap<LegacySidecarKey, Boolean>()
        val iirPregainByDevAndMid = HashMap<Pair<Int, UInt>, Double>()
        val iirPregainByExactKey = HashMap<LegacySidecarKey, Double>()
        val mbdrcEnableByExactKey = HashMap<LegacySidecarKey, Boolean>()
        val msiirEnableByExactKey = HashMap<LegacySidecarKey, LegacyMsiirEnableConfig>()
        val msiirPregainByExactKey = HashMap<LegacySidecarKey, LegacyMsiirPregainConfig>()

        var gainRecordCount = 0
        var directBaselineGainDb: Double? = null
        var gainPerChannel = false
        var stockRampPeriodMs: Int? = null
        var stockRampCurve: Int? = null
        val volumeStepsByDevPid = HashMap<Triple<Int, UInt, UInt>, LinkedHashMap<Int, Double>>()

        var pbeRecordCount = 0
        var pbeEnabled: Boolean? = null
        var pbeConfig: AcdbPbeConfig? = null

        var aigRecordCount = 0
        var aigEnabled: Boolean? = null
        var legacyResamplerRecordCount = 0
        var legacyResamplerCfg: LegacyResamplerModeConfig? = null
        var legacyResamplerFile = ""
        val specialModuleEnabled = LinkedHashMap<UInt, Boolean>()
        val specialModuleCounts = LinkedHashMap<UInt, Int>()
        val collectMicVoiceModules = category == AcdbTractCategory.CAPTURE_MIC ||
            category == AcdbTractCategory.HANDSET_VOICE

        for ((fileName, db) in dbs) {
            val tractRecs = db.parameters.filter { it.tractCategory == category }
            if (tractRecs.isEmpty()) continue

            // First pass: capture enable/pregain sidecar params
            for (rec in tractRecs) {
                val decoded = AcdbCodecRegistry.decodeLegacy(rec, db.readPayload(rec))
                val recSr = rec.sampleRateHz.takeIf { it in 8_000..384_000 } ?: 48_000
                val sidecarKey = LegacySidecarKey(rec.deviceId, rec.moduleId, rec.instanceId, recSr)
                when {
                    (rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_ENABLE ||
                        rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_ENABLE) &&
                        decoded is DecodedAcdbParam.ModuleEnable -> {
                        mbdrcEnableByExactKey[sidecarKey] = decoded.enabled
                        mbdrcEnableByDevAndMid[rec.deviceId to rec.moduleId] = decoded.enabled
                        mbdrcEnableByDev[rec.deviceId] = decoded.enabled
                    }

                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_V2_XOVER && decoded is DecodedAcdbParam.LegacyMbdrcXover -> {
                        mbdrcXoverByDevAndMid[rec.deviceId to rec.moduleId] = decoded.crossovers.freqsHz
                    }

                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_XOVER && decoded is DecodedAcdbParam.AudioReachMbdrcCrossovers -> {
                        iirMbdrcXoverByDevAndMid[rec.deviceId to rec.moduleId] = decoded.crossovers
                    }

                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_MSIIR_ENABLE && decoded is DecodedAcdbParam.LegacyMsiirEnable -> {
                        msiirEnableByExactKey[sidecarKey] = decoded.config
                        msiirEnableByDev[rec.deviceId] = decoded.config
                    }

                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_MSIIR_PREGAIN && decoded is DecodedAcdbParam.LegacyMsiirPregain -> {
                        msiirPregainByExactKey[sidecarKey] = decoded.config
                        msiirPregainByDev[rec.deviceId] = decoded.config
                    }

                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_AIG_ENABLE && decoded is DecodedAcdbParam.ModuleEnable -> {
                        aigRecordCount++
                        totalMatched++
                        if (aigEnabled == null || decoded.enabled) aigEnabled = decoded.enabled
                    }

                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_VOICE_MOD_ENABLE && decoded is DecodedAcdbParam.ModuleEnable -> {
                        if (rec.moduleId == AcdbKeyCatalog.LEGACY_MID_VOICE_AIG && collectMicVoiceModules) {
                            aigRecordCount++
                            totalMatched++
                            if (aigEnabled == null || decoded.enabled) aigEnabled = decoded.enabled
                        } else if (rec.moduleId in FRIENDLY_SPECIAL_MODULE_BY_MID && collectMicVoiceModules) {
                            totalMatched++
                            specialModuleCounts[rec.moduleId] = (specialModuleCounts[rec.moduleId] ?: 0) + 1
                            if (rec.moduleId !in specialModuleEnabled || decoded.enabled) {
                                specialModuleEnabled[rec.moduleId] = decoded.enabled
                            }
                        }
                    }

                    rec.moduleId == AcdbKeyCatalog.LEGACY_MID_MMISOUND_SPK_FX &&
                        (rec.paramId == AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_MAIN_ENABLE ||
                            rec.paramId == AcdbKeyCatalog.LEGACY_PID_MMISOUND_SPK_CFG1_ENABLE) &&
                        decoded is DecodedAcdbParam.ModuleEnable -> {
                        specialModuleCounts[rec.moduleId] = (specialModuleCounts[rec.moduleId] ?: 0) + 1
                        if (rec.moduleId !in specialModuleEnabled || decoded.enabled) {
                            specialModuleEnabled[rec.moduleId] = decoded.enabled
                        }
                    }

                    rec.moduleId == AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX -> {
                        val sr = rec.sampleRateHz.takeIf { it in 8_000..384_000 } ?: 48_000
                        val acc = spV2Groups.getOrPut(rec.deviceId to sr) {
                            SpV2GroupAcc(fileName = fileName, deviceId = rec.deviceId, sampleRateHz = sr)
                        }
                        acc.recordCount++
                        spV2TotalRecords++
                        totalMatched++
                        when (decoded) {
                            is DecodedAcdbParam.ModuleEnable -> if (rec.paramId == AcdbKeyCatalog.LEGACY_PID_SP_ENABLE) {
                                acc.masterEnabled = decoded.enabled
                            }
                            is DecodedAcdbParam.SpV2Static -> acc.staticCfg = decoded.config
                            is DecodedAcdbParam.SpV2Hpf -> acc.hpfCfg = decoded.config
                            is DecodedAcdbParam.SpV2Excursion -> acc.exCfg = decoded.config
                            is DecodedAcdbParam.SpV2Thermal -> acc.thCfg = decoded.config
                            is DecodedAcdbParam.SpV2Acm -> acc.acmCfg = decoded.config
                            else -> Unit
                        }
                    }

                    (rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_ENABLE ||
                        rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_ENABLE ||
                        rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_AUX_ENABLE ||
                        rec.paramId == AcdbKeyCatalog.LEGACY_PID_POPLESS_EQ_ENABLE) &&
                        decoded is DecodedAcdbParam.ModuleEnable -> {
                        iirEnableByExactKey[sidecarKey] = decoded.enabled
                        iirEnableByDevAndMid[rec.deviceId to rec.moduleId] = decoded.enabled
                    }

                    (rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_PREGAIN ||
                        rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_PREGAIN ||
                        rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_AUX_PREGAIN) &&
                        decoded is DecodedAcdbParam.GainQ13 -> {
                        iirPregainByExactKey[sidecarKey] = decoded.config.gainDb
                        iirPregainByDevAndMid[rec.deviceId to rec.moduleId] = decoded.config.gainDb
                    }

                    rec.paramId == AcdbKeyCatalog.LEGACY_PID_PBE_ENABLE && decoded is DecodedAcdbParam.ModuleEnable -> {
                        pbeRecordCount++
                        pbeEnabled = decoded.enabled
                    }
                }
            }

            for (rec in tractRecs) {
                val sr = rec.sampleRateHz.takeIf { it in 8_000..384_000 } ?: 48_000
                val srScore = sampleRatePreferenceScore(sr)
                val exactKey = LegacySidecarKey(rec.deviceId, rec.moduleId, rec.instanceId, sr)
                val decoded = AcdbCodecRegistry.decodeLegacy(rec, db.readPayload(rec))
                when (decoded) {
                    is DecodedAcdbParam.AudioReachMbdrc -> {
                        totalMatched++
                        mbdrcRecordCount++
                        val cfg: AudioReachMbdrcConfig = decoded.config
                        val isOn = mbdrcEnableByExactKey[exactKey]
                            ?: mbdrcEnableByDevAndMid[rec.deviceId to rec.moduleId]
                            ?: mbdrcEnableByDev[rec.deviceId]
                            ?: true
                        val xoverCfg = iirMbdrcXoverByDevAndMid[rec.deviceId to rec.moduleId]
                        val xoverByMask = xoverCfg?.entries?.associate { it.channelMask to it.activeFreqsHz }.orEmpty()
                        val defaultXover = xoverCfg?.entries?.firstOrNull()?.activeFreqsHz.orEmpty()
                        val devBonus = if (rec.deviceId == 124 || rec.deviceId == 14 || rec.deviceId == 15 || rec.deviceId == 10) 25 else 0
                        val score = srScore * 100 + cfg.numBands * 25 + devBonus + 20 + if (isOn) 15 else 0
                        if (score > bestMbdrcScore) {
                            bestMbdrcScore = score
                            bestMbdrcModuleId = rec.moduleId
                            bestMbdrc = AcdbMbdrcSnapshot(
                                isLegacy = true,
                                moduleEnabled = isOn,
                                numBands = cfg.numBands,
                                limiterEnabled = isOn && cfg.isLimiterEnabled,
                                hasEditableCrossovers = cfg.numBands > 1 && xoverCfg != null,
                                sourceFileName = fileName,
                                sampleRateHz = sr,
                                matchedRecordCount = mbdrcRecordCount,
                                channels = cfg.channelConfigs.map { ch ->
                                    AcdbMbdrcChannelSnapshot(
                                        channelMask = ch.channelMask,
                                        limiterThresholdDbfs = ch.limiter.thresholdDbfs,
                                        limiterHardThresholdDbfs = ch.limiter.hardThresholdDbfs,
                                        limiterMakeupGainDb = ch.limiter.makeupGainDb,
                                        bands = ch.bands,
                                        bandMutes = ch.bandMutes.map { it != 0 },
                                        crossoverFreqsHz = (xoverByMask[ch.channelMask] ?: defaultXover)
                                            .take((cfg.numBands - 1).coerceAtLeast(0)),
                                    )
                                },
                            )
                        }
                    }

                    is DecodedAcdbParam.LegacyMbdrc -> {
                        totalMatched++
                        mbdrcRecordCount++
                        val cfg: LegacyMbdrcConfig = decoded.config
                        val isOn = mbdrcEnableByExactKey[exactKey]
                            ?: mbdrcEnableByDevAndMid[rec.deviceId to rec.moduleId]
                            ?: mbdrcEnableByDev[rec.deviceId]
                            ?: true
                        val xover = mbdrcXoverByDevAndMid[rec.deviceId to rec.moduleId]
                            ?.take((cfg.header.numBands - 1).coerceAtLeast(0))
                            ?.filter { it in 20..24_000 }
                            .orEmpty()
                        val v2Bonus = if (cfg.header.isV2) 10 else 0
                        val score = srScore * 100 + cfg.header.numBands * 20 + v2Bonus + if (isOn) 15 else 0
                        if (score > bestMbdrcScore) {
                            bestMbdrcScore = score
                            bestMbdrcModuleId = rec.moduleId
                            bestMbdrc = AcdbMbdrcSnapshot(
                                isLegacy = true,
                                moduleEnabled = isOn,
                                numBands = cfg.header.numBands,
                                limiterEnabled = isOn,
                                hasEditableCrossovers = false,
                                sourceFileName = fileName,
                                sampleRateHz = sr,
                                matchedRecordCount = mbdrcRecordCount,
                                channels = listOf(
                                    AcdbMbdrcChannelSnapshot(
                                        channelMask = AcdbChannelMask.ALL_CHANNELS_V1,
                                        limiterThresholdDbfs = cfg.header.limiterThresholdDbfs,
                                        limiterHardThresholdDbfs = cfg.header.limiterThresholdDbfs,
                                        limiterMakeupGainDb = cfg.header.limiterMakeupGainDb,
                                        bands = cfg.bands,
                                        bandMutes = List(cfg.bands.size) { false },
                                        crossoverFreqsHz = xover,
                                    ),
                                ),
                            )
                        }
                    }

                    is DecodedAcdbParam.LegacyMsiirBiquads -> {
                        totalMatched++
                        iirRecordCount++
                        val cfg = decoded.config
                        val enCfg = msiirEnableByExactKey[exactKey] ?: msiirEnableByDev[rec.deviceId]
                        val pgCfg = msiirPregainByExactKey[exactKey] ?: msiirPregainByDev[rec.deviceId]
                        val enByRaw = enCfg?.entries?.associate { it.rawChannelMask to it.enabled }.orEmpty()
                        val pgByRaw = pgCfg?.entries?.associate { it.rawChannelMask to it.pregainDb }.orEmpty()
                        val channels = cfg.channelBanks.map { bank ->
                            val chOn = enByRaw[bank.rawChannelMask]
                                ?: enCfg?.entries?.firstOrNull()?.enabled
                                ?: true
                            val chPg = pgByRaw[bank.rawChannelMask]
                                ?: pgCfg?.entries?.firstOrNull()?.pregainDb
                                ?: 0.0
                            AcdbIirChannelSnapshot(
                                channelMask = bank.channelMask,
                                enabled = chOn,
                                pregainDb = chPg,
                                stages = bank.normalizedStages(),
                            )
                        }
                        val anyOn = channels.any { it.enabled }
                        val maxStages = channels.maxOfOrNull { it.stages.size } ?: 0
                        val maxNonFlat = channels.maxOfOrNull { ch -> ch.stages.count { !it.isUnityBypass } } ?: 0
                        val devBonus = if (rec.deviceId == 124 || rec.deviceId == 14 || rec.deviceId == 15 || rec.deviceId == 10) 25 else 0
                        val score = srScore * 100 + 40 + devBonus + maxNonFlat * 12 + maxStages * 2 + if (anyOn) 20 else 0
                        if (score > bestIirScore && channels.isNotEmpty()) {
                            bestIirScore = score
                            bestIirModuleId = rec.moduleId
                            bestIir = AcdbIirSnapshot(
                                kind = AcdbIirKind.LEGACY_IIR,
                                moduleEnabled = anyOn,
                                sourceFileName = fileName,
                                sampleRateHz = sr,
                                matchedRecordCount = iirRecordCount,
                                channels = channels,
                            )
                        }
                    }

                    is DecodedAcdbParam.LegacyIirBiquads -> {
                        totalMatched++
                        iirRecordCount++
                        val cfg: LegacyIirBiquadConfig = decoded.config
                        val stages = cfg.normalizedStages()
                        val nonFlat = stages.count { !it.isUnityBypass }
                        val isOn = iirEnableByExactKey[exactKey]
                            ?: iirEnableByDevAndMid[rec.deviceId to rec.moduleId]
                            ?: true
                        val midPriorityBonus = when (rec.moduleId) {
                            AcdbKeyCatalog.LEGACY_MID_IIR_TUNING_FILTER -> 30
                            AcdbKeyCatalog.LEGACY_MID_IIR_MBDRC_PRE -> 15
                            else -> 0
                        }
                        val score = srScore * 100 + midPriorityBonus + nonFlat * 12 + stages.size * 2 + if (isOn) 20 else 0
                        if (score > bestIirScore) {
                            bestIirScore = score
                            bestIirModuleId = rec.moduleId
                            bestIir = AcdbIirSnapshot(
                                kind = AcdbIirKind.LEGACY_IIR,
                                moduleEnabled = isOn,
                                sourceFileName = fileName,
                                sampleRateHz = sr,
                                matchedRecordCount = iirRecordCount,
                                channels = listOf(
                                    AcdbIirChannelSnapshot(
                                        channelMask = AcdbChannelMask.ALL_CHANNELS_V1,
                                        enabled = isOn,
                                        pregainDb = iirPregainByExactKey[exactKey]
                                            ?: iirPregainByDevAndMid[rec.deviceId to rec.moduleId]
                                            ?: 0.0,
                                        stages = stages,
                                    ),
                                ),
                            )
                        }
                    }

                    is DecodedAcdbParam.PoplessEq -> {
                        totalMatched++
                        iirRecordCount++
                        val isOn = iirEnableByDevAndMid[rec.deviceId to rec.moduleId] ?: true
                        val score = srScore * 60 + decoded.config.bands.size * 5
                        if (score > bestIirScore) {
                            bestIirScore = score
                            bestIir = buildPoplessSnapshot(decoded.config, isOn, fileName, sr, iirRecordCount)
                        }
                    }

                    is DecodedAcdbParam.GainQ13 -> {
                        if (
                            rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_PREGAIN ||
                            rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_MBDRC_PRE_PREGAIN ||
                            rec.paramId == AcdbKeyCatalog.LEGACY_PID_IIR_AUX_PREGAIN
                        ) {
                            // Handled as IIR pregain sidecar above
                        } else {
                            totalMatched++
                            gainRecordCount++
                            if (decoded.config.gainQ13 > 0) {
                                val vs = rec.volumeStepIndex
                                if (rec.table == LegacyCalTable.AVOL_VOLUME_STEP || vs != null) {
                                    val k = Triple(rec.deviceId, rec.moduleId, rec.paramId)
                                    volumeStepsByDevPid.getOrPut(k) { LinkedHashMap() }[vs ?: 0] = decoded.config.gainDb
                                } else if (directBaselineGainDb == null || sr == 48_000) {
                                    directBaselineGainDb = decoded.config.gainDb
                                }
                            }
                        }
                    }

                    is DecodedAcdbParam.StereoGainQ13 -> {
                        totalMatched++
                        gainRecordCount++
                        gainPerChannel = true
                        if (decoded.config.left.gainQ13 > 0 || decoded.config.right.gainQ13 > 0) {
                            val avgGain = (decoded.config.left.gainDb + decoded.config.right.gainDb) * 0.5
                            val vs = rec.volumeStepIndex
                            if (rec.table == LegacyCalTable.AVOL_VOLUME_STEP || vs != null) {
                                val k = Triple(rec.deviceId, rec.moduleId, rec.paramId)
                                volumeStepsByDevPid.getOrPut(k) { LinkedHashMap() }[vs ?: 0] = avgGain
                            } else if (directBaselineGainDb == null || sr == 48_000) {
                                directBaselineGainDb = avgGain
                            }
                        }
                    }

                    is DecodedAcdbParam.VolCtrlRamp -> {
                        totalMatched++
                        gainRecordCount++
                        if (stockRampPeriodMs == null || sr == 48_000) {
                            stockRampPeriodMs = decoded.config.periodMs.toInt()
                            stockRampCurve = decoded.config.rampingCurve.toInt()
                        }
                    }

                    is DecodedAcdbParam.PbeBass -> {
                        totalMatched++
                        pbeRecordCount++
                        if (pbeConfig == null || sr == 48_000) {
                            pbeConfig = decoded.config
                        }
                    }

                    is DecodedAcdbParam.LegacyResamplerMode -> {
                        if (rec.moduleId == AcdbKeyCatalog.LEGACY_MID_RESAMPLER) {
                            totalMatched++
                            legacyResamplerRecordCount++
                            if (legacyResamplerCfg == null || sr == 48_000) {
                                legacyResamplerCfg = decoded.config
                                legacyResamplerFile = fileName
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }

        val bestVolSteps = volumeStepsByDevPid.values
            .filter { steps -> steps.size >= 3 && (steps.values.max() - steps.values.min()) >= 1.0 }
            .maxByOrNull { it.size }
            .orEmpty()
        val sortedVolStepsDb = bestVolSteps.values.sorted()
        val volStepCount = sortedVolStepsDb.size
        val volMinDb = sortedVolStepsDb.firstOrNull()
        val volMaxDb = sortedVolStepsDb.lastOrNull()
        val resolvedBaselineGain = directBaselineGainDb ?: volMaxDb ?: 0.0

        val finalMbdrc = bestMbdrc?.copy(matchedRecordCount = mbdrcRecordCount)
        val finalIir = bestIir?.copy(matchedRecordCount = iirRecordCount)
        val finalGain = if (gainRecordCount > 0) {
            AcdbGainSnapshot(
                moduleEnabled = true,
                baselineGainDb = resolvedBaselineGain,
                supportsPerChannelStereo = gainPerChannel,
                supportsStereoBalance = gainPerChannel,
                volumeStepCount = volStepCount,
                volumeMinDb = volMinDb,
                volumeMaxDb = volMaxDb,
                volumeStepsDb = sortedVolStepsDb,
                stockRampPeriodMs = stockRampPeriodMs,
                stockRampCurve = stockRampCurve,
                matchedRecordCount = gainRecordCount,
            )
        } else {
            null
        }
        val finalPbe = if (pbeRecordCount > 0) {
            AcdbPbeSnapshot(
                pbeEnabled = pbeEnabled,
                pbeConfig = pbeConfig,
                bassBoostStrength = null,
                virtualizerStrength = null,
                matchedRecordCount = pbeRecordCount,
            )
        } else {
            null
        }
        val finalLegacyResampler = legacyResamplerCfg?.let { cfg ->
            AcdbLegacyResamplerSnapshot(
                stockDynamicMode = cfg.dynamicMode,
                stockDelayType = cfg.delayType,
                sourceFileName = legacyResamplerFile,
                matchedRecordCount = legacyResamplerRecordCount,
            )
        }

        val bestSpGroup = spV2Groups.values.maxByOrNull { g ->
            sampleRatePreferenceScore(g.sampleRateHz) * 100 +
                (if (g.deviceId == 124) 60 else 0) +
                (if (g.hpfCfg != null) 20 else 0) +
                (if (g.exCfg != null) 20 else 0) +
                (if (g.thCfg != null) 15 else 0) +
                (if (g.masterEnabled == true) 10 else 0)
        }
        val finalSpV2 = bestSpGroup?.let { g ->
            val st = g.staticCfg
            val hpf = g.hpfCfg
            val ex = g.exCfg
            val th = g.thCfg
            val acm = g.acmCfg
            val (_, peakHz) = ex?.evaluateResonanceSpectrumDb(
                AcdbTunerCurveMath.generateLogFreqGrid(60.0, 4_000.0, 96),
            ) ?: (emptyList<Double>() to null)
            AcdbSpeakerProtectionSnapshot(
                masterEnabled = g.masterEnabled ?: true,
                hpfFeatureEnabled = st?.hpfEnabled ?: (hpf != null),
                thermalFeatureEnabled = st?.thermalEnabled ?: (th != null),
                excursionFeatureEnabled = st?.excursionEnabled ?: (ex != null),
                acmFeatureEnabled = st?.acmEnabled ?: false,
                sampleRateHz = g.sampleRateHz,
                hpfConfig = hpf,
                stockHpfCutoffHz = hpf?.estimateCutoffHz(g.sampleRateHz),
                stockHpfOrder = hpf?.estimateOrder(g.sampleRateHz) ?: 0,
                excursionConfig = ex,
                stockXmaxMm = ex?.xmaxMm,
                stockExGainLimitDb = ex?.exGainLimitDb,
                resonancePeakHz = peakHz,
                thermalConfig = th,
                stockTmaxCelsius = th?.tMaxCelsius,
                stockTmaxHardCapCelsius = th?.tMaxHardCapCelsius,
                acmConfig = acm,
                stockTmarginCelsius = acm?.tMarginCelsius,
                sourceFileName = g.fileName,
                matchedRecordCount = spV2TotalRecords,
            )
        }

        val finalAig = if (aigRecordCount > 0 || aigEnabled != null) {
            AcdbAigSnapshot(
                enabled = aigEnabled ?: false,
                matchedRecordCount = aigRecordCount,
            )
        } else {
            null
        }
        val finalNoiseReduction = AcdbSpecialModuleKind.entries
            .filter {
                it.group == AcdbSpecialModuleGroup.NOISE_REDUCTION &&
                    it.moduleId in specialModuleEnabled &&
                    micHardwareTruth.isNoiseReductionModuleSupported(it, category)
            }
            .map { kind ->
                AcdbToggleModuleSnapshot(
                    moduleId = kind.moduleId,
                    kind = kind,
                    enabled = specialModuleEnabled[kind.moduleId] == true,
                    matchedRecordCount = specialModuleCounts[kind.moduleId] ?: 1,
                )
            }
        val finalVoiceEnhancements = AcdbSpecialModuleKind.entries
            .filter { it.group == AcdbSpecialModuleGroup.VOICE_ENHANCEMENT && it.moduleId in specialModuleEnabled }
            .map { kind ->
                AcdbToggleModuleSnapshot(
                    moduleId = kind.moduleId,
                    kind = kind,
                    enabled = specialModuleEnabled[kind.moduleId] == true,
                    matchedRecordCount = specialModuleCounts[kind.moduleId] ?: 1,
                )
            }
        val finalSpeakerFx = AcdbSpecialModuleKind.entries
            .filter { it.group == AcdbSpecialModuleGroup.SPEAKER_FX && it.moduleId in specialModuleEnabled }
            .map { kind ->
                AcdbToggleModuleSnapshot(
                    moduleId = kind.moduleId,
                    kind = kind,
                    enabled = specialModuleEnabled[kind.moduleId] == true,
                    matchedRecordCount = specialModuleCounts[kind.moduleId] ?: 1,
                )
            }

        if (
            finalMbdrc == null &&
            finalIir == null &&
            finalGain == null &&
            finalPbe == null &&
            finalLegacyResampler == null &&
            finalSpV2 == null &&
            finalAig == null &&
            finalNoiseReduction.isEmpty() &&
            finalVoiceEnhancements.isEmpty() &&
            finalSpeakerFx.isEmpty()
        ) {
            return null
        }

        val blocks = buildList {
            if (finalMbdrc != null) {
                val mbdrcLabel = if (bestMbdrcModuleId == AcdbKeyCatalog.LEGACY_MID_IIR_MBDRC) {
                    "QDSP6 IIR-MBDRC (${finalMbdrc.numBands}b)"
                } else {
                    "QDSP6 MBDRC (${finalMbdrc.numBands}b)"
                }
                add(
                    AcdbPipelineBlockSummary(
                        moduleId = bestMbdrcModuleId,
                        shortName = mbdrcLabel,
                        stockEnabled = finalMbdrc.moduleEnabled,
                    ),
                )
            }
            if (finalSpV2 != null) {
                add(
                    AcdbPipelineBlockSummary(
                        moduleId = AcdbKeyCatalog.LEGACY_MID_FB_SPKR_PROT_RX,
                        shortName = "SP V2",
                        stockEnabled = finalSpV2.masterEnabled,
                    ),
                )
            }
            if (finalIir != null) {
                add(
                    AcdbPipelineBlockSummary(
                        moduleId = bestIirModuleId,
                        shortName = if (bestIirModuleId == AcdbKeyCatalog.LEGACY_MID_MSIIR) "QDSP6 MSIIR" else "QDSP6 IIR",
                        stockEnabled = finalIir.isStockEffectivelyEnabled,
                        stageCount = finalIir.activeStockStageCount.takeIf { it > 0 },
                    ),
                )
            }
            if (finalGain != null) {
                add(
                    AcdbPipelineBlockSummary(
                        moduleId = AcdbKeyCatalog.LEGACY_MID_VOL_CTRL,
                        shortName = "Gain / VolCtrl",
                        stockEnabled = null,
                        stepCount = finalGain.volumeStepCount.takeIf { it > 1 },
                    ),
                )
            }
            if (finalPbe != null) {
                add(
                    AcdbPipelineBlockSummary(
                        moduleId = AcdbKeyCatalog.LEGACY_MID_PBE,
                        shortName = "QDSP6 PBE",
                        stockEnabled = finalPbe.pbeEnabled,
                    ),
                )
            }
            if (finalLegacyResampler != null) {
                add(
                    AcdbPipelineBlockSummary(
                        moduleId = AcdbKeyCatalog.LEGACY_MID_RESAMPLER,
                        shortName = "THD Resampler",
                    ),
                )
            }
        }

        finalMbdrc?.let { m -> collectScopes(m.channels.map { it.channelMask }, availableScopes) }
        finalIir?.let { eq -> collectScopes(eq.channels.map { it.channelMask }, availableScopes) }

        return AcdbTractSnapshot(
            category = category,
            availableChannelScopes = orderedChannelScopes(availableScopes),
            mbdrc = finalMbdrc,
            sal = null,
            iir = finalIir,
            gain = finalGain,
            pbe = finalPbe,
            mfc = null,
            legacyResampler = finalLegacyResampler,
            speakerProtection = finalSpV2,
            aig = finalAig,
            noiseReductionModules = finalNoiseReduction,
            voiceEnhancementModules = finalVoiceEnhancements,
            speakerFxModules = finalSpeakerFx,
            devicePipelineBlocks = blocks,
            totalMatchedRecords = totalMatched,
        )
    }

    private fun mergeTractSnapshots(
        category: AcdbTractCategory,
        ar: AcdbTractSnapshot?,
        leg: AcdbTractSnapshot?,
    ): AcdbTractSnapshot? {
        if (ar == null) return leg
        if (leg == null) return ar
        val scopes = LinkedHashSet<AcdbChannelScope>()
        scopes.addAll(ar.availableChannelScopes)
        scopes.addAll(leg.availableChannelScopes)
        return AcdbTractSnapshot(
            category = category,
            availableChannelScopes = orderedChannelScopes(scopes),
            mbdrc = ar.mbdrc ?: leg.mbdrc,
            sal = ar.sal ?: leg.sal,
            iir = ar.iir ?: leg.iir,
            gain = ar.gain ?: leg.gain,
            pbe = ar.pbe ?: leg.pbe,
            mfc = ar.mfc ?: leg.mfc,
            legacyResampler = ar.legacyResampler ?: leg.legacyResampler,
            speakerProtection = ar.speakerProtection ?: leg.speakerProtection,
            audioSphere = ar.audioSphere ?: leg.audioSphere,
            aig = ar.aig ?: leg.aig,
            msppEnabled = ar.msppEnabled ?: leg.msppEnabled,
            noiseReductionModules = ar.noiseReductionModules.ifEmpty { leg.noiseReductionModules },
            voiceEnhancementModules = ar.voiceEnhancementModules.ifEmpty { leg.voiceEnhancementModules },
            speakerFxModules = ar.speakerFxModules.ifEmpty { leg.speakerFxModules },
            devicePipelineBlocks = ar.devicePipelineBlocks.ifEmpty { leg.devicePipelineBlocks },
            vendorModules = ar.vendorModules.ifEmpty { leg.vendorModules },
            oemCloneProfiles = ar.oemCloneProfiles.ifEmpty { leg.oemCloneProfiles },
            totalMatchedRecords = ar.totalMatchedRecords + leg.totalMatchedRecords,
        )
    }

    private fun collectScopes(masks: List<AcdbChannelMask>, out: MutableSet<AcdbChannelScope>) {
        for (m in masks) {
            if (m.isAllChannelsWildcard) continue
            val types = m.activeChannelTypes()
            if (types == listOf(1)) out += AcdbChannelScope.CHANNEL_L_PRIMARY
            if (types == listOf(2)) out += AcdbChannelScope.CHANNEL_R_SECONDARY
            if (types == listOf(3)) out += AcdbChannelScope.CHANNEL_C_TERTIARY
            if (types == listOf(4)) out += AcdbChannelScope.CHANNEL_4_QUATERNARY
        }
    }

    private fun orderedChannelScopes(raw: Set<AcdbChannelScope>): List<AcdbChannelScope> = buildList {
        add(AcdbChannelScope.ALL_CHANNELS)
        if (AcdbChannelScope.CHANNEL_R_SECONDARY in raw) add(AcdbChannelScope.CHANNEL_R_SECONDARY)
        if (AcdbChannelScope.CHANNEL_L_PRIMARY in raw) add(AcdbChannelScope.CHANNEL_L_PRIMARY)
        if (AcdbChannelScope.CHANNEL_C_TERTIARY in raw) add(AcdbChannelScope.CHANNEL_C_TERTIARY)
        if (AcdbChannelScope.CHANNEL_4_QUATERNARY in raw) add(AcdbChannelScope.CHANNEL_4_QUATERNARY)
    }

    private fun sampleRatePreferenceScore(sr: Int): Int = when (sr) {
        48_000 -> 10
        96_000 -> 8
        44_100 -> 7
        192_000 -> 6
        else -> 3
    }

    private val INTERESTING_SHARED_STREAM_MIDS: Set<UInt> = setOf(
        AcdbKeyCatalog.MID_POPLESS_EQUALIZER,
        AcdbKeyCatalog.MID_PBE,
        AcdbKeyCatalog.MID_BASS_BOOST,
        AcdbKeyCatalog.MID_VIRTUALIZER,
        AcdbKeyCatalog.MID_REVERB,
        AcdbKeyCatalog.MID_VOL_CTRL,
        AcdbKeyCatalog.MID_SOFT_PAUSE,
    )

    private data class LegacySidecarKey(
        val deviceId: Int,
        val moduleId: UInt,
        val instanceId: UInt,
        val sampleRateHz: Int,
    )
}
