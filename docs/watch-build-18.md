# Watch: test build 18 (26 December 2026)

The owner said on 26 December that the new animation is meant to be **the intro of Riff 1.0, seen once**, not an opening of Watch's own; that it needs one more step, into the slanted choice between Listen and Watch; and that it lags, even on their phone. Test build 17 is [described here](watch-build-17.md) and is contained in this one.

## The intro now

- It plays on the first start, once, in the place of the older intro (headphones, planet, screen of light), which is gone. Watch has no opening of its own any more: the way there is the usual meteor shower again.
- The hall opens on "Riff 1.0" and "Now with YouTube", the words approved for the older intro.
- **The new last step:** a blade of light runs along the chooser's slant, sparks fly, and the hall splits there. Its halves, still running, part upwards and downwards, and the choice stands behind them; its icons come forward as they are uncovered. About 16 seconds in all.
- Skip cuts open whatever stands there, at any moment.
- "Play the 1.0 intro again" (settings, Listen and Watch) is the one line for it. "Play the Watch intro again" is gone.

## Why it lagged, and what it is now

Every dot of every picture was worked out live, sixty times a second, by six heavy programs. That is work for a computer's graphics card. It is now **a film**, made once on the computer from the approved mockup's own drawing code (`scripts/intro-film`), at more than twice the dots the phone managed: 864 by 1920, 60 pictures a second, 13.5 MB. A phone plays it with its video chip, as any video.

- The words, the blade, the sparks and the cut are drawn by the app over it, so letters stay sharp.
- The chooser stands ready behind the film with one picture and rests until the cut.
- On the first start the app itself is put together after the film, and the web engine and the solver wait for its end (`QuietStart`), so nothing takes the cores from it.
- The film begins only when the phone draws evenly, at most 3 seconds later; a light breathes until then.
- A phone that cannot play it within 4 seconds goes on to the choice. As before it is left out for a phone held sideways, less motion, a television, kids mode, and who comes by a link.

## Checks

- On the emulator (Android 12, signed out), whole first start: 954 of 954 pictures shown, none dropped. Before the app's own work was moved behind the film it was 150. Seen: the whole intro, skipped early, and replayed from the settings.
- Focused tests of the intro, the chooser, the switching and the waiting work: all passed. Static checks: 0 findings. The full checks wait until all features are final.
- **Not tried: a real phone.** Riff notes in the phone's log how many pictures were shown and dropped (`RiffLights`).
- The file is `riff-1.0-test-18.apk` under `artifacts/test-builds` in the main checkout, for 64-bit ARM only. On the owner's phone since 26 December, 19:04. It has asked its question there already, so the intro does not come by itself: it is in the settings.
