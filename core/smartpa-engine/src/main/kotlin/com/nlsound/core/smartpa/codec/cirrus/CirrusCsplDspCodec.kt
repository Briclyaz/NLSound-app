package com.nlsound.core.smartpa.codec.cirrus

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
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Decoded instruction from the Cirrus CSPL (algId 0x0000CD) Halo24 graph VM.
 */
data class CsplVmInstruction(
    val index: Int,
    val wordOffset: Int,
    val rawOpcode: Int,
    val baseOpcode: Int,
    val wordLength: Int,
)

data class CsplBiquadSlot(
    val slotIndex: Int,
    val wordOffset: Int, // word offset of opcode 0x0003 inside blk[1]; coeffs at wordOffset + 3..7
    val inBuf: Int,
    val outBuf: Int,
    val isProtectionHpf: Boolean,
    val band: AmpBiquadBand,
)

data class CsplThermalCurve(
    val lutOpWordOffset: Int, // word offset of opcode 0x002c
    val pointCount: Int,
    val tempStartWordOffset: Int, // lutOpWordOffset + 4 (N words in Q14 °C)
    val gainStartWordOffset: Int, // lutOpWordOffset + 5 + N (N words in Q23 linear)
    val tempsC: List<Double>,
    val gainsDb: List<Double>,
    val spBlockWordOffset: Int?, // word offset of opcode 0x003c
    val re0MilliOhm: Int?,
    val warnTempWordOffset: Int?, // 0x003c tail[12] in Q15 °C (Tmax - 15)
    val overTempWordOffset: Int?, // 0x003c tail[16] in Q15 °C (Tmax + 5)
)

data class CsplExcursionModel(
    val f0Hz: Int,
    val qResonance: Double,
    val xmaxMm: Double,
    val xmaxWordOffset: Int, // 0x002e[13] in Q23 mm
    val xmaxGainWordOffset: Int?, // 0x0007[3] right after 0x002e (scales linearly with Xmax)
    val excurLimThr1WordOffset: Int?, // 0x002d[5] (= 1/80 * 0x0007[3])
    val excurLimThr2WordOffset: Int?, // 0x002d[6]
    val excurAdaptRefWordOffset: Int?, // 0x002f[8]
)

data class CsplParsedGraph(
    val blockIndex: Int,
    val payloadOffset: Int,
    val payloadLength: Int,
    val sampleRateHz: Int,
    val totalWords: Int,
    val numOps: Int,
    val decodedOpsCount: Int,
    val complete: Boolean,
    val eqSlots: List<CsplBiquadSlot>,
    val thermalCurve: CsplThermalCurve?,
    val excursionModel: CsplExcursionModel? = null,
)

data class Peq10ParsedBank(
    val blockIndex: Int,
    val payloadOffset: Int,
    val payloadLength: Int,
    val bankIndex: Int, // 0 = EQ0, 1 = EQ1
    val enableWordOffset: Int,
    val gainWordOffset: Int,
    val firstBandWordOffset: Int,
    val enabled: Boolean,
    val bands: List<AmpBiquadBand>,
)

data class CirrusWmdrDspExtraction(
    val csplGraph: CsplParsedGraph? = null,
    val peq10Banks: List<Peq10ParsedBank> = emptyList(),
    val eqBanks: List<AmpDspEqBank> = emptyList(),
    val speakerProt: AmpSpeakerProtSummary? = null,
)

/**
 * Zero-hardcode parser and lossless in-place patcher for:
 *  1) Cirrus CS35L41 / CS35L51 CSPL (algId 0x0000CD) Halo24 graph VM:
 *     - Input Equalizer biquad slots (`opcode 0x0003` right after input mix)
 *     - 6th-order Protect Lite HPF cascade (`opcode 0x0003` after `opcode 0x003c`)
 *     - Protect Lite 5-point thermal protection LUT (`opcode 0x002c`, Q14 °C -> Q23 gain)
 *       synchronized with `opcode 0x003c` T_warn / T_overtemp (Q15 °C) and Re0 readout.
 *  2) Cirrus CS35L54 / CS35L56 / CS35L63 SoundClear Studio `PEQ10` (algId 0x09F213):
 *     - 10-band parametric EQ + HPF in signed Q4.20 `[b0, b1, b2, -a1, -a2]`.
 */
object CirrusCsplDspCodec {
    const val PEQ10_ALG_ID = 0x09F213
    const val POOL_CSPL_EQ = "cspl_eq"
    const val POOL_CSPL_SP = "cspl_sp"
    const val POOL_PEQ10_EQ0 = "peq10_eq0"
    const val POOL_PEQ10_EQ1 = "peq10_eq1"

    // Synthetic word index markers for CSPL speaker protection operations (unique per block)
    const val SP_WORD_THERMAL_FLAG = 1
    const val SP_WORD_TMAX = 2
    const val SP_WORD_MAX_ATTEN = 3
    const val SP_WORD_XMAX = 4

    private const val Q23_SCALE = 8_388_608.0
    private const val Q23_UNITY = 0x7F_FFFF
    private const val Q22_SCALE = 4_194_304.0
    private const val Q20_SCALE = 1_048_576.0
    private const val Q20_UNITY = 0x10_0000
    private const val Q15_SCALE = 32_768.0
    private const val Q14_SCALE = 16_384.0
    private const val CAL_R_SCALE = 5857.142857 / 8192.0

    private val CSPL_FIXED_OP_LENGTHS: Map<Int, Int> = mapOf(
        0x03 to 8,
        0x04 to 4,
        0x06 to 4,
        0x07 to 5,
        0x10 to 3,
        0x11 to 3,
        0x13 to 8,
        0x16 to 4,
        0x19 to 7,
        0x1a to 4,
        0x1b to 6,
        0x1e to 8,
        0x20 to 3,
        0x27 to 4,
        0x28 to 4,
        0x29 to 5,
        0x2b to 7,
        0x2d to 9,
        0x2e to 14,
        0x2f to 14,
        0x30 to 12,
        0x31 to 4,
        0x32 to 8,
        0x33 to 4,
        0x36 to 8,
        0x3e to 9,
        0x42 to 5,
        0x4f to 13,
        0x58 to 6,
        0x5a to 6,
        0x5b to 8,
        0x65 to 3,
        0x68 to 3,
        0x69 to 3,
        0x6b to 5,
        0x71 to 16,
        0xf00d to 11,
        0xf00e to 13,
        0xf00f to 23,
        0xf010 to 8,
    )

