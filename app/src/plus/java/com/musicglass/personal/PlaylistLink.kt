package com.musicglass.personal

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.watch.ListRow
import com.musicglass.personal.watch.OwnList
import com.musicglass.personal.watch.WITH_LOST
import com.musicglass.personal.watch.WatchActs
import com.musicglass.personal.watch.WatchCatalog
import com.musicglass.personal.watch.isMix
import com.musicglass.personal.watch.isVideoId
import com.musicglass.personal.watch.putIn
import com.musicglass.personal.watch.readOwnList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 1.0 (owner, 26 December 2026): a YouTube or YouTube Music playlist whose link was pasted is looked through and then
 * saved to the account itself, as a playlist of the user's own: a copy, which nobody else can change or delete.
 */
internal sealed interface PastedLink {
    data class Playlist(val id: String) : PastedLink
    /** What YouTube makes up as it goes has no end, and is another one for everybody. */
    data object Mix : PastedLink
    data object None : PastedLink
}

/** An address, also without its "https://", as it is copied from some browsers. */
private val ADDRESS = Regex("(?<![\\w.@-])(?:(?:www|m|music)\\.)?(?:youtube\\.com|youtu\\.be)/[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
private val LIST = Regex("[?&]list=([A-Za-z0-9_-]{2,200})(?=[&#]|$)")
private val PAGE = Regex("/browse/VL([A-Za-z0-9_-]{2,200})(?=[/?#]|$)")

/** The playlist the first link with one in [text] leads to. A link to a song that plays inside a playlist counts. */
internal fun playlistIn(text: String): PastedLink {
    var mix = false
    for (found in ADDRESS.findAll(text)) {
        val address = found.value.trimEnd { it in ".,!?;:)]}" }
        val id = (LIST.find(address) ?: PAGE.find(address))?.groupValues?.get(1)?.removePrefix("VL") ?: continue
        if (isMix(id)) mix = true else return PastedLink.Playlist(id)
    }
    return if (mix) PastedLink.Mix else PastedLink.None
}

/** A playlist as it was read. [lost]: how many of it nobody can watch any more; [cut]: it goes on after [LINKED_MOST]. */
internal data class LinkedList(val name: String, val rows: List<ListRow>, val lost: Int = 0, val cut: Boolean = false)

/** YouTube itself puts no more into one playlist. */
internal const val LINKED_MOST = 5_000
/** So many go into one request. */
internal const val LINKED_AT_ONCE = 50
private const val PAGES = 80

private fun gone(row: ListRow) = row.video.run { !isVideoId(id) || seconds == 0 && channel.isBlank() && !live && !upcoming }

/** Every video of a playlist in its order, page after page; [page] is given the token of the one before. */
internal suspend fun readLinked(page: suspend (String?) -> Result<OwnList>, progress: (Int) -> Unit = {}): Result<LinkedList> {
    val rows = ArrayList<ListRow>(); val asked = HashSet<String>(); var name = ""; var token: String? = null; var pages = 0; var cut = false
    do {
        val got = page(token).getOrElse { return Result.failure(it) }
        if (pages == 0) name = got.name
        rows += got.rows; progress(rows.size); pages++
        token = got.next?.takeIf(asked::add)
        if (token != null && (rows.size >= LINKED_MOST || pages >= PAGES)) { cut = true; token = null }
    } while (token != null)
    val here = rows.filterNot(::gone)
    if (here.isEmpty()) return Result.failure(IllegalStateException(string(if (rows.isEmpty()) R.string.link_list_hidden else R.string.link_list_lost)))
    return Result.success(LinkedList(name, here.take(LINKED_MOST), rows.size - here.size, cut || here.size > LINKED_MOST))
}

/** Where a copy is written: YouTube in the app, made up in tests. [read] tells what is in the new playlist by now. */
internal class LinkTarget(val make: suspend (String, List<String>) -> Result<String>, val add: suspend (String, List<String>) -> Result<Unit>, val read: suspend (String) -> Result<List<String>>)

/** What of [wanted] is not [there] yet, in its order; one that is wanted twice has to be there twice. */
internal fun stillWanted(wanted: List<String>, there: List<String>): List<String> {
    val left = there.groupingBy { it }.eachCount().toMutableMap()
    return wanted.filter { id -> val n = left[id] ?: 0; if (n > 0) { left[id] = n - 1; false } else true }
}

/**
 * One copy to the account. Nothing is sent twice on a guess: the playlist is made once, and after a request that nobody
 * answered it is read before anything more goes into it, so that no song lands there two times.
 */
internal class LinkCopy(private val name: String, private val ids: List<String>, private val target: LinkTarget, private val still: () -> Boolean) {
    /** The new playlist, once YouTube named it. */
    var made: String? = null; private set
    private var left = ids; private var unsure = false
    val done: Int get() = ids.size - left.size
    /** Goes on where it stopped. */
    suspend fun run(progress: (Int) -> Unit = {}): Result<Unit> {
        fun moved() = check(still()) { string(R.string.account_changed) }
        return suspendCatching {
            moved()
            val list = made ?: left.take(LINKED_AT_ONCE).let { few -> target.make(name, few).getOrThrow().also { made = it; left = left.drop(few.size); progress(done) } }
            if (unsure) { left = stillWanted(ids, target.read(list).getOrThrow()); unsure = false; progress(done) }
            while (left.isNotEmpty()) {
                moved(); val few = left.take(LINKED_AT_ONCE)
                target.add(list, few).onFailure { unsure = it is MutationUnconfirmed; throw it }
                left = left.drop(few.size); progress(done)
            }
        }
    }
}

/** What stands on the page. It lives as long as the app, so a copy goes on, and is found again, when the page is left. */
@Stable internal class PlaylistLinkDesk(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) {
    var text by mutableStateOf(""); private set
    var name by mutableStateOf("")
    var list by mutableStateOf<LinkedList?>(null); private set
    /** The places in the list that are left out. */
    var without by mutableStateOf<Set<Int>>(emptySet()); private set
    var problem by mutableStateOf<String?>(null); private set
    var reading by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set
    var count by mutableIntStateOf(0); private set
    /** The finished copy: its address in Riff. */
    var saved by mutableStateOf<String?>(null); private set
    /** The copy was begun, so its songs and its name stand. */
    var begun by mutableStateOf(false); private set
    private var copy: LinkCopy? = null; private var job: Job? = null; private var revision: Int? = null
    val chosen: Int get() = (list?.rows?.size ?: 0) - without.size

    fun write(words: String) { if (saving) return; if (words != text) { clear(); text = words } }
    fun turn(place: Int) { if (!begun) without = if (place in without) without - place else without + place }
    fun turnAll() { if (!begun) without = if (without.isEmpty()) list?.rows.orEmpty().indices.toSet() else emptySet() }
    fun clear() { job?.cancel(); job = null; copy = null; text = ""; name = ""; list = null; without = emptySet(); problem = null; reading = false; saving = false; count = 0; saved = null; begun = false }
    /** Another account must neither see nor finish what this one began. */
    fun owner(now: Int) { if (revision != null && revision != now) clear(); revision = now }

    fun look(page: (String) -> suspend (String?) -> Result<OwnList>) {
        if (saving) return
        val words = text; val link = playlistIn(words)
        clear(); text = words
        if (link !is PastedLink.Playlist) { problem = string(if (link == PastedLink.Mix) R.string.link_mix else R.string.link_none); return }
        reading = true
        job = scope.launch {
            readLinked(page(link.id)) { count = it }.onSuccess { list = it; name = it.name.take(PLAYLIST_TITLE_LIMIT) }
                .onFailure { problem = it.message?.takeIf(String::isNotBlank) ?: string(R.string.link_list_hidden) }
            count = 0; reading = false
        }
    }
    fun save(target: LinkTarget, still: () -> Boolean, after: () -> Unit) {
        val rows = list?.rows ?: return; if (saving || saved != null || chosen == 0 || name.isBlank()) return
        val one = copy ?: LinkCopy(name.trim(), rows.filterIndexed { at, _ -> at !in without }.map { it.video.id }, target, still).also { copy = it }
        problem = null; saving = true; begun = true; count = one.done
        job = scope.launch {
            val answer = one.run { count = it }
            answer.onSuccess { saved = "VL" + one.made!!.removePrefix("VL") }.onFailure { e ->
                problem = e.message?.takeIf(String::isNotBlank) ?: string(R.string.could_not_update_playlist)
                // Nothing was made, so everything can be changed again.
                if (one.made == null) { copy = null; begun = false }
            }
            saving = false; if (one.made != null) after()
        }
    }
    companion object { val shared by lazy { PlaylistLinkDesk() } }
}

/** Read as the account that is signed in, so that its own private playlists open too; without one, as nobody. */
internal fun linkedPages(provider: YouTubeMusicProvider): (String) -> suspend (String?) -> Result<OwnList> {
    val catalog = WatchCatalog(provider.sessionManager)
    return { id -> { token -> catalog.playlist(id, token, ::readOwnList, WITH_LOST) } }
}
/** Listen has always made and filled playlists of the account, so this does not wait for Watch's own changes to be let out. */
internal fun linkedTarget(provider: YouTubeMusicProvider): LinkTarget {
    val acts = WatchActs(provider.sessionManager, allowed = true); val pages = linkedPages(provider)
    return LinkTarget({ name, ids -> acts.makeList(name, "PRIVATE", ids) }, { list, ids -> acts.putIn(list, ids, twice = true) }, { list ->
        val there = ArrayList<String>(); val asked = HashSet<String>(); var token: String? = null
        suspendCatching { do { val page = pages(list)(token).getOrThrow(); page.rows.mapTo(there) { it.video.id }; token = page.next?.takeIf(asked::add) } while (token != null); there } })
}
