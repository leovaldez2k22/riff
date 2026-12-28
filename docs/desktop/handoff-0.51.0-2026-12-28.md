# Handoff: Riff for Windows 0.51.0 (28 December 2026)

For whoever continues without the earlier conversation. Updated at 10:05 IST, after the second session of the day. What
0.51.0 contains is in the [release notes](../release-notes-0.51.0.md); this note says where things stand and what is
left. The owner said to conclude after this round; the GitHub release comes next, on their word.

## Where it stands

- **Folder and branch:** worktree `.claude/worktrees/desktop-0.51`, branch `feature/desktop-0.51`, HEAD `e2025964`
  (build `1cfa1f4a` and its papers commits). The branch exists only on this laptop: not pushed, merged or tagged.
- **Installed on the owner's laptop:** the build of `1cfa1f4a` (`desktop.jar` SHA-256 `28b67ce4…`). Signed in at 10:00;
  open on Home, paused on "Bindaas" at 2:20.
- **Released:** nothing. The latest Riff for Windows is 0.50.0.

| File | Size | SHA-256 |
|---|---:|---|
| `artifacts/release/0.51.0/Riff-0.51.0.msi` (git ignores this folder) | 115,642,640 B | `05679db197432d95762da4e8074ed423f3cd710ffd393bc915542bf75a2cba4f` |
| `app/desktop.jar` in it | 66,138,582 B | `28b67ce412b12e74d9afc1753318edba28a1fda0066a3cff0afe0662129f4e36` |

## What the owner asked for

On 28 December, just after midnight, the owner asked for an exhaustive check of the installed app: click and play through
everything on the dummy account they had signed in to, list what is wrong (also anything that looks off, loads slowly or
stutters), fix it in batches rather than one at a time, and repeat for about seven hours with the latest build installed
at the end. From about 07:40 the owner asked to continue the same process; this session ended at their word after the
round below.

## What changed since the 07:00 handoff

Six commits on top of `40112ced`:

- `e950052e` — **fifth round**: the batch 6 the night left uncommitted (Podcasts reachable from the rail after a show
  opened from Search; the show page's shared back arrow; episode menu rows with icons; no pitch note for podcasts; one
  Encore month is not a wall, its heading may take two lines; "Playlist updated" / "Playlist deleted"; no focus ring on
  Home at start).
- `e63c981d` — **Watch video**: a song from a mixed Search row has no length (`durationMs` 0, no facts). With no length
  the official match with the most views (`facts.number`) now plays: for Yellow by Coldplay the 4:33 video (1.4B views)
  instead of the 4:51 cover (1M views) that YouTube lists first among matches. Real Videos search checked first.
- `84dfeb4b` — **play counts of a billion**: YouTube's card count puts a non-breaking space before "plays"
  ("3.6bn\u00a0plays"); `inRiffCounts` only knew a plain space, so an artist's Top songs still said "3.3bn" and Home's
  Trending songs "3.6bn plays" (See all was right: it normalises first). The space is read as a space now.
- `1cfa1f4a` — **a playlist in the Library shows its count**: a playlist not on screen brings one preview track for its
  cover (`DesktopLibraryController`), and `playlistTiles` counted that track, so every playlist said "1 song"
  ("Encore top 25" has 24). It uses `trackCount`; test added in `WaveCHomeSearchLibraryTest`.
- `5f89e6ed`, `e2025964` — the papers: release notes Checks and the SBOM's 0.51.0 inventory name build `1cfa1f4a`, its
  hashes, 2,346 app tests; "the installed app in use" came off "Not done".

## Verified in the installed app today

- **Reconnect keeps the music playing**: one Reconnect at 07:52 restored sign-in while the song went on (0:06 → 0:16).
  The sign-in ended again about 09:56; Reconnect this time showed Google's password page (filled) and **Next** finished it.
- **Watch video on Yellow from Search**: the official 4:33 Coldplay video plays (official description; −4:20 at 0:13).
- **Play counts**: artist page Top songs "3.3B / 2.5B / 2.4B", See all "3.3B plays", Home "1.1B views", the Speed dial
  line "Coldplay · 2.5B plays".
