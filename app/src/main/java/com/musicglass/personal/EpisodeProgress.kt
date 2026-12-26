package com.musicglass.personal

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/** How far one episode has been heard. */
@Immutable internal data class EpisodePlace(val id: String, val title: String, val show: String, val showId: String?, val picture: String?, val placeMs: Long, val lengthMs: Long, val finished: Boolean, val heardAt: Long) {
    val part get() = if (finished) 1f else if (lengthMs > 0) (placeMs.toFloat() / lengthMs).coerceIn(0f, 1f) else 0f
    val leftMs get() = (lengthMs - placeMs).coerceAtLeast(0)
    /** Where it goes on: not for a finished one, and not for the first seconds. */
    val resumeMs get() = if (finished || placeMs < STARTED_MS) 0L else placeMs
    val episode get() = Episode(id, title, show, showId, picture, (lengthMs / 1000).toInt())
}
/** Less than this is a start and nothing to carry on with. */
internal const val STARTED_MS = 20_000L
/** Heard to within its last 30 seconds, or 97 of 100; what is shorter than two minutes only by the second rule. */
internal fun episodeFinished(placeMs: Long, lengthMs: Long) = lengthMs > 0 && (placeMs >= lengthMs * 97 / 100 || (lengthMs >= 120_000 && lengthMs - placeMs <= 30_000))

private const val TABLE = "episode_places"
internal const val EPISODE_PLACES_KEPT = 500
internal fun episodeSchema(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE $TABLE(scope TEXT NOT NULL,id TEXT NOT NULL,title TEXT NOT NULL,show TEXT NOT NULL,show_id TEXT,picture TEXT,place_ms INTEGER NOT NULL,length_ms INTEGER NOT NULL,finished INTEGER NOT NULL,heard_at INTEGER NOT NULL,PRIMARY KEY(scope,id))")
}
/** With the owner's history, in the same transaction. */
internal fun episodeClear(db: SQLiteDatabase, scope: String) { db.delete(TABLE, "scope=?", arrayOf(scope)) }
private fun Cursor.place() = EpisodePlace(getString(0), getString(1), getString(2), if (isNull(3)) null else getString(3), if (isNull(4)) null else getString(4), getLong(5), getLong(6), getInt(7) != 0, getLong(8))
internal fun validPlace(p: EpisodePlace) = p.id.matches(PLAYABLE_ID) && p.placeMs >= 0 && p.lengthMs in 0..MOST_MS && p.placeMs <= MOST_MS && p.title.isNotBlank()
private const val MOST_MS = 7 * 86_400_000L
/** Writes [place] when it is the newer one. */
internal fun putEpisodePlace(db: SQLiteDatabase, scope: String, place: EpisodePlace): Boolean {
    val known = db.query(TABLE, arrayOf("heard_at"), "scope=? AND id=?", arrayOf(scope, place.id), null, null, null).use { if (it.moveToFirst()) it.getLong(0) else null }
    if (known != null && known >= place.heardAt) return false
    db.insertWithOnConflict(TABLE, null, ContentValues().apply { put("scope", scope); put("id", place.id); put("title", place.title.take(180)); put("show", place.show.take(180)); put("show_id", place.showId?.take(200)); put("picture", place.picture?.takeIf { it.length <= 2048 })
        put("place_ms", place.placeMs); put("length_ms", place.lengthMs); put("finished", if (place.finished) 1 else 0); put("heard_at", place.heardAt) }, SQLiteDatabase.CONFLICT_REPLACE)
    db.execSQL("DELETE FROM $TABLE WHERE scope=? AND id NOT IN (SELECT id FROM $TABLE WHERE scope=? ORDER BY heard_at DESC LIMIT $EPISODE_PLACES_KEPT)", arrayOf(scope, scope))
    return true
}
internal fun episodePlaces(db: SQLiteDatabase, scope: String): List<EpisodePlace> = db.query(TABLE, arrayOf("id", "title", "show", "show_id", "picture", "place_ms", "length_ms", "finished", "heard_at"), "scope=?", arrayOf(scope), null, null, "heard_at DESC").use { c -> buildList { while (c.moveToNext()) add(c.place()) } }

