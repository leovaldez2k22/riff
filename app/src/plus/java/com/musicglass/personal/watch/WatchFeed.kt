package com.musicglass.personal.watch

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What a list was when it was shown last, for as long as the new one is on its way; [keep] is told what came. */
internal class FeedMemory(val read: suspend () -> WatchPage?, val keep: suspend (WatchPage) -> Unit)

/** One list that comes in pages. [load] is given null for the first page and a page's own mark for the one after it. */
@Stable
internal class WatchFeed(private val scope: CoroutineScope, private val memory: FeedMemory? = null, private val load: suspend (String?) -> Result<WatchPage>) {
    var page by mutableStateOf<WatchPage?>(null); private set
    var loading by mutableStateOf(false); private set
    var failure by mutableStateOf<Throwable?>(null); private set
    private var turn = 0
    /** What is shown was kept from the last time, or is a part of what comes: the first page itself is still on its way. */
    var early = false; private set
    /** Whether the user has gone down the list already, and what is done when a list they have not gone down is changed for the new one. */
    var goneDown: () -> Boolean = { false }; var renewed: () -> Unit = {}

    /** Loads the first page unless it is there or on its way; [again] loads it anew and keeps the old one until then. */
    fun start(again: Boolean = false) { if (again || (page == null && !loading)) ask(null) }
    fun more() { val next = page?.next ?: return; if (!loading && failure == null) ask(next) }
    fun retry() { val next = page?.next; failure = null; if (page == null) ask(null) else if (next != null) ask(next) }

    private fun ask(token: String?) {
        val mine = ++turn; loading = true; failure = null
        if (token == null && page == null && memory != null) scope.launch { memory.read()?.let { if (mine == turn) before(it) } }
        scope.launch {
            val answer = load(token)
            // A newer request, such as a pull to refresh, replaced this one.
            if (mine != turn) return@launch
            answer.onSuccess { page = if (token != null) page.orEmpty().then(it) else comes(it.once()) }.onFailure { if (early) page = null; failure = it }
            early = false; loading = false
            if (token == null && memory != null) answer.getOrNull()?.let { memory.keep(it) }
        }
    }
    /** Something to look at until the first page is there; nothing once that has come. */
    fun before(some: WatchPage) { if (page == null && loading && some.items.isNotEmpty()) { page = some.once(); early = true } }
    /** The first page takes the place of what stood there before it. Under a finger nothing is changed: then it follows after what is there. */
    private fun comes(fresh: WatchPage): WatchPage { val was = page
        if (early && was != null && goneDown()) return was.then(fresh).copy(topics = fresh.topics)
        if (early) renewed(); return fresh }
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
    fresh.forEach { shelf -> val last = joined.lastOrNull(); if (last != null && !last.large && last.title.isEmpty() && shelf.title.isEmpty()) joined[joined.lastIndex] = last.copy(items = last.items + shelf.items) else joined += shelf }
    return copy(shelves = joined, next = more.next)
}
/** Without what the user hid: a video by its own id, or everything of a channel. */
internal fun WatchPage.without(hidden: Set<String>, shorts: Boolean = true): WatchPage = if (hidden.isEmpty() && shorts) this else copy(shelves = shelves.map { shelf -> shelf.copy(items = shelf.items.filterNot { item ->
    when (item) { is WatchVideo -> !shorts && item.short || item.id in hidden || item.channelId in hidden; is WatchShort -> !shorts || item.id in hidden || item.channelId in hidden; is WatchChannel -> item.id in hidden; is WatchPost -> item.authorId in hidden || item.shared?.authorId in hidden; is WatchPlaylist -> item.channelId in hidden; is WatchAside -> false } }) }.filter { it.items.isNotEmpty() })

/** Takes one from each list in turn, so no topic or channel stands in a block. */
internal fun <T> interleaved(lists: List<List<T>>): List<T> = buildList { for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) lists.forEach { list -> list.getOrNull(i)?.let(::add) } }
