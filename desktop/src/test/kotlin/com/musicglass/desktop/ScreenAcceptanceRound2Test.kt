@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class, androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import com.musicglass.desktop.sync.DesktopSyncStore
import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ScreenAcceptanceRound2Test {

    @Test
    fun syncedPinWithoutArtworkFallsBackToVideoThumbnailAndStripsQueryParams() {
        val noArtJson = """{"t":"pin","title":"Rasputin","subtitle":"Boney M.","kind":"Song","id":"16y1AkoZkmQ"}""".toByteArray()
        val decoded = assertNotNull(DesktopSyncStore.decodePin(noArtJson))
        assertEquals("https://i.ytimg.com/vi/16y1AkoZkmQ/hqdefault.jpg", decoded.artworkUrl)
        assertEquals("https://i.ytimg.com/vi/16y1AkoZkmQ/hqdefault.jpg", decoded.song().artworkUrl)

        val withQuery = ProviderHomeCard(
            title = "Cry",
            subtitle = "Cigarettes After Sex",
            artworkUrl = "https://i.ytimg.com/vi/3XqqkrJENB4/sddefault.jpg?sqp=-oaymwEWCJADEOEB&rs=AOn4CL",
            videoId = "3XqqkrJENB4",
            kind = CatalogKind.Song,
        )
        val encoded = assertNotNull(DesktopSyncStore.encodePin(withQuery))
        val redecoded = assertNotNull(DesktopSyncStore.decodePin(encoded))
        assertEquals("https://i.ytimg.com/vi/3XqqkrJENB4/sddefault.jpg", redecoded.artworkUrl)

        // Already-saved legacy settings.json pins with missing art also self-heal on decode.
        val legacyJson = Json.parseToJsonElement("""[{"title":"Rasputin","subtitle":"Boney M.","kind":"Song","video":"16y1AkoZkmQ"}]""")
        val savedPins = decodeSpeedDialPins(legacyJson)
        assertEquals(1, savedPins.size)
        assertEquals("https://i.ytimg.com/vi/16y1AkoZkmQ/hqdefault.jpg", savedPins.single().artworkUrl)
    }

    @Test
    fun preparedPlayerBackdropComputesBlurAndEdgeLightness() {
        val bright = opaqueArtworkBitmap(IntArray(64 * 64) { 0xFFEEEEEE.toInt() }, 64, 64)
        val prepared = preparePlayerBackdrop(bright, side = 64, radius = 6)
        assertEquals(64, prepared.blurred.width)
        assertEquals(64, prepared.blurred.height)
        assertTrue(prepared.edgeLightness > 0.5f, "light artwork should report high edge lightness")
    }

    @Test
    fun topRightWindowControlsReachVeryTopWithoutResizeCursor() {
        val caption = java.awt.Rectangle(140, 0, 922, 40)
        val maximize = java.awt.Rectangle(1108, 0, 46, 40)
        val controls = java.awt.Rectangle(1062, 0, 139, 40)
        // Top edge over Minimize (y = 0..7) is client hit (0), never HTTOP (12).
        assertEquals(0, chromeHitTest(1080, 1, 1200, 800, 12, false, caption, maximize, controls))
        // Top edge over Maximize (y = 0..7) is HTMAXBUTTON (9), never HTTOP (12).
        assertEquals(9, chromeHitTest(1130, 1, 1200, 800, 12, false, caption, maximize, controls))
        // Top-right corner over Close (y = 0..7, x = 1198) is client hit (0), never HTTOPRIGHT (14).
        assertEquals(0, chromeHitTest(1198, 1, 1200, 800, 12, false, caption, maximize, controls))
        // Top edge over drag area (left of controls) still resizes via HTTOP (12).
        assertEquals(12, chromeHitTest(500, 2, 1200, 800, 12, false, caption, maximize, controls))
    }

    @Test
    fun preparedPlayerBackdropDistinguishesDarkAndLightEdgesInSinglePass() {
        val dark = opaqueArtworkBitmap(IntArray(64 * 64) { 0xFF101014.toInt() }, 64, 64)
        val preparedDark = preparePlayerBackdrop(dark, side = 64, radius = 6)
        assertTrue(preparedDark.edgeLightness < 0.1f, "dark artwork should report low edge lightness: ${preparedDark.edgeLightness}")
    }

    @Test
    fun resizeBorderStaysTightAcrossDisplayScales() {
        assertEquals(4, resizeBorderPx(1.0))
        assertEquals(5, resizeBorderPx(1.25))
        assertEquals(6, resizeBorderPx(1.5))
        assertEquals(6, resizeBorderPx(2.0))
        // Maximized edges return 0 from chromeHitTest, and wmNchittestResult maps 0 to explicit HTCLIENT (1)
        // so DefWindowProcW never overrides maximized edges with resize cursors.
        val maximizedHit = chromeHitTest(0, 400, 1920, 1080, 6, true, java.awt.Rectangle(), java.awt.Rectangle())
        assertEquals(0, maximizedHit)
        assertEquals(1L, wmNchittestResult(maximizedHit))
        assertEquals(11L, wmNchittestResult(11))
    }

    @Test
    fun desktopUsesFullKyantGlassAndCrispFullHintedClearTypeByDefault() {
        assertEquals(GlassQuality.Full, ShownGlassQuality)
        val settings = RiffClearType.paragraphStyle!!.fontRasterizationSettings
        assertEquals(androidx.compose.ui.text.FontSmoothing.SubpixelAntiAlias, settings.smoothing)
        assertEquals(androidx.compose.ui.text.FontHinting.Full, settings.hinting)
        assertEquals(false, settings.subpixelPositioning)
        assertEquals(true, settings.autoHintingForced)
    }

    @Test
    fun localPlaylistsContainingTrackIdentifiesDuplicatePlaylists() {
        val dir = java.nio.file.Files.createTempDirectory("riff-playlist-dup").toFile()
        try {
            com.musicglass.data.SqliteLibraryRepository(java.io.File(dir, "library.db")).use { store ->
                val repo = com.musicglass.data.PlaylistRepository(store)
                val p1 = repo.create(com.musicglass.data.Scopes.LOCAL, "Chill")
                val p2 = repo.create(com.musicglass.data.Scopes.LOCAL, "Workout")
                val p3 = repo.create(com.musicglass.data.Scopes.LOCAL, "Focus")
                val track = com.musicglass.data.TrackRecord(com.musicglass.data.Scopes.LOCAL, "youtube:abc12345678", "Song", "Artist")
                val other = com.musicglass.data.TrackRecord(com.musicglass.data.Scopes.LOCAL, "youtube:zzz99999999", "Other", "Artist")
                repo.add(com.musicglass.data.Scopes.LOCAL, p1, track)
                repo.add(com.musicglass.data.Scopes.LOCAL, p2, other)
                repo.add(com.musicglass.data.Scopes.LOCAL, p3, track)
                val found = repo.playlistsContaining(listOf(com.musicglass.data.Scopes.LOCAL, com.musicglass.data.Scopes.GUEST), track.id)
                assertEquals(setOf(p1, p3), found)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun undecoratedResizerIsZeroedOnWindowsAndWhenMaximized() {
        assertEquals(0f, undecoratedResizerThicknessFor(isWindows = true, maximized = false).value)
        assertEquals(0f, undecoratedResizerThicknessFor(isWindows = true, maximized = true).value)
        assertEquals(0f, undecoratedResizerThicknessFor(isWindows = false, maximized = true).value)
        assertTrue(undecoratedResizerThicknessFor(isWindows = false, maximized = false).value > 0f)
    }

    @Test
    fun smoothScrollMathIsFrameRateIndependentAndDistinguishesTrackpadFromWheel() {
        // Discrete mouse wheel rotations are whole integers; trackpads emit fractional rotations.
        assertTrue(isDiscreteWheelEvent(null))
        assertTrue(isDiscreteWheelEvent(1.0))
        assertTrue(isDiscreteWheelEvent(-2.0))
        assertFalse(isDiscreteWheelEvent(0.0))
        assertFalse(isDiscreteWheelEvent(0.125))
        assertFalse(isDiscreteWheelEvent(-0.37))

        // Exponential smoothing covers the same distance over 16.6ms (1x60Hz) as over 2x8.3ms (2x120Hz).
        val rem = 120f
        val oneFrame60 = smoothScrollStep(rem, 1f / 60f)
        val first120 = smoothScrollStep(rem, 1f / 120f)
        val second120 = smoothScrollStep(rem - first120, 1f / 120f)
        assertEquals(oneFrame60, first120 + second120, 0.05f, "60Hz and 120Hz should travel identically in the same wall time")
        assertTrue(oneFrame60 in 15f..35f, "Single 60Hz frame should ease smoothly rather than jump all at once: $oneFrame60")

        // Momentum scales up cleanly on rapid notches and caps at max.
        assertEquals(1f, wheelMomentumMultiplier(1), 0.001f)
        assertTrue(wheelMomentumMultiplier(3) > wheelMomentumMultiplier(1))
        assertTrue(wheelMomentumMultiplier(10) <= 1.46f)
    }

    @Test
    fun smoothWheelScrollAdvancesRiffLazyColumnAcrossFrames() = withOffscreenUi { ui ->
        val state = androidx.compose.foundation.lazy.LazyListState()
        val scene = androidx.compose.ui.ImageComposeScene(400, 300, androidx.compose.ui.unit.Density(1f), ui) {
            RiffTheme(reducedMotion = false) {
                RiffLazyColumn(
                    modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                    state = state,
                ) {
                    items(40) { index ->
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxWidth().height(48.dp)
                        ) { RiffText("Row $index") }
                    }
                }
            }
        }
        try {
            repeat(4) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            assertEquals(0, state.firstVisibleItemIndex)
            assertEquals(0, state.firstVisibleItemScrollOffset)

            // Send a discrete mouse-wheel downward notch (+1.0).
            scene.sendPointerEvent(
                androidx.compose.ui.input.pointer.PointerEventType.Scroll,
                position = androidx.compose.ui.geometry.Offset(200f, 150f),
                scrollDelta = androidx.compose.ui.geometry.Offset(0f, 1f),
            )
            // Step through several 16ms frames and verify the list glides smoothly past row 0.
            var lastOffset = 0
            var progressedFrames = 0
            for (frame in 5..25) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                scene.render(frame * 16_000_000L).close()
                val totalPx = state.firstVisibleItemIndex * 48 + state.firstVisibleItemScrollOffset
                if (totalPx > lastOffset) progressedFrames++
                lastOffset = totalPx
            }
            assertTrue(lastOffset >= 80, "Wheel notch should scroll smoothly (~102dp): moved ${lastOffset}px")
            assertTrue(progressedFrames >= 4, "Smooth scroll should animate across multiple frames, got $progressedFrames")
        } finally {
            scene.close()
        }
    }

    @Test
    fun desktopStartupLookCoversAllIconDesignsAllPresetsAndCustomColors() {
        // Every IconDesign maps to its own distinct design & carries the chosen accent/partner for glows.
        val byDesign = IconDesign.entries.map { design ->
            desktopStartupLook(design.key, AccentPreset.Teal.key)
        }
        assertEquals(16, byDesign.map { it.design }.toSet().size)
        byDesign.forEach { look ->
            assertEquals(AccentPreset.Teal.icon, look.accent)
            assertEquals(AccentPreset.Teal.partner, look.glowSecondary)
        }
        // Every AccentPreset updates the startup accent colour.
        assertEquals(16, AccentPreset.entries.map { desktopStartupLook(IconDesign.A.key, it.key).accent }.toSet().size)
        // Custom colour mode preserves the exact custom hex colour on the waves and glow.
        val custom = desktopStartupLook(IconDesign.Ring.key, AccentPreset.Rose.key, AccentMode.Custom.key, 0xFF18E299)
        assertEquals(IconDesign.Ring, custom.design)
        assertEquals(0xFF18E299, custom.accent)
        assertEquals(0xFF18E299, custom.ribbons)
    }

    @Test
    fun desktopStartupOverlayRendersAllSixteenIconDesignsAndFinishesCleanly() = withOffscreenUi { ui ->
        for (design in IconDesign.entries) {
            var finished = false
            val look = desktopStartupLook(design.key, AccentPreset.Blue.key)
            val scene = androidx.compose.ui.ImageComposeScene(640, 400, androidx.compose.ui.unit.Density(1f), ui) {
                RiffTheme(reducedMotion = false) {
                    DesktopStartupOverlay(visible = true, look = look, onFinished = { finished = true })
                }
            }
            try {
                // Run through both phases at display cadence. Jumping timestamps models missed frames.
                repeat((DESKTOP_WAVE_ARRIVAL_MS + DESKTOP_DISSOLVE_MS) / 16 + 24) { frame ->
                    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                    scene.render(frame * 16_000_000L).close()
                    kotlinx.coroutines.yield()
                }
                assertTrue(finished, "Startup overlay for ${design.key} should complete and call onFinished")
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun desktopStartupOverlayTwoPhaseHandoffWaitsForShellBeforeDissolve() = withOffscreenUi { ui ->
        var frame = 0L
        val shellReady = androidx.compose.runtime.mutableStateOf(false)
        val shellLaidOut = androidx.compose.runtime.mutableStateOf(false)
        var finished = false
        var waveStarted = false
        var revealedAtFrame = -1L
        var dissolvedAtFrame = -1L
        val look = desktopStartupLook(IconDesign.Duotone.key, AccentPreset.Rose.key)
        val scene = androidx.compose.ui.ImageComposeScene(640, 400, androidx.compose.ui.unit.Density(1f), ui) {
            RiffTheme(reducedMotion = false) {
                DesktopStartupOverlay(
                    visible = true,
                    look = look,
                    waitForShell = !shellReady.value,
                    shellLaidOut = shellLaidOut.value,
                    onPrepareShell = { shellReady.value = true },
                    onWaveStart = { waveStarted = true },
                    onRevealShell = { revealedAtFrame = frame },
                    onDissolveStart = { dissolvedAtFrame = frame },
                    onFinished = { finished = true },
                )
            }
        }
        suspend fun renderFrames(count: Int) {
            repeat(count) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                scene.render(frame++ * 16_000_000L).close()
                kotlinx.coroutines.yield()
            }
        }
        try {
            // Owner, 11 December 2026 ("the app loads in the background DURING the time when the animation plays"): the
            // shell composes after the first frame while the wave starts at once; the logo holds after the wave only
            // until the shell is laid out, then dissolves.
            // Owner, 12 December 2026: a few frames on the plain backdrop first (the window's frame, the GPU warm-up).
            renderFrames(8)
            assertTrue(waveStarted, "The wave plays while the workspace loads")
            // Owner, 12 December 2026: the workspace composes once the wave has played, not during it.
            renderFrames(20)
            assertFalse(shellReady.value, "The workspace is not composed while the wave plays")
            renderFrames(DESKTOP_WAVE_ARRIVAL_MS / 16)
            assertTrue(shellReady.value, "The workspace composes once the wave has played")
            assertFalse(finished, "The overlay holds until the workspace is laid out")
            assertEquals(-1L, revealedAtFrame, "The workspace stays undrawn while the shell is not laid out")
            scene.render(frame++ * 16_000_000L).use { image ->
                org.jetbrains.skia.Bitmap.makeFromImage(image).use { bitmap ->
                    assertEquals(255, bitmap.getColor(10, 10) ushr 24, "The overlay stays opaque while it holds")
                }
            }
            shellLaidOut.value = true
            renderFrames(STARTUP_TEST_HOLD_FRAMES + 10)
            var fading = false
            repeat(70) {
                if (!fading) {
                    renderFrames(1)
                    scene.render(frame++ * 16_000_000L).use { image ->
                        org.jetbrains.skia.Bitmap.makeFromImage(image).use { bitmap ->
                            fading = bitmap.getColor(10, 10) ushr 24 in 1..254
                        }
                    }
                }
            }
            assertTrue(fading, "The overlay fades once the workspace is laid out")
            // Owner, 12 December 2026: the workspace is drawn beneath the opaque logo before the fade, frames apart.
            assertTrue(revealedAtFrame >= 0, "The workspace is drawn before the fade")
            assertTrue(dissolvedAtFrame - revealedAtFrame >= STARTUP_SHELL_DRAW_FRAMES,
                "The logo holds $STARTUP_SHELL_DRAW_FRAMES frames over the newly drawn workspace (reveal $revealedAtFrame, fade $dissolvedAtFrame)")
            renderFrames(25)
            assertTrue(finished, "Phase 2 must dissolve and finish after shell lays out")
        } finally {
            scene.close()
        }
    }

    @Test
    fun windowsDesktopPathUsesLocalAppData() {
        val win = DesktopPaths.defaultRoot(localAppData = "C:\\Users\\Alex\\AppData\\Local", home = "C:\\Users\\Alex", xdgDataHome = "/ignored")
        assertTrue(win.path.replace('\\', '/').endsWith("AppData/Local/Riff/stable"))
    }
}
