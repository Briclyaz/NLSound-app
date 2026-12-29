package com.nlsound.core.smartpa.codec.awinic

import com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome
import com.nlsound.core.smartpa.model.AmpMonitorProfile
import com.nlsound.core.smartpa.model.AmpMonitorZone
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation

data class AcfRegEntry(
    val address: Int,
    val value: Int,
    val fileOffset: Int,
)

data class AcfSectionParsed(
    val index: Int,
    val ddtOffset: Int,
    val entryType: Int,
    val devName: String,
    val devIndex: Int,
    val devBus: Int,
    val devAddr: Int,
    val devProfileId: Int,
    val profileName: String,
    val dataType: Int,
    val dataSize: Int,
    val dataOffset: Int,
    val storedCrc8: Int,
    val computedCrc8: Int,
    val crc8Valid: Boolean,
    val chipType: String = "",
    val storedSum32: Int? = null,
    val computedSum32: Int? = null,
    val sum32Valid: Boolean? = null,
    val registers: List<AcfRegEntry> = emptyList(),
    val monitor: AmpMonitorProfile? = null,
    val tempTableOffset: Int = 0,
    val volTableOffset: Int = 0,
    val tempEntrySize: Int = 12,
    val volEntrySize: Int = 12,
    val sktune: SktuneSectionParsed? = null,
    val subRegBinOffset: Int = 0,
    val subRegBinSize: Int = 0,
) {
    val effectiveProfileKey: String
        get() = profileName.trim().lowercase().ifBlank { AwinicAcfCodec.profileKeyForId(devProfileId) }
}

data class AcfContainerParsed(
    val magic: Int,
    val project: String,
    val custom: String,
    val version: Int,
    val headerVersion: Int,
    val acfVersion: Int,
    val ddtSize: Int,
    val ddtCount: Int,
    val ddtOffset: Int,
    val entrySize: Int,
    val sections: List<AcfSectionParsed>,
) {
    val allChecksumsValid: Boolean
        get() = sections.all { it.crc8Valid && (it.sum32Valid != false) }
}

data class AwinicVerifyResult(
    val ok: Boolean,
    val version: Int = 0,
    val allChecksumsValid: Boolean = false,
    val error: String = "",
    val warnings: List<String> = emptyList(),
)

object AwinicAcfCodec {
    const val ACF_MAGIC: Int = 0x0A15F908
    const val HEADER_SIZE: Int = 80
    const val BIN_HEADER_SIZE: Int = 60
    const val MONITOR_HDR_V011_SIZE: Int = 84
    const val MONITOR_VER_0_1_1: Int = 0x00010100
    const val VMAX_Q20_SCALE: Double = 1048576.0
    const val GAIN_STEP_DB: Double = 0.125

    const val ENTRY_TYPE_SKT: Int = 1
    const val SEC_TYPE_REG: Int = 0
    const val SEC_TYPE_DSP: Int = 1
    const val SEC_TYPE_DSP_CFG: Int = 2
    const val SEC_TYPE_DSP_FW: Int = 3
    const val SEC_TYPE_HDR_REG: Int = 4
    const val SEC_TYPE_HDR_DSP_CFG: Int = 5
    const val SEC_TYPE_HDR_DSP_FW: Int = 6
    const val SEC_TYPE_MULTIBIN: Int = 7
    const val SEC_TYPE_MONITOR: Int = 10

    fun profileKeyForId(profileId: Int): String = when (profileId) {
        0 -> "music"
        1 -> "voice"
        2 -> "voip"
        3 -> "ringtone"
        4 -> "ringtone_hs"
        5 -> "lowpower"
        6 -> "bypass"
        7 -> "mmi"
        8 -> "fm"
        9 -> "notification"
        10 -> "receiver"
        else -> "profile_$profileId"
    }

