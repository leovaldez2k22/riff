package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import com.musicglass.desktop.automix.fft
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.*

/**
 * Single mixer writer, bounded nonblocking snapshot reader. Retired rings are never reused.
 *
 * UI-18 / T5.1: the ring is shared by every reader (the visualizer worker and the Riff+ bass pulse), so start and stop
 * are reference counted. The ring is created by the first [acquire] and retired by the last [release]; a reader can no
 * longer clobber another one by stopping while it still reads.
 */
internal class DesktopVisualizerTap {
    private class Ring {
        val samples=FloatArray(2048)
        @Volatile var stamp=0L
        @Volatile var written=0L
    }
    private val refs=Any()
    private var readers=0
    @Volatile private var ring:Ring?=null
    @Volatile private var sleeping=false
    @Volatile internal var onWake:(()->Unit)?=null
    val active get()=ring!=null
    /** How many readers hold the ring; readable without taking the lock through [readerCount]. */
    val readerCount:Int get()=synchronized(refs){readers}
    internal val writtenFrames get()=ring?.written?:0L

    /**
     * Takes one reader's hold on the ring. The first hold wakes the mixer thread; later holds reuse the same ring so one
     * reader's stop cannot silence another.
     */
    fun acquire(){
        synchronized(refs){
            readers++
            if(readers==1){sleeping=false;ring=Ring()}
        }
    }
    /** Drops one reader's hold. The last one retires the ring; extra releases are harmless. */
    fun release(){
        synchronized(refs){
            if(readers==0)return
            readers--
            if(readers==0){sleeping=false;ring=null}
        }
    }
    /** Kept for callers and tests that hold the tap directly; it is the first [acquire]. */
    fun start(){synchronized(refs){if(readers==0){readers=1;sleeping=false;ring=Ring()}else{sleeping=false;if(ring==null)ring=Ring()}}}
    /** Drops every reader's hold (mixer shutdown, worker restart); a later [acquire] begins again. */
    fun stop(){synchronized(refs){readers=0;sleeping=false;ring=null}}
    internal fun sleep(){sleeping=true}
    /** Reads only the accepted, post-mix stereo frames. No locks or allocations on the mixer thread. */
    fun feed(pcm:FloatArray,offsetFrames:Int,frames:Int){
        val target=ring?:return
        target.stamp++
        var at=(target.written%2048).toInt()
        var offset=offsetFrames*2
        repeat(frames){
            target.samples[at]=(pcm[offset]+pcm[offset+1])*.5f
            offset+=2;at=(at+1)%2048
        }
        target.written+=frames
        target.stamp++
        if(sleeping&&frames>0){
            sleeping=false
            onWake?.invoke()
        }
    }
    /** A copy is accepted only if the writer stayed outside it. Stale/torn windows are dropped. */
    fun latest(out:FloatArray):Long{
        require(out.size<=2048)
        val source=ring?:return 0
        repeat(3){
            val stamp=source.stamp
            if(stamp and 1L!=0L)return@repeat
            val end=source.written
            if(end==0L)return 0
            var at=((end-out.size)%2048+2048).toInt()%2048
            for(i in out.indices){out[i]=source.samples[at];at=(at+1)%2048}
            if(source.stamp==stamp&&ring===source)return end
        }
        return 0
    }
}

/** Android SpectrumBars band rules, using desktop's existing shared radix-2 FFT. */
internal class DesktopSpectrumBars {
    val size=1024
    val levels=FloatArray(24)
    private val re=DoubleArray(size)
    private val im=DoubleArray(size)
    private val hann=DoubleArray(size){.5-.5*cos(2*PI*it/(size-1))}
    fun compute(window:FloatArray,sampleRate:Int=48000):FloatArray{
        require(window.size>=size&&sampleRate>0)
        for(i in 0 until size){re[i]=window[i]*hann[i];im[i]=0.0}
        fft(re,im)
        val binHz=sampleRate.toDouble()/size
        for(b in levels.indices){
            val lo=40.0*400.0.pow(b/24.0);val hi=40.0*400.0.pow((b+1)/24.0)
            val from=(lo/binHz).toInt().coerceIn(1,size/2-1)
            val to=(hi/binHz).toInt().coerceIn(from,size/2-1)
            var peak=0.0
            for(k in from..to)peak=maxOf(peak,sqrt(re[k]*re[k]+im[k]*im[k]))
            val db=20*log10((peak/(size/4.0)).coerceAtLeast(1e-9))
            levels[b]=((db+60)/60).toFloat().coerceIn(0f,1f)
        }
        return levels
    }
}

