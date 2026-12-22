package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

/**
 * PLAN.md Task 3.6: lyrics for the current track. A result is applied only while the same track is current and the
 * account hasn't changed. Moved from `DesktopHost.handle` without a behaviour change.
 */
internal class LyricsCommands(private val host: HostContext) {
    fun handle(command: DesktopCommand.Lyrics) {
        with(host) {
            when (command) {
                DesktopCommand.LoadLyrics -> loadLyrics()
                is DesktopCommand.SetLyricsTranslation -> {mutableState.value=snapshot.copy(lyricsTranslation=command.enabled);persistPlaybackSnapshot()}
                DesktopCommand.RetryLyrics -> if(snapshot.lyricsTrackId==snapshot.asPresented().currentTrack.id && snapshot.lyricsTrackScope==snapshot.asPresented().currentTrack.scope && snapshot.lyricsSelection.source!=null)chooseLyricsSource(snapshot.lyricsSelection.source)else loadLyrics(true)
                is DesktopCommand.ChooseLyricsSource -> {
                    val song=snapshot.asPresented().currentTrack
                    if(song.id==command.trackId && song.scope==command.scope)chooseLyricsSource(command.source)
                }
                is DesktopCommand.SelectLyricsCandidate -> {
                    require(snapshot.lyricsTrackId==snapshot.asPresented().currentTrack.id&&snapshot.lyricsTrackScope==snapshot.asPresented().currentTrack.scope){"That lyrics choice is no longer current"}
                    val candidate = (snapshot.lyricsState as? LyricsLoadState.Ambiguous)?.candidates?.singleOrNull { it.id == command.id } ?: error("That lyrics choice is no longer current")
                    val repository = checkNotNull(lyricsRepository)
                    val song = snapshot.asPresented().currentTrack
                    val token = accounts.token.value
                    val manual=snapshot.lyricsSelection.source!=null
                    lyricsJob?.cancel()
                    val generation=++lyricsRequestGeneration
                    mutableState.value = snapshot.copy(lyricsState = LyricsLoadState.Loading)
                    lyricsJob = scope.launch(Dispatchers.IO) {
                        val result = if(manual)repository.preview(song,candidate)?:LyricsLoadState.NoLyrics else repository.accept(song, candidate.raw, candidate.format, candidate.source, candidate.url,candidate.instrumental)
                        enqueue { showLyrics(song, token, result,generation) }
                    }
                }
                is DesktopCommand.SetLyricsPreferences -> lyricsRepository?.let { repository ->
                    val current=snapshot.asPresented().currentTrack
                    if(command.expectedTrackId!=null&&(command.expectedTrackId!=current.id||command.expectedScope!=current.scope))return

                    val song = snapshot.asPresented().currentTrack
                    val token = accounts.token.value
                    val generation=lyricsRequestGeneration
                    val mode = command.mode ?: snapshot.lyricsRomanMode
                    if(command.expectedDocumentId!=null&&(snapshot.lyricsState as? LyricsLoadState.Loaded)?.documentId!=command.expectedDocumentId)return
                    val transient=snapshot.lyricsState as? LyricsLoadState.Loaded
                    if(transient?.transient==true) {
                        val offset=(command.deltaMs?.let {transient.offsetMs+it}?:command.offsetMs).coerceIn(-5000,5000)
                        mutableState.value=snapshot.copy(lyricsState=transient.copy(offsetMs=offset,romanMode=mode,romanized=mode!=LyricsRomanMode.Original),lyricsRomanMode=mode)
                        persistPlaybackSnapshot()
                        return
                    }
                    // N10: the new timing shows at once and only the last one of a drag is saved. Every step used to read and
                    // save the lyrics again, so the slider jumped back while the older steps caught up.
                    val asked=(command.deltaMs?.let{(transient?.offsetMs?:return)+it}?:command.offsetMs).coerceIn(-5000,5000)
                    if(transient!=null&&transient.romanMode==mode)mutableState.value=snapshot.copy(lyricsState=transient.copy(offsetMs=asked))
                    val turn=LyricsTurn(song.scope,song.id,transient?.documentId);lyricsPreferencesTurn=turn
                    val previous=lyricsPreferencesJob
                    lyricsPreferencesJob=tracked{scope.launch(Dispatchers.IO) {
                        previous?.join()
                        fun superseded()=lyricsPreferencesTurn.let{it!==turn&&it?.scope==turn.scope&&it.id==turn.id&&it.document==turn.document}
                        if(superseded())return@launch
                        try{
                            val result=repository.preferences(song,asked,mode!=LyricsRomanMode.Original,mode,command.expectedDocumentId)
                            enqueue{if(!superseded()&&generation==lyricsRequestGeneration&&snapshot.asPresented().currentTrack.id==song.id&&snapshot.asPresented().currentTrack.scope==song.scope&&accounts.isCurrent(token)){
                                // A source can upgrade between the SQLite write and this actor acknowledgement.
                                // Preference completion must never replace that newer document with its older result.
                                val current=snapshot.lyricsState as? LyricsLoadState.Loaded
                                val display=current?.copy(offsetMs=result.offsetMs,romanized=result.romanized,romanMode=result.romanMode)?:result
                                mutableState.value=snapshot.copy(lyricsRomanMode=result.romanMode);persistPlaybackSnapshot();showLyrics(song,token,display,generation)
                            }}
                        }catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
                        catch(error:Exception){enqueue{if(generation==lyricsRequestGeneration&&accounts.isCurrent(token)&&snapshot.asPresented().currentTrack.id==song.id&&snapshot.asPresented().currentTrack.scope==song.scope)mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=error.message?.take(160)?:"Lyrics timing could not be saved")}}
                    }}
                }
            }
        }
    }
}

