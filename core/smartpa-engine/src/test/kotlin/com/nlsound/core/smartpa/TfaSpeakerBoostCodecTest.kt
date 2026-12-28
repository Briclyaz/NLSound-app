package com.nlsound.core.smartpa

import com.nlsound.core.smartpa.codec.tfa.TfaDspPayload
import com.nlsound.core.smartpa.codec.tfa.TfaSpeakerBoostCodec
import com.nlsound.core.smartpa.model.AmpFilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class TfaSpeakerBoostCodecTest {

    @Test
    fun encodesAndDecodesSyntheticBqfbHpfPreservingHeadroom() {
        val encoded = TfaSpeakerBoostCodec.encodeBiquadSlot(
            filterType = AmpFilterType.HPF,
            frequencyHz = 112.0,
            q = 0.707,
            gainDb = 0.0,
            passbandGainDb = -10.0,
            sampleRateHz = 48000,
        )
        assertNotNull(encoded)
        val blob = ByteArray(6 + 18)
        blob[0] = 0x00
        blob[1] = 0x82.toByte()
        blob[2] = 0x00
        for (i in 0 until 6) {
            TfaSpeakerBoostCodec.writeS24Be(blob, 6 + i * 3, encoded!![i])
        }
        val parsed = TfaSpeakerBoostCodec.detectAndParse(blob) as? TfaDspPayload.Bqfb
        assertNotNull(parsed)
        val band = parsed!!.slots[0].band
        assertEquals(AmpFilterType.HPF, band.filterType)
        assertTrue("Expected ~112 Hz, got ${band.frequencyHz}", abs(band.frequencyHz - 112.0) < 5.0)
        assertTrue("Expected ~-10 dB headroom, got ${band.passbandGainDb}", abs(band.passbandGainDb - (-10.0)) < 0.8)

        // Retune to 60 Hz while preserving headroom
        val patched = TfaSpeakerBoostCodec.patchBqfbSlot(
            stockPayload = blob,
            slotIndex = 0,
            filterType = AmpFilterType.HPF,
            frequencyHz = 60.0,
            q = band.q,
            gainDb = 0.0,
            passbandGainDb = band.passbandGainDb,
            bypassed = false,
        )
        assertNotNull(patched)
        val reparsed = TfaSpeakerBoostCodec.detectAndParse(patched!!) as TfaDspPayload.Bqfb
        assertEquals(AmpFilterType.HPF, reparsed.slots[0].band.filterType)
        assertTrue("Expected ~60 Hz, got ${reparsed.slots[0].band.frequencyHz}", abs(reparsed.slots[0].band.frequencyHz - 60.0) < 5.0)
        assertTrue(abs(reparsed.slots[0].band.passbandGainDb - (-10.0)) < 0.8)
    }

    @Test
    fun parsesAndPatchesSbAlgoParams() {
        val blob = ByteArray(3 + 40 * 3)
        blob[0] = 0x00
        blob[1] = 0x81.toByte()
        blob[2] = 0x00
        TfaSpeakerBoostCodec.writeS24Be(blob, 3, 0x810014)
        TfaSpeakerBoostCodec.writeS24Be(blob, 6, 1)
        TfaSpeakerBoostCodec.writeS24Be(blob, 9, 1)
        TfaSpeakerBoostCodec.writeS24Be(blob, 12, 1)
        val parsed = TfaSpeakerBoostCodec.detectAndParse(blob) as? TfaDspPayload.SbAlgoParams
        assertNotNull(parsed)
        assertEquals(listOf(true, true, true), parsed!!.enableFlags)
        val patched = TfaSpeakerBoostCodec.patchSbAlgoWord(blob, 2, 0)!!
        val reparsed = TfaSpeakerBoostCodec.detectAndParse(patched) as TfaDspPayload.SbAlgoParams
        assertEquals(listOf(true, false, true), reparsed.enableFlags)
    }

    @Test
    fun parsesAndPatchesSbLsModelAndExcursionCurve() {
        val blob = ByteArray(3 + 64 * 3)
        blob[0] = 0x00
        blob[1] = 0x81.toByte()
        blob[2] = 0x06
        // Ch0: f0=540 Hz, Xmax=0.66 mm (Q20), Q=2.7 (Q16), Tmax=100 C (Q15)
        TfaSpeakerBoostCodec.writeS24Be(blob, 3 + 0 * 3, 540)
        TfaSpeakerBoostCodec.writeS24Be(blob, 3 + 1 * 3, (0.66 * 1_048_576.0).toInt())
        TfaSpeakerBoostCodec.writeS24Be(blob, 3 + 6 * 3, (2.7 * 65_536.0).toInt())
        TfaSpeakerBoostCodec.writeS24Be(blob, 3 + 25 * 3, 100 * 32_768)
        // Ch1: f0=740 Hz, Xmax=0.90 mm (Q20), Q=2.6 (Q16), Tmax=100 C (Q15)
        TfaSpeakerBoostCodec.writeS24Be(blob, 3 + 32 * 3, 740)
        TfaSpeakerBoostCodec.writeS24Be(blob, 3 + 33 * 3, (0.90 * 1_048_576.0).toInt())
        TfaSpeakerBoostCodec.writeS24Be(blob, 3 + 38 * 3, (2.6 * 65_536.0).toInt())
        TfaSpeakerBoostCodec.writeS24Be(blob, 3 + 57 * 3, 100 * 32_768)

        val parsed = TfaSpeakerBoostCodec.detectAndParse(blob) as? TfaDspPayload.SbLsModel
        assertNotNull(parsed)
        assertEquals(listOf(540, 740), parsed!!.channelF0Hz)
        assertTrue(abs(parsed.channelXmaxMm[0] - 0.66) < 0.01)
        assertTrue(abs(parsed.channelXmaxMm[1] - 0.90) < 0.01)
        assertEquals(listOf(100, 100), parsed.channelTmaxC)

        val patched = TfaSpeakerBoostCodec.patchSbAlgoWord(blob, 1, (0.80 * 1_048_576.0).toInt())!!
        val reparsed = TfaSpeakerBoostCodec.detectAndParse(patched) as TfaDspPayload.SbLsModel
        assertTrue(abs(reparsed.channelXmaxMm[0] - 0.80) < 0.01)

        val freqs = doubleArrayOf(100.0, 540.0, 2000.0)
        val stockEx = TfaSpeakerBoostCodec.evaluateExcursionModelDb(540.0, 2.7, 0.0, freqs)
        assertTrue("Resonance peak at f0 should exceed 100 Hz", stockEx[1] > stockEx[0])
        assertTrue("Resonance peak at f0 should exceed 2 kHz", stockEx[1] > stockEx[2])
        val shiftedEx = TfaSpeakerBoostCodec.evaluateExcursionModelDb(540.0, 2.7, -3.0, freqs)
        assertTrue(abs((stockEx[1] - shiftedEx[1]) - 3.0) < 0.05)
    }

    @Test
    fun verifiesRealDumpExistsSanity() {
        val f = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
        if (!f.isFile) return
        assertTrue(f.length() > 100_000L)
    }
}