    fun extractFromWmdr(
        wmdr: WmdrParsed,
        rawBytes: ByteArray,
        sourcePath: String,
    ): CirrusWmdrDspExtraction {
        if (!wmdr.valid) return CirrusWmdrDspExtraction()
        val fileName = sourcePath.substringAfterLast('/')
        val lowName = fileName.lowercase()
        val isCalib = lowName.contains("cali") || lowName.contains("-cal.") || lowName.contains("_cal.")
        if (isCalib) return CirrusWmdrDspExtraction()

        val roleTag = deriveChannelScenarioTag(wmdr.passport?.deployGroup, fileName)
        val groupKey = "cirrus:$fileName"

        val csplGraph = parseCsplGraph(wmdr, rawBytes)
        val peq10Banks = parsePeq10Banks(wmdr, rawBytes)

        val eqBanks = mutableListOf<AmpDspEqBank>()
        var speakerProt: AmpSpeakerProtSummary? = null

        if (csplGraph != null && csplGraph.eqSlots.isNotEmpty()) {
            eqBanks += AmpDspEqBank(
                sourceId = "cirrus_cspl:$fileName:$POOL_CSPL_EQ",
                sourcePath = sourcePath,
                label = "CSPL EQ · $fileName",
                sampleRateHz = csplGraph.sampleRateHz,
                channelCount = 1,
                totalSlotsPerChannel = csplGraph.eqSlots.size,
                channelSplitIndex = csplGraph.eqSlots.size,
                bands = csplGraph.eqSlots.map { it.band },
                profileGroupKey = groupKey,
                isMono = true,
                scenarioTag = roleTag,
                isServiceOrTest = false,
            )
        }

        val therm = csplGraph?.thermalCurve
        val excur = csplGraph?.excursionModel
        if (therm != null || excur != null) {
            val stockTmax = therm?.tempsC?.last()?.roundToInt()?.coerceIn(50, 160)
            val stockMaxAttenDb = therm?.gainsDb?.last()?.coerceIn(-30.0, 0.0)
            val stockThermalOn = (stockMaxAttenDb ?: 0.0) < -0.5
            val spSourceId = "cirrus_cspl:$fileName:$POOL_CSPL_SP"
            val flags = if (therm != null) {
                listOf(
                    AmpSpeakerProtFlag(
                        id = "sb:$sourcePath:$POOL_CSPL_SP:word:$SP_WORD_THERMAL_FLAG",
                        sourcePath = sourcePath,
                        wordIndex = SP_WORD_THERMAL_FLAG,
                        labelKey = "thermal_prot",
                        enabled = stockThermalOn,
                        stockEnabled = stockThermalOn,
                    ),
                )
            } else {
                emptyList()
            }
            val ch = AmpSpeakerProtChannel(
                channelIndex = 0,
                f0Hz = excur?.f0Hz,
                qResonance = excur?.qResonance,
                xmaxMm = excur?.xmaxMm,
                xmaxWordIndex = if (excur != null) SP_WORD_XMAX else null,
                tmaxC = stockTmax,
                tmaxWordIndex = if (therm != null) SP_WORD_TMAX else null,
                exGainLimitDb = stockMaxAttenDb,
                exGainLimitWordIndex = if (therm != null) SP_WORD_MAX_ATTEN else null,
            )
            speakerProt = AmpSpeakerProtSummary(
                sourceId = spSourceId,
                sourcePath = sourcePath,
                algoVersionHex = "CSPL",
                isMono = true,
                flags = flags,
                estimatedF0Hz = excur?.f0Hz,
                estimatedTmaxC = stockTmax,
                wordCount = csplGraph.totalWords,
                label = "Protect Lite · $fileName",
                profileGroupKey = groupKey,
                scenarioTag = roleTag,
                lsModelSourceId = if (excur != null) spSourceId else null,
                lsModelSourcePath = if (excur != null) sourcePath else null,
                channels = listOf(ch),
                isServiceOrTest = false,
            )
        }

        for (peq in peq10Banks) {
            val pool = if (peq.bankIndex == 0) POOL_PEQ10_EQ0 else POOL_PEQ10_EQ1
            val hasActive = peq.bands.any { !it.bypassed }
            // Always surface EQ0; surface EQ1 only when it has active bands or is enabled
            if (peq.bankIndex == 1 && !peq.enabled && !hasActive) continue
            eqBanks += AmpDspEqBank(
                sourceId = "cirrus_peq10:$fileName:$pool",
                sourcePath = sourcePath,
                label = "PEQ10 EQ${peq.bankIndex} · $fileName",
                sampleRateHz = wmdr.passport?.sampleRateHz ?: 48000,
                channelCount = 1,
                totalSlotsPerChannel = peq.bands.size,
                channelSplitIndex = peq.bands.size,
                bands = peq.bands,
                profileGroupKey = "$groupKey:peq${peq.bankIndex}",
                isMono = true,
                scenarioTag = if (peq.bankIndex == 0) roleTag else "${roleTag}_eq1",
                isServiceOrTest = false,
            )
        }

        return CirrusWmdrDspExtraction(
            csplGraph = csplGraph,
            peq10Banks = peq10Banks,
            eqBanks = eqBanks,
            speakerProt = speakerProt,
        )
    }

