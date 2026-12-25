package com.musicglass.personal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Owner, 25 December 2026: one background from the bar to the whole player, with no jump at either end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSurfaceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }

    @Test fun theBackgroundIsWholeLongBeforeThePlayerIsAndStaysSo() {
        assertEquals(0f, morphSurfaceAlpha(MORPH_MINI_HANDOFF_END), 0f)
        var p = .18f; while (p <= 1f) { assertEquals("at $p", 1f, morphSurfaceAlpha(p), 0f); p += .01f }
        assertEquals(1f, morphControlsAlpha(1f), 0f); assertEquals(0f, morphControlsAlpha(.08f), 0f)
    }

    @Test fun oneOfTheTwoCoversIsAlwaysWhole() {
        // Two half-shown covers over each other let the background through, which flickered over the whole picture.
        var p = MORPH_SHOWN + .0005f
        while (p <= 1f) { assertEquals("at $p", 1f, maxOf(morphHandoff(p), morphCopyAlpha(p)), 1e-4f); p += .0005f }
        assertEquals(0f, morphHandoff(.96f), 0f); assertEquals(0f, morphCopyAlpha(1f), 0f); assertEquals(0f, morphCopyAlpha(0f), 0f)
    }

    @Test fun theSmallAndTheLargeTitleLieOnOneLine() {
        // Their letters stood apart while one turned into the other: the title was seen twice half-way up.
        val line = MorphLine(); assertEquals("not laid out yet", 0f, line.shift(30f, 1.2f, .3f), 0f)
        line.small = 34f; line.large = 38f
        assertEquals("as the bar draws it", 0f, line.shift(line.small, 1f, 0f), 1e-4f); assertEquals("as the player draws it", 0f, line.shift(line.large, 1f, 1f), 1e-4f)
        for (t in listOf(.1f, .28f, .45f)) { val up = 1f + (20f / 14f - 1f) * t; val down = 14f / 20f * (1f - t) + t
            assertEquals("at $t", line.small * up + line.shift(line.small, up, t), line.large * down + line.shift(line.large, down, t), 1e-3f) }
    }

    @Test fun theFreeEdgeMeltsFromNothing() {
        assertEquals(0f, morphEdgePx(0f, 300f, 1f), 0f); assertEquals(0f, morphEdgePx(-5f, 300f, 1f), 0f)
        assertEquals("the bar's picture is sharp", 0f, morphEdgePx(200f, 80f, morphMelt(0f)), 0f)
        assertEquals(4f, morphEdgePx(1f, 300f, 1f), 0f); assertEquals(135f, morphEdgePx(200f, 300f, 1f), 1e-3f)
        assertEquals(1f, morphInset(0f), 0f); assertEquals(0f, morphInset(.35f), 0f)
    }

    @Test fun aPaletteThatComesAfterTheFirstDrawingDrawsAgain() {
        // The grey background in the owner's video: the colours were set, and nothing drew them until the player rested.
        val state = LivingBackdropState({ true }, { false }, { false }, { 0f }, { 0f })
        val read = mutableSetOf<Any>(); val changed = mutableSetOf<Any>()
        Snapshot.observe(readObserver = { read.add(it) }) { state.hasAnchors() }
        val handle = Snapshot.registerApplyObserver { set, _ -> changed.addAll(set) }
        try { Snapshot.withMutableSnapshot { state.setTargetAnchors(intArrayOf(1, 2, 3, 4)) } } finally { handle.dispose() }
        assertTrue(state.hasAnchors()); assertTrue("drawing hears of it", read.any { it in changed })
    }

    @Test fun theBackgroundKeepsItsColoursFromTheBarToTheWholePlayer() {
        val cover = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); val paint = Paint()
            for (y in 0 until 8) for (x in 0 until 8) { paint.color = android.graphics.Color.rgb(60 + x * 22, 90 + y * 6, 150 - y * 14); c.drawRect(x * 64f, y * 64f, x * 64f + 64, y * 64f + 64, paint) } }
        val file = File(context.cacheDir, "cover.png").apply { outputStream().use { cover.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val address = "file://${file.absolutePath.replace('\\', '/').let { if (it.startsWith("/")) it else "/$it" }}"
        cachePlayerBackdrop(address, backdropImagesFromBitmap(cover))
        val gateway = RecordingGateway(PlaybackUiState(mediaId = "yt:fxsong00001", title = "Fixture Song", artist = "Fixture Artist", durationMs = 200_000, source = "Device", artworkUrl = address)).gateway
        val p = ProviderWorld(context, true).also { world = it; it.route = { error("unscripted ${it.endpoint}") } }.provider
        val progress = mutableFloatStateOf(.3f)
        val look = AccessibilitySettings(context).apply { updateAnimatedCovers(false); updatePlayerLyricLine(false) }
        compose.setContent { CompositionLocalProvider(LocalAccessibilitySettings provides look, LocalMotionPolicy provides MotionPolicy(false, 1f)) { RiffTheme {
            Box(Modifier.fillMaxSize().background(Color.White)) { PlayerMorphHost({ progress.floatValue }, ShellModel(), false, gateway, LocalCollections(context), 0f,
                null, emptyMap(), false, p, {}, { _, _ -> }, {}, {}, {}, {}) } } } }
        compose.waitForIdle(); Thread.sleep(1_500); compose.waitForIdle()
        val pictures = listOf(.05f, .12f, .3f, .5f, .7f, .9f, .97f, .985f, .9985f, 1f).associateWith { at ->
            compose.runOnIdle { progress.floatValue = at }; compose.waitForIdle()
            val view = compose.activity.findViewById<View>(android.R.id.content); lateinit var drawn: Bitmap
            compose.runOnIdle { drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
            File("build/reports/player-surface").apply { mkdirs() }.resolve("p${(at * 10000).toInt()}.png").outputStream().use { drawn.compress(Bitmap.CompressFormat.PNG, 100, it) }
            drawn
        }
        // The same place of the player's own background, right of its rows, wherever the player is.
        val g = { at: Float -> morphGeometry(at) }
        val rest = pictures.getValue(1f); val x = rest.width - 6; val y = rest.height * 6 / 10
        for ((at, drawn) in pictures) if (at >= .7f) {
            val top = ((rest.height - (10 + 58 + 8 + 62) * 2f) * (1f - g(at))).toInt(); val left = (32 * (1f - g(at))).toInt()
            if (y + top >= rest.height || x - 32 + left >= rest.width) continue
            val a = rest.getPixel(x - 32, y); val b = drawn.getPixel(x - 32 + left, y + top)
            val off = maxOf(abs((a shr 16 and 255) - (b shr 16 and 255)), abs((a shr 8 and 255) - (b shr 8 and 255)), abs((a and 255) - (b and 255)))
            assertTrue("at $at the background is $off away from the resting one", off <= 6)
        }
    }
}
