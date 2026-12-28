package com.nlsound.core.smartpa.codec.awinic

import com.nlsound.core.smartpa.model.AmpBiquadBand
import com.nlsound.core.smartpa.model.AmpDspEqBank
import com.nlsound.core.smartpa.model.AmpFilterType
import com.nlsound.core.smartpa.model.AmpSpeakerProtChannel
import com.nlsound.core.smartpa.model.AmpSpeakerProtFlag
import com.nlsound.core.smartpa.model.AmpSpeakerProtSummary
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import kotlin.math.abs
import kotlin.math.roundToInt

data class SktuneV6EqGroupRef(
    val channelOffsets: List<Int>,
    val slotsPerChannel: Int,
    val slotStrideBytes: Int = 24,
)

data class SktuneV6ProtChRef(
    val channelIndex: Int,
    val baseOffset: Int,
    val xmaxOffset: Int,
    val tmaxOffsets: List<Int>,
    val f0Offset: Int,
    val enableOffset: Int,
    val limiterEnableOffset: Int?,
    val limiterDbOffset: Int?,
)

data class SktuneV6Parsed(
    val poolKey: String,
    val sourcePath: String,
    val sampleRateHz: Int,
    val eqGroups: List<SktuneV6EqGroupRef>,
    val eqBank: AmpDspEqBank?,
    val protChannels: List<SktuneV6ProtChRef>,
    val speakerProt: AmpSpeakerProtSummary?,
    val checksumOk: Boolean,
    val crc8Ok: Boolean,
)

/**
 * Pure-JVM zero-hardcode parser and patcher for Awinic SKTune v6/v7 float32 DSP
 * payloads embedded inside Qualcomm AudioReach ACDB containers (ACF v2 envelope
 * + signed-byte inner checksum at `0xB0` + DDT CRC-8/MAXIM at `0x78`).
 */
object AwinicSktuneV6Codec {

    private const val DEFAULT_SAMPLE_RATE_HZ = 48_000
    private const val DDT_OFFSET = 0x50
    private const val DATA_SIZE_OFFSET = 0x70
    private const val DATA_OFFSET_FIELD = 0x74
    private const val DATA_OFFSET = 0xB0
    private const val DATA_CRC_OFFSET = 0x78
    private const val INNER_SUM_BODY_OFFSET = 0xB4
    private const val ENTRY_SIZE_BYTES = 24
    private const val SAMPLE_RATE_OFFSET = 0x2F0

    private const val PROT_CH_STRIDE = 0x58
    private const val PROT_XMAX_REL = 0x0C
    private const val PROT_TMAX1_REL = 0x18
    private const val PROT_TMAX2_REL = 0x1C
    private const val PROT_F0_REL = 0x44
    private const val PROT_RATE_REL = 0x50

    private const val LIM_CH_STRIDE = 0x88
    private const val LIM_ANCHOR1_REL = 0x08
    private const val LIM_ANCHOR2_REL = 0x14
    private const val LIM_DB_REL = 0x20

    private val VALID_ORDERS = setOf(6, 12, 18, 24)
    private val BQFB_KEY_REGEX = Regex("^bqfb:(0x[0-9a-fA-F]+):slot:(\\d+)$")
    private val WORD_KEY_REGEX = Regex("^(sb|ls):(0x[0-9a-fA-F]+):word:(\\d+)$")

    fun computeSignedByteSum(bytes: ByteArray, start: Int, endExclusive: Int): Int {
        var sum = 0
        val limit = endExclusive.coerceAtMost(bytes.size)
        for (i in start until limit) {
            sum += bytes[i].toInt() // sign-extended int8_t in Kotlin
        }
        return sum
    }

