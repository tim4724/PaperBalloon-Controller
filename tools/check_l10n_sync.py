#!/usr/bin/env python3
"""Cross-platform localization sync check.

Verifies that Android and iOS ship the same translations for the same texts:

  1. Android: every values-XX/strings.xml has exactly the translatable <string>
     keys of values/strings.xml (no missing, no extra).
  2. iOS: every Localizable.xcstrings key (unless shouldTranslate=false) has a
     "translated" unit for every locale; same for InfoPlist.xcstrings.
  3. Cross-platform: Android keys and iOS keys are matched via the English
     source text (Android's values/ value IS the iOS key, modulo %1$s vs %@).
     For every matched pair, the translation of each locale must be identical.
     Strings existing on only one platform must be declared in ANDROID_ONLY /
     IOS_ONLY below — anything undeclared fails, so one-sided additions are
     caught, and so does a declaration whose string is gone.
  4. The shared catalog contains no per-locale copy. Its bundled artwork
     matches the cover and icon filenames in the seed manifest.

Run from anywhere: python3 tools/check_l10n_sync.py
Exit code 0 = in sync, 1 = problems (listed on stdout).
"""

import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LOCALES = ["de", "es", "fr", "it", "ja", "ko", "pt", "ru", "tr", "zh"]

ANDROID_RES = ROOT / "android/app/src/main/res"
IOS_RESOURCES = ROOT / "ios/PaperBalloon/Resources"
CATALOG = ROOT / "catalog"

# Android keys with no iOS counterpart, with the reason why.
ANDROID_ONLY = {
    "back",              # iOS uses the system back affordance
    "open_source_licenses",  # Android-only screen (iOS has no bundled licenses list)
    # CameraX scanner UI: iOS's AVFoundation scanner has its own copy (IOS_ONLY)
    "scan_hint",
    "camera_access_needed",
    "allow_camera_access",
    # Same denied-state UI as iOS's "Open Settings" + hint, translated separately
    # because each side quotes its own OS: the hint names the platform's toggle
    # ("Nearby devices" vs "Local Network") and the button its Settings app
    # ("Réglages"/"Ajustes" on iOS where Android's is not).
    "nearby_denied",
    "nearby_hint",  # names the platform's toggle — iOS says "Local Network"
    "nearby_perm",  # the toggle's name itself, split out so code can bold it
}

# iOS keys with no Android counterpart, with the reason why.
IOS_ONLY = {
    # AVFoundation scanner UI / failure modes (Android's CameraX copy differs)
    "Scan the room QR code",
    "No camera available",
    "Unable to scan with this camera",
    "Unable to use the camera",
    "QR scanning is not supported on this device",
    "Scanner unavailable: %@",
    # Android has the same denied-state UI (nearby_denied/nearby_hint) but quotes its
    # own OS — see the note there.
    "Open Settings",
    "To connect directly to the TV, allow **Local Network**.",
}

problems = []


def problem(section, msg):
    problems.append((section, msg))


# --- Normalization -----------------------------------------------------------

PLACEHOLDER = re.compile(r"%(\d+\$)?[@sd]")


def normalize(s):
    """Make Android and iOS variants of the same text comparable."""
    s = PLACEHOLDER.sub("%s", s)
    return (
        s.replace("’", "'").replace("‘", "'")
        .replace("“", '"').replace("”", '"')
    )


def android_unescape(s):
    if len(s) >= 2 and s[0] == '"' and s[-1] == '"':
        s = s[1:-1]
    return re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t"}.get(m.group(1), m.group(1)), s)


# --- Android -----------------------------------------------------------------

def load_android_strings(path):
    """strings.xml -> {key: value}; skips translatable=\"false\"."""
    out = {}
    for el in ET.parse(path).getroot():
        if el.tag != "string" or el.get("translatable") == "false":
            continue
        out[el.get("name")] = android_unescape("".join(el.itertext()))
    return out


android_en = load_android_strings(ANDROID_RES / "values/strings.xml")
android = {}  # locale -> {key: value}
for loc in LOCALES:
    path = ANDROID_RES / f"values-{loc}/strings.xml"
    if not path.exists():
        problem("android", f"missing {path.relative_to(ROOT)}")
        continue
    android[loc] = load_android_strings(path)
    missing = android_en.keys() - android[loc].keys()
    extra = android[loc].keys() - android_en.keys()
    for k in sorted(missing):
        problem("android", f"values-{loc}: missing key '{k}'")
    for k in sorted(extra):
        problem("android", f"values-{loc}: extra key '{k}' (not in values/)")

# --- iOS ---------------------------------------------------------------------

