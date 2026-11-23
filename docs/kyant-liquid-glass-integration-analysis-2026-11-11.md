# Kyant Liquid Glass integration report

**Research date: 11 November 2026**  
**Status: proposed plan; nothing implemented**

## 1. Executive summary

**Integrating Kyant’s Backdrop renderer into Riff is technically feasible. The recommended approach is a hybrid: use the official Maven library and adapt selected demonstration components to Riff’s existing architecture.**

This is a renderer migration. Riff already has live background capture, GPU refraction, animated navigation lenses, glass sliders and switches, popup sampling, and accessibility and thermal fallbacks. Replacing those systems indiscriminately would risk losing behavior that has already been tested and approved.

The main findings are:

| Finding | Implication |
|---|---|
| The downloaded source is **AndroidLiquidGlass 2.0.1** | Use this source version when adapting examples. |
| Official GitHub and Maven Central identify **2.0.1** as the latest published release | Target `io.github.kyant0:backdrop:2.0.1`, subject to dependency verification. |
| Riff uses Kotlin **2.4.10**, AGP **9.4.1**, Gradle **9.8.2**, and compile SDK **37** | No obvious Kotlin or Android build-tool migration is required. |
| Riff’s Compose BOM selects core Compose **1.11.4**; Backdrop 2.0.1 uses Compose Multiplatform **1.12.0** | Compose alignment is a prerequisite, not a detail to leave to incidental transitive resolution. |
| Riff supports API **31+** | Android 12 retains genuine Backdrop blur and color processing; refraction requires API **33+**. |
| Backdrop contains rendering primitives, not production-ready buttons or sliders | Riff must own component behavior, semantics, styling, and accessibility. |
| Riff recently experienced a native crash from recursive glass capture | Every capture relationship must be explicitly acyclic. |
| Riff already misses its documented frame budgets on the owner’s phone | Backdrop must demonstrate acceptable comparative performance; faster rendering cannot be assumed. |

