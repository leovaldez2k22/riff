package com.musicglass.personal.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as Paper
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import com.musicglass.personal.R
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** A year of watching, as far as this phone knows it. */
internal data class YearTale(val year: Int, val wholeMs: Long, val videos: Int, val channels: List<Share>, val topics: List<Share>, val months: List<Long>, val best: Pair<LocalDate, Long>?, val row: Int, val days: Int, val first: WatchVideo?, val since: LocalDate?, val fromPast: Boolean) {
    val empty get() = wholeMs < 60_000L }
/** What YouTube's own history adds for the time before this phone counted: sums only. */
internal data class PastSum(val days: Map<Long, Long> = emptyMap(), val channels: Map<String, Pair<String, Long>> = emptyMap(), val videos: Int = 0) {
    fun body(): JsonObject = buildJsonObject { putJsonObject("days") { days.forEach { (day, ms) -> put("$day", ms) } }; put("videos", videos); putJsonArray("channels") { channels.entries.sortedByDescending { it.value.second }.take(KEPT).forEach { (id, one) -> add(buildJsonObject { put("id", id); put("name", one.first); put("ms", one.second) }) } } }
    companion object { private const val KEPT = 60
        fun of(body: JsonObject?): PastSum = if (body == null) PastSum() else PastSum((body["days"] as? JsonObject)?.entries.orEmpty().mapNotNull { (day, ms) -> (day.toLongOrNull() ?: return@mapNotNull null) to (ms.long ?: 0L) }.toMap(), body["channels"].list.mapNotNull { (it["id"].string ?: return@mapNotNull null) to (it["name"].string.orEmpty() to (it["ms"].long ?: 0L)) }.toMap(), body["videos"].long?.toInt() ?: 0) } }

/** Tells [year] from what was counted, [places] of its videos and [past] before that. */
internal fun yearOf(year: Int, spent: List<SpentOn>, places: List<WatchPlace>, past: PastSum = PastSum(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): YearTale {
    val mine = spent.filter { LocalDate.ofEpochDay(it.day).year == year }; val counted = mine.filterNot { it.channel.startsWith(TOPIC_SPENT) }; val earlier = past.days.filterKeys { LocalDate.ofEpochDay(it).year == year }
    val days = HashMap<Long, Long>(earlier); counted.forEach { days[it.day] = (days[it.day] ?: 0L) + it.ms }; val seen = places.filter { java.time.Instant.ofEpochMilli(it.at).atZone(zone).year == year }
    val before = if (earlier.isEmpty()) emptyList() else past.channels.map { (id, one) -> SpentOn(Long.MIN_VALUE, id, one.first, one.second) }; val months = LongArray(12); days.forEach { (day, ms) -> months[LocalDate.ofEpochDay(day).monthValue - 1] += ms }
    val best = days.entries.maxByOrNull { it.value }?.takeIf { it.value > 0 }
    return YearTale(year, days.values.sum(), seen.size + if (earlier.isEmpty()) 0 else past.videos, shares(counted + before, topics = false, most = Int.MAX_VALUE).filter { it.id != SHORTS_SPENT && it.name.isNotBlank() }.take(5), shares(mine, topics = true, most = Int.MAX_VALUE).filter { it.name.isNotBlank() }.take(5),
        months.toList(), best?.let { LocalDate.ofEpochDay(it.key) to it.value }, longestRow(days.filterValues { it > 0 }.keys), days.count { it.value > 0 }, seen.minByOrNull { it.at }?.video?.takeIf { it.title.isNotBlank() }, days.filterValues { it > 0 }.keys.minOrNull()?.let(LocalDate::ofEpochDay), earlier.isNotEmpty()) }

private const val PAST_ID = "past"
internal fun WatchStore.pastSum(scope: String, year: Int): PastSum = PastSum.of(thing(scope, ThingKind.Data, "$PAST_ID|$year")?.body)
internal fun WatchStore.tale(scope: String, year: Int): YearTale = yearOf(year, spent(scope, LocalDate.of(year, 1, 1).toEpochDay()), places(scope), pastSum(scope, year))
/** Days of YouTube's history summed up, of [year] and before [until], the first day this phone counted itself. */
internal fun PastSum.with(days: List<PastDay>, year: Int, until: Long, today: LocalDate): PastSum { val sums = HashMap(this.days); val who = HashMap(channels); var more = videos
    days.forEach { day -> val on = dayOf(day.title, today)?.takeIf { it.year == year && it.toEpochDay() < until } ?: return@forEach
        day.entries.forEach { entry -> val ms = entry.spentMs(); sums[on.toEpochDay()] = (sums[on.toEpochDay()] ?: 0L) + ms; more++; (entry.item as? WatchVideo)?.let { video -> video.channelId?.let { id -> who[id] = video.channel to ((who[id]?.second ?: 0L) + ms) } } } }
    return PastSum(sums, who, more) }
private const val PAGES_MOST = 120; private const val PAGE_RESTS_MS = 350L
/** Reads the account's history back to the first of January. It only reads. [onDay]: how far it is. False when it broke off before the end. */
internal suspend fun WatchModel.addPast(year: Int, onDay: (LocalDate) -> Unit): Boolean { val today = LocalDate.now(); val until = withContext(Dispatchers.IO) { store.spent(owner, LocalDate.of(year, 1, 1).toEpochDay()).minOfOrNull { it.day } } ?: (today.toEpochDay() + 1); val begins = LocalDate.of(year, 1, 1)
    var sum = PastSum(); var token: String? = null; var pages = 0; var whole = false; val told = HashSet<String>()
    while (pages < PAGES_MOST) { val page = (if (token == null) catalog.history() else catalog.history(token)).getOrNull() ?: break; pages++; sum = sum.with(page.days, year, until, today); val at = page.days.mapNotNull { dayOf(it.title, today) }.minOrNull(); at?.let(onDay)
        if (at != null && at < begins) { whole = true; break }; token = page.next?.takeIf(told::add); if (token == null) { whole = true; break }; delay(PAGE_RESTS_MS) }
    if (sum.videos > 0) { val body = sum.body(); withContext(Dispatchers.IO) { store.keep(owner, Thing(ThingKind.Data, "$PAST_ID|$year", body, System.currentTimeMillis())) } }
    return whole }

internal fun monthName(month: Int, short: Boolean = false): String = java.time.Month.of(month).getDisplayName(if (short) TextStyle.NARROW_STANDALONE else TextStyle.FULL_STANDALONE, Locale.getDefault())
internal fun dateWords(day: LocalDate): String = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))

