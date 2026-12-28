package com.musicglass.personal.watch

import kotlinx.coroutines.flow.first
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.musicglass.personal.BarMark
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PictureLook
import com.musicglass.personal.PictureStill
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.RoundPictures
import com.musicglass.personal.SoundTracks
import com.musicglass.personal.VideoQuality
import com.musicglass.personal.keep.KeepCopy
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.screenGain
import com.musicglass.personal.screenTrim
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The small bar of buttons that stays while a video is worked with. */
internal enum class ToolStrip { Loop, Frames }
/** What a tool asks for, over everything else. */
internal enum class ToolSheet { Mark, Marks, Part, Look, Stop, Channel }

/** How videos of one channel play. Null leaves it to the settings. */
internal data class Manner(val speed: Float? = null, val quality: Int? = null, val captions: Boolean? = null, val loud: Float? = null) {
    fun body(): JsonObject = buildJsonObject { speed?.let { put("speed", it) }; quality?.let { put("quality", it) }; captions?.let { put("captions", it) }; loud?.let { put("loud", it) } }
    companion object { fun of(body: JsonObject) = Manner(body["speed"].string?.toFloatOrNull(), body["quality"].string?.toIntOrNull(), body["captions"].string?.toBooleanStrictOrNull(), body["loud"].string?.toFloatOrNull()) }
}

/** A moment of a video that was kept, with what was written to it. */
internal data class MomentMark(val video: WatchVideo, val atMs: Long, val note: String, val at: Long) {
    val id: String get() = "${video.id}|$atMs"
    fun body(): JsonObject = buildJsonObject { put("title", video.title); put("channel", video.channel); video.channelId?.let { put("channelId", it) }; put("seconds", video.seconds); if (note.isNotBlank()) put("note", note) }
    companion object { fun of(thing: Thing): MomentMark? { val ms = thing.id.substringAfterLast('|').toLongOrNull() ?: return null; val b = thing.body
        return MomentMark(WatchVideo(thing.id.substringBeforeLast('|'), b["title"].string.orEmpty(), b["channel"].string.orEmpty(), b["channelId"].string, seconds = b["seconds"].long?.toInt() ?: 0), ms, b["note"].string.orEmpty(), thing.at) } }
}

/** Sees a jump through a video that somebody made, so that it can be taken back. Kept apart from the clock, so it can be tested. */
internal class SeekUndo {
    private var id = ""; private var last = 0L; private var lastAt = 0L; private var shownAt = 0L
    /** Where it was before the jump; one after another count as one. */
    var from: Long? = null; private set
    /** Riff itself moves the video to [to]: that is nobody's accident. */
    private var own: Long? = null
    fun moves(to: Long) { own = to }
    fun forget() { from = null }
    /** It stood until [now], and nobody looked: that time is not held against where it is. */
    fun rested(now: Long) { lastAt = now }
    /** @return whether [from] is there to be offered. [now] is any steady clock. */
    fun at(video: String, positionMs: Long, now: Long, speed: Float): Boolean {
        if (video != id) { id = video; last = positionMs; lastAt = now; from = null; own = null; return false }
        val expected = last + ((now - lastAt) * speed).toLong(); val was = last; last = positionMs; lastAt = now
        if (abs(positionMs - expected) > FAR_MS) { val mine = own?.let { abs(positionMs - it) < FAR_MS / 2 } == true; own = null
            if (!mine && was > BEGUN_MS) { if (from == null) from = was; shownAt = now } else if (mine) from = null }
        from?.let { if (now - shownAt > OFFERED_MS || abs(positionMs - it) < NEAR_MS) from = null }
        return from != null }
    private companion object { const val FAR_MS = 15_000L; const val BEGUN_MS = 5_000L; const val OFFERED_MS = 6_000L; const val NEAR_MS = 3_000L }
}

/**
 * Where to go so that the picture [by] places further stands, when each is [frameMs] long. A player shows the first picture that is not
 * before the place it was sent to, so half a picture before one is a sure way to it. [sent] is where it was sent last, or null.
 */
