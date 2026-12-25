package com.musicglass.personal

import org.json.JSONObject
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.musicglass.personal.watch.AppSide
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Watch's own blue: its colour until another is chosen (owner, 24 December). */
internal const val WATCH_BLUE = 0xFF2F8FE0

/** The colour of one side of the app. Listen begins with rose, Watch with its blue. */
internal data class SideLook(val mode: AccentMode = AccentMode.Preset, val accent: AccentPreset = AccentPreset.Rose, val custom: Long = AccentPreset.Rose.ui) {
    val color: Color get() = when (mode) { AccentMode.Watch -> Color(WATCH_BLUE); AccentMode.Custom -> readableAppAccent(Color(custom)); else -> Color(accent.ui) }
    /** The icon that goes with it: there is one for each of the sixteen colours, so any other gets the nearest. */
    val icon: AccentPreset get() = when (mode) { AccentMode.Watch -> nearestAccentPreset(WATCH_BLUE); AccentMode.Custom -> nearestAccentPreset(custom); else -> accent }
    companion object { val watchFirst = SideLook(AccentMode.Watch, AccentPreset.Blue, WATCH_BLUE) }
}

/** Whose colour the app's one icon takes. */
internal enum class IconFrom(val key: String) { Listen("listen"), Watch("watch"), Own("own"); companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Listen } }

/**
 * The colours of Listen and Watch, each its own or one for both. Listen's lie where they always did, so whoever had chosen
 * one keeps it; Watch's and the shared one have keys of their own, and each side finds its own again when they part.
 */
internal object Looks {
    private var changed by mutableIntStateOf(0)
    /** Rises with every change, for pages that read a look while they are drawn. */
    val revision get() = changed
    /** What Watch is drawn in now. */
    var watch by mutableStateOf(Color(WATCH_BLUE)); private set
    /** The colour of the video's picture, for who wants Watch to follow it. */
    @Volatile private var picture: Color? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(APPEARANCE_PREFS, Context.MODE_PRIVATE)
    private fun before(side: AppSide?) = when (side) { AppSide.Listen -> ""; AppSide.Watch -> "watch_"; null -> "same_" }
    private fun read(context: Context, side: AppSide?): SideLook = prefs(context).let { kept -> val at = before(side); val first = if (side == AppSide.Watch) SideLook.watchFirst else SideLook()
        val mode = kept.getString("${at}mode", null); val accent = kept.getString("${at}accent", null)
        SideLook(if (mode == null) first.mode else AccentMode.of(mode), if (accent == null) first.accent else AccentPreset.of(accent), runCatching { kept.getLong("${at}custom_color", first.custom) }.getOrDefault(first.custom)) }
    private fun write(context: Context, side: AppSide?, look: SideLook) = before(side).let { at -> prefs(context).edit().putString("${at}mode", look.mode.key).putString("${at}accent", look.accent.key).putLong("${at}custom_color", look.custom).apply() }

    /** Whether both sides have one look. */
    fun same(context: Context): Boolean { changed; return prefs(context).getBoolean(SAME, false) }
    /** One look for both is the one of the side it is asked for on ([here]). Parted again, [here] stays as it looks and the other goes back to its own. */
    fun same(context: Context, on: Boolean, here: AppSide) { if (on == same(context)) return; val pink = here == AppSide.Listen && !prefs(context).getBoolean("tint", true)
        if (!on) { write(context, here, read(context, null)); if (pink) prefs(context).edit().putBoolean("tint", true).apply() }
        // Untinted, Listen looks pink whatever its icon is; then pink is what both get, and the icon keeps its colour.
        else if (pink) { if (iconFrom(context) == IconFrom.Listen) iconOwn(context, of(context, here).icon); write(context, null, SideLook()) } else write(context, null, of(context, here))
        prefs(context).edit().putBoolean(SAME, on).apply(); show(context) }
    /** What [side] looks like now. */
    fun of(context: Context, side: AppSide): SideLook { changed; return read(context, side.takeUnless { same(context) }) }
    fun keep(context: Context, side: AppSide, look: SideLook) { write(context, side.takeUnless { same(context) }, look); show(context) }
    /** Watch as it was at first; Listen stays as it looks. */
    fun resetWatch(context: Context) { same(context, false, AppSide.Listen); prefs(context).edit().remove("watch_mode").remove("watch_accent").remove("watch_custom_color").apply(); show(context) }

