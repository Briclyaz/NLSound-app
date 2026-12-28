package com.nlsound.core.smartpa.codec.awinic

import com.nlsound.core.smartpa.model.AmpFilterType
import com.nlsound.core.smartpa.model.AmpPostEffectBass
import com.nlsound.core.smartpa.model.AmpPostEffectDrc
import com.nlsound.core.smartpa.model.AmpPostEffectEq
import com.nlsound.core.smartpa.model.AmpPostEffectEqSlot
import com.nlsound.core.smartpa.model.AmpPostEffectLimiter
import com.nlsound.core.smartpa.model.AmpPostEffectMbdrc
import com.nlsound.core.smartpa.model.AmpPostEffectMbdrcBand
import com.nlsound.core.smartpa.model.AmpPostEffectPhase
import com.nlsound.core.smartpa.model.AmpPostEffectPhaseSlot
import com.nlsound.core.smartpa.model.AmpPostEffectProfile
import com.nlsound.core.smartpa.model.AmpPostEffectSubToggle
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation

/**
 * Pure-JVM zero-hardcode TLV parser and patcher for Awinic SKTune v6/v7
 * secondary post-effect DSP payloads (`afe_aw_rx_module` / `0x10013D02`).
 * Walks the 20-byte TLV sub-module chain starting at `0x0328`, parses
 * MBDRC (`mod_id=1`), Limiter (`2`), DRC (`10`), Bass/VirtualBass (`12`/`6`),
 * Post-PEQ (`0`/`8`), All-Pass Phase (`9`), and extra sub-module toggles,
 * and recalculates both inner `0xB0` signed-byte sum and outer `0x78` CRC-8/MAXIM.
 */
object AwinicSktunePostEffectCodec {

    private const val DATA_SIZE_OFFSET = 0x70
    private const val DATA_OFFSET = 0xB0
    private const val DATA_CRC_OFFSET = 0x78
    private const val INNER_SUM_BODY_OFFSET = 0xB4
    private const val SAMPLE_RATE_OFFSET = 0x2F0
    private const val TLV_START_OFFSET = 0x0328
    private const val TLV_HEADER_SIZE = 20
    private const val ENTRY_SIZE_BYTES = 24
    private const val DEFAULT_SAMPLE_RATE_HZ = 48_000

    private val VALID_ORDERS = setOf(6, 12, 18, 24)

    private data class TlvBlock(
        val modId: Int,
        val seq: Int,
        val headerOff: Int,
        val bodyOff: Int,
        val bodySz: Int,
    )

