package com.nlsound.core.audio

/**
 * Pure-Kotlin ALSA tinymix output parser & verifier.
 * Extracts real hardware control types, INT min..max bounds, ENUM allowed option lists,
 * and current values directly from `tinymix -t contents` / `tinymix contents`.
 */
object TinymixParser {

    private val CONTROL_LINE_REGEX = Regex("""^([0-9]+)[ \t]+(INT|BOOL|ENUM|BYTE)""")
    private val RANGE_REGEX = Regex("""\(range\s*(-?[0-9]+)\s*->\s*(-?[0-9]+)\)""", RegexOption.IGNORE_CASE)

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
    ): TinymixCheckReport {
        val controls = parseControls(contentsLines).associateBy { it.name }
        val rows = expectedRules.map { rule ->
            val ctrl = rule.control.trim()
            val expected = rule.value.trim()
            val found = controls[ctrl]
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

                    AlsaControlType.INT, AlsaControlType.BYTE -> {
                        val expNorm = normalizeIntList(expected)
                        val actNorm = normalizeIntList(found.currentValue)
                        val status = if (expNorm == actNorm) {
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
