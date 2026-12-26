package com.musicglass.personal.watch

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * A channel that is followed has two bells. YouTube's own is kept in the account and decides what YouTube sends by itself; Riff's is a switch on
 * this phone and tells of every new video. This file reads and sets the first, and says for both how the one bell on the button looks.
 */

/** How much YouTube tells of a channel: everything, what it takes for interesting, or nothing. */
internal enum class BellLevel(val label: Int, val icon: ImageVector, val tag: String) { All(R.string.watch_bell_all, WatchSigns.BellRing, "watch_bell_all"), Some(R.string.watch_bell_some, WatchSigns.Bell, "watch_bell_some"), None(R.string.watch_bell_none, WatchSigns.BellOff, "watch_bell_none") }
/** YouTube's bell for a channel: what it is set to, where YouTube says so, and what sets it to each of the others. */
@Immutable internal data class YouTubeBell(val now: BellLevel?, val ways: Map<BellLevel, SiteCommand>)
/** How the bell on a button looks: ringing, plain, or crossed out. */
internal enum class BellTone(val icon: ImageVector, val said: Int) { Rings(WatchSigns.BellRing, R.string.watch_subscribed_rings), Some(WatchSigns.Bell, R.string.watch_subscribed_some), Quiet(WatchSigns.BellOff, R.string.watch_subscribed_quiet) }

// ---- what YouTube sends

private const val BELL_AT = "notification/modify_channel_preference"
private const val BELL_COMMAND = "modifyChannelNotificationPreferenceEndpoint"
/** The level a sign of YouTube's stands for. Its plain bell is called "none" in the older shape, for it has no waves beside it. */
private fun levelOf(icon: String?): BellLevel? = when { icon == null || !icon.startsWith("NOTIFICATIONS") -> null; icon.contains("OFF") -> BellLevel.None; icon.contains("ACTIVE") || icon.contains("ALL") -> BellLevel.All; else -> BellLevel.Some }
private fun iconOf(row: JsonElement?): String? = row["icon"]["iconType"].string ?: (row["leadingImage"].first("imageName") ?: row.first("iconName") ?: row.first("iconType")).string

/** The bell in the head of a page or beside a name; null where YouTube offers no levels, as to whoever is signed out. [root] is the whole answer, which has the level itself apart from the menu. */
internal fun readYouTubeBell(node: JsonElement?, root: JsonElement? = null): YouTubeBell? {
    val rows = (listOf("allMenuItemViewModel", "occasionalMenuItemViewModel", "noneMenuItemViewModel").flatMap { node.every(it) }.ifEmpty { node.every("listItemViewModel") + node.every("menuServiceItemRenderer") })
        .mapNotNull { row -> ((row.holding(BELL_COMMAND) ?: return@mapNotNull null)[BELL_COMMAND] as? JsonObject)?.takeIf { it["params"].string != null }?.let { row to SiteCommand(BELL_AT, it) } }
        // A page may draw its head twice, large and folded: the same choice counts once.
        .distinctBy { (_, way) -> way.body["params"].string }.let { all -> val known = all.map { (row, _) -> levelOf(iconOf(row)) }; if (null in known) all else all.distinctBy { (row, _) -> levelOf(iconOf(row)) } }
    if (rows.isEmpty()) return null
    // By their signs; where those are not known, by their order, which has been the same in every shape.
    val levels: List<BellLevel> = rows.mapNotNull { (row, _) -> levelOf(iconOf(row)) }.takeIf { it.distinct().size == rows.size } ?: BellLevel.entries.takeIf { rows.size == it.size } ?: return null
    val entities = root["frameworkUpdates"].every("subscriptionNotificationStateEntity"); val key = node.first("subsNotificationStateKey").string
    val state = (entities.firstOrNull { key != null && it["key"].string == key } ?: entities.singleOrNull())["state"].string
    val old = node.first("subscriptionNotificationToggleButtonRenderer"); val shown = old["currentStateId"].string?.let { id -> old["states"].list.firstOrNull { it["stateId"].string == id } }
    val now = when { state == null -> null; state.endsWith("_ALL") -> BellLevel.All; state.endsWith("_OCCASIONAL") -> BellLevel.Some; state.endsWith("_OFF") || state.endsWith("_NONE") -> BellLevel.None; else -> null }
        ?: rows.indexOfFirst { (row, _) -> row["isSelected"].string == "true" }.takeIf { it >= 0 }?.let(levels::get) ?: levelOf(shown.first("iconType").string)
    return YouTubeBell(now, levels.zip(rows.map { it.second }).toMap())
}

// ---- what it is set to

