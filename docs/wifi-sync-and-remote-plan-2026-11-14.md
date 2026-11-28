# Wi-Fi sync and remote control plan

14 November 2026. Status: feature list accepted by the owner on 14 November; Phase 1 started on the owner's word on 22 November and implemented on the phone side the same day, see the log. **Released in 0.40.0 on 28 November 2026**, together with the first Riff for Windows, shown in every build.

**26 November 2026 (owner):** the 0.40.0 phone release is held until Riff for Windows is fully built. Wi-Fi sync is now shown in every build (`wifiSyncShown` = true) and the reverse touch remote is on (`reverseTouchRemoteEnabled` = true); the rebuilt APKs carry both. Cross-device checks still wait for the desktop.

**27–28 November 2026 (owner):** the 24 November live test counts for 14.3 and 14.9–14.11; the other cross-device checks are skipped for 0.40.0 and are not asked again. 0.40.0 was published on 28 November with the phone and the laptop together.

**Version: 0.40.0, released 28 November 2026 with Riff for Windows.** The 25 November plan to ship the phone first was dropped on 26 November, when the owner held the release for the Windows app; Phases 1–4 and the reverse touch remote (Phase 7) are on in every build (`wifiSyncShown`, `reverseTouchRemoteEnabled`).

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

34. ★ Phone as a touch remote: a larger remote screen with the laptop's queue (view and edit) and search. **Owner, 23 Nov 2026: built into 0.40.0, inactive.** The shared messages are in `:riff-sync` (`SyncQueue.kt`); the phone side (steps 1–5: `WifiSyncLink` queue watch/edit state, `WifiSyncRemoteScreen.kt`, `LaptopNowPlayingCard` gated on `acceptedOnce`, local YouTube Music search, JVM/Robolectric/loopback device tests) is implemented behind `wifiSyncShown` and `acceptedOnce`; the desktop builds its side behind a switch that is off (Task 14.12). Plan: [touch-remote-plan-2026-11-23.md](touch-remote-plan-2026-11-23.md).

### Later, not in 0.40.0

- Laptop controls in the phone's notification and lock screen.
- Laptop volume control (care needed: see the 13 November volume slider incident).
- Pairing by QR code.

### Left out on purpose

- Device settings (EQ, boost, crossfade, data saver, haptics, glass): per device; item 20 copies them once.
- Downloads (files and list), YouTube Music sign-ins and cookies, caches.
- Sync over the internet, except through a Tailscale address the user types.
- Not picked on 14 November: desktop shortcuts controlling the phone, Encore by device, copying downloads over Wi-Fi, playing in sync on several devices (close to dropped feature 19, which stays dropped).

## Open decisions (answered by the owner, 22 November 2026)

| Question | Proposed | Owner, 22 November |
|---|---|---|
| Sync hidden ("not interested") items? Today they are per device (`LocalDataModel.kt`, the comment on `Pin`) | Yes | **Yes** |
| Sync speed-dial pins? | No | **Yes** |
| Sync recent searches? | Owner's call | **Yes** |
| One history on/off and retention setting for all devices? | Yes; otherwise histories never agree | **Yes** |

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
| 22 Nov 2026 | 1 | Phone side and shared protocol implemented, see below | Desktop `PLAN.md` (`desktop/foundation`, `fef98565`): 90 of 151 tasks ticked; **Phase 14 (Wi-Fi sync) still only proposed in `docs/desktop/release-0.40.0-plan-2026-11-14.md` (tasks 14.1 to 14.12), not yet in `PLAN.md`**. So the Android side was built against the fake laptop and stays hidden, as rule 2 says |
| 22 Nov 2026 | 2–4 (shared), 2 (phone) | Shared messages for Phases 2–4 in `:riff-sync` (`e0385058`); the phone's data sync and **Sync now**, see below | Desktop `PLAN.md` Phase 14.1–14.4 added (`ae8a682c`), not started; 14.5–14.12 not added. The desktop side is handled in another chat |

**Phase 1 (22 Nov).** New module `:riff-sync` (plain Kotlin and the JDK, no library; the root `kotlin("jvm")` comes from the Kotlin plugin the Android build already loads, as `:desktop-data` does on the desktop branch). **Changed from the plan's sketch:**
- **Pairing:** SPAKE2 over RFC 3526's 3072-bit group (checked against the RFC's formula), with `BigInteger`, so the code never travels and each try tests one guess. The code is 8 digits (the plan said 6–8), open 5 minutes, 3 tries, then a new code. Confirmation MACs both ways. About 0.15 s per pairing on the laptop's JVM.
- **Connecting again:** both sides prove the pairing key with HMACs over fresh nonces, then AES-256-GCM per direction, each frame numbered and refused unless it is the next one.
- **Messages:** a small binary format (`SyncMessage`), not JSON, since the module has no library; later phases can carry JSON inside it.
- **Versions:** each side sends its oldest and newest, and a mismatch gets a plain `version` error.
- **Addresses:** a found device must be on a private, link-local or Tailscale (100.64/10) address; a typed one is the user's choice.
- **Laptop side:** `LaptopSync` is the laptop's side, written once. The phone's tests run it as the fake laptop behind a small WebSocket server, and the desktop app runs it behind Ktor (D21).

