package com.nlsound.core.audio.acdb

/**
 * Pure-Kotlin binary parser for Qualcomm Legacy AudioDB `.acdb` databases
 * (`magic = "QCMSNDDB"`, `AVDB` / `GCDB`, Snapdragon <= 865/870).
 *
 * Handles unaligned 8-character chunk headers (`0x3D`, `0x63`, `0x99`, etc.), UTF-16LE metadata,
 * all 7 calibration LUT triples (`ACGI`, `ACGD`, `AVOL`, `AFEC`, `AFE `, `ASTM`, `VST2`),
 * and scans every `*CDOT` chunk in the file so `dataPoolRefCounts` accounts for 100% of voice/audio
 * references into `DATAPOOL`.
 */
object LegacyQcmsnddbParser {

    private const val FILE_PREAMBLE_SIZE = 32
    private const val CHUNK_HEADER_SIZE = 12

    fun isLegacyQcmsnddbMagic(bytes: ByteArray): Boolean =
        bytes.size >= FILE_PREAMBLE_SIZE &&
            bytes[0] == 'Q'.code.toByte() &&
            bytes[1] == 'C'.code.toByte() &&
            bytes[2] == 'M'.code.toByte() &&
            bytes[3] == 'S'.code.toByte() &&
            bytes[4] == 'N'.code.toByte() &&
            bytes[5] == 'D'.code.toByte() &&
            bytes[6] == 'D'.code.toByte() &&
            bytes[7] == 'B'.code.toByte()

    fun parse(
        bytes: ByteArray,
        sourcePath: String = "",
        platformDictionary: LegacyPlatformDictionary = LegacyPlatformDictionary(),
    ): AcdbParseResult {
        if (bytes.isEmpty() || bytes.all { it == 0.toByte() }) {
            return AcdbParseResult.ZeroedEmptyFile(sourcePath)
        }
        if (!isLegacyQcmsnddbMagic(bytes)) {
            return AcdbParseResult.UnsupportedFormat(sourcePath, "Missing QCMSNDDB magic")
        }

        val dbType = String(bytes, 16, 4, Charsets.US_ASCII).trim('\u0000', ' ')
        val dataLen1 = bytes.readI32LE(24)
        val dataLen2 = bytes.readI32LE(28)

        val chunks = ArrayList<AcdbChunkSlice>(64)
        var offset = FILE_PREAMBLE_SIZE
        while (offset + CHUNK_HEADER_SIZE <= bytes.size) {
            val tagBytes = bytes.copyOfRange(offset, offset + 8)
            if (tagBytes.all { it == 0.toByte() }) break
            if (!tagBytes.all { it in 32..126 }) {
                return AcdbParseResult.CorruptedContainer(
                    sourcePath,
                    "Invalid non-ASCII 8-byte chunk tag at 0x${offset.toString(16)}",
                )
            }
            val tag = String(tagBytes, Charsets.US_ASCII)
            val sz = bytes.readI32LE(offset + 8)
            val payloadOff = offset + CHUNK_HEADER_SIZE
            if (sz < 0 || payloadOff.toLong() + sz.toLong() > bytes.size.toLong()) {
                return AcdbParseResult.CorruptedContainer(
                    sourcePath,
                    "Legacy chunk '$tag' at 0x${offset.toString(16)} overflows file (size=$sz, file=${bytes.size})",
                )
            }
            chunks += AcdbChunkSlice(
                tag = tag,
                headerOffset = offset,
                payloadOffset = payloadOff,
                payloadSize = sz,
            )
            offset = payloadOff + sz
        }

        val byTrimmedTag = chunks.associateBy { it.tag.trimEnd() }
        val dataPool = byTrimmedTag["DATAPOOL"]
            ?: return if (dbType !in setOf("AVDB", "GCDB") && chunks.none { it.tag.trimEnd().endsWith("CDOT") }) {
                AcdbParseResult.UnsupportedFormat(
                    sourcePath,
                    "Non-calibration QCMSNDDB topology sidecar (dbType='$dbType', no DATAPOOL/*CDOT)",
                )
            } else {
                AcdbParseResult.CorruptedContainer(sourcePath, "Missing required DATAPOOL chunk")
            }

        val metadata = extractMetadata(bytes, byTrimmedTag, dbType, dataLen1, dataLen2, sourcePath)

        // Pre-count references across ALL *CDOT chunks (including voice VPDYCDOT / VPSTCDOT / VDPICDOT)
        // so future Copy-on-Write unsharing never corrupts a shared voice/audio DATAPOOL entry.
        val dataPoolRefCounts = HashMap<Int, Int>(2048)
        for (chunk in chunks) {
            if (chunk.tag.trimEnd().endsWith("CDOT")) {
                scanCdotReferences(bytes, chunk, dataPool, dataPoolRefCounts)
            }
        }

        val parameters = ArrayList<LegacyParamRecord>(2048)
        for (table in LegacyCalTable.entries) {
            val lut = byTrimmedTag[table.lutTag.trimEnd()] ?: continue
            val cdft = byTrimmedTag[table.cdftTag.trimEnd()] ?: continue
            val cdot = byTrimmedTag[table.cdotTag.trimEnd()] ?: continue
            parseTableRecords(
                bytes = bytes,
                table = table,
                lut = lut,
                cdft = cdft,
                cdot = cdot,
                dataPool = dataPool,
                fileCategory = metadata.deviceCategory,
                platformDictionary = platformDictionary,
                out = parameters,
            )
        }

        return AcdbParseResult.Success(
            ParsedAcdbContainer.LegacyQcmsnddb(
                LegacyQcmsnddbDatabase(
                    sourcePath = sourcePath,
                    rawBytes = bytes,
                    metadata = metadata,
                    chunks = chunks,
                    parameters = parameters,
                    dataPoolPayloadOffset = dataPool.payloadOffset,
                    dataPoolPayloadSize = dataPool.payloadSize,
                    dataPoolRefCounts = dataPoolRefCounts,
                ),
            ),
        )
    }

