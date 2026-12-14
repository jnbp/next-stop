#!/usr/bin/env python3
"""
rv145: the parts of the Google Play upload in .github/workflows/release.yml that run as plain
Python (standard library and the openssl command only, no package from PyPI):

    python3 tools/play_release.py versions
        prints "versionName versionCode wearVersionName wearVersionCode" from the build files.

    python3 tools/play_release.py whatsnew --out DIR
        writes DIR/whatsnew-de-DE and DIR/whatsnew-en-US (the release notes of Play, in the file
        names the upload action reads) from fastlane/metadata/android/<locale>/changelogs/
        <versionCode>.txt; fails when one is missing, empty, longer than Play's 500 characters or
        names a transit operator (the app is independent of them, see docs/play-release.md).

    python3 tools/play_release.py github-notes --version VERSION --out FILE
        writes the body of the draft GitHub release: docs/release-notes-template.md with the
        version and the changes of docs/release-notes-<VERSION>.md (English only); without
        that file a placeholder stays for the owner to fill in before publishing.

    python3 tools/play_release.py wear-track TRACK
        prints the Wear OS track that belongs to the phone track TRACK (Play's form factor
        tracks: "[prefix]:defaultTrackName"): production -> wear:production, beta -> wear:beta,
        internal -> wear:internal, a closed test
        such as alpha -> wear:alpha.

    PLAY_SERVICE_ACCOUNT_JSON=... python3 tools/play_release.py check-version-codes --package ID
        asks the Google Play Developer API which version codes the app has used (every uploaded
        bundle and APK, and every release on every track) and fails when the phone's or the
        watch's version code is among them or not above the highest one used so far by the same
        device type (phone codes below 1 000 000, watch codes from 1 000 000 on), before anything
        is built or uploaded. It opens an
        edit, only reads, and deletes the edit again; the private key goes to openssl through a
        temporary file that only this user can read and that is removed at once.

Tests: python3 -m unittest tools/test_play_release.py
"""

import argparse
import base64
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LOCALES = ("de-DE", "en-US")
PLAY_NOTES_LIMIT = 500
API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/"
TOKEN_URL = "https://oauth2.googleapis.com/token"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"

# Names of transit operators and their apps that stay out of the release notes (Play's rules on
# names that suggest an official app; the listing says Next Stop is independent of them).
OPERATOR_NAMES = ("BVG", "VBB", "Deutsche Bahn", "DB Navigator", "S-Bahn Berlin GmbH", "Jelbi", "FahrInfo")


# ---- The build files ----

def read_versions(gradle_text):
    """(versionName, versionCode) of a build.gradle.kts; versionCode may use underscores (1_000_006)."""
    name = re.search(r'^\s*versionName\s*=\s*"([^"]+)"', gradle_text, re.M)
    code = re.search(r'^\s*versionCode\s*=\s*([0-9_]+)\s*$', gradle_text, re.M)
    if not name or not code:
        raise ValueError("versionName or versionCode not found")
    return name.group(1), int(code.group(1).replace("_", ""))


def project_versions(root=ROOT):
    with open(os.path.join(root, "app", "build.gradle.kts"), encoding="utf-8") as f:
        phone = read_versions(f.read())
    with open(os.path.join(root, "wear", "build.gradle.kts"), encoding="utf-8") as f:
        watch = read_versions(f.read())
    return phone, watch


# ---- Release notes ----

def check_notes(locale, text):
    """The problems of the release notes [text] of [locale] (empty when they may go to Play)."""
    problems = []
    if not text.strip():
        problems.append(f"{locale}: the release notes are empty")
    if len(text) > PLAY_NOTES_LIMIT:
        problems.append(f"{locale}: {len(text)} characters, Play allows {PLAY_NOTES_LIMIT}")
    for name in OPERATOR_NAMES:
        if re.search(r"(?<![\w])" + re.escape(name) + r"(?![\w])", text):
            problems.append(f"{locale}: names \"{name}\"")
    return problems


def whatsnew(version_code, metadata_dir, out_dir):
    """Writes out_dir/whatsnew-<locale> for every locale; raises ValueError with every problem."""
    problems = []
    texts = {}
    for locale in LOCALES:
        path = os.path.join(metadata_dir, locale, "changelogs", f"{version_code}.txt")
        if not os.path.isfile(path):
            problems.append(f"{locale}: {os.path.relpath(path, ROOT)} is missing")
            continue
        with open(path, encoding="utf-8") as f:
            text = f.read().strip()
        problems += check_notes(locale, text)
        texts[locale] = text
    if problems:
        raise ValueError("; ".join(problems))
    os.makedirs(out_dir, exist_ok=True)
    for locale, text in texts.items():
        with open(os.path.join(out_dir, f"whatsnew-{locale}"), "w", encoding="utf-8") as f:
            f.write(text + "\n")
    return sorted(texts)


