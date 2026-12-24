package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A podcast show as YouTube Music has it (feature 33): its own words, and its episodes a page at a time. */
@Immutable
internal data class ShowPage(
    val id: String, val title: String = "", val byline: String = "", val about: String = "", val picture: String? = null,
    val episodes: List<Episode> = emptyList(), val next: String? = null, val orders: List<ProviderSort> = emptyList(),
)

internal const val SHOW_LATEST = "Latest"
private val SHOW_ORDERS = listOf(SHOW_LATEST, "Oldest", "Popular")

/** The orders in the first chip's menu, each with its own token; "Creator provided" is left out. */
internal fun showOrders(root: JsonElement): List<ProviderSort> {
    val found = ArrayList<ProviderSort>()
    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                (node["menuNavigationItemRenderer"] as? JsonObject)?.let { item ->
                    val label = catalogText(item["text"]).trim()
                    val token = catalogRenderer(item["navigationEndpoint"], "reloadContinuationData")?.get("continuation")?.textOrNull
                    if (label in SHOW_ORDERS && token != null && found.none { it.label == label }) found += ProviderSort(label, token)
                }
                // The rows have menus too, and none of them holds an order.
                node.entries.filterNot { it.key == "musicMultiRowListItemRenderer" }.forEach { visit(it.value) }
            }
            is kotlinx.serialization.json.JsonArray -> node.forEach(::visit)
            else -> Unit
        }
    }
    visit(root)
    return found
}

internal fun showPage(id: String, page: DesktopCatalogPage): ShowPage {
    val root = page.raw?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }
    val header = root?.let { catalogRenderer(it, "musicResponsiveHeaderRenderer") }
    val title = catalogText(header?.get("title")).ifBlank { page.title }.trim()
    return ShowPage(id, title, catalogText(header?.get("straplineTextOne")).trim(), page.description, header?.get("thumbnail")?.let(::providerThumbnail) ?: page.artworkUrl,
        page.cards.mapNotNull { it.episode() }.distinctBy { it.id }.map { it.copy(show = it.show.ifBlank { title }, showId = it.showId ?: id) },
        page.next, root?.let(::showOrders).orEmpty())
}

private val AGO = Regex("""(\d+)\s*(min|m|hour|hr|h|day|d|week|wk|w|month|mo|year|yr|y)[a-z]*\s+ago""")
private val SHORT_DAY = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)
/** The day "2d ago", "Dec 14" or "Dec 4, 2023" means, as days since 1970; null where the words are not known. */
internal fun episodeDay(words: String?, now: LocalDateTime = LocalDateTime.now()): Long? {
    val text = words?.trim().orEmpty()
    if (text.isEmpty()) return null
    AGO.find(text.lowercase())?.let { found ->
        val n = found.groupValues[1].toLongOrNull()?.takeIf { it < 1000 } ?: return null
        return when (found.groupValues[2]) {
            "min", "m" -> now.minusMinutes(n)
            "hour", "hr", "h" -> now.minusHours(n)
            "day", "d" -> now.minusDays(n)
            "week", "wk", "w" -> now.minusWeeks(n)
            "month", "mo" -> now.minusMonths(n)
            else -> now.minusYears(n)
        }.toLocalDate().toEpochDay()
    }
    val today = now.toLocalDate()
    fun read(day: String) = runCatching { LocalDate.parse(day, SHORT_DAY) }.getOrNull()
    // Without a year it is the last such day, so in January "Dec 14" is last year's.
    val day = if (Regex(""",\s*\d{4}$""").containsMatchIn(text)) read(text) else read("$text, ${today.year}")?.let { if (it > today.plusDays(1)) it.minusYears(1) else it }
    return day?.toEpochDay()
}
/** What a day is called next to an episode, today being [today]. */
internal fun episodeDayWords(day: Long, today: Long = LocalDate.now().toEpochDay()): String = when (val ago = today - day) {
    in Long.MIN_VALUE..0 -> "Today"
    1L -> "Yesterday"
    in 2..13 -> "$ago days ago"
    else -> LocalDate.ofEpochDay(day).let { d -> d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.ofEpochDay(today).year) "MMM d" else "MMM d, yyyy", Locale.ENGLISH)) }
}

/** One open show page: what has been read of it, and in which order. */
@Stable
internal class ShowPageState(val id: String, private val read: suspend (String, String?) -> ShowPage) {
    var first by mutableStateOf<ShowPage?>(null); private set
    var order by mutableStateOf(SHOW_LATEST); private set
    var episodes by mutableStateOf(emptyList<Episode>()); private set
    var next by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    private var turn = 0

    suspend fun open() { if (first == null) load(null, fresh = true) }
    suspend fun order(label: String) {
        if (label == order && !failed) return
        val token = first?.orders?.firstOrNull { it.label == label }?.token ?: return
        order = label; episodes = emptyList(); next = null
        load(token, fresh = true)
    }
    suspend fun more() { if (!busy) next?.let { load(it, fresh = false) } }
    suspend fun again() { if (first == null) load(null, fresh = true) else if (episodes.isEmpty()) { val label = order; failed = true; order(label) } else more() }

    private suspend fun load(token: String?, fresh: Boolean) {
        val mine = ++turn
        busy = true; failed = false
        try {
            val page = read(id, token)
            if (mine != turn) return
            if (first == null) first = page
            episodes = if (fresh) page.episodes else (episodes + page.episodes).distinctBy { it.id }
            // A page that brought nothing new would be asked for for ever.
            next = page.next?.takeIf { it != token && page.episodes.isNotEmpty() }
        } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { if (mine == turn) failed = true } finally { if (mine == turn) busy = false }
    }
}
