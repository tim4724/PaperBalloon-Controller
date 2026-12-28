# Paper Balloon Controller

[Paper Balloon](https://paperballoon.games) is a set of party games played on
one shared screen. This is the phone app that goes with them: start a game on
the TV or in a browser, scan the room code it shows, and your phone is the
controller.

**[Download on the App Store](https://apps.apple.com/us/app/paper-balloon-controller/id6825072879)**
· **[Get it on Google Play](https://play.google.com/store/apps/details?id=games.paperballoon.controller)**

<p align="center">
  <img src="docs/screenshots/home-android.webp" height="600" alt="Android home screen: a HexStacker room on the living room TV, ready to join with one tap, above the game list">
  <img src="docs/screenshots/home-ios.webp" height="600" alt="The same home screen on iOS">
</p>

## How it works

The two apps are native ports of each other and behave the same: Kotlin with
Jetpack Compose on Android, Swift with SwiftUI on iOS.

The home screen is native. A game's controller is not: it is a web page served
by the game, opened full screen in a locked-down web view. Games can change
their controller without an app release, and the same page keeps working in a
plain mobile browser for players who never install anything. The app exists for
what a browser can't do: vibrate or lock the orientation on iOS, and find a
room on the local network.

- The page and the app talk through a small JavaScript bridge,
  `window.PaperBalloonHost`, specified in [CONTRACT.md](CONTRACT.md): the
  player's name and a native rename sheet, leaving the game, the back button,
  orientation, haptics and the status bar colors. Pages feature-detect every
  part of it, which is what keeps them working in a browser.
- A join URL must use HTTPS and a game host from the manifest or a launcher
  subdomain other than www. Once joined, the web view allows the game's
  domains and `paperballoon.games`, including subdomains. A web link the
  player taps elsewhere opens in the browser. Debug builds also allow
  local development servers over HTTP.
- Rooms nearby appear on the home screen without scanning. A native TV app
  can advertise its room code over mDNS, and a phone already in a room
  advertises it too, so rooms hosted in a browser show up as well.
- The games list is a JSON manifest the website serves, so a new game reaches
  installed apps without an update.
- Scanning stays on the device: CameraX with zxing-cpp on Android,
  AVFoundation on iOS. Neither app contains analytics or ad SDKs.
- On iOS the same code also builds as an App Clip, which opens a scanned room
  link without installing the app.

Logic the two apps must agree on exactly (parsing join links, for one) is
tested from shared JSON cases in `tests/` that both unit test suites run.
UI tests on both platforms drive a live contract test page through the real
bridge. The store screenshots come out of UI tests too, run on a Mac by
`tools/store_screenshots.py`.

## Repository layout

- `android/`: the Android app (Kotlin, Jetpack Compose).
- `ios/`: the iOS app and its App Clip (Swift, SwiftUI); see
  [ios/README.md](ios/README.md). Both apps split their sources the same way:
  data, the home screen, the game's web view and the theme.
- `catalog/`: the seed manifest and artwork for Android, iOS and the App Clip.
- `tests/`: test cases both apps run.
- `tools/`: scripts for localization, artwork, the app icon and the store
  screenshots.
- `third_party/zxing-cpp/`: upstream zxing-cpp as a git submodule. Android
  compiles its QR decoder from it instead of using the published AAR; the
  reason is in `android/app/build.gradle.kts`.

## Building

### Android

Check out the QR decoder, which unit tests need too. Run this again after a pull that
moves it, or the build silently uses the old version.

```sh
git submodule update --init third_party/zxing-cpp
```

Open `android/` in Android Studio or use the Gradle wrapper. Use JDK 25 to
match [CI](.github/actions/setup-android/action.yml). Robolectric on API 37
needs JDK 21 or newer. The app still targets Java 17 bytecode.
See the [app build file](android/app/build.gradle.kts) for the Android SDK
and NDK versions. For command-line builds, set `ANDROID_HOME` to your SDK
directory or use Android Studio’s `sdk.dir` in `android/local.properties`.

```sh
cd android
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"  # macOS default
./gradlew :app:assembleDebug
adb install -r --user current app/build/outputs/apk/debug/app-debug.apk
```

### iOS

Generate the Xcode project with XcodeGen. The [iOS setup](.github/actions/setup-ios/action.yml)
shows the Xcode and XcodeGen versions used in CI. The simulator has no camera, so join
by typing the room code. If a device build fails in `actool` with “No simulator
runtime version”, install the iOS runtime matching the selected Xcode SDK in
Xcode’s Components settings. The app icon compiler uses that runtime too.

```sh
cd ios
xcodegen generate    # brew install xcodegen, once
open PaperBalloon.xcodeproj
```

## Running tests

From `android/`, run `./gradlew :app:testDebugUnitTest` for unit tests.
For device tests, set `ANDROID_SERIAL` to the emulator or phone you want and
run `./gradlew :app:connectedInstrumentedAndroidTest`. The instrumented build
uses `games.paperballoon.controller.uitest`, so its player name and permission
grants stay separate from normal debug and release installs. The screenshot
tests temporarily change the device theme and status bar. Only the smoke
test launches the instrumented app with `uitest.holdSearch` to keep the
searching screen stable. The nearby-room listing test uses live discovery.

From `ios/`, run just the iOS unit tests with the following command.
Replace the simulator name with one installed on your Mac as needed.

```sh
xcodebuild test -scheme PaperBalloon -destination 'platform=iOS Simulator,name=iPhone 17 Pro Max' \
  -only-testing:PaperBalloonTests CODE_SIGNING_ALLOWED=NO
```

Both unit suites load shared fixtures from `tests/*.json`. After adding,
renaming or removing a fixture or source file, rerun `xcodegen generate`
from `ios/`.

The [scanner cases](tests/qr-scan.json) feed decoded QR values to both apps.
Each step represents a camera frame or a user action. Android's
`QRDecoderTest` also sends a room QR image through the packaged native
decoder in normal and inverted colors, including a quarter turn.

To check the camera itself, scan a room QR on a phone, then reopen the scanner and switch to
manual entry. The keyboard should stay open even if the QR remains in view.

The full PaperBalloon scheme also runs the UI tests. They pass
`-uitest.playerName` to the debug app to keep profile edits and the Local
Network prompt marker in memory. An empty name simulates a new player. Only the
nearby-room listing shot requests live Bonjour discovery.

Both platforms' UI suites need internet. The room tests create temporary
rooms on the live relay and close them automatically. They enter an expired
code, recover with a valid code, leave and rejoin the deployed contract
controller. A separate test loads `tests/ui/reconnect.html` from loopback
and verifies that the relay sees the player disconnect in the background
and reclaim the same slot on return. No TV, fixed code or setup script is
needed. The store screenshot workflows run these tests in CI.

## Localization

Both apps ship in the same 11 languages: Android in
`res/values[-XX]/strings.xml`, iOS in `PaperBalloon/Resources/*.xcstrings`.
`games-manifest.json` holds no translated text. After any string change, run

```sh
python3 tools/check_l10n_sync.py
```

It checks that both platforms cover every locale, that text both apps share is
translated identically (matched by the English source), and that the catalog
contains exactly the artwork named by the seed manifest. List platform-specific
strings in the script's `ANDROID_ONLY` or `IOS_ONLY` to pass the check.

## Where things live

The website serves `paperballoon.games/games-manifest.json`. Both apps fetch
it on launch and keep the last valid download. Android, iOS and the App Clip
share [catalog/games-manifest.json](catalog/games-manifest.json) and
`catalog/artwork/` for offline use before that first successful fetch.

The [shared manifest cases](tests/manifest-parsing.json) show which errors
reject an entire catalog and which optional fields the apps can ignore.

1. Update the website manifest and both localized homepages. Use the 1280×720
   cover for new `art` URLs and a square room image for `icon`. Keep the old
   URLs working on the website for clients with a cached manifest.
2. Copy the website manifest to `catalog/` and the new images to
   `catalog/artwork/` with their filenames intact. Remove superseded images
   from the app catalog. Run `python3 tools/check_l10n_sync.py` and regenerate
   the Xcode project after adding, removing or renaming files.
3. Publish the website before releasing the apps. Installed apps pick up
   the new catalog on their next launch, even without an app update.

Art the running build doesn't ship is downloaded into a cache keyed by URL and
never revalidated; entries the manifest no longer names are deleted after each
fetch. Bundled art is matched by file name. So a changed image needs a **new
file name** (for example `hexstacker-16x9-v2.webp`), in the served manifest and
in the shared catalog. New bytes under an old name go unnoticed, by design. A `?v=`
query doesn't work for art: it ends up in the file name both bundle lookups
use, so every install would download art it already has. Trailers (`video`)
are never bundled, so a changed trailer only needs a `?v=` bump once the new
file is live.

Both launchers limit each catalog or room directory response to 1 MiB,
including responses sent without a content length. Invalid occupancy counts
are treated as missing.

Both apps share concurrent downloads and image decodes for the same artwork.
Android rounds the screen width up to a multiple of 16 pixels, caps the poster
at 1280×720 and keeps the largest decoded size when the window shrinks.
The same trailer download can also serve multiple views.
Each image is limited to 8 MiB and each trailer to 64 MiB. Missing covers
use a gradient, missing icons use a TV symbol, and failed trailers leave
the cover visible. Artwork never retries on a timer. A later view can retry
a failed download after a minute. A decode failure keeps the cached file
so the same URL is not downloaded repeatedly. The next cache initialization
removes partial files left behind by a terminated app.

If the website already has a 1280×720 cover, copy it directly. To encode a
new cover from a master, use

```sh
tools/encode_artwork.sh <master>...    # 1280x720, quality 85, writes catalog/artwork/
```

1280x720 is the largest size either app decodes, so anything bigger is
download weight no screen shows. The script isn't part of the build. Give it
masters, since every run is another lossy re-encode.

The launcher icon (Android `ic_launcher_*` layers and legacy mipmaps, iOS
`AppIcon.icon` plus the `AppIcon.appiconset` fallback) is generated from one
drawing: edit and run `uv run tools/app_icon.py`, then commit what it writes. The
stores' banners and explainer pictures come from `uv run tools/store_art.py`;
rerun it when a game's cover changes.
