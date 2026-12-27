package com.musicglass.desktop

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Actor-owned panel/authority; all model/file/pipe work runs off that actor. */
internal class SingController(private val host:HostContext,modelFactory:((File)->SingInference)?,decoder:PcmDecoderFactory?,private val sourceOverride:((SongItem)->SingInput?)?,private val pollMs:Long,workPriority:Int=Thread.MIN_PRIORITY){
    private val root=File(host.directory,"sing")
    private val staging=File(root,"staging")
    private val stores=File(root,"instrumentals")
    internal var model=SingModelStore(File(root,"model"))
    private val ownModel=modelFactory!=null
    private val modelAvailable get()=ownModel||model.kept()!=null
    private var fetching:Job?=null
    private val work=DesktopSingWork({ref->singStoreFor(stores,ref)}, {modelFactory?.invoke(File(root,"model"))?:openKeptSingModel(model)},decoder?:PcmDecoderFactory{FfmpegPcmDecoder(it)},workPriority)
    private val transfers=ConcurrentHashMap<String,SingTransfer>()
    private var authority=host.accounts.token.value
    private var serial=0L
    private var poll:Job?=null
    private var ready:SingInput?=null
    private var readyKey:String?=null
    private var policyGeneration=0L
    private var policyEnabled:Boolean?=null
    private var expectedJob:Long?=null
    private var jobOwner:AccountToken?=null
    private val leaseGuard=Any()
    private val pendingLeases=linkedSetOf<SingInput>()
    private val workInputs=mutableMapOf<Long,SingInput>()
    @Volatile private var closed=false
    internal fun post(action:()->Unit){
        // The completion worker must never wait on an inline host executor while Quit owns its guard.
        if(!closed)host.scope.launch{host.enqueue{if(host.snapshot.running&&!closed)action()}}
    }
    fun syncPolicy(refresh:Boolean=false){
        val enabled=host.snapshot.singEnabled
        if(!refresh&&policyEnabled==enabled)return
        policyEnabled=enabled;host.audioBridge.setSingPolicy(enabled,++policyGeneration)
    }
    private fun allowed(song:SongItem,token:AccountToken)=song.scope in setOf("local","guest",token.scope)
    private fun reference()=host.snapshot.asPresented().let{if(allowed(it.currentTrack,host.accounts.token.value))singReference(it.currentTrack,it.sourceDescriptors)else null}
    private fun storeForScope(scope:String)=SingStore(File(stores,singIdentity(scope)))
    private fun accessibleStores(token:AccountToken)=listOf("local","guest",token.scope).distinct().map(::storeForScope)
    fun observe(){
        host.scope.launch{host.state.map{it.singEnabled}.distinctUntilChanged().collect{post{syncPolicy();host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(enabled=host.snapshot.singEnabled))}}}
        host.scope.launch{host.state.map{state->val shown=state.asPresented();Triple(shown.currentEntryId,shown.currentTrack.scope,singReference(shown.currentTrack,shown.sourceDescriptors))}.distinctUntilChanged().collect{post{if(host.snapshot.sing.open)reload()}}}
        host.scope.launch{work.state.collect{job->if(job==null)return@collect;val owner=jobOwner;post{
            if(job.generation!=expectedJob||owner==null||!host.accounts.isCurrent(owner))return@post
            host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(job=job))
            if(!job.running){workInputs.remove(job.generation)?.let{input->if(synchronized(leaseGuard){pendingLeases.remove(input)})input.close()}}
            if(!job.running&&job.failure==null){syncPolicy(true);if(host.snapshot.sing.open)reload()}
        }}}
    }
    fun open(){host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(open=true,enabled=host.snapshot.singEnabled,message=null));reload()}
    private fun releaseReady(){ready?.close();ready=null;readyKey=null}
    private fun releasePending(){val pending=synchronized(leaseGuard){pendingLeases.toList().also{pendingLeases.clear()}};workInputs.clear();pending.forEach{it.close()}}
    private fun current(generation:Long,token:AccountToken,key:String?)=!closed&&generation==serial&&host.accounts.isCurrent(token)&&reference()==key&&host.snapshot.sing.open
    private fun acquire(song:SongItem,entry:String?,key:String):SingInput?{
        sourceOverride?.let{return it(song)}
        com.musicglass.desktop.automix.djLocalFile(song)?.let{return SingInput(it)}
        if(song.scope in setOf("local","guest"))runCatching{host.downloads?.exportSource(song)}.getOrNull()?.let{lease->return SingInput(lease.file){lease.close()}}
        if(entry==null||!song.playbackSource.startsWith("youtube:")||!host.audioBridge.connected)return null
        val transfer=SingTransfer(staging,java.util.UUID.randomUUID().toString());transfers[transfer.token]=transfer
        var completed=false;var keep=false
        try{
            val result=host.audioBridge.sendCommand(AudioCommand.AcquireSingSource(host.audioBridge.nextId(),entry,transfer.token),30)
            completed=result.success||result.error?.contains("Audio worker unavailable")!=true
            if(!result.success||result.details!="ready")return null
            keep=true
            return SingInput(transfer.input().file){try{transfer.release()}finally{transfers.remove(transfer.token)}}
        }finally{if(!keep){transfer.release(completed);if(completed)transfers.remove(transfer.token)}}
    }
    private fun reload(){
        val generation=++serial;poll?.cancel();releaseReady()
        val shown=host.snapshot.asPresented();val song=shown.currentTrack;val entry=shown.currentEntryId;val token=host.accounts.token.value;val key=if(allowed(song,token))singReference(song,shown.sourceDescriptors)else null
        val state=if(!modelAvailable)SingSongStatus.NoModel else if(key==null)SingSongStatus.Unavailable else SingSongStatus.Loading
        host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(key=key.orEmpty(),title=song.title,enabled=host.snapshot.singEnabled,status=state,message=null,modelBytes=if(ownModel)0L else model.kept()?.length()?:0L))
        host.scope.launch(Dispatchers.IO){
            val bytes=accessibleStores(token).sumOf{it.size()}
            post{if(current(generation,token,key))host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(bytes=bytes))}
        }
        if(key==null&&modelAvailable&&allowed(song,token)&&song.available&&!song.isEpisode&&!song.isLive&&song.id.isNotBlank()&&!song.playbackSource.startsWith("youtube:")){
            // Hash before naming a local instrumental, even if the song has not been played yet.
            poll=host.scope.launch(Dispatchers.IO){
                val descriptor=runCatching{describeAudioSource(song.playbackSource)}.getOrNull()
                post{if(current(generation,token,null)){
                    if(descriptor is DurableAudioSource.Local){
                        val source=audioSourceKey(song);host.hashedSources+=source
                        host.mutableState.value=host.snapshot.copy(sourceDescriptors=host.snapshot.sourceDescriptors+(source to descriptor))
                    }else host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(status=SingSongStatus.Unavailable,message="The local song file is unavailable"))
                }}
            }
            return
        }
        if(key==null||!modelAvailable)return
        poll=host.scope.launch(Dispatchers.IO){
            while(isActive){
                var input:SingInput?=null;var transferred=false
                try{
                    val store=singStoreFor(stores,key);val bytes=accessibleStores(token).sumOf{it.size()};val exists=store.has(singStoreId(key))
                    if(!exists)input=acquire(song,entry,key)
                    ensureActive()
                    val available=input!=null
                    val isLocal=!song.playbackSource.startsWith("youtube:")
                    val delivered=input
                    if(delivered!=null){
                        val registered=synchronized(leaseGuard){if(closed)false else {pendingLeases+=delivered;true}}
                        if(!registered){delivered.close();input=null;return@launch}
                    }
                    post{
                        val owned=delivered==null||synchronized(leaseGuard){pendingLeases.remove(delivered)}
                        if(owned&&current(generation,token,key)){
                            if(delivered!=null){ready=delivered;readyKey=key}
                            host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(bytes=bytes,status=when{exists->SingSongStatus.Ready;available->SingSongStatus.CanPrepare;isLocal->SingSongStatus.Unavailable;else->SingSongStatus.Loading}))
                        }else if(owned)delivered?.close()
                    }
                    // Pending leases are also owned by close if the actor stops before delivery.
                    if(delivered!=null)transferred=true
                    if(exists||available||isLocal)return@launch
                }catch(cancel:CancellationException){throw cancel}catch(_:Exception){post{if(current(generation,token,key))host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(message="Complete song audio is not available yet"))}}
                finally{if(!transferred)input?.close()}
                delay(pollMs.coerceAtLeast(10))
            }
        }
    }
    fun handle(action:SingPanelAction){
        accountChanged()
        when(action){
            is SingPanelAction.Enabled->{host.mutableState.value=host.snapshot.copy(singEnabled=action.value,sing=host.snapshot.sing.copy(enabled=action.value));syncPolicy()}
            SingPanelAction.Close->{serial++;poll?.cancel();releaseReady();host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(open=false))}
            SingPanelAction.Prepare->{
                val key=reference()?:return
                if(readyKey!=key||ready==null){reload();return}
                val input=ready;ready=null;readyKey=null;jobOwner=host.accounts.token.value
                if(input!=null)synchronized(leaseGuard){pendingLeases+=input}
                if(work.start(key){synchronized(leaseGuard){if(input!=null&&pendingLeases.remove(input))input else null}}){expectedJob=work.state.value?.generation;expectedJob?.let{generation->if(input!=null)workInputs[generation]=input};host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(job=work.state.value,message=null))}
                else{if(input!=null&&synchronized(leaseGuard){pendingLeases.remove(input)})input.close();host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(message="Sing is busy; wait for the current operation"))}
            }
            SingPanelAction.Stop->{expectedJob=null;work.cancel();releasePending();host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(job=null));reload()}
            SingPanelAction.Fetch->if(fetching?.isActive!=true&&!modelAvailable){
                fun show(fetch:SingFetch?){host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(fetch=fetch))}
                show(SingFetch(0f))
                // It goes on when the panel closes; one whole percent at a time is enough to see it move.
                fetching=host.scope.launch{
                    var shown=0
                    val failure=try{model.fetch{part->val percent=(part*100).toInt();if(percent>shown){shown=percent;post{if(fetching?.isActive==true)show(SingFetch(part))}}}}
                        catch(cancel:CancellationException){throw cancel}catch(_:Exception){SING_UNREACHABLE}
                    host.enqueue{if(host.snapshot.running&&!closed){fetching=null;show(failure?.let{SingFetch(0f,it)});if(failure==null&&host.snapshot.sing.open)reload()}}
                }
            }
            SingPanelAction.StopFetch->{fetching?.cancel();fetching=null;host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(fetch=null))}
            SingPanelAction.DeleteModel->if(work.state.value?.running!=true){
                val gone=model.delete();reload()
                if(!gone)host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(message="Sing's file is in use. Try again in a moment."))
            }
            SingPanelAction.Clear->{
                serial++;poll?.cancel();releaseReady();releasePending();expectedJob=null
                val token=host.accounts.token.value
                host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(clearing=true,job=null))
                work.clear(accessibleStores(token)){post{if(host.accounts.isCurrent(token)){syncPolicy(true);host.mutableState.value=host.snapshot.copy(sing=host.snapshot.sing.copy(clearing=false,bytes=0));if(host.snapshot.sing.open)reload()}}}
            }
        }
    }
    fun accountChanged(){
        val next=host.accounts.token.value;if(next==authority)return
        val previous=authority;authority=next;serial++;poll?.cancel();releaseReady();expectedJob=null;jobOwner=null;work.cancel();releasePending()
        host.mutableState.value=host.snapshot.copy(sing=SingView(enabled=host.snapshot.singEnabled,fetch=host.snapshot.sing.fetch))
        if(previous.scope.startsWith("account_")&&previous.scope!=next.scope)work.clear(storeForScope(previous.scope)){post{syncPolicy(true)}}
        syncPolicy(true)
    }
    fun close(){
        val pending=synchronized(leaseGuard){closed=true;pendingLeases.toList().also{pendingLeases.clear()}}
        serial++;poll?.cancel();fetching?.cancel();releaseReady();workInputs.clear();pending.forEach{it.close()}
        for(transfer in transfers.values)runCatching{transfer.release(false)}
        work.close()
    }
    fun finishTransfers(){SingTransfer.cleanup(staging);transfers.clear()}
}
