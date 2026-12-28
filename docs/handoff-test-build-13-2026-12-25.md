# Handoff: Riff 1.0, test build 13 (25 December 2026, 23:30)

**Done since (26 December 2026):** everything below was finished, joined and built as test build 13. This page is a record; the state is in [watch-fixes-test-13.md](watch-fixes-test-13.md), "State of test build 13".

The owner said "stop work and write a handoff" for the second time that night. This replaces the handoff of 22:35. Go on only on the owner's word.

**In one line:** six parts of test build 13 are partly written, each committed on a local branch of its own. None is finished, joined, compiled or tested. Video, find, talk and pages are known not to compile as they stand; listen and accounts were never tried. Test build 12 is on the owner's phone and is the last whole build.

## Where things are

- Worktree `C:\Volume D\Riff\.claude\worktrees\riff-1.0`, branch `feature/riff-1.0`. Its code is test build 12 plus empty word files. Nothing is pushed.
- The points, the owner's answers and the causes found: [watch-fixes-test-13.md](watch-fixes-test-13.md). Rules for every part: [watch-fixes-test-12.md](watch-fixes-test-12.md). The owner chose **everything**: 13 points and all extras.
- The brief of each part is `tmp/t13-briefs/<part>.md`, the common rules `common.md` there; the recorded shapes are in `tmp/t13-shapes`. `tmp` is not in git and exists only in this worktree.
- Each branch `t13-<part>` has a worktree `.claude/worktrees/t13-<part>`, all from `8f8994a5`. No helper, build or emulator is running.

| Part | Last commit | Written | Not begun |
|---|---|---|---|
| listen | `86f67d75` | 3 one-tap switch, 4 larger text | 5 skeletons |
| video | `431f4343` | 2 picture sooner, 6 counts, 8 jump ahead, 9 spacing, the translating piece | its extras, tests |
| find | `e354c9ce` | 1 searches, 7 sounds, 10 mixes and shrinking, search cards | memberships, clips, own films, inbox notice, notification settings, described feed; tests |
| talk | `08299428` | comment extras, not wired in | wiring, all of live chat, words, tests |
| pages | `3e087d2b` | readers for most extras, YouTube's bell | **13 swipe between tabs**, own videos, most of the drawing, words, tests |
| accounts | `c373f0d3` | session core, shared account pages | Watch's own pages, look, words, tests |

## Do first

1. **`t13-video` overwrote `WatchStart.kt` by mistake** (`d87205c8`): its new `StartClock` replaced `startIn`, `premieres`, `momentWords` and `ageOrStart`, which other code uses. Checked: the old file is whole in `d79e6870`. Move today's content to a new file `WatchStartClock.kt`, then `git checkout d79e6870 -- app/src/plus/java/com/musicglass/personal/watch/WatchStart.kt`. Do it before joining, or the merge deletes them everywhere.
2. Keep `t13-accounts` out of any build until `WatchApp` uses Watch's session (see "accounts").
3. Finish the parts from their briefs and the notes below. Helpers are the owner's word (Opus 5.6, high, asked for so far); they only write.

## How to go on after that

1. Join on `feature/riff-1.0`: listen, video, find, pages, talk, accounts. Rehearsed on these commits: only pages after find clashes, in `WatchParts.kt` and `WatchReader.kt`. "talk" needs "video" to compile.
2. Compile both editions, static checks (`--write-measures` once for the lowered counts), then the focused tests once (`tmp/t12.sh` is the last round to start from).
3. Measure how soon the picture comes, look at everything on the emulator signed out, build `artifacts/test-builds/riff-1.0-test-13.apk`, check it with `tmp/whole.sh`.
4. **Ask before installing on the owner's phone.**

## listen

