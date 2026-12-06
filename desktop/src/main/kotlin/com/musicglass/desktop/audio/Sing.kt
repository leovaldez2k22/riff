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
/**
 * AUDIO-22: a complete instrumental's SHA-256 is checked once per unchanged file, for this process. The key is the
 * canonical path, the length and the file's last-modified stamp (read at nanoseconds where the file system keeps it, so
 * an edit in the same millisecond is still a change), plus the file identity where the file system reports one so an
 * atomic replacement cannot inherit a stale verification; any change asks for a fresh full check. The digest is content
 * identity, never a credential or an address, and nothing here is written anywhere. The map is bounded and
 * thread-safe: two players opening the same file share one verification.
 */
internal object SingVerificationCache {
    private data class Key(val path:String,val length:Long,val modified:Long,val fileKey:Any?)
    private const val MAXIMUM_ENTRIES=256
    private val verified=object:LinkedHashMap<Key,String>(64,.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Key,String>)=size>MAXIMUM_ENTRIES
    }
    private val passes=java.util.concurrent.atomic.AtomicLong()
    /** The verified digest for exactly this file state, or null when a full check is due. Caller holds the monitor. */
    @Synchronized internal fun digest(path:String,length:Long,modified:Long,fileKey:Any?):String?=verified[Key(path,length,modified,fileKey)]
    @Synchronized internal fun record(path:String,length:Long,modified:Long,fileKey:Any?,digest:String){verified[Key(path,length,modified,fileKey)]=digest}
    /** A full SHA-256 computation was made, whether or not it was recorded. */
    internal fun recordPass()=passes.incrementAndGet()
    internal fun hashPasses():Long=passes.get()
    /** Test seam: counts from here, without discarding another test's verified entries (paths are unique per test). */
    internal fun resetHashPassesForTest(){passes.set(0)}
    @Synchronized internal fun clearForTest(){verified.clear();passes.set(0)}
}
private fun digestPrefix(file:File,length:Long):ByteArray {
    SingVerificationCache.recordPass()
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
    private data class Stamp(val path:String,val length:Long,val modified:Long,val fileKey:Any?)
    /** AUDIO-22: the identity a verification belongs to; nanoseconds keep a same-millisecond edit a change. */
    private fun stamp(file:File):Stamp {
        val attributes=Files.readAttributes(file.toPath(),java.nio.file.attribute.BasicFileAttributes::class.java,LinkOption.NOFOLLOW_LINKS)
        return Stamp(file.canonicalPath,attributes.size(),attributes.lastModifiedTime().to(java.util.concurrent.TimeUnit.NANOSECONDS),
            runCatching{attributes.fileKey()}.getOrNull())
    }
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
            val before=stamp(file)
            check(before.length==size)
            val expected=RandomAccessFile(file,"r").use{it.seek(size-SING_FOOTER);ByteArray(32).also(it::readFully)}
            // AUDIO-22: the first open of an unchanged file hashes it; the next open of the same state uses that result.
            // If the key matches but the footer does not, the bytes are checked fully before they are called corrupt:
            // an atomic replacement in the same timestamp tick must not make a valid file look corrupt.
            fun fullDigest()=digestPrefix(file,size-SING_FOOTER).joinToString(""){"%02x".format(it)}
            val cached=SingVerificationCache.digest(before.path,before.length,before.modified,before.fileKey)
            val digest=if(cached==null||!MessageDigest.isEqual(expected,hashBytes(cached)))fullDigest() else cached
            check(MessageDigest.isEqual(expected,hashBytes(digest)))
            val hashed=stamp(file)
            check(hashed.length==before.length&&hashed.modified==before.modified){"Instrumental changed while it was verified"}
            file.setLastModified(System.currentTimeMillis())
            // Record the touched state, so the next open of this exact file finds it instead of re-hashing. If the file
            // was replaced between the check and the touch, its footer no longer matches: keep the track this call
            // verified, but do not bind the old digest to the new file state.
            val touched=stamp(file)
            val still=runCatching{RandomAccessFile(file,"r").use{it.seek(size-SING_FOOTER);ByteArray(32).also(it::readFully)}}.getOrNull()
            if(touched.length==size&&touched.fileKey==before.fileKey&&still!=null&&MessageDigest.isEqual(expected,still))
                SingVerificationCache.record(touched.path,touched.length,touched.modified,touched.fileKey,digest)
            val channel=FileChannel.open(file.toPath(),StandardOpenOption.READ)
            SingTrack(rate,channels,frames,channel)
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
