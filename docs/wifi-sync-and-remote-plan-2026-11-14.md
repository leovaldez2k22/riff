# Wi-Fi sync and remote control plan

14 November 2026. Status: feature list accepted by the owner on 14 November; queued; nothing implemented.

**Version: 0.40.0, released together with the Riff desktop (laptop) app.** The owner (14 November) folded this plan into the same 0.40.0 as Kyant glass, the Automix overhaul, cache reduction and further features, so that release waits for the desktop app; the order of work is unchanged (Kyant and Automix first).

**When it starts:** after the Automix overhaul ([plan](automix-audit-and-improvement-plan-2026-11-13.md)) and then the [cache reduction plan](cache-reduction-plan-2026-11-13.md) are finished (owner, 14 November: cache reduction first). Each phase below starts only on the owner's word.

Code references are to the working tree of 14 November (branch `kyant-phase6`). Check them against the current code before each phase.

## What this is

Riff on the phone and Riff on the laptop find each other on the same Wi-Fi, pair once, and then:

- keep Riff's own data in step (history, Riff playlists, saved lists, never-play),
- hand playback from one device to the other,
- control each other (play, pause, skip, seek, send songs, sleep timer).

No server, no cloud account and no outside service. Everything goes directly between the owner's devices, encrypted with a key made at pairing. YouTube Music account data (likes, YouTube Music playlists, subscriptions) already syncs through the account and is not part of this.

The owner chose this over Firebase, Cloudflare, a Tailscale-only setup and a Plex-style always-on server (14 November): it is free, adds no SDK to the APK and keeps the data on the owner's devices. Typing a Tailscale address into "Connect by address" (1.5) gives away-from-home use without any extra work.

## The desktop app

0.40.0 ships when both sides are ready, so this plan moves with the desktop app's own plan (`PLAN.md` on branch `desktop/foundation`, checked out in the worktree `.claude/worktrees/desktop`; 12 phases since Phase 12 was added on 7 November). It has no Wi-Fi sync tasks yet, so the desktop side's pairing, protocol and listener work must be added to it before Phase 1 here starts. Rules:

1. **One protocol and one merge, written once.** The message format, change log, merge rules and backup format are plain Kotlin with no `android.*` imports, so the desktop app uses the same code (the `:shared` module of the [Windows port study](feasibility-windows-port-2026-10-27.md), or a copy kept identical by a shared test suite until that module exists). Android-only pieces (`NsdManager`, Keystore, the playback service) sit behind small interfaces.
2. **The Android side does not wait for the desktop app.** Its tests run against a fake laptop: a JVM test server speaking the same protocol (`FixtureHttpServer.kt` in `testSupport` is the existing pattern). Finished Android phases stay hidden behind a switch until the desktop app can pair.
3. **What each phase needs from the desktop app:**

| Phase here | Desktop app must have |
|---|---|
| 1 Pairing | A running app with settings storage and a network listener; DPAPI key storage; the Windows firewall prompt handled |
| 2 Sync and backup | Its own local data store (history, playlists, saved lists, never-play) in the same record shapes |
| 3 Handoff | Playback with a queue and seeking |
| 4 Remote control | Play/pause/seek/next from outside the window; a sleep timer; full-screen lyrics for 4.9 |
| Tentative touch remote | Queue editing and search reachable from outside the window |

Before each phase here starts, check the desktop `PLAN.md` for where these stand and write it in this plan's log. Where the desktop side is behind, build the Android side against the fake laptop and keep it hidden.

4. **Release gate for 0.40.0:** both apps pass the cross-device checks (the verification section) on the owner's phone and laptop, on home Wi-Fi and on a phone hotspot.

## Design in brief

- **Roles.** The laptop listens; the phone connects. With more than two devices, each phone connects to each paired laptop it finds; two phones sync through a laptop.
- **Finding.** The laptop announces `_riff._tcp` on the local network. The phone looks with Android's `NsdManager` (no library). "Connect by address" covers networks where announcements are blocked.
- **Link.** One WebSocket per connection. The phone uses OkHttp's WebSocket client, which is already in the APK through `ktor-client-okhttp` and Coil, so no new library. The desktop app may use Ktor server (no size limit there).
- **Security.** Pairing: the laptop shows a 6–8 digit code, the phone types it, and both derive a shared key with a password-authenticated exchange so the code is never sent. Every message is encrypted with AES-256-GCM, numbered against replay, and ignored unless it comes from a paired device. Keys: Android Keystore on the phone, DPAPI on Windows.
- **Change log.** Every synced record gets a stable id, a last-changed time, the device that changed it and a deletion marker. The newest change wins; deletes travel as markers and are cleared after every paired device has seen them. Records stay separate per YouTube Music account, as `LocalCollections.kt` keeps them today (`account_<owner>_…`).
- **Starting point.** `LocalDataTransfer.kt` / `LocalDataModel.kt` (`DataRecord`) already define the record shapes and their checks. Reuse them; add the id, time and deletion fields.
- **Protocol version.** Sent at connection. A device that is too old says so plainly instead of syncing half.
- **Battery.** The phone keeps the link open only while Riff is in front or playing (the playback service already runs then) and stops looking for devices otherwise.

## Features

★ marks the items the owner added on 14 November after the first list.

### Phase 1: Pairing and finding each other

