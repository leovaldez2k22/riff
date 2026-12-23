# Handover: Riff 1.0 for Android

Written 23 December 2026, evening, at `18cbdee4`. For whoever goes on with 1.0. Riff for Windows is separate work on `fix/desktop-list-1`, with its own handover there (`docs/desktop/handoff-desktop-list-2026-12-23.md`).

## In short

- Nearly everything in 1.0 is built. **One thing is left:** measuring and tuning on slower phones. The Riff island is set aside for later.
- The owner is testing debug builds on their own phone (from 23 December, night); fix what they report.
- Everything is committed on the local branch `feature/riff-1.0`. Nothing is pushed, tagged or published.
- Focused tests pass. The full check has not passed on this branch as it is now. On a real phone only the owner has tried it (test build 2); what came of it is under 24 December in the plan's log.

## Where things are

| What | Where |
|---|---|
| Code | branch `feature/riff-1.0`, worktree `.claude/worktrees/riff-1.0`, up to date with `main` (`876717f2`) |
| Plan, and the log of what was built, how it was tried, and which decisions were Claude's | [implementation-plan-1.0-2026-12-23.md](implementation-plan-1.0-2026-12-23.md) |
| Watch's settings as approved | [watch-settings-1.0.md](watch-settings-1.0.md) |
| Approved mockups (not in git) | `artifacts/prototypes/` in the main checkout: `chooser`, `intro`, `side-switch`, `watch-layouts`, `watch-pages` |
| Emulator, build and test helpers (not in git) | `tmp/` in the worktree. Removing the worktree deletes them |

The version is still 0.50.1 (code 40). It becomes `1.0.0`, with a new code, when the release candidate is built.

## The owner's rules

- **One release with everything.** Do not propose splitting it.
- **No full checks until every feature is final** (23 December). That means no `verify.py --lane pr`, no full lint and no emulator lanes. For each change: focused tests, a debug build and the static checks. This overrides the line in `CLAUDE.md` about the PR lane for now.
- **Never without the owner's yes:** pushing, tags, publishing, anything written to a real YouTube account, and the wording of public notices.
- **Riff Lite gets fixes only.** New features go in the full Riff: code in `app/src/plus`, with a neutral default in `EditionFeatures`.
- Android 11 (API 30) is the lowest version. Use the emulator, not the owner's phone.
- Plain HTTP is allowed only to the user's own Jellyfin server, only in the full Riff.
- Questions go to the owner one topic at a time. Propose any slogan or intro wording first. No "one app, two sides"; the intro says "Now with YouTube".
- Dropped, do not suggest again: creating or uploading videos and Shorts, Listen Together, new-release alerts. The rest of that list is in the plan.

## Left to build

1. **Riff island.** It works inside Riff and over other apps. **Set aside by the owner on 23 December, after the demo video was assessed** ([assessment](riff-island-assessment-2026-12-23.md)). Do not start on it until the owner says so.
2. **Slower phones** (plan, phase 3, steps 3 and 4). The "Visual effects" setting and the choice for phones with 4 GB or less are built. Measuring, fixing what that shows and a new Baseline Profile are not. The owner has no slower phone and is looking for some.

Not built in Watch, and not promised: editing or deleting one's own comments, names instead of handles, and live chat that translates by itself.

## Needs the owner before release

1. **Sing's model on GitHub.** Publish a pre-release `models-1` holding `spleeter-2stems.onnx` (78,610,631 bytes, in `app/src/plusDebug/assets/sing/`). Until then Sing's download cannot work in a release build. Its SHA-256 must stay
   `6fab07d704beb79a562f4f2244583400a688d34606e3108a8d6ff05a1640e4ce`.
2. **Account changes in Watch.** The owner tries likes, subscribing, comments, chat and lists on their own account with a debug build. A release build leaves them off unless it is built with `-PriffWatchActs=true`.
3. **The queue chips signed in.** "Familiar" did not appear signed out, so it has not been seen.
4. The yes to release.

## Last step, once every feature is final

