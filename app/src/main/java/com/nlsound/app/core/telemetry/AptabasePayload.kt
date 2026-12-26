package com.nlsound.app.core.telemetry

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * Static runtime environment metadata included in every Aptabase event's `systemProps`.
 */
data class AptabaseEnvironment(
    val isDebug: Boolean,
    val osName: String = "Android",
    val osVersion: String,
    val localeProvider: () -> String,
    val appVersion: String,
    val appBuildNumber: String,
    val deviceModel: String,
    val sdkVersion: String = DEFAULT_SDK_VERSION,
) {
    fun toSystemProps(): AptabaseSystemProps = AptabaseSystemProps(
        isDebug = isDebug,
        osName = osName,
        osVersion = osVersion,
        locale = localeProvider().ifBlank { "en" },
        appVersion = appVersion,
        appBuildNumber = appBuildNumber,
        sdkVersion = sdkVersion,
        deviceModel = deviceModel,
    )

    companion object {
        const val DEFAULT_SDK_VERSION = "nlsound-aptabase@1.0.0"
    }
}

@Serializable
data class AptabaseSystemProps(
    val isDebug: Boolean,
    val osName: String,
    val osVersion: String,
    val locale: String,
    val appVersion: String,
    val appBuildNumber: String,
    val sdkVersion: String,
    val deviceModel: String,
)

@Serializable
data class AptabaseEventPayload(
    val timestamp: String,
    val sessionId: String,
    val eventName: String,
    val systemProps: AptabaseSystemProps,
    val props: Map<String, JsonPrimitive> = emptyMap(),
)

internal object AptabasePropsSanitizer {
    private const val MAX_KEY_LENGTH = 64
    private const val MAX_STRING_VALUE_LENGTH = 200
    private const val MAX_PROPS_COUNT = 25

    fun sanitize(raw: Map<String, Any?>): Map<String, JsonPrimitive> {
        if (raw.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, JsonPrimitive>(minOf(raw.size, MAX_PROPS_COUNT))
        for ((key, value) in raw) {
            if (result.size >= MAX_PROPS_COUNT) break
            val cleanKey = key.trim().take(MAX_KEY_LENGTH)
            if (cleanKey.isEmpty() || value == null) continue
            val primitive = toJsonPrimitive(value) ?: continue
            result[cleanKey] = primitive
        }
        return result
    }

    private fun toJsonPrimitive(value: Any): JsonPrimitive? = when (value) {
        is String -> JsonPrimitive(value.trim().take(MAX_STRING_VALUE_LENGTH))
        is Boolean -> JsonPrimitive(value)
        is Int -> JsonPrimitive(value)
        is Long -> JsonPrimitive(value)
        is Short -> JsonPrimitive(value)
        is Byte -> JsonPrimitive(value)
        is Float -> if (value.isFinite()) JsonPrimitive(value) else null
        is Double -> if (value.isFinite()) JsonPrimitive(value) else null
        is Enum<*> -> JsonPrimitive(value.name.lowercase())
        else -> JsonPrimitive(value.toString().trim().take(MAX_STRING_VALUE_LENGTH))
    }
}
