package com.musicglass.personal

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

private const val RIBBON_TOP = "M27,49 C37,57 43,41 51,34 C61,25 71,30 78,41 C66,34 61,43 53,51 C43,61 34,60 27,49 Z"
private const val RIBBON_BOT = "M29,64 C41,73 47,59 55,52 C66,41 76,46 81,56 C68,49 64,63 56,70 C46,80 36,76 29,64 Z"
private const val RIBBONS = "$RIBBON_TOP $RIBBON_BOT"
private const val BADGE = "M72.7,25 L75.3,25 L75.3,27.7 L78,27.7 L78,30.3 L75.3,30.3 L75.3,33 L72.7,33 L72.7,30.3 L70,30.3 L70,27.7 L72.7,27.7 Z"
private val ICON_DARK = Color(0xFF09090B)
private val ICON_LIGHT = Color(0xFFF5F4F8)

private tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

/** The launcher icon as Android draws it, for all 16 Phase 3 designs: rounded tile, 108-unit canvas. */
@Composable internal fun LauncherIconPreview(style: IconStyle, accent: AccentPreset, modifier: Modifier = Modifier) {
    val ribbons = remember { PathParser().parsePathString(RIBBONS).toPath() }
    val top = remember { PathParser().parsePathString(RIBBON_TOP).toPath() }
    val bot = remember { PathParser().parsePathString(RIBBON_BOT).toPath() }
    val badge = remember { PathParser().parsePathString(BADGE).toPath() }
    val front = Color(accent.icon)
    val partner = Color(accent.partner)
    Canvas(modifier) {
        val r = size.minDimension * .26f
        val clipShape = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r)))
        }
        clipPath(clipShape) {
            val baseTile = when (style) {
                IconStyle.C, IconStyle.Split, IconStyle.Duotone -> front
                IconStyle.F -> ICON_LIGHT
                IconStyle.I -> lerp(ICON_DARK, front, .18f)
                IconStyle.Deep -> lerp(ICON_DARK, front, .36f)
                IconStyle.Pastel -> lerp(Color.White, front, .30f)
                IconStyle.Horizon -> lerp(ICON_DARK, front, .14f)
                else -> ICON_DARK
            }
            drawRect(baseTile, size = size)
            when (style) {
                IconStyle.Split -> drawPath(Path().apply { moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, lerp(front, ICON_DARK, .32f))
                IconStyle.Duotone -> drawPath(Path().apply { moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, partner)
                IconStyle.Horizon -> drawRect(front, topLeft = Offset(0f, size.height * .52f), size = Size(size.width, size.height * .48f))
                IconStyle.Stripes -> {
                    val step = size.width / 4.5f
                    var x = -size.height
                    while (x < size.width + size.height) {
                        drawLine(front.copy(alpha = .20f), Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = size.width * .06f)
                        x += step
                    }
                }
                IconStyle.Dots -> {
                    val step = size.width / 5f
                    for (ix in 1..4) for (iy in 1..4) {
                        drawCircle(front.copy(alpha = .25f), radius = size.width * .03f, center = Offset(ix * step, iy * step))
                    }
                }
                IconStyle.Corner -> drawCircle(front, radius = size.width * .48f, center = Offset(size.width, 0f))
                IconStyle.Ring -> drawCircle(front, radius = size.minDimension * .43f, style = Stroke(width = size.minDimension * .06f))
                else -> Unit
            }
            val unit = size.minDimension / 72f
            translate(size.width / 2 - 54f * unit, size.height / 2 - 54f * unit) {
                scale(unit, unit, pivot = Offset.Zero) {
                    scale(.9f, .9f, pivot = Offset(54f, 54f)) {
                        when (style) {
                            IconStyle.C, IconStyle.Split, IconStyle.Pastel, IconStyle.Duotone -> { drawPath(ribbons, ICON_DARK); drawPath(badge, ICON_DARK) }
                            IconStyle.D -> {
                                rotate(90f, pivot = Offset(54f, 54f)) { drawPath(ribbons, partner) }
                                drawPath(ribbons, front)
                            }
                            IconStyle.E -> {
                                drawPath(top, front, style = Stroke(width = 3.2f))
                                drawPath(bot, front, style = Stroke(width = 3.2f))
                                drawPath(badge, front)
                            }
                            IconStyle.H -> { drawPath(top, front); drawPath(bot, partner); drawPath(badge, front) }
                            IconStyle.I -> { val s = lerp(front, Color.White, .42f); drawPath(ribbons, s); drawPath(badge, s) }
                            IconStyle.Deep -> { val b = lerp(front, Color.White, .28f); drawPath(ribbons, b); drawPath(badge, b) }
                            IconStyle.Horizon -> { drawPath(ribbons, ICON_LIGHT); drawPath(badge, ICON_LIGHT) }
                            IconStyle.Corner -> { drawPath(ribbons, ICON_LIGHT); drawPath(badge, ICON_DARK) }
                            else -> { drawPath(ribbons, front); drawPath(badge, front) }
                        }
                    }
                }
            }
        }
    }
}

