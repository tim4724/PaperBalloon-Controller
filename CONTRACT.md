# Paper Balloon Controller Contract — v1

The launcher resolves the link, supplies the player's name and opens the controller
full screen in Android WebView or iOS WKWebView. The controller joins the relay.
The launcher offers Close after three seconds of loading or immediately on a load error.
Once the page appears, the game owns the screen and the exit.

## Checklist for a new game

- **Display** — [manage the room (§6)](#6-join-and-reconnect), show its QR and code,
  and [recover lost updates (§3)](#3-exit-and-recovery). List the game and hosts in
  the [catalog](README.md#where-things-live).
- **Controller** — use the player's name (§1), handle exits and recovery (§3),
  respect system bars and safe areas (§4–5), and suspend and resume (§7).
- **Phone browser** — offer the app and keep browser play available (§13).
- **As needed** — rename (§2), local networking (§8), Back (§9), landscape (§10),
  haptics (§11–12) and [tilt](#tilt-controls).

Detect the launcher by `window.PaperBalloonHost`. Check each feature independently.
The same page must work without the bridge. Bundle scripts for `script-src 'self'`.
The launcher reserves `pb*` query parameters. The one exception for displays is
the optional `pbp` platform hint (§6). Ignore unknown `pb*` parameters.

The launcher checks join destinations and bridge arguments. Validate relay and peer
messages in the game. Embed only trusted content because every frame gets the bridge.

## 1. Player name

Read `window.PaperBalloonHost?.name ?? browserName` on each join. The launcher asks
before the first game and provides a nonblank name of at most 16 UTF-16 code units
before the first script runs. Older Android WebViews without document-start scripts
lack both `name` and `editName`.

## 2. Rename

If players can rename themselves, use the launcher sheet when available.

```js
async function rename() {
  const host = window.PaperBalloonHost;
  if (!host?.editName) return openGameNameField();
  const name = await host.editName();
  if (name !== null) applyAndTellTheDisplay(name);
}
```

Calls queue in order. Saving updates `host.name` across games. Dismissal resolves to
`null`. Android Back dismisses the sheet and consumes the gesture. The sheet follows
the page's color scheme (§4). On request the launcher reads `<meta name="theme-color">`
and `accent-color` on `:root` for the surface and accent, with launcher defaults.

## 3. Exit and recovery

**Keep Leave available** even when the display cannot respond. An overlay that
covers the exit must offer its own way out. A dialog can close locally to reveal
Leave. Reconnect and rotation screens must show Leave and enable Back (§9).
Call `window.PaperBalloonHost?.leave?.()` when the player chooses to leave.

**Report a session end** with `window.PaperBalloonHost?.gameEnded?.(reason)` only
when the player cannot continue. Both methods return home and close the page and its
connections. The first call wins. Do not navigate after handing off. If a method
is absent, use the browser flow.

| Event | Controller action or `gameEnded` reason |
|---|---|
| Round over or Play Again | Stay in the game. |
| `Server busy` on `send` | Stay connected. The relay won't resend the message. |
| HTTP 503, timeout, lost connection or close 1013 | Retry with backoff and the same `clientId`. Offer Reconnect if retries stop. |
| Display absent (slot 0 missing or `Target peer not found` for slot 0) | Wait for the display. |
| A specific relay instance is unreachable or reports a missing room | Retry by code (§6). |
| Room missing before the game confirms the seat | `room_not_found` |
| Room missing after the game confirms the seat | `room_lost` with the fallback below |
| Room closed (4001), whether the host ended it or timed out | `game_ended` |
| Join refused with `Room is full` | `game_full` |
| Another connection took the slot (4000) | `replaced` |

**If the display drops out**, wait with Leave available until slot 0 returns or
the relay closes the room (4001). With a phone connected, the relay waits about
two minutes. Never end the session on a local timer.

**Unlisted relay errors never end a session.** If one blocks a join or rejoin,
show an error with Retry and Leave. This includes `Server full` and
`Room slot limit reached`. After `joined`, controllers ignore unlisted errors.

**Recover lost updates** without replaying stale inputs or duplicating one-off actions.

- Controllers retry an unanswered greeting when slot 0 returns, or after a delay
  if the display is still connected. Resend the desired Ready state if unconfirmed.
- If `Server busy` may have rejected a `set_state`, the display must republish
  the **latest snapshot** for that room with backoff. The error doesn't identify
  which message failed. Keep at most one retry pending and cancel it if the room changes.

The relay's `joined` assigns a slot. The game confirms the seat on admission to the
lobby or match. Remember that decision across reconnects and reloads (§6).

```js
function reportMissingRoom(wasSeated) {
  const host = window.PaperBalloonHost;
  if (!host?.gameEnded) return showMissingRoomInBrowser(wasSeated);
  const lost = wasSeated && host.supportsRoomLost?.() === true;
  host.gameEnded(lost ? 'room_lost' : 'room_not_found');
}
```

`room_lost` asks the player to scan their QR. Unknown `gameEnded` reasons show “The party ended”.
The launcher keeps the saved room for `replaced` and clears its rejoin card for
`game_full`. Other terminal reasons suppress the room's cards. These rules apply
to the launcher UI. The controller manages its own relay record (§6).

## 4. Status bar

Set `<meta name="color-scheme">`. The portrait status bar overlays the page and tracks
changes. `dark` gives light icons, `light` or no meta gives dark icons, and `light dark`
follows the system. Keep the area underneath legible.

## 5. Safe areas

Use `viewport-fit=cover`. Let backgrounds reach the edges. Keep controls inside
the live insets, which can change independently with rotation or Back mode.

```css
#controls {
  padding: env(safe-area-inset-top, 0px) env(safe-area-inset-right, 0px)
           env(safe-area-inset-bottom, 0px) env(safe-area-inset-left, 0px);
}
```

To center on the screen, use the larger side inset on both sides. The keyboard shrinks
`visualViewport` while layout and insets stay fixed. Before Chromium 136 the Android
launcher fits the page below the bars and insets read zero.

## 6. Join and reconnect

Use the shared relay for new games. Send JSON text messages as defined in the
[Party Sockets protocol reference](https://github.com/tim4724/Party-Sockets/blob/main/README.md#protocol-reference).

| Action | WebSocket endpoint |
|---|---|
| Display creates a room | `wss://ws.paperballoon.games/` |
| Phone joins or either side rejoins | `wss://ws.paperballoon.games/{code}` |

For every join, keep the code in the WebSocket path. The relay routes the socket
before receiving `{ type: 'join', room, clientId }`. You can add `?instance=…` on the
first attempt. After a connection failure, timeout, HTTP 404 or HTTP 503 on a
pinned attempt, retry by code without the hint. A 503 never confirms a miss.
Ignore stale replies.

**Phones** must also retry a pinned `Room not found` by code. A 404 or
`Room not found` without the hint confirms the miss (§3).

Give the display and each phone its own private, unpredictable `clientId`. Reuse it
on retries. It grants control of the slot, so keep it out of QR links, install
referrers and peer messages. Use `crypto.randomUUID()` when available. Otherwise,
including on plain HTTP LAN hosts, hex-encode 16 bytes from
[`crypto.getRandomValues(new Uint8Array(16))`](https://developer.mozilla.org/en-US/docs/Web/API/Crypto/getRandomValues).

### Display

Register an HTTPS template on the controller's origin. `maxClients` includes the display.

```js
const create = {
  type: 'create', clientId, maxClients,
  url: 'https://play.example.com/{room}?pbp=web#{instance}'
};
```

Prefer `/{room}` with the instance in the fragment. The relay fills both placeholders.
To identify the display, include `pbp=web`, `pbp=tvos` or `pbp=androidtv` in the template.
The launcher uses the first value it sees. Preserve the query and fragment on seat links.

An invalid template rejects the whole create. Stay within 512 bytes, use only those
two placeholders and omit spaces and control characters. Omit `url` for HTTP
development. Only debug launchers accept local HTTP links.

**After a drop**, send `join` with the original code and `clientId`. Resume hosting
and publishing only if `joined.index === 0`. If assigned a guest slot, disconnect
immediately without sending game data or `close_room`. The code has been reused.

**If the relay refuses the rejoin** with `Room not found` or `Room is full`, the
display may treat that reply as final if it used its original `created.instance`
or no hint. With any other hint, retry by code first. Rooms stay on the
creating instance and the relay reserves slot 0 for the host.

**If the party is still running**, create a fresh room after a guest assignment,
a confirmed loss or an unexpected 4001. Replace the old code and QR. On 4000,
stop automatic rejoins so even a reload leaves the replacement host in control.

**When the party ends**, send `{ type: 'close_room' }` before closing the socket.
On web display exit, try to send it on `pagehide`. When a TV app goes into the
background, disconnect without `close_room` and rejoin on return.

### Launcher

Room codes are six case-sensitive Base58 characters.

- For a **typed or nearby code**, the launcher calls
  `GET https://ws.paperballoon.games/room/{code}`. It needs a 200 response with `url`
  and keeps the requested code even if the URL omits it. A 503 preserves any saved room.
- For a **direct link**, the launcher looks for a room code in path segments first,
  then query values. The first match supplies the code for the rejoin card.
  A link without a code still opens but gets no rejoin card.

The launcher loads validated URLs unchanged. The bridge supplies no separate room
code. Production requires HTTPS, an allowed host and no embedded credentials.
The apex `paperballoon.games` and `www.paperballoon.games` are excluded.

### Controller

**On reload, restore the room record before lookup.** Reuse the room's `clientId`
and save the first `joined.index` and `joined.url` (or `null`) alongside it. Start
new records with `wasSeated = false` and persist `true` only when the game confirms
the seat. Without storage, keep the record in memory and treat a reload as a fresh join.

**Check the room before resending player details.** Compare the new relay index and
URL with the saved values. Two absent URLs match. If either value changes, close
the socket and treat the old room as missing (§3). Compare relay replies only.
A QR may add `claim` or omit `pbp`.

Keep the record through `pagehide` and connection loss. On Leave, `replaced` or
`game_full`, stop automatic retries but keep the record for an explicit rejoin.
The same ID can reclaim a previous slot when space opens. Discard the record on
4001 or when the original room is confirmed missing.

**Keep game-specific recovery data separate.** Clearing the relay record must
preserve any hints the display uses to restore a seat, such as the previous room
and seat number. A new room gets its own relay record and a fresh seat confirmation.

## 7. Background and return

Use the same handlers in the launcher and browser. Connect only when the page is
visible and not suspended.

- **`pagehide` on `window`** — mark the page suspended even if the first socket
  doesn't exist yet. Close any socket, cancel retries and discard late replies,
  even after resuming. Neither `online` nor a permission result may start a
  connection while suspended. The launcher sends `pagehide` with `persisted: true`
  even if the page still appears visible.
- **`visibilitychange` on `document`** — when `document.visibilityState` is `visible`,
  resume a pending join, retry or active connection once with the same `clientId`.
  Keep ended sessions closed. If WebKit stayed visible, the iOS launcher dispatches
  this event on return.

## 8. Local network

For **optional TV discovery**, advertise `_paperballoon._tcp.local` on create. Withdraw
on close and optionally while full. Put the room code in TXT `c`. Omit URLs and the
launcher-only `pbr`. The launcher resolves the code through §6 and never dials the port.
Keep the QR and code visible. Incompatible formats need a new service type.

Android TV appends ` · Paper Balloon` to the label. Shorten the label to fit 63 UTF-8
bytes including the suffix. tvOS leaves naming to the OS. The launcher strips the
suffix, keeps clash numbers like ` (2)`, collapses whitespace and caps the label at
24 UTF-16 units.

Negotiate **WebRTC** from the top frame at join. Android can hold `setLocalDescription`
until the player answers the LAN permission prompt. Either answer releases it. Start
offer timeouts after that wait. Other LAN requests can fail without a prompt. iOS
web views are exempt from this gate.

## 9. Back

Call `window.PaperBalloonHost?.setBackMode?.(mode)` when the destination changes.

| Mode | Android Back | iOS leading-edge swipe |
|---|---|---|
| `leave` (initial) | Return home | Return home |
| `off` | Ignore | Ignore |
| `page` | Call `window.PaperBalloon.back()` | Ignore |

**Reconnect and rotation screens take precedence.** Set `leave` even if a dialog
is open underneath. Recompute the mode when the screen clears or a dialog opens
or closes.

Request `off` before using the edges for gameplay. Unknown modes select `off`.
In `leave` or `page`, reserve the edges. Android shows its navigation bar in
portrait and, with three-button navigation, in landscape too.

Only a synchronous `true` consumes Android Back in `page` mode. A missing handler,
throw, promise or other return exits. Give dialogs their own close control on iOS.

```js
// Pass the current screen and the top dialog, if any, on each UI change.
function syncBack(screen, dialog) {
  const host = window.PaperBalloonHost;
  if (!host?.setBackMode) return;
  let mode = screen === 'game' ? 'off' : 'leave';
  if (dialog?.open) mode = 'page';
  if (screen === 'reconnect' || screen === 'rotate') mode = 'leave';

  window.PaperBalloon = window.PaperBalloon || {};
  window.PaperBalloon.back = () => {
    if (mode !== 'page' || !dialog.open) return false;
    dialog.close();
    return true;
  };
  host.setBackMode(mode);
}
```

## 10. Orientation

Call `window.PaperBalloonHost?.setOrientation?.('landscape')` from an external classic
script in `<head>` to rotate behind the loading cover and preserve landscape on reload.
Any other value requests portrait. A load without a request resets to portrait.

Landscape follows the sensor and normally hides the status bar. Handle `resize` and
new insets without reconnecting. Show a turn prompt if needed on unlocked screens,
including the iPhone Duo inner screen, Android multi-window and Android 16+ devices
with a smallest width of at least 600 dp.

## 11. Optional vibration

Use `navigator.vibrate?.(pattern)` for decorative feedback. Both apps support it.
A browser may lack it. Patterns alternate pulse and rest in milliseconds, starting
with a pulse. `[0, 90]` is silent. Use `navigator.vibrate?.(30)` for one 30 ms tap.
Stay within 99 entries and 5 seconds.

For a similar feel across devices, use 10–40 ms taps, rests of at least 50 ms and
held pulses of at least 100 ms. Renew before the pulse ends. Stop with `navigator.vibrate?.(0)`.

## 12. Optional haptic primitives

Check `haptic` and `hapticComposition` separately. `window.PaperBalloonHost?.haptic?.('click', 0.7)`
plays a single tap. Android uses the media vibration setting and falls back on older
motors. iOS recreates the effects with Core Haptics.

| Primitive | Effect |
|---|---|
| `click`, `tick`, `low_tick` | Crisp, light or soft tap |
| `thud`, `spin` | Low knock (~300 ms) or wobble (~150 ms) |
| `quick_rise`, `slow_rise`, `quick_fall` | Rise (~150 or 500 ms) or drop (~100 ms) |

`scale` is clamped to 0–1. Zero is the faintest effect. A composition plays up to
32 `{primitive, scale, delay}` steps within 5 seconds including effects and delays.
`delay` is rest in milliseconds after the preceding effect or before the first.

The sequence ends before the first invalid step (unknown primitive, nonfinite scale,
negative or nonfinite delay). An invalid single effect or a nonempty sequence with
no valid steps leaves current playback alone.

New playback replaces the previous effect. An empty composition stops a native
effect. On Android, native and web vibration require separate stop calls.

```js
function playPair() {
  const host = window.PaperBalloonHost;
  if (host?.hapticComposition) {
    host.hapticComposition([
      { primitive: 'low_tick', scale: 1, delay: 0 },
      { primitive: 'low_tick', scale: 1, delay: 60 }
    ]);
    return () => host.hapticComposition([]);
  }
  navigator.vibrate?.([12, 60, 12]);
  return () => navigator.vibrate?.(0);
}
```

## 13. Browser app offer

In an iPhone or Android browser without `window.PaperBalloonHost`, offer the app before
the first join. Keep a visible option to play in the browser. Players returning to the
same room or scanning a personal recovery QR may resume directly.

On **iPhone only**, link to [the App Store](https://apps.apple.com/app/id6825072879).
Players scan again after installation. Leave App Clip invocation to the camera.

On **Android**, pass the complete HTTPS join URL, including query and fragment. Use
an intent in Chromium to open an installed app directly. Give Firefox and in-app
WebViews the Play link. The launcher validates an install referrer like a scan and
accepts it for 30 minutes from the start of installation.

```js
function androidOffer(joinUrl, useIntent) {
  const pkg = 'games.paperballoon.controller';
  const play = 'https://play.google.com/store/apps/details?id=' + pkg
    + '&referrer=' + encodeURIComponent(joinUrl);
  if (!useIntent || !joinUrl.startsWith('https://')) return play;
  return 'intent:' + joinUrl.slice('https:'.length)
    + '#Intent;scheme=https;package=' + pkg
    + ';S.browser_fallback_url=' + encodeURIComponent(play) + ';end';
}
```

For new hosts, check domain associations, [App Clip setup](ios/README.md#app-clip)
and [Android link filters](android/app/src/main/AndroidManifest.xml). The current
Android filter expects a six-character room path.

## Tilt controls

Check `window.DeviceOrientationEvent` on both platforms. Chrome and Android WebView
may expose `requestPermission()` and grant access immediately. The iOS launcher
grants requests for allowed origins, but iOS needs a user gesture. Let the player
join without waiting for tilt.

| What the page observes | Action |
|---|---|
| No `DeviceOrientationEvent` | Offer buttons. |
| Event available without `requestPermission` | Listen for `deviceorientation` directly. |
| `requestPermission` available | Call it in the tap that enables tilt. |
| `granted` | Start listening. |
| Rejected promise or `prompt` | No decision yet. Retry on the next tap to enable tilt. |
| `denied` | Offer buttons and stop asking. |

Offer buttons if no usable readings arrive while the page is visible and focused.
An event with both `beta` and `gamma` null is unusable.

## Tests and versioning

Try the [reference controller](https://test.paperballoon.games/PBTEST) and the
[room loss](tests/ui/room-lost.html) and [reconnect](tests/ui/reconnect.html) fixtures.
Keep the site's `controller-test.html` and `assets/controller-test.js` in sync with bridge changes.

v1 names this document. There is no wire version. Keep existing meanings compatible.
Use a new parameter or method name for a breaking change.
