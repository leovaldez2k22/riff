package com.musicglass.desktop

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

internal enum class SearchMode { Catalog,Lyrics }

/** Library-owned jobs are cancelled/joined by its existing bounded close path, never by the actor. */
internal fun HostContext.launchLyricsWork(block:suspend CoroutineScope.()->Unit):Job =
    library?.launchLyricsWork(block)?:scope.launch(Dispatchers.IO,block=block)

internal fun HostContext.attachLyricsSearch(source:LyricsSearchSource) {
    lyricsSearchWatch?.cancel();lyricsSearchSource=source;library?.ownLyricsSearch(source)
    lyricsSearchWatch=launchLyricsWork{source.revisions.collect {
        source.invalidate()
        if(snapshot.running && snapshot.searchMode==SearchMode.Lyrics)enqueue {if(snapshot.running && snapshot.searchMode==SearchMode.Lyrics)searchLyrics(snapshot.searchQuery)}
    }}
}
internal fun HostContext.setSearchMode(mode:SearchMode) {
    if(snapshot.searchMode==mode)return
    searchJob?.cancel();suggestionsJob?.cancel();searchGeneration.incrementAndGet()
    // A remembered lyric must not become an online query merely by leaving this mode.
    val query=if(mode==SearchMode.Lyrics)snapshot.searchQuery else ""
    mutableState.value=snapshot.copy(searchMode=mode,searchQuery=query,lyricsSearchHits=emptyList(),
        searchResults=emptyList(),searchCards=emptyList(),searchTopResult=null,suggestions=SearchSuggestions(),searchStatus=null)
    if(mode==SearchMode.Lyrics)searchLyrics(query)
}
internal fun HostContext.searchLyrics(text:String) {
    val query=text.take(200);val ticket=searchGeneration.incrementAndGet()
    searchJob?.cancel();suggestionsJob?.cancel()
    val usable=lyricsSearchUsable(lyricsSearchKey(query))
    mutableState.value=snapshot.copy(searchQuery=query,searchResults=emptyList(),searchCards=emptyList(),searchTopResult=null,
        suggestions=SearchSuggestions(),lyricsSearchHits=emptyList(),searchStatus=when {
            query.isBlank()->"Search lyrics saved with this account's complete downloads."
            !usable->"Enter at least four letters, or two non-Latin characters."
            else->"Searching downloaded lyrics…"
        })
    if(!usable)return
    val token=accounts.token.value;val source=lyricsSearchSource
    if(source==null){mutableState.value=snapshot.copy(searchStatus="Downloaded lyrics need local storage.");return}
    fun current()=snapshot.running && ticket==searchGeneration.get() && accounts.isCurrent(token) && snapshot.searchMode==SearchMode.Lyrics
    searchJob=launchLyricsWork{
        try {
            delay(250)
            // Night 27 November 2026: the desktop keeps every download as public (guest) and shows them under every
            // account, so the downloaded lyrics are searched there; the account's own scope never holds a download.
            val result=source.search(com.musicglass.data.Scopes.GUEST,query)
            if(current())enqueue {if(current() && source.revisions.value==result.revision)mutableState.value=snapshot.copy(lyricsSearchHits=result.hits,
                searchStatus=if(result.hits.isEmpty())"No matching downloaded lyrics."else null)}
        }catch(cancel:CancellationException){throw cancel}
        catch(_:Exception){if(current())enqueue {if(current())mutableState.value=snapshot.copy(searchStatus="Downloaded lyrics could not be searched; try again.",lyricsSearchHits=emptyList())}}
    }
}
