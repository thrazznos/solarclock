import { useEffect, useMemo, useState } from 'react'
import './solar.css'
import {
  calculateSolarEvents,
  calculateNightProgress,
  calculateSolarMidnight,
  DEFAULT_TARGETS,
  formatClock,
  realToSolar,
  timeStringToMinutes,
  validateCoordinates,
  type ClockTargets,
  type TimeFormat,
} from './solar'

type Settings = {
  latitude: number
  longitude: number
  locationName: string
  targets: ClockTargets
  showRealTime: boolean
  showSunVisual: boolean
  timeFormat: TimeFormat
}

const SETTINGS_KEY = 'solarclock.settings'
const DEFAULT_SETTINGS: Settings = {
  latitude: 47.6062,
  longitude: -122.3321,
  locationName: 'Seattle',
  targets: DEFAULT_TARGETS,
  showRealTime: false,
  showSunVisual: true,
  timeFormat: '24h',
}

function loadSettings(): Settings {
  try {
    const saved = localStorage.getItem(SETTINGS_KEY)
    if (!saved) return DEFAULT_SETTINGS
    const parsed = JSON.parse(saved) as Partial<Settings>
    if (
      typeof parsed.latitude !== 'number' ||
      typeof parsed.longitude !== 'number' ||
      !validateCoordinates(parsed.latitude, parsed.longitude)
    ) return DEFAULT_SETTINGS
    return {
      ...DEFAULT_SETTINGS,
      ...parsed,
      targets: parsed.targets ?? DEFAULT_TARGETS,
      timeFormat: parsed.timeFormat === '12h' ? '12h' : '24h',
    }
  } catch {
    return DEFAULT_SETTINGS
  }
}

function formatEvent(date: Date | null, timeFormat: TimeFormat) {
  if (!date) return 'Unavailable'
  return formatLocalTime(date, timeFormat, false)
}

function formatLocalTime(date: Date, timeFormat: TimeFormat, showSeconds: boolean) {
  const hours = date.getHours()
  const displayHours = timeFormat === '12h' ? (hours % 12 || 12) : hours
  const parts = [
    String(displayHours).padStart(timeFormat === '24h' ? 2 : 1, '0'),
    String(date.getMinutes()).padStart(2, '0'),
  ]
  if (showSeconds) parts.push(String(date.getSeconds()).padStart(2, '0'))
  return parts.join(':')
}

function makeRelativeDate(date: Date, days: number) {
  const copy = new Date(date)
  copy.setDate(copy.getDate() + days)
  return copy
}

function getArcPosition(progress: number) {
  return {
    x: 50 + 500 * progress,
    y: 155 - 510 * progress * (1 - progress),
  }
}

