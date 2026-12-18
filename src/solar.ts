export type SolarEvents = {
  sunrise: Date | null
  sunset: Date | null
  solarNoon: Date | null
  status: 'available' | 'polar-day' | 'polar-night'
}

export type ClockTargets = {
  sunriseMinutes: number
  sunsetMinutes: number
}

export type TimeFormat = '12h' | '24h'

export const DEFAULT_TARGETS: ClockTargets = {
  sunriseMinutes: 6 * 60,
  sunsetMinutes: 18 * 60 + 30,
}

const toRadians = (degrees: number) => (degrees * Math.PI) / 180
const toDegrees = (radians: number) => (radians * 180) / Math.PI

export function validateCoordinates(latitude: number, longitude: number) {
  return (
    Number.isFinite(latitude) &&
    Number.isFinite(longitude) &&
    latitude >= -90 &&
    latitude <= 90 &&
    longitude >= -180 &&
    longitude <= 180
  )
}

export function validateTargets(targets: ClockTargets) {
  const validRange = (value: number) =>
    Number.isFinite(value) && value >= 0 && value < 24 * 60

  return (
    validRange(targets.sunriseMinutes) &&
    validRange(targets.sunsetMinutes) &&
    targets.sunriseMinutes < targets.sunsetMinutes
  )
}

export function timeStringToMinutes(value: string) {
  const match = /^([01]\d|2[0-3]):([0-5]\d)$/.exec(value)
  if (!match) return null
  return Number(match[1]) * 60 + Number(match[2])
}

export function minutesToTime(value: number) {
  const normalized = ((Math.round(value) % 1440) + 1440) % 1440
  const hours = Math.floor(normalized / 60)
  const minutes = normalized % 60
  return `${String(hours).padStart(2, '0')}:${String(minutes).padStart(2, '0')}`
}

function calculateUtcSolarMinutes(
  date: Date,
  latitude: number,
  longitude: number,
  sunrise: boolean,
) {
  const year = date.getFullYear()
  const month = date.getMonth()
  const day = date.getDate()
  const dayOfYear =
    Math.floor((Date.UTC(year, month, day) - Date.UTC(year, 0, 0)) / 86400000)

  const lngHour = longitude / 15
  const t = dayOfYear + ((sunrise ? 6 : 18) - lngHour) / 24
  const meanAnomaly = 0.9856 * t - 3.289
  let longitudeSun =
    meanAnomaly +
    1.916 * Math.sin(toRadians(meanAnomaly)) +
    0.020 * Math.sin(toRadians(2 * meanAnomaly)) +
    282.634
  longitudeSun = ((longitudeSun % 360) + 360) % 360

  const rightAscension =
    toDegrees(Math.atan(0.91764 * Math.tan(toRadians(longitudeSun))))
  const normalizedAscension = ((rightAscension % 360) + 360) % 360
  const leftQuadrant = Math.floor(longitudeSun / 90) * 90
  const rightQuadrant = Math.floor(normalizedAscension / 90) * 90
  const rightAscensionHours =
    (normalizedAscension + leftQuadrant - rightQuadrant) / 15

  const declinationSin = 0.39782 * Math.sin(toRadians(longitudeSun))
  const declinationCos = Math.cos(Math.asin(declinationSin))
  const zenithCos = Math.cos(toRadians(90.833))
  const latitudeCos = Math.cos(toRadians(latitude))
  const latitudeSin = Math.sin(toRadians(latitude))
  const cosHour =
    (zenithCos - declinationSin * latitudeSin) /
    (declinationCos * latitudeCos)

  if (cosHour < -1) return 'polar-day' as const
  if (cosHour > 1) return 'polar-night' as const

  const hourAngle = sunrise
    ? 360 - toDegrees(Math.acos(cosHour))
    : toDegrees(Math.acos(cosHour))
  const localMeanTime = hourAngle / 15 + rightAscensionHours - 0.06571 * t - 6.622
  let utcMinutes = (localMeanTime - lngHour) * 60
  utcMinutes = ((utcMinutes % 1440) + 1440) % 1440
  return utcMinutes
}

function utcMinutesToLocalDate(date: Date, utcMinutes: number) {
  const year = date.getFullYear()
  const month = date.getMonth()
  const day = date.getDate()
  let offsetMinutes = new Date(year, month, day, 12).getTimezoneOffset()
  let localEvent = new Date(year, month, day)

  for (let attempt = 0; attempt < 2; attempt += 1) {
    const localMinutes = ((utcMinutes - offsetMinutes) % 1440 + 1440) % 1440
    localEvent = new Date(
      year,
      month,
      day,
      Math.floor(localMinutes / 60),
      localMinutes % 60,
    )
    const eventOffset = localEvent.getTimezoneOffset()
    if (eventOffset === offsetMinutes) break
    offsetMinutes = eventOffset
  }

  return localEvent
}