    private fun extractMetadata(
        bytes: ByteArray,
        byTag: Map<String, AcdbChunkSlice>,
        dbType: String,
        dataLen1: Int,
        dataLen2: Int,
        sourcePath: String,
    ): LegacyQcmsnddbMetadata {
        val modified = byTag["MODIFIED"]?.let { readAscii(bytes, it) }.orEmpty()
        val swpName = byTag["SWPNAME"]?.let { readUtf16LeAuto(bytes, it) }.orEmpty()
        val swpVers = byTag["SWPVERS"]?.takeIf { it.payloadSize >= 12 }?.let { c ->
            val p = c.payloadOffset
            "${bytes.readI32LE(p)}.${bytes.readI32LE(p + 4)}.${bytes.readI32LE(p + 8)}"
        }.orEmpty()
        val oemInfo = byTag["OEMINFO"]?.let { readUtf16LeAuto(bytes, it) }.orEmpty()
        val devCat = byTag["DEVCATIN"]?.let { readLengthPrefixedUtf16Le(bytes, it) }
            ?.takeIf { it.isNotBlank() }
            ?: inferCategoryFromFileName(sourcePath)
        val adspVers = byTag["ADSPVERS"]?.let { readLengthPrefixedUtf16Le(bytes, it) }.orEmpty()
        val cdcName = byTag["CDCNAME"]?.let { readLengthPrefixedUtf16Le(bytes, it) }.orEmpty()

        return LegacyQcmsnddbMetadata(
            dbType = dbType,
            headerDataLength1 = dataLen1,
            headerDataLength2 = dataLen2,
            modifiedTimestamp = modified,
            swpName = swpName,
            swpVersion = swpVers,
            oemInfo = oemInfo,
            deviceCategory = devCat,
            adspVersion = adspVers,
            codecName = cdcName,
        )
    }

    private fun scanCdotReferences(
        bytes: ByteArray,
        cdot: AcdbChunkSlice,
        dataPool: AcdbChunkSlice,
        refCounts: MutableMap<Int, Int>,
    ) {
        val end = cdot.endOffset
        var pos = cdot.payloadOffset
        while (pos + 4 <= end) {
            val count = bytes.readI32LE(pos)
            if (count <= 0 || count > 4096 || pos + 4L + count.toLong() * 4L > end.toLong()) break
            pos += 4
            for (i in 0 until count) {
                val dpOff = bytes.readI32LE(pos)
                if (dpOff in 0 until dataPool.payloadSize) {
                    refCounts[dpOff] = (refCounts[dpOff] ?: 0) + 1
                }
                pos += 4
            }
        }
    }

