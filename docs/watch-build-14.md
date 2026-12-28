# Watch: test build 14 (26 December 2026)

The owner asked for five repairs and all 96 features of the list given on 26 December ("start on all the problems i described along with every single feature you'd add. all 96 of them"). Rules as before: only in `app/src/plus`, focused tests, no full checks until all features are final, no subagents, nothing is sent to YouTube to try it, and the owner is asked before an APK goes on their phone. Set aside and not part of this: Listen Together, making or uploading videos, new-release alerts, the island.

## Repairs

| | What | Cause | Done |
|---|---|---|---|
| 1 | History does not register | Two accounts share Google's cookies. YouTube's own player names the account in the address of each report (`authuser`, `pageid`); Riff named it in the headers only, so the reports of the second account went astray although the answer was 204. | built; the owner's second account has to show it |
| 2 | "YouTube did not say how its bell is set" | Not proven: build 13 logs nothing of it. A head drawn twice gave six choices where three were expected, which is read now; the page of the channel's latest video is asked where its own page has no bell; the log says what came. Also mended: "subscribed" was read from the first channel on the page, which may be another one. | built |
| 3 | Seek bar while it is white | A tap was meant for the picture. Now a tap on the line and a drag from up to 48 dp above the edge move the video. | built |
| 4 | Play in Listen | YouTube Music's `player` names `musicVideoType` (OMV, ATV, UGC, PODCAST_EPISODE, or none). | built, feature 61 |
| 5 | Which playlists have the video | `get_add_to_playlist` says so; the sheet names them first and says it, and Save shows it before the sheet is opened. | built |

## Features

Numbers are those of the list the owner has. `A` needs an account.

### Player

| No. | Feature | State |
|---|---|---|
| 1 | Loop a part between two points | built (menu of the video, Tools) |
| 2 | Remember speed, quality and captions per channel | built, only for channels the user turns it on for |
| 3 | Bookmarks with notes at a moment | built; all of them under You |
| 4 | Step one frame at a time | built (Tools; the picture stands still first) |
| 5 | Save a picture of the current frame | built, as a PNG in Pictures/Riff |
| 6 | Save a part as a video or GIF | built, as MP4, sound or GIF; no more of the video is loaded than that part |
| 7 | Free zoom and moving around the picture | built, up to 8 times |
| 8 | Mirror or rotate the picture | built |
| 9 | Brightness, contrast and colour | built |
| 10 | Volume remembered per channel | built, with 2 |
| 11 | Undo an accidental seek | built: a pill for a few seconds after a jump |
| 12 | Volume goes down slowly before the sleep timer ends | existed: the fade in the sleep timer's sheet |
| 13 | Stop after this video or after a set number | built, in the sleep timer |
| 14 | Audio descriptions | built: used by itself where the video has such a track and the setting is on |
| 15 | 360° videos | built; not yet looked at with a real 360Â° video on a phone |
| 16 | Two videos at once | built; the second one is silent |
| 17 | Own order of the player's buttons | built (settings, Look) |

### Captions and transcript

| No. | Feature | State |
|---|---|---|
| 18 | Search inside the transcript | built |
| 19 | Copy or export the transcript | built, as text or as SRT |
| 20 | Load an own caption file | built, SRT and VTT |
| 21 | Move captions and adjust their timing | built |
| 22 | Tap a word to translate it | built, on the phone itself, with the models Listen uses |
| 23 | Save words to a study list | built, under You |

### Subscriptions

| No. | Feature | State |
|---|---|---|
| 24 | Channel groups with feeds of their own | built: chips in Subscriptions, each with its own feed |
| 25 | Import subscriptions (Google Takeout, NewPipe) | built: Takeout CSV, NewPipe JSON and OPML. Signed in, Riff follows them one after another only after a tap |
| 26 | Export subscriptions | built, as NewPipe JSON or CSV |
| 27 | Filter Subscriptions by length or words | built |
| 28 | Mark all as watched | built, on this phone; YouTube's own history stays as it is |
| 29 | Pin favourite channels | built |
| 30 | Channels no longer watched | built: 90 days, by this phone's history |
| 31 | A daily digest instead of many notifications | built: once a day at an hour of the user's choice |
| 32 | Private notes on a channel | built, on this phone |

### Home and discovery

