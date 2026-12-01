# Riff 0.45.0 (version code 38)

**Android 11 or later**, 64-bit ARM phones, and **Riff for Windows** on Windows 10 (22H2) or Windows 11, 64-bit. Both phone editions use the same certificate as 0.20.0 to 0.40.0 (SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`), so either **updates 0.40.0 in place**: downloads, the queue, history and settings are kept. Riff for Windows installs over 0.40.0 and keeps its data in `%LOCALAPPDATA%\Riff\stable\`; the app itself now goes into `%LOCALAPPDATA%\Riff App`.

**Riff for Windows: install 0.45.0 over 0.40.0, do not uninstall 0.40.0 first.** The 0.40.0 installer deletes Riff's library, downloads, sign-in and settings when it is uninstalled. Installing 0.45.0 over it keeps them, and 0.45.0 no longer deletes them on uninstall or update.

**Update the phone and the PC together.** Wi-Fi sync in 0.45.0 refuses a playlist that may have been cut short on the way (see Fixes), and only 0.45.0 says when a playlist arrived whole. Between 0.45.0 and 0.40.0, long playlists may stop syncing until both are updated.

## Wi-Fi sync: one tap to pair

- **One-tap pairing.** In Settings → Devices, tap your PC. Both screens show the same 4-digit check code; click **Allow** on the PC. There is no 8-digit code to type any more.
- **Scan to pair.** Riff for Windows shows a QR code the phone can scan to pair.
- **Connect by address** uses the same one-tap pairing.
- **Phone hotspots.** A PC on the phone's hotspot reconnects by itself after the hotspot restarts.
- **Pinned covers.** Speed Dial songs pinned on the phone keep their pictures on Riff for Windows.
- Sync is steadier: it keeps every change it acknowledges, handles a laptop that drops off the network, retries with more than one laptop, and the phone and the PC now file a signed-in account's data under the same account.

## Smoother and faster

**On the phone (Riff and Riff+):** faster scrolling, smoother player transitions, a lighter lyrics blur at 120 Hz and quicker artwork thumbnails across Home and Library. In Riff+: faster cold starts, smooth dragging on the custom colour wheel, less memory while Sing is off, and lighter Night mode and 3D sound.

**On Windows:** Riff opens faster, the full player opens without a pause the first time, scrolling with the mouse wheel is smoother, text is sharper, and the app is about 87 MB smaller on disk. **Glass quality** (Settings → Look & feel → Glass) is back: **Full**, **Frost** or **Solid**, for slower PCs.

## The look

- **Start-up animation.** The opening wave now matches the icon design and colour you picked, on the phone and on Windows, including custom colours.
- Riff for Windows: dialogs use the current background, playlist rows are tidier, settings and sliders are cleaner, album pages show the album artist, and artwork is sharper.
- Dragging a song in the Windows queue scrolls the list when you reach its top or bottom edge.

## New defaults

These apply to new installs, and to anyone who never changed the setting:

- **Lyrics timing starts at +0.2 s**, on the phone and on Windows: each line lights up 0.2 s before its time in the lyrics, which matches the singing better. The lyrics timing control still moves them for any song, and **Reset** returns to +0.2 s. Songs whose timing you set yourself keep it.
- **Songs stream at High quality** on Wi-Fi and mobile data (it was Medium). **Data saver** still keeps it low.
- **Skip silence** at the end of songs, and in every gap, is on.
- **Resume on Bluetooth** and **Pause on mute** are on.
- **Haptics** are Strong.
- Downloads may use up to **8 GB** (it was 4 GB on the phone and 2 GB on Windows).

## Fixes

- **Long playlists are never cut short by Wi-Fi sync.** A playlist too large to send in one go (over 5,000 songs, or about 700 KB) was cut to fit, and the other device then replaced its copy with the shorter one, losing the rest. Now each device keeps its own copy of such a playlist instead.
- **An interrupted backup keeps a good copy.** If the phone was switched off, ran out of space or closed Riff while the automatic backup was being written, the backup could be left empty. Riff now writes the new backup in full before replacing the old one, so there is always a complete copy to restore.
- **Updating or uninstalling Riff for Windows keeps your data.** The installer removed its whole folder on uninstall, and Riff's data was inside it, so updating from 0.40.0 or uninstalling deleted the library, downloads, sign-in and settings. The app now installs in its own folder, and updating from 0.40.0 leaves the data alone.
- **QR pairing works on PCs with VirtualBox, VMware, Hyper-V or a VPN.** The QR code named the first address Windows listed, which could be a virtual adapter the phone can't reach. It now names the Wi-Fi or Ethernet address.
- **Riff for Windows plays even when it can't watch your audio devices.** If Windows would not let Riff watch for headphones being plugged in or removed, songs failed to load and switching output failed. Riff now plays as usual, says it can't watch the devices, and tries again the next time you play.
- The player's indicators, restarting a download, and the pairing code are fixed.
- Encore mixes respect Never play straight away, Encore's quick estimates match the summary, M4A export is offered only where it works, and an update in progress is picked up correctly after Riff restarts.
- Riff for Windows: the library refreshes only what changed, a burst of song requests no longer stops the player, a scan of your music folders survives a crash, and a failed setting can be retried.
- Cast is checked from the right place at start-up on the phone.

## Known limits

- **Tested on Android 11 and Android 16 emulators only** for 0.45.0 (both editions); Android 12 to 15 were not run this time, though Riff 0.40.0 passed on Android 12 and 13.
- **The 8-hour playback test on Windows was not repeated** for 0.45.0. It passed on 28 November 2026 for 0.40.0; since then the audio engine itself has not changed, but the code that feeds it songs and the default quality (now High) have.
- **Very long playlists (over 5,000 songs, or about 700 KB) don't sync** between the phone and the PC; each keeps its own copy.
- **Sleep timer and the widget's Pause act on the phone, not the Cast device**, while casting.
- **Riff for Windows:** the installer is still **not signed** (Windows shows **Windows protected your PC**: choose **More info**, then **Run anyway**), and it still does not update itself; download new versions from GitHub Releases. Not checked: a clean-PC or Windows 10 install, "Open with Riff", and a screen reader. Premium-quality audio is never picked, on the phone too.
- The limits listed for [0.40.0](release-notes-0.40.0.md) still apply, except where this list changes them.

## Candidate

Built on 1 December 2026 in a clean checkout. The phone apps are from commit `81ae3627` (branch `phone-0.45.0-rc1`). Riff for Windows and the source are from `75da2a91` (branch `phone-0.45.0-rc3`, tag `v0.45.0`), which adds two Windows fixes: the pairing QR code names the PC's Wi-Fi or Ethernet address, not a virtual adapter's (5f4484d5), and the installer no longer deletes Riff's data on update or uninstall (75da2a91). The Windows installer was withdrawn on 1 December and replaced with this one; it was tested on a Windows 11 PC by installing 0.40.0, updating to it (the data was kept) and uninstalling it (the data was kept). The phone apps' code is the same in both commits. Checks that passed on that commit or just before it:

- PR lane, both editions: PASS_LOCAL on `81ae3627`.
- Emulator lanes: Riff and Riff+ on Android 11 (API 30) and Android 16 (API 36). Riff on Android 16 failed once on a leftover temporary file in the export/import test and passed when run again.
- Desktop lane PASS_LOCAL on `5f4484d5`: 2,022 tests, no failures. `75da2a91` changes only the installer's settings, checked by the update and uninstall test above and the package audit.
- The release build's own unit tests and lint for both editions, the release-content check, the pinned certificate, and the Windows package audit (8 native libraries, no test files). Riff for Windows uses Satoshi.

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.45.0.apk` (Riff) | `com.musicglass.personal`, 0.45.0 (38) | 10.4 MiB | `08649aee301eedef7f340bee99d92825aa5548b9dc7d2eb01bf0d6b1f85f30ea` |
| `riff-plus-0.45.0.apk` (Riff+) | `com.musicglass.personal`, 0.45.0 (38) | 128.8 MiB | `26dde12efed647d390bd15e1ad796f37260b358c43dc371f7cb97f32ae9de9b0` |
| `Riff-0.45.0.msi` (Riff for Windows, unsigned) | Riff 0.45.0, per-user MSI, Windows 10 22H2 / 11 x64 | 225.9 MiB | `8704ffe55ea4869e57f619748c710f65159b92d4052df3046ec6fcbdffc3e4fa` |
| `riff-0.45.0-source.zip` | the corresponding source, as tagged `v0.45.0` | 105.5 MiB | `ad672fffc51fdf36b0f03ac08a1db317d9f50c7f9dec20cc452debd0f81f39fa` |

## Verifying a package

Check the files against `SHA256SUMS.txt`, and the APK's certificate with `apksigner verify --print-certs` against the value above. The source archive builds with the commands in the [README](../README.md).
