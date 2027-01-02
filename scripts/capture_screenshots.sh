#!/usr/bin/env bash
# Real-capture pipeline for store cards (app-builder §11: real captures only).
# Runs inside the emulator step of screenshots.yml. Seeds the app with a
# fixed city (Truckee — Den's test location) so no GPS/permission flow is
# involved, and screencaps each section of the single scrolling screen
# (v0.5.30+: no pager — sections are framed by scrolling their title
# into view).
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
  # Tap "Wait" — up to 3 rounds with different strategies, because the
  # parsed bounds center missed the button in the v0.5.31 run (the tap
  # landed just below the row and every capture kept the dialog):
  # round 1 = parsed bounds center, round 2 = the row's usual spot,
  # round 3 = BACK, which dismisses an ANR dialog like Wait does.
  for i in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 0
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 0
    grep -q "isn't responding" /tmp/ui.xml || return 0
    if [ "$i" = "3" ]; then
      adb shell input keyevent 4
    elif [ "$i" = "2" ]; then
      adb shell input tap 540 1045
    else
      local B=$(grep -o 'text="Wait"[^>]*bounds="\[[0-9,]*\]\[[0-9,]*\]"' /tmp/ui.xml | grep -o '\[[0-9,]*\]\[[0-9,]*\]' | head -1)
      if [ -n "$B" ]; then
        local X1=$(echo $B | sed 's/\]\[/,/;s/\[//;s/\]//' | cut -d, -f1)
        local Y1=$(echo $B | sed 's/\]\[/,/;s/\[//;s/\]//' | cut -d, -f2)
        local X2=$(echo $B | sed 's/\]\[/,/;s/\[//;s/\]//' | cut -d, -f3)
        adb shell input tap $(( (X1 + X2) / 2 )) $(( Y1 + 25 ))
      else
        adb shell input tap 540 1045
      fi
    fi
    sleep 2
  done
}
snap() {
  ensure_clean
  adb exec-out screencap -p > "$1"
}

# snap_section FILE TITLE — scroll the single screen down until the
# section whose title text is TITLE is framed near the top, then capture.
# The dump only lists visible nodes, so a title hit means it is on screen;
# if it sits low, one measured drag lifts it to y~350 before the shot.
section_y() {
  grep -o "text=\"$1\"[^>]*bounds=\"\[[0-9,]*\]\[[0-9,]*\]\"" /tmp/ui.xml | grep -o '\[[0-9,]*\]\[[0-9,]*\]' | head -1 | sed 's/\]\[/,/;s/\[//;s/\]//' | cut -d, -f2
}
snap_section() {
  local F=$1; local WANT=$2; local TARGET=${3:-350}
  # Phase 1: scroll down until the title is on screen. Slow swipes
  # (900 ms) — the 300 ms drags flung the list and overshot every
  # section in the v0.5.31 run 3.
  for i in $(seq 1 10); do
    dismiss_anr
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || true
    local Y=$(section_y "$WANT")
    [ -n "$Y" ] && break
    adb shell input swipe 540 1500 540 700 900
    sleep 2
  done
  # Phase 2: frame the title near TARGET, correcting both directions
  # until a fresh dump proves it sits in [TARGET-120, TARGET+450].
  # TARGET differs per section: Temperature and Air carry a figure
  # (and Air a vane) ABOVE their titles, so their titles must sit low
  # or the section head scrolls out of the shot (v0.5.31 run 4).
  local LO=$((TARGET - 120)); local HI=$((TARGET + 450))
  for i in 1 2 3 4; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || true
    local Y=$(section_y "$WANT")
    if [ -z "$Y" ]; then
      adb shell input swipe 540 700 540 1000 900; sleep 2; continue
    fi
    if [ "$Y" -ge "$LO" ] && [ "$Y" -le "$HI" ]; then break; fi
    if [ "$Y" -gt "$HI" ]; then
      local D=$((Y - TARGET)); [ "$D" -gt 900 ] && D=900
      adb shell input swipe 540 1400 540 $((1400 - D)) 900
    else
      adb shell input swipe 540 700 540 $((700 + TARGET - Y)) 900
    fi
    sleep 2
  done
  ensure_clean
  adb shell screencap -p /sdcard/cap.png
  adb pull /sdcard/cap.png "$F" >/dev/null 2>&1
}

adb install -r app/build/outputs/apk/debug/app-debug.apk

