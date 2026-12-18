import { describe, expect, it } from 'vitest'
import {
  DEFAULT_TARGETS,
  formatClock,
  calculateSolarEvents,
  calculateNightProgress,
  calculateSolarMidnight,
  localMinutes,
  realToSolar,
  timeStringToMinutes,
  validateCoordinates,
  validateTargets,
  type SolarEvents,
} from './solar'

function event(date: Date): SolarEvents {
  return {
    sunrise: date,
    sunset: date,
    solarNoon: date,
    status: 'available',
  }
}

describe('solar settings', () => {
  it('validates geographic coordinates', () => {
    expect(validateCoordinates(47.6062, -122.3321)).toBe(true)
    expect(validateCoordinates(91, 0)).toBe(false)
    expect(validateCoordinates(0, 181)).toBe(false)
  })

  it('requires sunrise before sunset', () => {
    expect(validateTargets(DEFAULT_TARGETS)).toBe(true)
    expect(validateTargets({ sunriseMinutes: 1200, sunsetMinutes: 600 })).toBe(false)
  })

  it('parses target time strings', () => {
    expect(timeStringToMinutes('06:00')).toBe(360)
    expect(timeStringToMinutes('18:30')).toBe(1110)
    expect(timeStringToMinutes('25:00')).toBeNull()
  })

  it('formats solar clock values', () => {
    expect(formatClock(6 * 60)).toBe('06:00:00')
    expect(formatClock(18 * 60 + 30)).toBe('18:30:00')
  })

  it('formats solar clock values in 12-hour time', () => {
    expect(formatClock(0, '12h')).toBe('12:00:00')
    expect(formatClock(12 * 60, '12h')).toBe('12:00:00')
    expect(formatClock(13 * 60 + 5, '12h')).toBe('1:05:00')
  })
})

describe('solar-time mapping', () => {
  it('reports Seattle solar noon around local midday', () => {
    const events = calculateSolarEvents(new Date(2026, 11, 17), 47.6062, -122.3321)
    const solarNoon = events.solarNoon

    expect(events.status).toBe('available')
    expect(solarNoon).not.toBeNull()
    if (!solarNoon) throw new Error('Expected solar noon for Seattle')
    expect(localMinutes(solarNoon)).toBeGreaterThan(11 * 60 + 30)
    expect(localMinutes(solarNoon)).toBeLessThan(12 * 60 + 30)
  })

  it('maps real sunrise and sunset exactly to configured targets', () => {
    const todaySunrise = new Date(2026, 0, 15, 7, 0)
    const todaySunset = new Date(2026, 0, 15, 17, 30)
    const today: SolarEvents = {
      ...event(todaySunrise),
      sunrise: todaySunrise,
      sunset: todaySunset,
    }
    const yesterday: SolarEvents = event(new Date(2026, 0, 14, 17, 30))
    yesterday.sunset = new Date(2026, 0, 14, 16, 30)
    const tomorrow: SolarEvents = event(new Date(2026, 0, 16, 7, 30))

    expect(realToSolar(todaySunrise, today, yesterday, tomorrow)).toBe(360)
    expect(realToSolar(todaySunset, today, yesterday, tomorrow)).toBe(1110)
  })

  it('maps across midnight without returning invalid values', () => {
    const todaySunrise = new Date(2026, 0, 15, 6, 30)
    const todaySunset = new Date(2026, 0, 15, 18, 30)
    const today: SolarEvents = {
      ...event(todaySunrise),
      sunrise: todaySunrise,
      sunset: todaySunset,
    }
    const yesterday: SolarEvents = event(new Date(2026, 0, 14, 18, 30))
    yesterday.sunset = new Date(2026, 0, 14, 18, 30)
    const tomorrow: SolarEvents = event(new Date(2026, 0, 16, 6, 30))

    expect(realToSolar(new Date(2026, 0, 15, 0, 0), today, yesterday, tomorrow)).not.toBeNull()
    expect(realToSolar(new Date(2026, 0, 15, 23, 59), today, yesterday, tomorrow)).not.toBeNull()
  })
})

describe('nighttime moon progress', () => {
  it('uses the entire sunset-to-sunrise interval across midnight', () => {
    const today: SolarEvents = {
      sunrise: new Date('2026-01-15T06:00:00Z'),
      sunset: new Date('2026-01-15T18:00:00Z'),
      solarNoon: null,
      status: 'available',
    }
    const yesterday = {
      ...today,
      sunrise: new Date('2026-01-14T06:00:00Z'),
      sunset: new Date('2026-01-14T18:00:00Z'),
    }
    const tomorrow = {
      ...today,
      sunrise: new Date('2026-01-16T06:00:00Z'),
      sunset: new Date('2026-01-16T18:00:00Z'),
    }

    expect(calculateNightProgress(new Date('2026-01-15T23:00:00Z'), today, yesterday, tomorrow))
      .toBeCloseTo(5 / 12)
    expect(calculateSolarMidnight(new Date('2026-01-15T23:00:00Z'), today, yesterday, tomorrow))
      .toEqual(new Date('2026-01-16T00:00:00Z'))

    const nextDay = {
      ...today,
      sunrise: new Date('2026-01-16T06:00:00Z'),
      sunset: new Date('2026-01-16T18:00:00Z'),
    }
    expect(calculateNightProgress(new Date('2026-01-16T00:00:00Z'), nextDay, today, tomorrow))
      .toBeCloseTo(0.5)
    expect(calculateSolarMidnight(new Date('2026-01-16T00:00:00Z'), nextDay, today, tomorrow))
      .toEqual(new Date('2026-01-16T00:00:00Z'))
    expect(calculateNightProgress(new Date('2026-01-15T12:00:00Z'), today, yesterday, tomorrow))
      .toBeNull()
    expect(calculateSolarMidnight(new Date('2026-01-15T12:00:00Z'), today, yesterday, tomorrow))
      .toBeNull()
  })

  it('uses elapsed time through a daylight-saving transition', () => {
    const today: SolarEvents = {
      sunrise: new Date('2026-03-07T06:30:00-08:00'),
      sunset: new Date('2026-03-07T17:30:00-08:00'),
      solarNoon: null,
      status: 'available',
    }
    const yesterday = {
      ...today,
      sunrise: new Date('2026-03-06T06:30:00-08:00'),
      sunset: new Date('2026-03-06T17:30:00-08:00'),
    }
    const tomorrow = {
      ...today,
      sunrise: new Date('2026-03-08T07:30:00-07:00'),
      sunset: new Date('2026-03-08T19:30:00-07:00'),
    }

    expect(calculateNightProgress(new Date('2026-03-07T23:30:00-08:00'), today, yesterday, tomorrow))
      .toBeCloseTo(6 / 13)
    expect(calculateSolarMidnight(new Date('2026-03-07T23:30:00-08:00'), today, yesterday, tomorrow))
      .toEqual(new Date('2026-03-08T08:00:00Z'))
  })
})
