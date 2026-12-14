package com.nlsound.app.ui.theme

import android.app.Activity
import android.os.Build

/**
 * Always configures the Activity window for the highest system-supported refresh rate
 * (90Hz / 120Hz / 144Hz+) on Android 12–16 without lowering physical screen resolution.
 */
object DisplayRefreshRateController {

    fun applyMaxRefreshRate(activity: Activity) {
        val display = activity.display ?: return
        val current = display.mode ?: return
        val bestMode = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?: current

        val attrs = activity.window.attributes
        attrs.preferredDisplayModeId = bestMode.modeId
        attrs.preferredRefreshRate = bestMode.refreshRate
        activity.window.attributes = attrs

        if (Build.VERSION.SDK_INT >= 35) {
            runCatching {
                activity.window.frameRateBoostOnTouchEnabled = true
            }
        }
    }
}
