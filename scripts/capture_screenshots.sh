#!/usr/bin/env bash
# Real-capture pipeline for store cards (app-builder §11: real captures only).
# Runs inside the emulator step of screenshots.yml. Seeds the app with a
# fixed city (Truckee — Den's test location) so no GPS/permission flow is
# involved, opens every pager page, and screencaps each one.
set -ux
mkdir -p captures

adb shell wm size 1080x1920
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0


# The emulator's launcher can throw an ANR dialog ("... isn't responding")
# that eats every following tap and sits on every capture (it ruined the
# whole v0.5.10 run). Dismiss it via "Wait" whenever it is on screen.
dismiss_anr() {
  for j in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    if grep -q "isn't responding" /tmp/ui.xml; then
      adb shell input tap 350 1105
      sleep 3
    else
      break
    fi
  done
}


# Capture with verification: if the ANR dialog is on screen AFTER the shot,
# dismiss it and retake — a dialog can land between the pre-check and the
# screencap (it did on the v0.5.14 run).
snap() {
  for try in 1 2 3; do
    dismiss_anr
    adb exec-out screencap -p > "$1"
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    grep -q "isn't responding" /tmp/ui.xml || break
  done
  dismiss_anr
}

adb install -r app/build/outputs/apk/debug/app-debug.apk

# Seed SharedPreferences before first launch: onboarded, city mode, Truckee.
cat > /tmp/weatherapp.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="onboarded" value="true" />
    <string name="mode">city</string>
    <string name="units">imperial</string>
    <float name="lat" value="39.2966" />
    <float name="lon" value="-120.113" />
    <string name="name">Truckee</string>
</map>
XML
adb push /tmp/weatherapp.xml /data/local/tmp/weatherapp.xml
adb shell "run-as app.weatherapp mkdir -p shared_prefs && run-as app.weatherapp cp /data/local/tmp/weatherapp.xml shared_prefs/weatherapp.xml"

# Wait until the emulator's DNS actually resolves the API host — a first load
# attempted before networking is up lands on the sticky error screen.
for i in $(seq 1 30); do
  adb shell ping -c 1 -W 2 api.openweathermap.org >/dev/null 2>&1 && break
  sleep 3
done

adb shell am start -n app.weatherapp/.MainActivity
# If the error screen is showing anyway, tap its Retry until data loads.
for i in 1 2 3 4; do
  sleep 8
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  if grep -q "Couldn't load weather" /tmp/ui.xml; then
    adb shell input tap 300 1015
  else
    break
  fi
done
sleep 4
dismiss_anr
snap captures/cap-overview.png

# Pager order: 0 Overview, 1 Temperature, 2 Precipitation, 3 Air, 4 Ski Pack.
# Swipes start high (y=600) so the precipitation slider is never grabbed.
adb shell input swipe 880 600 200 600 350; sleep 4
dismiss_anr
snap captures/cap-temperature.png
adb shell input swipe 880 600 200 600 350; sleep 4
dismiss_anr
snap captures/cap-precipitation.png
# Record the first pass too — live weather decides which pass has a scene
# worth animating; the release build picks the better recording.
adb shell screenrecord --size 540x960 --time-limit 6 /sdcard/anim1.mp4 >/dev/null 2>&1 || true
adb pull /sdcard/anim1.mp4 captures/animation1.mp4 >/dev/null 2>&1 || true
adb shell input swipe 880 600 200 600 350; sleep 4
dismiss_anr
snap captures/cap-air.png
adb shell input swipe 880 600 200 600 350; sleep 14
dismiss_anr
snap captures/cap-ski.png

# Back to page 0, then open Search via its real UI bounds.
for i in 1 2 3 4; do adb shell input swipe 200 600 880 600 350; sleep 1; done
sleep 2
adb shell uiautomator dump /sdcard/ui.xml
adb pull /sdcard/ui.xml /tmp/ui.xml
python3 - <<'PY'
import re
xml = open('/tmp/ui.xml').read()
m = re.search(r'text="Search city"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
if m:
    x = (int(m.group(1)) + int(m.group(3))) // 2
    y = (int(m.group(2)) + int(m.group(4))) // 2
    print(f"TAP {x} {y}")
else:
    print("TAP 880 150")
PY
TAP=$(python3 - <<'PY'
import re
xml = open('/tmp/ui.xml').read()
m = re.search(r'text="Search city"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
if m:
    print((int(m.group(1)) + int(m.group(3))) // 2, (int(m.group(2)) + int(m.group(4))) // 2)
else:
    print(880, 150)
PY
)
adb shell input tap $TAP
sleep 2
adb shell input tap 540 345
sleep 1
adb shell input text "Truckee"
sleep 5
adb shell input keyevent 4
sleep 1
dismiss_anr
snap captures/cap-search.png

# Second pass: the snowdrift man only exists in a snow scene. Re-seed to
# Kirkwood (7,800 ft) where the storm is all snow, open Precipitation and
# drag the day scrubber to the end so the drift is at its deepest.
adb shell am force-stop app.weatherapp
cat > /tmp/weatherapp.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="onboarded" value="true" />
    <string name="mode">city</string>
    <string name="units">imperial</string>
    <float name="lat" value="38.6838" />
    <float name="lon" value="-120.0654" />
    <string name="name">Kirkwood</string>
</map>
XML
adb push /tmp/weatherapp.xml /data/local/tmp/weatherapp.xml
adb shell "run-as app.weatherapp cp /data/local/tmp/weatherapp.xml shared_prefs/weatherapp.xml"
adb shell am start -n app.weatherapp/.MainActivity
for i in 1 2 3 4; do
  sleep 8
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  if grep -q "Couldn't load weather" /tmp/ui.xml; then
    adb shell input tap 300 1015
  else
    break
  fi
done
sleep 4
adb shell input swipe 880 600 200 600 350; sleep 4
adb shell input swipe 880 600 200 600 350; sleep 4
adb shell input swipe 150 1660 980 1660 600; sleep 3
dismiss_anr
snap captures/cap-precipitation-snow.png
# Animation proof: 6 seconds of the actual walk (man + Cheburashka in the
# drift), recorded off the emulator screen, converted to GIF in the workflow.
adb shell screenrecord --size 540x960 --time-limit 6 /sdcard/anim.mp4 >/dev/null 2>&1 || true
adb pull /sdcard/anim.mp4 captures/animation.mp4 >/dev/null 2>&1 || true
ls -la captures/