export function calculateSolarEvents(
  date: Date,
  latitude: number,
  longitude: number,
): SolarEvents {
  if (!validateCoordinates(latitude, longitude)) {
    return {
      sunrise: null,
      sunset: null,
      solarNoon: null,
      status: 'polar-night',
    }
  }

  const sunrise = calculateUtcSolarMinutes(date, latitude, longitude, true)
  const sunset = calculateUtcSolarMinutes(date, latitude, longitude, false)

  if (sunrise === 'polar-day' || sunset === 'polar-day') {
    return {
      sunrise: null,
      sunset: null,
      solarNoon: null,
      status: 'polar-day',
    }
  }
  if (sunrise === 'polar-night' || sunset === 'polar-night') {
    return {
      sunrise: null,
      sunset: null,
      solarNoon: null,
      status: 'polar-night',
    }
  }

  const sunriseDate = utcMinutesToLocalDate(date, sunrise)
  const sunsetDate = utcMinutesToLocalDate(date, sunset)
  const noonMinutes = (sunrise + (sunset - sunrise + 1440) % 1440 / 2) % 1440
  const solarNoon = utcMinutesToLocalDate(date, noonMinutes)

  return {
    sunrise: sunriseDate,
    sunset: sunsetDate,
    solarNoon,
    status: 'available',
  }
}

export function localMinutes(date: Date) {
  return date.getHours() * 60 + date.getMinutes() + date.getSeconds() / 60
}

export function calculateNightProgress(
  now: Date,
  today: SolarEvents,
  yesterday: SolarEvents,
  tomorrow: SolarEvents,
) {
  const period = getNightPeriod(now, today, yesterday, tomorrow)
  if (!period) return null
  return (now.getTime() - period.start) / (period.end - period.start)
}

export function calculateSolarMidnight(
  now: Date,
  today: SolarEvents,
  yesterday: SolarEvents,
  tomorrow: SolarEvents,
) {
  const period = getNightPeriod(now, today, yesterday, tomorrow)
  if (!period) return null
  return new Date(period.start + (period.end - period.start) / 2)
}

function getNightPeriod(
  now: Date,
  today: SolarEvents,
  yesterday: SolarEvents,
  tomorrow: SolarEvents,
) {
  if (today.status !== 'available' || !today.sunrise || !today.sunset) return null

  const currentTime = now.getTime()
  const sunrise = today.sunrise.getTime()
  const sunset = today.sunset.getTime()
  let start: number
  let end: number

  if (currentTime < sunrise) {
    if (!yesterday.sunset) return null
    start = yesterday.sunset.getTime()
    end = sunrise
  } else if (currentTime > sunset) {
    if (!tomorrow.sunrise) return null
    start = sunset
    end = tomorrow.sunrise.getTime()
  } else {
    return null
  }

  if (end <= start || currentTime < start || currentTime > end) return null
  return { start, end }
}

function remap(
  value: number,
  sourceStart: number,
  sourceEnd: number,
  targetStart: number,
  targetEnd: number,
) {
  const progress = (value - sourceStart) / (sourceEnd - sourceStart)
  return targetStart + progress * (targetEnd - targetStart)
}

export function realToSolar(
  realDate: Date,
  today: SolarEvents,
  yesterday: SolarEvents,
  tomorrow: SolarEvents,
  targets: ClockTargets = DEFAULT_TARGETS,
) {
  if (!validateTargets(targets) || today.status !== 'available') return null
  if (!today.sunrise || !today.sunset) return null

  const minute = localMinutes(realDate)
  const sunrise = localMinutes(today.sunrise)
  const sunset = localMinutes(today.sunset)

  if (minute >= sunrise && minute <= sunset) {
    return remap(
      minute,
      sunrise,
      sunset,
      targets.sunriseMinutes,
      targets.sunsetMinutes,
    )
  }

  if (minute < sunrise) {
    if (!yesterday.sunset) return null
    const sourceStart = localMinutes(yesterday.sunset) - 1440
    const sourceEnd = sunrise
    const targetStart = targets.sunsetMinutes - 1440
    const targetEnd = targets.sunriseMinutes
    return remap(minute, sourceStart, sourceEnd, targetStart, targetEnd)
  }

  if (!tomorrow.sunrise) return null
  const sourceStart = sunset
  const sourceEnd = localMinutes(tomorrow.sunrise) + 1440
  const targetStart = targets.sunsetMinutes
  const targetEnd = targets.sunriseMinutes + 1440
  return remap(minute, sourceStart, sourceEnd, targetStart, targetEnd)
}

export function formatClock(minutes: number, timeFormat: TimeFormat = '24h') {
  const normalized = ((minutes % 1440) + 1440) % 1440
  const roundedSeconds = Math.round(normalized * 60)
  const hours = Math.floor(roundedSeconds / 3600)
  const mins = Math.floor((roundedSeconds % 3600) / 60)
  const secs = roundedSeconds % 60
  const displayHours =
    timeFormat === '12h' ? (hours % 12 || 12) : hours
  return `${String(displayHours).padStart(timeFormat === '24h' ? 2 : 1, '0')}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
}
