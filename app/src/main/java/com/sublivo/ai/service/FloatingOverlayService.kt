package com.sublivo.ai.service

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.core.content.ContextCompat
import com.sublivo.ai.data.local.SettingsDataStore
import com.sublivo.ai.data.model.SessionRunState
import com.sublivo.ai.overlay.FloatingSubtitleWindow
import com.sublivo.ai.overlay.OverlayController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class FloatingOverlayService : LifecycleService() {

    @Inject lateinit var overlayController: OverlayController
    @Inject lateinit var notificationManager: SublivoNotificationManager
    @Inject lateinit var settingsDataStore: SettingsDataStore

    private var window: FloatingSubtitleWindow? = null

    companion object {
        const val ACTION_SHOW = "com.sublivo.ai.OVERLAY_SHOW"
        const val ACTION_HIDE = "com.sublivo.ai.OVERLAY_HIDE"
    }

    override fun onCreate() {
        super.onCreate()
        window = FloatingSubtitleWindow(
            context = this,
            onToggleMic = {
                val listening = SubtitleForegroundService.runState.value == SessionRunState.LISTENING
                val svcIntent = Intent(this, SubtitleForegroundService::class.java).apply {
                    action = if (listening) SubtitleForegroundService.ACTION_STOP else SubtitleForegroundService.ACTION_START_MIC
                }
                if (listening) startService(svcIntent) else ContextCompat.startForegroundService(this, svcIntent)
            },
            onToggleMinimize = { overlayController.toggleMinimized() },
            onToggleLock = { overlayController.toggleLocked() },
            onToggleHide = { overlayController.toggleSubtitleHidden() },
            onClose = { stopOverlayAndSelf() }
        )

        lifecycleScope.launch {
            combine(overlayController.state, settingsDataStore.preferencesFlow) { state, prefs ->
                state.copy(style = prefs.subtitleStyle)
            }.collect { merged ->
                if (merged.isVisible && Settings.canDrawOverlays(this@FloatingOverlayService)) {
                    window?.attach(merged)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_HIDE -> stopOverlayAndSelf()
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val notif = notificationManager.buildOverlayNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(SublivoNotificationManager.ID_OVERLAY, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(SublivoNotificationManager.ID_OVERLAY, notif)
                }
                overlayController.setVisible(true)
            }
        }
        return START_NOT_STICKY
    }

    private fun stopOverlayAndSelf() {
        overlayController.setVisible(false)
        window?.detach()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        window?.detach()
        overlayController.setVisible(false)
        super.onDestroy()
    }
}
