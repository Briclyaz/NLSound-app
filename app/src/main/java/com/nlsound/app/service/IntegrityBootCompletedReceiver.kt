package com.nlsound.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Dedicated receiver for the protected system [Intent.ACTION_BOOT_COMPLETED] broadcast.
 * Separated from [IntegrityAlertReceiver] so the custom boot-alert action can be guarded
 * by a signature-level permission without blocking `system_server`'s BOOT_COMPLETED delivery.
 */
class IntegrityBootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!IntegrityNotificationHelper.isEnabled(context)) return
        val pendingResult: PendingResult? = goAsync()
        IntegrityAlertReceiver.verifyAndNotifyAsync(
            appContext = context.applicationContext,
            fallbackCount = 0,
            pendingResult = pendingResult,
        )
    }
}
