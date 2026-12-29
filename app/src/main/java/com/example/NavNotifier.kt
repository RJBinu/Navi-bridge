package com.example

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Posts clean, high-priority, watch-friendly local notifications on channel
 * [CHANNEL_ID] (`nav_watch_bridge`) so Huawei Health mirrors them to the Watch GT 6.
 */
object NavNotifier {
    const val CHANNEL_ID = "nav_watch_bridge"
    const val BRIDGE_NOTIFICATION_ID = 4206

    private val ALERT_VIBRATION_PATTERN = longArrayOf(0L, 180L, 80L, 180L)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return

            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_name_nav_bridge),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_desc_nav_bridge)
                enableVibration(true)
                vibrationPattern = ALERT_VIBRATION_PATTERN
                setShowBadge(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                // Keep sound silent/default so watch vibration stands out cleanly
                setSound(
                    null,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .build()
                )
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasPostNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    /**
     * Cancels the previous bridge notification before posting the latest cue so the
     * Huawei Watch GT 6 only displays one up-to-date navigation alert and vibrates cleanly.
     */
    fun postCue(
        context: Context,
        title: String,
        body: String,
        sourceName: String
    ): Boolean {
        ensureChannel(context)
        if (!hasPostNotificationPermission(context)) {
            return false
        }

        val manager = NotificationManagerCompat.from(context)
        // Always cancel the prior cue so stale distances never linger on the watch screen.
        manager.cancel(BRIDGE_NOTIFICATION_ID)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav_bridge)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSubText(sourceName)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // Crucial: allow the watch to vibrate for every genuinely new milestone alert.
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setVibrate(ALERT_VIBRATION_PATTERN)
            .setContentIntent(contentIntent)
            .build()

        return try {
            manager.notify(BRIDGE_NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancelActiveCue(context: Context) {
        NotificationManagerCompat.from(context).cancel(BRIDGE_NOTIFICATION_ID)
    }
}
