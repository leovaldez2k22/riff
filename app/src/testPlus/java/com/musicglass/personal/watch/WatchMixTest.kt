package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.ProviderWorld
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** Mixes: how their row is read, and that a list goes on past what was loaded when it began. All answers are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchMixTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null; private val store by lazy { WatchStore(context, null) }
    @After fun close() { world?.close(); store.close() }
    private fun id(n: Int) = "video%06d".format(n)
    private fun row(numbers: IntRange) = """{"contents":{"twoColumnWatchNextResults":{"playlist":{"playlist":{"title":"Mix","contents":[${numbers.joinToString(",") { """{"playlistPanelVideoRenderer":{"videoId":"${id(it)}","title":{"simpleText":"Song $it"},"lengthText":{"simpleText":"3:00"},"navigationEndpoint":{"watchEndpoint":{"videoId":"${id(it)}","params":"p$it","index":$it}}}}""" }}]}}}}}"""

    @Test fun aMixIsToldFromAListWithAPage() { assertTrue(isMix("RDMM")); assertTrue(isMix("VLRDdQw4w9WgXcQ")); assertFalse(isMix("RDCLAKuy_x")); assertFalse(isMix("PLboats"))
        assertEquals("dQw4w9WgXcQ", mixVideo("RDdQw4w9WgXcQ")); assertNull(mixVideo("RDMM")) }
    @Test fun itsRowIsReadAndSaysHowItGoesOn() { val page = readMix(Json.parseToJsonElement(row(1..4)), "RDMM")!!; assertEquals((1..4).map(::id), page.videos.map { it.id })
        assertEquals("RDMM" to MixStart(id(4), "p4", 4), mixOn(page.next!!)); assertNull(readMix(Json.parseToJsonElement("""{"alerts":[]}"""), "RDMM")) }
    @Test fun whatPlaysGoesOnPastWhatWasLoaded() {
        val w = ProviderWorld(context, false).also { world = it }; var asked = 0; w.route = { call -> if (call.endpoint == "next" && "playlistId" in call.body) { asked++; ProviderWorld.Reply(row(if (asked == 1) 6..9 else 9..9)) } else ProviderWorld.Reply("{}") }
        val model = WatchModel(context, w.provider, NotedPlayer(), store, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + CoroutineExceptionHandler { _, _ -> })) {}; val begun = (1..6).map { WatchVideo(id(it), "Song $it") }
        fun waits(until: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (!until() && System.nanoTime() < end) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }; assertTrue("line=${model.line.size} asked=$asked", until()) }
        model.playLine(begun, begun[0], "Mix", mixToken("RDMM", MixStart(id(6)))); assertEquals(6, model.line.size)
        repeat(3) { model.next() }; waits { model.line.size == 9 }; assertEquals((1..9).map(::id), model.line.map { it.id }); assertEquals("Mix", model.lineName)
        repeat(5) { model.next() }; assertEquals(id(9), model.video?.id); assertEquals("nothing comes twice", 9, model.line.size)
    }
}