    fun secTypeLabel(dataType: Int): String = when (dataType) {
        SEC_TYPE_REG -> "REG"
        SEC_TYPE_DSP -> "DSP"
        SEC_TYPE_DSP_CFG -> "DSP_CFG"
        SEC_TYPE_DSP_FW -> "DSP_FW"
        SEC_TYPE_HDR_REG -> "HDR_REG"
        SEC_TYPE_HDR_DSP_CFG -> "HDR_DSP_CFG"
        SEC_TYPE_HDR_DSP_FW -> "HDR_DSP_FW"
        SEC_TYPE_MULTIBIN -> "MULTIBIN"
        8 -> "SKT_PROJECT"
        9 -> "DSP_PROJECT"
        SEC_TYPE_MONITOR -> "MONITOR"
        else -> "SEC_$dataType"
    }

    fun parse(bytes: ByteArray, sourcePath: String = ""): AcfContainerParsed? {
        if (bytes.size < HEADER_SIZE) return null
        val magic = readU32Le(bytes, 0)
        if (magic != ACF_MAGIC) return null

        val project = readFixedAscii(bytes, 4, 24)
        val custom = readFixedAscii(bytes, 28, 16)
        val version = readU32Le(bytes, 44)
        val ddtSize = readU32Le(bytes, 52)
        val ddtCount = readU32Le(bytes, 56)
        val ddtOffset = readU32Le(bytes, 60)
        val hdrVersion = readU32Le(bytes, 64)

        if (ddtOffset < HEADER_SIZE || ddtSize < 0 || ddtCount <= 0) return null
        if (ddtOffset.toLong() + ddtSize.toLong() > bytes.size.toLong()) return null
        val entrySize = ddtSize / ddtCount
        if (entrySize != 64 && entrySize != 96) return null
        if (entrySize * ddtCount != ddtSize) return null

        val acfVersion = if (entrySize == 96 || hdrVersion == 0x01000000) 2 else 1
        val sections = ArrayList<AcfSectionParsed>(ddtCount)

        for (i in 0 until ddtCount) {
            val eOff = ddtOffset + i * entrySize
            if (eOff + entrySize > bytes.size) return null

            val entryType = readU32Le(bytes, eOff)
            val devName = readFixedAscii(bytes, eOff + 4, 16)
            val devIndex = readU16Le(bytes, eOff + 20)
            val devBus = readU16Le(bytes, eOff + 22)
            val devAddr = readU16Le(bytes, eOff + 24)
            val devProfileId = readU16Le(bytes, eOff + 26)
            val dataType = readU32Le(bytes, eOff + 28)
            val dataSize = readU32Le(bytes, eOff + 32)
            val dataOffset = readU32Le(bytes, eOff + 36)
            val storedCrc = readU32Le(bytes, eOff + 40) and 0xFF
            val profileName = if (entrySize >= 96) readFixedAscii(bytes, eOff + 44, 32) else ""

            if (dataOffset < 0 || dataSize < 0 || dataOffset.toLong() + dataSize.toLong() > bytes.size.toLong()) {
                return null
            }

            val computedCrc = crc8Maxim(bytes, dataOffset, dataSize)
            val crcOk = storedCrc == computedCrc

            var chipType = devName
            var storedSum32: Int? = null
            var computedSum32: Int? = null
            var sum32Valid: Boolean? = null
            var regs: List<AcfRegEntry> = emptyList()
            var monitor: AmpMonitorProfile? = null
            var tempTableOff = 0
            var volTableOff = 0
            var tempEntrySz = 12
            var volEntrySz = 12
            var sktune: SktuneSectionParsed? = null
            var subRegBinOff = 0
            var subRegBinSz = 0
            val effectiveProfileKey = profileName.trim().lowercase().ifBlank { profileKeyForId(devProfileId) }

            when (dataType) {
                SEC_TYPE_DSP -> {
                    if (entryType == ENTRY_TYPE_SKT && dataSize >= 256) {
                        sktune = AwinicSktuneCodec.parseSection(
                            bytes = bytes,
                            secOffset = dataOffset,
                            secSize = dataSize,
                            secIndex = i,
                            profileKey = effectiveProfileKey,
                            sourcePath = sourcePath,
                        )
                    }
                }
                SEC_TYPE_HDR_REG -> {
                    if (dataSize >= BIN_HEADER_SIZE) {
                        val sSum = readU32Le(bytes, dataOffset)
                        val cSum = sum32Body(bytes, dataOffset, dataSize)
                        storedSum32 = sSum
                        computedSum32 = cSum
                        sum32Valid = (sSum == cSum)
                        val binDataSize = readU32Le(bytes, dataOffset + 16)
                        val hdrChip = readFixedAscii(bytes, dataOffset + 24, 16)
                        if (hdrChip.isNotBlank()) chipType = hdrChip
                        val maxPayload = (dataSize - BIN_HEADER_SIZE).coerceAtLeast(0)
                        val regBytes = if (binDataSize in 4..maxPayload) binDataSize else maxPayload
                        regs = parseRegPairs(bytes, dataOffset + BIN_HEADER_SIZE, regBytes)
                    }
                }
                SEC_TYPE_REG -> {
                    regs = parseRegPairs(bytes, dataOffset, dataSize)
                }
                SEC_TYPE_MULTIBIN -> {
                    if (dataSize >= BIN_HEADER_SIZE + 4) {
                        val sSum = readU32Le(bytes, dataOffset)
                        val cSum = sum32Body(bytes, dataOffset, dataSize)
                        storedSum32 = sSum
                        computedSum32 = cSum
                        var allSumsOk = (sSum == cSum)
                        val hdrChip = readFixedAscii(bytes, dataOffset + 24, 16)
                        if (hdrChip.isNotBlank()) chipType = hdrChip
                        val subBase = dataOffset + BIN_HEADER_SIZE
                        val subCount = readU32Le(bytes, subBase)
                        if (subCount in 1..32 && subBase + 4 + subCount * 8 <= dataOffset + dataSize) {
                            for (subIdx in 0 until subCount) {
                                val entryOff = subBase + 4 + subIdx * 8
                                val relOff = readU32Le(bytes, entryOff)
                                val subSize = readU32Le(bytes, entryOff + 4)
                                val subOff = subBase + relOff
                                if (relOff < 0 || subSize < BIN_HEADER_SIZE || subOff + subSize > dataOffset + dataSize) {
                                    allSumsOk = false
                                    break
                                }
                                val subStored = readU32Le(bytes, subOff)
                                val subCalc = sum32Body(bytes, subOff, subSize)
                                if (subStored != subCalc) allSumsOk = false
                                val subDataType = readU32Le(bytes, subOff + 8)
                                if (subDataType == 0 && regs.isEmpty()) {
                                    val subPayloadLen = readU32Le(bytes, subOff + 16)
                                    val maxPayload = (subSize - BIN_HEADER_SIZE).coerceAtLeast(0)
                                    val effPayload = if (subPayloadLen in 4..maxPayload) subPayloadLen else maxPayload
                                    val regStart = subOff + BIN_HEADER_SIZE
                                    if (effPayload >= 8) {
                                        val declaredCount = readU32Le(bytes, regStart)
                                        if (declaredCount > 0 && declaredCount * 4 + 4 == effPayload) {
                                            regs = parseRegPairs(bytes, regStart + 4, declaredCount * 4)
                                        } else {
                                            regs = parseRegPairs(bytes, regStart, effPayload)
                                        }
                                        subRegBinOff = subOff
                                        subRegBinSz = subSize
                                    }
                                }
                            }
                        }
                        sum32Valid = allSumsOk
                    }
                }
                SEC_TYPE_MONITOR -> {
                    if (dataSize >= MONITOR_HDR_V011_SIZE) {
                        val sSum = readU32Le(bytes, dataOffset)
                        val cSum = sum32Body(bytes, dataOffset, dataSize)
                        storedSum32 = sSum
                        computedSum32 = cSum
                        sum32Valid = (sSum == cSum)
                        val monChip = readFixedAscii(bytes, dataOffset + 8, 16)
                        if (monChip.isNotBlank()) chipType = monChip
                        val monitorTime = readU32Le(bytes, dataOffset + 28)
                        val enableFlag = readU32Le(bytes, dataOffset + 36)
                        val tempNum = readU32Le(bytes, dataOffset + 44)
                        val singleTempSize = readU32Le(bytes, dataOffset + 48).takeIf { it >= 12 } ?: 12
                        val tempOffRel = readU32Le(bytes, dataOffset + 52)
                        val volNum = readU32Le(bytes, dataOffset + 60)
                        val singleVolSize = readU32Le(bytes, dataOffset + 64).takeIf { it >= 12 } ?: 12
                        val volOffRel = readU32Le(bytes, dataOffset + 68)

                        tempTableOff = tempOffRel
                        volTableOff = volOffRel
                        tempEntrySz = singleTempSize
                        volEntrySz = singleVolSize

                        val tempZones = parseMonitorZones(bytes, dataOffset, dataSize, tempOffRel, tempNum, singleTempSize)
                        val volZones = parseMonitorZones(bytes, dataOffset, dataSize, volOffRel, volNum, singleVolSize)
                        val allIpeaks = (tempZones + volZones).map { it.ipeakRaw }.filter { it != 0 }
                        val ipeakShift = if (allIpeaks.isNotEmpty() &&
                            allIpeaks.all { (it and 0x0FFF) == 0 && (it ushr 12) > 0 }
                        ) {
                            12
                        } else {
                            0
                        }

                        monitor = AmpMonitorProfile(
                            id = "awinic:$sourcePath:mon:$i",
                            sourcePath = sourcePath,
                            sectionIndex = i,
                            chipIndex = devIndex,
                            chipType = chipType,
                            monitorTimeMs = monitorTime,
                            monitorEnabled = (enableFlag and (1 shl 0)) != 0,
                            logicOr = (enableFlag and (1 shl 1)) != 0,
                            ipeakEnabled = (enableFlag and (1 shl 2)) != 0,
                            gainEnabled = (enableFlag and (1 shl 3)) != 0,
                            vmaxEnabled = (enableFlag and (1 shl 4)) != 0,
                            tempEnabled = (enableFlag and (1 shl 5)) != 0,
                            volEnabled = (enableFlag and (1 shl 6)) != 0,
                            enableFlagRaw = enableFlag,
                            gainStepDb = GAIN_STEP_DB,
                            ipeakShift = ipeakShift,
                            tempZones = tempZones,
                            volZones = volZones,
                        )
                    }
                }
            }

            sections += AcfSectionParsed(
                index = i,
                ddtOffset = eOff,
                entryType = entryType,
                devName = devName,
                devIndex = devIndex,
                devBus = devBus,
                devAddr = devAddr,
                devProfileId = devProfileId,
                profileName = profileName,
                dataType = dataType,
                dataSize = dataSize,
                dataOffset = dataOffset,
                storedCrc8 = storedCrc,
                computedCrc8 = computedCrc,
                crc8Valid = crcOk,
                chipType = chipType,
                storedSum32 = storedSum32,
                computedSum32 = computedSum32,
                sum32Valid = sum32Valid,
                registers = regs,
                monitor = monitor,
                tempTableOffset = tempTableOff,
                volTableOffset = volTableOff,
                tempEntrySize = tempEntrySz,
                volEntrySize = volEntrySz,
                sktune = sktune,
                subRegBinOffset = subRegBinOff,
                subRegBinSize = subRegBinSz,
            )
        }

        return AcfContainerParsed(
            magic = magic,
            project = project,
            custom = custom,
            version = version,
            headerVersion = hdrVersion,
            acfVersion = acfVersion,
            ddtSize = ddtSize,
            ddtCount = ddtCount,
            ddtOffset = ddtOffset,
            entrySize = entrySize,
            sections = sections,
        )
    }