    fun parseCsplGraph(wmdr: WmdrParsed, rawBytes: ByteArray): CsplParsedGraph? {
        val blk = wmdr.blocks.firstOrNull {
            it.algId == CirrusWmdrCodec.CSPL_ALG_ID &&
                it.effectiveMemType == CirrusWmfwCodec.REGION_HALO_YM_PACKED &&
                it.lengthBytes >= 144 &&
                it.lengthBytes % 12 == 0
        } ?: return null

        val words = CirrusWmfwCodec.unpackHalo24(rawBytes, blk.payloadOffset, blk.lengthBytes)
        if (words.size < 48) return null

        val totalWords = words[0]
        val sampleRate = words[9]
        val bufSize = words[10]
        if (sampleRate !in 8000..192000 || bufSize !in 1..1024) return null

        val nIo = words[12]
        if (nIo !in 1..32) return null
        var p = 13 + 2 * nIo
        while (p + 1 < words.size && words[p] == 0 && words[p + 1] == bufSize) {
            p += 2
        }
        if (p + 2 >= words.size) return null
        val nExports = words[p + 1]
        val codeStart = p + 2 + nExports
        if (codeStart + 1 >= words.size) return null
        val numOps = words[codeStart]
        if (numOps !in 1..1024) return null

        val ops = mutableListOf<CsplVmInstruction>()
        var pos = codeStart + 1
        var complete = true
        for (k in 0 until numOps) {
            if (pos >= words.size) {
                complete = false
                break
            }
            val rawOp = words[pos]
            val baseOp = if (rawOp >= 0xF000) rawOp else (rawOp and 0xFFF)
            val len = stepCsplOpcode(words, pos, baseOp)
            if (len == null || len <= 0) {
                complete = false
                break
            }
            ops += CsplVmInstruction(k, pos, rawOp, baseOp, len)
            pos += len
        }

        if (ops.isEmpty()) return null

        // 1. Identify Protect Lite anchor (opcode 0x003c) and first input MIX (0x005a / 0x0006)
        val op3c = ops.firstOrNull { it.baseOpcode == 0x3c }
        val firstMixIdx = ops.indexOfFirst { it.baseOpcode == 0x5a || it.baseOpcode == 0x06 }
        val op3cIdx = op3c?.index ?: ops.size

        // 2. Collect Input Equalizer biquad slots (consecutive opcode 0x0003 right after input MIX,
        //    excluding V/I sensor paths and complementary crossover pairs).
        val inputEqOps = mutableListOf<CsplVmInstruction>()
        if (firstMixIdx >= 0) {
            val scanLimit = minOf(firstMixIdx + 26, op3cIdx)
            var prevEqWordOff = -1
            for (i in (firstMixIdx + 1) until scanLimit) {
                val ins = ops[i]
                if (ins.baseOpcode != 0x03 || ins.wordOffset + 8 > words.size) continue
                val inBuf = words[ins.wordOffset + 1]
                val outBuf = words[ins.wordOffset + 2]
                // Skip crossover pairs (two consecutive 0x03 sharing identical poles with the next 0x03 LPF/HPF pair)
                if (isPartOfCrossoverPair(ops, i, words)) continue
                // Skip sensor/sidechain buffer 13 in stereo superset (buf 13 is InputEnhance envelope LPF)
                if (inBuf == 13 && outBuf == 13 && !isBypassCsplBiquad(words, ins.wordOffset + 3)) continue

                if (inputEqOps.isEmpty()) {
                    inputEqOps += ins
                    prevEqWordOff = ins.wordOffset
                } else if (ins.wordOffset == prevEqWordOff + 8 && inputEqOps.size < 4) {
                    inputEqOps += ins
                    prevEqWordOff = ins.wordOffset
                } else {
                    break
                }
            }
        }

        // 3. Collect Protect Lite 6th-order HPF cascade (2..3 consecutive opcode 0x0003 HPFs after 0x003c)
        val protHpfOps = mutableListOf<CsplVmInstruction>()
        if (op3c != null) {
            var run = mutableListOf<CsplVmInstruction>()
            for (i in (op3cIdx + 1) until ops.size) {
                val ins = ops[i]
                if (ins.baseOpcode == 0x03 && ins.wordOffset + 8 <= words.size) {
                    val decoded = decodeCsplBiquad(words, ins.wordOffset + 3, 0, sampleRate)
                    val isLowHpf = decoded != null &&
                        (decoded.bypassed || (decoded.filterType == AmpFilterType.HPF && decoded.frequencyHz in 15.0..350.0))
                    if (isLowHpf && (run.isEmpty() || ins.wordOffset == run.last().wordOffset + 8)) {
                        run += ins
                        continue
                    }
                }
                if (run.size >= 2) {
                    protHpfOps += run
                    break
                }
                run = mutableListOf()
            }
            if (protHpfOps.isEmpty() && run.size >= 2) {
                protHpfOps += run
            }
        }

        val eqSlots = mutableListOf<CsplBiquadSlot>()
        var slotIdx = 0
        for (ins in inputEqOps) {
            val band = decodeCsplBiquad(words, ins.wordOffset + 3, slotIdx, sampleRate) ?: continue
            eqSlots += CsplBiquadSlot(
                slotIndex = slotIdx,
                wordOffset = ins.wordOffset,
                inBuf = words[ins.wordOffset + 1],
                outBuf = words[ins.wordOffset + 2],
                isProtectionHpf = false,
                band = band,
            )
            slotIdx++
        }
        for (ins in protHpfOps) {
            val band = decodeCsplBiquad(words, ins.wordOffset + 3, slotIdx, sampleRate) ?: continue
            eqSlots += CsplBiquadSlot(
                slotIndex = slotIdx,
                wordOffset = ins.wordOffset,
                inBuf = words[ins.wordOffset + 1],
                outBuf = words[ins.wordOffset + 2],
                isProtectionHpf = true,
                band = band,
            )
            slotIdx++
        }

        // 4. Find Protect Lite 5-point thermal protection curve (opcode 0x002c with >=3 Q14 °C points)
        var thermalCurve: CsplThermalCurve? = null
        val lutCandidates = ops.filter { it.baseOpcode == 0x2c }
        for (lut in lutCandidates) {
            val p0 = lut.wordOffset
            if (p0 + 5 >= words.size) continue
            val n = words[p0 + 3]
            if (n !in 3..12) continue
            if (p0 + 5 + 2 * n > words.size || words[p0 + 4 + n] != n) continue
            val temps = (0 until n).map { words[p0 + 4 + it] / Q14_SCALE }
            val monotonic = (1 until n).all { temps[it] > temps[it - 1] }
            if (!monotonic || temps.first() < 25.0 || temps.last() > 175.0) continue

            val gainsDb = (0 until n).map { idx ->
                val rawG = words[p0 + 5 + n + idx].coerceAtLeast(1)
                20.0 * log10((rawG.toDouble() / Q23_UNITY).coerceIn(1e-6, 1.0))
            }
            // Validate monotonic attenuation (first point near 0 dB, last point <= first)
            if (gainsDb.first() < -2.0 || gainsDb.last() > gainsDb.first() + 0.2) continue

            var re0MilliOhm: Int? = null
            var warnOff: Int? = null
            var overOff: Int? = null
            if (op3c != null) {
                val tailBase = op3c.wordOffset + op3c.wordLength - 18
                if (tailBase >= 0 && tailBase + 17 < words.size) {
                    val rawRe = words[tailBase + 2]
                    val mOhm = (rawRe * CAL_R_SCALE).roundToInt()
                    if (mOhm in 1500..32000) re0MilliOhm = mOhm

                    val tmaxC = temps.last()
                    val warnC = words[tailBase + 12] / Q15_SCALE
                    val overC = words[tailBase + 16] / Q15_SCALE
                    if (warnC in 30.0..180.0 && abs(warnC - (tmaxC - 15.0)) <= 20.0) {
                        warnOff = tailBase + 12
                    }
                    if (overC in 40.0..190.0 && abs(overC - (tmaxC + 5.0)) <= 20.0) {
                        overOff = tailBase + 16
                    }
                }
            }

            thermalCurve = CsplThermalCurve(
                lutOpWordOffset = p0,
                pointCount = n,
                tempStartWordOffset = p0 + 4,
                gainStartWordOffset = p0 + 5 + n,
                tempsC = temps,
                gainsDb = gainsDb,
                spBlockWordOffset = op3c?.wordOffset,
                re0MilliOhm = re0MilliOhm,
                warnTempWordOffset = warnOff,
                overTempWordOffset = overOff,
            )
            break
        }

        // 5. Extract Protect Lite mechanical excursion model (F0, Q from 2nd-order LPF after 0x002e,
        //    and Xmax from 0x002e[13] in Q23 mm + linked limiter thresholds 0x0007 / 0x002d / 0x002f).
        var excursionModel: CsplExcursionModel? = null
        val op2e = ops.firstOrNull { it.baseOpcode == 0x2e && it.index > op3cIdx }
        if (op2e != null && op2e.wordOffset + 13 < words.size) {
            val xmaxWordOff = op2e.wordOffset + 13
            val xmaxMm = words[xmaxWordOff] / Q23_SCALE
            if (xmaxMm in 0.15..2.50) {
                val op07 = ops.getOrNull(op2e.index + 1)?.takeIf { it.baseOpcode == 0x07 && it.wordOffset + 3 < words.size }
                val op2f = ops.firstOrNull { it.baseOpcode == 0x2f && it.index > op2e.index && it.wordOffset + 8 < words.size }
                val op2d = ops.firstOrNull { it.baseOpcode == 0x2d && it.index > op2e.index && it.wordOffset + 6 < words.size }
                val endIdx = op2d?.index ?: minOf(op2e.index + 25, ops.size)
                var f0Hz: Int? = null
                var qRes: Double? = null
                for (i in (op2e.index + 1) until endIdx) {
                    val ins = ops[i]
                    if (ins.baseOpcode != 0x03 || ins.wordOffset + 7 >= words.size) continue
                    val b0Raw = words[ins.wordOffset + 5]
                    val b1Raw = words[ins.wordOffset + 6]
                    val b2Raw = words[ins.wordOffset + 7]
                    if (b0Raw == b1Raw && b1Raw == b2Raw && b0Raw > 0x100) {
                        val a1 = signExtend24(words[ins.wordOffset + 3]) / Q22_SCALE
                        val a2 = signExtend24(words[ins.wordOffset + 4]) / Q23_SCALE
                        if (a2 in 0.30..0.9999 && abs(a1) < 1.0 + a2) {
                            val cw = (-a1 / (2.0 * sqrt(a2))).coerceIn(-1.0, 1.0)
                            val w0 = acos(cw)
                            val f = w0 * sampleRate / (2.0 * PI)
                            val qVal = (w0 / (-ln(a2)).coerceAtLeast(1e-6)).coerceIn(0.2, 12.0)
                            if (f in 150.0..2500.0) {
                                f0Hz = f.roundToInt()
                                qRes = qVal
                                break
                            }
                        }
                    }
                }
                if (f0Hz != null && qRes != null) {
                    excursionModel = CsplExcursionModel(
                        f0Hz = f0Hz,
                        qResonance = qRes,
                        xmaxMm = xmaxMm,
                        xmaxWordOffset = xmaxWordOff,
                        xmaxGainWordOffset = op07?.let { it.wordOffset + 3 },
                        excurLimThr1WordOffset = op2d?.let { it.wordOffset + 5 },
                        excurLimThr2WordOffset = op2d?.let { it.wordOffset + 6 },
                        excurAdaptRefWordOffset = op2f?.let { it.wordOffset + 8 },
                    )
                }
            }
        }

        return CsplParsedGraph(
            blockIndex = blk.index,
            payloadOffset = blk.payloadOffset,
            payloadLength = blk.lengthBytes,
            sampleRateHz = sampleRate,
            totalWords = totalWords,
            numOps = numOps,
            decodedOpsCount = ops.size,
            complete = complete,
            eqSlots = eqSlots,
            thermalCurve = thermalCurve,
            excursionModel = excursionModel,
        )
    }

