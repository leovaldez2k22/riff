package com.musicglass.personal

import kotlinx.coroutines.withContext
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.StatFs
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// One keeper for everything Riff holds only so that it need not be loaded again (owner, 25 December 2026). It replaces "no size
// limit, no background job" of docs/cache-reduction-plan-2026-11-13.md; the free floor, the order and the daily rules stay.

private const val MB = 1024L * 1024
internal const val CACHE_LEAST = 256 * MB
internal const val CACHE_MOST = 8 * 1024 * MB
/** What the user can choose instead of Automatic, which is 0. */
internal val CACHE_SIZES = listOf(0L, 512 * MB, 1024 * MB, 2048 * MB, 4096 * MB, 8192 * MB, 16_384 * MB)

/**
 * How large the music cache may be: a fifth of what the phone could spare if the cache were gone, so it shrinks as the phone
 * fills up. A twentieth of the phone, and at least [CACHE_KEEP_FREE_BYTES], does not count as spare.
 */
internal fun cacheLimit(chosen: Long, free: Long, held: Long, whole: Long): Long = if (chosen > 0) chosen else
    ((free + held - maxOf(CACHE_KEEP_FREE_BYTES, whole / 20)) / 5).coerceIn(CACHE_LEAST, CACHE_MOST)

private val LEFT = Regex("(ringtone|clip|ringtone_fade)\\.part|sing-\\d+\\.raw|sing-source-\\d+|copy-.+|m4a_export|shared_lyrics")
private const val LEFT_MS = 86_400_000L
/** What an export, a share or a copy left in the cache folder and nobody has touched for a day. Everything else there has a keeper of its own or is in use. */
internal fun leftovers(folder: File, nowMs: Long): List<File> = folder.listFiles().orEmpty().filter { LEFT.matches(it.name) && nowMs - it.walkTopDown().maxOf(File::lastModified) > LEFT_MS }

internal data class CacheState(val held: Long, val limit: Long, val cleanedAt: Long)

internal object CacheKeeper {
    private const val JOB = 745; private const val DAY_MS = 86_400_000L; private const val LIGHT_MS = 30 * 60_000L
    private const val SIZE = "size"; private const val CLEANED = "cleaned_at"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private val one = Mutex(); @Volatile private var lightAt = 0L
    private fun prefs(context: Context) = context.getSharedPreferences(MUSIC_CACHE_PREFS, Context.MODE_PRIVATE)
    fun chosen(context: Context): Long = prefs(context).getLong(SIZE, 0L).takeIf { it in CACHE_SIZES } ?: 0L
    /** Call on I/O: a smaller size takes effect at once. */
    fun choose(context: Context, size: Long) { require(size in CACHE_SIZES); prefs(context).edit().putLong(SIZE, size).apply(); trim(context) }

    /** The process began: a clean-up when Riff goes out of sight or the phone fills up, and one a day while it lies unused. */
    fun started(context: Context) { val app = context.applicationContext
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) { if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) light(app) }
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java") override fun onLowMemory() = Unit })
        @Suppress("DEPRECATION") app.registerReceiver(object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) = light(app, now = true) }, IntentFilter(Intent.ACTION_DEVICE_STORAGE_LOW))
        scope.launch { schedule(app) } }
    private fun schedule(app: Context) { val jobs = app.getSystemService(JobScheduler::class.java) ?: return; if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(app, CacheKeeperJob::class.java)).setPeriodic(DAY_MS).setRequiresDeviceIdle(true).setPersisted(true).build()) }

    /** The music cache is open. Until now nothing knew how large it is. */
    fun ready(context: Context) = trim(context)
    private fun light(app: Context, now: Boolean = false) { val time = android.os.SystemClock.elapsedRealtime(); if (!now && lightAt != 0L && time - lightAt < LIGHT_MS) return; lightAt = time
        scope.launch { one.withLock { try { trim(app); leave(app) } catch (e: CancellationException) { throw e } catch (_: Exception) { /* The daily one comes by as well. */ } } } }

    /** Everything at once: the daily rules, the size, and what was left lying about. @return the bytes that went. Call on I/O. */
    suspend fun clean(context: Context, nowMs: Long = System.currentTimeMillis()): Long = one.withLock { val before = folderBytes(context.cacheDir)
        MusicDiskCache.get(context)
        // The counts only make the order better.
        try { loadCachePlays(context) } catch (_: Exception) { }
        sweepCache(context, nowMs, force = true); trim(context); leave(context, nowMs)
        // Moving covers are loaded again in a moment, so they go first when the phone is nearly full.
        if (context.cacheDir.usableSpace < CACHE_KEEP_FREE_BYTES) AnimatedArtworkCache.clear(context)
        prefs(context).edit().putLong(CLEANED, nowMs).apply(); (before - folderBytes(context.cacheDir)).coerceAtLeast(0) }
    fun state(context: Context): CacheState { val held = MusicDiskCache.cachedBytes(context); return CacheState(held, limit(context, held), prefs(context).getLong(CLEANED, 0L)) }

    private fun limit(context: Context, held: Long): Long { val room = StatFs(context.cacheDir.absolutePath); return cacheLimit(chosen(context), room.availableBytes, held, room.totalBytes) }
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun trim(context: Context) { if (!MusicDiskCache.isOpen) return; val keeper = MusicDiskCache.evictor ?: return; val cache = MusicDiskCache.get(context); keeper.most = limit(context, cache.cacheSpace); keeper.trim(cache) }
    private fun leave(context: Context, nowMs: Long = System.currentTimeMillis()) = leftovers(context.cacheDir, nowMs).forEach { it.deleteRecursively() }
}

/** [CacheKeeper.clean] for a tap, and what to say of it. */
internal suspend fun tidied(context: Context): String = try { cleanedWords(withContext(Dispatchers.IO) { CacheKeeper.clean(context) }) } catch (e: CancellationException) { throw e } catch (_: Exception) { string(R.string.storage_could_not_clear) }

/** Once a day while nobody uses the phone. */
class CacheKeeperJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { try { CacheKeeper.clean(applicationContext) } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Tomorrow again. */ }; jobFinished(params, false) }
        return true }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return false }
}
