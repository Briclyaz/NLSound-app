package com.nlsound.core.smartpa.recipe

import com.nlsound.core.smartpa.model.AmpFamily
import kotlinx.serialization.Serializable

@Serializable
enum class AmpBinaryOpKind {
    SET_REGISTER,
    SET_BITFIELD,
    SET_COEFF_BLOCK,
    SET_DSP_PARAM,
    SET_MONITOR_TABLE,
}

@Serializable
data class AmpBinaryOperation(
    val id: String,
    val targetPath: String,
    val family: AmpFamily,
    val profileName: String = "",
    val chipIndex: Int? = null,
    val kind: AmpBinaryOpKind,
    val key: String,
    val intValue: Long? = null,
    val floatValue: Double? = null,
    val bytesHex: String? = null,
    val enabled: Boolean = true,
)

@Serializable
data class AmpLiveControlOverride(
    val controlName: String,
    val cardId: Int = 0,
    val value: String,
    val persistInService: Boolean = true,
)

@Serializable
data class AmpSysfsOverride(
    val path: String,
    val value: String,
    val persistInService: Boolean = true,
)

@Serializable
data class AmpPatchRecipe(
    val schemaVersion: Int = 1,
    val family: AmpFamily = AmpFamily.UNKNOWN,
    val name: String = "",
    val binaryOps: List<AmpBinaryOperation> = emptyList(),
    val liveControls: List<AmpLiveControlOverride> = emptyList(),
    val sysfsOverrides: List<AmpSysfsOverride> = emptyList(),
) {
    val hasBinaryOperations: Boolean
        get() = binaryOps.any { it.enabled && it.targetPath.isNotBlank() && it.key.isNotBlank() }

    val hasLiveOperations: Boolean
        get() = liveControls.any { it.controlName.isNotBlank() } ||
            sysfsOverrides.any { it.path.isNotBlank() }

    val hasActiveOperations: Boolean
        get() = hasBinaryOperations || hasLiveOperations

    fun normalized(): AmpPatchRecipe {
        val cleanBinary = binaryOps
            .filter { it.targetPath.isNotBlank() && it.key.isNotBlank() }
            .distinctBy { it.id.ifBlank { "${it.targetPath}|${it.profileName}|${it.chipIndex}|${it.kind}|${it.key}" } }
        val cleanLive = LinkedHashMap<String, AmpLiveControlOverride>()
        for (lc in liveControls) {
            val k = lc.controlName.trim()
            if (k.isNotEmpty()) {
                cleanLive[k] = lc.copy(controlName = k, value = lc.value.trim())
            }
        }
        val cleanSysfs = LinkedHashMap<String, AmpSysfsOverride>()
        for (so in sysfsOverrides) {
            val p = so.path.trim()
            if (p.isNotEmpty()) {
                cleanSysfs[p] = so.copy(path = p, value = so.value.trim())
            }
        }
        return copy(
            name = name.trim(),
            binaryOps = cleanBinary,
            liveControls = cleanLive.values.toList(),
            sysfsOverrides = cleanSysfs.values.toList(),
        )
    }
}
