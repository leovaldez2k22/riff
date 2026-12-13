package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.ImageBitmap
import com.metrolist.innertubex.extraction.ExtractedStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Where a watched picture stands. */
internal enum class VideoPictureStatus { Off, Loading, Showing, Failed }

/** One picture: the frame drawn now and what the screen should say while there is none. */
internal class VideoPictureState {
    internal val frameSlot = VideoFrameSlot()
    val frame = frameSlot.frame
    val status = mutableStateOf(VideoPictureStatus.Off)
}

/**
 * A resolved picture's source for the decoder: the direct address, or the SABR download served on 127.0.0.1. Closing
 * stops the download and deletes what was written.
 */
internal class VideoPictureSource(val url: String, private val release: () -> Unit) : AutoCloseable {
    override fun close() = release()
}

/**
 * Owner's episode, 10 December 2026: YouTube's MP4 pictures are fragmented, and Media Foundation ends them at once with
 * no frame (from the network, from memory and from a file alike), while their WebM (VP9) twins play. A SABR picture
 * offered as MP4 is asked for as the tallest WebM variant no taller than it, when there is one.
 */
internal fun webmPicture(boot: com.metrolist.innertubex.sabr.SabrBootstrap): com.metrolist.innertubex.sabr.SabrBootstrap {
    if (boot.selectedVideoMimeType?.contains("webm", ignoreCase = true) == true) return boot
    val most = boot.selectedVideoHeight ?: Int.MAX_VALUE
    val webm = boot.videoVariants.filter { it.mimeType?.contains("webm", ignoreCase = true) == true && it.height <= most }
        .maxWithOrNull(compareBy({ it.height }, { it.bitrate })) ?: return boot
    return boot.copy(selectedVideoFormat = webm.format, selectedVideoWidth = webm.width, selectedVideoHeight = webm.height,
        selectedVideoContentLengthBytes = webm.contentLengthBytes, selectedVideoMimeType = webm.mimeType, selectedVideoBitrate = webm.bitrate)
}

/** FP3: the SABR picture to read segment by segment, when it is MP4 even after [webmPicture]; else null. */
internal fun segmentedPicture(stream: ExtractedStream): com.metrolist.innertubex.sabr.SabrBootstrap? =
    stream.sabrVideoBootstrap?.let(::webmPicture)?.takeIf { it.selectedVideoMimeType?.contains("mp4", ignoreCase = true) == true }

/** Turns a resolved [ExtractedStream] into something Media Foundation can open. */
internal fun openVideoPictureSource(provider: DesktopProvider, stream: ExtractedStream, directory: File): VideoPictureSource? {
    val boot = stream.sabrVideoBootstrap?.let(::webmPicture)
    // An MP4 picture told it is WebM is never opened (owner's episode, 10 December 2026): each is labelled as it is.
    val mp4 = (boot?.selectedVideoMimeType ?: stream.videoMimeType)?.contains("mp4", ignoreCase = true) == true
    val mime = if (mp4) "video/mp4" else "video/webm"
    val suffix = if (mp4) "mp4" else "webm"
    if (boot == null) {
        val direct = stream.videoUrl?.takeIf { it.startsWith("https://") } ?: return null
        directory.mkdirs()
        val growing = GrowingVideoFile(File(directory, "picture-${System.nanoTime()}.$suffix"), null, mime)
        val worker = Thread({
            try { fetchRangedVideo(direct, stream.headers, growing); growing.finish() }
            catch (error: Throwable) { if (!growing.closed) System.err.println("RIFF_VIDEO_PICTURE_FETCH_FAILED ${error.javaClass.simpleName}: ${error.message}"); growing.finish(error) }
        }, "RiffVideoFetch").apply { isDaemon = true; start() }
        val url = LoopbackVideoServer.publish(growing)
        return VideoPictureSource(url) { LoopbackVideoServer.withdraw(url); growing.close(); worker.interrupt() }
    }
    directory.mkdirs()
    val growing = GrowingVideoFile(File(directory, "picture-${System.nanoTime()}.$suffix"), boot.selectedVideoContentLengthBytes, mime)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    scope.launch {
        try { provider.sabrVideoBytes(boot).collect(growing::append); growing.finish() }
        catch (cancel: CancellationException) { growing.finish(cancel); throw cancel }
        catch (error: Throwable) { growing.finish(error) }
    }
    val url = LoopbackVideoServer.publish(growing)
    return VideoPictureSource(url) { LoopbackVideoServer.withdraw(url); scope.cancel(); growing.close() }
}

/**
 * The sound's position for a picture, read on the decoder's thread: the audio clock moved on to now while playing, so
 * frames meet the sound between the host's position updates; the page's position when there is no clock.
 */
