package com.nlsound.app.core.hardware

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class TinymixRule(
    val control: String,
    val value: String,
)

@Serializable
data class DeviceTinymixProfile(
    val id: String,
    val prefixes: List<String> = emptyList(),
    val base: List<TinymixRule> = emptyList(),
    val bitDepthControls: List<TinymixRule> = emptyList(),
    val sampleRateControls: List<TinymixRule> = emptyList(),
)

@Serializable
data class DeviceProfilesCatalog(
    val version: Int = 1,
    val profiles: List<DeviceTinymixProfile> = emptyList(),
    val mtkFallback: DeviceTinymixProfile = DeviceTinymixProfile(id = "mtk_fallback"),
    val qcomFallback: DeviceTinymixProfile = DeviceTinymixProfile(id = "qcom_fallback"),
    val chipExtras: Map<String, List<TinymixRule>> = emptyMap(),
)

@Serializable
data class AcdbCatalog(
    val version: Int = 1,
    val baseUrl: String = "https://github.com/Briclyaz/NLSound_module_acdb_addon/raw/refs/heads/main",
    val supportedPrefixes: List<String> = emptyList(),
)

class DeviceProfileRepository(
    private val context: Context? = null,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val overrideFile: File?
        get() = context?.let { File(it.filesDir, "profiles/device_profiles_override.json") }

    @Volatile
    private var cachedProfiles: DeviceProfilesCatalog? = null

    @Volatile
    private var cachedAcdb: AcdbCatalog? = null

    fun loadProfiles(): DeviceProfilesCatalog {
        cachedProfiles?.let { return it }

        val custom = overrideFile
        if (custom != null && custom.exists()) {
            runCatching {
                val parsed = json.decodeFromString<DeviceProfilesCatalog>(custom.readText())
                cachedProfiles = parsed
                return parsed
            }
        }

        val assetText = context?.assets?.open("profiles/device_profiles.json")
            ?.bufferedReader()?.use { it.readText() }
        val catalog = if (assetText != null) {
            json.decodeFromString<DeviceProfilesCatalog>(assetText)
        } else {
            DeviceProfilesCatalog()
        }
        cachedProfiles = catalog
        return catalog
    }

    fun loadProfilesFromJson(rawJson: String): DeviceProfilesCatalog {
        val parsed = json.decodeFromString<DeviceProfilesCatalog>(rawJson)
        cachedProfiles = parsed
        return parsed
    }

    fun saveUpdatedProfiles(rawJson: String): Result<DeviceProfilesCatalog> = runCatching {
        val parsed = json.decodeFromString<DeviceProfilesCatalog>(rawJson)
        val dst = overrideFile ?: error("No Android context for saving override")
        dst.parentFile?.mkdirs()
        dst.writeText(rawJson)
        cachedProfiles = parsed
        parsed
    }

    fun loadAcdbCatalog(): AcdbCatalog {
        cachedAcdb?.let { return it }
        val assetText = context?.assets?.open("profiles/acdb_catalog.json")
            ?.bufferedReader()?.use { it.readText() }
        val catalog = if (assetText != null) {
            json.decodeFromString<AcdbCatalog>(assetText)
        } else {
            AcdbCatalog(
                supportedPrefixes = listOf(
                    "alioth", "Pong", "marble", "RE5465", "mondrian",
                    "ishtar", "aurora", "REE2B2L1", "PQ83A01",
                ),
            )
        }
        cachedAcdb = catalog
        return catalog
    }

    fun findProfileForDevice(deviceCodename: String): DeviceTinymixProfile? {
        val catalog = loadProfiles()
        return catalog.profiles.firstOrNull { profile ->
            profile.prefixes.any { prefix -> deviceCodename.startsWith(prefix, ignoreCase = false) }
        }
    }

    fun isPrePatchedAcdbSupported(deviceCodename: String): Boolean {
        val catalog = loadAcdbCatalog()
        return catalog.supportedPrefixes.any { prefix ->
            deviceCodename.startsWith(prefix, ignoreCase = false)
        }
    }
}
