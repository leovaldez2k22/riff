package com.musicglass.desktop

internal fun queueRecordingKey(title:String,artist:String):String {
    val clean=title.replace(Regex("(?i)\\s*[\\[(](?:official\\s+)?(?:music\\s+)?(?:video|audio|lyrics?|visuali[sz]er)[\\])]"),"")
    val primary=playerArtistLabel(artist).removeSuffix(" - Topic").split(Regex("(?i)\\s+(?:&|feat\\.?|ft\\.?)\\s+|,\\s*")).first().trim()
    return lyricsNormalize(clean)+":"+lyricsNormalize(primary)
}

internal fun radioSeed(entry:QueueEntry):String?=entry.song.playbackSource.removePrefix("youtube:").takeIf{
    entry.song.playbackSource.startsWith("youtube:")&&it.matches(Regex("[A-Za-z0-9_-]{11}"))&&!entry.song.isEpisode
}
internal fun radioCandidates(cards:List<ProviderHomeCard>,entries:List<QueueEntry>,blocked:List<com.musicglass.data.NeverPlayEntry> = emptyList(),excluded:Set<String> = emptySet()):List<SongItem> {
    val known=entries.mapNotNull(::radioSeed).toSet()+excluded
    val recordings=entries.map{queueRecordingKey(it.song.title,it.song.artist)}.toSet()
    return cards.filter{it.kind==CatalogKind.Song&&it.videoId?.matches(Regex("[A-Za-z0-9_-]{11}"))==true&&it.videoId !in known&&queueRecordingKey(it.title,it.subtitle) !in recordings}
        .distinctBy{it.videoId}.distinctBy{queueRecordingKey(it.title,it.subtitle)}.map{it.song()}.filterNot{neverPlayBlocks(it,blocked)}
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
