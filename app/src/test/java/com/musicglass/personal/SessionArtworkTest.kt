package com.musicglass.personal

import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.lang.reflect.Proxy

/** 0.46.0 item 13: the cover in the notification belongs to the song whose title is there, and is ready with it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SessionArtworkTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private fun picture() = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
    private fun cover(n: Int): Uri = Uri.parse("https://i.ytimg.com/vi/$n/a.jpg")
    private fun ListenableFuture<Bitmap>.failure(): Boolean = isDone && runCatching { Futures.getDone(this) }.isFailure

    /** A player that knows its queue and where it is; nothing else is asked of it. */
    private fun player(items: List<MediaItem>, at: () -> Int): Player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "getNextMediaItemIndex" -> if (at() + 1 < items.size) at() + 1 else -1
            "getMediaItemCount" -> items.size
            "getMediaItemAt" -> items[args[0] as Int]
            else -> null
        }
    } as Player
    private fun song(n: Int) = MediaItem.Builder().setMediaId("yt:$n").setMediaMetadata(MediaMetadata.Builder().setArtworkUri(cover(n)).build()).build()

    @Test fun theNextSongsCoverIsReadyBeforeItPlays() {
        val asked = mutableListOf<Uri>(); var at = 0
        val art = SessionArtwork(scope) { asked += it; picture() }
        val queue = player(listOf(song(1), song(2), song(3))) { at }
        art.attach(queue)
        assertEquals(listOf(cover(2)), asked)
        at = 1; art.onMediaItemTransition(song(2), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        assertTrue("the cover is there with the title, not after it", art.loadBitmap(cover(2)).isDone)
        assertEquals("loaded once, and the one after it ahead", listOf(cover(2), cover(3)), asked)
    }

    @Test fun aLateCoverForOneSongNeverAnswersForAnother() {
        val first = CompletableDeferred<Bitmap>(); val a = picture(); val b = picture()
        val art = SessionArtwork(scope) { if (it == cover(1)) first.await() else b }
        val late = art.loadBitmap(cover(1)); val now = art.loadBitmap(cover(2))
        assertFalse(late.isDone); assertSame(b, Futures.getDone(now))
        first.complete(a)
        assertSame(a, Futures.getDone(late)); assertSame(b, Futures.getDone(art.loadBitmap(cover(2))))
    }

    @Test fun aFailedCoverIsAFailureAndIsAskedForAgain() {
        var online = false; val b = picture()
        val art = SessionArtwork(scope) { if (online) b else throw IOException("offline") }
        assertTrue("no other picture stands in for it", art.loadBitmap(cover(1)).failure())
        online = true
        assertSame(b, Futures.getDone(art.loadBitmap(cover(1))))
    }

    @Test fun aVideosPictureLosesItsBlackBarsAndACoverKeepsItsShape() {
        val video = withoutBars(cover(1), Bitmap.createBitmap(480, 360, Bitmap.Config.ARGB_8888))
        assertEquals(480 to 270, video.width to video.height)
        val square = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        assertSame(square, withoutBars(Uri.parse("https://lh3.googleusercontent.com/a"), square))
        val wide = Bitmap.createBitmap(512, 288, Bitmap.Config.ARGB_8888)
        assertSame(wide, withoutBars(cover(1), wide))
    }
}
