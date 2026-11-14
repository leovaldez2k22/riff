package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.*
/** Explicit decode-only probe of owner-supplied, already-local audio. No output or provider exists here. */
object TransitionAnalysisProbe {
 @JvmStatic fun main(args:Array<String>){
  require(args.size in 2..3);val expectFallback=args.getOrNull(2)=="true";val source=File(args[0]);require(source.isFile)
  val directory=File(args[1],if(expectFallback)"fallback"else"ready").apply{mkdirs()}
  val duration=FfmpegPcmDecoder(source.path).use{it.durationMs};require(duration>90000)
  val bytes=source.readBytes();val total=bytes.size.toLong()
  val tailStart=(total-(total*60000/duration)).coerceAtLeast(262144)
  fun snapshot(head:Boolean):CachedTailByteSource {
   val prefix=if(head)CachedTailByteSource.headBytes(total,duration).toInt()else 262144
   val header=bytes.copyOfRange(0,prefix);val tail=bytes.copyOfRange(tailStart.toInt(),bytes.size)
   return checkNotNull(if(head)CachedTailByteSource.fromAcquiredHead(total,duration,header,tailStart,tail)else CachedTailByteSource.fromAcquired(total,duration,header,tailStart,tail))
  }
  val factory=PcmDecoderFactory{
   val actual=FfmpegPcmDecoder(source.path)
   object:PcmDecoder by actual{
    override val analysisFile:File?=null
    override fun retainAnalysisInput():AnalysisFileLease?=null
    override fun cachedEncodedSnapshot(destination:File)=false
    override fun cachedHeadSnapshot()=snapshot(true)
    override fun cachedTailSnapshot()=snapshot(false)
   }
  }
  var result:AnalysedPair?=null;var fallback:String?=null
  val decks=mutableListOf<BufferedAudioDeck>()
  BufferedAudioDeck("local-out",factory).use{a->decks+=a;BufferedAudioDeck("local-in",factory).use{b->decks+=b;a.durationMs;b.durationMs
   DesktopAutomixAnalysis(directory,decoderFactory=PcmDecoderFactory{error("Sparse analysis cannot open the full recording")},cachedDecoderFactory={cached->
     try{val actual=FfmpegPcmDecoder(cached);object:PcmDecoder by actual{override fun seek(frame:Long)=try{actual.seek(frame)}catch(e:Exception){println("Sparse seek refused: ${e.javaClass.simpleName}: ${e.message}");throw e};override fun read(target:FloatArray,frames:Int)=try{actual.read(target,frames)}catch(e:Exception){println("Sparse read refused: ${e.javaClass.simpleName}: ${e.message}");throw e}}}catch(e:Exception){println("Sparse open refused: ${e.javaClass.simpleName}: ${e.message}");throw e}
    },modelFactory={error("Smart cannot open a beat model")},pollMs=10,waitMs=1000).use{owner->
    val ready=CompletableFuture<AnalysedPair>();owner.prepare(a,b,BlendMode.Smart){ready.complete(it)}
    val until=System.nanoTime()+120000000000L
    while(!ready.isDone){
     val state=owner.state
     if(state is AutomixAnalysisState.Fallback){fallback=state.code;break}
     check(System.nanoTime()<until){"Sparse analysis timed out: $state"};Thread.sleep(10)
    }
    if(ready.isDone)result=ready.get(1,TimeUnit.SECONDS)
    check((fallback!=null)==expectFallback){"Unexpected sparse result: ${owner.state}"}
   }
  }}
  decks.forEach{check(it.awaitTermination(10000)){"Decoder did not terminate"}}
  val pair=result
  if(!expectFallback){checkNotNull(pair);check(pair.incomingInput==null);check(pair.incoming.envelope.startMs==0L)
   check(pair.outgoing.kind==BeatAnalysisKind.Light&&pair.incoming.kind==BeatAnalysisKind.Light)
   check(pair.outgoing.envelope.startMs>=duration-45000)
  }
  check(NativeAudio.handleCounts().all{it==0L}){"Native decoder handle leak"};check(java.awt.Window.getWindows().isEmpty())
  val sha=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
  File(directory,"probe.json").writeText(buildJsonObject{put("sourceSha256",sha);put("durationMs",duration);put("tailStartMs",pair?.outgoing?.envelope?.startMs?:-1);put("tailBlocks",pair?.outgoing?.envelope?.loudnessDb?.size?:0);put("headBlocks",pair?.incoming?.envelope?.loudnessDb?.size?:0);put("fallback",fallback?:"");put("networkRequests",0);put("fullFileAnalysisOpens",0);put("nativeHandles",0);put("windows",0);put("audioOutput",false)}.toString())
  println("Sparse Smart decode-only probe PASS; no output, model, provider or full-file analysis")
 }
}
