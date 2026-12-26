# Fixes and features after test build 12 (owner, 25 December 2026)

**Built on 26 December 2026 as test build 13** (`artifacts/test-builds/riff-1.0-test-13.apk` in the main checkout), on the owner's phone since 26 December, 07:05; see "State of test build 13" at the end. The owner chose everything: the 13 points and all of the list below ("Everything"). The owner's points, shortened:

1. Search history still does not show.
2. Loading a video takes a little too long.
3. A setting for the switch icon at the top right: one tap goes straight to the other side. Off at first, but the user is told that it exists.
4. Listen's font 10% larger, rounded up.
5. Listen's skeletons look like the page that is about to come.
6. The dislike count goes up by one when the user dislikes, and down by one when they take it back, as a sign for the user only.
7. "Original sound" opens a page that only says Shorts and shows nothing.
8. "Jump ahead" at the right side, not in the middle.
9. The quality button in the player is too close to the button that shrinks it: equal distances.
10. Mixes open in the background and show nothing: shrink the player so that the user sees it, and make it work.
11. Sign in, sign out and change account in Watch too, with animations of its own.
12. What else can be read from YouTube (below).
13. Swipe between the tabs of a channel's page.

## Decided by the owner (25 December)

- **1:** the searches made in YouTube are the ones missing; Riff's own show.
- **2:** the picture starts late; the page under it is not the trouble.
- **3:** one tap plays a short animation. Holding the icon still opens the Listen/Watch screen.
- **4:** all of Listen, the player, lyrics and settings with it, **and Riff Lite too**.
- **6:** from dislike straight to like, both counts change: one dislike less, one like more. On the screen only.
- **9:** it is full screen, beside the button that leaves it.
- **10:** a tap on a mix shrinks the video and opens the mix's list; it plays when a video is tapped. Playlists and channels opened from under a video do the same.
- **11:** one list of accounts for both sides: whoever signs in on one side finds the account on the other too. Each side uses the one it wants, so Listen and Watch can be on two accounts at the same time.

### Point 11, how it can be done

`ProviderSessionManager` knows one account at a time: `authUser` (its place among the accounts of one Google sign-in), `dataSyncId` and the cookies. `sessionAccounts()` already lists the accounts in the cookies. All accounts of one sign-in share the cookies and differ in place and channel alone, so Watch needs a session of its own (`authUser`, `dataSyncId`, the channel, `authRevision`) over the same cookies, and what it keeps on the phone must go by its own account. To mind: what is played in Watch is asked for and reported with Watch's account, also in the shared playback service; signing out on one side leaves the account in the list; taking an account off the phone ends it on both sides, and Google's web sign-in may only be able to end all of them together.

## What the phone's log of test build 12 says

Counts only. The account's history loads (154 videos and 46 Shorts in the first part), and every report of what was watched was taken by YouTube (204). The inbox came back with 0 rows. The log began at 21:24 and holds no line about searches, so the cause of point 1 is open.

## What YouTube sends and Watch does not read

Compared on 25 December: the 589 parser classes and the request paths of YouTube.js (main), and 73 saved answers of YouTube with 344 kinds of element, against the names in Watch's code. 238 kinds are not named there; most are layout, menus, buttons and advertisements. Every candidate was then looked for by hand. The saved answers are all signed out, so what only an account gets can be missing here.

| Part | Not read |
|---|---|
| Account | the bell's levels at YouTube (`notification/modify_channel_preference`), the list of accounts (`account/accounts_list`), own videos, memberships, bought films |
| Playlists | keeping someone else's playlist, who works on a shared one |
| Video page | chips over the suggestions, a course and one's progress in it, featured video in the description, the licence line, merchandise (`merchandiseItemRenderer`) |
| Comments | pictures, voice replies, the mark of a Super Thanks, comments tied to a moment, translation in place |
| Live chat | paid messages pinned on top (ticker), polls, the way to another stream (redirect), the AI summary, notices such as slow mode, reactions, emoji picker with the channel's own, menu of a person (report, block), leaderboard |
| Channel | the video it plays on top, tickets, thanks to members |
| Posts | shared posts (`sharedPostRenderer`) |
| Search | the card of a channel on top (`officialCardViewModel`) with its shelf, refinements |
| Other | clips, help panels in a crisis |

## What a signed-in account gets (recorded 25 December)

On the emulator, signed in by the owner, with a recorder that kept only the names of fields and how many there are (62 answers and a few more; `tmp/shapes2`, not in git). Only reading questions were asked, none was refused, nothing was played or searched. Riff's data on the emulator was wiped afterwards and the recorder taken out of the code (`tmp/recorder`).

