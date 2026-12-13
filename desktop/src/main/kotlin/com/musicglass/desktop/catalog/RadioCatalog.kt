package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import com.musicglass.data.RadioRoomRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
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
internal fun radioFeedKey(category: String) = if (category == "Featured") "radio" else "radio:$category"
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
@Immutable internal data class DarkWindow(val name: String, val channel: String, val kept: RadioRoomRecord? = null)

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

/** A channel's page as stations: live ones only, the most listened to first, at most [RadioChannel.most] to a floor. */
internal fun radioStations(cards: List<ProviderHomeCard>, channel: RadioChannel): List<RadioStation> =
    cards.filter { it.kind == CatalogKind.Live && it.videoId != null }.distinctBy { it.videoId }
        .map { RadioStation(it.videoId!!, radioTitle(it.title), channel.name, channel.handle, radioFloorOf(it.title, channel), it.facts?.number ?: 0) }
        .groupBy { it.category }.values.flatMap { same -> same.sortedByDescending { it.listeners }.take(channel.most) }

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
    channels: List<RadioChannel> = radioChannels): List<RadioFloor> {
    val known = channels.mapTo(HashSet()) { it.handle }
    val all = (channels.flatMap { answers[it.handle].orEmpty() } +
        answers.filterKeys { it !in known }.values.flatten()).distinctBy { it.id }
    val rooms = kept.map { it to stationFor(it, all) }
    val top = RadioFloor(yours, rooms.mapNotNull { it.second }.distinctBy { it.id },
        rooms.filter { (room, station) -> station == null && answers[room.handle] != null }.map { (room) -> DarkWindow(room.title, room.handle, room) })
    return listOf(top).filter { it.stations.isNotEmpty() || it.dark.isNotEmpty() } + radioFloorOrder.mapNotNull { floor ->
        RadioFloor(floor, all.filter { it.category == floor }.sortedByDescending { it.listeners },
            channels.filter { it.category == floor && answers[it.handle]?.isEmpty() == true }.map { DarkWindow(it.name, it.handle) })
            .takeIf { it.stations.isNotEmpty() || it.dark.isNotEmpty() }
    }
}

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

/** How far from side to side a listened station's picture drifts, and how fast (75 % slower than 0.17). */
internal const val RADIO_DRIFT_SPEED = .0425f
/** The plan's own name for the room's drift; the phone calls it `RADIO_DRIFT_SPEED` in `RadioRoom.kt`. */
internal const val DRIFT_SPEED = RADIO_DRIFT_SPEED
/** Advances the Listen-mode drift phase by [elapsedNs] nanoseconds. */
internal fun advanceDriftPhase(phase: Float, elapsedNs: Long): Float = phase + (elapsedNs / 1e9f) * RADIO_DRIFT_SPEED

/**
 * A station plays about 30 s behind the live edge so a slow playlist part does not stop the sound. "Behind live" means
 * more than a further 30 s past that; only then does the room offer `Go live`.
 */
internal const val LIVE_TARGET_OFFSET_MS = 30_000L
internal const val GO_LIVE_THRESHOLD_MS = 30_000L
internal fun extraBehindLiveMs(liveOffsetMs: Long): Long = (liveOffsetMs - LIVE_TARGET_OFFSET_MS).coerceAtLeast(0L)
internal fun shouldGoLive(liveOffsetMs: Long): Boolean = extraBehindLiveMs(liveOffsetMs) > GO_LIVE_THRESHOLD_MS

/** Clamps a radio DVR scrub or seek target to the station's retained window `[0, windowMs]`. */
internal fun clampLiveSeekMs(targetMs: Long, windowMs: Long): Long = targetMs.coerceIn(0L, windowMs.coerceAtLeast(0L))

/** The largest `radio-building.json` this build writes or reads: the phone's ~2 MB snapshot against an ~11 MB cold open. */
internal const val MAX_BUILDING_BYTES = 2 * 1024 * 1024
private const val STATIONS_PER_CHANNEL = 24
private const val MAX_BUILDING_CHANNELS = 256