    fun detectAndParse(
        bytes: ByteArray,
        sourcePath: String,
        poolKey: String,
        scenarioTag: String = "default",
        isServiceOrTest: Boolean = false,
        moduleToggleId: String? = null,
    ): AmpPostEffectProfile? {
        if (!AwinicSktuneV6Codec.isValidSktuneV6Envelope(bytes)) return null
        val dataSize = readU32Le(bytes, DATA_SIZE_OFFSET)
        val dataEnd = DATA_OFFSET + dataSize
        if (dataEnd > bytes.size || TLV_START_OFFSET + TLV_HEADER_SIZE > dataEnd) return null

        val blocks = walkTlvChain(bytes, dataEnd) ?: return null
        if (blocks.size < 2) return null

        val sampleRateHz = readS32Le(bytes, SAMPLE_RATE_OFFSET)
            .takeIf { it in 8_000..192_000 } ?: DEFAULT_SAMPLE_RATE_HZ

        var mbdrc: AmpPostEffectMbdrc? = null
        var limiter: AmpPostEffectLimiter? = null
        var drc: AmpPostEffectDrc? = null
        var vbBlock: TlvBlock? = null
        var subBlock: TlvBlock? = null
        val eqBlocks = mutableListOf<AmpPostEffectEq>()
        var phase: AmpPostEffectPhase? = null
        val extraSubToggles = mutableListOf<AmpPostEffectSubToggle>()

        for (b in blocks) {
            when (b.modId) {
                1 -> mbdrc = parseMbdrc(bytes, b) ?: mbdrc
                2 -> limiter = parseLimiter(bytes, b) ?: limiter
                10 -> drc = parseDrc(bytes, b) ?: drc
                12 -> vbBlock = b
                6 -> subBlock = b
                0 -> parsePostEq(bytes, b, labelKey = "post_eq_1", ch0Rel = 0x03C, ch1Rel = 0x194, slotsPerCh = 12)
                    ?.let { eqBlocks += it }
                8 -> parsePostEq(bytes, b, labelKey = "post_eq_2", ch0Rel = 0x02C, ch1Rel = 0x114, slotsPerCh = 8)
                    ?.let { eqBlocks += it }
                9 -> phase = parsePhase(bytes, b) ?: phase
                else -> {
                    val en = readS32Le(bytes, b.bodyOff)
                    if (en in 0..1) {
                        val label = when (b.modId) {
                            3 -> "pre_gain"
                            7 -> "stereo_widener"
                            13 -> "sidechain_drc"
                            14 -> "dynamic_eq"
                            else -> "module_${b.modId}"
                        }
                        extraSubToggles += AmpPostEffectSubToggle(
                            modId = b.modId,
                            labelKey = label,
                            enableOff = b.bodyOff,
                            enabled = en != 0,
                            bodySize = b.bodySz,
                        )
                    }
                }
            }
        }

        val bass = parseBass(bytes, vbBlock, subBlock)
        if (mbdrc == null && limiter == null && drc == null && bass == null && eqBlocks.isEmpty() && phase == null) {
            return null
        }

        return AmpPostEffectProfile(
            sourceId = "awinic_pe:$sourcePath:$poolKey",
            sourcePath = sourcePath,
            poolKey = poolKey,
            scenarioTag = scenarioTag,
            isServiceOrTest = isServiceOrTest,
            moduleToggleId = moduleToggleId,
            sampleRateHz = sampleRateHz,
            mbdrc = mbdrc,
            limiter = limiter,
            drc = drc,
            bass = bass,
            eqBlocks = eqBlocks,
            phase = phase,
            extraSubToggles = extraSubToggles,
        )
    }

