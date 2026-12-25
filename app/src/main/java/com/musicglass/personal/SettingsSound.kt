package com.musicglass.personal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.MotionPhotosAuto
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.ShuffleOn
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Time for the settings' little moving pictures, a frame at a time while shown; still under reduced motion. */
@Composable internal fun rememberLoopClock(): () -> Long {
    val motion = LocalMotionPolicy.current
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(motion.reduced) { if (!motion.reduced) while (true) withFrameMillis { now = it } }
    return { now }
}

/** Sound: what shapes the audio itself — equalizer, normalize volume, and the booster dial (Phase S, 0.40.0). */
@Composable internal fun SoundSection(model: ShellModel, bottom: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val audio = remember(context) { AudioBoostSettings(context) }
    var boostLevel by remember(audio) { mutableFloatStateOf(audio.percent.toFloat()) }
    SettingsPage(model, bottom, string(R.string.settings_sound)) {
        bentoRows(
            {
                BentoBeside(
                    tall = { m -> BoostTile(audio, boostLevel, m) },
                    top = { m -> Edition.EqualizerEntry(model, m) },
                    bottom = { m -> BentoToggle(string(R.string.normalize_volume), audio.normalize, audio::updateNormalize,
                        Icons.Rounded.Compress, "settings_normalize_volume", m) })
            },
            {
                AnimatedVisibility(audio.enabled, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    BentoSlider(string(R.string.boost_level), "${boostLevel.toInt()}%", Icons.AutoMirrored.Rounded.VolumeUp) {
                        CapsuleSlider(boostLevel, { boostLevel = it }, valueRange = 100f..300f,
                            onValueChangeFinished = { audio.updatePercent(boostLevel.toInt()) },
                            haptics = SliderHaptics.Boost, label = string(R.string.boost_level), spokenValue = quantity(R.plurals.n_percent, boostLevel.toInt()),
                            modifier = Modifier.fillMaxWidth().testTag("settings_boost_level"))
                    }
                }
            },
            { Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) { Edition.SoundExtras() } })
    }
}

/** Playback: how songs follow each other — blend/Automix, analyse ahead, silence skipping, and pause on mute (Phase S). */
@Composable internal fun PlaybackSection(model: ShellModel, bottom: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val audio = remember(context) { AudioBoostSettings(context) }
    val crossfade = remember(context) { CrossfadeSettings.get(context) }
    var length by remember(crossfade) { mutableFloatStateOf(crossfade.seconds.toFloat()) }
    SettingsPage(model, bottom, string(R.string.settings_playback)) {
        bentoRows(
            { BlendTile(crossfade, length, { length = it }) },
            {
                // Automix plan 2.7: for the smart blends, which read each song's end and start.
                AnimatedVisibility(crossfade.enabled && crossfade.mode != BlendMode.Crossfade, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    BentoToggle(string(R.string.analyse_ahead), crossfade.analyseAhead, crossfade::updateAnalyseAhead,
                        Icons.Rounded.Downloading, "settings_analyse_ahead")
                }
            },
            {
                BentoPair(
                    { m -> BentoToggle(string(R.string.skip_end_silence), audio.skipEndSilence, audio::updateSkipEndSilence,
                        Icons.Rounded.SkipNext, "settings_skip_end_silence", m) },
                    { m -> BentoToggle(string(R.string.skip_all_silence), audio.skipAllSilence, audio::updateSkipAllSilence,
                        Icons.Rounded.ContentCut, "settings_skip_all_silence", m) })
            },
            {
                BentoToggle(string(R.string.pause_on_mute), audio.pauseOnMute, audio::updatePauseOnMute,
                    Icons.AutoMirrored.Rounded.VolumeOff, "settings_pause_on_mute", Modifier.fillMaxWidth())
            },
            { Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) { Edition.PlaybackExtras() } })
    }
}

