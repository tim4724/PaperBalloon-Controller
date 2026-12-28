# Paper Balloon Controller Contract — v1

The interface between the **Paper Balloon launcher** — the Android app (WebView) and iOS app
(WKWebView), identical unless a section says otherwise — and a **game's controller page**.
A game that implements it plugs in with no launcher change beyond its entry in
`games-manifest.json`.

The launcher handles joining and the player's name, and draws nothing over a running game
unless the game asks (§2). The page spans the whole screen and owns everything on it,
including its close button. The launcher's own screens come only before the page shows
or when it fails to load: a join cover and a retry cover, each with its own close.

**Rules for every section:**

- **Feature-detect.** Shell behavior is gated on `window.PaperBalloonHost`, which only the
  launcher defines; the same deployed controller must keep working in a plain browser.
- **Bundle your contract code.** Game origins typically ship `script-src 'self'`; inline
  scripts never run. The launcher's own injections are exempt.
- **`pb*` is reserved** for query params. Don't mint your own; ignore ones you don't know.
- Everything a page sends is untrusted; the launcher validates it.

## 1. Launcher → game: `PaperBalloonHost.name`

```js
const name = window.PaperBalloonHost?.name ?? myBrowserName;
```

The player's name, shared across games: a non-blank string of at most 16 UTF-16 code
units (`name.length <= 16`). It is there before the page's first script runs and always
current. The launcher asks for it before the player's first game, so a game never has to. An
Android WebView too old for document-start scripts has neither `name` nor `editName` —
the fallback above covers it.

## 2. Rename: `PaperBalloonHost.editName()`

Optional. The launcher owns the name and its rules, so a game that offers a rename opens
the launcher's name sheet instead of its own field:

```js
renameButton.onclick = async () => {
  if (!window.PaperBalloonHost?.editName) return openOwnNameField();   // browser
  const name = await PaperBalloonHost.editName();   // null when the player dismisses it
  if (name) applyAndTellTheDisplay(name);
};
```

The resolved name already meets the launcher's rules and is from then on
`PaperBalloonHost.name`, here and in every later game. Every call gets its own sheet and
answer: one made while a sheet is still closing opens a new sheet once it has gone.
Android back while the sheet is up dismisses it (resolving `null`) and never reaches the
page's `back()` (§9).

The sheet takes its look from standard page styling, read when `editName` is called:

| Source | Sheet |
|---|---|
| `<meta name="color-scheme">` (§4) | light or dark text and controls |
| `<meta name="theme-color">` | surface — keep it readable in that scheme |
| CSS `accent-color` on `:root` | Save button and field accent |

Anything absent falls back to the launcher's own palette.

## 3. Game → launcher: `PaperBalloonHost.leave()` and `gameEnded(reason)`

Both close the web view and return home; the first call wins. Don't also navigate.
Closing the web view destroys the page and with it its connections, relay socket
included, so there is nothing to clean up first. (§7's lingering socket is a page that
stays alive in the background, not one that is closed.)

- **`leave()`** — the player's own exit. Draw a visible close button that calls it: while
  back is `off` or `page` it is the only way out (§9). Whether to confirm first is the
  game's call. Never call `leave` when it doesn't exist; in a
  browser the button is yours to repurpose or hide.
- **`gameEnded(reason)`** — a terminal end the player didn't choose: room closed, display
  gone, join rejected. Not for match-over or "play again". Home shows a message:

| `reason` | Message |
|---|---|
| `game_ended` | "The party ended" |
| `room_not_found` | "Room not found" |
| `room_lost` | "Connection lost. Scan your QR code on the big screen to rejoin." |
| `game_full` | "Room is full" |
| `replaced` | "You joined from another device" |
| anything else | "The party ended" |

Use `room_lost` when the player was already in the lobby or match and the relay
confirms that the room no longer exists. The display may have moved the same game
to a new room. Keep retrying temporary connection failures in the controller.
An explicit room closure is still `game_ended`.

Use `room_not_found` if the room was already missing on the first join. Also
send it in place of `room_lost` unless `PaperBalloonHost.supportsRoomLost?.()`
returns true. Older launchers show “The party ended” for unknown reasons.

## 4. Game → launcher: `<meta name="color-scheme">`

The status bar stays visible in portrait, drawn over the page; its icon color follows the
page's `color-scheme` meta, watched live.

| `content` | Icons |
|---|---|
| `dark` | light |
| `light`, or no meta | dark |
| `light dark` | follow the system |

Keep the band under the status bar (`env(safe-area-inset-top)`) calm and in that scheme.

## 5. Layout: full screen and the safe area

The page covers the whole physical screen. Let visuals bleed to the edges; keep
interactive UI inside `env(safe-area-inset-*)`, which requires `viewport-fit=cover`.

