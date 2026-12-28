# Watch redesign after the YouTube app

Asked for by the owner on 24 December 2026: a slight redesign of Watch to resemble the real YouTube app, with the gradient background that Morphe offers.

## Order of work

1. The sections below are agreed.
2. For each section the owner gives the go-ahead with the phone attached. The owner opens the page in YouTube; Claude takes screenshots, scrolls, and opens menus that only show something. Nothing is played, liked, followed or changed.
3. Notes for each section go into this file: sizes, spacing, order, colours, motion. No names, channels or other private details. Screenshots stay in `tmp/redesign/` (not in git) and are deleted when the redesign is done.
4. Work starts only on the owner's separate go-ahead after all sections.

## Sections

| # | Section | What to look at | Riff's files | State |
|---|---|---|---|---|
| 1 | Home and the bars | top bar, chips, video cards, Shorts row, bottom bar, a card's menu | `WatchHome`, `WatchParts`, `WatchShell` | captured 24 December |
| 2 | Video page | title, channel row, buttons, comments card, up next, description | `WatchVideoPage`, `WatchBesides` | captured 24 December |
| 3 | Player and full screen | controls, seek line, settings sheet, quality, speed, small player | `WatchStage`, `WatchFull*`, `WatchOptions` | captured 24 December |
| 4 | Comments and live chat | sheet, replies, topics, hype, writing | `WatchTalk`, `WatchTopics`, `WatchChat` | captured 24 December |
| 5 | Shorts | buttons, name and title, seek line, comments | `WatchShorts` | captured 24 December |
| 6 | Subscriptions | channel row, filters, videos, posts, all subscriptions | `WatchLists` | captured 24 December |
| 7 | Channel page | banner, name, tabs, each tab's list | `WatchChannelPage` | captured 24 December |
| 8 | Search | field, recent, suggestions, results, filters | `WatchSearchPage` | captured 24 December |
| 9 | You and its lists | You, History, a playlist, Watch later, downloads | `WatchYou`, `WatchLists`, `WatchKeep` | captured 24 December |
| 10 | Menus and small parts | menus, sheets, short messages, loading, empty and error pages | `WatchGlass`, `WatchOptions` | captured 24 December |

Not among them, because YouTube has no counterpart: the intro, the Listen/Watch chooser, Jellyfin. Watch's settings keep the glass the owner asked for on 24 December.

## The gradient