internal fun checkedVisualizerFrame(frame:AudioEvent.VisualizerFrame):AudioEvent.VisualizerFrame{
    require(frame.generation>0&&frame.sequenceNumber>0&&frame.timelineEpoch>=0)
    require(frame.levels.size==24&&frame.levels.all{it.isFinite()&&it in 0f..1f})
    return frame
}

/** All FFT, smoothing, frame allocations and delivery run outside the real-time mixer. */
internal class DesktopVisualizer(private val emit:(AudioEvent.VisualizerFrame)->Unit,private val epoch:()->Long={0},val tap:DesktopVisualizerTap=DesktopVisualizerTap()):AutoCloseable {
    private val worker=Executors.newSingleThreadScheduledExecutor{r->Thread(r,"RiffVisualizer").apply{isDaemon=true;priority=Thread.MIN_PRIORITY}}
    private var task:java.util.concurrent.ScheduledFuture<*>?=null
    private var generation=0L
    private var enabled=false
    private var closed=false
    private var sequence=0L
    private var seen=0L
    private var bars:DesktopSpectrumBars?=null
    private var window:FloatArray?=null
    private var shown:FloatArray?=null
    private var emittedSilent=false
    /** The last 24 levels, for the draw-phase reader (UI-18) and tests; same instance, never equal policy. */
    private val latestLevels=mutableStateOf(FloatArray(24),neverEqualPolicy())
    val levels:State<FloatArray> get()=latestLevels
    /** Ref-counted holds from consumers other than [configure] (Riff+ bass pulse). */
    private var externalRefs=0
    private var configured=false
    init {
        tap.onWake={if(!closed&&enabled){try{worker.execute{resumeIfIdle()}}catch(_:Exception){}}}
    }
    /**
     * Takes one external hold on the mixer tap. The first hold creates the ring; a later [configure] adds its own.
     * Every [acquire] must be paired with a [release].
     */
    fun acquire(){
        synchronized(this){if(closed)return;tap.acquire();externalRefs++}
    }
    fun release(){
        synchronized(this){
            if(externalRefs<=0)return
            externalRefs--;tap.release()
        }
    }
    private fun acquireConfigured(){
        if(configured)return
        tap.acquire();configured=true
    }
    private fun releaseConfigured(){
        if(!configured)return
        configured=false;tap.release()
    }
    @Synchronized private fun resumeIfIdle(){
        if(!enabled||closed||task!=null)return
        emittedSilent=false
        task=worker.scheduleWithFixedDelay({tick()},0,34,TimeUnit.MILLISECONDS)
    }
    @Synchronized fun configure(value:AudioCommand.SetVisualizer){
        require(value.generation>0);check(!closed)
        if(value.generation<generation)return
        if(value.generation==generation&&value.enabled==enabled)return
        task?.cancel(false);task=null
        releaseConfigured()
        bars=null;window=null;shown=null;seen=0;emittedSilent=false
        generation=value.generation;enabled=value.enabled
        publishLevels(0f)
        if(enabled){
            bars=DesktopSpectrumBars();window=FloatArray(1024);shown=FloatArray(24);acquireConfigured()
            task=worker.scheduleWithFixedDelay({tick()},34,34,TimeUnit.MILLISECONDS)
        }
    }
    private fun publishLevels(decay:Float){
        val state=latestLevels.value
        if(decay<=0f)state.fill(0f) else for(i in state.indices)state[i]=(state[i]*decay).coerceAtLeast(0f)
        // Never-equal: the same array is published again so a draw-phase reader redraws without recomposing.
        latestLevels.value=state
    }
    @Synchronized private fun tick(){
        if(!enabled||closed)return
        val count=tap.latest(checkNotNull(window))
        val hasNewAudio=count>0&&count!=seen
        val target=if(hasNewAudio)checkNotNull(bars).compute(checkNotNull(window))else null
        if(count>0)seen=count
        val values=checkNotNull(shown)
        var anyNonZero=false
        for(i in values.indices){
            val next=maxOf(target?.get(i)?:0f,values[i]*.85f)
            val clamped=if(next<1e-4f)0f else next
            values[i]=clamped
            if(clamped>0f)anyNonZero=true
        }
        val published=latestLevels.value
        for(i in values.indices)published[i]=values[i]
        latestLevels.value=published
        if(!hasNewAudio&&!anyNonZero){
            if(!emittedSilent){
                emittedSilent=true
                emit(AudioEvent.VisualizerFrame(++sequence,epoch(),generation,values.toList()))
            }
            // C3-03: pause the 34 ms timer while silent/paused; tap.feed() wakes it with zero allocation.
            task?.cancel(false);task=null
            tap.sleep()
            if(tap.writtenFrames!=seen){
                emittedSilent=false
                task=worker.scheduleWithFixedDelay({tick()},34,34,TimeUnit.MILLISECONDS)
            }
            return
        }
        emittedSilent=false
        emit(AudioEvent.VisualizerFrame(++sequence,epoch(),generation,values.toList()))
    }
    @Synchronized override fun close(){
        if(closed)return
        closed=true;enabled=false;tap.onWake=null;task?.cancel(false);task=null
        repeat(externalRefs){tap.release()};externalRefs=0
        releaseConfigured()
        bars=null;window=null;shown=null
        worker.shutdownNow()
    }
}