**Phone side:** `WifiSync.kt` and `WifiSyncScreen.kt`.
- **Storage:** an install id, and the paired laptops in prefs with keys sealed by their own Keystore key (`KeystoreTokenSeal("riff_sync_keys")`, the scrobbling seal generalised).
- **Finding:** NsdManager, resolving one service at a time.
- **Link:** OkHttp's WebSocket, binary frames only.
- **Screen:** On this Wi-Fi; Connect by address; the pairing dialog (the code is a number-password field); Paired laptops with last connected and synced, Test connection (seen, reached, key checked, median round trip of three, when each step last worked) and Forget device. The plain hotspot message appears when nothing answers and after 10 s with nothing found.
- **Switch:** `wifiSyncShown` = debug builds only, reached from Diagnostics, like the Glass Gallery.
- **Not done in Phase 1:** the battery rule (looking only while the screen is open is all Phase 1 does, so it already holds), the laptop side and its firewall prompt (desktop tasks 14.1–14.4), and any cross-device check.

**Local network access (checked 22 Nov, Android 17 docs).** Riff targets API 36, so local network access still comes with INTERNET and nothing is asked. Targeting 37 makes `ACCESS_LOCAL_NETWORK` (NEARBY_DEVICES group) a runtime permission for raw sockets and NsdManager. Finding can instead go through NsdManager's system picker (`DiscoveryRequest.FLAG_SHOW_PICKER`, then `FLAG_USER_APPROVED_ONLY` to find approved laptops again without asking), which needs no permission. Connect by address and any announcing would need the permission. Plan the permission screen with the move to target 37.


**Phases 2–4, shared (22 Nov, `e0385058`).** `SyncRecords.kt`: a record is (kind, account, id, change time, device, deleted, body); the body is opaque to the module. Newest change wins; on a tie the higher device id wins and a deletion beats an equal change (`mergeRecord`). `SyncSession` is the same on both sides: each sends its changes since the other's acknowledgement, one batch of 400 in flight, and acknowledges after merging. A deletion marker is pruned once every paired device has acknowledged past it. Also carried: the one-time settings copy (item 20; the names EQ, crossfade, Automix and background), handoff with the take-over answer (Phase 3), remote commands including sleep timer and call pause, now playing, and "playing" so the latest to press play wins (Phase 4). `backupsToKeep` gives item 19's dates (daily for 7 days, then the newest of each ISO week to 30 days). Unknown messages are skipped, so a newer peer does not break an older one. 18 tests over the real handshake.