internal fun episodeOwners(db: SQLiteDatabase): List<String> = db.rawQuery("SELECT DISTINCT scope FROM $TABLE", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

/**
 * How far each owner's episodes have been heard, on this phone only. The pages read [shown], which follows the owner; the player
 * writes through [put], which takes it into memory at once and to the database after.
 */
internal class EpisodePlaces(private val db: LibraryStateDb, private val epochs: ScopeEpochs) {
    private var owner by mutableStateOf("")
    /** The owner's places, the last heard first. */
    var shown by mutableStateOf<Map<String, EpisodePlace>>(emptyMap()); private set
    fun ticket(scope: String) = epochs.ticket(EpochKind.History, scope)
    /** Any thread. */
    fun read(scope: String): Map<String, EpisodePlace> = try { episodePlaces(db.readableDatabase, scope).associateBy { it.id } } catch (_: SQLiteException) { emptyMap() }
    /** Main thread: what [read] found for [scope]. */
    fun show(scope: String, places: Map<String, EpisodePlace>) { owner = scope; shown = places }
    /** Main thread: what is written next, for the pages. */
    fun took(scope: String, place: EpisodePlace) { if (scope == owner) shown = LinkedHashMap<String, EpisodePlace>(shown.size + 1).apply { put(place.id, place); shown.forEach { (id, p) -> if (id != place.id) put(id, p) } } }
    /** Any thread but main. A place from before the owner's history was cleared is let go. */
    fun put(ticket: ScopeTicket, place: EpisodePlace): StoreOutcome {
        if (ticket.scope == UNVERIFIED_SCOPE_KEY) return StoreOutcome.Unavailable
        if (!validPlace(place)) return StoreOutcome.Failed("invalid")
        return try { db.write { d -> if (ticket.epoch != null && epochs.current(d, EpochKind.History, ticket.scope) != ticket.epoch) StoreOutcome.Stale else { putEpisodePlace(d, ticket.scope, place); StoreOutcome.Done } } }
        catch (e: SQLiteException) { StoreOutcome.Failed(e::class.simpleName ?: "sqlite") }
    }
}

internal fun isEpisode(item: MediaItem?) = item != null && item.mediaId.startsWith("yt:") && item.mediaMetadata.extras.let { it != null && !it.getBoolean("music", true) && !it.getBoolean("live") && !it.getBoolean(WATCH_ITEM) }

/**
 * Follows the player: writes the place of an episode every ten seconds while it plays and whenever it stops, is moved in or is
 * left, and starts one that was left part way where it was. [enabled] is the history switch: with it off nothing is remembered.
 */
internal class EpisodeKeeper(private val scope: CoroutineScope, private val player: Player, private val places: EpisodePlaces, private val owner: () -> String, private val enabled: () -> Boolean, private val now: () -> Long, 
    /** Where the other side of the app left an episode after the given time; null where it did not play it since. */
    private val beside: suspend (String, Long) -> Long? = { _, _ -> null }, private val write: (() -> Unit) -> Unit) {
    private var ticking: Job? = null
    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { ticking?.cancel(); if (isPlaying && isEpisode(player.currentMediaItem)) ticking = scope.launch { while (isActive) { delay(EVERY_MS); keep() } } else keep() }
        @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) { if (old.mediaItem?.entryId() != new.mediaItem?.entryId()) keep(old.mediaItem, old.positionMs, null) else if (reason == Player.DISCONTINUITY_REASON_SEEK) keep(new.mediaItem, new.positionMs, player.duration) }
        override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) keep(player.currentMediaItem, player.duration, player.duration) }
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) { ticking?.cancel()
            if (!isEpisode(item)) return
            if (player.isPlaying) onIsPlayingChanged(true)
            // Where the one who starts it names a place, the player is there already.
            if (player.currentPosition == 0L && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) places.shown[item!!.mediaId.removePrefix("yt:")]?.resumeMs?.takeIf { it > 0 }?.let(player::seekTo).also { goesOnBeside(item!!) } }
    }
    init { player.addListener(listener) }
    private fun goesOnBeside(item: MediaItem) { val id = item.mediaId.removePrefix("yt:"); val known = places.shown[id]
        scope.launch { val at = beside(id, known?.heardAt ?: 0L) ?: return@launch
            // Not once it was moved in, or plays for a while.
            if (player.currentMediaItem?.mediaId == item.mediaId && kotlin.math.abs(player.currentPosition - (known?.resumeMs ?: 0L)) < BESIDE_MS) player.seekTo(at) } }
    fun keep() = keep(player.currentMediaItem, player.currentPosition, player.duration)
    private fun keep(item: MediaItem?, at: Long, length: Long?) {
        if (item == null || !isEpisode(item) || !enabled()) return
        val id = item.mediaId.removePrefix("yt:"); val known = places.shown[id]; val m = item.mediaMetadata
        val whole = length?.takeIf { it > 0 } ?: m.durationMs?.takeIf { it > 0 } ?: known?.lengthMs ?: 0L
        // Ten seconds in, or an episode already begun: a wrong tap leaves nothing.
        if (at < BEGUN_MS && known == null) return
        val place = EpisodePlace(id, m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(), m.extras?.getString("albumId")?.takeIf(::showId), m.artworkUri?.toString()?.takeIf { it.startsWith("https://") }, if (whole > 0) at.coerceIn(0, whole) else at, whole, episodeFinished(at, whole), now())
        val owner = owner(); val ticket = places.ticket(owner)
        if (owner == UNVERIFIED_SCOPE_KEY || !validPlace(place)) return
        places.took(owner, place); write { places.put(ticket, place) }
    }
    fun close() { keep(); ticking?.cancel(); player.removeListener(listener) }
    private companion object { const val EVERY_MS = 10_000L; const val BEGUN_MS = 10_000L; const val BESIDE_MS = 3_000L }
}

/** Export and import. */
internal const val EPISODE_RECORD = "episode"
internal fun episodeRecord(p: EpisodePlace): JSONObject = JSONObject().put("t", EPISODE_RECORD).put("id", p.id).put("title", p.title.take(180)).put("show", p.show.take(180)).put("place", p.placeMs).put("length", p.lengthMs).put("finished", p.finished).put("at", p.heardAt)
    .also { o -> p.showId?.let { o.put("show_id", it) }; exportableArtwork(p.picture)?.let { o.put("artwork", it) } }
internal fun parseEpisodeRecord(o: JSONObject, now: Long): EpisodePlace? {
    fun text(name: String, max: Int = 180) = (o.opt(name) as? String).orEmpty().take(max)
    fun whole(name: String) = (o.opt(name) as? Number)?.toLong() ?: 0L
    val at = whole("place"); val length = whole("length")
    return EpisodePlace(text("id", 20), text("title"), text("show"), text("show_id", 200).takeIf { showId(it) && PROVIDER_ID.matches(it) }, exportableArtwork(o.opt("artwork") as? String), at, length, o.opt("finished") == true || episodeFinished(at, length), whole("at").coerceIn(0L, now + 86_400_000L)).takeIf(::validPlace)
}