    fun verify(bytes: ByteArray): AwinicVerifyResult {
        if (bytes.size < HEADER_SIZE) {
            return AwinicVerifyResult(ok = false, error = "Awinic ACF too small (${bytes.size} B < $HEADER_SIZE B)")
        }
        val magic = readU32Le(bytes, 0)
        if (magic != ACF_MAGIC) {
            return AwinicVerifyResult(ok = false, error = "Invalid Awinic ACF magic: 0x${magic.toUInt().toString(16)}")
        }
        val parsed = parse(bytes)
            ?: return AwinicVerifyResult(ok = false, error = "Malformed Awinic ACF header or section bounds")
        val badCrc = parsed.sections.filterNot { it.crc8Valid }
        val badSum = parsed.sections.filter { it.sum32Valid == false }
        if (badCrc.isNotEmpty() || badSum.isNotEmpty()) {
            val parts = mutableListOf<String>()
            if (badCrc.isNotEmpty()) {
                parts += "CRC-8 mismatch in sections ${badCrc.joinToString(",") { it.index.toString() }}"
            }
            if (badSum.isNotEmpty()) {
                parts += "sum32 mismatch in sections ${badSum.joinToString(",") { it.index.toString() }}"
            }
            return AwinicVerifyResult(
                ok = false,
                version = parsed.acfVersion,
                allChecksumsValid = false,
                error = parts.joinToString("; "),
            )
        }
        return AwinicVerifyResult(
            ok = true,
            version = parsed.acfVersion,
            allChecksumsValid = true,
        )
    }