/** The year on one picture, upright, to be shared. */
internal fun yearCard(tale: YearTale): Bitmap { val wide = 1080; val high = 1920; val out = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888); val paper = Paper(out); val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, wide.toFloat(), high.toFloat(), intArrayOf(0xFF3A0CA3.toInt(), 0xFFB5179E.toInt(), 0xFFF9844A.toInt()), null, Shader.TileMode.CLAMP); paper.drawRect(0f, 0f, wide.toFloat(), high.toFloat(), paint); paint.shader = null
    listOf(Triple(900f, 260f, 330f), Triple(110f, 1080f, 260f), Triple(980f, 1620f, 380f)).forEach { (x, y, r) -> paint.color = 0x26FFFFFF; paper.drawCircle(x, y, r, paint) }
    var y = 210f; fun words(text: String, size: Float, bold: Boolean = false, soft: Boolean = false, gap: Float = size * .45f) { paint.color = if (soft) 0xCCFFFFFF.toInt() else -1; paint.textSize = size; paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT; val most = wide - 160f; val fits = paint.breakText(text, true, most, null)
        paper.drawText(if (fits < text.length) text.take((fits - 1).coerceAtLeast(1)) + "…" else text, 80f, y, paint); y += size + gap }
    words(string(R.string.watch_year_of, tale.year), 54f, soft = true); y += 90f; words(timeWords(tale.wholeMs), 150f, bold = true, gap = 20f); words(string(R.string.watch_year_watched), 48f, soft = true); y += 70f
    if (tale.channels.isNotEmpty()) { words(string(R.string.watch_year_channels), 48f, soft = true); tale.channels.forEachIndexed { at, one -> words("${at + 1}  ${one.name}", 64f, bold = at == 0) }; y += 60f }
    words(string(R.string.watch_year_row), 48f, soft = true); words(quantity(R.plurals.watch_year_days, tale.row), 84f, bold = true); if (tale.videos > 0) { y += 40f; words(quantity(R.plurals.watch_videos, tale.videos), 84f, bold = true) }
    y = high - 110f; words("Riff", 56f, bold = true); return out }
