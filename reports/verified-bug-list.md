# Riff — bug list (verified and candidate)

Companion to [`exhaustive-codebase-review.md`](exhaustive-codebase-review.md). This file contains **only defects that can be fixed as bugs**; test-quality findings, maintainability/architecture items, accessibility/UX nits, and pure hardening are excluded and listed at the bottom.

**Counts:** **66 verified bugs** (36 HIGH + 30 MEDIUM) + **34 candidate bugs** that must be verified before editing. No CRITICAL survived verification.

**How to read the status column**
- **VERIFIED** — an independent verifier opened the cited code and either reproduced the trace or confirmed it from exact code/bytecode; severity is final.
- **VERIFIED / DORMANT** — the mechanism is confirmed, but the feature is not wired or is debug-gated; fix it before enabling the feature, not as a live production emergency.
- **CANDIDATE** — a strong shard finding that was **not** independently re-verified. Verify before changing code.
- **FIXED** / **ALREADY FIXED** / **INVALID** / **DEFERRED** / **NEEDS-REPRO** — the verdict of the 24 November verification pass, with the commit or the blocker in the cell. The full evidence is in the [verification and fix log](#verification-and-fix-log-24-november-2026) at the end.

Source roots:
- Phone: `C:\Volume D\Riff` (branch `codex/desktop`, commit `a1a73d77`).
- Desktop/native/shared: `C:\Volume D\Riff\.claude\worktrees\desktop` (branch `desktop/foundation`; the worktree advanced during the audit, so **pin the commit before editing**). Re-verified at `986ec737`.

---

## Tier 1 — verified bugs (fix these)

### HIGH (36)

| ID | Area | Bug | Evidence location | Status |
|---|---|---|---|---|
| `COORD-VERSION-01` | Release | Phone build still says `0.30.0` / code `36`; release artifacts and in-app update reject it as `WrongVersion` | `app/build.gradle.kts:22-23`; `scripts/build-release-candidate.ps1:33-36,140-141` | FIXED `ccfefff2` |
| `DESK-TESTS-5-01` | Desktop CI | `LiveAuditFixesTest.menuLabelsEndInAnEllipsisAndTheOutputMenuIsWider` fails on HEAD; test still anchors `private fun OutputChooser(` | `LiveAuditFixesTest.kt:120-122`; `FullPlayer.kt:625` | ALREADY FIXED `49dae553` |
| `C6-01` | Sync/parity | Phone and desktop file the same account under different keys (`s2_…` vs `account_…`), so account data never applies | phone `musicScopeFor`; desktop account-scope derivation | DEFERRED (canonical key and migration decision) |
| `C6-02` | Sync/parity | Received songs are forced into the desktop `guest` scope; signed-in listening is recorded as signed-out | `toDesktopSong()` at handoff/PlayOn/AddToQueue; `Scopes.GUEST` | DEFERRED (account field on the PlayOn/AddToQueue message) |
| `C6-03` | Sync/parity | “Keep everything” retention (`days:0`) has no wire value; the laptop substitutes 90 days and both devices prune older history | sync settings copy; phone `days:0`; desktop retention default | FIXED (desktop) |
| `C5-01` | Sync | Change-log sequence numbers are reused after `pruneDeleted`; new edits never reach peers | phone `WifiSyncData.kt:32,67` + `WifiSyncStores.kt:230`; desktop `SyncLogRepository.kt:38-39,115` | FIXED |
| `C5-02` | Backup | Phone backup opens the existing document with `"wt"` (truncates) before copying; a crash destroys the only backup | `LocalDataTransfer.kt:397-405`; `LocalBackup.kt:249-272` | DEFERRED (needs a folder-level atomic replace) |
| `SHARED-SYNC-01` | Sync | A null-store session still acks `changes`, advancing the sender's cursor past unapplied records | `riff-sync/…/SyncSession.kt:69-73,92-100`; desktop `runPeerSession` | FIXED `fd145f43` |
| `SHARED-SYNC-03` | Sync | No byte budget for a `changes` batch; an over-1 MiB batch permanently wedges sync | `SyncSession.push()`; `SyncWire.frame` | FIXED `fd145f43` |
| `SHARED-SYNC-05` | Sync | Merge is a non-atomic read-check-write across sessions sharing a store; older record can land last | `SyncSession` merge; `SyncStore.current/apply` | FIXED `fd145f43` |
| `SHARED-SYNC-08` | Sync/security | Unbounded receive queue on the pre-auth LAN path | `QueuedFrameLink`; phone root `WifiSyncSocket`; desktop `SyncListener` | FIXED `d370853a` |
| `AND-WIFI-01` | Sync | Capped/failed store writes are logged as applied, then tombstoned; peer deletes the record | `WifiSyncStores.kt:74-125,163-167`; `WifiSyncData.kt:77-98` | FIXED |
| `AND-WIFI-02` | Sync | Unheld-account records are logged as applied, then tombstoned when the account appears | `WifiSyncStores.kt:34-42,77,245`; `LocalDataTransfer.kt:337-346` | FIXED |
| `AND-WIFI-07` | Sync | Sync writes bypass live collection/history state; the next ordinary save erases synced entries | `WifiSyncStores.kt:246`; `LocalCollections`/`SearchHistory` | FIXED |
| `AND-WIFI-03` | Sync | Cleartext `http://` WebSocket is blocked by the app network policy; real LAN sync cannot connect | phone root `WifiSync.kt:203-227`; `AndroidManifest.xml:41` | DEFERRED (merge the raw-socket fix from the desktop worktree) |
| `AND-WIFI-04` | Sync | `connect()` is neither cancellable nor single-flight; off/background can leave an orphan session | `WifiSyncLink.kt:156-197,310-366` | FIXED |
| `AND-WIFI-05` | Sync | Stored connect errors bump `storeRev`, restart the effect and bypass the 60 s retry delay → hot loop | `WifiSyncLink.kt:351-365,188`; `WifiSync.kt:114-115` | FIXED |
| `AND-PLAY-02` | Playback/Cast | Sleep timer and widget Pause act on the paused local player, never the Cast receiver | `MusicPlaybackService.kt:43,537-548`; `SleepTimerController.kt:10-49`; `CastSupport.kt:272-288` | DEFERRED (needs a phone with a Cast target) |
| `AND-STREAM-01` | Playback | `MeteredNetwork.onLost` marks the new default network metered after mobile→Wi-Fi; whole session uses metered policy | `MeteredNetwork.kt:21` | FIXED |
| `AND-LYRICS-01` | Lyrics | Lyric-card bitmap height is uncapped; a long line allocates hundreds of MB and kills the process | `LyricsShare.kt:106-122,283-285` | FIXED |
| `C1-01` | Playback | Signed-URL refresh runs `runBlocking` for up to 30 s under a lock on Media3's loader thread; cannot be cancelled | `StreamUrlDataSource.kt:48-67`; `ProviderStreamResolver.kt:401-402` | DEFERRED (resolve must leave the loader; design change) |
| `C3-05` | Resources | Every artwork fetch constructs a new `OkHttpClient` (new pool/dispatcher/TLS) | `ArtworkImageLoader.kt:45-60` | FIXED |
| `DESK-SYNC-01` | Desktop sync | Desktop changes never reach a live phone; `notifyLocalDataChanged()` has no caller | `DesktopWifiSyncController` | DEFERRED (confirmed, not attempted this pass) |
| `DESK-SYNC-02` | Desktop sync | Merge uses a stale change log; a newer desktop edit can be overwritten | `DesktopSyncStore`; `SyncLogRepository.current()` | DEFERRED (confirmed, not attempted this pass) |
| `DESK-SYNC-03` | Desktop sync | Reconnect teardown removes the newly connected session without identity check | `DesktopWifiSyncController.kt:574-582` | FIXED (desktop) |
| `DESK-SYNC-04` | Desktop sync | Timeout-free socket writes/closes run on host-state/command threads under locks | `DesktopWifiSyncController` `onHostState`; `SyncListener` | DEFERRED (confirmed, not attempted this pass) |
| `DESK-DATA-01` | Desktop data | Encore full rebuild runs inside the playback write transaction at the history cap; multi-second/minute stalls | `Repositories.kt:169-189`; `EncoreRollup.kt:18-54` | DEFERRED (confirmed, not attempted this pass) |
| `DESK-DATA-02` | Desktop sync | Unbounded playlist bodies overflow the 1 MiB frame; desktop→phone sync dies silently | `SyncDataBridge.kt:126-145,380-439`; `SyncLogRepository.kt:57-66` | DEFERRED (confirmed, not attempted this pass) |
| `DESK-HOST-01` | Desktop startup | Any init exception leaves the app permanently uninitialised; no retry/reset | `HostContext.kt` init; `initialized = true` at `:495` | FIXED (desktop) |
| `DESK-OS-01` | Desktop startup | A bad launch argument hits `require(valid(...))` before any window; app silently fails to start | `SingleInstance.kt` `acquire`→`encode` | FIXED (desktop) |
| `DESK-ROOT-4-02` | Desktop UI | Mini-player seek strip seeks on every pointer move and reloads the full queue from SQLite | `MiniPlayer.kt` `MiniTopSeek`; `HostContext.syncAudioQueue` | DEFERRED (confirmed, not attempted this pass) |
| `DESK-UI-SCREENS-01` | Desktop UI | Empty podcast/radio feed re-dispatches its own load forever | `CatalogPage.kt:29` | FIXED (desktop) |
| `DESK-UI-SCREENS-2-01` | Desktop UI | Search top-result Play sends a browse id as a song; queue entry never plays | `SearchStage.kt`; `ProviderHomeCard.song()`; `PlayTrack` | FIXED (desktop) |
| `DESK-UI-KIT-1-01` | Desktop UI | Segmented control captures the first composition's `onSelect`; changing a setting can revert it | `Segmented` `pointerInput(count)` | FIXED (desktop) |
| `DESK-UI-KIT-1-02` | Desktop UI | Shift-click unions instead of replacing selection; bulk actions hit unintended songs | selection model `picks + range` | FIXED (desktop) |
| `DESK-NATIVE-AUDIO-1-01` | Native audio | COM notification callbacks keep raw `Sink*`/`OutputRouteWatch*`; UAF/stale `SetEvent` at device switch/shutdown | `riff_audio.cpp:265,347`; `EndpointNotifications`/`OutputRouteCallbacks` | NEEDS-REPRO (raw pointers real; destroy paths join first) |

### MEDIUM (verified)

| ID | Area | Bug | Evidence location | Status |
|---|---|---|---|---|
| `AND-LIBRARY-01` | UI/paging | Artist shelf stops paging when a page ends within one screenful; no load-more control | `ArtistShelfScreen.kt:41,59-77,100-111` | CONFIRMED, DEFERRED |
| `AND-LIBRARY-3-01` | Data/UI | Phone playlists re-encode whole store + synchronous `commit()` per copied song on Main (O(n²)) | `PlaylistImport.kt:313-317,397-409` | CONFIRMED, DEFERRED |
| `AND-DSP-01` | Audio | Ringtone preview `MediaPlayer` can escape release when dismissed during `prepare()` | `Ringtone.kt:237-251` | CONFIRMED, DEFERRED |
| `AND-AUTOMIX-04` | Audio | Plain crossfade has no headroom; shape C hard-clips the summed deck | `BlendLanes.kt:92-95`; `DeckMix.kt:93-96` | CONFIRMED, DEFERRED |
| `AND-WIFI-06` | Sync | Merge runs against a ≤60 s stale log; playlist replace/history-setting can overwrite | `WifiSyncData.kt:77-98` | CONFIRMED, DEFERRED |
| `AND-GIANT-3-01` | Playback/queue | Never-play override lands on the wrong entry (`chosenEntry` set after `setMediaItems`) | `QueueCoordinator.kt:330-338,473-486` | CONFIRMED, DEFERRED |
| `AND-AUTH-01` | Auth | A participant `bind` throw after commit is reported as failed switch; participants left unbound | `AccountSession.kt:190-202` | CONFIRMED, DEFERRED |
| `AND-AUTH-02` | Auth/privacy | Rotated cookies written before the committed-account check; old rotation cookies enter new jar | `ProviderSessionManager.kt:146-160` | CONFIRMED, DEFERRED |
| `AND-AUTH-05` | Auth/UI | `accountScopeKey()` does SQLite/prefs reads on the main thread, including composition | `ProviderSessionManager.kt:316-326` | CONFIRMED, DEFERRED |
| `AND-PLAY-03` | Playback/queue | Shuffle-off after restoring a shuffled queue is a no-op; album order lost | `QueueOrder.kt:49-50,62-66,98-107` | CONFIRMED, DEFERRED |
| `AND-LIBRARY-2-03` | Playback/queue | Collection playback indexes a filtered track list with authored indices; queue shifts | `CatalogScreens.kt` collection playback | NEEDS-REPRO (cited file wrong; latent defect in `ImmersiveCollection.kt`) |
| `AND-DSP-05` | Audio | EQ pre-amp/band smoothing overshoots 0 dBFS by ~2 dB and clips | equalizer glide path | CONFIRMED, DEFERRED |
| `DESK-UI-SCREENS-02` | Desktop UI | Mood-photo cache failure can escape `produceState` and break the composition | `MoodPhotos.kt`; `MoodPhotoPolicy.kt` | CONFIRMED, DEFERRED |
| `DESK-HOST-02` | Desktop startup | Non-primitive `speedDialPins` aborts init; forward-compatible reader hardening | `HostContext.kt` | FIXED (desktop) |
| `DESK-UPDATE-01` | Updater | Activation fence never re-checks offer expiry/not-yet-valid | `UpdateActivationFence.kt:80-88` | VERIFIED / DORMANT |
| `DESK-UPDATE-02` | Updater | Pending fence is never cleared; one crash blocks later updates | `UpdateActivationFence.kt:83-97` | VERIFIED / DORMANT |
| `DESK-UPDATE-03` | Updater | Every check re-stages an installer and leaves old copies forever | `DesktopUpdatePipeline.kt:39-41`; `UpdateStaging.kt:79-102` | VERIFIED / DORMANT |
| `DESK-MISC-01` | Desktop UI | Undo can execute a different stale pending action than the notice names | `SongActions.kt`/notice state | CONFIRMED, DEFERRED |
| `DESK-ROOT-4-01` | Updater | Forward clock jump stores a future evaluation time and disables updates | `UpdateEligibilityPolicy`/freshness | VERIFIED / DORMANT |
| `DESK-NATIVE-UPDATE-01` | Updater | Interrupted activation replays the unverified candidate; no recovery signal | `launch_plan.cpp:139-152` | INVALID / FALSE POSITIVE |
| `DESK-UPDATE-HELPER-1-01` | Updater | Unprovable rollback leaves failed candidate selected and wedges activation | `InstallHelper.kt:143-184` | VERIFIED / DORMANT |
| `DESK-UPDATE-HELPER-1-03` | Updater | MSI rollback moves the installed version folder, breaking product registration | `InstallHelper.kt:137-199` | VERIFIED / DORMANT |
| `DESK-UPDATE-HELPER-1-04` | Updater | Health-launch exceptions escape without killing candidate/rolling back | `HealthPipeServer.kt:77-121`; `InstallHelper.kt:146-149` | VERIFIED / DORMANT |
| `WV-1` | WebView/security | Page-controlled `config` is spliced unescaped into outbound cookie JSON | `riff_webview.cpp:49-79` | INVALID / FALSE POSITIVE |
| `SHARED-SYNC-02` | Sync | `ack.upto` trusted unvalidated; a peer can stop its own inbound sync | `SyncSession.kt` ack handling | FIXED `d23296e1` |
| `SHARED-SYNC-04` | Sync | Equal `(changedAt, device)` with different bodies never converges | `SyncRecords.mergeRecord` | FIXED `fd145f43` |
| `C5-03` | Data | One failed `ScopeEpochs.warm()` disables clear/delete epoch guards for the process | `AppContainer.kt:214-224`; `LibraryState.kt:104-182` | CONFIRMED, DEFERRED |
| `C5-05` | Data | Pre-owner queue quarantine is write-then-rename without fsync; prefs copy deleted immediately | `LegacyStateMigration.kt:301-310` | CONFIRMED, DEFERRED |
| `C6-04` | Sync/parity | Desktop “Copy settings” reports success while the phone applies only Background (of four) | sync settings copy | CONFIRMED, DEFERRED |
| `C4-05` | Audio/parity | Two-player handover sums two copies up to 80 ms apart (comb filter) | `DesktopDualDeckMixer` handover | CONFIRMED, DEFERRED |

---

## Tier 2 — strong candidates to verify first, then fix

These are credible shard findings that did **not** receive a full independent verdict. Treat each as a hypothesis: reproduce or prove it before editing.

| ID | Area | Candidate bug | Location |
|---|---|---|---|
| `AND-LIBRARY-4-01` | Mixes | Never-play for artists is not applied to Encore mixes; mix tracks carry no artist id | `EncoreMixes.kt`/`EncoreMixShelf.kt` |
| `AND-LIBRARY-4-02` | Mixes | Changing Never-play does not invalidate the mix cache; a blocked song can play | mix cache |
| `AND-UI-PLAYER-4-01` | Export | M4A export dies with its LazyColumn row; a background state change cancels conversion and deletes the destination | `M4aExport` UI |
| `AND-UI-PLAYER-4-03` | Installer | Cold start abandons a PackageInstaller session the system confirmation is offering | `UpdateInstaller` |
| `AND-LIBRARY-2-01` | Encore | Widget/recap/Library report zero listening for plays the Encore page counts | `EncoreWidget`/`EncoreRecap` |
| `AND-LIBRARY-2-04` | Downloads | Pause then new download lets the cancelled run's `finally` stop the new foreground run | `OfflineDownloadService` |
| `DESK-ROOT2-04` | Desktop Encore | Encore reads only `local`+`guest`; a signed-in account's listening never appears | `DesktopEncore`/`EncoreRepository` |
| `DESK-ROOT2-01` | Cache | “Never heard” rule evicts listened songs and ignores the “Never” age setting | cache reduction |
| `DESK-ROOT2-06` | History | One history-write failure permanently stops listening recording; clock anchors then `check` | `DesktopScrobbling`/history |
| `DESK-ROOT2-13` | Downloads | Damaged `locations.json` permanently prevents download manager start | `DesktopDownloads` |
| `DESK-AUTOMIX-02` | Audio | Headroom clamps each deck to 0 dBFS before summing; boosted blend still clips | `BlendHeadroom`/`BlendLanes` |
| `DESK-AUTOMIX-06` | Audio | `gaplessPlan` can produce negative `startMs`; renderer rejects it | `DesktopDualDeckMixer` plan |
| `DESK-AUTOMIX-08` | Audio | `AnalysedPair.incomingInput` is released when `onReady` returns | `DesktopDualDeckMixer` analysis |
| `DESK-UI-SCREENS-04` | Desktop UI | Failed account-library load looks like an empty library; no retry | `AccountLibraryStage` |
| `DESK-UI-SCREENS-06` | Desktop UI | Encore “Top albums” discards album id and opens an empty page | `EncorePage` |
| `DESK-UI-SCREENS-2-03` | Desktop a11y | LibraryDataTable rows are pointer-only: no focus, no semantics, delayed taps | `LibraryTable` |
| `DESK-UI-SCREENS-2-04` | Desktop UI | Evicting a loaded page leaves visible rows stuck on “Loading…” | `LibraryTable` |
| `DESK-UI-SCREENS-2-07` | Desktop lyrics | Phone lyrics highlight advances off-screen; view never scrolls | `PhoneLyricsStage` |
| `DESK-UI-KIT-1-03` | Desktop theme | `Frosted` setting removed but still gates blur; Popup/Chip/Pill always 2 dp | `RiffGlass` |
| `DESK-UI-KIT-1-04` | Desktop UI | Dialog-wide Enter overrides a focused Cancel button | `RiffGlassDialog` |
| `C1-02` | Concurrency | 401 burst starts one `account_menu` probe per failed request | `ProviderSessionManager.kt:62-85,376-388` |
| `C1-03` | Concurrency | `AnalysisAheadJob.onStopJob` returns false, cancelling its periodic schedule | `AnalysisAheadJob` |
| `C1-04` | Lifecycle | Cancelled account transition leaves every quiesced participant unbound | `AccountSession` transition |
| `C3-01` | Resources | WASAPI render thread polls 5/20 ms for the life of the sink, including pause | `riff_audio.cpp:317-345` |
| `C3-02` | Resources | Audio worker IPC writer polls every 10 ms for the process lifetime | `AudioWorkerMain.kt:27-38` |
| `C3-03` | Resources | Visualizer runs a 34 ms task and emits IPC while paused/silent | `DesktopVisualizer.kt:92-112` |
| `C3-06` | Memory | Download artwork validation decodes the full bitmap and drops it | `OfflineDownloadEngine.kt:234-245` |
| `C3-07` | Battery | Paused playback keeps silence watch + save loop waking | `MusicPlaybackService` watch/loop |
| `C4-01` | Audio parity | Desktop blend headroom/trim frozen at analysis time; Boost/Normalize changes clip | `DesktopDualDeckMixer.kt:243-272` |
| `C4-02` | Audio parity | Desktop bass-swap shelves glide ~70 ms where the phone swaps in 1 ms | `CanonicalFloatEqualizer.kt:21,38-56` |
| `SHARED-SYNC-06` | Sync/auth | `PairingWindow` unsynchronized across connection threads; 3-guess limit not strict | `SyncHandshake.kt` | FIXED `d370853a` |
| `SHARED-SYNC-09` | Sync | >10,000-entry queue emits out-of-range `parts` and is rejected, closing the session | `SyncQueue.kt` |
| `SHARED-SYNC-10` | Sync | `SYNC_MAX_FRAME` plaintext on send, ciphertext on receive; max-size message off by 24 | `SyncWire.kt` |
| `SHARED-SYNC-14` | Sync | Laptop persists a paired phone before `pair_done`; lost frame leaves phantom device | `SyncLink.kt` |

---

## Not bugs (do not put these on the fix list)

| Category | Raw count | Why excluded |
|---|---:|---|
| Test-quality findings (`AND-TESTS-*`, `DESK-TESTS-*`) | 235 | The tests are weak/flaky/tautological; fixing them is valuable but they are not product bugs. One exception is `DESK-TESTS-5-01`, which is a real failing test and is in Tier 1. |
| Maintainability / architecture (`C7`) | 6 themes | God classes, dead code, duplicated algorithms, swallowed exceptions. Fix as part of the bugs they cause, not as a standalone bug list. |
| Accessibility / UX / visual nits | part of LOW | Touch targets, focus order, contrast, labels, animation polish. Real, but not correctness bugs. |
| Pure hardening / dormant updater LOWs | ~60 | Path validation, handle lifetimes, pipe ACLs, certificate pinning, etc.; fix before enabling the feature. |
| False positives | 3 | `AND-PLAY-01`, `SHARED-SYNC-11`, `C4-03` — dropped in Appendix B of the main report. |

---

## Suggested prompt for the AI that will verify and fix these

Copy this, attach `reports/verified-bug-list.md` and `reports/exhaustive-codebase-review.md`, and tell it to work in the repo.

> You are fixing bugs in Riff, an Android music player (`:app`, Kotlin/Compose/Media3) and its Windows desktop app (Compose Desktop + native C++), with a shared `:riff-sync` protocol.
>
> Read `AGENTS.md`/`CLAUDE.md`, `README.md`, `docs/README.md`, and `reports/verified-bug-list.md` first. Follow the repository rules, build lanes, and owner gates. Do not push, publish, or write to any real account.
>
> **Phase A — verify before fixing (mandatory).**
> For every bug in Tier 1, open the cited files and callers/callees at the current HEAD; do not trust the report blindly. Classify each as CONFIRMED, INVALID/FALSE POSITIVE, ALREADY FIXED, or NEEDS-REPRO. For Tier 2, do the same but treat it as a hypothesis. Reproduce with a focused test or a minimal deterministic code trace where possible. Pin the phone and desktop commits in your notes; the desktop worktree may have moved.
>
> **Phase B — fix in priority order.**
> Fix only CONFIRMED bugs. Work one bug (or one tight cluster with the same root cause) per commit. For each:
> 1. Add a regression test that fails before the fix and passes after it. Prefer behavioral tests over source-grep tests.
> 2. Make the minimal production change; do not refactor unrelated code.
> 3. Respect feature gates: Wi-Fi sync is debug-only (`wifiSyncShown = BuildConfig.DEBUG`), the updater/helper is not wired, and the touch remote is inactive. Do not enable a hidden feature as part of a bug fix.
> 4. Keep Android and desktop behavior aligned where the bug is a parity defect; add a cross-device or shared-module test where possible.
> 5. Update the bug's status in `reports/verified-bug-list.md` (FIXED / INVALID / DEFERRED + reason + commit).
>
> **Priority order:**
> 1. Release/CI blockers: `COORD-VERSION-01`, `DESK-TESTS-5-01`.
> 2. Sync data integrity: `C5-01`, `C5-02`, `C6-01/02/03`, `SHARED-SYNC-01/03/05`, `AND-WIFI-01/02/07`, `DESK-SYNC-02`.
> 3. Startup/recovery: `DESK-HOST-01`, `DESK-OS-01`.
> 4. Crashes/OOM/audio: `AND-LYRICS-01`, `DESK-NATIVE-AUDIO-1-01`, `AND-PLAY-02`, `AND-STREAM-01`, `C1-01`.
> 5. Remaining Tier 1 mediums.
> 6. Tier 2 after verification.
>
> **Phase C — verify the fixes.**
> Run the focused tests after each commit, then the appropriate lane: `python scripts/quality/verify.py --lane pr` for Android; the desktop lane from `README.md`/`.github/workflows/desktop.yml` for desktop. Report per-ID: status, files changed, test added, lane result. If a bug cannot be reproduced or the fix would require a product decision, stop and report the exact blocker instead of guessing.
>
> **Guardrails.** No production data/account writes, no pushes/publication, no destructive commands, no mass reformatting. If the current code has already fixed a listed bug, mark it ALREADY FIXED with the commit/evidence and move on. Keep the final diff reviewable.

---

## Verification and fix log, 24 November 2026

**Pinned commits.** Phone: `C:\Volume D\Riff`, branch `codex/desktop`, `a1a73d77` (unchanged since the audit). Desktop: `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`, `986ec737` (the audit stopped at `2c028bd9`, so the worktree had moved nine commits; every desktop finding below was re-read at `986ec737`). `git diff 2c028bd9..986ec737` touches none of the native, updater or updater-helper paths, so those findings cannot have been fixed in between.

**Method.** Every Tier 1 row was re-opened at the pinned commit, together with its callers and callees. Each fix carries a regression test that fails before it and passes after it, except where the log says otherwise. No gate was changed: Wi-Fi sync stays `wifiSyncShown = BuildConfig.DEBUG`, the updater and install helper stay unwired, the touch remote stays off. Nothing was pushed, published or written to a real account.

### Phone and shared `:riff-sync` fixes

| ID | Commit | Change | Regression test |
|---|---|---|---|
| `COORD-VERSION-01` | `ccfefff2`, `4de7d92f` | `app/build.gradle.kts` now declares `0.40.0` / version code `37`, the version `docs/README.md` names as the working source. There is no property or CI override, and `build-release-candidate.ps1` derives `riff-<versionName>.apk` from that literal. The What's New content is held to `BuildConfig.VERSION_CODE` by `WhatsNewTest`, so both editions' `res/raw/whats_new.json` move to 37 with 0.40.0's cards. | `ReleaseVersionTest` reads the built `BuildConfig` and fails on the stale pair or a code at or below the published 36; `WhatsNewTest` fails if the sheet still describes the previous release. |
| `SHARED-SYNC-01` | `fd145f43` | A session with no store no longer acks `changes`; it answers `sync_unavailable` and the sender learns it through the new `SyncPeerHandler.onSyncUnavailable()`, leaving its cursor alone. | `a peer with no store acknowledges nothing, so the same batch is offered again` (`SyncSessionTest`). |
| `SHARED-SYNC-03` | `fd145f43` | `push()` bounds a batch by encoded bytes as well as by count, halving until it fits `SYNC_MAX_FRAME`, and reports a single record that still cannot fit instead of wedging silently. | `a batch larger than a frame is split by bytes, so a big playlist does not wedge sync`, `a batch is measured in bytes as well as records`. |
| `SHARED-SYNC-04` | `fd145f43` | `SyncRecord.beats` settles equal `(changedAt, device)` stamps on the body's bytes, so exactly one side wins on both devices. | `two records stamped with the same time by the same device still converge on one`. |
| `SHARED-SYNC-05` | `fd145f43` | `SyncStore.merge` is now the one call a session makes; `MemorySyncStore`, `WifiSyncLog` and `PhoneSyncStore` make the read, the decision and the write atomic. | `merging is one store step, not a read here and a write there`, `concurrent merges into one store keep the newest record`. |
| `SHARED-SYNC-06` | `d370853a` | `PairingWindow`'s code, open time and attempt counter are synchronized, so concurrent pairing attempts cannot exceed three guesses at one code. | `more guesses than the window allows never get through when they arrive at once`. |
| `SHARED-SYNC-08` | `d370853a` | `QueuedFrameLink` stops accepting frames past 8 MiB before authentication and ends the link, instead of growing until the process runs out of memory. | `a flood before the handshake ends the link instead of growing without bound`, `bytes leave the queue as they are read`. |
| `SHARED-SYNC-02` | `d23296e1` | `ack.upto` is accepted only up to the highest cursor this device actually put on the wire. | `a peer cannot acknowledge more than this device sent`. |
| `AND-STREAM-01` | `9ac17ee4` | `MeteredNetwork` remembers which network's capabilities are current and ignores the loss of any other, so the mobile-to-Wi-Fi handover no longer leaves the session on metered policy. | `aHandoverStaysUnmeteredWhenTheOldNetworkIsLostAfterTheNewOne` (`MeteredNetworkTest`). |
| `AND-LYRICS-01` | `9ac17ee4` | The card's text is capped at 2,000 characters and its height at four times its width; the preview renders in `try`/`catch (Throwable)` and fails the share instead of the process. | `aPathologicalLineMakesACappedCardInsteadOfExhaustingTheHeap` (`LyricsShareTest`). |
| `C3-05` | `9ac17ee4` | One `OkHttpClient` for every artwork request, hoisted out of the per-fetch factory, so its pool, dispatcher and TLS sessions are shared. | `everyArtworkFetchSharesOneClient` (`ArtworkImageLoaderTest`). |
| `C5-01` | `9ac17ee4` | `WifiSyncLog` keeps the issuing counter in its own `seq` row (schema 2, seeded from `MAX(seq)+1` on upgrade), so pruning a tombstone cannot make the next change reuse a number at or below a peer's cursor. | `a change made after a pruned deletion still reaches the laptop`. |
| `AND-WIFI-01` | `9ac17ee4` | `WifiSyncStores.write` reads each record back and does not log what the store did not keep, so a capped or failed write is never turned into a deletion tombstone for the peer. | `a record the stores cannot keep is not logged, so it is never tombstoned`. |
| `AND-WIFI-02` | `9ac17ee4` | `phoneSyncStore` syncs the signed-in account even when it holds no data yet, instead of only the accounts `inventory()` reports with data, so its first record is applied rather than passed through and later tombstoned. | `an account signed in with no data yet still takes its records` — a guard on the write path; the scope-list change itself was verified by inspection because it needs a live provider. |
| `AND-WIFI-07` | `9ac17ee4` | Live `LocalCollections` instances register weakly and are re-read on the main thread after a sync applies, so the next ordinary save no longer writes the pre-sync list back over the synced entry. | `a synced favourite reaches the lists the screens are showing`. |
| `AND-WIFI-04` | `9ac17ee4` | `WifiSyncLink.connect` is single-flight and carries a generation ticket, and the session is installed before the store is told; `close()` bumps the ticket so an in-flight connect cannot leave an orphan session. | Verified by inspection and by the existing end-to-end sync tests: the race needs a real socket to reproduce. |
| `AND-WIFI-05` | `9ac17ee4` | The retry loop is no longer keyed on `storeRev`; the revision only reacts to the on/off switches, so a recorded connect error cannot restart the loop ahead of the 60 s delay. | Verified by inspection: a hot loop needs a paired but unreachable laptop. |

### Desktop fixes

| ID | Commit | Change | Regression test |
|---|---|---|---|
| `C6-03` | `6ce38d1d`, `883b9d51`, `e2ccc422` | A history setting's `days` is no longer filtered to `> 0`. `0` is the phone's “keep everything”; dropping it substituted this laptop's 90-day default, which was then pushed back and pruned both devices. A record without `days` is not applied rather than guessed at. | Verified by inspection at `DesktopSyncStore` and `applyHistoryPrivacy`; a behavioural test needs the sync bridge and is listed as follow-up. |
| `DESK-SYNC-03` | `6ce38d1d`, `883b9d51`, `e2ccc422` | Teardown removes the peer's session only if it is still the registered one (`ConcurrentHashMap.remove(key, value)`), so a reconnect's replacement is not torn down by the old worker's `finally`. | Verified by inspection; a deterministic test needs a delayed teardown hook. |
| `DESK-HOST-01` | `6ce38d1d`, `883b9d51`, `e2ccc422` | Start-up runs inside `try`/`catch`: a throw before the `initialized` line now opens the shell with a notice instead of leaving the app permanently uninitialised. | Covered indirectly by `DESK-HOST-02`'s test, which exercises the most reachable throw. A corrupt session file case is listed as follow-up. |
| `DESK-HOST-02` | `6ce38d1d`, `883b9d51`, `e2ccc422` | `speedDialPins` decodes non-primitive `musicVideo` / `officialMusicVideo` / `trackNumber` with a safe cast, so a forward-compatible settings file takes its default instead of aborting start-up. | `aNonPrimitiveSpeedDialFieldTakesItsDefaultInsteadOfStoppingTheLoad` (`SettingsStoreTest`). |
| `DESK-OS-01` | `6ce38d1d`, `883b9d51`, `e2ccc422` | `SingleInstance.acquire` forwards only the arguments the app can open; a relative path, a folder, a missing file or a trailing `--data-dir` is dropped instead of throwing out of `main` before any window exists. | `anUnopenableLaunchArgumentIsDroppedInsteadOfStoppingStartUp` (`SingleInstanceTest`). |
| `DESK-UI-SCREENS-01` | `6ce38d1d`, `883b9d51`, `e2ccc422` | `CatalogPage`'s retry effect is keyed on the retry command, not the feed state, so an empty answer no longer re-dispatches its own load forever. | Verified by inspection; the existing `CatalogPageTest` rig drives the page but does not count retries. |
| `DESK-UI-SCREENS-2-01` | `6ce38d1d`, `883b9d51`, `e2ccc422` | The search top card's round Play browses when the card has no video id, as the card's own click already did, instead of enqueueing a browse id as a song. | Verified by inspection: the top slot only ever holds an Artist or Album. |
| `DESK-UI-KIT-1-01` | `6ce38d1d`, `883b9d51`, `e2ccc422` | `RiffSegmented` reads `onSelect` and `onLongPress` through `rememberUpdatedState`, so a tap after a recomposition runs the current callbacks rather than the first composition's. | `aTapUsesTheCurrentCallbackAfterARecomposition` (`LiquidControlsTest`). |
| `DESK-UI-KIT-1-02` | `6ce38d1d`, `883b9d51`, `e2ccc422` | A plain Shift-click replaces the picks with the range (`selectRows`' own answer) and Ctrl+Shift still extends them. | `aPlainShiftClickReplacesThePicksWhileCtrlShiftExtendsThem` (`SongSelectionTest`). |

### Reclassified, not fixed

| ID | Verdict | Evidence |
|---|---|---|
| `DESK-TESTS-5-01` | ALREADY FIXED, `49dae553` | The test anchor is now `fun OutputChooser(`, the declaration is `internal fun` at `FullPlayer.kt:699`, and the width and ellipsis assertions hold. |
| `WV-1` | INVALID / FALSE POSITIVE | `config` is the WebView2 `ExecuteScript` result, which the page's own script returns through `JSON.stringify`, and it is spliced as a JSON value; the cookie header is validated to printable ASCII without `;`/`=` and passed through `quote()`, which escapes `"` and `\`. The Kotlin consumer even handles the double-encoded form. The page cannot break out of the envelope. |
| `DESK-NATIVE-UPDATE-01` | INVALID / FALSE POSITIVE | `resolve_launch` only replays a `PointerPublished`/`HealthPending` journal whose candidate and previous pair match the pointer and receipt, and it returns `spec.candidate` plus a `recovery_reason`. The signal exists; the missing piece is a bootstrapper that calls it. |
| `DESK-NATIVE-AUDIO-1-01` | NEEDS-REPRO | The raw `Sink*`/`OutputRouteWatch*` pointers are real, but `~Sink` and `~OutputRouteWatch` join the owning thread, which unregisters and releases the callback before exiting, and every device switch goes through `DefaultFollowingOutput.switched()`. What remains is a narrow window where a callback is already dispatched when `Release()` frees it. No deterministic failure was shown; needs a stress repro before editing. |
| `AND-LIBRARY-2-03` | NEEDS-REPRO | `CatalogScreens.kt` contains no collection playback. The analogous code is `ImmersiveCollection.kt:66,75-78,90-102`, which indexes a `mapNotNull { it.track() }` list with indices derived from the unfiltered `songs` list. The defect is real in shape but no reachable page was demonstrated, because `orderedCollectionTracks` already filters those kinds. |

### Blocked, with the exact decision needed

- `C6-01` and `C6-02` go together. The phone derives `s2_` + SHA-256 of `riff-account-scope:v2:<stableId>`; the desktop derives `account_` + SHA-256 of `riff-music-account-scope:v2:<stableId>`. Prefix and namespace both differ, so no mapping is possible without the stable id at the bridge. Fixing it means choosing the canonical derivation and deciding what happens to the laptop's existing `account_*` scopes and rows. That is a data-migration decision on the owner's machine, so it was left alone rather than guessed.
- `AND-WIFI-03`: the raw-TCP WebSocket replacement exists in the desktop worktree's own `app/` copy (commit `171cc0f1`), and the two `:app` copies have diverged. Merging them is a repository decision, not a bug fix; the phone root keeps the OkHttp path.
- `AND-PLAY-02`: routing the sleep timer and the widget through `CastSync` changes what happens on a real Cast receiver. No unit test can show that a speaker actually paused, and acceptance needs a phone with a Cast target.
- `C5-02`: publishing the backup atomically needs a replace at the `BackupFolder` level (MediaStore `IS_PENDING`, or `DocumentsContract.renameDocument` for the picked folder) plus a verified temporary file. Not attempted in this pass.
- `C1-01`: taking the 30 s blocking resolve off Media3's loader thread means resolving before `PlaybackSources.prepare`, which is a playback design change with real regression risk.
- `DESK-UPDATE-01`, `DESK-UPDATE-02`, `DESK-UPDATE-03`, `DESK-ROOT-4-01`, `DESK-UPDATE-HELPER-1-01`, `-03`, `-04`: CONFIRMED and still present, but the updater, the install helper and the bootstrapper are not wired into production (`src/updateHelper` is a separate source set that ships nowhere; `checkAndStage` has test-only callers; `native/riff-update` has no `main`). They are fixed with the feature, not ahead of it, and nothing here enabled them.
- Confirmed, re-read at the pinned commit, not attempted in this pass: `AND-LIBRARY-01`, `AND-LIBRARY-3-01`, `AND-DSP-01`, `AND-AUTOMIX-04`, `AND-WIFI-06`, `AND-GIANT-3-01`, `AND-AUTH-01`, `AND-AUTH-02`, `AND-AUTH-05`, `AND-PLAY-03`, `AND-DSP-05`, `DESK-UI-SCREENS-02`, `DESK-MISC-01`, `DESK-SYNC-01`, `DESK-SYNC-02`, `DESK-SYNC-04`, `DESK-DATA-01`, `DESK-DATA-02`, `DESK-ROOT-4-02`, `C5-03`, `C5-05`, `C6-04`, `C4-05`.

### Phase C — lanes

**Phone focused tests.** `:riff-sync:test` (33 tests) and the touched `:app` suites — `MeteredNetworkTest`, `LyricsShareTest`, `ArtworkImageLoaderTest`, `ReleaseVersionTest`, `WifiSyncStoresTest`, `WifiSyncTest`, `WifiSyncEndToEndTest` — all pass: 31 app tests, 0 failures, plus 33 shared tests, 0 failures. `WhatsNewTest` passes for the riff edition on its own.

**`python scripts/quality/verify.py --lane pr`: FAIL.** Run `pr-20261124T112241Z` on `d5de5fa8`:

| Gate | Result | Cause |
|---|---|---|
| script-tests | PASS | 211 tests |
| static | PASS | 330 files, 0 findings |
| build | FAIL | riff: `WhatsNewTest.theReleaseFileReadsAndEveryActionGoesSomewhere` — the version bump left `res/raw/whats_new.json` at version 36. Fixed in `4de7d92f`, which was cut after this run. plus: Gradle dependency verification rejects `org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.8.20`'s POM on `:app:plusDebugRuntimeClasspath`; that version has no entry in `gradle/verification-metadata.xml` and no build file was touched by these commits. |
| jvm | FAIL | riff: the same `WhatsNewTest`. plus: the same verification block, so the suite could not start. |
| lint | FAIL | never reached, because the shared build task failed. |
| artifactIdentity | FAIL | riff PASS; plus reports the missing APK the failed build never produced. |
| release-content | PASS | both editions |
| apk | PASS | both editions |
| solver-seam | PASS | both editions |

So every gate that could run on this machine passed except the two named causes, and one of them (`WhatsNewTest`) is fixed in `4de7d92f`. The `kotlin-stdlib-jdk8:1.8.20` dependency-verification failure blocks the plus edition's build, unit tests and lint here and is not caused by these changes; it needs the owner's decision on whether to add that artifact to `gradle/verification-metadata.xml` or pin the version that pulls it.

**Desktop `python scripts/quality/verify.py --lane desktop` from the worktree: FAIL, on pre-existing failures only.**

- `compile`: PASS (`BUILD SUCCESSFUL`, 10m 39s).
- `provider-jvm`: PASS.
- `unit`: 1803 tests, 5 failed, 1 skipped. Four are pre-existing: a baseline run at `986ec737` with these changes stashed fails `ActorNonBlockingTest.productionCodeDoesNotUseRunBlocking`, `NavigationDirectionTest.everyRootRouteIsListed`, `SettingsRowsTest.streamingExplainsWholeSongLoadingAndTheFreeSpaceRule` and `StreamingSettingsTest.actualPlaybackButtonsDispatchNetworkQualityAndDataSaver` identically. The fifth, `AnalysisCacheValidationTest.partialTrailingOversizeAndNonfiniteCacheAreMisses`, is pre-existing by construction and was not covered by the baseline filter (wrong package): `encodeEnvelope(..., keys = false)` omits the key and vocal fields that `decodeEnvelope` always reads, so the appended trailing byte is consumed as the key field and a stripped envelope decodes successfully. Both files are untouched by these commits. That asymmetry is a new finding, not one of the audited IDs, and is left for a separate fix.

**Interference to note.** While this pass ran, an external process committed on the phone branch: `e9e36d19` "Bring the desktop branch's phone and sync changes over" (author `leovaldez2k22`, 16:27). It re-brought the desktop branch's copies of `WifiSync.kt`, `WifiSyncLink.kt`, `SyncSession.kt` and their tests over the phone root. Every fix above survives it (checked by symbol: `sync_unavailable`, `changesFit`, `sentUpto`, `SyncStore.merge`, `SYNC_MAX_QUEUED_BYTES`, `@Synchronized fun attempt`, `LocalCollectionsLive`, `WifiSyncLog.reserve`, the two commits' `AtomicBoolean`/generation ticket and the split retry effect). It did overwrite the uncommitted static-gate fix, which was re-applied and committed as `d5de5fa8`. The desktop worktree also carries two uncommitted `app/` files that are not part of this pass and were left alone.

