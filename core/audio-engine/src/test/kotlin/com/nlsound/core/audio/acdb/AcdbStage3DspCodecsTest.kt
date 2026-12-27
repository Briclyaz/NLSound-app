package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.acdb.codec.AcdbChannelMask
import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.AcdbCrossGraphCloner
import com.nlsound.core.audio.acdb.codec.AcdbDspFixedPoint
import com.nlsound.core.audio.acdb.codec.AcdbDynamicsCurveMath
import com.nlsound.core.audio.acdb.codec.AcdbLimiterConfig
import com.nlsound.core.audio.acdb.codec.AcdbRawValueType
import com.nlsound.core.audio.acdb.codec.AcdbTypedBlobCodec
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcChannelConfig
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCodec
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcConfig
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCrossoverCodec
import com.nlsound.core.audio.acdb.codec.AudioReachMbdrcCrossoverFreqs
import com.nlsound.core.audio.acdb.codec.BiquadDspMath
import com.nlsound.core.audio.acdb.codec.DecodedAcdbParam
import com.nlsound.core.audio.acdb.codec.MbdrcChannelCrossoverFreqs
import com.nlsound.core.audio.acdb.codec.MbdrcSubbandConfig
import com.nlsound.core.audio.acdb.codec.ModuleEnableCodec
import com.nlsound.core.audio.acdb.codec.MsiirBiquadCodec
import com.nlsound.core.audio.acdb.codec.MsiirBiquadConfig
import com.nlsound.core.audio.acdb.codec.MsiirChannelEnable
import com.nlsound.core.audio.acdb.codec.MsiirChannelFilterBank
import com.nlsound.core.audio.acdb.codec.MsiirChannelPregain
import com.nlsound.core.audio.acdb.codec.MsiirEnableCodec
import com.nlsound.core.audio.acdb.codec.MsiirEnableConfig
import com.nlsound.core.audio.acdb.codec.MsiirPregainCodec
import com.nlsound.core.audio.acdb.codec.MsiirPregainConfig
import com.nlsound.core.audio.acdb.codec.NormalizedBiquad
import com.nlsound.core.audio.acdb.codec.PoplessEqBand
import com.nlsound.core.audio.acdb.codec.PoplessEqCodec
import com.nlsound.core.audio.acdb.codec.PoplessEqConfig
import com.nlsound.core.audio.acdb.codec.QualcommFixedPointBiquad
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.codec.VolCtrlChannelGainEntry
import com.nlsound.core.audio.acdb.codec.VolCtrlMultichannelGainCodec
import com.nlsound.core.audio.acdb.codec.VolCtrlMultichannelGainConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class AcdbStage3DspCodecsTest {

    @Test
    fun `rbj synthesis fixed-point shift scaling frequency response and pole stabilization are accurate`() {
        for (sampleRate in listOf(44100, 48000, 96000)) {
            // 1. Peaking +12 dB @ 1000 Hz, Q = 1.414
            val peakBoost = BiquadDspMath.synthesizeRbj(
                RbjFilterSpec(RbjFilterType.PEAKING, frequencyHz = 1000.0, gainDb = 12.0, q = 1.4142),
                sampleRateHz = sampleRate,
            )
            assertTrue(peakBoost.isStable())
            val fpPeak = QualcommFixedPointBiquad.fromNormalized(peakBoost)
            assertTrue("High-boost peaking filter should pick shift >= 2", fpPeak.shiftFactor >= 2)
            val roundPeak = fpPeak.toNormalized()
            assertTrue(roundPeak.isStable())

            val respPeak = BiquadDspMath.evaluateCascadeResponse(
                stages = listOf(roundPeak),
                sampleRateHz = sampleRate,
                frequenciesHz = doubleArrayOf(20.0, 1000.0, sampleRate * 0.48),
            )
            assertEquals("Peaking DC gain ~ 0 dB @ $sampleRate", 0.0, respPeak[0].magnitudeDb, 0.08)
            assertEquals("Peaking center gain ~ +12 dB @ $sampleRate", 12.0, respPeak[1].magnitudeDb, 0.03)
            assertEquals("Peaking Nyquist gain ~ 0 dB @ $sampleRate", 0.0, respPeak[2].magnitudeDb, 0.05)

            // 2. High-Shelf -6 dB @ 4000 Hz -> max(|b|) < 1.0 -> should select shiftFactor = 1 (Q31 precision)
            val cutShelf = BiquadDspMath.synthesizeRbj(
                RbjFilterSpec(RbjFilterType.HIGH_SHELF, frequencyHz = 4000.0, gainDb = -6.0, q = 0.7071),
                sampleRateHz = sampleRate,
            )
            val fpCut = QualcommFixedPointBiquad.fromNormalized(cutShelf)
            assertEquals("Attenuating shelf should pick Q31 (shift=1) like QACT", 1.toShort(), fpCut.shiftFactor)
            val respCut = BiquadDspMath.evaluateCascadeResponse(
                stages = listOf(fpCut.toNormalized()),
                sampleRateHz = sampleRate,
                frequenciesHz = doubleArrayOf(20.0, sampleRate * 0.49),
            )
            assertEquals(0.0, respCut[0].magnitudeDb, 0.05)
            assertEquals(-6.0, respCut[1].magnitudeDb, 0.15)

            // 3. Extreme High-Shelf +18 dB @ 3000 Hz -> |b1| > 4.0 -> shiftFactor >= 4 (Q28) without Int32 overflow!
            val highBoostShelf = BiquadDspMath.synthesizeRbj(
                RbjFilterSpec(RbjFilterType.HIGH_SHELF, frequencyHz = 3000.0, gainDb = 18.0, q = 0.7071),
                sampleRateHz = sampleRate,
            )
            val fpHighBoost = QualcommFixedPointBiquad.fromNormalized(highBoostShelf)
            assertTrue("Extreme +18 dB shelf must auto-bump shift >= 4 (Q28)", fpHighBoost.shiftFactor >= 4)
            val respBoost = BiquadDspMath.evaluateCascadeResponse(
                stages = listOf(fpHighBoost.toNormalized()),
                sampleRateHz = sampleRate,
                frequenciesHz = doubleArrayOf(20.0, sampleRate * 0.49),
            )
            assertEquals(0.0, respBoost[0].magnitudeDb, 0.08)
            assertEquals(18.0, respBoost[1].magnitudeDb, 0.25)

            // 4. Butterworth HPF 80 Hz & Notch 1000 Hz
            val hpf = BiquadDspMath.synthesizeRbj(
                RbjFilterSpec(RbjFilterType.HIGH_PASS, frequencyHz = 80.0, q = 0.70710678),
                sampleRateHz = sampleRate,
            )
            val notch = BiquadDspMath.synthesizeRbj(
                RbjFilterSpec(RbjFilterType.NOTCH, frequencyHz = 1000.0, q = 8.0),
                sampleRateHz = sampleRate,
            )
            val cascadeResp = BiquadDspMath.evaluateCascadeResponse(
                stages = listOf(hpf, notch),
                sampleRateHz = sampleRate,
                pregainDb = -2.0,
                frequenciesHz = doubleArrayOf(80.0, 1000.0, 6000.0),
            )
            // At 80 Hz (-3.01 dB Butterworth cutoff) + -2.0 dB pregain = -5.01 dB
            assertEquals(-5.01, cascadeResp[0].magnitudeDb, 0.12)
            assertTrue("Notch @ 1 kHz must attenuate deeply (< -40 dB)", cascadeResp[1].magnitudeDb < -40.0)
            assertEquals(-2.0, cascadeResp[2].magnitudeDb, 0.08)
        }

        // 5. Pole stability check & automatic pole reflection for unstable denominator
        val unstable = NormalizedBiquad(b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = -2.4, a2 = 1.44) // double pole at z = +1.2
        assertFalse(unstable.isStable())
        assertTrue(unstable.maxPoleMagnitude() > 1.19)
        val stabilized = unstable.stabilizeIfNeeded()
        assertTrue(stabilized.isStable())
        assertTrue(stabilized.maxPoleMagnitude() < 1.0)
    }

    @Test
    fun `v2 128-bit and group-mask structures per-channel speaker limiters and dynamics curve math work losslessly`() {
        val v2Left128 = AcdbChannelMask(
            lsb = 0x2u,
            msb = 0u,
            extWord2 = 0u,
            extWord3 = 0u,
            isV2Format = true,
        )
        val v2RightHighCh128 = AcdbChannelMask(
            lsb = 0x4u,
            msb = 0u,
            extWord2 = 1u shl 5, // channel type 69 (>63, impossible in V1!)
            extWord3 = 0u,
            isV2Format = true,
        )
        assertTrue(v2RightHighCh128.matchesChannelType(2))
        assertTrue(v2RightHighCh128.matchesChannelType(69))
        assertFalse(v2RightHighCh128.matchesChannelType(1))

        // 1. MSIIR V2 (0x08001A8A, 0x08001A8B, 0x08001A8C) 128-bit mask round-trip
        val msiirEnV2 = MsiirEnableConfig(
            entries = listOf(
                MsiirChannelEnable(v2Left128, true),
                MsiirChannelEnable(v2RightHighCh128, false),
            ),
            isV2Param = true,
        )
        assertEquals(msiirEnV2.entries.map { it.enabled }, MsiirEnableCodec.decode(msiirEnV2.encode(), isV2Param = true).entries.map { it.enabled })

        val msiirPreV2 = MsiirPregainConfig(
            entries = listOf(
                MsiirChannelPregain(v2Left128, AcdbDspFixedPoint.dbToQLinear(-1.5, AcdbDspFixedPoint.Q27_ONE)),
                MsiirChannelPregain(v2RightHighCh128, AcdbDspFixedPoint.dbToQLinear(2.0, AcdbDspFixedPoint.Q27_ONE)),
            ),
            isV2Param = true,
        )
        val decPreV2 = MsiirPregainCodec.decode(msiirPreV2.encode(), isV2Param = true)
        assertEquals(-1.5, decPreV2.entries[0].pregainDb, 0.01)
        assertEquals(2.0, decPreV2.entries[1].pregainDb, 0.01)

        val stgL = QualcommFixedPointBiquad.fromNormalized(
            BiquadDspMath.synthesizeRbj(RbjFilterSpec(RbjFilterType.HIGH_PASS, 150.0, q = 0.7071), 48000),
        )
        val stgR1 = QualcommFixedPointBiquad.fromNormalized(
            BiquadDspMath.synthesizeRbj(RbjFilterSpec(RbjFilterType.LOW_SHELF, 120.0, gainDb = 4.0, q = 0.8), 48000),
        )
        val stgR2 = QualcommFixedPointBiquad.fromNormalized(
            BiquadDspMath.synthesizeRbj(RbjFilterSpec(RbjFilterType.PEAKING, 2500.0, gainDb = -3.0, q = 1.5), 48000),
        )
        val msiirCfgV2 = MsiirBiquadConfig(
            channelBanks = listOf(
                MsiirChannelFilterBank(v2Left128, stages = listOf(stgL)), // odd stage count (1 -> +2B pad)
                MsiirChannelFilterBank(v2RightHighCh128, stages = listOf(stgR1, stgR2)), // even stage count (2 -> 0B pad)
            ),
            isV2Param = true,
        )
        val encodedMsiirV2 = msiirCfgV2.encode()
        val decodedMsiirV2 = MsiirBiquadCodec.decode(encodedMsiirV2, isV2Param = true)
        assertArrayEquals(encodedMsiirV2, decodedMsiirV2.encode())
        assertTrue(decodedMsiirV2.channelBanks[1].channelMask.matchesChannelType(69))

        // 2. VOL_CTRL Multichannel Gain V2 (0x08001A88) with variable groupMask format (groupMask=0x5 -> words 0 & 2)
        val groupMaskRaw = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x00000005) // bits 0 and 2 -> 2 words (8B) -> total mask header = 12B (not 16B!)
            .putInt(0x00000004) // word 0 -> R (ch 2)
            .putInt(0x00000010) // word 2 -> ch 68
            .array()
        val groupMask = AcdbChannelMask.readV2(
            ByteBuffer.wrap(groupMaskRaw).order(ByteOrder.LITTLE_ENDIAN),
            fixedMaskBytes = null,
        )
        assertTrue(groupMask.matchesChannelType(2))
        assertTrue(groupMask.matchesChannelType(68))
        val volMcV2 = VolCtrlMultichannelGainConfig(
            entries = listOf(VolCtrlChannelGainEntry(groupMask, AcdbDspFixedPoint.Q28_ONE.toUInt()).withGainDb(-3.0)),
            isV2Param = true,
        )
        val volMcV2Bytes = volMcV2.encode()
        val volMcV2Decoded = VolCtrlMultichannelGainCodec.decode(volMcV2Bytes, isV2Param = true)
        assertArrayEquals(volMcV2Bytes, volMcV2Decoded.encode())
        assertEquals(-3.0, volMcV2Decoded.entries[0].gainDb, 0.01)

        // 3. MBDRC V2 + Per-channel limiter bypass (Bottom R=0x4 bypassed to 0 dBFS, Top L=0x2 kept at -3.0 dBFS)
        val limTop = AcdbLimiterConfig(
            thresholdQ27 = AcdbDspFixedPoint.dbToQLinear(-3.0, AcdbDspFixedPoint.Q27_ONE),
            makeupGainQ8 = AcdbDspFixedPoint.Q8_ONE,
            recoveryConstQ15 = 32440,
            maxWaitSamples = 82,
            gainAttackCoeff = 188100000,
            gainReleaseCoeff = 32559000,
            thresholdAttackCoeff = 32768,
            thresholdReleaseCoeff = 32768,
            hardThresholdQ27 = AcdbDspFixedPoint.dbToQLinear(-3.0, AcdbDspFixedPoint.Q27_ONE),
        )
        val limBottom = limTop.withThresholdsDbfs(-2.5)
        val band = MbdrcSubbandConfig(
            drcMode = 1,
            linkedOrUnmutedFlag = 1,
            downSampleLevel = 1,
            compRmsTavU16 = 298u,
            makeupGainQ12 = AcdbDspFixedPoint.dbToQLinear(2.0, AcdbDspFixedPoint.Q12_ONE).toUShort(),
            downExpThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(-60.0),
            downExpSlopeQ8 = (-0.5 * 256).toInt().toShort(),
            downExpHysteresisQ14 = 18855u,
            downExpAttack = 15690000u,
            downExpRelease = 39011000u,
            downExpMinGainQ20Db = AcdbDspFixedPoint.dbToQ20(-48.0),
            upCompThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(-60.0),
            upCompSlopeQ15 = 0,
            upCompAttack = 7859688u,
            upCompRelease = 7859688u,
            upCompHysteresisQ14 = 18855u,
            downCompThresholdQ7 = AcdbDspFixedPoint.dbfsToMbdrcQ7(-12.0),
            downCompSlopeQ15 = AcdbDspFixedPoint.normalizedToQ15CompSlope(AcdbDspFixedPoint.ratioToCompSlope(4.0)),
            downCompHysteresisQ14 = 18855u,
            downCompAttack = 77314964u,
            downCompRelease = 1574244u,
        )
        val mbdrcV2 = AudioReachMbdrcConfig(
            numBands = 1,
            limiterMode = 1,
            limiterDelaySamples = 262,
            limiterHistoryWinLen = 2884,
            subbandDelays = listOf(48u),
            channelConfigs = listOf(
                AudioReachMbdrcChannelConfig(v2Left128, limTop, listOf(band), emptyList(), listOf(0)),
                AudioReachMbdrcChannelConfig(v2RightHighCh128, limBottom, listOf(band), emptyList(), listOf(0)),
            ),
            isV2Param = true,
        )
        val mbdrcV2Encoded = mbdrcV2.encode()
        assertArrayEquals(mbdrcV2Encoded, AudioReachMbdrcCodec.decode(mbdrcV2Encoded, isV2Param = true).encode())

        val bottomUnlocked = mbdrcV2.withChannelLimitersBypassed(
            targetChannelMaskPredicate = { it.matchesChannelType(2) },
        )
        assertTrue(bottomUnlocked.isLimiterEnabled)
        assertEquals(-3.0, bottomUnlocked.channelConfigs[0].limiter.thresholdDbfs, 0.02)
        assertEquals(0.0, bottomUnlocked.channelConfigs[1].limiter.thresholdDbfs, 0.001)

        val xoverV2 = AudioReachMbdrcCrossoverFreqs(
            entries = listOf(MbdrcChannelCrossoverFreqs(v2RightHighCh128, listOf(400u, 2500u))),
            isV2Param = true,
        )
        assertArrayEquals(
            xoverV2.encode(),
            AudioReachMbdrcCrossoverCodec.decode(xoverV2.encode(), isV2Param = true).encode(),
        )

        // 4. Dynamics transfer curve math (`Input dBFS -> Output dBFS`)
        val curve = AcdbDynamicsCurveMath.evaluateSubbandAndLimiterCurve(
            subband = band,
            limiterEnabled = true,
            limiterThresholdDbfs = -3.0,
            minInputDbfs = -72.0,
            maxInputDbfs = 0.0,
            stepDb = 6.0,
        )
        val atMinus24 = curve.first { abs(it.inputDbfs - (-24.0)) < 1e-6 }
        // At -24 dBFS (between -60 exp and -12 comp): linear 1:1 + 2.0 dB makeup = -22.0 dBFS
        assertEquals(-22.0, atMinus24.outputDbfs, 0.08)
        val atZero = curve.last()
        // At 0 dBFS: -12 + 12/4 = -9 dB + 2 dB makeup = -7 dBFS (< -3.0 limiter) -> -7.0 dBFS;
        // With -10 dBFS limiter ceiling it clamps at -10 dBFS:
        assertEquals(-7.0, atZero.outputDbfs, 0.08)
        val clampedAtZero = AcdbDynamicsCurveMath.evaluatePoint(
            inputDbfs = 0.0,
            subband = band,
            limiterEnabled = true,
            limiterThresholdDbfs = -10.0,
        )
        assertEquals(-10.0, clampedAtZero, 0.001)
    }

    @Test
    fun `popless equalizer and tier 3 typed raw inspector work accurately`() {
        val peq = PoplessEqConfig(
            pregainQ27 = AcdbDspFixedPoint.dbToQLinear(-1.0, AcdbDspFixedPoint.Q27_ONE),
            presetId = PoplessEqConfig.CUSTOM_PRESET_ID,
            bands = listOf(
                PoplessEqBand(PoplessEqBand.TYPE_BASS_BOOST_SHELF, 100_000, 400, 181, 0), // +4 dB @ 100 Hz, Q=0.707
                PoplessEqBand(PoplessEqBand.TYPE_BAND_PEAKING, 1_000_000, -300, 256, 1),  // -3 dB @ 1000 Hz, Q=1.0
            ),
        )
        val peqBytes = peq.encode()
        val peqDecoded = PoplessEqCodec.decode(peqBytes)
        assertArrayEquals(peqBytes, peqDecoded.encode())
        val peqResp = peqDecoded.evaluateFrequencyResponse(48000, pointCount = 128)
        assertTrue(peqResp.first().magnitudeDb > 2.5) // +4 dB low shelf - 1 dB pregain ~ +3 dB at 20 Hz

        // Tier 3 Typed Inspector & Patcher (Int32 / Float32 / Q15 / Q27 dB / Custom Q / Hex)
        val rawOem = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .putFloat(0.75f)
            .putShort(16384) // 0.5 in Q15
            .putShort(8192)  // 0.0 dB in Q13
            .putInt(AcdbDspFixedPoint.Q27_ONE)
            .array()
        val floatCells = AcdbTypedBlobCodec.inspectCells(rawOem, AcdbRawValueType.FLOAT32_LE)
        assertEquals(0.75, floatCells[1].numericValue, 1e-6)
        val q13Cells = AcdbTypedBlobCodec.inspectCells(rawOem, AcdbRawValueType.Q13_GAIN_DB_16)
        assertEquals(0.0, q13Cells[5].numericValue, 0.01)

        val patchedOem = AcdbTypedBlobCodec.patchCell(rawOem, 10, AcdbRawValueType.Q13_GAIN_DB_16, -6.0206)
        val repatchedCells = AcdbTypedBlobCodec.inspectCells(patchedOem, AcdbRawValueType.Q13_GAIN_DB_16)
        assertEquals(-6.02, repatchedCells[5].numericValue, 0.05)

        val customQ = AcdbTypedBlobCodec.patchCustomQ(patchedOem, 8, byteWidth = 2, fractionalBits = 14, newValue = -0.75)
        assertEquals(-0.75, AcdbTypedBlobCodec.decodeCustomQ(customQ, 8, 2, 14), 1e-4)

        val hexStr = AcdbTypedBlobCodec.formatHex(customQ, groupBytes = 4)
        assertArrayEquals(customQ, AcdbTypedBlobCodec.parseHex(hexStr))
    }

    @Test
    fun `live OPPO kalama Xiaomi ishtar and Redmi lavender dumps decode 100 percent losslessly and pass native libacdb_probe after DSP tuning`() {
        val nativeProbe = findNativeAcdbProbeForArm64Host()
        val vendorLibCandidates = listOf(
            File("/vendor/lib64/libar-acdb.so"),
            File("/odm/lib64/libar-acdb.so"),
        )
        val liveVendorLib = if (nativeProbe != null) vendorLibCandidates.firstOrNull { it.isFile } else null

        val arDumps = listOf(
            File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb"),
            File("/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb"),
        ).filter { it.isFile }

        for (acdbFile in arDumps) {
            val stockBytes = acdbFile.readBytes()
            val db = ((AcdbContainerParser.parse(stockBytes, acdbFile.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db

            var typedDecodedCount = 0
            var msiirBankCount = 0
            var mbdrcDecodedCount = 0
            // Deduplicate identical (moduleId, paramId, poolOffset) so thousands of records run fast while covering 100% of unique blobs
            val seenUnique = HashSet<Triple<UInt, UInt, Int>>()
            for (rec in db.parameters) {
                if (!seenUnique.add(Triple(rec.moduleId, rec.paramId, rec.poolOffset))) continue
                val origPayload = db.readPayload(rec)
                val decoded = AcdbCodecRegistry.decodeAudioReach(rec, origPayload)
                if (decoded is DecodedAcdbParam.GenericRaw) {
                    assertTrue(
                        "Known PID 0x${rec.paramId.toString(16)} fell back with error in ${acdbFile.name}: ${decoded.decodeNote}",
                        decoded.decodeNote.isEmpty(),
                    )
                } else {
                    typedDecodedCount++
                }
                if (decoded is DecodedAcdbParam.MsiirBiquads) {
                    msiirBankCount += decoded.config.channelBanks.size
                    for (bank in decoded.config.channelBanks) {
                        assertTrue(
                            "Factory MSIIR stage must decode as BIBO-stable in ${acdbFile.name}",
                            bank.areAllStagesStable(margin = 1e-5),
                        )
                    }
                }
                if (decoded is DecodedAcdbParam.AudioReachMbdrc) {
                    mbdrcDecodedCount++
                }
                val reencoded = decoded.encode()
                assertArrayEquals(
                    "Byte-exact round-trip mismatch for MID=0x${rec.moduleId.toString(16)} PID=0x${rec.paramId.toString(16)} sz=${origPayload.size} in ${acdbFile.name}",
                    origPayload,
                    reencoded,
                )
            }
            assertTrue("Expected >100 typed DSP blobs in ${acdbFile.name}, got $typedDecodedCount", typedDecodedCount > 100)
            assertTrue("Expected MSIIR filter banks in ${acdbFile.name}", msiirBankCount > 0)
            assertTrue("Expected MBDRC blobs in ${acdbFile.name}", mbdrcDecodedCount > 0)

            // End-to-end DSP tuning patch on real AudioReach container:
            // 1) Bypass an MBDRC limiter & compression
            // 2) Synthesize a 5-stage custom RBJ EQ curve into an MSIIR instance (growing blob size from 40/84B -> 128B!)
            // 3) Enable the MSIIR module (`PID_MODULE_ENABLE = 1`)
            // 4) Clone another MSIIR instance via `AcdbCrossGraphCloner`
            val mbdrcRec = db.parameters.first {
                it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                    it.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS
            }
            val stockMbdrc = AudioReachMbdrcCodec.decode(db.readPayload(mbdrcRec))
            val tunedMbdrcBytes = stockMbdrc.withAllDynamicsBypassed().encode()

            val msiirRec = db.parameters.first {
                it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                    it.paramId == AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS
            }
            val targetSr = msiirRec.sampleRateHz ?: 48000
            val stockMsiir = MsiirBiquadCodec.decode(db.readPayload(msiirRec))
            val customSpecs = listOf(
                RbjFilterSpec(RbjFilterType.HIGH_PASS, 45.0, q = 0.7071),
                RbjFilterSpec(RbjFilterType.LOW_SHELF, 110.0, gainDb = 3.5, q = 0.75),
                RbjFilterSpec(RbjFilterType.PEAKING, 450.0, gainDb = -2.0, q = 1.4),
                RbjFilterSpec(RbjFilterType.PEAKING, 3200.0, gainDb = 2.5, q = 1.2),
                RbjFilterSpec(RbjFilterType.HIGH_SHELF, 9500.0, gainDb = 3.0, q = 0.7071),
            )
            val tunedMsiir = stockMsiir.copy(
                channelBanks = stockMsiir.channelBanks.map { bank ->
                    bank.withRbjSpecs(customSpecs, sampleRateHz = targetSr, preserveStageCount = false)
                },
            )
            val tunedMsiirBytes = tunedMsiir.encode()

            val patches = mutableListOf(
                AcdbAudioReachParamPatch(
                    subgraphId = mbdrcRec.subgraphId,
                    instanceId = mbdrcRec.instanceId,
                    paramId = AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS,
                    newPayload = tunedMbdrcBytes,
                ),
                AcdbAudioReachParamPatch(
                    subgraphId = msiirRec.subgraphId,
                    instanceId = msiirRec.instanceId,
                    paramId = AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS,
                    newPayload = tunedMsiirBytes,
                    exactKeyVector = msiirRec.keyVector,
                ),
                AcdbAudioReachParamPatch(
                    subgraphId = msiirRec.subgraphId,
                    instanceId = msiirRec.instanceId,
                    paramId = AcdbKeyCatalog.PID_MODULE_ENABLE,
                    newPayload = ModuleEnableCodec.encode(true),
                ),
            )

            // Also exercise Cross-Graph Cloner between two distinct MSIIR instances if >=2 exist
            val distinctMsiirInstances = db.parameters
                .filter {
                    it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                        it.paramId == AcdbKeyCatalog.PID_MSIIR_CONFIG_PARAMS &&
                        (it.subgraphId != msiirRec.subgraphId || it.instanceId != msiirRec.instanceId)
                }
                .map { it.subgraphId to it.instanceId }
                .distinct()
            if (distinctMsiirInstances.size >= 2) {
                val (srcSg, srcIid) = distinctMsiirInstances[0]
                val (dstSg, dstIid) = distinctMsiirInstances[1]
                patches += AcdbCrossGraphCloner.cloneAudioReachInstanceParams(
                    db = db,
                    sourceSubgraphId = srcSg,
                    sourceInstanceId = srcIid,
                    targetSubgraphId = dstSg,
                    targetInstanceId = dstIid,
                )
            }

            val rebuilt = AcdbContainerRebuilder.rebuildAudioReachParameters(db, patches)
            assertTrue(rebuilt.stats.appliedDotUpdateCount >= 3)

            val reparsed = ((AcdbContainerParser.parse(rebuilt.bytes, acdbFile.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db
            val updatedMsiirRec = reparsed.parameters.first { it.dotFileOffset == msiirRec.dotFileOffset }
            val reparsedMsiir = MsiirBiquadCodec.decode(reparsed.readPayload(updatedMsiirRec))
            assertEquals(5, reparsedMsiir.channelBanks.first().stages.size)
            assertTrue(reparsedMsiir.channelBanks.first().areAllStagesStable())

            if (nativeProbe != null) {
                val report = runNativeVerify(
                    probeBin = nativeProbe,
                    acdbBytes = rebuilt.bytes,
                    requireVendorLib = liveVendorLib != null,
                )
                assertTrue("Native acdb_probe failed on Stage 3 DSP-tuned ${acdbFile.name}: $report", report.ok)
                if (liveVendorLib != null) {
                    assertTrue("libar-acdb.so ioctl verification must pass: $report", report.vendorLibVerified)
                }
            }
        }

        // Redmi Note 7 (`lavender`) Legacy QCMSNDDB full directory round-trip
        val lavDir = File(
            "/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs/vendor/etc/acdbdata/MTP",
        )
        if (lavDir.isDirectory) {
            var totalLegacyTyped = 0
            var found5BandSpeakerMbdrc = false
            for (calFile in lavDir.listFiles { f -> f.name.endsWith("_cal.acdb") }.orEmpty().sortedBy { it.name }) {
                val stockBytes = calFile.readBytes()
                val parsed = AcdbContainerParser.parse(stockBytes, calFile.absolutePath)
                if (parsed !is AcdbParseResult.Success) continue
                val legDb = (parsed.container as? ParsedAcdbContainer.LegacyQcmsnddb)?.db ?: continue

                val seenUnique = HashSet<Triple<UInt, UInt, Int>>()
                for (rec in legDb.parameters) {
                    if (!seenUnique.add(Triple(rec.moduleId, rec.paramId, rec.dataPoolOffset))) continue
                    val origPayload = legDb.readPayload(rec)
                    val decoded = AcdbCodecRegistry.decodeLegacy(rec, origPayload)
                    if (decoded is DecodedAcdbParam.GenericRaw) {
                        assertTrue(
                            "Known Legacy PID 0x${rec.paramId.toString(16)} failed decode in ${calFile.name}: ${decoded.decodeNote}",
                            decoded.decodeNote.isEmpty(),
                        )
                    } else {
                        totalLegacyTyped++
                    }
                    if (decoded is DecodedAcdbParam.LegacyMbdrc && decoded.config.header.numBands == 5) {
                        found5BandSpeakerMbdrc = true
                        assertEquals(-3.00, decoded.config.header.limiterThresholdDbfs, 0.05)
                        assertEquals(-25.00, decoded.config.bands[0].downCompThresholdDbfs, 0.05)
                        assertEquals(-5.00, decoded.config.bands[4].downCompThresholdDbfs, 0.05)
                    }
                    if (decoded is DecodedAcdbParam.LegacyIirBiquads) {
                        assertTrue(decoded.config.areAllStagesStable(margin = 1e-5))
                    }
                    assertArrayEquals(
                        "Legacy round-trip mismatch for MID=0x${rec.moduleId.toString(16)} PID=0x${rec.paramId.toString(16)} in ${calFile.name}",
                        origPayload,
                        decoded.encode(),
                    )
                }
            }
            assertTrue("Expected >30 typed Legacy QDSP6 payloads across lavender MTP/*.acdb", totalLegacyTyped > 30)
            assertTrue("Expected 5-band Speaker MBDRC in MTP_Speaker_cal.acdb", found5BandSpeakerMbdrc)
        }
    }

    private fun findNativeAcdbProbeForArm64Host(): File? {
        val arch = System.getProperty("os.arch").orEmpty().lowercase()
        if (!arch.contains("aarch64") && !arch.contains("arm64")) return null
        val candidates = listOf(
            File("../../app/src/main/jniLibs/arm64-v8a/libacdb_probe.so"),
            File("app/src/main/jniLibs/arm64-v8a/libacdb_probe.so"),
            File("/data/data/com.termux/files/home/nlsound-app/app/src/main/jniLibs/arm64-v8a/libacdb_probe.so"),
        )
        return candidates.firstOrNull { it.isFile && it.canExecute() }
    }

    private fun runNativeVerify(
        probeBin: File,
        acdbBytes: ByteArray,
        requireVendorLib: Boolean,
    ): AcdbVerificationReport {
        val tmp = File.createTempFile("nls_stage3_test_", ".acdb")
        try {
            tmp.writeBytes(acdbBytes)
            val cmd = mutableListOf(probeBin.absolutePath)
            if (requireVendorLib) {
                cmd += "--require-vendor"
            } else {
                cmd += "--structural-only"
            }
            cmd += "--verify"
            cmd += tmp.absolutePath
            val proc = ProcessBuilder(cmd).redirectErrorStream(false).start()
            val stdout = proc.inputStream.bufferedReader().readText()
            proc.waitFor(15, TimeUnit.SECONDS)
            val parsed = AcdbPureKotlinVerifier.parseNativeProbeJson(stdout)
            assertNotNull("Failed to parse acdb_probe JSON from: $stdout", parsed)
            return parsed!!
        } finally {
            tmp.delete()
        }
    }
}
