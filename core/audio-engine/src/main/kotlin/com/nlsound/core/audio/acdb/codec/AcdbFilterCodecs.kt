package com.nlsound.core.audio.acdb.codec

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

// ============================================================================
// 1. AudioReach SPF MSIIR (MID 0x07001014)
//    - 0x08001020 / 0x08001A8A: PARAM_ID_MSIIR_TUNING_FILTER_ENABLE (_V2)
//    - 0x08001021 / 0x08001A8B: PARAM_ID_MSIIR_TUNING_FILTER_PREGAIN (_V2)
//    - 0x08001022 / 0x08001A8C: PARAM_ID_MSIIR_TUNING_FILTER_CONFIG_PARAMS (_V2)
// ============================================================================

@Serializable
data class MsiirChannelEnable(
    val channelMask: AcdbChannelMask,
    val enabled: Boolean,
)

@Serializable
data class MsiirEnableConfig(
    val entries: List<MsiirChannelEnable>,
    val isV2Param: Boolean = false,
) {
    fun withAllEnabled(enabled: Boolean): MsiirEnableConfig =
        copy(entries = entries.map { it.copy(enabled = enabled) })

    fun encode(): ByteArray = MsiirEnableCodec.encode(this)
}

object MsiirEnableCodec {
    fun decode(bytes: ByteArray, isV2Param: Boolean = false): MsiirEnableConfig {
        require(bytes.size >= 4) { "MSIIR_ENABLE payload too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nc = buf.int
        require(nc in 0..32) { "Invalid MSIIR_ENABLE channel config count=$nc" }
        val fixedMaskBytes: Int? = if (!isV2Param) {
            8
        } else if (nc > 0 && buf.remaining() == nc * 20) {
            16
        } else {
            null
        }
        val list = ArrayList<MsiirChannelEnable>(nc)
        for (i in 0 until nc) {
            val mask = if (!isV2Param) AcdbChannelMask.readV1(buf) else AcdbChannelMask.readV2(buf, fixedMaskBytes)
            require(buf.remaining() >= 4) { "Truncated MSIIR_ENABLE flag" }
            val en = buf.int != 0
            list += MsiirChannelEnable(mask, en)
        }
        require(!buf.hasRemaining()) { "Trailing bytes in MSIIR_ENABLE: ${buf.remaining()}" }
        return MsiirEnableConfig(list, isV2Param)
    }

    fun encode(config: MsiirEnableConfig): ByteArray {
        val total = 4 + config.entries.sumOf { it.channelMask.byteSize + 4 }
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.entries.size)
        for (e in config.entries) {
            e.channelMask.writeTo(buf)
            buf.putInt(if (e.enabled) 1 else 0)
        }
        return buf.array()
    }
}

@Serializable
data class MsiirChannelPregain(
    val channelMask: AcdbChannelMask,
    val pregainQ27: Int,
) {
    val pregainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(pregainQ27, AcdbDspFixedPoint.Q27_ONE)

    fun withPregainDb(db: Double): MsiirChannelPregain = copy(
        pregainQ27 = AcdbDspFixedPoint.dbToQLinear(db, AcdbDspFixedPoint.Q27_ONE),
    )
}

@Serializable
data class MsiirPregainConfig(
    val entries: List<MsiirChannelPregain>,
    val isV2Param: Boolean = false,
) {
    fun withAllPregainDb(db: Double): MsiirPregainConfig =
        copy(entries = entries.map { it.withPregainDb(db) })

    fun encode(): ByteArray = MsiirPregainCodec.encode(this)
}

