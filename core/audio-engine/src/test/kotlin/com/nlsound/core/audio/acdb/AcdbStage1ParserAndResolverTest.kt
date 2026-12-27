package com.nlsound.core.audio.acdb

import com.nlsound.core.audio.ActiveConfigGraphResolver
import com.nlsound.core.audio.AudioPathCategorizer
import com.nlsound.core.audio.ConfigDomain
import com.nlsound.core.audio.ConfigProofSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AcdbStage1ParserAndResolverTest {

    // ========================================================================
    // 1. Active ACDB Ground Truth Resolver Tests
    // ========================================================================

    @Test
    fun `resolver picks exact live HAL open fd among 10 OPPO kalama ACDB files`() {
        val rawPaths = listOf(
            "/odm/etc/acdbdata/FTM/acdb_cal.acdb",
            "/odm/etc/acdbdata/MOS/acdb_cal.acdb",
            "/odm/etc/acdbdata/acdb_cal.acdb",
            "/odm/etc/usecaseKvManager.xml",
            "/vendor/etc/acdbdata/IDP_UPD/IDP_UPD_acdb_cal.acdb",
            "/vendor/etc/acdbdata/kalama_cdp/CDP_acdb_cal.acdb",
            "/vendor/etc/acdbdata/kalama_cdp_apq/CDP_APQ_acdb_cal.acdb",
            "/vendor/etc/acdbdata/kalama_grd/GRD_acdb_cal.acdb",
            "/vendor/etc/acdbdata/kalama_mtp/MTP_acdb_cal.acdb",
            "/vendor/etc/acdbdata/kalama_mtp_apq/MTP_APQ_acdb_cal.acdb",
            "/vendor/etc/acdbdata/kalama_qrd/QRD_acdb_cal.acdb",
        )
        val rawInv = AudioPathCategorizer.categorize(rawPaths)
        assertEquals(listOf("/odm/etc/usecaseKvManager.xml"), rawInv.kvManagerXmls)
        assertEquals(10, rawInv.acdbFiles.size)

        // Case A: Live HAL holds fd -> /odm/etc/acdbdata/acdb_cal.acdb
        val liveRes = ActiveConfigGraphResolver.resolve(
            rawInventory = rawInv,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = rawPaths.toSet(),
            soundCardName = "kalama-mtp-snd-card",
            boardPlatform = "kalama",
            hardwareSku = "kalama",
            liveHalOpenAcdbPaths = listOf("/odm/etc/acdbdata/acdb_cal.acdb"),
        )
        val domain = liveRes.graph.domain(ConfigDomain.ACDB_CALIBRATION)
        assertNotNull(domain)
        assertEquals(ConfigProofSource.LIVE_HAL_OPEN_FD, domain!!.proofSource)
        assertEquals(listOf("/odm/etc/acdbdata/acdb_cal.acdb"), liveRes.activeInventory.acdbFiles)
        assertEquals(9, domain.skippedPaths.size)
        assertTrue("/odm/etc/acdbdata/FTM/acdb_cal.acdb" in liveRes.graph.provenObsoletePaths)
        assertTrue("/vendor/etc/acdbdata/kalama_cdp/CDP_acdb_cal.acdb" in liveRes.graph.provenObsoletePaths)

        // Case B: Static ODM override fallback (no live fd) still strips FTM/MOS and picks ODM
        val staticOdmRes = ActiveConfigGraphResolver.resolve(
            rawInventory = rawInv,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = rawPaths.toSet(),
            soundCardName = "kalama-mtp-snd-card",
            boardPlatform = "kalama",
            hardwareSku = "kalama",
        )
        assertEquals(
            ConfigProofSource.PAL_ODM_OVERRIDE,
            staticOdmRes.graph.domain(ConfigDomain.ACDB_CALIBRATION)?.proofSource,
        )
        assertEquals(listOf("/odm/etc/acdbdata/acdb_cal.acdb"), staticOdmRes.activeInventory.acdbFiles)

        // Case C: Vendor-only multi-SKU fallback picks MTP and excludes _apq, CDP, QRD, GRD, IDP_UPD
        val vendorOnlyInv = rawInv.copy(acdbFiles = rawInv.acdbFiles.filter { it.startsWith("/vendor/") })
        val vendorRes = ActiveConfigGraphResolver.resolve(
            rawInventory = vendorOnlyInv,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = vendorOnlyInv.acdbFiles.toSet(),
            soundCardName = "kalama-mtp-snd-card",
            boardPlatform = "kalama",
            hardwareSku = "kalama",
        )
        assertEquals(
            ConfigProofSource.PAL_CARD_VARIANT,
            vendorRes.graph.domain(ConfigDomain.ACDB_CALIBRATION)?.proofSource,
        )
        assertEquals(
            listOf("/vendor/etc/acdbdata/kalama_mtp/MTP_acdb_cal.acdb"),
            vendorRes.activeInventory.acdbFiles,
        )
    }

    @Test
    fun `resolver handles Xiaomi ishtar project subfolder and Legacy sibling expansion`() {
        // Xiaomi 13 Ultra project subfolder `/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb`
        val ishtarInv = AudioPathCategorizer.categorize(
            listOf(
                "/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb",
                "/vendor/etc/kvh2xml.xml",
            ),
        )
        assertEquals(listOf("/vendor/etc/kvh2xml.xml"), ishtarInv.kvManagerXmls)
        val ishtarRes = ActiveConfigGraphResolver.resolve(
            rawInventory = ishtarInv,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = ishtarInv.acdbFiles.toSet(),
            soundCardName = "kalama-mtp-snd-card",
            boardPlatform = "kalama",
            hardwareSku = "ishtar",
            deviceCodename = "ishtar",
        )
        assertEquals(
            listOf("/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb"),
            ishtarRes.activeInventory.acdbFiles,
        )

        // Legacy multi-board directory selection + sibling set preservation
        val legacyPaths = listOf(
            "/vendor/etc/acdbdata/adsp_avs_config.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Global_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Headset_cal.acdb",
            "/vendor/etc/acdbdata/QRD/QRD_Global_cal.acdb",
            "/vendor/etc/acdbdata/QRD/QRD_Speaker_cal.acdb",
        )
        val legacyInv = AudioPathCategorizer.categorize(legacyPaths)
        val legacyRes = ActiveConfigGraphResolver.resolve(
            rawInventory = legacyInv,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = legacyPaths.toSet(),
            soundCardName = "sdm660-snd-card-mtp",
            boardPlatform = "sdm660",
            hardwareSku = "",
            liveHalOpenAcdbPaths = listOf("/vendor/etc/acdbdata/MTP/MTP_Global_cal.acdb"),
        )
        assertEquals(
            listOf(
                "/vendor/etc/acdbdata/MTP/MTP_Global_cal.acdb",
                "/vendor/etc/acdbdata/MTP/MTP_Headset_cal.acdb",
                "/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb",
                "/vendor/etc/acdbdata/adsp_avs_config.acdb",
            ),
            legacyRes.activeInventory.acdbFiles,
        )
        assertTrue("/vendor/etc/acdbdata/QRD/QRD_Speaker_cal.acdb" in legacyRes.graph.provenObsoletePaths)

        // Regression (Redmi Note 7 lavender): Handset_cal.acdb or custom sibling *.acdb inside
        // a Legacy MTP directory must NEVER hijack resolution as a single AudioReach file when
        // liveHalOpenAcdbPaths is empty (HAL closes legacy ACDB FDs after boot).
        val lavenderPaths = listOf(
            "/vendor/etc/acdbdata/adsp_avs_config.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Bluetooth_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_General_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Global_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Handset_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Hdmi_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Headset_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb",
            "/vendor/etc/acdbdata/MTP/MTP_Custom_cal.acdb",
        )
        val lavenderRes = ActiveConfigGraphResolver.resolve(
            rawInventory = AudioPathCategorizer.categorize(lavenderPaths),
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = lavenderPaths.toSet(),
            soundCardName = "sdm660-snd-card-mtp",
            boardPlatform = "sdm660",
            hardwareSku = "",
            liveHalOpenAcdbPaths = emptyList(),
        )
        assertEquals(lavenderPaths.sorted(), lavenderRes.activeInventory.acdbFiles.sorted())
    }

    // ========================================================================
    // 2. Synthetic Container Parser & Zero-QWSP Edge-Case Tests
    // ========================================================================

    @Test
    fun `parser handles zeroed empty, unknown magic, and truncated files safely`() {
        assertTrue(AcdbContainerParser.parse(ByteArray(0), "empty.acdb") is AcdbParseResult.ZeroedEmptyFile)
        assertTrue(AcdbContainerParser.parse(ByteArray(64), "zeroed.acdb") is AcdbParseResult.ZeroedEmptyFile)
        assertTrue(
            AcdbContainerParser.parse("NOT_AN_ACDB_FILE_1234".toByteArray(), "bad.acdb")
                is AcdbParseResult.UnsupportedFormat,
        )
        val truncatedAr = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .put("ACDB".toByteArray())
            .putInt(0)
            .putInt(9999)
            .array()
        assertTrue(AcdbContainerParser.parse(truncatedAr, "trunc.acdb") is AcdbParseResult.CorruptedContainer)
    }

    @Test
    fun `synthetic AudioReach container parses with and without GALS chunk`() {
        val withGalsBytes = buildSyntheticAudioReachAcdb(includeGals = true, padHeaderTo44 = true)
        val res1 = AcdbContainerParser.parse(withGalsBytes, "/odm/etc/acdbdata/test.acdb")
        assertTrue("Expected Success, got $res1", res1 is AcdbParseResult.Success)
        val ar1 = ((res1 as AcdbParseResult.Success).container as ParsedAcdbContainer.AudioReach).db

        assertEquals("CLIVers_1", ar1.header.cliVersion)
        assertEquals(44, ar1.header.rawHeaderChunkSize)
        assertEquals(1, ar1.graphs.size)
        assertEquals("DeviceRX_Speaker", ar1.graphs[0].displayAlias)
        assertTrue(ar1.graphs[0].aliasFromGalsChunk)
        assertEquals(AcdbTractCategory.SPEAKER, ar1.graphs[0].tractCategory)
        assertEquals(listOf(0xB0000008u), ar1.graphs[0].subgraphIds)

        // Subgraph module mapping from SGIT
        assertEquals(AcdbKeyCatalog.MID_IIR_MBDRC, ar1.instanceToModuleId[0x4017u])
        val params = ar1.parametersForSubgraph(0xB0000008u, AudioReachCalDomain.SUBGRAPH_NON_PERSIST)
        assertEquals(2, params.size)
        assertEquals(48000, params[0].sampleRateHz)
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), ar1.readPayload(params[0]))
        // Both params pointed to poolOffset 0 -> shared refCount >= 2!
        assertTrue(ar1.isPoolEntryShared(params[0].poolOffset))

        // TKV runtime tag parameter check
        val tagParams = ar1.parametersForSubgraph(0xB0000008u, AudioReachCalDomain.MODULE_TAG_TKV)
        assertEquals(1, tagParams.size)
        assertEquals(3, tagParams[0].volumeLevel)

        // Without GALS chunk -> Zero-QWSP fallback synthesizes readable alias & category!
        val noGalsBytes = buildSyntheticAudioReachAcdb(includeGals = false, padHeaderTo44 = false)
        val kvhXml = """
            <KEY_DEF>
              <KEY_LIST>
                <KEY name="DeviceRX" id="0xa2000000">
                  <VALUE val="0xa2000001" name="Speaker_Main"/>
                </KEY>
              </KEY_LIST>
            </KEY_DEF>
        """.trimIndent()
        val dict = AcdbContainerParser.buildAudioReachDictionary(kvh2XmlTexts = listOf(kvhXml))
        val res2 = AcdbContainerParser.parse(noGalsBytes, "/odm/etc/acdbdata/no_gals.acdb", audioReachDictionary = dict)
        val ar2 = ((res2 as AcdbParseResult.Success).container as ParsedAcdbContainer.AudioReach).db
        assertFalse(ar2.hasGalsChunk)
        assertFalse(ar2.graphs[0].aliasFromGalsChunk)
        assertEquals("DeviceRX_Speaker_Main", ar2.graphs[0].displayAlias)
        assertEquals(AcdbTractCategory.SPEAKER, ar2.graphs[0].tractCategory)
    }

    @Test
    fun `synthetic Legacy QCMSNDDB container parses unaligned chunks and XML acdb_ids`() {
        val legacyBytes = buildSyntheticLegacyQcmsnddb()
        val platXml = """
            <audio_platform_info>
                <acdb_ids>
                    <device name="SND_DEVICE_OUT_SPEAKER_PROTECTED" acdb_id="124"/>
                </acdb_ids>
                <app_types>
                    <app uc_type="AUDIO_PLAYBACK" mode="DEFAULT" bit_width="24" id="0x11130" max_rate="48000"/>
                </app_types>
            </audio_platform_info>
        """.trimIndent()
        val legacyDict = AcdbContainerParser.buildLegacyDictionary(listOf(platXml))
        val res = AcdbContainerParser.parse(
            bytes = legacyBytes,
            sourcePath = "/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb",
            legacyDictionary = legacyDict,
        )
        assertTrue("Expected Success, got $res", res is AcdbParseResult.Success)
        val db = ((res as AcdbParseResult.Success).container as ParsedAcdbContainer.LegacyQcmsnddb).db

        assertEquals("AVDB", db.metadata.dbType)
        assertEquals("2026-12-26 12:00Z", db.metadata.modifiedTimestamp) // 17B odd length -> unaligned next chunks!
        assertEquals("Speaker", db.metadata.deviceCategory)
        assertEquals(1, db.parameters.size)
        val rec = db.parameters.first()
        assertEquals(124, rec.deviceId)
        assertEquals("SND_DEVICE_OUT_SPEAKER_PROTECTED", rec.deviceName)
        assertEquals(AcdbTractCategory.SPEAKER, rec.tractCategory)
        assertEquals(48000, rec.sampleRateHz)
        assertEquals(AcdbKeyCatalog.LEGACY_MID_MBDRC, rec.moduleId)
        assertArrayEquals(byteArrayOf(0x01, 0x02, 0x03, 0x04), db.readPayload(rec))
    }

    // ========================================================================
    // 3. Real Device Dump Verification (runs automatically when local dumps exist)
    // ========================================================================

    @Test
    fun `real device dumps parse cleanly across OPPO kalama, Xiaomi ishtar, and Redmi lavender`() {
        // A. OPPO Find X6 Pro (AudioReach SM8550, 42-byte HEAD)
        val oppoFile = File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb")
        if (oppoFile.isFile) {
            val res = AcdbContainerParser.parse(oppoFile.readBytes(), oppoFile.absolutePath)
            assertTrue("OPPO parse failed: $res", res is AcdbParseResult.Success)
            val db = ((res as AcdbParseResult.Success).container as ParsedAcdbContainer.AudioReach).db
            val summary = res.container.summarize()
            assertEquals(31, summary.chunkCount)
            assertEquals(704, db.graphs.size)
            assertEquals(507, db.graphs.count { it.aliasFromGalsChunk })
            assertEquals(430, db.subgraphs.size)
            assertTrue(summary.totalParameterRecords > 5000)
            assertTrue(summary.sharedPoolBlobCount > 100)
            assertTrue(db.graphsForCategory(AcdbTractCategory.SPEAKER).isNotEmpty())
            assertTrue(db.graphsForCategory(AcdbTractCategory.HEADPHONES).isNotEmpty())
            assertTrue(db.parametersForModule(AcdbKeyCatalog.MID_IIR_MBDRC).isNotEmpty())
            assertTrue(db.parametersForModule(AcdbKeyCatalog.MID_MSIIR).isNotEmpty())
            assertTrue(db.parameters.any { it.domain == AudioReachCalDomain.MODULE_TAG_TKV })
            assertTrue(db.parameters.any { it.domain == AudioReachCalDomain.VOICE_VCPM })
        }

        // B. Xiaomi 13 Ultra `ishtar` (AudioReach SM8550 HyperOS, 44-byte HEAD + real kvh2xml.xml)
        val ishtarDir = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550")
        val ishtarAcdb = File(ishtarDir, "fs/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb")
        if (ishtarAcdb.isFile) {
            val kvhFile = File(ishtarDir, "fs/vendor/etc/kvh2xml.xml")
            val dict = AcdbContainerParser.buildAudioReachDictionary(
                kvh2XmlTexts = listOfNotNull(kvhFile.takeIf { it.isFile }?.readText()),
            )
            val res = AcdbContainerParser.parse(ishtarAcdb.readBytes(), ishtarAcdb.absolutePath, audioReachDictionary = dict)
            assertTrue("Xiaomi ishtar parse failed: $res", res is AcdbParseResult.Success)
            val db = ((res as AcdbParseResult.Success).container as ParsedAcdbContainer.AudioReach).db
            assertEquals(44, db.header.rawHeaderChunkSize)
            assertEquals(804, db.graphs.size)
            assertEquals(496, db.graphs.count { it.aliasFromGalsChunk })
            assertEquals(489, db.subgraphs.size)
            assertTrue(db.parametersForModule(AcdbKeyCatalog.MID_IIR_MBDRC).size > 100)
            assertTrue(db.parametersForModule(AcdbKeyCatalog.MID_MSIIR).size > 100)
        }

        // C. Redmi Note 7 `lavender` (Legacy QCMSNDDB SDM660: AVDB Speaker/Headset + GCDB Global)
        val lavDir = File("/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs/vendor")
        val lavSpeaker = File(lavDir, "etc/acdbdata/MTP/MTP_Speaker_cal.acdb")
        val lavGlobal = File(lavDir, "etc/acdbdata/MTP/MTP_Global_cal.acdb")
        if (lavSpeaker.isFile && lavGlobal.isFile) {
            val platXml = File(lavDir, "etc/audio_platform_info.xml").takeIf { it.isFile }?.readText().orEmpty()
            val legDict = AcdbContainerParser.buildLegacyDictionary(listOf(platXml))

            val spkRes = AcdbContainerParser.parse(lavSpeaker.readBytes(), lavSpeaker.absolutePath, legacyDictionary = legDict)
            assertTrue("Lavender Speaker parse failed: $spkRes", spkRes is AcdbParseResult.Success)
            val spkDb = ((spkRes as AcdbParseResult.Success).container as ParsedAcdbContainer.LegacyQcmsnddb).db
            assertEquals("AVDB", spkDb.metadata.dbType)
            assertEquals("Speaker", spkDb.metadata.deviceCategory)
            assertTrue(spkDb.parameters.any { it.moduleId == AcdbKeyCatalog.LEGACY_MID_MBDRC })
            assertTrue(spkDb.parameters.any { it.moduleId == AcdbKeyCatalog.LEGACY_MID_IIR_TUNING_FILTER })
            assertTrue(spkDb.parameters.any { it.deviceName == "SND_DEVICE_OUT_SPEAKER" })

            val glbRes = AcdbContainerParser.parse(lavGlobal.readBytes(), lavGlobal.absolutePath, legacyDictionary = legDict)
            assertTrue("Lavender Global parse failed: $glbRes", glbRes is AcdbParseResult.Success)
            val glbDb = ((glbRes as AcdbParseResult.Success).container as ParsedAcdbContainer.LegacyQcmsnddb).db
            assertEquals("GCDB", glbDb.metadata.dbType)
            assertTrue(glbDb.parameters.isNotEmpty())
        }
    }

    // ========================================================================
    // Helpers for building deterministic synthetic containers
    // ========================================================================

    private fun buildSyntheticAudioReachAcdb(includeGals: Boolean, padHeaderTo44: Boolean): ByteArray {
        fun u32(v: Int): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
        fun chunk(tag: String, payload: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag.toByteArray(Charsets.US_ASCII))
            out.write(u32(payload.size))
            out.write(payload)
            return out.toByteArray()
        }

        // POOL entries:
        // off 0: blob size=4, payload=[1,0,0,0] (8 bytes -> 0..7)
        // off 8: graph sg list: size=12, nsg=1, sg=0xB0000008, ndst=0 (16 bytes -> 8..23)
        // off 24: GALS string: size=21, " 2 | DeviceRX_Speaker" (25 bytes -> 24..48)
        // off 52: MTKL key list: size=8, nk=1, key=0xA4000000 (Volume) (12 bytes -> 52..63)
        val poolStream = ByteArrayOutputStream()
        poolStream.write(u32(4)); poolStream.write(byteArrayOf(1, 0, 0, 0)) // off 0
        poolStream.write(u32(12)); poolStream.write(u32(1)); poolStream.write(u32(0xB0000008.toInt())); poolStream.write(u32(0)) // off 8
        val aliasBytes = " 2 | DeviceRX_Speaker".toByteArray(Charsets.UTF_8) // 21 bytes
        poolStream.write(u32(aliasBytes.size)); poolStream.write(aliasBytes) // off 24..48
        poolStream.write(ByteArray(3)) // pad 49..51 -> off 52
        poolStream.write(u32(8)); poolStream.write(u32(1)); poolStream.write(u32(0xA4000000.toInt())) // off 52
        val poolPayload = poolStream.toByteArray()

        val verStr = if (padHeaderTo44) "CLIVers_1\u0000\u0000\u0000".toByteArray() else "CLIVers_1\u0000".toByteArray()
        val headBuf = ByteBuffer.allocate(32 + verStr.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(1).putInt(1).putInt(0).putInt(0).putInt(1700000000).putInt(verStr.size)
            .put(verStr).array()

        val gkvtBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1) // nt=1
            .putInt(1).putInt(1) // nk=1, ne=1
            .putInt(0xA2000000.toInt()).putInt(0) // key=DeviceRX, lutOff=0
            .array()
        val gkvlBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1) // lk=1, ln=1
            .putInt(0xA2000001.toInt()).putInt(8).putInt(0) // val=Speaker, sgo=8, dato=0
            .array()

        val sgitBuf = ByteBuffer.allocate(4 + 12 + 16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1) // nsg=1
            .putInt(0xB0000008.toInt()).putInt(1).putInt(16)
            .putInt(2).putInt(1)
            .putInt(0x07001017).putInt(0x4017)
            .array()

        val csluBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xB0000008.toInt()).putInt(1).putInt(0).putInt(0).array()
        val caktBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xA5000000.toInt()).array() // SamplingRate
        val cdluBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1)
            .putInt(48000).putInt(0).putInt(0).putInt(0).array()
        val cddeBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2)
            .putInt(0x4017).putInt(0x08001026)
            .putInt(0x4017).putInt(0x08001028)
            .array()
        val cddoBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2).putInt(0).putInt(0).array()

        val mtklBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xC0000004.toInt()).putInt(52).array()
        val mtktBuf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xB0000008.toInt()).putInt(0xC0000004.toInt()).putInt(0).array()
        val mtluBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(3).putInt(0).putInt(0).array()
        val mtdeBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0x4017).putInt(0x08001026).array()
        val mtdoBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0).array()

        val body = ByteArrayOutputStream()
        body.write(chunk("HEAD", headBuf))
        body.write(chunk("GKVT", gkvtBuf))
        body.write(chunk("GKVL", gkvlBuf))
        body.write(chunk("CSLU", csluBuf))
        body.write(chunk("CAKT", caktBuf))
        body.write(chunk("CDLU", cdluBuf))
        body.write(chunk("CDDE", cddeBuf))
        body.write(chunk("CDDO", cddoBuf))
        body.write(chunk("MTKT", mtktBuf))
        body.write(chunk("MTLU", mtluBuf))
        body.write(chunk("MTDE", mtdeBuf))
        body.write(chunk("MTDO", mtdoBuf))
        body.write(chunk("SGIT", sgitBuf))
        body.write(chunk("POOL", poolPayload))
        body.write(chunk("MTKL", mtklBuf))
        if (includeGals) {
            val galsBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(1).putInt(1).putInt(1)
                .putInt(0xA2000000.toInt()).putInt(0xA2000001.toInt()).putInt(24)
                .array()
            body.write(chunk("GALS", galsBuf))
        }
        val bodyBytes = body.toByteArray()

        return ByteBuffer.allocate(12 + bodyBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("ACDB".toByteArray(Charsets.US_ASCII))
            .putInt(0)
            .putInt(bodyBytes.size)
            .put(bodyBytes)
            .array()
    }

    private fun buildSyntheticLegacyQcmsnddb(): ByteArray {
        fun chunk8(tag8: String, payload: ByteArray): ByteArray {
            require(tag8.length == 8)
            val out = ByteArrayOutputStream()
            out.write(tag8.toByteArray(Charsets.US_ASCII))
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.size).array())
            out.write(payload)
            return out.toByteArray()
        }

        val mod17 = "2026-12-26 12:00Z".toByteArray(Charsets.US_ASCII) // exact 17B odd length
        val spkUtf16 = "Speaker".toByteArray(Charsets.UTF_16LE)
        val devCatIn = ByteBuffer.allocate(8 + spkUtf16.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2).putInt(spkUtf16.size).put(spkUtf16).array()

        val acgiLut = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .putInt(124).putInt(48000).putInt(0x11130).putInt(0).putInt(0)
            .array()
        val acgiCdft = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0x00010C06).putInt(0x00010C07).array()
        val acgiCdot = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(3).array() // deliberately unaligned offset 3 in DATAPOOL!
        val dataPool = ByteArrayOutputStream().apply {
            write(ByteArray(3)) // 0..2 padding -> entry starts at odd offset 3
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(4).array())
            write(byteArrayOf(0x01, 0x02, 0x03, 0x04))
        }.toByteArray()

        val chunksStream = ByteArrayOutputStream()
        chunksStream.write(chunk8("MODIFIED", mod17))
        chunksStream.write(chunk8("DEVCATIN", devCatIn))
        chunksStream.write(chunk8("ACGILUT0", acgiLut))
        chunksStream.write(chunk8("ACGICDFT", acgiCdft))
        chunksStream.write(chunk8("ACGICDOT", acgiCdot))
        chunksStream.write(chunk8("DATAPOOL", dataPool))
        val chunksBytes = chunksStream.toByteArray()

        return ByteBuffer.allocate(32 + chunksBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("QCMSNDDB".toByteArray(Charsets.US_ASCII))
            .putLong(0L)
            .put("AVDB".toByteArray(Charsets.US_ASCII))
            .putInt(0)
            .putInt(chunksBytes.size + 8)
            .putInt(chunksBytes.size + 8)
            .put(chunksBytes)
            .array()
    }
}
