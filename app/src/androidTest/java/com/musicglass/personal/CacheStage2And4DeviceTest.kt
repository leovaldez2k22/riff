package com.musicglass.personal

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.WindowManager
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cache reduction remaining phone measurements:
 * - Stage 2: age expiry when time advances past 30 days (`sweepCache(..., nowMs = now + 31 days)` without changing the
 *   phone's system clock), on a heard cached song so only the `aged` rule applies.
 * - Stage 4: Automix tail-analysis fallback rate on real metered mobile data (1-minute buffer cap).
 * Results go to `files/cache-stage2-4.txt`. Run on `.debug` with media volume at 0.
 */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class CacheStage2And4DeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val report = File(context.filesDir, "cache-stage2-4.txt")
    private fun note(line: String) {
        android.util.Log.i("CacheStage24", line)
        report.appendText(line + "\n")
    }

    @Test fun stage2AgeExpiryAndStage4MobileAutomixFallback() = runBlocking {
        report.writeText("")
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        instrumentation.runOnMainSync { activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        val fadePrefs = context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)
        val originalFade = fadePrefs.all.toMap()
        val collections = context.getSharedPreferences("music_collections", Context.MODE_PRIVATE)
        val originalHistory = collections.getBoolean("history_enabled", true)
        var controller: MediaController? = null
        try {
            withTimeout(20_000) { while (!MusicDiskCache.isOpen) delay(200) }
            val provider = YouTubeMusicProvider.shared(context)
            val gateway = withContext(Dispatchers.Main) { MusicPlaybackGateway(context) }
            withTimeout(15_000) { while (!withContext(Dispatchers.Main) { gateway.state.ready }) delay(50) }
            val player = withContext(Dispatchers.IO) {
                withContext(Dispatchers.Main) {
                    MediaController.Builder(context, SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))).buildAsync()
                }.get(15, TimeUnit.SECONDS)
            }
            controller = player

            suspend fun playingId(): String? = withContext(Dispatchers.Main) {
                player.currentMediaItem?.mediaId?.takeIf { player.isPlaying && player.playbackState == Player.STATE_READY }
            }

            // --- Item #6: Cache Stage 2 age expiry (now + 31 days) on a real heard cached song ---
            withContext(Dispatchers.Main) { player.stop(); player.clearMediaItems() }
            delay(2_000)
            var entries = withContext(Dispatchers.IO) { MusicDiskCache.entries(context) }.filter { it.bytes > 0L && it.trackId != null }
            if (entries.isEmpty()) {
                val seed = provider.search("bossa nova classics").getOrNull().orEmpty().first { it.isMusic && !it.isLive }
                withContext(Dispatchers.Main) { gateway.playCollection(listOf(seed), 0, "Stage 2 seed", false) }
                val id = "yt:${seed.videoId}"
                withTimeoutOrNull(30_000) { while (playingId() != id) delay(200) }
                delay(6_000)
                withContext(Dispatchers.Main) { player.stop(); player.clearMediaItems() }
                delay(2_500)
                entries = withContext(Dispatchers.IO) { MusicDiskCache.entries(context) }.filter { it.bytes > 0L && it.trackId != null }
            }
            assertTrue("at least one cached song before stage 2 sweep", entries.isNotEmpty())
            val marked = withContext(Dispatchers.IO) {
                entries.sumOf { e -> MusicDiskCache.markHeard(context, e.scope ?: GUEST_SCOPE_KEY, e.trackId!!) }
            }
            val beforeCensus = withContext(Dispatchers.IO) { MusicDiskCache.census(context) }
            note("stage2_marked_heard=$marked")
            note("stage2_before=$beforeCensus")
            var sweepLine = ""
            val futureMs = System.currentTimeMillis() + 31L * 86_400_000L
            withContext(Dispatchers.IO) {
                sweepCache(context, nowMs = futureMs, force = true) { line ->
                    sweepLine = line
                    PlaybackEventLog(context).append(line)
                }
            }
            val afterCensus = withContext(Dispatchers.IO) { MusicDiskCache.census(context) }
            note("stage2_sweep=$sweepLine")
            note("stage2_after=$afterCensus")
            assertTrue("stage 2 aged>=1: $sweepLine", Regex("""aged=([1-9]\d*)""").containsMatchIn(sweepLine))
            assertTrue("stage 2 never_heard=0: $sweepLine", sweepLine.contains("never_heard=0"))
            assertTrue("stage 2 cache empty after 31d sweep: $afterCensus", afterCensus.contains("entries=0"))

            // --- Item #7: Cache Stage 4 Automix tail fallback rate on real mobile data ---
            val metered = MeteredNetwork.metered(context)
            note("stage4_metered=$metered")
            assertTrue("expected phone on metered mobile data for stage 4 Automix check", metered)
            val queries = listOf("synthwave", "funk 70s", "city pop", "indie rock")
            val found = LinkedHashMap<String, ProviderTrack>()
            for (q in queries) {
                provider.search(q).getOrNull().orEmpty().filter { it.isMusic && !it.isLive }.take(3).forEach { found.putIfAbsent(it.videoId, it) }
                if (found.size >= 7) break
            }
            val queue = found.values.take(7)
            assertTrue("need at least 6 songs for 5 transitions, got ${queue.size}", queue.size >= 6)
            val startedMs = System.currentTimeMillis()
            withContext(Dispatchers.Main) {
                collections.edit().putBoolean("history_enabled", false).commit()
                fadePrefs.edit().putBoolean("enabled", true).putInt("seconds", 6).putString(BLEND_MODE_KEY, BlendMode.Automix.wire).commit()
                gateway.playCollection(queue, 0, "Stage 4 mobile automix", false)
            }
            val transitions = minOf(5, queue.size - 1)
            var completed = 0
            for (i in 0 until transitions) {
                val ready = withTimeoutOrNull(45_000) {
                    while (true) {
                        val ok = withContext(Dispatchers.Main) {
                            player.currentMediaItemIndex == i && player.isPlaying && player.duration > 90_000L
                        }
                        if (ok) return@withTimeoutOrNull true
                        delay(250)
                    }
                } == true
                if (!ready) {
                    note("stage4_song_${i}_not_ready")
                    withContext(Dispatchers.Main) { player.seekToNextMediaItem() }
                    continue
                }
                // Jump to 55 s before end (just inside the 60 s mobile-data ahead cap) and let it play through the blend.
                withContext(Dispatchers.Main) { player.seekTo((player.duration - 55_000L).coerceAtLeast(0L)) }
                val moved = withTimeoutOrNull(85_000) {
                    while (true) {
                        val next = withContext(Dispatchers.Main) { player.currentMediaItemIndex >= i + 1 }
                        if (next) return@withTimeoutOrNull true
                        delay(250)
                    }
                } == true
                if (moved) {
                    completed++
                    delay(4_000)
                } else {
                    note("stage4_transition_${i}_timeout")
                    withContext(Dispatchers.Main) { player.seekToNextMediaItem() }
                }
            }
            withContext(Dispatchers.Main) { player.stop(); player.clearMediaItems() }
            delay(2_000)
            val recent = PlaybackEventLog(context).recent().filter {
                it.substringBefore(' ').toLongOrNull()?.let { ts -> ts >= startedMs } == true
            }.map { it.substringAfter(' ') }
            val plans = recent.filter { it.startsWith("automix_plan ") }
            val analyses = recent.filter { it.startsWith("automix_analysis ") }
            val blends = recent.filter { it.startsWith("crossfade_start ") }
            val tailCache = plans.count { it.contains("tail=cache") || it.contains("tail=file") }
            val tailNone = plans.count { it.contains("tail=none") }
            note("stage4_transitions=$completed/$transitions plans=${plans.size} tail_ok=$tailCache tail_none=$tailNone blends=${blends.size}")
            plans.forEachIndexed { idx, line -> note("stage4_plan_$idx=$line") }
            analyses.forEachIndexed { idx, line -> note("stage4_analysis_$idx=$line") }
            blends.forEachIndexed { idx, line -> note("stage4_blend_$idx=$line") }
            assertTrue("at least 3 transitions completed: $completed", completed >= 3)
        } finally {
            withContext(Dispatchers.Main) {
                controller?.let { it.stop(); it.clearMediaItems(); it.release() }
                fadePrefs.edit().clear().apply {
                    originalFade.forEach { (k, v) ->
                        when (v) {
                            is Boolean -> putBoolean(k, v)
                            is Int -> putInt(k, v)
                            is Long -> putLong(k, v)
                            is Float -> putFloat(k, v)
                            is String -> putString(k, v)
                        }
                    }
                }.commit()
                collections.edit().putBoolean("history_enabled", originalHistory).commit()
                activity.finish()
            }
        }
    }
}
