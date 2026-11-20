package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Owner, 20 November (bug 16): on an artist page, pictures above vanished when scrolled back to and reloaded. A row that
 * comes back finds its web picture's decoded bitmap at once, with no fade from blank.
 */
class ArtworkScrollBackTest {
    @Test fun aWebPictureSeenOnceIsThereAtOnceWhenItsRowComesBack() = runBlocking {
        val root = Files.createTempDirectory("scroll-back-art").toFile()
        try {
            val cache = root.resolve("cache")
            val repo = ArtworkRepository(cache, root.resolve("incoming"))
            val bytes = java.io.ByteArrayOutputStream().also { ImageIO.write(BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
            val key = repo.ingest(bytes).key
            val url = "https://lh3.googleusercontent.com/scroll-back-test=w120-h120"
            File(cache, com.musicglass.data.SqliteLibraryRepository.digest("art-url-v1:$url") + ".ref").writeText(key)
            val song = FixtureTracks.all.first().copy(artworkKey = null, artworkUrl = url)

            var shown by mutableStateOf(true)
            var image: androidx.compose.ui.graphics.ImageBitmap? = null
            var opacity = -1f
            val scene = ImageComposeScene(100, 100, Density(1f)) {
                CompositionLocalProvider(LocalArtworkRepository provides repo) {
                    if (shown) { image = rememberTrackArtworkBitmap(song, 96); opacity = rememberTrackArtworkOpacity(image).value }
                }
            }
            try {
                var frame = 0L
                fun frames(n: Int) = repeat(n) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); Thread.sleep(10) }
                val until = System.nanoTime() + 10_000_000_000L
                while (image == null) { check(System.nanoTime() < until) { "the picture never loaded" }; frames(1) }
                assertEquals(key, repo.knownKey(url))
                // The row scrolls away, then back.
                shown = false; frames(2); image = null
                shown = true; Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close()
                assertNotNull(image, "the picture is there on the row's first frame back")
                assertEquals(1f, opacity, "and does not fade in from blank")
            } finally { scene.close() }
        } finally { root.deleteRecursively() }
    }
}
