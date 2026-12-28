package com.nlsound.core.audio.acdb.tfa

import com.nlsound.core.audio.acdb.AcdbContainerParser
import com.nlsound.core.audio.acdb.AcdbContainerRebuilder
import com.nlsound.core.audio.acdb.AcdbExternalDictionary
import com.nlsound.core.audio.acdb.AcdbKeyCatalog
import com.nlsound.core.audio.acdb.AcdbKeyVal
import com.nlsound.core.audio.acdb.AcdbParseResult
import com.nlsound.core.audio.acdb.AcdbRebuildResult
import com.nlsound.core.audio.acdb.AcdbRowScopedEdit
import com.nlsound.core.audio.acdb.ParsedAcdbContainer
import com.nlsound.core.smartpa.codec.tfa.TfaDspPayload
import com.nlsound.core.smartpa.codec.tfa.TfaSpeakerBoostCodec
import com.nlsound.core.smartpa.model.AmpDspEqBank
import com.nlsound.core.smartpa.model.AmpFilterType
import com.nlsound.core.smartpa.model.AmpRawInspectorNode
import com.nlsound.core.smartpa.model.AmpSpeakerProtChannel
import com.nlsound.core.smartpa.model.AmpSpeakerProtFlag
import com.nlsound.core.smartpa.model.AmpSpeakerProtSummary
import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation

/**
 * Zero-hardcode bridge between Qualcomm ACDB calibration databases (AudioReach & Legacy)
 * and NXP TFA2 SpeakerBoost RPC payloads (`BQFB`, `SB SetAlgoParams`, `MBDRC`, `Excursion`).
 * Discovers records strictly by protocol structure & BIBO stability — zero hardcoded MID/PID/offsets.
 */
object AcdbTfaSpeakerBoostBridge {

    private data class DecodedRecord(
        val decoded: TfaDspPayload,
        val path: String,
        val poolHex: String,
        val metaSub: String,
        val scenarioTag: String,
        val isMono: Boolean,
        val profileGroupKey: String,
        val isServiceOrTest: Boolean,
    )

