package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.ContentScale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Owner, 27 December 2026 ("app crashed when entering full screen"). Drawing a closed frame ends the whole process. */
class VideoFrameDrawingTest {
    private fun frame(blue: Int, width: Int = 4, height: Int = 2): ImageBitmap =
        assertNotNull(bgraToImageBitmap(ByteArray(width * height * 4) { at -> when (at % 4) { 0 -> blue.toByte(); 1 -> (at * 5).toByte(); else -> 0 } }, width, height))

    private fun ImageComposeScene.pixels(at: Long): IntArray = render(at * 16_000_000L).use { it.toComposeImageBitmap().toPixelMap().buffer.copyOf() }

    private fun <R> ImageComposeScene.use(body: (ImageComposeScene) -> R): R = try { body(this) } finally { close() }

    @Test fun aClosedFrameIsLeftOutInsteadOfEndingTheApp() {
        val closed = frame(255).also { it.asSkiaBitmap().close() }
        var drawn = false
        withVideoFrame(mutableStateOf(closed)) { drawn = true }
        assertEquals(false, drawn)
        ImageComposeScene(20, 20) { VideoFrameImage(mutableStateOf(closed), "Picture", Modifier.fillMaxSize()) }.use { it.pixels(0) }
    }

    @Test fun framesMayBeReplacedAndClosedWhileThePageDraws() {
        val slot = VideoFrameSlot(retainCount = 0)
        slot.update(frame(10))
        val scene = ImageComposeScene(40, 40) { VideoFrameImage(slot.frame, "Picture", Modifier.fillMaxSize()) }
        val going = AtomicBoolean(true)
        var made = 0
        val decoder = thread { while (going.get()) { slot.update(frame(made % 256)); made++ } }
        try { for (at in 0L until 300L) scene.pixels(at) } finally { going.set(false); decoder.join() }
        assertTrue(made > 300, "the frames were not replaced while drawing ($made)")
        slot.update(frame(200))
        val last = scene.pixels(400)
        ImageComposeScene(40, 40) { Image(frame(200), "Picture", Modifier.fillMaxSize()) }.use { assertContentEquals(it.pixels(0), last) }
        scene.close()
    }

    @Test fun aMovingPictureIsPlacedLikeAStillOne() {
        for (scale in listOf(ContentScale.Fit, ContentScale.Crop)) for ((w, h) in listOf(40 to 40, 60 to 20, 33 to 47)) {
            val picture = frame(90, 16, 8)
            val still = ImageComposeScene(w, h) { Image(picture, "Picture", Modifier.fillMaxSize(), contentScale = scale) }.use { it.pixels(0) }
            val moving = ImageComposeScene(w, h) { VideoFrameImage(mutableStateOf(picture), "Picture", Modifier.fillMaxSize(), scale) }.use { it.pixels(0) }
            assertContentEquals(still, moving, "$scale in $w x $h")
        }
    }
}
