package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

/*
 * What the appearance pages of Listen and of Watch have in common; each side brings its own words ([TextStyle]) and its own panes.
 */

/** One colour to choose. Chosen, it draws in a little and a white ring closes around it. */
@Composable internal fun SwatchCell(fill: Brush, label: String, chosen: Boolean, tag: String, words: TextStyle, modifier: Modifier = Modifier, onPick: () -> Unit) {
    val ring by animateFloatAsState(if (chosen) 1f else 0f, GlassMotion.pop(LocalMotionPolicy.current), label = "swatch")
    Column(modifier.clip(RoundedCornerShape(RiffRadius.card)).selectable(chosen, role = Role.RadioButton, onClick = onPick).padding(vertical = RiffSpace.tight).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(RiffAppearance.swatch).drawBehind {
            val r = size.minDimension / 2; val line = RiffAppearance.swatchRing.toPx()
            drawCircle(fill, r - ring * line * 1.8f)
            if (ring > .01f) drawCircle(White.copy(alpha = ring.coerceIn(0f, 1f)), r - line / 2, style = Stroke(line * ring.coerceIn(0f, 1f)))
        })
        Text(label, color = if (chosen) White else Muted, style = words, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.tight))
    }
}
internal val ListenSmall get() = TextStyle(fontSize = RiffType.detail)

/** What stands in a grid of colours beside the sixteen: Watch's blue, the picture and the wheel. */
internal class SwatchExtra(val label: Int, val fill: Brush, val chosen: Boolean, val tag: String, val onPick: () -> Unit)

/** The sixteen colours in rows of [across], with [first] before and [last] after them. */
@Composable internal fun AccentGrid(chosen: AccentPreset?, tag: String, words: TextStyle, across: Int = 4, first: List<SwatchExtra> = emptyList(), last: List<SwatchExtra> = emptyList(), onPick: (AccentPreset) -> Unit) {
    val all = first + AccentPreset.entries.map { one -> SwatchExtra(one.label, SolidColor(Color(one.ui)), one == chosen, "$tag${one.key}") { onPick(one) } } + last
    all.chunked(across).forEach { row -> Row(Modifier.fillMaxWidth().padding(top = RiffSpace.item)) {
        row.forEach { SwatchCell(it.fill, string(it.label), it.chosen, it.tag, words, Modifier.weight(1f), it.onPick) }
        repeat(across - row.size) { Spacer(Modifier.weight(1f)) } } }
}

/** The sixteen designs of the app's icon, in [accent]. The chosen one stands a little forward. */
@Composable internal fun IconGrid(chosen: IconStyle, accent: AccentPreset, words: TextStyle, onPick: (IconStyle) -> Unit) = IconStyle.entries.chunked(4).forEach { row ->
    Row(Modifier.fillMaxWidth().padding(top = RiffSpace.item), horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) { row.forEach { style ->
        val on = style == chosen; val grown by animateFloatAsState(if (on) 1f else .9f, GlassMotion.pop(LocalMotionPolicy.current), label = "icon style")
        Column(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card)).selectable(on, role = Role.RadioButton) { onPick(style) }.padding(RiffSpace.tight).testTag("appearance_style_${style.key}"), horizontalAlignment = Alignment.CenterHorizontally) {
            LauncherIconPreview(style, accent, Modifier.fillMaxWidth(.9f).aspectRatio(1f).graphicsLayer { scaleX = grown; scaleY = grown }
                .then(if (on) Modifier.border(RiffAppearance.iconRing, White, RoundedCornerShape(RiffAppearance.iconCorner)) else Modifier))
            Text(string(style.label), color = if (on) White else Muted, style = words, maxLines = 1, modifier = Modifier.padding(top = RiffSpace.tight)) } } } }

/** Whose colour the icon takes, and its own sixteen when it has one of its own. */
@Composable internal fun ColumnScope.IconColour(from: IconFrom, own: AccentPreset, words: TextStyle, across: Int = 4, onFrom: (IconFrom) -> Unit, onOwn: (AccentPreset) -> Unit) {
    Text(string(R.string.look_icon_from), color = White, style = words.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = RiffSpace.block, bottom = RiffSpace.tight))
    GlassSegmented(listOf(string(R.string.look_icon_listen), string(R.string.look_icon_watch), string(R.string.look_icon_own)), from.ordinal, { onFrom(IconFrom.entries[it]) }, "appearance_icon_from", tags = IconFrom.entries.map { "appearance_icon_from_${it.key}" })
    Unfolds(from == IconFrom.Own) { AccentGrid(own, "appearance_icon_accent_", words, across, onPick = onOwn) }
}

/** What belongs to an answer comes out from under it, and goes back when another is chosen. */
@Composable internal fun ColumnScope.Unfolds(shown: Boolean, content: @Composable ColumnScope.() -> Unit) { val motion = LocalMotionPolicy.current
    androidx.compose.animation.AnimatedVisibility(shown, enter = androidx.compose.animation.expandVertically(GlassMotion.settle(motion)) + androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)),
        exit = androidx.compose.animation.shrinkVertically(GlassMotion.exit(GlassMotion.selectionMs, motion)) + androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))) { Column(Modifier.fillMaxWidth(), content = content) } }
