package com.musicglass.desktop

import java.io.*
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * AUDIO-06/AUDIO-14: the worker's single reliable queue, between the mixer/command threads and the IPC writer.
 *
 * A producer never throws and never waits for room: when the queue is full the oldest *event* is dropped and counted
 * (`droppedEvents`), because a lagging socket must cost a stale event, never playback. Results are kept when possible
 * (a waiter is blocked on each), and only a queue full of results drops its oldest item too. `take` is an untimed
 * monitor wait woken by an offer or by [wake], so an idle worker costs no wakeups; the old writer polled every 10 ms.
 */
internal class WorkerEventQueue(private val capacity:Int=256) {
    private val lock=java.util.concurrent.locks.ReentrantLock()
    private val changed=lock.newCondition()
    private val items=ArrayDeque<AudioIpcTransport.IpcMessage>()
    private var wakeRequested=false
    /** Events dropped because the writer fell behind. */
    val droppedEvents=AtomicLong()
    /** Results dropped only when the queue was full of results (practically never; kept apart for diagnostics). */
    val droppedResults=AtomicLong()

    fun offer(message:AudioIpcTransport.IpcMessage):Boolean {
        lock.lock()
        try {
            if(items.size>=capacity)dropOldestLocked()
            items.addLast(message)
            changed.signalAll()
            return true
        } finally { lock.unlock() }
    }

    private fun dropOldestLocked() {
        for(index in items.indices){
            if(items[index] is AudioIpcTransport.IpcMessage.Event){items.removeAt(index);droppedEvents.incrementAndGet();return}
        }
        if(items.isNotEmpty()){items.removeAt(0);droppedResults.incrementAndGet()}
    }

    /** Wakes [take] so latest-value slots (clock, visualizer) and shutdown are noticed without a queued message. */
    fun wake() {
        lock.lock()
        try { wakeRequested=true;changed.signalAll() } finally { lock.unlock() }
    }

    /** Blocks until a message arrives or [wake] is signalled; null means "no message, re-check your state". */
    fun take():AudioIpcTransport.IpcMessage? {
        lock.lock()
        try {
            while(true){
                if(items.isNotEmpty())return items.removeFirst()
                if(wakeRequested){wakeRequested=false;return null}
                changed.await()
            }
        } finally { lock.unlock() }
    }

    val isEmpty:Boolean get(){lock.lock();try{return items.isEmpty()}finally{lock.unlock()}}
    val size:Int get(){lock.lock();try{return items.size}finally{lock.unlock()}}
}