- **One Undo after removing a download**: notice "Download removed  Undo"; Undo → "Download kept" and the song is back.
  (The notice lasts 6 s, shorter than a slow turn; scripted screen captures in the scratchpad's `shots/` caught it.)
- **Lyrics**: between two lines the line just sung stands as bright as its neighbours (measured 114 vs 112/116), +2
  dimmer (96), the rest 77–82.
- **A live station shows its listeners and room** both from the Radio page and re-opened from the player bar: "58/59
  tuned in · On air since October · Lofi & chill".
- **Queue**: "Up next" + "Autoplay goes on from here"; in a small window (820×560) four rows above the player, spacing
  even.
- **Encore close-up**: Play started the album's first song; Open album opened Parachutes. All time: "December 2026 was
  your biggest month" on two lines, the single "Dec" bar is a narrow bar.
- **Library**: the A–Z rail jumps to V (rail V lights, list at Vivek).
- **Start-up focus ring**: after launch Home has only the active pill; after Tab the ring appears on Podcasts.
- **Batch 6**: Podcasts rail reached Podcasts home after a Lex Fridman show opened from Search; show page back arrow;
  episode menu rows with icons (Sleep timer, Equalizer, Go to show); podcast speed window shows only the slider; notices
  "Playlist updated  Undo" (removing a song from a local playlist) and "Playlist deleted  Undo"; Library card "24 songs".

## Tests and package (final build)

- **Full suite, 28 December:** 2,346 tests, 0 failed, 4 skipped; `:desktop-data:test` 146 tests, 0 failed. One run had
  `ProviderLibraryHostTest.firstPageIsShownWhileContinuationLoadsAndSwitchCancelsItsCommit` time out at 20 s under the
  parallel run; alone it passed. The build before it: 2,345 tests green.
- **Package of `1cfa1f4a`:** both audits passed; installer hash above; `SHA256SUMS.txt` renewed.
- **Not run:** Windows 10, installing over 0.50.0, the eight-hour sound run, a real Jellyfin server, saving a playlist
  copy to a real account, the Automix recorded test, the phone's PR lane.

## What is left

- **Owner gates:** pushing, tagging, publishing and merging need the owner's yes each time; the owner said the GitHub
  release comes after this round. Then: merge with `feature/riff-1.0` and into `main`, the phone's PR lane, README
  links, one GitHub release together with Android 1.0. Installer must be named exactly `Riff-0.51.0.msi`, the release
  must not be a prerelease. Never delete or rename the `models-1` release: Sing downloads its model from it.
- **Open questions for the owner:** may Riff renew an ended YouTube sign-in quietly by itself? Should a refused song
  from the user's own queue be passed over too?
- **Already decided:** the current desktop design stays (no glass, no hover glow); Speed dial pages by its two buttons
  only; Riff island is set aside.
- **Another session's work:** the worktree `.claude/worktrees/riff-1.0` and its programs.

## State of the owner's PC

- Riff open, signed in, Home; the player paused on "Bindaas" (2:20/4:15) after the 09:56 relaunch.
- **Downloads:** 1 song — "Sparks" (Coldplay, Parachutes, 3.6 MB).
- **Local playlist "Encore top 25"** (made this session from Encore; 24 songs after one was removed).
- **Recent searches** now include "lex fridman", "yellow coldplay", "coldplay", "hymn for the weekend",
  "chinna chinna aasai".
- Today's plays joined the night's in real history, Speed dial and Encore (Encore: 5h 17 min this week).
- The night's five accidental clicks (all undone) and the data-before copy in the second temporary folder are as the
  07:00 handoff describes (if those folders still exist).

## Found and left as they are

- The YouTube sign-in ended about every two hours (07:15, 09:56); Reconnect brought it back each time — the second time
  through Google's password page, prefilled.
- For a Search "All" row named "Coldplay – Yellow (Official Video)" (video id `yKNxeF4KMsY`, shown as a song),
  **Watch video** finds no official match: its title has the artist in front and "(Official Video)" behind, which
  `officialVideoMatches` does not accept when the row is a song. Picking that row as a song is the odd case; left.
- The small things from 07:00 stand: "Good evening" at 3–5 AM; Library's minutes this week include podcasts; clicking
  the current page in the rail does not scroll to the top; Search's Songs shelf under All includes videos; coloured
  blocks can still flash on Intel graphics, rarely.
- From the night: YouTube refused songs for part of the night ("confirm you're not a bot"; a VPN was on) and a refused
  song the user queued themself stops playback; only Autoplay's own picks are passed over.
- An unexplained one: after a few wheel scrolls on Home a row ("Putaapu Gang") started playing with no click; not
  reproduced or explained.

## Building and installing (unchanged)

1. `JAVA_HOME`, `GRADLE_USER_HOME`, `ANDROID_HOME` → `jdk-21.0.12.1+1`, `gradle-user-home`, `sdk` in
   `C:\Volume D\Riff\.toolchain`.
2. **Tests:** `gradlew --offline -PriffDesktop=true :desktop:test :desktop-data:test` (with the two-fork init script:
   about 10–11 minutes; this laptop has no memory for more).
3. **Installer:** `gradlew --offline -PriffDesktop=true :desktop:packageRiffMsi -x :desktop:buildWindowsNative
   -x :desktop:buildWebView2Native`, then `python -I scripts/desktop/audit-phase1-package.py` and
   `python -I scripts/desktop/audit-package.py --report artifacts/desktop/package-audit.json`; the result is in
   `desktop/build/riff-installer/`; copy to `artifacts/release/0.51.0/Riff-0.51.0.msi`, renew `SHA256SUMS.txt`.
4. **Install:** close Riff, `msiexec /x {B50940DB-F2E7-39E7-A930-C9CAAA18033C} /passive /norestart`, then
   `msiexec /i Riff-0.51.0.msi /passive /norestart`. Data in `%LOCALAPPDATA%\Riff\stable` stays.

Things that cost time before: one Gradle build at a time; never `gradlew --stop`; do not edit source while it compiles;
`HostSnapshot` has as many fields as a constructor can take, so add none. On this laptop the background test console
takes the foreground when it starts: minimise it (or wait) before clicking in Riff; the computer's captures are 1280×720
while the screen is 1536×864 (cursor = screenshot × 1.2).
