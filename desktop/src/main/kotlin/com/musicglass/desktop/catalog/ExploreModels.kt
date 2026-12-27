package com.musicglass.desktop

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** One Mood or Genre tile parsed from YouTube Music's `FEmusic_moods_and_genres` browse page. */
internal data class ExploreMoodTile(
    val title: String,
    val browseId: String,
    val params: String? = null,
    val colorArgb: Long? = null,
    val artworkUrl: String? = null,
    val kind: String = "mood",
)

/** Week-on-week rank change on a chart row. Null on [ChartEntry] means the provider supplied no movement (§8: hide column). */
internal sealed interface ChartMove {
    /** [places] is null when YouTube tells the direction only, as it does in 2026. */
    data class Up(val places: Int?) : ChartMove
    data class Down(val places: Int?) : ChartMove
    data object Same : ChartMove
    data object New : ChartMove
}

/** One ranked row on YouTube Music's `FEmusic_charts` page. */
internal data class ChartEntry(
    val rank: Int,
    val card: ProviderHomeCard,
    val move: ChartMove? = null,
    val statText: String? = null,
    val numberOneLine: String? = null,
)

/** One country choice in the Charts country picker. */
internal data class ChartCountryOption(
    val code: String,
    val name: String,
    val params: String? = null,
)

/** Parsed sections of YouTube Music's `FEmusic_charts` browse response. */
internal data class ChartsData(
    val countryCode: String = DEFAULT_CHARTS_COUNTRY,
    val countryName: String = chartCountryName(countryCode),
    val updatedSubtitle: String? = null,
    val topSongs: List<ChartEntry> = emptyList(),
    val topVideos: List<ChartEntry> = emptyList(),
    val topArtists: List<ChartEntry> = emptyList(),
    val trending: List<ChartEntry> = emptyList(),
    val countries: List<ChartCountryOption> = DEFAULT_CHART_COUNTRIES,
    val loading: Boolean = false,
    /** The YouTube playlists the three song lists come from; their "See all" opens them. */
    val topSongsList: ProviderHomeCard? = null,
    val topVideosList: ProviderHomeCard? = null,
    val trendingList: ProviderHomeCard? = null,
    /** The country's other chart playlists: by genre in the United States, by language in India. */
    val lists: List<ProviderHomeCard> = emptyList(),
    /** The last request failed: the page says so instead of staying empty. */
    val failed: Boolean = false,
) {
    val isEmpty: Boolean get() = topSongs.isEmpty() && topVideos.isEmpty() && topArtists.isEmpty() && trending.isEmpty() && lists.isEmpty()

    /** What the first list holds: YouTube has a Top 100 of music videos, and no song chart, for people without an account. */
    val topSongsTitle: String get() = if (topSongsList != null) "Top 100" else "Top songs"
}

/** Ranks [cards] in their order; the rank and arrow are YouTube's own where [raw] states them for that song or artist. */
internal fun rankedEntries(cards: List<ProviderHomeCard>, raw: JsonElement?): List<ChartEntry> {
    val stated = raw?.let(::statedRanks).orEmpty()
    return cards.mapIndexed { index, card ->
        val said = card.videoId?.let(stated::get) ?: card.browseId?.let(stated::get)
        ChartEntry(rank = said?.first ?: (index + 1), card = card, move = said?.second, statText = card.facts?.count?.let(::inRiffCounts))
    }
}

/** Video or artist id to its stated rank and arrow (`musicCustomIndexColumnRenderer`). */
private fun statedRanks(root: JsonElement): Map<String, Pair<Int, ChartMove?>> {
    val result = HashMap<String, Pair<Int, ChartMove?>>()
    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val row = node["musicResponsiveListItemRenderer"] as? JsonObject
                val column = (row?.get("customIndexColumn") as? JsonObject)?.get("musicCustomIndexColumnRenderer") as? JsonObject
                if (row != null) {
                    val rank = column?.let { catalogText(it["text"]).trim().toIntOrNull() } ?: return
                    val move = when (((column["icon"] as? JsonObject)?.get("iconType") as? JsonPrimitive)?.content) {
                        "ARROW_DROP_UP" -> ChartMove.Up(null)
                        "ARROW_DROP_DOWN" -> ChartMove.Down(null)
                        "ARROW_CHART_NEUTRAL" -> ChartMove.Same
                        else -> null
                    }
                    val id = catalogValue(row["playlistItemData"], "videoId") ?: catalogValue(row["navigationEndpoint"], "browseId")
                        ?: catalogValue(row, "videoId")
                    if (id != null) result.putIfAbsent(id, rank to move)
                    return
                }
                node.values.forEach(::visit)
            }
            is JsonArray -> node.forEach(::visit)
            else -> Unit
        }
    }
    visit(root)
    return result
}

