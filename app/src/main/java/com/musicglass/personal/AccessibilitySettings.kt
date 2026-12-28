package com.musicglass.personal

import android.content.Context
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Persistent glass and accessibility preferences. */
internal class AccessibilitySettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "accessibility_display", Context.MODE_PRIVATE)

    var hapticFeedback by mutableStateOf(prefs.getBoolean("haptic_feedback",true))
        private set
    fun updateHapticFeedback(enabled:Boolean) {hapticFeedback=enabled;prefs.edit().putBoolean("haptic_feedback",enabled).apply()}
    var hapticStrength by mutableStateOf(hapticStrengthFrom(prefs.getString("haptic_strength",null)))
        private set
    fun updateHapticStrength(value:HapticStrength) {hapticStrength=value;prefs.edit().putString("haptic_strength",value.key).apply()}

    var solidControls by mutableStateOf(
        runCatching { prefs.getBoolean("solid_controls", false) }.getOrDefault(false))
        private set
    var reduceMotion by mutableStateOf(
        runCatching { prefs.getBoolean("reduce_motion", false) }.getOrDefault(false))
        private set

    /** 1.0: full or light effects; Automatic is light on a modest phone. */
    var visualEffects by mutableStateOf(visualEffectsFrom(prefs.getString("visual_effects", null)))
        private set
    fun updateVisualEffects(value: VisualEffects) { visualEffects = value; prefs.edit().putString("visual_effects", value.key).apply() }
    private val modest = DeviceClass.modest(context.applicationContext)
    /** Frosted glass in place of bending glass, still backgrounds and no blurred lyrics; colours, shapes and layout stay. */
    val lightEffects: Boolean get() = visualEffects == VisualEffects.Light || (visualEffects == VisualEffects.Automatic && modest)

    /** Feature 5: blur the lyric lines not being sung. */
    var lyricsBlur by mutableStateOf(prefs.getBoolean("lyrics_blur", true))
        private set
    fun updateLyricsBlur(enabled: Boolean) { lyricsBlur = enabled; prefs.edit().putBoolean("lyrics_blur", enabled).apply() }

    /** Feature 34.4: the current lyric line above the player's seek bar. */
    var playerLyricLine by mutableStateOf(prefs.getBoolean("player_lyric_line", true))
        private set
    fun updatePlayerLyricLine(enabled: Boolean) { playerLyricLine = enabled; prefs.edit().putBoolean("player_lyric_line", enabled).apply() }

    /** Features 16 and 34.3: the format line over the player's art. */
    var playerStats by mutableStateOf(prefs.getBoolean("player_stats", false))
        private set
    fun updatePlayerStats(enabled: Boolean) { playerStats = enabled; prefs.edit().putBoolean("player_stats", enabled).apply() }

    /** Feature 25: lyrics in their own script, in Latin letters, or both. */
    var lyricsRoman by mutableStateOf(lyricsRomanModeFrom(prefs.getString("lyrics_roman", null)))
        private set
    fun updateLyricsRoman(mode: LyricsRomanMode) { lyricsRoman = mode; prefs.edit().putString("lyrics_roman", mode.key).apply() }

    /** Feature 1: a translation under each line, when the lyrics have one. Off until asked for. */
    var lyricsTranslation by mutableStateOf(prefs.getBoolean("lyrics_translation", false))
        private set
    fun updateLyricsTranslation(enabled: Boolean) { lyricsTranslation = enabled; prefs.edit().putBoolean("lyrics_translation", enabled).apply() }

    var motionPace by mutableStateOf(motionPaceFrom(prefs.getString("motion_pace", null)))
        private set
    fun updateMotionPace(pace: MotionPace) { motionPace = pace; prefs.edit().putString("motion_pace", pace.key).apply() }

    var frostedGlass by mutableStateOf(prefs.getBoolean("frosted_glass",FROSTED_GLASS_DEFAULT))
        private set
    var glassIntensity by mutableStateOf(prefs.getFloat("glass_intensity",GLASS_INTENSITY_DEFAULT).coerceIn(0f,1.5f))
        private set
    var frostedIntensity by mutableStateOf(prefs.getFloat("frosted_intensity",FROSTED_INTENSITY_DEFAULT).coerceIn(0f,1.5f))
        private set
    /** Hybrid animated artwork: smooth on-device Living Backdrop (default on, zero network). */
    var livingBackdrop by mutableStateOf(prefs.getBoolean("living_backdrop", LIVING_BACKDROP_DEFAULT))
        private set
    /** Hybrid animated artwork: official animated covers from Apple Music & TIDAL (default on). */
    var animatedCovers by mutableStateOf(prefs.getBoolean("animated_covers", true))
        private set
    /** Restricts uncached animated cover lookups & streaming to unmetered Wi-Fi (default off). */
    var animatedCoversWifiOnly by mutableStateOf(prefs.getBoolean("animated_covers_wifi_only", false))
        private set
    /** Collapses the bottom navigation bar and docks the mini player inline on scroll down (default on). */
    var collapseBottomBar by mutableStateOf(prefs.getBoolean("collapse_bottom_bar", COLLAPSE_BOTTOM_BAR_DEFAULT))
        private set
    fun updateLivingBackdrop(enabled: Boolean) { livingBackdrop = enabled; prefs.edit().putBoolean("living_backdrop", enabled).apply() }
    fun updateAnimatedCovers(enabled: Boolean) { animatedCovers = enabled; prefs.edit().putBoolean("animated_covers", enabled).apply() }
    fun updateAnimatedCoversWifiOnly(enabled: Boolean) { animatedCoversWifiOnly = enabled; prefs.edit().putBoolean("animated_covers_wifi_only", enabled).apply() }
    fun updateCollapseBottomBar(enabled: Boolean) { collapseBottomBar = enabled; prefs.edit().putBoolean("collapse_bottom_bar", enabled).apply() }
    fun updateFrostedIntensity(value:Float) {frostedIntensity=value.coerceIn(0f,1.5f);prefs.edit().putFloat("frosted_intensity",frostedIntensity).apply()}
    fun updateFrostedGlass(enabled:Boolean) {frostedGlass=enabled;prefs.edit().putBoolean("frosted_glass",enabled).apply()}
    fun updateGlassIntensity(value:Float) {glassIntensity=value.coerceIn(0f,1.5f);prefs.edit().putFloat("glass_intensity",glassIntensity).apply()}
    /** M2: the page background; the gradient chosen last comes back when Gradient is picked again. */
    var background by mutableStateOf(ShellBackground.of(prefs.getString("shell_background",null)).also { BlackPages.on = it == ShellBackground.Black })
        private set
    var lastGradient by mutableStateOf(ShellBackground.of(prefs.getString("last_gradient",null)).takeIf{it.gradient}?:ShellBackground.Nightshade)
        private set
    fun updateBackground(value:ShellBackground) {
        background=value; BlackPages.on = value == ShellBackground.Black
        if(value.gradient) lastGradient=value
        prefs.edit().putString("shell_background",value.key).apply { if(value.gradient) putString("last_gradient",value.key) }.apply()
    }

    /** Reads the stored values again, after an import wrote them. */
    fun reload() {
        hapticFeedback = prefs.getBoolean("haptic_feedback", true)
        hapticStrength = hapticStrengthFrom(prefs.getString("haptic_strength", null))
        solidControls = runCatching { prefs.getBoolean("solid_controls", false) }.getOrDefault(false)
        reduceMotion = runCatching { prefs.getBoolean("reduce_motion", false) }.getOrDefault(false)
        motionPace = motionPaceFrom(prefs.getString("motion_pace", null))
        visualEffects = visualEffectsFrom(prefs.getString("visual_effects", null))
        lyricsBlur = prefs.getBoolean("lyrics_blur", true)
        playerLyricLine = prefs.getBoolean("player_lyric_line", true)
        playerStats = prefs.getBoolean("player_stats", false)
        lyricsRoman = lyricsRomanModeFrom(prefs.getString("lyrics_roman", null))
        lyricsTranslation = prefs.getBoolean("lyrics_translation", false)
        frostedGlass = prefs.getBoolean("frosted_glass", FROSTED_GLASS_DEFAULT)
        glassIntensity = prefs.getFloat("glass_intensity", GLASS_INTENSITY_DEFAULT).coerceIn(0f, 1.5f)
        frostedIntensity = prefs.getFloat("frosted_intensity", FROSTED_INTENSITY_DEFAULT).coerceIn(0f, 1.5f)
        livingBackdrop = prefs.getBoolean("living_backdrop", LIVING_BACKDROP_DEFAULT)
        animatedCovers = prefs.getBoolean("animated_covers", true)
        animatedCoversWifiOnly = prefs.getBoolean("animated_covers_wifi_only", false)
        collapseBottomBar = prefs.getBoolean("collapse_bottom_bar", COLLAPSE_BOTTOM_BAR_DEFAULT)
        background = ShellBackground.of(prefs.getString("shell_background", null)); BlackPages.on = background == ShellBackground.Black
        lastGradient = ShellBackground.of(prefs.getString("last_gradient", null)).takeIf { it.gradient } ?: ShellBackground.Nightshade
    }

    fun updateSolidControls(enabled: Boolean) {
        solidControls = enabled
        prefs.edit().putBoolean("solid_controls", enabled).apply()
    }

    fun updateReduceMotion(enabled: Boolean) {
        reduceMotion = enabled
        prefs.edit().putBoolean("reduce_motion", enabled).apply()
    }
}

internal val LocalAccessibilitySettings = compositionLocalOf<AccessibilitySettings> {
    error("Accessibility settings were not provided")
}

/**
 * Q18-049, owner's decision 20 Oct 2026: liquid glass is meant to show what is beneath it, so frosted glass is the
 * default (it blurs the words under the bars) and its frost bends at the rim like liquid glass, at 20 % so the bend
 * shows through the blur. A choice the owner made in Settings is kept; only a phone where it was never set takes these.
 * Owner, 31 Oct 2026: the glass at 125 % and the frost at 25 % by default; owner, 10 Nov 2026: glass 150 %, frost 10 %.
 */
internal const val FROSTED_GLASS_DEFAULT = true
internal const val FROSTED_INTENSITY_DEFAULT = .10f
internal const val GLASS_INTENSITY_DEFAULT = 1.5f
/** Owner, 6 Dec 2026: the Living player background is on unless the user turns it off (zero network). */
internal const val LIVING_BACKDROP_DEFAULT = true
/** Owner, 14 Dec 2026: scroll-driven mini-player dock & bottom-bar collapse is enabled by default. */
internal const val COLLAPSE_BOTTOM_BAR_DEFAULT = true
