package com.musicglass.personal.jellyfin

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.list
import com.musicglass.personal.watch.string
import java.time.Instant
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** People watching the same thing at the same time. */
internal data class JellyfinGroup(val id: String, val name: String, val people: List<String>)
/** What the server tells everyone in a group. Times are the server's. */
internal sealed interface GroupWord {
    data class Joined(val group: JellyfinGroup) : GroupWord
    data object Left : GroupWord
    data class People(val name: String, val came: Boolean) : GroupWord
    /** What is watched from now on; [entry] is its place in the group's list. */
    data class Now(val item: String, val entry: String, val placeMs: Long, val playing: Boolean) : GroupWord
    data class Do(val what: Act, val entry: String, val placeMs: Long, val atMs: Long) : GroupWord
    enum class Act { Go, Hold, Move, Stop }
    /** The server wants to hear from the phone this often. */
    data class Alive(val everyS: Int) : GroupWord
}
/** What is said of a group in a message of the server; null for a message about something else. */
internal fun groupWord(all: JsonElement?): GroupWord? { val data = all["Data"]
    return when (all["MessageType"].string) {
        "ForceKeepAlive" -> GroupWord.Alive(data.string?.toIntOrNull()?.coerceIn(10, 300) ?: 60)
        "SyncPlayCommand" -> GroupWord.Do(when (data["Command"].string) { "Unpause" -> GroupWord.Act.Go; "Pause" -> GroupWord.Act.Hold; "Seek" -> GroupWord.Act.Move; "Stop" -> GroupWord.Act.Stop; else -> return null }, data["PlaylistItemId"].string.orEmpty(), data["PositionTicks"].ms, time(data["When"].string))
        "SyncPlayGroupUpdate" -> { val more = data["Data"]; when (data["Type"].string) {
            "GroupJoined" -> group(more)?.let { GroupWord.Joined(it) }
            "GroupLeft", "NotInGroup", "GroupDoesNotExist", "LibraryAccessDenied" -> GroupWord.Left
            "UserJoined" -> GroupWord.People(more.string.orEmpty(), true); "UserLeft" -> GroupWord.People(more.string.orEmpty(), false)
            "PlayQueue" -> { val one = more["Playlist"].list.getOrNull(more["PlayingItemIndex"].string?.toIntOrNull() ?: 0) ?: return null
                GroupWord.Now(one["ItemId"].string?.replace("-", "") ?: return null, one["PlaylistItemId"].string.orEmpty(), more["StartPositionTicks"].ms, more["IsPlaying"].string == "true") }
            else -> null } }
        else -> null } }
internal fun group(one: JsonElement?) = one["GroupId"].string?.let { id -> JellyfinGroup(id, one["GroupName"].string.orEmpty().take(120), one["Participants"].list.mapNotNull { it.string?.take(80) }) }
private val JsonElement?.ms get() = (string?.toLongOrNull() ?: 0) / JellyfinMusic.TICKS_A_MS

