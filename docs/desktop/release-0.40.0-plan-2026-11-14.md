# Desktop 0.40.0: bringing the phone's new features over, and one release for both apps

14 November 2026. Status: decisions O1 to O7 answered by the owner the same day (Part 4).

**Update, 23 November 2026.** Its tasks are now in `PLAN.md`: the glass and the playback and screen items as recovery tasks R3.15 to R3.26 (15 November), the rest as Phase 13 (Tasks 13.1 to 13.16) and Phase 14 (Tasks 14.1 to 14.12). The one-task-at-a-time rule is lifted (owner, 23 November, D29); owner checks, questions, pushes, new libraries or hosts and the native gate still go to the owner. On the phone, everything this plan waited on is finished: the Automix overhaul is closed for 0.40.0 (4.3 deferred, 4.4 accepted), cache reduction is committed with its phone checks done, Wi-Fi sync's phone Phases 1 to 4 are committed (hidden), and the misc list closed at M1 to M3. `desktop/foundation` took `:riff-sync` and the phone's 0.40.0 `app/` by merging `codex/desktop` (`200d1108`, D30). The tables below are kept as written on 14 November, with notes where they changed.

## Why this plan exists

The desktop plan (`PLAN.md`) brings the desktop up to **Android 0.30.0**: Phase 12 ported its features, and owner decision D12 put them in the first desktop release. Since 0.30.0 was published on 9 November, the phone has gained 80 commits on `kyant-phase6`. The owner also decided (14 November) that **0.40.0 ships the phone and the desktop together**, with Wi-Fi sync between them. So the desktop's first release is 0.40.0, not "0.30.0 on Windows", and it needs the phone's newer work too.

This plan covers:

