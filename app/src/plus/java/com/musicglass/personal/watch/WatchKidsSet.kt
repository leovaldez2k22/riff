package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.activity
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.time.LocalDate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What a child may watch: a channel, or one of the playlists on this phone. */
internal data class KidPick(val id: String, val name: String, val face: String?) { val list get() = id.startsWith(LIST)
    companion object { const val LIST = "list:"
        fun of(thing: Thing) = KidPick(thing.id, thing.body["name"].string.orEmpty(), thing.body["face"].string) } }
internal fun WatchStore.kidPicks(scope: String): List<KidPick> = things(scope, ThingKind.Kid).sortedBy { it.at }.map(KidPick::of)
internal fun WatchStore.kidPick(scope: String, pick: KidPick, on: Boolean, now: Long) { if (on) keep(scope, Thing(ThingKind.Kid, pick.id, buildJsonObject { put("name", pick.name); pick.face?.let { put("face", it) } }, now)) else drop(scope, ThingKind.Kid, pick.id) }
/** Its videos, page after page. */
internal suspend fun WatchModel.ofKid(pick: KidPick, token: String?): Result<WatchPage> = if (pick.list) Result.success(WatchPage(listOf(WatchShelf("", store.inList(owner, pick.id.removePrefix(KidPick.LIST)))))) else if (token != null) catalog.more(token) else catalog.channel(pick.id, VIDEOS_TAB).map { it.page }
/** What can be watched at once and by anybody; a Short leads on without an end, and a live video has a chat. */
internal fun kidSafe(videos: List<WatchVideo>, hidden: Set<String>) = videos.filter { !it.live && !it.upcoming && !it.members && !it.short && it.id !in hidden }

/** Whether Watch is a child's now. It stays so when Riff is closed and opened again. */
internal object KidsMode { private var read = false; private var now by mutableStateOf(false)
    fun on(context: Context): Boolean { if (!read) { read = true; now = WatchChoices(context).kids }; return now }
    private fun say(context: Context, on: Boolean) { WatchChoices(context).kids = on; read = true; now = on }
    fun begin(context: Context) { say(context, true); if (WatchChoices(context).on(WatchSwitch.KidsPinned)) runCatching { context.activity()?.startLockTask() } }
    fun end(context: Context) { say(context, false); runCatching { context.activity()?.stopLockTask() }; WatchLock.opens() } }

/** The minutes of one day. */
internal class KidsClock(context: Context, private val day: () -> Long = { LocalDate.now().toEpochDay() }) { private val prefs = context.applicationContext.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private fun of(key: String): Long = prefs.getString(key, null)?.split(':')?.takeIf { it.size == 2 && it[0].toLongOrNull() == day() }?.get(1)?.toLongOrNull() ?: 0L
    private fun keep(key: String, ms: Long) = prefs.edit().putString(key, "${day()}:$ms").apply()
    var spent by mutableStateOf(of("kids_spent")); private set
    var extra by mutableStateOf(of("kids_extra")); private set
    fun add(ms: Long) { spent = of("kids_spent") + ms; keep("kids_spent", spent); extra = of("kids_extra") }
    /** A quarter of an hour more, from now. */
    fun more(most: Int) { extra = maxOf(of("kids_extra"), spent - most * 60_000L) + MORE_MS; keep("kids_extra", extra) }
    companion object { const val MORE_MS = 15 * 60_000L } }
internal fun minutesLeft(most: Int, spentMs: Long, extraMs: Long): Int = ((most * 60_000L + extraMs - spentMs + 59_999) / 60_000).toInt().coerceAtLeast(0)

/** In place of the phone's lock, where it has none: a sum that is hard enough for who should not get past. */
@Composable internal fun SumPanel(onGone: () -> Unit, onRight: () -> Unit) { val sum = remember { KidsSum.new() }
    WatchPanel(onGone, full = true) { Column(Modifier.fillMaxWidth().padding(WatchLook.inset).testTag("watch_kids_sum"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterHorizontally) {
        Text(string(R.string.watch_kids_sum), color = WatchLook.dim, style = WatchLook.body, textAlign = TextAlign.Center); Text("${sum.a} × ${sum.b}", color = White, style = WatchLook.title)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.gap)) { sum.answers.forEach { one -> Box(Modifier.weight(1f).heightIn(min = WatchLook.bigPlay).clip(CircleShape).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); if (one == sum.a * sum.b) onRight() else onGone() }.testTag("watch_kids_sum:$one"), contentAlignment = Alignment.Center) { Text("$one", color = White, style = WatchLook.page) } } } } } }
