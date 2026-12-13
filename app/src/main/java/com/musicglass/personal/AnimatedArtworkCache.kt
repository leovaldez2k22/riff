package com.musicglass.personal

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.StatFs
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSink
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

internal const val ANIMATED_ARTWORK_DIR = "animated-artwork-v1"
internal const val ANIMATED_ARTWORK_URLS_FILE = "animated-artwork-urls-v1.tsv"
internal const val ANIMATED_ARTWORK_MAX_BYTES = 150L * 1024 * 1024

internal const val MAX_ANIMATED_VIDEO_SIZE = 720
private const val MAX_ANIMATED_VIDEO_FPS = 30
internal const val ANIMATED_COVER_BUFFER_BYTES = 4 * 1024 * 1024

private const val MAX_URL_INDEX_ROWS = 512
private const val URL_INDEX_TTL_MS = 14L * 86_400_000L

/**
 * Bounded TSV index mapping `videoId -> AnimatedCover` so reopening Now Playing skips network search.
 * Call on I/O only.
 */
internal class AnimatedArtworkUrlIndex(
    private val file: File,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val allowLoopbackForTests: Boolean = false,
) {
    private data class StoredRow(val cover: AnimatedCover, val updatedAtMs: Long)

    private val lock = Any()
    private val rows = LinkedHashMap<String, StoredRow>()
    private var loaded = false

    fun get(videoId: String): AnimatedCover? = synchronized(lock) {
        ensureLoaded()
        val row = rows[videoId] ?: return null
        val now = wallClock()
        if (now - row.updatedAtMs > URL_INDEX_TTL_MS || now < row.updatedAtMs - URL_INDEX_TTL_MS) {
            rows.remove(videoId)
            persistLocked()
            return null
        }
        row.cover
    }

    fun put(cover: AnimatedCover) = synchronized(lock) {
        if (!isAllowedAnimatedArtworkUrl(cover.primaryUrl, allowLoopbackForTests)) return
        ensureLoaded()
        rows.remove(cover.videoId)
        rows[cover.videoId] = StoredRow(cover, wallClock())
        pruneLocked()
        persistLocked()
    }

    fun clear() = synchronized(lock) {
        loaded = true
        rows.clear()
        runCatching { if (file.exists()) file.delete() }
    }

    fun size(): Int = synchronized(lock) {
        ensureLoaded()
        rows.size
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        val now = wallClock()
        runCatching {
            file.readLines().forEach { line ->
                if (line.isBlank()) return@forEach
                val parts = line.split('\t')
                if (parts.size < 6) return@forEach
                val videoId = parts[0]
                val source = AnimatedCoverSource.fromKey(parts[1]) ?: return@forEach
                val mimeType = parts[2]
                val primaryUrl = parts[3]
                val fallbackUrl = parts[4].ifEmpty { null }
                val tallUrl = if (parts.size >= 7) parts[5].ifEmpty { null } else null
                val updatedAt = (if (parts.size >= 7) parts[6] else parts[5]).toLongOrNull() ?: return@forEach
                if (videoId.isBlank() || mimeType.isBlank()) return@forEach
                if (!isAllowedAnimatedArtworkUrl(primaryUrl, allowLoopbackForTests)) return@forEach
                if (fallbackUrl != null && !isAllowedAnimatedArtworkUrl(fallbackUrl, allowLoopbackForTests)) return@forEach
                if (now - updatedAt > URL_INDEX_TTL_MS) return@forEach
                rows[videoId] = StoredRow(
                    AnimatedCover(videoId, source, primaryUrl, fallbackUrl, tallUrl, mimeType),
                    updatedAt,
                )
            }
        }
        pruneLocked()
    }

    private fun pruneLocked() {
        val now = wallClock()
        val iter = rows.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (now - entry.value.updatedAtMs > URL_INDEX_TTL_MS) iter.remove()
        }
        while (rows.size > MAX_URL_INDEX_ROWS) {
            rows.remove(rows.keys.first())
        }
    }

    private fun persistLocked() {
        runCatching {
            file.parentFile?.mkdirs()
            val sb = StringBuilder()
            rows.values.forEach { (cover, updatedAt) ->
                sb.append(cleanField(cover.videoId)).append('\t')
                    .append(cleanField(cover.source.key)).append('\t')
                    .append(cleanField(cover.mimeType)).append('\t')
                    .append(cleanField(cover.primaryUrl)).append('\t')
                    .append(cleanField(cover.fallbackUrl.orEmpty())).append('\t')
                    .append(cleanField(cover.tallUrl.orEmpty())).append('\t')
                    .append(updatedAt).append('\n')
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(sb.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(sb.toString())
                tmp.delete()
            }
        }
    }

    private fun cleanField(value: String): String =
        value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim()
}

