package com.nlsound.core.smartpa.codec.tfa

import com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import java.util.zip.CRC32

data class TfaBitfieldEntry(
    val fileOffset: Int,
    val fieldCode: Int,
    val value: Int,
    val isDefaultSection: Boolean,
) {
    val register: Int get() = (fieldCode ushr 8) and 0xFF
    val bitPos: Int get() = (fieldCode ushr 4) and 0xF
    val bitLen: Int get() = (fieldCode and 0xF) + 1
    val maxValue: Int get() = (1 shl bitLen) - 1
}

data class TfaRegisterEntry(
    val fileOffset: Int,
    val address: Int,
    val value: Int,
    val mask: Int,
    val isDefaultSection: Boolean,
)

data class TfaFileEntry(
    val fileOffset: Int,
    val name: String,
    val size: Int,
    val isPatch: Boolean,
)

data class TfaProfileParsed(
    val name: String,
    val profileId: Int,
    val fileOffset: Int,
    val bitfields: List<TfaBitfieldEntry>,
    val registers: List<TfaRegisterEntry>,
    val files: List<TfaFileEntry>,
)

data class TfaDeviceParsed(
    val deviceIndex: Int,
    val fileOffset: Int,
    val bus: Int,
    val address: Int,
    val func: Int,
    val devId: Int,
    val name: String,
    val bitfields: List<TfaBitfieldEntry>,
    val registers: List<TfaRegisterEntry>,
    val files: List<TfaFileEntry>,
    val profiles: List<TfaProfileParsed>,
)

data class TfaContainerParsed(
    val magic: String,
    val size: Int,
    val storedCrc32: Int,
    val computedCrc32: Int,
    val customer: String,
    val application: String,
    val chipType: String,
    val deviceCount: Int,
    val profileCount: Int,
    val liveDataCount: Int,
    val devices: List<TfaDeviceParsed>,
) {
    val crcValid: Boolean get() = storedCrc32 == computedCrc32
}

object TfaContainerCodec {

    private const val DSC_DEVICE = 0
    private const val DSC_PROFILE = 1
    private const val DSC_REGISTER = 2
    private const val DSC_STRING = 3
    private const val DSC_FILE = 4
    private const val DSC_PATCH = 5
    private const val DSC_MARKER = 6
    private const val DSC_BITFIELD = 16
    private const val DSC_DEFAULT = 17

    private const val HEADER_SIZE = 46

    fun parse(bytes: ByteArray): TfaContainerParsed? {
        if (bytes.size < HEADER_SIZE + 4) return null
        if (bytes[0] != 'P'.code.toByte() || bytes[1] != 'M'.code.toByte()) return null

        val magic = String(bytes, 0, 6, Charsets.US_ASCII)
        val declaredSize = readU32Le(bytes, 6)
        val storedCrc = readU32Le(bytes, 10)
        val computedCrc = computeCrc32(bytes)
        val customer = readFixedAscii(bytes, 16, 8)
        val application = readFixedAscii(bytes, 24, 8)
        val chipType = readFixedAscii(bytes, 32, 8)
        val nDev = readU16Le(bytes, 40)
        val nProf = readU16Le(bytes, 42)
        val nLive = readU16Le(bytes, 44)

        val devices = mutableListOf<TfaDeviceParsed>()
        var pos = HEADER_SIZE
        var devIdx = 0
        while (pos + 4 <= bytes.size) {
            val desc = readU32Le(bytes, pos)
            val dtype = (desc ushr 24) and 0xFF
            val doff = desc and 0xFFFFFF
            pos += 4
            if (dtype == DSC_MARKER) break
            if (dtype == DSC_DEVICE && doff + 12 <= bytes.size) {
                parseDevice(bytes, devIdx, doff)?.let {
                    devices += it
                    devIdx++
                }
            }
        }

        return TfaContainerParsed(
            magic = magic,
            size = declaredSize,
            storedCrc32 = storedCrc,
            computedCrc32 = computedCrc,
            customer = customer,
            application = application,
            chipType = chipType,
            deviceCount = nDev,
            profileCount = nProf,
            liveDataCount = nLive,
            devices = devices,
        )
    }

