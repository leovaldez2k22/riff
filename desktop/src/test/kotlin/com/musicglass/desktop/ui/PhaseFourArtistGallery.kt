package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.PageState
import java.io.File

/**
 * Recovery R4.16 (vision 2.7): the artist page. Two photo colours, the page scrolled to its shelves, and M45's arrival.
 */
internal object PhaseFourArtistGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val base = FixtureTracks.all.take(10)
    private fun tracks(colour: Int) = listOf(base.first().copy(dominantColor = androidx.compose.ui.graphics.Color(colour))) +
        base.drop(1)
    private val albums = listOf(
        AlbumItem("artist-album-1", "Norman Fucking Rockwell!", "Lana Del Rey", 2019, RiffColors.raised, base.take(4)),
        AlbumItem("artist-album-2", "Blue Banisters", "Lana Del Rey", 2021, RiffColors.raised, base.take(3)))

    private fun waitFrames(frames: Int = 26): (ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    private fun once(frames: Int = 16, action: (ImageComposeScene) -> Unit): (ImageComposeScene) -> Boolean {
        var count = 0
        var done = false
        return { scene -> if (count++ >= frames && !done) { action(scene); done = true }; count >= frames + 1 }
    }

    @Composable
    private fun ArtistDemo(colour: Int) {
        CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) {
                    val songs = tracks(colour)
                    ArtistPage(CollectionScreenState("artist-gallery", "artist", "Lana Del Rey", "2.1M subscribers",
                        songs, PageState.Ready(songs), 0, songs.size.toLong()), albums, {}, Modifier.fillMaxSize())
                }
            }
        }
    }

    fun render(): List<File> {
        val files = mutableListOf<File>()
        files += OffscreenGallery.renderScreen("16-artist/Artist-Dark", IntSize(1440, 900), 1f,
            settled = waitFrames()) { ArtistDemo(0xFF151823.toInt()) }
        files += OffscreenGallery.renderScreen("16-artist/Artist-White", IntSize(1440, 900), 1f,
            settled = waitFrames()) { ArtistDemo(0xFFF2F2F2.toInt()) }
        files += OffscreenGallery.renderScreen("16-artist/Artist-Scrolled", IntSize(1440, 900), 1f,
            settled = once(16) { scene ->
                scene.sendPointerEvent(PointerEventType.Move, Offset(900f, 500f))
                scene.sendPointerEvent(PointerEventType.Scroll, Offset(900f, 500f), scrollDelta = Offset(0f, 640f))
            }) { ArtistDemo(0xFF151823.toInt()) }
        files += PhaseFourGallery.renderMotionStrip("M45-photo", IntSize(960, 700),
            frames = listOf(0f, .15f, .4f, 1f), durationMs = GlassMotion.artworkMs + 300,
            folder = "16-artist") { trigger -> if (trigger) ArtistDemo(0xFFC75D78.toInt()) }
        return files
    }
}
