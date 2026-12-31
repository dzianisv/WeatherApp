#!/usr/bin/env python3
"""Promote a versionCode to the production track on Google Play.

Used by the release workflow (automation, Dec 31): after the build is on the
internal track and the smoke gate has passed, this moves the same
versionCode to production and verifies it in a fresh edit's readback.

Auth: service-account JSON in env PLAY_SERVICE_ACCOUNT_JSON; RS256 JWT
signed with openssl (no third-party Python packages needed).

Usage: promote_play.py <versionCode> [package]
"""
import base64
import json
import os
import subprocess
import sys
import urllib.parse
import urllib.request

PKG = sys.argv[2] if len(sys.argv) > 2 else "app.weatherapp"
VC = sys.argv[1]
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PKG}"


def b64u(b: bytes) -> str:
    return base64.urlsafe_b64encode(b).rstrip(b"=").decode()


def get_token(sa: dict) -> str:
    import time
    now = int(time.time())
    header = b64u(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
    claims = b64u(json.dumps({
        "iss": sa["client_email"],
        "scope": "https://www.googleapis.com/auth/androidpublisher",
        "aud": sa["token_uri"], "exp": now + 3600, "iat": now}).encode())
    signing_input = f"{header}.{claims}"
    with open("/tmp/sa_key.pem", "w") as f:
        f.write(sa["private_key"])
    sig = subprocess.run(
        ["openssl", "dgst", "-sha256", "-sign", "/tmp/sa_key.pem"],
        input=signing_input.encode(), capture_output=True, check=True).stdout
    jwt_token = f"{signing_input}.{b64u(sig)}"
    body = urllib.parse.urlencode({
        "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
        "assertion": jwt_token}).encode()
    req = urllib.request.Request(sa["token_uri"], data=body,
                                 headers={"Content-Type": "application/x-www-form-urlencoded"})
    return json.loads(urllib.request.urlopen(req, timeout=60).read())["access_token"]


def call(token: str, method: str, url: str, payload=None):
    # POST/PUT need a body (an empty {} — bodyless POSTs get HTTP 411 through
    # some proxies); GET/DELETE must NOT carry one (Google answers 400).
    if method in ("GET", "DELETE"):
        data = None
    else:
        data = json.dumps(payload).encode() if payload is not None else b"{}"
    req = urllib.request.Request(url, data=data, method=method, headers={
        "Authorization": f"Bearer {token}", "Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as r:
        raw = r.read()
    return json.loads(raw) if raw else {}


def main() -> int:
    sa_raw = os.environ["PLAY_SERVICE_ACCOUNT_JSON"]
    start, end = sa_raw.find("{"), sa_raw.rfind("}")
    sa = json.loads(sa_raw[start:end + 1])
    token = get_token(sa)

    edit = call(token, "POST", f"{API}/edits")["id"]
    track = call(token, "PUT", f"{API}/edits/{edit}/tracks/production",
                 {"releases": [{"versionCodes": [VC], "status": "completed"}]})
    print("track update:", json.dumps(track))
    call(token, "POST", f"{API}/edits/{edit}:validate")
    call(token, "POST", f"{API}/edits/{edit}:commit")
    print("committed edit", edit)

    edit2 = call(token, "POST", f"{API}/edits")["id"]
    prod = call(token, "GET", f"{API}/edits/{edit2}/tracks/production")
    call(token, "DELETE", f"{API}/edits/{edit2}")
    print("production readback:", json.dumps(prod))
    ok = any(VC in rel.get("versionCodes", []) and rel.get("status") == "completed"
             for rel in prod.get("releases", []))
    print("PROMOTE OK" if ok else "PROMOTE FAILED")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
