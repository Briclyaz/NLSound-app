package com.nlsound.core.audio

/**
 * Pure-Kotlin ALSA tinymix output parser & verifier.
 * Extracts real hardware control types, INT min..max bounds, ENUM allowed option lists,
 * and current values directly from `tinymix -t contents` / `tinymix contents`.
 */
object TinymixParser {

    private val CONTROL_LINE_REGEX = Regex("""^([0-9]+)[ \t]+(INT|BOOL|ENUM|BYTE)""")
    private val RANGE_REGEX = Regex("""\((?:ds)?range\s*(-?[0-9]+)\s*->\s*(-?[0-9]+)\)""", RegexOption.IGNORE_CASE)

    private const val ACCESS_WRITE = 1 shl 1
    private const val ACCESS_VOLATILE = 1 shl 2
    private const val ACCESS_TLV_WRITE = 1 shl 5
    private const val ACCESS_INACTIVE = 1 shl 8
    private const val ACCESS_LOCK = 1 shl 9

    /**
     * Parses 10-column TSV output from `libalsa_pcm_probe.so --ctl`:
     * `numid\ttype\tcount\taccess_hex\tname\tcurrent_value\tmin\tmax\tenum_options\ttlv`
     */
    fun parseKernelCtlTsv(lines: List<String>): List<AlsaControlInfo> {
        val result = ArrayList<AlsaControlInfo>(lines.size)
        for (raw in lines) {
            if (raw.isBlank()) continue
            val parts = raw.split('\t')
            if (parts.size < 5) continue

            val id = parts[0].trim().toIntOrNull() ?: -1
            val typeStr = parts[1].trim().uppercase()
            val type = when (typeStr) {
                "INT", "INT64" -> AlsaControlType.INT
                "BOOL" -> AlsaControlType.BOOL
                "ENUM" -> AlsaControlType.ENUM
                "BYTE" -> AlsaControlType.BYTE
                else -> AlsaControlType.UNKNOWN
            }
            val valueCount = parts[2].trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
            val accessHex = parts[3].trim().removePrefix("0x").removePrefix("0X")
            val accessFlags = accessHex.toIntOrNull(16) ?: 0
            val name = parts[4].trim()
            if (name.isEmpty()) continue

            val rawVal = parts.getOrNull(5)?.trim().orEmpty()
            val minInt = parts.getOrNull(6)?.trim()?.toLongOrNull()
                ?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt()
            val maxInt = parts.getOrNull(7)?.trim()?.toLongOrNull()
                ?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt()
            val enumOptions = parts.getOrNull(8)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.split('|')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            var tlvMin: Int? = null
            var tlvStep: Int? = null
            var tlvMax: Int? = null
            var tlvMute = false
            val tlvRaw = parts.getOrNull(9)?.trim().orEmpty()
            if (tlvRaw.isNotEmpty()) {
                val tp = tlvRaw.split(':')
                when (tp.getOrNull(0)) {
                    "SCALE" -> if (tp.size >= 4) {
                        tlvMin = tp[1].toIntOrNull()
                        tlvStep = tp[2].toIntOrNull()
                        tlvMute = tp[3] == "1"
                    }
                    "MINMAX" -> if (tp.size >= 4) {
                        tlvMin = tp[1].toIntOrNull()
                        tlvMax = tp[2].toIntOrNull()
                        tlvMute = tp[3] == "1"
                    }
                }
            }

            val currentValue = when (type) {
                AlsaControlType.BOOL -> when (parseBool(rawVal)) {
                    1 -> "1"
                    0 -> "0"
                    else -> rawVal
                }
                AlsaControlType.INT -> if (rawVal.isEmpty()) "" else normalizeIntList(rawVal)
                AlsaControlType.BYTE -> if (rawVal.isEmpty()) "" else normalizeHexByteList(rawVal)
                AlsaControlType.ENUM, AlsaControlType.UNKNOWN -> rawVal
            }

            result += AlsaControlInfo(
                id = id,
                name = name,
                type = type,
                currentValue = currentValue,
                minInt = minInt,
                maxInt = maxInt,
                enumOptions = enumOptions,
                isWritable = (accessFlags and ACCESS_WRITE) != 0 ||
                    (type == AlsaControlType.BYTE && (accessFlags and ACCESS_TLV_WRITE) != 0),
                isVolatile = (accessFlags and ACCESS_VOLATILE) != 0,
                isInactive = (accessFlags and ACCESS_INACTIVE) != 0,
                isLocked = (accessFlags and ACCESS_LOCK) != 0,
                accessFlags = accessFlags,
                valueCount = valueCount,
                fromKernelIoctl = true,
                tlvMinCentibel = tlvMin,
                tlvStepCentibel = tlvStep,
                tlvMaxCentibel = tlvMax,
                tlvMuteAtMin = tlvMute,
            )
        }
        return result
    }

