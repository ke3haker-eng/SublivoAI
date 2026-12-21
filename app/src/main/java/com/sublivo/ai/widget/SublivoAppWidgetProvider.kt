package com.sublivo.ai.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.sublivo.ai.MainActivity
import com.sublivo.ai.R
import com.sublivo.ai.data.model.SessionRunState
import com.sublivo.ai.service.SubtitleForegroundService

class SublivoAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_sublivo)
            val isListening = SubtitleForegroundService.runState.value == SessionRunState.LISTENING

            views.setImageViewResource(
                R.id.widget_mascot,
                if (isListening) R.drawable.mascot_listening else R.drawable.mascot_happy
            )
            views.setTextViewText(
                R.id.widget_status,
                if (isListening) "يستمع ويترجم الآن..." else "جاهز للترجمة الفورية"
            )
            views.setTextViewText(
                R.id.widget_action_btn,
                if (isListening) "فتح" else "ابدأ"
            )

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_route", "live")
            }
            val pending = PendingIntent.getActivity(
                context,
                appWidgetId,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            views.setOnClickPendingIntent(R.id.widget_action_btn, pending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
