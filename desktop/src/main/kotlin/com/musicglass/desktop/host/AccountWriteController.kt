package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

internal enum class AccountWritePhase { Idle,Playlists,Sources,ConfirmCopy,Working,Result }
internal data class AccountCopySource(val scope:String,val id:String,val title:String,val count:Long)
internal data class AccountCopyRequest(val scope:String,val id:String,val title:String,val count:Long,val remote:String?=null,val targetTitle:String?=null)
internal data class AccountWriteView(val phase:AccountWritePhase=AccountWritePhase.Idle,val token:AccountToken?=null,val playlists:List<ProviderHomeCard> = emptyList(),val sources:List<AccountCopySource> = emptyList(),val tracks:List<SongItem> = emptyList(),val copy:AccountCopyRequest?=null,val choosingExisting:Boolean=false,val message:String?=null,val accountName:String="")
internal sealed interface AccountWriteAction {
    data class Like(val track:SongItem,val liked:Boolean,val expected:AccountToken):AccountWriteAction
    data class Playlists(val tracks:List<SongItem>,val expected:AccountToken):AccountWriteAction
    data class Add(val id:String,val expected:AccountToken):AccountWriteAction
    data class Sources(val expected:AccountToken):AccountWriteAction
    data class Copy(val source:String,val id:String,val expected:AccountToken):AccountWriteAction
    data class ChooseExisting(val expected:AccountToken):AccountWriteAction
    data class UseExisting(val id:String,val expected:AccountToken):AccountWriteAction
    data class ConfirmCopy(val expected:AccountToken):AccountWriteAction
    data object Dismiss:AccountWriteAction
}
internal class AccountWriteProblem(message:String):IllegalArgumentException(message)