/** Devices: Wi-Fi sync with paired laptops (when shown), touch remote card, and Resume on Bluetooth (Phase S). */
@Composable internal fun DevicesSection(model: ShellModel, bottom: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val audio = remember(context) { AudioBoostSettings(context) }
    val store = remember(context) { WifiSyncStore.get(context) }
    val link = wifiSyncLink
    val connected = link?.connected
    SettingsPage(model, bottom, string(R.string.settings_devices)) {
        bentoRows(
            {
                if (wifiSyncShown) {
                    val laptops = remember(connected) { store.laptops() }
                    val value = when {
                        connected != null -> string(R.string.summary_device_linked, connected.name)
                        laptops.isNotEmpty() -> string(R.string.summary_devices_paired, laptops.size)
                        else -> string(R.string.wifi_sync_none_paired)
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSettings.tileGap)) {
                        BentoLink(string(R.string.wifi_sync), Icons.Rounded.Lan, "settings_wifi_sync", Modifier.fillMaxWidth(),
                            value = value, tint = Sky) { model.push(Route.Settings(SettingsSection.WifiSync)) }
                        if (connected != null && (link.handler.laptopPlaying != null || link.remoteQueue.acceptedOnce)) {
                            LaptopNowPlayingCard(connected, link.handler.laptopPlaying, link.remoteQueue.acceptedOnce,
                                link::remote) { model.push(Route.Settings(SettingsSection.WifiSyncRemote)) }
                        }
                    }
                }
            },
            {
                BentoToggle(string(R.string.bluetooth_resume), audio.bluetoothResume, audio::updateBluetoothResume,
                    Icons.Rounded.Bluetooth, "settings_bluetooth_resume", Modifier.fillMaxWidth())
            })
    }
}

/**
 * Between songs: the crossfade switch, a drawing of the two songs' levels across the blend that changes with the
 * choice, the Crossfade / Smart / Automix control (the tab bar's pill), and the length, for the plain crossfade only.
 */
@Composable private fun BlendTile(crossfade: CrossfadeSettings, length: Float, onLength: (Float) -> Unit) {
    val motion = LocalMotionPolicy.current
    val modes = Edition.blendModes
    val clock = rememberLoopClock()
    // The drawing eases between the shapes as the choice changes.
    val curve by animateFloatAsState(if (crossfade.mode == BlendMode.Crossfade) 0f else 1f, GlassMotion.settle(motion), label = "blend curve")
    val beats by animateFloatAsState(if (crossfade.mode == BlendMode.Automix) 1f else 0f, GlassMotion.settle(motion), label = "blend beats")
    val span by animateFloatAsState(if (crossfade.mode == BlendMode.Crossfade) (length / 12f).coerceIn(.15f, 1f) else .6f,
        GlassMotion.settle(motion), label = "blend span")
    val on by animateFloatAsState(if (crossfade.enabled) 1f else .35f, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "blend on")
    BentoTile(Modifier.fillMaxWidth(), lit = crossfade.enabled, tint = Lavender) {
        Row(Modifier.fillMaxWidth().toggleable(crossfade.enabled, role = Role.Switch, onValueChange = hapticToggle(crossfade::updateEnabled))
            .testTag("settings_crossfade"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
            SettingIcon(Icons.Rounded.ShuffleOn, crossfade.enabled, tint = Lavender)
            Column(Modifier.weight(1f)) {
                BentoTitle(string(R.string.blend_between_songs))
            }
            GlassSwitch(crossfade.enabled, onCheckedChange = crossfade::updateEnabled)
        }
        Canvas(Modifier.fillMaxWidth().height(RiffSettings.wave).padding(vertical = RiffSpace.item)) {
            val t = clock() / 1000f
            val breathe = if (curve > 0f && !motion.reduced) sin(t * 1.4f) * .08f * curve else 0f
            val width = size.width * (span + breathe).coerceIn(.12f, 1f)
            val start = (size.width - width) / 2f
            val stroke = Stroke(RiffSettings.waveStroke.toPx(), cap = StrokeCap.Round)
            fun level(x: Float, out: Boolean): Float {
                val p = ((x - start) / width).coerceIn(0f, 1f)
                val straight = if (out) 1f - p else p
                val bent = if (out) cos(p * PI.toFloat() / 2f) else sin(p * PI.toFloat() / 2f)
                return straight + (bent - straight) * curve
            }
            for (out in listOf(true, false)) {
                val path = Path()
                var x = 0f
                while (x <= size.width) {
                    val y = size.height - level(x, out) * size.height
                    if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                    x += 4f
                }
                drawPath(path, (if (out) Pink else Lavender).copy(alpha = on), style = stroke)
            }
            // Automix: the beats the blend is lined up on.
            if (beats > .01f) for (i in 0..8) {
                val bx = start + width * i / 8f
                drawLine(White.copy(alpha = .5f * beats * on), Offset(bx, 0f), Offset(bx, RiffSettings.beatTick.toPx()), RiffSettings.waveStroke.toPx() / 2f)
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = RiffSpace.item), horizontalArrangement = Arrangement.SpaceBetween) {
            BentoHelp(string(R.string.blend_ending_song), Pink)
            BentoHelp(string(R.string.blend_next_song), Lavender)
        }
        GlassSegmented(modes.map { string(when (it) {
            BlendMode.Crossfade -> R.string.blend_plain
            BlendMode.Smart -> R.string.smart_crossfade
            BlendMode.Automix -> R.string.blend_automix_short
        }) },
            modes.indexOf(crossfade.mode).coerceAtLeast(0), { crossfade.updateMode(modes[it]); if (!crossfade.enabled) crossfade.updateEnabled(true) },
            "settings_blend", tags = modes.map { "settings_blend_${it.wire}" })
        // The length is the plain crossfade's: Smart and Automix take theirs from each song (owner, 30 Oct).
        AnimatedVisibility(crossfade.mode == BlendMode.Crossfade, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(top = RiffSpace.item)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(string(R.string.crossfade_length), color = White, fontSize = RiffType.body, modifier = Modifier.weight(1f))
                    Text("${length.roundToInt()} s", color = Pink, fontSize = RiffType.body, fontWeight = FontWeight.SemiBold)
                }
                CapsuleSlider(length, onLength, valueRange = 1f..12f, steps = 10,
                    onValueChangeFinished = { crossfade.updateSeconds(length.roundToInt()) },
                    haptics = SliderHaptics.Seconds, label = string(R.string.crossfade_length), spokenValue = quantity(R.plurals.n_seconds, length.roundToInt()),
                    modifier = Modifier.fillMaxWidth().testTag("settings_crossfade_length"))
            }
        }
    }
}