internal object AudioWorkerMain {
    @JvmStatic fun main(args: Array<String>) {
        // BOOT-05: the start-up budget is measured from this line to the first accepted handshake.
        val startedNanos=System.nanoTime()
        if(args.isNotEmpty()) {
            require(args.size==2 && args[0]=="--data-dir")
            System.setProperty("riff.data.dir",File(args[1]).canonicalPath)
        }
        DesktopCrashRecorder.install(DesktopProcessRole.Worker)
        val metadata=java.util.concurrent.ThreadPoolExecutor(2,2,0,java.util.concurrent.TimeUnit.MILLISECONDS,java.util.concurrent.ArrayBlockingQueue(32),{r->Thread(r,"RiffMetadataProbe").apply{isDaemon=true;priority=Thread.MIN_PRIORITY}},java.util.concurrent.ThreadPoolExecutor.AbortPolicy())
        val configuration=java.util.concurrent.ThreadPoolExecutor(1,1,0,java.util.concurrent.TimeUnit.MILLISECONDS,ArrayBlockingQueue(32),{r->Thread(r,"RiffAudioConfiguration").apply{isDaemon=true}},java.util.concurrent.ThreadPoolExecutor.AbortPolicy())
        // Audit W3 (22 November 2026): a Play's wait for sound runs here, so the reader can take the Pause that cancels it.
        val transportWaits=java.util.concurrent.Executors.newCachedThreadPool{r->Thread(r,"RiffTransportWait").apply{isDaemon=true}}
        // AUDIO-03: a Play's intent (which opens the WASAPI device when it is the first) runs here, in command order,
        // never on the reader: a 2-10 s device open must not stop the reader from taking SetVolume, Pause or a seek.
        val transportIntents=java.util.concurrent.Executors.newSingleThreadExecutor{r->Thread(r,"RiffTransportIntent").apply{isDaemon=true}}
        val longOperations=java.util.concurrent.ThreadPoolExecutor(1,1,0,java.util.concurrent.TimeUnit.MILLISECONDS,ArrayBlockingQueue(1),{r->Thread(r,"RiffLongAudioOperation").apply{isDaemon=true}},java.util.concurrent.ThreadPoolExecutor.AbortPolicy())
        var activeOperation:java.util.concurrent.FutureTask<Unit>?=null
        val running = AtomicBoolean(true)
        val reliable = WorkerEventQueue(256)
        /** AUDIO-06: no producer on the mixer or command threads may throw because the socket is behind. */
        fun post(message:AudioIpcTransport.IpcMessage):Boolean=reliable.offer(message)
        fun postEvent(event:AudioEvent):Boolean=post(AudioIpcTransport.IpcMessage.Event(event))
        val latestClock = AtomicReference<AudioEvent.ClockAnchor?>()
        val latestVisualizer=AtomicReference<AudioEvent.VisualizerFrame?>()
        val visualizerPolicy=AtomicReference<AudioCommand.SetVisualizer?>()
        val output = DataOutputStream(BufferedOutputStream(System.out))
        val writer = Thread({
            try {
                while (true) {
                    // AUDIO-14: an untimed wait, woken by a message, a latest-value update or shutdown.
                    val message=reliable.take()
                    if(message!=null)when (message) {
                        is AudioIpcTransport.IpcMessage.Result -> AudioIpcTransport.writeResult(output, message.result)
                        is AudioIpcTransport.IpcMessage.Event -> AudioIpcTransport.writeEvent(output, message.event)
                    }
                    latestClock.getAndSet(null)?.let { AudioIpcTransport.writeEvent(output, it) }
                    latestVisualizer.getAndSet(null)?.let{frame->if(visualizerPolicy.get()?.let{it.enabled&&it.generation==frame.generation}==true)AudioIpcTransport.writeEvent(output,frame)}
                    if(!running.get()&&reliable.isEmpty)break
                }
            } catch (_: InterruptedException) { Thread.currentThread().interrupt()
            } catch (_: Exception) { running.set(false) }
            finally { reliable.wake() }
        }, "RiffWorkerEvents").apply { isDaemon = true; start() }
        var readyReported=false
        try {
            // Audit W9: scratch files a killed worker left behind.
            runCatching{AudioScratch.reclaim(File(DesktopPaths.root,"audio-cache"))}
            val streamingPolicy=DesktopStreamingPolicyState()
            val accountShortcut=AccountAudioShortcut(store=File(DesktopPaths.root,"provider/account-audio-signed-out-until"))
            DesktopProvider(File(DesktopPaths.root, "provider"),policy={streamingPolicy.value},onSelection=streamingPolicy::recordSelection).use { provider ->
            com.musicglass.desktop.automix.SongShapeRecorder(File(DesktopPaths.root,"song-shapes")).use { shapes ->
            WorkerMusicSessions({ secret, rotate ->
                val privateProvider=DesktopProvider(File(DesktopPaths.root,"provider/"+musicScopeFor(secret.syncId)),policy={streamingPolicy.value},onSelection=streamingPolicy::recordSelection,musicSession=secret,onRotatedCookies=rotate)
                object:WorkerMusicSessions.AccountAudioClient {
                    override fun open(id:String)=kotlinx.coroutines.runBlocking { privateProvider.openAudio(id) }
                    override fun lookAhead(id:String)=privateProvider.lookAhead(id)
                    override fun close()=privateProvider.close()
                }
            }, { owner, sequence ->
                postEvent(AudioEvent.Fault(sequence,0,"ACCOUNT_SESSION_EXPIRED","YouTube Music refused the playback request",true,owner,sequence))
            }, { event ->
                postEvent(event)
            }).use { sessions ->
            val lookupWarmed=java.util.concurrent.atomic.AtomicBoolean(false)
            DesktopAudioRuntime({ event -> when (event) {
                is AudioEvent.ClockAnchor -> {latestClock.set(event);reliable.wake()}
                is AudioEvent.VisualizerFrame -> {latestVisualizer.set(event);reliable.wake()}
                // AUDIO-06: a full queue drops its oldest event and counts it; the mixer thread never throws.
                else -> postEvent(event)
            } }, decoderFactory = PcmDecoderFactory { source ->
                val account=accountAudioTicket(source)
                val live=liveTicketId(source)
                // Desktop live streams: their own HLS reader feeds the same decoder; the song branches below are unchanged.
                val station=stationTicketId(source)
                val own=JellyfinId.ofTicket(source)
                if(station!=null||live!=null) FfmpegPcmDecoder(kotlinx.coroutines.runBlocking { if(station!=null)provider.openStation(station) else provider.openLive(checkNotNull(live)) })
                // 0.51.0: a song on the user's own server; the sign-ins are read each time, as they change while Riff runs.
                else if(own!=null) timedDecoder(openJellyfin(own,JellyfinServers(JellyfinServers.folder(DesktopPaths.root)),File(DesktopPaths.root,"audio-cache")))
                // Owner, 12 December 2026: a song already on disk (kept by the signed-out lookup) plays from there at once.
                else if(account!=null) timedDecoder(runCatching{kotlinx.coroutines.runBlocking{provider.openCached(account.second)}}.getOrNull()?:accountShortcut.open(
                    signedIn={ sessions.open(account.first,account.second) },
                    signedOut={ kotlinx.coroutines.runBlocking { provider.openAudio(account.second) } },
                    signedInBehind={ sessions.open(account.first,account.second,report=false) }))
                else if(source.startsWith("youtube:")) timedDecoder(kotlinx.coroutines.runBlocking { provider.openAudio(source.removePrefix("youtube:")) })
                else FfmpegPcmDecoder(source)
            },streamingPolicy=streamingPolicy,musicSessions=sessions,songShapes=shapes,lookAhead={ source ->
                // Startup plan Phase 5: the provider runs the lookup on its own threads.
                val account=accountAudioTicket(source)
                if(account!=null&&accountShortcut.signedOutFirst()) provider.lookAhead(account.second)
                else if(account!=null) {if(!sessions.lookAhead(account.first,account.second))provider.lookAhead(account.second)}
                else if(source.startsWith("youtube:")) provider.lookAhead(source.removePrefix("youtube:"))
            },warmLookup={ source ->
                // Songs open signed out first (and from disk), so the signed-out provider is the one warmed. The first
                // (the restored song at start-up) is looked up even when on disk, to warm the lookup; later ones (a
                // song the pointer rests on) only when they would need the network.
                val id=accountAudioTicket(source)?.second?:source.removePrefix("youtube:")
                provider.lookAhead(id,evenIfCached=!lookupWarmed.getAndSet(true))
            }).use { runtime ->
                runtime.droppedEvents=reliable.droppedEvents
                try {
                val input = DataInputStream(BufferedInputStream(System.`in`))
                var handshake = false
                while (running.get()) {
                    val command = try { AudioIpcTransport.readCommand(input) } catch (_: EOFException) { break }
                    if(command is AudioCommand.SetVisualizer&&handshake){visualizerPolicy.set(command);latestVisualizer.set(null)}
                    if((command is AudioCommand.CancelPendingOperation||command is AudioCommand.MusicSessionUpdate)&&handshake){activeOperation?.cancel(true)}
                    if(handshake&&(command is AudioCommand.LoadQueue||command is AudioCommand.Seek||command is AudioCommand.SelectEntry)){
                        // PLAN.md Task 2.8: a select may open a decoder, so it runs here too, replacing any earlier one.
                        activeOperation?.cancel(true);longOperations.purge()
                        val delivered=AtomicBoolean()
                        fun deliver(result:AudioResult){if(delivered.compareAndSet(false,true))post(AudioIpcTransport.IpcMessage.Result(result))}
                        val task=object:java.util.concurrent.FutureTask<Unit>(java.util.concurrent.Callable{deliver(runtime.execute(command));Unit}){
                            override fun done(){if(isCancelled)deliver(AudioResult(command.requestId,false,0,"Audio operation was superseded"))}
                        }
                        activeOperation=task;longOperations.execute(task);continue
                    }
                    if((command is AudioCommand.WatchOutput||command is AudioCommand.SetBlend||command is AudioCommand.SetSkipEndSilence||command is AudioCommand.SetStreamingPolicy||command is AudioCommand.ListOutputDevices||command is AudioCommand.SetOutputDevice)&&handshake) {
                        try {configuration.execute{post(AudioIpcTransport.IpcMessage.Result(runtime.execute(command)))}}
                        catch(_:java.util.concurrent.RejectedExecutionException){post(AudioIpcTransport.IpcMessage.Result(AudioResult(command.requestId,false,0,"Audio configuration queue is busy")))}
                        continue
                    }
                    if((command is AudioCommand.ProbeMedia||command is AudioCommand.AcquireSingSource) && handshake) {
                        try {metadata.execute{post(AudioIpcTransport.IpcMessage.Result(runtime.execute(command)))}}
                        catch(_:java.util.concurrent.RejectedExecutionException){post(AudioIpcTransport.IpcMessage.Result(AudioResult(command.requestId,false,0,"Metadata probe queue is busy")))}
                        continue
                    }
                    if(handshake&&command is AudioCommand.SetPlaying){
                        // AUDIO-03: the open is off the reader; the wait for sound is off the intent thread.
                        transportIntents.execute{
                            val finish=runtime.beginSetPlaying(command)
                            transportWaits.execute{runCatching{post(AudioIpcTransport.IpcMessage.Result(finish()))}}
                        }
                        continue
                    }
                    val result = if (!handshake && command !is AudioCommand.Handshake) AudioResult(command.requestId, false, 0, "Handshake required")
                        else runtime.execute(command)
                    if (command is AudioCommand.Handshake) handshake = result.success
                    // BOOT-05: one non-IPC marker on stderr (stdout is the framed channel) once the runtime is up and
                    // the host has been accepted, so host logs can bound worker start-up without reading diagnostics.
                    if(handshake&&!readyReported){
                        readyReported=true
                        val readyMs=(System.nanoTime()-startedNanos)/1_000_000
                        runtime.workerReadyMs=readyMs
                        System.err.println("RIFF_WORKER_READY ready_ms=$readyMs")
                    }
                    post(AudioIpcTransport.IpcMessage.Result(result))
                    if (command is AudioCommand.Shutdown) break
                }
                } finally {configuration.shutdownNow();configuration.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS)}
            }
            }
            }
            }
        } catch (t: Throwable) { System.err.println("RIFF_WORKER_FAILED ${t.javaClass.simpleName}") }
        finally { configuration.shutdownNow();configuration.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS);transportIntents.shutdownNow();transportIntents.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS);activeOperation?.cancel(true);longOperations.shutdownNow();longOperations.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS);metadata.shutdownNow();metadata.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS);transportWaits.shutdownNow();running.set(false);reliable.wake();writer.join(3000);output.flush() }
    }
}

