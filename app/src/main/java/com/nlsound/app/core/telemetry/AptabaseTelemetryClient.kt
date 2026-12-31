package com.nlsound.app.core.telemetry

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.time.Instant
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Privacy-first telemetry tracker contract used across the application.
 */
interface TelemetryTracker {
    val isConfigured: Boolean
    val isEnabled: Boolean

    fun setEnabled(enabled: Boolean)
    fun track(eventName: String, props: Map<String, Any?> = emptyMap(), immediate: Boolean = false)
    fun buildPreviewJson(eventName: String, props: Map<String, Any?> = emptyMap()): String
    fun flush()
    suspend fun flushAndAwait(timeoutMs: Long = DEFAULT_AWAIT_FLUSH_TIMEOUT_MS)

    companion object {
        const val DEFAULT_AWAIT_FLUSH_TIMEOUT_MS = 1_500L
    }
}

/**
 * Native Kotlin Aptabase telemetry client using the official `/api/v0/events` batch API.
 *
 * - Zero PII: only anonymous session IDs (`<epochSeconds><8 random digits>`) rotated after 1h idle.
 * - Bounded in-memory queue (max [MAX_QUEUE_SIZE]) with 25-event batching per Aptabase server limit.
 * - Strictly fail-silent: network or serialization issues can never affect app stability or UI.
 * - Instant runtime opt-out: calling [setEnabled]`(false)` clears pending events immediately.
 */