- **4, text:** the first pass was reviewed: nothing grows twice, Watch's borrowed sizes go through `.here()`. Room made in the mini player, the player's lower row, speed dial, tab bar, album head, on-device and Wi-Fi sync rows. Five tests carry the new sizes.
- **3, one tap:** `WatchSwitch.OneTap`, off at first, in both sides' settings; new `SideSwitch.kt`, crossing in `WatchSides.kt`; a note once, after the second use of the chooser.
- **Check first:** `SideSwitchTest.kt` was written from memory (`OtherSide(…)`, `savedSide`, tag `side_chooser`, the saved keys); leftover calls of `OtherSide.choose(`; the shadowed `swift` renamed to `quick` in `WatchSides.kt`. The whole diff was not reread.
- **5, skeletons, plan:** each text bar behind an empty `BasicText("", style, minLines)` in the page's own style, so heights match at every text size; one pulse and one spoken label a page; raw sizes from `ImmersiveCollection`, `CardShelf` and `HomeSpeedDial` into `PageTokens.kt` (about 33 lines left there); keep the tags `list_skeleton` and `home_skeleton` (`ContentStateUiTest` wants 6 × `RiffSpace.listRow` on Search).
- **5, found:** Home always draws 3 dial columns (page: `speedDialColumns`) and has covers before songs, the page the other way. Search needs best match, rows and tiles; lyrics search only says "Searching". Album, playlist, artist and "see all" share one generic list (`CatalogScreens.kt`, about line 105). Library and an artist's records and videos can open as the floating covers (`DriftLayout.places`, `spot`) but show a list. Podcasts' `StageSkeleton` lacks side cards, moment line, show row and buttons; a show needs the large newest episode and 84 dp rows; record cards have 48 dp rows without covers. History, on-device, Encore's detail and Jellyfin need their own; downloads only say "Loading"; Encore lacks kind chips and the plays line. Radio is right already.
- Saved pictures in `ScreenBaselineTest` need recording again.

## video