    fun enrichWorkspaceWithAcdbTfaDsp(
        workspace: AmpWorkspaceSnapshot,
        acdbFiles: Map<String, ByteArray>,
        audioReachDictionary: AcdbExternalDictionary = AcdbExternalDictionary(),
    ): AmpWorkspaceSnapshot {
        if (acdbFiles.isEmpty()) return workspace
        val eqBanks = ArrayList<AmpDspEqBank>()
        val protBlocks = ArrayList<AmpSpeakerProtSummary>()
        val inspectorChildren = ArrayList<AmpRawInspectorNode>()
        val decodedRecords = ArrayList<DecodedRecord>()
        val lsByGroup = LinkedHashMap<String, Pair<String, TfaDspPayload.SbLsModel>>()
        val lsByMode = LinkedHashMap<String, Pair<String, TfaDspPayload.SbLsModel>>()
        val seenPoolKeys = HashSet<String>()

        for ((path, bytes) in acdbFiles) {
            val parseRes = AcdbContainerParser.parse(bytes, path)
            if (parseRes !is AcdbParseResult.Success) continue
            when (val container = parseRes.container) {
                is ParsedAcdbContainer.AudioReach -> {
                    val db = container.db
                    for (rec in db.parameters) {
                        val key = "$path:0x${rec.poolOffset.toString(16)}"
                        if (!seenPoolKeys.add(key)) continue
                        val payload = db.readPayload(rec)
                        val decoded = TfaSpeakerBoostCodec.detectAndParse(payload) ?: continue
                        val poolHex = "0x${rec.poolOffset.toString(16)}"
                        val metaSub = "MID 0x${rec.moduleId.toString(16)} · PID 0x${rec.paramId.toString(16)} · $poolHex"
                        val (scenarioTag, isService) = resolveScenarioTag(rec.keyVector, audioReachDictionary)
                        val isMono = isMonoPayload(decoded)
                        val groupKey = "$path|${if (isMono) "mono" else "stereo"}|$scenarioTag"
                        val item = DecodedRecord(decoded, path, poolHex, metaSub, scenarioTag, isMono, groupKey, isService)
                        decodedRecords += item
                        if (decoded is TfaDspPayload.SbLsModel) {
                            lsByGroup.putIfAbsent(groupKey, poolHex to decoded)
                            lsByMode.putIfAbsent("$path|${if (isMono) "mono" else "stereo"}", poolHex to decoded)
                        }
                    }
                }
                is ParsedAcdbContainer.LegacyQcmsnddb -> {
                    val db = container.db
                    for (rec in db.parameters) {
                        val key = "$path:0x${rec.dataPoolOffset.toString(16)}"
                        if (!seenPoolKeys.add(key)) continue
                        val payload = db.readPayload(rec)
                        val decoded = TfaSpeakerBoostCodec.detectAndParse(payload) ?: continue
                        val poolHex = "0x${rec.dataPoolOffset.toString(16)}"
                        val metaSub = "${rec.table.name} · MID 0x${rec.moduleId.toString(16)} · PID 0x${rec.paramId.toString(16)} · $poolHex"
                        val (scenarioTag, isService) = normalizeLegacyDeviceScenario(rec.deviceName)
                        val isMono = isMonoPayload(decoded)
                        val groupKey = "$path|${if (isMono) "mono" else "stereo"}|$scenarioTag"
                        val item = DecodedRecord(decoded, path, poolHex, metaSub, scenarioTag, isMono, groupKey, isService)
                        decodedRecords += item
                        if (decoded is TfaDspPayload.SbLsModel) {
                            lsByGroup.putIfAbsent(groupKey, poolHex to decoded)
                            lsByMode.putIfAbsent("$path|${if (isMono) "mono" else "stereo"}", poolHex to decoded)
                        }
                    }
                }
            }
        }

        for (item in decodedRecords) {
            val modeKey = "${item.path}|${if (item.isMono) "mono" else "stereo"}"
            val lsPair = lsByGroup[item.profileGroupKey] ?: lsByMode[modeKey]
            collectDecoded(
                item = item,
                lsPair = lsPair,
                eqBanks = eqBanks,
                protBlocks = protBlocks,
                inspectorChildren = inspectorChildren,
            )
        }

        if (eqBanks.isEmpty() && protBlocks.isEmpty() && inspectorChildren.isEmpty()) {
            return workspace
        }

        val mediaEqModes = eqBanks
            .filter { it.scenarioTag == "media" }
            .mapTo(HashSet()) { it.sourcePath to it.isMono }
        val sortedBanks = eqBanks.map { b ->
            if (b.scenarioTag == "default" && (b.sourcePath to b.isMono) in mediaEqModes) {
                b.copy(isServiceOrTest = true)
            } else {
                b
            }
        }.sortedWith(
            compareBy<AmpDspEqBank> { it.isServiceOrTest }
                .thenBy { it.isMono }
                .thenBy { scenarioPriority(it.scenarioTag) }
                .thenBy { it.scenarioTag }
                .thenByDescending { it.bands.size },
        )
        val mediaProtModes = protBlocks
            .filter { it.scenarioTag == "media" }
            .mapTo(HashSet()) { it.sourcePath to it.isMono }
        val sortedProt = protBlocks.map { p ->
            if (p.scenarioTag == "default" && (p.sourcePath to p.isMono) in mediaProtModes) {
                p.copy(isServiceOrTest = true)
            } else {
                p
            }
        }.sortedWith(
            compareBy<AmpSpeakerProtSummary> { it.isServiceOrTest }
                .thenBy { it.isMono }
                .thenBy { scenarioPriority(it.scenarioTag) }
                .thenBy { it.scenarioTag },
        )
        val newInspector = if (inspectorChildren.isNotEmpty()) {
            workspace.inspectorTree + AmpRawInspectorNode(
                id = "acdb_tfa_speakerboost",
                label = "ACDB TFA2 SpeakerBoost (${inspectorChildren.size})",
                subtitle = "Discovered structurally (zero-hardcode)",
                kind = "GROUP",
                children = inspectorChildren,
            )
        } else {
            workspace.inspectorTree
        }

        return workspace.copy(
            dspEqBanks = workspace.dspEqBanks + sortedBanks,
            speakerProtBlocks = workspace.speakerProtBlocks + sortedProt,
            inspectorTree = newInspector,
        )
    }

