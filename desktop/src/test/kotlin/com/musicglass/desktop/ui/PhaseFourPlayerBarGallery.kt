package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Recovery R4.7: the player bar's images. The whole shell at 1440x900 with three covers, a failure, a seek drag and
 * Solid; the volume pill open over Dark and White covers; and two strips, the pill unfolding (M21) and the title rolling
 * on a song change (M16). All offscreen; no window.
 */
internal object PhaseFourPlayerBarGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val song = FixtureTracks.all.first().copy(title = "Cinnamon Girl", artist = "Lana Del Rey")

    private fun snapshot(host: DesktopHost, cover: Int, quality: GlassQuality = GlassQuality.Full,
        failure: String? = null) = host.state.value.copy(
        homeFeed = com.musicglass.data.PageState.Ready(PhaseFourShellGallery.sections),
        currentTrack = song.copy(deckMesh = coverMesh(cover)),
        currentRoute = WorkspaceRoute.Home,
        navigationEntry = host.state.value.navigationEntry.copy(route = WorkspaceRoute.Home, args = RouteArgs()),
        inspectorTab = InspectorTab.None,
        reducedMotion = false,
        glassQuality = quality,
        playbackFailure = failure,
    )

    fun render(host: DesktopHost): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1440, 900)
        val glow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Full)
        for ((name, cover) in listOf("Bright" to 0xffd5a548.toInt(), "Dark" to 0xff151823.toInt(), "White" to 0xffffffff.toInt())) {
            files += OffscreenGallery.renderScreen("07-player-bar/Bar-$name", size, 1f) {
                OffscreenGallery.Shell(host, snapshot(host, cover), size, glow = glow)
            }
        }
        files += OffscreenGallery.renderScreen("07-player-bar/Bar-Failed", size, 1f) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt(), failure = "The audio device was lost."),
                size, glow = glow)
        }
        files += OffscreenGallery.renderScreen("07-player-bar/Bar-Solid", size, 1f) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt(), GlassQuality.Solid), size,
                glow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Solid))
        }
        // A drag on the seek bar: it thickens, turns pink and floats the line's lyric with its time above the cursor.
        var dragged = false
        files += OffscreenGallery.renderScreen("07-player-bar/Bar-Seek-Drag", size, 1f, settled = { scene ->
            if (!dragged) {
                val seek = find(scene) { description -> description.startsWith("Playback seek slider") }
                if (seek != null) {
                    val bounds = seek.boundsInRoot
                    val y = bounds.center.y
                    scene.sendPointerEvent(PointerEventType.Press, Offset(bounds.left + bounds.width * .35f, y),
                        buttons = PointerButtons(isPrimaryPressed = true))
                    repeat(6) { step ->
                        scene.sendPointerEvent(PointerEventType.Move,
                            Offset(bounds.left + bounds.width * (.35f + .07f * (step + 1)), y),
                            buttons = PointerButtons(isPrimaryPressed = true))
                    }
                    dragged = true
                }
                false
            } else true
        }) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt()), size, glow = glow)
        }
        // The volume pill over the bar, on the Dark cover's page and on a white page, left to unfold after the hover.
        for ((name, backdrop) in listOf("Dark" to 0xff151823.toInt(), "White" to 0xffffffff.toInt())) {
            var hovered = false
            var waited = 0
            files += OffscreenGallery.renderScreen("07-player-bar/Volume-Open-$name", IntSize(960, 640), 1f,
                settled = { scene ->
                    if (!hovered) {
                        val volume = find(scene) { it == "Volume" }
                        if (volume != null) {
                            scene.sendPointerEvent(PointerEventType.Move, volume.boundsInRoot.center)
                            hovered = true
                        }
                    } else if (waited >= 1200) {
                        return@renderScreen true
                    }
                    waited++
                    false
                }) {
                BarDemo(song, volume = .6f, backdrop = backdrop)
            }
        }
        // The floating lyric during a drag, with a line loaded (the shell image has no lyrics yet, Step 9).
        var lyricDragged = false
        files += OffscreenGallery.renderScreen("07-player-bar/Bar-Seek-Lyric", IntSize(960, 260), 1f,
            settled = { scene ->
                if (!lyricDragged) {
                    val seek = find(scene) { it.startsWith("Playback seek slider") }
                    if (seek != null) {
                        val bounds = seek.boundsInRoot
                        val y = bounds.center.y
                        scene.sendPointerEvent(PointerEventType.Press, Offset(bounds.left + bounds.width * .4f, y),
                            buttons = PointerButtons(isPrimaryPressed = true))
                        scene.sendPointerEvent(PointerEventType.Move,
                            Offset(bounds.left + bounds.width * .62f, y),
                            buttons = PointerButtons(isPrimaryPressed = true))
                        lyricDragged = true
                    }
                    false
                } else true
            }) {
            BarDemo(song, volume = .5f)
        }
        // M21: the pill unfolding from the speaker's edge.
        files += PhaseFourGallery.renderMotionStrip("M21-volume", IntSize(720, 520), durationMs = 600,
            folder = "07-player-bar") { trigger -> PillDemo(trigger) }
        // M16: the title rolling out and the new one in on a song change.
        val next = song.copy(id = "fixture-next", title = "Neon Glass Echoes", artist = "The Synth Collective")
        files += PhaseFourGallery.renderMotionStrip("M16-song", IntSize(900, 200), durationMs = 600,
            frames = listOf(0f, .2f, .45f, .75f, 1f), folder = "07-player-bar") { trigger ->
            BarDemo(if (trigger) next else song, volume = .5f, seekLyric = null)
        }
        renderTimes.putAll(PhaseFourGallery.renderTimes)
        return files
    }

    /** Finds a semantics node by its content description; the gallery's own pointer targets. */
    private fun find(scene: ImageComposeScene, match: (String) -> Boolean): SemanticsNode? {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }.firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { match(it.toString()) }
        }
    }

    /** The bar alone on the ink page, for the images whose scene is smaller than the shell. */
    @Composable
    private fun BarDemo(current: SongItem, volume: Float,
        seekLyric: ((Long) -> String?)? = { ms -> if (ms in 30_000L..200_000L) "And the sky turned over" else null },
        failure: String? = null, backdrop: Int? = null) {
        Box(Modifier.fillMaxSize().background(backdrop?.let { androidx.compose.ui.graphics.Color(it) } ?: RiffColors.ink)) {
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.weight(1f))
                PlayerBar(current, false, false, remember { mutableStateOf(42_000L) }, volume, false, RepeatMode.Off,
                    onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {}, onVolumeChange = {},
                    onToggleShuffle = {}, onToggleRepeat = {}, onOpenFocusedPlayer = {}, onLyrics = {}, onSing = {},
                    seekLyric = seekLyric, playbackFailure = failure)
            }
        }
    }

    /** The pill unfolding from the speaker's edge, over the bar, with the bar behind it. */
    @Composable
    private fun PillDemo(open: Boolean) {
        Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.weight(1f))
                PlayerBar(song, false, false, remember { mutableStateOf(42_000L) }, .6f, false, RepeatMode.Off,
                    onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {}, onVolumeChange = {},
                    onToggleShuffle = {}, onToggleRepeat = {}, onOpenFocusedPlayer = {}, onLyrics = {}, onSing = {})
                Spacer(Modifier.height(RiffPlayerBar.float))
            }
            // The anchor is the speaker's column, one gap above the bar's top edge, as the bar passes it.
            RiffVolumePill(open, .6f, {}, Rect(560f, 520f - 76f - 12f - 10f, 596f, 520f - 76f - 12f - 10f),
                onDismiss = {}, onHover = {})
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
