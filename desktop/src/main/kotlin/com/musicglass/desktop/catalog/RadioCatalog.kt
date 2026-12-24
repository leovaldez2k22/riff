package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import com.musicglass.data.RadioRoomRecord
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 0.50.0 Phase 7.1 (T7.1), ported from `app/src/main/java/com/musicglass/personal/RadioCatalog.kt`,
 * `RadioStations.kt` and `RadioPage.kt`.
 *
 * The Radio page is a building: every floor is a kind of station, every station on air is a lit window whose
 * brightness follows how many are listening, and a channel that is off air is a dark window. The catalogue's chips
 * (Featured, All, then each category) stay the page's filter, so the header and the building agree.
 *
 * The building is cached as one bounded snapshot ([MAX_BUILDING_BYTES]) rather than re-fetched cold: the phone measured
 * about 2 MB for the snapshot against about 11 MB for a cold open, and desktop keeps the same shape.
 */
internal const val LOFI = "Lofi & chill"
internal const val JAZZ = "Jazz & café"
internal const val CLASSICAL = "Classical & piano"
internal const val SLEEP = "Ambient & sleep"
internal const val NATURE = "Nature & soundscapes"
internal const val WORLD = "World & lounge"
internal const val INDIAN = "Indian music"
internal const val HOUSE = "Electronic & house"
internal const val SYNTHWAVE = "Synthwave"
internal const val NEWS = "News & talk"

/** The floors from the top of the building down, as the phone lists them (`RadioCatalog.radioCategories`). */
internal val radioFloorOrder = listOf(LOFI, JAZZ, CLASSICAL, SLEEP, NATURE, WORLD, INDIAN, HOUSE, SYNTHWAVE, NEWS)

/** On these floors every stream of the channel is of the floor's kind, whatever words its title has. */
internal val wholeChannels = setOf(NATURE, WORLD, INDIAN, NEWS)

/**
 * A YouTube channel with live radio. [id] is what YouTube calls it, for asking in few bytes; [most] is how many of its
 * streams a floor takes. The desktop catalogue only needs the handle and the floor, so both new fields default.
 */
internal data class RadioChannel(val category: String, val name: String, val handle: String, val id: String = "", val most: Int = 3)

/**
 * Checked again on 4 December 2026 (phone `RadioCatalog.kt`): the ones off air then stay, as dark windows. The desktop's
 * original channels keep their order and positions, so Featured and the chips read as they did; the phone's newer ones
 * are added after the same floor's existing entries.
 */