    fun parsePeq10Banks(wmdr: WmdrParsed, rawBytes: ByteArray): List<Peq10ParsedBank> {
        val sampleRate = wmdr.passport?.sampleRateHz ?: 48000
        val out = mutableListOf<Peq10ParsedBank>()
        for (blk in wmdr.blocks) {
            if (blk.algId != PEQ10_ALG_ID) continue
            if (blk.effectiveMemType != CirrusWmfwCodec.REGION_HALO_XM_PACKED) continue
            if (blk.lengthBytes < 156 || blk.lengthBytes % 12 != 0) continue

            val words = CirrusWmfwCodec.unpackHalo24(rawBytes, blk.payloadOffset, blk.lengthBytes)
            // Bank 0: [0]=EQ0_ENABLE, [1]=EQ0_GAIN, [2..51]=10 bands * 5 Q4.20 words
            if (words.size >= 52) {
                val bands0 = decodePeq10Bands(words, 2, 10, sampleRate)
                if (bands0 != null) {
                    out += Peq10ParsedBank(
                        blockIndex = blk.index,
                        payloadOffset = blk.payloadOffset,
                        payloadLength = blk.lengthBytes,
                        bankIndex = 0,
                        enableWordOffset = 0,
                        gainWordOffset = 1,
                        firstBandWordOffset = 2,
                        enabled = words[0] != 0,
                        bands = bands0,
                    )
                }
            }
            // Bank 1 (when present): [53]=EQ1_ENABLE, [54]=EQ1_GAIN, [55..104]=10 bands * 5 Q4.20 words
            if (words.size >= 104) {
                val bands1 = decodePeq10Bands(words, 55, minOf(10, (words.size - 55) / 5), sampleRate)
                if (bands1 != null && bands1.isNotEmpty()) {
                    out += Peq10ParsedBank(
                        blockIndex = blk.index,
                        payloadOffset = blk.payloadOffset,
                        payloadLength = blk.lengthBytes,
                        bankIndex = 1,
                        enableWordOffset = 53,
                        gainWordOffset = 54,
                        firstBandWordOffset = 55,
                        enabled = words[53] != 0,
                        bands = bands1,
                    )
                }
            }
        }
        return out
    }

