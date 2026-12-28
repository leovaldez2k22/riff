package com.musicglass.personal

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 0.46.0 item 14: on Android 12 the glass kept the page that was behind it before. A red page stands behind a piece of
 * Kyant glass, then turns blue in each of the ways Riff's pages change; the glass is read from a screenshot, because only
 * the window's own drawing shows the fault.
 */
@RunWith(AndroidJUnit4::class)
class StaleGlassDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var glass = Offset.Zero

    private fun glassColour(): Int {
        compose.waitForIdle(); Thread.sleep(400)
        val shot = instrumentation.uiAutomation.takeScreenshot()
        val origin = IntArray(2); compose.activity.window.decorView.let { v -> instrumentation.runOnMainSync { v.getLocationOnScreen(origin) } }
        return shot.copy(Bitmap.Config.ARGB_8888, false).getPixel((origin[0] + glass.x).toInt(), (origin[1] + glass.y).toInt())
    }
    private fun check(way: String, colour: Int, red: Boolean, clear: Int = 60) {
        val r = android.graphics.Color.red(colour); val b = android.graphics.Color.blue(colour)
        assertTrue("$way: the glass should show ${if (red) "red" else "blue"}, it is ${Integer.toHexString(colour)}", if (red) r > b + clear else b > r + clear)
    }

    private fun scene(page: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent {
        val backdrop = rememberRiffBackdrop()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.fillMaxSize().riffBackdropSource(backdrop)) { page() }
            androidx.compose.runtime.CompositionLocalProvider(LocalGlassStyle provides GlassStyle(quality = glassQuality(android.os.Build.VERSION.SDK_INT, false))) {
                Box(Modifier.align(Alignment.BottomCenter).padding(40.dp).fillMaxWidth().height(64.dp)
                    .onGloballyPositioned { glass = it.boundsInRoot().center }
                    .riffGlass(GlassRole.Bar, backdrop = backdrop, kyant = true))
            }
        }
    }
    private val red = Color(0xFFE01020); private val blue = Color(0xFF1020E0)

    @Test fun aPageThatOnlyDrawsItsNewColour() {
        var colour by mutableIntStateOf(0)
        scene { Box(Modifier.fillMaxSize().drawBehind { drawRect(if (colour == 0) red else blue) }) }
        check("drawing", glassColour(), true); compose.runOnUiThread { colour = 1 }; check("drawing", glassColour(), false)
    }
    @Test fun aPageReplacedByAnother() {
        var page by mutableIntStateOf(0)
        scene { if (page == 0) Box(Modifier.fillMaxSize().background(red)) else Column(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().background(blue)) } }
        check("another page", glassColour(), true); compose.runOnUiThread { page = 1 }; check("another page", glassColour(), false)
    }
    @Test fun aPageScrolledUnderTheGlass() {
        lateinit var scroll: androidx.compose.foundation.ScrollState
        scene { scroll = rememberScrollState(); Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(2000.dp).background(red)); Box(Modifier.fillMaxWidth().height(2000.dp).background(blue)) } }
        check("scroll", glassColour(), true)
        compose.runOnIdle { scroll.dispatchRawDelta(scroll.maxValue.toFloat()) }
        check("scroll", glassColour(), false)
    }
    @Test fun aPageThatMovesInItsOwnLayer() {
        var shown by mutableFloatStateOf(0f)
        scene { Box(Modifier.fillMaxSize().background(red)); Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown }.background(blue)) }
        check("layer", glassColour(), true); compose.runOnUiThread { shown = 1f }; check("layer", glassColour(), false)
        compose.runOnUiThread { shown = 0f }; check("layer, back", glassColour(), true)
    }
    @Test fun aPageThatFadesOverManyFrames() {
        var shown by mutableFloatStateOf(0f)
        scene { Box(Modifier.fillMaxSize().background(red)); Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown; translationX = (1f - shown) * 300f }.background(blue)) }
        check("fade", glassColour(), true)
        repeat(20) { compose.runOnUiThread { shown = (it + 1) / 20f }; compose.waitForIdle(); Thread.sleep(16) }
        check("fade", glassColour(), false)
    }

    /** The bar's pill rests on a blurred copy of its own; it was gold on Radio, from a picture that had been behind it. */
    @Test fun thePillOfTheBarShowsThePageThatIsThereNow() {
        var colour by mutableIntStateOf(0); val tabs = List(5) { at -> LiquidTab("t$at", NavIcons.forTab("Home"), "stale_tab_$at") { "" } }
        compose.setContent {
            val backdrop = rememberRiffBackdrop(); val settings = androidx.compose.runtime.remember { AccessibilitySettings(instrumentation.targetContext) }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                Box(Modifier.fillMaxSize().riffBackdropSource(backdrop).drawBehind { drawRect(if (colour == 0) red else blue) })
                androidx.compose.runtime.CompositionLocalProvider(LocalAccessibilitySettings provides settings, LocalGlassStyle provides GlassStyle(quality = glassQuality(android.os.Build.VERSION.SDK_INT, false))) {
                    // Inside the pill on the first tab, beside its sign.
                    Box(Modifier.align(Alignment.BottomCenter).padding(40.dp).fillMaxWidth().height(64.dp).onGloballyPositioned { val at = it.boundsInRoot(); glass = Offset(at.left + with(compose.density) { 12.dp.toPx() }, at.center.y) }) {
                        KyantLiquidTabBar(tabs, 0, 64.dp, backdrop, checkNotNull(backdrop.kyant), {}) }
                }
            }
        }
        // The bar's glass is dark, so its colours are fainter than those of the bare glass above.
        fun look(way: String, red: Boolean) { val at = glassColour(); android.util.Log.i("StaleGlass", "$way ${Integer.toHexString(at)}"); check(way, at, red, clear = 8) }
        look("pill", true); compose.runOnUiThread { colour = 1 }; look("pill, blue", false); compose.runOnUiThread { colour = 0 }; look("pill, back", true)
    }

    @Test fun aStillPageDrawsNoFrames() {
        scene { Box(Modifier.fillMaxSize().background(red)) }
        compose.waitForIdle(); Thread.sleep(500)
        val drawn = java.util.concurrent.atomic.AtomicInteger()
        compose.runOnUiThread { compose.activity.window.decorView.viewTreeObserver.addOnPreDrawListener { drawn.incrementAndGet(); true } }
        Thread.sleep(2_000)
        assertTrue("the glass drew ${drawn.get()} frames over a still page", drawn.get() <= 2)
    }
}
