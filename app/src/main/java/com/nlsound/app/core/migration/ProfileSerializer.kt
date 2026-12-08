package com.nlsound.app.core.migration

import com.nlsound.app.core.engine.TweakConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ExportedUserProfile(
    val formatVersion: Int = 1,
    val name: String = "NLSound Profile",
    val deviceCodename: String = "",
    val exportedAtMillis: Long = 0L,
    val config: TweakConfig = TweakConfig(),
)

object ProfileSerializer {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportToJson(
        config: TweakConfig,
        deviceCodename: String,
        name: String = "NLSound Profile",
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val wrapper = ExportedUserProfile(
            name = name,
            deviceCodename = deviceCodename,
            exportedAtMillis = nowMillis,
            config = config,
        )
        return json.encodeToString(ExportedUserProfile.serializer(), wrapper)
    }

    fun importFromJson(rawJson: String): Result<ExportedUserProfile> = runCatching {
        val trimmed = rawJson.trim()
        if (trimmed.contains("\"config\"")) {
            json.decodeFromString(ExportedUserProfile.serializer(), trimmed)
        } else {
            val bare = json.decodeFromString(TweakConfig.serializer(), trimmed)
            ExportedUserProfile(config = bare)
        }
    }
}
