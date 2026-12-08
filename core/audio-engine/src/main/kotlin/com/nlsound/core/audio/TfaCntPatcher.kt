package com.nlsound.core.audio

import java.util.zip.CRC32

/**
 * Binary patcher for NXP / Goodix TFA98xx DSP container files (tfa*.cnt).
 */
object TfaCntPatcher {

    data class Result(
        val patchedBytes: ByteArray,
        val modified: Boolean,
        val replacements: Int,
        val newCrc32Hex: String? = null,
    )

    fun patch(original: ByteArray, anaVolume: Int): Result {
        if (original.size <= 14) {
            return Result(original, modified = false, replacements = 0)
        }
        if (original[0] != 'P'.code.toByte() ||
            original[1] != 'M'.code.toByte() ||
            original[2] != '3'.code.toByte()
        ) {
            return Result(original, modified = false, replacements = 0)
        }

        val targetByte = (anaVolume and 0xFF).toByte()
        val patched = original.copyOf()
        var replacements = 0

        var i = 0
        while (i <= patched.size - 4) {
            if (patched[i] == 0x07.toByte() &&
                patched[i + 1] == 0x00.toByte() &&
                patched[i + 2] == 0x63.toByte() &&
                (patched[i + 3] == 0x5F.toByte() || patched[i + 3] == 0x61.toByte())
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
        crc.update(patched, 14, patched.size - 14)
        val crcValue = crc.value

        patched[10] = (crcValue and 0xFF).toByte()
        patched[11] = ((crcValue ushr 8) and 0xFF).toByte()
        patched[12] = ((crcValue ushr 16) and 0xFF).toByte()
        patched[13] = ((crcValue ushr 24) and 0xFF).toByte()

        return Result(
            patchedBytes = patched,
            modified = true,
            replacements = replacements,
            newCrc32Hex = "%08x".format(crcValue),
        )
    }
}
