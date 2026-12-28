package com.nlsound.core.smartpa.codec.awinic

import com.nlsound.core.smartpa.model.AmpBiquadBand
import com.nlsound.core.smartpa.model.AmpDspEqBank
import com.nlsound.core.smartpa.model.AmpFilterType
import com.nlsound.core.smartpa.model.AmpSpeakerProtChannel
import com.nlsound.core.smartpa.model.AmpSpeakerProtFlag
import com.nlsound.core.smartpa.model.AmpSpeakerProtSummary
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

data class SktuneEqStageRef(
    val stageIndex: Int,
    val channelOffsets: List<Int>,
    val maxSlots: Int,
    val tagged: Boolean,
    val qShift: Int,
    val masterEnableOffset: Int?,
    val activeGainQ20: List<Int>,
)

data class SktuneProtChannelRef(
    val channelIndex: Int,
    val baseRelOffset: Int,
    val marginQ20: Int,
    val xmaxRelOffset: Int,
    val xmaxMirrorRelOffset: Int,
    val xmaxKneeRelOffsets: List<Int>,
    val tmaxRelOffset: Int,
    val limiterThreshRelOffset: Int,
    val excursionEnableRelOffset: Int,
    val thermalEnableRelOffset: Int,
    val limiterEnableRelOffset: Int,
    val tmaxIsPlainInt: Boolean = false,
    val limiterThreshMirrorRelOffset: Int? = null,
    val limiterEnableMirrorRelOffset: Int? = null,
    val excurBqRelOffset: Int = 0x120,
    val excurBqQShift: Int = 0,
    val excurDecimRelOffset: Int = 0x104,
)

data class SktuneSectionParsed(
    val sectionIndex: Int,
    val profileKey: String,
    val sampleRateHz: Int,
    val eqStages: List<SktuneEqStageRef>,
    val eqBank: AmpDspEqBank?,
    val protChannels: List<SktuneProtChannelRef>,
    val speakerProt: AmpSpeakerProtSummary?,
)

object AwinicSktuneCodec {

    private const val DEFAULT_SAMPLE_RATE_HZ = 48_000
    private const val Q20_ONE = 1_048_576.0
    private const val Q20_SHIFT = 20
    private const val Q26_SHIFT = 26
    private const val DEFAULT_TAGGED_QSHIFT = 29

    private const val TAGGED_BIQUAD_BYTES = 24
    private const val UNTAGGED_BIQUAD_BYTES = 20
    private const val BANK_HEADER_BYTES = 12
    private const val TAGGED_12SLOT_BANK_STRIDE = 0x12C // 12 + 12 * 24 = 300 B
    private const val UNTAGGED_12SLOT_BANK_STRIDE = 0x0FC // 12 + 12 * 20 = 252 B

    private const val MIN_GAIN_Q20 = 52_428 // ~ -26 dB
    private const val MAX_GAIN_Q20 = 20_971_520 // ~ +26 dB

    private const val FILTER_HPF = 0
    private const val FILTER_LPF = 1
    private const val FILTER_PEAKING = 2
    private const val FILTER_HIGH_SHELF = 3
    private const val FILTER_LOW_SHELF = 4
    private const val FILTER_ALL_PASS = 5

    // Structural anchor for the hard-limiter inside an SKTune speaker-protection block
    private const val PROT_ANCHOR_REL = 0x028
    private const val PROT_ANCHOR_W0 = 100
    private const val PROT_ANCHOR_W1 = -1_038_090
    private const val PROT_ANCHOR_W2 = 2_621_440
    private const val PROT_ANCHOR_W3 = 104_857
    private const val PROT_MIN_BLOCK_SIZE = 0xD60

    private const val PROT_EXCUR_EN_REL = 0x010
    private const val PROT_MARGIN_REL = 0x014
    private const val PROT_SR_REL = 0x064
    private const val PROT_DECIM_REL = 0x104
    private const val PROT_XMAX_REL = 0x108
    private const val PROT_EXCUR_BQ_REL = 0x120
    private const val PROT_XMAX_MIRROR_REL = 0x1C0
    private const val PROT_THERMAL_EN_REL = 0x5BC
    private const val PROT_TMAX_REL = 0x5CC
    private val PROT_XMAX_KNEE_RELS = listOf(0x9D0, 0x9D4, 0x9D8)
    private const val PROT_LIMITER_EN_REL = 0xD24
    private const val PROT_LIMITER_THRESH_REL = 0xD38
    private const val PROT_LIMITER_RATIO_REL = 0xD3C
    private const val PROT_LIMITER_SLOPE_REL = 0xD40

    private val BQFB_KEY_REGEX = Regex("^bqfb:(\\d+):slot:(\\d+)$")
    private val WORD_KEY_REGEX = Regex("^(sb|ls):(\\d+):word:(\\d+)$")
    private val SERVICE_PROFILE_KEYS = setOf("mmi", "bypass", "calib", "calibration", "de_active")

    fun parseRawFile(bytes: ByteArray, sourcePath: String): SktuneSectionParsed? {
        if (bytes.size < 4096) return null
        if (readU32Le(bytes, 0) == AwinicAcfCodec.ACF_MAGIC) return null
        return parseSection(
            bytes = bytes,
            secOffset = 0,
            secSize = bytes.size,
            secIndex = 0,
            profileKey = "SKTune v1",
            sourcePath = sourcePath,
        )
    }

    fun applyRawFileOperations(
        stockBytes: ByteArray,
        sourcePath: String,
        ops: List<AmpBinaryOperation>,
    ): com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome {
        val activeOps = ops.filter { it.enabled && it.targetPath == sourcePath }
        if (activeOps.isEmpty()) {
            return com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome.Applied(stockBytes, modified = false, summaryDiff = "")
        }
        val parsed = parseRawFile(stockBytes, sourcePath)
            ?: return com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome.Failed("Not a valid raw SKTune v1 file")
        val patched = stockBytes.copyOf()
        var applied = 0
        for (op in activeOps) {
            if (applyOperation(patched, 0, patched.size, parsed, op)) {
                applied++
            }
        }
        if (applied == 0) {
            return com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome.Applied(stockBytes, modified = false, summaryDiff = "")
        }
        if (parseRawFile(patched, sourcePath) == null) {
            return com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome.Failed("Patched SKTune v1 failed structural verification")
        }
        return com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome.Applied(
            patchedBytes = patched,
            modified = true,
            summaryDiff = "SKTune v1 ($sourcePath): $applied op(s) applied",
        )
    }

