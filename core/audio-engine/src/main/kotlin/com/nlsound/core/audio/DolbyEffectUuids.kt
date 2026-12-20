package com.nlsound.core.audio

import java.util.UUID

/**
 * Single source of truth for Dolby Atmos DAP AudioEffect UUIDs across `:core:audio-engine`
 * and `:core:root-engine`.
 */
object DolbyEffectUuids {
    const val EFFECT_TYPE_DAP_STR = "46d279d9-9be7-453d-9d7c-ef937f675587"
    const val EFFECT_UUID_DAP_STR = "9d4921da-8225-4f29-aefa-39537a04bcaa"
    const val EFFECT_TYPE_DAP_PREFIX = "46d279d9"
    const val EFFECT_UUID_DAP_PREFIX = "9d4921da"

    val EFFECT_TYPE_DAP: UUID = UUID.fromString(EFFECT_TYPE_DAP_STR)
    val EFFECT_UUID_DAP: UUID = UUID.fromString(EFFECT_UUID_DAP_STR)

    fun matchesDapUuid(uuid: String): Boolean {
        val low = uuid.lowercase()
        return low.startsWith(EFFECT_UUID_DAP_PREFIX) || low.startsWith(EFFECT_TYPE_DAP_PREFIX)
    }
}
