# WeatherApp — Current Requirements (v1.0, 2026-12-30)

Consolidated from Den's feedback in the app/weather chat, 2026-12-25 → 12-30.
This section is the live product spec; the v0.2 wireframe PRD below is history.

## Main screen
1. ONE screen, NO scroll. Everything visible at once: animated scene,
   timeline slider, week strip, PRECIPITATION, WIND & AIR. (Den, 2026-12-30:
   "I asked to put into one screen. No scroll.")
2. Temperature always visible — pinned header: current temp, condition,
   place, H/L; "Search city"; Imperial/Metric toggle, persisted.
3. Compact, thinner typography so the scene stays as large as possible.

## The scene (Cheburashka)
4. Cheburashka — the stop-motion puppet design (Den's reference,
   chebu_ref/cheburashka_stopmotion.jpg) — animated in the CENTER of the
   main screen. Walk cycle when snow is on the ground.
5. Outfits follow the weather: rain → yellow raincoat; snow → walk cycle;
   <= 0 C → winter hat and coat; >= 18 C dry → sunglasses and cap;
   in-between dry → plain puppet.
6. Precipitation falls at the real rate; snow piles into a drift that
   buries him by the true depth on the human scale (175 cm), with a
   CM/IN ruler and a gold marker at the depth; level words ANKLE / KNEE /
   THIGH / HIPS / WAIST / CHEST / NECK.
7. Wind moves the precipitation: more wind -> more sideways drift;
   strong wind -> slanted streaks (blizzard look).

## Timeline slider
8. ONE slider for hours AND days — all 5 forecast days on a single thin
   custom track with a ring thumb and one tick per day.
