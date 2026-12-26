package com.musicglass.personal.watch

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.MutationUnconfirmed
import com.musicglass.personal.R
import com.musicglass.personal.string
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/*
 * The user's own playlists: what their page tells of them, what can be asked of YouTube, and how a change is shown before
 * YouTube has answered. The page that uses it is in WatchListEdit.
 */

/** One place in a playlist. [setId] is YouTube's name for the place, for one video can stand in a list twice; [at] is when it was put there, where that is known. */
@Immutable internal data class ListRow(val video: WatchVideo, val setId: String? = null, val at: Long = 0) { val key: String get() = setId ?: video.id }
/** An order YouTube offers for a list and keeps for it: what it is called there, and the command that came with it. */
@Immutable internal data class ListSort(val title: String, val chosen: Boolean, val own: Boolean, val command: JsonObject)
/** What the page of a playlist says the account may do with it. [mine]: change it; [moves]: put its videos in another order; [clears]: take out what was watched. */
@Immutable internal data class ListFacts(val mine: Boolean, val moves: Boolean = false, val deletes: Boolean = true, val privacy: String? = null, val sorts: List<ListSort> = emptyList(), val clears: JsonObject? = null) {
    /** Videos have a place of their own only in the user's own order. */
    val ownOrder: Boolean get() = sorts.none { it.chosen && !it.own }
}
@Immutable internal data class OwnList(val name: String, val about: String, val facts: ListFacts, val rows: List<ListRow>, val next: String? = null)

private const val NAME = "ACTION_SET_PLAYLIST_NAME"; private const val ABOUT = "ACTION_SET_PLAYLIST_DESCRIPTION"; private const val WHO = "ACTION_SET_PLAYLIST_PRIVACY"; private const val ORDER = "ACTION_SET_PLAYLIST_VIDEO_ORDER"
private const val REMOVE = "ACTION_REMOVE_VIDEO"; private const val AFTER = "ACTION_MOVE_VIDEO_AFTER"; private const val BEFORE = "ACTION_MOVE_VIDEO_BEFORE"; private const val WATCHED = "ACTION_REMOVE_WATCHED_VIDEOS"
/** Commands only the owner of a list is sent. The button for Watch later, which stands at every video of every list, is none of them. */
private val OWNERS = setOf(NAME, ABOUT, WHO, ORDER, REMOVE, AFTER, BEFORE, WATCHED)
private val WHO_SEES = setOf("PRIVATE", "UNLISTED", "PUBLIC")
private val ROWS = setOf("playlistVideoRenderer", "lockupViewModel")

private fun edits(node: JsonElement?): List<JsonElement> = node.every("playlistEditEndpoint")
/** Whether a video on a playlist's page says which place it has there. */
internal fun hasPlace(node: JsonElement?): Boolean = node["setVideoId"].string != null || edits(node).any { edit -> edit["actions"].list.any { it["setVideoId"].string != null } }
private fun does(edit: JsonElement, what: String) = edit["actions"].list.any { it["action"].string == what }

/** Whose the playlist of this answer is; null when it is no playlist. */
internal fun readListFacts(root: JsonElement?): ListFacts? {
    if (root["metadata"].at("playlistMetadataRenderer") == null) return null
    val said = edits(root); val actions = said.flatMap { it["actions"].list }.mapNotNullTo(HashSet<String>()) { it["action"].string }
    val shown = root["contents"].first("playlistVideoListRenderer"); val head = listOf(root["header"], root["sidebar"])
    val mine = shown["isEditable"].string == "true" || head.any { it.first("canDelete").string == "true" } || actions.any { it in OWNERS }
    if (!mine) return ListFacts(false)
    return ListFacts(true, shown["canReorder"].string == "true" || AFTER in actions || BEFORE in actions, head.none { it.first("canDelete").string == "false" }, privacyIn(head), buildList<ListSort> { sorts(root, this) }.distinctBy { it.title },
        said.firstOrNull { does(it, WATCHED) } as? JsonObject)
}
private fun privacyIn(head: List<JsonElement?>): String? = head.firstNotNullOfOrNull { part -> part.first("privacy").string?.takeIf { it in WHO_SEES } }
    ?: head.flatMap { it.every("privacyDropdownItemRenderer") }.firstOrNull { it["isSelected"].string == "true" }.at("icon", "iconType").string?.removePrefix("PRIVACY_")?.takeIf { it in WHO_SEES }