    fun applyOperation(
        stockPayload: ByteArray,
        op: AmpBinaryOperation,
    ): ByteArray? {
        if (!op.enabled) return null
        if (!AwinicSktuneV6Codec.isValidSktuneV6Envelope(stockPayload)) return null
        if (op.kind != AmpBinaryOpKind.SET_DSP_PARAM && op.kind != AmpBinaryOpKind.SET_COEFF_BLOCK) return null

        val dataSize = readU32Le(stockPayload, DATA_SIZE_OFFSET)
        val dataEnd = DATA_OFFSET + dataSize
        val parts = op.key.trim().split(':')
        if (parts.size < 3) return null
        val prefix = parts[0]
        val patched = stockPayload.copyOf()

        val ok = when (prefix) {
            "pe_u32" -> {
                val value = op.intValue?.toInt() ?: return null
                val offsets = parseOffsets(parts[2]) ?: return null
                var wrote = false
                for (off in offsets) {
                    if (off in TLV_START_OFFSET..(dataEnd - 4)) {
                        writeS32Le(patched, off, value)
                        wrote = true
                    }
                }
                wrote
            }

            "pe_f32" -> {
                val fVal = op.floatValue?.toFloat()
                    ?: op.intValue?.let { Float.fromBits(it.toInt()) }
                    ?: return null
                if (!fVal.isFinite()) return null
                val offsets = parseOffsets(parts[2]) ?: return null
                var wrote = false
                for (off in offsets) {
                    if (off in TLV_START_OFFSET..(dataEnd - 4)) {
                        writeF32Le(patched, off, fVal)
                        wrote = true
                    }
                }
                wrote
            }

            "pe_bq" -> {
                val entryOff = parts[2].toIntOrNull() ?: return null
                if (entryOff !in TLV_START_OFFSET..(dataEnd - ENTRY_SIZE_BYTES)) return null
                val spec = op.bytesHex ?: return null
                val kv = spec.split(';').mapNotNull { seg ->
                    val eq = seg.indexOf('=')
                    if (eq > 0) seg.substring(0, eq) to seg.substring(eq + 1) else null
                }.toMap()
                val rawType = kv["type"].orEmpty()
                val isAllPass = rawType.equals("ALL_PASS", ignoreCase = true)
                val filterType = if (isAllPass) AmpFilterType.BYPASS else {
                    runCatching { AmpFilterType.valueOf(rawType) }.getOrNull() ?: AmpFilterType.PEAKING
                }
                val bypass = kv["bypass"] == "1" || (!isAllPass && filterType == AmpFilterType.BYPASS)
                val freqHz = (kv["freq"]?.toDoubleOrNull() ?: 1000.0).coerceIn(20.0, 24_000.0).toFloat()
                val gainDb = (kv["gain"]?.toDoubleOrNull() ?: 0.0).coerceIn(-30.0, 30.0).toFloat()
                val q = (kv["q"]?.toDoubleOrNull() ?: 0.707).coerceIn(0.1, 25.0).toFloat()
                val existingOrder = readS32Le(patched, entryOff + 20)
                val order = if (existingOrder in VALID_ORDERS) existingOrder else 12
                val typeCode = if (isAllPass) 5 else filterTypeToCode(filterType)
                writeS32Le(patched, entryOff, if (bypass) 0 else 1)
                writeS32Le(patched, entryOff + 4, typeCode)
                writeF32Le(patched, entryOff + 8, freqHz)
                writeF32Le(patched, entryOff + 12, gainDb)
                writeF32Le(patched, entryOff + 16, q)
                writeS32Le(patched, entryOff + 20, order)
                true
            }

            else -> false
        }
        if (!ok) return null

        val sum = AwinicSktuneV6Codec.computeSignedByteSum(patched, INNER_SUM_BODY_OFFSET, dataEnd)
        writeS32Le(patched, DATA_OFFSET, sum)
        val crc8 = AwinicAcfCodec.crc8Maxim(patched, DATA_OFFSET, dataSize)
        writeS32Le(patched, DATA_CRC_OFFSET, crc8)
        return if (AwinicSktuneV6Codec.isValidSktuneV6Envelope(patched)) patched else null
    }

    private fun walkTlvChain(bytes: ByteArray, dataEnd: Int): List<TlvBlock>? {
        val out = mutableListOf<TlvBlock>()
        var off = TLV_START_OFFSET
        while (off + TLV_HEADER_SIZE <= dataEnd) {
            val modId = readU32Le(bytes, off)
            val seq = readU32Le(bytes, off + 4)
            val f2 = readU32Le(bytes, off + 8)
            val f3 = readU32Le(bytes, off + 12)
            val bodySz = readU32Le(bytes, off + 16)
            if (bodySz <= 0 || bodySz % 4 != 0 || f2 != 0 || f3 != 0) break
            val bodyOff = off + TLV_HEADER_SIZE
            if (bodyOff + bodySz > bytes.size || bodyOff + bodySz > dataEnd + 8) break
            out += TlvBlock(modId, seq, off, bodyOff, bodySz)
            off = bodyOff + bodySz
        }
        return if (out.size >= 2 && off in (dataEnd - 8)..(dataEnd + 8)) out else null
    }

