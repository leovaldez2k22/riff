package com.musicglass.desktop

import com.musicglass.desktop.sync.DesktopSyncStore
import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ScreenAcceptanceRound2Test {

    @Test
    fun syncedPinWithoutArtworkFallsBackToVideoThumbnailAndStripsQueryParams() {
        val noArtJson = """{"t":"pin","title":"Rasputin","subtitle":"Boney M.","kind":"Song","id":"16y1AkoZkmQ"}""".toByteArray()
        val decoded = assertNotNull(DesktopSyncStore.decodePin(noArtJson))
        assertEquals("https://i.ytimg.com/vi/16y1AkoZkmQ/hqdefault.jpg", decoded.artworkUrl)
        assertEquals("https://i.ytimg.com/vi/16y1AkoZkmQ/hqdefault.jpg", decoded.song().artworkUrl)

        val withQuery = ProviderHomeCard(
            title = "Cry",
            subtitle = "Cigarettes After Sex",
            artworkUrl = "https://i.ytimg.com/vi/3XqqkrJENB4/sddefault.jpg?sqp=-oaymwEWCJADEOEB&rs=AOn4CL",
            videoId = "3XqqkrJENB4",
            kind = CatalogKind.Song,
        )
        val encoded = assertNotNull(DesktopSyncStore.encodePin(withQuery))
        val redecoded = assertNotNull(DesktopSyncStore.decodePin(encoded))
        assertEquals("https://i.ytimg.com/vi/3XqqkrJENB4/sddefault.jpg", redecoded.artworkUrl)

        // Already-saved legacy settings.json pins with missing art also self-heal on decode.
        val legacyJson = Json.parseToJsonElement("""[{"title":"Rasputin","subtitle":"Boney M.","kind":"Song","video":"16y1AkoZkmQ"}]""")
        val savedPins = decodeSpeedDialPins(legacyJson)
        assertEquals(1, savedPins.size)
        assertEquals("https://i.ytimg.com/vi/16y1AkoZkmQ/hqdefault.jpg", savedPins.single().artworkUrl)
    }

    @Test
    fun preparedPlayerBackdropComputesBlurAndEdgeLightness() {
        val bright = opaqueArtworkBitmap(IntArray(64 * 64) { 0xFFEEEEEE.toInt() }, 64, 64)
        val prepared = preparePlayerBackdrop(bright, side = 64, radius = 6)
        assertEquals(64, prepared.blurred.width)
        assertEquals(64, prepared.blurred.height)
        assertTrue(prepared.edgeLightness > 0.5f, "light artwork should report high edge lightness")
    }

    @Test
    fun topRightWindowControlsReachVeryTopWithoutResizeCursor() {
        val caption = java.awt.Rectangle(140, 0, 922, 40)
        val maximize = java.awt.Rectangle(1108, 0, 46, 40)
        val controls = java.awt.Rectangle(1062, 0, 139, 40)
        // Top edge over Minimize (y = 0..7) is client hit (0), never HTTOP (12).
        assertEquals(0, chromeHitTest(1080, 1, 1200, 800, 12, false, caption, maximize, controls))
        // Top edge over Maximize (y = 0..7) is HTMAXBUTTON (9), never HTTOP (12).
        assertEquals(9, chromeHitTest(1130, 1, 1200, 800, 12, false, caption, maximize, controls))
        // Top-right corner over Close (y = 0..7, x = 1198) is client hit (0), never HTTOPRIGHT (14).
        assertEquals(0, chromeHitTest(1198, 1, 1200, 800, 12, false, caption, maximize, controls))
        // Top edge over drag area (left of controls) still resizes via HTTOP (12).
        assertEquals(12, chromeHitTest(500, 2, 1200, 800, 12, false, caption, maximize, controls))
    }

    @Test
    fun preparedPlayerBackdropDistinguishesDarkAndLightEdgesInSinglePass() {
        val dark = opaqueArtworkBitmap(IntArray(64 * 64) { 0xFF101014.toInt() }, 64, 64)
        val preparedDark = preparePlayerBackdrop(dark, side = 64, radius = 6)
        assertTrue(preparedDark.edgeLightness < 0.1f, "dark artwork should report low edge lightness: ${preparedDark.edgeLightness}")
    }
}
