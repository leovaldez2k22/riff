package com.musicglass.desktop

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.ConcurrentHashMap

internal fun interface LyricsLookup {
    suspend fun load(song:SongItem,repository:SyncedLyricsRepository,force:Boolean):LyricsLoadState
    fun choose(song:SongItem,repository:SyncedLyricsRepository,source:String):Flow<LyricsLoadState> = flowOf(LyricsLoadState.Failed("Source selection is unavailable"))
    fun observe(song:SongItem,repository:SyncedLyricsRepository,force:Boolean):Flow<LyricsLoadState> = flow{emit(load(song,repository,force))}
}
/** Owner-approved metadata-only sources. One lazily constructed CIO owner per desktop host. */
internal class DesktopLyricsLookup(
    private val sources:List<LyricsSource>?=null,
    private val transportFactory:()->LyricsHttpTransport={LyricsHttpTransport()},
    private val providerLimitMs:Long=15_000,
    private val staggerMs:Long=1_000,
    private val swapWindowMs:Long=2_000,
    private val clock:()->Long={System.nanoTime()/1_000_000}
):LyricsLookup,AutoCloseable {
    private val transport=lazy(transportFactory)
    private val missing=ConcurrentHashMap<LyricsMemoryKey,Long>()
    override suspend fun load(song:SongItem,repository:SyncedLyricsRepository,force:Boolean):LyricsLoadState=observe(song,repository,force).lastOrNull()?:LyricsLoadState.NoLyrics
    override fun observe(song:SongItem,repository:SyncedLyricsRepository,force:Boolean):Flow<LyricsLoadState> = flow {
        val downloaded=repository.downloaded(song)
        val local=repository.load(song,allowCached=!force)
        if(local is LyricsLoadState.Loaded&&local.document.source.startsWith("Local ")){emit(local);return@flow}
        val known=(local as? LyricsLoadState.Loaded)?.takeUnless{force&&!it.downloaded}
        if(downloaded!=null&&downloaded.documentId!=known?.documentId)emit(downloaded)
        val eligible=song.title.isNotBlank()&&song.artist.isNotBlank()&&song.artist!="Unknown artist"&&song.durationMs>0&&song.title.length<=1000&&song.artist.length<=1000&&song.album.length<=1000
        val protectedDownload=force&&known?.document?.let{it.wordTimed||it.instrumental}==true
        known?.let{emit(it.copy(findingFiner=eligible&&!protectedDownload&&repository.refreshDue(song,it.document)))}
        if(!eligible){if(known==null)emit(repository.cached(song)?:local);return@flow}
        if(protectedDownload||(known!=null&&!force&&!repository.refreshDue(song,known.document)))return@flow
        val key=LyricsMemoryKey.of(song)
        if(!force&&known==null&&(missing[key]?:0)>clock()){emit(LyricsLoadState.NoLyrics);return@flow}
        val query=lyricsQuery(song)
        val ladder=LyricsSourceLadder(sources?:desktopLyricsSources(transport.value),providerLimitMs,staggerMs,swapWindowMs,clock)
        val fallback=if(force)repository.cached(song)else null
        var loaded=known!=null
        ladder.observe(query,song,repository,known).collect{state->
            when {
                state is LyricsLoadState.Loaded->{loaded=true;missing.remove(key);emit(state.copy(findingFiner=true))}
                fallback!=null&&(state is LyricsLoadState.Failed||state==LyricsLoadState.NoLyrics)->{loaded=true;emit(fallback)}
                else->{if(state==LyricsLoadState.NoLyrics){synchronized(missing){missing.entries.removeIf{it.value<=clock()};if(!missing.containsKey(key)&&missing.size>=100)missing.entries.minByOrNull{it.value}?.key?.let{missing.remove(it)};missing[key]=clock()+5*60_000}};emit(state)}
            }
        }
        if(loaded)repository.cached(song)?.let{emit(it.copy(findingFiner=false))}
    }.flowOn(Dispatchers.IO)
    override fun choose(song:SongItem,repository:SyncedLyricsRepository,source:String):Flow<LyricsLoadState> = flow {
        require(source in lyricsSourceChoices(song)) { "This source is unavailable for this song" }
        val ladder=LyricsSourceLadder(sources?:desktopLyricsSources(transport.value),providerLimitMs,staggerMs,swapWindowMs,clock)
        emitAll(ladder.choose(lyricsQuery(song),song,repository,source))
    }.flowOn(Dispatchers.IO)
    override fun close(){if(transport.isInitialized())transport.value.close()}
}

/** Strip an exact uploader/artist prefix and explicitly visual decorations, never live/remix/version text. */
internal fun lyricsRecordingTitle(title:String,artist:String):String {
    val prefix=Regex("^"+Regex.escape(artist)+"\\s+[-–—]\\s+",RegexOption.IGNORE_CASE)
    val withoutArtist=if(artist.isNotBlank())title.replaceFirst(prefix,"")else title
    return lyricsQueryTitle(withoutArtist)
        .replace(Regex("\\s*[\\[(](?:4k|hd|hq)(?: remaster(?:ed)?)?[\\])]",RegexOption.IGNORE_CASE),"").trim()
}

internal val LYRICS_SOURCE_NAMES=listOf("Better Lyrics","Better Lyrics · QQ",LRC_RED_SOURCE,"NetEase Cloud Music","Better Lyrics · Kugou","LRCLIB","YouTube Music","Lyrics.ovh")
internal fun lyricsSourceChoices(song:SongItem)=LYRICS_SOURCE_NAMES.filter {it!="YouTube Music" || lyricsQuery(song).videoId!=null}
internal fun lyricsQuery(song:SongItem):LyricsQuery {
        val artist=playerArtistLabel(song.artist).removeSuffix(" - Topic")
        val track=LyricsTrack(song.id,lyricsRecordingTitle(song.title,artist),artist,song.album,song.durationMs)
        val source=song.playbackSource
        val video=(if(source.startsWith("youtube:"))source.removePrefix("youtube:")else if(source.startsWith("yt:"))source.removePrefix("yt:")else song.id.takeIf{it.startsWith("yt:")}?.removePrefix("yt:"))?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{11}"))}
        return LyricsQuery(track,video)
}
internal enum class LyricsFallback { Miss, Unreachable }
internal data class LyricsSourceSelection(val source:String?=null,val loading:Boolean=false,val missed:Set<String> = emptySet(),val fallback:LyricsFallback?=null,val fallbackSource:String?=null)

internal data class LyricsMemoryKey(val scope:String,val id:String,val title:String,val artist:String,val album:String,val duration:Long) {
    companion object {fun of(song:SongItem)=LyricsMemoryKey(song.scope,song.id,song.title,song.artist,song.album,song.durationMs)}
}
internal data class RememberedLyricsChoice(val selection:LyricsSourceSelection,val manual:LyricsLoadState.Loaded?)
