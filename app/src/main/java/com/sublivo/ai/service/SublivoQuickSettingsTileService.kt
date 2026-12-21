package com.sublivo.ai.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.sublivo.ai.MainActivity
import com.sublivo.ai.data.model.SessionRunState

/**
 * Android 14/15 compliant Quick Settings Tile for 1-tap toggle of Floating Subtitles.
 */
class SublivoQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = if (SubtitleForegroundService.runState.value == SessionRunState.LISTENING) {
                Tile.STATE_ACTIVE
            } else {
                Tile.STATE_INACTIVE
            }
            label = "سوبليفو AI"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            val openApp = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("open_route", "live")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    404,
                    openApp,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(openApp)
            }
            return
        }

        val active = qsTile?.state == Tile.STATE_ACTIVE
        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            action = if (active) FloatingOverlayService.ACTION_HIDE else FloatingOverlayService.ACTION_SHOW
        }
        ContextCompat.startForegroundService(this, intent)
        qsTile?.apply {
            state = if (active) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            updateTile()
        }
    }
}
