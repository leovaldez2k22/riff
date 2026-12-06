# Riff — exhaustive codebase review (read-only)

**Audit date:** 24 November 2026  
**Mode:** read-only. No production code, build file, test, branch or account was modified. The only repository file written is this report.  
**Scope:** Android phone app (`:app`, Riff and Riff+ editions, `:benchmark`), Windows desktop app (`:desktop`, `:desktop-data`), native C++ (`riff-audio`, `riff-update`, `riff-webview`, `riff-windows`), shared Wi-Fi sync (`:riff-sync`), build/packaging/CI, and the test suites.

## 1. Audit metadata and coverage proof

### 1.1 Roots and revisions inspected

| Component | Root | Branch | Commit | Working tree |
|---|---|---|---|---|
| Android phone | `C:\Volume D\Riff` | `codex/desktop` | `a1a73d77` | clean except four documentation files (recorded, not part of the code audit) |
| Windows desktop, native, shared sync | `C:\Volume D\Riff\.claude\worktrees\desktop` | `desktop/foundation` | started at `394538f2` + 5 uncommitted files; an external process advanced the worktree to `7d6ffbdd`, then `2c028bd9` during the audit | clean at the commit quoted in each verdict (`7d6ffbdd`/`2c028bd9`) |

**Snapshot drift:** the desktop worktree was at `394538f2` plus five uncommitted files when the audit began. While it was running, an external process committed those files and three bug-fix commits (`5e899f66` "Fix live-tested Wi-Fi sync, lyrics, full player menu, tooltip, and audio timeout bugs"; `7d6ffbdd` parity register; `2c028bd9` lyric-gap row). Wave 1 findings therefore cite the snapshot they read. Every CRITICAL/HIGH and every selected MEDIUM was re-checked by a Wave 3 verifier against the then-current source, with the commit named in its verdict. Findings fixed by `5e899f66` are recorded as dropped; findings that remain are reported with current locations. The phone worktree stayed at `a1a73d77`. The desktop worktree's embedded `app/` copy is newer than the phone root and already contains the raw-socket Wi-Fi fix; this is treated as a parity/merge gap, not as a phone fix.

The main worktree contains only build outputs under `desktop/` and no `native/` directory; the desktop and native source exists solely in the registered worktree above. Both copies of `:riff-sync` were inspected and diffed (phone root and desktop worktree).

### 1.2 Model and orchestration mandate

- Every shard auditor and verifier was spawned with model id `opencode-go/deepseek-v4.1-flash`, display name **DeepSeek V4.1 Flash 1017**, variant **`max`** (`opencode-go/deepseek-v4.1-flash#max`).
- Preflight confirmed the model exists on **OpenCode Go** with variants `low`, `high`, `max`; `max` was selected for every spawn. No fallback model or lower variant was used.
- Concurrency was held below the 20-instance ceiling (19 maximum in flight).
- The coordinator did not audit whole modules itself: it performed repository discovery, shard planning, adversarial verification assignment and synthesis.

### 1.3 Production coverage

| Area | Production code files | LOC | Shards |
|---|---:|---:|---:|
| Android `app/src/main`, `app/src/plus`, `app/src/riff` (Kotlin/Java) | 331 | 51,959 | 19 |
| Desktop Kotlin (`desktop/src/main`, `desktop-data/src/main`, `desktop/src/updateHelper`) | 407 | 49,319 | 21 |
| Native C++ (`native/**/*.cpp`, `*.h`) | 12 | 1,710 | 3 |
| Packaging (`desktop/packaging/**`) | 2 | 189 | (with desktop misc) |
| Shared `riff-sync/src` | 11 | 1,433 | 1 |
| **Production total** | **763** | **104,610** | **44** |

All 331 Android production source files are assigned to exactly one production shard (manifest-verified: assigned count equals production count). All desktop, native and shared-sync production files are assigned to the desktop/native/shared shards; SQLDelight migrations and schema files were added to the data shard's brief.

### 1.4 Test, build and CI coverage

| Area | Files | LOC | Shards |
|---|---:|---:|---:|
| Android unit/instrumentation tests (files ≥120 LOC, plus all device suites) | 110 | 23,386 | 7 |
| Desktop unit/acceptance tests (files ≥100 LOC) | 141 | 23,598 | 7 |
| Build, signing, release, scripts and CI | 40 | — | 2 |

### 1.5 Exclusions and why

- Generated build outputs (`build/`, `.gradle/`, `.kotlin/`), compiled classes, APKs, DLLs and test images: not source.
- `gradle/verification-metadata.xml` (7,947 generated lines), Gradle wrapper JAR, vendored `soundtouch-2.4.1.tar.gz`, fonts, icons, screenshots and binary media: generated, vendored or non-code assets.
- Translated resource trees (`res/values-*`), drawable/mipmap assets and the 1,490-line `strings.xml`: user-facing resource data, not executable code. The two Android manifests (main and Plus) were audited in the build shard.
- Files under historical worktrees `artifacts/`, `output/`, `.gemini/`, `.codex/` and old OpenCode worktrees: not the working source.

### 1.6 Method

1. **Phase 0:** inventory both apps, native, sync, build/CI; pin roots, branches and commits; generate non-overlapping shard manifests capped at roughly 2,000–3,800 LOC.
2. **Wave 1:** vertical module auditors read every assigned file in full and wrote evidence-only findings with exact locations, traces and fixes.
3. **Wave 2:** cross-cutting specialists swept concurrency/lifecycle, security/privacy, leaks/resources, audio correctness, data integrity, phone↔desktop parity, and dead code/maintainability.
4. **Wave 3:** independent adversarial verifiers re-opened every CRITICAL/HIGH and ambiguous MEDIUM, tried to disprove it, corrected line numbers/severity, and merged duplicates.
5. **Phase 4:** this report.

### 1.7 Execution and verification statistics

- **85 subagent attempts** across production, test, build, cross-cutting and verifier roles. **82 completed**; **3 were interrupted by the OpenCode Go 5-hour usage limit** (C7 maintainability, the C1 concurrency verifier, the C3 resource verifier). No attempt silently fell back to another model or a lower reasoning variant.
- **60 file-manifest shards** (44 production, 14 test, 2 build) + **7 cross-cutting specialists** + **18 adversarial verifier assignments**.
- **Reported by Wave 1/2:** 4 CRITICAL, 57 HIGH, 330 MEDIUM, 424 LOW (shard-level, including test-quality items).
- **After Wave 3:** **0 CRITICAL, 36 HIGH** survive; 30+ MEDIUM were independently re-verified; 3 claims were dropped as false positives and 3 duplicate highs were merged. The full downgrade table is Appendix B.
- **Runtime evidence:** one desktop test failure was reproduced by running the exact JUnit test (`BUILD FAILED`, `AssertionError at LiveAuditFixesTest.kt:122`); the Media3 1.11.1 dispatch behaviour used to drop `AND-PLAY-01` was checked against the version in the Gradle cache (`javap` on `ListenerSet`/`ExoPlayerImpl`). All other verdicts are static code/bytecode evidence with exact paths and lines.

## 2. Executive summary and highest-risk issues

### 2.1 Headline

- **0 CRITICAL findings survived adversarial verification.** Four were reported by Wave 1; all four were downgraded after checking reachability (the update helper has no production caller; the Wi-Fi sync feature is debug-gated; the desktop mood-photo composition crash is not reachable from normal provider data).
- **36 HIGH findings survived**, concentrated in four clusters: Wi-Fi sync/data integrity (phone, desktop and shared protocol), release/startup correctness, desktop UI/settings state, and one native audio use-after-free. No memory-corruption or remote-code-execution path was confirmed.
- **815 shard-level findings** were recorded in total (including test-quality and low-severity hardening items). The report below gives full evidence for every verified HIGH, a table of re-verified MEDIUM, and a per-module inventory of the remaining reports.
- The most important caveat for prioritisation: **the phone Wi-Fi sync UI is compiled only in debug builds** (`wifiSyncShown = BuildConfig.DEBUG`), and the **desktop update helper/bootstrapper is not wired into production**. Findings in those areas are release-readiness blockers for 0.40.0, not live regressions in the published 0.30.0 app.
- The phone worktree stayed at `a1a73d77`. The desktop worktree advanced during the audit (`394538f2` + dirty → `5e899f66` → `7d6ffbdd` → `2c028bd9`), so each verdict names the commit it checked. One HIGH (the stale desktop test) is a direct consequence of that movement.

### 2.2 Top 15 highest-risk verified issues

