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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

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

/**
 * Port of the phone's solveWithPlayers (9cdbfe44, 5 December 2026): asks [players] one after the other until one's answer
 * solves the challenge. The page and the embedded page can name different players, and one whose challenge is not solved
 * is not the last word. One that cannot be fetched is passed over; when none could, its failure counts.
 */
internal suspend fun solveWithPlayers(players: List<suspend () -> String>, solve: suspend (String) -> String?): String? {
    var failed: Exception? = null; var asked = false
    for (player in players) {
        val url = try { player() } catch (e: IllegalStateException) { if (e is kotlinx.coroutines.CancellationException) throw e; failed = e; continue }
        asked = true; solve(url)?.let { return it }
    }
    if (!asked) failed?.let { throw it }
    return null
}

/** What YouTube said when asked for a live station: its playlist when it is on air, else why it gave none. */
internal class LiveAnswer(val manifest: String?, val status: String, val reason: String)
internal fun liveAnswer(body: String): LiveAnswer {
    val root = Json.parseToJsonElement(body) as? JsonObject
    fun JsonObject?.text(key: String) = (this?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    val playability = root?.get("playabilityStatus") as? JsonObject
    return LiveAnswer((root?.get("streamingData") as? JsonObject).text("hlsManifestUrl").ifBlank { null },
        playability.text("status"), playability.text("reason"))
}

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
    // A rendition does not say how it is encoded; the pictures that use its group do.
    val groupCodecs = lines.filter { it.startsWith("#EXT-X-STREAM-INF:") }.map(::attributes).mapNotNull { variant ->
        val sound = variant["CODECS"].orEmpty().split(',').map { it.trim() }.firstOrNull { it.startsWith("mp4a") } ?: return@mapNotNull null
        variant["AUDIO"]?.let { it to sound }
    }.toMap()
    val renditions = lines.filter { it.startsWith("#EXT-X-MEDIA:") }.map(::attributes)
        .filter { it["TYPE"] == "AUDIO" && !it["URI"].isNullOrBlank() }
        .sortedByDescending { it["DEFAULT"] == "YES" }
        .map { LivePlaylistChoice(base.resolve(it.getValue("URI")), groupCodecs[it["GROUP-ID"]] ?: "mp4a", it["BANDWIDTH"]?.toLongOrNull() ?: 0, audioOnly = true, rendition = true) }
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
    // YouTube marks both its sound-only streams as the default: about 128 kbps AAC-LC, and about 48 kbps for Data Saver.
    val renditions = choices.filter { it.rendition }.sortedByDescending { it.codecs.contains("mp4a.40.2") != saveData }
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

/**
 * Owner, 9 December 2026: the variant whose picture a live room shows. The tallest with a video codec that is no taller
 * than [maxHeight]; the smallest with a picture when every one is taller. Null when the station lists no picture.
 */
internal fun pickLiveVideoPlaylist(base: URI, text: String, maxHeight: Int): URI? {
    val lines = text.lines().map { it.trim() }
    require(lines.firstOrNull()?.startsWith("#EXTM3U") == true) { "Not an HLS playlist" }
    if (lines.any { it.startsWith("#EXTINF") }) return base
    data class Picture(val uri: URI, val height: Int, val bandwidth: Long)
    val pictures = lines.mapIndexedNotNull { index, line ->
        if (!line.startsWith("#EXT-X-STREAM-INF:")) return@mapIndexedNotNull null
        val a = attributes(line)
        val codecs = a["CODECS"].orEmpty()
        val height = a["RESOLUTION"]?.substringAfter('x', "")?.toIntOrNull() ?: return@mapIndexedNotNull null
        if (codecs.isNotEmpty() && !codecs.contains("avc1") && !codecs.contains("hvc1") && !codecs.contains("hev1")) return@mapIndexedNotNull null
        val target = lines.drop(index + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@mapIndexedNotNull null
        Picture(base.resolve(target), height, a["BANDWIDTH"]?.toLongOrNull() ?: Long.MAX_VALUE)
    }
    if (pictures.isEmpty()) return null
    val fitting = pictures.filter { it.height <= maxHeight }
    return (fitting.maxWithOrNull(compareBy<Picture>({ it.height }, { -it.bandwidth })) ?: pictures.minBy { it.height }).uri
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
 *
 * 28 December 2026: YouTube's sound-only live streams are "packed audio" instead (RFC 8216, 3.4): each segment is one
 * ID3 tag holding its time stamp, then the ADTS frames themselves. Read as MPEG-TS they gave no sound at all.
 */
internal class TsAudioDemuxer {
    private var pmtPid = -1
    private var audioPid = -1
    private val carry = ByteArrayOutputStream()
    private val pes = ByteArrayOutputStream()

    /** Feeds one segment's bytes; ADTS bytes go to [out]. A segment ends on a packet boundary, so its PES is flushed. */
    fun segment(data: ByteArray, out: ByteArrayOutputStream) {
        val packed = packedAudioStart(data)
        if (packed >= 0) { out.write(data, packed, data.size - packed); return }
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

    /** Where the ADTS frames of a packed audio segment start, past its ID3 tags; -1 for anything else. */
    private fun packedAudioStart(b: ByteArray): Int {
        var at = 0
        while (at + 10 <= b.size && b[at] == 'I'.code.toByte() && b[at + 1] == 'D'.code.toByte() && b[at + 2] == '3'.code.toByte()) {
            val size = (6..9).fold(0) { sum, i -> (sum shl 7) or (b[at + i].toInt() and 0x7F) }
            at += 10 + size + if (b[at + 5].toInt() and 0x10 != 0) 10 else 0
        }
        return if (at + 2 <= b.size && (b[at].toInt() and 0xFF) == 0xFF && (b[at + 1].toInt() and 0xF6) == 0xF0) at else -1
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

/**
 * A live station's picture: its finished segments, newest last, and whether they are fragmented MP4 (else MPEG-TS).
 * Only the newest few are kept: a picture that falls behind skips ahead rather than lagging the sound.
 */
internal class LivePicture(val fragmented: Boolean) : AutoCloseable {
    val segments = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
    @Volatile internal var source: CachedByteSource? = null

    fun add(segment: ByteArray) {
        segments.offer(segment)
        while (segments.size > KEPT_SEGMENTS) segments.poll()
    }

    override fun close() { source?.close(); segments.clear() }

    private companion object { const val KEPT_SEGMENTS = 3 }
}

/**
 * Owner, 9 December 2026: a live picture's MPEG-TS with only its video left. YouTube's live segments also carry the
 * sound and a timed-metadata (ID3) stream that speaks rarely; Media Foundation's MPEG-TS source does not open until it
 * has met every stream its program table lists, so it read on for as long as the station ran. The program table is
 * rewritten to list the video alone (its CRC made again), and the other streams' packets are left out.
 *
 * Every clock in each segment (PCR, PTS, DTS) is also moved to start a second after zero. A live stream's clock stands
 * at however long the station has been on air (52,703 s in the 9 December probe), and Media Foundation gives no frame
 * from an MPEG-TS stream whose clock starts far from zero: not at 52,703 s, and not even at 6 s (the second segment of
 * a stream rebased once). Each segment opens on its own, so each is rebased on its own; [LiveSegmentStream] joins
 * their frame times again.
 *
 * YouTube's live segments carry no PCR at all (the program table names PID 0x1FFF). Media Foundation needs one, so the
 * table names a PCR PID of its own, and a PCR-only packet, a little before each frame's decode time, goes ahead of it.
 */
internal class TsVideoOnly {
    /** The 90 kHz tick subtracted from every clock; fixed by the first clock seen. */
    private var shift = -1L
    private var pmtPid = -1
    private var pcrPid = -1
    private var videoPid = -1
    /** True when the stream has no PCR of its own and one is made from the video's decode times. */
    private var makeClock = false
    private var clockStarted = false
    private val dropped = HashSet<Int>()

    /** Writes one whole segment, filtered and rebased, to [out]; a partial packet at its end is left out. */
    fun segment(bytes: ByteArray, out: ByteArrayOutputStream) {
        shift = -1L
        clockStarted = false
        var at = 0
        while (at < bytes.size && bytes[at] != SYNC) at++
        while (at + PACKET <= bytes.size) {
            if (bytes[at] != SYNC) { at++; while (at < bytes.size && bytes[at] != SYNC) at++; continue }
            packet(bytes.copyOfRange(at, at + PACKET), out)
            at += PACKET
        }
    }

    private fun packet(b: ByteArray, out: ByteArrayOutputStream) {
        val start = b[1].toInt() and 0x40 != 0
        val pid = ((b[1].toInt() and 0x1F) shl 8) or (b[2].toInt() and 0xFF)
        val control = (b[3].toInt() shr 4) and 3
        var offset = 4
        if (control == 3) offset += 1 + (b[4].toInt() and 0xFF)
        if (pid == 0 && start && (control and 1) != 0 && offset < PACKET) programs(b, offset)
        if (pid == pmtPid && pmtPid >= 0 && start && (control and 1) != 0 && offset < PACKET) { out.write(videoTable(b, offset) ?: b); return }
        if (pid in dropped && pid != pcrPid) return
        val decodeAt = rebase(b, control, start, offset)
        if (pid == videoPid) {
            if (makeClock && decodeAt >= 0) {
                // Media Foundation drops what comes before its clock is locked, which would be the segment's only IDR
                // frame: a short run of earlier PCRs goes ahead of the first one.
                if (!clockStarted) for (lead in CLOCK_LOCK downTo 1) out.write(clockPacket((decodeAt - CLOCK_AHEAD - lead * CLOCK_LOCK_STEP).coerceAtLeast(0L)))
                clockStarted = true
                out.write(clockPacket((decodeAt - CLOCK_AHEAD).coerceAtLeast(0L)))
            }
        }
        out.write(b)
    }

    /**
     * An adaptation-only packet on [CLOCK_PID] holding [ticks] as its PCR. It carries no payload, so its continuity
     * counter never moves. (On the video's own PID, Media Foundation took the made packets' counters as breaks and
     * dropped segments' IDR frames.)
     */
    private fun clockPacket(ticks: Long): ByteArray {
        val p = ByteArray(PACKET) { 0xFF.toByte() }
        p[0] = SYNC
        p[1] = ((CLOCK_PID shr 8) and 0x1F).toByte()
        p[2] = (CLOCK_PID and 0xFF).toByte()
        p[3] = 0x20
        p[4] = (PACKET - 5).toByte()
        p[5] = 0x10
        p[6] = (ticks shr 25).toByte(); p[7] = (ticks shr 17).toByte(); p[8] = (ticks shr 9).toByte(); p[9] = (ticks shr 1).toByte()
        p[10] = (((ticks and 1).toInt() shl 7) or 0x7E).toByte()
        p[11] = 0
        return p
    }

    private fun shifted(ticks: Long): Long {
        if (shift < 0) shift = (ticks - CLOCK_LEAD).coerceAtLeast(0L)
        return (ticks - shift) and CLOCK_MASK
    }

    /** Moves this packet's PCR and its PES header's PTS and DTS back by [shift], in place; the new DTS (else PTS) or -1. */
    private fun rebase(b: ByteArray, control: Int, start: Boolean, payload: Int): Long {
        if (control >= 2 && (b[4].toInt() and 0xFF) >= 7 && (b[5].toInt() and 0x10) != 0) {
            val base = ((b[6].toLong() and 0xFF) shl 25) or ((b[7].toLong() and 0xFF) shl 17) or ((b[8].toLong() and 0xFF) shl 9) or
                ((b[9].toLong() and 0xFF) shl 1) or ((b[10].toLong() and 0x80) shr 7)
            val moved = shifted(base)
            b[6] = (moved shr 25).toByte(); b[7] = (moved shr 17).toByte(); b[8] = (moved shr 9).toByte(); b[9] = (moved shr 1).toByte()
            b[10] = ((b[10].toInt() and 0x7F) or ((moved and 1).toInt() shl 7)).toByte()
        }
        if (!start || (control and 1) == 0 || payload + 14 > PACKET) return -1
        if (b[payload].toInt() != 0 || b[payload + 1].toInt() != 0 || b[payload + 2].toInt() != 1) return -1
        val flags = (b[payload + 7].toInt() and 0xC0) shr 6
        var decode = -1L
        if (flags and 2 != 0) decode = stamp(b, payload + 9)
        if (flags == 3 && payload + 19 <= PACKET) decode = stamp(b, payload + 14)
        return decode
    }

    private fun stamp(b: ByteArray, at: Int): Long {
        val ticks = ((b[at].toLong() and 0x0E) shl 29) or ((b[at + 1].toLong() and 0xFF) shl 22) or ((b[at + 2].toLong() and 0xFE) shl 14) or
            ((b[at + 3].toLong() and 0xFF) shl 7) or ((b[at + 4].toLong() and 0xFE) shr 1)
        val moved = shifted(ticks)
        b[at] = ((b[at].toInt() and 0xF1) or ((moved shr 29).toInt() and 0x0E)).toByte()
        b[at + 1] = (moved shr 22).toByte()
        b[at + 2] = (((moved shr 14).toInt() and 0xFE) or 1).toByte()
        b[at + 3] = (moved shr 7).toByte()
        b[at + 4] = (((moved shl 1).toInt() and 0xFE) or 1).toByte()
        return moved
    }

    private fun programs(b: ByteArray, from: Int) {
        val t = from + 1 + (b[from].toInt() and 0xFF)
        if (t + 8 > PACKET) return
        val length = ((b[t + 1].toInt() and 0x0F) shl 8) or (b[t + 2].toInt() and 0xFF)
        var e = t + 8
        val last = minOf(t + 3 + length - 4, PACKET)
        while (e + 4 <= last) {
            val program = ((b[e].toInt() and 0xFF) shl 8) or (b[e + 1].toInt() and 0xFF)
            if (program != 0) { pmtPid = ((b[e + 2].toInt() and 0x1F) shl 8) or (b[e + 3].toInt() and 0xFF); return }
            e += 4
        }
    }

    /** The packet with its program table listing only the video; null to keep it as it is (a table over two packets). */
    private fun videoTable(b: ByteArray, from: Int): ByteArray? {
        val t = from + 1 + (b[from].toInt() and 0xFF)
        if (t + 12 > PACKET || (b[t].toInt() and 0xFF) != 0x02) return null
        val length = ((b[t + 1].toInt() and 0x0F) shl 8) or (b[t + 2].toInt() and 0xFF)
        val sectionEnd = t + 3 + length
        if (sectionEnd > PACKET || length < 13) return null
        pcrPid = ((b[t + 8].toInt() and 0x1F) shl 8) or (b[t + 9].toInt() and 0xFF)
        val info = ((b[t + 10].toInt() and 0x0F) shl 8) or (b[t + 11].toInt() and 0xFF)
        var e = t + 12 + info
        val last = sectionEnd - 4
        val kept = ByteArrayOutputStream()
        dropped.clear()
        while (e + 5 <= last) {
            val type = b[e].toInt() and 0xFF
            val pid = ((b[e + 1].toInt() and 0x1F) shl 8) or (b[e + 2].toInt() and 0xFF)
            val es = ((b[e + 3].toInt() and 0x0F) shl 8) or (b[e + 4].toInt() and 0xFF)
            if (e + 5 + es > last) return null
            if (type in VIDEO_TYPES && kept.size() == 0) { kept.write(b, e, 5 + es); videoPid = pid } else dropped += pid
            e += 5 + es
        }
        if (kept.size() == 0) return null
        val head = b.copyOfRange(t, t + 12 + info)
        makeClock = pcrPid == NO_PCR
        if (makeClock) { head[8] = ((head[8].toInt() and 0xE0) or ((CLOCK_PID shr 8) and 0x1F)).toByte(); head[9] = CLOCK_PID.toByte() }
        val newLength = head.size - 3 + kept.size() + 4
        head[1] = ((head[1].toInt() and 0xF0) or ((newLength shr 8) and 0x0F)).toByte()
        head[2] = (newLength and 0xFF).toByte()
        val section = head + kept.toByteArray()
        val crc = mpegCrc32(section)
        val packet = ByteArray(PACKET) { 0xFF.toByte() }
        System.arraycopy(b, 0, packet, 0, t)
        System.arraycopy(section, 0, packet, t, section.size)
        val c = t + section.size
        packet[c] = (crc ushr 24).toByte(); packet[c + 1] = (crc ushr 16).toByte(); packet[c + 2] = (crc ushr 8).toByte(); packet[c + 3] = crc.toByte()
        return packet
    }

    private companion object {
        const val PACKET = 188
        const val SYNC: Byte = 0x47
        /** MPEG-2, H.264 and HEVC video. */
        val VIDEO_TYPES = setOf(0x02, 0x1B, 0x24)
        /** The first clock lands one second (90,000 ticks) after zero, so a DTS a little before it stays positive. */
        const val CLOCK_LEAD = 90_000L
        const val CLOCK_MASK = (1L shl 33) - 1
        /** The PID a program table names when it carries no PCR. */
        const val NO_PCR = 0x1FFF
        /** The PID of the made PCR: a PID of its own, so the video's packets and counters stay as they came. */
        const val CLOCK_PID = 0x1F00
        /** How many PCRs, [CLOCK_LOCK_STEP] apart, go ahead of a segment's first frame. */
        const val CLOCK_LOCK = 3
        const val CLOCK_LOCK_STEP = 3_000L
        /** A made PCR runs this far (0.2 s) ahead of the frame it comes before, so the frame is never late. */
        const val CLOCK_AHEAD = 18_000L
    }
}

/** The MPEG-2 section CRC: polynomial 0x04C11DB7, from all ones, not reflected, not inverted. */
internal fun mpegCrc32(bytes: ByteArray): Int {
    var crc = -1
    for (byte in bytes) {
        crc = crc xor ((byte.toInt() and 0xFF) shl 24)
        repeat(8) { crc = if (crc < 0) (crc shl 1) xor 0x04C11DB7 else crc shl 1 }
    }
    return crc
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
    /** Owner, 9 December 2026: a live picture keeps the segments whole (video and all); the sound keeps its AAC only. */
    private val raw: Boolean = false,
    /** A live picture takes each finished segment whole (with its init segment) instead of one byte stream. */
    private val onSegment: ((ByteArray) -> Unit)? = null,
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
            val video = TsVideoOnly()
            var next = -1L
            var failures = 0
            var initSent: URI? = null
            var initBytes: ByteArray? = null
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
                        while (onSegment == null && isActive && !closed && available - readThrough > windowBytes) delay(500)
                        if (closed) break
                        val bytes = fetch(segment, 16L * 1024 * 1024)
                        val out = ByteArrayOutputStream(bytes.size)
                        if (list.initSegment != null) {
                            // Fragmented MP4 segments are joined as they come, after the init segment, for the "mov" reader;
                            // a picture's segments each open on their own, so each gets the init segment.
                            if (initSent != list.initSegment || onSegment != null) {
                                val init = initBytes?.takeIf { initSent == list.initSegment } ?: fetch(list.initSegment, 2L * 1024 * 1024)
                                initBytes = init; out.write(init); initSent = list.initSegment
                            }
                            out.write(bytes)
                        } else if (raw) video.segment(bytes, out) else demuxer.segment(bytes, out)
                        val whole = onSegment
                        if (whole != null) whole(out.toByteArray()) else append(out.toByteArray(), list.durationMsOf(index))
                        segmentsFetched++
                        // Nothing Riff can read in several whole segments: say so, instead of waiting out the stall.
                        if (whole == null && available == 0L && segmentsFetched >= SILENT_SEGMENTS) {
                            synchronized(guard) { failure = IOException("This station's audio format is not supported"); guard.notifyAll() }
                            return@launch
                        }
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
/** Whole segments without any sound Riff can read before a station is given up. */
private const val SILENT_SEGMENTS = 3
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

/**
 * Owner's bug round, 10 December 2026 (RA1): a station's solved manifest address, kept for half an hour so starting it
 * again, or opening its picture after its sound, skips the two-step lookup (about six seconds). In memory only.
 */
internal class LiveManifestMemory(private val keepMs: Long = 30 * 60_000L, private val now: () -> Long = System::currentTimeMillis) {
    private val kept = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Pair<String, Map<String, String>>>>()
    fun get(id: String): Pair<String, Map<String, String>>? {
        val (at, value) = kept[id] ?: return null
        if (now() - at > keepMs) { kept.remove(id); return null }
        return value
    }
    fun put(id: String, value: Pair<String, Map<String, String>>) { if (kept.size > 64) kept.clear(); kept[id] = now() to value }
    fun forget(id: String) { kept.remove(id) }
}
