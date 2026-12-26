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
| 1 | Loop a part between two points | |
| 2 | Remember speed, quality and captions per channel | |
| 3 | Bookmarks with notes at a moment | |
| 4 | Step one frame at a time | |
| 5 | Save a picture of the current frame | |
| 6 | Save a part as a video or GIF | |
| 7 | Free zoom and moving around the picture | |
| 8 | Mirror or rotate the picture | |
| 9 | Brightness, contrast and colour | |
| 10 | Volume remembered per channel | |
| 11 | Undo an accidental seek | |
| 12 | Volume goes down slowly before the sleep timer ends | |
| 13 | Stop after this video or after a set number | |
| 14 | Audio descriptions | |
| 15 | 360° videos | |
| 16 | Two videos at once | |
| 17 | Own order of the player's buttons | |

### Captions and transcript

| No. | Feature | State |
|---|---|---|
| 18 | Search inside the transcript | |
| 19 | Copy or export the transcript | |
| 20 | Load an own caption file | |
| 21 | Move captions and adjust their timing | |
| 22 | Tap a word to translate it | |
| 23 | Save words to a study list | |

### Subscriptions

| No. | Feature | State |
|---|---|---|
| 24 | Channel groups with feeds of their own | |
| 25 | Import subscriptions (Google Takeout, NewPipe) | |
| 26 | Export subscriptions | |
| 27 | Filter Subscriptions by length or words | |
| 28 | Mark all as watched | |
| 29 | Pin favourite channels | |
| 30 | Channels no longer watched | |
| 31 | A daily digest instead of many notifications | |
| 32 | Private notes on a channel | |

### Home and discovery

| No. | Feature | State |
|---|---|---|
| 33 | Not interested, and Don't recommend (A) | |
| 34 | Several Home profiles | |
| 35 | Focus mode | |
| 36 | Pick a random video from the lists | |
| 37 | Trending by country | |
| 38 | Why am I seeing this? | |
| 39 | Block words in comments | |

### Search

| No. | Feature | State |
|---|---|---|
| 40 | Voice search | |
| 41 | Saved searches that tell of new results | |
| 42 | One search over YouTube, downloads, history and Jellyfin | |
| 43 | Search by pasting a link | |

### Playlists and queue

| No. | Feature | State |
|---|---|---|
| 44 | Select several videos | |
| 45 | Download a whole playlist | |
| 46 | Save the queue as a playlist | |
| 47 | Total and remaining time of a playlist | |
| 48 | Find duplicate or deleted videos | |
| 49 | Copy or merge playlists (A) | |
| 50 | Smart playlists | |
| 51 | Drag to reorder the queue | |
| 52 | Bring back the last queue | |

### Downloads

| No. | Feature | State |
|---|---|---|
| 53 | Download new videos of chosen channels | |
| 54 | Keep Watch later offline (A) | |
| 55 | Download only a part | |
| 56 | Download at set hours or while charging | |
| 57 | Delete some days after watching | |
| 58 | Folders and sorting | |
| 59 | Save only the sound to Listen's library | |
| 60 | Move downloads to an SD card | |

### Listen and Watch together

| No. | Feature | State |
|---|---|---|
| 61 | Play in Listen | built: a button under a video YouTube Music has; it goes on in Listen at the same second, as the video or as the song of the album |
| 62 | Watch the video, from any song in Listen | built: in the menu of every song in Listen, and under what plays there |
| 63 | An artist's channel from Listen, and the reverse | built: in the song menu of Listen and on the channel page of Watch |
| 64 | Add a music video to a Listen playlist | built: in the save sheet |
| 65 | Live lyrics under music videos | built: a line under the video, and all of them in a sheet; can be turned off |
| 66 | Name the songs used in a video | built: the names YouTube gives can be tapped, played in Listen or looked for |
| 67 | Podcasts shared by both sides, one place | built: one page for both sides, and an episode goes on where the other side left it |

### Comments and Shorts

| No. | Feature | State |
|---|---|---|
| 68 | Timestamps of comments on the seek bar | |
| 69 | Only the creator's replies | |
| 70 | Save a comment | |
| 71 | Own comments (A) | |
| 72 | A daily limit for Shorts | |
| 73 | Open a Short in the normal player | |
| 74 | A history just for Shorts | |

### Live

| No. | Feature | State |
|---|---|---|
| 75 | Marks where the chat was busy | |
| 76 | Chat over other apps | |
| 77 | Record a live stream | |

### Phone and other devices

| No. | Feature | State |
|---|---|---|
| 78 | Widgets | |
| 79 | Sync over Wi-Fi | |
| 80 | Send a video to Riff for Windows | |
| 81 | Shortcuts on the app icon | |
| 82 | A quick settings tile | |
| 83 | Two panes on tablets and foldables | |
| 84 | Keyboard and gamepad | |
| 85 | Android TV | |
| 86 | Sound of videos in Android Auto | |
| 87 | A full backup file | |

### Privacy, wellbeing, access

| No. | Feature | State |
|---|---|---|
| 88 | Lock Watch with a fingerprint | |
| 89 | Kids mode | |
| 90 | Time limits per channel or topic | |
| 91 | Year in Watch | |
| 92 | Statistics by channel and topic | |
| 93 | Data used per day | |
| 94 | Larger controls and a simple mode | |
| 95 | TalkBack and colour-blind options | |
| 96 | Battery saver for long videos | |

## Log

