package com.solarclock

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.time.ZonedDateTime
import kotlin.math.roundToInt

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

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        updateWidget(context, appWidgetManager, appWidgetId)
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
            views.setTextViewText(R.id.widget_start_marker, clock.startMarker)
            views.setTextViewText(R.id.widget_center_marker, clock.centerMarker)
            views.setTextViewText(R.id.widget_end_marker, clock.endMarker)
            val options = manager.getAppWidgetOptions(widgetId)
            val widthKey = if (
                context.resources.configuration.orientation ==
                Configuration.ORIENTATION_LANDSCAPE
            ) {
                AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
            } else {
                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
            }
            val widgetWidthDp = options.getInt(
                widthKey,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250),
            )
            val density = context.resources.displayMetrics.density
            val trackWidthPx = ((widgetWidthDp - 40).coerceAtLeast(24) * density).roundToInt()
            val trackHeightPx = (24 * density).roundToInt()
            val iconWidthPx = (18 * density).roundToInt()
            val travelXPx = (trackWidthPx - iconWidthPx).coerceAtLeast(0)
            val travelYPx = (trackHeightPx - iconWidthPx).coerceAtLeast(0)
            val path = createArcPath(trackWidthPx, trackHeightPx)
            val pathMeasure = PathMeasure(path, false)
            val markerPosition = FloatArray(2)
            val progress = clock.progress / 100f
            val progressDistance = pathMeasure.length * progress
            pathMeasure.getPosTan(progressDistance, markerPosition, null)
            val markerLeftPx = (markerPosition[0] - iconWidthPx / 2f)
                .roundToInt()
                .coerceIn(0, travelXPx)
            val markerTopPx = (markerPosition[1] - iconWidthPx / 2f)
                .roundToInt()
                .coerceIn(0, travelYPx)
            views.setImageViewBitmap(
                R.id.widget_day_progress,
                createProgressBitmap(
                    path = path,
                    widthPx = trackWidthPx,
                    heightPx = trackHeightPx,
                    progress = clock.progress,
                    density = density,
                    progressColor = if (clock.isNight) {
                        0xFF43E7FF.toInt()
                    } else {
                        0xFFEAAF65.toInt()
                    },
                ),
            )
            views.setViewPadding(
                R.id.widget_marker_anchor,
                markerLeftPx,
                markerTopPx,
                travelXPx - markerLeftPx,
                travelYPx - markerTopPx,
            )
            views.setViewVisibility(
                R.id.widget_sun_icon,
                if (clock.isDaylight) View.VISIBLE else View.GONE,
            )
            views.setViewVisibility(
                R.id.widget_moon_icon,
                if (clock.isNight) View.VISIBLE else View.GONE,
            )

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

        private fun createArcPath(widthPx: Int, heightPx: Int): Path {
            val scaleX = widthPx / SUN_PATH_WIDTH
            val scaleY = heightPx / SUN_PATH_HEIGHT
            return Path().apply {
                moveTo(17 * scaleX, 20 * scaleY)
                cubicTo(
                    106 * scaleX,
                    10 * scaleY,
                    194 * scaleX,
                    10 * scaleY,
                    283 * scaleX,
                    20 * scaleY,
                )
            }
        }

        private fun createProgressBitmap(
            path: Path,
            widthPx: Int,
            heightPx: Int,
            progress: Int,
            density: Float,
            progressColor: Int,
        ): Bitmap {
            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF283248.toInt()
                strokeWidth = 2 * density
                strokeCap = Paint.Cap.ROUND
                style = Paint.Style.STROKE
            }
            canvas.drawPath(path, trackPaint)

            if (progress > 0) {
                val pathMeasure = PathMeasure(path, false)
                val progressPath = Path()
                val progressDistance = pathMeasure.length * (progress.coerceIn(0, 100) / 100f)
                if (pathMeasure.getSegment(0f, progressDistance, progressPath, true)) {
                    trackPaint.color = progressColor
                    canvas.drawPath(progressPath, trackPaint)
                }
            }
            return bitmap
        }

        private const val SUN_PATH_WIDTH = 300f
        private const val SUN_PATH_HEIGHT = 32f
    }
}
