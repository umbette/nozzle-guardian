#!/usr/bin/env python3
"""Publishes Nozzle Guardian to Google Play through the Android Publisher API.

Needs google-api-python-client and google-auth (kept out of the project
requirements: use a separate venv) and a service-account JSON key that has
been invited in Play Console with release and store-listing permissions.

    play_publish.py check
    play_publish.py listing            # texts (5 languages), contact details, icon, feature graphic, screenshots
    play_publish.py release --aab app.aab --track alpha [--group testers@googlegroups.com]

The key path comes from PLAY_SERVICE_ACCOUNT_JSON (default
~/.config/homeserver/play-service-account.json). Its content is never printed.
"""
import argparse
import os
import re
import sys
from pathlib import Path

from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.errors import HttpError
from googleapiclient.http import MediaFileUpload

PACKAGE = "com.bestagonlab.nozzleguardian"
ROOT = Path(__file__).resolve().parent.parent
GUIDE = ROOT / "docs" / "GOOGLE_PLAY_RELEASE_GUIDE.md"
ASSETS = ROOT / "docs" / "play-store"
SECTIONS = {"en-US": "English", "it-IT": "Italiano", "de-DE": "Deutsch", "fr-FR": "Français", "es-ES": "Español"}
CONTACT_EMAIL = "bestagonlab@gmail.com"
CONTACT_WEBSITE = "https://umbette.github.io/nozzle-guardian/"
RELEASE_NOTES = {
    "en-US": "First closed test: preventive nozzle purges, black/colour counters, Epson waste ink pad status.",
    "it-IT": "Primo test chiuso: spurghi preventivi, contatori bianco/nero e colore, stato dei tamponi Epson.",
    "de-DE": "Erster geschlossener Test: vorbeugende Düsenspülung, Schwarzweiß-/Farbzähler, Epson-Resttintenpads.",
    "fr-FR": "Premier test fermé : purges préventives, compteurs noir/couleur, état des tampons Epson.",
    "es-ES": "Primera prueba cerrada: purgas preventivas, contadores B/N y color, estado de almohadillas Epson.",
}


def service():
    key = Path(os.environ.get("PLAY_SERVICE_ACCOUNT_JSON", "~/.config/homeserver/play-service-account.json")).expanduser()
    if not key.is_file():
        sys.exit(f"Service account key not found: {key}")
    creds = service_account.Credentials.from_service_account_file(
        str(key), scopes=["https://www.googleapis.com/auth/androidpublisher"])
    return build("androidpublisher", "v3", credentials=creds, cache_discovery=False)


def parse_listings() -> dict:
    """Title, short and full description per language from the release guide."""
    text = GUIDE.read_text()
    out = {}
    for lang, heading in SECTIONS.items():
        m = re.search(rf"^### {re.escape(heading)}.*?$(.*?)(?=^### |^---|\Z)", text, re.M | re.S)
        if not m:
            sys.exit(f"Listing section not found: {heading}")
        body = m.group(1)
        ticks = re.findall(r"`([^`]+)`", body)
        full = "\n".join(line[4:] if line.startswith("  > ") else "" for line in body.splitlines() if line.startswith("  >"))
        full = re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", full).strip()
        listing = {"title": ticks[0], "shortDescription": ticks[1], "fullDescription": full}
        if len(listing["title"]) > 30 or len(listing["shortDescription"]) > 80 or len(full) > 4000:
            sys.exit(f"{lang}: listing too long ({len(listing['title'])}/30, {len(listing['shortDescription'])}/80, {len(full)}/4000)")
        out[lang] = listing
    return out


class Edit:
    def __init__(self, api):
        self.api, self.edits = api, api.edits()
        self.id = self.edits.insert(packageName=PACKAGE, body={}).execute()["id"]

    def commit(self, changes_not_sent_for_review=False):
        kwargs = {"changesNotSentForReview": True} if changes_not_sent_for_review else {}
        return self.edits.commit(packageName=PACKAGE, editId=self.id, **kwargs).execute()

    def abort(self):
        self.edits.delete(packageName=PACKAGE, editId=self.id).execute()


