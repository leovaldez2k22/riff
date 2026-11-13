# Phase 2 through Step 20 — local implementation report

Worktree: desktop/foundation in C:/Volume D/Riff/.claude/worktrees/desktop. No push, Android edit, real account sign-in/write, native app window or speaker playback. D7/D8 and the approved pinned WebView2 loader decisions were retained. Steps 21–28 were not implemented by this run.

## 1. What changed, file by file

One row per changed file across Steps 14–20. The Steps column names which local implementation commits touched it; generated artifacts/evidence are intentionally not committed.

| File | Steps | Change |
|---|---|---|
| `.gitattributes` | 16, 18 | Pin fixture line endings and preserve the approved vendor license bytes. |
| `NOTICE.md` | 14, 16 | Credit the bundled approved data and native browser components. |
| `PLAN.md` | 14, 15, 16, 17, 18, 19, 20 | Record completed implementation, Android differences, checks and remaining gates. |
| `desktop-data/src/main/kotlin/com/musicglass/data/PlaylistImports.kt` | 20 | Preserve copy occurrence receipts and reserve unknown creates durably across restart and owners. |
| `desktop-data/src/main/kotlin/com/musicglass/data/ProviderLibraryCache.kt` | 18 | Store whitelisted derived account metadata per scope/revision with atomic replacement. |
| `desktop-data/src/main/kotlin/com/musicglass/data/Repositories.kt` | 20 | Preserve target copy receipts through local playlist delete/Undo. |
| `desktop-data/src/main/kotlin/com/musicglass/data/SqliteLibraryRepository.kt` | 18, 20 | Advance safe migrations for scoped account snapshots and target-qualified copy journals. |
| `desktop-data/src/main/sqldelight/com/musicglass/data/12.sqm` | 18 | Migrate account metadata or target-qualified copy receipts while preserving existing data. |
| `desktop-data/src/main/sqldelight/com/musicglass/data/13.sqm` | 20 | Migrate account metadata or target-qualified copy receipts while preserving existing data. |
| `desktop-data/src/main/sqldelight/com/musicglass/data/Library.sq` | 18, 20 | Declare account metadata and copy-journal tables with source-owner keys. |
| `desktop-data/src/test/kotlin/com/musicglass/data/AccountPlaylistCopyTest.kt` | 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop-data/src/test/kotlin/com/musicglass/data/AndroidBackupImporterTest.kt` | 18, 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop-data/src/test/kotlin/com/musicglass/data/DownloadRepositoryTest.kt` | 18, 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop-data/src/test/kotlin/com/musicglass/data/HistoryAuthorityTest.kt` | 18, 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop-data/src/test/kotlin/com/musicglass/data/NeverPlayRepositoryTest.kt` | 18, 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop-data/src/test/kotlin/com/musicglass/data/PlaylistImportsTest.kt` | 18, 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop-data/src/test/kotlin/com/musicglass/data/ProviderLibraryCacheTest.kt` | 18, 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop-data/src/test/kotlin/com/musicglass/data/ScrobbleRepositoryTest.kt` | 18, 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/build.gradle.kts` | 14, 16, 19 | Package approved resources/loader components and provide isolated child-test classpaths. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AccountProfile.kt` | 15 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AccountSessionCoordinator.kt` | 15 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt` | 19 | Add protocol 2.17 private session frames and scoped expiry reports. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AudioIpcTransport.kt` | 19 | Bound and encode private credentials and account-fenced fault frames on the owned pipe. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AudioWorkerMain.kt` | 19 | Resolve private source tickets with the worker-owned account provider. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AutoEq.kt` | 14 | Load/fit headphone profiles and wire persisted apply/revert behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AutoEqLibrary.kt` | 14 | Read the verified bundled profile inventory and source metadata. |
| `desktop/src/main/kotlin/com/musicglass/desktop/CanonicalEqualizerPanel.kt` | 14 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/CatalogBrowserStage.kt` | 18 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAccountRuntime.kt` | 16 | Own sign-in/cancel/sign-out state and cleanup without publishing unverified ownership. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioBridge.kt` | 19 | Deliver reliable faults and retain the separate worker/restart boundary. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioRuntime.kt` | 19 | Apply session updates and retire private prepared audio before acknowledging cleanup. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAuthenticationCoordinator.kt` | 15 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopCatalogParser.kt` | 20 | Preserve provider types/occurrences and port the editable-playlist gate. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDock.kt` | 20 | Route the displayed account Like separately from device-local saving and reconnect stale sources. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt` | 19 | Retire private decoders/buffered output across session changes and preserve expiry ownership. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopHost.kt` | 16, 20 | Expose the account-aware host with explicit fake-provider seams for tests. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopLibraryController.kt` | 18 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopMusicSession.kt` | 15, 16, 19 | Seal/restore verified sessions, fence cancellation and quiesce worker clients before authority changes. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopMusicSessionProbe.kt` | 15, 17 | Verify a captured Music session through isolated bounded account-menu requests. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopProvider.kt` | 17, 18, 19, 20 | Bind private feeds/library/stream clients and concrete bounded account mutations to the verified session. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopWorkspace.kt` | 16, 17, 18, 20 | Show scoped feeds/library and the working account-write overlay. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DurableAudioSource.kt` | 19 | Preserve validated account ownership in durable descriptors and private source tickets. |
| `desktop/src/main/kotlin/com/musicglass/desktop/GoogleDomains.kt` | 16 | Constrain the approved explicit sign-in surface and credential acquisition/cleanup boundary. |
| `desktop/src/main/kotlin/com/musicglass/desktop/HeadphoneProfile.kt` | 14 | Expose actual AutoEq profile preview/apply/revert controls. |
| `desktop/src/main/kotlin/com/musicglass/desktop/HeadphoneProfileCard.kt` | 14 | Expose actual AutoEq profile preview/apply/revert controls. |
| `desktop/src/main/kotlin/com/musicglass/desktop/LibraryTools.kt` | 16, 20 | Offer account additions/copy confirmation while retaining source ownership in device tools. |
| `desktop/src/main/kotlin/com/musicglass/desktop/MusicSignInBrowser.kt` | 16 | Constrain the approved explicit sign-in surface and credential acquisition/cleanup boundary. |
| `desktop/src/main/kotlin/com/musicglass/desktop/NavigationSidebar.kt` | 16 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/WorkerMusicSessions.kt` | 19 | Keep one active worker credential/client in memory, fence reads and wipe on update. |
| `desktop/src/main/kotlin/com/musicglass/desktop/WorkspaceModels.kt` | 16 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/app/ShortcutRegistry.kt` | 20 | Capture the displayed account for Ctrl+L while retaining local-save/reconnect behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/catalog/AccountMutations.kt` | 20 | Implement Android acknowledgement rules, validated IDs and typed write results. |
| `desktop/src/main/kotlin/com/musicglass/desktop/catalog/HomeFeedPolicy.kt` | 17 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/catalog/ProviderLibrary.kt` | 18, 20 | Port paged account readers plus acknowledged/read-back likes, additions and occurrence-preserving copy. |
| `desktop/src/main/kotlin/com/musicglass/desktop/catalog/PublicFeedCache.kt` | 17 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/catalog/ScopedMusicProvider.kt` | 17, 18 | Own isolated private feed clients and account/revision-scoped metadata memory. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/AccountWriteController.kt` | 20 | Publish optimistic account likes, owner-fenced picker actions and per-use confirmed resumable copies. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HomeFeedController.kt` | 17, 18 | Fence personalised Home requests and retain scoped anonymous recovery/cache behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` | 14, 15, 16, 17, 18, 19, 20 | Coordinate account changes, feed/library ownership, worker replay/expiry and current account-like projection. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` | 14, 16, 17, 18, 20 | Carry account metadata, scoped commands and ephemeral write/picker state without credentials. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/LibraryCommands.kt` | 20 | Wire account writes and keep private sources in their owning device-playlist scope. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/NavigationController.kt` | 16 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/PlaybackController.kt` | 14 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/ProviderCommands.kt` | 15, 16, 18 | Fence private collections and route account/session requests with generic private errors. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/ProviderLibraryController.kt` | 18, 20 | Publish saved-first owner caches and atomically refresh complete account library snapshots. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/PublicFeedController.kt` | 17, 18 | Fence account Podcast requests while public radio/search stay anonymous. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/AccountWriteOverlay.kt` | 20 | Render account/target review, playlist/source pickers, progress and explicit copy confirmation. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/SongActions.kt` | 18, 20 | Offer correctly scoped real song actions, account like state and connected account playlist choices. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/kit/ProviderTile.kt` | 18 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/kit/RiffSelection.kt` | 20 | Keep selection semantics and add the connected account playlist action. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/AccountLibraryStage.kt` | 18 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/AccountStage.kt` | 16 | Show real account/reconnect/sign-out state and explicit sign-in entry points. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/HomeStage.kt` | 17, 18 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/ImportStage.kt` | 20 | Expose confirmed account copying for saved imports. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/LibraryStage.kt` | 18, 20 | Show the read-only account filter and explicit device-playlist copy source entry. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/PodcastsStage.kt` | 17, 18 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/PublicFeedStage.kt` | 17, 18 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SignInStage.kt` | 16 | Show real account/reconnect/sign-out state and explicit sign-in entry points. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SpeedDial.kt` | 18 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/RiffIcons.kt` | 16 | Connect the feature to the existing desktop host, scoped metadata and working UI behavior. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountAudioRecoveryTest.kt` | 19 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountAudioTest.kt` | 19 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountLibraryUiTest.kt` | 18 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountMutationHttpTest.kt` | 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountMutationTest.kt` | 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountScreenTest.kt` | 16 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountSessionTest.kt` | 15 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountWriteHostTest.kt` | 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AccountWriteUiTest.kt` | 20 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ActorNonBlockingTest.kt` | 19 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AsyncControllerContractTest.kt` | 19 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AutoEqHostTest.kt` | 14 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AutoEqImportTest.kt` | 14 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AutoEqLibraryTest.kt` | 14 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AutoEqParityTest.kt` | 14 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/AutoEqUiTest.kt` | 14 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/LibraryCollectionFixture.kt` | 18 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/PhaseOneProtocolSafetyTest.kt` | 19 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ProviderLibraryHostTest.kt` | 18 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ProviderLibraryHttpTest.kt` | 18 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ProviderLibraryTest.kt` | 18 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/SignedInFeedTest.kt` | 17, 18 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/SignedInFeedUiTest.kt` | 17 | Add/update focused fake-provider, store/migration, worker or offscreen regression coverage. |
| `desktop/src/test/kotlin/com/musicglass/desktop/TestAudioRuntime.kt` | 19 | Keep explicit memory-output and decoder doubles aligned with account worker ownership. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/AccountGallery.kt` | 16 | Render the feature states at narrow/wide sizes without a native app window. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/AccountLibraryGallery.kt` | 18 | Render the feature states at narrow/wide sizes without a native app window. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/AccountWriteGallery.kt` | 20 | Render the feature states at narrow/wide sizes without a native app window. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/AutoEqGallery.kt` | 14 | Render the feature states at narrow/wide sizes without a native app window. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/OffscreenGallery.kt` | 14, 16, 17, 18, 20 | Select real account/AutoEq/feed/library/write panels for window-free rendering. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/SignedInFeedGallery.kt` | 17 | Render the feature states at narrow/wide sizes without a native app window. |
| `desktop/src/test/resources/account-library/library-playlists.json` | 18 | Copy the generated Android parser fixture for deterministic provider regressions. |
| `desktop/src/test/resources/account-library/search-mixed.json` | 18 | Copy the generated Android parser fixture for deterministic provider regressions. |
| `docs/desktop/account-library-status.md` | 18 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/account-screen-status.md` | 16 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/account-writes-status.md` | 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/adr-003-account-session.md` | 15, 16 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/autoeq-status.md` | 14 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/capability-matrix.md` | 14, 15, 16, 17, 18, 19, 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/never-play-status.md` | 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/parity-register.md` | 14, 15, 16, 17, 18, 19, 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/phase2-briefs/README.md` | 18, 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/phase2-through-step20-report.md` | 20 | Provide this six-part verification report and one-line-per-file change inventory. |
| `docs/desktop/ported-files.json` | 14, 15, 16, 17, 18, 19, 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/recovery-audit-2026-11-11.md` | 14, 15, 16, 17, 18, 19, 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/sbom.md` | 14, 16, 17, 18, 19, 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/scrobbling-status.md` | 16 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/session-store-status.md` | 15 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/signed-in-feeds-status.md` | 17 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/signed-in-streams-status.md` | 19 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/unfinished-acceptance.md` | 14, 15, 16, 17, 18, 19, 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/desktop/webview2-integration-proposal.md` | 15 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `docs/privacy.md` | 15, 16, 17, 18, 19, 20 | Keep source/parity/privacy/capability evidence, implementation status and owner holds current. |
| `licenses/WEBVIEW2-BSD-3-CLAUSE.txt` | 16 | Retain the exact redistribution license for the approved bundled component/data. |
| `native/riff-webview/README.md` | 16 | Implement and pin the approved Windows browser bridge/loader integration. |
| `native/riff-webview/compat/EventToken.h` | 16 | Implement and pin the approved Windows browser bridge/loader integration. |
| `native/riff-webview/dependencies.json` | 16 | Implement and pin the approved Windows browser bridge/loader integration. |
| `native/riff-webview/riff_webview.cpp` | 16 | Implement and pin the approved Windows browser bridge/loader integration. |
| `scripts/desktop/build-webview2-native.py` | 16 | Build/verify approved desktop resources and native integration with pinned inputs. |
| `scripts/desktop/prepare-webview2-sdk.py` | 16 | Build/verify approved desktop resources and native integration with pinned inputs. |

## 2. Tests run

Final passing focused and lane counts are recorded per step below. Focused totals overlap subsequent full lane runs. Steps 14–19 accepted no failure as a known flake. Step 20’s sole lane failure was README-listed CollectionGridTest; it passed alone and was accepted under that rule. Step 19 also passed four decode-only native codec tests over 20 corpus cases / 7,271,230 reference frames. Step 20 passed 135 focused tests / 25 suites plus a final 20-test / 3-suite subset recheck, all zero failures/errors/skips. Its final gallery rendered 10 account-write images, zero windows (the initial full gallery also rendered 234 images).

| Step | Focused | Final desktop lane | Local commit |
|---|---|---|---|
| 14 / R2.19 | 26 passed | 866 passed / 0 failed / 0 skipped | `c5e5ee20e6c34611712190a2ebabe173ce508963` |
| 15 / R2.2 | 28 passed | 875 passed / 0 failed / 0 skipped | `32019996966233d84e1e74b44b3d826971800305` |
| 16 / R2.3 | 36 passed | 885 passed / 0 failed / 0 skipped | `387b591d5d8dbb7fa214b95ab9ec47e5503a3b2b` |
| 17 / R2.4 | 51 passed | 894 passed / 0 failed / 0 skipped | `ea8424877ee8b028edd509090365c31cb80260da` |
| 18 / R2.5 | 116 passed | 909 passed / 0 failed / 0 skipped | `c191af9c459e6734ee7999db09d66c30168a758a` |
| 19 / R2.6 | 79 passed | 922 passed / 0 failed / 0 skipped | `0cec9e04e4b75e3c779cf5985e9897dd94fc2e57` |
| 20 / R2.7 | 135 passed; 20 final-subset rechecks passed | 951 passed / 1 known flake / 0 skipped; flake passed alone | This commit |

Earlier failures were corrected and rerun: Step 16 navigation/viewport cases; Step 17 lazy-feed/fake HTTP context and refusal handling; Step 18 song-row interaction/captured request authority; Step 19 descriptor compatibility, off-actor inventory, playing-clock assertion and expiry event/reply ordering. Step 20 initially needed constructor/test typing/scene-harness compile fixes; no new test library was added. Per-step status ledgers keep the detailed evidence and failures.

## 3. Desktop lane

Each completed step ran compile, all regular desktop/data unit checks and provider-jvm offline. Step 20: compile and provider-jvm PASS; 952 tests / 183 suites, 951 passed and zero skipped. CollectionGridTest.largeCollectionInventoryDecodesOnlyVisiblePagesAndInvalidatesOnMetadataChange was the sole failure (Compose IllegalArgumentException); it passed alone, 1 passed / 0 failed. The raw lane result remains FAIL, accepted under the README known-flake rule rather than relabelled PASS_LOCAL. Receipts: artifacts/quality/lanes/r2-7-desktop/ and artifacts/desktop/r2-7-collection-grid-rerun.json. Source drift remains advisory for the pre-existing ArtworkMath source pairs; register coverage is complete, with unfinished mixed-source rows left explicit. Native audio/background/endpoint acceptance was excluded and remains held.

## 4. PLAN and documents

Rule 9 updates close implementation boxes and recovery rows, record actual source differences, update parity/watch/capability/privacy/SBOM/schema inventories and retain owner holds. Highlights: approved dynamic WebView2 loader after static ABI failure; account data erasure is separate from sign-out; Android VLLM is Liked music; desktop scoped offline feed snapshots intentionally remain; private worker sessions use the existing separate process/provider path; pinned extractor attestation is not falsely claimed equivalent to Android WebView; account commands retain owner identity; copy uses a crash-safe pre-create reservation and occurrence receipts; NotInterested feedback/dislike/Undo is a separate named follow-up to the narrow like/add/copy brief. See the per-step status ledgers for exact corrections.

## 5. What is left for the owner

Screen/DPI/keyboard and actual Google sign-in, account/library/feed comparison and account-only upload/Premium playback checks. nativeAudioTest/nativeBackgroundTest and every endpoint/listening acceptance stay held until explicitly authorized. One owner-approved like and unlike on the real account remains required, with specific approval for each write at that time; real playlist additions/create/copy likewise require their own approval. No new product decision is pending for the completed implementation steps. Full token-backend and other mixed-source audits, plus Steps 21–28, remain future agent work.

## 6. Commit

Step 20 is the commit containing this report; its hash is given in the completion reply. Previous exact hashes are in the table above. All commits are local on desktop/foundation; nothing was pushed.
