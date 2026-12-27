package com.nlsound.app.ui.theme

import android.app.Activity
import android.os.Build

/**
 * Configures the Activity window for smooth high refresh rate on Android 12–16 without
 * locking preferredDisplayModeId (which triggers LTPO mode-switch stalls on Vivo OriginOS
 * and Oppo/OnePlus ColorOS whenever modal sheets or popups open).
 */
object DisplayRefreshRateController {

    fun applyMaxRefreshRate(activity: Activity) {
        val display = activity.display ?: return
        val current = display.mode ?: return
        val bestRate = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxOfOrNull { it.refreshRate }
            ?: current.refreshRate

        val attrs = activity.window.attributes
        if (attrs.preferredRefreshRate != bestRate) {
            attrs.preferredRefreshRate = bestRate
            activity.window.attributes = attrs
        }

        if (Build.VERSION.SDK_INT >= 35) {
            val _ = runCatching {
                activity.window.frameRateBoostOnTouchEnabled = true
            }
        }
    }
}
