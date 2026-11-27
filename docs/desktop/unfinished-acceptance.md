# Unfinished desktop acceptance

This is the carryover checklist when starting Phase 5 on 8 November 2026. **Implemented is not production accepted.**
Phase 4 source is committed as b010b54. Its automated receipts are in [Phase 4 status](phase-4-status.md).
Unticked acceptance checks below remain open regardless of later design changes or component-test passes.

| Gate | Required evidence to close it | Current restriction / next permitted work |
| --- | --- | --- |
| 4.1 Other apps' media keys | While Riff is running, physical Play/Pause still controls another selected media app. | Physical/interactive check held. No global VK_MEDIA registration is allowed in implementation. **Passed 27 November 2026 (owner):** with Riff paused and a browser video chosen in the overlay, Play/Pause paused the video, not Riff. |
| 4.3 Windows overlay | Actual Windows overlay shows the real host track, state, artwork and progressing/seeked timeline. | Screen check held. Separate-process controlled WinRT observer passed; that is narrower evidence. **Passed 27 November 2026 (owner):** the overlay showed Riff's title, artist, cover and moving time; its buttons worked. |
| 4.5 Real transports | Physical media keys, headset and overlay Play/Pause/Next/Previous/Stop/Seek each reach the host once and reflect acknowledged playback. | Screen/hardware/audible checks held. Fake-session routing is only component evidence. **Passed 27 November 2026 (owner):** keyboard Play/Pause, Next and Previous and the overlay's buttons each acted once. |
| 4.7 Fallback decision | One press causes one action with SMTC and, if needed, focused APPCOMMAND on actual keyboards. Retain fallback only if necessary. | Fallback defaults disabled; do not enable it for the owner without the physical test. **Passed 27 November 2026 (owner):** one press, one action with SMTC alone; the APPCOMMAND fallback stays off. |
| 4.9 Explorer recovery | Restart Explorer, confirm exactly one restored Riff icon, current tooltip/menu state, restore and Quit still work. | Explorer/screen check held; do not restart the owner's shell in background work. |
| 4.10 Window lifecycle | Default close exits; opt-in close hides the existing peer, preserves its HWND/session/playback, restores/foregrounds correctly, explicit Quit removes tray and worker. Include unavailable-tray case. | Visible-window check held. Settings and pure close-policy tests passed. |
| 4.12 Real playback power | powercfg /requests shows SystemRequired only during confirmed native playback, no DisplayRequired; pause/stop/worker kill/exit clear it. | Audible Native/worker-kill check held. Actual controlled handle request/cross-thread clear passed without audio. |
| Phase-level PR gate | Required full repository PR lane passes against the final source, separately from the desktop lane. | Open; Android PR lane was not rerun for Phase 4. Do not describe desktop-only receipts as this gate. |

Earlier carryover, not repaired by Phase 4 or design work:

- ~~**2.15 cold seek**~~ **Done 11 November (R1.11):** indexed seek on range-request streams, 4.4 to 4.9 s before, 0.7 to 1.2 s after, sample-exact. SABR streams still decode from the start. Hardware playback after a seek stays under the listening hold.
- **2.16 phase exit:** Native acceptance, queue-edit soak and owner listening checks remain open. Run only with the machine alone and the relevant hold lifted. Prior eight-hour reliability obligations are not replaced by a short component run.
- **Provider version:** live evidence recorded on InnerTubeX 0.7.2 does not establish behavior on the current 0.11.2 dependency. Re-run current-version live journeys when permitted; see the capability matrix.
- **Physical/device/screen matrix:** earlier visible-window, endpoint, listening, scaling, monitor and long reliability checks retain their own evidence requirements. No offscreen PNG proves a displayed frame rate, Snap behavior or actual audio.

Screen/interactive work requires the owner's explicit instruction to start screen tests. Audible Native work retains
its existing hold. Until then, continue source implementation, isolated component tests, offscreen rendering and
non-audible verification. Publishing, pushing and real-account writes retain their separate owner gates.
Phase 5 implementation, automated receipts and its open screen acceptance are tracked in [Phase 5 status](phase-5-status.md) and PLAN.md.

Phase 5 corrected one carryover defect in 4.10: the custom caption Close button previously bypassed close-to-tray and dispatched Quit directly. It now shares the native window close-policy callback. Explicit Quit remains separate. The real HWND/hide/restore/exit acceptance above is still open.

Phase 6 screens and everyday parity are tracked in [Phase 6 status](phase-6-status.md) and the [exhaustive parity register](parity-register.md). Native `episodeSpeedAcceptance` and `downloadPlaybackAcceptance`, final packaged screen/chooser journeys, production 100k Library/Encore timing acceptance with the machine alone, the full desktop lane and the full PR lane remain explicit gates. D9 exclusions and approved mood-photo destinations do not lift any screen/audio/publication/account gate.

Phase 7 implementation and scoped receipts are tracked in [Phase 7 status](phase-7-status.md). Hardware-presented entry ownership, lyrics/transport projection and single-credit SQLite history now have injected-memory component evidence; this does not close recorded-corpus timing, real playback/Windows metadata, owner listening, loopback correlation, full mixer JFR or the full PR gate. Schema-4 session migration and repeat-one presentation have their own restore checks. Both end-silence paths now have generated-PCM/memory-mixer/lease/settings evidence; recorded-corpus and audible acceptance remain held. Streaming/cache/original-audio and boost controls now have scoped unit/HTTP-engine/provider-selection/pinned-cache evidence. Live provider and real playback acceptance remain separate. Endpoint selection now has durable fixed/default choice, bounded enumeration, checkpointed worker switching and memory/protocol/pointer evidence. Native enumeration and physical switching/listening remain open; subsequent desktop-only broad verification passed.


Phase 8 source implementation (8.1–8.7), exact automated receipts and desktop adaptations are recorded in [Phase 8 status](phase-8-status.md). D4's lyrics destinations are approved. The shared panel/focus/gap renderer, timing popup and relative shortcuts, image selection/render/copy/save paths and source-first romanisation controls are implemented. Remaining Phase 8 acceptance is R04/visible-window and monitor/large-text inspection, an actual OS image paste and owned Save As/cancel journey, and real playback/source timing/listening. The screen/audio holds still apply. Memory clipboard, injected UI actions, SQLite, offscreen and two-song metadata receipts cannot close those gates. Final full desktop (643 tests), all nine PR gates, 172 offscreen images and rebuilt package audit pass locally. Earlier failed attempts are retained in the status ledger; final release/account/data gates remain separate.

## R2.11 source drift tooling (11 November 2026)

This step adds no screen, listening or account acceptance and makes no player capability change. Its initial watch list covers 35 single-file register pairs, not every hand-port; 112 ambiguous or nonspecific eligible register rows remain outside it. The report currently flags Android `DesignTokens.kt` (3 commits) and `RiffApp.kt` (2 commits) against desktop `ArtworkMath.kt`. These are source-review warnings, not reconciled ports or closed parity rows; keep their baselines until the corresponding source has actually been reviewed. Register later hand-ports with the Android commit read. Existing owner screen/listening gates above remain open: `nativeAudioTest`, `nativeBackgroundTest` and audio-endpoint acceptance tasks were deliberately not run for this tooling-only step.

Automated R2.11 checks pass: seven drift CLI tests, 16 focused lane tests, the 247-test quality-script suite and the full desktop lane (120 suites / 644 tests, zero failures/skips; compile and provider-jvm PASS). The lane remains `PASS_LOCAL` with the two source-drift warnings. Receipts are under `artifacts/quality/lanes/r2-11-desktop/`. No extra owner decision is needed to close R2.11; no existing acceptance gate is closed by these results.