    private fun parseTableRecords(
        bytes: ByteArray,
        table: LegacyCalTable,
        lut: AcdbChunkSlice,
        cdft: AcdbChunkSlice,
        cdot: AcdbChunkSlice,
        dataPool: AcdbChunkSlice,
        fileCategory: String,
        platformDictionary: LegacyPlatformDictionary,
        out: MutableList<LegacyParamRecord>,
    ) {
        if (lut.payloadSize <= 4) return
        val entryCount = bytes.readI32LE(lut.payloadOffset)
        if (entryCount <= 0) return
        val remBytes = lut.payloadSize - 4
        if (remBytes % entryCount != 0) return
        val stride = remBytes / entryCount
        if (stride < 12 || stride % 4 != 0) return

        var rowPos = lut.payloadOffset + 4
        for (r in 0 until entryCount) {
            if (rowPos + stride > lut.endOffset) break
            // In every Legacy QCMSNDDB LUT, the last two u32 fields of each row are (cdftOff, cdotOff).
            val cdftOff = bytes.readI32LE(rowPos + stride - 8)
            val lutCdotFileOff = rowPos + stride - 4
            val cdotOff = bytes.readI32LE(lutCdotFileOff)

            var devId = 0
            var secDevId: Int? = null
            var sr: Int? = null
            var appType: Int? = null
            var volIdx: Int? = null

            when (table) {
                LegacyCalTable.ACGI_COPP_GAIN_INDEP,
                LegacyCalTable.AGII_COPP_GAIN_INDEP_IID -> if (stride >= 20) {
                    devId = bytes.readI32LE(rowPos)
                    sr = bytes.readI32LE(rowPos + 4)
                    appType = bytes.readI32LE(rowPos + 8)
                }
                LegacyCalTable.ACGD_COPP_GAIN_DEP,
                LegacyCalTable.AVOL_VOLUME_STEP,
                LegacyCalTable.AVII_COPP_GAIN_DEP_IID -> if (stride >= 20) {
                    devId = bytes.readI32LE(rowPos)
                    appType = bytes.readI32LE(rowPos + 4)
                    volIdx = bytes.readI32LE(rowPos + 8)
                }
                LegacyCalTable.AFEC_COMMON,
                LegacyCalTable.AFEI_COMMON_IID -> if (stride >= 16) {
                    devId = bytes.readI32LE(rowPos)
                    sr = bytes.readI32LE(rowPos + 4)
                }
                LegacyCalTable.AFE_PAIR -> if (stride >= 16) {
                    devId = bytes.readI32LE(rowPos)
                    secDevId = bytes.readI32LE(rowPos + 4)
                }
                LegacyCalTable.ASTM_GLOBAL,
                LegacyCalTable.ASTI_GLOBAL_IID -> if (stride >= 12) {
                    devId = -1
                    appType = bytes.readI32LE(rowPos)
                }
                LegacyCalTable.VST2_GLOBAL,
                LegacyCalTable.VS2I_GLOBAL_IID -> if (stride >= 20) {
                    devId = -2
                    sr = bytes.readI32LE(rowPos + 8)
                }
            }

            rowPos += stride

            val defPos = safeRelOffset(cdft.payloadOffset, cdftOff, 4, cdft.endOffset)
            val dotPos = safeRelOffset(cdot.payloadOffset, cdotOff, 4, cdot.endOffset)
            if (defPos < 0 || dotPos < 0) continue
            val nDef = bytes.readI32LE(defPos)
            val nDot = bytes.readI32LE(dotPos)
            if (nDef <= 0 || nDot <= 0) continue
            val cdftEntryBytes = if (table.hasInstanceId) 12 else 8
            if (defPos + 4L + nDef.toLong() * cdftEntryBytes.toLong() > cdft.endOffset.toLong()) continue
            if (dotPos + 4L + nDot.toLong() * 4L > cdot.endOffset.toLong()) continue

            val devName = when (devId) {
                -1 -> "GLOBAL_ADM_STREAM"
                -2 -> "GLOBAL_VOICE_STREAM"
                else -> platformDictionary.resolveDeviceName(devId, fileCategory)
            }
            val tract = AcdbKeyCatalog.classifyLegacyDevice(devName, fileCategory)
            val appName = appType?.let { platformDictionary.resolveAppTypeName(it) }.orEmpty()

            val pairCount = minOf(nDef, nDot)
            for (idx in 0 until pairCount) {
                val entryPos = defPos + 4 + idx * cdftEntryBytes
                val mid = bytes.readU32LE(entryPos)
                val iid = if (table.hasInstanceId) bytes.readU32LE(entryPos + 4) else 0u
                val pid = bytes.readU32LE(entryPos + if (table.hasInstanceId) 8 else 4)
                val cdotEntryFileOff = dotPos + 4 + idx * 4
                val dpOff = bytes.readI32LE(cdotEntryFileOff)
                val absPool = safeRelOffset(dataPool.payloadOffset, dpOff, 4, dataPool.endOffset)
                if (absPool < 0) continue
                val payloadSize = bytes.readI32LE(absPool)
                if (payloadSize < 0 || absPool + 4L + payloadSize.toLong() > dataPool.endOffset.toLong()) continue

                out += LegacyParamRecord(
                    table = table,
                    deviceId = devId,
                    deviceName = devName,
                    tractCategory = tract,
                    secondaryDeviceId = secDevId,
                    sampleRateHz = sr,
                    appType = appType,
                    appTypeName = appName,
                    volumeStepIndex = volIdx,
                    moduleId = mid,
                    moduleName = AcdbKeyCatalog.resolveLegacyModuleName(mid),
                    paramId = pid,
                    paramName = AcdbKeyCatalog.resolveLegacyParamName(pid),
                    cdotFileOffset = cdotEntryFileOff,
                    dataPoolOffset = dpOff,
                    payloadFileOffset = absPool + 4,
                    payloadSize = payloadSize,
                    lutPointerFileOffset = lutCdotFileOff,
                    cdotBlockRelOffset = cdotOff,
                    slotIndexInBlock = idx,
                    instanceId = iid,
                )
            }
        }
    }

