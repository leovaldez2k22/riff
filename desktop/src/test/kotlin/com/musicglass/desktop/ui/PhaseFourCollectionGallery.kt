package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Recovery R4.15 (vision 2.6): the colour pages. The playlist in three cover colours, an album with track numbers, an
 * own playlist's menu, a filtered list, the stacked layout, and M35's arrival. Offscreen.
 */
internal object PhaseFourCollectionGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val base = FixtureTracks.all.take(8)
    private val love = base.first().copy(id = "collection-love", title = "Love Again", artist = "Dua Lipa",
        album = "Future Nostalgia")
    private val tracks = listOf(love) + base.drop(1)

    private fun playlist(kind: String = "Bright") = CollectionPageModel("playlist", "Evening rotation", "", tracks,
        "A local playlist for the evening, kept on this PC.", tracks.first().dominantColor, tracks.size.toLong(),
        ownPlaylist = true, playlistId = "collection-gallery")

    private fun cover(kind: String) = tracks.first().copy(dominantColor = when (kind) {
        "Bright" -> androidx.compose.ui.graphics.Color(0xFFD5A548)
        "White" -> androidx.compose.ui.graphics.Color(0xFFF2F2F2)
        else -> androidx.compose.ui.graphics.Color(0xFF151823)
    })

    private fun waitFrames(frames: Int = 24): (ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    private fun once(frames: Int = 14, action: (ImageComposeScene) -> Unit): (ImageComposeScene) -> Boolean {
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

    @Composable
    private fun PageDemo(model: CollectionPageModel, search: String = "") {
        CompositionLocalProvider(LocalDesktopHost provides null,
            LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    CollectionPage(model, {}, {}, { _, _ -> }, modifier = Modifier.fillMaxSize(), initialSearch = search)
                }
            }
        }
    }

    fun render(): List<File> {
        val files = mutableListOf<File>()
        for (name in listOf("Bright", "Dark", "White")) {
            val model = playlist(name).copy(tracks = listOf(cover(name)) + tracks.drop(1))
            files += OffscreenGallery.renderScreen("15-collections/Playlist-$name", IntSize(1440, 900), 1f,
                settled = waitFrames()) { PageDemo(model) }
        }
        files += OffscreenGallery.renderScreen("15-collections/Album-Dark", IntSize(1440, 900), 1f,
            settled = waitFrames()) {
            PageDemo(CollectionPageModel("album", "Norman Fucking Rockwell!", "Lana Del Rey", tracks, "",
                tracks.first().dominantColor, tracks.size.toLong(), ownPlaylist = false))
        }
        files += OffscreenGallery.renderScreen("15-collections/Playlist-Own", IntSize(1440, 900), 1f,
            settled = once(16) { scene ->
                scene.semanticsOwners.let { }
                fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.firstOrNull {
                    it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { c -> c.toString() == "More" }
                }?.let { node ->
                    scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                        buttons = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = true))
                    scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center,
                        buttons = androidx.compose.ui.input.pointer.PointerButtons())
                }
            }) { PageDemo(playlist("Dark")) }
        files += OffscreenGallery.renderScreen("15-collections/Playlist-Search", IntSize(1440, 900), 1f,
            settled = waitFrames()) { PageDemo(playlist("Dark"), search = "love") }
        files += OffscreenGallery.renderScreen("15-collections/Playlist-Stacked", IntSize(960, 900), 1f,
            settled = waitFrames()) { PageDemo(playlist("Bright")) }
        files += PhaseFourGallery.renderMotionStrip("M35-collection", IntSize(1000, 700),
            frames = listOf(0f, .12f, .3f, 1f), durationMs = GlassMotion.screenMs + 420,
            folder = "15-collections") { trigger -> if (trigger) PageDemo(playlist("Dark")) }
        return files
    }
}
