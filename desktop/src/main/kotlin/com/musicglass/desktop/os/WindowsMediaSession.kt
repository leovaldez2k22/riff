package com.musicglass.desktop

import com.sun.jna.*
import com.sun.jna.ptr.LongByReference
import java.io.File
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.Flow

/** Shuffle and Repeat carry the overlay's requested value in [MediaRequest.positionMs]: shuffle 0/1, repeat 0 none, 1 track, 2 list. */
internal enum class MediaAction { Play, Pause, Toggle, Next, Previous, Stop, Seek, Shuffle, Repeat }
internal data class MediaRequest(val action: MediaAction, val positionMs: Long=0, val generation: Long=-1)
internal sealed interface MediaCapability {
    data object Unbound : MediaCapability
    data object Active : MediaCapability
    data class Unavailable(val reason: String) : MediaCapability
    data object Closed : MediaCapability
}
internal data class WindowsMediaSnapshot(
    val title: String, val artist: String, val album: String, val durationMs: Long, val positionMs: Long,
    val status: OSPlaybackStatus, val buffering: Boolean=false, val canSeek: Boolean=true,
    val canNext: Boolean=true, val canPrevious: Boolean=true, val generation: Long=0,
    /** The Windows overlay's Shuffle and Repeat buttons (parity register, MusicPlaybackService (2)): repeat 0 none, 1 track, 2 list. */
    val shuffle: Boolean=false, val repeat: Int=0
)
internal interface WindowsMediaSession : AutoCloseable {
    val requests: Flow<MediaRequest>
    val capability: StateFlow<MediaCapability>
    fun bind(hwnd: Long)
    fun publish(snapshot: WindowsMediaSnapshot)
    fun setArtwork(file: File?, generation: Long)
}