1. what changed on the phone after 0.30.0, and what each change means for the desktop (port, adapt, not applicable);
2. the work still planned for the phone in 0.40.0 (Automix Phase 3 onwards, cache reduction, Wi-Fi sync, the owner's further updates), and its desktop side;
3. the order of the two apps' work, and what one 0.40.0 release for both looks like;
4. the decisions the owner needs to make first.

Facts are from the phone branch `kyant-phase6` at ce916b2 and the desktop branch `desktop/foundation` at 8921ee8, both on 14 November.

## Where the desktop stands today

| Phase | State |
|---|---|
| 1 Safety net, 3 State, 9 Account | Done |
| 2 Playback, 5 Design shell | One task each still open |
| 4 OS truth | 7 of 14 open: media keys, `riff_windows.dll` publishing, routing media buttons into the host, the `WM_APPCOMMAND` fallback, tray, close to tray, power requests |
| 6 Screens, 7 Audio, 8 Lyrics | Built, but not ticked: they wait for the owner's screen session (R1.12) and listening session (R1.13) |
| 10 Shared core | Drift report done. `:riff-core` comes after the first release (D10) |
| 11 Release | Not started |
| 12 Android 0.30.0 | 19 done. Open: 12.3 hosts, 12.19 accent colours, 12.24 phase exit |

The desktop's version is still `0.1.0` (`desktop/build.gradle.kts` line 59).

## Part 1: phone changes since 0.30.0, mapped to the desktop

Effort sizes: **S** is one coding turn, **M** is two or three turns, **L** is more. "After the phone" means the desktop port starts once the phone's version is signed off, as Phase 12 did. The desktop then ports one settled design, not a moving one.

### 1.1 The glass (Kyant migration, Batch F)

On the phone, every glass surface now uses Kyant's Backdrop library: liquid switches and sliders, the bottom tabs' pill, refraction with a colour fringe, highlight and shadow. The desktop draws its own glass with Skia (`DesktopGlass.kt`). **The owner wants the Kyant look on the desktop in 0.40.0 (O2, 14 November).**

**Research, 14 November.** The owner named six projects to look at; Kyant's own repository was read too.

**What the research found**

Kyant's library is not Android-only. Backdrop 2.0.1, the version the phone uses, also publishes `io.github.kyant0:backdrop-desktop:2.0.1` on Maven Central (26 August 2026). It is Apache-2.0, and its jar is 139 KB. Its shaders are SkSL strings, run through Skiko's `RuntimeEffect` and `RuntimeShaderBuilder` on desktop, so the desktop runs the same shaders as the phone.

The desktop build needs:

| Dependency | It needs | The desktop has |
|---|---|---|
| Compose Multiplatform `foundation`, `ui`, `ui-graphics` | 1.12.0 | 1.12.2 |
| Kotlin stdlib | 2.4.10 | 2.4.10 |
| `io.github.kyant0:shapes` | 1.2.1, 47 KB | — |

The desktop's versions satisfy all of these.

**The approach**

Use the same library on the desktop, and hand-port the phone's glass wrappers onto it, as D10 requires.

**What the other projects are useful for**

| Project | Platform | Licence | Use |
|---|---|---|---|
| shayann07/liquidglass | Compose Multiplatform, Skia on desktop | Apache-2.0 | Tuning reference: iOS-measured rim and refraction numbers, and adaptive render scale when frames are missed |
| KaranocaVe/LiquidGlassAvaloniaUI | SkiaSharp, SkSL | MIT | Pass order reference: vibrancy → blur → lens → edge highlight |
| rdev/liquid-glass-react | Web, SVG displacement | MIT | Rounded-box distance-field lens formula. Its CPU and SVG pipeline is not wanted |
| creativoma/liquid-glass | Web, SVG turbulence | MIT | Noise displacement, not a lens. Not useful here |
| pratikone/liquid-glass-WinUI | Win2D effect chain | None found | Read the idea only; copy nothing |
| @specy/liquid-glass-react | — | — | Its npm page refused the fetch, so it was not read |

None of these is needed if Kyant's desktop build works. They are fallbacks if it does not.

**Not yet proven**

- Whether Backdrop's desktop build renders correctly on Skiko's Windows backend (DirectX, with a software fallback), and how fast.
- Whether it works with the desktop's offscreen gallery renderer.

Glass work can be checked without the owner's screen session. The offscreen gallery (Task 5.1) renders PNG images without opening a window, and a frame-time probe can measure cost. The owner's screen session then looks at it once.

**Needs approval.** Backdrop and Shapes are new desktop dependencies. Rule 3 needs the owner's yes, then `NOTICE.md` and `docs/desktop/sbom.md` entries, with the artifacts pinned and verified as the phone's are.

| Phone change | Desktop | Effort |
|---|---|---|
| Kyant glass on every surface | **Port (O2).** Three steps. First a spike: Backdrop on one surface (the mini-player) in the offscreen gallery, with frame time measured. Then the shell scene and its layers, every switch, slider, tab pill, menu, dialog and sheet, in the phone's Phase 6 to 8 order. Last, the phone's tuning (fringe always on, bend and frost from the user's settings) and the solid and reduced-motion fallbacks. If the spike fails on Windows, write the effect in SkSL from the Apache/MIT references above instead | L |
| Heat and battery saver no longer turn the glass down; both Look & feel notices removed | Port: check whether the desktop's power policy lowers glass, and remove that if it does | S |
| Glass defaults (150 % intensity, 10 % frost) | Already part of 0.30.0 | — |

### 1.2 Automix overhaul (Phases 0 to 2 done on the phone, 3 approved)

The desktop already has its own Automix (`$D/automix`: beat model, analysis store, planner, renderer, keys, DJ order). D13 gives the desktop every Riff+ feature, so every part of the overhaul applies, including the Riff+-only parts.

| Phone work | Desktop | Effort |
|---|---|---|
| 0.1 timing line per blend (handover delta, seek-to-sound, source) | Port into the desktop's diagnostics. The worker has its own clock, so measure the same things there | S |
| 0.2 offline blend renderer and metrics, 0.3 beat model scored on the 50-song set | Reuse: these are test tools that already run on the PC. Point them at the desktop's planner too, so both apps get the same score on the same songs | S |
| 1.1, 1.3, 1.4, 1.8, 1.9: fitted tempo, speed-aware clock, plan made once, onsets only for Automix | Port into `BeatTracker.kt`, `SmartTransition.kt` and the mixer's clock | M |
| 1.2 loudness trim from K-weighted loudness, aimed at each song's own level | Port. The trim goes through the desktop's normalisation instead of the phone's booster | M |
| 1.5 a plan that arrives late is still used; a failed read is tried again | Port | S |
| 1.10, 1.11 blend length from the tempo; downbeats meet at the swap | Port | S |
| 2.1 the next song's start read from what is already cached | Port. The desktop has a cache with a size budget (`DesktopAudioCache.kt`) | M |
| 2.2 confidence gates; bass-phase check on downbeats | Port the numbers and the check | S |
| 2.3 transition selector, echo-outs kept | Port. `FloatEcho.kt` already exists | S |
| 2.4 endings read from the loudness envelope set the blend's length | Port | S |
| 2.5 keys in the planner, key-clash cap | Port. `SongKey.kt` already exists | S |
| 2.6 where a song is sung, from Sing's stems and the next song's lyrics | Port. The desktop has Sing (12.21) and lyrics | M |
| 2.7 downloads analysed while the device is idle | **Adapt.** Windows has no job scheduler like Android's. Run it when the app is idle and on mains power, at low priority, behind the same switch | M |
| 2.8 whole-song structure (gate 0.45, structure version 2) | Port `SongStructureReader` with the same constants, file format and version | M |
| Diagnostics keys allowed through (`blend_ms`, `trim_low_db` and the rest) | Port the same names, so the two apps' logs read the same | S |
| Phase 3 (3.1 to 3.4; 3.3 built but off), Phase 4 (4.2 shape C, 4.4 stems; 4.3 deferred past 0.40.0) | Port after the phone, row by row: `PLAN.md` Tasks 13.4 and 13.5 (23 November) | M each |

**How the desktop is checked.** The PC can run the same evaluation sets as the phone: the 50-song set, the 33 whole songs the owner marked for 2.8, and Phase 1's loudness set. The desktop port of each phase passes when it scores within the phone's tolerance on the same songs. That replaces most of Task 7.7's "compare with Android". The owner's listening check (R1.13) then covers the blends by ear once, after the port, and not once per phase.

This is the one area where the desktop and the phone can drift most, because both sides are tuned on real songs. Once the overhaul is done, it is the strongest case for Phase 10's shared core.

### 1.3 Owner-visible playback and screen changes (13 November and Batches A to E)

| Phone change | Desktop | Effort |
|---|---|---|
| Queue header always shows the time left, "About" when a length is missing, "· autoplay on" | Port into the queue pane (`QueueInspectorProjection.kt`) | S |
| Refresh button that replaces only what autoplay added (reads up to three pages) | Port | S |
| Add to queue on a song already queued moves it to play next | Port | S |
| Seek bar: buffered layer in YouTube's style; lyric line under the bar while the thumb is dragged | Port. Hover adds nothing new: the drag rule stays the same | S |
| No "NOW PLAYING" heading in the player | Port, if the desktop shows one | S |
| Pull down at the top of Home to refresh | **Adapt:** a refresh button on Home, plus F5 and Ctrl+R. Pulling with a mouse is not a desktop gesture | S |
| Offline Home: "Go to Downloads" in the can't-load row | Port, using the desktop's real network state | S |
| Mini-player status and recovery in place (E7, 5.6.1) | Port | S |
| Speed-dial labels back to one line | Check the desktop's speed dial | S |
| D6: start the tapped song, then add the rest of the pages | Port | S |
| D12: 4 s of the next song preloaded when crossfade is off | Check. The desktop's two decks may already cover gapless starts; measure before changing anything | S |
| A5 lyric offset fix, A6 collection completeness, B1 linear batch Play next | Check each against the desktop's own code; port the fix where the same bug is there | S each |
| 5.8.4 the update must carry its digest | Already covered: Task 11.4's verifier requires the hash | — |
| D8 memory: ONNX Runtime held about 750 MB of native memory on the phone | Measure the desktop's worker with the beat model and the whole-song read before release | S |

### 1.4 Phone-only changes (recorded as not applicable)

These go in the parity register as not applicable, with the reason:

- the car (A4) and Cast (A8, D5), which D9 excludes;
- haptics, status-bar tone and APK size;
- the hosted CI runners' artifact checks;
- C9's volume and route callbacks, which the desktop's own endpoint work covers;
- the Batch C/D/E internals that only change Android's main thread, services or Compose phases (C1 to C8, D1 to D4, D7, D9 to D11, E1 to E13 except E7);
- dead API branches (5.8.1).

The desktop has its own versions of these problems, so its soak (11.8) and profiling cover them. Task 10.1's drift report will flag every Android file these commits touched that has a desktop counterpart. Each flagged file is closed as ported, adapted or not applicable.

## Part 2: work still planned for the phone in 0.40.0

### 2.1 Cache reduction (owner's picks of 13 November)

The desktop's cache is different: it already has a size budget, it uses Windows' network cost, and it pins downloads. Map each pick:

| Pick | Desktop |
|---|---|
| 1 age expiry (30 days) | Port |
| 4 skipped songs | Port |
| 5 cached copy removed once downloaded | Port |
| 6 sign-out and unused quality | Port |
| 7 never-play removes the cache | Port |
| 8 often-played songs evicted last | Port, inside the existing budget |
| 9 whole song only on unmetered networks | Mostly there: Task 7.10 already uses the network cost. Check that it matches |
| 12 artwork limit (100 MB) | Port to the desktop's artwork cache |
| 14 storage screen, 15 manual clear | Port to Settings |

Effort: M overall, after the phone's stages are done.

### 2.2 Wi-Fi sync and remote control

This is the only feature the desktop cannot port after the phone, because both sides must work at the same time to test it. The phone plan (`docs/wifi-sync-and-remote-plan-2026-11-14.md` on the phone branch) says what the desktop must have for each of its phases. Proposed new desktop phase:

**Phase 14 (proposed): Wi-Fi sync, desktop side.** Each task runs in step with the same phase on the phone.

| Task | What | Needs | Effort |
|---|---|---|---|
| 14.1 Listener | A local WebSocket server bound to private addresses only, plus the Windows Firewall explanation before the prompt | O5 (new dependency) | M |
| 14.2 Announce | Announce `_riff._tcp` on the local network, plus Connect by address | O5 | S |
| 14.3 Pairing | Show the code; key exchange; keys kept with DPAPI (already used for the account session) | O1 | M |
| 14.4 Paired devices | List, last sync, Forget, connection test in Diagnostics | 14.3 | S |
| 14.5 Change log | Ids, change times and delete markers on history, Riff playlists, saved lists and never-play in the desktop's SQLite (a schema bump), per account | O1 | M |
| 14.6 Sync and merge | First sync merges; newest change wins; Sync now; sync off | 14.5 | M |
| 14.7 Dated backups of the phone's data | Daily for a week, weekly for a month; restore to a new phone. The desktop already reads and writes the phone's backup format (`DesktopBackupImport.kt`) | 14.6 | M |
| 14.8 Copy settings once | EQ, crossfade, Automix in both directions | 14.3 | S |
| 14.9 Handoff | Continue on laptop and on phone; the other device pauses | 14.3, Phase 2's queue | M |
| 14.10 Remote control | Play, pause, seek, next, now playing, Play on and Add to queue on the other device, shared sleep timer, pause when the phone rings | 14.9 and Task 4.5 (media buttons routed into the host) | M |
| 14.11 Lyrics screen | Full-screen synced lyrics while the phone plays | Phase 8 | S |
| 14.12 Touch remote (built inactive, owner 23 November) | The phone sees and edits the laptop's queue; the desktop's side ships behind a switch that is off (`docs/touch-remote-plan-2026-11-23.md`) | 14.10 | M |

**One protocol, written once.** The phone plan asks for the protocol, merge rules and backup format to be plain Kotlin that both apps use. D10 says nothing is shared before the first release, and 0.40.0 *is* the desktop's first release. So this needs decision O1.

**Protocol version.** Sync has its own protocol number, separate from the app versions. It starts at 1 and is sent when a connection opens. Devices sync when the major number matches. Otherwise the older one says plainly that it needs updating. After 0.40.0, the phone and the desktop can then ship updates on their own schedules.

### 2.3 The owner's further updates

**Named and closed (23 November 2026):** M1 to M3 of `docs/misc-fixes-0.40.0-2026-11-20.md` are the whole list.

| Phone item | Desktop |
|---|---|
| M1 explanatory texts out | Port the rule to the desktop's screens: `PLAN.md` Task 13.7 |
| M2 background choice | Came from the desktop; nothing to port. The keys match, so Copy settings (14.8) means the same on both |
| M3 bug survey | Check each item against the desktop's code: Task 13.8 |

## Part 3: order of work, and one release

### 3.1 Two streams

The phone's order is the owner's (14 November): Automix Phase 3 (and 4 if approved) → cache reduction → Wi-Fi sync → further updates → the full PR lane → the release. The desktop runs alongside it. The desktop never blocks the phone's work, except at the Wi-Fi sync phases and the joint gate.

| Step | Phone | Desktop alongside |
|---|---|---|
| A | Automix Phase 3 (approved) | Owner's screen session (R1.12) for Phases 6 and 8 as they stand. That ticks most of 6 and 8, and finds desktop defects early. Then Phase 4's open OS tasks, and 12.3, 12.19, 12.24 |
| B | Automix Phase 4, if the owner approves it | Phase 13 (below): the glass spike and then the Kyant port (O2), and the Part 1.3 screen and playback items |
| C | Cache reduction | Phase 13: the whole Automix port (O7: after the phone's overhaul is finished), scored on the PC's song sets; the rest of the glass port |
| D | Wi-Fi sync Phases 1 to 4 | Phase 14, each task in step with the phone's phase; cross-device checks phase by phase on the owner's phone and laptop |
| E | Further updates | Their desktop rows; cache reduction port |
| F | Full PR lane, both editions, phone checks | Phase 11 release tasks, then one listening session (R1.13) after the last audio change, then the 8-hour soak (11.8) |
| G | Joint gate (3.3), then the owner publishes both | |

**Proposed: Phase 13, Android 0.40.0 features.** One task per row group in Part 1 and in 2.1: glass, Automix port by phase, playback and screen items, cache reduction, the parity rows, and an exit task like 12.24. Its tasks would be written into `PLAN.md` once the owner agrees to this plan. **15 November 2026:** the glass (1.1) and the playback and screen items (1.3) are now recovery tasks R3.15 to R3.26 in [the recovery audit's Phase 3](recovery-audit-2026-11-11.md#phase-3-design-system-desktop-ergonomics-and-the-phones-0400-changes), with briefs in [phase3-briefs/](phase3-briefs/README.md). The Automix port and cache reduction remain for Phase 13.

**Why the screen session comes early.** Phases 6 to 8 have been waiting since 9 November. One session now ticks most of them and finds desktop UI defects while there is still time. A short second session at the end covers only what changed after it (Phase 13's screen items and the Wi-Fi screens).

**Why the soak comes last.** Task 11.8 must run after the last audio change, and Automix and cache reduction both change audio.

### 3.2 Version numbers

- Phone: 0.40.0, version code 37 (already planned).
- Desktop: `riffDesktopVersion` goes from 0.1.0 to **0.40.0** at Task 11.1. An MSI version needs major below 256 and minor below 256, so 0.40.0 is valid. Both apps then say "Riff 0.40.0".
- Sync protocol: 1.
- After 0.40.0, either app may ship a 0.40.x fix on its own. A version both apps share, such as 0.50.0, means "same features", not "released the same day".

### 3.3 Joint release gate for 0.40.0

Both apps ship only when every item passes:

**Phone**
- the full PR lane for Riff and Riff+;
- Riff's APK as small as possible, under 30 MiB;
- the phone checks recorded in each plan.

**Desktop**
- the desktop lane, Native, and the packaged audit;
- the 8-hour soak on the final protocol;
- screen acceptance (11.7); the NVDA journey (11.6) is later and optional (owner, 23 November, D38), and no longer part of the gate;
- a clean VM install as a standard user;
- the parity register with no "to do", including the 0.40.0 rows.

**Both together**
- the Wi-Fi plan's cross-device checks, on the owner's phone and laptop, on home Wi-Fi and on a phone hotspot:
  - pair, forget and pair again; a wrong code is refused;
  - sync both ways, including deletes and edits made apart;
  - the first sync loses nothing;
  - backup and restore to a cleared phone;
  - handoff both ways;
  - every remote item, with its delay noted;
  - the battery check;
- a phone on 0.30.0 and a desktop on 0.40.0 do nothing harmful to each other (0.30.0 has no sync, so the desktop shows nothing paired);
- the same Automix pairs blended on both apps score within tolerance, and the owner hears them once on each.

**Documents**
- one set of release notes, with a phone section and a desktop section;
- `docs/privacy.md`: data moves only between paired devices, encrypted;
- `NOTICE.md` and `docs/desktop/sbom.md` for any new desktop library.

**Owner**
- signing for both apps: the phone key, and the desktop signing custody from D11;
- the owner publishes. Claude does not.

### 3.4 What the release looks like

Proposed (decision O4): one GitHub release, `v0.40.0`, with three files:

- Riff APK;
- Riff+ APK;
- the desktop installer.

Before that, check one thing: the phone's update check reads the GitHub release, so it must pick only the APK for its own edition and ignore the installer. The desktop's updater (11.4) reads only its own feed. The phone's update notice can then say a desktop app exists, without linking to anything new.

## Part 4: the owner's decisions (14 November 2026)

| # | Question | Owner's answer |
|---|---|---|
| O1 | Sync code shared between the apps | **A shared module.** A small pure-Kotlin `:riff-sync` module, built by both apps. This revises D10 for this module only. `:app`'s build file gains one project dependency, and no library is added to the APK |
| O2 | Kyant's glass look on the desktop | **In 0.40.0.** Approach in 1.1: Backdrop's own desktop build, after a spike. Adding the library still needs the owner's yes (rule 3) |
| O3 | Desktop version | **0.40.0**, set at Task 11.1 |
| O4 | Release format | **One GitHub release**, `v0.40.0`, with Riff, Riff+ and the desktop installer. First check that the phone's update check ignores the installer |
| O5 | Listener and announcer | **Approved:** Ktor's server, and Windows' own network announcement through `riff_windows.dll`. The DLL change keeps its native-change gate |
| O6 | Owner sessions | **Screen session early** (step A), with a short one at the end. **Listening session once**, after the last audio change (step F) |
| O7 | When Automix is ported | **After the phone's Automix overhaul is finished**, not alongside Phase 3 |

## What happens next

Nothing starts from this plan by itself.

- **Done, 14 November:** O1 to O7 are recorded in `PLAN.md`'s decision table as D17 to D23.
- **Done, 15 November:** Backdrop and Shapes approved (D18).
- **Done, 22 and 23 November:** Phase 14 written in `PLAN.md` (14.1 to 14.4 on 22 November, 14.5 to 14.12 on 23 November); Phase 13 written on 23 November; the phone's Wi-Fi plan says the desktop tasks exist.

The desktop tasks now run back to back (D29).