## R2.1 / D7 chosen account route (12 November 2026)

[ADR-003](adr-003-account-session.md) records the owner's 12 November choice: keep sign-in mandatory and investigate **route (b), inside-Riff WebView2 sign-in**. D7 and the decision-record Task 9.1 are closed; no-sign-in was not accepted as a release fallback. D12/account parity remains required. This is a route choice, not proof of Google acceptance or implemented Music authentication.

The concrete SDK/loader or wrapper, runtime distribution, licenses and exact new download/update hosts need approval before being added. Visible-window/account compatibility checks retain the existing holds and require the owner's personal sign-in; no agent enters credentials. If Google refuses embedded login, report that outcome rather than bypassing it or silently switching routes. Candidate/identity/rotation verification, host/worker generation fencing and account-only media/attestation acceptance remain later work. D8 account writes remain separate. Phone transfer is unselected and no Android exporter or `app/` change is authorized.

Focused existing DPAPI/isolation and stale-account checks passed (2 tests, zero failures/skips; `artifacts/desktop/r2-1-focused.log`). Full offline desktop lane PASS_LOCAL: compile/unit/provider-jvm PASS, 120 suites / 644 tests, zero failures/skips, no flake rerun; the existing two source-drift warnings remain advisory. Receipts are at `artifacts/quality/lanes/r2-1-desktop/`. No runtime capability or parity status changed; capability matrix and parity rows remain unchanged. No login, export/import of credentials, real account call, password/token entry, app window, `nativeAudioTest`, `nativeBackgroundTest` or audio-endpoint acceptance task ran. The existing screen/listening/account holds remain in force.

The 12 November update records the owner decision only; executable code is unchanged and the automated receipts above remain dated 11 November. WebView2 investigation/deployment approval and live acceptance are still pending.

## R2.8 Android backup import (12 November 2026)

**Implemented, real-file check pending.** [Import status](backup-import-status.md) records the contract and automated receipts. Owner check: **import a real backup from the owner's phone**, compare per-owner supported counts/settings and import again to confirm no duplicates. Check the actual owned file picker and preview/deferred/result text only when the screen hold is explicitly lifted. PLAN 9.7's implementation box is checked; its real-file verification remains open here.

The owner chose to show Android hidden / Not interested items as **not imported yet**, rather than add desktop hidden-item storage in this step. Never-play is now supported by R2.13, and named phone playlists/songs by R2.18; only hidden items retain that deferral. Existing settings, pins and searches are preserved at their desktop capacity; history retention is not shortened and old lifetime totals are not rebuilt away. Android phone-local audio is unavailable metadata until actual Windows files are added; imported downloads are metadata-only paused entries. Heard milliseconds remain unknown; Encore labels estimates only after Android's six-hour grace because this export lacks measured listening time. Account data stays in an isolated Android-digest scope unless an association has been verified; it is never silently adopted by guest or an OAuth channel.

No login, credentials, account writes, app window, `nativeAudioTest`, `nativeBackgroundTest` or audio-endpoint acceptance task is used. Existing audio/screen/account holds remain, and export is still Step 4. No additional owner decision is pending for the implemented import mapping.

## R2.9 Desktop backup export (12 November 2026)

Implementation and automated receipts: [export status](backup-export-status.md). **Restore a desktop export on an Android debug build, if the owner agrees.** This is a portable schema-1 subset: compare included records/settings, with no claim that measured listening time, Windows paths/audio, device-only playlists or unlinked native account data travel; representable named owner playlists are included by R2.18. The owner should preserve the original phone backup for deferred hidden records and unrepresentable device/account data.

**Owner screen check:** the actual Save dialog (cancel and overwrite), result counts and skipped messages, only when the screen hold is lifted. No window, sign-in, credentials, account writes or speaker output was used. Existing nativeAudioTest/nativeBackgroundTest/audio-endpoint acceptance holds remain; export needs no listening check. No additional product decision is pending.

## R1.13 — R2.10 audio and lyrics audit holds (12 November 2026)

[Source audit](audio-lyrics-source-audit-2026-11-12.md): R2.10 closes source review, not listening. Keep nativeAudioTest, nativeBackgroundTest and endpoint-opening acceptance held. Recorded Automix/echo/beat/silence pairs, actual lyric timing, queue/eight-hour soak, physical endpoint switching/OEM effects, full-mixer JFR and aligned plain-versus-blend loopback at the unchanged 0.65 threshold remain owner acceptance. R1.12 separately retains actual window/clipboard/chooser/large-text inspection.

R2.29 all-silence, R2.30 transition eligibility/analysis integration and R2.31 downloaded-lyrics/cache lifecycle are named implementation work in the audit, not merely listening checks. Existing R2.21/R2.14/R2.25/R2.27/R3.2/R3.4 remain their own tasks. Owner chose fresh six-second fades (preserve saved/legacy values), a separate all-silence task, and continued classical end-silence protection. Owner also chose Android repeat-one/short-track/all-sleep transition rules for R2.30; no mixer eligibility is changed in this audit. No new decision is pending for those choices. No app window, native endpoint, speaker output, account or new host/library was used.

## R2.12 / PLAN 12.8 — selection

**Owner screen check:** In Library, albums, playlists (including two copies of one song), search and Encore → Listening history, inspect the check gutter and glass popup at narrow/wide sizes, large text and multiple DPI settings. Use Ctrl-click, Shift-click, Ctrl+A, Shift+arrows, Space and Escape; verify tap order after sorting, keyboard access to all four actions, local playlist choice, skip notices and clearing when leaving/changing account. Headless keyboard tests and gallery images are narrower evidence. See [selection status](selection-status.md).

No new listening check or decision is required for selection. Existing `nativeAudioTest`, `nativeBackgroundTest` and endpoint-opening acceptance remain held and were not run. Account playlist writes stay hidden until Step 20 and D8; Never play stays hidden until Step 7. Neither later step was started.

## R2.13 / PLAN 12.7 — Never play

- **Native / listening hold:** a blocked song next in line during a blend. Confirm the prepared next deck cannot be heard, blocking the presented incoming song skips now, and stop/repeat/direct-once behavior is correct through real output. Memory decoder/output and host/protocol checks cannot close this gate. `nativeAudioTest`, `nativeBackgroundTest` and endpoint-opening acceptance remain held and were not run.
- **Owner screen check:** song/player menus and Play again labels, selection Never play and skipped/capacity notices, Settings → Library → Not interested and Undo, narrow/wide/large-text/DPI views. Inspect current-account list switching once the account UI exists. No window was opened by this step.
- **Account-write hold:** Android’s 9 November song feedback/undo is intentionally deferred to Step 20 / D8. Local rule changes and backup import/export send nothing to YouTube Music. No new owner decision is needed for this local implementation.

Receipts and adaptations: [Never play status](never-play-status.md). Earlier Step 6 references to Never play being hidden describe that step’s state; R2.13 now wires the action.

## R2.24 / PLAN 12.18 — About this song

**Owner screen check:** open About this song from a current-song and another song's menu; inspect Background alongside Queue/Lyrics at narrow/wide sizes, large text and DPI. Confirm readable plain text, MusicBrainz attribution and links, preferred-language article and labelled English fallback, no-article, ambiguous, unavailable and Retry states. Follow source links in the actual default browser only when the screen hold is lifted. Headless rendering and fake HTTP checks do not claim live service availability or actual browser acceptance.

