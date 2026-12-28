package com.nlsound.core.audio.acdb.awinic

import com.nlsound.core.audio.acdb.AcdbContainerParser
import com.nlsound.core.audio.acdb.AcdbContainerRebuilder
import com.nlsound.core.audio.acdb.AcdbExternalDictionary
import com.nlsound.core.audio.acdb.AcdbKeyCatalog
import com.nlsound.core.audio.acdb.AcdbKeyVal
import com.nlsound.core.audio.acdb.AcdbParseResult
import com.nlsound.core.audio.acdb.AcdbRebuildResult
import com.nlsound.core.audio.acdb.AcdbRowScopedEdit
import com.nlsound.core.audio.acdb.ParsedAcdbContainer
import com.nlsound.core.smartpa.codec.awinic.AwinicSktunePostEffectCodec
import com.nlsound.core.smartpa.codec.awinic.AwinicSktuneV6Codec
import com.nlsound.core.smartpa.model.AmpDspEqBank
import com.nlsound.core.smartpa.model.AmpDspModuleToggle
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpPostEffectProfile
import com.nlsound.core.smartpa.model.AmpRawInspectorNode
import com.nlsound.core.smartpa.model.AmpSpeakerProtSummary
import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation

/**
 * Zero-hardcode bridge between Qualcomm AudioReach ACDB databases and Awinic
 * SKTune v6/v7 float32 DSP payloads (ACF v2 envelope + `0xB0` signed-byte sum
 * + `0x78` CRC-8/MAXIM).
 */
object AcdbAwinicSktuneBridge {

