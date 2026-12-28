package com.musicglass.personal

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSink
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * A watched Short keeps its picture on the phone for a while (owner, 28 December 2026: meeting it again fetched the whole
 * of it anew). Its own cache, `cacheDir/short-video-v1`: the least recently watched makes room past [MOST_BYTES], and what
 * nobody watched for [KEEPS_MS] is let go when the cache is opened. Opens lazily, on the loader's thread.
 */
@OptIn(markerClass = [UnstableApi::class])
internal object ShortVideoCache {
    private const val KEEPS_MS = 24 * 60 * 60 * 1000L
    private const val MOST_BYTES = 300L * 1024 * 1024
    @Volatile private var instance: SimpleCache? = null

    fun get(context: Context): SimpleCache = instance ?: synchronized(this) {
        instance ?: run {
            val app = context.applicationContext
            SimpleCache(File(app.cacheDir, "short-video-v1"), LeastRecentlyUsedCacheEvictor(MOST_BYTES), MusicDiskCache.databaseProvider(app))
                .also { cache -> instance = cache; runCatching { letGo(cache) } }
        }
    }

    /** What nobody watched for [KEEPS_MS] goes; the rest stays for the next time. */
    private fun letGo(cache: SimpleCache) {
        val before = System.currentTimeMillis() - KEEPS_MS
        for (key in cache.keys.toList()) {
            val spans = cache.getCachedSpans(key)
            if (spans.isEmpty() || spans.maxOf { it.lastTouchTimestamp } < before) cache.removeResource(key)
        }
    }

    /** [upstream] read through the cache, by the key the Short's picture carries. A SABR stream has no length up front, which is no reason to let it go unkept. */
    fun caching(context: Context, upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        val cache = get(context)
        CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .setCacheWriteDataSinkFactory {
                val sink = CacheDataSink.Factory().setCache(cache).createDataSink()
                object : DataSink {
                    override fun open(spec: DataSpec) {
                        val safe = if (spec.uri.scheme == "sabrvideo") spec.buildUpon().setFlags(spec.flags and DataSpec.FLAG_DONT_CACHE_IF_LENGTH_UNKNOWN.inv()).build() else spec
                        sink.open(safe)
                    }
                    override fun write(buffer: ByteArray, offset: Int, length: Int) = sink.write(buffer, offset, length)
                    override fun close() = sink.close()
                }
            }
            .createDataSource()
    }
}
