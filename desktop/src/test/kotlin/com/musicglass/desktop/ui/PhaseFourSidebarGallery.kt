package com.musicglass.desktop

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Recovery R4.6: the sidebar's images. Three covers of Home with twelve playlists (one playing), the hovered row, the
 * 880 px narrow window, the narrowing strip, the lens gliding from Home to a playlist, and Solid. The rows are fixture
 * playlists over the fixture songs; no account data is invented.
 */
internal object PhaseFourSidebarGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val names = listOf("Morning mix", "Evening rotation", "Sunday slow", "Gym rotation", "Coastline",
        "Focus flow", "Golden hour", "Blue room", "Summer 2016", "Late signals", "Paper lanterns", "Low tide")

    private val rows: List<PlaylistItem> = names.mapIndexed { index, name ->
        val songs = listOf(FixtureTracks.all[index % 5], FixtureTracks.all[(index + 1) % 5], FixtureTracks.all[(index + 2) % 5])
        PlaylistItem("gallery-pl-$index", name, "A local playlist", songs.first().dominantColor, songs,
            trackCount = songs.size.toLong())
    }

    private fun snapshot(host: DesktopHost, cover: Int, quality: GlassQuality = GlassQuality.Full) = host.state.value.copy(
        homeFeed = com.musicglass.data.PageState.Ready(PhaseFourShellGallery.sections),
        currentTrack = host.state.value.currentTrack.copy(deckMesh = coverMesh(cover)),
        currentRoute = WorkspaceRoute.Home,
        navigationEntry = host.state.value.navigationEntry.copy(route = WorkspaceRoute.Home, args = RouteArgs()),
        inspectorTab = InspectorTab.Queue,
        reducedMotion = false,
        glassQuality = quality,
        libraryPlaylists = rows,
        queueSourcePlaylistId = rows[2].id,
    )

    /** The sidebar rows the standalone demos draw. */
    private fun sidebarRows(playingId: String? = rows[2].id): List<SidebarPlaylist> = rows.map { p ->
        SidebarPlaylist(p.id, p.name, false, "Playlist \u00b7 ${p.trackCount} songs", p.dominantColor,
            playing = p.id == playingId)
    }

    fun render(host: DesktopHost): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1440, 900)
        val glow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Full)
        for ((name, cover) in listOf("Bright" to 0xffd5a548.toInt(), "Dark" to 0xff151823.toInt(), "White" to 0xffffffff.toInt())) {
            files += OffscreenGallery.renderScreen("06-sidebar/Sidebar-Wide-$name", size, 1f) {
                OffscreenGallery.Shell(host, snapshot(host, cover), size, glow = glow)
            }
        }
        files += OffscreenGallery.renderScreen("06-sidebar/Sidebar-Solid", size, 1f) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt(), GlassQuality.Solid), size,
                glow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Solid))
        }
        // A playlist row hovered: the wash and the "..." button. The pointer lands on the fourth playlist row.
        var hovered = false
        files += OffscreenGallery.renderScreen("06-sidebar/Sidebar-Hover", size, 1f, settled = { scene ->
            if (!hovered) {
                scene.sendPointerEvent(PointerEventType.Move, Offset(150f, 430f))
                hovered = true
                false
            } else true
        }) { OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt()), size, glow = glow) }
        files += OffscreenGallery.renderScreen("06-sidebar/Sidebar-Narrow", IntSize(880, 720), 1f) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt()), IntSize(880, 720), glow = glow)
        }
        files += PhaseFourGallery.renderMotionStrip("M11-narrow", IntSize(340, 720), durationMs = 320,
            folder = "06-sidebar") { trigger -> NarrowDemo(trigger) }
        files += PhaseFourGallery.renderMotionStrip("M12-lens", IntSize(340, 720), durationMs = 360,
            folder = "06-sidebar") { trigger -> LensDemo(trigger) }
        renderTimes.putAll(PhaseFourGallery.renderTimes)
        return files
    }

    @Composable
    private fun NarrowDemo(trigger: Boolean) {
        val playlists = remember { sidebarRows() }
        val motion = LocalMotionPolicy.current
        val width by animateDpAsState(if (trigger) RiffSidebar.narrowWidth else 300.dp,
            GlassMotion.timed(GlassMotion.selectionMs, motion), label = "sidebar strip width")
        val progress = ((300f - width.value) / (300f - RiffSidebar.narrowWidth.value)).coerceIn(0f, 1f)
        Box(Modifier.size(340.dp, 720.dp).background(RiffColors.ink)) {
            NavigationSidebar(WorkspaceRoute.Home, isCompactRail = trigger, onNavigate = {}, playlists = playlists,
                narrowProgress = progress, modifier = Modifier.width(width).fillMaxHeight())
        }
    }

    @Composable
    private fun LensDemo(trigger: Boolean) {
        val playlists = remember { sidebarRows() }
        val route = remember { mutableStateOf(WorkspaceRoute.Home) }
        val args = remember { mutableStateOf(RouteArgs()) }
        LaunchedEffect(trigger) {
            if (trigger) {
                route.value = WorkspaceRoute.PlaylistDetail
                args.value = RouteArgs(playlistId = rows[4].id)
            }
        }
        Box(Modifier.size(340.dp, 720.dp).background(RiffColors.ink)) {
            CompositionLocalProvider(LocalNavArgs provides args.value) {
                NavigationSidebar(route.value, isCompactRail = false, onNavigate = { route.value = it },
                    playlists = playlists, modifier = Modifier.width(324.dp).fillMaxHeight())
            }
        }
    }

    private fun coverMesh(rgb: Int): IntArray {
        val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
        return IntArray(36) { index ->
            val f = if (((index / 6) + (index % 6)) % 2 == 0) 1f else .82f
            (0xFF shl 24) or ((r * f).toInt() shl 16) or ((g * f).toInt() shl 8) or (b * f).toInt()
        }
    }
}
