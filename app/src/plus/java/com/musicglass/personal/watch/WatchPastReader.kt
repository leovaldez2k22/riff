package com.musicglass.personal.watch

import androidx.compose.runtime.Immutable
import com.musicglass.personal.R
import com.musicglass.personal.string
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.format.TextStyle
import java.time.temporal.ChronoField
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * Reads the history of the account. The reader of ordinary pages passes over every "header", and with them the days; here
 * they are what holds the list together. As there, an unknown answer is an empty page and never a crash.
 */

/** One thing that was watched, and what makes YouTube forget it. */
@Immutable internal data class PastEntry(val item: WatchItem, val forget: String? = null) {
    val id: String get() = when (item) { is WatchVideo -> item.id; is WatchShort -> item.id; else -> item.key }
    /** A Short, whichever way YouTube lists it. */
    val brief: Boolean get() = item is WatchShort || (item as? WatchVideo)?.short == true
}
/** A day as YouTube names it; without a name where an answer only goes on with the day before it. */
@Immutable internal data class PastDay(val title: String, val entries: List<PastEntry>)
/** What YouTube's own search inside the history is asked with. */
@Immutable internal data class PastSeek(val browseId: String, val params: String?)
/** [clear], [pause] and [resume] are what the buttons beside the list do. The last one is only there while the history is paused. */
@Immutable internal data class PastPage(val days: List<PastDay> = emptyList(), val next: String? = null, val clear: String? = null, val pause: String? = null, val resume: String? = null, val seek: PastSeek? = null)

