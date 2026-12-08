package com.nlsound.app.ui.theme

import android.app.Activity
import android.os.Build
import kotlin.math.roundToInt

enum class RefreshRateMode {
    MAX_HIGH,
    SYSTEM,
}

/**
 * Configures the Activity window for 90Hz / 120Hz / 144Hz+ displays on Android 13–16
 * without lowering physical screen resolution.
 */
object DisplayRefreshRateController {

    fun detectMaxRefreshRateHz(activity: Activity): Int {
        val display = activity.display ?: return 60
        val current = display.mode ?: return 60
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?: current
        return best.refreshRate.roundToInt().coerceAtLeast(60)
    }

    fun apply(activity: Activity, mode: RefreshRateMode): Int {
        val display = activity.display ?: return 60
        val current = display.mode ?: return 60
        val matchingResModes = display.supportedModes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
        val bestMode = matchingResModes.maxByOrNull { it.refreshRate } ?: current
        val maxHz = bestMode.refreshRate.roundToInt().coerceAtLeast(60)

        val attrs = activity.window.attributes
        when (mode) {
            RefreshRateMode.MAX_HIGH -> {
                attrs.preferredDisplayModeId = bestMode.modeId
                attrs.preferredRefreshRate = bestMode.refreshRate
            }

            RefreshRateMode.SYSTEM -> {
                attrs.preferredDisplayModeId = 0
                attrs.preferredRefreshRate = 0f
            }
        }
        activity.window.attributes = attrs

        if (Build.VERSION.SDK_INT >= 35) {
            runCatching {
                activity.window.frameRateBoostOnTouchEnabled = (mode == RefreshRateMode.MAX_HIGH)
            }
        }

        return maxHz
    }
}
