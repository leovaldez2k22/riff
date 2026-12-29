# Riff 1.0.0, Riff Lite 1.0.0 and Riff for Windows 0.51.0

Riff plays videos now. **Watch** stands beside your music: all of YouTube, with your account or without one.

## Which file do I need?

| You have | Take | Size |
|---|---|---:|
| **Riff+** 0.50.1, or you want everything | `riff-plus-1.0.0.apk` (**Riff**) | 75.1 MiB |
| **Riff** 0.50.1, or you want music, podcasts and radio in a small app | `riff-1.0.0.apk` (**Riff Lite**) | 13.5 MiB |
| **Windows** 10 (22H2) or 11, 64-bit | `Riff-0.51.0.msi` (**Riff for Windows**) | 110.3 MiB |

**The names are new.** Riff+ is now **Riff**. The small Riff is now **Riff Lite**. The files keep their old names so that the update check in 0.50.1 finds them. New features come to Riff; Riff Lite keeps getting fixes.

Android 11 or later, on phones with a 64-bit ARM processor. Both apps install over 0.50.1 and keep downloads, the queue, history, pins, settings and widgets. You can change from one to the other at any time: they are the same app to Android, so installing one replaces the other.

## New in Riff

- **Watch.** Home, Shorts, subscriptions, search, channels, playlists and history. One button on Home changes between Listen and Watch.
- **The player.** Up to 4K, captions, chapters, preview pictures while you drag, playing on in a small window or with the screen off, and double tap to skip. Turn the phone for full screen.
- **Skipping parts.** Sponsors and other marked parts are skipped or get a Skip button, as you choose for each kind.
- **Downloads.** Keep videos on the phone and watch them without internet.
- **A Home you can shape.** Hide Shorts, live streams, endless mixes or single channels; private mode keeps nothing; kids mode, time limits and a lock are there if you want them.
- **Your own Jellyfin server.** Its music is in Listen, its films, shows and live TV are in Watch. To connect it: Settings → Library & privacy → Jellyfin.
- **Smart playlists** that fill themselves by your rules, and a copy of any playlist from its link, saved to your own account.
- **A smaller download.** Sing fetches its model the first time you use it.

## Better in both

- Search puts the song you asked for on top.
- Phones with 4 GB of memory or less get a lighter look by themselves. You can change it in Settings → Look & feel → Visual effects.
- Jumping far ahead in something long no longer stalls.

## Riff for Windows 0.51.0

Music videos with their picture, your own Jellyfin server's music, playlists from a link, smart playlists, radio from around the world, whole podcast shows, one Ctrl+K box for everything, and Undo for a replaced queue. From this version on, Riff tells you when there is a new one. The list of everything new and fixed is in the [notes for 0.51.0](https://github.com/leovaldez2k22/riff/blob/v1.0.0/docs/release-notes-0.51.0.md).

**0.50.1 and older never look for updates**, so this one has to be downloaded by hand. The installer is not signed, so Windows shows "Windows protected your PC": choose **More info**, then **Run anyway**. It installs over the older version and keeps your songs, playlists, history and settings.

## Known limits

- Watch depends on YouTube. When YouTube changes something, a part of it can stop working until an update.
- YouTube can refuse videos or songs for a while on an address many people share, such as a VPN's.
- Jellyfin needs a server with version 10.10 or newer.
- Riff 1.0.0 has not been tried on phones with little memory yet.
- Riff for Windows: with Intel graphics, coloured blocks can appear for a moment behind the cover, rarely.

## Check your download

Riff and Riff Lite carry the same signing certificate as every release since 0.20.0 (SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`).

| File | SHA-256 |
|---|---|
| `riff-plus-1.0.0.apk` | `613e60df32ebafe9ef4ff1fbc0c33d7f62ea85ad50eb219597919ad7c43d25e3` |
| `riff-1.0.0.apk` | `09aa259e9fd311150ceeef6ac1647880e2d2259b10d6e59c64fb5855a92eb922` |
| `Riff-0.51.0.msi` | `4f99afa62d82ab2ba7507fea67357eb4017ebdd5e9ba1e50778264e84141eb74` |

`SHA256SUMS.txt` has these and the one of the source archive.

Riff is free and open source (GPLv3). It is an independent project, not affiliated with Google or YouTube. Whose work it builds on is in [NOTICE.md](https://github.com/leovaldez2k22/riff/blob/v1.0.0/NOTICE.md); what leaves your phone, and to whom, is in [the privacy page](https://github.com/leovaldez2k22/riff/blob/v1.0.0/docs/privacy.md).
