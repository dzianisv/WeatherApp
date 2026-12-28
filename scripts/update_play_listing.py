#!/usr/bin/env python3
"""Publish the Play store listing (text + icon + feature graphic + phone
screenshots) for app.weatherapp via the Play Developer API, in one edit.

Assets come from the repo's store/ folder (cards composed from real emulator
captures by store/render_cards.py). Listing copy mirrors store/listing.md.
Auth: PLAY_SERVICE_ACCOUNT_JSON env. Run by update-play-listing.yml.
"""
import json
import os
import sys

from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload

PACKAGE = "app.weatherapp"
LANG = "en-US"
STORE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "store")
STORE = os.path.normpath(STORE)
if not os.path.isdir(STORE):  # CI checkout root layout fallback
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

edit = svc.edits().insert(packageName=PACKAGE, body={}).execute()
edit_id = edit["id"]
print("edit:", edit_id)

svc.edits().listings().update(
    packageName=PACKAGE, editId=edit_id, language=LANG,
    body={"title": TITLE, "shortDescription": SHORT, "fullDescription": FULL}).execute()
print("listing text updated")

def upload(image_type, filename):
    path = os.path.join(STORE, filename)
    svc.edits().images().upload(
        packageName=PACKAGE, editId=edit_id, language=LANG, imageType=image_type,
        media_body=MediaFileUpload(path, mimetype="image/png")).execute()
    print("uploaded", image_type, filename)

svc.edits().images().deleteall(packageName=PACKAGE, editId=edit_id, language=LANG, imageType="icon").execute()
upload("icon", "icon-512.png")
svc.edits().images().deleteall(packageName=PACKAGE, editId=edit_id, language=LANG, imageType="featureGraphic").execute()
upload("featureGraphic", "feature-graphic.png")
svc.edits().images().deleteall(packageName=PACKAGE, editId=edit_id, language=LANG, imageType="phoneScreenshots").execute()
for s in SHOTS:
    upload("phoneScreenshots", s)

svc.edits().commit(packageName=PACKAGE, editId=edit_id).execute()
print("COMMITTED — listing live")
