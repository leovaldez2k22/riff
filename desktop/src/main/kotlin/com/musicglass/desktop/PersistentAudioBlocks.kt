package com.musicglass.desktop

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.*
import java.nio.file.StandardOpenOption.*
import java.security.MessageDigest

/** Immutable verified encoded blocks. An active OS file lock pins a representation against eviction. */
internal class PersistentAudioBlocks(private val root:File,representation:String,private val budget:Long=256L*1024*1024,private val budgetProvider:(()->Long)?=null,
    /** Owner, 19 November 2026 (the phone's rule of 9 November): no size cap, but the drive keeps this much free. */
    private val keepFreeBytes:Long?=null,private val usableSpace:()->Long={root.usableSpace},
    /** Task 13.6 (stage 0 & stage 3): song tag metadata and recent play counts for play-count-aware eviction. */
    private val entryTag:CacheEntryTag?=null,
    private val playCounts:()->Map<Pair<String,String>,Int> = { emptyMap() }):AutoCloseable {
    private val key=com.musicglass.data.SqliteLibraryRepository.digest(representation)
    private val representationHash=MessageDigest.getInstance("SHA-256").digest(representation.toByteArray())
    private val directory:File
    private val leaseFile:File
    private val leaseChannel:FileChannel
    private val lease:FileLock
    init {
        if(!root.mkdirs()&&!root.isDirectory)throw IOException("Persistent cache directory is unavailable")
        var result:Triple<File,FileChannel,FileLock>?=null
        directory=File(root,key)
        synchronized(GUARD){global{
            if(!directory.mkdirs()&&!directory.isDirectory)throw IOException("Persistent representation directory is unavailable")
            require(directory.canonicalFile.parentFile==root.canonicalFile){"Cache representation escaped its root"}
            // AUDIO-05: a crash mid-write can leave a `*.tmp` beside the blocks; temporary files only exist under the
            // cache lock, so this sweep (also under it) only ever removes orphans.
            sweepTemporaryFiles()
            entryTag?.let{DesktopCacheStore.writeTag(directory,it)}
            val file=File(directory,"${java.util.UUID.randomUUID()}.lease")
            val channel=FileChannel.open(file.toPath(),CREATE_NEW,READ,WRITE)
            try{result=Triple(file,channel,channel.lock())}catch(error:Throwable){channel.close();file.delete();throw error}
            // Audit W8 (22 November 2026): a failed eviction left this lease locked, pinning the folder, with no owner.
            // Startup speed plan Phase 2 (25 November 2026): every song open walked the whole cache here. It now uses
            // write()'s rule: the running count (walked again every RECOUNT_NANOS), and eviction only near the limit.
            // The host process's removals are not seen until the next walk; they only make the count too high, so
            // eviction can start early, never late.
            // M1 (23 December 2026): the count is not needed at all while the only limit is the drive's free space; it was
            // walked again before most songs opened, 0.8 to 1.0 s with 1,000 songs kept.
            try{if(room()<MARGIN)evict()}
            catch(error:Throwable){result?.third?.runCatching{release()};channel.close();file.delete();throw error}
        }}
        leaseFile=result!!.first;leaseChannel=result!!.second;lease=result!!.third
    }
    /** The cache's allowed size: with [keepFreeBytes], what it holds now plus what the drive can spare. */
    private fun budget(used:Long=used()):Long=(keepFreeBytes?.let{(used+usableSpace()-it).coerceAtLeast(0)}?:budgetProvider?.invoke()?:budget).also{require(it>=0)}
    data class Block(val total:Long,val bytes:ByteArray)
    fun read(index:Long):Block?=synchronized(GUARD){
        require(index in 0 until MAX_STREAM_BLOCKS)
        val file=File(directory,"$index.block");if(!file.isFile)return null
        try{
            require(file.length() in 89..262232)
            java.io.DataInputStream(file.inputStream().buffered()).use{input->
                require(input.readInt()==0x52414232);val identity=ByteArray(32);input.readFully(identity);require(MessageDigest.isEqual(identity,representationHash)&&input.readLong()==index)
                val total=input.readLong();val count=input.readInt();require(total in 1..MAX_STREAM_BYTES&&count==minOf(262144L,total-index*262144).toInt()&&count>0)
                val hash=ByteArray(32);input.readFully(hash);val data=ByteArray(count);input.readFully(data);require(input.read()==-1)
                require(MessageDigest.isEqual(hash,MessageDigest.getInstance("SHA-256").digest(data)))
                file.setLastModified(System.currentTimeMillis());directory.setLastModified(System.currentTimeMillis());Block(total,data)
            }
        }catch(_:Exception){file.delete();null}
    }
    fun write(index:Long,total:Long,bytes:ByteArray)=synchronized(GUARD){global{
        require(index in 0 until MAX_STREAM_BLOCKS&&total in 1..MAX_STREAM_BYTES&&bytes.size==minOf(262144L,total-index*262144).toInt())
        read(index)?.let{check(it.total==total&&it.bytes.contentEquals(bytes)){"Cached media representation changed"};return@global}
        // Audit O1 (22 November 2026): every write walked the whole cache twice. The size is now counted as it grows,
        // walked again every [RECOUNT_NANOS], and eviction runs only when the cache nears its limit.
        if(room()<MARGIN)evict()
        if(bytes.size+88>room())return@global
        val target=File(directory,"$index.block");val temporary=File(directory,"${java.util.UUID.randomUUID()}.tmp")
        try{
            val hash=MessageDigest.getInstance("SHA-256").digest(bytes)
            FileChannel.open(temporary.toPath(),CREATE_NEW,WRITE).use{channel->
                val header=ByteBuffer.allocate(88).putInt(0x52414232).put(representationHash).putLong(index).putLong(total).putInt(bytes.size).put(hash).flip()
                while(header.hasRemaining())channel.write(header)
                val data=ByteBuffer.wrap(bytes);while(data.hasRemaining())channel.write(data)
                // AUDIO-05: no fsync per 256 KiB block under the global cache lock. The header carries the block's
                // SHA-256 and the move is atomic, so a torn write fails verification on read and is fetched again.
            }
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            counted[root.path]?.let{counted[root.path]=it.first+bytes.size+88 to it.second}
        }finally{temporary.delete()}
    }}
    /**
     * AUDIO-05: removes `*.tmp` files an interrupted write left behind. This representation's folder is swept on every
     * open (one listing); the whole root is swept once per process, so a crash's orphans in another song's folder do not
     * wait for that song. Callers hold [GUARD] and the cache lock, which every temporary file is created under.
     */
    private fun sweepTemporaryFiles(){
        directory.listFiles().orEmpty().forEach{if(it.isFile&&it.name.endsWith(".tmp"))it.delete()}
        if(!sweptRoots.add(root.path))return
        for(candidate in root.listFiles().orEmpty()){
            if(candidate.isFile&&candidate.name.endsWith(".tmp")){candidate.delete();continue}
            if(!candidate.isDirectory||!candidate.name.matches(REPRESENTATION_NAME))continue
            candidate.listFiles().orEmpty().forEach{if(it.isFile&&it.name.endsWith(".tmp"))it.delete()}
        }
    }
    private fun used():Long=root.also{walks++}.listFiles().orEmpty().filter{it.name.matches(Regex("[0-9a-f]{64}"))&&Files.isDirectory(it.toPath(),LinkOption.NOFOLLOW_LINKS)}.sumOf{dir->dir.listFiles().orEmpty().sumOf{it.length()}}
    /** What may still be written: what the drive can spare, or what is left of a fixed budget. */
    private fun room():Long=keepFreeBytes?.let{usableSpace()-it}?:run{val used=knownUsed();budget(used)-used}
    /** The cache's size, from the running count when it is recent; the caller holds [GUARD]. */
    private fun knownUsed():Long {
        val now=System.nanoTime()
        counted[root.path]?.let{(bytes,at)->if(now-at<RECOUNT_NANOS)return bytes}
        return used().also{counted[root.path]=it to now}
    }
    private fun evict(){
        // On a drive that stays full there may be nothing left to remove; the whole cache is not read for every piece then.
        val now=System.nanoTime()
        inVain[root.path]?.let{if(now-it<RECOUNT_NANOS)return}
        var size=used()
        val before=size
        val limit=budget(size)
        val plays=playCounts()
        fun rankOf(dir:File):Long{
            val tag=DesktopCacheStore.readTag(dir)
            val count=if(tag!=null)plays[tag.scope to tag.trackId]?:0 else 0
            return cacheRank(dir.lastModified(),count)
        }
        for(candidate in root.listFiles().orEmpty().filter{it.name.matches(Regex("[0-9a-f]{64}"))&&Files.isDirectory(it.toPath(),LinkOption.NOFOLLOW_LINKS)}.sortedBy(::rankOf)){
            if(size<=limit-4*1024*1024)break
            if(candidate==directory)continue
            val leases=candidate.listFiles{file->file.name.endsWith(".lease")}.orEmpty()
            var active=false
            for(file in leases){
                try{FileChannel.open(file.toPath(),READ,WRITE).use{channel->val lock=try{channel.tryLock()}catch(_:java.nio.channels.OverlappingFileLockException){null};if(lock==null)active=true else{lock.release();file.delete()}}}catch(_:IOException){active=true}
            }
            if(active)continue
            require(candidate.canonicalFile.parentFile==root.canonicalFile)
            val bytes=candidate.listFiles().orEmpty().sumOf{it.length()}
            Files.walkFileTree(candidate.toPath(),object:SimpleFileVisitor<Path>(){
                override fun visitFile(file:Path,attrs:java.nio.file.attribute.BasicFileAttributes):FileVisitResult{Files.delete(file);return FileVisitResult.CONTINUE}
                override fun postVisitDirectory(dir:Path,error:IOException?):FileVisitResult{if(error!=null)throw error;Files.delete(dir);return FileVisitResult.CONTINUE}
            });size-=bytes
        }
        counted[root.path]=size to System.nanoTime()
        if(size==before)inVain[root.path]=now else inVain.remove(root.path)
    }
    private fun <T> global(action:()->T):T {
        FileChannel.open(File(root,"cache.lock").toPath(),CREATE,READ,WRITE).use{channel->
            val deadline=System.nanoTime()+5_000_000_000
            while(true){val lock=try{channel.tryLock()}catch(_:java.nio.channels.OverlappingFileLockException){null};if(lock!=null)return lock.use{action()};if(System.nanoTime()>=deadline)throw IOException("Audio cache lock timed out");Thread.sleep(5)}
        }
    }
    override fun close()=synchronized(GUARD){lease.release();leaseChannel.close();leaseFile.delete();inVain.remove(root.path);Unit} // what it held may go now
    companion object{
        private val GUARD=Any()
        /** Each cache root's size and when it was last walked; guarded by [GUARD]. */
        private val counted=HashMap<String,Pair<Long,Long>>()
        /** Cache roots whose whole tree has been swept for orphan temporaries this process; guarded by [GUARD]. */
        private val sweptRoots=HashSet<String>()
        private val REPRESENTATION_NAME=Regex("[0-9a-f]{64}")
        private const val RECOUNT_NANOS=30_000_000_000L
        private const val MARGIN=4L*1024*1024
        /** When a removal last found nothing to remove; guarded by [GUARD]. */
        private val inVain=HashMap<String,Long>()
        /** How often a whole cache was read, for the tests. */
        internal var walks=0
        internal fun forgetCountForTest(root:File)=synchronized(GUARD){counted.remove(root.path);inVain.remove(root.path);Unit}
    }
}