object MsiirPregainCodec {
    fun decode(bytes: ByteArray, isV2Param: Boolean = false): MsiirPregainConfig {
        require(bytes.size >= 4) { "MSIIR_PREGAIN payload too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nc = buf.int
        require(nc in 0..32) { "Invalid MSIIR_PREGAIN channel config count=$nc" }
        val fixedMaskBytes: Int? = if (!isV2Param) {
            8
        } else if (nc > 0 && buf.remaining() == nc * 20) {
            16
        } else {
            null
        }
        val list = ArrayList<MsiirChannelPregain>(nc)
        for (i in 0 until nc) {
            val mask = if (!isV2Param) AcdbChannelMask.readV1(buf) else AcdbChannelMask.readV2(buf, fixedMaskBytes)
            require(buf.remaining() >= 4) { "Truncated MSIIR_PREGAIN value" }
            val gainQ27 = buf.int
            list += MsiirChannelPregain(mask, gainQ27)
        }
        require(!buf.hasRemaining()) { "Trailing bytes in MSIIR_PREGAIN: ${buf.remaining()}" }
        return MsiirPregainConfig(list, isV2Param)
    }

    fun encode(config: MsiirPregainConfig): ByteArray {
        val total = 4 + config.entries.sumOf { it.channelMask.byteSize + 4 }
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.entries.size)
        for (e in config.entries) {
            e.channelMask.writeTo(buf)
            buf.putInt(e.pregainQ27)
        }
        return buf.array()
    }
}

@Serializable
data class MsiirChannelFilterBank(
    val channelMask: AcdbChannelMask,
    val reservedFlag: UShort = 0u,
    val stages: List<QualcommFixedPointBiquad>,
) {
    fun normalizedStages(): List<NormalizedBiquad> = stages.map { it.toNormalized() }

    fun areAllStagesStable(margin: Double = 1e-6): Boolean =
        normalizedStages().all { it.isStable(margin) }

    fun evaluateFrequencyResponse(
        sampleRateHz: Int,
        pregainDb: Double = 0.0,
        pointCount: Int = 256,
    ): List<FrequencyResponsePoint> = BiquadDspMath.evaluateCascadeResponse(
        stages = normalizedStages(),
        sampleRateHz = sampleRateHz,
        pregainDb = pregainDb,
        frequenciesHz = BiquadDspMath.generateLogFrequencyGrid(sampleRateHz, pointCount),
    )

    fun withRbjSpecs(
        specs: List<RbjFilterSpec>,
        sampleRateHz: Int,
        preserveStageCount: Boolean = false,
    ): MsiirChannelFilterBank {
        val synthesized = specs.map { spec ->
            QualcommFixedPointBiquad.fromNormalized(BiquadDspMath.synthesizeRbj(spec, sampleRateHz))
        }
        val finalStages = if (preserveStageCount && stages.isNotEmpty()) {
            List(stages.size) { idx ->
                synthesized.getOrElse(idx) { QualcommFixedPointBiquad.UNITY_BYPASS_STAGE }
            }
        } else {
            synthesized.ifEmpty { listOf(QualcommFixedPointBiquad.UNITY_BYPASS_STAGE) }
        }
        return copy(stages = finalStages)
    }

    fun withFlatBypass(preserveStageCount: Boolean = true): MsiirChannelFilterBank {
        val count = if (preserveStageCount) stages.size.coerceAtLeast(1) else 1
        return copy(stages = List(count) { QualcommFixedPointBiquad.UNITY_BYPASS_STAGE })
    }
}

@Serializable
data class MsiirBiquadConfig(
    val channelBanks: List<MsiirChannelFilterBank>,
    val isV2Param: Boolean = false,
) {
    fun withFlatBypass(preserveStageCount: Boolean = true): MsiirBiquadConfig =
        copy(channelBanks = channelBanks.map { it.withFlatBypass(preserveStageCount) })

    fun encode(): ByteArray = MsiirBiquadCodec.encode(this)
}

object MsiirBiquadCodec {

    private fun shiftBytesWithAlign4(numStages: Int): Int {
        val raw = numStages * 2
        val rem = raw % 4
        return if (rem == 0) raw else raw + (4 - rem)
    }

