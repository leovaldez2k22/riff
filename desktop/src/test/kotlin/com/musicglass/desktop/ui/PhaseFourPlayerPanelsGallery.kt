package com.musicglass.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Recovery R4.9: the player's panels and the frame without an inspector. The hover row and the M25/M27 strips are not
 * rendered yet (they need pointer work and real motion); the panels and the inspector-free frame are.
 */
internal object PhaseFourPlayerPanelsGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private fun snapshot(host: DesktopHost, cover: Int) = host.state.value.copy(
        homeFeed = com.musicglass.data.PageState.Ready(PhaseFourShellGallery.sections),
        currentTrack = host.state.value.currentTrack.copy(deckMesh = coverMesh(cover)),
        currentRoute = WorkspaceRoute.Home,
        navigationEntry = host.state.value.navigationEntry.copy(route = WorkspaceRoute.Home, args = RouteArgs()),
        inspectorTab = InspectorTab.None,
        reducedMotion = true,
        playerOpen = true,
    )

    private fun waitFrames(frames: Int = 20): (ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> (count++ >= frames) }
    }

    fun render(host: DesktopHost): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1440, 900)
        val glow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Full)
        for ((name, cover) in listOf("Dark" to 0xff151823.toInt(), "White" to 0xffffffff.toInt())) {
            files += OffscreenGallery.renderScreen("09-player-panels/Panel-Queue-$name", size, 1f, settled = waitFrames()) {
                OffscreenGallery.Shell(host, snapshot(host, cover).copy(playerPanel = PlayerPanel.Queue), size, glow = glow)
            }
        }
        files += OffscreenGallery.renderScreen("09-player-panels/Panel-Lyrics", size, 1f, settled = waitFrames()) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt()).copy(playerPanel = PlayerPanel.Lyrics), size, glow = glow)
        }
        files += OffscreenGallery.renderScreen("09-player-panels/Panel-DJ", size, 1f, settled = waitFrames()) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt()).copy(playerPanel = PlayerPanel.DjOrder), size, glow = glow)
        }
        // Owner's Step 9 check: a row hovered, showing its handle, ... and remove.
        var hovered = false
        var hoverFrames = 0
        files += OffscreenGallery.renderScreen("09-player-panels/Panel-Queue-Hover", size, 1f, settled = { scene ->
            if (!hovered) {
                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move,
                    androidx.compose.ui.geometry.Offset(1150f, 262f))
                hovered = true
                false
            } else hoverFrames++ >= 12
        }) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt()).copy(playerPanel = PlayerPanel.Queue), size, glow = glow)
        }
        files += PhaseFourGallery.renderMotionStrip("M25-queue", IntSize(1000, 760), durationMs = 420,
            folder = "09-player-panels") { trigger -> QueueSwapDemo(host, trigger) }
        files += PhaseFourGallery.renderMotionStrip("M27-reorder", IntSize(640, 520), durationMs = 1200,
            frames = listOf(0f, .1f, .2f, .35f, .6f, 1f), folder = "09-player-panels") { trigger -> QueueReorderDemo(trigger) }
        // R4.9: the inspector column is gone, so Library uses the whole width to the window edge.
        files += OffscreenGallery.renderScreen("09-player-panels/Frame-NoInspector", size, 1f, settled = waitFrames()) {
            OffscreenGallery.Shell(host, host.state.value.copy(
                currentRoute = WorkspaceRoute.Library,
                navigationEntry = host.state.value.navigationEntry.copy(route = WorkspaceRoute.Library, args = RouteArgs()),
                inspectorTab = InspectorTab.Queue, reducedMotion = true), size, glow = glow)
        }
        return files
    }

    private fun coverMesh(rgb: Int): IntArray {
        val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
        return IntArray(36) { index ->
            val f = if (((index / 6) + (index % 6)) % 2 == 0) 1f else .82f
            (0xFF shl 24) or ((r * f).toInt() shl 16) or ((g * f).toInt() shl 8) or (b * f).toInt()
        }
    }

    /** M25: the right column swapping from the controls to the queue while the artwork stays put. */
    @androidx.compose.runtime.Composable
    private fun QueueSwapDemo(host: DesktopHost, trigger: Boolean) {
        var panel by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(PlayerPanel.Controls) }
        androidx.compose.runtime.LaunchedEffect(trigger) { if (trigger) panel = PlayerPanel.Queue }
        androidx.compose.runtime.CompositionLocalProvider(LocalDesktopHost provides host,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
        Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            RiffFullPlayer(
                state = FullPlayerState(FixtureTracks.all.first().copy(title = "Cinnamon Girl", artist = "Lana Del Rey"),
                    true, false, .6f, false, RepeatMode.Off, false, true, false, false, null, "This PC", null),
                position = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(42_000L) },
                progress = 1f, onClose = {}, dispatch = {}, onSeek = {}, onTogglePlay = {}, onNext = {},
                onPrevious = {}, onToggleShuffle = {}, onToggleRepeat = {}, onVolume = {}, onLike = {},
                onLyrics = {}, onQueue = {}, onMiniPlayer = {}, panel = panel, onPanel = { panel = it })
        }
        }
    }

    /** M27: a row moved down two places in the real queue view, with its animateItem specs. */
    @androidx.compose.runtime.Composable
    private fun QueueReorderDemo(trigger: Boolean) {
        var entries by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(FixtureTracks.all.take(4).map { QueueEntry(song = it) })
        }
        androidx.compose.runtime.LaunchedEffect(trigger) {
            if (trigger && entries.size > 3) {
                // A new list instance, so the queue's projection recomputes.
                val next = entries.toMutableList()
                val moved = next.removeAt(1)
                next.add(3, moved)
                entries = next
            }
        }
        Box(androidx.compose.ui.Modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .padding(RiffSpace.screenEdge)) {
            QueueView(currentTrack = entries.first().song, queueEntries = entries, queueRevision = 1,
                currentEntryId = entries.first().queueId, lastRemovedItem = null,
                position = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0L) },
                onPlayQueueEntry = { _, _ -> }, onReorder = { _, _ -> }, onReorderEntry = { _, _, _ -> },
                onMoveEntryToPosition = { _, _, _ -> }, onRemoveEntry = {}, onUndoRemove = {},
                onOpenAlbum = {}, onOpenArtist = {})
        }
    }
}
