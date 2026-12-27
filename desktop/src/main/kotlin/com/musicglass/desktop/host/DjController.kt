package com.musicglass.desktop

import com.musicglass.desktop.automix.*
import com.musicglass.data.*
import kotlinx.coroutines.*
import java.io.File

internal data class DjPreview(val revision:Long,val current:String?,val entries:List<QueueEntry>,val pinned:Set<String>,val facts:Map<String,DjFacts?>)
internal data class DjView(val open:Boolean=false,val preview:DjPreview?=null,val order:List<String> = emptyList(),val coverage:DjCoverage?=null,
    val analysable:Int=0,val progress:DjProgress?=null,val message:String?=null)
internal sealed interface DjAction {
    data object Open:DjAction;data object Close:DjAction;data object Analyse:DjAction;data object Stop:DjAction;data object Apply:DjAction;data object Undo:DjAction
    data class Mode(val mode:DjMode):DjAction
}
internal class DjController(private val host:HostContext,decoder:PcmDecoderFactory?):AutoCloseable {
    private var authority=host.accounts.token.value
    private var job:Job?=null;private var generation=0L;private var previous:List<String>?=null
    private val analysis=DesktopDjAnalysis(File(host.directory,"dj-analysis"),::source,::available,
        {host.snapshot.let{it.isPlaying||it.playWhenReady||it.isBuffering||it.busy}},decoder?:PcmDecoderFactory{FfmpegPcmDecoder(it)},
        {sha->cachedDjTempo(File(host.directory,"automix/envelopes"),sha)})
    private fun available(song:SongItem):Boolean=djLocalFile(song)!=null||
        (!song.isEpisode&&!song.isLive&&song.available&&song.scope in setOf(Scopes.GUEST,Scopes.LOCAL)&&host.downloads?.repository?.get(Scopes.GUEST,song.id)?.state==DownloadState.Complete)
    /** The tempo "Sort queue" measured for [song], if it ever did. */
    fun tempo(song:SongItem):Double? =analysis.record(song)?.bpm
    fun record(song:SongItem):com.musicglass.desktop.automix.DjRecord? =analysis.record(song)
    private fun source(song:SongItem):DjAudio? {
        djLocalFile(song)?.let{return DjAudio(it)}
        if(!available(song))return null
        return host.downloads?.exportSource(song)?.let{lease->DjAudio(lease.file){lease.close()}}
    }
    private fun post(action:()->Unit){host.scope.launch{host.enqueue(action)}}
    private fun update(preview:DjPreview,message:String?=null)=with(host){
        val at=preview.entries.indexOfFirst{it.queueId==preview.current}
        val slots=preview.entries.drop(at+1).map{DjSlot(it.queueId,preview.facts[it.queueId],it.queueId in preview.pinned)}
        mutableState.value=snapshot.copy(dj=snapshot.dj.copy(preview=preview,order=djOrder(slots,preview.facts[preview.current],snapshot.djMode),coverage=djCoverage(slots),message=message))
    }
    private fun load(message:String?=null)=with(host){
        accountChanged()
        job?.cancel();val gen=++generation;val token=accounts.token.value;val shown=snapshot.asPresented()
        val entries=shown.queueEntries;val revision=shown.queueRevision;val current=shown.currentEntryId;val pins=queueOrder.pinned
        mutableState.value=snapshot.copy(dj=DjView(open=true,message=message))
        job=scope.launch(Dispatchers.IO){
            val cached=cachedDjTempos(File(directory,"automix/envelopes"))
            val streamed=streamedTempos(File(directory,"automix"))
            val facts=entries.associate{entry->
                val song=entry.song
                val local=shown.sourceDescriptors[song.playbackSource] as? DurableAudioSource.Local
                val file=djLocalFile(song)
                val sha=if(local!=null&&file!=null&&file.length()==local.bytes&&file.lastModified()==local.modified)local.sha256 else
                    downloads?.repository?.get(Scopes.GUEST,song.id)?.takeIf{it.state==DownloadState.Complete}?.sha256
                entry.queueId to (analysis.facts(song)?:sha?.let{cached[it]}?.let{DjFacts(it,null)}
                    ?:streamedTempoKey(song).takeIf{it.isNotEmpty()}?.let(streamed::read)?.facts)
            }
            val todo=analysis.analysable(entries.drop(entries.indexOfFirst{it.queueId==current}+1).map{it.song})
            post{if(gen==generation&&accounts.isCurrent(token)&&snapshot.running){update(DjPreview(revision,current,entries,pins,facts),message);mutableState.value=snapshot.copy(dj=snapshot.dj.copy(analysable=todo))}}
        }
    }
    fun handle(action:DjAction):Unit=with(host){
        if(authority!=accounts.token.value){accountChanged();if(action!=DjAction.Open)return}
        when(action){
            DjAction.Open->load()
            DjAction.Close->{generation++;job?.cancel();mutableState.value=snapshot.copy(dj=DjView())}
            is DjAction.Mode->{mutableState.value=snapshot.copy(djMode=action.mode);snapshot.dj.preview?.let{update(it,snapshot.dj.message)}}
            DjAction.Stop->{job?.cancel();load("Analysis stopped; completed results are kept.")}
            DjAction.Analyse->{
                val preview=snapshot.dj.preview?:return
                if(snapshot.dj.progress!=null)return
                val gen=++generation;val token=accounts.token.value;val at=preview.entries.indexOfFirst{it.queueId==preview.current}
                mutableState.value=snapshot.copy(dj=snapshot.dj.copy(progress=DjProgress(0,snapshot.dj.analysable),message=null))
                job=scope.launch{try{analysis.analyse(preview.entries.drop(at+1).map{it.song}){progress->post{if(gen==generation&&accounts.isCurrent(token))mutableState.value=snapshot.copy(dj=snapshot.dj.copy(progress=progress))}}
                    post{if(gen==generation&&accounts.isCurrent(token)&&snapshot.running)load("Analysis complete. Review the updated order.")}
                }catch(cancel:CancellationException){throw cancel}catch(_:Exception){post{if(gen==generation)load("Some audio could not be analysed.")}}}
            }
            DjAction.Apply->{
                val view=snapshot.dj;val p=view.preview?:return;if(view.progress!=null)return
                val shown=snapshot.asPresented()
                val target=djApplyQueue(shown.queueEntries,shown.queueRevision,shown.currentEntryId,p.revision,p.current,p.entries.map{it.queueId},view.order,queueOrder.pinned)
                if(target==null){load("The queue changed. Review the new preview before applying.");return}
                if(target==shown.queueEntries)return
                previous=shown.queueEntries.map{it.queueId};commitQueue(target)
                generation++;job?.cancel();mutableState.value=snapshot.copy(dj=DjView(),djUndoAvailable=true,notificationMessage=DJ_ORDER_APPLIED,undoMessage=DJ_ORDER_APPLIED,clearedSearches=null)
            }
            DjAction.Undo->{
                val before=previous?:return;val shown=snapshot.asPresented();val ids=shown.queueEntries.map{it.queueId}
                val order=djUndoOrder(ids,ids.indexOf(shown.currentEntryId),before,queueOrder.pinned);val byId=shown.queueEntries.associateBy{it.queueId}
                if(order!=ids)commitQueue(order.map(byId::getValue))
                previous=null;mutableState.value=snapshot.copy(djUndoAvailable=false,notificationMessage="DJ order restored")
            }
        }
    }
    fun accountChanged(){val next=host.accounts.token.value;if(authority==next)return;authority=next;generation++;job?.cancel();previous=null;host.mutableState.value=host.snapshot.copy(dj=DjView(),djUndoAvailable=false)}
    override fun close(){generation++;job?.cancel();analysis.close()}
}