    fun decode(bytes: ByteArray, isV2Param: Boolean = false): MsiirBiquadConfig {
        require(bytes.size >= 4) { "MSIIR_CONFIG_PARAMS payload too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nc = buf.int
        require(nc in 0..32) { "Invalid MSIIR_CONFIG_PARAMS channel count=$nc" }

        // Detect V2 128-bit fixed 16B mask vs V2 variable group mask by probing first entry if needed
        val useFixed16MaskForV2: Boolean = if (!isV2Param || nc == 0) {
            false
        } else {
            canParseWithMaskMode(bytes, nc, fixed16 = true)
        }

        val banks = ArrayList<MsiirChannelFilterBank>(nc)
        for (c in 0 until nc) {
            val mask = if (!isV2Param) {
                AcdbChannelMask.readV1(buf)
            } else {
                AcdbChannelMask.readV2(buf, if (useFixed16MaskForV2) 16 else null)
            }
            require(buf.remaining() >= 4) { "Truncated MSIIR stage header" }
            val reserved = buf.short.toUShort()
            val numStages = buf.short.toUShort().toInt()
            require(numStages in 0..32) { "Invalid MSIIR numStages=$numStages" }
            val coeffBytes = numStages * 20
            val shiftAlignedBytes = shiftBytesWithAlign4(numStages)
            require(buf.remaining() >= coeffBytes + shiftAlignedBytes) {
                "Truncated MSIIR stage body for numStages=$numStages: rem=${buf.remaining()}"
            }
            val rawCoeffs = Array(numStages) {
                IntArray(5) { buf.int }
            }
            val shifts = ShortArray(numStages) { buf.short }
            val padBytes = shiftAlignedBytes - numStages * 2
            if (padBytes > 0) {
                buf.position(buf.position() + padBytes)
            }
            val stages = List(numStages) { idx ->
                val rc = rawCoeffs[idx]
                QualcommFixedPointBiquad(
                    b0Raw = rc[0],
                    b1Raw = rc[1],
                    b2Raw = rc[2],
                    a1Raw = rc[3],
                    a2Raw = rc[4],
                    shiftFactor = shifts[idx],
                )
            }
            banks += MsiirChannelFilterBank(
                channelMask = mask,
                reservedFlag = reserved,
                stages = stages,
            )
        }
        require(!buf.hasRemaining()) { "Trailing unparsed bytes in MSIIR_CONFIG_PARAMS: ${buf.remaining()}" }
        return MsiirBiquadConfig(banks, isV2Param)
    }

    private fun canParseWithMaskMode(bytes: ByteArray, nc: Int, fixed16: Boolean): Boolean = runCatching {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bb.int // nc
        for (i in 0 until nc) {
            AcdbChannelMask.readV2(bb, if (fixed16) 16 else null)
            if (bb.remaining() < 4) return false
            bb.short
            val ns = bb.short.toUShort().toInt()
            if (ns !in 0..32) return false
            val body = ns * 20 + shiftBytesWithAlign4(ns)
            if (bb.remaining() < body) return false
            bb.position(bb.position() + body)
        }
        !bb.hasRemaining()
    }.getOrDefault(false)

    fun encode(config: MsiirBiquadConfig): ByteArray {
        val total = 4 + config.channelBanks.sumOf { bank ->
            val ns = bank.stages.size
            bank.channelMask.byteSize + 4 + ns * 20 + shiftBytesWithAlign4(ns)
        }
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.channelBanks.size)
        for (bank in config.channelBanks) {
            val ns = bank.stages.size
            require(ns in 0..32) { "MSIIR numStages must be 0..32, got $ns" }
            bank.channelMask.writeTo(buf)
            buf.putShort(bank.reservedFlag.toShort())
            buf.putShort(ns.toShort())
            for (stg in bank.stages) {
                buf.putInt(stg.b0Raw)
                buf.putInt(stg.b1Raw)
                buf.putInt(stg.b2Raw)
                buf.putInt(stg.a1Raw)
                buf.putInt(stg.a2Raw)
            }
            for (stg in bank.stages) {
                buf.putShort(stg.shiftFactor)
            }
            val padBytes = shiftBytesWithAlign4(ns) - ns * 2
            repeat(padBytes) { buf.put(0) }
        }
        return buf.array()
    }
}

// ============================================================================
// 2. AudioReach & Legacy POPLESS_EQUALIZER
//    - AudioReach MID 0x07001045 / PID 0x0800110C
//    - Legacy QDSP6 MID 0x000108BA / PID 0x000108BC
// ============================================================================

