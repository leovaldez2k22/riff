package com.musicglass.personal

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.watch.AppSide
import com.musicglass.personal.watch.WatchChoices
import com.musicglass.personal.watch.WatchLook
import com.musicglass.personal.watch.WatchPick
import com.musicglass.personal.watch.WatchSwitch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The colours of Listen and Watch, each its own or one for both, and the one icon between them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LooksTest {
    private val context = ApplicationProvider.getApplicationContext<Context>(); private val kept = context.getSharedPreferences(APPEARANCE_PREFS, Context.MODE_PRIVATE)
    @After fun reset() { kept.edit().clear().commit(); Looks.load(context); RiffAccent.ui = RiffPink }
    private fun contrast(a: Color, b: Color) = listOf(a.luminance(), b.luminance()).sortedDescending().let { (hi, lo) -> (hi + .05f) / (lo + .05f) }
    private val mint = SideLook(AccentMode.Preset, AccentPreset.Mint); private val gold = SideLook(AccentMode.Preset, AccentPreset.Gold)

    @Test fun whoHadAColourKeepsItInListenAndGetsBlueInWatch() {
        kept.edit().putString("mode", "preset").putString("accent", "mint").commit(); Looks.show(context)
        assertEquals(AccentPreset.Mint, Looks.of(context, AppSide.Listen).accent); assertEquals(Color(WATCH_BLUE), WatchLook.accent); assertFalse(Looks.same(context)); assertEquals(Color(AccentPreset.Mint.ui), RiffAccent.ui)
        assertEquals("The icon stays Listen's", AccentPreset.Mint, Appearance.choice(context).iconAccent)
    }
    @Test fun eachSideHasItsOwnColour() {
        Looks.keep(context, AppSide.Watch, gold); assertEquals(Color(AccentPreset.Gold.ui), WatchLook.accent); assertEquals(RiffPink, RiffAccent.ui)
        Looks.keep(context, AppSide.Listen, mint); assertEquals(Color(AccentPreset.Gold.ui), WatchLook.accent); assertEquals(Color(AccentPreset.Mint.ui), RiffAccent.ui)
    }
    @Test fun oneLookIsThatOfTheSideItIsTurnedOnFrom() {
        Looks.keep(context, AppSide.Listen, mint); Looks.keep(context, AppSide.Watch, gold)
        Looks.same(context, true, AppSide.Watch); assertEquals(gold, Looks.of(context, AppSide.Listen)); assertEquals(Color(AccentPreset.Gold.ui), RiffAccent.ui)
        val sky = SideLook(AccentMode.Preset, AccentPreset.Sky); Looks.keep(context, AppSide.Listen, sky); assertEquals("One changes both", Color(AccentPreset.Sky.ui), WatchLook.accent)
        Looks.same(context, false, AppSide.Watch); assertEquals("This side stays", sky, Looks.of(context, AppSide.Watch)); assertEquals("The other has its own again", mint, Looks.of(context, AppSide.Listen))
    }
    @Test fun untintedListenGivesBothItsPink() {
        kept.edit().putString("accent", "gold").putBoolean("tint", false).commit(); Looks.show(context); assertEquals(RiffPink, RiffAccent.ui)
        Looks.same(context, true, AppSide.Listen); assertEquals(RiffPink, RiffAccent.ui); assertEquals(RiffPink, WatchLook.accent); assertEquals("The icon is as it was", AccentPreset.Gold, Appearance.choice(context).iconAccent)
    }
    @Test fun theIconFollowsASideOrNone() {
        Looks.keep(context, AppSide.Listen, mint); Looks.keep(context, AppSide.Watch, gold); fun icon() = Appearance.choice(context).iconAccent
        assertEquals(AccentPreset.Mint, icon()); Looks.iconFrom(context, IconFrom.Watch); assertEquals(AccentPreset.Gold, icon())
        Looks.iconOwn(context, AccentPreset.Lime); assertEquals(IconFrom.Own, Looks.iconFrom(context)); Looks.keep(context, AppSide.Listen, gold); assertEquals(AccentPreset.Lime, icon())
        AccentPreset.entries.forEach { assertTrue(it.key, launcherIcons.keys.any { key -> it.key in key }) }
    }
    @Test fun wordsCanBeReadOnEveryColourAndEveryColourOnBlack() {
        val colours = AccentPreset.entries.map { Color(it.ui) } + Color(WATCH_BLUE) + listOf(0xFF000000, 0xFF0000FF, 0xFFFFFF00, 0xFFFFFFFF, 0xFF7F7F7F).map { SideLook(AccentMode.Custom, custom = it).color }
        colours.forEach { assertTrue("$it on black", contrast(it, Color.Black) >= 3f); assertTrue("words on $it", contrast(inkOn(it), it) >= 3f) }
        assertEquals("White on blue, as before", Color.White, inkOn(Color(WATCH_BLUE))); assertEquals(Color.Black, inkOn(Color.White))
    }
    @Test fun watchsBlueLeavesTheChooserAsItIs() {
        tintFromBlue(Color(WATCH_BLUE)).forEachIndexed { i, v -> assertEquals(if (i % 4 == 0) 1f else 0f, v, .001f) }
        val red = tinted(Color(WATCH_BLUE), tintFromBlue(Color(0xFFE02F2F))); assertTrue(red.red > red.blue && red.red > red.green)
        val grey = tinted(Color(WATCH_BLUE), tintFromBlue(Color.White)); assertEquals(grey.red, grey.blue, .01f); assertEquals(grey.red, grey.green, .01f)
    }
    @Test fun aPictureColoursWatchOnlyWhenAskedTo() {
        Looks.onPicture(context, Color(0xFFFFC857)); assertEquals(Color(WATCH_BLUE), WatchLook.accent)
        Looks.keep(context, AppSide.Watch, SideLook(AccentMode.MatchArtwork, AccentPreset.Blue)); assertEquals(readableAppAccent(Color(0xFFFFC857)), WatchLook.accent)
    }
    @Test fun resettingWatchLeavesListen() { Looks.keep(context, AppSide.Listen, mint); Looks.same(context, true, AppSide.Listen); Looks.resetWatch(context); assertEquals(mint, Looks.of(context, AppSide.Listen)); assertEquals(SideLook.watchFirst, Looks.of(context, AppSide.Watch)) }
    @Test fun watchsCopyCarriesItsLook() {
        val choices = WatchChoices(context); Looks.keep(context, AppSide.Watch, gold); val copy = choices.written(); Looks.keep(context, AppSide.Watch, mint); assertTrue(choices.read(copy)); assertEquals(gold, Looks.of(context, AppSide.Watch))
        assertTrue(choices.read("""{"riff_watch_settings":1,"answers":{}}""")); assertEquals("A copy without one changes nothing", gold, Looks.of(context, AppSide.Watch))
    }
    @Test fun aCopyOfRiffsSettingsCarriesTheLooksAndWatch() {
        val travels = Edition.travels; assertEquals("No key twice", travels.size, travels.map { it.prefs to it.key }.toSet().size)
        fun spec(key: String) = travels.single { it.key == key }
        assertEquals("gold", spec("watch_accent").accept("gold")); assertNull(spec("watch_accent").accept("plaid")); assertNull(spec("same_look").accept("yes")); assertEquals(WATCH_BLUE, spec("watch_custom_color").accept(WATCH_BLUE)); assertNull(spec("watch_custom_color").accept(5))
        assertEquals(150, spec(WatchPick.Speed.key).accept(150)); assertNull(spec(WatchPick.Speed.key).accept(151)); assertEquals(true, spec(WatchSwitch.Saver.key).accept(true)); assertTrue(travels.none { it.key == WatchSwitch.SecondIcon.key })
    }
}
