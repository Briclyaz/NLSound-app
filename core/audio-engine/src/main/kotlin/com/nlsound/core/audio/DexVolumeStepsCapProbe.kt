package com.nlsound.core.audio

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Pure Kotlin DEX bytecode probe that inspects `ro.config.media_vol_steps` usage in Android
 * framework JARs and companion `.vdex` files discovered from `SYSTEMSERVERCLASSPATH` to detect
 * any hard-coded upper bound enforced by the ROM on `SystemProperties.getInt("ro.config.media_vol_steps", -1)`.
 */
object DexVolumeStepsCapProbe {

    data class JarProbeResult(
        val cap: Int?,
        val hadDexEntries: Boolean,
    )

    private val TARGET_PROP = "ro.config.media_vol_steps".toByteArray(Charsets.US_ASCII)
    private val SYS_PROPS_TYPE = "Landroid/os/SystemProperties;".toByteArray(Charsets.US_ASCII)
    private val GET_INT_NAME = "getInt".toByteArray(Charsets.US_ASCII)

    private const val MIN_VALID_CAP = 20

    /**
     * Sanity ceiling for DEX-detected `ro.config.media_vol_steps` caps. This only filters
     * obviously bogus bytecode constants; it is NOT a device capability bound. Must stay in
     * sync with [TweakConfig.VOLUME_STEPS_MAX] so legitimate extended-scale ROMs (e.g. 160)
     * are not silently rejected.
     */
    private const val MAX_VALID_CAP = TweakConfig.VOLUME_STEPS_MAX

    /**
     * Parses `SYSTEMSERVERCLASSPATH` into candidate `.jar`/`.apk` paths without any vendor names.
     * Excludes unrelated AOSP mainline APEX JARs while keeping `/apex/com.android.media*`,
     * vendor APEX modules, and all partition framework JARs (`/system`, `/system_ext`, `/product`, etc.).
     */
    fun parseSystemServerClasspath(classpath: String?): List<String> {
        if (classpath.isNullOrBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        for (raw in classpath.split(':')) {
            val entry = raw.trim()
            if (!entry.startsWith("/")) continue
            val low = entry.lowercase()
            if (!low.endsWith(".jar") && !low.endsWith(".apk")) continue
            if (low.startsWith("/apex/com.android.") && !low.startsWith("/apex/com.android.media")) {
                continue
            }
            out += entry
        }
        return out.toList()
    }

    /**
     * Returns candidate companion `.vdex` paths for a dexpreopt-stripped framework JAR.
     */
    fun companionVdexPathsForJar(jarPath: String): List<String> {
        if (!jarPath.startsWith("/")) return emptyList()
        val abis = listOf("arm64", "arm", "x86_64", "x86")
        val lastSlash = jarPath.lastIndexOf('/')
        if (lastSlash <= 0 || lastSlash >= jarPath.lastIndex) return emptyList()
        val dir = jarPath.substring(0, lastSlash)
        val fileName = jarPath.substring(lastSlash + 1)
        val stem = fileName.substringBeforeLast('.', fileName)
        val out = LinkedHashSet<String>()
        for (abi in abis) {
            out += "$dir/oat/$abi/$stem.vdex"
        }
        if (jarPath.startsWith("/apex/")) {
            val encoded = jarPath.removePrefix("/").replace('/', '@')
            for (abi in abis) {
                out += "/system/framework/oat/$abi/$encoded@classes.vdex"
            }
        }
        return out.toList()
    }

    /**
     * Scans all `.dex` entries inside a JAR/APK byte array and reports whether any `.dex`
     * entries were present alongside the smallest valid upper bound found.
     */
    fun probeJarBytes(jarBytes: ByteArray): JarProbeResult {
        var bestCap: Int? = null
        var hadDex = false
        ZipInputStream(ByteArrayInputStream(jarBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory && entry.name.endsWith(".dex", ignoreCase = true)) {
                    hadDex = true
                    val dexBytes = zis.readBytes()
                    val cap = detectMaxStepsCap(dexBytes)
                    if (cap != null && (bestCap == null || cap < bestCap)) {
                        bestCap = cap
                    }
                }
                zis.closeEntry()
            }
        }
        return JarProbeResult(cap = bestCap, hadDexEntries = hadDex)
    }