    /**
     * Applies high-level DSP operations (`bqfb:*` EQ/HPF and `sb:*` Protect Lite thermal)
     * in-place onto a copy of [workingBytes]. Returns count of applied operations.
     */
    fun applyDspOperationsInPlace(
        wmdr: WmdrParsed,
        workingBytes: ByteArray,
        ops: List<AmpBinaryOperation>,
        sourcePath: String,
    ): Pair<Int, List<String>> {
        if (ops.isEmpty()) return 0 to emptyList()
        val extracted = extractFromWmdr(wmdr, workingBytes, sourcePath)
        var applied = 0
        val notes = mutableListOf<String>()

        // Group word updates per WMDR block so each Halo24 block is unpacked/repacked cleanly once
        val updatesByBlock = LinkedHashMap<Int, LinkedHashMap<Int, Int>>()

        fun queueWord(blockIdx: Int, wordIdx: Int, newVal: Int) {
            updatesByBlock.getOrPut(blockIdx) { LinkedHashMap() }[wordIdx] = newVal and 0xFF_FFFF
        }

        val cspl = extracted.csplGraph
        val therm = cspl?.thermalCurve

        for (op in ops) {
            if (!op.enabled) continue
            when {
                op.kind == AmpBinaryOpKind.SET_COEFF_BLOCK && op.key.startsWith("bqfb:$POOL_CSPL_EQ:slot:") -> {
                    val slotIdx = op.key.substringAfter("slot:").toIntOrNull() ?: continue
                    val slot = cspl?.eqSlots?.firstOrNull { it.slotIndex == slotIdx } ?: continue
                    val spec = parseSpecKv(op.bytesHex.orEmpty())
                    val filterType = spec["type"]?.let { runCatching { AmpFilterType.valueOf(it) }.getOrNull() }
                        ?: slot.band.filterType
                    val bypass = spec["bypass"] == "1" || filterType == AmpFilterType.BYPASS
                    val freq = spec["freq"]?.toDoubleOrNull() ?: slot.band.frequencyHz
                    val q = spec["q"]?.toDoubleOrNull() ?: slot.band.q
                    val gain = spec["gain"]?.toDoubleOrNull() ?: slot.band.gainDb
                    val encoded = encodeCsplBiquad(
                        filterType = if (bypass) AmpFilterType.BYPASS else filterType,
                        frequencyHz = freq,
                        q = q,
                        gainDb = gain,
                        sampleRateHz = cspl.sampleRateHz,
                    )
                    for (j in 0 until 5) {
                        queueWord(cspl.blockIndex, slot.wordOffset + 3 + j, encoded[j])
                    }
                    applied++
                    notes += "CSPL EQ slot #$slotIdx -> ${if (bypass) "BYPASS" else "${filterType.name} ${freq.roundToInt()}Hz"}"
                }

                op.kind == AmpBinaryOpKind.SET_COEFF_BLOCK &&
                    (op.key.startsWith("bqfb:$POOL_PEQ10_EQ0:slot:") || op.key.startsWith("bqfb:$POOL_PEQ10_EQ1:slot:")) -> {
                    val bankIdx = if (op.key.contains(POOL_PEQ10_EQ1)) 1 else 0
                    val slotIdx = op.key.substringAfter("slot:").toIntOrNull() ?: continue
                    val peq = extracted.peq10Banks.firstOrNull { it.bankIndex == bankIdx } ?: continue
                    val stockBand = peq.bands.firstOrNull { it.slotIndex == slotIdx } ?: continue
                    val spec = parseSpecKv(op.bytesHex.orEmpty())
                    val filterType = spec["type"]?.let { runCatching { AmpFilterType.valueOf(it) }.getOrNull() }
                        ?: stockBand.filterType
                    val bypass = spec["bypass"] == "1" || filterType == AmpFilterType.BYPASS
                    val freq = spec["freq"]?.toDoubleOrNull() ?: stockBand.frequencyHz
                    val q = spec["q"]?.toDoubleOrNull() ?: stockBand.q
                    val gain = spec["gain"]?.toDoubleOrNull() ?: stockBand.gainDb
                    val encoded = encodePeq10Biquad(
                        filterType = if (bypass) AmpFilterType.BYPASS else filterType,
                        frequencyHz = freq,
                        q = q,
                        gainDb = gain,
                        sampleRateHz = wmdr.passport?.sampleRateHz ?: 48000,
                    )
                    val baseW = peq.firstBandWordOffset + slotIdx * 5
                    for (j in 0 until 5) {
                        queueWord(peq.blockIndex, baseW + j, encoded[j])
                    }
                    if (!bypass && !peq.enabled) {
                        queueWord(peq.blockIndex, peq.enableWordOffset, 1)
                    }
                    applied++
                    notes += "PEQ10 EQ$bankIdx slot #$slotIdx -> ${if (bypass) "BYPASS" else "${filterType.name} ${freq.roundToInt()}Hz"}"
                }

                op.kind == AmpBinaryOpKind.SET_DSP_PARAM && op.key.startsWith("sb:$POOL_CSPL_SP:word:") -> {
                    if (cspl == null || therm == null) continue
                    val wordId = op.key.substringAfter("word:").toIntOrNull() ?: continue
                    val value = op.intValue ?: continue
                    when (wordId) {
                        SP_WORD_TMAX -> {
                            val newTmax = value.toDouble().coerceIn(50.0, 160.0)
                            val origStart = therm.tempsC.first()
                            val origMax = therm.tempsC.last().coerceAtLeast(1.0)
                            val ratio = (origStart / origMax).coerceIn(0.55, 0.92)
                            val newStart = (newTmax * ratio).coerceIn(35.0, newTmax - 4.0)
                            val n = therm.pointCount
                            for (i in 0 until n) {
                                val frac = if (n > 1) i.toDouble() / (n - 1).toDouble() else 1.0
                                val tC = newStart + (newTmax - newStart) * frac
                                val q14 = (tC * Q14_SCALE).roundToInt().coerceIn(0, 0xFF_FFFF)
                                queueWord(cspl.blockIndex, therm.tempStartWordOffset + i, q14)
                            }
                            therm.warnTempWordOffset?.let { off ->
                                val warnC = (newTmax - 15.0).coerceIn(30.0, 170.0)
                                queueWord(cspl.blockIndex, off, (warnC * Q15_SCALE).roundToInt().coerceIn(0, 0xFF_FFFF))
                            }
                            therm.overTempWordOffset?.let { off ->
                                val overC = (newTmax + 5.0).coerceIn(55.0, 185.0)
                                queueWord(cspl.blockIndex, off, (overC * Q15_SCALE).roundToInt().coerceIn(0, 0xFF_FFFF))
                            }
                            applied++
                            notes += "CSPL Tmax -> ${newTmax.roundToInt()} °C"
                        }

                        SP_WORD_MAX_ATTEN -> {
                            val newMaxAttenDb = (value / Q15_SCALE).coerceIn(-30.0, 0.0)
                            val origMaxAtten = therm.gainsDb.last()
                            val n = therm.pointCount
                            for (i in 0 until n) {
                                val frac = if (origMaxAtten < -0.1) {
                                    (therm.gainsDb[i] / origMaxAtten).coerceIn(0.0, 1.0)
                                } else {
                                    val t = if (n > 1) i.toDouble() / (n - 1).toDouble() else 1.0
                                    t * t
                                }
                                val db = newMaxAttenDb * frac
                                val linear = (Q23_UNITY * 10.0.pow(db / 20.0)).roundToInt().coerceIn(1, Q23_UNITY)
                                queueWord(cspl.blockIndex, therm.gainStartWordOffset + i, linear)
                            }
                            applied++
                            notes += "CSPL Thermal Limit -> ${"%.1f".format(java.util.Locale.US, newMaxAttenDb)} dB"
                        }

                        SP_WORD_THERMAL_FLAG -> {
                            val enable = value != 0L
                            val n = therm.pointCount
                            if (!enable) {
                                for (i in 0 until n) {
                                    queueWord(cspl.blockIndex, therm.gainStartWordOffset + i, Q23_UNITY)
                                }
                                applied++
                                notes += "CSPL Thermal Protection -> BYPASS (0 dB)"
                            }
                        }
                    }
                }

                op.kind == AmpBinaryOpKind.SET_DSP_PARAM && op.key.startsWith("ls:$POOL_CSPL_SP:word:") -> {
                    val excur = cspl?.excursionModel ?: continue
                    val wordId = op.key.substringAfter("word:").toIntOrNull() ?: continue
                    val rawQ20 = op.intValue ?: continue
                    if (wordId != SP_WORD_XMAX) continue

                    val newXmaxMm = (rawQ20 / Q20_SCALE).coerceIn(0.15, 2.00)
                    val scale = (newXmaxMm / excur.xmaxMm.coerceAtLeast(0.05)).coerceIn(0.2, 4.0)
                    val blk = wmdr.blocks.firstOrNull { it.index == cspl.blockIndex } ?: continue
                    val stockWords = CirrusWmfwCodec.unpackHalo24(workingBytes, blk.payloadOffset, blk.lengthBytes)

                    queueWord(
                        cspl.blockIndex,
                        excur.xmaxWordOffset,
                        (newXmaxMm * Q23_SCALE).roundToInt().coerceIn(1, Q23_UNITY),
                    )
                    excur.xmaxGainWordOffset?.let { off ->
                        if (off in stockWords.indices) {
                            queueWord(cspl.blockIndex, off, (stockWords[off] * scale).roundToInt().coerceIn(1, Q23_UNITY))
                        }
                    }
                    excur.excurLimThr1WordOffset?.let { off ->
                        if (off in stockWords.indices) {
                            queueWord(cspl.blockIndex, off, (stockWords[off] * scale).roundToInt().coerceIn(1, Q23_UNITY))
                        }
                    }
                    excur.excurLimThr2WordOffset?.let { off ->
                        if (off in stockWords.indices) {
                            queueWord(cspl.blockIndex, off, (stockWords[off] * scale).roundToInt().coerceIn(1, Q23_UNITY))
                        }
                    }
                    excur.excurAdaptRefWordOffset?.let { off ->
                        if (off in stockWords.indices) {
                            queueWord(cspl.blockIndex, off, (stockWords[off] * scale).roundToInt().coerceIn(1, Q23_UNITY))
                        }
                    }
                    applied++
                    notes += "CSPL Xmax -> ${"%.2f".format(java.util.Locale.US, newXmaxMm)} mm"
                }
            }
        }

        // Write back each modified Halo24 quad block losslessly
        for ((blockIdx, wordUpdates) in updatesByBlock) {
            val blk = wmdr.blocks.firstOrNull { it.index == blockIdx } ?: continue
            val words = CirrusWmfwCodec.unpackHalo24(workingBytes, blk.payloadOffset, blk.lengthBytes)
            for ((wIdx, wVal) in wordUpdates) {
                if (wIdx in words.indices) {
                    words[wIdx] = wVal and 0xFF_FFFF
                }
            }
            val quads = words.size / 4
            for (q in 0 until quads) {
                val base = q * 4
                CirrusWmfwCodec.packHalo24Quad(
                    words[base],
                    words[base + 1],
                    words[base + 2],
                    words[base + 3],
                    workingBytes,
                    blk.payloadOffset + q * 12,
                )
            }
        }

        return applied to notes
    }

