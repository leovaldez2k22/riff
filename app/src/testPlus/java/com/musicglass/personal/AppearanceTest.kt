package com.musicglass.personal

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Feature 21 & Phase 3 (Riff+, 16 colours + Match artwork/Custom + 16 designs = 256 aliases). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppearanceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @After fun reset() { context.getSharedPreferences(APPEARANCE_PREFS, Context.MODE_PRIVATE).edit().clear().commit(); RiffAccent.ui = RiffPink }

    private fun contrast(a: Color, b: Color): Double { val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending(); return (hi + .05) / (lo + .05) }

    @Test fun everyAccentReadsOnRiffsSurfacesAndUnderInkWords() {
        assertEquals(16, AccentPreset.entries.size)
        AccentPreset.entries.forEach { p ->
            val c = Color(p.ui)
            assertTrue("${p.key} on Ink", contrast(c, Ink) >= 4.5); assertTrue("${p.key} on Raised", contrast(c, Raised) >= 4.5)
            assertTrue("Ink words on a ${p.key} button", contrast(Ink, c) >= 4.5)
        }
        assertEquals("Rose is Riff's own pink", RiffPink, Color(AccentPreset.Rose.ui))
    }

    @Test fun theIconColoursAndPartnersAreTheConfirmedOnes() {
        AccentPreset.entries.forEach { p ->
            val id = context.resources.getIdentifier("launcher_tile_${p.key}", "color", context.packageName)
            assertEquals("Generated colour for ${p.key}", Color(p.icon).hashCode(), Color(context.getColor(id)).hashCode())
        }
        val partners = AccentPreset.entries.associate { it.key to it.partnerKey }
        assertEquals(mapOf(
            "rose" to "violet", "violet" to "rose", "blue" to "amber", "teal" to "coral",
            "green" to "blue", "amber" to "violet", "coral" to "teal", "silver" to null,
            "crimson" to "amber", "orange" to "blue", "lime" to "violet", "mint" to "rose",
            "sky" to "orange", "indigo" to "mint", "magenta" to "sky", "gold" to "indigo",
        ), partners)
        assertTrue("Silver's partner is a darker grey", Color(AccentPreset.Silver.partner).luminance() < Color(AccentPreset.Silver.icon).luminance())
    }

    @Test fun twoHundredFiftySixIconsEachWithAliasForegroundThemeAndManifestEntry() {
        assertEquals(16, IconStyle.entries.size)
        assertEquals(256, launcherIcons.size)
        assertEquals(256, launcherIcons.values.map { it.alias }.toSet().size)
        val manifest = File("src/plus/AndroidManifest.xml").readText()
        IconStyle.entries.forEach { s ->
            AccentPreset.entries.forEach { a ->
                val key = "${s.key}_${a.key}"
                val entry = launcherIcons[key]
                assertNotNull("Missing launcher icon $key", entry)
                assertTrue("Manifest missing ${entry!!.alias}", manifest.contains("android:name=\".${entry.alias.substringAfterLast('.')}\""))
                val fgId = context.resources.getIdentifier("ic_launcher_fg_$key", "drawable", context.packageName)
                assertTrue("Missing foreground drawable for $key", fgId != 0)
                assertTrue("Missing mipmap for $key", entry.mipmap != 0)
                assertTrue("Missing splash theme for $key", entry.splashTheme != 0)
            }
        }
        for (mono in listOf("a", "d", "h")) {
            val id = context.resources.getIdentifier("ic_launcher_mono_$mono", "drawable", context.packageName)
            assertTrue("Missing shared monochrome drawable ic_launcher_mono_$mono", id != 0)
        }
        assertEquals("Only A/Rose is on before a choice", 1, Regex("android:enabled=\"true\"").findAll(manifest.substringAfter("appearance aliases")).count())
    }

    @Test fun okLabNearestPresetMatchesEachPresetAndCustomColours() {
        AccentPreset.entries.forEach { preset ->
            assertEquals("Exact icon colour should map to itself", preset, nearestAccentPreset(preset.icon))
        }
        assertEquals(AccentPreset.Crimson, nearestAccentPreset(0xFFE03038))
        assertEquals(AccentPreset.Sky, nearestAccentPreset(0xFF35B8F0))
        assertEquals(AccentPreset.Lime, nearestAccentPreset(0xFFA0D028))
        assertEquals(AccentPreset.Indigo, nearestAccentPreset(0xFF5660EE))
        val customChoice = AppearanceChoice(accent = AccentPreset.Rose, style = IconStyle.Ring, mode = AccentMode.Custom, customColor = 0xFF35B8F0)
        assertEquals(AccentPreset.Sky, customChoice.iconAccent)
        assertEquals("ring_sky", customChoice.iconKey)
    }

    @Test fun matchArtworkUpdatesAppAccentOnlyWithReadableContrast() {
        Appearance.save(context, AppearanceChoice(accent = AccentPreset.Teal, style = IconStyle.H, tint = true, mode = AccentMode.MatchArtwork))
        Appearance.onArtworkColor(context, Color(0xFF1A2248)) // dark navy artwork wash
        assertTrue("Match artwork lifts dark wash to >= 4.5:1 on Raised", contrast(Pink, Raised) >= 4.5)
        assertTrue("Match artwork reads on Ink", contrast(Pink, Ink) >= 4.5)
        assertEquals("Launcher icon keeps chosen preset", "h_teal", Appearance.choice(context).iconKey)
    }

    @Test fun tintIsOnByDefaultAndRoseNeverTints() {
        val first = Appearance.choice(context)
        assertEquals(AppearanceChoice(AccentPreset.Rose, IconStyle.A, tint = true), first)
        assertFalse(first.tints); assertNull(Appearance.widgetAccent(context))
        Appearance.save(context, AppearanceChoice(AccentPreset.Teal, IconStyle.D, tint = true))
        assertEquals(Color(AccentPreset.Teal.ui), Pink); assertEquals(AccentPreset.Teal.ui.toInt(), Appearance.widgetAccent(context))
        Appearance.save(context, AppearanceChoice(AccentPreset.Teal, IconStyle.D, tint = false))
        assertEquals("Off: the app stays pink", RiffPink, Pink); assertNull("and so do the widgets", Appearance.widgetAccent(context))
        assertEquals(
            "The startup logo follows the icon either way",
            StartupLook(AccentPreset.Teal.icon, partner = AccentPreset.Coral.icon, style = StartupStyle.Crossed, accent = AccentPreset.Teal.icon, glowSecondary = AccentPreset.Coral.icon),
            Appearance.choice(context).startupLook(),
        )
        assertEquals(
            StartupLook(0xFF09090B, tile = AccentPreset.Amber.icon, style = StartupStyle.Filled, accent = AccentPreset.Amber.icon, glowSecondary = AccentPreset.Violet.icon),
            AppearanceChoice(AccentPreset.Amber, IconStyle.C).startupLook(),
        )
    }

    @Test fun everyIconStyleAndColorProducesDistinctStartupAnimationLook() {
        val looksByStyle = IconStyle.entries.map { style ->
            style to AppearanceChoice(accent = AccentPreset.Teal, style = style).startupLook()
        }
        assertEquals("Every icon style maps to its own StartupStyle", 16, looksByStyle.map { it.second.style }.toSet().size)
        looksByStyle.forEach { (style, look) ->
            assertEquals("Style ${style.key} carries chosen accent for glows", AccentPreset.Teal.icon, look.accent)
            assertEquals("Style ${style.key} carries partner for secondary glow", AccentPreset.Teal.partner, look.glowSecondary)
        }
        // Every accent preset updates the startup accent & glow colour.
        val presetAccents = AccentPreset.entries.map { preset ->
            AppearanceChoice(accent = preset, style = IconStyle.A).startupLook().accent
        }.toSet()
        assertEquals(16, presetAccents.size)
        // Custom colour mode preserves the exact custom colour on the startup waves & glows.
        val customLook = AppearanceChoice(
            accent = AccentPreset.Rose,
            style = IconStyle.Ring,
            mode = AccentMode.Custom,
            customColor = 0xFF18E299,
        ).startupLook()
        assertEquals(StartupStyle.Ring, customLook.style)
        assertEquals(0xFF18E299, customLook.accent)
        assertEquals(0xFF18E299, customLook.ribbons)
    }

    @Test fun switchingLeavesExactlyOneLauncherEntry() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val pm = context.packageManager
        fun on() = launcherIcons.values.filter { alias ->
            when (pm.getComponentEnabledSetting(ComponentName(context, alias.alias))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias.alias.endsWith("LauncherARose")
                else -> false
            }
        }.map { it.alias.substringAfterLast('.') }
        assertEquals(listOf("LauncherARose"), on())
        Appearance.applyLauncher(activity, AppearanceChoice(AccentPreset.Indigo, IconStyle.Duotone))
        assertEquals(listOf("LauncherDuotoneIndigo"), on())
        Appearance.applyLauncher(activity, AppearanceChoice(AccentPreset.Indigo, IconStyle.Duotone))
        assertEquals("Idempotent", listOf("LauncherDuotoneIndigo"), on())
        Appearance.applyLauncher(activity, AppearanceChoice())
        assertEquals(listOf("LauncherARose"), on())
    }

    @Test fun theIconChangesOnlyOnceRiffWasLeft() {
        val screen = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val pm = context.packageManager
        fun on(key: String) = pm.getComponentEnabledSetting(ComponentName(context, launcherIcons.getValue(key).alias)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val gold = AppearanceChoice(AccentPreset.Gold)
        Appearance.save(context, gold); val key = Appearance.choice(context).iconKey
        Appearance.applyIcon(screen.get())
        assertFalse("Android would close Riff under the finger", on(key))
        screen.pause()
        assertFalse(on(key))
        val sound = shadowOf(context.getSystemService(AudioManager::class.java)); sound.setIsMusicActive(true)
        screen.stop()
        assertFalse("The music would stop", on(key))
        sound.setIsMusicActive(false)
        screen.restart().start().resume(); assertEquals(Lifecycle.State.RESUMED, screen.get().lifecycle.currentState)
        screen.pause().stop(); assertEquals(Lifecycle.State.CREATED, screen.get().lifecycle.currentState)
        assertFalse(context.getSystemService(AudioManager::class.java).isMusicActive); assertFalse(screen.get().getSystemService(AudioManager::class.java).isMusicActive)
        assertTrue(on(key))
    }

    @Test fun riffClearsTheLaunchScreenOnlyWhenRiffPlusSetOne() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val prefs = context.getSharedPreferences(APPEARANCE_PREFS, Context.MODE_PRIVATE)
        clearPlusLaunchScreen(activity); assertFalse(prefs.getBoolean("launch_screen_set", false))
        prefs.edit().putBoolean("launch_screen_set", true).commit()
        clearPlusLaunchScreen(activity); assertFalse(prefs.getBoolean("launch_screen_set", true))
    }
}
