package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.VideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchChoicesTest {
    private val choices = WatchChoices(ApplicationProvider.getApplicationContext<Context>())

    @Test fun everyAnswerHasWordsAndAQuality() {
        WatchPick.entries.forEach { pick -> assertTrue(pick.name, pick.first in pick.answers); pick.answers.forEach { assertTrue(pick.words(it).isNotBlank()) } }
        WatchPick.QualityWifi.answers.forEach { assertEquals(it, qualityOf(it).lines) }; assertEquals(VideoQuality.P1080, qualityOf(choices.pick(qualityPick(metered = true, short = false))))
        assertEquals(4, listOf(true, false).flatMap { m -> listOf(true, false).map { qualityPick(m, it) } }.toSet().size)
    }
    @Test fun aPickedSpeedIsKeptOnlyWhenAskedForAndMusicStaysAsItIs() {
        choices.keptSpeed = 1.5f; assertEquals(1f, choices.speedFor(music = false)); choices.set(WatchPick.Speed, 125); assertEquals(1.25f, choices.speedFor(false))
        choices.set(WatchSwitch.KeepsSpeed, true); assertEquals(1.5f, choices.speedFor(true)); choices.set(WatchSwitch.MusicNormal, true); assertEquals(1f, choices.speedFor(true)); assertEquals(1.5f, choices.speedFor(false))
    }
    @Test fun musicIsKnownByItsChannelOrTitle() {
        assertTrue(soundsLikeMusic(WatchVideo("a", "After Dark", channel = "Mr.Kitty - Topic"))); assertTrue(soundsLikeMusic(WatchVideo("a", "Song (Official Video)"))); assertTrue(soundsLikeMusic(WatchVideo("a", "Song", channel = "SomeoneVEVO")))
        assertFalse(soundsLikeMusic(WatchVideo("a", "How video encoding works", channel = "Tech")))
    }
    @Test fun aChannelIsLeftAloneUntilItIsNot() { choices.leaveAlone("UC1", "One\nTwo"); assertEquals(mapOf("UC1" to "One\nTwo"), choices.alone); choices.leaveAlone("UC1", null); assertTrue(choices.alone.isEmpty()) }
    @Test fun theDaysVideosAreCountedAndANewDayStartsOver() { choices.open(10); choices.open(10); assertEquals(2, choices.opened(10)); assertEquals(0, choices.opened(11)); choices.open(11); assertEquals(1, choices.opened(11)) }
    @Test fun resettingLeavesOnlyWhatIsNoSetting() { choices.set(WatchSwitch.Autoplay, true); choices.set(WatchPick.Speed, 150); choices.set(PartKind.Intro, PartWay.Always); choices.open(3); choices.reset()
        assertFalse(choices.on(WatchSwitch.Autoplay)); assertEquals(100, choices.pick(WatchPick.Speed)); assertEquals(PartKind.Intro.first, choices.way(PartKind.Intro)); assertEquals(1, choices.opened(3)) }
}
