# Fixes and features after test build 12 (owner, 25 December 2026)

**Not started.** The owner first wants to know what else can be read from YouTube, and picks from the list below. The owner's points, shortened:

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
