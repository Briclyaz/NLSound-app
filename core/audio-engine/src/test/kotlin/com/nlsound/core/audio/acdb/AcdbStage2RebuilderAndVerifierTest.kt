package com.nlsound.core.audio.acdb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class AcdbStage2RebuilderAndVerifierTest {

    // ========================================================================
    // 1. Byte-Exact Round-Trip & No-Op Identity Tests
    // ========================================================================

    @Test
    fun `empty and identical-payload edits preserve 100 percent byte-exact SHA-256 round-trip`() {
        val synAr42 = buildSyntheticAudioReachWithVoice(padHeaderTo44 = false)
        val synAr44 = buildSyntheticAudioReachWithVoice(padHeaderTo44 = true)
        val synLegacy = buildSyntheticLegacyWithTailChunk()

        for (stock in listOf(synAr42, synAr44, synLegacy)) {
            val stockSha = sha256(stock)
            val emptyRebuild = AcdbContainerRebuilder.rebuild(stock, emptyList())
            assertEquals(0, emptyRebuild.stats.appliedDotUpdateCount)
            assertEquals(0, emptyRebuild.stats.appendedPoolBytes)
            assertEquals(stockSha, sha256(emptyRebuild.bytes))
            assertArrayEquals(stock, emptyRebuild.bytes)
        }

        // Identical payload edit -> detected as no-op, 0 bytes appended, identical SHA-256
        val parsed = (AcdbContainerParser.parse(synAr44) as AcdbParseResult.Success).container as ParsedAcdbContainer.AudioReach
        val firstParam = parsed.db.parameters.first()
        val stockPayload = parsed.db.readPayload(firstParam)
        val noopRes = AcdbContainerRebuilder.rebuild(
            originalBytes = synAr44,
            edits = listOf(AcdbRawDotEdit(firstParam.dotFileOffset, stockPayload)),
            skipIdenticalPayloads = true,
        )
        assertEquals(1, noopRes.stats.noopIdenticalEditCount)
        assertEquals(0, noopRes.stats.appliedDotUpdateCount)
        assertEquals(0, noopRes.stats.appendedPoolBytes)
        assertEquals(sha256(synAr44), sha256(noopRes.bytes))
    }

    // ========================================================================
    // 2. AudioReach CoW Pool Unsharing, Deduplication, Growth & CDLU+MTLU Sync
    // ========================================================================

    @Test
    fun `AudioReach CoW unshares POOL, deduplicates blobs, syncs CDLU+MTLU, and handles post-POOL VCCD`() {
        val stockBytes = buildSyntheticAudioReachWithVoice(padHeaderTo44 = false)
        val stockDb = ((AcdbContainerParser.parse(stockBytes) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db

        // Verify initial shared state: poolOffset 0 is shared by CDDO (2 params), MTDO (1 param), VCCD (1 param), GKVL.dato (1)
        assertTrue((stockDb.poolRefCounts[0] ?: 0) >= 4)

        // Step A: Patch MODULE_ENABLE (0x08001026) in CDLU with syncRuntimeModuleTags=true
        val disablePayload = byteArrayOf(0, 0, 0, 0)
        val stepA = AcdbContainerRebuilder.rebuildAudioReachParameters(
            db = stockDb,
            patches = listOf(
                AcdbAudioReachParamPatch(
                    subgraphId = 0xB0000008u,
                    instanceId = 0x4017u,
                    paramId = AcdbKeyCatalog.PID_MODULE_ENABLE,
                    newPayload = disablePayload,
                    syncRuntimeModuleTags = true,
                ),
            ),
        )
        // Both CDDO and MTDO updated, deduplicated into 1 appended blob (4B len + 4B payload = 8B)
        assertEquals(2, stepA.stats.appliedDotUpdateCount)
        assertEquals(1, stepA.stats.synchronizedMtluDotCount)
        assertEquals(1, stepA.stats.appendedUniqueBlobs)
        assertEquals(8, stepA.stats.appendedPoolBytes)

        val dbA = ((AcdbContainerParser.parse(stepA.bytes) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db

        val cddoEnable = dbA.parameters.first {
            it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST && it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
        }
        val mtdoEnable = dbA.parameters.first {
            it.domain == AudioReachCalDomain.MODULE_TAG_TKV && it.paramId == AcdbKeyCatalog.PID_MODULE_ENABLE
        }
        val cddoMbdrc = dbA.parameters.first {
            it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST && it.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS
        }
        val vccdVoice = dbA.parameters.first {
            it.domain == AudioReachCalDomain.VOICE_VCPM
        }

        // Patched records point to new deduplicated tail offset and read [0,0,0,0]
        assertTrue(cddoEnable.poolOffset >= stockDb.poolChunkPayloadSize)
        assertEquals(cddoEnable.poolOffset, mtdoEnable.poolOffset)
        assertArrayEquals(disablePayload, dbA.readPayload(cddoEnable))
        assertArrayEquals(disablePayload, dbA.readPayload(mtdoEnable))

        // Unpatched siblings that shared poolOffset=0 remain 100% untouched ([1,0,0,0])!
        assertEquals(0, cddoMbdrc.poolOffset)
        assertEquals(0, vccdVoice.poolOffset)
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), dbA.readPayload(cddoMbdrc))
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), dbA.readPayload(vccdVoice))
        // Shifted post-POOL GALS alias string remains intact
        assertEquals("DeviceRX_Speaker", dbA.graphs.single().displayAlias)

        // Step B: Enlarge MBDRC payload to odd 117 bytes AND patch post-POOL VCCD voice record simultaneously!
        val enlargedMbdrc = ByteArray(117) { idx -> (idx * 7 + 3).toByte() }
        val patchedVoice = byteArrayOf(0x55, 0x66, 0x77, 0x11, 0x22, 0x33)
        val stepB = AcdbContainerRebuilder.rebuild(
            originalBytes = stepA.bytes,
            edits = listOf(
                AcdbRawDotEdit(cddoMbdrc.dotFileOffset, enlargedMbdrc),
                AcdbRawDotEdit(vccdVoice.dotFileOffset, patchedVoice),
            ),
        )
        assertEquals(2, stepB.stats.appliedDotUpdateCount)
        assertEquals(2, stepB.stats.appendedUniqueBlobs)
        // 4-byte alignment invariant on POOL size and exact declaredDataLength invariant (12 + decl == fileSize)
        assertEquals(0, stepB.stats.appendedPoolBytes % 4)
        assertEquals(stepB.bytes.size, 12 + stepB.bytes.readI32LE(8))

        val verifyB = AcdbPureKotlinVerifier.verifyBytes(stepB.bytes, "stepB.acdb")
        assertTrue("PureKotlinVerifier failed: $verifyB", verifyB.ok && verifyB.structuralOk)

        val dbB = ((AcdbContainerParser.parse(stepB.bytes) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.AudioReach).db
        assertEquals(0, dbB.poolChunkPayloadSize % 4)
        val mbdrcAfter = dbB.parameters.first {
            it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST && it.paramId == AcdbKeyCatalog.PID_IIR_MBDRC_CONFIG_PARAMS
        }
        val voiceAfter = dbB.parameters.first { it.domain == AudioReachCalDomain.VOICE_VCPM }
        assertArrayEquals(enlargedMbdrc, dbB.readPayload(mbdrcAfter))
        assertArrayEquals(patchedVoice, dbB.readPayload(voiceAfter))
        assertEquals("DeviceRX_Speaker", dbB.graphs.single().displayAlias)
    }

    // ========================================================================
    // 3. Legacy QCMSNDDB CoW Unsharing, Growth & Trailing ACSWVER2 Shift
    // ========================================================================

    @Test
    fun `Legacy QCMSNDDB CoW unshares shared DATAPOOL entry and shifts trailing ACSWVER2 intact`() {
        val stock = buildSyntheticLegacyWithTailChunk()
        val stockDb = ((AcdbContainerParser.parse(stock, "MTP_Speaker_cal.acdb") as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.LegacyQcmsnddb).db

        assertEquals(2, stockDb.parameters.size)
        // Both device 14 (Speaker) and device 10 (Handset) share the exact same DATAPOOL offset 3!
        assertEquals(stockDb.parameters[0].dataPoolOffset, stockDb.parameters[1].dataPoolOffset)
        assertTrue(stockDb.isDataPoolEntryShared(stockDb.parameters[0].dataPoolOffset))

        val newSpeakerMbdrc = ByteArray(42) { (0xA0 + it).toByte() }
        val rebuilt = AcdbContainerRebuilder.rebuildLegacyParameters(
            db = stockDb,
            patches = listOf(
                AcdbLegacyParamPatch(
                    moduleId = AcdbKeyCatalog.LEGACY_MID_MBDRC,
                    paramId = 0x00010C07u,
                    deviceIdFilter = 14,
                    newPayload = newSpeakerMbdrc,
                ),
            ),
        )

        assertEquals(1, rebuilt.stats.appliedDotUpdateCount)
        assertEquals(1, rebuilt.stats.appendedUniqueBlobs)
        assertEquals(rebuilt.bytes.size - 32, rebuilt.bytes.readI32LE(24))
        assertEquals(rebuilt.bytes.size - 32, rebuilt.bytes.readI32LE(28))

        val verify = AcdbPureKotlinVerifier.verifyBytes(rebuilt.bytes, "MTP_Speaker_cal.acdb")
        assertTrue("Legacy verify failed: $verify", verify.ok && verify.structuralOk)

        val newDb = ((AcdbContainerParser.parse(rebuilt.bytes, "MTP_Speaker_cal.acdb") as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.LegacyQcmsnddb).db
        val spkRec = newDb.parameters.first { it.deviceId == 14 }
        val earRec = newDb.parameters.first { it.deviceId == 10 }

        assertNotEquals(spkRec.dataPoolOffset, earRec.dataPoolOffset)
        assertArrayEquals(newSpeakerMbdrc, newDb.readPayload(spkRec))
        // Handset record still points to untouched factory offset 3 ([1, 2, 3, 4])!
        assertEquals(3, earRec.dataPoolOffset)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), newDb.readPayload(earRec))

        // Trailing ACSWVER2 chunk after DATAPOOL was shifted cleanly without corruption
        val acsw = newDb.chunk("ACSWVER2")
        assertNotNull(acsw)
        assertEquals(16, acsw!!.payloadSize)
        assertEquals(0x12345678, rebuilt.bytes.readI32LE(acsw.payloadOffset))
    }

    // ========================================================================
    // 4. Real Device Dumps: Round-Trip + CoW Rebuild + Native acdb_probe Check
    // ========================================================================

    @Test
    fun `real dumps pass byte-exact round-trip, CoW unsharing, and native libacdb_probe verification`() {
        val nativeProbe = findNativeAcdbProbeForArm64Host()

        // A. OPPO Find X6 Pro (`kalama`) & Xiaomi 13 Ultra (`ishtar`)
        val audioReachDumps = listOf(
            File("/data/data/com.termux/files/usr/tmp/acdb_re/odm_acdb_cal.acdb"),
            File("/data/data/com.termux/files/home/device_dumps/xiaomi_13_ultra_ishtar_sm8550/fs/odm/etc/acdbdata/Forte/Forte_acdb_cal.acdb"),
        ).filter { it.isFile }

        for (acdbFile in audioReachDumps) {
            val stockBytes = acdbFile.readBytes()
            val stockSha = sha256(stockBytes)

            // 1. 100% Byte-exact Round-Trip
            val rt = AcdbContainerRebuilder.rebuild(stockBytes, emptyList())
            assertEquals("Round-trip SHA mismatch for ${acdbFile.name}", stockSha, sha256(rt.bytes))

            // 2. CoW Unsharing + Enlarged Payload on a real shared MSIIR / MBDRC parameter
            val db = ((AcdbContainerParser.parse(stockBytes, acdbFile.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db
            val sharedTarget = db.parameters.firstOrNull { rec ->
                rec.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST &&
                    (rec.moduleId == AcdbKeyCatalog.MID_IIR_MBDRC || rec.moduleId == AcdbKeyCatalog.MID_MSIIR) &&
                    db.isPoolEntryShared(rec.poolOffset) &&
                    rec.payloadSize > 0
            } ?: db.parameters.first { it.domain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST && it.payloadSize > 0 }

            val origSharedBlob = db.readPayload(sharedTarget)
            val siblingDotsAtSamePoolOff = db.parameters
                .filter { it.poolOffset == sharedTarget.poolOffset && it.dotFileOffset != sharedTarget.dotFileOffset }
                .map { it.dotFileOffset }
                .toSet()

            // Grow payload by +20 bytes to exercise chunk shifting on 2.6-2.7 MB database
            val grownPayload = origSharedBlob + ByteArray(20) { (0x41 + it).toByte() }
            val cowRes = AcdbContainerRebuilder.rebuild(
                originalBytes = stockBytes,
                edits = listOf(AcdbRawDotEdit(sharedTarget.dotFileOffset, grownPayload)),
            )
            assertEquals(1, cowRes.stats.appliedDotUpdateCount)
            assertTrue(cowRes.stats.appendedPoolBytes >= 24)
            assertEquals(cowRes.bytes.size, 12 + cowRes.bytes.readI32LE(8))

            val reparsed = ((AcdbContainerParser.parse(cowRes.bytes, acdbFile.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.AudioReach).db
            assertEquals(db.graphs.size, reparsed.graphs.size)
            assertEquals(db.subgraphs.size, reparsed.subgraphs.size)
            assertEquals(db.parameters.size, reparsed.parameters.size)

            val updatedRec = reparsed.parameters.first { it.dotFileOffset == sharedTarget.dotFileOffset }
            assertArrayEquals(grownPayload, reparsed.readPayload(updatedRec))

            for (sibDot in siblingDotsAtSamePoolOff.take(10)) {
                val sibRec = reparsed.parameters.first { it.dotFileOffset == sibDot }
                assertEquals(sharedTarget.poolOffset, sibRec.poolOffset)
                assertArrayEquals(origSharedBlob, reparsed.readPayload(sibRec))
            }

            if (nativeProbe != null) {
                val report = runNativeStructuralVerify(nativeProbe, cowRes.bytes)
                assertTrue("Native acdb_probe failed on rebuilt ${acdbFile.name}: $report", report.ok && report.structuralOk)
                assertEquals(db.graphs.size, report.graphCount)
                assertEquals(db.subgraphs.size, report.subgraphCount)
            }
        }

        // B. Redmi Note 7 (`lavender`) Legacy QCMSNDDB
        val lavSpeaker = File(
            "/data/data/com.termux/files/home/device_dumps/redmi_note_7_lavender_crdroid_a17/configs/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb",
        )
        if (lavSpeaker.isFile) {
            val stockBytes = lavSpeaker.readBytes()
            val rt = AcdbContainerRebuilder.rebuild(stockBytes, emptyList())
            assertEquals(sha256(stockBytes), sha256(rt.bytes))

            val db = ((AcdbContainerParser.parse(stockBytes, lavSpeaker.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.LegacyQcmsnddb).db
            val target = db.parameters.first {
                it.moduleId == AcdbKeyCatalog.LEGACY_MID_MBDRC || it.moduleId == AcdbKeyCatalog.LEGACY_MID_IIR_TUNING_FILTER
            }
            val origBlob = db.readPayload(target)
            val grownBlob = origBlob + ByteArray(16) { 0x2A }
            val cowRes = AcdbContainerRebuilder.rebuild(
                originalBytes = stockBytes,
                edits = listOf(AcdbRawDotEdit(target.cdotFileOffset, grownBlob)),
            )
            assertEquals(1, cowRes.stats.appliedDotUpdateCount)
            val reparsed = ((AcdbContainerParser.parse(cowRes.bytes, lavSpeaker.absolutePath) as AcdbParseResult.Success)
                .container as ParsedAcdbContainer.LegacyQcmsnddb).db
            assertEquals(db.parameters.size, reparsed.parameters.size)
            val updated = reparsed.parameters.first { it.cdotFileOffset == target.cdotFileOffset }
            assertArrayEquals(grownBlob, reparsed.readPayload(updated))

            if (nativeProbe != null) {
                val report = runNativeStructuralVerify(nativeProbe, cowRes.bytes)
                assertTrue("Native acdb_probe failed on rebuilt lavender Speaker: $report", report.ok && report.structuralOk)
            }
        }
    }

    // ========================================================================
    // Helpers
    // ========================================================================

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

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

    private fun runNativeStructuralVerify(probeBin: File, acdbBytes: ByteArray): AcdbVerificationReport {
        val tmp = File.createTempFile("nls_stage2_test_", ".acdb")
        try {
            tmp.writeBytes(acdbBytes)
            val proc = ProcessBuilder(probeBin.absolutePath, "--structural-only", "--verify", tmp.absolutePath)
                .redirectErrorStream(false)
                .start()
            val stdout = proc.inputStream.bufferedReader().readText()
            proc.waitFor(10, TimeUnit.SECONDS)
            val parsed = AcdbPureKotlinVerifier.parseNativeProbeJson(stdout)
            assertNotNull("Failed to parse acdb_probe JSON from: $stdout", parsed)
            return parsed!!
        } finally {
            tmp.delete()
        }
    }

    private fun buildSyntheticAudioReachWithVoice(padHeaderTo44: Boolean): ByteArray {
        fun u32(v: Int): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
        fun chunk(tag: String, payload: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag.toByteArray(Charsets.US_ASCII))
            out.write(u32(payload.size))
            out.write(payload)
            return out.toByteArray()
        }

        val poolStream = ByteArrayOutputStream()
        poolStream.write(u32(4)); poolStream.write(byteArrayOf(1, 0, 0, 0)) // off 0 (8B)
        poolStream.write(u32(12)); poolStream.write(u32(1)); poolStream.write(u32(0xB0000008.toInt())); poolStream.write(u32(0)) // off 8 (16B)
        val aliasBytes = " 2 | DeviceRX_Speaker".toByteArray(Charsets.UTF_8) // 21B
        poolStream.write(u32(aliasBytes.size)); poolStream.write(aliasBytes) // off 24..48
        poolStream.write(ByteArray(3)) // pad 49..51 -> off 52
        poolStream.write(u32(8)); poolStream.write(u32(1)); poolStream.write(u32(0xA4000000.toInt())) // off 52..63 (12B)
        val poolPayload = poolStream.toByteArray()

        val verStr = if (padHeaderTo44) "CLIVers_1\u0000\u0000\u0000".toByteArray() else "CLIVers_1\u0000".toByteArray()
        val headBuf = ByteBuffer.allocate(32 + verStr.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(1).putInt(1).putInt(0).putInt(0).putInt(1700000000).putInt(verStr.size)
            .put(verStr).array()

        val gkvtBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(1).putInt(0xA2000000.toInt()).putInt(0).array()
        val gkvlBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(0xA2000001.toInt()).putInt(8).putInt(0).array()

        val sgitBuf = ByteBuffer.allocate(4 + 12 + 16 + 12 + 16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2)
            .putInt(0xB0000008.toInt()).putInt(1).putInt(16).putInt(2).putInt(1).putInt(0x07001017).putInt(0x4017)
            .putInt(0xB000003E.toInt()).putInt(1).putInt(16).putInt(2).putInt(1).putInt(0x07001002).putInt(0x5001)
            .array()

        val csluBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xB0000008.toInt()).putInt(1).putInt(0).putInt(0).array()
        val caktBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xA5000000.toInt()).array()
        val cdluBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(48000).putInt(0).putInt(0).putInt(0).array()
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

        // Post-POOL VCCD + VCKT + VCLU + VCDE (referencing poolOffset=0)
        val vcktBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0xA5000000.toInt()).array()
        val vcluBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(16000).array()
        val vcdeBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1) // defCount=1, followed immediately at +4 by (iid, pid) pairs
            .putInt(0x5001).putInt(0x08001006)
            .array()
        // VCCD: 12B preamble (u0=4, u1=1, nsg=1) + sg(sgId=0xB000003E, tableSize=44, 12B u, numCt=1)
        // + ct(ctsz=24, vcktOff=0, calDataSz=20, numCalObjs=1, vcluOff=0, vcdeOff=0, numOffs=1, poolOff=0)
        // Real-dump invariant: ctEnd = ctPos + 4 + ctsz, and ctsz = calDataSz + 8 (e.g. kalama 172 / 164).
        val vccdBuf = ByteBuffer.allocate(12 + 8 + 48).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(4).putInt(1).putInt(1) // 12B preamble
            .putInt(0xB000003E.toInt()).putInt(48) // sg header (8B) -> tableSize=48 (16B sg fields + 32B ct)
            .putInt(1).putInt(0).putInt(0).putInt(1) // 16B sg fields (numCt=1)
            .putInt(28) // ctsz = 28 -> ct total = 4 + 28 = 32B
            .putInt(0) // vcktOff
            .putInt(20) // calDataSz = 20 (4B numCalObjs + 16B calObj)
            .putInt(1) // numCalObjs = 1
            .putInt(0).putInt(0).putInt(1).putInt(0) // vcluOff=0, vcdeOff=0, numOffs=1, poolOff=0
            .array()

        val galsBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(1).putInt(1)
            .putInt(0xA2000000.toInt()).putInt(0xA2000001.toInt()).putInt(24)
            .array()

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
        body.write(chunk("VCCD", vccdBuf))
        body.write(chunk("VCKT", vcktBuf))
        body.write(chunk("VCLU", vcluBuf))
        body.write(chunk("VCDE", vcdeBuf))
        body.write(chunk("MTKL", mtklBuf))
        body.write(chunk("GALS", galsBuf))
        val bodyBytes = body.toByteArray()

        return ByteBuffer.allocate(12 + bodyBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("ACDB".toByteArray(Charsets.US_ASCII))
            .putInt(0)
            .putInt(bodyBytes.size)
            .put(bodyBytes)
            .array()
    }

    private fun buildSyntheticLegacyWithTailChunk(): ByteArray {
        fun chunk8(tag8: String, payload: ByteArray): ByteArray {
            require(tag8.length == 8)
            val out = ByteArrayOutputStream()
            out.write(tag8.toByteArray(Charsets.US_ASCII))
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.size).array())
            out.write(payload)
            return out.toByteArray()
        }

        val mod17 = "2026-12-26 12:00Z".toByteArray(Charsets.US_ASCII)
        // 2 rows in ACGILUT0: device 14 (Speaker) and device 10 (Handset), separate CDOT entries (0 and 8) both pointing to dpOff=3!
        val acgiLut = ByteBuffer.allocate(4 + 2 * 20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2)
            .putInt(14).putInt(48000).putInt(0x11130).putInt(0).putInt(0)
            .putInt(10).putInt(48000).putInt(0x11130).putInt(0).putInt(8)
            .array()
        val acgiCdft = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0x00010C06).putInt(0x00010C07).array()
        val acgiCdot = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(3) // cdotOff=0 -> dpOff=3
            .putInt(1).putInt(3) // cdotOff=8 -> dpOff=3 (shared!)
            .array()
        val dataPool = ByteArrayOutputStream().apply {
            write(ByteArray(3))
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(4).array())
            write(byteArrayOf(0x01, 0x02, 0x03, 0x04))
            write(ByteArray(1)) // total 12 bytes (mod 4 == 0)
        }.toByteArray()
        val acswVer2 = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x12345678).putInt(1).putInt(2).putInt(3).array()

        val chunksStream = ByteArrayOutputStream()
        chunksStream.write(chunk8("MODIFIED", mod17))
        chunksStream.write(chunk8("ACGILUT0", acgiLut))
        chunksStream.write(chunk8("ACGICDFT", acgiCdft))
        chunksStream.write(chunk8("ACGICDOT", acgiCdot))
        chunksStream.write(chunk8("DATAPOOL", dataPool))
        chunksStream.write(chunk8("ACSWVER2", acswVer2))
        val chunksBytes = chunksStream.toByteArray()

        return ByteBuffer.allocate(32 + chunksBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("QCMSNDDB".toByteArray(Charsets.US_ASCII))
            .putLong(0L)
            .put("AVDB".toByteArray(Charsets.US_ASCII))
            .putInt(0)
            .putInt(chunksBytes.size)
            .putInt(chunksBytes.size)
            .put(chunksBytes)
            .array()
    }
}