internal class KidsSum(val a: Int, val b: Int, val answers: List<Int>) { companion object { fun new(random: kotlin.random.Random = kotlin.random.Random.Default): KidsSum { val a = random.nextInt(6, 10); val b = random.nextInt(12, 20); val right = a * b; return KidsSum(a, b, listOf(right, right + a, right - b, right + 10).distinct().shuffled(random)) } } }

/** On the page of kids mode: who may be watched, and the way in. */
@Composable internal fun KidsSetup(model: WatchModel) { val context = LocalContext.current; val picks = model.kept(emptyList()) { kidPicks(model.owner) }; var choosing by remember { mutableStateOf(false) }
    Column { SetHeading(string(R.string.watch_kids_what), "watch_kids_what"); SetCard { SetLine(string(R.string.watch_kids_choose), if (picks.isEmpty()) string(R.string.watch_kids_nobody) else picks.joinToString { it.name }, true, "watch_kids_choose", ink = WatchLook.accent) { choosing = true } }
        Text(string(R.string.watch_kids_help), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.inset))
        Box(Modifier.padding(horizontal = WatchLook.inset)) { Choice(string(R.string.watch_kids_begin), "watch_kids_begin", if (picks.isEmpty()) WatchLook.pill else WatchLook.accent, if (picks.isEmpty()) WatchLook.dim else WatchLook.onAccent) { if (picks.isEmpty()) choosing = true else { model.playback.pause(); KidsMode.begin(model.front ?: context) } } } }
    if (choosing) KidsChoice(model, picks) { choosing = false } }
@Composable private fun KidsChoice(model: WatchModel, picks: List<KidPick>, onGone: () -> Unit) { val on = picks.mapTo(HashSet()) { it.id }; val followed = followedChannels(model).orEmpty(); val lists = model.kept(emptyList()) { lists(model.owner).filter { it.id.startsWith(ON_PHONE) } }
    val all = remember(followed, lists) { (picks + lists.map { KidPick(KidPick.LIST + it.id, it.title, null) } + followed.map { KidPick(it.id, it.name, it.avatar) }).distinctBy { it.id } }
    fun turn(pick: KidPick, yes: Boolean) = model.change { kidPick(model.owner, pick, yes, System.currentTimeMillis()) }
    WatchPanel(onGone, full = true) { PanelName(string(R.string.watch_kids_choose)); if (all.isEmpty()) Text(string(R.string.watch_kids_none), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(WatchLook.inset))
        LazyColumn(Modifier.weight(1f, fill = false).testTag("watch_kids_choices")) { items(all, { it.id }) { one -> Row(Modifier.fillMaxWidth().padding(start = WatchLook.inset), verticalAlignment = Alignment.CenterVertically) { WatchFace(one.face, one.name, WatchLook.avatar)
            Box(Modifier.weight(1f)) { SetTurn(one.name, if (one.list) string(R.string.watch_playlist) else null, one.id in on, true, "watch_kids_pick:${one.id}") { turn(one, it) } } } } } } }
/** In a channel's menu. */
@Composable internal fun ColumnScope.KidRow(channel: WatchChannel, model: WatchModel, close: () -> Unit) { val on = model.kept(false) { thing(model.owner, ThingKind.Kid, channel.id) != null }
    WatchMenuRow(WatchSigns.Person, string(if (on) R.string.watch_kids_not else R.string.watch_kids_for), "watch_channel_menu_kids") { close(); model.change { kidPick(model.owner, KidPick(channel.id, channel.name, channel.avatar), !on, System.currentTimeMillis()) }; model.notice(string(if (on) R.string.watch_kids_out else R.string.watch_kids_in, channel.name)) } }
@Composable internal fun PanelName(words: String) = Text(words, color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.gap))
