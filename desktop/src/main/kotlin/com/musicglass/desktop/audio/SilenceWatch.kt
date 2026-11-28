package com.musicglass.desktop

import com.musicglass.desktop.automix.SILENCE_DBFS
import kotlin.math.pow

internal const val SILENCE_BLOCK_MS=50
internal const val SILENCE_SKIP_AFTER_MS=1500L
internal const val SILENCE_WINDOW_MS=60000L
internal const val SILENCE_MIN_SAVED_MS=1000L
private const val SILENCE_SEEK_SLACK_MS=250L

/** Android's louder-channel RMS rule on the mixer's 48 kHz stereo Float32 input, before DSP. */
internal class FloatSilenceMeter {
    private val blockFrames=2400
    private val quietPower=10.0.pow(SILENCE_DBFS/10)
    private var left=0.0
    private var right=0.0
    private var inBlock=0
    private var quietUnits=0L
    var measuredFrames=0L;private set
    var lastAudibleFrame=-1L;private set
    val quietMs:Long get()=quietUnits/4800
    fun reset(){left=0.0;right=0.0;inBlock=0;quietUnits=0;measuredFrames=0;lastAudibleFrame=-1}
    fun measure(samples:FloatArray,frames:Int,rateUnits:Long=100){
        require(frames>=0&&frames<=samples.size/2&&rateUnits in 50..200)
        for(frame in 0 until frames){
            val a=samples[frame*2].toDouble();val b=samples[frame*2+1].toDouble()
            left+=if(a.isFinite())a*a else Double.POSITIVE_INFINITY
            right+=if(b.isFinite())b*b else Double.POSITIVE_INFINITY
            inBlock++;measuredFrames++
            if(inBlock==blockFrames)complete(rateUnits)
        }
    }
    /** Tail scans include the final partial block, so even a short hidden sound at EOF is retained. */
    fun finish(){if(inBlock>0)complete(100)}
    private fun complete(rateUnits:Long){
        if(maxOf(left,right)/inBlock<quietPower)quietUnits+=inBlock*rateUnits
        else{quietUnits=0;lastAudibleFrame=measuredFrames}
        left=0.0;right=0.0;inBlock=0
    }
}

/** Port of Android's final-silence rule; callers additionally exclude classical, active blends and sleep plans. */
internal fun shouldSkipEndSilence(enabled:Boolean,quietMs:Long,positionMs:Long,durationMs:Long,playing:Boolean,
    hasNext:Boolean,repeatOne:Boolean,skipItem:Boolean,soughtToMs:Long?,audibleEndMs:Long=-1):Boolean {
    if(!enabled||!playing||!hasNext||repeatOne||skipItem||durationMs<=0||positionMs>=durationMs)return false
    if(audibleEndMs>=0){
        if(durationMs-audibleEndMs<SILENCE_MIN_SAVED_MS)return false
        if(soughtToMs!=null&&soughtToMs>=audibleEndMs)return false
        return positionMs>=audibleEndMs
    }
    if(quietMs<SILENCE_SKIP_AFTER_MS)return false
    val quietFrom=positionMs-quietMs
    if(soughtToMs!=null&&quietFrom<=soughtToMs+SILENCE_SEEK_SLACK_MS)return false
    return quietFrom>=durationMs-minOf(durationMs/4,SILENCE_WINDOW_MS)
}
