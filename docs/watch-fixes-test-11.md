# Fixes after test build 10 (owner, 25 December 2026)

The owner's words, shortened. Nothing here is pushed; installing needs the owner's word. Videos: 1 = Listen's player drawn down and up, 2 = the 2x bubble to copy, 3 = leaving Riff while a video plays.

1. Double tap skips 10 seconds; after that every single tap goes 10 seconds further.
2. The sheet for unsubscribing looks like YouTube's (heading Notifications, the state of the bell, Unsubscribe), and notifications for new uploads of channels, which can be turned off.
3. Download videos into the phone's own storage, outside the app, without having to download them inside the app first.
4. The audience curve ("most replayed") over the seek line while it is dragged.
5. The miniplayer moves around the screen and settles in the nearest of the four corners when let go.
6. Hype is still not native.
7. Listen: the player's background snaps while the player moves (video 1).
8. The themes and icons of Listen for Watch too: each side can have its own, or both the same.
9. Other settings worth bringing over from Listen, and settings YouTube has that Riff has not.
10. 2x in the player and in Shorts: holding plays at 2x, sliding down locks it; locked, holding and sliding down again lets it go. Animation as in video 2.
11. Does anything Riff uses need an update? Find out and tell.
12. Listen and Watch: find animations that are broken or dated and replace them.
13. Between the full player and the page: the still of the moment instead of black.
14. A cache that looks after itself and cleans itself regularly.
15. YouTube's own searches still do not show.
16. The volume swipe lost the second swipe for more than 100 %; bring it back.
17. This player for Listen too, with what it needs there.
18. A tap on a channel's face opens the channel, everywhere.
19. Pictures, GIFs and videos in a channel's posts can be pinched larger and smaller.
20. Dark glow is the default in Listen.
21. The miniplayer (the window over other apps) stays white for a good while when Riff is left (video 3).

## State (25 December 2026)

Every part is merged into `feature/riff-1.0`. It is in test build 11 (`artifacts/test-builds/riff-1.0-test-11.apk`), which ran on the emulator and is on the owner's phone since 25 December, 15:03.

| Points | Where |
|---|---|
| 1, 5, 10, 13, 16, 21 | `QuickTaps`, `WatchMini`, `WatchFast`, `PictureStill`, `WatchSlides`, `WatchFloat` |
| 2, 6, 15, 18, 19 | `WatchBell` and `WatchNews`, `WatchHype`, `WatchPast`, `WatchFaces`, `WatchPictures` |
| 3, 14 | `keep/*` and `WatchKeep`, `CacheKeeper` |
| 4 | `readHeat` in `WatchReader`, drawn by `watchedMost` |
| 7, 20 | `PlayerSurface`, `ShellBackground` |
| 8, 9 | `Looks`, `WatchLookPage`, `WatchSetParts`, `WatchHabits` |
| 12 | `Lively` for Listen, `WatchMoves` for Watch |
| 17 | `ListenFilm`, through `EditionFeatures.FilmFull` and `FilmOver`; Riff Lite keeps its own player |

Point 11: only innertubex was raised, 0.13.2 to 0.14.0 (owner, 25 December); its 17 new files were compared with their publishers' checksums. Kotlin 2.5.0 and ZXing 3.6.0 exist and wait for the owner's word.

### Decided without the owner

- Notifications of a channel start at None, and live on this phone only. Riff looks every three hours, without the account.
- "Dark glow" is only the first choice; whoever picked another background keeps it. Album and artist pages are black only with the Black background.
- The cache keeps its own size now (a fifth of the free space, 256 MB to 8 GB), which replaces the earlier "no limit" and "no background job". Riff Lite stays as it was.
- Data saver and "Wi-Fi only" hold back downloads of videos too.
- In Listen, 2x is the most a held finger gives, and sliding never goes past 100 % loudness: Listen has its own settings for both.
- Point 17 reaches episodes, videos that are not songs, and stations. A switch between a song and its video is left to the owner: it changes what plays, the queue and the data used.
- The icon on the home screen changes after Riff was left, not at once: Android closes an app the moment the icon it was opened with goes. A picker over Riff, a turned phone and a dark screen do not count as leaving, and it waits while something plays, which would end with it.
- A finger that rested before it let the miniplayer go does not throw it: it goes to the nearest corner.

### What the emulator showed (25 December 2026)

Seen working: 1, 2 (the sheet and the background check), 3 (1080p, 18 minutes: 24 s to fetch, 13 s to save; sound only with title, artist and cover; a file deleted elsewhere leaves the list), 4, 5, 7, 8, 9 (the pages), 10, 13, 14, 16, 17 (an episode, and a station's page), 18, 19, 20, 21. Not looked at closely: 12, and the pause and stop buttons in the download notification.

- **innertubex 0.14.0 played nothing at first.** Its questions without an account go through a client of its own that asks for packed answers, and Riff's own filter read the packed bytes as text. Riff's hooks now sit in the shared engine (`OriginalAudioTransport`), where both clients pass. Its maintainers have a newer, unreleased repair for visitors YouTube refuses.
- **The white window (21)** came from Riff never telling Android where the picture is, so Android laid a plain light sheet over the change. `WatchStage.stands` was not observed, so the place was always empty.
- **Saving a video on the phone (3)** spent more than half of its time rewriting the file's list of contents for every second of video; the list is written once, at the end, now.
- **Not from this round, also in test build 10:** a song with a moving cover shows no cover on the emulator until the player is dragged, and its white title is hard to read on a white cover.

### Only the owner's phone can tell

Hype (6) and earlier searches (15) need a real account: a video under 7 days old from a channel under 500,000 subscribers, then Watch's search page, while `adb logcat -s RiffWatch` is read. The feed of a channel answered 503 to this computer, so new uploads (2) were tested with made-up answers.
