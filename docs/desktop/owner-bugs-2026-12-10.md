# Owner's bug round, 10 December 2026 (Riff for Windows dev build)

The owner's own findings from the dev build on `desktop/redesign-v2-impl`, in their words, with an ID per item. Severity follows the 9 December checklist: **S1** crash, no sound or wrong audio; **S2** a control or feature doesn't work; **S3** differs from the phone; **S4** polish. Status is kept up to date as fixes land.

Order (owner): the glass change first, then re-measure the lag, then the rest.

| ID | Area | Finding | Sev | Status |
|---|---|---|---|---|
| ST1 | Startup | The launch/opening animation is extremely laggy. | S3 | open |
| AO1 | Audio output | Songs do not play over Bluetooth. | S1 | not a Riff bug: the dev build was muted in Windows' own volume mixer (owner, 10 Dec). Checked 10 Dec at 15 % Riff volume: steady signal on the Noise headphones, none on the speakers, also after a skip |
| AO2 | Audio output | After switching to Bluetooth, the UI still shows the Windows default device as selected. | S2 | fixed d4c609be (pickers mark the endpoint Riff plays on); not checked on the laptop |
| FP1 | Full player | Lyrics: lines jump abruptly; the active line snaps larger instead of scaling up gradually as on the phone. | S3 | fixed 9b397612 (one style, the sung line grows by scale) |
| FP2 | Full player | One video player for Podcasts and Music videos (Radio stays as is), matching the current Podcast layout and the phone: a small embedded picture with an enlarge button that opens a full YouTube-style player. | S3 | fixed 25b93e7d (music videos and Watch use the episode player's layout) |
| FP3 | Full player | The Podcast video player plays no videos. | S2 | fixed 05110126 (cause: Media Foundation reads no fragmented MP4; H.264-only pictures now come as SABR segments rewritten as plain MP4. Probe _BVR4k4-1zQ: 283 frames/15 s at 1080p, frames after a 1-hour jump); seen in the app 10 Dec 15:38 (1080p, camera cuts follow the sound). Note: at 15:33 the same picture failed three times with SABR "stream protection requires attestation (status 2)" and showed storyboard stills; it played five minutes later with no change. If it comes back, the picture needs YouTube's attestation token |
| FP4 | Full player | The Podcast video player has no controls when enlarged. | S2 | fixed 25b93e7d (enlarge opens the Theater) |
| FP5 | Full player | Listen mode artwork should be 16:9, not 1:1. | S3 | fixed b97d70f4 |
| PC1 | Podcasts | The queue opens in an odd black box at the side. | S3 | fixed e553cc11 (rounded floating card below the window controls; click beside it closes) |
| PC2 | Podcasts | The three-dots button overlaps the window controls (minimise, maximise, close). | S2 | fixed e553cc11 (bar starts under the 32 dp window-controls strip) |
| PC3 | Podcasts | No buttons to move between shows on the Podcast page. | S3 | fixed 6020bc4c (arrows on the episode and show cover flows) |
| PC4 | Podcasts | In the other categories the last item of each row is cut off, with no way to scroll sideways. | S2 | fixed 6020bc4c (category rows page with the shelf arrows) |
| PC5 | Podcasts | "How long have you got": clicks are unreliable and the bar can't be scrolled. | S2 | fixed 6020bc4c (needle follows the pointer; wheel steps 5 min) |
| PC6 | Podcasts | Clicking a recommended show does nothing. | S2 | fixed 6020bc4c (a show with no local episodes opens its provider page) |
| RA1 | Radio | Playback takes a few seconds to start. | S3 | improved af357708: the config is fetched alongside the lookup and a station's address is kept for 30 min. First start 6.8 s (was 7.6–8.2 s; the rest is YouTube's lookup and challenge), a repeat start or its picture 0.2 s. Seen in the app 10 Dec 16:02: sound within 2–4 s of Play, picture within 2 s of Watch; the log showed three lookups for one station: the room showed Play while the station was starting, so a press started it twice (fixed 6689e6d0: room shows Pause while starting), and the picture runs in the app's process, which does not share the audio worker's memory (left: it costs one lookup when Watch is first chosen) |
| RA2 | Radio | Watch mode shows an overexposed video with the still image left on top of it. | S2 | fixed fa07a45d: Media Foundation left every frame's alpha byte at 0, so the frame was added to the still under it; frames are now opaque. Seen in the app 10 Dec 16:02: the moving picture in true colours, no still showing through |
| RA3 | Radio | No way to go back to live after pausing (resume-where-you-left-off stays; add a jump to the live point). | S2 | fixed a6fc42cb (Go live in the dock and the room after 30 s paused; restarts the station) |
| HO1 | Home | Some icons never load, and the page always shows a cached Home. | S2 | part fixed a27668a8 (coverless YouTube songs use the video thumbnail); cached-Home notice not reproduced: it shows while the saved copy is up and stays only if the fresh fetch fails |
| SE1 | Search | Clicking an empty category breaks the "brought to the top" behaviour and shows only that category. | S2 | fixed e844b5ef (an empty category says so and narrows nothing) |
| SE2 | Search | Clicking a category scrolls the search bar and category bar off screen; keep both fixed, scroll only the content. | S3 | fixed e844b5ef |
| MI1 | Misc | The window keeps toggling between maximised and minimised, and resizes over the whole screen including the taskbar. | S2 | fixed 46c69a7d (cause: Compose Fullscreen = AWT exclusive full screen, minimised on focus loss; now a borderless monitor-sized window); theater mode not checked on the laptop (needs sound) |
| LS1 | Lag | Lag is still a major problem: do the glass change first (owner approved the cover-tinted solid mockup, `docs/desktop/no-glass-2026-12-10/`), then re-measure. | S2 | glass removed 513cdd24; Home scroll re-measured p50 16 ms, p95 18–25 ms (was up to 190); first pass still stutters while covers decode on the UI thread (next lag fix) |
| LS2 | Stability | The app crashed while playing a music video (10 Dec 11:15, native stack overflow 0xC00000FD just as a 1080p WebM picture opened; no hs_err; a 1080p probe did not reproduce it). | S1 | likely fixed 510158eb: Windows' crash log has two earlier 0xC00000FD crashes (7 and 9 Dec) inside skiko-windows-x64.dll, Skia's renderer, not Media Foundation; today's crash was not logged. Java threads now get a 4 MiB stack instead of 1 MiB (-Xss4m, checked in the running app). Cannot be reproduced on demand, so watch for a recurrence |

Also in the same log (found by Claude): the audio engine timed out on `LoadQueue` and restarted six times before the crash (`ENGINE_TIMEOUT` in `BufferedAudioDeck.seekTo`).

Focused-test note (Claude, 10 Dec): `OutputDeviceContractTest` failed intermittently (a different single case on each rerun: an unavailable choice giving way to Windows, pause during a device change). Timing-flaky; unrelated to the UI-only AO2 change.
