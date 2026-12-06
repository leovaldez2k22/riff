package com.musicglass.personal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.BitmapLoader
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The cover's longer side for the notification, the lock screen, the car and Bluetooth. */
internal const val SESSION_ARTWORK_PX = 512

/**
 * 0.46.0 item 13: the session's covers, for the notification, the lock screen, Android Auto and Bluetooth.
 *
 * Media3's own loader downloads the cover after the song has changed, so the first update of every song has the new title
 * and no cover (seen on Android 12 after a quick skip); a phone's player that skips an empty cover goes on showing the old
 * one. Here the song playing next has its cover ready, so that first update is complete. Covers come through Riff's artwork
 * cache: those already shown in the app work offline, they are sharp, and a download's or a device song's cover is read
 * inside the app and handed over as a picture.
 *
 * A failed cover is a failure, never another song's picture.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class SessionArtwork(private val scope: CoroutineScope, private val fetch: suspend (Uri) -> Bitmap) : BitmapLoader, Player.Listener {
    constructor(context: Context, scope: CoroutineScope) : this(scope, { uri -> cover(context.applicationContext, uri) })

    private val ready = LruCache<Uri, ListenableFuture<Bitmap>>(KEPT)
    private var player: Player? = null

    /** Covers of the songs around the one playing are loaded ahead from now on. */
    fun attach(to: Player) { player?.removeListener(this); player = to; to.addListener(this); lookAhead() }

    override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")
    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        BitmapFactory.decodeByteArray(data, 0, data.size)?.let { Futures.immediateFuture(it) }
            ?: Futures.immediateFailedFuture(IllegalArgumentException("not a picture"))

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        synchronized(ready) {
            ready[uri]?.takeUnless { it.failed() }?.let { return it }
            val answer = SettableFuture.create<Bitmap>()
            ready.put(uri, answer)
            scope.launch {
                try { answer.set(fetch(uri)) }
                catch (e: CancellationException) { answer.setException(e); throw e }
                catch (e: Exception) { answer.setException(e) }
            }
            return answer
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = lookAhead()
    override fun onTimelineChanged(timeline: Timeline, reason: Int) = lookAhead()
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = lookAhead()

    private fun lookAhead() {
        val p = player ?: return
        val next = p.nextMediaItemIndex
        if (next == androidx.media3.common.C.INDEX_UNSET || next >= p.mediaItemCount) return
        p.getMediaItemAt(next).mediaMetadata.artworkUri?.let(::loadBitmap)
    }

    private fun ListenableFuture<Bitmap>.failed(): Boolean = isDone && runCatching { Futures.getDone(this) }.isFailure

    private companion object {
        /** The song before, this one, the next, and a few of a quick skip: about 1 MB each. */
        const val KEPT = 6
        suspend fun cover(context: Context, uri: Uri): Bitmap {
            val address: Any = when (uri.scheme) { "https" -> uri.toString(); "file" -> java.io.File(uri.path.orEmpty()); else -> uri }
            val request = ImageRequest.Builder(context).data(address).size(SESSION_ARTWORK_PX).allowHardware(false).build()
            return when (val result = SingletonImageLoader.get(context).execute(request)) {
                is SuccessResult -> withoutBars(uri, result.image.toBitmap())
                is coil3.request.ErrorResult -> throw java.io.IOException("cover not loaded", result.throwable)
            }
        }
    }
}

/** YouTube's 4:3 pictures of a video carry a black bar above and below; the 16:9 between them is the picture. */
internal fun withoutBars(uri: Uri, picture: Bitmap): Bitmap {
    val tall = picture.width * 9 / 16
    if (uri.host?.endsWith("ytimg.com") != true || picture.width * 3 != picture.height * 4 || tall >= picture.height) return picture
    return Bitmap.createBitmap(picture, 0, (picture.height - tall) / 2, picture.width, tall)
}
