# WeatherApp — store listing (ASO per the `aso` skill + app-builder §10, rewritten 2026-12-29: title carries primary keyword + snow differentiator at 30/30, short leads with "live weather forecast", full description keyword-front-loaded with the snowdrift walker and Ski Pack use cases)

## Google Play (primary)
- **Title:** Weather — RENAMED 2027-01-01 (Den): plain word, no "App", no keyword format. Localized titles: ru «Погода», es "Tiempo", pt "Clima", hi «मौसम», id "Cuaca", de "Wetter". Launcher label = @string/app_name with the same per-locale values.
- **Short description (80/80):** Live weather forecast: animated rain, snow, sun & wind, snow depth, ski reports.
- **Localized listings (applied live 2027-01-01, readback-verified):** all 7 locales (en-US, ru-RU, es-ES, pt-BR, hi-IN, id, de-DE — the StoryCam set) carry a localized title + short + full description; source = apply_listings.py in the project root. Full description refreshed the same day (one screen, timeline slider, Cheburashka).
- **Category:** Weather
- **Full description:**
Live weather forecast, brought to life. WeatherApp animates the sky above a floating disc: rain and snow fall at the real precipitation rate, sunshine and clouds get their own art, the wind vane points the real wind direction — and when snow piles up, a little walker wades through the drift at the true snow depth, ankle, knee or waist deep.

• Overview — giant temperature, condition art and the week ahead at a glance
• Precipitation — rate, chance and type, an hour-by-hour day scrubber and a week graph; snow depth shown on a 175 cm walker, so a snowfall forecast becomes something you can feel
• Temperature — high and low, feels-like, humidity and dew point, with an hourly graph
• Air — wind speed, gusts and direction, visibility, pressure and air quality (AQI)
• Ski Pack — live conditions and new-snow estimates for 8 Tahoe resorts: Northstar, Palisades Tahoe, Sugar Bowl, Boreal, Heavenly, Kirkwood, Sierra-at-Tahoe and Diamond Peak
• Any place on Earth — GPS for where you are, instant search for anywhere else

Planning a Tahoe ski day? Check the new snow by resort before you drive. Heading out into a storm? Scrub through the day and watch the drift grow around the walker before you go.

No account. No ads. Your location is used only to fetch your local weather and is never stored or shared. Weather data comes live from OpenWeatherMap.

Download WeatherApp and see your weather move.
- **Icon:** icon-512.png (512×512) — moon + cloud, snow falling onto the gold
  disc: the app's hero visual as the brand mark (ASO: recognizable at
  thumbnail size, no text). Adaptive icon in the APK (foreground + #151517 bg).
- **Feature graphic:** feature-graphic.png (1024×500)
- **Phone screenshots (1080×1920, PH gallery order per app-builder §11):**
  1. card-1-hero.png — "Weather in motion" (Overview, real capture)
  2. card-2-precipitation.png — "Snowfall, hour by hour" (core action)
  3. card-3-temperature.png — "Your week at a glance" (proof)
  4. card-4-ski.png — "Fresh snow, every Tahoe resort" (differentiation)
  5. card-5-search.png — "Any city, live weather" (CTA)
  Built 2026-12-27 from REAL emulator captures (screenshots.yml CI artifact,
  Truckee seed, live OpenWeather data) via store/render_cards.py; critique
  gate passed (full-size contact sheet + 300 px). The old Pillow marketing
  renders (shot-*.png) were deleted — §11 bans mockups. Apple-size set
  (1320×2868) alongside as apple-*.png, assets-only (no iOS listing).
- **Privacy policy:** privacy-policy.md (repo URL)
- **Data safety (Play):** Location (approximate + precise) — collected, not
  shared, used only for app functionality (weather for the shown place);
  transmitted to OpenWeatherMap to fetch the forecast. No other data collected.
  No data sold. Data encrypted in transit. No account, no deletion request
  mechanism needed (nothing stored server-side — there is no server).

## Apple App Store fields (prepared, if an iOS version ever ships)
- **Name (20/30):** WeatherApp — Live Weather → Apple counts: "WeatherApp — Live Weather" is 25 chars; use "WeatherApp Live Weather" (23) if the dash build is rejected.
- **Subtitle (29/30):** Animated rain, snow & wind
- **Keywords (100 bytes, validated — no dupes vs name/subtitle, no spaces):**
  forecast,rain,snow,wind,temperature,storm,radar,widget,precipitation,ski
  (71 bytes; terms not in name/subtitle: name has weather/live, subtitle has
  animated/rain/snow/wind — NOTE rain/snow/wind repeat subtitle words and waste
  space on Apple; alternate field without them:
  forecast,storm,radar,widget,precipitation,ski,hourly,daily,alerts,climate — 74 bytes)
- **Promotional text (≤170):** New: the precipitation disc — rain and snow fall at the real rate for your exact place. Live OpenWeatherMap data, no account, no ads.

## Paid feature (DECISION — Muse as product owner, Den delegated 2026-12-25 22:58 PT)
**WeatherApp Pro, $2.99/mo subscription. Hero feature: Ski Pack** (Tahoe
resort snow board: live temp, new-snow estimate, rain/snow call, wind, base
elevation; tap a resort to open it). Supporting Pro features queued: home
widget, hourly precipitation disc, severe-weather alerts.
Rationale: generic weather is commoditized; skiers pay for "will it snow and
how much" — and the precip-type engine is already the app's differentiator.
Billing (Google Play) plugs in at Play launch behind `Pro.BILLING_ENABLED`;
Ski Pack ships open in v0.4.0 as the beta of the paid tier.
