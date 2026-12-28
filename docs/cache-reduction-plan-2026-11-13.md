# Cache reduction plan

13 November 2026. Status: plan accepted by the owner on 13 November with its proposed defaults; started 22 November (owner: move past Automix, its phone checks moved to that night); every stage implemented on 22 November, 4b with option A, which the owner chose that day because the planned mechanism does not work with Media3 (see the log); phone checks tonight, and no full lane until 0.40.0. Owner's picks of 13 November: options 1, 4, 5, 6, 7, 8, 9, 12, 14 and 15 from the list of that day. Not picked, and not planned here: a size cap (2), a higher free-space floor (3), Sing and lyrics limits (10, 11), a background housekeeping job (13) and Android's cache quota (16).

Code references are to the working tree of 13 November (branch `kyant-phase6`, HEAD 47e20a9). Check them against the current code before each stage.

## What this changes

Today the playback cache has no size limit and loses audio only when the phone would have less than 2 GB free (owner, 9 November; `FreeSpaceCacheEvictor`, `MusicDiskCache.kt` 67–89). The main player loads ahead to the song's end, but at most 15 minutes and 48 MB ahead (`RIFF_AHEAD_MAX_MS`, `RIFF_AHEAD_BYTES`, `VolumeBoostProcessor.kt` 169–182 on 19 November), so a longer song, mix or episode is not loaded whole; stage 4b removes that limit. Nothing else removes audio except Settings → Clear playback cache. Sign-out and "Delete local data" do not touch it: `MusicDiskCache.clear` has one caller, `DownloadsScreen.kt` 159.

After this plan, the 2 GB floor and "no size cap" stay as they are. On top of them:

| # | Pick | What Riff will do |
|---|---|---|
| 1 | Age expiry | Remove cached songs not played for a set time (a setting; default proposed 30 days) |
| 4 | Skipped songs | Remove a song's new cache when it is skipped early, and soon remove audio that was loaded but never heard |
| 5 | Downloaded songs | Remove the cached copy once the song's download is complete |
| 6 | Stale entries | Remove an account's cache on sign-out, and a quality's cache once no network setting uses it |
| 7 | Never play | Remove a song's cache the moment it is blocked; a blocked artist's songs too |
| 8 | Eviction order | When the 2 GB floor forces removal, songs played often go last |
| 9 | Mobile data | Load the whole song ahead only on unmetered networks; one minute ahead on metered ones |
| 12 | Artwork | Give the artwork disk cache an explicit limit (proposed 100 MB) |
| 14 | Storage screen | One screen with the size of each store and a clear button for each |
| 15 | Manual clear | "Clear songs not played in…" beside Clear playback cache, showing what it frees first |

No new library, service or permission. Shared code only (`app/src/main`), except the Sing row of the storage screen, which goes through the existing `Edition.SingStorageRow` seam.

## Facts the design rests on

- Cache key: `audio:v2:$scope:(sabr|direct):$videoId:$itag:$mimeType:$bitrate` (`MusicCachePolicy.kt` 6). Its video id is the stream's `sourceVideoId` when there is one (`QueueCoordinator.kt` 157), so it is not always the track's id, and the quality name (High, Medium, Low) is not in it.
- `CachedStreamIndex` maps `scope|videoId|quality` to a cache key, for 512 songs at most. Older songs stay in the cache but leave the index.
- Each cached span has a last-touch time, updated on every read (`requiresCacheSpanTouches()` is true). Automix analysis and Sing also read from the cache, so they count as use.
- Listening is already timed: the service's 5 s ticks feed `EncoreListening`, and a play's end is `FINISHED`, `SKIPPED` or `STOPPED` (`EncoreStore.kt` 18, 148–182). History can be switched off, so nothing here may depend on it being on.
- Play counts per song are in `stats_daily` (`kind='song'`, key = media id).
- A complete download is always played instead of the stream (`PlaybackSources.kt` 154–161).
- Automix reads a streamed song only from the cache, once the start and an unbroken tail are there (`TrackAnalysis.kt` 70–100). Sing needs the whole song in the cache (`Sing.kt` 255–264).
- Data saver already limits loading to one minute ahead (`wholeSongMayLoad`, `VolumeBoostProcessor.kt` 128). `MeteredNetwork.metered` treats an unknown network as metered.
- Artwork uses Coil 3.3.0 with its default disk cache; nothing sets a size (`ArtworkImageLoader.kt` 17–55).