internal val radioChannels = listOf(
    RadioChannel(LOFI, "Lofi Girl", "LofiGirl", "UCSJ4gkVC6NrvII8umztf0Ow"),
    RadioChannel(LOFI, "Chillhop Music", "ChillhopMusic", "UCOxqgCwgOqC2lMqC5PYz_Dg"),
    RadioChannel(LOFI, "College Music", "CollegeMusic", "UCWzZ5TIGoZ6o-KtbGCyhnhg"),
    RadioChannel(LOFI, "Chill with Taiki", "ChillwithTaiki", "UCKdURsjh1xT1vInYBy82n6g"),
    RadioChannel(LOFI, "The Jazz Hop Café", "jazzhopcafe", "UCi8wqezBudeAiTdKOX571ug"),
    RadioChannel(LOFI, "the bootleg boy", "thebootlegboy", "UC0fiLCwTmAukotCXYnqfj0A"),
    RadioChannel(JAZZ, "Cafe Music BGM", "CafeMusicBGMchannel", "UCJhjE7wbdYAae1G25m0tHAA"),
    RadioChannel(JAZZ, "BGM channel", "BGMchannel", "UCpxo5aIrgrKeV6KB8hMrRxA"),
    RadioChannel(JAZZ, "Relax Cafe Music", "RelaxCafeMusic", "UCaCE5pzy49M8nQ59plgmFOA"),
    RadioChannel(JAZZ, "Jazz and Blues Experience", "jazznbluesexperience", "UCLue5AhDOIpePYzlc3rOVVQ"),
    RadioChannel(JAZZ, "Coffee Jazz Melody", "CoffeeJazzMelodyOfficial", "UCKvKjZ3l9azWz4F49q2R3tQ"),
    RadioChannel(CLASSICAL, "Relaxing Piano", "RelaxingPiano-m6r", "UC1XBO4cetmBNb-IRRXPagRA"),
    RadioChannel(CLASSICAL, "Odd Eagle", "OddEagleProductions", "UCFd5q5UWWV0RpSpPkTFOtRg"),
    RadioChannel(CLASSICAL, "HALIDONMUSIC", "HALIDONMUSIC", "UCyOfqgtsQaM3S-VZnsYnHjQ"),
    RadioChannel(CLASSICAL, "Brilliant Classics", "BrilliantClassics", "UC9B6J4qn5M_TLMh7zX0ISBA"),
    RadioChannel(CLASSICAL, "Classical Tunes", "ClassicalTunes", "UCvQI6QKWZ0wQuRx3JcIWfmQ"),
    RadioChannel(SLEEP, "Yellow Brick Cinema", "YellowBrickCinema", "UCwobzUc3z-0PrFpoRxNszXQ"),
    RadioChannel(SLEEP, "Soothing Relaxation", "SoothingRelaxation", "UCjzHeG1KWoonmf9d5KBvSiw"),
    RadioChannel(SLEEP, "SleepTube", "SleepTube", "UCJkWqlhR1-tJpygPdylMl8A"),
    RadioChannel(SLEEP, "Calmed By Nature", "CalmedByNature", "UCJuMbdKSMThk2RpALASyXVQ"),
    RadioChannel(SLEEP, "Meditative Mind", "MeditativeMind", "UCM0YvsRfYfsniGAhjvYFOSA"),
    RadioChannel(NATURE, "Relaxing White Noise", "RelaxingWhiteNoise", "UCbunYN0o9Yaid7zHaor_UHA", 2),
    RadioChannel(NATURE, "Explore Live Nature Cams", "ExploreLiveNatureCams", "UC-2KSeUU5SMCX6XLRD-AEvw"),
    RadioChannel(NATURE, "EarthCam", "EarthCam", "UC6qrG3W8SMK0jior2olka3g"),
    RadioChannel(WORLD, "Café De Anatolia", "CafeDeAnatolia", "UC1Tr6S-XLBk1NzNX1jErWMg"),
    RadioChannel(WORLD, "Buddha’s Lounge", "BuddhasLounge", "UCWaZJ2Mu5zjfhZoEEMxs1MQ"),
    RadioChannel(INDIAN, "Akashvani", "akashvaniair", "UCdwm5QNss1TpY_whBkql0dw"),
    RadioChannel(INDIAN, "Star Music India", "starmusicoffl", "UCd460WUL4835Jd7OCEKfUcA"),
    RadioChannel(INDIAN, "Saregama Music", "SaregamaMusic", "UC_A7K2dXFsTMAciGmnNxy-Q"),
    RadioChannel(INDIAN, "T-Series", "tseries", "UCq-Fj5jknLsUf-MWSy4_brA"),
    RadioChannel(INDIAN, "Sony Music India", "SonyMusicIndia", "UC56gTxNs4f9xZ7Pa2i5xNzg"),
    RadioChannel(HOUSE, "The Good Life Radio", "TheGoodLifeRadio", "UChs0pSaEoNLV4mevBFGaoKA"),
    RadioChannel(HOUSE, "ChillYourMind", "ChillYourMind", "UCmDM6zuSTROOnZnjlt2RJGQ"),
    RadioChannel(HOUSE, "Chill Nation", "ChillNation", "UCM9KEEuzacwVlkt9JfJad7g"),
    RadioChannel(HOUSE, "Monstercat", "Monstercat", "UCJ6td3C9QlPO9O_J5dF4ZzA"),
    RadioChannel(HOUSE, "Spinnin’ Records", "SpinninRecords", "UCpDJl2EmP7Oh90Vylx0dZtA"),
    RadioChannel(HOUSE, "Armada Music TV", "armadamusictv", "UCGZXYc32ri4D0gSLPf2pZXQ"),
    RadioChannel(SYNTHWAVE, "Nightride FM", "NightrideFM", "UCJ80_CMnIOrKtMyFbIFIQ7A"),
    RadioChannel(SYNTHWAVE, "The Prime Thanatos", "ThePrimeThanatos", "UCmYTgpKxd-QOJCPDrmaXuqQ"),
    RadioChannel(SYNTHWAVE, "Synthwave Radio", "SynthwaveRadio", "UCgsHUEVNTGpMpvIv7ef0e1w"),
    RadioChannel(NEWS, "Al Jazeera English", "aljazeeraenglish", "UCNye-wNBqNL5ZzHSJj3l8Bg"),
    RadioChannel(NEWS, "Sky News", "SkyNews", "UCoMdktPbSTixAyNGwb-UYkQ"),
    RadioChannel(NEWS, "FRANCE 24 English", "France24_en", "UCQfwfsi5VrQ8yKZ-UWmAEFg"),
    RadioChannel(NEWS, "DW News", "DWNews", "UCknLrEdhRCp1aegoMqRaCZg"),
    RadioChannel(NEWS, "euronews", "euronews", "UCSrZ3UV4jOidv8ppoVuvW9Q"),
    RadioChannel(NEWS, "NDTV", "NDTV", "UCZFMm1mMw0F81Z37aaEzTUA", 2),
    RadioChannel(NEWS, "WION", "WION", "UC_gUM8rL-Lrg6O3adPW9K1g", 2),
)