- **2, what took long** (from old logs of the owner's phone): tap to sound 3.6 s, of it 1.63 s finding the stream, of that 1.57 s making a new proof for YouTube in a hidden page. Only one proof was kept, so a song and a video threw out each other's, and a cancelled search threw it away. Now two are kept, a finished one survives, the search starts at the tap and joins the preview's, and the still leaves at the first frame. About 1 s inside the player is **not explained**; the new line `RiffWatch start …` should show it. No search on finger-down: it would ask YouTube at every scroll.
- **6:** `WatchCounts.kt`, everywhere the counts show. **8:** with controls up it takes the place of speed and quality, else lower right above "Hide", hidden while locked. **9:** 16 dp gaps in full screen, on the page and in Listen's film.
- **Check first:** `PaneButton(sign, label, tag, Modifier…, onClick = …)` assumes the modifier is fourth; the names behind `ends` in `WatchStage.kt`. The diff was not reread.
- **Left:** chips at rest (loading and "All" exist, today they show only after scrolling), products and merchandise, the description's extras, help panels, translation in the description and posts, all tests.
- **Shapes:** `relatedChipCloudRenderer.content.chipCloudRenderer.chips[]`, the chosen one has `relatedChipCommand.loadCached`; `merchandiseShelfRenderer.items[].merchandiseItemRenderer` stands under `results.contents`, where `readDetails` does not look (no price signed in); `productsInVideoOverlayRenderer` items have no address; `videoDescriptionInfocardsSectionRenderer.infocards[].compactInfocardRenderer.content` holds featured video, playlist or `mediaLockupRenderer`; `videoDescriptionCourseSectionRenderer.mediaLockups[]` with `courseProgressViewModel` beside it; `macroMarkersInfoItemRenderer.infoText`. Help panels, licence rows, game section and topic links: no sample anywhere, by name only.
- Touches shared code, so Riff Lite too: `AndroidStreamTokenProvider`, `ProviderStreamResolver`, `PlaybackMode`, `NativeVideo`.

## find

- **Will not build:** six words are used but missing (`watch_sound_none`, `watch_mix_none`, `watch_mix_about`, `watch_including_x`, `watch_search_only_x`, `watch_search_refine`; the two `_x` take one `%1$s`); `MixStart.of` in `WatchMix.kt` has a local `fun part(…) = …; return …` on one line.
- **1:** `WatchPastKeep.kt`: kept for each account, shown at once, read again 5 s after Watch opens, mixed with the phone's own. The token stands 808 KB into YouTube's page, so the page cannot be cut short. **7:** `WatchSoundPanel.kt` uses the panel's own token. **10:** `WatchMix.kt` builds the page from `next`; `nav.open` now shrinks an open video whatever led there.
- **Check first:** imports in `WatchSearchCards.kt`; `WatchNav.over` and `WatchModel.over`; that a mix plays on past what is loaded; every way out of an open video. The last commit was not reread.
- **Left, shapes:** clips (040): sorting in `sortFilterSubMenuRenderer`; no playable clip was recorded, start and end by memory in a `loopCommand`. Memberships (037): `shelfRenderer`, channels as `LOCKUP_CONTENT_TYPE_TV_NETWORK` in `horizontalShelfViewModel`, chips in `chipsShelfViewModel`; `WatchPlacePage` could show it. Films (038): three tabs with `params`, unknown which is one's own. Inbox (036): `backgroundPromoRenderer` `title`, `bodyText`, `icon`. Notification settings (062): `settingsOptionsRenderer`; take the value from the enable or disable endpoint, some are reversed; body `{settingItemId, newValue}` is from memory; leave out the switch without `setSettingEndpoint`.
- **The feed described in words cannot be sent with what is known:** `feedCustomizationFormViewModel` carries no command. Use one if it ever comes, else open YouTube.

## talk

- `WatchTalkExtras.kt` (pictures, voice replies, mark of a Super Thanks, badges, translation) and `WatchTimed.kt` (timed comments) are written; nothing calls them.
- **Missing for compiling:** `WatchComment.extra` and `.moment`; `WatchModel.talk`; `WatchExtras.timed(token)` as a member; `WatchLook.talkPicture` (240 dp meant), `WatchSigns.Thanks` and `.Note`; the words `watch_talk_picture`, `_picture_gone`, `watch_voice_play`, `_stop`, `_failed`, `_elsewhere`, `_read`, `_hide`, `watch_timed_failed`, `_none`, `_now`, `_go`, `watch_talk_timed`, `watch_artist`, `watch_member`.
- **Next step, wiring:** `readComments` maps `commentSurfaceEntityPayload` by `commentSurfaceKey` and passes the translate button's entity to `readTalkExtra`; `TalkPart.Timed` after Topics, whole videos only (`TalkPreview` in `WatchVideoPage` has two exhaustive `when`s); translate line, extras and `MomentChip` in `Comment`; `WrittenMenu` gets translate; the voice stops on leaving. A switch `CommentsTimed`, off at first, must stand in `LAYOUT` too (`WatchChoicesTest`). The helper wrote this step as a script that never ran: `tmp/t13-briefs/talk-next-step.sh` (needs `ed.py` beside it; it checks every match, but not the two `when`s).
- **Timed comments:** the IOS client's `next` with the comments' token as `continuation` and `formData.commentsFilterFormData.commentsFilter.sortBy = "SORT_BY_TIMED"`; the moment is in `properties.content.commandRuns[]…watchEndpoint.startTimeSeconds`.
- **Live chat, design:** `ChatPart.more: ChatMore`, a `ChatExtras` state in `ChatFeed`, the same for the replay without voting. Files: `WatchChatNews` (readers), `WatchChatPanels` (ticker, poll, banners), `WatchChatFaces` (picker, `:shortcut:` to `emojiId` segments), `WatchChatWave` (reactions), `WatchChatPerson` (menu, leaderboard, buying). At most 300 lines, 40 tickers, 24 floating emoji, none with reduced motion. Send a vote or block only when the answer names a safe `live_chat/…` address. Removing a banner must still clear a pin without `actionId` (`WatchChatTest`). A switch `ChatReactions`, on at first; `ReportWhat.Chat` is new.
- **Live chat, shapes** (sample `056_live_chat…`): reactions `reactionControlPanelViewModel.expandedButtons[].reactionControlPanelButtonViewModel` with a `feedbackToken`; picker `emojiPickerRenderer.categories[]` with details in `liveChatContinuation.emojis[]`; ticker `addLiveChatTickerItemAction.item.liveChatTicker{PaidMessage,PaidSticker,Sponsor}ItemRenderer`, amounts perhaps only in `showLiveChatItemEndpoint.renderer`; poll `showLiveChatActionPanelAction…pollRenderer`, `updateLiveChatPollAction.pollToUpdate`, `closeLiveChatActionPanelAction.targetPanelId`; banner `liveChatBannerRenderer{actionId,targetId,contents}`, removed by `removeBannerForLiveChatCommand.targetActionId`; a person's menu `contextMenuEndpoint…params` to `live_chat/get_item_context_menu`; leaderboard `get_panel` with `PAlive_viewer_leaderboard`, list shape unknown.

## pages

- **Will not build:** `WatchAsideCard(item, model, nav)` is called in `WatchParts.kt` and exists nowhere; the words `watch_bell_some`, `watch_subscribed_some`, `watch_bell_youtube`, `watch_bell_youtube_help`, `watch_bell_unknown`, `watch_bell_again`, `watch_bell_phone`, `watch_bell_phone_too` are missing.
- **Read, not drawn:** large video on Home (`readFeatured`, `WatchShelf.large`), shared posts (`WatchPost.shared`), tickets, thanks, topic and age notice (`WatchAsides.kt`), who works on a list (`WatchListHead.faces`, `people`, `WatchVideo.addedBy`). The bell (`WatchBellLevels.kt`, `WatchBell.kt`) lacks only words and tests. Keeping a list has its request (`WatchActs.keepList`) and no button.
- **13, plan** (new `WatchChannelTabs.kt`): the outer `LazyColumn` holds banner, head, tabs and one `HorizontalPager`, as high as the view less `WatchLook.touch` in whole pixels; each tab its own inner list. Nested scroll moves the outer list first on the way up and hands on what is left. Once a sideways row has moved in a gesture, the rest of that gesture is swallowed; a row that cannot move lets the tab turn. A tab loads only at `settledPage` or on a tap. Reduced motion: no pager scroll, a drag switches at once. `WordTabs` gets an optional position; its default stays (`WatchPlaces` uses it). Keep a channel in `WatchModel` for about 10 minutes, so coming back keeps the place.
- **The rest:** `WatchAsideParts.kt` for the cards (`contentType "card"`, or previews miss them); `WatchPostCard` draws itself inside a frame for the original; keep a list from `ListHead` and the list's menu, then `model.forget("playlists")`, not for `RD…`, own lists, `LL`, `WL`; signed out on the phone. Own videos: channel id from `account/account_menu`, uploads `UU…`, entry in `LibraryPlace`.
- No sample for topic details, age notice, collaboration and tabbed headers: by name only. Tickets were seen only under a video.

## accounts

**Do not join this branch into a build until `WatchApp` is done.** `WatchApp` in `WatchShell.kt` (line 106) still takes `YouTubeMusicProvider.shared(context)`. Once Listen changes account or signs out alone, Watch's player, history, bells and downloads would use Watch's own session while its pages show Listen's: two accounts mixed. `WatchAccounts.seen()` and `left()` are written for it; nothing calls them.

**Design:** as long as nobody asks for anything else, Watch uses Listen's session. When the two part, Watch gets a second `YouTubeMusicProvider` with its own `ProviderSessionManager` (preferences `provider_session_watch`) over the same Google cookies, since Google holds several accounts in one sign-in and each side names its own. When both use one account again they become one session again. Riff Lite is meant to behave as before.

- **Written:** the session core, the seams in both `Edition.kt`, the shared account pages (`AccountSide.kt`, `AccountScreen.kt`), Watch's side (`WatchAccounts.kt`), and Watch's account in `WatchTold`, `WatchKeepPlan`, `WatchNews`, `WatchRemind`, `Edition.watched`. Whose stream to ask for now goes by the item, not by guessing from its id (`providerOf`, `cacheScope`; used in `PlaybackSources`, `QueueCoordinator`, `MusicPlaybackService`, `CatalogQueueHandoff`).
- **Faults of the first half, mended but untested:** a session of Watch made without need took itself for signed in as account 0; an unverified side counted as signed out, so its cookies could be cleared; signing in anew from Watch left Listen's expired session; giving Watch's account to Listen could overwrite Listen's with an unusable one; the two could write over each other's fresher cookies (one lock now); several in `AccountFlow`.
- **Left, in this order:**
  1. `WatchApp`: provider from `WatchAccounts.get(context)`, `seen()` on start, `left()` on stop; `WatchScreen` gets `accounts: WatchAccounts? = null` before `onListen`. Coming back to the app must still reach Listen's provider (`onAppReturn`).
  2. Stop the playing video when Watch's account changes (in the effect that calls `model.adopt()`; not for the user's own server).
  3. The page over `WatchScreen`: `AccountFlow(WatchAccountSide(…))`, state `WatchNav.account: SignInAsk?`, taking all touches, without bar and player under it. `AccountSide.take(account)` takes over what the other side already uses without asking Google.
  4. You: saved accounts to switch to directly, add or sign in, manage, sign out. Keep the tag `watch_you_switch`.
  5. Watch's look, not begun: a glass screen with two very round and two sharper corners and a play sign; lights run along its edge (`PathMeasure`, one `Path` reused), it fills while the account is checked, turns over to the face, and goes out like an old television when signing out. Pools of colour stand still and are the only part the glass reads; the trails are arcs in a layer of their own. Still with reduced motion. `SignInLook` needs an `onAccent` colour. The owner likes it dynamic, colourful, round and sharp, not basic or flat.
  6. `watch_accounts.xml` is empty; no tests. The brief lists the tests; first of all, a session stored by test build 12 must be read as before. `SignInScreensDeviceTest` probably needs one more tap in the full edition.
