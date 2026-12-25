package com.musicglass.desktop

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*
import com.musicglass.desktop.audio.DesktopDspControls
import com.musicglass.desktop.automix.*

/** PLAN.md Task 2.7: frames (5 ms at 48 kHz) over which an aborted blend ramps both decks to their new levels. */
private const val ABORT_FRAMES=240
/** Audit O4: how long the idle mixer waits for a command before it looks at its state again. */
private const val IDLE_WAIT_MS=250L
/** PLAN.md Task 2.12: a speed change crossfades the old deck into the new one over 20 ms. */
private const val RATE_SWAP_FRAMES=960
/** AUDIO-21: 100 ms attempts a worker completion may make before it is counted as dropped. */
private const val WORKER_COMMAND_ATTEMPTS=3

/**
 * AUDIO-17: one frame of the plain crossfade. Both gains are computed once and both channels use the same values, so
 * the channels cannot drift apart by a per-channel trigonometric rounding difference.
 */
internal fun mixPlainCrossfadeFrame(target:FloatArray,offset:Int,incoming:FloatArray?,incomingOffset:Int,hasIncoming:Boolean,progress:Double){
    val gainOut=cos(progress*PI/2)
    val gainIn=sin(progress*PI/2)
    val inL=if(hasIncoming&&incoming!=null)incoming[incomingOffset] else 0f
    val inR=if(hasIncoming&&incoming!=null)incoming[incomingOffset+1] else 0f
    target[offset]=(target[offset]*gainOut+inL*gainIn).toFloat()
    target[offset+1]=(target[offset+1]*gainOut+inR*gainIn).toFloat()
}

/**
 * The seek bar's loaded layer, in content milliseconds: the whole duration once the bytes are all here (a local file
 * or a complete download), the fetched share of a stream, and nothing for a live stream or when a value is unknown.
 * An estimate from byte counts, assuming a constant bitrate, which is enough for a bar.
 */
internal fun loadedLayerMs(durationMs:Long,sourceKind:String,loadedBytes:Long?,totalBytes:Long?):Long? {
    if(sourceKind=="live"||durationMs<=0)return null
    if(sourceKind=="local")return durationMs
    if(loadedBytes==null||totalBytes==null||totalBytes<=0)return null
    return (durationMs.toDouble()*loadedBytes/totalBytes).toLong().coerceIn(0,durationMs)
}

