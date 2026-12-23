package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Desktop list A, B and F2 (23 December 2026): what the changes between pages, grounds and menus look like, in pixels. */
class TransitionPixelsTest {
    private val calm = MotionPolicy(reduced = false, scale = 1f)

    private inner class Rig(motion: MotionPolicy = calm, content: @Composable () -> Unit) : AutoCloseable {
        private var clock = 0L
        private val scene = ImageComposeScene(240, 120, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalMotionPolicy provides motion) { content() }
        }
        /** Red, green and blue at a point after another [ms]. */
        fun after(ms: Int, x: Int = 120, y: Int = 60): List<Int> {
            var out = emptyList<Int>()
            var left = ms
            do {
                Snapshot.sendApplyNotifications()
                scene.render(clock).use { image ->
                    val c = image.toComposeImageBitmap().toPixelMap()[x, y]
                    out = listOf(c.red, c.green, c.blue).map { (it * 255f).toInt() }
                }
                val step = minOf(16, left.coerceAtLeast(1)); clock += step * 1_000_000L; left -= step
            } while (left > 0)
            return out
        }
        override fun close() = scene.close()
    }

    private fun page(route: WorkspaceRoute, move: NavMove = NavMove.Root) = NavEntry(route, RouteArgs(), route.name, move)

    @Test fun aKeptPageFadesInOverTheOneItReplaces() {
        val entry = mutableStateOf(page(WorkspaceRoute.Home))
        Rig { Box(Modifier.fillMaxSize().background(Color.Black)) {
            RouteHost(entry.value) { shown -> Box(Modifier.fillMaxSize().background(if (shown.route == WorkspaceRoute.Home) Color.Red else Color.Blue)) }
        } }.use { rig ->
            assertTrue(rig.after(100)[0] > 250, "the first page of all is there at once")
            // Build Library, and go back, so both are kept.
            entry.value = page(WorkspaceRoute.Library); assertTrue(rig.after(500)[2] > 250)
            entry.value = page(WorkspaceRoute.Home); assertTrue(rig.after(500)[0] > 250)
            entry.value = page(WorkspaceRoute.Library)
            val start = rig.after(1)
            assertTrue(start[0] > 200 && start[2] < 60, "the old page is still there and the new one has only begun: $start")
            val middle = rig.after(60)
            assertTrue(middle[2] in 40..250, "the new page is part of the way in: $middle")
            assertEquals(listOf(0, 0, 255), rig.after(400))
        }
    }

    @Test fun backBringsAKeptPageInFromTheStart() {
        val entry = mutableStateOf(page(WorkspaceRoute.Home))
        Rig { Box(Modifier.fillMaxSize().background(Color.Black)) {
            RouteHost(entry.value) { shown -> Box(Modifier.fillMaxSize().background(if (shown.route == WorkspaceRoute.Home) Color.Red else Color.Blue)) }
        } }.use { rig ->
            rig.after(100)
            entry.value = page(WorkspaceRoute.Downloads, NavMove.Deeper); assertTrue(rig.after(500)[2] > 250)
            entry.value = page(WorkspaceRoute.Home, NavMove.Back)
            rig.after(40)
            // Part of the way in, its right-hand edge has not yet reached the window's; its left-hand edge is past it.
            assertTrue(rig.after(1, x = 2)[0] > rig.after(1, x = 238)[0], "Home comes back from the start")
            assertEquals(listOf(255, 0, 0), rig.after(500, x = 238))
        }
    }

    @Test fun oneGroundFadesIntoTheNextWithoutAFlash() {
        val spec = mutableStateOf<PageGroundSpec>(PageGroundSpec.PodcastGround(Color(0xFF8040C0), Color(0xFF402060)))
        Rig { Box(Modifier.fillMaxSize().background(Color.Black)) { PageGround(spec.value, Modifier.fillMaxSize()) } }.use { rig ->
            val from = rig.after(50)
            for (next in listOf(PageGroundSpec.FixedTone(Color(0xFF206040)), PageGroundSpec.DarkGlow, PageGroundSpec.PodcastGround(Color(0xFF8040C0), Color(0xFF402060)))) {
                val before = rig.after(1)
                spec.value = next
                val seen = (0 until 25).map { rig.after(16) }
                val after = rig.after(300)
                seen.forEach { rgb -> rgb.forEachIndexed { i, v ->
                    assertTrue(v in minOf(before[i], after[i]) - 3..maxOf(before[i], after[i]) + 3, "$next: $rgb is not between $before and $after")
                } }
            }
            assertEquals(from, rig.after(1), "it ends where it began")
        }
    }

    /** Desktop list, page switching (23 December 2026): the grounds of the main pages fade without a layer, and look the same. */
    @Test fun aPodcastGroundFadesInEvenlyFromTopToBottom() {
        val podcast = PageGroundSpec.PodcastGround(Color(0xFFC080C0), Color(0xFF804060))
        assertTrue(resolvePageGround(podcast).fadesAsOneRect)
        assertTrue(resolvePageGround(PageGroundSpec.FixedTone(Color.Red)).fadesAsOneRect)
        assertTrue(!resolvePageGround(PageGroundSpec.MoodWash(Color.Red)).fadesAsOneRect, "two rectangles")
        assertTrue(!resolvePageGround(PageGroundSpec.MoodTint(Color.Red)).fadesAsOneRect, "a shade over the colour")
        assertTrue(!resolvePageGround(podcast.copy(mid = Color.Red.copy(alpha = 0.5f))).fadesAsOneRect, "the floor shows through")
        val spec = mutableStateOf<PageGroundSpec>(PageGroundSpec.FixedTone(Color.White))
        Rig { Box(Modifier.fillMaxSize().background(Color.Black)) { PageGround(spec.value, Modifier.fillMaxSize()) } }.use { rig ->
            assertEquals(listOf(255, 255, 255), rig.after(50))
            spec.value = podcast
            rig.after(100)
            val heights = listOf(2, 30, 60, 90, 117)
            val middle = heights.map { rig.after(0, y = it) }
            // The gradient and the flat floor under it are two rectangles: a gap or an overlap would show as a line where they meet.
            val join = (120 * RiffRedesignPodcasts.stageFloorStop).toInt()
            (join - 3..join + 3).map { rig.after(0, y = it) }.zipWithNext { above, below ->
                above.zip(below).forEach { (one, next) -> assertTrue(kotlin.math.abs(one - next) <= 4, "a line at the join: $above, $below") }
            }
            val end = rig.after(600).let { heights.map { y -> rig.after(0, y = y) } }
            // How far each height has come from white; one fade gives the same share at every height and in every colour.
            val shares = middle.zip(end).flatMap { (m, e) -> m.zip(e).map { (now, last) -> (255f - now) / (255f - last) } }
            assertTrue(shares.average() in 0.05..0.95, "part of the way in: $middle")
            assertTrue(shares.max() - shares.min() < 0.04f, "an even fade: $shares")
        }
    }

    @Test fun aMenuThatIsTakenAwayFadesOut() {
        for (popup in listOf(false, true)) {
            val open = mutableStateOf(true)
            Rig { Box(Modifier.fillMaxSize().background(Color.Black)) { LeavingPartsHost {
                val menu = @Composable { Box(Modifier.comesAndGoes(sheet = true).size(100.dp).background(Color.White)) }
                if (open.value) { if (popup) Popup { menu() } else Box(Modifier.offset(20.dp, 20.dp)) { menu() } }
            } } }.use { rig ->
                val x = if (popup) 40 else 60
                assertTrue(rig.after(1, x, 50)[0] < 60, "it does not appear at full strength")
                assertTrue(rig.after(400, x, 50)[0] > 250, "popup=$popup")
                open.value = false
                assertTrue(rig.after(1, x, 50)[0] > 180, "it is still there in the frame it was closed (popup=$popup)")
                assertTrue(rig.after(32, x, 50)[0] in 5..250, "popup=$popup")
                assertEquals(0, rig.after(150, x, 50)[0], "popup=$popup")
            }
        }
    }

    @Test fun withReducedMotionEverythingChangesAtOnce() {
        val open = mutableStateOf(false)
        val entry = mutableStateOf(page(WorkspaceRoute.Home))
        Rig(MotionPolicy(reduced = true, scale = 1f)) { Box(Modifier.fillMaxSize().background(Color.Black)) { LeavingPartsHost {
            RouteHost(entry.value) { shown -> Box(Modifier.fillMaxSize().background(if (shown.route == WorkspaceRoute.Home) Color.Red else Color.Blue)) }
            if (open.value) Box(Modifier.comesAndGoes().size(100.dp).background(Color.White))
        } } }.use { rig ->
            rig.after(50); open.value = true
            assertEquals(listOf(255, 255, 255), rig.after(1, 50, 50))
            open.value = false
            assertEquals(listOf(255, 0, 0), rig.after(1, 50, 50))
            entry.value = page(WorkspaceRoute.Library); rig.after(64)
            entry.value = page(WorkspaceRoute.Home); assertTrue(abs(rig.after(17)[0] - 255) < 2)
        }
    }
}
