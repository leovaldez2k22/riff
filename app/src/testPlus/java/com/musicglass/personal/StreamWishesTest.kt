package com.musicglass.personal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class StreamWishesTest {
    private fun picture(itag: Int, height: Int, codec: String, fps: Int = 30, bitrate: Int = 1_000, label: String = "${height}p") = """{"itag":$itag,"width":${height * 16 / 9},"height":$height,"fps":$fps,"bitrate":$bitrate,"qualityLabel":"$label","mimeType":"video/mp4; codecs=\"$codec\""}"""
    private fun sound(itag: Int, track: String?, tag: String = "") = """{"itag":$itag,"mimeType":"audio/webm; codecs=\"opus\"","bitrate":128000${track?.let { ""","audioTrack":{"id":"$it","displayName":"$it"},"xtags":"$tag"""" } ?: ""}}"""
    private fun answer(vararg formats: String) = """{"streamingData":{"formats":[],"adaptiveFormats":[${formats.joinToString(",")}]}}"""
    private fun left(raw: String, wishes: StreamWishes?) = Json.parseToJsonElement(originalAudioPlayerResponse(raw, wishes)).jsonObject["streamingData"]!!.jsonObject["adaptiveFormats"]!!.jsonArray.map { it.jsonObject["itag"]!!.jsonPrimitive.content.toInt() }

    private val many = answer(picture(1, 1080, "avc1.64"), picture(2, 1080, "vp9", bitrate = 700), picture(3, 1080, "av01.0", bitrate = 500), picture(4, 1080, "vp9", 60, 1_500, "1080p60"), picture(5, 1080, "vp09.02", bitrate = 900, label = "1080p HDR"), picture(6, 2160, "av01.0"), sound(7, null))

    @Test fun aFormatIsChosenSizeBySizeSoNoSizeIsLost() {
        assertEquals(listOf(1, 6, 7), left(many, StreamWishes(codec = "avc1"))); assertEquals(listOf(1, 2, 4, 5, 6, 7), left(many, StreamWishes(softly = setOf("av01"))))
    }
    @Test fun hdrAndLargeVersionsGoWhenTheyAreNotWanted() {
        assertEquals(listOf(1, 2, 3, 4, 6, 7), left(many, StreamWishes(hdr = false))); assertEquals(listOf(3, 6, 7), left(many, StreamWishes(small = true)))
        assertEquals(listOf(2, 6, 7), left(many, StreamWishes(softly = setOf("av01"), hdr = false, small = true)))
    }
    @Test fun withoutWishesTheAnswerIsLeftAlone() { assertSame(many, originalAudioPlayerResponse(many)); assertSame(many, originalAudioPlayerResponse(many, StreamWishes())) }
    @Test fun aDubIsTakenOnlyWhenItIsAskedForAndThere() {
        val spoken = answer(sound(1, "en.4", "acont=original"), sound(2, "hi.3", "acont=dubbed-auto"), sound(3, "hi.5", "acont=descriptive"), picture(9, 720, "vp9"))
        assertEquals(listOf(1, 9), left(spoken, null)); assertEquals(listOf(2, 9), left(spoken, StreamWishes(language = "hi"))); assertEquals("No dub: the original", listOf(1, 9), left(spoken, StreamWishes(language = "fr")))
    }
    @Test fun aChosenClientIsAskedFirstUntilItFails() {
        val tv = StreamWishes(client = "TVHTML5_SABR"); assertEquals("TVHTML5_SABR", wishedClient(tv, download = false, video = true, live = false, emptySet()))
        assertNull(wishedClient(tv, download = false, video = true, live = false, setOf("TVHTML5_SABR__po"))); assertNull(wishedClient(tv, download = false, video = false, live = false, emptySet())); assertNull(wishedClient(null, download = false, video = true, live = false, emptySet()))
    }
}
