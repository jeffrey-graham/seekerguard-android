package com.seekerguard.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.seekerguard.MainActivity
import com.seekerguard.R
import com.seekerguard.alerts.AlertStorage
import java.util.Locale

class SeekerGuardWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun refreshAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SeekerGuardWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val snap = AlertStorage(context).readWidgetTelemetry()
            val views = RemoteViews(context.packageName, R.layout.widget_seekerguard)

            views.setTextViewText(
                R.id.widget_sol_price,
                String.format(Locale.US, "$%.2f", snap.solPriceUsd),
            )
            views.setTextViewText(
                R.id.widget_skr_price,
                String.format(Locale.US, "$%.4f", snap.skrPriceUsd),
            )
            views.setTextViewText(
                R.id.widget_status_line,
                "${snap.trapsBlocked} traps blocked · Slot ${snap.slot} · Tap to scan",
            )

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                widgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)
            manager.updateAppWidget(widgetId, views)
        }
    }
}
