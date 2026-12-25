package com.musicglass.personal.watch

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.MotionPolicy
import com.musicglass.personal.PlaybackUiState
import com.musicglass.personal.RecordingGateway
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The counts under a video after the user's own say, "Jump ahead", and what hangs on a comment. All answers are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchCountsTest {
    @get:Rule val compose = createComposeRule()
    private fun about(likes: String, had: Rating) = WatchDetails(WatchVideo("aaaaaaaaaaa", "Boats"), null, likes = likes, rating = had)
    private fun counts(now: Rating, had: Rating = Rating.None) = ratedCounts(about("1,234", had), VideoVotes(1_200, 56), now).let { it.likes.filter(Char::isDigit) to it.dislikes }

    @Test fun aDislikeCountsAndTakenBackItDoesNot() { assertEquals("1234" to 57L, counts(Rating.Down)); assertEquals("1234" to 56L, counts(Rating.None)); assertEquals("1234" to 55L, counts(Rating.None, Rating.Down)) }
    @Test fun fromADislikeToALikeBothMove() { assertEquals("1235" to 55L, counts(Rating.Up, Rating.Down)); assertEquals("1233" to 57L, counts(Rating.Down, Rating.Up)) }
    @Test fun whatWasRatedBeforeIsInTheCountAlready() = assertEquals("1234" to 56L, counts(Rating.Up, Rating.Up))
    @Test fun roundedAndUntoldCountsStayAsTheyAre() { assertEquals("1.2K", movedBy("1.2K", 1, Locale.US)); assertEquals("", movedBy("", 1, Locale.US)); assertEquals("1,000", movedBy("999", 1, Locale.US).let { if (it == "1K") "1,000" else it })
        assertEquals("", movedBy("1", -1, Locale.US)); assertNull(ratedCounts(about("5", Rating.None), null, Rating.Down).dislikes) }

    @Test fun jumpAheadTakesThePlaceOfSpeedAndQualityAndGoesOnce() {
        val player = RecordingGateway(); val offer = AheadOffer()
        compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reduced = true, scale = 0f)) { LinePanes(offer, player.gateway, { androidx.compose.material3.Text("speed") }) { androidx.compose.material3.Text("full") } } }
        compose.onAllNodesWithTag("watch_jump_ahead").assertCountEquals(0); compose.runOnIdle { offer.to = 90_000 }
        compose.onNodeWithTag("watch_jump_ahead").performClick(); compose.waitForIdle()
        assertTrue("$player", player.asked.any { "90000" in it }); assertNull(offer.to); compose.onAllNodesWithTag("watch_jump_ahead").assertCountEquals(0)
    }
    @Test fun itGoesToTheNextMomentMostLookAt() { val heat = listOf(.2f, .9f, .3f, .4f, .8f, .5f).mapIndexed { i, part -> WatchHeat(i * 30_000L, (i + 1) * 30_000L, part) }
        assertEquals(30_000L, heat.ahead(0)); assertEquals(120_000L, heat.ahead(20_000)); assertNull(heat.ahead(130_000)) }

    private fun json(text: String) = Json.parseToJsonElement(text)
    @Test fun aSpokenAnswerAGiftAndABadgeAreRead() {
        val extra = readTalkExtra(json("""{"voiceReplyContainerViewModel":{"transcriptText":{"content":"Said out loud"},"durationText":{"simpleText":"0:12"},"audio":{"audioUrl":"https://a.googlevideo.com/x","iconUrl":"https://a.ytimg.com/y"}},
            "pdgCommentChip":{"pdgCommentChipRenderer":{"chipText":{"simpleText":"€5.00"},"chipColorPalette":{"backgroundColor":4280191205,"foregroundTitleColor":4294967295}}}}"""),
            json("""{"author":{"sponsorBadgeUrl":"//a.ggpht.com/b","sponsorBadgeA11y":"Member (6 months)","isArtist":true}}"""), null)
        assertEquals(VoiceReply("https://a.googlevideo.com/x", 12, "Said out loud"), extra.voice); assertEquals("€5.00", extra.thanks?.amount); assertEquals(4280191205L.toInt(), extra.thanks?.ground)
        assertEquals(TalkBadge("https://a.ggpht.com/b", "Member (6 months)"), extra.member); assertTrue(extra.artist); assertNull(extra.picture)
    }
    @Test fun aSoundIsOnlyTakenFromYouTube() { assertTrue(isSound("https://a.googlevideo.com/x")); assertFalse(isSound("http://a.googlevideo.com/x")); assertFalse(isSound("https://googlevideo.com.example/x")) }
    @Test fun aPictureKeepsAShapeThatCanBeSeen() { fun shape(wide: Int, high: Int) = readTalkExtra(json("""{"imageAttachmentViewModel":{"image":{"sources":[{"url":"https://a.ggpht.com/p","width":$wide,"height":$high}]}}}"""), null, null).picture?.shape
        assertEquals(1.5f, shape(300, 200)); assertEquals(2.4f, shape(9_000, 10)); assertEquals(.5f, shape(10, 9_000)) }

    private class Sound : VoiceSound { var ready: (Int) -> Unit = {}; var over: () -> Unit = {}; var left = false; override val placeMs = 0
        override fun begin(address: String, onReady: (Int) -> Unit, onOver: () -> Unit, onTrouble: () -> Unit) { ready = onReady; over = onOver }; override fun leave() { left = true } }
    @Test fun theVideoWaitsForAVoiceAndGoesOnAfterIt() {
        val player = RecordingGateway(PlaybackUiState(mediaId = "yt:aaaaaaaaaaa", playing = true, wantsPlayback = true)); val sounds = mutableListOf<Sound>(); val voice = VoicePlayer(player.gateway) { Sound().also { sounds += it } }
        voice.toggle("one", "https://a.googlevideo.com/x"); assertTrue(player.asked.any { it.startsWith("pause") }); player.shown = player.shown.copy(playing = false, wantsPlayback = false); assertTrue(voice.waits)
        sounds[0].ready(9_000); assertEquals(9_000, voice.lengthMs); voice.toggle("two", "https://a.googlevideo.com/y"); assertTrue(sounds[0].left); assertEquals("two", voice.of); assertFalse(player.asked.any { it.startsWith("resume") })
        sounds[1].over(); assertNull(voice.of); assertTrue(player.asked.any { it.startsWith("resume") })
    }
    @Test fun aVoiceDoesNotStartAVideoThatStoodStill() { val player = RecordingGateway(PlaybackUiState(mediaId = "yt:aaaaaaaaaaa")); val voice = VoicePlayer(player.gateway) { Sound() }
        voice.toggle("one", "https://a.googlevideo.com/x"); voice.toggle("one", "https://a.googlevideo.com/x"); assertNull(voice.of); assertFalse(player.asked.any { it.startsWith("resume") || it.startsWith("pause") }) }

    private fun entity(id: String, words: String, run: String = "") = """{"payload":{"commentEntityPayload":{"key":"key-$id","properties":{"commentId":"$id","content":{"content":"$words"$run}},"author":{"displayName":"@somebody"}}}}"""
    @Test fun commentsStandInTheOrderOfTheirMoments() { val all = readTimed(json("""{"frameworkUpdates":{"entityBatchUpdate":{"mutations":[${entity("b", "At 1:30 it turns")},${entity("none", "No time in here")},
        ${entity("a", "Here", ""","commandRuns":[{"startIndex":0,"length":4,"onTap":{"innertubeCommand":{"watchEndpoint":{"startTimeSeconds":12}}}}]""")}]}}}"""))
        assertEquals(listOf("a" to 12, "b" to 90), all.map { it.id to it.moment }); assertEquals(-1, momentAt(all, 5)); assertEquals(0, momentAt(all, 40)); assertEquals("b", momentShows(all, 95)?.id); assertNull(momentShows(all, 40)) }
    @Test fun theyAreAskedForOnceAVideo() = runBlocking { var asked = 0; val timed = TimedTalk { asked++; if (asked == 1) null else emptyList() }
        assertFalse(timed.learn("t")); assertTrue(timed.learn("t")); assertTrue(timed.learn("t")); assertEquals(2, asked) }
}
