# DJ queue order — R2.25 / Step 24

Implementation 13–14 November 2026. Shared README and Step 24 brief read in full; shipped Android Plus SongKey, DjAnalysis, DjOrder, DjOrderDialog and every SongKeyTest/DjOrderTest case read at e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d, with DjOrderDialog read at 60786c935060f8bc491a386bd250d20e6275f2fc (its later haptic-cue-only change is not a desktop feature). Read the actual feature-18/Phase-7 implementation log and QueueOrder.checkedReorder. The named desktop analysis/FFT/planner and Undo files exist; reused the FFT unchanged. No Android edits, new artifact/model/host or beat-matching stage.

Source correction: the register’s old SongKey pitch/12.14 label was incorrect: this is the key estimator for DJ Task 12.20; pitch shifting remains open. riff-core does not exist; these are watched hand ports. The shipped movable rule uses known tempo, not known key: unknown-tempo and Play next occurrences stay fixed; a known-tempo song without key may move with the 1.5 unknown-key cost. This corrects PLAN's older unknown-key wording. Steady greedily minimizes tempo/key cost from current, Build up/Wind down group folded tempos within four percent, then order by key; ties preserve queue order. Half/double time, Camelot/key confidences and survivor Undo are unchanged. Invalid/non-finite/non-positive tempos are refused rather than entering a non-terminating fold loop.

On request, one minimum-priority worker hashes/decodes only local files and completed downloads, retaining the download deletion lease. It uses the existing 48 kHz stereo FFmpeg decoder, seeks to 40 percent, and feeds up to 30 seconds into Android's chroma and light onset builders. At hash/PCM boundaries it pauses during playing, play intent, buffering or queue preparation; pause resumes it, and Stop/close/account change/quit cancel and release inputs. The separate DJ v1 TSV keeps up to 3000 scoped records, confidences, timestamps and elapsed costs; local size/time changes invalidate records, and empty findings are retained without re-analysis. Confident existing Automix tail/head beats are read by matching content fingerprint, with no change to Smart/silence readers or envelope files. Desktop's content-hash envelope keys differ from Android media IDs: missing content identity never triggers a provider fetch. The preview uses saved DJ facts or a matching known local/download fingerprint; a new local analysis computes its fingerprint before reusing beats.

The queue action opens mode, coverage, pinned/unknown detail, preview and explicit Analyse/Stop/Apply. Mode is persisted in settings (field 30). The host snapshots occurrence IDs, current occurrence and queue revision; Apply refuses any stale snapshot and reopens the current preview. Applying is a single commitQueue revision/patch and keeps the current source, position and play state. Notice Undo restores surviving upcoming order around played, removed and newly pinned/added occurrences. Token checks retire preview/Undo and fence asynchronous results across authority changes. No release-path fixture/synthetic audio or account write.

Final focused validation: **107 passed across 14 suites, zero failures/errors/skips**, including all twelve shipped SongKeyTest/DjOrderTest cases, six host cases, five planner/mode cases, four analysis cases, two UI cases and existing queue/settings/actor/never-play/recomposition regressions. Receipts: artifacts/desktop/r2-25-focused-complete.json and r2-25-focused-complete.log. **nativeCodecTest: seven passed / two suites, zero failures/errors/skips**, including real local AAC and Opus through the production DJ window decoder, retained versioned records and zero remaining native handles (r2-25-codec-final.json/log). Four PNGs at 800×600 and 1280×800, Preview/Paused-for-playback, rendered and inspected; zero windows (r2-25-gallery-final.log, gallery/r2-25-dj-order-final). The first desktop lane found two real new-code contract failures: the controller shutdown added a forbidden blocking coroutine join, and raw musical sharp/flat note characters hit the broad emoji source lint. Both methods reproduced alone, then both complete contract suites passed with host/analysis regressions after removing the blocking coroutine bridge and using bounded owned-worker termination. Sharp/flat display strings retain their exact Unicode via escaped literals; no actor whitelist or design-lint exception was changed. The raw first lane receipt preserves FAIL: 1027 passed / two failed / zero skipped of 1029 tests (artifacts/quality/lanes/r2-25-desktop). Final desktop lane **PASS_LOCAL: 203 suites / 1030 tests, zero failures/skips**; compile/provider-jvm pass. Receipts: artifacts/quality/lanes/r2-25-desktop-final/lane-summary.json and desktop-unit.json, with r2-25-lane-final.log. Coverage: all 290 Android files, zero missing rows, 82 unfinished; 297 watched pairs, only the two existing ArtworkMath drift advisories, no DJ drift.

First focused run: 95 passed / 1 failed of 96. SettingsStoreTest.roundTripKeepsEveryField reproduced alone: it deliberately expects every persisted field to have a distinct test value, and DJ mode was the new 30th field. Updated the fixture/count, then SettingsStoreTest plus DjAnalysisTest passed. The copied synthetic key fixtures measured 24/24 exact, MIREX weighted 1.000 (source threshold .9, plan minimum .65); the final lane’s 30-second arithmetic window took 167 ms, excluding decode (artifacts/desktop/r2-25-key-reference.txt). These are synthetic signals, not licensed recording accuracy. The settings/analysis rerun and the final full focused set pass; the final lane passes as recorded above. No accepted flake.

