# Watch: test build 16 (26 December 2026)

**Changed in [test build 18](watch-build-18.md):** the opening is no longer Watch's own but the intro of Riff 1.0, and is a film.

Three things the owner asked for on 26 December: an opening of Watch's own (approved as the fifth mockup, `artifacts/prototypes/intro/v5-premiere.html`), a smooth way between a video's page and full screen, and YouTube's way of pulling the page down into full screen, which they recorded. Rules as before: focused tests, no full checks until all features are final, no subagents. Everything before stands in [watch-build-15.md](watch-build-15.md).

| | What | How |
|---|---|---|
| 1 | Watch's opening | 17 seconds, the first time Watch is seen: a wall of screens, film reels ("Videos"), a tower of Shorts ("Shorts"), a golden lens ("Live"), golden gates and the hall with "Riff Watch". Skip goes to the hall first and then to Watch. Again from settings: "Play the Watch intro again". The intro of the first start stays as it is. |
| 2 | Page to full screen and back | The picture grows and turns to its place while the page slides away, and takes the same way back. It plays on while full screen is made ready under it, and only then changes hands. |
| 3 | Pulling the page down | From its top, the page below the video is pulled down: the picture follows at half its pace, the page fades, and let go it fills the screen upright. A short pull lets everything return. A new button there, "Turn to the side", lays it down. Setting: Gestures, on by default. |

## Calls made alone, open to change

- The finger was not to be seen in the owner's recording. It is taken to pull the page **below** the video; pulling the video itself down still shrinks it into the corner, and pulling it up still opens full screen.
- The opening is left out for: a phone held sideways, less motion, a television, kids mode, and who comes by a link. A phone that has not prepared it within 9 seconds, or cannot draw it, goes straight to Watch.
- When Watch is entered from Listen for the first time, the opening takes the place of the meteor shower.
- A video that is paused, mirrored, turned, recoloured or filmed all around still changes hands by a still picture.

## Not proven

- How smooth it is on the owner's phone. The emulator drew the opening at 110 to 370 frames a second, at 520 dots wide; a phone with full light effects gets up to 760. Turning to the side took the busy emulator over a second, in which the picture stands still; a phone should be much faster, but that has not been measured.

## Checks

- Focused tests: 132 of Watch and the player, 9 of the player in Riff Lite, all passed. The opening's camera, timing and everything that flies in it are compared with numbers written by the approved mockup itself. Static checks: 0 findings.
- On the emulator (Android 12, signed out): the opening from start to end, skipped twice, and not shown again; full screen by the pull, by the button and by "Turn to the side", and back each time; a short pull; back pressed halfway.
- Found and repaired while measuring films of it: the picture stood still for about 0.6 seconds on the way in (now about 0.2, upright), the first part of the way back was lost, a black frame, the video's thumbnail flashing after a turn, and the picture standing upright for a moment on the way back from the side.
- The file is `riff-1.0-test-16.apk` under `artifacts/test-builds` in the main checkout, signed as build 15, for 64-bit ARM only, which makes it smaller. Not installed yet: ask first.
