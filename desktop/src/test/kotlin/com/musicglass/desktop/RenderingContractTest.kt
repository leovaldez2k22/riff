package com.musicglass.desktop

import java.io.File
import java.security.MessageDigest
import kotlin.test.*
import androidx.compose.ui.graphics.skiaImageFilter
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.*

class RenderingContractTest {
    @Test fun bundledFontRemainsIdentical() {
        fun hash(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).toList()
        for (name in listOf("sf_pro_display_regular.otf", "sf_pro_display_medium.otf", "sf_pro_display_bold.otf")) {
            val source = File("../app/src/main/res/font/$name")
            assertTrue(source.isFile, "Expected Android SF Pro Display font at $source")
            assertEquals(
                hash(source.readBytes()),
                hash(checkNotNull(javaClass.getResourceAsStream("/fonts/$name")) { "Missing bundled /fonts/$name" }.use { it.readBytes() }),
                "Bundled /fonts/$name must match $source",
            )
        }
        assertNull(javaClass.getResourceAsStream("/fonts/satoshi_variable.ttf"),
            "T1.1: Satoshi must not be bundled now that SF Pro Display is the desktop font")
        assertNull(javaClass.getResourceAsStream("/fonts/inter_variable.ttf"),
            "T1.1: Inter must not be bundled now that SF Pro Display is the desktop font")
    }
    @Test fun artworkBitmapPreservesOpaquePixels() {
        val pixels = intArrayOf(0xff123456.toInt(), 0xffabcdef.toInt(), 0xff000000.toInt(), 0xffffffff.toInt())
        val image = opaqueArtworkBitmap(pixels, 2, 2)
        val actual = IntArray(4)
        image.readPixels(actual)
        assertContentEquals(pixels, actual)
        assertFailsWith<IllegalArgumentException> { opaqueArtworkBitmap(intArrayOf(0x12345678), 1, 1) }
    }
    /** Lag, 10 December 2026: an immutable cover shares its pixels (and its GPU texture) across draws instead of a copy each. */
    @Test fun artworkBitmapIsImmutableSoDrawsShareItsPixels() {
        val image = opaqueArtworkBitmap(IntArray(4) { 0xff336699.toInt() }, 2, 2)
        assertTrue(image.asSkiaBitmap().isImmutable)
    }
    @Test fun artworkSeamAndLegibilityAreStable() {
        val cells=IntArray(36) { it }
        assertContentEquals(cells.sliceArray(30..35),deckMesh(cells).sliceArray(0..5))
        assertEquals(0xFF0B0B0B.toInt(),deckTone(0xFF000000.toInt()))
        assertEquals(0x283444,dominantArtworkRgb(intArrayOf()))
        val solid=IntArray(128*128) { 0xFF123456.toInt() }
        assertContentEquals(solid,boxBlur(solid,128,128))
    }
}



class KaraokeContractTest {
    @get:org.junit.Rule
    internal val hosts = DesktopHostTestFixture()
    @kotlin.test.Test fun heldWordsRetainTimingAndJoinedScriptBounds() {
        val parts=listOf(LyricPart(0,3000,0,7))
        val held=heldLyricWords("الموسيقى",parts)
        kotlin.test.assertEquals(1,held.size)
        kotlin.test.assertEquals(0f,heldEmphasis(-1,held.single()))
        kotlin.test.assertEquals(1f,heldEmphasis(1000,held.single()))
        kotlin.test.assertEquals(0f,heldEmphasis(4000,held.single()))
    }
    @kotlin.test.Test fun reducedMotionKeepsTheCurrentVisualStateImmediate() {
        kotlin.test.assertEquals(700,GlassMotion.playerOpenMs)
        kotlin.test.assertEquals(600,GlassMotion.playerCloseMs)
        kotlin.test.assertEquals(195,GlassMotion.exitMs(260))
        val host=hosts.create()
        host.dispatch(DesktopCommand.SetReducedMotion(true))
        kotlin.test.assertTrue(host.state.value.reducedMotion)
        host.dispatch(DesktopCommand.Quit)
        kotlin.test.assertFalse(host.state.value.running)
        kotlin.test.assertFailsWith<IllegalStateException> { host.dispatch(DesktopCommand.ShowMain) }
    }
}

