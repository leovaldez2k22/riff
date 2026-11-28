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
    private val followingDefault=endpoint==null
    private val sequence=AtomicLong()
    private val worker=Executors.newSingleThreadScheduledExecutor{r->Thread(r,"RiffOutputRoutes").apply{isDaemon=true}}
    private val task=worker.scheduleWithFixedDelay({
        try{val fields=NativeAudio.routeWatchPoll(handle)
        require(fields.size%5==0&&fields.size<=320)
        val rows=fields.toList().chunked(5).map{row->
            require(row[1] in setOf("0","1")&&row[2] in setOf("0","1")&&row[4] in setOf("0","1"))
            checkedOutputRoute(AudioEvent.OutputRoute(1,0,generation,row[0],row[1]=="1",row[2]=="1",row[3].toFloat(),row[4]=="1"))
        }
        // Owner, 20 November (bug 7): a default moved in Windows' sound menu is a switch, not a lost device.
        val kept=dropSwitchedAwayRows(rows,followingDefault,NativeAudio::listEndpoints)
        kept.forEach{emit(it.copy(sequenceNumber=sequence.incrementAndGet()))}
        }catch(error:Exception){failed(error);throw error}
    },0,100,TimeUnit.MILLISECONDS)
    override fun close(){task.cancel(false);worker.shutdown();try{check(worker.awaitTermination(3,TimeUnit.SECONDS)){"Output monitor did not stop"}}finally{NativeAudio.routeWatchClose(handle)}}
}