private val SEEN_KINDS = setOf("videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "lockupViewModel", "shortsLockupViewModel", "reelItemRenderer")
/** Not the list itself. */
private val BESIDE = setOf("header", "menu", "topbar", "frameworkUpdates", "responseContext", "engagementPanels", "secondaryContents", "overlay", "adSlotRenderer", "promotedVideoRenderer")

internal fun readPast(root: JsonElement?): PastPage {
    val days = mutableListOf<Pair<String, MutableList<PastEntry>>>(); var next: String? = null
    fun open(title: String) = mutableListOf<PastEntry>().also { days += title to it }
    fun visit(node: JsonElement?, into: MutableList<PastEntry>?) {
        when (node) {
            is JsonArray -> node.forEach { visit(it, into) }
            is JsonObject -> node.forEach { (name, value) -> when (name) {
                in BESIDE -> Unit
                in SEEN_KINDS -> readPastItem(name, value)?.takeIf { it is WatchVideo || it is WatchShort }?.let { (into ?: days.lastOrNull()?.second ?: open("")).add(PastEntry(it, forgets(value))) }
                "itemSectionRenderer" -> visit(value["contents"], open(words(value["header"].first("title")).trim())).also { value["continuations"]?.let { more -> visit(more, null) } }
                "continuationItemRenderer" -> tokenAfter(value)?.let { next = it }
                "nextContinuationData" -> value["continuation"].string?.let { next = it }
                else -> visit(value, into)
            } }
            else -> Unit
        }
    }
    visit(root, null)
    val buttons = readPastButtons(root); val field = root.first("searchBoxRenderer").first("browseEndpoint")
    return PastPage(days.map { (title, all) -> PastDay(title, all.distinctBy { it.item.key }) }.filter { it.entries.isNotEmpty() }, next, buttons.of("DELETE"), buttons.of("PAUSE"), buttons.of("PLAY"), field["browseId"].string?.let { PastSeek(it, field["params"].string) })
}

/** "Remove from history" in the menu of an entry, in the older and the newer of YouTube's shapes; in the newer it may ask first. */
private fun forgets(node: JsonElement): String? = node.every("menuServiceItemRenderer").firstOrNull { isBin(it["icon"]["iconType"].string) }.first("feedbackToken").string
    ?: node.every("listItemViewModel").firstOrNull { isBin(it["leadingImage"].first("imageName").string) }.first("feedbackToken").string
private fun isBin(sign: String?) = sign != null && (sign.startsWith("DELETE") || sign.startsWith("TRASH"))

private class PastButton(val sign: String, val about: String, val token: String?)
private fun List<PastButton>.of(sign: String): String? = firstOrNull { it.sign.startsWith(sign) }?.token
/** Clear and pause stand there twice, for what was watched and for what was searched; only the first pair is wanted, and never the second for it. */
private fun readPastButtons(root: JsonElement?): List<PastButton> {
    val pairs = mutableListOf<MutableList<PastButton>>()
    root.first("browseFeedActionsRenderer")["contents"].list.mapNotNull { it["buttonRenderer"] }.forEach { one -> val sign = one["icon"]["iconType"].string.orEmpty().let { said -> PAST_SIGNS.firstOrNull { said.startsWith(it) } } ?: return@forEach
        val button = PastButton(sign, one["targetId"].string.orEmpty(), one.first("confirmDialogEndpoint").first("feedbackToken").string ?: one.first("feedbackToken").string)
        val last = pairs.lastOrNull(); if (last == null || last.any { (it.sign == "DELETE") == (sign == "DELETE") }) pairs += mutableListOf(button) else last += button }
    return pairs.firstOrNull { pair -> pair.any { "watch" in it.about } } ?: pairs.firstOrNull()?.takeIf { pair -> pair.none { "search" in it.about } }.orEmpty()
}
private val PAST_SIGNS = listOf("DELETE", "PAUSE", "PLAY")

/** [more] at the end of this page: a day that goes on, with its name again or without, stays one day. */
internal fun PastPage.then(more: PastPage): PastPage {
    val all = days.toMutableList()
    more.days.forEach { day -> val last = all.lastOrNull(); if (last != null && (day.title.isEmpty() || day.title == last.title)) all[all.lastIndex] = last.copy(entries = (last.entries + day.entries).distinctBy { it.item.key }) else all += day }
    val further = more.next.takeIf { it != next }; return copy(days = all, next = further)
}

/** For the log of a test build: how many of what came, and never what it is. */
internal fun pastShape(root: JsonElement?, page: PastPage): String { val all = page.days.flatMap { it.entries }
    val kinds = (SEEN_KINDS + listOf("itemSectionRenderer", "reelShelfRenderer", "messageRenderer")).map { it to root.every(it).size }.filter { it.second > 0 }.joinToString(",") { "${it.first}:${it.second}" }
    val logged = root["responseContext"].every("params").flatMap { it.list }.firstOrNull { it["key"].string == "logged_in" }.let { it["value"].string }?.take(1) ?: "?"
    return "days=${page.days.size} named=${page.days.count { it.title.isNotEmpty() }} videos=${all.count { !it.brief }} shorts=${all.count { it.brief }} nameless=${all.count { (it.item as? WatchVideo)?.channel?.isBlank() == true }} forgets=${all.count { it.forget != null }} next=${page.next != null} clear=${page.clear != null} pause=${page.pause != null} paused=${page.resume != null} seek=${page.seek != null} logged=$logged signin=${root["contents"].first("signInEndpoint") != null} kinds=$kinds" }

/** The date behind a day's name: "Today", "Monday", "Dec 20", "20 December 2024". Null for one that is not understood. */
internal fun dayOf(title: String, today: LocalDate, here: Locale = Locale.getDefault()): LocalDate? {
    val said = title.trim(); if (said.isEmpty()) return null; fun String.same() = equals(said, ignoreCase = true)
    if ("Today".same() || string(R.string.watch_day_today).same()) return today; if ("Yesterday".same() || string(R.string.watch_day_yesterday).same()) return today.minusDays(1)
    val tongues = listOf(Locale.ENGLISH, here).distinct()
    DayOfWeek.values().firstOrNull { day -> tongues.any { day.getDisplayName(TextStyle.FULL, it).same() || day.getDisplayName(TextStyle.FULL_STANDALONE, it).same() } }?.let { day -> val ago = (today.dayOfWeek.value - day.value + 7) % 7; return today.minusDays(if (ago == 0) 7L else ago.toLong()) }
    val plain = said.replace(",", " ").replace(".", " ").replace(Regex("\\s+"), " ").trim()
    for (tongue in tongues) for (form in DATES) try {
        val date = LocalDate.parse(plain, DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(form).apply { if ('u' !in form) parseDefaulting(ChronoField.YEAR, today.year.toLong()) }.toFormatter(tongue))
        return if ('u' !in form && date.isAfter(today)) date.minusYears(1) else date
    } catch (_: DateTimeParseException) { }
    return null
}
private val DATES = listOf("MMM d", "MMMM d", "d MMM", "d MMMM", "MMM d uuuu", "MMMM d uuuu", "d MMM uuuu", "d MMMM uuuu")

internal fun WatchPlace.day(zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
private fun WatchPlace.asEntry() = PastEntry(if (lengthMs in 1..SHORT_MS) WatchShort(video.id, video.title, channelId = video.channelId) else video)
/** What this phone wrote down itself, by day. */
internal fun pastOfPhone(places: List<WatchPlace>, today: LocalDate, zone: ZoneId): List<PastDay> = places.groupBy { it.day(zone) }.map { (day, those) -> PastDay(dayName(day, today), those.map { it.asEntry() }.distinctBy { it.item.key }) }

/**
 * YouTube's days with what this phone saw today: what YouTube has not listed yet, and what was watched after it was asked
 * ([since]), stands at the top, and nothing stands in a day twice.
 */
internal fun mergedPast(days: List<PastDay>, here: List<WatchPlace>, since: Long, today: LocalDate, zone: ZoneId): List<PastDay> {
    val first = days.firstOrNull(); val date = first?.let { dayOf(it.title, today) }; val now = first?.takeIf { date == today }
    // The first day may bear a name that is not understood: then what it holds is at least not told again.
    val known = first?.takeIf { date == null || date == today }?.entries.orEmpty().associateBy { it.id }
    val fresh = here.filter { it.day(zone) == today && (it.at > since || it.video.id !in known) }.distinctBy { it.video.id }; if (fresh.isEmpty()) return days
    val top = fresh.map { known[it.video.id] ?: it.asEntry() }; val ids = top.mapTo(HashSet()) { it.id }
    return if (now != null) listOf(now.copy(entries = top + now.entries.filter { it.id !in ids })) + days.drop(1) else listOf(PastDay(dayName(today, today), top)) + days
}

/** What of it is shown: only what fits every one of [words], and only videos or only Shorts when [brief] says so. */
internal fun List<PastDay>.fitting(words: String, brief: Boolean?, shorts: Boolean): List<PastDay> { val all = words.trim().split(' ').filter { it.isNotBlank() }; if (all.isEmpty() && brief == null && shorts) return this
    fun PastEntry.holds(word: String) = when (item) { is WatchVideo -> item.title.contains(word, ignoreCase = true) || item.channel.contains(word, ignoreCase = true); is WatchShort -> item.title.contains(word, ignoreCase = true); else -> false }
    return map { day -> day.copy(entries = day.entries.filter { one -> (shorts || !one.brief) && (brief == null || one.brief == brief) && all.all { one.holds(it) } }) }.filter { it.entries.isNotEmpty() } }