1. `python scripts/quality/verify.py --lane pr`, both editions. On the last run (`b08d0096`, before Jellyfin and most of Watch) all 2,468 Lite and 2,732 full tests passed, and the full edition failed on one lint error, since fixed.
2. Emulator lanes on API 30, 31, 33 and 36. On 0.50.1, API 30 had known `SeekTimingDeviceTest` failures.
3. Updates from 0.50.1, and the full Riff installed over Riff Lite with the library kept.
4. Licences and credits, the privacy page, `features.md` and the README, release notes.
5. The owner's phone, then volunteers with 4 GB phones. Their call goes in Lite's release notes, in wording the owner approves.

`fix/desktop-list-1` is not merged here. A trial merge on 23 December showed no conflicts; do not merge it without the owner.

## Not verified

"Seen" means on the Android 12 emulator, signed out. These have not been seen there:

- **Shorts of the signed-in account.** What is sent is tested, and the signed-out row was seen; the account's own row was not.
- **Glass that bends** in Watch: the Android 12 emulator only blurs. Bending needs Android 13 or later.
- **Everything signed in:** likes, subscribing, comments, chat, lists, history and "not interested" have only met a made-up account in tests.
- **Watch:** 2160p; captions' second line, captions with the sound off, and their size in the floating window; captions and parts kept with a download; Home's downloads without internet; deleting by itself; retrying a failed download; Translate; hiding words; showing only Listen or only Watch; skipping parts by hand; repeat, skip silence and music at normal speed.
- **Jellyfin:** signing in with the right password and signing out by hand; server restart, shutdown, messages and adding people; downloading an album; results in Watch's search; one queue turned off; places reached offline and sent later; plain HTTP in a release build (debug builds have their own rule, unless built with `-PriffOwnServer=true`).
- **Riff Lite's message:** it shows only after an update to a version code above 40. Seen on the emulator with a debug build marked 41: shown once, and its button opened the releases in the browser. The button fetching the full Riff inside the app has not been seen; try it in the update from 0.50.1.
- **Smart playlists:** "Keep as a playlist", deleting one, and the mood rule on real downloads.
- **On a real phone:** nothing, including how smooth the intro and the meteor shower are.

## Known limits

- Shorts are drawn into the window so that glass can lie over them. That costs more power than ordinary video; not measured.
- A YouTube video download that loses its connection starts again from the beginning.
- For a few music videos, Sing keeps saying the song has not loaded yet, as in 0.50.1.
- Smart playlists: a mood is known only for downloaded songs, and music videos have no year.
- Queue chips appear only when the queue began with a single song.
- InnerTubeX stays at 0.13.2. With 0.14.0 no video played on the emulator.
- Right after the emulator starts, the first video can fail; pressing play again works.

## Working in this folder

Run these in Git Bash from the worktree. The helpers have this computer's paths in them.

| To | Run |
|---|---|
| Build and test | `date +%s > tmp/started; bash tmp/g.sh name :app:testPlusDebugUnitTest --tests '*Queue*' :app:assemblePlusDebug --max-workers=3 --continue; python tmp/fresh.py` (3 to 5 minutes; log in `tmp/name.log`) |
| Static checks, 0 findings expected | `python scripts/quality/static_checks.py` |
| Start the emulator with the newest build | `bash tmp/up.sh` |
| Look and tap | `. tmp/on.sh`, then `see name` (picture in `tmp/name.png`), `words`, `on "tag or text"` |
| Close the emulator | `. tmp/on.sh; a emu kill` |

- **Never run `gradlew --stop`.** The Windows work uses the same Gradle folder at the same time. This worktree's processes are the Gradle 9.9.4 ones; stop only those, by process id.
- Do not build while the emulator runs.
- Never use a bare `git stash`; the stash is shared between worktrees.
- Leave `.toolchain/signing` and `.toolchain/signing-old-2026-10-24` alone.
- A Jellyfin test server is in `tmp/jf-server`. It is stopped, and so are the emulator and this worktree's Gradle.
- When a test uses a made-up YouTube answer, compare its shape with a real one. The queue chips passed their tests and still did not show, because the made-up answer had them in the wrong place.
