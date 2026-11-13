# Tagged M4A export — R2.26 / Step 22

Implementation 13 November 2026. Read the full shared brief README, Step 22 brief, Android Plus M4aExport.kt (bc3523a83b0352815bfb761544435b951bd615ab), Mp4Tags.kt and every Mp4TagsTest case (e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d). The named desktop files match the brief; the existing native Save dialog helper is reused. Android stays unchanged.

The already pinned FFmpeg 8.1 LGPL distribution has mp4/ipod muxers and the native AAC encoder. Local capability output is saved under artifacts/desktop/r2-26-ffmpeg-capabilities.json. This resolves PLAN’s old dependency question: no new host, library, FFmpeg build or artifact. Existing Task 11.3 license/source obligations are unchanged.

AAC audio is remuxed packet for packet with stream parameters/timestamps and side data, without decoding/re-encoding. Opus/Vorbis pass through decode/resample/audio FIFO and AAC-LC 256000 bit/s only after the conversion/quality-loss warning and an explicit Choose action. A supported source rate is preserved; otherwise the nearest AAC-supported rate is selected. Native operations accept local paths only, deny nested protocols, poll cancellation and close all format/codec/frame/packet/FIFO/resampler/IO resources. No playback/sink/endpoint is opened.

The watched pure Kotlin Mp4Tags port writes ©nam/©ART/©alb/optional plain ©lyr/covr/©too, replaces old udta and relocates stco/co64 when moov precedes mdat. The desktop tool string is Riff Desktop. Cached artwork is bounded before decode, preserved as small JPEG/PNG or resized/re-encoded to ≤1200 px and ≤4 MiB. Lyrics come only from the scoped cached original document, default off and absent for instrumental/no lyrics. There is no feature network request or account write.

Only completed public downloads offer the action. Export acquires an integrity-checked read lease; explicit download removal can be requested but physical cleanup waits for the lease. Inspection, the warning/options, Save picker, separate existing-file Replace confirmation, progress/Cancel and result are host-owned. Duplicate/stale picker replies cannot start another export. One process-wide gate permits one export. Private same-directory audio/tagged staging is verified with the existing FFmpeg decoder before commit, and failed/cancelled stages are deleted. A download, its hard-link alias, or an unapproved/changed destination cannot be overwritten. A late Cancel cannot remove a completed export. Shutdown cancels and waits for cleanup without making worker publication depend on the closing actor.

Focused tests: 20 passed / 8 suites, zero failures/errors/skips (16 desktop, four desktop-data); artifacts/desktop/r2-26-focused.json and r2-26-focused-final.log. The quality verifier’s 247 Python unit tests also pass; its printed BLOCKED/SDK line belongs to a negative mocked fixture, not an actual missing artifact. All three Android tag-writer tests are included. Initial compile attempts needed the completed gallery-source batch and an explicit receiver for a shadowed fake-backend test property; both were fixed.

The first native lane passed the four existing codec tests and failed the two new export tests: the nested-open guard incorrectly blocked the initial source open. The fix explicitly opens file-only input IO, supplies it to demux, keeps nested opens denied and closes that IO independently. The failed class was rerun alone: two passed. Full final nativeCodecTest: six passed / two suites, zero failures/errors/skips (r2-26-codec-final.log/json). AAC retained all packet hashes and exactly 192000 decoded frames. Opus/Ogg and Opus/WebM each decoded to 192512 frames; Vorbis to 192819, all within the 2048-frame bound against 192000 source frames. Independent ffprobe confirms every requested tag, PNG cover and AAC-LC profile. Real cancellation and simulated full-disk tag writes preserve the source/existing destination and leave no staging files. Evidence: r2-26-codec-evidence.json. Native stderr includes codec timestamp/truncation and temporary-extension warnings; they are not replaced with synthetic success.

Offscreen gallery: eight PNGs at 800×600 and 1280×800, zero windows; the conversion warning/default-off lyrics panel was inspected (r2-26-gallery.log and gallery/r2-26-m4a-export). **Final desktop lane: PASS_LOCAL**, 192 suites / 982 tests, zero failures/skips; compile, unit and provider-jvm all pass. Receipts: artifacts/quality/lanes/r2-26-desktop/ and artifacts/desktop/r2-26-lane.log. No flake needed a rerun. Parity coverage: 290 Android files, zero missing rows, 88 unfinished rows; the two export rows now close as adapted. Drift remains advisory for the two pre-existing ArtworkMath pairs among 283 watches. Rule 9 updates are complete; the real-window/external-player/listening checks remain explicitly held. Every Android Mp4TagsTest case is copied. Independent ffprobe tests inspect all tags/cover/profile, compare AAC packet hashes and decode real AAC/Opus/Vorbis corpus exports. Fake-backend tests cover quality consent, opt-in lyrics, serialisation, cancellation, simulated full disk, destination races and lease/removal behavior. No app window, speaker playback, real account, Android edit or push is used. Owner: open an export in another player and inspect tags; Save dialog/DPI/keyboard and listening holds remain in unfinished-acceptance.md. Step 23 is not included.