internal fun framePlace(positionMs: Long, frameMs: Double, by: Int, sent: Long?): Long {
    val now = if (sent != null && abs(sent - positionMs) <= 2) ceil(positionMs / frameMs) else floor(positionMs / frameMs + .01)
    return ((now + by - .5) * frameMs).toLong().coerceAtLeast(0) }

/** The four slides of the picture as one matrix; each goes from -1 to 1 and is nothing at 0. */
internal fun colourMatrix(light: Float, contrast: Float, colour: Float, warmth: Float): FloatArray {
    val c = 1f + contrast * .8f; val s = 1f + colour; val shift = 255f * (light * .4f + (1f - c) / 2f); val r = .213f * (1 - s); val g = .715f * (1 - s); val b = .072f * (1 - s); val warm = 1f + warmth * .25f; val cold = 1f - warmth * .25f
    fun row(x: Float, y: Float, z: Float, by: Float) = floatArrayOf(x * c * by, y * c * by, z * c * by, 0f, shift)
    return row(r + s, g, b, warm) + row(r, g + s, b, 1f) + row(r, g, b + s, cold) + floatArrayOf(0f, 0f, 0f, 1f, 0f) }

/** What can be done with a video beyond watching it. One for all of Watch; what belongs to one video ends with it. */
@Stable internal class WatchTools(private val context: Context, private val model: WatchModel, private val scope: CoroutineScope) {
    private val playback get() = model.playback
    var strip by mutableStateOf<ToolStrip?>(null)
    var sheet by mutableStateOf<ToolSheet?>(null)

    /** The part that goes round, once both its ends are known. */
    var loopFrom by mutableStateOf<Long?>(null); private set
    var loopTo by mutableStateOf<Long?>(null); private set
    val loops: Boolean get() = loopFrom != null && loopTo != null
    fun setFrom(ms: Long) { loopFrom = ms; if ((loopTo ?: Long.MAX_VALUE) < ms + LOOP_LEAST) loopTo = null }
    fun setTo(ms: Long) { val from = loopFrom ?: 0L; if (ms < from + LOOP_LEAST) { model.notice(string(R.string.watch_loop_short)); return }; loopFrom = from; loopTo = ms; go(from) }
    fun endLoop() { loopFrom = null; loopTo = null }
    private fun go(to: Long) { undo.moves(to); playback.seekTo(to) }

    /** A jump that can be taken back, as the place it was made from. */
    private val undo = SeekUndo()
    var back by mutableStateOf<Long?>(null); private set
    fun goBack() { val to = back ?: return; back = null; undo.forget(); uiHaptic(HapticCue.SkipBack); go(to) }

    /** Videos that may still come to their end, this one among them; 0 is no matter how many. */
    var stopAfter by mutableIntStateOf(0); private set
    fun stopsAfter(count: Int) { stopAfter = count; if (count > 0 && playback.state.repeat != androidx.media3.common.Player.REPEAT_MODE_OFF) model.repeats(false) }
    /** One came to its end. True when that was the last. */
    fun over(): Boolean { if (stopAfter == 0) return false; stopAfter--; return (stopAfter == 0).also { if (it) model.notice(string(R.string.watch_stopped_after)) } }

    /** One picture forward or back, on a video that stands still. */
    private var sent: Long? = null; private var frameMs = 0.0
    fun step(by: Int) { scope.launch { playback.pause(); if (frameMs == 0.0) frameMs = 1000.0 / ((playback.nerdStats()?.getFloat("frames") ?: 0f).takeIf { it in 5f..240f } ?: 30f)
        val to = framePlace(playback.currentPositionMs(), frameMs, by, sent); sent = to; undo.moves(to); playback.seekTo(to); uiHaptic(HapticCue.Mark) } }

    /** The picture that stands, in all its lines, as a file for every app. */
    fun picture() { val video = model.video ?: return; val at = playback.currentPositionMs(); scope.launch {
        val size = playback.nerdStats()?.let { it.getInt("width") to it.getInt("height") }?.takeIf { it.first > 0 && it.second > 0 }
        PictureStill.take(size?.first, size?.second) { taken -> scope.launch { val done = taken != null && withContext(Dispatchers.IO) { write("${video.title} ${clock((at / 1000).toInt()).replace(':', '.')}", taken) }
            if (done) uiHaptic(HapticCue.Confirm); model.notice(string(if (done) R.string.watch_picture_saved else R.string.watch_picture_not)) } } } }

