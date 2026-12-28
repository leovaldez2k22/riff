# Riff for Windows: what keeps coming back (11 December 2026)

Sources: every desktop commit since the app came under version control on 6 November (671 commits, 589 without
agent checkpoints, all branches), the owner's bug round of 10 December, the 10 December bug hunt, the 19 November UI
audit, the night reports and the parity register. Read in the `Riff-desktop` worktree, branch
`desktop/redesign-v2-impl`.

## The short answer

The same five problems have been fixed again and again. None of them is a bug in one place. Each comes from how the
app is built, so fixing the visible symptom lets it come back in another place.

| # | What you see | Times fixed | Root cause |
|---|---|---|---|
| 1 | Lag, stutter, freezes | about 40 commits on 16 days, 7 Nov → 11 Dec | A heavy, always-moving design drawn by Compose for Desktop on integrated graphics, with work done on the UI thread |
| 2 | Slow, jerky start-up | about 30 commits on 9 days, still 17 s | The JVM, plus warm-ups added to hide #1 |
| 3 | Window and layout breakage | after every redesign | Six UI overhauls in five weeks on a custom borderless window |
| 4 | Desktop behaves differently from the phone | 42 "as on the phone" fixes; 14 files still to do | The desktop is a second copy of the phone app, ported file by file |
| 5 | Playback "breaks" on a slow network or a new YouTube format | timeouts fixed 4 times; video, live and SABR weekly | One engine timeout for everything, plus YouTube changes landing twice (phone, then desktop) |

## 1. Lag and stutter

Fixed on 7 Nov (clock flow, recomposition tests), 27 Nov ("lag fixes 1-3", Home virtualised, 1 Hz churn, heap cap
768 MB), 29 Nov (Rounds 5–6, 120 fps rendering, first-open stall, narrow state slices), 7 Dec (Track 3 "UI
smoothness"), 9 Dec (six commits moving clock reads into drawing), 10 Dec (glass removed, covers as immutable
bitmaps, sections kept built, screens drawn off-screen), and 11 Dec (six more recomposition fixes). On 10 Dec you
still reported lag as "a major problem" (LS1).

Why it comes back:
- **The design asks for constant motion.** Liquid glass (live blur), the living backdrop and glow, the turntable, the
  startup wave, drift fields, the beacon, animated covers, edge fades and morphs. Each redesign added more. Glass alone
  took frames from 16 ms to as much as 190 ms on the Iris Xe. It was added on 15 Nov, raised to "full Kyant 2.0.1" on
  29 Nov and removed on 10 Dec.
- **Compose for Desktop draws everything through Skia on the GPU**, with no system compositor doing the work. On
  integrated graphics every new effect costs frames directly. Three native crashes (7, 9 and 10 Dec) were stack
  overflows inside Skia's renderer.
- **Work keeps landing on the UI thread**: decoding covers, colour lookups, HTTP clients, the driver and video decoder
  at launch, artwork cache scans. Each is fixed once it's found, but nothing stops the next one being written.
- **The playback clock drives the screens.** The position ticks many times a second, and every screen that reads it
  redraws. This was fixed on 7 Nov and again on 9 Dec, six times, one screen at a time, as each redesign brought the
  reads back.

## 2. Start-up

