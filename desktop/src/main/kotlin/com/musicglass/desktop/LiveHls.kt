package com.musicglass.desktop

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpRequest
import java.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/*
 * Desktop live streams (owner, 27 November 2026: "In 0.40.0, 1-hour live run").
 *
 * A live station plays through its own route so the soaked song path stays byte for byte as it was: the host sends a
 * `riff-live:` ticket instead of `youtube:`, the worker asks the provider for the station's HLS manifest (as the phone
 * does), and this reader follows the live playlist, turns each MPEG-TS segment into plain ADTS AAC frames and hands
 * them to the existing FFmpeg decoder, whose format list already accepts "aac". No native code changes.
 */

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** The worker ticket for a live station; songs never carry it. */
internal fun liveTicket(videoId: String): String {
    require(videoId.matches(VIDEO_ID)) { "Not a station id" }
    return "riff-live:$videoId"
}

/** The station id inside a `riff-live:` ticket, or null for every other source. */
internal fun liveTicketId(value: String): String? =
    value.takeIf { it.startsWith("riff-live:") }?.removePrefix("riff-live:")?.takeIf { it.matches(VIDEO_ID) }

/** Port of the phone's prepareYoutubeHlsManifest: the n challenge and the proof-of-origin token live in the path. */
internal suspend fun prepareLiveManifest(raw: String, solveN: suspend (String) -> String?): String {
    val uri = URI(raw)
    val host = uri.host.orEmpty()
    require(uri.scheme == "https" && (host == "googlevideo.com" || host.endsWith(".googlevideo.com"))) { "Unexpected live manifest host" }
    var path = uri.rawPath.orEmpty()
    Regex("/n/([^/]+)").find(path)?.let { match ->
        val challenge = match.groupValues[1]
        val solved = solveN(challenge)?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,512}")) }
            ?: throw IOException("Live manifest challenge could not be solved")
        path = path.replaceRange(match.range, "/n/$solved")
    }
    val query = uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }
    val token = query.firstOrNull { it.startsWith("pot=") }?.removePrefix("pot=")?.let { URLDecoder.decode(it, Charsets.UTF_8) }
    if (!token.isNullOrBlank() && !path.contains("/pot/")) {
        require(token.matches(Regex("[A-Za-z0-9_=-]{1,8192}"))) { "Unexpected live token" }
        val suffix = Regex("/(?:file|playlist)/index\\.m3u8$").find(path)?.value.orEmpty()
        path = path.removeSuffix(suffix).trimEnd('/') + "/pot/$token" + suffix
    }
    val rest = query.filterNot { it.startsWith("pot=") }.joinToString("&")
    return "https://$host$path" + if (rest.isEmpty()) "" else "?$rest"
}

private val ATTRIBUTE = Regex("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)")
private fun attributes(line: String): Map<String, String> =
    ATTRIBUTE.findAll(line.substringAfter(':')).associate { it.groupValues[1] to it.groupValues[2].trim('"') }

/**
 * The playlist to follow. An audio rendition is preferred; otherwise a variant that carries AAC (YouTube's live variants
 * mux a video track with the audio, which the reader drops). The first real-station run (27 November 2026) found the
 * smallest variants carry 48 kbps HE-AAC, so full-quality AAC-LC (mp4a.40.2) is preferred, the smallest such variant;
 * with [saveData] the smallest variant of all is taken instead.
 */
