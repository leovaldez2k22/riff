# Full desktop mockup revamp â€” 17 November 2026

Owner request: use all 30 mockups from fe81c84 as the reference for the entire desktop app. This supersedes the earlier section-only scope in ui-repair-2026-11-17.md. Preserve the owner-approved rose branding, 12% text adjustment, compact speed dial, username greeting, complete provider categories and separate Search tab.

No Android edits, new dependencies, account writes, commits or pushes are part of this UI pass. Existing unavailable capabilities must not acquire fake working controls. Screen automation remains held; use headless reference screenshots and ImageComposeScene.

| # | Reference | Implementation/review |
|---|---|---|
| 1 | Home, with your playlists in the sidebar | Preserved the approved username greeting, compact speed tiles and complete provider categories; Search remains its own destination. |
| 2 | Sidebar, wide and narrow | Restored the rounded glass panel; fixed the shared modifier doubling its padding. Narrow playlist tools share one menu rather than clipping two buttons. |
| 3 | Title bar: always a black gradient | Retained the black gradient and corrected rose launcher branding at the owner-approved larger size. |
| 4 | Player bar: volume, lyrics, repeat, shuffle, Sing | Restored the floating pill clear of the sidebar, bounded its left block for smaller windows; transport and lyric/Sing actions retain their real commands. |
| 5 | Player bar: volume opens upwards, outside the bar | Retained the upwards glass volume pill. The later owner wheel-to-reveal/auto-hide decision in PlayerBar remains authoritative. |
| 6 | Background glow: the eight palettes (all eight, changing by themselves) | Retained LivingGlow’s eight palettes, time/artwork/mood/idle factors, and quality fallbacks; headless palette gallery is part of review. |
| 7 | Full player: queue and lyrics replace the controls | Retained the immersive player and its queue/lyrics replacements; About this song and Stats now open actual bounded sheets. |
| 8 | Sing panel | Retained the existing Sing panel and commands; no audio-engine changes in this pass. |
| 9 | Visualizer strip | Retained the real visualizer strip; the Look & feel tile now reaches its actual display setting. |
| 10 | DJ order and Blend | Retained DJ ordering; rebuilt Blend as a responsive two-column page with a scan-tested code, real image copy/save, paste/drop, progress and result states. |
| 11 | Mini-player, compact and expanded | Retained compact/expanded mini-player, pin, return, lyrics and artwork tone. Its existing main-window-resize mechanism remains; no second mini window was added. |
| 12 | Tray menu | Added a Compose glass tray window with current song, real transport/like/repeat, Open, Mini, sleep tools and Quit; monitor-work-area clamping and focus/Escape dismissal. Native fallback retained. Physical tray/mixed-DPI acceptance held. |
| 13 | Search: suggestions and results | Preserved the separate Search page, shared input and Ctrl+K focus routing, suggestions, results and existing selection behavior. |
| 14 | Podcasts and Radio | Preserved the already-reviewed Podcasts and Radio pages and real provider navigation. |
| 15 | Library: every tab as a table | Preserved the already-reviewed table-based library tabs, sorting, filtering, paging and keyboard selection. |
| 16 | Library: the All table | Preserved the All table and its real row types/actions. |
| 17 | Playlist / album: 9:7 split fading into the artwork colour | Connected actual online playlist/album endpoints to the 9:7 artwork page; artwork-derived tone, original track order, repeated occurrences, pagination and whole-collection Save now work. |
| 18 | Artist: photo across the top half | Connected provider artist endpoints to the photo-header page. Real provider shelves replace fabricated artist IDs; radio uses a real song ID. Top songs stack on narrow pages. Subscribe remains an explained unavailable capability. |
| 19 | Downloads | Preserved the downloads table and real lifecycle controls; Downloads & data settings now link to it and expose real storage/streaming controls. |
| 20 | Import a playlist | Rebuilt Import around the real file drop/read/match/choose/save workflow, with responsive glass review cards and actual saved-playlist navigation. |
| 21 | Encore: calm, full-size sections below the fold | Preserved the calm Encore hierarchy and sections below the fold. Its regression test now scrolls to inspect lower sections after the approved text enlargement. |
| 22 | Account page | Restyled the real account identity card with cached portrait/initial and status. Existing Google sign-in/change/sign-out flow retained. Multiple saved-account switching is not implemented by the current account backend, so no fake list was added. |
| 23 | Settings home and Look & feel | Rebuilt settings routing and responsive bento details. Lyrics and Downloads have actual separate sections; all earlier controls remain reachable. |
| 24 | Settings: thick account row, thin Moods row | Retained thick account/thin expanding Moods rows; replaced the incorrect Home-category mapping with persisted Party/Focus/Commute/Night sound presets and Keep/remove custom moods. |
| 25 | Song context menu | Unified context menus with the shared clamped glass popup, separators, destructive tint, keyboard handling and actual cursor anchor. Playlist chooser includes working New playlist. |
| 26 | Player menu and dialogs | Unified naming dialogs and added history-clearing confirmation; destructive dialogs now honor the initially focused Cancel on Enter. Player About and Stats now show real content, playlist chooser is shared with song rows, and existing playback sheets retain real controls. |
| 27 | Selection, notices, tooltips and shortcuts | Multi-selection actions wrap at narrow widths and can create a playlist. Existing notices, tooltips and shortcut controls remain; shared glass modifier fix applies throughout. |
| 28 | Sheets: sleep, speed, Cast, export | Retained sleep/speed/export sheets and real output controls. Cast remains outside the desktop first-release capability boundary; no working-looking Cast control was fabricated. |
| 29 | Loading, empty, offline and failed | Applied shared skeleton/empty/error surfaces to generic online collections; retained the existing shared Home/Search/Library/Downloads/Encore states and actual retry/navigation actions. |
| 30 | Wi-Fi sync: pairing, devices, remote (preliminary) | The reference explicitly marks this preliminary. The desktop has no Wi-Fi pairing/device/remote backend; this pass does not add a simulated pairing flow. |