/** The groups of a server, asked and told. Every call blocks and throws only [JellyfinException]. */
internal class JellyfinGroups(api: JellyfinApi, account: JellyfinAccount) : JellyfinAsk(api, account) {
    fun all(): List<JellyfinGroup> = ask("/SyncPlay/List").list.mapNotNull(::group)
    fun make(name: String) = tell("/SyncPlay/New", buildJsonObject { put("GroupName", name.take(120)) })
    fun join(group: String) = tell("/SyncPlay/Join", buildJsonObject { put("GroupId", group) })
    fun leave() = tell("/SyncPlay/Leave", JsonObject(emptyMap()))
    fun play(item: String, placeMs: Long) = tell("/SyncPlay/SetNewQueue", buildJsonObject { put("PlayingQueue", JsonArray(listOf(JsonPrimitive(item)))); put("PlayingItemPosition", 0); put("StartPositionTicks", placeMs * JellyfinMusic.TICKS_A_MS) })
    fun go() = tell("/SyncPlay/Unpause", JsonObject(emptyMap()))
    fun hold() = tell("/SyncPlay/Pause", JsonObject(emptyMap()))
    fun move(placeMs: Long) = tell("/SyncPlay/Seek", buildJsonObject { put("PositionTicks", placeMs * JellyfinMusic.TICKS_A_MS) })
    /** That this phone can play on, or that it has to load first and the others should wait. */
    fun ready(yes: Boolean, atMs: Long, placeMs: Long, playing: Boolean, entry: String) = tell(if (yes) "/SyncPlay/Ready" else "/SyncPlay/Buffering", buildJsonObject { put("When", Instant.ofEpochMilli(atMs).toString()); put("PositionTicks", placeMs * JellyfinMusic.TICKS_A_MS); put("IsPlaying", playing); put("PlaylistItemId", entry) })
    fun ping(ms: Long) = tell("/SyncPlay/Ping", buildJsonObject { put("Ping", ms) })
    /** How far the server's clock is ahead of the phone's, and how long an answer takes, both in ms. The quickest of some tries is the most exact. */
    fun clock(tries: Int = 4, now: () -> Long = System::currentTimeMillis): Pair<Long, Long> = (1..tries).map { val asked = now(); val all = ask("/GetUtcTime"); val back = now(); val got = time(all["RequestReceptionTime"].string); val sent = time(all["ResponseTransmissionTime"].string); ((got - asked) + (sent - back)) / 2 to (back - asked) - (sent - got) }.minBy { it.second }
    /** Hears what the server says until it is closed. Words come on a thread of the connection. */
    fun listen(onWord: (GroupWord) -> Unit, onGone: () -> Unit): JellyfinLine = api.line(url, token, { groupWord(it)?.let(onWord) }, onGone)
    private val token get() = account.token.orEmpty()
}
/** An open connection to a server. */
internal interface JellyfinLine { fun say(type: String); fun close() }

/** The player a group moves. */
internal interface GroupPlayer { val item: String?; val playing: Boolean; val loading: Boolean; val placeMs: Long; fun play(item: String, placeMs: Long); fun go(); fun hold(); fun move(placeMs: Long) }

/** This phone in a group: it does what the group does, and tells the group what is done here. Everything runs on [scope]'s own thread. */
@Stable internal class JellyfinTogether(private val scope: CoroutineScope, private val player: GroupPlayer, private val io: CoroutineDispatcher = Dispatchers.IO, private val now: () -> Long = System::currentTimeMillis, private val told: (GroupWord.People) -> Unit = {}) {
    var group by mutableStateOf<JellyfinGroup?>(null); private set
    var busy by mutableStateOf(false); private set
    private var groups: JellyfinGroups? = null; private var line: JellyfinLine? = null; private var jobs = emptyList<Job>()
    private var entry = ""; private var item: String? = null
    /** What the group last asked for: anything else was done by the user, and is told to the group. */
    private var going = false; private var ready = false; private var ahead = 0L; private var turn: Job? = null; private var lastPlace = 0L; private var lastAt = 0L

    /** Makes a group called [name], or joins the one with the id [id]. Returns what went wrong, or null. */
    suspend fun enter(to: JellyfinGroups, id: String?, name: String): Int? { if (busy) return null; leave(); busy = true
        return try { val (clock, ping) = withContext(io) { to.clock() }; ahead = clock; groups = to
            line = withContext(io) { to.listen({ word -> scope.launch { hear(word) } }, { scope.launch { gone() } }) }
            withContext(io) { if (id == null) to.make(name) else to.join(id); to.ping(ping) }
            jobs = listOf(scope.launch { while (isActive) { delay(TICK); look() } }, scope.launch { delay(LET_IN); if (group == null) leave() }); null }
        catch (e: CancellationException) { throw e } catch (e: JellyfinException) { close(); e.trouble.said() } finally { busy = false } }
    /** Sits down with [to] without a connection. */
    @androidx.annotation.VisibleForTesting internal fun sit(to: JellyfinGroups) { groups = to }
    fun leave() { val to = groups ?: return; close(); scope.launch { tell(to) { leave() } } }
    private fun close() { jobs.forEach { it.cancel() }; jobs = emptyList(); turn?.cancel(); line?.close(); line = null; groups = null; group = null; item = null; entry = ""; ready = false; going = false }
    /** The connection broke: without it the group would go on without this phone, so it is left rather than half kept. */
    private fun gone() { if (groups != null) leave() }
    private suspend fun tell(to: JellyfinGroups? = groups, work: JellyfinGroups.() -> Unit) { to ?: return; withContext(io) { try { to.work() } catch (_: JellyfinException) { } } }