    /**
     * Scans all `.dex` entries inside a JAR/APK byte array and returns the smallest valid
     * upper bound found for `ro.config.media_vol_steps`, or `null` if no upper cap is enforced.
     */
    fun detectMaxStepsCapFromJarBytes(jarBytes: ByteArray): Int? = probeJarBytes(jarBytes).cap

    /**
     * Scans embedded DEX sections inside a `.vdex` container byte array.
     */
    fun detectMaxStepsCapFromVdexBytes(vdexBytes: ByteArray): Int? {
        if (vdexBytes.size < 112 || indexOfBytes(vdexBytes, TARGET_PROP) < 0) return null
        var bestCap: Int? = null
        var pos = 0
        while (pos + 112 <= vdexBytes.size) {
            val idx = indexOfDexMagic(vdexBytes, pos)
            if (idx < 0 || idx + 112 > vdexBytes.size) break
            val v1 = vdexBytes[idx + 5].toInt() and 0xFF
            val v2 = vdexBytes[idx + 6].toInt() and 0xFF
            val nul = vdexBytes[idx + 7].toInt() and 0xFF
            if (v1 in 0x30..0x39 && v2 in 0x30..0x39 && nul == 0) {
                val fileSize = readU32(vdexBytes, idx + 32).toLong() and 0xFFFFFFFFL
                if (fileSize in 112L..(vdexBytes.size - idx).toLong()) {
                    val slice = vdexBytes.copyOfRange(idx, idx + fileSize.toInt())
                    val cap = detectMaxStepsCap(slice)
                    if (cap != null && (bestCap == null || cap < bestCap)) {
                        bestCap = cap
                    }
                    pos = idx + fileSize.toInt()
                    continue
                }
            }
            pos = idx + 4
        }
        return bestCap
    }

