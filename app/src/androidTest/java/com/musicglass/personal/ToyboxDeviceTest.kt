package com.musicglass.personal

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Toybox (0.46.0) on a device, with the debug build's sample year: what it may reach, and what it survives. */
class ToyboxDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val year = LocalDate.now().year
    private var was = false
    private var activity: ToyboxActivity? = null

    @Before fun sample() { was = SampleYear.isOn(context); if (!was) SampleYear.set(context, true) }
    @After fun back() { activity?.let { a -> instrumentation.runOnMainSync { a.finish() } }; if (!was) SampleYear.set(context, false) }

    private fun open(): ToyboxActivity = (instrumentation.startActivitySync(ToyboxActivity.intent(context, year).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as ToyboxActivity).also { activity = it }
    private fun ToyboxActivity.js(code: String): String {
        val done = CountDownLatch(1); var answer = ""
        instrumentation.runOnMainSync { webForTest?.evaluateJavascript(code) { answer = it; done.countDown() } ?: done.countDown() }
        done.await(20, TimeUnit.SECONDS); return answer
    }
    private fun until(what: String, seconds: Int = 60, test: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + seconds * 1_000
        while (SystemClock.uptimeMillis() < end) { if (test()) return; SystemClock.sleep(250) }
        throw AssertionError("not in $seconds s: $what")
    }
    private fun ToyboxActivity.started() = until("the story starts") { plainForTest || js("typeof S!='undefined'&&S.length>0&&fc>3") == "true" }

    @Test fun theStoryTurnsComesBackAndFallsBackToWords() {
        val story = open(); story.started()
        assertFalse("this device can draw it", story.plainForTest)
        val scenes = story.js("Y.ids.join()")
        assertTrue(scenes, scenes.count { it == ',' } >= 7)
        assertEquals("the story is kept", scenes.trim('"'), ToyboxMemory(context).scenes(year).joinToString(","))
        // It can reach nothing and keep nothing.
        story.js("window.R='';fetch('https://example.com/').then(()=>R='out',()=>R='refused');window.K=(()=>{try{localStorage.setItem('a','b');return 'kept'}catch(e){return 'refused'}})()")
        until("the network is refused") { story.js("R") == "\"refused\"" }
        assertEquals("\"refused\"", story.js("(()=>{try{return localStorage?'kept':'refused'}catch(e){return 'refused'}})()"))
        // Turning the phone lays the same scene out again in the same page.
        story.js("window.HERE=1;go(2)")
        instrumentation.runOnMainSync { story.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        until("it is wide") { story.js("innerWidth>innerHeight&&W>H") == "true" }
        assertEquals("1", story.js("HERE")); assertEquals("2", story.js("cur"))
        instrumentation.runOnMainSync { story.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        until("it is tall") { story.js("innerHeight>innerWidth&&H>W") == "true" }
        // Leaving stops it where it is; returning goes on.
        context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(2_000)
        context.startActivity(Intent(context, ToyboxActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT).putExtras(story.intent)); SystemClock.sleep(2_000)
        val frame = story.js("fc"); until("it draws again") { story.js("fc") != frame }
        // The web view's process dies: the same year in words.
        instrumentation.runOnMainSync { story.webForTest?.webViewRenderProcess?.terminate() }
        until("the story in words") { story.plainForTest && story.js("document.body.innerText.length>200") == "true" }
    }

    @Test fun theSceneIsSharedAsAPicture() {
        val story = open(); story.started()
        val chooser = Instrumentation.ActivityMonitor(IntentFilter(Intent.ACTION_CHOOSER), Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
        instrumentation.addMonitor(chooser)
        try { story.js("share()"); until("Android's share sheet is asked for") { chooser.hits > 0 } } finally { instrumentation.removeMonitor(chooser) }
        assertNotNull(story.webForTest)
        until("the buttons are back") { story.js("getComputedStyle(document.getElementById('head')).visibility!='hidden'") == "true" }
    }
}
