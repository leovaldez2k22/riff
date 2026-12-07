# Riff for Windows redesign v2: implementation plan

Written 7 December 2026 for the agent that builds the redesign (Gemini). The designs were drawn and locked with the owner, one section at a time, between 7 December 2026 and the commit `12e18827` on branch `desktop/0.50.0`. This plan turns them into the app.

Read this whole file once before you change anything. Then work the tracks in order. Every task tells you what to read, what to change, what to render and when it is done.

---

## 0. What you are building, and the standard

Riff for Windows (`:desktop`, Kotlin, Compose Multiplatform for desktop, JVM 21) gets a new face, modelled on Riff's Android app. Nineteen sections are drawn and locked: the shell, Home, Search, Podcasts, Radio, Library, Album, Playlist, Artist, Settings, the full player, Charts, Encore, Downloads, On this PC, History, the video player, mood and genre pages, See all pages and Wi-Fi sync.

The standard is simple: **put the app at 1920 × 1080 beside the locked picture, and they must look like the same screen.** The data differs, because the app shows the user's real music. Everything else matches the picture: position, size, spacing, type, colour, corners, glass, what is on the page and in what order.

Behaviour that already works in the app must keep working. The redesign changes how things look and where they sit. It does not drop a feature, a keyboard path, an accessible name or a test's intent.

You are done when:

1. every locked picture has a gallery render of the app beside it, with every difference listed and either fixed or explained in the log (section 11);
2. `python scripts/quality/verify.py --lane desktop` passes;
3. `python scripts/quality/verify.py --lane pr` passes;
4. the owner has looked at the real app (Track 13) and accepted it.

---

## 1. Sources of truth, in order

When two sources disagree, the higher one wins. Write the disagreement in the log (section 11).

| Rank | Source | Use it for |
|---|---|---|
| 1 | `docs/desktop/redesign-v2/LOCKED.md` | What each section contains and how it behaves; the owner's own words |
| 2 | The locked PNGs in `docs/desktop/redesign-v2/` (`NN-name-state.png`, 1920 × 1080) | How it looks |
| 3 | The mockup HTML and its CSS (`NN-name.html`, `shell.css`, `shell.js`, `bar.js`) | Exact numbers: positions, sizes, gaps, radii, colours, alphas, font sizes and weights |
| 4 | `docs/desktop/redesign-v2/RULES.md` | The design system: colour, type, spacing, glass and motion rules |
| 5 | The Android app's source, `app/src/main/java/com/musicglass/personal/` (named in each LOCKED section) | Behaviour, wording and data the pictures imply but do not spell out |
| 6 | The current desktop code | How data, commands and navigation work today |

Rules for reading the mockups:

- **Names, covers, numbers and words of content in the mockups are invented placeholders** ("Nova Ferreira", "Glass Harbour", "Mira's phone", "2,418 plays", "Home-5G"). Never put them in `desktop/src/main`. The app shows real data in their place. You may use them in test fixtures (section 9) so gallery renders resemble the pictures.
- **Interface words are real and must be copied exactly**: titles, button labels, headings, pill names, menu items, help lines and status words ("Sync over Wi-Fi", "Slide to move the music to Mira's phone" with the phone's real name, "Play this day", "Arriving", "Can't reach the drive"). Where a word contains placeholder data, keep the words and substitute the data: "Playing on {phone name}", "{n} plays kept on this PC only".
- Covers in the mockups are drawn by `art(seed)` in `shell.js`. They stand for real artwork. Use the app's artwork pipeline (`TrackArtwork.kt`, `ArtworkRepository.kt`).
- Each mockup chooses its state with `?s=`. The state's CSS is under `body.st-<state>` (Home uses `body.<state>`) and its markup under `if (state === "…")` in the page's script. Read both.
- `shell.css` holds the shared shell (rail, Search button, ground, fades, glass). `bar.js` draws the player bar, which is the app's **current** bar, unchanged. `01-home.html` carries its own copy of the shell, identical in effect.

To see a mockup state yourself, render it with headless Edge (Git Bash):

```bash
E="/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe"
"$E" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 --window-size=1920,1080 \
  --virtual-time-budget=3000 --screenshot="C:/Volume D/Riff/artifacts/desktop/redesign-v2/mock/NAME-STATE.png" \
  "file:///C:/Volume%20D/Riff/docs/desktop/redesign-v2/NAME.html?s=STATE"
```

Wait one second between renders. Never write into `docs/desktop/redesign-v2/`: the mockups, PNGs, `LOCKED.md` and `RULES.md` are locked. The one exception is this plan's log file (section 11).

---

## 2. Owner decisions to settle before you start

**Settled. Owner, 7 December 2026: "Use the defaults". Every row below is decided as its Default column says.**

The owner answers these when handing the work over. If the owner says "use the defaults", the **Default** column applies. Do not ask again for anything listed here. Stop and ask about anything that is not listed and that this plan does not settle.

| # | Decision | Default |
|---|---|---|
| G1 | Commits | Work on a new local branch `desktop/redesign-v2-impl`, cut from the tip of `desktop/0.50.0` (at least `10506cbf`, the commit that adds this plan). Commit locally at the end of every task, with the message `desktop(redesign): T<n.m> <what>`. **Never push.** Never commit `docs/desktop/revamp-2026-12-07/`. |
| G2 | The window's title bar | The two-row title bar goes. What stays is a transparent strip 32 high across the top, holding only Windows' minimize, maximize and close buttons at the top right (46 wide each, so 138 together). Its empty part drags the window. Back and Forward move into the pages (each deeper page has its back button). The Riff mark, the search field and the account picture leave the bar: Search is the rail's button, and the account picture is on each page. Alt+Left, Alt+Right, the mouse's back and forward buttons and F5 keep working. |
| G3 | Music videos with a picture (the video player, section 16) | No. The Watch and Theater layouts are built for everything that already plays with a picture (episodes, live stations; `takesPicture` in `ui/player/PlaybackMode.kt`). The Song / Video switch is hidden for music until the owner says yes. The gallery still renders all five locked states from fixtures. |
| G4 | 1440p in the video quality list | No. The list shows what `VideoQuality` supports, in the locked order: Auto, 1080p, 720p, 480p, then Sound only. |
| G5 | Version number | Unchanged (the desktop stays at its current 0.50.0 version). |
| G6 | The sidebar's playlist list | It goes, with the sidebar. Playlists live in Library. |
| G7 | The Discover route | It goes from navigation. Search's Explore part replaces it. Anything that still sets `WorkspaceRoute.Discover` opens Search instead. |
| G8 | Where Import playlist and Blend live | Library's **New playlist** round button opens a pop-out: New playlist, Import a playlist, Blend with a friend. Diagnostics opens from Settings (the Devices section's Diagnostics link and About), as today. |

---

## 3. Rules every task follows

