# Riff 1.0: draft texts

**Drafts by Claude, 24 December 2026. Nothing here is approved or published.** The wording is the owner's to change. File sizes, checksums, test results and the version code are added when the release candidate is built.

## 1. Release notes

### Riff 1.0.0 and Riff Lite 1.0.0

Android 11 or later, 64-bit ARM phones. Both update 0.50.1 in place: downloads, the queue, history, pins, settings and widgets stay.

**New names.** Riff is now **Riff Lite**. Riff+ is now **Riff**. Everything you have stays. New features come to Riff; Riff Lite keeps getting fixes.

**New in Riff**

- **Watch: Now with YouTube.** Home, Shorts, subscriptions, search, channels, playlists and history, without an account or with yours. One button on Home changes between Listen and Watch.
- **The player.** Up to 4K, captions, chapters, preview pictures while you drag, playing on with the screen off or in a small window, and double tap to skip. Turn the phone for full screen.
- **Skipping parts.** Sponsors and other marked parts are skipped, or get a Skip button, as you choose for each kind.
- **Downloads.** Keep videos on the phone and watch them without internet.
- **Your own Jellyfin server.** Its music is in Listen, its films, shows and live TV are in Watch. Administrators can manage the server too. To connect it: Settings, Library & privacy, Jellyfin.
- **Smart playlists** that fill themselves by rules, and a copy of any playlist from its link, saved to your own account.
- **A smaller download.** Sing fetches its model the first time you use it.

**Better in both**

- Search puts the song you asked for on top.
- A lighter look for phones with 4 GB of memory or less, chosen by itself. You can change it in Settings, Look & feel, Visual effects.
- Jumping far ahead in something long no longer stalls.

**Known limits**

- The first song after Riff has been opened can take a second longer to start now and then. *(For the owner: repaired in the second rc1; leave out once your phone confirms it.)*
- Watch depends on YouTube. When YouTube changes something, a part of it can stop working until an update.
- Jellyfin needs a server with version 10.10 or newer.
- Not tried on phones with little memory yet. *(For the owner: leave out, or replace once tried.)*

> The owner chose on 27 December to have liking, commenting, subscribing, saving and live chat on in the release. The first real use of each is still the owner's.

## 2. Credits

In `NOTICE.md` since 27 December, with the licences looked up: SponsorBlock and DeArrow, Return YouTube Dislike, AiSList, Morphe Patches, and why Jellyfin is named. The app names the first three where they are switched on. `docs/privacy.md` tells what each of them is asked.

## 3. Features page

To replace "Editions" in `features.md`, and to add the section after it.

### Editions

Both editions are free and share one package, version and signing key, so installing one replaces the other and keeps the library.

- **Riff** has everything: Listen, Watch, Jellyfin, Automix, Sing, the equalizer and the rest of what Riff+ had.
- **Riff Lite** is the small one, for music, podcasts and radio.

### Watch

- **Home** follows your account, or subjects you pick when you are signed out. It can hide Shorts, live streams, endless mixes and channels.
- **A video's page** has the description, comments with their replies, chapters, live chat and what comes next. Pull the video down and it plays on in a bar.
- **Full screen** has its comments beside the video. Slide on the left for brightness, on the right for volume, and sideways to move through the video.
- **Lists.** Playlists play in order or shuffled, and the list stays at hand under the video. Autoplay, off at first, names the next video eight seconds before it starts.
- **History** stands by day, can be searched, and can be paused.
- **Private mode** keeps nothing.
- **The player's tools.** Loop a part, step by frame, bookmarks with notes, clips and GIFs, mirror, turn and zoom, colours, sound only, and what each channel remembers.
- **Captions** in two languages, a transcript that can be searched, and the look you like.
- **Subscriptions** in groups with a bell for each channel, and videos that download by themselves.
- **Playlists** that fill themselves, copies and merges, and a queue that can be dragged and saved.
- **Listen and Watch together.** Play a music video in Listen, watch a song's video, and one place for podcasts.
- **Outside the app.** Widgets, a tile, shortcuts on the icon, keyboard and gamepad, two panes on tablets, the sound of videos in Android Auto.
- **Yours.** Lock Watch, kids mode, time limits, statistics, data used, a simple mode, options for colours and screen readers, and Year in Watch.
