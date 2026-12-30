package com.daxtune.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Portable semantic patch representing only user-modified DSP parameters.
 * Enables safe preset sharing across devices and 1-tap Rebase over updated external mods (e.g. NLSound).
 */
@Serializable
enum class PatchTargetType {
    GEQ_BAND,
    IEQ_BAND,
    PROFILE_PARAM,
    PROFILE_ENDPOINT_PARAM,
    PROFILE_ENDPOINT_IEQ_REF,
    PROFILE_IEQ_REF,
    TUNING_PARAM,
    TUNING_OPTIMIZER_BAND,
    TUNING_REGULATOR_BAND
}

@Serializable
data class PatchEntry(
    @SerialName("t") val targetType: PatchTargetType,
    /** Scope key: e.g. profileId ("2"), tuningName ("speaker_music"), or presetId ("2"). */
    @SerialName("c") val containerId: String = "",
    /** Sub-scope: endpointId ("speaker") or band index ("0"). */
    @SerialName("s") val subKey: String = "",
    /** Parameter tag or field name (e.g. "gain", "gain_left", "threshold_low", "bass-enhancer-boost"). */
    @SerialName("f") val field: String = "",
    @SerialName("v") val newValue: String = "",
    @SerialName("o") val oldValue: String? = null
)

@Serializable
data class SemanticPatch(
    val name: String = "Imported",
    val baseSha256: String = "",
    val entries: List<PatchEntry> = emptyList(),
    val deviceModel: String = "",
    val daxVersion: String = "",
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersionCode: Int = 0
) {
    fun isSchemaCompatible(): Boolean =
        schemaVersion in MIN_SUPPORTED_SCHEMA_VERSION..CURRENT_SCHEMA_VERSION

    /**
     * Structured JSON serializer backed by `kotlinx.serialization` for portable preset export/import.
     */
    fun toJson(): String = SERIALIZER_JSON.encodeToString(serializer(), this)

    companion object {
        const val MIN_SUPPORTED_SCHEMA_VERSION = 1
        const val CURRENT_SCHEMA_VERSION = 1

        private val SERIALIZER_JSON = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }
        fun diff(base: DaxDocument, modified: DaxDocument, name: String = "User Diff", baseSha256: String = ""): SemanticPatch {
            val entries = mutableListOf<PatchEntry>()

            // GEQ presets
            val baseGeq = base.geqPresets.associateBy { it.id }
            for (g in modified.geqPresets) {
                val bg = baseGeq[g.id] ?: continue
                g.bands.forEachIndexed { i, band ->
                    val bb = bg.bands.getOrNull(i)
                    if (bb != null && bb.gainRaw != band.gainRaw) {
                        entries += PatchEntry(
                            PatchTargetType.GEQ_BAND, g.id.toString(), i.toString(),
                            "gain", band.gainRaw.toString(), bb.gainRaw.toString()
                        )
                    }
                }
            }

            // IEQ presets
            val baseIeq = base.ieqPresets.associateBy { it.id }
            for (ieq in modified.ieqPresets) {
                val bi = baseIeq[ieq.id] ?: continue
                ieq.bands.forEachIndexed { i, band ->
                    val bb = bi.bands.getOrNull(i)
                    if (bb != null && bb.gainRaw != band.gainRaw) {
                        entries += PatchEntry(
                            PatchTargetType.IEQ_BAND, ieq.id.toString(), i.toString(),
                            "target", band.gainRaw.toString(), bb.gainRaw.toString()
                        )
                    }
                }
            }

            // Profiles & ProfileEndpoints
            val baseProfiles = base.profiles.associateBy { it.id }
            for (p in modified.profiles) {
                val bp = baseProfiles[p.id] ?: continue
                for ((tag, entry) in p.params) {
                    val oldVal = bp.params[tag]?.value
                    if (oldVal != entry.value) {
                        entries += PatchEntry(
                            PatchTargetType.PROFILE_PARAM, p.id.toString(), "",
                            tag, entry.value, oldVal
                        )
                    }
                }
                if (p.selectedIeqPresetId != bp.selectedIeqPresetId && p.selectedIeqPresetId != null) {
                    entries += PatchEntry(
                        PatchTargetType.PROFILE_IEQ_REF, p.id.toString(), "",
                        "ieq_preset", p.selectedIeqPresetId.toString(), bp.selectedIeqPresetId?.toString()
                    )
                }
                for ((epId, ep) in p.endpoints) {
                    val bep = bp.endpoints[epId] ?: continue
                    if (ep.selectedIeqPresetId != bep.selectedIeqPresetId && ep.selectedIeqPresetId != null) {
                        entries += PatchEntry(
                            PatchTargetType.PROFILE_ENDPOINT_IEQ_REF, p.id.toString(), epId,
                            "ieq_preset", ep.selectedIeqPresetId.toString(), bep.selectedIeqPresetId?.toString()
                        )
                    }
                    for ((tag, entry) in ep.params) {
                        val oldVal = bep.params[tag]?.value
                        if (oldVal != entry.value) {
                            entries += PatchEntry(
                                PatchTargetType.PROFILE_ENDPOINT_PARAM, p.id.toString(), epId,
                                tag, entry.value, oldVal
                            )
                        }
                    }
                }
            }

            // Tunings
            val baseTunings = base.tunings.associateBy { it.name }
            for (t in modified.tunings) {
                val bt = baseTunings[t.name] ?: continue
                t.optimizerBands.forEachIndexed { i, band ->
                    val bb = bt.optimizerBands.getOrNull(i) ?: return@forEachIndexed
                    if (bb.gainLeftRaw != band.gainLeftRaw) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_OPTIMIZER_BAND, t.name, i.toString(),
                            "gain_left", band.gainLeftRaw.toString(), bb.gainLeftRaw.toString()
                        )
                    }
                    if (bb.gainRightRaw != band.gainRightRaw) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_OPTIMIZER_BAND, t.name, i.toString(),
                            "gain_right", band.gainRightRaw.toString(), bb.gainRightRaw.toString()
                        )
                    }
                }
                t.regulatorBands.forEachIndexed { i, band ->
                    val bb = bt.regulatorBands.getOrNull(i) ?: return@forEachIndexed
                    if (bb.thresholdLowRaw != band.thresholdLowRaw) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_REGULATOR_BAND, t.name, i.toString(),
                            "threshold_low", band.thresholdLowRaw.toString(), bb.thresholdLowRaw.toString()
                        )
                    }
                    if (bb.thresholdHighRaw != band.thresholdHighRaw) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_REGULATOR_BAND, t.name, i.toString(),
                            "threshold_high", band.thresholdHighRaw.toString(), bb.thresholdHighRaw.toString()
                        )
                    }
                    if (bb.isolatedBand != band.isolatedBand) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_REGULATOR_BAND, t.name, i.toString(),
                            "isolated_band", band.isolatedBand.toString(), bb.isolatedBand.toString()
                        )
                    }
                }
                for ((tag, entry) in t.params) {
                    val oldVal = bt.params[tag]?.value
                    if (oldVal != entry.value) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_PARAM, t.name, "",
                            tag, entry.value, oldVal
                        )
                    }
                }
            }

            return SemanticPatch(name = name, baseSha256 = baseSha256, entries = entries)
        }

        fun fromJson(json: String): SemanticPatch =
            runCatching { SERIALIZER_JSON.decodeFromString(serializer(), json) }
                .getOrElse { SemanticPatch(name = "Imported", entries = emptyList()) }
    }
}