Owner screen/keyboard/DPI, real queue coverage/recording accuracy and listening checks remain in unfinished-acceptance.md. nativeAudioTest/nativeBackgroundTest and endpoint acceptance were not run. Step 25 is not started.

## File-by-file changes

| File | Change |
|---|---|
| `PLAN.md` | Correct the hand-port/movable rule and record implementation, validation and held acceptance. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopHost.kt` | Expose the fake decoder seam for headless analysis tests. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopWorkspace.kt` | Host the focusable DJ preview overlay. |
| `desktop/src/main/kotlin/com/musicglass/desktop/InspectorPane.kt` | Offer DJ order for at least two upcoming occurrences. |
| `desktop/src/main/kotlin/com/musicglass/desktop/Main.kt` | Show the DJ Undo action in the notification. |
| `desktop/src/main/kotlin/com/musicglass/desktop/automix/AnalysisStore.kt` | Keep the separate bounded version-1 DJ store and read confident content-bound Automix tempos. |
| `desktop/src/main/kotlin/com/musicglass/desktop/automix/DjAnalysis.kt` | Decode explicit local/download windows on one background worker and yield to playback. |
| `desktop/src/main/kotlin/com/musicglass/desktop/automix/DjOrder.kt` | Port deterministic modes, folding, coverage and survivor Undo; reject invalid tempos. |
| `desktop/src/main/kotlin/com/musicglass/desktop/automix/SongKey.kt` | Port model-free chroma, key confidence, Camelot and MIREX arithmetic using the existing FFT. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/DjController.kt` | Own scoped preview, analysis/cancel, stale-safe Apply, pinned Undo and account fences. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` | Own the DJ controller and cancel/close it on authority change or shutdown. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` | Add typed DJ commands, ephemeral preview/Undo and persistent mode state. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/QueueCommands.kt` | Route DJ commands through the existing queue actor. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/QueueOrder.kt` | Expose a snapshot of user-added Play next occurrence pins. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/QueuePlanner.kt` | Validate revision/current/identity/permutation/pins before one queue commit. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt` | Round-trip DJ mode as optional persisted field 30 with Steady fallback. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/ShellCommands.kt` | Dismiss the DJ Undo affordance with its notice. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/UndoNotices.kt` | Dispatch the distinct Undo DJ order action. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/DjOrderStage.kt` | Render mode, coverage, local-analysis progress/Stop, preview and conditional Apply. |
| `desktop/src/test/kotlin/com/musicglass/desktop/CodecAcceptanceTest.kt` | Verify production DJ decode/store for local AAC/Opus with no endpoints or leaked handles. |
| `desktop/src/test/kotlin/com/musicglass/desktop/DjAnalysisTest.kt` | Verify exact window, mid-window playback yielding/resume, cancellation/leases and tempo cache isolation. |
| `desktop/src/test/kotlin/com/musicglass/desktop/DjHostTest.kt` | Verify one-revision Apply/Undo, stale queue/current refusal, pins and authority retirement. |
| `desktop/src/test/kotlin/com/musicglass/desktop/DjOrderTest.kt` | Copy all eight shipped ordering/store/Undo cases. |
| `desktop/src/test/kotlin/com/musicglass/desktop/DjPlannerTest.kt` | Verify immutable preview application, invalid tempos and mode persistence/fallback. |
| `desktop/src/test/kotlin/com/musicglass/desktop/DjUiTest.kt` | Verify disclosure/coverage/preview controls and paused analysis without Apply. |
| `desktop/src/test/kotlin/com/musicglass/desktop/SettingsStoreTest.kt` | Exercise the new non-default mode and update the deliberate all-fields inventory to 30. |
| `desktop/src/test/kotlin/com/musicglass/desktop/SongKeyTest.kt` | Copy all four shipped synthetic accuracy, silence/noise, wheel and cost cases. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/DjGallery.kt` | Render preview and playback-held states at two sizes without a window. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/OffscreenGallery.kt` | Register the isolated dj-order gallery. |
| `docs/desktop/capability-matrix.md` | Record the DJ capability and reduce unfinished rows to 82. |
| `docs/desktop/dj-order-status.md` | Record source corrections, runtime behavior, file changes, failures/fixes and final receipts. |
| `docs/desktop/parity-register.md` | Close SongKey, DjAnalysis, DjOrder and DjOrderDialog as adaptations. |
| `docs/desktop/ported-files.json` | Watch nine exact Android source/test pairs at the read commit. |
| `docs/desktop/recovery-audit-2026-11-11.md` | Record R2.25 implementation/evidence and retained owner acceptance. |
| `docs/desktop/sbom.md` | Record reuse of the pinned FFT/FFmpeg stack with no added library/model/host. |
| `docs/desktop/unfinished-acceptance.md` | Keep real screen, recording-accuracy/coverage and listening checks explicit. |
| `docs/privacy.md` | Disclose explicit local-only analysis, separate bounded results and no network/account write. |