    fun isValidSktuneV6Envelope(bytes: ByteArray): Boolean {
        if (bytes.size < 0x400) return false
        if (readU32Le(bytes, 0) != AwinicAcfCodec.ACF_MAGIC) return false
        if (readU32Le(bytes, 56) != 1) return false
        if (readU32Le(bytes, 60) != DDT_OFFSET) return false
        val dataSize = readU32Le(bytes, DATA_SIZE_OFFSET)
        val dataOffset = readU32Le(bytes, DATA_OFFSET_FIELD)
        if (dataOffset != DATA_OFFSET || dataSize < 0x200) return false
        val dataEnd = DATA_OFFSET + dataSize
        if (dataEnd > bytes.size) return false
        val storedSum = readS32Le(bytes, DATA_OFFSET)
        val calcSum = computeSignedByteSum(bytes, INNER_SUM_BODY_OFFSET, dataEnd)
        if (storedSum == 0 && calcSum == 0) return false
        return storedSum == calcSum
    }

    fun detectAndParse(
        bytes: ByteArray,
        sourcePath: String,
        poolKey: String,
        scenarioTag: String = "default",
        isServiceOrTest: Boolean = false,
    ): SktuneV6Parsed? {
        if (!isValidSktuneV6Envelope(bytes)) return null
        val dataSize = readU32Le(bytes, DATA_SIZE_OFFSET)
        val checksumOk = true

        val storedCrc = readU32Le(bytes, DATA_CRC_OFFSET) and 0xFF
        val calcCrc = AwinicAcfCodec.crc8Maxim(bytes, DATA_OFFSET, dataSize)
        val crc8Ok = storedCrc == calcCrc

        val sampleRateHz = readS32Le(bytes, SAMPLE_RATE_OFFSET)
            .takeIf { it in 8_000..192_000 } ?: DEFAULT_SAMPLE_RATE_HZ

        val eqGroups = discoverEqGroups(bytes)
        val protChannels = discoverProtChannels(bytes)

        val eqBank = if (eqGroups.isNotEmpty()) {
            buildEqBank(
                bytes = bytes,
                sourcePath = sourcePath,
                poolKey = poolKey,
                scenarioTag = scenarioTag,
                isServiceOrTest = isServiceOrTest,
                sampleRateHz = sampleRateHz,
                groups = eqGroups,
            )
        } else {
            null
        }

        val speakerProt = if (protChannels.isNotEmpty()) {
            buildSpeakerProtSummary(
                bytes = bytes,
                sourcePath = sourcePath,
                poolKey = poolKey,
                scenarioTag = scenarioTag,
                isServiceOrTest = isServiceOrTest,
                channels = protChannels,
            )
        } else {
            null
        }

        if (eqBank == null && speakerProt == null) return null
        return SktuneV6Parsed(
            poolKey = poolKey,
            sourcePath = sourcePath,
            sampleRateHz = sampleRateHz,
            eqGroups = eqGroups,
            eqBank = eqBank,
            protChannels = protChannels,
            speakerProt = speakerProt,
            checksumOk = checksumOk,
            crc8Ok = crc8Ok,
        )
    }

    fun applyOperation(
        stockPayload: ByteArray,
        op: AmpBinaryOperation,
    ): ByteArray? {
        if (!op.enabled) return null
        val poolKey = op.key.trim().split(':').getOrNull(1) ?: return null
        val parsed = detectAndParse(stockPayload, op.targetPath, poolKey) ?: return null
        val patched = stockPayload.copyOf()

        val modified = when (op.kind) {
            AmpBinaryOpKind.SET_COEFF_BLOCK -> applyCoeffBlock(patched, parsed, op)
            AmpBinaryOpKind.SET_DSP_PARAM -> applyDspParam(patched, parsed, op)
            else -> false
        }
        if (!modified) return null

        val dataSize = readU32Le(patched, DATA_SIZE_OFFSET)
        val dataEnd = DATA_OFFSET + dataSize
        val sum = computeSignedByteSum(patched, INNER_SUM_BODY_OFFSET, dataEnd)
        writeS32Le(patched, DATA_OFFSET, sum)
        val crc8 = AwinicAcfCodec.crc8Maxim(patched, DATA_OFFSET, dataSize)
        writeS32Le(patched, DATA_CRC_OFFSET, crc8)

        val verify = detectAndParse(patched, op.targetPath, poolKey) ?: return null
        return if (verify.checksumOk && verify.crc8Ok) patched else null
    }