@Serializable
data class PoplessEqBand(
    val filterType: Int,
    val centerFreqMillihertz: Int,
    val gainMillibels: Int,
    val qualityFactorQ8: Int,
    val bandIndex: Int,
) {
    val centerFreqHz: Double get() = centerFreqMillihertz.toDouble() / 1000.0
    val gainDb: Double get() = gainMillibels.toDouble() / 100.0
    val qualityFactor: Double get() = qualityFactorQ8.toDouble() / AcdbDspFixedPoint.Q8_ONE.toDouble()

    fun withTuning(
        centerFreqHz: Double = this.centerFreqHz,
        gainDb: Double = this.gainDb,
        q: Double = this.qualityFactor,
        filterType: Int = this.filterType,
    ): PoplessEqBand = copy(
        filterType = filterType,
        centerFreqMillihertz = (centerFreqHz * 1000.0).roundToInt().coerceAtLeast(1000),
        gainMillibels = (gainDb * 100.0).roundToInt(),
        qualityFactorQ8 = (q * AcdbDspFixedPoint.Q8_ONE.toDouble()).roundToInt().coerceAtLeast(1),
    )

    /**
     * Maps Qualcomm Popless EQ filter descriptors (`0=NONE, 1=BASS_BOOST, 2=BASS_CUT,
     * 3=TREBLE_BOOST, 4=TREBLE_CUT, 5=BAND_BOOST/PEAKING, 6=BAND_CUT/NOTCH`) to RBJ specs.
     */
    fun toRbjSpec(): RbjFilterSpec {
        val rbjType = when (filterType) {
            0 -> RbjFilterType.BYPASS
            1 -> RbjFilterType.LOW_SHELF
            2 -> RbjFilterType.HIGH_PASS
            3 -> RbjFilterType.HIGH_SHELF
            4 -> RbjFilterType.LOW_PASS
            5 -> RbjFilterType.PEAKING
            6 -> if (gainMillibels == 0) RbjFilterType.NOTCH else RbjFilterType.PEAKING
            else -> RbjFilterType.PEAKING
        }
        return RbjFilterSpec(
            type = rbjType,
            frequencyHz = centerFreqHz,
            gainDb = gainDb,
            q = qualityFactor.coerceIn(0.1, 32.0),
        )
    }

    companion object {
        const val TYPE_NONE = 0
        const val TYPE_BASS_BOOST_SHELF = 1
        const val TYPE_BASS_CUT_HPF = 2
        const val TYPE_TREBLE_BOOST_SHELF = 3
        const val TYPE_TREBLE_CUT_LPF = 4
        const val TYPE_BAND_PEAKING = 5
    }
}

@Serializable
data class PoplessEqConfig(
    val pregainQ27: Int,
    val presetId: Int,
    val bands: List<PoplessEqBand>,
) {
    val pregainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(pregainQ27, AcdbDspFixedPoint.Q27_ONE)

    fun evaluateFrequencyResponse(
        sampleRateHz: Int,
        pointCount: Int = 256,
    ): List<FrequencyResponsePoint> {
        val biquads = bands.map { BiquadDspMath.synthesizeRbj(it.toRbjSpec(), sampleRateHz) }
        return BiquadDspMath.evaluateCascadeResponse(
            stages = biquads,
            sampleRateHz = sampleRateHz,
            pregainDb = pregainDb,
            frequenciesHz = BiquadDspMath.generateLogFrequencyGrid(sampleRateHz, pointCount),
        )
    }

    fun withFlatZeroGain(): PoplessEqConfig = copy(
        pregainQ27 = AcdbDspFixedPoint.Q27_ONE,
        presetId = CUSTOM_PRESET_ID,
        bands = bands.map { it.copy(filterType = PoplessEqBand.TYPE_NONE, gainMillibels = 0) },
    )

    fun encode(): ByteArray = PoplessEqCodec.encode(this)

    companion object {
        const val CUSTOM_PRESET_ID: Int = 18
    }
}

object PoplessEqCodec {
    private const val HEADER_BYTES = 12
    private const val BAND_BYTES = 20

