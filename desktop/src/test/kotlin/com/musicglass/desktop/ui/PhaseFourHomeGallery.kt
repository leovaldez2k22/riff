package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.PageState
import java.awt.image.BufferedImage
import java.io.File
import java.time.Duration
import java.time.LocalDateTime
import javax.imageio.ImageIO

/**
 * Recovery R4.11 (vision 2.1): Home's images. Three cover colours of the page (title, chips, one large speed-dial row
 * with arrows and dots, shelves with names inside, a round artist), the picked mood's photo behind the top, a tile
 * hovered, and the M35 arrival and M40 paging strips. The mood photo in the gallery is a generated stand-in written into
 * a temporary photo folder: the app itself never invents photos, and the real source is the provider's daily lookup.
 */
internal object PhaseFourHomeGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val songs = listOf("Cinnamon Girl", "Everywhere", "Dreams", "Blue in Green", "Motion Sickness", "Vienna")
    private val artist = ProviderHomeCard("Lana Del Rey", "Artist", null, browseId = "UC-home-artist", kind = CatalogKind.Artist)
    private val fitness = ProviderHomeCard("Fresh finds", "Playlist", null, browseId = "VL-fresh", kind = CatalogKind.Playlist)

    private val sections = listOf(
        ProviderHomeSection("Quick picks", songs.mapIndexed { index, title ->
            ProviderHomeCard(title, "Fixture artist", null, videoId = "home-vid-$index")
        }),
        ProviderHomeSection("Artists you may like", listOf(artist)),
        ProviderHomeSection("Albums for you", listOf(fitness)),
    )
    private val moods = listOf(HomeMood("Chill", "FEmusic_moods_chill", null),
        HomeMood("Energy", "FEmusic_moods_energy", null), HomeMood("Feel good", "FE_moods_feelgood", null))

    private fun waitFrames(frames: Int = 24): (androidx.compose.ui.ImageComposeScene) -> Boolean {
        var count = 0
        return { _ -> count++ >= frames }
    }

    private fun mesh(rgb: Int): IntArray {
        val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
        return IntArray(36) { index ->
            val f = if (((index / 6) + (index % 6)) % 2 == 0) 1f else .84f
            (0xFF shl 24) or ((r * f).toInt() shl 16) or ((g * f).toInt() shl 8) or (b * f).toInt()
        }
    }

    /** A wide, photograph-like gradient with hills, only for the gallery's mood image. */
    private fun writeMoodPhoto(directory: File, mood: String): DailyMoodPhotos {
        directory.mkdirs()
        val image = BufferedImage(1280, 800, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try {
            // A dusk sky into warm haze, a low sun and two hill lines: a photo-like stand-in, not a UI colour.
            for (y in 0 until 800) {
                val t = (y / 799f).coerceIn(0f, 1f)
                val r = (34 + 200 * t).toInt(); val gg = (26 + 130 * t).toInt(); val b = (78 + 30 * t).toInt()
                g.color = java.awt.Color(r.coerceIn(0, 255), gg.coerceIn(0, 255), b.coerceIn(0, 255))
                g.drawLine(0, y, 1280, y)
            }
            val sun = java.awt.RadialGradientPaint(java.awt.geom.Point2D.Float(900f, 380f), 220f,
                floatArrayOf(0f, .45f, 1f),
                arrayOf(java.awt.Color(255, 236, 200, 235), java.awt.Color(255, 190, 140, 110),
                    java.awt.Color(255, 190, 140, 0)))
            g.paint = sun
            g.fillRect(0, 0, 1280, 800)
            g.color = java.awt.Color(54, 40, 86)
            val back = java.awt.Polygon()
            back.addPoint(0, 800); back.addPoint(0, 600)
            for (x in 0..1280 step 60) back.addPoint(x, 560 + (70 * kotlin.math.sin(x / 260.0 + .8)).toInt())
            back.addPoint(1280, 800); g.fillPolygon(back)
            g.color = java.awt.Color(26, 20, 48)
            val front = java.awt.Polygon()
            front.addPoint(0, 800); front.addPoint(0, 680)
            for (x in 0..1280 step 60) front.addPoint(x, 650 + (46 * kotlin.math.sin(x / 300.0 + 2.1)).toInt())
            front.addPoint(1280, 800); g.fillPolygon(front)
        } finally { g.dispose() }
        val day = photoDay()
        val file = File(directory, com.musicglass.data.SqliteLibraryRepository.digest("gallery:$mood:$day") + ".jpg")
        ImageIO.write(image, "jpg", file)
        val meta = File(directory, com.musicglass.data.SqliteLibraryRepository.digest(mood) + ".json")
        meta.writeText("""{"file":"${file.name}","id":"gallery","day":"$day","author":"Gallery fixture",
            "license":"CC0","page":"https://example.invalid/photo","licenseUrl":"https://example.invalid/licence"}""")
        return DailyMoodPhotos(directory)
    }

    @Composable
    private fun HomeDemo(track: SongItem, mood: HomeMood?, photos: DailyMoodPhotos?, reduced: Boolean = true) {
        CompositionLocalProvider(LocalArtworkRepository provides null,
            LocalDesktopHost provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(reduced) {
                // The glow is pinned to Night, the reference's band, so the images are repeatable.
                val glow = remember(mood?.title) {
                    glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, mood?.title, Duration.ZERO,
                        GlassQuality.Full)
                }
                RiffShellSurface({ track }, GlassQuality.Full, remember { mutableStateOf(glow) }) {
                    HomeStage(HomeScreenState(PageState.Ready(sections), moods, mood,
                        (0 until 9).map { ProviderHomeCard("Speed ${it + 1}", "Pin", null, videoId = "home-pin-$it") },
                        true, emptyList(), "guest", accountName = "Alex"), {}, photos)
                }
            }
        }
    }

    fun render(): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1440, 900)
        for ((name, cover) in listOf("Bright" to 0xffd5a548.toInt(), "Dark" to 0xff151823.toInt(),
            "White" to 0xffffffff.toInt())) {
            val track = FixtureTracks.all.first().copy(deckMesh = mesh(cover))
            files += OffscreenGallery.renderScreen("11-home/Home-$name", size, 1f, settled = waitFrames()) {
                HomeDemo(track, null, null)
            }
        }
        val photoDirectory = kotlin.io.path.createTempDirectory("riff-home-mood").toFile()
        try {
            val photos = writeMoodPhoto(photoDirectory, "Chill")
            files += OffscreenGallery.renderScreen("11-home/Home-Mood", size, 1f, settled = waitFrames()) {
                HomeDemo(FixtureTracks.all.first().copy(deckMesh = mesh(0xff151823.toInt())), moods.first(), photos)
            }
        } finally { photoDirectory.deleteRecursively() }
        // A tile hovered: the play circle, the artwork 12 % darker, no lift and no zoom.
        files += OffscreenGallery.renderScreen("11-home/Home-Hover", IntSize(1000, 480), 1f, settled = waitFrames()) {
            CompositionLocalProvider(LocalArtworkRepository provides null,
                LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                val hoverGlow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO,
                    GlassQuality.Full)
                RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = mesh(0xff151823.toInt())) },
                    GlassQuality.Full, remember { mutableStateOf(hoverGlow) }) {
                    Row(Modifier.fillMaxSize().padding(RiffSpace.screenEdge),
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                        songs.take(4).forEachIndexed { index, title ->
                            ProviderTile(ProviderHomeCard(title, "Fixture artist", null,
                                videoId = "home-hover-$index"), false, {}, forcedHover = index == 1)
                        }
                    }
                }
            }
        }
        // M35: the sections rise in once when the page opens.
        files += PhaseFourGallery.renderMotionStrip("M35-home", IntSize(760, 560),
            frames = listOf(0f, .1f, .25f, 1f), durationMs = GlassMotion.screenMs + 360,
            folder = "11-home") { trigger -> if (trigger) HomeDemo(FixtureTracks.all.first(), null, null, reduced = false) }
        // M40: paging the speed dial by one screenful, the dot widening as the page changes.
        files += PhaseFourGallery.renderMotionStrip("M40-paging", IntSize(760, 420), durationMs = GlassMotion.artworkMs + 260,
            folder = "11-home") { trigger -> SpeedDialPagingDemo(trigger) }
        return files
    }

    @Composable
    private fun SpeedDialPagingDemo(trigger: Boolean) {
        val state = rememberLazyListState()
        LaunchedEffect(trigger) { if (trigger) state.animateScrollToItem(4) }
        val cards = (0 until 12).map { ProviderHomeCard("Speed ${it + 1}", "Pin", null, videoId = "page-$it") }
        CompositionLocalProvider(LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            val pagingGlow = glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO,
                GlassQuality.Full)
            RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = mesh(0xff151823.toInt())) },
                GlassQuality.Full, remember { mutableStateOf(pagingGlow) }) {
                Column(Modifier.fillMaxSize().padding(RiffSpace.screenEdge)) {
                    SpeedDial(cards, cards, {}, state = state)
                }
            }
        }
    }
}