/** One chart name without its country: "Top 50 Jazz Music Videos United States" is "Top 50 Jazz Music Videos". */
internal fun chartListName(title: String, country: String): String =
    title.removeSuffix(country).trim().trimEnd('-', '\u2013').trim().ifBlank { title }

internal const val DEFAULT_CHARTS_COUNTRY = "ZZ"
internal const val EXPLORE_MOODS_BROWSE_ID = "FEmusic_moods_and_genres"
internal const val EXPLORE_NEW_RELEASES_BROWSE_ID = "FEmusic_new_releases"
/** Feature 43: every new album, EP and single, and every new music video, for the country YouTube sees. */
internal const val NEW_ALBUMS_BROWSE_ID = "FEmusic_new_releases_albums"
internal const val NEW_VIDEOS_BROWSE_ID = "FEmusic_new_releases_videos"
internal const val NEW_MUSIC_SHELF = "new_music"
internal const val NEW_VIDEOS_SHELF = "new_videos"
internal val NEW_MUSIC = DesktopCommand.OpenSeeAll("New music", "YouTube Music", NEW_ALBUMS_BROWSE_ID, kind = NEW_MUSIC_SHELF)
internal val NEW_VIDEOS = DesktopCommand.OpenSeeAll("New music", "YouTube Music", NEW_VIDEOS_BROWSE_ID, kind = NEW_VIDEOS_SHELF)
internal const val EXPLORE_CHARTS_BROWSE_ID = "FEmusic_charts"

internal val DEFAULT_CHART_COUNTRIES: List<ChartCountryOption> = listOf(
    ChartCountryOption("ZZ", "Global"),
    ChartCountryOption("AR", "Argentina"),
    ChartCountryOption("AU", "Australia"),
    ChartCountryOption("BR", "Brazil"),
    ChartCountryOption("CA", "Canada"),
    ChartCountryOption("FR", "France"),
    ChartCountryOption("DE", "Germany"),
    ChartCountryOption("IN", "India"),
    ChartCountryOption("ID", "Indonesia"),
    ChartCountryOption("JP", "Japan"),
    ChartCountryOption("MX", "Mexico"),
    ChartCountryOption("GB", "United Kingdom"),
    ChartCountryOption("US", "United States"),
)

internal fun chartCountryName(code: String, options: List<ChartCountryOption> = DEFAULT_CHART_COUNTRIES): String =
    options.firstOrNull { it.code.equals(code, ignoreCase = true) }?.name
        ?: DEFAULT_CHART_COUNTRIES.firstOrNull { it.code.equals(code, ignoreCase = true) }?.name
        ?: "Global"

internal fun checkedChartsCountry(code: String?): String {
    val clean = code?.trim()?.uppercase().orEmpty()
    return if (clean.matches(Regex("[A-Z]{2}"))) clean else DEFAULT_CHARTS_COUNTRY
}

/**
 * Parses `FEmusic_moods_and_genres` (`musicNavigationButtonRenderer` tiles).
 * Retains YouTube Music's stripe colour, browseId and params; never fabricates artwork or counts.
 */
internal fun parseExploreMoods(root: JsonElement): List<ExploreMoodTile> {
    val seen = linkedSetOf<String>()
    val tiles = mutableListOf<ExploreMoodTile>()
    fun visit(node: JsonElement, currentSection: String) {
        when (node) {
            is JsonObject -> {
                val grid = node["gridRenderer"] as? JsonObject
                val sectionTitle = if (grid != null) {
                    catalogText((grid["header"] as? JsonObject)?.get("gridHeaderRenderer")?.let { (it as? JsonObject)?.get("title") })
                        .ifBlank { currentSection }
                } else currentSection
                val button = node["musicNavigationButtonRenderer"] as? JsonObject
                if (button != null) {
                    val title = catalogText(button["buttonText"]).trim()
                    val endpoint = catalogRenderer(button["clickCommand"], "browseEndpoint")
                    val browseId = endpoint?.get("browseId")?.textOrNull?.takeIf(String::isNotBlank)
                    val params = endpoint?.get("params")?.textOrNull?.takeIf(String::isNotBlank)
                    val stripe = ((button["solid"] as? JsonObject)?.get("leftStripeColor") as? JsonPrimitive)?.longOrNull
                    val key = "${title.lowercase()}|${browseId.orEmpty()}|${params.orEmpty()}"
                    if (title.isNotBlank() && browseId != null && seen.add(key)) {
                        val kind = if (sectionTitle.contains("genre", ignoreCase = true)) "genre" else "mood"
                        tiles += ExploreMoodTile(title = title, browseId = browseId, params = params, colorArgb = stripe, kind = kind)
                    }
                    return
                }
                node.values.forEach { visit(it, sectionTitle) }
            }
            is JsonArray -> node.forEach { visit(it, currentSection) }
            else -> Unit
        }
    }
    visit(root, "mood")
    return tiles
}