    fun decode(bytes: ByteArray): PoplessEqConfig {
        require(bytes.size >= HEADER_BYTES) { "POPLESS_EQ payload too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val pregainQ27 = buf.int
        val presetId = buf.int
        val numBands = buf.int
        require(numBands in 0..32 && buf.remaining() == numBands * BAND_BYTES) {
            "Invalid POPLESS_EQ numBands=$numBands for payload size ${bytes.size}"
        }
        val bands = List(numBands) {
            PoplessEqBand(
                filterType = buf.int,
                centerFreqMillihertz = buf.int,
                gainMillibels = buf.int,
                qualityFactorQ8 = buf.int,
                bandIndex = buf.int,
            )
        }
        return PoplessEqConfig(pregainQ27, presetId, bands)
    }

    fun encode(config: PoplessEqConfig): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_BYTES + config.bands.size * BAND_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.pregainQ27)
        buf.putInt(config.presetId)
        buf.putInt(config.bands.size)
        for (b in config.bands) {
            buf.putInt(b.filterType)
            buf.putInt(b.centerFreqMillihertz)
            buf.putInt(b.gainMillibels)
            buf.putInt(b.qualityFactorQ8)
            buf.putInt(b.bandIndex)
        }
        return buf.array()
    }
}

// ============================================================================
// 3. Legacy QDSP6 IIR_TUNING_FILTER
//    - MID 0x00010C02 (PID 10C03 enable, 10C04 pregain Q13, 10C05 biquads)
//    - MID 0x00010C3D (PID 10C3E enable, 10C3F pregain Q13, 10C40 biquads)
//    - MID 0x00010C41 (PID 10C42 enable, 10C43 pregain Q13, 10C44 biquads)
// ============================================================================

@Serializable
data class LegacyIirBiquadConfig(
    val reservedHeaderU16: UShort = 0u,
    val stages: List<QualcommFixedPointBiquad>,
    val trailingPadBytes: Int = 0,
) {
    fun normalizedStages(): List<NormalizedBiquad> = stages.map { it.toNormalized() }

    fun areAllStagesStable(margin: Double = 1e-6): Boolean =
        normalizedStages().all { it.isStable(margin) }

    fun evaluateFrequencyResponse(
        sampleRateHz: Int,
        pregainDb: Double = 0.0,
        pointCount: Int = 256,
    ): List<FrequencyResponsePoint> = BiquadDspMath.evaluateCascadeResponse(
        stages = normalizedStages(),
        sampleRateHz = sampleRateHz,
        pregainDb = pregainDb,
        frequenciesHz = BiquadDspMath.generateLogFrequencyGrid(sampleRateHz, pointCount),
    )

    fun withRbjSpecs(
        specs: List<RbjFilterSpec>,
        sampleRateHz: Int,
        defaultPanFlag: UShort = 1u,
        preserveStageCount: Boolean = false,
    ): LegacyIirBiquadConfig {
        val synthesized = specs.mapIndexed { idx, spec ->
            val pan = stages.getOrNull(idx)?.legacyPanFlag ?: defaultPanFlag
            QualcommFixedPointBiquad.fromNormalized(
                biquad = BiquadDspMath.synthesizeRbj(spec, sampleRateHz),
                legacyPanFlag = pan,
            )
        }
        val finalStages = if (preserveStageCount && stages.isNotEmpty()) {
            List(stages.size) { idx ->
                val pan = stages.getOrNull(idx)?.legacyPanFlag ?: defaultPanFlag
                synthesized.getOrElse(idx) {
                    QualcommFixedPointBiquad.UNITY_BYPASS_STAGE.copy(legacyPanFlag = pan)
                }
            }
        } else {
            synthesized.ifEmpty {
                listOf(QualcommFixedPointBiquad.UNITY_BYPASS_STAGE.copy(legacyPanFlag = defaultPanFlag))
            }
        }
        return copy(stages = finalStages)
    }

    fun withFlatBypass(preserveStageCount: Boolean = true): LegacyIirBiquadConfig {
        val count = if (preserveStageCount) stages.size.coerceAtLeast(1) else 1
        return copy(
            stages = List(count) { idx ->
                val pan = stages.getOrNull(idx)?.legacyPanFlag ?: 1u
                QualcommFixedPointBiquad.UNITY_BYPASS_STAGE.copy(legacyPanFlag = pan)
            },
        )
    }

    fun encode(): ByteArray = LegacyIirBiquadCodec.encode(this)
}

