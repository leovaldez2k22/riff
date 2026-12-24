package com.musicglass.desktop

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class ReplayPeakState(val entryId:String,val scope:String,val trackId:String,val positionMs:Long)
internal fun HostSnapshot.replayTarget():ReplayPeakState? {
    val shown=asPresented()
    return replayPeak?.takeIf{it.entryId==shown.currentEntryId && it.scope==shown.currentTrack.scope && it.trackId==shown.currentTrack.id &&
        !shown.currentTrack.isLive && replayVideoId(it.trackId)!=null && it.positionMs in 0 until shown.currentTrack.durationMs}
}
private data class ReplaySong(val entry:String?,val scope:String,val id:String,val duration:Long,val live:Boolean,val authority:AccountToken)
/** Occurrence keys cancel lookup; clock ticks only satisfy the five-second gate, never restart an in-flight request. */
internal fun HostContext.observeReplayPeaks(source:ReplayPeaks) {
    scope.launch(Dispatchers.IO){combine(state,accounts.token){s,token->val shown=s.asPresented();ReplaySong(shown.currentEntryId,shown.currentTrack.scope,shown.currentTrack.id,shown.currentTrack.durationMs,shown.currentTrack.isLive,token)}
        .distinctUntilChanged().collectLatest {song->
            fun current():Boolean {val s=snapshot.asPresented();return s.running && accounts.isCurrent(song.authority) && s.currentEntryId==song.entry && s.currentTrack.id==song.id && s.currentTrack.scope==song.scope && !s.currentTrack.isLive && s.currentTrack.durationMs==song.duration}
            if(snapshot.running)enqueue{if(snapshot.running)mutableState.value=snapshot.copy(replayPeak=null,playingExtras=null)}
            val id=replayVideoId(song.id)
            if(song.entry==null || id==null || song.live || song.duration<=0)return@collectLatest
            val cached=source.cached(id)
            val peak=if(cached.second)cached.first else {
                combine(state,clock){s,c->val shown=s.asPresented();val time=c.asPresented()
                    shown.isPlaying && !shown.isBuffering && shown.currentEntryId==song.entry && time.entryId==song.entry && time.playing && time.positionMs>=REPLAY_LOOKUP_AFTER_MS
                }.first{it}
                source.lookup(id,song.duration)
            }
            source.extras(id)?.takeIf{!it.empty}?.let{extras->if(current())enqueue{if(current())mutableState.value=snapshot.copy(playingExtras=PlayingExtras(song.entry,song.id,extras))}}
            if(peak!=null && peak in 0 until song.duration && current())enqueue{if(current())mutableState.value=snapshot.copy(replayPeak=ReplayPeakState(song.entry,song.scope,song.id,peak))}
        }
    }
}