/** Actor. Loads the current track's lyrics unless they are loaded or loading already; [force] reloads them. */
internal fun HostContext.loadLyrics(force: Boolean = false) {
    val repository = lyricsRepository ?: return
    val song = snapshot.asPresented().currentTrack
    if (song.id.isEmpty()) return
    val key=LyricsMemoryKey.of(song)
    val same=snapshot.lyricsTrackId==song.id && snapshot.lyricsTrackScope==song.scope && lyricsMemoryKey==key
    if(!force && same && snapshot.lyricsSelection.source!=null)return
    if(!same){
        rememberLyricsChoice();lyricsMemoryKey=key
        lyricsJob?.cancel();lyricsRequestGeneration++
        val remembered=lyricsChoiceMemory.remove(key)
        mutableState.value=snapshot.copy(lyricsSelection=remembered?.selection?:LyricsSourceSelection())
        if(!force && remembered?.selection?.source!=null && remembered.manual!=null){
            mutableState.value=snapshot.copy(lyricsTrackId=song.id,lyricsTrackScope=song.scope,
                lyricsState=remembered.manual.copy(romanMode=snapshot.lyricsRomanMode,romanized=snapshot.lyricsRomanMode!=LyricsRomanMode.Original))
            return
        }
        if(!force && remembered?.selection?.source!=null){
            mutableState.value=snapshot.copy(lyricsTrackId=song.id,lyricsTrackScope=song.scope,lyricsState=LyricsLoadState.Loading)
            chooseLyricsSource(remembered.selection.source)
            return
        }
    }
    val due=(snapshot.lyricsState as? LyricsLoadState.Loaded)?.let{repository.refreshDue(song,it.document)}?:false
    if (!force && same && (lyricsJob?.isActive == true || (!due&&snapshot.lyricsState !in listOf(LyricsLoadState.Idle,LyricsLoadState.Loading)))) return
    val token = accounts.token.value
    lyricsJob?.cancel()
    val generation=++lyricsRequestGeneration
    mutableState.value = snapshot.copy(lyricsState = LyricsLoadState.Loading, lyricsTrackId = song.id,lyricsTrackScope=song.scope)
    lyricsJob = scope.launch(Dispatchers.IO) {
        try {
            lyricsLookup.observe(song,repository,force).collect{result->enqueue{showLyrics(song,token,result,generation)}}
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            enqueue{showLyrics(song,token,LyricsLoadState.Failed(error.message?.take(180)?:"Lyrics unavailable"),generation)}
        }
    }
}

/** Actor. Shows [result] in the current roman mode, if [song] is still current under the same account. */
internal fun HostContext.showLyrics(song: SongItem, token: AccountToken, result: LyricsLoadState,generation:Long) {
    if (generation==lyricsRequestGeneration && snapshot.asPresented().currentTrack.id == song.id && snapshot.asPresented().currentTrack.scope == song.scope && accounts.isCurrent(token)) {
        mutableState.value = snapshot.copy(lyricsState = if (result is LyricsLoadState.Loaded) result.copy(romanMode = snapshot.lyricsRomanMode, romanized = snapshot.lyricsRomanMode != LyricsRomanMode.Original) else result)
        if(result is LyricsLoadState.Loaded)refreshTransitionHints()
    }
}