    private fun parseDevice(bytes: ByteArray, idx: Int, offset: Int): TfaDeviceParsed? {
        if (offset + 12 > bytes.size) return null
        val length = bytes[offset].toInt() and 0xFF
        val bus = bytes[offset + 1].toInt() and 0xFF
        val devAddr = bytes[offset + 2].toInt() and 0xFF
        val func = bytes[offset + 3].toInt() and 0xFF
        val devId = readU32Le(bytes, offset + 4)
        val namePtr = readU32Le(bytes, offset + 8)
        val devName = if ((namePtr ushr 24) == DSC_STRING) readCString(bytes, namePtr and 0xFFFFFF) else ""

        val bitfields = mutableListOf<TfaBitfieldEntry>()
        val registers = mutableListOf<TfaRegisterEntry>()
        val files = mutableListOf<TfaFileEntry>()
        val profiles = mutableListOf<TfaProfileParsed>()

        val itemCount = length
        val listStart = offset + 12
        for (i in 0 until itemCount) {
            val itemPos = listStart + i * 4
            if (itemPos + 4 > bytes.size) break
            val raw = readU32Le(bytes, itemPos)
            val t = (raw ushr 24) and 0xFF
            val o = raw and 0xFFFFFF
            if (t == DSC_MARKER) break
            when (t) {
                DSC_PROFILE -> parseProfile(bytes, o)?.let { profiles += it }
                DSC_BITFIELD -> if (o + 4 <= bytes.size) {
                    bitfields += TfaBitfieldEntry(
                        fileOffset = o,
                        value = readU16Le(bytes, o),
                        fieldCode = readU16Le(bytes, o + 2),
                        isDefaultSection = false,
                    )
                }
                DSC_REGISTER -> if (o + 5 <= bytes.size) {
                    registers += TfaRegisterEntry(
                        fileOffset = o,
                        address = bytes[o].toInt() and 0xFF,
                        value = readU16Le(bytes, o + 1),
                        mask = readU16Le(bytes, o + 3),
                        isDefaultSection = false,
                    )
                }
                DSC_FILE, DSC_PATCH -> parseFile(bytes, o, isPatch = (t == DSC_PATCH))?.let { files += it }
            }
        }

        return TfaDeviceParsed(
            deviceIndex = idx,
            fileOffset = offset,
            bus = bus,
            address = devAddr,
            func = func,
            devId = devId,
            name = devName,
            bitfields = bitfields,
            registers = registers,
            files = files,
            profiles = profiles,
        )
    }

    private fun parseProfile(bytes: ByteArray, offset: Int): TfaProfileParsed? {
        if (offset + 8 > bytes.size) return null
        val length = readU16Le(bytes, offset)
        val profileId = readU16Le(bytes, offset + 2)
        val namePtr = readU32Le(bytes, offset + 4)
        val profileName = if ((namePtr ushr 24) == DSC_STRING) readCString(bytes, namePtr and 0xFFFFFF) else "profile_0x${offset.toString(16)}"

        val bitfields = mutableListOf<TfaBitfieldEntry>()
        val registers = mutableListOf<TfaRegisterEntry>()
        val files = mutableListOf<TfaFileEntry>()
        var isDefault = false

        val itemCount = (length - 1).coerceAtLeast(0)
        val listStart = offset + 8
        for (i in 0 until itemCount) {
            val itemPos = listStart + i * 4
            if (itemPos + 4 > bytes.size) break
            val raw = readU32Le(bytes, itemPos)
            val t = (raw ushr 24) and 0xFF
            val o = raw and 0xFFFFFF
            if (t == DSC_MARKER) break
            when (t) {
                DSC_DEFAULT -> isDefault = true
                DSC_BITFIELD -> if (o + 4 <= bytes.size) {
                    bitfields += TfaBitfieldEntry(
                        fileOffset = o,
                        value = readU16Le(bytes, o),
                        fieldCode = readU16Le(bytes, o + 2),
                        isDefaultSection = isDefault,
                    )
                }
                DSC_REGISTER -> if (o + 5 <= bytes.size) {
                    registers += TfaRegisterEntry(
                        fileOffset = o,
                        address = bytes[o].toInt() and 0xFF,
                        value = readU16Le(bytes, o + 1),
                        mask = readU16Le(bytes, o + 3),
                        isDefaultSection = isDefault,
                    )
                }
                DSC_FILE, DSC_PATCH -> parseFile(bytes, o, isPatch = (t == DSC_PATCH))?.let { files += it }
            }
        }

        return TfaProfileParsed(
            name = profileName,
            profileId = profileId,
            fileOffset = offset,
            bitfields = bitfields,
            registers = registers,
            files = files,
        )
    }

    private fun parseFile(bytes: ByteArray, offset: Int, isPatch: Boolean): TfaFileEntry? {
        if (offset + 8 > bytes.size) return null
        val namePtr = readU32Le(bytes, offset)
        val size = readU32Le(bytes, offset + 4)
        val name = if ((namePtr ushr 24) == DSC_STRING) readCString(bytes, namePtr and 0xFFFFFF) else "file_0x${offset.toString(16)}"
        return TfaFileEntry(fileOffset = offset, name = name, size = size, isPatch = isPatch)
    }