/** Compact hue-saturation colour wheel for Custom app accent (Phase 3). */
@Composable private fun CustomColorWheel(
    selected: Long,
    onPick: (Long) -> Unit,
    onPreview: (Long) -> Unit = onPick,
    modifier: Modifier = Modifier,
) {
    val latestPick by rememberUpdatedState(onPick)
    val latestPreview by rememberUpdatedState(onPreview)
    var lastDragged by remember { mutableLongStateOf(selected) }
    fun colorAt(pos: Offset, sizePx: Size): Long {
        val cx = sizePx.width / 2f; val cy = sizePx.height / 2f
        val r = minOf(cx, cy).coerceAtLeast(1f)
        val dx = pos.x - cx; val dy = pos.y - cy
        val hue = (((atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI) + 360.0) % 360.0).toFloat()
        val sat = (hypot(dx, dy) / r).coerceIn(0.15f, 1f)
        return android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, 1f)).toLong() and 0xFFFFFFFFL
    }
    val rainbow = remember {
        listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
    }
    val hsv = remember { FloatArray(3) }
    Box(
        modifier
            .size(RiffAppearance.wheel)
            .testTag("appearance_custom_wheel")
            .pointerInput(Unit) { detectTapGestures { pos -> latestPick(colorAt(pos, Size(size.width.toFloat(), size.height.toFloat()))) } }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { latestPick(lastDragged) },
                    onDragCancel = { latestPick(lastDragged) },
                ) { change, _ ->
                    change.consume()
                    val argb = colorAt(change.position, Size(size.width.toFloat(), size.height.toFloat()))
                    lastDragged = argb
                    latestPreview(argb)
                }
            }
            .drawWithCache {
                val radius = size.minDimension / 2f
                val sweep = Brush.sweepGradient(rainbow)
                val radial = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.72f), Color.Transparent))
                val thumbRadius = RiffAppearance.wheelThumb.toPx()
                val thumbStroke = Stroke(width = RiffAppearance.wheelThumbStroke.toPx())
                onDrawBehind {
                    drawCircle(sweep, radius = radius)
                    drawCircle(radial, radius = radius)
                    android.graphics.Color.colorToHSV(selected.toInt(), hsv)
                    val rad = Math.toRadians(hsv[0].toDouble())
                    val dist = hsv[1].coerceIn(0f, 1f) * radius
                    val px = center.x + (kotlin.math.cos(rad) * dist).toFloat()
                    val py = center.y + (kotlin.math.sin(rad) * dist).toFloat()
                    drawCircle(Color(selected), radius = thumbRadius, center = Offset(px, py))
                    drawCircle(White, radius = thumbRadius, center = Offset(px, py), style = thumbStroke)
                }
            },
    )
}

/** Feature 21 (Riff+) & Phase S/3: the tile on Look and feel that previews the current icon and colour and opens Appearance. */
@Composable internal fun AppearanceTile(model: ShellModel) {
    val context = LocalContext.current
    val choice = remember(RiffAccent.ui) { Appearance.choice(context) }
    val swatch = Pink
    val colourLabel = when (choice.mode) {
        AccentMode.MatchArtwork -> string(R.string.accent_mode_artwork)
        AccentMode.Custom -> string(R.string.accent_mode_custom)
        AccentMode.Preset -> string(choice.accent.label)
    }
    BentoTile(Modifier.fillMaxWidth(), lit = true, tint = swatch, tag = "settings_appearance",
        onClick = { model.push(Route.Settings(SettingsSection.Appearance)) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
            LauncherIconPreview(choice.style, choice.iconAccent, Modifier.size(RiffAppearance.tileIcon).testTag("settings_appearance_icon"))
            Column(Modifier.weight(1f)) {
                BentoTitle(string(R.string.appearance))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                    Box(Modifier.size(RiffAppearance.tileDot).clip(CircleShape).background(swatch))
                    BentoHelp(string(R.string.appearance_value, string(choice.style.label), colourLabel))
                }
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = Muted)
        }
    }
}