    /**
     * Scans a single `.dex` file byte array for:
     *   `const-string "ro.config.media_vol_steps"`
     *   `invoke-static SystemProperties.getInt(...)`
     *   `move-result resReg`
     *   `if-{lt,ge,gt,le} resReg, constReg` (or reversed) where `constReg in 20..100`.
     */
    fun detectMaxStepsCap(dexBytes: ByteArray): Int? {
        if (dexBytes.size < 112) return null
        if (dexBytes[0] != 0x64.toByte() ||
            dexBytes[1] != 0x65.toByte() ||
            dexBytes[2] != 0x78.toByte() ||
            dexBytes[3] != 0x0a.toByte()
        ) {
            return null
        }
        if (indexOfBytes(dexBytes, TARGET_PROP) < 0) return null

        val strIdsSize = readU32(dexBytes, 56)
        val strIdsOff = readU32(dexBytes, 60)
        val typeIdsSize = readU32(dexBytes, 64)
        val typeIdsOff = readU32(dexBytes, 68)
        val methodIdsSize = readU32(dexBytes, 88)
        val methodIdsOff = readU32(dexBytes, 92)
        val classDefsSize = readU32(dexBytes, 96)
        val classDefsOff = readU32(dexBytes, 100)

        if (strIdsOff < 0 || strIdsOff.toLong() + strIdsSize.toLong() * 4L > dexBytes.size) return null
        if (typeIdsOff < 0 || typeIdsOff.toLong() + typeIdsSize.toLong() * 4L > dexBytes.size) return null
        if (methodIdsOff < 0 || methodIdsOff.toLong() + methodIdsSize.toLong() * 8L > dexBytes.size) return null
        if (classDefsOff < 0 || classDefsOff.toLong() + classDefsSize.toLong() * 32L > dexBytes.size) return null

        var targetStrId = -1
        var sysPropTypeStrId = -1
        var getIntNameStrId = -1

        for (i in 0 until strIdsSize) {
            if (targetStrId < 0 && dexStringEquals(dexBytes, strIdsOff, i, TARGET_PROP)) {
                targetStrId = i
            } else if (sysPropTypeStrId < 0 && dexStringEquals(dexBytes, strIdsOff, i, SYS_PROPS_TYPE)) {
                sysPropTypeStrId = i
            } else if (getIntNameStrId < 0 && dexStringEquals(dexBytes, strIdsOff, i, GET_INT_NAME)) {
                getIntNameStrId = i
            }
            if (targetStrId >= 0 && sysPropTypeStrId >= 0 && getIntNameStrId >= 0) break
        }
        if (targetStrId < 0 || sysPropTypeStrId < 0 || getIntNameStrId < 0) return null

        val getIntMethodIds = HashSet<Int>(4)
        for (i in 0 until methodIdsSize) {
            val base = methodIdsOff + i * 8
            val classIdx = readU16(dexBytes, base)
            val nameIdx = readU32(dexBytes, base + 4)
            if (nameIdx != getIntNameStrId || classIdx >= typeIdsSize) continue
            val descriptorIdx = readU32(dexBytes, typeIdsOff + classIdx * 4)
            if (descriptorIdx == sysPropTypeStrId) {
                getIntMethodIds.add(i)
            }
        }
        if (getIntMethodIds.isEmpty()) return null

        var bestCap: Int? = null
        val cur = IntArray(1)

        for (c in 0 until classDefsSize) {
            val cdOff = readU32(dexBytes, classDefsOff + c * 32 + 24)
            if (cdOff <= 0 || cdOff >= dexBytes.size) continue
            cur[0] = cdOff
            val staticFieldsSize = readUleb128(dexBytes, cur) ?: continue
            val instanceFieldsSize = readUleb128(dexBytes, cur) ?: continue
            val directMethodsSize = readUleb128(dexBytes, cur) ?: continue
            val virtualMethodsSize = readUleb128(dexBytes, cur) ?: continue

            for (i in 0 until (staticFieldsSize + instanceFieldsSize)) {
                readUleb128(dexBytes, cur) ?: break
                readUleb128(dexBytes, cur) ?: break
            }

            for (methodCount in intArrayOf(directMethodsSize, virtualMethodsSize)) {
                for (m in 0 until methodCount) {
                    readUleb128(dexBytes, cur) ?: break // method_idx_diff
                    readUleb128(dexBytes, cur) ?: break // access_flags
                    val codeOff = readUleb128(dexBytes, cur) ?: break
                    if (codeOff <= 0 || codeOff + 16 > dexBytes.size) continue
                    val cap = scanCodeItem(dexBytes, codeOff, targetStrId, getIntMethodIds)
                    if (cap != null && (bestCap == null || cap < bestCap)) {
                        bestCap = cap
                    }
                }
            }
        }

        return bestCap
    }

    private fun scanCodeItem(
        dex: ByteArray,
        codeOff: Int,
        targetStrId: Int,
        getIntMethodIds: Set<Int>,
    ): Int? {
        val insnsSize = readU32(dex, codeOff + 12)
        if (insnsSize <= 0) return null
        val insnsByteStart = codeOff + 16
        if (insnsByteStart.toLong() + insnsSize.toLong() * 2L > dex.size) return null

        var bestCap: Int? = null
        var pc = 0
        while (pc < insnsSize) {
            val w = readU16(dex, insnsByteStart + pc * 2)
            if (w == 0x0100 || w == 0x0200 || w == 0x0300) break
            val op = w and 0xFF
            val sz = dalvikOpWidth(op)
            if (pc + sz > insnsSize) break

            val isTargetStr = when (op) {
                0x1A -> readU16(dex, insnsByteStart + (pc + 1) * 2) == targetStrId
                0x1B -> readU32(dex, insnsByteStart + (pc + 1) * 2) == targetStrId
                else -> false
            }

            if (isTargetStr) {
                val cap = traceAfterPropLoad(dex, insnsByteStart, insnsSize, pc + sz, getIntMethodIds)
                if (cap != null && (bestCap == null || cap < bestCap)) {
                    bestCap = cap
                }
            }

            pc += sz
        }
        return bestCap
    }

