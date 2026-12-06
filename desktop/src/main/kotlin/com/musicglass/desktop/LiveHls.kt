package com.musicglass.desktop

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpRequest
import java.security.MessageDigest
import java.time.Duration
import java.util.Properties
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
 * One playable choice from a live master playlist. [audioOnly] is true for an audio rendition and for a variant whose
 * codecs are all AAC; [rendition] marks the separate `#EXT-X-MEDIA` rows, which the older picker always preferred.
 */
internal data class LivePlaylistChoice(
    val uri: URI,
    val codecs: String,
    val bandwidth: Long,
    val audioOnly: Boolean,
    val rendition: Boolean = false,
)

/** Every playable choice in a live master playlist: audio renditions first, then the variant ladder. */
internal fun livePlaylistChoices(base: URI, text: String): List<LivePlaylistChoice> {
    val lines = text.lines().map { it.trim() }
    require(lines.firstOrNull()?.startsWith("#EXTM3U") == true) { "Not an HLS playlist" }
    if (lines.any { it.startsWith("#EXTINF") }) return listOf(LivePlaylistChoice(base, "", 0, audioOnly = false))
    val renditions = lines.filter { it.startsWith("#EXT-X-MEDIA:") }.map(::attributes)
        .filter { it["TYPE"] == "AUDIO" && !it["URI"].isNullOrBlank() }
        .sortedByDescending { it["DEFAULT"] == "YES" }
        .map { LivePlaylistChoice(base.resolve(it.getValue("URI")), "mp4a", it["BANDWIDTH"]?.toLongOrNull() ?: 0, audioOnly = true, rendition = true) }
    data class Variant(val uri: URI, val bandwidth: Long, val codecs: String)
    val variants = lines.mapIndexedNotNull { index, line ->
        if (!line.startsWith("#EXT-X-STREAM-INF:")) return@mapIndexedNotNull null
        val target = lines.drop(index + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@mapIndexedNotNull null
        val a = attributes(line)
        Variant(base.resolve(target), a["BANDWIDTH"]?.toLongOrNull() ?: Long.MAX_VALUE, a["CODECS"].orEmpty())
    }
    require(renditions.isNotEmpty() || variants.isNotEmpty()) { "The live manifest lists no streams" }
    val variantChoices = variants.map { variant ->
        val audio = variant.codecs.isNotEmpty() && variant.codecs.split(',').all { it.trim().startsWith("mp4a") }
        LivePlaylistChoice(variant.uri, variant.codecs, variant.bandwidth, audioOnly = audio)
    }
    return renditions + variantChoices
}

/**
 * The live station's sound, ordered for the account and the refusal memory (0.50.0 Phase 1.4):
 * - signed in: audio-only first (a rendition, then an all-AAC variant), preferring AAC-LC, then the lowest bandwidth.
 *   With Data Saver, the smallest choice wins as before.
 * - signed in after an audio-only HTTP 403 was remembered: every audio-only choice is dropped and the cheapest muxed
 *   variant is tried instead. If the manifest has nothing but audio-only choices, the original order stands (there is
 *   no muxed fallback to take).
 * - signed out: the lowest-overhead playable choice, i.e. the smallest variant that carries AAC, with renditions first.
 */
internal fun chooseLivePlaylist(
    choices: List<LivePlaylistChoice>,
    signedOut: Boolean,
    audioOnlyRefused: Boolean,
    saveData: Boolean,
): List<LivePlaylistChoice> {
    require(choices.isNotEmpty()) { "The live manifest lists no streams" }
    val renditions = choices.filter { it.rendition }
    val variants = choices.filterNot { it.rendition }
    val withAudio = variants.filter { it.codecs.isEmpty() || it.codecs.contains("mp4a") }.ifEmpty { variants }
    val audioOnly = withAudio.filter { it.audioOnly }
    val candidates = audioOnly.ifEmpty { withAudio }
    fun byBandwidth(values: List<LivePlaylistChoice>) = values.sortedBy { it.bandwidth }
    fun qualityOrder(values: List<LivePlaylistChoice>): List<LivePlaylistChoice> {
        val lc = byBandwidth(values.filter { it.codecs.contains("mp4a.40.2") })
        val rest = byBandwidth(values.filterNot { it.codecs.contains("mp4a.40.2") })
        return lc + rest
    }
    if (signedOut) return renditions + byBandwidth(withAudio)
    if (audioOnlyRefused) {
        val withoutAudioOnly = (renditions + withAudio).filterNot { it.audioOnly }
        if (withoutAudioOnly.isNotEmpty()) return byBandwidth(withoutAudioOnly)
    }
    if (saveData) return renditions + byBandwidth(candidates)
    return renditions + qualityOrder(candidates)
}

/**
 * The playlist to follow. The ordering rules are those of [chooseLivePlaylist]; this keeps the single-choice form the
 * 0.40/0.45 player used (audio-only and AAC-LC preferred, or the smallest choice with [saveData]).
 */
internal fun pickLiveAudioPlaylist(base: URI, text: String, saveData: Boolean = false, signedOut: Boolean = false): URI {
    val lines = text.lines().map { it.trim() }
    require(lines.firstOrNull()?.startsWith("#EXTM3U") == true) { "Not an HLS playlist" }
    if (lines.any { it.startsWith("#EXTINF") }) return base
    return chooseLivePlaylist(livePlaylistChoices(base, text), signedOut, audioOnlyRefused = false, saveData = saveData).first().uri
}

internal data class LiveMediaPlaylist(
    val targetDurationS: Int,
    val mediaSequence: Long,
    val segments: List<URI>,
    val ended: Boolean,
    val initSegment: URI?,
    /** Each segment's `#EXTINF` duration, aligned with [segments]; empty for playlists that gave none. */
    val durationsS: List<Double> = emptyList(),
)

/** How long segment [index] lasts: its own `#EXTINF`, or the playlist's target duration when it gave none. */
internal fun LiveMediaPlaylist.durationMsOf(index: Int): Long =
    ((durationsS.getOrNull(index) ?: targetDurationS.toDouble()) * 1000.0).toLong().coerceAtLeast(0L)

/** The DVR window the playlist currently lists, in milliseconds. */
internal fun LiveMediaPlaylist.windowMs(): Long =
    if (segments.isEmpty()) 0L else segments.indices.sumOf { durationMsOf(it) }

internal fun parseLiveMediaPlaylist(base: URI, text: String): LiveMediaPlaylist {
    val lines = text.lines().map { it.trim() }
    require(lines.firstOrNull()?.startsWith("#EXTM3U") == true) { "Not an HLS playlist" }
    var target = 5; var sequence = 0L; var ended = false; var init: URI? = null
    val segments = mutableListOf<URI>(); val durations = mutableListOf<Double>(); var expectSegment = false; var pending = 0.0
    for (line in lines) when {
        line.startsWith("#EXT-X-TARGETDURATION:") -> target = line.substringAfter(':').trim().toIntOrNull()?.coerceIn(1, 60) ?: 5
        line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
        line.startsWith("#EXT-X-ENDLIST") -> ended = true
        line.startsWith("#EXT-X-MAP:") -> init = attributes(line)["URI"]?.let(base::resolve)
        line.startsWith("#EXTINF") -> { pending = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0; expectSegment = true }
        line.isNotEmpty() && !line.startsWith("#") && expectSegment -> { segments += base.resolve(line); durations += pending; expectSegment = false }
    }
    return LiveMediaPlaylist(target, sequence, segments, ended, init, durations)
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
 *
 * 0.50.0 Phase 1.4: playback starts at the live edge, not at the first segment a playlist lists. The newest
 * [LIVE_EDGE_SEGMENTS] segments (the live target window) are the starting point; the DVR window the playlist currently
 * lists is [dvrWindowMs], [behindLiveMs] says how far the read position trails the newest segment, and [seekToLive]
 * jumps a decoder that fell behind straight back to the edge. [initialText] lets the caller hand over the playlist it
 * already fetched while validating a variant, so starting a station costs one request, not two.
 */
internal class LiveHlsByteSource(
    private var playlist: URI,
    private val fetch: (URI, Long) -> ByteArray,
    private val renew: (suspend () -> URI)? = null,
    private val windowBytes: Int = 16 * 1024 * 1024,
    private val stallMs: Long = 30_000,
    initialText: String? = null,
    /** Told the current media playlist when a request answers 403, so an audio-only choice can be remembered. */
    private val onRefused: (suspend (URI) -> Unit)? = null,
) : CachedByteSource(0L) {
    /** One appended segment's byte range on the media timeline, in milliseconds. */
    private class Slice(val startByte: Long, val endByte: Long, val startMs: Long, val endMs: Long)

    private val guard = java.lang.Object()
    private val chunks = ArrayDeque<Pair<Long, ByteArray>>()
    private val slices = ArrayDeque<Slice>()
    private var base = 0L
    /** Media clock at the end of the newest appended (or skipped) segment. Guarded by [guard]. */
    private var edgeMs = 0L
    /** Logical position 0 maps to this absolute byte: 0 until [seekToLive] rebases a fresh decoder onto the edge. */
    private var origin = 0L
    @Volatile private var available = 0L
    @Volatile private var readThrough = 0L
    @Volatile private var done = false
    @Volatile private var closed = false
    @Volatile private var failure: Throwable? = null
    /** The playlist's currently listed DVR window (how far back seeking can go), in milliseconds. */
    @Volatile var dvrWindowMs = 0L; private set
    /** How far the read position trails the newest segment appended, in milliseconds. */
    @Volatile var behindLiveMs = 0L; private set
    /** The byte just past the newest appended segment, in the current (possibly rebased) numbering. */
    val liveEdgeOffset: Long get() = synchronized(guard) { available - origin }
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
            var pendingText = initialText
            while (isActive && !closed) {
                try {
                    val text = pendingText ?: fetch(playlist, 2L * 1024 * 1024).toString(Charsets.UTF_8)
                    pendingText = null
                    val list = parseLiveMediaPlaylist(playlist, text)
                    val window = list.windowMs()
                    synchronized(guard) { dvrWindowMs = window }
                    if (next < 0) next = maxOf(list.mediaSequence, list.mediaSequence + list.segments.size - LIVE_EDGE_SEGMENTS)
                    if (next < list.mediaSequence) {
                        val skipped = list.mediaSequence - next
                        segmentsSkipped += skipped
                        // The skipped window still moved the station forward; the clock behind live must see that.
                        advanceMedia(skipped * list.targetDurationS * 1000L)
                        next = list.mediaSequence
                    }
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
                        append(out.toByteArray(), list.durationMsOf(index))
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
                    if (error is LiveHttpException && error.status == 403) {
                        // 0.50.0 Phase 1.4: a sound-only choice that refuses mid-stream is remembered the same way as
                        // one refused at its playlist. The callback holds only digests and cannot fail the station.
                        try { onRefused?.invoke(playlist) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) {}
                    }
                    if (failures > 6 || (expired && renew == null)) { synchronized(guard) { failure = error; guard.notifyAll() }; break }
                    if (expired) runCatching { playlist = renew!!.invoke() }.onFailure { if (it is CancellationException) throw it }
                    delay(minOf(500L shl failures, 8_000L))
                }
            }
        }
    }

    private fun append(bytes: ByteArray, durationMs: Long) {
        if (bytes.isEmpty()) return
        synchronized(guard) {
            val start = available
            chunks.addLast(start to bytes)
            available += bytes.size
            val startMs = edgeMs
            edgeMs = startMs + durationMs.coerceAtLeast(0L)
            slices.addLast(Slice(start, available, startMs, edgeMs))
            // Keep what the decoder may still look back at (its probe reads the start, then a little behind).
            while (chunks.size > 1 && available - base > windowBytes && chunks.first().let { it.first + it.second.size } < readThrough - 1_048_576) {
                val dropped = chunks.removeFirst(); base = dropped.first + dropped.second.size
            }
            // The clock index needs only the retained window too; a long run must not grow it without bound.
            while (slices.size > 1 && slices.first().endByte <= base) slices.removeFirst()
            updateBehindLocked()
            guard.notifyAll()
        }
    }

    /** Advances the media clock over a window the station no longer lists, without inventing any audio bytes. */
    private fun advanceMedia(milliseconds: Long) {
        if (milliseconds <= 0) return
        synchronized(guard) { edgeMs += milliseconds; updateBehindLocked(); guard.notifyAll() }
    }

    private fun positionMsLocked(bytePosition: Long): Long {
        if (slices.isEmpty()) return 0L
        for (slice in slices) {
            if (bytePosition < slice.startByte) return slice.startMs
            if (bytePosition < slice.endByte) {
                val span = slice.endByte - slice.startByte
                if (span <= 0) return slice.startMs
                return slice.startMs + (bytePosition - slice.startByte) * (slice.endMs - slice.startMs) / span
            }
        }
        return edgeMs
    }

    private fun updateBehindLocked() { behindLiveMs = (edgeMs - positionMsLocked(readThrough)).coerceAtLeast(0L) }

    /**
     * 0.50.0 Phase 1.4 / `AudioCommand.SeekToLive`: drops the audio before the live edge and rebases the source so a
     * fresh decoder reading from position 0 starts exactly at the newest buffered segment. Returns that new starting
     * position (0), or 0 when nothing has been buffered yet. A player that is already at or past the newest segment is
     * kept there, so a redundant request never rewinds.
     */
    fun seekToLive(): Long = synchronized(guard) {
        check(!closed) { "Live source closed" }
        val newest = slices.lastOrNull() ?: return@synchronized 0L
        val position = maxOf(newest.startByte, readThrough)
        while (chunks.isNotEmpty()) {
            val head = chunks.first()
            if (head.first + head.second.size > position) break
            chunks.removeFirst()
            base = head.first + head.second.size
        }
        if (position > base) base = position
        while (slices.size > 1 && slices.first().endByte <= base) slices.removeFirst()
        readThrough = maxOf(readThrough, position)
        // A decoder reopened after the jump reads from 0; it must land on the live edge, not on the old numbering.
        origin = position
        updateBehindLocked()
        0L
    }

    override fun length(): Long = synchronized(guard) { if (done) available - origin else -1 }
    override fun readAt(position: Long, target: ByteArray, offset: Int, count: Int): Int = synchronized(guard) {
        require(position >= 0 && offset >= 0 && count >= 0 && offset + count <= target.size)
        if (count == 0) return@synchronized 0
        val at = position + origin
        val deadline = System.nanoTime() + stallMs * 1_000_000L
        while (at >= available && !done && !closed && failure == null) {
            if (System.nanoTime() >= deadline) throw IOException("Live audio stalled")
            guard.wait(200)
        }
        check(!closed) { "Live source closed" }
        if (at >= available) { failure?.let { throw IOException("Live audio stopped", it) }; return@synchronized -1 }
        if (at < base) throw IOException("Live audio fell out of its window")
        var written = 0
        for ((start, bytes) in chunks) {
            val end = start + bytes.size
            if (end <= at + written) continue
            if (start > at + written) break
            val from = (at + written - start).toInt()
            val n = minOf(bytes.size - from, count - written)
            System.arraycopy(bytes, from, target, offset + written, n)
            written += n
            if (written == count) break
        }
        readThrough = maxOf(readThrough, at + written)
        updateBehindLocked()
        written
    }

    override fun close() {
        synchronized(guard) { closed = true; guard.notifyAll() }
        scope.cancel()
        synchronized(guard) { chunks.clear(); slices.clear() }
    }
}

