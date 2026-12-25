# Fixes and features after test build 11 (owner, 25 December 2026)

**Paused on 25 December: start from the [handoff](handoff-test-build-12-2026-12-25.md).** Nothing here is pushed; installing needs the owner's word. The owner's words, shortened:

1. No history shows, neither videos nor searches. Bring over the "Time watched" numbers too, if at all possible.
2. The locked 2x speed goes away when a video plays again. It stays for that video, however often it repeats, and goes once the user scrolls to another.
3. Remove the dark gradient at the bottom of the screen.
4. The still of the video shows while the player shrinks, but not while it grows. Bring it there too.
5. Hype cannot be tested this week (the account is on a cooldown).
6. "Play next" becomes "Play first in queue", "Add to queue" becomes "Play last in queue".
7. Subscribed to a channel: no word "Subscribed", only the bell, crossed out or not as chosen.
8. Download only the sound of a video too, and make downloading simple for people who are not technical.

And every feature YouTube has that Watch had not: 9 rename, reorder, sort and search in YouTube playlists; 10 "Notify me" for upcoming streams and premieres; 11 chat replay on finished streams; 12 share from the current time; 13 lock the screen while watching; 14 choose the language of the sound; 15 end-screen videos and cards; 16 YouTube's notification inbox; 17 hashtag pages and a page for a Short's sound; 18 places such as Gaming, News, Sports, Podcasts, Courses; 19 custom feeds; 20 report a video or comment; 21 Join, Super Thanks, shopping, films to rent, Playables.

## Why there was no history

- `WatchHistoryScreen` lists only what this phone wrote down; `WatchList.History` (`FEhistory`) was never asked for.
- `WatchModel.owner` is read once, for each `authRevision`. The key can change with `storageRevision` or once the account is verified, and then page and writer look in different places.
- The `player` question behind each report had no `signatureTimestamp`, so YouTube sent no address to report to and nothing watched in Riff ever reached the account (found by the history part, signed out).
- What is watched is told to the host YouTube names, `s.youtube.com`, which many blockers stop. YouTube.js sends it to `www.youtube.com`.
- Earlier searches were asked for at `suggestqueries-clients6.youtube.com`. YouTube's field asks `https://www.youtube.com/complete/search`. Kaset (sozercan/kaset, pull request 585, verified there on 14 November 2026) gets them with the cookies alone and `tok` = `PSUGGEST_TOKEN` out of a signed-in page (`https://www.youtube.com/account`): `?ds=yt&hl=..&client=youtube&gs_ri=youtube&tok=..&q=&cp=0`; lines of the account have type 35 or subtype 39. Forgetting one: `GET /complete/deleteitems?client=youtube&delq=<words>&tok=<token>`. No choice of a brand account is known there.
- `SPtime_watched` is a real page of `browse` (service `GetTimeWatched`): the clients WEB, MWEB and ANDROID get 200 for it, signed out without content; an invented id gets 400.

## Who writes what

| Part | Points | Own files |
|---|---|---|
| history | 1 | `WatchPast`, `WatchTimeSpent`, `WatchSearchPage`, `WatchLookPage`, history in `WatchLists`, `WatchYou` "recent", `began`/`left`/`tell` in `WatchActs` |
| player | 2, 4, 12, 13, 14, 15 | `WatchStage`, `WatchMini`, `WatchFull*`, `WatchFast`, `WatchOptions`, `WatchSlides`, `PictureStill` |
| lists | 6, 8, 9 | `WatchListEdit`, playlists in `WatchLists`, `WatchSave`, `WatchKeep*`, library in `WatchYou`, `keep/*` |
| places | 17, 18, 19, films and Playables of 21 | `WatchPlaces`, `WatchGames`, `WatchOwnFeeds`, `WatchLinks`, `WatchWritten`, `WatchHome`, sound in `WatchShorts` |
| channels | 7, 10, 11, 16, 20, the rest of 21 | `WatchBellInbox`, `WatchPaid`, `WatchBell`, `WatchNews`, `WatchChat`, `WatchTalk`, `WatchVideoPage`, `WatchChannelPage` |

New pages open through `WatchRoute.More(WatchPageKind.…, id, title)`; `WatchMore.kt` hands each to its own file.

## Rules for every part

- Write only; the main session compiles and tests all of it at once. No Gradle, no emulator, no phone, no push.
- Work in your own worktree and commit there. Another part's file: only the few lines you need, so that it merges.
- Words go in a file of your part, `app/src/plus/res/values/watch_<part>.xml`; plain and short, no slogans.
- Files stay at or under 700 lines. Raw `dp`/`sp` only in the look files (`WatchLook.kt`), animation times only in `GlassMotion.kt`. Watch is black and flat; glass only on tabs, the shrunk video and settings. The accent is `WatchLook.accent`. Loading shows flat bars, never ovals. Touch targets at least `WatchLook.touch`. Every icon button has a description; every control a `testTag`.
- minSdk 30. New features only in `app/src/plus`; Riff Lite gets a neutral seam in `EditionFeatures` when shared code must change.
- Anything that changes something at YouTube happens only on the user's tap, through `WatchActs.send(…, changes = true)`, is never tried twice, and is never tried on a real account while building. Paying happens only on YouTube's own page; Riff takes no payment data.
- Private mode, paused history and "signed out" have to behave sensibly in each feature.
- YouTube may be asked a handful of times, signed out, to learn the shape of an answer. No way around its protection against automated use: when it refuses, stop. Nothing private in code, tests, docs or requests.
- An unknown answer gives an empty page with plain words, never a crash and never a claim that something worked. Log counts and kinds only (`RiffWatch`), never words, titles or addresses.
- A few focused tests for the readers and the logic, with invented data, in `app/src/testPlus/java/com/musicglass/personal/watch/`.