    fun parseControls(contentsLines: List<String>): List<AlsaControlInfo> {
        val hasDeviceColumnInHeader = contentsLines.any { it.contains("\tdevice\t", ignoreCase = true) }
        val result = mutableListOf<AlsaControlInfo>()
        for (raw in contentsLines) {
            val headerMatch = CONTROL_LINE_REGEX.find(raw) ?: continue
            val id = headerMatch.groupValues[1].toIntOrNull() ?: -1
            val typeStr = headerMatch.groupValues[2]
            val type = when (typeStr) {
                "INT" -> AlsaControlType.INT
                "BOOL" -> AlsaControlType.BOOL
                "ENUM" -> AlsaControlType.ENUM
                "BYTE" -> AlsaControlType.BYTE
                else -> AlsaControlType.UNKNOWN
            }

            var ctrl = ""
            var rawValPart = ""
            var isGluedDeviceValue = false
            val tabParts = raw.split('\t')
            if (tabParts.size >= 4) {
                ctrl = tabParts[3].trim()
                isGluedDeviceValue = hasDeviceColumnInHeader && tabParts.size == 5
                rawValPart = when {
                    tabParts.size >= 6 && tabParts[4].trim().all(Char::isDigit) -> tabParts[5]
                    tabParts.size >= 5 -> tabParts[4]
                    else -> {
                        val m = Regex("""[ ]{2,}""").find(ctrl)
                        if (m != null) {
                            val v = ctrl.substring(m.range.last + 1)
                            ctrl = ctrl.substring(0, m.range.first)
                            v
                        } else {
                            tabParts.last()
                        }
                    }
                }
            } else {
                val m = Regex("""^[0-9]+[ \t]+(INT|BOOL|ENUM|BYTE)[ \t]+[0-9]+[ \t]+(.+)$""").find(raw)
                if (m != null) {
                    val rest = m.groupValues[2]
                    val sep = Regex("""[ ]{2,}""").find(rest)
                    if (sep != null) {
                        ctrl = rest.substring(0, sep.range.first)
                        rawValPart = rest.substring(sep.range.last + 1)
                    }
                }
            }

            ctrl = ctrl.trim()
            if (ctrl.isEmpty()) continue

            rawValPart = stripGluedDevicePrefix(rawValPart, type, isGluedDeviceValue)

            val rangeMatch = RANGE_REGEX.find(rawValPart)
            val minInt = rangeMatch?.groupValues?.get(1)?.toIntOrNull()
            val maxInt = rangeMatch?.groupValues?.get(2)?.toIntOrNull()
            val beforeParen = rawValPart.substringBefore('(').trim()

            when (type) {
                AlsaControlType.ENUM -> {
                    val tokens = beforeParen.split(Regex("[,\\t]+"))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    val cleanOptions = tokens.map { it.removePrefix(">").trim() }.filter { it.isNotEmpty() }
                    val active = tokens.firstOrNull { it.startsWith(">") }?.removePrefix(">")?.trim()
                        ?: if (beforeParen.contains('>')) {
                            beforeParen.substringAfterLast('>').trim().split(Regex("[, ]+")).firstOrNull().orEmpty()
                        } else {
                            cleanOptions.firstOrNull().orEmpty()
                        }
                    result += AlsaControlInfo(
                        id = id,
                        name = ctrl,
                        type = type,
                        currentValue = active,
                        enumOptions = cleanOptions,
                    )
                }

                AlsaControlType.BOOL -> {
                    val b = parseBool(beforeParen)
                    val cur = when (b) {
                        1 -> "1"
                        0 -> "0"
                        else -> beforeParen
                    }
                    result += AlsaControlInfo(
                        id = id,
                        name = ctrl,
                        type = type,
                        currentValue = cur,
                    )
                }

                AlsaControlType.INT, AlsaControlType.BYTE -> {
                    result += AlsaControlInfo(
                        id = id,
                        name = ctrl,
                        type = type,
                        currentValue = normalizeIntList(beforeParen),
                        minInt = minInt,
                        maxInt = maxInt,
                    )
                }

                AlsaControlType.UNKNOWN -> {
                    result += AlsaControlInfo(
                        id = id,
                        name = ctrl,
                        type = type,
                        currentValue = beforeParen,
                    )
                }
            }
        }
        return result
    }

    fun compareTinymixDump(
        cardId: String,
        contentsLines: List<String>,
        expectedRules: List<TinymixRule>,
    ): TinymixCheckReport = compareControls(
        cardId = cardId,
        controls = parseControls(contentsLines),
        expectedRules = expectedRules,
    )

