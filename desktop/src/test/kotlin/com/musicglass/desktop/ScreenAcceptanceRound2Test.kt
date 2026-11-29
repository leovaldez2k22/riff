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
}