    private fun applyCoeffBlock(
        patched: ByteArray,
        parsed: SktuneV6Parsed,
        op: AmpBinaryOperation,
    ): Boolean {
        val m = BQFB_KEY_REGEX.matchEntire(op.key.trim()) ?: return false
        val slotIndex = m.groupValues[2].toIntOrNull() ?: return false
        val spec = op.bytesHex ?: return false
        val eqBank = parsed.eqBank ?: return false
        val split = eqBank.channelSplitIndex
        if (split <= 0) return false
        val ch = slotIndex / split
        val localInChannel = slotIndex % split
        if (ch !in 0 until eqBank.channelCount) return false

        var cursor = 0
        var targetGroup: SktuneV6EqGroupRef? = null
        var localSlot = -1
        for (g in parsed.eqGroups) {
            if (localInChannel in cursor until cursor + g.slotsPerChannel) {
                targetGroup = g
                localSlot = localInChannel - cursor
                break
            }
            cursor += g.slotsPerChannel
        }
        val group = targetGroup ?: return false
        if (ch >= group.channelOffsets.size) return false

        val kv = spec.split(';').mapNotNull { seg ->
            val eq = seg.indexOf('=')
            if (eq > 0) seg.substring(0, eq) to seg.substring(eq + 1) else null
        }.toMap()

        val filterType = kv["type"]?.let { runCatching { AmpFilterType.valueOf(it) }.getOrNull() }
            ?: AmpFilterType.PEAKING
        val freqHz = (kv["freq"]?.toDoubleOrNull() ?: 1000.0).coerceIn(20.0, 24_000.0).toFloat()
        val q = (kv["q"]?.toDoubleOrNull() ?: 0.707).coerceIn(0.1, 25.0).toFloat()
        val gainDb = (kv["gain"]?.toDoubleOrNull() ?: 0.0).coerceIn(-30.0, 30.0).toFloat()
        val bypass = kv["bypass"] == "1" || filterType == AmpFilterType.BYPASS

        val entryOff = group.channelOffsets[ch] + localSlot * group.slotStrideBytes
        if (entryOff + ENTRY_SIZE_BYTES > patched.size) return false

        val existingOrder = readS32Le(patched, entryOff + 20)
        val order = if (existingOrder in VALID_ORDERS) existingOrder else 12

        writeS32Le(patched, entryOff, if (bypass) 0 else 1)
        writeS32Le(patched, entryOff + 4, filterTypeToCode(filterType))
        writeF32Le(patched, entryOff + 8, freqHz)
        writeF32Le(patched, entryOff + 12, gainDb)
        writeF32Le(patched, entryOff + 16, q)
        writeS32Le(patched, entryOff + 20, order)
        return true
    }

