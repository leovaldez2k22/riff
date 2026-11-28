package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Recovery R4.5: the frame's images. Three covers of Home through the new title bar and its black gradient, the first
 * page with history dimmed, Home scrolled 300 px so shelves pass under the gradient, and the three page-transition
 * strips. `Shell` is the gallery's own copy of Main's layout.
 */
internal object PhaseFourShellGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()
    internal val sections: List<ProviderHomeSection> = listOf(
        ProviderHomeSection("Listen again", FixtureTracks.all.mapIndexed { index, song ->
            ProviderHomeCard(song.title, song.artist, null, videoId = "fixture" + index.toString().padStart(4, '0'))
        }),
        ProviderHomeSection("Albums", listOf(
            ProviderHomeCard("Gallery collection", "Riff fixtures", null, browseId = "VLgallery", kind = CatalogKind.Playlist))),
    )

    private fun coverMesh(rgb: Int): IntArray {
        val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
        return IntArray(36) { index ->
            val f = if (((index / 6) + (index % 6)) % 2 == 0) 1f else .82f
            (0xFF shl 24) or ((r * f).toInt() shl 16) or ((g * f).toInt() shl 8) or (b * f).toInt()
        }
    }

    fun render(host: DesktopHost): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1440, 900)
        // The frames are taken at Night, the reference picture's band; Step 5b pins the clock so the glow is repeatable.
        val glow = glowFor(java.time.LocalDateTime.of(2026, 11, 16, 21, 30), null, null, java.time.Duration.ZERO,
            GlassQuality.Full)
        fun snapshot(cover: Int, back: Boolean = false, forward: Boolean = false) = host.state.value.copy(
            homeFeed = com.musicglass.data.PageState.Ready(sections),
            currentTrack = host.state.value.currentTrack.copy(deckMesh = coverMesh(cover)),
            currentRoute = WorkspaceRoute.Home,
            navigationEntry = host.state.value.navigationEntry.copy(route = WorkspaceRoute.Home, args = RouteArgs()),
            inspectorTab = InspectorTab.Queue,
            canNavigateBack = back,
            canNavigateForward = forward,
            reducedMotion = false,
            glassQuality = GlassQuality.Full,
        )
        for ((name, cover) in listOf("Bright" to 0xffd5a548.toInt(), "Dark" to 0xff151823.toInt(), "White" to 0xffffffff.toInt())) {
            val state = snapshot(cover, back = name != "Bright")
            files += OffscreenGallery.renderScreen("05-shell/Frame-Home-$name", size, 1f) { OffscreenGallery.Shell(host, state, size, glow = glow) }
        }
        // The first page: Back and Forward dimmed (no history behind or ahead).
        files += OffscreenGallery.renderScreen("05-shell/Frame-Back-Disabled", size, 1f) {
            OffscreenGallery.Shell(host, snapshot(0xff151823.toInt(), back = false, forward = false), size, glow = glow)
        }
        // Home scrolled by 300 px: the shelves slide under the gradient.
        var scrolled = false
        files += OffscreenGallery.renderScreen("05-shell/Frame-Home-Scrolled", size, 1f, settled = { scene ->
            if (!scrolled) {
                val at = Offset(760f, 480f)
                scene.sendPointerEvent(PointerEventType.Move, at)
                scene.sendPointerEvent(PointerEventType.Scroll, at, scrollDelta = Offset(0f, 300f))
                scrolled = true
                false
            } else true
        }) { OffscreenGallery.Shell(host, snapshot(0xff151823.toInt()), size, glow = glow) }
        files += renderTransitions()
        renderTimes.putAll(PhaseFourGallery.renderTimes)
        return files
    }

    /** M1 (root, fade), M2 (deeper) and M3 (back) through `RouteHost`, over two plain pages labelled by their route. */
    private fun renderTransitions(): List<File> {
        fun strip(name: String, move: NavMove) =
            PhaseFourGallery.renderMotionStrip(name, IntSize(560, 360), durationMs = GlassMotion.screenMs + 120,
                folder = "05-shell") { trigger -> TransitionDemo(move, resting = !trigger) }
        return listOf(strip("M1-root", NavMove.Root), strip("M2-deeper", NavMove.Deeper), strip("M3-back", NavMove.Back))
    }

    /** The strip's trigger: at rest Library, then the album with [move] once the trigger fires. */
    /** The strip's trigger: at rest the first route, then the second with [move] once the trigger fires. */
    @Composable
    private fun TransitionDemo(move: NavMove, resting: Boolean) {
        val (from, to) = when (move) {
            NavMove.Root -> NavEntry(WorkspaceRoute.Library, RouteArgs(), "a", NavMove.Root) to
                NavEntry(WorkspaceRoute.Radio, RouteArgs(), "b", NavMove.Root)
            NavMove.Deeper -> NavEntry(WorkspaceRoute.Library, RouteArgs(), "a", NavMove.Root) to
                NavEntry(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "a"), "b", NavMove.Deeper)
            NavMove.Back -> NavEntry(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "a"), "a", NavMove.Root) to
                NavEntry(WorkspaceRoute.Library, RouteArgs(), "b", NavMove.Back)
        }
        val entry = remember { mutableStateOf(from) }
        LaunchedEffect(resting) { if (!resting) entry.value = to }
        RouteHost(entry.value) { shown ->
            when (shown.route) {
                WorkspaceRoute.Library -> Page("Library", Color(0xFF234A75))
                WorkspaceRoute.Radio -> Page("Radio", Color(0xFF3D5B4A))
                else -> Page("Album", Color(0xFF7A3E5C))
            }
        }
    }
    @Composable
    private fun Page(label: String, colour: Color) {
        Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RiffText(label, style = RiffText.largeTitle)
                repeat(3) { index ->
                    Box(Modifier.fillMaxWidth().height((86 - index * 10).dp)
                        .background(colour.copy(alpha = .9f - index * .18f), RoundedCornerShape(14.dp)))
                }
            }
        }
    }
}