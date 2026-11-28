package com.musicglass.desktop.automix

import com.musicglass.desktop.*
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Owned local bytes only. A download keeps its deletion lease until analysis finishes/cancels. */
internal class DjAudio(val file:File,private val release:()->Unit={}):AutoCloseable {
    override fun close()=release()
}
internal data class DjProgress(val done:Int,val total:Int,val held:Boolean=false)
/** Android's one-song background analysis, with cooperative playback yielding instead of phone power gates. */
internal class DesktopDjAnalysis(
    directory:File,
    private val source:(SongItem)->DjAudio?,
    private val available:(SongItem)->Boolean,
    private val playback:()->Boolean,
    private val decoder:PcmDecoderFactory=PcmDecoderFactory{FfmpegPcmDecoder(it)},
    private val tempo:(String)->Double?={null},
):AutoCloseable {
    private val worker=Executors.newSingleThreadExecutor{r->Thread(r,"RiffDjAnalysis").apply{isDaemon=true;priority=Thread.MIN_PRIORITY}}
    private val dispatcher=worker.asCoroutineDispatcher()
    private val store=DjAnalysisStore(File(directory,"analysis.tsv"))
    private fun id(song:SongItem):String {
        val local=djLocalFile(song)
        return song.scope+":"+song.id+(local?.let{":${it.length()}:${it.lastModified()}"}?:"")
    }
    fun record(song:SongItem):DjRecord?=store.read(id(song))
    fun facts(song:SongItem):DjFacts?=record(song)?.facts?.takeIf{it.bpm!=null||it.key!=null}
    fun analysable(songs:List<SongItem>)=songs.distinctBy{ id(it) }.count{store.read(id(it))==null&&available(it)}
    suspend fun analyse(songs:List<SongItem>,progress:(DjProgress)->Unit)=withContext(dispatcher){
        val todo=songs.distinctBy{ id(it) }.filter{store.read(id(it))==null&&available(it)}
        suspend fun checkpoint(done:Int){
            currentCoroutineContext().ensureActive()
            while(playback()){progress(DjProgress(done,todo.size,true));delay(50);currentCoroutineContext().ensureActive()}
            progress(DjProgress(done,todo.size))
        }
        todo.forEachIndexed{n,song->
            checkpoint(n)
            try{source(song)?.use{audio->
                val signature=id(song);val began=System.nanoTime()
                val hash=MessageDigest.getInstance("SHA-256")
                audio.file.inputStream().use{input->val bytes=ByteArray(65536);while(true){checkpoint(n);val count=input.read(bytes);if(count<0)break;hash.update(bytes,0,count)}}
                val sha=hash.digest().joinToString(""){"%02x".format(it)}
                checkpoint(n)
                val record=decoder.open(audio.file.canonicalPath).use{pcm->
                    val duration=pcm.durationMs;require(duration in 1..14400000)
                    val start=(duration*DJ_WINDOW_AT).toLong();check(pcm.seek(start*48)==start*48)
                    val chroma=ChromaBuilder(48000,2);val onsets=OnsetBuilder(48000,2,start)
                    val block=FloatArray(8192);val shorts=ShortArray(8192);var frames=0L
                    val limit=minOf(DJ_WINDOW_MS,duration-start)*48
                    while(frames<limit){
                        checkpoint(n);val count=pcm.read(block,minOf(4096L,limit-frames).toInt());if(count==0)break
                        for(i in 0 until count*2){check(block[i].isFinite());shorts[i]=(block[i]*32768f).roundToInt().coerceIn(-32768,32767).toShort()}
                        chroma.add(shorts,count*2);onsets.add(shorts,count*2);frames+=count
                    }
                    check(frames>0);checkpoint(n)
                    val key=estimateKey(chroma.chroma());val cached=tempo(sha)?.takeIf{it.isFinite()&&it>0};val beats=onsets.beats()
                    DjRecord(cached?:beats?.takeIf{it.confidence>=BEAT_CONFIDENCE}?.bpm,if(cached!=null)1f else beats?.confidence?:0f,
                        key?.takeIf{it.usable}?.key,key?.correlation?:0.0,key?.lead?:0.0,System.currentTimeMillis(),(System.nanoTime()-began)/1000000)
                }
                checkpoint(n);if(signature==id(song))store.write(signature,record)
            }}catch(cancel:CancellationException){throw cancel}catch(_:Exception){}
            progress(DjProgress(n+1,todo.size))
        }
    }
    override fun close(){dispatcher.close();check(worker.awaitTermination(5,java.util.concurrent.TimeUnit.SECONDS)){"DJ analysis did not stop"}}
}
/** Provider URLs, episodes and missing local files never cause a decoder or network request. */
internal fun djLocalFile(song:SongItem):File? {
    if(song.isEpisode||song.isLive||!song.available)return null
    val key=song.playbackSource
    if(key.startsWith("youtube:")||key.startsWith("yt:")||key.startsWith("http:")||key.startsWith("https:"))return null
    return runCatching{(if(key.startsWith("file:"))File(java.net.URI(key))else File(key)).canonicalFile.takeIf{it.isFile}}.getOrNull()
}