/** The booster: a switch, and a dial that fills to the level when it is on. */
@Composable private fun BoostTile(audio: AudioBoostSettings, level: Float, modifier: Modifier) {
    val motion = LocalMotionPolicy.current
    val fill by animateFloatAsState(if (audio.enabled) ((level - 100f) / 200f).coerceIn(.04f, 1f) else 0f, GlassMotion.settle(motion), label = "boost dial")
    BentoTile(modifier.toggleable(audio.enabled, role = Role.Switch, onValueChange = hapticToggle(audio::updateEnabled)).testTag("settings_volume_boost"),
        lit = audio.enabled) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SettingIcon(Icons.AutoMirrored.Rounded.VolumeUp, audio.enabled)
            Spacer(Modifier.weight(1f))
            GlassSwitch(audio.enabled, onCheckedChange = audio::updateEnabled)
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = RiffSpace.item), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(RiffSettings.dial)) {
                val stroke = RiffSettings.dialStroke.toPx()
                val box = Size(size.width - stroke, size.height - stroke)
                val corner = Offset(stroke / 2f, stroke / 2f)
                drawArc(White.copy(alpha = .1f), 135f, 270f, false, corner, box, style = Stroke(stroke, cap = StrokeCap.Round))
                if (fill > .001f) drawArc(Brush.sweepGradient(listOf(Lavender, Pink, Lavender)), 135f, 270f * fill, false, corner, box,
                    style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Text(if (audio.enabled) "${level.toInt()}%" else string(R.string.off), color = White, fontSize = RiffSettings.title, fontWeight = FontWeight.SemiBold)
        }
        BentoTitle(string(R.string.volume_booster))
    }
}

