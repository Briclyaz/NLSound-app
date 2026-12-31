package com.nlsound.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Display
import android.view.View
import android.view.ViewParent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Configures the Activity and modal Dialog/BottomSheet windows for smooth high refresh rate on
 * Android 12–16 without locking preferredDisplayModeId (which triggers LTPO mode-switch stalls
 * on Vivo OriginOS and Oppo/OnePlus ColorOS whenever modal sheets or popups open).
 */
object DisplayRefreshRateController {

    fun applyMaxRefreshRate(activity: Activity) {
        applyMaxRefreshRate(activity.window, activity.display)
    }

    fun applyMaxRefreshRate(window: Window, display: Display?) {
        val resolvedDisplay = display ?: window.context.findDisplayCompat() ?: return
        val current = resolvedDisplay.mode ?: return
        val bestRate = resolvedDisplay.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxOfOrNull { it.refreshRate }
            ?: current.refreshRate

        val attrs = window.attributes
        if (attrs.preferredRefreshRate != bestRate) {
            attrs.preferredRefreshRate = bestRate
            window.attributes = attrs
        }

        if (Build.VERSION.SDK_INT >= 35) {
            val _ = runCatching {
                window.frameRateBoostOnTouchEnabled = true
            }
        }
    }

    private fun Context.findDisplayCompat(): Display? {
        var ctx: Context? = this
        while (ctx != null) {
            if (ctx is Activity) {
                return ctx.display
            }
            ctx = (ctx as? ContextWrapper)?.baseContext
        }
        return runCatching { display }.getOrNull()
    }
}

private fun View.findDialogWindow(): Window? {
    var parent: ViewParent? = this.parent
    while (parent != null) {
        if (parent is DialogWindowProvider) return parent.window
        parent = parent.parent
    }
    return null
}

/**
 * Propagates the Activity's high refresh rate preference onto Compose [ModalBottomSheet] /
 * [AlertDialog] windows so OEM LTPO schedulers (e.g. ColorOS OPlusRefreshRateSelector) do not
 * drop the display from 120 Hz back to the 60 Hz default mode whenever a sheet opens.
 */
@Composable
fun ApplyDialogMaxRefreshRate() {
    val view = LocalView.current
    SideEffect {
        val dialogWindow = view.findDialogWindow() ?: return@SideEffect
        DisplayRefreshRateController.applyMaxRefreshRate(dialogWindow, view.display)
    }
    DisposableEffect(view) {
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                val dialogWindow = v.findDialogWindow() ?: return
                DisplayRefreshRateController.applyMaxRefreshRate(dialogWindow, v.display)
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        view.addOnAttachStateChangeListener(listener)
        onDispose { view.removeOnAttachStateChangeListener(listener) }
    }
}
