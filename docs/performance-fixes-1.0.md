# Speed fixes in Listen and Watch (26 December 2026)

The owner asked for everything the two scans of 26 December had found to be fixed, and the blue outline from their screenshot. This says what changed and what did not. It is in [test build 19](watch-build-19.md). **No gain was measured:** that needs a phone, which waits for the owner's word. Nothing is meant to look different.

## The blue outline

Backspace and enter of the on-screen keyboard counted as keys of a real one. Only a real key brings the outline now (`ringKey`, `WatchKeys.kt`), and a touch or another page puts it away.

## Watch

| Scan | Now |
|---|---|
| 1, 2 | Each kind of thing Watch keeps has its own counter, so a page reads again only what changed. The place of the playing video is told to the pages at most once a minute and on a pause. Opened videos are counted apart from the settings |
| 3 | Home and Subscriptions open with their last first page (`WatchFirsts.kt`: at most 24 items and two days old, for one account, nothing while Private is on), and the new page takes its place. Signed out they show what is there once a third has answered |
| 4, 6, 10 | The keyboard, the row of topics and the time line are read only where they are needed |
| 5 | The glow copies the picture away from the main thread (`PixelCopy`), and falls back to the old way where a phone refuses |
| 7 | The tools, skipping and history sleep until something plays. The tools look ten times a second only during a loop |
| 8, 9 | Search results and followed channels are worked out once |
| 11 | A preview asks for the full stream only after 2.5 seconds |
| Smaller | At most 30 lists stay in memory; a download no longer sorts Home again; a video's menu and a chat line are searched once |

## Listen

| What | Now |
|---|---|
| Home waited for up to four answers | It shows the first one. Forgotten favourites is looked for behind it and comes in when found (`homeWithForgotten`) |
| Every page waited in one line, 0.8 seconds apart | What is tapped goes at once, at most four pages at a time. Typing in Search and what Riff asks by itself each keep that distance, in lines of their own (`RequestLine.kt`) |
| Long lists and play counts | Scrolling no longer composes the whole page; a row follows only its own count |
| Bottom bar and mini player while they shrink | Read while laying out and drawing (`CalmMotion.kt`), also in Watch. Of the bar's hidden copy only the part near the pill is drawn |
| Small endless movements (lamp, bars, drift, podcast preview, settings pictures) | About 30 pictures a second |
| Lyrics | A line is not drawn between two words, and letters at rest are cut out as whole words instead of one by one |
| Covers in memory | 20 % of the app's memory on phones with more than 4 GB, 12 % as before on the others |
| Hidden browser for songs signed out | Built once the screen is at rest, at once when a song is asked for; let go after 15 minutes without use, or after one when memory is short |
| Downloads | Look at the database at most four times a second |
| Crossfade and silence checks | Slow while they are off or the end of the song is far |
| Background glow | Kept as a picture until its colours change |
| Smaller | Queue rows, Radio's stations in groups, search and library rows, the drifting covers; the sound model goes after two minutes |

## Not done, and why

- **The list of what Android prepares at installation (Baseline Profile).** The walk now visits Podcasts, Radio and Search, but it was not recorded again: that comes last, when nothing else changes. Watch needs invented answers for its extras first, because the walk must not reach the internet.
- **Watch's video on a surface of its own.** It could flash at the change, and is only worth it if a phone shows a clear gain.
- **The request for the screen's fastest rate** was left as it is, for the same reason.

## Checked

Focused tests only, as agreed until all features are final: Watch's own tests, the tests around Listen's changes for Riff and for Riff Lite, both debug builds, the static checks and the profile walk's compile. Looked at on the emulator (Android 12): the outline, the glow, dragging the time line, Watch's kept Home, and in Listen Home, a playlist, the queue, word by word lyrics, Radio, Podcasts and the bar.

`DownloadsScreenTest` times out when it runs among the whole set and passes in a small one. It does the same on the code before Listen's changes (`235a2b71`), so it is older than these fixes. It has to be looked at before the full checks.

## Open

**The bottom bar's pill was gold once.** On the emulator, at the first visit to Radio after coming from Watch, the resting pill was gold instead of grey until the bar was touched. It did not come again in 18 further visits, so neither the cause nor whether it is new is known. If it is seen on a phone: which page came before it matters.

## To measure on a phone

Lyrics, the bar's hidden copy, covers in memory, the hidden browser and the background glow: these cost or save too little to judge without one. The glow's kept picture takes about 10 MB.
