package com.musicglass.personal.jellyfin

import android.content.Context
import com.musicglass.personal.LyricLine
import com.musicglass.personal.LyricsDocument
import com.musicglass.personal.historyEnabled
import com.musicglass.personal.watch.PartKind
import com.musicglass.personal.watch.VideoPart
import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.list
import com.musicglass.personal.watch.string
import java.util.concurrent.Executors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What a server is told of a song or a film: that it began, how far it is, and where it was left. */
internal class JellyfinReport(private val send: (JellyfinId, What, placeMs: Long, paused: Boolean) -> Unit) {
    enum class What(val path: String) { Began("/Sessions/Playing"), Goes("/Sessions/Playing/Progress"), Over("/Sessions/Playing/Stopped") }
    private var id: JellyfinId? = null; private var began = false; private var place = 0L; private var paused = false; private var told = 0L

    /** Every few seconds: what the player holds now. [now] is any steady clock. A song that only waits in the player was not begun. */
    fun tick(mediaId: String?, placeMs: Long, playing: Boolean, now: Long) {
        val to = mediaId?.let(JellyfinId::of)
        if (to != id) { val left = id; if (left != null && began) send(left, What.Over, place, true); id = to; began = false }
        if (to == null) return
        if (!began) { if (playing) { began = true; place = placeMs; paused = false; told = now; send(to, What.Began, placeMs, false) }; return }
        place = placeMs
        if (paused == playing || playing && now - told >= EVERY_MS) { paused = !playing; told = now; send(to, What.Goes, placeMs, paused) }
    }

    companion object {
        const val EVERY_MS = 10_000L
        private val teller by lazy { Executors.newSingleThreadExecutor { Thread(it, "jellyfin-report").apply { isDaemon = true } } }
        /** What the server calls each thing it converts or sends live just now, by its id here. */
        val sessions = java.util.concurrent.ConcurrentHashMap<String, JellyfinSession>()
        @Volatile private var shared: JellyfinReport? = null
        /** The player's own, on its thread; what is said to the server goes out on another, and a server that does not listen is not asked again. */
        fun tell(context: Context, mediaId: String?, placeMs: Long, playing: Boolean, now: Long) {
            if (shared == null && mediaId?.let(JellyfinId::of) == null) return
            val app = context.applicationContext
            (shared ?: JellyfinReport { id, what, at, paused -> if (historyEnabled(app)) teller.execute { say(app, id, what, at, paused) } }.also { shared = it }).tick(mediaId, placeMs, playing, now)
        }
        private fun say(context: Context, id: JellyfinId, what: What, placeMs: Long, paused: Boolean) { val account = JellyfinAccounts.get(context).all.firstOrNull { it.key == id.server } ?: return
            val api = JellyfinAccounts.api(context); val token = account.token ?: return
            val known = try { api.call(account.server.url, what.path, said(id.item, placeMs, paused, sessions[id.toString()]), token); true } catch (_: JellyfinException) { false }
            // A kept film also remembers it here, and tells the server later when it was out of reach.
            if (what != What.Began) notePlace(context, id.toString(), placeMs, known); if (known) sendPlaces(context, api, account)
            if (what == What.Over) sessions.remove(id.toString()) }
        internal fun said(item: String, placeMs: Long, paused: Boolean, session: JellyfinSession? = null) = buildJsonObject { put("ItemId", item); put("PositionTicks", placeMs.coerceAtLeast(0) * JellyfinMusic.TICKS_A_MS); put("IsPaused", paused); put("CanSeek", true); put("PlayMethod", if (session?.play == null) "DirectPlay" else "Transcode"); session?.play?.let { put("PlaySessionId", it) }; session?.source?.let { put("MediaSourceId", it) }; session?.live?.let { put("LiveStreamId", it) } }
    }
}

/** The lyrics a server has of a song, with their times where it has them; null when it has none or does not answer. Blocks. */
internal fun jellyfinLyrics(context: Context, mediaId: String, durationMs: Long): LyricsDocument? { val id = JellyfinId.of(mediaId) ?: return null; keptLyrics(context, mediaId, durationMs)?.let { return it }
    val account = JellyfinAccounts.get(context).all.firstOrNull { it.key == id.server && it.token != null } ?: return null
    return try { JellyfinMusic(JellyfinAccounts.api(context), account).lyrics(id.item, durationMs) } catch (_: JellyfinException) { null } }
/** Lyrics as a server writes them. */
internal fun lyricsIn(all: JsonElement?, durationMs: Long) = lyricsOf(all["Lyrics"].list.map { it["Text"].string.orEmpty() to it["Start"].string?.toLongOrNull()?.div(JellyfinMusic.TICKS_A_MS) }, durationMs)
internal fun lyricsIn(text: String, durationMs: Long) = try { lyricsIn(Json.parseToJsonElement(text), durationMs) } catch (_: kotlinx.serialization.SerializationException) { null }
internal fun lyricsOf(all: List<Pair<String, Long?>>, durationMs: Long): LyricsDocument? {
    val lines = all.filter { it.first.isNotBlank() }; if (lines.isEmpty()) return null
    val timed = lines.all { it.second != null }; val sorted = if (timed) lines.sortedBy { it.second } else lines
    return LyricsDocument("Jellyfin", "", sorted.mapIndexed { at, (text, start) -> if (!timed) LyricLine(-1, -1, text.trim()) else LyricLine(start!!, sorted.getOrNull(at + 1)?.second ?: maxOf(durationMs, start + 1), text.trim()) })
}

/** The parts of a film or an episode the server marks, as those viewers mark on YouTube. */
internal fun partKind(type: String?): PartKind? = when (type) { "Intro" -> PartKind.Intro; "Outro" -> PartKind.Credits; "Recap", "Preview" -> PartKind.Recap; "Commercial" -> PartKind.Sponsor; else -> null }
