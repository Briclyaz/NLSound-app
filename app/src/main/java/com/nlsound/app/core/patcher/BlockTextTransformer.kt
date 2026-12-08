package com.nlsound.app.core.patcher

/**
 * Format-preserving block transformation utilities for Android XML and brace-delimited .conf files.
 * Keeps original formatting, indentation, and vendor comments intact while cleanly scoping edits.
 */
object BlockTextTransformer {

    /**
     * Transforms every block matching startPattern..endPattern (line-based, inclusive).
     */
    fun transformLineRangeBlocks(
        text: String,
        startRegex: Regex,
        endRegex: Regex,
        transformBlock: (String) -> String,
    ): String {
        val lines = text.lines()
        val out = StringBuilder(text.length + 128)
        var inBlock = false
        val blockLines = mutableListOf<String>()

        for (idx in lines.indices) {
            val line = lines[idx]
            if (!inBlock) {
                if (startRegex.containsMatchIn(line)) {
                    if (endRegex.containsMatchIn(line)) {
                        val transformed = transformBlock(line)
                        out.append(transformed)
                        if (idx < lines.lastIndex) out.append('\n')
                    } else {
                        inBlock = true
                        blockLines.clear()
                        blockLines.add(line)
                    }
                } else {
                    out.append(line)
                    if (idx < lines.lastIndex) out.append('\n')
                }
            } else {
                blockLines.add(line)
                if (endRegex.containsMatchIn(line)) {
                    inBlock = false
                    val transformed = transformBlock(blockLines.joinToString("\n"))
                    out.append(transformed)
                    if (idx < lines.lastIndex) out.append('\n')
                    blockLines.clear()
                }
            }
        }
        if (inBlock && blockLines.isNotEmpty()) {
            out.append(blockLines.joinToString("\n"))
        }
        return out.toString()
    }

    /**
     * Transforms brace-delimited sections (`sectionName { ... }`) in audio_io_policy.conf / audio_effects.conf.
     */
    fun transformBraceSections(
        text: String,
        sectionStartRegex: Regex,
        transformSection: (String) -> String,
    ): String {
        val lines = text.lines()
        val out = mutableListOf<String>()
        var inSection = false
        var depth = 0
        var startDepth = 0
        val buffer = mutableListOf<String>()

        for (line in lines) {
            val opens = line.count { it == '{' }
            val closes = line.count { it == '}' }

            if (!inSection && sectionStartRegex.containsMatchIn(line)) {
                inSection = true
                startDepth = depth
                buffer.clear()
                buffer.add(line)
                depth += opens - closes
                if (depth <= startDepth && opens > 0) {
                    inSection = false
                    val replaced = transformSection(buffer.joinToString("\n"))
                    if (replaced.isNotEmpty()) out.add(replaced)
                    buffer.clear()
                }
                continue
            }

            depth += opens - closes
            if (inSection) {
                buffer.add(line)
                if (depth <= startDepth) {
                    inSection = false
                    val replaced = transformSection(buffer.joinToString("\n"))
                    if (replaced.isNotEmpty()) out.add(replaced)
                    buffer.clear()
                }
            } else {
                out.add(line)
            }
        }
        if (inSection && buffer.isNotEmpty()) {
            out.addAll(buffer)
        }
        return out.joinToString("\n")
    }
}
