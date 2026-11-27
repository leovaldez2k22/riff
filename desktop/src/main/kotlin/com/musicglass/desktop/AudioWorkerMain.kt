package com.musicglass.desktop

import java.io.*
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal object AudioWorkerMain {
    @JvmStatic fun main(args: Array<String>) {
        if(args.isNotEmpty()) {
            require(args.size==2 && args[0]=="--data-dir")
            System.setProperty("riff.data.dir",File(args[1]).canonicalPath)
        }
        DesktopCrashRecorder.install(DesktopProcessRole.Worker)
        val metadata=java.util.concurrent.ThreadPoolExecutor(2,2,0,java.util.concurrent.TimeUnit.MILLISECONDS,java.util.concurrent.ArrayBlockingQueue(32),{r->Thread(r,"RiffMetadataProbe").apply{isDaemon=true;priority=Thread.MIN_PRIORITY}},java.util.concurrent.ThreadPoolExecutor.AbortPolicy())
        val configuration=java.util.concurrent.ThreadPoolExecutor(1,1,0,java.util.concurrent.TimeUnit.MILLISECONDS,ArrayBlockingQueue(32),{r->Thread(r,"RiffAudioConfiguration").apply{isDaemon=true}},java.util.concurrent.ThreadPoolExecutor.AbortPolicy())
        // Audit W3 (22 November 2026): a Play's wait for sound runs here, so the reader can take the Pause that cancels it.
        val transportWaits=java.util.concurrent.Executors.newCachedThreadPool{r->Thread(r,"RiffTransportWait").apply{isDaemon=true}}
        val longOperations=java.util.concurrent.ThreadPoolExecutor(1,1,0,java.util.concurrent.TimeUnit.MILLISECONDS,ArrayBlockingQueue(1),{r->Thread(r,"RiffLongAudioOperation").apply{isDaemon=true}},java.util.concurrent.ThreadPoolExecutor.AbortPolicy())
        var activeOperation:java.util.concurrent.FutureTask<Unit>?=null
        val running = AtomicBoolean(true)
        val reliable = ArrayBlockingQueue<AudioIpcTransport.IpcMessage>(256)
        val latestClock = AtomicReference<AudioEvent.ClockAnchor?>()
        val latestVisualizer=AtomicReference<AudioEvent.VisualizerFrame?>()
        val visualizerPolicy=AtomicReference<AudioCommand.SetVisualizer?>()
        val output = DataOutputStream(BufferedOutputStream(System.out))
        val writer = Thread({
            try {
                while (running.get() || reliable.isNotEmpty()) {
                    reliable.poll(10, java.util.concurrent.TimeUnit.MILLISECONDS)?.let { message -> when (message) {
                        is AudioIpcTransport.IpcMessage.Result -> AudioIpcTransport.writeResult(output, message.result)
                        is AudioIpcTransport.IpcMessage.Event -> AudioIpcTransport.writeEvent(output, message.event)
                    } }
                    latestClock.getAndSet(null)?.let { AudioIpcTransport.writeEvent(output, it) }
                    latestVisualizer.getAndSet(null)?.let{frame->if(visualizerPolicy.get()?.let{it.enabled&&it.generation==frame.generation}==true)AudioIpcTransport.writeEvent(output,frame)}
                }
            } catch (_: Exception) { running.set(false) }
        }, "RiffWorkerEvents").apply { isDaemon = true; start() }
        try {
            // Audit W9: scratch files a killed worker left behind.
            runCatching{AudioScratch.reclaim(File(DesktopPaths.root,"audio-cache"))}
            val streamingPolicy=DesktopStreamingPolicyState()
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
                reliable.offer(AudioIpcTransport.IpcMessage.Event(AudioEvent.Fault(sequence,0,"ACCOUNT_SESSION_EXPIRED","YouTube Music refused the playback request",true,owner,sequence)))
            }, { event ->
                reliable.offer(AudioIpcTransport.IpcMessage.Event(event))
            }).use { sessions ->
            DesktopAudioRuntime({ event -> when (event) {
                is AudioEvent.ClockAnchor -> latestClock.set(event)
                is AudioEvent.VisualizerFrame -> latestVisualizer.set(event)
                else -> check(reliable.offer(AudioIpcTransport.IpcMessage.Event(event))) { "Worker event queue full" }
            } }, decoderFactory = PcmDecoderFactory { source ->
                val account=accountAudioTicket(source)
                val live=liveTicketId(source)
                // Desktop live streams: their own HLS reader feeds the same decoder; the song branches below are unchanged.
                if(live!=null) FfmpegPcmDecoder(kotlinx.coroutines.runBlocking { provider.openLive(live) })
                else if(account!=null) timedDecoder(sessions.open(account.first,account.second))
                else if(source.startsWith("youtube:")) timedDecoder(kotlinx.coroutines.runBlocking { provider.openAudio(source.removePrefix("youtube:")) })
                else FfmpegPcmDecoder(source)
            },streamingPolicy=streamingPolicy,musicSessions=sessions,songShapes=shapes,lookAhead={ source ->
                // Startup plan Phase 5: the provider runs the lookup on its own threads.
                val account=accountAudioTicket(source)
                if(account!=null) sessions.lookAhead(account.first,account.second)
                else if(source.startsWith("youtube:")) provider.lookAhead(source.removePrefix("youtube:"))
            }).use { runtime ->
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
                        fun deliver(result:AudioResult){if(delivered.compareAndSet(false,true))check(reliable.offer(AudioIpcTransport.IpcMessage.Result(result),2,java.util.concurrent.TimeUnit.SECONDS))}
                        val task=object:java.util.concurrent.FutureTask<Unit>(java.util.concurrent.Callable{deliver(runtime.execute(command));Unit}){
                            override fun done(){if(isCancelled)deliver(AudioResult(command.requestId,false,0,"Audio operation was superseded"))}
                        }
                        activeOperation=task;longOperations.execute(task);continue
                    }
                    if((command is AudioCommand.WatchOutput||command is AudioCommand.SetBlend||command is AudioCommand.SetSkipEndSilence||command is AudioCommand.SetStreamingPolicy||command is AudioCommand.ListOutputDevices||command is AudioCommand.SetOutputDevice)&&handshake) {
                        try {configuration.execute{val result=runtime.execute(command);check(reliable.offer(AudioIpcTransport.IpcMessage.Result(result),2,java.util.concurrent.TimeUnit.SECONDS))}}
                        catch(_:java.util.concurrent.RejectedExecutionException){reliable.offer(AudioIpcTransport.IpcMessage.Result(AudioResult(command.requestId,false,0,"Audio configuration queue is busy")))}
                        continue
                    }
                    if((command is AudioCommand.ProbeMedia||command is AudioCommand.AcquireSingSource) && handshake) {
                        try {metadata.execute{val result=runtime.execute(command);check(reliable.offer(AudioIpcTransport.IpcMessage.Result(result),2,java.util.concurrent.TimeUnit.SECONDS))}}
                        catch(_:java.util.concurrent.RejectedExecutionException){reliable.offer(AudioIpcTransport.IpcMessage.Result(AudioResult(command.requestId,false,0,"Metadata probe queue is busy")))}
                        continue
                    }
                    if(handshake&&command is AudioCommand.SetPlaying){
                        val finish=runtime.beginSetPlaying(command)
                        transportWaits.execute{check(reliable.offer(AudioIpcTransport.IpcMessage.Result(finish()),2,java.util.concurrent.TimeUnit.SECONDS))}
                        continue
                    }
                    val result = if (!handshake && command !is AudioCommand.Handshake) AudioResult(command.requestId, false, 0, "Handshake required")
                        else runtime.execute(command)
                    if (command is AudioCommand.Handshake) handshake = result.success
                    check(reliable.offer(AudioIpcTransport.IpcMessage.Result(result), 2, java.util.concurrent.TimeUnit.SECONDS))
                    if (command is AudioCommand.Shutdown) break
                }
                } finally {configuration.shutdownNow();configuration.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS)}
            }
            }
            }
            }
        } catch (t: Throwable) { System.err.println("RIFF_WORKER_FAILED ${t.javaClass.simpleName}") }
        finally { configuration.shutdownNow();configuration.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS);activeOperation?.cancel(true);longOperations.shutdownNow();longOperations.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS);metadata.shutdownNow();metadata.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS);running.set(false); writer.join(3000); output.flush() }
    }
}