| No. | Feature | State |
|---|---|---|
| 33 | Not interested, and Don't recommend (A) | existed for "Not interested"; the channel part is new and its token was not seen in a recorded answer yet |
| 34 | Several Home profiles | built |
| 35 | Focus mode | built |
| 36 | Pick a random video from the lists | built |
| 37 | Trending by country | built as "Popular this week": YouTube refuses its old trending page (400) and the charts (403), so it is an ordinary search by country, asked without an account |
| 38 | Why am I seeing this? | built, from what Riff itself knows |
| 39 | Block words in comments | built |

### Search

| No. | Feature | State |
|---|---|---|
| 40 | Voice search | existed |
| 41 | Saved searches that tell of new results | built, looked at once a day |
| 42 | One search over YouTube, downloads, history and Jellyfin | built: "On this phone" above the results |
| 43 | Search by pasting a link | built |

### Playlists and queue

| No. | Feature | State |
|---|---|---|
| 44 | Select several videos | Built: "Choose several" in a video's menu, with queue, playlists, downloads, share and watched for all of them |
| 45 | Download a whole playlist | Built: "Download all" in a playlist, asks only for what is not here yet |
| 46 | Save the queue as a playlist | Built: "Save as playlist" in the queue |
| 47 | Total and remaining time of a playlist | Built: whole time and what is left, in playlists and the queue |
| 48 | Find duplicate or deleted videos | Built: finds doubles, and videos that are gone; YouTube's switch for hidden videos is not proven on a real list |
| 49 | Copy or merge playlists (A) | Built: copy or merge into another playlist (account) |
| 50 | Smart playlists | Built: smart playlists by words, channels, length and age |
| 51 | Drag to reorder the queue | Built: drag in the queue |
| 52 | Bring back the last queue | Built: the last queue comes back, in the queue and in You |

### Downloads

| No. | Feature | State |
|---|---|---|
| 53 | Download new videos of chosen channels | Built with the bell of a channel: new videos download by themselves |
| 54 | Keep Watch later offline (A) | Built: Watch later stays on the phone (account) |
| 55 | Download only a part | Built: "Save a part" |
| 56 | Download at set hours or while charging | Built: only while charging, or between two hours |
| 57 | Delete some days after watching | Built: watched downloads go after some days |
| 58 | Folders and sorting | Built: folders and six orders |
| 59 | Save only the sound to Listen's library | Built: "Only the sound, into Listen" |
| 60 | Move downloads to an SD card | Built: to the SD card and back, where the phone has one |

### Listen and Watch together

| No. | Feature | State |
|---|---|---|
| 61 | Play in Listen | built |
| 62 | Watch the video, from any song in Listen | built: in the menu of every song in Listen, and under what plays there |
| 63 | An artist's channel from Listen, and the reverse | built: in the song menu of Listen and on the channel page of Watch |
| 64 | Add a music video to a Listen playlist | built: in the save sheet |
| 65 | Live lyrics under music videos | built: a line under the video, and all of them in a sheet; can be turned off |
| 66 | Name the songs used in a video | built: the names YouTube gives can be tapped, played in Listen or looked for |
| 67 | Podcasts shared by both sides, one place | built: one page for both sides, and an episode goes on where the other side left it |

### Comments and Shorts

| No. | Feature | State |
|---|---|---|
| 68 | Timestamps of comments on the seek bar | built |
| 69 | Only the creator's replies | built |
| 70 | Save a comment | built |
| 71 | Own comments (A) | built |
| 72 | A daily limit for Shorts | built |
| 73 | Open a Short in the normal player | built |
| 74 | A history just for Shorts | built |

### Live

| No. | Feature | State |
|---|---|---|
| 75 | Marks where the chat was busy | built |
| 76 | Chat over other apps | built |
| 77 | Record a live stream | built |

### Phone and other devices