/**
 * The last building, so that it is there before the first channel answers. Bounded to [MAX_BUILDING_BYTES]: stations
 * are dropped from the quietest end of each channel until the text fits, so a huge day can never grow the cache
 * without limit. The format is the phone's: `{"at":…,"channels":{"handle":[{"id","title","floor","listeners"}]}}`.
 */
internal fun writeRadioBuilding(answers: Map<String, List<RadioStation>>, at: Long): String {
    var most = STATIONS_PER_CHANNEL
    while (true) {
        val text = buildJsonObject {
            put("at", at)
            put("channels", buildJsonObject {
                answers.entries.take(MAX_BUILDING_CHANNELS).forEach { (handle, stations) ->
                    put(handle, JsonArray(stations.distinctBy { it.id }.sortedByDescending { it.listeners }.take(most).map { station ->
                        buildJsonObject {
                            put("id", station.id); put("title", station.title.take(180))
                            put("floor", station.category); put("listeners", station.listeners)
                        }
                    }))
                }
            })
        }.toString()
        if (text.toByteArray(Charsets.UTF_8).size <= MAX_BUILDING_BYTES || most == 1) return text.take(MAX_BUILDING_BYTES)
        most = (most / 2).coerceAtLeast(1)
    }
}

/**
 * Reads what [writeRadioBuilding] wrote. Ids must be playable and floors must exist; a station that fails either is
 * dropped, and a payload that is not this shape returns the empty building at 0. Nothing here throws.
 */
internal fun readRadioBuilding(text: String, channels: List<RadioChannel> = radioChannels): Pair<Map<String, List<RadioStation>>, Long> {
    if (text.toByteArray(Charsets.UTF_8).size > MAX_BUILDING_BYTES) return emptyMap<String, List<RadioStation>>() to 0L
    val parsed = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return emptyMap<String, List<RadioStation>>() to 0L
    val at = runCatching { parsed["at"]?.jsonPrimitive?.longOrNull }.getOrNull() ?: 0L
    val saved = parsed["channels"] as? JsonObject ?: return emptyMap<String, List<RadioStation>>() to 0L
    val answer = LinkedHashMap<String, List<RadioStation>>()
    channels.forEach { channel ->
        if (!saved.containsKey(channel.handle)) return@forEach
        val rows = saved[channel.handle] as? JsonArray ?: return@forEach
        val stations = rows.mapNotNull { element ->
            val row = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            fun value(key: String) = runCatching { row[key]?.jsonPrimitive?.content }.getOrNull().orEmpty()
            val id = value("id"); val floor = value("floor")
            if (!PLAYABLE_ID.matches(id) || floor !in radioFloorOrder) return@mapNotNull null
            val listeners = runCatching { row["listeners"]?.jsonPrimitive?.longOrNull }.getOrNull() ?: 0L
            RadioStation(id, value("title").take(180), channel.name, channel.handle, floor, listeners.coerceAtLeast(0L))
        }
        answer[channel.handle] = stations
    }
    return answer to at
}

/** What a channel has under "Live", from YouTube itself: the list alone, as its page has it (phone YouTubeLyricsRequest.kt). */
internal fun channelStreamsBody(channelId: String): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
    put("browseId", kotlinx.serialization.json.JsonPrimitive(channelId))
    put("params", kotlinx.serialization.json.JsonPrimitive("EgdzdHJlYW1z8gYECgJ6AA%3D%3D"))
    put("context", kotlinx.serialization.json.buildJsonObject {
        put("client", kotlinx.serialization.json.buildJsonObject {
            put("clientName", kotlinx.serialization.json.JsonPrimitive("WEB"))
            put("clientVersion", kotlinx.serialization.json.JsonPrimitive("2.20251201.00.00"))
            put("hl", kotlinx.serialization.json.JsonPrimitive("en"))
            put("gl", kotlinx.serialization.json.JsonPrimitive("US"))
        })
    })
}