    private fun applyDspParam(
        patched: ByteArray,
        parsed: SktuneV6Parsed,
        op: AmpBinaryOperation,
    ): Boolean {
        val value = op.intValue ?: return false
        val m = WORD_KEY_REGEX.matchEntire(op.key.trim()) ?: return false
        val prefix = m.groupValues[1]
        val wordIdx = m.groupValues[3].toIntOrNull() ?: return false
        if (parsed.protChannels.isEmpty()) return false

        if (prefix == "ls") {
            val ch = parsed.protChannels.firstOrNull { it.xmaxOffset / 4 == wordIdx } ?: return false
            val newXmax = (value / 1_048_576.0).coerceIn(0.1, 5.0).toFloat()
            writeF32Le(patched, ch.xmaxOffset, newXmax)
            return true
        }

        // prefix == "sb"
        val chTmax = parsed.protChannels.firstOrNull { it.tmaxOffsets.firstOrNull()?.div(4) == wordIdx }
        if (chTmax != null) {
            val newTmax = value.coerceIn(50L, 180L).toFloat()
            chTmax.tmaxOffsets.forEach { off ->
                if (off + 4 <= patched.size) writeF32Le(patched, off, newTmax)
            }
            return true
        }

        val chLim = parsed.protChannels.firstOrNull { it.limiterDbOffset?.div(4) == wordIdx }
        if (chLim != null && chLim.limiterDbOffset != null) {
            val newLimDb = (value / 32_768.0).coerceIn(-30.0, 0.0).toFloat()
            writeF32Le(patched, chLim.limiterDbOffset, newLimDb)
            return true
        }

        val p0 = parsed.protChannels.first()
        val flagVal = if (value != 0L) 1 else 0
        if (wordIdx == p0.enableOffset / 4) {
            parsed.protChannels.forEach { writeS32Le(patched, it.enableOffset, flagVal) }
            return true
        }
        val limEnWord = p0.limiterEnableOffset?.div(4)
        if (limEnWord != null && wordIdx == limEnWord) {
            parsed.protChannels.forEach { ch ->
                ch.limiterEnableOffset?.let { writeS32Le(patched, it, flagVal) }
            }
            return true
        }
        return false
    }

    private data class EqRun(val startOffset: Int, val count: Int)

    private fun discoverEqGroups(bytes: ByteArray): List<SktuneV6EqGroupRef> {
        val runs = mutableListOf<EqRun>()
        var o = 0x0330
        while (o + ENTRY_SIZE_BYTES <= bytes.size) {
            if (isValidParamEqEntry(bytes, o)) {
                val start = o
                var cnt = 0
                while (o + ENTRY_SIZE_BYTES <= bytes.size && isValidParamEqEntry(bytes, o)) {
                    cnt++
                    o += ENTRY_SIZE_BYTES
                }
                runs += EqRun(start, cnt)
            } else {
                o += 4
            }
        }

        val groups = mutableListOf<SktuneV6EqGroupRef>()

        // 1. Post-PEQ stereo pair (n == 5, stride 0x100..0x300, active peaking band)
        val fiveRuns = runs.filter { it.count == 5 }
        postLoop@ for (i in fiveRuns.indices) {
            for (j in i + 1 until fiveRuns.size) {
                val a = fiveRuns[i]
                val b = fiveRuns[j]
                val stride = b.startOffset - a.startOffset
                if (stride !in 0x100..0x300) continue
                val hasActivePeaking = listOf(a, b).any { r ->
                    (0 until r.count).any { k ->
                        val off = r.startOffset + k * ENTRY_SIZE_BYTES
                        readS32Le(bytes, off) == 1 && readS32Le(bytes, off + 4) == 2
                    }
                }
                if (hasActivePeaking) {
                    groups += SktuneV6EqGroupRef(listOf(a.startOffset, b.startOffset), 5, ENTRY_SIZE_BYTES)
                    break@postLoop
                }
            }
        }

        // 2. Dynamic HPF stereo pair (n >= 20, stride 0x600..0xB00, slot 0 is active HPF)
        val dynRuns = runs.filter { it.count >= 20 }
        hpfLoop@ for (i in dynRuns.indices) {
            for (j in i + 1 until dynRuns.size) {
                val a = dynRuns[i]
                val b = dynRuns[j]
                val stride = b.startOffset - a.startOffset
                if (stride !in 0x600..0xB00) continue
                val aHpf = readS32Le(bytes, a.startOffset) == 1 && readS32Le(bytes, a.startOffset + 4) == 0
                val bHpf = readS32Le(bytes, b.startOffset) == 1 && readS32Le(bytes, b.startOffset + 4) == 0
                if (aHpf && bHpf) {
                    groups += SktuneV6EqGroupRef(listOf(a.startOffset, b.startOffset), 1, ENTRY_SIZE_BYTES)
                    break@hpfLoop
                }
            }
        }

        // 3. Pre-PEQ stereo pair (n == 8, stride 0x600..0xB00)
        val eightRuns = runs.filter { it.count == 8 }
        preLoop@ for (i in eightRuns.indices) {
            for (j in i + 1 until eightRuns.size) {
                val a = eightRuns[i]
                val b = eightRuns[j]
                val stride = b.startOffset - a.startOffset
                if (stride in 0x600..0xB00) {
                    groups += SktuneV6EqGroupRef(listOf(a.startOffset, b.startOffset), 8, ENTRY_SIZE_BYTES)
                    break@preLoop
                }
            }
        }

        return groups
    }