/**
 * Bounded 150 MiB disk cache for animated cover streams (`cacheDir/animated-artwork-v1`).
 * Respects [CACHE_KEEP_FREE_BYTES] (2 GiB) before writing and opens lazily on I/O only.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object AnimatedArtworkCache {
    @Volatile private var cacheInstance: SimpleCache? = null
    @Volatile private var indexInstance: AnimatedArtworkUrlIndex? = null
    @Volatile internal var onCleared: (() -> Unit)? = null

    val isOpen: Boolean get() = cacheInstance != null

    fun get(context: Context): SimpleCache = cacheInstance ?: synchronized(this) {
        cacheInstance ?: run {
            val app = context.applicationContext
            val dir = File(app.cacheDir, ANIMATED_ARTWORK_DIR)
            SimpleCache(
                dir,
                LeastRecentlyUsedCacheEvictor(ANIMATED_ARTWORK_MAX_BYTES),
                MusicDiskCache.databaseProvider(app),
            ).also { cacheInstance = it }
        }
    }

    fun index(context: Context): AnimatedArtworkUrlIndex = indexInstance ?: synchronized(this) {
        indexInstance ?: AnimatedArtworkUrlIndex(
            File(context.applicationContext.cacheDir, ANIMATED_ARTWORK_URLS_FILE),
        ).also { indexInstance = it }
    }

    fun dataSourceFactory(
        context: Context,
        client: OkHttpClient = animatedArtworkHttpClient,
        storageCapacity: (File) -> StorageCapacity = { dir ->
            val target = if (dir.exists()) dir else dir.parentFile ?: dir
            StatFs(target.absolutePath).let { StorageCapacity(it.availableBytes, it.totalBytes) }
        },
    ): CacheDataSource.Factory {
        val app = context.applicationContext
        val cache = get(app)
        val cacheDir = File(app.cacheDir, ANIMATED_ARTWORK_DIR)
        val upstream = DataSource.Factory { OkHttpStreamDataSource(client, emptyMap()) }
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .setCacheWriteDataSinkFactory {
                val delegate = CacheDataSink.Factory().setCache(cache).createDataSink()
                FreeFloorDataSink(delegate) {
                    runCatching { storageCapacity(cacheDir).availableBytes > CACHE_KEEP_FREE_BYTES }
                        .getOrDefault(false)
                }
            }
    }

    /** True when the disk cache already holds cached bytes for [url] (enables offline/metered playback). */
    fun hasCachedBytes(context: Context, url: String): Boolean {
        val dir = File(context.applicationContext.cacheDir, ANIMATED_ARTWORK_DIR)
        if (cacheInstance == null && !dir.exists()) return false
        return runCatching {
            val cache = get(context)
            cache.getCachedSpans(url).any { it.isCached && it.length > 0 }
        }.getOrDefault(false)
    }

    fun usedBytes(context: Context): Long {
        val cacheDir = context.applicationContext.cacheDir
        return folderBytes(File(cacheDir, ANIMATED_ARTWORK_DIR)) +
            File(cacheDir, ANIMATED_ARTWORK_URLS_FILE).length()
    }

    /** Clears both cached video bytes and the URL index. Call on I/O. */
    fun clear(context: Context) {
        val app = context.applicationContext
        val existing = cacheInstance
        if (existing != null) {
            existing.keys.toList().forEach { key -> runCatching { existing.removeResource(key) } }
        } else {
            File(app.cacheDir, ANIMATED_ARTWORK_DIR).listFiles()?.forEach { it.deleteRecursively() }
        }
        clearUrls(app)
    }

    /** Clears persisted and in-memory `videoId -> url` index rows (e.g. account local-data deletion). */
    fun clearUrls(context: Context) {
        val app = context.applicationContext
        indexInstance?.clear()
        File(app.cacheDir, ANIMATED_ARTWORK_URLS_FILE).let { if (it.exists()) it.delete() }
        onCleared?.invoke()
    }

    internal fun resetForTests() = synchronized(this) {
        runCatching { cacheInstance?.release() }
        cacheInstance = null
        indexInstance = null
        onCleared = null
    }
}

