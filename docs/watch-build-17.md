# Watch: test build 17 (26 December 2026)

The owner asked on 26 December: a video stops when the volume is turned down to 0, nothing in the settings says so, add that, off by default, and add any other settings that are missing. Test build 16 is [described here](watch-build-16.md) and is contained in this one.

## Why it stopped

Listen has long had "Pause on mute", on at first, under its Playback settings. The player obeyed it for videos of Watch as well, and Watch had no line for it. "Resume on Bluetooth" was the same. `RouteWatch` now asks what plays: Listen's settings for its music, Watch's own for its videos. Listen's settings, and what they are at first, are as before.

## New settings of Watch

| Setting | Page | At first | What it does |
|---|---|---|---|
| Pause when muted | Sound | Off | Volume 0 pauses, turning it up plays on |
| Resume on Bluetooth | Sound | On | As before, but no longer Listen's to say |
| Wait before the next video | Playback | 8 seconds | At once, 3, 5, 8, 15 or 30 seconds; for Autoplay |
| Carry on where I left off | Playback | On | Off starts every video from its beginning |
| Show the most watched moments | Playback | On | The curve over the line while sliding |
| Offer Jump ahead | Playback | On | After a double tap |
| Turning the phone opens full screen | Gestures | On | Off leaves the page lying down |
| Hold to play faster | Gestures | On | In videos, full screen and Shorts |
| Posts between the videos | Home and lists | On | In Subscriptions; the Posts filter always shows them |
| Results from this phone | Home and lists | On | Downloads, history, lists and bookmarks above what YouTube finds |

Only the first changes what Riff does without anyone touching a setting. They were found by going through what Watch does by itself and comparing it with the settings. All are in the settings' search, their copy and "back to how it was".

## Calls made alone, open to change

- A music video played in Listen still follows Listen's own "Pause on mute", which stays on at first.
- Something paused by the mute, or by Bluetooth going away, only plays on while the same side is still in use: Listen's music never starts in place of a video.

## Checks

- Focused tests: 160 of Watch, the settings and the player, and 19 shared ones in Riff Lite, all passed. Static checks: 0 findings. The full checks wait until all features are final.
- On the emulator (Android 12, signed out): a film played on at volume 0; with the setting on it paused and went on from the same place; turning the phone opened full screen, and did not with that setting off.
- Not tried: Bluetooth with real headphones.
- The file is `riff-1.0-test-17.apk` under `artifacts/test-builds` in the main checkout, for 64-bit ARM only. On the owner's phone since 26 December, 17:33.
