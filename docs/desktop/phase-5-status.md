# Phase 5 design shell — implementation and acceptance

Engineering implementation and background verification completed 8 November 2026 in the desktop worktree for all seventeen design-shell tasks. Final acceptance remains open under the owner's screen hold and the full-PR requirement. Earlier unfinished work is listed in [unfinished acceptance](unfinished-acceptance.md).

New files use the planned theme/kit/shell directories and retain the existing `com.musicglass.desktop` namespace while they share internal shell APIs and generated token names. Package moves stay with Task 10.6; no public API or dependency is introduced to force that move during this behavior change.

## Scope and implementation

| Task | Implementation | Verification / remaining acceptance |
| --- | --- | --- |
| 5.1 Gallery | Test-only ImageComposeScene harness: twelve routes at three sizes and two densities, four mini renders, twelve cover/quality profiles and four shader samples. No production Main, native audio worker or provider is constructed. Runner verifies PNG sizes, hashes, zero native windows and stable source fingerprint. | Baseline and theme-only galleries each produced 80 images. Expanded galleries each produced all 92 images with verified hashes, dimensions and zero windows; final receipt is recorded below. Raster snapshot timing excludes PNG encoding and does not establish display FPS. |
| 5.2 Theme | RiffColors and RiffDesktop centralize Android semantic colors and desktop geometry; RiffTheme provides motion policy. RiffDesign removed. | All 80 baseline/theme-only PNGs were pixel-identical. ThemeContractTest checks source values and geometry. |
| 5.3 Text | RiffText defaults to one line with ellipsis; styles use Android tokens, multiline is explicit. | A 300-character unbroken title stays on one line at both densities, with truncated visible range and real rendered ellipsis. Skia's isLineEllipsized flag was unreliable, so the test uses layout overflow/visible range instead. |
| 5.4 Migration | All 219 remaining Label calls and the Label definition removed; 53 threaded FontFamily parameters removed (plus the deleted Label definition's own parameter). The plan's 241 estimate predates the Phase 4 source. Font loading lives in the theme. | Source lint prevents regressions. The plan's one-file mechanical migration is kept distinct from the later cross-file shell integration. |
| 5.5 Icons | Canonical rounded transport and Material vector paths, launcher logo, pinned source checksums and Apache notices; no icon-library dependency. | Emoji source scan; gallery visual review. Podcasts uses the canonical rounded microphone glyph because upstream has no rounded Podcasts source. |
| 5.6 Backdrop | One root sampled artwork mesh with crossfade and Android luminance/scrim math, plus a desktop readability floor for muted/pink text and translucent surfaces. Palette work stays out of composition. | Ten shared images match Android palette output exactly. Final gallery includes dark/bright/white covers. Displayed frame cost remains held. |
| 5.7 Sidebar/dock glass | Panels sample the shell backdrop with quality fallbacks and a readability veil. | Expanded rendered-pixel test passes 4.5:1 for white, muted and pink text over dark, gold, green, pink and white covers at every quality, on main/glass/translucent surfaces. Minimum observed ratio: 4.61:1 across 180 comparisons. Raster Full/Frost output differs, establishing that the shader runs rather than silently rendering a flat placeholder. |
| 5.8 Other panels | Inspector, compact/expanded mini and focused player use the same glass surface; mini has its own root backdrop. | Gallery includes both mini sizes. Detailed responsive focused-player composition remains Task 6.5. |
| 5.9 Interaction | Shared click, hover, keyboard focus and cursor behavior. Hover state is read in drawing. | Pointer hover changes pixels without recomposing row content. |
| 5.10 Scrollbars | Shared lazy and ScrollState surfaces, overlay thumbs, hover growth, idle fade and reduced-motion visibility. | Real offscreen pointer drags move both implementations; ScrollState tested at 1× and 1.5×. Source lint blocks bare scrolling surfaces. |
| 5.11 Tooltips | Shared 500ms glass tooltip; icon controls keep accessible labels. | Delayed-hover offscreen test and final gallery review. |
| 5.12 Menus | Right-click, Shift+F10/Menu key, keyboard selection/dismissal; song, collection, provider, queue and artwork actions call real host commands. Unsupported actions are hidden; Play next is absent. | Command-routing tests cover queue/save/detail/removal and duplicate occurrences. Popup input receipt recorded below. No real-account write is added. |
| 5.13 Title bar | Shared native-style caption controls retain native drag/maximize hit-region callbacks. Custom close now uses the same close policy as Window.onCloseRequest. | Offscreen caption input and existing hit-test tests. Snap hover/Win+Z require the owner's screen session. |
| 5.14 Divider | Stable gesture state, physical-pixel-to-dp conversion, local preview, persistence once at end; saved widths included in layout remember keys. | Pointer drags at both densities preview repeatedly and commit once; pure conversion/clamp checks. |
| 5.15 Shortcuts | One registry of all 24 chords drives application routing, Settings and F1 help. Shared typing-focus tracking protects every text field. | Every registry row dispatches its real handler; typing suppression and Ctrl+K naming checked. |
| 5.16 Motion/wheel | Timeline wheel seeks five seconds per notch, volume changes two percent per notch, route token fades, reduced-motion fade, Android edge ramp. | Offscreen transition frames checked for both policies. A shared-element art move is intentionally omitted: dock art and focused art remain visible simultaneously, so they have no exclusive source/destination lifecycle. Artwork mesh crossfade and route fades remain active. |
| 5.17 Lint | Four source rules use an explicit shrinking per-file budget, each no larger than Phase 4. New files outside theme/kit get zero allowance. | Budget: 26 legacy files / 733 matches across rules. Mutation checks prove every rule rejects added literals. Zero legacy allowance remains a Phase 6 exit requirement. |

## Contrast correction found during gallery review

The first white-only panel test was too narrow. Sampling the actual gallery found gold-cover muted contrast of 1.93:1 on the main background and 3.52:1 on glass, and white-cover main contrast of 3.20:1. The shell now keeps Android's scrim ramp as a baseline and searches the existing 36 mesh cells for a stronger desktop readability scrim where needed, reserving a 10% white surface lift and a 4.6:1 margin. This leaves palette extraction unchanged and runs once per artwork, not per frame. Selected translucent labels use white, and opaque pink chips use ink text. The expanded real-pixel regression test covers the missed cases; this is why final gallery/desktop receipts were rerun after earlier passing receipts.

## Evidence

Local receipts are under `artifacts/desktop/phase5`; generated PNGs stay under `artifacts/desktop/gallery` and are not distribution resources.

- Full desktop lane `desktop-20261108T115859Z`: PASS_LOCAL; compile, unit and provider-JVM gates passed, 78 suites / 462 tests, zero failures or skips. This earlier receipt precedes the tooltip and contrast refinements; it is superseded by the final-source receipt below.
- `expanded-contrast.log` and `contrast-audit.json`: 180 rendered comparisons passed, minimum 4.6057:1; no windows.
- `foundation-tests.log`, `text-layout-2.log`, `shell-tests-3.log`: passed focused theme, text, palette, contrast, interaction, registry, command and recomposition checks.

- `theme-comparison.json`: 80 images compared, zero differing images for theme-only migration.

- `pointer-tests.log` and `interactions-final-2.log`: scrollbar gestures, divider gestures at both densities, selection and drop-target lifecycle, plus design lint passed.

- `shell-final.log`: focused shell tests including existing rendering/hit-test and shell recomposition regressions passed. The final full-lane receipt below covers the later provider/queue, filter and contrast refinements.

- `icon-audit.json`: all 25 official SVG SHA-256 pins and concatenated vector paths matched; no icon dependency added.

- `interactions-final-2.log`: right-click, Shift+F10 and Menu-key opening, filtered action keyboard dispatch, delayed tooltips, close-caption input and normal/reduced route frames passed with zero native windows.

- The interrupted `gallery-shell` run is partial and is not a passing receipt. It was stopped when another checkout began an Android build.

## Final-source receipts

- Desktop lane `desktop-20261108T122720Z`: **PASS_LOCAL**; compile, unit and provider-JVM gates passed. **78 suites / 462 tests**, zero failures or skips. Its explicit Native/audio/corpus/load exclusions remain excluded, not silently counted as passed.
- `artifacts/desktop/phase5/gallery-contrast-final.log` and `artifacts/desktop/gallery/phase5-accepted-offscreen/verification.json`: **92 PNGs**, exact route/size/density/quality coverage, verified dimensions and SHA-256 hashes, zero native windows. Source fingerprint `9b0b730e7b3f508bed790964423f6db978cf9b8fa5ee1af2a5c9f4f51cde3f5a` matches the final source. A local `index.html` links every full-resolution image.
- Raster observations: median 355.50ms / p95 973.44ms, excluding PNG encoding. Another checkout began Gradle during the gallery, so these are explicitly **contended observations**, not a controlled benchmark or display-FPS acceptance. Actual GPU/display performance remains held.
- `expanded-contrast.log` / `contrast-audit.json`: all **180** foreground/background comparisons pass, minimum **4.6057:1**.
- `package-contrast-final.log`: distribution built without launch. `package-audit.json` verifies test/reference/acceptance harness exclusion, matching icon notices/provenance, launcher art, and packaged bridge equality with the built DLL. Application JAR SHA-256 `d46bc75eae94614e6040bff6b043e17616f7bce359af511f667b33f59dbf77fc`; bridge SHA-256 `9b47efe62b8902921ba018c3ee87d0d98bb99284a88919bd8f56b48e3822b8ad`. Package/install identity still waits for D11/Phase 11.
- Gallery-runner Python compilation, UTF-8 integrity, final source fingerprint and staged whitespace checks passed. Twelve individual-file Label migration commits precede the atomic shell integration. Unrelated Phase 12 edits and four local handoff documents are preserved separately.

## Open acceptance and restrictions

- Screen acceptance stays open: Snap/Win+Z, actual mouse/keyboard/assistive technology traversal, displayed glass and text at monitor scales, native popup placement, route feel and real display performance. Offscreen input and pixels cannot close these checks.

- Native/audio listening, physical media controls, Explorer recovery and earlier reliability/provider gates remain in the linked carryover ledger.

- The full repository PR requirement is open. Android tests are not run as part of this desktop implementation; the desktop lane is narrower evidence.

- No push, publication, audible playback or visible-window activation is authorized by this work.
