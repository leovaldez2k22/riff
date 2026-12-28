# Watch: test build 15 (26 December 2026)

Four repairs the owner asked for after test build 14. Rules as before: focused tests, no full checks until all features are final, no subagents. Everything of test build 14 stands in [watch-build-14.md](watch-build-14.md).

| | What | Cause | Done |
|---|---|---|---|
| 1 | YouTube's searches do not come | Seen in the phone's log: with two Google accounts signed in, YouTube's page answered for the account it had seen last. Riff noticed, showed nothing, and said nothing for ten minutes. Riff also never named the first account, because its number is 0. | Every question names the account, 0 too. If the page is still another account's, it is asked again without YouTube's note of whom it saw last (the cookie `LOGIN_INFO`, only left out of these requests; the sign-in does not change). If no page is this account's, the search page says so and has "Try again". |
| 2 | Searches of two accounts overlap | Riff's own earlier searches were one list for the whole phone. The same for searches taken out of the list and the pictures beside them. | Each account has its own, and so has whoever is signed out. YouTube's searches are kept per account as well and go when it signs out. A page that does not say whose it is, or a question without the page's token, is not used any more. |
| 3 | Listen plays while Watch is open, and the other way round | Links, shortcuts and widgets changed sides without stopping anything. The icon only paused, so a headset or the notification could start it again. | One stop for every way across: the player stops and is emptied, also on a TV, and what was still on its way is called off. Listen's queue is saved with its place and comes back paused. If something of the other side turns up in the player anyway, the side that is open removes it. |
| 4 | Links of Shorts open as videos | The address says it is a Short, but Riff only kept the video's id. Riff also shared Shorts as ordinary `youtu.be` links. | `/shorts/` links open among the Shorts, from other apps, notifications and pasted into search. Riff shares Shorts as `/shorts/` links. |

## Calls made alone, open to change

- The old shared list of searches cannot be split, since nothing says whose each search was. With more than one account on the phone it is dropped at the first look; with one account it stays with that account.
- Coming back to Listen never starts music by itself.

## Not proven

- Repair 1 needs the owner's two accounts on their phone. The log then says `searches look=… own=true` for each of them.
- A Short that was shared as a `youtu.be` link (by test build 14 or before) still opens as a video: nothing in that address says that it is one.
- Stopping on a TV was not tried with a real one.

## Checks

- Focused tests: all 617 of Watch, 303 of the player and what stands beside it, and the player's own tests in Riff Lite. One old Watch test expected searches to be asked for without proof of whose they are; it was brought up to date and passes. Static checks: 0 findings.
- On the emulator (Android 12, signed out): a song played in Listen, then a Short link, a playlist link, a video link and a channel link. Each time the other side's sound was gone and only the new one was in the player. Listen's queue of 7 came back paused at its place. The headset's play button started only what belongs to the open side, and nothing where nothing was open.
- The file is `riff-1.0-test-15.apk` under `artifacts/test-builds` in the main checkout. On the owner's phone since 26 December, 13:52, installed over build 14 with its data kept. Ask before installing the next one.