    fun applyOperations(stockBytes: ByteArray, ops: List<AmpBinaryOperation>): AmpBinaryApplyOutcome {
        val parsed = parse(stockBytes)
            ?: return AmpBinaryApplyOutcome.Failed("Invalid TFA PM3_01 container")
        val activeOps = ops.filter { it.enabled }
        if (activeOps.isEmpty()) {
            return AmpBinaryApplyOutcome.Applied(patchedBytes = stockBytes, modified = false)
        }

        val patched = stockBytes.copyOf()
        val modifiedOffsets = LinkedHashSet<Int>()
        val diffLines = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        for (op in activeOps) {
            val targetVal = op.intValue?.toInt()
            if (targetVal == null) {
                warnings += "Skipped op ${op.id}: missing integer value"
                continue
            }
            when (op.kind) {
                AmpBinaryOpKind.SET_BITFIELD -> {
                    val (exactOffset, fieldCode) = parseTargetKey(op.key)
                    if (fieldCode == null) {
                        warnings += "Skipped op ${op.id}: invalid bitfield key '${op.key}'"
                        continue
                    }
                    val candidates = collectBitfieldTargets(parsed, op.profileName, op.chipIndex, exactOffset, fieldCode)
                    if (candidates.isEmpty()) {
                        warnings += "No active bitfield match for op ${op.id} (${op.key})"
                        continue
                    }
                    for ((label, entry) in candidates) {
                        if (entry.fileOffset in modifiedOffsets) continue
                        val clamped = targetVal.coerceIn(0, entry.maxValue)
                        val oldVal = readU16Le(patched, entry.fileOffset)
                        if (oldVal != clamped) {
                            writeU16Le(patched, entry.fileOffset, clamped)
                            modifiedOffsets += entry.fileOffset
                            val meta = TfaBitfieldCatalog.lookup(entry.fieldCode)
                            val name = meta?.shortName ?: "0x${entry.fieldCode.toString(16)}"
                            diffLines += "~ $label $name (0x${entry.fieldCode.toString(16)}): $oldVal -> $clamped"
                        }
                    }
                }
                AmpBinaryOpKind.SET_REGISTER -> {
                    val (exactOffset, regAddr) = parseTargetKey(op.key)
                    if (regAddr == null) {
                        warnings += "Skipped op ${op.id}: invalid register key '${op.key}'"
                        continue
                    }
                    val candidates = collectRegisterTargets(parsed, op.profileName, op.chipIndex, exactOffset, regAddr)
                    for ((label, entry) in candidates) {
                        val valOff = entry.fileOffset + 1
                        if (valOff in modifiedOffsets) continue
                        val clamped = targetVal.coerceIn(0, 0xFFFF)
                        val oldVal = readU16Le(patched, valOff)
                        if (oldVal != clamped) {
                            writeU16Le(patched, valOff, clamped)
                            modifiedOffsets += valOff
                            diffLines += "~ $label REG 0x${entry.address.toString(16)}: 0x${oldVal.toString(16)} -> 0x${clamped.toString(16)}"
                        }
                    }
                }
                else -> warnings += "Unsupported TFA op kind: ${op.kind}"
            }
        }

        if (modifiedOffsets.isEmpty()) {
            return AmpBinaryApplyOutcome.Applied(
                patchedBytes = stockBytes,
                modified = false,
                warnings = warnings,
            )
        }

        val newCrc = computeCrc32(patched)
        writeU32Le(patched, 10, newCrc)
        val summary = buildString {
            appendLine("@@ TFA98xx ${parsed.magic} (${parsed.chipType.ifBlank { "PM3" }}) @@")
            diffLines.forEach { appendLine(it) }
            appendLine("CRC32: 0x${parsed.storedCrc32.toUInt().toString(16)} -> 0x${newCrc.toUInt().toString(16)}")
        }.trimEnd()

        return AmpBinaryApplyOutcome.Applied(
            patchedBytes = patched,
            modified = true,
            summaryDiff = summary,
            warnings = warnings,
        )
    }

