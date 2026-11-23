package com.musicglass.personal

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Automix plan 1.11 on the phone: why a continuous album's joins are not taken as gapless. For the album found by
 * `-e album "query"`, each join's kept tail and head analyses (made when the album played in this build) are read from
 * the store and each part of [gaplessJoin] is written out: the outgoing song's last [GAPLESS_EDGE_MS] against its body,
 * where its sound ends, and the same for the incoming song's start. Reads the provider and the store; plays nothing.
 *   adb shell "am instrument -w -e album 'name' -e class com.musicglass.personal.AutomixGaplessProbeDeviceTest com.musicglass.personal.debug.test/androidx.test.runner.AndroidJUnitRunner"
 */
@RunWith(AndroidJUnit4::class)
class AutomixGaplessProbeDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(line: String) { Log.i("GaplessProbe", line); File(context.filesDir, "gapless-probe.txt").appendText(line + "\n") }

    @Test
    fun eachJoinSaysWhyItIsOrIsNotGapless() {
        val query = InstrumentationRegistry.getArguments().getString("album")
        assumeTrue("no album given", query != null)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // The phone freezes an app with nothing on screen.
        val activity = instrumentation.startActivitySync(android.content.Intent(context, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        try { runBlocking { probe(query!!) } } finally { instrumentation.runOnMainSync { activity.finish() } }
    }

    private suspend fun probe(query: String) {
        val provider = YouTubeMusicProvider.shared(context)
        val card = provider.discover(query, "Albums").getOrThrow().cards.first { it.browseId != null }
        val songs = provider.browseCatalog(card.browseId!!).getOrThrow().albumTracks.mapNotNull { it.track() }
        log("album=${card.title} songs=${songs.size}")
        val store = AnalysisStore.get(context)
        fun f(v: Float?) = v?.let { "%.1f".format(it) } ?: "none"
        for (i in 0 until songs.size - 1) {
            val out = songs[i]; val inc = songs[i + 1]
            val tail = store.read("yt:${out.videoId}:tail", Edition.plus); val head = store.read("yt:${inc.videoId}:head", Edition.plus)
            if (tail == null || head == null) { log("join$i ${out.title} -> ${inc.title}: tail=${tail != null} head=${head != null}"); continue }
            val end = minOf(tail.endMs, tail.durationMs)
            val last = tail.meanDb(tail.loudnessDb, end - GAPLESS_EDGE_MS, end); val first = head.meanDb(head.loudnessDb, 0, GAPLESS_EDGE_MS)
            val lastSecond = tail.meanDb(tail.loudnessDb, end - 1_000, end); val firstSecond = head.meanDb(head.loudnessDb, 0, 1_000)
            log("join$i ${out.title} -> ${inc.title}: gapless=${gaplessJoin(tail, head)}" +
                " | out body=${f(tail.bodyDb)} last300=${f(last)} last1s=${f(lastSecond)} end=$end dur=${tail.durationMs} audibleEnd=${tail.audibleEndMs()}" +
                " | in body=${f(head.bodyDb)} first300=${f(first)} first1s=${f(firstSecond)} start=${head.startMs} audibleStart=${head.audibleStartMs()}")
        }
    }
}
