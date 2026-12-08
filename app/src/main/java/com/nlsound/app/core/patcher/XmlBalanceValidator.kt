package com.nlsound.app.core.patcher

import java.security.MessageDigest

data class XmlValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
)

object XmlBalanceValidator {

    /**
     * Structural XML tag-balance validator tolerant of quirky OEM comments/attributes,
     * while strictly guaranteeing balanced opening/closing tags so vendor audio-hal
     * never receives malformed XML.
     */
    fun validate(xml: String): XmlValidationResult {
        if (xml.isBlank()) {
            return XmlValidationResult(false, "Empty XML content")
        }

        val stack = ArrayDeque<String>()
        var i = 0
        val n = xml.length

        while (i < n) {
            val lt = xml.indexOf('<', i)
            if (lt < 0) break

            // Comment: <!-- ... -->
            if (xml.startsWith("<!--", lt)) {
                val end = xml.indexOf("-->", lt + 4)
                if (end < 0) return XmlValidationResult(false, "Unclosed XML comment")
                i = end + 3
                continue
            }

            // CDATA: <![CDATA[ ... ]]>
            if (xml.startsWith("<![CDATA[", lt)) {
                val end = xml.indexOf("]]>", lt + 9)
                if (end < 0) return XmlValidationResult(false, "Unclosed CDATA section")
                i = end + 3
                continue
            }

            // Processing instruction: <? ... ?>
            if (xml.startsWith("<?", lt)) {
                val end = xml.indexOf("?>", lt + 2)
                if (end < 0) return XmlValidationResult(false, "Unclosed processing instruction")
                i = end + 2
                continue
            }

            // Declaration / DOCTYPE: <! ... >
            if (xml.startsWith("<!", lt)) {
                val end = xml.indexOf('>', lt + 2)
                if (end < 0) return XmlValidationResult(false, "Unclosed XML declaration")
                i = end + 1
                continue
            }

            // Scan to matching '>' respecting quoted attribute values
            var j = lt + 1
            var quote: Char? = null
            while (j < n) {
                val ch = xml[j]
                if (quote != null) {
                    if (ch == quote) quote = null
                } else {
                    when (ch) {
                        '"', '\'' -> quote = ch
                        '>' -> break
                    }
                }
                j++
            }
            if (j >= n) {
                return XmlValidationResult(false, "Unclosed XML tag starting near index $lt")
            }

            val rawInside = xml.substring(lt + 1, j).trim()
            if (rawInside.isEmpty()) {
                return XmlValidationResult(false, "Empty tag <> near index $lt")
            }

            if (rawInside.startsWith("/")) {
                val closeName = extractTagName(rawInside.substring(1))
                if (stack.isEmpty()) {
                    return XmlValidationResult(false, "Unexpected closing tag </$closeName>")
                }
                val expected = stack.removeLast()
                if (expected != closeName) {
                    return XmlValidationResult(
                        false,
                        "Mismatched closing tag </$closeName>, expected </$expected>",
                    )
                }
            } else {
                val selfClosing = rawInside.endsWith("/")
                val openName = extractTagName(rawInside)
                if (openName.isEmpty()) {
                    return XmlValidationResult(false, "Invalid tag name in <$rawInside>")
                }
                if (!selfClosing) {
                    stack.addLast(openName)
                }
            }

            i = j + 1
        }

        if (stack.isNotEmpty()) {
            return XmlValidationResult(
                false,
                "Unclosed XML tag(s): ${stack.joinToString(", ")}",
            )
        }

        return XmlValidationResult(true)
    }

    private fun extractTagName(content: String): String {
        val sb = StringBuilder()
        for (ch in content) {
            if (ch.isWhitespace() || ch == '/' || ch == '>') break
            sb.append(ch)
        }
        return sb.toString()
    }
}

fun ByteArray.sha256Hex(): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(this)
    return digest.joinToString("") { "%02x".format(it) }
}

fun String.sha256Hex(): String = toByteArray(Charsets.UTF_8).sha256Hex()