Official release evidence: [Kyant 2.0.1 release](https://github.com/Kyant0/AndroidLiquidGlass/releases/tag/2.0.1), [Maven Central package](https://central.sonatype.com/artifact/io.github.kyant0/backdrop), and [published Android dependency metadata](https://central.sonatype.com/artifact/io.github.kyant0/backdrop-android).

**Safest first milestone:** one reusable Kyant-rendered button in the existing diagnostic glass gallery, over a controlled moving background, without changing production navigation, playback controls, or popups.

In ordinary language: replace the glass-making machinery behind one isolated control first. Keep Riff’s existing behavior intact while proving that the new machinery draws correctly and performs acceptably.

---

## 2. Current application architecture

### 2.1 Modules, source sets, and ownership

The active Android Gradle project contains:

| Module/source set | Responsibility |
|---|---|
| `:app` | Android application, Compose UI, media services, storage, provider integration |
| `:benchmark` | External Macrobenchmark and Baseline Profile tests |
| `app/src/main` | Shared implementation for both editions |
| `app/src/riff` | Neutral implementations and reduced-edition seams |
| `app/src/plus` | Plus-only functionality, libraries, models, and rules |
| `app/src/verification` | Nonproduction visual and instrumentation hosts |
| `app/src/benchmarkFeed` | Fixture-backed benchmark environment |

Both editions retain the same application package and signing identity. Shared glass rendering belongs in `app/src/main`; this task does not justify moving Plus functionality into shared code.

The workspace also contains desktop-related material, but the inspected root Android settings include only `:app` and `:benchmark`. Desktop integration is outside this report.

Sources: [settings.gradle.kts](</C:/Volume D/Riff/settings.gradle.kts>), [app/build.gradle.kts](</C:/Volume D/Riff/app/build.gradle.kts>), [architecture documentation](</C:/Volume D/Riff/docs/quality/architecture.md>).

The principal runtime ownership is:

```text
MainActivity
  └─ RiffApp
      ├─ ShellModel / screen navigation
      ├─ PlaybackGateway / MediaController
      ├─ accessibility, motion, haptics, glass policy
      ├─ ShellScene
      ├─ floating shell chrome
      └─ player, lyrics, menus, sheets and popups

AppContainer
  ├─ provider/session/catalog/library services
  ├─ local state and repositories
  └─ background application work

MusicPlaybackService
  ├─ Media3 players and MediaSession
  ├─ queue/recovery/persistence
  └─ audio transitions and edition-specific processing

SolverService
  └─ separate challenge-solving process
```

Glass should remain a presentation concern. It should not introduce ownership of players, repositories, account mutations, or service state.

### 2.2 Verified versions

| Item | Riff configuration |
|---|---|
| Application version | Unreleased `0.30.0`, version code `36` |
| Kotlin | `2.4.10` |
| Compose compiler plugin | Kotlin-aligned `2.4.10` |
| Android Gradle Plugin | `9.4.1` |
| Gradle wrapper | `9.8.2` |
| Compose BOM | `2026.06.01` |
| Core Compose UI/Foundation/Runtime/Animation selected by cached BOM | `1.11.4` |
| Material 3 selected by cached BOM | `1.4.0` |
| Activity Compose | `1.13.0` |
| Compile SDK | `37` |
| Target SDK | `36` |
| Minimum SDK | `31` |
| Java/Kotlin bytecode target | JVM `17` |
| Documented build JDK | JDK `21` |

These are source and cached-metadata findings, not the result of a new dependency-resolution run.

Sources: [version catalog](</C:/Volume D/Riff/gradle/libs.versions.toml>), [Gradle wrapper](</C:/Volume D/Riff/gradle/wrapper/gradle-wrapper.properties>), [Gradle properties](</C:/Volume D/Riff/gradle.properties>), [build configuration](</C:/Volume D/Riff/app/build.gradle.kts>), [README](</C:/Volume D/Riff/README.md>).

**API 30 remains out of scope.** The existing branch name does not alter the explicitly supported API 31 floor.

### 2.3 Dependencies and graphics systems

Relevant existing dependencies include:

- Compose UI, Foundation, Material 3, extended icons, tooling and UI testing.
- Coil **3.3.0** for artwork.
- Media3 **1.11.1**, including playback, session, HLS, inspection and Cast.
- Ktor **3.6.0**, OkHttp and InnerTubeX **0.11.2**.
- Profile Installer **1.4.1** and benchmark infrastructure.
- Plus-only ONNX Runtime, CameraX and ZXing.

The existing glass renderer uses:

- Compose `GraphicsLayer` recording.
- Android `RenderEffect`.
- Android `RuntimeShader` and AGSL.
- Compose drawing, clipping, paths, brushes and transforms.
- Custom navigation physics.
- Compose springs, tweens, crossfades and shared transitions.

I found no Backdrop dependency in the current catalog, application dependency declarations, or verification metadata.

### 2.4 Navigation and screen hierarchy

Riff uses a custom typed navigation system rather than a Navigation Compose `NavHost`.

[ShellNavigation.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ShellNavigation.kt>) defines:

- Five roots: Home, Podcasts, Radio, Search and Library.
- Typed routes for collections, artists, account, downloads, device audio, history, Encore and Settings.
- A bounded stack per root.
- Saved navigation state through `ShellModel.Saver`.

[ShellScene.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ShellScene.kt>) hosts screens with `AnimatedContent` and per-screen saveable state.

Shell presentation includes:

- Compact bottom navigation.
- A separate Search circle beside the main tab capsule.
- Floating mini player.
- Navigation rail on wider windows.
- A player pane on sufficiently wide windows.
- Predictive-back and mini-to-expanded-player transitions.

**Integration consequence:** Kyant’s bottom tabs should be treated as a rendering reference. Replacing Riff’s navigation controller or gesture model is unnecessary.

### 2.5 Theme and appearance

Riff currently has **one dark application theme**, defined by `RiffTheme` in [DesignTokens.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/DesignTokens.kt>).

Its main characteristics are:

- Black `Ink` background.
- Dark raised surfaces.
- White and muted foreground colors.
- Pink accent, with Plus-specific accent customization.
- Inter variable typography.
- Ambient gradients and artwork-derived player backgrounds.

There is no verified complete light application theme to migrate.

Kyant’s examples frequently call `isSystemInDarkTheme()`. Copying that behavior directly would be incorrect: a phone in system light mode can still display Riff’s dark UI. Adapted components must use Riff’s theme tokens.

Current stored preferences include:

- Glass intensity, default **150%**.
- Frosted glass enabled by default.
- Frost intensity, default **10%**.
- Solid/high-contrast controls.
- Reduced motion.
- Motion pace.
- Haptic enablement and strength.

Source: [AccessibilitySettings.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/AccessibilitySettings.kt>).

### 2.6 Existing reusable components

The integration should build around these existing seams:

| Component/system | Current responsibility |
|---|---|
| `riffGlass`, `GlassRole`, `GlassSpec` | Shared rendering and role-based appearance |
| `RiffBackdrop`, `rememberRiffBackdrop`, `riffBackdropSource` | Capture handles and capture registration |
| `GlassScene` | Screen-content capture for floating chrome |
| `GlassThumb`, `GlassSwitch` | Slider and switch visuals |
| `CapsuleSlider`, `ThinSlider` | Material slider behavior with custom tracks/thumbs |
| `GlassSegmented` | Animated segmented selection |
| `LiquidTabBar`, `TabLens` | Navigation rendering and lens |
| `BentoTile`, `BentoToggle` | Settings cards and switch rows |
| `frostedPopupBackground` | Cross-window glass sampling |
| `FrostedAlertDialog`, `GlassSheet`, `GlassNotice` | Dialog, sheet and notification presentation |
| `SignInGlassButton`, `signInGlass` | Sign-in glass surfaces |
| `GlassGalleryScreen` | Diagnostic visual fixture |

### 2.7 State and recomposition patterns

Riff already uses useful performance patterns:

- `rememberSaveable` for navigation.
- Snapshot-backed UI state.
- Lifecycle-aware flow collection.
- `derivedStateOf` for thresholds and visibility.
- Animation values read inside drawing or `graphicsLayer` lambdas.
- Playback position separated from broad playback state.
- Explicit composition/service/process ownership.

[GlassScene](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ShellChrome.kt:317>) deliberately keeps changing drawing state out of shell composition.

Preserve this architecture. A button press or lens movement should redraw the relevant surface, not recompose the provider feed or rebuild playback state.

### 2.8 Existing effects and important constraints

[RiffGlass.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/RiffGlass.kt>) already implements:

- Background recording and coordinate tracking.
- Blur followed by an AGSL lens.
- Depth and color dispersion.
- Rim lighting.
- Per-control sampling layers.
- Reader counts to avoid unused capture.
- Pre-draw refresh to address stale background rendering.

[FrostedPopup.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/FrostedPopup.kt>) adds screen-coordinate alignment and source-window refresh for popups.

[PlayerBackdrop.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlayerBackdrop.kt>) creates a small preprocessed artwork blur and color mesh off the UI thread. It also contains a deliberate standalone-recording solution to a previous frozen-background problem.

These are established behavior, not incidental implementation details.

---

## 3. Kyant Backdrop architecture

### 3.1 Inspected source

The downloaded repository is:

`C:\Users\KIIT0001\Downloads\AndroidLiquidGlass-2.0.1`

Relevant source roots:

- [Backdrop library](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src>)
- [Demo components](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components>)
- [Demo utilities](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils>)
- [Demo destinations](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/destinations>)

The library includes common rendering code and Android-specific implementations, alongside non-Android platform implementations. Source vendoring must account for that structure.

### 3.2 Background capture

`rememberLayerBackdrop()` creates a `LayerBackdrop` around a Compose `GraphicsLayer`.

`Modifier.layerBackdrop(backdrop)`:

1. Draws the source’s normal content.
2. Records the configured source drawing into the backdrop layer.
3. Stores its layout coordinates.
4. Clears its coordinate registration on detach.

This records Compose drawing commands. It is not a screen screenshot, `PixelCopy`, or a recurring bitmap readback.

**Important performance detail:** `LayerBackdropNode.draw()` calls normal content drawing and then records the source drawing. Riff’s current capture path instead commonly records and displays the recorded layer. Therefore, the official library cannot simply be assumed to reduce CPU work.

Source: [LayerBackdropModifier.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/backdrops/LayerBackdropModifier.kt>).

### 3.3 Sampling and coordinate handling

`LayerBackdrop.drawBackdrop()` translates the recorded source into the receiving control’s coordinate space.

It first attempts:

```kotlin
layerCoordinates.localPositionOf(coordinates)
```

If that throws, it falls back to the difference between the two coordinates’ `positionInWindow()` values.

The source itself notes unresolved positioning limitations with outer transformations.

Source: [LayerBackdrop.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/backdrops/LayerBackdrop.kt>).

**Meaning for Riff:** simple sibling surfaces are the safest starting point. Animated ancestors, player morphs, popups and dialogs need separate alignment tests.

### 3.4 Foreground rendering and compositing

`Modifier.drawBackdrop()` supplies:

- Backdrop sampling.
- Effect chaining.
- Shape clipping.
- Optional highlight.
- Optional outer shadow.
- Optional inner shadow.
- Surface tint callbacks.
- Layer transformation.
- Optional exported backdrop.

Its central drawing order is:

1. `onDrawBehind`.
2. Sampled/effected backdrop.
3. `onDrawSurface`.
4. Normal component content.
5. `onDrawFront`.

Decorative modifier nodes surround this rendering. The receiving content is placed with an offscreen, shape-clipped layer.

Consequently, text and icons drawn as normal content remain sharp; the backdrop receives blur and refraction.

Source: [DrawBackdropModifier.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/DrawBackdropModifier.kt>).

### 3.5 Blur

`blur(radius, edgeTreatment)`:

- Uses a Compose `BlurEffect`.
- Accepts radius in **pixels**.
- Defaults to `TileMode.Clamp`.
- Does nothing for nonpositive radius.
- Checks RenderEffect availability.
- Adjusts sampling padding according to the existing effect chain and edge treatment.

Padding is managed by the library’s effect scope. Riff should not mechanically reuse its current `glassReach()` calculation on top of Kyant’s padding.

Source: [Blur.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/effects/Blur.kt>).

### 3.6 Refraction and depth

The lens shader uses a rounded-rectangle signed-distance field:

- It identifies the distance from each pixel to the shape boundary.
- A circular profile increases displacement near the rim.
- A shape gradient determines sampling direction.
- `depthEffect` modifies that direction to create a more convex appearance.

It distorts the sampled image; it is not a physical ray-traced glass simulation.

Sources: [Lens.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/effects/Lens.kt>), [Shaders.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/internal/Shaders.kt>).

### 3.7 Chromatic aberration

The dispersion shader samples seven positions and combines their contributions into color channels. The ordinary refraction shader uses one sample at the calculated refracted position.

This creates colored edges, with stronger dispersion toward corners.

`chromaticAberration` is a **Boolean** in this version. Riff currently has a numeric dispersion strength; there is no exact public one-to-one mapping.

**Recommendation:** disable dispersion for the initial proof of concept. Evaluate it later on small interactive lenses, governed by the existing quality policy.

### 3.8 Vibrancy and color processing

`vibrancy()` is a cached saturation color filter equivalent to saturation **1.5**.

The inspected source also provides:

- `colorFilter()`.
- `opacity()`.
- `colorControls()` for brightness, contrast and saturation.
- Custom render effects.
- Custom runtime-shader effects.

It does not automatically choose a readable foreground or adapt tint to background luminance.

Source: [ColorFilter.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/effects/ColorFilter.kt>).

### 3.9 Highlights and shadows

Native library capabilities include:

- Plain rim highlights.
- Directional shader-based highlights.
- Ambient highlights.
- Outer shadows.
- Inner shadows.

A plain highlight does not require the directional highlight shader. Android implementations use framework paint blur for some decorative drawing; inner shadows use an additional blurred layer.

These decorations have their own cost. `drawBackdrop()` defaults to a highlight and an outer shadow, so explicitly disable unnecessary decoration on dense or frequently repeated surfaces.

Sources: [Highlight.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/highlight/Highlight.kt>), [HighlightStyle.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/highlight/HighlightStyle.kt>), [ShadowModifier.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/commonMain/kotlin/com/kyant/backdrop/shadow/ShadowModifier.kt>).

### 3.10 Shapes and masks

Backdrop can clip drawing to a general Compose shape, but **lens support is narrower**.

The inspected `lens()` accepts shape information from:

- Kyant `RoundedRectangularShape`.
- Compose `AbsoluteRoundedCornerShape`.
- Compose `CornerBasedShape`.

Unsupported shape types throw when the active lens path is used.

Start with `RoundedCornerShape` or `CircleShape`. Do not pass Riff’s custom `UnfoldShape` directly to `lens()`.

For a revealing menu:

- Keep the reveal as a separate outer clip.
- Give the actual glass surface a supported rounded shape.
- Validate the combined result during the reveal.

### 3.11 Performance mechanisms and omissions

The library provides:

- Modifier-node rendering.
- Per-node shader caching.
- Observed effect-state reads.
- Cached shape outlines.
- Layer release on detach.
- Backdrop composition helpers.

It does **not** provide an automatic Riff-equivalent system for:

- Thermal quality reduction.
- Battery-saver policy.
- Reduced-motion preferences.
- Reader-counted capture suppression.
- Device-tier selection.
- Resolution scaling.
- Frame-budget enforcement.
- Cross-window refresh coordination.

Those responsibilities remain with Riff.

### 3.12 Actual public API contract

| API | Verified behavior | Integration requirement |
|---|---|---|
| `rememberLayerBackdrop(graphicsLayer, onDraw)` | Remembers a coordinate-dependent layer source; default drawing calls `drawContent()` | Pair with source registration or exported surface |
| `Modifier.layerBackdrop(LayerBackdrop)` | Registers source coordinates and records drawing | Attach only to the intended source subtree |
| `Modifier.drawBackdrop(...)` | Draws sampled effects, tint, content and optional decoration | Explicitly choose shape, effects and decoration |
| `blur(radius, edgeTreatment)` | Pixel-radius blur | Convert dp inside effect scope |
| `vibrancy()` | Saturation ×1.5 | Apply before blur and lens |
| `lens(height, amount, depthEffect, chromaticAberration)` | Rounded-shape runtime-shader refraction | **Both numeric arguments are required** |
| `rememberCombinedBackdrop(...)` | Draws supplied backdrops in order | Later sources can cover earlier sources |
| `exportedBackdrop` | Exports rendered surface without normal child content | Use for nested glass |
| `layerBlock` | Applies receiving-layer transforms and participates in sampling compensation | Prefer for supported control deformation |
| `drawPlainBackdrop()` | Omits the highlight/shadow wrapper API | Useful for simpler surfaces |
| `rememberBackdrop(backdrop, onDraw)` | Wraps another backdrop with custom drawing | Useful for controlled sample transforms |
| `rememberCanvasBackdrop(onDraw)` | Creates coordinate-independent custom drawing | Different API from the wrapper above |

The official effect order is **color processing → blur → lens**. [Official effect documentation](https://kyant.gitbook.io/backdrop/api/backdrop-effects).

**Documentation discrepancies:** the documentation shows a default for the second lens argument, while the inspected 2.0.1 source requires it. It also describes some color effects absent from this downloaded implementation. The implementation agent should follow the pinned source and published artifact APIs.

### 3.13 Demonstration components

#### LiquidButton

Source: [LiquidButton.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidButton.kt>).

- Capsule-shaped row.
- Uses supplied external backdrop.
- `vibrancy()`, **2 dp blur**, **12 dp refraction height**, **24 dp amount**.
- Optional hue tint and surface color.
- Click semantics with `Role.Button`.
- `InteractiveHighlight` supplies press light and pointer tracking.
- `layerBlock` supplies slight press growth, translation and directional stretch.
- Normal height is 48 dp.

**Adaptation:** good starting point. Add enabled state, Riff colors, motion policy, haptics, keyboard/focus treatment, cancellation checks, and height flexibility for large text.

#### LiquidToggle

Source: [LiquidToggle.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidToggle.kt>).

- Captures a separate colored track.
- Combines the surrounding backdrop with a transformed track source.
- Thumb changes from white to glass during interaction.
- Blur decreases as lens strength increases.
- Uses dispersion, ambient highlight, shadows and velocity deformation.
- Demo track is 64 × 28 dp; thumb is 40 × 24 dp.
- `DampedDragAnimation` manages movement and settling.

**Adaptation:** use its rendering technique, not its interaction implementation wholesale. Riff’s parent settings row already owns switch semantics and toggling. Adding another active switch would create duplicate actions.

#### LiquidSlider

Source: [LiquidSlider.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidSlider.kt>).

- Captures filled and unfilled track rendering.
- Combines track and surrounding background under the thumb.
- Uses spring-driven thumb movement, growth and velocity stretch.
- Pressed lens uses **10 dp height**, **14 dp amount**, with dispersion.
- Includes custom track-tap and drag handling.

**Adaptation:** retain Material 3 `Slider` behavior in Riff. Replace the visual track capture and thumb rendering. The demo does not supply Riff’s complete disabled, stepped, finish-callback, accessibility and haptic contract.

#### LiquidBottomTabs and LiquidBottomTab

Sources: [LiquidBottomTabs.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt>), [LiquidBottomTab.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidBottomTab.kt>).

The demo uses:

1. Visible glass container.
2. A separate, visually hidden tab rendering captured for sampling.
3. A selection lens combining the background and captured tabs.
4. Press growth, panel movement and velocity deformation.

The hidden rendering clears semantics, preventing duplicate spoken content.

**Adaptation:** high effort. Riff has a detached Search control, specific hold/drag/release behavior, custom selection timing and an owner-approved outward-reading lens. Preserve those behaviors and replace rendering separately.

#### Supporting utilities

[InteractiveHighlight.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/InteractiveHighlight.kt>) and [DampedDragAnimation.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DampedDragAnimation.kt>) contain useful techniques, but need adaptation:

- Springs are hard-coded rather than integrated with Riff’s motion policy.
- Remembered objects can retain callbacks or configuration unless adapted carefully.
- Drag cancellation is routed through stop behavior in `DampedDragAnimation`; Riff must distinguish cancellation from committing an action.
- Range normalization assumes a nonzero range.
- Velocity tracking uses wall-clock timestamps; use gesture event times or a monotonic clock.
- Coroutine activity during pointer updates should be profiled and bounded.
- Multiplatform `expect`/`actual` frame helpers should not be copied unchanged into an Android-only source set.

Other useful references:

- `GlassPlaygroundContent.kt`: nested surfaces and `exportedBackdrop`.
- `DialogContent.kt`: glass panel appearance.
- `MagnifierContent.kt`: sample-space transforms.
- `AdaptiveLuminanceGlassContent.kt`: luminance experiment using bitmap readback.

The demo’s dialog is an in-scene panel, not proof that Android cross-window dialogs work correctly without adaptation.

---

## 4. Compatibility assessment

### 4.1 Build compatibility

| Area | Assessment |
|---|---|
| Kotlin | Riff and downloaded Backdrop both use 2.4.10 |
| AGP/Gradle | Riff’s configured versions are newer than the downloaded library’s build versions |
| Compile SDK | Both source projects use 37 |
| JVM bytecode | Library targets JVM 11; Riff targets JVM 17 |
| Minimum SDK | Library declares 21; Riff remains 31 |
| Target SDK | Consuming the library does not require copying the demo’s target SDK |
| Repository | Maven Central already exists in Riff settings |
| Dependency verification | New artifacts and metadata must be verified |
| Compose | Requires deliberate alignment and runtime validation |

Backdrop’s downloaded build uses AGP **9.3.2**, Gradle **9.7.1**, Kotlin **2.4.10**, Compose Multiplatform **1.12.0** and Kyant Shapes **1.2.1**.

Source: [Kyant build configuration](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/build.gradle.kts>), [Kyant catalog](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/gradle/libs.versions.toml>).

### 4.2 Compose alignment is a real prerequisite

Backdrop 2.0.1 declares Compose Multiplatform 1.12.0 dependencies. JetBrains identifies that release’s UI, Foundation and Runtime as based on Jetpack Compose 1.12.0. Android consumption uses Google-published Compose artifacts. [JetBrains release mapping](https://github.com/JetBrains/compose-multiplatform/releases/tag/v1.12.0), [compatibility documentation](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html).

Therefore:

1. Do not force Backdrop’s dependencies down to Riff’s current 1.11.4.
2. Inspect the published Gradle variant metadata.
3. Select a stable Android Compose BOM covering the required 1.12 generation.
4. Align production, unit-test and instrumentation Compose artifacts.
5. Keep Material 3 at a compatible stable release; the demo’s multiplatform Material versions are not instructions for Riff.
6. Confirm the resolved graph contains one coherent Android Compose implementation.

The exact BOM should be selected and recorded during authorized preparation. No dependency-resolution command was run here.

### 4.3 Platform behavior

| Configuration | Proposed behavior |
|---|---|
| API 31–32, hardware accelerated | Backdrop blur, color filter, tint and suitable decoration; no lens |
| API 33+, normal quality | Backdrop lens and chosen decoration |
| Battery saver/warm device | Disable dispersion; reduce optional decoration |
| Severe thermal condition | Existing Frost policy; omit refraction |
| Solid/high contrast | Opaque control; bypass backdrop rendering |
| Software renderer or unsuitable preview | Opaque/theme-colored fallback |
| Missing/detached source | Readable fallback rather than transparent empty glass |
| Video surface behind control | Use an approved opaque/artwork fallback unless capture is proven |

Kyant’s platform checks inspect SDK version. They do not establish GPU-driver reliability or hardware acceleration for every rendering context.

Source: [Android Platform.kt](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/backdrop/src/androidMain/kotlin/com/kyant/backdrop/Platform.kt>).

### 4.4 Limits of verification

Confirmed:

- Local application configuration.
- Downloaded source APIs.
- Official release and POM metadata.
- Existing cached Compose BOM mappings.

Not established:

- Successful compilation against Backdrop.
- Exact published AAR metadata requirements.
- Final resolved dependency graph.
- GPU correctness on Riff’s devices.
- APK-size delta.
- Frame-time, memory or battery delta.

Direct Maven metadata requests were unavailable through the available routes. The official release and Maven Central package pages supplied release evidence; artifact-level verification remains an execution prerequisite.

---

## 5. Integration strategy comparison

| Dimension | A — Maven renderer, original Riff components | B — Direct source integration | C — Maven renderer plus adapted demos |
|---|---|---|---|
| Feasibility | High after compatibility work | Feasible, substantially more ownership | High after compatibility work |
| Visual fidelity | Genuine Kyant effects; interaction depends on Riff implementation | Genuine engine if correctly preserved | Genuine engine plus demonstrated interaction techniques |
| Complexity | Medium | High | Medium to high |
| Build impact | Dependency and Compose alignment | New module or platform-source adaptation | Same as A; selected component sources |
| Maintenance | Good | Riff owns renderer fixes and upstream merges | Good if adaptations are small and documented |
| Performance | Must measure | Same baseline engine unless changed; forks add uncertainty | Same engine; component layering needs restraint |
| Updates | Controlled dependency upgrade | Manual source comparison and merge | Dependency update plus component compatibility review |
| Licensing | Dependency notices | Notices, retained headers and modification records | Dependency notices plus copied/adapted-source attribution |
| Regression risk | Capture migration and visual differences | Capture, source-port and build risks | Capture, interaction and visual risks |
| Main drawback | Requires recreating useful interaction details | Permanent renderer fork | Demo code must be hardened for Riff |

**Approach B should be a contingency**, justified by a reproducible published-library blocker. Do not vendor the engine merely to avoid understanding a dependency-resolution problem.

If source integration becomes necessary, prefer a clearly isolated Android library with preserved upstream structure and provenance. Importing the entire multiplatform demo project would introduce irrelevant targets and build complexity.

---

## 6. Recommended integration approach

Choose **Approach C**:

- Pin official Backdrop **2.0.1**.
- Use its actual `drawBackdrop`/`lens` engine.
- Adapt the button and visual thumb techniques.
- Preserve Riff’s Material behavior, navigation model, haptics and accessibility.
- Preserve `GlassRole`, quality policy and stored preferences.
- Keep library-specific code behind a small Riff adapter.
- Migrate capture owners deliberately.
- Retire the custom renderer only after the chosen migration scope passes.

The earlier shipped-feature record says the owner previously chose Riff’s custom implementation. This request establishes research into a different direction, but does not authorize executing that reversal. Future implementation should record the new decision in the plan and explain the supersession.

Source: [earlier feature plan and implementation log](</C:/Volume D/Riff/docs/feasibility-glass-font-lyrics-artwork-2026-10-27.md:78>).

### Important visual incompatibilities

Riff’s current controls cannot be mapped by copying numbers:

| Current Riff property | Kyant 2.0.1 difference |
|---|---|
| Numeric dispersion strength | Boolean chromatic-aberration switch |
| Numeric depth | Boolean depth effect |
| Explicit outward-reading lens | No equivalent public direction parameter |
| `zoom` callback | No public `lens(zoom=...)` argument |
| Custom reveal shape | Not directly supported by lens SDF |
| Existing blur reach calculation | Kyant manages different padding rules |

Sample magnification can be implemented through backdrop drawing transforms, but must be kept distinct from moving or scaling the entire background.

**The navigation lens’s appearance needs explicit review.** Authentic Kyant rendering does not guarantee an exact match to Riff’s currently approved outward refraction.

---

## 7. UI component opportunities

Costs below are relative engineering assessments, not measurements.

| Candidate and existing implementation | Appropriate Kyant technique | Benefit | Complexity / likely cost | Recommendation and interaction considerations |
|---|---|---|---|---|
| Diagnostic gallery button — `GlassGalleryScreen` | Adapted `LiquidButton` | Isolates genuine refraction and press behavior | Low–medium / small bounded surface | **First milestone**; accessible click counter, no playback action |
| Back buttons — `BackHeading` | Button surface over page-background source | Consistent rim and subtle refraction | Low / small | Good early production candidate; preserve tag, label and 48 dp target |
| Secondary sign-in buttons — `SignInGlassButton` | Button rendering with Riff shape | Better interactive depth | Medium / small | Later; use synthetic account fixtures, preserve sign-in flow |
| Settings slider thumbs — `CapsuleSlider` | Captured track plus Kyant lens thumb | More authentic held-thumb refraction | Medium / moderate during drag | Recommended; retain Material slider semantics, steps and finish callback |
| Player seek/volume — `ThinSlider` | Same visual thumb technique | Clear, interactive lens over track | Medium–high / redraws during playback and dragging | After settings sliders; preserve seek commitment and replay-mark haptics |
| Settings switches — `GlassSwitch` | Track capture and lens thumb | Better moving-thumb glass | Medium / bounded animated layer | Recommended selectively; parent row remains sole semantic switch |
| Segmented controls — `GlassSegmented` | Captured labels plus selection lens | Refracts selected content | High / multiple layers | Later; preserve long-press actions and existing selection model |
| Navigation Search circle | Button renderer over scene | Prominent, contained glass improvement | Medium / small surface over live scene | Before full tabs; retain position and Search behavior |
| Mini player — `ChromeBar` | Bar surface over scene | Improved refraction and highlights | High / wide, frequently visible | After capture and morph tests; no changes to transport actions |
| Bottom navigation — `LiquidTabBar` | Adapted layered-tab sampling | Strongest showcase | High / multiple captures and interactive lens | Late milestone; preserve detached Search, RTL, hold timing and release selection |
| Wide navigation rail — `GlassRail` | Simple bar rendering | Consistent shell appearance | Medium / tall surface | After bottom-shell capture works; no need to copy draggable bottom-tab behavior |
| Settings tiles — `BentoTile`, `SettingsSection` | Restrained Card role | Consistent surface vocabulary | Medium / potentially many visible surfaces | Selective; subtle benefit on dark, flat backgrounds does not justify heavy per-card effects |
| Encore cards | Low-cost Card role | Consistency with Settings | Medium / repeated surfaces | Optional; protect chart/text readability |
| Queue buttons — `InlineQueue` | Button surfaces over player background | Authentic floating control appearance | Medium / several small surfaces | Recommended after player-background proof |
| Snackbar — `GlassNotice` | Menu surface with substantial tint | Consistent floating feedback | Medium / transient | Reasonable; contrast and action focus are primary |
| Song/player menus | Rounded glass plus separate reveal clip | Consistent pop-out appearance | High / cross-window refresh | Late; preserve scrolling, focus, dismissal and anchor geometry |
| Alert dialogs | Glass panel with readable tint | Visual consistency | High / separate window | Late; do not substitute demo dialog behavior for Material dialog semantics |
| Bottom sheets — `GlassSheet` | Exported panel source for nested glass | Authentic layered glass | High / large surface | Late; preserve modal semantics, scrim, insets and drag behavior |
| Song selection bar | Cross-window glass adapter | Consistency | High / known recursion regression | Keep existing Popup placement; require dedicated native crash regression |
| Lyrics header controls | Small button surfaces over lyrics background | Consistency | Medium / lyrics already animate heavily | Selective; exclude lyrics text from backdrop feedback |
| Plus equalizer | Shared renderer behind existing cards/thumbs | Rendering consistency | Medium / several controls | Preserve owner-approved layout and behavior |
| Full player transport icons | No new glass recommended | Existing design intentionally leaves icons exposed | Unnecessary visual/interaction change | **Do not change without separate design approval** |
| List rows, artwork, lyrics text | None | Minimal benefit | High cumulative cost | **Do not make them glass** |
| Widgets, notifications, Android Auto | Outside in-app Compose renderer | No supported direct reuse | Separate rendering environments | **Exclude** |
| Native video/embedded YouTube | Readable opaque controls | Avoid missing video samples | Compatibility risk | **Do not promise live-video refraction** |

The last constraint matters because [NativeVideo.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/NativeVideo.kt>) uses `SurfaceView`; [InlineYouTubeVideo.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/InlineYouTubeVideo.kt>) uses an Android `WebView`. Compose-layer recording is not proof that independently composed video pixels are available to sample.

---

## 8. Rendering and animation strategy

### 8.1 Capture topology

Use separate sources for different purposes.

```mermaid
flowchart TD
    BG[Page background only] --> PC[Glass inside page]
    BG --> SC[Scene capture]
    PC --> SC
    CONTENT[Page content] --> SC
    SC --> CHROME[Floating navigation and mini player]
    ART[Player artwork background] --> PLAYER[Player glass controls]
    SC --> APP[Application-window capture]
    CHROME --> APP
    PLAYER --> APP
    APP --> POP[Separate popup or dialog window]
    PANEL[Rendered glass panel] --> EXPORT[Exported surface without children]
    EXPORT --> CHILD[Nested glass control]
```

The rule is simple: **a glass control must never be included in a source that it samples, directly or indirectly.**

The official bottom-sheet tutorial documents this exact recursion and uses `exportedBackdrop` to avoid it. [Official nested-glass guidance](https://kyant.gitbook.io/backdrop/tutorials/glass-bottom-sheet).

### 8.2 Proposed capture domains

| Domain | Riff placement | Exclusions |
|---|---|---|
| Page background | `AmbientBackdrop` in `ShellScene` | Page controls and text |
| Scene | Current `GlassScene` boundary | Floating chrome that samples scene |
| Player background | Background-only player drawing | Player controls |
| Lyrics background | Existing background-only lyrics source | Lyrics controls/text |
| Sign-in background | Existing `SignInBackdrop` source | Sign-in cards/buttons |
| Slider/switch track | Track drawing only | Thumb |
| Tab label source | Tab appearance without selection lens | Selection lens |
| Application-window source | Root application content for external popups | Separate popup/dialog windows |
| Nested panel surface | `exportedBackdrop` | Normal child content |

### 8.3 Preserve a compatibility seam

Keep the existing `RiffBackdrop` abstraction during migration instead of immediately changing every caller to Kyant types.

The adapter should:

- Own or associate the Kyant `LayerBackdrop`.
- Keep coordinate registration centralized.
- Preserve existing source-reader ownership where needed.
- Expose library-independent selection to business-facing component interfaces.
- Ensure a migrated source is recorded once through the selected capture path.
- Remove direct raw-layer access progressively.

**Do not assume that wrapping an existing `GraphicsLayer` is sufficient.** Kyant also needs its source coordinates registered by `layerBackdrop` or the exported-backdrop path.

`GlassScene`, `PlayerBackdrop`, and `TabLens` have raw-recording logic. Each needs explicit treatment rather than a type alias.

### 8.4 Cross-window strategy

Do not assume the library’s `positionInWindow()` fallback correctly aligns an application source with a different Popup/Dialog window.

Recommended sequence:

1. Keep Riff’s current `FrostedBackdrop` source ownership and source-window refresh.
2. Prove simple Kyant sampling across windows with a test fixture.
3. If necessary, implement a small public `Backdrop` adapter using screen-coordinate alignment.
4. Reuse the official foreground effect engine.
5. Avoid control `layerBlock` deformation in that adapter until its transform compensation is proven.
6. Use exported surface backdrops for nested controls within the popup’s own window.

This uses Kyant’s public renderer without forking its shader engine.

The adapter must preserve:

- Source and destination screen origins.
- Insets and window movement.
- Fresh sampling when only the application window changes.
- Listener cleanup.
- No idle redraw loop.
- No source-window recursive capture.

### 8.5 Effect configuration

Start from the demo’s button values:

- Blur: **2 dp**.
- Refraction height: **12 dp**.
- Refraction amount: **24 dp**.
- Depth: off.
- Dispersion: off initially.
- Supported capsule shape.
- Riff-specific surface tint.

Then tune against moving stripes and real artwork.

For production role mapping:

- Convert dp to pixels inside the effect scope.
- Validate nonnegative and finite values.
- Bound parameters against actual control dimensions.
- Test small controls and asymmetric corners.
- Use distinct clear and frosted profiles.
- Preserve the meaning of existing preferences rather than their exact old numeric formulas.

### 8.6 Illustrative API pattern

**Proposal only; not added to the application or compiled.** This shows the verified library API shape, not the final component implementation.

```kotlin
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.isRuntimeShaderSupported

val source = rememberLayerBackdrop()

Box {
    BackgroundPattern(
        Modifier.layerBackdrop(source)
    )

    Box(
        Modifier.drawBackdrop(
            backdrop = source,
            shape = { RoundedCornerShape(50) },
            effects = {
                vibrancy()
                blur(2.dp.toPx())
                if (isRuntimeShaderSupported()) {
                    lens(
                        refractionHeight = 12.dp.toPx(),
                        refractionAmount = 24.dp.toPx(),
                        chromaticAberration = false
                    )
                }
            },
            shadow = null,
            onDrawSurface = {
                drawRect(surfaceTint)
            }
        )
    ) {
        // Sharp foreground content and normal semantic click behavior.
    }
}
```

Riff’s actual wrapper must additionally apply quality policy, fallback behavior, interaction, semantics and source lifecycle.

### 8.7 Animation policy

**Buttons**

- Keep the semantic hit area stable.
- Use a single click owner.
- Drive press feedback from `MutableInteractionSource`.
- Use pointer location only for optional visual highlighting.
- Ensure cancellation restores the visual state without clicking.
- Keep focused, disabled and keyboard-pressed states visible.

**Sliders and toggles**

- Preserve Material/parent semantic behavior.
- Animate only thumb presentation.
- Keep range/value callbacks independent of visual springs.
- Keep application value authoritative.
- Do not commit a cancelled drag unintentionally.

**Navigation**

- Preserve `TabLensMotion` and `ShellModel`.
- Replace the lens renderer before considering motion changes.
- Keep selection commitment on Riff’s existing event boundary.
- Test external navigation changes during an active gesture.
- Keep hidden sampled copies nonsemantic and noninteractive.

**Transforms**

Use Kyant’s `layerBlock` where its compensation applies. Its inverse helper handles scale and Z rotation; this is not a guarantee for arbitrary transformed ancestors, perspective or separate windows.

Move the glass control without moving the sampled page. Apply intentional magnification only in sample space.

**Reduced motion**

Use the existing `LocalMotionPolicy` and `GlassMotion`. Disable elastic stretching, pointer-following movement and optional highlight travel. State changes must remain immediately understandable.

---

## 9. Performance and accessibility considerations

### 9.1 Performance strategy

The renderer’s cost depends on affected pixel area, layer count, blur, dispersion, redraw frequency and background complexity.

Priorities:

1. **Small proof first.** A small button is easier to evaluate than full-screen chrome.
2. **No glass per list row.**
3. **Share source captures by domain.**
4. **Do not blur the same background repeatedly without evidence.**
5. **Disable unused decoration explicitly.**
6. **Keep animation state in draw/layer reads.**
7. **Avoid per-frame bitmap readback.**
8. **Remove listeners and layers when controls disappear.**
9. **Avoid ongoing work when the UI is hidden or static.**
10. **Measure API 31 blur separately from API 33+ lens rendering.**

A 1080 × 2400 RGBA image is approximately **9.9 MiB** for one uncompressed image-sized allocation. This is an illustration, not a measured Backdrop allocation. Multiple source/effect buffers can make large surfaces materially more expensive.

The adaptive-luminance demo calls `toImageBitmap()` and reads pixels. Do not copy that into every Riff control. Prefer existing artwork analysis and conservative role-based tints.

### 9.2 Existing performance evidence

The current plan records 10 November phone results around:

- Riff missed-deadline frames: **15.1% / 14.5% / 15.0%** across the documented journeys.
- Riff+: **16.0% / 13.0% / 14.8%**.
- Riff cold-start rerun p95: **2,012 ms** against a 2,000 ms budget.
- Riff+ cold start: **1,982 ms**.

These were accepted historical limitations, not proof that a new graphics migration has spare capacity.

Source: [current implementation log](</C:/Volume D/Riff/docs/feature-implementation-plan-0.30.0-2026-11-07.md:453>).

For the migration:

- Measure the unchanged baseline and candidate on the same device and workload.
- Separate Compose-alignment cost from glass-renderer cost.
- Report absolute budgets and comparative changes.
- Do not treat prior owner acceptance as acceptance of a new regression.
- Record thermal state, refresh rate, edition and glass preferences.

### 9.3 Profiling

Use existing benchmark infrastructure for:

- Home scrolling.
- Collection scrolling.
- Player/queue transitions.
- Startup.
- Actions.
- Memory.

Add focused journeys only where existing ones do not exercise:

- Repeated press/release.
- Thumb dragging.
- Navigation lens dragging.
- Popup refresh over moving content.
- Repeated source attach/detach.

Use physical-device traces for performance conclusions. Emulator runs establish compatibility and correctness, not phone frame-time evidence.

Do not introduce downsampling as a presumed library option. No public resolution-scale API was found in this version. Such optimization would be separate renderer work requiring visual and coordinate validation.

### 9.4 Accessibility

Preserve:

- **48 dp** minimum interactive targets.
- Existing content descriptions and test tags.
- Switch checked state.
- Slider range and adjustment actions.
- Tab selected state.
- Dialog pane titles and focus behavior.
- Keyboard activation.
- Existing haptic preferences.
- Solid/high-contrast controls.
- Reduced-motion and animator-scale handling.

The demo toggle’s `Role.Switch` alone does not provide Riff’s complete switch semantics. A pointer-driven slider alone does not provide Material slider accessibility.

Contrast should be tested against the **composited backdrop**, including bright artwork. Blur does not guarantee contrast.

Use Riff’s existing targets:

- Normal text: **4.5:1**.
- Large text and essential visual controls: **3:1**.

Keep a sufficiently opaque tint or solid backing where needed. Test system light mode while Riff remains dark, as well as dark mode, because copied demo colors would otherwise diverge.

---

## 10. Detailed implementation roadmap

All stages below require future authorization. No commands in this roadmap were executed.

### Stage 1 — Preparation

1. Confirm implementation scope and whether Kyant appearance may replace the current outward navigation lens.
2. Establish a usable Git checkpoint without disturbing existing changes.
3. Pin downloaded source provenance and published artifact version.
4. Inspect published POM, Gradle module metadata, AAR metadata and consumer rules.
5. Identify a compatible stable Compose BOM.
6. Record the present source baseline, screenshots and performance evidence.
7. Record the capture graph and every raw-layer caller.
8. Define acceptance budgets and review checkpoints.

**Checkpoint:** stop if artifact provenance, dependency alignment, Git safety or migration scope remains unresolved.

### Stage 2 — Backdrop integration

1. Add a version-catalog entry for pinned Backdrop.
2. Use existing Maven Central.
3. Align Compose production and test dependencies.
4. Update dependency-verification metadata after checking artifacts.
5. Add notices and dependency inventory entries.
6. Create a narrowly scoped rendering/capture adapter.
7. Register one diagnostic source.
8. Verify an untransformed source/receiver pair before adding interaction.

Use Compose `RoundedCornerShape` initially. Add a direct Shapes dependency only if Riff imports Kyant shape classes; the renderer already has its own Shapes dependency.

**Exit:** both editions build and pass the applicable checks, with no production control migrated.

### Stage 3 — First working component

1. Add `RiffLiquidButton`.
2. Adapt the demo’s 2/12/24 dp effect profile.
3. Add enabled, focus, keyboard, accessibility and haptic support.
4. Integrate `LocalMotionPolicy` and `LocalGlassStyle`.
5. Add it to the diagnostic gallery.
6. Add moving stripe/grid and bright-artwork fixtures.
7. Validate press, release, cancel and source movement.
8. Validate API 31 and API 33+ separately.

**Checkpoint:** owner reviews appearance and interaction before production rollout.

### Stage 4 — Reusable component architecture

1. Centralize Kyant-specific effect construction.
2. Preserve role-based styling.
3. Preserve quality policy and preference storage.
4. Generalize capture ownership by domain.
5. Adapt only necessary interaction utilities.
6. Keep state/callback ownership in existing components.
7. Add source-detach and unsupported-renderer fallbacks.
8. Define a temporary comparison switch for development, with a removal condition.

**Exit:** new controls can use glass without depending on demo packages or business services.

### Stage 5 — Progressive UI integration

Recommended order:

1. Back/secondary buttons.
2. Settings slider thumb.
3. Settings switch visual.
4. Player slider thumb and queue buttons.
5. Search circle and simple shell surfaces.
6. Mini-player surface.
7. Segmented controls.
8. Navigation lens and wide rail.
9. Popups/dialogs.
10. Bottom sheets and selection bar.
11. Selective cards and remaining approved surfaces.

Each step requires its capture domain and semantics tests first.

Do not replace every `riffGlass` implementation in one change: that would silently migrate all call sites before their capture and shape behavior is proven.

### Stage 6 — Optimization and compatibility

1. Profile source recording and effect-layer counts.
2. Compare no-glass, current-glass and Kyant configurations.
3. Remove redundant captures and decoration.
4. Validate thermal and battery transitions.
5. Validate rendering under ancestor transforms.
6. Validate cross-window alignment and refresh.
7. Run accessibility sweeps.
8. Check both editions and release shrinking.
9. Measure APK-size growth.
10. Remove development comparison infrastructure when accepted.

### Stage 7 — Final validation

1. Complete dual-edition builds, unit/Compose tests and lint.
2. Run the mandatory PR lane.
3. Execute API 31, 33 and current API 36 rendering checks.
4. Execute authorized device and benchmark lanes.
5. Review visual differences.
6. Verify popup recursion and stale-sampling regressions.
7. Verify playback actions and edition boundaries.
8. Update implementation records and final acceptance evidence.
9. Remove the obsolete custom-rendering path only when all its selected consumers have migrated.
10. Leave publication, pushes and real-account writes behind their separate owner gates.

---

## 11. File-level change plan

**Existing paths below were verified. Changes are proposed, not applied.**

### 11.1 Build, policy and rendering files

| Existing file | Current responsibility | Proposed modification and reason | Dependencies | Risk |
|---|---|---|---|---|
| [gradle/libs.versions.toml](</C:/Volume D/Riff/gradle/libs.versions.toml>) | Dependency/plugin versions | Pin Backdrop; align Compose BOM; optional direct Shapes entry | Published metadata | Medium |
| [app/build.gradle.kts](</C:/Volume D/Riff/app/build.gradle.kts>) | Application configuration | Add shared renderer dependency; preserve editions, SDK floor and signing | Catalog/checksums | Medium |
| [gradle/verification-metadata.xml](</C:/Volume D/Riff/gradle/verification-metadata.xml>) | Artifact verification | Add verified renderer/transitive/Compose artifact hashes | Resolved approved graph | Medium |
| [RiffGlass.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/RiffGlass.kt>) | Current renderer, roles and capture type | Preserve policy seam; delegate migrated rendering; retire custom shader last | New adapters | High |
| [GlassQuality.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/GlassQuality.kt>) | Power/thermal quality | Reuse current decisions; extend capability reporting only if needed | Renderer policy | Medium |
| [GlassMotion.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/GlassMotion.kt>) | Motion policy and animation specs | Supply policy-aware interaction specs if existing ones are insufficient | Interaction adapter | Low |
| [DesignTokens.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/DesignTokens.kt>) | Theme and design measurements | Add reviewed glass tokens; retain dark theme and contrast targets | Visual review | Medium |
| [RiffApp.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/RiffApp.kt>) | Root composition and capture ownership | Wire capture adapters while preserving sibling boundaries | Capture graph | High |
| [ShellScene.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ShellScene.kt>) | Screen host/page background | Register page-background source | Capture adapter | High |
| [ShellChrome.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ShellChrome.kt>) | Scene capture, mini player, tabs/lens | Migrate source registration and rendering separately; preserve gestures | Scene/tab sources | High |
| [PlayerBackdrop.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlayerBackdrop.kt>) | Artwork-derived background and standalone capture | Adapt background source; preserve preprocessing and fresh-artwork behavior | Player source tests | High |
| [FrostedPopup.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/FrostedPopup.kt>) | Popup capture, dialogs, sheets, notices | Use verified window adapter and official effect engine | Window-coordinate proof | High |

### 11.2 Components and screen integration

| Existing file | Current responsibility | Proposed change | Prerequisite | Risk |
|---|---|---|---|---|
| [GlassGallery.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/GlassGallery.kt>) | Diagnostic fixtures | Add isolated Kyant button and comparison patterns | Basic renderer | Low |
| [ScreenParts.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ScreenParts.kt>) | Shared headings/buttons | First production button migration | Button acceptance | Low |
| [GlassControls.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/GlassControls.kt>) | Thumb/switch visuals | Replace sampled visuals; preserve external interaction ownership | Track sources | Medium |
| [CapsuleSlider.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/CapsuleSlider.kt>) | Settings slider contract | Register Kyant track and use new thumb | Material behavior tests | Medium |
| [ThinSlider.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ThinSlider.kt>) | Player sliders | Same migration; preserve resting appearance and haptics | Settings slider proof | High |
| [GlassSegmented.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/GlassSegmented.kt>) | Segmented lens | Migrate label capture and glass rendering | Navigation-compatible sampling | High |
| [ShellRail.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ShellRail.kt>) | Wide-window navigation | Apply approved Bar rendering | Scene capture | Medium |
| [SettingsBento.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/SettingsBento.kt>) | Cards and semantic setting rows | Selective Card rendering; keep parent switch semantics | Policy/tokens | Medium |
| [SettingsScreen.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/SettingsScreen.kt>) | Settings cards/search | Adjust migrated surfaces only if adapter is insufficient | Card acceptance | Medium |
| [SettingsSound.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/SettingsSound.kt>) | Sound-setting visuals | Check custom track/capture consumers | Slider migration | Medium |
| [NowPlaying.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/NowPlaying.kt>) | Expanded player | Connect approved player source/fallback; preserve transport design | Player capture proof | High |
| [InlineQueue.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/InlineQueue.kt>) | Queue controls | Migrate button rendering over player source | Player source | Medium |
| [GlassCategoryChip.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/GlassCategoryChip.kt>) | Overlay-drawn chip faces | Preserve separated semantic/visual copies; migrate face renderer | Scene alignment | High |
| [LyricsPanel.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/LyricsPanel.kt>) | Lyrics and own background source | Register background-only source; migrate approved controls | Rendering/performance proof | High |
| [AccountScreen.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/AccountScreen.kt>) | Sign-in host/source | Adapt source registration only | Sign-in fixture | Medium |
| [SignInDesign.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/SignInDesign.kt>) | Sign-in glass components | Adapt secondary buttons/card rendering | Button/source proof | Medium |
| [EncoreScreen.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/EncoreScreen.kt>) | Statistics cards | Optional restrained Card migration | Measured repeated-surface cost | Medium |
| [PlayerActionMenu.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlayerActionMenu.kt>) | Anchored animated popup | Keep outer `UnfoldShape`; use supported inner glass shape | Window adapter | High |
| [SongActionMenu.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/SongActionMenu.kt>) | Song popup | Validate shared popup integration | Window adapter | High |
| [SongSelection.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/SongSelection.kt>) | Selection and floating action bar | Preserve separate nonfocusable Popup; change surface only | Native recursion test | High |
| [WhatsNew.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/WhatsNew.kt>) | Update presentation | Validate/migrate through `GlassSheet` | Sheet proof | Medium |

**Conditional consumers:** preserving `RiffBackdrop` should avoid interface changes in [EditionFeatures.kt](</C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/EditionFeatures.kt>), [Riff Edition.kt](</C:/Volume D/Riff/app/src/riff/java/com/musicglass/personal/Edition.kt>), [Plus Edition.kt](</C:/Volume D/Riff/app/src/plus/java/com/musicglass/personal/Edition.kt>), [EqualizerScreen.kt](</C:/Volume D/Riff/app/src/plus/java/com/musicglass/personal/EqualizerScreen.kt>) and [DjOrderDialog.kt](</C:/Volume D/Riff/app/src/plus/java/com/musicglass/personal/DjOrderDialog.kt>). If the capture type changes, update their visual signatures together without changing edition behavior.

`PlayerPresentation.kt`, `ShellNavigation.kt`, `NavigationLens.kt`, `AccessibilitySettings.kt`, video renderers and playback services should primarily remain regression-test subjects. No behavior change there is required by the recommended design.

### 11.3 Verification and documentation files

| Existing file | Proposed work |
|---|---|
| [FeaturePreviewActivity.kt](</C:/Volume D/Riff/app/src/verification/java/com/musicglass/personal/FeaturePreviewActivity.kt>) | Add isolated visual scene; this file also contains `FeatureTestActivity` |
| [RiffGlassTest.kt](</C:/Volume D/Riff/app/src/test/java/com/musicglass/personal/RiffGlassTest.kt>) | Preserve policy tests; update intentionally superseded renderer-number assertions |
| [AccessibilitySemanticsTest.kt](</C:/Volume D/Riff/app/src/test/java/com/musicglass/personal/AccessibilitySemanticsTest.kt>) | Verify one action owner, selected/checked state and keyboard input |
| [AccessibilitySweepTest.kt](</C:/Volume D/Riff/app/src/test/java/com/musicglass/personal/AccessibilitySweepTest.kt>) | Recheck migrated screens |
| [ContrastTest.kt](</C:/Volume D/Riff/app/src/test/java/com/musicglass/personal/ContrastTest.kt>) | Verify proposed tint/foreground combinations |
| [ScreenBaselineTest.kt](</C:/Volume D/Riff/app/src/test/java/com/musicglass/personal/ScreenBaselineTest.kt>) | Review and update intentional visual baselines |
| [TabLensMotionTest.kt](</C:/Volume D/Riff/app/src/test/java/com/musicglass/personal/TabLensMotionTest.kt>) | Preserve navigation motion contract |
| [FrostedPopupDeviceTest.kt](</C:/Volume D/Riff/app/src/androidTest/java/com/musicglass/personal/FrostedPopupDeviceTest.kt>) | Extend pixel tests to new engine/window adapter |
| [FrameBenchmark.kt](</C:/Volume D/Riff/benchmark/src/main/java/com/musicglass/personal/benchmark/FrameBenchmark.kt>) | Extend journeys only if necessary |
| [MemoryCheck.kt](</C:/Volume D/Riff/benchmark/src/main/java/com/musicglass/personal/benchmark/MemoryCheck.kt>) | Exercise source/layer lifecycle |
| [NOTICE.md](</C:/Volume D/Riff/NOTICE.md>) | Add renderer and adapted-source attribution |
| [dependency-license-inventory.md](</C:/Volume D/Riff/docs/dependency-license-inventory.md>) | Record direct/transitive additions |
| [dependency-license-audit.csv](</C:/Volume D/Riff/docs/dependency-license-audit.csv>) | Refresh using approved graph and existing audit workflow |
| [glass-controls.md](</C:/Volume D/Riff/docs/quality/glass-controls.md>) | Record actual migration coverage/fallbacks |
| [performance.md](</C:/Volume D/Riff/docs/quality/performance.md>) | Record new measurements and limitations |
| [active implementation plan](</C:/Volume D/Riff/docs/feature-implementation-plan-0.30.0-2026-11-07.md>) | Record authorized new scope and verification |
| [shipped-feature record](</C:/Volume D/Riff/docs/feasibility-glass-font-lyrics-artwork-2026-10-27.md>) | Add superseding migration record; preserve history |

### 11.4 Proposed new files

**None of these files was created.** Names are implementation proposals.

| Proposed absolute path | Purpose/classes | Dependencies and integration |
|---|---|---|
| `C:\Volume D\Riff\app\src\main\java\com\musicglass\personal\RiffKyantBackdrop.kt` | Capture registration and `RiffWindowBackdrop` adapter | Kyant public `Backdrop`/`LayerBackdrop`; existing capture owners |
| `C:\Volume D\Riff\app\src\main\java\com\musicglass\personal\RiffKyantGlass.kt` | Role-to-Kyant effect mapping and fallback selection | Existing glass policy/tokens; `drawBackdrop` |
| `C:\Volume D\Riff\app\src\main\java\com\musicglass\personal\RiffLiquidButton.kt` | Reusable stateless glass button | Renderer, interaction source, Riff haptics/theme |
| `C:\Volume D\Riff\app\src\main\java\com\musicglass\personal\RiffGlassInteraction.kt` | Policy-aware press highlight and deformation | Adapted demo techniques; `GlassMotion` |
| `C:\Volume D\Riff\app\src\test\java\com\musicglass\personal\RiffKyantPolicyTest.kt` | Quality, shape and fallback behavior | JVM/pure policy tests |
| `C:\Volume D\Riff\app\src\test\java\com\musicglass\personal\RiffLiquidButtonTest.kt` | Click, disabled, cancellation and semantics | Compose/Robolectric |
| `C:\Volume D\Riff\app\src\androidTest\java\com\musicglass\personal\KyantGlassRenderingDeviceTest.kt` | Native refraction, live sampling and transforms | `FeatureTestActivity`, device GPU |
| `C:\Volume D\Riff\app\src\androidTest\java\com\musicglass\personal\KyantWindowBackdropDeviceTest.kt` | Popup/dialog alignment and refresh | Window adapter and moving source |
| `C:\Volume D\Riff\docs\kyant-liquid-glass-integration.md` | Accepted decisions, provenance and evidence | Implementation documentation |
| `C:\Volume D\Riff\licenses\KYANT-BACKDROP-APACHE-2.0.txt` | Preserved upstream license | Upstream license and attribution review |

The four proposed production files are a suggested separation of responsibility, not a requirement to create abstractions before the first button works.

---

## 12. Risks and mitigations

| Risk | Practical mitigation |
|---|---|
| Compose 1.11.4/1.12 dependency mismatch | Align deliberately; inspect actual resolved Android variants; test release runtime |
| AAR metadata requirements differ from source assumptions | Inspect published AAR metadata before accepting dependency changes |
| Recursive capture causes native RenderThread crash | Maintain a source graph; sibling captures/exported surfaces; native regression test |
| Popup misalignment | Preserve screen-coordinate bridge; test separate windows, insets and movement |
| Stale glass over moving content | Animate source with stationary receiver; preserve cross-window invalidation coordination |
| Player background freezes again | Test initial artwork arrival, crossfade and track changes before player rollout |
| Unsupported lens shape | Validate supported shape families; keep reveal clip separate |
| Asymmetric corner artifacts | Test sheets and rounded shapes explicitly; omit lens where necessary |
| Background scales with control | Use supported receiver transforms; verify stationary grid alignment |
| Navigation appearance changes | Preserve physics and review lens rendering against existing references |
| More GPU overdraw/layers | Small surfaces first; disable redundant shadows; profile actual journeys |
| Shader/GPU-driver failure | Capability-aware fallback; reproduce failures on real devices; avoid catch-all masking |
| API 31 shader loading | Use library guards and wrapper policy; device test the floor |
| Lost accessibility | Preserve Material/parent semantics; test keyboard, TalkBack and range actions |
| Duplicate clicks or toggles | One semantic action owner; visual helpers remain noninteractive |
| Cancelled gesture commits action | Distinguish cancel from release; test interrupted gestures |
| Remembered stale callbacks/ranges | Use current-state holders or correct remember keys |
| Battery or hidden-window activity | No perpetual frame loop; lifecycle cleanup and static-screen tracing |
| Video pixels absent from capture | Use opaque/artwork fallback; do not change video pipeline for this task |
| APK growth harms Riff’s lightweight goal | Measure each edition; retain R8; keep under Riff’s 16 MiB ceiling |
| Permanent dual renderer maintenance | Define migration scope and explicit retirement criteria |
| Uncontrolled upstream update | Pin versions; review source/API and visual changes per upgrade |
| Licensing omissions | Preserve Apache license, copyright and modification attribution; audit Shapes/transitives |
| Scope expansion into dropped features | Exclude collapse/merge shaders, sensor lighting and unrelated feature work |
| Unsafe Git checkpoint | Resolve worktree visibility before edits; preserve pre-existing changes |

### Licensing

The inspected repository is Apache-2.0; Riff is GPL-3.0. The existing project documentation already discusses combining Apache-2.0 components into Riff.

For implementation:

- Retain upstream copyright/license headers where present.
- Add attribution for adapted demo files, even where individual files lack headers.
- Mark substantive modifications.
- Include the Apache license and any applicable upstream notices.
- Verify Shapes and other new transitive notices.
- Do not copy demo artwork or unrelated assets.
- Preserve Riff’s application license.

Source: [Kyant LICENSE](</C:/Users/KIIT0001/Downloads/AndroidLiquidGlass-2.0.1/LICENSE>), [Riff notices](</C:/Volume D/Riff/NOTICE.md>).

---

## 13. Ordered implementation checklist

Each row is an independently verifiable future task. File names refer to the exact inventory above.

| ID | Objective / files | Prerequisite | Required action | Expected outcome, verification and acceptance |
|---|---|---|---|---|
| P01 | Establish scope — integration document | Explicit implementation authorization | Record selected surfaces, exclusions and navigation-fidelity decision | Reviewed scope; no implied app-wide restyling |
| P02 | Establish Git safety — repository | P01 | Obtain working status/diff; preserve existing changes; create authorized checkpoint | Reviewable baseline; never assume clean state |
| P03 | Pin provenance — downloaded source/document | P02 | Record version, release/tag and relevant source hashes | Reproducible source reference |
| P04 | Verify artifacts — dependency metadata | P03 | Inspect POM, module/AAR metadata, checksums, license and consumer rules | Version/variant requirements documented |
| P05 | Select Compose alignment — catalog/build files | P04 | Choose stable BOM covering required generation; align tests | Coherent proposed graph; no forced downgrade |
| P06 | Record baseline — gallery/benchmarks/docs | P02 | Capture existing visuals, behavior and comparable performance | Before/after evidence available |
| P07 | Record capture graph — renderer/source owners | P03 | Enumerate source→consumer relationships and raw-layer calls | No recursive dependency in design |
| **R1** | **Preparation review** | P04–P07 | Review dependency, scope and capture decisions | **Stop on unresolved blocker** |
| B01 | Add pinned dependency — catalog/app build | R1 | Add Backdrop through existing Maven Central | Both editions resolve intended Android renderer |
| B02 | Align Compose — catalog/test configurations | B01 | Apply approved BOM; inspect resolved graph | No mixed incompatible core Compose versions |
| B03 | Verify dependencies — verification XML | B02 | Validate and record only intended new artifacts | Strict verification succeeds |
| B04 | Add attribution — notices/license inventory | B03 | Record renderer, adaptations and transitives | Required notices present |
| B05 | Add scoped capture — new backdrop adapter/gallery | B03, P07 | Register one background-only source | Receiver samples correct coordinates |
| B06 | Add basic rendering fixture — gallery | B05 | Render supported rounded surface without interaction | Blur works on API 31; lens works on API 33+ |
| C01 | Add reusable button — `RiffLiquidButton` | B06 | Implement stateless click/enabled/content contract | Exactly one click owner |
| C02 | Add interaction — interaction utility | C01 | Adapt highlight/deformation; use Riff motion policy | Press/release/cancel settle correctly |
| C03 | Add button semantics tests — new button test | C02 | Test touch, keyboard, disabled, focus and cancellation | No duplicate actions; target ≥48 dp |
| C04 | Add GPU proof — new rendering device test | C02 | Test moving stripes, sharp foreground and rim displacement | Genuine live refraction demonstrated |
| C05 | Validate fallback — policy test/gallery | C04 | Test Solid, Frost, Reduced, missing source and reduced motion | All controls remain readable and usable |
| **R2** | **Button review** | C03–C05 | Review appearance, interaction and measurements | **Approve first production rollout or revise** |
| A01 | Generalize effect policy — Kyant renderer/RiffGlass | R2 | Map roles/settings; validate shapes and values | Shared policy without shader duplication |
| A02 | Generalize capture lifecycle — backdrop adapters | A01 | Preserve registration, reader ownership and cleanup | No retained listeners/layers after removal |
| A03 | Migrate page source — ShellScene/RiffApp | A02 | Register background separately from consumers | In-page controls cannot sample themselves |
| A04 | Migrate back/secondary buttons — ScreenParts | A03 | Change rendering only | Navigation callbacks and tags unchanged |
| A05 | Migrate settings slider — CapsuleSlider/GlassControls | A03 | Replace visual capture/thumb; retain Material behavior | Range, steps, enabled and finish callbacks pass |
| A06 | Migrate switch visual — GlassControls/SettingsBento | A05 | Adapt track/thumb; keep parent toggle owner | One spoken switch and one state change |
| A07 | Migrate player source — PlayerBackdrop/NowPlaying | A02 | Preserve artwork preprocessing and arrival updates | No frozen/flat first-frame background |
| A08 | Migrate player controls — ThinSlider/InlineQueue | A07, A05 | Change approved visuals; preserve seek/haptics | Playback commands and replay mark remain correct |
| A09 | Migrate Search/simple shell — ShellChrome | A03 | Apply button/bar renderer | Correct scene sampling and insets |
| A10 | Migrate mini player — ShellChrome/player presentation tests | A09 | Change surface rendering; preserve morph geometry | No duplicate artwork/text or misaligned samples |
| A11 | Migrate segmented rendering — GlassSegmented | A05, A09 | Capture labels without lens; preserve long press | Correct selection and no recursive source |
| A12 | Migrate navigation lens — ShellChrome | A10–A11 | Preserve TabLensMotion; adapt composite sampling | Hold, drag, release, Search and RTL pass |
| **R3** | **Navigation review** | A12 | Compare with owner-approved behavior and reference | **Accept visual difference explicitly** |
| A13 | Migrate wide rail — ShellRail | R3 | Use shared Bar role | Compact/medium/expanded layouts work |
| W01 | Prove window adapter — new window test/adapter | A02 | Test app source→Popup/Dialog screen alignment | Correct pixels under stationary and moving windows |
| W02 | Prove live refresh — FrostedPopup/window test | W01 | Move background without changing popup state | Popup remains fresh without idle loop |
| W03 | Migrate menus/dialogs — shared popup files | W02 | Preserve reveal clip, focus, scroll and dismissal | No unsupported shape or interaction regression |
| W04 | Migrate sheets/nested glass — FrostedPopup | W03 | Use exported surface where needed; preserve modal/inset behavior | No self-sampling or unreadable nested control |
| W05 | Migrate selection bar — SongSelection | W04 | Keep nonfocusable Popup and existing behavior | Repeated selection/scroll produces no native recursion |
| **R4** | **Window-surface review** | W03–W05 | Review alignment, refresh and native tests | **Do not proceed with unresolved capture failure** |
| F01 | Sweep optional surfaces — cards/lyrics/sign-in/Plus UI | R3–R4 | Migrate only selected candidates | Coverage table matches actual implementation |
| F02 | Profile candidate — benchmark files | F01 | Compare baseline, aligned Compose and Kyant candidate | Measured attribution of regressions |
| F03 | Optimize — renderer/capture owners | F02 | Remove redundant layers/decorations; no speculative fork | Repeat affected measurements |
| F04 | Accessibility validation — existing/new tests | F03 | Contrast, TalkBack, keyboard, text scale and reduced motion | Required semantics and readability pass |
| F05 | Release/edition validation — both variants | F04 | Check shrinking, contents, identity and size | Riff stays under ceiling; Plus boundaries intact |
| F06 | Retire obsolete renderer — RiffGlass/raw callers | F05 | Remove only unused custom path and comparison switch | One accepted renderer per migrated surface |
| F07 | Final PR gate — verifier | F06 | Run `python scripts/quality/verify.py --lane pr` | Required dual-edition gates pass |
| F08 | Final device/visual acceptance — documented matrix | F07 | Run authorized device checks and review evidence | No unresolved blocker concealed as complete |
| **R5** | **Final acceptance** | F08 | Approve integration record and remaining limitations | **Publication remains separately gated** |

At formal stage completion, follow the supplied `AGENTS.md` requirement for the PR lane. The cheaper focused checks in the active feature plan were defined for those feature phases; they should not silently become permission to omit this migration’s required stage gates.

---

## 14. Testing and acceptance criteria

### Build and dependency acceptance

After authorization, verify:

- Both `riff` and `plus` compile.
- Both editions’ debug unit/Compose tests pass.
- Both release lint tasks pass.
- Both release builds and content checks pass.
- Dependency verification remains enabled.
- No copied demo module or unwanted non-Android runtime enters the APK.
- SDK floor remains 31.
- Riff’s size ceiling remains 16 MiB.
- Mandatory PR lane passes.

Illustrative future focused tasks include:

```text
:app:assembleRiffDebug
:app:assemblePlusDebug
:app:testRiffDebugUnitTest
:app:testPlusDebugUnitTest
:app:lintRiffRelease
:app:lintPlusRelease
```

These were not run.

### Rendering matrix

| Dimension | Required cases |
|---|---|
| Android | API 31, API 33, API 36 |
| Edition | Riff and Riff+ |
| Source | Static pattern, moving pattern, artwork arrival, artwork transition |
| Surface | Button, slider thumb, switch, navigation, popup, sheet |
| Appearance | Riff dark UI under system light/dark; bright/dark/saturated artwork |
| Quality | Full, Reduced, Frost, Solid |
| Motion | Normal, reduced, system animator scale zero |
| Layout | Compact, wide rail, player pane, RTL |
| Text | Default, 1.3×, 1.6× and 2× where supported |
| Lifecycle | Attach/detach, background/foreground, navigation away/back |
| Window | App, Popup, Dialog, modal sheet |
| Media | Artwork, native video, embedded video, live radio fallback |

### Pixel and native-rendering acceptance

Require evidence that:

- The lens displaces background features near its rim.
- Foreground text and icons remain sharp.
- Blur reduces fine detail.
- Source movement appears under a stationary control.
- Control movement samples the correct background.
- Press scaling does not drag the page texture.
- Exported nested glass excludes child content.
- Popup pixels align with the underlying application.
- No stale frame persists after artwork or source changes.
- Repeated selection/menu/sheet operations produce no RenderThread crash.

Robolectric semantic or screenshot tests cannot by themselves prove Android GPU refraction.

### Functional acceptance

Preserve:

- Navigation saved state and back behavior.
- Tab selection timing and Search reachability.
- Mini-player drag/open/close.
- Playback toggles, queue operations and seek commitment.
- Slider callbacks and haptic ticks.
- Parent-owned switch semantics.
- Popup anchoring, focus and dismissal.
- Sheet insets and touch blocking.
- Account and edition behavior.

Use fixtures for account-facing controls. A rendering migration does not authorize real YouTube Music writes.

### Performance acceptance

Use the existing documented budgets, including:

- Tier R action p95: **150 ms**.
- Tier R cold start: **2 seconds**.
- Missed-deadline frames at 60 Hz: **2% Tier R**, **5% Tier L**.
- Retained memory growth: `max(10%, 20 MiB)`.
- Riff release APK: **16 MiB** maximum.

Source: [performance protocol](</C:/Volume D/Riff/docs/quality/performance.md>).

Because the current app already misses some budgets, completion must distinguish:

1. Existing failure.
2. Compose-upgrade effect.
3. Kyant-renderer effect.
4. Newly introduced regression.

Agree a comparative regression tolerance before performance sign-off; do not invent a pass threshold after measurements fail.

---

## 15. Outstanding questions and decisions

### Must be resolved before execution

1. **Scope:** is this a selective enhancement or eventual replacement of every current glass-rendering path?
2. **Navigation fidelity:** may Kyant’s lens appearance differ from the approved outward-reading Riff lens?
3. **Compose alignment:** which stable BOM satisfies the inspected artifacts and Riff’s test stack?
4. **Performance acceptance:** what comparative regression, if any, is acceptable given existing frame-budget misses?
5. **Git checkpoint:** ordinary status commands reported that the environment was not operating as a worktree. HEAD was readable as `caef2e947ec485988ac01a7cd01f434f9a494b0e`, but I cannot certify a clean working tree. Resolve that before edits.

### Decisions that can wait for evidence

- Whether to enable dispersion on small interactive controls.
- Whether to adopt Kyant continuous-corner shapes.
- Whether repeated Settings/Encore cards benefit enough to justify their cost.
- Whether the window adapter needs custom screen-coordinate sampling.
- Whether any device needs a renderer-specific fallback.
- Whether source vendoring is justified by a reproducible Maven-artifact problem.

### Final recommendation

1. **Recommended approach:** official Backdrop **2.0.1** plus carefully adapted Riff components, behind Riff-owned rendering and capture seams.
2. **Safest first milestone:** one reusable, accessible glass button in the diagnostic gallery, verified on API 31 and API 33+ before production rollout.
3. **Major risks:** Compose alignment, recursive capture, cross-window coordinates, existing frame-budget pressure, and visual differences in the navigation lens.
4. **Change confirmation:** **No application files, source files, dependencies, Gradle configurations, or other project files were modified. No builds, tests, installations, formatting, commits, or implementation steps were executed.**

This report ends the research task. Implementation awaits your explicit authorization.
