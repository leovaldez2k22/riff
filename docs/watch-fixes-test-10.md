# Fixes after test build 9 (owner, 25 December 2026)

The owner's words, shortened. State: open, done, or what was found. Nothing here is pushed; installing needs the owner's word.

**A. First list**

1. Playback is a little inconsistent and slow; find ways to improve it.
2. Keep the transparent status bar in Listen.
3. The home screen does not appear behind the camera (Watch's Home stops below the status bar).
4. Full player: leave out a strip at the top and the bottom where the swipes for brightness and volume do not work, so pulling down the status bar and swiping up to leave are free.
5. Those swipes more sensitive: less movement for more change.
6. Full player: more space between previous, back 10, pause, ahead 10, next.
7. All playback speeds in two rows, no scrolling.
8. Settings: no dot beside a changed option.
9. Settings: switches can be dragged with the finger.
10. No estimate sign on dislikes.
11. Shorts: the dislike button under the like.
12. Shorts: "Clear screen", which takes away all controls and words (see the Morphe screenshots).
13. Shorts: mute, offered while paused.
14. Shorts: the word "Shorts" and the back button are out of line: align or part them.
15. The seek line snaps to the current time from too far away; make it gentler.
16. Swipe for brightness shows its bar on the right, volume on the left (the bars, not the sides of the swipes).
17. Comments' placeholders look like videos'.
18. Double tap likes a comment, triple tap opens its replies.
19. Shorts sometimes show a 16:9 picture (the upright one between blurred copies) before they start.
20. Leaving the full player shows a second picture lying over the page.
21. The way to the miniplayer smoother, with the video showing all the time instead of a white screen.

**B. Second list**

1. Picture-in-picture does not show all controls (YouTube: listen, pause, next).
2. Polls do not work.
3. A channel the owner never subscribed to shows up in Subs.
4. "Play next in queue" and "Play last in queue" have other names in Riff.
5. Live streams have no previews.
6. Channels' faces carry no LIVE tag.
7. No refresh in Shorts, Subs, You and Search.
8. YouTube's own search history does not show.
9. The channel's face is missing at the heart its maker gave a comment.
10. The player's controls come and go a while after the tap; make that almost at once (not the animation's speed).
11. Add what is worth adding from what YouTube sends and Riff passes over: verified ticks, the start of upcoming videos, the rewatch curve, gifts, members and stickers in live chat with a viewer count that moves, the matching chapter in search, a label for members' videos, 4K and CC.

## States (25 December 2026)

Everything above is written (`9387afc0` and the commit after it). "Seen" means looked at on the emulator (Android 12, signed out).

- Seen: A2, A3, A4 (top edge), A6, A7, A8 and A9 (Watch's settings), A11 to A14, A16, A20, A21, B1 (Listen closes the window and the sound goes on), B5, B6 in search, B7 on You.
- A1: a cold start that used to give up after 7.6 s now asks again and finds the stream, 19 s after the tap on the emulator. Warm starts find it in 0.4 to 0.8 s; playback began at 1.6 s from the beginning of a video and at 3.5 to 5.5 s in the others timed.
- Only tested: A5, A10, A15, A17 to A19, B4, B9, B10, and most of B11.
- Need the owner's account: B2 (the vote itself), B3 (which of three causes it was), B6 (marks in Subs), B8.

Found while looking:

- YouTube refused the emulator's video pages for a while ("your computer or network may be sending automated queries"), after many quick test openings. Riff showed "Content-Length mismatch"; now it says that YouTube is not answering and to try again in a while, and a refusal is not asked again at once. An answer that broke off on its way is asked for once more. Test with few openings.
- A live preview showed a countdown and a full line instead of "Live". It keeps the mark now, and a stream opened from its preview begins at what goes on now.
- An earlier search tapped while the keyboard was still coming up left the keyboard standing, even over the video page. It is sent back now, for up to 3 s after a search. (`adb` key events also keep it up, by putting Android in keyboard mode; that is no fault of Riff, so test by touch.)

Test build 10 is `artifacts/test-builds/riff-1.0-test-10.apk`, installed on the owner's phone at 11:04.