    private fun buildEqBank(
        bytes: ByteArray,
        sourcePath: String,
        poolKey: String,
        scenarioTag: String,
        isServiceOrTest: Boolean,
        sampleRateHz: Int,
        groups: List<SktuneV6EqGroupRef>,
    ): AmpDspEqBank? {
        val totalSlotsPerChannel = groups.sumOf { it.slotsPerChannel }
        val channelCount = groups.maxOfOrNull { it.channelOffsets.size } ?: 2
        val bands = mutableListOf<AmpBiquadBand>()

        for (ch in 0 until channelCount) {
            var slotBase = 0
            for (g in groups) {
                val chOff = g.channelOffsets.getOrNull(ch)
                if (chOff != null) {
                    for (k in 0 until g.slotsPerChannel) {
                        val off = chOff + k * g.slotStrideBytes
                        if (off + ENTRY_SIZE_BYTES > bytes.size) break
                        val en = readS32Le(bytes, off)
                        if (en != 1) continue
                        val type = codeToFilterType(readS32Le(bytes, off + 4))
                        val freq = readF32Le(bytes, off + 8).toDouble()
                        val gain = readF32Le(bytes, off + 12).toDouble()
                        val q = readF32Le(bytes, off + 16).toDouble()
                        val encoded = AwinicSktuneCodec.encodeBiquad(
                            filterType = type,
                            frequencyHz = freq,
                            q = q,
                            gainDb = gain,
                            sampleRateHz = sampleRateHz,
                            qShift = 29,
                        )
                        val scale = (1L shl 29).toDouble()
                        bands += AmpBiquadBand(
                            slotIndex = ch * totalSlotsPerChannel + slotBase + k,
                            channelBank = ch,
                            filterType = type,
                            bypassed = false,
                            frequencyHz = freq,
                            q = q,
                            gainDb = gain,
                            passbandGainDb = 0.0,
                            b0 = (encoded?.get(0) ?: (1L shl 29).toInt()) / scale,
                            b1 = (encoded?.get(1) ?: 0) / scale,
                            b2 = (encoded?.get(2) ?: 0) / scale,
                            a1 = -((encoded?.get(3) ?: 0) / scale),
                            a2 = -((encoded?.get(4) ?: 0) / scale),
                        )
                    }
                }
                slotBase += g.slotsPerChannel
            }
        }

        return AmpDspEqBank(
            sourceId = "awinic_acdb:$sourcePath:$poolKey",
            sourcePath = sourcePath,
            label = "SKTune v6/v7 ($poolKey)",
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            totalSlotsPerChannel = totalSlotsPerChannel,
            channelSplitIndex = totalSlotsPerChannel,
            bands = bands,
            profileGroupKey = "aw_skt_v6_$poolKey",
            isMono = channelCount == 1,
            scenarioTag = scenarioTag,
            isServiceOrTest = isServiceOrTest,
        )
    }