def load_xcstrings(path):
    """xcstrings -> {key: {loc: value}}; skips shouldTranslate=false."""
    data = json.loads(path.read_text())
    strings = {}
    for key, entry in data["strings"].items():
        if entry.get("shouldTranslate") is False:
            continue
        units = {}
        for loc, unit in entry.get("localizations", {}).items():
            su = unit.get("stringUnit", {})
            if su.get("state") != "translated":
                problem("ios", f"{path.name}: '{key}' [{loc}] state is "
                               f"'{su.get('state')}', expected 'translated'")
            units[loc] = su.get("value", "")
        strings[key] = units
    return strings


ios = load_xcstrings(IOS_RESOURCES / "Localizable.xcstrings")
for key, units in ios.items():
    for loc in LOCALES:
        if loc not in units:
            problem("ios", f"Localizable.xcstrings: '{key}' missing locale '{loc}'")

infoplist = load_xcstrings(IOS_RESOURCES / "InfoPlist.xcstrings")
for key, units in infoplist.items():
    for loc in LOCALES:
        if loc not in units:
            problem("ios", f"InfoPlist.xcstrings: '{key}' missing locale '{loc}'")

# --- Cross-platform ----------------------------------------------------------

ios_by_norm = {normalize(k): k for k in ios}
matched_ios = set()

for key, en_value in sorted(android_en.items()):
    # Symbolic keys shared verbatim across platforms match by key; everything else
    # matches Android's English value against iOS's source-string key.
    ios_key = key if key in ios else ios_by_norm.get(normalize(en_value))
    if ios_key is None:
        if key not in ANDROID_ONLY:
            problem("sync", f"Android '{key}' (\"{en_value}\") has no iOS "
                            f"counterpart and is not declared ANDROID_ONLY")
        continue
    if key in ANDROID_ONLY:
        problem("sync", f"Android '{key}' is declared ANDROID_ONLY but iOS has "
                        f"a matching key '{ios_key}' — remove the declaration")
    matched_ios.add(ios_key)
    for loc in LOCALES:
        a = android.get(loc, {}).get(key)
        i = ios[ios_key].get(loc)
        if a is None or i is None:
            continue  # already reported as missing above
        if normalize(a) != normalize(i):
            problem("sync", f"'{key}' / '{ios_key}' [{loc}] differs:\n"
                            f"      android: {a}\n      ios:     {i}")

for ios_key in sorted(ios.keys() - matched_ios):
    if ios_key not in IOS_ONLY:
        problem("sync", f"iOS '{ios_key}' has no Android counterpart and is "
                        f"not declared IOS_ONLY")
for ios_key in sorted(IOS_ONLY & matched_ios):
    problem("sync", f"iOS '{ios_key}' is declared IOS_ONLY but matched an "
                    f"Android key — remove the declaration")

for key in sorted(ANDROID_ONLY - android_en.keys()):
    problem("sync", f"ANDROID_ONLY declares '{key}', which Android no longer has")
for key in sorted(IOS_ONLY - ios.keys()):
    problem("sync", f"IOS_ONLY declares '{key}', which iOS no longer has")

# --- games-manifest.json -----------------------------------------------------

manifest = json.loads((CATALOG / "games-manifest.json").read_text())
# Both apps look up bundled art by its final path component, including any query.
expected = set()
for game in manifest["games"]:
    gid = game.get("id", "?")
    for field in ("art", "icon"):
        path = game.get(field)
        if path is not None:
            if not isinstance(path, str) or not path.strip() or path.endswith("/"):
                problem("manifest", f"{gid}.{field}: expected an image path")
            else:
                expected.add(path.rsplit("/", 1)[-1])
    for field, value in game.items():
        if isinstance(value, dict) and value.keys() & set(LOCALES):
            problem("manifest", f"{gid}.{field}: per-locale map in the manifest — "
                                f"translated copy belongs in string resources")

artwork = CATALOG / "artwork"
bundled = {p.name for p in artwork.iterdir() if p.is_file() and not p.name.startswith(".")}
for name in sorted(expected - bundled):
    problem("catalog", f"missing artwork/{name}")
for name in sorted(bundled - expected):
    problem("catalog", f"unused artwork/{name}")

# --- Report ------------------------------------------------------------------

if problems:
    for section, msg in problems:
        print(f"[{section}] {msg}")
    print(f"\n{len(problems)} problem(s).")
    sys.exit(1)

n_matched = len(matched_ios)
print(f"OK: {len(android_en)} Android keys, {len(ios)} iOS keys, "
      f"{n_matched} matched cross-platform, {len(LOCALES)} locales, "
      f"{len(bundled)} bundled images.")
