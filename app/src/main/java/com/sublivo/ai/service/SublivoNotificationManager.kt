package com.sublivo.ai.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.sublivo.ai.MainActivity
import com.sublivo.ai.R
import com.sublivo.ai.data.model.CaptureMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SublivoNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val CHANNEL_LIVE = "sublivo_live"
        const val CHANNEL_OVERLAY = "sublivo_overlay"
        const val CHANNEL_DOWNLOAD = "sublivo_download"
        const val ID_LIVE = 1001
        const val ID_OVERLAY = 1002
    }

    private val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun createChannels() {
        val live = NotificationChannel(CHANNEL_LIVE, context.getString(R.string.notif_channel_live), NotificationManager.IMPORTANCE_LOW)
        val overlay = NotificationChannel(CHANNEL_OVERLAY, context.getString(R.string.notif_channel_overlay), NotificationManager.IMPORTANCE_LOW)
        val dl = NotificationChannel(CHANNEL_DOWNLOAD, context.getString(R.string.notif_channel_download), NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(live)
        nm.createNotificationChannel(overlay)
        nm.createNotificationChannel(dl)
    }

    fun buildLiveNotification(mode: CaptureMode, paused: Boolean): Notification {
        createChannels()
        val openIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            context, 1,
            Intent(context, SubtitleForegroundService::class.java).apply { action = SubtitleForegroundService.ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val body = when {
            paused -> context.getString(R.string.notif_live_paused)
            mode == CaptureMode.MICROPHONE_FALLBACK -> context.getString(R.string.notif_live_mic)
            else -> context.getString(R.string.notif_live_playback)
        }
        return NotificationCompat.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_notification_subtitles)
            .setContentTitle(context.getString(R.string.notif_live_title))
            .setContentText(body)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, context.getString(R.string.notif_action_stop), stopIntent)
            .build()
    }

    fun buildOverlayNotification(): Notification {
        createChannels()
        val openIntent = PendingIntent.getActivity(
            context, 2, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_notification_subtitles)
            .setContentTitle(context.getString(R.string.notif_overlay_title))
            .setContentText(context.getString(R.string.notif_overlay_text))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }
}