object LegacyIirBiquadCodec {

    fun decodeEnable(bytes: ByteArray): Boolean {
        require(bytes.size == 4) { "Legacy IIR enable requires 4 bytes, got ${bytes.size}" }
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int != 0
    }

    fun encodeEnable(enabled: Boolean): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(if (enabled) 1 else 0).array()

    fun decodePregainDb(bytes: ByteArray): Double {
        require(bytes.size == 4) { "Legacy IIR pregain requires 4 bytes, got ${bytes.size}" }
        val q13 = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).short.toUShort().toInt()
        return AcdbDspFixedPoint.qLinearToDb(q13, AcdbDspFixedPoint.Q13_ONE)
    }

    fun encodePregainDb(db: Double): ByteArray {
        val q13 = AcdbDspFixedPoint.dbToQLinear(db, AcdbDspFixedPoint.Q13_ONE, minVal = 0, maxVal = 65535)
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(q13.toShort())
            .putShort(0)
            .array()
    }

    fun decode(bytes: ByteArray): LegacyIirBiquadConfig {
        require(bytes.size >= 4) { "Legacy IIR config payload too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val numStages = buf.short.toUShort().toInt()
        val reserved = buf.short.toUShort()
        require(numStages in 0..20) { "Invalid Legacy IIR numStages=$numStages" }
        val bodyBytes = numStages * 24 // 20B coeffs + 2B shift + 2B pan
        require(buf.remaining() >= bodyBytes && buf.remaining() - bodyBytes <= 4) {
            "Unexpected Legacy IIR size ${bytes.size} for numStages=$numStages"
        }
        val rawCoeffs = Array(numStages) { IntArray(5) { buf.int } }
        val shifts = ShortArray(numStages) { buf.short }
        val pans = Array(numStages) { buf.short.toUShort() }
        val trailingPad = buf.remaining()
        val stages = List(numStages) { idx ->
            val rc = rawCoeffs[idx]
            QualcommFixedPointBiquad(
                b0Raw = rc[0],
                b1Raw = rc[1],
                b2Raw = rc[2],
                a1Raw = rc[3],
                a2Raw = rc[4],
                shiftFactor = shifts[idx],
                legacyPanFlag = pans[idx],
            )
        }
        return LegacyIirBiquadConfig(
            reservedHeaderU16 = reserved,
            stages = stages,
            trailingPadBytes = trailingPad,
        )
    }

    fun encode(config: LegacyIirBiquadConfig): ByteArray {
        val ns = config.stages.size
        require(ns in 0..20) { "Legacy IIR numStages must be 0..20, got $ns" }
        val total = 4 + ns * 24 + config.trailingPadBytes.coerceIn(0, 4)
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(ns.toShort())
        buf.putShort(config.reservedHeaderU16.toShort())
        for (s in config.stages) {
            buf.putInt(s.b0Raw)
            buf.putInt(s.b1Raw)
            buf.putInt(s.b2Raw)
            buf.putInt(s.a1Raw)
            buf.putInt(s.a2Raw)
        }
        for (s in config.stages) buf.putShort(s.shiftFactor)
        for (s in config.stages) buf.putShort(s.legacyPanFlag.toShort())
        repeat(config.trailingPadBytes.coerceIn(0, 4)) { buf.put(0) }
        return buf.array()
    }
}

// ============================================================================
// 4. Legacy QDSP6 Multi-Channel IIR (`AUDPROC_MS_IIR_TUNING_FILTER`, MID 0x0001031F)
//    - PID 0x0001031C: Enable (68 B fixed 8 slots: [numCh, (chMask, enable)*8])
//    - PID 0x0001031D: Pregain Q27 (68 B fixed 8 slots: [numCh, (chMask, pregainQ27)*8])
//    - PID 0x0001031E: Biquads ([numBanks, (u16 chMask, u16 numStages, 20B*ns, 2B*ns, align4)*])
// ============================================================================

internal fun legacyMsiirMaskToAcdb(rawMask: Int): AcdbChannelMask = when (rawMask) {
    0 -> AcdbChannelMask.ALL_CHANNELS_V1
    else -> AcdbChannelMask(lsb = (rawMask.toUInt() shl 1), msb = 0u)
}

