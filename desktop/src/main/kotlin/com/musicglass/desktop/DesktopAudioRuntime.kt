package com.musicglass.desktop

import kotlinx.serialization.json.*
import com.musicglass.desktop.audio.DesktopDspControls
import com.musicglass.desktop.audio.NightModePreset
import com.musicglass.desktop.audio.VocalClarityLevel

/** One command implementation shared by the actual worker and explicitly injected test runtimes. */
internal class DesktopAudioRuntime(
    emit: (AudioEvent) -> Unit,
    outputFactory: (() -> PcmOutput)? = null,
    decoderFactory: PcmDecoderFactory = PcmDecoderFactory { FfmpegPcmDecoder(it) },
    /** PLAN.md Task 2.12 test seam: production tempo is native SoundTouch. */
    tempo: (PcmDecoder, Float) -> PcmDecoder = { decoder, rate -> TempoDecoder(decoder, rate) },
    analysisDirectory:java.io.File=java.io.File(DesktopPaths.root,"automix"),
    private val streamingPolicy:DesktopStreamingPolicyState=DesktopStreamingPolicyState(),
    private val endpointEnumerator:()->List<AudioEndpoint> = {NativeAudio.listEndpoints()},
    private val deviceOutputFactory:((String?)->PcmOutput)?=null,
    private val routeMonitorFactory:OutputRouteMonitorFactory?=null,
    private val musicSessions:WorkerMusicSessions=WorkerMusicSessions({ _, _ -> throw IllegalStateException("Account audio client unavailable") }),
    pitchProcessor:(PcmDecoder,Float,Int)->PcmDecoder={decoder,rate,steps->if(steps==0)tempo(decoder,rate)else TempoDecoder(decoder,rate,steps)},
    songShapes:com.musicglass.desktop.automix.SongShapeRecorder?=null,
    /** Startup plan Phase 5: given the next entry's source when an entry starts playing; it must not block. */
    private val lookAhead:(String)->Unit={},
    /** The start-up look-ahead (owner, 12 December 2026): runs the lookup even for a song on disk. */
    private val warmLookup:(String)->Unit=lookAhead,
) : AutoCloseable {
    private val injectedOutput=outputFactory!=null||deviceOutputFactory!=null
    private val decoderFactory = decoderFactory
    /** BOOT-05: milliseconds from `AudioWorkerMain.main` to the first accepted handshake; 0 outside the worker. */
    internal var workerReadyMs:Long=0
    /** AUDIO-06: the worker's reliable queue drops, when the writer falls behind. Null outside the worker. */
    internal var droppedEvents:java.util.concurrent.atomic.AtomicLong?=null
    /** AUDIO-13: orders `SetCanonicalDSP` frames so a late one can never undo a newer one. */
    private val dspGeneration=java.util.concurrent.atomic.AtomicLong()
    private var routeMonitor:AutoCloseable?=null
    private var routeFloor=0L
    private var closed=false
    private var routePolicy:AudioCommand.WatchOutput?=null
    private val routeEmit=emit
    @Synchronized private fun watch(command:AudioCommand.WatchOutput){
        check(!closed);require(command.generation>0)
        if(command.generation<routeFloor)return
        routeFloor=command.generation
        if(routePolicy?.let{it.generation==command.generation&&it.enabled==command.enabled}==true)return
        val previous=routeMonitor;routeMonitor=null;routePolicy=command
        // Audit revision, 30 November 2026 (High): monitoring is an extra. A monitor that will not stop or will not
        // start is reported as OUTPUT_MONITOR_FAILED (the host shows it and retries with the next generation); it never
        // fails the command, so queue setup (LoadQueue's WatchOutput) and device switching (SetOutputDevice) go on.
        try{previous?.close()}catch(error:Exception){monitorFailed(command.generation)}
        if(command.enabled){val factory=routeMonitorFactory?:run{check(!injectedOutput){"Injected outputs need an injected route monitor"};OutputRouteMonitorFactory{endpoint,generation,send,failed->NativeOutputRouteMonitor(endpoint,generation,send,failed)}}
        routeMonitor=try{factory.open(if(injectedOutput)outputDeviceId else effectiveOutputId(),command.generation,routeEmit){monitorFailed(command.generation)}}
        catch(error:Exception){monitorFailed(command.generation);null}}
    }
    private fun monitorFailed(generation:Long)=routeEmit(AudioEvent.Fault(generation,0,"OUTPUT_MONITOR_FAILED",
        "Riff can't watch your audio devices right now, so it won't pause or resume when one is plugged in or removed. Music keeps playing, and Riff tries again the next time you play.",false))

    private val singKeys=java.util.concurrent.ConcurrentHashMap<String,String>()
    @Volatile private var singEnabled=false
    private val singRevision=java.util.concurrent.atomic.AtomicLong()
    private var singGeneration=0L
    private val singRoot=java.io.File(analysisDirectory.parentFile,"sing/instrumentals")
    private val singStaging=java.io.File(analysisDirectory.parentFile,"sing/staging")
    @Synchronized private fun configureSing(command:AudioCommand.SetSing){require(command.generation>0);if(command.generation<=singGeneration)return;singGeneration=command.generation;singEnabled=command.enabled;singRevision.incrementAndGet()}
    @Volatile private var outputDeviceId:String?=null
    /**
     * Owner, 20 November (bug 7, "follow Windows"): a device picked in Riff that is not connected is not an error; Riff
     * plays on the Windows default instead, and watches that.
     */
    private fun effectiveOutputId():String?=outputDeviceId?.takeIf{id->runCatching{endpointEnumerator().any{it.id==id}}.getOrDefault(false)}
    private val mixer = DesktopDualDeckMixer({deviceOutputFactory?.invoke(outputDeviceId)?:outputFactory?.invoke()?:effectiveOutputId().let{id->if(id==null)windowsDefaultFollowingOutput()else windowsPinnedOutput(id)}}, decoderFactory,
        onClockAnchor = emit, onTrackTransition = {emit(it);lookAheadNext()},
        onBufferingState = emit, onFault = emit, onPlaybackState = {emit(it);if(it.isPlaying)lookAheadNext()}, onNeedSource = emit, tempo = tempo, analysisDirectory=analysisDirectory,pitchProcessor=pitchProcessor,singDecoder={entry,decoder->singKeys[entry]?.let{ref->SingPcmDecoder(decoder,singStoreFor(singRoot,ref),singStoreId(ref),{singEnabled},{singRevision.get()})}?:decoder},songShapes=songShapes)
    private val visualizer=DesktopVisualizer(emit,{mixer.getTimelineEpoch()},mixer.visualizerTap)
    @Volatile private var lookedAhead:String?=null
    /** Once per next source: a look-ahead failing or being skipped never affects playback. */
    private fun lookAheadNext(){
        val next=runCatching{mixer.nextSource()}.getOrNull()?:return
        if(next==lookedAhead)return
        lookedAhead=next
        runCatching{lookAhead(next)}
    }
    fun execute(command: AudioCommand): AudioResult = try {
        var details: String? = null
        when (command) {
            is AudioCommand.SetSing -> configureSing(command)
            is AudioCommand.AcquireSingSource -> {val transfer=SingTransfer(singStaging,command.transfer);details=if(mixer.exportSingSource(command.entryId,transfer))"ready"else"loading"}
            is AudioCommand.SetVisualizer -> visualizer.configure(command)
            is AudioCommand.WatchOutput -> watch(command)
            is AudioCommand.MusicSessionUpdate -> {
                // Cancel and release prepared private decoders before acknowledging a credential change.
                if(musicSessions.update(command)){singKeys.clear();mixer.retireAccountSources()}
            }

            is AudioCommand.Handshake -> {
                require(command.clientBuild == AudioProtocol.BUILD_ID) { "Incompatible worker protocol" }
                details = AudioProtocol.BUILD_ID
            }
            is AudioCommand.LoadQueue -> {
                singKeys.keys.retainAll(command.trackIds.toSet())
                mixer.loadQueue(command.trackIds, command.startIndex, command.startPositionMs, command.secondaryPositionMs, command.crossfadeEnabled, command.repeatMode,command.incomingPresented)
                details = buildJsonObject { put("durationMs", mixer.getDurationMs());put("codec",mixer.getCodecName()) }.toString()
            }
            is AudioCommand.SetPlaying -> {
                mixer.setPlaying(command.isPlaying)
                details=playingDetails()
            }
            is AudioCommand.Seek -> {mixer.seek(command.positionMs, command.timelineEpoch);details=buildJsonObject{put("positionMs",mixer.getCurrentPositionMs())}.toString()}
            is AudioCommand.SetSleepTimer -> mixer.configureSleep(command.plan)
            is AudioCommand.SetVolume -> mixer.volume = command.volume
            is AudioCommand.SetCanonicalDSP -> {
                // AUDIO-13: the Riff+ controls travel with the equalizer, applied under a generation guard so an older
                // frame that arrives late cannot undo the newest settings.
                val generation=dspGeneration.incrementAndGet()
                mixer.configureCanonicalDsp(command.equalizer,command.boost,command.trim,command.normalize,
                    DesktopDspControls(
                        nightMode=NightModePreset.of(checkedNightModeKey(command.nightMode)),
                        vocalClarity=VocalClarityLevel.of(checkedVocalClarityKey(command.vocalClarity)),
                        spatialAudioEnabled=command.spatialAudioEnabled,
                        headphonesActive=command.headphonesActive,
                        singStemsActive=command.singStemsActive),
                    generation)
            }
            is AudioCommand.SeekToLive -> {
                // T9.1/T9.6: a live edge belongs to the producer (T9.6's live reader); a deck that is not live has no
                // edge to jump to. Answer cleanly with what the worker knows so the host never sees a protocol error.
                val sound=mixer.dspControls()
                details=buildJsonObject{put("live",mixer.isLive());put("applied",false);put("entryId",mixer.getCurrentTrackId());put("singStemsActive",sound.singStemsActive)}.toString()
            }
            is AudioCommand.PrepareSource -> {
                command.singReference?.let{singKeys[command.trackId]=checkedSingReference(it)!!}?:singKeys.remove(command.trackId)
                mixer.prepareSource(command.trackId,command.streamUrl,command.playbackRate,command.transitionHints,command.pitchSemitones)
            }
            is AudioCommand.PrepareSources -> {command.sources.forEach{source->source.singReference?.let{singKeys[source.entryId]=checkedSingReference(it)!!}?:singKeys.remove(source.entryId)}; mixer.prepareSources(command.sources)}
            is AudioCommand.SetEntryRate -> mixer.setEntryRate(command.entryId, command.rate,command.pitchSemitones)
            is AudioCommand.CancelPendingOperation -> mixer.cancelPendingOperation()
            // A look-ahead failing or being skipped never affects playback; the provider runs it on its own threads.
            is AudioCommand.LookAhead -> runCatching{warmLookup(command.source)}
            is AudioCommand.QueryDiagnostics -> {
                val policy=streamingPolicy.value;val selected=streamingPolicy.lastSelection
                val sound=mixer.dspControls()
                details=JsonObject(mixer.diagnostics()+mapOf("outputDeviceId" to (outputDeviceId?.let(::JsonPrimitive)?:JsonNull),"unmeteredQuality" to JsonPrimitive(policy.unmeteredQuality.key),
                    "meteredQuality" to JsonPrimitive(policy.meteredQuality.key),"dataSaver" to JsonPrimitive(policy.dataSaver),"streamCacheSizeBytes" to JsonPrimitive(policy.cacheSizeBytes),
                    // AUDIO-13: what the Float32 thread is actually obeying, not what the host asked for.
                    "nightMode" to JsonPrimitive(sound.nightMode.key),"vocalClarity" to JsonPrimitive(sound.vocalClarity.key),
                    "spatialAudioEnabled" to JsonPrimitive(sound.spatialAudioEnabled),"headphonesActive" to JsonPrimitive(sound.headphonesActive),
                    "singStemsActive" to JsonPrimitive(sound.singStemsActive),
                    // BOOT-05 / AUDIO-06 / AUDIO-21: worker start-up and queue health.
                    "workerReadyMs" to JsonPrimitive(workerReadyMs),"lastPlaybackFailure" to (lastFailure?.let(::JsonPrimitive)?:JsonNull),
                    "droppedEvents" to JsonPrimitive(droppedEvents?.get()?:0L),
                    "droppedCommands" to JsonPrimitive(mixer.droppedCommandCount()),
                    "lastRequestedQuality" to (selected?.quality?.name?.let(::JsonPrimitive)?:JsonNull),
                    "lastNetworkCostFlags" to (selected?.costFlags?.let(::JsonPrimitive)?:JsonNull),
                    "lastResolutionPurpose" to (selected?.let{JsonPrimitive(if(it.download)"download"else"stream")}?:JsonNull),
                    "startupTimings" to DesktopStartupTimings.json())).toString()
            }
            is AudioCommand.ProbeMedia -> {
                require(!command.source.startsWith("youtube:")){"Probe requires a local file"}
                decoderFactory.open(command.source).use{decoder->
                    val first=FloatArray(2048);check(decoder.read(first,1024)>0){"Audio has no frames"}
                    val bytes=decoder.artworkBytes
                    val art=bytes?.let{encoded->
                        require(encoded.size<=16*1024*1024)
                        val key=java.security.MessageDigest.getInstance("SHA-256").digest(encoded).joinToString(""){"%02x".format(it)}
                        val directory=java.io.File(DesktopPaths.root,"artwork-incoming").apply{mkdirs()}
                        val target=java.io.File(directory,"$key.encoded")
                        if(!target.exists()) {
                            val temporary=java.io.File(directory,"$key.${java.util.UUID.randomUUID()}.tmp")
                            try{temporary.writeBytes(encoded);java.nio.file.Files.move(temporary.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE)}finally{temporary.delete()}
                        }
                        target.path
                    }
                    details=buildJsonObject{put("durationMs",decoder.durationMs);put("codec",decoder.codecName);decoder.trackNumber?.let{put("trackNumber",it)};decoder.discNumber?.let{put("discNumber",it)};put("title",decoder.tags.getOrNull(0));put("artist",decoder.tags.getOrNull(1));put("album",decoder.tags.getOrNull(2));put("artworkFile",art)}.toString()
                }
            }
            is AudioCommand.Shutdown -> {
                // AUDIO-24: the bridge waits five seconds for a clean exit. Cancelling analysis first means the close
                // that follows does not sit behind a background pass, so WASAPI is released without destroyForcibly.
                mixer.cancelAnalysisWork()
                mixer.setPlaying(false)
            }
            // Protocol 2.8 commands exist on the wire before the engine applies them (PLAN.md Task 2.3).
            is AudioCommand.SetRepeatMode -> mixer.setRepeatMode(command.mode)
            is AudioCommand.ListOutputDevices -> {details=encodeAudioEndpoints(endpointEnumerator())}
            is AudioCommand.SetOutputDevice -> {
                val selected=checkedOutputDeviceId(command.endpointId)
                if(selected!=outputDeviceId){mixer.configureUnopenedOutput{outputDeviceId=selected};val policy=routePolicy;routePolicy=null;if(policy!=null)watch(policy)}
            }
            is AudioCommand.SetStreamingPolicy -> streamingPolicy.update(command.policy)
            is AudioCommand.SetSkipAllSilence -> mixer.configureSkipAllSilence(command.enabled)
            is AudioCommand.SetSkipEndSilence -> mixer.configureSkipEndSilence(command.enabled)
            is AudioCommand.SetBlend -> {checkedQueueCommand(command);mixer.configureBlend(command.mode,command.durationMs,command.enabled)}
            is AudioCommand.SetCrossfade -> mixer.setCrossfade(command.enabled,command.durationMs)
            is AudioCommand.PatchQueue -> {
                // PLAN.md Task 2.5. A stale revision succeeds without changing anything; "applied" says which happened.
                val applied=mixer.patchQueue(command.revision,command.entryIds,command.currentEntryId)
                if(applied)singKeys.keys.retainAll(command.entryIds.toSet())
                details=buildJsonObject{put("applied",applied);put("queueRevision",mixer.queueRevision())}.toString()
            }
            is AudioCommand.SelectEntry -> {
                // PLAN.md Task 2.8. A stale revision succeeds without changing anything; "applied" says which happened.
                val selection=mixer.selectEntry(command.revision,command.entryId,command.positionMs)
                details=buildJsonObject{put("applied",selection.applied);put("reusedNext",selection.reusedNext);put("queueRevision",mixer.queueRevision())}.toString()
            }
        }
        AudioResult(command.requestId, true, mixer.getTimelineEpoch(), details = details)
    } catch (t: Throwable) { failed(command,t) }
    @Volatile private var lastFailure:String?=null
    private fun failed(command: AudioCommand, t: Throwable): AudioResult {
        if(t is VirtualMachineError || t is ThreadDeath)throw t
        val causes=generateSequence<Throwable>(t){it.cause}.toList()
        val failure=causes.filterIsInstance<AudioOperationException>().firstOrNull()
        val cause=causes.last()
        // 28 December 2026: a song or station that sends no sound in time is its own fault, not the engine's. Riff closed
        // the whole engine for it, and every later song had to wait for a new one.
        val engineTimeout=cause is java.util.concurrent.TimeoutException&&causes.none{it is java.io.IOException}
        if(engineTimeout)mixer.signalTimeout()
        val refused=streamRefused(causes)
        val code=if(refused)STREAM_REFUSED else failure?.code?:if(engineTimeout)"ENGINE_TIMEOUT" else when(cause){is java.util.concurrent.TimeoutException->"SOURCE_IO_FAILED";is LinkageError->"NATIVE_DEPENDENCY_UNAVAILABLE";is java.io.IOException->"SOURCE_IO_FAILED";is InterruptedException->"CANCELLED";else->"AUDIO_COMMAND_REJECTED"}
        val message=if(refused)playbackFailureText(causes) else failure?.message?:playbackFailureText(causes)
        // Owner, 27 November 2026: "IllegalStateException: Check failed." reached the dock with nothing saying where.
        // A failure that is not one of our coded ones logs its type and code location only (no message: it may hold a URL).
        // Diagnostics says it too: a fixed code and YouTube's fixed reason, never a name or an address.
        if(refused||code!="CANCELLED"&&code!="AUDIO_COMMAND_REJECTED")lastFailure=if(refused)"YouTube refused the song" else code.lowercase().replace('_',' ')
        if(failure==null||refused||code=="SOURCE_IO_FAILED")
            System.err.println("RIFF_AUDIO_FAILURE command=${command.javaClass.simpleName} code=$code chain=${causes.joinToString(" > "){it.javaClass.simpleName}}${streamFailureDetail(causes)} at="+
                cause.stackTrace.take(14).joinToString(" < "){"${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"})
        return AudioResult(command.requestId,false,mixer.getTimelineEpoch(),message,
            buildJsonObject{put("errorCode",code);put("retryable",code in setOf("AUDIO_DEVICE_LOST","SOURCE_IO_FAILED"))}.toString())
    }
    private fun playingDetails():String=buildJsonObject{
                    // Read before the state below: every event at or under it is older than this answer (25 November 2026).
                    put("eventSequence",mixer.eventSequence())
                    put("isPlaying",mixer.isPlaying());put("positionMs",mixer.getCurrentPositionMs())
                    val anchor=mixer.checkpoint()
                    anchor?.presentation?.let{p->put("presentation",buildJsonObject{put("entryId",p.entryId);put("positionMs",p.positionMs);put("rate",p.playbackRate);put("cycle",p.cycle);put("startedAtFrame",p.startedAtFrame);put("secondary",p.secondary)})}
                    put("entryId",anchor?.currentEntryId);put("secondary",anchor?.secondaryEntryId);put("secondaryPositionMs",anchor?.secondaryPositionMs?:0)
    }.toString()
    /** Audit W3: the SetPlaying intent now, and its wait for sound as a separate step the worker runs off its reader. */
    fun beginSetPlaying(command: AudioCommand.SetPlaying): () -> AudioResult = try {
        val ack=mixer.requestPlaying(command.isPlaying)
        ({ try { mixer.finishPlaying(ack); AudioResult(command.requestId,true,mixer.getTimelineEpoch(),details=playingDetails()) } catch (t: Throwable) { failed(command,t) } })
    } catch (t: Throwable) { val result=failed(command,t); ({ result }) }

    // A monitor that will not stop must not keep the mixer and sessions open (audit revision, 30 November 2026).
    @Synchronized override fun close() {if(closed)return;closed=true;try{runCatching{routeMonitor?.close()};routeMonitor=null}finally{try{visualizer.close();mixer.close()}finally{musicSessions.close()}}}
}

