package com.musicglass.desktop

import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner, 9 December 2026: Home tiles stayed blank when their widest thumbnail sat on a host the cache does not fetch. */
class ProviderThumbnailTest {
    @Test fun aBiggerPictureOnAnotherHostDoesNotWinOverACacheablePicture() {
        val node = Json.parseToJsonElement("""{"thumbnails":[
            {"url":"https://lh3.googleusercontent.com/a=w226-h226","width":226,"height":226},
            {"url":"https://www.gstatic.com/youtube/img/placeholder.png","width":544,"height":544}]}""")
        assertEquals("https://lh3.googleusercontent.com/a=w226-h226", providerThumbnail(node))
    }

    @Test fun theLargestAreaWinsAndNonHttpsIsIgnored() {
        val node = Json.parseToJsonElement("""[
            {"url":"https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg","width":320,"height":180},
            {"url":"https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg","width":480,"height":360},
            {"url":"//yt3.ggpht.com/x=s900","width":900,"height":900}]""")
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg", providerThumbnail(node))
        assertNull(providerThumbnail(Json.parseToJsonElement("""{"url":"http://i.ytimg.com/a.jpg"}""")))
    }
}
