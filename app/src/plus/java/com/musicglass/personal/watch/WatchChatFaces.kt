package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import coil3.compose.AsyncImage
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Every emoji one may write with here: the channel's own with their names, the others as they are. One for members only says so. */
@Composable internal fun ChatFacePicker(faces: ChatFaces, onLocked: () -> Unit, onPick: (String) -> Unit) { var words by rememberSaveable { mutableStateOf("") }; val hint = string(R.string.watch_chat_find_emoji); val found = remember(faces, words) { if (words.isBlank()) null else findFaces(faces, words) }
    Column(Modifier.fillMaxWidth().height(WatchLook.facesHigh).testTag("watch_chat_faces")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop).heightIn(min = WatchLook.seekField).clip(CircleShape).background(WatchLook.soft).padding(horizontal = WatchLook.badgeEdge), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Icon(WatchSigns.Seek, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.card))
            BasicTextField(words, { words = it }, Modifier.weight(1f).semantics { contentDescription = hint }.testTag("watch_chat_faces_find"), textStyle = WatchLook.body.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = true) { field -> Box(Modifier.heightIn(min = WatchLook.seekField), contentAlignment = Alignment.CenterStart) { if (words.isEmpty()) Text(hint, color = WatchLook.dim, style = WatchLook.body); field() } } }
        LazyVerticalGrid(GridCells.Adaptive(WatchLook.touch), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(horizontal = WatchLook.edge)) {
            if (found != null) { if (found.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text(string(R.string.watch_nothing), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(WatchLook.gap)) }; items(found, { "found:${it.id}" }) { Face(it, onLocked, onPick) } }
            else faces.groups.forEachIndexed { at, (title, all) -> if (title.isNotBlank()) item("title:$at", { GridItemSpan(maxLineSpan) }) { Text(title, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(vertical = WatchLook.headingTop).semantics { heading() }) }; items(all, { "$at:${it.id}" }) { Face(it, onLocked, onPick) } } } } }
@Composable private fun Face(one: ChatFace, onLocked: () -> Unit, onPick: (String) -> Unit) { val name = one.names.firstOrNull()?.trim(':') ?: one.id; val said = if (one.locked) string(R.string.watch_chat_members_only_x, name) else name
    Box(Modifier.size(WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); if (one.locked) onLocked() else onPick(one.written) }.semantics { contentDescription = said }.testTag("watch_chat_face:${one.id}"), contentAlignment = Alignment.Center) {
        if (one.picture == null) Text(one.id, style = WatchLook.heading) else AsyncImage(one.picture, null, Modifier.size(WatchLook.chip).alpha(if (one.locked) .35f else 1f)); if (one.locked) Icon(WatchSigns.Lock, null, tint = White, modifier = Modifier.align(Alignment.BottomEnd).padding(WatchLook.headingTop).size(WatchLook.badgeEdge)) } }

/** The heart beside the field; a tap opens the few reactions, and one of those is sent with each further tap. */
@Composable internal fun ChatSmiles(more: ChatExtras, model: WatchModel) { var open by remember { mutableStateOf(false) }; val motion = LocalMotionPolicy.current; val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(open, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) + expandHorizontally(GlassMotion.settle(motion), Alignment.End), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) + shrinkHorizontally(GlassMotion.exit(GlassMotion.selectionMs, motion), Alignment.End)) {
            Row(Modifier.clip(CircleShape).background(WatchLook.soft).testTag("watch_chat_smiles")) { more.smiles.forEachIndexed { at, one -> Box(Modifier.size(WatchLook.touch).clickableRound(one.label.ifBlank { one.id }, "watch_chat_smile:$at") { more.rise(one.id); model.inBackground { model.acts.react(one).onFailure { model.notice(it.message.orEmpty()) } } }, contentAlignment = Alignment.Center) {
                if (one.picture != null) AsyncImage(one.picture, null, Modifier.size(WatchLook.menuIcon)) else Text(one.id, style = WatchLook.heading) } } } }
        WatchRound(if (open) WatchSigns.Close else WatchSigns.Heart, string(if (open) R.string.close else R.string.watch_chat_react), "watch_chat_react") { open = !open } } }

/** One emoji on its way up: where across it began, how it sways, and when it set off. */
private class Riser(val id: String, val x: Float, val sway: Float, val phase: Float, val big: Float, val from: Long)
private const val RISERS_MOST = 24; private const val SWAYS = 2.2f
/**
 * The reactions of everyone, rising at the side over the lines. A crowd's thousands become a few that stand for it, spread over the time until YouTube
 * tells of the next; nothing runs while none is on its way. With reduced motion, or switched off, there are none.
 */
@Composable internal fun ChatWaves(more: ChatExtras, on: Boolean, modifier: Modifier = Modifier) { if (!on || LocalMotionPolicy.current.reduced) return
    val measurer = rememberTextMeasurer(); val style = WatchLook.title; val drawn = remember { HashMap<String, TextLayoutResult>() }; val rising = remember { ArrayList<Riser>() }; var frame by remember { mutableStateOf(0L) }
    val wave = more.wave; LaunchedEffect(wave) { if (wave == null) return@LaunchedEffect; val now = withFrameNanos { it } / 1_000_000; val all = wave.many.entries.filter { '/' !in it.key }.sortedByDescending { it.value }; val sum = all.sumOf { it.value }.coerceAtLeast(1)
        val room = (RISERS_MOST - rising.size).coerceAtLeast(0); val many = min(sum, room); all.forEach { (id, count) -> repeat((many.toLong() * count / sum).toInt().coerceAtLeast(1)) { if (rising.size < RISERS_MOST) rising += Riser(id, Random.nextFloat(), Random.nextFloat() - .5f, Random.nextFloat() * 6f, .7f + Random.nextFloat() * .6f, now + if (wave.overMs <= 0) 0 else Random.nextLong(wave.overMs)) } }
        while (rising.isNotEmpty()) { withFrameNanos { frame = it / 1_000_000 }; rising.removeAll { frame - it.from > GlassMotion.reactionRiseMs } } }
    Box(modifier.testTag("watch_chat_waves").drawBehind { val now = frame; if (rising.isEmpty()) return@drawBehind
        rising.forEach { one -> val way = (now - one.from).toFloat() / GlassMotion.reactionRiseMs; if (way in 0f..1f) { val text = drawn.getOrPut(one.id) { measurer.measure(one.id, style) }; val wide = text.size.width; val x = (size.width - wide) * (one.x + one.sway * .3f * sin(way * SWAYS * PI.toFloat() + one.phase)).coerceIn(0f, 1f); val y = size.height * (1f - way) - text.size.height
            val come = (way / .12f).coerceAtMost(1f); scale(one.big * come, Offset(x + wide / 2f, y + text.size.height / 2f)) { drawText(text, topLeft = Offset(x, y), alpha = if (way > .65f) (1f - way) / .35f else 1f) } } } }) }