/** Look and feel: a piece of real glass at the top that follows the sliders, then the switches. */
@Composable internal fun LookSection(model: ShellModel, bottom: androidx.compose.ui.unit.Dp) {
    val preferences = LocalAccessibilitySettings.current
    SettingsPage(model, bottom, string(R.string.settings_look_and_feel)) {
        // Feature 21 (Riff+): icon and colour, first on the page; Riff has no row here.
        if (Edition.appearance) item(key = "appearance") { Edition.AppearanceEntry(model) }
        bentoRows(
            {
                GlassSampleTile()
            },
            { BackgroundTile(preferences) },
            { VisualEffectsTile(preferences) },
            {
                BentoTile(Modifier.fillMaxWidth()) {
                    SettingsToggleRow(string(R.string.living_backdrop), preferences.livingBackdrop, preferences::updateLivingBackdrop,
                        Icons.Rounded.AutoAwesome, "settings_living_backdrop")
                    SettingsDivider()
                    SettingsToggleRow(string(R.string.animated_covers), preferences.animatedCovers, preferences::updateAnimatedCovers,
                        Icons.Rounded.MotionPhotosAuto, "settings_animated_covers")
                    AnimatedVisibility(preferences.animatedCovers, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Column {
                            SettingsDivider()
                            SettingsToggleRow(string(R.string.animated_covers_wifi_only), preferences.animatedCoversWifiOnly, preferences::updateAnimatedCoversWifiOnly,
                                Icons.Rounded.Wifi, "settings_animated_covers_wifi")
                        }
                    }
                    SettingsDivider()
                    SettingsToggleRow(string(R.string.collapse_bottom_bar), preferences.collapseBottomBar, preferences::updateCollapseBottomBar,
                        Icons.Rounded.UnfoldLess, "settings_collapse_bottom_bar")
                }
            },
            {
                BentoSlider(string(R.string.glass_intensity), "${(preferences.glassIntensity * 100).toInt()}%", Icons.Rounded.Opacity) {
                    CapsuleSlider(preferences.glassIntensity, preferences::updateGlassIntensity, valueRange = 0f..1.5f,
                        haptics = SliderHaptics.Intensity, label = string(R.string.glass_intensity),
                        spokenValue = quantity(R.plurals.n_percent, (preferences.glassIntensity * 100).toInt()),
                        modifier = Modifier.fillMaxWidth().testTag("settings_glass_intensity"))
                }
            },
            {
                BentoSlider(string(R.string.frosted_glass_intensity), "${(preferences.frostedIntensity * 100).toInt()}%", Icons.Rounded.BlurOn) {
                    CapsuleSlider(preferences.frostedIntensity, preferences::updateFrostedIntensity, valueRange = 0f..1.5f,
                        haptics = SliderHaptics.Intensity, label = string(R.string.frosted_glass_intensity),
                        spokenValue = quantity(R.plurals.n_percent, (preferences.frostedIntensity * 100).toInt()),
                        modifier = Modifier.fillMaxWidth().testTag("settings_frosted_intensity"))
                }
            },
            {
                BentoPair(
                    { m -> BentoToggle(string(R.string.frosted_glass), preferences.frostedGlass, preferences::updateFrostedGlass,
                        Icons.Rounded.BlurOn, "settings_frosted_glass", m) },
                    { m -> BentoToggle(string(R.string.calm_transitions), preferences.motionPace == MotionPace.Calm,
                        { calm -> preferences.updateMotionPace(if (calm) MotionPace.Calm else MotionPace.Quick) },
                        Icons.Rounded.SlowMotionVideo, "settings_calm_transitions", m) })
            },
            {
                BentoPair(
                    { m -> BentoToggle(string(R.string.reduce_motion), preferences.reduceMotion, preferences::updateReduceMotion,
                        Icons.Rounded.MotionPhotosOff, "settings_reduce_motion", m) },
                    { m -> BentoToggle(string(R.string.high_contrast_controls), preferences.solidControls, preferences::updateSolidControls,
                        Icons.Rounded.Contrast, "settings_solid_controls", m) })
            },
            {
                val statsUi = Edition.statsUi
                if (statsUi != null) BentoPair(
                    { m -> BentoToggle(string(R.string.haptic_feedback), preferences.hapticFeedback, preferences::updateHapticFeedback,
                        Icons.Rounded.Vibration, "settings_haptics", m) },
                    { m -> statsUi.SettingsSwitch(preferences, m) })
                else BentoToggle(string(R.string.haptic_feedback), preferences.hapticFeedback, preferences::updateHapticFeedback,
                    Icons.Rounded.Vibration, "settings_haptics", Modifier.fillMaxWidth())
            },
            { if (preferences.hapticFeedback) HapticStrengthTile(preferences) })
    }
}

/** Stripes under a pill of the app's own glass, so a slider's change shows at once. */
@Composable private fun GlassSampleTile() {
    val stripes = rememberRiffBackdrop()
    val clock = rememberLoopClock()
    BentoTile(Modifier.fillMaxWidth().height(RiffSettings.glassSample)) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(RiffRadius.card))) {
            Canvas(Modifier.fillMaxSize().riffBackdropSource(stripes)) {
                // Slowly drifting stripes, so the glass's bend shows as they pass under it.
                val band = RiffSettings.stripe.toPx()
                val shift = (clock() / 40f) % (band * 2f)
                var x = -band * 2f + shift
                var i = 0
                while (x < size.width + band) {
                    drawRect(if (i % 2 == 0) Pink.copy(alpha = .55f) else Lavender.copy(alpha = .45f), Offset(x, 0f), Size(band, size.height))
                    x += band; i++
                }
            }
            Box(Modifier.align(Alignment.Center).fillMaxWidth(.62f).height(RiffSettings.glassPill)
                .riffGlass(GlassRole.Bar, RiffRadius.pill, backdrop = stripes, kyant = true))
        }
    }
}

