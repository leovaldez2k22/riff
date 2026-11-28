package com.musicglass.desktop

import kotlinx.serialization.json.*

internal enum class ScrobbleService(val key: String) { ListenBrainz("listenbrainz"), LastFm("lastfm") }

/** One play as it is sent. [id] is Riff's own, so a row is kept once; [device] is a file on this device. */
internal data class ScrobblePlay(val id: String, val scope: String, val videoId: String?, val title: String, val artist: String,
    val album: String, val durationMs: Long, val startedAtMs: Long, val device: Boolean)

/** Last.fm's rule, which ListenBrainz follows: a track over 30 s, heard for half its length or four minutes. */
internal const val SCROBBLE_MIN_TRACK_MS = 30_000L
internal const val SCROBBLE_ENOUGH_MS = 240_000L
/** The most one tick may earn, and how far the clock may run ahead of the position (a late tick). */
internal const val SCROBBLE_TICK_CAP_MS = 5_000L
internal const val SCROBBLE_SLACK_MS = 1_500L
/** Rows kept per service, and for how long (owner, Q2: seven days). */
internal const val SCROBBLE_PENDING_LIMIT = 500
internal const val SCROBBLE_KEEP_MS = 7L * 24 * 60 * 60 * 1000
internal const val SCROBBLE_BATCH = 50

internal fun scrobbleThresholdMs(durationMs: Long): Long? =
    if (durationMs <= SCROBBLE_MIN_TRACK_MS) null else minOf(durationMs / 2, SCROBBLE_ENOUGH_MS)

/**
 * Heard time for the play that is on now. Count only while playing, bounded by position movement plus
 * [SCROBBLE_SLACK_MS]. The clock adapter fences seeks; a late tick earns at most [SCROBBLE_TICK_CAP_MS].
 * A play is handed back once, when it has been heard enough; a repeat is a new play ([start] again).
 */
internal class ScrobbleMeter {
    @Volatile var play: ScrobblePlay? = null
        private set
    @Volatile var heardMs = 0L
        private set
    private var lastPosition = -1L
    private var done = false

    fun start(play: ScrobblePlay?, positionMs: Long) { this.play = play; heardMs = 0; lastPosition = positionMs; done = false }
    fun stop() = start(null, -1)

    fun heard(deltaMs: Long, playing: Boolean, positionMs: Long): ScrobblePlay? {
        val current = play ?: return null
        val previous = lastPosition
        lastPosition = positionMs
        if (!playing || done) return null
        var credit = deltaMs.coerceIn(0, SCROBBLE_TICK_CAP_MS)
        if (previous >= 0 && positionMs >= 0) credit = if (positionMs >= previous) minOf(credit, positionMs - previous + SCROBBLE_SLACK_MS)
            else minOf(credit, positionMs) // Back to an earlier point: only what was heard since.
        heardMs += credit
        val need = scrobbleThresholdMs(current.durationMs) ?: return null
        if (heardMs < need) return null
        done = true
        return current
    }
}

/** A pending row: tried [attempts] times, not to be tried again before [notBefore]. */
internal data class PendingScrobble(val play: ScrobblePlay, val attempts: Int = 0, val notBefore: Long = 0)

internal fun encodePending(rows:List<PendingScrobble>):String=buildJsonArray {rows.forEach {r->val p=r.play;add(buildJsonObject {
    put("id",p.id);put("scope",p.scope);p.videoId?.let{put("video",it)};put("title",p.title);put("artist",p.artist);put("album",p.album);put("ms",p.durationMs);put("at",p.startedAtMs);put("device",p.device);put("tries",r.attempts);put("after",r.notBefore)
})}}.toString()
internal fun decodePending(text:String?):List<PendingScrobble> = runCatching {
    Json.parseToJsonElement(text?:"[]").jsonArray.take(SCROBBLE_PENDING_LIMIT).mapNotNull {n->val o=n as? JsonObject?:return@mapNotNull null
        fun s(k:String)=(o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val p=ScrobblePlay(s("id"),s("scope"),s("video").takeIf{it.matches(Regex("[A-Za-z0-9_-]{11}"))},s("title"),s("artist"),s("album"),s("ms").toLongOrNull()?:0,s("at").toLongOrNull()?:0,s("device")=="true")
        if(p.id.isBlank()||p.title.isBlank()||p.artist.isBlank())null else PendingScrobble(p,(s("tries").toIntOrNull()?:0).coerceAtLeast(0),(s("after").toLongOrNull()?:0).coerceAtLeast(0))
    }
}.getOrDefault(emptyList())
internal fun scrobbleBackoffMs(attempts:Int):Long=(30_000L shl attempts.coerceIn(0,10)).coerceAtMost(6*60*60*1000L)
internal data class ScrobbleOutcome(val sent:Set<String> = emptySet(),val refused:Set<String> = emptySet(),val retry:Set<String> = emptySet(),val unauthorized:Boolean=false,val waitMs:Long?=null)
internal interface ScrobbleClient {
    suspend fun submit(token:String,rows:List<ScrobblePlay>):ScrobbleOutcome
    suspend fun nowPlaying(token:String,play:ScrobblePlay)
}
/** A seek replaces the baseline, without crediting the jump or starting a new play. */
internal data class ScrobbleClockSample(val entry:String,val cycle:Long,val epoch:Long,val nanos:Long,val positionMs:Long,val playing:Boolean)
internal class ScrobbleClockCounter(private val now:()->Long=System::currentTimeMillis) {
    val meter=ScrobbleMeter()
    private var previous:ScrobbleClockSample?=null
    private var identity:String?=null
    fun reset(){previous=null;identity=null;meter.stop()}
    fun sample(clock:ScrobbleClockSample,track:ScrobblePlay?):ScrobblePlay? {
        val before=previous;previous=clock
        val key=track?.let{"${it.scope}:${it.videoId}:${it.device}:${it.title}:${it.artist}"}
        val fresh=before==null||before.entry!=clock.entry||before.cycle!=clock.cycle||identity!=key
        identity=key
        if(fresh||meter.play==null&&clock.playing){meter.start(track?.takeIf{clock.playing}?.copy(id=java.util.UUID.randomUUID().toString(),startedAtMs=now()),clock.positionMs);return null}
        val delta=if(before.epoch!=clock.epoch||clock.nanos<=before.nanos)0 else (clock.nanos-before.nanos)/1_000_000
        return meter.heard(delta,clock.playing&&before.playing,clock.positionMs)
    }
}
internal fun scrobblePlay(song:SongItem,owner:String,id:String=java.util.UUID.randomUUID().toString()):ScrobblePlay? {
    if(song.isLive||song.isEpisode||song.title.isBlank()||song.artist.isBlank())return null
    val video=publicSongId(song);val device=video==null&&(song.sourcePath!=null||song.id.startsWith("local:")||java.io.File(song.id).isAbsolute)
    if(video==null&&!device)return null
    if(song.scope !in setOf("local","guest",owner))return null
    return ScrobblePlay(id,if(device)"local"else owner,video,song.title.trim().take(300),song.artist.trim().take(300),song.album.take(300),song.durationMs,0,device)
}