    private fun traceAfterPropLoad(
        dex: ByteArray,
        base: Int,
        insnsSize: Int,
        startPc: Int,
        getIntMethodIds: Set<Int>,
    ): Int? {
        var pc = startPc
        var steps = 0
        var resReg = -1

        // Step 1: within next 6 instructions, find invoke-static{,/range} SystemProperties.getInt -> move-result
        while (pc < insnsSize && steps < 6) {
            val w = readU16(dex, base + pc * 2)
            if (w == 0x0100 || w == 0x0200 || w == 0x0300) return null
            val op = w and 0xFF
            val sz = dalvikOpWidth(op)
            if (pc + sz > insnsSize) return null
            if (op == 0x71 || op == 0x77) {
                val mid = readU16(dex, base + (pc + 1) * 2)
                if (mid in getIntMethodIds) {
                    val nextPc = pc + sz
                    if (nextPc < insnsSize) {
                        val nw = readU16(dex, base + nextPc * 2)
                        if ((nw and 0xFF) == 0x0A) {
                            resReg = (nw ushr 8) and 0xFF
                            pc = nextPc + 1
                            break
                        }
                    }
                    return null
                }
            }
            pc += sz
            steps++
        }
        if (resReg < 0) return null

        // Step 2: within next 14 instructions, track constants and catch if-{lt,ge,gt,le} against resReg
        val regConsts = HashMap<Int, Int>()
        steps = 0
        while (pc < insnsSize && steps < 14) {
            val w = readU16(dex, base + pc * 2)
            if (w == 0x0100 || w == 0x0200 || w == 0x0300) break
            val op = w and 0xFF
            val sz = dalvikOpWidth(op)
            if (pc + sz > insnsSize) break
            val aa = (w ushr 8) and 0xFF

            when (op) {
                0x0E, 0x0F, 0x10, 0x11 -> break // return*
                0x01 -> { // move vA, vB
                    val dst = aa and 0x0F
                    val src = (aa ushr 4) and 0x0F
                    if (dst == resReg) break
                    val c = regConsts[src]
                    if (c != null) regConsts[dst] = c else regConsts.remove(dst)
                }
                0x02 -> { // move/from16 vAA, vBBBB
                    val dst = aa
                    val src = readU16(dex, base + (pc + 1) * 2)
                    if (dst == resReg) break
                    val c = regConsts[src]
                    if (c != null) regConsts[dst] = c else regConsts.remove(dst)
                }
                0x03 -> { // move/16 vAAAA, vBBBB
                    val dst = readU16(dex, base + (pc + 1) * 2)
                    val src = readU16(dex, base + (pc + 2) * 2)
                    if (dst == resReg) break
                    val c = regConsts[src]
                    if (c != null) regConsts[dst] = c else regConsts.remove(dst)
                }
                0x12 -> { // const/4 vA, #+B
                    val dst = aa and 0x0F
                    if (dst == resReg) break
                    val raw = (aa ushr 4) and 0x0F
                    regConsts[dst] = if (raw >= 8) raw - 16 else raw
                }
                0x13 -> { // const/16 vAA, #+BBBB
                    if (aa == resReg) break
                    val raw = readU16(dex, base + (pc + 1) * 2)
                    regConsts[aa] = if (raw >= 32768) raw - 65536 else raw
                }
                0x14 -> { // const vAA, #+BBBBBBBB
                    if (aa == resReg) break
                    regConsts[aa] = readU32(dex, base + (pc + 1) * 2)
                }
                0x34, 0x35, 0x36, 0x37 -> { // if-lt, if-ge, if-gt, if-le
                    val regA = aa and 0x0F
                    val regB = (aa ushr 4) and 0x0F
                    if (regA == resReg) {
                        val k = regConsts[regB]
                        if (k != null && k in MIN_VALID_CAP..MAX_VALID_CAP) {
                            return when (op) {
                                0x36, 0x37 -> k     // if-gt / if-le res, k
                                else -> k - 1       // if-lt / if-ge res, k
                            }
                        }
                    } else if (regB == resReg) {
                        val k = regConsts[regA]
                        if (k != null && k in MIN_VALID_CAP..MAX_VALID_CAP) {
                            return when (op) {
                                0x34, 0x35 -> k     // if-lt / if-ge k, res
                                else -> k - 1       // if-gt / if-le k, res
                            }
                        }
                    }
                }
                0x0A, 0x0B, 0x0C, 0x0D -> { // move-result* / move-exception
                    if (aa == resReg) break
                    regConsts.remove(aa)
                }
            }

            pc += sz
            steps++
        }
        return null
    }

