#!/usr/bin/env python3
"""Publish the release AAB to Google Play (internal track) via the Play
Developer API. Runs in CI on every v* tag (see android-release.yml).

Auth: PLAY_SERVICE_ACCOUNT_JSON env (service account with Play Console access
to app.weatherapp). Flow: create edit -> upload bundle -> assign internal
track -> commit. Any API error aborts with the server's message so the gate
(app missing in Console / SA not granted) is visible verbatim in the CI log.
"""
import json
import os
import sys

from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload

PACKAGE = "app.weatherapp"
TRACK = "internal"
AAB = sys.argv[1] if len(sys.argv) > 1 else "weatherapp.aab"

sa = json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"])
creds = service_account.Credentials.from_service_account_info(
    sa, scopes=["https://www.googleapis.com/auth/androidpublisher"])
svc = build("androidpublisher", "v3", credentials=creds)

edit = svc.edits().insert(packageName=PACKAGE, body={}).execute()
edit_id = edit["id"]
print("edit:", edit_id)

up = svc.edits().bundles().upload(
    packageName=PACKAGE, editId=edit_id,
    media_body=MediaFileUpload(AAB, mimetype="application/octet-stream")).execute()
print("bundle uploaded, versionCode:", up["versionCode"])

svc.edits().tracks().update(
    packageName=PACKAGE, editId=edit_id, track=TRACK,
    body={"releases": [{"versionCodes": [str(up["versionCode"])],
                        "status": "completed"}]}).execute()
print("track updated:", TRACK)

svc.edits().commit(packageName=PACKAGE, editId=edit_id).execute()
print("COMMITTED — live on the internal track")