    private suspend fun write(name: String, taken: Bitmap): Boolean = try { KeepCopy.picture(context, name) { out -> taken.compress(Bitmap.CompressFormat.PNG, 100, out) }; true } catch (_: java.io.IOException) { false } catch (_: SecurityException) { false }

    // How the picture is shown.
    var mirrored by mutableStateOf(false); var quarters by mutableIntStateOf(0)
    var light by mutableFloatStateOf(0f); var contrast by mutableFloatStateOf(0f); var colour by mutableFloatStateOf(0f); var warmth by mutableFloatStateOf(0f)
    val coloured: Boolean get() = light != 0f || contrast != 0f || colour != 0f || warmth != 0f
    val look: PictureLook? get() = if (!mirrored && quarters == 0 && !coloured) null else PictureLook(mirrored, quarters, if (coloured) colourMatrix(light, contrast, colour, warmth) else null)
    fun plainLook() { mirrored = false; quarters = 0; light = 0f; contrast = 0f; colour = 0f; warmth = 0f }

    /** Filmed all around: looked at from within, in full screen, until that is switched off. */
    var flat by mutableStateOf(false)
    val round: Boolean get() = !flat && model.video?.let { RoundPictures.has(it.id) } == true

    /** How loud this video is, 1 as the phone is set; the second video beside it can silence it. */
    var loud by mutableFloatStateOf(1f); private set
    var hushed by mutableStateOf(false); private set
    fun loudness(to: Float) { loud = to; sounds(); note { it.copy(loud = to.takeIf { one -> one != 1f }) } }
    fun hush(on: Boolean) { hushed = on; sounds() }
    private fun sounds() { screenTrim.value = if (hushed) 0f else loud.coerceIn(0f, 1f); screenGain.value = loud.coerceAtLeast(1f) }

    /** Channels whose way of playing is kept, as the store has them. */
    private val manners = HashMap<String, Manner>(); private var mannersOf: String? = null
    private fun manners(): MutableMap<String, Manner> { val owner = model.owner
        if (mannersOf != owner) { manners.clear(); mannersOf = owner; runCatching { model.store.things(owner, ThingKind.Manner) }.getOrDefault(emptyList()).forEach { manners[it.id] = Manner.of(it.body) } }; return manners }
    var mannerTurn by mutableIntStateOf(0); private set
    fun manner(channel: String?): Manner? = if (channel == null) null else { mannerTurn; manners()[channel] }
    private val channel: String? get() = model.video?.channelId
    fun remembers(on: Boolean) { val id = channel ?: return
        if (on) keep(id, Manner(playback.state.speed, PlaybackModes.quality.lines, PlaybackModes.captions, loud.takeIf { it != 1f })) else { manners().remove(id); mannerTurn++; model.change { drop(model.owner, ThingKind.Manner, id) } } }
    private fun keep(id: String, manner: Manner) { if (manners()[id] == manner) return; manners()[id] = manner; mannerTurn++; model.change { keep(model.owner, Thing(ThingKind.Manner, id, manner.body(), System.currentTimeMillis())) } }
    private inline fun note(how: (Manner) -> Manner): Boolean { val id = channel ?: return false; val now = manner(id) ?: return false; keep(id, how(now)); return true }
    /** True when it was kept for the channel alone, and so says nothing of other videos. */
    fun noted(quality: VideoQuality) = note { it.copy(quality = quality.lines) }
    fun noted(speed: Float) = note { it.copy(speed = speed) }