/**
 * 28 December 2026: YouTube itself said no to every client (a song not for this country, or "Sign in to confirm you're not
 * a bot" on a busy or shared address). Asking three more times, some sixty requests each, only makes that worse, so
 * this is not among [RECOVERABLE_STREAM_FAULTS]; Play asks again.
 */
internal const val STREAM_REFUSED = "STREAM_REFUSED"
internal const val YOUTUBE_REFUSED = "YouTube will not play this right now. Try again later. If a VPN is on, it can be the cause."
internal const val STATION_ENDED = "This station is not live right now."
/** YouTube answered and there is no station to hear: refused for now, or off air. Its message is what people read. */
internal class StationUnavailable(message: String) : java.io.IOException(message)
internal fun streamRefused(causes: List<Throwable>): Boolean =
    causes.any { it is StationUnavailable } || causes.filterIsInstance<com.metrolist.innertubex.extraction.StreamResolveException>().firstOrNull()
        ?.let { it.reason != com.metrolist.innertubex.extraction.StreamResolveException.Reason.NETWORK && it.reason != com.metrolist.innertubex.extraction.StreamResolveException.Reason.UNKNOWN } == true

/** What people read when a song does not start: plain words, never a class name (28 December 2026). The log keeps the rest. */
internal fun playbackFailureText(causes: List<Throwable>): String {
    val cause = causes.last()
    causes.firstOrNull { it is StationUnavailable }?.let { return it.message.orEmpty() }
    return when {
        causes.any { it is com.metrolist.innertubex.extraction.StreamResolveException } -> YOUTUBE_REFUSED
        cause is java.util.concurrent.TimeoutException -> "This took too long to start. Press Play to try again."
        cause is IllegalArgumentException || cause is IllegalStateException -> cause.message.orEmpty().take(160).takeIf { it.isNotBlank() && it != "Check failed." && it != "Failed requirement." } ?: "This could not be played. Press Play to try again."
        else -> "This could not be played. Press Play to try again."
    }
}

/**
 * Owner, 11 December 2026 (songs stopped playing): a stream lookup that failed says why: its reason (a fixed list) and,
 * per client tried, its name and outcome. Never a message or an address.
 */
internal fun streamFailureDetail(causes: List<Throwable>): String {
    val failure = causes.filterIsInstance<com.metrolist.innertubex.extraction.StreamResolveException>().firstOrNull() ?: return ""
    val attempts = failure.diagnostics?.attempts.orEmpty().joinToString(",") { attempt ->
        "${attempt.clientName}:${attempt.outcome.filter { it.isLetterOrDigit() || it == '_' || it == ' ' }.take(40)}"
    }
    return " reason=${failure.reason} authPage=${failure.diagnostics?.usedAuthenticatedWatchPage} attempts=[$attempts]"
}