# The emulator's Pixel Launcher ANRs chronically and its dialog keeps
# coming back mid-run (v0.5.31 runs 1-2: dismissed for one shot, back
# for the next). The captures never need a launcher — disable it and
# the ANR source is gone. am start still launches the app directly.
# v0.5.37 run: the dialog was back on every shot — the plain disable
# evidently did not stick, and ensure_clean treated a FAILED dump as
# "clean" (a dump fails precisely while a system dialog is up, so the
# check passed blind). Both holes are closed below: disable-user +
# force-stop, re-applied right before the captures, and a failed dump
# now counts as dirty, never clean.
disable_launcher() {
  for pkg in com.google.android.apps.nexuslauncher com.android.launcher3; do
    adb shell pm disable-user --user 0 $pkg >/dev/null 2>&1 || true
    adb shell pm disable $pkg >/dev/null 2>&1 || true
    adb shell am force-stop $pkg >/dev/null 2>&1 || true
  done
}
disable_launcher

# ensure_clean — dismiss until a fresh dump proves no ANR dialog is up;
# call right before every screencap. A failed dump/pull is DIRTY (the
# ANR dialog itself blocks uiautomator), so it retries like a hit.
ensure_clean() {
  for i in 1 2 3 4 5; do
    dismiss_anr
    if adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1; then
      grep -q "isn't responding" /tmp/ui.xml || return 0
    fi
    sleep 1
  done
}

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
disable_launcher
dismiss_anr
snap captures/cap-overview.png

# The Overview section carries the animated scene — record it here.
# Live weather decides which pass has a scene worth animating; the
# release build picks the better recording.
adb shell screenrecord --size 540x960 --time-limit 6 /sdcard/anim1.mp4 >/dev/null 2>&1 || true
adb pull /sdcard/anim1.mp4 captures/animation1.mp4 >/dev/null 2>&1 || true

# v0.5.32: the app is ONE screen with no scroll (Den) — the overview
# shot above IS the whole app. Wait for the ski data to load, then
# take the definitive full-screen shot.
sleep 8
dismiss_anr
snap captures/cap-overview.png
# Diagnostic: keep the UI hierarchy with the artifact — node bounds
# show whether a section is composed off-screen or absent entirely.
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml captures/ui-pass1.xml >/dev/null 2>&1 || true

