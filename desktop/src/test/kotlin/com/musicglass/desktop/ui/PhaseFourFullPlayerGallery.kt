package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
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
 * Recovery R4.8: the full player's images. The overlay over Home in three covers and Solid, its visualizer, its … menu,
 * the phone-like stacked layout, and the open and close morphs as strips.
 */
internal object PhaseFourFullPlayerGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val song = FixtureTracks.all.first().copy(title = "Cinnamon Girl", artist = "Lana Del Rey",
        album = "Norman Fucking Rockwell")

    private fun snapshot(host: DesktopHost, cover: Int, quality: GlassQuality = GlassQuality.Full,
        visualizer: Boolean = false) = host.state.value.copy(
        homeFeed = com.musicglass.data.PageState.Ready(PhaseFourShellGallery.sections),
        currentTrack = song.copy(deckMesh = coverMesh(cover)),
        currentRoute = WorkspaceRoute.Home,
        navigationEntry = host.state.value.navigationEntry.copy(route = WorkspaceRoute.Home, args = RouteArgs()),
        inspectorTab = InspectorTab.None,
        reducedMotion = true,
        glassQuality = quality,
        visualizerShown = visualizer,
        playerOpen = true,
    )

    /** A settled callback that lets the open morph's own frames run, then reports ready. */
    private fun waitFrames(frames: Int = 20): (ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> (count++ >= frames) }
    }

    fun render(host: DesktopHost): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1440, 900)
        val glow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Full)
        for ((name, cover) in listOf("Bright" to 0xffd5a548.toInt(), "Dark" to 0xff151823.toInt(), "White" to 0xffffffff.toInt())) {
            files += OffscreenGallery.renderScreen("08-full-player/Player-$name", size, 1f, settled = waitFrames()) {
                OffscreenGallery.Shell(host, snapshot(host, cover), size, glow = glow)
            }
        }
        files += OffscreenGallery.renderScreen("08-full-player/Player-Solid", size, 1f, settled = waitFrames()) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt(), GlassQuality.Solid), size,
                glow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Solid))
        }
        files += OffscreenGallery.renderScreen("08-full-player/Player-Visualizer", size, 1f, settled = waitFrames()) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt(), visualizer = true), size, glow = glow)
        }
        // Owner fix 4: the player over a photo-like gradient, so the Pill glass has something to bend.
        files += OffscreenGallery.renderScreen("08-full-player/Player-Glass-Check", size, 1f, settled = waitFrames(20)) {
            RiffTheme(false) {
                Box(Modifier.fillMaxSize()) {
                    RiffFullPlayer(
                        state = FullPlayerState(song, true, false, .6f, false, RepeatMode.Off, false, true, false,
                            false, null, "This PC", null, artwork = gradientArtwork()),
                        position = remember { mutableStateOf(42_000L) }, progress = 1f, onClose = {}, dispatch = {},
                        onSeek = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onToggleShuffle = {},
                        onToggleRepeat = {}, onVolume = {}, onLike = {}, onLyrics = {}, onQueue = {}, onMiniPlayer = {})
                }
            }
        }
        // The … menu, opened with a pointer on the overlay's … circle.
        var opened = false
        var menuFrames = 0
        files += OffscreenGallery.renderScreen("08-full-player/Player-Menu", size, 1f, settled = { scene ->
            if (!opened) {
                val more = find(scene) { it == "More song options" }
                if (more != null) {
                    scene.sendPointerEvent(PointerEventType.Press, more.boundsInRoot.center,
                        buttons = PointerButtons(isPrimaryPressed = true))
                    scene.sendPointerEvent(PointerEventType.Release, more.boundsInRoot.center, buttons = PointerButtons())
                    opened = true
                }
                false
            } else (menuFrames++ >= 10)
        }) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt()), size, glow = glow)
        }
        files += OffscreenGallery.renderScreen("08-full-player/Player-Stacked", IntSize(960, 900), 1f,
            settled = waitFrames()) {
            OffscreenGallery.Shell(host, snapshot(host, 0xff151823.toInt()), IntSize(960, 900), glow = glow)
        }
        files += PhaseFourGallery.renderMotionStrip("M23-open", IntSize(1000, 760), durationMs = 700,
            folder = "08-full-player") { trigger -> MorphDemo(open = trigger) }
        files += PhaseFourGallery.renderMotionStrip("M24-close", IntSize(1000, 760), durationMs = 600,
            folder = "08-full-player") { trigger -> MorphDemo(open = !trigger) }
        renderTimes.putAll(PhaseFourGallery.renderTimes)
        return files
    }

    private fun find(scene: ImageComposeScene, match: (String) -> Boolean): SemanticsNode? {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }.firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { match(it.toString()) }
        }
    }

    /** The overlay's own morph, from a bar-sized artwork to the square, without the shell's bar. */
    @Composable
    private fun MorphDemo(open: Boolean) {
        val motion = LocalMotionPolicy.current
        val progress = remember { Animatable(if (open) 0f else 1f) }
        LaunchedEffect(open) {
            progress.animateTo(if (open) 1f else 0f,
                if (open) GlassMotion.player(open = true, motion) else GlassMotion.player(open = false, motion))
        }
        Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
            val anchor = remember { mutableStateOf<Rect?>(Rect(360f, 620f, 460f, 720f)) }
            androidx.compose.runtime.CompositionLocalProvider(LocalPlayerBarArtwork provides anchor) {
                RiffFullPlayer(
                    state = FullPlayerState(song, true, false, .6f, false, RepeatMode.Off, false, true, false,
                        false, null, "This PC", null),
                    position = remember { mutableStateOf(42_000L) }, progress = progress.value, onClose = {},
                    dispatch = {}, onSeek = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onToggleShuffle = {},
                    onToggleRepeat = {}, onVolume = {}, onLike = {}, onLyrics = {}, onQueue = {}, onMiniPlayer = {})
            }
        }
    }

    /** A warm-to-violet gradient cover for the glass check, in the 36-cell mesh shape the artwork pipeline uses. */
    private fun gradientArtwork() = opaqueArtworkBitmap(IntArray(36) { index ->
        val x = index % 6 / 5f; val y = index / 6 / 5f
        val r = (.25f + .65f * (1f - y) + .1f * x).coerceIn(0f, 1f)
        val g = (.15f + .35f * x + .2f * (1f - y)).coerceIn(0f, 1f)
        val b = (.30f + .55f * y + .1f * x).coerceIn(0f, 1f)
        (0xFF shl 24) or ((r * 255).toInt() shl 16) or ((g * 255).toInt() shl 8) or (b * 255).toInt()
    }, 6, 6)

    private fun coverMesh(rgb: Int): IntArray {
        val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
        return IntArray(36) { index ->
            val f = if (((index / 6) + (index % 6)) % 2 == 0) 1f else .82f
            (0xFF shl 24) or ((r * f).toInt() shl 16) or ((g * f).toInt() shl 8) or (b * f).toInt()
        }
    }
}
