package com.musicglass.personal

import android.media.AudioManager
import android.os.PowerManager
import java.lang.ref.WeakReference
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import android.app.ActivityManager
import com.musicglass.personal.watch.AppSide
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.cbrt
import kotlin.math.pow

/*
 * Feature 21 & Phase 3 (Riff+, owner 7–8 & 24 November): 16 accent colours, 2 special accents (Match artwork and
 * Custom, app-only), and 16 icon designs (7 styles + 9 tiles = 256 launcher aliases). The launcher icon, Android's
 * launch screen and Riff's startup logo always follow the chosen design and colour (or OKLab nearest preset for Custom).
 */

/** [ui]: the app's accent (readable on Riff's dark surfaces); [icon]: the launcher colour; [partner]: two-colour partner. */
internal enum class AccentPreset(val key: String, val ui: Long, val icon: Long, val partnerKey: String?, val partnerIcon: Long? = null) {
    Rose("rose", 0xFFFF5EAC, 0xFFF45B9A, "violet"),
    Violet("violet", 0xFFA98BFF, 0xFF8B6CF2, "rose"),
    Blue("blue", 0xFF64AEFF, 0xFF3E8EF0, "amber"),
    Teal("teal", 0xFF45D8C8, 0xFF22B8A8, "coral"),
    Green("green", 0xFF72DD82, 0xFF4CC060, "blue"),
    Amber("amber", 0xFFFFC457, 0xFFF2A93B, "violet"),
    Coral("coral", 0xFFFF8070, 0xFFF2664F, "teal"),
    Silver("silver", 0xFFCDD1DA, 0xFFB4B9C4, null, partnerIcon = 0xFF6E7380),
    Crimson("crimson", 0xFFFF787D, 0xFFE5484D, "amber"),
    Orange("orange", 0xFFFF9947, 0xFFF7801F, "blue"),
    Lime("lime", 0xFFB4E34F, 0xFF9BCB2E, "violet"),
    Mint("mint", 0xFF52E5B5, 0xFF2FCF9A, "rose"),
    Sky("sky", 0xFF5CC9F5, 0xFF2FB3E8, "orange"),
    Indigo("indigo", 0xFF8F9AFF, 0xFF5865F2, "mint"),
    Magenta("magenta", 0xFFF275E4, 0xFFD946C8, "sky"),
    Gold("gold", 0xFFE5BE55, 0xFFCFA43A, "indigo");

    /** The partner colour for two-colour designs (D, H, Duotone). */
    val partner: Long get() = partnerIcon ?: entries.first { it.key == partnerKey }.icon
    val label: Int get() = when (this) {
        Rose -> R.string.accent_rose; Violet -> R.string.accent_violet; Blue -> R.string.accent_blue; Teal -> R.string.accent_teal
        Green -> R.string.accent_green; Amber -> R.string.accent_amber; Coral -> R.string.accent_coral; Silver -> R.string.accent_silver
        Crimson -> R.string.accent_crimson; Orange -> R.string.accent_orange; Lime -> R.string.accent_lime; Mint -> R.string.accent_mint
        Sky -> R.string.accent_sky; Indigo -> R.string.accent_indigo; Magenta -> R.string.accent_magenta; Gold -> R.string.accent_gold
    }
    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Rose }
}

/** Special accent mode: fixed Preset, Match artwork (app-only), Custom colour wheel (app-only; icon uses OKLab nearest), or Watch's own blue, which is none of the sixteen. */
internal enum class AccentMode(val key: String) {
    Preset("preset"),
    MatchArtwork("artwork"),
    Custom("custom"),
    Watch("watch");

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Preset }
}

/** 16 launcher icon designs: 7 styles (A, C, D, E, F, H, I) and 9 tiles (Split..Ring). */
internal enum class IconStyle(val key: String, val label: Int) {
    A("a", R.string.icon_style_a),
    C("c", R.string.icon_style_c),
    D("d", R.string.icon_style_d),
    E("e", R.string.icon_style_e),
    F("f", R.string.icon_style_f),
    H("h", R.string.icon_style_h),
    I("i", R.string.icon_style_i),
    Split("split", R.string.icon_tile_split),
    Horizon("horizon", R.string.icon_tile_horizon),
    Deep("deep", R.string.icon_tile_deep),
    Pastel("pastel", R.string.icon_tile_pastel),
    Stripes("stripes", R.string.icon_tile_stripes),
    Dots("dots", R.string.icon_tile_dots),
    Duotone("duotone", R.string.icon_tile_duotone),
    Corner("corner", R.string.icon_tile_corner),
    Ring("ring", R.string.icon_tile_ring);

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: A }
}

