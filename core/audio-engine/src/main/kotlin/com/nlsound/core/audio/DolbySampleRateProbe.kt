package com.nlsound.core.audio

import kotlinx.serialization.Serializable

/**
 * Result of zero-hardcode SW/HW Dolby DAP (`libswdap*.so` / `libhwdap*.so`) inspection
 * derived from active `audio_effects.xml` and pure-ELF64 AArch64 constant scanning.
 */
@Serializable
data class DolbyDapProbeResult(
    val hasSwDap: Boolean = false,
    val isHardwareOnly: Boolean = false,
    val swLibraryName: String? = null,
    val swLibraryPath: String? = null,
    val supportedRatesHz: List<Int> = emptyList(),
    val maxSafeMixerRateHz: Int? = null,
)

/**
 * Zero-hardcode detector for Dolby Atmos SW DAP supported sample rates.
 *
 * Scans active `audio_effects.xml` (stripping XML comments so commented-out proxies
 * never trigger false positives) and parses `.dynsym` + `.text` of `libswdap*.so`
 * directly in Kotlin — no `dlopen`, no HIDL/IPC, no native helper required.
 */
object DolbySampleRateProbe {

    const val DOLBY_DAP_UUID: String = "9d4921da-8225-4f29-aefa-39537a04bcaa"
    const val DEFAULT_SW_DAP_MAX_SAMPLE_RATE_HZ: Int = 192_000

    val STANDARD_RATES: Set<Int> = setOf(
        32_000,
        44_100,
        48_000,
        88_200,
        96_000,
        176_400,
        192_000,
        352_800,
        384_000,
    )

    /**
     * Excludes 88200 / 176400 Hz because `DapBufferAdapter::configure` in stock `libswdap`
     * only maps 96000 -> 512 and 192000 -> 1024, leaving 88200 / 176400 on 256-sample blocks.
     */
    val SAFE_MIXER_RATES: Set<Int> = setOf(
        44_100,
        48_000,
        96_000,
        192_000,
        384_000,
    )

