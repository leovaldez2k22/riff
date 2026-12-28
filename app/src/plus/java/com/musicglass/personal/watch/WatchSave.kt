package com.musicglass.personal.watch

import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.LottieComposition
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.musicglass.personal.RiffBackHandler

/** Watch later, the user's lists, and a new one. Signed out they are kept on the phone. */
@Composable internal fun WatchSaveSheet(video: WatchVideo, model: WatchModel, onClose: () -> Unit) {
    val here = !model.signedIn; val mine = model.mine; val later = string(R.string.watch_later)
    var asked by remember(video.id) { mutableStateOf<List<SaveList>?>(null) }; var failed by remember(video.id) { mutableStateOf(false) }; var naming by remember { mutableStateOf(false) }
    val own = model.kept(null as List<SaveList>?) { savedIn(model.owner, video.id) }
    if (!here) LaunchedEffect(video.id) { model.acts.lists(video.id).onSuccess { asked = it; model.inLists.learn(video.id, it) }.onFailure { failed = true; model.notice(it.message.orEmpty()) } }
    val lists = (if (here) own else asked)?.let { all -> if (all.any { it.id == LATER }) all.map { if (it.id == LATER) it.copy(name = later) else it } else listOf(SaveList(LATER, later, false)) + all }
    // The order is that of the moment it opened: a list does not move away from under the finger that ticks it.
    val order = remember(video.id, lists == null) { lists?.heldFirst()?.map { it.id }.orEmpty() }; val shown = lists?.sortedBy { one -> order.indexOf(one.id).let { if (it < 0) order.size else it } }
    var inListen by remember { mutableStateOf(false) }; if (inListen) return com.musicglass.personal.PlaylistPicker(video.asTrack(), onClose, model.notice)
    if (naming) return NewList({ naming = false }, here) { name, privacy -> model.newList(name, privacy, video); onClose() }
    WatchPanel(onClose) {
        Text(string(R.string.watch_add_to_list), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        Column(Modifier.animateContentSize(GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current))) {
        if (lists == null && !failed) listOf(.4f, .6f, .5f).forEach { share -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).padding(horizontal = WatchLook.card), Arrangement.spacedBy(WatchLook.edge), Alignment.CenterVertically) { Box(Modifier.size(WatchLook.menuIcon).background(WatchLook.soft, CircleShape)); Box(Modifier.fillMaxWidth(share).height(WatchLook.badgeEdge).background(WatchLook.soft, RoundedCornerShape(WatchLook.barCorner))) } }
        shown?.forEach { list -> val on = mine.saved["${list.id}|${video.id}"]?.takeIf { !here } ?: list.holds
            Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).toggleable(on, role = Role.Checkbox) { uiHaptic(if (it) HapticCue.ToggleOn else HapticCue.ToggleOff); model.save(list.id, video, it) }.padding(horizontal = WatchLook.card).testTag("watch_save_in:${list.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.edge)) {
                Held(on)
                Column(Modifier.weight(1f)) { Text(list.name, color = White, style = WatchLook.name); if (on) Text(string(R.string.watch_list_has_it), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.testTag("watch_save_has:${list.id}")) } } } }
        if (lists != null || failed) WatchMenuRow(WatchSigns.Plus, string(R.string.watch_new_list), "watch_new_list") { naming = true }
        // Listen may have another account, and it has playlists of the phone.
        if (musicKind(model, video).music) WatchMenuRow(WatchSigns.Note, string(R.string.watch_save_in_listen), "watch_save_in_listen") { inListen = true }
        Box(Modifier.size(WatchLook.gap))
    }
}
/** Whether a list has the video: the round fills and its tick springs up. */
@Composable private fun Held(on: Boolean) { val motion = LocalMotionPolicy.current; val ground by animateColorAsState(if (on) WatchLook.accent else WatchLook.soft, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "held"); val tick by animateFloatAsState(if (on) 1f else 0f, GlassMotion.pop(motion), label = "tick")
    Box(Modifier.size(WatchLook.menuIcon).drawBehind { drawCircle(ground) }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Tick, null, tint = WatchLook.onChosen, modifier = Modifier.size(WatchLook.chipEdge).graphicsLayer { alpha = tick.coerceIn(0f, 1f); scaleX = tick; scaleY = tick }) } }
/** The id YouTube gives Watch later; the phone's own has it too. */
internal const val LATER = "WL"
internal val PRIVACY = listOf(Triple("PRIVATE", R.string.watch_private_list, R.string.watch_private_list_help), Triple("UNLISTED", R.string.watch_unlisted, R.string.watch_unlisted_help), Triple("PUBLIC", R.string.watch_public, R.string.watch_public_help))