No listening or new product decision is needed. Existing `nativeAudioTest`, `nativeBackgroundTest` and endpoint-opening acceptance remain held and were not run. No account, credentials, real-account writes, speaker output or app window is used. Evidence: [background status](song-background-status.md).

## R2.14 / PLAN 12.4 — lyric translations and source choice

**Owner screen check:** open a real translated song in the inspector and full lyrics view. Cycle Off → preferred/other languages → Off, with Original and Both romanization; inspect original/translation/romanization order, whole-line translation lighting, overlapping lines, scrolling, blur, narrow/wide windows, large text/DPI and restarting with translation display enabled. Inspect the source picker, keyboard navigation past disabled No match entries, keeping displayed lyrics while a provider runs, fallback notes and explicit source-page links. Change songs and return, then change account when the account UI exists. The compact inline lyric surface retains its existing two-line presentation. Headless fixtures do not prove live provider coverage, actual browser/clipboard behavior or audible synchronization.

No new listening check or decision is needed for this step. Existing R04/R1.12/R1.13 timing/screen/listening holds, `nativeAudioTest`, `nativeBackgroundTest` and endpoint-opening acceptance remain held and were not run. R2.31 still owns downloaded-lyrics/cache-expiry lifecycle and is not called complete. Receipts: [translation/source status](lyrics-translations-status.md).

## R2.16 / PLAN 12.5 — search by lyrics

**Owner screen check:** Search → Lyrics using a phrase from an existing complete download with saved original lyrics. Inspect highlighted original text, two-line excerpts, minimum/no-match messages, keyboard and double-click play/selection, narrow/wide sizes, large text and DPI. Remove a download and change owner when that UI is available; old hits must disappear. Returning to Catalog clears the remembered phrase. Headless fixture rendering does not replace these checks. Missing saved lyrics correctly yield no hit; durable downloaded-lyrics retention remains R2.31.

No new product decision or listening check is required. Existing `nativeAudioTest`, `nativeBackgroundTest`, endpoint-opening acceptance and all speaker/screen/account holds remain pending and were not run. No app window, sign-in, credentials, account writes or new host/library was used. See [search status](lyrics-search-status.md).

## R2.15 / PLAN 12.6 — sharing and most replayed

**Owner screen check:** from a public song's row and full-player menu, copy both link forms and paste into another app. Confirm the title/artist/address and success notice; local files offer no links. Inspect narrow/wide, large text, DPI and keyboard navigation. Fake clipboard/offscreen checks do not replace real clipboard acceptance. Existing nativeAudioTest, nativeBackgroundTest, endpoint and listening holds remain; no new decision is needed for these two public-data features. Inspect the most-replayed pill and thin mark in dock/full player, Ctrl+Alt+R, unknown/local/live states, long titles, large text/DPI and switching songs/accounts while a request runs. Verify the actual Windows offline-link check when available. Live service availability and heard jump timing remain owner checks; fakes do not prove them. Implementation and receipts: [status](sharing-replay-status.md).

## R2.18 / PLAN 12.9 — playlist import

**Owner screen check:** Library → Import playlist with a real Spotify CSV/account-data JSON and M3U/M3U8 containing readable Windows audio paths. Inspect the picker, OS drop, multiple-list chooser, found/to-choose/not-found preview, retry/leave-out/name/save controls, repeated-song order, keyboard and narrow/wide/large-text/DPI. Close/reopen a preview and verify the saved local playlist. URL/non-audio M3U entries must fail without being opened. Optional phone-backup import/export verification now includes named phone playlists; existing owner mapping limits still apply.

Account copy is hidden, implemented/tested with fakes only, and waits for Steps 15 and 20 plus D8; no account write was made. Existing nativeAudioTest, nativeBackgroundTest, endpoint-opening acceptance and all screen/listening holds remain; no speaker audio or app window was opened. No new product decision is needed for this step. See [status](playlist-import-status.md).

## R2.17 / Step 13 — scrobbling owner acceptance (13 November 2026)

- **Owner screen/account check:** connect a real ListenBrainz account and see one scrobble after enough listening; confirm once per repeat, separate now-playing/local-file opt-ins, pause/seek behavior, history-off and disconnect removal. No real token/account was used by the agent.
- **Optional Last.fm:** owner supplies registered build key/secret, rebuilds and authorizes in the system browser; verify a scrobble, now-playing and reconnect. Without both properties the service remains hidden. No new product decision is needed for this step.
- **Owner screen check:** narrow/wide/DPI, keyboard, masked token entry and disconnect popup on the real window. Twelve headless gallery renders are supplementary, not physical acceptance.
- **Future explicit account-data erasure:** call DesktopScrobbling.clearOwner if such a feature is added. Android AccountScreen has no erasure action; Step 16 sign-out retains local history/outboxes. The previous Step 16 requirement was incorrect.
- NativeAudioTest, nativeBackgroundTest, endpoint acceptance and audible checks remain held; none was run for this step.

## R2.19 / Step 14 — AutoEq owner acceptance

**Hear a profile:** search for the listener's headphones on Manual, inspect measurer/rig and fit error, apply and compare Revert. Try a real ParametricEQ/GraphicEQ file, cancelled/invalid pick, actual keyboard, narrow/wide and DPI. Dynamic must have no headphone hint. Headless DSP/gallery tests are not listening or physical screen acceptance. nativeAudioTest, nativeBackgroundTest and canonicalEqualizerAcceptance remain held; the latter opens the audio endpoint even while muted.

## R2.2 / Step 15 — Music session-store acceptance

After Step 16 and the separately approved browser integration, the owner signs in, restarts, sees the same account, then signs out and verifies a subsequent restart stays signed out. Check refusal/offline/corruption reconnect wording with the original account's local data retained. No real sign-in/window was used for store verification. Browser user-data cleanup is a Step 16 requirement, worker delivery is Step 19; neither is proved by fake store tests. D8 now permits account-write features with fake-provider tests, while each real-account write remains individually held.

## R2.3 account screen and approved WebView2 integration

**Owner screen check:** sign in from the account screen; verify Google compatibility, profile, change-account, Cancel/Continue, reconnect banner, narrow/wide/DPI/keyboard, confirm/cancel sign-out and signed-out restart. No unattended window, credential entry or account write. Existing Runtime only; no Runtime installation. Audio/nativeBackground/endpoint checks remain held. See [status](account-screen-status.md).

## R2.4 personalised feeds

**Owner screen check:** Home matches the phone. Compare signed-in Home and Podcasts, switch owners and sign out, inspect cached-page wording and reconnect/anonymous recovery at narrow/wide sizes, DPI and keyboard. No real account or browser window was used. Existing listening/native endpoint holds remain. [Implementation and receipts](signed-in-feeds-status.md).

## R2.5 read-only account library

**Owner screen check:** the library matches the phone. Compare playlists, Liked songs, albums and artists; Account/local filters, cached-first/reconnect/partial-progress states, sign-out/switch/restart, private collection opening, narrow/wide, DPI and keyboard. Account-only playback remains Step 19 and requires the listening hold lifted for its real check; no audio endpoint task was run. No real account read/write or window was used. [Status](account-library-status.md).


## R2.6 signed-in streams

**Owner listening/account check:** play an account-only upload and Premium-only track; compare source/quality, restart/resume, expiry/reconnect, sign-out and account switching. No automated real sign-in, account request or sound. nativeBackgroundTest, nativeAudioTest and every audio-endpoint acceptance task remain held. Full Android attestation-backend/runtime equivalence is an explicit source audit, not proved by fake credentials. [Status](signed-in-streams-status.md).

