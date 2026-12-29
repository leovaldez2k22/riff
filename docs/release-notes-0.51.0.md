# Riff for Windows 0.51.0

Part of the [1.0.0 release](release-notes-1.0.0.md), December 2026. Windows 10 (22H2) or Windows 11, 64-bit. The installer, `Riff-0.51.0.msi`, is not signed, so Windows shows "Windows protected your PC": choose **More info**, then **Run anyway**. It installs over 0.50.0 and 0.50.1. Songs, playlists, history, downloads and settings stay in `%LOCALAPPDATA%\Riff\stable\`.

**Coming from 0.50.1 or older:** those versions never look for updates, so this one has to be downloaded by hand. From 0.51.0 on, Riff tells you about new versions itself.

## New

- **Music videos.** **Watch video** in a song's menu plays its official video with the picture. **Play as a song** goes back.
- **Your own Jellyfin server.** Its albums, artists, playlists, songs and lyrics, beside YouTube Music or in a queue of their own (**Settings → Library & privacy → Jellyfin**). Films, TV and offline copies of a server's songs are not in Riff for Windows.
- **Playlists from a link.** Paste the link of a YouTube playlist, untick what you do not want and save your own copy (**Library → Import playlist**).
- **Search** shows every song with the title you typed, those by artists you play first.
- **Smart playlists** can also ask for an artist, the years of a song and its mood.
- **One box for everything:** Ctrl+K finds songs, pages and actions.
- **Undo** brings back a queue that was replaced. **Play next** works the same everywhere.
- **Podcasts and radio:** follow shows and see all their episodes; listen to radio stations from around the world.
- **Song family** shows a song's covers and samples. **Encore** can show your year in pictures, and history is kept for good.
- **News about new versions:** a pop-up once a day at most, with **Download**, **Later** and **Skip this version**. Download opens the release page; you run the installer yourself. It can be turned off under **Settings → About**.

## Home and looks

- The place beside **Speed dial** shows starter cards until your own mixes are ready. Speed dial fills its three pages from YouTube, your recent plays and the charts.
- A new install opens with the **Nightshade** gradient (**Settings → Look & feel → Background**). A background you already have stays.
- The app icon is Riff's two waves only; the small plus is gone from all sixteen designs.

## Smaller and quicker

- Local albums with several discs play disc by disc.
- **Sing** fetches its 79 MB model the first time you use it. It is no longer in the installer.
- Pages are drawn with less work, and Settings, Radio and Podcasts open without the pause of the first visit.

## Fixed

- **The song, not the video's sound:** YouTube's charts name only music videos. Riff looks up the song itself for Speed dial, Recently played and the charts' songs, and remembers it on this PC; clearing the history clears the songs you played from it. Speed dial shows only what is known to be a song, except for cards you pinned yourself.
- Songs from Speed dial, the charts, a radio, an artist, a playlist or Liked songs no longer open as videos. Music videos still do, and **Watch video** shows any song's video.
- When YouTube ends your sign-in, songs go on playing signed out. Before, every song not yet on the PC failed with "Connect the source's Music account to play this track". Songs only an account can play still need you to reconnect.
- YouTube songs play signed out where YouTube blocks the shared IPv4 address of an internet provider ("Sign in to confirm that you're not a bot").
- Live radio opens signed out, and a station or song that cannot open leaves silence instead of the last song under a new name.
- Going full screen in a video could close Riff.
- Automix, Skip silence and other rows of buttons could stop following the click.
- The Wi-Fi sync QR code failed to open in the installed app.
- Wi-Fi sync could leave out a playlist made or removed on the PC at the moment the phone sent its changes, until something else changed.
- Encore counts signed-in listening beside local files, and follows a change of account.
- Many problems with playback, downloads, search and local music, from a list of 139.
- **Found by using the whole app for a night (28 December):**
  - A song from an artist's page or a playlist could show its name while the song before it went on playing, or not start at all. Play now asks for the song on the page.
  - When a song or station cannot be played, Riff says so in plain words every time. If YouTube refuses, Riff no longer asks it over and over.
  - A second song picked quickly after a slow first one no longer waits half a minute.
  - **Autoplay and stations play the song, not a fan's upload.** YouTube's radio also names lyric videos and the like; Riff now plays the real recording instead.
  - **Watch video** shows the video of the song you chose. For a video with the song's own name, Riff skipped to the next song. The menu in the bar offers it too.
  - Play counts of a billion and more are shown and compared, on every page in the same words.
  - **Tell YouTube what I play** works: songs played in Riff now really count in the account's YouTube Music history.
  - If YouTube refuses a song that Autoplay picked, the next one plays instead of silence. Songs you chose yourself are never skipped.
  - A song that takes long to start says **Loading…**, and messages of two lines stay long enough to read.
  - Space and Escape work in the podcast and radio players; before, they went to the page behind.
  - Hints no longer stay on the screen after the pointer has left.
  - In a small window, the player's menu scrolls to its last rows, sharing lyrics keeps its **Send** button, and the podcast player's bottom row is no longer cut off.
  - Sound moods can be switched off again, which brings back the sound you had before, boost level included.
  - A podcast opens on its own page from Search too, and Back returns to where you were.
  - Encore's week shows its covers, **You played X** shows the right cover, and History counts the time you really listened.
  - Wi-Fi sync no longer offers the address of a VPN to phones.
  - Diagnostics reads the sound facts as soon as it opens and names the last failure.
  - **Reconnect** keeps the music: the song goes on where it was. Before, it stopped, and Play did nothing until another song was picked.
  - Playlists you make on this PC while signed in can be renamed, deleted and put in order.
  - An artist opened from the Library opens the artist's own page.
  - Of several videos for a song, **Watch video** takes the artist's own, not a cover of the same name.
  - Encore says only what is true: the biggest day is the biggest of the whole period, no streak is made up, the calendar follows the period, and a cover's close-up plays and opens the right song and album.
  - **See all** beside Moods & genres in Search shows them all; before, it opened an empty page.
  - Between two lines of lyrics, the line just sung no longer goes dark.
  - The Library's letters all stand above the player bar.
  - Library's list shows Liked songs once, and many smaller words, colours and places.

## Known limits

- **Intel graphics:** coloured blocks can still appear for a moment behind the cover, rarely.
- Laptops with two graphics cards use the one Windows picks.
- **YouTube can refuse songs for a while** on an address many people share, such as a VPN's ("Sign in to confirm you're not a bot"). Riff says so; downloads and songs already on the PC still play.

## Checks

Built on 29 December 2026 from `e4ce8478`. Only Android's crossing between Listen and Watch and its backup on the phone changed after it. It replaces the candidates of 27 and 28 December.

| File | Size | SHA-256 |
|---|---:|---|
| `Riff-0.51.0.msi` (unsigned) | 110.30 MiB (`115,659,024 B`) | `4f99afa62d82ab2ba7507fea67357eb4017ebdd5e9ba1e50778264e84141eb74` |

- **Last fixes, 29 December:** when YouTube refuses a song, the reason stays on screen instead of giving way to "No more playable recommendations right now"; and lists of the account's library that were still blank fill at once when a second load takes over.

- **Windows tests:** all pass on `e4ce8478`, in GitHub's Desktop checks. The packaged app was started with a data folder of its own: Home filled, the sound worker was ready.
- **Carried over from the first candidate:** the sound, format and timed tests below. The sound code and the sound library have not changed since.
- **Sound:** `riff_audio.dll` is rebuilt so that it passes on the disc number. 17 samples decode bit for bit as with the 0.50.0 library, 34 native tests pass, and the disc number is read from MP3, FLAC and M4A.
- **Formats:** 12 of 13 tests pass. The last sample of the 13th was made with FFmpeg 9 on this laptop, whose reference ends 131 frames earlier; the old library gives the same result. HE-AAC samples were not available.
- **Timed tests:** all six pass (prepared Next at most 14 ms).
- **Package:** both audits, the QR test on the shrunk app, and an unpacking of the installer without installing it.
- **How the sound library was built:** Zig 0.15.2 with the pinned checksum; headers from FFmpeg commit `760d10603e`, fetched with git; link files made from the FFmpeg DLLs of 0.50.0, which are shipped unchanged. `riff_windows.dll` and `riff_webview.dll` are those of 0.50.0; their source has not changed.
- **Not done:** installing over 0.50.0 or 0.50.1, Windows 10, and the eight-hour sound run.