    fun applyOperations(
        stockBytes: ByteArray,
        ops: List<AmpBinaryOperation>,
    ): AmpBinaryApplyOutcome {
        val parsed = parse(stockBytes)
            ?: return AmpBinaryApplyOutcome.Failed("Failed to parse Awinic ACF container")
        val patched = stockBytes.copyOf()
        val touchedSections = LinkedHashSet<Int>()
        var appliedCount = 0

        for (op in ops) {
            if (!op.enabled) continue
            when (op.kind) {
                AmpBinaryOpKind.SET_BITFIELD -> {
                    val value = op.intValue ?: continue
                    val m = BITFIELD_KEY_REGEX.matchEntire(op.key.trim()) ?: continue
                    val secIdx = m.groupValues[1].toIntOrNull() ?: continue
                    val regAddr = m.groupValues[2].toIntOrNull(16) ?: continue
                    val bitStart = m.groupValues[3].toIntOrNull() ?: continue
                    val bitLen = m.groupValues[4].toIntOrNull() ?: continue
                    if (bitStart !in 0..15 || bitLen !in 1..16 || bitStart + bitLen > 16) continue
                    val sec = parsed.sections.firstOrNull { it.index == secIdx } ?: continue
                    val reg = sec.registers.firstOrNull { it.address == regAddr } ?: continue
                    val mask = ((1 shl bitLen) - 1) shl bitStart
                    val cur = readU16Le(patched, reg.fileOffset + 2)
                    val next = (cur and mask.inv()) or (((value.toInt() and ((1 shl bitLen) - 1)) shl bitStart))
                    if (next != cur) {
                        writeU16Le(patched, reg.fileOffset + 2, next)
                        touchedSections += secIdx
                        appliedCount++
                    }
                }
                AmpBinaryOpKind.SET_REGISTER -> {
                    val value = op.intValue ?: continue
                    val m = REGISTER_KEY_REGEX.matchEntire(op.key.trim()) ?: continue
                    val secIdx = m.groupValues[1].toIntOrNull() ?: continue
                    val regAddr = m.groupValues[2].toIntOrNull(16) ?: continue
                    val sec = parsed.sections.firstOrNull { it.index == secIdx } ?: continue
                    val reg = sec.registers.firstOrNull { it.address == regAddr } ?: continue
                    val cur = readU16Le(patched, reg.fileOffset + 2)
                    val next = value.toInt() and 0xFFFF
                    if (next != cur) {
                        writeU16Le(patched, reg.fileOffset + 2, next)
                        touchedSections += secIdx
                        appliedCount++
                    }
                }
                AmpBinaryOpKind.SET_MONITOR_TABLE -> {
                    val value = op.intValue ?: continue
                    val flagMatch = MONITOR_FLAG_REGEX.matchEntire(op.key.trim())
                    if (flagMatch != null) {
                        val secIdx = flagMatch.groupValues[1].toIntOrNull() ?: continue
                        val bit = flagMatch.groupValues[2].toIntOrNull() ?: continue
                        if (bit !in 0..6) continue
                        val sec = parsed.sections.firstOrNull { it.index == secIdx } ?: continue
                        if (sec.dataType != SEC_TYPE_MONITOR || sec.dataSize < MONITOR_HDR_V011_SIZE) continue
                        val cur = readU32Le(patched, sec.dataOffset + 36)
                        val mask = 1 shl bit
                        val next = if (value != 0L) (cur or mask) else (cur and mask.inv())
                        if (next != cur) {
                            writeU32Le(patched, sec.dataOffset + 36, next)
                            touchedSections += secIdx
                            appliedCount++
                        }
                        continue
                    }
                    val zoneMatch = MONITOR_ZONE_REGEX.matchEntire(op.key.trim()) ?: continue
                    val secIdx = zoneMatch.groupValues[1].toIntOrNull() ?: continue
                    val isTemp = zoneMatch.groupValues[2] == "temp"
                    val zoneIdx = zoneMatch.groupValues[3].toIntOrNull() ?: continue
                    val field = zoneMatch.groupValues[4]
                    val sec = parsed.sections.firstOrNull { it.index == secIdx } ?: continue
                    if (sec.dataType != SEC_TYPE_MONITOR || sec.dataSize < MONITOR_HDR_V011_SIZE) continue
                    val zonesCount = if (isTemp) sec.monitor?.tempZones?.size ?: 0 else sec.monitor?.volZones?.size ?: 0
                    if (zoneIdx !in 0 until zonesCount) continue
                    val tableRel = if (isTemp) sec.tempTableOffset else sec.volTableOffset
                    val entrySz = if (isTemp) sec.tempEntrySize else sec.volEntrySize
                    val zOff = sec.dataOffset + tableRel + zoneIdx * entrySz
                    if (zOff + 12 > sec.dataOffset + sec.dataSize) continue
                    val changed = when (field) {
                        "min" -> {
                            val cur = readS16Le(patched, zOff)
                            val next = value.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            if (next != cur) { writeU16Le(patched, zOff, next); true } else false
                        }
                        "max" -> {
                            val cur = readS16Le(patched, zOff + 2)
                            val next = value.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            if (next != cur) { writeU16Le(patched, zOff + 2, next); true } else false
                        }
                        "ipeak" -> {
                            val cur = readU16Le(patched, zOff + 4)
                            val next = value.toInt() and 0xFFFF
                            if (next != cur) { writeU16Le(patched, zOff + 4, next); true } else false
                        }
                        "gain" -> {
                            val cur = readU16Le(patched, zOff + 6)
                            val next = value.toInt() and 0xFFFF
                            if (next != cur) { writeU16Le(patched, zOff + 6, next); true } else false
                        }
                        "vmax" -> {
                            val cur = readU32Le(patched, zOff + 8)
                            val next = value.toInt()
                            if (next != cur) { writeU32Le(patched, zOff + 8, next); true } else false
                        }
                        else -> false
                    }
                    if (changed) {
                        touchedSections += secIdx
                        appliedCount++
                    }
                }
                AmpBinaryOpKind.SET_COEFF_BLOCK, AmpBinaryOpKind.SET_DSP_PARAM -> {
                    val secIdx = op.key.trim().split(':').getOrNull(1)?.toIntOrNull() ?: continue
                    val sec = parsed.sections.firstOrNull { it.index == secIdx } ?: continue
                    val sk = sec.sktune ?: continue
                    if (AwinicSktuneCodec.applyOperation(patched, sec.dataOffset, sec.dataSize, sk, op)) {
                        touchedSections += secIdx
                        appliedCount++
                    }
                }
            }
        }

        if (touchedSections.isEmpty()) {
            return AmpBinaryApplyOutcome.Applied(patchedBytes = stockBytes, modified = false)
        }

        for (secIdx in touchedSections) {
            val sec = parsed.sections.first { it.index == secIdx }
            if (sec.dataType == SEC_TYPE_MULTIBIN && sec.subRegBinSize >= BIN_HEADER_SIZE) {
                val subSum = sum32Body(patched, sec.subRegBinOffset, sec.subRegBinSize)
                writeU32Le(patched, sec.subRegBinOffset, subSum)
            }
            if (sec.dataType == SEC_TYPE_HDR_REG || sec.dataType == SEC_TYPE_MONITOR || sec.dataType == SEC_TYPE_MULTIBIN) {
                val sum = sum32Body(patched, sec.dataOffset, sec.dataSize)
                writeU32Le(patched, sec.dataOffset, sum)
            }
            val crc8 = crc8Maxim(patched, sec.dataOffset, sec.dataSize)
            writeU32Le(patched, sec.ddtOffset + 40, crc8)
        }

        val verification = verify(patched)
        if (!verification.ok) {
            return AmpBinaryApplyOutcome.Failed("Post-patch Awinic ACF verification failed: ${verification.error}")
        }

        return AmpBinaryApplyOutcome.Applied(
            patchedBytes = patched,
            modified = true,
            summaryDiff = "Awinic ACF: applied $appliedCount edit(s) across ${touchedSections.size} section(s)",
        )
    }