    private fun stepCsplOpcode(words: IntArray, p: Int, baseOp: Int): Int? {
        if (baseOp == 0x12) {
            if (p + 3 >= words.size) return null
            val taps = words[p + 3]
            if (taps !in 1..1024) return null
            return 4 + taps
        }
        if (baseOp == 0x2c) {
            if (p + 4 >= words.size) return null
            val n1 = words[p + 3]
            if (n1 !in 1..64 || p + 4 + n1 >= words.size) return null
            val n2 = words[p + 4 + n1]
            if (n2 !in 1..64) return null
            return 5 + n1 + n2
        }
        if (baseOp == 0x3c) {
            var q = p + 49
            if (q >= words.size) return null
            for (t in 0 until 6) {
                if (q >= words.size) return null
                val len = words[q]
                if (len !in 0..128) return null
                q += 1 + len
            }
            return (q + 18) - p
        }
        return CSPL_FIXED_OP_LENGTHS[baseOp]
    }

    private fun isPartOfCrossoverPair(
        ops: List<CsplVmInstruction>,
        idx: Int,
        words: IntArray,
    ): Boolean {
        val cur = ops[idx]
        val w0 = words[cur.wordOffset + 3]
        val w1 = words[cur.wordOffset + 4]
        if (w0 == 0 && w1 == 0) return false
        // In CSPL Linkwitz-Riley 4th-order crossovers, 4 consecutive 0x03 instructions share identical (a1, a2):
        // [HPF1, HPF2, LPF1, LPF2]
        var samePoles = 0
        for (d in -3..3) {
            val j = idx + d
            if (j !in ops.indices || j == idx) continue
            val other = ops[j]
            if (other.baseOpcode == 0x03 && other.wordOffset + 5 < words.size) {
                if (words[other.wordOffset + 3] == w0 && words[other.wordOffset + 4] == w1) {
                    samePoles++
                }
            }
        }
        return samePoles >= 2
    }

