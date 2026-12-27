package com.musicglass.desktop

import kotlinx.coroutines.future.await
import com.musicglass.data.TrackRecord
import androidx.compose.ui.graphics.ImageBitmap
import java.io.File
import java.io.ByteArrayInputStream
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.net.URI
import java.net.http.*
import java.time.Duration
import javax.imageio.ImageIO
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

data class CachedArtwork(val key:String,val path:String,val width:Int,val height:Int,val dominant:Int,val mesh:IntArray)

/** Real bounded image acquisition; immutable content keys keep palettes and bitmaps paired during rapid changes. */
internal class ArtworkRepository(private val directory:File,private val incoming:File) {
    /*
     * Lag audit, 27 November 2026: two slots for every cover's decode, palette and save kept a page of 30 new covers
     * waiting about 20 s. Downloads already free their slot while they wait; four slots let preparing overlap too.
     */
    private val dispatcher=Dispatchers.IO.limitedParallelism(4)
    /**
     * Lag audit (11 December 2026): decoding a cover already saved for a surface on screen has its own slots, so it no
     * longer waits behind new covers being prepared (palette, mesh, save) after a page full of them arrived.
     */
    private val decodeDispatcher=Dispatchers.IO.limitedParallelism(3)
    private val stripes=Array(32){kotlinx.coroutines.sync.Mutex()}
    private val bitmaps=LinkedHashMap<String,Pair<ImageBitmap,Long>>(16,.75f,true)
    private var memoryBytes=0L
    private val sessionExportLock=Any()
    val networkFetches=java.util.concurrent.atomic.AtomicLong()
    /** 0.51.0: whether an address is a cover on the user's own Jellyfin server, which may be plain HTTP at home. */
    @Volatile var ownServer:(String)->Boolean={false}
    /** The address of the song whose saved cover has this name, when one is known. */
    @Volatile var addressOf:(String)->String?={null}
    /** Covers are asked over HTTPS only, except of the user's own server. */
    fun fetches(url:String?):Boolean=url!=null&&(url.startsWith("https://")||url.startsWith("http://")&&ownServer(url))
    private val http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build()
    init{check(directory.mkdirs()||directory.isDirectory)}
    /**
     * Owner, 20 November (bug 16): which cache key each web picture became, so a row that scrolls back into view finds
     * its decoded picture at once instead of blanking while the lookup runs again.
     */
    private val urlKeys=java.util.concurrent.ConcurrentHashMap<String,String>()
    fun knownKey(url:String?):String?=url?.let(urlKeys::get)
    /** Maps an original artwork URL to its upgraded sharp cache key so scrolling back hits RAM immediately. */
    fun rememberUrlAlias(url:String?,key:String) {
        if(url!=null&&fetches(url)&&key.matches(Regex("[0-9a-f]{64}"))) {
            if(urlKeys.size>4096)urlKeys.clear()
            urlKeys[url]=key
        }
    }
    suspend fun obtain(track:TrackRecord):TrackRecord=obtainUncached(track).also{found->
        val url=track.artworkUrl;val key=found.artworkKey
        if(url!=null&&key!=null&&fetches(url)){if(urlKeys.size>4096)urlKeys.clear();urlKeys[url]=key}
    }
    private suspend fun obtainUncached(track:TrackRecord):TrackRecord=withContext(dispatcher){
        track.artworkKey?.let{key->
            if(metadata(key)!=null)return@withContext track
            // Encore keeps only the saved picture's name; once cleared from disk it is fetched again from its song's address.
            if(track.artworkUrl==null&&track.sourcePath==null)addressOf(key)?.takeIf(::fetches)?.let{return@withContext obtainUncached(track.copy(artworkKey=null,artworkUrl=it))}
        }
        val artworkUrl=track.artworkUrl
        if(fetches(artworkUrl)){
            val ref=File(directory,com.musicglass.data.SqliteLibraryRepository.digest("art-url-v1:$artworkUrl")+".ref")
            if(ref.isFile&&ref.length()<=128){
                val key=ref.readText().trim()
                if(key.matches(Regex("[0-9a-f]{64}"))&&metadata(key)!=null)return@withContext track.copy(artworkKey=key)
            }
        }
        val raw=when {
            artworkUrl?.startsWith("incoming:")==true->{val file=File(checkNotNull(artworkUrl).removePrefix("incoming:")).canonicalFile;require(file.toPath().startsWith(incoming.canonicalFile.toPath()));boundedFile(file)}
            artworkUrl!=null&&fetches(artworkUrl)->if(ownServer(artworkUrl))downloadOwn(URI(artworkUrl))else download(URI(artworkUrl))
            track.sourcePath!=null->{val parent=File(track.sourcePath).parentFile;listOf("cover.jpg","cover.png","folder.jpg","folder.png","front.jpg").map{File(parent,it)}.firstOrNull{it.isFile}?.let(::boundedFile)}
            else->null
        }?:return@withContext track
        val result=ingest(raw)
        if(fetches(artworkUrl)){
            val ref=File(directory,com.musicglass.data.SqliteLibraryRepository.digest("art-url-v1:$artworkUrl")+".ref")
            val temp=File(directory,"${ref.name}.${java.util.UUID.randomUUID()}.tmp")
            try{temp.writeText(result.key);Files.move(temp.toPath(),ref.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)}finally{temp.delete()}
            pruneArtworkRefs(directory,MAX_URL_REFS)
        }
        track.copy(artworkKey=result.key,artworkUrl=track.artworkUrl?.takeUnless{it.startsWith("incoming:")})
    }
    suspend fun ingest(encoded:ByteArray):CachedArtwork=withContext(dispatcher){
        require(encoded.size in 1..16*1024*1024)
        val key=com.musicglass.data.SqliteLibraryRepository.digest("riff-art-v1:")+":"+java.security.MessageDigest.getInstance("SHA-256").digest(encoded).joinToString(""){"%02x".format(it)}
        val digest=com.musicglass.data.SqliteLibraryRepository.digest(key)
        val mutex=stripes[(digest.hashCode() and Int.MAX_VALUE)%stripes.size]
        mutex.lock()
        try {
            metadata(digest)?.let{return@withContext it}
            var keepOriginal=false
            val image=ImageIO.createImageInputStream(ByteArrayInputStream(encoded)).use{stream->
                val readers=ImageIO.getImageReaders(stream)
                if (readers.hasNext()) {
                    val reader=readers.next()
                    try{reader.input=stream;val w=reader.getWidth(0);val h=reader.getHeight(0);require(w>0&&h>0&&w.toLong()*h<=32_000_000){"Cover image dimensions exceed limit"}
                        val parameter=reader.defaultReadParam;val sample=maxOf(1,(maxOf(w,h)+2047)/2048);parameter.setSourceSubsampling(sample,sample,0,0)
                        keepOriginal=sample==1&&reader.formatName.lowercase() in setOf("jpeg","jpg");reader.read(0,parameter)
                    }finally{reader.dispose()}
                } else {
                    // Owner (#3): JDK ImageIO lacks a WebP reader, while YouTube Music/Google frequently serve WebP
                    // covers (including mix covers and lh3/...-rw thumbnails). Decode via Skia as fallback.
                    decodeWithSkia(encoded)
                }
            }
            val opaque=BufferedImage(image.width,image.height,BufferedImage.TYPE_INT_RGB)
            opaque.createGraphics().useGraphics{g->g.color=RiffSurfaceColors.audioFallback;g.fillRect(0,0,opaque.width,opaque.height);g.drawImage(image,0,0,null)}
            val sample=BufferedImage(128,128,BufferedImage.TYPE_INT_RGB)
            sample.createGraphics().useGraphics{g->g.drawImage(opaque,0,0,128,128,null)}
            val pixels=sample.opaquePixels(owned=true)
            val result=CachedArtwork(digest,File(directory,"$digest.jpg").path,opaque.width,opaque.height,dominantArtworkRgb(pixels),deckMesh(meshColors(pixels,128,128)))
            val temporary=File(directory,"$digest.${java.util.UUID.randomUUID()}.tmp")
            /*
             * Lag audit, 27 November 2026: covers were saved as lossless PNG (median 364 KB), so the 100 MB cache held only
             * 285 of them and pages fetched the rest again on every visit. A JPEG that arrives at a usable size is kept as
             * it came; anything else is saved as a high-quality JPEG. About ten times as many covers now fit.
             */
            try{if(keepOriginal)temporary.writeBytes(encoded)else writeCoverJpeg(opaque,temporary);Files.move(temporary.toPath(),File(result.path).toPath(),ATOMIC_MOVE,REPLACE_EXISTING)}finally{temporary.delete()}
            val json=buildJsonObject{put("version",1);put("width",result.width);put("height",result.height);put("dominant",result.dominant);put("mesh",JsonArray(result.mesh.map(::JsonPrimitive)))}
            val metaTemp=File(directory,"$digest.meta.tmp")
            try{metaTemp.writeText(json.toString());Files.move(metaTemp.toPath(),File(directory,"$digest.json").toPath(),ATOMIC_MOVE,REPLACE_EXISTING)}finally{metaTemp.delete()}
            forgetMetadata(digest)
            evictDisk(digest,File(result.path).length());result
        }finally{mutex.unlock()}
    }
    /**
     * Owner fix 6 + first-visit perf (13 December 2026): the artwork key for an account avatar URL only if it is
     * already cached (no request). Results are memoized in RAM so switching pages or typing in Search never repeats
     * synchronous disk/JSON I/O on the UI thread.
     */
    private val avatarKeyCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Memory-only lookup for already-resolved avatar URLs; never touches disk on the UI thread. */
    fun cachedKeyInMemory(url: String): String? {
        if (!url.startsWith("https://")) return null
        avatarKeyCache[url]?.let { cached -> return cached.takeIf { it.isNotEmpty() } }
        return knownKey(url)?.also { avatarKeyCache[url] = it }
    }
    fun cachedKeyForUrl(url: String): String? {
        if (!url.startsWith("https://")) return null
        cachedKeyInMemory(url)?.let { return it }
        val ref = File(directory, com.musicglass.data.SqliteLibraryRepository.digest("art-url-v1:$url") + ".ref")
        if (!ref.isFile || ref.length() > 128) return null
        val key = try { ref.readText().trim() } catch (_: Exception) { return null }
        val resolved = key.takeIf { it.matches(Regex("[0-9a-f]{64}")) && metadata(it) != null }
        if (resolved != null) avatarKeyCache[url] = resolved
        return resolved
    }

