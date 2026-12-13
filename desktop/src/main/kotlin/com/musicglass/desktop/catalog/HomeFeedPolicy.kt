package com.musicglass.desktop

import kotlinx.serialization.json.*

internal typealias HostCommandSink=(DesktopCommand)->Unit
internal data class HomeMood(val title:String,val browseId:String,val params:String?)
internal const val SPEED_DIAL_SIZE=27
internal fun ProviderHomeCard.podcastLike()=kind in setOf(CatalogKind.Podcast,CatalogKind.Episode)||subtitle.contains("podcast",true)
internal fun podcastShelf(shelf:ProviderHomeSection)=shelf.title.contains("podcast",true)||shelf.cards.count{it.podcastLike()}>shelf.cards.size/2
internal fun listenAgainShelf(shelf:ProviderHomeSection)=shelf.title.contains("listen again",true)
internal fun homeDiscoveryShelves(shelves:List<ProviderHomeSection>)=shelves.filterNot(::listenAgainShelf)
internal fun withSpeedDialPins(pins:List<ProviderHomeCard>,candidates:List<ProviderHomeCard>)=(pins+candidates).distinctBy{it.key()}.take(SPEED_DIAL_SIZE)
internal fun homeSpeedDialCandidates(recent:List<ProviderHomeCard>,shelves:List<ProviderHomeSection>):List<ProviderHomeCard> {
    fun ProviderHomeCard.playableSong()=kind==CatalogKind.Song&&videoId!=null&&!podcastLike()
    val music=shelves.filterNot(::podcastShelf)
    val listen=music.filter(::listenAgainShelf).flatMap{it.cards}.filter{it.playableSong()}
    val other=recent+music.filterNot(::listenAgainShelf).flatMap{it.cards}
    return (listen+other.filter{it.playableSong()}).distinctBy{it.key()}.take(SPEED_DIAL_SIZE)
}
/** Songs fetched to top up Quick picks, and the song whose radio they came from. */
internal data class HomePicksRefill(val seed:String?=null,val cards:List<ProviderHomeCard> = emptyList())

/** The song whose radio refills Quick picks: its first playable song. */
internal fun quickPicksSeed(shelf:ProviderHomeSection):String?=shelf.cards.firstNotNullOfOrNull{card->card.videoId?.takeIf{card.kind==CatalogKind.Song}}

/**
 * Owner, 22 November 2026: speed dial and Quick picks showed the same songs. Speed dial is the phone's and stays as it
 * is; Quick picks leaves out what speed dial already shows and is topped up from [refill] to its own length, so it never
 * repeats speed dial and keeps its size. With nothing to show it goes away.
 */
internal fun withoutSpeedDialSongs(shelf:ProviderHomeSection,speed:List<ProviderHomeCard>,refill:List<ProviderHomeCard> = emptyList()):ProviderHomeSection? {
    if(speed.isEmpty())return shelf
    val shown=speed.mapTo(HashSet()){it.key()}
    val shownIds=speed.mapNotNullTo(HashSet()){it.videoId}
    val kept=shelf.cards.filterNot{it.key() in shown||it.videoId in shownIds}
    if(kept.size==shelf.cards.size)return shelf
    val keptIds=kept.mapNotNullTo(HashSet()){it.videoId}
    val extra=refill.filterNot{it.key() in shown||it.videoId in shownIds||it.videoId in keptIds}
    return shelf.copy(cards=(kept+extra).distinctBy{it.key()}.take(shelf.cards.size)).takeIf{it.cards.isNotEmpty()}
}
/** The song a card plays or is a radio mix of ("RDAMVM" + its video id), for spotting a song speed dial already shows. */
internal fun ProviderHomeCard.seedSong():String?=videoId
    ?:browseId?.removePrefix("VL")?.takeIf{it.startsWith("RDAMVM")}?.removePrefix("RDAMVM")?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{11}"))}

/**
 * Owner, 22 November 2026: Song mixes offered the same music as speed dial: YouTube Music makes one mix per song you
 * play, from the same songs speed dial shows. A shelf other than Quick picks leaves out the songs and song mixes speed dial
 * already shows, and goes away when nothing is left.
 */