    fun parseSection(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
        secIndex: Int,
        profileKey: String,
        sourcePath: String,
    ): SktuneSectionParsed? {
        if (secOffset < 0 || secSize < 256 || secOffset + secSize > bytes.size) return null

        val protChannels = discoverProtChannels(bytes, secOffset, secSize)
            .ifEmpty { discoverProtChannelsV1(bytes, secOffset, secSize) }
        val sampleRateHz = protChannels.firstOrNull()?.let { ch ->
            val srOff = if (ch.tmaxIsPlainInt) 0x0EC else PROT_SR_REL
            readS32Le(bytes, secOffset + ch.baseRelOffset + srOff)
                .takeIf { it in 8_000..192_000 }
        } ?: (if (secSize > 0x110) readS32Le(bytes, secOffset + 0x10C).takeIf { it in 8_000..192_000 } else null)
            ?: DEFAULT_SAMPLE_RATE_HZ

        val eqStages = discoverEqStages(bytes, secOffset, secSize)
        val scenarioTag = normalizeScenarioTag(profileKey)
        val isService = profileKey.lowercase() in SERVICE_PROFILE_KEYS
        val groupKey = "aw_skt_$secIndex"
        val sourceId = "awinic:$sourcePath:$secIndex"

        val eqBank = if (eqStages.isNotEmpty()) {
            buildEqBank(
                bytes = bytes,
                secOffset = secOffset,
                secSize = secSize,
                sourceId = sourceId,
                sourcePath = sourcePath,
                profileKey = profileKey,
                scenarioTag = scenarioTag,
                profileGroupKey = groupKey,
                isServiceOrTest = isService,
                sampleRateHz = sampleRateHz,
                stages = eqStages,
            )
        } else {
            null
        }

        val speakerProt = if (protChannels.isNotEmpty()) {
            buildSpeakerProtSummary(
                bytes = bytes,
                secOffset = secOffset,
                secSize = secSize,
                secIndex = secIndex,
                sourceId = sourceId,
                sourcePath = sourcePath,
                profileKey = profileKey,
                scenarioTag = scenarioTag,
                profileGroupKey = groupKey,
                isServiceOrTest = isService,
                sampleRateHz = sampleRateHz,
                channels = protChannels,
            )
        } else {
            null
        }

        if (eqBank == null && speakerProt == null) return null
        return SktuneSectionParsed(
            sectionIndex = secIndex,
            profileKey = profileKey,
            sampleRateHz = sampleRateHz,
            eqStages = eqStages,
            eqBank = eqBank,
            protChannels = protChannels,
            speakerProt = speakerProt,
        )
    }

    fun applyOperation(
        patched: ByteArray,
        secOffset: Int,
        secSize: Int,
        parsed: SktuneSectionParsed,
        op: AmpBinaryOperation,
    ): Boolean {
        if (!op.enabled) return false
        return when (op.kind) {
            AmpBinaryOpKind.SET_COEFF_BLOCK -> applyCoeffBlock(patched, secOffset, secSize, parsed, op)
            AmpBinaryOpKind.SET_DSP_PARAM -> applyDspParam(patched, secOffset, secSize, parsed, op)
            else -> false
        }
    }

    private fun applyCoeffBlock(
        patched: ByteArray,
        secOffset: Int,
        secSize: Int,
        parsed: SktuneSectionParsed,
        op: AmpBinaryOperation,
    ): Boolean {
        val m = BQFB_KEY_REGEX.matchEntire(op.key.trim()) ?: return false
        val secIdx = m.groupValues[1].toIntOrNull() ?: return false
        if (secIdx != parsed.sectionIndex) return false
        val slotIndex = m.groupValues[2].toIntOrNull() ?: return false
        val spec = op.bytesHex ?: return false
        val eqBank = parsed.eqBank ?: return false

        val split = eqBank.channelSplitIndex
        if (split <= 0) return false
        val ch = slotIndex / split
        val localInChannel = slotIndex % split
        if (ch !in 0 until eqBank.channelCount) return false

        var cursor = 0
        var targetStage: SktuneEqStageRef? = null
        var localSlot = -1
        for (stage in parsed.eqStages) {
            if (localInChannel in cursor until cursor + stage.maxSlots) {
                targetStage = stage
                localSlot = localInChannel - cursor
                break
            }
            cursor += stage.maxSlots
        }
        val stage = targetStage ?: return false
        if (ch >= stage.channelOffsets.size) return false

        val kv = spec.split(';').mapNotNull { seg ->
            val eq = seg.indexOf('=')
            if (eq > 0) seg.substring(0, eq) to seg.substring(eq + 1) else null
        }.toMap()

        val filterType = kv["type"]?.let { runCatching { AmpFilterType.valueOf(it) }.getOrNull() }
            ?: AmpFilterType.PEAKING
        val freqHz = (kv["freq"]?.toDoubleOrNull() ?: 1000.0).coerceIn(10.0, parsed.sampleRateHz * 0.49)
        val q = (kv["q"]?.toDoubleOrNull() ?: 1.0).coerceIn(0.1, 20.0)
        val gainDb = (kv["gain"]?.toDoubleOrNull() ?: 0.0).coerceIn(-24.0, 24.0)
        val bypass = kv["bypass"] == "1" || filterType == AmpFilterType.BYPASS

        val bankRel = stage.channelOffsets[ch]
        val stride = if (stage.tagged) TAGGED_BIQUAD_BYTES else UNTAGGED_BIQUAD_BYTES
        val slotRel = bankRel + BANK_HEADER_BYTES + localSlot * stride
        if (slotRel + stride > secSize) return false

        val slotAbs = secOffset + slotRel
        if (bypass) {
            writeIdentityBiquad(patched, slotAbs, stage.tagged, stage.qShift)
        } else {
            val encoded = encodeBiquad(
                filterType = filterType,
                frequencyHz = freqHz,
                q = q,
                gainDb = gainDb,
                sampleRateHz = parsed.sampleRateHz,
                qShift = stage.qShift,
            ) ?: return false
            if (stage.tagged) {
                val tag = (stage.qShift shl 16) or 0x0C00 or filterCodeFor(filterType)
                writeS32Le(patched, slotAbs, tag)
                for (k in 0 until 5) {
                    writeS32Le(patched, slotAbs + 4 + k * 4, encoded[k])
                }
            } else {
                for (k in 0 until 5) {
                    writeS32Le(patched, slotAbs + k * 4, encoded[k])
                }
            }
        }

        // Compact count & enable flags cleanly while keeping skipped slots identity-bypassed
        var highestActive = -1
        for (k in 0 until stage.maxSlots) {
            val sAbs = secOffset + bankRel + BANK_HEADER_BYTES + k * stride
            if (!isSlotZero(patched, sAbs, stride) && !isSlotIdentity(patched, sAbs, stage.tagged, stage.qShift)) {
                highestActive = k
            }
        }
        val newCount = if (highestActive < 0) 0 else highestActive + 1
        for (k in 0 until newCount) {
            val sAbs = secOffset + bankRel + BANK_HEADER_BYTES + k * stride
            if (isSlotZero(patched, sAbs, stride)) {
                writeIdentityBiquad(patched, sAbs, stage.tagged, stage.qShift)
            }
        }
        for (k in newCount until stage.maxSlots) {
            val sAbs = secOffset + bankRel + BANK_HEADER_BYTES + k * stride
            for (b in 0 until stride) patched[sAbs + b] = 0
        }

        val bankAbs = secOffset + bankRel
        writeS32Le(patched, bankAbs + 4, newCount)
        writeS32Le(patched, bankAbs, if (newCount > 0) 1 else 0)

        stage.masterEnableOffset?.let { masterRel ->
            val anyEnabled = stage.channelOffsets.any { chOff ->
                readS32Le(patched, secOffset + chOff) != 0
            }
            writeS32Le(patched, secOffset + masterRel, if (anyEnabled) 1 else 0)
        }
        return true
    }

