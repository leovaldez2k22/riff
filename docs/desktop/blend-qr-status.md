# Blend by QR — R2.28 / Step 23

Implementation 13 November 2026. Read the shared README and Step 23 brief in full, the shipped Plus BlendCode.kt/BlendScreen.kt and every BlendCodeTest case at e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d. Also checked Android ProviderCatalogRepository.recommendations and PhonePlaylistStore.create in PlaylistImport.kt to retain actual label and save behavior. The named desktop Encore, Library and drag/drop files still exist. No Android edits.

ZXing core 3.5.3 is the brief-approved Android dependency, already cached. Its exact SHA-256 matches the existing strict Gradle verification pin: 8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82. Offline resolution succeeded. Apache 2.0 attribution/license are added and packaged; no JavaSE, camera or additional library/host.

The watched core keeps the RB/v1/count/8-byte ID/CRC wire format, RFC 9285 Base45, alphanumeric QR with M correction/four-module quiet zone and reciprocal-rank fusion. All seven shipped tests are copied, including 2000 ID round trips, RFC vectors, the 100-song QR at three pixels per module, refusals and symmetric/shared/sparse tastes. The actual largest payload is 808 bytes / 1212 Base45 characters, correcting the old 812-byte prose. The version byte is interpreted unsigned so future versions 128–255 are named newer too; v1 bytes remain unchanged. riff-core does not exist; this is a watched hand port.

Own history uses the existing read-only Encore snapshot connection, encore_daily and canonical youtube: keys, the shipped inclusive today-minus-365 cutoff, 200 candidates, valid packable IDs, current owner plus device-local scope and Never play. Local files/episodes/other owners do not become code data. At least five eligible songs are needed. Codes contain no names, account, play counts/times or file paths. D16 replaces Android camera code with locally decoded pasted bitmaps or dropped image files, bounded before pixel decode (16 MiB file, dimension ≤8192 and ≤16 megapixels). No scanned text is opened as a link; unsupported/malformed/oversized input is refused. Clipboard text and lazy image producers are not fetched.

Android source correction: Never play filters the shared own snapshot; PhonePlaylistStore.create preserves the fused friend input. Desktop follows that boundary so the raw merged saved order matches Android, and reapplies local Never play when playing. Names are read through the existing anonymous recommendations path, six at a time. The UI waits at most 30 seconds, then saves still-pending names blank rather than inventing metadata; completion fills blank labels for that captured owner/playlist. Closing the panel does not cancel an accepted save or its labels. Changing owner cancels/fences old work and never adopts guest taste. Saved playlists have no remote ID and use Blend · <date>. Play reads the current saved entries/metadata and preserves edits.

Focused final validation: 47 passed / nine suites, zero failures/errors/skips (42 desktop, five desktop-data), including the added test that decodes all 100 IDs from the actual rendered 800×600 panel. Receipts: artifacts/desktop/r2-28-focused-final.json and r2-28-focused-final.log. The failed single lookup-counter test was rerun alone and passed after replacing its non-atomic test counter with AtomicInteger. The final gallery renders ten PNGs, zero windows, at 800×600 and 1280×800 (r2-28-gallery-final.log and gallery/r2-28-blend-final). The largest-code panel was inspected: a dedicated unfaded column replaced the clipped/fading generic scroller, with a separately scrolling full history preview. The jar contains exact license bytes under META-INF/licenses/ZXING-APACHE-2.0.txt (r2-28-license.json); the check caught and corrected an initially missing copy-task input. No flake has been accepted. Final desktop lane PASS_LOCAL: 197 suites / 1001 tests, zero failures/skips; compile and provider-jvm pass. Receipts: artifacts/quality/lanes/r2-28-desktop/lane-summary.json and desktop-unit.json. All 290 Android files have register rows, zero missing and 86 unfinished; 288 source pairs are watched. The two existing ArtworkMath source-drift advisories remain unrelated to Blend.

The initial focused run passed 16 of 18 tests: the late-label test exposed a coroutine-parent lifetime bug (a child was launched after its captured creation job had completed); it was moved to an explicitly owned background job. The crafted oversized BMP was refused by ImageIO earlier than the test expected; a valid CRC-bearing PNG header now specifically exercises the pre-raster dimension bound. Both failed classes passed their focused rerun before the final focused checks. A later parallel test assertion used a non-atomic counter; the counter was corrected, the exact method passed alone and the full final focused set passed. Authority-event deduplication prevents a delayed same-token notification retiring a newly opened panel; captured-owner guards still cancel old-owner work.