    fun enrichWorkspaceWithAcdbAwinicSktune(
        workspace: AmpWorkspaceSnapshot,
        acdbFiles: Map<String, ByteArray>,
        audioReachDictionary: AcdbExternalDictionary = AcdbExternalDictionary(),
    ): AmpWorkspaceSnapshot {
        if (acdbFiles.isEmpty()) return workspace

        val eqBanks = ArrayList<AmpDspEqBank>()
        val protBlocks = ArrayList<AmpSpeakerProtSummary>()
        val moduleToggles = ArrayList<AmpDspModuleToggle>()
        val postEffectProfiles = ArrayList<AmpPostEffectProfile>()
        val inspectorChildren = ArrayList<AmpRawInspectorNode>()
        val seenPoolKeys = HashSet<String>()
        var defaultSeq = 0

        for ((path, bytes) in acdbFiles) {
            val parseRes = AcdbContainerParser.parse(bytes, path)
            if (parseRes !is AcdbParseResult.Success) continue
            val container = parseRes.container as? ParsedAcdbContainer.AudioReach ?: continue
            val db = container.db

            // Pass 1: discover primary SKTune instances (those with speaker protection)
            val primaryInstances = LinkedHashSet<Pair<UInt, UInt>>()
            val sktuneEnvelopeInstances = LinkedHashSet<Pair<UInt, UInt>>()
            for (rec in db.parameters) {
                val payload = db.readPayload(rec)
                if (!AwinicSktuneV6Codec.isValidSktuneV6Envelope(payload)) continue
                val keyPair = rec.subgraphId to rec.instanceId
                sktuneEnvelopeInstances += keyPair
                val parsed = AwinicSktuneV6Codec.detectAndParse(
                    bytes = payload,
                    sourcePath = path,
                    poolKey = "0x${rec.poolOffset.toString(16)}",
                )
                if (parsed?.speakerProt != null) {
                    primaryInstances += keyPair
                }
            }
            val primarySubgraphs = primaryInstances.map { it.first }.toSet()
            val secondaryInstances = sktuneEnvelopeInstances.filter {
                it.first in primarySubgraphs && it !in primaryInstances
            }

            // Pass 2: collect EQ banks & speaker protection from primary instances (or all if none have prot)
            for (rec in db.parameters) {
                val keyPair = rec.subgraphId to rec.instanceId
                if (primaryInstances.isNotEmpty() && keyPair !in primaryInstances) continue
                val poolKey = "0x${rec.poolOffset.toString(16)}"
                if (!seenPoolKeys.add("$path:$poolKey")) continue
                val payload = db.readPayload(rec)
                val (rawScenario, isService) = resolveScenarioTag(rec.keyVector, audioReachDictionary)
                val scenarioTag = if (rawScenario == "default") {
                    defaultSeq++
                    if (defaultSeq == 1) "media" else "scenario_$defaultSeq"
                } else {
                    rawScenario
                }
                val parsed = AwinicSktuneV6Codec.detectAndParse(
                    bytes = payload,
                    sourcePath = path,
                    poolKey = poolKey,
                    scenarioTag = scenarioTag,
                    isServiceOrTest = isService,
                ) ?: continue

                parsed.eqBank?.let { eqBanks += it }
                parsed.speakerProt?.let { protBlocks += it }
                val ch0 = parsed.speakerProt?.channels?.firstOrNull()
                inspectorChildren += AmpRawInspectorNode(
                    id = "insp_aw_skt_v6:$path:$poolKey",
                    label = "SKTune v6/v7 ($poolKey · $scenarioTag)",
                    subtitle = "MID 0x${rec.moduleId.toString(16)} · PID 0x${rec.paramId.toString(16)} · " +
                        "EQ=${parsed.eqBank?.bands?.size ?: 0} · " +
                        "Xmax=${ch0?.xmaxMm?.let { "%.3fmm".format(it) } ?: "-"} · " +
                        "Tmax=${ch0?.tmaxC ?: "-"}°C · " +
                        "SUM=${if (parsed.checksumOk) "OK" else "BAD"} CRC8=${if (parsed.crc8Ok) "OK" else "BAD"}",
                    kind = "SKTUNE_V6",
                )
            }

            // Pass 3: discover binary 4-byte enable flag on secondary post-effect SKTune instances
            for ((sgId, iid) in secondaryInstances) {
                val byPid = db.parameters
                    .filter { it.subgraphId == sgId && it.instanceId == iid }
                    .groupBy { it.paramId }
                val enableEntry = byPid.entries.firstOrNull { (_, recs) ->
                    recs.isNotEmpty() && recs.all { rec ->
                        rec.payloadSize == 4 && readS32Le(db.readPayload(rec)) in 0..1
                    }
                } ?: continue
                val (pid, recs) = enableEntry
                val totalScenarioCount = recs.size
                val activeScenarioCount = recs.count { readS32Le(db.readPayload(it)) != 0 }
                val stockEnabled = activeScenarioCount > 0
                val sgHex = "0x${sgId.toString(16)}"
                val iidHex = "0x${iid.toString(16)}"
                val midHex = "0x${recs.first().moduleId.toString(16)}"
                val pidHex = "0x${pid.toString(16)}"
                val toggleId = "mod_en:$path:$sgHex:$iidHex:$pidHex"
                moduleToggles += AmpDspModuleToggle(
                    id = toggleId,
                    sourcePath = path,
                    subgraphHex = sgHex,
                    instanceHex = iidHex,
                    moduleHex = midHex,
                    paramHex = pidHex,
                    labelKey = "post_effect",
                    enabled = stockEnabled,
                    stockEnabled = stockEnabled,
                    activeScenarioCount = activeScenarioCount,
                    totalScenarioCount = totalScenarioCount,
                )
                inspectorChildren += AmpRawInspectorNode(
                    id = "insp_aw_mod_en:$path:$sgHex:$iidHex:$pidHex",
                    label = "DSP Post-Effect ($midHex)",
                    subtitle = "SG $sgHex · IID $iidHex · PID $pidHex · active=$activeScenarioCount/$totalScenarioCount",
                    kind = "DSP_MODULE_TOGGLE",
                )

                val seenPePools = HashSet<Int>()
                var peDefaultSeq = 0
                for (rec in db.parameters) {
                    if (rec.subgraphId != sgId || rec.instanceId != iid) continue
                    if (!seenPePools.add(rec.poolOffset)) continue
                    val payload = db.readPayload(rec)
                    if (!AwinicSktuneV6Codec.isValidSktuneV6Envelope(payload)) continue
                    val pePoolKey = "0x${rec.poolOffset.toString(16)}"
                    val (rawScenario, isService) = resolveScenarioTag(rec.keyVector, audioReachDictionary)
                    val scenarioTag = if (rawScenario == "default") {
                        peDefaultSeq++
                        if (peDefaultSeq == 1) "media" else "scenario_$peDefaultSeq"
                    } else {
                        rawScenario
                    }
                    AwinicSktunePostEffectCodec.detectAndParse(
                        bytes = payload,
                        sourcePath = path,
                        poolKey = pePoolKey,
                        scenarioTag = scenarioTag,
                        isServiceOrTest = isService,
                        moduleToggleId = toggleId,
                    )?.let { peProfile ->
                        postEffectProfiles += peProfile
                    }
                }
            }
        }

        if (eqBanks.isEmpty() && protBlocks.isEmpty() && moduleToggles.isEmpty() &&
            postEffectProfiles.isEmpty() && inspectorChildren.isEmpty()
        ) {
            return workspace
        }

        val newFamily = if (workspace.family == AmpFamily.UNKNOWN) AmpFamily.AWINIC_AW88X else workspace.family
        val newInspector = workspace.inspectorTree + AmpRawInspectorNode(
            id = "acdb_awinic_sktune_v6",
            label = "ACDB Awinic SKTune (${inspectorChildren.size})",
            subtitle = "Discovered structurally (zero-hardcode)",
            kind = "GROUP",
            children = inspectorChildren,
        )
        return workspace.copy(
            family = newFamily,
            dspEqBanks = workspace.dspEqBanks + eqBanks,
            speakerProtBlocks = workspace.speakerProtBlocks + protBlocks,
            dspModuleToggles = workspace.dspModuleToggles + moduleToggles,
            postEffectProfiles = workspace.postEffectProfiles + postEffectProfiles,
            inspectorTree = newInspector,
        )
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
        val container = parseRes.container as? ParsedAcdbContainer.AudioReach ?: return null
        val db = container.db

        val editsBySlot = LinkedHashMap<Pair<Int, Int>, AcdbRowScopedEdit>()
        val patchedByPool = LinkedHashMap<Int, ByteArray>()
        for (op in activeOps) {
            if (op.kind == AmpBinaryOpKind.SET_DSP_PARAM && op.key.startsWith("mod_en:")) {
                val parts = op.key.split(':')
                if (parts.size != 4) continue
                val sgId = parts[1].removePrefix("0x").toUIntOrNull(16) ?: continue
                val iid = parts[2].removePrefix("0x").toUIntOrNull(16) ?: continue
                val pid = parts[3].removePrefix("0x").toUIntOrNull(16) ?: continue
                val targetVal = if ((op.intValue ?: 0L) != 0L) 1 else 0
                val newPayload = byteArrayOf((targetVal and 0xFF).toByte(), 0, 0, 0)
                for (rec in db.parameters) {
                    if (rec.subgraphId == sgId && rec.instanceId == iid && rec.paramId == pid && rec.payloadSize == 4) {
                        if (readS32Le(db.readPayload(rec)) != targetVal) {
                            editsBySlot[rec.rowSlotKey] = AcdbRowScopedEdit.fromAudioReach(rec, newPayload)
                        }
                    }
                }
                continue
            }
            if (op.key.startsWith("pe_u32:") || op.key.startsWith("pe_f32:") || op.key.startsWith("pe_bq:")) {
                val parts = op.key.split(':')
                val targetPoolHex = parts.getOrNull(1)?.takeIf { it.startsWith("0x", ignoreCase = true) } ?: continue
                for (rec in db.parameters) {
                    if ("0x${rec.poolOffset.toString(16)}".equals(targetPoolHex, ignoreCase = true)) {
                        val current = patchedByPool[rec.poolOffset] ?: db.readPayload(rec)
                        val updated = AwinicSktunePostEffectCodec.applyOperation(current, op) ?: continue
                        patchedByPool[rec.poolOffset] = updated
                        editsBySlot[rec.rowSlotKey] = AcdbRowScopedEdit.fromAudioReach(rec, updated)
                    }
                }
                continue
            }
            val targetPoolHex = parsePoolHexFromKey(op.key) ?: continue
            for (rec in db.parameters) {
                if ("0x${rec.poolOffset.toString(16)}".equals(targetPoolHex, ignoreCase = true)) {
                    val current = patchedByPool[rec.poolOffset] ?: db.readPayload(rec)
                    val updated = AwinicSktuneV6Codec.applyOperation(current, op) ?: continue
                    patchedByPool[rec.poolOffset] = updated
                    editsBySlot[rec.rowSlotKey] = AcdbRowScopedEdit.fromAudioReach(rec, updated)
                }
            }
        }
        return if (editsBySlot.isEmpty()) null else AcdbContainerRebuilder.rebuildAudioReachRowScoped(db, editsBySlot.values.toList())
    }

    private fun readS32Le(bytes: ByteArray): Int =
        if (bytes.size < 4) -1
        else (bytes[0].toInt() and 0xFF) or
            ((bytes[1].toInt() and 0xFF) shl 8) or
            ((bytes[2].toInt() and 0xFF) shl 16) or
            ((bytes[3].toInt() and 0xFF) shl 24)

    private fun parsePoolHexFromKey(key: String): String? {
        val parts = key.split(':')
        if (parts.size < 4) return null
        return parts[1].takeIf { it.startsWith("0x", ignoreCase = true) }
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
}
