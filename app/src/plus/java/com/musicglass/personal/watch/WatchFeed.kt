package com.musicglass.personal.watch

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What a list was when it was shown last, for as long as the new one is on its way; [keep] is told what came. */
internal class FeedMemory(val read: suspend () -> WatchPage?, val keep: suspend (WatchPage) -> Unit)

/**
 * One list that comes in pages. [load] is given null for the first page and a page's own mark for the one after it. A list that
 * [mixes] is in no order of its own, as Home is: what stood at its top the last time makes room there for something else.
 */
@Stable
internal class WatchFeed(private val scope: CoroutineScope, private val memory: FeedMemory? = null, private val mixes: Boolean = false, private val now: () -> Long = System::nanoTime, private val load: suspend (String?) -> Result<WatchPage>) {
    var page by mutableStateOf<WatchPage?>(null); private set
    var loading by mutableStateOf(false); private set
    var failure by mutableStateOf<Throwable?>(null); private set
    /** The first page is asked for again while the old one is still shown. */
    var refreshing by mutableStateOf(false); private set
    /** Told when that brought nothing; the old page stays. */
    var refused: ((Throwable) -> Unit)? = null
    private var turn = 0; private var cameAt = 0L; private var stood = emptySet<String>()
    /** What is shown was kept from the last time, or is a part of what comes: the first page itself is still on its way. */
    var early = false; private set
    /** Whether the user has gone down the list already, and what is done when a list they have not gone down is changed for the new one. */
    var goneDown: () -> Boolean = { false }; var renewed: () -> Unit = {}

    /** Loads the first page unless it is there or on its way; [again] loads it anew and keeps the old one until then. */
    fun start(again: Boolean = false) { if (again || (page == null && !loading)) ask(null, again) }
    /** Come back to after a while, it is loaded anew: soon where the user is at its top, and only much later where they had gone down it. */
    fun startOld() { if (page != null && !loading && (now() - cameAt) / 1_000_000 > if (goneDown()) LEFT_MS else OLD_MS) ask(null, true) }
    fun more() { val next = page?.next ?: return; if (!loading && failure == null) ask(next) }
    fun retry() { val next = page?.next; failure = null; if (page == null) ask(null) else if (next != null) ask(next) }

    private fun ask(token: String?, again: Boolean = false) {
        val mine = ++turn; loading = true; failure = null; refreshing = again && page != null; if (token == null) page?.let(::stands)
        if (token == null && page == null && memory != null) scope.launch { memory.read()?.let { if (mine == turn) { stands(it); before(it) } } }
        scope.launch {
            val answer = load(token)
            // A newer request, such as a pull to refresh, replaced this one.
            if (mine != turn) return@launch
            val first = if (token == null) answer.getOrNull()?.once()?.let { if (mixes) it.behind(stood) else it } else null
            answer.onSuccess { page = if (first == null) page.orEmpty().then(it) else comes(first, again) }.onFailure { val tell = refused; if (early) page = null; if (again && page != null && tell != null) tell(it) else failure = it }
            early = false; loading = false; refreshing = false; if (first != null) { cameAt = now(); memory?.keep(first) }
        }
    }
    /** Something to look at until the first page is there; nothing once that has come. */
    fun before(some: WatchPage) { if (page == null && loading && some.items.isNotEmpty()) { page = some.once(); early = true } }
    /** The first page takes the place of what stood there before it. Under a finger nothing is changed: then it follows after what is there. */
    private fun comes(fresh: WatchPage, again: Boolean): WatchPage { val was = page
        if (!again && early && was != null && goneDown()) return was.then(fresh).copy(topics = fresh.topics)
        // Asked for by the user, it is shown from its top: else the list would hold on to the video that was there before.
        if (was != null) renewed(); return fresh }
    private fun stands(shown: WatchPage) { if (mixes) stood = shown.items.take(TOP).mapTo(HashSet()) { it.key } }
    private companion object { const val TOP = 12; const val OLD_MS = 1_800_000L; const val LEFT_MS = 10_800_000L }
}

private fun WatchPage?.orEmpty() = this ?: WatchPage()
/** One of each: two topics or two channels can bring the same video, and a list cannot show it twice. */
internal fun WatchPage.once(): WatchPage { val known = HashSet<String>(); return copy(shelves = shelves.map { shelf -> shelf.copy(items = shelf.items.filter { known.add(it.key) }) }.filter { it.items.isNotEmpty() }) }
/** [more] at the end of this page, without what it already holds. A page that brings nothing new is the last. */
internal fun WatchPage.then(more: WatchPage): WatchPage {
    val known = items.mapTo(HashSet()) { it.key }
    val fresh = more.shelves.map { it.copy(items = it.items.filter { item -> known.add(item.key) }) }.filter { it.items.isNotEmpty() }
    if (fresh.isEmpty()) return copy(next = more.next.takeIf { it != next })
    val joined = shelves.toMutableList()
    fresh.forEach { shelf -> val last = joined.lastOrNull(); if (last != null && !last.large && last.title.isEmpty() && shelf.title.isEmpty() && last.section == null && shelf.section == null) joined[joined.lastIndex] = last.copy(items = last.items + shelf.items) else joined += shelf }
    return copy(shelves = joined, next = more.next)
}
/** The same page with [stood] behind everything else, in the rows that have no name of their own. */
internal fun WatchPage.behind(stood: Set<String>): WatchPage { fun open(shelf: WatchShelf) = shelf.title.isEmpty() && !shelf.large && shelf.section == null
    val (old, new) = shelves.filter(::open).flatMap { it.items }.partition { it.key in stood }; if (old.isEmpty() || new.isEmpty()) return this
    val turned = (new + old).iterator(); return copy(shelves = shelves.map { shelf -> if (open(shelf)) shelf.copy(items = shelf.items.map { turned.next() }) else shelf }) }
/** Without what the user hid: a video by its own id, or everything of a channel. */
internal fun WatchPage.without(hidden: Set<String>, shorts: Boolean = true): WatchPage = if (hidden.isEmpty() && shorts) this else copy(shelves = shelves.map { shelf -> shelf.copy(items = shelf.items.filterNot { item ->
    when (item) { is WatchVideo -> !shorts && item.short || item.id in hidden || item.channelId in hidden; is WatchShort -> !shorts || item.id in hidden || item.channelId in hidden; is WatchChannel -> item.id in hidden; is WatchPost -> item.authorId in hidden || item.shared?.authorId in hidden; is WatchPlaylist -> item.channelId in hidden; is WatchAside -> false } }) }.filter { it.items.isNotEmpty() })

/** Takes one from each list in turn, so no topic or channel stands in a block. */
internal fun <T> interleaved(lists: List<List<T>>): List<T> = buildList { for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) lists.forEach { list -> list.getOrNull(i)?.let(::add) } }
