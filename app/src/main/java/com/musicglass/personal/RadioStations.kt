package com.musicglass.personal

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

/** 0.46.0 item 6: one live stream of the building, under the category its own title names. */
@Immutable internal data class RadioStation(val id: String, val title: String, val channel: String, val handle: String, val category: String, val listeners: Long = 0) {
    val track get() = ProviderTrack(id, title, channel, "https://i.ytimg.com/vi/$id/hq720_live.jpg", isLive = true, isMusic = category != NEWS)
    /** Three sizes of the station's live picture; the largest is the room's, and not every stream has it. */
    val small get() = "https://i.ytimg.com/vi/$id/mqdefault_live.jpg"
    val middle get() = "https://i.ytimg.com/vi/$id/hq720_live.jpg"
    val large get() = "https://i.ytimg.com/vi/$id/maxresdefault_live.jpg"
}
/** A station kept with the heart. A restarted stream gets a new id, so its channel and title find it again. */
@Immutable internal data class KeptRoom(val handle: String, val channel: String, val title: String, val id: String)
/** One floor: the stations on air, loudest first, and the channels of the list that are not. */
@Immutable internal data class RadioFloor(val name: String, val stations: List<RadioStation>, val dark: List<DarkWindow> = emptyList())
@Immutable internal data class DarkWindow(val name: String, val channel: String, val kept: KeptRoom? = null)

/** Words that put a stream on a floor whatever its channel is listed under, the first one found deciding. */
private val floorWords: List<Pair<Regex, String>> = listOf(
    "raag|raagam|raga|carnatic|hindustani|bollywood|hindi|tamil|telugu|punjabi|sitar" to INDIAN,
    "synthwave|retrowave|chillsynth|darksynth|spacesynth|vaporwave|outrun" to SYNTHWAVE,
    "jazz|jazzy|jazzhop|bossa|swing" to JAZZ,
    "house|techno|trance|edm|dubstep|electronic|drum and bass|dance music" to HOUSE,
    "piano|classical|orchestral|orchestra|mozart|chopin|beethoven|bach|violin|cello" to CLASSICAL,
    "lofi|lo-fi|chillhop|hip hop" to LOFI,
    "rain|fireplace|ocean|thunder|thunderstorm|white noise|brown noise|waterfall" to NATURE,
    "sleep|sleeping|ambient|meditation|zen|relaxation|insomnia" to SLEEP,
).map { (words, floor) -> Regex("""(?<![\p{L}\p{N}])(?:$words)(?![\p{L}\p{N}])""") to floor }

/** The floor of a stream titled [title]: some channels are all of one kind, the others are sorted title by title. */
internal fun radioFloorOf(title: String, channel: RadioChannel): String =
    if (channel.category in wholeChannels) channel.category else title.lowercase().let { t -> floorWords.firstOrNull { (words) -> words.containsMatchIn(t) }?.second } ?: channel.category

private val pictures = Regex("""[\p{So}\p{Cs}\p{Sk}\uFE0F\u200D\u20E3]+""")
/** A stream's title without its little pictures and the dots, bars and spaces they leave. */
internal fun radioTitle(title: String): String =
    title.replace(pictures, " ").replace(Regex("""[+\s]*#\S+"""), " ").replace(Regex("""\s+"""), " ").replace(" ~ ", " ").trim().trim('-', '|', '•', '·', '~', ' ').ifBlank { title.trim() }

/** A channel's page as stations: live ones only, at most as many for each floor as the list allows, the most listened to first. */
internal fun radioStations(cards: List<ProviderHomeCard>, channel: RadioChannel): List<RadioStation> =
    cards.filter { it.kind == CatalogKind.Live && it.videoId != null }.distinctBy { it.videoId }
        .map { RadioStation(it.videoId!!, radioTitle(it.title), channel.name, channel.handle, radioFloorOf(it.title, channel), it.facts?.number ?: 0) }
        .groupBy { it.category }.values.flatMap { same -> same.sortedByDescending { it.listeners }.take(channel.most) }

/**
 * The building from the top down: Your rooms, then the floors in their fixed order. [answers] holds what each channel sent;
 * a channel that has not answered is neither lit nor dark. A floor with nothing lit and nothing dark is left out.
 */
