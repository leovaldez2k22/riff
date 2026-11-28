package com.musicglass.desktop

import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.*

/** Android Feature 9 cases adapted to Float32 stereo, plus desktop guards and acquired-tail behavior. */
class SilenceSkipTest {
    private fun pcm(ms:Int,amplitude:Double,right:Double=amplitude):FloatArray=FloatArray(ms*48*2){i->
        (sin(2*PI*440*(i/2)/48000)*(if(i%2==0)amplitude else right)).toFloat()
    }
    @Test fun musicThenQuietAndSoundAgainUseTheLouderChannelWithoutChangingSamples(){
        val meter=FloatSilenceMeter();val music=pcm(3000,.5);val original=music.copyOf()
        meter.measure(music,music.size/2);assertEquals(0,meter.quietMs);assertContentEquals(original,music)
        val quiet=pcm(2000,0.0);meter.measure(quiet,quiet.size/2);assertEquals(2000,meter.quietMs)
        val rightOnly=pcm(200,0.0,.3);meter.measure(rightOnly,rightOnly.size/2);assertEquals(0,meter.quietMs)
        val opposite=pcm(200,.3,-.3);meter.measure(opposite,opposite.size/2);assertEquals(0,meter.quietMs)
    }
    @Test fun quietFadesRemainSoundAndOnlyCompleteFiftyMillisecondBlocksCount(){
        val meter=FloatSilenceMeter();val fade=pcm(2000,.014);meter.measure(fade,fade.size/2);assertEquals(0,meter.quietMs)
        val quiet=pcm(1000,.0014);meter.measure(quiet,quiet.size/2);assertEquals(1000,meter.quietMs)
        meter.reset();val partial=pcm(49,0.0);meter.measure(partial,partial.size/2);assertEquals(0,meter.quietMs)
        meter.measure(FloatArray(96),48);assertEquals(50,meter.quietMs)
        meter.reset();assertEquals(0,meter.quietMs)
    }
    @Test fun contentQuietTimeFollowsTempoAndInvalidPcmNeverLooksQuiet(){
        val meter=FloatSilenceMeter();val quiet=pcm(1000,0.0)
        meter.measure(quiet,quiet.size/2,200);assertEquals(2000,meter.quietMs)
        meter.reset();meter.measure(quiet,quiet.size/2,50);assertEquals(500,meter.quietMs)
        meter.measure(FloatArray(4800){Float.NaN},2400);assertEquals(0,meter.quietMs)
    }
    private fun skip(quiet:Long=3000,position:Long=230000,duration:Long=240000,enabled:Boolean=true,hasNext:Boolean=true,
        repeatOne:Boolean=false,skipItem:Boolean=false,soughtTo:Long?=null,playing:Boolean=true,end:Long?=null)=
        shouldSkipEndSilence(enabled,quiet,position,duration,playing,hasNext,repeatOne,skipItem,soughtTo,end?:-1)
    @Test fun liveWatchUsesTheLastQuarterOrMinuteAndWaitsForTheQuietRun(){
        assertTrue(skip(1500));assertFalse(skip(1000));assertFalse(skip(5000,120000))
        assertTrue(skip(2000,183000));assertFalse(skip(2000,180000))
        assertTrue(skip(2000,78000,100000));assertFalse(skip(2000,70000,100000))
    }
    @Test fun disabledLastRepeatOnePodcastLivePausedUnknownAndSeekIntoQuietNeverSkip(){
        assertTrue(skip());assertFalse(skip(enabled=false));assertFalse(skip(hasNext=false));assertFalse(skip(repeatOne=true))
        assertFalse(skip(skipItem=true));assertFalse(skip(playing=false));assertFalse(skip(duration=-1));assertFalse(skip(position=240000))
        assertTrue(skip(soughtTo=220000));assertFalse(skip(soughtTo=227000));assertFalse(skip(soughtTo=226800))
    }
    @Test fun acquiredEndWinsOverTheWatchAndNeedsASecondSavedWithTheReverbMargin(){
        assertFalse(skip(0,245000,247640,end=245100));assertTrue(skip(0,245100,247640,end=245100))
        assertFalse(skip(0,247000,247640,end=246800))
        assertFalse(skip(0,246000,247640,soughtTo=245500,end=245100))
        assertTrue(skip(0,246000,247640,soughtTo=200000,end=245100))
        assertFalse(skip(5000,240000,247640,end=245100))
    }
    @Test fun acquiredTailIncludesLaterHiddenSoundAndRetainsQuietFades(){
        val end=SilenceFixtureDecoder(10000,{ms->if(ms<7000).5f else 0f})
        assertEquals(7300,scanSilenceTail(end,10000))
        val hidden=SilenceFixtureDecoder(10000,{ms->if(ms<7000||ms in 9500..9699).5f else 0f})
        assertEquals(10000,scanSilenceTail(hidden,10000))
        assertFalse(skip(3000,8500,10000,end=10000),"A known later hidden track must suppress Path B too")
        val fade=SilenceFixtureDecoder(10000,{.014f});assertEquals(10000,scanSilenceTail(fade,10000))
        val rightOnly=SilenceFixtureDecoder(10000,{0f},right={.5f});assertEquals(10000,scanSilenceTail(rightOnly,10000))
        val lastFrame=SilenceFixtureDecoder(10001,{ms->if(ms==10000L).5f else 0f})
        assertEquals(10001,scanSilenceTail(lastFrame,10001),"The final partial block was dropped")
    }
    @Test fun acquiredTailRejectsLengthMismatchAndReadsOnlyABoundedTail(){
        assertFailsWith<IllegalStateException>{scanSilenceTail(SilenceFixtureDecoder(10000,{.5f}),13000)}
        val decoder=SilenceFixtureDecoder(240000,{ms->if(ms<235000).5f else 0f})
        assertEquals(235300,scanSilenceTail(decoder,240000))
        assertEquals(195000*48,decoder.lastSeek)
        assertTrue(decoder.readFrames<=45000*48)
    }
    @Test fun liveMeterAllocatesZeroBytesPerWarmedBlock(){
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled=true
        val meter=FloatSilenceMeter();val block=FloatArray(128){.01f}
        val queue=QueueWindow().loaded(List(5000){"q$it"},4096)
        repeat(20000){check(queue.hasNext(RepeatMode.Off));meter.measure(block,64)}
        val thread=Thread.currentThread().threadId();val before=bean.getThreadAllocatedBytes(thread)
        repeat(10000){check(queue.hasNext(RepeatMode.Off));meter.measure(block,64)}
        assertEquals(0,bean.getThreadAllocatedBytes(thread)-before)
    }
}

/** Generated PCM is only a decoder double; no production source can select it. */
internal class SilenceFixtureDecoder(
    override val durationMs:Long,
    private val amplitude:(Long)->Float,
    private val right:((Long)->Float)?=null,
    override val analysisFile:File?=null
):PcmDecoder {
    private var at=0L
    var lastSeek=0L;private set
    var readFrames=0L;private set
    override val sourceKind="memory-test"
    override fun read(target:FloatArray,frames:Int):Int{
        val count=minOf(frames.toLong(),durationMs*48-at).coerceAtLeast(0).toInt()
        for(i in 0 until count){
            val ms=(at+i)/48;val wave=sin(2*PI*440*(at+i)/48000).toFloat()
            target[i*2]=wave*amplitude(ms);target[i*2+1]=wave*(right?.invoke(ms)?:amplitude(ms))
        }
        at+=count;readFrames+=count;return count
    }
    override fun seek(frame:Long):Long{at=frame;lastSeek=frame;return frame}
    override fun close(){}
}