/** All IO is off the actor. Every publication and every network trigger uses the captured verified lease. */
internal class AccountWriteController(private val host:HostContext):AutoCloseable {
    private var generation=0L
    private var job:Job?=null
    private val likeJobs=ConcurrentHashMap.newKeySet<Job>()
    private val versions=ConcurrentHashMap<String,Long>()
    private val confirmed=ConcurrentHashMap<String,Boolean>()
    private val gates=ConcurrentHashMap<String,Mutex>()
    private val reading=mutableSetOf<String>()
    private var version=0L
    private var active:Pair<MusicSessionLease,ProviderLibrary>?=null
    @Synchronized fun accountChanged(){generation++;job?.cancel();likeJobs.forEach{it.cancel()};active=null;versions.clear();confirmed.clear();reading.clear();host.mutableState.value=host.snapshot.copy(accountLikes=emptyMap(),accountWrite=AccountWriteView());host.savedStateDirty=true}
    private fun lease(expected:AccountToken):MusicSessionLease {check(host.snapshot.accountToken==expected&&host.snapshot.accountState is AccountState.SignedIn){"The account changed. Review it before continuing."};return checkNotNull(host.musicSessions.lease(expected)){"Reconnect your Music account first"}}
    private fun current(captured:MusicSessionLease)=host.snapshot.running&&host.musicSessions.accepts(captured)
    @Synchronized private fun service(captured:MusicSessionLease):ProviderLibrary {
        if(!current(captured))throw CancellationException("Account changed")
        active?.takeIf{it.first.session===captured.session&&it.first.token==captured.token}?.let{return it.second}
        val client=host.accountMutationFactory?.invoke(captured)?:checkNotNull(host.musicCatalog.client(captured) as? AccountMutationClient){"Account writes unavailable"}
        return ProviderLibrary(captured.token,0,{command->host.catalogGateway?.invoke(command)?:host.musicCatalog.client(captured).readLibrary(command)},{current(captured)},client).also{if(!current(captured))throw CancellationException("Account changed");active=captured to it}
    }
    private fun publishLike(id:String,value:Boolean){
        val state=host.snapshot;val isCurrent=state.currentTrack.accountVideoId()==id&&canLikeOnAccount(state.currentTrack,state)
        host.mutableState.value=state.copy(accountLikes=state.accountLikes+(id to value),isCurrentTrackSaved=if(isCurrent)value else state.isCurrentTrackSaved)
    }
    fun readLike(track:SongItem){
        val id=track.accountVideoId()?:return;val captured=host.musicSessions.lease()?:return
        if(track.scope !in setOf(Scopes.LOCAL,Scopes.GUEST,captured.token.scope)||id in reading||id in host.snapshot.accountLikes)return
        reading+=id;val stamp=versions[id]
        val work=host.scope.launch(Dispatchers.IO){try{val value=service(captured).rating(id);host.enqueue{reading-=id;if(current(captured)&&versions[id]==stamp&&value!=null){confirmed[id]=value;publishLike(id,value)}}}
            catch(c:CancellationException){throw c}catch(e:Exception){if(e is MusicSessionRefused&&current(captured))host.accountRuntime.checkSession(captured.token, forced = true);host.enqueue{reading-=id}}}
        likeJobs+=work;work.invokeOnCompletion{likeJobs-=work}
    }
    private fun like(action:AccountWriteAction.Like){
        val captured=lease(action.expected);val track=action.track;val id=checkNotNull(track.accountVideoId());require(!track.isLive&&!track.isEpisode&&track.scope in setOf(Scopes.LOCAL,Scopes.GUEST,captured.token.scope)){"Choose a song from this account or this device"}
        val stamp=++version;versions[id]=stamp;confirmed.putIfAbsent(id,host.snapshot.accountLikes[id]?:false);publishLike(id,action.liked)
        val work=host.scope.launch(Dispatchers.IO){gates.getOrPut(id){Mutex()}.withLock{
            if(!current(captured))return@withLock
            try{val result=service(captured).setLiked(id,action.liked)
                if(result.success&&current(captured))confirmed[id]=action.liked
                host.enqueue{if(current(captured)&&versions[id]==stamp){
                    publishLike(id,if(result.success)action.liked else confirmed[id]?:false)
                    host.mutableState.value=host.snapshot.copy(notificationMessage=if(result.success)if(action.liked)"Liked on YouTube Music"else"Like removed on YouTube Music"else result.message)
                    if(result.success)host.providerLibrary.mutated()
                }}
            }catch(c:CancellationException){throw c}catch(e:Exception){if(e is MusicSessionRefused&&current(captured))host.accountRuntime.checkSession(captured.token, forced = true);host.enqueue{if(current(captured)&&versions[id]==stamp){publishLike(id,confirmed[id]?:false);host.mutableState.value=host.snapshot.copy(notificationMessage="YouTube Music could not save the like. The previous state was restored.")}}}
        }}
        likeJobs+=work;work.invokeOnCompletion{likeJobs-=work}
    }
    fun handle(action:AccountWriteAction){
        if(action is AccountWriteAction.Like){like(action);return}
        if(action==AccountWriteAction.Dismiss){generation++;job?.cancel();host.mutableState.value=host.snapshot.copy(accountWrite=AccountWriteView());return}
        val expected=when(action){is AccountWriteAction.Playlists->action.expected;is AccountWriteAction.Add->action.expected;is AccountWriteAction.Sources->action.expected;is AccountWriteAction.Copy->action.expected;is AccountWriteAction.ChooseExisting->action.expected;is AccountWriteAction.UseExisting->action.expected;is AccountWriteAction.ConfirmCopy->action.expected;else->return}
        val captured=lease(expected);val previous=host.snapshot.accountWrite
        if(action is AccountWriteAction.UseExisting){check(previous.token==expected&&previous.copy!=null&&previous.choosingExisting);val choice=checkNotNull(previous.playlists.firstOrNull{it.browseId==action.id});checkedRemotePlaylist(action.id);host.mutableState.value=host.snapshot.copy(accountWrite=previous.copy(phase=AccountWritePhase.ConfirmCopy,copy=previous.copy.copy(remote=action.id,targetTitle=choice.title),choosingExisting=false));return}
        val accountName=(host.accounts.state.value as? AccountState.SignedIn)?.profile?.name.orEmpty()
        val ticket=++generation;job?.cancel()
        fun still()=ticket==generation&&current(captured)
        fun show(view:AccountWriteView){host.enqueue{if(still())host.mutableState.value=host.snapshot.copy(accountWrite=view.copy(accountName=accountName))}}
        host.mutableState.value=host.snapshot.copy(accountWrite=AccountWriteView(AccountWritePhase.Working,expected,copy=previous.copy,message="Working…",accountName=accountName))
        job=host.scope.launch(Dispatchers.IO){
            try{val provider=service(captured)
                when(action){
                    is AccountWriteAction.Playlists->{require(action.tracks.size in 1..5000);val songs=action.tracks.filter{it.available&&!it.isLive&&!it.isEpisode&&it.accountVideoId()!=null&&it.scope in setOf(Scopes.LOCAL,Scopes.GUEST,expected.scope)}
                        if(songs.isEmpty())throw AccountWriteProblem("No selected song can be added to YouTube Music. Local files, live items and episodes are not supported here.")
                        show(AccountWriteView(AccountWritePhase.Playlists,expected,playlists=provider.editablePlaylists(),tracks=songs,message="Choose a YouTube Music playlist. ${action.tracks.size-songs.size} unsupported selections left out."))}
                    is AccountWriteAction.Add->{check(previous.token==expected&&previous.phase==AccountWritePhase.Playlists&&!previous.choosingExisting);val result=provider.addToPlaylist(action.id,previous.tracks.mapNotNull{it.accountVideoId()})
                        show(AccountWriteView(AccountWritePhase.Result,expected,message="${result.added} added; ${result.alreadyThere} already there or repeated."+(result.message?.let{" $it"}?:"")));host.enqueue{if(still()&&result.success)host.providerLibrary.mutated()}}
                    is AccountWriteAction.Sources->{val data=checkNotNull(host.library);val lists=listOf(Scopes.LOCAL,Scopes.GUEST,expected.scope).distinct().flatMap{source->data.playlists.list(source).filter{it.remoteId==null}.map{AccountCopySource(source,it.id,it.title,data.playlists.count(source,it.id))}}
                        show(AccountWriteView(AccountWritePhase.Sources,expected,sources=lists,message="Choose a playlist saved on this PC. A copy reaches the signed-in account only after confirmation."))}
                    is AccountWriteAction.Copy->{check(action.source in setOf(Scopes.LOCAL,Scopes.GUEST,expected.scope));val data=checkNotNull(host.library);val repo=PlaylistImportRepository(data.store);val source=checkNotNull(repo.playlist(action.source,action.id)){"Playlist unavailable"};val count=repo.entryCount(action.source,action.id)
                        if(count !in 1..5000)throw AccountWriteProblem("Choose a playlist with 1–5,000 songs")
                        if(repo.entries(action.source,action.id).any{it.track.sourceKind!="youtube"})throw AccountWriteProblem("Local audio files cannot be copied to YouTube Music. Choose a playlist containing online songs only.")
                        val bound=repo.copyState(expected.scope,action.id,action.source).remoteId?.takeIf{it!=COPY_CREATE_PENDING}
                        show(AccountWriteView(AccountWritePhase.ConfirmCopy,expected,copy=AccountCopyRequest(action.source,action.id,source.title,count,bound),message="Create one private playlist, or resume a saved account copy. Repeated songs keep their order. Your device playlist stays here."))}
                    is AccountWriteAction.ChooseExisting->{check(previous.token==expected&&previous.copy!=null);show(previous.copy(phase=AccountWritePhase.Playlists,playlists=provider.editablePlaylists(),choosingExisting=true,message="Choose the playlist already created on YouTube Music. Review the confirmation before resuming."))}
                    is AccountWriteAction.ConfirmCopy->{check(previous.phase==AccountWritePhase.ConfirmCopy&&previous.token==expected);val request=checkNotNull(previous.copy);val data=checkNotNull(host.library)
                        val target=PlaylistCopyTarget({provider.createPlaylist(it)},{id->runCatching{provider.completePlaylist(id).also{check(it.editable){"Playlist is read-only"}}.ids}},{id,video->provider.appendOccurrence(id,video)})
                        val result=PlaylistCopyService(PlaylistImportRepository(data.store)).copy(expected.scope,request.id,true,target,::still,progress={done->show(AccountWriteView(AccountWritePhase.Working,expected,copy=request,message="$done of ${counted(request.count, "song")} confirmed in the account copy"))},sourceScope=request.scope,existingRemote=request.remote)
                        val bound=PlaylistImportRepository(data.store).copyState(expected.scope,request.id,request.scope).remoteId?.takeIf{it!=COPY_CREATE_PENDING}
                        show(AccountWriteView(AccountWritePhase.Result,expected,copy=request.copy(remote=bound?:request.remote),message="${result.added} copied; ${result.alreadyThere} already copied."+(result.error?.let{" $it"}?:"")))
                        host.enqueue{if(still()&&result.error==null)host.providerLibrary.mutated()}}
                    else->Unit
                }
            }catch(c:CancellationException){throw c}catch(e:Exception){if(e is MusicSessionRefused&&still())host.accountRuntime.checkSession(expected, forced = true);show(AccountWriteView(AccountWritePhase.Result,expected,copy=previous.copy,message=if(e is AccountWriteProblem)e.message else "The account operation could not finish. Review the account and try again."))}
        }
    }
    @Synchronized override fun close(){generation++;job?.cancel();likeJobs.forEach{it.cancel()};active=null}
}