    private fun dalvikOpWidth(op: Int): Int = when {
        op == 0x18 -> 5
        op == 0xFA || op == 0xFB -> 4
        op == 0x03 || op == 0x06 || op == 0x09 ||
            op == 0x14 || op == 0x17 || op == 0x1B ||
            op in 0x24..0x26 || op in 0x2A..0x2C ||
            op in 0x6E..0x72 || op in 0x74..0x78 ||
            op == 0xFC || op == 0xFD -> 3
        op == 0x02 || op == 0x05 || op == 0x08 ||
            op == 0x13 || op == 0x15 || op == 0x16 || op == 0x19 || op == 0x1A || op == 0x1C ||
            op == 0x1F || op == 0x20 || op == 0x22 || op == 0x23 ||
            op == 0x29 || op in 0x2D..0x3D ||
            op in 0x44..0x6D || op in 0x90..0xAF || op in 0xD0..0xE2 ||
            op == 0xFE || op == 0xFF -> 2
        else -> 1
    }

    private fun dexStringEquals(dex: ByteArray, strIdsOff: Int, idx: Int, ascii: ByteArray): Boolean {
        val dataOff = readU32(dex, strIdsOff + idx * 4)
        if (dataOff <= 0 || dataOff >= dex.size) return false
        val cur = intArrayOf(dataOff)
        val utf16Len = readUleb128(dex, cur) ?: return false
        if (utf16Len != ascii.size) return false
        val start = cur[0]
        if (start + ascii.size >= dex.size) return false
        if (dex[start] != ascii[0]) return false
        for (i in 1 until ascii.size) {
            if (dex[start + i] != ascii[i]) return false
        }
        return dex[start + ascii.size] == 0.toByte()
    }

    private fun readUleb128(buf: ByteArray, pos: IntArray): Int? {
        var result = 0
        var shift = 0
        var p = pos[0]
        while (p < buf.size && shift <= 28) {
            val b = buf[p++].toInt() and 0xFF
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) {
                pos[0] = p
                return result
            }
            shift += 7
        }
        return null
    }

    private fun readU16(buf: ByteArray, off: Int): Int =
        (buf[off].toInt() and 0xFF) or ((buf[off + 1].toInt() and 0xFF) shl 8)

    private fun readU32(buf: ByteArray, off: Int): Int =
        (buf[off].toInt() and 0xFF) or
            ((buf[off + 1].toInt() and 0xFF) shl 8) or
            ((buf[off + 2].toInt() and 0xFF) shl 16) or
            ((buf[off + 3].toInt() and 0xFF) shl 24)

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        val first = needle[0]
        val limit = haystack.size - needle.size
        var i = 0
        while (i <= limit) {
            if (haystack[i] == first) {
                var j = 1
                while (j < needle.size && haystack[i + j] == needle[j]) j++
                if (j == needle.size) return i
            }
            i++
        }
        return -1
    }

    private fun indexOfDexMagic(buf: ByteArray, start: Int): Int {
        val limit = buf.size - 8
        var i = start
        while (i <= limit) {
            if (buf[i] == 0x64.toByte() &&
                buf[i + 1] == 0x65.toByte() &&
                buf[i + 2] == 0x78.toByte() &&
                buf[i + 3] == 0x0A.toByte() &&
                buf[i + 4] == 0x30.toByte()
            ) {
                return i
            }
            i++
        }
        return -1
    }
}