/** Every bridge call, including creation and teardown, runs on one COM MTA owner. */
internal class NativeWindowsMediaSession : WindowsMediaSession {
    private interface Api : Library {
        fun rw_session_create(hwnd: Long, callback: Events, session: LongByReference): Int
        fun rw_session_publish(session: Long,title: WString,artist: WString,album: WString,duration: Long,position: Long,status: Int,seek: Int,next: Int,previous: Int,generation: Long): Int
        fun rw_session_set_art(session: Long,path: WString,generation: Long): Int
        fun rw_session_set_modes(session: Long,shuffle: Int,repeat: Int): Int
        fun rw_session_close(session: Long): Int
    }
    private interface Events : Callback { fun invoke(command: Int,value: Long,generation: Long) }
    private val events=MutableSharedFlow<MediaRequest>(extraBufferCapacity=128)
    override val requests: Flow<MediaRequest> = events
    private val mutableCapability=MutableStateFlow<MediaCapability>(MediaCapability.Unbound)
    override val capability: StateFlow<MediaCapability> = mutableCapability
    private val executor=Executors.newSingleThreadExecutor { r -> Thread(r,"RiffMediaSession").apply { isDaemon=true } }
    private var owner: Thread?=null
    private var handle=0L
    private var window=0L
    @Volatile private var latest: WindowsMediaSnapshot?=null
    private val publishQueued=AtomicBoolean()
    private var api: Api?=null
    private var modes: Pair<Boolean,Int>?=null
    private var modesSupported=true
    private val closed=AtomicBoolean()
    private val overflowed=AtomicBoolean()
    private val callback=object : Events {
        override fun invoke(command: Int,value: Long,generation: Long) {
            val action=when(command) {1->MediaAction.Play;2->MediaAction.Pause;3->MediaAction.Toggle;4->MediaAction.Next;5->MediaAction.Previous;6->MediaAction.Stop;7->MediaAction.Seek;8->MediaAction.Shuffle;9->MediaAction.Repeat;else->return}
            if(!events.tryEmit(MediaRequest(action,value,generation))&&overflowed.compareAndSet(false,true))submit {
                if(handle!=0L)checked(library().rw_session_close(handle))
                handle=0;window=0
                mutableCapability.value=MediaCapability.Unavailable("Media request queue overflow")
            }
        }
    }
    private fun submit(block: () -> Unit) {
        if(closed.get()) return
        try {executor.execute {
            owner=Thread.currentThread()
            try { block() } catch(error:Throwable) {
                System.err.println("Windows media session: ${error.message}")
                if(handle!=0L)runCatching { library().rw_session_close(handle) }
                handle=0;window=0
                mutableCapability.value=MediaCapability.Unavailable("Windows media controls are unavailable")
            }
        }}catch(error:RejectedExecutionException){if(!closed.get())throw error}
    }
    private fun library(): Api = api ?: run {
        check(System.getProperty("os.name").startsWith("Windows")) { "Windows is required" }
        val configured=System.getProperty("riff.windows.native.dir") ?: System.getProperty("riff.native.dir")
        val directory=File(configured ?: "desktop/build/native").canonicalFile
        val file=File(directory,"riff_windows.dll")
        check(file.isFile) { "Windows bridge library is missing" }
        Native.load(file.absolutePath,Api::class.java).also { api=it }
    }
    private fun checked(result: Int) { check(result>=0) { "SMTC HRESULT 0x${result.toUInt().toString(16)}" } }
    override fun bind(hwnd: Long) = submit {
        require(hwnd!=0L)
        if(window==hwnd && handle!=0L) return@submit
        if(handle!=0L) { checked(library().rw_session_close(handle));handle=0 }
        val result=LongByReference()
        checked(library().rw_session_create(hwnd,callback,result))
        handle=result.value;window=hwnd;modes=null
        mutableCapability.value=MediaCapability.Active
        latest?.let(::publishOnOwner)
    }
    override fun publish(snapshot: WindowsMediaSnapshot) {
        latest=snapshot
        if(publishQueued.compareAndSet(false,true))submit {
            publishQueued.set(false)
            latest?.let { if(handle!=0L)publishOnOwner(it) }
        }
    }
    private fun publishOnOwner(value: WindowsMediaSnapshot) {
        val status=if(value.buffering)3 else when(value.status){OSPlaybackStatus.STOPPED->0;OSPlaybackStatus.PAUSED->1;OSPlaybackStatus.PLAYING->2}
        checked(library().rw_session_publish(handle,WString(value.title.take(16384)),WString(value.artist.take(16384)),WString(value.album.take(16384)),
            value.durationMs.coerceIn(0,Long.MAX_VALUE/10000),value.positionMs.coerceIn(0,Long.MAX_VALUE/10000),status,
            if(value.canSeek)1 else 0,if(value.canNext)1 else 0,if(value.canPrevious)1 else 0,value.generation))
        val wanted=value.shuffle to value.repeat.coerceIn(0,2)
        if(modesSupported&&modes!=wanted){
            // An older bridge DLL lacks the export: the overlay keeps working without the two buttons.
            try{checked(library().rw_session_set_modes(handle,if(wanted.first)1 else 0,wanted.second));modes=wanted}
            catch(_:UnsatisfiedLinkError){modesSupported=false}
        }
    }
    override fun setArtwork(file: File?,generation: Long) = submit {
        if(handle!=0L) checked(library().rw_session_set_art(handle,WString(file?.canonicalPath.orEmpty()),generation))
    }
    fun awaitIdle() { executor.submit {}.get(10,TimeUnit.SECONDS) }
    override fun close() {
        if(!closed.compareAndSet(false,true))return
        val cleanup=Runnable {
            try { if(handle!=0L) checked(library().rw_session_close(handle)) }
            finally { handle=0;window=0;mutableCapability.value=MediaCapability.Closed }
        }
        try {if(Thread.currentThread()===owner) cleanup.run() else executor.submit(cleanup).get(10,TimeUnit.SECONDS)}
        finally {executor.shutdown()}
    }
}

/** Only opposite-source duplicates are suppressed; rapid presses from the same source remain distinct. */
internal class MediaCommandRouter(private val sink: (MediaRequest) -> Unit,private val now: () -> Long=System::nanoTime) {
    private val last=mutableMapOf<MediaAction,Pair<Boolean,Long>>()
    @Synchronized fun accept(request: MediaRequest,fromAppCommand: Boolean=false): Boolean {
        val time=now()
        val counterparts=when(request.action) {
            MediaAction.Toggle->setOf(MediaAction.Toggle,MediaAction.Play,MediaAction.Pause)
            MediaAction.Play->setOf(MediaAction.Play,MediaAction.Toggle)
            MediaAction.Pause->setOf(MediaAction.Pause,MediaAction.Toggle)
            else->setOf(request.action)
        }
        if(counterparts.any { action -> last[action]?.let { (source,timestamp) ->
            source!=fromAppCommand && time-timestamp in 0..50_000_000L
        }==true })return false
        last[request.action]=fromAppCommand to time;sink(request);return true
    }

    fun onAppCommand(command: Int): Boolean {
        val action=when(command){14->MediaAction.Toggle;46->MediaAction.Play;47->MediaAction.Pause;13->MediaAction.Stop;11->MediaAction.Next;12->MediaAction.Previous;else->return false}
        accept(MediaRequest(action),true);return true
    }
}
