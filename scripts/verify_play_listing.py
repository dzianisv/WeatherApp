#!/usr/bin/env python3
"""Read back the live Play listing for app.weatherapp and print what is
actually there (title, image counts and ids per type). Opens a throwaway
edit for reads and deletes it — never commits."""
import json
import os

from google.oauth2 import service_account
from googleapiclient.discovery import build

PACKAGE = "app.weatherapp"
LANG = "en-US"

sa = json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"])
creds = service_account.Credentials.from_service_account_info(
    sa, scopes=["https://www.googleapis.com/auth/androidpublisher"])
svc = build("androidpublisher", "v3", credentials=creds)

edit = svc.edits().insert(packageName=PACKAGE, body={}).execute()
edit_id = edit["id"]
try:
    listing = svc.edits().listings().get(
        packageName=PACKAGE, editId=edit_id, language=LANG).execute()
    print("title:", listing.get("title"))
    print("short:", listing.get("shortDescription"))
    for t in ("icon", "featureGraphic", "phoneScreenshots"):
        imgs = svc.edits().images().list(
            packageName=PACKAGE, editId=edit_id, language=LANG, imageType=t).execute()
        lst = imgs.get("images", [])
        print(t, len(lst), [i.get("sha256")[:10] for i in lst])
    tracks = svc.edits().tracks().list(packageName=PACKAGE, editId=edit_id).execute()
    for tr in tracks.get("tracks", []):
        for rel in tr.get("releases", []):
            print("track", tr["track"], rel.get("status"), rel.get("versionCodes"))
finally:
    svc.edits().delete(packageName=PACKAGE, editId=edit_id).execute()
