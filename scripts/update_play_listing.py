#!/usr/bin/env python3
"""Publish the Play store listing for app.weatherapp in THREE separately
committed edits (screenshots / graphics / text), so a permission failure in
one section localizes instead of sinking the whole listing. (First attempt
as one edit: uploads all succeeded, single commit returned 403.)

Assets: repo store/ folder. Copy mirrors store/listing.md.
Auth: PLAY_SERVICE_ACCOUNT_JSON env. Run by update-play-listing.yml.
"""
import json
import os

from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload

PACKAGE = "app.weatherapp"
LANG = "en-US"
STORE = "store"

TITLE = "WeatherApp — Live Weather"
SHORT = "Animated live weather: rain & snow discs, temperature, wind — for any place."
FULL = """Weather, beautifully alive.

WeatherApp turns live weather into motion: rain and snow fall onto a floating disc at the real precipitation rate, the wind vane points in the real wind direction, and every number comes live from OpenWeatherMap.

• Overview — giant temperature, condition and an 8-day strip at a glance
• Precipitation — rate, chance and type, with a week graph and day scrubber
• Temperature — feels-like, high/low, humidity and dew point
• Air — wind speed, gusts, direction, visibility, pressure and AQI
• Ski Pack — live conditions and new-snow estimates for 8 Tahoe resorts
• Any place on Earth — GPS for where you are, search for anywhere else

No account. No ads. Your location is used only to show your local weather and is never stored or shared.

Download WeatherApp and see your weather move."""

SHOTS = ["card-1-hero.png", "card-2-precipitation.png", "card-3-temperature.png",
         "card-4-ski.png", "card-5-search.png"]

sa = json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"])
creds = service_account.Credentials.from_service_account_info(
    sa, scopes=["https://www.googleapis.com/auth/androidpublisher"])
svc = build("androidpublisher", "v3", credentials=creds)

def run_edit(label, fn):
    edit = svc.edits().insert(packageName=PACKAGE, body={}).execute()
    edit_id = edit["id"]
    try:
        fn(edit_id)
        svc.edits().commit(packageName=PACKAGE, editId=edit_id).execute()
        print(label, "COMMITTED")
        return True
    except Exception as e:
        print(label, "FAILED:", e)
        try:
            svc.edits().delete(packageName=PACKAGE, editId=edit_id).execute()
        except Exception:
            pass
        return False

def shots(edit_id):
    svc.edits().images().deleteall(packageName=PACKAGE, editId=edit_id, language=LANG, imageType="phoneScreenshots").execute()
    for s in SHOTS:
        svc.edits().images().upload(
            packageName=PACKAGE, editId=edit_id, language=LANG, imageType="phoneScreenshots",
            media_body=MediaFileUpload(os.path.join(STORE, s), mimetype="image/png")).execute()
        print("uploaded phoneScreenshots", s)

def graphics(edit_id):
    for t, f in (("icon", "icon-512.png"), ("featureGraphic", "feature-graphic.png")):
        svc.edits().images().deleteall(packageName=PACKAGE, editId=edit_id, language=LANG, imageType=t).execute()
        svc.edits().images().upload(
            packageName=PACKAGE, editId=edit_id, language=LANG, imageType=t,
            media_body=MediaFileUpload(os.path.join(STORE, f), mimetype="image/png")).execute()
        print("uploaded", t, f)

def text(edit_id):
    svc.edits().listings().update(
        packageName=PACKAGE, editId=edit_id, language=LANG,
        body={"title": TITLE, "shortDescription": SHORT, "fullDescription": FULL}).execute()
    print("listing text updated")

ok = [run_edit("screenshots", shots), run_edit("graphics", graphics), run_edit("text", text)]
print("RESULT screenshots/graphics/text:", ok)
if not all(ok):
    raise SystemExit(1)