    private fun discoverProtChannels(bytes: ByteArray): List<SktuneV6ProtChRef> {
        var protBaseL = -1
        var o = 0x1000
        while (o + PROT_CH_STRIDE * 2 <= bytes.size) {
            if (isValidProtChannel(bytes, o) && isValidProtChannel(bytes, o + PROT_CH_STRIDE)) {
                protBaseL = o
                break
            }
            o += 4
        }
        if (protBaseL < 0) return emptyList()

        val protBaseR = protBaseL + PROT_CH_STRIDE
        var limBaseL: Int? = null
        var limBaseR: Int? = null
        var lo = protBaseR + PROT_CH_STRIDE
        while (lo + LIM_CH_STRIDE + 0x40 <= bytes.size) {
            if (isValidLimiterBlock(bytes, lo) && isValidLimiterBlock(bytes, lo + LIM_CH_STRIDE)) {
                limBaseL = lo
                limBaseR = lo + LIM_CH_STRIDE
                break
            }
            lo += 4
        }

        return listOf(
            SktuneV6ProtChRef(
                channelIndex = 0,
                baseOffset = protBaseL,
                xmaxOffset = protBaseL + PROT_XMAX_REL,
                tmaxOffsets = listOf(protBaseL + PROT_TMAX1_REL, protBaseL + PROT_TMAX2_REL),
                f0Offset = protBaseL + PROT_F0_REL,
                enableOffset = protBaseL,
                limiterEnableOffset = limBaseL,
                limiterDbOffset = limBaseL?.plus(LIM_DB_REL),
            ),
            SktuneV6ProtChRef(
                channelIndex = 1,
                baseOffset = protBaseR,
                xmaxOffset = protBaseR + PROT_XMAX_REL,
                tmaxOffsets = listOf(protBaseR + PROT_TMAX1_REL, protBaseR + PROT_TMAX2_REL),
                f0Offset = protBaseR + PROT_F0_REL,
                enableOffset = protBaseR,
                limiterEnableOffset = limBaseR,
                limiterDbOffset = limBaseR?.plus(LIM_DB_REL),
            ),
        )
    }

    private fun buildSpeakerProtSummary(
        bytes: ByteArray,
        sourcePath: String,
        poolKey: String,
        scenarioTag: String,
        isServiceOrTest: Boolean,
        channels: List<SktuneV6ProtChRef>,
    ): AmpSpeakerProtSummary {
        val chModels = channels.map { ch ->
            AmpSpeakerProtChannel(
                channelIndex = ch.channelIndex,
                f0Hz = readF32Le(bytes, ch.f0Offset).roundToInt(),
                qResonance = 2.0,
                xmaxMm = readF32Le(bytes, ch.xmaxOffset).toDouble(),
                xmaxWordIndex = ch.xmaxOffset / 4,
                tmaxC = readF32Le(bytes, ch.tmaxOffsets.first()).roundToInt(),
                tmaxWordIndex = ch.tmaxOffsets.first() / 4,
                exGainLimitDb = ch.limiterDbOffset?.let { readF32Le(bytes, it).toDouble() },
                exGainLimitWordIndex = ch.limiterDbOffset?.div(4),
            )
        }

        val p0 = channels.first()
        val exEn = readU32Le(bytes, p0.enableOffset) != 0
        val flags = mutableListOf(
            AmpSpeakerProtFlag(
                id = "sb:$sourcePath:$poolKey:word:${p0.enableOffset / 4}",
                sourcePath = sourcePath,
                wordIndex = p0.enableOffset / 4,
                labelKey = "excursion_limiter",
                enabled = exEn,
                stockEnabled = exEn,
            ),
        )
        p0.limiterEnableOffset?.let { limEnOff ->
            val limEn = readU32Le(bytes, limEnOff) != 0
            flags += AmpSpeakerProtFlag(
                id = "sb:$sourcePath:$poolKey:word:${limEnOff / 4}",
                sourcePath = sourcePath,
                wordIndex = limEnOff / 4,
                labelKey = "output_limiter",
                enabled = limEn,
                stockEnabled = limEn,
            )
        }

        val sourceId = "awinic_acdb:$sourcePath:$poolKey"
        return AmpSpeakerProtSummary(
            sourceId = sourceId,
            sourcePath = sourcePath,
            algoVersionHex = "SKTune v6/v7",
            isMono = false,
            flags = flags,
            estimatedF0Hz = chModels.firstOrNull()?.f0Hz,
            estimatedTmaxC = chModels.firstOrNull()?.tmaxC,
            wordCount = bytes.size / 4,
            label = "SKTune v6/v7 ($poolKey)",
            profileGroupKey = "aw_skt_v6_$poolKey",
            scenarioTag = scenarioTag,
            lsModelSourceId = sourceId,
            lsModelSourcePath = sourcePath,
            channels = chModels,
            isServiceOrTest = isServiceOrTest,
        )
    }

