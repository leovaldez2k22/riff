package com.musicglass.desktop

import java.io.File
import java.lang.management.ManagementFactory
import kotlinx.serialization.json.*
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer

/** Explicit decode/inference only; never constructs an output, host, account or window. */
internal object SingBenchmark {
 @JvmStatic fun main(args:Array<String>){
  require(args.size==2);val input=File(args[0]).canonicalFile;val directory=File(args[1]).canonicalFile.apply{mkdirs()}
  val duration=FfmpegPcmDecoder(input.path).use{it.durationMs}
  val sha=singSha(input);val os=ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
  val cpuBefore=os.processCpuTime;val begin=System.nanoTime();val loadBegin=begin
  val chunks=mutableListOf<Long>()
  SingModel(bundledSingModel(File(directory,"model"))).use{model->
   val loaded=System.nanoTime();val measured=SpectrogramMask{magnitudes->val start=System.nanoTime();model.mask(magnitudes).also{chunks+=(System.nanoTime()-start)/1_000_000}}
   val store=SingStore(File(directory,"instrumentals"),keepFree=0)
   check(prepareSing(input,"benchmark-$sha",store,measured))
   val elapsed=System.nanoTime()-begin;val cpu=os.processCpuTime-cpuBefore
   val memory=Memory(72);memory.clear();memory.setInt(0,72)
   check(NativeLibrary.getInstance("psapi").getFunction("GetProcessMemoryInfo").invokeInt(arrayOf(Pointer.createConstant(-1L),memory,72))!=0){"Windows process memory counters unavailable"}
   val report=buildJsonObject{
    put("scope",if(duration>=180000)"Full-length song, actual CPU model and complete preparation; no sound"else"Short recording smoke only; insufficient for the full-length decision")
    put("sourceSha256",sha);put("modelSha256",SING_MODEL_SHA);put("durationMs",duration);put("elapsedMs",elapsed/1_000_000);put("speedTimesRealTime",duration*1_000_000.0/elapsed)
    put("modelLoadMs",(loaded-loadBegin)/1_000_000);put("cpuSeconds",cpu/1_000_000_000.0);put("cpuPercentOneCore",cpu*100.0/elapsed);put("logicalProcessors",Runtime.getRuntime().availableProcessors());put("cpuPercentMachine",cpu*100.0/elapsed/Runtime.getRuntime().availableProcessors())
    put("peakWorkingSetBytes",memory.getLong(8));put("peakPagefileBytes",memory.getLong(64));put("chunks",JsonArray(chunks.map(::JsonPrimitive)));put("maxChunkMs",chunks.maxOrNull()?:0);put("instrumentalBytes",store.size())
    put("nativeDecodersAfter",NativeAudio.handleCounts()[0]);put("nativeSinksAfter",NativeAudio.handleCounts()[1]);put("windows",java.awt.Window.getWindows().size)
   }
   File(directory,"measurement.json").writeText(report.toString());println(report)
   check(NativeAudio.handleCounts().contentEquals(longArrayOf(0,0)));check(java.awt.Window.getWindows().isEmpty())
  }
 }
}
