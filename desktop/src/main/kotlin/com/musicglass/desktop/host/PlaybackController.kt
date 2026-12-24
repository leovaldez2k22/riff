package com.musicglass.desktop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

import com.musicglass.data.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * PLAN.md Task 3.6: transport, the play commands, and the sound settings the engine applies. Moved from
 * `DesktopHost.handle` without a behaviour change. It runs on the host's actor, like every command.
 */
internal class PlaybackController(private val host: HostContext) {
    fun handle(command: DesktopCommand.Playback) {
        with(host) {
            when (command) {
                is DesktopCommand.SetRouteOptions -> {
                    outputResume.reset();invalidateOutputWatch()
                    mutableState.value=snapshot.copy(resumeOutput=command.resume,pauseOnMute=command.mute)
                    configureOutputWatch();persistPlaybackSnapshot()
                }
                is DesktopCommand.SetPlaying -> { if (command.isPlaying) FirstPlayTrace.asked(); setPlaying(command.isPlaying) }
                DesktopCommand.TogglePlayPause -> { if (!snapshot.playWhenReady) FirstPlayTrace.asked(); setPlaying(!snapshot.playWhenReady) }
                is DesktopCommand.JumpToReplayPeak -> if(snapshot.replayTarget()==command.expected)seek(command.expected.positionMs)
                is DesktopCommand.SeekTo -> {
                    // Moving out of the repeated part ends the repeat; inside it nothing changes.
                    if (snapshot.loopPart?.let { command.positionMs !in it.startMs until it.endMs } == true) mutableState.value = snapshot.copy(loopPart = null)
                    seek(command.positionMs)
                }
                is DesktopCommand.LoopSongPart -> loopPart(command.startMs, command.endMs)
                DesktopCommand.StopLoop -> if (snapshot.loopPart == null) Unit else
                    mutableState.value = snapshot.copy(loopPart = null, noticeSerial = snapshot.noticeSerial + 1, notificationMessage = "Repeat stopped")
                // Feature 37: in a long mix whose songs are known, Next goes to the next of them.
                DesktopCommand.NextTrack -> { val next = nextInMix(); if (next != null) goToPart(next) else advance(true) }
                // Owner, 27 November 2026, as the phone (Q18-063): on the first song Previous starts it again instead of stopping.
                // Owner, 10 December 2026: it goes back a song only in the first 10 s; from 10 s on it restarts the song.
                DesktopCommand.PreviousTrack -> { val before = previousInMix(); if (before != null) goToPart(before) else if (liveSnapshot.asPresented().currentTrack.isLive) { if (hasPreviousEntry()) advance(false) } else if (liveSnapshot.asPresented().playbackPositionMs >= PREVIOUS_RESTARTS_FROM_MS || !hasPreviousEntry()) handle(DesktopCommand.SeekTo(0)) else advance(false) }
                is DesktopCommand.PlayPlaylist -> {
                    val data = checkNotNull(library) { "Library unavailable" }
                    val owner=snapshot.libraryPlaylists.firstOrNull{it.id==command.id}?.scope?:Scopes.LOCAL
                    check(owner in setOf(Scopes.LOCAL,accounts.token.value.scope)){"Playlist owner changed"}
                    val storageId=snapshot.libraryPlaylists.firstOrNull{it.id==command.id}?.storageId?:command.id
                    val count = data.playlists.count(owner, storageId)
                    require(count <= 5000) { "This playlist has $count entries; the queue supports 5,000. Play a loaded page or select a smaller collection." }
                    val tracks = data.playlists.entries(owner, storageId, 5000).map { data.song(it.track) }
                    if (sendSelectionToPhone(tracks, 0)) return
                    handle(DesktopCommand.PlayCollection(tracks))
                    // R4.6: remember the queue's source so the sidebar marks this playlist as playing.
                    mutableState.value = snapshot.copy(queueSourcePlaylistId = command.id)
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.PlayQueueEntry -> if (command.expectedRevision == snapshot.queueRevision) {
                    snapshot.queueEntries.firstOrNull { it.queueId == command.entryId }?.let { entry -> select(entry,direct=true) }
                }
                is DesktopCommand.PlayTrack -> { FirstPlayTrace.asked()
                    cancelLinkedResolution()
                    // Owner, 27 November 2026 ("if i play a song from speed dial, why do more songs not come in queue"): a
                    // tapped song used to join the end of the queue, and radio started only from an empty queue. As the
                    // phone's playSong, it now replaces the queue and its radio fills it; the song playing just plays on.
                    val current = snapshot.queueEntries.firstOrNull { it.queueId == snapshot.currentEntryId }
                    if (current != null && current.song.id == command.track.id && current.song.scope == command.track.scope)
                        select(current, cancelLink = false, direct = true)
                    else handle(DesktopCommand.PlayCollection(listOf(command.track)))
                }
                is DesktopCommand.PlayCollection -> if (command.tracks.isNotEmpty()) { FirstPlayTrace.asked()
                    cancelLinkedResolution()
                    replacingQueue {
                    val (tracks, start) = queueShare(command.tracks, command.startIndex, snapshot.isShuffle)
                    val entries = tracks.map { QueueEntry(song = it) }
                    val selected=entries[start].queueId
                    mutableState.value=snapshot.copy(neverPlayOverride=selected, queueSourcePlaylistId=null)
                    queueOrder.loaded(snapshot.isShuffle,entries.map{it.queueId}.takeIf{snapshot.isShuffle})
                    val order=if(snapshot.isShuffle)queueOrder.reshuffle(entries.map{it.queueId},selected,entryFreshness(entries))else entries.map{it.queueId}
                    mutableState.value=snapshot.copy(unshuffledOrder=entries.map{it.queueId})
                    val byId=entries.associateBy{it.queueId}
                    val ordered = order.map(byId::getValue)
                    radioContinuation.onQueueReplaced(ordered)
                    val place=placeOf(entries[start].song)
                    commitQueue(ordered,selected,place,true)
                    // Feature 14: a long mix goes on where it stopped, and says so.
                    if(place>0&&!entries[start].song.isEpisode)mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Carried on from ${formatDuration(place)}. Press 0 to start over")
                    }
                }
                is DesktopCommand.ApplySyncHandoff -> if (command.tracks.isNotEmpty()) {
                    cancelLinkedResolution()
                    val entries = command.tracks.map { QueueEntry(song = it) }
                    val selected = entries[command.startIndex.coerceIn(entries.indices)].queueId
                    mutableState.value = snapshot.copy(
                        neverPlayOverride = selected,
                        queueSourcePlaylistId = null,
                        isShuffle = command.shuffle,
                        repeatMode = command.repeat,
                        unshuffledOrder = entries.map { it.queueId },
                    )
                    queueOrder.loaded(command.shuffle, entries.map { it.queueId }.takeIf { command.shuffle })
                    radioContinuation.onQueueReplaced(entries)
                    commitQueue(entries, selected, command.positionMs.coerceAtLeast(0L), true)
                    liveOrReload { listOf(AudioCommand.SetRepeatMode(audioBridge.nextId(), effectiveNeverPlayRepeat(snapshot))) }
                }
                DesktopCommand.ToggleRepeat -> {
                    val mode = RepeatMode.entries[(snapshot.repeatMode.ordinal + 1) % RepeatMode.entries.size]
                    mutableState.value = snapshot.copy(repeatMode = mode)
                    persistPlaybackSnapshot()
                    liveOrReload { listOf(AudioCommand.SetRepeatMode(audioBridge.nextId(), effectiveNeverPlayRepeat(snapshot))) }
                }
                is DesktopCommand.SetVolume -> {
                    require(command.fraction.isFinite())
                    // PLAN.md Task 3.7: fire-and-forget and latest-wins, so a slider drag never queues behind the worker.
                    audioBridge.post(AudioCommand.SetVolume(audioBridge.nextId(), command.fraction.coerceIn(0f, 1f)))
                    mutableState.value = snapshot.copy(volume = command.fraction.coerceIn(0f, 1f))
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.SetSleepTimer -> {
                    val plan = command.plan.restored(System.currentTimeMillis())
                    // Kept at once: a queue still loading sends the plan it finds here, and used to send the old one over this.
                    mutableState.value = snapshot.copy(sleep = plan)
                    audio(AudioCommand.SetSleepTimer(audioBridge.nextId(), plan)) {
                        mutableState.value = snapshot.copy(sleep = plan)
                        persistPlaybackSnapshot()
                    }
                }
                DesktopCommand.RefreshOutputDevices -> refreshOutputDevices()
                is DesktopCommand.SetOutputDevice -> selectOutputDevice(command.endpointId)
                is DesktopCommand.SetStreamingPolicy -> {
                    val policy=command.policy.checked()
                    mutableState.value=snapshot.copy(unmeteredQuality=policy.unmeteredQuality,meteredQuality=policy.meteredQuality,dataSaver=policy.dataSaver,cacheSizeBytes=policy.cacheSizeBytes)
                    persistPlaybackSnapshot()
                    audio(AudioCommand.SetStreamingPolicy(audioBridge.nextId(),policy))
                    scope.launch(Dispatchers.IO){runCatching{cacheStore.remove(CacheRules.staleQuality(cacheStore.entries(),cacheQualitiesInUse(policy.unmeteredQuality,policy.meteredQuality)))}}
                }
                is DesktopCommand.SetSkipAllSilence -> {
                    mutableState.value=snapshot.copy(skipAllSilence=command.enabled)
                    persistPlaybackSnapshot()
                    audio(AudioCommand.SetSkipAllSilence(audioBridge.nextId(),command.enabled))
                }
                is DesktopCommand.SetSkipEndSilence -> {
                    mutableState.value=snapshot.copy(skipEndSilence=command.enabled)
                    persistPlaybackSnapshot()
                    audio(AudioCommand.SetSkipEndSilence(audioBridge.nextId(),command.enabled))
                }
                is DesktopCommand.SetBlend -> {
                    require(command.durationMs in 1000..12000){"Blend length must be between one and twelve seconds"}
                    mutableState.value=snapshot.copy(blendMode=command.mode,blendLengthMs=command.durationMs,crossfadeEnabled=command.enabled)
                    persistPlaybackSnapshot()
                    audio(AudioCommand.SetBlend(audioBridge.nextId(),command.mode,command.durationMs,command.enabled))
                }
                is DesktopCommand.SetCrossfadeEnabled -> {
                    mutableState.value = snapshot.copy(crossfadeEnabled = command.enabled)
                    persistPlaybackSnapshot()
                    liveOrReload { listOf(AudioCommand.SetCrossfade(audioBridge.nextId(), command.enabled,snapshot.blendLengthMs)) }
                }
                is DesktopCommand.SetPitch -> {
                    val shown=snapshot.asPresented()
                    if(command.expectedEntry!=null&&command.expectedEntry!=shown.currentEntryId)return
                    val steps=checkedPitchSteps(command.semitones)
                    if(pitchUnavailable(shown.currentTrack)!=null)return
                    if(snapshot.presentation?.secondary==true||shown.currentEntryId!=snapshot.currentEntryId){
                        val entry=snapshot.queueEntries.single{it.queueId==shown.currentEntryId}
                        select(entry,positionMs=mutableClock.value.asPresented().positionMs,play=snapshot.playWhenReady)
                    }
                    mutableState.value=snapshot.copy(musicPitchSemitones=steps)
                    // Session only: never put this in settings, playback snapshots or portable backups.
                    liveOrReload {
                        val known=sentSources.keys+listOfNotNull(snapshot.currentEntryId)
                        snapshot.queueEntries.filter{it.queueId in known&&!it.song.isEpisode}.map{entry->
                            AudioCommand.SetEntryRate(audioBridge.nextId(),entry.queueId,rateFor(entry.song),effectivePitchSteps(snapshot,entry.song))
                        }
                    }
                }
                is DesktopCommand.SetPlaybackSpeed -> {
                    val shown=snapshot.asPresented()
                    if (command.expectedEntry != null && command.expectedEntry != shown.currentEntryId) return
                    val rate = checkedPlaybackRate(command.rate)
                    if(snapshot.presentation?.secondary==true||shown.currentEntryId!=snapshot.currentEntryId) {
                        val entry=snapshot.queueEntries.single{it.queueId==shown.currentEntryId}
                        select(entry,positionMs=mutableClock.value.asPresented().positionMs,play=snapshot.playWhenReady)
                    }
                    if (snapshot.currentTrack.durationMs > 14400000L && rate != 1f) throw TempoDurationLimitException()
                    mutableState.value = if (snapshot.currentTrack.isEpisode) snapshot.copy(episodePlaybackRate = rate) else snapshot.copy(musicPlaybackRate = rate)
                    persistPlaybackSnapshot()
                    // PLAN.md Task 2.12: the entries the engine already has, of the kind whose speed changed, take the new
                    // rate live (the current one with a 20 ms crossfade). Entries it is sent later carry it in PrepareSources.
                    liveOrReload {
                        val episode = snapshot.currentTrack.isEpisode
                        val known = sentSources.keys + listOfNotNull(snapshot.currentEntryId)
                        snapshot.queueEntries.filter { it.queueId in known && it.song.isEpisode == episode }.map { entry ->
                            AudioCommand.SetEntryRate(audioBridge.nextId(), entry.queueId, rateFor(entry.song),effectivePitchSteps(snapshot,entry.song))
                        }
                    }
                }
                is DesktopCommand.ApplyHeadphoneProfile -> {
                    val (config,profile)=applyHeadphoneProfile(snapshot.equalizerConfig,snapshot.headphoneProfile,command.fit)
                    handle(DesktopCommand.SetEqualizer(config))
                    mutableState.value=snapshot.copy(headphoneProfile=profile);persistPlaybackSnapshot()
                }
                DesktopCommand.RevertHeadphoneProfile -> {
                    snapshot.headphoneProfile?.let{profile->handle(DesktopCommand.SetEqualizer(revertHeadphoneProfile(snapshot.equalizerConfig,profile)))}
                    mutableState.value=snapshot.copy(headphoneProfile=null);persistPlaybackSnapshot()
                }
                is DesktopCommand.SetEqualizer -> {
                    val config = checkedEqualizer(command.configuration)
                    mutableState.value = snapshot.copy(equalizerConfig = config, eqPreset = config.preset,headphoneProfile=snapshot.headphoneProfile.takeIf{config.manual==snapshot.equalizerConfig.manual&&config.preset==snapshot.equalizerConfig.preset})
                    sendDsp()
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.SetEqPreset -> {
                    val config = if (command.preset in EQ_PRESETS) EqualizerConfig(enabled = true, mode = EqMode.Manual, manual = EQ_PRESETS.getValue(command.preset), preset = command.preset)
                        else migrateLegacyEqualizer(command.preset)
                    handle(DesktopCommand.SetEqualizer(config))
                }
                is DesktopCommand.SetNormalization -> {
                    mutableState.value = snapshot.copy(normalizationEnabled = command.enabled)
                    sendDsp()
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.SetBoostPercent -> {
                    require(command.percent in 100..300)
                    mutableState.value=snapshot.copy(boostPercent=command.percent)
                    sendDsp();persistPlaybackSnapshot()
                }
                is DesktopCommand.SetVolumeBoost -> {
                    mutableState.value = snapshot.copy(volumeBoost = command.enabled)
                    sendDsp()
                    persistPlaybackSnapshot()
                }
            }
        }
    }

    /** Plays [entry] from the start: a pick from the queue, Next, Previous, or Play on a track already queued. */
    private fun HostContext.select(entry: QueueEntry, cancelLink: Boolean = true, positionMs: Long = 0, play: Boolean = true,direct:Boolean=false) {
        if (cancelLink) cancelLinkedResolution()
        if(direct)mutableState.value=snapshot.copy(neverPlayOverride=entry.queueId)
        mutableState.value = snapshot.copy(currentEntryId = entry.queueId, currentTrack = entry.song, playbackPositionMs = positionMs, presentation = null, secondaryEntryId = null, secondaryPositionMs = 0, playWhenReady = play)
        moveClockToSnapshot()
        persistPlaybackSnapshot()
        applyQueue(HostContext.SelectIntent(entry.queueId, positionMs))
    }

    /**
     * AUDIO-10: a seek the engine replaced with a newer one, or one a restart cancelled, is not a playback failure and
     * must not show an error. The newest seek owns `audioOperationPending` in that case.
     */
    private fun AudioResult.supersededSeek():Boolean{
        if(error=="Audio operation was superseded")return true
        val code=details?.let{runCatching{Json.parseToJsonElement(it).jsonObject["errorCode"]?.jsonPrimitive?.contentOrNull}.getOrNull()}
        return code=="SEEK_SUPERSEDED"
    }
    private fun HostContext.seek(positionMs: Long) {
        check(snapshot.currentEntryId != null) { "Choose a track first" }
        val shown=snapshot.asPresented()
        // Desktop live streams: a station has no timeline to move along, so a seek (or Previous restarting it) is ignored.
        if(shown.currentTrack.isLive)return
        if(snapshot.presentation?.secondary==true||shown.currentEntryId!=snapshot.currentEntryId) {
            val entry=snapshot.queueEntries.single{it.queueId==shown.currentEntryId}
            val target=if(entry.song.durationMs>0)positionMs.coerceIn(0,entry.song.durationMs)else positionMs.coerceAtLeast(0)
            select(entry,positionMs=target,play=snapshot.playWhenReady)
            return
        }
        mutableState.value=snapshot.copy(presentation=null)
        positionOwner.incrementAndGet()
        val target = if (snapshot.currentTrack.durationMs > 0) positionMs.coerceIn(0, snapshot.currentTrack.durationMs) else positionMs.coerceAtLeast(0)
        if (audioOperationPending) {
            mutableState.value = snapshot.copy(playbackPositionMs = target, secondaryEntryId = null, secondaryPositionMs = 0)
            moveClockToSnapshot()
            persistPlaybackSnapshot()
            // N1: the running seek, or the load the first seek restarted, takes the newest position when it returns.
            if (seekRunning || loadRestartedForSeek) {
                queuedSeekMs = target
                return
            }
            syncAudioQueue(snapshot.playWhenReady)
            loadRestartedForSeek = true
            return
        }
        sendSeek(target)
    }

    /** N1: the newest position asked for while a queue load was still running. */
    fun seekAfterLoad(target: Long) = host.sendSeek(target)

    private fun HostContext.sendSeek(target: Long) {
        val ticket = audioOperationGeneration.incrementAndGet()
        val requestedEpoch = lastEpoch + 1
        audioOperationPending = true
        seekRunning = true
        queuedSeekMs = null
        mutableState.value = snapshot.copy(isPlaying = false, busy = true, playbackPositionMs = target, secondaryEntryId = null, secondaryPositionMs = 0)
        moveClockToSnapshot()
        persistPlaybackSnapshot()
        onLane {
            val result = audioBridge.sendCommand(AudioCommand.Seek(audioBridge.nextId(), target, requestedEpoch))
            enqueue {
                if (ticket != audioOperationGeneration.get() || !snapshot.running) return@enqueue
                val newest = queuedSeekMs
                queuedSeekMs = null
                seekRunning = false
                if(!result.success&&result.supersededSeek()){
                    // A newer seek (or a restart) replaced this one: no error, no notice; the newer operation owns the flag.
                    audioOperationPending=false
                    if (newest != null) sendSeek(newest)
                    return@enqueue
                }
                audioOperationPending = false
                check(result.success) { result.error ?: "Seek failed" }
                lastEpoch = maxOf(lastEpoch, result.appliedStateRevision)
                if (newest != null) {
                    sendSeek(newest)
                    return@enqueue
                }
                val actual = result.details?.let { Json.parseToJsonElement(it).jsonObject["positionMs"]?.jsonPrimitive?.long } ?: target
                mutableState.value = snapshot.copy(playbackPositionMs = actual, secondaryEntryId = null, secondaryPositionMs = 0, busy = false)
                moveClockToSnapshot()
                val play = snapshot.playWhenReady
                val owner = positionOwner.get()
                audio(AudioCommand.SetPlaying(audioBridge.nextId(), play)) {
                    applyPlaybackResult(it, play, owner)
                    persistPlaybackSnapshot()
                    checkQueue()
                }
            }
        }
    }

    private fun mixPartsNow(): List<Chapter> = host.snapshot.seekLine().parts
    private fun nextInMix(): Chapter? = mixPartsNow().let { parts -> if (parts.isEmpty()) null else host.liveSnapshot.asPresented().playbackPositionMs.let { now -> parts.firstOrNull { it.startMs > now + 500 } } }
    /** The song playing in the mix from its start, or the one before it when it has only just begun; null at the first. */
    private fun previousInMix(): Chapter? {
        val parts = mixPartsNow(); if (parts.isEmpty()) return null
        val now = host.liveSnapshot.asPresented().playbackPositionMs
        val at = chapterAt(parts, now)
        return if (at < 0) null else if (now - parts[at].startMs >= PREVIOUS_RESTARTS_FROM_MS) parts[at] else parts.getOrNull(at - 1)
    }
    private fun goToPart(part: Chapter) = with(host) {
        seek(part.startMs)
        val parts = mixPartsNow()
        mutableState.value = snapshot.copy(loopPart = null, noticeSerial = snapshot.noticeSerial + 1,
            notificationMessage = "${part.title} \u00b7 ${parts.indexOf(part) + 1} of ${parts.size}")
    }
    private fun HostContext.loopPart(from: Long, to: Long) {
        val shown = snapshot.asPresented(); val entry = shown.currentEntryId ?: return
        if (shown.currentTrack.isLive || shown.currentTrack.durationMs <= 0 || snapshot.remoteTargetPeerId != null) return
        // Close to the end the next song would already be on its way.
        val last = shown.currentTrack.durationMs - LOOP_END_MARGIN_MS - if (snapshot.crossfadeEnabled) snapshot.blendLengthMs else 0
        val start = from.coerceAtLeast(0L); val end = to.coerceAtMost(last)
        val fits = end - start >= LOOP_SHORTEST_MS
        mutableState.value = snapshot.copy(loopPart = if (fits) LoopPart(entry, start, end) else null, noticeSerial = snapshot.noticeSerial + 1,
            notificationMessage = if (fits) "Repeating ${formatDuration(start)} to ${formatDuration(end)}. Esc stops it" else "That part is too short to repeat, or too close to the end")
        if (fits && liveSnapshot.asPresented().playbackPositionMs !in start until end) seek(start)
    }

    private fun HostContext.hasPreviousEntry(): Boolean =
        snapshot.repeatMode == RepeatMode.All || snapshot.queueEntries.indexOfFirst { it.queueId == snapshot.asPresented().currentEntryId } > 0

    private fun HostContext.advance(next: Boolean) {
        cancelLinkedResolution()
        if(advanceNeverPlay(next))return
        if (snapshot.queueEntries.isEmpty()) return
        val index = snapshot.queueEntries.indexOfFirst { it.queueId == snapshot.asPresented().currentEntryId }.coerceAtLeast(0)
        val target = index + if (next) 1 else -1
        if (target !in snapshot.queueEntries.indices) {
            if (snapshot.repeatMode != RepeatMode.All) {
                setPlaying(false)
                return
            }
        }
        select(snapshot.queueEntries[(target + snapshot.queueEntries.size) % snapshot.queueEntries.size], cancelLink = false)
    }

    /**
     * PLAN.md Task 2.11: a setting the engine takes live. While a load or seek is pending, or if the engine refuses,
     * it reloads as before: the pending load carries the old value.
     */
    private fun HostContext.liveOrReload(commands: () -> List<AudioCommand>) {
        if (audioOperationPending || engineView.engine != EngineQueue.Loaded) {
            mutableState.value = snapshot.copy(busy = true, secondaryEntryId = null, secondaryPositionMs = 0)
            syncAudioQueue(snapshot.playWhenReady)
            return
        }
        // PLAN.md Task 3.7: sent on the lane, in order; the first refusal stops the rest and reloads, as a throw did.
        val sending = commands()
        onLane {
            var epoch = 0L
            val refused = sending.any { command ->
                val result = audioBridge.sendCommand(command)
                epoch = maxOf(epoch, result.appliedStateRevision)
                !result.success
            }
            enqueue {
                if (!snapshot.running) return@enqueue
                lastEpoch = maxOf(lastEpoch, epoch)
                if (refused) syncAudioQueue(snapshot.playWhenReady)
            }
        }
    }
}

private const val LOOP_END_MARGIN_MS = 1_500L

/** Goes back to the start of the repeated part whenever its end is reached, and forgets it when another song plays. */
internal fun HostContext.observeLoopPart() {
    scope.launch(Dispatchers.IO) {
        kotlinx.coroutines.flow.combine(state, clock) { s, c -> Triple(s.loopPart, s.asPresented().currentEntryId, c) }.collect { (loop, entry, clock) ->
            if (loop == null) return@collect
            if (entry != loop.entryId) enqueue { if (snapshot.running && snapshot.loopPart == loop) mutableState.value = snapshot.copy(loopPart = null) }
            else if (clock.asPresented().let { it.playing && it.entryId == loop.entryId && it.positionMs >= loop.endMs }) enqueue {
                if (snapshot.running && snapshot.loopPart == loop && liveSnapshot.asPresented().playbackPositionMs >= loop.endMs)
                    playback.handle(DesktopCommand.SeekTo(loop.startMs))
            }
        }
    }
}

/** From this far into a song, Previous starts it again instead of going back a song (owner, 10 December 2026). */
internal const val PREVIOUS_RESTARTS_FROM_MS = 10_000L

/**
 * J6 (23 December 2026): a queue holds [AudioProtocol.MAX_QUEUE_ENTRIES] songs and a library may hold more. In order, that
 * many are taken from the chosen song on (reaching back when the end is near); with shuffle on, a random share of them all.
 */
internal fun queueShare(tracks: List<SongItem>, startIndex: Int, shuffled: Boolean, most: Int = AudioProtocol.MAX_QUEUE_ENTRIES): Pair<List<SongItem>, Int> {
    val start = startIndex.coerceIn(tracks.indices)
    if (tracks.size <= most) return tracks to start
    if (!shuffled) {
        val from = start.coerceAtMost(tracks.size - most)
        return tracks.subList(from, from + most).toList() to start - from
    }
    val chosen = (tracks.indices - start).shuffled().take(most - 1).plus(start).sorted()
    return chosen.map(tracks::get) to chosen.indexOf(start)
}