    private fun applyDspParam(
        patched: ByteArray,
        secOffset: Int,
        secSize: Int,
        parsed: SktuneSectionParsed,
        op: AmpBinaryOperation,
    ): Boolean {
        val value = op.intValue ?: return false
        val m = WORD_KEY_REGEX.matchEntire(op.key.trim()) ?: return false
        val prefix = m.groupValues[1]
        val secIdx = m.groupValues[2].toIntOrNull() ?: return false
        if (secIdx != parsed.sectionIndex) return false
        val wordIdx = m.groupValues[3].toIntOrNull() ?: return false
        if (parsed.protChannels.isEmpty()) return false

        if (prefix == "ls") {
            val chRef = parsed.protChannels.firstOrNull { it.xmaxRelOffset / 4 == wordIdx } ?: return false
            if (chRef.xmaxMirrorRelOffset + 4 > secSize) return false
            val margin = chRef.marginQ20 / Q20_ONE
            val newXmaxMm = (value / Q20_ONE).coerceIn(0.10, 5.0)
            val oldDbQ20 = readS32Le(patched, secOffset + chRef.xmaxRelOffset)
            val newDbQ20 = (20.0 * log10(newXmaxMm / margin) * Q20_ONE).roundToInt()
            val delta = newDbQ20 - oldDbQ20
            if (delta == 0) return false
            writeS32Le(patched, secOffset + chRef.xmaxRelOffset, newDbQ20)
            writeS32Le(patched, secOffset + chRef.xmaxMirrorRelOffset, newDbQ20)
            for (kneeRel in chRef.xmaxKneeRelOffsets) {
                if (kneeRel + 4 <= secSize) {
                    val cur = readS32Le(patched, secOffset + kneeRel)
                    writeS32Le(patched, secOffset + kneeRel, cur + delta)
                }
            }
            return true
        }

        // prefix == "sb"
        val chTmax = parsed.protChannels.firstOrNull { it.tmaxRelOffset / 4 == wordIdx }
        if (chTmax != null) {
            val clamped = value.toInt().coerceIn(50, 180)
            val nextRaw = if (chTmax.tmaxIsPlainInt) clamped else (clamped shl 20)
            val cur = readS32Le(patched, secOffset + chTmax.tmaxRelOffset)
            if (nextRaw == cur) return false
            writeS32Le(patched, secOffset + chTmax.tmaxRelOffset, nextRaw)
            return true
        }

        val chLim = parsed.protChannels.firstOrNull { it.limiterThreshRelOffset / 4 == wordIdx }
        if (chLim != null) {
            val db = (value / 32_768.0).coerceIn(-30.0, 0.0)
            val nextRaw = (db * Q20_ONE).roundToInt()
            val cur = readS32Le(patched, secOffset + chLim.limiterThreshRelOffset)
            if (nextRaw == cur) return false
            writeS32Le(patched, secOffset + chLim.limiterThreshRelOffset, nextRaw)
            chLim.limiterThreshMirrorRelOffset?.let { mRel ->
                if (mRel + 4 <= secSize) writeS32Le(patched, secOffset + mRel, nextRaw)
            }
            return true
        }

        val p0 = parsed.protChannels.first()
        val flagVal = if (value != 0L) 1 else 0
        val relSelector: ((SktuneProtChannelRef) -> Pair<Int, Int?>)? = when (wordIdx) {
            p0.excursionEnableRelOffset / 4 -> { ch -> ch.excursionEnableRelOffset to null }
            p0.thermalEnableRelOffset / 4 -> { ch -> ch.thermalEnableRelOffset to null }
            p0.limiterEnableRelOffset / 4 -> { ch -> ch.limiterEnableRelOffset to ch.limiterEnableMirrorRelOffset }
            else -> null
        }
        if (relSelector != null) {
            var changed = false
            for (ch in parsed.protChannels) {
                val (rel, mirrorRel) = relSelector(ch)
                if (rel + 4 <= secSize) {
                    val cur = readS32Le(patched, secOffset + rel)
                    if (cur != flagVal) {
                        writeS32Le(patched, secOffset + rel, flagVal)
                        mirrorRel?.let { mRel ->
                            if (mRel + 4 <= secSize) writeS32Le(patched, secOffset + mRel, flagVal)
                        }
                        changed = true
                    }
                }
            }
            return changed
        }
        return false
    }

    private fun discoverEqStages(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
    ): List<SktuneEqStageRef> {
        val stages = mutableListOf<SktuneEqStageRef>()

        // 1. Discover tagged 12-slot stereo pairs (stride = 0x12C)
        val preEqPairs = discoverTagged12SlotPairs(bytes, secOffset, secSize)
        for ((offA, offB) in preEqPairs) {
            val cntA = readS32Le(bytes, secOffset + offA + 4)
            val cntB = readS32Le(bytes, secOffset + offB + 4)
            val types = mutableListOf<Int>()
            var qShift = DEFAULT_TAGGED_QSHIFT
            for ((off, cnt) in listOf(offA to cntA, offB to cntB)) {
                for (k in 0 until cnt) {
                    val tag = readU32Le(bytes, secOffset + off + BANK_HEADER_BYTES + k * TAGGED_BIQUAD_BYTES)
                    qShift = (tag ushr 16) and 0xFF
                    types += tag and 0xFF
                }
            }
            // Skip pure All-Pass (type 5) phase-alignment banks
            if (types.isEmpty() || types.all { it == FILTER_ALL_PASS }) continue
            val masterRel = (offA - 4).takeIf { it >= 0 && readS32Le(bytes, secOffset + it) in 0..1 }
            stages += SktuneEqStageRef(
                stageIndex = stages.size,
                channelOffsets = listOf(offA, offB),
                maxSlots = 12,
                tagged = true,
                qShift = qShift,
                masterEnableOffset = masterRel,
                activeGainQ20 = listOf(
                    readS32Le(bytes, secOffset + offA + 8),
                    readS32Le(bytes, secOffset + offB + 8),
                ),
            )
        }

        // 2. Discover tagged per-channel HPF/EQ banks with [masterEn][maxSlots][en][cnt][gainQ20]
        val chEqCandidates = discoverTaggedSizedBanks(bytes, secOffset, secSize, excludeRanges = stages)
        val groupedBySlots = chEqCandidates.groupBy { it.maxSlots }
        for ((maxSlots, cands) in groupedBySlots) {
            if (cands.size < 2) continue
            val a = cands[0]
            val b = cands[1]
            val hasNonAp = (listOf(a, b)).any { c ->
                (0 until c.count).any { k ->
                    val tag = readU32Le(bytes, secOffset + c.relOffset + BANK_HEADER_BYTES + k * TAGGED_BIQUAD_BYTES)
                    (tag and 0xFF) != FILTER_ALL_PASS
                }
            }
            if (!hasNonAp && stages.isNotEmpty()) continue
            stages += SktuneEqStageRef(
                stageIndex = stages.size,
                channelOffsets = listOf(a.relOffset, b.relOffset),
                maxSlots = maxSlots,
                tagged = true,
                qShift = a.qShift,
                masterEnableOffset = null,
                activeGainQ20 = listOf(
                    readS32Le(bytes, secOffset + a.relOffset + 8),
                    readS32Le(bytes, secOffset + b.relOffset + 8),
                ),
            )
        }

        if (stages.isNotEmpty()) return stages

        // 3. Fallback: SKTune v2 untagged Q26 12-slot stereo pairs (stride = 0xFC)
        val v2Pairs = discoverUntaggedPairs(bytes, secOffset, secSize, Q26_SHIFT)
        for ((offA, offB) in v2Pairs) {
            stages += SktuneEqStageRef(
                stageIndex = stages.size,
                channelOffsets = listOf(offA, offB),
                maxSlots = 12,
                tagged = false,
                qShift = Q26_SHIFT,
                masterEnableOffset = null,
                activeGainQ20 = listOf(
                    readS32Le(bytes, secOffset + offA + 8),
                    readS32Le(bytes, secOffset + offB + 8),
                ),
            )
        }
        if (stages.isNotEmpty()) return stages

        // 4. Fallback: SKTune v1 untagged Q20 12-slot stereo pairs (stride = 0xFC), skipping pure All-Pass banks
        val v1Pairs = discoverUntaggedPairs(bytes, secOffset, secSize, Q20_SHIFT)
        for ((offA, offB) in v1Pairs) {
            if (isPureAllPassUntaggedPair(bytes, secOffset, offA, offB, Q20_SHIFT)) continue
            stages += SktuneEqStageRef(
                stageIndex = stages.size,
                channelOffsets = listOf(offA, offB),
                maxSlots = 12,
                tagged = false,
                qShift = Q20_SHIFT,
                masterEnableOffset = null,
                activeGainQ20 = listOf(
                    readS32Le(bytes, secOffset + offA + 8),
                    readS32Le(bytes, secOffset + offB + 8),
                ),
            )
        }
        return stages
    }

