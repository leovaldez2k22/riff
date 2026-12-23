package com.musicglass.personal.watch

import android.os.Bundle
import androidx.compose.ui.text.LinkAnnotation
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchWrittenTest {
    private fun fixture(name: String) = Json.parseToJsonElement(checkNotNull(javaClass.getResourceAsStream("/watch/$name.json")).bufferedReader().readText())

    @Test fun aDescriptionsLinksGoStraightToTheirWebsites() {
        val details = readDetails(fixture("next"), "aqz-KE-bpKQ")!!; val first = details.links.first()
        assertEquals("https://studio.blender.org/projects/b...", details.description.substring(first.from, first.to)); assertTrue(first.url.startsWith("https://www.youtube.com/redirect?")); assertEquals("https://studio.blender.org/projects/big-buck-bunny/", straightened(first.url))
        assertEquals("https://example.com/redirect?q=x", straightened("https://example.com/redirect?q=x")); assertEquals("https://www.youtube.com/redirect?q=javascript:x", straightened("https://www.youtube.com/redirect?q=javascript:x"))
    }
    @Test fun timesAndLinksAreBothBlueAndNeverOverlap() {
        val seen = ArrayList<Any>(); val text = "Look at 1:05 and here"; val made = written(text, listOf(WatchTextLink(8, 12, "https://a.b/"), WatchTextLink(17, 21, "https://c.d/"), WatchTextLink(20, 99, "https://e.f/")), seen::add, seen::add)
        assertEquals(text, made.text); val links = made.getLinkAnnotations(0, text.length); assertEquals(listOf(8 to 12, 17 to 21), links.map { it.start to it.end })
        links.forEach { link -> (link.item as LinkAnnotation.Clickable).let { it.linkInteractionListener!!.onClick(it) } }; assertEquals(listOf<Any>(65, "https://c.d/"), seen)
        assertEquals(listOf(4 to 19), written("See https://a.b/c?d.", emptyList(), {}, {}).let { it.getLinkAnnotations(0, it.length) }.map { it.start to it.end })
    }
    @Test fun aCommentIsFoundByEveryWordOfItOrItsWriter() {
        val comment = WatchComment("1", "@Rosa", null, null, "The best part is the ending"); assertTrue(comment.says("best END")); assertTrue(comment.says("rosa part")); assertTrue(comment.says("")); assertFalse(comment.says("best start"))
    }
    @Test fun theCardInTheMiddleMovesWhenItMay() {
        val cards = listOf(Triple<Any, Int, Int>("a", -300, 400), Triple<Any, Int, Int>("b", 100, 400), Triple<Any, Int, Int>("c", 500, 400)); assertEquals("b", middleCard(cards, 0, 700)); assertNull(middleCard(emptyList(), 0, 700)); assertNull(middleCard(cards.take(1), 0, 700))
        assertTrue(previewsNow(0, metered = true, busy = false)); assertTrue(previewsNow(1, metered = false, busy = false)); assertFalse(previewsNow(1, metered = true, busy = false)); assertFalse(previewsNow(2, metered = false, busy = false)); assertFalse(previewsNow(0, metered = false, busy = true))
    }
    @Test fun theFactsNameWhatPlays() {
        val stats = Bundle().apply { putInt("width", 1920); putInt("height", 1080); putFloat("frames", 59.94f); putString("videoMime", "video/x-vnd.on2.vp9"); putString("mime", "audio/opus"); putString("delivery", "Direct"); putLong("bufferAhead", 48_200); putLong("bandwidth", 12_340_000) }
        assertEquals("1920×1080 · 60 fps · VP9 · Opus\nDirect · 48 s ahead · 12.3 Mbps", facts(stats)); assertEquals("0 s ahead", facts(Bundle()))
    }
}
