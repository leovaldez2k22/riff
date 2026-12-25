package com.musicglass.personal.watch

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** One list that comes in pages. [load] is given null for the first page and a page's own mark for the one after it. */
@Stable
internal class WatchFeed(private val scope: CoroutineScope, private val load: suspend (String?) -> Result<WatchPage>) {
    var page by mutableStateOf<WatchPage?>(null); private set
    var loading by mutableStateOf(false); private set
    var failure by mutableStateOf<Throwable?>(null); private set
    private var turn = 0

    /** Loads the first page unless it is there or on its way; [again] loads it anew and keeps the old one until then. */
    fun start(again: Boolean = false) { if (again || (page == null && !loading)) ask(null) }
    fun more() { val next = page?.next ?: return; if (!loading && failure == null) ask(next) }
    fun retry() { val next = page?.next; failure = null; if (page == null) ask(null) else if (next != null) ask(next) }

    private fun ask(token: String?) {
        val mine = ++turn; loading = true; failure = null
        scope.launch {
            val answer = load(token)
            // A newer request, such as a pull to refresh, replaced this one.
            if (mine != turn) return@launch
            answer.onSuccess { page = if (token == null) it.once() else page.orEmpty().then(it) }.onFailure { failure = it }
            loading = false
        }
    }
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