    private fun discoverTagged12SlotPairs(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
    ): List<Pair<Int, Int>> {
        val pairs = mutableListOf<Pair<Int, Int>>()
        var rel = 0
        while (rel + TAGGED_12SLOT_BANK_STRIDE * 2 <= secSize) {
            val relB = rel + TAGGED_12SLOT_BANK_STRIDE
            val enA = readS32Le(bytes, secOffset + rel)
            val cntA = readS32Le(bytes, secOffset + rel + 4)
            val gainA = readS32Le(bytes, secOffset + rel + 8)
            val enB = readS32Le(bytes, secOffset + relB)
            val cntB = readS32Le(bytes, secOffset + relB + 4)
            val gainB = readS32Le(bytes, secOffset + relB + 8)
            if (enA in 0..1 && enB in 0..1 &&
                cntA in 0..12 && cntB in 0..12 &&
                (cntA > 0 || cntB > 0) &&
                gainA in MIN_GAIN_Q20..MAX_GAIN_Q20 &&
                gainB in MIN_GAIN_Q20..MAX_GAIN_Q20 &&
                hasValidTaggedBiquads(bytes, secOffset + rel + BANK_HEADER_BYTES, cntA) &&
                hasValidTaggedBiquads(bytes, secOffset + relB + BANK_HEADER_BYTES, cntB)
            ) {
                pairs += rel to relB
                rel += TAGGED_12SLOT_BANK_STRIDE * 2
                continue
            }
            rel += 4
        }
        return pairs
    }

    private data class SizedBankCandidate(
        val relOffset: Int,
        val maxSlots: Int,
        val count: Int,
        val qShift: Int,
    )

    private fun discoverTaggedSizedBanks(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
        excludeRanges: List<SktuneEqStageRef>,
    ): List<SizedBankCandidate> {
        val out = mutableListOf<SizedBankCandidate>()
        var rel = 8
        while (rel + BANK_HEADER_BYTES + TAGGED_BIQUAD_BYTES <= secSize) {
            val insideExisting = excludeRanges.any { st ->
                st.channelOffsets.any { chOff ->
                    rel in chOff until (chOff + BANK_HEADER_BYTES + st.maxSlots * TAGGED_BIQUAD_BYTES)
                }
            }
            if (insideExisting) {
                rel += 4
                continue
            }
            val masterEn = readS32Le(bytes, secOffset + rel - 8)
            val maxSlots = readS32Le(bytes, secOffset + rel - 4)
            val en = readS32Le(bytes, secOffset + rel)
            val cnt = readS32Le(bytes, secOffset + rel + 4)
            val gain = readS32Le(bytes, secOffset + rel + 8)
            if (masterEn in 0..1 &&
                maxSlots in 4..16 &&
                en in 0..1 &&
                cnt in 1..maxSlots &&
                gain in MIN_GAIN_Q20..MAX_GAIN_Q20 &&
                rel + BANK_HEADER_BYTES + maxSlots * TAGGED_BIQUAD_BYTES <= secSize &&
                hasValidTaggedBiquads(bytes, secOffset + rel + BANK_HEADER_BYTES, cnt)
            ) {
                val firstTag = readU32Le(bytes, secOffset + rel + BANK_HEADER_BYTES)
                val qShift = (firstTag ushr 16) and 0xFF
                out += SizedBankCandidate(rel, maxSlots, cnt, qShift)
                rel += BANK_HEADER_BYTES + maxSlots * TAGGED_BIQUAD_BYTES
                continue
            }
            rel += 4
        }
        return out
    }

    private fun discoverUntaggedPairs(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
        qShift: Int,
    ): List<Pair<Int, Int>> {
        val pairs = mutableListOf<Pair<Int, Int>>()
        val scale = (1L shl qShift).toDouble()
        var rel = 0
        while (rel + UNTAGGED_12SLOT_BANK_STRIDE * 2 <= secSize) {
            val relB = rel + UNTAGGED_12SLOT_BANK_STRIDE
            val enA = readS32Le(bytes, secOffset + rel)
            val cntA = readS32Le(bytes, secOffset + rel + 4)
            val gainA = readS32Le(bytes, secOffset + rel + 8)
            val enB = readS32Le(bytes, secOffset + relB)
            val cntB = readS32Le(bytes, secOffset + relB + 4)
            val gainB = readS32Le(bytes, secOffset + relB + 8)
            if (enA in 0..1 && enB in 0..1 &&
                cntA in 1..12 && cntB in 1..12 &&
                gainA in MIN_GAIN_Q20..MAX_GAIN_Q20 &&
                gainB in MIN_GAIN_Q20..MAX_GAIN_Q20 &&
                hasValidUntaggedBiquads(bytes, secOffset + rel + BANK_HEADER_BYTES, cntA, scale) &&
                hasValidUntaggedBiquads(bytes, secOffset + relB + BANK_HEADER_BYTES, cntB, scale)
            ) {
                pairs += rel to relB
                rel += UNTAGGED_12SLOT_BANK_STRIDE * 2
                continue
            }
            rel += 4
        }
        return pairs
    }

    private fun hasValidUntaggedBiquads(bytes: ByteArray, offset: Int, count: Int, scale: Double): Boolean {
        for (k in 0 until count) {
            val o = offset + k * UNTAGGED_BIQUAD_BYTES
            if (o + UNTAGGED_BIQUAD_BYTES > bytes.size) return false
            val b0 = readS32Le(bytes, o) / scale
            val ma1 = readS32Le(bytes, o + 12) / scale
            val ma2 = readS32Le(bytes, o + 16) / scale
            if (!b0.isFinite() || b0 !in 0.1..4.0) return false
            if (!ma1.isFinite() || abs(ma1) >= 2.05) return false
            if (!ma2.isFinite() || abs(ma2) >= 1.05) return false
        }
        return true
    }

    private fun isPureAllPassUntaggedPair(
        bytes: ByteArray,
        secOffset: Int,
        offA: Int,
        offB: Int,
        qShift: Int,
    ): Boolean {
        val scale = (1L shl qShift).toDouble()
        for (off in listOf(offA, offB)) {
            val cnt = readS32Le(bytes, secOffset + off + 4).coerceIn(0, 12)
            for (k in 0 until cnt) {
                val o = secOffset + off + BANK_HEADER_BYTES + k * UNTAGGED_BIQUAD_BYTES
                val b0 = readS32Le(bytes, o) / scale
                val b1 = readS32Le(bytes, o + 4) / scale
                val b2 = readS32Le(bytes, o + 8) / scale
                val ma1 = readS32Le(bytes, o + 12) / scale
                val ma2 = readS32Le(bytes, o + 16) / scale
                // All-Pass: b0 ≈ -ma2, b1 ≈ -ma1, b2 ≈ 1.0
                val isAp = abs(b0 + ma2) < 0.02 && abs(b1 + ma1) < 0.02 && abs(b2 - 1.0) < 0.02
                if (!isAp) return false
            }
        }
        return true
    }

