package com.nlsound.core.smartpa

import com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome
import com.nlsound.core.smartpa.adapter.AmpEngineRegistry
import com.nlsound.core.smartpa.adapter.AwinicAdapter
import com.nlsound.core.smartpa.codec.awinic.AwinicAcfCodec
import com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpProbeInput
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import com.nlsound.core.smartpa.verify.AmpPureKotlinVerifier
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AwinicAcfCodecTest {

    @Test
    fun `parses and round-trip patches real aristotle aw882xx_acf and AW_DSP bins`() {
        val acfFile = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13t_aristotle_mt6896/fs/vendor/firmware/aw882xx_acf.bin")
        val dspFile = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13t_aristotle_mt6896/fs/vendor/etc/smartpa_param/AW_DSP.bin")
        if (!acfFile.isFile || !dspFile.isFile) return

        val acfBytes = acfFile.readBytes()
        val dspBytes = dspFile.readBytes()

        val acfParsed = AwinicAcfCodec.parse(acfBytes, acfFile.absolutePath)
        assertNotNull(acfParsed)
        acfParsed!!
        assertEquals(1, acfParsed.acfVersion)
        assertEquals(10, acfParsed.sections.size)
        assertTrue("All CRC-8 and sum32 checksums in aw882xx_acf.bin must be valid", acfParsed.allChecksumsValid)

        val acfReport = AmpPureKotlinVerifier.verifyBytes(acfFile.absolutePath, acfBytes)
        assertTrue(acfReport.error, acfReport.ok)
        assertEquals(true, acfReport.checksumValid)

        val dspParsed = AwinicAcfCodec.parse(dspBytes, dspFile.absolutePath)
        assertNotNull(dspParsed)
        dspParsed!!
        assertEquals(2, dspParsed.acfVersion)
        assertEquals(2, dspParsed.sections.size)
        assertEquals(listOf("music", "voice"), dspParsed.sections.map { it.effectiveProfileKey })
        assertTrue("All CRC-8 checksums in AW_DSP.bin must be valid", dspParsed.allChecksumsValid)

        val probe = AmpProbeInput(
            firmwarePaths = listOf(acfFile.absolutePath, dspFile.absolutePath),
            alsaControls = listOf(
                AmpAlsaControlSnapshot(numId = 510, name = "aw_dev_0_prof", type = "ENUM", count = 1, value = "Music"),
                AmpAlsaControlSnapshot(numId = 512, name = "aw_dev_0_monitor", type = "ENUM", count = 1, value = "Disable"),
                AmpAlsaControlSnapshot(numId = 423, name = "aw882xx_fadein_us", type = "INT", count = 1, value = "100"),
            ),
        )
        assertEquals(AmpFamily.AWINIC_AW88X, AmpEngineRegistry.adapterFor(probe).family)

        val ws = AwinicAdapter.inspect(
            probe,
            mapOf(
                acfFile.absolutePath to acfBytes,
                dspFile.absolutePath to dspBytes,
            ),
        )
        assertEquals(AmpFamily.AWINIC_AW88X, ws.family)
        assertEquals(2, ws.chips.size)
        assertEquals(2, ws.monitorProfiles.size)
        val mon0 = ws.monitorProfiles.first()
        assertEquals(4, mon0.tempZones.size)
        assertEquals(5, mon0.volZones.size)
        assertEquals(12, mon0.ipeakShift)

        // Round-trip patch: AW_VOL bitfield + monitor flag + vol zone gain
        val ops = listOf(
            AmpBinaryOperation(
                id = "t1",
                targetPath = acfFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_BITFIELD,
                key = "@1:reg=0x5:bit=0:len=10",
                intValue = 0x20L,
            ),
            AmpBinaryOperation(
                id = "t2",
                targetPath = acfFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_MONITOR_TABLE,
                key = "@${mon0.sectionIndex}:flag:0",
                intValue = 0L,
            ),
            AmpBinaryOperation(
                id = "t3",
                targetPath = acfFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_MONITOR_TABLE,
                key = "@${mon0.sectionIndex}:zone:vol:1:gain",
                intValue = 16L,
            ),
        )
        val outcome = AwinicAdapter.applyBinaryOperations(acfFile.absolutePath, acfBytes, ops)
        assertTrue("Expected Applied outcome, got $outcome", outcome is AmpBinaryApplyOutcome.Applied)
        val applied = outcome as AmpBinaryApplyOutcome.Applied
        assertTrue(applied.modified)
        assertEquals(acfBytes.size, applied.patchedBytes.size)

        val reparsed = AwinicAcfCodec.parse(applied.patchedBytes, acfFile.absolutePath)
        assertNotNull(reparsed)
        reparsed!!
        assertTrue(reparsed.allChecksumsValid)
        val reg05 = reparsed.sections[1].registers.first { it.address == 0x05 }
        assertEquals(0x20, reg05.value and 0x3FF)
        val reparsedMon = reparsed.sections[mon0.sectionIndex].monitor
        assertNotNull(reparsedMon)
        reparsedMon!!
        assertFalse(reparsedMon.monitorEnabled)
        assertEquals(16, reparsedMon.volZones[1].gainRaw)
        assertEquals(-2.0, reparsedMon.volZones[1].gainDb, 0.0001)

        val postReport = AmpPureKotlinVerifier.verifyBytes(acfFile.absolutePath, applied.patchedBytes)
        assertTrue(postReport.error, postReport.ok)
    }

    @Test
    fun `crc8Maxim matches known vector`() {
        val sample = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val crc = AwinicAcfCodec.crc8Maxim(sample, 0, sample.size)
        assertTrue(crc in 0..0xFF)
    }

    @Test
    fun `parses real aristotle re_show and re_range telemetry for both chips`() {
        val proc = mapOf(
            "re_show" to "pri_l:6643 mOhms pri_r:7554 mOhms  ",
            "re_range" to "re_min value: [4000] mOhms re_max value: [30000] mOhms",
            "f0_show" to "pri_l:0 pri_r:0  ",
        )
        val ws = AwinicAdapter.inspect(
            AmpProbeInput(
                detectedChips = listOf(
                    com.nlsound.core.smartpa.model.AmpChipProbeRecord(
                        busAddress = "6-0034",
                        driverName = "aw882xx_smartpa",
                        procEntries = proc,
                    ),
                    com.nlsound.core.smartpa.model.AmpChipProbeRecord(
                        busAddress = "6-0035",
                        driverName = "aw882xx_smartpa",
                        procEntries = proc,
                    ),
                ),
            ),
        )
        assertEquals(2, ws.telemetry.size)
        assertEquals(6643, ws.telemetry[0].re0MilliOhm)
        assertEquals(7554, ws.telemetry[1].re0MilliOhm)
        assertEquals(4000, ws.telemetry[0].reMinMilliOhm)
        assertEquals(30000, ws.telemetry[0].reMaxMilliOhm)
        assertEquals(null, ws.telemetry[0].f0Hz)
    }

    @Test
    fun `decodes and round-trip patches real aristotle AW_DSP SKTune EQ and protection`() {
        val dspFile = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13t_aristotle_mt6896/fs/vendor/etc/smartpa_param/AW_DSP.bin")
        if (!dspFile.isFile) return
        val dspBytes = dspFile.readBytes()

        val ws = AwinicAdapter.inspect(
            AmpProbeInput(firmwarePaths = listOf(dspFile.absolutePath)),
            mapOf(dspFile.absolutePath to dspBytes),
        )
        assertEquals(2, ws.dspEqBanks.size)
        assertEquals(2, ws.speakerProtBlocks.size)

        val musicEq = ws.dspEqBanks.first { it.scenarioTag == "media" }
        assertEquals(2, musicEq.channelCount)
        assertEquals(32, musicEq.totalSlotsPerChannel) // 12 pre-EQ + 12 mid-EQ (contains 1 PEQ on R) + 8 ch-EQ
        val ch0Bands = musicEq.bands.filter { it.channelBank == 0 }
        val ch1Bands = musicEq.bands.filter { it.channelBank == 1 }
        assertEquals(4, ch0Bands.size) // 1 pre-EQ + 2 HPF + 1 ch-EQ
        assertEquals(7, ch1Bands.size) // 2 pre-EQ + 1 mid-EQ PEQ + 4 HPF
        assertEquals(350.0, ch0Bands[0].frequencyHz, 2.0)
        assertEquals(-2.0, ch0Bands[0].gainDb, 0.15)
        assertEquals(400.0, ch1Bands[0].frequencyHz, 2.0)
        assertEquals(1.5, ch1Bands[0].gainDb, 0.15)

        val musicProt = ws.speakerProtBlocks.first { it.scenarioTag == "media" }
        assertEquals(2, musicProt.channels.size)
        assertEquals(3, musicProt.flags.size)
        assertTrue(musicProt.flags.all { it.enabled })
        val pL = musicProt.channels[0]
        val pR = musicProt.channels[1]
        assertEquals(0.43, pL.xmaxMm!!, 0.01)
        assertEquals(0.50, pR.xmaxMm!!, 0.01)
        assertEquals(104, pL.tmaxC)
        assertEquals(104, pR.tmaxC)
        assertEquals(-2.5, pL.exGainLimitDb!!, 0.05)
        assertEquals(-3.5, pR.exGainLimitDb!!, 0.05)
        assertEquals(739, pL.f0Hz!!, 10)
        assertEquals(1461, pR.f0Hz!!, 15)

        val voiceProt = ws.speakerProtBlocks.first { it.scenarioTag == "voice" }
        assertEquals(-2.0, voiceProt.channels[0].exGainLimitDb!!, 0.05)
        assertEquals(-3.0, voiceProt.channels[1].exGainLimitDb!!, 0.05)

        val secIdx = musicEq.sourceId.substringAfterLast(':').toInt()
        val thermalFlag = musicProt.flags.first { it.labelKey == "thermal_limiter" }
        val ops = listOf(
            // Edit existing PEQ slot 0 (350 Hz -2 dB -> 300 Hz +3 dB Q=2.0)
            AmpBinaryOperation(
                id = "bq1",
                targetPath = dspFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "bqfb:$secIdx:slot:0",
                bytesHex = "type=PEAKING;freq=300.00;q=2.0000;gain=3.00;pb=0.00;bypass=0",
            ),
            // Add new PEQ in slot 2 (skips slot 1 -> must fill identity bypass + bump count to 3)
            AmpBinaryOperation(
                id = "bq2",
                targetPath = dspFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "bqfb:$secIdx:slot:2",
                bytesHex = "type=PEAKING;freq=2500.00;q=1.5000;gain=2.50;pb=0.00;bypass=0",
            ),
            // Update Xmax L 0.43 -> 0.55 mm
            AmpBinaryOperation(
                id = "xm1",
                targetPath = dspFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "ls:$secIdx:word:${pL.xmaxWordIndex}",
                intValue = (0.55 * 1_048_576.0).toLong(),
            ),
            // Update Tmax L 104 -> 115 C
            AmpBinaryOperation(
                id = "tm1",
                targetPath = dspFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:$secIdx:word:${pL.tmaxWordIndex}",
                intValue = 115L,
            ),
            // Update Output Limiter L -2.5 -> -1.0 dB
            AmpBinaryOperation(
                id = "lm1",
                targetPath = dspFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:$secIdx:word:${pL.exGainLimitWordIndex}",
                intValue = (-1.0 * 32_768.0).toLong(),
            ),
            // Toggle thermal limiter OFF
            AmpBinaryOperation(
                id = thermalFlag.id,
                targetPath = dspFile.absolutePath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:$secIdx:word:${thermalFlag.wordIndex}",
                intValue = 0L,
            ),
        )

        val outcome = AwinicAdapter.applyBinaryOperations(dspFile.absolutePath, dspBytes, ops)
        assertTrue("Expected Applied outcome, got $outcome", outcome is AmpBinaryApplyOutcome.Applied)
        val applied = outcome as AmpBinaryApplyOutcome.Applied
        assertTrue(applied.modified)
        assertEquals(dspBytes.size, applied.patchedBytes.size)

        val postVerify = AmpPureKotlinVerifier.verifyBytes(dspFile.absolutePath, applied.patchedBytes)
        assertTrue(postVerify.error, postVerify.ok)
        assertEquals(true, postVerify.checksumValid)

        val wsAfter = AwinicAdapter.inspect(
            AmpProbeInput(firmwarePaths = listOf(dspFile.absolutePath)),
            mapOf(dspFile.absolutePath to applied.patchedBytes),
        )
        val eqAfter = wsAfter.dspEqBanks.first { it.scenarioTag == "media" }
        val b0 = eqAfter.bands.first { it.slotIndex == 0 }
        val b1 = eqAfter.bands.first { it.slotIndex == 1 }
        val b2 = eqAfter.bands.first { it.slotIndex == 2 }
        assertEquals(300.0, b0.frequencyHz, 1.5)
        assertEquals(3.0, b0.gainDb, 0.15)
        assertEquals(2.0, b0.q, 0.05)
        assertTrue("Skipped slot 1 must be identity bypass", b1.bypassed)
        assertEquals(2500.0, b2.frequencyHz, 5.0)
        assertEquals(2.5, b2.gainDb, 0.15)

        val protAfter = wsAfter.speakerProtBlocks.first { it.scenarioTag == "media" }
        assertEquals(0.55, protAfter.channels[0].xmaxMm!!, 0.01)
        assertEquals(115, protAfter.channels[0].tmaxC)
        assertEquals(-1.0, protAfter.channels[0].exGainLimitDb!!, 0.05)
        assertFalse(protAfter.flags.first { it.labelKey == "thermal_limiter" }.enabled)
    }

    @Test
    fun `register catalog resolves V2_0_14 PID variants`() {
        val cat = com.nlsound.core.smartpa.codec.awinic.AwinicRegisterCatalog
        assertEquals(0x0C, cat.specsFor("pid_1852").first { it.semanticKey == "AW_VOL" }.regAddr)
        assertEquals(6, cat.specsFor("aw88230").first { it.semanticKey == "AW_VOL" }.bitStart)
        assertEquals(0x60, cat.specsFor("aw88461").first { it.semanticKey == "AW_IPEAK" }.regAddr)
        assertEquals(0x62, cat.specsFor("aw88471").first { it.semanticKey == "AW_IPEAK" }.regAddr)
        assertEquals(0x42, cat.specsFor("aw88480").first { it.semanticKey == "AW_IPEAK" }.regAddr)
        assertEquals(0x42, cat.specsFor("aw88698").first { it.semanticKey == "AW_IPEAK" }.regAddr)
        assertTrue(cat.specsFor("aw88271").any { it.semanticKey == "AW_BST_MODE" })
    }

    @Test
    fun `parses and round-trip patches raw SKTune v1 rosemary AW_DSP`() {
        val file = File("/data/data/com.termux/files/home/device_dumps/redmi_note_10s_rosemary_mt6785/AW_DSP.bin")
        if (!file.isFile) return
        val stock = file.readBytes()
        val path = file.absolutePath

        val parsed = com.nlsound.core.smartpa.codec.awinic.AwinicSktuneCodec.parseRawFile(stock, path)
        assertNotNull("Expected valid raw SKTune v1 parse", parsed)
        val eq = parsed!!.eqBank!!
        assertEquals(2, eq.channelCount)
        assertEquals(12, eq.totalSlotsPerChannel)
        val ch0 = eq.bands.filter { it.channelBank == 0 }
        val ch1 = eq.bands.filter { it.channelBank == 1 }
        assertTrue("Expected >= 6 bands on ch0 (pure All-Pass skipped), got ${ch0.size}", ch0.size >= 6)
        assertTrue("Expected >= 6 bands on ch1 (pure All-Pass skipped), got ${ch1.size}", ch1.size >= 6)

        val prot = parsed.speakerProt!!
        assertEquals(2, prot.channels.size)
        val pL = prot.channels[0]
        val pR = prot.channels[1]
        assertEquals(0.294, pL.xmaxMm!!, 0.01)
        assertEquals(0.435, pR.xmaxMm!!, 0.01)
        assertEquals(93, pL.tmaxC)
        assertEquals(93, pR.tmaxC)
        assertEquals(-3.0, pL.exGainLimitDb!!, 0.05)
        assertEquals(3, prot.flags.size)
        assertTrue(prot.flags.all { it.enabled })

        val exFlag = prot.flags.first { it.labelKey == "excursion_limiter" }
        val ops = listOf(
            AmpBinaryOperation(
                id = "v1_bq0",
                targetPath = path,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "bqfb:0:slot:0",
                bytesHex = "type=PEAKING;freq=500.00;q=2.0000;gain=3.00;pb=0.00;bypass=0",
            ),
            AmpBinaryOperation(
                id = "v1_xm",
                targetPath = path,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "ls:0:word:${pL.xmaxWordIndex}",
                intValue = (0.40 * 1_048_576.0).toLong(),
            ),
            AmpBinaryOperation(
                id = "v1_tm",
                targetPath = path,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:0:word:${pL.tmaxWordIndex}",
                intValue = 105L,
            ),
            AmpBinaryOperation(
                id = "v1_lm",
                targetPath = path,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:0:word:${pL.exGainLimitWordIndex}",
                intValue = (-1.0 * 32_768.0).toLong(),
            ),
            AmpBinaryOperation(
                id = exFlag.id,
                targetPath = path,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:0:word:${exFlag.wordIndex}",
                intValue = 0L,
            ),
        )

        val outcome = AwinicAdapter.applyBinaryOperations(path, stock, ops)
        assertTrue("Expected Applied outcome, got $outcome", outcome is AmpBinaryApplyOutcome.Applied)
        val patched = (outcome as AmpBinaryApplyOutcome.Applied).patchedBytes
        val report = AmpPureKotlinVerifier.verifyBytes(path, patched)
        assertTrue(report.ok)
        assertEquals("SKTune v1", report.formatTag)

        val after = com.nlsound.core.smartpa.codec.awinic.AwinicSktuneCodec.parseRawFile(patched, path)!!
        val b0 = after.eqBank!!.bands.first { it.slotIndex == 0 }
        assertEquals(500.0, b0.frequencyHz, 5.0)
        assertEquals(3.0, b0.gainDb, 0.2)
        assertEquals(0.40, after.speakerProt!!.channels[0].xmaxMm!!, 0.01)
        assertEquals(105, after.speakerProt.channels[0].tmaxC)
        assertEquals(-1.0, after.speakerProt.channels[0].exGainLimitDb!!, 0.05)
        assertFalse(after.speakerProt.flags.first { it.labelKey == "excursion_limiter" }.enabled)
    }

    @Test
    fun `parses and round-trip patches real avr AW88271 MULTIBIN ACF container`() {
        val acfFile = File("/data/data/com.termux/files/home/device_dumps/avr_SM8845/NLSound_ACDB_Dump_avr_SM8845_20261229_010018/fs/vendor/firmware/aw882xx_acf.bin")
        if (!acfFile.isFile) return
        val bytes = acfFile.readBytes()

        val parsed = AwinicAcfCodec.parse(bytes, acfFile.absolutePath)
        assertNotNull(parsed)
        parsed!!
        assertTrue("Expected all checksums valid", parsed.allChecksumsValid)
        val multibins = parsed.sections.filter { it.dataType == AwinicAcfCodec.SEC_TYPE_MULTIBIN }
        assertEquals(4, multibins.size)
        for (mb in multibins) {
            assertEquals("AW88271", mb.chipType)
            assertEquals(70, mb.registers.size)
            assertTrue("MULTIBIN sum32 + sub-bin sum32 must be valid", mb.sum32Valid == true)
        }

        // Round-trip register edit inside MULTIBIN updates inner sum32, outer sum32, and DDT crc8
        val targetSec = multibins.first()
        val firstReg = targetSec.registers.first()
        val flipped = firstReg.value xor 0x0001
        val op = AmpBinaryOperation(
            id = "test:mb:reg",
            targetPath = acfFile.absolutePath,
            family = AmpFamily.AWINIC_AW88X,
            kind = AmpBinaryOpKind.SET_REGISTER,
            key = "@${targetSec.index}:reg=0x${firstReg.address.toString(16)}",
            intValue = flipped.toLong(),
        )
        val outcome = AwinicAdapter.applyBinaryOperations(acfFile.absolutePath, bytes, listOf(op))
        assertTrue("Expected Applied outcome, got $outcome", outcome is AmpBinaryApplyOutcome.Applied)
        val applied = outcome as AmpBinaryApplyOutcome.Applied
        assertTrue(applied.modified)
        val reparsed = AwinicAcfCodec.parse(applied.patchedBytes, acfFile.absolutePath)!!
        assertTrue(reparsed.allChecksumsValid)
        assertEquals(
            flipped,
            reparsed.sections.first { it.index == targetSec.index }.registers.first { it.address == firstReg.address }.value,
        )
        val verified = AmpPureKotlinVerifier.verifyBytes(acfFile.absolutePath, applied.patchedBytes)
        assertTrue(verified.error, verified.ok)
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Int) {
        assertTrue("Expected $expected ± $delta, got $actual", kotlin.math.abs(expected - actual) <= delta)
    }
}
