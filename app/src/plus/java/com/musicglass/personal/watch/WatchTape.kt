package com.musicglass.personal.watch

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.UriUtil
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import com.musicglass.personal.keep.KeepFile
import com.musicglass.personal.keep.KeepPlan
import com.musicglass.personal.keep.KeepRefused
import com.musicglass.personal.keep.KeepStopped
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.KeepTrouble
import com.musicglass.personal.keep.Kept
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/*
 * A live stream as it comes, from now until it ends or the user says so. YouTube gives it in pieces of a few seconds that play
 * one after another, so what is written is a video at every moment: a break or the end of Riff costs no more than what was missed.
 */

/** Which recordings are to end now, with what they have. */
internal object Tapes { private val ending: MutableSet<String> = ConcurrentHashMap.newKeySet()
    fun begin(id: String) { ending -= id }
    fun finish(id: String) { ending += id }
    fun ends(id: String) = id in ending }
/** Android lets this work go on for six hours a day. */
internal const val TAPE_MOST_MS = 5 * 3_600_000L

/** The address of the picture and sound in one, at most [high] lines tall, or the smallest there is; null where they only come apart. */
@OptIn(UnstableApi::class)
internal fun tapeAddress(address: String, body: ByteArray, high: Int): String? = when (val list = HlsPlaylistParser().parse(Uri.parse(address), body.inputStream())) {
    is HlsMultivariantPlaylist -> { val whole = list.variants.filter { one -> val codecs = one.format.codecs.orEmpty(); "mp4a" in codecs && ("avc" in codecs || "hvc" in codecs || "hev" in codecs || "vp" in codecs) && (one.audioGroupId == null || list.audios.none { it.groupId == one.audioGroupId && it.url != null }) }
        (whole.filter { it.format.height <= high }.maxByOrNull { it.format.height * 10_000_000L + it.format.bitrate } ?: whole.minByOrNull { it.format.height })?.url?.toString() }
    is HlsMediaPlaylist -> address
    else -> null }

/**
 * The pieces of [address] in their order, beginning a few seconds before now. [read] fetches and throws [IOException] when it cannot.
 * A piece that will not come is left out. It ends when the stream does, when [ends] says so, or after [mostMs]; what was
 * recorded meanwhile is told to [onTime].
 */
@OptIn(UnstableApi::class)
internal fun tape(address: String, read: (String) -> ByteArray, ends: () -> Boolean, mostMs: Long = TAPE_MOST_MS, onTime: (Long) -> Unit = {}, rest: suspend (Long) -> Unit = { delay(it) }): Flow<ByteArray> = flow {
    var next = -1L; var head: String? = null; var broken = 0; var longMs = 0L
    while (!ends() && longMs < mostMs) {
        val list = try { HlsPlaylistParser().parse(Uri.parse(address), read(address).inputStream()) as? HlsMediaPlaylist ?: throw IOException("No list of pieces") }
            catch (e: IOException) { if (++broken >= BREAKS) throw e; rest(REST_MS * broken); continue }
        broken = 0; if (next < 0) next = list.mediaSequence + (list.segments.size - BEHIND).coerceAtLeast(0)
        list.segments.forEachIndexed { i, piece -> val number = list.mediaSequence + i; if (number < next || ends()) return@forEachIndexed
            val first = piece.initializationSegment?.url; if (first != null && first != head) { emit(read(UriUtil.resolve(list.baseUri, first))); head = first }
            var bytes: ByteArray? = null; for (turn in 1..PIECE_TRIES) { try { bytes = read(UriUtil.resolve(list.baseUri, piece.url)); break } catch (_: IOException) { if (turn < PIECE_TRIES) rest(REST_MS) } }
            if (bytes != null) { emit(bytes); longMs += piece.durationUs / 1000; onTime(longMs) }; next = number + 1 }
        if (list.hasEndTag) return@flow
        var left = (list.targetDurationUs / 2_000).coerceIn(1_000L, 5_000L); while (left > 0 && !ends()) { rest(minOf(left, STEP_MS)); left -= STEP_MS }
    }
}.flowOn(Dispatchers.IO)
private const val BREAKS = 12; private const val REST_MS = 1_000L; private const val BEHIND = 3; private const val PIECE_TRIES = 3; private const val STEP_MS = 500L

/** Where the stream [kept] is; when it is over by now, or was told to end, what is there already is all of it. */
internal suspend fun tapePlan(context: Context, http: OkHttpClient, kept: Kept): KeepPlan { val store = KeepStore.get(context); val id = kept.media.removePrefix("yt:"); val provider = WatchAccounts.get(context).provider
    val had = withContext(Dispatchers.IO) { File(store.folder(kept.id), "${KeepStore.MEDIA}.part").length() }; val before = if (had > 0) kept.seconds * 1000L else 0L; val picture = KeepFile(KeepStore.PICTURE, "https://i.ytimg.com/vi/$id/hqdefault.jpg", needed = false)
    fun only(what: Flow<ByteArray>) = KeepPlan(listOf(picture, KeepFile(KeepStore.MEDIA, "", pour = { what }, grows = true))) { provider.invalidateStream(id) }
    if (had > 0 && Tapes.ends(kept.id)) return only(emptyFlow())
    val stream = provider.resolve(id, video = true, maxVideoHeight = kept.high).getOrElse { if (had > 0) return only(emptyFlow()); throw KeepRefused(it) }
    if (stream.mimeType?.contains("mpegurl", true) != true) { if (had > 0) return only(emptyFlow()); throw KeepStopped(KeepTrouble.Over) }
    fun read(address: String): ByteArray = http.newCall(Request.Builder().url(address).apply { stream.headers.forEach { (name, value) -> header(name, value) } }.build()).execute().use { if (!it.isSuccessful) throw IOException("Refused ${it.code}"); it.body.bytes() }
    val address = withContext(Dispatchers.IO) { tapeAddress(stream.url, read(stream.url), kept.high) } ?: throw KeepStopped(KeepTrouble.Over)
    return only(tape(address, ::read, { Tapes.ends(kept.id) }, (TAPE_MOST_MS - before).coerceAtLeast(0L), onTime = { long -> store.change(kept.id, keep = false) { it.copy(seconds = ((before + long) / 1000).toInt()) } })) }