Morphe has three effects ([its own descriptions](https://github.com/MorpheApp/morphe-patches/blob/main/patches/src/main/resources/addresources/values/youtube/strings.xml), read 24 December):

- **Interface ambient colors:** a soft glow at the top of Home and channel pages, from their thumbnails, banner or avatar. Its changelog also names playlists, history, downloads and subscriptions.
- **Enhanced Ambient mode:** the video's colours light the whole video page and the black bars.
- **Shorts ambient mode:** a glow in the dark areas around a Short.

The owner means the second, the one on the video page (24 December: "the glow effect isnt available in home, only in the video section"). Home and the other pages get no glow and stay `#000000`. Riff writes its own version and copies no code. Measurements are under section 2.

## Notes by section

### 1. Home and the bars (24 December; the Morphe build of YouTube, dark, screen 1080 × 2400 at 2.75 px per dp)

- **Page:** `#000000`. White is `#f1f1f1`, second lines `#aaaaaa`.
- **Top bar:** logo on the left; cast, create and search as plain line icons on the right, no rings around them. No page title.
- **Chips:** a compass button first, then "All" and the topics. 32 dp high, corners about 8 dp (not pills), 8 dp apart, the row 12 dp from the edge. Resting `#1a1a1a` with white words; chosen `#f1f1f1` with black words.
- **Scrolling:** down hides the top bar, the chips and the bottom bar; up brings all three back at once, over the list. Tapping Home goes to the top.
- **Video card:** picture as wide as the screen, 16:9, square corners. Length bottom right on a dark rounded badge. Below: round face 36 dp, 12 dp from the edge; title from 56 dp, two lines at most, about 16 sp with 20 sp lines; one line for channel, a small play outline with the views ("697K"), age ("4mo ago"). Three dots lie flat, level with the title's first line.
- **Playing card:** sound, captions and faster buttons down the right side, on dark discs that fade after a moment; time left counts down; a red line with a dot under the picture. The area below the picture is tinted with a very dark tone of the picture (`#1c0d02` for an orange one) with round lower corners of about 16 dp, then 8 dp of black before the next card. Cards that do not play stay black.
- **Mix:** picture 12 dp from both edges, corners about 12 dp, two stacked edges on top in the picture's tone, a "Mix" badge, no face.
- **Post in the list:** face, name and age on two lines, a grey "Subscribe" pill, dots upright; words; picture as wide as the screen; a row of like, dislike, download, share, quote and comments.
- **Menu of a card:** a floating panel beside the dots, not a sheet: `#000000`, about 267 dp wide, corners about 12 dp, rows 48 dp with a line icon and 16 sp words, no shade over the page. Order: play on another device, play next, play last, Watch later, playlist, download, share, not interested, don't recommend channel, report.
- **Bottom bar:** as wide as the screen, 48 dp, dark and slightly see-through with what is behind it blurred (about `#191919`). Five tabs, icon over a small word: Home, Shorts, Subscriptions, Notifications, You (the account's picture). The chosen icon is filled, no pill or colour. A red dot marks news.
- **Small player:** a floating card at the bottom right, 192 × 108 dp, 8 dp from the edge and the bar, corners about 12 dp, play and close on it, "Continue watching" below.

*Not seen:* a Shorts row (none came up). There is no glow on Home.

*To settle before the work starts:* YouTube's bottom bar is flat and as wide as the screen; Riff's is the floating glass one the owner chose to keep.

### 2. Video page (24 December; same phone and build)

- **Picture:** touches the top edge of the screen, no status bar, 16:9, as wide as the screen. A thin line with gaps for the chapters lies on its lower edge.
- **Title:** one line, bold, about 18 sp, 12 dp from the edge; what does not fit fades out. Below it one line: the handle in white, then views, age and a hashtag in grey, "more" in white at the end. The title or "more" opens the description.
- **Buttons, one row that slides:** face, Subscribe (white pill, black words), like with its number, a thin divider, dislike with its number, share (icon only), Ask (a star, icon only), then with words: Download, Save, Thanks, Report. Pills 32 dp high, about 7 dp apart. The face and Subscribe slide away with the rest.
- **Card below:** 12 dp from both edges, 82 dp high, corners about 12 dp, 14 dp under the buttons. Its pages slide sideways, with small marks at the top right (the current one is longer): Comments with their number and one comment in two lines; membership; Ask with "Summarize the video".
- **List below:** starts 16 dp under the card, no heading; the same full-width cards as Home, posts among them. Once it is scrolled, a row of chips (All, From this channel, Related, For you) stays under the picture.
- **Description:** a sheet under the picture that keeps playing. A short bar on top, the title in full (two lines), a close button that gets a round ground once the page is scrolled. Three numbers beside each other: likes, views, date. The words in a rounded card with "more". Then chapters (cards that slide, the current one with a white edge, times below), transcript (a wide outlined button), the channel with two outlined buttons, "Video details" as rows with name left and value right. "Summarize the video" floats at the bottom.

**The glow, measured**

- It lies behind the whole page: title, buttons, list and the description sheet, down to the bottom edge. Pictures lie over it; there are no black blocks behind words.
- It is the picture, mirrored downwards and strongly blurred: right under the player its colours are those of the picture's lower edge at the same place from left to right (about 90 % as bright), further down those of the picture's middle, then almost even (about 80 %).
- **Pills and cards** are white at about 10 % over the glow, so they take its tone. Subscribe stays white.
- **Scrolling or touching** dims it to about a quarter; it stays so for about 2 seconds and then rises evenly within about 2 seconds. It follows the scene smoothly, without steps.
- On bright scenes it was so bright (`#beae97`) that grey words could hardly be read. Morphe has "Keep text readable" against that. Riff should limit the brightness by itself.

*For Riff:* the video lies in a SurfaceView, which glass must never record. A very small copy of the picture a few times a second (`PixelCopy`), smoothed between copies, gives the same look; to be measured for its cost. Off while the video is paused in the background, and in battery saver.

### 3. Player and full screen (24 December; same phone and build)

**Controls on the video page** (a tap shows them; the picture gets a little darker, the glow stays as it is)

- **Top row**, eight icons evenly apart, no discs: arrow down, SponsorBlock's shield (Morphe), download (Morphe), autoplay switch, cast, captions (filled while on), settings, a cross that clears the controls (Morphe).
- **Middle:** previous, 10 s back, pause, 10 s on, next. Pause on a dark disc of 56 dp, the others 40 dp, evenly spread over the width. Previous is faint where there is none.
- **Bottom row, just above the line:** time as "4:55 / 13:19" in a dark pill, the chapter's name in a second pill with an arrow, then speed ("1.0"), quality ("1080") and full screen as dark discs of 36 dp.
- **Line:** on the lower edge of the picture, red up to the place with a round red dot of about 12 dp, light grey for what is loaded, gaps between chapters. Without the controls the line stays, thin and white instead of red.

**Settings:** a black panel (`#000000`) that floats 8 dp from the sides and the bottom, corners about 12 dp, a short bar on top; the page behind goes dark. Rows 48 dp: line icon, name, value in grey with an arrow. Order: Video effect (a thin line below it), Quality, Playback speed, Captions, Audio track, Lock screen, On-the-go, More. More: Loop video and Stable volume (switches), Sleep timer, VR, Help. Back closes all of it, not one step.

- **Quality:** the heading says what plays now; sizes one under another, a tick before the chosen one; a note that it counts for this video only.
- **Speed** (Morphe's): the number large on top, a line between a round minus and plus, then all speeds as pills in rows of five, 0.25 to 8.

**Full screen, on its side**

- The picture is fitted, not cut. **The glow fills the black bars** at its sides, brightest beside bright edges.
- Top left the title in bold (one line, fades out) with the handle below; the same icons on the right.
- Time and chapter above the line on the left; speed, quality and leaving full screen on the right. The line begins and ends about 44 dp from the edges.
- Below the line one row of icons without words on a faint dark ground: like, dislike, comments, save, share, Ask, three dots; on the right "More videos" with a small picture.
- **More videos** covers the lower part: title, channel with Subscribe in an outlined box, then cards with rounded corners that slide sideways; a cross closes it.
- Settings are the same panel in the middle, about 384 dp wide.

**Small player:** as under section 1. While it plays: pause top left, close top right on dark discs, a red line on its lower edge, captions stay. The way there: the arrow or Back.

*Morphe's own parts* (shield, download, switch-off cross, speed pills, numbers for speed and quality) are not YouTube's; Riff has most of them already and keeps them.

### 4. Comments (24 December; same phone and build)

- **Way in:** a tap on the comments card. The sheet rises to the picture's lower edge; the picture stays whole and goes on playing. Pulling the list down past its top, the short bar, the cross or Back closes it.
- **Ground:** the glow runs behind the sheet too, but dimmer than on the page; no black sheet.
- **Head:** "Comments" in bold, about 20 sp, without a number; on the right plain icons: guidelines (i), search in comments, cross. Below, chips as on Home (32 dp, corners about 8 dp): Top, Newest. A hairline under them. Scrolling hides the chips; the head stays.
- **Comment:** round face 24 dp, 12 dp from the edge; handle and age in grey on one line ("· 4mo ago", "(edited)"), three flat dots at the right; words from 48 dp, about 15 sp with 20 sp lines, four lines and then "Read more" in grey. Below: like with its number, dislike, reply as line icons, no words. A heart of the channel is its small face with a red heart, in the same row.
- **Replies** stand open under a comment: the first is shown at once. Thin grey lines with round corners lead from face to face. Each step moves 24 dp to the right, with a face of about 16 dp. "More replies ⌄" and "9 replies ⌄" open more in place, in white, not in colour. In the fourth step "3 replies ›" leads to a page of its own. A reply by the channel shows its face before "1 reply".
- **Named people** in the words are blue (about `#3ea6ff`).
- **Writing:** a rounded field ("Comment...") fixed at the bottom over a hairline, white at about 10 %.
- **Menu of a comment:** a black panel that floats 8 dp from the edges at the bottom, as the player's settings: Share, Save, Report.

**Hype** (from a recording of the owner's own scrolling; a video three days old)

- It is no part of the comments sheet: it is the second page of the card under the buttons, which slides sideways: Comments, Hype this video, Ask. All pages have the same height; three dots at the top right, the current one drawn out.
- The page: "Hype this video", below it the coloured star (orange, pink and yellow, the only colour on the card), the points in bold ("5,700"), on the right the pill "Leaderboard".
- **Leaderboard** opens a page of its own on pure black; the video shrinks to the small player and plays on. "Charts" large, tabs "Music & Podcasts" and "Hype" (white line under the current one), one line of explanation, chips by kind (All, Gaming, Sports, Music, Food ...), then a numbered list: large number on the left, picture of about 180 dp with round corners, title on one line and channel below, three dots. Opening the small player leads back to the same page of the card.
- What follows a tap on the star was not recorded.

**Topics: decided by the owner (24 December).** In Riff the card's pages are Comments, Hype and **Topics**; Topics takes the place YouTube gives to Ask here (the owner knows Topics from that place). Same height, dots and sliding as the other pages. A page YouTube has nothing for is left out. No screenshot of Topics is needed.

**Live chat** (24 December, a stream with about 370 watching)

- Same sheet as the comments: up to the picture's lower edge, the glow dimmed behind it, short bar, cross.
- **Head:** "Live chat" in bold; below it in grey the chosen filter ("Top messages") and a small person with the number watching. On the right the filter's icon and the cross. No chips.
- **Lines:** face 24 dp, handle in grey, then the words in white on the same line, further lines under the handle; 32 dp from one one-line message to the next. Members' names green with their badge behind; the channel's own name black on a white rounded label with its tick. Emoji and stickers somewhat larger than the words.
- **Scrolling back:** a white round button with an arrow down, in the middle above the lower edge, leads to the newest; the chat waits meanwhile.
- **Pinned message:** a rounded bar at the **bottom**, over the writing field: face, name, one line that is cut off, three dots.
- **Writing:** where only subscribers may write, an (i) and "Subscribers-only mode" in grey instead of the field.
- **Filter:** the black floating panel, "Chat filter", two round choices with a line of explanation each: Top messages, All messages.
- **Player of a live video:** "Live" with a red dot in the pill in place of the time; line red to its end; captions faint where there are none. Below the title "368 watching" in place of views. Marks on pictures: red rounded "LIVE".
- The card under the buttons has other pages here (membership first); its chat page was not seen.

*Against Riff now:* Riff's head has no number watching, the filter is a row of chips, the pinned message sits on top and is shown whole, and the way to the newest is a pill with words. The colours of names are there already.

*Not seen:* the writing field while open, paid messages.

*Against Riff now:* Riff's sheet is black and shows the number beside the heading; replies are closed at first and their button is blue; three steps are drawn, deeper ones stay on the third.

### 5. Shorts (24 December; same phone and build)

- **Picture:** whole, not cut: a 9:16 Short starts about 63 dp from the top and ends about 60 dp above the bottom bar; pure black around it. A Short of another shape lies in the middle. No glow. The bottom bar stays, black.
- **Top:** while it plays only plain icons at the right: Ask (not on every Short), search, three dots. No heading.
- **Paused** (a tap): a dark disc of about 72 dp with the pause sign in the middle; at the top "Shorts" in bold, a speaker, and a sliding row of see-through pills: Subscriptions, Live, Lens and more. They go when it plays on.
- **Buttons at the right:** line icons of about 24 dp without discs, centre 32 dp from the edge, one every 60 dp, words or number below at about 12 sp with a soft shadow: a **heart** with the likes, comments, save (with its number), share, remix; at the bottom the sound's picture as a square of 32 dp with round corners and a white edge. No dislike. "Clear Screen" and "Download" are Morphe's.
- **Bottom left:** face 32 dp and the handle, one line of title that is cut off, below it grey pills of 24 dp: the video it belongs to with a small play sign, or the sound with a note, "New".
- **Line:** thin, over the whole width, right on the bottom bar; red, always there; its round red dot goes about two seconds after a touch.
- **Comments:** the Short shrinks and stays whole above the sheet (sheet from about 262 dp down), plays on; ground pure black. Head: "Comments" with the number in grey, icons for order, search and a cross. No chips. The rest as under section 4.
- **Menu:** the black floating panel, in two parts with a thin line: speed, autoplay, copy link, download; then description, clear screen, captions, quality, not interested, don't recommend this channel, report, feedback. Rows 48 dp; the value stands after the name or at the right.

**Liking** (two Shorts liked with the owner's word, recorded)

- **The heart button:** the outlined heart goes, a small picture that fits the video turns up in its place (a spoon and fork on a cooking Short) with short red and pink strokes flying outwards, about 0.6 s; then a full white heart springs in, a little too large at first, and stays. It is white, not red.
- **Double tap:** the picture appears where the finger was, a little above it, about 60 to 70 dp wide. With a picture of its own: the same spoon and fork with strokes, about 0.75 s. Without one: a full heart, red running to pink at the top right, slightly tilted; it grows within about 0.25 s, stays, and fades, about 1.2 s in all. The button turns to the full white heart at once, without its own animation, and the number goes up by one (11 to 12).
- A double tap on a Short that is liked already shows the picture again and leaves it liked.

*Not seen:* Subscribe (not shown on these three), the sound's page.

*Against Riff now:* thumbs instead of a heart, with a dislike and its estimated number; three dots at the bottom of the row of buttons instead of the top; no save there; no heading and pills when paused.

### 6. Subscriptions (24 December; same phone and build)

- **Top:** the same as Home (logo, cast, search), no heading of its own. It scrolls away with the faces and chips; the bars hide going down.
- **Channel row:** faces 56 dp, one every 72 dp, the name below at about 12 sp, cut off. "All" in blue stands fixed at the right end while the faces slide.
- **Chips:** All, Today, Videos, Shorts, Live, Podcasts, Posts, Continue watching, Unwatched; last "Settings" in blue without a ground.
- **List:** cards as on Home, over the full width with no gap at the sides; the watched part as a red line. No headings by day. A preview plays by itself in the first card, without sound, with the time left counting down.
- **Shorts** as a row in between: the red Shorts sign, "Shorts" with an arrow; cards about 166 by 276 dp, corners about 8 dp, title and views on the picture, three dots in its corner.
- **Post:** no card around it. Face, name and age, three dots standing up; the picture over the full width; below like with its number and dislike on the left, on the right (download: Morphe's), share, quote, comments with their number as line icons. Then a grey rounded box "Comments" with one of them; a hairline ends it.
- **One channel chosen:** same page, its face with a white ring and its name in bold; heading with the channel's name and a back arrow; in place of the chips two grey pills of 40 dp side by side, "Visit Community" and "Visit channel"; then its Shorts two beside each other, then its videos.
- **All subscriptions** (from "All"): a page with one chip for the order ("Most relevant" with an arrow down), rows of 52 dp: face 36 dp, name, handle in grey, a grey pill with the bell and an arrow at the right.

*Not seen:* what the bell and the order open; the "Settings" chip.

*Against Riff now:* a heading of its own; headings by day; five filters (All, Today, Unseen, Live, Posts); posts in a card with their likes only; the chosen face has an accent ring and one pill "Open channel"; no page with all channels.

### 7. Channel page (24 December; same phone and build)

- **Top bar:** search in the channel, search, three dots. No name there at first; once the head has scrolled away the channel's name stands at the left (22 sp, not bold).
- **Head:** face 72 dp at the left; beside it the name in bold (about 24 sp), the handle in white, subscribers and videos in grey on one line. No banner and no description on this channel (they may be missing here, or be hidden by Morphe).
- **Subscribed:** one grey pill of 40 dp over the whole width: bell, word, arrow down.
- **Tabs:** plain words of about 16 sp, not chips; the chosen one white with a white line of about 2 dp under it, the others grey, a hairline under all. They stay below the bar while the list scrolls; the row slides so that the chosen one comes to the middle. Home, Videos, Shorts, Live, Playlists, Posts.
- **Order** under Videos, Shorts and Live: chips Latest, Popular, Oldest. They scroll away.
- **Home:** shelves with a bold heading with an arrow and a line or two of grey words; under it four rows (picture 160 by 90 dp, corners about 8 dp; title of two lines, channel, "234K · 3d ago"), then an arrow down in the middle that opens more.
- **Videos and Live:** rows, not cards: picture 176 by 98 dp, one every 105 dp, title of up to three lines, then views and age, words in the middle of the height; three dots at the right; the watched part as a red line.
- **Shorts:** three beside each other over the full width with hairline gaps, no round corners, only the views at the bottom left and three dots; no title.
- **Playlists:** rows as on Home; behind the picture the edge of a second one, its number in a dark pill; name, "channel · Playlist", "Updated 3 days ago".
- **Posts:** as under section 6, without a card; two lines of words and "Read more" in grey; several pictures one by one with "1/4" at the top right; a video as the full-width card of Home. The grey "Comments" box turns up under a post after a moment, with a field to write in where no comment is shown.

*Not seen:* banner, description, search in the channel, the three dots.

*Against Riff now:* the top bar has only Back; the tabs are chips and scroll away with everything; the shelves on Home slide sideways instead of standing as rows; Shorts are three beside each other already, with gaps, round corners and titles; name, handle, numbers, orders and the page about the channel are there already.

### 8. Search (24 December; same phone and build)

- **Way in:** the glass at the right of the top bar; a page of its own, no tabs at the bottom while typing.
- **Field at the top:** grey rounded bar of 32 dp from the left edge, "Search YouTube", a cross once there are words; beside it the microphone on a grey disc of 32 dp. On the results also cast and three dots.
- **Earlier searches** show at once, without a heading: rows of 48 dp, clock, words (up to two lines), a small picture of 64 by 36 dp with round corners from what was watched for them, and an arrow to the top left that puts the words into the field.
- **Suggestions while typing:** same rows with a glass in place of the clock and no picture; what was typed is thin, what is added is bolder.
- **Results:** the wide cards of Home, one under another, under the field, which stays. The first one plays its preview without sound, with sound, captions and speed at its right side; its card has a dark tint of its picture's colour and round lower corners. Music has a note before its length; a live channel's face a red ring with "LIVE".
- **Chips** (All, Shorts, Unwatched, Videos, Recently uploaded ...) under the field, as on Home; they were not there when the results came and turned up on scrolling back up. The tabs at the bottom come and go in the same way.
- **More filters** are behind the three dots: a small black list ("Search filters", "Help & feedback") and then a black window in the middle: Type, Duration, Upload date, Prioritize as rows with their value and an arrow; Features as pills with a blue edge (Live, 4K, HD, Subtitles/CC, Creative Commons, 360, VR180, 3D, HDR, Location, Purchased); Cancel and Apply in blue.

*Against Riff now:* the field stands at the **bottom**, over the tabs, as in Listen; a heading "Search" and one over the earlier searches; no pictures beside them, and a cross that removes one in place of the arrow; chips of kinds over the field, without Unwatched; no window with filters by length, date or features; suggestions in one weight.

### 9. You and its lists (24 December; same phone and build)

- **You:** "Accounts" in an outlined pill, search and settings at the right, which stay while scrolling. Face 72 dp, name in bold, handle in grey; two buttons side by side (white "View channel", outlined second one). "History" with an arrow and small cards that slide; "Library" with chips: order ("Recents" with an arrow down), Downloaded, Playlists, Music.
- **Library rows:** picture 147 by 82 dp with the edge of a second one behind it, a small sign at its lower right (thumb, clock, list), name and "Private · Playlist" in the middle of the height, three dots; one row every 107 dp.
- **History:** "History" large (about 26 sp); once scrolled it is in the top bar. A field over the full width, "Search watch history"; chips All, Videos, Shorts, Podcasts, Music; "Today" in bold; the day's Shorts as a sliding row (cards 107 by 160 dp), then rows as on a channel's Home with three standing dots.
- **Liked videos and Watch later:** no picture on top; the name large in the middle, below it number and "Private" in grey; chips at the left (Liked: All, Videos, Shorts; Watch later: the order, "Manual"); rows with picture 147 by 82 dp. Watch later has two short lines at the left edge to drag a row by.
- **A playlist:** picture over the width with 16 dp at the sides and corners of about 8 dp (a pen on it: own playlists), name in bold in the middle, face and "by ...", "Playlist · Private · n videos · n views" in grey; round grey buttons of 48 dp (add, edit, share, download) at the left and one larger round play button of 56 dp at the right in a pale tint of the picture; chip for the order; rows with the lines for dragging; below them "Suggestions" with a plus.

*Not seen:* what the order chips and three dots open.

*Against Riff now:* the You page is built the same way already, with private mode in place of the second button and the way to Listen. History has its heading and days, but the search behind an icon, no chips, and Shorts among the rows. A playlist's name stands at the left with "Play all" and "Shuffle" as pills with words; Liked and Watch later look like any playlist; no order, no dragging, no suggestions.

### 10. Menus and small parts (24 December; same phone and build)

- **Three dots on a card or row:** a black panel that opens beside the dots, as under section 1; the page behind stays bright. Rows 48 dp, line icon and words. On a video in History: play on another device, play next, play last, Watch later, save to playlist, download, share, remove from history. On an own playlist: play next, play last, delete, edit.
- **Choices** (order, filter, settings, a comment's menu): the black panel that floats 8 dp from the edges at the bottom, short bar on top, page behind dark; a tick before the current one; long ones end with a hairline and "Cancel". Library: Recents, A-Z, Z-A. Playlist: Manual, added (newest, oldest), most popular, published (newest, oldest).
- **Save to...:** the same panel, about half the page high: heading, round search field, rows of 64 dp with a small picture (edge of a second one behind it), name, Private or Unlisted, and at the right a bookmark that is outlined until the video is in it; fixed at the bottom a grey pill over the width, "+ New playlist".
- **Waiting:** a small blue ring in the middle of a new page.

*Not seen:* short messages at the bottom, empty and error pages, the account list (left out on purpose).

*Against Riff now:* Riff's sheets in Watch are solid already, but reach the edges instead of floating; the save list has round ticks instead of pictures and bookmarks, and no search; a playlist has no order.

## What to build, in this order

The owner gave the go-ahead on the night of 24 December; what was built stands under "Built" at the end. Focused tests, a debug build and static checks per step; no full checks.

1. **The font first** (see "The font" below), so that sizes and spacing are tuned only once; then the **shared parts:** the black floating panel and the small menu, chips, plain tabs, line icons, compact rows. All other steps use them.
2. **Video page:** order and sizes as noted, the sliding card with Comments, Hype and Topics, and **the glow** behind the page, the comments, the live chat and in the bars of full screen. Its brightness has a ceiling so that grey words stay readable; its cost is measured before it is kept; it can be switched off.
3. **Player and full screen.**
4. **Comments and live chat.**
5. **Shorts,** with the heart, the video's own like picture, and the big heart (in Riff's blue) where it has none.
6. **Home, Subscriptions, Channel page, Search.**
7. **You, History, playlists.**
8. **Hype inside Riff** (looked for in what YouTube sends the owner's phone; never guessed) and the owner's further bugs.

**The owner's rule (24 December): a 1:1 recreation of the app, with these exceptions.** Where a note above says Riff keeps something of its own look, this rule wins.

1. The tabs stay Riff's floating liquid glass.
2. Settings stay as they are.
3. YouTube's red becomes Riff Watch's blue, a bit darker than today (`WatchLook.accent`, now `#7CC7FF`; `#2F8FE0` picked by the owner from three shades). Seek lines and dots, watched parts, LIVE marks and rings, the dot of "Live", the big heart of a double tap and the strokes around a like all turn blue. YouTube's own blue words (links, "All", "Settings", "Apply") take the same blue.
4. Decided earlier and still standing: Topics in Ask's place in the card; the glow on the video page only; the phone's own font; pure black.

**What follows from 1:1 (Claude's reading, told to the owner):** no headings by day in Subscriptions; search field at the top; the heart in Shorts. What only Riff can do (dislike in Shorts, Shuffle, private mode, removing one earlier search, a channel's banner and description) is kept, but moved into menus or places where the page still looks like YouTube's. Riff keeps its own name at the top left, not YouTube's logo.

**Left out:** making videos and Remix, Premium and membership offers, Morphe's own buttons.

**To find out first:** whether posts bring comments and likes; bell settings; the Hype leaderboard; the order of a playlist and dragging in it (these change the account: made-up answers only).

## The font (decided by the owner, 24 December)

**Watch uses the phone's own system font. Listen, the intro and the Listen/Watch chooser keep theirs.** On the owner's phone YouTube draws its ordinary text in the phone's font (iQOO Sans; compared letter by letter, bold headings by eye only), not in Roboto or YouTube Sans. The system font does the same on every phone and adds nothing to the size. No code before the go-ahead for the redesign; then this is its first step.

**What to change** (`app/src/`, checked against `499654c9`):

1. `watch/WatchLook.kt`, 140-159: 14 styles name a font. Eleven go to one named value in `WatchLook` (`FontFamily.Default`); `choose`, `intro` and `introMore` stay. `onPicture` follows `tab` by itself.
2. **The chooser and the intro also borrow `WatchLook.button` (`SideChooser.kt` 156, 160) and `WatchLook.name` (173, the skip button).** They get styles of their own with today's values first, or they would change with Watch.
3. `watch/WatchShell.kt`, 178: a typography of Watch's own with the system font inside `RiffTheme`; `RiffTheme` itself stays.
4. Shared parts that name their font: `RiffMenu.text`, `PillAction`, `GlassSheet`, `ContentProblem`, `ContentEmpty`, `QuickTile`, `SettingsSearch`, `SleepTimerDialog`, `FullScreenAudioControls`, the captions in `RiffWords`; also `PlayerStatsStyle` (`PlayerStatsLine.kt` 43), if Watch shows it. Watch passes its font in, Listen's stays the default.
5. Letter spacing of `title`, `heading` and `page` starts at 0 and is compared with the screenshots.

**Never:** bundle a font, copy vivo Sans or YouTube Sans, name a maker's font in code, or change `InterFamily`, `InterDisplayFamily`, `SfProDisplayFamily` or `GlassTypography`.

**Check:** cut-off or wrapped words on tabs, chips, buttons, length marks, menu rows and titles of two lines, in Roboto (emulator) and iQOO Sans (the owner's phone), also with large system text; Medium, SemiBold and Bold still differ on the owner's phone; no Watch page shows the old font (menus, sheets, settings, empty and error pages); Listen, intro and chooser look as before. Focused tests only; ask before installing.

**Settings:** "stay the same" is read as layout and glass; Watch's settings take the new font and the new blue with the rest of Watch.

## Built (night of 24 December)

All eight steps, on `feature/riff-1.0`, not pushed. Compared with the screenshots on the emulator (Android 12, signed out).

**Icons (owner, the same night: "make the icons match exactly as they are").** `WatchSigns.kt` holds Watch's whole set: 24 squares, lines two squares thick with round ends, each drawn by hand and laid beside an enlarged screenshot. A chosen tab's icon is filled. Sizes follow the screenshots too: 24 dp in bars, menus, posts, Shorts and full screen, 18 dp under comments and in the row under a video, 16 dp for the thumbs there. The settings pages, the intro and the chooser keep their icons. What YouTube does not have (to Listen, shuffle, watch together, own server) is drawn in the same hand. The sign for Shorts follows YouTube's own mark; if Riff should not carry that in a public release, only `SHORT` in `WatchSigns.kt` changes.

**Found out**

- A channel's posts bring their likes and the way to their comments, also without an account. Likes are shown only; nothing is written under posts.
- What is put into a page late above the first thing that shows stays out of sight. The faces in Subscriptions and a channel's banner are therefore always there, empty at first.
- The glow took about 570 ms of processor time a second on the emulator, because each cell of its blur read the whole small picture. With the weights worked out once, down first and then across, it is about 70 ms. Not measured on a phone.
- Captions lay under the player's buttons; they rise now while the controls show.
- Live chat stood still when many messages came at once; it follows now until the user scrolls up (`WatchChatFollowTest`).
- A test build can compile, pass every test and still miss classes when two builds ran at the same time (344 were missing once, and Riff closed at the start). Compare the compiled classes with the app file before handing one over, and never run two builds of this worktree together.

**Decided without the owner (all open to change)**

- Bars: no compass on Home, no Podcasts chip in Subscriptions; its "Settings" chip opens Watch's settings; no face in Home's bar; the way to Listen stays in the top bar; the glass tabs leave while scrolling down, as the setting says.
- Small player: YouTube's floating card without glass; down closes it, up opens it.
- Video page: Hype left the row of buttons for the card; options reordered, with repeat, autoplay and the sleep timer under "More"; no "Video details", Lens or "Summarize" bar.
- Glow: held low enough for grey words; off in battery saver, with less motion, or by its switch.
- Comments: Topics and Hype stand beside Top and Newest; replies that came along are open; deeper ones open in place; no guidelines sign.
- Shorts: dislike in the three dots; no Ask, speaker, pills or picture of the sound.
- Search: Live, Channels and Playlists stay as chips; an earlier search is removed by holding it; its picture is kept on the phone only.
- Channel: banner and description stay at the top; long shelves show four rows and an arrow; search inside a channel.
- Lists: History has All, Videos and Shorts; a playlist has round Shuffle and Share and a large Play; no order, dragging or editing.
- All subscriptions: two orders of Riff's own; the bell only unsubscribes.
- Hype: the button shows only when YouTube itself sends a command for it.

**State:** test build 9 (commit `733a8afc`), installed on the owner's phone on 25 December. 511 focused tests passed; no full checks, as agreed. The screenshots in `tmp/redesign/` stay until the owner has looked at it, then go.

**Not seen or not tried:** anything that needs an account (feed, likes, comments, playlists, topics, hype); font weights and the glow's cost on a real phone; bell settings; the Hype leaderboard.
