# Riff island: feasibility assessment

Written 23 December 2026. **Set aside by the owner the same day; kept for later.** Nothing is built, and Riff's code has not changed. Do not start on it until the owner says so.

## In short

- Riff can draw an island of its own that looks and moves much like the owner's video. The exact look needs Accessibility access.
- Two parts cannot be matched: status bar icons that fade and blur, and the app flying into the camera on a swipe home.
- The video shows vivo's own Origin Island. Riff might reach it under its own name, on vivo and iQOO phones only. That is untested.
- Rooting the phone for it is not worth the risk.

## What the owner sent

A 30-second screen recording of vivo's Origin Island with YouTube Music, and a long written description. What the frames show beyond, or differently from, the description:

- The times stand at the two ends of the progress line, not under it.
- On the way in and out, the app's window is a tapering funnel, narrow at the top.
- Pill to card takes about 0.3 s: contents out, an empty shell grows, then the card's contents come in from a blur.

## Riff's own island

Tested with a throwaway app on an Android 16 emulator, with a camera hole switched on:

| | "Display over other apps" | Accessibility access |
|---|---|---|
| Against the status bar icons | Drawn under them | Drawn over them |
| Taps inside the status bar's height | Never arrive | Arrive |
| Learns when an app goes full screen | Yes | No |
| Opens an activity from the home screen | Worked | Not tried |

So the pill in the video, which sits inside the status bar and can be tapped, needs Accessibility access. With only "Display over other apps" it would have to sit lower.

| Part of the video | Possible? |
|---|---|
| Pill, card, glow, moving bars, controls, blur and spring | Yes |
| Riff growing out of the pill when the card is tapped | Yes; opening Riff works, the animation has to be drawn by Riff |
| Home screen blurring during that flight | Android 12 and later, where the phone allows it |
| Status bar icons fading and blurring | No. The card can only cover them |
| The app flying into the camera on a swipe home | No. The home screen app owns that. The pill can appear just after |

What Accessibility access costs: Android shows a strong warning; people who installed an APK may first have to choose ["Allow restricted settings"](https://support.google.com/android/answer/12623953); [Android 17's Advanced Protection](https://thehackernews.com/2026/10/android-17-advanced-protection-locks.html) reportedly blocks it; some banking apps may object (not checked).

Recommended if it is taken up: full Riff only, off by default, starting with a small prototype on the owner's phone.

## Reaching vivo's island

vivo goes by a list of approved package names.

1. **Hidden notification fields, under Riff's own name.** Sources disagree: [originos-toolkit](https://github.com/cameleonnbss/originos-toolkit/blob/main/docs/ORIGINISLAND.md) says it needs no root or adb, [origin-isle](https://github.com/fvhde/origin-isle/blob/main/docs/DEV.md) says the hidden call is only for listed packages. No source confirms a card with working buttons. `NativeIslandInstrumentation` and `OriginIslandProbePayload` (androidTest) were written for this at the start of October; no result was written down, and the test now refuses to run. **This is the first thing to try**, with a small separate app on the owner's phone.
2. **A helper app under a listed app's package name** that repeats what Riff plays, as [OriginBridge](https://github.com/artemisu0/OriginBridge) does. Riff's own package stays as it is. A tap opens the helper first, and the real app of that name cannot be installed beside it. A private experiment at most; not for release.
3. **Root.** See below.
4. **Asking vivo.** No route for music apps was found.

## Root

Verdict: not worth it. The owner's phone is an iQOO Neo 7 Pro (I2217, Snapdragon 8+ Gen 1, Android 16).

- vivo and iQOO have [no official way to unlock the bootloader](https://github.com/zenfyrdev/bootloader-unlock-wall-of-shame/blob/main/brands/vivo/README.md).
- [One author](https://github.com/harkirat970/VIVO-IQOO-Bootloader-unlock-guide) reports unlocking this very model on Android 16 through a security hole, on one firmware. It erased the phone, and locking it again caused a boot loop whose recovery is not confirmed. Nobody else confirms it on that page.
- Root that lasts until a restart exists for some vivo and iQOO phones. [One list](https://github.com/fynks/awesome-temporary-root) seems to name an iQOO Neo 8 with this chip; the Neo 7 Pro was not found on it, but the list was not read in full.
- The module for the island, [OriTweaks](https://github.com/kailashrs/OriTweaks), was tested by its author on one vivo X200 Ultra with China firmware. It says the music card works for chosen apps, and does not describe the card.
- An unlocked phone fails the Play Integrity checks many banking apps use, and [Google Wallet's tap to pay](https://magiskguide.com/troubleshooting/banking-apps/) stops. HD in streaming apps may stop too (not checked).

## Open questions

- Should the island hide while Riff is open, as in the video? The owner said earlier on 23 December that it works inside Riff too.
- Does 1.0 wait for the island?

## Not tested

A real phone, the lock screen, overlap with vivo's own island, battery use, smoothness, and phones whose camera is in a corner or that have no camera hole.

## Kept files

Not in git, in the main checkout: `artifacts/prototypes/island/` holds the throwaway app's source (`probe/`, built with `build.sh`) and stills from the video and the tests (`stills/`). The video itself is still only in the owner's Downloads folder.
