package com.musicglass.desktop

import ai.onnxruntime.*
import com.musicglass.desktop.automix.desktopCpuOrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.security.MessageDigest
import java.util.concurrent.*

internal const val SING_MODEL_SIZE=78610631L
internal const val SING_MODEL_SHA="6fab07d704beb79a562f4f2244583400a688d34606e3108a8d6ff05a1640e4ce"
internal fun singSha(file:File):String {
    val hash=MessageDigest.getInstance("SHA-256")
    file.inputStream().use{input->val bytes=ByteArray(65536);while(true){val n=input.read(bytes);if(n<0)break;hash.update(bytes,0,n)}}
    return hash.digest().joinToString(""){"%02x".format(it)}
}
internal fun verifiedSingModel(file:File):File {
    check(file.isFile&&file.length()==SING_MODEL_SIZE&&singSha(file)==SING_MODEL_SHA){"Sing model integrity check failed"}
    return file
}
internal fun bundledSingModel(directory:File):File = synchronized(SING_MODEL_SHA.intern()) {
    directory.mkdirs();val model=File(directory,"spleeter-2stems-$SING_MODEL_SHA.onnx")
    if(model.isFile)runCatching{verifiedSingModel(model)}.getOrNull()?.let{return@synchronized it}
    val part=File(directory,"${model.name}.${java.util.UUID.randomUUID()}.part")
    try{
        checkNotNull(SingModel::class.java.getResourceAsStream("/sing/spleeter-2stems.onnx")){"Sing model is not bundled"}.use{input->part.outputStream().use{input.copyTo(it)}}
        verifiedSingModel(part)
        Files.move(part.toPath(),model.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE)
        model
    }finally{part.delete()}
}

internal interface SingInference:SpectrogramMask,AutoCloseable

/** One CPU session per preparation. Model integrity is checked before ONNX sees any bytes. */
internal class SingModel(model:File):SingInference {
    private val file=verifiedSingModel(model)
    private val env=OrtEnvironment.getEnvironment().also{it.setTelemetry(false)}
    private val guard=java.lang.Object()
    private val watchdog=Executors.newSingleThreadScheduledExecutor{r->Thread(r,"RiffSingWatchdog").apply{isDaemon=true}}
    private var active:OrtSession.RunOptions?=null
    private var closed=false
    private val session:OrtSession
    init{
        try{session=FileChannel.open(file.toPath(),StandardOpenOption.READ).use{channel->
            val mapped=channel.map(FileChannel.MapMode.READ_ONLY,0,SING_MODEL_SIZE)
            desktopCpuOrtSession(env,4){options->env.createSession(mapped,options)}
        }
            check(session.inputNames==setOf("magnitudes:0")&&session.outputNames.contains("accompaniment_mask:0")){"Unexpected Sing model interface"}
        }catch(error:Throwable){watchdog.shutdownNow();throw error}
    }
    override fun mask(magnitudes:FloatArray):FloatArray{
        require(magnitudes.size==512*1024*2&&magnitudes.all{it.isFinite()&&it>=0})
        val thread=Thread.currentThread();check(!thread.isInterrupted){"Sing preparation cancelled"}
        val deadline=System.nanoTime()+90_000_000_000L
        OrtSession.RunOptions().use{options->
            synchronized(guard){check(!closed&&active==null){"Sing session closed or already running"};active=options}
            val stop=watchdog.scheduleAtFixedRate({if(thread.isInterrupted||System.nanoTime()>=deadline)runCatching{options.setTerminate(true)}},100,100,TimeUnit.MILLISECONDS)
            try{
                OnnxTensor.createTensor(env,FloatBuffer.wrap(magnitudes),longArrayOf(1,512,1024,2)).use{input->
                    session.run(mapOf("magnitudes:0" to input),options).use{output->
                        val tensor=output.get("accompaniment_mask:0").orElseThrow() as OnnxTensor
                        val buffer=tensor.floatBuffer
                        val mask=FloatArray(buffer.remaining()).also{buffer.get(it)}
                        check(mask.size==magnitudes.size&&mask.all{it.isFinite()}){"Invalid Sing model output"}
                        if(thread.isInterrupted)throw InterruptedException("Sing preparation cancelled")
                        return mask
                    }
                }
            }finally{stop.cancel(false);synchronized(guard){active=null;guard.notifyAll()}}
        }
    }
    override fun close(){
        synchronized(guard){
            if(closed)return
            closed=true;active?.let{runCatching{it.setTerminate(true)}}
            val deadline=System.nanoTime()+95_000_000_000L
            while(active!=null){val left=deadline-System.nanoTime();check(left>0){"Sing runtime did not terminate"};TimeUnit.NANOSECONDS.timedWait(guard,left)}
        }
        try{session.close()}finally{watchdog.shutdownNow()}
    }
}
