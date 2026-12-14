package com.musicglass.desktop

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MsiPolishRoundTest {
    @Test
    fun appIconEncodesValidMultiResolutionPngIco() {
        val sizes = listOf(16, 24, 32, 48, 64, 128, 256)
        val bytes = AppIcon.encodeIco(IconDesign.Ring, AccentPreset.entries.last(), sizes)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, buf.short.toInt())
        assertEquals(1, buf.short.toInt())
        assertEquals(sizes.size, buf.short.toInt())
        for (size in sizes) {
            val w = buf.get().toInt() and 0xFF
            val h = buf.get().toInt() and 0xFF
            val expectedDim = if (size >= 256) 0 else size
            assertEquals(expectedDim, w)
            assertEquals(expectedDim, h)
            buf.get() // palette
            buf.get() // reserved
            assertEquals(1, buf.short.toInt())
            assertEquals(32, buf.short.toInt())
            val frameSize = buf.int
            val frameOffset = buf.int
            assertTrue(frameSize > 32)
            assertTrue(frameOffset + frameSize <= bytes.size)
            // Verify PNG magic bytes 89 50 4E 47 at each frame's offset.
            assertEquals(0x89.toByte(), bytes[frameOffset])
            assertEquals(0x50.toByte(), bytes[frameOffset + 1])
            assertEquals(0x4E.toByte(), bytes[frameOffset + 2])
            assertEquals(0x47.toByte(), bytes[frameOffset + 3])
        }
    }

    @Test
    fun windowsShortcutIconSyncUpdatesOnlyRiffShortcutsAndCleansStaleIcos() {
        if (!System.getProperty("os.name").startsWith("Windows")) return
        val tempRoot = Files.createTempDirectory("riff-icon-sync-test").toFile()
        try {
            val shortcutDir = File(tempRoot, "shortcuts").apply { mkdirs() }
            val fakeRiffExe = File(tempRoot, "Riff.exe").apply { writeBytes(ByteArray(4)) }
            val fakeOtherExe = File(tempRoot, "OtherApp.exe").apply { writeBytes(ByteArray(4)) }
            val riffLnk = File(shortcutDir, "Riff.lnk")
            val otherLnk = File(shortcutDir, "OtherApp.lnk")

            assertTrue(WindowsShortcutIconSync.createShortcutForTest(riffLnk, fakeRiffExe.absolutePath, fakeRiffExe.absolutePath))
            assertTrue(WindowsShortcutIconSync.createShortcutForTest(otherLnk, fakeOtherExe.absolutePath, fakeOtherExe.absolutePath))

            val firstIco = WindowsShortcutIconSync.syncIcon(
                design = IconDesign.Ring,
                colour = AccentPreset.entries.last(),
                dataRoot = tempRoot,
                shortcutDirs = listOf(shortcutDir),
            )
            assertTrue(firstIco.isFile && firstIco.length() > 100L)
            val riffInfo = assertNotNull(WindowsShortcutIconSync.readShortcutInfo(riffLnk))
            assertTrue(riffInfo.second.equals(firstIco.absolutePath, ignoreCase = true), "Expected Riff.lnk icon=${firstIco.absolutePath}, got=${riffInfo.second}")
            val otherInfo = assertNotNull(WindowsShortcutIconSync.readShortcutInfo(otherLnk))
            assertTrue(otherInfo.second.equals(fakeOtherExe.absolutePath, ignoreCase = true), "Non-Riff shortcut must remain untouched")

            // Switching to a second icon style updates the Riff shortcut and removes the stale .ico file.
            val secondIco = WindowsShortcutIconSync.syncIcon(
                design = IconDesign.Duotone,
                colour = AccentPreset.Rose,
                dataRoot = tempRoot,
                shortcutDirs = listOf(shortcutDir),
            )
            assertTrue(secondIco.isFile)
            assertFalse(firstIco.exists(), "Stale .ico file should be removed")
            val updatedInfo = assertNotNull(WindowsShortcutIconSync.readShortcutInfo(riffLnk))
            assertTrue(updatedInfo.second.equals(secondIco.absolutePath, ignoreCase = true))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun preparePlayerBackdropExtractsWarmDominantColorAndDeckMeshFromBitmap() {
        val side = 64
        val pixels = IntArray(side * side) { idx ->
            val x = idx % side
            val y = idx / side
            val r = (190 + (x / 2)).coerceAtMost(235)
            val g = (102 + (y / 3)).coerceAtMost(140)
            val b = (42 + ((x + y) / 6)).coerceAtMost(72)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val bitmap = opaqueArtworkBitmap(pixels, side, side)
        val prepared = preparePlayerBackdrop(bitmap, side = 48, radius = 5)

        assertTrue(prepared.dominantColor.red > prepared.dominantColor.green, "Warm cover should produce warm red>green dominant color")
        assertTrue(prepared.dominantColor.green > prepared.dominantColor.blue, "Warm cover should produce warm green>blue dominant color")
        assertEquals(BACKDROP_GRID * BACKDROP_GRID, prepared.deckMesh.size)

        val anchors = quadrantAnchors(prepared.deckMesh)
        assertEquals(4, anchors.size)
        for (anchor in anchors) {
            assertNotEquals(0xFF141820.toInt(), anchor, "Anchor must come from cover pixels, not grey-blue fallback")
            val r = (anchor shr 16) and 0xFF
            val g = (anchor shr 8) and 0xFF
            val b = anchor and 0xFF
            assertTrue(r > g && g > b, "Quadrant anchor should stay warm ochre/terracotta (got r=$r, g=$g, b=$b)")
        }
    }

    @Test
    fun ghostWarmPlayerArtworkProvidesCompleteBackdropAndDeckMesh() {
        val warm = ghostWarmPlayerArtwork()
        val image = assertNotNull(warm.image)
        val backdrop = assertNotNull(warm.backdrop)
        assertTrue(image.width >= 16 && image.height >= 16)
        assertEquals(BACKDROP_GRID * BACKDROP_GRID, backdrop.deckMesh.size)
    }

    @Test
    fun screenReaderBridgeExplicitlyDisablesAssistiveTechnologiesWhenNoReaderRunning() {
        val key = "javax.accessibility.assistive_technologies"
        val previous = System.getProperty(key)
        try {
            System.clearProperty(key)
            ScreenReaderBridge.configure(running = false)
            assertEquals("", System.getProperty(key))
            System.clearProperty(key)
            ScreenReaderBridge.configure(running = true)
            assertEquals("com.sun.java.accessibility.AccessBridge", System.getProperty(key))
        } finally {
            if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
        }
    }

    @Test
    fun zeroFboCoverEdgeFadeShaderCompilesAndFeathersRightEdgeOnly() {
        val effect = assertNotNull(PlayerCoverEdgeFadeShaderFactory.effect(), "SkSL cover edge-fade shader must compile")
        val srcPixels = IntArray(32 * 32) { 0xFFCC4422.toInt() }
        val artwork = opaqueArtworkBitmap(srcPixels, 32, 32)

        fun renderSample(strength: Float): org.jetbrains.skia.Bitmap {
            val out = org.jetbrains.skia.Bitmap()
            out.allocN32Pixels(100, 100, false)
            val canvas = org.jetbrains.skia.Canvas(out)
            canvas.clear(0x00000000)
            val builder = org.jetbrains.skia.RuntimeShaderBuilder(effect)
            val skiaBitmap = org.jetbrains.skia.Bitmap().apply {
                allocN32Pixels(32, 32, true)
                org.jetbrains.skia.Canvas(this).clear(0xFFCC4422.toInt())
                setImmutable()
            }
            val imgShader = skiaBitmap.makeShader(
                org.jetbrains.skia.FilterTileMode.CLAMP,
                org.jetbrains.skia.FilterTileMode.CLAMP,
                org.jetbrains.skia.SamplingMode.LINEAR,
                org.jetbrains.skia.Matrix33(100f / 32f, 0f, 0f, 0f, 100f / 32f, 0f, 0f, 0f, 1f),
            )
            val paint = org.jetbrains.skia.Paint()
            try {
                builder.child("uImg", imgShader)
                builder.uniform("uFadeStart", 76f)
                builder.uniform("uFadeWidth", 24f)
                builder.uniform("uStrength", strength)
                builder.uniform("uAlpha", 1f)
                val shader = builder.makeShader()
                try {
                    paint.shader = shader
                    canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(0f, 0f, 100f, 100f), paint)
                } finally {
                    paint.shader = null
                    shader.close()
                }
            } finally {
                imgShader.close()
                paint.close()
                canvas.close()
            }
            assertTrue(artwork.width == 32)
            return out
        }

        val feathered = renderSample(1f)
        try {
            val leftAlpha = (feathered.getColor(10, 50) ushr 24) and 0xFF
            val midFadeAlpha = (feathered.getColor(88, 50) ushr 24) and 0xFF
            val rightAlpha = (feathered.getColor(99, 50) ushr 24) and 0xFF
            assertEquals(255, leftAlpha, "Left edge must stay fully opaque")
            assertTrue(midFadeAlpha in 80..180, "Mid-fade should be smoothly translucent, got $midFadeAlpha")
            assertTrue(rightAlpha <= 12, "Right edge must feather to near-transparent, got $rightAlpha")
        } finally {
            feathered.close()
        }

        val sharp = renderSample(0f)
        try {
            val rightAlpha = (sharp.getColor(99, 50) ushr 24) and 0xFF
            assertEquals(255, rightAlpha, "With strength=0f the right edge must stay fully opaque")
        } finally {
            sharp.close()
        }
    }

    @Test
    fun videoFramesMatchStaticArtworkRgba8888ColorTypeWithoutMutatingInput() {
        val bgra = byteArrayOf(
            0, 0, 255.toByte(), 0, // red with zero alpha padding
            255.toByte(), 0, 0, 0, // blue with zero alpha padding
        )
        val snapshotBefore = bgra.copyOf()
        val staticCover = opaqueArtworkBitmap(intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt()), 2, 1)
        val videoFrame = assertNotNull(bgraToImageBitmap(bgra, 2, 1))

        assertTrue(bgra.contentEquals(snapshotBefore), "bgraToImageBitmap must not mutate caller buffer in place")
        val staticSkia = staticCover.asSkiaBitmap()
        val videoSkia = videoFrame.asSkiaBitmap()
        assertEquals(staticSkia.colorType, videoSkia.colorType, "Animated video frames must share RGBA_8888 PSOs with static covers")
        assertEquals(staticSkia.alphaType, videoSkia.alphaType)
        assertTrue(videoSkia.isImmutable, "Video bitmap must be immutable so Skia caches its D3D12 texture")
        assertEquals(0xFFFF0000.toInt(), videoSkia.getColor(0, 0))
        assertEquals(0xFF0000FF.toInt(), videoSkia.getColor(1, 0))
    }

    @Test
    fun coverEdgeFadeShaderAppliesCircularScreenSpaceCornersWithoutClip() {
        val effect = assertNotNull(PlayerCoverEdgeFadeShaderFactory.effect())
        val out = org.jetbrains.skia.Bitmap().apply { allocN32Pixels(200, 100, false) }
        val canvas = org.jetbrains.skia.Canvas(out)
        canvas.clear(0x00000000)
        val builder = org.jetbrains.skia.RuntimeShaderBuilder(effect)
        val colorShader = org.jetbrains.skia.Shader.makeColor(0xFFDD5533.toInt())
        val paint = org.jetbrains.skia.Paint()
        try {
            builder.child("uImg", colorShader)
            builder.uniform("uSize", 200f, 100f)
            // Simulate non-uniform flight scale (200x100 scaled by 0.5 x 1.0 -> 100x100 screen square) with 16px corners.
            builder.uniform("uScale", 0.5f, 1.0f)
            builder.uniform("uCornerRadius", 16f)
            builder.uniform("uFadeStart", 160f)
            builder.uniform("uFadeWidth", 40f)
            builder.uniform("uStrength", 0f)
            builder.uniform("uAlpha", 1f)
            val shader = builder.makeShader()
            try {
                paint.shader = shader
                canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(0f, 0f, 200f, 100f), paint)
            } finally {
                paint.shader = null
                shader.close()
            }
            // Top-left outermost pixel (dx = 0.25, dy = 0.5) lies outside the 16px corner circle -> transparent.
            val cornerOutAlpha = (out.getColor(0, 0) ushr 24) and 0xFF
            assertEquals(0, cornerOutAlpha, "Outermost corner pixel must be masked out by SDF corner radius")
            // Straight top edge away from corners (x=100 -> dx=50 >= 16, y=0 -> dy=0.5) must stay 100% opaque.
            val topEdgeAlpha = (out.getColor(100, 0) ushr 24) and 0xFF
            assertEquals(255, topEdgeAlpha, "Straight edges outside corner squares must remain crisp and opaque")
            // Center pixel must stay 100% opaque.
            val centerAlpha = (out.getColor(100, 50) ushr 24) and 0xFF
            assertEquals(255, centerAlpha)
        } finally {
            colorShader.close()
            paint.close()
            canvas.close()
            out.close()
        }
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun keptFullPlayerStaysWarmAcrossCloseAndReopenWithoutExposingClosedSemanticsOrStealingFocus() = withOffscreenUi { ui ->
        val song = FixtureTracks.all.first()
        val snapshot = mutableStateOf(HostSnapshot(currentTrack = song, playerOpen = true))
        var workspaceFocused = false
        val workspaceFocus = FocusRequester()
        var workspaceCompositions = 0
        var frame = 0L
        lateinit var scene: ImageComposeScene
        fun hasSemantics(desc: String): Boolean {
            fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }.any {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.toString() == desc }
            }
        }
        fun settle(frames: Int) {
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                scene.render(++frame * 16_666_667L).close()
            }
        }
        scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(false) {
                val workspace: @androidx.compose.runtime.Composable () -> Unit = remember {
                    {
                        SideEffect { workspaceCompositions++ }
                        Box(
                            Modifier
                                .size(120.dp)
                                .focusRequester(workspaceFocus)
                                .onFocusChanged { workspaceFocused = it.isFocused }
                                .focusable(),
                        )
                        LaunchedEffect(Unit) { workspaceFocus.requestFocus() }
                    }
                }
                RiffPlayerHost(snapshot.value, remember { mutableStateOf(0L) }, {}, content = workspace)
            }
        }
        try {
            settle(8)
            assertTrue(hasSemantics("Player artwork"), "Open player must expose semantics")
            // Close the player and let its exit animation settle.
            snapshot.value = snapshot.value.copy(playerOpen = false)
            settle(60)
            assertFalse(hasSemantics("Player artwork"), "Parked closed player must strip all overlay semantics")
            workspaceFocus.requestFocus()
            settle(4)
            assertTrue(workspaceFocused, "Workspace control must retain focus while player is parked")
            val compsBeforeReopen = workspaceCompositions
            // Reopen the kept player: semantics return on the very first frame without recomposing workspace content.
            snapshot.value = snapshot.value.copy(playerOpen = true)
            settle(1)
            assertTrue(hasSemantics("Player artwork"), "Reopened kept player must restore semantics on frame 1")
            assertEquals(compsBeforeReopen, workspaceCompositions, "Reopening kept player must not recompose workspace content")
        } finally {
            scene.close()
        }
    }
}