1. **Screen hold.** Never launch, show or automate a desktop window (`run`, `Riff.exe`, `--smoke-test`, sign-in) until the owner lifts the hold (Track 13). All visual checking is offscreen, through the gallery (section 9). Headless tests only: `JAVA_TOOL_OPTIONS=-Djava.awt.headless=true`.
2. **Android stays untouched.** Do not edit `:app` or `:benchmark`. Read the phone's code; do not change it.
3. **No pushes, no publishing, no writes to the owner's YouTube Music account.** Fixture providers only. Never enter passwords.
4. **No new network hosts and no new dependencies.** Everything the redesign needs comes from data the app already has, or from `music.youtube.com` browse IDs that the existing `DesktopProvider.catalog(browseId, cursor, params)` can fetch. A new library or host needs the owner's yes first, then `NOTICE.md`, `docs/privacy.md` and `docs/desktop/sbom.md` updates.
5. **No fake success** (section 8). A control that cannot do its job is hidden. Placeholder data never reaches `desktop/src/main`.
6. **Keep the guards green.** Do not weaken, delete, skip or loosen a test or a lint to get a task through.
   - `DesignLintTest`: colours, corners, alphas and sizes are literals only in `ui/theme/` and `ui/glass/RiffGlassTokens.kt`. `desktop/src/test/resources/design-lint-budget.json` may only shrink.
   - `MotionLintTest`: no hand-written durations, springs or spec-less `animate*AsState`. Use `GlassMotion` and `RiffMotionTokens`. Only a gesture, the music or a loop may be exempt, marked `// motion: gesture`, `// motion: music-timed` or `// motion: loop`. `scripts/quality/motion-lint-baseline.txt` may only shrink.
   - `glassSurfacesUseTheOneFamily`: Kyant (`drawBackdrop(`) only inside `ui/glass/`. Screens use the glass kit.
   - `oldLabelsFontsEmojisAndBareScrollSurfacesAreGone`: no `Label(`, no `RiffDesign`, no `font: FontFamily`, no emoji, and no bare `LazyColumn(` or `.verticalScroll(` outside `ui/kit/` and `ui/glass/`. Use `RiffLazyColumn`, `RiffLazyRow` and `Modifier.riffVerticalScroll`.
   - Accessibility: every clickable has a name (`AccessibilityAuditTest`), and every main page has a heading that takes focus on a route change (`pageTitleFocus`).
   - Keyboard: Tab reaches every main control, and Shift+Tab walks back (`KeyboardAndMotionAuditTest`).
   - Recomposition and allocation budgets (`ShellRecompositionTest`, `HostStateSliceRecompositionTest`, `SteadyRenderAllocationTest`).
7. **When a test asserts the old layout** (for example a sidebar, a two-row title bar, or text the lock changed), change the test to assert the new design's equivalent. Keep its intent: what it protected (a control is reachable, a name is announced, a command is sent) must still be protected. Record every changed test in the log with the reason.
8. **If the code disagrees with this plan, update the plan in the same change and say why** (log, section 11). Line numbers here describe `12e18827` and will move.
9. **One task, one commit** (G1). Each commit compiles and passes its focused tests.

---

## 4. Environment and commands

All commands run from `C:\Volume D\Riff` in PowerShell. The system JDK cannot build the desktop.

```powershell
$env:JAVA_HOME = "C:\Volume D\Riff\.toolchain\jdk-21.0.12.1+1"
$env:GRADLE_USER_HOME = "C:\Volume D\Riff\.toolchain\gradle-user-home"
$env:JAVA_TOOL_OPTIONS = "-Djava.awt.headless=true"
```

| Purpose | Command |
|---|---|
| Compile | `.\gradlew.bat -PriffDesktop=true --offline :desktop:compileKotlin :desktop:compileTestKotlin` |
| Focused tests | `.\gradlew.bat -PriffDesktop=true --offline :desktop:test --tests "com.musicglass.desktop.DesignLintTest" --tests "com.musicglass.desktop.MotionLintTest"` (always quote each filter; an unquoted `*Settings*` expands to a file name in Git Bash) |
| The redesign gallery | `.\gradlew.bat -PriffDesktop=true --offline :desktop:renderGallery "-PriffGallerySection=redesign-v2"` (section 9) |
| Offscreen node bounds | `.\gradlew.bat -PriffDesktop=true --offline :desktop:auditSweep` |
| Offscreen click walk | `.\gradlew.bat -PriffDesktop=true --offline :desktop:auditWalk` |
| Desktop lane | `python scripts/quality/verify.py --lane desktop` |
| Full PR lane | `python scripts/quality/verify.py --lane pr` |

Notes:

- After a long lane, stop the Gradle and Kotlin daemons: `.\gradlew.bat --stop`.
- If an offline build cannot find a plugin or an artifact that used to resolve, copy the missing file from `%USERPROFILE%\.gradle` into `.toolchain\gradle-user-home`. Do not go online.
- Shorthand used below: `$D` = `desktop/src/main/kotlin/com/musicglass/desktop`, `$T` = `desktop/src/test/kotlin/com/musicglass/desktop`, `$M` = `docs/desktop/redesign-v2`, `$A` = `app/src/main/java/com/musicglass/personal`.

---

## 5. Turning the mockups into Compose

### 5.1 Units

- The mockups are drawn at 1920 × 1080 CSS pixels and scale factor 1. In the app at 100 % Windows scaling, **1 CSS px = 1 dp**. Every length, gap, size and radius in the CSS becomes the same number of dp.
- **Text is different.** `RiffTheme` multiplies every font size by `RiffDesktop.textScale` (1.12, `$D/ui/theme/RiffTheme.kt:27,135`). A CSS `font-size: 44px` must become `(44 / 1.12).sp`, so that it draws 44 px tall. Add one helper in `ui/theme/` and use it for every redesign text size:
  ```kotlin
  /** A mockup font size (CSS px at 1920 × 1080) as the sp that draws it at that size under RiffDesktop.textScale. */
  internal fun mockSp(px: Float) = (px / RiffDesktop.textScale).sp
  ```
- Letter spacing: CSS `letter-spacing: -1.2px` on 44 px text becomes `(-1.2 / 44).em`. Do not use `phoneTracked()` for redesign styles: the mockups already set their tracking. Where a mockup sets none, use `0.em`.
- Line height: where the CSS sets `line-height`, set it in `em` (e.g. `1.14` becomes `1.14.em`). Otherwise leave Compose's default for the font.
- Tabular figures: CSS `font-feature-settings: "tnum"` becomes `fontFeatureSettings = "tnum"` on the style.
- Every text style that sits over a picture gets the shadow `RULES.md` §1 asks for ("text over pictures carries its own shadow"). Read how the phone's `RiffOverPicture` (in `$A/DesignTokens.kt`) does it.

### 5.2 Type

- The font is **SF Pro Display**, from `app/src/main/res/font/`: `sf_pro_display_regular.otf`, `sf_pro_display_medium.otf`, `sf_pro_display_bold.otf`. This replaces Satoshi and Inter on the desktop (Track 1, T1.1).
- The weight mapping is the mockups' own (`$M/shell.css`, the three `@font-face` rules): 400 is Regular; 500 and 600 are Medium; 700 and 800 are Bold. Register those three files as one `FontFamily` with those weights, so `FontWeight.SemiBold` resolves to Medium and `FontWeight.ExtraBold` to Bold, as in the mockups. Never synthesize bold.

### 5.3 Colour

- The palette is in `RULES.md` §1 and already in `RiffColors` (`ink`, `raised`, `white`, `muted`, `pink`). Add only what the mockups use that is missing, as named tokens in `ui/theme/`:
  - Mint `#5DCAA5`, Coral `#F0997B` and the warmer green `#8FF0B4`.
  - The page grounds: offline teal `#0f2a2a`, podcast ground `#0C0C0F`, the mood and genre grounds such as Chill `#1f5a63` and Hip-hop `#6b4f1c`.
  - Pop-out glass `rgba(48,50,58,.72)`, which is `RULES.md`'s `#2A2C31` at 72 % as the mockups render it over dark pages. Use the existing `RiffGlassPopup` look if it already matches; otherwise tune its token, not the call sites.
- CSS `rgba(r,g,b,a)` becomes `Color(0xFFrrggbb)` in a token, plus a named alpha in `RiffOpacity` or the page's token object, applied with `.copy(alpha = …)`. Write no colour or alpha literal outside `ui/theme/`.
- Pink means "pressable and on" (`RULES.md` §1). Do not use pink for anything else. `$T/ui/AccentUseTest.kt` checks this; keep it green.

### 5.4 Shapes, shadows, blur and glass

