package com.musicglass.personal.watch

import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.musicglass.personal.PictureLook

/*
 * What changes many settings at once: simple mode, kids mode and saving the battery. Each only answers for the settings
 * while it is on; what the user chose for them stays written down and counts again afterwards.
 */
private val SIMPLE = mapOf(WatchSwitch.ShowShorts to false, WatchSwitch.Ends to false, WatchSwitch.TalkMarks to false, WatchSwitch.WordsTap to false, WatchSwitch.Facts to false, WatchSwitch.ChatReactions to false, WatchSwitch.Glow to false)
/** Nothing a child watches changes the account, its history or what YouTube proposes. */
private val KIDS = mapOf(WatchSwitch.ShowShorts to false, WatchSwitch.Autoplay to false, WatchSwitch.Ends to false, WatchSwitch.Comments to false, WatchSwitch.TalkMarks to false, WatchSwitch.WordsTap to false, WatchSwitch.Private to true, WatchSwitch.News to false, WatchSwitch.Facts to false, WatchSwitch.PartsTold to false)
/** What a mode says of [which]; null leaves it to the user. */
internal fun saidByMode(which: WatchSwitch, kids: Boolean, simple: Boolean): Boolean? = (if (kids) KIDS[which] else null) ?: if (simple) SIMPLE[which] else null

/** Everything in Watch a step larger, its controls as well as its words: what is drawn is told of a denser screen. */
internal fun sized(density: Density, percent: Int): Density = if (percent == 100) density else Density(density.density * percent / 100f, density.fontScale)
@Composable internal fun WatchSized(content: @Composable () -> Unit) { val percent = LocalWatchChoices.current?.size ?: 100
    if (percent == 100) content() else CompositionLocalProvider(LocalDensity provides sized(LocalDensity.current, percent), content = content) }

// ---- Colours
/** The kinds of parts in colours that stay apart for who mixes up red and green, or blue and yellow. After Okabe and Ito. */
private val APART = listOf(0xFF009E73, 0xFFF0E442, 0xFFCC79A7, 0xFFD55E00, 0xFF56B4E9, 0xFF0072B2, 0xFFB8D8F0, 0xFF8A6FD1, 0xFFE69F00, 0xFFFFFFFF).map { Color(it) }
internal object PartColours { /** Read by whatever draws a part; set as the settings change. */ var apart by mutableStateOf(false) }
internal val PartKind.shade: Color get() = if (PartColours.apart) APART[ordinal] else color

/**
 * The picture itself for who does not see all colours: what is lost between two of them is moved to where it is seen.
 * [kind]: 1 weak in red, 2 weak in green, 3 weak in blue. As a 4 by 5 matrix, for the picture's own colours are drawn with one.
 */
internal fun sightMatrix(kind: Int): FloatArray? { val seen = when (kind) {
        1 -> floatArrayOf(.152f, 1.053f, -.205f, .115f, .786f, .099f, -.004f, -.048f, 1.052f)
        2 -> floatArrayOf(.367f, .861f, -.228f, .280f, .673f, .047f, -.012f, .043f, .969f)
        3 -> floatArrayOf(1.256f, -.077f, -.179f, -.078f, .931f, .148f, .005f, .691f, .304f)
        else -> return null }
    // How the lost part of each colour is given to the others.
    val give = if (kind == 3) floatArrayOf(1f, 0f, .7f, 0f, 1f, .7f, 0f, 0f, 0f) else floatArrayOf(0f, 0f, 0f, .7f, 1f, 0f, .7f, 0f, 1f)
    val lost = FloatArray(9) { (if (it % 4 == 0) 1f else 0f) - seen[it] }
    return FloatArray(20) { at -> val row = at / 5; val column = at % 5; if (row == 3) (if (column == 3) 1f else 0f) else if (column > 2) 0f else (if (row == column) 1f else 0f) + (0..2).sumOf { (give[row * 3 + it] * lost[it * 3 + column]).toDouble() }.toFloat() } }
/** [first] and then [then], each a 4 by 5 matrix. */
internal fun chained(first: FloatArray?, then: FloatArray?): FloatArray? = if (first == null || then == null) first ?: then else FloatArray(20) { at -> val row = at / 5; val column = at % 5
    (0..3).sumOf { (then[row * 5 + it] * first[it * 5 + column]).toDouble() }.toFloat() + if (column == 4) then[row * 5 + 4] else 0f }

// ---- The battery
/** Whether this video is to be played sparingly. [mode]: 0 never, 1 when little is left, 2 long videos as well, 3 always. */
internal fun sparesBattery(mode: Int, seconds: Int, live: Boolean, percent: Int, charging: Boolean, saver: Boolean): Boolean = !charging && when (mode) { 0 -> false; 1 -> saver || percent in 0..LITTLE; 2 -> saver || percent in 0..LITTLE || live || seconds >= LONG; else -> true }
internal const val LITTLE = 20; private const val LONG = 20 * 60
/** Lines a picture has at the most while the battery is spared: fewer still when it is nearly empty. */
internal fun sparedLines(percent: Int): Int = if (percent in 0..LITTLE) 480 else 720
internal data class Battery(val percent: Int, val charging: Boolean, val saver: Boolean)
internal fun batteryNow(context: Context): Battery { val battery = context.getSystemService(BatteryManager::class.java); val power = context.getSystemService(PowerManager::class.java)
    return Battery(battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: 100, battery?.isCharging == true, power?.isPowerSaveMode == true) }
/** Whether the video that plays now is spared for; what costs most beside the picture looks here. */
internal object Sparing { var on by mutableStateOf(false) }
/** The lines for [video] when the battery is to be spared, else null. */
internal fun WatchChoices.sparedLines(context: Context, video: WatchVideo?): Int? { val mode = pick(WatchPick.Battery); if (mode == 0 || video == null) return null
    val now = batteryNow(context); return if (sparesBattery(mode, video.seconds, video.live, now.percent, now.charging, now.saver)) sparedLines(now.percent) else null }
/** [look] as it is chosen for a video, for eyes of [kind]. */
internal fun seenBy(look: PictureLook?, kind: Int): PictureLook? { val eyes = sightMatrix(kind) ?: return look; return PictureLook(look?.mirrored == true, look?.quarters ?: 0, chained(look?.colours, eyes)) }
