#!/usr/bin/env python3
"""Diagnostic: map exactly which Play API operations the service account may
perform on app.weatherapp, with FULL error bodies (the listing workflow only
printed the short message). Read-mostly: creates one edit, updates listing
text inside it, validates, tries commit, deletes the edit if commit fails."""
import json
import os

from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.errors import HttpError

PKG = "app.weatherapp"
sa = json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"])
print("client_email:", sa.get("client_email"))
creds = service_account.Credentials.from_service_account_info(
    sa, scopes=["https://www.googleapis.com/auth/androidpublisher"])
svc = build("androidpublisher", "v3", credentials=creds)

def probe(label, fn):
    try:
        r = fn()
        print(label, "OK", json.dumps(r)[:160] if r is not None else "")
        return r
    except HttpError as e:
        print(label, "ERROR", e.status_code, e.content.decode("utf-8", "replace")[:500])
        return None

edit = svc.edits().insert(packageName=PKG, body={}).execute()
eid = edit["id"]
print("edit:", eid)
probe("listings.get", lambda: svc.edits().listings().get(packageName=PKG, editId=eid, language="en-US").execute())
probe("images.list phoneScreenshots", lambda: svc.edits().images().list(packageName=PKG, editId=eid, language="en-US", imageType="phoneScreenshots").execute())
probe("tracks.list", lambda: svc.edits().tracks().list(packageName=PKG, editId=eid).execute())
probe("details.get", lambda: svc.edits().details().get(packageName=PKG, editId=eid).execute())
probe("listings.update", lambda: svc.edits().listings().update(packageName=PKG, editId=eid, language="en-US",
      body={"title": "WeatherApp — Live Weather",
            "shortDescription": "Animated live weather: rain & snow discs, temperature, wind — for any place.",
            "fullDescription": "Weather, beautifully alive."}).execute())
probe("edits.validate", lambda: svc.edits().validate(packageName=PKG, editId=eid).execute())
r = probe("edits.commit", lambda: svc.edits().commit(packageName=PKG, editId=eid).execute())
if r is None:
    try:
        svc.edits().delete(packageName=PKG, editId=eid).execute()
    except Exception:
        pass
