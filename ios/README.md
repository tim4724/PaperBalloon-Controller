# Paper Balloon Controller for iOS

Native SwiftUI port of the Android launcher (functional parity; see
[../CONTRACT.md](../CONTRACT.md) for the launcher⇄game contract).

The Xcode project is generated, not committed:

```sh
brew install xcodegen   # once
cd ios
xcodegen generate
open PaperBalloon.xcodeproj
```

iOS 17+, no third-party dependencies. QR scanning uses AVFoundation and
degrades to manual room-code entry in the simulator (no camera).

`PaperBalloon/Resources/games-manifest.json` and `Resources/artwork/` are copies
of the Android assets (`../android/app/src/main/assets/`). Keep them in sync
when the manifest changes.

## iPhone Duo

The foldable (iOS 27.1+) keeps the phone design on both screens: the bars stay
horizontal app-wide (`HorizontalBars`), and its inner screen locks no orientation, a
game page included (`RootHostingController.locksOrientation`, CONTRACT.md §10). Held as
a book, home goes two posters across, and the game sheet becomes a wider card of our own
(`wideSheet`): iOS keeps a real sheet there about a portrait phone wide. Nothing can fold
or turn the simulator from a test, so `DuoScreenshotTests` runs once per pose, set
in DeviceHub (see its header); `tools/store_screenshots.py duo` asks for each pose it needs.

## App Clip

`PaperBalloonClip` (`games.paperballoon.controller.Clip`) lets a camera scan of a room link
play without installing the app. It compiles the same `PaperBalloon/` sources with
`APPCLIP` set (`PB.isAppClip`), so the invocation URL takes the Universal Link path
through `SceneDelegate`. Shared code must stay clip-safe: a clip has no Bonjour, so
§8 discovery and advertising are off there (see Apple's
[App Clip limitations](https://developer.apple.com/documentation/appclip/choosing-the-right-functionality-for-your-app-clip)).
Invocation hosts are the clip's `appclips:` entitlements in `project.yml`; each must
serve an AASA naming the clip, and which URLs open it is set by the App Clip
experiences in App Store Connect (`store/appclip/add_advanced_experiences.py`). An
experience matches by URL prefix and takes no pattern, so one for a host opens the
clip for every URL on it, the bare domain included. Only game hosts get one for that
reason: `paperballoon.games` is the website, and no room QR points at it. Apple's
default App Clip link (room link in `url`) also opens the clip, and `incomingJoinLink`
unwraps it.
