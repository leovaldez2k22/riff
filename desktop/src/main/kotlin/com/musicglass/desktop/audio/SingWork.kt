package com.musicglass.desktop

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal class SingInput(val file:File,private val release:()->Unit={}):AutoCloseable{override fun close()=release()}
internal data class SingJob(val key:String,val progress:Float?=null,val running:Boolean=true,val failure:String?=null,val generation:Long=0)
/** One preparation at a time, even when a cancelled native inference is still unwinding. */
internal class DesktopSingWork(private val storeFor:(String)->SingStore,private val openModel:()->SingInference,private val decoder:PcmDecoderFactory=PcmDecoderFactory{FfmpegPcmDecoder(it)},
    /** Lowest by default, so preparation never competes with playback (host tests raise it; 25 November 2026). */
    priority:Int=Thread.MIN_PRIORITY):AutoCloseable {
    constructor(store:SingStore,openModel:()->SingInference,decoder:PcmDecoderFactory=PcmDecoderFactory{FfmpegPcmDecoder(it)}):this({store},openModel,decoder)
    private val worker=Executors.newSingleThreadExecutor{r->Thread(r,"RiffSingPreparation").apply{isDaemon=true;this.priority=priority}}
    private val mutable=MutableStateFlow<SingJob?>(null)
    val state:StateFlow<SingJob?> = mutable
    private var job:Future<*>?=null
    private var serial=0L
    private var closed=false
    @Synchronized fun start(key:String,input:()->SingInput?):Boolean{
        check(!closed);if(job?.isDone==false)return false
        val generation=++serial;mutable.value=SingJob(key,0f,generation=generation)
        fun current(){synchronized(this){if(generation!=serial||closed||Thread.currentThread().isInterrupted)throw InterruptedException("Sing preparation cancelled")}}
        job=worker.submit{
            try{
                current()
                var lastProgressAt=0L
                val store=storeFor(key);val id=if(key.contains('/'))singStoreId(key)else key
                val ready=if(store.has(id))true else input()?.use{source->current();openModel().use{model->prepareSing(source.file,id,store,model,decoder,{p->val now=System.nanoTime();if(p>=1f||now-lastProgressAt>=100_000_000L){lastProgressAt=now;synchronized(this){if(generation==serial)mutable.value=SingJob(key,p,generation=generation)}}},::current)}}?:false
                synchronized(this){if(generation==serial)mutable.value=SingJob(key,if(ready)1f else null,false,if(ready)null else "The complete song is not available for preparation",generation)}
            }catch(_:InterruptedException){synchronized(this){if(generation==serial)mutable.value=null};Thread.currentThread().interrupt()}
            catch(_:Exception){synchronized(this){if(generation==serial)mutable.value=SingJob(key,null,false,"Sing preparation failed; the original song is still available",generation)}}
        }
        return true
    }
    fun clear(store:SingStore,done:()->Unit)=clear(listOf(store),done)
    @Synchronized fun clear(stores:List<SingStore>,done:()->Unit){
        cancel()
        job=worker.submit{try{stores.forEach{it.clear()}}finally{done()}}
    }
    @Synchronized fun cancel(){serial++;job?.cancel(true);job=null;mutable.value=null}
    override fun close(){synchronized(this){if(closed)return;closed=true;cancel()};worker.shutdownNow();check(worker.awaitTermination(95,TimeUnit.SECONDS)){"Sing preparation did not stop"}}
}
