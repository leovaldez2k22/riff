# Draft text for the desktop 0.40.0 release docs

Drafted night of 27–28 November 2026 for the owner to review. **Nothing here is applied yet.** `README.md`, `CHANGELOG.md` and `docs/privacy.md` also changed on `main` (the phone's 0.40.0), and `codex/desktop` has diverged from `main`, so these paragraphs go in after the merge (release checklist item 8). Each block names its target file and where it goes.

## CHANGELOG.md — new desktop section under the 0.40.0 entry

> ### Riff for Windows 0.40.0 (first release)
>
> - Riff for Windows 10 22H2 and Windows 11: Home, Search, Library, Radio, Podcasts, Encore, the full player, the queue and Settings, in Riff's glass look. Signed out, or signed in to one or more YouTube Music accounts.
> - Audio in its own worker process (FFmpeg decode, WASAPI shared output). Crossfade and Automix, the equalizer, speed and pitch. A pick of output device in Riff also becomes Windows' default, and Riff follows Windows.
> - Live stations play on their own route: Riff follows the station's live playlist. The dock and the full player read LIVE, a station cannot be saved on this PC, and seeking is ignored.
> - Save offline: downloads keep their lyrics without first being played. You can search those lyrics by phrase, and a download can be exported as a tagged M4A, with the lyrics if you want them.
> - Lyrics from the same sources as the phone, with word sweep, timing offset, romanisation, translations and share cards.
> - Wi-Fi sync with Riff on the phone: pairing, library and history sync, moving playback between devices, and the phone as a remote.
> - The audio worker gives back the Automix beat model's working memory after each analysis, so it stays under about 450 MB while playing streamed songs (it held about 1 GB before 28 November).
> - Known in 0.40.0:
>   - Premium audio (itags 774/141) is never chosen, because nothing records the account as Premium (owner, 27 November). The phone has the same gap.
>   - After switching accounts, the dock may ask to connect the source's Music account. Retry plays the song.
>   - Screen reader (NVDA) use is not tested.

## README.md — desktop line in the editions/downloads section

> **Riff for Windows** (0.40.0): the desktop app, for Windows 10 22H2 or later on x64. It installs per user from the MSI on the GitHub release and keeps its data in `%LOCALAPPDATA%\Riff\stable\`. It pairs with the phone over the same Wi-Fi; no cloud account is involved.

(The lane table's existing `Desktop | verify.py --lane desktop` row stays.)

## docs/desktop/capability-matrix.md — new row

> | Live stations (HLS, live-only route; owner 27 November 2026) | `$D/LiveHls.kt`, the worker's `riff-live:` ticket, `PlayerBar.kt`/`FullPlayer.kt` LIVE label, `SongActions.kt` (no local save) | `LiveHlsTest`, `LiveStationDisplayTest`; 1-hour live run in the app passed 27 November 2026 |

And add to the Tagged M4A export row's evidence: "Plain lyrics atom seen in an export, 27 November 2026 (night)".

## docs/privacy.md — Windows section, after "Windows explicit offline downloads"

> ### Windows live stations (27 November 2026)
>
> Playing a live station asks YouTube Music for the station's live playlist, the same way the phone does. Riff then fetches its segments from the provider's media hosts while the station plays. Nothing is saved on the PC beyond a small in-memory window, about 16 MB. Live stations are not recorded as downloads and cannot be exported.
>
> ### Windows downloaded lyrics search (27 November 2026)
>
> Downloads on the desktop always belong to the guest scope. Searching by lyrics therefore searches the downloaded lyrics whichever account is signed in. Nothing is sent anywhere; the search runs on the PC's own library database.

**Owner to confirm before applying:** the guest-scope lyrics search (a67d233e) can be reversed. If it is, drop the second privacy paragraph.