    private fun isMonoPayload(decoded: TfaDspPayload): Boolean = when (decoded) {
        is TfaDspPayload.Bqfb -> (decoded.flags and 0x04) != 0
        is TfaDspPayload.SbAlgoParams -> decoded.isMono
        is TfaDspPayload.SbLsModel -> decoded.isMono
        is TfaDspPayload.SbMbDrc -> (decoded.flags and 0x04) != 0
        is TfaDspPayload.SbExcursionFilters -> (decoded.flags and 0x04) != 0
    }

    private fun scenarioPriority(tag: String): Int = when (tag) {
        "media" -> 0
        "speaker_protected" -> 1
        "default" -> 2
        "voice" -> 3
        "ringtone" -> 4
        "voip" -> 5
        "receiver" -> 6
        "speaker_reverse" -> 7
        "speaker_safe" -> 8
        else -> 9
    }

    private fun normalizeLegacyDeviceScenario(rawDeviceName: String): Pair<String, Boolean> {
        if (rawDeviceName.isBlank()) return "default" to false
        val clean = rawDeviceName.trim().uppercase()
            .removePrefix("SND_DEVICE_OUT_")
            .removePrefix("SND_DEVICE_IN_")
        val low = clean.lowercase()
        return when {
            low.contains("mmi") || low.contains("ftm") || low.contains("cal") ||
                low.contains("test") || low.contains("diag") -> {
                if (low.contains("handset") || low.contains("earpiece") || low.contains("receiver")) {
                    "mmi_receiver" to true
                } else {
                    "mmi_playback" to true
                }
            }
            low.contains("voip") || low.contains("communication") -> "voip" to false
            low.contains("ringtone") -> "ringtone" to false
            low.contains("voice") -> "voice" to false
            low == "speaker" || low == "speaker_stereo" -> "media" to false
            low == "speaker_protected" || low == "speaker_stereo_protected" -> "speaker_protected" to false
            low.contains("speaker_reverse") || low.contains("reverse") -> "speaker_reverse" to false
            low.contains("speaker_safe") -> "speaker_safe" to false
            low.contains("handset") || low.contains("earpiece") || low.contains("receiver") -> "receiver" to false
            else -> clean.replace('_', ' ').lowercase().replaceFirstChar { it.uppercaseChar() } to false
        }
    }

    private fun resolveScenarioTag(
        keyVector: List<AcdbKeyVal>,
        dict: AcdbExternalDictionary = AcdbExternalDictionary(),
    ): Pair<String, Boolean> {
        if (keyVector.isEmpty()) return "default" to false
        for (kv in keyVector) {
            val resolved = dict.resolveDeviceValueName(kv.keyId, kv.valueId)
            if (!resolved.isNullOrBlank() && !resolved.startsWith("0x", ignoreCase = true)) {
                return AcdbKeyCatalog.normalizeVendorScenarioName(resolved)
            }
        }
        keyVector.firstOrNull { it.keyId == AcdbKeyCatalog.KEY_SPEAKER_ROTATION }?.let { kv ->
            return when (kv.valueId) {
                0u -> "media" to false
                1u -> "mmi_receiver" to true
                2u -> "mmi_playback" to true
                3u -> "voice" to false
                4u -> "ringtone" to false
                5u -> "voip" to false
                else -> "scenario_${kv.valueId.toInt() + 1}" to false
            }
        }
        for (kv in keyVector) {
            val resolved = dict.resolveValueName(kv.keyId, kv.valueId)
            if (resolved.isNotBlank() && !resolved.startsWith("0x", ignoreCase = true)) {
                return AcdbKeyCatalog.normalizeVendorScenarioName(resolved)
            }
        }
        return "scenario_${keyVector.first().valueId.toInt() + 1}" to false
    }

