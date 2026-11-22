package com.musicglass.personal

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.time.LocalDate

/** M3 batch 2 regressions: remaining high items (H2, H5, H10, H12, H13, H14, H16). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3Batch2Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun fakePlayback(): PlaybackGateway =
        Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakePlayback"
                "getState" -> PlaybackUiState()
                "getPositionMs" -> 0L
                else -> Unit
            }
        } as PlaybackGateway

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findWebView(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    @Test fun h2_echoOutDoesNotMuteIncomingFirstBarWhenDownbeatIsEarlierThanOneBar() {
        // Outgoing at 100 BPM (beat 600 ms, bar 2400 ms), incoming at 125 BPM (> 8% apart) with first downbeat at 300 ms (< bar).
        val outBeats = (0..60).map { 160_000L + it * 600L }.toLongArray()
        val outDownbeats = outBeats.filterIndexed { i, _ -> i % 4 == 0 }.toLongArray()
        val outGrid = BeatGrid(100.0, outBeats, outDownbeats, confidence = 0.9f, downbeatConfidence = 0.9f)
        val outLevels = FloatArray(450) { if (it < 400) -10f else -70f }
        val outgoing = TrackEnvelope(155_000, outLevels, outLevels.copyOf(), 200_000, beats = outGrid)

        val inBeats = (0..50).map { 300L + it * 480L }.toLongArray()
        val inDownbeats = inBeats.filterIndexed { i, _ -> i % 4 == 0 }.toLongArray()
        val inGrid = BeatGrid(125.0, inBeats, inDownbeats, confidence = 0.9f, downbeatConfidence = 0.9f)
        val inLevels = FloatArray(300) { -10f }
        val incoming = TrackEnvelope(0, inLevels, inLevels.copyOf(), 180_000, beats = inGrid)

        val plan = planSmartTransition(outgoing, incoming, onBeat = true)
        assertNotNull("expected an echo-out plan", plan?.echo)
        val echo = plan!!.echo!!
        val incomingAtCut = plan.incomingStartMs + (echo.cutMs - plan.startMs)
        assertEquals("incoming song should land on its 300 ms downbeat at the cut, not muted for a full bar", 300L, incomingAtCut)
    }

    @Test fun h5_timeoutCancellationInResolveReturnsFailureInsteadOfCancelling() = runBlocking {
        ProviderWorld(context).use { world ->
            val resolver = world.runtime.resolver as ScriptedResolver
            val timeoutError = try { withTimeout(1) { awaitCancellation() }; error("unreachable") } catch (e: TimeoutCancellationException) { e }
            val reply = resolver.enqueue()
            reply.completeExceptionally(timeoutError)
            val result = world.provider.resolve("fxsong00001", excludedProfiles = setOf("WEB_REMIX"))
            assertTrue("TimeoutCancellationException should become Result.failure, not escape as cancellation", result.isFailure)
        }
    }

    @Test fun h10_inlineYouTubeVideoReplacesWebViewWhenIdChanges() {
        var id by mutableStateOf("aaaaaaaaaaa")
        compose.setContent { InlineYouTubeVideo(fakePlayback(), id) }
        compose.waitForIdle()
        val root = compose.activity.findViewById<View>(android.R.id.content)
        val first = findWebView(root)
        assertNotNull("first WebView should be attached", first)

        id = "bbbbbbbbbbb"
        compose.waitForIdle()
        val second = findWebView(root)
        assertNotNull("second WebView should be attached", second)
        assertNotSame("AndroidView must swap to the new WebView instead of keeping the destroyed one", first, second)
    }

    @Test fun h12_lyricShareSelectionClampsAnchorWhenLyricsShrink() {
        val range = lyricShareSelection(anchor = 10, tapped = 2, lineCount = 3)
        assertTrue("range $range must stay inside 0..2", range.first in 0..2 && range.last in 0..2)
    }

    @Test fun h13_parseTtmlKeepsLastWordTimingWhenSpanEndsWithSpace() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="00:01.000" end="00:04.000">
                  <span begin="00:01.000" end="00:02.000">hello </span><span begin="00:02.000" end="00:03.000">world </span>
                  <span ttm:role="x-bg"><span begin="00:03.000" end="00:04.000">yeah </span></span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val doc = parseTtml(ttml, 180_000)!!
        val line = doc.lines.single()
        assertEquals("hello world", line.text)
        assertEquals("main line must keep timing for both words", 2, line.parts.size)
        assertEquals("world", line.text.substring(line.parts[1].from, line.parts[1].to))
        val backing = line.backing!!
        assertEquals("yeah", backing.text)
        assertEquals("backing vocal must keep timing for its last word", 1, backing.parts.size)
        assertEquals("yeah", backing.text.substring(backing.parts[0].from, backing.parts[0].to))
    }

    @Test fun h14_lastFmNonJson200RetriesAndBatchIdsMatchSubmittedRows() = runBlocking {
        val htmlHttp = ScrobbleHttp { _, _, _, _ -> ScrobbleReply(200, "<html>captive portal</html>") }
        val client = LastFmClient("k", "s", htmlHttp)
        val rows = (1..55).map { ScrobblePlay("id-$it", "scope", "vid00000001", "Song $it", "Artist", "", 200_000, 1_800_000_000_000L + it * 1000, false) }
        val htmlOutcome = client.submit("tok", rows.take(2))
        assertTrue("non-JSON HTTP 200 must not mark scrobbles as sent: $htmlOutcome", htmlOutcome.sent.isEmpty())
        assertEquals(setOf("id-1", "id-2"), htmlOutcome.retry)

        val okHttp = ScrobbleHttp { _, _, _, _ -> ScrobbleReply(200, """{"scrobbles":{"@attr":{"accepted":50,"ignored":0}}}""") }
        val okClient = LastFmClient("k", "s", okHttp)
        val batchOutcome = okClient.submit("tok", rows)
        assertEquals("sent ids must only cover the SCROBBLE_BATCH rows actually sent", SCROBBLE_BATCH, batchOutcome.sent.size)
    }

    @Test fun h14_scrobblerRetriesWhenFirstTickIsNotReadyYet() {
        val prefs = context.getSharedPreferences("m3_scrobble_test", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val seal = object : TokenSeal { override fun seal(plain: String) = plain; override fun open(sealed: String) = sealed }
        val scrobbler = Scrobbler(ScrobbleSettings(prefs, seal), ScrobbleOutbox(prefs), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), { true }, {})
        val valid = ScrobblePlay("p1", "scope", "vid00000001", "Song", "Artist", "", 200_000, 1_800_000_000_000L, false)
        scrobbler.tick(5_000, playing = true, positionMs = 5_000) { null }
        scrobbler.tick(5_000, playing = true, positionMs = 10_000) { valid }
        assertNotNull("track must still start scrobbling once duration/scope becomes ready on a later tick", scrobbler.meter.play)
    }

    @Test fun h16_parseYouTubeLinkHandlesTrailingPunctuationAndSongLink() {
        assertEquals(SharedTarget.Song("dQw4w9WgXcQ"), parseYouTubeLink("Check this out (https://youtu.be/dQw4w9WgXcQ)."))
        assertEquals(SharedTarget.Song("dQw4w9WgXcQ"), parseYouTubeLink("https://music.youtube.com/watch?v=dQw4w9WgXcQ,"))
        assertEquals(SharedTarget.Song("dQw4w9WgXcQ"), parseYouTubeLink("https://song.link/https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test fun h16_encoreBarChartScrubWorksOverClickableBars() {
        val monday = LocalDate.of(2026, 11, 16)
        val bars = (0..6).map { i ->
            val day = monday.plusDays(i.toLong())
            EncoreBar(day, null, (i + 1) * 60_000L, EncorePeriod(EncoreRange.Day, day, day.plusDays(1)))
        }
        compose.setContent {
            EncoreBarChart(bars, EncoreRange.Week) {}
        }
        compose.waitForIdle()
        // Initially shows the tallest bar (Sunday, 7 min). Drag across from right to left to select Monday (1 min).
        compose.onNodeWithTag("encore_chart").performTouchInput {
            swipe(start = Offset(width * 0.9f, height * 0.5f), end = Offset(width * 0.05f, height * 0.5f), durationMillis = 200)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("encore_chart_detail").assertTextContains(encoreBarDetail(bars.first(), EncoreRange.Week), substring = true)
    }

    @Test fun h15_encoreWriterSerializesRecordListenedAndEndedInFifoOrder() {
        val order = java.util.Collections.synchronizedList(mutableListOf<String>())
        val latch = java.util.concurrent.CountDownLatch(1)
        EncoreWriter.post { Thread.sleep(20); order += "record" }
        EncoreWriter.post { order += "listened" }
        EncoreWriter.post { order += "ended"; latch.countDown() }
        assertTrue(latch.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(listOf("record", "listened", "ended"), order)
    }
}
