package com.musicglass.personal

import androidx.compose.runtime.*

/** One list of records as far as it is loaded. [next] brings the following page. */
internal data class RecordPage(val cards: List<ProviderHomeCard>, val next: String?, val tokens: PageTokens)

/**
 * An artist's records behind "See all": YouTube's two kinds in its orders, each list asked for once and then kept.
 * [loadPage] answers one page for a token, null for the page the link leads to.
 */
@Stable internal class RecordWall(private val loadPage: suspend (String?) -> Result<CatalogPage>) {
    var kinds by mutableStateOf<List<RecordKind>>(emptyList()); private set
    /** The kind shown, by its place in [kinds]. */
    var kind by mutableIntStateOf(0); private set
    var list by mutableStateOf<RecordPage?>(null); private set
    /** The order [list] is in; null for the one YouTube chose. */
    var order by mutableStateOf<RecordOrder?>(null); private set
    var loading by mutableStateOf(true); private set
    var problem by mutableStateOf<String?>(null); private set
    /** More records could not be had; the ones shown stay. */
    var moreProblem by mutableStateOf<String?>(null); private set
    private val lists = HashMap<String, RecordPage>()
    private val orders = HashMap<Int, Map<RecordOrder, String>>()
    private var at = ""
    private var asked = 0

    fun offers(order: RecordOrder): Boolean = order == RecordOrder.Colour || orders[kind]?.containsKey(order) == true

    private suspend fun fetched(token: String?, of: Int? = null): RecordPage = lists[token.orEmpty()] ?: loadPage(token).getOrThrow().let { p ->
        p.records?.let { choices ->
            if (kinds.isEmpty()) { kinds = choices.kinds; kind = choices.kinds.indexOfFirst { it.selected }.coerceAtLeast(0) }
            val about = choices.kinds.indexOfFirst { it.selected }.takeIf { it >= 0 } ?: of ?: kind
            if (choices.orders.isNotEmpty()) orders.getOrPut(about) { choices.orders }
        }
        val tokens = PageTokens()
        RecordPage(p.cards.distinctBy { it.key() }, tokens.next(p.next), tokens).also { lists[token.orEmpty()] = it }
    }

    /** Shows [kind] in [want], or in YouTube's own order where it does not offer that one. The list shown stays until then. */
    suspend fun show(wantKind: Int?, want: RecordOrder) {
        val mine = ++asked
        loading = true; problem = null; moreProblem = null
        try {
            var first: RecordPage? = null
            if (kinds.isEmpty() && orders.isEmpty() || lists.isEmpty()) first = fetched(null)
            val to = wantKind?.takeIf { it in kinds.indices } ?: kind
            val base = kinds.getOrNull(to)?.token?.takeIf { to != kinds.indexOfFirst(RecordKind::selected) }
            if (orders[to] == null && base != null) first = fetched(base, to)
            val token = orders[to]?.get(want)
            val result = if (token != null) fetched(token, to) else first ?: fetched(base, to)
            if (mine != asked) return
            kind = to; at = token ?: base.orEmpty(); list = result; order = want.takeIf { token != null }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { if (mine == asked) problem = e.message ?: string(R.string.collection_is_unavailable) }
        finally { if (mine == asked) loading = false }
    }

    suspend fun more() {
        val now = list ?: return; val token = now.next ?: return
        if (loading) return
        val mine = ++asked; val place = at
        loading = true; moreProblem = null
        try {
            loadPage(token).fold(onSuccess = { page ->
                // A record repeated on the next page is shown once, so a key never stands twice (item 1 of 0.46.0).
                val grown = RecordPage((now.cards + page.cards).distinctBy { it.key() }, now.tokens.next(page.next), now.tokens)
                lists[place] = grown
                if (mine == asked) list = grown
            }, onFailure = { if (mine == asked) moreProblem = it.message ?: string(R.string.could_not_load_more) })
        } finally { if (mine == asked) loading = false }
    }
}

/** How the posters stand: indices of one row, and what kind of row it is. */
internal data class PosterRow(val shape: Shape, val cards: List<Int>) { enum class Shape { One, Half, Equal, BigLeft, BigRight } }

/**
 * The wall: the first record across the whole width, two to six at half width (so that what follows comes out even), then
 * threes with a double-size one every other row, left and right in turn. [flat] has equal tiles only.
 */
internal fun posterRows(count: Int, flat: Boolean, columns: Int = 3, firstPage: Int = count): List<PosterRow> {
    if (flat || columns != 3) return (0 until count).chunked(columns).map { PosterRow(PosterRow.Shape.Equal, it) }
    if (count == 0) return emptyList()
    val out = mutableListOf(PosterRow(PosterRow.Shape.One, listOf(0)))
    var i = 1
    val halves = intArrayOf(2, 6, 4)[firstPage % 3]
    while (i < count && i <= halves) { out += PosterRow(PosterRow.Shape.Half, listOfNotNull(i, (i + 1).takeIf { it < count })); i += 2 }
    var turn = 0
    while (i < count) {
        val three = (i until minOf(i + 3, count)).toList()
        val shape = if (turn % 2 == 0 || three.size < 3) PosterRow.Shape.Equal else if (turn % 4 == 1) PosterRow.Shape.BigLeft else PosterRow.Shape.BigRight
        out += PosterRow(shape, three); i += 3; turn++
    }
    return out
}

/** "1st", "22nd" in the phone's language. */
internal fun ordinal(n: Int): String = android.icu.text.MessageFormat("{0,ordinal}", java.util.Locale.getDefault()).format(arrayOf<Any>(n))
