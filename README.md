# Solar Clock

What if sunset was always at the same time every day. Daytime minutes move faster in winter, 
and slower in summer. The web app shows solar time alongside local
civil time, today's sunrise and sunset, and the sun or moon's progress through the day
and night. Choose a location with browser geolocation or enter coordinates, adjust the
target sunrise and sunset times, and choose a 12- or 24-hour display. Preferences are
saved in the browser; the web app has no backend or account system.

## Web app

The website is a React and TypeScript single-page app built with Vite and CSS. Solar
events are calculated in the browser from the selected coordinates and date.

### Run locally

Install Node.js and npm, then from the repository root:

```sh
npm ci
npm run dev
```

Useful project commands:

| Command | Description |
| --- | --- |
| `npm run build` | Type-check and create the production site in `dist/` |
| `npm run preview` | Preview the production build locally |
| `npm run lint` | Run Oxlint |
| `npm test` | Run the Vitest test suite |

### Deployment

The website is hosted on Azure Static Web Apps. The GitHub Actions workflow in
`.github/workflows/` builds the site with `npm run build` and publishes `dist/` on pushes
to `main`. Pull requests also get preview deployments.

## Android widget

The repository also contains a separate native Android home-screen widget, implemented
in Kotlin with Gradle. It shows solar time, local time, sunrise and sunset, and daylight
progress. Its settings and build instructions are in [`android/README.md`](android/README.md).

Use `npm run android:build` to build a debug APK, or `npm run android:deploy` to build
and install it on a connected, authorized Android device. The widget is not part of the
website deployment. A TODO tracks making the Android app or APK available from the main
site; see [`TODO.md`](TODO.md).