/** How many trailing playlist segments make the live target window a station starts on. */
internal const val LIVE_EDGE_SEGMENTS = 3
/** An audio-only live variant that answered HTTP 403 is not tried again for seven days. */
internal const val LIVE_AUDIO_ONLY_REFUSAL_MS = 7L * 24 * 60 * 60 * 1000

/**
 * 0.50.0 Phase 1.4: remembers an audio-only live variant's HTTP 403 for seven days, per account scope and station, so a
 * signed-in station goes straight to its muxed or lowest-overhead fallback instead of asking the refused variant again
 * on every start. The file holds only a SHA-256 digest and a timestamp: never a station title, address, token or cookie.
 * A missing or unwritable file only means the refusal is remembered for this process; it never fails a station.
 */
internal class LiveAudioRefusals(
    private val file: File?,
    private val now: () -> Long = System::currentTimeMillis,
    private val retentionMs: Long = LIVE_AUDIO_ONLY_REFUSAL_MS,
) {
    private val refused = object : LinkedHashMap<String, Long>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>) = size > MAXIMUM_ENTRIES
    }
    init { load() }

    @Synchronized fun refused(scope: String, station: String): Boolean {
        val key = key(scope, station)
        val at = refused[key] ?: return false
        if (!fresh(at)) { refused.remove(key); save(); return false }
        return true
    }

    @Synchronized fun record(scope: String, station: String) {
        refused[key(scope, station)] = now()
        save()
    }

    @Synchronized internal fun clearForTest() { refused.clear(); save() }
    @Synchronized internal fun sizeForTest() = refused.size

    /** A clock that moved backwards cannot keep a refusal alive; an expired one is not refused. */
    private fun fresh(at: Long): Boolean {
        val age = now() - at
        return age >= 0 && age < retentionMs
    }

    private fun key(scope: String, station: String): String = MessageDigest.getInstance("SHA-256")
        .digest("live-audio-only-refusal-v1\n$scope\n$station".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private fun load() {
        val source = file ?: return
        runCatching {
            if (!source.isFile) return@runCatching
            val values = Properties().apply { source.inputStream().use { load(it) } }
            for (name in values.stringPropertyNames()) {
                if (!name.startsWith(PREFIX)) continue
                val at = values.getProperty(name)?.toLongOrNull() ?: continue
                if (fresh(at)) refused[name.removePrefix(PREFIX)] = at
            }
        }
    }

    private fun save() {
        val destination = file ?: return
        runCatching {
            val values = Properties()
            for ((digest, at) in refused) if (fresh(at)) values.setProperty(PREFIX + digest, at.toString())
            if (values.isEmpty()) { destination.delete(); return@runCatching }
            destination.parentFile?.mkdirs()
            val temporary = File(destination.parentFile, destination.name + ".tmp")
            temporary.outputStream().use { values.store(it, "Live audio-only refusals by digest; no addresses or credentials") }
            java.nio.file.Files.move(temporary.toPath(), destination.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        }.onFailure { destination.parentFile?.let { parent -> File(parent, destination.name + ".tmp").delete() } }
    }

    private companion object {
        const val MAXIMUM_ENTRIES = 256
        const val PREFIX = "refused."
    }
}