/** Two actual decoder decks, Float32 DSP and native output. No generated-source fallback. */
internal class DesktopDualDeckMixer(
    private val outputFactory: () -> PcmOutput = { WasapiPcmOutput() },
    private val decoderFactory: PcmDecoderFactory = PcmDecoderFactory { FfmpegPcmDecoder(it) },
    val onClockAnchor: (AudioEvent.ClockAnchor) -> Unit = {},
    val onTrackTransition: (AudioEvent.TrackTransition) -> Unit = {},
    val onBufferingState: (AudioEvent.BufferingState) -> Unit = {},
    val onFault: (AudioEvent.Fault) -> Unit = {},
    val onPlaybackState: (AudioEvent.PlaybackStateChanged) -> Unit = {},
    val onNeedSource: (AudioEvent.NeedSource) -> Unit = {},
    private val analysisDirectory:java.io.File=java.io.File(DesktopPaths.root,"automix"),
    /** PLAN.md Task 2.12 test seam: production tempo is native SoundTouch ([TempoDecoder]). */
    private val tempo: (PcmDecoder, Float) -> PcmDecoder = { decoder, rate -> TempoDecoder(decoder, rate) },
    private val silenceCachedDecoderFactory:(CachedTailByteSource)->PcmDecoder={FfmpegPcmDecoder(it)},
    private val pitchProcessor:(PcmDecoder,Float,Int)->PcmDecoder={decoder,rate,steps->if(steps==0)tempo(decoder,rate)else TempoDecoder(decoder,rate,steps)},
    private val singDecoder:(String,PcmDecoder)->PcmDecoder={_,decoder->decoder},
    private val blendAnalysisFactory:(java.io.File)->DesktopAutomixAnalysis={DesktopAutomixAnalysis(it)},
    /** The full player's song shapes (owner, 19 November): measured in the background once a song has loaded. */
    private val songShapes:com.musicglass.desktop.automix.SongShapeRecorder?=null
) : AutoCloseable {
    val visualizerTap=DesktopVisualizerTap()
    private var skipAllSilence=false
    private val allSilenceQuiet=BooleanArray(1024)
    private val allSilenceSpans=MixerSpanRing(8192)
    private var allSilenceInput=0L
    private val allSilence=AllSilenceProcessor(SilenceOutput(::writeSilenceOutput))
    fun configureSkipAllSilence(enabled:Boolean)=control{
        if(skipAllSilence!=enabled){
            if(skipAllSilence)allSilence.finish()
            allSilenceSpans.clear();allSilenceInput=0;allSilence.reset();skipAllSilence=enabled
        }
    }
    private fun resetAllSilence(){allSilence.reset();allSilenceInput=0;allSilenceSpans.clear()}
    /** Map retained ranges to both original content clocks; hardware/heard frames count only retained PCM. */
    private fun writeSilenceOutput(pcm:FloatArray,offset:Int,frames:Int,inputFrame:Long){
        val out=checkNotNull(output)
        var source=inputFrame;var sent=0
        while(sent<frames){
            allSilenceSpans.discardBefore(source)
            val original=checkNotNull(allSilenceSpans.firstOrNull())
            check(source in original.start until original.end)
            val count=minOf(frames-sent,(original.end-source).toInt())
            val prior=spans.lastOrNull()
            fun began(id:String,cycle:Long):Long=when{
                prior?.id==id&&prior.cycle==cycle->prior.primaryStartedFrame
                prior?.secondaryId==id&&prior.cycle+1==cycle->prior.secondaryStartedFrame
                else->rendered
            }
            val delta=source-original.start
            val primaryStart=began(original.id,original.cycle)
            val secondaryStart=original.secondaryId?.let{began(it,original.cycle+1)}?:rendered
            spans.discardBefore(out.presentedFrames())
            spans.addLast(rendered,rendered+count,original.id,original.sourceFrame+delta*original.rateUnits/100,
                original.secondaryId,original.secondaryStart+delta*original.secondaryRateUnits/100,original.cycle,
                original.sleepGeneration,original.sleepRemaining,original.rateUnits,original.secondaryRateUnits,
                primaryStart,secondaryStart,original.secondaryPresented,
                if(original.secondaryUntilFrame==Long.MAX_VALUE)Long.MAX_VALUE else rendered+(original.secondaryUntilFrame-source).coerceIn(0,count.toLong()))
            var acceptedFrames=0
            while(acceptedFrames<count&&running){
                val accepted=out.write(pcm,offset+sent+acceptedFrames,count-acceptedFrames)
                if(accepted==0)Thread.sleep(1)else{visualizerTap.feed(pcm,offset+sent+acceptedFrames,accepted);acceptedFrames+=accepted}
            }
            rendered+=count;sent+=count;source+=count
            if(!outputActive&&rendered-out.presentedFrames()>=4800)startOutput()
        }
    }
    private val dsp = FloatDesktopDsp()
    private var canonicalDsp=false
    private var normalizationEnabled=false
    private var primaryEq=CanonicalFloatEqualizer()
    private var secondaryEq=CanonicalFloatEqualizer()
    private val sequence = AtomicLong()
    private val epoch = AtomicLong(1)
    private val commands = ArrayBlockingQueue<() -> Unit>(64)
    private val ownedDeckGuard=Any()
    private val ownedDecks=linkedSetOf<BufferedAudioDeck>()
    private data class Parameters(val rate:Float=1f,val pitch:Int=0)
    private val sourceParameters=java.util.concurrent.ConcurrentHashMap<String,Parameters>()
    private val deckPitches=java.util.Collections.synchronizedMap(java.util.WeakHashMap<BufferedAudioDeck,Int>())
    /** The rate each deck was opened at. A deck's own `playbackRate` reads 1 until its decoder has opened. */
    private val deckRates=java.util.Collections.synchronizedMap(java.util.WeakHashMap<BufferedAudioDeck,Float>())
    private fun rateOf(deck:BufferedAudioDeck)=deckRates[deck]?:deck.playbackRate
    private fun deck(entry:String,input:AnalysisFileLease?=null,originalKind:String?=null,loudness:Double?=null):BufferedAudioDeck=synchronized(ownedDeckGuard){
        check(running){"Audio engine closed before decoder creation"}
        val parameters=sourceParameters[entry]?:Parameters()
        val rate=parameters.rate;val pitch=parameters.pitch
        val retained=input?.retain()
        val deck=try{BufferedAudioDeck(retained?.file?.path?:sources[entry]?:entry,PcmDecoderFactory{path->
            val raw=decoderFactory.open(path)
            // Real decoder metadata can fill an absent file tag; never derive album order from queue position.
            if(raw.trackNumber!=null)transitionHints.computeIfPresent(entry){_,facts->if(facts.trackNumber==null)facts.copy(trackNumber=raw.trackNumber)else facts}
            val opened=try{if((transitionHints[entry]?:TransitionHints()).isMusic)singDecoder(entry,raw)else raw}catch(error:Throwable){raw.close();throw error}
            val decoded=if(retained==null)opened else object:PcmDecoder by opened{
                override val sourceKind=originalKind?:opened.sourceKind
                override val loudnessDb=loudness
                override fun retainAnalysisInput()=retained.retain()
            }
            playbackDecoder(decoded,rate,pitch,(transitionHints[entry]?:TransitionHints()).isMusic,pitchProcessor)
        }){deck->try{retained?.close()}finally{synchronized(ownedDeckGuard){ownedDecks.remove(deck)}}}}catch(error:Throwable){retained?.close();throw error}
        ownedDecks.add(deck);if(deck.isTerminated)ownedDecks.remove(deck)
        songShapes?.watch(deck,sources[entry]?:entry)
        deckRates[deck]=rate;deckPitches[deck]=pitch
        deck
    }
    private val defaultTransitionHints=TransitionHints()
    private val transitionHints=java.util.concurrent.ConcurrentHashMap<String,TransitionHints>()
    private var blendMode=BlendMode.Crossfade
    private var blendRevision=0L
    private val analysisGuard=Any()
    @Volatile private var blendAnalysis:DesktopAutomixAnalysis?=null
    private data class PreparedBlend(
        val outgoing: BufferedAudioDeck,
        val incoming: BufferedAudioDeck,
        val renderer: DesktopTransitionRenderer,
        val kind: TransitionKind,
        val songStructureUsed: Boolean = false,
        val beatsKind: String = "none",
    )
    private var preparedBlend:PreparedBlend?=null
    private val planMemo=PlanMemo()
    private var gaplessSameAlbumSkip=false
    private var lastAutomixPlanLine="none"
    private var lastCrossfadeTimingLine="none"
    private var lastBlendStartedAtMs=0L
    private var lastBlendSeekToSoundMs:Long?=null
    @Volatile private var sparseSeekDeck:BufferedAudioDeck?=null
    private var primaryPresentedAtFrame=0L
    private var incomingPresentedAtFrame=-1L
    private var blendStarted=false
    private var blendReason="CROSSFADE"
    @Volatile private var silenceAnalysis:SilenceTailAnalysis?=null
    private var skipEndSilence=false
    private val silenceMeter=FloatSilenceMeter()
    private var silenceDeck:BufferedAudioDeck?=null
    private var silenceTailEndMs=-1L
    private var silenceSoughtToMs:Long?=null
    private var silenceSkipPending=false
    private var silenceSkipNoted=false
    private var silenceSkipCount=0L
    private var lastSilenceSkip="none"
    private var activePlainEndMs=-1L
    /** Configuration owner creates directories/executors; the render thread only resets primitives and submits work. */
    fun configureSkipEndSilence(enabled:Boolean){
        if(enabled)synchronized(analysisGuard){check(running);if(silenceAnalysis==null)silenceAnalysis=SilenceTailAnalysis(java.io.File(analysisDirectory,"silence"),decoderFactory,cachedDecoderFactory=silenceCachedDecoderFactory)}
        control{
            if(skipEndSilence==enabled)return@control
            skipEndSilence=enabled;silenceMeter.reset();silenceSkipPending=false
            silenceAnalysis?.cancel();silenceDeck=null;silenceTailEndMs=-1
            if(!blendStarted){invalidateBlend();analysePair()}
        }
    }
    private fun silenceAllowed(a:BufferedAudioDeck):Boolean{
        val hints=deckAEntry?.let{transitionHints[it]}?:defaultTransitionHints
        return skipEndSilence&&repeatMode!=RepeatMode.One&&sleep.mode==SleepMode.Off&&window.hasNext(repeatMode)&&
            hints.isMusic&&!hints.classical&&a.knownDurationMs>0&&a.sourceKind!="live"
    }
    private fun resetSilence(soughtToMs:Long?=null){
        silenceMeter.reset();silenceSoughtToMs=soughtToMs;silenceSkipPending=false;silenceSkipNoted=false
        if(silenceDeck!==deckA){silenceAnalysis?.cancel();silenceDeck=null;silenceTailEndMs=-1}
    }
    private fun analyseSilence(){
        val a=deckA?:return;val owner=silenceAnalysis?:return
        if(!silenceAllowed(a)){owner.cancel();silenceDeck=null;silenceTailEndMs=-1;return}
        if(blendStarted||silenceDeck===a)return
        silenceDeck=a;silenceTailEndMs=-1
        owner.prepare(a){end->postWorkerCommand({
            if(running&&skipEndSilence&&deckA===a&&!blendStarted){
                silenceTailEndMs=end.coerceAtMost(a.knownDurationMs)
                // Unstarted fallback timing may use this end; a sounding blend is never changed.
                invalidateBlend();analysePair()
            }
        })}
    }
    /** Primitive sentinels keep final-silence eligibility and timing allocation-free on every render block. */
    private fun effectiveSilenceEnd(a:BufferedAudioDeck):Long{
        if(!silenceAllowed(a))return -1
        val end=silenceTailEndMs
        if(end<0)return -1
        return if(shouldSkipEndSilence(true,0,end,a.knownDurationMs,true,true,false,false,silenceSoughtToMs,end))end else -1
    }
    /** Model/session creation and directory IO are deliberately outside the audio producer. */
    fun configureBlend(mode:BlendMode,durationMs:Int=6000,enabled:Boolean?=null){
        require(durationMs in 1000..12000)
        if(mode!=BlendMode.Crossfade&&enabled!=false)synchronized(analysisGuard){check(running);if(blendAnalysis==null)blendAnalysis=blendAnalysisFactory(analysisDirectory)}
        control{
            // A started transition keeps its mode, immutable plan and length.
            if(blendStarted){pendingBlendMode=mode;pendingCrossfade=(enabled?:pendingCrossfade?.first?:isCrossfadeEnabled) to durationMs}
            else {
                blendMode=mode;pendingBlendMode=null;pendingCrossfade=null;crossfadeDurationMs=durationMs
                if(enabled!=null)isCrossfadeEnabled=enabled
                invalidateBlend();analysePair()
            }
        }
    }
    private fun invalidateBlend(){
        activePlainEndMs=-1;blendRevision++;blendAnalysis?.cancel();preparedBlend=null;blendStarted=false;gaplessSameAlbumSkip=false;incomingPresentedAtFrame=-1;blendReason=if(blendMode==BlendMode.Crossfade)"CROSSFADE"else"ANALYSIS_PENDING"
        primaryEq.blendShelves(0f,0f);primaryEq.blendSweep(0f);secondaryEq.blendShelves(0f,0f);secondaryEq.blendSweep(0f)
    }
    private fun pairIsMusic():Boolean=!transitionSkips(deckAEntry?.let{transitionHints[it]}?:defaultTransitionHints)&&
        !transitionSkips(deckBEntry?.let{transitionHints[it]}?:defaultTransitionHints)&&deckA?.sourceKind!="live"&&deckB?.sourceKind!="live"
    private fun blendPolicyAllowed()=isCrossfadeEnabled&&!gaplessSameAlbumSkip&&repeatMode!=RepeatMode.One&&sleep.mode==SleepMode.Off&&window.hasNext(repeatMode)&&pairIsMusic()
    private fun smartEligible(a:BufferedAudioDeck,b:BufferedAudioDeck):Boolean{
        val first=deckAEntry?.let{transitionHints[it]}?:defaultTransitionHints
        val second=deckBEntry?.let{transitionHints[it]}?:defaultTransitionHints
        return blendMode!=BlendMode.Crossfade&&a.playbackRate==1f&&b.playbackRate==1f&&first.isMusic&&second.isMusic&&!first.classical&&!second.classical&&
            !albumInOrder(first.album,first.trackNumber,second.album,second.trackNumber)
    }
    private fun analysePair(){
        analyseSilence()
        val a=deckA?:return;val b=deckB?:return;val owner=blendAnalysis?:return
        if(!blendPolicyAllowed()||!smartEligible(a,b))return
        val revision=blendRevision;val mode=blendMode;val incomingId=deckBEntry?:return
        val first=deckAEntry?.let{transitionHints[it]}?:defaultTransitionHints
        val second=deckBEntry?.let{transitionHints[it]}?:defaultTransitionHints
        val normalize=normalizationEnabled
        val boost=dsp.gain.coerceAtLeast(1f)
        owner.prepare(a,b,mode){analysed->
            owner.noteTempos(analysed,first.tempoKey,second.tempoKey)
            // Decoder tags can become available after the asynchronous deck was created.
            if(!smartEligible(a,b))return@prepare
            // Automix plan 1.11: continuous same-album tracks play gapless without a blend.
            if(sameAlbum(first.album,second.album)&&gaplessJoin(analysed.outgoing.envelope,analysed.incoming.envelope,oneAlbum=true)){
                postWorkerCommand({
                    if(running&&revision==blendRevision&&deckA===a&&deckB===b&&!blendStarted){
                        gaplessSameAlbumSkip=true;preparedBlend=null;blendReason="GAPLESS_SAME_ALBUM"
                    }
                })
                return@prepare
            }
            val gainA=normalizationGain(normalize,a.loudnessDb);val gainB=normalizationGain(normalize,b.loudnessDb)
            val outVocals=first.vocals.takeIf{it.isNotEmpty()};val inVocals=second.vocals.takeIf{it.isNotEmpty()}
            val outGainDb=(20*log10(gainA));val inGainDb=(20*log10(gainB))
            val memoKey=listOf(analysed.outgoing.envelope,analysed.incoming.envelope,mode,outVocals,inVocals,outGainDb,inGainDb,analysed.outgoingSong,analysed.incomingSong)
            val plan=planMemo.plan(memoKey){
                planSmartTransition(
                    analysed.outgoing.envelope,analysed.incoming.envelope,onBeat=mode==BlendMode.Automix,
                    outgoingVocals=outVocals,incomingVocals=inVocals,
                    outgoingGainDb=outGainDb,incomingGainDb=inGainDb,
                    shelved=true,outgoingSong=analysed.outgoingSong,incomingSong=analysed.incomingSong,
                )
            }?:return@prepare
            val songUsed=analysed.outgoingSong!=null||analysed.incomingSong!=null
            val beatsKind=if(analysed.outgoing.kind==BeatAnalysisKind.Model&&analysed.incoming.kind==BeatAnalysisKind.Model)"model"else if(mode==BlendMode.Automix)"light"else "none"
            val planLog=automixPlanLine(plan,tail="ready",head=if(analysed.incoming.partial)"partial"else"ready",beats=beatsKind,song=songUsed,deck=true)
            val renderer=DesktopTransitionRenderer(plan,true,boost=boost)
            val input=analysed.incomingInput
            if(input!=null){
                val replacement=deck(incomingId,input,b.sourceKind,b.loudnessDb)
                var transferred=false
                try{
                    replacement.durationMs
                    if(plan.incomingStartMs>0)check(replacement.seekTo(plan.incomingStartMs*48)==plan.incomingStartMs*48)
                    // AUDIO-21: a bounded post returns whether the closure owns `replacement`; if not, the finally closes it.
                    val offered=postWorkerCommand({
                        val canAdopt=a.contentFrame+4800<renderer.startFrame||adoptLatePlan(plan,a.contentFrame/48,a.knownDurationMs)
                        if(running&&revision==blendRevision&&deckA===a&&deckB===b&&!blendStarted&&canAdopt){
                            deckB=replacement;b.close();secondaryEq.blendShelves(0f,0f);secondaryEq.blendSweep(0f);secondaryEq.reset()
                            preparedBlend=PreparedBlend(a,replacement,renderer,if(plan.echo!=null)TransitionKind.Echo else if(plan.onBeat)TransitionKind.BeatAligned else TransitionKind.Smart,songUsed,beatsKind)
                            blendReason=if(analysed.outgoing.kind==BeatAnalysisKind.Model&&analysed.incoming.kind==BeatAnalysisKind.Model)"MODEL_PLAN"else"LIGHT_PLAN"
                            lastAutomixPlanLine=planLog
                        }else replacement.close()
                    });transferred=offered
                }finally{if(!transferred)replacement.close()}
            }else{
                // Analysis used strict acquired snapshots. Only playback owns this seek; no analysis reads use B.
                postWorkerCommand({
                    val canAdopt=a.contentFrame+4800<renderer.startFrame||adoptLatePlan(plan,a.contentFrame/48,a.knownDurationMs)
                    if(running&&revision==blendRevision&&deckA===a&&deckB===b&&!blendStarted&&canAdopt){
                        if(plan.incomingStartMs==0L){
                            preparedBlend=PreparedBlend(a,b,renderer,if(plan.onBeat)TransitionKind.BeatAligned else if(plan.echo!=null)TransitionKind.Echo else TransitionKind.Smart,songUsed,beatsKind);blendReason="ACQUIRED_CACHE_PLAN";lastAutomixPlanLine=planLog
                        }else{
                            // Keep B out of the render path while its worker seeks. Late plans restore the ordinary start.
                            sparseSeekDeck=b
                            rateSwaps.execute{
                                var usable=false
                                try{usable=b.seekTo(plan.incomingStartMs*48)==plan.incomingStartMs*48}catch(_:Exception){}
                                postWorkerCommand({
                                    if(sparseSeekDeck===b){
                                        if(deckB!==b||b.isTerminated)sparseSeekDeck=null
                                        else if(usable&&revision==blendRevision&&deckA===a&&deckB===b&&!blendStarted&&a.contentFrame+4800<renderer.startFrame){
                                            preparedBlend=PreparedBlend(a,b,renderer,if(plan.onBeat)TransitionKind.BeatAligned else if(plan.echo!=null)TransitionKind.Echo else TransitionKind.Smart,songUsed,beatsKind);blendReason="ACQUIRED_CACHE_PLAN";lastAutomixPlanLine=planLog;sparseSeekDeck=null
                                        }else{
                                            rateSwaps.execute{runCatching{b.seekTo(0)};postWorkerCommand({if(sparseSeekDeck===b)sparseSeekDeck=null})}
                                        }
                                    }
                                })
                            }
                        }
                    }
                })
            }
        }
    }
    /** Worker completions cannot be dropped while a deck is excluded from rendering; a full queue is counted instead. */
    private val droppedWorkerCommands=AtomicLong()
    /**
     * AUDIO-21: a bounded retry for a completion produced off the mixer thread (Automix analysis, gapless plan, sparse
     * seek, rate swap). Before, a full queue was discarded silently (`commands.offer`); now it is counted so
     * `QueryDiagnostics` exposes it and a stuck mixer is visible instead of invisible. Returns whether the action was
     * queued; a caller that hands a resource to the closure must close it when this is false.
     */
    internal fun postWorkerCommand(action:()->Unit):Boolean{
        var attempts=0
        while(running&&attempts<WORKER_COMMAND_ATTEMPTS){
            try{if(commands.offer(action,100,TimeUnit.MILLISECONDS))return true}
            catch(_:InterruptedException){Thread.currentThread().interrupt();return false}
            attempts++
        }
        if(running)droppedWorkerCommands.incrementAndGet()
        return false
    }
    /** AUDIO-21: how many off-thread completions never reached the mixer. */
    internal fun droppedCommandCount():Long=droppedWorkerCommands.get()
    /** AUDIO-13: the Riff+ output controls the Float32 thread is actually obeying. */
    internal fun dspControls():DesktopDspControls=dsp.appliedControls
    /** The incoming deck; null when nothing is prepared next. Used by diagnostics and the AUDIO-09 short-read test. */
    internal fun secondaryDeck():BufferedAudioDeck?=deckB
    /**
     * AUDIO-24: the worker is shutting down. Analysis is cancelled here, on the reader thread, so the mixer's close
     * does not have to wait for a background pass before it can release the device.
     */
    internal fun cancelAnalysisWork(){synchronized(analysisGuard){blendAnalysis?.cancel();silenceAnalysis?.cancel()}}
    private fun selectedBlend(a:BufferedAudioDeck,b:BufferedAudioDeck,endMs:Long=a.knownDurationMs):PreparedBlend?{
        preparedBlend?.takeIf{it.outgoing===a&&it.incoming===b}?.let{return it}
        if(!smartEligible(a,b)||a.knownDurationMs<=0)return null
        val end=endMs;val start=(end-SMART_FALLBACK_BLEND_MS).coerceAtLeast(0)
        if(end<=start)return null
        return PreparedBlend(a,b,DesktopTransitionRenderer(SmartPlan(start,end,0),true),TransitionKind.Smart).also{
            preparedBlend=it;blendReason="ANALYSIS_NOT_READY_SMART_TIMING"
        }
    }
    private val sources = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var running = true
    @Volatile private var playing = false
    @Volatile private var currentPosition = 0L
    @Volatile private var currentId: String? = null
    @Volatile var volume = .8f
        set(value) { require(value.isFinite() && value in 0f..1f); field = value }
    @Volatile var isCrossfadeEnabled = false
    var crossfadeDurationMs = 2000
    @Volatile private var output: PcmOutput? = null
    /**
     * AUDIO-03: a device opened on the caller's thread for the next Play. It is installed (and given Windows'
     * scheduling registration) on the mixer thread by [requestPlaying]; it is not rendering and holds no frames.
     */
    @Volatile private var pendingOutput: PcmOutput? = null
    private val outputOpenGuard=Any()
    private var producerScheduling:AutoCloseable?=null
    @Volatile private var outputActive=false
    /** Mixer thread. A select is opening a different entry: the old one stays silent and unrendered until it is installed. */
    private var selectHold=false
    @Volatile private var buffering=false
    @Volatile private var deckA: BufferedAudioDeck? = null
    @Volatile private var deckB: BufferedAudioDeck? = null
    private var primaryMixGain=1.0
    private var recoveryGain=1.0
    private var recoveryStep=0.0
    private var recoveryFrames=0
    private fun resetTransitionGain(){primaryMixGain=1.0;secondaryMixGain=0.0;recoveryGain=1.0;recoveryFrames=0;fadeSuppressed=false;invalidateBlend();resetSilence()}
    // PLAN.md Task 2.7: the incoming deck of an aborted blend fades out over ABORT_FRAMES instead of being cut.
    private var secondaryMixGain=0.0
    private var fadingOut:BufferedAudioDeck?=null
    private var fadingOutEntry:String?=null
    private var fadeOutEq=CanonicalFloatEqualizer()
    private var fadeOutGain=0.0
    private var fadeOutStep=0.0
    private var fadeOutFrames=0
    /** After an aborted blend no new fade starts on the same outgoing track: a new next would enter part-way up. */
    private var fadeSuppressed=false
    private fun dropFadeOut(){fadingOut?.close();fadingOut=null;fadingOutEntry=null;fadeOutFrames=0;fadeOutGain=0.0;fadeOutEq.reset()}
    /**
     * PLAN.md Task 2.7: the entry that is fading in was removed. Like [rejectNext] without its fault: the outgoing
     * level ramps back to full and the incoming one down to silence, both over [ABORT_FRAMES], so neither jumps.
     * The outgoing track then plays to its end and hands over without a fade.
     */
    private fun abortBlend(reason:String){
        val incoming=deckB?:return
        if(primaryMixGain<1.0){recoveryGain=primaryMixGain;recoveryFrames=ABORT_FRAMES;recoveryStep=(1.0-recoveryGain)/ABORT_FRAMES}
        dropFadeOut()
        fadingOut=incoming;fadingOutEntry=deckBEntry;primaryPresentedAtFrame=rendered;fadeOutGain=secondaryMixGain;fadeOutFrames=ABORT_FRAMES;fadeOutStep=fadeOutGain/ABORT_FRAMES
        val eq=secondaryEq;secondaryEq=fadeOutEq;fadeOutEq=eq;secondaryEq.reset()
        invalidateBlend();deckB=null;deckBEntry=null;secondaryMixGain=0.0;fadeSuppressed=true;blendReason=reason
    }
    /** A speculative next source cannot tear down valid current playback. Stop at its boundary; do not silently skip. */
    private fun rejectNext(next:BufferedAudioDeck){
        if(deckB!==next)return
        if(primaryMixGain<1.0){recoveryGain=primaryMixGain;recoveryFrames=240;recoveryStep=(1.0-recoveryGain)/240}
        val rejected=deckBEntry
        primaryPresentedAtFrame=rendered;invalidateBlend();applyPendingSettings();applyPendingPatch();deckB=null;deckBEntry=null;next.close();secondaryEq.reset()
        // A stored patch or repeat change may have moved on from the failed entry; open what now follows. Never retry it here.
        if(window.next(repeatMode)!=rejected&&replaceNext())analysePair()
        onFault(AudioEvent.Fault(sequence.incrementAndGet(),epoch.get(),"NEXT_TRACK_UNAVAILABLE","The next track is unavailable. The current track will finish; choose another track to continue.",true))
    }
    private fun seekSecondary(frame:Long){
        val next=deckB?:return
        try{next.seekTo(frame)}catch(error:Exception){control{rejectNext(next)}}
    }

    /** PLAN.md Task 2.5: the host's queue, as last loaded or patched. Mixer thread writes; other threads only read. */
    @Volatile private var window=QueueWindow()
    private val queue:List<String> get()=window.entries
    private val queueIndex:Int get()=window.index
    /** The entry each deck plays. Decks are matched to the queue by entry, never by position, so a patch can move them. */
    @Volatile private var deckAEntry:String?=null
    @Volatile private var deckBEntry:String?=null
    private class QueuePatch(val revision:Long,val ids:List<String>,val current:String)
    /** A patch that arrived while a transition was mixing; applied at handoff, like the stored settings. */
    private var pendingPatch:QueuePatch?=null
    private var sleep=SleepPlan()
    private var sleepGeneration=0L
    private var cycle=0L
    private var anchorCycle=0L
    private var sleepDraining=false
    fun configureSleep(plan:SleepPlan)=control{
        val previousBlocking=sleep.mode!=SleepMode.Off
        val next=plan.restored(System.currentTimeMillis())
        val aborted=next.mode!=SleepMode.Off&&blendStarted
        if(aborted)abortBlend("SLEEP_ACTIVE")
        sleep=next
        if(aborted)replaceNext() // Keep the ordinary next entry after dropping the consumed overlap deck.
        sleepGeneration++;sleepDraining=false;silenceMeter.reset();silenceSkipPending=false
        if(next.mode!=SleepMode.Off||previousBlocking){
            if(!blendStarted){invalidateBlend();analysePair()}
            if(next.mode!=SleepMode.Off)blendReason="SLEEP_ACTIVE"
        }else analyseSilence()
        emitClockAnchor()
    }

    private var repeatMode = RepeatMode.Off
    private fun nextIndex(): Int? = window.nextIndex(repeatMode)
    /** Startup plan Phase 5: the source the queue plays after the current entry, for a look-ahead; null when none. */
    fun nextSource(): String? = nextIndex()?.let { window.entries.getOrNull(it) }?.takeIf { it != window.current }?.let { sources[it] }
    // Started plan parameters stay immutable; repeat-one/sleep can cancel an ineligible overlap smoothly.
    private var pendingRepeat:RepeatMode?=null
    private var pendingCrossfade:Pair<Boolean,Int>?=null
    private var pendingBlendMode:BlendMode?=null
    /** Mixer thread only. Applies stored settings once no transition is mixing (handoff, seek, rejected next). */
    private fun applyPendingSettings(){
        pendingRepeat?.let{repeatMode=it};pendingRepeat=null
        pendingBlendMode?.let{blendMode=it};pendingBlendMode=null
        pendingCrossfade?.let{(enabled,duration)->isCrossfadeEnabled=enabled;crossfadeDurationMs=duration};pendingCrossfade=null
    }
    /**
     * PLAN.md Task 2.4: change crossfade without reloading. Outside a transition it applies at once and drops any
     * prepared blend plan; during one it is stored and applied at handoff.
     */
    fun setCrossfade(enabled:Boolean,durationMs:Int=2000){
        require(durationMs in 1000..12000)
        control{
            if(blendStarted)pendingCrossfade=enabled to durationMs
            else{
                pendingCrossfade=null
                if(enabled!=isCrossfadeEnabled||durationMs!=crossfadeDurationMs){isCrossfadeEnabled=enabled;crossfadeDurationMs=durationMs;invalidateBlend();analysePair()}
            }
        }
    }
    /**
     * PLAN.md Task 2.4: change repeat without reloading. If the next entry stays the same, only the mode changes; if
     * it changes, the next deck is replaced (see [replaceNext]). During a transition modes other than One wait
     * for handoff; One smoothly cancels the overlap to satisfy Android eligibility. Task 2.5 replaced Task 2.4's open-off-thread-then-retry step: opening a deck never blocks.
     */
    fun setRepeatMode(mode:RepeatMode)=control{
        if(blendStarted&&mode!=RepeatMode.One){pendingRepeat=mode;return@control}
        if(blendStarted)abortBlend("REPEAT_ONE")
        pendingRepeat=null;repeatMode=mode
        replaceNext();invalidateBlend();analysePair()
    }
    /**
     * PLAN.md Task 2.5: apply a host queue edit around the audio that is playing. Nothing is reset, paused or
     * reloaded. Returns false for a revision that is not newer than the last one (stale, ignored).
     *
     * The playing entry stays the playing entry whatever [current] says: if it is still in [ids], the window is
     * placed on it (the host may not have seen the last handoff yet); if it was removed, it plays to its end and the
     * queue goes on after [current]. Removing the playing entry outright is `SelectEntry` (Task 2.8).
     *
     * While a transition is mixing, its plan is immutable: the patch is stored and applied at handoff, the newest
     * revision winning. Removing the entry that is fading in is Task 2.7.
     */
    fun patchQueue(revision:Long,ids:List<String>,current:String):Boolean{
        require(revision>=0&&ids.isNotEmpty()&&current in ids){"A queue patch needs a non-negative revision and must contain its current entry"}
        val patch=QueuePatch(revision,ids.toList(),current)
        return control{
            if(revision<=maxOf(window.revision,pendingPatch?.revision?:-1))return@control false
            check(deckA!=null){"No queue is loaded; send LoadQueue first"}
            if(blendStarted){
                if(deckBEntry!=null&&deckBEntry !in patch.ids){
                    // PLAN.md Task 2.7: the incoming entry was removed mid-blend. Abort it, then apply the patch now.
                    abortBlend("NEXT_REMOVED");applyPendingSettings();pendingPatch=null;window=patched(patch);replaceNext()
                }else pendingPatch=patch
                return@control true
            }
            pendingPatch=null;window=patched(patch)
            if(replaceNext())analysePair()
            true
        }
    }
    fun queueRevision()=window.revision
    /** What [selectEntry] did: false if its revision was stale, and whether it reused the prepared next deck. */
    data class Selection(val applied:Boolean,val reusedNext:Boolean)
    private sealed interface SelectStep{
        data class Done(val selection:Selection):SelectStep
        data object Open:SelectStep
    }
    /**
     * PLAN.md Task 2.8: play [id] from [positionMs] now (Next, Previous, a pick). [id] must be in the queue.
     *
     * If [id] is the prepared next deck, still at its start, it is swapped in at once. Otherwise its deck is opened on
     * the calling thread (the worker's long-operation thread) while the old audio keeps playing, and swapped in when
     * it is ready. Either way the swap starts a new timeline epoch, resets the output so nothing old is heard after it,
     * and ramps the new audio in over [ABORT_FRAMES]. Play or pause is unchanged. A jump is not a track transition, so
     * no `TrackTransition` is sent, as with a reload.
     *
     * A revision older than the queue's is stale (ignored, applied=false). An equal one is accepted: a select moves
     * the current entry within the same list. A newer select or reload supersedes one that is still opening.
     */
    fun selectEntry(revision:Long,id:String,positionMs:Long=0):Selection{
        require(revision>=0&&id.isNotBlank()&&positionMs in 0..86_400_000)
        val operation=operationGeneration.incrementAndGet()
        val step=control<SelectStep>{
            if(revision<maxOf(window.revision,pendingPatch?.revision?:-1))return@control SelectStep.Done(Selection(false,false))
            check(deckA!=null){"No queue is loaded; send LoadQueue first"}
            settleForSelect()
            check(id in window.entries){"The selected entry is not in the queue"}
            val prepared=deckB
            if(id==deckBEntry&&positionMs==0L&&prepared!=null&&prepared.contentFrame==0L){
                installSelected(prepared,id,revision);SelectStep.Done(Selection(true,true))
            }else{
                // Owner, 9 December 2026: a new pick silences the song playing at once, instead of letting it play on
                // while the new one's source is fetched and opened. The output pauses (its buffer is kept, so a select
                // that fails or is superseded resumes it cleanly); installSelected drops it.
                if(playing&&id!=deckAEntry){selectHold=true;output?.setPlaying(false);outputActive=false}
                SelectStep.Open
            }
        }
        if(step is SelectStep.Done)return step.selection
        var installed=false
        try{
            awaitSource(id,operation)
            val opened=deck(id)
            try{
                opened.durationMs
                if(positionMs>0&&!isLiveEntry(id))opened.seekTo(positionMs*48)
                return control{
                    check(operation==operationGeneration.get()){"Select was superseded"}
                    if(revision<window.revision)return@control Selection(false,false)
                    settleForSelect()
                    check(id in window.entries){"The selected entry left the queue while it was opening"}
                    installSelected(opened,id,revision);installed=true
                    Selection(true,false)
                }
            }finally{if(!installed)opened.close()}
        }finally{
            // A failed or stale select lets the old song play on; a newer select keeps its own hold.
            if(!installed)runCatching{control{if(operation==operationGeneration.get())selectHold=false}}
        }
    }
    /** Mixer thread. A select ends any transition: stored settings and the stored patch apply first. */
    private fun settleForSelect(){
        if(blendStarted||pendingPatch!=null){invalidateBlend();applyPendingSettings();applyPendingPatch()}
    }
    /** Mixer thread. Makes [selected] the playing deck of [id]; see [selectEntry]. */
    private fun installSelected(selected:BufferedAudioDeck,id:String,revision:Long){
        selectHold=false
        output?.setPlaying(false);outputActive=false;output?.reset();dropFadeOut()
        if(deckB===selected){deckB=null;deckBEntry=null;val oldEq=primaryEq;primaryEq=secondaryEq;secondaryEq=oldEq}
        deckA?.close();deckA=selected;deckAEntry=id
        window=window.selected(id,revision)
        rendered=0;primaryPresentedAtFrame=0;spans.clear();resetAllSilence();cycle++;anchorTrack=id;anchorCycle=cycle;sleepDraining=false
        currentId=id;currentPosition=selected.contentFrame/48
        epoch.incrementAndGet();dsp.reset();primaryEq.reset();secondaryEq.reset();resetTransitionGain();silenceSoughtToMs=currentPosition.takeIf{it>0}
        transitionUnderruns=output?.underrunFrames()?:0;starvedSinceTransition=false
        // The new audio starts from silence: ramp it in rather than start at full level.
        recoveryGain=0.0;recoveryFrames=ABORT_FRAMES;recoveryStep=1.0/ABORT_FRAMES
        replaceNext();analysePair();emitClockAnchor()
    }
    /** Mixer thread. The window after [patch], kept on the entry that is actually playing. */
    private fun patched(patch:QueuePatch):QueueWindow=window.applied(patch.ids,deckAEntry?.takeIf{it in patch.ids}?:patch.current,patch.revision)
    /** Mixer thread. Applies a patch stored during a transition, once nothing is mixing. */
    private fun applyPendingPatch(){val patch=pendingPatch?:return;pendingPatch=null;window=patched(patch)}
    /**
     * Mixer thread. Makes deckB the entry that follows the playing one. If it already is, nothing happens (false).
     * Otherwise any prepared blend is dropped and the old next deck closed. The new deck is created here: creating
     * one never blocks, because its decoder opens on the deck's own thread. If that decoder is still opening when the
     * current track ends, the handoff happens anyway and the engine buffers until the first frames arrive.
     */
    private fun replaceNext():Boolean{
        val want=if(sleepDraining)null else window.next(repeatMode)
        if(want==deckBEntry){if(want==null)awaitingSource=null;return false}
        // Still waiting for the same entry's source: nothing to change.
        if(deckB==null&&want!=null&&want==awaitingSource&&!hasSource(want))return false
        invalidateBlend();deckB?.close();deckB=null;deckBEntry=null;secondaryEq.reset();awaitingSource=null
        if(want!=null){
            if(hasSource(want)){deckB=deck(want);deckBEntry=want}
            else{awaitingSource=want;requestSource(want)}
        }
        return true
    }
    // --- PLAN.md Task 2.12: a new speed for an entry, without a reload ---
    private val rateGeneration=java.util.concurrent.atomic.AtomicLong()
    /** The newest call per entry: a call supersedes an unfinished one for the same entry only. */
    private val rateGenerations=java.util.concurrent.ConcurrentHashMap<String,Long>()
    private fun rateCurrent(id:String,generation:Long)=rateGenerations[id]==generation
    private val rateSwaps=java.util.concurrent.Executors.newSingleThreadExecutor{r->Thread(r,"RiffRateSwap").apply{isDaemon=true}}
    private val rateScratch=FloatArray(2048)
    private enum class RateSwap{Swapped,Wait,Late,Abandon}
    /**
     * [id] plays at [rate] from now on. Returns at once; a newer call for the same entry supersedes an unfinished one.
     *
     * The next deck, if it is [id] and not fading in, reopens at the new rate. The playing deck, if it is [id], is
     * replaced off the mixer thread: a new deck opens a little ahead of the playing position, the mixer swaps it in
     * when the old deck reaches that point, drops the frames it has overshot, and crossfades over
     * [RATE_SWAP_FRAMES]. The content position therefore carries on across the swap, the epoch and the output are
     * unchanged, and spans (so clock anchors) carry the new rate from the swap frame. During a started blend the
     * rate waits for the entry's next open. Near the end of the track (the last second) the old speed finishes it.
     */
    fun setEntryRate(id:String,rate:Float,pitchSemitones:Int=0){
        require(id.isNotBlank());val checked=checkedPlaybackRate(rate);val pitch=checkedPitchSteps(pitchSemitones)
        val generation=rateGeneration.incrementAndGet();rateGenerations[id]=generation
        val current=control{
            sourceParameters[id]=Parameters(checked,pitch)
            val next=deckB
            if(deckBEntry==id&&!blendStarted&&next!=null&&(rateOf(next)!=checked||deckPitches[next]!=pitch)){deckBEntry=null;if(replaceNext())analysePair()}
            deckA?.takeIf{deckAEntry==id&&!blendStarted&&(rateOf(it)!=checked||deckPitches[it]!=pitch)}
        }
        if(current!=null)rateSwaps.execute{try{swapRate(id,current,checked,generation)}catch(_:Exception){}}
    }
    /** [rateSwaps] thread. See [setEntryRate]. A seek during the wait retries from the new position. */
    private fun swapRate(id:String,old:BufferedAudioDeck,rate:Float,generation:Long){
        val units=kotlin.math.round(rate*100).toLong()
        val oldUnits=kotlin.math.round(rateOf(old)*100).toLong()
        for(attempt in 1..5){
            if(!rateCurrent(id,generation)||!running)return
            // Ahead by about attempt x 250 ms of playback: roughly what an open and a seek take.
            val lead=if(playing&&!buffering)12_000L*attempt*oldUnits/100 else 0L
            val start=old.contentFrame+lead
            val length=old.knownDurationMs*48
            if(length>0&&start>=length-48_000)return
            val replacement=deck(id)
            var installed=false
            try{
                replacement.durationMs
                replacement.seekTo(start)
                val deadline=System.nanoTime()+3_000_000_000L
                while(System.nanoTime()<deadline){
                    if(!rateCurrent(id,generation))return
                    when(control{installRate(id,old,replacement,start,units)}){
                        RateSwap.Swapped->{installed=true;return}
                        RateSwap.Abandon->return
                        RateSwap.Late->break
                        RateSwap.Wait->Thread.sleep(1)
                    }
                }
            }finally{if(!installed)replacement.close()}
        }
    }
    /** Mixer thread. Swaps [replacement] (positioned at [start]) in for [old] once [old] has reached [start]. */
    private fun installRate(id:String,old:BufferedAudioDeck,replacement:BufferedAudioDeck,start:Long,units:Long):RateSwap{
        if(deckA!==old||deckAEntry!=id||blendStarted)return RateSwap.Abandon
        val at=old.contentFrame
        if(at<start)return if(playing&&!buffering)RateSwap.Wait else RateSwap.Late
        // The old deck went past [start]: drop the same stretch of content from the new one.
        var skip=((at-start)*100/units).toInt()
        if(skip>replacement.availableFrames)return RateSwap.Late
        while(skip>0){val got=replacement.readInto(rateScratch,minOf(skip,1024));if(got<=0)return RateSwap.Late;skip-=got}
        dropFadeOut()
        if(playing){
            fadingOut=old;fadingOutEntry=deckAEntry;fadeOutGain=1.0;fadeOutFrames=RATE_SWAP_FRAMES;fadeOutStep=1.0/RATE_SWAP_FRAMES
            val eq=primaryEq;primaryEq=fadeOutEq;fadeOutEq=eq;primaryEq.reset()
        }else old.close()
        deckA=replacement;resetSilence(silenceSoughtToMs)
        recoveryGain=0.0;recoveryFrames=RATE_SWAP_FRAMES;recoveryStep=1.0/RATE_SWAP_FRAMES
        invalidateBlend();analysePair();emitClockAnchor()
        return RateSwap.Swapped
    }
    // --- PLAN.md Task 2.10: lazy sources ---
    /**
     * Set by the first `PrepareSources` batch. From then on an entry without a source is asked for (`NeedSource`)
     * instead of being opened as a path. Before it, an entry id with no source is its own path, as it always was:
     * tests and acceptance tools load files that way.
     */
    @Volatile private var lazySources=false
    /** The next entry whose source was asked for; the engine buffers at the boundary until it arrives. */
    @Volatile private var awaitingSource:String?=null
    /** Entries already asked for, so each is asked once until its source arrives or the queue is reloaded. */
    private val requestedSources=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun hasSource(id:String)=!lazySources||sources.containsKey(id)
    private fun requestSource(id:String){if(requestedSources.add(id))onNeedSource(AudioEvent.NeedSource(sequence.incrementAndGet(),epoch.get(),id))}
    /** Caller thread (load and select). Asks for [id]'s source and waits for it, unless [operation] is superseded. */
    private fun awaitSource(id:String,operation:Long){
        if(hasSource(id))return
        requestSource(id)
        val deadline=System.nanoTime()+30_000_000_000
        while(!hasSource(id)){
            check(operation==operationGeneration.get()){"Audio operation was superseded while waiting for a source"}
            if(System.nanoTime()>deadline){requestedSources.remove(id);throw java.io.IOException("SOURCE_UNAVAILABLE: the host did not provide a source for entry $id")}
            Thread.sleep(5)
        }
    }
    /** PLAN.md Task 2.10: several sources at once; turns lazy sources on. A source the engine was waiting for opens now. */
    fun prepareSources(prepared:List<PreparedSource>){
        lazySources=true
        prepared.forEach{prepareSource(it.entryId,it.streamUrl,it.playbackRate,it.transitionHints,it.pitchSemitones)}
    }
    private val operationGeneration=AtomicLong()
    private val playbackIntent=AtomicLong()
    private var decodedFrames=0L
    private var decodedPeak=0f
    @Volatile private var privateSourcesSeen=false
    fun retireAccountSources(){ if(privateSourcesSeen) {cancelPendingOperation();loadQueue(emptyList())} }
    fun cancelPendingOperation(){operationGeneration.incrementAndGet();setPlaying(false);sources.keys.retainAll(queue.toSet());sourceParameters.keys.retainAll(queue.toSet());transitionHints.keys.retainAll(queue.toSet())}
    fun diagnostics()=control{kotlinx.serialization.json.buildJsonObject{
        put("primarySourceKind",kotlinx.serialization.json.JsonPrimitive(deckA?.sourceKind?:"none"));audioFormatFacts(deckAEntry,deckA).forEach{(key,value)->put(key,value)}
put("primarySeekPath",kotlinx.serialization.json.JsonPrimitive(deckA?.seekPath?:"none"));put("secondarySourceKind",kotlinx.serialization.json.JsonPrimitive(deckB?.sourceKind?:"none"))
        val firstFacts=deckAEntry?.let{transitionHints[it]}?:defaultTransitionHints
        val nextFacts=deckBEntry?.let{transitionHints[it]}?:defaultTransitionHints
        put("primaryTrackNumber",firstFacts.trackNumber?.let{kotlinx.serialization.json.JsonPrimitive(it)}?:kotlinx.serialization.json.JsonNull)
        put("secondaryTrackNumber",nextFacts.trackNumber?.let{kotlinx.serialization.json.JsonPrimitive(it)}?:kotlinx.serialization.json.JsonNull)
        put("albumInOrder",kotlinx.serialization.json.JsonPrimitive(albumInOrder(firstFacts.album,firstFacts.trackNumber,nextFacts.album,nextFacts.trackNumber)))
        put("primaryVocalSpans",kotlinx.serialization.json.JsonPrimitive(deckAEntry?.let{transitionHints[it]?.vocals?.size}?:0));put("primaryIsMusic",kotlinx.serialization.json.JsonPrimitive((deckAEntry?.let{transitionHints[it]}?:defaultTransitionHints).isMusic))
        put("normalizationEnabled",kotlinx.serialization.json.JsonPrimitive(normalizationEnabled));put("primaryLoudnessDb",deckA?.loudnessDb?.let{kotlinx.serialization.json.JsonPrimitive(it)}?:kotlinx.serialization.json.JsonNull);put("primaryNormalizationGain",kotlinx.serialization.json.JsonPrimitive(normalizationGain(normalizationEnabled,deckA?.loudnessDb)));put("secondaryNormalizationGain",kotlinx.serialization.json.JsonPrimitive(normalizationGain(normalizationEnabled,deckB?.loudnessDb)))
        put("pitchSemitones",kotlinx.serialization.json.JsonPrimitive(deckA?.pitchSemitones?:0));put("secondaryPitchSemitones",kotlinx.serialization.json.JsonPrimitive(deckB?.pitchSemitones?:0))
        put("skipAllSilence",kotlinx.serialization.json.JsonPrimitive(skipAllSilence));put("allSilencePendingFrames",kotlinx.serialization.json.JsonPrimitive(allSilence.pendingFrames));put("allSilenceSkippedFrames",kotlinx.serialization.json.JsonPrimitive(allSilence.skippedFrames));put("tempoHandles",kotlinx.serialization.json.JsonPrimitive((if(NativeAudioState.loaded)NativeAudio.tempoHandleCount()else 0)));put("playbackRate",kotlinx.serialization.json.JsonPrimitive(deckA?.playbackRate?:1f))
        put("skipEndSilence",kotlinx.serialization.json.JsonPrimitive(skipEndSilence));put("silenceAnalysis",kotlinx.serialization.json.JsonPrimitive(silenceAnalysis?.state?:"IDLE"));put("silenceAudibleEndMs",if(silenceTailEndMs>=0)kotlinx.serialization.json.JsonPrimitive(silenceTailEndMs)else kotlinx.serialization.json.JsonNull);put("silenceQuietMs",kotlinx.serialization.json.JsonPrimitive(silenceMeter.quietMs));put("silenceSkipCount",kotlinx.serialization.json.JsonPrimitive(silenceSkipCount));put("lastSilenceSkip",kotlinx.serialization.json.JsonPrimitive(lastSilenceSkip))
        val activePlan=preparedBlend?.renderer?.plan
        val trimLow=activePlan?.trimDb?.minOrNull()
        put("blendEnabled",kotlinx.serialization.json.JsonPrimitive(isCrossfadeEnabled));put("blendLengthMs",kotlinx.serialization.json.JsonPrimitive(crossfadeDurationMs));put("blendClockMs",kotlinx.serialization.json.JsonPrimitive(blendClockMs(activePlan?.blendMs?:crossfadeDurationMs.toLong(),deckA?.playbackRate?:1f)));put("blendMode",kotlinx.serialization.json.JsonPrimitive(blendMode.wire));put("blendReason",kotlinx.serialization.json.JsonPrimitive(blendReason));put("blendStarted",kotlinx.serialization.json.JsonPrimitive(blendStarted));put("blendSeekPending",kotlinx.serialization.json.JsonPrimitive(sparseSeekDeck===deckB&&deckB!=null));put("blendKind",kotlinx.serialization.json.JsonPrimitive(preparedBlend?.kind?.name?:"Plain"));put("blendOnBeat",kotlinx.serialization.json.JsonPrimitive(activePlan?.onBeat==true));put("blendAnalysis",kotlinx.serialization.json.JsonPrimitive(blendAnalysis?.state.toString()));put("blendStartMs",kotlinx.serialization.json.JsonPrimitive(activePlan?.startMs?:-1));put("blendEndMs",kotlinx.serialization.json.JsonPrimitive(activePlan?.endMs?:-1));put("blendIncomingStartMs",kotlinx.serialization.json.JsonPrimitive(activePlan?.incomingStartMs?:-1))
        // Automix plan 0.1 / 1.9 / 4.2: phone-identical diagnostic keys for single-output deck mix.
        put("blend_ms",kotlinx.serialization.json.JsonPrimitive(activePlan?.blendMs?:crossfadeDurationMs.toLong()))
        put("trim_low_db",trimLow?.let{kotlinx.serialization.json.JsonPrimitive(it)}?:kotlinx.serialization.json.JsonNull)
        put("why",kotlinx.serialization.json.JsonPrimitive(activePlan?.why?.ifEmpty{null}?:blendReason))
        put("beats",kotlinx.serialization.json.JsonPrimitive(preparedBlend?.beatsKind?:"none"))
        put("song",kotlinx.serialization.json.JsonPrimitive(preparedBlend?.songStructureUsed==true))
        put("deck",kotlinx.serialization.json.JsonPrimitive(1))
        put("late_frames",kotlinx.serialization.json.JsonPrimitive(preparedBlend?.renderer?.lateFrames?:0L))
        put("missing_frames",kotlinx.serialization.json.JsonPrimitive(preparedBlend?.renderer?.missingFrames?:0L))
        put("lead_in_us",kotlinx.serialization.json.JsonPrimitive(preparedBlend?.renderer?.lanes?.outgoing?.leadInUs?:0L))
        put("automix_plan",kotlinx.serialization.json.JsonPrimitive(lastAutomixPlanLine))
        put("crossfade_timing",kotlinx.serialization.json.JsonPrimitive(lastCrossfadeTimingLine))
        put("dspGain",kotlinx.serialization.json.JsonPrimitive(dsp.gain));put("canonicalEqualizer",kotlinx.serialization.json.JsonPrimitive(canonicalDsp));put("equalizerMode",kotlinx.serialization.json.JsonPrimitive(primaryEq.configuration.mode.key));put("equalizerEnabled",kotlinx.serialization.json.JsonPrimitive(primaryEq.configuration.enabled))
        val scheduling=output?.schedulingTelemetry()?:LongArray(8)
        put("producerMmcss",kotlinx.serialization.json.JsonPrimitive(output?.producerSchedulingActive==true))
        listOf("maxProducerGapUs","maxRenderGapUs","firstUnderrunUs","underrunProducerGapUs","underrunPaddingFrames","endpointBufferFrames","endpointPaddingFrames","nativeQueuedFrames").forEachIndexed{index,key->put(key,kotlinx.serialization.json.JsonPrimitive(scheduling.getOrElse(index){0}))}
        put("renderedFrames",kotlinx.serialization.json.JsonPrimitive(rendered));put("presentedFrames",kotlinx.serialization.json.JsonPrimitive(output?.presentedFrames()?:0));put("underrunFrames",kotlinx.serialization.json.JsonPrimitive(output?.underrunFrames()?:0));put("decodedFrames",kotlinx.serialization.json.JsonPrimitive(decodedFrames));put("decodedPeak",kotlinx.serialization.json.JsonPrimitive(decodedPeak));put("nativeDecoders",kotlinx.serialization.json.JsonPrimitive((if(NativeAudioState.loaded)NativeAudio.handleCounts()[0]else 0)));put("nativeSinks",kotlinx.serialization.json.JsonPrimitive((if(NativeAudioState.loaded)NativeAudio.handleCounts()[1]else 0)));put("nativeBackendLoaded",kotlinx.serialization.json.JsonPrimitive(NativeAudioState.loaded));put("processHandles",if(NativeAudioState.loaded)kotlinx.serialization.json.JsonPrimitive(NativeAudio.processHandleCount())else kotlinx.serialization.json.JsonNull);put("heapBytes",kotlinx.serialization.json.JsonPrimitive(java.lang.management.ManagementFactory.getMemoryMXBean().heapMemoryUsage.used))
    }}
    private var rendered = 0L
    private var anchorTrack: String? = null
    private var transitionUnderruns=0L
    private var starvedSinceTransition=false
    @Volatile private var latestAnchor:AudioEvent.ClockAnchor?=null
    /** Metadata lane only. Complete already-acquired bytes; never fills a cache hole. */
    fun exportSingSource(entryId:String,transfer:SingTransfer):Boolean{
        val selected=deckA?.takeIf{deckAEntry==entryId}?:deckB?.takeIf{deckBEntry==entryId}?:return false
        var kept=false
        try{
            transfer.begin();val input=selected.analysisInput(transfer.snapshot)?:return false
            input.use{transfer.copyFrom(it.file)};transfer.current()
            if(!(deckA===selected&&deckAEntry==entryId)&&!(deckB===selected&&deckBEntry==entryId))return false
            kept=true;return true
        }finally{if(!kept)transfer.release()}
    }
    fun checkpoint()=latestAnchor
    /** Device configuration is applied on the producer owner before it can create a sink. */
    fun configureUnopenedOutput(update:()->Unit)=control{
        check(output==null){"Output changes require a checkpointed worker restart"}
        // AUDIO-03: a device opened for a Play that has not installed it yet is not rendering; drop it for the choice.
        synchronized(outputOpenGuard){pendingOutput?.let{created->pendingOutput=null;runCatching{created.close()}}}
        update()
    }
    /**
     * AUDIO-03: opens the device on the caller's thread, never on the mixer's queue, and keeps it for the next
     * [requestPlaying] action. Windows' MMCSS registration stays on the mixer thread because it renders.
     */
    private fun openOutputForPlayback():PcmOutput=synchronized(outputOpenGuard){
        output?.let{return it}
        pendingOutput?.let{return it}
        return outputFactory().also{pendingOutput=it}
    }
    private val spans=MixerSpanRing()
    private var startAck: CompletableFuture<Unit>? = null
    private val thread = Thread({ loop() }, "RiffFloatMixer").apply { isDaemon = true; start() }
    private fun <T> control(action: () -> T): T {
        check(running) { "Audio engine closed" }
        val done = CompletableFuture<T>()
        check(commands.offer({ try { done.complete(action()) } catch (t: Exception) { done.completeExceptionally(t) } }, 2, TimeUnit.SECONDS)) { "Audio command queue full" }
        // A command that arrives as the mixer closes is never run: say so, instead of waiting out the 35 seconds for it.
        val until = System.nanoTime() + 35_000_000_000
        while (true) {
            try { return done.get(200, TimeUnit.MILLISECONDS) }
            catch (waiting: java.util.concurrent.TimeoutException) {
                if (!thread.isAlive && !done.isDone) error("Audio engine closed")
                if (System.nanoTime() > until) throw waiting
            }
        }
    }
    private fun open(entry: String): BufferedAudioDeck {
        val deck=deck(entry)
        try {deck.durationMs;return deck} catch(t:Throwable){deck.close();throw t}
    }
    fun prepareSource(trackId:String,streamUrl:String,rate:Float=1f,hints:TransitionHints=TransitionHints(),pitchSemitones:Int=0){
        require(trackId.isNotBlank()&&streamUrl.isNotBlank());sourceParameters[trackId]=Parameters(checkedPlaybackRate(rate),checkedPitchSteps(pitchSemitones))
        val checked=checkedTransitionHints(hints);var priorHints:TransitionHints?=null
        val facts=checkNotNull(transitionHints.compute(trackId){_,previousFacts->
            priorHints=previousFacts
            checked.copy(trackNumber=checked.trackNumber?:previousFacts?.trackNumber)
        })
        if(streamUrl.startsWith("riff-music:"))privateSourcesSeen=true
        val previous=sources.put(trackId,streamUrl)
        requestedSources.remove(trackId)
        // PLAN.md Task 2.10: the engine was waiting for this one as its next entry.
        if(awaitingSource==trackId&&running)control{if(awaitingSource==trackId&&replaceNext())analysePair()}
        // PLAN.md Task 2.11: the next entry's source changed after its deck opened. Reopen it, unless it is already
        // fading in (a blend that started keeps the audio it started with).
        else if(previous!=null&&previous!=streamUrl&&running)control{if(deckBEntry==trackId&&!blendStarted){deckBEntry=null;if(replaceNext())analysePair()}}
        else if(priorHints!=null&&priorHints!=facts&&running)control{
            if(trackId==deckAEntry||trackId==deckBEntry){
                if(blendStarted&&!pairIsMusic()){abortBlend("SOURCE_INELIGIBLE");replaceNext();blendReason="SOURCE_INELIGIBLE"}
                else if(!blendStarted){invalidateBlend();analysePair()}
            }
        }
    }
    fun loadQueue(trackIds: List<String>, startIndex: Int = 0, startPositionMs: Long = 0, secondaryPositionMs: Long = 0, crossfade: Boolean = false, repeat: RepeatMode = RepeatMode.Off, incomingPresented:Boolean=false) {
        require(startPositionMs in 0..86_400_000 && secondaryPositionMs in 0..86_400_000)
        require(trackIds.size <= 5000 && (trackIds.isEmpty() || startIndex in trackIds.indices))
        // Owner's bug round, 10 December 2026: a restored live station starts at its edge. Seeking its live reader to the
        // saved position waited out the engine's 30 s timeout (ENGINE_TIMEOUT in seekTo) and restarted the worker.
        val startAt = if (trackIds.getOrNull(startIndex)?.let(::isLiveEntry) == true) 0L else startPositionMs
        val operation=operationGeneration.get()
        trackIds.getOrNull(startIndex)?.let{awaitSource(it,operation)}
        val a = trackIds.getOrNull(startIndex)?.let(::open)
        try {
            if (startAt > 0) a?.seekTo(startAt * 48)
            control {
                check(operation==operationGeneration.get()){"Audio queue operation was superseded"}
                startAck?.complete(Unit);startAck=null
                playing = false; output?.setPlaying(false);outputActive=false; output?.reset();dropFadeOut()
                deckA?.close(); deckB?.close(); deckA = a; deckB = null;deckAEntry=trackIds.getOrNull(startIndex);deckBEntry=null;resetLoadedLayer()
                sources.keys.retainAll(trackIds.toSet());sourceParameters.keys.retainAll(trackIds.toSet());transitionHints.keys.retainAll(trackIds.toSet())
                privateSourcesSeen=sources.values.any{it.startsWith("riff-music:")}
                applyPendingSettings();window=window.loaded(trackIds,startIndex);pendingPatch=null;awaitingSource=null;requestedSources.clear();cycle=0;anchorCycle=0;sleepDraining=false; repeatMode=repeat;pendingRepeat=null;pendingCrossfade=null; rendered = 0;primaryPresentedAtFrame=0; spans.clear();resetAllSilence()
                currentId = trackIds.getOrNull(startIndex); anchorTrack = currentId; currentPosition = startAt
                epoch.incrementAndGet(); dsp.reset();primaryEq.reset();secondaryEq.reset();resetTransitionGain();transitionUnderruns=output?.underrunFrames()?:0;starvedSinceTransition=false;silenceSoughtToMs=startAt.takeIf{it>0}
            }
            isCrossfadeEnabled = crossfade
            prepareNext()
            if (secondaryPositionMs > 0 || incomingPresented) {seekSecondary(secondaryPositionMs * 48);control{incomingPresentedAtFrame=0}}
            isCrossfadeEnabled = crossfade
            control{analyseSilence();emitClockAnchor()}
        } catch (t: Exception) { a?.close(); throw t }
    }
    private fun prepareNext() = control { if(replaceNext())analysePair() }
    fun setPlaying(value: Boolean) = finishPlaying(requestPlaying(value))
    /** The last event sequence number used; a play answer carries it so the host can drop events older than the answer. */
    fun eventSequence(): Long = sequence.get()
    /**
     * Audit W3 (22 November 2026): applies the intent at once and returns the wait for sound separately, so the worker can
     * read a Pause while a Play still waits. A newer intent retires the earlier wait instead of queueing behind it.
     */
    fun requestPlaying(value: Boolean): CompletableFuture<Unit> {
        playbackIntent.incrementAndGet()
        val ack=CompletableFuture<Unit>()
        // AUDIO-03: opening a Windows device takes 2-10 s. It happens here, on the caller's thread (the worker's ordered
        // play-intent thread), before the state action is posted, so the mixer keeps serving SetVolume, Pause and a seek.
        if(value&&output==null&&deckA!=null)openOutputForPlayback()
        fun applyIntent(rewindAtEnd:Boolean):Boolean=control {
            startAck?.complete(Unit);startAck=null
            // A restored or fully drained last track has no frames with which to start the output.
            if(value&&rewindAtEnd&&!playing&&deckA?.exhausted==true&&deckB==null&&awaitingSource==null&&
                rendered<=(output?.presentedFrames()?:0L))return@control false
            if(value) {
                if(sleep.mode==SleepMode.Deadline&&System.currentTimeMillis()>=sleep.deadlineMs){sleep=SleepPlan()}
                check(deckA!=null){"No playable track is loaded"}
                if(output==null){
                    // AUDIO-03: the pre-opened device (if any) is installed here; the guard keeps a concurrent Play's
                    // pre-open from opening a second sink or being overwritten unseen.
                    val created=synchronized(outputOpenGuard){
                        val value=output?:pendingOutput?:outputFactory().also{pendingOutput=it}
                        if(pendingOutput===value)pendingOutput=null
                        value
                    }
                    // Windows ties the scheduling registration to the thread that renders, so it stays on this one.
                    try{producerScheduling=created.acquireProducerScheduling();output=created}catch(error:Throwable){created.close();throw error}
                }
            }
            playing=value
            if(!value) { output?.setPlaying(false);outputActive=false;buffering=false;onBufferingState(AudioEvent.BufferingState(sequence.incrementAndGet(),epoch.get(),false,bufferedValue()));emitClockAnchor();ack.complete(Unit) }
            // Already sounding (a seek or load restarted the output first): nothing will start it again, so answer now.
            // Waiting here blocked the host's state thread for the full 30 s (found by LazySourceHostTest, Task 2.10).
            else if(outputActive)ack.complete(Unit)
            // A select is opening the next song: it starts the output itself once that song is installed.
            else if(selectHold)ack.complete(Unit)
            else {
                startAck=ack
                if(rendered>(output?.presentedFrames()?:0))startOutput()
            }
            true
        }
        if(!applyIntent(rewindAtEnd=true)){
            seek(0)
            applyIntent(rewindAtEnd=false)
        }
        return ack
    }
    fun finishPlaying(ack: CompletableFuture<Unit>) {
        try {
            ack.get(30, TimeUnit.SECONDS)
        } catch (timeout: java.util.concurrent.TimeoutException) {
            // If the mixer thread still answers a control probe, it is alive and only the stream stalled;
            // pause cleanly and throw a retryable I/O failure rather than killing the healthy mixer.
            val alive = running && runCatching {
                control {
                    if (startAck === ack) {
                        startAck = null
                        playing = false
                        output?.setPlaying(false)
                        outputActive = false
                        buffering = false
                        onBufferingState(AudioEvent.BufferingState(sequence.incrementAndGet(), epoch.get(), false, bufferedValue()))
                        emitClockAnchor()
                    }
                }
                true
            }.getOrDefault(false)
            if (alive) throw AudioStartTimeoutException()
            throw timeout
        }
        onPlaybackState(AudioEvent.PlaybackStateChanged(sequence.incrementAndGet(),epoch.get(),isPlaying(),currentId,currentPosition))
    }
    private fun startOutput() {
        if(selectHold)return
        checkNotNull(output).setPlaying(true);outputActive=true
        if(buffering){buffering=false;onBufferingState(AudioEvent.BufferingState(sequence.incrementAndGet(),epoch.get(),false,bufferedValue()));onPlaybackState(AudioEvent.PlaybackStateChanged(sequence.incrementAndGet(),epoch.get(),true,currentId,currentPosition))}
        startAck?.complete(Unit);startAck=null
    }
    fun signalTimeout() {
        playing=false;running=false;thread.interrupt()
        onFault(AudioEvent.Fault(sequence.incrementAndGet(),epoch.get(),"AUDIO_ENGINE_FAILED","The audio engine timed out; playback is paused",true))
    }
    fun isPlaying() = playing && outputActive && !buffering
    fun seek(positionMs: Long, requestedEpoch: Long = epoch.incrementAndGet()) {
        val intent=playbackIntent.get();val operation=operationGeneration.get()
        require(positionMs in 0..86_400_000)
        val wasPlaying = playing
        control { startAck?.complete(Unit); startAck = null; playing = false; output?.setPlaying(false);outputActive=false }
        try {
            val actualFrame=checkNotNull(deckA).seekTo(positionMs * 48)
            seekSecondary(0)
            control {
                output?.reset();dropFadeOut(); rendered = 0;primaryPresentedAtFrame=0; spans.clear();resetAllSilence(); currentPosition = actualFrame/48;resetLoadedLayer()
                check(operation==operationGeneration.get()){"Seek was superseded"};epoch.set(maxOf(epoch.get() + 1, requestedEpoch)); dsp.reset();primaryEq.reset();secondaryEq.reset();resetTransitionGain();silenceSoughtToMs=currentPosition;applyPendingSettings();applyPendingPatch();replaceNext(); if(intent==playbackIntent.get())playing = wasPlaying;analysePair(); emitClockAnchor()
            }
        } catch (t: Exception) {
            // AUDIO-10: a seek replaced by a newer one must not pause the audio the newer seek is about to restart.
            var cause:Throwable?=t
            var superseded=false
            while(cause!=null){if(cause is SeekSuperseded){superseded=true;break};cause=cause.cause}
            if(!superseded)control { playing = false }
            throw t
        }
    }
    fun configureCanonicalDsp(configuration:EqualizerConfig,boost:Float,trim:Float,normalize:Boolean=false,
        controls:DesktopDspControls=DesktopDspControls(),generation:Long=0L){
        require(boost.isFinite()&&boost in 1f..3f&&trim.isFinite()&&trim in .1f..1f)
        val target=prepareEqualizer(configuration)
        control{canonicalDsp=true;normalizationEnabled=normalize;primaryEq.configure(target);secondaryEq.configure(target);fadeOutEq.configure(target);dsp.gain=boost*trim;dsp.applyControls(controls,generation)}
    }
    fun getCurrentPositionMs() = currentPosition
    fun getCurrentTrackId() = currentId
    /** T9.1/T9.6: whether the playing deck reads a live stream, so the live-edge jump knows an edge exists. */
    internal fun isLive():Boolean=deckA?.sourceKind=="live"
    /** A live station's queue entry: its source is a `riff-live:` ticket, known before its decoder opens. */
    private fun isLiveEntry(entry:String):Boolean=(sources[entry]?:entry).let{liveTicketId(it)!=null||stationTicketId(it)!=null}
    fun getTimelineEpoch() = epoch.get()
    fun getDurationMs() = deckA?.durationMs ?: 0L
    fun getCodecName() = deckA?.codecName ?: "none"
    /** The loaded layer's position for the current deck; null when it cannot be known. */
    private fun loadedMs():Long?=loadedLayerMs(deckA?.knownDurationMs?:0,deckA?.sourceKind?:"unknown",deckA?.loadedThroughByte(),deckA?.byteLength())
    /** Today's value when nothing is known: a layer that ends at the play position and so is not seen. */
    private fun bufferedValue():Long=loadedMs()?:currentPosition
    private var lastLoadedSentAt=0L
    private var lastLoadedSent=-1L
    private fun resetLoadedLayer(){lastLoadedSentAt=0;lastLoadedSent=-1}
    /** At most once a second, only when the fetched share moved by a percent. isBuffering is left as it is. */
    private fun reportLoadedLayer(){
        val loaded=loadedMs()?:return
        val duration=deckA?.knownDurationMs?:0
        if(duration<=0||loaded<=lastLoadedSent)return
        if(System.currentTimeMillis()-lastLoadedSentAt<1000||loaded-lastLoadedSent<duration/100)return
        lastLoadedSentAt=System.currentTimeMillis();lastLoadedSent=loaded
        onBufferingState(AudioEvent.BufferingState(sequence.incrementAndGet(),epoch.get(),buffering,loaded))
    }
    private fun emitClockAnchor() {
        val presented = output?.presentedFrames() ?: 0
        spans.discardBefore(presented)
        spans.firstOrNull()?.let { span ->
            currentPosition = (span.sourceFrame + (presented - span.start).coerceIn(0, span.end - span.start)*span.rateUnits/100) / 48
            currentId = span.id
            if (anchorTrack != span.id || anchorCycle!=span.cycle) {
                val underruns=output?.underrunFrames()?:0
                val contiguous=!starvedSinceTransition && underruns==transitionUnderruns
                onTrackTransition(AudioEvent.TrackTransition(sequence.incrementAndGet(), epoch.get(), anchorTrack.orEmpty(), span.id, contiguous))
                transitionUnderruns=underruns;starvedSinceTransition=false
                anchorTrack = span.id;anchorCycle=span.cycle
            }
        }
        val span = spans.firstOrNull()
        val pendingSecondary=if(span==null && isCrossfadeEnabled && incomingPresentedAtFrame>=0 && deckB!=null)deckBEntry else null
        val secondaryPosition = if(span?.secondaryId != null) (span.secondaryStart + (presented-span.start).coerceIn(0,span.end-span.start)*span.secondaryRateUnits/100)/48 else if(pendingSecondary!=null)(deckB?.contentFrame?:0)/48 else 0
        val anchor=AudioEvent.ClockAnchor(sequence.incrementAndGet(), epoch.get(), currentPosition, System.nanoTime(), 48000, presented, ((rendered-presented).coerceAtLeast(0)/48f), (span?.rateUnits?:kotlin.math.round((deckA?.playbackRate?:1f)*100).toLong())/100f, currentId, span?.secondaryId?:pendingSecondary, secondaryPosition,if(sleep.mode==SleepMode.Tracks&&span!=null&&span.sleepGeneration==sleepGeneration&&span.sleepRemaining>0)sleep.copy(songsLeft=span.sleepRemaining)else sleep,queueRevision=window.revision,
            presentation=span?.presentationAt(presented)?:pendingSecondary?.let{AudioPresentation(it,secondaryPosition,rateOf(checkNotNull(deckB)),cycle+1,0,true)},
            audibleEntries=span?.audibleAt(presented).orEmpty(),
            lengthEntryId=deckAEntry,lengthMs=deckA?.takeIf{it.sourceKind!="live"}?.knownDurationMs?:0)
        latestAnchor=anchor;onClockAnchor(anchor)
    }
    private fun loop() {
        val a = FloatArray(1024 * 2); val b = FloatArray(1024 * 2)
        var lastAnchor = 0L
        try {
            while (running) {
                while (true) { val command = commands.poll() ?: break; command() }
                // Audit O4 (22 November 2026): idle, the mixer waits for its next command instead of waking every 3 ms.
                if (!playing || deckA == null || selectHold) { commands.poll(IDLE_WAIT_MS, TimeUnit.MILLISECONDS)?.invoke(); continue }
                reportLoadedLayer()
                val out = checkNotNull(output)
                if (rendered - out.presentedFrames() > 16800) { Thread.sleep(2); if (System.nanoTime()-lastAnchor > 100_000_000) { emitClockAnchor(); lastAnchor=System.nanoTime() }; continue }
                if(sleep.mode==SleepMode.Deadline&&System.currentTimeMillis()>=sleep.deadlineMs){
                    sleep=SleepPlan();playing=false;out.setPlaying(false);outputActive=false;startAck?.complete(Unit);startAck=null;emitClockAnchor();onPlaybackState(AudioEvent.PlaybackStateChanged(sequence.incrementAndGet(),epoch.get(),false,currentId,currentPosition));continue
                }
                deckB?.takeIf{it.decodeFailure!=null}?.let{rejectNext(it)}
                val primary = checkNotNull(deckA); val start = primary.contentFrame
                val shortenedEnd=if(blendStarted)activePlainEndMs else effectiveSilenceEnd(primary)
                val playbackEndMs=if(shortenedEnd>=0)shortenedEnd else primary.knownDurationMs
                val skipNow=silenceSkipPending&&!blendStarted&&silenceAllowed(primary)
                if(blendStarted)silenceSkipPending=false
                // Never consume A before knowing that the same real frames from B exist.
                // A stalled incoming decoder must freeze both timelines, not fade A into zeroes.
                var requested=1024
                val candidate=deckB?.takeUnless{it===sparseSeekDeck}
                val selected=if(!fadeSuppressed&&blendPolicyAllowed()&&candidate!=null)selectedBlend(primary,candidate,playbackEndMs)else null
                val fadeMs=selected?.renderer?.let{(it.endFrame-it.startFrame)/48}?:crossfadeDurationMs.toLong()
                val fadeEndMs=selected?.renderer?.endFrame?.div(48)?:playbackEndMs
                val fadeAllowed=!fadeSuppressed&&blendPolicyAllowed()&&candidate!=null&&(blendStarted||shouldPrepareCrossfade(fadeMs,start/48,fadeEndMs,true,true,false,false,false))
                val planned=selected.takeIf{fadeAllowed}
                val plannedEnd=planned?.renderer?.endFrame?:-1L
                if(fadeAllowed){
                    val boundary=planned?.renderer?.startFrame?:(playbackEndMs-crossfadeDurationMs).coerceAtLeast(0)*48
                    val units=kotlin.math.round(primary.playbackRate*100).toLong()
                    if(start<boundary)requested=minOf(requested,((boundary-start)*100/units).coerceAtLeast(1).toInt())
                    else if(start<(if(plannedEnd>=0)plannedEnd else playbackEndMs*48)){
                        val available=checkNotNull(candidate).availableFrames
                        if(available==0){
                            if(candidate.exhausted||candidate.decodeFailure!=null){rejectNext(candidate);continue}
                            if(rendered-out.presentedFrames()<=512&&!buffering){
                                out.setPlaying(false);outputActive=false;buffering=true;starvedSinceTransition=true;emitClockAnchor()
                                onBufferingState(AudioEvent.BufferingState(sequence.incrementAndGet(),epoch.get(),true,bufferedValue()))
                                onPlaybackState(AudioEvent.PlaybackStateChanged(sequence.incrementAndGet(),epoch.get(),false,currentId,currentPosition))
                            }
                            Thread.sleep(2);continue
                        }
                        requested=minOf(requested,available)
                        if(plannedEnd>=0)requested=minOf(requested,(plannedEnd-start).coerceAtLeast(1).toInt())
                    }
                }
                val scheduledEnd=if(plannedEnd>=0)plannedEnd else if(shortenedEnd>=0)shortenedEnd*48 else -1L
                if(scheduledEnd>=0&&start<scheduledEnd){
                    val units=kotlin.math.round(primary.playbackRate*100).toLong()
                    requested=minOf(requested,((scheduledEnd-start)*100/units).coerceAtLeast(1).toInt())
                }
                val silenceCut=skipNow||(shortenedEnd>=0&&start>=shortenedEnd*48)
                if(silenceCut&&!silenceSkipNoted){
                    silenceSkipNoted=true;silenceSkipCount++
                    lastSilenceSkip="silence_skip at=${start/48} quiet_ms=${silenceMeter.quietMs} path=${if(shortenedEnd>=0)"a"else"b"}"
                }
                val count = if(skipNow||(scheduledEnd>=0&&start>=scheduledEnd))-1 else primary.readInto(a, requested)
                if (count < 0) {
                    if(deckB!=null&&deckB===sparseSeekDeck){Thread.sleep(2);continue}
                    if(skipAllSilence)allSilence.finish()
                    if(!sleepDraining&&((sleep.mode==SleepMode.Tracks&&sleep.songsLeft==1)||(sleep.mode==SleepMode.Queue&&queueIndex==queue.lastIndex))){deckB?.close();deckB=null;deckBEntry=null;sleepDraining=true}
                    if (deckB == null) {
                        // Play out what was rendered, even after a stall: below the 4,800-frame restart margin nothing
                        // else restarts the output, and the queue never ended (found in PLAN.md Task 3.9).
                        if(!outputActive && rendered>0 && (!buffering || rendered>out.presentedFrames()))startOutput()
                        if (out.presentedFrames() < rendered) { Thread.sleep(2); emitClockAnchor(); continue }
                        if(awaitingSource!=null){
                            // PLAN.md Task 2.10: the next entry exists but its source has not arrived. Buffer; do not stop.
                            if(!buffering){
                                out.setPlaying(false);outputActive=false;buffering=true;starvedSinceTransition=true;emitClockAnchor()
                                onBufferingState(AudioEvent.BufferingState(sequence.incrementAndGet(),epoch.get(),true,bufferedValue()))
                                onPlaybackState(AudioEvent.PlaybackStateChanged(sequence.incrementAndGet(),epoch.get(),false,currentId,currentPosition))
                            }
                            Thread.sleep(3);continue
                        }
                        playing = false; out.setPlaying(false);outputActive=false;if(sleepDraining){sleep=SleepPlan();sleepDraining=false}
                        if(buffering){buffering=false;onBufferingState(AudioEvent.BufferingState(sequence.incrementAndGet(),epoch.get(),false,bufferedValue()))}
                        emitClockAnchor()
                        onPlaybackState(AudioEvent.PlaybackStateChanged(sequence.incrementAndGet(),epoch.get(),false,currentId,currentPosition))
                        startAck?.complete(Unit);startAck=null
                        continue
                    }
                    // PLAN.md Task 2.5: the handoff follows deckB's entry, not a position, so patches can move it.
                    val handed=checkNotNull(deckBEntry){"The next deck has no entry"}
                    val incomingStart=incomingPresentedAtFrame
                    deckA?.close(); deckA = deckB; deckB = null;deckAEntry=handed;deckBEntry=null;val oldEq=primaryEq;primaryEq=secondaryEq;secondaryEq=oldEq;secondaryEq.reset();resetTransitionGain()
                    primaryPresentedAtFrame=if(incomingStart>=0)incomingStart else rendered
                    window=window.at(handed,nextIndex())?:window;applyPendingSettings();applyPendingPatch();cycle++;if(sleep.mode==SleepMode.Tracks&&sleep.songsLeft>1)sleep=sleep.copy(songsLeft=sleep.songsLeft-1)
                    replaceNext()
                    analysePair()
                    continue
                }
                if (count == 0) {
                    if(rendered-out.presentedFrames()>512) {Thread.sleep(2);continue}
                    if(!buffering) {
                        out.setPlaying(false);outputActive=false;buffering=true;starvedSinceTransition=true;emitClockAnchor()
                        onBufferingState(AudioEvent.BufferingState(sequence.incrementAndGet(),epoch.get(),true,bufferedValue()))
                        onPlaybackState(AudioEvent.PlaybackStateChanged(sequence.incrementAndGet(),epoch.get(),false,currentId,currentPosition))
                    }
                    Thread.sleep(3); continue
                }
                if(silenceAllowed(primary)&&!blendStarted){
                    val units=kotlin.math.round(primary.playbackRate*100).toLong()
                    silenceMeter.measure(a,count,units)
                    silenceSkipPending=shouldSkipEndSilence(true,silenceMeter.quietMs,(start+count*units/100)/48,primary.knownDurationMs,
                        true,true,false,false,silenceSoughtToMs,silenceTailEndMs)
                }else silenceMeter.reset()
                primary.normalize(a,count,normalizationEnabled)
                val plannedActive=planned!=null&&start>=planned.renderer.startFrame
                if(canonicalDsp&&!plannedActive)primaryEq.process(a,count,primary.sourceChannels==2)
                val next = deckB
                var secondaryId: String? = null
                var secondaryStart = next?.contentFrame ?: 0
                var secondaryRateUnits=kotlin.math.round((next?.playbackRate?:1f)*100).toLong()
                var secondaryPresented=true
                var secondaryUntilFrame=Long.MAX_VALUE
                if (fadeAllowed && next != null) {
                    val remaining = playbackEndMs * 48 - start
                    val fade = crossfadeDurationMs * 48L;val fadeRateUnits=kotlin.math.round(primary.playbackRate*100).toLong()
                    if ((blendStarted||shouldStartCrossfade(fadeMs,start/48,fadeEndMs,true,true,false,false,false))&&(if(planned!=null)plannedActive else remaining in 1..fade)) {
                        val got = try{next.readInto(b,count)}catch(error:java.io.IOException){rejectNext(next);0}
                        if(got>0)next.normalize(b,got,normalizationEnabled)
                        if(got>0&&canonicalDsp&&!plannedActive)secondaryEq.process(b,got,next.sourceChannels==2)
                        if(got > 0) secondaryId = deckBEntry
                        if(got>0&&incomingPresentedAtFrame<0)incomingPresentedAtFrame=rendered
                        // AUDIO-09: a concurrent seek can shrink the incoming block below what was available a moment
                        // ago. Pad the missing tail with silence and keep mixing: a few frames of the incoming track may
                        // be lost, never the session. `rejectNext` is not used here because B is still healthy.
                        if(got in 1 until count)java.util.Arrays.fill(b,got*2,count*2,0f)
                        if(got>0&&plannedActive){
                            if(!blendStarted){
                                blendStarted=true;lastBlendStartedAtMs=System.currentTimeMillis();lastBlendSeekToSoundMs=0L
                                lastCrossfadeTimingLine=crossfadeTimingLine(0L,0L,next.sourceKind,leadMs=0L,why=planned.renderer.plan.why.ifEmpty{null},meetMs=0L,deck=true)
                            }
                            checkNotNull(planned).renderer.render(a,b,count,got,start,primaryEq,secondaryEq,primary.sourceChannels==2,next.sourceChannels==2,volume)
                            val p=((start+count-planned.renderer.startFrame).toDouble()/(planned.renderer.endFrame-planned.renderer.startFrame)).coerceIn(0.0,1.0)
                            primaryMixGain=if(planned.kind==TransitionKind.Echo)1.0 else cos(p*PI/2)
                            // An approximation: the renderer's own incoming curve is not exposed. Used only if this blend is aborted.
                            secondaryMixGain=sin(p*PI/2)
                        }
                        else if (got > 0) {
                            if(!blendStarted){
                                activePlainEndMs=shortenedEnd;blendStarted=true;lastBlendStartedAtMs=System.currentTimeMillis();lastBlendSeekToSoundMs=0L
                                lastCrossfadeTimingLine=crossfadeTimingLine(0L,0L,next.sourceKind,leadMs=0L,why="plain",meetMs=0L,deck=true)
                            }
                        }
                        if (got > 0 && !plannedActive) for (frame in 0 until count) {
                            val progress = (1.0 - (remaining - frame*fadeRateUnits/100).toDouble() / fade).coerceIn(0.0, 1.0)
                            primaryMixGain=cos(progress*PI/2);secondaryMixGain=sin(progress*PI/2)
                            // AUDIO-17: both gains are computed once per frame and shared by both channels.
                            mixPlainCrossfadeFrame(a,frame*2,b,frame*2,frame<got,progress)
                        }
                    }
                }
                if(recoveryFrames>0)for(frame in 0 until count){
                    if(recoveryFrames==0)break
                    recoveryGain=(recoveryGain+recoveryStep).coerceAtMost(1.0)
                    for(ch in 0..1)a[frame*2+ch]=(a[frame*2+ch]*recoveryGain).toFloat()
                    recoveryFrames--;if(recoveryFrames==0)primaryMixGain=1.0
                }
                fadingOut?.let{deck->
                    // Mixed after the recovery ramp, which applies to the outgoing track only.
                    val fadedStart=deck.contentFrame;val fadedFrames=fadeOutFrames
                    val got=try{deck.readInto(b,count).coerceAtLeast(0)}catch(_:java.io.IOException){0}
                    if(got>0&&fadingOutEntry!=null&&fadingOutEntry!=deckAEntry) {
                        secondaryId=fadingOutEntry;secondaryStart=fadedStart;secondaryRateUnits=kotlin.math.round(deck.playbackRate*100).toLong()
                        secondaryPresented=false;secondaryUntilFrame=rendered+minOf(got,fadedFrames)
                    }
                    if(got>0){deck.normalize(b,got,normalizationEnabled);if(canonicalDsp)fadeOutEq.process(b,got,deck.sourceChannels==2)}
                    for(frame in 0 until count){
                        if(fadeOutFrames==0)break
                        fadeOutGain=(fadeOutGain-fadeOutStep).coerceAtLeast(0.0);fadeOutFrames--
                        if(frame<got)for(ch in 0..1)a[frame*2+ch]=(a[frame*2+ch]+b[frame*2+ch]*fadeOutGain).toFloat()
                    }
                    if(fadeOutFrames==0)dropFadeOut()
                }
                decodedFrames+=count
                for(index in 0 until count*2)decodedPeak=maxOf(decodedPeak,kotlin.math.abs(a[index]))
                val remaining=when(sleep.mode){
                    SleepMode.Deadline->sleep.deadlineMs-System.currentTimeMillis()
                    SleepMode.Tracks->if(sleep.songsLeft==1&&primary.durationMs>0)primary.durationMs-start/48 else Long.MAX_VALUE
                    SleepMode.Queue->if(queueIndex==queue.lastIndex&&primary.durationMs>0)primary.durationMs-start/48 else Long.MAX_VALUE
                    SleepMode.Off->Long.MAX_VALUE
                }
                val gain=if(remaining==Long.MAX_VALUE)1f else sleepFadeGain(remaining,if(sleep.mode==SleepMode.Deadline)sleep.fadeMs else minOf(sleep.fadeMs,primary.durationMs))
                if(skipAllSilence)repeat(count){frame->allSilenceQuiet[frame]=abs(a[frame*2])<=1024f/32768&&abs(a[frame*2+1])<=1024f/32768}
                dsp.volume = volume*gain; dsp.process(a, count)
                if(skipAllSilence){
                    allSilenceSpans.discardBefore((allSilenceInput-allSilence.pendingFrames).coerceAtLeast(0))
                    allSilenceSpans.addLast(allSilenceInput,allSilenceInput+count,checkNotNull(deckAEntry),start,secondaryId,secondaryStart,cycle,sleepGeneration,sleep.songsLeft,
                        round(primary.playbackRate*100).toLong(),secondaryRateUnits,0,0,secondaryPresented,
                        if(secondaryUntilFrame==Long.MAX_VALUE)Long.MAX_VALUE else allSilenceInput+(secondaryUntilFrame-rendered).coerceIn(0,count.toLong()))
                    allSilence.queue(a,count,allSilenceQuiet);allSilenceInput+=count
                }else{
                spans.discardBefore(out.presentedFrames())
                spans.addLast(rendered, rendered + count, checkNotNull(deckAEntry), start, secondaryId, secondaryStart,cycle,sleepGeneration,sleep.songsLeft,kotlin.math.round(primary.playbackRate*100).toLong(),secondaryRateUnits,primaryPresentedAtFrame,incomingPresentedAtFrame.coerceAtLeast(0),secondaryPresented,secondaryUntilFrame)
                var sent = 0
                while (sent < count && running) {
                    val accepted = out.write(a, sent, count - sent)
                    if (accepted == 0) {
                        if (!outputActive && rendered + sent > out.presentedFrames()) startOutput()
                        Thread.sleep(1)
                    } else {visualizerTap.feed(a,sent,accepted);sent += accepted}
                }
                rendered += count
                if(!outputActive && rendered-out.presentedFrames()>=4800)startOutput()
                }
                if (System.nanoTime() - lastAnchor > 100_000_000) { lastAnchor = System.nanoTime(); emitClockAnchor() }
            }
        } catch (t: Throwable) {
            startAck?.completeExceptionally(t)
            val failed=running
            running = false; playing = false
            if(failed){val causes=generateSequence<Throwable>(t){it.cause}.take(16).toList();val account=causes.filterIsInstance<AccountAudioExpired>().firstOrNull();val failure=account?:causes.filterIsInstance<AudioOperationException>().firstOrNull()
                // Owner, 27 November 2026: types and code location only (a message may hold a URL).
                System.err.println("RIFF_AUDIO_FAULT code=${failure?.code?:"AUDIO_ENGINE_FAILED"} chain=${causes.joinToString(" > "){it.javaClass.simpleName}} at="+
                    causes.last().stackTrace.take(14).joinToString(" < "){"${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"})
                onFault(AudioEvent.Fault(sequence.incrementAndGet(),epoch.get(),failure?.code?:"AUDIO_ENGINE_FAILED",failure?.message?:"Audio decoding or output failed; check the file, connection or Windows audio device",true,account?.scope,account?.sessionSequence?:0))}
        } finally {
            try{output?.close()}finally{try{producerScheduling?.close()}finally{deckA?.close();deckB?.close();fadingOut?.close()}}
        }
    }
    override fun close(){
        visualizerTap.stop()
        rateSwaps.shutdownNow()
        val (closing,analysis,silenceOwner)=synchronized(analysisGuard){
            val decks=synchronized(ownedDeckGuard){running=false;ownedDecks.toList()}
            val owner=blendAnalysis;blendAnalysis=null;val silence=silenceAnalysis;silenceAnalysis=null;Triple(decks,owner,silence)
        }
        analysis?.close();silenceOwner?.close();thread.interrupt();thread.join(5000)
        // AUDIO-03: a device opened for a Play that never came is still ours to release.
        synchronized(outputOpenGuard){pendingOutput?.let{created->pendingOutput=null;runCatching{created.close()}}}
        check(!thread.isAlive){"Mixer shutdown did not complete within five seconds"}
        // Transition retirement stays nonblocking; final shutdown waits for actual decoder/native ownership release.
        val deadline=System.nanoTime()+5000000000L
        for(deck in closing){
            deck.close();val remaining=((deadline-System.nanoTime())/1000000).coerceAtLeast(0)
            check(deck.awaitTermination(remaining)){"Decoder shutdown did not complete within five seconds"}
        }
        synchronized(ownedDeckGuard){ownedDecks.removeIf{it.isTerminated};check(ownedDecks.isEmpty()){"Decoder ownership remains after shutdown: ${ownedDecks.size}"}}
    }
}
/**
 * Owner, 22 November 2026: the facts the player's format line is made from, as the phone's stats line: the main deck's
 * entry, codec, source sample rate, channels and an average bitrate from the encoded size over the length.
 */
internal fun audioFormatFacts(entry:String?,deck:BufferedAudioDeck?):Map<String,kotlinx.serialization.json.JsonElement> {
    if(entry==null||deck==null)return emptyMap()
    fun p(v:Any)=when(v){is Number->kotlinx.serialization.json.JsonPrimitive(v);else->kotlinx.serialization.json.JsonPrimitive(v.toString())}
    val length=deck.knownDurationMs
    val kbps=deck.encodedBytes()?.takeIf{it>0&&length>0}?.let{(it*8/length).toInt()}?:0
    return mapOf("formatEntryId" to p(entry),"formatCodec" to p(deck.codecName),"formatSampleRate" to p(deck.sourceSampleRate),
        "formatChannels" to p(deck.sourceChannels),"formatKbps" to p(kbps))
}
