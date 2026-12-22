package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.PageState
import java.io.File
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.*

/** Desktop list D1 to D4 (23 December 2026). */
class FrameStateTest {
    @Test fun pageContentDoesNotRerunTheShell() {
        val live = mutableStateOf(HostSnapshot())
        val frame = frameState(live)
        val first = frame.value
        live.value = live.value.copy(homeFeed = PageState.Loading, searchQuery = "a", libraryCount = 9, scanStatus = "Checking")
        assertSame(first, frame.value)
        live.value = live.value.copy(volume = .3f)
        assertEquals(.3f, frame.value.volume)
        assertEquals("a", frame.value.searchQuery, "a new one is the whole state, not a cut one")
    }

    /** The shell must not read what [withoutPages] takes out: it would show an old value. */
    @Test fun theShellReadsNoPageContent() {
        val root = File("src/main/kotlin/com/musicglass/desktop")
        val body = File(root, "host/HostSlices.kt").readText().substringAfter("fun HostSnapshot.withoutPages()").substringBefore("\n)")
        val taken = Regex("""(\w+) = """).findAll(body).map { it.groupValues[1] }.toSet()
        assertTrue(taken.size > 40)
        val workspace = File(root, "DesktopWorkspace.kt").readText()
        val sources = mapOf(
            "Main.kt" to File(root, "Main.kt").readText(),
            "dock" to workspace.substringAfter("private fun BoxScope.WorkspaceDockLayer").substringBefore("internal fun searchScreenState"),
            "FullPlayer.kt" to File(root, "ui/screens/FullPlayer.kt").readText(),
            "FullPlayerRedesign.kt" to File(root, "ui/screens/FullPlayerRedesign.kt").readText(),
            "EpisodePlayerRedesign.kt" to File(root, "ui/player/EpisodePlayerRedesign.kt").readText(),
            "UndoNotices.kt" to File(root, "ui/UndoNotices.kt").readText(),
            "RiffTrayWindow.kt" to File(root, "ui/shell/RiffTrayWindow.kt").readText(),
            "RemotePhonePlayer.kt" to root.walkTopDown().first { it.name == "RemotePhonePlayer.kt" }.readText(),
        )
        val wrong = sources.flatMap { (name, text) ->
            Regex("""\b(?:hostSnapshot|snapshot|shellState)\.(\w+)""").findAll(text).filter { it.groupValues[1] in taken }
                .filter { "host.snapshot." !in text.substring((it.range.first - 5).coerceAtLeast(0), it.range.last) }.map { "$name: ${it.value}" }
        }
        assertEquals(emptyList(), wrong)
    }

    private fun page(route: WorkspaceRoute, move: NavMove = NavMove.Root) = NavEntry(route, RouteArgs(), route.name, move)

    @Test fun visitedPagesStayBuiltAndHiddenOnesIgnoreAResize() {
        val entry = mutableStateOf(page(WorkspaceRoute.Home))
        val built = HashMap<WorkspaceRoute, Int>()
        val sizes = HashMap<WorkspaceRoute, MutableList<IntSize>>()
        var clock = 0L
        val scene = ImageComposeScene(300, 200, Density(1f), Dispatchers.Unconfined) {
            RouteHost(entry.value) { shown ->
                androidx.compose.runtime.remember { built[shown.route] = (built[shown.route] ?: 0) + 1; shown.route }
                Box(Modifier.fillMaxSize().onSizeChanged { sizes.getOrPut(shown.route) { mutableListOf() } += it })
            }
        }
        fun settle(ms: Int = 900) = repeat(ms / 16) { Snapshot.sendApplyNotifications(); scene.render(clock).close(); clock += 16_000_000L }
        try {
            settle()
            for (route in listOf(WorkspaceRoute.Settings, WorkspaceRoute.Charts, WorkspaceRoute.Settings, WorkspaceRoute.Home)) { entry.value = page(route); settle() }
            assertEquals(1, built[WorkspaceRoute.Settings], "the second visit builds nothing")
            sizes.clear()
            scene.constraints = androidx.compose.ui.unit.Constraints.fixed(280, 180); settle(48)
            assertEquals<List<IntSize>?>(listOf(IntSize(280, 180)), sizes[WorkspaceRoute.Home])
            assertNull(sizes[WorkspaceRoute.Settings], "a hidden page is not laid out again")
            entry.value = page(WorkspaceRoute.Settings); settle()
            assertEquals(IntSize(280, 180), sizes[WorkspaceRoute.Settings]?.last(), "and has the window's size when it is shown")
        } finally { scene.close() }
    }
}