@Composable
internal fun rememberSoundClock(position: State<Long>): () -> Long {
    val host = LocalDesktopHost.current
    return remember(host, position) {
        {
            val clock = host?.clock?.value
            if (clock != null && clock.entryId != null) clock.positionAt(System.nanoTime()) else position.value
        }
    }
}

/** Old pictures left by a crash are removed once per run. */
private val pictureFolderSwept = java.util.concurrent.atomic.AtomicBoolean()

/**
 * Owner, 9 December 2026 ("add the ability to stream videos in Riff"; podcasts "exactly like the phone"): the moving
 * picture of [videoId], drawn in step with the sound. A live station's picture is [rememberLivePicture]. It is looked
 * up only while [enabled]; [playing] pauses the decoder, and [positionMs] is the sound's position, read on the
 * decoder's thread.
 */
@Composable
internal fun rememberVideoPicture(
    videoId: String?,
    enabled: Boolean,
    playing: Boolean,
    maxHeight: Int,
    positionMs: () -> Long,
    /** Long pictures that start anywhere (episodes) are read segment by segment from the sound's place. */
    fromAnywhere: Boolean = false,
): VideoPictureState {
    val host = LocalDesktopHost.current
    val state = remember { VideoPictureState() }
    val clock by rememberUpdatedState(positionMs)
    val playingNow by rememberUpdatedState(playing)
    val session = remember { java.util.concurrent.atomic.AtomicReference<DesktopVideoFrameSession?>(null) }
    val key = videoId?.removePrefix("youtube:")?.removePrefix("yt:")?.takeIf { enabled && it.matches(VIDEO_ID) }
    DisposableEffect(key, maxHeight, host) {
        state.frameSlot.clear()
        state.status.value = if (key == null || host == null) VideoPictureStatus.Off else VideoPictureStatus.Loading
        if (key == null || host == null) return@DisposableEffect onDispose { }
        val decoder = DesktopVideoDecoders.current
        if (!decoder.available) { state.status.value = VideoPictureStatus.Failed; return@DisposableEffect onDispose { } }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        var source: VideoPictureSource? = null
        val job: Job = scope.launch {
            val directory = File(DesktopPaths.root, VIDEO_PICTURE_DIR)
            if (pictureFolderSwept.compareAndSet(false, true)) directory.listFiles()?.forEach { it.delete() }
            var segments: (() -> SegmentFeed)? = null
            val opened = try {
                val provider = host.videoProvider()
                val stream = provider.resolveVideo(key, maxHeight, allowSabr = true)
                val mp4 = segmentedPicture(stream)
                // Owner, 11 December 2026 (episodes' pictures never came): a WebM picture downloaded from its start showed
                // nothing for an episode resumed far in; an episode's WebM picture is read segment by segment instead.
                val webm = stream.sabrVideoBootstrap?.takeIf { fromAnywhere && mp4 == null }?.let(::webmPicture)
                    ?.takeIf { it.selectedVideoMimeType?.contains("webm", ignoreCase = true) == true }
                if (mp4 != null) {
                    segments = { SabrSegmentFeed({ from -> provider.sabrVideoChunks(mp4, from) { clock() } }, clock()) }
                    VideoPictureSource("segments") {}
                } else if (webm != null) {
                    segments = { SabrSegmentFeed({ from -> provider.sabrVideoChunks(webm, from) { clock() } }, clock(), ::webmSegment) }
                    VideoPictureSource("segments") {}
                } else openVideoPictureSource(provider, stream, directory)
            } catch (cancel: CancellationException) { throw cancel } catch (error: Throwable) {
                System.err.println("RIFF_VIDEO_PICTURE_FAILED lookup ${error.javaClass.simpleName}: ${error.message}"); null
            }
            if (opened == null) { state.status.value = VideoPictureStatus.Failed; return@launch }
            source = opened
            val size = maxOf(maxHeight * 16 / 9, maxHeight)
            val onFrame: (ImageBitmap) -> Unit = { picture -> state.frameSlot.update(picture); state.status.value = VideoPictureStatus.Showing }
            // A decoder that gives up (a seek into a part still downloading) is opened again on the same download and
            // finds its place from the clock; after [PICTURE_ATTEMPTS] the cover comes back.
            repeat(PICTURE_ATTEMPTS) { attempt ->
                val failed = kotlinx.coroutines.CompletableDeferred<Unit>()
                val onError: (Throwable) -> Unit = { error ->
                    System.err.println("RIFF_VIDEO_PICTURE_FAILED attempt=${attempt + 1} ${error.javaClass.simpleName}: ${error.message}")
                    failed.complete(Unit)
                }
                val feed = segments
                val started = (if (feed != null) decoder.openSegmented(feed, size, clock = { clock() }, onFrame = onFrame, onEnded = {}, onError = onError)
                    else decoder.openSynced(opened.url, size, clock = { clock() }, onFrame = onFrame, onEnded = {}, onError = onError))
                    ?: run { state.status.value = VideoPictureStatus.Failed; return@launch }
                // Riff for Windows has no Main dispatcher: the session is shared through an atomic and its play state is
                // thread-safe, so it is handed over from here.
                // A session is closed however its wait ends: one left open keeps decoding frames nobody sees.
                try {
                    session.set(started); if (playingNow) started.play() else started.pause()
                    failed.await()
                } finally {
                    session.compareAndSet(started, null)
                    runCatching { started.close() }
                }
                if (attempt < PICTURE_ATTEMPTS - 1) kotlinx.coroutines.delay(PICTURE_RETRY_MS)
            }
            state.frameSlot.clear()
            state.status.value = VideoPictureStatus.Failed
        }
        onDispose {
            job.cancel()
            session.getAndSet(null)?.let { runCatching { it.close() } }
            state.frameSlot.clear()
            source?.close()
            scope.cancel()
        }
    }
    LaunchedEffect(playing, state.status.value, key) {
        session.get()?.let { if (playing) it.play() else it.pause() }
        if (!playing || key == null) {
            withFrameNanos {}
            withFrameNanos {}
            state.frameSlot.drainRetired()
        }
    }
    return state
}