/**
 * T5.1: one reference count per audio bridge for "someone needs visualizer frames". The strip and the Riff+ bass pulse
 * both acquire it, so one closing no longer silences the other through the bridge's single boolean.
 */
internal class DesktopVisualizerDemand internal constructor(private val bridge:DesktopAudioBridge) {
    private val lock=Any()
    private var readers=0
    fun acquire(){
        synchronized(lock){if(readers++==0)bridge.setVisualizerEnabled(true)}
    }
    fun release(){
        synchronized(lock){
            if(readers==0)return
            if(--readers==0)bridge.setVisualizerEnabled(false)
        }
    }
}

private val visualizerDemands=java.util.WeakHashMap<DesktopAudioBridge,DesktopVisualizerDemand>()
private val visualizerDemandLock=Any()
internal fun visualizerDemandFor(bridge:DesktopAudioBridge):DesktopVisualizerDemand=
    synchronized(visualizerDemandLock){visualizerDemands.getOrPut(bridge){DesktopVisualizerDemand(bridge)}}

/**
 * UI-18: the bridge's 29 Hz frames copied into one reusable array. The returned [State] is read only inside a draw
 * lambda, so 29 frames a second schedule a redraw and never a recomposition or a `List(24)` allocation.
 */
@Composable
internal fun rememberVisualizerLevels(frames:StateFlow<AudioEvent.VisualizerFrame?>?):State<FloatArray>{
    val state=remember{mutableStateOf(FloatArray(24),neverEqualPolicy())}
    LaunchedEffect(frames){
        val sink=state.value
        if(frames==null){sink.fill(0f);state.value=sink;return@LaunchedEffect}
        frames.collect{frame->
            val levels=frame?.levels
            if(levels==null)for(i in sink.indices)sink[i]=0f
            else for(i in sink.indices)sink[i]=(levels.getOrNull(i)?:0f).coerceIn(0f,1f)
            state.value=sink
        }
    }
    return state
}