# The hour slider (v0.5.39): drag it right and shoot the scrubbed
# state. The slider sits in the row whose label starts as "NOW ·";
# find that row's y from the dump and drag along it.
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
SLIDER=$(python3 - <<'PY'
import re
xml = open('/tmp/ui.xml').read()
m = re.search(r'content-desc="Time slider"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
if m:
    # track sits 12dp into the 26dp slider box: ~46% below its top
    top, bot = int(m.group(2)), int(m.group(4))
    print(top + int((bot - top) * 0.46))
else:
    print(880)
PY
)
adb shell input swipe 480 $SLIDER 830 $SLIDER 600
sleep 2
dismiss_anr
snap captures/cap-slider.png
adb shell uiautomator dump /sdcard/ui-slider.xml >/dev/null 2>&1
adb pull /sdcard/ui-slider.xml captures/ui-slider.xml >/dev/null 2>&1
adb shell input swipe 830 $SLIDER 300 $SLIDER 600
sleep 1

# The Ski Pack is slide 2 of the pager (v0.5.39): swipe left to it,
# shoot, swipe back.
adb shell input swipe 900 1100 200 1100 300
sleep 4
dismiss_anr
snap captures/cap-ski-screen.png
adb shell input swipe 200 1100 900 1100 300
sleep 2

# Search opens from the pinned header.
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
# Kirkwood (7,800 ft) where the storm is all snow.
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
# Animation proof: 6 seconds of the scene (Cheburashka walking the
# drift), then the full Kirkwood screen — scene, panels and ski grid
# in one shot.
adb shell screenrecord --size 540x960 --time-limit 6 /sdcard/anim.mp4 >/dev/null 2>&1 || true
adb pull /sdcard/anim.mp4 captures/animation.mp4 >/dev/null 2>&1 || true
sleep 6
dismiss_anr
disable_launcher
snap captures/cap-overview-snow.png
ls -la captures/


# --- Russian locale pass (localization smoke, Den 2027-01-01) ---
# Switch the system locale, soft-restart the framework, relaunch and
# capture the main screen in Russian. Runs LAST so the EN passes are
# untouched. The smoke gate below asserts the RU labels are composed,
# on-screen and unclipped.
# NOTE: a framework stop/start is NOT enough — on the user emulator
# image shell cannot stop init, so the locale never applied and the
# v0.5.53 RU capture came back in English (gate caught it). A full
# reboot after setting the persistent prop is the reliable route.
adb root >/dev/null 2>&1 || true
sleep 2
adb wait-for-device
adb shell setprop persist.sys.locale ru-RU
adb reboot
adb wait-for-device
for i in $(seq 1 60); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 3
done
sleep 5
disable_launcher
adb shell am force-stop app.weatherapp
adb shell am start -n app.weatherapp/.MainActivity
for i in 1 2 3 4; do
  sleep 8
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  if grep -q "Не удалось загрузить погоду" /tmp/ui.xml; then
    adb shell input tap 300 1015
  else
    break
  fi
done
ensure_clean
snap captures/cap-overview-ru.png
adb shell uiautomator dump /sdcard/ui-ru.xml >/dev/null 2>&1
adb pull /sdcard/ui-ru.xml captures/ui-ru.xml >/dev/null 2>&1
adb shell setprop persist.sys.locale en-US

# SMOKE GATE (PRD release requirement, Den 2026-12-30): the main
# screen must contain every block, composed and on-screen. A build
# that fails this is deleted, never promoted. The verdict lands in
# captures/smoke.txt and in the run log.
python3 - <<'PY'
import xml.etree.ElementTree as ET, sys
try:
    tree = ET.parse('captures/ui-pass1.xml')
except Exception as e:
    open('captures/smoke.txt', 'w').write(f"SMOKE FAIL: no UI dump ({e})\n")
    print("SMOKE FAIL: no UI dump"); sys.exit(0)
nodes = [(n.get('text', ''), n.get('content-desc', ''), n.get('bounds', '')) for n in tree.getroot().iter('node')]
texts = [t for t, d, b in nodes if t]
def has(label):
    return any(t == label for t in texts)
def on_screen(label):
    for t, d, b in nodes:
        if t == label and b:
            ys = [int(x) for x in b.replace('][', ',').strip('[]').split(',')]
            return ys[3] <= 1920
    return False
checks = {
    "PRECIPITATION block": has("PRECIPITATION") and on_screen("PRECIPITATION"),
    "WIND & AIR block": has("WIND & AIR") and on_screen("WIND & AIR"),
    "RATE stat": has("RATE"),
    "VISIBILITY stat": has("VISIBILITY"),
    "Time slider": any(d == "Time slider" for t, d, b in nodes),
    "5+ day columns": sum(1 for t in texts if t in ("TODAY", "MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")) >= 5,
}
# Slider readout after the drag (Den, 2027-01-01): it must show the
# weekday + calendar date + time of the pointed slot, e.g.
# "SUN JAN 3 - 19:00 - 31F". Separators are locale glyphs; match the
# stable parts: a month abbrev and an HH:00 time in one text node.
import re, os
readout_ok = False
if os.path.exists('captures/ui-slider.xml'):
    try:
        stree = ET.parse('captures/ui-slider.xml')
        stexts = [n.get('text', '') for n in stree.getroot().iter('node') if n.get('text')]
        readout_ok = any(re.search(r'(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC) \d{1,2}', t)
                         and re.search(r'\d{1,2}:00', t) for t in stexts)
    except Exception:
        readout_ok = False
checks["Slider date+time readout"] = readout_ok
# Russian locale pass: labels composed, on-screen, nothing clipped
# past the right screen edge.
ru_ok = False
if os.path.exists('captures/ui-ru.xml'):
    try:
        rtree = ET.parse('captures/ui-ru.xml')
        rnodes = [(n.get('text', ''), n.get('bounds', '')) for n in rtree.getroot().iter('node')]
        rtexts = [t for t, b in rnodes if t]
        def ru_on_screen(label):
            for t, b in rnodes:
                if t == label and b:
                    ys = [int(x) for x in b.replace('][', ',').strip('[]').split(',')]
                    return ys[3] <= 1920
            return False
        def ru_unclipped():
            for t, b in rnodes:
                if t and b:
                    xs = [int(x) for x in b.replace('][', ',').strip('[]').split(',')]
                    if xs[2] > 1080:
                        return False
            return True
        ru_ok = ("ОСАДКИ" in rtexts and ru_on_screen("ОСАДКИ")
                 and any(t == "ВЕТЕР И ВОЗДУХ" for t in rtexts)
                 and any(t == "СЕГОДНЯ" for t in rtexts)
                 and ru_unclipped())
    except Exception:
        ru_ok = False
checks["Russian locale screen"] = ru_ok
lines = [("PASS " if ok else "FAIL ") + name for name, ok in checks.items()]
verdict = "SMOKE " + ("PASS" if all(checks.values()) else "FAIL")
open('captures/smoke.txt', 'w').write(verdict + "\n" + "\n".join(lines) + "\n")
print(verdict); [print(l) for l in lines]
PY
