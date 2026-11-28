package com.musicglass.desktop

/** Media3 1.11.1 defaults, adapted from PCM16 bytes to desktop stereo Float32 frames.
 * A 100 ms ring retains 50 ms at either edge, 20% inside, at most two seconds per quiet run.
 * The sink receives the ORIGINAL input-frame range so skipped PCM never becomes heard time.
 */
internal fun interface SilenceOutput { fun write(pcm:FloatArray,offset:Int,frames:Int,inputFrame:Long) }
internal class AllSilenceProcessor(private val sink:SilenceOutput) {
    private val capacity=4800
    private val half=capacity/2
    private val pcm=FloatArray(capacity*2)
    private val out=FloatArray(capacity*2)
    private var head=0
    private var size=0
    private var first=0L
    private var position=0L
    private var shortening=false
    private var kept=0
    var skippedFrames=0L;private set
    val pendingFrames get()=size
    fun reset(inputFrame:Long=0){head=0;size=0;first=inputFrame;position=inputFrame;shortening=false;kept=0;skippedFrames=0}
    /** Classification is before master volume/sleep fade; muting must not skip music. */
    fun queue(input:FloatArray,frames:Int,quiet:BooleanArray){
        require(frames in 0..1024&&input.size>=frames*2&&quiet.size>=frames)
        var at=0
        while(at<frames){
            if(!shortening){
                var limit=minOf(frames,at+capacity)
                while(limit>at&&quiet[limit-1])limit--
                if(limit>at){sink.write(input,at,limit-at,position);position+=limit-at;at=limit}
                else shortening=true
            }else{
                var noise=at
                while(noise<frames&&quiet[noise])noise++
                val quietCount=noise-at
                val take=minOf(quietCount,capacity-size)
                if(size==0)first=position
                repeat(take){i->val slot=(head+size+i)%capacity;pcm[slot*2]=input[(at+i)*2];pcm[slot*2+1]=input[(at+i)*2+1]}
                size+=take;position+=take;at+=take
                val ended=noise<frames&&take==quietCount
                shorten(ended)
                if(ended){shortening=false;kept=0}
            }
        }
    }
    private fun shorten(ended:Boolean){
        if(size!=capacity&&!ended)return
        val consume:Int
        val output:Int
        val mode:Int
        if(kept==0){
            if(ended){consume=size;output=size;mode=3}else{consume=half;output=half;mode=0}
        }else if(ended){
            consume=size;output=half+shortened(size-half);mode=2
        }else{consume=size-half;output=shortened(consume);mode=1}
        val start=if(mode==2)size-output else 0
        if(output>0){
            repeat(output){i->
                val gain=when(mode){0->if(output==1)10 else 100+(-90*(1000*i/(output-1)))/1000;2->if(output==1)100 else 10+90*1000*i/(output-1)/1000;1->10;else->100}
                val slot=(head+start+i)%capacity
                out[i*2]=pcm[slot*2]*(gain/100f);out[i*2+1]=pcm[slot*2+1]*(gain/100f)
            }
            sink.write(out,0,output,first+start)
        }
        size-=consume;head=(head+consume)%capacity;first+=consume;kept+=output;skippedFrames+=consume-output
    }
    private fun shortened(frames:Int):Int=minOf((frames*4*.2f+.5f).toInt()/4,(96000-kept-half).coerceAtLeast(0))
    /** Drain at true EOF/policy changes, never on a temporary decoder stall. */
    fun finish(){if(size>0)shorten(true);shortening=false;kept=0}
}