/** One launcher icon: its alias (component class), its picture and its launch-screen theme. */
internal data class LauncherIcon(val alias: String, val mipmap: Int, val splashTheme: Int)

internal data class AppearanceChoice(
    val accent: AccentPreset = AccentPreset.Rose,
    val style: IconStyle = IconStyle.A,
    val tint: Boolean = true,
    val mode: AccentMode = AccentMode.Preset,
    val customColor: Long = AccentPreset.Rose.ui,
    /** The icon's colour where it does not follow Listen's ([Looks.iconFrom]). */
    val icon: AccentPreset? = null,
) {
    val look get() = SideLook(mode, accent, customColor)
    /** Launcher icon preset: the icon's own, or the one that goes with Listen's colour. */
    val iconAccent: AccentPreset get() = icon ?: look.icon
    val iconKey get() = "${style.key}_${iconAccent.key}"
    /** The app's static accent when tinting (MatchArtwork overrides dynamically when a cover loads). */
    val appAccent: Long get() = when {
        !tint -> AccentPreset.Rose.ui
        else -> look.color.toArgb().toLong() and 0xFFFFFFFFL
    }
    val tints get() = tint && (mode != AccentMode.Preset || accent != AccentPreset.Rose)
    fun startupLook(): StartupLook {
        val base = if (mode == AccentMode.Custom && icon == null) (customColor or 0xFF000000L) else iconAccent.icon
        val partner = iconAccent.partner
        val dark = 0xFF09090BL
        val light = 0xFFF5F4F8L
        val white = 0xFFFFFFFFL
        return when (style) {
            IconStyle.A -> StartupLook(base, style = StartupStyle.Classic, accent = base, glowSecondary = partner)
            IconStyle.C -> StartupLook(dark, tile = base, style = StartupStyle.Filled, accent = base, glowSecondary = partner)
            IconStyle.D -> StartupLook(base, partner = partner, style = StartupStyle.Crossed, accent = base, glowSecondary = partner)
            IconStyle.E -> StartupLook(base, style = StartupStyle.Outline, accent = base, glowSecondary = partner)
            IconStyle.F -> StartupLook(base, tile = light, style = StartupStyle.Light, accent = base, glowSecondary = partner)
            IconStyle.H -> StartupLook(base, partner = partner, style = StartupStyle.Duo, accent = base, glowSecondary = partner)
            IconStyle.I -> StartupLook(
                ribbons = blendStartupArgb(base, white, 0.42f),
                tile = blendStartupArgb(dark, base, 0.18f),
                style = StartupStyle.Ink,
                accent = base,
                glowSecondary = partner,
            )
            IconStyle.Split -> StartupLook(
                ribbons = dark,
                partner = blendStartupArgb(base, dark, 0.32f),
                tile = base,
                style = StartupStyle.Split,
                accent = base,
                glowSecondary = partner,
            )
            IconStyle.Horizon -> StartupLook(
                ribbons = light,
                partner = blendStartupArgb(dark, base, 0.14f),
                tile = base,
                style = StartupStyle.Horizon,
                accent = base,
                glowSecondary = partner,
            )
            IconStyle.Deep -> StartupLook(
                ribbons = blendStartupArgb(base, white, 0.28f),
                tile = blendStartupArgb(dark, base, 0.36f),
                style = StartupStyle.Deep,
                accent = base,
                glowSecondary = partner,
            )
            IconStyle.Pastel -> StartupLook(
                ribbons = dark,
                tile = blendStartupArgb(white, base, 0.30f),
                style = StartupStyle.Pastel,
                accent = base,
                glowSecondary = partner,
            )
            IconStyle.Stripes -> StartupLook(base, tile = dark, style = StartupStyle.Stripes, accent = base, glowSecondary = partner)
            IconStyle.Dots -> StartupLook(base, tile = dark, style = StartupStyle.Dots, accent = base, glowSecondary = partner)
            IconStyle.Duotone -> StartupLook(dark, partner = partner, tile = base, style = StartupStyle.Duotone, accent = base, glowSecondary = partner)
            IconStyle.Corner -> StartupLook(light, partner = base, tile = dark, style = StartupStyle.Corner, accent = base, glowSecondary = partner)
            IconStyle.Ring -> StartupLook(base, partner = base, tile = dark, style = StartupStyle.Ring, accent = base, glowSecondary = partner)
        }
    }
}