## Verification

Reference HTML from fe81c84 is extracted and rendered under `artifacts/desktop/design-revamp/reference` (all 30), with external host resolution disabled. No reference assets were fetched from the network.

- Initial focused regression run: 69 tests; four outdated expectations/fixtures were corrected and the focused rerun passed.
- New 17-screen settings/import/Blend/account/tray/provider gallery rendered with zero windows; visual inspection caught the narrow-sidebar padding defect and prompted the shared glass correction.
- The first full desktop run and first broad gallery were stopped after obsolete failures and memory contention; they are not acceptance evidence. A later focused run passed Account/Encore/provider/tray checks and exposed collection-copy deduplication, now fixed with atomic occurrence-preserving storage.
- Full repository PR lane: **PASS_LOCAL**, both Riff and Riff+ (script tests, static, build, artifact identity, JVM tests, release lint, release-content, APK and solver-seam). Evidence: `artifacts/quality/lanes/pr-20261117T173724Z/lane-summary.json`.
- Full desktop run (17 November UTC): 1,447 tests, two failures (destructive popup Enter and a visualizer test clicking during menu unfolding). Both corrected. The final selected-track sheet also resets on account authority changes.
- Final focused rerun: **19 tests passed** (collection saving, destructive dialogs, provider detail layouts, glass geometry, song background/profile transitions, visualizer). New 20-screen gallery: **GALLERY_PASS**, zero windows. Inspected wide/narrow shell, Settings home/details, Import, Blend, Account and tray.
- Final desktop lane (18 November local time): **PASS_LOCAL — 1,448 tests / 292 suites, zero failures, one deliberately skipped Kyant timing test**. Compile, provider-JVM and source-drift checks PASS. Evidence: `artifacts/quality/lanes/desktop-20261117T201237Z/lane-summary.json`; native/audio/timing suites excluded by the lane remain excluded.
- Broad gallery: **GALLERY_PASS — 142 PNGs, zero windows**. Together with the new 20-screen gallery, 162 final app renders cover the existing screen/state matrix. Inspected the shell, full player/queue, collections/artist, Library and Encore as well as the new pages. Fixtures intentionally omit network artwork; real cover loading, OS interactions and live account behavior remain for owner acceptance.
- `:desktop:createDistributable --offline`: **BUILD SUCCESSFUL**. The executable is `desktop/build/compose/binaries/main/app/Riff Desktop Preview/Riff Desktop Preview.exe`. The packaged application JAR exactly matches the verified build by SHA-256 and contains the new tray, sound-mood and search classes. Evidence: `artifacts/desktop/design-revamp/packaging.json`. The preview was not launched.
- `git diff --check`: PASS. Android source was not changed. Work remains uncommitted; nothing was pushed or published.

Screen acceptance remains held by AGENTS.md. A headless render does not establish real tray focus, mixed-DPI window placement, physical shortcuts, native audio, live-account operations, or owner visual acceptance.
