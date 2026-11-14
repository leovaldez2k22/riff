package com.musicglass.desktop

/** Before tempo/pitch processing: replacement and original always share the same content frame. */
internal class SingPcmDecoder(private val source:PcmDecoder,private val store:SingStore,private val key:String,private val enabled:()->Boolean,private val revision:()->Long={0}):PcmDecoder by source {
    private var frame=0L
    private var seen=Long.MIN_VALUE
    private var track:SingTrack?=null
    private val instrumental=FloatArray(8192)
    private var mix=if(enabled()&&source.sourceKind!="live"&&source.sourceChannelCount in 1..2&&usable()!=null)1f else 0f
    private fun usable():SingTrack?{
        val current=revision()
        if(current!=seen){track?.close();track=null;seen=current;track=store.open(key)?.let{if(it.rate==48000)it else {it.close();null}}}
        return track
    }
    override fun read(target:FloatArray,frames:Int):Int{
        val count=source.read(target,frames);if(count<=0)return count
        if(source.sourceKind=="live"||source.sourceChannelCount !in 1..2){mix=0f;track?.close();track=null;frame+=count;return count}
        val want=if(enabled()&&source.sourceKind!="live"&&source.sourceChannelCount in 1..2)1f else 0f
        if(want==0f&&mix==0f){track?.close();track=null;seen=Long.MIN_VALUE;frame+=count;return count}
        val kept=usable()
        val replaced=kept?.read(instrumental,frame,count)?:0
        if(kept==null)mix=0f
        val step=1f/(.03f*48000)
        repeat(count){f->
            mix=if(mix<want)minOf(want,mix+step)else maxOf(want,mix-step)
            if(f<replaced)for(c in 0..1){val at=f*2+c;target[at]+=(instrumental[at]-target[at])*mix}
        }
        frame+=count
        return count
    }
    override fun seek(frame:Long):Long{
        val actual=source.seek(frame);this.frame=actual
        mix=if(enabled()&&source.sourceKind!="live"&&source.sourceChannelCount in 1..2&&usable()!=null)1f else 0f
        return actual
    }
    override fun close(){try{track?.close();track=null}finally{source.close()}}
}
