package com.musicglass.personal.watch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.musicglass.personal.R
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.string
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/*
 * The chat of a stream that is over, beside the video: each message comes when it came then. YouTube hands it out in pieces of
 * about a hundred messages, every one with its place in the video. Riff keeps the pieces around the place the video is at and
 * shows what had been said by then, so that a pause, a jump and another speed need nothing of their own.
 */

/** A message, or one that is held at the edge, and how far into the video it came. A held one without a [line] is taken away again. */
internal data class ReplayLine(val at: Long, val line: ChatLine)
internal data class ReplayPin(val at: Long, val line: ChatLine?)
/** One piece of a replay. [next] brings the one after it; null at the end of the video. */
internal data class ReplayPart(val lines: List<ReplayLine>, val pins: List<ReplayPin> = emptyList(), val gone: Set<String> = emptySet(), val next: String? = null, val sorts: List<WatchTopic> = emptyList(), val news: List<ReplayNews> = emptyList())
/** What came beside the lines, and when. */
internal data class ReplayNews(val at: Long, val more: ChatMore)

internal fun readReplay(root: JsonElement?): ReplayPart? { val chat = root.at("continuationContents", "liveChatContinuation") ?: return null
    val lines = ArrayList<ReplayLine>(); val pins = ArrayList<ReplayPin>(); val gone = HashSet<String>(); val news = ArrayList<ReplayNews>()
    chat["actions"].list.mapNotNull { it["replayChatItemAction"] }.forEach { said -> val at = said["videoOffsetTimeMsec"].string?.toLongOrNull() ?: 0L; readChatMore(null, said).let { if (it.ticks.isNotEmpty() || it.poll != null || it.pollUpdate != null || it.pollEnds != null) news += ReplayNews(at, it) }
        said["actions"].list.forEach { action -> action["addChatItemAction"]["item"]?.let(::readLine)?.let { lines += ReplayLine(at, it) }
            action["addBannerToLiveChatCommand"]?.let { banner -> readLine(banner)?.let { pins += ReplayPin(at, it.copy(said = words(banner.first("liveChatBannerHeaderRenderer")["text"]))) } }
            if (action["removeBannerForLiveChatCommand"] != null) pins += ReplayPin(at, null)
            TAKEN_BACK.forEach { name -> (action[name]["targetItemId"] ?: action[name]["externalChannelId"]).string?.let(gone::add) } } }
    val sorts = chat["header"].first("sortFilterSubMenuRenderer")["subMenuItems"].list.mapNotNull { item -> item.first("reloadContinuationData")["continuation"].string?.let { WatchTopic(words(item["title"]), it, item["selected"].string == "true") } }
    return ReplayPart(lines, pins, gone, chat["continuations"].list.firstNotNullOfOrNull { it["liveChatReplayContinuationData"] }["continuation"].string, sorts, news) }
private val TAKEN_BACK = listOf("markChatItemAsDeletedAction", "removeChatItemAction", "markChatItemsByAuthorAsDeletedAction", "removeChatItemByAuthorAction")

/** The pieces that are there, joined: what was said from [from] to [until], in order. */
internal class ReplayTape { private val lines = ArrayList<ReplayLine>(); private val known = HashSet<String>(); private val pins = ArrayList<ReplayPin>(); private val news = ArrayList<ReplayNews>()
    /** Nothing is there yet while [from] lies past [until]. */
    var from = Long.MAX_VALUE; private set
    var until = -1L; private set
    private var ends = false
    /** Begins anew around [place], with the piece that was asked for there. */
    fun start(place: Long, part: ReplayPart) { lines.clear(); known.clear(); pins.clear(); news.clear(); from = minOf(place, part.lines.firstOrNull { it.at > 0 }?.at ?: place); until = place; add(part, place) }
    /** The piece that follows, asked for at [asked]. */
    fun add(part: ReplayPart, asked: Long) { part.lines.forEach { if (known.add(it.line.id)) lines += it }; lines.sortBy { it.at }; pins += part.pins; pins.sortBy { it.at }; news += part.news; news.sortBy { it.at }; if (news.size > NEWS_KEPT) news.subList(0, news.size - NEWS_KEPT).clear()
        if (part.gone.isNotEmpty()) lines.removeAll { it.line.id in part.gone || it.line.authorId in part.gone }
        until = maxOf(until, asked, part.lines.maxOfOrNull { it.at } ?: 0L); ends = part.next == null
        // Hours of a busy chat would fill the phone: the oldest go, and are asked for again when the video goes back to them.
        if (lines.size > KEPT) { val over = lines.size - KEPT; repeat(over) { known.remove(lines[it].line.id) }; from = lines[over].at; lines.subList(0, over).clear() } }
    /** Whether what was said at [place] can be told from what is there, or nearly: then the next piece brings it. */
    fun covers(place: Long): Boolean = place >= from && (ends || place <= until + NEAR_MS)
    /** The newest messages at [place], oldest first, as many as a chat holds. */
    fun at(place: Long): List<ChatLine> { val end = lines.binarySearch { if (it.at <= place) -1 else 1 }.let { -it - 1 }; return lines.subList((end - SHOWN).coerceAtLeast(0), end).map { it.line } }
    fun pinned(place: Long): ChatLine? = pins.lastOrNull { it.at <= place }?.line
    /** The paid messages that still had time left then, each with what is left of it, and the poll that ran. */
    fun ticks(place: Long): List<Pair<ChatTick, Long>> = news.filter { it.at <= place }.flatMap { one -> one.more.ticks.filter { one.at + it.leftMs > place }.map { it to one.at + it.leftMs - place } }.distinctBy { it.first.id }.takeLast(TICKS)
    fun poll(place: Long): ChatPoll? { var now: ChatPoll? = null; news.forEach { one -> if (one.at > place) return now; if (one.more.pollEnds != null) now = null; one.more.poll?.let { now = it }; one.more.pollUpdate?.let { new -> if (new.id == now?.id) now = now?.copy(choices = new.choices) } }; return now }
    private companion object { const val NEWS_KEPT = 400; const val TICKS = 40; const val KEPT = 3_000; const val SHOWN = 300; const val NEAR_MS = 30_000L }
}