    fun iconFrom(context: Context): IconFrom { changed; return IconFrom.of(prefs(context).getString("icon_from", null)) }
    fun iconFrom(context: Context, from: IconFrom) { prefs(context).edit().putString("icon_from", from.key).apply(); changed++ }
    /** The icon's own colour begins with the one it has. */
    fun iconOwn(context: Context): AccentPreset { changed; return prefs(context).getString("icon_accent", null)?.let(AccentPreset::of) ?: of(context, AppSide.Listen).icon }
    fun iconOwn(context: Context, accent: AccentPreset) { prefs(context).edit().putString("icon_accent", accent.key).putString("icon_from", IconFrom.Own.key).apply(); changed++ }
    /** The icon's colour where it is not Listen's. */
    fun iconAccent(context: Context): AccentPreset? = when (iconFrom(context)) { IconFrom.Listen -> null; IconFrom.Watch -> of(context, AppSide.Watch).icon; IconFrom.Own -> iconOwn(context) }

    /** Both sides are drawn anew in what is kept. */
    fun show(context: Context) { load(context); Appearance.show(context) }
    fun load(context: Context) { changed++; watch = of(context, AppSide.Watch).let { look -> if (look.mode == AccentMode.MatchArtwork) picture ?: look.color else look.color } }
    /** While a finger is on the wheel Watch shows the colour under it, and keeps it only when it is let go. */
    fun tries(color: Long) { watch = readableAppAccent(Color(color)) }
    /** Another video plays, and its picture has [color]. */
    fun onPicture(context: Context, color: Color) { picture = readableAppAccent(color); load(context) }

    /** Watch's look for its own copy of its settings, and back from one. A copy without a look leaves it as it is. */
    fun written(context: Context): JSONObject = of(context, AppSide.Watch).let { JSONObject().put("mode", it.mode.key).put("accent", it.accent.key).put("custom", it.custom) }
    fun load(context: Context, look: JSONObject?) { val mode = word(modes)(look?.opt("mode")) ?: return; keep(context, AppSide.Watch, SideLook(AccentMode.of(mode), AccentPreset.of(look?.optString("accent")), color(look?.opt("custom")) ?: WATCH_BLUE)) }

    private const val SAME = "same_look"
    private val modes = AccentMode.entries.map { it.key }.toSet(); private val accents = AccentPreset.entries.map { it.key }.toSet(); private val styles = IconStyle.entries.map { it.key }.toSet()
    private fun word(among: Set<String>) = { v: Any? -> (v as? String)?.takeIf { it in among } }
    private val yes = { v: Any? -> v as? Boolean }; private val color = { v: Any? -> (v as? Number)?.toLong()?.takeIf { it in 0xFF000000..0xFFFFFFFF } }
    /** What a copy of Riff's settings carries of the looks. */
    val travels: List<SettingSpec> get() = listOf("", "watch_", "same_").flatMap { listOf(SettingSpec(APPEARANCE_PREFS, "${it}mode", word(modes)), SettingSpec(APPEARANCE_PREFS, "${it}accent", word(accents)), SettingSpec(APPEARANCE_PREFS, "${it}custom_color", color)) } +
        listOf(SettingSpec(APPEARANCE_PREFS, SAME, yes), SettingSpec(APPEARANCE_PREFS, "tint", yes), SettingSpec(APPEARANCE_PREFS, "style", word(styles)), SettingSpec(APPEARANCE_PREFS, "icon_accent", word(accents)), SettingSpec(APPEARANCE_PREFS, "icon_from", word(IconFrom.entries.map { it.key }.toSet())))
}

/** White or black, whichever can be read on [ground]; white wins while it can, as it did on Watch's blue. */
internal fun inkOn(ground: Color): Color = if (1.05f / (ground.luminance() + .05f) >= 3f) Color.White else Color.Black

/**
 * Turns a picture made in Watch's blue into [accent], as a matrix for the graphics chip, column by column: the colours go
 * round by as much as the two are apart, and pale as far as [accent] is paler. Watch's blue leaves everything as it is.
 */
internal fun tintFromBlue(accent: Color): FloatArray {
    val from = FloatArray(3); val to = FloatArray(3); android.graphics.Color.colorToHSV(WATCH_BLUE.toInt(), from); android.graphics.Color.colorToHSV(accent.toArgb(), to)
    val turn = Math.toRadians((to[0] - from[0]).toDouble()); val c = cos(turn).toFloat(); val s = sin(turn).toFloat() / sqrt(3f); val rest = (1 - c) / 3; val full = (to[1] / from[1]).coerceIn(0f, 1f); val grey = (1 - full) / 3
    fun at(row: Int, column: Int) = full * when ((row - column + 3) % 3) { 0 -> c + rest; 1 -> rest + s; else -> rest - s } + grey
    return FloatArray(9) { at(it % 3, it / 3) }
}
/** [color] through a matrix of [tintFromBlue]. */
internal fun tinted(color: Color, by: FloatArray): Color {
    fun one(row: Int) = (by[row] * color.red + by[row + 3] * color.green + by[row + 6] * color.blue).coerceIn(0f, 1f)
    return Color(one(0), one(1), one(2), color.alpha)
}
