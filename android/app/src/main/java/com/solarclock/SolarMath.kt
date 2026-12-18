package com.solarclock

import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.acos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.cos
import kotlin.math.asin
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal data class SolarEvents(
    val sunrise: Double?,
    val sunset: Double?,
    val solarNoon: Double?,
    val status: Status,
) {
    enum class Status { AVAILABLE, POLAR_DAY, POLAR_NIGHT }
}

internal data class WidgetClock(
    val solarTime: String,
    val realTime: String,
    val startMarker: String,
    val centerMarker: String,
    val endMarker: String,
    val progress: Int,
    val isDaylight: Boolean,
    val isNight: Boolean,
    val status: SolarEvents.Status,
)

internal object SolarMath {
    private const val MINUTES_PER_DAY = 1440.0
    private const val DEFAULT_LATITUDE = 47.6062
    private const val DEFAULT_LONGITUDE = -122.3321

    fun calculate(
        now: java.time.ZonedDateTime,
        latitude: Double,
        longitude: Double,
        sunriseTarget: Int,
        sunsetTarget: Int,
        use24HourTime: Boolean,
    ): WidgetClock {
        val date = now.toLocalDate()
        val today = events(date, latitude, longitude, now.zone)
        val yesterday = events(date.minusDays(1), latitude, longitude, now.zone)
        val tomorrow = events(date.plusDays(1), latitude, longitude, now.zone)
        val nowMinutes =
            now.hour * 60.0 + now.minute + now.second / 60.0
        val solar = realToSolar(
            nowMinutes,
            today,
            yesterday,
            tomorrow,
            sunriseTarget.toDouble(),
            sunsetTarget.toDouble(),
        )
        val daylightStart = today.sunrise
        val daylightEnd = today.sunset
        val sunriseDateTime = daylightStart?.let { eventDateTime(date, it, now.zone) }
        val sunsetDateTime = daylightEnd?.let { eventDateTime(date, it, now.zone) }
        val daylightInterval = if (
            today.status == SolarEvents.Status.AVAILABLE &&
            sunriseDateTime != null &&
            sunsetDateTime != null &&
            !now.isBefore(sunriseDateTime) &&
            !now.isAfter(sunsetDateTime)
        ) {
            sunriseDateTime to sunsetDateTime
        } else {
            null
        }
        val nightInterval = if (
            today.status == SolarEvents.Status.AVAILABLE &&
            sunriseDateTime != null &&
            sunsetDateTime != null
        ) {
            when {
                now.isBefore(sunriseDateTime) -> yesterday.sunset?.let {
                    eventDateTime(date.minusDays(1), it, now.zone) to sunriseDateTime
                }
                now.isAfter(sunsetDateTime) -> tomorrow.sunrise?.let {
                    sunsetDateTime to eventDateTime(date.plusDays(1), it, now.zone)
                }
                else -> null
            }
        } else {
            null
        }
        val isDaylight = daylightInterval != null
        val isNight = nightInterval != null
        val progress = when {
            daylightInterval != null ->
                intervalProgress(now, daylightInterval.first, daylightInterval.second)
            nightInterval != null -> intervalProgress(now, nightInterval.first, nightInterval.second)
            else -> 0
        }
        val solarNoonDateTime = today.solarNoon?.let { eventDateTime(date, it, now.zone) }
        val markers = when {
            daylightInterval != null -> Triple(
                formatMarker("Sunrise", daylightInterval.first, use24HourTime),
                formatMarker("Solar noon", solarNoonDateTime, use24HourTime),
                formatMarker("Sunset", daylightInterval.second, use24HourTime),
            )
            nightInterval != null -> Triple(
                formatMarker("Sunset", nightInterval.first, use24HourTime),
                formatMarker(
                    "Solar midnight",
                    intervalMidpoint(nightInterval.first, nightInterval.second),
                    use24HourTime,
                ),
                formatMarker("Sunrise", nightInterval.second, use24HourTime),
            )
            else -> Triple(
                formatMarker("Sunrise", sunriseDateTime, use24HourTime),
                formatMarker("Solar noon", solarNoonDateTime, use24HourTime),
                formatMarker("Sunset", sunsetDateTime, use24HourTime),
            )
        }

        return WidgetClock(
            solarTime = solar?.let { formatClock(it, use24HourTime) } ?: "--:--",
            realTime = formatRealTime(now, use24HourTime),
            startMarker = markers.first,
            centerMarker = markers.second,
            endMarker = markers.third,
            progress = progress,
            isDaylight = isDaylight,
            isNight = isNight,
            status = today.status,
        )
    }