| No. | Feature | State |
|---|---|---|
| 78 | Widgets | built: "Go on watching" and "New videos", for the home screen; empty while Watch is locked or a child's |
| 79 | Sync over Wi-Fi | built: marks, lists, notes, folders and places go with the sync that Listen has. It needs a computer with Riff in between, which keeps them but shows nothing of them yet |
| 80 | Send a video to Riff for Windows | built: in the sheet of the player's options, while the phone is paired and the computer is there |
| 81 | Shortcuts on the app icon | built: Subscriptions, Shorts, search and Watch later on Riff's icon |
| 82 | A quick settings tile | built: opens Watch |
| 83 | Two panes on tablets and foldables | built: the video beside its comments and the next ones on wide screens; can be turned off |
| 84 | Keyboard and gamepad | built: YouTube's own keys, arrows with a ring that shows where they are, and a gamepad |
| 85 | Android TV | built: Riff appears on the TV's home and starts in Watch; not tried on a TV |
| 86 | Sound of videos in Android Auto | built: go on watching, new videos, Watch later and downloads, as sound |
| 87 | A full backup file | built: everything Watch keeps goes into Listen's backup file and comes back with it |

### Privacy, wellbeing, access

| No. | Feature | State |
|---|---|---|
| 88 | Lock Watch with a fingerprint | built: each time or after a while away; Listen stays open; widgets and the car show nothing meanwhile |
| 89 | Kids mode | built: chosen channels and playlists only, time a day, a lock or a sum for grown-ups, optional pinning of the screen |
| 90 | Time limits per channel or topic | built |
| 91 | Year in Watch | built: seven pages, a card to share, and on a button the YouTube history back to January (it only reads) |
| 92 | Statistics by channel and topic | built: 7, 30 and 365 days, by channel and by topic; counted from this build on |
| 93 | Data used per day | built: Wi-Fi and mobile, 7 and 30 days, and a most of mobile data a day after which videos play in up to 480p |
| 94 | Larger controls and a simple mode | built: six sizes, and a simple mode without Shorts, end screens and most buttons |
| 95 | TalkBack and colour-blind options | built: actions on every video for TalkBack, chapters said aloud, marks that are easy to tell apart, and three filters for the picture |
| 96 | Battery saver for long videos | built: 720p, below 20 % 480p, without glow and previews; never while charging |

## Not proven, said plainly

- **History (repair 1) and the bell (repair 2).** Only the owner's account can show them. A 204 answer does not prove that a view was added.
- **On a real device or stream:** Android TV (85), chat over other apps (76), recording a live stream (77, only where picture and sound come together, up to 5 hours; Android 15 allows 6 hours a day), a real 360 degree video (15), an SD card (60), fingerprint (88) and screen pinning (89), sending to the computer (80).
- **From a signed-in account:** copying and merging playlists (49), Watch later offline (54), own comments (71: what was written in Riff, older ones by Google's page), the token for "sign-in only" parts of a channel (33), the switch for hidden videos (48), the history in Year in Watch (91).
- **79:** the Wi-Fi sync needs a computer with Riff in between. It keeps and hands on Watch's records, and Riff for Windows shows none of them.
- **93:** Android keeps one number for all of Riff. What Listen loads while Watch is open is counted with it.
- **37** is an ordinary search. **12**, **40** existed before.

## Calls made alone, open to change

- Kids mode shows no Shorts and no live videos, counts its own time and leaves nothing in the history.
- The lock is only before Watch; Listen stays open. A phone without a screen lock can't use it.
- Statistics begin with this build, because no time was kept by channel before.
- Year in Watch reads the YouTube history only when its button is pressed.
- Simple mode keeps Save, Share, Download and Options under a video.

## Log
- 26 December: features 1–43 written. Focused tests: 85 run, 1 failed (the test scrolled in a menu that does not scroll; mended). Static checks 0.
- 26 December: features 78-96 written and joined. Focused tests of these: 111 run, 5 failed, all in the new tests themselves (skies that never stand still, a row under the bar); mended and run again, 0 failed.
- 26 December: the whole focused round: 1562 run, 3 failed. Two were words of this build that tests without Android could not read (31 placeholders without numbers, and the file missing from the list); mended. `DownloadsScreenTest` ran out of time under load and passed when run again.
- 26 December, seen on the emulator (Android 12, signed out): the new settings pages, kids mode with its player and sum, statistics, Year in Watch, data used, simple mode, the lock with a PIN, and two panes at 1280 x 800. Found there and mended: the lock heard of itself only after a new start; coming back from the small window did not lock; topics were "Not known" because the subject stands in the web answer; the status bar stayed after kids mode.
- Static checks 0, both editions compile, no class missing from the app file. No full checks yet, as agreed.
- 26 December, 11:29: test build 14 (`artifacts/test-builds/riff-1.0-test-14.apk`, main checkout) installed on the owner's phone over test build 13, on their word.
