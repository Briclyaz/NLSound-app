package com.nlsound.app.core.telemetry

import java.util.Collections
import java.util.IdentityHashMap

/**
 * Strips file paths, long hashes, and multiline noise from telemetry error/crash metadata
 * so Aptabase receives strictly technical, PII-free diagnostic signals.
 */
object TelemetrySanitizer {

    private val ABS_PATH_REGEX = Regex(
        """(?:/(?:storage|sdcard|data|vendor|odm|system|system_ext|product|mnt|proc|sys|dev|my_[a-z0-9_]+))(?:/[^\s,:;)'"]+)*""",
        RegexOption.IGNORE_CASE,
    )
    private val LONG_HEX_REGEX = Regex("""\b[0-9a-fA-F]{16,}\b""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private const val MAX_TYPE_LEN = 120
    private const val MAX_STACK_LEN = 200
    private const val MAX_THREAD_LEN = 48
    private const val MAX_SCREEN_LEN = 48

    fun sanitizeErrorMessage(raw: String?, maxLen: Int = 160): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw
            .replace(ABS_PATH_REGEX, "<path>")
            .replace(LONG_HEX_REGEX, "<hash>")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .take(maxLen)
        return cleaned.takeIf { it.isNotEmpty() }
    }

    fun extractCrashProps(
        throwable: Throwable,
        threadName: String,
        lastScreen: String?,
        appVersion: String,
        appBuildNumber: String,
    ): Map<String, String> {
        val root = unwrapRootCause(throwable)
        val out = LinkedHashMap<String, String>(10)
        val topType = throwable.javaClass.name.take(MAX_TYPE_LEN)
        val rootType = root.javaClass.name.take(MAX_TYPE_LEN)
        out["exception_type"] = topType
        if (rootType != topType) {
            out["cause_type"] = rootType
        }
        sanitizeErrorMessage(root.message ?: throwable.message)?.let { out["message"] = it }

        val appFrame = findFirstAppFrame(root.stackTrace)
            ?: findFirstAppFrame(throwable.stackTrace)
            ?: root.stackTrace.firstOrNull()
            ?: throwable.stackTrace.firstOrNull()
        appFrame?.let { out["top_frame"] = formatFrame(it).take(MAX_TYPE_LEN) }

        val stackSummary = root.stackTrace
            .take(4)
            .joinToString(" | ") { formatFrame(it) }
            .take(MAX_STACK_LEN)
        if (stackSummary.isNotEmpty()) {
            out["stack_top"] = stackSummary
        }

        val cleanThread = threadName.trim().take(MAX_THREAD_LEN)
        if (cleanThread.isNotEmpty()) {
            out["thread"] = cleanThread
        }
        val cleanScreen = lastScreen?.trim()?.take(MAX_SCREEN_LEN).orEmpty()
        if (cleanScreen.isNotEmpty()) {
            out["screen"] = cleanScreen
        }
        if (appVersion.isNotBlank()) {
            out["crashed_app_version"] = appVersion.trim().take(32)
        }
        if (appBuildNumber.isNotBlank()) {
            out["crashed_app_build"] = appBuildNumber.trim().take(16)
        }
        return out
    }

    private fun unwrapRootCause(throwable: Throwable): Throwable {
        val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var current = throwable
        var depth = 0
        while (depth < 8 && seen.add(current)) {
            val next = current.cause ?: break
            current = next
            depth++
        }
        return current
    }

    private fun findFirstAppFrame(frames: Array<StackTraceElement>): StackTraceElement? =
        frames.firstOrNull {
            it.className.startsWith("com.nlsound.") || it.className.startsWith("com.daxtune.")
        }

    private fun formatFrame(el: StackTraceElement): String {
        val simpleClass = el.className.substringAfterLast('.')
        val location = when {
            !el.fileName.isNullOrBlank() && el.lineNumber > 0 -> "${el.fileName}:${el.lineNumber}"
            !el.fileName.isNullOrBlank() -> el.fileName
            el.lineNumber > 0 -> ":${el.lineNumber}"
            else -> "?"
        }
        return "$simpleClass.${el.methodName}($location)"
    }
}
