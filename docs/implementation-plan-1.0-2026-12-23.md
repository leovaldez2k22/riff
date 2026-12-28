# Riff 1.0: implementation plan

Written 23 December 2026 from the owner's decisions of 22 December. The owner asked for the plan and for work to start the same night, with decisions left to Claude ("take decisions on your own"). Decisions made that way are marked **Claude's call** and can be reversed.

Branch `feature/riff-1.0`, worktree `.claude/worktrees/riff-1.0`, cut from `origin/main` (`b9b1b48f`). Windows work stays on `fix/desktop-list-1`.

## What 1.0 is

One release holding everything below. It is not split (owner). Version name `1.0.0`; the version code is set when the candidate is built.

1. Newer tools and libraries.
2. Search that always shows the song asked for.
3. Smooth on phones with 4 GB of memory.
4. **Watch**: a full YouTube side inside the full Riff.
5. The Listen/Watch chooser, the meteor shower and the intro video.
6. Riff becomes **Riff Lite**; Riff+ becomes **Riff**.
7. Smart playlists, and Sing's model as a download.

**Jellyfin ships in 1.0 (owner, 23 December).** Music goes in Listen's Library, films and TV in Watch (owner, 23 December). All its picks are answered: see phase J.

**The Riff island** works inside Riff and over other apps (owner, 23 December). The owner's demo video arrived the same evening and was assessed; the owner then set the island aside for later ([assessment](riff-island-assessment-2026-12-23.md)). Do not start on it until the owner says so.

### Never without the owner

Publishing, tags, pushes, anything written to a real YouTube account, and wording of public notices. Tests use a fake account or no account. `minSdk` stays 30.

### Left out, do not re-propose

Creating or uploading videos or Shorts, new-video notifications, voting on or adding SponsorBlock parts, Listen Together, new-release alerts, playing a music video in the song player without its picture (exists already), beat matching.

## Design references

| What | Where |
|---|---|
| Every Watch page, approved | (private page), source `artifacts/prototypes/watch-pages/` in the main checkout |
| Watch settings, all rows and defaults | [watch-settings-1.0.md](watch-settings-1.0.md) |
| Chooser (Light trails) | (private page) |
| Meteor shower | (private page) |

The mockups are private and the sources are git-ignored. Behaviour that matters is written out below.

## How Watch fits into the code