    private fun isBypassCsplBiquad(words: IntArray, coeffOff: Int): Boolean =
        words[coeffOff] == 0 &&
            words[coeffOff + 1] == 0 &&
            words[coeffOff + 2] == Q23_UNITY &&
            words[coeffOff + 3] == 0 &&
            words[coeffOff + 4] == 0

    internal fun decodeCsplBiquad(
        words: IntArray,
        coeffOff: Int,
        slotIndex: Int,
        sampleRateHz: Int,
    ): AmpBiquadBand? {
        if (coeffOff + 4 >= words.size) return null
        if (isBypassCsplBiquad(words, coeffOff)) {
            return AmpBiquadBand(
                slotIndex = slotIndex,
                channelBank = 0,
                filterType = AmpFilterType.PEAKING,
                bypassed = true,
                frequencyHz = 1000.0,
                q = 0.707,
                gainDb = 0.0,
                passbandGainDb = 0.0,
                b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0,
            )
        }
        val a1 = signExtend24(words[coeffOff]) / Q22_SCALE
        val a2 = signExtend24(words[coeffOff + 1]) / Q23_SCALE
        val b0 = signExtend24(words[coeffOff + 2]) / Q23_SCALE
        val b1 = signExtend24(words[coeffOff + 3]) / Q22_SCALE
        val b2 = signExtend24(words[coeffOff + 4]) / Q23_SCALE
        return buildBandFromNormalizedCoeffs(slotIndex, b0, b1, b2, a1, a2, sampleRateHz)
    }

    internal fun encodeCsplBiquad(
        filterType: AmpFilterType,
        frequencyHz: Double,
        q: Double,
        gainDb: Double,
        sampleRateHz: Int = 48000,
    ): IntArray {
        if (filterType == AmpFilterType.BYPASS) {
            return intArrayOf(0, 0, Q23_UNITY, 0, 0)
        }
        val (b0, b1, b2, a1, a2) = synthesizeNormalizedRbj(filterType, frequencyHz, q, gainDb, sampleRateHz)
        // CSPL 0x03 uses Q1.23 for b0/b2/a2 and Q2.22 for b1/a1.
        // For peaking/shelf boosts where |b0| or |b2| exceeds 1.0, clamp cleanly to Q1.23 rails.
        return intArrayOf(
            toS24(a1, Q22_SCALE),
            toS24(a2, Q23_SCALE),
            toS24(b0, Q23_SCALE),
            toS24(b1, Q22_SCALE),
            toS24(b2, Q23_SCALE),
        )
    }

    private fun decodePeq10Bands(
        words: IntArray,
        startWord: Int,
        bandCount: Int,
        sampleRateHz: Int,
    ): List<AmpBiquadBand>? {
        val out = mutableListOf<AmpBiquadBand>()
        for (idx in 0 until bandCount) {
            val off = startWord + idx * 5
            if (off + 4 >= words.size) return null
            val isBypass = words[off] == Q20_UNITY &&
                words[off + 1] == 0 &&
                words[off + 2] == 0 &&
                words[off + 3] == 0 &&
                words[off + 4] == 0
            if (isBypass) {
                out += AmpBiquadBand(
                    slotIndex = idx,
                    channelBank = 0,
                    filterType = AmpFilterType.PEAKING,
                    bypassed = true,
                    frequencyHz = 1000.0,
                    q = 0.707,
                    gainDb = 0.0,
                    passbandGainDb = 0.0,
                    b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0,
                )
            } else {
                // CS35L56 PEQ10 Q4.20 layout: [b0, b1, b2, -a1, -a2]
                val b0 = signExtend24(words[off]) / Q20_SCALE
                val b1 = signExtend24(words[off + 1]) / Q20_SCALE
                val b2 = signExtend24(words[off + 2]) / Q20_SCALE
                val a1 = -signExtend24(words[off + 3]) / Q20_SCALE
                val a2 = -signExtend24(words[off + 4]) / Q20_SCALE
                val band = buildBandFromNormalizedCoeffs(idx, b0, b1, b2, a1, a2, sampleRateHz) ?: return null
                out += band
            }
        }
        return out
    }

    internal fun encodePeq10Biquad(
        filterType: AmpFilterType,
        frequencyHz: Double,
        q: Double,
        gainDb: Double,
        sampleRateHz: Int = 48000,
    ): IntArray {
        if (filterType == AmpFilterType.BYPASS) {
            return intArrayOf(Q20_UNITY, 0, 0, 0, 0)
        }
        val (b0, b1, b2, a1, a2) = synthesizeNormalizedRbj(filterType, frequencyHz, q, gainDb, sampleRateHz)
        return intArrayOf(
            toS24(b0, Q20_SCALE),
            toS24(b1, Q20_SCALE),
            toS24(b2, Q20_SCALE),
            toS24(-a1, Q20_SCALE),
            toS24(-a2, Q20_SCALE),
        )
    }