@Composable internal fun NewList(onClose: () -> Unit, here: Boolean, onCreate: (String, String) -> Unit) = WatchPanel(onClose) {
    var name by remember { mutableStateOf("") }; var privacy by remember { mutableStateOf(PRIVACY.first()) }; val said = string(R.string.watch_list_name); val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.imePadding()) {
        Text(string(R.string.watch_new_list), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        Box(Modifier.fillMaxWidth().padding(horizontal = WatchLook.card).clip(CircleShape).background(WatchLook.soft).heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge), contentAlignment = Alignment.CenterStart) {
            BasicTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = said }.testTag("watch_list_name"), textStyle = WatchLook.name.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = true,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences)) { field -> if (name.isEmpty()) Text(said, color = WatchLook.dim, style = WatchLook.name); field() } }
        if (!here) Box(Modifier.padding(top = WatchLook.badgeEdge)) { WatchChips(PRIVACY, privacy, "watch_list_privacy", { string(it.second) }) { privacy = it } }
        Text(string(if (here) R.string.watch_only_here else privacy.third), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.badgeEdge))
        Pill(string(R.string.watch_create), name.isNotBlank(), "watch_create", Modifier.padding(horizontal = WatchLook.card)) { onCreate(name.trim(), privacy.first) }
        Box(Modifier.size(WatchLook.gap)) } }
@Composable private fun Pill(label: String, usable: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(modifier.fillMaxWidth().alpha(if (usable) 1f else .38f).heightIn(min = WatchLook.touch).clip(CircleShape).background(WatchLook.chosen).clickable(usable, role = Role.Button) { uiHaptic(HapticCue.Confirm); onClick() }.testTag(tag), contentAlignment = Alignment.Center) {
    Text(label, color = WatchLook.onChosen, style = WatchLook.button) }

private val FACES = listOf("❤️", "😂", "😍", "🔥", "👏")
/**
 * Where a comment or a message is written, under the list. [to] is who is answered. What was typed stays when it could
 * not be sent. Signed out it says so instead.
 */
@Composable internal fun WriteBar(hint: String, signedIn: Boolean, tag: String, to: String? = null, onNobody: () -> Unit = {}, edit: Pair<String, String>? = null, moment: (() -> String)? = null, faces: Boolean = true,
    /** Everything there is to pick from, in the place of the few faces, opened by a button; and what else stands beside the field. */
    picker: (@Composable (pick: (String) -> Unit) -> Unit)? = null, beside: @Composable () -> Unit = {}, onSend: suspend (String) -> Boolean) {
    val scope = rememberCoroutineScope(); var typed by remember { mutableStateOf(TextFieldValue("")) }; var busy by remember { mutableStateOf(false) }; var here by remember { mutableStateOf(false) }; val focus = remember { FocusRequester() }
    LaunchedEffect(to) { if (to != null) focus.requestFocus() }
    // The words of one's own comment come back to be changed; put away, they leave the field.
    var changed by remember { mutableStateOf(false) }; LaunchedEffect(edit?.first) { if (edit != null) { typed = TextFieldValue(edit.second, TextRange(edit.second.length)); changed = true; focus.requestFocus() } else if (changed) { changed = false; typed = TextFieldValue("") } }
    fun insert(text: String) { val at = typed.selection.max; val room = typed.text.take(at).let { if (it.isEmpty() || it.last().isWhitespace() || text.first().code > 0x2000) "" else " " }; val more = room + text; typed = TextFieldValue(typed.text.take(at) + more + typed.text.drop(at), TextRange(at + more.length)) }
    Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().testTag(tag)) { WatchHairline()
        if (!signedIn) { Text(hint, color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge)); return@Column }
        if (to != null || edit != null) Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) { Text(if (to == null) string(R.string.watch_editing) else string(R.string.watch_replying_to_x, to), color = WatchLook.accent, style = WatchLook.small, modifier = Modifier.weight(1f)); Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.cancel), "${tag}_nobody", onNobody), contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.card)) } }
        var picks by remember { mutableStateOf(false) }; val keys = LocalSoftwareKeyboardController.current; if (picker != null) RiffBackHandler(picks, LocalMotionPolicy.current.reduced) { picks = false }
        if (picker != null) { if (picks) picker(::insert) } else if (here && faces) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), verticalAlignment = Alignment.CenterVertically) {
            FACES.forEach { face -> Box(Modifier.size(WatchLook.touch).clickableRound(face, "${tag}_face:$face") { insert(face) }, contentAlignment = Alignment.Center) { Text(face, style = WatchLook.heading) } }
            if (moment != null) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); insert(moment() + " ") }.testTag("${tag}_moment"), contentAlignment = Alignment.Center) { Text(string(R.string.watch_add_moment), color = WatchLook.accent, style = WatchLook.button, modifier = Modifier.padding(horizontal = WatchLook.gap)) } }
        Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.gap, top = WatchLook.gap, bottom = WatchLook.gap), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).clip(RoundedCornerShape(WatchLook.pairHigh / 2)).background(WatchLook.soft).heightIn(min = WatchLook.pairHigh).padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise), contentAlignment = Alignment.CenterStart) {
                BasicTextField(typed, { if (!busy) typed = it }, Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { here = it.isFocused }.semantics { contentDescription = hint }.testTag("${tag}_field"), textStyle = WatchLook.body.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), maxLines = 5,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences)) { field -> if (typed.text.isEmpty()) Text(hint, color = WatchLook.dim, style = WatchLook.body); field() } }
            if (picker != null) Box(Modifier.size(WatchLook.touch).clickableRound(string(if (picks) R.string.watch_chat_keys else R.string.watch_chat_emoji), "${tag}_picker") { picks = !picks; if (picks) keys?.hide() else { focus.requestFocus(); keys?.show() } }, contentAlignment = Alignment.Center) { if (picks) Icon(WatchSigns.Words, null, tint = White) else Text(FACES.first(), style = WatchLook.heading) }
            if (typed.text.isEmpty()) beside()
            val ready = typed.text.isNotBlank() && !busy
            Box(Modifier.size(WatchLook.touch).clip(CircleShape).clickable(ready, onClickLabel = string(R.string.watch_send), role = Role.Button) { uiHaptic(HapticCue.Confirm); busy = true; scope.launch { try { if (onSend(typed.text.trim())) typed = TextFieldValue("") } finally { busy = false } } }.testTag("${tag}_send"), contentAlignment = Alignment.Center) {
                if (busy) CircularProgressIndicator(Modifier.size(WatchLook.card), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) else Icon(WatchSigns.Send, string(R.string.watch_send), tint = if (ready) WatchLook.accent else WatchLook.dim) } }
    }
}

