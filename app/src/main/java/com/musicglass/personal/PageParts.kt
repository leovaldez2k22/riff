package com.musicglass.personal

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified

/** The font of a page that does not use Riff's own; null for Riff's own. The shared parts that name their font take it with [here]. */
internal val LocalPageFont = staticCompositionLocalOf<FontFamily?> { null }
/**
 * This style in the font of the page it stands on. Watch's words did not grow with Listen's: a size there is the one it was, which for
 * every whole size up to 30 is [RIFF_TYPE_SCALE] of the one Listen shows. [kept] says it for a style of another size.
 */
@Composable internal fun TextStyle.here(kept: TextStyle? = null): TextStyle = LocalPageFont.current?.let { font ->
    (kept ?: copy(fontSize = fontSize.before(), lineHeight = lineHeight.before())).copy(fontFamily = font, letterSpacing = TextUnit.Unspecified) } ?: this
/** The same for a part that names a size alone. */
@Composable internal fun TextUnit.here(): TextUnit = if (LocalPageFont.current != null) before() else this
/** The size [scaled] was given its tenth on. */
internal fun TextUnit.before(): TextUnit = if (isSpecified) this * RIFF_TYPE_SCALE else this

/** A round button on a page in a cover's colour. */
@Composable internal fun RoundAction(icon: ImageVector, label: String, tag: String, light: Boolean = false, enabled: Boolean = true, size: Dp = RiffArtist.action, onHold: (() -> Unit)? = null, holdWords: String? = null, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(if (light) White else White.copy(alpha = .17f)).combinedClickable(enabled = enabled, role = Role.Button, onLongClickLabel = holdWords, onLongClick = onHold, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = (if (light) Color.Black else White).copy(alpha = if (enabled) 1f else .5f), modifier = Modifier.popsWith(icon))
    }
}
/** The same with a word beside the icon. */
@Composable internal fun PillAction(icon: ImageVector, label: String, tag: String, light: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.heightIn(min = RiffArtist.action).clip(CircleShape).background(if (light) White else White.copy(alpha = .17f)).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(start = RiffSpace.block, end = RiffSpace.screenEdge).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        val ink = (if (light) Color.Black else White).copy(alpha = if (enabled) 1f else .5f)
        Icon(icon, null, tint = ink, modifier = Modifier.popsWith(icon)); Text(label, color = ink, style = RiffArtist.button.here(), maxLines = 1)
    }
}
/** One of two or three ways to look at a section. */
@Composable internal fun ChoiceChip(label: String, chosen: Boolean, tag: String, ground: Color = White.copy(alpha = .15f), edge: Modifier = Modifier, onClick: () -> Unit) {
    val on = rememberChosen(chosen)
    Box(Modifier.widthIn(min = RiffSpace.touch).heightIn(min = RiffSpace.touch).clip(CircleShape).drawBehind { drawRect(lerp(ground, White, on.value)) }.then(edge).selectable(chosen, role = Role.Tab, onClick = onClick)
        .padding(horizontal = RiffSpace.block).testTag(tag), contentAlignment = Alignment.Center) {
        BasicText(label, style = RiffArtist.title, maxLines = 1, color = { lerp(White, Color.Black, on.value) })
    }
}
/** A section's name, with "See all" where there is more. */
@Composable internal fun PageHeading(title: String, modifier: Modifier = Modifier, onAll: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge).heightIn(min = RiffArtist.heading).padding(bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = White, style = RiffArtist.heads, modifier = Modifier.weight(1f).semantics { heading() })
        if (onAll != null) Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).clickable(role = Role.Button, onClick = onAll).padding(horizontal = RiffSpace.item).testTag("see_all"), contentAlignment = Alignment.Center) {
            Text(string(R.string.see_all), color = PageColour.dim, style = RiffArtist.title) }
    }
}
/** "3:45", "1:02:03". */
internal fun trackLength(ms: Long): String {
    val s = ms / 1000; val end = "%02d".format(s % 60)
    return if (s < 3600) "${s / 60}:$end" else "${s / 3600}:${"%02d".format(s / 60 % 60)}:$end"
}