    private fun parseMbdrc(bytes: ByteArray, b: TlvBlock): AmpPostEffectMbdrc? {
        if (b.bodySz < 0x430) return null
        val en = readS32Le(bytes, b.bodyOff)
        if (en !in 0..1) return null
        val ch0 = b.bodyOff + 0x008
        val ch1 = b.bodyOff + 0x224
        val bandCountOffL = ch0 + 0x008
        val bandCountOffR = ch1 + 0x008
        val bandCount = readS32Le(bytes, bandCountOffL).coerceIn(1, 5)
        val xoverOffsetsL = List(4) { i -> ch0 + 0x00C + i * 4 }
        val xoverOffsetsR = List(4) { i -> ch1 + 0x00C + i * 4 }
        val xovers = xoverOffsetsL.map { readF32Le(bytes, it).toDouble() }
        if (xovers.any { !it.isFinite() || it !in 20.0..22_000.0 }) return null

        val bands = List(5) { idx ->
            val boL = ch0 + 0x050 + idx * 0x5C
            val boR = ch1 + 0x050 + idx * 0x5C
            val inOffL = List(7) { k -> boL + 0x24 + k * 4 }
            val outOffL = List(7) { k -> boL + 0x40 + k * 4 }
            val inOffR = List(7) { k -> boR + 0x24 + k * 4 }
            val outOffR = List(7) { k -> boR + 0x40 + k * 4 }
            AmpPostEffectMbdrcBand(
                index = idx,
                bandEnOff = boL,
                bandEnOffR = boR,
                enabled = readS32Le(bytes, boL) != 0,
                attackOff = boL + 0x0C,
                attackOffR = boR + 0x0C,
                attackMs = readF32Le(bytes, boL + 0x0C).toDouble(),
                releaseOff = boL + 0x10,
                releaseOffR = boR + 0x10,
                releaseMs = readF32Le(bytes, boL + 0x10).toDouble(),
                inDbOffsetsL = inOffL,
                outDbOffsetsL = outOffL,
                inDbOffsetsR = inOffR,
                outDbOffsetsR = outOffR,
                inDb = inOffL.map { readF32Le(bytes, it).toDouble() },
                outDb = outOffL.map { readF32Le(bytes, it).toDouble() },
            )
        }
        return AmpPostEffectMbdrc(
            modId = b.modId,
            enableOff = b.bodyOff,
            enabled = en != 0,
            bandCountOffL = bandCountOffL,
            bandCountOffR = bandCountOffR,
            bandCount = bandCount,
            xoverOffsetsL = xoverOffsetsL,
            xoverOffsetsR = xoverOffsetsR,
            xoverFreqsHz = xovers,
            bands = bands,
        )
    }

    private fun parseLimiter(bytes: ByteArray, b: TlvBlock): AmpPostEffectLimiter? {
        if (b.bodySz < 0x48) return null
        val en = readS32Le(bytes, b.bodyOff)
        if (en !in 0..1) return null
        val ch0 = b.bodyOff + 0x008
        val ch1 = b.bodyOff + 0x028
        val thr = readF32Le(bytes, ch0 + 0x08).toDouble()
        if (!thr.isFinite() || thr !in -30.0..0.0) return null
        return AmpPostEffectLimiter(
            modId = b.modId,
            enableOff = b.bodyOff,
            enabled = en != 0,
            thrOffL = ch0 + 0x08,
            thrOffR = ch1 + 0x08,
            thresholdDb = thr,
            attackOffL = ch0 + 0x10,
            attackOffR = ch1 + 0x10,
            attackMs = readF32Le(bytes, ch0 + 0x10).toDouble(),
            releaseOffL = ch0 + 0x14,
            releaseOffR = ch1 + 0x14,
            releaseMs = readF32Le(bytes, ch0 + 0x14).toDouble(),
        )
    }

