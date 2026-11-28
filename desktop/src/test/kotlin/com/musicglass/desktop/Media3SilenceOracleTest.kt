package com.musicglass.desktop

import java.io.File
import java.net.URLClassLoader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import javax.tools.ToolProvider
import org.junit.Test
import kotlin.test.*

/** Run Android's EXISTING cached 1.11.1 processor bytecode in an isolated test-only loader.
 * Tiny platform-free Util/Preconditions shims supply plumbing only, never silence decisions.
 * No Media3 dependency, Android class or shim enters the desktop distribution.
 */
class Media3SilenceOracleTest {
 @Test fun realCachedMedia3BytecodeMatchesCountsAndPcmWithinOnePcm16Step(){
  val root=kotlin.io.path.createTempDirectory("riff-media3-oracle-").toFile()
  try{
   // The desktop build resolves both AARs for this test (media3Oracle); the Gradle cache is the fallback for an IDE run.
   val resolved=System.getProperty("riff.test.media3.aars").orEmpty().split(File.pathSeparator).filter(String::isNotBlank).map(::File)
   val cache=File(System.getenv("GRADLE_USER_HOME")?:File(System.getProperty("user.home"),".gradle").path,"caches/modules-2/files-2.1/androidx.media3")
   fun jar(module:String):File{
    val aar=resolved.firstOrNull{it.name=="$module-1.11.1.aar"}
     ?:File(cache,"$module/1.11.1").walkTopDown().firstOrNull{it.name=="$module-1.11.1.aar"}
     ?:fail("$module-1.11.1.aar was not resolved by the desktop build (media3Oracle) or found in the Gradle cache")
    val expected=if(module=="media3-exoplayer")"588592baec110837c33ce0c82bb76464203e6b0621177bbe5d88779001a6f1ed" else "50813cf219c7c93ed8a32a750891ca6d1280729ecf7a90c49567adacd67ef31b"
    assertEquals(expected,java.security.MessageDigest.getInstance("SHA-256").digest(aar.readBytes()).joinToString(""){"%02x".format(it)},"Use exactly the existing Gradle-pinned Android reference")
    val target=File(root,"$module.jar");ZipFile(aar).use{z->z.getInputStream(z.getEntry("classes.jar")).use{input->target.outputStream().use{input.copyTo(it)}}};return target
   }
   val jars=listOf(jar("media3-exoplayer"),jar("media3-common"))
   val util=File(root,"androidx/media3/common/util/Util.java").apply{parentFile.mkdirs();writeText("""package androidx.media3.common.util; public final class Util { public static final byte[] EMPTY_BYTE_ARRAY=new byte[0]; public static boolean isEncodingLinearPcm(int x){return x==2;} public static int getPcmFrameSize(int x,int channels){if(x!=2)throw new IllegalArgumentException();return channels*2;} }""")}
   val checks=File(root,"com/google/common/base/Preconditions.java").apply{parentFile.mkdirs();writeText("""package com.google.common.base; public final class Preconditions { public static void checkArgument(boolean x){if(!x)throw new IllegalArgumentException();} public static void checkArgument(boolean x,String message,int n){checkArgument(x);} public static void checkState(boolean x){if(!x)throw new IllegalStateException();} public static void checkState(boolean x,String message,int n){checkState(x);} }""")}
   assertEquals(0,ToolProvider.getSystemJavaCompiler().run(null,null,null,"-d",root.path,util.path,checks.path))
   URLClassLoader((listOf(root)+jars).map{it.toURI().toURL()}.toTypedArray(),ClassLoader.getPlatformClassLoader()).use{loader->
    val type=loader.loadClass("androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor")
    val format=loader.loadClass("androidx.media3.common.audio.AudioProcessor\$AudioFormat")
    val metadata=loader.loadClass("androidx.media3.common.audio.AudioProcessor\$StreamMetadata")
    for(chunk in listOf(97,1024)){
     val reference=type.getConstructor().newInstance()
     type.getMethod("setEnabled",Boolean::class.javaPrimitiveType).invoke(reference,true)
     type.getMethod("configure",format).invoke(reference,format.getConstructor(Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType).newInstance(48000,2,2))
     type.getMethod("flush",metadata).invoke(reference,null)
     val ref=ArrayList<Float>();val actual=ArrayList<Float>()
     val ours=AllSilenceProcessor{pcm,offset,n,_->repeat(n*2){i->actual+=pcm[offset*2+i]}}
     val input=FloatArray(2048);val quiet=BooleanArray(1024)
     fun drain(){val output=type.getMethod("getOutput").invoke(reference) as ByteBuffer;output.order(ByteOrder.LITTLE_ENDIAN);while(output.hasRemaining())ref+=output.short/32768f}
     // Short quiet runs, right-only noise, threshold values, interior runs and >10 s continuous quiet.
     val total=1100000
     var at=0
     while(at<total){
      val n=minOf(chunk,total-at);val bytes=ByteBuffer.allocate(n*4).order(ByteOrder.LITTLE_ENDIAN)
      repeat(n){f->
       val frame=at+f
       repeat(2){c->val sample=when{frame<1000->6000;frame<3000->1000;frame<10000->if(c==0)0 else -7000;frame<50000->if(frame%2==0)1024 else -1024;frame<60000->1025;else->700};bytes.putShort(sample.toShort());input[f*2+c]=sample/32768f}
       quiet[f]=kotlin.math.abs(input[f*2])<=.03125f&&kotlin.math.abs(input[f*2+1])<=.03125f
      }
      bytes.flip();while(bytes.hasRemaining()){type.getMethod("queueInput",ByteBuffer::class.java).invoke(reference,bytes);drain()}
      ours.queue(input,n,quiet);at+=n
     }
     type.getMethod("queueEndOfStream").invoke(reference);drain();ours.finish()
     assertEquals(ref.size,actual.size,"Retained frame count, chunk=$chunk")
     assertEquals(type.getMethod("getSkippedFrames").invoke(reference),ours.skippedFrames)
     var error=0f;for(i in ref.indices)error=maxOf(error,kotlin.math.abs(ref[i]-actual[i]))
     assertTrue(error<=1f/32768,"Float adaptation differs by more than PCM16 quantization: $error")
    }
   }
  }finally{root.deleteRecursively()}
 }
}
