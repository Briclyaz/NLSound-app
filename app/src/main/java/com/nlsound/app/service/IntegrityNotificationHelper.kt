package com.nlsound.app.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nlsound.app.BuildConfig
import com.nlsound.app.MainActivity
import com.nlsound.app.R

object IntegrityNotificationHelper {
    const val CHANNEL_ID = "nlsound_integrity_alerts"
    const val NOTIFICATION_ID = 7401
    const val ACTION_INTEGRITY_BOOT_ALERT = "${BuildConfig.APPLICATION_ID}.ACTION_INTEGRITY_BOOT_ALERT"
    const val EXTRA_OPEN_INTEGRITY_SHEET = "nlsound_open_integrity_sheet"
    const val PREFS_NAME = com.nlsound.app.AppPreferences.MAIN_PREFS
    const val PREF_NOTIFICATIONS_ENABLED = "integrity_notifications_enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_NOTIFICATIONS_ENABLED, true)

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.integrity_notif_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.integrity_notif_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun postTamperAlert(context: Context, mismatchCount: Int, customBody: String? = null) {
        if (!isEnabled(context) || !hasNotificationPermission(context)) return
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_INTEGRITY_SHEET, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = context.getString(R.string.integrity_notif_title)
        val body = customBody ?: if (mismatchCount > 0) {
            context.getString(R.string.integrity_notif_body_count, mismatchCount)
        } else {
            context.getString(R.string.integrity_notif_body_generic)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_dolby)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val _ = runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    fun cancelAlert(context: Context) {
        val _ = runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }
}