- The insets are the platform's own: status bar, display cutout, iOS home indicator, and
  the Android navigation bar while it is shown (§9). Each side is its own value.
- They change with rotation (§10) and §9 — read them live.
- The keyboard never resizes the layout viewport or moves the insets; a focused field
  shrinks `visualViewport` as in a browser.
- On an Android WebView older than Chromium 136, which can't report system bars, the
  launcher keeps the page below the bars instead and the insets read 0.

```css
#hud { padding: env(safe-area-inset-top, 0px) env(safe-area-inset-right, 0px) 0
                env(safe-area-inset-left, 0px); }
/* Centered on the physical screen: level the pair yourself. */
#wheel { padding-inline: max(env(safe-area-inset-left, 0px), env(safe-area-inset-right, 0px)); }
```

## 6. Display → relay: controller-URL template

A typed room code carries no origin, so the display registers where its controller lives
when it creates the room:

```
Client → relay:  create { clientId, maxClients, url? }
```

- For the standard join link, put the room code in the first path segment and the
  instance in the fragment, as in `https://play.example.com/{room}#{instance}`.
  The relay fills in `{room}` and `{instance}` wherever the template uses them.
- It must name the controller's own origin. `paperballoon.games` itself is the website
  and hosts no controller; its subdomains may.
- An invalid template rejects the whole create, so plain-http dev setups pass none — their
  rooms are then joinable only by scanning.
- It may carry `pbp=tvos|androidtv|web` naming the display. Put it in the template: the
  launcher reads it wherever it first appears and renders the device name itself.

The launcher uses `GET {relayBase}/room/{code}` to resolve typed codes and
nearby rooms (§8).

```
200 → { url?, origin?, clients, maxClients }
404 → Room not found
503 → Routing temporarily unavailable
```

On `503`, the room may still exist. The launcher keeps any saved room and
allows a retry. The controller must never call `gameEnded()` (§3) for a
temporary routing failure.

`url` arrives with placeholders filled in. The launcher checks for HTTPS, an
allow-listed host and no embedded credentials. It loads the returned URL as-is
without requiring a particular path or query layout. For rejoin and nearby discovery,
the launcher keeps the code it looked up, even if the URL omits it. Without a
registered template, a code can't be joined that way.

## 7. Launcher → game: synthetic `pagehide` on background

When the app goes to the background, the launcher dispatches
`new PageTransitionEvent('pagehide', { persisted: true })` on `window`. Close the relay
socket there, or the display keeps a zombie player (iOS never drops the socket on its own).
Reconnect on the standard `visibilitychange` → `visible`. On a quick return, WebKit
can stay visible throughout the trip. In that case the iOS launcher dispatches
`visibilitychange` when the app becomes active again. Both events use the same
handlers as in a browser.

## 8. Native display → LAN: room advertisement