    /**
     * The colour lookup on a track change (`rememberArtworkColour`) reads this during composition: a small in-memory
     * cache keeps it to a file check instead of a JSON read and parse each time. Deletions below drop their entries.
     */
    private val metadataCache=object:LinkedHashMap<String,CachedArtwork>(64,.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,CachedArtwork>?)=size>METADATA_CACHE_ENTRIES
    }
    private fun forgetMetadata(key:String){synchronized(metadataCache){metadataCache.remove(key)}}
    /** What [metadata] already holds in memory for [key]; never touches the disk, so it may be read while composing. */
    fun metadataInMemory(key:String):CachedArtwork?=synchronized(metadataCache){metadataCache[key]}
    fun metadata(key:String):CachedArtwork? {
        require(key.matches(Regex("[0-9a-f]{64}")))
        synchronized(metadataCache){metadataCache[key]}?.let{cached->
            if(File(cached.path).isFile)return cached
            forgetMetadata(key)
        }
        return readMetadata(key)?.also{found->synchronized(metadataCache){metadataCache[key]=found}}
    }
    private fun readMetadata(key:String):CachedArtwork? {
        // Covers saved before the lag audit are PNG; newer ones are JPEG.
        val image=File(directory,"$key.jpg").takeIf{it.isFile}?:File(directory,"$key.png");val metadata=File(directory,"$key.json")
        if(!image.isFile||!metadata.isFile||metadata.length()>8192)return null
        return try{val json=Json.parseToJsonElement(metadata.readText()).jsonObject;require(json.getValue("version").jsonPrimitive.int==1)
            val w=json.getValue("width").jsonPrimitive.int;val h=json.getValue("height").jsonPrimitive.int;require(w in 1..2048&&h in 1..2048)
            val mesh=json.getValue("mesh").jsonArray.map{it.jsonPrimitive.int}.toIntArray();require(mesh.size==36)
            CachedArtwork(key,image.path,w,h,json.getValue("dominant").jsonPrimitive.int,mesh)
        }catch(_:Exception){null}
    }
    /** SMTC receives a bounded app-owned PNG, never an artwork/provider URL. */
    suspend fun exportForSession(key: String): File? = withContext(dispatcher) { synchronized(sessionExportLock) {
        val cached=metadata(key) ?: return@withContext null
        val source=File(cached.path).canonicalFile
        require(source.toPath().startsWith(directory.canonicalFile.toPath()) && source.length() in 1..16L*1024*1024)
        val exports=File(directory,"media-session").apply { mkdirs() }.canonicalFile
        require(exports.toPath().startsWith(directory.canonicalFile.toPath()))
        val target=File(exports,"$key.png")
        if(!target.isFile) {
            val temp=File.createTempFile("art-",".tmp",exports)
            // Windows' media overlay is given a PNG, as before; a JPEG cover is converted for it.
            try { if(source.name.endsWith(".png"))Files.copy(source.toPath(),temp.toPath(),REPLACE_EXISTING)
                    else check(ImageIO.write(checkNotNull(ImageIO.read(source)){"Unreadable cover"},"png",temp))
                  Files.move(temp.toPath(),target.toPath(),REPLACE_EXISTING) }
            finally {temp.delete()}
        }
        target.setLastModified(System.currentTimeMillis())
        exports.listFiles { file->file.name.endsWith(".png") }.orEmpty().filter { it!=target }.sortedByDescending { it.lastModified() }.drop(3).forEach { it.delete() }
        target
    }}
    /** Memory-only fast path for moving the same artwork between desktop surfaces. */
    fun cachedBitmap(key:String):ImageBitmap?=synchronized(bitmaps){bitmaps[key]?.first}
    /** The cover at full size; a cached file that will not decode is removed (audit W12), so it can be fetched again. */
    suspend fun bitmap(key:String):ImageBitmap?=checkedDecode(key){decodeBitmap(key)}
    private suspend fun decodeBitmap(key:String):ImageBitmap?=withContext(decodeDispatcher){
        synchronized(bitmaps){bitmaps[key]?.let{return@withContext it.first}}
        val metadata=metadata(key)?:return@withContext null
        val image=ImageIO.createImageInputStream(File(metadata.path)).use{stream->
            val readers=ImageIO.getImageReaders(stream);if(!readers.hasNext())return@withContext null
            val reader=readers.next();try{reader.input=stream;require(reader.getWidth(0)==metadata.width&&reader.getHeight(0)==metadata.height){"Cached cover dimensions changed"};reader.read(0)}finally{reader.dispose()}
        }.let{read->require(read.width==metadata.width&&read.height==metadata.height);read.withoutLetterboxPixels()}
        val bitmap=opaqueArtworkBitmap(image.pixels,image.width,image.height);val bytes=image.width.toLong()*image.height*4
        synchronized(bitmaps){while(memoryBytes+bytes>ARTWORK_MEMORY_LIMIT_BYTES&&bitmaps.isNotEmpty()){val first=bitmaps.keys.first();memoryBytes-=bitmaps.remove(first)!!.second};bitmaps.put(key,bitmap to bytes)?.let{memoryBytes-=it.second};memoryBytes+=bytes}
        File(metadata.path).setLastModified(System.currentTimeMillis());bitmap
    }
    /**
     * UI-14 (0.50.0): a cover is kept at no more than three bucketed sizes (128, 512, 1200 px) instead of one entry per
     * requested pixel count (the full-size decode the session export uses is separate). A request below a size already
     * decoded is answered by that larger bitmap, so four surfaces no longer hold four copies of one cover (a 1200 px
     * cover took 23 MB of the 64 MB cap across them).
     */
    fun cachedBitmap(key:String,pixels:Int):ImageBitmap? {
        require(pixels in 64..2048)
        return synchronized(bitmaps){artworkMemoryKeys(key,pixels).firstNotNullOfOrNull{bitmaps[it]?.first}}
    }
    suspend fun bitmap(key:String,pixels:Int):ImageBitmap?=checkedDecode(key){decodeBitmap(key,pixels)}
    private suspend fun decodeBitmap(key:String,pixels:Int):ImageBitmap?=withContext(decodeDispatcher){
        require(pixels in 64..2048)
        val cacheKeys=artworkMemoryKeys(key,pixels)
        synchronized(bitmaps){cacheKeys.firstNotNullOfOrNull{bitmaps[it]?.first}}?.let{return@withContext it}
        val metadata=metadata(key)?:return@withContext null
        val bucket=artworkBucketPixels(pixels)
        /*
         * Small and medium surfaces snap to their canonical bucket (128, 256, 512 px) so thumbnails and ~180 dp cards do
         * not decode into 512 px (1 MB) bitmaps. The 1200 bucket keeps the requested size capped at 1200.
         */
        val decodePixels=if(pixels<=ARTWORK_SIZE_BUCKETS[ARTWORK_SIZE_BUCKETS.lastIndex-1])bucket else pixels.coerceAtMost(ARTWORK_SIZE_BUCKETS.last())
        val decoded=ImageIO.createImageInputStream(File(metadata.path)).use{stream->
            val readers=ImageIO.getImageReaders(stream);if(!readers.hasNext())return@withContext null
            val reader=readers.next()
            try{reader.input=stream;require(reader.getWidth(0)==metadata.width&&reader.getHeight(0)==metadata.height)
                val params=reader.defaultReadParam;val shortSide=minOf(metadata.width,metadata.height).coerceAtLeast(1)
                // L5: skipping pixels broke up thin lines and small text, so only a very large picture is read that way;
                // the rest is shrunk in halves below, where every pixel counts.
                val sample=maxOf(1,shortSide/maxOf(DECODE_WHOLE_PIXELS,decodePixels*2))
                params.setSourceSubsampling(sample,sample,0,0);reader.read(0,params)
            }finally{reader.dispose()}
        }.withoutLetterbox()
        val shortDecoded=minOf(decoded.width,decoded.height).coerceAtLeast(1)
        val longDecoded=maxOf(decoded.width,decoded.height).coerceAtLeast(1)
        // Size the shorter side to the decode size (capping the longer side at 2048) so 16:9 thumbnails stay crisp when center-cropped.
        val ratio=minOf(1.0,decodePixels.toDouble()/shortDecoded,2048.0/longDecoded)
        val width=(decoded.width*ratio).toInt().coerceAtLeast(1);val height=(decoded.height*ratio).toInt().coerceAtLeast(1)
        var source=decoded
        while(source.width>=width*2&&source.height>=height*2)source=source.scaledTo(source.width/2,source.height/2,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        val image=source.scaledTo(width,height,java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        val cacheKey="$key@$bucket"
        val bitmap=opaqueArtworkBitmap(image.opaquePixels(owned=true),width,height);val bytes=width.toLong()*height*4
        synchronized(bitmaps){while(memoryBytes+bytes>ARTWORK_MEMORY_LIMIT_BYTES&&bitmaps.isNotEmpty()){val first=bitmaps.keys.first();memoryBytes-=bitmaps.remove(first)!!.second};bitmaps.put(cacheKey,bitmap to bytes)?.let{memoryBytes-=it.second};memoryBytes+=bytes}
        bitmap
    }
    /** UI-14 diagnostic: how many decoded sizes the memory cache holds for [key] (the buckets plus any full-size decode). */
    internal fun memoryEntries(key:String):Int=synchronized(bitmaps){bitmaps.keys.count{it==key||it.startsWith("$key@")}}
    /*
     * Audit W12 (22 November 2026): a damaged cover file counted as cached forever: its decode failed on every visit and
     * nothing replaced it. A decode that fails (with the file there) now removes the entry, and the next obtain fetches it.
     */
    private suspend fun checkedDecode(key:String,decode:suspend()->ImageBitmap?):ImageBitmap? {
        val image=try{decode()}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(error:Exception){invalidate(key);throw error}
        if(image==null)invalidate(key)
        return image
    }
    /** True when [key]'s files were there and are now removed. */
    suspend fun invalidate(key:String):Boolean=withContext(dispatcher){
        if(!key.matches(Regex("[0-9a-f]{64}")))return@withContext false
        val images=listOf(File(directory,"$key.png"),File(directory,"$key.jpg")).filter{it.isFile};if(images.isEmpty())return@withContext false
        synchronized(bitmaps){bitmaps.keys.filter{it==key||it.startsWith("$key@")}.forEach{memoryBytes-=bitmaps.remove(it)!!.second}}
        images.forEach{it.delete()};File(directory,"$key.json").delete();forgetMetadata(key);true
    }
    /** Audit W13: a cached cover's width, read on the artwork threads rather than the UI's. */
    suspend fun width(key:String):Int?=withContext(dispatcher){metadata(key)?.width}
    /** Shorter side of a cached cover, so 16:9 thumbnails still upgrade when their center square is too small. */
    suspend fun minDimension(key:String):Int?=withContext(dispatcher){metadata(key)?.let{minOf(it.width,it.height)}}
    private fun boundedFile(file:File):ByteArray{require(file.length() in 1..16L*1024*1024);return file.inputStream().use{it.readNBytes(16*1024*1024+1)}.also{require(it.size<=16*1024*1024)}}
    private fun decodeWithSkia(encoded: ByteArray): BufferedImage {
        val skia = runCatching { org.jetbrains.skia.Image.makeFromEncoded(encoded) }.getOrNull()
            ?: throw IllegalArgumentException("Unsupported cover image")
        try {
            val w = skia.width
            val h = skia.height
            require(w > 0 && h > 0 && w.toLong() * h <= 32_000_000) { "Cover image dimensions exceed limit" }
            val sample = maxOf(1, (maxOf(w, h) + 2047) / 2048)
            val tw = (w / sample).coerceAtLeast(1)
            val th = (h / sample).coerceAtLeast(1)
            return org.jetbrains.skia.Bitmap.makeFromImage(skia).use { bmp ->
                val out = BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB)
                val pixels = IntArray(tw * th)
                // L6: every pixel in one read; asking for them one at a time took most of the time a WebP cover needs.
                val info = org.jetbrains.skia.ImageInfo(w, h, org.jetbrains.skia.ColorType.BGRA_8888, org.jetbrains.skia.ColorAlphaType.UNPREMUL)
                val all = bmp.readPixels(info, w * 4, 0, 0)
                if (all != null) {
                    val ints = java.nio.ByteBuffer.wrap(all).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer()
                    if (sample == 1) ints.get(pixels, 0, tw * th)
                    else for (y in 0 until th) { val from = (y * sample).coerceAtMost(h - 1) * w; for (x in 0 until tw) pixels[y * tw + x] = ints.get(from + (x * sample).coerceAtMost(w - 1)) }
                } else for (y in 0 until th) for (x in 0 until tw)
                    pixels[y * tw + x] = bmp.getColor((x * sample).coerceAtMost(w - 1), (y * sample).coerceAtMost(h - 1))
                out.setRGB(0, 0, tw, th, pixels, 0, tw)
                out
            }
        } finally {
            skia.close()
        }
    }
    /*
     * Audit W10 (22 November 2026): the cover request was waited for with a blocking get, which cancelling the screen
     * could not stop, so two covers already scrolled away held both artwork slots for up to 25 s. The wait now suspends
     * (freeing its slot) and a cancelled wait cancels the request.
     */
    private suspend fun download(initial:URI):ByteArray {
        networkFetches.incrementAndGet()
        var uri=initial
        repeat(5){
            val host=uri.host?.lowercase().orEmpty();require(uri.scheme=="https"&&uri.userInfo==null&&listOf("ytimg.com","ggpht.com","googleusercontent.com","gstatic.com","music.youtube.com","coverartarchive.org","archive.org").any{host==it||host.endsWith(".$it")}){"Unsupported artwork host"}
            val exchange=http.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).GET().build(),HttpResponse.BodyHandler<ByteArray>{BoundedMediaBody(16L*1024*1024)})
            val response=try{withinProviderDeadline(25_000){exchange.await()}}catch(error:Throwable){exchange.cancel(true);throw error}
            if(response.statusCode() in 300..399){uri=uri.resolve(response.headers().firstValue("Location").orElseThrow()).let{next->if(next.scheme=="http"&&isArchiveHost(next.host))URI("https"+next.toString().removePrefix("http"))else next};return@repeat}
            check(response.statusCode()==200){"Cover request failed (${response.statusCode()})"};return response.body()
        }
        error("Cover redirect limit exceeded")
    }
    /** A cover on the user's own server: asked there only, following nowhere else. */
    private suspend fun downloadOwn(uri:URI):ByteArray {
        networkFetches.incrementAndGet()
        val exchange=JellyfinApi.plain.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).GET().build(),HttpResponse.BodyHandler<ByteArray>{BoundedMediaBody(16L*1024*1024)})
        val response=try{withinProviderDeadline(25_000){exchange.await()}}catch(error:Throwable){exchange.cancel(true);throw error}
        check(response.statusCode()==200){"Cover request failed (${response.statusCode()})"};return response.body()
    }
    /**
     * Lag audit (11 December 2026): every saved cover listed, sized and sorted the whole cache folder (thousands of
     * files) while holding this lock. The folder's size is now kept as a running total from one scan, and the folder is
     * scanned again only when that total passes the limit; [clear] resets it.
     */
    private var diskBytes=-1L
    /*
     * Lag audit (11 December 2026): the scan itself (listing, sizing and sorting thousands of files) runs on its own
     * thread, at most once a minute, so the cover that passed the limit is never held up by it.
     */
    private val evicting=java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastEvictionMs=0L
    private var addedDuringScan=0L
    @Synchronized private fun evictDisk(keep:String,added:Long){
        if(evicting.get())addedDuringScan+=added
        if(diskBytes>=0L){diskBytes+=added;if(diskBytes<=ARTWORK_DISK_LIMIT_BYTES)return}
        val now=System.currentTimeMillis()
        if(diskBytes>=0L&&now-lastEvictionMs<ARTWORK_EVICTION_COOLDOWN_MS)return
        if(!evicting.compareAndSet(false,true))return
        lastEvictionMs=now;addedDuringScan=0L
        Thread({try{scanAndEvict(keep)}catch(_:Exception){}finally{evicting.set(false)}},"RiffArtworkEviction").apply{isDaemon=true;priority=Thread.MIN_PRIORITY;start()}
    }
    /** Runs without the repository's lock, so saving covers carries on during the scan. */
    private fun scanAndEvict(keep:String){
        val images=oldestFirst(directory.listFiles{file->file.name.matches(Regex("[0-9a-f]{64}\\.(png|jpg)"))}.orEmpty())
        var total=images.sumOf{it.length()}
        for(image in images){if(total<=ARTWORK_DISK_LIMIT_BYTES)break;if(image.nameWithoutExtension==keep)continue;val size=image.length();if(image.delete()){total-=size;File(directory,image.nameWithoutExtension+".json").delete();forgetMetadata(image.nameWithoutExtension)}}
        synchronized(this){diskBytes=total+addedDuringScan;addedDuringScan=0L}
    }
    /** Task 13.6 (stage 5 & 6): clears cached artwork files and in-memory bitmaps. */
    @Synchronized fun clear(){
        diskBytes=-1L
        synchronized(bitmaps){bitmaps.clear();memoryBytes=0L}
        synchronized(metadataCache){metadataCache.clear()}
        urlKeys.clear()
        directory.listFiles().orEmpty().forEach{file->
            if(file.isFile&&(file.name.endsWith(".png")||file.name.endsWith(".jpg")||file.name.endsWith(".json")||file.name.endsWith(".ref")))file.delete()
        }
    }
}
private const val ARTWORK_MEMORY_LIMIT_BYTES=64L*1024*1024
private const val ARTWORK_EVICTION_COOLDOWN_MS=60_000L
private const val MAX_URL_REFS=4096
private const val METADATA_CACHE_ENTRIES=512
/** UI-14 + RAM audit: four canonical sizes a decoded cover is kept at; a request snaps up to the smallest bucket that fits. */
internal val ARTWORK_SIZE_BUCKETS=intArrayOf(128,256,512,1200)
internal fun artworkBucketPixels(pixels:Int):Int=ARTWORK_SIZE_BUCKETS.firstOrNull{it>=pixels}?:ARTWORK_SIZE_BUCKETS.last()
/**
 * The memory keys a request may be answered from, smallest bucket first: its own bucket and any larger one, then the
 * full-size decode [ArtworkRepository.bitmap] keeps. A smaller bucket is never offered; it would be visibly soft.
 */