- **Edition:** Watch belongs to the full Riff only. Code goes in `app/src/plus/java/com/musicglass/personal/watch/`, with one seam on `EditionFeatures` (`watch: WatchSide?`, null in Lite) and small shared hooks in `main`. Lite must not grow: its APK size is checked before and after.
- **Data:** a new `WatchCatalog` asks YouTube's own site API (`www.youtube.com/youtubei/v1`) through the existing `ProviderSessionManager.http` and `InnerTube` session, so sign-in, cookie rotation, account isolation and the stop on changed cookies all stay as they are. Listen's `ProviderCatalogRepository` is not changed.
- **Parsing:** pure functions from JSON to small immutable models (`WatchVideo`, `WatchShort`, `WatchChannel`, `WatchPlaylist`, `WatchPage`). YouTube sends the same thing in several shapes, so the readers walk the tree and accept each known shape. Saved, scrubbed answers are test fixtures.
- **Streams:** `ProviderStreamResolver` with `video = true`, unchanged. Watch only passes its own height limit.
- **Playing:** a second `MediaSession` would fight Listen's for the notification and headset buttons. Watch therefore plays through the same service and player, as an item marked `watch`, and each side keeps its own saved queue. Switching sides saves one and restores the other, paused.
- **Listen stays clean:** Watch items never reach listening history, Encore, scrobbling, Automix or music suggestions.
- **Storage:** Watch's own preferences and tables are keyed by account scope like Listen's.
- **Outside services:** SponsorBlock (first four characters of the video ID's SHA-256), Return YouTube Dislike (the video ID), DeArrow (hash prefix for titles, off by default). Never an account detail. Each can be switched off, and each failing leaves the video playing.

## Phases

Each phase ends with focused tests and a commit. The PR lane (`python scripts/quality/verify.py --lane pr`) is not run again until every feature is final (owner, 23 December).

### Phase 1: tools and libraries, alone

No feature work in the same commits, so a regression can be traced to its upgrade.

1. Baseline: all unit tests of both editions on the untouched branch, result recorded in the log.
2. Small updates first: Media3 1.11.2, Ktor 3.6.3, Coil 3.7.0, Backdrop 2.0.2, Compose BOM 2026.12.00, Activity 1.13.1, CameraX 1.7.0, ZXing 3.5.4, MediaRouter 1.9.1, Robolectric 4.18.1.
3. ONNX Runtime 1.32.0, with the model tests.
4. innertubex 0.14.0, with the provider fixtures and a signed-out live check.
5. Gradle 9.9.4, Android Gradle Plugin 9.5.3, Kotlin 2.4.21. Kotlin 2.5.0 is new and changes the compiler: tried last, kept only if everything passes.
6. Checksums in `gradle/verification-metadata.xml` for each step; licence inventory updated.

Any upgrade that fails and is not fixed quickly is left at its old version with the reason in the log. Desktop keeps its own `desktop-innertubex`.

### Phase 2: search

Findings of 22 December: the song asked for can be missing because the Songs answer is skipped when *any* song has the typed title.

1. "All" always asks for Songs too, at the same time as the All answer, so it is no slower.
2. Every song from Songs whose title is the typed words goes into the main results, not just one.
3. Order: an artist the words name comes first (also when the words are part of its name and YouTube put it first: "taylor", "weeknd"); then same-titled songs, with artists the user listens to first; then YouTube's order, which stands in for most played.
4. Songs that exist only as videos are mixed in with a small "Video" label.
5. Typos: YouTube's own correction is shown as "Showing results for…" with a way back to the exact words.
6. A link to the same search in Watch (added in phase 6).

Tests: "everything is romantic" keeps Charli xcx's original; "after dark" keeps Mr.Kitty; "taylor" and "weeknd" keep the artist on top.

### Phase 3: slower phones

1. `DeviceClass`: decided once from memory (up to 4 GB, or Android's low-memory flag) and kept, so the look never changes in use.
2. Setting "Visual effects": Automatic, Full, Light. Light has frosted instead of bending glass, a still background and simpler transitions, with the same colours, shapes and layout. Heat and battery saver still never turn glass down.
3. Work off the first frame: measure start-up, Home scrolling, opening the player, lyrics and tab changes on an emulator limited to 4 GB, and fix what the traces show.
4. A new Baseline Profile once Watch is in.

Real numbers need real slow phones, which the owner is looking for. Emulator results are only a comparison.

### Phase 4: the two sides

1. `AppSide` (Listen, Watch), saved; settings for what opens first, showing only one side, and the second launcher icon.
2. Watch's shell: its own tabs (Home, Shorts, Subs, You), round Search button, its own back stacks and saved state.
3. Switching pauses what plays, both ways. Switching back never starts playback by itself.
4. Links: ordinary YouTube links open in Watch, YouTube Music links in Listen.
5. A plain cross-fade stands in for the meteor shower until phase 9.

### Phase 5: Watch's data and Home

1. Models, readers, fixtures; Home, search, channel, playlist, watch page, comments, Shorts and account lists.
2. Home: edge-to-edge big previews, topic buttons, Shorts row, Continue watching, silent preview of the middle video on Wi-Fi, hold or three dots for the menu, tap Home for the top and again for new.
3. Signed out: built from what was watched and followed in Riff, starting from at least three chosen topics.
4. Loading, offline (downloads shown), empty and failed states.

### Phase 6: the video page, full screen, search

1. Video page: picture on top edge to edge; title, channel, actions, comments preview, Up next. Shrinks to a bar by button or by swiping down.
2. Options: quality (separately for Wi-Fi and mobile data), speed, captions, audio language (original first), sleep timer, sound only, repeat. Double-tap 10 s, hold for 2×.
3. Full screen: swiping up on a playing video opens it. Left third brightness (one swipe past the bottom is Auto; remembered), right third volume (a second swipe past the top reaches 125, 150, 175 and 200 %), sideways to seek (3 minutes per full swipe), middle for more videos or leaving, pinch to fill, touch lock.
4. SponsorBlock with a choice per part, Undo; dislike estimates.
5. Leaving Riff floats the video; screen off carries on as sound.
6. Watch search as approved, with filters and a link to Listen.

### Phase 7: the rest of Watch

Shorts; comments and live chat; Subscriptions; the channel page; You with History, Watch later, Liked, playlists in the drift grid (reusing `DriftField`), Downloads; private mode.

Account changes (like, subscribe, comment, playlists, history) are built against a fake account and stay behind a build flag until the owner has tried them on their own account.

### Phase 8: Watch settings

One Settings page with Listen | Watch on top, 13 tiles, search, a dot on changed settings and Undo per page, following [watch-settings-1.0.md](watch-settings-1.0.md). A setting is shown only once it works.

### Phase 9: chooser, meteor shower, intro

Slanted chooser with Light trails; 3D meteor shower, 1.6 s, longer only while the other side loads, with a lighter version for slower phones; on/off, and full every time or shorter after the first each day. Intro of about 15 s with Skip: a mockup goes to the owner first.

### Phase 10: names, smart playlists, Sing

1. Riff becomes "Riff Lite" and Riff+ becomes "Riff": launcher name, texts, update feed, release file names. The package and key stay the same. Lite says once: "Riff is now Riff Lite. Everything you have stays." with a button to get the full Riff.
2. Installing the full Riff over Lite keeps the library: tested on an emulator before release.
3. Sing's model (78.6 of the APK's 137 MB) downloads on first use, checked by SHA-256, and can be deleted in Settings.
4. Smart playlists: ready-made ones and simple own rules.

### Phase J: Jellyfin

Decided by the owner on 23 December. Only in the full Riff, not in Riff Lite or Riff for Windows. Servers from 10.10 on.

**What it does**

1. **Connecting:** a server is found on the Wi-Fi or its address is typed; Quick Connect code or name and password. The password is used once and never stored; the token is sealed with Android Keystore (`KeystoreTokenSeal`, its own alias). Several servers saved, one active. One place in Settings.
2. **Where it is:** music in Listen's Library, beside Downloads and On device; films, TV and live TV in Watch. Without a server nothing of it shows but the row in Settings.
3. **Search:** its own search, plus one "From your Jellyfin" row in the normal search.
4. **One queue:** Jellyfin and YouTube Music songs can share a queue; a setting turns that off, on by default.
5. **Playing:** the players Riff has. Lyrics from the server; a skip button where the server marks an intro (Media Segments); the next episode starts by itself.
6. **Quality:** the original file; the server converts only what the phone cannot play.
7. **Downloads:** music, films and TV, when the server lets the user download.
8. **History:** apart from YouTube's history and suggestions. Progress goes to the server; music counts in Encore.
9. **Live TV:** channels, the guide and playing. **Managing the server**, for its administrators only: who is playing, libraries and their scan, scheduled tasks, users, activity, restart and shut down; everything that cannot be undone asks first. **Watching together:** SyncPlay groups, make, join and leave.
10. **Photos and books** are shown greyed out, with a line saying Riff cannot open them yet (Claude's reading of the owner's "can sit as dormant").

**How it is built**

- `app/src/plus/.../jellyfin/`; shared code gets neutral seams only. Nothing is added to Lite.
- Requests carry the `Authorization: MediaBrowser ...` header and nothing else: Jellyfin 12 switched the older ways off for good, and an address never carries the token.
- Many home servers speak plain HTTP, which the app refuses today (`usesCleartextTraffic="false"`). The full Riff gets a network security configuration that allows it, with YouTube's, Google's and Riff's own services still limited to HTTPS. Lite stays as it is. The sign-in page says when an address is not encrypted.
- Song ids from a server are marked (`jf:<server>:<item>`), so nothing meant for YouTube (history, likes, lyrics search, Automix's look-ups) ever receives one.

**Order**, each with its tests: J1 connecting and signing in; J2 music in Library, playing, the shared queue; J3 films and TV in Watch; J4 search; J5 progress, lyrics, skipping, next episode; J6 downloads; J7 live TV; J8 managing the server; J9 watching together; J10 photos and books greyed out.

**Tested against** Jellyfin's public demo (12.4: 5 songs, 11 films, 1 series; no TV channels, no administrator) and a server of our own on this laptop, reachable from this computer only, for live TV, managing and watching together.

### Phase 11: finish

Full PR lane, emulator lanes on API 30, 31, 33 and 36, upgrade test from 0.50.1, privacy page, licences, release notes. Then the owner's phone, volunteers with 4 GB phones, and the owner's decision to release.

## Risks

| Risk | What is done about it |
|---|---|
| YouTube changes an answer's shape | Readers accept several shapes and skip what they do not know; a live signed-out check can be run at any time |
| Playback breaks before 1.0 | A small separate hotfix from `main` (owner) |
| Watch makes Listen slower | Watch's code is not touched until Watch is opened; start-up is measured before and after |
| Real account damage while testing | No test uses a real account; writes stay behind a flag |
| No slow phone to test on | Emulator comparison now, volunteers before release |

## Log

Newest last. Every entry says what was checked and how.

**23 December, night. Baseline.** All unit tests on the untouched branch: 2,453 for Riff and 2,642 for Riff+, none failed (27 minutes, both editions).

**Order changed (my call).** Search and the first part of Watch were written before the upgrades, because the baseline run kept the build tools busy for the first half hour. The upgrades still get commits of their own.

**Phase 2, search.** `SearchTogether.kt` asks for Songs together with All and joins them as planned (steps 1 to 5; 6 waits for phase 6). Songs has 500 ms after All before the page shows without it, and joins later. Tested on YouTube Music's real answers of 23 December, recorded in `resources/search/real-answers.tsv`. Seen in the app on an Android 12 emulator, signed out: "after dark" now has Mr.Kitty's song on top, and it plays.

**Phase 3, slower phones, steps 1 and 2.** `DeviceClass` and Settings > Look and feel > Visual effects (Automatic, Full, Light). Light uses the frosted glass Android 12 already has, stops the living player background and does not blur lyrics. A phone with 4 GB or less, or that Android calls low on memory, gets it by itself. Measuring (step 3) and the new Baseline Profile (step 4) are open.

**Phase 4, the two sides.** `WatchSides` shows one side at a time and remembers which. The switch is on Home, top right, in both. It pauses what plays; coming back to Listen brings its queue back paused. Open: what opens first, one side only, second launcher icon, ordinary YouTube links in Watch (YouTube Music links already go to Listen).

**Phases 5 to 7, first part.** Built and seen working on the emulator with real YouTube answers, signed out: topics, Home, the video page (picture, title, channel, comments, Up next), the bar it shrinks to. Built and tested only with recorded answers: Shorts, Subs, You, history, channel pages, playlists, search. My calls:

- Watch plays through Listen's service, with its items marked `watch`. Listen's history, statistics, saved queue and cache leave them alone.
- Watch keeps no queue of its own, only how far each video got.
- The bar shows a still, not the moving picture, for now.
- Signed in there is no Subscribe button yet: account changes wait for the owner's own test.

Open: silent previews, SponsorBlock, dislikes, the approved full-screen gestures (Listen's full-screen player stands in), live chat, downloads and offline in Watch, private mode, Watch's settings, the hidden status bar, dragging along Watch's tab bar.

**Phase 1, upgrades, first group.** Media3 1.11.2, Ktor 3.6.3, Coil 3.6.3, CameraX 1.7.0, mediarouter 1.9.1, ZXing 3.5.4, activity 1.13.1, Robolectric 4.18.1; Android and Windows compile. All unit tests: 2,464 Riff and 2,688 Riff+. `ExitDiagnosticsTest` (both editions) and one `ArtistPageTest` (Riff+) failed while another build used the laptop; in Riff+ both passed when run alone, the Riff failure was not rerun. Compose 2026.12, Backdrop 2.0.2 and Coil 3.7 need Android platform 37.1 or 37.2, which is not installed. Gradle 9.9.4 could not be downloaded (connection timed out), so Gradle, AGP, Kotlin, ONNX Runtime, innertubex and benchmark are still at the old versions. Kotlin 2.5 also needs the "Return in function with expression body" warnings fixed.

**Phases 4 to 6, second part (finished in the next entry).** Written: full-screen slides (`WatchSlides`, `WatchFull`), more videos in full screen, sponsor skipping and dislikes (`WatchSkip`), a first settings page (`WatchSettings`), the status bar that slides away (`FullWindow`). Compiles in both editions. 57 of 58 focused tests pass. Not yet seen on a screen. To do before calling it done:

1. `WatchScreenTest.inFullScreenAFingerSetsBrightnessLoudnessAndPlace` stops at `waitFor("watch_louder")`: the hint after the first volume slide is not found. The slides after it are therefore untested on a screen; their rules pass in `WatchSlidesTest`.
2. Three findings of `static_checks.py`: position reads in `WatchFull.kt:99` and `WatchSkip.kt:137`, `OkHttpClient` in `WatchSkip.kt:91`.
3. Look at it on the emulator, and at Shorts, Subs, You, search, channels, playlists and comments, which have not been looked at either.
4. Skipping runs only while the app is on screen, and skips are not counted at SponsorBlock.

The PR lane has not been run on any of this. An accident: `gradlew --stop` at 01:22 also stopped a build of the Windows session; that session was told.

**23 December, morning. Watch, third part.** The four open points above are settled: the full-screen test starts at a known volume, the findings are fixed, and every Watch page has been looked at on the emulator (API 31, signed out).

- **Long jumps.** A jump far ahead stalled for about 78 s, because everything before it was fetched again from the first byte. `SabrJumps` remembers each stream's index and `SabrAcquisition` starts a second download at the time jumped to. A link to 8:35 now starts there. This is shared code, so songs get it too.
- **Settings.** Skipping, Playback, Gestures, Home, Hide, Shorts, Comments, Likes, Privacy, and Listen and Watch. My call: limits on length and views apply only to Home, Subs and Up next.
- **Links.** YouTube links open Watch on the video (at its time), playlist or channel. Links to YouTube Music still belong to Listen.
- Autoplay and playlists that go on, day headings and filters in Subs, private mode, a menu on Shorts, a second Short by itself.
- **All playlists** use Listen's `DriftField`, with Watch later and Liked in it. A screen test with a made-up account's playlists passes; not seen on a phone, because it needs an account.
- **Live chat** reads YouTube without an account (`WatchExtras.chat`; the library has no request for it). Writing in it waits with the other account changes.

**Phase 9, meteor shower and chooser.** `MeteorView` draws the approved mockup's own shaders on a thread of its own, from pictures of the two pages. `SideChooser` is the approved Light trails chooser. A tap on the switch opens it, holding crosses at once. It also stands before the app on the first start, with "Open the last one next time" checked. Settings: meteor shower on or off, shorter after the first each day, and what to start with. A phone that cannot draw it, one held sideways, or one with reduced motion gets a plain fade. The intro video still needs its mockup.

**Phase 10, names.** Riff is now "Riff Lite" and Riff+ is "Riff". My call: the APK files keep their old names (`riff-…`, `riff-plus-…`), because an installed 0.50 looks for its update under them. Lite's one-time message belongs in its What's New card, written with the release.

**Phase 9, corrections.** On the emulator the old page flashed after a choice, and the meteors stood still while the other side was being built. The chooser now stays until the meteors cover it, and the meteors draw on a surface of their own. Recorded in both directions afterwards (API 31): no flash, the meteors keep moving, the pieces land. On this emulator they need 0.7 to 1.1 s to begin after a choice; a phone has not been measured.

**Phase 1, upgrades, second group.** Gradle 9.9.4, Android plugin 9.5.3, Kotlin 2.4.21, ONNX Runtime 1.32.0 for Android (Windows keeps 1.31.1), Benchmark 1.6.0-alpha04. Both editions and the Windows modules compile.

- **InnerTubeX stays at 0.13.2.** With 0.14.0 no video could be played on the emulator, also when its tokens had arrived; 0.13.2 played the same two videos. The cause was not looked for.
- Kotlin 2.5.0 was not tried. Compose 2026.12.00, Backdrop 2.0.2 and Coil 3.7.0 came on 23 December, once the owner allowed Android platform 37.2 (see below).
- Lint takes longer with the new Android plugin: about 25 minutes for the full edition in one run beside other work. The time went into a new analysis of its own (`checks.fx`).

**PR lane, 23 December.** Run on `b08d0096`. All tests pass: 2,468 Riff Lite and 2,732 Riff. Every gate passed for Riff Lite. The full edition failed at lint alone, with one error in `WatchSides.kt` (a `remember` that returns nothing). That is fixed, and lint, the 71 Watch tests and the static checks pass on it; the whole lane has not been run again since. Unsigned release sizes: Riff Lite 13.7 MB, Riff 140 MB. The emulator lanes have not been run; their test code compiles.

**Seen last on the emulator (API 31, signed out):** a video and a song play. Right after the emulator starts, the first video can fail because fetching its token times out; pressing play again works. On a phone this has not been looked at.

**Intro, mockup made.** `artifacts/prototypes/intro` (not in git): silent, 15 seconds, Listen, meteor shower, Watch, and it ends as the chooser itself. My call: drawn live with the shaders the app already has, instead of a video file. A second one, telling a story, was made at the owner's request. **Final (owner, 23 December): this first one**, with a livelier planet scene (`v3-live-planet.html`, approved the same day) and "Now with YouTube" under "Riff 1.0" (the owner's words).

**Phase 1, last group (23 December).** Compose 2026.12.00 (Material 1.5), Backdrop 2.0.2 and Coil 3.7.0, compiled against Android platform 37.2. Material's slider changed, so `ThinSlider` and `CapsuleSlider` hold a `SliderState`. All unit tests: 2,468 Riff Lite and 2,732 Riff, none failed. Seen on the Android 12 emulator: Home, glass, a playing song, seek and volume bars tapped and dragged. The Windows app keeps its own versions.

**Phase 9, intro in the app (23 December).** `Intro.kt` holds the approved mockup's times and places; the chooser's own thread draws it, so it ends as the chooser. It plays on the first start with two sides, after the opening logo, and again from Watch settings ("Play the 1.0 intro again"). Skip or Back goes to the question. Left out with reduced motion, on a screen held sideways, and where the phone cannot draw it. Seen on the emulator: the whole intro, Skip, choosing Watch, playing it again, closing it. Not seen on a real phone.

**Phase 9, the planet scene (23 December).** Four comets hit the planet on the beat and wake it, bars rise on its ring, two moons circle it, and the camera flies over it into Watch. `Intro.World` says where everything is; `IntroShaders` draws it.

**J1, connecting and signing in (23 December).** Settings, Library and privacy, Jellyfin: a server is typed or found on the Wi-Fi, then a password or a Quick Connect code; several servers, one in use. The owner allowed plain HTTP to such servers ("Yes, allow it"). `own_server_network_security_config.xml` allows it in the full Riff and names Riff's own services as HTTPS-only; `check_release_content.py` accepts exactly that file and nothing in Lite. Debug builds keep their loopback-only rule, so there a server is reached through `adb reverse`. 64 focused tests pass.

**J2 to J5, music, films and TV (23 December).** Music from the server is in Library with one queue for everything (a setting), films and TV are in Watch, both are found by the search, and progress, lyrics, skipping and the next episode work. A `jf:` mark in the id says that a song or a film is the user's own; `Edition` holds the seams, so Riff Lite has none of it. Closing a film empties the player, since a server otherwise believes it is paused.

**J6, downloads (23 December).** `keep/` holds a store with a folder for each item (`no_backup/kept`), a run that goes on where a broken transfer stopped, and a foreground service with a job that waits for the connection. Films wait for Wi-Fi by default. It takes the server's own file, or a converted one when the phone cannot play that. Places reached without the server are sent later. YouTube downloads in Watch are to use the same store.

**J7, live TV (23 December).** Channels with what they show, a guide for each, and recording. A channel always goes through the server in pieces (HLS), because a tuner's own stream cannot be paused; the tuner's name is sent back at the end so that the server lets go of it.

**J8, managing the server (23 December).** For administrators only, in Settings, Jellyfin: how it is doing, who is connected (pause, stop, message), scanning, people and what they may do, its own tasks, what happened last, restart and shutdown. Changing one right sends back everything else the server said of that person.

**J9, watching together (23 December).** Jellyfin's SyncPlay over a web socket: `JellyfinTogether` does what the group does and tells it what was done here, by comparing the player with what the group last asked for, so the notification's buttons and headphones count too. The group is left when the film is closed or Watch is left.

**J10 (23 December).** Photos and Books stand greyed out on the server's page.

**Tried on the emulator (23 December, API 31).** A live channel plays (after asking for TS). A group: the phone joined another viewer, followed play, pause and seek, and its own pause reached the group. A film goes on where it was left right after closing it. The next episode begins by itself; a whole series downloads. Subtitles inside a film show (Riff never drew any before, though it had a captions switch).

**Watch, downloads (23 December).** YouTube's videos are kept in the same store as a server's: picture and sound as two files, played as one, with their captions. A quality is asked for each time unless one is set (2160p to sound only), only on Wi-Fi unless turned off, deleted after watching when wanted. "Downloads" in You lists them all, and Home shows them without internet. Tried: 720p and 1080p, played with Wi-Fi and mobile data off. Not done: copies in the phone's Download/Riff folder, and counting downloads as watched on YouTube.

**Watch, captions (23 December).** Asked for as YouTube's headset app does, for the site hides them from others. The phone's language first, people's before a machine's, translated by YouTube when there is none; a second language under it, size, colour, background, whole sentences, and only when the sound is off. They come along with downloads and into the floating window.

**Watch, floating window and moving bar (23 December).** Leaving Riff while a video plays lets it float over other apps (Android's own window; closing it pauses). The small bar shows the moving picture.

**Watch, the rest (23 December).** Dragging along the tab bar, silent previews, search and menu in comments, writing in live chat, DeArrow titles, counting skips, quality for Wi-Fi and for mobile data, one Settings page for both sides, the second launcher icon, filled picture and its gestures.

**Account changes (23 December).** Like, subscribe, save to lists, comment, chat and history, from `WatchActs.kt`. They work in debug builds and are off in a release unless it is built with `-PriffWatchActs=true`: they have only met a made-up account, and the owner tries them first. Without an account the same buttons keep things on the phone. Not built: changing or deleting one's own comments, names instead of handles, and a chat that translates itself.

**Copies of downloads (23 December).** "Save a copy" writes one ordinary file (MP4 or M4A) to Download/Riff or a chosen folder.

**Sing's model as a download (23 December).** Fetched when Sing is first used, checked by SHA-256, deleted in Settings. A release must not carry it (`check_release_content.py`); debug builds still do. Tried once on the emulator with a build that had no model and a server on this computer: fetched, checked, and a whole song separated with it. **Before 1.0 the owner publishes the GitHub release `models-1` with `spleeter-2stems.onnx`**; until then the button cannot work.

**Smart playlists (23 December).** On the page of the phone's playlists: ready-made ones (Encore's mixes, as on Home) and the user's own rules for artist, year, mood, how often and how recently, with an order and a length. Made anew each time from what was played on this phone. My calls: the year is asked of YouTube Music once for each song and kept (music videos have none); the mood is known only for downloaded songs, which Riff analyses anyway. The rules are in the data export file, and Lite carries them without showing them. Not synced to the Windows app.

**Seen on the emulator (23 December, evening; API 31, signed out).** Smart playlists made, edited, played; years right for real songs; a video link in a description opens in Watch; a download that loses its connection waits and goes on; stopping one leaves nothing behind; saving, resetting and loading Watch's settings. Two faults found and fixed: loading a settings copy failed below Android 13 (`InputStream.readNBytes`), and Back put the whole video away while comments, chat or the description were open.

**Known limits.** YouTube's own way of streaming cannot go on in the middle of a file, so a video download that loses its connection starts again from the beginning. A few music videos come in a form Riff never keeps, and Sing says for those that the song has not loaded yet.

**Queue mixes (owner, 23 December; full Riff only).** YouTube Music's chips ("All", "Popular", "Discover" and, signed in, "Familiar") stand under Autoplay in the queue, named and chosen by YouTube Music for the song the queue started from (`QueueMixes.kt`, `QueueCoordinator.chooseMix`). A chip changes only what autoplay added after the song playing, and only once the new songs are here; the user's own stay. "New ones" goes on in the same mix, and the mix is kept over a restart. Queues made from an album or a playlist have none. Seen on the emulator (API 31, signed out): a restored queue, a switch while playing, no network, the list growing at its end. "Familiar" itself was not seen: it needs an account.

**Icons without the plus (owner, 23 December).** The full Riff's plus badge is gone from the launcher icon, all 256 icons on the Appearance page, the themed icons, the launch screens and the previews. My call: the ribbons keep their size (0.9 of Lite's), so the default icons of the two editions now look nearly the same.

**Riff Lite's message (23 December).** The first start after an update from 0.50.1 or older says "Riff is now Riff Lite. Everything you have stays." above What's New, once, with "Get the full Riff" (`EditionFeatures.updateCards`, `renamedSince`). The button offers the full edition of the installed version, asking the release feed first when needed; where the app cannot fetch it, the releases open in the browser. It shows from the first version code above 40, so a build of today does not show it; seen once on the emulator with a debug build marked 41.

**Questions wait for the intro (23 December).** On a new install of the full Riff, the backup question and the tips opened on top of the intro. They now wait until the choice of side has been made (`LocalStartCovered`).

**Test builds for the owner's phone (23 December).** `-PriffSideBySide=true` makes the debug build an app of its own, "Riff Debug". `-PriffOwnServer=true` (new, off by default, full Riff only) gives it the release's network rules, so a Jellyfin server at home can be reached over plain HTTP. The files are in `artifacts/test-builds/` in the main checkout.

**Watch, after the owner's first test (24 December).** The owner found the glass half done, sheets and menus unlike YouTube's, few transitions, and Shorts that were not theirs.

- **Glass.** The liquid tab bar takes any tabs now (`KyantLiquidTabBar(tabs, ...)`), and Watch uses it, folding included. Pages, the video's page and sheets each record what lies under them (`WatchGround`, `WatchScreen`, `WatchRise`), so chips, buttons, cards, the search field, menus and sheets are real glass. A picture on a surface of its own cannot be recorded: the video page's glass reads the still under it, and Shorts are drawn into the window instead (`NativeSongVideo(blends = true)`), so the bar bends the moving picture. That costs more power than a surface; not measured.
- **One picture** (`WatchStage.kt`). It grows out of the card that was tapped or out of the bar, and shrinks under the finger with Listen's own physics. Down on the bar closes the video, up on the picture opens full screen, and the back gesture shrinks the page first.
- **Sheets** (`WatchRise`). Description, comments, live chat and a Short's comments come up under the picture and are pulled down by their heading, or by the list from its top.
- **Menus** are Listen's floating one (`WatchFloatingMenu`), unfolding from the finger: three dots, video options, comments, and songs from the user's own server.
- **Controls** of a paused video hide on a tap.
- **Shorts** begin as YouTube's own site does, `reel_item_watch` and then its row, signed as the account when there is one. Before, they were asked for without saying who asks. A Short counts for YouTube's history after 2 seconds, not 10, because it learns from that what to show.
- **Also fixed:** a tapped Short opened as an ordinary wide video, also one that YouTube lists among the videos; a double tap did not show how far it skipped; a video's page loaded again each time it was opened from the bar; the download question stayed under its menu; the search field slipped behind the bar when Back put the keyboard away; a cleared search came back with its old results; the controls showed for a moment as a video began.
- **Also in Listen, on Android 12 and 12L only:** the tab bar could keep the page before under its glass until something else moved. `FreshGlass` turned to its other effect twice in a frame that also drew the bar, and so came back to the old one; it turns once a frame now.

Seen on the Android 12 emulator, signed out: the bar and its folding, opening and shrinking a video, pulling it up to full screen, the sheets, the menus, Shorts and their comments. Test build 3 is for the owner's phone.

**Watch, three rounds against YouTube (24 December, night).** The owner asked for three rounds over every Watch screen while asleep. Compared with YouTube's signed-out answers of that night and with what is written about its app since the redesign of October 2025; the YouTube app itself was not at hand.

- **Round 1** (`cdee21e2`): the channel page with its about sheet, orders and posts; playlists with a heading, Play all and Shuffle, and the list under the video; history by day, with search; full screen with grouped glass buttons and comments beside the video; tall videos upright; previous and next.
- **Round 2** (`9bb71f62`): preview pictures while dragging; the next video announced for 8 seconds when autoplay is on; replies on a page of their own; comment counts; dragging through a Short; Shorts three beside each other. YouTube had moved Top and Newest from the comments' answer to the video page, so Riff's order buttons had vanished; they are read from there now.
- **Round 3** (`2d0b6d7d`): turning the phone opens and closes full screen; cards beside each other on wide screens; sizes in Downloads; small faults.
- **Jellyfin** (`f8b44785`): Restart and Shut down were followed by an error, because the server fell silent. The page says what the server is doing now.

*My calls:* Subs stays in the bar, although YouTube moved it in autumn 2026 and was much criticised for it. A channel's shop tab is left out. A turned phone opens full screen only where the phone turns by itself. Autoplay stays off, as approved.

*Seen for the first time on the emulator (API 31, signed out):* captions; 2160p, really decoded at 3840x2160; downloading and playing without internet, with captions; a download begun without internet, which waits and then goes on; skipping a part by hand; on the laptop's own Jellyfin 12.4 server: signing in with a password, adding a person, restart, shutdown, films in Watch's search, an album downloaded and played without the server.

*Smoothness:* the app's own part of a frame is 4 to 5 ms on the emulator; the rest is the laptop's graphics. Nothing stood out but the first frame of a new Short (about 118 ms), so the next Short is prepared ahead; that was not measured again. A real phone has to tell the rest.

*Tests:* 148 for Watch and the full-screen player, then 175 for Watch and Jellyfin, none failed; Riff Lite compiles; static checks clean. Test build 4 is made from `f8b44785`. Not done: everything signed in, retrying a download that really failed, live chat in full screen, casting, a page in two columns for tablets.

**Watch, the owner's list for Home and the video page (24 December).** The owner goes through Riff section by section; these are the first two, with a screenshot of the YouTube app on their phone (signed in, version of that day) as the example.

- **Home:** previews have a sound button and a line that a finger moves, and the video opens at the preview's place. Shorts have a row on Home also when YouTube's own Home brings none; it comes from the feed of the Shorts tab.
- **Player:** the picture begins at the very top, behind the camera. Above it: shrink, download, autoplay, cast, captions, settings, in two halves so that nothing stands under a camera in the middle. In the middle: previous, back, play, ahead, next; back and ahead go by the seconds chosen for double taps. Below: speed, quality, full screen. The dot lies on the line. A double tap lights that side with the seconds, and more taps add up; full screen does the same (it always counted in 15 and 30 before, whatever was chosen).
- **Qualities:** only what a video has, from YouTube's player answer. Settings are a sheet from below, the same in full screen.
- **Page:** the maker's name is under the title and stays when YouTube leaves it out; a video of several channels names them all. One row holds the channel, Subscribe, likes and dislikes, and the rest, in flat tones instead of glass. Up next is as wide as Home. Rows that scroll away come back as they were.
- **Like and Subscribe** move as YouTube's do: a thumb that springs with sparks, colours that run over the button, a bell that rings.
- **Queue** (Play next, Add to queue), **listening controls** (YouTube's "on the go") and **Jump ahead** to the moment most viewers look at next.
- **Shorts** no longer end the video that was watched: it waits, and is in the bar again once Shorts are left.
- **Comments:** replies open under their comment as a tree; each folds with the line beside it. One's own comments can be changed and deleted, after a question.

*Tests:* 204 for Watch, Jellyfin, the full-screen player and the shared sound, with new ones for each of these; Riff Lite compiles; static checks clean. Seen on the emulator signed out (API 31). *Not seen:* editing and deleting on a real account (only against made-up answers, for YouTube shows those commands to the comment's owner alone), and liking while signed in; Android 16.

*Starting cold:* the first video waits for YouTube's security token, 9 to 11 s on the emulator, the same in test builds 4 and 5. Twice a video gave up, both times right after the emulator had started or while its system was crashing; pressing play again worked. Watch for it on slower phones.

*My calls:* while a Short plays the waiting video is out of sight, not in a bar over it. A queued video plays next even where lists do not go on by themselves. Where YouTube does not say which reply another answers, a name at its beginning decides.

**Watch, the owner's nine points after test build 5 (24 December).**

- **Qualities** had vanished because they were asked for separately and that question was often refused. They are now learned from the very answer the video plays from (`PictureSizes`), with the separate question only when that says nothing.
- **Chapters are felt** while scrolling along the line, one mark for each that is crossed, in the page and in full screen.
- **Glass** is only on Watch's bar and its shrunk video; sheets, menus and buttons are solid (`LocalFlatGlass`). This replaces the glass menus and sheets of the first round. Listen is unchanged.
- **Full screen:** the row under the line is icons only. A video fills the screen by itself only where little of it is cut (up to 1.4 times) and only on its side; before, the zoom was worked out while the phone was still upright.
- **Shorts** begin again at their end. The player forgets going round with each new video, so it is told again.
- **Replies** are YouTube's own tree. YouTube sends it only to clients that name its trials (`appInstallData`), so `ReplyTree` fetches that name without an account and adds it to requests for comments; without it, or when it is refused, replies come flat as before. Three steps are drawn, deeper ones stay on the third. "Show more replies" stands under the comment it belongs to. Dislike for comments, order as an icon.
- **"Not signed in"** was shown whenever the profile had not loaded. The name is asked for again, and "Your account" stands there meanwhile.
- **New on the page:** YouTube's AI summary, hype points, topics over Up next, transcript, people mentioned and music, publisher notes, "Made with AI".

*Found on the way:* InnerTubeX 0.13.2 makes a client of its own, which leaves out what is added to `HttpSend` afterwards. So `musicPairingRequest`, which asks YouTube Music for a song's video, never reaches a request. Not changed here, for it is Listen's.

*Settled on 24 December:* a test showed that Music's requests left without it. The edit, its counter and its check in `OfflineSmokeInstrumentation` are removed, not moved into a plugin. InnerTubeX 0.11.2 (Riff 0.50.0) made no such client, by its code, so the edit was sent then; since 0.13.2 (Riff 0.50.1, 17 December) it has not been. Nothing in the app has called `videoFor` since the Play video button went in October, while a plugin would change every question to Music: Up next, lyrics, likes, albums. Asked signed out for nine songs in the three forms Riff uses, YouTube Music gave the same rows, lyrics, album, artist and like with and without it, and no song/video pair either way. Signed in was not compared; in rc15 pairs came with the edit and an account, so check that first if the button ever returns. `ProviderContractTest` now holds that Music's questions go out as the library writes them and that Watch's edit reaches only its own.

*Tests:* 226 for Watch, Jellyfin, the full-screen player, the session and the shared sound; Riff Lite compiles; static checks clean. Seen on the emulator signed out (API 31): qualities, summary, hype, transcript, notes, three levels of replies, full screen, a Short beginning again.

*Not seen:* topics over Up next, the account's name and disliking a comment, which need an account; the feel of the chapters, which needs a phone. YouTube takes hype only from its own app, so Riff shows the points and opens it. "Ask" (Gemini) and topics inside comments are not sent signed out; test builds write the names of the parts YouTube sends (never their content) to the log under `RiffWatch`, to learn what an account gets.

**24 December, afternoon: the owner's five points after test build 6.**

- **Pure black.** Pages, sheets, menus and the start of the app are `#000000` in Listen and Watch; the greys left (raised pieces, covers that are missing) have no hue. "Black" is a fourth choice in Settings → Look & feel → Background and the new default (`ShellBackground.Black`); whoever chose another background keeps it. While it is on (`BlackPages`), pages about a cover (artists, albums, playlists, podcasts, moods, the queue, Encore) are black too; with another background they take the cover's colour as before. Radio's building is black against its sky, which stays. The players, posters, cards, radio rooms, the switch between Listen and Watch, the sign-in pictures and the app's icons keep their colours. Black sheets and menus have a thin edge of light. The desktop has no such key and falls back to its own background when settings are copied.
- **AI overview.** The owner's account is given "Ask" where others get a summary. Riff now shows the summary YouTube gives everyone (asked for without the account) and otherwise offers one: a tap puts "Summarize the video" to YouTube's AI (`get_panel`). Below it, "Ask a question" opens a sheet for any question. Nothing is asked before a tap. How the question is packed (`askToken`) was learnt from Morphe's Ask patch (GPLv3, credited in the code). Signed out YouTube refuses questions, so only the public summary shows.
- **Fit.** "Start with the screen filled" stays off by default and has a new key, so what a test phone had stored no longer counts.
- **Live chat.** The box to write in was hidden unless YouTube's answer brought the code for sending, which it does not always do. Riff now puts that code together itself (`chatParams`, channel and video), and says why when YouTube says that the chat is closed to the account. Full screen has a chat button and shows the chat beside the picture.
- **You:** settings is a round button beside the switch to Listen.

*Tests:* 455 for Watch, Jellyfin, Listen's pages, settings, the players and the session; Riff Lite compiles; static checks clean. Seen on the emulator signed out (API 31): Watch's pages, menu, live chat upright and in full screen, the public overview; Listen's Home, Podcasts, Radio, Library, Search, Settings and a playlist.

*Not seen:* writing in a live chat and asking YouTube's AI, which need an account (tested with made-up answers only); Radio's last greys, changed after the last look.

**24 December, evening: the owner's 21 points after test build 7.**

- **Seek bar:** near where the video plays, the line snaps back to it with a tick in the hand (`SeekSnap`, 3 % of the line, a quarter more to leave), in the page, in full screen and while sliding over the picture. YouTube's own way is described in [its patent](https://patents.google.com/patent/US10976913B2/en).
- **Quality.** Two causes. The library measures a size by its height, so "1080p" of a tall video was 606 × 1080; its short side now counts (`wishedPictures`). And Listen's low song quality or data saver capped Watch's pictures at 360p (`ownPicture`). A chosen quality is now held, not lowered by the player.
- **Shorts** keep their whole picture, above the seek line, over black. The next three are looked up ahead, the first ones already once Home rests, and a Short begins where the finger lets go. Dislikes are shown.
- **Comments** push the picture up instead of covering it, for Shorts and upright full screen. They are pages beside each other: Top, Topics, Newest, Hype; the card on the page can be swiped the same way.
- **Topics** come from YouTube's phone apps only: asked without an account, with the token that opens the comments (`WatchExtras.topics`). A video without topics has no such page.
- **Hype** is drawn by Riff from YouTube's own panel. Its button sends only a command of YouTube's that names hype itself (`hypeCommand`); without one, Riff opens YouTube.
- **Like animations:** the video's own one (a ball, a clapperboard) where YouTube names one, played by Lottie (new library, full Riff only).
- **AI overview** is a button behind the likes; its sheet holds the summary and the questions.
- **Player:** speeds up to 8×; holding shows "2×" and drawing down keeps it; a cross clears the controls; a smaller skip button.
- **Home:** a preview goes on through scrolling while half of its card is in sight. Watched videos are no longer dimmed by default.
- **Subs:** YouTube's website sends no posts in this list, so the Posts pages of the twelve channels that were active last are read and put in by age; "Posts" is a filter.
- **Settings:** glass as in Listen. The page itself stays `#000000`; the glass reads a faint light that is not drawn on the page (`SettingsGlass`). The switch between the two settings pages is gone from both.
- **You** is laid out as YouTube's: accounts, search and settings on top, the profile with two buttons, History as a row, then the library with its order, filters and stacked pictures. Left out: creating, Premium benefits, badges, clips and the Recap card.
- **Search:** clearing the field crashed when the same words had been kept twice.

*Found while looking:* a video or Short whose stream was already at hand could begin paused, because the pause for the one before travelled a slower way than the new request and came after it. The gateway now plays once the request was taken. A short flick in Shorts could fall back; a Short gives way after an eighth of its height. Holding for 2× clears the controls, which used to cover the words. Watch's sliders are blue, no longer Listen's pink. With a hardware keyboard, a search could crash the app when the focus went to the field in the same frame as its words changed; Watch's search now uses Compose's newer text field. Listen's search still has the older one.

*Tests:* 502 for Watch, Jellyfin, Listen's pages, settings, the players and the session; Riff Lite compiles; static checks clean. Seen on the emulator signed out (API 31): every point that needs no account, among them 1920 × 1080 shown by the player, snapping from both sides, holding and keeping 2×, comments beside and under the picture, topics and hype, posts in Subs, a preview that goes on while Home moves, both settings pages. A Short began 1.8 to 2.3 seconds after the flick there, on an emulator that draws slowly; not measured on a phone.

*Not seen:* giving hype, posts and "View channel" of an account, and the account's name, which need an account; how the like animations feel; how fast Shorts begin on a phone.

**Still open.** The Riff island (set aside by the owner, 23 December: [assessment](riff-island-assessment-2026-12-23.md)); measuring on slower phones and the Baseline Profile; account changes tried by the owner; the `models-1` release; then the full check, the emulator lanes (API 30, 31, 33, 36), the upgrades from 0.50.1 and from Lite to the full Riff, licences and release notes. By the owner's word (23 December) no full check runs before every feature is final.