/** The orders to choose from stand in a menu, whose shape changes: each is the smallest thing with a name that leads to one of them. */
private fun sorts(node: JsonElement?, into: MutableList<ListSort>) { when (node) {
    is JsonObject -> { val title = words(node["title"]); val leads = if (title.isBlank()) emptyList() else edits(node).filter { does(it, ORDER) }
        val number = leads.firstOrNull()?.let(::orderOf)
        if (leads.isNotEmpty() && leads.all { orderOf(it) == number }) into += ListSort(title, node["selected"].string == "true" || node["isSelected"].string == "true", number == "0", leads.first() as JsonObject)
        else node.forEach { (name, value) -> if (name !in ROWS) sorts(value, into) } }
    else -> node.list.forEach { sorts(it, into) } } }
private fun orderOf(edit: JsonElement) = edit["actions"].list.firstOrNull { it["action"].string == ORDER }["playlistVideoOrder"].string

/** A page of a playlist with what is needed to change it, or more of its videos. */
internal fun readOwnList(root: JsonElement): OwnList { val page = readPage(root)
    val rows = ROWS.flatMap { name -> root.every(name).mapNotNull { node -> readPage(JsonObject(mapOf(name to node))).videos.firstOrNull()?.let { ListRow(it, node["setVideoId"].string ?: edits(node).flatMap { edit -> edit["actions"].list }.firstNotNullOfOrNull { act -> act["setVideoId"].string }) } } }
    // What YouTube proposes for a list stands on its page as well, but has no place in it.
    return OwnList(page.name, page.head?.about.orEmpty(), page.own ?: ListFacts(false), rows.filter { it.setId != null }.ifEmpty { rows }.distinctBy { it.key }, page.next) }

/** How many bytes the download of a video is, by the lines it is tall; 0 is the sound alone. Of each height the largest counts, with the sound. */
internal fun readWeights(root: JsonElement?): Map<Int, Long> {
    val all = root.at("streamingData", "adaptiveFormats").list.mapNotNull { one -> one["contentLength"].string?.toLongOrNull()?.takeIf { it > 0 }?.let { one to it } }
    val sound = all.filter { (one, _) -> one["mimeType"].string.orEmpty().startsWith("audio/") }.maxOfOrNull { it.second } ?: return emptyMap()
    return mapOf(0 to sound) + all.mapNotNull { (one, size) -> one["qualityLabel"].string?.substringBefore('p')?.toIntOrNull()?.let { it to size } }.groupBy({ it.first }, { it.second }).mapValues { (_, sizes) -> sizes.max() + sound }
}

// ---- what is asked of YouTube

