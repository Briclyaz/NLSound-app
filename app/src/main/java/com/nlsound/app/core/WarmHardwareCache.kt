package com.nlsound.app.core

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.HardwareNameFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Stale-while-revalidate warm disk cache for [DeviceHardwareProfile].
 * Hydrates the Overview device card immediately on launch while live root verification
 * runs silently in the background, and automatically invalidates on ROM/OTA fingerprint changes.
 */
object WarmHardwareCache {
    internal const val SCHEMA_VERSION = 1
    private const val CACHE_FILE_NAME = "hw_profile_warm_cache_v1.json"

    private val MARKET_NAME_PROP_KEYS = listOf(
        "ro.product.marketname",
        "ro.product.vendor.marketname",
        "ro.product.odm.marketname",
        "ro.product.system.marketname",
        "ro.product.model.marketname",
        "ro.vendor.oplus.market.name",
        "ro.oppo.market.name",
        "ro.vivo.market.name",
        "ro.config.marketing_name",
        "persist.sys.device_name",
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    @Serializable
    internal data class Envelope(
        val schemaVersion: Int = SCHEMA_VERSION,
        val romFingerprint: String = "",
        val androidRelease: String = "",
        val savedAtMs: Long = 0L,
        val hardware: DeviceHardwareProfile = DeviceHardwareProfile(),
    )

    private fun readSystemPropSilent(key: String): String =
        runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val getter = clazz.getMethod("get", String::class.java, String::class.java)
            (getter.invoke(null, key, "") as? String).orEmpty().trim()
        }.getOrDefault("")

    /**
     * Resolves an instant cold-start display name ONLY when a real marketing name (or
     * human-readable model like "Pixel 9 Pro") is available without root. Returns `""` when
     * only a raw SKU code (e.g. `PGEM10`, `2304FPN6DC`) is known so the UI never flashes a raw
     * model code before the full root scan resolves the marketing name.
     */
    internal fun resolveInstantColdName(
        marketNameCandidates: List<String>,
        manufacturer: String,
        brand: String,
        model: String,
    ): String {
        val validCandidates = marketNameCandidates
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(model.trim(), ignoreCase = true) }
        if (validCandidates.isNotEmpty()) {
            return HardwareNameFormatter.resolveDeviceDisplayName(
                marketNameCandidates = validCandidates,
                manufacturer = manufacturer,
                brand = brand,
                model = model,
            )
        }
        val cleanModel = model.trim()
        // If Build.MODEL is already a human-readable multi-word name (e.g. "Pixel 9 Pro"), use it directly.
        if (' ' in cleanModel) {
            return HardwareNameFormatter.resolveDeviceDisplayName(
                marketNameCandidates = emptyList(),
                manufacturer = manufacturer,
                brand = brand,
                model = cleanModel,
            )
        }
        return ""
    }

    /**
     * Zero-root, <1 ms fallback identity for true cold starts (empty warm cache or post-OTA).
     * Reads public/vendor marketing-name props and [Settings.Global.DEVICE_NAME] so the exact
     * final device name appears immediately without ever flashing a raw SKU like `OPPO PGEM10`.
     */
    fun buildInstantColdIdentity(context: Context): DeviceHardwareProfile {
        val brand = Build.BRAND.orEmpty()
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val device = Build.DEVICE.orEmpty()
        val propCandidates = MARKET_NAME_PROP_KEYS.map(::readSystemPropSilent)
        val globalDeviceName = runCatching {
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME).orEmpty().trim()
        }.getOrDefault("")
        val resolvedName = resolveInstantColdName(
            marketNameCandidates = propCandidates + globalDeviceName,
            manufacturer = manufacturer,
            brand = brand,
            model = model,
        )
        if (resolvedName.isBlank()) {
            return DeviceHardwareProfile(
                deviceCodename = "",
                manufacturer = manufacturer,
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
            )
        }
        return DeviceHardwareProfile(
            deviceCodename = device.ifBlank { "unknown" },
            manufacturer = manufacturer,
            model = model,
            marketName = resolvedName,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
        )
    }

    private fun cacheFile(context: Context): File =
        File(context.noBackupFilesDir, CACHE_FILE_NAME)

    fun load(context: Context): DeviceHardwareProfile? =
        loadFromFile(
            file = cacheFile(context),
            romFingerprint = Build.FINGERPRINT.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
        )

    fun save(context: Context, hardware: DeviceHardwareProfile) {
        saveToFile(
            file = cacheFile(context),
            hardware = hardware,
            romFingerprint = Build.FINGERPRINT.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
        )
    }

    internal fun loadFromFile(
        file: File,
        romFingerprint: String,
        androidRelease: String,
    ): DeviceHardwareProfile? {
        if (!file.isFile) return null
        return runCatching {
            val env = json.decodeFromString(Envelope.serializer(), file.readText())
            if (env.schemaVersion != SCHEMA_VERSION) return null
            if (env.romFingerprint != romFingerprint || env.androidRelease != androidRelease) return null
            if (env.hardware.deviceCodename.isBlank() || env.hardware.deviceCodename == "unknown") return null
            env.hardware
        }.getOrNull()
    }

    internal fun saveToFile(
        file: File,
        hardware: DeviceHardwareProfile,
        romFingerprint: String,
        androidRelease: String,
    ) {
        if (hardware.deviceCodename.isBlank() || hardware.deviceCodename == "unknown") return
        val _ = runCatching {
            file.parentFile?.mkdirs()
            // Overridify manages its own disk cache; strip propTruth to keep warm cache compact & fast.
            val compactHw = hardware.copy(propTruth = null)
            val encoded = json.encodeToString(
                Envelope.serializer(),
                Envelope(
                    schemaVersion = SCHEMA_VERSION,
                    romFingerprint = romFingerprint,
                    androidRelease = androidRelease,
                    savedAtMs = System.currentTimeMillis(),
                    hardware = compactHw,
                ),
            )
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded)
                tmp.delete()
            }
        }
    }
}