## Design

### Stage 0. Know which song each cache entry is

Every later stage needs to go from a cache entry to its song, account and quality, including entries that have left the 512-song index.

1. **Tag entries.** When a stream's index entry is written (`PlaybackSources.kt` 179–181), also store on the cache key, through Media3's content metadata, the track's video id, the scope and the quality name. Set a fourth tag, "heard", the first time a play of it counts as listened (stage 1, rule 4). Check first that Media3 1.11.1 keeps custom metadata names across restarts; if it does not, keep the same four fields in a side file beside the index, written the same way as `CachedStreamIndex`.
2. **Entries from before the change** have no tags. Use the index where it knows them; otherwise read scope and video id from the key. They are treated as heard, so no rule removes them early.
3. **One listing function** in `MusicDiskCache`: for each key, its scope, track id, quality, bytes, last-played time (the newest span touch) and heard flag. Pure rules take this list and return the keys to remove, so each rule is a unit test without a phone.
4. **One removal function**: removes the resource and its index entry together. It never removes a protected key: the song playing, the next one being preloaded or blended, and one being copied for Sing. The service publishes those keys; with no service running, nothing is protected.
5. **Census line.** Add one event to the playback event log: entries, bytes, and bytes by age (under 7, 30, 90 days, older), never heard, and duplicated by a download. Record it on the owner's phone before stage 1, so each stage's saving is measured, not guessed.

### Stage 1. Removals tied to an event (4, 5, 6, 7)

**Rule 4, skipped songs.** A play counts as listened at `min(30 s, half the song)`, the same threshold Smart downloads uses (`MusicCachePolicy.kt` 11); share one function.

- When a play ends as skipped below that threshold, and the song was not in the cache when the play started, remove what the play loaded. A song that was already cached is kept: skipping a favourite once must not delete it.
- Entries never heard (loaded ahead for a song that was then not reached, or left by a removed queue) are removed once they are three days old. This runs in the daily sweep of stage 2.
- The tracker lives in the service beside `EncoreListening` and is fed the same ticks, but does not depend on history being on.

**Rule 5, downloaded songs.** When a download reaches Complete (`OfflineDownloadEngine.kt` 253 and 274), remove that song's cache entries in that scope, every quality. If the entry is protected at that moment, the daily sweep removes it later: "a complete download exists for this entry" is a sweep rule as well.

**Rule 6, stale entries.**

- Account: on sign-out (`ProviderSessionManager.signOut`), and in "Delete local data for this account", remove that scope's entries. Switching between signed-in accounts removes nothing, since the owner can switch back; age expiry covers it.
- Quality: the qualities in use are the Wi-Fi pick, the mobile-data pick, and Low (Data saver, which moods switch on and off). When a pick changes (`DataSaverSettings.updateNetworkQuality`), remove entries of a quality no longer in that set. Entries without a quality tag are left to age expiry.

**Rule 7, Never play.** In `toggleNeverPlay` and the import path (`NeverPlayStore.addAll`), remove the blocked song's entries in that scope. For a blocked artist, find the artist's songs through `history_events.artist_id` and remove those; with history off, they go by age expiry. Downloads are not touched.

### Stage 2. Age expiry (1)

- A setting in Downloads and data: "Remove cached songs not played in" 14, 30, 60, 90 days or Never. Proposed default: 30 days.
- Rule: remove an entry whose last-played time is older than the setting. An entry is removed whole, never span by span.
- The sweep runs in the resolver's existing delayed prewarm, right after the disk cache opens (`ProviderStreamResolver.kt` 116–124), on I/O, at most once in 24 hours (a stored time). It applies, in order: never heard for three days, downloaded, stale quality, age. It writes one event line with what each rule removed.
- No background job: an unused app keeps its cache until it is next opened, which is acceptable because Android's own cache clearing covers that case.

### Stage 3. Play-count-aware eviction (8)

This only changes the order in which the 2 GB floor removes audio.

