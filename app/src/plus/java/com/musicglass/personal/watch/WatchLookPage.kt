package com.musicglass.personal.watch

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.AccentGrid
import com.musicglass.personal.AccentMode
import com.musicglass.personal.Appearance
import com.musicglass.personal.CustomColorWheel
import com.musicglass.personal.DataSaverSettings
import com.musicglass.personal.EqualizerSettings
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.HapticStrength
import com.musicglass.personal.IconColour
import com.musicglass.personal.IconGrid
import com.musicglass.personal.LauncherIconPreview
import com.musicglass.personal.LocalAccessibilitySettings
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.Looks
import com.musicglass.personal.MotionPace
import com.musicglass.personal.PlusSoundSheetDialog
import com.musicglass.personal.R
import com.musicglass.personal.RiffAppearance
import com.musicglass.personal.SideLook
import com.musicglass.personal.SongQuality
import com.musicglass.personal.SwatchExtra
import com.musicglass.personal.Unfolds
import com.musicglass.personal.VisualEffects
import com.musicglass.personal.WATCH_BLUE
import com.musicglass.personal.activity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The rows of Watch's settings that are kept outside of them. [ask] opens their answers. */
@Composable internal fun MoreRow(which: WatchMore, model: WatchModel, modifier: Modifier, ask: (SetQuestion) -> Unit) {
    val context = LocalContext.current; val whole = LocalAccessibilitySettings.current; val tag = "watch_set:${which.key}"; val help = which.help?.let { string(it) }
    @Composable fun turn(on: Boolean, onChange: (Boolean) -> Unit) = SetTurn(string(which.label), help, on, true, tag, modifier, onChange)
    @Composable fun line(value: String, usable: Boolean = true, onOpen: () -> Unit) = SetLine(string(which.label), value, usable, tag, modifier, WatchLook.accent, help, onOpen)
    when (which) {
        WatchMore.Same -> { val same = Looks.same(context); SetTurn(string(which.label), string(if (same) R.string.look_same_help_on else R.string.look_same_help), same, true, tag, modifier) { Looks.same(context, it, AppSide.Watch); context.activity()?.let(Appearance::applyIcon) } }
        WatchMore.Accent -> AccentPart(modifier.testTag(tag))
        WatchMore.Icon -> IconPart(modifier.testTag(tag))
        WatchMore.Buzzes -> { val names = listOf(R.string.watch_off, R.string.haptic_light, R.string.haptic_normal, R.string.haptic_strong); val now = if (whole.hapticFeedback) whole.hapticStrength.ordinal + 1 else 0
            line(string(names[now])) { ask(SetQuestion(string(which.label), names.mapIndexed { i, name -> i to string(name) }, now) { if (it > 0) whole.updateHapticStrength(HapticStrength.entries[it - 1]); whole.updateHapticFeedback(it > 0); uiHaptic(HapticCue.Confirm) }) } }
        WatchMore.LessMotion -> turn(whole.reduceMotion, whole::updateReduceMotion)
        WatchMore.Calm -> turn(whole.motionPace == MotionPace.Calm) { whole.updateMotionPace(if (it) MotionPace.Calm else MotionPace.Quick) }
        WatchMore.Effects -> { val names = listOf(R.string.visual_effects_automatic, R.string.visual_effects_full, R.string.visual_effects_light)
            line(string(names[whole.visualEffects.ordinal])) { ask(SetQuestion(string(which.label), names.mapIndexed { i, name -> i to string(name) }, whole.visualEffects.ordinal) { whole.updateVisualEffects(VisualEffects.entries[it]) }) } }
        WatchMore.Contrast -> turn(whole.solidControls, whole::updateSolidControls)
        WatchMore.Folds -> turn(whole.collapseBottomBar, whole::updateCollapseBottomBar)
        WatchMore.SoundWifi, WatchMore.SoundMobile -> { val sound = remember(context) { DataSaverSettings(context) }; val metered = which == WatchMore.SoundMobile; val now = if (metered) sound.meteredQuality else sound.unmeteredQuality; val names = listOf(R.string.song_quality_high, R.string.song_quality_medium, R.string.song_quality_low)
            line(string(if (sound.enabled) R.string.watch_set_sound_saver else names[now.ordinal]), !sound.enabled) { ask(SetQuestion(string(which.label), names.mapIndexed { i, name -> i to string(name) }, now.ordinal) { sound.updateNetworkQuality(metered, SongQuality.entries[it]) }) } }
        WatchMore.Equalizer -> { val kept = remember(context) { EqualizerSettings.prefs(context) }; var on by remember { mutableStateOf(EqualizerSettings.read(kept).enabled) }; turn(on) { on = it; EqualizerSettings.write(kept, EqualizerSettings.read(kept).copy(enabled = it)) } }
        WatchMore.SoundEffects -> { var open by remember { mutableStateOf(false) }; line("") { open = true }; if (open) PlusSoundSheetDialog { open = false } }
        WatchMore.Watched -> WatchedPart(modifier.testTag(tag))
    }
}

