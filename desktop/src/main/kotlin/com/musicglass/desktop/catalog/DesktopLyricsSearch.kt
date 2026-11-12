package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class LyricsSearchResult(val revision:Long,val hits:List<LyricsSearchHit>)
internal interface LyricsSearchSource {
    val revisions:StateFlow<Long>
    suspend fun search(scope:String,query:String):LyricsSearchResult
    suspend fun invalidate()
}

/** Current-scope complete downloads only; all decoding, indexing and candidate confirmation stays off the UI thread. */
internal class DesktopLyricsSearch(private val store:SqliteLibraryRepository,private val documents:SyncedLyricsRepository):LyricsSearchSource {
    private val saved=DownloadedLyricsRepository(store)
    private val candidates=LyricsPhraseCandidates(store)
    override val revisions get()=saved.revisions
    private val guard=Mutex()
    private data class Built(val scope:String,val revision:Long,val songs:Map<String,LyricsIndexedSong>)
    private var built:Built?=null
    override suspend fun invalidate()=withContext(Dispatchers.IO){guard.withLock{built=null;candidates.clear();Unit}}
    override suspend fun search(scope:String,query:String):LyricsSearchResult=withContext(Dispatchers.IO){guard.withLock {
        val key=lyricsSearchKey(query)
        if(!lyricsSearchUsable(key))return@withLock LyricsSearchResult(revisions.value,emptyList())
        var current=built?.takeIf{it.scope==scope && it.revision==revisions.value}
        while(current==null){
            currentCoroutineContext().ensureActive()
            val snapshot=saved.snapshot(scope,LYRICS_SEARCH_MAX_SONGS)
            val songs=snapshot.rows.mapNotNull {row->
                currentCoroutineContext().ensureActive()
                val t=row.track
                val song=EmptyDesktopTrack.copy(id=t.id,title=t.title,artist=t.artist,album=t.album,durationMs=t.durationMs,
                    scope=t.scope,sourcePath=t.sourcePath,artworkKey=t.artworkKey,artworkUrl=t.artworkUrl,artistId=t.artistId,albumId=t.albumId,available=t.available,isEpisode=t.isEpisode)
                lyricsIndexSong(song,documents.savedDocument(song,row.payload))
            }
            if(snapshot.revision!=revisions.value)continue
            candidates.replace(scope,songs.asSequence().map{it.track.id to LyricsPhraseCandidates.songTokens(it.keys)})
            current=Built(scope,snapshot.revision,songs.associateBy{it.track.id}).also{built=it}
        }
        val found=lyricsSearchCandidates(candidates,scope,current.songs,query)
        LyricsSearchResult(current.revision,found)
    }}
}

/** FTS narrows rows only. Android's exact matcher determines the excerpt, first matching line and hit limit. */
internal fun lyricsSearchCandidates(candidates:LyricsPhraseCandidates,scope:String,index:Map<String,LyricsIndexedSong>,query:String):List<LyricsSearchHit> {
    val key=lyricsSearchKey(query);if(!lyricsSearchUsable(key))return emptyList()
    val hits=mutableListOf<LyricsSearchHit>();var offset=0
    while(hits.size<LYRICS_SEARCH_MAX_HITS){
        val ids=candidates.candidates(scope,key,offset)
        if(ids.isEmpty())break
        hits+=lyricsSearch(ids.mapNotNull(index::get),query).take(LYRICS_SEARCH_MAX_HITS-hits.size)
        offset+=ids.size
        if(ids.size<128)break
    }
    // Covers/duplicate recordings often share an excerpt. Fold/map each distinct excerpt once per query.
    val spans=mutableMapOf<String,IntRange?>()
    return hits.map{hit->hit.copy(highlight=spans.getOrPut(hit.excerpt){lyricsSearchHighlight(hit.excerpt,query)})}
}

/** Map a folded match back to the original UTF-16 span, including accents/width and the two-line separator. */
internal fun lyricsSearchHighlight(excerpt:String,query:String):IntRange? {
    val key=lyricsSearchKey(query);if(key.isEmpty())return null
    val start=lyricsSearchKey(excerpt).indexOf(key);if(start<0)return null
    fun boundary(target:Int):Int {
        var low=0;var high=excerpt.length+1
        while(low<high){val mid=(low+high) ushr 1
            if(mid<=excerpt.length && lyricsSearchKey(excerpt.substring(0,mid)).length<=target)low=mid+1 else high=mid}
        return low
    }
    var from=(boundary(start)-1).coerceIn(0,excerpt.length)
    var until=(boundary(start+key.length)-1).coerceIn(from,excerpt.length)
    if(from>0 && from<excerpt.length && excerpt[from].isLowSurrogate())from--
    if(until<excerpt.length && until>0 && excerpt[until-1].isHighSurrogate())until++
    while(until>from && excerpt[until-1].isWhitespace())until--
    return (from until until).takeUnless{it.isEmpty()}
}