    private fun discoverProtChannelsV1(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
    ): List<SktuneProtChannelRef> {
        val out = mutableListOf<SktuneProtChannelRef>()
        val minSizeV1 = 0x4E0
        var rel = 0
        while (rel + minSizeV1 <= secSize) {
            val abs = secOffset + rel
            if (readS32Le(bytes, abs + 0x020) == PROT_ANCHOR_W0 &&
                readS32Le(bytes, abs + 0x028) == PROT_ANCHOR_W1 &&
                readS32Le(bytes, abs + 0x02C) == PROT_ANCHOR_W2 &&
                readS32Le(bytes, abs + 0x030) == PROT_ANCHOR_W3 &&
                readS32Le(bytes, abs + 0x0EC) in 8_000..192_000
            ) {
                val exEn = readS32Le(bytes, abs + 0x12C)
                val marginQ20 = readS32Le(bytes, abs + 0x130)
                val margin = marginQ20 / Q20_ONE
                val decim = readS32Le(bytes, abs + 0x16C)
                val xmaxRaw = readS32Le(bytes, abs + 0x170)
                val xmaxMirror = readS32Le(bytes, abs + 0x21C)
                val tmaxC = readS32Le(bytes, abs + 0x248)
                val thEn = readS32Le(bytes, abs + 0x278)
                val limEn = readS32Le(bytes, abs + 0x374)
                val limEnM = readS32Le(bytes, abs + 0x46C)
                val limRaw = readS32Le(bytes, abs + 0x378)
                val limRawM = readS32Le(bytes, abs + 0x470)
                val xmaxMm = if (margin in 0.2..2.0 && xmaxRaw == xmaxMirror) {
                    10.0.pow((xmaxRaw / Q20_ONE) / 20.0) * margin
                } else {
                    -1.0
                }
                if (exEn in 0..1 && thEn in 0..1 && limEn in 0..1 && limEnM in 0..1 &&
                    decim in 1..16 && xmaxMm in 0.1..5.0 && tmaxC in 50..180 &&
                    limRaw == limRawM && limRaw in (-30 * Q20_ONE.toInt())..0
                ) {
                    out += SktuneProtChannelRef(
                        channelIndex = out.size,
                        baseRelOffset = rel,
                        marginQ20 = marginQ20,
                        xmaxRelOffset = rel + 0x170,
                        xmaxMirrorRelOffset = rel + 0x21C,
                        xmaxKneeRelOffsets = emptyList(),
                        tmaxRelOffset = rel + 0x248,
                        limiterThreshRelOffset = rel + 0x378,
                        excursionEnableRelOffset = rel + 0x12C,
                        thermalEnableRelOffset = rel + 0x278,
                        limiterEnableRelOffset = rel + 0x374,
                        tmaxIsPlainInt = true,
                        limiterThreshMirrorRelOffset = rel + 0x470,
                        limiterEnableMirrorRelOffset = rel + 0x46C,
                        excurBqRelOffset = 0x1B4,
                        excurBqQShift = Q20_SHIFT,
                        excurDecimRelOffset = 0x16C,
                    )
                    rel += 0x520
                    continue
                }
            }
            rel += 4
        }
        return out
    }

    private fun buildEqBank(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
        sourceId: String,
        sourcePath: String,
        profileKey: String,
        scenarioTag: String,
        profileGroupKey: String,
        isServiceOrTest: Boolean,
        sampleRateHz: Int,
        stages: List<SktuneEqStageRef>,
    ): AmpDspEqBank? {
        val totalSlotsPerChannel = stages.sumOf { it.maxSlots }
        val channelCount = stages.maxOfOrNull { it.channelOffsets.size } ?: 1
        val bands = mutableListOf<AmpBiquadBand>()

        for (ch in 0 until channelCount) {
            var slotBase = 0
            for (stage in stages) {
                val bankRel = stage.channelOffsets.getOrNull(ch)
                if (bankRel != null && bankRel + BANK_HEADER_BYTES <= secSize) {
                    val count = readS32Le(bytes, secOffset + bankRel + 4).coerceIn(0, stage.maxSlots)
                    val stride = if (stage.tagged) TAGGED_BIQUAD_BYTES else UNTAGGED_BIQUAD_BYTES
                    for (k in 0 until count) {
                        val sAbs = secOffset + bankRel + BANK_HEADER_BYTES + k * stride
                        if (sAbs + stride > secOffset + secSize) break
                        val band = if (stage.tagged) {
                            decodeTaggedBiquad(
                                bytes = bytes,
                                absOff = sAbs,
                                slotIndex = ch * totalSlotsPerChannel + slotBase + k,
                                channelBank = ch,
                                sampleRateHz = sampleRateHz,
                            )
                        } else {
                            decodeUntaggedBiquad(
                                bytes = bytes,
                                absOff = sAbs,
                                slotIndex = ch * totalSlotsPerChannel + slotBase + k,
                                channelBank = ch,
                                sampleRateHz = sampleRateHz,
                                qShift = stage.qShift,
                            )
                        }
                        if (band != null) bands += band
                    }
                }
                slotBase += stage.maxSlots
            }
        }
        if (bands.isEmpty()) return null
        val displayLabel = profileKey.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
        return AmpDspEqBank(
            sourceId = sourceId,
            sourcePath = sourcePath,
            label = displayLabel,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            totalSlotsPerChannel = totalSlotsPerChannel,
            channelSplitIndex = totalSlotsPerChannel,
            bands = bands,
            profileGroupKey = profileGroupKey,
            isMono = channelCount == 1,
            scenarioTag = scenarioTag,
            isServiceOrTest = isServiceOrTest,
        )
    }

