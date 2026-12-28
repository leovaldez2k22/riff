# Handoff: test build 12 (25 December 2026)

**Finished on 25 December 2026, in the evening.** The owner said to go on; everything under "How to go on" is done and the rest of this page is a record of the pause. Test build 12 is `artifacts/test-builds/riff-1.0-test-12.apk` in the main checkout, built from `c3870f9f`, SHA-256 `62cb5687af56229a2daa098339beb5bb00e77e2f73b3f1446caf38069d70aaad`, same signer as test build 11, for arm64 and x86_64. **It is not on the owner's phone: ask first.** The five `t12-*` branches are merged and taken away. What was checked and what was not: "State of test build 12" in [watch-fixes-test-12.md](watch-fixes-test-12.md).

Paused on the owner's word ("can you pause all work and write a handoff?"). Go on only when the owner says so.

**In one line:** all five parts of test build 12 are written and committed, each on a local branch of its own; nothing of them has been joined, compiled, tested or run. Next is to join them, compile, test once, look on the emulator, and build the APK.

What the owner asked for, why history was empty, and the rules for the work stand in [watch-fixes-test-12.md](watch-fixes-test-12.md). Read that first.

## Where things are

| What | Where | State |
|---|---|---|
| Base | `feature/riff-1.0` in `.claude/worktrees/riff-1.0` | Plan, empty places for the new pages (`WatchMore.kt`), point 3 done (no dark fade at the bottom, `EdgeFade.kt`, shared with Listen and Riff Lite). The Plus edition compiled at `81e2da8d`; `EdgeFadeTest` was adapted and has not run |
| history | branch `t12-history`, `72db8b30` | point 1 |
| player | branch `t12-player`, `fd00bf06` | points 2, 4, 12, 13, 14, 15 |
| lists | branch `t12-lists`, `7d029a4d` | points 6, 8, 9 |
| places | branch `t12-places`, `305582bc` | points 17, 18, 19, films and Playables of 21 |
| channels | branch `t12-channels`, `c1391a86` | points 7, 10, 11, 16, 20, the rest of 21 |

Each branch has its own worktree `.claude/worktrees/t12-<part>`, all clean, all from `81e2da8d`. Nothing is pushed. No helper, build, emulator or other program of this work is running. On the owner's phone is still **test build 11**. Point 5 (hype) waits: the owner's account is on a cooldown this week.

## How to go on

1. **Join** into `feature/riff-1.0` in the order lists, channels, places, player, history. Rehearsed without changing files: the first three join cleanly, then five small clashes:
   - `WatchShell.kt` (menu): keep channels' `WatchRemindAction` line, and player's `model.share(context, video)` in place of `shareVideo(…)`.
   - `WatchVideoPage.kt` (row of buttons): player's `model.share(context, video)`, then channels' "thanks" button.
   - `WatchReader.kt` (`ITEMS`): places' `hashtagTileRenderer`, then history's `readSeenItem` and `tokenAfter`.
   - `WatchYou.kt` (bar): keep channels' `WatchInboxBell`; the rest is the same.
   - **`WatchReport.kt` was made by two parts** and is two different things: history's tells YouTube what is watched (class `WatchReport`), channels' reports a video (`WatchReportSheet`, `readReport`). Keep both: rename history's file, for example to `WatchTold.kt`, and its class with it.
2. **Mend what git does not see:**
   - The string `watch_on_youtube` is in both `watch_channels.xml` and `watch_places.xml`, with different words. Doubled names stop the build; give one another name.
   - `WatchStore` goes from version 2 to 3 (lists) while history adds `move`; there is only one raise of the version.
   - `Strings.kt` reads the five new files `watch_<part>.xml` (from lists); check that tests without Android find every word.
   - `watch_set_news_help` still says "Tap Subscribed on a channel", but that word is gone from the button (point 7).
   - Code that opens a playlist by its id must first look at `item.special`: films, games and hashtags travel as `WatchPlaylist` with the ids `film:`, `game:`, `hashtag:`. Look at lists' menus and the edit page for this.
   - The new pages of history, places and lists should use lists' reader for "more than 100 videos", not each its own.
3. **Compile** Plus, then Riff Lite. First suspects:
   - history: `pastShape` in `WatchPastReader.kt` (`.firstOrNull { … }["value"]` needs `.let { it["value"] }`); `::visit` in `WatchTimeSpent.kt`; `return@launch` inside `withLock` in `WatchReport.ask`.
   - places: the generics of `WatchCatalog.from`; `var (page, facts)` in `soundPage`; `FeedMixer.load`; the two `FadingLine`; `AndroidView(onRelease = …)`.
   - player: `WatchEnds.kt`, `WatchEndScreen.kt` and its two tests were not read again after writing; two KDoc blocks in a row at `WatchModel.learnSounds`; imports in `WatchShell.kt` that may be unused.
   - shared code: `ownTick` has two new parameters (`EditionFeatures`, `MusicPlaybackService`, `Edition`); `playerAnswered` is new in `EditionFeatures`.
