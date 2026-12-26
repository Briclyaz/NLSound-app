package com.nlsound.app.core.telemetry

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Network transport abstraction for sending JSON event batches to Aptabase.
 */
fun interface AptabaseTransport {
    suspend fun sendBatch(endpointUrl: String, appKey: String, payloadJson: String): Boolean
}

class HttpUrlConnectionAptabaseTransport(
    private val userAgent: String,
    private val isDebug: Boolean,
    private val connectTimeoutMs: Int = DEFAULT_TIMEOUT_MS,
    private val readTimeoutMs: Int = DEFAULT_TIMEOUT_MS,
) : AptabaseTransport {

    override suspend fun sendBatch(
        endpointUrl: String,
        appKey: String,
        payloadJson: String,
    ): Boolean = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(endpointUrl)
            connection = (url.openConnection() as? HttpURLConnection) ?: return@withContext false
            connection.apply {
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("App-Key", appKey)
                setRequestProperty("User-Agent", userAgent)
            }

            val bytes = payloadJson.toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { out ->
                out.write(bytes)
                out.flush()
            }

            val code = connection.responseCode
            if (code in 200..299) {
                try {
                    connection.inputStream?.close()
                } catch (_: Throwable) {
                }
                true
            } else {
                val errBody = try {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                } catch (_: Throwable) {
                    ""
                }
                if (isDebug) {
                    try {
                        Log.w(TAG, "Aptabase rejected batch (HTTP $code): ${errBody.take(256)}")
                    } catch (_: Throwable) {
                    }
                }
                false
            }
        } catch (t: Throwable) {
            if (isDebug) {
                try {
                    Log.d(TAG, "Aptabase batch delivery skipped: ${t.javaClass.simpleName}: ${t.message}")
                } catch (_: Throwable) {
                }
            }
            false
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val TAG = "AptabaseTelemetry"
        private const val DEFAULT_TIMEOUT_MS = 5_000
    }
}