internal fun radioFloors(answers: Map<String, List<RadioStation>>, kept: List<KeptRoom>, yours: String, channels: List<RadioChannel> = radioChannels): List<RadioFloor> {
    val all = channels.flatMap { answers[it.handle].orEmpty() }.distinctBy { it.id }
    val rooms = kept.map { it to stationFor(it, all) }
    val top = RadioFloor(yours, rooms.mapNotNull { it.second }.distinctBy { it.id },
        rooms.filter { (room, station) -> station == null && answers[room.handle] != null }.map { (room) -> DarkWindow(room.title, room.channel, room) })
    return listOf(top).filter { it.stations.isNotEmpty() || it.dark.isNotEmpty() } + radioCategories.mapNotNull { floor ->
        RadioFloor(floor, all.filter { it.category == floor }.sortedByDescending { it.listeners },
            channels.filter { it.category == floor && answers[it.handle]?.isEmpty() == true }.map { DarkWindow(it.name, it.name) })
            .takeIf { it.stations.isNotEmpty() || it.dark.isNotEmpty() }
    }
}

/** What stays the same when a stream is started again: its words without numbers ("Chill House 2026"). */
private fun roomWords(title: String) = title.lowercase().replace(Regex("""[^\p{L}]+"""), " ").trim()
internal fun stationFor(room: KeptRoom, stations: List<RadioStation>): RadioStation? = stations.filter { it.handle == room.handle }.let { own ->
    own.firstOrNull { it.id == room.id } ?: own.firstOrNull { roomWords(it.title) == roomWords(room.title) } }
internal fun RadioStation.kept() = KeptRoom(handle, channel, title, id)
internal fun keeps(kept: List<KeptRoom>, station: RadioStation) = kept.any { it.handle == station.handle && (it.id == station.id || roomWords(it.title) == roomWords(station.title)) }

/** "12K", "337": how many are listening, as the window and the room say it. */
internal fun listenersShort(count: Long): String = when {
    count >= 10_000 -> "${count / 1000}K"
    count >= 1000 -> "${count / 1000}${(count % 1000 / 100).takeIf { it > 0 }?.let { ".$it" }.orEmpty()}K"
    else -> count.toString()
}
/** How dark the glass of a window is: fewer listeners, less light. */
internal fun windowDim(listeners: Long): Float = (.42f - kotlin.math.log10(listeners + 1f) * .13f).coerceIn(0f, .4f)

/** Where each window of a floor stands: the first may take two columns and two rows, on the left or the right, the others fill up. */
@Immutable internal data class WindowPlace(val column: Int, val row: Int, val across: Int = 1, val down: Int = 1)
internal fun windowPlaces(count: Int, columns: Int, large: Boolean, right: Boolean): List<WindowPlace> {
    val taken = HashSet<Pair<Int, Int>>(); val places = ArrayList<WindowPlace>(count)
    if (large && count > 0) WindowPlace(if (right) columns - 2 else 0, 0, 2, 2).let { p -> places += p
        for (c in p.column until p.column + 2) for (r in 0..1) taken += c to r }
    var at = 0
    while (places.size < count) { val cell = at % columns to at / columns; at++; if (taken.add(cell)) places += WindowPlace(cell.first, cell.second) }
    return places
}

/** The phone's clock as the sky over the building. */
internal enum class RadioSky { Night, Dusk, Day }
internal fun radioSky(hour: Int): RadioSky = when (hour) { in 8..16 -> RadioSky.Day; 6, 7, 17, 18 -> RadioSky.Dusk; else -> RadioSky.Night }

/** The last building, so that it is there before the first channel answers. */
internal fun writeRadio(answers: Map<String, List<RadioStation>>, at: Long): String = JSONObject().put("at", at).put("channels", JSONObject().apply {
    answers.forEach { (handle, stations) -> put(handle, JSONArray().apply { stations.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("floor", it.category).put("listeners", it.listeners)) } }) }
}).toString()
internal fun readRadio(text: String, channels: List<RadioChannel> = radioChannels): Pair<Map<String, List<RadioStation>>, Long> {
    val root = JSONObject(text); val saved = root.getJSONObject("channels")
    return channels.filter { saved.has(it.handle) }.associate { channel ->
        val rows = saved.getJSONArray(channel.handle)
        channel.handle to (0 until rows.length()).map(rows::getJSONObject).filter { it.getString("id").matches(Regex("[A-Za-z0-9_-]{11}")) && it.getString("floor") in radioCategories }
            .map { RadioStation(it.getString("id"), it.getString("title"), channel.name, channel.handle, it.getString("floor"), it.getLong("listeners")) }
    } to root.getLong("at")
}
