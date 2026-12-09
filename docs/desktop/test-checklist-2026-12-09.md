# Riff for Windows: test checklist (9 December 2026)

How to use it: go down the list with the app open. Tick what works with `[x]`. For anything that doesn't, write one line under the item: what you did and what happened, plus the time if you can. No digging needed.

Where they help, compare with the phone app and with the released 0.45.0 app. Mark an item **(0.45 too)** if it is also broken in 0.45.0.

Severity mark for each failure: **S1** = crash, no sound or wrong audio; **S2** = a control or feature doesn't work; **S3** = looks or behaves differently from the phone; **S4** = small polish.

---

## 0. Start-up and general

- [ ] The app starts without an error, and the window appears in a few seconds
- [ ] It starts signed in (your account, your library)
- [ ] Scrolling Home, Library and Search is smooth, with no stutter
- [ ] Moving between screens is quick, and the back button and mouse back button work
- [ ] Resizing the window and maximising it keep the layout right, with nothing cut off
- [ ] It sits idle for 10 minutes and is still responsive afterwards
- [ ] Task Manager: CPU near zero when paused; note the memory after 30 minutes of use
- [ ] It closes cleanly, and the next start restores the queue and position

## 1. Audio output (do every item on speakers AND Bluetooth)

- [ ] A song plays on the device chosen in Riff
- [ ] A podcast episode plays on that device
- [ ] A radio or live station plays on that device
- [ ] A video (music video or podcast video) plays on that device
- [ ] Switching device in Riff while something plays moves the sound within about 2 s
- [ ] Switching the Windows default device: Riff follows
- [ ] Turning Bluetooth headphones off and on mid-song: sound comes back where expected
- [ ] The volume slider in each player (music, episode, radio) changes the volume, and they agree with each other
- [ ] Mute and unmute work, and the volume keys on the keyboard work

## 2. Music playback

- [ ] A song from Home plays **the song's own audio**, not its music video's sound (try 10 different songs)
- [ ] Songs from Search, Library, an album, a playlist and an artist page play
- [ ] Play, pause, next, previous and seek work in the dock and in the full player
- [ ] Shuffle and repeat (off, all, one) work
- [ ] The queue: shows what's next, can be reordered by dragging, can remove songs, and "play next" and "add to queue" work
- [ ] The song ends and the next one starts by itself
- [ ] Automix: transitions sound smooth, with no gaps or doubled audio
- [ ] Radio from a song (start radio) fills the queue
- [ ] Lyrics: they show and stay in time, the word sweep runs, and clicking a line seeks
- [ ] Equalizer: changes are audible, and presets and AutoEq work
- [ ] Downloads: download a song, then play it with Wi-Fi off
- [ ] The Windows media overlay (keyboard media keys, volume flyout): title, cover, play/pause, next, shuffle and repeat
- [ ] Like and dislike, and add to playlist

## 3. Full player and video

- [ ] Opening and closing the full player animates smoothly
- [ ] The cover, the animated cover and the colours of the backdrop look right
- [ ] Switching between song and video works, and the video stays in time with the audio
- [ ] **Full screen fills the screen in place** (not a separate window behind)
- [ ] Esc or the button leaves full screen
- [ ] Video controls (play, seek, full screen) respond
- [ ] About this song, and the more menu: every entry works

## 4. Podcasts

- [ ] The Podcasts page loads: subscriptions, new episodes and recommendations
- [ ] Opening a show lists its episodes
- [ ] An episode plays (sound starts in a few seconds)
- [ ] The episode player matches the phone: cover or video, title, chapters, speed, skip ±, sleep timer, output row with the glass slider
- [ ] Playback speed changes the speed and keeps the pitch
- [ ] The sleep timer counts down and stops playback
- [ ] Resume: closing an episode and reopening it continues where you left off
- [ ] Video podcasts: the picture plays, stays in time, and full screen works
- [ ] Marking an episode played, download, subscribe and unsubscribe work

## 5. Radio and live

- [ ] The Radio page loads its stations and categories
- [ ] A station plays (note how many seconds the sound takes)
- [ ] The radio room: the picture is still, with no drift into black
- [ ] Play and pause, room above and below (the next station), and the volume slider all work
- [ ] Watch versus Listen: the live picture moves in Watch, and the sound continues
- [ ] Live videos: picture **and** sound
- [ ] Full screen in the room and in live video
- [ ] Keeping a room (Your rooms), and removing it
- [ ] A station runs for 30 minutes with no drop-outs, no stalling and no rising lag

## 6. Home, Search, Library

- [ ] Home: speed dial, Quick picks, moods and every shelf load, and tiles open
- [ ] Pull to refresh or reload updates Home
- [ ] Search: suggestions while typing, results by tab (songs, albums, artists, playlists, podcasts), and clicking a result works
- [ ] Library: playlists, albums, artists and liked songs; sorting and switching between table and tiles
- [ ] Create, rename and delete a playlist, and add and remove songs
- [ ] Artist page: top songs, albums, the play and shuffle buttons
- [ ] This PC (local folders): add a folder, and its songs play
- [ ] History and Charts open and play

## 7. Encore, Blend and others

- [ ] Encore opens, and the year story plays through
- [ ] Blend, DJ order, Turntable and the visualizer open and work
- [ ] Import and data transfer

## 8. Wi-Fi sync and the phone remote

- [ ] Pairing with the phone (QR code) works
- [ ] Sync: likes and playlists made on one device show up on the other
- [ ] The phone controls the laptop, and the laptop controls the phone
- [ ] Moving playback between the devices (slide to move) works

## 9. Settings and account

- [ ] Every settings section opens, and each switch takes effect (spot-check 5)
- [ ] Storage: the cache size shows, and clearing it works
- [ ] Diagnostics opens
- [ ] Sign-out and sign-in (only on the preview profile, not your real data)

## 10. Look and feel versus the phone

- [ ] Glass panels look right everywhere, with no grey boxes
- [ ] Fonts, icons and spacing look consistent
- [ ] Nothing glows on hover, and there are no visible scrollbars
- [ ] Animations feel smooth, and turning on reduced motion stops them
- [ ] Note any screen that clearly differs from its phone counterpart

---

## Already known (no need to re-report)

- Bluetooth: podcasts, radio and live play only on the laptop speakers
- Full screen opens a separate window behind the app
- Some songs play the music video's audio
- Live station sound takes about 12 s to start