    private fun discoverProtChannels(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
    ): List<SktuneProtChannelRef> {
        val out = mutableListOf<SktuneProtChannelRef>()
        var rel = 0
        while (rel + PROT_MIN_BLOCK_SIZE <= secSize) {
            val abs = secOffset + rel
            if (readS32Le(bytes, abs + PROT_ANCHOR_REL) == PROT_ANCHOR_W0 &&
                readS32Le(bytes, abs + PROT_ANCHOR_REL + 4) == PROT_ANCHOR_W1 &&
                readS32Le(bytes, abs + PROT_ANCHOR_REL + 8) == PROT_ANCHOR_W2 &&
                readS32Le(bytes, abs + PROT_ANCHOR_REL + 12) == PROT_ANCHOR_W3 &&
                readS32Le(bytes, abs + PROT_SR_REL) in 8_000..192_000
            ) {
                val marginQ20 = readS32Le(bytes, abs + PROT_MARGIN_REL)
                val margin = marginQ20 / Q20_ONE
                val xmaxRaw = readS32Le(bytes, abs + PROT_XMAX_REL)
                val xmaxMirror = readS32Le(bytes, abs + PROT_XMAX_MIRROR_REL)
                val tmaxC = (readS32Le(bytes, abs + PROT_TMAX_REL) / Q20_ONE).roundToInt()
                val ratio = readS32Le(bytes, abs + PROT_LIMITER_RATIO_REL) / Q20_ONE
                val slope = readS32Le(bytes, abs + PROT_LIMITER_SLOPE_REL) / Q20_ONE
                val slopeExpected = if (ratio > 1.0) -(ratio - 1.0) / ratio else Double.NaN
                val xmaxMm = if (margin in 0.2..2.0 && xmaxRaw == xmaxMirror) {
                    10.0.pow((xmaxRaw / Q20_ONE) / 20.0) * margin
                } else {
                    -1.0
                }
                if (xmaxMm in 0.1..5.0 && tmaxC in 50..180 && ratio > 1.0 && abs(slope - slopeExpected) < 0.02) {
                    val knees = PROT_XMAX_KNEE_RELS.map { rel + it }
                    out += SktuneProtChannelRef(
                        channelIndex = out.size,
                        baseRelOffset = rel,
                        marginQ20 = marginQ20,
                        xmaxRelOffset = rel + PROT_XMAX_REL,
                        xmaxMirrorRelOffset = rel + PROT_XMAX_MIRROR_REL,
                        xmaxKneeRelOffsets = knees,
                        tmaxRelOffset = rel + PROT_TMAX_REL,
                        limiterThreshRelOffset = rel + PROT_LIMITER_THRESH_REL,
                        excursionEnableRelOffset = rel + PROT_EXCUR_EN_REL,
                        thermalEnableRelOffset = rel + PROT_THERMAL_EN_REL,
                        limiterEnableRelOffset = rel + PROT_LIMITER_EN_REL,
                    )
                    rel += PROT_MIN_BLOCK_SIZE
                    continue
                }
            }
            rel += 4
        }
        return out
    }

    private fun buildSpeakerProtSummary(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
        secIndex: Int,
        sourceId: String,
        sourcePath: String,
        profileKey: String,
        scenarioTag: String,
        profileGroupKey: String,
        isServiceOrTest: Boolean,
        sampleRateHz: Int,
        channels: List<SktuneProtChannelRef>,
    ): AmpSpeakerProtSummary {
        val chModels = channels.map { ch ->
            val baseAbs = secOffset + ch.baseRelOffset
            val margin = ch.marginQ20 / Q20_ONE
            val xmaxDb = readS32Le(bytes, secOffset + ch.xmaxRelOffset) / Q20_ONE
            val xmaxMm = 10.0.pow(xmaxDb / 20.0) * margin
            val tmaxC = if (ch.tmaxIsPlainInt) {
                readS32Le(bytes, secOffset + ch.tmaxRelOffset)
            } else {
                (readS32Le(bytes, secOffset + ch.tmaxRelOffset) / Q20_ONE).roundToInt()
            }
            val limDb = readS32Le(bytes, secOffset + ch.limiterThreshRelOffset) / Q20_ONE

            var f0Hz: Int? = null
            var qRes: Double? = null
            val bqAbs = baseAbs + ch.excurBqRelOffset
            if (ch.excurBqQShift > 0 && ch.baseRelOffset + ch.excurBqRelOffset + 8 <= secSize) {
                val scale = (1L shl ch.excurBqQShift).toDouble()
                val ma1 = readS32Le(bytes, bqAbs) / scale
                val ma2 = readS32Le(bytes, bqAbs + 4) / scale
                if (ma2 < 0.0) {
                    val r = sqrt(-ma2)
                    if (r in 0.1..0.9999) {
                        val cosW0 = (ma1 / (2.0 * r)).coerceIn(-1.0, 1.0)
                        val w0 = acos(cosW0)
                        val decim = readS32Le(bytes, baseAbs + ch.excurDecimRelOffset).takeIf { it in 1..16 } ?: 2
                        val fsEff = sampleRateHz.toDouble() / decim
                        val f = w0 * fsEff / (2.0 * PI)
                        val denom = -2.0 * ln(r)
                        if (f in 50.0..5_000.0 && denom > 1e-6) {
                            f0Hz = f.roundToInt()
                            qRes = w0 / denom
                        }
                    }
                }
            } else if (ch.baseRelOffset + PROT_EXCUR_BQ_REL + TAGGED_BIQUAD_BYTES <= secSize) {
                val tag = readU32Le(bytes, bqAbs)
                if (isValidBiquadTag(tag)) {
                    val qShift = (tag ushr 16) and 0xFF
                    val scale = (1L shl qShift).toDouble()
                    val ma1 = readS32Le(bytes, bqAbs + 16) / scale
                    val ma2 = readS32Le(bytes, bqAbs + 20) / scale
                    if (ma2 < 0.0) {
                        val r = sqrt(-ma2)
                        if (r in 0.1..0.9999) {
                            val cosW0 = (ma1 / (2.0 * r)).coerceIn(-1.0, 1.0)
                            val w0 = acos(cosW0)
                            val decim = readS32Le(bytes, baseAbs + PROT_DECIM_REL).takeIf { it in 1..8 } ?: 2
                            val fsEff = sampleRateHz.toDouble() / decim
                            val f = w0 * fsEff / (2.0 * PI)
                            val denom = -2.0 * ln(r)
                            if (f in 50.0..5_000.0 && denom > 1e-6) {
                                f0Hz = f.roundToInt()
                                qRes = w0 / denom
                            }
                        }
                    }
                }
            }

            AmpSpeakerProtChannel(
                channelIndex = ch.channelIndex,
                f0Hz = f0Hz,
                qResonance = qRes,
                xmaxMm = xmaxMm,
                xmaxWordIndex = ch.xmaxRelOffset / 4,
                tmaxC = tmaxC,
                tmaxWordIndex = ch.tmaxRelOffset / 4,
                exGainLimitDb = limDb,
                exGainLimitWordIndex = ch.limiterThreshRelOffset / 4,
            )
        }

        val p0 = channels.first()
        val exEn = readS32Le(bytes, secOffset + p0.excursionEnableRelOffset) != 0
        val thEn = readS32Le(bytes, secOffset + p0.thermalEnableRelOffset) != 0
        val lmEn = readS32Le(bytes, secOffset + p0.limiterEnableRelOffset) != 0
        val flags = listOf(
            AmpSpeakerProtFlag(
                id = "sb:$sourcePath:$secIndex:word:${p0.excursionEnableRelOffset / 4}",
                sourcePath = sourcePath,
                wordIndex = p0.excursionEnableRelOffset / 4,
                labelKey = "excursion_limiter",
                enabled = exEn,
                stockEnabled = exEn,
            ),
            AmpSpeakerProtFlag(
                id = "sb:$sourcePath:$secIndex:word:${p0.thermalEnableRelOffset / 4}",
                sourcePath = sourcePath,
                wordIndex = p0.thermalEnableRelOffset / 4,
                labelKey = "thermal_limiter",
                enabled = thEn,
                stockEnabled = thEn,
            ),
            AmpSpeakerProtFlag(
                id = "sb:$sourcePath:$secIndex:word:${p0.limiterEnableRelOffset / 4}",
                sourcePath = sourcePath,
                wordIndex = p0.limiterEnableRelOffset / 4,
                labelKey = "output_limiter",
                enabled = lmEn,
                stockEnabled = lmEn,
            ),
        )

        return AmpSpeakerProtSummary(
            sourceId = sourceId,
            sourcePath = sourcePath,
            algoVersionHex = "SKTune",
            isMono = chModels.size == 1,
            flags = flags,
            estimatedF0Hz = chModels.firstOrNull()?.f0Hz,
            estimatedTmaxC = chModels.firstOrNull()?.tmaxC,
            wordCount = secSize / 4,
            label = profileKey.replace('_', ' ').replaceFirstChar { it.uppercaseChar() },
            profileGroupKey = profileGroupKey,
            scenarioTag = scenarioTag,
            lsModelSourceId = sourceId,
            lsModelSourcePath = sourcePath,
            channels = chModels,
            isServiceOrTest = isServiceOrTest,
        )
    }

