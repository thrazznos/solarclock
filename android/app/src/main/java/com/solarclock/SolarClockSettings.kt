package com.solarclock

import android.content.Context

internal data class ClockSettings(
    val latitude: Double,
    val longitude: Double,
    val sunriseTarget: Int,
    val sunsetTarget: Int,
    val placeName: String,
    val use24HourTime: Boolean,
)

internal object SolarClockSettings {
    private const val PREFERENCES = "solar_clock_preferences"
    private const val KEY_LATITUDE = "latitude"
    private const val KEY_LONGITUDE = "longitude"
    private const val KEY_SUNRISE = "sunrise_target"
    private const val KEY_SUNSET = "sunset_target"
    private const val KEY_PLACE = "place_name"
    private const val KEY_24_HOUR_TIME = "use_24_hour_time"

    fun read(context: Context): ClockSettings {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        return ClockSettings(
            latitude = preferences.getFloat(
                KEY_LATITUDE,
                SolarMath.defaultLatitude().toFloat(),
            ).toDouble(),
            longitude = preferences.getFloat(
                KEY_LONGITUDE,
                SolarMath.defaultLongitude().toFloat(),
            ).toDouble(),
            sunriseTarget = preferences.getInt(KEY_SUNRISE, 6 * 60),
            sunsetTarget = preferences.getInt(KEY_SUNSET, 18 * 60 + 30),
            placeName = preferences.getString(KEY_PLACE, "Seattle") ?: "Seattle",
            use24HourTime = preferences.getBoolean(KEY_24_HOUR_TIME, true),
        )
    }

    fun write(
        context: Context,
        latitude: Double,
        longitude: Double,
        sunriseTarget: Int,
        sunsetTarget: Int,
        use24HourTime: Boolean,
    ) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_LATITUDE, latitude.toFloat())
            .putFloat(KEY_LONGITUDE, longitude.toFloat())
            .putInt(KEY_SUNRISE, sunriseTarget)
            .putInt(KEY_SUNSET, sunsetTarget)
            .putString(KEY_PLACE, "Custom location")
            .putBoolean(KEY_24_HOUR_TIME, use24HourTime)
            .apply()
    }
}
