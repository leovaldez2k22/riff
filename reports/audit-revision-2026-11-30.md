# Riff audit revision

Reviewed against `2b7e14ba` on 30 November 2026. The review covers Riff and Riff+ on Android, desktop on Windows and Linux, and the shared sync and storage code.

## First repair batch

- Desktop Full Player uses the actual saved state to draw the heart and name its action.
- Desktop Full Player passes window visibility through to the visualizer.
- Android foreground download cleanup belongs to the job that currently owns the service.
- One-tap pairing uses the same four ASCII digits on devices with different system locales.

## Fixed for 0.45.0 (owner, 30 November 2026)

The three High findings below were fixed before release, on the owner's word:

- Oversized playlists: a playlist record now declares its full song count, and the phone and the laptop apply it only when every song arrived; 0.40.0 records are refused where they could have been cut (ca0b42e3).
- Interrupted backup: each owner's new copy is written whole beside the old one before the real file is rewritten from it, so a complete copy always exists (d53a5e85).
- Output monitoring: a monitor that will not start or stop is reported as `OUTPUT_MONITOR_FAILED` and retried; it no longer fails queue setup or device switching (ae899c7c).

## Next fixes by priority

| Priority | Affected apps | Finding and next step |
| --- | --- | --- |
| High | All three | Oversized playlists are truncated and then applied as complete replacements. Reject oversized updates visibly until sync can transfer and validate the whole list. Test both directions with a pre-existing copy. |
| High | Riff and Riff+ | An interrupted automatic backup can truncate the last good copy. Publish a new generation before rotating the previous one. Test an interrupted write with a restorable older generation. |
| High | Desktop | Output monitoring can fail queue setup or device switching. Keep monitoring failure recoverable and exercise startup with an unavailable monitor. |
| High | Linux desktop | The AppImage relies on system FFmpeg libraries, and Linux CI only checks the first Compose frame. Inspect the built AppImage and generated Debian dependencies, then test decode on a clean Linux environment. Exact distro coverage remains unverified. |
| Medium | All three | Android artist paging can stall after a short first page. Desktop can discard accumulated pages on continuation failure. Preserve the cursor and existing rows, and test retry and short pages. |
| Medium | Riff and Riff+ | Cast sleep timer and widget actions use the local player. Route controls to the active player and verify with a receiver. Copy settings currently applies only Background on Android. Restoring shuffled playback omits the original order. |
| Medium | Desktop | Mini-Player omits one-tap pairing approval. Full Player approval uses a focusable popup, so the claimed stacking failure needs a live check. QR host selection can prefer a virtual adapter. IPv6 brackets are relevant to the displayed address because the QR payload stores host and port separately. |
| Medium | Linux desktop | Forward launches to an existing instance and convert desktop-file URIs. The route monitor reports an initial state only, with separate device-loss recovery. Linux account sign-in, media integration and discovery have platform gaps. Other work includes XDG migration, shortcut feedback, child-process lifetime and Linux-specific copy. |
| Medium | Linux desktop | Native handle teardown can run under the global handle lock. The playback clock counts submitted frames before the audio is heard. JNI temporary references add pressure within a call, with overflow unproven. |
| Medium | Riff+ | Dismissing Song Background leaves an in-flight HTTP call running. The visualizer also wakes on vsync between updates. Multiple competing production owners of the audio tap remain unproven. |
| Medium | Desktop | A cold local queue can hash all files before loading the first track. Desktop startup stretches at sustained low frame rates. The player already has a static vinyl preview and background warm-up. Profile startup and first player paint. |
| Medium | Desktop and Android | Desktop worker IPC polls every 10 ms. Frost and Reduced glass controls use the heavier rendering path, while the configured default is Full. Desktop wheel smoothing and Android bottom tabs take an extra frame to begin moving. Measure actual input and frame timing before tuning. |
| Medium | Riff and Riff+ | Copying playlists repeatedly rewrites the whole account store on the UI thread. Cold-cache membership checks load complete playlists. Signed URL refresh can stall uncached playback on the loader thread. |
| Low | Desktop | Row-two drag zones are outside the native Windows caption hit-test area. Verify snap and double-click behavior in a live window. |

Other deferred audio and account findings remain in the earlier audit and need their own reproduction. The repository's screen-testing hold still applies. This revision is based on source and headless evidence.

## Verification for the first batch

- Desktop headless player, morph, and panel tests passed (21 tests).
- Android download scheduling passed in Riff and Riff+ (9 tests each).
- Shared sync passed (41 tests), including one-tap pairing with an Arabic formatting locale.
