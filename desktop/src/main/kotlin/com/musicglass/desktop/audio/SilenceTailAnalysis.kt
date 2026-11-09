package com.musicglass.desktop

import com.musicglass.desktop.automix.AnalysisFileLease
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

private const val SILENCE_TAIL_SCAN_MS=45000L

/** A fully acquired, separately leased file only: analysis never opens a provider or fills an encoded cache hole. */
internal class SilenceTailAnalysis(
    private val directory:File,
    private val decoderFactory:PcmDecoderFactory,
    private val pollMs:Long=2000,
    private val waitMs:Long=180000,
    private val cachedDecoderFactory:(CachedTailByteSource)->PcmDecoder={FfmpegPcmDecoder(it)}
):AutoCloseable {
    private val generation=AtomicLong()
    private val executor=Executors.newSingleThreadExecutor{r->Thread(r,"RiffSilenceAnalysis").apply{isDaemon=true;priority=Thread.MIN_PRIORITY}}
    private var work:Future<*>?=null
    @Volatile private var closed=false
    @Volatile var state="IDLE";private set
    init{require(pollMs in 10..2000&&waitMs in pollMs..180000);check(directory.mkdirs()||directory.isDirectory)}
    @Synchronized fun cancel(){generation.incrementAndGet();work?.cancel(true);work=null;state="IDLE"}
    @Synchronized fun prepare(deck:BufferedAudioDeck,onReady:(Long)->Unit){
        check(!closed);cancel();val ticket=generation.get();state="WAITING_FOR_ACQUIRED_AUDIO"
        work=executor.submit{
            var input:AnalysisFileLease?=null
            var cached:CachedTailByteSource?=null
            fun current(){if(closed||generation.get()!=ticket||Thread.currentThread().isInterrupted)throw InterruptedException("Silence analysis superseded")}
            fun status(value:String){if(!closed&&generation.get()==ticket)state=value}
            try {
                val deadline=System.nanoTime()+waitMs*1000000
                while(input==null&&cached==null){
                    current()
                    if(deck.isTerminated){status("DECODER_RETIRED");return@submit}
                    input=deck.analysisInput(File(directory,"analysis-input-${UUID.randomUUID()}.media"))
                    if(input==null)cached=deck.cachedTailSnapshot()
                    if(input==null&&cached==null){if(System.nanoTime()>=deadline){status("AUDIO_NOT_FULLY_ACQUIRED");return@submit};Thread.sleep(pollMs)}
                }
                current();val known=deck.durationMs
                status("READING_ACQUIRED_TAIL")
                val end=if(input!=null){
                    val file=checkNotNull(input).file
                    val before=Files.readAttributes(file.toPath(),BasicFileAttributes::class.java)
                    check(before.isRegularFile){"ANALYSIS_INPUT_NOT_FILE"}
                    val result=decoderFactory.open(file.path).use{decoder->scanSilenceTail(decoder,known,::current)}
                    val after=Files.readAttributes(file.toPath(),BasicFileAttributes::class.java)
                    check(before.size()==after.size()&&before.lastModifiedTime()==after.lastModifiedTime()&&before.fileKey()==after.fileKey()){"ANALYSIS_SOURCE_CHANGED"}
                    result
                }else{
                    val bytes=checkNotNull(cached)
                    cachedDecoderFactory(bytes).use{decoder->scanSilenceTail(decoder,known,::current,bytes.tailWindowMs)}
                }
                current();status(if(end==null)"NO_USABLE_TRAILING_SILENCE"else if(cached!=null)"READY_CACHED_TAIL"else"READY")
                if(end!=null)onReady(end)
            }catch(cancel:InterruptedException){Thread.currentThread().interrupt()}
            catch(cancel:kotlinx.coroutines.CancellationException){Thread.currentThread().interrupt()}
            catch(_:Exception){status("ANALYSIS_UNAVAILABLE")}
            finally{try{input?.close()}finally{cached?.close()}}
        }
    }
    override fun close(){
        synchronized(this){if(closed)return;closed=true;cancel();executor.shutdownNow()}
        check(executor.awaitTermination(5,TimeUnit.SECONDS)){"Silence analysis did not stop"}
    }
}

/** Bounded tail decode, including EOF: a later hidden track wins over any earlier quiet run. */
internal fun scanSilenceTail(decoder:PcmDecoder,knownDurationMs:Long,current:()->Unit={},tailWindowMs:Long=SILENCE_TAIL_SCAN_MS):Long? {
    require(tailWindowMs in 10000..SILENCE_TAIL_SCAN_MS)
    val duration=decoder.durationMs
    check(duration in 1..86400000&&knownDurationMs>0&&abs(duration-knownDurationMs)<=2000){"ANALYSIS_DURATION_MISMATCH"}
    val from=(duration-tailWindowMs).coerceAtLeast(0)
    if(from>0)check(decoder.seek(from*48)==from*48){"ANALYSIS_SEEK_FAILED"}
    val meter=FloatSilenceMeter();val samples=FloatArray(8192)
    val deadline=System.nanoTime()+90_000_000_000L
    var frames=0L
    while(true){
        current();check(System.nanoTime()<deadline){"ANALYSIS_DECODE_TIMEOUT"}
        val count=decoder.read(samples,4096)
        if(count==0)break
        check(count in 1..4096&&frames+count<=(tailWindowMs+2000)*48){"ANALYSIS_TAIL_EXCEEDS_BOUND"}
        for(i in 0 until count*2)check(samples[i].isFinite()){"ANALYSIS_INVALID_PCM"}
        meter.measure(samples,count);frames+=count
    }
    check(frames>0&&abs(from+frames/48-duration)<=2000){"ANALYSIS_TAIL_INCOMPLETE"}
    meter.finish()
    if(meter.lastAudibleFrame<0)return null
    val end=minOf(from+meter.lastAudibleFrame/48+300,duration)
    return end
}