    private fun collectDecoded(
        item: DecodedRecord,
        lsPair: Pair<String, TfaDspPayload.SbLsModel>?,
        eqBanks: MutableList<AmpDspEqBank>,
        protBlocks: MutableList<AmpSpeakerProtSummary>,
        inspectorChildren: MutableList<AmpRawInspectorNode>,
    ) {
        val decoded = item.decoded
        val path = item.path
        val poolHex = item.poolHex
        val metaSub = item.metaSub
        val modeLabel = if (item.isMono) "Mono" else "Stereo"
        when (decoded) {
            is TfaDspPayload.Bqfb -> {
                val activeBands = decoded.slots
                    .filterNot { it.bypassed }
                    .map { it.band }
                    .filterNot {
                        it.filterType == AmpFilterType.PEAKING &&
                            kotlin.math.abs(it.gainDb) < 0.05 &&
                            kotlin.math.abs(it.passbandGainDb) < 0.05
                    }
                val chCount = if (decoded.channelSplitIndex < decoded.slots.size && activeBands.any { it.channelBank == 1 }) 2 else 1
                eqBanks += AmpDspEqBank(
                    sourceId = "acdb_bqfb:$path:$poolHex",
                    sourcePath = path,
                    label = "$modeLabel · ${item.scenarioTag}",
                    sampleRateHz = TfaSpeakerBoostCodec.DEFAULT_SAMPLE_RATE_HZ,
                    channelCount = chCount,
                    totalSlotsPerChannel = decoded.channelSplitIndex,
                    channelSplitIndex = decoded.channelSplitIndex,
                    bands = activeBands,
                    profileGroupKey = item.profileGroupKey,
                    isMono = item.isMono,
                    scenarioTag = item.scenarioTag,
                    isServiceOrTest = item.isServiceOrTest,
                )
                inspectorChildren += AmpRawInspectorNode(
                    id = "insp_bqfb:$path:$poolHex",
                    label = "BQFB SetCoeffs ($poolHex)",
                    subtitle = "$metaSub · ${activeBands.size} active biquads",
                    kind = "BQFB",
                    children = activeBands.map { b ->
                        AmpRawInspectorNode(
                            id = "insp_bq:$path:$poolHex:${b.slotIndex}",
                            label = "Ch${b.channelBank + 1} BQ[${b.slotIndex}] ${b.filterType.name}",
                            subtitle = "${b.frequencyHz.toInt()} Hz · Q=${"%.2f".format(b.q)} · ${"%.1f".format(b.gainDb)} dB (pb ${"%.1f".format(b.passbandGainDb)} dB)",
                            kind = "BIQUAD",
                        )
                    },
                )
            }
            is TfaDspPayload.SbAlgoParams -> {
                val flags = listOf(
                    AmpSpeakerProtFlag(
                        id = "sb:$path:$poolHex:word:1",
                        sourcePath = path,
                        wordIndex = 1,
                        labelKey = "speaker_protection",
                        enabled = decoded.enableFlags.getOrNull(0) ?: false,
                        stockEnabled = decoded.enableFlags.getOrNull(0) ?: false,
                    ),
                    AmpSpeakerProtFlag(
                        id = "sb:$path:$poolHex:word:2",
                        sourcePath = path,
                        wordIndex = 2,
                        labelKey = "excursion_limiter",
                        enabled = decoded.enableFlags.getOrNull(1) ?: false,
                        stockEnabled = decoded.enableFlags.getOrNull(1) ?: false,
                    ),
                    AmpSpeakerProtFlag(
                        id = "sb:$path:$poolHex:word:3",
                        sourcePath = path,
                        wordIndex = 3,
                        labelKey = "thermal_protection",
                        enabled = decoded.enableFlags.getOrNull(2) ?: false,
                        stockEnabled = decoded.enableFlags.getOrNull(2) ?: false,
                    ),
                )
                val lsModel = lsPair?.second
                val chCount = maxOf(decoded.channelCount(), lsModel?.channelF0Hz?.size ?: 0)
                val channels = (0 until chCount).map { ch ->
                    val base = decoded.channelBase(ch)
                    val lsF0 = lsModel?.channelF0Hz?.getOrNull(ch)
                    val sbLowBand = decoded.words.getOrNull(base + 3)?.takeIf { it in 150..2500 }
                    val lsQ = lsModel?.channelQ?.getOrNull(ch) ?: 2.5
                    val lsXmax = lsModel?.channelXmaxMm?.getOrNull(ch)
                    val sbTmax = decoded.words.getOrNull(base + 8)?.takeIf { it in 50..180 }
                    val lsTmax = lsModel?.channelTmaxC?.getOrNull(ch)
                    val sbExLim = decoded.words.getOrNull(base + 10)
                        ?.let { it / 32_768.0 }
                        ?.takeIf { it in -40.0..0.0 }
                    AmpSpeakerProtChannel(
                        channelIndex = ch,
                        f0Hz = lsF0 ?: sbLowBand,
                        qResonance = lsQ,
                        xmaxMm = lsXmax,
                        xmaxWordIndex = if (lsXmax != null) ch * 32 + 1 else null,
                        tmaxC = sbTmax ?: lsTmax,
                        tmaxWordIndex = if (sbTmax != null) base + 8 else null,
                        exGainLimitDb = sbExLim,
                        exGainLimitWordIndex = if (sbExLim != null) base + 10 else null,
                        lowBandFreqHz = sbLowBand,
                        lowBandFreqWordIndex = if (sbLowBand != null) base + 3 else null,
                    )
                }
                protBlocks += AmpSpeakerProtSummary(
                    sourceId = "acdb_sb:$path:$poolHex",
                    sourcePath = path,
                    algoVersionHex = "0x${decoded.algoVersion.toString(16)}",
                    isMono = decoded.isMono,
                    flags = flags,
                    estimatedF0Hz = channels.firstOrNull()?.f0Hz,
                    estimatedTmaxC = channels.firstOrNull()?.tmaxC,
                    wordCount = decoded.words.size,
                    label = "$modeLabel · ${item.scenarioTag}",
                    profileGroupKey = item.profileGroupKey,
                    scenarioTag = item.scenarioTag,
                    lsModelSourceId = lsPair?.let { "acdb_ls:$path:${it.first}" },
                    lsModelSourcePath = lsPair?.let { path },
                    channels = channels,
                    isServiceOrTest = item.isServiceOrTest,
                )
                inspectorChildren += AmpRawInspectorNode(
                    id = "insp_sb:$path:$poolHex",
                    label = "SB SetAlgoParams ($poolHex)",
                    subtitle = "$metaSub · ${if (decoded.isMono) "mono" else "stereo"} · ${decoded.words.size} words",
                    kind = "SB",
                )
            }
            is TfaDspPayload.SbLsModel -> {
                val f0Text = decoded.channelF0Hz.joinToString("/") { "${it}Hz" }
                val xmaxText = decoded.channelXmaxMm.joinToString("/") { "%.2fmm".format(it) }
                inspectorChildren += AmpRawInspectorNode(
                    id = "insp_ls:$path:$poolHex",
                    label = "SB SetLsModel ($poolHex)",
                    subtitle = "$metaSub · ${if (decoded.isMono) "mono" else "stereo"} · f0=$f0Text · Xmax=$xmaxText",
                    kind = "LSMODEL",
                )
            }
            is TfaDspPayload.SbMbDrc -> {
                inspectorChildren += AmpRawInspectorNode(
                    id = "insp_mbdrc:$path:$poolHex",
                    label = "SB SetMBDrc ($poolHex)",
                    subtitle = "$metaSub · ${decoded.rawLength} B",
                    kind = "MBDRC",
                )
            }
            is TfaDspPayload.SbExcursionFilters -> {
                inspectorChildren += AmpRawInspectorNode(
                    id = "insp_excur:$path:$poolHex",
                    label = "SB SetExcursionFilters ($poolHex)",
                    subtitle = "$metaSub · ${decoded.rawLength} B",
                    kind = "EXCURSION",
                )
            }
        }
    }

