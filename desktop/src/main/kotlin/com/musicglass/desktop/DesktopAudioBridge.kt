package com.musicglass.desktop

import java.io.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Persistent worker connection. A missing/crashed worker never selects in-process playback. */
internal class DesktopAudioBridge(
    private val workerClassPath:String=System.getProperty("java.class.path"),
    private val runtimeFactory: (((AudioEvent) -> Unit) -> DesktopAudioRuntime)? = null,
    /** Sees every command before it is sent. Tests count with it (PLAN.md Task 2.10); production passes nothing. */
    private val onCommand: (AudioCommand) -> Unit = {},
    private val workerMainClass:String="com.musicglass.desktop.AudioWorkerMain",
    private val inspectLaunch:((ProcessBuilder)->Unit)?=null,
    /** Child fixtures can omit the native path without changing the parent JVM property. */
    private val workerNativeDirectory: () -> String? = { checkNotNull(System.getProperty("riff.native.dir")) },
    /**
     * AUDIO-12 test seam: how a replaced worker process is stopped. It runs outside the lifecycle lock, so a device or
     * process that takes seconds to die cannot block a command on the new connection.
     */
    private val stopWorkerProcess:(Process)->Unit = { process ->
        process.destroy()
        if(!process.waitFor(2,TimeUnit.SECONDS))process.destroyForcibly().waitFor(2,TimeUnit.SECONDS)
    },
) : AutoCloseable {
    private val desiredSing=java.util.concurrent.atomic.AtomicReference<AudioCommand.SetSing?>()
    fun setSingPolicy(enabled:Boolean,generation:Long){
        require(generation>0)
        val command=AudioCommand.SetSing(nextId(),generation,enabled)
        while(true){val old=desiredSing.get();if(old!=null&&old.generation>=generation)return;if(desiredSing.compareAndSet(old,command))break}
        if(connected)post(command)
    }
    private val visualizerGuard=Any()
    private var visualizerGeneration=0L
    private var visualizerEnabled=false
    private val mutableVisualizer=MutableStateFlow<AudioEvent.VisualizerFrame?>(null)
    val visualizer:StateFlow<AudioEvent.VisualizerFrame?> = mutableVisualizer
    fun setVisualizerEnabled(enabled:Boolean){
        val command=synchronized(visualizerGuard){
            if(visualizerEnabled==enabled)return
            visualizerEnabled=enabled;visualizerGeneration++;mutableVisualizer.value=null
            AudioCommand.SetVisualizer(nextId(),visualizerGeneration,enabled)
        }
        if(connected)post(command)
    }
    private fun afterCommand(command:AudioCommand,result:AudioResult):AudioResult{
        if(command is AudioCommand.Handshake&&result.success){
            desiredSing.get()?.let{sendCommand(it)}
            val replay=synchronized(visualizerGuard){if(visualizerEnabled)AudioCommand.SetVisualizer(nextId(),visualizerGeneration,true)else null}
            replay?.let{sendCommand(it)}
        }
        return result
    }
    private val ids = AtomicLong()
    private val pending = ConcurrentHashMap<Long, CompletableFuture<AudioResult>>()
    /** Which connection each waiting request was written to, so losing or replacing that connection fails it at once. */
    private val pendingOn = ConcurrentHashMap<Long, Long>()
    /** Owner, 21 November 2026: a request whose connection another thread replaced before it was answered. */
    private class ConnectionReplaced : IOException("Audio worker restarted before it answered")
    private fun failPendingOn(connection: Long, error: () -> IOException) {
        pendingOn.entries.filter { it.value == connection }.forEach { (id, _) ->
            pendingOn.remove(id); pending.remove(id)?.completeExceptionally(error())
        }
    }
    private val lifecycle = Any()
    private val writeLock = Any()
    @Volatile private var closed = false
    private var worker: Process? = null
    private var generation = 0L
    val connectionGeneration:Long get()=synchronized(lifecycle){generation}
    /**
     * Owner, 21 November 2026 (the clock stuck at 0:00 while music played): the connection's number and when it started,
     * readable without the lifecycle lock, so the host's actor can tell a new worker (whose timeline starts again at 1)
     * without waiting on a restart.
     */
    @Volatile var liveGeneration=0L; private set
    @Volatile var connectionStartedNanos=0L; private set
    private fun published(){ liveGeneration=generation; connectionStartedNanos=System.nanoTime() }
    val connected:Boolean get()=synchronized(lifecycle){local!=null||worker?.isAlive==true}
    val workerPid: Long? get() = worker?.pid()
    private var output: DataOutputStream? = null
    private var local: DesktopAudioRuntime? = null
    private val mutableOutputRoutes=kotlinx.coroutines.flow.MutableSharedFlow<AudioEvent.OutputRoute>(
        replay=1,extraBufferCapacity=128,onBufferOverflow=kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val outputRoutes:kotlinx.coroutines.flow.SharedFlow<AudioEvent.OutputRoute> = mutableOutputRoutes
    private val mutableClock = MutableStateFlow<AudioEvent.ClockAnchor?>(null)
    val clockAnchor: StateFlow<AudioEvent.ClockAnchor?> = mutableClock
    private val mutableTransition = MutableStateFlow<AudioEvent.TrackTransition?>(null)
    val trackTransition: StateFlow<AudioEvent.TrackTransition?> = mutableTransition
    private val mutableFault = MutableStateFlow<AudioEvent.Fault?>(null)
    val faultEvent: StateFlow<AudioEvent.Fault?> = mutableFault
    // Faults are reliable events: a later decoder fault must not conflate away the session-expiry report.
    private val mutableFaultEvents=kotlinx.coroutines.flow.MutableSharedFlow<AudioEvent.Fault?>(replay=1,extraBufferCapacity=64)
    val faultEvents:kotlinx.coroutines.flow.SharedFlow<AudioEvent.Fault?> = mutableFaultEvents
    /**
     * AUDIO-07: fault reports that had to be dropped because nothing collects [faultEvents] fast enough. Before, a full
     * buffer threw on the worker reader thread, which then reported a false `WORKER_LOST` and restarted a healthy worker.
     */
    private val faultDrops=java.util.concurrent.atomic.AtomicLong()
    val droppedFaultEvents:Long get()=faultDrops.get()
    private val mutableBuffering=MutableStateFlow<AudioEvent.BufferingState?>(null)
    val bufferingState:StateFlow<AudioEvent.BufferingState?> = mutableBuffering
    /** R3.17: how far the current entry is loaded, for the seek bar's layer; null until the worker reports one. */
    private val mutableLoaded=MutableStateFlow<Long?>(null)
    val loadedPositionMs:StateFlow<Long?> = mutableLoaded
    /** PLAN.md Task 2.10: requests for a source; DROP_OLDEST prevents burst saturation from aborting the IPC reader as WORKER_LOST. */
    private val mutableNeedSource = kotlinx.coroutines.flow.MutableSharedFlow<AudioEvent.NeedSource>(
        extraBufferCapacity = 256,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val needSource: kotlinx.coroutines.flow.SharedFlow<AudioEvent.NeedSource> = mutableNeedSource
    private val mutablePlayback = MutableStateFlow<AudioEvent.PlaybackStateChanged?>(null)
    val playbackState: StateFlow<AudioEvent.PlaybackStateChanged?> = mutablePlayback
    class WorkerCookieRotation(val connection: Long, val event: AudioEvent.MusicCookiesRotated)
    private val mutableCookieRotations = kotlinx.coroutines.flow.MutableSharedFlow<WorkerCookieRotation>(extraBufferCapacity = 64)
    val cookieRotations: kotlinx.coroutines.flow.SharedFlow<WorkerCookieRotation> = mutableCookieRotations

    private fun event(value: AudioEvent, sourceGeneration: Long = liveGeneration) {
        when (value) {
            is AudioEvent.VisualizerFrame -> synchronized(visualizerGuard){if(visualizerEnabled&&value.generation==visualizerGeneration)mutableVisualizer.value=checkedVisualizerFrame(value)}
            // AUDIO-07: a full route buffer drops its oldest entry (DROP_OLDEST), which `tryEmit` always accepts.
            is AudioEvent.OutputRoute -> mutableOutputRoutes.tryEmit(checkedOutputRoute(value))
            is AudioEvent.ClockAnchor -> {if(value.currentEntryId!=mutableClock.value?.currentEntryId)mutableLoaded.value=null;mutableClock.value = value}
            is AudioEvent.TrackTransition -> mutableTransition.value = value
            is AudioEvent.Fault -> {mutableFault.value=value;if(!mutableFaultEvents.tryEmit(value))faultDrops.incrementAndGet()}
            is AudioEvent.PlaybackStateChanged -> mutablePlayback.value = value
            is AudioEvent.BufferingState -> {mutableBuffering.value=value;mutableLoaded.value=value.bufferedPositionMs.takeIf{it>0}}
            is AudioEvent.MusicCookiesRotated -> mutableCookieRotations.tryEmit(WorkerCookieRotation(sourceGeneration, value))
            is AudioEvent.NeedSource -> mutableNeedSource.tryEmit(value)
            else -> Unit
        }
    }
    private fun ensureWorker() = synchronized(lifecycle) {
        check(!closed) { "Audio bridge is closed" }
        if (runtimeFactory != null) { if (local == null) {local = runtimeFactory.invoke { event(it) };generation++;published()}; return@synchronized }
        if (worker?.isAlive == true) return@synchronized
        check(worker == null) { "Audio worker exited; recreate the connection before retrying" }
        val appExecutable = System.getProperty("jpackage.app-path")?.let(::File)
        val configured = System.getProperty("riff.worker.path")?.let(::File)
        val launcher = configured ?: appExecutable?.parentFile?.resolve("RiffAudioWorker${DesktopOs.executableSuffix}")
        val process = if (launcher != null) {
            check(launcher.isFile) { "Packaged audio worker launcher is missing" }
            ProcessBuilder(launcher.absolutePath,"--data-dir",DesktopPaths.root.absolutePath)
        } else {
            val java = File(System.getProperty("java.home"), "bin/java${DesktopOs.executableSuffix}")
            check(java.isFile) { "No packaged worker launcher or development Java launcher" }
            val args = mutableListOf(
                java.absolutePath,
                // Keep the ~43 MB live audio worker from defaulting to a 256 MB initial / 4 GB max heap on 16 GB+ PCs.
                "-Xms24m",
                "-Xmx256m",
                "-XX:+UseG1GC",
                "-XX:MaxHeapFreeRatio=30",
                "-XX:MinHeapFreeRatio=10",
                "-XX:G1PeriodicGCInterval=30000",
            )
            workerNativeDirectory()?.let { args += "-Driff.native.dir=$it" }
            args += listOf("-Driff.data.dir=${DesktopPaths.root.absolutePath}", "-cp", workerClassPath, workerMainClass)
            ProcessBuilder(args)
        }.also{inspectLaunch?.invoke(it)}.redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val connectionGeneration=++generation
        published()
        worker = process
        output = DataOutputStream(BufferedOutputStream(process.outputStream))
        Thread({
            try {
                DataInputStream(BufferedInputStream(process.inputStream)).use { input ->
                    while (!closed) when (val message = AudioIpcTransport.readMessage(input)) {
                        is AudioIpcTransport.IpcMessage.Result -> pending.remove(message.result.requestId)?.complete(message.result)
                        is AudioIpcTransport.IpcMessage.Event -> if(connectionGeneration==generation) event(message.event, connectionGeneration)
                    }
                }
            } catch (t: Exception) {
                if (!closed && connectionGeneration==generation) event(AudioEvent.Fault(ids.incrementAndGet(), 0, "WORKER_LOST", "Audio worker connection was lost", true))
                // Every request written to this connection fails now, even when another connection has replaced it:
                // before, those requests waited out their full timeout (up to 180 s) after a restart.
                failPendingOn(connectionGeneration) { IOException("Audio worker disconnected") }
            }
        }, "RiffWorkerReader").apply { isDaemon = true; start() }
    }
    /**
     * Sends [command] and waits for its result, at most [timeoutSeconds] (by default 5 s for Shutdown, 180 s for
     * LoadQueue, 120 s otherwise). PLAN.md Task 3.7: the host calls this only from its audio lane, never its actor.
     */
    fun sendCommand(command: AudioCommand, timeoutSeconds: Long? = null): AudioResult = try {
        onCommand(command)
        ensureWorker()
        local?.let { val on=connectionGeneration; return afterCommand(command,it.execute(command).copy(connection=on)) }
        if (command is AudioCommand.Handshake || command is AudioCommand.Shutdown)
            return afterCommand(command, checkNotNull(exchange(command, timeoutSeconds, needsHandshake = false)))
        // Owner, 21 November 2026 ("Handshake required"): the host restarts the worker from more than one thread (the
        // playback lane, and the Music session's sign-in checks). A command from one could reach a worker the other had
        // just started, before that worker's handshake, and the worker refused it. Every command now goes only to a
        // connection that has finished its handshake; if it has not, this handshakes first, whoever restarted it.
        // A request the restart cut off (ConnectionReplaced) goes again, once, on the new connection after its handshake.
        repeat(HANDSHAKE_ATTEMPTS) {
            exchange(command, timeoutSeconds, needsHandshake = true)?.let { return afterCommand(command, it) }
            synchronized(handshakeLock) {
                if (handshakeGeneration != connectionGeneration) {
                    ensureWorker()
                    val before = connectionGeneration
                    val handshake = sendCommand(AudioCommand.Handshake(nextId(), AudioProtocol.BUILD_ID, java.security.SecureRandom().nextLong()))
                    if (!handshake.success && connectionGeneration == before)
                        return AudioResult(command.requestId, false, 0, handshake.error ?: "Audio worker handshake failed")
                }
            }
        }
        AudioResult(command.requestId, false, 0, "Audio worker kept restarting")
    } catch (t: Exception) {
        AudioResult(command.requestId, false, 0, "Audio worker unavailable (${t.javaClass.simpleName})")
    }

    /** The connection whose handshake succeeded; commands other than Handshake and Shutdown go only to that one. */
    @Volatile private var handshakeGeneration = -1L
    private val handshakeLock = Any()

    /**
     * Writes [command] to the current worker and waits for its result. With [needsHandshake], returns null without writing
     * when the current connection has not finished its handshake. The check and the write happen under the lifecycle lock,
     * so a restart cannot slip in between them. A command the restart cut off returns null too, to be sent again.
     */
    private fun exchange(command: AudioCommand, timeoutSeconds: Long?, needsHandshake: Boolean): AudioResult? {
        val done = CompletableFuture<AudioResult>(); pending[command.requestId] = done
        try {
            val sentOn = synchronized(lifecycle) {
                if (needsHandshake && handshakeGeneration != generation) return null
                pendingOn[command.requestId] = generation
                synchronized(writeLock) { AudioIpcTransport.writeCommand(checkNotNull(output), command) }
                generation
            }
            val result = try {
                done.get(timeoutSeconds ?: when(command){is AudioCommand.Shutdown->5L;is AudioCommand.LoadQueue->180L;else->120L}, TimeUnit.SECONDS)
            } catch (e: ExecutionException) {
                if (needsHandshake && e.cause is ConnectionReplaced) return null
                throw e
            }
            if (command is AudioCommand.Handshake && result.success) handshakeGeneration = sentOn
            return result.copy(connection = sentOn)
        } finally { pending.remove(command.requestId); pendingOn.remove(command.requestId) }
    }

    private val postedVolume = java.util.concurrent.atomic.AtomicReference<AudioCommand.SetVolume?>()
    private val poster = Executors.newSingleThreadExecutor { r -> Thread(r, "RiffAudioPost").apply { isDaemon = true } }
    /**
     * PLAN.md Task 3.7: sends [command] without waiting, on its own thread, and drops the result. For commands that must
     * not queue behind a long operation (CancelPendingOperation) and for volume, where only the latest matters: a
     * volume posted while an earlier one waits replaces it. Nothing is sent when the worker isn't running. The
     * in-process runtime of tests runs it at once, so tests stay deterministic.
     */
    fun post(command: AudioCommand) {
        if (runtimeFactory != null) { sendCommand(command); return }
        if (command is AudioCommand.SetVolume && postedVolume.getAndSet(command) != null) return
        try {
            poster.execute {
                val next = if (command is AudioCommand.SetVolume) postedVolume.getAndSet(null) ?: return@execute else command
                if (synchronized(lifecycle) { closed || worker?.isAlive != true }) return@execute
                onCommand(next)
                runCatching { synchronized(writeLock) { AudioIpcTransport.writeCommand(checkNotNull(output), next) } }
            }
        } catch (_: RejectedExecutionException) {}
    }
    /** Fault recovery recreates only this app's owned worker; the controller replays durable intent paused. */
    fun restartWorker() {
        // AUDIO-12: the swap happens under the lifecycle lock; stopping the old process (destroy + waitFor can take
        // seconds) happens after it, so a concurrent command on the new connection never waits behind the old dying one.
        val oldProcess:Process?
        val oldLocal:DesktopAudioRuntime?
        synchronized(lifecycle) {
            check(!closed)
            failPendingOn(generation) { ConnectionReplaced() }
            generation++
            mutableVisualizer.value=null
            output?.runCatching { close() };output=null
            oldProcess=worker;oldLocal=local
            worker=null;local=null
            mutableClock.value=null;mutableBuffering.value=null;mutablePlayback.value=null;mutableFault.value=null;mutableFaultEvents.tryEmit(null)
            ensureWorker()
        }
        oldProcess?.let { process -> runCatching { stopWorkerProcess(process) } }
        // A half-closed old runtime must not fail a restart whose new connection is already live.
        runCatching { oldLocal?.close() }
    }
    fun nextId(): Long = ids.incrementAndGet()
    private companion object { const val HANDSHAKE_ATTEMPTS = 3 }
    override fun close() = synchronized(lifecycle) {
        if (closed) return@synchronized
        poster.shutdownNow()
        if (worker?.isAlive == true) sendCommand(AudioCommand.Shutdown(nextId()))
        closed = true; local?.close(); output?.close()
        worker?.let { if (!it.waitFor(5, TimeUnit.SECONDS)) { it.destroy(); if (!it.waitFor(2, TimeUnit.SECONDS)) it.destroyForcibly() } }
        pending.values.forEach { it.completeExceptionally(IOException("Audio bridge closed")) }; pending.clear()
    }
}