**Phase 2, phone (22 Nov).** **Changed from the plan:** Riff's stores have no ids or change times, so the phone keeps a change log (`WifiSyncLog`, SQLite `wifi_sync.db`) of what it last synced and compares the stores with it before each sync (a snapshot diff), instead of hooking every store. A new or different record is a change of this phone now; a missing one is a deletion; plays are never deleted by sync. A record taken from the laptop is written into the store and logged in the phone's own encoding, so it is not sent back. A record's body is its line in the export file, so the laptop parses it as it parses the phone's backup; a Riff playlist travels as one record with its songs. Accounts are matched across devices by the export file's opaque digest (`device` and `guest` for the rest); a record of an account the phone does not hold is kept and passed on, never treated as deleted. Hidden items, speed-dial pins and the history setting are the device's own (`device`). Device-only plays (`local:` songs) are not sent: a file path means nothing on the laptop. **Sync now** on each paired laptop connects, syncs both ways, closes once both sides have been quiet for 1.5 s, and sets "Synced". **Not done yet:** items 15 (sync on connect and after each change: needs the connection manager), 17 (what changed and errors beyond the notice), 18 (Sync off), 19 (the laptop's backups, desktop side), 20 (the settings copy UI). Tests: `WifiSyncStoresTest` (3) and a Sync now case in `WifiSyncTest` over a real WebSocket.

**Phases 3–4, phone (22 Nov).** **Changed from the plan (owner, 22 Nov):** item 23 said only the song id and position travel; a handoff now carries each song's title, artist, artwork address and length too (`SyncSong` in `:riff-sync`), so the receiving device shows the queue at once instead of looking up every song. Streams are still fetched by each device. `WifiSyncLink` keeps one session with the most recently connected paired laptop while Riff is in front or playing (item 29), tries again each minute, and pushes changes each minute while linked (item 15, by the minute rather than on each change). `PhoneSyncHandler` plays a handoff from its song, position, shuffle and repeat (`playHandoff`, start position and repeat through the queue request), pauses once the laptop takes over (22), and maps the remote commands (25, 27), Play on / Add to the queue on (30), the shared sleep timer (32, echo guarded within 90 s) and the latest-to-play rule (28). Item 31 uses Android's audio mode listener (ringing, in call, in communication), not audio focus, which Riff's service owns. Menus: **Continue on <laptop>** in the player's options, **Play on / Add to the queue on <laptop>** in song menus (card peek, catalog, Encore, collections) and in album and playlist menus (card peek via `SendBrowseCollectionToLaptopActions`, `ImmersiveCollection` header menu, and `PhonePlaylistsScreen` row menu), all gated behind `wifiSyncShown`. Phase 2 & 3 UI completed on the phone: item 17 (last change counts/summary and persisted last error per laptop in `WifiSyncStore`/`WifiSyncScreen`), item 18 (master **Sync over Wi-Fi** off switch and per-laptop **Sync with this laptop** off switch, respected by `WifiSyncLinkHost`, `WifiSyncLink` and **Sync now**), item 20 (one-time **Copy settings** dialog selecting Background, Equalizer, Crossfade and Automix, sent over the live link or a short-lived connection; incoming copy applies Background as before), and item 24 (`WifiHandoffPromptState` + `ConnectivityManager.NetworkCallback` in `WifiSyncLinkHost` showing a **Continue on <laptop>?** dialog once per Wi-Fi arrival when joining Wi-Fi while playing a transferable track). **Not done yet:** every real cross-device check (waits for the desktop app's Wi-Fi sync tasks). Tests: `WifiSyncTest`, `WifiSyncStoresTest`, `WifiSyncPlaybackTest`, `WifiSyncEndToEndTest` (real OkHttp WebSocket against stand-in `LaptopSync` covering handoff both ways, remote control both ways, items 17/18/20/24/30), and `WifiSyncDeviceTest` (extended for handoff & remote control).

**Phone night loopback verification (23 Nov, commit `9112bd77`).** Ran `WifiSyncDeviceTest` (`pairTestSyncAndForget` + `handoffAndRemoteControlOverLoopback`) on both Riff debug and Riff+ debug (`I2217`, Android 16). Caught and fixed two real issues: (1) `SyncSession.run()` pushes pending `"changes"` immediately after handshake, causing `PhoneSync.ping()` (used by **Test connection**) to throw `SyncFailure.Protocol` and report `authentic=false`; updated `PhoneSync.ping()` in `:riff-sync` (`SyncLink.kt`) to skip non-error session traffic until `"pong"` arrives, with a new `SyncProtocolTest` regression; (2) `StandInLaptop` bound `InetAddress.getLoopbackAddress()` (`::1` on Android 16) while connecting to `127.0.0.1` — bound `127.0.0.1` explicitly. Both tests passed on both editions: pairing 158–179 ms, Keystore-sealed key verified, Test connection `reached=true authentic=true roundTripMs=42`, bidirectional sync, bidirectional handoff & remote control, album/playlist `PlayOn`/`AddToQueue`, one-time settings copy, `NowPlaying`, latest-to-play, and clean teardown (`searches as before: true`). **API 31/33/36 matrix (23 Nov, commit `c7c80fc1`):** caught and fixed `NoSuchFieldError: BigInteger.TWO` on Android 12 (API 31) in `SyncCrypto.kt` (replaced with `BigInteger.valueOf(2)`), after which `WifiSyncDeviceTest` passed `2/2` on API 31 (both Riff and Plus), API 33, and physical API 36. Real cross-device Wi-Fi/NSD/firewall checks still wait for desktop Tasks 14.1–14.4.

**Desktop side brought level (23 Nov).** On the owner's word, `desktop/foundation` merged `codex/desktop` (`200d1108`), so the desktop builds the same `:riff-sync` as the phone, touch remote messages included (`fa7ddfee`); later protocol changes reach it by merging again (desktop `PLAN.md` D30). The desktop's `PLAN.md` now has every laptop task written: 14.1–14.4 (Phase 1), 14.5–14.8 (Phase 2: change log, sync and merge, dated backups, copy settings), 14.9 (Phase 3: handoff), 14.10–14.11 (Phase 4: remote control, lyrics screen) and 14.12 (touch remote, built inactive, D39). None is implemented yet. The one-task-at-a-time rule for desktop tasks is lifted (owner, 23 Nov, D29). **Left for 0.40.0 here:** the cross-device checks on the owner's phone and laptop, once the desktop's 14.1–14.4 exist, then each later phase's.

**Player device controls: option A chosen (owner, 24 Nov).** The player's bottom-middle device button opens one glass sheet, the "device bridge", with three rows: (1) a sliding device switcher (Phone | Laptop, each side showing its song while playing) that picks which device the player controls (remote control, items 25 to 30); (2) a "Slide to move to Laptop" / "Slide to pull to Phone" slider that hands off the queue and position only when dragged all the way across (handoff, items 21 and 22); (3) a "Project lyrics" button (item 33) above the usual Headphones, Speaker and Cast list. With nothing paired, the sheet is the output list as today. Options B (an inline sliding pill in the player) and C (one throw slider between two device cards) were not picked. Not built yet; the mockups were shown in chat.