    fun applySmartPaAcdbOperations(
        baseAcdbBytes: ByteArray,
        sourcePath: String,
        ops: List<AmpBinaryOperation>,
    ): AcdbRebuildResult? {
        val activeOps = ops.filter {
            it.enabled &&
                it.targetPath == sourcePath &&
                (it.kind == AmpBinaryOpKind.SET_COEFF_BLOCK || it.kind == AmpBinaryOpKind.SET_DSP_PARAM)
        }
        if (activeOps.isEmpty()) return null

        val parseRes = AcdbContainerParser.parse(baseAcdbBytes, sourcePath)
        if (parseRes !is AcdbParseResult.Success) return null

        return when (val container = parseRes.container) {
            is ParsedAcdbContainer.AudioReach -> {
                val db = container.db
                val edits = ArrayList<AcdbRowScopedEdit>()
                val patchedByPool = LinkedHashMap<Int, ByteArray>()
                for (op in activeOps) {
                    val targetPoolHex = parsePoolHexFromKey(op.key) ?: continue
                    for (rec in db.parameters) {
                        if ("0x${rec.poolOffset.toString(16)}".equals(targetPoolHex, ignoreCase = true)) {
                            val current = patchedByPool[rec.poolOffset] ?: db.readPayload(rec)
                            val updated = applySingleOp(current, op) ?: continue
                            patchedByPool[rec.poolOffset] = updated
                            edits += AcdbRowScopedEdit.fromAudioReach(rec, updated)
                        }
                    }
                }
                if (edits.isEmpty()) null else AcdbContainerRebuilder.rebuildAudioReachRowScoped(db, edits)
            }
            is ParsedAcdbContainer.LegacyQcmsnddb -> {
                val db = container.db
                val edits = ArrayList<AcdbRowScopedEdit>()
                val patchedByPool = LinkedHashMap<Int, ByteArray>()
                for (op in activeOps) {
                    val targetPoolHex = parsePoolHexFromKey(op.key) ?: continue
                    for (rec in db.parameters) {
                        if ("0x${rec.dataPoolOffset.toString(16)}".equals(targetPoolHex, ignoreCase = true)) {
                            val current = patchedByPool[rec.dataPoolOffset] ?: db.readPayload(rec)
                            val updated = applySingleOp(current, op) ?: continue
                            patchedByPool[rec.dataPoolOffset] = updated
                            edits += AcdbRowScopedEdit.fromLegacy(rec, updated)
                        }
                    }
                }
                if (edits.isEmpty()) null else AcdbContainerRebuilder.rebuildLegacyRowScoped(db, edits)
            }
        }
    }

