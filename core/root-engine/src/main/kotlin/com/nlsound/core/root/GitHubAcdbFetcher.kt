package com.nlsound.core.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

@Serializable
private data class GitHubContentItem(
    val name: String = "",
    val type: String = "",
    @SerialName("download_url") val downloadUrl: String? = null,
)

sealed class AcdbDiscoveryResult {
    data class Found(val archiveName: String) : AcdbDiscoveryResult()
    data object NotFound : AcdbDiscoveryResult()
    data class NetworkError(val httpCode: Int? = null, val detail: String = "") : AcdbDiscoveryResult()
}

internal sealed class HttpProbeResponse {
    data object Found : HttpProbeResponse()
    data object NotFound : HttpProbeResponse()
    data class Error(val httpCode: Int? = null, val detail: String = "", val isTransportFailure: Boolean = false) : HttpProbeResponse()
}

internal sealed class ListingFetchResponse {
    data class Success(val zipNames: List<String>) : ListingFetchResponse()
    data class Error(val httpCode: Int? = null, val detail: String = "") : ListingFetchResponse()
}

/**
 * Dynamically discovers and fetches pre-patched ACDB archives from GitHub without ANY hardcoded
 * device codename catalog inside the APK.
 *
 * Discovery strategy:
 * 1. Rate-limit-free direct HTTP HEAD probes against `raw.githubusercontent.com` using dynamic
 *    device codename candidates (exact, lowercase, UPPERCASE, TitleCase, and base prefix before `_`/`-`).
 *    This avoids the 60 req/hr unauthenticated GitHub REST API IP limit (especially over VPN / CGNAT).
 * 2. Fallback to GitHub REST API contents listing for fuzzy prefix/suffix matches only when direct
 *    HEAD probes return 404.
 * 3. Distinct [AcdbDiscoveryResult.NetworkError] vs [AcdbDiscoveryResult.NotFound] reporting so
 *    network/VPN failures are never misreported as "no archive exists".
 */
data class AcdbRemoteConfig(
    val repoOwner: String = "Briclyaz",
    val repoName: String = "NLSound_module_acdb_addon",
    val branch: String = "main",
    val userAgent: String = "NLSound-Android",
) {
    val apiUrl: String get() = "https://api.github.com/repos/$repoOwner/$repoName/contents"
    val rawBaseUrl: String get() = "https://raw.githubusercontent.com/$repoOwner/$repoName/$branch/"
}