/** Actor. Late lyrics update only the current pair’s facts; they never reload a deck or queue. */
internal fun HostContext.refreshTransitionHints() {
    val state=snapshot
    if(state.queueEntries.isEmpty()||engineView.engine!=EngineQueue.Loaded)return
    onLane {
        val at=state.queueEntries.indexOfFirst{it.queueId==state.currentEntryId}
        if(at<0)return@onLane
        val pair=sourceWindow(state.queueEntries,at,state.repeatMode).take(2)
        val prepared=preparedSources(pair,state.queueEntries,at,state)
        if(snapshot.currentEntryId==state.currentEntryId&&snapshot.queueRevision==state.queueRevision&&prepared.isNotEmpty()) {
            val result=audioBridge.sendCommand(AudioCommand.PrepareSources(audioBridge.nextId(),prepared))
            if(!result.success)enqueue{if(snapshot.running)mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=result.error?:"Transition facts could not be updated")}
        }
    }
}

/** Actor: retain the displayed document while a chosen provider runs; all callbacks use the existing generation. */
internal fun HostContext.chooseLyricsSource(source:String?) {
    val repository=lyricsRepository?:return
    val song=snapshot.asPresented().currentTrack
    require(source==null || source in lyricsSourceChoices(song)) {"This source is unavailable for this song"}
    val key=LyricsMemoryKey.of(song)
    val same=snapshot.lyricsTrackId==song.id && snapshot.lyricsTrackScope==song.scope && lyricsMemoryKey==key
    if(!same){rememberLyricsChoice();lyricsMemoryKey=key}
    val previous=if(same)(snapshot.lyricsState as? LyricsLoadState.Loaded)?.copy(findingFiner=false)?:snapshot.lyricsState else LyricsLoadState.Loading
    val missed=if(same)snapshot.lyricsSelection.missed else emptySet()
    require(source==null || source !in missed) {"That source has no match for this song"}
    val token=accounts.token.value
    lyricsJob?.cancel();val generation=++lyricsRequestGeneration
    mutableState.value=snapshot.copy(lyricsTrackId=song.id,lyricsTrackScope=song.scope,
        lyricsState=if(source!=null)previous else LyricsLoadState.Loading,
        lyricsSelection=LyricsSourceSelection(source,source!=null,missed))
    lyricsJob=scope.launch(Dispatchers.IO) {
        fun current()=generation==lyricsRequestGeneration && snapshot.asPresented().currentTrack.id==song.id && snapshot.asPresented().currentTrack.scope==song.scope && accounts.isCurrent(token)
        try {
            var found=false;var fallback=LyricsFallback.Miss
            if(source!=null) {
                try {
                    lyricsLookup.choose(song,repository,source).collect { result ->
                        if(result is LyricsLoadState.Loaded || result is LyricsLoadState.Ambiguous) {
                            found=true
                            enqueue {if(current()){
                                val offset=(snapshot.lyricsState as? LyricsLoadState.Loaded)?.offsetMs
                                val shown=if(result is LyricsLoadState.Loaded && offset!=null)result.copy(offsetMs=offset)else result
                                showLyrics(song,token,shown,generation);mutableState.value=snapshot.copy(lyricsSelection=snapshot.lyricsSelection.copy(loading=false))
                            }}
                        } else if(result is LyricsLoadState.Failed)fallback=LyricsFallback.Unreachable
                    }
                }catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
                catch(_:Exception){fallback=LyricsFallback.Unreachable}
                if(found)return@launch
                enqueue {if(current())mutableState.value=snapshot.copy(lyricsSelection=LyricsSourceSelection(null,false,
                    if(fallback==LyricsFallback.Miss)missed+source else missed,fallback,source))}
            }
            lyricsLookup.observe(song,repository,false).collect {result->enqueue{if(current())showLyrics(song,token,result,generation)}}
        }catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
        catch(_:Exception){enqueue {if(current())showLyrics(song,token,LyricsLoadState.Failed("Lyrics unavailable"),generation)}}
    }
}

/** Android retains at most eight per-song entries; desktop remembers inactive choices without keeping jobs alive. */
private fun HostContext.rememberLyricsChoice() {
    val key=lyricsMemoryKey?:return
    if(snapshot.lyricsTrackId!=key.id || snapshot.lyricsTrackScope!=key.scope)return
    lyricsChoiceMemory.remove(key)
    lyricsChoiceMemory[key]=RememberedLyricsChoice(snapshot.lyricsSelection.copy(loading=false),(snapshot.lyricsState as? LyricsLoadState.Loaded)?.takeIf {it.transient})
    while(lyricsChoiceMemory.size>=8)lyricsChoiceMemory.remove(lyricsChoiceMemory.keys.first())
}
