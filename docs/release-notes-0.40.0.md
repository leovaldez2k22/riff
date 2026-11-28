# Riff 0.40.0 (version code 37)

**Android 11 or later** (new: 0.30.0 needed Android 12), 64-bit ARM phones. Both editions use the same certificate as 0.20.0 to 0.30.0 (SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`), so either **updates 0.30.0 in place**: downloads, the queue, history and settings are kept. As in 0.30.0, Riff is the lighter everyday player and Riff+ adds Automix, the equalizer, Sing and the features under **New in Riff+**; installing one replaces the other, and Settings → About offers the other edition at the same version.

## Riff for Windows (first release)

Riff now has a desktop app for **Windows 10 (22H2) or Windows 11**, 64-bit. Download `Riff-0.40.0.msi` from this release and open it. It installs for your Windows account only and keeps its data in `%LOCALAPPDATA%\Riff\stable\`.

**The installer is not signed**, so Windows shows a blue **Windows protected your PC** box the first time. Choose **More info**, then **Run anyway**. Check the file against `SHA256SUMS.txt` first if you want to be sure it is the one published here.

It has Home, Search, Library, Radio, Podcasts, Encore, the full player, the queue and Settings in Riff's glass look, signed out or with one or more YouTube Music accounts. It also has crossfade and Automix, the equalizer, word-synced lyrics with translations, live stations, downloads with lyrics search and M4A export, and Wi-Fi sync with the phone (below).

**No automatic updates yet.** Riff for Windows does not update itself in 0.40.0: download the next version from GitHub Releases when it comes out.

## Wi-Fi sync and remote control with Riff for Windows

**Settings → Devices → Wi-Fi sync** finds Riff for Windows on the same Wi-Fi and pairs with it once, using the code the laptop shows. **Connect by address** reaches a laptop the phone cannot find by itself. Everything goes straight between your devices, encrypted with a key made at pairing: no server, no cloud account and no outside service.

**Keeping in step.** Riff's own history, playlists, saved lists and Never play stay the same on both. YouTube Music account data already syncs through the account and is not part of this.

**Handoff and remote control.** Move what is playing from one device to the other and carry on where it was. While linked, the phone shows what the laptop is playing and controls it: play, pause, skip, seek, the queue, the sleep timer, and sending songs, albums and playlists to it. Riff for Windows can likewise watch and edit the phone's queue.

## Storage and cache (cache reduction plan, 22 November 2026)

**Storage page.** Settings → Downloads and data → **Storage** shows how much space downloads, the playback cache, Sing instrumentals (Riff+), lyrics, artwork and other cached files take, with a clear for each that asks first. **Clear songs not played in…** removes cached songs not played for 7, 14 or 30 days and shows what each choice frees first.

**The cache keeps what you play.** Cached songs not played for 30 days are removed once a day (14, 60 or 90 days, or Never, on the Storage page). A song skipped before you heard it loses what it loaded, and audio loaded but never heard goes after three days. A song you download, block or no longer stream at that quality leaves the cache, and signing out or Delete local data removes that account's cached songs. When space is short, the songs you play most go last.

**Mobile data.** As in 0.30.0, songs load whole ahead on Wi-Fi and on mobile data alike, and **Data saver** keeps Riff to one minute ahead. Long mixes and episodes no longer stop loading at 15 minutes: the rest is saved to the cache on disk as they play, so jumping near the end is instant.

**Artwork** is kept up to 100 MB.

## The look (Kyant glass, Batch F, and misc M2)

**Eight Settings sections.** Settings now groups controls into eight tiles in four even rows (Sound, Playback, Devices, Look & feel, Lyrics, Downloads & data, Library & privacy, and About), moving blends and silence skipping into Playback and Wi-Fi sync and Bluetooth resume into Devices.

**Liquid glass.** Every glass surface now uses Kyant's Backdrop: switches and sliders are liquid glass, the bottom tabs' selection is a glass pill that bends the bar's edges, and menus, dialogs, sheets, the selection bar and notices are glass too. Edges keep a slight colour fringe, and bend and frost follow Look & feel. Heat and battery saver no longer turn the glass down.

**Background.** Settings → Look & feel → Background: **Artwork wash** (the playing song's colours over the whole app), **Dark glow** (as before, and still the default) or **Gradient**, with nine to choose from. The names match Riff for Windows.

**Fewer words.** Long explanations under settings and on pages are gone; a screen says what a thing is and what happened. Privacy notices stay, as one short line each.

## Android 11

Riff and Riff+ now install on Android 11. A few things are simpler there, because Android 11 lacks what they need: the glass is drawn solid (it cannot blur), the launch screen does not take the icon you picked, widgets' progress bars keep their default colour, and Bluetooth resume notices a phone call only when the headphones come back. HTTP/3 streaming needs Android 12 or later; Android 11 uses the usual connection.

## Playing and the queue

- The queue shows the time left, says "About" when a song's length is missing, and says when autoplay is on. **Refresh** replaces only what autoplay added.
- **Add to queue** on a song already queued moves it to play next.
- The seek bar shows how much is loaded, and the lyric line at that point while you drag.
- The player no longer shows a "NOW PLAYING" heading.
- Pull down at the top of Home to refresh. Offline, Home offers **Go to Downloads**.
- Playing from a long list starts the song you tapped first, then adds the rest.
- With crossfade off, the next song's start is loaded ahead on Wi-Fi and mobile data (when Data saver is off), so songs follow on without a gap.
- A stream server that refuses is avoided for 30 minutes.
- **Songs start sooner.** A tapped song starts playing with less waiting: the queue is handed over directly, the stream is looked up while the queue switches, the audio path stays ready between songs, the stream servers are contacted early, and slower start-up work waits until it is needed. Where the phone supports it, songs stream over HTTP/3, falling back to the usual connection otherwise.

## New in Riff+

- **Night mode** (Settings → Sound, and the player's sound sheet): evens out loud and quiet parts for late listening or noisy rooms, at Light, Medium or Strong. Off while casting.
- **Vocal clarity:** lifts the voice above the band, from Sing's separated vocals on songs prepared for Sing and with a presence boost on others.
- **Sleep queue** (in the sleep timer): starts a queue of calm songs and fades out at a natural break.
- **Ringtones and clips:** Set as ringtone starts the part on the chorus, picks it on a waveform, can fade it in and out, and **Save clip** keeps the part as a file without setting it.
- **16 colours and 16 icon designs.** Eight new colours (Crimson, Orange, Lime, Mint, Sky, Indigo, Magenta and Gold), **Match artwork** (the app takes the playing song's colour) and **Custom** (any colour; the icon takes the nearest of the 16). Four new icon styles (Outline, Light tile, Duo and Ink) and nine tiles (Split, Horizon, Deep, Pastel, Stripes, Dots, Duotone, Corner and Ring).
- **Sounds like this** (song menu): a queue of songs on the phone that sound like this one, from a small sound model that also tags each song's mood and energy for the sleep queue.
- **3D sound** (headphones): places the voice in front and widens the band around it. Off on speakers.
- **Running mode** (Settings → Playback): matches songs to your running pace from the phone's step counter, nudging their speed without changing the pitch. It asks for the Physical activity permission when first turned on.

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

- **Set as ringtone** works for every download again. Most downloads are Opus, which Android would not accept as a ringtone in its WebM wrapper; Riff now saves them as Ogg, with no change in quality, and says why when it cannot set a ringtone instead of always blaming the free space.
- An outside survey of the app's code found 1 critical, 16 high, 27 medium and 18 low problems; each was confirmed and fixed with a test, or marked as not a bug ([misc fixes, M3](misc-fixes-0.40.0-2026-11-20.md)).
- Lyric offsets, partly loaded collections, Sing and Cast, and several stalls in queues and the offline store (Batches A to E).

## Known limits

- **Wi-Fi sync and remote control need Riff for Windows**, and were tested live between a phone and a laptop on 24 November 2026 (pairing, moving playback, remote control and lyrics). Forgetting and re-pairing, backup and restore, and phone hotspots were not checked for this release.
- **Running mode has not been tried on a real run.** It was built and tested on the PC, and needs the Physical activity permission.
- **Not yet tried on a phone:** Riff opening again by itself after an in-app update. If Android does not allow it, the **Update installed** notification opens Riff.
- **Android 11 has been tested on emulators only** (Riff on Android 11, 12, 13 and 16; Riff+ on Android 11 and 16); no Android 11 phone was available. Cast and Bluetooth call detection on Android 11 are untried.
- **Riff+ is much larger than Riff** (about 129 MiB against 10 MiB), because it bundles Sing's, Automix's and the sound-tagging models and the headphone profiles.
- **Riff for Windows, not yet checked:** installing on a fresh PC or on Windows 10, "Open with Riff" for audio files, a screen reader (NVDA), and some screen and listening checks of the full app. Premium-quality audio is never picked, on the phone too, and after switching accounts the player may ask to connect the account again; Retry plays the song.
- The limits listed for [0.30.0](release-notes-0.30.0.md) still apply; what was Settings → Downloads is now **Downloads and data**.

## Candidate

Built on 28 November 2026 (rc2) from commit c41d00c4 on branch `phone-0.40.0-rc2` in a clean worktree with `scripts/build-release-candidate.ps1 -Offline`. That branch merges the desktop work (`desktop/foundation`, merge 2029e330) and fixes the flaky search-history test. Unit tests, release lint, both release builds and their content checks passed. The PR lane passed on the same code (`pr-20261128T122807Z`, run before the test fix was committed) and on the merge alone (`pr-rc2-0.40.0-20261128T1631`). Signed with the certificate above. This replaces the 26 November candidate from aec48cc5, which kept Wi-Fi sync hidden. The Windows installer was built on 28 November 2026 from 3795d170 on the same branch with `:desktop:packageRiffMsi` (desktop lane and package audit passed); the commits after c41d00c4 change only the desktop app and documents, never the phone app. The source archive is made from the tagged release commit.

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.40.0.apk` (Riff) | `com.musicglass.personal`, 0.40.0 (37) | 10,869,348 bytes (10.4 MiB) | `11a4a257c73e29dadde180820f8fc57e12e1a4aca61a033d9101e717a126ab12` |
| `riff-plus-0.40.0.apk` (Riff+) | `com.musicglass.personal`, 0.40.0 (37) | 135,052,634 bytes (128.8 MiB) | `0c8ea766db4d851d0dbc4873cdc8853cd549b1e46ac29fe5809bbf99afdfefd7` |
| `Riff-0.40.0.msi` (Riff for Windows, unsigned) | Riff 0.40.0, per-user MSI, Windows 10 22H2 / 11 x64 | 287,835,526 bytes (274.5 MiB) | `418694b9c4a5970b72f571148630749839954f49950f934909c587c904e57aa0` |
| `riff-0.40.0-source.zip` | the corresponding source, as tagged `v0.40.0` | | in `SHA256SUMS.txt` (the archive holds these notes, so it cannot list itself) |

## Verifying a package

Check the files against `SHA256SUMS.txt`, and the APK's certificate with `apksigner verify --print-certs` against the value above. The source archive builds with the commands in the [README](../README.md).