private fun artworkMemoryKeys(key:String,pixels:Int):List<String> {
    val first=ARTWORK_SIZE_BUCKETS.indexOfFirst{it>=pixels}.let{if(it<0)ARTWORK_SIZE_BUCKETS.lastIndex else it}
    val keys=ArrayList<String>(ARTWORK_SIZE_BUCKETS.size-first+1)
    for(index in first..ARTWORK_SIZE_BUCKETS.lastIndex)keys.add("$key@${ARTWORK_SIZE_BUCKETS[index]}")
    keys.add(key)
    return keys
}
/** A cover saved as JPEG at quality 0.92: no visible loss at the sizes Riff draws, a tenth of a PNG's size. */
private fun writeCoverJpeg(image:BufferedImage,target:File){
    val writer=ImageIO.getImageWritersByFormatName("jpeg").next()
    try{ImageIO.createImageOutputStream(target).use{out->writer.output=out
        val param=writer.defaultWriteParam.apply{compressionMode=javax.imageio.ImageWriteParam.MODE_EXPLICIT;compressionQuality=.92f}
        writer.write(null,javax.imageio.IIOImage(image,null,null),param)}}finally{writer.dispose()}
}
/**
 * Live audit, 21 November 2026: each downloaded picture used to sort every `.ref` file by date, reading the date inside
 * the comparator (about 12,000 file reads for 1,200 refs), so both artwork workers spent a second or more per picture
 * and Home's later shelves stayed grey for over a minute. Now nothing is sorted until there are more refs than [limit],
 * and each file's date is read once. Returns how many refs it deleted.
 */
internal fun pruneArtworkRefs(directory:File,limit:Int):Int{
    val refs=directory.listFiles{file->file.name.endsWith(".ref")}.orEmpty()
    if(refs.size<=limit)return 0
    return oldestFirst(refs).take(refs.size-limit).count{it.delete()}
}
/** Files oldest first, each date read once (a date read in the comparator costs a file-system call per comparison). */
internal fun oldestFirst(files:Array<out File>):List<File> = files.map{it to it.lastModified()}.sortedBy{it.second}.map{it.first}
private inline fun java.awt.Graphics2D.useGraphics(action:(java.awt.Graphics2D)->Unit){try{action(this)}finally{dispose()}}

/** A cover up to this many pixels on its shorter side is always read whole. */
private const val DECODE_WHOLE_PIXELS=1440
private fun BufferedImage.scaledTo(width:Int,height:Int,how:Any):BufferedImage=BufferedImage(width,height,BufferedImage.TYPE_INT_RGB).also{small->
    val g=small.createGraphics()
    try{g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,how);g.drawImage(this,0,0,width,height,null)}finally{g.dispose()}
}
