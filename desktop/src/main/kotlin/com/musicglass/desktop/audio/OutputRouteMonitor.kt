package com.musicglass.desktop

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

internal fun interface OutputRouteMonitorFactory {
    fun open(endpoint:String?,generation:Long,emit:(AudioEvent.OutputRoute)->Unit,failed:(Throwable)->Unit):AutoCloseable
}
/** Native callbacks only record state; this owned worker poller delivers reliable typed IPC events. No audio client. */
internal class NativeOutputRouteMonitor(endpoint:String?,generation:Long,emit:(AudioEvent.OutputRoute)->Unit,failed:(Throwable)->Unit):AutoCloseable {
    private val handle=NativeAudio.routeWatchOpen(checkedOutputDeviceId(endpoint))
    private val sequence=AtomicLong()
    private val worker=Executors.newSingleThreadScheduledExecutor{r->Thread(r,"RiffOutputRoutes").apply{isDaemon=true}}
    private val task=worker.scheduleWithFixedDelay({
        try{val fields=NativeAudio.routeWatchPoll(handle)
        require(fields.size%5==0&&fields.size<=320)
        fields.toList().chunked(5).forEach{row->
            require(row[1] in setOf("0","1")&&row[2] in setOf("0","1")&&row[4] in setOf("0","1"))
            emit(checkedOutputRoute(AudioEvent.OutputRoute(sequence.incrementAndGet(),0,generation,row[0],row[1]=="1",row[2]=="1",row[3].toFloat(),row[4]=="1")))
        }
        }catch(error:Exception){failed(error);throw error}
    },0,100,TimeUnit.MILLISECONDS)
    override fun close(){task.cancel(false);worker.shutdown();try{check(worker.awaitTermination(3,TimeUnit.SECONDS)){"Output monitor did not stop"}}finally{NativeAudio.routeWatchClose(handle)}}
}
