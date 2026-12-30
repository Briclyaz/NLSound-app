package com.nlsound.core.audio

import java.util.zip.CRC32

/**
 * Binary patcher for NXP / Goodix TFA98xx DSP container files (tfa*.cnt).
 */
object TfaCntPatcher {

    const val PM3_HEADER_SIZE = 14
    const val CRC_OFFSET = 10
    const val ANA_VOL_MIN = 0
    const val ANA_VOL_MAX = 15
    private const val TFA_ANA_REG_HI: Byte = 0x63
    private const val TFA_ANA_TAG_0: Byte = 0x5F
    private const val TFA_ANA_TAG_1: Byte = 0x61

    data class Result(
        val patchedBytes: ByteArray,
        val modified: Boolean,
        val replacements: Int,
        val newCrc32Hex: String? = null,
    )

    fun patch(original: ByteArray, anaVolume: Int): Result {
        if (original.size <= PM3_HEADER_SIZE) {
            return Result(original, modified = false, replacements = 0)
        }
        if (original[0] != 'P'.code.toByte() ||
            original[1] != 'M'.code.toByte() ||
            original[2] != '3'.code.toByte()
        ) {
            return Result(original, modified = false, replacements = 0)
        }

        val targetByte = anaVolume.coerceIn(ANA_VOL_MIN, ANA_VOL_MAX).toByte()
        val patched = original.copyOf()
        var replacements = 0

        // Never scan or modify the 14-byte PM3 header / CRC region.
        var i = PM3_HEADER_SIZE
        while (i <= patched.size - 4) {
            val currentVal = patched[i].toInt() and 0xFF
            if (currentVal in ANA_VOL_MIN..ANA_VOL_MAX &&
                patched[i + 1] == 0x00.toByte() &&
                patched[i + 2] == TFA_ANA_REG_HI &&
                (patched[i + 3] == TFA_ANA_TAG_0 || patched[i + 3] == TFA_ANA_TAG_1)
            ) {
                if (patched[i] != targetByte) {
                    patched[i] = targetByte
                    replacements++
                }
                i += 4
            } else {
                i++
            }
        }

        if (replacements == 0) {
            return Result(original, modified = false, replacements = 0)
        }

        val crc = CRC32()
        crc.update(patched, PM3_HEADER_SIZE, patched.size - PM3_HEADER_SIZE)
        val crcValue = crc.value

        patched[CRC_OFFSET] = (crcValue and 0xFF).toByte()
        patched[CRC_OFFSET + 1] = ((crcValue ushr 8) and 0xFF).toByte()
        patched[CRC_OFFSET + 2] = ((crcValue ushr 16) and 0xFF).toByte()
        patched[CRC_OFFSET + 3] = ((crcValue ushr 24) and 0xFF).toByte()

        return Result(
            patchedBytes = patched,
            modified = true,
            replacements = replacements,
            newCrc32Hex = crcValue.toUInt().toHexString(),
        )
    }
}
