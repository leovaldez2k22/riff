package com.musicglass.desktop

import java.io.*
import java.nio.*
import java.nio.channels.FileChannel
import java.nio.file.*
import java.security.MessageDigest
import kotlin.math.roundToInt

private const val SING_HEADER=88
private const val SING_FOOTER=32
private const val SING_MAGIC=0x52534E47
private const val SING_VERSION=2
internal const val SING_KEEP_FREE=2L*1024*1024*1024
internal fun singIdentity(value:String)=MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
private fun hashBytes(hex:String):ByteArray {require(hex.matches(Regex("[0-9a-f]{64}")));return ByteArray(32){hex.substring(it*2,it*2+2).toInt(16).toByte()}}
private fun digestPrefix(file:File,length:Long):ByteArray {
    val digest=MessageDigest.getInstance("SHA-256")
    file.inputStream().use{input->var left=length;val bytes=ByteArray(65536);while(left>0){val n=input.read(bytes,0,minOf(left,bytes.size.toLong()).toInt());check(n>0){"Truncated instrumental"};digest.update(bytes,0,n);left-=n}}
    return digest.digest()
}
/** Explicit channel ownership avoids retaining Windows memory mappings after clear/replacement. */
internal class SingTrack(val rate:Int,val channels:Int,val frames:Long,private val channel:FileChannel):AutoCloseable {
    private val bytes=ByteBuffer.allocate(4096*4).order(ByteOrder.LITTLE_ENDIAN)
    fun read(target:FloatArray,frame:Long,count:Int):Int{
        require(frame>=0&&count in 0..4096&&target.size>=count*2)
        val n=minOf(count.toLong(),frames-frame).coerceAtLeast(0).toInt();bytes.clear();bytes.limit(n*channels*2)
        var position=SING_HEADER+frame*channels*2
        while(bytes.hasRemaining()){val got=channel.read(bytes,position);check(got>0){"Instrumental ended unexpectedly"};position+=got}
        bytes.flip()
        repeat(n){i->val left=bytes.short/32768f;target[i*2]=left;target[i*2+1]=if(channels==2)bytes.short/32768f else left}
        return n
    }
    override fun close()=channel.close()
}
/** No size cap. Hash both header and PCM; part files never become playable. */
internal class SingStore(private val directory:File,private val keepFree:Long=SING_KEEP_FREE,private val free:()->Long={directory.usableSpace}) {
    fun file(id:String):File {require(id.isNotBlank()&&id.length<=4096);return File(directory,singIdentity(id)+".pcm")}
    fun open(id:String):SingTrack?{
        val file=file(id);if(!file.isFile)return null
        return try{
            check(!Files.isSymbolicLink(file.toPath()))
            val header=ByteBuffer.wrap(file.inputStream().use{it.readNBytes(SING_HEADER)}).order(ByteOrder.LITTLE_ENDIAN)
            check(header.remaining()==SING_HEADER&&header.int==SING_MAGIC&&header.int==SING_VERSION)
            val rate=header.int;val channels=header.int;val frames=header.long
            val model=ByteArray(32).also{header.get(it)};val source=ByteArray(32).also{header.get(it)}
            check(model.contentEquals(hashBytes(SING_MODEL_SHA)))
            check(rate in 8000..384000&&channels in 1..2&&frames in 1..rate*86400L)
            val size=SING_HEADER+frames*channels*2+SING_FOOTER
            check(file.length()==size)
            val expected=RandomAccessFile(file,"r").use{it.seek(size-SING_FOOTER);ByteArray(32).also(it::readFully)}
            check(MessageDigest.isEqual(expected,digestPrefix(file,size-SING_FOOTER)))
            val channel=FileChannel.open(file.toPath(),StandardOpenOption.READ)
            file.setLastModified(System.currentTimeMillis());SingTrack(rate,channels,frames,channel)
        }catch(_:Exception){Files.deleteIfExists(file.toPath());null}
    }
    fun has(id:String):Boolean=open(id)?.use{true}?:false
    fun put(id:String,rate:Int,channels:Int,sourceSha:String,checkpoint:()->Unit={},write:(BufferedOutputStream)->Long):Boolean{
        require(rate in 8000..384000&&channels in 1..2);val source=hashBytes(sourceSha)
        directory.mkdirs();val target=file(id);val part=File(directory,target.name+"."+java.util.UUID.randomUUID()+".part")
        try{
            val frames=BufferedOutputStream(FileOutputStream(part),65536).use{out->out.write(ByteArray(SING_HEADER));write(out)}
            if(frames<=0)return false
            require(frames<=rate*86400L&&part.length()==SING_HEADER+frames*channels*2){"Instrumental frame count differs from its PCM"}
            RandomAccessFile(part,"rw").use{raf->
                raf.write(ByteBuffer.allocate(SING_HEADER).order(ByteOrder.LITTLE_ENDIAN).putInt(SING_MAGIC).putInt(SING_VERSION).putInt(rate).putInt(channels).putLong(frames).put(hashBytes(SING_MODEL_SHA)).put(source).array())
                raf.fd.sync()
            }
            val hash=digestPrefix(part,part.length())
            FileOutputStream(part,true).use{it.write(hash);it.fd.sync()}
            checkpoint()
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE)
            trim(target);return true
        }finally{Files.deleteIfExists(part.toPath())}
    }
    private fun files()=directory.listFiles()?.filter{it.name.matches(Regex("[0-9a-f]{64}\\.pcm"))}.orEmpty()
    private fun trim(keep:File){for(file in files().sortedBy{it.lastModified()}){if(free()>=keepFree)break;if(file!=keep)Files.deleteIfExists(file.toPath())}}
    fun clear(){files().forEach{Files.deleteIfExists(it.toPath())}}
    fun size():Long=files().sumOf{it.length()}
}