function App() {
  const [settings, setSettings] = useState(loadSettings)
  const [now, setNow] = useState(() => new Date())
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [aboutOpen, setAboutOpen] = useState(false)
  const [status, setStatus] = useState('')
  const [draftLatitude, setDraftLatitude] = useState(String(settings.latitude))
  const [draftLongitude, setDraftLongitude] = useState(String(settings.longitude))
  const [draftSunrise, setDraftSunrise] = useState(
    `${String(Math.floor(settings.targets.sunriseMinutes / 60)).padStart(2, '0')}:${String(settings.targets.sunriseMinutes % 60).padStart(2, '0')}`,
  )
  const [draftSunset, setDraftSunset] = useState(
    `${String(Math.floor(settings.targets.sunsetMinutes / 60)).padStart(2, '0')}:${String(settings.targets.sunsetMinutes % 60).padStart(2, '0')}`,
  )

  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 1000)
    return () => window.clearInterval(timer)
  }, [])

  useEffect(() => {
    if (!aboutOpen) return
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setAboutOpen(false)
    }
    window.addEventListener('keydown', closeOnEscape)
    return () => window.removeEventListener('keydown', closeOnEscape)
  }, [aboutOpen])

  useEffect(() => {
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(settings))
  }, [settings])

  const events = useMemo(() => ({
    today: calculateSolarEvents(now, settings.latitude, settings.longitude),
    yesterday: calculateSolarEvents(makeRelativeDate(now, -1), settings.latitude, settings.longitude),
    tomorrow: calculateSolarEvents(makeRelativeDate(now, 1), settings.latitude, settings.longitude),
  }), [now, settings.latitude, settings.longitude])

  const solarMinutes = realToSolar(
    now,
    events.today,
    events.yesterday,
    events.tomorrow,
    settings.targets,
  )

  const sunProgress = useMemo(() => {
    if (events.today.status !== 'available' || !events.today.sunrise || !events.today.sunset) return null
    const start = events.today.sunrise.getTime()
    const end = events.today.sunset.getTime()
    const current = now.getTime()
    if (current < start || current > end) return null
    return (current - start) / (end - start)
  }, [events.today, now])
  const moonProgress = useMemo(
    () => calculateNightProgress(now, events.today, events.yesterday, events.tomorrow),
    [now, events.today, events.yesterday, events.tomorrow],
  )
  const solarMidnight = useMemo(
    () => calculateSolarMidnight(now, events.today, events.yesterday, events.tomorrow),
    [now, events.today, events.yesterday, events.tomorrow],
  )
  const sunPosition = sunProgress === null ? null : getArcPosition(sunProgress)
  const moonPosition = moonProgress === null ? null : getArcPosition(moonProgress)
  const centerEventLabel = moonProgress === null ? 'Solar noon' : 'Solar midnight'
  const centerEvent = moonProgress === null ? events.today.solarNoon : solarMidnight

  const useGeolocation = () => {
    if (!navigator.geolocation) {
      setStatus('Geolocation is not available in this browser.')
      return
    }
    setStatus('Finding your location...')
    navigator.geolocation.getCurrentPosition(
      (position) => {
        const latitude = position.coords.latitude
        const longitude = position.coords.longitude
        setSettings((current) => ({ ...current, latitude, longitude, locationName: 'Current location' }))
        setDraftLatitude(latitude.toFixed(4))
        setDraftLongitude(longitude.toFixed(4))
        setStatus('Location updated.')
      },
      () => setStatus('Location permission was denied. Enter coordinates manually.'),
      { enableHighAccuracy: false, timeout: 10000, maximumAge: 300000 },
    )
  }

  const saveLocation = () => {
    const latitude = Number(draftLatitude)
    const longitude = Number(draftLongitude)
    if (!validateCoordinates(latitude, longitude)) {
      setStatus('Enter a valid latitude and longitude.')
      return
    }
    setSettings((current) => ({ ...current, latitude, longitude, locationName: 'Custom location' }))
    setStatus('Location updated.')
  }

  const saveTargets = () => {
    const sunriseMinutes = timeStringToMinutes(draftSunrise)
    const sunsetMinutes = timeStringToMinutes(draftSunset)
    if (sunriseMinutes === null || sunsetMinutes === null || sunriseMinutes >= sunsetMinutes) {
      setStatus('Sunrise must be earlier than sunset.')
      return
    }
    setSettings((current) => ({ ...current, targets: { sunriseMinutes, sunsetMinutes } }))
    setStatus('Solar targets updated.')
  }

  const resetSettings = () => {
    setSettings(DEFAULT_SETTINGS)
    setDraftLatitude(String(DEFAULT_SETTINGS.latitude))
    setDraftLongitude(String(DEFAULT_SETTINGS.longitude))
    setDraftSunrise('06:00')
    setDraftSunset('18:30')
    setStatus('Defaults restored.')
  }

  const realTime = formatLocalTime(now, settings.timeFormat, true)

  return (
    <main className="app-shell">
      <button className="settings-button" type="button" aria-label="Open settings" onClick={() => setSettingsOpen(true)}>
        <span /><span /><span />
      </button>

      <section className="clock-card" aria-live="polite">
        <p className="eyebrow">SOLAR TIME</p>
        <h1 className="solar-time">{solarMinutes === null ? '--:--:--' : formatClock(solarMinutes, settings.timeFormat)}</h1>
        {settings.showRealTime && (
          <p className="real-time">
            <span className="real-time-label">REAL TIME</span>
            <span>{realTime}</span>
          </p>
        )}
        <p className="date">
          {new Intl.DateTimeFormat(undefined, { weekday: 'long', month: 'long', day: 'numeric' }).format(now)}
        </p>

        {settings.showSunVisual && (
          <div className="sun-visual" aria-label="Sun and moon position through day and night">
            <svg viewBox="0 0 600 190" role="img">
              <path className="sun-arc" d="M 50 155 Q 300 -100 550 155" />
              {sunPosition !== null && (
                <circle
                  className="sun"
                  cx={sunPosition.x}
                  cy={sunPosition.y}
                  r="18"
                />
              )}
              {moonPosition !== null && (
                <g transform={`translate(${moonPosition.x - 22} ${moonPosition.y - 22})`}>
                  <path
                    className="moon-glow"
                    d="M28,3 C15,3 5,13 5,22 C5,32 14,41 24,41 C18,37 14,30 14,22 C14,13 20,6 28,3 Z"
                  />
                  <path
                    className="moon-core"
                    d="M28,6 C17,6 9,13 9,22 C9,30 15,37 23,37 C18,33 16,28 16,22 C16,15 20,9 28,6 Z"
                  />
                  <path
                    className="moon-sparkle"
                    d="M36,9 L37.2,12.2 L40.5,13.4 L37.2,14.6 L36,18 L34.8,14.6 L31.5,13.4 L34.8,12.2 Z"
                  />
                </g>
              )}
              {events.today.status !== 'available' && (
                <text x="300" y="120" textAnchor="middle" className="polar-label">
                  {events.today.status === 'polar-day' ? 'POLAR DAY' : 'POLAR NIGHT'}
                </text>
              )}
              <line x1="48" y1="155" x2="552" y2="155" className="horizon" />
            </svg>
          </div>
        )}

        <div className="event-row">
          <div><span>Sunrise</span><strong>{formatEvent(events.today.sunrise, settings.timeFormat)}</strong></div>
          <div><span>{centerEventLabel}</span><strong>{formatEvent(centerEvent, settings.timeFormat)}</strong></div>
          <div><span>Sunset</span><strong>{formatEvent(events.today.sunset, settings.timeFormat)}</strong></div>
        </div>
        <p className="location">
          {settings.locationName}
          <span> · {settings.latitude.toFixed(4)}, {settings.longitude.toFixed(4)}</span>
        </p>
      </section>

      <footer className="app-footer">
        <a
          className="footer-link"
          href="https://github.com/thrazznos/solarclock"
          target="_blank"
          rel="noreferrer"
        >
          Source on GitHub
        </a>
        <button className="footer-link" type="button" onClick={() => setAboutOpen(true)}>
          About
        </button>
      </footer>

      {aboutOpen && (
        <div
          className="about-backdrop"
          role="presentation"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) setAboutOpen(false)
          }}
        >
          <section
            className="about-panel"
            role="dialog"
            aria-modal="true"
            aria-labelledby="about-title"
            aria-describedby="about-description"
          >
            <div className="panel-heading">
              <div><p className="eyebrow">ABOUT</p><h2 id="about-title">How solar time works</h2></div>
              <button type="button" className="close-button" aria-label="Close about" onClick={() => setAboutOpen(false)}>×</button>
            </div>
            <p id="about-description">
              Solar Clock maps the changing length of daylight to consistent solar-clock
              times throughout the year. It estimates sunrise and sunset from your
              coordinates, which you can provide with browser location or enter yourself,
              then scales the real time between those events onto your chosen solar
              sunrise and sunset.
            </p>
            <p>
              The default targets are 6:00 AM for sunrise and 6:30 PM for sunset, a
              12.5-hour solar day. Adjust them in Settings to suit your preference.
              Nighttime is mapped between sunset and the following sunrise too.
            </p>
          </section>
        </div>
      )}

      {settingsOpen && (
        <div
          className="settings-backdrop"
          role="presentation"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) setSettingsOpen(false)
          }}
        >
          <aside className="settings-panel" aria-label="Clock settings">
            <div className="panel-heading">
              <div><p className="eyebrow">PREFERENCES</p><h2>Solar clock</h2></div>
              <button type="button" className="close-button" aria-label="Close settings" onClick={() => setSettingsOpen(false)}>×</button>
            </div>

            <div className="setting-section">
              <h3>Location</h3>
              <button type="button" className="primary-button" onClick={useGeolocation}>Use current location</button>
              <div className="field-row">
                <label>Latitude<input type="number" min="-90" max="90" step="0.0001" value={draftLatitude} onChange={(event) => setDraftLatitude(event.target.value)} /></label>
                <label>Longitude<input type="number" min="-180" max="180" step="0.0001" value={draftLongitude} onChange={(event) => setDraftLongitude(event.target.value)} /></label>
              </div>
              <button type="button" className="secondary-button" onClick={saveLocation}>Save location</button>
              {status && <p className="status">{status}</p>}
            </div>

            <div className="setting-section">
              <h3>Solar targets</h3>
              <div className="field-row">
                <label>Sunrise<input type="time" value={draftSunrise} onChange={(event) => setDraftSunrise(event.target.value)} /></label>
                <label>Sunset<input type="time" value={draftSunset} onChange={(event) => setDraftSunset(event.target.value)} /></label>
              </div>
              <button type="button" className="secondary-button" onClick={saveTargets}>Save targets</button>
            </div>

            <div className="setting-section">
              <h3>Clock format</h3>
              <label className="select-label" htmlFor="time-format">Time display</label>
              <select
                id="time-format"
                value={settings.timeFormat}
                onChange={(event) =>
                  setSettings((current) => ({
                    ...current,
                    timeFormat: event.target.value === '12h' ? '12h' : '24h',
                  }))
                }
              >
                <option value="12h">12-hour</option>
                <option value="24h">24-hour</option>
              </select>
            </div>

            <div className="setting-section toggles">
              <label>
                <span><strong>Real time</strong><small>Show the ordinary clock</small></span>
                <input type="checkbox" checked={settings.showRealTime} onChange={(event) => setSettings((current) => ({ ...current, showRealTime: event.target.checked }))} />
              </label>
              <label>
                <span><strong>Sun and moon visual</strong><small>Show daylight and nighttime position</small></span>
                <input type="checkbox" checked={settings.showSunVisual} onChange={(event) => setSettings((current) => ({ ...current, showSunVisual: event.target.checked }))} />
              </label>
            </div>

            <button type="button" className="reset-button" onClick={resetSettings}>Restore defaults</button>
          </aside>
        </div>
      )}
    </main>
  )
}

export default App