## File-by-file changes

| File | Change |
|---|---|
| `PLAN.md` | Correct existing muxer/encoder availability and record completed tagged-export behavior and verification. |
| `desktop/build.gradle.kts` | Run M4aCodecTest only under the explicit decode-only nativeCodecTest task. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDownloads.kt` | Lease verified completed inputs so physical removal waits for export cleanup. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopFileDialogs.kt` | Reuse the owned native Save dialog with a sanitized M4A filename. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopHost.kt` | Expose an explicit fake-backend seam for headless host tests. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopWorkspace.kt` | Show the host-owned export overlay. |
| `desktop/src/main/kotlin/com/musicglass/desktop/M4aExport.kt` | Stage, tag, verify and commit one export; resize cached artwork and protect source/destination identity. |
| `desktop/src/main/kotlin/com/musicglass/desktop/Mp4Tags.kt` | Port Android’s iTunes tag writer and chunk-offset relocation with cancellable output. |
| `desktop/src/main/kotlin/com/musicglass/desktop/NativeAudio.kt` | Declare the AAC stream-copy and Opus/Vorbis conversion JNI methods. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` | Own the export controller and cancel/wait for cleanup on shutdown. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` | Carry ephemeral export state and typed user actions. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/LibraryCommands.kt` | Route export actions to the local controller. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/M4aExportController.kt` | Own warning/options, picker/replace state, opt-in cached lyrics, cancellation and progress. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/M4aExportOverlay.kt` | Render the warning and export states, invoking the Save picker only on an explicit Choose action. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/SongActions.kt` | Offer Export as M4A only for completed public song downloads. |
| `desktop/src/test/kotlin/com/musicglass/desktop/DownloadExportLeaseTest.kt` | Test leased-input removal and provide invented completed-download fixtures. |
| `desktop/src/test/kotlin/com/musicglass/desktop/M4aCodecTest.kt` | Check actual packet identity, AAC/Opus/Vorbis decode/tags and real cancellation/full-disk cleanup. |
| `desktop/src/test/kotlin/com/musicglass/desktop/M4aCoverTest.kt` | Check unchanged small JPEG/PNG covers, resizing and invalid-image rejection. |
| `desktop/src/test/kotlin/com/musicglass/desktop/M4aExportHostTest.kt` | Test consent, optional lyrics, duplicate/stale picker replies and overwrite confirmation. |
| `desktop/src/test/kotlin/com/musicglass/desktop/M4aExportUiTest.kt` | Check warning text, default-off lyrics and downloaded/public-song action eligibility. |
| `desktop/src/test/kotlin/com/musicglass/desktop/M4aExporterTest.kt` | Test staging cleanup, destination races/source protection and the global export gate. |
| `desktop/src/test/kotlin/com/musicglass/desktop/Mp4TagsTest.kt` | Port every Android tag, offset, damaged-file and filename case. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/M4aExportGallery.kt` | Render AAC/converted confirmation, progress and cancellation at two sizes. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/OffscreenGallery.kt` | Register the isolated M4A export gallery section. |
| `docs/desktop/capability-matrix.md` | Record implemented M4A export and retain external-player/Save acceptance. |
| `docs/desktop/m4a-export-status.md` | Record source decisions, failures/fixes, test receipts and one-line changes per file. |
| `docs/desktop/parity-register.md` | Close both M4A source rows as adapted with linked evidence. |
| `docs/desktop/ported-files.json` | Watch eight exact Android-to-desktop export/source/test pairs. |
| `docs/desktop/recovery-audit-2026-11-11.md` | Record R2.26 implementation, validation and owner holds. |
| `docs/desktop/sbom.md` | Record use of the existing pinned LGPL muxers/encoder without a new dependency. |
| `docs/desktop/unfinished-acceptance.md` | List external-player metadata and real Save/DPI/keyboard checks; retain listening holds. |
| `docs/privacy.md` | Disclose user-chosen local tagged exports and optional cached lyrics with no new network request. |
| `native/riff-audio/README.md` | Document the file-only export ABI, supported conversion and decode-only test task. |
| `native/riff-audio/riff_audio.cpp` | Implement file-only AAC remux and cancellable AAC-LC 256k conversion with full resource cleanup. |
| `scripts/quality/verify.py` | Document the codec-dependent test exclusion from the regular desktop lane. |