/** Watch's colour: how it looks, the sixteen of Listen with Watch's blue before them, the picture of the video, and a wheel for any other. */
@Composable private fun AccentPart(modifier: Modifier) { val context = LocalContext.current; val look = Looks.of(context, AppSide.Watch); var tries by remember { mutableStateOf<Long?>(null) }
    fun keep(next: SideLook) { tries = null; if (next == look) return; uiHaptic(HapticCue.Selection); Looks.keep(context, AppSide.Watch, next); context.activity()?.let(Appearance::applyIcon) }
    Column(modifier.fillMaxWidth().padding(horizontal = SetLook.edge).padding(bottom = WatchLook.badgeEdge)) {
        Sample(when (look.mode) { AccentMode.Watch -> R.string.look_watch_blue; AccentMode.MatchArtwork -> R.string.look_video; AccentMode.Custom -> R.string.accent_mode_custom; AccentMode.Preset -> look.accent.label })
        AccentGrid(look.accent.takeIf { look.mode == AccentMode.Preset }, "watch_accent:", SetLook.small, ACROSS,
            first = listOf(SwatchExtra(R.string.look_watch_blue, SolidColor(Color(WATCH_BLUE)), look.mode == AccentMode.Watch, "watch_accent:watch") { keep(look.copy(mode = AccentMode.Watch)) }),
            last = listOf(SwatchExtra(R.string.look_video, VIDEO, look.mode == AccentMode.MatchArtwork, "watch_accent:video") { keep(look.copy(mode = AccentMode.MatchArtwork)) }, SwatchExtra(R.string.accent_mode_custom, WHEEL, look.mode == AccentMode.Custom, "watch_accent:custom") { keep(look.copy(mode = AccentMode.Custom)) })) { keep(look.copy(mode = AccentMode.Preset, accent = it)) }
        Unfolds(look.mode == AccentMode.MatchArtwork) { Text(string(R.string.look_video_help), color = WatchLook.dim, style = SetLook.small, modifier = Modifier.padding(top = WatchLook.gap)) }
        Unfolds(look.mode == AccentMode.Custom) { Box(Modifier.fillMaxWidth().padding(top = WatchLook.badgeEdge), contentAlignment = Alignment.Center) { CustomColorWheel(tries ?: look.custom, { keep(look.copy(mode = AccentMode.Custom, custom = it)) }, { tries = it; Looks.tries(it) }) } } } }
private const val ACROSS = 5
private val VIDEO = Brush.linearGradient(listOf(Color(0xFF274B3A), Color(0xFFE8A04C), Color(0xFF8E3B46)))
private val WHEEL = Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red))

