package com.musicglass.desktop

import com.musicglass.data.*

/** All policy and mutations stay on the host actor; only projected queue IDs cross the audio boundary. */
internal fun HostContext.refreshNeverPlay(enforce:Boolean=true){
    val token=accounts.token.value
    val list=library?.store?.let{NeverPlayRepository(it).entries(token.scope)}.orEmpty()
    if(snapshot.neverPlayScope==token.scope&&snapshot.neverPlayEntries==list)return
    mutableState.value=snapshot.copy(neverPlayScope=token.scope,neverPlayEntries=list,neverPlayOverride=if(snapshot.neverPlayScope==token.scope)snapshot.neverPlayOverride else null)
    mutableState.value=snapshot.copy(encoreMixes=snapshot.encoreMixes.map{mix->mix.copy(tracks=mix.tracks.filterNot{neverPlayBlocks(it,list)})}.filter{it.tracks.size>=MIX_MIN_SONGS},
        homeRecent=snapshot.homeRecent?.filterNot{neverPlayBlocks(it,list)})
    if(snapshot.currentRoute==WorkspaceRoute.Home)encoreMixes.load()
    if(enforce)enforceNeverPlay()
}
internal fun HostContext.neverPlayPlan(state:HostSnapshot=snapshot)=neverPlayQueue(state.queueEntries,state.currentEntryId,state.neverPlayEntries,state.neverPlayOverride)
internal fun HostContext.enforceNeverPlay(){
    val plan=neverPlayPlan()
    if(plan.current==null&&snapshot.queueEntries.isNotEmpty()){
        if(snapshot.repeatMode==RepeatMode.All){advanceNeverPlay(true);return}
        mutableState.value=snapshot.copy(playWhenReady=false,isPlaying=false,isBuffering=false,notificationMessage=plan.stopReason)
        audioBridge.post(AudioCommand.SetPlaying(audioBridge.nextId(),false))
        applyQueue();persistPlaybackSnapshot();return
    }
    if(plan.current!=snapshot.currentEntryId){
        val entry=snapshot.queueEntries.single{it.queueId==plan.current}
        mutableState.value=snapshot.copy(currentEntryId=entry.queueId,currentTrack=entry.song,playbackPositionMs=0,presentation=null,secondaryEntryId=null,secondaryPositionMs=0,neverPlayOverride=null)
        applyQueue(HostContext.SelectIntent(entry.queueId,0))
    }else applyQueue()
    persistPlaybackSnapshot()
}
internal fun HostContext.changeNeverPlay(entry:NeverPlayEntry,blocked:Boolean,expected:AccountToken){
    if(!accounts.isCurrent(expected)){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Never play unchanged: account changed");return}
    require(neverPlayValid(entry)){"A stable song or artist ID is required"}
    val repo=NeverPlayRepository(checkNotNull(library){"Never play needs local storage"}.store)
    if(blocked)repo.add(expected.scope,entry.copy(at=System.currentTimeMillis()))else repo.remove(expected.scope,entry.key,entry.artist)
    // Blocking now overrides any earlier deliberate play of the same occurrence.
    if(blocked&&neverPlayBlocks(snapshot.asPresented().currentTrack,listOf(entry))){
        val shown=liveSnapshot.asPresented();mutableState.value=snapshot.copy(currentEntryId=shown.currentEntryId,currentTrack=shown.currentTrack,playbackPositionMs=shown.playbackPositionMs,presentation=null,secondaryEntryId=null,secondaryPositionMs=0,neverPlayOverride=null)
    }
    refreshNeverPlay(false);enforceNeverPlay()
    mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=if(!snapshot.playWhenReady&&neverPlayPlan().current==null)neverPlayPlan().stopReason else if(blocked)"Never play ${if(entry.artist)"artist"else"song"}: ${entry.name.ifBlank{entry.key}}"else"Removed from Never play: ${entry.name.ifBlank{entry.key}}")
    // Undo beside the notice, whatever it says (problem 28).
    if(blocked)snapshot.notificationMessage?.let{words->mutableState.value=snapshot.copy(undoMessage=words,undoCommand=words to DesktopCommand.SetNeverPlay(entry,false,expected))}
}
internal fun HostContext.blockSelection(tracks:List<SongItem>,expected:AccountToken){
    if(!accounts.isCurrent(expected)){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Selection cleared: account changed");return}
    require(tracks.size in 1..5000)
    val entries=tracks.filter{it.scope in setOf("local","guest",expected.scope)}.mapNotNull{neverPlayEntries(it).firstOrNull{e->!e.artist}}.distinctBy{it.key}
    val store=checkNotNull(library){"Never play needs local storage"}.store
    val repo=NeverPlayRepository(store);val prior=repo.entries(expected.scope).mapTo(hashSetOf()){it.artist to it.key}
    val already=entries.count{(it.artist to it.key) in prior}
    val added=repo.addAll(expected.scope,entries.map{it.copy(at=System.currentTimeMillis())})
    if(neverPlayBlocks(snapshot.asPresented().currentTrack,entries)){
        val shown=liveSnapshot.asPresented();mutableState.value=snapshot.copy(currentEntryId=shown.currentEntryId,currentTrack=shown.currentTrack,playbackPositionMs=shown.playbackPositionMs,presentation=null,secondaryEntryId=null,secondaryPositionMs=0,neverPlayOverride=null)
    }
    refreshNeverPlay(false);enforceNeverPlay()
    val unsupported=tracks.count{neverPlayEntries(it).none{entry->!entry.artist}||it.scope !in setOf("local","guest",expected.scope)}
    mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=if(!snapshot.playWhenReady&&neverPlayPlan().current==null)neverPlayPlan().stopReason else "${counted(added, "song")} added to Never play; $already already there; $unsupported unsupported; ${tracks.size-unsupported-entries.size} repeated; ${entries.size-already-added} over the 1,000-entry limit")
}
/** Next/previous and repeat-all wrap are bounded in the actor, never a mixer polling loop. */
internal fun HostContext.advanceNeverPlay(next:Boolean):Boolean{
    if(snapshot.neverPlayEntries.isEmpty())return false
    mutableState.value=snapshot.copy(neverPlayOverride=null)
    val entries=snapshot.queueEntries;val at=entries.indexOfFirst{it.queueId==snapshot.asPresented().currentEntryId}.coerceAtLeast(0)
    var index=at;var skipped=0;var visited=0
    while(visited<entries.size&&skipped<NEVER_PLAY_SKIP_LIMIT){
        index+=if(next)1 else -1
        if(index !in entries.indices){if(snapshot.repeatMode!=RepeatMode.All)break;index=(index+entries.size)%entries.size}
        visited++
        if(!neverPlayBlocks(entries[index].song,snapshot.neverPlayEntries)){
            commitQueue(entries,entries[index].queueId,0,true);return true
        }
        skipped++
    }
    mutableState.value=snapshot.copy(playWhenReady=false,isPlaying=false,isBuffering=false,notificationMessage=if(skipped>=NEVER_PLAY_SKIP_LIMIT)"Stopped after 50 blocked entries in a row"else"Everything left is blocked by Never play")
    audioBridge.post(AudioCommand.SetPlaying(audioBridge.nextId(),false));applyQueue();persistPlaybackSnapshot();return true
}

/** A metadata cache without provider facts must not erase a verified channel ID or the live exclusion. */
internal fun SongItem.withNeverPlayFacts(original:SongItem):SongItem{
    fun channel(id:String?)=id?.takeIf{neverPlayValid(NeverPlayEntry(it,true))}
    return copy(artistId=channel(artistId)?:channel(original.artistId)?:artistId,isLive=isLive||original.isLive)
}
