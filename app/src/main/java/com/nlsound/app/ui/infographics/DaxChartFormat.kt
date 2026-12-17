package com.nlsound.app.ui.infographics

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Formats a dB value with fixed decimals; near-zero values are normalized to avoid "-0.0". */
internal fun formatDbValue(
    value: Float,
    signed: Boolean = true,
    decimals: Int = 1,
    locale: Locale = Locale.US,
    normalizeZero: Boolean = true,
): String {
    val normalized = if (normalizeZero && abs(value) < 0.05f) 0f else value
    val pattern = if (signed) "%+.${decimals}f" else "%.${decimals}f"
    return String.format(locale, pattern, normalized)
}

internal fun formatSignedDbValue(value: Float, decimals: Int = 1, locale: Locale = Locale.US): String =
    formatDbValue(value = value, signed = true, decimals = decimals, locale = locale)

internal fun formatFixedDbValue(value: Float, decimals: Int = 1): String =
    formatDbValue(value = value, signed = false, decimals = decimals)

/**
 * Formats a frequency in kHz above 1000 Hz. [compact] emits DspCurve's "44.1k"
 * style; otherwise the result carries the localized-friendly "kHz" suffix.
 */
internal fun formatFrequencyValue(
    hz: Float,
    decimals: Int = 1,
    compact: Boolean = false,
    trimWholeKhz: Boolean = false,
    hzSuffix: Boolean = true,
): String {
    if (hz >= 1000f) {
        val khz = hz / 1000f
        val number = if (trimWholeKhz && khz == khz.toInt().toFloat()) {
            khz.toInt().toString()
        } else {
            String.format(Locale.US, "%.${decimals}f", khz)
        }
        return if (compact) "${number}k" else "${number} kHz"
    }
    val rounded = hz.roundToInt()
    return if (hzSuffix) "$rounded Hz" else rounded.toString()
}