    private fun buildBandFromNormalizedCoeffs(
        slotIndex: Int,
        b0: Double,
        b1: Double,
        b2: Double,
        a1: Double,
        a2: Double,
        sampleRateHz: Int,
    ): AmpBiquadBand? {
        if (abs(a2) >= 1.0 || abs(a1) >= 1.0 + a2 + 1e-4) return null
        val bypassed = abs(b0 - 1.0) < 1e-3 &&
            abs(b1) < 1e-3 && abs(b2) < 1e-3 &&
            abs(a1) < 1e-3 && abs(a2) < 1e-3
        if (bypassed) {
            return AmpBiquadBand(
                slotIndex = slotIndex,
                channelBank = 0,
                filterType = AmpFilterType.PEAKING,
                bypassed = true,
                frequencyHz = 1000.0,
                q = 0.707,
                gainDb = 0.0,
                passbandGainDb = 0.0,
                b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0,
            )
        }

        val fs = sampleRateHz.toDouble()
        val dcMag = abs((b0 + b1 + b2) / (1.0 + a1 + a2).coerceAtLeast(1e-9))
        val nyqMag = abs((b0 - b1 + b2) / (1.0 - a1 + a2).coerceAtLeast(1e-9))
        val dcDb = 20.0 * log10(dcMag.coerceAtLeast(1e-6))
        val nyqDb = 20.0 * log10(nyqMag.coerceAtLeast(1e-6))

        val isHpfZeros = b0 > 0.05 &&
            abs(b2 - b0) < 0.03 * b0 &&
            abs(b1 + 2.0 * b0) < 0.03 * b0
        val isLpfZeros = b0 > 0.0 &&
            abs(b2 - b0) < 0.03 * b0.coerceAtLeast(1e-4) &&
            abs(b1 - 2.0 * b0) < 0.03 * b0.coerceAtLeast(1e-4)

        val filterType = when {
            isHpfZeros || (dcDb < -12.0 && nyqDb > -3.0 && abs(b2 - b0) < 0.05) -> AmpFilterType.HPF
            isLpfZeros || (nyqDb < -12.0 && dcDb > -3.0 && abs(b2 - b0) < 0.05) -> AmpFilterType.LPF
            abs(dcDb) > 0.6 && abs(nyqDb) < 0.6 -> AmpFilterType.LOW_SHELF
            abs(nyqDb) > 0.6 && abs(dcDb) < 0.6 -> AmpFilterType.HIGH_SHELF
            else -> AmpFilterType.PEAKING
        }

        var freqHz = 1000.0
        var q = 0.707
        var gainDb = 0.0

        when (filterType) {
            AmpFilterType.HPF, AmpFilterType.LPF -> {
                val cw = (-a1 / (1.0 + a2)).coerceIn(-1.0, 1.0)
                val w0 = acos(cw)
                freqHz = (w0 * fs / (2.0 * PI)).coerceIn(10.0, fs * 0.49)
                val alpha = ((1.0 - a2) / (1.0 + a2).coerceAtLeast(1e-9)).coerceAtLeast(1e-6)
                q = (sin(w0) / (2.0 * alpha)).coerceIn(0.1, 20.0)
            }
            AmpFilterType.PEAKING -> {
                val cw = (-a1 / (1.0 + a2)).coerceIn(-1.0, 1.0)
                val w0 = acos(cw)
                freqHz = (w0 * fs / (2.0 * PI)).coerceIn(10.0, fs * 0.49)
                val aSq = ((b0 - b2) / (1.0 - a2).coerceAtLeast(1e-9)).coerceAtLeast(1e-6)
                gainDb = (20.0 * log10(aSq)).coerceIn(-24.0, 24.0)
                val a = sqrt(aSq)
                val alpha = (a * (1.0 - a2) / (1.0 + a2).coerceAtLeast(1e-9)).coerceAtLeast(1e-6)
                q = (sin(w0) / (2.0 * alpha)).coerceIn(0.1, 20.0)
            }
            AmpFilterType.LOW_SHELF, AmpFilterType.HIGH_SHELF -> {
                gainDb = (if (filterType == AmpFilterType.LOW_SHELF) dcDb else nyqDb).coerceIn(-24.0, 24.0)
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
            channelBank = 0,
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

    private data class BqCoeffs(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    private fun synthesizeNormalizedRbj(
        filterType: AmpFilterType,
        frequencyHz: Double,
        q: Double,
        gainDb: Double,
        sampleRateHz: Int,
    ): BqCoeffs {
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
            AmpFilterType.BYPASS -> return BqCoeffs(1.0, 0.0, 0.0, 0.0, 0.0)
        }
        return BqCoeffs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    private fun deriveChannelScenarioTag(deployGroup: String?, fileName: String): String {
        return when (CirrusControlCatalog.channelRoleFromPrefix(null, deployGroup, fileName)) {
            com.nlsound.core.smartpa.model.AmpChannelRole.MAIN_BOTTOM -> "channel_bottom"
            com.nlsound.core.smartpa.model.AmpChannelRole.EARPIECE_TOP -> "channel_top"
            com.nlsound.core.smartpa.model.AmpChannelRole.LEFT -> "channel_left"
            com.nlsound.core.smartpa.model.AmpChannelRole.RIGHT -> "channel_right"
            else -> "default"
        }
    }

    private fun parseSpecKv(spec: String): Map<String, String> =
        spec.split(';').mapNotNull { seg ->
            val eq = seg.indexOf('=')
            if (eq > 0) seg.substring(0, eq).trim() to seg.substring(eq + 1).trim() else null
        }.toMap()

    private fun signExtend24(word: Int): Int {
        val v = word and 0xFF_FFFF
        return if ((v and 0x80_0000) != 0) v or -0x100_0000 else v
    }

    private fun toS24(value: Double, scale: Double): Int {
        val raw = (value * scale).roundToInt().coerceIn(-0x80_0000, 0x7F_FFFF)
        return raw and 0xFF_FFFF
    }
}