/** Converts sRGB ARGB [argb] to OKLab `(L, a, b)` per Bjorn Ottosson's specification. */
internal fun argbToOkLab(argb: Long): Triple<Double, Double, Double> {
    fun linear(c8: Int): Double {
        val v = (c8 and 0xFF) / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    val r = linear((argb shr 16).toInt())
    val g = linear((argb shr 8).toInt())
    val b = linear(argb.toInt())
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return Triple(
        0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
    )
}

/** Finds the closest of the 16 [AccentPreset] icon colours to [argb] by perceptual OKLab distance. */
internal fun nearestAccentPreset(argb: Long): AccentPreset {
    val (l1, a1, b1) = argbToOkLab(argb)
    return AccentPreset.entries.minBy { preset ->
        val (l2, a2, b2) = argbToOkLab(preset.icon)
        val dl = l1 - l2; val da = a1 - a2; val db = b1 - b2
        dl * dl + da * da + db * db
    }
}

/** Lifts a dark artwork or custom colour toward white until it reads at >= 4.5:1 on [Raised] (`#161616`). */
internal fun readableAppAccent(source: Color): Color {
    val minLum = 0.28f // >= 4.7:1 against Raised (#161616, L≈0.008) and >= 6.6:1 against Ink (#000000)
    var c = source.copy(alpha = 1f)
    if (c.luminance() >= minLum) return c
    var lo = 0f
    var hi = 1f
    repeat(12) {
        val mid = (lo + hi) * 0.5f
        val trial = Color(c.red + (1f - c.red) * mid, c.green + (1f - c.green) * mid, c.blue + (1f - c.blue) * mid, 1f)
        if (trial.luminance() < minLum) lo = mid else hi = mid
    }
    return Color(c.red + (1f - c.red) * hi, c.green + (1f - c.green) * hi, c.blue + (1f - c.blue) * hi, 1f)
}

internal object Appearance {
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(APPEARANCE_PREFS, Context.MODE_PRIVATE)
    @Volatile private var lastArtworkAccent: Color? = null

    /** Listen's look and the app's icon. With one look for both sides Listen always takes it, tinted or not. */
    fun choice(context: Context): AppearanceChoice = prefs(context).let {
        val look = Looks.of(context, AppSide.Listen)
        AppearanceChoice(
            accent = look.accent,
            style = IconStyle.of(it.getString("style", null)),
            tint = it.getBoolean("tint", true) || Looks.same(context),
            mode = look.mode,
            customColor = look.custom,
            icon = Looks.iconAccent(context),
        )
    }

    /** Applies the accent at once; the launcher icon and launch screen are switched by [applyLauncher] from an Activity. */
    fun save(context: Context, choice: AppearanceChoice) {
        prefs(context).edit().putString("style", choice.style.key).apply { if (!Looks.same(context)) putBoolean("tint", choice.tint) }.apply()
        Looks.keep(context, AppSide.Listen, choice.look)
    }

    /** Listen and the widgets take the colour that is kept. */
    fun show(context: Context) {
        val before = RiffAccent.ui
        paint(choice(context))
        if (RiffAccent.ui != before) { RiffWidgets.refresh(context); EncoreWidgets.refresh(context); SpeedDialWidgets.refresh(context) }
    }

    private fun paint(choice: AppearanceChoice) {
        RiffAccent.ui = if (choice.tint && choice.mode == AccentMode.MatchArtwork) lastArtworkAccent ?: Color(choice.accent.ui) else Color(choice.appAccent)
    }

    /** Phase 3: updates the app accent from the playing song's cover wash when Match artwork is active (app-only). */
    fun onArtworkColor(context: Context, washColor: Color) {
        val lifted = readableAppAccent(washColor)
        lastArtworkAccent = lifted
        val c = choice(context)
        if (c.tint && c.mode == AccentMode.MatchArtwork) {
            RiffAccent.ui = lifted
        }
    }

    /**
     * Enables the chosen launcher alias, then disables every other one (so there is never no icon), and sets Android's
     * launch screen for the next cold start. Also run at each start, which repairs a switch interrupted half way.
     */
    fun applyLauncher(activity: Activity, choice: AppearanceChoice = choice(activity)) {
        val pm = activity.packageManager
        val wanted = launcherIcons[choice.iconKey] ?: launcherIcons.getValue("a_rose")
        fun state(alias: String) = runCatching { pm.getComponentEnabledSetting(ComponentName(activity, alias)) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val default = launcherIcons.getValue("a_rose").alias
        fun enabled(alias: String) = when (state(alias)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == default
            else -> false
        }
        val changes = launcherIcons.values.map { it.alias }.mapNotNull { alias ->
            val on = alias == wanted.alias
            if (enabled(alias) == on) null else alias to on
        }.sortedByDescending { it.second }
        if (changes.isNotEmpty()) runCatching {
            if (Build.VERSION.SDK_INT >= 33) pm.setComponentEnabledSettings(changes.map { (alias, on) ->
                PackageManager.ComponentEnabledSetting(ComponentName(activity, alias),
                    if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) })
            else changes.forEach { (alias, on) -> pm.setComponentEnabledSetting(ComponentName(activity, alias),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }
        }
        val p = prefs(activity)
        val themeKey = choice.iconKey
        if (p.getString("launcher_applied_key", null) != themeKey) {
            p.edit().putString("launcher_applied_key", themeKey).apply()
        }
        // Android 11 has no SplashScreen API: its launch screen stays the app's own.
        if (android.os.Build.VERSION.SDK_INT >= 31 && p.getString("launch_screen", null) != themeKey) runCatching {
            activity.splashScreen.setSplashScreenTheme(wanted.splashTheme)
            p.edit().putString("launch_screen", themeKey).putBoolean("launch_screen_set", true).apply()
        }
    }

    fun onActivityCreate(activity: Activity) {
        paint(choice(activity)); Looks.load(activity)
        applyIcon(activity)
    }

    /** The icon and the launch screen of what is chosen, when they are not there already. */
    fun applyIcon(activity: Activity) { if (iconWaits(activity)) onceLeft(activity) }

    /** Skips the 256-alias PackageManager IPC scan on cold start once the current iconKey has already been applied. */
    private fun iconWaits(activity: Activity): Boolean { val p = prefs(activity); val key = choice(activity).iconKey
        return p.getString("launcher_applied_key", null) != key || (android.os.Build.VERSION.SDK_INT >= 31 && p.getString("launch_screen", null) != key) }

    /**
     * Android closes an app at once when the icon it was opened with goes, so the icons change places after Riff was left:
     * not for a picker or another page over it, whose answer would be lost, nor while the phone turns or its screen goes dark. What plays would end with
     * it, so it waits for that too.
     */
    private fun onceLeft(activity: Activity) {
        val life = (activity as? LifecycleOwner)?.lifecycle ?: return applyLauncher(activity)
        if (waiting?.get() === activity) return
        waiting = WeakReference(activity)
        life.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !activity.isChangingConfigurations && iconWaits(activity) && wasLeft(activity)) applyLauncher(activity)
        })
    }
    private var waiting: WeakReference<Activity>? = null

    private fun wasLeft(activity: Activity): Boolean {
        if (activity.getSystemService(AudioManager::class.java)?.isMusicActive == true) return false
        if (activity.isFinishing) return true
        if (activity.getSystemService(PowerManager::class.java)?.isInteractive == false) return false
        val top = runCatching { activity.getSystemService(ActivityManager::class.java).appTasks.firstOrNull { it.taskInfo?.taskId == activity.taskId }?.taskInfo?.topActivity }.getOrNull()
        return top == null || top == activity.componentName || top.className == activity.javaClass.name
    }

    fun widgetAccent(context: Context): Int? = choice(context).takeIf { it.tints }?.let { c ->
        if (c.mode == AccentMode.MatchArtwork) (lastArtworkAccent ?: Color(c.accent.ui)).toArgb()
        else c.appAccent.toInt()
    }
}