internal fun pickLiveAudioPlaylist(base: URI, text: String, saveData: Boolean = false): URI {
    val lines = text.lines().map { it.trim() }
    require(lines.firstOrNull()?.startsWith("#EXTM3U") == true) { "Not an HLS playlist" }
    if (lines.any { it.startsWith("#EXTINF") }) return base
    lines.filter { it.startsWith("#EXT-X-MEDIA:") }.map(::attributes)
        .filter { it["TYPE"] == "AUDIO" && !it["URI"].isNullOrBlank() }
        .sortedByDescending { it["DEFAULT"] == "YES" }
        .firstOrNull()?.let { return base.resolve(it.getValue("URI")) }
    data class Variant(val uri: URI, val bandwidth: Long, val codecs: String)
    val variants = lines.mapIndexedNotNull { index, line ->
        if (!line.startsWith("#EXT-X-STREAM-INF:")) return@mapIndexedNotNull null
        val target = lines.drop(index + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@mapIndexedNotNull null
        val a = attributes(line)
        Variant(base.resolve(target), a["BANDWIDTH"]?.toLongOrNull() ?: Long.MAX_VALUE, a["CODECS"].orEmpty())
    }
    require(variants.isNotEmpty()) { "The live manifest lists no streams" }
    val withAudio = variants.filter { it.codecs.isEmpty() || it.codecs.contains("mp4a") }.ifEmpty { variants }
    val audioOnly = withAudio.filter { it.codecs.isNotEmpty() && it.codecs.split(',').all { c -> c.trim().startsWith("mp4a") } }
    val candidates = audioOnly.ifEmpty { withAudio }
    if (saveData) return candidates.minBy { it.bandwidth }.uri
    return (candidates.filter { it.codecs.contains("mp4a.40.2") }.ifEmpty { candidates }).minBy { it.bandwidth }.uri
}

internal data class LiveMediaPlaylist(
    val targetDurationS: Int,
    val mediaSequence: Long,
    val segments: List<URI>,
    val ended: Boolean,
    val initSegment: URI?,
)

internal fun parseLiveMediaPlaylist(base: URI, text: String): LiveMediaPlaylist {
    val lines = text.lines().map { it.trim() }
    require(lines.firstOrNull()?.startsWith("#EXTM3U") == true) { "Not an HLS playlist" }
    var target = 5; var sequence = 0L; var ended = false; var init: URI? = null
    val segments = mutableListOf<URI>(); var expectSegment = false
    for (line in lines) when {
        line.startsWith("#EXT-X-TARGETDURATION:") -> target = line.substringAfter(':').trim().toIntOrNull()?.coerceIn(1, 60) ?: 5
        line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
        line.startsWith("#EXT-X-ENDLIST") -> ended = true
        line.startsWith("#EXT-X-MAP:") -> init = attributes(line)["URI"]?.let(base::resolve)
        line.startsWith("#EXTINF") -> expectSegment = true
        line.isNotEmpty() && !line.startsWith("#") && expectSegment -> { segments += base.resolve(line); expectSegment = false }
    }
    return LiveMediaPlaylist(target, sequence, segments, ended, init)
}

/**
 * MPEG-TS to ADTS: the AAC elementary stream (stream type 0x0F) is already a run of ADTS frames, so the PES payloads
 * are joined in order and every other stream (the muxed video, timed ID3) is dropped.
 */
internal class TsAudioDemuxer {
    private var pmtPid = -1
    private var audioPid = -1
    private val carry = ByteArrayOutputStream()
    private val pes = ByteArrayOutputStream()

    /** Feeds one segment's bytes; ADTS bytes go to [out]. A segment ends on a packet boundary, so its PES is flushed. */
    fun segment(data: ByteArray, out: ByteArrayOutputStream) {
        val bytes = if (carry.size() == 0) data else carry.toByteArray() + data
        carry.reset()
        var at = 0
        while (at < bytes.size && bytes[at] != SYNC) at++
        while (at + PACKET <= bytes.size) {
            if (bytes[at] != SYNC) { at++; while (at < bytes.size && bytes[at] != SYNC) at++; continue }
            packet(bytes, at, out)
            at += PACKET
        }
        if (at < bytes.size) carry.write(bytes, at, bytes.size - at)
        flush(out)
    }

    private fun packet(b: ByteArray, p: Int, out: ByteArrayOutputStream) {
        val start = b[p + 1].toInt() and 0x40 != 0
        val pid = ((b[p + 1].toInt() and 0x1F) shl 8) or (b[p + 2].toInt() and 0xFF)
        val control = (b[p + 3].toInt() shr 4) and 3
        if (control == 0 || control == 2) return
        var offset = p + 4
        if (control == 3) offset += 1 + (b[p + 4].toInt() and 0xFF)
        val end = p + PACKET
        if (offset >= end) return
        when (pid) {
            0 -> if (start) programs(b, offset, end)
            pmtPid -> if (start) streams(b, offset, end)
            audioPid -> {
                if (start) { flush(out) }
                pes.write(b, offset, end - offset)
            }
        }
    }

    private fun programs(b: ByteArray, from: Int, end: Int) {
        val t = from + 1 + (b[from].toInt() and 0xFF)
        if (t + 8 > end) return
        val length = ((b[t + 1].toInt() and 0x0F) shl 8) or (b[t + 2].toInt() and 0xFF)
        var e = t + 8
        val last = minOf(t + 3 + length - 4, end)
        while (e + 4 <= last) {
            val program = ((b[e].toInt() and 0xFF) shl 8) or (b[e + 1].toInt() and 0xFF)
            val pid = ((b[e + 2].toInt() and 0x1F) shl 8) or (b[e + 3].toInt() and 0xFF)
            if (program != 0) { pmtPid = pid; return }
            e += 4
        }
    }

    private fun streams(b: ByteArray, from: Int, end: Int) {
        val t = from + 1 + (b[from].toInt() and 0xFF)
        if (t + 12 > end) return
        val length = ((b[t + 1].toInt() and 0x0F) shl 8) or (b[t + 2].toInt() and 0xFF)
        val info = ((b[t + 10].toInt() and 0x0F) shl 8) or (b[t + 11].toInt() and 0xFF)
        var e = t + 12 + info
        val last = minOf(t + 3 + length - 4, end)
        var unsupported = false
        while (e + 5 <= last) {
            val type = b[e].toInt() and 0xFF
            val pid = ((b[e + 1].toInt() and 0x1F) shl 8) or (b[e + 2].toInt() and 0xFF)
            val es = ((b[e + 3].toInt() and 0x0F) shl 8) or (b[e + 4].toInt() and 0xFF)
            if (type == 0x0F && audioPid < 0) audioPid = pid
            if (type == 0x11) unsupported = true
            e += 5 + es
        }
        if (audioPid < 0 && unsupported) throw IOException("This station's audio format is not supported")
    }

    private fun flush(out: ByteArrayOutputStream) {
        if (pes.size() == 0) return
        val b = pes.toByteArray(); pes.reset()
        if (b.size < 9 || b[0].toInt() != 0 || b[1].toInt() != 0 || b[2].toInt() != 1) return
        val header = 9 + (b[8].toInt() and 0xFF)
        if (header < b.size) out.write(b, header, b.size - header)
    }

    private companion object { const val PACKET = 188; const val SYNC: Byte = 0x47 }
}

/** A live playlist or segment request; thrown with the HTTP status so an expired manifest can be renewed. */
internal class LiveHttpException(val status: Int) : IOException("Live stream request failed ($status)")

/** One GET with a size cap; the station's own headers (its user agent) are sent as the song's would be. */
internal fun liveFetch(uri: URI, headers: Map<String, String>, maximum: Long): ByteArray {
    require(uri.scheme == "https" && (uri.host == "googlevideo.com" || uri.host.orEmpty().endsWith(".googlevideo.com"))) { "Unexpected live host" }
    val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).GET()
    headers.forEach { (k, v) -> if (k.lowercase() !in setOf("host", "content-length", "connection")) runCatching { request.header(k, v) } }
    val response = DesktopMediaHttp.client.send(request.build()) { BoundedMediaBody(maximum) }
    if (response.statusCode() != 200) throw LiveHttpException(response.statusCode())
    return response.body()
}