## R2.7 account writes

**Owner real-account check:** one owner-approved like and unlike on the real account, with specific approval for each write at that time. Any real playlist add/create/copy likewise needs its own approval; no agent test wrote to an account. **Owner screen check:** correct account/target in menus, dock/Ctrl+L, optimistic rollback notices, single/selection account picker, device source picker, copy confirmation every time, cancel/restart/resume and unknown-create existing-target recovery; narrow/wide/DPI/keyboard. nativeAudioTest/nativeBackgroundTest/endpoint/listening holds remain. Separate NotInterested feedback/dislike/Undo and mixed source audits are named follow-up implementation, not a completed R2.7 feature. [Status](account-writes-status.md).


## R2.23 · Encore mixes — owner screen check

Inspect “Made from your listening” below speed dial on Home at narrow/wide sizes, large text and multiple DPI settings. Check horizontal scrolling, keyboard activation, four-cover artwork, sparse-history hiding and the normal queue order when playing a card. Verify returning to Home across a day/part-of-day/time-zone change, account switching, history clearing and Never play changes. Automated store/cache/offscreen checks are recorded in [mix status](encore-mixes-status.md); they do not replace real-window acceptance. No listening was performed. Existing nativeAudioTest/nativeBackgroundTest and endpoint/listening holds remain. No new owner decision is needed for this feature.


## R2.26 · Tagged M4A export — owner screen / external-player check

**Open an export in another player.** Inspect title, artist, album, cover and optional plain lyrics for an AAC copy and an explicitly approved Opus/Vorbis conversion. Playback/listening still waits for the owner to lift that hold. **Owner screen check:** downloaded-song menu, explicit quality-loss warning, default-off lyrics option, Windows Save picker/cancel, existing-file Replace confirmation, progress/Cancel/error/success and large text/DPI. No agent opened a dialog/player or audio endpoint. Existing nativeAudioTest/nativeBackgroundTest and endpoint/listening acceptance remain held. [Implementation and automated evidence](m4a-export-status.md).


## R2.28 · Blend by QR — owner phone and screen check

**A code made on the phone gives the same list on the PC.** Compare both directions with the same ranked inputs, including the shared-song count; Never play remains enforced for local playback. **Owner screen check:** Library entry, privacy preview, full black-on-white code/quiet zone, Windows clipboard bitmap and image-file drops, Ctrl+V, error/own-code/newer-version states, looking-up counter, close/reopen/late names, local save and playback after editing the playlist; narrow/wide/large text/DPI. A copied local bitmap or one dropped PNG/JPEG/BMP/GIF is supported; text/URLs, lazy non-raster clipboard producers and oversized images are refused. No webcam or agent real-phone read. Existing listening/nativeAudioTest/nativeBackgroundTest/endpoint acceptance holds remain. [Automated source and interoperability fixtures](blend-qr-status.md).


## R2.25 · DJ queue order — owner screen / listening check

**Owner screen check:** Queue DJ order entry with at least two upcoming songs; Steady, Build up, Wind down, persisted mode, actual coverage, unknown-tempo/pinned rows, preview/Apply and notice Undo. Check stale preview after advancing/editing the queue, Stop/close during analysis, playback pause/resume yielding and narrow/wide/large-text/DPI/keyboard. **Owner listening check:** hear ordered real sets after lifting R1.13; licensed-reference recording key accuracy, real queue coverage and actual-machine analysis cost remain distinct from the 24-key synthetic fixture score. Analysis never acquires streams; only local files and completed leased downloads. Existing nativeAudioTest/nativeBackgroundTest and endpoint/recorded/soak acceptance holds remain; no endpoint or speaker output was used here. No model/host/library decision is needed. [Implementation and evidence](dj-order-status.md).


## R2.21 · Output reconnect / mute — R1.13 owner session

**When to execute R1.13:** after this headless Step 25 build is ready, when the owner can give the laptop an uninterrupted listening/hardware session, before Steps 26–28 unless separately authorized and before audible/native release acceptance. The 14 November authorization waives only Step 25's start prerequisite; it does not close R1.13, permit an agent window/sound test or replace the existing baseline native lane, queue-edit soak, transitions, lyric timing, downloads and episode-speed evidence. Long reliability/soak obligations remain separate.

**Owner hardware/listening check:** first confirm both Sound switches default off and device loss stays paused. Enable reconnect; unplug/replug USB and Bluetooth headsets: same endpoint within ten minutes resumes once, another endpoint or late return does not, and manual play/pause or account change cancels. Enable Pause on mute: the selected Windows endpoint's master mute/zero pauses, unmute resumes even after ten minutes unless canceled. Check manual pause/play, new track/queue, sleep, account change and Windows-reported communications interruptions; Riff's stream fades, quiet PCM and a quiet song must not trigger the switch. Observe default-output changes, unavailable devices, retry after monitoring failure and callback cleanup on disable/output change/quit. This is endpoint master volume, not another app's session slider; Riff never changes the Windows master volume or ducking preference. **Owner screen check:** both controls/help text, keyboard, narrow/wide/large text/DPI and backup preview/import/export. Headless fakes/ABI probe do not prove real COM notification timing or physical driver behavior. nativeAudioTest, nativeBackgroundTest, endpoint acceptance, real Windows mixer interaction and app windows remain held. [Implementation and receipts](output-resume-status.md).


## R2.20 · Pitch — R1.13 shifted-blend listening

The owner authorized Step 26 headlessly after Step 25's commit on 14 November. R1.13 should be the next available supervised listening/hardware session; Step 26's exception does not waive Steps 27–28. **Owner listening/native check:** songs at −6/0/+6 with several speeds, seek/reset/track changes and an actual shifted blend on real USB/Bluetooth/speaker output; check quality, continuity, duration, episodes/live remaining at their own pitch, booster/normalizer/Smart/Automix interaction and restart reset. **Owner screen check:** speed panel/popup, stepper limits and Reset, unsupported-track explanations, keyboard, DPI/large text/narrow layouts. No window, speaker, endpoint acceptance, nativeAudioTest or nativeBackgroundTest is run headlessly. Mathematical tones and a real native blend into memory prove processing/ownership, not listening quality or driver behavior. [Status and receipts](pitch-status.md).


## R1.13 · Muted native run failed, 14 November 2026

Owner nativeBackgroundTest: 29/32 pass, three fail. The compressed-gapless case passes alone and is the documented flake. Producer-start and partial-batch cases repeat alone. After three unsuccessful repair approaches, all speculative engine/test changes were removed; the first-start/order observations have no accepted root-cause fix. [Diagnostic report and preserved evidence](r1-13-native-diagnostic-2026-11-14.md). **Follow-up after owner output change:** all three isolated checks and full nativeBackgroundTest **32/32 pass**, zero failures/errors/skips, on the selected output. Both hardware checks also pass with the original DLL; its known gapless flake passes its isolated retry. No engine code or thresholds changed. The previous output/configuration issue remains unexplained; next are the supervised listening and remaining R1.13 checks. No system service/driver change, real app window or audible test has been run by the agent. R1.13, long soak, recorded/loopback/JFR/listening and Steps 27–28's prerequisites remain open. Existing component, decode-only and desktop-lane passes do not replace this native gate.

## R1.13 · Google Bluetooth startup remains open, 14 November 2026