/** Keeps [shown], which the chat's page draws, at the place the video is at. [ask] brings the piece that a token names, around a place. */
@Stable internal class ReplayFeed(private val token: String, all: Boolean = false, private val ask: suspend (token: String, atMs: Long) -> Result<ReplayPart>) {
    val shown = ChatFeed(token, all, replay = true) { Result.success(ChatPart(emptyList(), emptySet(), null, 0)) }
    private val tape = ReplayTape(); private var base: String? = null; private var next: String? = null
    /** Where the video was when the last piece brought next to nothing: in a quiet chat the next one waits until it has moved on a little. */
    private var thin = -1L
    /** One look at where the video is. @return false when YouTube was asked and did not answer. */
    suspend fun step(place: Long): Boolean { val wanted = shown.from ?: token
        if (wanted != base || !tape.covers(place)) { shown.show(emptyList(), null, quiet = false)
            val part = ask(wanted, place).getOrElse { base = null; shown.fails(it); return false }
            if (part.sorts.isNotEmpty() && shown.sorts.isEmpty()) { shown.take(ChatPart(emptyList(), emptySet(), null, 0, part.sorts)); if (shown.from != null && shown.from != wanted) return true }
            base = wanted; tape.start(place, part); next = part.next; thin = -1L }
        else next?.takeIf { tape.until - place < AHEAD_MS && (thin < 0 || place < thin || place - thin >= BACK_MS) }?.let { on -> val from = tape.until; val part = ask(on, (from - BACK_MS).coerceAtLeast(0)).getOrElse { return false }
            // A piece without anything in it still leads on; the place it was asked for moves with the video.
            tape.add(part, maxOf(from, place)); next = part.next?.takeIf { it != on }; thin = if (tape.until - place < AHEAD_MS) place else -1L }
        tape.at(place).let { shown.show(it, tape.pinned(place), quiet = it.isEmpty()) }
        val clock = chatClock(); shown.more.show(tape.ticks(place).map { (tick, left) -> TickNow(tick, clock + left) }, tape.poll(place)); return true }
    /** Runs until its caller is stopped. [place] says where the video is, or less than nothing while it is not there. */
    suspend fun follow(place: () -> Long) { while (true) { val now = place(); if (now >= 0 && !step(now)) { if (shown.lines.isEmpty()) return; delay(AGAIN_MS) }; delay(LOOK_MS) } }
    private companion object { const val AHEAD_MS = 20_000L; const val BACK_MS = 5_000L; const val LOOK_MS = 500L; const val AGAIN_MS = 6_000L }
}

private fun JsonObjectBuilder.placed(token: String, atMs: Long) { put("continuation", token); putJsonObject("currentPlayerState") { put("playerOffsetMs", atMs.toString()) } }
private const val REPLAY = "live_chat/get_live_chat_replay"
internal suspend fun WatchExtras.replay(token: String, atMs: Long): Result<ReplayPart> = web(REPLAY) { placed(token, atMs) }.let { if (it == null) Result.failure(IOException(string(R.string.watch_chat_replay_failed))) else Result.success(readReplay(it) ?: ReplayPart(emptyList())) }
/** The chat that only members could read is told to the account alone. */
internal suspend fun WatchActs.replay(token: String, atMs: Long): Result<ReplayPart> = send(REPLAY, false, { placed(token, atMs) }) { readReplay(it) ?: ReplayPart(emptyList()) }

/** The replay of the video [videoId], which is asked for only while it is [open]. */
@Composable internal fun rememberReplay(token: String, model: WatchModel, videoId: String, open: Boolean): ChatFeed { val owner = LocalLifecycleOwner.current; val playback = model.playback
    val feed = remember(model, token) { ReplayFeed(token, model.choices.on(WatchSwitch.ChatAll)) { from, at -> if (!model.signedIn || !watchActs) model.extras.replay(from, at) else model.acts.replay(from, at).let { if (it.isFailure) model.extras.replay(from, at) else it } } }
    if (open) LaunchedEffect(feed, feed.shown.tries) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { feed.follow { if (playback.state.mediaId == mediaIdOf(videoId)) playback.currentPositionMs().coerceAtLeast(0L) else -1L } } }
    return feed.shown }
