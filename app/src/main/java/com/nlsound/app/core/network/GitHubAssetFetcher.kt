package com.nlsound.app.core.network

import com.nlsound.app.core.hardware.AcdbCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Strictly opt-in network helper using standard HttpURLConnection (zero GMS/analytics).
 * Only called when the user explicitly requests pre-patched ACDB download or profile sync.
 */
class GitHubAssetFetcher {

    companion object {
        const val DEFAULT_PROFILES_URL =
            "https://raw.githubusercontent.com/Briclyaz/NLSound-app/main/app/src/main/assets/profiles/device_profiles.json"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_ARCHIVE_BYTES = 16 * 1024 * 1024 // 16 MB safety cap
    }

    suspend fun downloadPrePatchedAcdb(
        deviceCodename: String,
        catalog: AcdbCatalog,
    ): Result<Map<String, ByteArray>> = withContext(Dispatchers.IO) {
        runCatching {
            val urlStr = "${catalog.baseUrl.trimEnd('/')}/$deviceCodename.zip"
            val zipBytes = downloadBytes(urlStr)
            extractSafeZipEntries(zipBytes)
        }
    }

    suspend fun downloadDeviceProfilesJson(
        urlStr: String = DEFAULT_PROFILES_URL,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            downloadBytes(urlStr).toString(Charsets.UTF_8)
        }
    }

    private fun downloadBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "NLSound-Android")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("HTTP $code from $urlStr")
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.isEmpty() || bytes.size > MAX_ARCHIVE_BYTES) {
                error("Unexpected payload size: ${bytes.size} bytes")
            }
            return bytes
        } finally {
            conn.disconnect()
        }
    }

    internal fun extractSafeZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    // Guard against Zip Slip path traversal
                    if (name.isNotBlank() && !name.contains("..")) {
                        out[name] = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        if (out.isEmpty()) error("Archive contained no extractable files")
        return out
    }
}
