package com.musicglass.desktop

import com.musicglass.desktop.automix.fft
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.*

/** Single mixer writer, bounded nonblocking snapshot reader. Retired rings are never reused. */
internal class DesktopVisualizerTap {
    private class Ring {
        val samples=FloatArray(2048)
        @Volatile var stamp=0L
        @Volatile var written=0L
    }
    @Volatile private var ring:Ring?=null
    @Volatile private var sleeping=false
    @Volatile internal var onWake:(()->Unit)?=null
    val active get()=ring!=null
    internal val writtenFrames get()=ring?.written?:0L
    fun start(){sleeping=false;ring=Ring()}
    fun stop(){sleeping=false;ring=null}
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
    init {
        tap.onWake={if(!closed&&enabled){try{worker.execute{resumeIfIdle()}}catch(_:Exception){}}}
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
        task?.cancel(false);task=null;tap.stop()
        bars=null;window=null;shown=null;seen=0;emittedSilent=false
        generation=value.generation;enabled=value.enabled
        if(enabled){
            bars=DesktopSpectrumBars();window=FloatArray(1024);shown=FloatArray(24);tap.start()
            task=worker.scheduleWithFixedDelay({tick()},34,34,TimeUnit.MILLISECONDS)
        }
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
        closed=true;enabled=false;tap.onWake=null;task?.cancel(false);task=null;tap.stop();bars=null;window=null;shown=null
        worker.shutdownNow()
    }
}