    private fun parseRegPairs(bytes: ByteArray, startOffset: Int, lengthBytes: Int): List<AcfRegEntry> {
        val count = lengthBytes / 4
        if (count <= 0) return emptyList()
        val out = ArrayList<AcfRegEntry>(count)
        for (i in 0 until count) {
            val off = startOffset + i * 4
            if (off + 4 > bytes.size) break
            out += AcfRegEntry(
                address = readU16Le(bytes, off),
                value = readU16Le(bytes, off + 2),
                fileOffset = off,
            )
        }
        return out
    }

    private fun parseMonitorZones(
        bytes: ByteArray,
        secOffset: Int,
        secSize: Int,
        tableRelOffset: Int,
        count: Int,
        entrySize: Int,
    ): List<AmpMonitorZone> {
        if (count <= 0 || tableRelOffset < 0 || entrySize < 12) return emptyList()
        val out = ArrayList<AmpMonitorZone>(count)
        for (i in 0 until count) {
            val rel = tableRelOffset + i * entrySize
            if (rel + 12 > secSize) break
            val off = secOffset + rel
            val minVal = readS16Le(bytes, off)
            val maxVal = readS16Le(bytes, off + 2)
            val ipeakRaw = readU16Le(bytes, off + 4)
            val gainRaw = readU16Le(bytes, off + 6)
            val vmaxRaw = readU32Le(bytes, off + 8)
            out += AmpMonitorZone(
                index = i,
                minVal = minVal,
                maxVal = maxVal,
                ipeakRaw = ipeakRaw,
                gainRaw = gainRaw,
                vmaxRaw = vmaxRaw,
                gainDb = -(gainRaw * GAIN_STEP_DB),
                vmaxDb = vmaxRaw / VMAX_Q20_SCALE,
            )
        }
        return out
    }

