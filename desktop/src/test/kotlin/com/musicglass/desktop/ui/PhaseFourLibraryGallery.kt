package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.DownloadJob
import com.musicglass.data.DownloadState
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Recovery R4.14 (vision 2.5): Library's images. The All table with its Type pills and three shortcut cards, a hovered
 * song row, the New playlist chip, round artists, the scrolled glass header, and M44's sort. Offscreen.
 */
internal object PhaseFourLibraryGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val songs = FixtureTracks.all
    private val playlists = listOf(PlaylistItem("lib-mix", "Evening rotation", "Local playlist", RiffColors.pink, songs),
        PlaylistItem("lib-focus", "Focus flow", "Local playlist", RiffColors.pink, songs.take(4)))
    private val catalog = DesktopCatalog(songs, emptyList(), playlists)
    private val pageSource = object : LibraryPageSource {
        override val revisions = kotlinx.coroutines.flow.MutableStateFlow(0L)
        override fun identities(sort: com.musicglass.data.TrackSort, descending: Boolean) = songs.map { it.id }
        override fun page(sort: com.musicglass.data.TrackSort, descending: Boolean, offset: Int, limit: Int) =
            songs.drop(offset).take(limit).map { LibraryTableRecord(it, 0L) }
        override fun tracks(ids: List<String>) = songs.filter { it.id in ids }
    }
    private val downloads = songs.take(4).mapIndexed { index, song ->
        DesktopDownloadItem(DownloadJob("local", song.id, DownloadState.Complete), song.copy(id = "lib-dl-$index"))
    }

    private fun waitFrames(frames: Int = 30): (ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    /** Moves the pointer over a row (or scrolls), once, after the table has settled. */
    private fun once(frames: Int = 12, action: (ImageComposeScene) -> Unit): (ImageComposeScene) -> Boolean {
        var count = 0
        var done = false
        return { scene -> if (count++ >= frames && !done) { action(scene); done = true }; count >= frames + 1 }
    }

    private fun findText(scene: ImageComposeScene, label: String): SemanticsNode? {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label }
        }
    }

    @androidx.compose.runtime.Composable
    private fun LibraryDemo(tab: String) {
        CompositionLocalProvider(LocalArtworkRepository provides null,
            LocalDesktopHost provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                val glow = remember {
                    glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Full)
                }
                RiffShellSurface({ songs.first().copy(deckMesh = IntArray(36) { 0xFF151823.toInt() }) },
                    GlassQuality.Full, remember { mutableStateOf(glow) }) {
                    Box(Modifier.fillMaxSize()) {
                        LibraryStage(LibraryScreenState(catalog, downloads, null, pageSource, null,
                            AccountLibraryView(), false), {}, {}, modifier = Modifier.fillMaxSize(), initialTab = tab)
                    }
                }
            }
        }
    }

    fun render(): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1440, 950)
        for (name in listOf("Dark", "White")) {
            files += OffscreenGallery.renderScreen("14-library/Library-All-$name", size, 1f,
                settled = waitFrames()) { LibraryDemo("All") }
        }
        files += OffscreenGallery.renderScreen("14-library/Library-Songs", size, 1f,
            settled = once(16) { scene ->
                scene.semanticsOwners.let { }
                findText(scene, "Cinnamon Girl")?.let { scene.sendPointerEvent(PointerEventType.Move, it.boundsInRoot.center) }
            }) { LibraryDemo("Songs") }
        files += OffscreenGallery.renderScreen("14-library/Library-Playlists", size, 1f,
            settled = waitFrames()) { LibraryDemo("Playlists") }
        files += OffscreenGallery.renderScreen("14-library/Library-Artists", size, 1f,
            settled = waitFrames()) { LibraryDemo("Artists") }
        files += OffscreenGallery.renderScreen("14-library/Library-Scrolled", size, 1f,
            settled = once(16) { scene ->
                scene.sendPointerEvent(PointerEventType.Move, Offset(700f, 500f))
                scene.sendPointerEvent(PointerEventType.Scroll, Offset(700f, 500f), scrollDelta = Offset(0f, 420f))
            }) { LibraryDemo("All") }
        files += PhaseFourGallery.renderMotionStrip("M44-sort", IntSize(1000, 600), durationMs = 700,
            folder = "14-library") { trigger -> M44Demo(trigger) }
        return files
    }

    /** M44: the rows cross-fade and the header arrow turns when the order reverses. */
    @androidx.compose.runtime.Composable
    private fun M44Demo(trigger: Boolean) {
        val motion = LocalMotionPolicy.current
        val rotation by androidx.compose.animation.core.animateFloatAsState(if (trigger) 180f else 0f,
            GlassMotion.timed(GlassMotion.selectionMs, motion), label = "m44 arrow")
        val rows = if (trigger) songs.take(4).reversed() else songs.take(4)
        CompositionLocalProvider(LocalDesktopHost provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(RiffDesktop.iconTarget).padding(horizontal = RiffSpace.item),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        Box(Modifier.weight(2f)) { RiffText("Title", style = RiffText.subtitle, color = RiffColors.white) }
                        Box(Modifier.weight(1.4f)) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(RiffDesktop.microInset)) {
                                RiffText("Artist", style = RiffText.subtitle, color = RiffColors.white)
                                Box(Modifier.graphicsLayer { rotationZ = rotation }) {
                                    RiffIcon(RiffIcons.ArrowUp, tint = RiffColors.white)
                                }
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedContent(targetState = rows, label = "m44 rows",
                        transitionSpec = {
                            androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
                                androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                        }) { order ->
                        Column(Modifier.fillMaxSize()) {
                            order.forEach { song ->
                                Row(Modifier.fillMaxWidth().height(RiffLibrary.row)
                                    .padding(horizontal = RiffSpace.item), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                                    Box(Modifier.size(RiffLibrary.artwork).clip(androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.artwork))) {
                                        Box(Modifier.matchParentSize().trackArtwork(song, requestPixels = 96))
                                    }
                                    RiffText(song.title, modifier = Modifier.weight(2f))
                                    RiffText(song.artist, modifier = Modifier.weight(1.4f), color = RiffColors.muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