/**
 * The live station as a growing byte stream for the decoder. Segments are fetched as the playlist grows; bytes are held
 * in memory in a bounded window (about 16 MB, roughly a quarter of an hour of 128 kbps audio). When playback is paused
 * past the window, fetching waits; on resume, segments the station no longer lists are skipped and playback rejoins
 * near the live edge. A manifest the server stops accepting is looked up again through [renew].
 */
internal class LiveHlsByteSource(
    private var playlist: URI,
    private val fetch: (URI, Long) -> ByteArray,
    private val renew: (suspend () -> URI)? = null,
    private val windowBytes: Int = 16 * 1024 * 1024,
    private val stallMs: Long = 30_000,
) : CachedByteSource(0L) {
    private val guard = java.lang.Object()
    private val chunks = ArrayDeque<Pair<Long, ByteArray>>()
    private var base = 0L
    @Volatile private var available = 0L
    @Volatile private var readThrough = 0L
    @Volatile private var done = false
    @Volatile private var closed = false
    @Volatile private var failure: Throwable? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Segments fetched and skipped, for the live run's log. */
    @Volatile var segmentsFetched = 0L; private set
    @Volatile var segmentsSkipped = 0L; private set

    init {
        scope.launch {
            val demuxer = TsAudioDemuxer()
            var next = -1L
            var failures = 0
            var initSent: URI? = null
            while (isActive && !closed) {
                try {
                    val list = parseLiveMediaPlaylist(playlist, fetch(playlist, 2L * 1024 * 1024).toString(Charsets.UTF_8))
                    if (next < 0) next = maxOf(list.mediaSequence, list.mediaSequence + list.segments.size - 3)
                    if (next < list.mediaSequence) { segmentsSkipped += list.mediaSequence - next; next = list.mediaSequence }
                    var added = false
                    for ((index, segment) in list.segments.withIndex()) {
                        val sequence = list.mediaSequence + index
                        if (sequence < next) continue
                        while (isActive && !closed && available - readThrough > windowBytes) delay(500)
                        if (closed) break
                        val bytes = fetch(segment, 16L * 1024 * 1024)
                        val out = ByteArrayOutputStream(bytes.size)
                        if (list.initSegment != null) {
                            // Fragmented MP4 segments are joined as they come, after the init segment, for the "mov" reader.
                            if (initSent != list.initSegment) { out.write(fetch(list.initSegment, 2L * 1024 * 1024)); initSent = list.initSegment }
                            out.write(bytes)
                        } else demuxer.segment(bytes, out)
                        append(out.toByteArray())
                        segmentsFetched++
                        next = sequence + 1; added = true
                    }
                    failures = 0
                    if (list.ended && next >= list.mediaSequence + list.segments.size) { synchronized(guard) { done = true; guard.notifyAll() }; break }
                    if (!added) delay((list.targetDurationS * 500L).coerceIn(1_000L, 5_000L))
                } catch (cancel: CancellationException) { throw cancel }
                catch (error: Exception) {
                    failures++
                    val expired = error is LiveHttpException && error.status in setOf(403, 404, 410)
                    if (failures > 6 || (expired && renew == null)) { synchronized(guard) { failure = error; guard.notifyAll() }; break }
                    if (expired) runCatching { playlist = renew!!.invoke() }.onFailure { if (it is CancellationException) throw it }
                    delay(minOf(500L shl failures, 8_000L))
                }
            }
        }
    }

    private fun append(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        synchronized(guard) {
            chunks.addLast(available to bytes)
            available += bytes.size
            // Keep what the decoder may still look back at (its probe reads the start, then a little behind).
            while (chunks.size > 1 && available - base > windowBytes && chunks.first().let { it.first + it.second.size } < readThrough - 1_048_576) {
                val dropped = chunks.removeFirst(); base = dropped.first + dropped.second.size
            }
            guard.notifyAll()
        }
    }

    override fun length(): Long = if (done) available else -1
    override fun readAt(position: Long, target: ByteArray, offset: Int, count: Int): Int = synchronized(guard) {
        require(position >= 0 && offset >= 0 && count >= 0 && offset + count <= target.size)
        if (count == 0) return@synchronized 0
        val deadline = System.nanoTime() + stallMs * 1_000_000L
        while (position >= available && !done && !closed && failure == null) {
            if (System.nanoTime() >= deadline) throw IOException("Live audio stalled")
            guard.wait(200)
        }
        check(!closed) { "Live source closed" }
        if (position >= available) { failure?.let { throw IOException("Live audio stopped", it) }; return@synchronized -1 }
        if (position < base) throw IOException("Live audio fell out of its window")
        var written = 0
        for ((start, bytes) in chunks) {
            val end = start + bytes.size
            if (end <= position + written) continue
            if (start > position + written) break
            val from = (position + written - start).toInt()
            val n = minOf(bytes.size - from, count - written)
            System.arraycopy(bytes, from, target, offset + written, n)
            written += n
            if (written == count) break
        }
        readThrough = maxOf(readThrough, position + written)
        written
    }

    override fun close() {
        synchronized(guard) { closed = true; guard.notifyAll() }
        scope.cancel()
        synchronized(guard) { chunks.clear() }
    }
}