    private fun parseDrc(bytes: ByteArray, b: TlvBlock): AmpPostEffectDrc? {
        if (b.bodySz < 0x110) return null
        val en = readS32Le(bytes, b.bodyOff)
        if (en !in 0..1) return null
        val ch0 = b.bodyOff + 0x00C
        val ch1 = b.bodyOff + 0x090
        val ratio = readF32Le(bytes, ch0 + 0x1C).toDouble()
        val thr = readF32Le(bytes, ch0 + 0x24).toDouble()
        if (!ratio.isFinite() || ratio !in 1.0..20.0) return null
        if (!thr.isFinite() || thr !in -60.0..0.0) return null
        return AmpPostEffectDrc(
            modId = b.modId,
            enableOff = b.bodyOff,
            enabled = en != 0,
            makeupOffL = ch0 + 0x18,
            makeupOffR = ch1 + 0x18,
            makeupDb = readF32Le(bytes, ch0 + 0x18).toDouble(),
            ratioOffsetsL = listOf(ch0 + 0x1C, ch0 + 0x20),
            ratioOffsetsR = listOf(ch1 + 0x1C, ch1 + 0x20),
            ratio = ratio,
            thrOffsetsL = listOf(ch0 + 0x24, ch0 + 0x28),
            thrOffsetsR = listOf(ch1 + 0x24, ch1 + 0x28),
            thresholdDb = thr,
            attackOffL = ch0 + 0x30,
            attackOffR = ch1 + 0x30,
            attackMs = readF32Le(bytes, ch0 + 0x30).toDouble(),
            releaseOffL = ch0 + 0x38,
            releaseOffR = ch1 + 0x38,
            releaseMs = readF32Le(bytes, ch0 + 0x38).toDouble(),
        )
    }

    private fun parseBass(bytes: ByteArray, vb: TlvBlock?, sub: TlvBlock?): AmpPostEffectBass? {
        if (vb == null && sub == null) return null
        val hasVb = vb != null && vb.bodySz >= 0x144 && readS32Le(bytes, vb.bodyOff) in 0..1
        val hasSub = sub != null && sub.bodySz >= 0x30 && readS32Le(bytes, sub.bodyOff) in 0..1
        if (!hasVb && !hasSub) return null

        val vbOff = if (hasVb) vb!!.bodyOff else -1
        val subOff = if (hasSub) sub!!.bodyOff else -1
        return AmpPostEffectBass(
            vbModId = if (hasVb) vb!!.modId else null,
            vbEnableOff = if (hasVb) vbOff else null,
            vbEnabled = hasVb && readS32Le(bytes, vbOff) != 0,
            vbCutoffOff = if (hasVb) vbOff + 0x064 else null,
            vbCutoffHz = if (hasVb) readF32Le(bytes, vbOff + 0x064).toDouble().coerceIn(20.0, 500.0) else 100.0,
            vbSubCutoffOffsets = if (hasVb) listOf(vbOff + 0x0D4, vbOff + 0x0EC, vbOff + 0x104) else emptyList(),
            vbSubCutoffHz = if (hasVb) readF32Le(bytes, vbOff + 0x0D4).toDouble().coerceIn(20.0, 300.0) else 65.0,
            vbBoost1FreqOff = if (hasVb) vbOff + 0x11C else null,
            vbBoost1GainOff = if (hasVb) vbOff + 0x120 else null,
            vbBoost1FreqHz = if (hasVb) readF32Le(bytes, vbOff + 0x11C).toDouble().coerceIn(20.0, 1000.0) else 180.0,
            vbBoost1GainDb = if (hasVb) readF32Le(bytes, vbOff + 0x120).toDouble().coerceIn(-12.0, 18.0) else 0.0,
            vbBoost2FreqOff = if (hasVb) vbOff + 0x134 else null,
            vbBoost2GainOff = if (hasVb) vbOff + 0x138 else null,
            vbBoost2FreqHz = if (hasVb) readF32Le(bytes, vbOff + 0x134).toDouble().coerceIn(20.0, 2000.0) else 400.0,
            vbBoost2GainDb = if (hasVb) readF32Le(bytes, vbOff + 0x138).toDouble().coerceIn(-12.0, 18.0) else 0.0,
            subModId = if (hasSub) sub!!.modId else null,
            subEnableOff = if (hasSub) subOff else null,
            subEnabled = hasSub && readS32Le(bytes, subOff) != 0,
            subGainOffL = if (hasSub) subOff + 0x01C else null,
            subGainOffR = if (hasSub) subOff + 0x020 else null,
            subGainDb = if (hasSub) readF32Le(bytes, subOff + 0x01C).toDouble().coerceIn(-12.0, 18.0) else 0.0,
            subCutoffOff = if (hasSub) subOff + 0x024 else null,
            subCutoffHz = if (hasSub) readF32Le(bytes, subOff + 0x024).toDouble().coerceIn(20.0, 500.0) else 100.0,
        )
    }