/**
 * Parses YouTube Music's `FEmusic_charts` response into structured [ChartsData].
 * Only populates movement, stats, and country options when the provider actually returns them (§8).
 */
internal fun parseChartsPage(root: JsonElement, countryCode: String = DEFAULT_CHARTS_COUNTRY): ChartsData {
    val page = parseDesktopCatalogPage(root)
    val countries = parseChartCountries(root).ifEmpty { DEFAULT_CHART_COUNTRIES }
    val normalizedCode = checkedChartsCountry(countryCode)
    val topSongs = mutableListOf<ChartEntry>()
    val topVideos = mutableListOf<ChartEntry>()
    val topArtists = mutableListOf<ChartEntry>()
    val trending = mutableListOf<ChartEntry>()

    val lists = mutableListOf<ProviderHomeCard>()

    fun assign(title: String, all: List<ProviderHomeCard>) {
        val lower = title.lowercase()
        // YouTube's "Video charts" and "Genres" shelves hold playlists, not songs: they were shown as songs 1 to 4.
        val (playlists, cards) = all.partition { it.kind == CatalogKind.Playlist }
        lists += playlists
        if (cards.isEmpty()) return
        val entries = rankedEntries(cards, root)
        when {
            "trending" in lower -> if (trending.isEmpty()) trending += entries
            "video" in lower -> if (topVideos.isEmpty()) topVideos += entries
            "artist" in lower -> if (topArtists.isEmpty()) topArtists += entries
            "song" in lower || "track" in lower -> if (topSongs.isEmpty()) topSongs += entries
        }
    }

    page.sections.forEach { section -> assign(section.title, section.cards) }
    if (topSongs.isEmpty() && topVideos.isEmpty() && topArtists.isEmpty() && trending.isEmpty() && page.cards.isNotEmpty()) {
        assign("Top songs", page.cards)
    }

    val country = chartCountryName(normalizedCode, countries)
    fun list(vararg words: String) = lists.firstOrNull { card -> words.all { card.title.contains(it, ignoreCase = true) } }
    val songsList = list("Top 100", "Songs") ?: list("Top 100", "Music Videos")
    val videosList = list("Daily Top")
    val trendingList = list("Trending")
    return ChartsData(
        countryCode = normalizedCode,
        countryName = country,
        topSongsList = songsList.takeIf { topSongs.isEmpty() },
        topVideosList = videosList.takeIf { topVideos.isEmpty() },
        trendingList = trendingList.takeIf { trending.isEmpty() },
        lists = lists.filter { it !== songsList && it !== videosList && it !== trendingList }.distinctBy { it.browseId },
        updatedSubtitle = page.subtitle.takeIf { it.isNotBlank() },
        topSongs = topSongs,
        topVideos = topVideos,
        topArtists = topArtists,
        trending = trending,
        countries = countries,
        loading = false,
    )
}

private fun parseChartCountries(root: JsonElement): List<ChartCountryOption> {
    val result = mutableListOf<ChartCountryOption>()
    val seen = linkedSetOf<String>()
    // A choice names its country's code only through the page's form: the item's key leads to a value there.
    val codes = HashMap<String, String>()
    fun form(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val choice = node["musicFormBooleanChoice"] as? JsonObject
                val id = (choice?.get("id") as? JsonPrimitive)?.content
                val token = (choice?.get("opaqueToken") as? JsonPrimitive)?.content
                if (id != null && token != null) codes[id] = token else node.values.forEach(::form)
            }
            is JsonArray -> node.forEach(::form)
            else -> Unit
        }
    }
    (root as? JsonObject)?.get("frameworkUpdates")?.let(::form)
    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val item = node["musicMultiSelectMenuItemRenderer"] as? JsonObject
                if (item != null) {
                    val name = catalogText(item["title"]).trim()
                    val code = (item["formItemEntityKey"] as? JsonPrimitive)?.content?.let(codes::get)?.takeIf { it.length == 2 }
                        ?: DEFAULT_CHART_COUNTRIES.firstOrNull { it.name.equals(name, ignoreCase = true) }?.code
                    val params = catalogValue(item["selectedCommand"], "params")
                        ?: catalogValue(item, "params")
                    if (name.isNotBlank() && code != null && seen.add(code.uppercase())) {
                        result += ChartCountryOption(code.uppercase(), name, params)
                    }
                }
                node.values.forEach(::visit)
            }
            is JsonArray -> node.forEach(::visit)
            else -> Unit
        }
    }
    visit(root)
    return result
}
