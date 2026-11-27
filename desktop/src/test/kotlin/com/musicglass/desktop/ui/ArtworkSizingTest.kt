package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Owner, 27 November 2026: "the artwork keeps refreshing all the time". */
class ArtworkSizingTest {
    @Test fun aSurfaceWithoutASizeAsksForTheSizeItIsDrawnAt() = runBlocking {
        val root = Files.createTempDirectory("artwork-sizing").toFile()
        try {
            val repo = ArtworkRepository(root.resolve("cache"), root.resolve("incoming"))
            val bytes = java.io.ByteArrayOutputStream().also { ImageIO.write(BufferedImage(600, 600, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
            val key = repo.ingest(bytes).key
            val song = FixtureTracks.all.first().copy(artworkKey = key, artworkUrl = null)
            val scene = ImageComposeScene(300, 300, Density(1f)) {
                CompositionLocalProvider(LocalArtworkRepository provides repo) { Box(Modifier.size(100.dp).trackArtwork(song)) }
            }
            try {
                var frame = 0L
                val until = System.nanoTime() + 10_000_000_000L
                while (repo.cachedBitmap(key, 128) == null) {
                    check(System.nanoTime() < until) { "the picture never loaded" }
                    Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); Thread.sleep(10)
                }
                assertEquals(128, repo.cachedBitmap(key, 128)!!.width, "a 100 px tile holds a 128 px picture")
                assertNull(repo.cachedBitmap(key, 2048), "not the player's size")
            } finally { scene.close() }
        } finally { root.deleteRecursively() }
    }

    @Test fun aSharperCopyReplacingAPictureOnScreenDoesNotFadeFromBlank() {
        val small = ImageBitmap(60, 60); val sharp = ImageBitmap(600, 600)
        var image by mutableStateOf<ImageBitmap?>(null)
        var opacity = -1f
        val scene = ImageComposeScene(50, 50, Density(1f)) { RiffTheme(false) { opacity = rememberTrackArtworkOpacity(image).value } }
        try {
            var frame = 0L
            fun frames(n: Int) = repeat(n) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); Thread.sleep(2) }
            frames(1); image = small; frames(90)
            assertEquals(1f, opacity, "the first picture has faded in")
            image = sharp; Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close()
            assertEquals(1f, opacity, "the sharper copy swaps in at full opacity")
            assertNotNull(image)
        } finally { scene.close() }
    }
}
