package com.nlsound.app.core.telemetry

import java.net.URI

/**
 * Resolves and validates Aptabase ingestion endpoints from an App Key and optional custom host.
 *
 * Supported App Key formats (matching https://github.com/aptabase/aptabase):
 * - `A-US-<id>` -> `https://us.aptabase.com/api/v0/events`
 * - `A-EU-<id>` -> `https://eu.aptabase.com/api/v0/events`
 * - `A-DEV-<id>` -> `${customHost ?: "http://localhost:3000"}/api/v0/events`
 * - `A-SH-<id>` -> `${customHost}/api/v0/events` (self-hosted instance; `customHost` required)
 */
data class AptabaseConfig(
    val appKey: String,
    val customHost: String = "",
) {
    val normalizedAppKey: String = appKey.trim()
    val endpointUrl: String? = resolveEndpoint(normalizedAppKey, customHost)
    val isConfigured: Boolean = endpointUrl != null

    companion object {
        private const val EVENTS_PATH = "/api/v0/events"
        private const val DEV_DEFAULT_HOST = "http://localhost:3000"

        private val CLOUD_HOSTS = mapOf(
            "US" to "https://us.aptabase.com",
            "EU" to "https://eu.aptabase.com",
        )

        fun resolveEndpoint(appKey: String, customHost: String? = null): String? {
            val trimmedKey = appKey.trim()
            if (trimmedKey.isEmpty()) return null

            val parts = trimmedKey.split("-")
            if (parts.size != 3 || parts[0] != "A" || parts[2].isBlank()) {
                return null
            }

            val region = parts[1].uppercase()
            val baseUrl = when (region) {
                "US", "EU" -> CLOUD_HOSTS[region]
                "DEV" -> normalizeHost(customHost?.takeIf { it.isNotBlank() } ?: DEV_DEFAULT_HOST)
                "SH" -> normalizeHost(customHost)
                else -> null
            } ?: return null

            return "$baseUrl$EVENTS_PATH"
        }

        private fun normalizeHost(rawHost: String?): String? {
            val trimmed = rawHost?.trim()?.trimEnd('/') ?: return null
            if (trimmed.isEmpty()) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "https" && scheme != "http") return null
            if (uri.host.isNullOrBlank()) return null
            return trimmed
        }
    }
}
