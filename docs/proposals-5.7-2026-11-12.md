# Roadmap 5.7: four listening proposals, for discussion on 13 November 2026

These are the four product ideas in roadmap section 5.7 of [the consolidated roadmap](consolidated-audit-and-implementation-roadmap-2026-11-11.md). The owner asked for a page on each before deciding (12 November). None is needed for the performance and correctness work. Nothing here has been built. The questions at the end of each section are the owner's to answer.

---

## 1. Offline Home

**The problem.** Home shows nothing useful until the provider's feed arrives. Placeholder shelves are sized like the real ones (W3), but since rc17 Home deliberately waits for the fresh feed, and it never shows yesterday's recommendations. With a weak or no connection, a listener with 300 downloaded songs sees skeletons or an error, while their music is already on the phone.

**The proposal.**
- Show two local shelves at once, above where the feed will land:
  - **Continue**: the song the listener stopped in, with its position.
  - **Downloaded**: recently played downloads, ordered by `lastPlayed` from `OfflineMusicStore`.
- Both come from local data only, so they appear on the first frame.
- The feed's shelves still wait for the fresh feed, exactly as today. No cached recommendation is ever shown.
- Offline or after a feed error, the local shelves stay and the error row sits below them. Today the error row is all there is.

**What it keeps.** The fresh-feed policy: no stale provider shelves. Shelf order once the feed arrives. The forgotten-favourites slot.

**Cost.** Small to medium. Two `HomeRowShelf`s fed from existing stores, plus keys (E4's occurrence keys already fit). It needs a decision on how these shelves look next to Speed dial, which already shows pinned items.

**Questions.**
1. Should Continue and Downloaded show always, or only when offline or before the feed arrives?
2. Should they go above Speed dial or below it?
3. Should Downloaded be a fixed count (say 10) or everything with "See all" leading to Downloads?

---

## 2. Lyric seek preview

**The problem.** Dragging the seek bar shows only a time. To find the chorus, the listener has to drop the thumb, listen, and try again.

**The proposal.**
- While the thumb is held, a small label above it shows the lyric line at that time. `PlayerLyrics.rowAt` (new in E10) already answers "which line is at time t" without allocating.
- With no lyrics loaded, nothing extra shows. No request is made during the drag; only lyrics already in memory or on disk count.
- Optionally, a faint mark under the bar where the cached audio ends, so the listener knows which part plays at once offline. `MusicDiskCache` knows the cached ranges.
- There is no waveform and no audio analysis.

**What it keeps.** The seek bar's size, haptics, TalkBack values and the Riff+ replay-peak strip. Reduced motion means the label appears without a fade.

**Cost.** Small for the lyric label: one composable that reads the drag position in draw or layout. The cached-range mark is medium, because it needs a listener on the cache's spans for the current song.

**Questions.**
1. Do you want the lyric label?
2. Do you want the cached-range mark, or is it too subtle to be worth it?
3. Should the label show in the collapsed player's seek bar too, or only the full player's?

---

## 3. Queue provenance and remaining time

**The problem.** The queue mixes what the listener chose with what autoplay or radio added, and it looks the same. It also never says how long is left. That matters when a sleep timer is set "to end of queue".

**The proposal.**
- Rows that autoplay or radio added (the coordinator already tracks them: `QueueCoordinator.isAutomatic(entry)`) get a quiet "Added for you" divider above the first such row, or a small icon on each.
- The queue header shows the time remaining, for example "1 h 12 min left". This is the sum of the known durations from the current position.
  - Songs with no duration yet count as unknown, shown as "about".
  - It updates when the queue changes, not every second.

**What it keeps.** Row height, drag reorder, swipe actions, E12's remembered rows and the history toggle.

**Cost.** Small to medium.
- The automatic flag needs to reach `QueueEntry` in the UI state. Today it lives only in the service. This means one boolean in the session's queue extras.
- Remaining time needs durations on `QueueEntry`. Most `ProviderTrack`s carry one; local files do.

**Questions.**
1. Should the provenance be a divider ("Added for you" once) or per-row icons?
2. Should the remaining time show always or only when the queue is longer than, say, 5 songs?
3. Should removing all the automatic songs be one action ("Clear suggestions")?

---

## 4. Recovery in place

**The proposal.** When a song is resolving, buffering, recovering or has failed, say so where the listener is looking, with a retry. Today the mini player just looks idle.

**Recommendation: fold this into 5.6.1** (mini-player status, already in E7). 5.6.1 puts that status on the mini player's second line, with an accessible retry. A separate recovery surface would be a second status system for the same states. If 5.6.1 goes ahead, this proposal needs no work of its own.

**Question.**
1. Do you agree to treat this as done by 5.6.1?