@Serializable
data class LegacyMsiirChannelEnable(
    val rawChannelMask: Int,
    val enabled: Boolean,
) {
    val channelMask: AcdbChannelMask get() = legacyMsiirMaskToAcdb(rawChannelMask)
}

@Serializable
data class LegacyMsiirEnableConfig(
    val entries: List<LegacyMsiirChannelEnable>,
    val totalSlots: Int = 8,
    val trailingBytesHex: String = "",
) {
    fun encode(): ByteArray = LegacyMsiirEnableCodec.encode(this)
}

object LegacyMsiirEnableCodec {
    fun decode(bytes: ByteArray): LegacyMsiirEnableConfig {
        require(bytes.size >= 4 && (bytes.size - 4) % 8 == 0) {
            "Legacy MSIIR enable (0x1031C) requires 4 + 8*N bytes, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nc = buf.int
        val slots = (bytes.size - 4) / 8
        require(nc in 0..slots) { "Legacy MSIIR enable count=$nc exceeds slots=$slots" }
        val entries = List(nc) {
            val mask = buf.int
            val en = buf.int != 0
            LegacyMsiirChannelEnable(mask, en)
        }
        val rem = ByteArray(buf.remaining())
        buf.get(rem)
        return LegacyMsiirEnableConfig(
            entries = entries,
            totalSlots = slots,
            trailingBytesHex = AcdbChannelMask.bytesToHex(rem),
        )
    }

    fun encode(config: LegacyMsiirEnableConfig): ByteArray {
        val slots = maxOf(config.totalSlots, config.entries.size)
        val total = 4 + slots * 8
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.entries.size)
        for (e in config.entries) {
            buf.putInt(e.rawChannelMask)
            buf.putInt(if (e.enabled) 1 else 0)
        }
        val tail = AcdbChannelMask.hexToBytes(config.trailingBytesHex)
        val remSpace = buf.remaining()
        if (tail.isNotEmpty() && remSpace > 0) {
            buf.put(tail, 0, minOf(tail.size, remSpace))
        }
        return buf.array()
    }
}

@Serializable
data class LegacyMsiirChannelPregain(
    val rawChannelMask: Int,
    val pregainQ27: Int,
) {
    val channelMask: AcdbChannelMask get() = legacyMsiirMaskToAcdb(rawChannelMask)
    val pregainDb: Double
        get() = AcdbDspFixedPoint.qLinearToDb(pregainQ27, AcdbDspFixedPoint.Q27_ONE)

    fun withPregainDb(db: Double): LegacyMsiirChannelPregain = copy(
        pregainQ27 = AcdbDspFixedPoint.dbToQLinear(db, AcdbDspFixedPoint.Q27_ONE),
    )
}

@Serializable
data class LegacyMsiirPregainConfig(
    val entries: List<LegacyMsiirChannelPregain>,
    val totalSlots: Int = 8,
    val trailingBytesHex: String = "",
) {
    fun encode(): ByteArray = LegacyMsiirPregainCodec.encode(this)
}

object LegacyMsiirPregainCodec {
    fun decode(bytes: ByteArray): LegacyMsiirPregainConfig {
        require(bytes.size >= 4 && (bytes.size - 4) % 8 == 0) {
            "Legacy MSIIR pregain (0x1031D) requires 4 + 8*N bytes, got ${bytes.size}"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nc = buf.int
        val slots = (bytes.size - 4) / 8
        require(nc in 0..slots) { "Legacy MSIIR pregain count=$nc exceeds slots=$slots" }
        val entries = List(nc) {
            val mask = buf.int
            val q27 = buf.int
            LegacyMsiirChannelPregain(mask, q27)
        }
        val rem = ByteArray(buf.remaining())
        buf.get(rem)
        return LegacyMsiirPregainConfig(
            entries = entries,
            totalSlots = slots,
            trailingBytesHex = AcdbChannelMask.bytesToHex(rem),
        )
    }

    fun encode(config: LegacyMsiirPregainConfig): ByteArray {
        val slots = maxOf(config.totalSlots, config.entries.size)
        val total = 4 + slots * 8
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.entries.size)
        for (e in config.entries) {
            buf.putInt(e.rawChannelMask)
            buf.putInt(e.pregainQ27)
        }
        val tail = AcdbChannelMask.hexToBytes(config.trailingBytesHex)
        val remSpace = buf.remaining()
        if (tail.isNotEmpty() && remSpace > 0) {
            buf.put(tail, 0, minOf(tail.size, remSpace))
        }
        return buf.array()
    }
}

