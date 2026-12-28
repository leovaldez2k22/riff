package com.musicglass.personal

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild

/** Widgets over a home screen that blurs the wallpaper behind them: where it is done, that words stay readable, and what Samsung looks for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GlassWidgetsTest {
    @Test fun onlySamsungsOwnHomeScreenFromOneUi7On() {
        val home = { "com.sec.android.app.launcher" }
        assertTrue(GlassWidgets.blurs("samsung", 35, home)); assertTrue(GlassWidgets.blurs("Samsung", 36, home))
        assertFalse(GlassWidgets.blurs("samsung", 34, home)); assertFalse(GlassWidgets.blurs("Google", 36, home)); assertFalse("Another home screen does not blur", GlassWidgets.blurs("samsung", 36) { "com.example.home" }); assertFalse(GlassWidgets.blurs("samsung", 36) { null })
    }
    @Test fun wordsCanBeReadOverEveryColourAndEveryWallpaper() {
        val words = Color(0xF0F9F8FC); val steps = listOf(0, 51, 102, 153, 204, 255)
        for (r in steps) for (g in steps) for (b in steps) { val tone = WidgetGlass.tone(android.graphics.Color.rgb(r, g, b)); assertEquals(255, android.graphics.Color.alpha(tone))
            for (behind in listOf(Color.White, Color.Black, Color(0xFFFFE680), Color(0xFF3060A0))) { val ground = WidgetGlass.seen(tone, behind); val ratio = contrastRatio(words.compositeOver(ground), ground); assertTrue("$r $g $b over $behind: $ratio", ratio >= 4.5) } }
    }
    @Test fun watchsListsCanBeReadToo() {
        val alpha = Regex("android:color=\"#([0-9A-F]{8})\"").find(File("src/plus/res/drawable/watch_widget_glass.xml").readText())!!.groupValues[1].toLong(16)
        val ground = Color(alpha).compositeOver(Color.White); for (words in listOf(0xF0F9F8FC, 0xC8F9F8FC)) assertTrue(contrastRatio(Color(words).compositeOver(ground), ground) >= 4.5)
    }
    /** Samsung's home screen, as far as the app can tell. */
    private fun onSamsung(): Context { val context = ApplicationProvider.getApplicationContext<Context>(); ShadowBuild.setManufacturer("samsung")
        val home = ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "com.sec.android.app.launcher"; name = "Home"; applicationInfo = ApplicationInfo().apply { packageName = "com.sec.android.app.launcher" } } }
        @Suppress("DEPRECATION") shadowOf(context.packageManager).addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), home); return context }
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun onSamsungTheWallpaperIsSeenThroughEveryWidgetButRing() {
        val context = onSamsung(); val wallpaper = 0xFFFFFFFF.toInt(); val pictures = File("build/widget-glass").apply { mkdirs() }
        riffWidgetPresets.indices.forEach { preset -> val room = riffWidgetPresets[preset].usual; val (w, h) = widgetCover(preset, room)
            val cover = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF335577.toInt()) }
            val song = WidgetState("Fixture Song", "Fixture Artist", playing = true, available = true, liked = false, mediaId = "yt:aaaaaaaaaaa")
            val view = RiffWidgets.views(context, preset, 7, song, RiffWidgets.Look(cover, 0xFF884422.toInt()), room, WidgetProgress()).apply(context, FrameLayout(context))
            view.measure(View.MeasureSpec.makeMeasureSpec(room.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(room.height, View.MeasureSpec.EXACTLY)); view.layout(0, 0, room.width, room.height)
            assertEquals("Samsung's home screen looks for this one", android.R.id.background, view.id)
            val ground = view.findViewById<ImageView>(R.id.widget_ground); assertEquals("$preset", if (preset == WIDGET_RING) 255 else WidgetGlass.COVERS, ground.imageAlpha)
            val picture = Bitmap.createBitmap(room.width, room.height, Bitmap.Config.ARGB_8888); val canvas = Canvas(picture); canvas.drawColor(wallpaper); view.draw(canvas)
            File(pictures, "$preset.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    @Test fun aDarkToneStaysAsItIs() = assertEquals(0xFF202028.toInt(), WidgetGlass.tone(Color(0xFF202028).toArgb()))
    private fun attributes(file: File): Map<String, String> { val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement; return (0 until root.attributes.length).associate { root.attributes.item(it).run { nodeName to nodeValue } } }
    @Test fun theFullRiffsWidgetsAreThoseOfLiteWithWhatSamsungLooksFor() {
        val more = setOf("xmlns:app", "app:widgetStyle", "app:widgetSize")
        for (name in listOf("artwork", "compact", "dial", "encore", "large", "player", "wide")) { val full = attributes(File("src/plus/res/xml/widget_${name}_info.xml")); assertEquals(name, attributes(File("src/main/res/xml/widget_${name}_info.xml")), full - more); assertEquals(name, "colorful", full["app:widgetStyle"]) }
        for (name in listOf("new", "on")) assertTrue(name, more.all { it in attributes(File("src/plus/res/xml/watch_widget_$name.xml")) })
    }
}