    private fun parsePoolHexFromKey(key: String): String? {
        val parts = key.split(':')
        if (parts.size < 4) return null
        return parts[1].takeIf { it.startsWith("0x", ignoreCase = true) }
    }

    private fun applySingleOp(payload: ByteArray, op: AmpBinaryOperation): ByteArray? {
        return when (op.kind) {
            AmpBinaryOpKind.SET_COEFF_BLOCK -> {
                val slotIdx = op.key.substringAfter(":slot:", "").toIntOrNull() ?: return null
                val kv = (op.bytesHex ?: return null)
                    .split(';')
                    .mapNotNull { seg ->
                        val eq = seg.indexOf('=')
                        if (eq > 0) seg.substring(0, eq) to seg.substring(eq + 1) else null
                    }
                    .toMap()
                val filterType = kv["type"]?.let { runCatching { AmpFilterType.valueOf(it) }.getOrNull() } ?: return null
                val freqHz = kv["freq"]?.toDoubleOrNull() ?: return null
                val q = kv["q"]?.toDoubleOrNull() ?: 0.707
                val gainDb = kv["gain"]?.toDoubleOrNull() ?: 0.0
                val pbDb = kv["pb"]?.toDoubleOrNull() ?: 0.0
                val bypassed = kv["bypass"] == "1"
                TfaSpeakerBoostCodec.patchBqfbSlot(
                    stockPayload = payload,
                    slotIndex = slotIdx,
                    filterType = filterType,
                    frequencyHz = freqHz,
                    q = q,
                    gainDb = gainDb,
                    passbandGainDb = pbDb,
                    bypassed = bypassed,
                )
            }
            AmpBinaryOpKind.SET_DSP_PARAM -> {
                val wordIdx = op.key.substringAfter(":word:", "").toIntOrNull() ?: return null
                val value = op.intValue?.toInt() ?: return null
                TfaSpeakerBoostCodec.patchSbAlgoWord(payload, wordIdx, value)
            }
            else -> null
        }
    }
}