/**
 * Owner, 11 December 2026 (songs and podcasts stopped playing, then started slowly): the signed-in lookup finds no
 * stream for any song (its clients want tokens the desktop can't make), and trying its ~30 clients took seconds
 * before the signed-out lookup played the song at once. After such a failure, songs open (and are looked ahead)
 * signed out first for [holdMs], and the account is tried only when that fails (age-limited or account-only songs).
 * A refused session still reports as expired (AccountAudioExpired), and the reason is logged; the replay after the
 * account's check then opens signed out.
 *
 * Owner, 27 December 2026 ("connect the source's Music account to play this track"): once YouTube had ended the sign-in, no
 * song played that was not on disk already. Without an installed account a song opens signed out like anyone's.
 */
internal class AccountAudioShortcut(private val holdMs:Long=ACCOUNT_SIGNED_OUT_HOLD_MS,private val now:()->Long=System::currentTimeMillis,
    /**
     * Owner, 12 December 2026 ("starting a song for the first time ... is pretty poor"): kept on disk, so a new session
     * does not try the account's ~30 clients again (seconds) before its first song plays signed out.
     */
    private val store:File?=null,
    /** Runs the account's lookup behind the song that plays. */
    private val behind:(()->Unit)->Unit={task->accountAsker.schedule(task,ACCOUNT_ASK_DELAY_MS,java.util.concurrent.TimeUnit.MILLISECONDS)}) {
    @Volatile private var signedOutUntil=runCatching{store?.takeIf{it.isFile}?.readText()?.trim()?.toLong()}.getOrNull()?.takeIf{it<=now()+holdMs}?:0L
    private fun remember(until:Long){signedOutUntil=until;runCatching{store?.let{it.parentFile?.mkdirs();it.writeText(until.toString())}}}
    private val asking=java.util.concurrent.atomic.AtomicBoolean()
    /** Once the account's lookup has failed, songs open signed out first for as long as it goes on failing. */
    fun signedOutFirst()=signedOutUntil!=0L
    fun open(signedIn:()->CachedByteSource,signedInBehind:()->CachedByteSource=signedIn,signedOut:()->CachedByteSource):CachedByteSource {
        var signedOutFailure:Exception?=null
        if(signedOutFirst()) try { return signedOut().also{askAgain(signedInBehind)} } catch(failure:kotlinx.coroutines.CancellationException) { throw failure } catch(failure:Exception) { signedOutFailure=failure
            // Logged too: the account's own list of refusals hid what YouTube told everyone (28 December 2026).
            System.err.println("RIFF_SIGNED_OUT_AUDIO_REFUSED${streamFailureDetail(generateSequence<Throwable>(failure){it.cause}.take(16).toList())}") }
        val started=System.nanoTime()
        return try { signedIn().also { if(signedOutUntil!=0L)remember(0L) } } catch(expired:AccountAudioExpired) {
            remember(now()+holdMs)
            throw expired
        } catch(missing:AccountAudioUnavailable) {
            // Only a song YouTube itself refuses to the signed-out lookup needs the account; anything else says what failed.
            val reason=signedOutFailure?:try { return signedOut() } catch(failure:kotlinx.coroutines.CancellationException) { throw failure } catch(failure:Exception) { failure }
            throw if(generateSequence<Throwable>(reason){it.cause}.take(16).any{it is com.metrolist.innertubex.extraction.StreamResolveException}) missing else reason
        } catch(failure:AccountAudioSourceFailure) {
            val chain=generateSequence<Throwable>(failure){it.cause}.toList()
            if(chain.none{it is com.metrolist.innertubex.extraction.StreamResolveException})throw failure
            remember(now()+holdMs)
            System.err.println("RIFF_ACCOUNT_AUDIO_FALLBACK ms=${elapsedMs(started)}${streamFailureDetail(chain)}")
            if(signedOutFailure!=null)throw failure
            signedOut()
        }
    }
    /**
     * Problem 2 (25 December 2026): when the hold ended, the next song waited seconds while the account's ~30 clients were
     * tried again, about every 12 hours. The song now plays signed out as before and the account is asked behind it; when
     * it answers, later songs open with it.
     */
    private fun askAgain(signedIn:()->CachedByteSource) {
        if(now()<signedOutUntil||!asking.compareAndSet(false,true))return
        // Kept first, so a session that ends in the middle does not ask at every song.
        remember(now()+holdMs)
        try { behind { try { signedIn().close();remember(0L) } catch(_:Exception) { } finally { asking.set(false) } } } catch(_:Exception) { asking.set(false) }
    }
}

/** The account is asked once the song that plays has had time to start. */
private val accountAsker by lazy{java.util.concurrent.Executors.newSingleThreadScheduledExecutor{Thread(it,"RiffAccountAudioCheck").apply{isDaemon=true;priority=Thread.MIN_PRIORITY}}}
private const val ACCOUNT_ASK_DELAY_MS=8_000L

/** How long songs open signed out first after the account's lookup failed (owner, 12 December 2026: kept across sessions). */
internal const val ACCOUNT_SIGNED_OUT_HOLD_MS=12*60*60_000L