Worked on 14 Nov, 25–26 Nov, 29 Nov (six commits: "two-phase wave handoff", "restore startup pacing", "keep cold
workspace load out of the startup wave") and 10–11 Dec (eleven commits). It's still 17.3 s under load, measured on a
busy machine.

Why it comes back:
- A JVM app starts slowly by nature: classes load, then the code runs slowly until it warms up. Start-up tricks (CDS
  archives, preloading, running the wave first) only shave that down.
- **The fixes for #1 and #2 work against each other.** To stop first visits freezing, screens are now built and drawn
  off-screen after start (113a3f5e, 8cd07799), and on 29 Nov the full player was warmed up invisibly (98948bcc). That
  work competes with start-up, so start-up fixes then push the warm-ups later (eac72038, 8b4da6c8). Each side undoes
  part of the other.

## 3. Window and layout breakage

The same kinds of bug return after each redesign: things ending behind the player bar, menus losing their anchors,
buttons covering the window controls, maximise and full screen misbehaving.
- 19 Nov audit: 12 items of "ends behind the dock", anchors and title bar (A, S, T rows).
- 27 Nov: maximised window outside the work area. 24 Nov: Restore button. 29 Nov: maximised chrome, resize rim,
  "extend window controls to y=0".
- 10 Dec: Podcasts' ⋯ over the window controls (PC2), full screen minimising itself (MI1), last item in a row cut off
  (PC4).

Why it comes back:
- **The UI has been rebuilt about six times in five weeks**: the Phase 5 shell (8 Nov), the control-kit and Kyant
  "recovery" (15–17 Nov), another agent's mockup revamp (17–19 Nov, committed "unreviewed"), your Home picture and
  markup rounds (19–22 Nov), Rounds 2–6 (29 Nov), the 0.50.0 tracks (7 Dec), redesign v2 (7–9 Dec) and no glass
  (10 Dec). Each rebuild resets layout fixes the last one had settled.
- **The window is custom-drawn** (undecorated, with its own title bar, resize rim and window buttons), so everything
  Windows normally handles (snapping, maximise, full screen, the taskbar) is Riff's own code, re-tested after each
  shell change.
- **Many hands**: another assistant, Gemini (with t3 checkpoints) and Claude in turns, each with its own plan.

## 4. Differences from the phone

The parity register has one row for each Android file: 274 adapted, 25 ported, 14 still to do. The desktop shares no
app code with the phone except `:riff-sync`: provider, queue, lyrics, Automix, Library rules and Home are all
re-implemented. Since 6 Nov, 42 desktop commits say "as on the phone", "the phone's…" or "port…". Recent examples:
Library songs (3bd87f56), Previous in the first 10 s (479f8276), the tcl live-station fix (7159179d), lyric growth
(e056e834), the cached Home notice (649835aa).

Why it comes back: every phone change has to be noticed and re-done by hand on the desktop. Whatever isn't ported
becomes a "bug" that differs from the phone. The phone keeps changing (0.45.0, then 0.50.0 rc1–rc3), so the gap
reopens on its own.

## 5. Playback breaking on slow sources and new formats

- A slow source treated as a dead engine: fixed on 20 Nov (restart resend), 27 Nov (restart after a source fault),
  10 Dec (8cae03ff, a slow station is a source failure) and 10 Dec (b2b99df5, a live station sought to a saved
  position waited out the 30 s engine timeout six times, then crashed).
- YouTube's formats: live HLS (27 Nov), the tcl player (phone 5 Dec, desktop 10 Dec), SABR video, fragmented MP4 that
  Media Foundation can't read, WebM only at high resolutions. Each change is fixed on the phone first, then again on
  the desktop.

Why it comes back: the worker contract has one timeout for "the engine didn't answer". A slow network looks the same
as a hung engine, so every new slow path (live, video, signed-out lookups) finds the same trap. YouTube changes land
twice because of #4.

## What is not recurring

These were fixed once and stayed fixed, so they are evidence the lower layers are sound:
- Audio output and Bluetooth settled after 27 Nov. The 10 Dec Bluetooth report was Windows' mixer muting the dev
  build (AO1).
- The audio engine itself: the 6-hour soak on 10 Dec had 0 underruns, flat handles and a 165 MB heap.
- Wi-Fi sync, the installer, backup and account handling: one fix each, no returns.

## What this means for "start from scratch"

- **A rewrite on the same stack with the same habits would bring back #1–#3.** They come from Compose for Desktop on
  integrated graphics, a motion-heavy design and repeated redesigns, not from old code.
- **#4 is the strongest case for a structural change.** As long as the desktop is a hand-ported second copy of the
  phone app, it will keep drifting. The fix is to share the logic: a Kotlin Multiplatform module that both the phone
  and the desktop use for provider, queue, lyrics, Library and Home rules. That is a rewrite of the layer under the
  screens, not of the whole app.
- **#1 and #2 point at the UI technology.** If a calm design on Compose still stutters and starts slowly once the UI
  thread is clean, the honest next step is a different UI layer. On Windows the likely candidates are WinUI 3, or
  WebView2, which Riff already ships for sign-in. That would sit over the existing engine and the shared logic.
- **#3 needs a frozen design** (redesign v2's LOCKED.md) and one builder at a time, whichever code it lands in.
- **#5 is a small, targeted fix**: separate "source is slow" from "engine is hung" in the worker contract, once.

A suggested order:
1. Freeze the design.
2. Split the engine timeout.
3. Measure start-up and scrolling on a quiet machine with the design frozen and no glass. This decides whether the UI
   stack has to change.
4. Move shared logic into a common module, so the phone and the desktop stop drifting.
5. Only then, if step 3 says so, a new UI layer over the kept engine and shared logic.
