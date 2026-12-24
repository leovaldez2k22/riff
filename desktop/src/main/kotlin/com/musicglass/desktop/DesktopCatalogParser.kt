package com.musicglass.desktop
import kotlinx.serialization.json.*
import java.lang.ref.WeakReference
// Parser rules ported from Android ProviderCatalog; primary endpoints retain exact provider IDs.
internal enum class CatalogKind {Song,Album,Artist,Playlist,Podcast,Episode,Live}
/** A playable YouTube identity: eleven URL-safe characters (Android's `PLAYABLE_ID`). */
internal val PLAYABLE_ID=Regex("[A-Za-z0-9_-]{11}")
internal data class ProviderHomeCard(val title: String, val subtitle: String,
    val artworkUrl: String?, val videoId: String? = null, val browseId: String? = null, val kind: CatalogKind = CatalogKind.Song,
    val artistId: String? = null, val albumId: String? = null, val album: String = "",val musicVideo:Boolean=false,val officialMusicVideo:Boolean=false,val setVideoId:String?=null,val addedAt:Long?=null,
    val notInterestedToken:String?=null,
    /** The row's stated length (Q18-093); null when YouTube shows none. */
    val durationMs:Long?=null,val trackNumber:Int?=null,
    /** The audio track of a row that points at the music video, see [albumAudioTracks]. */
    val songId:String?=null,
    /**
     * e2d95348: a music video is not music until `Play as a song` copies it with `isMusic=true`; every other song is.
     * A constructor value (defaulted from the two flags above) so `copy(isMusic=...)` can carry the handoff choice.
     */
    val isMusic:Boolean = !musicVideo && kind == CatalogKind.Song,
    /** 0.50.0 Phase 2.3 (T4.3): YouTube's own count/year/badges for this row; null when it said none of them. */
    val facts:CardFacts?=null,
    /** Every singer of a song that names more than one (problem 44, feature 34). */
    val singers:List<Singer> = emptyList(),
    /** YouTube Music shows the row greyed out: the song cannot be played now (trial of 25 December 2026: three of three were unavailable). */
    val unavailable:Boolean=false)
/** Feature 8: where a shelf's "See all" leads: YouTube's browse id, and its params for grids of albums, singles or videos. */
internal data class ProviderMoreEndpoint(val browseId: String, val params: String? = null)
internal data class ProviderHomeSection(val title: String, val cards: List<ProviderHomeCard>,
    /** Null when YouTube sent no "See all" for this shelf; then none is shown. */
    val more: ProviderMoreEndpoint? = null,
    /** 0.50.0 Phase 2.3 (T4.3): what YouTube prints over some names ("SNUG MUSIC THAT FEELS LIKE A HUG"); null for none. */
    val strapline: String? = null)
internal val JsonElement.textOrNull:String? get()=(this as? JsonPrimitive)?.contentOrNull
internal fun catalogText(node: JsonElement?): String = when(node) {
    is JsonObject -> node["simpleText"]?.textOrNull
        ?: (node["runs"] as? JsonArray)?.joinToString("") { (it as? JsonObject)?.get("text")?.textOrNull.orEmpty() }.orEmpty()
    is JsonPrimitive -> node.contentOrNull.orEmpty()
    else -> ""
}
internal fun catalogValue(node: JsonElement?, key: String): String? = when(node) {
    is JsonObject -> (node[key] as? JsonPrimitive)?.contentOrNull ?: node.values.firstNotNullOfOrNull { catalogValue(it,key) }
    is JsonArray -> node.firstNotNullOfOrNull { catalogValue(it,key) }
    else -> null
}
/**
 * The first object, depth first, that holds [key] with an object value; that value.
 *
 * Profile (11 December 2026): a page parse asks one response for 15-20 renderers, most of them absent, and each absent
 * one walked the whole tree (up to 1.3 MB of JSON); after the window opened this was the largest cost after covers. The
 * second question about the same large tree now builds an index of every key's first match in one walk, and later questions
 * read it. The index gives exactly the search's answer: both visit objects in the same order and keep the first match.
 */