class AptabaseTelemetryClient(
    private val config: AptabaseConfig,
    private val environment: AptabaseEnvironment,
    private val transport: AptabaseTransport,
    initialEnabled: Boolean = true,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val flushDebounceMs: Long = DEFAULT_FLUSH_DEBOUNCE_MS,
) : TelemetryTracker {

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val json = Json { encodeDefaults = true }
    private val prettyJson = Json { encodeDefaults = true; prettyPrint = true }
    private val batchSerializer = ListSerializer(AptabaseEventPayload.serializer())
    private val random = SecureRandom()

    private val enabledFlag = AtomicBoolean(initialEnabled)
    private val queueLock = Any()
    private val queue = ArrayDeque<AptabaseEventPayload>()
    private val flushMutex = Mutex()

    private var sessionId: String? = null
    private var lastEventAtMs: Long = 0L
    private var scheduledFlushJob: Job? = null

    override val isConfigured: Boolean
        get() = config.isConfigured

    override val isEnabled: Boolean
        get() = enabledFlag.get()

    override fun setEnabled(enabled: Boolean) {
        enabledFlag.set(enabled)
        if (!enabled) {
            synchronized(queueLock) {
                queue.clear()
                scheduledFlushJob?.cancel()
                scheduledFlushJob = null
            }
        }
    }

    override fun track(eventName: String, props: Map<String, Any?>, immediate: Boolean) {
        if (!config.isConfigured || !enabledFlag.get()) return
        val cleanName = eventName.trim().take(MAX_EVENT_NAME_LENGTH)
        if (cleanName.isEmpty()) return

        val nowMs = clockMs()
        val payload = synchronized(queueLock) {
            val activeSession = resolveSessionIdLocked(nowMs)
            AptabaseEventPayload(
                timestamp = Instant.ofEpochMilli(nowMs).toString(),
                sessionId = activeSession,
                eventName = cleanName,
                systemProps = environment.toSystemProps(),
                props = AptabasePropsSanitizer.sanitize(props),
            )
        }

        val shouldFlushImmediately = synchronized(queueLock) {
            if (!enabledFlag.get()) return
            while (queue.size >= MAX_QUEUE_SIZE) {
                queue.removeFirst()
            }
            queue.addLast(payload)
            immediate || queue.size >= AUTO_FLUSH_THRESHOLD
        }

        if (shouldFlushImmediately) {
            flush()
        } else {
            scheduleDebouncedFlush()
        }
    }

    override fun buildPreviewJson(eventName: String, props: Map<String, Any?>): String {
        val cleanName = eventName.trim().take(MAX_EVENT_NAME_LENGTH).ifEmpty { "environment_bootstrapped" }
        val preview = AptabaseEventPayload(
            timestamp = Instant.ofEpochMilli(clockMs()).toString(),
            sessionId = "<anonymous-1h-session>",
            eventName = cleanName,
            systemProps = environment.toSystemProps(),
            props = AptabasePropsSanitizer.sanitize(props),
        )
        return prettyJson.encodeToString(AptabaseEventPayload.serializer(), preview)
    }

    override fun flush() {
        if (!config.isConfigured || !enabledFlag.get()) return
        synchronized(queueLock) {
            scheduledFlushJob?.cancel()
            scheduledFlushJob = null
        }
        scope.launch {
            flushSuspending()
        }
    }

    override suspend fun flushAndAwait(timeoutMs: Long) {
        if (!config.isConfigured || !enabledFlag.get()) return
        synchronized(queueLock) {
            scheduledFlushJob?.cancel()
            scheduledFlushJob = null
        }
        val _ = withTimeoutOrNull(timeoutMs) {
            flushSuspending()
        }
    }

    /**
     * Drains the pending queue in batches of up to [MAX_BATCH_SIZE].
     * Exposed as `internal` so unit tests can await completion deterministically.
     */
    internal suspend fun flushSuspending() {
        val endpoint = config.endpointUrl ?: return
        if (!enabledFlag.get()) return

        flushMutex.withLock {
            while (enabledFlag.get()) {
                val batch = synchronized(queueLock) {
                    if (queue.isEmpty()) {
                        emptyList()
                    } else {
                        val count = minOf(queue.size, MAX_BATCH_SIZE)
                        List(count) { queue.removeFirst() }
                    }
                }
                if (batch.isEmpty()) break

                val body = try {
                    json.encodeToString(batchSerializer, batch)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    try {
                        Log.w(TAG, "Aptabase batch serialization failed: ${t.javaClass.simpleName}: ${t.message}")
                    } catch (_: Throwable) {
                    }
                    continue
                }
                val delivered = try {
                    transport.sendBatch(endpoint, config.normalizedAppKey, body)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    false
                }

                if (!delivered) {
                    requeueFront(batch)
                    break
                }
            }
        }
    }

    private fun requeueFront(failedBatch: List<AptabaseEventPayload>) {
        if (!enabledFlag.get()) return
        synchronized(queueLock) {
            for (i in failedBatch.lastIndex downTo 0) {
                if (queue.size >= MAX_QUEUE_SIZE) break
                queue.addFirst(failedBatch[i])
            }
        }
    }

    private fun scheduleDebouncedFlush() {
        synchronized(queueLock) {
            if (scheduledFlushJob?.isActive == true) return
            scheduledFlushJob = scope.launch {
                if (flushDebounceMs > 0L) {
                    delay(flushDebounceMs)
                }
                flushSuspending()
            }
        }
    }

    private fun resolveSessionIdLocked(nowMs: Long): String {
        val existing = sessionId
        if (existing == null || nowMs - lastEventAtMs > SESSION_TIMEOUT_MS) {
            val epochSeconds = nowMs / 1_000L
            val randomSuffix = random.nextInt(100_000_000)
            sessionId = String.format(Locale.US, "%d%08d", epochSeconds, randomSuffix)
        }
        lastEventAtMs = nowMs
        return sessionId!!
    }

    companion object {
        private const val TAG = "AptabaseTelemetry"
        const val MAX_BATCH_SIZE = 25
        const val MAX_QUEUE_SIZE = 100
        const val AUTO_FLUSH_THRESHOLD = 10
        const val SESSION_TIMEOUT_MS = 60L * 60L * 1_000L
        const val DEFAULT_FLUSH_DEBOUNCE_MS = 5_000L
        private const val MAX_EVENT_NAME_LENGTH = 100
    }
}
