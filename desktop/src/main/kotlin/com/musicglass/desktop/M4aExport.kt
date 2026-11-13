package com.musicglass.desktop

import java.io.*
import java.nio.file.*
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import javax.imageio.ImageIO
import java.awt.image.BufferedImage

internal const val M4A_CONVERT_BITRATE=256000
internal fun interface M4aProgress { fun update(progress:Float):Boolean }
internal enum class M4aMode { CopyAac, ConvertAac, Unsupported }
internal data class M4aInfo(val mode:M4aMode,val durationMs:Long)
internal interface M4aBackend {
    fun inspect(source:File):M4aInfo
    fun audio(source:File,output:File,convert:Boolean,progress:M4aProgress)
    fun verify(output:File,tag:Mp4Tag,durationMs:Long)
}
internal class NativeM4aBackend:M4aBackend {
    override fun inspect(source:File)=FfmpegPcmDecoder(source.path).use{d->M4aInfo(when(d.codecName){"aac"->M4aMode.CopyAac;"opus","vorbis"->M4aMode.ConvertAac;else->M4aMode.Unsupported},d.durationMs)}
    override fun audio(source:File,output:File,convert:Boolean,progress:M4aProgress){
        if(convert)NativeAudio.exportConvertAac(source.absolutePath,output.absolutePath,progress)else NativeAudio.exportAac(source.absolutePath,output.absolutePath,progress)
    }
    override fun verify(output:File,tag:Mp4Tag,durationMs:Long){
        FfmpegPcmDecoder(output.path).use{d->
            check(d.codecName=="aac"){"Export is not AAC"}
            if(durationMs>0)check(kotlin.math.abs(d.durationMs-durationMs)<=maxOf(3000,durationMs/20)){"Export duration differs"}
            check(d.tags.take(3)==listOf(tag.title.take(Mp4Tags.MAX_TEXT),tag.artist.take(Mp4Tags.MAX_TEXT),tag.album.take(Mp4Tags.MAX_TEXT).takeIf{it.isNotBlank()})){"Export tags differ"}
            if(tag.cover!=null)check(d.artworkBytes!=null){"Export cover missing"}
            val pcm=FloatArray(8192);var frames=0
            while(frames<48000){if(Thread.currentThread().isInterrupted)throw InterruptedIOException();val n=d.read(pcm,4096);if(n==0)break;check((0 until n*2).all{pcm[it].isFinite()});frames+=n}
            check(frames>0){"Export does not decode"}
        }
    }
}
internal data class M4aDestination(val file:File,val existingDigest:String?) {
    companion object {fun capture(file:File)=M4aDestination(file.canonicalFile,if(file.exists())m4aDigest(file)else null)}
}
internal fun m4aDigest(file:File):String {
    val hash=MessageDigest.getInstance("SHA-256")
    file.inputStream().use{input->val bytes=ByteArray(65536);while(true){val n=input.read(bytes);if(n<0)break;hash.update(bytes,0,n)}}
    return hash.digest().joinToString(""){"%02x".format(it)}
}
/** Only private staging files are touched before commit. Existing destinations require an unchanged explicit approval. */
internal class M4aExporter(private val backend:M4aBackend=NativeM4aBackend(),private val openTaggedOutput:(File)->OutputStream={it.outputStream()}) {
    fun inspect(source:File)=backend.inspect(source)
    suspend fun export(source:File,destination:M4aDestination,tag:Mp4Tag,allowConversion:Boolean,
        progress:(Float)->Unit={},committed:()->Unit={}):File=withContext(Dispatchers.IO){
        check(gate.tryLock()){ "Another M4A export is running" }
        var audio:File?=null;var tagged:File?=null
        try{
            val job=currentCoroutineContext()[Job]!!
            fun alive(){job.ensureActive();if(Thread.currentThread().isInterrupted)throw InterruptedIOException()}
            alive();val target=destination.file.canonicalFile
            require(source.isFile&&!Files.isSymbolicLink(source.toPath())){"Download is unavailable"}
            require(source.canonicalFile!=target&&(!target.exists()||!Files.isSameFile(source.toPath(),target.toPath()))){"Cannot overwrite the download"}
            require(target.extension.equals("m4a",true)&&target.parentFile.isDirectory&&!target.isDirectory&&!Files.isSymbolicLink(target.toPath())){"Choose an M4A file"}
            val before=m4aDigest(source);val info=backend.inspect(source)
            require(info.mode!=M4aMode.Unsupported){"Unsupported downloaded codec"}
            require(info.mode!=M4aMode.ConvertAac||allowConversion){"Conversion warning must be accepted"}
            fun unchanged(){if(destination.existingDigest==null){if(target.exists())throw FileAlreadyExistsException(target.name)}else check(target.isFile&&m4aDigest(target)==destination.existingDigest){"Destination changed; choose it again"}}
            unchanged()
            audio=Files.createTempFile(target.parentFile.toPath(),".riff-m4a-",".audio.part").toFile()
            tagged=Files.createTempFile(target.parentFile.toPath(),".riff-m4a-",".tagged.part").toFile()
            var last=0f
            backend.audio(source,audio,info.mode==M4aMode.ConvertAac,M4aProgress{value->
                if(!job.isActive)false else {val next=(value.coerceIn(0f,1f)*.9f).coerceAtLeast(last);if(next-last>=.005f||next==.9f){last=next;progress(next)};true}
            })
            alive();Mp4Tags.write(audio,tagged,tag,::alive,openTaggedOutput);progress(.95f)
            alive();backend.verify(tagged,tag,info.durationMs);alive()
            check(m4aDigest(source)==before){"Download changed during export"}
            FileOutputStream(tagged,true).use{it.channel.force(true)}
            unchanged();alive()
            // Same-directory move: never replace an unapproved target. A completed file survives a late Cancel.
            if(destination.existingDigest==null)Files.move(tagged.toPath(),target.toPath())
            else Files.move(tagged.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            committed();progress(1f);target
        }catch(error:Exception){currentCoroutineContext().ensureActive();throw error}
        finally{
            try{audio?.let{Files.deleteIfExists(it.toPath())}}finally{try{tagged?.let{Files.deleteIfExists(it.toPath())}}finally{gate.unlock()}}
        }
    }
    companion object {private val gate=Mutex()}
}
internal fun m4aFileName(title:String,artist:String)=("$title - $artist".map{if(it<' '||it in "/\\:*?\"<>|")' ' else it}.joinToString("").replace(Regex("\\s+")," ").trim().trimEnd('.').take(100).ifBlank{"Riff export"})+".m4a"

/** Cached cover only, bounded before decoding; no image/network library is added. */
internal fun m4aCover(file:File?):ByteArray?=try {
    if(file==null||!file.isFile||file.length() !in 8..16L*1024*1024)null else ImageIO.createImageInputStream(file).use{input->
        val readers=ImageIO.getImageReaders(input);if(!readers.hasNext())null else {val reader=readers.next()
            try{reader.input=input;val width=reader.getWidth(0);val height=reader.getHeight(0)
                if(width !in 1..32768||height !in 1..32768)null
                else if(reader.formatName.lowercase() in setOf("jpeg","png")&&maxOf(width,height)<=1200&&file.length()<=Mp4Tags.MAX_COVER)file.readBytes()
                else {val params=reader.defaultReadParam;val sample=maxOf(1,(maxOf(width,height)+1199)/1200);params.setSourceSubsampling(sample,sample,0,0)
                    val original=reader.read(0,params);val scale=minOf(1.0,1200.0/maxOf(original.width,original.height))
                    val sized=BufferedImage(maxOf(1,(original.width*scale).toInt()),maxOf(1,(original.height*scale).toInt()),BufferedImage.TYPE_INT_RGB)
                    sized.createGraphics().let{g->try{g.drawImage(original,0,0,sized.width,sized.height,null)}finally{g.dispose()}}
                    ByteArrayOutputStream().use{out->if(!ImageIO.write(sized,"jpeg",out))null else out.toByteArray().takeIf{it.size<=Mp4Tags.MAX_COVER}}
                }
            }finally{reader.dispose()}
        }
    }
}catch(_:Exception){null}
