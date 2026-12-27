package com.musicglass.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

/**
 * 0.51.0, as on the phone (owner, 26 and 27 December 2026): a YouTube or YouTube Music playlist whose link was pasted is
 * looked through and then saved to the account itself, as a playlist of the user's own: a copy, which nobody else can
 * change or delete.
 */
internal sealed interface PastedLink {
    data class Playlist(val id: String) : PastedLink
    /** What YouTube makes up as it goes has no end, and is another one for everybody. */
    data object Mix : PastedLink
    data object None : PastedLink
}

/** An address, also without its "https://", as it is copied from some browsers. */
private val ADDRESS = Regex("(?<![\\w.@-])(?:(?:www|m|music)\\.)?(?:youtube\\.com|youtu\\.be)/[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
private val LIST = Regex("[?&]list=([A-Za-z0-9_-]{2,198})(?=[&#]|$)")
private val PAGE = Regex("/browse/VL([A-Za-z0-9_-]{2,198})(?=[/?#]|$)")
private val WATCHABLE = Regex("[A-Za-z0-9_-]{11}")
private fun isMix(id: String) = id.startsWith("RD") && !id.startsWith("RDCLAK")

/** The playlist the first link with one in [text] leads to. A link to a song that plays inside a playlist counts. */
internal fun playlistIn(text: String): PastedLink {
    var mix = false
    for (found in ADDRESS.findAll(text.take(PASTED_LONGEST))) {
        val address = found.value.trimEnd { it in ".,!?;:)]}" }
        val id = (LIST.find(address) ?: PAGE.find(address))?.groupValues?.get(1)?.removePrefix("VL") ?: continue
        if (isMix(id)) mix = true else return PastedLink.Playlist(id)
    }
    return if (mix) PastedLink.Mix else PastedLink.None
}
internal const val PASTED_LONGEST = 2_000

/** One video of a pasted playlist. */
internal data class LinkedSong(val id: String, val title: String, val by: String = "", val length: String = "")
/** One page of it: its own rows in order, how many nobody can watch any more, and where it goes on. */
internal data class LinkedPage(val name: String, val songs: List<LinkedSong>, val lost: Int = 0, val next: String? = null)
/** The whole playlist as it was read. [cut]: it goes on after [LINKED_MOST]. */
internal data class LinkedPlaylist(val name: String, val songs: List<LinkedSong>, val lost: Int = 0, val cut: Boolean = false)

/** YouTube itself puts no more into one playlist. */
internal const val LINKED_MOST = 5_000
/** So many go into one request. */
internal const val LINKED_AT_ONCE = 50
private const val PAGES = 80
/** Asks YouTube to list also what is private or deleted, so that it can be counted. */
internal const val WITH_LOST = "wgYCCAA="

private val ROWS = setOf("playlistVideoRenderer", "lockupViewModel")
private val MORE = setOf("continuationItemRenderer", "continuationItemViewModel")
private fun JsonElement.children(): Collection<JsonElement> = when (this) { is JsonObject -> values; is JsonArray -> this; else -> emptyList() }
private fun rowsIn(node: JsonElement): JsonArray? = if (node is JsonArray && node.any { (it as? JsonObject)?.keys?.any(ROWS::contains) == true }) node
    else node.children().firstNotNullOfOrNull(::rowsIn)
private fun JsonElement.first(name: String): JsonElement? = (this as? JsonObject)?.get(name) ?: children().firstNotNullOfOrNull { it.first(name) }
private fun words(node: JsonElement?): String = ((node as? JsonObject)?.get("content")?.textOrNull ?: catalogText(node)).trim()

private fun oldRow(node: JsonObject): LinkedSong? {
    val id = node["videoId"]?.textOrNull ?: return null; val by = words(node["shortBylineText"]); val length = words(node["lengthText"])
    return LinkedSong(id, words(node["title"]).ifBlank { return null }, by, length)
}
private fun newRow(node: JsonObject): LinkedSong? {
    if (node["contentType"]?.textOrNull !in setOf(null, "LOCKUP_CONTENT_TYPE_VIDEO", "LOCKUP_CONTENT_TYPE_EPISODE")) return null
    val id = node["contentId"]?.textOrNull ?: return null; val about = node["metadata"]?.first("lockupMetadataViewModel") as? JsonObject ?: return null
    val by = (about["metadata"]?.first("metadataRows") as? JsonArray)?.firstOrNull()?.first("metadataParts")?.let { (it as? JsonArray)?.firstOrNull()?.first("text") }
    val length = node["contentImage"]?.first("thumbnailBadgeViewModel")?.let { (it as? JsonObject)?.get("text")?.textOrNull }.orEmpty()
    return LinkedSong(id, words(about["title"]).ifBlank { return null }, words(by), length)
}

/**
 * A page of a playlist as YouTube's own site sends it, in its old and its new form. Only the list itself counts: what
 * YouTube proposes below it stands in a row of its own, and so does the word where that one goes on.
 */
internal fun parseLinkedPage(root: JsonElement): LinkedPage {
    val name = ((root as? JsonObject)?.get("metadata")?.first("playlistMetadataRenderer") as? JsonObject)?.get("title")?.textOrNull.orEmpty().trim()
    val items = rowsIn(root) ?: return LinkedPage(name, emptyList())
    val songs = ArrayList<LinkedSong>(); var lost = 0; var next: String? = null
    for (item in items) {
        val (kind, node) = (item as? JsonObject)?.entries?.firstOrNull { it.key in ROWS || it.key in MORE } ?: continue
        if (kind in MORE) { next = (node.first("continuationCommand")?.first("token"))?.textOrNull?.takeIf { it.length in 1..32_768 }; continue }
        val song = (node as? JsonObject)?.let { if (kind == "lockupViewModel") newRow(it) else oldRow(it) } ?: continue
        // A video that is private or gone has neither a length nor a maker.
        if (!WATCHABLE.matches(song.id) || song.by.isBlank() && song.length.isBlank()) lost++ else songs += song
    }
    return LinkedPage(name, songs, lost, next)
}

internal class PlaylistLinkProblem(message: String) : IllegalStateException(message)
internal const val LINK_HIDDEN = "YouTube shows no songs for this link. The playlist may be private, empty or deleted."
internal const val LINK_LOST = "Every video in this playlist is private or deleted."
internal const val LINK_MIX = "This is a mix, which YouTube makes up as it plays, so it cannot be copied. Paste the link of a playlist."
internal const val LINK_NONE = "There is no YouTube playlist in this text. Paste a link that has \"list=\" in it."

/** Every video of a playlist in its order, page after page; [page] is given the token of the one before. */
internal suspend fun readLinked(page: suspend (String?) -> LinkedPage, progress: (Int) -> Unit = {}): LinkedPlaylist {
    val songs = ArrayList<LinkedSong>(); val asked = HashSet<String>(); var name = ""; var lost = 0; var token: String? = null; var pages = 0; var cut = false
    do {
        val got = page(token); if (pages == 0) name = got.name
        songs += got.songs; lost += got.lost; pages++; progress(songs.size)
        token = got.next?.takeIf(asked::add)
        if (token != null && (songs.size + lost >= LINKED_MOST || pages >= PAGES)) { cut = true; token = null }
    } while (token != null)
    if (songs.isEmpty()) throw PlaylistLinkProblem(if (lost == 0) LINK_HIDDEN else LINK_LOST)
    return LinkedPlaylist(name, songs.take(LINKED_MOST), lost, cut || songs.size > LINKED_MOST)
}

/** Where a copy is written: the account in the app, made up in tests. [read] tells what is in the new playlist by now. */
internal class LinkTarget(val make: suspend (String, List<String>) -> Result<String>, val add: suspend (String, List<String>) -> Result<Unit>, val read: suspend (String) -> List<String>)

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
    suspend fun run(progress: (Int) -> Unit = {}) {
        fun moved() { if (!still()) throw CancellationException("Account changed") }
        moved()
        val list = made ?: left.take(LINKED_AT_ONCE).let { few -> target.make(name, few).getOrThrow().also { made = it; left = left.drop(few.size); progress(done) } }
        if (unsure) { left = stillWanted(ids, target.read(list)); unsure = false; progress(done) }
        while (left.isNotEmpty()) {
            moved(); val few = left.take(LINKED_AT_ONCE)
            // Stopped in the middle of a request, it is not known either whether these songs arrived.
            unsure = true
            target.add(list, few).onFailure { unsure = it is AccountMutationUnconfirmed; throw it }
            unsure = false; left = left.drop(few.size); progress(done)
        }
    }
}

/** What stands on the page. It stays while the app is open, so a copy goes on, and is found again, when the page is left. */
internal data class PlaylistLinkView(
    /** Each look at a link is another one: the page starts over with its name. */
    val serial: Int = 0,
    val list: LinkedPlaylist? = null,
    /** The places in the list that are left out. */
    val without: Set<Int> = emptySet(),
    val problem: String? = null,
    val reading: Boolean = false,
    val saving: Boolean = false,
    val count: Int = 0,
    /** The copy was begun under this name, so its songs and its name stand. */
    val begun: String? = null,
    /** The finished copy's page. */
    val saved: String? = null,
) { val chosen: Int get() = (list?.songs?.size ?: 0) - without.size }

internal sealed interface PlaylistLinkAction {
    data class Look(val text: String) : PlaylistLinkAction
    data class Turn(val place: Int) : PlaylistLinkAction
    data object TurnAll : PlaylistLinkAction
    /** Begins the copy, or goes on with one that stopped. */
    data class Save(val name: String, val expected: AccountToken) : PlaylistLinkAction
    data object Stop : PlaylistLinkAction
    data object Clear : PlaylistLinkAction
}
