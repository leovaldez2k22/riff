package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import kotlinx.coroutines.*

internal enum class M4aPhase { Idle, Inspecting, Asking, Choosing, Replace, Working, Result }
internal data class M4aView(val operation:Long=0,val phase:M4aPhase=M4aPhase.Idle,val title:String="",val mode:M4aMode=M4aMode.Unsupported,
    val hasLyrics:Boolean=false,val lyrics:Boolean=false,val progress:Float=0f,val destination:M4aDestination?=null,val message:String?=null,val fileName:String="Riff export.m4a")
internal sealed interface M4aAction {
    data class Begin(val song:SongItem):M4aAction
    data class Lyrics(val operation:Long):M4aAction
    data class Choose(val operation:Long):M4aAction
    data class Destination(val operation:Long,val file:File?):M4aAction
    data class Replace(val operation:Long):M4aAction
    data class Cancel(val operation:Long):M4aAction
}
internal class M4aExportController(private val host:HostContext,backend:M4aBackend) {
    private val exporter=M4aExporter(backend)
    private var serial=0L
    private var job:Job?=null
    private var song:SongItem?=null
    private var tag:Mp4Tag?=null
    private fun publish(view:M4aView){host.mutableState.value=host.snapshot.copy(m4aExport=view)}
    private fun post(action:()->Unit){host.scope.launch{host.enqueue(action)}}
    fun handle(action:M4aAction):Unit=with(host){
        val view=snapshot.m4aExport
        when(action){
            is M4aAction.Begin->{
                if(view.phase !in setOf(M4aPhase.Idle,M4aPhase.Result)){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="An M4A export is already open");return}
                val ticket=++serial;publish(M4aView(ticket,M4aPhase.Inspecting));song=null;tag=null
                job=scope.launch(Dispatchers.IO){
                    try{
                        val data=checkNotNull(library);val transfers=checkNotNull(downloads)
                        val actual=checkNotNull(data.store.get(Scopes.GUEST,action.song.id)).let(data::song)
                        require(!actual.isEpisode&&!actual.isLive)
                        val info=transfers.exportSource(action.song).use{exporter.inspect(it.file)}
                        val words=SyncedLyricsRepository(data.store).cached(actual)?.document?.takeUnless{it.instrumental}?.lines?.joinToString("\n"){it.text}.orEmpty()
                        val cover=m4aCover(actual.artworkKey?.let(data.artwork::metadata)?.path?.let(::File))
                        val metadata=Mp4Tag(actual.title.ifBlank{"Untitled"},actual.artist.ifBlank{"Unknown artist"},actual.album,words,cover,"Riff Desktop")
                        post{if(serial==ticket&&snapshot.running){song=actual;tag=metadata;publish(M4aView(ticket,M4aPhase.Asking,actual.title,info.mode,words.isNotBlank(),fileName=m4aFileName(actual.title,actual.artist)))}}
                    }catch(cancel:CancellationException){throw cancel}
                    catch(_:Exception){post{if(serial==ticket&&snapshot.running)publish(M4aView(ticket,M4aPhase.Result,message="Export unavailable. Check that the song is fully downloaded."))}}
                }
            }
            is M4aAction.Lyrics->if(action.operation==serial&&view.phase==M4aPhase.Asking&&view.hasLyrics)publish(view.copy(lyrics=!view.lyrics))
            is M4aAction.Choose->if(action.operation==serial&&view.phase==M4aPhase.Asking&&view.mode!=M4aMode.Unsupported)publish(view.copy(phase=M4aPhase.Choosing))
            is M4aAction.Destination->if(action.operation==serial&&view.phase==M4aPhase.Choosing){
                if(action.file==null){publish(M4aView());return}
                publish(view.copy(phase=M4aPhase.Inspecting,message="Checking destination…"))
                job=scope.launch(Dispatchers.IO){try{
                    val destination=M4aDestination.capture(action.file)
                    post{if(serial==action.operation&&snapshot.running){val next=view.copy(destination=destination)
                        if(destination.existingDigest!=null)publish(next.copy(phase=M4aPhase.Replace))else start(next)}}
                }catch(_:Exception){post{if(serial==action.operation&&snapshot.running)publish(view.copy(phase=M4aPhase.Result,message="Could not read the chosen destination."))}}}
            }
            is M4aAction.Replace->if(action.operation==serial&&view.phase==M4aPhase.Replace)start(view)
            is M4aAction.Cancel->if(action.operation==serial){
                if(view.phase==M4aPhase.Working){job?.cancel();publish(view.copy(message="Cancelling export…"))}
                else {serial++;job?.cancel();publish(M4aView());song=null;tag=null}
            }
        }
    }
    private fun start(view:M4aView)=with(host){
        val track=checkNotNull(song);val metadata=checkNotNull(tag).let{if(view.lyrics)it else it.copy(lyrics="")}
        val destination=checkNotNull(view.destination);val ticket=serial
        publish(view.copy(phase=M4aPhase.Working,progress=0f,message=null))
        job=scope.launch(Dispatchers.IO){
            var committed=false;var message="M4A export failed. The download and any existing destination are unchanged."
            try{checkNotNull(downloads).exportSource(track).use{lease->
                exporter.export(lease.file,destination,metadata,view.mode==M4aMode.ConvertAac,
                    {value->post{if(serial==ticket&&snapshot.running&&snapshot.m4aExport.phase==M4aPhase.Working)publish(snapshot.m4aExport.copy(progress=value))}}, {committed=true})
                message="Saved ${destination.file.name}"
            }}catch(_:CancellationException){message=if(committed)"Saved ${destination.file.name}"else"Export cancelled. No unfinished export was kept."}
            catch(_:Exception){if(committed)message="Saved ${destination.file.name}"}
            finally{post{if(serial==ticket&&snapshot.running)publish(view.copy(phase=M4aPhase.Result,progress=if(committed)1f else 0f,message=message))}}
        }
    }
    fun close(){
        serial++;val active=job?:return;active.cancel()
        val finished=java.util.concurrent.CompletableFuture<Unit>();active.invokeOnCompletion{finished.complete(Unit)}
        finished.get(10,java.util.concurrent.TimeUnit.SECONDS)
    }
}
