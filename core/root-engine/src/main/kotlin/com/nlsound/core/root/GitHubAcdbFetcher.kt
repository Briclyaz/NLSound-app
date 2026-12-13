package com.nlsound.core.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

@Serializable
private data class GitHubContentItem(
    val name: String = "",
    val type: String = "",
    @SerialName("download_url") val downloadUrl: String? = null,
)

/**
 * Dynamically discovers and fetches pre-patched ACDB archives from GitHub without ANY hardcoded
 * device codename catalog inside the APK. Network calls are strictly opt-in / on-demand.
 */
class GitHubAcdbFetcher(
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    companion object {
        private const val API_URL = "https://api.github.com/repos/Briclyaz/NLSound_module_acdb_addon/contents"
        private const val RAW_BASE = "https://raw.githubusercontent.com/Briclyaz/NLSound_module_acdb_addon/main/"
    }

    /**
     * Queries the remote repository index and returns a matching archive filename for [deviceCodename]
     * if available, or null when not found / offline.
     */
    suspend fun discoverRemoteArchiveForDevice(deviceCodename: String): String? = withContext(Dispatchers.IO) {
        val code = deviceCodename.trim().lowercase()
        if (code.isEmpty() || code == "unknown" || code == "demo_reference") return@withContext null
        runCatching {
            val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "NLSound-Android/2.0")
            }
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val items = json.decodeFromString(ListSerializer(GitHubContentItem.serializer()), body)
            val zips = items.filter { it.type == "file" && it.name.endsWith(".zip", ignoreCase = true) }
            zips.firstOrNull { it.name.lowercase().removeSuffix(".zip") == code }?.name
                ?: zips.firstOrNull { item ->
                    val stem = item.name.lowercase().removeSuffix(".zip")
                    (stem.length >= 3 && code.startsWith(stem)) ||
                        stem.startsWith("${code}_") ||
                        stem.endsWith("_$code")
                }?.name
        }.getOrNull()
    }

    /**
     * Downloads and safely extracts `.acdb` entries from [archiveName] with Zip-Slip path sanitization.
     */
    suspend fun fetchAcdbArchive(archiveName: String): Result<Map<String, ByteArray>> = withContext(Dispatchers.IO) {
        val cleanName = archiveName.trim().substringAfterLast('/')
        if (cleanName.isEmpty() || cleanName.contains("..")) {
            return@withContext Result.failure(IllegalArgumentException("Invalid archive name"))
        }
        runCatching {
            val conn = (URL("$RAW_BASE$cleanName").openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("User-Agent", "NLSound-Android/2.0")
            }
            if (conn.responseCode !in 200..299) {
                error("HTTP ${conn.responseCode}")
            }
            val zipBytes = conn.inputStream.use { it.readBytes() }
            conn.disconnect()

            val extracted = LinkedHashMap<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    if (!entry.isDirectory && !name.contains("..") && name.endsWith(".acdb", ignoreCase = true)) {
                        val relPath = name.split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/")
                        if (relPath.isNotEmpty()) {
                            extracted[relPath] = zis.readBytes()
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (extracted.isEmpty()) error("Archive contains no .acdb files")
            extracted
        }
    }
}