- Rank of a span: its last-touch time plus three days for each play of its song in the last 90 days, at most 20 plays (60 days). The lowest rank goes first. With history off every count is zero, which is today's order.
- `FreeSpaceCacheEvictor` keeps a map from cache key to play count. It is loaded off the main thread when the cache opens (one grouped query on `stats_daily`) and updated after each counted play. The evictor never reads the database inside a cache callback.
- A changed count re-ranks that key's spans (remove and add under the evictor's lock), since the sorted set orders by rank.
- Age expiry (stage 2) does not use the bonus: "not played in 30 days" means exactly that.

### Stage 4. Whole song only on unmetered networks (9)

- `wholeSongMayLoad` gains the network: load past one minute ahead only when Data saver is off and the network is unmetered. The value is read per decision, so a change of network takes effect in the same song.
- A song heard to its end is still cached whole, because bytes are cached as they are read. What goes is the early loading of the rest of a song the owner then skips.
- Costs on mobile data, to measure before this stage is called done:
  - A seek past the loaded minute waits for the network.
  - The tail arrives about a minute before the song ends. Automix needs the tail read and analysed before the blend, so more blends may fall back to the plain crossfade. Record the fallback rate on mobile data before and after.
  - Sing cannot prepare a streamed song until it has played through.
- This narrows the owner's whole-song decision of 9 November to unmetered networks. The Automix overhaul runs first (decision 7), so this stage is checked against the overhauled tail reading before it starts.

### Stage 4b. No 15-minute limit on loading ahead (owner, 19 November)

The owner found the limit while comparing with desktop, and asked for it to be removed in 0.40.0. Today the main player stops loading ahead at 15 minutes (`RIFF_AHEAD_MAX_MS`) or 48 MB (`RIFF_AHEAD_BYTES`), whichever comes first, so anything longer (a long mix, a live set, a podcast episode) is never loaded whole, seeks past that point wait for the network, and it never lands in the cache whole.