private const val HEART_MS = 1_200
/** Where a Short was tapped twice, a little above the finger: what the video has of its own ([show]), or a big heart in Watch's blue. [at] is new for every tap. */
@Composable internal fun HeartBurst(at: Offset, show: LottieComposition?, onOver: () -> Unit) {
    val motion = LocalMotionPolicy.current; val go = remember(at) { Animatable(0f) }; val lean = remember(at) { Random.nextInt(-15, 16).toFloat() }; val own = show?.takeIf { !motion.reduced }
    LaunchedEffect(at) { go.animateTo(1f, tween(own?.duration?.toInt()?.coerceIn(HEART_MS / 3, HEART_MS * 2) ?: HEART_MS, easing = LinearEasing)); onOver() }
    if (own != null) { val high = WatchLook.ownShow; LottieAnimation(own, { go.value }, Modifier.offset { val half = high.toPx() / 2; IntOffset((at.x - half).roundToInt(), (at.y - half - WatchLook.under.toPx()).roundToInt()) }.size(high).testTag("watch_heart")); return }
    Canvas(Modifier.fillMaxSize().testTag("watch_heart")) {
        val t = go.value; val big = WatchLook.heart.toPx() * .7f; val fade = if (t < .7f) 1f else 1f - (t - .7f) / .3f; val grown = (t / .2f).coerceAtMost(1f); val size = if (motion.reduced) 1f else grown * (1.6f - .6f * grown)
        translate(at.x - big / 2, at.y - big / 2 - WatchLook.under.toPx()) { val middle = Offset(big / 2, big / 2); rotate(lean, middle) { scale(size.coerceAtLeast(.01f), middle) { drawPath(heart(big), Brush.linearGradient(listOf(WatchLook.accent, HEART_LIGHT), Offset(big * .35f, big * .7f), Offset(big, 0f)), alpha = fade) } } }
    }
}
private val HEART_LIGHT = Color(0xFF9AD4FF)
private fun heart(size: Float) = Path().apply { val s = size / 24f; moveTo(12 * s, 20.5f * s); cubicTo(12 * s, 20.5f * s, 3.5f * s, 15.6f * s, 3.5f * s, 9.4f * s); cubicTo(3.5f * s, 5.2f * s, 9.4f * s, 2.9f * s, 12 * s, 6.6f * s); cubicTo(14.6f * s, 2.9f * s, 20.5f * s, 5.2f * s, 20.5f * s, 9.4f * s); cubicTo(20.5f * s, 15.6f * s, 12 * s, 20.5f * s, 12 * s, 20.5f * s); close() }
