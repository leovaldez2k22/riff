# Riff 0.40.0 (draft, unreleased)

Sections are added as each part of 0.40.0 is done; the release adds the header, the editions and the install notes.

## Storage and cache (cache reduction plan, 22 November 2026)

**Storage page.** Settings → Downloads and data → **Storage** shows how much space downloads, the playback cache, Sing instrumentals (Riff+), lyrics, artwork and other cached files take, with a clear for each that asks first. **Clear songs not played in…** removes cached songs not played for 7, 14 or 30 days and shows what each choice frees first.

**The cache keeps what you play.** Cached songs not played for 30 days are removed once a day (14, 60 or 90 days, or Never, on the Storage page). A song skipped before you heard it loses what it loaded, and audio loaded but never heard goes after three days. A song you download, block or no longer stream at that quality leaves the cache, and signing out or Delete local data removes that account's cached songs. When space is short, the songs you play most go last.

**Mobile data.** Songs load whole ahead only on Wi-Fi or another unmetered network; on mobile data, as under Data saver, Riff loads one minute ahead. Long mixes and episodes no longer stop loading at 15 minutes: on Wi-Fi the rest is saved to the cache on disk as they play, so jumping near the end is instant.

**Artwork** is kept up to 100 MB.

## The look (Kyant glass, Batch F, and misc M2)

**Eight Settings sections.** Settings now groups controls into eight tiles in four even rows (Sound, Playback, Devices, Look & feel, Lyrics, Downloads & data, Library & privacy, and About), moving blends and silence skipping into Playback and Wi-Fi sync and Bluetooth resume into Devices.

**Liquid glass.** Every glass surface now uses Kyant's Backdrop: switches and sliders are liquid glass, the bottom tabs' selection is a glass pill that bends the bar's edges, and menus, dialogs, sheets, the selection bar and notices are glass too. Edges keep a slight colour fringe, and bend and frost follow Look & feel. Heat and battery saver no longer turn the glass down.

**Background.** Settings → Look & feel → Background: **Artwork wash** (the playing song's colours over the whole app), **Dark glow** (as before, and still the default) or **Gradient**, with nine to choose from. The names match Riff for Windows.

**Fewer words.** Long explanations under settings and on pages are gone; a screen says what a thing is and what happened. Privacy notices stay, as one short line each.

## Playing and the queue

- The queue shows the time left, says "About" when a song's length is missing, and says when autoplay is on. **Refresh** replaces only what autoplay added.
- **Add to queue** on a song already queued moves it to play next.
- The seek bar shows how much is loaded, and the lyric line at that point while you drag.
- The player no longer shows a "NOW PLAYING" heading.
- Pull down at the top of Home to refresh. Offline, Home offers **Go to Downloads**.
- Playing from a long list starts the song you tapped first, then adds the rest.
- With crossfade off, the next song's start is loaded ahead on Wi-Fi and mobile data (when Data saver is off), so songs follow on without a gap.
- A stream server that refuses is avoided for 30 minutes.
- **Faster playback start.** Tapping a song passes the queue in memory without a JSON/file round-trip, overlaps stream lookup with queue switching, keeps the audio pipeline warm between songs, pre-warms resolved media hosts, defers heavy solver warm-up on signed-in launches until needed, and streams over HTTP/3 (QUIC) via Android's platform `HttpEngine` when available (with automatic OkHttp fallback).

## Automix (Riff+)

Blends are planned more carefully and sound smoother:

- tempos are measured more precisely, and the blend's length follows them, with downbeats meeting at the swap;
- each song's loudness is matched across the blend, and the two songs are turned down together where their sum would clip;
- songs that run into each other on an album are not blended;
- fade-outs, cold endings and long outros set the blend's length;
- the songs' keys are taken into account, and a clashing pair gets a shorter blend;
- where both songs are sung, the incoming singer is not held back and the two voices do not clash;
- Automix plans a blend that arrives late, and reads a song again if its first read failed;
- downloads are analysed while the phone is idle (a switch, on by default), and whole songs are read for their structure;
- blends play through one output, with no level step at the handover.

## Updates

- After Riff installs an update (or switches edition) from inside the app, it opens again by itself. If the phone does not allow that, a notification, **Update installed**, opens Riff with a tap; it disappears once Riff is open.

## Fixes

- An outside survey of the app's code found 1 critical, 16 high, 27 medium and 18 low problems; each was confirmed and fixed with a test, or marked as not a bug ([misc fixes, M3](misc-fixes-0.40.0-2026-11-20.md)).
- Lyric offsets, partly loaded collections, Sing and Cast, and several stalls in queues and the offline store (Batches A to E).

## Not in this draft yet

- **Wi-Fi sync and remote control with Riff for Windows.** The phone's side is built and hidden until the laptop's side passes its checks together with it; its section is written then.