- **Load to the end, however long.** Wherever whole-song loading is allowed (stage 4: Data saver off and an unmetered network), the rest of the song is fetched to its end.
- **Into the disk cache, not memory.** The two limits also keep ExoPlayer's in-memory buffer small, so don't just raise them. Keep the in-memory buffer about as it is, and fetch the rest of the song straight into `MusicDiskCache` at low priority, after playback has started (for example Media3's `CacheWriter` on the same cache key). Playback then reads those bytes from the cache. One fetch per song, cancelled when the song changes or is skipped, so stage 4's rule against loading songs that are then skipped still holds.
- **Videos:** the 48 MB byte limit was there to stop a video long before its end. Keep that for video streams, or ask the owner if a video should load whole too.
- **Unchanged:** starting still needs only 0.5 s; Data saver and metered networks still stop at one minute ahead (stage 4); the 2 GB free-space floor still applies.
- **Shares the fetch** with Sing on streamed songs and with Automix's tail reading, which both need the whole song in the cache.
- **Checks:** a unit test of the rule (allowed / not allowed by Data saver, network and stream kind); on the phone, a song or episode longer than 15 minutes shows as loaded to its end on the seek bar, a jump near its end is instant, its cache entry is complete, and memory use stays flat.
- **Desktop:** desktop has never loaded ahead: it fetches 256 KB pieces only as playback reaches them (`HttpRangeByteSource`, `desktop/.../CachedByteSource.kt`). The same rule, with no time limit, comes to desktop in its own fix.

### Stage 5. Artwork limit (12)

- Give Coil's disk cache an explicit maximum in `configureArtworkLoader`; proposed 100 MB. Keep Coil's default directory so the artwork already cached stays valid; confirm the directory name in Coil 3.3.0 first.
- Measure the folder on the owner's phone before choosing the number. If it is already under 100 MB, the limit only stops future growth.
- The memory cache is unchanged.

### Stage 6. Storage screen and manual clear (14, 15)

- A new route, Storage, opened from Downloads and data. It replaces the single Clear playback cache row there.
- Rows, each with its size and a clear button that asks first and reports the result, following the existing dialog (`DownloadsScreen.kt` 152–163):
  - Downloads: size and count; the button opens the existing Downloads screen, where Delete all downloads already lives.
  - Playback cache: size and number of songs; Clear playback cache as now.
  - Sing instrumentals (Riff+ only, through `Edition.SingStorageRow`).
  - Lyrics (`timed-lyrics-v1`).
  - Artwork (Coil's folder; clearing also empties the memory cache).
  - Other: what is left of the cache folder (YouTube's player script copies, temporary files).
- Sizes are measured on I/O when the screen opens and after each clear.
- **Clear songs not played in…** under the playback cache row: a dialog with a choice of period, the size each choice frees, and a confirm. It uses the stage 2 rule with the chosen period. Proposed choices: 7, 14 and 30 days.
- The age setting of stage 2 sits on this screen too.
- New strings go in `strings.xml`; every control gets a test tag; rows follow the existing settings components, so the Kyant glass work applies to them without extra code.

### Stage 7. Documents and the full check

- `docs/features.md`: the Streaming line and "Downloads, storage and cache". `docs/privacy.md`: what is kept and each clear, including that sign-out and Delete local data now remove cached audio.
- Release notes for 0.40.0.
- `python scripts/quality/verify.py --lane pr`, both editions.

## Order, and what can be dropped

Stages 0 to 2 give most of the saving and are needed by 3 and 6. Stages 3, 4 and 5 are independent of each other. Stage 6 needs 0 and 2.

Suggested order: 0, 1, 2, 6, 5, 3, 4. Stage 4 is last because it is the only one with a playback cost.

## Checks per stage

Focused checks per stage, one full PR lane at the end, as for the other 0.40.0 work.

| Stage | Unit tests (Robolectric or plain) | On the phone |
|---|---|---|
| 0 | Tags survive a cache reopen; listing reports bytes and last-played; protected keys are never removed; removal clears the index entry | Census recorded before any rule runs |
| 1 | Skip below and above the threshold; already-cached song kept; never-heard at 2 and 4 days; download complete removes every quality; sign-out removes one scope only; quality change keeps Low; blocked song and artist | Skip ten new songs, download one cached song, block one: census shows each gone |
| 2 | Each period; Never; the 24-hour limit; order of rules; a protected key survives a sweep | Clock moved forward on a test install; event line matches the census |
| 3 | Rank order with 0, 1 and 20 plays; history off equals today's order; re-rank after a play | None needed beyond the unit tests |
| 4 | `wholeSongMayLoad` for each of Data saver and metered; network change mid-song | Mobile data: bytes loaded for a skipped song; seek wait; Automix fallback rate before and after |
| 5 | Loader builds with the limit | Folder size before and after a long browse |
| 6 | Screen shows each row; each clear asks first, keeps downloads, reports a failure in the dialog; period dialog shows sizes | Both editions: sizes agree with Android's app storage screen |

Existing tests that must keep passing unchanged: `CachedStreamIndexTest`, `CachedTailTest`, `MusicCachePolicyTest`, `DownloadControlsTest`, `PlayerConfigBoundaryTest`.

Phone work follows the standing rules: a test install, not the owner's real Riff, unless the owner says otherwise.

## Risks

| Risk | Handling |
|---|---|
| Removing audio that is being read | Protected keys (stage 0). A removed entry that is read anyway already falls back to the network (`FLAG_IGNORE_CACHE_ON_ERROR`) |
| A favourite is removed after one skip | Rule 4 only removes what that play itself loaded |
| More mobile data, not less, after removals | Rules remove songs the owner did not listen to or already holds as a download; the census shows re-fetches if they appear |
| Automix and Sing find fewer songs cached | Stage 4 measures it; stages 1 and 2 only remove songs unheard, skipped or long unplayed |
| Sweep slows the first play | It runs after the cache opens in the delayed prewarm, on I/O, once a day; time it in the event line |
| Custom metadata not kept by Media3 | Checked first in stage 0; the side file is the fallback |
| Evictor lock held too long when re-ranking | Re-rank one key's spans at a time; no database read under the lock |

## Decisions (owner, 13 November 2026: the proposed defaults, all accepted)

1. **Age expiry default:** 30 days.
2. **Manual clear periods:** 7, 14 and 30 days.
3. **Skipped songs:** remove everything the play loaded; the first 512 KB is not kept.
4. **Mobile data (reversed 24 November, Phase 1b):** originally capped at one minute ahead on metered networks; removed on the owner's word so whole songs load on mobile data too, with Data saver as the sole 1-minute cap.
5. **Artwork limit:** 100 MB, after the folder is measured.
6. **Where the storage screen goes:** it replaces the Clear playback cache row in Downloads and data.
7. **When this runs:** after the Kyant branch is merged and after the Automix overhaul is finished (owner, 13 November: Automix first). Stage 4 touches what Automix reads, so before it starts, check its tail timing against the Automix code as the overhaul left it, and update this plan where they differ.

## Implementation log

| Stage | State | Commit | Checks |
|---|---|---|---|
| 0 | Implemented 22 Nov; verified on debug builds 23 Nov; real Riff+ 0.30.0 predates `cache_census` (`dumpsys diskstats` baseline: 180.7 MB cache, 260.9 MB data, 135.2 MB app) | 2b0b2596 | `MusicCacheEntriesTest` 7/7; `CacheChecksInstrumentation` on Riff+ & Riff debug (census_before/after_skips/after) |
| 1 | Implemented 22 Nov; verified on phone 23 Nov (both editions) after fixing `rule=skip` `CacheDataSink` close race (`942dc0db`) | 267877cc, 942dc0db | `MusicCacheRulesTest`; phone `cache plus` & `cache riff`: 10/10 `rule=skip` (2.0 MB each), `rule=downloaded` (2.0 MB), `rule=never_play` (2.0 MB), `census_after` 0 entries / 0.0 MB |
| 2 | Implemented 22 Nov; forced sweep + 31-day age expiry verified on phone 23 Nov (`aged=11 mb=45.1 ms=35` via `sweepCache(nowMs = now + 31d)` without touching phone clock) | 0726b5b9 | `MusicCacheRulesTest`, `MusicCacheSweepTest`; phone `CacheStage2And4DeviceTest`: 11 heard cached songs (45.1 MB) → 0 entries / 0.0 MB in 35 ms |
| 6 | Implemented 22 Nov; **cleared by owner on phone 23 Nov** (Storage screen checked against Android App Info storage) | 71afe044 | `StorageScreenTest` 5/5 (with stage 5's); `DownloadControlsTest` 2/2 through the new page; owner phone check 23 Nov |
| 5 | Implemented 22 Nov; measured on debug builds 23 Nov (`coil3_disk_cache`: 4.6 MB Plus, 2.9 MB Riff) | 71afe044 | `StorageScreenTest`; phone `du -sk cache/coil3_disk_cache` after `cache plus` (4680 KB) and `cache riff` (3012 KB) |
| 3 | Implemented 22 Nov | 878f6e8f | `MusicCacheRankTest` 3/3; `EncoreRepositoryTest` (plays since a day) |
| 4 | Implemented 22 Nov; verified on real mobile data (Jio 5G metered) 23 Nov — both 1-min cap and Automix tail fallback rate (`0%`, 4/4 `tail=cache`) | 9b2197c6 | `WholeSongLoadingTest`, `SeekBackBufferTest`; phone metered checks: 23-min track capped at `683/1412 s` (~1 min ahead), seek `-60 s` in 798/834 ms; `CacheStage2And4DeviceTest`: 5/5 mobile transitions (`deck=1`), 4/4 `automix_plan tail=cache`, `0` fallbacks (`tail=none=0`, tail analysis 5.6–7.9 s) |
| 4b | Implemented 22 Nov with option A (owner, 22 Nov); verified on unmetered Wi-Fi 23 Nov after shrinking piece size to 1 MB (`LONG_SONG_PIECE_BYTES = 1 MB`) | ab3387a6, 08a98a45 | `LongSongFetchTest` 5/5; phone Wi-Fi on 19-min track: `long_song_fetch result=whole mb=2.6 ms=1297`, seek to `-60 s` resumed in `180 ms` from disk (down from `514 ms` with 4 MB pieces), Java memory flat `52→49 MB` |

**Stage 0 (22 Nov).** `MusicCacheEntries.kt`. **Media3 1.11 keeps custom metadata across a reopen** (tested: tags written, the cache released and opened again, read back), so no side file. Tags `riff-track`, `riff-scope`, `riff-quality`, `riff-heard` ("0"/"1") are written beside the stream index entry (`PlaybackSources`); a second tag keeps the heard flag. Heard: `CacheHeard`, fed the service's existing 5 s yt-song tick (the one `offline.listened` uses, so it does not depend on history), marks the song's entries in that scope once per play at `listenedThresholdMs` = min(30 s, half), now shared with Smart downloads. Listing `listCacheEntries`: tags, else the stream index (new `byCacheKey`), else the key; untagged entries count as heard. **Changed from the plan:** protection is by track id, not cache key, because a catalog item's key exists only after its lookup; the service publishes the current and next songs (`playerSongs`, on each transition and queue change, released on destroy), and Sing's `copyWhole` holds its song while copying. The blend's incoming song is the player's next one, so it is covered. Removal `removeCacheEntries` removes the resource and its index line (`removeKey`). Census `cache_census entries= songs= mb= over_7d_mb= over_30d_mb= over_90d_mb= unheard= unheard_mb= downloaded= downloaded_mb= untagged=` is logged once per process start after `disk_cache_ready`; ages are cumulative (last played more than N days ago); its fields are on the event log's list. No rule removes anything yet.

**Stage 1 (22 Nov).** `MusicCacheRules.kt`: pure rules over the stage 0 listing, and `cleanCache` (logs `cache_removed rule= count= mb=`). **Changed from the plan:** (a) rule 4 removes a skipped song's *unheard* entries instead of testing "not in the cache when the play started": the next song is usually loaded ahead before it starts, so that test could not tell a new song from a favourite; a song ever heard, or cached before the tags, keeps its entry. The skip is seen at the service's transition (`CacheSkips`; `encoreEndedBy` SKIPPED), and protection is now updated first in the transition. (b) Rules act only on an already open cache (`MusicDiskCache.isOpen`), so no rule opens the shared cache in the background (the app opens it at start; a rule missed before that is the sweep's). Hooks: download Complete in both `OfflineDownloadEngine` paths; sign-out in `AccountScreen` (the scope read before signing out; guest and device-local skipped); Delete local data in `LocalDataController` ("cached songs" part, counted); `DataSaverSettings.updateNetworkQuality` keeps {Wi-Fi pick, mobile pick, Low} as `AudioQuality` names (HIGH, AUTO, LOW); Never play in `toggleNeverPlay` and the import (`LocalDataTransfer`), an artist's songs from `HistoryRepository.artistSongs` (history_events.artist_id; none with history off). The three-day never-heard rule (`CacheRules.neverHeard`, by last touch) is written; it runs in stage 2's sweep.

**Stage 2 (22 Nov).** Age setting `music_cache`/`max_age_days` (14, 30, 60, 90, 0 = Never; 30 by default). `sweepCache` runs after the census in the resolver's prewarm, at most once in 24 hours, applying never heard (3 days), downloaded, stale quality and age in that order, each entry counted under the first rule that picks it; one line `cache_sweep never_heard= downloaded= quality= aged= mb= ms=`. **Changed from the plan:** the age setting sits on the Storage page (stage 6) only, not also in Downloads and data, since that page is one tap from there.

**Stage 6 (22 Nov).** `StorageScreen.kt`, route `Settings(Storage)`, opened by a Storage row in Downloads and data that replaces Clear playback cache and the Sing row there. Rows: Downloads (opens the Downloads screen), Clear playback cache (its dialog keeps the old tags and wording), Clear songs not played in… (7, 14, 30 days, each with what it frees now; protected songs not counted or removed; `cache_removed rule=manual`), the age choices, Sing through `Edition.SingStorageRow`, Lyrics, Artwork (disk and memory). Sizes are measured on I/O when the page opens and after each clear; a failure stays in the dialog that asked. **Changed from the plan:** Other shows its size only, with no clear, because a file there may be in use (a player script, a Sing copy being written).

**Stage 5 (22 Nov).** Coil 3.3.0's default folder is `cacheDir/coil3_disk_cache` with a limit of 2 % of the disk, at most 250 MB. The loader now names that same folder (so what is cached stays valid) with a 100 MB limit. Measured on phone 23 Nov: `4.6 MB` (Plus) and `2.9 MB` (Riff), well under 100 MB, so the cap bounds future growth.

**Stage 3 (22 Nov).** `MusicCacheRank.kt`. The evictor ranks spans by last touch + 3 days per play of the song in 90 days (at most 20), lowest first; with no counts it is the old order. Counts per (scope, song) come from one grouped `stats_daily` query (`EncoreRepository.songPlaysSince`) loaded after the cache opens in the prewarm, before the census; history off loads nothing. A counted play is the stage 0 heard mark (`MusicDiskCache.markHeard`), which adds one play when history is on. A changed count removes and re-adds only that song's spans under the evictor's own lock; the evictor never reads the database. Counts older than 90 days drop out at the next start.

**Stage 4 (22 Nov).** `wholeSongMayLoad(bufferedUs, dataSaver, metered)`: past one minute ahead only with Data saver off on an unmetered network. The network comes from `MeteredNetwork` (kept current by a network callback, no binder call per decision), read on each loading decision, so a change of network applies within the song. Checked against the overhauled tail reading: a stream's tail is read from the cache once the cached run reaches the end (`cachedTailMs`); on a metered network the run reaches the end about a minute before the song ends, so the tail can still be read before the blend, with less time to analyse it. Measured on real mobile data 23 Nov (`CacheStage2And4DeviceTest`): 5/5 blends (`deck=1`), 4/4 `automix_plan tail=cache`, **0 % fallback** (tail analysis 5.6–7.9 s).

**Stage 4b (22 Nov): the plan's mechanism does not work.** Media3 1.11.1's cache locks ranges (`CachedContent.lockRange`), and the player reads a stream with an open-ended request, so its cache reader locks from where it is loading **to the end of the song**. It keeps that lock while its memory buffer is full, because a progressive loader waits with its source open. A `CacheWriter` on the same key, as the plan suggests, then either waits for that lock until the song changes (it downloads with `FLAG_BLOCK_ON_CACHE`), or, started first, holds the lock itself so that none of what the player loads is written to the cache. Either way the long song does not land whole, or downloads twice. Options for the owner: (A) for songs of 14 minutes or more only, the player reads the cache in bounded pieces (say 2 MB), so its lock covers one piece, and a low-priority writer fetches ahead of it; this changes how those songs are read, and with SABR each piece not yet cached is a new request. (B) Let the player itself load long audio to its end, accepting memory of 1 to 2 MB a minute by quality (a two-hour mix 120 to 230 MB), videos keeping 48 MB. (C) Leave 4b for after 0.40.0. A draft of the writer is kept outside the repository.

**Stage 4b, option A (owner, 22 Nov).** `LongSongFetch.kt`. A song of 14 minutes or more (`LONG_SONG_MS`) whose stream the audio cache keeps (never a video or a live stream) is read by the player through `PieceReads`: bounded 4 MB requests, one after another, so the player's cache lock covers at most one piece. A piece that ends early is the song's end; Media3's cache reader then stores the length itself (read from its bytecode, and tested), so a SABR song, whose length is not known, is still seen as whole. A direct stream's known length keeps the last piece inside the song. When the main player's load control finds its memory buffer full while whole songs may load (`WholeSongLoadControl.memoryFullAtMs`), the service's next event or 5 s tick starts one fetch for the playing song (`fetchRest`, I/O at background priority). It walks the song from its start, skips what is cached, steps past a range another reader holds (probing with `startReadWriteNonBlocking`) instead of waiting on it, and writes each hole through the cache. It stops at the end, on a new song, with Data saver on or on a metered network, and gives up if more than 16 MB in a row is held. That only happens with an open-ended reader, the case a test reproduces. A pause does not start a fetch. One `long_song_fetch result= mb= ms=` line per fetch. With SABR the writer drives the song's one shared download forward (`SabrAcquisition`), which spills to disk past 8 MB, so the bytes the player has not read yet wait on disk, not in memory. The memory limits (15 minutes, 48 MB) are unchanged, and videos keep them as before.

**Phone verification (23 Nov, commits `942dc0db`, `08a98a45`, `64af3c74`).** Ran `CacheChecksInstrumentation` on both Riff+ debug and Riff debug (`I2217`, Android 16, on metered Jio 5G cellular). Caught and fixed a real race in Stage 1 (`rule=skip`): `cleanCacheLater` fired ~2 ms after `onMediaItemTransition`, ~0.2–1.2 s *before* ExoPlayer's loader closed `CacheDataSink` and committed the skipped song's ~2 MB `.v3.exo` span, so `rule=skip` logged `mb=0.0` while leaving 18.0 MB on disk. Fixed `cleanCacheLater` (`MusicCacheRules.kt`) to delay `"skip"` cleanups by 2 s (plus one 2 s retry if picked entries still report `0` bytes); re-run on both editions deleted 10/10 skipped songs (`mb=2.0` each), `rule=downloaded` (`mb=2.0`), and `rule=never_play` (`mb=2.0`), leaving `census_after` at `0 entries / 0.0 MB`. Verified Stage 4 metered limit on mobile data: on a 23-minute track (`1412 s`), buffering stayed capped at ~1 min ahead (`683/1412 s` after 600 s), `long_song_fetch` stayed off on metered data, and seeking to `-60 s` resumed in `798 ms` (Plus) / `834 ms` (Riff) with flat memory (`pss 419→395 MB` Plus, `445→428 MB` Riff). Verified Stage 4b on unmetered Wi-Fi after shrinking `LONG_SONG_PIECE_BYTES` from `4 MB` to `1 MB` (`08a98a45`): 19-min track fetched whole (`long_song_fetch result=whole mb=2.6 ms=1297`), seek to `-60 s` resumed from disk in `180 ms` (down from `514 ms`), Java memory flat `52→49 MB`. Verified Stage 2 age expiry and Stage 4 mobile-data Automix fallback rate via `CacheStage2And4DeviceTest` (`64af3c74`): `sweepCache(nowMs = now + 31d)` removed 11 heard cached songs (`aged=11 mb=45.1 ms=35`, `census_after` 0 entries / 0.0 MB) without touching the phone clock; on real mobile data, 5/5 transitions were shape C blends (`deck=1`), 4/4 plans resolved `tail=cache`, and fallback rate was **0 %**. Stage 6 Storage screen cleared by owner on phone (23 Nov). All cache stages (0–6 & 4b) are verified and closed.

**Desktop port (23 Nov).** Riff for Windows ports every stage as desktop `PLAN.md` Task 13.6, on `desktop/foundation`, inside its existing cache budget.

**A cache that keeps itself (25 December 2026, full Riff only).** The owner asked for a dynamic cache that cleans itself regularly, which replaces two earlier decisions here: "no size cap" and "no background job". `CacheKeeper.kt` and `CacheKeeperTile.kt` (`app/src/plus`); Riff Lite keeps the rules above unchanged, through neutral defaults in `EditionFeatures`.

- **Size.** Automatic is a fifth of what the phone could spare with the cache gone (free space plus the cache, less 2 GB or a twentieth of the phone, whichever is more), between 256 MB and 8 GB. The user can choose 512 MB to 16 GB instead. The 2 GB floor stands above both.
- **Order.** Stage 3's rank decides what goes. What plays now and the next five songs of the queue never go for the size, and for the floor only when nothing else is left (`FreeSpaceCacheEvictor.most`, `CacheProtection`). The five also hold for every other rule, in both editions; it was one song before.
- **When.** After the cache opens; when Riff goes out of sight, at most every half hour; when Android says storage is low; and once a day while the phone is idle (`CacheKeeperJob`), which also runs stage 2's sweep. "Clean now" does the same at once.
- **Left-over files.** Exports, shares, ringtone parts, Sing copies and halves of downloads in the cache folder go after a day without a change, by name (`leftovers`). Not touched: `sabr-spool`, `solver-players`, `http-engine-quic`, WebView's own folder, backup transfers and queue files, which are in use or look after themselves. Lyrics (80 songs), song backgrounds (200), artwork (100 MB) and moving covers (150 MB, cleared daily) had limits already; moving covers also go when less than 2 GB is free.
- **Tests.** `CacheKeeperTest`, `MusicCacheRankTest`, `KeepOutsideTest` (left-over files).