# ---- The text of the GitHub release ----

NO_CHANGES = "- …"


def github_notes(version, template_text, changes_text):
    """The body of the GitHub release of [version]: the template with {{VERSION}} and {{CHANGES}}
    filled in; without a changes file the owner finds a placeholder to write before publishing."""
    changes = (changes_text or "").strip() or NO_CHANGES
    template_text = re.sub(r"\A\s*<!--.*?-->\s*", "", template_text, flags=re.S)
    return template_text.replace("{{CHANGES}}", changes).replace("{{VERSION}}", version)


def github_notes_files(version, docs_dir):
    """Reads docs/release-notes-template.md and, when there, docs/release-notes-<version>.md."""
    with open(os.path.join(docs_dir, "release-notes-template.md"), encoding="utf-8") as f:
        template = f.read()
    changes = ""
    path = os.path.join(docs_dir, f"release-notes-{version}.md")
    if os.path.isfile(path):
        with open(path, encoding="utf-8") as f:
            changes = f.read()
    return github_notes(version, template, changes)


# ---- Version codes on Play ----

def used_version_codes(bundles_json, apks_json, tracks_json):
    """Every version code the answers of edits.bundles.list, edits.apks.list and edits.tracks.list name."""
    used = set()
    for bundle in (bundles_json or {}).get("bundles", []):
        if "versionCode" in bundle:
            used.add(int(bundle["versionCode"]))
    for apk in (apks_json or {}).get("apks", []):
        if "versionCode" in apk:
            used.add(int(apk["versionCode"]))
    for track in (tracks_json or {}).get("tracks", []):
        for release in track.get("releases", []):
            for code in release.get("versionCodes", []):
                used.add(int(code))
    return used


def reused_codes(used, new_codes):
    """The codes of [new_codes] Play has seen already (a version code can be used only once)."""
    return sorted(c for c in new_codes if c in used)


WEAR_BASE = 1_000_000


def upload_plan(used, phone_code, wear_code):
    """(upload the phone?, upload the watch?) A code Play has seen already is this release's own
    bundle from an earlier run of the workflow (the phone went up, the watch failed): it is not
    uploaded again. Nothing left to upload is an error (a versionCode that was not raised)."""
    return phone_code not in used, wear_code not in used


def backwards_codes(used, phone_code, wear_code):
    """[(device, code, highest used)] for every new code that is not above the highest code Play
    has seen of the same device type (phone below WEAR_BASE, watch from WEAR_BASE on): Play
    would never offer it to anyone who has the newer one."""
    problems = []
    phone_used = [c for c in used if c < WEAR_BASE]
    wear_used = [c for c in used if c >= WEAR_BASE]
    if phone_used and phone_code <= max(phone_used):
        problems.append(("phone", phone_code, max(phone_used)))
    if wear_used and wear_code <= max(wear_used):
        problems.append(("watch", wear_code, max(wear_used)))
    return problems


# Play's name of a track for a form factor: "[prefix]:trackName". The 0.4.0 upload showed the
# names Play really offers for Wear OS: wear:production, wear:beta, wear:internal (not "wear:qa",
# as the documentation once said), so the watch's track is the phone's with the prefix.
_TRACK_NAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$")


def wear_track(track):
    """The Wear OS track of the phone track [track]; ValueError for a name that is no track."""
    track = (track or "").strip()
    if ":" in track:
        raise ValueError(f"give the phone track, not a form factor track: {track!r}")
    if not _TRACK_NAME.match(track):
        raise ValueError(f"not a track name: {track!r}")
    return "wear:" + track


