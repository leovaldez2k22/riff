package com.musicglass.personal.watch

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.zIndex
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** The buttons under a video, in the order Riff puts them until the user says otherwise. */
internal enum class PlayerButton(val label: Int, private val sign: () -> ImageVector) {
    Listen(R.string.watch_play_in_listen, { WatchSigns.Note }), Share(R.string.share, { WatchSigns.Share }), Thanks(R.string.watch_thanks_short, { WatchSigns.Heart }), Ask(R.string.watch_summary, { WatchSigns.Star }), Keep(R.string.keep_add, { WatchSigns.Arrow }), Save(R.string.watch_save, { WatchSigns.Save }),
    Way(R.string.watch_listening, { WatchSigns.Ears }), Sound(R.string.watch_sound_only, { WatchSigns.Sound }), Timer(R.string.sleep_timer, { WatchSigns.Moon }), Mark(R.string.watch_tool_mark, { WatchSigns.Saved }), Loop(R.string.watch_tool_loop, { WatchSigns.Loop }), Picture(R.string.watch_tool_picture, { WatchSigns.Copy }), Options(R.string.watch_options, { WatchSigns.Gear });
    val icon: ImageVector get() = sign()
}
/** What is not shown until it is asked for: there would be too many. */
internal val BUTTONS_AWAY = setOf(PlayerButton.Mark, PlayerButton.Loop, PlayerButton.Picture)
/** Reads "Share,-Save,…"; a button that came with a later Riff stands where Riff puts it. */
internal fun readButtons(kept: String?): List<Pair<PlayerButton, Boolean>> { val named = kept.orEmpty().split(',').mapNotNull { word -> PlayerButton.entries.firstOrNull { it.name == word.removePrefix("-") }?.let { it to !word.startsWith("-") } }.distinctBy { it.first }
    if (named.isEmpty()) return PlayerButton.entries.map { it to (it !in BUTTONS_AWAY) }
    val all = named.toMutableList(); PlayerButton.entries.filter { one -> named.none { it.first == one } }.forEach { new -> all.add(minOf(new.ordinal, all.size), new to (new !in BUTTONS_AWAY)) }; return all }
internal fun writeButtons(all: List<Pair<PlayerButton, Boolean>>): String = all.joinToString(",") { (one, on) -> if (on) one.name else "-${one.name}" }

private class Hold { var at: LayoutCoordinates? = null }
/** The order of the buttons under a video: carried by the lines before them, and put away by the eye behind them. */
@Composable internal fun WatchOrderScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val list = rememberLazyListState(); val scope = rememberCoroutineScope(); val edge = with(LocalDensity.current) { WatchLook.under.toPx() * 3 }
    val all = model.choices.buttons; val now by rememberUpdatedState(all)
    fun place(which: String, after: String?) { val rest = now.filter { it.first.name != which }; val one = now.first { it.first.name == which }; val at = rest.indexOfFirst { it.first.name == after } + 1; model.choices.buttons = rest.take(at) + one + rest.drop(at) }
    val drag = remember(list) { ListDrag(list, scope, edge, ::place) }; val shown = drag.order?.mapNotNull { name -> all.firstOrNull { it.first.name == name } } ?: all
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_set_order), "watch_order_top", nav::back) { WatchRound(WatchSigns.Again, string(R.string.watch_order_first), "watch_order_first") { uiHaptic(HapticCue.Confirm); model.choices.buttons = readButtons(null) } } }) { under ->
        LazyColumn(Modifier.fillMaxSize().onGloballyPositioned { drag.coordinates = it }.testTag("watch_order"), list, under) {
            items(shown, { ListDrag.ROW + it.first.name }) { (one, on) -> val name = one.name; val held = drag.key == name; val grip = remember { Hold() }; val label = string(one.label); val at = shown.indexOfFirst { it.first == one }
                Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).zIndex(if (held) 1f else 0f).graphicsLayer { if (held) translationY = drag.shift() }.background(if (held) WatchLook.raised else Color.Transparent).padding(end = WatchLook.badgePadV)
                    .semantics(mergeDescendants = true) { customActions = buildList { if (at > 0) add(CustomAccessibilityAction(string(R.string.move_up)) { place(name, shown.getOrNull(at - 2)?.first?.name); true }); if (at < shown.lastIndex) add(CustomAccessibilityAction(string(R.string.move_down)) { place(name, shown[at + 1].first.name); true }) } }.testTag("watch_order:$name"), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
                    Icon(WatchSigns.Lines, null, tint = if (held) White else WatchLook.dim, modifier = Modifier.size(WatchLook.touch).clearAndSetSemantics { testTag = "watch_order_drag:$name" }.onGloballyPositioned { grip.at = it }.pointerInput(name) {
                        detectVerticalDragGestures(onDragStart = { drag.start(name, now.map { it.first.name }, grip.at, it) }, onDragCancel = drag::end, onDragEnd = drag::end, onVerticalDrag = { change, _ -> change.consume(); drag.move(grip.at, change.position) }) }.padding(WatchLook.badgeEdge))
                    Icon(one.icon, null, tint = if (on) White else WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon)); Text(label, color = if (on) White else WatchLook.dim, style = WatchLook.menu, modifier = Modifier.weight(1f).padding(start = WatchLook.badgePadH))
                    WatchRound(if (on) WatchSigns.Close else WatchSigns.Plus, string(if (on) R.string.watch_order_away_x else R.string.watch_order_back_x, label), "watch_order_eye:$name") { uiHaptic(HapticCue.Selection); model.choices.buttons = now.map { if (it.first == one) one to !on else it } } } } } } }