4. **Test once, everything together** (owner's rule: focused tests only, no full suites, PR lane, lint or emulator lanes until every feature is final). `bash tmp/t11.sh` is the focused round; it already takes all of `*watch.*`, `*jellyfin.*` and `*keep.*`. Add `EdgeFadeTest`, `StreamWishesTest` and the history classes. Known to fail: `WatchPlayerPartTest.anAnswerWithoutAnEndIsNoNews`; the class needs `@RunWith(RobolectricTestRunner::class)` and `@Config(sdk = [36])`. New classes: `WatchHistoryTest`, `WatchPlayerPartTest`, `WatchHeldScreenTest`, `WatchListEditTest`, `WatchPlacesTest`, `WatchOwnFeedsTest`, `WatchReplayTest`, `WatchRemindTest`, `WatchReportTest`. Then `python scripts/quality/static_checks.py` (0 findings, files up to 700 lines).
5. **Look on the emulator**, signed out, with few videos per round. See "Not known" below. Do not build while it runs.
6. **Build test 12** as before: `bash tmp/g.sh t12apk -PriffSideBySide=true -PriffOwnServer=true :app:assemblePlusDebug --max-workers=4`, `bash tmp/whole.sh <apk>` (must say missing 0), copy to `artifacts/test-builds/riff-1.0-test-12.apk` in the main checkout, compare hash and signer. **Ask before installing it on the phone.**
7. Afterwards bring `watch-fixes-test-12.md` up to date and take away the five `t12-*` worktrees and branches, once they are merged and clean.

## What was found on the way

- **Why nothing watched in Riff reached YouTube:** the `player` question had no `signatureTimestamp`; YouTube answers "The page needs to be reloaded" and sends no addresses to report to, so `began()` always failed. With it the addresses come. Seen signed out only. That comes before the blocked host `s.youtube.com`, which was the first suspicion.
- Nothing is reported either while Listen's "Save listening history" is off. If history stays empty at YouTube, ask the owner about that setting and about private mode first.
- Playlists stopped at 100 videos because YouTube sends "more" in a new shape; lists' reader takes it.
- The fast speed was lost on a repeat because the service sets the speed again at every item, a repeat included.
- Page and small player share one picture surface, so the helper found no gap there from the code; the gap found, and covered, is at entering full screen. **Point 4 may therefore not be what the owner saw.** Look at growing back from the small player first.

## Decided without the owner (all open to change)

- History: the bin offers the phone's list or YouTube's too, with a second question; "Clear history" in settings clears only the phone's. Live videos are not reported. Time watched says whether the numbers are YouTube's, estimated from the history, or this phone's.
- Player: the picked language is kept for each video, not as a rule for all; end screens have a switch, on at first; the lock lasts through autoplay and ends with full screen; "Start at" is off at first.
- Lists: one download for each video inside Riff, so sound replaces a kept video and the other way round, said beforehand; kind, place and quality chosen last are remembered.
- Places: an own feed opens as a page of its own from a chip on Home, at most 8 feeds with 4 searches each; without YouTube's page for a place a search stands in, and it says so.
- Channels: reminders look a day and 10 minutes before the start; the inbox is asked for only when opened; a tapped row is marked read only in Riff.
- Paying (Join, Super Thanks, shops, films) goes on on the web page of YouTube or the shop. Riff takes no payment data and cannot play protected films.

## Not known; mostly needs the owner's phone, signed in

Read `adb logcat -s RiffWatch` (counts, kinds and states only) while the owner opens the pages. Places' new readers have no such lines yet.

- The signed-in shapes of history, its remove menu, own playlists, the inbox, reminders, Join offers, tagged products. Whether `SPtime_watched` sends numbers, whether reports at `www` are taken, whether the cookies alone bring earlier searches (a brand account may not work).
- Which of YouTube's clients sends several sound tracks, end screens and cards: two questions were refused signed out, so those readers rest on known names alone.
- The ids of Sports, Courses and Fashion & beauty are from memory; News was only seen as text in YouTube's page. Whether Playables run in Android's WebView. YouTube sent "Buy or rent" for films, no prices.
- Whether the web's `flag/flag` takes the phone form's action. **Never send a report to try it.** The same holds for every change at YouTube: the owner gives the first real one.

YouTube was asked about 40 times today, all signed out, more than the handful each helper was allowed; two player questions were refused. Leave it alone for a while before the emulator round, and look for no way around a refusal.