- `border-radius: Npx` becomes `RoundedCornerShape(N.dp)`, from a token. `50%` becomes `CircleShape`. A pill is half its height.
- `box-shadow: inset 0 0 0 1px rgba(255,255,255,.10)` is the glass hairline rim, and the glass kit draws it. A drop shadow (`0 18px 40px rgba(0,0,0,.35)`) maps to the kit's `RiffGlassShadows`. Do not hand-draw shadows on screens.
- Any element with the mockups' `glass` class, `backdrop-filter`, or the grey pop-out panel is drawn with the glass kit in `$D/ui/glass/`: `RiffGlassSurface` or `RiffGlassSurfaceFill`, `RiffGlassPopup`, `RiffGlassMenuRow`, `RiffGlassMenuDivider` and `RiffGlassMenuTitle`, `RiffSegmented` or `LiquidSegmented`, `RiffLiquidSwitch`, `LiquidSlider`, `LiquidChip` and `LiquidTabLens`. Never call Kyant directly from a screen.
- CSS gradients (fades, scrims, page washes) become `Brush.verticalGradient` / `horizontalGradient` / `radialGradient`, with stops copied from the CSS into tokens.
- CSS `filter: blur(Npx)` on a picture (the full player's living backdrop, the artist hero's fade) is done by the app's existing pipelines (`LivingBackdrop.kt`, `FullPlayerBackdrop.kt`, `ArtworkPalette.kt`). Reuse them.

### 5.5 Motion

The mockups are still pictures. Motion comes from `RULES.md` §6 and `GlassMotion` (`$D/Motion.kt`):

| Moment | Timing |
|---|---|
| Press or hover | `pressMs` 130 |
| Selection (pill, tab lens, switch) | `selectionMs` 260 |
| Page change | `screenMs` 420 |
| Sheet or pop-out | `sheetMs` 450 |
| Full player open / close | `playerOpenMs` 700 / `playerCloseMs` 600, `playerEasing` |
| Artwork change | `artworkMs` 520 |
| Page colour | 500 |
| Ambient glow | `ambientMs` 1200 |
| List stagger | `staggerMs` 35 per item, at most `staggerMaxMs` 280 |

Every animation respects `LocalMotionPolicy` (Reduce motion). With reduced motion, things appear in place without travel.

### 5.6 Where tokens go

Create one token file per area in `$D/ui/theme/`, named `RiffRedesign<Area>Tokens.kt`: Shell, Home, Search, Podcasts, Radio, Library, Collection (album, playlist, downloads, On this PC), Artist, Settings, Player, Charts, Encore, History, Video, Browse (mood, genre, See all) and WifiSync. Each holds one `internal object`. Every value carries a one-line KDoc naming the mockup and the CSS selector it came from, like this:

```kotlin
internal object RiffRedesignShell {
    /** shell.css .rail: left 24, width 76, corners 38, padding 4, lifted 42 above the window's middle. */
    val railLeft = 24.dp
    val railWidth = 76.dp
    val railCorner = 38.dp
    val railPadding = 4.dp
    val railLift = 42.dp
    // …
}
```

Existing token objects whose values the redesign replaces (`RiffSidebar`, `RiffTopBar`, `RiffHome`, `RiffSearch` …) are edited in place where the same thing is meant. Delete them only once nothing reads them.

---

## 6. The shell (applies to every page)

Read `$M/shell.css` and `$M/shell.js`. These numbers are the reference at 1920 × 1080.

| Part | Spec |
|---|---|
| Ground | `#ground`: black, a top-down wash of the palette's top colour (74 %) into its middle (42 %), gone by 53 % of the height, plus three radial glows: 389 at (8 %, 10 %), 389 at (92 %, 3 %) and 335 at (55 %, 22 %). Twelve palettes, changing every two hours, eased over 1.2 s (`RULES.md` §2). The app's `LivingGlow.kt` / `ShellBackdrop.kt` / `AmbientPalettes.kt` already compute this. Make the drawing match the CSS geometry: glows sized from the window height. |
| Page frame | Content starts at x 140 (`--content-left`) and ends 40 from the right edge (`--edge`). A top-level page's title row is 64 high, starting at y 34. |
| Title | 44, weight 700, letter spacing −1.2 px. The account picture is a 48 round at the row's right end. It opens Settings, as `LOCKED.md` (Settings) says. |
| Rail | Glass, left 24, width 76, corners 38, padding 4, vertically centred, then lifted 42 (`margin-top: -42px`). Four tabs (Home, Podcasts, Radio, Library), each 68 high with corners 34: a 24 icon over an 11 px label (weight 600), white at 78 %. The chosen tab is a lighter lens (white 14 % with a 1 px top highlight), its icon and label pink. Use `LiquidTabLens` / `RiffLiquidTabs`. |
| Search button | Its own 76 round glass button, left 24, top at the window's middle + 118. A 26 icon. Lit (pink icon, white 20 % fill) while Search, a mood or genre page, Charts or a Search-launched See all is open. |
| Player bar | Unchanged: `$D/ui/shell/PlayerBar.kt` and `RiffPlayerBarTokens.kt` as they are (owner: "keep the current iteration of miniplayer"). It floats 12 from the window's edges, 72 high. |
| Fades | Pages scroll under the rail, the Search button and the bar. The top fade is black at 72 % and appears once the page has scrolled. The bottom fade is 150 high, black at 62 % up to clear (`RULES.md` §5, `.fade-bottom`). Use `Modifier.riffEdgeFade`. |
| Page bottom | A scrolling page ends with clear space so its last row stops above the bar: `RiffPlayerBar.clearance` plus 24. |
| Title bar | G2: a 32-high transparent strip with only the window's three buttons at the top right. |
| Hidden bar | The full player, the Radio room and the video player draw no player bar (`shell(…, {bar:false})` in the mockups). The rail and the Search button stay with the full player, as `LOCKED.md` (Full player) says. The Radio room and the video player draw neither the rail nor the bar; their own controls replace them (see their mockups). |

**Back buttons.** Every page below a top-level page (album, playlist, artist, show, Charts, Encore, Downloads, On this PC, History, mood, genre, See all, Wi-Fi sync) has a 48 round back button at the window's left edge, at x 38, y 34. Read its exact style in `13-downloads.html` (`.back`). It goes back in navigation history, as Alt+Left does. The full player's and the video player's close (chevron down) sits in the same place.

**Which rail tab is lit.** The tab of the section the page was opened from (`LOCKED.md` Album: "The rail keeps the section the album was opened from lit"). Settings, Wi-Fi sync and the account light no tab. Keep the origin section in navigation state: extend `RouteArgs` or the navigation entry with an `origin` section set when a page is opened, and read it in the rail.

---

## 7. Width and height below 1920 × 1080

The locks are drawn at 1920 × 1080. The main window's minimum is 800 × 600 (`$D/Main.kt:295`). Apply these rules exactly, in this order.