    private fun intervalMidpoint(start: ZonedDateTime, end: ZonedDateTime): ZonedDateTime {
        val startInstant = start.toInstant()
        val halfDurationMillis = Duration.between(startInstant, end.toInstant()).toMillis() / 2
        return startInstant.plusMillis(halfDurationMillis).atZone(start.zone)
    }

    private fun formatMarker(
        label: String,
        time: ZonedDateTime?,
        use24HourTime: Boolean,
    ): String {
        val value = time?.let {
            formatClock(it.hour * 60.0 + it.minute + it.second / 60.0, use24HourTime)
        } ?: "--:--"
        return "$label\n$value"
    }

    private fun eventDateTime(date: LocalDate, minutes: Double, zone: ZoneId): ZonedDateTime =
        date.atStartOfDay()
            .plusNanos((minutes * 60_000_000_000.0).roundToLong())
            .atZone(zone)

    private fun intervalProgress(
        now: ZonedDateTime,
        start: ZonedDateTime,
        end: ZonedDateTime,
    ): Int {
        val startInstant = start.toInstant()
        val totalMillis = Duration.between(startInstant, end.toInstant()).toMillis()
        if (totalMillis <= 0) return 0
        val elapsedMillis = Duration.between(startInstant, now.toInstant()).toMillis()
        return (elapsedMillis.toDouble() / totalMillis * 100)
            .roundToInt()
            .coerceIn(0, 100)
    }

    fun defaultLatitude() = DEFAULT_LATITUDE
    fun defaultLongitude() = DEFAULT_LONGITUDE

    fun events(
        date: LocalDate,
        latitude: Double,
        longitude: Double,
        zone: ZoneId,
    ): SolarEvents {
        if (
            !latitude.isFinite() || !longitude.isFinite() ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0
        ) {
            return SolarEvents(null, null, null, SolarEvents.Status.POLAR_NIGHT)
        }

        val rise = utcSolarMinutes(date, latitude, longitude, true)
        val set = utcSolarMinutes(date, latitude, longitude, false)
        if (rise == null || set == null) {
            val status = when {
                hasSunAboveHorizon(date, latitude, longitude, true) ->
                    SolarEvents.Status.POLAR_DAY
                else -> SolarEvents.Status.POLAR_NIGHT
            }
            return SolarEvents(null, null, null, status)
        }

        val noon = (rise + ((set - rise + MINUTES_PER_DAY) % MINUTES_PER_DAY) / 2) %
            MINUTES_PER_DAY
        return SolarEvents(
            sunrise = localEventMinutes(date, rise, zone),
            sunset = localEventMinutes(date, set, zone),
            solarNoon = localEventMinutes(date, noon, zone),
            status = SolarEvents.Status.AVAILABLE,
        )
    }

    private fun localEventMinutes(date: LocalDate, utcMinutes: Double, zone: ZoneId): Double {
        var offsetMinutes =
            date.atTime(12, 0).atZone(zone).offset.totalSeconds / 60.0
        repeat(2) {
            val localMinutes = wrap(utcMinutes + offsetMinutes)
            val eventTime = java.time.LocalTime.of(
                localMinutes.toInt() / 60,
                localMinutes.toInt() % 60,
            )
            val eventOffset =
                date.atTime(eventTime).atZone(zone).offset.totalSeconds / 60.0
            if (eventOffset == offsetMinutes) return localMinutes
            offsetMinutes = eventOffset
        }
        return wrap(utcMinutes + offsetMinutes)
    }

    private fun utcSolarMinutes(
        date: LocalDate,
        latitude: Double,
        longitude: Double,
        sunrise: Boolean,
    ): Double? {
        val longitudeHour = longitude / 15.0
        val t = date.dayOfYear + ((if (sunrise) 6.0 else 18.0) - longitudeHour) / 24.0
        val meanAnomaly = 0.9856 * t - 3.289
        val solarLongitude = wrapDegrees(
            meanAnomaly +
                1.916 * sin(radians(meanAnomaly)) +
                0.020 * sin(radians(2 * meanAnomaly)) +
                282.634,
        )
        val rightAscension = wrapDegrees(
            degrees(atan(0.91764 * tan(radians(solarLongitude)))),
        )
        val localQuadrant = floor(solarLongitude / 90) * 90
        val rightAscensionQuadrant = floor(rightAscension / 90) * 90
        val rightAscensionHours =
            (rightAscension + localQuadrant - rightAscensionQuadrant) / 15.0
        val declinationSin = 0.39782 * sin(radians(solarLongitude))
        val declinationCos = cos(asin(declinationSin))
        val latitudeRadians = radians(latitude)
        val cosineHourAngle =
            (cos(radians(90.833)) - declinationSin * sin(latitudeRadians)) /
                (declinationCos * cos(latitudeRadians))

        if (cosineHourAngle < -1 || cosineHourAngle > 1) return null

        val hourAngle = if (sunrise) {
            360 - degrees(acos(cosineHourAngle))
        } else {
            degrees(acos(cosineHourAngle))
        }
        val localMeanTime =
            hourAngle / 15.0 + rightAscensionHours - 0.06571 * t - 6.622
        return wrap((localMeanTime - longitudeHour) * 60.0)
    }

