package com.musicglass.desktop

import java.io.*
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import kotlin.test.*

/** Real, decode-only FFmpeg integration. Never opens an audio endpoint. */
class M4aCodecTest {
    private val root get()=File(checkNotNull(System.getProperty("riff.repo.root")))
    private val corpus get()=File(root,"artifacts/desktop/phase3/corpus")
    private val ffprobe get()=File(root,".toolchain/desktop-native/ffmpeg-8.1-lgpl-shared").walkTopDown().first{it.name=="ffprobe.exe"}
    private fun probe(file:File,packets:Boolean=false):JsonObject {
        val args=mutableListOf(ffprobe.path,"-v","error","-of","json")
        if(packets)args+=listOf("-select_streams","a:0","-show_packets","-show_entries","packet=data_hash","-show_data_hash","sha256")else args+=listOf("-show_format","-show_streams")
        args+=file.path;val p=ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val value=p.inputStream.bufferedReader().readText();assertTrue(p.waitFor(30,java.util.concurrent.TimeUnit.SECONDS));assertEquals(0,p.exitValue());return Json.parseToJsonElement(value).jsonObject
    }
    private fun packets(file:File)=probe(file,true).getValue("packets").jsonArray.map{it.jsonObject.getValue("data_hash").jsonPrimitive.content}
    private fun frames(file:File):Long=FfmpegPcmDecoder(file.path).use{d->val pcm=FloatArray(8192);var n=0L;var peak=0f
        while(true){val count=d.read(pcm,4096);if(count==0)break;repeat(count*2){assertTrue(pcm[it].isFinite());peak=maxOf(peak,kotlin.math.abs(pcm[it]))};n+=count}
        assertTrue(peak>.00001f);n
    }
    private fun cover():ByteArray=ByteArrayOutputStream().use{out->ImageIO.write(BufferedImage(12,10,BufferedImage.TYPE_INT_RGB),"png",out);out.toByteArray()}
    @Test fun aacPacketsAreUnchangedAndConvertedOpusAndVorbisDecodeWithEveryTag(){
        val dir=kotlin.io.path.createTempDirectory("riff-m4a-codec-").toFile();val evidence=mutableListOf<JsonObject>()
        try{for(name in listOf("aac-lc.m4a","opus.opus","opus.webm","vorbis.ogg")){
            val source=File(corpus,name);val before=m4aDigest(source);val target=File(dir,"export-$name.m4a")
            val tag=Mp4Tag("Première lumière ✨","Fixture artist","Fixture album","line one\nline two",cover(),"Riff Desktop test")
            runBlocking{M4aExporter().export(source,M4aDestination.capture(target),tag,allowConversion=name!="aac-lc.m4a")}
            val parsed=probe(target);val audio=parsed.getValue("streams").jsonArray.first{it.jsonObject["codec_type"]?.jsonPrimitive?.content=="audio"}.jsonObject
            assertEquals("aac",audio.getValue("codec_name").jsonPrimitive.content);assertEquals("LC",audio.getValue("profile").jsonPrimitive.content)
            val tags=parsed.getValue("format").jsonObject.getValue("tags").jsonObject
            for((key,value)in mapOf("title" to tag.title,"artist" to tag.artist,"album" to tag.album,"lyrics" to tag.lyrics,"encoder" to tag.tool))assertEquals(value,tags.getValue(key).jsonPrimitive.content,"$name tag $key")
            val art=parsed.getValue("streams").jsonArray.first{it.jsonObject["disposition"]?.jsonObject?.get("attached_pic")?.jsonPrimitive?.intOrNull==1}.jsonObject
            assertEquals("png",art.getValue("codec_name").jsonPrimitive.content);assertEquals(12,art.getValue("width").jsonPrimitive.int)
            val sourceFrames=frames(source);val targetFrames=frames(target)
            assertTrue(kotlin.math.abs(sourceFrames-targetFrames)<=2048,"$name duration frames $sourceFrames -> $targetFrames")
            if(name=="aac-lc.m4a")assertEquals(packets(source),packets(target),"every encoded AAC packet is preserved")
            assertEquals(before,m4aDigest(source));assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
            evidence+=buildJsonObject{put("source",name);put("sourceFrames",sourceFrames);put("exportFrames",targetFrames);put("sourceUnchanged",true);put("allTags",true);put("packetsEqual",name=="aac-lc.m4a")}
        }
        File(root,"artifacts/desktop/r2-26-codec-evidence.json").writeText(JsonArray(evidence).toString())
        }finally{dir.deleteRecursively()}
    }
    @Test fun nativeCancellationAndFailingTagOutputLeaveNoPartialOrChangedSource(){
        val dir=kotlin.io.path.createTempDirectory("riff-m4a-failure-").toFile();val source=File(corpus,"opus.webm");val before=m4aDigest(source)
        try{
            val cancelled=File(dir,"cancelled.m4a")
            assertFailsWith<CancellationException>{runBlocking{M4aExporter().export(source,M4aDestination.capture(cancelled),Mp4Tag("Fixture","Band"),true,progress={if(it>.2f)throw CancellationException("test cancellation")})}}
            assertFalse(cancelled.exists());assertTrue(dir.listFiles().orEmpty().isEmpty());assertEquals(before,m4aDigest(source))
            val target=File(dir,"existing.m4a").apply{writeText("original destination")};val original=target.readBytes()
            val broken=M4aExporter(openTaggedOutput={object:OutputStream(){override fun write(b:Int){throw IOException("simulated full disk")}}})
            assertFailsWith<IOException>{runBlocking{broken.export(source,M4aDestination.capture(target),Mp4Tag("Fixture","Band"),true)}}
            assertContentEquals(original,target.readBytes());assertEquals(listOf(target),dir.listFiles()!!.toList());assertEquals(before,m4aDigest(source));assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
        }finally{dir.deleteRecursively()}
    }
}
