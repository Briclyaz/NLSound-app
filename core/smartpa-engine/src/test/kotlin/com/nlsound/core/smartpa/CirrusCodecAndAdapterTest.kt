package com.nlsound.core.smartpa

import com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome
import com.nlsound.core.smartpa.adapter.AmpEngineRegistry
import com.nlsound.core.smartpa.adapter.CirrusAdapter
import com.nlsound.core.smartpa.codec.cirrus.CirrusControlCatalog
import com.nlsound.core.smartpa.codec.cirrus.CirrusWmdrCodec
import com.nlsound.core.smartpa.codec.cirrus.CirrusWmfwCodec
import com.nlsound.core.smartpa.codec.cirrus.WmfwAlgControlBlock
import com.nlsound.core.smartpa.codec.cirrus.WmfwControlDef
import com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot
import com.nlsound.core.smartpa.model.AmpBusType
import com.nlsound.core.smartpa.model.AmpChannelRole
import com.nlsound.core.smartpa.model.AmpChipProbeRecord
import com.nlsound.core.smartpa.model.AmpControlValueType
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpProbeInput
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CirrusCodecAndAdapterTest {

    private val ishtarFwDir = "/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs/odm/firmware"

    @Test
    fun halo24PackUnpackRoundTripIsLossless() {
        val sampleWords = intArrayOf(0x0005B2, 0x000004, 0x000300, 0x80D44F, 0x7E5A1E, 0x00BB80, 0xFFFFFF, 0x000000)
        val packed = ByteArray(24)
        CirrusWmfwCodec.packHalo24Quad(sampleWords[0], sampleWords[1], sampleWords[2], sampleWords[3], packed, 0)
        CirrusWmfwCodec.packHalo24Quad(sampleWords[4], sampleWords[5], sampleWords[6], sampleWords[7], packed, 12)
        val unpacked = CirrusWmfwCodec.unpackHalo24(packed, 0, packed.size)
        assertEquals(sampleWords.toList(), unpacked.toList())
    }

    @Test
    fun realIshtarWmfwFilesParseCompletely() {
        val files = listOf("cs35l41-dsp1-spk-prot.wmfw", "cs35l41-dsp1-spk-cali.wmfw")
        for (name in files) {
            val file = File(ishtarFwDir, name)
            if (!file.isFile) continue
            val parsed = CirrusWmfwCodec.parse(file.readBytes(), file.absolutePath)
            assertTrue("Expected valid WMFW for $name, got: ${parsed.error}", parsed.valid)
            assertEquals(3, parsed.formatVersion)
            assertEquals(CirrusWmfwCodec.CORE_HALO, parsed.coreType)
            assertEquals("HALO", parsed.coreName)

            val idHdr = parsed.haloIdHeader
            assertNotNull("Expected HALO_ID_HDR in $name", idHdr)
            assertEquals(0x0400A4, idHdr!!.fwId)
            assertEquals(2, idHdr.algorithms.size)
            assertEquals(0x0000CD, idHdr.algorithms[0].algId)
            assertEquals("29.80.0", idHdr.algorithms[0].versionText)
            assertEquals(0x00F20B, idHdr.algorithms[1].algId)

            assertEquals(3, parsed.algorithmControls.size)
            assertEquals(14, parsed.algorithmControls[0].controls.size)
            assertEquals(36, parsed.algorithmControls[1].controls.size)
            assertEquals(13, parsed.algorithmControls[2].controls.size)
            val allNames = parsed.algorithmControls.flatMap { it.controls }.map { it.shortName }
            assertTrue("CSPL_ENABLE" in allNames)
            assertTrue("CAL_R" in allNames)
            assertTrue("DIAG_F0" in allNames)
            val updateCfg = parsed.algorithmControls[1].controls.first { it.shortName == "CSPL_UPDATE_PARAMS_CONFIG" }
            assertEquals(400, updateCfg.lengthBytes)
        }
    }

    @Test
    fun realIshtarWmdrFilesParseAndDecodePassports() {
        val protB = File(ishtarFwDir, "B-cs35l41-dsp1-spk-prot.bin")
        val protT = File(ishtarFwDir, "T-cs35l41-dsp1-spk-prot.bin")
        val caliB = File(ishtarFwDir, "B-cs35l41-dsp1-spk-cali.bin")
        val caliT = File(ishtarFwDir, "T-cs35l41-dsp1-spk-cali.bin")
        if (!protB.isFile) return

        val expectations = listOf(
            Triple(protB, "right", 4368),
            Triple(protT, "left", 4368),
            Triple(caliB, "right_cal", 828),
            Triple(caliT, "left_cal", 828),
        )
        for ((file, expectedGroup, expectedBlk1Len) in expectations) {
            if (!file.isFile) continue
            val parsed = CirrusWmdrCodec.parse(file.readBytes(), file.absolutePath)
            assertTrue("Expected valid WMDR for ${file.name}, got: ${parsed.error}", parsed.valid)
            assertEquals(1, parsed.formatVersion)
            assertEquals(CirrusWmfwCodec.CORE_HALO, parsed.coreType)
            assertEquals(4, parsed.blocks.size)
            assertEquals(expectedBlk1Len, parsed.blocks[1].lengthBytes)

            val pp = parsed.passport
            assertNotNull("Expected LabSuite JSON passport in ${file.name}", pp)
            assertEquals("CS35L41B", pp!!.amplifierModel)
            assertEquals(18.5, pp.amplifierGainDb!!, 0.001)
            assertEquals(48000, pp.sampleRateHz)
            assertEquals(expectedGroup, pp.deployGroup)
            assertEquals(24, pp.featureBlocks.size)

            val csplHdr = parsed.blocks[1].csplHeader
            assertNotNull("Expected CSPL header in ${file.name}", csplHdr)
            assertEquals(1236, csplHdr!!.platformId)
            assertEquals(48000, csplHdr.sampleRateHz)
            assertEquals(32, csplHdr.bufferSize)
        }
    }

    @Test
    fun rejectsMalformedOrTruncatedWmfwAndWmdr() {
        assertFalse(CirrusWmfwCodec.parse(ByteArray(10)).valid)
        assertFalse(CirrusWmfwCodec.parse("BAD!".toByteArray() + ByteArray(40)).valid)

        val badHdrWmfw = ByteArray(48)
        "WMFW".toByteArray().copyInto(badHdrWmfw, 0)
        writeU32Le(badHdrWmfw, 4, 99) // wrong header length
        badHdrWmfw[10] = 4
        badHdrWmfw[11] = 3
        assertFalse(CirrusWmfwCodec.parse(badHdrWmfw).valid)

        val truncWmdr = ByteArray(16 + 20 + 4)
        "WMDR".toByteArray().copyInto(truncWmdr, 0)
        writeU32Le(truncWmdr, 4, 16)
        truncWmdr[11] = 1
        truncWmdr[15] = 4
        writeU32Le(truncWmdr, 32, 64) // claims 64B, only 4B present
        assertFalse(CirrusWmdrCodec.parse(truncWmdr).valid)
    }

    @Test
    fun wmdrPatcherUpdatesU32H24AndBytesLosslessly() {
        val raw = ByteArray(16 + 20 + 8 + 20 + 12)
        "WMDR".toByteArray().copyInto(raw, 0)
        writeU32Le(raw, 4, 16)
        raw[11] = 1
        raw[15] = 4

        // Block 0: Halo unpacked XM (0x0005), word 0x10 -> reg offset 0x0040 (word * 4)
        val b0 = 16
        writeU16Le(raw, b0, 0x0040)
        writeU16Le(raw, b0 + 2, CirrusWmfwCodec.REGION_ADSP2_XM)
        writeU32Le(raw, b0 + 4, 0x0000CD)
        writeU32Le(raw, b0 + 16, 8)
        CirrusWmfwCodec.writeU32Be(raw, b0 + 20, 0x00000001)
        CirrusWmfwCodec.writeU32Be(raw, b0 + 24, 0x00000042)

        // Block 1: packed Halo YM (0x0012), word 0x100 (algBase=0) -> reg offset 0x0300 (word * 3)
        val b1 = b0 + 28
        writeU16Le(raw, b1, 0x0300)
        writeU16Le(raw, b1 + 2, CirrusWmfwCodec.REGION_HALO_YM_PACKED)
        writeU32Le(raw, b1 + 4, 0x0000CD)
        writeU32Le(raw, b1 + 16, 12)
        CirrusWmfwCodec.packHalo24Quad(0x111111, 0x222222, 0x333333, 0x444444, raw, b1 + 20)

        val symTable = mapOf(
            0x0000CD to WmfwAlgControlBlock(
                algId = 0x0000CD,
                algName = "CSPL",
                description = "",
                controls = listOf(
                    WmfwControlDef(0x0011, 0x05, "TEST_U32", "CSPL_TEST_U32", "", 4, 3, 4),
                    WmfwControlDef(0x0102, 0x06, "TEST_H24", "CSPL_TEST_H24", "", 4, 3, 4),
                ),
            ),
        )
        val before = CirrusWmdrCodec.parse(raw, "test.bin", symTable)
        assertTrue(before.valid)
        assertEquals(1, before.blocks[0].matchedControls.size)
        assertEquals(0x42, before.blocks[0].matchedControls[0].rawIntValue)
        assertEquals(1, before.blocks[1].matchedControls.size)
        assertEquals(0x333333, before.blocks[1].matchedControls[0].rawIntValue)

        val ops = listOf(
            AmpBinaryOperation("o1", "test.bin", AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "@0:u32:4", intValue = 0x99),
            AmpBinaryOperation("o2", "test.bin", AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "@1:h24:2", intValue = 0xABCDEF),
            AmpBinaryOperation("o3", "test.bin", AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "@0:bytes:0", bytesHex = "00 00 00 00"),
        )
        val out = CirrusWmdrCodec.applyOperations("test.bin", raw, ops)
        assertTrue(out is AmpBinaryApplyOutcome.Applied)
        val applied = out as AmpBinaryApplyOutcome.Applied
        assertTrue(applied.modified)
        assertTrue(CirrusWmdrCodec.verify("test.bin", applied.patchedBytes).ok)

        val after = CirrusWmdrCodec.parse(applied.patchedBytes, "test.bin", symTable)
        assertEquals(0, CirrusWmfwCodec.readU32Be(applied.patchedBytes, b0 + 20))
        assertEquals(0x99, after.blocks[0].matchedControls[0].rawIntValue)
        val qAfter = CirrusWmfwCodec.unpackHalo24(applied.patchedBytes, b1 + 20, 12)
        assertEquals(listOf(0x111111, 0x222222, 0xABCDEF, 0x444444), qAfter.toList())
    }

    @Test
    fun wmfwV0Adsp2AndV1FixedStringsParseProperly() {
        // WMFW v0 for ADSP2 with XM ID header (coreId, coreRev, fwId, fwVer, zm, xm, ym, nAlgs=1, alg[0]: id,ver,zm,xm,ym)
        val idPayload = ByteArray(13 * 4)
        val idWords = intArrayOf(0x0002, 0x0001, 0x000400, 0x010203, 0, 0x10, 0x20, 1, 0x0000AB, 0x020304, 0, 0x30, 0x40)
        idWords.forEachIndexed { idx, w -> CirrusWmfwCodec.writeU32Be(idPayload, idx * 4, w) }

        val wmfwV0 = ByteArray(40 + 8 + idPayload.size)
        "WMFW".toByteArray().copyInto(wmfwV0, 0)
        writeU32Le(wmfwV0, 4, 40)
        wmfwV0[10] = CirrusWmfwCodec.CORE_ADSP2.toByte()
        wmfwV0[11] = 0 // format v0
        writeU32Le(wmfwV0, 40, (CirrusWmfwCodec.REGION_ADSP2_XM shl 24) or 0)
        writeU32Le(wmfwV0, 44, idPayload.size)
        idPayload.copyInto(wmfwV0, 48)

        val parsedV0 = CirrusWmfwCodec.parse(wmfwV0, "adsp2_v0.wmfw")
        assertTrue(parsedV0.error, parsedV0.valid)
        assertEquals(0, parsedV0.formatVersion)
        val adspHdr = requireNotNull(parsedV0.adspIdHeader)
        assertEquals("1.2.3", adspHdr.fwVerText)
        assertEquals(1, adspHdr.algorithms.size)
        assertEquals(0x30, adspHdr.algorithms[0].xmBase)

        // WMFW v1 with 0xF2 fixed 256-byte name/descr strings
        val algData = ByteArray(4 + 256 + 256 + 4 + (8 + 256 + 256 + 8))
        writeU32Le(algData, 0, 0x001234)
        "OLD_ALG".toByteArray().copyInto(algData, 4)
        writeU32Le(algData, 4 + 256 + 256, 1)
        val cOff = 4 + 256 + 256 + 4
        writeU16Le(algData, cOff, 0x0002)
        writeU16Le(algData, cOff + 2, CirrusWmfwCodec.REGION_ADSP2_XM)
        writeU32Le(algData, cOff + 4, 256 + 256 + 8)
        "LEGACY_CTL".toByteArray().copyInto(algData, cOff + 8)
        writeU16Le(algData, cOff + 8 + 512, 4)
        writeU16Le(algData, cOff + 8 + 514, 3)
        writeU32Le(algData, cOff + 8 + 516, 4)

        val wmfwV1 = ByteArray(40 + 8 + algData.size)
        "WMFW".toByteArray().copyInto(wmfwV1, 0)
        writeU32Le(wmfwV1, 4, 40)
        wmfwV1[10] = CirrusWmfwCodec.CORE_ADSP2.toByte()
        wmfwV1[11] = 1
        writeU32Le(wmfwV1, 40, (CirrusWmfwCodec.REGION_ALGORITHM_DATA shl 24))
        writeU32Le(wmfwV1, 44, algData.size)
        algData.copyInto(wmfwV1, 48)

        val parsedV1 = CirrusWmfwCodec.parse(wmfwV1, "adsp2_v1.wmfw")
        assertTrue(parsedV1.error, parsedV1.valid)
        assertEquals(1, parsedV1.algorithmControls.size)
        assertEquals("OLD_ALG", parsedV1.algorithmControls[0].algName)
        assertEquals("LEGACY_CTL", parsedV1.algorithmControls[0].controls[0].shortName)
    }

    @Test
    fun wmfwV3SplitNopadHaloIdHeaderAndU32RegionsParse() {
        // Even nAlgs = 2: 10 header words + alg0 (6 words) + alg1 first 4 words = 20 words (5 quads = 60 bytes)
        // Next XM block (0x05) contains alg1 ym_base, ym_size + 0xBEDEAD terminator!
        val packedHdr = ByteArray(60)
        val w = intArrayOf(
            0x040000, 0x030000, 0x000002, 0x1A00D6, 0x030B0B, 0x100, 16, 0, 0, 2,
            0x000001, 0x010000, 0x200, 10, 0x300, 20,
            0x000002, 0x020000, 0x400, 30,
        )
        for (q in 0 until 5) {
            CirrusWmfwCodec.packHalo24Quad(w[q * 4], w[q * 4 + 1], w[q * 4 + 2], w[q * 4 + 3], packedHdr, q * 12)
        }
        val tailXm = ByteArray(12)
        CirrusWmfwCodec.writeU32Be(tailXm, 0, 0x500) // alg1 ym_base
        CirrusWmfwCodec.writeU32Be(tailXm, 4, 40)    // alg1 ym_size
        CirrusWmfwCodec.writeU32Be(tailXm, 8, CirrusWmfwCodec.ALG_LIST_TERMINATOR)

        val u32Region = ByteArray(4)
        CirrusWmfwCodec.writeU32Be(u32Region, 0, 0x12345678)

        val wmfw = ByteArray(40 + 8 + packedHdr.size + 8 + tailXm.size + 8 + u32Region.size)
        "WMFW".toByteArray().copyInto(wmfw, 0)
        writeU32Le(wmfw, 4, 40)
        wmfw[10] = CirrusWmfwCodec.CORE_HALO.toByte()
        wmfw[11] = 3
        var p = 40
        writeU32Le(wmfw, p, (CirrusWmfwCodec.REGION_HALO_XM_PACKED shl 24) or 0)
        writeU32Le(wmfw, p + 4, packedHdr.size); packedHdr.copyInto(wmfw, p + 8); p += 8 + packedHdr.size
        writeU32Le(wmfw, p, (CirrusWmfwCodec.REGION_ADSP2_XM shl 24) or 15)
        writeU32Le(wmfw, p + 4, tailXm.size); tailXm.copyInto(wmfw, p + 8); p += 8 + tailXm.size
        writeU32Le(wmfw, p, (CirrusWmfwCodec.REGION_HALO_XM_U32 shl 24) or 0x10)
        writeU32Le(wmfw, p + 4, u32Region.size); u32Region.copyInto(wmfw, p + 8)

        val parsed = CirrusWmfwCodec.parse(wmfw, "split.wmfw")
        assertTrue(parsed.error, parsed.valid)
        val hdr = parsed.haloIdHeader!!
        assertEquals(2, hdr.algorithms.size)
        assertEquals(0x500, hdr.algorithms[1].ymBase)
        assertEquals(40, hdr.algorithms[1].ymSize)
        assertEquals(CirrusWmfwCodec.REGION_HALO_XM_U32, parsed.regions[2].type)
    }

    @Test
    fun auxBincfgAndDeltaTextAreReadOnlyAndValidated() {
        val bincfg = ByteArray(32)
        writeU32Le(bincfg, 0, com.nlsound.core.smartpa.codec.cirrus.CirrusAuxFileCodec.BINCFG_MAGIC)
        writeU32Le(bincfg, 4, 1)  // version
        writeU32Le(bincfg, 8, 32) // header size
        writeU32Le(bincfg, 12, 1) // entries
        assertTrue(com.nlsound.core.smartpa.codec.cirrus.CirrusAuxFileCodec.verifyBincfg("/odm/firmware/cs35l41-19dB.bincfg", bincfg).ok)
        assertTrue(CirrusAdapter.applyBinaryOperations("/odm/firmware/cs35l41-19dB.bincfg", bincfg, emptyList()) is AmpBinaryApplyOutcome.SkippedUnsupported)

        val deltaTxt = "# Xiaomi fast-switch\n0x2804 0x0010\nB-cs35l41-dsp1-spk-prot.bin\ngain=18\n".toByteArray()
        assertTrue(com.nlsound.core.smartpa.codec.cirrus.CirrusAuxFileCodec.isCirrusDeltaTextPath("/odm/firmware/B-music.txt"))
        assertFalse(com.nlsound.core.smartpa.codec.cirrus.CirrusAuxFileCodec.isCirrusDeltaTextPath("/system/etc/notes.txt"))
        val dt = com.nlsound.core.smartpa.codec.cirrus.CirrusAuxFileCodec.parseDeltaText(deltaTxt, "/odm/firmware/B-music.txt")
        assertTrue(dt.valid)
        assertEquals(2, dt.entries.size)
        assertEquals(listOf("B-cs35l41-dsp1-spk-prot.bin"), dt.referencedBins)
        assertTrue(CirrusAdapter.applyBinaryOperations("/odm/firmware/B-music.txt", deltaTxt, emptyList()) is AmpBinaryApplyOutcome.SkippedUnsupported)
    }

    @Test
    fun realCs35l56LinuxFirmwareParsesMatches52ControlsAndPatchesLosslessly() {
        val tmpDir = System.getenv("TMPDIR") ?: "/data/data/com.termux/files/usr/tmp"
        val wmfwFile = File(tmpDir, "cs35l56.wmfw")
        val binFile = File(tmpDir, "cs35l56_amp1.bin")
        if (!wmfwFile.isFile || !binFile.isFile) return

        val wmfwBytes = wmfwFile.readBytes()
        val binBytes = binFile.readBytes()
        val wmfwPath = "/lib/firmware/cirrus/cs35l56.wmfw"
        val binPath = "/lib/firmware/cirrus/cs35l56-b0-dsp1-misc-10280c62-spkid0-amp1.bin"

        val input = AmpProbeInput(
            cardId = 0,
            firmwarePaths = listOf(wmfwPath, binPath),
            alsaControls = listOf(
                AmpAlsaControlSnapshot(1, "Speaker Switch", "BOOL", value = "1"),
                AmpAlsaControlSnapshot(2, "Posture Number", "INT", value = "0", min = 0, max = 255),
                AmpAlsaControlSnapshot(3, "CAL_SET_STATUS", "ENUM", value = "OK", enumItems = listOf("None", "OK")),
            ),
        )
        val ws = AmpEngineRegistry.inspectWorkspace(input, mapOf(wmfwPath to wmfwBytes, binPath to binBytes))
        assertEquals(AmpFamily.CIRRUS_CS35L, ws.family)

        val parsedWmfw = CirrusWmfwCodec.parse(wmfwBytes, wmfwPath)
        assertTrue(parsedWmfw.valid)
        assertEquals(41, parsedWmfw.haloIdHeader!!.algorithms.size)

        val ctlMap = parsedWmfw.algorithmControls.associateBy { it.algId }
        val rgnMap = parsedWmfw.allAlgRegions().associateBy { it.algId }
        val parsedBin = CirrusWmdrCodec.parse(binBytes, binPath, ctlMap, rgnMap)
        assertTrue(parsedBin.valid)
        val pp56 = requireNotNull(parsedBin.passport)
        assertEquals("CS35L56", pp56.amplifierModel)
        assertEquals("CS35L56 RevB0 3.11.11", pp56.firmwareName)
        assertTrue(pp56.extraSettings.isNotEmpty())

        val allMatched = parsedBin.blocks.flatMap { it.matchedControls }
        assertEquals(52, allMatched.size)

        val protEn = allMatched.first { it.algName == "PROTECT_LITE" && it.control.shortName == "PROTECT_LITE_EN" }
        assertEquals(1, protEn.rawIntValue)
        val vsEn = allMatched.first { it.algName == "VIRTUAL_SUB" && it.control.shortName == "VS_ENBL" }
        assertEquals(0, vsEn.rawIntValue)
        val eq0En = allMatched.first { it.algName == "PEQ10" && it.control.shortName == "EQ0_ENABLE" }
        assertEquals(0, eq0En.rawIntValue)

        // Ensure module enable toggles surface as BOOL in workspace profile
        val protProfile = ws.profiles.first { it.name == "protection" }
        val eq0Param = protProfile.params.first { it.title == "PEQ10 · EQ0_ENABLE" }
        assertEquals(AmpControlValueType.BOOL, eq0Param.valueType)
        assertFalse(eq0Param.isServiceOrUnknown)

        // Lossless patch of both h24 (PEQ10.EQ0_ENABLE) and u32 (VIRTUAL_SUB.VS_ENBL)
        val ops = listOf(
            AmpBinaryOperation("e1", binPath, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "@${eq0En.itemIndex}:h24:${eq0En.relativeWordOffset}", intValue = 1),
            AmpBinaryOperation("e2", binPath, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "@${vsEn.itemIndex}:u32:${vsEn.byteOffsetInItem}", intValue = 1),
        )
        val out = CirrusAdapter.applyBinaryOperations(binPath, binBytes, ops)
        assertTrue(out is AmpBinaryApplyOutcome.Applied)
        val patched = (out as AmpBinaryApplyOutcome.Applied).patchedBytes
        assertTrue(CirrusWmdrCodec.verify(binPath, patched).ok)
        val reParsed = CirrusWmdrCodec.parse(patched, binPath, ctlMap, rgnMap)
        val reMatched = reParsed.blocks.flatMap { it.matchedControls }
        assertEquals(1, reMatched.first { it.algName == "PEQ10" && it.control.shortName == "EQ0_ENABLE" }.rawIntValue)
        assertEquals(1, reMatched.first { it.algName == "VIRTUAL_SUB" && it.control.shortName == "VS_ENBL" }.rawIntValue)
    }

    @Test
    fun wmfwIsStrictlyReadOnly() {
        val out = CirrusAdapter.applyBinaryOperations(
            "/odm/firmware/cs35l41-dsp1-spk-prot.wmfw",
            ByteArray(40),
            listOf(AmpBinaryOperation("x", "/odm/firmware/cs35l41-dsp1-spk-prot.wmfw", AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "@0:u32:0", intValue = 1)),
        )
        assertTrue(out is AmpBinaryApplyOutcome.SkippedUnsupported)
    }

    @Test
    fun cirrusAdapterInspectsDualCs35l41ProfileAndProtectsNoiseGate() {
        val stock = LinkedHashMap<String, ByteArray>()
        val fwPaths = mutableListOf<String>()
        for (name in listOf("cs35l41-dsp1-spk-prot.wmfw", "B-cs35l41-dsp1-spk-prot.bin", "T-cs35l41-dsp1-spk-prot.bin")) {
            val f = File(ishtarFwDir, name)
            if (f.isFile) {
                val p = "/odm/firmware/$name"
                fwPaths += p
                stock[p] = f.readBytes()
            }
        }
        val input = AmpProbeInput(
            cardId = 0,
            detectedChips = listOf(
                AmpChipProbeRecord(AmpBusType.I2C, "3-0040", "cs35l41", "cirrus,cs35l41"),
                AmpChipProbeRecord(AmpBusType.I2C, "3-0042", "cs35l41", "cirrus,cs35l41"),
            ),
            firmwarePaths = fwPaths,
            alsaControls = listOf(
                AmpAlsaControlSnapshot(1, "B AMP PCM Gain", "INT", value = "18", min = 0, max = 20, tlv = "SCALE:50:100:0"),
                AmpAlsaControlSnapshot(2, "T AMP PCM Gain", "INT", value = "18", min = 0, max = 20, tlv = "SCALE:50:100:0"),
                AmpAlsaControlSnapshot(3, "B Noise Gate", "INT", value = "16245", min = 0, max = 65535),
                AmpAlsaControlSnapshot(4, "B DRE Switch", "BOOL", value = "0"),
                AmpAlsaControlSnapshot(5, "B DSP1 Protection cd CAL_R", "BYTE", count = 4, accessMask = 0x3, value = "00 00 20 09"),
                AmpAlsaControlSnapshot(6, "B DSP1 Protection cd CAL_STATUS", "BYTE", count = 4, accessMask = 0x3, value = "00 00 00 01"),
                AmpAlsaControlSnapshot(7, "B DSP1 Protection cd CSPL_ENABLE", "BYTE", count = 4, accessMask = 0x3, value = "00 00 00 01"),
                AmpAlsaControlSnapshot(8, "B DSP1 Protection cd CSPL_TEMPERATURE", "BYTE", count = 4, accessMask = 0x1, value = "00 09 80 00"), // 38.0 °C in Q14
                AmpAlsaControlSnapshot(9, "B DSP1 Protection cd BDLOG_MAX_EXC", "BYTE", count = 4, accessMask = 0x1, value = "00 03 33 33"), // ~0.40 mm in Q19
                AmpAlsaControlSnapshot(10, "B DSP1 Protection cd CH_BAL", "INT", value = "0", min = -12, max = 12),
                AmpAlsaControlSnapshot(11, "B DSP1 Protection cd ATTENUATION", "BYTE", count = 4, accessMask = 0x3, value = "00 00 00 00"),
            ),
        )
        val ws = AmpEngineRegistry.inspectWorkspace(input, stock)
        assertEquals(AmpFamily.CIRRUS_CS35L, ws.family)
        assertEquals(2, ws.chips.size)
        assertEquals(AmpChannelRole.MAIN_BOTTOM, ws.chips[0].channelRole)
        assertEquals(AmpChannelRole.EARPIECE_TOP, ws.chips[1].channelRole)
        if (fwPaths.isNotEmpty()) {
            assertEquals("CS35L41B", ws.chips[0].modelName)
            assertTrue(ws.inspectorTree.any { it.label == "B-cs35l41-dsp1-spk-prot.bin" })
            assertTrue(ws.inspectorTree.any { it.label == "cs35l41-dsp1-spk-prot.wmfw" })
        }

        val noiseGate = ws.liveParams.first { it.rawName == "B Noise Gate" }
        assertEquals(AmpControlValueType.INT, noiseGate.valueType)
        assertTrue("B Noise Gate must remain service/protected", noiseGate.isServiceOrUnknown)

        val csplEn = ws.liveParams.first { it.rawName.endsWith("CSPL_ENABLE") }
        assertEquals(AmpControlValueType.BOOL, csplEn.valueType)
        assertEquals(CirrusControlCatalog.TLV_BE32_BYTES_BOOL, csplEn.tlvHint)
        assertEquals("00 00 00 01", csplEn.currentValue)
        assertFalse(csplEn.isServiceOrUnknown)

        val chBal = ws.liveParams.first { it.rawName.endsWith("CH_BAL") }
        assertEquals("CIRRUS_CH_BAL", chBal.semanticKey)
        assertFalse(chBal.isServiceOrUnknown)
        val atten = ws.liveParams.first { it.rawName.endsWith("ATTENUATION") }
        assertEquals("CIRRUS_ATTENUATION", atten.semanticKey)
        assertTrue("Raw BYTES ATTENUATION without TLV must stay in service section", atten.isServiceOrUnknown)

        assertTrue(ws.telemetry.isNotEmpty())
        val tel0 = ws.telemetry.first { it.chipIndex == 0 }
        assertNotNull(tel0.re0MilliOhm)
        assertTrue("Expected ~5863 mOhm, got ${tel0.re0MilliOhm}", tel0.re0MilliOhm!! in 5850..5875)
        assertEquals(38.0f, tel0.tempCelsius!!, 0.05f)
        assertEquals(0.40f, tel0.maxExcursionMm!!, 0.01f)
        assertEquals(true, tel0.calibrated)
        assertEquals(false, tel0.bypassed)

        // Verify CSPL EQ/HPF and Protect Lite surface directly in workspace for ishtar B & T
        if (fwPaths.isNotEmpty()) {
            assertEquals("Expected 2 CSPL EQ banks (B and T)", 2, ws.dspEqBanks.size)
            assertEquals("Expected 2 Protect Lite blocks (B and T)", 2, ws.speakerProtBlocks.size)
            val bEq = ws.dspEqBanks.first { it.sourcePath.endsWith("B-cs35l41-dsp1-spk-prot.bin") }
            assertEquals(5, bEq.bands.size) // 2 input EQ slots + 3-stage 6th-order Protection HPF
            assertEquals(3, bEq.bands.count { it.filterType == com.nlsound.core.smartpa.model.AmpFilterType.HPF && !it.bypassed })
            val bSp = ws.speakerProtBlocks.first { it.sourcePath.endsWith("B-cs35l41-dsp1-spk-prot.bin") }
            val tSp = ws.speakerProtBlocks.first { it.sourcePath.endsWith("T-cs35l41-dsp1-spk-prot.bin") }
            assertEquals(105, bSp.estimatedTmaxC)
            assertEquals(110, tSp.estimatedTmaxC)
            assertEquals(674, bSp.estimatedF0Hz)
            assertEquals(789, tSp.estimatedF0Hz)
            assertEquals(0.525, bSp.channels.first().xmaxMm!!, 0.002)
            assertEquals(0.500, tSp.channels.first().xmaxMm!!, 0.002)
            // Left channel sorted first, Right channel second
            assertEquals("channel_left", ws.speakerProtBlocks[0].scenarioTag)
            assertEquals("channel_right", ws.speakerProtBlocks[1].scenarioTag)

            // Verify 83-tap linear-phase FIR blocks surface for both B and T channels
            assertEquals("Expected 2 CSPL FIR blocks (L and R)", 2, ws.dspFirBlocks.size)
            assertEquals(83, ws.dspFirBlocks[0].tapCount)
            assertEquals(83, ws.dspFirBlocks[1].tapCount)
            assertEquals(-1.0, ws.dspFirBlocks[0].stockLowDb, 0.2) // Left (T) = -1.0 dB low-shelf
            assertEquals(-0.5, ws.dspFirBlocks[1].stockLowDb, 0.2) // Right (B) = -0.5 dB low-shelf
        }
    }

    @Test
    fun csplEqHpfAndProtectLitePatchRoundTripLosslesslyOnIshtar() {
        val protB = File(ishtarFwDir, "B-cs35l41-dsp1-spk-prot.bin")
        if (!protB.isFile) return
        val stock = protB.readBytes()
        val path = "/odm/firmware/B-cs35l41-dsp1-spk-prot.bin"

        val parsedBefore = CirrusWmdrCodec.parse(stock, path)
        val extBefore = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(parsedBefore, stock, path)
        val gBefore = requireNotNull(extBefore.csplGraph)
        assertTrue("Expected complete 194/194 CSPL VM decode", gBefore.complete)
        assertEquals(194, gBefore.decodedOpsCount)
        assertEquals(5, gBefore.eqSlots.size)
        val thermBefore = requireNotNull(gBefore.thermalCurve)
        assertEquals(5, thermBefore.pointCount)
        assertEquals(105.0, thermBefore.tempsC.last(), 0.2)
        assertNotNull(thermBefore.re0MilliOhm)
        assertTrue(thermBefore.re0MilliOhm!! in 5800..6000)
        assertNotNull(thermBefore.warnTempWordOffset)
        assertNotNull(thermBefore.overTempWordOffset)

        val ops = listOf(
            // Enable input EQ slot #0 as Peaking 1200 Hz -3.0 dB Q=1.4
            AmpBinaryOperation(
                id = "bqfb:$path:cspl_eq:slot:0",
                targetPath = path,
                family = AmpFamily.CIRRUS_CS35L,
                kind = AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "bqfb:cspl_eq:slot:0",
                bytesHex = "type=PEAKING;freq=1200.00;q=1.4000;gain=-3.00;pb=0.00;bypass=0",
            ),
            // Retune all 3 Protection HPF stages to 120 Hz
            AmpBinaryOperation("h2", path, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_COEFF_BLOCK, key = "bqfb:cspl_eq:slot:2", bytesHex = "type=HPF;freq=120.00;q=0.7071;gain=0.00;pb=0.00;bypass=0"),
            AmpBinaryOperation("h3", path, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_COEFF_BLOCK, key = "bqfb:cspl_eq:slot:3", bytesHex = "type=HPF;freq=120.00;q=0.7071;gain=0.00;pb=0.00;bypass=0"),
            AmpBinaryOperation("h4", path, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_COEFF_BLOCK, key = "bqfb:cspl_eq:slot:4", bytesHex = "type=HPF;freq=120.00;q=0.7071;gain=0.00;pb=0.00;bypass=0"),
            // Raise Tmax 105 -> 115 °C, relax max attenuation to -10.0 dB, and raise Xmax 0.525 -> 0.60 mm
            AmpBinaryOperation("tmax", path, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "sb:cspl_sp:word:2", intValue = 115L),
            AmpBinaryOperation("att", path, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "sb:cspl_sp:word:3", intValue = (-10.0 * 32768.0).toLong()),
            AmpBinaryOperation("xmax", path, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "ls:cspl_sp:word:4", intValue = (0.60 * 1_048_576.0).toLong()),
        )

        val out = CirrusAdapter.applyBinaryOperations(path, stock, ops)
        assertTrue(out is AmpBinaryApplyOutcome.Applied)
        val patched = (out as AmpBinaryApplyOutcome.Applied).patchedBytes
        assertEquals(stock.size, patched.size)
        assertTrue(CirrusWmdrCodec.verify(path, patched).ok)

        val parsedAfter = CirrusWmdrCodec.parse(patched, path)
        val extAfter = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(parsedAfter, patched, path)
        val gAfter = requireNotNull(extAfter.csplGraph)
        assertTrue(gAfter.complete)
        assertFalse(gAfter.eqSlots[0].band.bypassed)
        assertEquals(1200.0, gAfter.eqSlots[0].band.frequencyHz, 15.0)
        assertEquals(-3.0, gAfter.eqSlots[0].band.gainDb, 0.3)
        for (idx in 2..4) {
            assertEquals(com.nlsound.core.smartpa.model.AmpFilterType.HPF, gAfter.eqSlots[idx].band.filterType)
            assertEquals(120.0, gAfter.eqSlots[idx].band.frequencyHz, 1.5)
        }
        val thermAfter = requireNotNull(gAfter.thermalCurve)
        assertEquals(115.0, thermAfter.tempsC.last(), 0.2)
        assertEquals(-10.0, thermAfter.gainsDb.last(), 0.3)

        // Verify synchronized T_warn (100 °C) and T_overtemp (120 °C) inside opcode 0x3c
        val blkAfter = parsedAfter.blocks[gAfter.blockIndex]
        val wordsAfter = CirrusWmfwCodec.unpackHalo24(patched, blkAfter.payloadOffset, blkAfter.lengthBytes)
        assertEquals(100.0, wordsAfter[thermAfter.warnTempWordOffset!!] / 32768.0, 0.1)
        assertEquals(120.0, wordsAfter[thermAfter.overTempWordOffset!!] / 32768.0, 0.1)

        // Verify synchronized Xmax (0.60 mm) and invariant 2d[5] / 0x07[3] == 0.012500
        val excurAfter = requireNotNull(gAfter.excursionModel)
        assertEquals(0.60, excurAfter.xmaxMm, 0.005)
        val g07After = wordsAfter[excurAfter.xmaxGainWordOffset!!].toDouble()
        val thr2dAfter = wordsAfter[excurAfter.excurLimThr1WordOffset!!].toDouble()
        assertEquals(0.0125, thr2dAfter / g07After, 0.0002)

        // Also test full thermal bypass toggle (SP_WORD_THERMAL_FLAG = 0)
        val bypassOut = CirrusAdapter.applyBinaryOperations(
            path,
            stock,
            listOf(AmpBinaryOperation("tb", path, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "sb:cspl_sp:word:1", intValue = 0L)),
        ) as AmpBinaryApplyOutcome.Applied
        val extBypass = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(
            CirrusWmdrCodec.parse(bypassOut.patchedBytes, path),
            bypassOut.patchedBytes,
            path,
        )
        assertFalse(extBypass.speakerProt!!.flags.first().enabled)
        assertEquals(0.0, extBypass.csplGraph!!.thermalCurve!!.gainsDb.last(), 0.05)

        // Test 83-tap linear-phase FIR bypass (Q4.19 unit impulse = 0 dB flat, preserves 41-sample delay)
        val firBypassOut = CirrusAdapter.applyBinaryOperations(
            path,
            stock,
            listOf(AmpBinaryOperation("fb", path, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_COEFF_BLOCK, key = "fir:cspl_fir:taps", bytesHex = "mode=bypass;bypass=1")),
        ) as AmpBinaryApplyOutcome.Applied
        assertEquals(stock.size, firBypassOut.patchedBytes.size)
        assertTrue(CirrusWmdrCodec.verify(path, firBypassOut.patchedBytes).ok)
        val extFirBypass = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(
            CirrusWmdrCodec.parse(firBypassOut.patchedBytes, path),
            firBypassOut.patchedBytes,
            path,
        )
        val firBp = requireNotNull(extFirBypass.csplGraph?.audioFir)
        assertTrue(firBp.isBypassed)
        assertTrue(firBp.isSymmetric)
        assertEquals(0.0, firBp.lowDb, 0.02)
        assertEquals(0.0, firBp.midDb, 0.02)
        assertEquals(0.0, firBp.highDb, 0.02)

        // Test custom 6-band linear-phase FIR synthesis (delta-over-stock zero-jump + HPF 160 Hz + High -3 dB)
        val stockFir = requireNotNull(extAfter.csplGraph.audioFir)
        val zeroDelta = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.synthesizeLinearPhaseFirTaps(
            tapCount = stockFir.tapCount,
            sampleRateHz = 48000,
            hpfHz = 0.0,
            bandGainsDb = listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
            stockTaps = stockFir.tapsNormalized,
            flatBase = false,
        )
        assertEquals("Zero-delta FIR must return stock taps bit-for-bit", stockFir.tapsNormalized, zeroDelta)

        val firCustomOut = CirrusAdapter.applyBinaryOperations(
            path,
            stock,
            listOf(
                AmpBinaryOperation(
                    "fc",
                    path,
                    AmpFamily.CIRRUS_CS35L,
                    kind = AmpBinaryOpKind.SET_COEFF_BLOCK,
                    key = "fir:cspl_fir:taps",
                    bytesHex = "mode=custom;bypass=0;base=flat;hpf=160;g=0.0,0.0,0.0,0.0,-2.0,-3.0",
                ),
            ),
        ) as AmpBinaryApplyOutcome.Applied
        assertEquals(stock.size, firCustomOut.patchedBytes.size)
        assertTrue(CirrusWmdrCodec.verify(path, firCustomOut.patchedBytes).ok)
        val extFirCustom = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(
            CirrusWmdrCodec.parse(firCustomOut.patchedBytes, path),
            firCustomOut.patchedBytes,
            path,
        )
        val firCu = requireNotNull(extFirCustom.csplGraph?.audioFir)
        assertFalse(firCu.isBypassed)
        assertTrue("Custom synthesized FIR must remain strictly Type-I symmetric", firCu.isSymmetric)
        assertEquals(-2.8, firCu.highDb, 0.6)
        assertTrue("Expected low-frequency attenuation from 120 Hz HPF, got ${firCu.lowDb}", firCu.lowDb < -1.0)
    }

    @Test
    fun corpusCs35l41AndCs35l56Peq10DecodeAndPatchLosslessly() {
        val tmpDir = System.getenv("TMPDIR") ?: "/data/data/com.termux/files/usr/tmp"
        val corpusDir = File(tmpDir, "cirrus_corpus")
        if (!corpusDir.isDirectory) return

        val l41Files = corpusDir.listFiles { f -> f.name.startsWith("cs35l41") && f.name.endsWith(".bin") }?.sortedBy { it.name }.orEmpty()
        for (f in l41Files) {
            val bytes = f.readBytes()
            val wmdr = CirrusWmdrCodec.parse(bytes, f.absolutePath)
            assertTrue("Invalid WMDR ${f.name}", wmdr.valid)
            val ext = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(wmdr, bytes, f.absolutePath)
            val g = requireNotNull(ext.csplGraph) { "Missing CSPL graph in ${f.name}" }
            assertTrue("Incomplete CSPL VM decode in ${f.name}: ${g.decodedOpsCount}/${g.numOps}", g.complete)
            assertTrue("Expected EQ/HPF slots in ${f.name}", g.eqSlots.size >= 3)
            assertNotNull("Expected Protect Lite thermal curve in ${f.name}", g.thermalCurve)
            val ex = requireNotNull(g.excursionModel) { "Expected Protect Lite excursion model in ${f.name}" }
            assertTrue("Expected valid F0 in ${f.name}, got ${ex.f0Hz}", ex.f0Hz in 250..1800)
            assertTrue("Expected valid Xmax in ${f.name}, got ${ex.xmaxMm}", ex.xmaxMm in 0.25..1.0)
        }

        // Check active 10-band PEQ10 in HP CS35L56 sample
        val hp56 = File(corpusDir, "cs35l56-b0-dsp1-misc-103c8c52-amp1.bin")
        if (hp56.isFile) {
            val bytes = hp56.readBytes()
            val ext = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(
                CirrusWmdrCodec.parse(bytes, hp56.absolutePath),
                bytes,
                hp56.absolutePath,
            )
            assertTrue(ext.peq10Banks.isNotEmpty())
            val eq0 = ext.peq10Banks.first { it.bankIndex == 0 }
            assertTrue(eq0.enabled)
            assertEquals(10, eq0.bands.count { !it.bypassed })
        }

        // Patch disabled PEQ10 in Dell CS35L56 sample -> auto-enables EQ0 and round-trips HPF + PEQ
        val dell56 = File(tmpDir, "cs35l56_amp1.bin")
        if (dell56.isFile) {
            val bytes = dell56.readBytes()
            val p = "/lib/firmware/cirrus/cs35l56_amp1.bin"
            val ops = listOf(
                AmpBinaryOperation("p0", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_COEFF_BLOCK, key = "bqfb:peq10_eq0:slot:0", bytesHex = "type=HPF;freq=90.00;q=0.7071;gain=0.00;pb=0.00;bypass=0"),
                AmpBinaryOperation("p1", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_COEFF_BLOCK, key = "bqfb:peq10_eq0:slot:1", bytesHex = "type=PEAKING;freq=2500.00;q=1.5000;gain=3.50;pb=0.00;bypass=0"),
            )
            val res = CirrusAdapter.applyBinaryOperations(p, bytes, ops) as AmpBinaryApplyOutcome.Applied
            assertTrue(res.modified)
            assertEquals(bytes.size, res.patchedBytes.size)
            assertTrue(CirrusWmdrCodec.verify(p, res.patchedBytes).ok)
            val extAfter = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(
                CirrusWmdrCodec.parse(res.patchedBytes, p),
                res.patchedBytes,
                p,
            )
            val eq0 = extAfter.peq10Banks.first { it.bankIndex == 0 }
            assertTrue("PEQ10 EQ0 must auto-enable on patch", eq0.enabled)
            assertEquals(com.nlsound.core.smartpa.model.AmpFilterType.HPF, eq0.bands[0].filterType)
            assertEquals(90.0, eq0.bands[0].frequencyHz, 1.5)
            assertEquals(com.nlsound.core.smartpa.model.AmpFilterType.PEAKING, eq0.bands[1].filterType)
            assertEquals(2500.0, eq0.bands[1].frequencyHz, 25.0)
            assertEquals(3.5, eq0.bands[1].gainDb, 0.25)
        }
    }

    @Test
    fun cs35l56Mbdrc3BandAndProtectLiteDecodeAndPatchLosslessly() {
        val codec = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec
        val tmpDir = System.getenv("TMPDIR") ?: "/data/data/com.termux/files/usr/tmp"
        val corpusDir = File(tmpDir, "cirrus_corpus")

        // 1. Real ASUS 10431034 CS35L56 with active 3-band MBDRC + PROTECT_LITE (if present locally)
        val asus56 = File(corpusDir, "chk_cs35l56-b0-dsp1-misc-10431034-spkid0-amp1.bin")
        if (asus56.isFile) {
            val stock = asus56.readBytes()
            val p = "/lib/firmware/cirrus/cs35l56-b0-dsp1-misc-10431034-spkid0-amp1.bin"
            val ext = codec.extractFromWmdr(CirrusWmdrCodec.parse(stock, p), stock, p)

            val mb = requireNotNull(ext.cs56Mbdrc) { "Expected CS35L56 MBDRC in ASUS 10431034" }
            assertEquals(3, mb.numBands)
            assertTrue(mb.enabled)
            assertEquals(2, mb.xoverFreqsHz.size)
            assertEquals(800.0, mb.xoverFreqsHz[0], 3.0)
            assertEquals(2000.0, mb.xoverFreqsHz[1], 5.0)

            val pe = requireNotNull(ext.postEffectProfile?.mbdrc)
            assertEquals(3, pe.bandCount)
            assertEquals(0.0, pe.bands[0].inDb[0], 0.05) // descending: idx 0 = 0 dBFS ceiling
            assertEquals(-10.8, pe.bands[0].outDb[0], 0.1)
            assertEquals(-13.5, pe.bands[0].inDb[1], 0.1) // idx 1 = upper knee

            val pl = requireNotNull(ext.cs56ProtectLite) { "Expected CS35L56 PROTECT_LITE in ASUS 10431034" }
            assertEquals(80.0, pl.tempsC.first(), 0.1)
            assertEquals(100.0, pl.tempsC.last(), 0.1)
            assertTrue(pl.hasStartTempCopy)
            assertEquals(110.0, pl.overTempC!!, 0.2)
            assertTrue(pl.protectEnabled)

            val b0 = pe.bands[0]
            val b2 = pe.bands[2]
            val ops = listOf(
                AmpBinaryOperation("x1", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "pe_f32:cs56_mbdrc:1,1", floatValue = 600.0),
                AmpBinaryOperation("x2", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "pe_f32:cs56_mbdrc:26,26", floatValue = 2600.0),
                AmpBinaryOperation("o0", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "pe_f32:cs56_mbdrc:${b0.outDbOffsetsL[0]},${b0.outDbOffsetsR[0]}", floatValue = -6.0),
                AmpBinaryOperation("i1", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "pe_f32:cs56_mbdrc:${b0.inDbOffsetsL[1]},${b0.inDbOffsetsR[1]}", floatValue = -18.0),
                AmpBinaryOperation("atk", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "pe_f32:cs56_mbdrc:${b0.attackOff},${b0.attackOffR}", floatValue = 5.0),
                AmpBinaryOperation("rel", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "pe_f32:cs56_mbdrc:${b0.releaseOff},${b0.releaseOffR}", floatValue = 40.0),
                AmpBinaryOperation("b2en", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "pe_u32:cs56_mbdrc:${b2.bandEnOff},${b2.bandEnOffR}", intValue = 0L),
                AmpBinaryOperation("tmax", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "sb:cs56_sp:word:${codec.SP_WORD_TMAX}", intValue = 115L),
                AmpBinaryOperation("atten", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "sb:cs56_sp:word:${codec.SP_WORD_MAX_ATTEN}", intValue = (-6.0 * 32_768.0).toLong()),
                AmpBinaryOperation("pen", p, AmpFamily.CIRRUS_CS35L, kind = AmpBinaryOpKind.SET_DSP_PARAM, key = "sb:cs56_sp:word:${codec.SP_WORD_PROT_ENABLE}", intValue = 0L),
            )
            val res = CirrusAdapter.applyBinaryOperations(p, stock, ops) as AmpBinaryApplyOutcome.Applied
            assertTrue(res.modified)
            assertEquals(stock.size, res.patchedBytes.size)
            assertTrue(CirrusWmdrCodec.verify(p, res.patchedBytes).ok)

            val wmdrAfter = CirrusWmdrCodec.parse(res.patchedBytes, p)
            val after = codec.extractFromWmdr(wmdrAfter, res.patchedBytes, p)
            val mbAfter = requireNotNull(after.cs56Mbdrc)
            assertEquals(600.0, mbAfter.xoverFreqsHz[0], 3.0)
            assertEquals(2600.0, mbAfter.xoverFreqsHz[1], 6.0)
            assertEquals(-6.0, mbAfter.bands[0].outDbAsc[4], 0.05)
            assertEquals(-18.0, mbAfter.bands[0].inDbAsc[3], 0.05)
            assertEquals(5.0, mbAfter.bands[0].attackMs, 0.2)
            assertEquals(40.0, mbAfter.bands[0].releaseMs, 0.5)
            assertFalse(mbAfter.bands[2].enabled)

            // Verify exact Q12 slope recomputation on segment 3..4 of Band 0: (out[4] - out[3]) / (0 - (-18))
            val mbBlk = wmdrAfter.blocks[mbAfter.blockIndex]
            val mbWords = CirrusWmfwCodec.unpackHalo24(res.patchedBytes, mbBlk.payloadOffset, mbBlk.lengthBytes)
            val expectedSlope = (mbAfter.bands[0].outDbAsc[4] - mbAfter.bands[0].outDbAsc[3]) /
                (mbAfter.bands[0].inDbAsc[4] - mbAfter.bands[0].inDbAsc[3])
            val actualSlope = mbWords[53 + 7 + 3 * 3] / 4096.0
            assertEquals(expectedSlope, actualSlope, 0.002)

            // Verify Allpass w[11..15] updated to 2600 Hz
            val apA1 = -((if ((mbWords[14] and 0x80_0000) != 0) mbWords[14] or -0x100_0000 else mbWords[14]) / 1_048_576.0)
            val apA2 = -((if ((mbWords[15] and 0x80_0000) != 0) mbWords[15] or -0x100_0000 else mbWords[15]) / 1_048_576.0)
            val apFc = kotlin.math.acos((-apA1 / (1.0 + apA2)).coerceIn(-1.0, 1.0)) * 48000.0 / (2.0 * kotlin.math.PI)
            assertEquals(2600.0, apFc, 6.0)

            val plAfter = requireNotNull(after.cs56ProtectLite)
            assertEquals(115.0, plAfter.tempsC.last(), 0.2)
            assertEquals(125.0, plAfter.overTempC!!, 0.3)
            assertTrue(plAfter.hasStartTempCopy)
            assertEquals(-6.0, plAfter.gainsDb.last(), 0.15)
            assertFalse(plAfter.protectEnabled)
        }

        // 2. Real HP 103c8c52 CS35L56 (lower thermal knee 65..75 °C, OT 85 °C)
        val hp56 = File(corpusDir, "cs35l56-b0-dsp1-misc-103c8c52-amp1.bin")
        if (hp56.isFile) {
            val stock = hp56.readBytes()
            val ext = codec.extractFromWmdr(CirrusWmdrCodec.parse(stock, hp56.absolutePath), stock, hp56.absolutePath)
            val pl = requireNotNull(ext.cs56ProtectLite)
            assertEquals(65.0, pl.tempsC.first(), 0.1)
            assertEquals(75.0, pl.tempsC.last(), 0.1)
            assertEquals(85.0, pl.overTempC!!, 0.2)
        }

        // 3. Self-contained synthetic CS35L56 WMDR (always runs in CI without external corpus)
        val synthMbdrcWords = IntArray(164)
        synthMbdrcWords[0] = 3
        synthMbdrcWords[157] = 1
        val lpf800 = codec.encodePeq10Biquad(com.nlsound.core.smartpa.model.AmpFilterType.LPF, 800.0, 0.70710678, 0.0, 48000)
        val hpf800 = codec.encodePeq10Biquad(com.nlsound.core.smartpa.model.AmpFilterType.HPF, 800.0, 0.70710678, 0.0, 48000)
        val lpf2k = codec.encodePeq10Biquad(com.nlsound.core.smartpa.model.AmpFilterType.LPF, 2000.0, 0.70710678, 0.0, 48000)
        val hpf2k = codec.encodePeq10Biquad(com.nlsound.core.smartpa.model.AmpFilterType.HPF, 2000.0, 0.70710678, 0.0, 48000)
        val ap2k = codec.encodeQ20Allpass2nd(2000.0, 0.70710678, 48000)
        for (j in 0 until 5) {
            synthMbdrcWords[1 + j] = lpf800[j]; synthMbdrcWords[6 + j] = lpf800[j]
            synthMbdrcWords[11 + j] = ap2k[j]
            synthMbdrcWords[16 + j] = hpf800[j]; synthMbdrcWords[21 + j] = hpf800[j]
            synthMbdrcWords[26 + j] = lpf2k[j]; synthMbdrcWords[31 + j] = lpf2k[j]
            synthMbdrcWords[36 + j] = hpf2k[j]; synthMbdrcWords[41 + j] = hpf2k[j]
        }
        val bases = intArrayOf(53, 90, 127)
        val xs = doubleArrayOf(-60.0, -30.0, -20.0, -10.0, 0.0)
        val ys = doubleArrayOf(-60.0, -30.0, -20.0, -10.0, -5.0)
        for (b in bases) {
            for (k in 0 until 5) {
                synthMbdrcWords[b + 5 + 3 * k] = (xs[k] * 65536.0).toInt() and 0xFF_FFFF
                synthMbdrcWords[b + 6 + 3 * k] = (ys[k] * 65536.0).toInt() and 0xFF_FFFF
                if (k < 4) synthMbdrcWords[b + 7 + 3 * k] = 0x1000
            }
            synthMbdrcWords[b + 19] = 0x008000
            synthMbdrcWords[b + 20] = 1
            synthMbdrcWords[b + 21] = codec.msToQ23Coeff(1.0, 48000)
            synthMbdrcWords[b + 22] = codec.msToQ23Coeff(20.0, 48000)
        }
        val mbPayload = ByteArray(164 * 3)
        for (q in 0 until 41) {
            CirrusWmfwCodec.packHalo24Quad(
                synthMbdrcWords[q * 4], synthMbdrcWords[q * 4 + 1],
                synthMbdrcWords[q * 4 + 2], synthMbdrcWords[q * 4 + 3],
                mbPayload, q * 12,
            )
        }
        val synthProtWords = IntArray(832)
        val tPts = doubleArrayOf(80.0, 85.0, 90.0, 95.0, 100.0)
        val gPts = intArrayOf(0x7F_FFFF, 0x7A_0000, 0x68_0000, 0x4B_0000, 0x28_0000)
        for (i in 0 until 5) {
            synthProtWords[128 + i] = (tPts[i] * 16384.0).toInt()
            synthProtWords[133 + i] = gPts[i]
        }
        synthProtWords[747] = (80.0 * 16384.0).toInt()
        synthProtWords[763] = (110.0 * 16384.0).toInt()
        val plPayload = ByteArray(832 * 3)
        for (q in 0 until 208) {
            CirrusWmfwCodec.packHalo24Quad(
                synthProtWords[q * 4], synthProtWords[q * 4 + 1],
                synthProtWords[q * 4 + 2], synthProtWords[q * 4 + 3],
                plPayload, q * 12,
            )
        }
        val synthBytes = buildSyntheticWmdr(
            listOf(
                Triple(codec.CS56_MBDRC_ALG_ID, (CirrusWmfwCodec.REGION_HALO_XM_PACKED shl 16) or 4, mbPayload),
                Triple(codec.CS56_PROTECT_LITE_ALG_ID, (CirrusWmfwCodec.REGION_HALO_XM_PACKED shl 16) or 0, plPayload),
            ),
        )
        val synthPath = "/vendor/firmware/cs35l56-synth-amp1.bin"
        val synthSnap = CirrusAdapter.inspect(
            AmpProbeInput(firmwarePaths = listOf(synthPath)),
            mapOf(synthPath to synthBytes),
        )
        assertEquals(1, synthSnap.postEffectProfiles.size)
        assertEquals(3, synthSnap.postEffectProfiles.first().mbdrc?.bandCount)
        assertEquals(1, synthSnap.speakerProtBlocks.size)
        assertEquals(100, synthSnap.speakerProtBlocks.first().estimatedTmaxC)
    }

    private fun buildSyntheticWmdr(blocks: List<Triple<Int, Int, ByteArray>>): ByteArray {
        val hdrLen = 24
        val total = hdrLen + blocks.sumOf { 20 + ((it.third.size + 3) and 3.inv()) }
        val buf = ByteArray(total)
        buf[0] = 'W'.code.toByte(); buf[1] = 'M'.code.toByte(); buf[2] = 'D'.code.toByte(); buf[3] = 'R'.code.toByte()
        writeU32Le(buf, 4, hdrLen)
        buf[11] = 2 // format v2
        buf[15] = CirrusWmfwCodec.CORE_HALO.toByte()
        var pos = hdrLen
        for ((algId, typeOff, payload) in blocks) {
            writeU16Le(buf, pos, typeOff and 0xFFFF)
            writeU16Le(buf, pos + 2, (typeOff ushr 16) and 0xFFFF)
            writeU32Le(buf, pos + 4, algId)
            writeU32Le(buf, pos + 8, 0x010000)
            writeU32Le(buf, pos + 12, 0)
            writeU32Le(buf, pos + 16, payload.size)
            System.arraycopy(payload, 0, buf, pos + 20, payload.size)
            pos += 20 + ((payload.size + 3) and 3.inv())
        }
        return buf
    }

    private fun writeU16Le(buf: ByteArray, off: Int, value: Int) {
        buf[off] = (value and 0xFF).toByte()
        buf[off + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun writeU32Le(buf: ByteArray, off: Int, value: Int) {
        buf[off] = (value and 0xFF).toByte()
        buf[off + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[off + 2] = ((value ushr 16) and 0xFF).toByte()
        buf[off + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