internal fun withoutSpeedDialRepeats(shelf:ProviderHomeSection,speed:List<ProviderHomeCard>):ProviderHomeSection? {
    if(speed.isEmpty())return shelf
    val keys=speed.mapTo(HashSet()){it.key()};val songs=speed.mapNotNullTo(HashSet()){it.seedSong()}
    val kept=shelf.cards.filterNot{it.key() in keys||it.seedSong() in songs}
    return if(kept.size==shelf.cards.size)shelf else shelf.copy(cards=kept).takeIf{kept.isNotEmpty()}
}
internal fun parseHomeSections(root:JsonElement):List<ProviderHomeSection> {
    val sections=mutableListOf<ProviderHomeSection>()
    fun visit(node:JsonElement) {when(node) {
        is JsonObject->{
            val shelf=listOf("musicCarouselShelfRenderer","musicShelfRenderer","musicImmersiveCarouselShelfRenderer").firstNotNullOfOrNull{node[it] as? JsonObject}
            if(shelf!=null) {
                val header=(shelf["header"] as? JsonObject)?.get("musicCarouselShelfBasicHeaderRenderer") as? JsonObject
                val title=catalogText(header?.get("title")).ifBlank{catalogText(shelf["title"])}
                val cards=(shelf["contents"] as? JsonArray)?.flatMap(::parseCatalogCards)?.distinctBy{it.key()}.orEmpty()
                // Owner (#14): read the shelf's actual "See all" / moreContentButton endpoint rather than blindly
                // grabbing the first browseEndpoint inside header (which on Listen again can be the user's UC profile).
                val more=catalogShelfMore(shelf)
                if(title.isNotBlank()&&cards.isNotEmpty())sections+=ProviderHomeSection(title,cards,more)
            }
            node.values.forEach(::visit)
        }
        is JsonArray->node.forEach(::visit)
        else->Unit
    }}
    visit(root);return sections.distinctBy{it.title}
}
internal fun parseHomeMoods(root:JsonElement):List<HomeMood> {
    val result=linkedMapOf<String,HomeMood>()
    fun visit(node:JsonElement) {when(node) {
        is JsonObject->{
            val chip=(node["chipCloudChipRenderer"]?:node["musicNavigationButtonRenderer"]) as? JsonObject
            if(chip!=null) {
                val title=catalogText(chip["text"]).ifBlank{catalogText(chip["buttonText"])}
                val endpoint=chip["navigationEndpoint"]?:chip["clickCommand"]?:chip["command"]
                val id=catalogValue(endpoint,"browseId");val params=catalogValue(endpoint,"params")
                if(title.isNotBlank()&&title != "All"&&id!=null)result[title]=HomeMood(title,id,params)
            }
            node.values.forEach(::visit)
        }
        is JsonArray->node.forEach(::visit)
        else->Unit
    }}
    visit(root);return result.values.toList()
}
internal fun encodeHomeMood(mood:HomeMood?)=mood?.let{buildJsonObject{put("title",it.title.take(200));put("id",it.browseId.take(300));it.params?.let{value->put("params",value.take(32768))}}}?:JsonNull
internal fun decodeHomeMood(value:JsonElement?):HomeMood? {
    val o=value as? JsonObject?:return null
    val title=o["title"]?.textOrNull?.takeIf{it.isNotBlank()&&it.length<=200}?:return null
    val id=o["id"]?.textOrNull?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,300}"))}?:return null
    return HomeMood(title,id,o["params"]?.textOrNull?.takeIf{it.length<=32768})
}
internal fun encodeSpeedDialPins(cards:List<ProviderHomeCard>)=JsonArray(cards.take(SPEED_DIAL_SIZE).map{card->buildJsonObject {
    put("musicVideo",card.musicVideo);put("officialMusicVideo",card.officialMusicVideo);card.trackNumber?.let{put("trackNumber",it)};put("title",card.title.take(300));put("subtitle",card.subtitle.take(300));put("kind",card.kind.name)
    card.videoId?.let{put("video",it)};card.browseId?.let{put("browse",it)};card.artworkUrl?.let{put("art",it.take(4096))}
    card.artistId?.let{put("artist",it.take(300))};card.albumId?.let{put("albumId",it.take(300))};put("album",card.album.take(300))
}})
internal fun decodeSpeedDialPins(value:JsonElement?):List<ProviderHomeCard> =(value as? JsonArray).orEmpty().take(SPEED_DIAL_SIZE).mapNotNull {row->
    val o=row as? JsonObject?:return@mapNotNull null
    fun text(key:String)=o[key]?.textOrNull.orEmpty()
    val video=text("video").takeIf{it.matches(Regex("[A-Za-z0-9_-]{11}"))}
    val browse=text("browse").takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,300}"))}
    if(video==null&&browse==null)return@mapNotNull null
    ProviderHomeCard(text("title").take(300),text("subtitle").take(300),text("art").takeIf{it.startsWith("https://")&&it.length<=4096}?:video?.let(::providerArtworkUrl),video,browse,
        CatalogKind.entries.firstOrNull{it.name==text("kind")}?:if(video!=null)CatalogKind.Song else CatalogKind.Playlist,
        text("artist").takeIf{it.isNotBlank()},text("albumId").takeIf{it.isNotBlank()},text("album").take(300),
        // DESK-HOST-02: `jsonPrimitive` throws for an object or array, and this field was the one decode not wrapped
        // in runCatching, so a forward-compatible settings file aborted start-up instead of taking its default.
        musicVideo=(o["musicVideo"] as? JsonPrimitive)?.booleanOrNull?:false,
        officialMusicVideo=(o["officialMusicVideo"] as? JsonPrimitive)?.booleanOrNull?:false,
        trackNumber=(o["trackNumber"] as? JsonPrimitive)?.intOrNull?.takeIf{it in 1..1000000})
}.distinctBy{it.key()}

internal fun mergeHomeSections(previous:List<ProviderHomeSection>,next:List<ProviderHomeSection>):List<ProviderHomeSection> {
    val merged=linkedMapOf<String,ProviderHomeSection>()
    for(section in previous+next) {
        val old=merged[section.title]
        merged[section.title]=if(old==null)section else old.copy(cards=(old.cards+section.cards).distinctBy{it.key()},more=section.more?:old.more)
    }
    return merged.values.toList()
}

internal fun homeFeedKey(scope:String,command:DesktopCommand.BrowseProvider)=ScopedFeedKey(scope,"home:${command.id}:${command.params.orEmpty()}",command.cursor)

/**
 * Android PageMemoryCache's feed windows: Home is fresh for one window, 06:00 to 18:00 or 18:00 to 06:00 local time,
 * so a Riff left open all day shows the evening's feed after 18:00 instead of the morning's.
 */
internal fun feedWindow(now:java.time.ZonedDateTime):java.time.Instant {
    val date=now.toLocalDate();val hour=now.hour
    return (if(hour<6)date.minusDays(1).atTime(18,0) else date.atTime(if(hour<18)6 else 18,0)).atZone(now.zone).toInstant()
}
internal fun nextFeedRefresh(now:java.time.ZonedDateTime):java.time.Instant =
    (when{now.hour<6->now.toLocalDate().atTime(6,0);now.hour<18->now.toLocalDate().atTime(18,0);else->now.toLocalDate().plusDays(1).atTime(6,0)}).atZone(now.zone).toInstant()
