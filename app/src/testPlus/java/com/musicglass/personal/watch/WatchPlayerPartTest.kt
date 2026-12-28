package com.musicglass.personal.watch

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.Alignment
import android.view.TextureView
import android.graphics.Bitmap
import android.content.Context
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.PictureStill
import com.musicglass.personal.SoundTrack
import com.musicglass.personal.SoundTracks
import com.musicglass.personal.StreamWishes
import com.musicglass.personal.originalAudioPlayerResponse
import com.musicglass.personal.soundTracks
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** What the player's part of test build 12 reads and decides, with invented answers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchPlayerPartTest {
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    // ---- held fast

    @Test fun aVideoThatBeginsAnewIsMadeFastAgainAndAnotherOneIsNot() {
        fun step(id: String, speed: Float, watch: Boolean = true) = fastStep("yt:a", id, watch, speed, 2f)
        assertEquals(FastStep.Stays, step("yt:a", 2f)); assertEquals("A repeat has its ordinary speed", FastStep.Again, step("yt:a", 1f)); assertEquals(FastStep.Ends, step("yt:b", 1f)); assertEquals("Another one that came as fast", FastStep.Ends, step("yt:b", 2f))
        assertEquals("Between two streams the player holds nothing", FastStep.Stays, step("", 1f)); assertEquals("Listen took over", FastStep.Ends, step("yt:a", 2f, watch = false)); assertEquals(FastStep.Stays, fastStep(null, "yt:a", true, 1f, 2f))
    }

    // ---- the picture on its way

    @Test fun aNewSurfaceShowsNothingUntilItWasGivenAPicture() { val view = View(ApplicationProvider.getApplicationContext<Context>()); fun waits() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        try {
        PictureStill.shows(view); assertTrue(PictureStill.bare); val before = PictureStill.came; PictureStill.renewed(); assertEquals(before + 1, PictureStill.came); assertTrue("The screen shows it a moment later", PictureStill.bare); waits(); assertFalse(PictureStill.bare)
        // The next surface is not taken for the one before it.
        PictureStill.shows(view); PictureStill.renewed(); PictureStill.shows(View(view.context)); waits(); assertTrue(PictureStill.bare); PictureStill.gone(view); assertTrue("Not the one that is shown", PictureStill.bare)
    } finally { PictureStill.forget() }; assertFalse(PictureStill.bare) }

    @Test fun anEmptySurfaceIsNoStill() {
        val view = object : TextureView(ApplicationProvider.getApplicationContext<Context>()) { override fun isAvailable() = true; override fun getBitmap(): Bitmap = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888) }; view.layout(0, 0, 4, 2); var went = 0
        fun waits() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        try {
            PictureStill.forget(); PictureStill.shows(view); PictureStill.keep("yt:aaaaaaaaaaa") { went++ }; assertEquals("It goes on all the same", 1, went); assertNull("It would be a black one", PictureStill.now)
            PictureStill.renewed(); waits(); PictureStill.keep("yt:aaaaaaaaaaa") { went++ }; assertEquals(2, went); assertEquals("yt:aaaaaaaaaaa", PictureStill.now?.of)
        } finally { PictureStill.gone(view); PictureStill.forget() }
    }
    @Test fun hideStandsWhereNothingElseIs() { val size = Size(200f, 100f); fun corner(vararg taken: Rect) = freeCorner(taken.toList(), 1600f, 900f, size)
        val right = Rect(1100f, 60f, 1580f, 330f); val left = Rect(20f, 60f, 500f, 330f); val below = Rect(1100f, 600f, 1580f, 870f)
        assertEquals(Alignment.TopEnd, corner()); assertEquals(Alignment.TopStart, corner(right)); assertEquals(Alignment.BottomEnd, corner(right, left)); assertEquals(Alignment.BottomStart, corner(right, left, below))
    }

    // ---- sharing

    @Test fun anAddressBeginsWhereItIsAsked() { assertEquals("https://youtu.be/aaaaaaaaaaa", shareAddress("aaaaaaaaaaa")); assertEquals("https://youtu.be/aaaaaaaaaaa?t=83", shareAddress("aaaaaaaaaaa", 83)) }
    @Test fun onlyTheVideoThatPlaysHasAPlaceToShare() {
        val video = WatchVideo("aaaaaaaaaaa", "Boats"); fun place(one: WatchVideo = video, playing: String = "yt:aaaaaaaaaaa", ended: Boolean = false, at: Long = 83_900) = placeToShare(one, playing, ended, at)
        assertEquals(83, place()); assertEquals(0, place(at = 400)); assertEquals(0, place(playing = "yt:bbbbbbbbbbb")); assertEquals(0, place(ended = true)); assertEquals(0, place(video.copy(live = true))); assertEquals(0, place(video.copy(short = true)))
    }

    // ---- languages

    private fun sound(id: String, name: String, tags: String = "") = """{"itag":251,"mimeType":"audio/webm","url":"$id","xtags":"$tags","audioTrack":{"displayName":"$name","id":"$id"}}"""
    private fun answer(id: String, vararg sounds: String) = """{"videoDetails":{"videoId":"$id"},"streamingData":{"adaptiveFormats":[{"itag":137,"mimeType":"video/mp4","height":1080,"width":1920,"url":"picture"},${sounds.joinToString(",")}],"formats":[{"itag":18,"mimeType":"video/mp4","audioQuality":"LOW","url":"both"}],"serverAbrStreamingUrl":"abr"}}"""
    private fun data(raw: String, wishes: StreamWishes? = null) = json(originalAudioPlayerResponse(raw, wishes))["streamingData"]!!.jsonObject
    private fun JsonObject.urls() = this["adaptiveFormats"]!!.jsonArray.map { it.jsonObject["url"]!!.jsonPrimitive.content }
    private val many = arrayOf(sound("de.10", "German"), sound("en.4", "English original", "acont=original:lang=en"), sound("en.4", "English original"), sound("fr.10", "French"))

    @Test fun theOriginalStandsFirstAndSaysSoOnlyOnce() {
        assertEquals(listOf(SoundTrack("en.4", "English", true), SoundTrack("de.10", "German", false), SoundTrack("fr.10", "French", false)), soundTracks(json(answer("languagesAA", *many))))
        assertTrue(soundTracks(json("{}")).isEmpty()); assertTrue(soundTracks(json(answer("languagesAA", """{"mimeType":"audio/webm","url":"x"}"""))).isEmpty())
    }
    @Test fun aPickedLanguageIsTheOnlySoundLeftAndGoesBeforeTheSettings() { val id = "languagesBB"; try {
        assertEquals(listOf("picture", "en.4", "en.4"), data(answer(id, *many)).urls())
        SoundTracks.pick(id, SoundTrack("de.10", "German", false)); assertEquals(id, SoundTracks.changed); val german = data(answer(id, *many), StreamWishes(language = "fr"))
        assertEquals(listOf("picture", "de.10"), german.urls()); assertNull("The sound mixed into a picture is the original", german["formats"]); assertFalse(SoundTracks.missing(id))
        assertEquals("Another video is left alone", listOf("picture", "en.4", "en.4"), data(answer("languagesCC", *many)).urls())
        SoundTracks.pick(id, SoundTrack("en.4", "English", true)); assertEquals("The original, though a dub is asked for", listOf("picture", "en.4", "en.4"), data(answer(id, *many), StreamWishes(language = "fr")).urls())
    } finally { SoundTracks.giveUp(id); SoundTracks.taken(id); SoundTracks.lost = null } }
    @Test fun anAnswerWithoutThePickedLanguageGivesNoOtherOne() { val id = "languagesDD"; try {
        SoundTracks.pick(id, SoundTrack("it.10", "Italian", false)); val left = data(answer(id, *many)); assertEquals(listOf("picture"), left.urls()); assertNull(left["formats"]); assertNull(left["serverAbrStreamingUrl"]); assertTrue(SoundTracks.missing(id))
        SoundTracks.looks(id); assertFalse("The next question begins afresh", SoundTracks.missing(id)); SoundTracks.giveUp(id); assertEquals(id, SoundTracks.lost); assertEquals(listOf("picture", "en.4", "en.4"), data(answer(id, *many)).urls())
    } finally { SoundTracks.giveUp(id); SoundTracks.taken(id); SoundTracks.lost = null } }
    @Test fun answersTogetherSayWhichLanguagesThereAre() { val id = "languagesEE"; assertNull(SoundTracks.of(id)); SoundTracks.learn(id, listOf(SoundTrack("de.10", "German", false))); SoundTracks.learn(id, emptyList()); SoundTracks.learn(json(answer(id, *many)))
        val all = SoundTracks.of(id)!!; assertEquals(listOf("en.4", "de.10", "fr.10"), all.map { it.id }); assertEquals("en.4", soundNow(all, null, null)?.id); assertEquals("fr.10", soundNow(all, null, "fr")?.id); assertEquals("de.10", soundNow(all, "de.10", "fr")?.id); assertEquals("en.4", soundNow(all, "gone.1", "xx")?.id); assertNull(soundNow(emptyList(), null, null)) }

    // ---- over the end

    private fun element(style: String, endpoint: String, more: String = "", start: String = "100000", end: String = "119000") = """{"endscreenElementRenderer":{"style":"$style","left":0.1,"top":0.2,"width":0.3,"aspectRatio":1.7777778,"startMs":"$start","endMs":"$end","title":{"simpleText":"T $style"},"metadata":{"runs":[{"text":"5 views"}]},"image":{"thumbnails":[{"url":"//a.test/s.jpg","width":10},{"url":"//a.test/l.jpg","width":90}]},"endpoint":$endpoint$more}}"""
    private val end = """{"videoDetails":{"videoId":"endscreenAA"},"endscreen":{"endscreenRenderer":{"startMs":"100000","elements":[
        ${element("VIDEO", """{"watchEndpoint":{"videoId":"bbbbbbbbbbb"}}""", ""","videoDuration":{"simpleText":"4:05"}""")},
        ${element("PLAYLIST", """{"watchEndpoint":{"videoId":"ccccccccccc","playlistId":"PLlist"}}""", start = "105000")},
        ${element("CHANNEL", """{"browseEndpoint":{"browseId":"UCmaker"}}""", ""","hovercardButton":{"subscribeButtonRenderer":{"subscribed":true,"channelId":"UCmaker"}}""")},
        ${element("WEBSITE", """{"urlEndpoint":{"url":"https://www.youtube.com/redirect?q=https%3A%2F%2Fa.test"}}""")},
        ${element("WEBSITE", """{"urlEndpoint":{"url":"intent://a.test"}}""")}, ${element("VIDEO", """{"somethingNew":{}}""")}, ${element("VIDEO", """{"watchEndpoint":{"videoId":"ddddddddddd"}}""", start = "soon")}, {"somethingElse":{}}]}}}"""
    @Test fun theEndOfAVideoIsReadWithItsPlacesAndTimes() {
        val all = readEndScreen(json(end)); assertEquals(listOf(EndGoal.Video("bbbbbbbbbbb"), EndGoal.Playlist("PLlist"), EndGoal.Channel("UCmaker"), EndGoal.Link("https://www.youtube.com/redirect?q=https%3A%2F%2Fa.test")), all.map { it.goal })
        val first = all.first(); assertEquals("T VIDEO", first.title); assertEquals("5 views", first.more); assertEquals("https://a.test/l.jpg", first.picture); assertEquals("4:05", first.length); assertEquals(.3f, first.width, 0f); assertNull(first.subscribed); assertEquals(true, all[2].subscribed)
        val ending = WatchEnding(all); assertTrue(ending.over(99_999).isEmpty()); assertEquals(3, ending.over(100_000).size); assertEquals(4, ending.over(118_999).size); assertTrue(ending.over(119_000).isEmpty())
    }
    @Test fun cardsAreReadInTheOrderOfTheirTimes() {
        fun card(from: Int, content: String, teaser: String = "") = """{"cardRenderer":{"teaser":{"simpleCardTeaserRenderer":{"message":{"simpleText":"$teaser"}}},"cueRanges":[{"startCardActiveMs":"$from","endCardActiveMs":"${from + 5000}","teaserDurationMs":"4000"}],"content":$content}}"""
        val cards = readCards(json("""{"cards":{"cardCollectionRenderer":{"cards":[
            ${card(9000, """{"simpleCardContentRenderer":{"title":{"simpleText":"Shop"},"displayDomain":{"simpleText":"a.test"},"command":{"urlEndpoint":{"url":"https://a.test/"}}}}""")},
            ${card(2000, """{"videoInfoCardContentRenderer":{"videoTitle":{"simpleText":"Knots"},"channelName":{"simpleText":"By Boats"},"viewCountText":{"simpleText":"9 views"},"action":{"watchEndpoint":{"videoId":"bbbbbbbbbbb"}}}}""", "How to tie")},
            ${card(3000, """{"pollRenderer":{}}""")}, {}]}}}"""))
        assertEquals(listOf("Knots", "Shop"), cards.map { it.title }); assertEquals("How to tie", cards[0].teaser); assertEquals("By Boats · 9 views", cards[0].more); assertEquals("Without words of its own it says what it is", "Shop", cards[1].teaser)
        val ending = WatchEnding(cards = cards); assertNull(ending.teased(1_999)); assertSame(cards[0], ending.teased(5_999)); assertNull(ending.teased(6_000)); assertSame(cards[1], ending.teased(9_000))
    }
    @Test fun anAnswerWithoutAnEndIsNoNews() {
        assertTrue(readEnding(json("{}")).empty); assertTrue(readEnding(json("""{"endscreen":[],"cards":"no"}""")).empty); val id = "endscreenAA"
        WatchEndings.learn(json(end)); assertEquals(4, WatchEndings.of(id)?.elements?.size); WatchEndings.learn(json("""{"videoDetails":{"videoId":"$id"}}""")); WatchEndings.learn(json("""{"videoDetails":{"videoId":"$id"},"endscreen":{}}""")); assertEquals(4, WatchEndings.of(id)?.elements?.size)
    }
    @Test fun aLiveVideoOrAShortHasNoEnd() { val video = WatchVideo("aaaaaaaaaaa", "Boats"); assertTrue(endsWithMore(video)); assertFalse(endsWithMore(video.copy(live = true))); assertFalse(endsWithMore(video.copy(short = true))); assertFalse(endsWithMore(video.copy(id = "jf:1"))) }
    @Test fun aPictureIsMeasuredWhereItLies() { val wide = fitted(2400f, 1080f, 16f / 9f); assertEquals(240f, wide.left, .5f); assertEquals(1080f, wide.height, .5f); val high = fitted(400f, 225f, 1f); assertEquals(225f, high.width, .5f); assertEquals(0f, fitted(0f, 0f, 1f).width, 0f) }
}
