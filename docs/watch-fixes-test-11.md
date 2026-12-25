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

Every part is merged into `feature/riff-1.0`. "Written" means that nobody has seen it on a screen yet; the emulator check below says what has.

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
