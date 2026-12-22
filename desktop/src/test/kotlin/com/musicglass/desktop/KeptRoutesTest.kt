package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Owner, 10 December 2026: switching sections froze the window while the page was built again. The sidebar's main
 * sections are built once and kept; going back to one shows it without building it again.
 */
class KeptRoutesTest {
    private fun rootEntry(route: WorkspaceRoute, n: Int) = NavEntry(route, RouteArgs(origin = null), "nav-$n")

    @Test fun aMainSectionIsBuiltOnceAndKeptWhileAnotherIsShown() {
        val builds = mutableMapOf<WorkspaceRoute, Int>()
        val shown = mutableStateOf(rootEntry(WorkspaceRoute.Home, 1))
        val scene = ImageComposeScene(800, 600, Density(1f)) {
            RouteHost(shown.value) { entry -> remember { builds.merge(entry.route, 1, Int::plus) } }
        }
        try {
            var frame = 0L
            fun frames(n: Int) = repeat(n) { scene.render(frame); frame += 16_666_667L }
            frames(3)
            shown.value = rootEntry(WorkspaceRoute.Podcasts, 2); frames(3)
            shown.value = rootEntry(WorkspaceRoute.Home, 3); frames(3)
            shown.value = rootEntry(WorkspaceRoute.Podcasts, 4); frames(3)
            assertEquals(1, builds[WorkspaceRoute.Home]); assertEquals(1, builds[WorkspaceRoute.Podcasts])
        } finally { scene.close() }
    }

    @Test fun anyOtherPageIsBuiltForEachVisit() {
        val builds = mutableMapOf<String, Int>()
        val shown = mutableStateOf(NavEntry(WorkspaceRoute.History, RouteArgs(), "nav-1"))
        val scene = ImageComposeScene(800, 600, Density(1f)) {
            RouteHost(shown.value) { entry -> remember { builds.merge(entry.route.name, 1, Int::plus) } }
        }
        try {
            var frame = 0L
            fun frames(n: Int) = repeat(n) { scene.render(frame); frame += 1_000_000_000L }
            frames(2)
            shown.value = NavEntry(WorkspaceRoute.Account, RouteArgs(), "nav-2"); frames(2)
            shown.value = NavEntry(WorkspaceRoute.History, RouteArgs(), "nav-3"); frames(2)
            assertEquals(2, builds["History"])
        } finally { scene.close() }
    }

    @Test fun onlyTheSectionOnScreenSetsThePageGround() {
        val ground = ShellPageGroundHost()
        val tones = mapOf(WorkspaceRoute.Home to Color.Red, WorkspaceRoute.Podcasts to Color.Blue)
        val shown = mutableStateOf(rootEntry(WorkspaceRoute.Home, 1))
        val scene = ImageComposeScene(800, 600, Density(1f)) {
            CompositionLocalProvider(LocalShellPageGround provides ground) {
                RouteHost(shown.value) { entry -> ProvidePageGround(PageGroundSpec.FixedTone(tones.getValue(entry.route))) }
            }
        }
        try {
            var frame = 0L
            fun frames(n: Int) = repeat(n) { scene.render(frame); frame += 16_666_667L }
            frames(3)
            shown.value = rootEntry(WorkspaceRoute.Podcasts, 2); frames(3)
            assertEquals(PageGroundSpec.FixedTone(Color.Blue), ground.spec)
            shown.value = rootEntry(WorkspaceRoute.Home, 3); frames(3)
            assertEquals(PageGroundSpec.FixedTone(Color.Red), ground.spec, "the hidden Podcasts page must not keep its ground")
        } finally { scene.close() }
    }

    /** Lag audit (11 December 2026): a hidden kept page takes new state only when its own content changes. */
    @org.junit.Test fun aHiddenKeptPageFollowsOnlyItsOwnContent() {
        val base = HostSnapshot()
        val playing = base.copy(isPlaying = !base.isPlaying)
        val podcasts = base.copy(podcastFeed = com.musicglass.data.PageState.Loading)
        kotlin.test.assertTrue(keptPageUnchanged(WorkspaceRoute.Home, base, playing))
        kotlin.test.assertTrue(keptPageUnchanged(WorkspaceRoute.Home, base, podcasts))
        kotlin.test.assertFalse(keptPageUnchanged(WorkspaceRoute.Podcasts, base, podcasts))
    }
}
