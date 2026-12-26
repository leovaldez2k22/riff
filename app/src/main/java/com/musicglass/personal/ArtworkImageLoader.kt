package com.musicglass.personal

import android.content.Context
import android.net.Uri
import coil3.EventListener
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.map.Mapper
import coil3.request.Options
import okhttp3.OkHttpClient
import coil3.network.HttpException
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import okio.Path.Companion.toOkioPath

/** Coil 3.3.0's own folder name under the app's cache folder, kept so the artwork already cached stays valid. */
internal const val ARTWORK_DISK_DIR = "coil3_disk_cache"
/**
 * Cache reduction, stage 5 (owner, 13 Nov: 100 MB). Coil's default was 2 % of the disk, at most 250 MB.
 */
internal const val ARTWORK_DISK_BYTES = 100L * 1024 * 1024
/** Bounded decoded-artwork RAM cache (~12 % of app heap ≈ 24–32 MB instead of Coil's 20–25 % default). */
internal const val ARTWORK_MEMORY_PERCENT = 0.12
/** On a phone with more than 4 GB: covers that went by a moment ago are still there when the list comes back. */
internal const val ARTWORK_MEMORY_ROOMY = 0.20
internal fun artworkMemoryPercent(modest: Boolean) = if (modest) ARTWORK_MEMORY_PERCENT else ARTWORK_MEMORY_ROOMY
@Volatile private var artworkMemoryCache: MemoryCache? = null

/** Trims decoded artwork RAM under memory pressure without initializing Coil if it has not been built yet. */
internal fun trimArtworkMemoryCache() {
    val cache = artworkMemoryCache ?: return
    cache.trimToSize((cache.maxSize / 4L).coerceAtLeast(0L))
}

/** Settings → Storage: empties the artwork disk and memory caches. Call on I/O. */
internal fun clearArtwork(context: Context) {
    val loader = SingletonImageLoader.get(context)
    loader.diskCache?.clear(); loader.memoryCache?.clear()
}

/** The artwork disk cache: Coil's folder, with the stage 5 limit. */
internal fun artworkDiskCache(context: Context): DiskCache =
    DiskCache.Builder().directory(context.applicationContext.cacheDir.resolve(ARTWORK_DISK_DIR).toOkioPath()).maxSizeBytes(ARTWORK_DISK_BYTES).build()

/**
 * One client for every artwork request (C3-05). A client per distinct artwork URL meant a new dispatcher, connection
 * pool, route database and DNS cache for each cover, so tens of TLS handshakes and thread pools per Home or Search
 * screen, and none of the playback client's connection reuse.
 */
internal val artworkHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        // Some uploads have no max-resolution cover; keep their standard cover usable.
        if (response.code == 404 && request.url.host == "i.ytimg.com" &&
            request.url.encodedPath.endsWith("/maxresdefault.jpg") ||
            response.code == 404 && request.url.host == "i.ytimg.com" &&
            request.url.encodedPath.endsWith("/maxresdefault.webp")) {
            response.close()
            chain.proceed(request.newBuilder().url(request.url.newBuilder()
                .encodedPath(request.url.encodedPath.replace("/maxresdefault.", "/hqdefault."))
                .build()).build())
        } else response
    }.build()
}

/** What Coil asks for each artwork fetch: the same client every time. */
internal fun artworkCallFactory(): okhttp3.Call.Factory = artworkHttpClient

/** One cached artwork pipeline; network support does not depend on service-loader packaging. */
internal fun configureArtworkLoader(context: Context) {
    SingletonImageLoader.setSafe {
        ImageLoader.Builder(context.applicationContext)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context.applicationContext, artworkMemoryPercent(DeviceClass.modest(context.applicationContext)))
                    .build()
                    .also { artworkMemoryCache = it }
            }
            .diskCache { artworkDiskCache(context) }
            .components {
                add(object : Mapper<String, String> {
                    override fun map(data: String, options: Options): String {
                        val reqW = (options.size.width as? coil3.size.Dimension.Pixels)?.px ?: artworkTargetPx
                        val reqH = (options.size.height as? coil3.size.Dimension.Pixels)?.px ?: artworkTargetPx
                        val maxDim = maxOf(reqW, reqH)
                        val target = when {
                            maxDim <= 256 -> 256
                            maxDim <= 512 -> 512
                            else -> artworkTargetPx
                        }
                        return highQualityArtworkUrl(data, target)
                    }
                })
                add(OkHttpNetworkFetcherFactory(callFactory = ::artworkCallFactory))
            }
            .eventListenerFactory {
                object : EventListener() {
                    override fun onError(request: ImageRequest, result: ErrorResult) {
                        val host = (request.data as? String)?.let { Uri.parse(it).host }
                        val causes = generateSequence(result.throwable) { it.cause }.take(4)
                            .joinToString(">") { it.javaClass.simpleName }
                        val status = (result.throwable as? HttpException)?.response?.code
                        // Never log artwork URLs, request headers, account data, or exception messages.
                        diagnosticLogcat("RiffArtwork", "load_failed host=${hostClass(host)} causes=$causes http=${status ?: 0}", warning = true)
                    }
                }
            }
            .build()
    }
}