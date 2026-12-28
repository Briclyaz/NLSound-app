package com.nlsound.core.audio

import com.nlsound.core.audio.acdb.AcdbContainerParser
import com.nlsound.core.audio.acdb.AcdbParseResult
import com.nlsound.core.audio.acdb.ParsedAcdbContainer
import com.nlsound.core.audio.acdb.awinic.AcdbAwinicSktuneBridge
import com.nlsound.core.smartpa.codec.awinic.AwinicSktuneV6Codec
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcdbAwinicSktuneBridgeTest {

    @Test
    fun `discovers and round-trip patches real QRD_acdb_cal SKTune v6_v7 blobs`() {
        val acdbFile = File("/storage/emulated/0/Download/exteraGram/QRD_acdb_cal.acdb")
        if (!acdbFile.isFile) return
        val acdbBytes = acdbFile.readBytes()
        val acdbPath = acdbFile.absolutePath

        val baseWs = AmpWorkspaceSnapshot(family = AmpFamily.UNKNOWN)
        val ws = AcdbAwinicSktuneBridge.enrichWorkspaceWithAcdbAwinicSktune(
            workspace = baseWs,
            acdbFiles = mapOf(acdbPath to acdbBytes),
        )

        assertEquals(AmpFamily.AWINIC_AW88X, ws.family)
        assertEquals("Expected exactly 3 primary SKTune v6/v7 EQ banks (secondary post-effect excluded)", 3, ws.dspEqBanks.size)
        assertEquals("Expected exactly 3 primary SKTune v6/v7 speaker protection blocks", 3, ws.speakerProtBlocks.size)
        assertEquals("Expected exactly 1 secondary DSP post-effect module toggle", 1, ws.dspModuleToggles.size)
        val postToggle = ws.dspModuleToggles.first()
        assertTrue(postToggle.stockEnabled)
        assertEquals(5, postToggle.activeScenarioCount)
        assertEquals(6, postToggle.totalScenarioCount)
        assertTrue(postToggle.paramHex.equals("0x10013d14", ignoreCase = true))

        val prot0 = ws.speakerProtBlocks.first()
        val eq0 = ws.dspEqBanks.first { it.sourceId == prot0.sourceId }
        val poolKey = eq0.sourceId.substringAfterLast(':')
        assertEquals(2, eq0.channelCount)
        assertEquals(14, eq0.totalSlotsPerChannel)

        val ch0 = eq0.bands.filter { it.channelBank == 0 }
        val ch1 = eq0.bands.filter { it.channelBank == 1 }
        assertTrue("Ch0 should have active Post-PEQ and HPF bands", ch0.size >= 5)
        assertTrue("Ch1 should have active Post-PEQ and HPF bands", ch1.size >= 3)

        val postBand0 = eq0.bands.first { it.slotIndex == 0 }
        assertTrue("Expected first Post-PEQ band around 450-900 Hz, got ${postBand0.frequencyHz}", postBand0.frequencyHz in 400.0..1000.0)
        assertEquals(-6.0, postBand0.gainDb, 0.1)

        assertEquals(2, prot0.channels.size)
        val pL = prot0.channels[0]
        val pR = prot0.channels[1]
        assertEquals(0.395, pL.xmaxMm!!, 0.005)
        assertEquals(0.500, pR.xmaxMm!!, 0.005)
        assertEquals(100, pL.tmaxC)
        assertEquals(100, pR.tmaxC)
        assertEquals(886, pL.f0Hz!!, 5)
        assertEquals(-3.0, pL.exGainLimitDb!!, 0.1)

        val exFlag = prot0.flags.first { it.labelKey == "excursion_limiter" }
        val ops = listOf(
            // Edit Post-PEQ slot 0 -> 700 Hz, -3.0 dB, Q=2.5
            AmpBinaryOperation(
                id = "skt_bq0",
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "bqfb:$poolKey:slot:0",
                bytesHex = "type=PEAKING;freq=700.00;q=2.5000;gain=-3.00;pb=0.00;bypass=0",
            ),
            // Enable Pre-PEQ slot 6 -> 120 Hz, +4.0 dB, Q=1.2
            AmpBinaryOperation(
                id = "skt_bq6",
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "bqfb:$poolKey:slot:6",
                bytesHex = "type=PEAKING;freq=120.00;q=1.2000;gain=4.00;pb=0.00;bypass=0",
            ),
            // Xmax L 0.395 -> 0.52 mm
            AmpBinaryOperation(
                id = "skt_xm",
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "ls:$poolKey:word:${pL.xmaxWordIndex}",
                intValue = (0.52 * 1_048_576.0).toLong(),
            ),
            // Tmax L 100 -> 115 C
            AmpBinaryOperation(
                id = "skt_tm",
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:$poolKey:word:${pL.tmaxWordIndex}",
                intValue = 115L,
            ),
            // Limiter L -3.0 -> -1.0 dB
            AmpBinaryOperation(
                id = "skt_lm",
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:$poolKey:word:${pL.exGainLimitWordIndex}",
                intValue = (-1.0 * 32_768.0).toLong(),
            ),
            // Toggle excursion limiter OFF
            AmpBinaryOperation(
                id = exFlag.id,
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:$poolKey:word:${exFlag.wordIndex}",
                intValue = 0L,
            ),
            // Toggle secondary DSP post-effect module OFF (CoW must NOT affect primary 0x4b75/0x10013d11)
            AmpBinaryOperation(
                id = postToggle.id,
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "mod_en:${postToggle.subgraphHex}:${postToggle.instanceHex}:${postToggle.paramHex}",
                intValue = 0L,
            ),
        )

        val rebuild = AcdbAwinicSktuneBridge.applySmartPaAcdbOperations(acdbBytes, acdbPath, ops)
        assertNotNull("Expected rebuilt ACDB result", rebuild)
        val rebuiltBytes = rebuild!!.bytes

        // Verify ACDB container structure & both SKTune checksums on rebuilt blob
        val reParsed = AcdbContainerParser.parse(rebuiltBytes, acdbPath)
        assertTrue(reParsed is AcdbParseResult.Success)
        val arDb = ((reParsed as AcdbParseResult.Success).container as ParsedAcdbContainer.AudioReach).db
        val sktCheck = arDb.parameters
            .distinctBy { it.poolOffset }
            .mapNotNull { rec ->
                val pk = "0x${rec.poolOffset.toString(16)}"
                AwinicSktuneV6Codec.detectAndParse(arDb.readPayload(rec), acdbPath, pk)
            }
            .firstOrNull { parsed ->
                parsed.eqBank?.bands?.any { it.slotIndex == 0 && kotlin.math.abs(it.frequencyHz - 700.0) < 1.0 } == true
            }
        assertNotNull("Expected CoW-rebuilt SKTune v6/v7 record with patched 700 Hz band", sktCheck)
        assertTrue("Inner 0xB0 signed-byte sum must be valid", sktCheck!!.checksumOk)
        assertTrue("Outer 0x78 CRC-8/MAXIM must be valid", sktCheck.crc8Ok)

        val eqAfter = sktCheck.eqBank!!
        val b0 = eqAfter.bands.first { it.slotIndex == 0 }
        val b6 = eqAfter.bands.first { it.slotIndex == 6 }
        assertEquals(700.0, b0.frequencyHz, 0.5)
        assertEquals(-3.0, b0.gainDb, 0.05)
        assertEquals(2.5, b0.q, 0.05)
        assertEquals(120.0, b6.frequencyHz, 0.5)
        assertEquals(4.0, b6.gainDb, 0.05)
        assertEquals(1.2, b6.q, 0.05)

        val protAfter = sktCheck.speakerProt!!
        assertEquals(0.52, protAfter.channels[0].xmaxMm!!, 0.005)
        assertEquals(115, protAfter.channels[0].tmaxC)
        assertEquals(-1.0, protAfter.channels[0].exGainLimitDb!!, 0.05)
        assertFalse(protAfter.flags.first { it.labelKey == "excursion_limiter" }.enabled)

        // Verify secondary post-effect (0x4b7a / 0x10013d14) is OFF on all 6 scenarios
        val postAfter = arDb.parameters.filter {
            it.subgraphId == 0xb0000002u && it.instanceId == 0x4b7au && it.paramId == 0x10013d14u
        }
        assertEquals(6, postAfter.size)
        assertTrue(
            "All secondary post-effect enable records must be 0 after CoW patch",
            postAfter.all { arDb.readPayload(it).first().toInt() == 0 },
        )

        // Verify primary aw_skt_module (0x4b75 / 0x10013d11) sharing stock pool 0x17384 is untouched (still 1)
        val primaryAfter = arDb.parameters.filter {
            it.subgraphId == 0xb0000002u && it.instanceId == 0x4b75u && it.paramId == 0x10013d11u
        }
        assertEquals(6, primaryAfter.size)
        assertTrue(
            "Primary aw_skt_module enable records must stay 1 (CoW isolation)",
            primaryAfter.all { arDb.readPayload(it).first().toInt() == 1 },
        )

        // Verify full TLV post-effect discovery on QRD_acdb_cal.acdb (4 non-zero 7272B profiles)
        assertEquals("Expected 4 non-zero post-effect profiles", 4, ws.postEffectProfiles.size)
        val kv4 = ws.postEffectProfiles.firstOrNull { it.mbdrc?.enabled == true }
        assertNotNull("Expected kv=4 profile with enabled 5-band MBDRC", kv4)
        assertEquals(3, kv4!!.mbdrc!!.bandCount)
        assertEquals(400.0, kv4.mbdrc!!.xoverFreqsHz[0], 0.5)
        assertEquals(-0.3, kv4.limiter!!.thresholdDb, 0.05)
        assertEquals(1.6, kv4.drc!!.ratio, 0.05)
        assertEquals(2, kv4.eqBlocks.size)
        assertEquals(12, kv4.phase!!.slots.size)

        // Round-trip CoW patch on post-effect TLV sub-modules
        val pePool = kv4.poolKey
        val peOps = listOf(
            AmpBinaryOperation(
                id = "pe_lim",
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "pe_f32:$pePool:${kv4.limiter!!.thrOffL},${kv4.limiter!!.thrOffR}",
                floatValue = -1.5,
            ),
            AmpBinaryOperation(
                id = "pe_xover",
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "pe_f32:$pePool:${kv4.mbdrc!!.xoverOffsetsL[0]},${kv4.mbdrc!!.xoverOffsetsR[0]}",
                floatValue = 500.0,
            ),
            AmpBinaryOperation(
                id = "pe_phase_en",
                targetPath = acdbPath,
                family = AmpFamily.AWINIC_AW88X,
                kind = AmpBinaryOpKind.SET_DSP_PARAM,
                key = "pe_u32:$pePool:${kv4.phase!!.enableOff}",
                intValue = 1L,
            ),
        )
        val peRebuild = AcdbAwinicSktuneBridge.applySmartPaAcdbOperations(acdbBytes, acdbPath, peOps)
        assertNotNull("Expected rebuilt ACDB for post-effect ops", peRebuild)
        val peReparsed = AcdbContainerParser.parse(peRebuild!!.bytes, acdbPath) as AcdbParseResult.Success
        val peDb = (peReparsed.container as ParsedAcdbContainer.AudioReach).db
        val peAfter = peDb.parameters.distinctBy { it.poolOffset }.mapNotNull { rec ->
            com.nlsound.core.smartpa.codec.awinic.AwinicSktunePostEffectCodec.detectAndParse(
                peDb.readPayload(rec), acdbPath, "0x${rec.poolOffset.toString(16)}",
            )
        }.firstOrNull { it.limiter != null && kotlin.math.abs(it.limiter!!.thresholdDb - (-1.5)) < 0.05 }
        assertNotNull("Expected CoW-rebuilt post-effect profile with limiter=-1.5 dB", peAfter)
        assertEquals(500.0, peAfter!!.mbdrc!!.xoverFreqsHz[0], 0.5)
        assertTrue(peAfter.phase!!.enabled)

        // Verify ACDB Tuner Inspector attaches vendorSmartPaDsp to SPEAKER tract
        val inspectorWs = com.nlsound.core.audio.acdb.tuner.AcdbTunerInspector.inspectFiles(
            stockFiles = mapOf(acdbPath to acdbBytes),
        )
        val spkVendor = inspectorWs.tracts[com.nlsound.core.audio.acdb.AcdbTractCategory.SPEAKER]?.vendorSmartPaDsp
        assertNotNull("Expected vendorSmartPaDsp on SPEAKER tract", spkVendor)
        assertEquals(3, spkVendor!!.dspEqBanks.size)
        assertEquals(3, spkVendor.speakerProtBlocks.size)
        assertEquals(1, spkVendor.dspModuleToggles.size)
        assertEquals(4, spkVendor.postEffectProfiles.size)
    }

    @Test
    fun `resolves CKV scenario tags from external XML dictionaries`() {
        val acdbFile = File("/storage/emulated/0/Download/exteraGram/QRD_acdb_cal.acdb")
        if (!acdbFile.isFile) return
        val acdbBytes = acdbFile.readBytes()
        val acdbPath = acdbFile.absolutePath

        val kvhXml = """
            <keys_and_values>
                <key name="AW_SCENE" id="0xec000000">
                    <value name="AW_RINGTONE" val="0x4"/>
                </key>
            </keys_and_values>
        """.trimIndent()
        val usecaseXml = """
            <usecase_kv_manager>
                <cal_kv key="0xec000000" value="0x1"/> <!-- AW_MUSIC -->
                <custom-config key="voice_call">
                    <cal_kv key="0xec000000" value="0x2"/>
                </custom-config>
            </usecase_kv_manager>
        """.trimIndent()
        val dict = com.nlsound.core.audio.acdb.AcdbContainerParser.buildAudioReachDictionary(
            kvh2XmlTexts = listOf(kvhXml),
            usecaseKvXmlTexts = listOf(usecaseXml),
        )
        val ws = AcdbAwinicSktuneBridge.enrichWorkspaceWithAcdbAwinicSktune(
            workspace = AmpWorkspaceSnapshot(family = AmpFamily.UNKNOWN),
            acdbFiles = mapOf(acdbPath to acdbBytes),
            audioReachDictionary = dict,
        )
        val tags = ws.dspEqBanks.map { it.scenarioTag }.toSet()
        assertTrue("Expected media tag from XML comment, got $tags", "media" in tags)
        assertTrue("Expected voice tag from custom-config, got $tags", "voice" in tags)
        assertTrue("Expected ringtone tag from kvh2xml, got $tags", "ringtone" in tags)
    }

    @Test
    fun `resolveDeviceValueName ignores built-in PAL fallbacks for KEY_SPEAKER_ROTATION`() {
        val emptyDict = com.nlsound.core.audio.acdb.AcdbExternalDictionary()
        assertEquals(null, emptyDict.resolveDeviceValueName(com.nlsound.core.audio.acdb.AcdbKeyCatalog.KEY_SPEAKER_ROTATION, 0u))
        assertEquals(null, emptyDict.resolveDeviceValueName(com.nlsound.core.audio.acdb.AcdbKeyCatalog.KEY_SPEAKER_ROTATION, 1u))
        assertEquals(null, emptyDict.resolveDeviceValueName(com.nlsound.core.audio.acdb.AcdbKeyCatalog.KEY_SPEAKER_ROTATION, 3u))
        // Built-in fallback still works via resolveValueName
        assertEquals("Rot_0", emptyDict.resolveValueName(com.nlsound.core.audio.acdb.AcdbKeyCatalog.KEY_SPEAKER_ROTATION, 0u))

        // Device XML entry takes precedence
        val xmlDict = com.nlsound.core.audio.acdb.AcdbExternalDictionary(
            valueNames = mapOf(
                com.nlsound.core.audio.acdb.AcdbKeyCatalog.KEY_SPEAKER_ROTATION to mapOf(0u to "CUSTOM_MEDIA"),
            ),
        )
        assertEquals("CUSTOM_MEDIA", xmlDict.resolveDeviceValueName(com.nlsound.core.audio.acdb.AcdbKeyCatalog.KEY_SPEAKER_ROTATION, 0u))
        assertEquals(null, xmlDict.resolveDeviceValueName(com.nlsound.core.audio.acdb.AcdbKeyCatalog.KEY_SPEAKER_ROTATION, 1u))
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Int) {
        assertTrue("Expected $expected ± $delta, got $actual", kotlin.math.abs(expected - actual) <= delta)
    }
}
