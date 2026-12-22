package com.nlsound.core.audio

data class DolbyPropSafetyFinding(
    val key: String,
    val liveValue: String,
    val isBlocking: Boolean,
    val valueOrigin: PropValueOrigin = PropValueOrigin.UNKNOWN,
    val originDetail: String = "",
) {
    fun formatDetail(): String =
        if (valueOrigin == PropValueOrigin.EXTERNAL_MODULE && originDetail.isNotBlank()) {
            "$key=$liveValue [$originDetail]"
        } else {
            "$key=$liveValue"
        }
}

data class DolbyPropSafetyVerdict(
    val bypassProps: List<String> = emptyList(),
    val blockingProps: List<String> = emptyList(),
    val findings: List<DolbyPropSafetyFinding> = emptyList(),
)

/**
 * Evaluates Dolby Atmos / AudioEffects blocking and bypass properties strictly
 * from Overridify's Ground-Truth binary scan ([PropTruthReport]).
 *
 * No warning is ever emitted before Overridify completes (`isComplete == true`),
 * and legacy / dead properties not referenced by the device's binaries are never flagged.
 */
object DolbyPropSafetyEvaluator {
    const val PROP_MMAP_POLICY = "aaudio.mmap_policy"
    const val PROP_MMAP_EXCLUSIVE_POLICY = "aaudio.mmap_exclusive_policy"
    const val PROP_IGNORE_EFFECTS = "ro.audio.ignore_effects"
    const val PROP_OPLUS_EFFECT_TYPE = "ro.oplus.audio.effect.type"
    const val PROP_VENDOR_DAX_VERSION = "ro.vendor.dolby.dax.version"

    val trackedKeys: Set<String> = setOf(
        PROP_MMAP_POLICY,
        PROP_MMAP_EXCLUSIVE_POLICY,
        PROP_IGNORE_EFFECTS,
        PROP_OPLUS_EFFECT_TYPE,
        PROP_VENDOR_DAX_VERSION,
    )

    fun evaluate(
        propTruth: PropTruthReport?,
        effectAttached: Boolean,
        dolbyPresentOnDevice: Boolean,
    ): DolbyPropSafetyVerdict {
        if (propTruth == null || !propTruth.isComplete) {
            return DolbyPropSafetyVerdict()
        }

        val findings = mutableListOf<DolbyPropSafetyFinding>()

        for (key in listOf(PROP_MMAP_EXCLUSIVE_POLICY, PROP_MMAP_POLICY)) {
            val entry = propTruth.lookup(key) ?: continue
            if (!entry.isAlive) continue
            val live = entry.liveValue?.trim().orEmpty()
            if (live == "3" && isNonStockOverride(entry)) {
                findings += DolbyPropSafetyFinding(
                    key = key,
                    liveValue = live,
                    isBlocking = false,
                    valueOrigin = entry.valueOrigin,
                    originDetail = entry.originDetail,
                )
            }
        }

        propTruth.lookup(PROP_IGNORE_EFFECTS)?.let { entry ->
            val live = entry.liveValue?.trim().orEmpty()
            if (entry.isAlive && live.equals("true", ignoreCase = true)) {
                findings += DolbyPropSafetyFinding(
                    key = PROP_IGNORE_EFFECTS,
                    liveValue = live,
                    isBlocking = true,
                    valueOrigin = entry.valueOrigin,
                    originDetail = entry.originDetail,
                )
            }
        }
        if (dolbyPresentOnDevice) {
            propTruth.lookup(PROP_OPLUS_EFFECT_TYPE)?.let { entry ->
                val live = entry.liveValue?.trim().orEmpty()
                if (entry.isAlive && live.isNotEmpty() && !live.equals("dolby", ignoreCase = true)) {
                    findings += DolbyPropSafetyFinding(
                        key = PROP_OPLUS_EFFECT_TYPE,
                        liveValue = live,
                        isBlocking = true,
                        valueOrigin = entry.valueOrigin,
                        originDetail = entry.originDetail,
                    )
                }
            }
        }
        if (!effectAttached) {
            propTruth.lookup(PROP_VENDOR_DAX_VERSION)?.let { entry ->
                val live = entry.liveValue?.trim().orEmpty()
                if (entry.isAlive && live.equals("none", ignoreCase = true)) {
                    findings += DolbyPropSafetyFinding(
                        key = PROP_VENDOR_DAX_VERSION,
                        liveValue = live,
                        isBlocking = true,
                        valueOrigin = entry.valueOrigin,
                        originDetail = entry.originDetail,
                    )
                }
            }
        }

        return DolbyPropSafetyVerdict(
            bypassProps = findings.filter { !it.isBlocking }.map { it.formatDetail() },
            blockingProps = findings.filter { it.isBlocking }.map { it.formatDetail() },
            findings = findings,
        )
    }

    private fun isNonStockOverride(entry: PropTruthEntry): Boolean =
        entry.valueOrigin != PropValueOrigin.BUILD_PROP &&
            entry.valueOrigin != PropValueOrigin.ROM_BINARY_DEFAULT
}