1. **The content width** is `W − 140 − 40`, where W is the window's width. At 1920 that is 1740.
2. **A fixed size never stretches.** Covers, rows, buttons, type and corners keep the mockup's size at every width, except where rule 4 says otherwise.
3. **"N across" rows and grids** (seven albums across, five videos across, speed-dial pages, Charts' columns): N = max(1, floor((content width + gap) / (tile + gap))), with the mockup's tile width and gap. Tiles keep their size, and any width left over goes to the right edge. Where the mockup fixes N and the tile then grows to fill the width (CSS `calc` or `flex: 1` on the tiles), keep that behaviour, with a minimum tile of 85 % of the 1920 size. Below that minimum, drop a column.
4. **Split pages** (album, playlist, Downloads: a 900 picture on the left; the full player: 960 | 960): the left part is 47 % of the window (the album's 900 of 1920), never under 520 and never over 900. The full player stays half and half. Below 1100 wide, the album-type pages put the picture above the list (picture 100 % wide, 360 high, the title block over its foot) and the page scrolls as one.
5. **Side-by-side sections** (Home's speed dial beside Mixed for you; Search's Recent finds beside Recent searches; Charts' three lists; Encore's pairs; Wi-Fi sync's two columns): below 1280 wide they stack, in their left-to-right order.
6. **Height.** Nothing is scaled down for height. Pages scroll. Fixed-height heroes (the artist's 450 picture, the Podcasts stage, the Radio sky) keep their height down to a window 760 high, then shrink in proportion, never under 60 % of their size.
7. **The rail** stays centred vertically. When the window is under 640 high, the Search button moves up to sit 8 below the rail (the phone's gap).
8. **Narrow windows** (under 900, `WorkspaceLayout.NARROW_BELOW`): the rail and Search button keep their size. Content starts at x 124 instead of 140.

The gallery renders each page at 1920 × 1080 (the comparison size), at 1280 × 800 and at 800 × 600 (section 9). At the two smaller sizes nothing may overlap, be cut off mid-word without an ellipsis, or fall outside the window.

---

## 8. Data: real, derived or hidden

The mockups show things the app may not have yet. For each element, decide in this order:

1. **The app has it** (in `HostSnapshot`, `desktop-data`, or a provider response it already parses): show it.
2. **It can be derived** from data the app already stores or already receives from `music.youtube.com`, without a new host. Add the parsing or the query and show it. Examples:
   - Explore pages (Moods & genres, New releases, Charts), fetched with `DesktopProvider.catalog(browseId, cursor, params)`. YouTube Music's own browse IDs are `FEmusic_moods_and_genres`, `FEmusic_new_releases` and `FEmusic_charts`; a country's charts come from the chart page's country selector, which returns its own `params`.
   - Counts, lengths and sizes summed from what is stored.
   - "Synced 2 min ago" from the sync store's timestamps.
3. **It cannot be had** without a new host, a new permission, an account write, or a model the app does not run: **hide that element** and close its space. Do not draw a stand-in, an empty pill or a zero. Add a row to the log's **Data gaps** table: page, element, why, and what would make it possible.

Never:

- show a number that is not real ("120M views" only if the provider gave a view count);
- invent a chart movement when the provider gives none (then show no movement column);
- show a status the app has not measured.

Wording when data is partial follows the phone: "Voting not available for this playlist" (`LOCKED.md` Playlist), greyed sort entries when no dates exist, and so on. Read the phone's file named in each section for these.

Elements likely to fall under rule 2 or 3; check each one and record the outcome in the log:

- History's "where it came from" (Album · …, Radio · …, Automix, Search, Moved from your phone).
- Charts' week-on-week move, "4th week at number one", "updated Thursday 3 December".
- On this PC's quality badge (codec and bit depth / sample rate from `Mp4Tags.kt`, `LibraryScanner.kt` and the decoder's facts).
- Downloads' "about 30 s on Wi-Fi" and per-item "3.1 of 5.0 MB · 8 s".
- The artist's audience line and Fans also like.
- Album page plays per song (`PlayCountEnricher.kt`).
- Podcasts' film strip frames (storyboards) and chapters.
- The video page's view count, year and like count.
- Wi-Fi sync's per-item "last synced" times.
- Encore's facts.

---

## 9. Verification: the redesign gallery

You cannot open a window (rule 3.1). You check your work by rendering the real Compose UI offscreen and comparing it with the locked PNGs.

### 9.1 Build the gallery section (Track 0)

- Add `$T/ui/RedesignGallery.kt`, an `internal object RedesignGallery` modelled on `$T/ui/MockupRevampGallery.kt`.
  - `render(host)` returns the files.
  - It uses `OffscreenGallery.renderScreen(name, size, 1f, settled = …)` and `OffscreenGallery.Shell(host, snapshot, size, glow = …)`.
  - It holds the glow at a fixed time (21:00), uses `GlassQuality.Full` and turns reduced motion on.
- In `$T/ui/OffscreenGallery.kt` `main`, add `"redesign-v2"` to the accepted section names. Dispatch it like `mockup-revamp` (`OffscreenGallery.kt:72–76`), with the output `artifacts/desktop/gallery/redesign-v2/`.
- **Name every render exactly like its locked PNG**, so the two pair up: `01-home-top.png`, `10-player-phone-queue.png` and so on (the full list is in section 9.4). Each page is also rendered at the two smaller sizes, as `NN-name-state@1280.png` and `NN-name-state@800.png`.
- Fixtures go in `$T/ui/RedesignFixtures.kt`: songs, albums, artists, playlists, podcasts, stations, history, downloads, folders, paired phones and so on, matching what each mockup state shows.
  - You may reuse the mockups' invented names and numbers here, so the renders read like the pictures.
  - Covers: deterministic generated bitmaps (solid colours or two-tone gradients), pushed through the app's artwork path.
  - Fixtures live in test sources only.
- Each state reaches its look through the app's real state, not a test-only branch in main code: a snapshot copy, a route, a navigation entry, an open menu (open it with the same state flag a click sets), a scroll position (scroll the page's scroll state to the offset the mockup uses: Home scroll is 770, Podcasts 860, Radio 640, and the others are in each mockup's `st-scroll` CSS or script).

### 9.2 The comparison script (Track 0)

Add `scripts/desktop/redesign/compare.py`, run with `python -I`. Pillow 12 is installed. For every gallery render that has a locked PNG of the same name, it writes three images to `artifacts/desktop/gallery/redesign-v2/compare/`:

- `NAME-side.png`: the locked picture and the render side by side, each labelled;
- `NAME-blend.png`: the two at 50 % over each other;
- `NAME-edges.png`: the edge maps (`ImageFilter.FIND_EDGES`) of both, the locked one in cyan and the render in red, so misplaced boxes stand out.

It prints one line per pair: the name, the mean absolute difference of the edge maps, and the files. That number is a trend for you, not a pass mark: real data differs from the drawings. Rendering the mockups themselves for the edges is not needed; use the locked PNGs.

### 9.3 How to compare, every task

For each state the task covers:

1. Render the gallery section and run the script.
2. Look at `-side`, `-blend` and `-edges` yourself.
3. Walk the matching `LOCKED.md` section bullet by bullet, then the mockup's CSS for the numbers. Check:
   - every element present, in the same order;
   - every box's position and size within **4 px** of the mockup at 1920 × 1080;
   - font size, weight and colour as in the CSS;
   - corners, glass and fades as drawn;
   - interface words identical.
4. Fix what differs. Where a difference has to stay (real data is longer, a data gap, a G-decision), write it in the log's **Accepted differences** with its reason.
5. Check the two smaller sizes against section 7.

### 9.4 The states to render (77)

| Page | States (PNG names without `.png`) |
|---|---|
| Home | `01-home-top`, `01-home-scroll`, `01-home-mood` |
| Search | `02-search-empty`, `02-search-typing`, `02-search-results`, `02-search-charts` |
| Podcasts | `03-podcasts-top`, `03-podcasts-scroll`, `03-podcasts-show` |
| Radio | `04-radio-building`, `04-radio-scroll`, `04-radio-room` |
| Library | `05-library-field`, `05-library-playlists`, `05-library-podcasts`, `05-library-artists`, `05-library-list` |
| Album | `06-album-top`, `06-album-scroll`, `06-album-menu` |
| Playlist | `07-playlist-top`, `07-playlist-sort`, `07-playlist-menu` |
| Artist | `08-artist-top`, `08-artist-turned`, `08-artist-scroll` |
| Settings | `09-settings-sound`, `09-settings-playback`, `09-settings-search` |
| Full player | `10-player-player`, `10-player-lyrics`, `10-player-queue`, `10-player-menu`, `10-player-phone`, `10-player-phone-queue`, `10-player-devices`, `10-player-handoff`, `10-player-phone-lyrics` |
| Charts | `11-charts-top`, `11-charts-scroll`, `11-charts-country` |
| Encore | `12-encore-top`, `12-encore-close`, `12-encore-middle`, `12-encore-facts`, `12-encore-list`, `12-encore-end` |
| Downloads | `13-downloads-songs`, `13-downloads-albums`, `13-downloads-menu`, `13-downloads-undo`, `13-downloads-empty` |
| On this PC | `14-this-pc-songs`, `14-this-pc-albums`, `14-this-pc-menu`, `14-this-pc-empty` |
| History | `15-history-list`, `15-history-pc`, `15-history-search`, `15-history-clear` |
| Video | `16-video-watch`, `16-video-lyrics`, `16-video-theater`, `16-video-clean`, `16-video-settings` |
| Mood and genre | `17-mood-mood`, `17-mood-scroll`, `17-mood-genre` |
| See all | `18-see-all-albums`, `18-see-all-songs`, `18-see-all-videos`, `18-see-all-artist` |
| Wi-Fi sync | `19-wifi-sync-page`, `19-wifi-sync-pair`, `19-wifi-sync-sheet`, `19-wifi-sync-remote` |

---

## 10. Building blocks to make once (Track 1) and reuse everywhere

Search the kit before writing anything new: `$D/ui/kit/`, `$D/ui/glass/` and `$D/ui/screens/ScreenComponents.kt`. Extend an existing component when it already does most of the job. Otherwise create the component in `$D/ui/kit/Redesign*.kt`. Every component reads tokens only.

| Component | What it is (mockup source) |
|---|---|
| `PageTitleRow` | The 64-high title row at y 34: title (44 / 700), optional trailing content (pills, buttons), the account picture (48). `shell.css .top`, `.title`, `.avatar`. Carries `pageTitleFocus`. |
| `BackButton` | The 48 round glass back at (38, 34). `13-downloads.html .back`. |
| `ShelfHeading` | 48 high: heading (24 / 700, −0.6) and the trailing "See all" (15 / 600, muted) or a Play all pill. `shell.css .head`. |
| `RoundPillButton` | 40 high, half-height corners, black 20 % (`PageColour.button`), 1 px white 8 % rim, icon 22 and label 15 / 600. `.playall`, `.pillbtn`. Variants: white (Play) and pink (Listen, Play in a card). |
| `RoundIconButton` | 48 round, black 20 %, the page's `.circ` buttons (Shuffle, Save, More). |
| `KindPills` | A row of pills with optional counts; the chosen one white with dark text. Used by Search, Library, Downloads, On this PC, History, Charts, mood pages, See all and Podcasts genres. Read `05-library.html`'s pills for the exact look. |
| `SortChip` + `SortMenu` | The sort chip and its pop-out, with the chosen entry ticked in pink and greyed entries (`07-playlist.html` sort state). |
| `PopOutMenu` | The grey pop-out glass, 28 corners, rows 46–48 with a 20 icon. Variants: dividers, a destructive red row, a value on the right, a sub-menu opening to the side (`10-player.html` menu state). Built on `RiffGlassPopup` / `RiffGlassMenuRow`. Placed against its anchor exactly as each mockup's script places it. |
| `SongRow` | 60 high, 48 cover (corners 8), title (15 / 600, −0.25) and second line (13, muted), trailing columns, time (13, tabular), menu. Playing: pink title, moving bars over the cover. Variants:<ul><li>60 with a number (album)</li><li>64 with Album / Added / Time columns and headings (playlist)</li><li>60 with a 44 cover (On this PC, History)</li></ul>`shell.css .song`, and each page's CSS. |
| `PlayingBars` | The moving bars over a cover. `// motion: music-timed`. |
| `CoverCard` | Cover (corners 12; round for artists), title (15 / 600) and line (13, muted); a white play button on hover. `shell.css .card`. |
| `CoverShelf` | A horizontal shelf of `CoverCard`s with "N across" (section 7). |
| `CollectionPicture` | The album-type page's left picture: the cover (or a 2×2, or a 3×3 grid) fading into the page colour on its right and lower edges, staying put while the right side scrolls. `06-album.html`. |
| `CollectionHeader` | The centred block over the picture's foot: title (56), the line that opens the artist (26), meta lines, then Shuffle (round), Play (wide white pill written in the page colour) and Save or the page's third button. |
| `GlassCard` | Panels with 28 corners (Arriving, Wi-Fi sync panels, the video panel). |
| `FrostedDialog` | The phone's frosted dialog (History's Clear, Wi-Fi pairing). Built on `RiffGlassDialog`. |
| `UndoToast` | Over the list, above the player bar (`13-downloads.html` undo state). Built on `UndoNotices.kt`. |
| `SwitchTile` / `LinkTile` / `SliderTile` | Settings tiles (`09-settings.html`). Built on `RiffLiquidSwitch` / `LiquidSlider`. |
| `AzRail` | The A–Z rail at the right edge, `right: 2px` (`14-this-pc.html`, `05-library.html` list). |
| `DayDivider` / `YearDivider` | History's day heading with Play this day; See all's year divider (`18-see-all.html` artist). |
| `PageGround` | The grounds:<ul><li>dark glow (default);</li><li>the cover's colour (album, playlist, artist, Encore);</li><li>a fixed colour (Downloads teal, Podcasts `#0C0C0F`, mood and genre tiles);</li><li>the mood tint (Home).</li></ul>`$A/PageColour.kt`, `$A/AmbientTheme.kt`. |

Each component gets a focused test in `$T/ui/` that renders it offscreen at 1920 × 1080 and asserts its node bounds (via the same semantics tree `AuditSweep` reads) against the mockup numbers, within 1 dp.

---

## 11. The log

Create `docs/desktop/redesign-v2/IMPLEMENTATION-LOG.md` at Track 0. It is the only file you write in `$M`. It has these parts, kept current at every task:

1. **Progress**: one row per task: id, state (Not started / In progress / Done), commit, date.
2. **Accepted differences**: render name, element, difference, reason.
3. **Data gaps** (section 8): page, element, why, what would make it possible.
4. **Changed tests** (rule 3.7): test, old assertion, new assertion, why.
5. **Plan corrections** (rule 3.8): what the plan said, what the code showed, what you did.
6. **Questions for the owner**: anything not settled here. Stop the affected task and go on with the next task that does not depend on it.

---

## 12. The tracks

Work them in order. Within a track, work the tasks in order. Each task ends with:

- its gallery states rendered and compared (section 9.3);
- its focused tests green;
- `DesignLintTest`, `MotionLintTest`, `AccessibilityAuditTest` and `KeyboardAndMotionAuditTest` green;
- the log updated;
- a commit (G1).

Each track ends with `python scripts/quality/verify.py --lane desktop`.

### Track 0: Groundwork

**T0.1 Branch and log.** Create the branch (G1). Create the log (section 11). Render all 77 locked mockup states once with headless Edge into `artifacts/desktop/redesign-v2/mock/` (section 1) and confirm they match the committed PNGs (identical size; the same picture). This proves your rendering path matches the owner's.

**T0.2 Gallery and comparison.** Build `RedesignGallery`, `RedesignFixtures` (start with the shell and Home's data) and `compare.py` (sections 9.1 and 9.2). Render today's app for `01-home-top` and run the comparison. Expect large differences: this is the baseline. Commit the tooling.

**T0.3 Inventory.** For each of the 19 sections, list in the log the desktop files that draw it today and the phone files `LOCKED.md` names. Start from this table and correct it from the code:

| Section | Desktop files today (`$D/…`) |
|---|---|
| Shell | `DesktopWorkspace.kt`, `NavigationSidebar.kt`, `ui/shell/TitleBar.kt`, `ui/shell/StageInsets.kt`, `ui/shell/PlayerBar.kt` (unchanged), `ui/theme/ShellBackdrop.kt`, `ui/theme/LivingGlow.kt`, `WindowsChrome.kt` |
| Home | `ui/screens/HomeStage.kt`, `ui/screens/SpeedDial.kt`, `ui/screens/HomeMoods.kt`, `ui/screens/EncoreMixShelf.kt` |
| Search, Charts | `ui/screens/SearchStage.kt`, `ui/screens/SearchInput.kt`, `ui/screens/SearchDropDown.kt`; Charts is new |
| Podcasts | `ui/screens/PodcastsStage.kt` (`PodcastFilm`, `PodcastShowPage`) |
| Radio | `ui/screens/RadioStage.kt` (`RadioBuilding`, `RadioRoom`) |
| Library | `ui/screens/LibraryStage.kt`, `LibraryTiles.kt`, `LibraryCollections.kt`, `LibraryTable.kt`, `LibraryTables.kt`, `ui/kit/DriftField.kt`, `ui/kit/DriftLayout.kt`, `LibraryTools.kt` |
| Album, Playlist | `ui/screens/CollectionStage.kt`, `CollectionPage.kt`, `ImmersiveCollection.kt`, `CollectionState.kt` |
| Artist, See all | `ui/screens/ArtistStage.kt`, `ArtistPage.kt`, `ArtistShelfStage.kt`, `CatalogPage.kt`, `CatalogBrowserStage.kt` |
| Mood and genre | `CatalogBrowserStage.kt`, `CatalogPage.kt` |
| Settings, Wi-Fi sync | `ui/screens/SettingsHome.kt`, `SettingsStage.kt`, `WifiSyncStage.kt`, `DiagnosticsStage.kt` |
| Full player | `ui/screens/FullPlayer.kt`, `Turntable.kt`, `FullPlayerBackdrop.kt`, `PhoneLyricsStage.kt`, `ui/player/PlayerPanels.kt`, `QueuePanel.kt`, `RemotePhonePlayer.kt`, `ui/lyrics/LyricsPanel.kt` |
| Video | `ui/player/FullScreenPlayer.kt`, `ui/player/PlaybackMode.kt` |
| Encore | `ui/screens/EncoreStage.kt`, `EncorePage.kt`, `HeapPhysics.kt`, `DesktopEncore.kt` |
| Downloads | `ui/screens/DownloadsStage.kt`, `DesktopDownloads.kt` |
| On this PC | `LibraryStage.kt` (the Songs tab), `LibraryScanner.kt`, `desktop-data` |
| History | `ui/screens/SelectionHistoryStage.kt`, `DesktopEncore.kt` (`selectingHistory`) |

### Track 1: Foundation

**T1.1 Font.** Replace the font with SF Pro Display (section 5.2).
- In `desktop/build.gradle.kts`, `copyRiffFont` copies the three `sf_pro_display_*.otf` files from `app/src/main/res/font/` into `generated/riffResources/fonts`. It no longer copies Satoshi or Inter.
- `RiffTypography.kt` registers the one family (`InterDisplayFamily` and `InterFamily` both resolve to it; you may rename them, updating every reader).
- Update `RenderingContractTest.bundledFontRemainsIdentical` to hash the three SF Pro files against their bundled copies, and to assert that Satoshi and Inter are not bundled.
- Keep `copyFontLicense` accurate. Before this task, check whether the repository has an SF Pro licence file the Android build ships; if it does, ship the same one; if not, write that as a question for the owner in the log and go on.

**T1.2 Tokens and helpers.** Add `mockSp`, the colours in section 5.3, and `RiffRedesignShell`. Read every number from `shell.css`.

**T1.3 Routes and navigation.**
- Add the routes to `WorkspaceRoute` (`$D/WorkspaceModels.kt`): `Charts`, `ThisPc`, `History`, `Browse` (mood and genre pages), `SeeAll`, `WifiSync` and `VideoPlayer`. Each gets a label that matches its page title.
- Add `RouteArgs` fields for what each needs: the browse ID and params, the shelf name and source, the country, the history scope, and the origin section (section 6).
- Wire each route into the `when` in `DesktopWorkspace.kt`, with a placeholder page that shows its title, until its track builds it.
- Add their commands to `DesktopCommand` and `NavigationController` the same way `OpenAlbumDetail` works. Extend `NavigationControllerTest`, `RouteHostTest` and `RouteUiTest` for them (`RouteContractTest` is about audio routes; leave it alone).
- Apply G7: `Discover` leaves navigation and redirects to `Search`.

**T1.4 The rail and the Search button.** Replace `NavigationSidebar` with `RiffRail` (new, `$D/ui/shell/RiffRail.kt`) and `RiffSearchButton` (section 6).
- The sidebar's other contents go per G6 and G8. Move every entry point the sidebar held to its new home, and list the moves in the log.
- The rail tabs are the first stops for Tab (`firstSidebarEntryTakesFocusAtStart` keeps its intent).
- Clicking a tab opens that section's top page and lights it.
- Update `SidebarTest`, `SidebarDockTest`, `SidebarScrollTest` and `KeyboardAndMotionAuditTest` per rule 3.7.

**T1.5 The title bar.** Apply G2 in `TitleBar.kt`, `RiffDesktop.captionRowHeight` and `titleBarHeight`, and `WindowsChrome.kt` (hit-testing and the drag area). The page no longer starts below a bar: pages start at the window's top, and their own layout puts the title at y 34. Update `TitleBarTest` and `MaximizedOverhangTest` per rule 3.7.

**T1.6 Page frame, grounds and fades.** Replace `StagePageFrame`'s clearance logic with the frame in section 6 (content from 140, edge 40) for every route. Make `PageGround` (section 10) and apply the dark glow geometry. Add the top and bottom fades.

**T1.7 The building blocks.** Build every component in section 10, each with its bounds test. Render a test-only "kit sheet" page in the gallery (`00-kit.png`) showing every component and variant, so later tasks can see them at a glance.

**T1.8 Shell check.** Render `01-home-top` with Home still old but the new shell around it. Compare the rail, the Search button, the title row, the bar and the ground with the locked PNG, and fix them until they match within 4 px.

### Track 2: Home

**T2.1** Build Home to `LOCKED.md` "Home" and `$M/01-home.html`, from top to bottom: the title row, the greeting with the Moods button, the speed dial beside Mixed for you, Quick picks, then YouTube Music's shelves in the phone's order. The phone's references are `$A/HomePage.kt` and `$A/HomeShelves.kt`.
- **Speed dial:** one 3×3 page of 128 tiles, 14 apart, corners 13, titles on a dark fade, pins on pinned tiles. Pages scroll vertically, with the dots in a column beside the grid.
- **Quick picks:** four pages of four rows side by side, with Play all; the playing song shows moving bars.
- **Forgotten favourites:** grey until in view (track visibility through the lazy list's layout info).
- **Mood (`01-home-mood`):** the greeting becomes the mood's name, and the button turns white and reads "Moods ×". The speed dial and the mixes go. The page takes the colour of the cover in view, darkened until second lines reach 4.5:1, with a 30 % black fade to the bottom, eased over 500 ms. The mood's own shelves fill the page.

Render the three states.

### Track 3: Search and Charts

**T3.1 Search, before typing** (`02-search-empty`). The 960-wide glass field at the top; the kind pills (All, Songs, Videos, Albums, Artists, Playlists, Podcasts), then, set apart, **Lyrics in downloads**; Recent finds beside Recent searches (× on each, Clear on the heading); Moods & genres tiles, each in the colour of its songs with a tilted cover; New releases. Moods and New releases come from the Explore browse IDs (section 8).

**T3.2 Typing** (`02-search-typing`). Suggestions drop from the field in the grey pop-out glass, the untyped part in bold, then three quick results (song, artist, album). The page behind is dimmed. Keep `SearchFieldEchoTest` and the search timing tests green.

**T3.3 Results** (`02-search-results`). The best match as a large card in its cover's colour (Play in pink, Shuffle, More), Songs beside it with lengths and menus, then Artists, Albums, Videos, Playlists and Podcasts. On All, a pill scrolls to its row. Keep `SearchBestSongTest` and `SearchSortTest` intent.

**T3.4 The Charts shelf on Search** (`02-search-charts`). Under New releases: Charts with a country pill and See all; three short lists side by side (Top songs, Trending, Top artists round). Each row: the rank; its move (up in Mint, down in Coral, "–" unchanged, NEW in pink) only if the provider gives movement (section 8); the cover; title and artist.

**T3.5 The Charts page** (`11-charts-*`). Build it to `LOCKED.md` "Charts".
- The head and the jump pills.
- Top songs: number 1 as a card in its cover's colour, beside numbers 2–15 in two columns.
- Top music videos: 330-wide 16:9 pictures with the rank large on the picture.
- Top artists: round 160 covers with a large faint rank behind.
- Trending.
- The country menu: "Find a country", Global, then A–Z, the chosen one ticked in pink.

The country choice persists in settings (`SettingsStore`).

### Track 4: Library, On this PC, Downloads, History

**T4.1 Library** (`05-library-*`), to `LOCKED.md` "Library".
- **Head:** the round head buttons (Shuffle all, or New playlist on Playlists, with G8's pop-out), the field / list switch, History and the account picture.
- **Shortcut tiles:** Downloads, On this PC, Encore with this week's time.
- **Kind pills** with counts.
- **The Drift field**, every kind in it with its shape and kind badge. Extend `ui/kit/DriftField.kt` and `DriftLayout.kt`, widened for the window. The phone's reference is `$A/DriftField.kt` / `DriftLayout.kt`.
- **The list view**, with its A–Z rail.

Keep `LibraryTabsTest`, `LibraryTableTest` and the large-library benchmarks green.

**T4.2 On this PC** (`14-this-pc-*`), a new page on route `ThisPc`, to `LOCKED.md` "On this PC".
- Folder cards with their three states (Watching / Scanning with counts and a pink bar / Can't reach the drive).
- The dashed Add music folder card; a folder dropped anywhere on the page adds it (`RiffDragAndDrop.kt`).
- The pills; the Table with the quality badge; Albums seven across; the song menu with Show in Explorer, Edit song details, File details and Hide from Riff (red); and the empty drop zone with its exact words.

Library's old Songs tab and its List / Table / Drift switch move here. Keep substring search semantics (`"bea"` matches "Beat It", "Love Beats", "Unbearable").

**T4.3 Downloads** (`13-downloads-*`), replacing `DownloadsStage.kt`, to `LOCKED.md` "Downloads".
- The left picture (3×3 grid fading into teal) with the badge, the titles, the totals, Shuffle / Play / Change folder, and the folder with its free-room bar.
- The Arriving card: rows with progress rings (pink downloading, grey paused, coral failed), the phone's status words, and row actions. The card folds away when empty.
- The kind pills, search and sort; Songs as the playlist page lists them; Albums four across with "All here" or "Downloading".
- The song menu, with Remove download (red) leading to the Undo toast; and the empty state.

**T4.4 History** (`15-history-*`), on route `History`, replacing `SelectionHistoryStage.kt`, to `LOCKED.md` "History".
- The mint lock line, with the counts and the scope chips (YouTube Music / On this PC); search and Clear.
- The 14-day strip.
- Plays grouped by day, with Play this day; ×N for repeats; where each play came from (section 8).
- Search, with matches underlined in pink.
- The Clear dialog with its ranges and exact words.

Keep `HistoryPrivacyScopesTest` and the D31 privacy scopes exactly: a signed-in history never shows another account's plays. Encore's "History" and Library's History button open this page.

### Track 5: Album, Playlist, See all, Mood and genre

**T5.1 Album** (`06-album-*`), to `LOCKED.md` "Album page".
- The left cover, the window's full height and 900 wide, fading into the page colour; it stays put while the songs scroll.
- Back at the window's edge; the collection menu at the cover's top right.
- The centred title block, and Shuffle / Play / Save.
- On the right: the description (three lines, More), Download all songs, the search and sort, the numbered songs (plays, length, menu, playing in pink with bars, liked with ★), the release facts and the album shelves.
- The song menu, exactly: Download song, Add to playlist, Add to queue, Start radio, then Go to artist, Send to phone, History in Encore.

**T5.2 Playlist** (`07-playlist-*`), to `LOCKED.md` "Playlist page".
- The 2×2 cover for the account's own playlists.
- Rows 64, with the Album / Added / Time columns and headings.
- The sort menu with its greyed rules and the "Voting not available for this playlist" line.
- The playlist menu: Rename and Delete only for editable playlists, never for Liked songs or Episodes for later.
- Remove from playlist, with its undo behaviour.

Keep `RemovePlaylistSongTest` and `CollectionSaveHostTest`.

**T5.3 See all** (`18-see-all-*`), on route `SeeAll`, to `LOCKED.md` "See all pages".
- The head with the source and count, sort, and paging as the page scrolls (a small pink spinner, "Loading more").
- Albums seven across; Songs in two columns with Shuffle and Play all; Videos five across; an artist's records under year dividers, with the Grid / Posters / Drift switch.

Every shelf's "See all" in the app opens it, with the shelf's origin lit in the rail. The artist records wall (T6.3) stays as that switch's views.

**T5.4 Mood and genre** (`17-mood-*`), on route `Browse`, to `LOCKED.md` "Mood and genre pages".
- The tile's ground colour; the head (MOOD / GENRE, the name at 96 / 800, one line, Play a {mood} mix and Shuffle); the fan of three covers (230; turned −10°, 3° and 14°).
- The pills of sub-kinds YouTube sends.
- The mood shelves, or the genre shelves with Through the decades tiles (330 × 160).

Search's mood tiles open it. Home's Moods button still filters Home.

### Track 6: Artist

**T6.1** Build the artist page (`08-artist-*`) to `LOCKED.md` "Artist page".
- **Hero:** 450 high, the name at 92, the audience line, Play / Shuffle / Radio.
- **Top songs:** rows of 72 on their cover's colours, with play-count bars against the most played.
- **Records:** the sleeve-and-disc shelf with drag and arrow keys; clicking the front record turns it over (`08-artist-turned`).
- **Name bar:** once the picture has gone, a bar in the page's colour takes the name, with Play at the right.
- **On screen:** Videos / Live shows chips; the first video large, the next four in a 2×2.
- **The rest:** the other shelves; Fans also like (round 150) beside About.

The phone's references are `$A/ArtistPage.kt`, `ArtistSongs.kt`, `RecordShelf.kt` and `RecordDetails.kt`. Keep `ProviderDetailLayoutTest` intent.

### Track 7: Podcasts and Radio

**T7.1 Podcasts** (`03-podcasts-*`), to `LOCKED.md` "Podcasts".
- The `#0C0C0F` ground under the front episode's colour; the genre pills.
- The stage: an 800-wide front episode in a loop, with two on each side turned away.
- The film strip across the full width, with frames, sprocket holes, chapter ticks and the fixed pink needle; dragging it looks inside. Under it: From the start, Watch, Listen.
- Carry on (three across); the "How long have you got?" ruler; the turning Shows; the topic shelves; Find a podcast.
- **The show page** (`03-podcasts-show`).

Episodes play through the player bar; the redesign draws no separate episode player. The existing `PodcastFilm` and `PodcastShowPage` are adjusted, not rewritten, where they already match.

**T7.2 Radio** (`04-radio-*`), to `LOCKED.md` "Radio".
- **The building:** the sky by the time of day, with the title, the count on air, the sun or moon and the roof line; the floor pills; the brick wall with ledges; the floors in the locked order; windows eight across, the biggest station spanning four over two floors, the playing station framed in pink, channels off air with curtains drawn; the shop at street level.
- **The room** (`04-radio-room`): the player's place, with no player bar. The live picture fills the window. Down arrow and More at the top. The bottom centre holds the station block, the transport, Listen / Watch, and the output with a volume slider (`AudioOutputControls` on the phone).

The existing `RadioBuilding` and `RadioRoom` are adjusted to the locks.

### Track 8: The full player and Wi-Fi sync in it

**T8.1 Player** (`10-player-player`, `10-player-menu`), to `LOCKED.md` "Full player".
- **The split:** 960 | 960, the cover filling the left half and fading right. The right half sits on the living backdrop.
- **Corners:** close at the top left, the mini player at the top right.
- **The record:** the turntable with its label, grooves, tonearm and the tagged part rings, the part playing lit (`Turntable.kt`).
- **The controls:** the phone's column, 600 wide, spread down to about 60 from the bottom. In order: the format line; title 30 and artist with the like star and More; the swept lyric line; the seek line with "High quality"; the transport; volume; the three labelled cells (Lyrics, the output, Queue); Up next.
- **The More menu** and its Playback tools sub-menu, exactly as listed.

The player bar is not drawn while it is open; the rail and Search button stay. Read the right half's absolute positions in `10-player.html` (`.deck` top 56, height 440; `.ctl` left 140, width 600, top 548).

**T8.2 Lyrics and queue** (`10-player-lyrics`, `10-player-queue`).
- **Lyrics:** headed by the song and artist, with one glass group (Automatic, Translate, timing, Share). Lines at 50; the sung line at 60 with a soft glow, lit word by word; three dots for a gap.
- **Queue:** covers 80 down to 48 by how soon each song plays; start times and "in N min"; drag handles, and remove on hover; Autoplay with New batch.
- **The strip:** the slim glass strip at the bottom with both panels.

Keep `QueuePanel` drag, `HostQueueEditTest` and the lyric timing tests green.

**T8.3 Wi-Fi sync in the player** (`10-player-phone`, `-phone-queue`, `-devices`, `-handoff`, `-phone-lyrics`), to `LOCKED.md` "Wi-Fi sync", its player bullets. The behaviour already exists in `FullPlayer.kt` (`OutputChooser`, `RemotePhonePlayer.kt`, `PhoneLyricsStage.kt`, `projectedPhoneOutput`, `remotePhoneOutput`); restyle it to the locks:
- **Controlling the phone:** the phone's song; the pink "Playing on {phone} · {time}" line; Phone volume; the pink output cell named for the phone; "Up next on {phone}". A "Controlling {phone} · Play here instead" pill sits beside close, at x 104.
- **The phone's queue:** "Up next on {phone}", with "changes go to the phone", the phone's times in the strip and the pink phone label.
- **The device sheet**, opened from the output cell, above it: Control This PC | {phone}; the slide to move; Project lyrics with the phone's name; Play on the outputs. The same sheet opens from the player bar's output button (T9.2).
- **The More menu:** "Continue on {phone}" for each connected phone.
- **The phone's lyrics on this PC:** "From {phone}", "Back to {this PC's song}", and the strip's "Here: {song}".

Keep the desktop's sync tests green: `$T/sync/WifiSyncUiTest.kt`, `DesktopSyncPlaybackTest.kt` and `DesktopSyncEndToEndIntegrationTest.kt`.

### Track 9: Settings and Wi-Fi sync

**T9.1 Settings** (`09-settings-*`), to `LOCKED.md` "Settings".
- **Left (600 wide):** the phone's opening page: the account card; the Quick switches, solid pink while on (Automix, Boost, Saver, At sign-in); Search settings; the Moods tile; the eight section tiles in their colours; the version line.
- **Right:** every section on one continuous page, tiles three across that fill every row. The large tiles only where the lock places them (Volume booster dial, Equalizer bands, Blend between songs).
- **Search** (`09-settings-search`): matching sections stay lit, the setting named and the word marked in pink.

Every setting the app has today keeps a tile. Settings sections not named in the lock (Shortcuts, Scrobbling, Data transfer, Desktop) follow the same tile rules inside the eight sections, by the phone's grouping (`$A/SettingsBento.kt`). Record the mapping in the log. Keep `SettingsRowsTest`, `SettingsScrollEndTest` and `SettingsStoreTest`.

**T9.2 Wi-Fi sync page** (`19-wifi-sync-page`, `-pair`, `-sheet`, `-remote`), on route `WifiSync`, opened from Settings → Devices.
- The page, panels and wording as locked; `WifiSyncStage.kt`'s existing wording is kept wherever the lock repeats it.
- **The pair:** the PC and phone joined by the dotted mint arc and the network's name. Sync now, Copy settings, Control the phone, Forget (red).
- **The side panels:** Pair another phone, and Connection with Diagnostics.
- **The five rows of what stays in step,** each with its time and switch.
- **"When the phone plays here".**
- **The pairing dialog:** the QR (`RiffWifiPairing` and zxing already exist), the code, the time left, the Allow prompt.
- **The player bar's output button** opens the device sheet (`-sheet`).
- **The player bar as the phone's remote** (`-remote`): the pink edge, "Playing on {phone}", transport, the phone's volume and Play here instead. This is the one approved change to `PlayerBar.kt`'s look; it applies only while this PC controls a phone.

Several paired phones: the pair panel shows the focused phone, with a switcher in the panel's head (the existing paired-phone list); write how you did it in the log.

### Track 10: Encore

**T10.1** Build Encore (`12-encore-*`) to `LOCKED.md` "Encore": the phone's 0.46.0 Encore at about 1.3× its size, every part in the phone's order and look. The references are `$A/EncoreScreen.kt` and its parts, and `docs/prototypes/0.46.0/encore-heap.html`.
- **The head** beside the heap; the periods; numbers large with small units; the kinds as chips; the comparison line; the goal bar.
- **The heap**, kept low under the head, with tap-up-close (`12-encore-close`) and drag.
- **The pairs under it:** the biggest day beside the hour; "Only you did this" with three acting fact cards; top albums beside Every day; "You used to love these" beside the coins; the next coin; "Now play it back".

The existing `EncorePage.kt` and `HeapPhysics.kt` are adjusted. Riff Wrapped / Toybox stays out (its story ring is not part of the desktop).

### Track 11: The video player

**T11.1** Build Watch and Theater (`16-video-*`) to `LOCKED.md` "Video player", under G3 and G4.
- **The top:** close; the Song | Video switch (hidden for music while G3 is no); the mini player.
- **Watch:** the picture 1300 × 731 with 24 corners; the controls under it; the info and actions; the panel with Up next / Lyrics / Related.
- **Theater:** the existing `FullScreenPlayer.kt` behaviour (controls fade after 3 s; Space, Left / Right 15 s / 30 s, Escape; the storyboard over the timeline), restyled to the locks.
- **Controls faded:** the thin pink progress line, and captions from lyrics.
- **The Theater sheet**, with exactly the rows section G4 allows.

What already plays with a picture opens in Watch, the new default. Theater is reached from Watch's button and full screen.

### Track 12: Clean-up and the lanes

**T12.1** Delete what nothing reads: old screens, tokens and components the redesign replaced. The lints' budgets shrink as a result; lower them in the same change. `auditWalk` must press every control without a crash.

**T12.2** Render the whole `redesign-v2` gallery (all 77 states and both smaller sizes). Run the comparison and close every open difference (fix it or accept it in the log).

**T12.3** Run `python scripts/quality/verify.py --lane desktop`, then `python scripts/quality/verify.py --lane pr` with the machine alone. Stop the daemons after. Record the results in the log.

**T12.4** Write the hand-over at the end of the log:
- what was built;
- the accepted differences;
- the data gaps;
- the changed tests;
- questions for the owner;
- the commits, in order.

### Track 13: Owner screen check (waits for the owner)

Only when the owner lifts the screen hold:

- run the app;
- walk every page at 1920 × 1080 with the owner;
- note what the owner asks to change;
- fix it with the same rules.

The redesign is finished when the owner accepts it.

---

## 13. Things that are easy to get wrong

- **Text size.** Forgetting `mockSp` makes every text 12 % too big. Check the first render of each page for it.
- **Placeholder content.** A mockup name in main code. Search `desktop/src/main` for "Nova Ferreira", "Glass Harbour", "Mira", "Kito Mae", "Home-5G", "Lantern Season", "Odessa Vale" and "Arjun" before every commit; there must be no hits.
- **Pink.** Only "pressable and on". A heading, an icon at rest or a decoration is never pink.
- **The player bar.** It stays exactly as it is, except the remote state (T9.2). It is hidden for the full player, the Radio room and the video player.
- **The rail.** It is lit by origin, not by route. An album opened from Search lights Search, not Library.
- **Menus.** The exact rows, in the exact order, with the exact words from `LOCKED.md`. Missing actions are hidden (section 8), never shown disabled, unless the lock shows them greyed.
- **Glass.** Glass is drawn only by the kit. A translucent `background()` on a clipped box is the warned stand-in; do not add new ones.
- **Scroll containers.** Only `RiffLazyColumn`, `RiffLazyRow` and `riffVerticalScroll`.
- **Hover-only controls** (row play buttons, remove in the queue) must also be reachable by keyboard focus, and named.
- **Reduced motion.** Every new animation must honour `LocalMotionPolicy`.
- **The state of a page** lives in the host snapshot or the navigation entry, never in a test-only flag.
