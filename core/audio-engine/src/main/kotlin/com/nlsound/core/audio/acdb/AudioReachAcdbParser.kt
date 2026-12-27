package com.nlsound.core.audio.acdb

/**
 * Pure-Kotlin binary parser for Qualcomm AudioReach / SPF / PAL `.acdb` databases
 * (`magic = "ACDB\0\0\0\0"`, `CLIVers_1` and newer).
 */
object AudioReachAcdbParser {

    private const val FILE_HEADER_SIZE = 12
    private const val CHUNK_HEADER_SIZE = 8

    fun isAudioReachMagic(bytes: ByteArray): Boolean =
        bytes.size >= FILE_HEADER_SIZE &&
            bytes[0] == 'A'.code.toByte() &&
            bytes[1] == 'C'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'B'.code.toByte()

    fun parse(
        bytes: ByteArray,
        sourcePath: String = "",
        externalDictionary: AcdbExternalDictionary = AcdbExternalDictionary(),
    ): AcdbParseResult {
        if (bytes.isEmpty() || bytes.all { it == 0.toByte() }) {
            return AcdbParseResult.ZeroedEmptyFile(sourcePath)
        }
        if (!isAudioReachMagic(bytes)) {
            return AcdbParseResult.UnsupportedFormat(sourcePath, "Missing AudioReach ACDB magic")
        }

        val declaredLength = bytes.readI32LE(8)
        if (declaredLength < 0 || FILE_HEADER_SIZE.toLong() + declaredLength.toLong() > bytes.size.toLong()) {
            return AcdbParseResult.CorruptedContainer(
                sourcePath,
                "Declared data length $declaredLength exceeds file size ${bytes.size}",
            )
        }

        val containerEnd = if (declaredLength > 0) FILE_HEADER_SIZE + declaredLength else bytes.size
        val chunks = ArrayList<AcdbChunkSlice>(36)
        var offset = FILE_HEADER_SIZE
        while (offset + CHUNK_HEADER_SIZE <= containerEnd) {
            val tagBytes = bytes.copyOfRange(offset, offset + 4)
            if (tagBytes.all { it == 0.toByte() }) break
            if (!tagBytes.all { it in 32..126 }) {
                return AcdbParseResult.CorruptedContainer(
                    sourcePath,
                    "Invalid non-ASCII chunk tag at 0x${offset.toString(16)}",
                )
            }
            val tag = String(tagBytes, Charsets.US_ASCII)
            val sz = bytes.readI32LE(offset + 4)
            val payloadOff = offset + CHUNK_HEADER_SIZE
            if (sz < 0 || payloadOff.toLong() + sz.toLong() > containerEnd.toLong()) {
                return AcdbParseResult.CorruptedContainer(
                    sourcePath,
                    "Chunk '$tag' at 0x${offset.toString(16)} overflows container (size=$sz, containerEnd=$containerEnd)",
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

        val byTag = chunks.associateBy { it.tag }
        val headChunk = byTag["HEAD"]
            ?: return AcdbParseResult.CorruptedContainer(sourcePath, "Missing required HEAD chunk")
        val poolChunk = byTag["POOL"]
            ?: return AcdbParseResult.CorruptedContainer(sourcePath, "Missing required POOL chunk")

        val header = parseHeader(bytes, headChunk)
            ?: return AcdbParseResult.CorruptedContainer(sourcePath, "Malformed HEAD chunk")

        val poolRefCounts = HashMap<Int, Int>(4096)
        fun addPoolRef(poolRelOffset: Int) {
            if (poolRelOffset in 0 until poolChunk.payloadSize) {
                poolRefCounts[poolRelOffset] = (poolRefCounts[poolRelOffset] ?: 0) + 1
            }
        }

        val instanceToModuleId = HashMap<UInt, UInt>(2048)
        val subgraphs = LinkedHashMap<UInt, AudioReachSubgraphInfo>()
        byTag["SGIT"]?.let { sgit ->
            parseSgit(bytes, sgit, subgraphs, instanceToModuleId)
        }
        byTag["TMDE"]?.let { tmde ->
            parseTmdeSupplement(bytes, tmde, instanceToModuleId)
        }

        val galsAliases = HashMap<List<AcdbKeyVal>, String>()
        byTag["GALS"]?.let { gals ->
            parseGals(bytes, gals, poolChunk, galsAliases, ::addPoolRef)
        }

        val graphs = ArrayList<AudioReachGraphDef>()
        val gkvt = byTag["GKVT"]
        val gkvl = byTag["GKVL"]
        if (gkvt != null && gkvl != null) {
            parseGraphs(bytes, gkvt, gkvl, poolChunk, galsAliases, externalDictionary, graphs, ::addPoolRef)
        }

        val tagKeyDefinitions = LinkedHashMap<UInt, List<UInt>>()
        byTag["MTKL"]?.let { mtkl ->
            parseMtkl(bytes, mtkl, poolChunk, tagKeyDefinitions, ::addPoolRef)
        }

        val parameters = ArrayList<AudioReachParamRecord>(4096)

        val cslu = byTag["CSLU"]
        val cakt = byTag["CAKT"]
        val cdlu = byTag["CDLU"]
        val cdde = byTag["CDDE"]
        val cddo = byTag["CDDO"]
        if (cslu != null && cakt != null && cdlu != null && cdde != null && cddo != null) {
            parseSubgraphCalDomain(
                bytes = bytes,
                cslu = cslu,
                cakt = cakt,
                cdlu = cdlu,
                cdde = cdde,
                cddo = cddo,
                pool = poolChunk,
                instanceToModuleId = instanceToModuleId,
                out = parameters,
                onPoolRef = ::addPoolRef,
            )
        }

        val sclu = byTag["SCLU"]
        val scde = byTag["SCDE"]
        val scdo = byTag["SCDO"]
        if (sclu != null && scde != null && scdo != null) {
            parseSubgraphConnDomain(
                bytes = bytes,
                sclu = sclu,
                scde = scde,
                scdo = scdo,
                pool = poolChunk,
                instanceToModuleId = instanceToModuleId,
                out = parameters,
                onPoolRef = ::addPoolRef,
            )
        }

        val mtkt = byTag["MTKT"]
        val mtlu = byTag["MTLU"]
        val mtde = byTag["MTDE"]
        val mtdo = byTag["MTDO"]
        if (mtkt != null && mtlu != null && mtde != null && mtdo != null) {
            parseModuleTagDomain(
                bytes = bytes,
                mtkt = mtkt,
                mtlu = mtlu,
                mtde = mtde,
                mtdo = mtdo,
                pool = poolChunk,
                tagKeyDefinitions = tagKeyDefinitions,
                instanceToModuleId = instanceToModuleId,
                out = parameters,
                onPoolRef = ::addPoolRef,
            )
        }

        val vccd = byTag["VCCD"]
        val vcde = byTag["VCDE"]
        if (vccd != null && vcde != null) {
            parseVoiceVcpmDomain(
                bytes = bytes,
                vccd = vccd,
                vckt = byTag["VCKT"],
                vclu = byTag["VCLU"],
                vcde = vcde,
                pool = poolChunk,
                instanceToModuleId = instanceToModuleId,
                out = parameters,
                onPoolRef = ::addPoolRef,
            )
        }

        return AcdbParseResult.Success(
            ParsedAcdbContainer.AudioReach(
                AudioReachDatabase(
                    sourcePath = sourcePath,
                    rawBytes = bytes,
                    declaredDataLength = declaredLength,
                    header = header,
                    chunks = chunks,
                    graphs = graphs,
                    subgraphs = subgraphs,
                    instanceToModuleId = instanceToModuleId,
                    tagKeyDefinitions = tagKeyDefinitions,
                    parameters = parameters,
                    poolChunkPayloadOffset = poolChunk.payloadOffset,
                    poolChunkPayloadSize = poolChunk.payloadSize,
                    poolRefCounts = poolRefCounts,
                ),
            ),
        )
    }

    private fun parseHeader(bytes: ByteArray, head: AcdbChunkSlice): AudioReachHeader? {
        if (head.payloadSize < 32) return null
        val p = head.payloadOffset
        val fMaj = bytes.readU32LE(p)
        val fMin = bytes.readU32LE(p + 4)
        val sMaj = bytes.readU32LE(p + 8)
        val sMin = bytes.readU32LE(p + 12)
        val r0 = bytes.readU32LE(p + 16)
        val r1 = bytes.readU32LE(p + 20)
        val ts = bytes.readU32LE(p + 24)
        val strLen = bytes.readI32LE(p + 28).coerceAtLeast(0)
        val avail = (head.payloadSize - 32).coerceAtLeast(0)
        val readLen = minOf(strLen, avail)
        val cliVer = if (readLen > 0) {
            String(bytes, p + 32, readLen, Charsets.US_ASCII).trimEnd('\u0000')
        } else {
            ""
        }
        return AudioReachHeader(
            fileMajor = fMaj,
            fileMinor = fMin,
            swMajor = sMaj,
            swMinor = sMin,
            reserved0 = r0,
            reserved1 = r1,
            timestampUnixSec = ts,
            cliVersion = cliVer,
            rawHeaderChunkSize = head.payloadSize,
        )
    }

    private fun parseSgit(
        bytes: ByteArray,
        sgit: AcdbChunkSlice,
        subgraphsOut: MutableMap<UInt, AudioReachSubgraphInfo>,
        iidToMidOut: MutableMap<UInt, UInt>,
    ) {
        if (sgit.payloadSize < 4) return
        val end = sgit.endOffset
        val nsg = bytes.readI32LE(sgit.payloadOffset)
        var pos = sgit.payloadOffset + 4
        var parsed = 0
        while (parsed < nsg && pos + 12 <= end) {
            val sgId = bytes.readU32LE(pos)
            val procDomain = bytes.readU32LE(pos + 4)
            val blkSize = bytes.readI32LE(pos + 8)
            if (blkSize < 8 || pos + 12L + blkSize.toLong() > end.toLong()) break
            val blkStart = pos + 12
            val propType = bytes.readU32LE(blkStart)
            val numMods = bytes.readI32LE(blkStart + 4)
            val mods = ArrayList<AudioReachModuleInstance>(numMods.coerceIn(0, 512))
            var mPos = blkStart + 8
            val blkEnd = blkStart + blkSize
            var mIdx = 0
            while (mIdx < numMods && mPos + 8 <= blkEnd) {
                val mid = bytes.readU32LE(mPos)
                val iid = bytes.readU32LE(mPos + 4)
                iidToMidOut[iid] = mid
                mods += AudioReachModuleInstance(
                    moduleId = mid,
                    instanceId = iid,
                    moduleName = AcdbKeyCatalog.resolveSpfModuleName(mid),
                    isVendorCustom = AcdbKeyCatalog.isVendorCustomModule(mid),
                )
                mPos += 8
                mIdx++
            }
            subgraphsOut[sgId] = AudioReachSubgraphInfo(
                subgraphId = sgId,
                procDomain = procDomain,
                propertyType = propType,
                modules = mods,
            )
            pos = blkEnd
            parsed++
        }
    }

    private fun parseTmdeSupplement(
        bytes: ByteArray,
        tmde: AcdbChunkSlice,
        iidToMidOut: MutableMap<UInt, UInt>,
    ) {
        val end = tmde.endOffset
        var pos = tmde.payloadOffset
        while (pos + 4 <= end) {
            val n = bytes.readI32LE(pos)
            if (n <= 0 || n > 1024 || pos + 4L + n.toLong() * 8L > end.toLong()) break
            pos += 4
            for (i in 0 until n) {
                val mid = bytes.readU32LE(pos)
                val iid = bytes.readU32LE(pos + 4)
                if ((mid shr 24) != 0u) iidToMidOut.putIfAbsent(iid, mid)
                pos += 8
            }
        }
    }

    private fun parseGals(
        bytes: ByteArray,
        gals: AcdbChunkSlice,
        pool: AcdbChunkSlice,
        out: MutableMap<List<AcdbKeyVal>, String>,
        onPoolRef: (Int) -> Unit,
    ) {
        if (gals.payloadSize < 4) return
        val end = gals.endOffset
        val numTables = bytes.readI32LE(gals.payloadOffset)
        var pos = gals.payloadOffset + 4
        var t = 0
        while (t < numTables && pos + 8 <= end) {
            val nk = bytes.readI32LE(pos)
            val ne = bytes.readI32LE(pos + 4)
            pos += 8
            if (nk < 0 || nk > 64 || ne < 0) break
            val entryStride = nk * 8 + 4
            if (pos.toLong() + ne.toLong() * entryStride.toLong() > end.toLong()) break
            for (e in 0 until ne) {
                val gkv = ArrayList<AcdbKeyVal>(nk)
                for (k in 0 until nk) {
                    val kId = bytes.readU32LE(pos)
                    val vId = bytes.readU32LE(pos + 4)
                    gkv += AcdbKeyVal(kId, vId)
                    pos += 8
                }
                val poolOff = bytes.readI32LE(pos)
                pos += 4
                onPoolRef(poolOff)
                val str = readPoolLengthPrefixedString(bytes, pool, poolOff)
                if (str != null) {
                    out[gkv] = str
                }
            }
            t++
        }
    }

    private fun parseGraphs(
        bytes: ByteArray,
        gkvt: AcdbChunkSlice,
        gkvl: AcdbChunkSlice,
        pool: AcdbChunkSlice,
        galsAliases: Map<List<AcdbKeyVal>, String>,
        externalDictionary: AcdbExternalDictionary,
        out: MutableList<AudioReachGraphDef>,
        onPoolRef: (Int) -> Unit,
    ) {
        if (gkvt.payloadSize < 4) return
        val ktEnd = gkvt.endOffset
        val numTables = bytes.readI32LE(gkvt.payloadOffset)
        var pos = gkvt.payloadOffset + 4
        var t = 0
        while (t < numTables && pos + 8 <= ktEnd) {
            val nk = bytes.readI32LE(pos)
            val ne = bytes.readI32LE(pos + 4)
            pos += 8
            if (nk < 0 || nk > 64 || ne < 0) break
            val ktStride = nk * 4 + 4
            if (pos.toLong() + ne.toLong() * ktStride.toLong() > ktEnd.toLong()) break
            for (e in 0 until ne) {
                val keys = List(nk) { idx -> bytes.readU32LE(pos + idx * 4) }
                val lutOff = bytes.readI32LE(pos + nk * 4)
                pos += ktStride

                val lutPos = safeRelOffset(gkvl.payloadOffset, lutOff, 8, gkvl.endOffset)
                if (lutPos < 0) continue
                val lk = bytes.readI32LE(lutPos)
                val ln = bytes.readI32LE(lutPos + 4)
                if (lk != nk || ln < 0) continue
                val rowStride = lk * 4 + 8
                var rPos = lutPos + 8
                if (rPos.toLong() + ln.toLong() * rowStride.toLong() > gkvl.endOffset.toLong()) continue

                for (r in 0 until ln) {
                    val gkv = List(nk) { idx -> AcdbKeyVal(keys[idx], bytes.readU32LE(rPos + idx * 4)) }
                    val sgPoolOff = bytes.readI32LE(rPos + nk * 4)
                    val dataPoolOff = bytes.readI32LE(rPos + nk * 4 + 4)
                    rPos += rowStride

                    onPoolRef(sgPoolOff)
                    onPoolRef(dataPoolOff)

                    val (sgList, edges) = readGraphSubgraphsFromPool(bytes, pool, sgPoolOff)
                    val rawGals = galsAliases[gkv]
                    val display = if (rawGals != null) {
                        AcdbKeyCatalog.cleanGalsDisplayAlias(rawGals)
                    } else {
                        AcdbKeyCatalog.synthesizeGraphAlias(gkv, externalDictionary)
                    }
                    out += AudioReachGraphDef(
                        gkv = gkv,
                        rawAlias = rawGals ?: display,
                        displayAlias = display,
                        aliasFromGalsChunk = rawGals != null,
                        tractCategory = AcdbKeyCatalog.classifyAudioReachGraph(gkv, display),
                        subgraphIds = sgList,
                        connections = edges,
                        sgListPoolOffset = sgPoolOff,
                        dataPoolOffset = dataPoolOff,
                    )
                }
            }
            t++
        }
    }

    private fun readGraphSubgraphsFromPool(
        bytes: ByteArray,
        pool: AcdbChunkSlice,
        poolOff: Int,
    ): Pair<List<UInt>, Map<UInt, List<UInt>>> {
        val abs = safeRelOffset(pool.payloadOffset, poolOff, 8, pool.endOffset)
        if (abs < 0) return emptyList<UInt>() to emptyMap()
        val blobSize = bytes.readI32LE(abs)
        val blobEnd = (abs + 4L + blobSize.toLong()).coerceAtMost(pool.endOffset.toLong()).toInt()
        if (abs + 8 > blobEnd) return emptyList<UInt>() to emptyMap()
        val nsg = bytes.readI32LE(abs + 4)
        var p = abs + 8
        val sgs = ArrayList<UInt>(nsg.coerceIn(0, 256))
        val edges = LinkedHashMap<UInt, List<UInt>>()
        var i = 0
        while (i < nsg && p + 8 <= blobEnd) {
            val sg = bytes.readU32LE(p)
            val nDst = bytes.readI32LE(p + 4)
            p += 8
            if (nDst < 0 || p.toLong() + nDst.toLong() * 4L > blobEnd.toLong()) break
            val dsts = List(nDst) { dIdx -> bytes.readU32LE(p + dIdx * 4) }
            p += nDst * 4
            sgs += sg
            if (dsts.isNotEmpty()) edges[sg] = dsts
            i++
        }
        return sgs to edges
    }

    private fun parseMtkl(
        bytes: ByteArray,
        mtkl: AcdbChunkSlice,
        pool: AcdbChunkSlice,
        out: MutableMap<UInt, List<UInt>>,
        onPoolRef: (Int) -> Unit,
    ) {
        if (mtkl.payloadSize < 4) return
        val n = bytes.readI32LE(mtkl.payloadOffset)
        var pos = mtkl.payloadOffset + 4
        var i = 0
        while (i < n && pos + 8 <= mtkl.endOffset) {
            val tagId = bytes.readU32LE(pos)
            val poolOff = bytes.readI32LE(pos + 4)
            pos += 8
            i++
            onPoolRef(poolOff)
            val abs = safeRelOffset(pool.payloadOffset, poolOff, 8, pool.endOffset)
            if (abs < 0) continue
            val blobSize = bytes.readI32LE(abs)
            val numKeys = bytes.readI32LE(abs + 4)
            if (blobSize >= 4 + numKeys * 4 && numKeys in 0..64 && abs.toLong() + 8L + numKeys.toLong() * 4L <= pool.endOffset.toLong()) {
                out[tagId] = List(numKeys) { k -> bytes.readU32LE(abs + 8 + k * 4) }
            }
        }
    }

    private fun parseSubgraphCalDomain(
        bytes: ByteArray,
        cslu: AcdbChunkSlice,
        cakt: AcdbChunkSlice,
        cdlu: AcdbChunkSlice,
        cdde: AcdbChunkSlice,
        cddo: AcdbChunkSlice,
        pool: AcdbChunkSlice,
        instanceToModuleId: Map<UInt, UInt>,
        out: MutableList<AudioReachParamRecord>,
        onPoolRef: (Int) -> Unit,
    ) {
        if (cslu.payloadSize < 4) return
        val nsg = bytes.readI32LE(cslu.payloadOffset)
        var p = cslu.payloadOffset + 4
        var s = 0
        while (s < nsg && p + 8 <= cslu.endOffset) {
            val sgId = bytes.readU32LE(p)
            val nent = bytes.readI32LE(p + 4)
            p += 8
            if (nent < 0 || p.toLong() + nent.toLong() * 8L > cslu.endOffset.toLong()) break
            for (e in 0 until nent) {
                val okt = bytes.readI32LE(p)
                val olut = bytes.readI32LE(p + 4)
                p += 8

                val ktPos = safeRelOffset(cakt.payloadOffset, okt, 4, cakt.endOffset)
                if (ktPos < 0) continue
                val nk = bytes.readI32LE(ktPos)
                if (nk < 0 || nk > 64 || ktPos.toLong() + 4L + nk.toLong() * 4L > cakt.endOffset.toLong()) continue
                val keyIds = List(nk) { idx -> bytes.readU32LE(ktPos + 4 + idx * 4) }

                val lutPos = safeRelOffset(cdlu.payloadOffset, olut, 8, cdlu.endOffset)
                if (lutPos < 0) continue
                val lk = bytes.readI32LE(lutPos)
                val ln = bytes.readI32LE(lutPos + 4)
                if (lk != nk || ln < 0) continue
                val rowStride = lk * 4 + 12
                var rPos = lutPos + 8
                if (rPos.toLong() + ln.toLong() * rowStride.toLong() > cdlu.endOffset.toLong()) continue

                for (r in 0 until ln) {
                    val ckv = List(nk) { idx -> AcdbKeyVal(keyIds[idx], bytes.readU32LE(rPos + idx * 4)) }
                    val odef = bytes.readI32LE(rPos + nk * 4)
                    val lutOdotFileOff = rPos + nk * 4 + 4
                    val odot = bytes.readI32LE(lutOdotFileOff)
                    val odot2 = bytes.readI32LE(rPos + nk * 4 + 8)
                    rPos += rowStride

                    onPoolRef(odot2)
                    collectDefDotPairs(
                        bytes = bytes,
                        defChunk = cdde,
                        odef = odef,
                        dotChunk = cddo,
                        odot = odot,
                        lutPointerFileOff = lutOdotFileOff,
                        pool = pool,
                        domain = AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
                        subgraphId = sgId,
                        secondaryId = 0u,
                        keyVector = ckv,
                        hwAccelPoolOff = odot2,
                        instanceToModuleId = instanceToModuleId,
                        out = out,
                        onPoolRef = onPoolRef,
                    )
                }
            }
            s++
        }
    }

    private fun parseSubgraphConnDomain(
        bytes: ByteArray,
        sclu: AcdbChunkSlice,
        scde: AcdbChunkSlice,
        scdo: AcdbChunkSlice,
        pool: AcdbChunkSlice,
        instanceToModuleId: Map<UInt, UInt>,
        out: MutableList<AudioReachParamRecord>,
        onPoolRef: (Int) -> Unit,
    ) {
        if (sclu.payloadSize < 4) return
        val n = bytes.readI32LE(sclu.payloadOffset)
        var p = sclu.payloadOffset + 4
        var i = 0
        while (i < n && p + 16 <= sclu.endOffset) {
            val srcSg = bytes.readU32LE(p)
            val dstSg = bytes.readU32LE(p + 4)
            val odef = bytes.readI32LE(p + 8)
            val lutOdotFileOff = p + 12
            val odot = bytes.readI32LE(lutOdotFileOff)
            p += 16
            i++
            collectDefDotPairs(
                bytes = bytes,
                defChunk = scde,
                odef = odef,
                dotChunk = scdo,
                odot = odot,
                lutPointerFileOff = lutOdotFileOff,
                pool = pool,
                domain = AudioReachCalDomain.SUBGRAPH_CONNECTION,
                subgraphId = srcSg,
                secondaryId = dstSg,
                keyVector = emptyList(),
                hwAccelPoolOff = null,
                instanceToModuleId = instanceToModuleId,
                out = out,
                onPoolRef = onPoolRef,
            )
        }
    }

    private fun parseModuleTagDomain(
        bytes: ByteArray,
        mtkt: AcdbChunkSlice,
        mtlu: AcdbChunkSlice,
        mtde: AcdbChunkSlice,
        mtdo: AcdbChunkSlice,
        pool: AcdbChunkSlice,
        tagKeyDefinitions: Map<UInt, List<UInt>>,
        instanceToModuleId: Map<UInt, UInt>,
        out: MutableList<AudioReachParamRecord>,
        onPoolRef: (Int) -> Unit,
    ) {
        if (mtkt.payloadSize < 4) return
        val n = bytes.readI32LE(mtkt.payloadOffset)
        var p = mtkt.payloadOffset + 4
        var i = 0
        while (i < n && p + 12 <= mtkt.endOffset) {
            val sgId = bytes.readU32LE(p)
            val tagId = bytes.readU32LE(p + 4)
            val olut = bytes.readI32LE(p + 8)
            p += 12
            i++

            val lutPos = safeRelOffset(mtlu.payloadOffset, olut, 8, mtlu.endOffset)
            if (lutPos < 0) continue
            val lk = bytes.readI32LE(lutPos)
            val ln = bytes.readI32LE(lutPos + 4)
            if (lk < 0 || lk > 64 || ln < 0) continue
            val rowStride = lk * 4 + 8
            var rPos = lutPos + 8
            if (rPos.toLong() + ln.toLong() * rowStride.toLong() > mtlu.endOffset.toLong()) continue
            val keyIds = tagKeyDefinitions[tagId]

            for (r in 0 until ln) {
                val tkv = List(lk) { idx ->
                    val kId = keyIds?.getOrNull(idx) ?: tagId
                    AcdbKeyVal(kId, bytes.readU32LE(rPos + idx * 4))
                }
                val odef = bytes.readI32LE(rPos + lk * 4)
                val lutOdotFileOff = rPos + lk * 4 + 4
                val odot = bytes.readI32LE(lutOdotFileOff)
                rPos += rowStride

                collectDefDotPairs(
                    bytes = bytes,
                    defChunk = mtde,
                    odef = odef,
                    dotChunk = mtdo,
                    odot = odot,
                    lutPointerFileOff = lutOdotFileOff,
                    pool = pool,
                    domain = AudioReachCalDomain.MODULE_TAG_TKV,
                    subgraphId = sgId,
                    secondaryId = tagId,
                    keyVector = tkv,
                    hwAccelPoolOff = null,
                    instanceToModuleId = instanceToModuleId,
                    out = out,
                    onPoolRef = onPoolRef,
                )
            }
        }
    }

    private fun parseVoiceVcpmDomain(
        bytes: ByteArray,
        vccd: AcdbChunkSlice,
        vckt: AcdbChunkSlice?,
        vclu: AcdbChunkSlice?,
        vcde: AcdbChunkSlice,
        pool: AcdbChunkSlice,
        instanceToModuleId: Map<UInt, UInt>,
        out: MutableList<AudioReachParamRecord>,
        onPoolRef: (Int) -> Unit,
    ) {
        if (vccd.payloadSize < 12) return
        val end = vccd.endOffset
        val nsg = bytes.readI32LE(vccd.payloadOffset + 8)
        var sgPos = vccd.payloadOffset + 12
        var s = 0
        while (s < nsg && sgPos + 24 <= end) {
            val sgId = bytes.readU32LE(sgPos)
            val tableSize = bytes.readI32LE(sgPos + 4)
            if (tableSize < 16 || sgPos + 8L + tableSize.toLong() > end.toLong()) break
            val sgEnd = sgPos + 8 + tableSize
            val numCkvTables = bytes.readI32LE(sgPos + 20)
            var ctPos = sgPos + 24
            var ct = 0
            while (ct < numCkvTables && ctPos + 16 <= sgEnd) {
                val ckvTableSize = bytes.readI32LE(ctPos)
                val vcktOff = bytes.readI32LE(ctPos + 4)
                if (ckvTableSize < 12 || ctPos + 4L + ckvTableSize.toLong() > sgEnd.toLong()) break
                val ctEnd = ctPos + 4 + ckvTableSize
                val calDataSize = bytes.readI32LE(ctPos + 8)
                val numCalObjs = bytes.readI32LE(ctPos + 12)
                val keyIds = readVcktKeys(bytes, vckt, vcktOff)

                var objPos = ctPos + 16
                val objsEnd = (ctPos + 12L + calDataSize.toLong()).coerceAtMost(ctEnd.toLong()).toInt()
                var oIdx = 0
                while (oIdx < numCalObjs && objPos + 12 <= objsEnd) {
                    val vcluOff = bytes.readI32LE(objPos)
                    val vcdeOff = bytes.readI32LE(objPos + 4)
                    val numOffs = bytes.readI32LE(objPos + 8)
                    if (numOffs < 0 || objPos + 12L + numOffs.toLong() * 4L > objsEnd.toLong()) break

                    val ckv = readVcluFirstRow(bytes, vclu, vcluOff, keyIds)
                    val defPos = safeRelOffset(vcde.payloadOffset, vcdeOff, 4, vcde.endOffset)
                    val defCount = if (defPos >= 0) {
                        bytes.readI32LE(defPos)
                    } else {
                        0
                    }
                    val pairLimit = minOf(numOffs, defCount)
                    val pairsBase = defPos + 4

                    for (k in 0 until numOffs) {
                        val dotPos = objPos + 12 + k * 4
                        val poolOff = bytes.readI32LE(dotPos)
                        onPoolRef(poolOff)
                        if (k < pairLimit && pairsBase.toLong() + (k + 1).toLong() * 8L <= vcde.endOffset.toLong()) {
                            val iid = bytes.readU32LE(pairsBase + k * 8)
                            val pid = bytes.readU32LE(pairsBase + k * 8 + 4)
                            val absPool = safeRelOffset(pool.payloadOffset, poolOff, 4, pool.endOffset)
                            if (absPool >= 0) {
                                val pSize = bytes.readI32LE(absPool)
                                if (pSize >= 0 && absPool + 4L + pSize.toLong() <= pool.endOffset.toLong()) {
                                    out += AudioReachParamRecord(
                                        domain = AudioReachCalDomain.VOICE_VCPM,
                                        subgraphId = sgId,
                                        secondaryId = vcktOff.toUInt(),
                                        keyVector = ckv,
                                        instanceId = iid,
                                        moduleId = instanceToModuleId[iid] ?: 0u,
                                        paramId = pid,
                                        dotFileOffset = dotPos,
                                        poolOffset = poolOff,
                                        payloadFileOffset = absPool + 4,
                                        payloadSize = pSize,
                                        lutPointerFileOffset = -1,
                                        dotChunkTag = "VCCD",
                                        dotBlockRelOffset = -1,
                                        slotIndexInBlock = k,
                                    )
                                }
                            }
                        }
                    }

                    objPos = (objPos + 12 + numOffs * 4).coerceAtMost(objsEnd)
                    oIdx++
                }
                ctPos = ctEnd
                ct++
            }
            sgPos = sgEnd
            s++
        }
    }

    private fun readVcktKeys(bytes: ByteArray, vckt: AcdbChunkSlice?, off: Int): List<UInt> {
        if (vckt == null) return emptyList()
        val pos = safeRelOffset(vckt.payloadOffset, off, 4, vckt.endOffset)
        if (pos < 0) return emptyList()
        val nk = bytes.readI32LE(pos)
        if (nk <= 0 || nk > 32 || pos.toLong() + 4L + nk.toLong() * 4L > vckt.endOffset.toLong()) return emptyList()
        return List(nk) { i -> bytes.readU32LE(pos + 4 + i * 4) }
    }

    private fun readVcluFirstRow(
        bytes: ByteArray,
        vclu: AcdbChunkSlice?,
        off: Int,
        keyIds: List<UInt>,
    ): List<AcdbKeyVal> {
        if (vclu == null || keyIds.isEmpty()) return emptyList()
        val nk = keyIds.size
        val pos = safeRelOffset(vclu.payloadOffset, off, 8 + nk * 4, vclu.endOffset)
        if (pos < 0) return emptyList()
        val lk = bytes.readI32LE(pos)
        val ln = bytes.readI32LE(pos + 4)
        if (lk != nk || ln <= 0) return emptyList()
        return List(nk) { idx -> AcdbKeyVal(keyIds[idx], bytes.readU32LE(pos + 8 + idx * 4)) }
    }

    private fun collectDefDotPairs(
        bytes: ByteArray,
        defChunk: AcdbChunkSlice,
        odef: Int,
        dotChunk: AcdbChunkSlice,
        odot: Int,
        lutPointerFileOff: Int,
        pool: AcdbChunkSlice,
        domain: AudioReachCalDomain,
        subgraphId: UInt,
        secondaryId: UInt,
        keyVector: List<AcdbKeyVal>,
        hwAccelPoolOff: Int?,
        instanceToModuleId: Map<UInt, UInt>,
        out: MutableList<AudioReachParamRecord>,
        onPoolRef: (Int) -> Unit,
    ) {
        val defPos = safeRelOffset(defChunk.payloadOffset, odef, 4, defChunk.endOffset)
        val dotPos = safeRelOffset(dotChunk.payloadOffset, odot, 4, dotChunk.endOffset)
        if (defPos < 0 || dotPos < 0) return
        val nDef = bytes.readI32LE(defPos)
        val nDot = bytes.readI32LE(dotPos)
        if (nDef <= 0 || nDot <= 0) return
        if (defPos + 4L + nDef.toLong() * 8L > defChunk.endOffset.toLong()) return
        if (dotPos + 4L + nDot.toLong() * 4L > dotChunk.endOffset.toLong()) return

        for (dIdx in 0 until nDot) {
            onPoolRef(bytes.readI32LE(dotPos + 4 + dIdx * 4))
        }

        val count = minOf(nDef, nDot)
        for (idx in 0 until count) {
            val iid = bytes.readU32LE(defPos + 4 + idx * 8)
            val pid = bytes.readU32LE(defPos + 4 + idx * 8 + 4)
            val dotEntryFileOff = dotPos + 4 + idx * 4
            val poolOff = bytes.readI32LE(dotEntryFileOff)
            val absPool = safeRelOffset(pool.payloadOffset, poolOff, 4, pool.endOffset)
            if (absPool < 0) continue
            val payloadSize = bytes.readI32LE(absPool)
            if (payloadSize < 0 || absPool + 4L + payloadSize.toLong() > pool.endOffset.toLong()) continue

            out += AudioReachParamRecord(
                domain = domain,
                subgraphId = subgraphId,
                secondaryId = secondaryId,
                keyVector = keyVector,
                instanceId = iid,
                moduleId = instanceToModuleId[iid] ?: 0u,
                paramId = pid,
                dotFileOffset = dotEntryFileOff,
                poolOffset = poolOff,
                payloadFileOffset = absPool + 4,
                payloadSize = payloadSize,
                hwAccelPoolOffset = hwAccelPoolOff,
                lutPointerFileOffset = lutPointerFileOff,
                dotChunkTag = dotChunk.tag,
                dotBlockRelOffset = odot,
                slotIndexInBlock = idx,
            )
        }
    }

    private fun readPoolLengthPrefixedString(bytes: ByteArray, pool: AcdbChunkSlice, poolOff: Int): String? {
        val abs = safeRelOffset(pool.payloadOffset, poolOff, 4, pool.endOffset)
        if (abs < 0) return null
        val len = bytes.readI32LE(abs)
        if (len <= 0 || len > 1024 || abs.toLong() + 4L + len.toLong() > pool.endOffset.toLong()) return null
        return String(bytes, abs + 4, len, Charsets.UTF_8).trimEnd('\u0000')
    }
}

internal fun safeRelOffset(base: Int, rel: Int, needBytes: Int, limit: Int): Int {
    if (rel < 0 || needBytes < 0) return -1
    val abs = base.toLong() + rel.toLong()
    if (abs < 0L || abs + needBytes.toLong() > limit.toLong()) return -1
    return abs.toInt()
}

internal fun ByteArray.readI32LE(offset: Int): Int =
    (this[offset].toInt() and 0xFF) or
        ((this[offset + 1].toInt() and 0xFF) shl 8) or
        ((this[offset + 2].toInt() and 0xFF) shl 16) or
        ((this[offset + 3].toInt() and 0xFF) shl 24)

internal fun ByteArray.readU32LE(offset: Int): UInt = readI32LE(offset).toUInt()