    /** Moments that were kept. */
    fun marks(): List<MomentMark> = model.store.things(model.owner, ThingKind.Mark).mapNotNull(MomentMark::of)
    fun mark(atMs: Long, note: String) { val video = model.known?.video?.takeIf { it.id == model.video?.id } ?: model.video ?: return; write(MomentMark(video, atMs, note, System.currentTimeMillis())); uiHaptic(HapticCue.Confirm); model.notice(string(R.string.watch_mark_kept)) }
    fun write(mark: MomentMark) = model.change { keep(model.owner, Thing(ThingKind.Mark, mark.id, mark.body(), mark.at)) }
    fun drop(mark: MomentMark) = model.change { drop(model.owner, ThingKind.Mark, mark.id) }
    /** Of the video that plays, for the line under it. */
    var marked by mutableStateOf<List<MomentMark>>(emptyList())
    /** Where the chat of a stream was busy, and the chat that may go along over other apps. */
    val busy = BusyHeld(); var chatOver by mutableStateOf(false); var chatAlong by mutableStateOf<ChatAlong?>(null)
    val lineMarks: List<BarMark> get() = listOfNotNull(loopFrom?.let { from -> BarMark(from, loopTo ?: (from + 1), WatchLook.loopLine) }) + model.video?.let { busy.marks(it.id) }.orEmpty() + marked.map { BarMark(it.atMs, it.atMs + 1, WatchLook.markLine) }

    /** Everything that looks at what plays, for as long as Watch is open. */
    suspend fun runs() = coroutineScope {
        launch { var wordsBefore: Boolean? = null; snapshotFlow { Triple(model.video?.id, model.video?.channelId, model.shortPlays) }.collectLatest { (id, channel, short) ->
            if (id != last) { last = id; endLoop(); strip = null; sent = null; frameMs = 0.0; mirrored = false; quarters = 0; flat = false }
            if (id == null || short) return@collectLatest
            val manner = manner(channel); val to = manner?.loud ?: 1f; if (loud != to) { loud = to; sounds() }
            // What a channel is watched with ends with it.
            if (manner?.captions != null) { if (wordsBefore == null) wordsBefore = PlaybackModes.captions; PlaybackModes.captions = manner.captions } else wordsBefore?.let { PlaybackModes.captions = it; wordsBefore = null }
            // The channel of a video that came by a link is known a moment later.
            if (manner?.speed != null && playback.state.mediaId == mediaIdOf(id) && playback.state.speed != manner.speed) { PlaybackModes.watchSpeed = manner.speed; playback.setPlaybackSpeed(manner.speed) }
            snapshotFlow { PlaybackModes.captions }.drop(1).collect { on -> note { it.copy(captions = on) } } } }
        launch { snapshotFlow { model.video?.id }.collectLatest { id -> if (id == null) marked = emptyList() else model.store.follows({ marks().filter { it.video.id == id } }) { marked = it.orEmpty() } } }
        // Told what is to be seen, where the video has that and it is wanted.
        launch { snapshotFlow { model.video?.id?.let { id -> if (!model.choices.on(WatchSwitch.Described)) null else SoundTracks.of(id)?.firstOrNull { it.described }?.let { id to it } } }.collect { found -> found?.let { (id, track) -> if (SoundTracks.picked(id) == null) SoundTracks.pick(id, track) } } }
        // Closely only while something is repeated, now and then while a video plays, and not at all while none does.
        while (true) { delay(if (loopFrom != null) LOOKS_MS else LOOKS_SELDOM_MS); val state = playback.state; val video = model.video?.id
            if (video == null || !looksAt(video)) { back = null; snapshotFlow { model.video?.id?.let(::looksAt) == true }.first { it }; undo.rested(System.nanoTime() / 1_000_000); continue }
            if (!state.playing && back == null) { val stands = playback.positionMs; snapshotFlow { playback.state.playing || playback.positionMs != stands || model.video?.id != video }.first { it }; undo.rested(System.nanoTime() / 1_000_000) }
            val at = playback.positionMs; val to = loopTo; val from = loopFrom
            if (from != null && to != null && state.playing && (at >= to - LOOKS_MS / 2 || at < from - LOOP_LEAST)) { go(from); continue }
            model.skipper?.skipped?.let { undo.moves(it.endMs) }
            val offered = undo.at(video, at, System.nanoTime() / 1_000_000, if (playback.state.playing) state.speed else 0f); back = undo.from.takeIf { offered && model.choices.on(WatchSwitch.UndoSeek) && to == null } }
    }
    private fun looksAt(video: String) = !model.shortPlays && playback.state.mediaId == mediaIdOf(video) && model.video?.live != true
    private var last: String? = null
    companion object { const val LOOP_LEAST = 1_000L; private const val LOOKS_MS = 100L; private const val LOOKS_SELDOM_MS = 500L }
}