    private val XML_COMMENT_REGEX = Regex("""<!--[\s\S]*?-->""")
    private val LIBRARY_TAG_REGEX = Regex("""<library\b[^>]*/>|<library\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val EFFECT_PROXY_REGEX = Regex(
        """<effectProxy\b[^>]*\buuid\s*=\s*"$DOLBY_DAP_UUID"[^>]*>([\s\S]*?)</effectProxy>""",
        RegexOption.IGNORE_CASE,
    )
    private val LIBSW_TAG_REGEX = Regex("""<libsw\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val EFFECT_TAG_REGEX = Regex("""<effect\b[^>]*/>|<effect\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTR_NAME_REGEX = Regex("""\bname\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val ATTR_PATH_REGEX = Regex("""\bpath\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val ATTR_UUID_REGEX = Regex("""\buuid\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val ATTR_LIBRARY_REGEX = Regex("""\blibrary\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)

    private val KNOWN_PARTITIONS = listOf("/odm", "/vendor", "/system_ext", "/system")

    private data class ElfSection(
        val shType: Int,
        val shAddr: Long,
        val shOffset: Long,
        val shSize: Long,
        val shLink: Int,
        val shEntSize: Long,
    )

    fun parseAudioEffectsXml(xml: String): DolbyDapProbeResult {
        val cleaned = XML_COMMENT_REGEX.replace(xml, "")
        val libraries = LinkedHashMap<String, String>()
        for (m in LIBRARY_TAG_REGEX.findAll(cleaned)) {
            val tag = m.value
            val name = ATTR_NAME_REGEX.find(tag)?.groupValues?.get(1)?.trim().orEmpty()
            val path = ATTR_PATH_REGEX.find(tag)?.groupValues?.get(1)?.trim().orEmpty()
            if (name.isNotEmpty() && path.isNotEmpty()) {
                libraries[name] = path
            }
        }

        // 1. Check <effectProxy uuid="9d4921da-..."> containing <libsw library="..."/>
        val proxyMatch = EFFECT_PROXY_REGEX.find(cleaned)
        if (proxyMatch != null) {
            val body = proxyMatch.groupValues[1]
            val libSwTag = LIBSW_TAG_REGEX.find(body)?.value
            val libSwName = libSwTag?.let { ATTR_LIBRARY_REGEX.find(it)?.groupValues?.get(1)?.trim() }
            val path = libSwName?.let { libraries[it] }
            if (!path.isNullOrBlank()) {
                return DolbyDapProbeResult(
                    hasSwDap = true,
                    isHardwareOnly = false,
                    swLibraryName = path,
                )
            }
        }

        // 2. Check standalone <effect uuid="9d4921da-..." library="..."/>
        for (m in EFFECT_TAG_REGEX.findAll(cleaned)) {
            val tag = m.value
            val uuid = ATTR_UUID_REGEX.find(tag)?.groupValues?.get(1)?.trim().orEmpty()
            if (!uuid.equals(DOLBY_DAP_UUID, ignoreCase = true)) continue
            val libName = ATTR_LIBRARY_REGEX.find(tag)?.groupValues?.get(1)?.trim().orEmpty()
            val path = libraries[libName].orEmpty()
            if (path.isBlank()) continue
            return if (path.contains("hwdap", ignoreCase = true)) {
                DolbyDapProbeResult(
                    hasSwDap = false,
                    isHardwareOnly = true,
                )
            } else {
                DolbyDapProbeResult(
                    hasSwDap = true,
                    isHardwareOnly = false,
                    swLibraryName = path,
                )
            }
        }

        return DolbyDapProbeResult()
    }

    fun candidateLibraryPaths(soFileName: String, effectsXmlPath: String?): List<String> {
        val trimmed = soFileName.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("/")) return listOf(trimmed)

        val preferredPartition = effectsXmlPath?.let { path ->
            when {
                path.startsWith("/odm/") -> "/odm"
                path.startsWith("/vendor/") -> "/vendor"
                path.startsWith("/system_ext/") -> "/system_ext"
                path.startsWith("/system/") -> "/system"
                path.startsWith("/my_product/") -> "/my_product"
                else -> null
            }
        }
        val partitions = buildList {
            if (preferredPartition != null) add(preferredPartition)
            addAll(KNOWN_PARTITIONS)
        }.distinct()

        return buildList {
            for (part in partitions) {
                add("$part/lib64/soundfx/$trimmed")
                add("$part/lib/soundfx/$trimmed")
            }
        }.distinct()
    }

    /**
     * Scans `dap_cpdp_query_memory` and `Dap2Process::configure` symbols in an ELF64 LE
     * AArch64 shared library for `MOVZ`/`MOVK` immediate loads matching [STANDARD_RATES].
     */
    fun extractSupportedRatesFromElf64Aarch64(elfBytes: ByteArray): List<Int> {
        if (elfBytes.size < 64) return emptyList()
        if (
            elfBytes[0] != 0x7F.toByte() ||
            elfBytes[1] != 'E'.code.toByte() ||
            elfBytes[2] != 'L'.code.toByte() ||
            elfBytes[3] != 'F'.code.toByte()
        ) {
            return emptyList()
        }
        // EI_CLASS = ELFCLASS64 (2), EI_DATA = ELFDATA2LSB (1), e_machine = EM_AARCH64 (183)
        if (elfBytes[4] != 2.toByte() || elfBytes[5] != 1.toByte()) return emptyList()
        if (readU16Le(elfBytes, 18) != 183) return emptyList()

        val eShoff = readU64Le(elfBytes, 40)
        val eShentsize = readU16Le(elfBytes, 58)
        val eShnum = readU16Le(elfBytes, 60)
        val fileLen = elfBytes.size.toLong()
        if (eShoff <= 0L || eShentsize < 64 || eShnum <= 0) return emptyList()
        val shTableEnd = eShoff + eShnum.toLong() * eShentsize.toLong()
        if (shTableEnd > fileLen) return emptyList()

        val sections = ArrayList<ElfSection>(eShnum)
        for (i in 0 until eShnum) {
            val base = (eShoff + i.toLong() * eShentsize.toLong()).toInt()
            val shType = readU32Le(elfBytes, base + 4).toInt()
            val shAddr = readU64Le(elfBytes, base + 16)
            val shOffset = readU64Le(elfBytes, base + 24)
            val shSize = readU64Le(elfBytes, base + 32)
            val shLink = readU32Le(elfBytes, base + 40).toInt()
            val shEntSize = readU64Le(elfBytes, base + 56)
            sections.add(ElfSection(shType, shAddr, shOffset, shSize, shLink, shEntSize))
        }

        // SHT_DYNSYM == 11
        val dynsym = sections.firstOrNull { it.shType == 11 && it.shEntSize >= 24L } ?: return emptyList()
        if (dynsym.shLink !in sections.indices) return emptyList()
        val dynstr = sections[dynsym.shLink]
        if (dynsym.shOffset < 0L || dynsym.shSize < 0L || dynsym.shOffset + dynsym.shSize > fileLen) return emptyList()
        if (dynstr.shOffset < 0L || dynstr.shSize < 0L || dynstr.shOffset + dynstr.shSize > fileLen) return emptyList()

        val found = LinkedHashSet<Int>()
        val symEnd = dynsym.shOffset + dynsym.shSize
        var symOff = dynsym.shOffset
        while (symOff + 24L <= symEnd) {
            val base = symOff.toInt()
            val stName = readU32Le(elfBytes, base)
            val stShndx = readU16Le(elfBytes, base + 6)
            val stValue = readU64Le(elfBytes, base + 8)
            val stSize = readU64Le(elfBytes, base + 16)
            if (stSize > 0L && stShndx in sections.indices) {
                val name = readCString(elfBytes, dynstr.shOffset, dynstr.shSize, stName)
                val isTarget = name.contains("dap_cpdp_query_memory") ||
                    (name.contains("Dap2Process") && name.contains("configure"))
                if (isTarget) {
                    val sec = sections[stShndx]
                    val foff = sec.shOffset + (stValue - sec.shAddr)
                    if (foff >= 0L && foff + stSize <= fileLen) {
                        scanAarch64MovImmediates(elfBytes, foff.toInt(), stSize.toInt(), found)
                    }
                }
            }
            symOff += dynsym.shEntSize
        }

        return found.sorted()
    }

    inline fun probe(
        audioEffectsXmlByPath: Map<String, String>,
        readBinary: (String) -> ByteArray?,
    ): DolbyDapProbeResult {
        var sawHardwareOnly = false
        for ((xmlPath, xmlContent) in audioEffectsXmlByPath) {
            val parsed = parseAudioEffectsXml(xmlContent)
            if (parsed.isHardwareOnly) {
                sawHardwareOnly = true
                continue
            }
            if (!parsed.hasSwDap) continue
            val libName = parsed.swLibraryName ?: continue
            val candidates = candidateLibraryPaths(libName, xmlPath)
            var matchedPath: String? = null
            var matchedBytes: ByteArray? = null
            for (cand in candidates) {
                val bytes = runCatching { readBinary(cand) }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    matchedPath = cand
                    matchedBytes = bytes
                    break
                }
            }
            val rates = matchedBytes?.let(::extractSupportedRatesFromElf64Aarch64).orEmpty()
            val maxSafe = rates.filter { it in SAFE_MIXER_RATES }.maxOrNull()
                ?: rates.maxOrNull()
                ?: DEFAULT_SW_DAP_MAX_SAMPLE_RATE_HZ
            return DolbyDapProbeResult(
                hasSwDap = true,
                isHardwareOnly = false,
                swLibraryName = libName,
                swLibraryPath = matchedPath,
                supportedRatesHz = rates,
                maxSafeMixerRateHz = maxSafe,
            )
        }
        return if (sawHardwareOnly) {
            DolbyDapProbeResult(hasSwDap = false, isHardwareOnly = true)
        } else {
            DolbyDapProbeResult()
        }
    }

    private fun scanAarch64MovImmediates(
        bytes: ByteArray,
        offset: Int,
        size: Int,
        out: MutableSet<Int>,
    ) {
        val regs = IntArray(32)
        val end = offset + size
        var pos = offset
        while (pos + 4 <= end) {
            val insn = readU32Le(bytes, pos).toInt()
            val op = insn and 0x7F800000
            if (op == 0x52800000) {
                // MOVZ Wd, #imm16, LSL #(hw*16)
                val rd = insn and 0x1F
                val hw = (insn ushr 21) and 3
                val imm = (insn ushr 5) and 0xFFFF
                val value = imm shl (hw * 16)
                regs[rd] = value
                if (value in STANDARD_RATES) out.add(value)
            } else if (op == 0x72800000) {
                // MOVK Wd, #imm16, LSL #(hw*16)
                val rd = insn and 0x1F
                val hw = (insn ushr 21) and 3
                val imm = (insn ushr 5) and 0xFFFF
                val shift = hw * 16
                val value = (regs[rd] and (0xFFFF shl shift).inv()) or (imm shl shift)
                regs[rd] = value
                if (value in STANDARD_RATES) out.add(value)
            }
            pos += 4
        }
    }

    private fun readU16Le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readU32Le(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)

    private fun readU64Le(bytes: ByteArray, offset: Int): Long =
        readU32Le(bytes, offset) or (readU32Le(bytes, offset + 4) shl 32)

    private fun readCString(bytes: ByteArray, strOff: Long, strSize: Long, nameOff: Long): String {
        if (nameOff < 0L || nameOff >= strSize) return ""
        val start = (strOff + nameOff).toInt()
        val limit = (strOff + strSize).toInt().coerceAtMost(bytes.size)
        var end = start
        while (end < limit && bytes[end] != 0.toByte()) {
            end++
        }
        return if (end > start) String(bytes, start, end - start, Charsets.US_ASCII) else ""
    }
}
