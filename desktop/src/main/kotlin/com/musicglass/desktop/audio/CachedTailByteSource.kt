package com.musicglass.desktop

import java.io.IOException

/** Immutable acquired header/tail bytes. Missing ranges fail; they are never fetched or read as sparse zeroes. */
internal class CachedTailByteSource private constructor(
    durationMs:Long,private val total:Long,private val header:ByteArray,private val tailStart:Long,
    private val tail:ByteArray,val tailWindowMs:Long,val headWindowMs:Long=0
):CachedByteSource(durationMs) {
    @Volatile private var closed=false
    override fun length():Long{check(!closed);return total}
    override fun readAt(position:Long,target:ByteArray,offset:Int,count:Int):Int {
        check(!closed);require(position>=0&&offset>=0&&offset<=target.size&&count>=0&&count<=target.size-offset)
        if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException("Acquired tail read cancelled")
        if(count==0)return 0
        if(position>=total)return -1
        val data:ByteArray;val at:Int
        if(position<header.size){data=header;at=position.toInt()}
        else if(position>=tailStart){data=tail;at=(position-tailStart).toInt()}
        else throw IOException("Acquired analysis range is unavailable")
        val n=minOf(count,data.size-at)
        if(n<=0)throw IOException("Acquired analysis range is unavailable")
        data.copyInto(target,offset,at,at+n);return n
    }
    fun fingerprint():String{
        check(!closed);val digest=java.security.MessageDigest.getInstance("SHA-256")
        digest.update("$total:$durationMs:$tailStart:${header.size}:$tailWindowMs:$headWindowMs".toByteArray(Charsets.UTF_8));digest.update(header);digest.update(tail)
        return digest.digest().joinToString(""){"%02x".format(it)}
    }
    override fun close(){closed=true}
    companion object {
        const val HEADER_BYTES=262144
        const val MAX_TAIL_BYTES=32*1024*1024
        /** Android keeps three seconds behind the encoded-run estimate and needs at least ten useful seconds. */
        fun safeWindow(total:Long,durationMs:Long,tailStart:Long):Long {
            require(total in 1..MAX_STREAM_BYTES&&durationMs in 1..86400000&&tailStart in 0 until total)
            return (durationMs*(total-tailStart)/total-3000).coerceIn(0,45000)
        }
        fun headBytes(total:Long,durationMs:Long):Long=maxOf(HEADER_BYTES.toLong(),(total.toDouble()*minOf(1.0,39500.0/durationMs)).toLong()).coerceIn(1,total)
        fun fromAcquiredHead(total:Long,durationMs:Long,head:ByteArray,tailStart:Long,tail:ByteArray):CachedTailByteSource?{
            val window=safeWindow(total,durationMs,tailStart)
            require(head.size.toLong()==headBytes(total,durationMs)&&head.size<=MAX_TAIL_BYTES&&tail.size<=MAX_TAIL_BYTES&&tailStart+tail.size==total)
            if(window<10000)return null
            return CachedTailByteSource(durationMs,total,head.copyOf(),tailStart,tail.copyOf(),window,30000)
        }
        fun fromAcquired(total:Long,durationMs:Long,header:ByteArray,tailStart:Long,tail:ByteArray):CachedTailByteSource? {
            val window=safeWindow(total,durationMs,tailStart)
            require(header.size==minOf(total,HEADER_BYTES.toLong()).toInt()&&tail.size<=MAX_TAIL_BYTES&&tailStart+tail.size==total)
            if(window<10000)return null
            return CachedTailByteSource(durationMs,total,header.copyOf(),tailStart,tail.copyOf(),window)
        }
    }
}