    private fun parsePostEq(
        bytes: ByteArray,
        b: TlvBlock,
        labelKey: String,
        ch0Rel: Int,
        ch1Rel: Int,
        slotsPerCh: Int,
    ): AmpPostEffectEq? {
        if (b.bodySz < ch1Rel + slotsPerCh * ENTRY_SIZE_BYTES) return null
        val en = readS32Le(bytes, b.bodyOff)
        if (en !in 0..1) return null
        val slots = mutableListOf<AmpPostEffectEqSlot>()
        for ((ch, rel) in listOf(0 to ch0Rel, 1 to ch1Rel)) {
            for (k in 0 until slotsPerCh) {
                val off = b.bodyOff + rel + k * ENTRY_SIZE_BYTES
                if (off + ENTRY_SIZE_BYTES > b.bodyOff + b.bodySz) break
                val sEn = readU32Le(bytes, off)
                val typ = readU32Le(bytes, off + 4)
                val freq = readF32Le(bytes, off + 8).toDouble()
                val gain = readF32Le(bytes, off + 12).toDouble()
                val q = readF32Le(bytes, off + 16).toDouble()
                val order = readS32Le(bytes, off + 20)
                if (sEn !in 0..1 || typ !in 0..5 || order !in VALID_ORDERS) continue
                if (!freq.isFinite() || freq !in 20.0..24_000.0) continue
                if (!gain.isFinite() || gain !in -30.0..30.0) continue
                if (!q.isFinite() || q !in 0.1..25.0) continue
                if (typ == 5) continue // All-Pass placeholder inside Post-PEQ bank
                slots += AmpPostEffectEqSlot(
                    slotIndex = k,
                    channelBank = ch,
                    entryOff = off,
                    enabled = sEn != 0,
                    filterType = codeToFilterType(typ),
                    frequencyHz = freq,
                    gainDb = gain,
                    q = q,
                    order = order,
                )
            }
        }
        return if (slots.isNotEmpty()) {
            AmpPostEffectEq(
                modId = b.modId,
                labelKey = labelKey,
                enableOff = b.bodyOff,
                enabled = en != 0,
                slots = slots,
            )
        } else {
            null
        }
    }

    private fun parsePhase(bytes: ByteArray, b: TlvBlock): AmpPostEffectPhase? {
        if (b.bodySz < 0x12C) return null
        val en = readS32Le(bytes, b.bodyOff)
        if (en !in 0..1) return null
        val slots = mutableListOf<AmpPostEffectPhaseSlot>()
        for ((ch, rel) in listOf(0 to 0x008, 1 to 0x09C)) {
            for (k in 0 until 6) {
                val off = b.bodyOff + rel + k * ENTRY_SIZE_BYTES
                if (off + ENTRY_SIZE_BYTES > b.bodyOff + b.bodySz) break
                val sEn = readU32Le(bytes, off)
                val freq = readF32Le(bytes, off + 8).toDouble()
                val q = readF32Le(bytes, off + 16).toDouble()
                val order = readS32Le(bytes, off + 20)
                if (sEn !in 0..1 || !freq.isFinite() || freq !in 20.0..24_000.0) continue
                if (!q.isFinite() || q !in 0.1..25.0 || order !in VALID_ORDERS) continue
                slots += AmpPostEffectPhaseSlot(
                    slotIndex = k,
                    channelBank = ch,
                    entryOff = off,
                    enabled = sEn != 0,
                    frequencyHz = freq,
                    q = q,
                    order = order,
                )
            }
        }
        return if (slots.isNotEmpty()) {
            AmpPostEffectPhase(
                modId = b.modId,
                enableOff = b.bodyOff,
                enabled = en != 0,
                slots = slots,
            )
        } else {
            null
        }
    }

    private fun parseOffsets(raw: String): List<Int>? {
        val list = raw.split(',').mapNotNull { it.trim().toIntOrNull() }
        return list.ifEmpty { null }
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