/** The Radio page's chips, unchanged: Featured and All, then each floor in the channels' own order. */
internal val radioCategories = listOf("Featured", "All") + radioChannels.map { it.category }.distinct()
internal fun channelsForRadio(category: String): List<RadioChannel> = when (category) {
    "All" -> radioChannels
    "Featured" -> radioChannels.groupBy { it.category }.values.map { it.first() }
    else -> radioChannels.filter { it.category == category }
}

/** The catalogue's live shelves with each station once, as the page's feed already did. */
internal fun uniqueRadioShelves(shelves: List<ProviderHomeSection>): List<ProviderHomeSection> {
    val seen = mutableSetOf<String>()
    return shelves.map { s -> s.copy(cards = s.cards.filter { it.kind == CatalogKind.Live && it.videoId != null && seen.add(it.videoId) }) }
        .filter { it.cards.isNotEmpty() }
}

/** One live stream of the building, under the floor its own title names. */
@Immutable
internal data class RadioStation(
    val id: String,
    val title: String,
    val channel: String,
    val handle: String,
    val category: String,
    val listeners: Long = 0,
) {
    /**
     * The catalogue card for this station, so the shared tile, menu and Play command work unchanged. The LIVE badge and
     * the live thumbnail come from [CatalogKind.Live] and the hq720_live picture the phone uses.
     */
    val card: ProviderHomeCard get() = ProviderHomeCard(title, channel, large, videoId = id, kind = CatalogKind.Live,
        facts = CardFacts(count = if (listeners > 0) listenersShort(listeners) + " watching" else null,
            number = listeners.takeIf { it > 0 }, wide = true))
    /** Three sizes of the station's live picture; the largest is the room's, and not every stream has it. */
    val small get() = "https://i.ytimg.com/vi/$id/mqdefault_live.jpg"
    val middle get() = "https://i.ytimg.com/vi/$id/hq720_live.jpg"
    val large get() = "https://i.ytimg.com/vi/$id/maxresdefault_live.jpg"
}

/** One floor: the stations on air, loudest first, and the channels of the list that are not. */
@Immutable internal data class RadioFloor(val name: String, val stations: List<RadioStation>, val dark: List<DarkWindow> = emptyList())
@Immutable internal data class DarkWindow(val name: String, val channel: String, val kept: RadioRoomRecord? = null, val note: String = OFF_AIR)
internal const val OFF_AIR = "Not on air"
internal const val NOT_CHECKED = "Could not check"
internal const val STILL_ASKING = "Checking"
/**
 * Feature 42: which channels have answered, by handle. A channel that could not be asked says so; before, it looked like
 * one that is off air.
 */
@Immutable internal data class RadioCheck(val answered: Set<String> = emptySet(), val failed: Set<String> = emptySet(), val done: Boolean = false) {
    fun note(handle: String): String? = when { handle in answered -> null; handle in failed || done -> NOT_CHECKED; else -> STILL_ASKING }
}