    private fun decodeTaggedBiquad(
        bytes: ByteArray,
        absOff: Int,
        slotIndex: Int,
        channelBank: Int,
        sampleRateHz: Int,
    ): AmpBiquadBand? {
        val tag = readU32Le(bytes, absOff)
        if (!isValidBiquadTag(tag)) return null
        val qShift = (tag ushr 16) and 0xFF
        val typeCode = tag and 0xFF
        val filterType = when (typeCode) {
            FILTER_HPF -> AmpFilterType.HPF
            FILTER_LPF -> AmpFilterType.LPF
            FILTER_PEAKING -> AmpFilterType.PEAKING
            FILTER_HIGH_SHELF -> AmpFilterType.HIGH_SHELF
            FILTER_LOW_SHELF -> AmpFilterType.LOW_SHELF
            else -> return null
        }
        val scale = (1L shl qShift).toDouble()
        val b0 = readS32Le(bytes, absOff + 4) / scale
        val b1 = readS32Le(bytes, absOff + 8) / scale
        val b2 = readS32Le(bytes, absOff + 12) / scale
        val ma1 = readS32Le(bytes, absOff + 16) / scale
        val ma2 = readS32Le(bytes, absOff + 20) / scale
        return buildBandFromCoeffs(
            slotIndex = slotIndex,
            channelBank = channelBank,
            filterType = filterType,
            b0 = b0,
            b1 = b1,
            b2 = b2,
            a1 = -ma1,
            a2 = -ma2,
            sampleRateHz = sampleRateHz,
        )
    }

    private fun decodeUntaggedBiquad(
        bytes: ByteArray,
        absOff: Int,
        slotIndex: Int,
        channelBank: Int,
        sampleRateHz: Int,
        qShift: Int,
    ): AmpBiquadBand? {
        val scale = (1L shl qShift).toDouble()
        val b0 = readS32Le(bytes, absOff) / scale
        val b1 = readS32Le(bytes, absOff + 4) / scale
        val b2 = readS32Le(bytes, absOff + 8) / scale
        val ma1 = readS32Le(bytes, absOff + 12) / scale
        val ma2 = readS32Le(bytes, absOff + 16) / scale
        val a1 = -ma1
        val a2 = -ma2
        if (!isBiboStable(a1, a2) || abs(b0) < 1e-6) return null
        val filterType = when {
            abs(b1 + 2.0 * b0) < 0.02 && abs(b2 - b0) < 0.02 -> AmpFilterType.HPF
            abs(b1 - 2.0 * b0) < 0.02 && abs(b2 - b0) < 0.02 -> AmpFilterType.LPF
            else -> AmpFilterType.PEAKING
        }
        return buildBandFromCoeffs(
            slotIndex = slotIndex,
            channelBank = channelBank,
            filterType = filterType,
            b0 = b0,
            b1 = b1,
            b2 = b2,
            a1 = a1,
            a2 = a2,
            sampleRateHz = sampleRateHz,
        )
    }

    private fun buildBandFromCoeffs(
        slotIndex: Int,
        channelBank: Int,
        filterType: AmpFilterType,
        b0: Double,
        b1: Double,
        b2: Double,
        a1: Double,
        a2: Double,
        sampleRateHz: Int,
    ): AmpBiquadBand {
        val bypassed = abs(b0 - 1.0) < 1e-4 &&
            abs(b1) < 1e-4 && abs(b2) < 1e-4 &&
            abs(a1) < 1e-4 && abs(a2) < 1e-4
        if (bypassed) {
            return AmpBiquadBand(
                slotIndex = slotIndex,
                channelBank = channelBank,
                filterType = filterType,
                bypassed = true,
                frequencyHz = 1000.0,
                q = 0.707,
                gainDb = 0.0,
                passbandGainDb = 0.0,
                b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0,
            )
        }

        val fs = sampleRateHz.toDouble()
        var freqHz = 1000.0
        var q = 0.707
        var gainDb = 0.0

        when (filterType) {
            AmpFilterType.PEAKING -> {
                val cw = (-a1 / (1.0 + a2)).coerceIn(-1.0, 1.0)
                val w0 = acos(cw)
                freqHz = (w0 * fs / (2.0 * PI)).coerceIn(10.0, fs * 0.49)
                val aSq = ((b0 - b2) / (1.0 - a2).coerceAtLeast(1e-9)).coerceAtLeast(1e-6)
                gainDb = 20.0 * log10(aSq)
                val a = sqrt(aSq)
                val alpha = (a * (1.0 - a2) / (1.0 + a2).coerceAtLeast(1e-9)).coerceAtLeast(1e-6)
                q = (sin(w0) / (2.0 * alpha)).coerceIn(0.1, 20.0)
            }
            AmpFilterType.HPF, AmpFilterType.LPF -> {
                val cw = (-a1 / (1.0 + a2)).coerceIn(-1.0, 1.0)
                val w0 = acos(cw)
                freqHz = (w0 * fs / (2.0 * PI)).coerceIn(10.0, fs * 0.49)
                val alpha = ((1.0 - a2) / (1.0 + a2).coerceAtLeast(1e-9)).coerceAtLeast(1e-6)
                q = (sin(w0) / (2.0 * alpha)).coerceIn(0.1, 20.0)
            }
            AmpFilterType.LOW_SHELF, AmpFilterType.HIGH_SHELF -> {
                val dcMag = abs((b0 + b1 + b2) / (1.0 + a1 + a2).coerceAtLeast(1e-9))
                val nyqMag = abs((b0 - b1 + b2) / (1.0 - a1 + a2).coerceAtLeast(1e-9))
                gainDb = if (filterType == AmpFilterType.LOW_SHELF) {
                    20.0 * log10(dcMag.coerceAtLeast(1e-6))
                } else {
                    20.0 * log10(nyqMag.coerceAtLeast(1e-6))
                }
                if (a2 > 0.0) {
                    val r = sqrt(a2)
                    val w0 = acos((-a1 / (2.0 * r)).coerceIn(-1.0, 1.0))
                    freqHz = (w0 * fs / (2.0 * PI)).coerceIn(10.0, fs * 0.49)
                }
            }
            AmpFilterType.BYPASS -> Unit
        }

        return AmpBiquadBand(
            slotIndex = slotIndex,
            channelBank = channelBank,
            filterType = filterType,
            bypassed = false,
            frequencyHz = freqHz,
            q = q,
            gainDb = gainDb,
            passbandGainDb = 0.0,
            b0 = b0,
            b1 = b1,
            b2 = b2,
            a1 = a1,
            a2 = a2,
        )
    }

