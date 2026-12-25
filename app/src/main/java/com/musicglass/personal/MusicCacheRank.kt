package com.musicglass.personal

import android.content.Context
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.io.File

// Cache reduction, stage 3 (docs/cache-reduction-plan-2026-11-13.md): the 2 GB floor removes audio by a rank that
// counts how often its song was played, not by last touch alone. Age expiry (stage 2) does not use this.

internal const val CACHE_PLAY_BONUS_MS = 3 * 86_400_000L
internal const val CACHE_PLAY_BONUS_MAX = 20
internal const val CACHE_PLAYS_DAYS = 90L

/** A span's rank: its last touch plus three days for each play of its song in the last 90 days, at most 20 plays. */
internal fun cacheRank(lastTouchMs: Long, plays: Int): Long = lastTouchMs + plays.coerceIn(0, CACHE_PLAY_BONUS_MAX) * CACHE_PLAY_BONUS_MS

/**
 * The music cache's evictor: no size limit (owner, 9 November 2026), but whenever the phone would have less than
 * [CACHE_KEEP_FREE_BYTES] free, the lowest-ranked audio ([cacheRank]) goes first, so the cache can never fill it. With
 * no play counts (history off, or before they load) that is least recently used, as Media3's own evictor orders it.
 *
 * Play counts are kept per song (scope, track id) and never read from the database here: [setPlays] and [played] are
 * fed from outside. A changed count re-ranks that song's spans under the same lock, since the set orders by rank.
 *
 * [most] is a size on top of the floor, set by the full Riff's cache keeper (25 December 2026); without one there is none.
 * What plays now and the next songs ([CacheProtection]) never go for the size, and for the floor only when nothing else is left.
 */
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
internal class FreeSpaceCacheEvictor(private val dir:File,private val keepFree:Long=CACHE_KEEP_FREE_BYTES,
    private val free:()->Long={dir.usableSpace}):CacheEvictor {
    private val lock=Any()
    @Volatile var most=Long.MAX_VALUE
    /** The bytes of every span held. */
    private var held=0L
    private var songPlays:Map<Pair<String,String>,Int> = emptyMap()
    /** Plays per cache key, so the comparator parses each key once. Cleared whenever [songPlays] changes. */
    private val keyPlays=HashMap<String,Int>()
    private fun playsOf(key:String):Int=keyPlays.getOrPut(key) {parseAudioCacheKey(key)?.let {songPlays[it]} ?: 0}
    private val spans=java.util.TreeSet<CacheSpan> {a,b->
        val ra=cacheRank(a.lastTouchTimestamp,playsOf(a.key));val rb=cacheRank(b.lastTouchTimestamp,playsOf(b.key))
        if(ra==rb) a.compareTo(b) else ra.compareTo(rb)}
    override fun requiresCacheSpanTouches()=true
    override fun onCacheInitialized() {}
    override fun onStartFile(cache:Cache,key:String,position:Long,length:Long) {evict(cache,maxOf(length,0L))}
    override fun onSpanAdded(cache:Cache,span:CacheSpan) {synchronized(lock) {if(spans.add(span)) held+=span.length};evict(cache,0)}
    override fun onSpanRemoved(cache:Cache,span:CacheSpan) {synchronized(lock) {if(spans.remove(span)) held-=span.length}}
    override fun onSpanTouched(cache:Cache,oldSpan:CacheSpan,newSpan:CacheSpan) {onSpanRemoved(cache,oldSpan);onSpanAdded(cache,newSpan)}
    private fun evict(cache:Cache,needed:Long) {
        // Media3 calls this holding the cache's lock; removeSpan calls back into onSpanRemoved on the same thread.
        while(true) {
            val full=free()-needed<keepFree
            if(!full && synchronized(lock) {held}+needed<=most) return
            val spared=CacheProtection.now()
            val goes=synchronized(lock) {spans.firstOrNull {parseAudioCacheKey(it.key)?.second !in spared} ?: if(full) spans.firstOrNull() else null} ?: return
            cache.removeSpan(goes)
        }
    }
    /** Brings the cache down to the floor and [most] now, instead of at the next write. */
    fun trim(cache:Cache)=evict(cache,0)

    /** Replaces every song's count (the load when the cache opens). Only spans whose count changed are re-ranked. */
    fun setPlays(plays:Map<Pair<String,String>,Int>) = synchronized(lock) {
        val moved=spans.filter {span->parseAudioCacheKey(span.key)?.let {(songPlays[it] ?: 0)!=(plays[it] ?: 0)} == true}
        moved.forEach(spans::remove);songPlays=plays.toMap();keyPlays.clear();spans.addAll(moved)
    }

    /** One more counted play of a song; its spans move up. */
    fun played(scope:String,trackId:String) = synchronized(lock) {
        val song=scope to trackId
        val moved=spans.filter {parseAudioCacheKey(it.key)==song}
        moved.forEach(spans::remove);songPlays=songPlays+(song to (songPlays[song] ?: 0)+1);keyPlays.clear();spans.addAll(moved)
    }

    /** The order the floor would remove spans in now, for tests. */
    internal fun orderForTest():List<CacheSpan> = synchronized(lock) {spans.toList()}
}

/** Each song's plays in the last [CACHE_PLAYS_DAYS] days, every scope, from Encore's daily totals. Reads the database. */
internal fun EncoreRepository.recentSongPlays(nowMs:Long=System.currentTimeMillis()):Map<Pair<String,String>,Int> =
    songPlaysSince(encoreDay(nowMs-CACHE_PLAYS_DAYS*86_400_000L))

/** Loads the counts into the open cache's evictor. Call on I/O after the cache opens; history off leaves every count at 0. */
internal fun loadCachePlays(context:Context) {
    if(!MusicDiskCache.isOpen || !historyEnabled(context)) return
    MusicDiskCache.evictor?.setPlays(AppContainer.get(context).encore.recentSongPlays())
}