    fun compareControls(
        cardId: String,
        controls: List<AlsaControlInfo>,
        expectedRules: List<TinymixRule>,
    ): TinymixCheckReport {
        val byName = controls.associateBy { it.name }
        val rows = expectedRules.map { rule ->
            val ctrl = rule.control.trim()
            val expected = rule.value.trim()
            val found = byName[ctrl]
            if (expected.isEmpty()) {
                TinymixCheckRow(ctrl, expected, "-", TinymixCheckStatus.INVALID)
            } else if (found == null) {
                TinymixCheckRow(ctrl, expected, "-", TinymixCheckStatus.ABSENT)
            } else {
                when (found.type) {
                    AlsaControlType.BOOL -> {
                        val expB = parseBool(expected)
                        val actB = parseBool(found.currentValue)
                        val status = when {
                            expB == -1 || actB == -1 -> TinymixCheckStatus.INVALID
                            expB == actB -> TinymixCheckStatus.OK
                            else -> TinymixCheckStatus.MISMATCH
                        }
                        TinymixCheckRow(ctrl, expected, found.currentValue, status)
                    }

                    AlsaControlType.ENUM -> {
                        val status = if (expected.equals(found.currentValue, ignoreCase = false)) {
                            TinymixCheckStatus.OK
                        } else {
                            TinymixCheckStatus.MISMATCH
                        }
                        TinymixCheckRow(ctrl, expected, found.currentValue, status)
                    }

                    AlsaControlType.INT -> {
                        val expNorm = normalizeIntList(expected)
                        val actNorm = normalizeIntList(found.currentValue)
                        val status = if (expNorm == actNorm) {
                            TinymixCheckStatus.OK
                        } else {
                            TinymixCheckStatus.MISMATCH
                        }
                        TinymixCheckRow(ctrl, expected, actNorm, status)
                    }

                    AlsaControlType.BYTE -> {
                        val expNorm = normalizeHexByteList(expected)
                        val actNorm = normalizeHexByteList(found.currentValue)
                        val status = if (expNorm.isNotEmpty() && expNorm == actNorm) {
                            TinymixCheckStatus.OK
                        } else {
                            TinymixCheckStatus.MISMATCH
                        }
                        TinymixCheckRow(ctrl, expected, actNorm, status)
                    }

                    AlsaControlType.UNKNOWN -> {
                        val status = if (expected == found.currentValue) {
                            TinymixCheckStatus.OK
                        } else {
                            TinymixCheckStatus.MISMATCH
                        }
                        TinymixCheckRow(ctrl, expected, found.currentValue, status)
                    }
                }
            }
        }
        return TinymixCheckReport(cardId = cardId, rows = rows)
    }

    private fun stripGluedDevicePrefix(
        raw: String,
        type: AlsaControlType,
        hasGluedDeviceColumn: Boolean,
    ): String {
        val trimmed = raw.trim()
        val stripped = if (hasGluedDeviceColumn && trimmed.startsWith("0") && trimmed.length > 1) {
            trimmed.substring(1)
        } else {
            trimmed
        }
        return when (type) {
            AlsaControlType.BOOL -> stripped.replaceFirst(Regex("""^\d+(?=(?:on|off)\b)""", RegexOption.IGNORE_CASE), "")
            AlsaControlType.ENUM -> stripped.replaceFirst(Regex("""^\d+(?=>)"""), "")
            AlsaControlType.INT, AlsaControlType.BYTE -> stripped.replaceFirst(Regex("""^0(?=-)"""), "")
            AlsaControlType.UNKNOWN -> stripped
        }
    }

    fun parseBool(v: String): Int {
        val clean = v.trim().replaceFirst(Regex("""^\d+(?=(?:on|off)\b)""", RegexOption.IGNORE_CASE), "")
        if (clean.contains(',')) {
            val parsed = clean.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map(::parseSingleBool)
            return when {
                parsed.isNotEmpty() && parsed.all { it == 1 } -> 1
                parsed.isNotEmpty() && parsed.all { it == 0 } -> 0
                else -> -1
            }
        }
        return parseSingleBool(clean)
    }

    private fun parseSingleBool(token: String): Int = when {
        token.equals("on", ignoreCase = true) || token == "1" || token.equals("true", ignoreCase = true) -> 1
        token.equals("off", ignoreCase = true) || token == "0" || token.equals("false", ignoreCase = true) -> 0
        else -> -1
    }

    fun normalizeHexByteList(raw: String): String {
        val tokens = raw.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return ""
        return tokens.joinToString(" ") { token ->
            val cleaned = token.removePrefix("0x").removePrefix("0X")
            val byteVal = cleaned.toIntOrNull(16)
            if (byteVal != null && byteVal in 0..0xFF) {
                "%02x".format(byteVal)
            } else {
                token.lowercase()
            }
        }
    }

    fun normalizeIntList(raw: String): String {
        val cleaned = raw.replace(Regex("[^0-9, -]"), "").replace(',', ' ').trim()
        if (cleaned.isEmpty()) return ""
        return cleaned.split(Regex("\\s+")).joinToString(" ") { token ->
            val neg = token.startsWith("-")
            val digits = token.removePrefix("-").trimStart('0').ifEmpty { "0" }
            if (neg && digits != "0") "-$digits" else digits
        }
    }
}
