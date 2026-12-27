package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

internal enum class AccountWritePhase { Idle,Playlists,Sources,ConfirmCopy,Working,Result }
internal data class AccountCopySource(val scope:String,val id:String,val title:String,val count:Long)
internal data class AccountCopyRequest(val scope:String,val id:String,val title:String,val count:Long,val remote:String?=null,val targetTitle:String?=null)
internal data class AccountWriteView(
    val phase:AccountWritePhase=AccountWritePhase.Idle,
    val token:AccountToken?=null,
    val playlists:List<ProviderHomeCard> = emptyList(),
    val sources:List<AccountCopySource> = emptyList(),
    val tracks:List<SongItem> = emptyList(),
    val copy:AccountCopyRequest?=null,
    val choosingExisting:Boolean=false,
    val message:String?=null,
    val accountName:String="",
    val playlistMatches:Map<String,Int> = emptyMap(),
    val scanningPlaylists:Boolean=false,
)
internal sealed interface AccountWriteAction {
    data class Like(val track:SongItem,val liked:Boolean,val expected:AccountToken):AccountWriteAction
    data class Playlists(val tracks:List<SongItem>,val expected:AccountToken):AccountWriteAction
    data class Add(val id:String,val expected:AccountToken):AccountWriteAction
    data class Sources(val expected:AccountToken):AccountWriteAction
    data class Copy(val source:String,val id:String,val expected:AccountToken):AccountWriteAction
    data class ChooseExisting(val expected:AccountToken):AccountWriteAction
    data class UseExisting(val id:String,val expected:AccountToken):AccountWriteAction
    data class ConfirmCopy(val expected:AccountToken):AccountWriteAction
    data class NotInterested(val entry:NotInterestedEntry,val feedbackToken:String?=null,val expected:AccountToken?=null):AccountWriteAction
    data class UndoNotInterested(val key:String,val expected:AccountToken?=null):AccountWriteAction
    /** 24 December 2026 (problem 37): with an account, a new playlist is made on YouTube Music. */
    data class CreateRemotePlaylist(val title:String,val expected:AccountToken):AccountWriteAction
    data class RenameRemotePlaylist(val playlistId:String,val title:String,val expected:AccountToken):AccountWriteAction
    data class DeleteRemotePlaylist(val playlistId:String,val expected:AccountToken):AccountWriteAction
    data class ReorderRemotePlaylist(val playlistId:String,val setVideoId:String,val successorSetVideoId:String?,val expected:AccountToken):AccountWriteAction
    data class AddBackToRemotePlaylist(val playlistId:String,val videoId:String,val expected:AccountToken):AccountWriteAction
    data class RemoveFromRemotePlaylist(val playlistId:String,val setVideoId:String,val videoId:String,val expected:AccountToken):AccountWriteAction
    /** Feature 48: the ticked rows of the check-up, one after the other; [entries] are (row, song) ids. */
    data class RemoveManyFromRemotePlaylist(val playlistId:String,val entries:List<Pair<String,String>>,val expected:AccountToken):AccountWriteAction
    data class SetAlbumSaved(val browseId:String,val saved:Boolean,val expected:AccountToken,val playlistId:String?=null):AccountWriteAction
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
    /** [line] is the playlist's own line in the list (its song count): while that stays the same, so do the songs, up to a day. */
    private data class CachedPlaylistMembers(val videoIds:Set<String>,val cachedAtMs:Long,val line:String="") {
        fun current(now:Long,shown:String)=now-cachedAtMs<if(line==shown&&line.any(Char::isDigit))PLAYLIST_MEMBER_CACHE_COUNTED_MS else PLAYLIST_MEMBER_CACHE_TTL_MS
    }
    private val playlistMembersCache=ConcurrentHashMap<String,CachedPlaylistMembers>()
    private var version=0L
    private var active:Pair<MusicSessionLease,ProviderLibrary>?=null
    @Synchronized fun accountChanged(){generation++;job?.cancel();likeJobs.forEach{it.cancel()};active=null;versions.clear();confirmed.clear();reading.clear();playlistMembersCache.clear();host.mutableState.value=host.snapshot.copy(accountLikes=emptyMap(),accountWrite=AccountWriteView());host.savedStateDirty=true}
    private fun lease(expected:AccountToken):MusicSessionLease {check(host.snapshot.accountToken==expected&&host.snapshot.accountState is AccountState.SignedIn){"The account changed. Review it before continuing."};return checkNotNull(host.musicSessions.lease(expected)){"Reconnect your Music account first"}}
    /** The account [expected] and its writer, for a change that keeps its own state on another page. */
    fun writerFor(expected:AccountToken):Pair<MusicSessionLease,ProviderLibrary> = lease(expected).let{it to service(it)}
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
                    host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=if(result.success)if(action.liked)"Liked on YouTube Music"else"Like removed on YouTube Music"else result.message)
                    if(result.success)host.providerLibrary.mutated()
                }}
            }catch(c:CancellationException){throw c}catch(e:Exception){if(e is MusicSessionRefused&&current(captured))host.accountRuntime.checkSession(captured.token, forced = true);host.enqueue{if(current(captured)&&versions[id]==stamp){publishLike(id,confirmed[id]?:false);host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="YouTube Music could not save the like. The previous state was restored.")}}}
        }}
        likeJobs+=work;work.invokeOnCompletion{likeJobs-=work}
    }
    fun handle(action:AccountWriteAction){
        if(action is AccountWriteAction.Like){like(action);return}
        if(action is AccountWriteAction.NotInterested){markNotInterested(action);return}
        if(action is AccountWriteAction.UndoNotInterested){undoNotInterested(action);return}
        if(action is AccountWriteAction.CreateRemotePlaylist){createRemotePlaylist(action);return}
        if(action is AccountWriteAction.RenameRemotePlaylist){renameRemotePlaylist(action);return}
        if(action is AccountWriteAction.DeleteRemotePlaylist){deleteRemotePlaylist(action);return}
        if(action is AccountWriteAction.ReorderRemotePlaylist){reorderRemotePlaylist(action);return}
        if(action is AccountWriteAction.RemoveFromRemotePlaylist){removeFromRemotePlaylist(action);return}
        if(action is AccountWriteAction.RemoveManyFromRemotePlaylist){removeManyFromRemotePlaylist(action);return}
        if(action is AccountWriteAction.AddBackToRemotePlaylist){addBackToRemotePlaylist(action);return}
        if(action is AccountWriteAction.SetAlbumSaved){setAlbumSaved(action);return}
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
                        val playlists=provider.editablePlaylists()
                        val targetVideoIds=songs.mapNotNull{it.accountVideoId()}.toSet()
                        val now=System.currentTimeMillis()
                        val matches=ConcurrentHashMap<String,Int>()
                        val uncached=mutableListOf<String>()
                        val lines=playlists.associate{it.browseId.orEmpty() to it.subtitle}
                        playlists.mapNotNull{it.browseId}.forEach { id ->
                            val cached=playlistMembersCache[id]?.takeIf{it.current(now,lines[id].orEmpty())}
                            if(cached!=null) matches[id]=targetVideoIds.count{it in cached.videoIds}
                            else uncached+=id
                        }
                        val omitted = action.tracks.size - songs.size
                        val baseMessage = if (omitted > 0) "${counted(omitted, "unsupported selection")} left out." else null
                        fun publish(scanning:Boolean){
                            show(AccountWriteView(AccountWritePhase.Playlists,expected,playlists=playlists,tracks=songs,
                                message=baseMessage,playlistMatches=matches.toMap(),scanningPlaylists=scanning))
                        }
                        publish(scanning=uncached.isNotEmpty())
                        if(uncached.isNotEmpty()&&still()){
                            val gate=Semaphore(PLAYLIST_SCAN_CONCURRENCY)
                            coroutineScope {
                                uncached.map { id ->
                                    async {
                                        gate.withPermit {
                                            if(!still())return@withPermit
                                            runCatching { provider.completePlaylist(id) }.onSuccess { loaded ->
                                                val ids=loaded.ids.toHashSet()
                                                playlistMembersCache[id]=CachedPlaylistMembers(ids,System.currentTimeMillis(),lines[id].orEmpty())
                                                matches[id]=targetVideoIds.count{it in ids}
                                                publish(scanning=true)
                                            }
                                        }
                                    }
                                }.awaitAll()
                            }
                            publish(scanning=false)
                        }
                    }
                    is AccountWriteAction.Add->{check(previous.token==expected&&previous.phase==AccountWritePhase.Playlists&&!previous.choosingExisting);val videoIds=previous.tracks.mapNotNull{it.accountVideoId()};val result=provider.addToPlaylist(action.id,videoIds)
                        if(result.success) playlistMembersCache.computeIfPresent(action.id){_,existing->existing.copy(videoIds=existing.videoIds+videoIds,cachedAtMs=System.currentTimeMillis())}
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
    private fun markNotInterested(action:AccountWriteAction.NotInterested){
        val entry=action.entry.copy(at=System.currentTimeMillis(),dislikedFor=null)
        fun say(words:String){host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=words,notInterestedEntries=host.notInterested.entries(),
            undoMessage=words,undoCommand=words to DesktopCommand.AccountWrite(AccountWriteAction.UndoNotInterested(entry.key,action.expected)))}
        host.notInterested.add(entry)
        host.mutableState.value=host.snapshot.copy(notInterestedEntries=host.notInterested.entries())
        // Android markNotInterested: a song is also skipped and taken out of the queue.
        if(entry.song) host.dropTrack(entry.key)
        val expected=action.expected
        if(expected==null || host.snapshot.accountState !is AccountState.SignedIn) {
            say(notInterestedNotice(Result.success(NotInterestedSent.None),entry.song))
            return
        }
        val captured=runCatching{lease(expected)}.getOrNull() ?: run {
            say(notInterestedNotice(Result.success(NotInterestedSent.None),entry.song))
            return
        }
        val work=host.scope.launch(Dispatchers.IO){
            try {
                val sent=service(captured).sendNotInterested(entry.key.takeIf{entry.song},action.feedbackToken)
                if(sent.getOrNull()==NotInterestedSent.Disliked && current(captured)) {
                    host.notInterested.markDisliked(entry.key,captured.token.scope)
                }
                host.enqueue{ if(host.snapshot.running) say(notInterestedNotice(sent,entry.song)) }
            } catch(c:CancellationException){throw c}
            catch(e:Exception){
                if(e is MusicSessionRefused && current(captured)) host.accountRuntime.checkSession(captured.token,forced=true)
                host.enqueue{ if(host.snapshot.running) say(notInterestedNotice(Result.failure(e),entry.song)) }
            }
        }
        likeJobs+=work; work.invokeOnCompletion{likeJobs-=work}
    }

    private fun undoNotInterested(action:AccountWriteAction.UndoNotInterested){
        val existing=host.notInterested.entries().firstOrNull{it.key==action.key}
        host.notInterested.remove(action.key)
        host.mutableState.value=host.snapshot.copy(notInterestedEntries=host.notInterested.entries())
        val scope=existing?.dislikedFor ?: run {
            host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="Riff can suggest this again.")
            return
        }
        val expected=action.expected
        val captured=if(expected!=null && expected.scope==scope) runCatching{lease(expected)}.getOrNull() else null
        if(captured==null) {
            host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="Riff can suggest this again. The dislike stays on that YouTube Music account.")
            return
        }
        val work=host.scope.launch(Dispatchers.IO){
            val ok=runCatching{service(captured).setLiked(action.key,false).success}.getOrDefault(false)
            host.enqueue{
                if(host.snapshot.running) host.mutableState.value=host.snapshot.copy(
                    notificationMessage=if(ok)"Riff and YouTube Music can suggest this again." else "Riff can suggest this again. YouTube Music kept the dislike.",
                )
            }
        }
        likeJobs+=work; work.invokeOnCompletion{likeJobs-=work}
    }

    private fun createRemotePlaylist(action:AccountWriteAction.CreateRemotePlaylist){
        val captured=lease(action.expected);val title=action.title.trim()
        require(title.isNotEmpty()&&title.length<=150){"Use a playlist name up to 150 characters"}
        fun say(words:String)=host.enqueue{if(current(captured))host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=words)}
        host.scope.launch(Dispatchers.IO){
            try{
                val made=service(captured).createPlaylist(title)
                if(made.isSuccess){host.enqueue{if(current(captured))host.providerLibrary.mutated()};say("Created $title on YouTube Music")}
                else say("YouTube Music did not create $title")
            }catch(c:CancellationException){throw c}
            catch(e:Exception){if(e is MusicSessionRefused&&current(captured))host.accountRuntime.checkSession(captured.token,forced=true);say("YouTube Music could not create the playlist. Try again")}
        }
    }
    private fun renameRemotePlaylist(action:AccountWriteAction.RenameRemotePlaylist){
        val captured=lease(action.expected)
        val newTitle=action.title.trim()
        require(newTitle.isNotEmpty()&&newTitle.length<=150){"Use a playlist name up to 150 characters"}
        val priorTitle=host.snapshot.catalogTitle
        val onPage=host.snapshot.catalogRequest.id==action.playlistId
        if(onPage) host.mutableState.value=host.snapshot.copy(catalogTitle=newTitle)
        val work=host.scope.launch(Dispatchers.IO){
            try {
                val result=service(captured).renamePlaylist(action.playlistId,newTitle)
                host.enqueue{
                    if(!current(captured)) return@enqueue
                    if(result.success) {
                        host.providerLibrary.mutated()
                        host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="Renamed playlist to $newTitle")
                    } else {
                        if(onPage && host.snapshot.catalogRequest.id==action.playlistId) host.mutableState.value=host.snapshot.copy(catalogTitle=priorTitle,notificationMessage=result.message?:"YouTube Music refused the rename.")
                        else host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=result.message?:"YouTube Music refused the rename.")
                    }
                }
            } catch(c:CancellationException){throw c}
            catch(e:Exception){
                if(e is MusicSessionRefused && current(captured)) host.accountRuntime.checkSession(captured.token,forced=true)
                host.enqueue{
                    if(onPage && host.snapshot.catalogRequest.id==action.playlistId) host.mutableState.value=host.snapshot.copy(catalogTitle=priorTitle,notificationMessage="YouTube Music could not rename the playlist.")
                    else host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="YouTube Music could not rename the playlist.")
                }
            }
        }
        likeJobs+=work; work.invokeOnCompletion{likeJobs-=work}
    }

    private fun deleteRemotePlaylist(action:AccountWriteAction.DeleteRemotePlaylist){
        val captured=lease(action.expected)
        val work=host.scope.launch(Dispatchers.IO){
            try {
                val result=service(captured).deletePlaylist(action.playlistId)
                host.enqueue{
                    if(!current(captured)) return@enqueue
                    if(result.success) {
                        host.providerLibrary.mutated()
                        host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="Deleted playlist from YouTube Music")
                    } else {
                        host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=result.message?:"YouTube Music could not delete the playlist.")
                    }
                }
            } catch(c:CancellationException){throw c}
            catch(e:Exception){
                if(e is MusicSessionRefused && current(captured)) host.accountRuntime.checkSession(captured.token,forced=true)
                host.enqueue{ host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="YouTube Music could not delete the playlist.") }
            }
        }
        likeJobs+=work; work.invokeOnCompletion{likeJobs-=work}
    }

    /** Android removePlaylistSong: the row goes at once and comes back, with the reason, if YouTube Music does not take it. */
    private fun removeFromRemotePlaylist(action:AccountWriteAction.RemoveFromRemotePlaylist){
        val captured=runCatching{lease(action.expected)}.getOrNull() ?: run {
            host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="Reconnect the account to edit this playlist.")
            return
        }
        val priorPage=host.snapshot.catalogPage
        val onPage=host.snapshot.catalogRequest.id==action.playlistId && priorPage is PageState.Ready
        if(onPage) host.mutableState.value=host.snapshot.copy(catalogPage=(priorPage as PageState.Ready).copy(items=priorPage.items.filterNot{it.setVideoId==action.setVideoId}))
        fun undo(message:String){
            if(onPage && host.snapshot.catalogRequest.id==action.playlistId) host.mutableState.value=host.snapshot.copy(catalogPage=priorPage,notificationMessage=message)
            else host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=message)
        }
        val work=host.scope.launch(Dispatchers.IO){
            try {
                val result=service(captured).removePlaylistSong(action.playlistId,action.setVideoId,action.videoId)
                if(result.success) playlistMembersCache.computeIfPresent(action.playlistId){_,existing->existing.copy(videoIds=existing.videoIds-action.videoId,cachedAtMs=System.currentTimeMillis())}
                host.enqueue{
                    if(!current(captured)) return@enqueue
                    if(result.success) { host.providerLibrary.mutated(); host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=REMOVED_FROM_PLAYLIST,
                        undoMessage=REMOVED_FROM_PLAYLIST,removedRemoteEntry=RemovedRemoteEntry(action.playlistId,action.videoId,action.expected)) }
                    else undo(result.message?:"YouTube Music could not update this playlist. It may be read-only.")
                }
            } catch(c:CancellationException){throw c}
            catch(e:Exception){
                if(e is MusicSessionRefused && current(captured)) host.accountRuntime.checkSession(captured.token,forced=true)
                host.enqueue{ if(current(captured)) undo("YouTube Music could not update this playlist.") }
            }
        }
        likeJobs+=work; work.invokeOnCompletion{likeJobs-=work}
    }

    private fun removeManyFromRemotePlaylist(action:AccountWriteAction.RemoveManyFromRemotePlaylist){
        fun say(message:String){host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=message)}
        val captured=runCatching{lease(action.expected)}.getOrNull()?:run{say("Reconnect the account to edit this playlist.");return}
        require(action.entries.size in 1..5000)
        say("Removing ${counted(action.entries.size,"song")}\u2026")
        val work=host.scope.launch(Dispatchers.IO){
            val gone=ArrayList<Pair<String,String>>()
            // The first refusal ends it: what could not be removed stays on the page.
            try{for(entry in action.entries){if(!service(captured).removePlaylistSong(action.playlistId,entry.first,entry.second).success)break;gone+=entry}}
            catch(c:CancellationException){throw c}
            catch(e:Exception){if(e is MusicSessionRefused&&current(captured))host.accountRuntime.checkSession(captured.token,forced=true)}
            if(gone.isNotEmpty())playlistMembersCache.remove(action.playlistId)
            host.enqueue{
                if(!current(captured))return@enqueue
                val rows=gone.mapTo(HashSet()){it.first};val page=host.snapshot.catalogPage
                if(rows.isNotEmpty()){
                    if(host.snapshot.catalogRequest.id==action.playlistId&&page is PageState.Ready)host.mutableState.value=host.snapshot.copy(catalogPage=page.copy(items=page.items.filterNot{it.setVideoId in rows}))
                    host.providerLibrary.mutated()
                }
                say(if(gone.size==action.entries.size)"${counted(gone.size,"song")} removed from the playlist" else "${gone.size} of ${counted(action.entries.size,"song")} removed. YouTube Music did not take the rest.")
            }
        }
        likeJobs+=work;work.invokeOnCompletion{likeJobs-=work}
    }

    /** Android's Undo for a removal: the song goes back, at the end of the playlist (one occurrence, read back if unknown). */
    private fun addBackToRemotePlaylist(action:AccountWriteAction.AddBackToRemotePlaylist){
        host.mutableState.value=host.snapshot.copy(removedRemoteEntry=null,undoMessage=null)
        val captured=runCatching{lease(action.expected)}.getOrNull() ?: run {
            host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="Reconnect the account to edit this playlist.")
            return
        }
        val work=host.scope.launch(Dispatchers.IO){
            val result=try{service(captured).appendOccurrence(action.playlistId,action.videoId)}catch(c:CancellationException){throw c}catch(e:Exception){
                if(e is MusicSessionRefused && current(captured)) host.accountRuntime.checkSession(captured.token,forced=true)
                Result.failure(e)
            }
            if(result.isSuccess) playlistMembersCache.computeIfPresent(action.playlistId){_,existing->existing.copy(videoIds=existing.videoIds+action.videoId,cachedAtMs=System.currentTimeMillis())}
            host.enqueue{
                if(!current(captured)) return@enqueue
                if(result.isSuccess) host.providerLibrary.mutated()
                host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=if(result.isSuccess)ADDED_BACK_AT_THE_END
                    else result.exceptionOrNull()?.message?:"Collection is unavailable")
            }
        }
        likeJobs+=work; work.invokeOnCompletion{likeJobs-=work}
    }

    private fun reorderRemotePlaylist(action:AccountWriteAction.ReorderRemotePlaylist){
        val captured=lease(action.expected)
        val priorPage=host.snapshot.catalogPage
        val onPage=host.snapshot.catalogRequest.id==action.playlistId && priorPage is PageState.Ready
        if(onPage) {
            val items=(priorPage as PageState.Ready).items.toMutableList()
            val from=items.indexOfFirst{it.setVideoId==action.setVideoId}
            if(from>=0) {
                val moved=items.removeAt(from)
                val target=action.successorSetVideoId?.let{succ->items.indexOfFirst{it.setVideoId==succ}.takeIf{it>=0}} ?: items.size
                items.add(target.coerceIn(0,items.size),moved)
                host.mutableState.value=host.snapshot.copy(catalogPage=priorPage.copy(items=items))
            }
        }
        val work=host.scope.launch(Dispatchers.IO){
            try {
                val result=service(captured).reorderPlaylistSong(action.playlistId,action.setVideoId,action.successorSetVideoId)
                host.enqueue{
                    if(!current(captured)) return@enqueue
                    if(result.success) {
                        host.providerLibrary.mutated()
                    } else {
                        if(onPage && host.snapshot.catalogRequest.id==action.playlistId) host.mutableState.value=host.snapshot.copy(catalogPage=priorPage,notificationMessage=result.message?:"YouTube Music refused the reorder.")
                        else host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=result.message?:"YouTube Music refused the reorder.")
                    }
                }
            } catch(c:CancellationException){throw c}
            catch(e:Exception){
                if(e is MusicSessionRefused && current(captured)) host.accountRuntime.checkSession(captured.token,forced=true)
                host.enqueue{
                    if(onPage && host.snapshot.catalogRequest.id==action.playlistId) host.mutableState.value=host.snapshot.copy(catalogPage=priorPage,notificationMessage="YouTube Music could not reorder the playlist.")
                    else host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage="YouTube Music could not reorder the playlist.")
                }
            }
        }
        likeJobs+=work; work.invokeOnCompletion{likeJobs-=work}
    }

    private fun setAlbumSaved(action:AccountWriteAction.SetAlbumSaved){
        val captured=lease(action.expected)
        val prior=host.snapshot.savedAccountAlbums[action.browseId]
        host.mutableState.value=host.snapshot.copy(savedAccountAlbums=host.snapshot.savedAccountAlbums+(action.browseId to action.saved))
        val work=host.scope.launch(Dispatchers.IO){
            try {
                val result=service(captured).setAlbumSaved(action.browseId,action.saved,action.playlistId)
                host.enqueue{
                    if(!current(captured)) return@enqueue
                    if(result.success) {
                        host.providerLibrary.mutated()
                        host.mutableState.value=host.snapshot.copy(noticeSerial=host.snapshot.noticeSerial+1,notificationMessage=if(action.saved)"Album saved to YouTube Music" else "Album removed from YouTube Music library")
                    } else {
                        val restored=if(prior==null) host.snapshot.savedAccountAlbums-action.browseId else host.snapshot.savedAccountAlbums+(action.browseId to prior)
                        host.mutableState.value=host.snapshot.copy(savedAccountAlbums=restored,notificationMessage=result.message?:"YouTube Music refused the album change.")
                    }
                }
            } catch(c:CancellationException){throw c}
            catch(e:Exception){
                if(e is MusicSessionRefused && current(captured)) host.accountRuntime.checkSession(captured.token,forced=true)
                host.enqueue{
                    val restored=if(prior==null) host.snapshot.savedAccountAlbums-action.browseId else host.snapshot.savedAccountAlbums+(action.browseId to prior)
                    host.mutableState.value=host.snapshot.copy(savedAccountAlbums=restored,notificationMessage="YouTube Music could not update the saved album.")
                }
            }
        }
        likeJobs+=work; work.invokeOnCompletion{likeJobs-=work}
    }

    @Synchronized override fun close(){generation++;job?.cancel();likeJobs.forEach{it.cancel()};active=null}
}

private const val PLAYLIST_SCAN_CONCURRENCY = 4
private const val PLAYLIST_MEMBER_CACHE_TTL_MS = 15 * 60_000L
private const val PLAYLIST_MEMBER_CACHE_COUNTED_MS = 24 * 60 * 60_000L