A native display (tvOS, Android TV) may advertise its room over DNS-SD as
`_paperballoon._tcp.local`, for one-tap join. The instance name is the display's label
("Living Room"), shown with its whitespace collapsed and cut at 24 UTF-16 code units. A
display that names the record itself appends ` · Paper Balloon` ("Living Room · Paper
Balloon"), which the launcher strips: some Android TV builds refuse a registration whose
instance name the device's own services already use, even under another service type. Shorten the label, not the suffix, to fit
DNS-SD's 63 bytes. A display that leaves the name to the OS — tvOS must, as it can't read
its own name — goes without. A clash rename's ` (2)` after the suffix is kept.

| TXT key | Value |
|---|---|
| `c` | Required. The room code as shown on screen. |
| `pbr` | Launcher-only: marks a controller relaying a room it is in. Displays never set it. |

- The code is the whole payload: the launcher resolves it through §6, so the record
  carries no URL and can't point anywhere. The SRV port is never dialed.
- Advertise at create, send a goodbye at close. Withdrawing while full is optional.
- New TXT keys are fine; a shape old launchers must not read needs a new service type.
- Discovery is optional: it needs the Local Network permission and fails on isolated
  networks, so keep showing the QR and code. Treat the LAN as unreliable.
- Android gates the page's LAN traffic behind that same permission. Until it is answered,
  the Android launcher holds the top frame's `setLocalDescription` calls and asks at the
  first one; either answer lets them through. So open WebRTC from the top frame and at
  join, not mid-round, where the system dialog would land on gameplay, and don't time out
  its setup around that wait. WebRTC is the only LAN traffic the launcher asks for: a
  page's `fetch` or WebSocket to a LAN address just fails until the permission is granted.
  iOS exempts web view traffic and never asks there.

## 9. System back: `PaperBalloonHost.setBackMode(mode)` + `back()`

Tell the launcher where a back goes, and update it whenever that changes:

```js
window.PaperBalloonHost?.setBackMode?.('off');     // match running: edges are gameplay
window.PaperBalloonHost?.setBackMode?.('page');    // dialog open: back goes to back()
window.PaperBalloonHost?.setBackMode?.('leave');   // lobby / results: back leaves the game
```

| Mode | Android: back gesture and button | iOS: swipe in from the leading edge |
|---|---|---|
| `off` | nothing | nothing |
| `page` | calls `back()` | nothing |
| `leave` | leaves like `leave()` | the system's swipe back, sliding the game away to home |

Any other value is `off`. Every page load starts at `leave`, so a page that never loads
right can still be backed out of: send `off` before the edges become gameplay. iOS has no
system back, only the swipe that pops a whole screen, so it never steps back inside the
page: there a dialog closes by its own controls. While back is on, its edges belong to the
launcher (no drag-from-the-edge controls), and on Android the navigation bar comes back —
in portrait, and in landscape too for 3-button navigation — and grows that edge's inset.

In `page` mode each back calls:

```js
window.PaperBalloon = window.PaperBalloon || {};
window.PaperBalloon.back = () => {
  closeDialog();
  return true;   // consumed → the player stays
};
```

Only a synchronous literal `true` consumes; anything else (no handler, a Promise, a
throw) leaves like `leave()`.

## 10. Game → launcher: `PaperBalloonHost.setOrientation(mode)`

The launcher is portrait. `setOrientation('landscape')` turns to landscape and follows the
sensor between its two sides; anything else means portrait. It resets to portrait on any
page that finishes loading without asking — a reload of a landscape page holds landscape
if it asks again from an external `<head>` script. Asked that early, the launcher keeps
its join cover up until the turn is done, so the page is never seen portrait-shaped.

A large screen locks neither way — the iPhone Duo's inner screen, and on Android any screen
600 dp or more across (Android 16+ ignores the request there): the page fills it in
whatever shape the player holds it, so a landscape game shows its own "turn your phone"
prompt there, as in a browser.

A rotation keeps the page and its socket running; the game sees `resize`, the orientation
media query, and new insets. In landscape the status bar is hidden, so the top inset
usually drops to 0 and the side insets carry the cutout and any navigation bar.

## 11. Game → device: `navigator.vibrate(pattern)`

The standard Vibration API. Android's WebView has it; the iOS launcher defines it (WebKit
doesn't), so the usual `if (navigator.vibrate)` guard works in both apps. Keep haptics
decorative — mobile Safari still has none.

The motors differ (Android coasts through short gaps, iPhone starts and stops dead), so
stay within patterns that feel alike on both:

- **Tap:** one pulse of 10–40 ms.
- **Rhythm:** pauses of 50 ms or more, e.g. `[10, 50, 10]`.
- **Held buzz:** a pulse of 100 ms or more, re-issued before it ends, stopped with
  `vibrate(0)`.
- **Lighter** means shorter or sparser pulses — never pauses under 50 ms.

Keep a pattern within 99 entries and 5 s in all: past that the two platforms cut it
differently.

## 12. Game → launcher: `PaperBalloonHost.haptic(primitive, scale)`

A weaker or shaped tap than §11 can make: one of Android's composition primitives
(`VibrationEffect.Composition`) at a given strength. On iOS, where Core Haptics has no
built-in primitives, the launcher reconstructs each effect to match AOSP's target duration,
intensity, and sharpness curves. (AirConsole offers the same primitives.)

```js
if (window.PaperBalloonHost?.haptic) PaperBalloonHost.haptic('click', 0.7);
else navigator.vibrate?.(14);
```

| `primitive` | Feel |
|---|---|
| `click` | strong, crisp tap |
| `tick` | light, sharp tap, for rapid repeats |
| `low_tick` | soft, low tap, for rapid repeats |
| `thud` | low knock that rings out (~300 ms) |
| `spin` | wobble (~150 ms); best two or three in a row |
| `quick_rise`, `slow_rise` | builds to a peak (~150 / ~500 ms) |
| `quick_fall` | drops from a peak (~100 ms) |

- `scale` is clamped to 0–1; 0 is the faintest buzz, not silence.
- One primitive per call; each call replaces whatever is playing.
- Always plays something — the closest available effect where the device lacks one.
- An unknown name, or a `NaN`/infinite scale, plays nothing — and stops nothing: whatever
  was playing plays on.
- On Android these follow the media-vibration setting, not touch feedback.

### `PaperBalloonHost.hapticComposition(steps)`

Several primitives in one call, timed — a rumble under a held control, a rhythm, a knock
after a tap. The step shape and timing mirror Android's composition API
(`VibrationEffect.Composition`). AirConsole exposes the same structure, so sequences
written for it play here unchanged:

```js
// A held-control rumble: a low tick, 60 ms of rest, again — ~1.8 s, re-issued before it ends.
const rumble = Array.from({ length: 25 }, (_, i) => ({ primitive: 'low_tick', scale: 1, delay: i ? 60 : 0 }));
if (window.PaperBalloonHost?.hapticComposition) PaperBalloonHost.hapticComposition(rumble);
else navigator.vibrate?.(Array(25).fill([12, 60]).flat());
// ...and on release:
PaperBalloonHost.hapticComposition([]);
```

Each step is `{ primitive, scale, delay }`: a primitive and scale as above, and `delay` in
milliseconds of rest AFTER the previous step ends (0 plays on its heels; the first step's
delay is a lead-in).

- The valid prefix plays: the first malformed step — an unknown primitive, a `NaN`/infinite
  scale, a negative or non-finite delay — ends the sequence there. A sequence with no valid
  step plays nothing and, like an unknown name to `haptic()`, stops nothing.
- Capped at 32 steps and 5 s of run time, delays and the primitives' own lengths together.
- Each call that plays — this, `haptic()` or a §11 pattern — replaces whatever is playing;
  an empty sequence stops this or a `haptic()`. On Android a §11 pattern and §12 don't stop each
  other: `navigator.vibrate(0)` does not reach §12, and an empty sequence does not reach
  §11.
- Feature-detect it on its own: a launcher may have `haptic` without this.

## 13. Browser → launcher: offering the app

Players should play in the app; the browser is the fallback for those who won't install.
So a page opened in a browser (`!window.PaperBalloonHost`) offers the app before the player
joins, and keeps a way to play on in the browser. The two platforms differ:

- **Google Play** carries the room through the install. Put the page's join URL, the one its
  QR encodes, in the `referrer`:

  ```js
  'https://play.google.com/store/apps/details?id=games.paperballoon.controller&referrer='
    + encodeURIComponent(joinUrl)
  ```

  The first launch after that install joins the room like a scanned link: untrusted,
  checked against the manifest's hosts, and only within 30 minutes of the install starting.

  An app that is already installed gets no referrer: Play offers Open, which lands on
  home. In a Chromium browser, wrap the Play link in an intent link instead, which opens
  the installed app on the room and falls back to Play otherwise:

  ```js
  'intent:' + joinUrl.slice('https:'.length)   // keeps joinUrl's #fragment: Android splits at the last '#'
    + '#Intent;scheme=https;package=games.paperballoon.controller;S.browser_fallback_url='
    + encodeURIComponent(playUrl) + ';end'
  ```

  The join URL has to match the app's link filters in `AndroidManifest.xml`, or the
  intent falls back to Play even with the app installed. Firefox and in-app WebViews
  don't reliably handle intent links; give them the Play link.
- **The App Store** carries no room (iOS has no install referrer); the player scans the
  code again once the app is installed. Link its page:

  ```js
  'https://apps.apple.com/app/id6825072879'
  ```

  Don't link the App Clip: a Camera scan of a room link already opens it (every game host
  is a clip invocation host, `ios/README.md`), and Apple's default clip link is unreliable
  outside Safari. Offer the app on iPhone only, which it is built for; iPadOS Safari
  reports a Mac user agent, so matching `iPhone` leaves iPads out.