def commit_with_fallback(edit: Edit):
    try:
        edit.commit()
    except HttpError as e:
        if "changesNotSentForReview" in str(e):
            edit.commit(changes_not_sent_for_review=True)
            print("Committed; send the changes for review from Play Console (Publishing overview).")
        else:
            raise


def cmd_check(api, _args):
    edit = Edit(api)
    try:
        tracks = edit.edits.tracks().list(packageName=PACKAGE, editId=edit.id).execute().get("tracks", [])
        for t in tracks:
            releases = [(r.get("name"), r.get("status"), r.get("versionCodes")) for r in t.get("releases", [])]
            print(f"track {t['track']}: {releases or 'no releases'}")
        listings = edit.edits.listings().list(packageName=PACKAGE, editId=edit.id).execute().get("listings", [])
        print("listings:", [x["language"] for x in listings] or "none")
        details = edit.edits.details().get(packageName=PACKAGE, editId=edit.id).execute()
        print("default language:", details.get("defaultLanguage"))
    finally:
        edit.abort()


def cmd_listing(api, _args):
    listings = parse_listings()
    edit = Edit(api)
    try:
        edit.edits.details().update(packageName=PACKAGE, editId=edit.id, body={
            "defaultLanguage": "en-US", "contactEmail": CONTACT_EMAIL, "contactWebsite": CONTACT_WEBSITE,
        }).execute()
        images = edit.edits.images()
        for lang, listing in listings.items():
            edit.edits.listings().update(packageName=PACKAGE, editId=edit.id, language=lang, body=listing).execute()
            for kind, files in (("icon", ["icon-512.png"]), ("featureGraphic", ["feature-graphic.png"]),
                                ("phoneScreenshots", sorted(p.name for p in ASSETS.glob("0*.png")))):
                images.deleteall(packageName=PACKAGE, editId=edit.id, language=lang, imageType=kind).execute()
                for name in files:
                    images.upload(packageName=PACKAGE, editId=edit.id, language=lang, imageType=kind,
                                  media_body=MediaFileUpload(str(ASSETS / name), mimetype="image/png")).execute()
            print(f"{lang}: listing and images uploaded")
        commit_with_fallback(edit)
        print("Store listing committed.")
    except Exception:
        edit.abort()
        raise


def cmd_release(api, args):
    edit = Edit(api)
    try:
        bundle = edit.edits.bundles().upload(
            packageName=PACKAGE, editId=edit.id,
            media_body=MediaFileUpload(args.aab, mimetype="application/octet-stream", resumable=True),
        ).execute()
        code = bundle["versionCode"]
        print(f"bundle uploaded: versionCode {code}")
        release = {
            "name": args.name or str(code),
            "versionCodes": [str(code)],
            "status": args.status,
            "releaseNotes": [{"language": k, "text": v} for k, v in RELEASE_NOTES.items()],
        }
        edit.edits.tracks().update(packageName=PACKAGE, editId=edit.id, track=args.track,
                                   body={"track": args.track, "releases": [release]}).execute()
        if args.group:
            edit.edits.testers().update(packageName=PACKAGE, editId=edit.id, track=args.track,
                                        body={"googleGroups": [args.group]}).execute()
            print(f"testers: {args.group}")
        commit_with_fallback(edit)
        print(f"Release {release['name']} committed to track '{args.track}' with status '{args.status}'.")
    except Exception:
        edit.abort()
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="cmd", required=True)
    sub.add_parser("check")
    sub.add_parser("listing")
    rel = sub.add_parser("release")
    rel.add_argument("--aab", required=True)
    rel.add_argument("--track", default="alpha")
    rel.add_argument("--name")
    rel.add_argument("--group", help="Google Group email of the testers")
    rel.add_argument("--status", default="draft", choices=["draft", "completed"],
                     help="draft is the only status a never-published app accepts")
    args = parser.parse_args()
    api = service()
    try:
        {"check": cmd_check, "listing": cmd_listing, "release": cmd_release}[args.cmd](api, args)
    except HttpError as e:
        sys.exit(f"Play API error {e.resp.status}: {e._get_reason()}")


if __name__ == "__main__":
    main()
