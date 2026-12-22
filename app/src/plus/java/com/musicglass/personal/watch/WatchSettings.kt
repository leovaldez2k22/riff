package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.GlassSwitch
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** The parts of the settings page (docs/watch-settings-1.0.md). A setting is here once what it changes is here. */
internal enum class WatchGroup(val label: Int) { Skipping(R.string.watch_set_skipping), Gestures(R.string.watch_set_gestures), Shorts(R.string.watch_shorts), Likes(R.string.watch_set_likes) }

/** Watch's switches, with what they are until the user says otherwise. */
internal enum class WatchSwitch(val key: String, val group: WatchGroup, val label: Int, val first: Boolean, val help: Int? = null, val needs: WatchSwitch? = null) {
    Parts("skipping", WatchGroup.Skipping, R.string.watch_set_parts, true, R.string.watch_set_parts_help),
    PartsTold("skip_told", WatchGroup.Skipping, R.string.watch_set_told, true, R.string.watch_set_told_help, Parts),
    PartsBrief("skip_brief", WatchGroup.Skipping, R.string.watch_set_brief, true, R.string.watch_set_brief_help, Parts),
    AutoLight("auto_light", WatchGroup.Gestures, R.string.watch_set_auto_light, true),
    KeepLight("keep_light", WatchGroup.Gestures, R.string.watch_set_keep_light, true, R.string.watch_set_keep_light_help),
    Louder("louder", WatchGroup.Gestures, R.string.watch_set_louder, true, R.string.watch_set_louder_help),
    Across("across", WatchGroup.Gestures, R.string.watch_set_across, true),
    UpOpens("up_opens", WatchGroup.Gestures, R.string.watch_set_up_opens, true),
    DownLeaves("down_leaves", WatchGroup.Gestures, R.string.watch_set_down_leaves, true),
    ShowShorts("shorts", WatchGroup.Shorts, R.string.watch_set_shorts, true, R.string.watch_set_shorts_help),
    Dislikes("dislikes", WatchGroup.Likes, R.string.watch_set_dislikes, true, R.string.watch_set_dislikes_help),
}

/** Every choice of Watch's settings, read at once by whatever shows it. */
@Stable internal class WatchChoices(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private var changed by mutableIntStateOf(0)
    fun on(which: WatchSwitch): Boolean { changed; return prefs.getBoolean(which.key, which.first) }
    fun set(which: WatchSwitch, on: Boolean) { prefs.edit().putBoolean(which.key, on).apply(); changed++ }
    fun way(kind: PartKind): PartWay { changed; return prefs.getString("part_${kind.key}", null).let { kept -> PartWay.entries.firstOrNull { it.name == kept } ?: kind.first } }
    fun set(kind: PartKind, way: PartWay) { prefs.edit().putString("part_${kind.key}", way.name).apply(); changed++ }
}

private val PartWay.words: Int get() = when (this) { PartWay.Always -> R.string.watch_way_always; PartWay.Once -> R.string.watch_way_once; PartWay.Button -> R.string.watch_way_button; PartWay.Bar -> R.string.watch_way_bar; PartWay.Leave -> R.string.watch_way_leave }

@Composable internal fun WatchSettingsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val choices = model.choices; var asked by remember { mutableStateOf<PartKind?>(null) }
    WatchGround(null) { LazyColumn(Modifier.fillMaxSize().testTag("watch_settings"), contentPadding = padding) {
        item("top") { WatchTop(string(R.string.settings), "watch_settings_title", nav::back) }
        WatchGroup.entries.forEach { group ->
            item(group.name) { WatchHeading(string(group.label), "watch_set:${group.name}")
                Card { WatchSwitch.entries.filter { it.group == group }.forEach { which -> val usable = which.needs?.let(choices::on) != false; Turn(string(which.label), which.help?.let { string(it) }, choices.on(which), usable, "watch_set:${which.key}") { choices.set(which, it) } } } }
            if (group == WatchGroup.Skipping && choices.on(WatchSwitch.Parts)) item("parts") { WatchHeading(string(R.string.watch_set_each_part), "watch_set_each_part")
                Card { PartKind.entries.forEach { kind -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).clickable(role = Role.Button) { uiHaptic(); asked = kind }.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise).testTag("watch_part:${kind.key}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                    Box(Modifier.size(WatchLook.badgeEdge).clip(CircleShape).background(kind.color)); Text(string(kind.label), color = White, style = WatchLook.name, modifier = Modifier.weight(1f)); Text(string(choices.way(kind).words), color = WatchLook.accent, style = WatchLook.small) } } } }
        }
    } }
    asked?.let { kind -> GlassSheet({ asked = null }) {
        Text(string(kind.label), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        val ways = if (kind == PartKind.Best) listOf(PartWay.Button, PartWay.Bar, PartWay.Leave) else PartWay.entries
        ways.forEach { way -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).clickable(role = Role.RadioButton) { uiHaptic(HapticCue.Selection); choices.set(kind, way); asked = null }.padding(horizontal = WatchLook.card).testTag("watch_way:${way.name}"), verticalAlignment = Alignment.CenterVertically) {
            Text(string(way.words), color = White, style = WatchLook.name, modifier = Modifier.weight(1f)); if (choices.way(kind) == way) Icon(Icons.Rounded.Check, null, tint = WatchLook.accent) } }
    } }
}

@Composable private fun Card(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge).clip(RoundedCornerShape(WatchLook.cardCorner)).background(WatchLook.soft), content = content)
@Composable private fun Turn(label: String, help: String?, on: Boolean, usable: Boolean, tag: String, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).alpha(if (usable) 1f else .38f)
    .toggleable(on, enabled = usable, role = Role.Switch) { uiHaptic(if (it) HapticCue.ToggleOn else HapticCue.ToggleOff); onChange(it) }.semantics(mergeDescendants = true) {}.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Column(Modifier.weight(1f)) { Text(label, color = White, style = WatchLook.name); if (help != null) Text(help, color = WatchLook.dim, style = WatchLook.small) }
    GlassSwitch(on)
}
