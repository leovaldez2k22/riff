package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.GlassRole
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.GlassSwitch
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalFlatGlass
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.LocalPageBackdrop
import com.musicglass.personal.R
import com.musicglass.personal.RiffMenu
import com.musicglass.personal.hapticClick
import com.musicglass.personal.here
import com.musicglass.personal.riffGlass
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** A pane of a settings page. */
@Composable internal fun Modifier.settingsPane(corner: Dp) = riffGlass(GlassRole.Card, corner, backdrop = LocalPageBackdrop.current, kyant = true).clip(RoundedCornerShape(corner))
@Composable internal fun SetCard(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = SetLook.edge).padding(bottom = WatchLook.badgeEdge).settingsPane(WatchLook.cardCorner), content = content)
/** What needs another setting pales with it. */
@Composable internal fun Modifier.usable(usable: Boolean): Modifier { val seen = animateFloatAsState(if (usable) 1f else .38f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "usable"); return graphicsLayer { alpha = seen.value } }
/** A tap anywhere turns it, and so does the finger that takes the knob across. */
@Composable internal fun SetTurn(label: String, help: String?, on: Boolean, usable: Boolean, tag: String, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) = Row(modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).usable(usable)
    .toggleable(on, enabled = usable, role = Role.Switch) { uiHaptic(if (it) HapticCue.ToggleOn else HapticCue.ToggleOff); onChange(it) }.semantics(mergeDescendants = true) {}.padding(horizontal = SetLook.edge, vertical = WatchLook.badgeRise).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Column(Modifier.weight(1f)) { Text(label, color = White, style = SetLook.name); if (help != null) Text(help, color = WatchLook.dim, style = SetLook.small) }
    GlassSwitch(on, color = WatchLook.accent, onCheckedChange = onChange.takeIf { usable })
}
@Composable internal fun SetLine(label: String, value: String, usable: Boolean, tag: String, modifier: Modifier = Modifier, ink: Color = WatchLook.dim, help: String? = null, onOpen: () -> Unit) = Row(modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).usable(usable).clickable(usable, role = Role.Button) { uiHaptic(); onOpen() }
    .padding(horizontal = SetLook.edge, vertical = WatchLook.badgeRise).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Column(Modifier.weight(1f)) { Text(label, color = White, style = SetLook.name); if (help != null) Text(help, color = WatchLook.dim, style = SetLook.small); Told(value, ink) }; Icon(Icons.Rounded.ChevronRight, null, tint = WatchLook.dim)
}
/** An answer; another one comes up into its place. */
@Composable private fun Told(value: String, ink: Color) { val motion = LocalMotionPolicy.current; if (value.isEmpty()) return
    if (motion.reduced) Text(value, color = ink, style = SetLook.small)
    else AnimatedContent(value, label = "answer", transitionSpec = { (slideInVertically(GlassMotion.settle(motion)) { it / 2 } + fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion))) togetherWith (slideOutVertically(GlassMotion.exit(GlassMotion.selectionMs, motion)) { -it / 2 } + fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))) }) { Text(it, color = ink, style = SetLook.small) } }

/** A question with several answers, each by its number, which its tag carries too. */
internal class SetQuestion(val title: String, val answers: List<Pair<Int, String>>, val chosen: Int, val onPick: (Int) -> Unit)
/** The answers in a sheet of glass. Many of them open where the chosen one stands. */
@Composable internal fun SetAnswers(question: SetQuestion, onGone: () -> Unit) = GlassSheet(onGone) {
    Text(question.title, color = White, style = SetLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
    @Composable fun one(answer: Pair<Int, String>) = SetRow(null, answer.second, "watch_answer:${answer.first}", if (answer.first == question.chosen) "✓" else "") { question.onPick(answer.first); onGone() }
    if (question.answers.size <= FEW) question.answers.forEach { one(it) }
    else { val list = rememberLazyListState(question.answers.indexOfFirst { it.first == question.chosen }.minus(2).coerceAtLeast(0)); LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(HIGH), list) { items(question.answers, { it.first }) { one(it) } } }
    Box(Modifier.size(WatchLook.gap)) }
private const val FEW = 12; private const val HIGH = .6f

@Composable internal fun SetTop(title: String, tag: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(start = WatchLook.gap, end = WatchLook.badgeEdge, top = WatchLook.barTop, bottom = WatchLook.gap), verticalAlignment = Alignment.CenterVertically) {
    GlassRound(Icons.AutoMirrored.Rounded.ArrowBack, string(R.string.back), "watch_back", Modifier.padding(end = WatchLook.gap), onBack)
    Text(title, color = White, style = SetLook.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() }.testTag(tag)); actions() }
@Composable internal fun SetHeading(title: String, tag: String) = Text(title, color = White, style = SetLook.heading, modifier = Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).padding(horizontal = SetLook.edge).wrapContentHeight().semantics { heading() }.testTag(tag))
@Composable internal fun SetRow(icon: ImageVector?, label: String, tag: String, value: String = "", onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = RiffMenu.row).clickable(role = Role.Button, onClick = hapticClick(onClick)).padding(horizontal = RiffMenu.edge, vertical = WatchLook.headingTop).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffMenu.iconGap)) {
    if (icon != null) Icon(icon, null, tint = White, modifier = Modifier.size(RiffMenu.icon)); Text(label, color = White, style = RiffMenu.text.here(), modifier = Modifier.weight(1f))
    if (value.isNotEmpty()) Text(value, color = WatchLook.dim, style = SetLook.button) }
/** A round button of glass, for the settings and the chooser; flat where there is no glass. */
@Composable internal fun GlassRound(icon: ImageVector, label: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(modifier.size(WatchLook.touch).clip(CircleShape).clickable(role = Role.Button, onClick = hapticClick(onClick)).testTag(tag), contentAlignment = Alignment.Center) {
    Box(Modifier.size(WatchLook.round).then(if (LocalFlatGlass.current) Modifier.watchPane() else Modifier.riffGlass(GlassRole.Button, backdrop = LocalPageBackdrop.current, kyant = true)), contentAlignment = Alignment.Center) { Icon(icon, label, tint = White, modifier = Modifier.size(WatchLook.roundIcon)) } }