    /**
     * Encodes RBJ biquad coefficients as signed Q(qShift) in SKTune layout:
     * `[b0, b1, b2, -a1, -a2]`.
     */
    fun encodeBiquad(
        filterType: AmpFilterType,
        frequencyHz: Double,
        q: Double,
        gainDb: Double,
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
        qShift: Int = DEFAULT_TAGGED_QSHIFT,
    ): IntArray? {
        val scale = (1L shl qShift).toDouble()
        if (filterType == AmpFilterType.BYPASS) {
            return intArrayOf((1L shl qShift).toInt(), 0, 0, 0, 0)
        }
        val fs = sampleRateHz.toDouble()
        val fc = frequencyHz.coerceIn(10.0, fs * 0.49)
        val qVal = q.coerceIn(0.1, 20.0)
        val w0 = 2.0 * PI * fc / fs
        val cw = cos(w0)
        val sw = sin(w0)
        val alpha = sw / (2.0 * qVal)
        val a = 10.0.pow(gainDb.coerceIn(-24.0, 24.0) / 40.0)

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double
        when (filterType) {
            AmpFilterType.HPF -> {
                b0 = (1.0 + cw) / 2.0
                b1 = -(1.0 + cw)
                b2 = (1.0 + cw) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cw
                a2 = 1.0 - alpha
            }
            AmpFilterType.LPF -> {
                b0 = (1.0 - cw) / 2.0
                b1 = 1.0 - cw
                b2 = (1.0 - cw) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cw
                a2 = 1.0 - alpha
            }
            AmpFilterType.PEAKING -> {
                b0 = 1.0 + alpha * a
                b1 = -2.0 * cw
                b2 = 1.0 - alpha * a
                a0 = 1.0 + alpha / a
                a1 = -2.0 * cw
                a2 = 1.0 - alpha / a
            }
            AmpFilterType.LOW_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                b0 = a * ((a + 1.0) - (a - 1.0) * cw + twoSqrtAAlpha)
                b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cw)
                b2 = a * ((a + 1.0) - (a - 1.0) * cw - twoSqrtAAlpha)
                a0 = (a + 1.0) + (a - 1.0) * cw + twoSqrtAAlpha
                a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cw)
                a2 = (a + 1.0) + (a - 1.0) * cw - twoSqrtAAlpha
            }
            AmpFilterType.HIGH_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                b0 = a * ((a + 1.0) + (a - 1.0) * cw + twoSqrtAAlpha)
                b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cw)
                b2 = a * ((a + 1.0) + (a - 1.0) * cw - twoSqrtAAlpha)
                a0 = (a + 1.0) - (a - 1.0) * cw + twoSqrtAAlpha
                a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cw)
                a2 = (a + 1.0) - (a - 1.0) * cw - twoSqrtAAlpha
            }
            AmpFilterType.BYPASS -> return intArrayOf((1L shl qShift).toInt(), 0, 0, 0, 0)
        }

        val nb0 = b0 / a0
        val nb1 = b1 / a0
        val nb2 = b2 / a0
        val ma1 = -a1 / a0
        val ma2 = -a2 / a0
        return intArrayOf(
            toQInt(nb0, scale),
            toQInt(nb1, scale),
            toQInt(nb2, scale),
            toQInt(ma1, scale),
            toQInt(ma2, scale),
        )
    }

    private fun toQInt(value: Double, scale: Double): Int =
        (value * scale).roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

    private fun filterCodeFor(type: AmpFilterType): Int = when (type) {
        AmpFilterType.HPF -> FILTER_HPF
        AmpFilterType.LPF -> FILTER_LPF
        AmpFilterType.PEAKING, AmpFilterType.BYPASS -> FILTER_PEAKING
        AmpFilterType.HIGH_SHELF -> FILTER_HIGH_SHELF
        AmpFilterType.LOW_SHELF -> FILTER_LOW_SHELF
    }

    private fun writeIdentityBiquad(bytes: ByteArray, absOff: Int, tagged: Boolean, qShift: Int) {
        val one = 1 shl qShift
        if (tagged) {
            writeS32Le(bytes, absOff, (qShift shl 16) or 0x0C00 or FILTER_PEAKING)
            writeS32Le(bytes, absOff + 4, one)
            writeS32Le(bytes, absOff + 8, 0)
            writeS32Le(bytes, absOff + 12, 0)
            writeS32Le(bytes, absOff + 16, 0)
            writeS32Le(bytes, absOff + 20, 0)
        } else {
            writeS32Le(bytes, absOff, one)
            writeS32Le(bytes, absOff + 4, 0)
            writeS32Le(bytes, absOff + 8, 0)
            writeS32Le(bytes, absOff + 12, 0)
            writeS32Le(bytes, absOff + 16, 0)
        }
    }

    private fun isSlotZero(bytes: ByteArray, absOff: Int, stride: Int): Boolean {
        for (i in 0 until stride) {
            if (bytes[absOff + i].toInt() != 0) return false
        }
        return true
    }

    private fun isSlotIdentity(bytes: ByteArray, absOff: Int, tagged: Boolean, qShift: Int): Boolean {
        val one = 1 shl qShift
        return if (tagged) {
            readS32Le(bytes, absOff + 4) == one &&
                readS32Le(bytes, absOff + 8) == 0 &&
                readS32Le(bytes, absOff + 12) == 0 &&
                readS32Le(bytes, absOff + 16) == 0 &&
                readS32Le(bytes, absOff + 20) == 0
        } else {
            readS32Le(bytes, absOff) == one &&
                readS32Le(bytes, absOff + 4) == 0 &&
                readS32Le(bytes, absOff + 8) == 0 &&
                readS32Le(bytes, absOff + 12) == 0 &&
                readS32Le(bytes, absOff + 16) == 0
        }
    }

    private fun isValidBiquadTag(tag: Int): Boolean =
        (tag ushr 24) == 0 &&
            ((tag ushr 8) and 0xFF) == 0x0C &&
            ((tag ushr 16) and 0xFF) in 20..31 &&
            (tag and 0xFF) <= 11

    private fun hasValidTaggedBiquads(bytes: ByteArray, startAbs: Int, count: Int): Boolean {
        if (count == 0) return true
        for (k in 0 until count) {
            val off = startAbs + k * TAGGED_BIQUAD_BYTES
            if (off + TAGGED_BIQUAD_BYTES > bytes.size) return false
            if (!isValidBiquadTag(readU32Le(bytes, off))) return false
        }
        return true
    }

    private fun hasValidUntaggedQ26Biquads(bytes: ByteArray, startAbs: Int, count: Int): Boolean {
        val scale = (1L shl Q26_SHIFT).toDouble()
        for (k in 0 until count) {
            val off = startAbs + k * UNTAGGED_BIQUAD_BYTES
            if (off + UNTAGGED_BIQUAD_BYTES > bytes.size) return false
            val b0 = readS32Le(bytes, off) / scale
            val a1 = -(readS32Le(bytes, off + 12) / scale)
            val a2 = -(readS32Le(bytes, off + 16) / scale)
            if (abs(b0) < 1e-6 || !isBiboStable(a1, a2)) return false
        }
        return true
    }

    private fun isBiboStable(a1: Double, a2: Double): Boolean =
        abs(a2) < 1.0 && abs(a1) < (1.0 + a2)

    private fun normalizeScenarioTag(profileKey: String): String = when (profileKey.lowercase()) {
        "music", "music_deepbuffer", "music_fasttrack" -> "media"
        "voice" -> "voice"
        "movie" -> "movie"
        "ringtone", "ble_ringtone" -> "ringtone"
        "voip" -> "voip"
        "receiver", "handset" -> "receiver"
        else -> profileKey.lowercase()
    }

    private fun readU32Le(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

    private fun readS32Le(bytes: ByteArray, off: Int): Int = readU32Le(bytes, off)

    private fun writeS32Le(bytes: ByteArray, off: Int, value: Int) {
        bytes[off] = (value and 0xFF).toByte()
        bytes[off + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[off + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[off + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