    private fun readAscii(bytes: ByteArray, chunk: AcdbChunkSlice): String =
        String(bytes, chunk.payloadOffset, chunk.payloadSize, Charsets.US_ASCII).trim('\u0000', ' ')

    private fun readUtf16LeAuto(bytes: ByteArray, chunk: AcdbChunkSlice): String {
        if (chunk.payloadSize < 2) return ""
        val len = chunk.payloadSize - (chunk.payloadSize % 2)
        return String(bytes, chunk.payloadOffset, len, Charsets.UTF_16LE).trim('\u0000', ' ')
    }

    private fun readLengthPrefixedUtf16Le(bytes: ByteArray, chunk: AcdbChunkSlice): String {
        if (chunk.payloadSize <= 8) return readUtf16LeAuto(bytes, chunk)
        val byteLen = bytes.readI32LE(chunk.payloadOffset + 4)
        return if (byteLen in 2..(chunk.payloadSize - 8) && byteLen % 2 == 0) {
            String(bytes, chunk.payloadOffset + 8, byteLen, Charsets.UTF_16LE).trim('\u0000', ' ')
        } else {
            readUtf16LeAuto(bytes, chunk)
        }
    }

    private fun inferCategoryFromFileName(sourcePath: String): String {
        val name = sourcePath.substringAfterLast('/').lowercase()
        return when {
            name.contains("speaker") -> "Speaker"
            name.contains("headset") || name.contains("headphone") -> "Headset"
            name.contains("bluetooth") -> "Bluetooth"
            name.contains("handset") -> "Handset"
            name.contains("hdmi") -> "Hdmi"
            name.contains("global") -> "Global"
            name.contains("general") -> "General"
            else -> ""
        }
    }
}
