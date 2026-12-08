package com.nlsound.app.core.patcher

import kotlin.math.max
import kotlin.math.min

/**
 * Generates compact unified diffs with surrounding context lines for transparent
 * change previews and rollback audit records.
 */
object UnifiedDiffGenerator {

    private enum class Op { EQUAL, DELETE, INSERT }
    private data class Edit(val op: Op, val oldIdx: Int, val newIdx: Int, val line: String)

    fun generate(
        originalText: String,
        patchedText: String,
        filePath: String,
        contextLines: Int = 2,
        maxOutputLines: Int = 400,
    ): String {
        if (originalText == patchedText) return ""

        val oldLines = originalText.lines()
        val newLines = patchedText.lines()

        // Guard against huge files causing O(N*M) memory blowup: strip common prefix/suffix first
        var prefix = 0
        val minLen = min(oldLines.size, newLines.size)
        while (prefix < minLen && oldLines[prefix] == newLines[prefix]) {
            prefix++
        }

        var suffix = 0
        while (suffix < minLen - prefix &&
            oldLines[oldLines.size - 1 - suffix] == newLines[newLines.size - 1 - suffix]
        ) {
            suffix++
        }

        val midOld = oldLines.subList(prefix, oldLines.size - suffix)
        val midNew = newLines.subList(prefix, newLines.size - suffix)

        val edits = if (midOld.size.toLong() * midNew.size.toLong() <= 1_500_000L) {
            computeLcsEdits(midOld, midNew, prefix)
        } else {
            // Fast line-by-line fallback for huge XMLs (>1200 changed lines)
            computeLinearEdits(midOld, midNew, prefix)
        }

        val allEdits = buildList {
            val preStart = max(0, prefix - contextLines)
            for (k in preStart until prefix) {
                add(Edit(Op.EQUAL, k, k, oldLines[k]))
            }
            addAll(edits)
            val sufEnd = min(suffix, contextLines)
            for (k in 0 until sufEnd) {
                val oi = oldLines.size - suffix + k
                val ni = newLines.size - suffix + k
                add(Edit(Op.EQUAL, oi, ni, oldLines[oi]))
            }
        }

        return formatHunks(allEdits, filePath, contextLines, maxOutputLines)
    }

    private fun computeLcsEdits(
        oldSub: List<String>,
        newSub: List<String>,
        offset: Int,
    ): List<Edit> {
        val m = oldSub.size
        val n = newSub.size
        val dp = Array(m + 1) { IntArray(n + 1) }

        for (i in m - 1 downTo 0) {
            val row = dp[i]
            val nextRow = dp[i + 1]
            val oldLine = oldSub[i]
            for (j in n - 1 downTo 0) {
                row[j] = if (oldLine == newSub[j]) {
                    nextRow[j + 1] + 1
                } else {
                    max(nextRow[j], row[j + 1])
                }
            }
        }

        val result = ArrayList<Edit>(m + n)
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                oldSub[i] == newSub[j] -> {
                    result.add(Edit(Op.EQUAL, offset + i, offset + j, oldSub[i]))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result.add(Edit(Op.DELETE, offset + i, offset + j, oldSub[i]))
                    i++
                }
                else -> {
                    result.add(Edit(Op.INSERT, offset + i, offset + j, newSub[j]))
                    j++
                }
            }
        }
        while (i < m) {
            result.add(Edit(Op.DELETE, offset + i, offset + j, oldSub[i]))
            i++
        }
        while (j < n) {
            result.add(Edit(Op.INSERT, offset + i, offset + j, newSub[j]))
            j++
        }
        return result
    }

    private fun computeLinearEdits(
        oldSub: List<String>,
        newSub: List<String>,
        offset: Int,
    ): List<Edit> {
        val result = mutableListOf<Edit>()
        val maxLen = max(oldSub.size, newSub.size)
        for (k in 0 until maxLen) {
            val o = oldSub.getOrNull(k)
            val n = newSub.getOrNull(k)
            when {
                o != null && n != null && o == n -> result.add(Edit(Op.EQUAL, offset + k, offset + k, o))
                else -> {
                    if (o != null) result.add(Edit(Op.DELETE, offset + k, offset + k, o))
                    if (n != null) result.add(Edit(Op.INSERT, offset + k, offset + k, n))
                }
            }
        }
        return result
    }

    private fun formatHunks(
        edits: List<Edit>,
        filePath: String,
        contextLines: Int,
        maxOutputLines: Int,
    ): String {
        val changedIndices = edits.indices.filter { edits[it].op != Op.EQUAL }
        if (changedIndices.isEmpty()) return ""

        val ranges = mutableListOf<IntRange>()
        var start = max(0, changedIndices.first() - contextLines)
        var end = min(edits.lastIndex, changedIndices.first() + contextLines)

        for (idx in changedIndices.drop(1)) {
            val s = max(0, idx - contextLines)
            val e = min(edits.lastIndex, idx + contextLines)
            if (s <= end + 1) {
                end = max(end, e)
            } else {
                ranges.add(start..end)
                start = s
                end = e
            }
        }
        ranges.add(start..end)

        val sb = StringBuilder()
        sb.appendLine("--- a$filePath")
        sb.appendLine("+++ b$filePath")
        var lineCount = 2

        for (range in ranges) {
            val hunk = edits.subList(range.first, range.last + 1)
            val oldStart = (hunk.firstOrNull { it.op != Op.INSERT }?.oldIdx ?: hunk.first().oldIdx) + 1
            val newStart = (hunk.firstOrNull { it.op != Op.DELETE }?.newIdx ?: hunk.first().newIdx) + 1
            val oldCount = hunk.count { it.op != Op.INSERT }
            val newCount = hunk.count { it.op != Op.DELETE }

            sb.appendLine("@@ -$oldStart,$oldCount +$newStart,$newCount @@")
            lineCount++
            for (edit in hunk) {
                if (lineCount >= maxOutputLines) {
                    sb.appendLine("... (diff truncated)")
                    return sb.toString().trimEnd()
                }
                val prefix = when (edit.op) {
                    Op.EQUAL -> " "
                    Op.DELETE -> "-"
                    Op.INSERT -> "+"
                }
                sb.append(prefix).appendLine(edit.line)
                lineCount++
            }
        }
        return sb.toString().trimEnd()
    }
}