/**
 * Owner, 9 December 2026 ("do the live picture too, fix the native decoder"): a live station's moving picture, as the
 * phone's Watch mode shows it. Riff fetches the station's HLS picture itself and decodes each finished segment as it
 * comes ([LiveSegmentStream]), each frame shown at its own time from the first. Looked up only while [enabled];
 * [playing] pauses it, and a picture that stops is opened again from the newest segments.
 */
@Composable
internal fun rememberLivePicture(videoId: String?, enabled: Boolean, playing: Boolean, maxHeight: Int): VideoPictureState {
    val host = LocalDesktopHost.current
    val state = remember { VideoPictureState() }
    val playingNow by rememberUpdatedState(playing)
    val session = remember { java.util.concurrent.atomic.AtomicReference<DesktopVideoFrameSession?>(null) }
    val key = videoId?.removePrefix("youtube:")?.removePrefix("yt:")?.takeIf { enabled && it.matches(VIDEO_ID) }
    DisposableEffect(key, maxHeight, host) {
        state.frameSlot.clear()
        state.status.value = if (key == null || host == null) VideoPictureStatus.Off else VideoPictureStatus.Loading
        if (key == null || host == null) return@DisposableEffect onDispose { }
        val decoder = DesktopVideoDecoders.current
        if (!decoder.available) { state.status.value = VideoPictureStatus.Failed; return@DisposableEffect onDispose { } }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val job: Job = scope.launch {
            val size = maxOf(maxHeight * 16 / 9, maxHeight)
            val onFrame: (ImageBitmap) -> Unit = { picture -> state.frameSlot.update(picture); state.status.value = VideoPictureStatus.Showing }
            repeat(PICTURE_ATTEMPTS) { attempt ->
                val picture = try { host.videoProvider().openLivePicture(key, maxHeight) }
                    catch (cancel: CancellationException) { throw cancel } catch (_: Throwable) { null }
                if (picture != null) {
                    try {
                        val failed = kotlinx.coroutines.CompletableDeferred<Unit>()
                        val started = decoder.openLive(picture, size, onFrame = onFrame, onError = { failed.complete(Unit) })
                        if (started == null) { state.status.value = VideoPictureStatus.Failed; return@launch }
                        session.set(started); if (playingNow) started.play() else started.pause()
                        try { failed.await() } finally {
                            session.compareAndSet(started, null)
                            runCatching { started.close() }
                        }
                    } finally { picture.close() }
                }
                if (attempt < PICTURE_ATTEMPTS - 1) kotlinx.coroutines.delay(PICTURE_RETRY_MS)
            }
            state.frameSlot.clear()
            state.status.value = VideoPictureStatus.Failed
        }
        onDispose {
            job.cancel()
            session.getAndSet(null)?.let { runCatching { it.close() } }
            state.frameSlot.clear()
            scope.cancel()
        }
    }
    LaunchedEffect(playing, state.status.value, key) {
        session.get()?.let { if (playing) it.play() else it.pause() }
        if (!playing || key == null) {
            withFrameNanos {}
            withFrameNanos {}
            state.frameSlot.drainRetired()
        }
    }
    return state
}

private const val PICTURE_ATTEMPTS = 3
private const val PICTURE_RETRY_MS = 1_000L
private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
internal const val VIDEO_PICTURE_DIR = "video-pictures-v1"