    private fun collectBitfieldTargets(
        parsed: TfaContainerParsed,
        profileName: String,
        chipIndex: Int?,
        exactOffset: Int?,
        fieldCode: Int,
    ): List<Pair<String, TfaBitfieldEntry>> {
        val out = mutableListOf<Pair<String, TfaBitfieldEntry>>()
        for (dev in parsed.devices) {
            if (chipIndex != null && dev.deviceIndex != chipIndex) continue
            val devLabel = "0x${dev.address.toString(16)}"
            if (profileName == DEVICE_INIT_PROFILE || (profileName.isBlank() && exactOffset != null)) {
                for (bf in dev.bitfields) {
                    if (bf.fieldCode == fieldCode && (exactOffset == null || bf.fileOffset == exactOffset)) {
                        out += "[$devLabel/$DEVICE_INIT_PROFILE]" to bf
                    }
                }
            }
            for (prof in dev.profiles) {
                if (profileName.isNotBlank() && profileName != DEVICE_INIT_PROFILE && prof.name != profileName) continue
                for (bf in prof.bitfields) {
                    if (bf.isDefaultSection && exactOffset == null) continue
                    if (bf.fieldCode == fieldCode && (exactOffset == null || bf.fileOffset == exactOffset)) {
                        out += "[$devLabel/${prof.name}]" to bf
                    }
                }
            }
        }
        return out
    }

    private fun collectRegisterTargets(
        parsed: TfaContainerParsed,
        profileName: String,
        chipIndex: Int?,
        exactOffset: Int?,
        regAddr: Int,
    ): List<Pair<String, TfaRegisterEntry>> {
        val out = mutableListOf<Pair<String, TfaRegisterEntry>>()
        for (dev in parsed.devices) {
            if (chipIndex != null && dev.deviceIndex != chipIndex) continue
            val devLabel = "0x${dev.address.toString(16)}"
            if (profileName == DEVICE_INIT_PROFILE || (profileName.isBlank() && exactOffset != null)) {
                for (reg in dev.registers) {
                    if (reg.address == regAddr && (exactOffset == null || reg.fileOffset == exactOffset)) {
                        out += "[$devLabel/$DEVICE_INIT_PROFILE]" to reg
                    }
                }
            }
            for (prof in dev.profiles) {
                if (profileName.isNotBlank() && profileName != DEVICE_INIT_PROFILE && prof.name != profileName) continue
                for (reg in prof.registers) {
                    if (reg.isDefaultSection && exactOffset == null) continue
                    if (reg.address == regAddr && (exactOffset == null || reg.fileOffset == exactOffset)) {
                        out += "[$devLabel/${prof.name}]" to reg
                    }
                }
            }
        }
        return out
    }

    /** Parses `"@0x4f3:0x6163"` or `"0x6163"` into `(exactOffset?, code?)`. */
    internal fun parseTargetKey(key: String): Pair<Int?, Int?> {
        val trimmed = key.trim()
        if (trimmed.startsWith("@")) {
            val parts = trimmed.removePrefix("@").split(':')
            if (parts.size != 2) return null to null
            return parseHexOrInt(parts[0]) to parseHexOrInt(parts[1])
        }
        return null to parseHexOrInt(trimmed)
    }

    private fun parseHexOrInt(raw: String): Int? {
        val s = raw.trim()
        return if (s.startsWith("0x", ignoreCase = true)) {
            s.substring(2).toIntOrNull(16)
        } else {
            s.toIntOrNull()
        }
    }

    fun computeCrc32(bytes: ByteArray): Int {
        val crc = CRC32()
        crc.update(bytes, 14, bytes.size - 14)
        return crc.value.toInt()
    }

    private fun readFixedAscii(bytes: ByteArray, off: Int, len: Int): String {
        val end = (off + len).coerceAtMost(bytes.size)
        var actualEnd = off
        while (actualEnd < end && bytes[actualEnd].toInt() != 0) actualEnd++
        return String(bytes, off, actualEnd - off, Charsets.US_ASCII)
    }

    private fun readCString(bytes: ByteArray, off: Int): String {
        if (off < 0 || off >= bytes.size) return ""
        var end = off
        while (end < bytes.size && bytes[end].toInt() != 0 && end - off < 128) end++
        return String(bytes, off, end - off, Charsets.US_ASCII)
    }

    private fun readU16Le(bytes: ByteArray, off: Int): Int {
        return (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)
    }

    private fun readU32Le(bytes: ByteArray, off: Int): Int {
        return (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)
    }

    private fun writeU16Le(bytes: ByteArray, off: Int, value: Int) {
        bytes[off] = (value and 0xFF).toByte()
        bytes[off + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun writeU32Le(bytes: ByteArray, off: Int, value: Int) {
        bytes[off] = (value and 0xFF).toByte()
        bytes[off + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[off + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[off + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    const val DEVICE_INIT_PROFILE = "device_init"
}