private const val DONE = "STATUS_SUCCEEDED"; internal const val LIST_NAME_LONGEST = 150; internal const val LIST_ABOUT_LONGEST = 5_000
private fun action(what: String, fill: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = buildJsonObject { put("action", what); fill() }
private suspend fun WatchActs.alter(list: String, actions: List<JsonElement>, params: String? = null): Result<Unit> = send("browse/edit_playlist", true, { put("playlistId", list.removePrefix("VL")); putJsonArray("actions") { actions.forEach { add(it) } }; if (params != null) put("params", params) }) { accepted(it["status"].string == DONE) }

internal suspend fun WatchActs.renameList(list: String, name: String) = alter(list, listOf(action(NAME) { put("playlistName", name.trim().take(LIST_NAME_LONGEST)) }))
internal suspend fun WatchActs.describeList(list: String, about: String) = alter(list, listOf(action(ABOUT) { put("playlistDescription", about.trim().take(LIST_ABOUT_LONGEST)) }))
internal suspend fun WatchActs.showList(list: String, to: String) = alter(list, listOf(action(WHO) { put("playlistPrivacy", to) }))
/** Several videos at the end of a list, in one request. [twice]: also those it has already; without it YouTube turns the whole request down for one of them. */
internal suspend fun WatchActs.putIn(list: String, videos: List<String>, twice: Boolean = false) = alter(list, videos.map { id -> action("ACTION_ADD_VIDEO") { put("addedVideoId", id); if (twice) put("dedupeOption", "DEDUPE_OPTION_SKIP") } })
/** Without a name for its place a video goes by its own, and then every time it stands there. */
internal suspend fun WatchActs.takeOut(list: String, rows: List<ListRow>) = alter(list, rows.map { row -> row.setId?.let { action(REMOVE) { put("setVideoId", it) } } ?: action("ACTION_REMOVE_VIDEO_BY_VIDEO_ID") { put("removedVideoId", row.video.id) } })
/** Puts the place [setId] right behind [after], or before [before] when it is to be the first. */
internal suspend fun WatchActs.moveInList(list: String, setId: String, after: String?, before: String?) = alter(list, listOf(if (after != null) action(AFTER) { put("setVideoId", setId); put("movedSetVideoIdPredecessor", after) } else action(BEFORE) { put("setVideoId", setId); if (before != null) put("movedSetVideoIdSuccessor", before) }))
/** Sends a command as it came with the page: an order for the list, or taking out what was watched. */
internal suspend fun WatchActs.obey(list: String, command: JsonObject) = alter(command["playlistId"].string ?: list, command["actions"].list, command["params"].string)
internal suspend fun WatchActs.deleteList(list: String): Result<Unit> = send("playlist/delete", true, { put("playlistId", list.removePrefix("VL")) }) { accepted(it["status"].string.let { said -> said == null || said == DONE }) }

// ---- the orders of a list

/** [key] right behind [after], or in front of everything without one. What is not there leaves the list as it is. */
internal fun List<ListRow>.moved(key: String, after: String?): List<ListRow> { val one = firstOrNull { it.key == key } ?: return this; val rest = filter { it.key != key }; if (after == null) return listOf(one) + rest
    val at = rest.indexOfFirst { it.key == after }; return if (at < 0) this else rest.take(at + 1) + one + rest.drop(at + 1) }

/** How Riff itself can show a list. [phone]: only for lists of this phone, which know when something was added; YouTube's know when a video came out and how many saw it. */
internal enum class ListOrder(val label: Int, val phone: Boolean?) {
    Own(R.string.watch_sort_own, null), Added(R.string.watch_sort_added, true), AddedOld(R.string.watch_sort_added_old, true), Popular(R.string.watch_sort_popular, false), New(R.string.watch_sort_new, false), Old(R.string.watch_sort_old, false), Name(R.string.watch_sort_name, null);
    fun of(rows: List<ListRow>): List<ListRow> = when (this) { Own -> rows; Added -> rows.sortedByDescending { it.at }; AddedOld -> rows.sortedBy { it.at }; Popular -> rows.sortedByDescending { countOf(it.video.views) ?: -1L }
        // One whose age is not known stands last either way.
        New -> rows.sortedBy { if (it.video.age.isBlank()) Long.MAX_VALUE else ageOf(it.video.age) }; Old -> rows.sortedByDescending { if (it.video.age.isBlank()) -1L else ageOf(it.video.age) }; Name -> rows.sortedBy { it.video.title.lowercase() } }
    companion object {
        fun offered(phone: Boolean) = entries.filter { it.phone == null || it.phone == phone }
        private fun prefs(context: Context) = context.getSharedPreferences("watch_lists", Context.MODE_PRIVATE)
        /** An order that is only Riff's is remembered on the phone, for each list. */
        fun kept(context: Context, list: String): ListOrder = entries.firstOrNull { it.name == prefs(context).getString("order:$list", null) } ?: Own
        fun keep(context: Context, list: String, order: ListOrder) = prefs(context).edit().apply { if (order == Own) remove("order:$list") else putString("order:$list", order.name) }.apply()
    }
}
/** Those whose name or channel has every one of [words]. */
internal fun List<WatchVideo>.having(words: String): List<WatchVideo> { val all = words.trim().split(' ').filter { it.isNotBlank() }; return if (all.isEmpty()) this else filter { one -> all.all { one.title.contains(it, ignoreCase = true) || one.channel.contains(it, ignoreCase = true) } } }

// ---- a list that is being changed

/** Where a list is kept: at YouTube, or on this phone for someone signed out. */
internal interface ListPlace {
    suspend fun load(token: String?): Result<OwnList>
    suspend fun rename(name: String): Result<Unit>
    suspend fun describe(about: String): Result<Unit>
    suspend fun show(to: String): Result<Unit>
    suspend fun remove(rows: List<ListRow>): Result<Unit>
    /** [rows] is the whole list as it is to be, with [key] at its new place. */
    suspend fun shift(key: String, rows: List<ListRow>): Result<Unit>
    suspend fun obey(command: JsonObject): Result<Unit>
    suspend fun throwAway(): Result<Unit>
    /** Those of [rows], or hidden among them, that can no longer be watched. */
    suspend fun lost(rows: List<ListRow>): Result<List<ListRow>>
}

internal class SiteList(private val id: String, private val catalog: WatchCatalog, private val acts: WatchActs, private val onUnliked: (String) -> Unit = {}) : ListPlace {
    override suspend fun load(token: String?) = catalog.playlist(id, token, ::readOwnList).onSuccess { if (BuildConfig.DEBUG) Log.i("RiffWatch", "own list mine=${it.facts.mine} moves=${it.facts.moves} rows=${it.rows.size} places=${it.rows.count { row -> row.setId != null }} sorts=${it.facts.sorts.size} who=${it.facts.privacy != null} clears=${it.facts.clears != null} more=${it.next != null}") }
    override suspend fun rename(name: String) = acts.renameList(id, name)
    override suspend fun describe(about: String) = acts.describeList(id, about)
    override suspend fun show(to: String) = acts.showList(id, to)
    /** What is taken out of the liked videos is not liked any more: that is all this list is. */
    override suspend fun remove(rows: List<ListRow>): Result<Unit> { if (id != LIKED_LIST) return acts.takeOut(id, rows)
        rows.forEach { row -> acts.rate(row.video.id, Rating.None).onSuccess { onUnliked(row.video.id) }.onFailure { return Result.failure(it) } }; return Result.success(Unit) }
    override suspend fun shift(key: String, rows: List<ListRow>): Result<Unit> { val at = rows.indexOfFirst { it.key == key }; val setId = rows.getOrNull(at)?.setId
        return if (setId == null) Result.failure(IllegalStateException(string(R.string.watch_not_accepted))) else acts.moveInList(id, setId, rows.getOrNull(at - 1)?.setId, rows.getOrNull(at + 1)?.setId) }
    override suspend fun obey(command: JsonObject) = acts.obey(id, command)
    override suspend fun throwAway() = acts.deleteList(id)
    override suspend fun lost(rows: List<ListRow>): Result<List<ListRow>> { val all = ArrayList<ListRow>(); var next: String? = null; var pages = 0
        do { val page = catalog.playlist(id, next, ::readOwnList, WITH_LOST).getOrElse { return Result.failure(it) }; all += page.rows; val before = next; next = page.next.takeIf { it != before } } while (next != null && ++pages < LOST_PAGES)
        return Result.success(lostOf(rows, all)) }
}

private const val LOST_PAGES = 60
internal class PhoneList(private val id: String, private val store: WatchStore, private val owner: String, private val title: String, private val there: suspend (String) -> Boolean? = { null }) : ListPlace {
    private suspend fun <T> kept(what: WatchStore.() -> T): Result<T> = withContext(Dispatchers.IO) { runCatching { store.what() } }
    override suspend fun load(token: String?) = kept { val made = id != LATER; val about = if (made) listAbout(owner, id) else null; OwnList(about?.first ?: title, about?.second.orEmpty(), ListFacts(mine = true, moves = true, deletes = made), rows(owner, id)) }
    override suspend fun rename(name: String) = kept { renameList(owner, id, name) }
    override suspend fun describe(about: String) = kept { describeList(owner, id, about) }
    override suspend fun show(to: String) = Result.success(Unit)
    override suspend fun remove(rows: List<ListRow>) = kept { rows.forEach { save(owner, id, it.video, false, 0) } }
    override suspend fun shift(key: String, rows: List<ListRow>) = kept { orderList(owner, id, rows.map { it.video.id }) }
    override suspend fun obey(command: JsonObject) = Result.success(Unit)
    override suspend fun throwAway() = kept { dropList(owner, id) }
    override suspend fun lost(rows: List<ListRow>) = Result.success(lostHere(rows, there))
}

/** The account's liked videos, at YouTube. */
internal const val LIKED_LIST = "LL"

/**
 * A list while it is changed. What the user does shows at once; it is asked for in the background, one after the other, and
 * a change that was refused is taken out again while those around it stay.
 */
@Stable internal class ListEdit(private val place: ListPlace, private val scope: CoroutineScope, private val onChanged: () -> Unit = {}, private val notice: (String) -> Unit) {
    private class Step(val how: (OwnList) -> OwnList)
    /** The list as it is kept, and what has been changed since and not been answered yet. */
    private var known by mutableStateOf<OwnList?>(null); private var steps by mutableStateOf<List<Step>>(emptyList())
    val list: OwnList? get() = known?.let { steps.fold(it) { list, step -> step.how(list) } }
    var loading by mutableStateOf(false); private set
    var failure by mutableStateOf<Throwable?>(null); private set
    /** It is being deleted. */
    var going by mutableStateOf(false); private set
    private val gate = Mutex(); private var turn = 0

    fun start() { if (!loading) scope.launch { readPart(null) } }
    private fun again() { scope.launch { readPart(null) } }
    fun more() { val next = known?.next ?: return; if (!loading && failure == null) scope.launch { readPart(next) } }
    fun retry() { if (known == null) start() else { failure = null; more() } }
    private suspend fun readPart(token: String?): Boolean { val mine = ++turn; loading = true; failure = null; val answer = place.load(token); if (mine != turn) return false; loading = false
        answer.onSuccess { came -> val old = known; known = if (token == null || old == null) came else old.copy(rows = (old.rows + came.rows).distinctBy { it.key }, next = came.next.takeIf { it != token }) }.onFailure { failure = it }
        return answer.isSuccess }
    /** The rest of a long list, for what needs its end. False when it did not come. */
    private suspend fun whole(): Boolean { while (true) { val next = known?.next ?: return known != null; if (!readPart(next)) return false } }

    private fun change(how: (OwnList) -> OwnList, then: () -> Unit = {}, ask: suspend () -> Result<Unit>) { val step = Step(how); steps = steps + step
        scope.launch { val answer = gate.withLock { ask() }
            if (answer.isSuccess) known = known?.let(how); steps = steps - step
            answer.onSuccess { onChanged(); then() }.onFailure { failed(it) } } }
    private suspend fun failed(e: Throwable) { val why = e.message.orEmpty(); notice(if (e is MutationUnconfirmed) why else "$why ${string(R.string.watch_edit_taken_back)}".trim())
        // Nobody knows whether it went through, so the list is looked at again. That changes nothing.
        if (e is MutationUnconfirmed) { onChanged(); readPart(null) } }

    fun rename(name: String) { val to = name.trim(); if (to.isEmpty() || to == list?.name) return; change({ it.copy(name = to) }) { place.rename(to) } }
    fun describe(about: String) { val to = about.trim(); if (to == list?.about) return; change({ it.copy(about = to) }) { place.describe(to) } }
    fun show(to: String) { if (to == list?.facts?.privacy) return; change({ it.copy(facts = it.facts.copy(privacy = to)) }) { place.show(to) } }
    fun remove(rows: List<ListRow>) { if (rows.isEmpty()) return; val gone = rows.mapTo(HashSet()) { it.key }; change({ it.copy(rows = it.rows.filter { row -> row.key !in gone }) }) { place.remove(rows) } }
    /** [key] right behind [after], or to the top without one. */
    fun move(key: String, after: String?) { val now = list ?: return; val rows = now.rows.moved(key, after); if (rows == now.rows) return
        change({ it.copy(rows = it.rows.moved(key, after)) }) { place.shift(key, rows) } }
    fun toBottom(key: String) { scope.launch { if (!whole()) { notice(failure?.message.orEmpty()); return@launch }; val rows = list?.rows.orEmpty().filter { it.key != key }; rows.lastOrNull()?.let { move(key, it.key) } } }
    /** YouTube puts the list in another order, and sends it anew. */
    fun sort(to: ListSort) = change({ it.copy(facts = it.facts.copy(sorts = it.facts.sorts.map { one -> one.copy(chosen = one.title == to.title) })) }, ::again) { place.obey(to.command) }
    /** What stands in the list twice, once all of it is known. */
    fun doubles(then: (List<ListRow>) -> Unit) { scope.launch { if (!whole()) notice(failure?.message.orEmpty()) else then(doublesOf(list?.rows.orEmpty())) } }
    fun lost(then: (List<ListRow>) -> Unit) { scope.launch { if (!whole()) notice(failure?.message.orEmpty()) else place.lost(list?.rows.orEmpty()).onSuccess(then).onFailure { notice(it.message.orEmpty()); then(emptyList()) } } }
    /** Takes out what was watched: with YouTube's own command where it sent one, otherwise each of those that are known to be. */
    fun removeWatched(seen: Set<String>, none: () -> Unit) { val clears = known?.facts?.clears; fun over(row: ListRow) = row.video.watched >= SEEN_WHOLE || row.video.id in seen
        if (clears != null) { change({ it.copy(rows = it.rows.filterNot(::over)) }, ::again) { place.obey(clears) }; return }
        scope.launch { if (!whole()) { notice(failure?.message.orEmpty()); return@launch }; val gone = list?.rows.orEmpty().filter(::over); if (gone.isEmpty()) none() else remove(gone) } }
    fun delete(then: () -> Unit) { if (going) return; going = true; scope.launch { gate.withLock { place.throwAway() }.onSuccess { onChanged(); then() }.onFailure { notice(it.message.orEmpty()) }; going = false } }
}
/** Of a hundred: from here on a video counts as watched. */
private const val SEEN_WHOLE = 90
