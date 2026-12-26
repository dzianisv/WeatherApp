# Weather Disc — prototype v0.1.0

Android (Kotlin + Jetpack Compose) weather app in the style of the reference
screenshots: swipe pages Overview / Temperature / Precipitation / Air, each with
an animated visual driven by the live value, a gold data panel, a week graph,
a day scrubber and a DAY/WEEK toggle.

- Provider: **OpenWeather** (data/2.5 weather + forecast, geo/1.0 search,
  air_pollution). No backend — the app calls OpenWeather directly.
- **Built-in key:** the API key is compiled in via `BuildConfig` from the CI
  secret `OPENWEATHER_API_KEY` (or `openweather.key=` in `local.properties`).
  It is never committed to this repo. A build without the key shows an
  "API key missing" screen.
- Location: permission primer → system dialog → GPS weather; deny falls back
  to city search. Dew point computed on-device (Magnus); pollen = "--"
  (not offered by OpenWeather).
- Precipitation disc animation: particle count/size/speed and cap scale with
  the day's precipitation rate (in/day); snow vs rain from the forecast.

CI: `Android PR` builds a debug APK on every push; tagging `v*` publishes a
release APK (debug-signed prototype).