- **1, searches:** they do come: 15 lines of the account's own. But Riff reads a whole page of YouTube first (812 KB of `/account`) for the token of the search field, and had the list about 12 seconds after the tap on the emulator. The question belongs to the open search page, so leaving it ends it, and it begins anew the next time. Very likely that is why the owner never saw them; not proven on the phone. Fix: fetch the token ahead, outside the page, keep it and the list for the next time.
- **7, original sound:** the button opens a panel (`engagement-panel-shorts-audio-pivot`) that comes with the Short's own answer (`reel/reel_item_watch`) and goes on with a token. Watch asks a page `FEsfv_audio_pivot` with an address it makes up itself. Read the panel instead.
- **10, mixes:** `browse` with `VLRD…` gives only an alert. `next` with `videoId` and `playlistId=RD…` gives `playlistPanelRenderer` with 25 `playlistPanelVideoRenderer`; `RDMM` ("My Mix") too, without a video. Not every video has a mix.
- **Inbox:** no fault. YouTube sends its own notice that there is nothing (`backgroundPromoRenderer`). Show that notice's words.
- **11, accounts:** `account/accounts_list` answers with the channels of the one Google account, each with name, handle, picture and `selectActiveIdentityEndpoint`.
- **They answer signed in:** memberships (`FEchannel_memberships`), clips (`FEclips`), films (`FEstorefront`), YouTube's notification settings (`SPaccount_notifications`). `FEmy_videos` does not (400).
- **Seen now, not read by Watch:** chips over the suggestions (`relatedChipCloudRenderer`), the feed that is described in words on YouTube's own Home (`feedCustomizationFormViewModel`), reactions, emoji picker and the menu of a person in the live chat, products in a video, a playlist in the description.

## Who writes what

The rules are those of [test build 12](watch-fixes-test-12.md) ("Rules for every part"). Nobody asks YouTube anything this time: the shapes are in the recording and in the saved answers, and the owner's account is not used.

| Part | What | Words |
|---|---|---|
| listen | 3 (one-tap switch), 4 (font), 5 (skeletons) | shared `strings.xml` or `edition.xml` |
| video | 2 (picture sooner), 6 (dislike count), 8 (jump ahead), 9 (spacing in full screen), chips over the suggestions, products and merchandise, featured video and playlist in the description, course, licence line, help panels, translation of a description in place | `watch_video.xml` |
| find | 1 (searches), 7 (sounds), 10 (mixes and shrinking the video), the channel's card and refinements in search, clips, memberships, bought films, the inbox's own notice, YouTube's notification settings, the feed described in words | `watch_find.xml` |
| talk | comments: pictures, voice replies, mark of a Super Thanks, moments, translation in place; live chat: polls, pinned paid messages, reactions, emoji picker, notices, a person's menu, summary, leaderboard, the way to another stream | `watch_talk.xml` |
| pages | 13 (swipe between tabs), the video on top of a channel, shared posts, the bell's levels at YouTube, keeping someone else's playlist, who works on a shared one, tickets, thanks to members, own videos | `watch_pages.xml` |
| accounts | 11, by the main session after the others are known | `watch_accounts.xml` |

Everything that changes something at the account only on a tap, never tried while building.

## State of test build 13 (26 December 2026)

All 13 points and the extras of the table above are built, joined on `feature/riff-1.0`, and compile in both editions. The focused round ran 1,424 tests: 2 failed and both passed when run alone (a wait of 10 seconds that a busy computer overran, and a test that looked before the page had caught up); both tests were mended. Static checks: 0 findings. No full suites, lint, PR lane or emulator lanes: the owner wants those once all features are final.

**Seen working on the emulator, signed out:** the chooser, one tap and holding the icon, the hint about one tap, Listen's larger words, the placeholders of Home and Search, equal distances of the buttons (upright and full screen), "Jump ahead" at the right, a mix opening its list over the shrunk video, swiping a channel's tabs both ways, the page of an original sound, comments, the sign-in page of Watch.

**The start of a video, measured there:** 1.3 to 2.0 seconds from the tap to the picture for ordinary videos (about 0.55 s YouTube's answer, 0.1 s the player, 0.25 s the decoder, the rest the first piece of the picture); one music video took 2.6 to 5.8 s. **Why some stay slow:** innertubex hands on a piece of the picture only when it is whole, and one piece is about five seconds of video, 2 to 4 MB at 1080p. Showing it while it arrives needs an own copy of that library; not begun, the owner's choice.

**Found and mended while looking:** a mix or a long list ended with the last video that was loaded; Home's speed dial jumped down when "Moods" came; links to a channel by its name (`@name`, `/c/`, `/user/`) did nothing; "Accounts" on You opened a menu with one line when no account is kept, now it is "Sign in" and opens the page at once.

**Only the owner can try, signed in:** the searches made at YouTube; two accounts at once, signing out on one side, removing an account, and that the update stays signed in; whether Google keeps the first account signed in when a second is added; everything in live chat that sends; the bell's levels, keeping somebody's list, YouTube's notification settings, own clips and memberships; likes and dislikes moving the counts.

**Known limits:** downloads stay filed under Listen's account. The feed described in words on YouTube's Home can only be opened at YouTube. Help panels, licence rows and the chat's leaderboard are read by their names alone, no real answer with one was ever seen. YouTube offered no mix under a video while signed out, so a mix was opened by its link.

**Added the same night (owner: "riff combined suggestions as part of the playlist itself"):** the page of a playlist has two ways on, one after its videos and one straight among its sections, which leads to what YouTube proposes. Riff took the last one it met, so the proposals followed as if they were in the list, and of a list longer than its first page the real rest was never asked for. Now they stand below the last video under "Suggested videos" and each plays by itself; "Play all", shuffle, search and the count leave them out. The shape is known from an open-source reader of the same pages and from made-up answers in the tests; **the owner's own list has not been seen with it**. Seen on the emulator, signed out: a public list ends with its last video.
