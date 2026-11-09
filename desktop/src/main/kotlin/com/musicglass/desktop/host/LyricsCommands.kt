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
                DesktopCommand.RetryLyrics -> loadLyrics(true)
                is DesktopCommand.SelectLyricsCandidate -> {
                    require(snapshot.lyricsTrackId==snapshot.asPresented().currentTrack.id&&snapshot.lyricsTrackScope==snapshot.asPresented().currentTrack.scope){"That lyrics choice is no longer current"}
                    val candidate = (snapshot.lyricsState as? LyricsLoadState.Ambiguous)?.candidates?.singleOrNull { it.id == command.id } ?: error("That lyrics choice is no longer current")
                    val repository = checkNotNull(lyricsRepository)
                    val song = snapshot.asPresented().currentTrack
                    val token = accounts.token.value
                    lyricsJob?.cancel()
                    val generation=++lyricsRequestGeneration
                    mutableState.value = snapshot.copy(lyricsState = LyricsLoadState.Loading)
                    lyricsJob = scope.launch(Dispatchers.IO) {
                        val result = repository.accept(song, candidate.raw, candidate.format, candidate.source, candidate.url,candidate.instrumental)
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
                    val previous=lyricsPreferencesJob
                    lyricsPreferencesJob=tracked{scope.launch(Dispatchers.IO) {
                        previous?.join()
                        try{
                            val result=command.deltaMs?.let{repository.nudge(song,it,command.expectedDocumentId)}?:repository.preferences(song,command.offsetMs,mode!=LyricsRomanMode.Original,mode,command.expectedDocumentId)
                            enqueue{if(generation==lyricsRequestGeneration&&snapshot.asPresented().currentTrack.id==song.id&&snapshot.asPresented().currentTrack.scope==song.scope&&accounts.isCurrent(token)){
                                // A source can upgrade between the SQLite write and this actor acknowledgement.
                                // Preference completion must never replace that newer document with its older result.
                                val current=snapshot.lyricsState as? LyricsLoadState.Loaded
                                val display=current?.copy(offsetMs=result.offsetMs,romanized=result.romanized,romanMode=result.romanMode)?:result
                                mutableState.value=snapshot.copy(lyricsRomanMode=result.romanMode);persistPlaybackSnapshot();showLyrics(song,token,display,generation)
                            }}
                        }catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
                        catch(error:Exception){enqueue{if(generation==lyricsRequestGeneration&&accounts.isCurrent(token)&&snapshot.asPresented().currentTrack.id==song.id&&snapshot.asPresented().currentTrack.scope==song.scope)mutableState.value=snapshot.copy(notificationMessage=error.message?.take(160)?:"Lyrics timing could not be saved")}}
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
    val due=(snapshot.lyricsState as? LyricsLoadState.Loaded)?.let{repository.refreshDue(song,it.document)}?:false
    if (!force && snapshot.lyricsTrackId == song.id && snapshot.lyricsTrackScope==song.scope && (lyricsJob?.isActive == true || (!due&&snapshot.lyricsState !in listOf(LyricsLoadState.Idle,LyricsLoadState.Loading)))) return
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
private fun HostContext.showLyrics(song: SongItem, token: AccountToken, result: LyricsLoadState,generation:Long) {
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
            if(!result.success)enqueue{if(snapshot.running)mutableState.value=snapshot.copy(notificationMessage=result.error?:"Transition facts could not be updated")}
        }
    }
}
