# Touch remote: plan (Wi-Fi sync item 34)

23 November 2026. Item 34 of [the Wi-Fi sync plan](wifi-sync-and-remote-plan-2026-11-14.md), marked tentative there: the phone shows the laptop's queue on a larger remote screen, edits it, and adds songs to it.

**26 November 2026 (owner):** the 0.40.0 phone release is held until Riff for Windows is fully built. Wi-Fi sync is now shown in every build (`wifiSyncShown` = true) and the reverse touch remote is on (`reverseTouchRemoteEnabled` = true); the rebuilt APKs carry both. Cross-device checks still wait for the desktop.

## Owner's decision (23 November 2026)

- **Build it into 0.40.0, inactive.**
  - The shared messages ship in protocol 1.
  - The desktop's side is built behind a switch that is off.
  - The phone's side (`WifiSyncLink` watch/edit state + `WifiSyncRemoteScreen.kt`, steps 1–5) was built on 23 November on the owner's word, staying hidden behind `wifiSyncShown` and `acceptedOnce` until the desktop accepts a watch.
  - The owner may or may not turn it on in a later version.
- **Why the messages ship now.** A 0.40.0 device ends the connection on a remote command it does not know (`RemoteCommand.from`). If the touch remote arrived later as new commands, every 0.40.0 peer would drop the link whenever it was used. With the messages in 0.40.0, turning the feature on later needs no protocol change.

## Done: the shared messages (`:riff-sync`, 23 November)

`SyncQueue.kt`, with the session's handling in `SyncSession.kt`.

| Message | From | What |
|---|---|---|
| `queue_watch` (`on`) | watcher | Start or stop watching the other device's queue |
| `queue` | owner | The whole queue: `revision`, the current entry, entries in parts of 1,000 (at most 10 parts), reassembled by `QueueAssembler` |
| `queue_unavailable` | owner | The watch is refused: the touch remote is off there |
| `queue_edit` | watcher | `move` (after an entry, or to the top), `remove`, `jump`, `play_next`. Each names an **entry id**, never a position, and carries a request id and the revision the watcher saw |
| `queue_edit_result` | owner | `ok`, `gone` (the entry was removed or played meanwhile; nothing changed), `off`, or `refused` (for example a live stream, or mid-blend), with the revision afterwards |

`SyncPeerHandler`'s defaults are the off state:
- `onQueueWatch` answers false, so the session sends `queue_unavailable`.
- `onQueueEdit` answers `off`.

On the phone, `PhoneQueueServer.kt` (Phase 7 of [the phone plan](phone-plan-after-0.40.0-2026-11-24.md)) is wired into `PhoneSyncHandler`/`WifiSyncLink` behind the default-off `reverseTouchRemoteEnabled` switch (included in 0.40.0, hidden behind `wifiSyncShown` along with Wi-Fi sync until Riff for Windows ships and cross-device checks pass).

Tests (`SyncSessionTest`, 21 of 21 in `:riff-sync`):
- the off state refuses both a watch and an edit, and remote control still works;
- with it on, a 2,500-song queue arrives whole in three parts, edits name entries, and a gone entry changes nothing;
- parts reassemble in any order, an older revision is dropped, and malformed edits are refused.

## Desktop side (desktop `PLAN.md` Task 14.12, written 23 November; decision D39)

- **The switch.** A setting, off by default and not shown in 0.40.0's Settings. While it is off, the desktop keeps `SyncPeerHandler`'s defaults.
- **When it is on:**
  - Accept a watch, and send `sendQueue` at once and after every queue change (debounced, about 250 ms).
  - Entry ids are the desktop queue's own occurrence ids.
  - Apply edits through the host's queue patches, so the mixer stays the queue's only owner (the plan's Risk 1, Tasks 2.5 to 2.8). Answer `gone` for an entry that is not there, and `refused` during a blend's last seconds or on a live stream.
- **Depends on** 14.10 (remote control).
- **Tests:**
  - against the phone's stand-in, with the switch both off and on;
  - one test for a queue edited on the laptop and the phone at the same moment.

## Phone side (implemented 23 November 2026 on owner's word; hidden behind `wifiSyncShown` and `acceptedOnce`)

Each step stays hidden behind `wifiSyncShown`, adds no library, and keeps its entry point hidden until the laptop accepts a queue watch once.

1. **Watch (Done, 23 Nov).**
   - `WifiSyncLink` probes touch-remote support once on connect (immediately unsubscribing if the remote screen is closed), watches the laptop's queue while `WifiSyncRemoteScreen` is open, and stops when it closes (`watchQueue(true/false)`).
   - `RemoteQueueState` keeps the latest `QueueSnapshot`, optimistic pending edits (`PendingRemoteEdit`) held across `OK` until the matching revision snapshot arrives, `unavailable`, and `acceptedOnce`.
2. **The remote screen (Done, 23 Nov — `WifiSyncRemoteScreen.kt`, route `SettingsSection.WifiSyncRemote`).** Opens from `LaptopNowPlayingCard` on `WifiSyncScreen`.
   - Now playing at the top, with live interpolated seek (`ThinSlider`) and transport (`Previous`, `Play`/`Pause`, `Next`) using existing `RemoteCommand`s.
   - The laptop's queue below, built from `InlineQueue`'s row parts: drag to reorder (`QueueDragPolicy`), swipe to remove, tap to jump, and *Play next* / *Remove from queue* in each row's `SongActionMenu` (plus TalkBack custom actions).
   - Optimistic edits render at once and roll back with a notice on `gone`, `refused`, or `off`.
3. **Search (Done, 23 Nov).** Inline search in `WifiSyncRemoteScreen` queries YouTube Music locally on the phone (`YouTubeMusicProvider.search`) and sends picks with `RemoteCommand.AddToQueue`; no laptop search travels over the network.
4. **The off state (Done, 23 Nov).**
   - If the laptop answers `queue_unavailable`, the screen shows now playing and transport only, with one line saying the queue is not shared (`wifi_sync_remote_queue_unavailable`).
   - The *Open remote* entry point on `LaptopNowPlayingCard` stays hidden until the laptop has accepted a watch once (`remoteQueue.acceptedOnce`).
5. **Tests (Done, 23 Nov).**
   - JVM against stand-in `LaptopSync`: `WifiSyncRemoteTest` (3/3 PASS on Riff & Plus — optimistic state, off-state probe, watch on/off, 2,100-entry 3-part queue, `PlayNext`/`Move`/`Jump`/`Remove`, `gone` and `refused` rollback).
   - Robolectric UI: `WifiSyncRemoteScreenUiTest` (3/3 PASS on Riff & Plus — off state, `LaptopNowPlayingCard` entry-point gating, on state queue jump/menu/local search add).
   - Device check over loopback: `WifiSyncDeviceTest.touchRemoteOverLoopback` beside `WifiSyncDeviceTest` (all 3/3 tests PASS on API 33 `riff-glass-33`, 28.4 s: off state + 1,500-entry multi-part queue + all edits + `gone` rollback + watch close).
6. **Cross-device checks** on the owner's phone and laptop (waits for desktop Task 14.12):
   - edits both ways at once;
   - a 2,000-song queue;
   - the delay of each edit;
   - the off state shows no queue.

## Left to the owner

- Whether to turn it on, and in which version once Riff for Windows ships and cross-device checks pass (phone-side watch/edit of the laptop's queue and reverse watch/edit of the phone's queue via `PhoneQueueServer` are both built into 0.40.0, off and hidden).