class GitHubAcdbFetcher internal constructor(
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val remoteConfig: AcdbRemoteConfig = AcdbRemoteConfig(),
    private val headProbe: (String) -> HttpProbeResponse = { defaultHeadProbe(it, remoteConfig) },
    private val listingFetcher: () -> ListingFetchResponse = { defaultFetchListing(json, remoteConfig) },
) {
    constructor(
        json: Json = Json { ignoreUnknownKeys = true },
        remoteConfig: AcdbRemoteConfig = AcdbRemoteConfig(),
    ) : this(
        json = json,
        remoteConfig = remoteConfig,
        headProbe = { defaultHeadProbe(it, remoteConfig) },
        listingFetcher = { defaultFetchListing(json, remoteConfig) },
    )
    companion object {
        private val IGNORED_CODENAMES = setOf("unknown", "generic", "aosp", "qssi")

        private fun defaultHeadProbe(archiveName: String, config: AcdbRemoteConfig): HttpProbeResponse {
            var conn: HttpURLConnection? = null
            return try {
                conn = (URL("${config.rawBaseUrl}$archiveName").openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    instanceFollowRedirects = true
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", config.userAgent)
                }
                when (val code = conn.responseCode) {
                    in 200..299 -> HttpProbeResponse.Found
                    404 -> HttpProbeResponse.NotFound
                    else -> HttpProbeResponse.Error(httpCode = code, detail = "HTTP $code")
                }
            } catch (e: IOException) {
                HttpProbeResponse.Error(detail = e.message.orEmpty(), isTransportFailure = true)
            } catch (e: Exception) {
                HttpProbeResponse.Error(detail = e.message.orEmpty(), isTransportFailure = true)
            } finally {
                conn?.disconnect()
            }
        }

        private fun defaultFetchListing(json: Json, config: AcdbRemoteConfig): ListingFetchResponse {
            var conn: HttpURLConnection? = null
            return try {
                conn = (URL(config.apiUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", config.userAgent)
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    return ListingFetchResponse.Error(httpCode = code, detail = "HTTP $code")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val items = json.decodeFromString(ListSerializer(GitHubContentItem.serializer()), body)
                val zips = items
                    .filter { it.type == "file" && it.name.endsWith(".zip", ignoreCase = true) }
                    .map { it.name }
                ListingFetchResponse.Success(zips)
            } catch (e: Exception) {
                ListingFetchResponse.Error(detail = e.message.orEmpty())
            } finally {
                conn?.disconnect()
            }
        }

        internal fun buildDirectCandidateStems(codenames: List<String>): List<String> {
            val out = LinkedHashSet<String>()
            fun addVariants(raw: String) {
                val clean = raw.trim()
                if (clean.length < 2) return
                if (clean.lowercase() in IGNORED_CODENAMES) return
                if (clean.any { it == '/' || it == '\\' || it.isWhitespace() } || clean.contains("..")) return
                val lower = clean.lowercase()
                out += clean
                out += lower
                out += clean.uppercase()
                out += lower.replaceFirstChar { it.uppercaseChar() }
            }

            for (code in codenames) {
                val trimmed = code.trim()
                if (trimmed.isEmpty()) continue
                addVariants(trimmed)
                // Also try base hardware stem before regional/SKU suffixes (e.g. ishtar_global -> ishtar)
                val base = trimmed.substringBefore('_').substringBefore('-')
                if (base != trimmed && base.length >= 3) {
                    addVariants(base)
                }
                if (out.size >= 24) break
            }
            return out.take(24)
        }

        internal fun matchArchiveInListing(zipNames: List<String>, codenames: List<String>): String? {
            val normalizedCandidates = buildList {
                for (raw in codenames) {
                    val lower = raw.trim().lowercase()
                    if (lower.length < 2 || lower in IGNORED_CODENAMES) continue
                    add(lower)
                    val base = lower.substringBefore('_').substringBefore('-')
                    if (base != lower && base.length >= 3) add(base)
                }
            }.distinct()
            if (normalizedCandidates.isEmpty()) return null

            // 1. Exact case-insensitive stem match in candidate priority order
            for (code in normalizedCandidates) {
                zipNames.firstOrNull { it.lowercase().removeSuffix(".zip") == code }?.let { return it }
            }

            // 2. Fuzzy prefix/suffix match (e.g. device_variant.zip or codename_region matching codename.zip)
            for (code in normalizedCandidates) {
                zipNames.firstOrNull { name ->
                    val stem = name.lowercase().removeSuffix(".zip")
                    (stem.length >= 3 && code.startsWith(stem)) ||
                        stem.startsWith("${code}_") ||
                        stem.endsWith("_$code")
                }?.let { return it }
            }
            return null
        }
    }

    /**
     * Dynamically discovers a matching ACDB archive on GitHub for any of the device's [codenames].
     */
    suspend fun discoverRemoteArchive(codenames: List<String>): AcdbDiscoveryResult = withContext(Dispatchers.IO) {
        val stems = buildDirectCandidateStems(codenames)
        if (stems.isEmpty()) return@withContext AcdbDiscoveryResult.NotFound

        // Phase 1: Rate-limit-free direct HEAD probes on raw.githubusercontent.com
        var anyConfirmed404 = false
        var headError: HttpProbeResponse.Error? = null
        for (stem in stems) {
            val fileName = "$stem.zip"
            when (val probe = headProbe(fileName)) {
                HttpProbeResponse.Found -> return@withContext AcdbDiscoveryResult.Found(fileName)
                HttpProbeResponse.NotFound -> anyConfirmed404 = true
                is HttpProbeResponse.Error -> {
                    headError = probe
                    if (probe.isTransportFailure) break
                }
            }
        }

        // Phase 2: Fallback to GitHub REST API listing for fuzzy prefix/suffix matching
        when (val listing = listingFetcher()) {
            is ListingFetchResponse.Success -> {
                val matched = matchArchiveInListing(listing.zipNames, codenames)
                if (matched != null) AcdbDiscoveryResult.Found(matched) else AcdbDiscoveryResult.NotFound
            }

            is ListingFetchResponse.Error -> {
                // If direct CDN HEAD probes reached GitHub and confirmed 404 without transport errors,
                // treat an API-only rate-limit (403/429) as NotFound rather than a false connectivity error.
                if (anyConfirmed404 && headError == null && (listing.httpCode == 403 || listing.httpCode == 429)) {
                    AcdbDiscoveryResult.NotFound
                } else {
                    val code = listing.httpCode ?: headError?.httpCode
                    val detail = listing.detail.ifBlank { headError?.detail.orEmpty() }
                    AcdbDiscoveryResult.NetworkError(httpCode = code, detail = detail)
                }
            }
        }
    }

    /**
     * Convenience wrapper returning just the matched archive filename or null.
     */
    suspend fun discoverRemoteArchiveForDevice(deviceCodename: String): String? =
        (discoverRemoteArchive(listOf(deviceCodename)) as? AcdbDiscoveryResult.Found)?.archiveName

    /**
     * Downloads and safely extracts `.acdb` entries from [archiveName] with Zip-Slip path sanitization.
     */
    suspend fun fetchAcdbArchive(archiveName: String): Result<Map<String, ByteArray>> = withContext(Dispatchers.IO) {
        val cleanName = archiveName.trim().substringAfterLast('/')
        if (cleanName.isEmpty() || cleanName.contains("..")) {
            return@withContext Result.failure(IllegalArgumentException("Invalid archive name"))
        }
        runCatching {
            val conn = (URL("${remoteConfig.rawBaseUrl}$cleanName").openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", remoteConfig.userAgent)
            }
            try {
                if (conn.responseCode !in 200..299) {
                    error("HTTP ${conn.responseCode}")
                }
                val zipBytes = conn.inputStream.use { it.readBytes() }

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
            } finally {
                conn.disconnect()
            }
        }
    }
}