No app window, camera, speaker output, real account or phone interaction is used. Owner phone/screen/clipboard/drop acceptance remains in unfinished-acceptance.md. Step 24 is not included.

## File-by-file changes

| File | Change |
|---|---|
| `NOTICE.md` | Attribute ZXing core 3.5.3 under Apache 2.0. |
| `PLAN.md` | Record the hand port, 808-byte format, D16 input behavior and actual Android merge boundary. |
| `desktop/build.gradle.kts` | Add the cached, pinned ZXing core runtime and package its full license. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopHost.kt` | Expose fake metadata lookup and bounded-wait seams for headless tests. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopWorkspace.kt` | Host the Blend panel without changing navigation routes. |
| `desktop/src/main/kotlin/com/musicglass/desktop/Main.kt` | Accept OS image drops and keep Blend drops out of audio/link routing. |
| `desktop/src/main/kotlin/com/musicglass/desktop/catalog/BlendCode.kt` | Port ID packing, Base45, CRC/refusals, reciprocal-rank fusion and the read-only history snapshot. |
| `desktop/src/main/kotlin/com/musicglass/desktop/catalog/BlendImages.kt` | Bound file/raster decoding and reject clipboard text, URLs and lazy image producers. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/BlendController.kt` | Build scoped taste, recognize own codes, save locally and manage six-wide late metadata jobs. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` | Own Blend work and retire it on authority changes or shutdown. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` | Add typed Blend commands and ephemeral owner-scoped view state. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/LibraryCommands.kt` | Route Blend commands to the local controller. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/kit/RiffDragAndDrop.kt` | Classify image files and active Blend drops into image-only decoding. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/BlendStage.kt` | Render privacy preview, a fully visible sharp QR, lookup progress and current saved-list playback. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/LibraryStage.kt` | Add the Blend with a friend entry point. |
| `desktop/src/test/kotlin/com/musicglass/desktop/BlendCodeTest.kt` | Copy every shipped Android protocol, QR and fusion case. |
| `desktop/src/test/kotlin/com/musicglass/desktop/BlendHostTest.kt` | Verify local save/order, late labels, current-list playback, blocks and owner isolation. |
| `desktop/src/test/kotlin/com/musicglass/desktop/BlendImagesTest.kt` | Verify generated PNG/bitmap inputs, refusals, bounds and no text fetch. |
| `desktop/src/test/kotlin/com/musicglass/desktop/BlendSnapshotTest.kt` | Verify real Encore ranking, cutoff, scopes, blocks and read-only behavior. |
| `desktop/src/test/kotlin/com/musicglass/desktop/BlendUiTest.kt` | Verify sparse hiding/disclosure and decode the largest QR from the actual rendered panel. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/BlendGallery.kt` | Render preview, 100-song code, progress, saved and error states at two sizes. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/OffscreenGallery.kt` | Register the isolated Blend gallery. |
| `docs/desktop/blend-qr-status.md` | Record source differences, dependency proof, fixes, receipts and all changed files. |
| `docs/desktop/capability-matrix.md` | Record Blend implementation and retained phone/screen acceptance. |
| `docs/desktop/parity-register.md` | Close BlendCode and BlendScreen as desktop adaptations. |
| `docs/desktop/ported-files.json` | Watch five exact Android core/flow/test source pairs. |
| `docs/desktop/recovery-audit-2026-11-11.md` | Record R2.28 completion, evidence and retained owner gates. |
| `docs/desktop/sbom.md` | Record the existing verified 3.5.3 checksum, Apache license and reuse of approved endpoints. |
| `docs/desktop/unfinished-acceptance.md` | List real phone compatibility, clipboard/drop, keyboard and DPI checks. |
| `docs/privacy.md` | Disclose ordered-ID codes, local image decoding and later anonymous metadata reads. |
| `licenses/ZXING-APACHE-2.0.txt` | Retain the full Apache 2.0 license for packaging. |