/** Feature 22: a live station's listeners and since when it plays, both as YouTube says them now. */
@Immutable internal data class StationNow(val listeners: Long? = null, val since: String? = null)
private val STARTED_ON = Regex("""(?:streaming|live)\s+on\s+([A-Za-z]{3})[a-z]*\s+\d{1,2},\s*(\d{4})""", RegexOption.IGNORE_CASE)
private val STARTED_AGO = Regex("""(\d+\s+\w+)\s+ago""", RegexOption.IGNORE_CASE)
/** "Started streaming on Aug 3, 2025" as "On air since August"; the year only when it is not this one. */
internal fun onAirSince(words: String, year: Int = java.time.LocalDate.now().year): String? {
    STARTED_ON.find(words)?.let { found ->
        val month = java.time.Month.entries.firstOrNull { it.name.startsWith(found.groupValues[1].uppercase()) } ?: return null
        val name = month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        return "On air since " + if (found.groupValues[2].toInt() == year) name else "$name ${found.groupValues[2]}"
    }
    return STARTED_AGO.find(words)?.let { "On air for ${it.groupValues[1]}" }
}
internal fun stationNow(root: kotlinx.serialization.json.JsonElement): StationNow? {
    val count = catalogRenderer(root, "videoViewCountRenderer")
    val listeners = count?.takeIf { (it["isLive"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" }?.get("originalViewCount")?.textOrNull?.toLongOrNull()
    val since = catalogText(catalogRenderer(root, "updateDateTextAction")?.get("dateText")).takeIf(String::isNotBlank)?.let(::onAirSince)
    return StationNow(listeners, since).takeIf { it.listeners != null || it.since != null }
}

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
    if (channel.category in wholeChannels) channel.category
    else title.lowercase().let { t -> floorWords.firstOrNull { (words) -> words.containsMatchIn(t) }?.second } ?: channel.category

private val pictures = Regex("""[\p{So}\p{Cs}\p{Sk}\uFE0F\u200D\u20E3]+""")
private val hashtags = Regex("""[+\s]*#\S+""")
private val multiSpace = Regex("""\s+""")
private val nonLetters = Regex("""[^\p{L}]+""")
/** A stream's title without its little pictures and the dots, bars and spaces they leave. */
internal fun radioTitle(title: String): String =
    title.replace(pictures, " ").replace(hashtags, " ").replace(multiSpace, " ").replace(" ~ ", " ").trim()
        .trim('-', '|', '•', '·', '~', ' ').ifBlank { title.trim() }

/** The channel a live catalogue card belongs to, by the name YouTube prints under its title; null when it says none. */
internal fun channelFor(card: ProviderHomeCard, channels: List<RadioChannel> = radioChannels): RadioChannel? {
    val line = (card.subtitle + " " + card.title).lowercase()
    return channels.firstOrNull { line.contains(it.name.lowercase()) }
        ?: channels.firstOrNull { line.contains(it.handle.lowercase()) }
}

/**
 * What each channel answered, from the Radio page's feed. A live card with no recognised channel keeps a synthetic
 * handle made from its floor, so it still has a window on that floor.
 */
internal fun radioAnswers(cards: List<ProviderHomeCard>, category: String = "Featured",
    channels: List<RadioChannel> = radioChannels): Map<String, List<RadioStation>> {
    val answers = LinkedHashMap<String, MutableList<RadioStation>>()
    // A channel the page asked for that sent no live stream is on air no more: it keeps a dark window on its floor.
    channelsForRadio(category).forEach { channel -> answers.getOrPut(channel.handle) { ArrayList() } }
    cards.filter { it.kind == CatalogKind.Live && it.videoId != null }.distinctBy { it.videoId }.forEach { card ->
        val channel = channelFor(card, channels)
        val floor = when {
            channel != null -> radioFloorOf(card.title, channel)
            category in radioFloorOrder -> category
            else -> channelFor(card, channels)?.category ?: LOFI
        }
        val handle = channel?.handle ?: "live:$floor"
        val name = channel?.name ?: card.subtitle.ifBlank { floor }
        answers.getOrPut(handle) { ArrayList() } += RadioStation(card.videoId!!, radioTitle(card.title), name, handle, floor,
            card.facts?.number ?: 0)
    }
    return answers.mapValues { (_, stations) -> stations.sortedByDescending { it.listeners } }
}

/** What stays the same when a stream is started again: its words without numbers ("Chill House 2026"). */
private fun roomWords(title: String) = title.lowercase().replace(nonLetters, " ").trim()

/**
 * The station a kept room names, among [stations]. A room is kept by its channel handle; the title finds it again when
 * the stream was restarted under a new id, and the kept [RadioRoomRecord.handle] may hold the station id instead.
 */
internal fun stationFor(room: RadioRoomRecord, stations: List<RadioStation>): RadioStation? =
    stations.firstOrNull { it.id == room.handle }
        ?: stations.firstOrNull { it.handle == room.handle && roomWords(it.title) == roomWords(room.title) }
        ?: roomWords(room.title).takeIf(String::isNotBlank)?.let { words -> stations.firstOrNull { roomWords(it.title) == words } }

/** The kept room for [station], in the `Your rooms` scope the repository stores. */
internal fun RadioStation.kept(scope: String, at: Long = System.currentTimeMillis()) =
    RadioRoomRecord(scope, id, title, large, at)

/**
 * The building from the top down: [yours], then the floors in their fixed order. [answers] holds what each channel
 * sent; a channel that has not answered is neither lit nor dark. A floor with nothing lit and nothing dark is left out.
 */
internal fun radioFloors(answers: Map<String, List<RadioStation>>, kept: List<RadioRoomRecord>, yours: String,
    channels: List<RadioChannel> = radioChannels, notes: Map<String, String> = emptyMap()): List<RadioFloor> {
    val known = channels.mapTo(HashSet()) { it.handle }
    val all = (channels.flatMap { answers[it.handle].orEmpty() } +
        answers.filterKeys { it !in known }.values.flatten()).distinctBy { it.id }
    val rooms = kept.map { it to stationFor(it, all) }
    val top = RadioFloor(yours, rooms.mapNotNull { it.second }.distinctBy { it.id },
        rooms.filter { (room, station) -> station == null && answers[room.handle] != null }.map { (room) -> DarkWindow(room.title, room.handle, room) })
    return listOf(top).filter { it.stations.isNotEmpty() || it.dark.isNotEmpty() } + radioFloorOrder.mapNotNull { floor ->
        RadioFloor(floor, all.filter { it.category == floor }.sortedByDescending { it.listeners },
            channels.filter { it.category == floor && answers[it.handle].isNullOrEmpty() && (it.handle in notes || answers[it.handle] != null) }
                .map { DarkWindow(it.name, it.handle, note = notes[it.handle] ?: OFF_AIR) })
            .takeIf { it.stations.isNotEmpty() || it.dark.isNotEmpty() }
    }
}

/** "12K", "337": how many are listening, as the window and the room say it. */
internal fun listenersShort(count: Long): String = when {
    count >= 10_000 -> "${count / 1000}K"
    count >= 1000 -> "${count / 1000}${(count % 1000 / 100).takeIf { it > 0 }?.let { ".$it" }.orEmpty()}K"
    else -> count.toString()
}

/** Where each window of a floor stands: the first may take two columns and two rows, on the left or the right, the others fill up. */
@Immutable internal data class WindowPlace(val column: Int, val row: Int, val across: Int = 1, val down: Int = 1)
internal fun windowPlaces(count: Int, columns: Int, large: Boolean, right: Boolean): List<WindowPlace> {
    val taken = HashSet<Pair<Int, Int>>(); val places = ArrayList<WindowPlace>(count)
    if (large && count > 0) WindowPlace(if (right) columns - 2 else 0, 0, 2, 2).let { p ->
        places += p
        for (c in p.column until p.column + 2) for (r in 0..1) taken += c to r
    }
    var at = 0
    while (places.size < count) { val cell = at % columns to at / columns; at++; if (taken.add(cell)) places += WindowPlace(cell.first, cell.second) }
    return places
}

/** The desktop clock as the sky over the building. */
internal enum class RadioSky { Night, Dusk, Day }
internal fun radioSky(hour: Int): RadioSky = when (hour) { in 8..16 -> RadioSky.Day; 6, 7, 17, 18 -> RadioSky.Dusk; else -> RadioSky.Night }

/**
 * A station plays about 30 s behind the live edge so a slow playlist part does not stop the sound. "Behind live" means
 * more than a further 30 s past that; only then does the room offer `Go live`.
 */
internal const val LIVE_TARGET_OFFSET_MS = 30_000L
internal const val GO_LIVE_THRESHOLD_MS = 30_000L
internal fun extraBehindLiveMs(liveOffsetMs: Long): Long = (liveOffsetMs - LIVE_TARGET_OFFSET_MS).coerceAtLeast(0L)
internal fun shouldGoLive(liveOffsetMs: Long): Boolean = extraBehindLiveMs(liveOffsetMs) > GO_LIVE_THRESHOLD_MS

/** What a channel has under "Live", from YouTube itself: the list alone, as its page has it (phone YouTubeLyricsRequest.kt). */
internal fun channelStreamsBody(channelId: String): kotlinx.serialization.json.JsonObject =
    youtubeWebBody("browseId" to channelId, "params" to "EgdzdHJlYW1z8gYECgJ6AA%3D%3D")
internal fun stationNowBody(videoId: String): kotlinx.serialization.json.JsonObject = youtubeWebBody("videoId" to videoId)
private fun youtubeWebBody(vararg fields: Pair<String, String>): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
    fields.forEach { (name, value) -> put(name, kotlinx.serialization.json.JsonPrimitive(value)) }
    put("context", kotlinx.serialization.json.buildJsonObject {
        put("client", kotlinx.serialization.json.buildJsonObject {
            put("clientName", kotlinx.serialization.json.JsonPrimitive("WEB"))
            put("clientVersion", kotlinx.serialization.json.JsonPrimitive("2.20251201.00.00"))
            put("hl", kotlinx.serialization.json.JsonPrimitive("en"))
            put("gl", kotlinx.serialization.json.JsonPrimitive("US"))
        })
    })
}