1. Find devices on the home network automatically (`NsdManager`).
2. Pair once with a code shown on the laptop and typed on the phone.
3. Keep keys in the Android Keystore and in DPAPI on Windows.
4. Paired devices list: name, last sync, **Forget device**.
5. Connect by address when finding fails (also makes Tailscale work).
6. Encrypted, checked connection; unpaired devices are ignored.
7. Laptop listens, phone connects.
8. Plain messages when the Wi-Fi stops devices talking to each other (college, office, public Wi-Fi), suggesting the phone's hotspot.
9. ★ Any number of paired devices (second laptop, tablet), in the protocol from the start.
10. ★ Connection test in Diagnostics: is the laptop visible, link speed, when each step last worked.

### Phase 2: Data sync and backup

11. Synced: play history (Encore counts both devices), Riff playlists, saved lists (favorites, playlist, recents), never-play.
12. Change log with ids, times and deletion markers; newest change wins.
13. The first sync merges both devices' data; nothing is replaced.
14. Data stays separate per YouTube Music account.
15. Sync on connect, after each change while connected, and on **Sync now**.
16. Changes made apart wait and go across on the next connection.
17. Sync status: last synced, what changed, errors.
18. Sync off, entirely or for one device.
19. ★ The laptop keeps dated backups of the phone's data (daily for a week, weekly for a month) and can set up a new phone or undo a bad import or a mass delete.
20. ★ Copy settings once: *Copy EQ / crossfade / Automix from phone* (and the reverse). A one-time copy; device settings do not sync.

### Phase 3: Handoff

21. **Continue on laptop / Continue on phone**: song, position, queue, shuffle and repeat.
22. The first device pauses once the other starts.
23. Only the song id and position travel; each device fetches its own stream.
24. ★ A **Continue on laptop?** prompt when the phone joins home Wi-Fi while playing.

### Phase 4: Remote control

25. Play/pause, next/previous and seek on the laptop from the phone.
26. The laptop's now playing shown live on the phone (title, artwork, progress).
27. Both ways: the laptop can control the phone.
28. One device plays at a time: the latest to press play wins.
29. The link stays open only while Riff is open or playing.
30. ★ Send to the other device: *Play on laptop* and *Add to laptop's queue* in song, album and playlist menus, both ways.
31. ★ Pause the laptop when the phone rings; optionally resume after the call (from Riff's existing audio-focus handling).
32. ★ Shared sleep timer: a timer set on one device can stop both.
33. ★ The laptop as a lyrics screen: full-screen synced lyrics and artwork while the phone plays.

### Tentative (the owner may drop it)

34. ★ Phone as a touch remote: a larger remote screen with the laptop's queue (view and edit) and search.

### Later, not in 0.40.0

- Laptop controls in the phone's notification and lock screen.
- Laptop volume control (care needed: see the 13 November volume slider incident).
- Pairing by QR code.

### Left out on purpose

- Device settings (EQ, boost, crossfade, data saver, haptics, glass): per device; item 20 copies them once.
- Downloads (files and list), YouTube Music sign-ins and cookies, caches.
- Sync over the internet, except through a Tailscale address the user types.
- Not picked on 14 November: desktop shortcuts controlling the phone, Encore by device, copying downloads over Wi-Fi, playing in sync on several devices (close to dropped feature 19, which stays dropped).

## Open decisions (ask the owner before Phase 2)

| Question | Proposed |
|---|---|
| Sync hidden ("not interested") items? Today they are per device (`LocalDataModel.kt`, the comment on `Pin`) | Yes |
| Sync speed-dial pins? | No |
| Sync recent searches? | Owner's call |
| One history on/off and retention setting for all devices? | Yes; otherwise histories never agree |

## Things to check before building

- **Local network access on newer Android.** Riff targets API 36 and compiles against 37. Check whether the target level requires a permission or prompt for local network connections and finding, and plan the permission screen.
- **Windows firewall.** The first listen shows a prompt; the desktop app explains it before it appears.
- **Privacy policy.** [privacy.md](privacy.md) gains a section: data moves only between paired devices, encrypted; nothing leaves the network.
- **Allow-lists.** `WebBoundaries.kt` is for web content; the sync link is separate, but it must accept only local addresses, plus a typed address the user entered.
- **Size.** Riff's APK must grow as little as possible: no new library on Android is planned.

## Verification

Per subphase: focused tests (`:app:testRiffDebugUnitTest`, and `:app:testPlusDebugUnitTest` for shared code) against the fake laptop. Before a phase is called done: `python scripts/quality/verify.py --lane pr`.

Cross-device checks for the 0.40.0 gate, on the owner's phone and laptop:

- pair, forget, pair again; a wrong code is refused,
- sync both ways, including deletes and edits made on both sides while apart,
- first sync with data on both devices loses nothing,
- backup and restore to a cleared phone,
- handoff both ways, mid-song,
- every remote control item, with the delay noted,
- the same on a phone hotspot, and the plain message on a network that blocks device-to-device traffic,
- battery: the link closes when Riff is in the background and not playing.

**Owner, 27 November 2026:** the 24 November live test (pairing, handoff both ways, remote control, lyrics screen, address changes) counts for this gate; the rest of the list is skipped for 0.40.0 and not tested on the two devices.

Never tap the full player blindly during these checks (13 November volume slider incident).

## Implementation log

| Date | Phase | What was done | Desktop app status checked |
|---|---|---|---|
| 14 Nov 2026 | — | Plan written; queued after the Automix overhaul and then cache reduction (owner's order) | Desktop `PLAN.md` not on this laptop |
| 14 Nov 2026 | — | Correction: the desktop `PLAN.md` is on this laptop, in the `desktop/foundation` worktree | 85 of 151 tasks ticked; Phases 1, 3, 9 done; 6–8 coded but held for the owner's screen (R1.12) and listening (R1.13) sessions; Phase 11 (release) not started; no Wi-Fi sync tasks yet |