/** Feature 21 & Phase 3 (Riff+): live icon preview, 16 colours + Match artwork / Custom, unified 16-design grid. */
@Composable internal fun AppearanceScreen(model: ShellModel, bottom: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    var choice by remember { mutableStateOf(Appearance.choice(context)) }
    fun pick(next: AppearanceChoice) {
        if (next == choice) return
        uiHaptic(HapticCue.Selection)
        choice = next
        Appearance.save(context, next)
        context.activity()?.let { Appearance.applyLauncher(it, next) }
    }
    SettingsPage(model, bottom, string(R.string.appearance)) {
        item {
            BentoTile(Modifier.fillMaxWidth(), lit = true, tint = Pink) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
                    LauncherIconPreview(choice.style, choice.iconAccent, Modifier.size(RiffAppearance.liveIcon).testTag("appearance_live_icon"))
                    Column(Modifier.weight(1f)) {
                        BentoTitle(string(choice.style.label))
                        val detail = when (choice.mode) {
                            AccentMode.MatchArtwork -> string(R.string.accent_mode_artwork_detail, string(choice.iconAccent.label))
                            AccentMode.Custom -> string(R.string.accent_mode_custom_detail, string(choice.iconAccent.label))
                            AccentMode.Preset -> string(choice.accent.label)
                        }
                        BentoHelp(detail)
                    }
                }
            }
        }
        item {
            BentoTile(Modifier.fillMaxWidth()) {
                BentoTitle(string(R.string.accent_colour))
                GlassSegmented(
                    labels = listOf(string(R.string.accent_mode_presets), string(R.string.accent_mode_artwork), string(R.string.accent_mode_custom)),
                    selected = AccentMode.entries.indexOf(choice.mode),
                    onSelect = { idx -> pick(choice.copy(mode = AccentMode.entries[idx])) },
                    tag = "appearance_accent_mode",
                    tags = listOf("appearance_mode_preset", "appearance_mode_artwork", "appearance_mode_custom"),
                    modifier = Modifier.padding(top = RiffSpace.item),
                )
                if (choice.mode == AccentMode.Custom) {
                    Column(Modifier.fillMaxWidth().padding(top = RiffSpace.item), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                        CustomColorWheel(
                            selected = choice.customColor,
                            onPreview = { argb -> choice = choice.copy(mode = AccentMode.Custom, customColor = argb) },
                            onPick = { argb -> pick(choice.copy(mode = AccentMode.Custom, customColor = argb)) },
                        )
                        BentoHelp(string(R.string.accent_mode_custom_detail, string(choice.iconAccent.label)))
                    }
                } else {
                    if (choice.mode == AccentMode.MatchArtwork) {
                        Box(Modifier.padding(top = RiffSpace.tight)) { BentoHelp(string(R.string.accent_mode_artwork_help)) }
                    }
                    AccentPreset.entries.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(top = RiffSpace.item), horizontalArrangement = Arrangement.SpaceBetween) {
                            row.forEach { accent ->
                                val selected = accent == choice.accent
                                Column(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card))
                                    .selectable(selected, role = Role.RadioButton) { pick(choice.copy(accent = accent)) }
                                    .padding(vertical = RiffSpace.tight).testTag("appearance_accent_${accent.key}"), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(RiffAppearance.swatch).clip(CircleShape).background(Color(accent.ui))
                                        .then(if (selected) Modifier.border(RiffAppearance.swatchRing, White, CircleShape) else Modifier))
                                    Text(string(accent.label), color = if (selected) White else Muted, fontSize = RiffType.detail, modifier = Modifier.padding(top = RiffSpace.tight))
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            BentoTile(Modifier.fillMaxWidth()) {
                BentoTitle(string(R.string.icon_style))
                IconStyle.entries.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = RiffSpace.item), horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                        row.forEach { style ->
                            val selected = style == choice.style
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card))
                                .selectable(selected, role = Role.RadioButton) { pick(choice.copy(style = style)) }
                                .padding(RiffSpace.tight).testTag("appearance_style_${style.key}"), horizontalAlignment = Alignment.CenterHorizontally) {
                                LauncherIconPreview(style, choice.iconAccent, Modifier.fillMaxWidth(.85f).aspectRatio(1f)
                                    .then(if (selected) Modifier.border(RiffAppearance.iconRing, White, RoundedCornerShape(RiffAppearance.iconCorner)) else Modifier))
                                Text(string(style.label), color = if (selected) White else Muted, fontSize = RiffType.detail, maxLines = 1, modifier = Modifier.padding(top = RiffSpace.tight))
                            }
                        }
                    }
                }
            }
        }
        item {
            val usable = choice.mode != AccentMode.Preset || choice.accent != AccentPreset.Rose
            val spoken = string(R.string.appearance_tint)
            BentoTile(Modifier.fillMaxWidth().alpha(if (usable) 1f else .45f)
                .then(if (usable) Modifier.toggleable(choice.tint, role = Role.Switch) { pick(choice.copy(tint = it)) }
                    else Modifier.semantics { disabled(); contentDescription = spoken; stateDescription = string(if (choice.tint) R.string.on else R.string.off) })
                .testTag("appearance_tint"), lit = usable && choice.tint) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoTitle(spoken, Modifier.weight(1f))
                    GlassSwitch(choice.tint)
                }
                if (!usable) BentoHelp(string(R.string.appearance_tint_rose))
            }
        }
        item {
            val shown = remember(VisualizerSettings.revision) { VisualizerSettings.shown(context) }
            BentoTile(Modifier.fillMaxWidth().toggleable(shown, role = Role.Switch) { uiHaptic(HapticCue.Selection); VisualizerSettings.setShown(context, it) }
                .testTag("appearance_visualizer"), lit = shown) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoTitle(string(R.string.appearance_visualizer), Modifier.weight(1f))
                    GlassSwitch(shown)
                }
            }
        }
        item { Spacer(Modifier.heightIn(min = RiffSpace.item)) }
    }
}