    /** The user opened something while in a group: everyone gets it. True when the group takes it from here. */
    fun share(film: String, placeMs: Long): Boolean { if (group == null) return false; if (film == item) return false; scope.launch { tell { play(film, placeMs) } }; return true }

    internal suspend fun hear(word: GroupWord) { when (word) {
        is GroupWord.Alive -> { jobs += scope.launch { while (isActive) { line?.say("KeepAlive"); delay(word.everyS * 500L) } } }
        is GroupWord.Joined -> group = word.group
        // Before one is in, the server may still speak of the group one was in last.
        GroupWord.Left -> if (group != null) close()
        is GroupWord.People -> { group = group?.let { it.copy(people = if (word.came) it.people + word.name else it.people - word.name) }; told(word) }
        is GroupWord.Now -> { entry = word.entry; ready = false; if (word.item != item || player.item != word.item) { item = word.item; going = false; mark(word.placeMs); player.play(word.item, word.placeMs) } }
        is GroupWord.Do -> { if (word.entry.isNotEmpty() && entry.isNotEmpty() && word.entry != entry) return; turn?.cancel(); turn = scope.launch { act(word) } } } }
    private suspend fun act(word: GroupWord.Do) { val at = word.atMs - ahead
        when (word.what) {
            GroupWord.Act.Go -> { val wait = at - now(); val place = word.placeMs + (-wait).coerceAtLeast(0); if (abs(player.placeMs - place) > NEAR) player.move(place); if (wait in 1..LONGEST) delay(wait); going = true; mark(word.placeMs + (now() - at).coerceAtLeast(0)); player.go() }
            GroupWord.Act.Hold -> { val wait = at - now(); if (wait in 1..LONGEST) delay(wait); going = false; player.hold(); if (abs(player.placeMs - word.placeMs) > NEAR) player.move(word.placeMs); mark(word.placeMs) }
            // Everyone goes there and waits until all of them have loaded.
            GroupWord.Act.Move -> { going = false; ready = false; player.hold(); player.move(word.placeMs); mark(word.placeMs) }
            GroupWord.Act.Stop -> { going = false; player.hold() } } }
    private fun mark(placeMs: Long) { lastPlace = placeMs; lastAt = now() }

    /** Looks a few times a second at what the player does, and tells the group what came from this phone. */
    internal suspend fun look() { val to = item ?: return; if (group == null || player.item != to) return; val place = player.placeMs; val time = now()
        if (player.loading) { if (ready) { ready = false; tell { ready(false, time + ahead, place, going, entry) } }; mark(place); return }
        if (!ready) { ready = true; mark(place); tell { ready(true, time + ahead, place, going, entry) }; return }
        if (turn?.isActive == true) { mark(place); return }
        val meant = lastPlace + if (going) time - lastAt else 0
        when { player.playing != going -> { going = player.playing; mark(place); tell { if (going) go() else hold() } }
            abs(place - meant) > JUMP -> { mark(place); tell { move(place) } }
            else -> mark(place) } }
    private companion object { const val TICK = 400L; const val NEAR = 400L; const val JUMP = 2_500L; const val LONGEST = 10_000L; const val LET_IN = 8_000L }
}