/** Riff's wave, the colour's name and a line of a video, in what is chosen. */
@Composable private fun Sample(name: Int) { val ink by animateColorAsState(WatchLook.accent, GlassMotion.timed(GlassMotion.pressMs, LocalMotionPolicy.current), label = "sample")
    Row(Modifier.fillMaxWidth().padding(top = WatchLook.gap), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) { Icon(WatchSigns.Riff, null, tint = ink, modifier = Modifier.size(WatchLook.round))
        Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.gap)) { Text(string(name), color = White, style = SetLook.name, modifier = Modifier.testTag("watch_accent_name"))
            Canvas(Modifier.fillMaxWidth().height(WatchLook.seekDot * 2)) { val high = WatchLook.line.toPx(); val top = center.y - high / 2; drawRoundRect(Color.White.copy(alpha = .28f), Offset(0f, top), Size(size.width, high), CornerRadius(high)); drawRoundRect(ink, Offset(0f, top), Size(size.width * .62f, high), CornerRadius(high)); drawCircle(ink, WatchLook.seekDot.toPx(), Offset(size.width * .62f, center.y)) } } } }

/** The one icon of the app: whose colour it takes and which design it has. */
@Composable private fun IconPart(modifier: Modifier) { val context = LocalContext.current; Looks.revision; val now = Appearance.choice(context); fun apply(change: () -> Unit) { uiHaptic(HapticCue.Selection); change(); context.activity()?.let(Appearance::applyIcon) }
    Column(modifier.fillMaxWidth().padding(horizontal = SetLook.edge, vertical = WatchLook.badgeEdge)) {
        Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), verticalAlignment = Alignment.CenterVertically) { LauncherIconPreview(now.style, now.iconAccent, Modifier.size(RiffAppearance.liveIcon).testTag("watch_live_icon"))
            Column(Modifier.weight(1f)) { Text("${string(now.style.label)} · ${string(now.iconAccent.label)}", color = White, style = SetLook.name); Text(string(R.string.look_app_icon_help), color = WatchLook.dim, style = SetLook.small) } }
        IconColour(Looks.iconFrom(context), Looks.iconOwn(context), SetLook.small, ACROSS, { apply { Looks.iconFrom(context, it) } }, { apply { Looks.iconOwn(context, it) } })
        IconGrid(now.style, now.iconAccent, SetLook.small) { style -> apply { Appearance.save(context, now.copy(style = style)) } } } }

/** Today's time and the week's, a bar for each day; the bars grow in one after the other. */
@Composable private fun WatchedPart(modifier: Modifier) { val context = LocalContext.current; val motion = LocalMotionPolicy.current; val today = remember { LocalDate.now() }; val week = remember { WatchTime(context).week(today.toEpochDay()) }; val most = week.max().coerceAtLeast(1L)
    val told = "${string(R.string.watch_time_today)}, ${timeWords(week.last())}. ${string(R.string.watch_time_usual, timeWords(week.sum() / week.size))}"
    Column(modifier.fillMaxWidth().padding(horizontal = SetLook.edge, vertical = WatchLook.badgeEdge), Arrangement.spacedBy(WatchLook.dot)) {
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = told }) { Text(string(R.string.watch_time_watched), color = WatchLook.dim, style = SetLook.small); Text(timeWords(week.last()), color = White, style = SetLook.title); Text(string(R.string.watch_time_usual, timeWords(week.sum() / week.size)), color = WatchLook.dim, style = SetLook.small) }
        Row(Modifier.fillMaxWidth().padding(top = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) { week.forEachIndexed { i, ms -> val day = today.minusDays(6L - i); val last = i == week.lastIndex; val grown = remember { Animatable(if (motion.reduced) 1f else 0f) }; LaunchedEffect(Unit) { grown.animateTo(1f, GlassMotion.grown(i, motion)) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.dot), Alignment.CenterHorizontally) { val ink = if (last) WatchLook.accent else WatchLook.stack
                Canvas(Modifier.fillMaxWidth().height(WatchLook.standsDisc)) { val high = (size.height * ms / most * grown.value).coerceAtLeast(WatchLook.line.toPx()); drawRoundRect(ink, Offset(0f, size.height - high), Size(size.width, high), CornerRadius(minOf(WatchLook.dot.toPx(), high / 2))) }
                Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), color = if (last) White else WatchLook.dim, style = SetLook.small) } } }
        Text(string(R.string.watch_time_help), color = WatchLook.dim, style = SetLook.small) } }