class WindowHitTestContractTest {
    @kotlin.test.Test fun allEdgesWinOverTheCustomCaption() {
        val caption=java.awt.Rectangle(0,0,1000,48);val maximize=java.awt.Rectangle(1000,0,100,48)
        val points=listOf(Triple(2,2,13),Triple(1198,2,14),Triple(2,798,16),Triple(1198,798,17),
            Triple(2,400,10),Triple(1198,400,11),Triple(400,2,12),Triple(400,798,15))
        points.forEach { (x,y,expected) -> kotlin.test.assertEquals(expected,chromeHitTest(x,y,1200,800,8,false,caption,maximize)) }
        kotlin.test.assertEquals(9,chromeHitTest(1050,24,1200,800,8,false,caption,maximize))
        kotlin.test.assertEquals(2,chromeHitTest(400,24,1200,800,8,false,caption,maximize))
        kotlin.test.assertEquals(2,chromeHitTest(2,2,1200,800,8,true,caption,maximize))
    }
}

/** The tokens are generated from Android's file (:desktop:generateCanonicalTokens, PLAN.md Task 1.5). */
class TokenParityContractTest {
    private val android=File("../app/src/main/java/com/musicglass/personal/DesignTokens.kt").readText().replace("\r\n","\n")
    private val generated=File("build/generated/riffTokens/com/musicglass/desktop/CanonicalTokens.kt").readText()
    private fun names(text:String)=Regex("""(?m)^(?:internal object|internal fun|\s+val) (\w+)""").findAll(text)
        .map { it.groupValues[1] }.toList()

    /** The objects the generator leaves to `ui/glass/RiffGlassTokens.kt` (desktop/build.gradle.kts, `desktopOwned`). */
    private val desktopOwned=listOf("RiffLiquidSwitch","RiffLiquidTabs","RiffLiquidSlider")
    private fun withoutDesktopOwned(text:String)=desktopOwned.fold(text){ acc,name ->
        Regex("(?s)(/\\*\\*(?:(?!\\*/).)*\\*/\\n)?internal object $name \\{[^{}]*\\}\\n?").replace(acc,"") }
    private fun objectBody(text:String,name:String)=Regex("(?s)internal object $name \\{([^{}]*)\\}").find(text)?.groupValues?.get(1)

    @Test fun generatedTokensHaveEveryAndroidToken() {
        val end=android.lastIndexOf("/**",android.indexOf(" * The one theme"))
        val typeScale=android.indexOf("internal const val RIFF_TYPE_SCALE")
        val riffSpace=android.indexOf("internal object RiffSpace")
        val firstStart=if(typeScale in 0 until riffSpace)typeScale else riffSpace
        val first=withoutDesktopOwned(android.substring(firstStart,end).trim())
        val second=withoutDesktopOwned(android.substring(android.indexOf("internal object RiffContrast")).trim())
        assertEquals(names(first+"\n\n"+second),names(generated))
        assertTrue(generated.contains(first))
        assertTrue(generated.contains(second))
        // Each object the desktop owns still has every token the phone's object has (it may add its own).
        val own=File("src/main/kotlin/com/musicglass/desktop/ui/glass/RiffGlassTokens.kt").readText().replace("\r\n","\n")
        for (name in desktopOwned) {
            val phone=objectBody(android,name) ?: continue
            val desktop=assertNotNull(objectBody(own,name),"$name is left out of the generated tokens but not declared by the desktop")
            val missing=names(phone)-names(desktop).toSet()
            assertTrue(missing.isEmpty(),"$name lacks the phone's $missing")
        }
        assertTrue(generated.lines().any { it=="package com.musicglass.desktop" })
        assertFalse(Regex("(?m)^import android\\.").containsMatchIn(generated))
        assertFalse(generated.contains("RiffTheme"))
    }

    @Test fun theNewestTokensResolve() {
        assertEquals(0.88f,RIFF_TYPE_SCALE)
        assertEquals(216f,RiffSleep.listMax.value)
        assertEquals(RiffMenu.corner/2,RiffSleep.chipCorner)
    }
}