internal fun catalogRenderer(node: JsonElement?, key: String): JsonObject? {
    if (node == null) return null
    val slots = rendererSlots.get()
    slots.firstOrNull { it.node.get() === node }?.let { slot ->
        val index = slot.index.get()?.takeIf { it.root === node } ?: RendererIndex(node).also { slot.index = WeakReference(it); rendererIndexBuilds.incrementAndGet() }
        return index.first[key]
    }
    // Only a tree whose search was long is remembered, so the many small lookups on one row's fields between two
    // questions about the whole response neither displace it nor build indexes of their own.
    val visited = IntArray(1)
    val found = countedSearch(node, key, visited)
    if (visited[0] >= INDEX_AFTER_NODES) {
        // Parser profile (11 December 2026, CatalogParseMeasurement over 67 saved pages): with one remembered tree, a page
        // parse that asked about the response, then a large shelf inside it, then the response again walked the whole
        // response and rebuilt its index each time it came back. A few trees are remembered now, the oldest dropped first.
        slots.removeAll { it.node.get() == null }
        if (slots.size >= RENDERER_SLOTS) slots.removeAt(slots.size - 1)
        slots.add(0, RendererSlot().apply { this.node = WeakReference(node) })
    }
    return found
}
private const val INDEX_AFTER_NODES = 2_000
private const val RENDERER_SLOTS = 4
/** How many renderer indexes were built, for the parser measurement. */
internal val rendererIndexBuilds = java.util.concurrent.atomic.AtomicLong()
private fun countedSearch(node: JsonElement, key: String, visited: IntArray): JsonObject? {
    visited[0]++
    return when(node) {
        is JsonObject -> (node[key] as? JsonObject) ?: node.values.firstNotNullOfOrNull { countedSearch(it, key, visited) }
        is JsonArray -> node.firstNotNullOfOrNull { countedSearch(it, key, visited) }
        else -> null
    }
}
internal fun catalogRendererSearch(node: JsonElement?, key: String): JsonObject? = when(node) {
    is JsonObject -> (node[key] as? JsonObject) ?: node.values.firstNotNullOfOrNull { catalogRendererSearch(it,key) }
    is JsonArray -> node.firstNotNullOfOrNull { catalogRendererSearch(it,key) }
    else -> null
}
private class RendererIndex(val root: JsonElement) {
    val first = HashMap<String, JsonObject>()
    init { visit(root) }
    private fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> { for ((k, v) in node) if (v is JsonObject) first.putIfAbsent(k, v); for (v in node.values) visit(v) }
            is JsonArray -> for (v in node) visit(v)
            else -> {}
        }
    }
}
/** Per thread, weakly held: the last few large trees asked about, each with its index once a second question is asked of it. */
private class RendererSlot { var node: WeakReference<JsonElement> = WeakReference(null); var index: WeakReference<RendererIndex> = WeakReference(null) }
private val rendererSlots = ThreadLocal.withInitial { ArrayList<RendererSlot>(RENDERER_SLOTS) }
/**
 * True when a key or a string value anywhere in [node] passes [test]. It answers what `node.toString().contains(...)` did
 * for the parser's markers (plain words and ids, which JSON writes unescaped) without writing the tree out as text.
 */
