# Phase 8: lyrics

Implementation started on 9 November 2026 after the Phase 7 output-choice source checkpoint `913accc`. Phase 7 native/recorded/listening, screen and full PR gates remain open. This ledger distinguishes implemented components from accepted release parity.

## Follow and reload audit

Task 8.1 was checked against current Android `LyricsPanel.kt`, Feature 4 and Feature 32 plus their implementation-log corrections. Android breaks follow on a drag and restores it on a new track, line tap or explicit action. It has **no idle auto-resume timer**. PLAN.md has been corrected rather than inventing a desktop delay. Its follow target is the earliest active line, or the latest started line through silence, placed one third down the viewport. Display lead is two refresh periods, clamped to the same 30–144 Hz range, and applied only during playback.

Task 8.1 now separates cached opening from explicit retry, retains terminal results until retry, and keys them by scope and track. Superseded lookups cannot overwrite a newer retry. Forced lookup bypasses saved network text while preserving local sidecars, manual offset and romanisation preferences. Frame requests stop while paused, hidden/minimised or untimed. The native window supplies visibility and the monitor refresh rate; standalone/offscreen surfaces use a safe 60 Hz default.

Only consumed wheel/drag movement or actual scrollbar movement breaks follow. A plain press leaves it alone; a line tap seeks with the manual offset and restores follow. The follow target is the earliest overlapping sung line, falling back to the latest started one, positioned one third down the viewport. Reduced motion uses an immediate scroll. Timed overlap lines expose their active state to accessibility.

`artifacts/desktop/phase8-follow/focused-tests.json` records **six suites / 40 tests PASS**, zero failures/skips: actual-view frame request counts, wheel/tap/centering, SQLite cache and scope policy, superseded retry ownership, the corrected recovery notice, actual idle-worker output configuration without loading native audio, and overlap/device regressions. The final scrollbar and new-track refinement passed the two lyrics suites / **eight tests**, zero failures/skips (`final-ui-tests.log` / `.json`). `panel.png` is an inspected standalone offscreen component, not a visible-window or R04 acceptance receipt. The full gallery, final broad lane and full PR gate remain open.

## Source destinations

The owner approved D4 on 9 November: Better Lyrics (`api.betterlyrics.org`, including QQ/Kugou), NetEase (`music.163.com`), Lyrics.ovh (`api.lyrics.ovh`) and anonymous YouTube Music lyrics reads may join the already approved LRCLIB and lrc.red. Only public song title, artist, album and duration are sent to lyrics services; YouTube Music reads use the public video ID. Bounded HTTPS requests must exclude account cookies and audio uploads. This enables implementation and small live metadata checks, not real-account writes or screen/audio acceptance.
