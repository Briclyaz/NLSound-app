package com.nlsound.core.audio

data class DolbyPropSafetyVerdict(
    val bypassProps: List<String> = emptyList(),
    val blockingProps: List<String> = emptyList(),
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

        val bypassProps = buildList {
            for (key in listOf(PROP_MMAP_EXCLUSIVE_POLICY, PROP_MMAP_POLICY)) {
                val entry = propTruth.lookup(key) ?: continue
                if (!entry.isAlive) continue
                val live = entry.liveValue?.trim().orEmpty()
                if (live == "3" && isNonStockOverride(entry)) {
                    add("$key=$live")
                }
            }
        }

        val blockingProps = buildList {
            propTruth.lookup(PROP_IGNORE_EFFECTS)?.let { entry ->
                val live = entry.liveValue?.trim().orEmpty()
                if (entry.isAlive && live.equals("true", ignoreCase = true)) {
                    add("$PROP_IGNORE_EFFECTS=$live")
                }
            }
            if (dolbyPresentOnDevice) {
                propTruth.lookup(PROP_OPLUS_EFFECT_TYPE)?.let { entry ->
                    val live = entry.liveValue?.trim().orEmpty()
                    if (entry.isAlive && live.isNotEmpty() && !live.equals("dolby", ignoreCase = true)) {
                        add("$PROP_OPLUS_EFFECT_TYPE=$live")
                    }
                }
            }
            if (!effectAttached) {
                propTruth.lookup(PROP_VENDOR_DAX_VERSION)?.let { entry ->
                    val live = entry.liveValue?.trim().orEmpty()
                    if (entry.isAlive && live.equals("none", ignoreCase = true)) {
                        add("$PROP_VENDOR_DAX_VERSION=$live")
                    }
                }
            }
        }

        return DolbyPropSafetyVerdict(
            bypassProps = bypassProps,
            blockingProps = blockingProps,
        )
    }

    private fun isNonStockOverride(entry: PropTruthEntry): Boolean =
        entry.valueOrigin != PropValueOrigin.BUILD_PROP &&
            entry.valueOrigin != PropValueOrigin.ROM_BINARY_DEFAULT
}
