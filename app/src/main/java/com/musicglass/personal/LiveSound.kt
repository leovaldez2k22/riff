package com.musicglass.personal

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener

/**
 * 0.46.0 (plan 10.1): a station's sound without its picture. YouTube gives the sound of a live stream as one address that
 * answers with the part asked for (`&sq=1234`), each part a complete file of a few seconds, and tells the newest part's
 * number with every answer. Media3 wants a playlist of parts, so this is one, written here: the address itself answers with
 * the playlist, and the parts in it are fetched from YouTube as they are. About 60 MB an hour; the only other way Riff had, a
 * playlist with the picture in every part, took up to 2.9 GB. Without an account YouTube refuses these parts after half a
 * minute (measured 4 December 2026, with every token Riff can make), so there the playlist is used, at its cheapest.
 */
internal fun isLiveSound(uri: Uri) = uri.host?.endsWith(".googlevideo.com") == true && uri.path == "/videoplayback" && uri.getQueryParameter("source") == "yt_live_broadcast"
internal const val LIVE_SOUND_MIME = "application/x-mpegurl"

/** Which part is the newest, worked out from the last answer and the clock, so that an idle playlist costs nothing. */
internal class LiveHead(private val now: () -> Long) {
    private var part = -1L; private var at = 0L; private var millis = 0L
    /** How long one part is. Streams use 5, 2 or 1 second. */
    var partMs = USUAL_PART_MS; private set
    @Synchronized fun learn(headers: Map<String, List<String>>) {
        fun number(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.firstOrNull()?.trim()?.toLongOrNull()
        val newest = number("X-Head-Seqnum") ?: return
        val time = number("X-Head-Time-Millis")
        // Two answers a few parts apart give the length exactly; the first alone gives the average since the stream began.
        if (time != null) { if (part in 0 until newest && millis in 1 until time) partMs = ((time - millis) / (newest - part)).coerceIn(SHORTEST_PART_MS, LONGEST_PART_MS)
            else if (part < 0 && newest > 0) partMs = (time / newest).coerceIn(SHORTEST_PART_MS, LONGEST_PART_MS)
            millis = time }
        part = newest; at = now()
    }
    @Synchronized fun stale() = part < 0 || now() - at > STALE_MS
    @Synchronized fun newest(): Long = part + (now() - at) / partMs
    private companion object { const val USUAL_PART_MS = 5000L; const val SHORTEST_PART_MS = 500L; const val LONGEST_PART_MS = 10_000L; const val STALE_MS = 60_000L }
}

/** The playlist of the last minute or so of [address], for a stream whose newest part is [newest]. */
internal fun liveSoundPlaylist(address: String, newest: Long, partMs: Long): String {
    val parts = (PLAYLIST_MS / partMs).coerceIn(6, 120); val first = (newest - parts + 1).coerceAtLeast(0)
    val seconds = "%d.%03d".format(java.util.Locale.ROOT, partMs / 1000, partMs % 1000)
    return buildString {
        append("#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-INDEPENDENT-SEGMENTS\n#EXT-X-TARGETDURATION:").append((partMs + 999) / 1000).append("\n#EXT-X-MEDIA-SEQUENCE:").append(first).append('\n')
        for (n in first..newest) append("#EXTINF:").append(seconds).append(",\n").append(address).append("&sq=").append(n).append('\n')
    }
}
private const val PLAYLIST_MS = 90_000L

/** Answers the address of a station's sound with the playlist above and passes everything else through. */
@OptIn(UnstableApi::class)
internal class LiveSoundDataSource(private val http: DataSource, private val head: LiveHead, private val onRefused: () -> Unit = {}) : DataSource {
    private var text: ByteArray? = null; private var at = 0; private var from: Uri? = null
    override fun open(dataSpec: DataSpec): Long {
        if (!isLiveSound(dataSpec.uri) || dataSpec.uri.getQueryParameter("sq") != null) return try { http.open(dataSpec).also { head.learn(http.responseHeaders) } } catch (e: HttpDataSource.InvalidResponseCodeException) { if (e.responseCode == 403) onRefused(); throw e }
        if (head.stale()) try { http.open(dataSpec.buildUpon().setPosition(0).setLength(1).build()); head.learn(http.responseHeaders) } finally { http.close() }
        if (head.stale()) throw java.io.IOException("No live part number")
        from = dataSpec.uri
        val all = liveSoundPlaylist(dataSpec.uri.toString(), head.newest(), head.partMs).encodeToByteArray()
        text = all; at = dataSpec.position.toInt().coerceAtMost(all.size)
        return (all.size - at).toLong()
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val all = text ?: return http.read(buffer, offset, length)
        if (length == 0) return 0
        if (at >= all.size) return C.RESULT_END_OF_INPUT
        return minOf(length, all.size - at).also { all.copyInto(buffer, offset, at, at + it); at += it }
    }
    override fun getUri(): Uri? = if (text != null) from else http.uri
    override fun getResponseHeaders(): Map<String, List<String>> = if (text != null) emptyMap() else http.responseHeaders
    override fun addTransferListener(transferListener: TransferListener) = http.addTransferListener(transferListener)
    override fun close() { if (text != null) { text = null; from = null } else http.close() }
}