    private fun isValidParamEqEntry(bytes: ByteArray, off: Int): Boolean {
        val en = readU32Le(bytes, off)
        val typ = readU32Le(bytes, off + 4)
        val freq = readF32Le(bytes, off + 8)
        val gain = readF32Le(bytes, off + 12)
        val q = readF32Le(bytes, off + 16)
        val order = readS32Le(bytes, off + 20)
        return en in 0..1 &&
            typ in 0..4 &&
            freq.isFinite() && freq in 20f..24_000f &&
            gain.isFinite() && gain in -30f..30f &&
            q.isFinite() && q in 0.1f..25f &&
            order in VALID_ORDERS
    }

    private fun isValidProtChannel(bytes: ByteArray, base: Int): Boolean {
        val en = readU32Le(bytes, base)
        val mode = readU32Le(bytes, base + 4)
        val xmax = readF32Le(bytes, base + PROT_XMAX_REL)
        val tmax1 = readF32Le(bytes, base + PROT_TMAX1_REL)
        val tmax2 = readF32Le(bytes, base + PROT_TMAX2_REL)
        val f0 = readF32Le(bytes, base + PROT_F0_REL)
        val rate = readU32Le(bytes, base + PROT_RATE_REL)
        return en in 0..1 &&
            mode in 1..4 &&
            xmax.isFinite() && xmax in 0.1f..5.0f &&
            tmax1.isFinite() && tmax1 in 50f..180f &&
            tmax2.isFinite() && tmax2 in 50f..180f &&
            abs(tmax1 - tmax2) <= 20f &&
            f0.isFinite() && f0 in 100f..4_000f &&
            rate in 100..2_000
    }

    private fun isValidLimiterBlock(bytes: ByteArray, base: Int): Boolean {
        val en = readU32Le(bytes, base)
        val a1 = readF32Le(bytes, base + LIM_ANCHOR1_REL)
        val a2 = readF32Le(bytes, base + LIM_ANCHOR2_REL)
        val db = readF32Le(bytes, base + LIM_DB_REL)
        return en in 0..1 &&
            a1.isFinite() && abs(a1 - 0.1f) < 0.001f &&
            a2.isFinite() && abs(a2 - 100.0f) < 0.1f &&
            db.isFinite() && db in -30.0f..0.0f
    }

    private fun filterTypeToCode(type: AmpFilterType): Int = when (type) {
        AmpFilterType.HPF -> 0
        AmpFilterType.LPF -> 1
        AmpFilterType.PEAKING, AmpFilterType.BYPASS -> 2
        AmpFilterType.HIGH_SHELF -> 3
        AmpFilterType.LOW_SHELF -> 4
    }

    private fun codeToFilterType(code: Int): AmpFilterType = when (code) {
        0 -> AmpFilterType.HPF
        1 -> AmpFilterType.LPF
        3 -> AmpFilterType.HIGH_SHELF
        4 -> AmpFilterType.LOW_SHELF
        else -> AmpFilterType.PEAKING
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

    private fun readF32Le(bytes: ByteArray, off: Int): Float = Float.fromBits(readS32Le(bytes, off))

    private fun writeF32Le(bytes: ByteArray, off: Int, value: Float) = writeS32Le(bytes, off, value.toRawBits())
}
