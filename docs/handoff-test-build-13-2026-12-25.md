# Handoff: Riff 1.0, test build 13 (25 December 2026, late evening)

The owner said "stop working and write a handoff" while test build 13 was being written. Nothing of it is finished, joined, compiled or tested. Test build 12 is on the owner's phone and is the last whole build.

## Where things are

- Worktree `C:\Volume D\Riff\.claude\worktrees\riff-1.0`, branch `feature/riff-1.0`. Its code is test build 12 plus the list of new word files in `Strings.kt` and five empty ones (`63fcc579`); it is clean. Nothing is pushed.
- The points, the owner's answers, the causes found and who writes what: [watch-fixes-test-13.md](watch-fixes-test-13.md). The rules for every part: [watch-fixes-test-12.md](watch-fixes-test-12.md).
- The owner chose **everything**: the 13 points and all extras (groups A, B and C of that list).
- Five helpers (Opus 5.6, high effort) wrote side by side; all were stopped. The emulator is closed and wiped, and the recorder is out of the code.

| Part | Branch, folder under `.claude/worktrees` | State when stopped |
|---|---|---|
| listen (3, 4, 5) | `t13-listen`, `9727a2e4` (wip) | Point 4, larger words: 30 files, first pass there, `larger()` in `DesignTokens.kt`; what is cut off by it was not seen to be finished. Points 3 and 5 not begun in the files. |
| video (2, 6, 8, 9 and extras) | `t13-video`, `f763ead1` | Only `WatchTranslate.kt` (translation on the phone itself, Android 12 and later) with its test. It was about to begin point 2. |
| find (1, 7, 10 and extras) | `t13-find` | Nothing written; it had only read. |
| talk (comments, live chat) | `t13-talk` | Nothing written; it had only read. |
| pages (13 and extras) | `t13-pages` | Nothing written; it had only read. |
| accounts (11) | `t13-accounts`, `afc8b895` (wip), no folder of its own | About half, see below. |

The helpers ended before their work could be reviewed, so read the diffs of `t13-listen` and `t13-video` before using them. The full brief of each helper is in `tmp/t13-briefs/<part>.md`, the common rules in `common.md` there, and the recorded shapes in `tmp/t13-shapes`. `tmp` is not in git and exists only in this worktree.

## Accounts (point 11): the design and what is left

As long as nobody asks for anything else, Watch uses Listen's session. When the two part, Watch gets a second `YouTubeMusicProvider` with its own `ProviderSessionManager` (preferences `provider_session_watch`) over the same Google cookies: Google holds several accounts in one sign-in and each side names its own. When both use one account again they become one session again. Riff Lite is meant to behave as before.

Written, never compiled:

- `ProviderSessionManager`: a second instance beside the first (`store`, `beside`), `rejoin` (finds the account's place in Google's list after the other side signed in), `copyFrom`, `leftOnPurpose`, `signOut(keepsCookies)`.
- `YouTubeMusicProvider`: asks `Edition.streamsOf` whose streams to use, and passes a refused client or stale attestation to both.
- `EditionFeatures`: `providerBeside`, `streamsOf`, `accountBeside`, `accountChanges`, `accountChanged`, `signOutBeside`, `followListen`, all doing nothing by default.
- `AccountSide.kt`: what a side must do, Listen's side, and the look (`SignInLook`) with colour, words, backdrop and emblem. `AccountScreen.kt` is now one `AccountFlow` for both sides; the sign-in screens say which side uses which account, offer "Use it in … too", "Only Listen" or "Both" when signing out, and ask before an account in use is removed.
- `WatchAccounts.kt`: when the sides part and join, and Watch's side of the flow.

Left to do:

1. In plus `Edition.kt`, connect the seams above to `WatchAccounts`; `followListen` is `join()`, `accountBeside` is `asWatch`.
2. `asWatch` and `asListen`: check that `label` names the other side and `here` the side that shows. `page.items` in `WatchAccountSide.all` was not checked against `WatchPage`.
3. Use the account of Watch instead of Listen's: `WatchApp` (`WatchShell.kt`; coming back to the app must still reach Listen's provider for `onAppReturn`), `WatchTold.ticked`, `WatchKeepPlan`, `WatchNews`, `WatchRemind`, and the owner given to `Edition.watched`.
4. The page itself: over everything in `WatchScreen`, with its state in `WatchNav` (the model is made anew when the account changes), without the bar and the shrunk video. Entries on You: the saved accounts for a direct switch, sign in, manage, sign out. Today that row crosses to Listen's settings (`WatchYou.kt`, `LocalQuietly`).
5. Watch's own look and animations, not begun. Idea: a glass screen with a play sign as the emblem and light trails with round ends running along its edge; the edge fills while the account is checked; it turns over to the account's face when signed in; signing out switches it off like an old television; trails of light behind. The owner likes it dynamic, colourful, round and sharp, not basic or flat. Reduced motion shows it still.
6. The words in `watch_accounts.xml`, and tests: parting, joining, signing out of one side and of both, removing, coming back after the other side signed in.
7. Not known yet: whether Google keeps the first account signed in when a second is added on a real phone. Only the owner can try that. If it does not, the side that lost it says so and asks to sign in again.
8. Downloads are filed under Listen's account also when Watch uses another. Decide, or tell the owner.

## How to go on

1. Continue the five parts from their briefs. Whether with helpers again is the owner's word; they asked for them for test builds 12 and 13. Helpers only write; the main session alone joins, compiles and tests, in one go.
2. Join on `feature/riff-1.0`. Expect small conflicts in `WatchPageKind`/`WatchMore.kt`, `WatchSettings.kt` and, between listen and accounts, `SignInDesign.kt` and the token files. "talk" uses `WatchTranslate.kt` exactly as it is.
3. Compile both editions, static checks, then the focused tests once (`tmp/t12.sh` is the last round to start from).
4. Measure point 2 before and after, look at everything on the emulator signed out, build `artifacts/test-builds/riff-1.0-test-13.apk`, and check that it is whole (`tmp/whole.sh`).
5. **Ask before installing on the owner's phone.**

## Rules that still stand

- No full checks (PR lane, full lint, emulator lanes) until all features are final.
- No publishing, pushing or tags without the owner's word, and nothing written to their YouTube account to try it. The go-ahead to use their account was for the one recording; ask again. When YouTube refuses, stop.
- Never `gradlew --stop`; do not build while the emulator runs. Leave the main checkout (`feature/desktop-revamp`) and the worktree `nice-dhawan-1ab6e0` alone.
- Set aside, not to be offered again: Riff island, making or uploading videos, Listen Together, new-release alerts, a native Super Thanks or Join sheet. 1.0 is one release.
- A commit hook of the repository rewrites the credit line of commits; that is intended.
