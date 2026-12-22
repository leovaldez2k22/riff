package com.musicglass.desktop

import com.musicglass.data.*
import com.musicglass.data.encore.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

internal enum class BlendPhase { Idle, Loading, Preview, Code, Reading, Looking, Saved, Problem }
internal data class BlendView(val operation:Long=0,val owner:String="guest",val phase:BlendPhase=BlendPhase.Idle,val mine:List<BlendEntry> = emptyList(),
    val done:Int=0,val total:Int=0,val playlist:String?=null,val name:String="",val count:Int=0,val shared:Int=0,val message:String?=null)
internal sealed interface BlendAction {
    data object Open:BlendAction
    data object ShowCode:BlendAction
    data object Close:BlendAction
    data object Play:BlendAction
    data object ImageProblem:BlendAction
    data class Read(val image:BlendImage):BlendAction
}
/** The exchange is local. Only later labels use the existing anonymous YouTube Music reader. */
internal class BlendController(private val host:HostContext,private val lookup:suspend(String)->ProviderHomeCard?,private val waitMs:Long=30000) {
    private val jobs=ConcurrentHashMap.newKeySet<Job>()
    private val gate=Semaphore(6)
    private var serial=0L;private var ownerEpoch=0L;private var authority:AccountToken?=null
    private var fetch:Job?=null;private var reading:Job?=null;private var saving=false
    private fun background(block:suspend CoroutineScope.()->Unit):Job=host.scope.launch(Dispatchers.IO,block=block).also{j->jobs.add(j);j.invokeOnCompletion{jobs.remove(j)}}
    private fun post(action:()->Unit){host.scope.launch{host.enqueue(action)}}
    private fun show(view:BlendView){host.mutableState.value=host.snapshot.copy(blend=view)}
    private fun current(token:AccountToken,epoch:Long)=host.snapshot.running&&host.accounts.isCurrent(token)&&epoch==ownerEpoch
    fun accountChanged(force:Boolean=false){val next=host.accounts.token.value;if(!force&&authority==next)return;authority=next;ownerEpoch++;serial++;saving=false;jobs.toList().forEach{it.cancel()};show(BlendView())}
    fun close(){accountChanged(true)}
    private fun open(image:BlendImage?=null,problem:String?=null){
        if(saving){host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="The current Blend is still being saved");return}
        val token=host.accounts.token.value;if(authority!=token)accountChanged()
        fetch?.cancel();reading?.cancel();val op=++serial;val epoch=ownerEpoch
        show(BlendView(op,token.scope,BlendPhase.Loading))
        fetch=background{
            try{val data=checkNotNull(host.library);val scopes=listOf(token.scope,Scopes.LOCAL).distinct()
                val never=NeverPlaySet(NeverPlayRepository(data.store).entries(token.scope))
                val mine=EncoreRepository(EncoreReadDatabase(data.store)).use{repo->repo.database().snapshot{
                    blendSnapshot(repo.database(),scopes,LocalDate.now()){id->
                        val row=scopes.firstNotNullOfOrNull{data.store.get(it,"youtube:$id")}
                        row==null||row.sourceKind!="youtube"||row.isEpisode||never.blocks(id,row.artistId)
                    }
                }}
                post{if(current(token,epoch)&&serial==op){show(BlendView(op,token.scope,if(problem==null)BlendPhase.Preview else BlendPhase.Problem,mine,message=problem));if(image!=null)handle(BlendAction.Read(image))}}
            }catch(cancel:CancellationException){throw cancel}catch(_:Exception){post{if(current(token,epoch)&&serial==op)show(BlendView(op,token.scope,BlendPhase.Problem,message="Could not read local listening history."))}}
        }
    }
    fun handle(action:BlendAction):Unit=with(host){
        val view=snapshot.blend
        if(action!=BlendAction.Open&&action!=BlendAction.Close&&view.phase!=BlendPhase.Idle&&view.owner!=accounts.token.value.scope){accountChanged();return}
        when(action){
            BlendAction.Open->open()
            BlendAction.ShowCode->if(view.mine.size>=BLEND_MIN_SONGS&&view.phase in setOf(BlendPhase.Preview,BlendPhase.Problem))show(view.copy(phase=BlendPhase.Code,message=null))
            BlendAction.Close->{if(view.phase !in setOf(BlendPhase.Looking,BlendPhase.Saved)){serial++;fetch?.cancel();reading?.cancel()};show(view.copy(phase=BlendPhase.Idle))}
            BlendAction.ImageProblem->{if(view.phase in setOf(BlendPhase.Loading,BlendPhase.Reading,BlendPhase.Looking,BlendPhase.Saved))return
                if(view.phase==BlendPhase.Idle)open(problem="Paste a copied bitmap or drop one code image. Text and links are not read.");else show(view.copy(phase=BlendPhase.Problem,message="Paste a copied bitmap or drop one PNG, JPEG, BMP or GIF image. Text and links are not read."))}
            is BlendAction.Read->{
                if(view.phase==BlendPhase.Idle){open(action.image);return}
                if(view.phase in setOf(BlendPhase.Loading,BlendPhase.Reading,BlendPhase.Looking,BlendPhase.Saved))return
                if(view.mine.size<BLEND_MIN_SONGS){show(view.copy(message="Play at least five eligible songs before making a Blend."));return}
                val token=accounts.token.value;val epoch=ownerEpoch;val op=serial
                show(view.copy(phase=BlendPhase.Reading,message=null))
                reading=background{
                    val result=try{readBlendImage(action.image)}catch(_:Exception){BlendRead.Refused(BlendCodeProblem.Damaged)}
                    post{if(current(token,epoch)&&serial==op){when(result){
                        is BlendRead.Refused->show(view.copy(phase=BlendPhase.Problem,message=when(result.problem){BlendCodeProblem.NotABlend->"This image does not contain a Riff Blend code.";BlendCodeProblem.NewerVersion->"This Blend uses a newer version. Update Riff to read it.";BlendCodeProblem.Damaged->"The Blend code or image is damaged or too large."}))
                        is BlendRead.Songs->if(result.ids==view.mine.map{it.id})show(view.copy(phase=BlendPhase.Problem,message="That is your own Blend code. Read your friend’s code."))else merge(view,result.ids,token,epoch)
                    }}}
                }
            }
            BlendAction.Play->{
                val id=view.playlist?:return
                if(view.owner!=accounts.token.value.scope)return
                val data=library?:return
                val tracks=PlaylistRepository(data.store).entries(view.owner,id,5000).map{data.song(it.track)}.filterNot{neverPlayBlocks(it,snapshot.neverPlayEntries)}.map{if(it.title.isBlank())it.copy(title=neverPlayVideoId(it).orEmpty())else it}
                if(tracks.isNotEmpty())host.handle(DesktopCommand.PlayCollection(tracks))else mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="The saved Blend is empty or no longer available.")
            }
        }
    }
    private fun merge(view:BlendView,theirs:List<String>,token:AccountToken,epoch:Long)=with(host){
        val data=checkNotNull(library);val op=view.operation;val scope=token.scope
        val blend=blendLists(view.mine.map{it.id},theirs)
        val known=view.mine.associateBy{it.id};val unknown=blend.map{it.id}.filter{it !in known};val found=ConcurrentHashMap<String,ProviderHomeCard>();val done=AtomicInteger()
        saving=true;show(view.copy(phase=BlendPhase.Looking,done=0,total=unknown.size,message=null))
        val labels=background{
            supervisorScope{unknown.map{id->this.launch{gate.withPermit{
                try{lookup(id)?.takeIf{it.videoId==id&&it.title.isNotBlank()&&it.kind==CatalogKind.Song}?.let{found[id]=it}}
                catch(cancel:CancellationException){throw cancel}catch(_:Exception){}
                finally{val n=done.incrementAndGet();post{if(current(token,epoch)&&snapshot.blend.operation==op&&snapshot.blend.phase==BlendPhase.Looking)show(snapshot.blend.copy(done=n))}}
            }}}.joinAll()}
        }
        background{
            withTimeoutOrNull(waitMs){labels.join()}
            post{if(current(token,epoch)){
                try{
                    val kept=blend
                    require(kept.size>=BLEND_MIN_SONGS)
                    val records=kept.map{item->val k=known[item.id];val f=found[item.id]
                        TrackRecord(scope,"youtube:${item.id}",k?.title?:f?.title.orEmpty(),k?.artist?:f?.subtitle.orEmpty(),f?.album.orEmpty(),sourceKind="youtube",artistId=f?.artistId?:(data.store.get(scope,"youtube:${item.id}")?:data.store.get(Scopes.LOCAL,"youtube:${item.id}"))?.artistId,artworkUrl=f?.artworkUrl)
                    }
                    val id=UUID.randomUUID().toString();val name="Blend · "+LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM"))
                    PlaylistImportRepository(data.store).save(scope,id,name,records);data.refresh();saving=false
                    if(snapshot.blend.operation==op&&snapshot.blend.phase!=BlendPhase.Idle)show(view.copy(phase=BlendPhase.Saved,playlist=id,name=name,count=records.size,shared=kept.count{it.shared}))
                    else mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Saved $name on this device")
                    background{labels.join();post{if(current(token,epoch)){
                        val entries=PlaylistRepository(data.store).entries(scope,id,5000)
                        data.store.transaction{entries.forEach{entry->val row=get(scope,entry.track.id)?:return@forEach
                            if(row.title.isBlank())found[row.id.removePrefix("youtube:")]?.let{f->upsert(row.copy(title=f.title,artist=f.subtitle,album=f.album,artistId=f.artistId,artworkUrl=f.artworkUrl))}
                        }};data.refresh()
                    }}}
                }catch(_:Exception){saving=false;labels.cancel();if(snapshot.blend.operation==op&&snapshot.blend.phase!=BlendPhase.Idle)show(view.copy(phase=BlendPhase.Problem,message="The Blend could not be saved on this device."))}
            }}
        }
    }
}