## Platform note: tilt controls

Motion and orientation events are plain web APIs; the launcher grants iOS's sensor gate
for allow-listed origins, so no dialog appears in either app. iOS still requires the
request to come from a user gesture:

```js
// In the tap that enables tilt — not at load.
if (typeof DeviceOrientationEvent?.requestPermission === 'function') {
  if (await DeviceOrientationEvent.requestPermission() !== 'granted') return showTiltUnavailable();
}
addEventListener('deviceorientation', onTilt);
```

A missing `requestPermission` means no gate (Android), not a missing sensor.

## Checklist for a new game

1. Use `PaperBalloonHost.name` as the player's name (§1); offer a rename through
   `editName()` (§2).
2. A close button calling `leave()`; `gameEnded(reason)` on terminal end (§3).
3. A `color-scheme` meta (§4).
4. `viewport-fit=cover`, interactive UI inside `env(safe-area-inset-*)` (§5).
5. Close the socket on `pagehide`, reconnect on `visibilitychange` (§7).
6. A controller-URL template on room create (§6) and an entry in `games-manifest.json`.
7. In a browser, offer the app before joining (§13).
8. *Optional:* Android back (§9), landscape (§10), haptics (§11–12), mDNS for native
   displays (§8).

<https://test.paperballoon.games/PBTEST> is a reference controller exercising every
touchpoint; its source, `controller-test.html` in the paperballoon.games site repo, changes
together with this document.

## Versioning

There is no version on the wire: every touchpoint is feature-detected, so additions need
no coordinated release. A change old games can't survive ships under a **new** param or
bridge name, never as a redefinition. "v1" names this document, not a handshake.
