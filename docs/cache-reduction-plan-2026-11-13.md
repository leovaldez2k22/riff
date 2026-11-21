# Cache reduction plan

13 November 2026. Status: plan accepted by the owner on 13 November with its proposed defaults; queued until the Kyant branch is merged and the Automix overhaul is finished; nothing implemented. Owner's picks of 13 November: options 1, 4, 5, 6, 7, 8, 9, 12, 14 and 15 from the list of that day. Not picked, and not planned here: a size cap (2), a higher free-space floor (3), Sing and lyrics limits (10, 11), a background housekeeping job (13) and Android's cache quota (16).

Code references are to the working tree of 13 November (branch `kyant-phase6`, HEAD 3aeca51). Check them against the current code before each stage.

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
4. **Mobile data:** always one minute ahead on metered networks; no setting to allow whole-song loading there.
5. **Artwork limit:** 100 MB, after the folder is measured.
6. **Where the storage screen goes:** it replaces the Clear playback cache row in Downloads and data.
7. **When this runs:** after the Kyant branch is merged and after the Automix overhaul is finished (owner, 13 November: Automix first). Stage 4 touches what Automix reads, so before it starts, check its tail timing against the Automix code as the overhaul left it, and update this plan where they differ.

## Implementation log

Nothing yet.
