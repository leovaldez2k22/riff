package com.musicglass.personal

import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Cache reduction's phone checks (plan stages 0, 1, 2 and 4b) on the debug app, in one run:
 * - stage 0: the `cache_census` line before and after;
 * - stage 1: plays [songs] streamed songs found by search and skips each after a few seconds (rule "skip"), then
 *   downloads one cached song (rule "downloaded") and blocks one with never-play (rule 7), and gathers each
 *   `cache_removed` line;
 * - stage 2: a forced `cache_sweep`;
 * - stage 4b: one song or episode over 15 minutes, played until its `long_song_fetch` line, then sought to a minute
 *   before its end, timing how long until it plays again; the app's memory before and after.
 * Signed out or not, it writes nothing to the account; the never-play entry and the download it made are removed again,
 * and the owner's saved queue is put back paused. Run on the side-by-side debug build only, with media at 0:
 *   adb shell am instrument -w [-e songs 10] [-e long "query"] com.musicglass.personal.debug.test/com.musicglass.personal.CacheChecksInstrumentation
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class CacheChecksInstrumentation : Instrumentation() {
    private var songs = 10
    private var longQuery = "1 hour lofi mix"
    private val queries = listOf("bossa nova classics", "synthwave", "funk 70s", "indie folk", "city pop", "afrobeats", "jazz standards")
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        arguments?.getString("songs")?.toIntOrNull()?.let { songs = it.coerceIn(3, 30) }
        arguments?.getString("long")?.takeIf { it.isNotBlank() }?.let { longQuery = it }
        start()
    }

    private val report by lazy { java.io.File(targetContext.filesDir, "cache-checks.txt").apply { writeText("") } }
    private fun status(key: String, value: String) {
        android.util.Log.i("CacheChecks", "$key=$value"); report.appendText("$key=$value\n")
        sendStatus(1, Bundle().apply { putString(key, value) })
    }
    private fun memoryMb(): String {
        val info = android.os.Debug.MemoryInfo().also(android.os.Debug::getMemoryInfo)
        return "pss=${info.totalPss / 1024} java=${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1_048_576}"
    }

    override fun onStart() {
        val result = Bundle()
        androidx.test.platform.app.InstrumentationRegistry.registerInstance(this, Bundle())
        val context = targetContext
        val savedQueue = phoneSavedQueue(context)
        val started = System.currentTimeMillis()
        val kept = LinkedHashSet<String>()
        fun gather() = PlaybackEventLog(context).recent().filter { line -> line.substringBefore(' ').toLongOrNull()?.let { it >= started } == true &&
            line.substringAfter(' ').let { it.startsWith("cache_") || it.startsWith("long_song_fetch") } }.forEach { kept += it }
        try {
            val activity = startActivitySync(android.content.Intent(context, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            runOnMainSync { activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            val provider = YouTubeMusicProvider.shared(context)
            runBlocking {
                withTimeout(20_000) { while (!MusicDiskCache.isOpen) delay(200) }
                status("census_before", withContext(Dispatchers.IO) { MusicDiskCache.census(context) })
                val found = LinkedHashMap<String, ProviderTrack>()
                for (q in queries) {
                    provider.search(q).getOrNull().orEmpty()
                        .filter { it.isMusic && !it.isLive && (it.durationMs ?: 200_000L) in 120_000L..420_000L }.take(3).forEach { found.putIfAbsent(it.videoId, it) }
                    if (found.size >= songs) break
                }
                val queue = found.values.take(songs)
                check(queue.size >= 3) { "too few songs found: ${queue.size}" }
                status("queue", "${queue.size} songs")
                val gateway = withContext(Dispatchers.Main) { MusicPlaybackGateway(context) }
                withTimeout(15_000) { while (!withContext(Dispatchers.Main) { gateway.state.ready }) delay(50) }
                val controller = withContext(Dispatchers.IO) {
                    withContext(Dispatchers.Main) { MediaController.Builder(context, SessionToken(context, android.content.ComponentName(context, MusicPlaybackService::class.java))).buildAsync() }
                        .get(15, java.util.concurrent.TimeUnit.SECONDS)
                }
                suspend fun playingId(): String? = withContext(Dispatchers.Main) {
                    controller.currentMediaItem?.mediaId?.takeIf { controller.isPlaying && controller.playbackState == Player.STATE_READY }
                }
                try {
                    // Stage 1, rule "skip": each song plays a few seconds (so part of it is cached), then is skipped.
                    withContext(Dispatchers.Main) { gateway.playCollection(queue, 0, "Cache checks", false) }
                    var played = 0
                    val durations = HashMap<String, Long>()
                    for (i in queue.indices) {
                        val id = "yt:${queue[i].videoId}"
                        val ok = withTimeoutOrNull(60_000) { while (playingId() != id) delay(250); true } == true
                        if (ok) {
                            played++
                            val d = withContext(Dispatchers.Main) { controller.duration }
                            if (d > 0L) durations[queue[i].videoId] = d
                            delay(8_000)
                        }
                        if (i < queue.lastIndex) withContext(Dispatchers.Main) { controller.seekToNextMediaItem() }
                        delay(1_000); gather()
                    }
                    withContext(Dispatchers.Main) { controller.pause() }
                    status("skipped", "$played of ${queue.size} played then skipped")
                    delay(4_000); gather()
                    status("census_after_skips", withContext(Dispatchers.IO) { MusicDiskCache.census(context) })

                    // Stage 1, rule "downloaded": one short cached song (<= 6 min, since search leaves durationMs null) is downloaded.
                    val store = OfflineMusicStore.get(context)
                    val toDownload = queue.lastOrNull { (durations[it.videoId] ?: Long.MAX_VALUE) in 60_000L..360_000L } ?: queue.last()
                    if (toDownload.videoId != queue.last().videoId) {
                        withContext(Dispatchers.Main) { gateway.playCollection(listOf(toDownload), 0, "Cache checks dl", false) }
                        val dlId = "yt:${toDownload.videoId}"
                        if (withTimeoutOrNull(30_000) { while (playingId() != dlId) delay(250); true } == true) delay(5_000)
                        withContext(Dispatchers.Main) { controller.stop(); controller.clearMediaItems() }
                        delay(2_500)
                    } else {
                        withContext(Dispatchers.Main) { controller.stop(); controller.clearMediaItems() }
                        delay(2_500)
                    }
                    if (store.canSave) {
                        store.enqueueSongs(listOf(toDownload)); DownloadCoordinator.start(context)
                        val done = withTimeoutOrNull(5 * 60_000L) { while (store.audio(store.currentScope, toDownload.videoId) == null) delay(2_000); true }
                        status("download", if (done == true) "done" else "timed out")
                        delay(3_000); gather()
                    } else status("download", "this build cannot save downloads")

                    // Stage 1, rule 7: one cached song blocked with never-play leaves the cache.
                    // Re-cache queue.first() (rule=skip removed it above) by playing 5 s and pausing without skipping.
                    val scope = store.currentScope
                    val blockedTrack = queue.first()
                    withContext(Dispatchers.Main) { gateway.playCollection(listOf(blockedTrack), 0, "Cache checks block", false) }
                    val blockedId = "yt:${blockedTrack.videoId}"
                    if (withTimeoutOrNull(30_000) { while (playingId() != blockedId) delay(250); true } == true) delay(5_000)
                    // Clear the player so CacheDataSink commits its span and CacheProtection releases blockedTrack.
                    withContext(Dispatchers.Main) { controller.stop(); controller.clearMediaItems() }
                    delay(2_500)
                    val blocked = NeverPlayEntry(blockedTrack.videoId, false, blockedTrack.title, System.currentTimeMillis())
                    NeverPlayStore.get(context).add(scope, blocked)
                    cleanNeverPlay(context, scope, listOf(blocked))
                    delay(3_000); gather()

                    // Stage 2: the sweep, forced (it runs at most daily by itself).
                    withContext(Dispatchers.IO) { sweepCache(context, force = true) }
                    gather()
                    status("census_after", withContext(Dispatchers.IO) { MusicDiskCache.census(context) })

                    // Stage 4b: a long song loads to its end; a jump near the end is instant; memory stays flat.
                    // Search cards do not carry durationMs, so resolve up to 5 candidates per query to find a 15–45 min track.
                    val longQueries = listOf(longQuery, "Pink Floyd Echoes", "Mike Oldfield Tubular Bells", "Beethoven Symphony 9").distinct()
                    var long: ProviderTrack? = null
                    outer@ for (q in longQueries) {
                        val hits = provider.search(q).getOrNull().orEmpty().filter { !it.isLive }.take(5)
                        for (hit in hits) {
                            val dur = hit.durationMs ?: provider.resolve(StreamRequest(hit.videoId)).getOrNull()?.durationMs ?: 0L
                            if (dur in (15 * 60_000L + 1)..(45 * 60_000L)) { long = hit.copy(durationMs = dur); break@outer }
                        }
                    }
                    if (long == null) status("long", "no song over 15 minutes found for \"$longQuery\"")
                    else {
                        status("long", "${long.durationMs!! / 60_000} min; memory before ${memoryMb()}")
                        withContext(Dispatchers.Main) { gateway.playCollection(listOf(long), 0, "Cache checks long", false) }
                        val id = "yt:${long.videoId}"
                        withTimeoutOrNull(60_000) { while (playingId() != id) delay(250) }
                        val whole = withTimeoutOrNull(10 * 60_000L) {
                            while (true) { gather(); if (kept.any { it.substringAfter(' ').startsWith("long_song_fetch") }) break; delay(2_000) }
                            true
                        }
                        status("long_fetch", if (whole == true) kept.last { it.substringAfter(' ').startsWith("long_song_fetch") }.substringAfter(' ') else "no long_song_fetch line in 10 minutes")
                        val buffered = withContext(Dispatchers.Main) { "${controller.bufferedPosition / 1000}/${controller.duration / 1000} s" }
                        val t0 = System.nanoTime()
                        withContext(Dispatchers.Main) { controller.seekTo(controller.duration - 60_000) }
                        delay(100)
                        withTimeoutOrNull(30_000) { while (playingId() != id) delay(20) }
                        status("long_seek", "buffered $buffered; played again ${(System.nanoTime() - t0) / 1_000_000} ms after a jump to a minute before the end; memory after ${memoryMb()}")
                        withContext(Dispatchers.Main) { controller.pause() }
                    }

                    // Put back what the run added: the never-play entry and the download.
                    NeverPlayStore.get(context).remove(scope, blocked.key, false)
                    if (store.canSave) runCatching { store.remove(store.currentScope, toDownload.videoId, exclude = false) }
                } finally {
                    withContext(Dispatchers.Main) { controller.pause() }
                    if (savedQueue != null) {
                        val file = java.io.File(context.cacheDir, "queue-request-${java.util.UUID.randomUUID()}.json").apply { writeText(encodePlaybackSnapshot(savedQueue)) }
                        withContext(Dispatchers.Main) {
                            controller.sendCustomCommand(SessionCommand(PLAY_CATALOG_QUEUE, Bundle.EMPTY), Bundle().apply { putString("queueFile", file.name); putBoolean("autoplay", false) })
                        }.get(10, java.util.concurrent.TimeUnit.SECONDS)
                    }
                    withContext(Dispatchers.Main) { controller.release() }
                }
                gather()
                kept.forEachIndexed { n, line -> status("line$n", line.substringAfter(' ').take(300)) }
                result.putString("lines", "${kept.size}")
            }
            finish(android.app.Activity.RESULT_OK, result)
        } catch (e: Throwable) {
            gather(); kept.forEachIndexed { n, line -> runCatching { status("line$n", line.substringAfter(' ').take(300)) } }
            result.putString("error", "${e::class.java.simpleName}: ${e.message}")
            finish(android.app.Activity.RESULT_CANCELED, result)
        }
    }
}
