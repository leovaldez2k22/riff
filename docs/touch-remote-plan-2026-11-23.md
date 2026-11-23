# Touch remote: plan (Wi-Fi sync item 34)

23 November 2026. Item 34 of [the Wi-Fi sync plan](wifi-sync-and-remote-plan-2026-11-14.md), marked tentative there: the phone shows the laptop's queue on a larger remote screen, edits it, and adds songs to it.

## Owner's decision (23 November 2026)

- **Build it into 0.40.0, inactive.**
  - The shared messages ship in protocol 1.
  - The desktop's side is built behind a switch that is off.
  - The phone's screen is left for later.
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

Nothing on the phone or the laptop overrides them yet.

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

## Phone side (later, only if the owner turns the feature on)

Each step stays hidden behind `wifiSyncShown`, and adds no library, so Riff's size does not move beyond the screen's code.

1. **Watch.**
   - `WifiSyncLink` watches the laptop's queue while the remote screen is open, and stops when it closes.
   - It keeps the latest snapshot and the edits still waiting for an answer.
2. **The remote screen** (`WifiSyncRemoteScreen.kt`, new). It opens from the laptop's now-playing card.
   - Now playing at the top, with transport and seek: the existing remote commands.
   - The laptop's queue below, built from `InlineQueue`'s row parts. Drag to reorder (`QueueDragPolicy`), swipe to remove, tap to jump, and Play next in each row's menu.
   - An edit shows at once, and is undone with a notice if the answer is `gone` or `refused`.
3. **Search.** The phone searches YouTube Music itself and sends results with the existing *Add to the queue on laptop* (`RemoteCommand.AddToQueue`). No laptop search goes over the network.
4. **The off state.**
   - If the laptop answers `queue_unavailable`, the screen shows now playing and transport only, with one line saying the queue is not shared.
   - The entry point stays hidden until the laptop has accepted a watch once.
5. **Tests.**
   - A JVM test against the stand-in laptop with the feature on: watch, a long queue, each edit, and `gone` after a removal on the laptop.
   - A Robolectric test of the screen, in the off and on states.
   - A device check over loopback, beside `WifiSyncDeviceTest`.
6. **Cross-device checks** on the owner's phone and laptop:
   - edits both ways at once;
   - a 2,000-song queue;
   - the delay of each edit;
   - the off state shows no queue.

## Left to the owner

- Whether to turn it on, and in which version.
- When on: whether the laptop can also watch and edit the phone's queue (the messages work both ways; the plan above covers the phone watching the laptop only).