| # | ID | Severity | Issue | Why it matters |
|---|---|---|---|---|
| 1 | `COORD-VERSION-01` | HIGH | `app/build.gradle.kts:22-23` still declares `versionCode 36` / `versionName "0.30.0"` although the working release is 0.40.0 (37) | No override exists; `build-release-candidate.ps1` names artifacts from this literal and the installer rejects the code-36 APK as `WrongVersion`. A 0.40.0 release cut from this tree cannot ship correctly. |
| 2 | `DESK-TESTS-5-01` | HIGH | `LiveAuditFixesTest.menuLabelsEndInAnEllipsisAndTheOutputMenuIsWider` fails on current HEAD | Reproduced by running the single test: the source guard still searches `private fun OutputChooser(`, but production changed it to `internal` in `201df351`. The desktop PR lane runs this suite. |
| 3 | `C6-01` | HIGH | Phone and desktop file the same signed-in account under different sync keys (`s2_…` vs `account_…`) | Synced account data never applies on either device; the laptop grows a hidden duplicate scope. This silently defeats the account half of Wi-Fi sync. |
| 4 | `C6-02` | HIGH | Songs received over sync are forced into the desktop's `guest` scope | Signed-in listening is recorded as signed-out listening on the laptop and then synced back; history/Encore attribution is wrong on both devices. |
| 5 | `C6-03` | HIGH | "Keep everything" history retention has no wire representation | The laptop substitutes its 90-day default, re-broadcasts it, and both devices prune older history and Encore totals; the phone's "keep forever" is silently lost. |
| 6 | `C5-01` | HIGH | Sync change-log sequence numbers are reused after `pruneDeleted` | New changes are numbered at/below peers' monotonic cursors, so `changesSince` never returns them. Edits are permanently invisible to every paired device while both apps report "up to date". |
| 7 | `C5-02` | HIGH | Phone backup truncates the existing document (`openOutputStream(uri, "wt")`) before copying the new one | A kill/power loss mid-copy destroys the only backup; restore then rejects it as truncated. The desktop exporter already does temp+fsync+atomic move. |
| 8 | `SHARED-SYNC-03` | HIGH | A `changes` batch has no byte budget; an over-1 MiB batch throws during encoding | The ack/cursor never advances, so the same records fail on every reconnect — permanent sync wedge reachable with one large playlist. |
| 9 | `AND-WIFI-01` / `AND-WIFI-02` / `AND-WIFI-07` | HIGH | Phone sync logs records as applied when the store dropped them (caps/commit failure), then tombstones them; unheld-account records are tombstoned later; sync writes bypass live `LocalCollections`/history state | Silent cross-device deletion of favorites, playlists, pins, searches and blocks; a synced favorite can be erased by the next ordinary save. |
| 10 | `DESK-SYNC-02` | HIGH | Desktop merge arbitrates against a stale change log | A newer desktop edit can be overwritten by an older phone edit, and local deletions do not travel until the next connect. |
| 11 | `DESK-DATA-01` | HIGH | Crossing the 100,000-occurrence history cap rebuilds the whole Encore rollup inside the playback write transaction | Every play at the cap (and every ~8 minutes once history passes 90 days) runs `rebuildDaily` + `EncoreRollup.rebuild` while holding the single writer lock: multi-second to multi-minute playback stalls. |
| 12 | `AND-LYRICS-01` | HIGH | Lyric-card bitmap height is taken from an uncapped `StaticLayout` of provider text in `produceState` | A multi-thousand-character line allocates hundreds of MB and kills the process during Share. |
| 13 | `AND-PLAY-02` | HIGH | Sleep timer and widget Pause act on the paused local `ExoPlayer`, never the Cast receiver | "Sleep in 30 min" leaves a speaker playing all night; songs timers never arm. The widget can never pause a speaker and shows the wrong state. |
| 14 | `DESK-HOST-01` / `DESK-OS-01` | HIGH | Host init runs as one un-retried `enqueue` action; `SingleInstance.encode` uses `require(valid(...))` before any window | A corrupt/foreign session DB, unwritable directory or a relative/missing/unsupported launch argument aborts startup permanently or silently, with no recovery path. |
| 15 | `DESK-NATIVE-AUDIO-1-01` | HIGH | COM notification objects keep raw `Sink*`/`OutputRouteWatch*` pointers that `~Sink`/`~OutputRouteWatch` can free while a callback is in flight | Use-after-free/stale-handle `SetEvent` at device switch or shutdown while unplugging; observed as an access violation in `riff_audio.dll`. |

Also verified HIGH but just outside the top 15: `C1-01` (signed-URL refresh blocks the Media3 loader for up to 30 s), `C3-05` (a new `OkHttpClient` per artwork fetch), `DESK-ROOT-4-02` (mini-player seek reloads the queue on every pointer move), `DESK-UI-SCREENS-2-01` (top-result Play sends a browse id as a song), and `DESK-UI-KIT-1-01/02` (segmented-control stale callback; Shift-click union).

### 2.3 What is not a finding

- The `AND-PLAY-01` "account switch deletes the saved queue" trace was disproved with Media3 1.11.1 bytecode: `onEvents` is posted via `MSG_ITERATION_FINISHED`, so it cannot run between `release()` and `clearMediaItems()`.
- `SHARED-SYNC-11` "the new sync test does not compile" is false: the worktree test uses the module's own `Phones`, `PairedPeer`, `LaptopSync.serve(link, timeout)` and `SyncSession.open`, all of which exist; it compiles.
- The Wi-Fi sync "2 CRITICAL" reports were real mechanisms but are HIGH, not CRITICAL, because the feature is debug-only.
- The update helper "CRITICAL" is a real state-machine wedge but MEDIUM because the helper has test-only callers and the bootstrapper is unwritten.
- `C4-03` "C.TIME_UNSET pins lanes at first value" is false: Media3's `DefaultAudioSink.setupAudioProcessors` clamps `C.TIME_UNSET` to 0 before the offset is applied.

## 3. Verified findings — Android phone app

Source root: `C:\Volume D\Riff`, branch `codex/desktop`, commit `a1a73d77`. Wi-Fi sync is compiled only when `BuildConfig.DEBUG` is true (`WifiSync.kt:37`), so the sync findings below are release-readiness blockers for the hidden 0.40.0 feature, not live 0.30.0 regressions.

### 3.1 HIGH

#### AND-PLAY-02 — Sleep timer and widget Pause act on the local player while casting
- **Location:** `MusicPlaybackService.kt:43`, `:537-548`; `SleepTimerController.kt:10-49`; `CastSupport.kt:272-277`, `:280-288`.
- **Trace:** `SleepTimerController` is built with `pause = { mainPlayer?.pause() }`, `readVolume`/`writeVolume` on `mainPlayer`. While casting, `CastSync` holds `mainPlayer` paused and mirrors only *play* to the receiver; a local pause is ignored. A minutes timer expires into a no-op and consumes its deadline; a songs timer never arms because `rearmSleepSong` needs `player.isPlaying` and `finishedOne()` only sees `FINISHED`, while the receiver's follow-seek is classified `SKIPPED`. The home widget reads `mainPlayer` too, so it shows Play while the speaker plays and its pause becomes a remote play.
- **Impact:** a user can leave a Cast speaker playing all night; widget/notification state diverges from the audible player.
- **Fix:** route timer pause/volume and widget transport through `session?.player` (the `CastPlayer`) or add `sleepPause()`/`sleepVolume()` to `CastSync` that forwards to `remote`; keep `mainPlayer` as the pre-Cast fallback.

#### AND-STREAM-01 — Metered flag sticks after a mobile→Wi-Fi handover
- **Location:** `MeteredNetwork.kt:21`.
- **Trace:** `onLost` unconditionally sets `metered = true` without checking whether the lost network was the metered one; nothing re-reads `ConnectivityManager` afterwards. A handover that announces Wi-Fi capabilities before losing mobile leaves the whole Wi-Fi session on metered quality, cache and prefetch policy.
- **Impact:** all subsequent playback on Wi-Fi behaves as mobile data: lower quality, one-minute look-ahead, no whole-song cache — a data/quality regression until the process re-reads the network.
- **Fix:** identify the lost network and ignore it when it was not the current metered default; re-evaluate from `NetworkCapabilities.NET_CAPABILITY_NOT_METERED` on every `onCapabilitiesChanged`.

#### AND-LYRICS-01 — Lyric-card bitmap has no bound on line length
- **Location:** `LyricsShare.kt:106-122`, `:283-285`.
- **Trace:** `renderLyricCard` builds a `StaticLayout` from provider text without a width/height cap and draws it into a bitmap whose height is the layout height; an unguarded `produceState` performs the allocation. A multi-thousand-character line produces a bitmap of hundreds of MB.
- **Impact:** `OutOfMemoryError` and process death when sharing a card for a pathological lyric line.
- **Fix:** cap the selected text (e.g. 2,000 chars), clamp card height, and render in a `try/catch (Throwable)` that returns a failed state instead of crashing.

#### AND-WIFI-01 — Stores that cap or fail are logged as applied, then tombstoned
- **Location:** `WifiSyncStores.kt:74-125`, `:163-167`; `WifiSyncData.kt:77-98`.
- **Trace:** `WifiSyncStores.add` returns an encoded body even when `addToCollections`, `importEntries`, `addAll`, `SpeedDialPins.addAll`, `PhonePlaylistStore.importAll` or a commit silently dropped the record. `write` substitutes the original record for `null`, and `PhoneSyncStore.apply` logs it as live. The next `refresh` sees the record absent from the snapshot and writes a deletion tombstone, which the peer applies. The phone never re-adds it.
- **Impact:** silent cross-device deletion of favorites, playlists, pins, searches, never-play/hidden entries at ordinary caps (200 favorites/playlists, 30 searches, 27 pins, 1,000 blocks) or on any commit/parse failure.
- **Fix:** make `add` return `null` unless the store actually contains the record; log an `applied` flag and never tombstone a never-applied row; report overflow to the peer instead of converting it into a deletion.

#### AND-WIFI-02 — Unheld-account records are logged, then tombstoned when the account appears
- **Location:** `WifiSyncStores.kt:34-42`, `:77`, `:245`; `LocalDataTransfer.kt:337-346`.
- **Trace:** `scopes()` comes from `inventory()`, which filters out owners whose `counts.total == 0`. A record for a freshly signed-in account with no local data is passed through unchanged and logged as live. When the user plays/saves something, the account appears in `scopes()`; the next `refresh` treats the pass-through records as missing and tombstones them.
- **Impact:** the laptop deletes that account's favorites/history/playlists the first time the phone starts using the account.
- **Fix:** include every signed-in account in `scopes()`, and distinguish pass-through rows from applied rows so `refresh` never tombstones an unapplied record.