- `tmp/t13-briefs/accounts-next-step.sh` is the helper's next step, which never ran.
- **Check first when compiling:** the conditions around `transition(…) { } !is Committed` in `WatchAccounts.kt`, the dialogs at the end of `AccountScreen.kt`. The diff was not reread, and this is the sign-in: read all of it.
- **Known limits:** when cookies changed and Google's list cannot be read, that side asks to sign in again; so does a channel that is not in Google's list. When the sides become one while a video plays, YouTube may be told twice that it began. Downloads stay visible in Watch whichever account it uses.
- **Not known:** whether Google keeps the first account signed in when a second is added. Only the owner can try it, with two accounts at once, signing out of one and of both, and an update from test build 12 that must stay signed in.

## Decided without the owner (open to change)

- One bell sign: rings with All or Riff's own notices, plain with Personalised, crossed out when both are silent. A channel followed just now counts as Personalised.
- Back from a page opened out of a video returns to the open video, except after a Short.
- YouTube's other searches and the channel's card show under "All" without filters only.
- Jump ahead takes the place of speed and quality while it shows. Two hidden pages for proofs may stay open.
- Timed comments cannot be liked or answered; YouTube's own translation goes before the phone's; leaving the app stops a voice reply and leaves the video paused.
- Signed out, the list of accounts stays in the full Riff; removing an account always asks first; when Listen changes account or signs out alone, Watch keeps its own; signing in while both sides are signed out signs in both.
- Listen's films keep Watch's text sizes; the note about one tap comes after two uses.

## Only the owner's phone, signed in, can show

Searches filling up; a sound page; "My Mix" and going on in a mix; the bell's levels; keeping a list; a shared list's head; voice replies; everything in live chat that sends; start time after changing between song and video (`adb logcat -s RiffWatch`). Nothing was asked of YouTube tonight by these helpers, and nothing was tried with an account.

## Rules that still stand

- No full checks (PR lane, full lint, emulator lanes) until all features are final.
- No publishing, pushing or tags without the owner's word, and nothing written to their YouTube account to try it. The go-ahead to use their account was for one recording; ask again. When YouTube refuses, stop.
- Never `gradlew --stop`; do not build while the emulator runs. Leave the main checkout (`feature/desktop-revamp`) and the worktree `nice-dhawan-1ab6e0` alone.
- Set aside, not to be offered again: Riff island, making or uploading videos, Listen Together, new-release alerts, a native Super Thanks or Join sheet. 1.0 is one release.
- A commit hook of the repository rewrites the credit line of commits; that is intended.
