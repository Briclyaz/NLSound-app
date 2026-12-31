package com.nlsound.app.core.telemetry

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Lightweight, privacy-first uncaught exception recorder backed by a single local JSON file.
 *
 * - Never performs network I/O inside `uncaughtException()` (writes <2 KB synchronously to `filesDir`).
 * - Dispatches the recorded `app_crashed` event on the next launch only if telemetry is enabled & configured.
 * - Keeps `lastScreen` strictly in memory as a crash breadcrumb (never emits screen-view clickstream events).
 */
object TelemetryCrashReporter {

    internal const val PENDING_CRASH_FILE_NAME = "telemetry_pending_crash.json"

    private val json = Json { ignoreUnknownKeys = true }
    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())
    private val installed = AtomicBoolean(false)
    private val lastScreenRef = AtomicReference<String?>(null)

    fun recordScreen(screenName: String) {
        val clean = screenName.trim().take(48)
        if (clean.isNotEmpty()) {
            lastScreenRef.set(clean)
        }
    }

    fun lastScreen(): String? = lastScreenRef.get()

    fun install(
        filesDir: File,
        appVersion: String,
        appBuildNumber: String,
    ) {
        if (!installed.compareAndSet(false, true)) return
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val _ = runCatching {
                writePendingCrash(
                    filesDir = filesDir,
                    throwable = throwable,
                    threadName = thread.name,
                    appVersion = appVersion,
                    appBuildNumber = appBuildNumber,
                )
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    internal fun writePendingCrash(
        filesDir: File,
        throwable: Throwable,
        threadName: String,
        appVersion: String,
        appBuildNumber: String,
    ) {
        val props = TelemetrySanitizer.extractCrashProps(
            throwable = throwable,
            threadName = threadName,
            lastScreen = lastScreenRef.get(),
            appVersion = appVersion,
            appBuildNumber = appBuildNumber,
        )
        if (!filesDir.exists()) filesDir.mkdirs()
        val outFile = File(filesDir, PENDING_CRASH_FILE_NAME)
        outFile.writeText(json.encodeToString(mapSerializer, props), Charsets.UTF_8)
    }

    fun dispatchPendingCrashIfAny(
        filesDir: File,
        tracker: TelemetryTracker,
    ): Boolean {
        val crashFile = File(filesDir, PENDING_CRASH_FILE_NAME)
        if (!crashFile.isFile) return false
        if (!tracker.isEnabled || !tracker.isConfigured) {
            val _ = runCatching { crashFile.delete() }
            return false
        }
        val props = runCatching {
            val raw = crashFile.readText(Charsets.UTF_8)
            json.decodeFromString(mapSerializer, raw)
        }.getOrNull()
        val _ = runCatching { crashFile.delete() }
        if (props.isNullOrEmpty()) return false
        tracker.track("app_crashed", props, immediate = true)
        return true
    }
}