[Latest diagnosis and receipts](bluetooth-speaker-seek-status.md) supersede the prior unnamed-output scope above. Successful current default tests explicitly use Realtek: **33 muted native tests pass**, including six immediate/delayed seeks. Exact Google Bluetooth fails initial playback before any seek, also in the owner-approved single local-recording diagnostic at 2% gain / at most five seconds. Three native compatibility trials failed and were removed. No production fix is claimed. The gapless test's premature buffering completion is corrected; its historical flaky-test exception is retired. Final desktop lane: **1055 tests / 210 suites PASS_LOCAL**, zero failures/skips.

**Owner action recommended:** close Riff fully and report when closed, so the next muted fixed-Bluetooth startup comparison can isolate a concurrently running Riff client. No further audible test is authorized by the single-test permission. No system service/driver change or app-window automation occurred. R1.13, Steps 27–28's prerequisites, supervised listening/headset/mixer/communications, queue-edit/long reliability, recorded/loopback/JFR and remaining screen acceptance stay open.

## R1.13 · Closed-app Bluetooth comparison, 14 November 2026

The owner closed Riff. Two fresh exact-Google-speaker muted tests yielded **one pass / one failure**, zero errors/skips: all six immediate/delayed seeks passed once, but the repeat failed initial startup before seek. The native DLL lock was gone. Closing Riff does not reliably fix the intermittent startup failure; no concurrency/driver root cause is established. No code, binary, device setting, window or audible rerun was used. [Receipts](bluetooth-speaker-seek-status.md#owner-closed-app-comparison--14-november-2026). **Next owner action recommended:** disconnect/reconnect the Bluetooth speaker in Windows, leave Riff closed and report ready for a muted comparison. This supersedes the close-app request above. R1.13, listening/long-soak obligations and Steps 27–28 remain open.

## R1.13 · Reconnected Bluetooth muted tests pass, 14 November 2026

After the owner reconnected the speaker and left Riff closed, two fresh muted tests on the exact Google Bluetooth endpoint pass: **two tests / 12 seeks, zero failures/errors/skips**. Production source/DLL are unchanged and no permanent fix or root cause is established. [Evidence](bluetooth-speaker-seek-status.md). **Next owner screen/listening check:** reopen Riff, select the Google speaker explicitly, play and seek forward/backward, then report whether the warning returns. This supersedes the reconnect request above. No agent window/sound/account operation occurred; R1.13, the remaining listening/recorded/soak gates and Steps 27–28 remain open.

## R1.13 · Owner Bluetooth playback check passed, 14 November 2026

The owner reports the warning is absent and playback is working fine after the requested reconnect and app playback/seek check. That specific check is **passed**, superseding the app-check request immediately above. No duration, detailed hardware/mute/communications matrix, loopback/JFR/recorded evidence or long soak is inferred. The intermittent startup root cause is unconfirmed and no production repair was retained. [Evidence and scope](bluetooth-speaker-seek-status.md). R1.13/Task 2.16 and Steps 27–28's prerequisites remain open for their other gates. Documentation-only confirmation; no new automated tests, agent sound, window or account operations.

## R2.22 · Visualizer owner acceptance

The owner authorized Steps 27–28 headlessly while R1.13 stays held (14 November 2026). **Owner screen check:** Show/Hide visualizer in Now Playing and the Appearance preference, live mixed-audio bars, still reduced-motion picture, hiding/minimizing/route changes, keyboard, narrow/wide and DPI/large text. **Owner listening check:** no sound change/dropout with bars shown/hidden during real transitions. In-memory PCM identity and component allocation counters do not replace audible/JFR/full-mixer acceptance. No app window, audio endpoint, nativeAudioTest/nativeBackgroundTest or speaker output was used for this feature. R1.13 remains open. [Implementation and receipts](visualizer-status.md).

## R2.27 · Sing owner acceptance held

Implementation and headless checks are complete; three Sing parity rows are adapted. Owner approved bundling the exact Android model and chose preparation ahead after the full instrumental measurement. Both full-song benchmarks, exact DSP/native-memory-output comparisons, integrated source/account/cancel/clear tests and desktop lane are recorded in [Sing status](sing-status.md).

**Owner screen/listening checks:** after R1.13, hear vocal-removal quality on real vocal music; switch original ↔ Sing, seek and use speed/pitch, including transitions and missing/damaged cache fallback. Check Now Playing/Settings panel, progress/stop/retry/confirmed clear, keyboard focus/Escape, DPI and large text. Confirm real completed-download and fully cached stream behavior (incomplete streams must stay loading), private-account departure cleanup with owner-controlled sign-in, low-space LRU and installer footprint. No real account test or account write was performed. nativeAudioTest, nativeBackgroundTest and endpoint acceptance/recording/soak remain held; memory output does not replace them. No decision remains pending for bundling/delivery policy.

## R2.29 · All-silence owner acceptance held

Implementation and headless checks are recorded in [all-silence status](all-silence-status.md). Owner started the follow-up after the numbered steps on 14 November, retaining the screen/audio holds. **Owner listening/screen:** Settings → Playback → All silence, default off; enable on music with quiet passages and episodes, including classical (this opt-in is separate from protected end-silence). Hear retained edges/fades and cuts; test lyrics/content jumps, seeking into quiet, toggle/pause/restart, different speeds/pitch/Sing, plain/Smart transitions, repeat and sleep. Confirm displayed duration stays original and Encore/scrobble heard time excludes omitted audio. Check narrow/large-text/DPI/keyboard and a real phone backup. nativeAudioTest/nativeBackgroundTest, endpoints, recorded timing/JFR/loopback/soak and R1.13 remain held; memory PCM/oracle evidence does not replace them. No new owner decision, host/library, account operation or native edit.

## R2.30 · Transition eligibility and acquired analysis

**Native metadata approval resolved:** the owner approved the exact two-line tag-reader extension. Actual tagged-file/probe/mixer album-order checks and missing-tag refresh preservation pass headlessly, with no output. [Decision and receipts](transition-native-metadata-proposal.md), [implementation ledger](transition-integration-status.md). No product/native decision remains; final lane/local commit are recorded in the ledger.

**Owner screen/listening checks still held:** R1.13; hear eligible Plain/Smart/Automix and album-in-order/classical behavior, short/late-seek bypass, repeat-one/sleep cancellation edges, mode/length edits mid-blend and downloaded/cached transitions. Check real lyric/presentation/history continuity. Native audio/background/endpoint tasks, loopback/recorded timing, full-mixer JFR and soak remain separate. The decode-only sparse probe and memory-output/component-allocation tests do not replace them. No new product decision, host, library or account operation is proposed.

## Supervised R1.13 session started · 14 November 2026

Owner selected Realtek in Windows and confirmed Riff closed. The current [session ledger](r1-13-listening-session-2026-11-14.md) records the fresh baseline: 30/33 initially, three failures reproduced alone, obsolete short-track fixtures corrected after R2.30, and final **33/33 muted native tests pass** with zero failures/errors/skips. A failed intermediate stalled-decode batch and its passing isolated diagnostic are preserved; the injected stall watchdog is ordered outside the unchanged consumer assertion deadline. No production audio code, Windows output setting or app window was changed by the agent. The listening matrix is pending owner observations; loopback/recorded/JFR, queue-edit and eight-hour evidence remain open. Later owner authorizations allowed headless Steps 27–30; historical prerequisite notes above do not undo those authorizations.

Current R1.13 baseline verification: final desktop lane **PASS_LOCAL, 1,147 tests / 229 suites**, zero failures/skips; compile/provider-jvm pass. This test-only checkpoint closes no listening or phase-exit gate. See [session ledger](r1-13-listening-session-2026-11-14.md).

## R1.13 owner listening: intermittent seek restart deferred · 14 November 2026

Owner reports Realtek playback is fine, but seek-bar clicks intermittently restart the song instead of seeking; behavior varies by song/attempt. Root cause is unconfirmed. **Owner explicitly defers investigation/repair.** Track this as a failed/deferred seek check, not accepted behavior; do not mark the combined basic-playback/seek row or R1.13 complete. [Observation and ongoing listening matrix](r1-13-listening-session-2026-11-14.md). Continue independent listening checks; use natural song endings for transition checks. Documentation-only observation, no new automated test or production change.

R1.13 listening follow-up: owner reports the instructed six-second Plain crossfade between the two supplied local recordings works. That scoped transition check passes; no-fade/gapless, Smart/Automix and the other session rows remain pending, and the intermittent seek restart remains deferred. [Current session](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports the instructed Smart natural handoff on the same local pair works. Smart listening passes within that scope; Automix, mid-overlap changes and other unobserved rows remain pending. No internal analysis/fallback path is inferred from hearing alone. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports the instructed Automix natural handoff works. Plain, Smart and Automix have scoped listening passes on the supplied pair. Mid-overlap edits, no-fade comparison and other unobserved rows remain pending; internal analysis/fallback paths and album gapless behavior are not inferred. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports the normal handoff works with transitions and repeat off. That scoped no-transition check passes; sample-contiguous album gapless acceptance still needs suitable material. Repeat/sleep suppression and the remaining session rows are unobserved. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports Repeat One works with Crossfade enabled and another song queued, repeating the same song without a blend into the queued song. That suppression check passes; sleep behavior and mid-overlap cancellation remain pending. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports the “This song” sleep timer works with repeat off, Crossfade enabled and another song queued: playback stops at the current song’s end without a next-song blend/start. This scoped check passes; other sleep modes and mid-overlap cancellation remain pending. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 mid-overlap sleep check **not passed**: owner reports disrupted overlap followed by absent crossfades despite toggling Crossfade off/on. A still-active sleep timer intentionally suppresses all crossfades; timer-Off state was not confirmed. Await explicit timer cancellation / Off / fresh two-song queue comparison before assigning a restoration defect. Smooth cancellation remains unaccepted regardless of that comparison. [Report and requested isolation](r1-13-listening-session-2026-11-14.md). No production repair is claimed.

R1.13 timer-Off comparison: owner confirms crossfade returns after explicitly cancelling the sleep timer, confirming Off and restarting the same two-song queue. Restoration passes within that sequence; a persistent restoration defect is not reproduced. The earlier continuing suppression is consistent with the active sleep policy. Smooth cancellation of the original overlap remains unresolved; it is not retroactively marked passed. [Current observations](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports switching from six-second Crossfade to Smart during the overlap works with sleep/repeat off, preserving a smooth current handoff without restart/cut. That scoped mode-change check passes; mid-overlap length changes and sleep-cancellation quality remain unaccepted. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports the six-to-twelve-second length change during an overlap works, preserving the current transition smoothly. Current-overlap stability passes; measured/later-transition duration is not separately confirmed, and the earlier sleep-cancellation quality report remains unresolved. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner confirms adding/reordering/removing upcoming songs during playback and pressing Next/Previous once each works, with sleep/repeat off. These scoped queue-edit/navigation scenarios pass; Repeat All and the 30-minute queue-edit soak are not inferred. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports EQ preset selection and off/on switching during playback works, with the instructed audible change and no crackle/stop/restart. That scoped EQ check passes; other DSP controls and unobserved presets/profiles remain pending. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports the 0.75× → 1.25× → 1× speed check passed, with the instructed roughly preserved musical pitch and no crackle/unexpected pause/restart. That scoped speed check passes; measured accuracy, seeking and other DSP checks are not inferred. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports +2 / −2 / reset-to-0 pitch changes at 1× speed passed, with the instructed pitch change at unchanged tempo and no crackle/pause/restart. That scoped pitch check passes; measured accuracy, seeking and shifted blends remain separate. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 boost check **not passed**: owner reports no audible volume effect. Silent decode/production-DSP measurement on the supplied local recording shows the gain stage changes RMS; this does not establish the running app or audible output. Six existing headless host/DSP focused tests pass (zero failures/errors/skips); the owner comparison at lower Riff volume is pending. No speculative engine repair or listening pass. [Report and receipts](r1-13-listening-session-2026-11-14.md).

R1.13 boost comparison follow-up: owner confirms boost works at lower Riff volume in the instructed approximately 25%-player-volume / 150%-boost comparison. Audible gain works within that scope; the earlier high-volume inaudibility is not independently diagnosed, and the displayed amount staying set was not separately confirmed. Limiter/headroom is a possible explanation rather than a proven live-app cause. No production repair was made. [Session observations and silent receipts](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports local-recording Normalize provider volume off/on switching works, keeping the local level unchanged without crackle/pause/restart. This local path passes; known-provider attenuation is not tested. Silence skipping needs suitable quiet content. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports Skip end silence works on Tiger King’s production-verified 1350 ms quiet tail into Aperture, with transitions/repeat/sleep/all-silence skipping off. That scoped end-silence check passes; Skip all silence and other-song/classical behavior remain unobserved. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 listening follow-up: owner reports the independent Skip all silence quiet-tail check passed on Tiger King → Aperture with end-silence skipping/transitions/sleep/repeat off. Tail shortening passes within this scope; long internal quiet sections remain unobserved. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 Sing remains **unobserved**: screenshot shows Loading; the current saved queue identifies Bad Habits as a guest YouTube/provider source, not the instructed local Aperture file. A complete local file is the next controlled check; no local-readiness bug or preparation pass is established. Current source inspection does not retroactively establish earlier source identities. Earlier owner listening reports retain their stated setup but cannot independently certify local/provider parity or exact quiet-tail timing. [Source identification and next action](r1-13-listening-session-2026-11-14.md).

R1.13 Sing readiness follow-up: owner reports the instructed local-file playback / reopen-Sing check works, making preparation available. Local readiness passes in that scope; preparation completion and audible Original/instrumental comparison remain pending. The earlier streamed-source loading message is not a local-file defect. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 Sing listening follow-up: owner reports preparation to Instrumental ready, original playback availability during preparation, and vocal-section Remove vocals off/on comparison work with the instructed noticeably reduced vocals and no stop/restart. This scoped preparation/comparison passes; combined speed/pitch switching is pending and seeking remains deferred. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 Sing combined-control follow-up: owner reports 1.25× / +2 pitch with Remove vocals off/on and subsequent resets works, keeping roughly the same song position without restart/freeze/crackle. That scoped interaction passes; seeking remains deferred and sample-exact alignment is not inferred. Physical controls remain pending. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 physical-controls follow-up: owner reports keyboard Play/Pause, Next and Previous work with Riff unfocused and one action per press. That keyboard check passes; headset controls, Stop/overlay seek, another app’s session routing and Windows metadata/lyrics remain unobserved. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 Windows media-card follow-up: owner reports title/artist/artwork match playback, pause/resume state updates and Next metadata updates work. Those scoped display checks pass; lyric timing, exact timeline behavior, headset controls and unrelated OS integration remain unobserved. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 mute opt-out follow-up: owner reports Windows mute/unmute works with both route options off, retaining playback progress and returning sound at the later position without restart. That scoped opted-out check passes; enabled behavior, manual-pause override, first-run defaults and reconnect remain unobserved. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 enabled-mute follow-up: owner reports Pause on mute works independently with reconnect disabled, pausing on Windows mute and resuming near the same place on unmute without restart/skip-ahead. That scoped check passes; manual transport override and reconnect remain pending. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 manual mute-override follow-up: owner reports manual Play then Pause while Windows remains muted cancels automatic resume, leaving playback paused on unmute; later explicit Play works. That scoped cancellation/recovery sequence passes; reconnect and other cancellation triggers remain unobserved. [Session ledger](r1-13-listening-session-2026-11-14.md).

R1.13 owner clarification: the earlier mid-overlap two-song sleep timer stopped the overlap smoothly. Cancellation quality passes in that scoped observation; Sleep Off restoration already passed. **Google speaker check fails:** “IllegalStateException: Audio engine closed” persists after waiting ten seconds and manual Play; headphone playback works separately. A headless regression reproduces exhausted-auto-retry / manual-Play recovery failure; a fix is in progress, not yet fully validated/committed/accepted. Owner requests finishing manual checks before further implementation. Speaker startup, pause/resume and transitions need retest; do not infer a native root cause or accept them from headphones. [Session ledger](r1-13-listening-session-2026-11-14.md).

## R1.13 manual session blocked; recovery correction · 14 November 2026

Owner reports no song plays before headphone reconnect opt-out could be checked, then reports a class-error dialog preventing normal close. Only the positively identified development Riff main process and its owned audio worker were force-closed and verified gone. Reconnect opt-out is **blocked**, not passed. Headless [recovery correction](audio-recovery-retry-status.md) passes 31 focused tests / three suites with zero failures/errors/skips; final desktop lane **PASS_LOCAL: 1,150 tests / 229 suites, zero failures/skips; compile/provider-jvm PASS**. Actual Google speaker startup, pause/resume/transitions and reconnect off/on require owner retest after restart. The initial speaker failure cause and close dialog cause are not proved by this patch. Keep the development app closed during compilation. R1.13 stays open; deferred seek, loopback/recorded/JFR/queue-edit/eight-hour obligations remain.

## R2.31 downloaded lyrics — owner checks deferred (15 November 2026)

As requested, perform these **after Phase 3 implementation/headless completion**; do not start them now. Task 8.8's automated completion is separate from physical acceptance. [Implementation and receipts](downloaded-lyrics-status.md).

- [ ] Owner screen check: a completed public download has saved lyrics without first playing; with network unavailable, reopen and view its words/timing/romanisation.
- [ ] Owner screen check: disposable-cache cleanup/eviction leaves downloaded lyrics and phrase search usable; timing choices survive a later upgrade.
- [ ] Owner screen/file check: optional cached lyrics appear in a tagged M4A export after disposable-cache cleanup; inspect in an external player at the existing export acceptance session.

No new owner product decision, account write, listening or endpoint task is introduced. Existing R1.13, nativeAudioTest, nativeBackgroundTest and endpoint acceptance holds remain open. These screen checks are not prerequisites for continuing independent Phase 3 implementation.

## R3.15 queue refresh and Moved to play next - owner checks deferred (15 November 2026)

Perform these after Phase 3 implementation/headless completion; do not start them now. [Implementation and receipts](phase3-status.md).

- [x] Owner screen check: Queue refresh and Moved to play next notice. With a queue whose autoplay tail follows the current song, the queue header shows the refresh icon; pressing it removes only the autoplay entries, keeps the user's own entries in place, appends a fresh batch and shows 'No more playable recommendations right now' when nothing can be found. Add to queue on a later queued song moves it to play right after the current song and says 'Moved to play next'; on the song playing it says 'Already playing'. **Passed 27 November 2026 (owner).**
- [x] Owner check: restart Riff after an autoplay extension and confirm the refresh icon still appears for the restored automatic tail. **Passed 27 November 2026 (owner).**
- [x] Owner screen check: the queue header's time left reads like the phone's ("12 min left", "1 h 5 min left", "About 40 min left"), adds " · autoplay on" while an automatic entry is queued, and shows nothing for a live current song. **Passed 27 November 2026 (on screen):** "3 min left · autoplay on"; the live-stream case was not exercised.
- [x] Owner screen check: loaded layer on a real stream, lyric label while dragging. Start a stream and confirm a fainter bar trails the fill as it loads (no layer for a live stream; a local file or complete download reads full); drag the seek bar and confirm the one-line lyric at the thumb, which disappears on release and never starts a lyrics request. **Passed 27 November 2026 (owner):** the loaded layer trails the fill on a stream; the seek lyric could not show on a song without lyrics, as designed. Songs over two hours (1:54:22 and a 10-hour track) now play (c44ea243).
- [x] Owner screen check: the queue pane, expanded mini-player and full player show no "NOW PLAYING" heading (the full player still says "Buffering…" only while buffering), and F5 refreshes Home on the Home route and appears as "Refresh F5" in the shortcut list. **Seen 27 November 2026:** no NOW PLAYING heading in the full player or queue. F5 not yet confirmed. **27 November 2026 (owner):** F5 refreshes Home. The "Refresh F5" shortcut listing not yet confirmed. **Passed 27 November 2026 (owner):** F5 refreshes Home and is listed.
- [x] Owner screen check: dock failure and Retry. A real playback fault shows its message in pink on the dock's second line and turns the play button into Retry; pressing it starts playback again. While buffering and wanted, the line reads "Loading…". **Offline part passed 27 November 2026 (owner):** since the 26 November recovery port (Android PlaybackRecovery) a streamed song that fails offline no longer shows the pink error: the dock reads "Connection lost; waiting to reconnect" and the song resumes by itself when the connection is back, which the owner saw. The first try failed with "IllegalStateException: Check failed." on every later pick, because the source fault stopped the engine and nothing restarted it; fixed in 7a6a1fbf. A downloaded song ("No One Noticed") played offline; it has no lyrics, so offline lyrics were not seen. Downloading it first needed b2451f2f (a missing chosen folder, and a 403 part-way that now falls back to the playback route). The pink error and Retry remain for a fault while online after three attempts; that case was not exercised.
- [x] Owner screen check: search dimming. Typing a second query keeps the first result rows, dimmed, under a thin progress line until the new answer arrives; a blank query clears them. **Passed 27 November 2026 (owner).**
- [x] Owner screen check: the default glass reads like the phone's 0.30.0 (150 % intensity, frost 10 %), and a chosen accent (e.g. Violet) recolours the selection check. **Passed 27 November 2026 (owner):** glass intensity 150 %; the frost row was removed on the owner's 22 November call; Violet recoloured the selection ticks.
- [x] Owner screen check: Settings rows at 100 % and 150 % Windows scale. Every row shows its label left and control right, no "On/Off" text toggle or cycling pill remains, sliders and switches align, and nothing clips; the accent swatches and the frost row's visibility behave as described. **Passed 27 November 2026 (Claude on screen, owner watching; 125 % and 150 %):** every section walked. Found and fixed (b044856a): Downloads & data went blank after scrolling to its end at 150 % (Settings now use one plain scroll, RiffCardColumns); the history-length chips ran past the card and hid Forever (now a segmented control); a doubled SLEEP TIMER label and an idle greyed Turn off; Storage read Artwork 0 B because it measured the wrong folder (now 99.5 MB). Rechecked at 150 % after the fix. Left as is: "Playback speed" heading over "Playback speed · 1×"; the Streaming card appears in both Playback and Downloads & data.
- [ ] Owner screen check: after the kit migration, walk the shell, library, home/browse, player/lyrics, Encore/DJ/Blend and account/data screens and confirm each action reads as the right kind of control (primary emphasis only on confirms, links for navigation) and nothing important is hidden. The role-unclear list is in [phase3-status.md](phase3-status.md#step-11--r33--move-every-screen-to-the-kit). **27 November 2026 (Claude on screen, owner watching):** Home, Library, Encore, Podcasts, Radio, full player and lyrics walked at 150 %; no wrong control kinds seen. Seen: Radio is almost all live stations, which the desktop cannot play yet; pages take 5–8 s to load; some covers load late; the lyrics view has no play/pause. **Later the same day:** Account (profile, Change account, Sign out, saved accounts with Switch and Remove) reads right. DJ order opens from the queue and lists the order; its coverage line sat under the taskbar because a maximized frameless window reaches 7 units past the work area on every side, fixed in d3ff2329 (content padded by the overhang, seen on screen). Blend had no way in since the 17 November Library rework (0afbc804) dropped its button; on the owner's pick it is back on Library's Playlists tab, as on the phone (e59ff5bd), and opens to the code screen (seen on screen). Every listed screen is now walked; the item stays open for the lyrics play/pause and slow pages noted above.
- [x] Owner screen check: the grouped sidebar. Listen, Your music and Playlists headings read as muted caps, local playlists come before account ones, the account entry and Settings stay pinned below the scrolling list, 50 rows show with "See all" opening Library (whose default tab is Playlists), Diagnostics is absent from the sidebar but still opens from Settings > About, and at rail width (below 1024) only route icons with tooltips plus Account and Settings show, with no playlists. **Superseded and passed 27 November 2026 (owner):** the 19–22 November redesign replaced the grouped sidebar (no headings; routes, New playlist and Sort, then playlists; account and Settings under the top-bar picture; Diagnostics absent). The owner approved the current sidebar after the selection lens was fixed to leave with its row (1e45cc52).
- [x] Owner screen check: Library tabs at 100 % and 150 % scale. Title, tools and the tab row stay fixed while each tab scrolls, switching never shows a Back control, the six tabs fit at the narrow width or wrap sensibly, and signing out while on Account returns to Playlists. **Passed at 100 % on 27 November 2026 (checked on screen, owner present):** title, tabs and cards stay fixed while each tab scrolls; no in-page Back; the eight tabs of the redesign (All, Songs, Liked songs, Playlists, Albums, Artists, Podcasts, History) fit on one row and All is the default. 150 % scale and sign-out were not exercised.
- [ ] Owner screen check: the Songs table. Covers load for visible rows only, the sorted column shows its arrow and clicking a header re-sorts, "Added" reads Today/Yesterday/a weekday/a date, hovering washes the row and shows Play and More at its end without moving a column, and a double click plays the song; check that a large library still scrolls smoothly.
- [x] Owner screen check: the full player. The play button sits in the same place on the first, middle and last song of a queue, Previous/Next are dimmed and inert at the ends, the title and artist are centred and a long title still marquees from its start, and the lyric tools are icons whose tooltips show the timing, romanisation mode and share count. **Seen 27 November 2026:** the redesign left-aligns and wraps the title instead of centring and marqueeing it. The first/middle/last and lyric-tool parts are not yet confirmed. **27 November 2026:** blocked: a playlist row played its song alone, so no queue had a first/middle/last; fixed (809399dc), recheck. **27 November 2026 (owner), after 809399dc:** the play button moved between songs (a long title wrapped to two lines); the title is now one scrolling line (14f25199), recheck. Previous/Next were not dimmed at the ends; the phone never greys Previous (Q18-063, it restarts the song) and greys Next only with no queue, so the desktop now matches that instead and Previous on the first song restarts it. The owner did not recognise the lyric tool tooltips; recheck with them pointed out. **Passed 27 November 2026 (owner, after 14f25199):** the play button stays put, Previous/Next follow the phone, the lyric tool tooltips read right; one-click queue play and History above Up next also confirmed.
- [x] Owner screen check: Home shelves. The arrows page a long shelf a screenful at a time with a mouse, are dimmed at each end and gone when the row fits, a hovered song tile shows the round Play button, and a wheel over a shelf scrolls the page while Shift+wheel scrolls the shelf. **Passed 27 November 2026 (owner):** arrows page, the start arrow is dimmed, the round Play shows on hover, the wheel scrolls the page and Shift+wheel the shelf. Noted, not failing: a shelf returns to its first page after scrolling out of view and back.
- [x] Owner screen check (PLAN 5.13, with Snap layouts and Win+Z): the title bar's Back and Forward sit left of the drag area, dim when there is no history, navigate with a click, and never start a window drag; the caption hover colours and red close are unchanged. **Passed 27 November 2026 (owner):** Back/Forward placement, dimming and clicks; Snap layouts on hover and Win+Z; caption hover colours and red close; no drag from Back.
- [x] Owner spike review (D18, before Step 20): **Done 15 November 2026** — the owner looked at `Dock-Kyant-Full`, `Dock-Kyant-Frost` and `Dock-Kyant-Solid` beside the `Cover-*` images and said the look is good. They asked that the rest of Stage C not start yet, so Steps 20–23 are unstarted; the go-ahead is theirs.


## Stream lookup hints from Android 0.30.0 — live checks deferred (night of 23 November 2026)

Ported behind fake-provider tests only (`StreamHintsTest`); none of it has been played on a real account.

- [ ] Signed-out song: plays to the end with VISIONOS_SABR excluded (Android: that client's tokenless SABR stops after its first segment).
- [ ] Signed-in song, Premium account, High quality: after the first 774 or 141 answer, later lookups ask with the Premium hint and still play; a non-Premium account never records Premium.
- [ ] Any song: no lookup now picks an HLS answer (desktop has no HLS player, so it could only have failed).
  - **Live streams stay out of 0.40.0 (owner, 27 November 2026):** adding an HLS player changes the audio path, which would need another 8-hour soak; the owner declined that. Live tracks (shown 0:00) still cannot play on the desktop; the phone plays them. Revisit after 0.40.0.
- [ ] Android also turns off SABR for signed-in songs and bounded-range answers outside downloads. **Owner, 23 November: the desktop does the same** (PLAN.md D33, Task 13.11). Narrowing them needs a live signed-in check first.
- [ ] Not ported, no desktop counterpart: the visitor settle before warm-up (Q18-059) and the five-minute re-warm, because desktop has no stream prewarm. Adding one is a new feature for the owner to weigh.

## Other night changes of 23 November 2026 — live checks deferred

Each is covered by offscreen or fake-provider tests only.

- [ ] Sign-in while changing account: with a Google session already cached, Riff does not finish by itself; it finishes once Google's account page has loaded in this attempt and YouTube Music's home page follows, or with Continue to Riff (`AccountScreenTest`; unverified on a real account).
- [ ] Podcasts: each genre chip other than For you shows that genre's shows, and an account change keeps the chosen chip (`SignedInFeedTest`; live results unverified).
- [ ] Radio: an automatic round adds at most 6 recommendations and stops once the queue holds 80 entries, as Android (queue suites; not heard on a long session).
- [x] Owner screen check (Stage 5B, visual change): an empty queue shows the shared empty card "Nothing up next" with a Show history button in the queue panel, in place of the muted line. **Owner, 23 November: keep the card** (PLAN.md D35).
- [ ] Owner screen check: page, section and shelf titles are screen-reader headings on the nine main pages (`AccessibilityAuditTest`), so NVDA's H key moves between them. The night's NVDA pass could not drive the window; unattended, NVDA announced "Riff" then "unknown", so nothing has focus at start. **Owner, 23 November:** the first sidebar entry takes focus at start (Task 13.15); the NVDA journey is later and optional (D38).
