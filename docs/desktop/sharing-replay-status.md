# Sharing and most replayed — R2.15 / PLAN 12.6

12 November 2026. Step 11, two commits as required by its brief. Part 1 implements sharing; Part 2 and the final desktop lane are pending.

## Part 1: locally built sharing

Android SharedLinks.songShareText is ported without changing its canonical normal or universal text. Desktop validates youtube:/yt: public IDs, retaining IDs for completed downloads and excluding local paths/invalid IDs. Both Copy song link and Copy song.link are offered by row and full-player menus only when a clipboard port exists. Compose's existing clipboard port runs only on explicit action, reports successful copies and reports failure without false success. No API, cookie, account or song.link request is made.

Five Android shared-link parsing cases and all three SongShareTextTest cases are copied; Android Intent plumbing is not applicable to the JVM, whose existing strict link parser/host route remains unchanged. A fake-clipboard headless popup case exercises keyboard activation and the actual success notice; no OS clipboard or app window is touched by tests. Focused checks: **4 suites / 15 tests pass, zero failures/errors/skips**. Receipts: `artifacts/desktop/r2-15-share-final.log`.

Real clipboard, screen/large-text/DPI checks remain held in [unfinished acceptance](unfinished-acceptance.md#r215--plan-126--sharing-and-most-replayed). No new host/library, credentials or account write. The most-replayed portion has not yet started at this commit; the task is not called complete.
