package com.solarclock

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.time.ZonedDateTime

class SolarClockWidgetProvider : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        SolarClockWorker.schedule(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id ->
            updateWidget(context, appWidgetManager, id)
        }
    }

    override fun onDisabled(context: Context) {
        SolarClockWorker.cancel(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> updateAll(context)
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, SolarClockWidgetProvider::class.java)
            manager.getAppWidgetIds(component).forEach { id ->
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
        ) {
            val settings = SolarClockSettings.read(context)
            val now = ZonedDateTime.now()
            val clock = SolarMath.calculate(
                now = now,
                latitude = settings.latitude,
                longitude = settings.longitude,
                sunriseTarget = settings.sunriseTarget,
                sunsetTarget = settings.sunsetTarget,
                use24HourTime = settings.use24HourTime,
            )
            val views = RemoteViews(context.packageName, R.layout.widget_solar_clock)
            views.setTextViewText(
                R.id.widget_label,
                when (clock.status) {
                    SolarEvents.Status.AVAILABLE -> "SOLAR TIME"
                    SolarEvents.Status.POLAR_DAY -> "POLAR DAY"
                    SolarEvents.Status.POLAR_NIGHT -> "POLAR NIGHT"
                },
            )
            views.setTextViewText(R.id.widget_solar_time, clock.solarTime)
            views.setTextViewText(
                R.id.widget_real_time,
                "Real ${clock.realTime}",
            )
            views.setTextViewText(R.id.widget_place, settings.placeName)
            views.setTextViewText(R.id.widget_sunrise, "Rise ${clock.sunrise}")
            views.setTextViewText(R.id.widget_sunset, "Set ${clock.sunset}")
            views.setProgressBar(R.id.widget_day_progress, 100, clock.progress, false)

            val settingsIntent = Intent(context, SettingsActivity::class.java)
            val settingsPendingIntent = PendingIntent.getActivity(
                context,
                0,
                settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, settingsPendingIntent)
            manager.updateAppWidget(widgetId, views)
        }
    }
}