/**
 * Skips writing to disk whenever available space falls at or below [CACHE_KEEP_FREE_BYTES] (2 GiB),
 * allowing playback to stream without crowding offline downloads or Sing.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class FreeFloorDataSink(
    private val delegate: DataSink,
    private val hasHeadroom: () -> Boolean,
) : DataSink {
    private var writing = false

    override fun open(dataSpec: DataSpec) {
        writing = hasHeadroom()
        if (writing) delegate.open(dataSpec)
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        if (writing) delegate.write(buffer, offset, length)
    }

    override fun close() {
        if (writing) {
            writing = false
            delegate.close()
        }
    }
}

/**
 * Compact buffer policy for short silent looping animated covers (~5–8 s clips): avoids ExoPlayer's default 50 s
 * video allocator pool while keeping seamless loop playback.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun animatedCoverLoadControl(): DefaultLoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(2_000, 6_000, 500, 1_000)
    .setTargetBufferBytes(ANIMATED_COVER_BUFFER_BYTES)
    .setBackBuffer(0, false)
    .build()

/**
 * Silent, audio-focus-free ExoPlayer capped to 720p @ 30 fps with audio tracks disabled and a compact 4 MiB buffer.
 * Never steals or ducks Riff's main playback session.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun newAnimatedCoverPlayer(
    context: Context,
    dataSourceFactory: DataSource.Factory,
): ExoPlayer = ExoPlayer.Builder(context.applicationContext)
    .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
    .setLoadControl(animatedCoverLoadControl())
    .build()
    .apply {
        volume = 0f
        setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
        repeatMode = Player.REPEAT_MODE_ONE
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .setMaxVideoSize(MAX_ANIMATED_VIDEO_SIZE, MAX_ANIMATED_VIDEO_SIZE)
            .setMaxVideoFrameRate(MAX_ANIMATED_VIDEO_FPS)
            .build()
    }

private const val ANIMATED_ARTWORK_CLEAR_JOB = 15302
private const val ANIMATED_ARTWORK_MAINT_PREFS = "animated_artwork_maintenance"
private const val LAST_CLEAR_DAY_KEY = "last_clear_day"
private val DAILY_CLEAR_AT: LocalTime = LocalTime.of(4, 0)
private const val DAILY_CLEAR_WINDOW_MS = 15 * 60_000L

/** Next local 04:00 boundary strictly after [now]. */
internal fun nextDailyClearAt4Am(now: ZonedDateTime): ZonedDateTime {
    val today4Am = now.toLocalDate().atTime(DAILY_CLEAR_AT).atZone(now.zone)
    return if (now.isBefore(today4Am)) today4Am else today4Am.plusDays(1)
}

/** Most recent local 04:00 date boundary at or before [now] (used to catch missed clears after power-off). */
internal fun latestDailyClearBoundary(now: ZonedDateTime): LocalDate =
    if (now.toLocalTime().isBefore(DAILY_CLEAR_AT)) now.toLocalDate().minusDays(1) else now.toLocalDate()

/**
 * Clears the animated cover cache every day at 04:00 local time, independent of all other caches,
 * charging state, idle state, or network conditions.
 */
internal object AnimatedArtworkDailyClear {
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(ANIMATED_ARTWORK_MAINT_PREFS, Context.MODE_PRIVATE)

    fun schedule(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
        val app = context.applicationContext
        val scheduler = app.getSystemService(JobScheduler::class.java) ?: return
        val next = nextDailyClearAt4Am(now)
        val latency = (next.toInstant().toEpochMilli() - now.toInstant().toEpochMilli()).coerceAtLeast(1_000L)
        val job = JobInfo.Builder(ANIMATED_ARTWORK_CLEAR_JOB, ComponentName(app, AnimatedArtworkClearJob::class.java))
            .setMinimumLatency(latency)
            .setOverrideDeadline(latency + DAILY_CLEAR_WINDOW_MS)
            .setPersisted(true)
            .build()
        scheduler.schedule(job)
    }

    fun runDailyClear(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
        val app = context.applicationContext
        AnimatedArtworkCache.clear(app)
        prefs(app).edit().putString(LAST_CLEAR_DAY_KEY, latestDailyClearBoundary(now).toString()).apply()
        schedule(app, now)
    }

    /**
     * Called on app start (IO thread): runs a catch-up clear if a 04:00 boundary passed while the device was off,
     * and ensures the next 04:00 JobScheduler job is armed.
     */
    fun onAppStart(context: Context, now: ZonedDateTime = ZonedDateTime.now()): Boolean {
        val app = context.applicationContext
        val store = prefs(app)
        val boundary = latestDailyClearBoundary(now).toString()
        val last = store.getString(LAST_CLEAR_DAY_KEY, null)
        val cleared = when {
            last == null -> {
                store.edit().putString(LAST_CLEAR_DAY_KEY, boundary).apply()
                false
            }
            last != boundary -> {
                AnimatedArtworkCache.clear(app)
                store.edit().putString(LAST_CLEAR_DAY_KEY, boundary).apply()
                true
            }
            else -> false
        }
        schedule(app, now)
        return cleared
    }
}

class AnimatedArtworkClearJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AnimatedArtworkDailyClear.runDailyClear(this@AnimatedArtworkClearJob)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}