def _b64url(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def jwt_unsigned(client_email, now):
    """Header and claims of the service account's token request, base64url, joined by a dot."""
    header = {"alg": "RS256", "typ": "JWT"}
    claims = {"iss": client_email, "scope": SCOPE, "aud": TOKEN_URL, "iat": now, "exp": now + 600}
    return _b64url(json.dumps(header, separators=(",", ":")).encode()) + "." + \
        _b64url(json.dumps(claims, separators=(",", ":")).encode())


def _sign(unsigned, private_key_pem):
    fd, path = tempfile.mkstemp(prefix="play-key-", suffix=".pem")
    try:
        os.fchmod(fd, 0o600)
        with os.fdopen(fd, "w") as f:
            f.write(private_key_pem)
        out = subprocess.run(["openssl", "dgst", "-sha256", "-sign", path], input=unsigned.encode(),
                             capture_output=True, check=True)
        return _b64url(out.stdout)
    finally:
        os.remove(path)


def _request(url, token=None, method="GET", data=None, form=False):
    headers = {"Accept": "application/json"}
    body = None
    if token:
        headers["Authorization"] = "Bearer " + token
    if data is not None:
        if form:
            body = urllib.parse.urlencode(data).encode()
            headers["Content-Type"] = "application/x-www-form-urlencoded"
        else:
            body = json.dumps(data).encode()
            headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=body, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            text = r.read().decode("utf-8")
            return json.loads(text) if text.strip() else {}
    except urllib.error.HTTPError as e:
        # The answer of Google, never the request (it carries the token).
        detail = e.read().decode("utf-8", "replace")[:500]
        raise RuntimeError(f"{method} {url.split('?')[0]}: HTTP {e.code}: {detail}") from None


def check_version_codes(package, codes, account_json):
    account = json.loads(account_json)
    now = int(time.time())
    unsigned = jwt_unsigned(account["client_email"], now)
    assertion = unsigned + "." + _sign(unsigned, account["private_key"])
    token = _request(TOKEN_URL, method="POST", form=True, data={
        "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": assertion})["access_token"]
    base = API + urllib.parse.quote(package)
    edit = _request(base + "/edits", token, method="POST", data={})["id"]
    try:
        bundles = _request(f"{base}/edits/{edit}/bundles", token)
        apks = _request(f"{base}/edits/{edit}/apks", token)
        tracks = _request(f"{base}/edits/{edit}/tracks", token)
    finally:
        try:
            _request(f"{base}/edits/{edit}", token, method="DELETE")
        except RuntimeError:
            pass  # An edit left open expires by itself.
    used = used_version_codes(bundles, apks, tracks)
    return used, reused_codes(used, codes)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("versions")
    w = sub.add_parser("whatsnew")
    w.add_argument("--out", required=True)
    w.add_argument("--metadata", default=os.path.join(ROOT, "fastlane", "metadata", "android"))
    g = sub.add_parser("github-notes")
    g.add_argument("--version", required=True)
    g.add_argument("--out", required=True)
    g.add_argument("--docs", default=os.path.join(ROOT, "docs"))
    t = sub.add_parser("wear-track")
    t.add_argument("track")
    c = sub.add_parser("check-version-codes")
    c.add_argument("--package", required=True)
    args = parser.parse_args(argv)
    if args.command == "github-notes":
        with open(args.out, "w", encoding="utf-8") as f:
            f.write(github_notes_files(args.version, args.docs))
        return 0
    if args.command == "wear-track":
        try:
            print(wear_track(args.track))
        except ValueError as e:
            print(f"::error::PLAY_TRACK: {e}")
            return 1
        return 0
    (name, code), (wear_name, wear_code) = project_versions()
    if args.command == "versions":
        print(name, code, wear_name, wear_code)
        return 0
    if args.command == "whatsnew":
        try:
            locales = whatsnew(code, args.metadata, args.out)
        except ValueError as e:
            print(f"::error::Release notes for versionCode {code}: {e}")
            return 1
        print("release notes for versionCode", code, "in", ", ".join(locales))
        return 0
    account_json = os.environ.get("PLAY_SERVICE_ACCOUNT_JSON", "")
    if not account_json.strip():
        print("::error::PLAY_SERVICE_ACCOUNT_JSON is not set")
        return 1
    used, reused = check_version_codes(args.package, [code, wear_code], account_json)
    phone_up, wear_up = upload_plan(used, code, wear_code)
    if not phone_up and not wear_up:
        print(f"::error::Version codes {code} and {wear_code} are both on Google Play already "
              f"(highest used: {max(used)}). Raise versionCode in app/ and wear/build.gradle.kts.")
        return 1
    for device, new, up in (("phone", code, phone_up), ("watch", wear_code, wear_up)):
        if not up:
            print(f"::warning::The {device}'s version code {new} is on Google Play already "
                  "(uploaded by an earlier run of this release): it is not uploaded again.")
    backwards = [b for b in backwards_codes(used, code, wear_code)
                 if (b[0] == "phone" and phone_up) or (b[0] == "watch" and wear_up)]
    if backwards:
        for device, new, highest in backwards:
            print(f"::error::The {device}'s version code {new} is not above the highest one on Google Play "
                  f"({highest}). Raise versionCode in app/ and wear/build.gradle.kts.")
        return 1
    out = os.environ.get("GITHUB_OUTPUT")
    if out:
        with open(out, "a", encoding="utf-8") as f:
            f.write(f"phone={'true' if phone_up else 'false'}\nwatch={'true' if wear_up else 'false'}\n")
    print(f"upload: phone {code} {'yes' if phone_up else 'no (on Play already)'}, "
          f"watch {wear_code} {'yes' if wear_up else 'no (on Play already)'}"
          + (f" (highest used: {max(used)})" if used else " (nothing uploaded yet)"))
    return 0

if __name__ == "__main__":
    sys.exit(main())