    fun crc8Maxim(bytes: ByteArray, offset: Int, length: Int): Int {
        var crc = 0
        val end = (offset + length).coerceAtMost(bytes.size)
        for (i in offset until end) {
            crc = crc xor (bytes[i].toInt() and 0xFF)
            for (b in 0 until 8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor 0x8C else crc ushr 1
            }
        }
        return crc and 0xFF
    }

    fun sum32Body(bytes: ByteArray, sectionOffset: Int, sectionSize: Int): Int {
        var sum = 0L
        val end = (sectionOffset + sectionSize).coerceAtMost(bytes.size)
        for (i in (sectionOffset + 4) until end) {
            sum += (bytes[i].toInt() and 0xFF).toLong()
        }
        return (sum and 0xFFFF_FFFFL).toInt()
    }

    private fun readFixedAscii(bytes: ByteArray, off: Int, len: Int): String {
        val end = (off + len).coerceAtMost(bytes.size)
        var nul = end
        for (i in off until end) {
            val b = bytes[i].toInt() and 0xFF
            if (b < 0x20 || b > 0x7E) {
                nul = i
                break
            }
        }
        return if (nul <= off) "" else String(bytes, off, nul - off, Charsets.US_ASCII)
    }

    private fun readU16Le(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)

    private fun readS16Le(bytes: ByteArray, off: Int): Int = readU16Le(bytes, off).toShort().toInt()

    private fun readU32Le(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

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

    private val BITFIELD_KEY_REGEX = Regex("""^@(\d+):reg=0x([0-9a-fA-F]+):bit=(\d+):len=(\d+)$""")
    private val REGISTER_KEY_REGEX = Regex("""^@(\d+):reg=0x([0-9a-fA-F]+)$""")
    private val MONITOR_FLAG_REGEX = Regex("""^@(\d+):flag:(\d+)$""")
    private val MONITOR_ZONE_REGEX = Regex("""^@(\d+):zone:(temp|vol):(\d+):(min|max|ipeak|gain|vmax)$""")
}