#### AND-WIFI-03 — Wi-Fi sync uses cleartext HTTP forbidden by the phone's network policy
- **Location:** phone root `WifiSync.kt:203-227` (`HttpUrl` scheme `http`, OkHttp WebSocket); `AndroidManifest.xml:41`; debug `fixture_network_security_config.xml:3-7`.
- **Trace:** `WifiSyncSocket.open` builds `http://host:port/riff-sync` and calls OkHttp. `usesCleartextTraffic="false"` plus the loopback-only debug config makes OkHttp throw `UnknownServiceException` for every real LAN/hotspot/Tailscale address; tests pass only because they use `127.0.0.1`.
- **Impact:** pairing, Test, Sync now and remote control cannot work over a real network. The desktop worktree's newer `app/` copy already replaces this with a raw TCP WebSocket (`5e899f66`), but the shipping phone root still has the OkHttp path.
- **Fix:** merge the raw-socket fix into the phone root, or use `wss://` with a laptop certificate. Add a device test against the host LAN address, not loopback.

#### AND-WIFI-04 — `connect()` is neither cancellable nor single-flight
- **Location:** `WifiSyncLink.kt:156-197`, `:310-366`.
- **Trace:** the host effect calls blocking `link.connect` on `Dispatchers.IO`; `close()` only closes the current `session` and has no handle on an in-flight connect. `store.connected` bumps `storeRev` before `session = s` and before `data.refresh()`, restarting the keyed effect while the first connect is still running. Two authenticated sessions can open; the loser's reader never clears because `if (session === s)` is false.
- **Impact:** after Sync off/backgrounding the phone can keep syncing and accepting remote commands; duplicate sessions consume sockets/threads and write false "connection dropped" errors.
- **Fix:** add a generation/connecting token checked after each blocking step; make `connect` single-flight; assign `session` before `store.connected`; remove `storeRev` from the connect effect keys.

#### AND-WIFI-05 — Persistent connect errors become a hot retry loop
- **Location:** `WifiSyncLink.kt:351-365`, `:188`; `WifiSync.kt:114-115`.
- **Trace:** a failed handshake calls `store.recordError`, which bumps `store.changes`; the host effect is keyed on `storeRev` and restarts, sees `connected == null`, and calls `connect` again before reaching `delay(60_000)`. The 5e899f66 backoff (3–30 s) is bypassed by the same restart.
- **Impact:** a forgotten phone or version mismatch spins WebSocket/handshake attempts continuously, draining battery and flooding the laptop.
- **Fix:** keep retry state in a non-keyed coroutine; key the effect only on the on/off switches and connection identity; apply backoff after `recordError` without restarting the effect.

#### AND-WIFI-07 — Sync writes bypass live collection/history state
- **Location:** `WifiSyncStores.kt:246` (no `onChanged`), `LocalCollections.kt`, `SearchHistory.kt`, `ListeningHistory.kt`.
- **Trace:** the production `phoneSyncStore` never passes `onChanged`; nothing reloads the shell's `LocalCollections` after a sync. `setOnlineFavorite`/`updateHistoryPreference` later write the stale list/flag back, erasing the synced favorite on both devices.
- **Impact:** a synced favorite can disappear on the next ordinary save; the UI shows stale collections until restart.
- **Fix:** pass an `onChanged` that invalidates the live collection/search/history state after apply, and serialize local writes against the sync apply.

#### C1-01 — Signed-URL refresh blocks Media3's loader for up to 30 s under a lock
- **Location:** `StreamUrlDataSource.kt:48-67`; `ProviderStreamResolver.kt:401-402`.
- **Trace:** when the address is inside its 60 s refresh margin, the `ResolvingDataSource` resolver runs `runBlocking(Dispatchers.IO) { withinLookupDeadline(30_000) { resolve() } }` while holding `synchronized(lock)`, on Media3's single loader thread. Nothing observes `DataSource.close()`/`cancelLoading()`. A timeout propagates as `IOException`, so `StreamLoadErrorPolicy` retries up to three more times, each able to burn another 30 s.
- **Impact:** after a pause, play/seek can leave the player silent and "buffering" for tens of seconds to minutes; the next track's preload queues behind the same thread.
- **Fix:** resolve before `PlaybackSources.prepare` or throw `StreamRepresentationChanged` and let the service's recovery own the lookup; if it must stay, single-flight with a `Deferred`, check a volatile cancelled flag, and lower the deadline.

#### C3-05 — Every artwork fetch builds a new `OkHttpClient`
- **Location:** `ArtworkImageLoader.kt:45-60`.
- **Trace:** `OkHttpNetworkFetcherFactory(callFactory = { OkHttpClient.Builder()...build() })` invokes the lambda per `NetworkFetcher` construction, i.e. per distinct artwork URL. Each client has its own dispatcher, connection pool, route database and DNS; sockets/TLS handshakes are never shared.
- **Impact:** tens of TLS handshakes, sockets and thread-pool creations per Home/Search screen; CPU/radio/battery cost and fd/socket pressure on fast scrolls, plus failed artwork loads. It also bypasses the playback client's connection reuse.
- **Fix:** hoist one `OkHttpClient` and return it from `callFactory`; keep the maxresdefault 404 interceptor on the shared client.

### 3.2 Re-verified MEDIUM (Android)

| ID | Finding | Location |
|---|---|---|
| `AND-LIBRARY-01` | Artist shelf stops paging when a page ends within one screenful (no manual load-more) | `ArtistShelfScreen.kt:41,59-77,100-111` |
| `AND-LIBRARY-3-01` | Phone playlists: whole-store re-encode + synchronous commit per copied song on Main (O(n²)) | `PlaylistImport.kt:313-317,397-409` |
| `AND-DSP-01` | Ringtone preview `MediaPlayer` can escape release when dismissed during `prepare()` | `Ringtone.kt:237-251` |
| `AND-AUTOMIX-04` | Plain crossfade has no headroom; shape C hard-clips the summed deck | `BlendLanes.kt:92-95`; `DeckMix.kt:93-96` |
| `AND-WIFI-06` | Merge runs against a log refreshed once a minute; a local save can be overwritten | `WifiSyncData.kt:77-98` |
| `AND-GIANT-3-01` | Never-play override lands on the wrong entry because `chosenEntry` is assigned after `setMediaItems` | `QueueCoordinator.kt:330-338,473-486` |
| `AND-AUTH-01` | A throw in a participant `bind` after commit reports failure and leaves participants unbound | `AccountSession.kt:190-202` |
| `AND-AUTH-02` | Rotated cookies are written before the committed-account check | `ProviderSessionManager.kt:146-160` |
| `AND-AUTH-05` | `accountScopeKey()` performs SQLite/prefs reads on the main thread | `ProviderSessionManager.kt:316-326` |
| `AND-PLAY-03` | Shuffle-off after restoring a shuffled queue is a no-op; album order is lost | `QueueOrder.kt:49-50,62-66,98-107` |
| `AND-LIBRARY-2-03` | Collection playback indexes a filtered track list with authored indices | `CatalogScreens.kt` collection playback |
| `AND-DSP-05` | EQ pre-amp/band smoothing overshoots 0 dBFS by ~2 dB and clips | `AudioSessionEffects.kt`/equalizer glide |
| `C1-02` | A 401 burst starts one `account_menu` probe per failed request | `ProviderSessionManager.kt:62-85,376-388` |
| `C1-03` | `AnalysisAheadJob.onStopJob` returns false, cancelling its periodic schedule | `AnalysisAheadJob` |
| `C1-04` | A cancelled account transition leaves every quiesced participant unbound | `AccountSession.kt` transition |

Android LOW inventory: 171 shard-level low reports, dominated by test-quality findings (source-grep assertions, negative-only waits, missing cleanup) and accessibility/touch-target defects. They are listed in the raw shard reports; none changes the release decision on its own.

## 4. Verified findings — Windows desktop app (Kotlin + SQLDelight)

Source root: `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`. The worktree advanced during the audit; each verdict below names the commit checked (`7d6ffbdd` or `2c028bd9`). The updater/bootstrapper is not wired into production; findings in that area are marked accordingly.

### 4.1 HIGH

#### DESK-SYNC-01 — Desktop changes never reach a live phone
- **Location:** `desktop/.../sync/DesktopWifiSyncController.kt`; `notifyLocalDataChanged()` has no caller.
- **Trace:** a connected session only refreshes on `syncNow`/connect. A desktop edit (playlist, favorite, block, history setting) is written to SQLite but no `changes` push is triggered; the phone learns nothing until the next connect.
- **Impact:** “sync” is one-directional for the whole session; the desktop and phone silently diverge.
- **Fix:** call `notifyLocalDataChanged()` from every desktop store mutation (or a change-log trigger) and debounce a `push()` on the live session.

