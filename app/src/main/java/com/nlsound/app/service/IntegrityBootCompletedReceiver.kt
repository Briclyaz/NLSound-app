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
        IntegrityAlertReceiver().onReceive(context, intent)
    }
}