/** 1.0: how much the phone draws, and what Light leaves out. */
@Composable private fun VisualEffectsTile(preferences: AccessibilitySettings) = BentoTile(Modifier.fillMaxWidth()) {
    BentoTitle(string(R.string.visual_effects))
    GlassSegmented(listOf(string(R.string.visual_effects_automatic), string(R.string.visual_effects_full), string(R.string.visual_effects_light)), preferences.visualEffects.ordinal,
        { preferences.updateVisualEffects(VisualEffects.entries[it]) }, "settings_visual_effects")
    BentoHelp(string(if (preferences.lightEffects) R.string.visual_effects_light_help else R.string.visual_effects_full_help))
}

/** Lyrics: a preview that sings a line as the player's lyric line does, then the switches. */
@Composable internal fun LyricsSection(model: ShellModel, bottom: androidx.compose.ui.unit.Dp) {
    val preferences = LocalAccessibilitySettings.current
    SettingsPage(model, bottom, string(R.string.settings_lyrics)) {
        bentoRows(
            { LyricsPreviewTile(preferences.lyricsBlur) },
            {
                BentoPair(
                    { m -> BentoToggle(string(R.string.blur_other_lyric_lines), preferences.lyricsBlur, preferences::updateLyricsBlur,
                        Icons.Rounded.BlurOn, "settings_lyrics_blur", m) },
                    { m -> BentoToggle(string(R.string.lyric_line_in_player), preferences.playerLyricLine, preferences::updatePlayerLyricLine,
                        Icons.Rounded.Subtitles, "settings_player_lyric_line", m) })
            })
    }
}

/** How long the preview sings its line, and then rests on the instrumental dots, before it starts again. */
private const val PREVIEW_SING_MS = 2_600L
private const val PREVIEW_REST_MS = 1_500L

@Composable private fun LyricsPreviewTile(blur: Boolean) {
    val clock = rememberLoopClock()
    val line = string(R.string.lyrics_preview_line)
    // Each word sung in turn across the line's time.
    val parts = remember(line) {
        val words = Regex("\\S+").findAll(line).toList()
        words.mapIndexed { i, w -> LyricPart(PREVIEW_SING_MS * i / words.size, PREVIEW_SING_MS * (i + 1) / words.size, w.range.first, w.range.last + 1) }
    }
    val other = if (blur) White.copy(alpha = .22f) else White.copy(alpha = .4f)
    BentoTile(Modifier.fillMaxWidth(), tint = Mint, lit = true) {
        Column(Modifier.fillMaxWidth().padding(vertical = RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            Text(string(R.string.lyrics_preview_before), color = other, fontSize = RiffSettings.lyricOther, fontWeight = FontWeight.SemiBold)
            SweptLyricLine(line, parts, RiffSettings.lyricLine) { clock() % (PREVIEW_SING_MS + PREVIEW_REST_MS) }
            Text(string(R.string.lyrics_preview_after), color = other, fontSize = RiffSettings.lyricOther, fontWeight = FontWeight.SemiBold)
        }
        // The three dots of an instrumental break, filling while the line rests.
        Canvas(Modifier.height(RiffSettings.lyricDot).fillMaxWidth()) {
            val at = clock() % (PREVIEW_SING_MS + PREVIEW_REST_MS) - PREVIEW_SING_MS
            val progress = (at.toFloat() / PREVIEW_REST_MS).coerceIn(0f, 1f)
            val radius = size.height / 2f
            repeat(LYRIC_GAP_DOTS) { dot ->
                drawCircle(White.copy(alpha = .25f + .67f * lyricGapDotFill(progress, dot)), radius, Offset(radius + dot * radius * 4, radius))
            }
        }
    }
}

/** Owner, 10 November 2026: how strongly touches are felt; Normal is the recipes as drawn up. */
@Composable private fun HapticStrengthTile(preferences: AccessibilitySettings) {
    val names = mapOf(HapticStrength.Light to R.string.haptic_light, HapticStrength.Normal to R.string.haptic_normal, HapticStrength.Strong to R.string.haptic_strong)
    BentoSlider(string(R.string.haptic_strength), string(names.getValue(preferences.hapticStrength)), Icons.Rounded.Vibration) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            HapticStrength.entries.forEach { level ->
                androidx.compose.material3.FilterChip(preferences.hapticStrength == level,
                    { preferences.updateHapticStrength(level); uiHaptic(HapticCue.Confirm) },
                    { Text(string(names.getValue(level))) }, modifier = Modifier.testTag("settings_haptic_${level.key}"))
            }
        }
    }
}
