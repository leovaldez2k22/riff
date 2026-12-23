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
    @Test fun theSettingsBecomeWhatIsAskedOfAStream() {
        assertEquals(com.musicglass.personal.StreamWishes(softly = setOf("av01"), hdr = false), choices.wishes(setOf("av01"), bright = false, "hi"))
        choices.set(WatchPick.Codec, 3); choices.set(WatchPick.Client, 1); choices.set(WatchSwitch.Sharp, false); choices.set(WatchSwitch.Original, false)
        assertEquals(com.musicglass.personal.StreamWishes("avc1", emptySet(), true, true, "hi", "TVHTML5_SABR"), choices.wishes(emptySet(), bright = true, "hi"))
    }
    @Test fun aShortKeepsItsSpeedOnlyWhenAsked() { choices.keptShortSpeed = 1.5f; assertEquals(1f, choices.shortSpeed, 0f); choices.set(WatchSwitch.ShortsSpeed, true); assertEquals(1.5f, choices.shortSpeed, 0f) }
    @Test fun channelsOnTheListAreFound() {
        val list = MadeChannels.of(sequenceOf("! Title", "", "UC---VSS6clgbT9mXRPqzzZA", "@handle", " UC--0UqGwM7yRxGwoWVLIOwA ")); assertEquals(2, list.size); assertTrue(list.has("UC--0UqGwM7yRxGwoWVLIOwA")); assertFalse(list.has("UC--4XQRRSgqOI1e0Zmj94Rg"))
        val sieve = WatchSieve(made = list); assertFalse(sieve.keeps(WatchVideo("a", "A", channelId = "UC---VSS6clgbT9mXRPqzzZA"))); assertTrue(sieve.keeps(WatchVideo("a", "A")))
    }
    @Test fun everySettingStandsOnItsPageOnce() { val shown = WatchGroup.entries.flatMap { group -> group.parts.flatMap { part -> part.rows.onEach { assertEquals(it.key, group, it.group) }.toList() } }
        assertEquals((WatchSwitch.entries + WatchPick.entries).map { it.key }.sorted(), shown.map { it.key }.sorted()); assertEquals("No two share a key", shown.size, shown.map { it.key }.toSet().size) }
    @Test fun aCopyBringsEverySettingToAnotherPhone() {
        assertFalse(choices.changed(WatchGroup.Playback)); choices.set(WatchSwitch.Autoplay, true); choices.set(WatchPick.Speed, 150); choices.set(PartKind.Intro, PartWay.Always); choices.hideWord("gossip", true); choices.leaveAlone("UC1", "One"); assertTrue(choices.changed(WatchGroup.Playback))
        val copy = choices.written(); choices.reset(); choices.set(WatchSwitch.Private, true); assertTrue(choices.read(copy))
        assertTrue(choices.on(WatchSwitch.Autoplay)); assertEquals(150, choices.pick(WatchPick.Speed)); assertEquals(PartWay.Always, choices.way(PartKind.Intro)); assertEquals(listOf("gossip"), choices.hiddenWords); assertEquals(mapOf("UC1" to "One"), choices.alone); assertFalse(choices.on(WatchSwitch.Private))
        assertFalse(choices.read("hello")); assertFalse(choices.read("{\"a\":1}")); assertTrue(choices.read("""{"riff_watch_settings":1,"answers":{"autoplay":"yes","speed":true}}""")); assertFalse(choices.on(WatchSwitch.Autoplay)); assertEquals(100, choices.pick(WatchPick.Speed))
    }
    @Test fun undoPutsAPageBackAndNoOther() { val before = choices.kept(WatchGroup.Playback); choices.set(WatchSwitch.Autoplay, true); choices.set(WatchSwitch.Comments, false); choices.restore(WatchGroup.Playback, before); assertFalse(choices.on(WatchSwitch.Autoplay)); assertFalse(choices.on(WatchSwitch.Comments)) }
    @Test fun aHiddenWordIsAWholeWord() { assertTrue("Is AI taking over?".holds("ai")); assertFalse("Rain in Spain".holds("ai")); assertTrue("The best prank ever".holds("best prank")); val sieve = WatchSieve(words = listOf("prank")); assertFalse(sieve.keeps(WatchVideo("a", "Prank call"))); assertFalse(sieve.keeps(WatchVideo("a", "A", "Prank TV"))); assertTrue(sieve.keeps(WatchVideo("a", "Pranks"))) }
    @Test fun hidingASideLeavesTheOther() { choices.set(WatchPick.Start, 1); choices.set(WatchPick.Show, 2); assertEquals(AppSide.Watch, choices.onlySide); assertEquals(AppSide.Watch, firstSide(ApplicationProvider.getApplicationContext())); assertFalse(asksFirst(ApplicationProvider.getApplicationContext(), choices)); choices.set(WatchPick.Show, 1); assertFalse(takeLink(ApplicationProvider.getApplicationContext(), "https://youtu.be/dQw4w9WgXcQ")) }
}
