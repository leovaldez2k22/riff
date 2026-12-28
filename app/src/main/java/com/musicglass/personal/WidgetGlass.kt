package com.musicglass.personal

import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb

/**
 * 1.0: widgets on a home screen that blurs the wallpaper behind them itself (One UI 7 and newer). It does so where the
 * view with Android's own id for a background is neither solid nor clear; Riff only lets some of it through.
 */
internal object WidgetGlass {
    /** How much a widget's colour covers, of 255. */
    const val COVERS = 158
    /** As in drawable/widget_glass, which lies beneath the colour. */
    private val veil = Color(0x40101014)
    private val words = Color(0xF0F9F8FC)
    private const val READABLE = 4.5

    fun lay(views: RemoteViews) = views.setInt(android.R.id.background, "setBackgroundResource", R.drawable.widget_glass)
    /** What is seen where [tone] lies over a wallpaper that is [behind]. */
    fun seen(tone: Int, behind: Color): Color = Color(tone).copy(alpha = COVERS / 255f).compositeOver(veil.compositeOver(behind))
    /** [tone], darker where words on it could not be read over a white wallpaper. */
    fun tone(tone: Int): Int {
        var shade = Color(tone).copy(alpha = 1f)
        repeat(STEPS) { val ground = seen(shade.toArgb(), Color.White); if (contrastRatio(words.compositeOver(ground), ground) >= READABLE) return shade.toArgb(); shade = Color(shade.red * .94f, shade.green * .94f, shade.blue * .94f) }
        return shade.toArgb()
    }
    private const val STEPS = 60
}
