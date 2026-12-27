package com.musicglass.desktop

internal fun queueRecordingKey(title:String,artist:String):String {
    val clean=title.replace(Regex("(?i)\\s*[\\[(](?:official\\s+)?(?:music\\s+)?(?:video|audio|lyrics?|visuali[sz]er)[\\])]"),"")
    val primary=playerArtistLabel(artist).removeSuffix(" - Topic").split(Regex("(?i)\\s+(?:&|feat\\.?|ft\\.?)\\s+|,\\s*")).first().trim()
    return lyricsNormalize(clean)+":"+lyricsNormalize(primary)
}

/** A song with no title is only ever itself: two untitled songs are not one recording (phone ProviderCatalog). */
internal fun queueRecordingKey(title:String?,artist:String?,videoId:String):String =
    if(title.isNullOrBlank())"id:$videoId" else queueRecordingKey(title,artist.orEmpty())

internal fun radioSeed(entry:QueueEntry):String?=entry.song.playbackSource.removePrefix("youtube:").takeIf{
    entry.song.playbackSource.startsWith("youtube:")&&it.matches(Regex("[A-Za-z0-9_-]{11}"))&&!entry.song.isEpisode
}
/**
 * [owner]: the account the radio's songs play under. Owner, 27 November 2026: a signed-in seed's radio was queued as guest
 * songs, so it played signed out (no Premium, not the account's plays); it now takes the seed's account, as the phone.
 */
internal fun radioCandidates(cards:List<ProviderHomeCard>,entries:List<QueueEntry>,blocked:List<com.musicglass.data.NeverPlayEntry> = emptyList(),excluded:Set<String> = emptySet(),owner:String=com.musicglass.data.Scopes.GUEST):List<SongItem> {
    val known=entries.mapNotNull(::radioSeed).toSet()+excluded
    val recordings=entries.map{queueRecordingKey(it.song.title,it.song.artist,radioSeed(it)?:it.song.id)}.toSet()
    fun cardKey(card:ProviderHomeCard)=queueRecordingKey(card.title,card.subtitle,card.videoId.orEmpty())
    return cards.filter{it.kind==CatalogKind.Song&&it.videoId?.matches(Regex("[A-Za-z0-9_-]{11}"))==true&&it.videoId !in known&&cardKey(it) !in recordings}
        .distinctBy{it.videoId}.distinctBy(::cardKey).map{it.heard().song(owner)}.filterNot{neverPlayBlocks(it,blocked)}
}

/** Android's single-item radio recovery: one next page, related shelf, then the real artist catalogue/search. */
internal suspend fun resolveRadioPage(seed:String,cursor:String?,next:suspend (String?)->DesktopCatalogPage,related:suspend (String)->DesktopCatalogPage,artistSearch:suspend (String)->List<ProviderHomeCard>):DesktopCatalogPage {
    val first=next(cursor);var cards=first.cards;var token=first.next;val raw=listOfNotNull(first.raw?.let{kotlinx.serialization.json.Json.parseToJsonElement(it)}).toMutableList()
    fun hasAnother()=cards.any{it.videoId!=null&&it.videoId!=seed&&it.kind==CatalogKind.Song}
    suspend fun optional(action:suspend ()->DesktopCatalogPage):DesktopCatalogPage?=try{action()}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}
    if(!hasAnother()&&token!=null&&token!=cursor)optional{next(token)}?.let{page->
        cards=(cards+page.cards).distinctBy{it.key()};token=page.next
        page.raw?.let{raw+=kotlinx.serialization.json.Json.parseToJsonElement(it)}
    }
    if(!hasAnother())first.raw?.let{kotlinx.serialization.json.Json.parseToJsonElement(it)}?.let(::relatedBrowseId)?.let{id->optional{related(id)}?.let{page->
        cards=(cards+page.cards).distinctBy{it.key()};page.raw?.let{raw+=kotlinx.serialization.json.Json.parseToJsonElement(it)}
    }}
    var artistFallback=false
    if(!hasAnother())cards.firstOrNull{it.videoId==seed}?.subtitle?.takeIf{it.isNotBlank()}?.let{artist->
        val found=try{artistSearch(playerArtistLabel(artist))}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){emptyList()}
        cards=(cards+found).distinctBy{it.key()};artistFallback=found.isNotEmpty()
    }
    return first.copy(cards=cards,next=token?.takeUnless{it==cursor},raw=if(artistFallback)null else kotlinx.serialization.json.JsonArray(raw).toString())
}

/** Android QueueCoordinator (audited 23 November 2026): recommendations stop at this many entries when added on their own. */
internal const val RADIO_QUEUE_AUTO_LIMIT = 80
/** Q18-096: on-demand extension when the listener scrolls to the end of the queue. */
internal const val RADIO_QUEUE_LIMIT = 200
/**
 * At most this many in one round. Owner, 11 December 2026 ("only a few songs are showing up" in the queue): a radio
 * began with its song and six more (Android's round); it now takes up to a page of YouTube's recommendations.
 */
internal const val RADIO_ROUND_SIZE = 25
internal const val NO_MORE_RECOMMENDATIONS = "No more playable recommendations right now"

/** Android QueueCoordinator.radioShouldExtend (Task 13.12 / D34). */
internal fun radioShouldExtend(
    onDemand: Boolean,
    ready: Boolean,
    playing: Boolean,
    remaining: Int,
    size: Int,
    busy: Boolean,
): Boolean = !busy && if (onDemand) size < RADIO_QUEUE_LIMIT else ready && playing && remaining <= 4 && size < RADIO_QUEUE_AUTO_LIMIT

/** How many recommendations a round may add to a queue of [size]: none once it reaches the limit. */
internal fun radioAdditions(size: Int, onDemand: Boolean = false): Int =
    minOf(RADIO_ROUND_SIZE, (if (onDemand) RADIO_QUEUE_LIMIT else RADIO_QUEUE_AUTO_LIMIT) - size).coerceAtLeast(0)

/** How many recommendations an automatic round may add to a queue of [size]: none once it reaches the limit. */
internal fun radioAutoAdditions(size: Int): Int = radioAdditions(size, onDemand = false)

/** The account a radio seeded by [seed] plays under: the seed's own account, or guest. */
internal fun radioOwner(seed:QueueEntry?):String=seed?.song?.scope?.takeIf{it.startsWith("account_")}?:com.musicglass.data.Scopes.GUEST