    private fun hasSunAboveHorizon(
        date: LocalDate,
        latitude: Double,
        longitude: Double,
        sunrise: Boolean,
    ): Boolean {
        val longitudeHour = longitude / 15.0
        val t = date.dayOfYear + ((if (sunrise) 6.0 else 18.0) - longitudeHour) / 24.0
        val meanAnomaly = 0.9856 * t - 3.289
        val solarLongitude = wrapDegrees(
            meanAnomaly +
                1.916 * sin(radians(meanAnomaly)) +
                0.020 * sin(radians(2 * meanAnomaly)) +
                282.634,
        )
        val declinationSin = 0.39782 * sin(radians(solarLongitude))
        val declinationCos = cos(asin(declinationSin))
        val latitudeRadians = radians(latitude)
        val cosineHourAngle =
            (cos(radians(90.833)) - declinationSin * sin(latitudeRadians)) /
                (declinationCos * cos(latitudeRadians))
        return cosineHourAngle < -1
    }

    private fun realToSolar(
        minute: Double,
        today: SolarEvents,
        yesterday: SolarEvents,
        tomorrow: SolarEvents,
        sunriseTarget: Double,
        sunsetTarget: Double,
    ): Double? {
        if (
            today.status != SolarEvents.Status.AVAILABLE ||
            sunriseTarget < 0.0 || sunriseTarget >= MINUTES_PER_DAY ||
            sunsetTarget < 0.0 || sunsetTarget >= MINUTES_PER_DAY ||
            sunriseTarget >= sunsetTarget
        ) return null

        val sunrise = today.sunrise ?: return null
        val sunset = today.sunset ?: return null
        if (minute in sunrise..sunset) {
            return remap(minute, sunrise, sunset, sunriseTarget, sunsetTarget)
        }
        if (minute < sunrise) {
            val previousSunset = yesterday.sunset ?: return null
            return remap(
                minute,
                previousSunset - MINUTES_PER_DAY,
                sunrise,
                sunsetTarget - MINUTES_PER_DAY,
                sunriseTarget,
            )
        }
        val nextSunrise = tomorrow.sunrise ?: return null
        return remap(
            minute,
            sunset,
            nextSunrise + MINUTES_PER_DAY,
            sunsetTarget,
            sunriseTarget + MINUTES_PER_DAY,
        )
    }

    private fun remap(
        value: Double,
        sourceStart: Double,
        sourceEnd: Double,
        targetStart: Double,
        targetEnd: Double,
    ) = targetStart + (value - sourceStart) / (sourceEnd - sourceStart) *
        (targetEnd - targetStart)

    private fun formatClock(minutes: Double, use24HourTime: Boolean): String {
        val minuteOfDay = wrap(minutes).roundToInt() % 1440
        val hour24 = minuteOfDay / 60
        val hour = if (use24HourTime) hour24 else (hour24 % 12).let { if (it == 0) 12 else it }
        val clock = if (use24HourTime) {
            "%02d:%02d".format(hour, minuteOfDay % 60)
        } else {
            "%d:%02d".format(hour, minuteOfDay % 60)
        }
        return clock
    }

    private fun formatRealTime(
        now: java.time.ZonedDateTime,
        use24HourTime: Boolean,
    ): String {
        val pattern = if (use24HourTime) "HH:mm" else "h:mm"
        return now.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    private fun wrap(value: Double) = ((value % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
    private fun wrapDegrees(value: Double) = ((value % 360) + 360) % 360
    private fun radians(value: Double) = Math.toRadians(value)
    private fun degrees(value: Double) = Math.toDegrees(value)
    private fun atan(value: Double) = kotlin.math.atan(value)
}