#### DESK-SYNC-02 — Merge runs against a stale change log and can overwrite a newer desktop edit
- **Location:** `DesktopSyncStore`, `SyncLogRepository.current()`.
- **Trace:** the merge decision uses the last refreshed log cursor/body, not the live SQLite row. A phone edit arriving from an old cursor then overwrites a newer desktop row; local deletions wait for the next refresh.
- **Impact:** data loss on the newer edit; deletions arrive late.
- **Fix:** refresh the log inside the merge transaction (or compare the live row's `changedAt/device`), and publish deletions immediately.

#### DESK-SYNC-03 — Reconnect teardown removes the newly connected session
- **Location:** `DesktopWifiSyncController.kt:574-582`.
- **Trace:** the `finally` block removes `activeSessions[peer.id]` and the connected id without an identity check. A reconnect that installs a replacement before the old `finally` runs has its replacement removed and the phone marked disconnected.
- **Impact:** the UI says disconnected while a live socket exists; subsequent commands are dropped.
- **Fix:** remove only if `activeSessions[id] === session` (the same identity check the phone uses).

#### DESK-SYNC-04 — Timeout-free socket writes/closes run on host-state and command threads under locks
- **Location:** `DesktopWifiSyncController` `onHostState`/command paths; `SyncListener` close paths.
- **Trace:** `@Synchronized onHostState` calls `runBlocking` sends on the single host-state collector; `close()` runs under the controller lock with no write timeout. A stalled peer blocks the app's state thread and every other controller call.
- **Impact:** UI/commands freeze for the socket timeout (or forever with no `soTimeout`).
- **Fix:** move sends to a dedicated writer with bounded queue and write timeout; never block a host-state/command thread under the controller lock.

#### DESK-DATA-01 — Encore rollup rebuild inside the playback write transaction
- **Location:** `Repositories.kt:169-189`; `EncoreRollup.kt:18-54`.
- **Trace:** once history exceeds `maximumOccurrences` (100,000), every new occurrence triggers `retain`, which deletes the oldest row and then runs `rebuildDaily` + `EncoreRollup.rebuild` in the same `store.transaction`. `rebuild` replays every remaining span with a per-occurrence `SELECT` and ~10 statements. The same rebuild runs every ~100 spans once history passes 90 days.
- **Impact:** multi-second to multi-minute playback stalls while the single writer lock blocks every library/Encore read and the position write.
- **Fix:** apply negative deltas for the removed occurrence (`EncoreRollup.remove`) instead of rebuilding; move full rebuilds to an explicit maintenance task outside `record`; join track metadata in the replay query.

#### DESK-DATA-02 — Unbounded playlist bodies overflow the 1 MiB sync frame
- **Location:** `SyncDataBridge.kt:126-145,380-439`; `SyncLogRepository.kt:57-66`; `SyncWire.kt:16`.
- **Trace:** `snapshotSql` inlines up to 5,000 songs into one record body (~1.1 MiB), stores it verbatim, and batches 400 records per `changes` message. `SyncWire.frame` rejects >1 MiB. The desktop's `runCatching { push() }` swallows the failure and still reports `sent = pending.size`.
- **Impact:** desktop→phone sync dies silently for any large playlist; the oversized record stays in the log and fails again forever.
- **Fix:** split playlists into `phone_list` + one record per song (as the backup exporter already does), cap record bodies, and add a byte budget to `changesSince`; surface the push failure instead of reporting success.

#### DESK-HOST-01 — Any init exception leaves the app permanently uninitialised
- **Location:** `HostContext.kt` init action; `initialized = true` only at `:495`.
- **Trace:** all init runs in one `enqueue` action with no retry/reset. A corrupt/foreign `session.sqlite`, `user_version > 4`, unwritable directory or older checkpoint throws before `initialized = true`; every later command is rejected.
- **Impact:** the app opens to a dead shell until the user deletes app data manually; no error path or reset.
- **Fix:** isolate init steps, record a recoverable error, and offer a “reset local database” path; set `initialized` only after a successful step but allow retry.

#### DESK-OS-01 — A bad launch argument aborts startup before any window
- **Location:** `SingleInstance.kt` `acquire`→`encode`→`require(valid(values))`.
- **Trace:** every argument is passed through `require(valid(...))` before the `try`/`application`; a relative path, missing file, folder, unsupported extension or a trailing `--data-dir` throws out of `main`. No window, no crash record.
- **Impact:** double-clicking a non-audio file, or a stale shortcut with a relative path, silently fails to start Riff.
- **Fix:** validate only the arguments the app consumes, ignore/queue invalid open-with paths, and wrap startup in a visible error dialog; do not `require` user input.

#### DESK-ROOT-4-02 — Mini-player seek strip reloads the full queue on every pointer move
- **Location:** `MiniPlayer.kt` `MiniTopSeek`; `HostContext.syncAudioQueue`.
- **Trace:** `MiniTopSeek` seeks on every pointer move, and the pending branch calls `syncAudioQueue`, which reloads the queue and reads every entry from SQLite. The main player's `SlimSeek` commits on release only.
- **Impact:** dragging the mini-player scrubber causes repeated full queue reads and audible stutter.
- **Fix:** update only the pending/seek preview during drag and commit one seek + queue sync on release.

#### DESK-UI-SCREENS-01 — Empty podcast/radio feed re-dispatches its own load forever
- **Location:** `CatalogPage.kt:29`.
- **Trace:** `LaunchedEffect(feed)` plus `load` publishing `Loading`→`Empty` on every empty response; no debounce or attempt counter. The effect restarts on each state change.
- **Impact:** unbounded provider requests/battery while the Podcasts or Radio tab is open with an empty feed.
- **Fix:** key the effect on the feed identity/attempt, not the state object; stop after a failure/empty with a retry control.

#### DESK-UI-SCREENS-2-01 — Search top-result Play sends a browse id as a song
- **Location:** `SearchStage.kt` top-result Play; `ProviderHomeCard.song()`; `PlayTrack`.
- **Trace:** the top-result Play box is unconditional while the card/drop-down guard `videoId`. `ProviderHomeCard.song()` falls back to `browseId`, and `PlayTrack` has no kind check, so it appends and selects an unresolvable entry.
- **Impact:** the top result can start a queue entry that never plays; the UI shows a stuck/empty player.
- **Fix:** disable Play unless `videoId != null` (or resolve the browse id to a song), and type-check in `PlayTrack`.

#### DESK-UI-KIT-1-01 — Segmented control captures the first composition's `onSelect`
- **Location:** `RiffControls`/`Segmented` `pointerInput(count)`.
- **Trace:** the pointer handler is keyed only on `count`, so it keeps the first composition's `onSelect` lambda. Callers (equalizer mode tabs, transition mode tabs) re-dispatch stale `config`/`lengthMs`; mouse-only.
- **Impact:** changing a setting can silently revert the previous one, especially after a mode/config change.
- **Fix:** key `pointerInput` on the callback (or use `rememberUpdatedState(onSelect)`).

#### DESK-UI-KIT-1-02 — Shift-click unions instead of replacing the selection
- **Location:** selection model `picks + range`.
- **Trace:** Shift-click always unions with the previous selection, while `selectRows` returns range-only for plain Shift. Actions then apply to earlier unintended picks, including account playlist writes.
- **Impact:** a bulk like/queue/playlist action can hit songs the user did not intend to select.
- **Fix:** replace the selection with the range on Shift-click, or require Ctrl for union; add a test with a pre-existing selection.

#### DESK-TESTS-5-01 — Current desktop test fails on HEAD
- **Location:** `LiveAuditFixesTest.kt:120-122`; `FullPlayer.kt:625`.
- **Trace:** the test anchors on `"private fun OutputChooser("`, but production changed it to `internal` in `201df351`. `substringAfter` with a missing delimiter returns the whole file; the width assertion then fails. Verified by running the single test: `BUILD FAILED`, `AssertionError at LiveAuditFixesTest.kt:122`.
- **Impact:** the desktop PR lane (`desktop.yml` → `verify.py --lane desktop` → `:desktop:test`) fails on any PR touching `desktop/**`; the last green lane predates the break.
- **Fix:** update the anchor to `internal fun OutputChooser(` or, better, replace the source-text guard with a behavioral width assertion.

### 4.2 Re-verified MEDIUM (desktop)

| ID | Finding | Location/commit |
|---|---|---|
| `DESK-UI-SCREENS-02` | A mood-photo cache failure can escape `produceState`; downgraded from CRITICAL because the normal provider path cannot produce the trigger | `MoodPhotos.kt`/`MoodPhotoPolicy.kt`, 7d6ffbdd |
| `DESK-HOST-02` | A non-primitive `speedDialPins` value aborts init; no current writer can emit it | `HostContext.kt`, 7d6ffbdd |
| `DESK-UPDATE-01` | Activation fence never re-checks the offer expiry | `UpdateActivationFence.kt:80-88` |
| `DESK-UPDATE-02` | Pending fence is never cleared; dormant updater | `UpdateActivationFence.kt:83-97` |
| `DESK-UPDATE-03` | Every check re-stages an installer and leaves prior copies; dormant updater | `DesktopUpdatePipeline.kt:39-41`; `UpdateStaging.kt:79-102` |
| `DESK-MISC-01` | Undo can execute a different stale pending action | `SongActions.kt`/notice state |
| `DESK-ROOT-4-01` | Forward clock jump stores a future evaluation time and disables updates | `UpdateEligibilityPolicy.kt`/freshness |
| `DESK-NATIVE-UPDATE-01` | Interrupted activation replays the unverified candidate; no production bootstrapper | `launch_plan.cpp:139-152` |
| `DESK-UPDATE-HELPER-1-01` | Unprovable rollback leaves the failed candidate selected and wedges activation; helper has test-only callers | `InstallHelper.kt:143-184` |
| `DESK-UPDATE-HELPER-1-03` | MSI rollback by moving the installed version folder breaks product registration; MSI unwritten | `InstallHelper.kt:137-199` |
| `DESK-UPDATE-HELPER-1-04` | Health-launch exceptions escape without killing the candidate/rolling back | `HealthPipeServer.kt:77-121`; `InstallHelper.kt:146-149` |
| `WV-1` | Page-controlled `config` is spliced unescaped into outbound cookie JSON | `riff_webview.cpp:49-79` |
| `C3-01` | WASAPI render thread polls 5/20 ms for the life of the sink, including pause | `riff_audio.cpp:317-345` |
| `C3-02` | Audio worker IPC writer polls every 10 ms for the process lifetime | `AudioWorkerMain.kt:27-38` |
| `C3-03` | Visualizer runs a 34 ms task and emits an IPC frame per tick while paused/silent | `DesktopVisualizer.kt:92-112` |
| `C3-06` | Download artwork validation decodes the full bitmap and drops it | `OfflineDownloadEngine.kt:234-245` |
| `C3-07` | Paused playback keeps the silence watch and save loop waking | `MusicPlaybackService` watch/loop |
| `C4-01` | Desktop blend headroom/trim frozen at analysis time; Boost/Normalize changes before the blend clip | `DesktopDualDeckMixer.kt:243-272`; `BlendHeadroom.kt:41-61` |
| `C4-02` | Desktop bass-swap shelves glide ~70 ms where the phone swaps in 1 ms | `CanonicalFloatEqualizer.kt:21,38-56` |
| `C4-05` | Two-player handover sums two copies up to 80 ms apart (comb filter) | `DesktopDualDeckMixer` handover |
| `C6-04` | Desktop “Copy settings” reports success while the phone ignores three of four settings | sync settings copy |
| `C1-05` | Desktop sign-in state read-modify-written from four threads; superseded attempt can report failure | `MusicSignInBrowser`/`DesktopAuthenticationCoordinator` |
| `C1-06` | Host actor state written from audio and source-request lanes; `sentSources` lost updates | `HostContext` |
| `DESK-ROOT2-04` | Encore reads only `local`+`guest`, so a signed-in account's listening never appears | `DesktopEncore`/`EncoreRepository` |
| `DESK-ROOT2-01` | “Never heard” cache rule evicts listened songs and ignores “Never” | cache reduction |
| `DESK-ROOT2-03` | Daily cache sweep runs only at startup before the download list exists | cache reduction |
| `DESK-ROOT2-06` | One history-write failure stops listening recording for the session | `DesktopScrobbling`/history |
| `DESK-ROOT2-13` | Damaged `locations.json` permanently prevents the download manager from starting | `DesktopDownloads` |
| `DESK-AUTOMIX-02` | Headroom clamps each deck to 0 dBFS before summing; boosted blend still clips | `BlendHeadroom`/`BlendLanes` |
| `DESK-AUTOMIX-06` | `gaplessPlan` can produce a negative `startMs` rejected by the renderer | `DesktopDualDeckMixer` plan |
| `DESK-AUTOMIX-08` | `AnalysedPair.incomingInput` released when `onReady` returns | `DesktopDualDeckMixer` analysis |
| `DESK-UI-SCREENS-04` | Failed account-library load shows an empty library and cannot be retried | `AccountLibraryStage` |
| `DESK-UI-SCREENS-06` | Encore “Top albums” discards the album id and opens an empty page | `EncorePage` |
| `DESK-UI-SCREENS-2-07` | Phone lyrics highlight advances off-screen and never scrolls | `PhoneLyricsStage` |
| `DESK-UI-SCREENS-2-11` | Artist tiles count library songs with an O(artists × songs) main-thread scan | `LibraryStage` |
| `DESK-UI-KIT-2-01` | Fixed gradient backdrops never contrast-checked; pink text 2.25:1 | theme |
| `BUILD-DESKTOP-1-01` | Native build declares only `riff_audio.dll`; packaging accepts a missing DLL | `desktop/build.gradle.kts` |
| `BUILD-DESKTOP-1-02` | Evidence manifest checks the main checkout from the worktree; stale attestation | `scripts/desktop/evidence-manifest.py` |

### 4.3 LOW inventory

232 shard-level low reports, concentrated in test quality (source-grep assertions, negative-only waits, missing cleanup), accessibility focus/touch targets, and dormant updater hardening. Notable ones with real failure modes are listed in the raw shard reports; none changes a release decision alone.

## 5. Verified findings — native C++ (`riff-audio`, `riff-update`, `riff-webview`, `riff-windows`)

Source root: `C:\Volume D\Riff\.claude\worktrees\desktop`, native tree byte-identical between `394538f2`, `7d6ffbdd` and `2c028bd9`. 12 files / 1,710 LOC were read in full across five auditors.

### 5.1 HIGH

#### DESK-NATIVE-AUDIO-1-01 — COM notification objects keep raw pointers that outlive the sink
- **Location:** `native/riff-audio/riff_audio.cpp` — `EndpointNotifications`/`OutputRouteCallbacks`, `~Sink` at `:265`, `done:` unregister at `:347`, `DefaultFollowingOutput.switched()`.
- **Trace:** the notification/callback objects hold raw `Sink*`/`OutputRouteWatch*`. `~Sink` closes `wake` after unregistering, but a callback can already be in flight; `DefaultFollowingOutput.switched()` destroys the sink *because* a notification fired. There is no refcount, quiescence or “callback finished” handshake.
- **Impact:** rare but real heap use-after-free / stale-handle `SetEvent` on the audio path; observed as an access violation in `riff_audio.dll` at device switch or shutdown while unplugging/reconnecting. No Java exception; the process dies.
- **Fix:** put `deviceChanged`/`wake` in a refcounted `shared_ptr` state object owned by both the sink and the callback; null/reset under a mutex in `~Sink`/`~OutputRouteWatch`; close the event only after the callback's refcount drops.

### 5.2 Re-verified MEDIUM / LOW (native, updater and Win32)

| ID | Severity | Finding | Location |
|---|---|---|---|
| `DESK-NATIVE-AUDIO-1-02` | MEDIUM | `sinkReset` zeroes producer-owned ring counters without the producer lock; negative queued count becomes a huge `UINT32` | `riff_audio.cpp:321-350` |
| `DESK-NATIVE-AUDIO-1-03` | MEDIUM | C++ exceptions can escape every JNI entry point except two exports → `std::terminate` | `riff_audio.cpp` JNI exports |
| `DESK-NATIVE-AUDIO-1-04` | MEDIUM | EOF flush uses unvalidated `swr_get_out_samples`; negative becomes huge `size_t`; `swr_convert` errors swallowed | `riff_audio.cpp:144-146` |
| `DESK-NATIVE-AUDIO-1-05` | MEDIUM | `~Decoder` calls JNI (including `AttachCurrentThread`) from a static registry destructor; unchecked null `JNIEnv` | `riff_audio.cpp:52-53` |
| `DESK-NATIVE-AUDIO-1-06` | MEDIUM | `~Sink`/`~OutputRouteWatch` join with `INFINITE` under `handlesMutex`; a stalled audio service hangs close | `riff_audio.cpp:265,612` |
| `DESK-NATIVE-AUDIO-1-07` | LOW | `CreateEventW` results unchecked; a null `wake` busy-spins the render loop | `riff_audio.cpp` |
| `DESK-NATIVE-AUDIO-1-08` | LOW | `decoderOpen`/`decoderOpenReader` miss null checks their siblings have | `riff_audio.cpp` |
| `DESK-NATIVE-AUDIO-1-09` | LOW | `decoderRewind` swaps the handle without the decoder lock | `riff_audio.cpp:209` |
| `DESK-NATIVE-AUDIO-1-10` | LOW | AVIO callbacks cache `JNIEnv` outside the mutex and continue with a pending Java exception | `riff_audio.cpp` |
| `DESK-NATIVE-AUDIO-1-11` | LOW | One malformed device aborts the whole `endpointList` enumeration | `riff_audio.cpp` |
| `DESK-NATIVE-AUDIO-1-12` | LOW | `decoderTags`/`handleCounts` dereference unchecked `FindClass`/`NewObjectArray` | `riff_audio.cpp` |
| `DESK-NATIVE-AUDIO-1-13` | LOW | M4A copy mode accepts extradata-less AAC | `riff_audio.cpp` |
| `DESK-NATIVE-AUDIO-1-14` | LOW | Indexed seek derives `originIn` from two frames without checking contiguity | `riff_audio.cpp` |
| `DESK-NATIVE-UPDATE-01` | MEDIUM | Interrupted activation replays the unverified candidate; `resolve_launch` has no production caller | `launch_plan.cpp:139-152` |
| `DESK-NATIVE-UPDATE-02` | LOW | No sequence/floor binding; an older self-consistent pointer+receipt pair replays | `activation_pointer.h:9-12` |
| `DESK-NATIVE-UPDATE-03` | LOW | Validation and launch are path-based; a component can be swapped before `CreateProcessW` | `launch_plan.cpp:37-56` |
| `DESK-NATIVE-UPDATE-04` | LOW | Launcher and state owner accept different records for the same format | `launch_plan.cpp`/`InstallHelperState.kt` |
| `DESK-NATIVE-UPDATE-05` | LOW | State directory is neither reparse-checked nor required to be the install root | `launch_plan.cpp` |
| `DESK-NATIVE-UPDATE-06` | LOW | Receipt/journal crash window misclassified as `PREVIOUS_PAIR_UNPROVEN` | `InstallHelper.kt` |
| `DESK-NATIVE-UPDATE-07` | LOW | The two native test binaries are not run by any lane | `native/riff-update/*_test.cpp` |
| `DESK-UPDATE-HELPER-1-02` | LOW | Receipt written before the data generation is accepted | `InstallHelper.kt:151-153` |
| `DESK-UPDATE-HELPER-1-05` | LOW | MSI `3010`/`1641` reboot outcomes folded into plain success | `InstallHelper.kt` |
| `DESK-UPDATE-HELPER-1-06` | LOW | `cleanup()` keys only on the receipt and deletes the pointer's version folder | `InstallHelper.kt` |
| `DESK-UPDATE-HELPER-1-07` | LOW | Neither `rollBack` nor `recover` can stop the launched candidate | `InstallHelper.kt` |
| `DESK-UPDATE-HELPER-1-08` | LOW | `recordHealthyStart()` has no identity binding yet gates destructive cleanup | `InstallHelper.kt` |
| `DESK-UPDATE-HELPER-1-09` | LOW | Helper never verifies the staged MSI it installs (`verifyStaged` has no caller) | `InstallHelper.kt` |
| `DESK-UPDATE-HELPER-1-10` | LOW | `destroyForcibly()` without `waitFor()` races quarantine/pointer restore | `InstallHelper.kt` |
| `DESK-UPDATE-HELPER-1-11` | LOW | Quarantine is append-only: every failed activation retains an app+DB copy | `InstallHelper.kt` |
| `DESK-UPDATE-HELPER-1-12` | LOW | Rollback “provability” is directory existence only | `InstallHelper.kt` |
| `DESK-UPDATE-HELPER-1-13` | LOW | Overlapped waits can block unbounded when `CancelIoEx` does not cancel | `HealthPipeServer.kt` |
| `DESK-UPDATE-HELPER-1-14` | LOW | Health deadline uses wall clock | `HealthPipeServer.kt` |
| `DESK-UPDATE-HELPER-1-15` | LOW | `HelperRecordFile.write` does one unlooped `FileChannel.write` | `InstallHelperState.kt` |
| `DESK-UPDATE-HELPER-1-16` | LOW | Pipe DACL `GA` includes `FILE_CREATE_PIPE_INSTANCE` | `HealthPipeServer.kt` |
| `DESK-UPDATE-HELPER-1-17` | LOW | Hard-coded x64 struct offsets without a pointer-size assertion | `HealthPipeServer.kt` |
| `WV-2` | MEDIUM | `configure()` ignores every hardening/registration HRESULT and navigates anyway | `riff_webview.cpp:104-137` |
| `WV-4` | LOW | Terminal `Closed` can be emitted before `begin` returns an id; one spurious sign-in failure | `riff_webview.cpp:182-189` |
| `WV-5` | LOW | Cookie jar copied into unzeroed heap temporaries before the explicit wipe | `riff_webview.cpp:40-75` |
| `RW-1` | LOW | `rw_instance_*` dereference caller-supplied pointers without validation | `riff_windows.cpp:170-229` |
| `RW-2` | LOW | SMTC callbacks run under `CallbackState::mutex`; close can block behind JVM pauses | `riff_windows.cpp:19-43,122-131` |
| `RW-3` | LOW | Timed-out `rw_mdns_unregister` drops the handle while deregistration may still be live | `riff_windows.cpp:307-338` |
| `RW-4` | LOW | mDNS register/unregister block up to 5 s while the sync controller lock is held | `riff_windows.cpp:290-335` |
| `RW-5` | LOW | Stack `DNS_SERVICE_CANCEL` outlives its documented lifetime | `riff_windows.cpp:289-295` |

The native WebView `config` injection (`WV-1`) is MEDIUM and is recorded with the desktop table above. No CRITICAL native finding survived: the helper state-machine wedge is real but the helper has test-only callers, and the WebView/Win32 findings are either LOW or bounded by the single-threaded caller.

## 6. Verified findings — shared `:riff-sync`, phone↔desktop parity, build and CI

### 6.1 HIGH

#### SHARED-SYNC-01 — A null-store session still acks `changes`
- **Location:** `riff-sync/.../SyncSession.kt:69-73`, `:92-100`; desktop `runPeerSession` with per-phone sync off.
- **Trace:** when the desktop runs a session with `store = null` (per-phone sync disabled), `SyncSession` still accepts a `changes` batch and sends `ack` with `upto`. The phone's persisted cursor advances past records that were never applied; when the store is later enabled they are never resent.
- **Impact:** permanent loss of that batch; the peer reports successful sync.
- **Fix:** do not ack a batch when `store == null`; send a `sync_unavailable`/no-op response and leave the cursor unchanged.

#### SHARED-SYNC-03 — No byte budget for a `changes` batch
- **Location:** `SyncSession.push()`; `SyncWire.frame` 1 MiB cap.
- **Trace:** `push()` asks for `batchSize = 400` records and encodes them; there is no byte accounting before `frame`. One large playlist body (or 400 medium playlists) exceeds `SYNC_MAX_FRAME`, `encode` throws, the ack/cursor never advances, and the same batch is retried on every reconnect.
- **Impact:** one large playlist permanently wedges sync in that direction.
- **Fix:** accumulate records by encoded bytes, not count; split a playlist into per-song records; add a defensive per-body cap in the store.

#### SHARED-SYNC-05 — Merge is a read-check-write across sessions sharing one store
- **Location:** `riff-sync/.../SyncSession.kt` merge path; `SyncStore.current/apply`.
- **Trace:** `current`→`mergeRecord`→`apply` is not atomic. Two sessions (phone + laptop, or two paired peers) can merge the same key concurrently; an older record can land last and both senders are acked.
- **Impact:** narrow but real lost update; both sides believe the older value is synced.
- **Fix:** make merge-and-apply one store transaction per record, or serialize merges per key inside `SyncStore`.

#### SHARED-SYNC-08 — Unbounded receive queue on the pre-auth LAN path
- **Location:** `QueuedFrameLink`; phone root `WifiSyncSocket` OkHttp listener; desktop `SyncListener`.
- **Trace:** frames are queued without a bound before authentication; the phone root forwards every frame size to the queue. A LAN peer can send unlimited frames before the handshake completes.
- **Impact:** memory exhaustion/DoS of the phone or laptop by an unpaired LAN host; the worktree's newer phone reader caps this, the shipping phone root does not.
- **Fix:** cap queued bytes/frames before auth, drop the link above the cap, and apply the cap in both copies.

#### C6-01 — Phone and desktop file the same account under different sync keys
- **Location:** phone `musicScopeFor` (`s2_` + SHA-256 of `riff-account-scope:v2:` + syncId); desktop `account_` + SHA-256 of `riff-music-account-scope:v2:` + syncId.
- **Trace:** the two key derivations use different prefixes and different domain separators. Records for the same signed-in account therefore never match; the desktop keeps a hidden duplicate scope and the phone's account data never applies.
- **Impact:** the account half of Wi-Fi sync is silently non-functional in both directions; the laptop accumulates orphaned scopes.
- **Fix:** publish one canonical derivation in `:riff-sync` (or a shared constants file) and migrate existing rows/scopes; add a cross-device test that asserts the same key for the same account.

#### C6-02 — Received songs are forced into the desktop `guest` scope
- **Location:** `toDesktopSong()` at handoff/PlayOn/AddToQueue; `Scopes.GUEST` default.
- **Trace:** all three call sites default to `guest`; nothing re-scopes on receipt, and `HandoffState.account` is dead on both receivers. Signed-in listening is recorded as signed-out listening on the laptop and then synced back.
- **Impact:** history/Encore attribution is wrong on both devices; account analytics and recommendations drift.
- **Fix:** carry and apply the account scope on every song transfer; reject/queue records whose scope cannot be resolved.

#### C6-03 — “Keep everything” history retention has no wire representation
- **Location:** sync settings copy; phone `days:0`; desktop retention default 90 days.
- **Trace:** the phone serialises “keep forever” as `days:0`; the desktop filters it to null, substitutes its 90-day default, echoes 0 in the log, and re-pushes 90 on the next refresh. The phone then prunes older history. `applyPlay` also drops >90-day plays while acking.
- **Impact:** the phone's “keep everything” choice silently becomes a 90-day prune on both devices; older history/Encore totals are lost and the first sync is lossy.
- **Fix:** define 0 as an explicit “no limit” on the wire and in both stores; never substitute a default for a received explicit value; test 0/90/365.

#### C5-01 — Sync sequence numbers are reused after `pruneDeleted`
- **Location:** phone `WifiSyncData.kt:32,67` + `WifiSyncStores.kt:230`; desktop `SyncLogRepository.kt:38-39,115` + `DesktopWifiSyncController.kt:482-483`.
- **Trace:** `nextSeq = MAX(seq)+1`; `pruneDeleted` removes the newest tombstones at/below the peers' minimum cursor. The next local change reuses a sequence at/below the cursor, so `changesSince(cursor)` never returns it. The `MemorySyncStore` test passes because it keeps a separate counter.
- **Impact:** permanent, unbounded loss of library changes on every peer; both sides report “up to date”.
- **Fix:** persist an issuing counter independent of row lifetime (one-row `sync_counter` table or `max(persisted, MAX(seq))+1`); never prune a tombstone at `MAX(seq)`.

#### C5-02 — Phone backup truncates the existing file before copying
- **Location:** `LocalDataTransfer.kt:397-405`; `LocalBackup.kt:63-68,249-257,269-272`.
- **Trace:** the export assembles a private file, then opens the existing document with `openOutputStream(uri, "wt")` (truncates immediately) and copies into it. A kill/power loss mid-copy leaves zero/partial bytes and no previous generation; restore rejects the missing `end` marker as unreadable.
- **Impact:** the only backup survives an uninstall/factory reset is destroyed by a crash during the next backup.
- **Fix:** publish atomically — temp/`IS_PENDING`, write, `fd.sync()`, verify by re-reading, then replace/rename; keep the previous generation until the new one is verified.

#### COORD-VERSION-01 — The phone build still declares 0.30.0 / version code 36
- **Location:** `app/build.gradle.kts:22-23`.
- **Trace:** no Gradle property, environment variable or CI override exists. `scripts/build-release-candidate.ps1:33-36,140-141` derives the artifact name from `versionName`, and `UpdateInstaller.kt:81` rejects the resulting code-36 APK as `WrongVersion` when it is offered as 0.40.0.
- **Impact:** a 0.40.0 release cut from this tree is labelled `riff-0.30.0.apk`, reuses version code 36, and cannot install as an in-app update.
- **Fix:** bump to `versionName "0.40.0"` / `versionCode 37` before the release lane and make the release script fail if the two do not match the tag.

### 6.2 Re-verified MEDIUM (shared/build)

| ID | Finding | Location |
|---|---|---|
| `SHARED-SYNC-02` | `ack.upto` trusted unvalidated; a peer can stop its own inbound sync | `SyncSession.kt` ack handling |
| `SHARED-SYNC-04` | Equal `(changedAt, device)` with different bodies never converges | `SyncRecords.mergeRecord` |
| `BUILD-ANDROID-1-05` | `script-tests` gate passes when no tests are collected (Python 3.10 exit 0) | `scripts/quality/verify.py` |
| `BUILD-ANDROID-1-07` | Signing-key backup puts the passphrase on the archive tool's command line | `scripts/backup-signing-key.ps1:93-94,146-147` |
| `BUILD-DESKTOP-1-05` | Last.fm secret is a Gradle task input property and enters build state/debug logs | `desktop/build.gradle.kts:84-87` |
| `BUILD-DESKTOP-1-08` | FFmpeg pinned via rolling `latest` asset; hash fails closed but acquisition is non-reproducible | `native/riff-audio/README.md:11` |
| `C5-03` | One failed `ScopeEpochs.warm()` disables clear/delete epoch guards for the process | `AppContainer.kt:214-224`; `LibraryState.kt:104-182` |
| `C5-05` | Pre-owner queue quarantine is write-then-rename without fsync; prefs copy deleted immediately | `LegacyStateMigration.kt:301-310` |
| `C6-04` | “Copy settings” reports success while the phone applies only Background (of four) | sync settings copy |
| `C4-06` | WASAPI drain writes a whole buffer of zeros; a 250 ms starvation becomes a 150–250 ms gap | `riff_audio.cpp` drain path |

### 6.3 LOW inventory

Build/CI lows: `BUILD-ANDROID-1-02` (`:riff-sync` outside PR tests/static checks/APK digest), `BUILD-ANDROID-1-03` (baseline-profile check never run), `BUILD-ANDROID-1-04` (digest omits Gradle properties), `BUILD-ANDROID-1-06` (identity hardcodes SDK levels), `BUILD-DESKTOP-1-03` (installer misses 2 of 10 formats), `BUILD-DESKTOP-1-04` (duplicated upgrade UUID/settings), `BUILD-DESKTOP-1-06` (layout audit under-reports), `BUILD-DESKTOP-1-07` (signer/drift suites not run), `BUILD-DESKTOP-1-09` (`-D` classpath vs Windows limit). Shared-sync lows: 02/04 severity, frame-size off-by-24, static keys/no forward secrecy, device-id/name bounds, `remote_output` compatibility. Full traces are in the raw shard reports.

## 7. Systemic architectural risks and cross-cutting patterns

These are the patterns that produced multiple verified findings, not restatements of individual bugs.

1. **Sync is a family of independently drifting implementations, not one contract.** The account key derivation differs (`C6-01`), received songs lose their account (`C6-02`), retention has no wire value (`C6-03`), the sequence counter is coupled to row lifetime (`C5-01`), and batch size is counted in records rather than bytes (`SHARED-SYNC-03`). Each defect is local, but together they mean the two devices can report “synced” while never exchanging or applying the same data. The `:riff-sync` module is the right seam; the store/merge policy around it is where the contract leaks.
2. **Reachability gating hides severity.** Wi-Fi sync is debug-only (`wifiSyncShown = BuildConfig.DEBUG`) and the update helper/bootstrapper have test-only callers. The code review must therefore report two severities: the defect in the code and the risk at the current activation state. The report keeps both (HIGH for the mechanism, with the gate stated).
3. **Startup and recovery are not fail-safe.** Desktop host init is one un-retried `enqueue` (`DESK-HOST-01`), launch arguments are `require`d before any window (`DESK-OS-01`), and the updater’s fence/receipt/journal ordering can wedge or replay (`DESK-UPDATE-HELPER-1-01/02`, `DESK-UPDATE-02/03`). A single corrupt file or bad argument has no visible recovery path.
4. **Resource lifetime is managed by convention, not ownership.** Native COM callbacks hold raw sink pointers (`DESK-NATIVE-AUDIO-1-01`), `~Decoder` calls JNI from a static destructor, artwork builds a new `OkHttpClient` per image (`C3-05`), and receive queues/staging folders are unbounded (`SHARED-SYNC-08`, `DESK-UPDATE-03`). The common fix is explicit ownership: refcounted state, one shared client, bounded queues, and atomic publish.
5. **Tests often assert source text or absence, not behavior.** 14 test shards found hundreds of source-grep, negative-only and tautological assertions; one current desktop test actually fails (`DESK-TESTS-5-01`). The lane can be green while the named invariant is untested (e.g. loudness mapping, cache reduction state, installer cancellation). This is a systemic quality risk, not a style issue.
6. **Phone/desktop algorithm parity is assumed, not tested.** Desktop blend headroom is frozen at analysis time and its bass swap glides ~70 ms where the phone jumps in 1 ms (`C4-01/02`); Encore completion is always 100 % on desktop (`DESK-DATA-04`); the phone and desktop account-scope prefixes differ (`C6-01`). A shared conformance test for crossfade/headroom/retention/scope keys would catch these earlier than a field report.
7. **Blocking work still sits on UI, loader and host-state threads.** `accountScopeKey()` reads SQLite in composition (`AND-AUTH-05`), phone playlist writes re-encode and `commit()` on Main (`AND-LIBRARY-3-01`), signed-URL refresh blocks the Media3 loader for up to 30 s (`C1-01`), and desktop sends run under the controller lock (`DESK-SYNC-04`). The codebase has the right IO dispatchers; the remaining risk is call sites that bypass them.
8. **Release verification lags the code.** The phone version is still 0.30.0/36 (`COORD-VERSION-01`), `:riff-sync` is outside the PR tests/static checks/APK digest (`BUILD-ANDROID-1-02`), the baseline-profile check is never run, and the desktop evidence manifest checks the wrong checkout. The release lane can be “green” without covering the code being shipped.

### 7.1 Maintainability findings (C7, completed by the coordinator after the quota interruption)

These are not new bug reports; they are the structural reasons the verified bugs cluster where they do.

| ID | Severity | Pattern | Evidence / failure mode |
|---|---|---|---|
| `C7-01` | MEDIUM | Dead production paths mask regressions | `DesktopAudioCache` is dead production code with a path-trusting manifest loader (`DESK-ROOT-1-08`); `PlayerSlimStrip`/`SlimSeek` are unreferenced (`DESK-UI-PLAYER-13`); `PublicFeedStage`/`PhoneLyricsStage` have no production call sites (`DESK-UI-SCREENS-2-18`); `AccountLibraryStage` has no route (`DESK-UI-SCREENS-1-13`). Source-grep tests can target these symbols and pass while the live path is broken. |
| `C7-02` | MEDIUM | God classes mix ownership | `HostContext` 1,497 lines, `DesktopDualDeckMixer` 1,155, `FullPlayer` 879, `MusicPlaybackService` 682, `PlaybackGateway` 681. The same class owns queue state, audio lane, UI state and persistence; the lock-order/stale-state findings (`DESK-HOST-01`, `DESK-SYNC-04`, `C1-06`) live at those seams. |
| `C7-03` | MEDIUM | Duplicated algorithms drift silently | Phone vs desktop crossfade/headroom (`C4-01/02`), Encore completion (`DESK-DATA-04`), account-scope keys (`C6-01`), and retention (`C6-03`). A fix on one side does not propagate; there is no conformance test pinning the pair. |
| `C7-04` | MEDIUM | Swallowed exceptions become “success” | `runCatching { push() }` in sync (`DESK-DATA-02`), `runCatching` around `WifiSyncStores.add`/commit (`AND-WIFI-01`), and `catch (_: Exception)` in download/lyrics work. The caller cannot distinguish “applied” from “dropped”. |
| `C7-05` | MEDIUM | Source-text tests stand in for behavior | 14 test shards found hundreds of `contains(...)`/negative-only guards; one desktop test currently fails (`DESK-TESTS-5-01`). The lane can be green while the invariant is untested, e.g. loudness mapping (`AND-TESTS-4-01`) and cache-reduction state (`DESK-TESTS2-01`). |
| `C7-06` | LOW | Removed settings still gate behavior | The `Frosted` setting was removed but still gates blur (`DESK-UI-KIT-1-03`); `wifiSyncShown`/`touchRemoteEnabled` make whole subsystems invisible; the updater is dormant. Code and product state disagree, so severity is hard to judge from the UI. |

## 8. Prioritized remediation roadmap

### P0 — before any 0.40.0 release candidate

| Order | Finding(s) | Action | Effort | Risk if skipped |
|---|---|---|---|---|
| 1 | `COORD-VERSION-01` | Bump to 0.40.0/37 and make the release script fail if the tag and Gradle version disagree. | S | Release is mislabelled and cannot install as an update. |
| 2 | `DESK-TESTS-5-01` | Fix the `OutputChooser` anchor or replace it with a behavioral width test; run the desktop lane. | S | Desktop PR lane stays red. |
| 3 | `C6-01`, `C6-02`, `C6-03` | One canonical account-scope derivation in `:riff-sync`; carry/apply account on every song; define 0 as unlimited retention on the wire and in both stores. | M | Account data never syncs; history is misattributed and pruned. |
| 4 | `C5-01`, `SHARED-SYNC-01/03/05` | Persisted issuing counter; no ack without a store; byte-budgeted batches; atomic merge per key. | M | Permanent loss of edits; sync wedge; lost updates. |
| 5 | `AND-WIFI-01/02/07`, `DESK-SYNC-02` | Never log an unapplied record as live; include every signed-in account; invalidate live stores after apply; merge against the live row. | M | Cross-device deletion of favorites/playlists/pins; stale overwrite. |
| 6 | `C5-02` | Atomic backup publish (temp/`IS_PENDING` + fsync + verify + replace). | S | A crash destroys the only backup. |
| 7 | `DESK-HOST-01`, `DESK-OS-01` | Recoverable host init; no `require` on user launch arguments; visible error/reset path. | S | App opens dead or silently fails to start. |
| 8 | `AND-LYRICS-01` | Cap card text/height; catch `Throwable`; fail the share gracefully. | S | OOM/process death on Share. |
| 9 | `AND-WIFI-03` | Merge the raw-socket fix into the phone root or use `wss://`; add a real-LAN device test. | M | Hidden feature cannot work outside loopback. |

### P1 — next release / before enabling the feature

| Finding(s) | Action | Effort |
|---|---|---|
| `AND-PLAY-02` | Route sleep timer/widget transport through `session.player`/`CastSync`; arm songs timers from receiver events. | M |
| `AND-STREAM-01` | Re-evaluate metered state from the current default network; ignore loss of a non-default network. | S |
| `C1-01` | Remove the blocking resolve from the `ResolvingDataSource`; single-flight + cancellation + shorter deadline. | M |
| `DESK-DATA-01` | Delta-update Encore on retention; move full rebuild out of the write transaction. | M |
| `DESK-DATA-02` | Split playlist records; byte budget; surface push failure. | M |
| `DESK-NATIVE-AUDIO-1-01` | Refcounted callback state; quiesce before closing events. | M |
| `DESK-ROOT-4-02` | Commit mini-player seek on release; preview only during drag. | S |
| `DESK-UI-SCREENS-01`, `DESK-UI-SCREENS-2-01` | Stop the empty-feed reload loop; require a `videoId` for Play. | S |
| `DESK-UI-KIT-1-01/02` | Key pointer input on the callback; replace Shift-click selection. | S |
| `C3-05` | One shared artwork `OkHttpClient`. | S |
| Test harness gaps | Replace source-grep/negative-only assertions with behavioral tests for the above. | M |

### P2 — hardening and cleanup

- Wire the updater/helper only after fixing `DESK-UPDATE-HELPER-1-01/03/04`, `DESK-UPDATE-02/03`, `DESK-NATIVE-UPDATE-01`, and `DESK-UPDATE-01`; add crash-recovery tests.
- Bound caches, receive queues, staging folders and polling loops (`C3-01/02/03/04`, `SHARED-SYNC-08`, `DESK-UPDATE-03`).
- Add a phone↔desktop conformance suite for scope keys, retention, crossfade/headroom, bass swap and Encore rollups (`C4`, `C6`).
- Fix the medium accessibility/touch-target and settings-state findings from the UI/test shards.
- Add `:riff-sync` to the PR tests/static checks/digest and make the script-test gate fail on zero collected tests.

### What can wait

The low-severity test-quality, copy/localisation, diagnostics and dormant updater hardening items (424 low reports) do not block 0.40.0. They should be scheduled as cleanup after the P0/P1 sync and startup work, because many of them exist precisely because the higher-level invariants are untested.

## Appendix A — shard manifest

Executed shards only; each manifest is a file list under the review temp directory. The first 44 are production, the next 14 test, then 2 build and 1 shared. Seven cross-cutting specialists (C1–C7) were separate reports, not file manifests.

| Group | Shards | Files |
|---|---:|---:|
| Android production (`android-giant-1/2/3`, `playback-1`, `automix-1`, `dsp-1`, `stream-1`, `auth-1`, `lyrics-1`, `wifi-1`, `library-1..4`, `ui-player-1..5`) | 19 | 331 |
| Desktop production (`host-1/2`, `ui-screens-1/2`, `ui-kit-1/2`, `ui-player-1`, `catalog-1`, `automix-1`, `audio-1`, `sync-1`, `update-1`, `os-1`, `misc-1`, `root-1..5`, `data-1`, `update-helper-1`) | 21 | 407 Kotlin |
| Native production (`native-audio-1`, `native-update-1`, `native-win-1`) | 3 | 12 |
| Shared production (`shared-sync-1`) | 1 | 11 |
| Android tests (`android-tests-1..7`) | 7 | 110 |
| Desktop tests (`desktop-tests-1..7`) | 7 | 141 |
| Build/CI (`build-android-1`, `build-desktop-1`) | 2 | 40 |
| **Executed total** | **60** | **1,052** |

The desktop `misc-1` shard is the combined `app`, `ui-root`, `lyrics` and `packaging` manifest, so those four planned shards are represented once, not four times.

## Appendix B — false positives, downgrades and coverage exceptions

### B.1 Claims disproved or dropped

| ID | Original severity | Verdict | Evidence |
|---|---|---|---|
| `AND-PLAY-01` | HIGH | FALSE POSITIVE — DROPPED | Media3 1.11.1 `ListenerSet.flushEvents` posts `onEvents` via `MSG_ITERATION_FINISHED`; the only `persistence.save` is in `onEvents`, so it cannot run between `release()` and `clearMediaItems()` inside the non-suspending main-thread block. |
| `SHARED-SYNC-11` | HIGH | FALSE POSITIVE — DROPPED | The worktree test uses the module's own `Phones`, `PhoneSync.connect(..., PairedPeer)`, the `LaptopSync` constructor lambda and `SyncSession.open`; `PeerKey`/`MemoryPhones` do not exist in the module. It compiles. |
| `C4-03` | MEDIUM | FALSE POSITIVE — DROPPED | Media3 1.11.1 `DefaultAudioSink.setupAudioProcessors` clamps `C.TIME_UNSET` to 0 before `setPositionOffsetUs`; the two cited tests construct the value by hand. |
| `BUILD-ANDROID-1-01` | HIGH | MERGED | Duplicate of `AND-WIFI-03`; counted once. |
| `DESK-UI-SCREENS-2-02` | HIGH | MERGED | Duplicate of `DESK-UI-SCREENS-01` (same `CatalogPage` loop). |
| `AND-GIANT-2-01` | HIGH | MERGED | Duplicate root cause of `AND-PLAY-02`; widget facet folded in. |

### B.2 Severity changes after verification

| ID | Reported | Final | Reason |
|---|---|---|---|
| `AND-WIFI-01`, `AND-WIFI-02` | CRITICAL | HIGH | Real data-loss mechanisms, but `wifiSyncShown = BuildConfig.DEBUG`. |
| `DESK-UPDATE-HELPER-1-01` | CRITICAL | MEDIUM | State-machine wedge is real; helper has test-only callers and the bootstrapper is unwritten. |
| `DESK-UI-SCREENS-02` | CRITICAL | MEDIUM | Guarded `require` is real, but the normal provider path cannot produce a blank/oversized title; no process exit. |
| `AND-LIBRARY-01` | HIGH | MEDIUM | Paging stall needs a page adding ≤6 cards past the grid; secondary list, no core breakage. |
| `AND-LIBRARY-3-01` | HIGH | MEDIUM | O(n²) main-thread encode/commit confirmed; network-bound copies and the 5,000 cap bound the impact. |
| `AND-DSP-01` | HIGH | MEDIUM | Ringtone leak confirmed but a short window; scope is dialog-level and playback ends with the song. |
| `AND-GIANT-3-01` | HIGH | MEDIUM | Wrong-entry override needs the user to pick their own blocked song; no loss/crash. |
| `AND-WIFI-06` | HIGH | MEDIUM | Stale log window ≤60 s; playlist replace/history-setting overwrite, not all additive kinds. |
| `DESK-NATIVE-UPDATE-01` | HIGH | MEDIUM | Replay is real; `resolve_launch` has no production caller. |
| `DESK-UPDATE-02`, `DESK-UPDATE-03` | HIGH | MEDIUM | Fence/staging leaks real; updater has no production `checkAndStage` caller. |
| `DESK-HOST-02` | HIGH | MEDIUM | Throw is real; no current writer emits the non-primitive value. |
| `DESK-MISC-01` | HIGH | MEDIUM | Wrong stale Undo action is deterministic but recoverable. |
| `DESK-ROOT-4-01` | HIGH | MEDIUM | Future clock disables updates; updater unwired. |
| `AND-TESTS-1-01`, `2-01`, `5-01`, `6-01`, `DESK-TESTS2-01` | HIGH | MEDIUM/LOW | Test-quality gaps; most named regressions have another test or a non-shipping lane. |
| `C2-01`, `C2-02` | HIGH/MEDIUM | LOW | The in-build attacker already owns the keystore/plaintext password; no boundary crossed. |

### B.3 Coverage exceptions and limits

- **Production source is 100 % assigned**: 331 Android + 407 desktop Kotlin + 12 native + 2 packaging + 11 shared = 763 files. No production source file was omitted.
- **Tests:** 251 of 899 test files were read individually (files ≥120 LOC for Android, ≥100 LOC for desktop, plus all device/acceptance suites). Smaller tests are mostly wrappers; the test shards audited the suites that cover the production risks above.
- **Resources/assets:** translated `values-*`, drawables/mipmaps, fonts, screenshots and binary media were excluded as non-code; the two Android manifests, Plus rules, packaging and SQLDelight schema/migrations were included.
- **Generated/vendored:** `build/` outputs, `gradle/verification-metadata.xml`, Gradle wrapper JAR, `soundtouch-2.4.1.tar.gz`, APKs/DLLs and compiled classes were excluded.
- **Quota interruption:** the last three subagent attempts (C7 maintainability, C1 concurrency verifier, C3 resource verifier) hit the OpenCode Go 5-hour limit. They were not replaced with a different model or lower reasoning. The coordinator completed the C1-01 and C3-05 checks directly, and completed the C7 maintainability table as a synthesis of verified shard evidence; this is the only place where a specialist sweep was coordinator-completed rather than subagent-completed.

**Raw evidence location:** the per-shard reports, the 18 verifier verdicts and the extracted 815-finding index remain at `C:\Users\KIIT0001\AppData\Local\Temp\opencode\riff-review\` (`raw/`, `raw/verdicts/`, `findings-index.csv`, `shards/`). They were deliberately kept outside the repository so the review left no source changes.