/** Preparation never obtains a network source: caller supplies a complete, owned/leased file. */
internal fun prepareSing(input:File,id:String,store:SingStore,model:SpectrogramMask,decoder:PcmDecoderFactory=PcmDecoderFactory{FfmpegPcmDecoder(it)},progress:(Float)->Unit={},checkpoint:()->Unit={if(Thread.currentThread().isInterrupted)throw InterruptedException("Sing preparation cancelled")}):Boolean{
    val before=Files.readAttributes(input.toPath(),java.nio.file.attribute.BasicFileAttributes::class.java)
    require(before.isRegularFile);checkpoint();val sourceSha=singSha(input);checkpoint()
    return decoder.open(input.canonicalPath).use{pcm->
        require(pcm.sourceKind!="live"){"Sing is for complete songs"}
        val block=FloatArray(8192);val shorts=ShortArray(8192)
        var got=pcm.read(block,4096);if(got<=0)return@use false
        val channels=pcm.sourceChannelCount;require(channels in 1..2){"Sing supports mono or stereo audio"}
        store.put(id,48000,channels,sourceSha,checkpoint){out->
            var written=0L;var fed=0L
            val chain=SingChain(SpectrogramMask{magnitudes->checkpoint();model.mask(magnitudes)},48000,channels){samples,n->
                checkpoint();val bytes=ByteArray(n*2)
                for(i in 0 until n){check(samples[i].isFinite());val value=(samples[i]*32768f).roundToInt().coerceIn(-32768,32767);bytes[i*2]=value.toByte();bytes[i*2+1]=(value shr 8).toByte()}
                out.write(bytes);written+=n/channels
            }
            while(got>0){
                checkpoint()
                for(i in 0 until got*channels){val value=block[if(channels==1)i*2 else i];check(value.isFinite());shorts[i]=(value*32768f).roundToInt().coerceIn(-32768,32767).toShort()}
                chain.feed(shorts,got*channels);fed+=got
                if(pcm.durationMs>0)progress((fed/(pcm.durationMs*48.0)).toFloat().coerceIn(0f,.99f))
                got=pcm.read(block,4096)
            }
            checkpoint();chain.finish();checkpoint()
            val after=Files.readAttributes(input.toPath(),java.nio.file.attribute.BasicFileAttributes::class.java)
            check(before.size()==after.size()&&before.lastModifiedTime()==after.lastModifiedTime()&&before.fileKey()==after.fileKey()){"Song changed during preparation"}
            written
        }.also{if(it)progress(1f)}
    }
}
