package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Page switching (23 December 2026): a prepared page is drawn once out of sight, so its first visit does not freeze. */
class PageWarmUpTest {
    private fun root(route: WorkspaceRoute, n: Int) = NavEntry(route, RouteArgs(), "nav-$n")
    private val tones = mapOf(WorkspaceRoute.Home to Color.Red, WorkspaceRoute.Podcasts to Color.Green)

    /** [covered]: with the opaque backdrop the window has between the page being prepared and the page on screen. */
    private fun seenWhileWarming(page: WorkspaceRoute, covered: Boolean): Pair<List<Color>, Map<WorkspaceRoute, Int>> {
        val warmUp = PageWarmUp()
        val shown = mutableStateOf(root(WorkspaceRoute.Home, 1))
        val go = mutableStateOf(false)
        val draws = mutableMapOf<WorkspaceRoute, Int>()
        val scene = ImageComposeScene(200, 100, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalPageWarmUp provides warmUp, LocalMotionPolicy provides MotionPolicy(false, 1f)) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    PageWarmUpDraw(warmUp)
                    if (covered) Box(Modifier.fillMaxSize().background(Color.Black))
                    RouteHost(shown.value) { entry ->
                        // The left half only, so what is under the page on screen can be seen on the right.
                        Box(Modifier.fillMaxSize().drawBehind {
                            draws.merge(entry.route, 1, Int::plus)
                            val half = if (entry.route == WorkspaceRoute.Home) 0.5f else 1f
                            drawRect(tones.getValue(entry.route), size = size.copy(width = size.width * half))
                        })
                    }
                    if (go.value) LaunchedEffect(Unit) { warmUp.draw(page) }
                }
            }
        }
        try {
            var at = 0L
            fun frame(): Color {
                Snapshot.sendApplyNotifications()
                return scene.render(at).use { it.toComposeImageBitmap().toPixelMap()[150, 50] }.also { at += 16_000_000L }
            }
            repeat(3) { frame() }
            shown.value = root(WorkspaceRoute.Podcasts, 2); repeat(40) { frame() }
            shown.value = root(WorkspaceRoute.Home, 3); repeat(40) { frame() }
            draws.clear()
            go.value = true
            val seen = List(12) { frame() }
            assertNull(warmUp.route); assertNull(warmUp.strength)
            return seen to draws.toMap()
        } finally { scene.close() }
    }

    @Test fun aHiddenPageIsDrawnBeneathTheBackdropAndNeverSeen() {
        val (behind, draws) = seenWhileWarming(WorkspaceRoute.Podcasts, covered = false)
        assertTrue(draws.getValue(WorkspaceRoute.Podcasts) >= 1, "the page itself is drawn: $draws")
        assertTrue(behind.any { it.green in 0.4f..0.6f }, "half faded, as a layer: $behind")
        assertTrue(behind.any { it.green > 0.95f }, "and as it is at rest: $behind")
        val (seen, _) = seenWhileWarming(WorkspaceRoute.Podcasts, covered = true)
        assertEquals(setOf(Color.Black), seen.toSet(), "nothing of it shows over the backdrop")
    }

    @Test fun thePageOnScreenStaysAsItIsWhileItTakesItsTurn() {
        val (seen, _) = seenWhileWarming(WorkspaceRoute.Home, covered = true)
        assertEquals(setOf(Color.Black), seen.toSet())
    }

    /** The owner clicked 3 s after start (23 December 2026), before the drawing had begun: it waited for every page. */
    @Test fun eachPageIsDrawnBeforeTheNextOneIsBuilt() {
        PlayerGhostDraw.markFinished()
        val warmUp = PageWarmUp()
        val events = mutableListOf<String>()
        val scene = ImageComposeScene(200, 100, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalPageWarmUp provides warmUp, LocalMotionPolicy provides MotionPolicy(false, 1f)) {
                PageWarmUpDraw(warmUp)
                RouteHost(root(WorkspaceRoute.Home, 1)) { entry ->
                    androidx.compose.runtime.remember { events += "built ${entry.route}" }
                    Box(Modifier.fillMaxSize().drawBehind { events += "drawn ${entry.route}" })
                }
            }
        }
        try {
            val end = System.nanoTime() + 20_000_000_000L
            while (System.nanoTime() < end && "drawn ${WorkspaceRoute.Radio}" !in events) {
                Snapshot.sendApplyNotifications()
                scene.render(System.nanoTime()).close()
                Thread.sleep(8)
            }
        } finally { scene.close() }
        val order = events.distinct().filter { it != "drawn Home" }
        assertEquals(listOf("built Home", "built Podcasts", "drawn Podcasts", "built Radio", "drawn Radio"), order)
    }

    /** Owner, 23 December 2026: "i agree with preparing behind logo". */
    @Test fun theMainPagesAreBuiltAndDrawnBeforeTheLogoFades() {
        val warmUp = PageWarmUp()
        val events = mutableListOf<String>()
        var faded = false
        val chosen = mutableSetOf<RailSection?>()
        updateStartupCovering(true)
        val scene = ImageComposeScene(200, 100, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalPageWarmUp provides warmUp, LocalMotionPolicy provides MotionPolicy(false, 1f)) {
                PageWarmUpDraw(warmUp)
                RouteHost(root(WorkspaceRoute.Home, 1)) { entry ->
                    androidx.compose.runtime.remember { events += "built ${entry.route}" }
                    Box(Modifier.fillMaxSize().drawBehind { events += "drawn ${entry.route}" })
                }
                DesktopStartupOverlay(true, desktopStartupLook("A", "rose"), onFinished = {}, waitForShell = true,
                    prepareBeneath = { warmUp.prepareBeneathLogo() }, onDissolveStart = { faded = true })
            }
        }
        try {
            val end = System.nanoTime() + 20_000_000_000L
            while (System.nanoTime() < end && !faded) {
                Snapshot.sendApplyNotifications()
                scene.render(System.nanoTime()).close()
                chosen += warmUp.rehearsedSection
                Thread.sleep(8)
            }
        } finally { scene.close(); updateStartupCovering(false) }
        assertTrue(faded, "the logo fades: $events")
        assertEquals(listOf("Library", "Podcasts", "Radio", "Search").flatMap { listOf("built $it", "drawn $it") },
            events.distinct().filter { "Home" !in it })
        assertFalse(warmUp.beneathLogo)
        assertTrue("drawn Home" in events)
        assertTrue(RailSection.Podcasts in chosen, "the rail's lens moves beneath the logo too")
        assertNull(warmUp.rehearsedSection, "and shows the real section again when the logo fades")
    }

    /** Search may miss its turn beneath the logo; it must then not be built during the short rests between two clicks. */
    @Test fun searchAndSettingsWaitForALongerRest() {
        for (route in PREPARED_ROUTES) assertEquals(if (route == WorkspaceRoute.Search || route == WorkspaceRoute.Settings) 4_000L else 1_200L, prebuildIdleMs(route), "$route")
    }

    @Test fun aPageThatNeverGetsReadyDoesNotHoldTheLogo() = kotlinx.coroutines.runBlocking {
        val began = System.nanoTime()
        val warmUp = PageWarmUp()
        warmUp.prepareBeneathLogo()
        val seconds = (System.nanoTime() - began) / 1e9
        assertTrue(seconds in 2.5..6.0, "waited $seconds s")
        assertFalse(warmUp.beneathLogo)
    }

    /** The sixth run (24 December 2026): the logo had stopped waiting, and Podcasts was built and drawn during its fade. */
    @Test fun noPageIsBuiltOrDrawnOnceTheLogoStopsWaiting() {
        for (stopAt in listOf("drawn Home", "built Library")) {
            val warmUp = PageWarmUp()
            val events = mutableListOf<String>()
            val waiting = mutableStateOf(true)
            updateStartupCovering(true)
            val scene = ImageComposeScene(200, 100, Density(1f), Dispatchers.Unconfined) {
                CompositionLocalProvider(LocalPageWarmUp provides warmUp, LocalMotionPolicy provides MotionPolicy(false, 1f)) {
                    PageWarmUpDraw(warmUp)
                    RouteHost(root(WorkspaceRoute.Home, 1)) { entry ->
                        androidx.compose.runtime.remember { events += "built ${entry.route}" }
                        Box(Modifier.fillMaxSize().drawBehind { events += "drawn ${entry.route}" })
                    }
                    if (waiting.value) LaunchedEffect(Unit) { warmUp.prepareBeneathLogo() }
                }
            }
            try {
                fun frames(n: Int, until: () -> Boolean = { false }) {
                    for (i in 0 until n) {
                        Snapshot.sendApplyNotifications()
                        scene.render(System.nanoTime()).close()
                        if (until()) return
                        Thread.sleep(4)
                    }
                }
                frames(500) { stopAt in events && warmUp.beneathLogo }
                assertTrue(stopAt in events, "$stopAt: $events")
                waiting.value = false
                frames(3)
                assertFalse(warmUp.beneathLogo)
                val before = events.distinct()
                frames(60)
                assertEquals(before.filter { "Home" !in it }, events.distinct().filter { "Home" !in it }, "nothing new after $stopAt")
                assertFalse("drawn Podcasts" in events)
                assertNull(warmUp.route)
            } finally { scene.close(); updateStartupCovering(false) }
        }
    }

    /** The owner's fifth run (23 December 2026): Search and Settings were built between a press on the rail and its page. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun nothingIsBuiltAheadWhileTheMouseIsInUse() {
        PlayerGhostDraw.markFinished()
        val warmUp = PageWarmUp()
        val built = mutableSetOf<WorkspaceRoute>()
        val scene = ImageComposeScene(200, 100, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalPageWarmUp provides warmUp, LocalMotionPolicy provides MotionPolicy(false, 1f)) {
                PageWarmUpDraw(warmUp)
                Box(Modifier.fillMaxSize().notesInput(warmUp)) {
                    RouteHost(root(WorkspaceRoute.Home, 1)) { entry -> androidx.compose.runtime.remember { built += entry.route } }
                }
            }
        }
        fun run(seconds: Double, moving: Boolean) {
            val end = System.nanoTime() + (seconds * 1e9).toLong()
            var x = 0f
            while (System.nanoTime() < end && (moving || built.size == 1)) {
                x = (x + 1f) % 100f
                if (moving) scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, androidx.compose.ui.geometry.Offset(x, 5f))
                Snapshot.sendApplyNotifications()
                scene.render(System.nanoTime()).close()
                Thread.sleep(8)
            }
        }
        try {
            run(3.5, moving = true)
            assertEquals(setOf(WorkspaceRoute.Home), built)
            run(15.0, moving = false)
            assertTrue(built.size > 1, "it goes on once the mouse rests")
        } finally { scene.close() }
    }

    @Test fun drawingStopsOnceRiffIsInUse() {
        val warmUp = PageWarmUp()
        var idle = true
        val scene = ImageComposeScene(200, 100, Density(1f), Dispatchers.Unconfined) {
            PageWarmUpDraw(warmUp)
            LaunchedEffect(Unit) { warmUp.draw(WorkspaceRoute.Radio) { idle } }
        }
        try {
            val strengths = List(12) { n ->
                Snapshot.sendApplyNotifications()
                scene.render(n * 16_000_000L).close()
                warmUp.strength.also { if (it != null) idle = false }
            }
            assertTrue(0.5f in strengths, "it had begun: $strengths")
            assertFalse(1f in strengths, "and went no further: $strengths")
            assertNull(warmUp.route)
        } finally { scene.close() }
    }

    @Test fun aPageWaitsForItsFeed() {
        val state = HostSnapshot()
        assertFalse(keptPageHasContent(WorkspaceRoute.Radio, state.copy(radioFeed = PageState.Loading)))
        assertFalse(keptPageHasContent(WorkspaceRoute.Podcasts, state.copy(podcastFeed = PageState.Empty)))
        assertTrue(keptPageHasContent(WorkspaceRoute.Podcasts, state.copy(podcastFeed = PageState.Ready(emptyList()))))
        assertTrue(keptPageHasContent(WorkspaceRoute.Library, state))
    }
}
