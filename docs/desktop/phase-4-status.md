# Phase 4: Windows OS truth

Implementation covers Tasks 4.1–4.14. Phase acceptance remains open because the owner's physical-key,
visible-window and audible Native checks are held. No Android test lane, publication, push or account write
is part of this work. The stage-level repository PR gate is still open; a desktop lane pass does not replace it.

| Task | Implemented behavior | Acceptance boundary |
| --- | --- | --- |
| 4.1 | No default global media reservation; optional shortcut adapter refuses VK_MEDIA keys. | Other-app physical Play/Pause check held. |
| 4.2 | Zig + official pinned C++/WinRT generator works; hidden message-only probe rejected, hidden top-level acquired. | Automated spike passed; [ADR 002](adr-002-smtc-bridge.md). |
| 4.3 | Real riff_windows.dll, process/top-level HWND validation, COM MTA owner, revocation and primitive callbacks. | Separate native observer passed; Windows overlay screen check held. |
| 4.4 | Kotlin session queues native calls on one owner, coalesces publications and reports real capability failures. Fake SMTC removed. | Real Kotlin-to-native-to-observer test passed, including invalid-HWND failure and teardown. |
| 4.5 | OS/tray requests dispatch host commands; confirmed host snapshot/clock control published state and power. | Fake-session component tests pass. Physical keys/headset/overlay control held. |
| 4.6 | Timeline at 4 Hz plus clock discontinuities; local cached PNG export, four-file/16 MiB-per-file bound, generation fence. | Real timeline/thumbnail and stale-art observer checks; local export component test. |
| 4.7 | Focused-window APPCOMMAND hook queues only; opposite-source duplicate filtering preserves rapid same-source and distinct Play/Pause intents. | Disabled unless riff.windows.appCommandFallback=true. Keep/delete decision awaits physical one-press/one-action check. |
| 4.8 | Dedicated HWND/message owner, actual registration/conflicts, opt-in persisted Ctrl+Alt shortcuts, no media keys. | Native posted WM_HOTKEY, real collision, registration replacement and teardown tests pass. |
| 4.9 | Canonical Android launcher vector, EDT tray access and TaskbarCreated re-add with retained tooltip/play label. | Vector/routing component checks pass. Explorer restart screen check held. |
| 4.10 | Quit default, persisted close-to-tray option, hidden window retains binding, restore requests foreground, explicit Quit exits. Failed tray creation forces Quit. | Settings/close-policy tests pass. Real close/hide/restore screen check held. |
| 4.11 | SID/session/data-dir mutex + named pipe with explicit DACL, remote rejection, server-SID check, strict bounded UTF-8 protocol, a per-primary nonce challenge, UUID receipt deduplication and bounded startup retry. | Separate-JVM Unicode, simultaneous cold-start race, killed owner, malformed message, duplicate-retry and independent-dir tests pass. |
| 4.12 | Handle-based SystemRequired request, display remains free; pause/buffering/stop/worker-fault state releases it, shutdown closes handle. | Real request/clear across threads and coordinator component checks pass. Audible-worker/powercfg/kill acceptance held. |
| 4.13 | Discord integration and placeholder client ID removed. | Production grep and capability/SBOM/privacy updates. |
| 4.14 | Shared Riff display name in title/About, platform fact in About; feasibility labels removed. | Source/identity checks. Install identity and package basename remain Phase 11. |

The application startup validates forwarded inputs before constructing any UI or worker. A secondary launch
only forwards and exits. Initial imports are processed before entering the long-lived handoff collector.
JDK 21's ANSI argument loss is handled by reading a matching literal UTF-16 command-line tail; the actual
separate-JVM Unicode file must exist and its exact received path is asserted. No locale change or environment
hack is needed. The audio worker does not participate in instance arbitration.

Task 4.9 deliberately corrects the draft's message-only broadcast window to a hidden top-level window:
message-only windows do not receive shell broadcasts. Task 4.4 uses nonblocking queued methods rather than
suspending the UI caller; native execution still has exactly one COM owner. The C ABI measures milliseconds,
converting once to WinRT ticks. Exported artwork is never a network URL. Exceptions during export/publication
cannot retain an old track's thumbnail because generation changes clear it first.

Task 4.14's grep is about product identity. Legitimate Encore milestone labels and Compose's
onPreviewKeyEvent identifier remain; they are not feasibility branding. Existing preview-named persistent
paths, package basename, update/install identity and prior historical documents stay under Phase 11's gate.

The build copies riff_windows.dll and its MIT notice into the distribution, with the bridge README and dependency
pin. The observer and WindowsPlatformAcceptance class stay outside the production application JAR. Dynamic
imports were inspected directly: Windows OS/API-set libraries only; no redistributable MSVC DLL was added.

Verification commands (offline after the pinned generator has been acquired):

```powershell
python scripts/desktop/build-windows-native.py --spike
python scripts/quality/verify.py --lane desktop --offline
.\gradlew.bat :desktop:windowsPlatformAcceptance :desktop:createDistributable -PriffDesktop=true --offline
```

The platform harness publishes a controlled Paused session and starts no player or sink. Its external observer
proves real WinRT publication and callback delivery; it does not prove audible host playback or physical controls.
The native handle diagnostic is a real process count: the recovery run recorded 634 before / 638 after twelve
additional create/close cycles, with zero registered sessions. Evidence is local under artifacts/desktop/phase4.

Final receipts, 8 November 2026:

- Desktop lane `desktop-20261108T064332Z`: PASS_LOCAL, compile/unit/provider-jvm all PASS; 68 suites, 437 tests, zero failed or skipped. Native/audio exclusions remain explicitly listed in its lane summary.
- `artifacts/desktop/phase4/nonce-package-acceptance-2.log`: Windows platform acceptance and focused components PASS; production distribution built and then confirmed up to date. The logged SMTC HRESULT 0x80070057 is the intentional invalid-HWND capability test, not a failure of the valid session.
- `artifacts/desktop/phase4/acceptance.json`: real observer/callbacks, stale-art fence, simultaneous cold starts, killed owner, malformed pipe, nonce handshake, retry receipt deduplication, Unicode forwarding and independent data-directory checks PASS. No audio or visible window started.
- `artifacts/desktop/phase4/package-audit.json`: production bridge SHA-256 a4a182c61c5c298f9ef05080b5b377ad0a498049236c4c17fb83e325c7efc5c2, matching built DLL; license and dependency pin match; canonical launcher XML present; acceptance harness, old fake SMTC and Discord classes absent from the production JAR.
- Python build-script compilation and staged `git diff --check` PASS. The unrelated Phase 12 PLAN edits remain unstaged (198 additions / one deletion); local handoff documents remain untracked.

The PR lane was not run for this desktop change. No physical media-key, Explorer restart, foreground/screen,
audible Native, powercfg-during-playback or real-worker-kill acceptance is claimed. Phase 4 stays open for those
held owner checks and the stage-level PR requirement; engineering implementation has no remaining per-subphase permission gate.

Unfinished acceptance remains actionable in [the desktop carryover checklist](unfinished-acceptance.md). Starting Phase 5 does not close these gates.

Phase 5 follow-up: custom caption Close now shares Window.onCloseRequest policy; it previously bypassed the close-to-tray setting. This source correction does not close the held 4.10 HWND/lifecycle acceptance. See [Phase 5 status](phase-5-status.md).
