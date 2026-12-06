package com.musicglass.desktop

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

internal data class LyricsQuery(val track:LyricsTrack,val videoId:String?=null)
/** A tied checked recording search remains an explicit choice rather than an arbitrary first match. */
internal data class LyricsSourceAnswer(val candidate:LyricsCandidate?=null,val ambiguous:List<LyricsCandidate> = emptyList())
internal interface LyricsSource {
    val id:String
    val tier:Int
    val checked:Boolean
    suspend fun find(query:LyricsQuery):LyricsSourceAnswer
}

/** Android's parallel tiers, bounded providers, short rank-swap window, staggered word hosts and one retry for a timed-out word source. */
internal class LyricsSourceLadder(
    private val sources:List<LyricsSource>,
    private val providerLimitMs:Long=15_000,
    private val staggerMs:Long=1_000,
    private val swapWindowMs:Long=2_000,
    private val clock:()->Long={System.nanoTime()/1_000_000},
    /**
     * NET-04: tier-3 word-sync sources start one after another instead of all in the first 200 ms of audio fetch. The
     * first starts at once; each later host waits this long and is skipped when an earlier answer already outranks it.
     * A single tier-3 source starts with no wait.
     */
    private val tier3StaggerMs:Long=300L
) {
    init{require(sources.size<=8&&sources.map{it.id}.distinct().size==sources.size);require(providerLimitMs in 1..60_000&&staggerMs in 0..15_000&&swapWindowMs in 0..15_000&&tier3StaggerMs in 0..15_000);sources.forEach{require(it.tier in 0..3)}}
    /** A manual source bypasses tier/rank selection and all cache writes. */
    fun choose(query:LyricsQuery,song:SongItem,repository:SyncedLyricsRepository,only:String):Flow<LyricsLoadState> = flow {
        val source=sources.singleOrNull {it.id==only && (it.id!="YouTube Music" || query.videoId!=null)}
        if(source==null){emit(LyricsLoadState.NoLyrics);return@flow}
        try {
            val answer=withTimeoutOrNull(providerLimitMs){source.find(query)}
            if(answer==null){emit(LyricsLoadState.Failed("Lyrics source timed out"));return@flow}
            require(answer.ambiguous.size<=20)
            fun valid(c:LyricsCandidate)=c.source==source.id && c.raw.length<=1_000_000 && c.url.length<=4096 &&
                lyricsMatchScore(query.track,c.title,c.artist,c.durationMs)>0
            val alternatives=answer.ambiguous.filter(::valid).filter {repository.document(song,it)!=null}
            if(alternatives.isNotEmpty()){emit(LyricsLoadState.Ambiguous(alternatives));return@flow}
            val result=answer.candidate?.takeIf(::valid)?.let {repository.preview(song,it)}
            currentCoroutineContext().ensureActive()
            emit(result?.takeIf {it.document.instrumental || it.document.lines.any {line->line.text.isNotBlank() || line.backing!=null}}?:LyricsLoadState.NoLyrics)
        }catch(cancel:CancellationException){throw cancel}
        catch(_:Exception){emit(LyricsLoadState.Failed("Lyrics source could not be reached"))}
    }
    private data class Best(val document:LyricsDocument?,val shownAt:Long)
    private class Running(val source:LyricsSource){var job:Job?=null;@Volatile var timedOut=false}
    fun observe(query:LyricsQuery,song:SongItem,repository:SyncedLyricsRepository,known:LyricsLoadState.Loaded?=null):Flow<LyricsLoadState> = channelFlow {
        val best=AtomicReference(Best(known?.document,clock()))
        val ranking=Mutex();val running=CopyOnWriteArrayList<Running>();val answered=AtomicInteger();val errors=AtomicInteger()
        val settled=MutableStateFlow(0);val ambiguous=AtomicReference<List<LyricsCandidate>>(emptyList())
        val guest=lyricsTitleNamesGuest(query.track.title)
        val upgrading=known?.document?.timed==true
        val unsure=guest&&known?.document?.source in LYRICS_UNCHECKED_SOURCES
        fun canOutrank(source:LyricsSource):Boolean {
            val current=best.get();val shown=current.document?:return true
            if(guest&&shown.source in LYRICS_UNCHECKED_SOURCES&&source.checked)return true
            return source.tier>shown.quality||(source.tier==shown.quality&&lyricsProviderPriority(source.id)<lyricsProviderPriority(shown.source)&&clock()-current.shownAt<=swapWindowMs)
        }
        fun cancelOutranked(){running.filter{it.job?.isActive==true&&!canOutrank(it.source)}.forEach{it.job?.cancel()}}
        suspend fun offer(source:LyricsSource,candidate:LyricsCandidate){
            require(candidate.source==source.id&&candidate.raw.length<=1_000_000&&candidate.url.length<=4096)
            val document=repository.document(song,candidate)?:return
            if(!document.instrumental&&document.lines.none{it.text.isNotBlank()||it.backing!=null})return
            ranking.withLock {
                val current=best.get()
                if(lyricsReplaces(document,current.document,clock()-current.shownAt,swapWindowMs,guest)){
                    currentCoroutineContext().ensureActive()
                    val accepted=repository.accept(song,candidate.raw,candidate.format,candidate.source,candidate.url,candidate.instrumental,markSearched=false)
                    if(accepted is LyricsLoadState.Loaded){best.set(Best(accepted.document,clock()));send(accepted)}
                }
            }
            cancelOutranked();settled.update{it+1}
        }
        fun start(source:LyricsSource):Running? {
            if(!canOutrank(source))return null
            val state=Running(source)
            state.job=launch(start=CoroutineStart.LAZY){
                try{
                    val complete=withTimeoutOrNull(providerLimitMs){
                        val result=source.find(query);answered.incrementAndGet()
                        require(result.ambiguous.size<=20)
                        if(result.ambiguous.isNotEmpty())ambiguous.compareAndSet(emptyList(),result.ambiguous)
                        result.candidate?.let{offer(source,it)}
                        true
                    }
                    if(complete==null){state.timedOut=true;errors.incrementAndGet()}
                }catch(cancel:CancellationException){throw cancel}
                catch(_:Exception){errors.incrementAndGet()}
                finally{settled.update{it+1}}
            }
            running+=state;state.job!!.start();return state
        }
        suspend fun awaitStarted(){
            val watch=launch{while(isActive){delay(100);cancelOutranked()}}
            try{running.mapNotNull{it.job}.joinAll()}finally{watch.cancelAndJoin()}
        }
        val word=CopyOnWriteArrayList<Running>()
        val tier3=sources.filter{it.tier==3}
        tier3.firstOrNull()?.let{source->start(source)?.let{word+=it}}
        val wordLauncher=if(tier3.size<=1)null else launch{
            for(source in tier3.drop(1)){
                if(tier3StaggerMs>0)delay(tier3StaggerMs)
                ensureActive()
                // An earlier word answer outside the rank-swap window keeps its place: a later host is not contacted.
                if(!canOutrank(source))continue
                start(source)?.let{word+=it}
            }
        }
        if(!upgrading||unsure){
            withTimeoutOrNull(staggerMs){settled.first{best.get().document?.wordTimed==true||word.none{it.job?.isActive==true}}}
            sources.filter{it.tier in 1..2}.forEach(::start)
        }
        awaitStarted()
        wordLauncher?.join()
        if(wordLauncher!=null)awaitStarted()
        if(!upgrading&&best.get().document?.timed!=true&&best.get().document?.instrumental!=true){sources.filter{it.tier==0}.forEach(::start);awaitStarted()}
        if(best.get().document?.wordTimed!=true){word.filter{it.timedOut}.map{it.source}.forEach(::start);awaitStarted()}
        ensureActive()
        if(best.get().document!=null)repository.markSearched(song)
        else when {
            ambiguous.get().isNotEmpty()->send(LyricsLoadState.Ambiguous(ambiguous.get()))
            errors.get()>0&&answered.get()==0->send(LyricsLoadState.Failed("Lyrics services could not be reached; local and saved lyrics remain available"))
            else->send(LyricsLoadState.NoLyrics)
        }
    }
}