/** YouTube's bell for [channel]: as it was asked for last, else as it came with the page. One that was followed only now has not told yet. */
internal fun WatchMine.bellOf(channel: WatchChannel): YouTubeBell? = told[channel.id] ?: channel.bell.takeIf { follows[channel.id] == null }
/** The level it is set to. YouTube begins with the middle one for whoever is followed anew. */
internal fun WatchMine.levelOf(channel: WatchChannel): BellLevel? = levels[channel.id] ?: bellOf(channel)?.now ?: BellLevel.Some.takeIf { follows[channel.id] == true }
/** One bell for both: it rings when every new video is told of, by YouTube or by Riff, and is crossed out when neither says a word. */
internal fun toneOf(phone: Boolean, level: BellLevel?): BellTone = if (phone || level == BellLevel.All) BellTone.Rings else if (level == BellLevel.Some) BellTone.Some else BellTone.Quiet
@Composable internal fun bellTone(model: WatchModel, channel: WatchChannel): BellTone = toneOf(rings(model, channel.id), if (model.signedIn) model.mine.levelOf(channel) else null)

// ---- the part of the sheet

@Composable internal fun BellHeading(title: String, help: String) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(top = WatchLook.badgePadH, bottom = WatchLook.gap), Arrangement.spacedBy(WatchLook.badgePadV)) {
    Text(title, color = White, style = WatchLook.name, modifier = Modifier.semantics { heading() }); Text(help, color = WatchLook.dim, style = WatchLook.small) }

/** YouTube's levels, the one it is set to with a tick. A page that did not bring them is asked for once; a change that YouTube did not take goes back by itself. */
@Composable internal fun BellLevels(channel: WatchChannel, model: WatchModel, close: () -> Unit) { val mine = model.mine; val bell = mine.bellOf(channel)
    var tries by remember { mutableIntStateOf(0) }; var failed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(channel.id, tries, bell == null) { if (bell != null) return@LaunchedEffect; failed = null
        model.catalog.bellOn(channel.id).onSuccess { found -> if (found == null) failed = string(R.string.watch_bell_unknown) else mine.told[channel.id] = found }.onFailure { failed = it.message.orEmpty() } }
    val now = mine.levelOf(channel)
    Column(Modifier.fillMaxWidth().testTag("watch_bell_levels")) {
        BellHeading(string(R.string.watch_bell_youtube), string(R.string.watch_bell_youtube_help))
        if (bell != null) BellLevel.entries.filter { it in bell.ways }.forEach { level -> BellRow(level.icon, string(level.label), level.tag, WatchSigns.Tick.takeIf { level == now }, level == now) { if (level != now) mine.ring(channel, level); close() } }
        else if (failed == null) WatchRowsWaiting(1)
        else { Text(failed.orEmpty(), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.edge)); BellRow(WatchSigns.Again, string(R.string.watch_bell_again), "watch_bell_again") { tries++ } }
    } }

/** The bell of the channel [id] from its own page, or else from the page of its latest video, which has it in another shape. Null when neither has one. */
internal suspend fun WatchCatalog.bellOn(id: String): Result<YouTubeBell?> = channel(id).map { page ->
    val own = page.channel.bell; val video = if (own != null) null else page.page.videos.firstOrNull { !it.upcoming && (it.channelId == null || it.channelId == id) }
    val beside = video?.let { details(it.id).getOrNull()?.channel }?.takeIf { it.id == id }?.bell
    if (com.musicglass.personal.BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "bell page=${own != null} followed=${page.channel.subscribed} videos=${page.page.videos.size} beside=${beside != null}")
    own ?: beside
}

/** A line with a flat switch at its end: its name, and below it what it does. */
@Composable internal fun BellSwitch(label: String, help: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).toggleable(on, role = Role.Switch) { uiHaptic(if (it) HapticCue.ToggleOn else HapticCue.ToggleOff); onChange(it) }.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag(tag), Arrangement.spacedBy(WatchLook.under), Alignment.CenterVertically) {
    Icon(if (on) WatchSigns.BellRing else WatchSigns.BellOff, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon))
    Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(label, color = White, style = WatchLook.menu); Text(help, color = WatchLook.dim, style = WatchLook.small) }
    PlainSwitch(on) }
@Composable private fun PlainSwitch(on: Boolean) { val at by animateFloatAsState(if (on) 1f else 0f, GlassMotion.settle(LocalMotionPolicy.current), label = "bell switch"); val way = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    Box(contentAlignment = Alignment.Center) { Box(Modifier.size(WatchLook.switchWide, WatchLook.switchHigh).clip(CircleShape).background(if (on) WatchLook.accent.copy(alpha = .5f) else Color.White.copy(alpha = .3f)))
        Box(Modifier.offset { IntOffset((way * (at - .5f) * (WatchLook.switchWide - WatchLook.switchDot).toPx()).roundToInt(), 0) }.size(WatchLook.switchDot).clip(CircleShape).background(if (on) WatchLook.accent else Color.White)) } }