@Serializable
data class LegacyMsiirChannelBank(
    val rawChannelMask: Int,
    val stages: List<QualcommFixedPointBiquad>,
) {
    val channelMask: AcdbChannelMask get() = legacyMsiirMaskToAcdb(rawChannelMask)
    fun normalizedStages(): List<NormalizedBiquad> = stages.map { it.toNormalized() }
}

@Serializable
data class LegacyMsiirBiquadConfig(
    val channelBanks: List<LegacyMsiirChannelBank>,
) {
    fun encode(): ByteArray = LegacyMsiirBiquadCodec.encode(this)
}

object LegacyMsiirBiquadCodec {
    private fun shiftBytesWithAlign4(numStages: Int): Int {
        val raw = numStages * 2
        val rem = raw % 4
        return if (rem == 0) raw else raw + (4 - rem)
    }

    fun decode(bytes: ByteArray): LegacyMsiirBiquadConfig {
        require(bytes.size >= 4) { "Legacy MSIIR config (0x1031E) payload too short: ${bytes.size}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val nb = buf.int
        require(nb in 0..32) { "Invalid Legacy MSIIR bank count=$nb" }
        val banks = ArrayList<LegacyMsiirChannelBank>(nb)
        for (i in 0 until nb) {
            require(buf.remaining() >= 4) { "Truncated Legacy MSIIR bank header" }
            val rawMask = buf.short.toUShort().toInt()
            val ns = buf.short.toUShort().toInt()
            require(ns in 0..32) { "Invalid Legacy MSIIR numStages=$ns" }
            val coeffBytes = ns * 20
            val shiftAligned = shiftBytesWithAlign4(ns)
            require(buf.remaining() >= coeffBytes + shiftAligned) {
                "Truncated Legacy MSIIR bank body for ns=$ns, rem=${buf.remaining()}"
            }
            val rawCoeffs = Array(ns) { IntArray(5) { buf.int } }
            val shifts = ShortArray(ns) { buf.short }
            val pad = shiftAligned - ns * 2
            if (pad > 0) buf.position(buf.position() + pad)
            val stages = List(ns) { idx ->
                val rc = rawCoeffs[idx]
                QualcommFixedPointBiquad(
                    b0Raw = rc[0],
                    b1Raw = rc[1],
                    b2Raw = rc[2],
                    a1Raw = rc[3],
                    a2Raw = rc[4],
                    shiftFactor = shifts[idx],
                )
            }
            banks += LegacyMsiirChannelBank(rawChannelMask = rawMask, stages = stages)
        }
        require(!buf.hasRemaining()) { "Trailing bytes in Legacy MSIIR config: ${buf.remaining()}" }
        return LegacyMsiirBiquadConfig(banks)
    }

    fun encode(config: LegacyMsiirBiquadConfig): ByteArray {
        val total = 4 + config.channelBanks.sumOf { bank ->
            val ns = bank.stages.size
            4 + ns * 20 + shiftBytesWithAlign4(ns)
        }
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(config.channelBanks.size)
        for (bank in config.channelBanks) {
            val ns = bank.stages.size
            require(ns in 0..32) { "Legacy MSIIR numStages must be 0..32, got $ns" }
            buf.putShort(bank.rawChannelMask.toShort())
            buf.putShort(ns.toShort())
            for (s in bank.stages) {
                buf.putInt(s.b0Raw)
                buf.putInt(s.b1Raw)
                buf.putInt(s.b2Raw)
                buf.putInt(s.a1Raw)
                buf.putInt(s.a2Raw)
            }
            for (s in bank.stages) buf.putShort(s.shiftFactor)
            val pad = shiftBytesWithAlign4(ns) - ns * 2
            repeat(pad) { buf.put(0) }
        }
        return buf.array()
    }
}