internal fun jsonHasString(node: JsonElement?, test: (String) -> Boolean): Boolean = when (node) {
    is JsonObject -> node.entries.any { (k, v) -> test(k) || jsonHasString(v, test) }
    is JsonArray -> node.any { jsonHasString(it, test) }
    is JsonPrimitive -> node.isString && test(node.content)
    else -> false
}
internal fun catalogContinuation(node: JsonElement): String? {
    val next = catalogRenderer(node,"nextRadioContinuationData") ?: catalogRenderer(node,"nextContinuationData") ?: catalogRenderer(node,"continuationCommand")
    return next?.get("continuation")?.textOrNull ?: next?.get("token")?.textOrNull
}
internal fun catalogKind(page: String?, browse: String?, subtitle: String, live: Boolean): CatalogKind = when {
    live -> CatalogKind.Live
    browse?.startsWith("MPED") == true || page?.contains("PODCAST_EPISODE") == true || page?.contains("NON_MUSIC_AUDIO_TRACK") == true -> CatalogKind.Episode
    page?.contains("PODCAST_SHOW") == true || browse?.startsWith("MPSP") == true || subtitle.contains("podcast",true) || subtitle.contains("show \u00B7",true) -> CatalogKind.Podcast
    page?.contains("ARTIST") == true || page?.contains("USER_CHANNEL") == true || browse?.startsWith("UC") == true -> CatalogKind.Artist
    page?.contains("ALBUM") == true || browse?.startsWith("MPRE") == true -> CatalogKind.Album
    page?.contains("PLAYLIST") == true || browse?.startsWith("VL") == true -> CatalogKind.Playlist
    else -> CatalogKind.Song
}
internal fun parseCatalogCards(root: JsonElement,albumTracks:Boolean=false): List<ProviderHomeCard> {
    val result = linkedMapOf<String,ProviderHomeCard>()
    fun visit(node: JsonElement) {
        when(node) {
            is JsonObject -> {
                val lockup = node["lockupViewModel"] as? JsonObject
                if(lockup != null) {
                    val id = lockup["contentId"]?.textOrNull
                    val meta = catalogRenderer(lockup["metadata"],"lockupMetadataViewModel")
                    val title = (meta?.get("title") as? JsonObject)?.get("content")?.textOrNull.orEmpty()
                    val image = lockup["contentImage"]
                    val live = jsonHasString(image) { it.contains("THUMBNAIL_OVERLAY_BADGE_STYLE_LIVE") }
                        || catalogValue(image,"text") == "LIVE"
                    if(id?.matches(PLAYABLE_ID) == true && title.isNotBlank()) {
                        val creator = catalogLockupCreator(meta)
                        val card = ProviderHomeCard(title,creator?.first.orEmpty(),providerThumbnail(image),videoId=id,artistId=creator?.second,
                            kind=if(live) CatalogKind.Live else CatalogKind.Song)
                        result[id] = card
                    }
                }
                val item = listOf("musicTwoRowItemRenderer","musicResponsiveListItemRenderer","musicMultiRowListItemRenderer",
                    "musicCardShelfRenderer","playlistPanelVideoRenderer","videoRenderer","gridVideoRenderer","richItemRenderer")
                    .firstNotNullOfOrNull { node[it] as? JsonObject }
                if (item != null && node["richItemRenderer"] == null) {
                    val cols = item["flexColumns"] as? JsonArray
                    fun column(i:Int) = ((cols?.getOrNull(i) as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject)?.get("text")
                    val title = catalogText(item["title"]).ifBlank { catalogText(column(0)) }
                    val subtitleNode = item["subtitle"] ?: item["longBylineText"] ?: item["shortBylineText"] ?: item["ownerText"] ?: column(1)
                    val subtitle = catalogText(subtitleNode)
                    val navigation = item["navigationEndpoint"] ?: item["onTap"] ?: catalogRenderer(item["title"],"navigationEndpoint") ?: catalogRenderer(column(0),"navigationEndpoint")
                    val browse = catalogValue(navigation,"browseId")
                    val page = catalogValue(navigation,"pageType") ?: catalogValue(item["endpoint"],"pageType")
                    val candidateVideo = (catalogValue(navigation,"videoId") ?: catalogValue(item["playlistItemData"],"videoId")
                        ?: (item["videoId"] as? JsonPrimitive)?.contentOrNull
                        ?: catalogValue(item["playNavigationEndpoint"],"videoId")
                        ?: catalogValue(catalogRenderer(item["overlay"],"musicPlayButtonRenderer")?.get("playNavigationEndpoint"),"videoId"))?.takeIf { it.matches(PLAYABLE_ID) }
                    // Parser profile (11 December 2026): these markers were found by writing each row out as text
                    // (item.toString()), for every row of every page; the row's strings are searched instead, and only
                    // for a row that can become a card (it needs a title and a video or a browse id).
                    val live = title.isNotBlank() && (candidateVideo != null || browse != null) &&
                        jsonHasString(item) { it == "LIVE" || it.contains("BADGE_STYLE_TYPE_LIVE_NOW") }
                    val bylines = listOf(item["longBylineText"], item["shortBylineText"], item["ownerText"], subtitleNode, column(1), column(2))
                    val artistRun = bylines.firstNotNullOfOrNull(::catalogArtistRun)
                    // c273fcb3: YouTube Music says the same of a song that its label also put into a podcast. An episode
                    // names its show; such a song names an artist and no show.
                    val rawKind = catalogKind(page,browse,subtitle,live).let {
                        if (it == CatalogKind.Song && (catalogValue(navigation,"musicVideoType") ?: catalogValue(item["playNavigationEndpoint"],"musicVideoType")) == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE") CatalogKind.Episode else it
                    }
                    val kind = if (rawKind == CatalogKind.Episode && catalogValue(artistRun,"pageType")?.contains("PAGE_TYPE_ARTIST") == true && !jsonHasString(item) { it.startsWith("MPSP") || it.contains("\"MPSP") || it.contains("PODCAST_SHOW") }) CatalogKind.Song else rawKind
                    val video = candidateVideo.takeIf { kind in setOf(CatalogKind.Song,CatalogKind.Episode,CatalogKind.Live) }
                    // A collection's menu can contain playable video IDs. Only the main endpoint defines its kind.
                    if (title.isNotBlank() && (video != null || browse != null)) {
                        val albumRun = (subtitleNode as? JsonObject)?.get("runs")?.let {it as? JsonArray}?.firstOrNull {
                            catalogValue(it,"browseId")?.startsWith("MPRE") == true }
                        val artistName = catalogText(artistRun).ifBlank { (artistRun as? JsonObject)?.get("text")?.textOrNull.orEmpty() }
                        val videoType = catalogValue(item,"musicVideoType")
                        val art = providerThumbnail(item["thumbnail"]) ?: providerThumbnail(item["thumbnailRenderer"]) ?: providerThumbnail(item["thumbnails"])
                        val card = ProviderHomeCard(title, if (video != null) artistName.ifBlank { bylines.firstNotNullOfOrNull { playerArtistLabel(catalogText(it)).takeIf(String::isNotBlank) }.orEmpty() } else subtitle,
                            art ?: video?.let(::providerArtworkUrl), video,browse.takeUnless {kind == CatalogKind.Song && it?.startsWith("MPED") == true},kind,
                            catalogValue(artistRun,"browseId"),catalogValue(albumRun,"browseId"),
                            (albumRun as? JsonObject)?.get("text")?.textOrNull.orEmpty(),
                            videoType in setOf("MUSIC_VIDEO_TYPE_OMV","MUSIC_VIDEO_TYPE_UGC"),
                            videoType=="MUSIC_VIDEO_TYPE_OMV",
                            catalogValue(item["playlistItemData"],"playlistSetVideoId")?:catalogValue(item,"setVideoId"),playlistEntryAddedAt(item),
                            notInterestedToken(item["menu"]),catalogDurationMs(item),(if(albumTracks)catalogText(item["index"]).toIntOrNull()?.takeIf{it in 1..1000000}else null)?:(item["trackNumber"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..1000000 },
                            songId=video?.takeIf{videoType=="MUSIC_VIDEO_TYPE_OMV"}?.let{v->creditsSongId(item["menu"])?.takeIf{it!=v}},
                            facts=cardFacts(item),singers=if(video!=null&&kind==CatalogKind.Song)catalogSingers(bylines)else emptyList(),
                            unavailable=(item["musicItemRendererDisplayPolicy"] as? JsonPrimitive)?.contentOrNull=="MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT")
                        // An episode's own kind of row names its length and show (the phone's episodeCard).
                        // A playlist can hold a song twice; only the rows' own ids tell the two apart.
                        result[card.rowKey()] = if (item === node["musicMultiRowListItemRenderer"]) episodeCard(card, item) else card
                    }
                }
                node.entries.filterNot {it.key=="counterpart"}.forEach {visit(it.value)}
            }
            is JsonArray -> node.forEach(::visit)
            else -> Unit
        }
    }
    visit(root)
    return result.values.toList()
}
internal fun catalogShelfMore(shelf: JsonObject): ProviderMoreEndpoint? {
    val header = catalogRenderer(shelf, "musicCarouselShelfBasicHeaderRenderer")
    val candidates = listOf(
        shelf["bottomEndpoint"],
        catalogRenderer(header?.get("moreContentButton"), "buttonRenderer")?.get("navigationEndpoint"),
        catalogRenderer(header?.get("title"), "navigationEndpoint"))
    for (candidate in candidates) {
        val endpoint = catalogRenderer(candidate, "browseEndpoint") ?: continue
        val id = endpoint["browseId"]?.textOrNull?.takeIf(String::isNotBlank) ?: continue
        return ProviderMoreEndpoint(id, endpoint["params"]?.textOrNull?.takeIf(String::isNotBlank))
    }
    return null
}
private fun catalogArtistRun(node:JsonElement?):JsonObject? = when(node) {
    is JsonObject -> if(node["text"] is JsonPrimitive && catalogValue(node["navigationEndpoint"],"browseId")?.startsWith("UC")==true) node else node.values.firstNotNullOfOrNull(::catalogArtistRun)
    is JsonArray -> node.firstNotNullOfOrNull(::catalogArtistRun)
    else -> null
}
/** The singers of the first line that names any, when it names several. */
private fun catalogSingers(lines:List<JsonElement?>):List<Singer> {
    fun names(node:JsonElement?):List<Singer> = when(node) {
        is JsonObject -> if(node["text"] is JsonPrimitive) catalogValue(node["navigationEndpoint"],"browseId")?.takeIf{it.startsWith("UC")}?.let{listOf(Singer(node["text"]?.textOrNull.orEmpty().trim(),it))}.orEmpty()
            else node.values.flatMap(::names)
        is JsonArray -> node.flatMap(::names)
        else -> emptyList()
    }
    return lines.asSequence().map(::names).firstOrNull{it.isNotEmpty()}.orEmpty().filter{it.name.isNotBlank()}.distinct().takeIf{it.size in 2..12}.orEmpty()
}
private val rowLength=Regex("""(?:(\d{1,2}):)?(\d{1,2}):(\d{2})""")
/** Q18-093: a row's length, from its fixed column ("3:45", "1:02:03") or a queue row's lengthText. */
internal fun catalogDurationMs(item:JsonObject):Long? {
    val fixed=(item["fixedColumns"] as? JsonArray)?.mapNotNull {
        catalogText(((it as? JsonObject)?.get("musicResponsiveListItemFixedColumnRenderer") as? JsonObject)?.get("text")) }.orEmpty()
    // A Songs search puts the length last in the second line instead ("Radiohead • OK Computer • 5:00").
    val second=((((item["flexColumns"] as? JsonArray)?.getOrNull(1) as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject)?.get("text") as? JsonObject)
        ?.get("runs")?.let{it as? JsonArray}?.lastOrNull()?.let{(it as? JsonObject)?.get("text")?.textOrNull}
    return (fixed+catalogText(item["lengthText"])+second.orEmpty()).firstNotNullOfOrNull { text ->
        rowLength.matchEntire(text.trim())?.destructured?.let { (h,m,s) -> ((h.toLongOrNull()?:0)*3600+m.toLong()*60+s.toLong())*1000 }
    }
}

internal fun playlistEntryAddedAt(item:JsonObject):Long? {
    val text=listOf("dateAdded","addedAt","addedTimestamp").firstNotNullOfOrNull {key->catalogValue(item["playlistItemData"],key)?: (item[key] as? JsonPrimitive)?.contentOrNull}?:return null
    return text.toLongOrNull()?.takeIf {it>0}?.let {if(it<1_000_000_000_000) it*1000 else it}
        ?: runCatching {java.time.Instant.parse(text).toEpochMilli()}.getOrNull()
}

/** Modern video tiles put creator links in attributed text, apart from the view-count row. */
private fun catalogLockupCreator(node: JsonElement?): Pair<String,String>? = when(node) {
    is JsonObject -> {
        val id = catalogValue(node["commandRuns"], "browseId")?.takeIf { it.startsWith("UC") }
        val content = (node["content"] as? JsonPrimitive)?.contentOrNull
        if(id != null && !content.isNullOrBlank()) content to id
        else node.values.firstNotNullOfOrNull(::catalogLockupCreator)
    }
    is JsonArray -> node.firstNotNullOfOrNull(::catalogLockupCreator)
    else -> null
}


internal fun ProviderHomeCard.rowKey()=setVideoId?.takeIf{videoId!=null}?.let{"$videoId:$it"}?:key()
internal fun ProviderHomeCard.key()=videoId?:browseId?:"$title:$subtitle"
/** An album, playlist or other collection (not a song) gets a stand-in cover when its picture is missing (owner, 10 December 2026). */
internal fun ProviderHomeCard.collectionFallbackKey():String?=if(videoId==null)key() else null
internal fun providerArtworkUrl(id:String)="https://i.ytimg.com/vi/$id/hqdefault.jpg"
/**
 * Owner, 20 November: a byline's first part, unless it is a count or an age ("259M plays", "3 years ago"), which on an
 * artist's Top songs became the song's artist. The phone skips the same lines (AccountProfile.kt).
 */
internal fun playerArtistLabel(text:String)=text.split('\u2022','\u00b7').map(String::trim)
    // Live audit, 21 November 2026: a search row's byline starts with its type ("Song \u2022 Radiohead \u2022 OK Computer"), and
    // "Song" became the artist; a leading type word is skipped (desktop only so far).
    .let{parts->parts.dropWhile{it.lowercase() in BYLINE_TYPES}.ifEmpty{parts}}.firstOrNull().orEmpty()
    .takeUnless{BYLINE_COUNT.matches(it)||rowLength.matches(it)}.orEmpty()
private val BYLINE_TYPES=setOf("song","video","episode","single","ep","album","playlist","podcast","artist","profile")
// Live audit, 21 November 2026: the provider joins a count to its word with a no-break space ("7.1m plays" in en-GB) and
// writes Indian units as words ("71 lakh plays" in en-IN); (?U) lets \s match that space, and the unit may be a word.
private val BYLINE_COUNT=Regex("(?iU)(?:[\\d.,]+(?:\\s*\\p{L}{1,5})?\\s+(?:views?|plays?|listeners?|subscribers?|likes?|votes?)|no views|\\d+\\s+(?:seconds?|minutes?|hours?|days?|weeks?|months?|years?)\\s+ago|streamed\\s+.*ago)")
/** Matches phone `NotInterested.kt`: prefers a menuServiceItemRenderer with NOT_INTERESTED icon/label, else direct feedbackToken. */
private fun strictNotInterestedToken(node:JsonElement?):String? = when(node) {
    is JsonObject -> (node["menuServiceItemRenderer"] as? JsonObject)?.let { item ->
        val token = catalogValue(item["serviceEndpoint"], "feedbackToken")
        val icon = catalogValue(item["icon"], "iconType")
        token?.takeIf { icon == "NOT_INTERESTED" || catalogText(item["text"]).contains("not interested", true) }
    } ?: node.values.firstNotNullOfOrNull(::strictNotInterestedToken)
    is JsonArray -> node.firstNotNullOfOrNull(::strictNotInterestedToken)
    else -> null
}
internal fun notInterestedToken(node:JsonElement?):String? = strictNotInterestedToken(node) ?: catalogValue(node,"feedbackToken")
/**
 * Owner, 9 December 2026 (Home thumbnails missing) + 13 December 2026 (#3 mix covers): only pictures on hosts the
 * artwork cache will fetch (ytimg, ggpht, googleusercontent, gstatic, music.youtube.com) count, protocol-relative
 * `//...` URLs are upgraded to `https://`, and the biggest by area wins.
 */
internal fun providerThumbnail(node:JsonElement?):String? {
    val urls=mutableListOf<Pair<String,Long>>()
    fun size(value:JsonObject,key:String)=((value[key] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()?:1L).coerceIn(1,16_384)
    fun normalize(raw:String):String = if (raw.startsWith("//")) "https:$raw" else raw
    fun visit(value:JsonElement?){when(value){
        is JsonObject->{val url=value["url"]?.textOrNull?.let(::normalize)
            if(url!=null&&providerArtworkHostAllowed(url))urls+=url to size(value,"width")*size(value,"height")
            else value.values.forEach(::visit)}
        is JsonArray->value.forEach(::visit)
        else->Unit}}
    visit(node);return urls.maxByOrNull{it.second}?.first
}
/** The hosts [ArtworkRepository] downloads from, over https with no user info. */
internal fun providerArtworkHostAllowed(url:String):Boolean {
    val uri=runCatching{java.net.URI(url)}.getOrNull()?:return false
    val host=uri.host?.lowercase()?:return false
    return uri.scheme=="https"&&uri.userInfo==null&&
        listOf("ytimg.com","ggpht.com","googleusercontent.com","gstatic.com","music.youtube.com").any{host==it||host.endsWith(".$it")}
}
internal class ProviderUnavailableException(message:String):java.io.IOException(message)
internal data class DesktopCatalogPage(val cards:List<ProviderHomeCard>,val next:String?,val title:String="",val cached:Boolean=false,val raw:String?=null,val sections:List<ProviderHomeSection> = emptyList(),val moods:List<HomeMood> = emptyList(),val artworkUrl:String?=null,val subtitle:String="",val editable:Boolean=false,
    /** Q18-093/Q18-038: the exact song count the collection header states; null for none or only a floor ("100+ songs"). */
    val headerSongCount:Int?=null,
    /** Album or collection header artist name and channel ID (from strapline / artist run), for track fallback. */
    val artistName:String="",val artistId:String?=null,
    /** 0.50.0 Phase 2.3 (T4.3): an album's songs in YouTube's own order, for `RecordDetails`. Empty elsewhere. */
    val albumTracks:List<ProviderHomeCard> = emptyList(),
    /** 0.50.0 Phase 2.3 (T4.3): an artist page's audience, views and station; null on every other page. */
    val artist:ArtistHeader?=null,
    /** What the page's header says about the album, artist or playlist, in its own words. */
    val description:String="",
    /** The other orders this page can be asked for. */
    val sorts:List<ProviderSort> = emptyList(),
    /** A station's moods ("Popular", "1980s"), each a station of its own. */
    val moodsOfStation:List<StationMood> = emptyList())
/** A mood YouTube offers above a station's songs. */
internal data class StationMood(val label:String,val station:SongStation,val selected:Boolean=false)

/** The album's or artist's own text: in the header, or on the artist's "About" shelf. */
internal fun pageDescription(root:JsonElement,header:JsonObject?):String {
    fun words(node:JsonElement?):String=((node as? JsonObject)?.get("musicDescriptionShelfRenderer") as? JsonObject)?.let{catalogText(it["description"])}?:catalogText(node)
    return words(header?.get("description")).ifBlank{catalogText(catalogRenderer(root,"musicDescriptionShelfRenderer")?.get("description"))}.trim()
}
/** `musicSortFilterButtonRenderer`: Default, Recency, Popularity and Alphabetical order, each with its own token. */
internal fun pageSorts(root:JsonElement):List<ProviderSort> {
    val options=(catalogRenderer(catalogRenderer(root,"musicSortFilterButtonRenderer")?.get("menu"),"musicMultiSelectMenuRenderer")?.get("options") as? JsonArray)?:return emptyList()
    return options.mapNotNull{option->
        val item=(option as? JsonObject)?.get("musicMultiSelectMenuItemRenderer") as? JsonObject?:return@mapNotNull null
        val token=catalogRenderer(item,"reloadContinuationData")?.get("continuation")?.textOrNull?:return@mapNotNull null
        catalogText(item["title"]).takeIf(String::isNotBlank)?.let{ProviderSort(it,token)}
    }
}
/** The moods above a station's songs; its "Save" chip leads nowhere and is left out. */
internal fun stationMoods(root:JsonElement):List<StationMood> {
    val chips=((catalogRenderer(root,"subHeaderChipCloud")?.get("chipCloudRenderer") as? JsonObject)?.get("chips") as? JsonArray)?:return emptyList()
    return chips.mapNotNull{chip->
        val item=(chip as? JsonObject)?.get("chipCloudChipRenderer") as? JsonObject?:return@mapNotNull null
        val watch=catalogRenderer(catalogRenderer(item["navigationEndpoint"],"fetchContentsCommand"),"watchEndpoint")?:return@mapNotNull null
        val list=watch["playlistId"]?.textOrNull?:return@mapNotNull null
        StationMood(catalogText(item["text"]),SongStation(list,watch["params"]?.textOrNull),item["isSelected"]?.textOrNull=="true").takeIf{it.label.isNotBlank()}
    }
}

private val ALBUM_YEAR=Regex("""\d{4}""")
private fun albumSubtitleArtist(text:String):String=text.split('\u2022','\u00b7').map(String::trim)
    .filter{it.isNotBlank()&&it.lowercase() !in BYLINE_TYPES&&!BYLINE_COUNT.matches(it)&&!rowLength.matches(it)&&!ALBUM_YEAR.matches(it)}
    .firstOrNull().orEmpty()
/**
 * Owner, 11 December 2026: an album page's header says "Album • 2026" where its artist belongs. Splits YouTube's header
 * subtitle into the artist (its parts that are neither a type, a year nor a count; else the artist most of the songs
 * name) and the type and year line ("Album · 2026"), or null when it has neither.
 */
internal fun albumHeaderLines(subtitle:String,songArtists:List<String>):Pair<String,String?> {
    val parts=subtitle.split('\u2022','\u00b7').map(String::trim).filter(String::isNotBlank)
    val typeYear=parts.filter{it.lowercase() in BYLINE_TYPES||ALBUM_YEAR.matches(it)}
    val artist=albumSubtitleArtist(subtitle).ifBlank{
        songArtists.filter(String::isNotBlank).groupingBy{it}.eachCount().maxByOrNull{it.value}?.key.orEmpty()
    }
    return artist to typeYear.takeIf{it.isNotEmpty()}?.joinToString(" \u00b7 ")
}
private fun albumHeaderArtist(header:JsonObject?,headerSubtitle:String):Pair<String,String?> {
    if(header==null)return "" to null
    val strapline=header["straplineTextOne"]?:header["straplineText"]?:header["strapline"]
    val artistRun=catalogArtistRun(strapline)?:catalogArtistRun(header)
    val name=catalogText(strapline).ifBlank{catalogText(artistRun)}.ifBlank{(artistRun as? JsonObject)?.get("text")?.textOrNull.orEmpty()}.ifBlank{albumSubtitleArtist(headerSubtitle)}
    val id=catalogValue(strapline,"browseId")?.takeIf{it.startsWith("UC")}?:catalogValue(artistRun,"browseId")
    return name to id
}

private val headerSongCountPattern=Regex("""(\d[\d,.\u00A0\u202F ]*)(\+?)\s*(songs?|tracks?)\b""",RegexOption.IGNORE_CASE)

/** Android ProviderCatalog.collectionHeaderSongCount (Q18-038): "1,234 songs" in the header's second subtitle or subtitle. */
internal fun collectionHeaderSongCount(root:JsonElement):Int? {
    for(renderer in listOf("musicResponsiveHeaderRenderer","musicDetailHeaderRenderer")) {
        val header=catalogRenderer(root,renderer)?:continue
        for(field in listOf("secondSubtitle","subtitle")) {
            val match=headerSongCountPattern.find(catalogText(header[field]))?:continue
            if(match.groupValues[2]=="+")return null
            return match.groupValues[1].filter(Char::isDigit).toIntOrNull()
        }
    }
    return null
}

/** Android ProviderCatalog.orderedCollectionTracks (0.50.0 Phase 2.3): an album's rows in the order YouTube lists them. */
internal fun orderedCollectionTracks(root:JsonElement):List<ProviderHomeCard> {
    val contents=collectionShelf(root)?.get("contents") as? JsonArray ?: return emptyList()
    return contents.flatMap{parseCatalogCards(it,albumTracks=true)}.filter{it.kind in setOf(CatalogKind.Song,CatalogKind.Episode)}
}

private fun collectionShelf(root:JsonElement):JsonObject? = listOf("musicPlaylistShelfRenderer","musicPlaylistShelfContinuation","musicShelfContinuation","musicShelfRenderer")
    .firstNotNullOfOrNull{catalogRenderer(root,it)}
    ?: ((catalogRenderer(root,"appendContinuationItemsAction") ?: catalogRenderer(root,"reloadContinuationItemsCommand"))?.get("continuationItems") as? JsonArray)
        ?.let{JsonObject(mapOf("contents" to it))}

/**
 * 0.50.0 Phase 2.3 (T4.3): the line YouTube prints over a shelf's name, by title. The shelf walk mirrors
 * `parseHomeSections` (HomeFeedPolicy.kt) so the two always see the same shelves; a page's sections get their line
 * without changing that parser's signature.
 */
private fun shelfStraplines(root:JsonElement):Map<String,String> {
    val lines=linkedMapOf<String,String>()
    fun visit(node:JsonElement){when(node){
        is JsonObject->{
            val shelf=listOf("musicCarouselShelfRenderer","musicShelfRenderer","musicImmersiveCarouselShelfRenderer").firstNotNullOfOrNull{node[it] as? JsonObject}
            if(shelf!=null) {
                val header=(shelf["header"] as? JsonObject)?.get("musicCarouselShelfBasicHeaderRenderer") as? JsonObject
                val title=catalogText(header?.get("title")).ifBlank{catalogText(shelf["title"])}
                val line=catalogText(header?.get("strapline")).trim()
                if(title.isNotBlank()&&line.isNotEmpty()&&title !in lines)lines[title]=line
            }
            node.values.forEach(::visit)
        }
        is JsonArray->node.forEach(::visit)
        else->Unit
    }}
    visit(root);return lines
}
internal fun parseHomeSectionsWithStraplines(root:JsonElement):List<ProviderHomeSection> {
    val lines=shelfStraplines(root)
    val sections=parseHomeSections(root)
    if(lines.isEmpty())return sections
    return sections.map{section->lines[section.title]?.let{section.copy(strapline=it)}?:section}
}
private val COUNTRY_RESTRICTION=Regex("YouTube Music isn.t available in your country",RegexOption.IGNORE_CASE)
private const val COUNTRY_RESTRICTION_MIN_LENGTH=45
internal fun parseDesktopCatalogPage(root:JsonElement,albumId:String?=null):DesktopCatalogPage {
    val notice=catalogRenderer(root,"musicTastebuilderRenderer")?.let{catalogText(it["message"])}
    // Parser profile (11 December 2026): this wrote the whole response out as text (up to 1.3 MB) and ran the pattern over
    // all of it, before the text was written out again for [DesktopCatalogPage.raw]; the response's strings are searched.
    val restriction=jsonHasString(root) { it.length>=COUNTRY_RESTRICTION_MIN_LENGTH && COUNTRY_RESTRICTION.containsMatchIn(it) }
    if(restriction)throw ProviderUnavailableException("YouTube Music reports it is unavailable in this network’s country. Local music and public YouTube search remain available.")
    check(catalogRenderer(root,"error")==null){"Provider returned an error envelope"}
    // Android ProviderCatalog.catalogPage's order (owner, 27 November 2026): an owned playlist's editable header wraps a
    // musicResponsiveHeaderRenderer, and only that inner header carries the title and cover; read first, the wrapper left
    // the page titled "Discover" with no art.
    val header=listOf("musicResponsiveHeaderRenderer","musicDetailHeaderRenderer","musicImmersiveHeaderRenderer","musicEditablePlaylistDetailHeaderRenderer").firstNotNullOfOrNull{catalogRenderer(root,it)}
    // An artist's page: its songs without an artist line are that artist's (owner, 20 November).
    val artistPage=albumId==null&&(catalogRenderer(root,"musicImmersiveHeaderRenderer")!=null||catalogRenderer(root,"musicVisualHeaderRenderer")!=null)
    val collection=listOf("musicPlaylistShelfRenderer","musicPlaylistShelfContinuation","musicShelfContinuation").firstNotNullOfOrNull{catalogRenderer(root,it)}
    // A playlist row is an occurrence; preserve repeated video IDs by parsing each row separately.
    val contents=collection?.get("contents") as? JsonArray
    val headerTitle=catalogText(header?.get("title"))
    val headerSubtitle=catalogText(header?.get("subtitle"))
    val headerArtwork=providerThumbnail(header?.get("thumbnail"))
        ?:providerThumbnail(header?.get("foregroundThumbnail"))
        ?:providerThumbnail(header?.get("thumbnailRenderer"))
    val (headerArtistName,headerArtistId)=if(albumId!=null)albumHeaderArtist(header,headerSubtitle) else ("" to null)
    val parsedCards=(contents?.flatMap{parseCatalogCards(it,albumId!=null)}?:parseCatalogCards(root,albumId!=null)).map{
        if(albumId!=null&&it.videoId!=null) {
            val cover=if(headerArtwork!=null&&(it.artworkUrl==null||it.artworkUrl==providerArtworkUrl(it.videoId)))headerArtwork else it.artworkUrl
            it.copy(
                subtitle=it.subtitle.ifBlank{headerArtistName},
                artistId=it.artistId?:headerArtistId,
                albumId=it.albumId?:albumId,
                album=it.album.ifBlank{headerTitle},
                artworkUrl=cover,
            )
        } else it.withLikedMusicArt()
    }.map{if(artistPage&&it.videoId!=null&&it.subtitle.isBlank())it.copy(subtitle=headerTitle)else it}
    return DesktopCatalogPage(parsedCards,catalogContinuation(collection?:root),headerTitle,raw=root.toString(),sections=parseHomeSectionsWithStraplines(root).map{section->section.copy(cards=section.cards.map{it.withLikedMusicArt()})},moods=parseHomeMoods(root),artworkUrl=headerArtwork,subtitle=headerSubtitle,editable=catalogRenderer(root,"musicEditablePlaylistDetailHeaderRenderer")!=null||catalogValue(root,"isEditable")=="true"||catalogRenderer(root,"playlistEditEndpoint")!=null,headerSongCount=collectionHeaderSongCount(root),artistName=headerArtistName,artistId=headerArtistId,
        albumTracks=if(albumId!=null)parsedCards.filter{it.kind in setOf(CatalogKind.Song,CatalogKind.Episode)}else emptyList(),artist=artistHeader(root),
        description=if(header!=null)pageDescription(root,header) else "",sorts=pageSorts(root),moodsOfStation=stationMoods(root))
        .let{if(albumId!=null)it.albumAudioTracks() else it}
}

/** Full search and quick results share renderer semantics, never collection-menu video identities. */
internal fun playableSearchTracks(cards: List<ProviderHomeCard>): List<SongItem> = cards
    .filter { it.kind in setOf(CatalogKind.Song, CatalogKind.Episode, CatalogKind.Live)
        && it.videoId?.matches(Regex("[A-Za-z0-9_-]{11}")) == true }
    .distinctBy { it.videoId }.map { it.song() }

internal data class DesktopSearchResult(val cards: List<ProviderHomeCard>, val topResult: ProviderHomeCard? = null,
    /** Feature 9: what YouTube Music says about the spelling; null when it says nothing. */
    val correction: SearchCorrection? = null) {
    val tracks get() = playableSearchTracks(cards)
}
/** Confidence comes from the provider's dedicated shelf, never a local title heuristic. */
internal fun parseDesktopSearchResult(root: JsonElement): DesktopSearchResult {
    val cards=parseDesktopCatalogPage(root).cards
    val shelf=catalogRenderer(root,"musicCardShelfRenderer")
    val top=shelf?.let { parseCatalogCards(buildJsonObject { put("musicCardShelfRenderer",it) }).firstOrNull() }
        ?.takeIf { it.kind in setOf(CatalogKind.Artist,CatalogKind.Album) && it.browseId!=null }
    // Live audit, 21 November 2026: the songs inside an artist's top card come as "Song • 3:49", naming no artist (the
    // card is the artist), so they showed "Song" and then the length. They take the card's artist.
    val inCard=(shelf?.get("contents") as? JsonArray)?.let{contents->parseCatalogCards(contents).map{it.key()}.toSet()}.orEmpty()
    val artist=top?.takeIf{it.kind==CatalogKind.Artist}
    val named=if(artist==null)cards else cards.map{card->
        if(card.videoId!=null&&card.subtitle.isBlank()&&card.key() in inCard)card.copy(subtitle=artist.title,artistId=card.artistId?:artist.browseId)else card}
    return DesktopSearchResult(named,top,searchCorrection(root))
}

/** A row's "Song credits" link is MPTC plus the id of the song's audio track, whichever id the row plays (as the phone's). */
internal fun creditsSongId(menu:JsonElement?):String? = when(menu) {
    is JsonObject -> (menu["browseId"] as? JsonPrimitive)?.contentOrNull?.let {Regex("MPTC([A-Za-z0-9_-]{11})").matchEntire(it)?.groupValues?.get(1)}
        ?: menu.values.firstNotNullOfOrNull(::creditsSongId)
    is JsonArray -> menu.firstNotNullOfOrNull(::creditsSongId)
    else -> null
}

/**
 * Owner, 9 December 2026 ("sometimes songs play the audio of the music video instead of the actual song"), as the
 * phone's MusicVideoPairing: an album page lists most songs by their music video's id, and every client answers that
 * id with the video's audio (its own intro, skits, a longer length), so an album's songs are played by their audio
 * tracks' ids. Lists that are not albums keep their ids: a video someone put in a playlist is meant as that video.
 */
internal fun DesktopCatalogPage.albumAudioTracks():DesktopCatalogPage {
    fun song(card:ProviderHomeCard)=card.songId?.let{card.copy(videoId=it,musicVideo=false,officialMusicVideo=false,isMusic=true)}?:card
    return copy(cards=cards.map(::song),albumTracks=albumTracks.map(::song),sections=sections.map{it.copy(cards=it.cards.map(::song))})
}
