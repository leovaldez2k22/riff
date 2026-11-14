package com.musicglass.desktop

/** Mutable timeline storage, owned only by the mixer thread. No span is allocated while rendering. */
internal class MixerSpan {
    var start=0L
    var end=0L
    var id=""
    var sourceFrame=0L
    var secondaryId:String?=null
    var secondaryStart=0L
    var cycle=0L
    var sleepGeneration=0L
    var sleepRemaining=0
    var secondaryPresented=true
    var secondaryUntilFrame=Long.MAX_VALUE
    var primaryStartedFrame=0L
    var secondaryStartedFrame=0L
    var rateUnits=100L
    var secondaryRateUnits=100L
    fun release(){id="";secondaryId=null}
}

/**
 * 350 ms (16,800 frames) of producer headroom plus the all-silence processor's maximum 100 ms
 * drain (4,800 frames) and one retained completed span need at most 21,601 slots, even if every
 * decoder read contains just one frame. The fixed 32,768 slots
 * cover that worst case. Consumed spans are pruned on each append, rather than waiting for a 10 Hz anchor.
 */
internal class MixerSpanRing(capacity:Int=32768) {
    init {require(capacity>=2)}
    private val slots=Array(capacity){MixerSpan()}
    private var head=0
    var size=0;private set
    val first:MixerSpan get(){check(size>0){"Timeline is empty"};return slots[head]}
    fun firstOrNull():MixerSpan?=if(size==0)null else slots[head]
    fun lastOrNull():MixerSpan?=if(size==0)null else slots[(head+size-1)%slots.size]
    fun addLast(start:Long,end:Long,id:String,sourceFrame:Long,secondaryId:String?=null,secondaryStart:Long=0,
        cycle:Long=0,sleepGeneration:Long=0,sleepRemaining:Int=0,rateUnits:Long=100,secondaryRateUnits:Long=100,primaryStartedFrame:Long=0,secondaryStartedFrame:Long=0,secondaryPresented:Boolean=true,secondaryUntilFrame:Long=Long.MAX_VALUE) {
        require(end>start)
        check(size<slots.size){"Unpresented audio exceeded the bounded timeline capacity"}
        val span=slots[(head+size)%slots.size]
        span.start=start;span.end=end;span.id=id;span.sourceFrame=sourceFrame
        span.secondaryId=secondaryId;span.secondaryStart=secondaryStart;span.cycle=cycle
        span.sleepGeneration=sleepGeneration;span.sleepRemaining=sleepRemaining
        span.rateUnits=rateUnits;span.secondaryRateUnits=secondaryRateUnits
        span.primaryStartedFrame=primaryStartedFrame;span.secondaryStartedFrame=secondaryStartedFrame
        span.secondaryPresented=secondaryPresented;span.secondaryUntilFrame=secondaryUntilFrame
        size++
    }
    fun removeFirst() {
        check(size>0){"Timeline is empty"}
        slots[head].release();head=(head+1)%slots.size;size--
    }
    fun discardBefore(presented:Long) {
        while(size>1&&first.end<=presented)removeFirst()
    }
    fun clear() {
        while(size>0)removeFirst()
        head=0
    }
}

/** Called only at anchor cadence; the render loop still writes primitives into preallocated slots. */
internal fun MixerSpan.presentationAt(frame:Long):AudioPresentation {
    val delta=(frame-start).coerceIn(0,end-start)
    val next=secondaryId
    return if(next!=null&&secondaryPresented&&frame>=start)AudioPresentation(next,(secondaryStart+delta*secondaryRateUnits/100)/48,secondaryRateUnits/100f,cycle+1,secondaryStartedFrame,true)
    else AudioPresentation(id,(sourceFrame+delta*rateUnits/100)/48,rateUnits/100f,cycle,primaryStartedFrame)
}
internal fun MixerSpan.audibleAt(frame:Long):List<AudibleEntry> {
    val delta=(frame-start).coerceIn(0,end-start)
    val primary=AudibleEntry(id,(sourceFrame+delta*rateUnits/100)/48,rateUnits/100f,cycle)
    val next=secondaryId
    return if(next!=null&&frame>=start&&frame<secondaryUntilFrame)listOf(primary,AudibleEntry(next,(secondaryStart+delta*secondaryRateUnits/100)/48,secondaryRateUnits/100f,cycle+1))else listOf(primary)
}