9. The picked moment is unmistakable: readout "DAY MON D · HH:00 · temp"
   (weekday + calendar date + time) in large type, the picked day
   highlighted in the week strip, and the scene + precipitation block
   glide (animated transition) to that moment. Snow depth accumulates
   up to the picked moment. While dragging, a bubble follows the thumb
   showing the same date + time, updating live. (Den, 2027-01-01: "when
   I move it I have to see somehow status which date and time it
   shows.")
10. A LIVE chip returns to current conditions. Tapping a day in the week
    strip jumps the slider to that day.
11. Day labels appear ONCE: the week strip is the slider's day scale —
    no second label row under the track. (Den, 2026-12-30: "There are 2
    times Days labels listed, let's align and merge them.") Each day's
    tick sits at the CENTER of that day's strip segment, directly under
    its label — same segment math (equal segments, same inset) for the
    track and the strip. (Den, 2027-01-01: boundary ticks sat half a
    segment from the labels and read as misaligned.)

## Precipitation / Wind & Air blocks
12. PRECIPITATION: RATE (in/day or mm/day) / CHANCE % / TYPE (SNOW/RAIN/
    NONE) / SNOW DEPTH when >= 1 cm.
13. WIND & AIR: WIND (speed + direction) / GUST / AQI / VISIBILITY.

## Ski Pack
14. Ski Pack lives on its OWN pager slide (swipe left; dots show the
    slide). Cheburashka on a SNOWBOARD when there is fresh snow, on a
    MOUNTAIN BIKE when the resorts average >= +10 C; one-line verdict;
    8 Tahoe resorts with temp / new snow / wind; tapping a resort loads
    it as the place.

## Data
15. OpenWeather free tier, no backend, API key built in (CI secret).
    City search + GPS auto-detect; last place and units on-device only.

## Monetization
16. Free app. Pro $2.99/mo planned (Ski Pack is the hero feature),
    billing flag off until the Play payments profile is completed.
    No paid-upfront price (Play minimum $0.99; verdict 2026-12-30).

## Release gate — how we know it is not broken (Den, 2026-12-30)
17. Every release passes an automated smoke gate on the emulator
    captures BEFORE promotion to production: the UI hierarchy dump must
    contain PRECIPITATION, WIND & AIR, RATE, VISIBILITY, the Time
    slider and >= 5 day columns, all within screen bounds, and the
    post-drag dump must show the slider readout with a calendar date
    and time (captures/smoke.txt, produced by
    scripts/capture_screenshots.sh).
    A build that fails the gate is deleted, never promoted.
18. The GitHub release page is complete — screenshots + animation
    embedded and attached — BEFORE the release is reported done.
19. The app is named "Weather" — launcher label and Play title are the
    plain word, localized per locale (ru «Погода», es "Tiempo",
    pt "Clima", hi «मौसम», id "Cuaca", de "Wetter"). No "App" in the
    name. The package id stays app.weatherapp. (Den, 2027-01-01.)
20. The app follows the SYSTEM locale in 7 locales (en, ru, es, pt,
    hi, id, de — the Play listing set). EVERYTHING user-visible is
    translated: block labels, the slider readout AND the drag bubble,
    weekday and month names, compass points, AQI and snow-depth level
    words, the Ski slide, search, onboarding and errors; weather
    descriptions come localized from OpenWeather (lang parameter).
    The smoke gate captures the main screen in Russian and asserts
    the RU labels are composed, on-screen and unclipped.
    (Den, 2027-01-01.)

---

# Weather Disc — Android App PRD (v0.2, wireframe stage)

## Structure (from Den's 4 screenshots, 2026-12-25)
Swipe pager, one metric per page, identical template (Screen I):
3D animated visual on top (value drives animation) → gold panel (headline row
highlighted, other fields below, missing data = "--") → week graph →
scrubber over TODAY..THU → DAY/WEEK toggle.
- Overview: giant gold temp number, 3D cloud+moon visual, condition label,
  8-day strip (TODAY..FRI, icon + high/low per day)
- Temperature: giant gold number; TEMPERATURE / HIGH / LOW / FEELS LIKE /
  HUMIDITY / DEW POINT
- Precipitation: falling rain/snow onto floating disc; RATE / CHANCE / TYPE
- Air: animated wind vane — arrow points wind direction, spin speed = wind
  speed; WIND SPEED / WIND GUST / WIND DIRECTION / VISIBILITY / PRESSURE /
  AQI / POLLEN

Style reference: user screenshot 2026-12-25 — dark screen, floating disc/island,
precipitation falling onto it, "Precipitation" panel: RATE (in/day) / CHANCE % / TYPE,
day-week graph with DAY/WEEK toggle.

## Requirements → wireframe mapping
1. Animated precipitation disc like the screenshot — Screen B (Snow), C (Rain)
2. Precipitation LEVEL drives animation: drop/flake count, size, fall speed and
   disc cap thickness scale with RATE — Screen D (Drizzle / Moderate / Heavy)
3. Temperature on the same main screen, same visual level as precipitation — B, C
   (large temp, feels-like, H/L, hourly strip)
4. Ask location permission, detect current location — Screen A (in-app primer +
   system dialog), B/C header shows GPS place
5. Search any city/place by name — Screen E (search bar, results with temps,
   "Use my location" row)
6. States: permission denied → manual search fallback; no results; loading;
   offline/error — Screen F

## Data / platform (build stage, after wireframe approval)
- Android, Kotlin + Jetpack Compose, Material 3 stock components (app-builder §7)
- Location: Fused Location Provider, ACCESS_COARSE_LOCATION (fine only if user taps "precise")
- **NO backend.** App calls the provider directly over HTTPS; location stays on
  device (only lat/lon of the shown place goes to the provider, inherent to any
  weather API); favourites/recents/cache in local storage only. A backend would
  only be needed for a secret paid key, push alerts, or cross-device sync —
  none in v1.
- **Provider: OpenWeather — Den's decision 2026-12-25, supersedes Open-Meteo.**
  API key BUILT IN (compiled into the APK from the CI secret
  `OPENWEATHER_API_KEY`, never committed to the repo). Den accepted the
  embedded-key trade-off for the prototype. Endpoints (free tier, data/2.5):
  weather, forecast (5d/3h, daily aggregates computed on-device), geo/1.0
  direct+reverse, air_pollution. Dew point is not in data/2.5 → computed
  on-device (Magnus formula from temp+humidity). Pollen not offered → "--".
  Below is the earlier Open-Meteo analysis, kept for the record:
  Open-Meteo (checked 2026-12-25) — no API key, no signup.
  Forecast API: temp, feels-like, humidity, dew point, precip rate / probability /
  type (weather code), wind speed / gust / direction, visibility, pressure,
  hourly + daily. Geocoding API: city search. Air Quality API: US AQI.
  Caveats: (1) free tier = non-commercial only, 10k calls/day per IP, no uptime
  guarantee, CC BY 4.0 attribution in-app; personal use is fine — a commercial
  public release needs their paid plan or self-hosting (Open-Meteo is open
  source), decided only if/when releasing. (2) Pollen is Europe-only in
  Open-Meteo → US shows "--", exactly as in Den's screenshots.
  Alternatives rejected for v1: OpenWeather / Tomorrow.io / WeatherAPI.com —
  all need an API key (a key shipped in an APK can be extracted; hiding it
  properly would force a backend proxy).
- Build route: app-builder skill — AI Studio first, then GitHub CI, emulator smoke, real-phone gate
