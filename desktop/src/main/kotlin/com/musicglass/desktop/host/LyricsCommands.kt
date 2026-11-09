package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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
                    val candidate = (snapshot.lyricsState as? LyricsLoadState.Ambiguous)?.candidates?.singleOrNull { it.id == command.id } ?: error("That lyrics choice is no longer current")
                    val repository = checkNotNull(lyricsRepository)
                    val song = snapshot.asPresented().currentTrack
                    val token = accounts.token.value
                    lyricsJob?.cancel()
                    val generation=++lyricsRequestGeneration
                    mutableState.value = snapshot.copy(lyricsState = LyricsLoadState.Loading)
                    lyricsJob = scope.launch(Dispatchers.IO) {
                        val result = repository.accept(song, candidate.raw, candidate.format, candidate.source, candidate.url)
                        enqueue { showLyrics(song, token, result,generation) }
                    }
                }
                is DesktopCommand.SetLyricsPreferences -> lyricsRepository?.let { repository ->
                    val song = snapshot.asPresented().currentTrack
                    val token = accounts.token.value
                    val generation=lyricsRequestGeneration
                    val mode = command.mode ?: snapshot.lyricsRomanMode
                    mutableState.value = snapshot.copy(lyricsRomanMode = mode)
                    persistPlaybackSnapshot()
                    scope.launch(Dispatchers.IO) {
                        val result = repository.preferences(song, command.offsetMs, mode != LyricsRomanMode.Original, mode)
                        enqueue { showLyrics(song, token, result,generation) }
                    }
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
    if (!force && snapshot.lyricsTrackId == song.id && snapshot.lyricsTrackScope==song.scope && (lyricsJob?.isActive == true || snapshot.lyricsState !in listOf(LyricsLoadState.Idle,LyricsLoadState.Loading))) return
    val token = accounts.token.value
    lyricsJob?.cancel()
    val generation=++lyricsRequestGeneration
    mutableState.value = snapshot.copy(lyricsState = LyricsLoadState.Loading, lyricsTrackId = song.id,lyricsTrackScope=song.scope)
    lyricsJob = scope.launch(Dispatchers.IO) {
        val result = try {
            lyricsLookup.load(song, repository,force)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            LyricsLoadState.Failed(error.message?.take(180) ?: "Lyrics unavailable")
        }
        enqueue { showLyrics(song, token, result,generation) }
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
