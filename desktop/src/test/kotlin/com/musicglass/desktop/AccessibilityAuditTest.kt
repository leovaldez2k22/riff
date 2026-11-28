package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

/**
 * PLAN.md Task 11.6, the automated half: on each main page, every control a screen reader can reach has a name it can
 * announce, and the palette's text colours are readable on the window's darkest backdrop. Offscreen; no window opens.
 * The NVDA journey and keyboard-only walk stay the owner's screen checks.
 */
class AccessibilityAuditTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()

    private val pages = listOf(WorkspaceRoute.Home, WorkspaceRoute.Search, WorkspaceRoute.Library, WorkspaceRoute.Downloads,
        WorkspaceRoute.Settings, WorkspaceRoute.Encore, WorkspaceRoute.Account, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio)

    @Test fun everyClickableControlHasAnAccessibleName() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val problems = mutableListOf<String>()
        for (route in pages) {
            val host = hosts.create()
            host.dispatch(DesktopCommand.SetRoute(route))
            val snapshot = host.state.value
            val constraints = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, snapshot.inspectorTab)
            val clock = MutableStateFlow(PlaybackClock(epoch = 1, entryId = snapshot.currentEntryId, positionMs = 0, anchorNanos = 0, playing = false))
            val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
                CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides host.catalog.collectAsState().value) {
                    RiffTheme(false) {
                        Column(Modifier.fillMaxSize()) {
                            DesktopWorkspace(host, snapshot, rememberPlaybackPosition(clock), constraints, remember { FocusRequester() }, 0)
                        }
                    }
                }
            }
            try {
                var frame = 0L
                repeat(30) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); yield() }
                fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                val nodes = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
                for (node in nodes) {
                    val config = node.config
                    if (config.getOrNull(SemanticsActions.OnClick) == null) continue
                    if (config.getOrNull(SemanticsProperties.InvisibleToUser) != null) continue
                    if (accessibleName(node).isBlank())
                        problems += "${route.name}: a clickable at ${node.boundsInRoot} (role ${config.getOrNull(SemanticsProperties.Role)}) has no name: ${config} / ${node.parent?.config}"
                }
            } finally { scene.close() }
        }
        assertTrue(problems.isEmpty(), "unnamed controls:\n" + problems.distinct().joinToString("\n"))
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** Android ScreenTitle marks every page title as a heading; NVDA's H key moves between them (23 November 2026). */
    @Test fun everyMainPageHasAHeadingForScreenReaders() = withOffscreenUi { ui ->
        val headings = mutableMapOf<WorkspaceRoute, List<String>>()
        for (route in pages) {
            val host = hosts.create()
            host.dispatch(DesktopCommand.SetRoute(route))
            val snapshot = host.state.value
            val constraints = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, snapshot.inspectorTab)
            val clock = MutableStateFlow(PlaybackClock(epoch = 1, entryId = snapshot.currentEntryId, positionMs = 0, anchorNanos = 0, playing = false))
            val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
                CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides host.catalog.collectAsState().value) {
                    RiffTheme(false) {
                        Column(Modifier.fillMaxSize()) {
                            DesktopWorkspace(host, snapshot, rememberPlaybackPosition(clock), constraints, remember { FocusRequester() }, 0)
                        }
                    }
                }
            }
            try {
                var frame = 0L
                repeat(30) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); yield() }
                fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                headings[route] = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
                    .filter { it.config.getOrNull(SemanticsProperties.Heading) != null }.map { accessibleName(it) }
            } finally { scene.close() }
        }
        println("RIFF_HEADINGS " + headings.entries.joinToString("; ") { "${it.key.name}=${it.value.take(4)}" })
        val missing = headings.filterValues { it.isEmpty() }.keys
        assertTrue(missing.isEmpty(), "pages with no heading: $missing")
    }

    /** Task 13.13 (D36a): switching between sidebar routes focuses the new page's heading. */
    @Test fun sidebarRouteChangesLandFocusOnTheOpenedPageHeading() = withOffscreenUi { ui ->
        val host = hosts.create()
        val constraints = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, host.state.value.inspectorTab)
        val clock = MutableStateFlow(PlaybackClock(epoch = 1, entryId = host.state.value.currentEntryId, positionMs = 0, anchorNanos = 0, playing = false))
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
                LocalDesktopCatalog provides host.catalog.collectAsState().value) {
                RiffTheme(false) {
                    Column(Modifier.fillMaxSize()) {
                        DesktopWorkspace(host, host.state.collectAsState().value, rememberPlaybackPosition(clock), constraints, remember { FocusRequester() }, 0)
                    }
                }
            }
        }
        try {
            var frame = 0L
            suspend fun settle(n: Int = 12) { repeat(n) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); yield() } }
            settle(20)
            for (route in listOf(WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Library, WorkspaceRoute.Home)) {
                host.dispatch(DesktopCommand.SetRoute(route))
                settle(12)
                fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                val focused = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
                    .lastOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }
                assertTrue(focused != null, "Expected a focused node after opening $route")
                assertTrue(
                    focused.config.getOrNull(SemanticsProperties.Heading) != null,
                    "Expected heading focus on $route, got ${accessibleName(focused)}",
                )
            }
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun textColoursAreReadableOnTheDarkestBackdrop() {
        // WCAG 2.1 AA: 4.5 : 1 for body text, 3 : 1 for large text and controls.
        assertTrue(contrast(RiffColors.white, RiffColors.ink) >= 4.5, "white text on ink")
        assertTrue(contrast(RiffColors.muted, RiffColors.ink) >= 4.5, "muted (secondary) text on ink: ${contrast(RiffColors.muted, RiffColors.ink)}")
        assertTrue(contrast(RiffColors.pink, RiffColors.ink) >= 3.0, "the pink accent as a control colour on ink")
        assertTrue(contrast(RiffColors.ink, RiffColors.white) >= 4.5, "ink text on a white button (Play)")
    }

    private fun accessibleName(node: SemanticsNode): String {
        val config = node.config
        val own = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ") +
            config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text } +
            (config.getOrNull(SemanticsProperties.EditableText)?.text ?: "")
        if (own.isNotBlank()) return own
        // A control's name can come from a child a reader merges into it.
        return node.children.joinToString(" ") { accessibleName(it) }
    }

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance().toDouble(), b.luminance().toDouble()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }
}
